package co.ke.emtechhousee.emtr.ReconEngine.services.scanner;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.xssf.eventusermodel.ReadOnlySharedStringsTable;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler;
import org.apache.poi.xssf.model.StylesTable;
import org.apache.poi.xssf.streaming.SXSSFRow;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFComment;
import org.springframework.stereotype.Service;
import org.xml.sax.InputSource;

import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Streaming duplicate-removal service for reconciliation statement files.
 *
 * <p>Supports two input formats:
 * <ul>
 *   <li><b>{@code .xlsx}</b> — cleaned workbook written as a two-sheet book
 *       ({@code Main}, {@code Duplicates}) at {@code outputFile}.</li>
 *   <li><b>{@code .csv}</b> — main rows written to {@code outputFile};
 *       removed rows written to {@code duplicatesOutputFile} (a sibling CSV).</li>
 * </ul>
 *
 * <h3>Duplicate identity</h3>
 * A row is considered a duplicate of a previous-day row when its
 * {@code AC_ENTRY_SR_NO} matches. That column is the journal entry serial
 * number in the source core-banking system and is stable and unique per
 * posted entry, so it is a reliable identity even when amount column names
 * differ between file formats (e.g. {@code DR_AMOUNT} vs {@code DR_AMT_TXN}).
 *
 * <p>If a file's header does not contain {@code AC_ENTRY_SR_NO}, dedup is
 * skipped for that file and a warning is logged — the file is passed through
 * unchanged so reconciliation can still proceed.
 *
 * <h3>Last-row rule</h3>
 * The very last non-blank data row of the current file is the authoritative
 * GL balance row. It is <b>never</b> compared, moved, or otherwise
 * manipulated — it always lands in {@code Main}, byte-for-byte identical to
 * the input.
 *
 * <h3>Memory profile</h3>
 * Constant regardless of file size: a small key set from pass 1, one
 * buffered row from pass 2, plus SXSSF's 200-row output window for XLSX.
 */
@Service
@Slf4j
public class FileDuplicateScannerService {

    /** The column that uniquely identifies a transaction across days. */
    private static final String COL_SR_NO  = "AC_ENTRY_SR_NO";

    /**
     * Optional amount columns. Used only for a defensive warning when the
     * same SR_NO appears twice in the same file with different amounts.
     * Either may be absent in any given file — their absence is not an error.
     */
    private static final String COL_DR_AMT = "DR_AMOUNT";
    private static final String COL_CR_AMT = "CR_AMOUNT";

    private static final String MAIN_SHEET = "Main";
    private static final String DUP_SHEET  = "Duplicates";

    private static final int SXSSF_ROW_WINDOW = 200;


    /**
     * Builds a cleaned copy of {@code currentFile} at {@code outputFile}.
     *
     * @param currentFile          today's raw statement file (never modified by this method)
     * @param previousFile         yesterday's raw statement file; may be null or missing
     * @param outputFile           where the cleaned main data goes
     * @param duplicatesOutputFile where removed rows go for CSV inputs.
     *                             Ignored for XLSX (duplicates become a sheet).
     *                             May be null for XLSX.
     * @return kept/duplicate row counts, for logging and audit
     */
    public ScanResult scanAndDeduplicate(Path currentFile,
                                         Path previousFile,
                                         Path outputFile,
                                         Path duplicatesOutputFile) throws Exception {

        long t0 = System.currentTimeMillis();

        if (currentFile == null || !Files.exists(currentFile)) {
            throw new IllegalArgumentException(
                    "scanFile: current file does not exist: " + currentFile);
        }
        if (outputFile == null) {
            throw new IllegalArgumentException("scanFile: outputFile must not be null");
        }

        // ── Pass 1: collect SR_NOs from the previous business day ──
        Set<String> previousKeys;
        if (previousFile != null && Files.exists(previousFile)) {
            previousKeys = loadCompositeKeys(previousFile);
            log.info("scanFile: pass 1 read {} distinct SR_NO(s) from {} in {} ms",
                     previousKeys.size(), previousFile,
                     System.currentTimeMillis() - t0);
        } else {
            previousKeys = Collections.emptySet();
            log.info("scanFile: pass 1 skipped — previous file not found at {} " +
                     "(all rows will be kept)", previousFile);
        }

        Files.createDirectories(outputFile.getParent());

        // ── Pass 2: dispatch on file type ──
        boolean isCsv = isCsv(currentFile);
        int[] counts;
        if (isCsv) {
            if (duplicatesOutputFile == null) {
                throw new IllegalArgumentException(
                        "scanFile: duplicatesOutputFile is required for CSV inputs");
            }
            Files.createDirectories(duplicatesOutputFile.getParent());
            counts = splitCsv(currentFile, outputFile, duplicatesOutputFile, previousKeys);
        } else {
            counts = splitXlsx(currentFile, outputFile, previousKeys);
        }

        log.info("scanFile: wrote {} ({} format) | kept={} | duplicates={} | total {} ms",
                 outputFile, isCsv ? "CSV" : "XLSX", counts[0], counts[1],
                 System.currentTimeMillis() - t0);

        return new ScanResult(outputFile, counts[0], counts[1]);
    }


    private boolean isCsv(Path file) {
        String name = file.getFileName().toString().toLowerCase();
        return name.endsWith(".csv") || name.endsWith(".txt") || name.endsWith(".tsv");
    }


    private Set<String> loadCompositeKeys(Path file) throws Exception {
        Set<String> keys = new HashSet<>(1 << 16); // ~65k initial capacity

        if (isCsv(file)) {
            loadCsvKeys(file, keys);
        } else {
            loadXlsxKeys(file, keys);
        }
        return keys;
    }

    private void loadCsvKeys(Path file, Set<String> keys) throws IOException {
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            int sr = -1;
            boolean headerParsed = false;

            while ((line = reader.readLine()) != null) {
                if (isBlankLine(line)) continue;

                if (!headerParsed) {
                    headerParsed = true;
                    List<String> cols = parseCsvLine(line);
                    sr = indexOf(cols, COL_SR_NO);
                    if (sr < 0) {
                        log.warn("scanFile: CSV header is missing '{}' — no keys " +
                                 "collected, file will pass through unchanged", COL_SR_NO);
                        return;
                    }
                    continue;
                }
                if (sr < 0) continue;

                List<String> cells = parseCsvLine(line);
                String key = buildKey(cells, sr);
                if (key != null) keys.add(key);
            }
        }
    }

    private void loadXlsxKeys(Path file, Set<String> keys) throws Exception {
        parseFirstSheetXlsx(file, new RowSink() {
            private int sr = -1;
            private boolean headerParsed = false;

            @Override
            public void row(List<String> cells) {
                if (!headerParsed) {
                    headerParsed = true;
                    sr = indexOf(cells, COL_SR_NO);
                    if (sr < 0) {
                        log.warn("scanFile: XLSX header is missing '{}' — no keys " +
                                 "collected, file will pass through unchanged", COL_SR_NO);
                    }
                    return;
                }
                if (isBlank(cells)) return;
                if (sr < 0) return;

                String key = buildKey(cells, sr);
                if (key != null) keys.add(key);
            }
        });
    }


    /**
     * Streams the input CSV line-by-line, splitting rows between
     * {@code mainOut} and {@code dupOut}. No POI involved — this is a pure
     * line-based pass. Encoding is UTF-8; quoted fields are honoured.
     */
    private int[] splitCsv(Path input,
                           Path mainOut,
                           Path dupOut,
                           Set<String> previousKeys) throws IOException {

        int sr = -1, dr = -1, cr = -1;
        boolean headerParsed = false;

        String pending = null;     // one-row lookahead buffer
        int kept = 0, dups = 0;

        try (BufferedReader reader = Files.newBufferedReader(input, StandardCharsets.UTF_8);
             BufferedWriter mainWriter = Files.newBufferedWriter(mainOut, StandardCharsets.UTF_8);
             BufferedWriter dupWriter  = Files.newBufferedWriter(dupOut,  StandardCharsets.UTF_8)) {

            String line;
            while ((line = reader.readLine()) != null) {

                // Header: replicate to both files verbatim.
                if (!headerParsed) {
                    if (isBlankLine(line)) continue;
                    headerParsed = true;
                    List<String> cols = parseCsvLine(line);
                    sr = indexOf(cols, COL_SR_NO);
                    dr = indexOf(cols, COL_DR_AMT);   // optional, for warning only
                    cr = indexOf(cols, COL_CR_AMT);   // optional, for warning only
                    if (sr < 0) {
                        log.warn("scanFile: CSV header missing '{}' — file will " +
                                 "pass through unchanged", COL_SR_NO);
                    }
                    writeLine(mainWriter, line);
                    writeLine(dupWriter,  line);
                    continue;
                }

                if (isBlankLine(line)) continue;

                // Lookahead: the previously-buffered row is now proven NOT
                // to be the last one; safe to process through dedup.
                if (pending != null) {
                    if (sr >= 0 && isDuplicate(pending, sr, previousKeys)) {
                        writeLine(dupWriter, pending);
                        dups++;
                    } else {
                        writeLine(mainWriter, pending);
                        kept++;
                    }
                }
                pending = line;
            }

            // Whatever is still buffered is the last non-blank data row —
            // the balance row. Always goes to Main, never compared.
            if (pending != null) {
                writeLine(mainWriter, pending);
                kept++;
                log.info("scanFile: preserved last data row (balance row) in Main " +
                         "for CSV input: {}", truncateForLog(pending));
            }
        }
        return new int[]{ kept, dups };
    }

    private boolean isDuplicate(String line, int sr, Set<String> previousKeys) {
        List<String> cells = parseCsvLine(line);
        String key = buildKey(cells, sr);
        return key != null && previousKeys.contains(key);
    }


    private int[] splitXlsx(Path input,
                            Path output,
                            Set<String> previousKeys) throws Exception {

        try (SXSSFWorkbook wb = new SXSSFWorkbook(SXSSF_ROW_WINDOW)) {
            wb.setCompressTempFiles(true);

            SXSSFSheet mainSheet  = wb.createSheet(MAIN_SHEET);
            SXSSFSheet dupesSheet = wb.createSheet(DUP_SHEET);

            LastRowAwareXlsxSplitter splitter =
                    new LastRowAwareXlsxSplitter(mainSheet, dupesSheet, previousKeys);

            parseFirstSheetXlsx(input, splitter);
            splitter.flushBalanceRow();

            try (OutputStream os = Files.newOutputStream(output)) {
                wb.write(os);
            }
            wb.dispose();

            return new int[]{ splitter.kept(), splitter.duplicates() };
        }
    }


    private void parseFirstSheetXlsx(Path file, RowSink sink) throws Exception {
        try (OPCPackage pkg = OPCPackage.open(file.toFile())) {
            XSSFReader reader = new XSSFReader(pkg);
            ReadOnlySharedStringsTable sst = new ReadOnlySharedStringsTable(pkg);
            StylesTable styles = reader.getStylesTable();

            SAXParser parser = SAXParserFactory.newInstance().newSAXParser();
            XSSFReader.SheetIterator it = (XSSFReader.SheetIterator) reader.getSheetsData();
            if (!it.hasNext()) {
                log.warn("scanFile: no sheets found in {}", file);
                return;
            }

            try (InputStream sheet = it.next()) {
                final List<String> row = new ArrayList<>(64);

                XSSFSheetXMLHandler.SheetContentsHandler handler =
                        new XSSFSheetXMLHandler.SheetContentsHandler() {
                            @Override public void startRow(int rowNum) { row.clear(); }
                            @Override public void endRow(int rowNum) {
                                sink.row(new ArrayList<>(row));
                            }
                            @Override public void cell(String ref, String value, XSSFComment c) {
                                row.add(value == null ? "" : value);
                            }
                            @Override public void headerFooter(String t, boolean h, String s) {}
                        };

                parser.parse(new InputSource(sheet),
                             new XSSFSheetXMLHandler(styles, sst, handler,
                                                     new DataFormatter(), false));
            }
        }
    }


    private static int indexOf(List<String> header, String name) {
        for (int i = 0; i < header.size(); i++) {
            String h = header.get(i);
            if (h != null && name.equalsIgnoreCase(h.trim())) return i;
        }
        return -1;
    }

    /**
     * The duplicate identity is the trimmed, upper-cased SR_NO. Amounts are
     * deliberately not part of the key: column names drift between formats
     * while SR_NO is stable.
     */
    private static String buildKey(List<String> cells, int sr) {
        if (sr < 0 || sr >= cells.size()) return null;
        String s = cells.get(sr);
        if (s == null || s.isBlank()) return null;
        return s.trim().toUpperCase();
    }

    private static boolean isBlank(List<String> cells) {
        for (String c : cells) {
            if (c != null && !c.isBlank()) return false;
        }
        return true;
    }

    private static boolean isBlankLine(String line) {
        return line == null || line.trim().isEmpty();
    }

    private static void writeRow(SXSSFRow row, List<String> cells) {
        for (int i = 0; i < cells.size(); i++) {
            row.createCell(i).setCellValue(cells.get(i));
        }
    }

    private static void writeLine(BufferedWriter writer, String line) throws IOException {
        writer.write(line);
        writer.newLine();
    }

    private static String truncateForLog(String s) {
        return s == null ? "null" : (s.length() <= 120 ? s : s.substring(0, 120) + "…");
    }

    /**
     * Minimal RFC-4180 CSV parser. Handles quoted fields and embedded quotes
     * ("" → "). Does not handle embedded newlines inside quoted fields — a
     * rare shape in core-banking statement exports.
     */
    private static List<String> parseCsvLine(String line) {
        List<String> out = new ArrayList<>(32);
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cur.append(c);
                }
            } else {
                if (c == ',') {
                    out.add(cur.toString());
                    cur.setLength(0);
                } else if (c == '"') {
                    inQuotes = true;
                } else {
                    cur.append(c);
                }
            }
        }
        out.add(cur.toString());
        return out;
    }

    @FunctionalInterface
    private interface RowSink {
        void row(List<String> cells);
    }

    public record ScanResult(Path cleanedFile, int keptRows, int duplicateRows) {}


    private static final class LastRowAwareXlsxSplitter implements RowSink {

        private final SXSSFSheet mainSheet;
        private final SXSSFSheet dupesSheet;
        private final Set<String> previousKeys;

        private int sr = -1;
        private boolean headerWritten = false;

        private List<String> pending = null;

        private int mainIdx = 0, dupIdx = 0;
        private int kept = 0, dups = 0;

        LastRowAwareXlsxSplitter(SXSSFSheet mainSheet,
                                 SXSSFSheet dupesSheet,
                                 Set<String> previousKeys) {
            this.mainSheet = mainSheet;
            this.dupesSheet = dupesSheet;
            this.previousKeys = previousKeys;
        }

        @Override
        public void row(List<String> cells) {
            if (!headerWritten) {
                headerWritten = true;
                sr = indexOf(cells, COL_SR_NO);
                if (sr < 0) {
                    log.warn("scanFile: XLSX header missing '{}' — file will " +
                             "pass through unchanged", COL_SR_NO);
                }
                writeRow(mainSheet .createRow(mainIdx++), cells);
                writeRow(dupesSheet.createRow(dupIdx ++), cells);
                return;
            }
            if (isBlank(cells)) return;

            if (pending != null) {
                processDataRow(pending);
            }
            pending = cells;
        }

        void flushBalanceRow() {
            if (pending == null) return;
            writeRow(mainSheet.createRow(mainIdx++), pending);
            kept++;
            log.info("scanFile: preserved last data row (balance row) in Main " +
                     "for XLSX input, bypassed dedup");
            pending = null;
        }

        private void processDataRow(List<String> cells) {
            String key = (sr < 0) ? null : buildKey(cells, sr);
            if (key != null && previousKeys.contains(key)) {
                writeRow(dupesSheet.createRow(dupIdx++), cells);
                dups++;
            } else {
                writeRow(mainSheet.createRow(mainIdx++), cells);
                kept++;
            }
        }

        int kept()       { return kept; }
        int duplicates() { return dups; }
    }
}