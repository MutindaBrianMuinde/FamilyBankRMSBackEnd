package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelProvider;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.util.MimeTypeUtils;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Deterministic helpers shared by {@link GfrAiMappingService} and {@link GfrAiReadService}:
 * file decoding, delimiter/grid detection, value-shape classification, chunking, image
 * preparation, JSON salvage and model-call plumbing. Everything here is plain Java so the
 * AI model only ever sees the part of the job that genuinely needs it.
 */
final class GfrAiSupport {

    static final int MAX_IMAGE_WIDTH = 1500;
    static final int PDF_RENDER_DPI = 150;
    /** Kept identical in every Ollama request: changing num_ctx between calls forces a model reload. */
    static final int OLLAMA_NUM_CTX = 8192;
    /** Fixed seed so repeated reads of the same image transcribe the same way. */
    static final int OLLAMA_SEED = 42;

    private GfrAiSupport() {}

    // ------------------------------------------------------------------ types

    enum Shape {
        EMPTY, DATE, TIME, AMOUNT, INTEGER, LONG_DIGITS, CODE, REF, TEXT;

        boolean dataLike() {
            return this == DATE || this == TIME || this == AMOUNT || this == INTEGER || this == LONG_DIGITS;
        }
    }

    enum Delim {
        COMMA(','), TAB('\t'), PIPE('|'), SEMICOLON(';'), UNIT_SEP('\u001F'), WHITESPACE('\0');

        final char ch;

        Delim(char ch) {
            this.ch = ch;
        }
    }

    /** rows keep one entry per source line (blank lines are empty lists) so positions stay meaningful. */
    record Grid(List<List<String>> rows, Delim delim, int width) {}

    record ModelOutput(String text, String finishReason) {}

    /** Provider call exceeded the configured cap; retrying immediately is pointless. */
    static final class ModelTimeoutException extends RuntimeException {
        ModelTimeoutException(String message) {
            super(message);
        }
    }

    // --------------------------------------------------------------- patterns

    private static final Pattern DATE_P = Pattern.compile(
            "^(?:\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}|\\d{1,2}[-/.]\\d{1,2}[-/.]\\d{2,4}"
                    + "|\\d{1,2}[-/ ][A-Za-z]{3,9}[-/ ,]+\\d{2,4}|[A-Za-z]{3,9}\\.? \\d{1,2},? \\d{2,4}"
                    + "|[A-Za-z]{3,9}\\.? \\d{4})"
                    + "(?:[ T,]+\\d{1,2}:\\d{2}(?::\\d{2}(?:\\.\\d+)?)?(?:\\s?[APap][Mm])?(?:Z|[+-]\\d{2}:?\\d{2})?)?$");
    private static final Pattern DATE8_P = Pattern.compile("^(?:19|20)\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])$");
    private static final Pattern TIME_P = Pattern.compile("^\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s?[APap][Mm])?$");
    private static final Pattern INTEGER_P = Pattern.compile("^\\d{1,6}$");
    private static final Pattern LONG_P = Pattern.compile("^\\d{7,}$");
    private static final Pattern CODE_P = Pattern.compile("^[A-Z]{2,4}$");
    private static final Pattern REF_P = Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d)\\S{4,40}$");
    private static final Pattern[] AMOUNT_PATTERNS = {
            Pattern.compile("^[(+-]?(?:[A-Za-z]{3}\\s?)?[(+-]?\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?\\)?(?:\\s?(?:CR|DR|Cr|Dr))?-?$"),
            Pattern.compile("^[(+-]?(?:[A-Za-z]{3}\\s?)?[(+-]?\\d{1,3}(?:\\.\\d{3})+,\\d{1,2}\\)?(?:\\s?(?:CR|DR|Cr|Dr))?-?$"),
            Pattern.compile("^[(+-]?(?:[A-Za-z]{3}\\s?)?[(+-]?\\d+[.,]\\d{1,4}\\)?(?:\\s?(?:CR|DR|Cr|Dr))?-?$"),
            Pattern.compile("^[+-]\\d+\\)?$"),
            Pattern.compile("^\\(\\d+\\)$"),
            Pattern.compile("^\\d+\\s?(?:CR|DR|Cr|Dr)$")
    };
    /** Excel-style rounded display (1.44E+09): the true digits were never printed, so the value is unverifiable. */
    static final Pattern SCIENTIFIC_P = Pattern.compile("^[+-]?(?:\\d+\\.?\\d*|\\.\\d+)[Ee][+-]?\\d+$");
    private static final Pattern START_DATE_P = Pattern.compile(
            "^\\s*(?:\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}|\\d{1,2}[-/. ](?:\\d{1,2}|[A-Za-z]{3,9})[-/. ,]+\\d{2,4})");
    private static final Pattern TOTAL_CELL_P = Pattern.compile(
            "(?i)^(grand\\s+total|totals?|sub\\s*total|(opening|closing)\\s+balance"
                    + "|(balance\\s+)?(b/?f|c/?f|brought\\s+forward|carried\\s+forward))\\W*$");
    private static final Pattern SCI_P = Pattern.compile("^-?\\d+(\\.\\d+)?[Ee][+-]?\\d+$");
    private static final Pattern SPACE_RUN_P = Pattern.compile(" {3,}");

    // ---------------------------------------------------------- value shapes

    static Shape shapeOf(String value) {
        if (value == null) return Shape.EMPTY;
        String s = value.trim();
        if (s.isEmpty()) return Shape.EMPTY;
        if (DATE_P.matcher(s).matches() || DATE8_P.matcher(s).matches()) return Shape.DATE;
        if (TIME_P.matcher(s).matches()) return Shape.TIME;
        if (INTEGER_P.matcher(s).matches()) return Shape.INTEGER;
        if (LONG_P.matcher(s).matches()) return Shape.LONG_DIGITS;
        for (Pattern p : AMOUNT_PATTERNS) {
            if (p.matcher(s).matches()) return Shape.AMOUNT;
        }
        if (CODE_P.matcher(s).matches()) return Shape.CODE;
        if (REF_P.matcher(s).matches()) return Shape.REF;
        return Shape.TEXT;
    }

    static boolean startsWithDate(String line) {
        return line != null && START_DATE_P.matcher(line).find();
    }

    static boolean isTotalLike(List<String> row) {
        for (String cell : row) {
            if (cell != null && !cell.isBlank() && TOTAL_CELL_P.matcher(cell.trim()).matches()) return true;
        }
        return false;
    }

    static int nonBlank(List<String> row) {
        int n = 0;
        for (String c : row) {
            if (c != null && !c.isBlank()) n++;
        }
        return n;
    }

    // ------------------------------------------------------- decoding / lines

    /** BOM-aware; falls back to windows-1252 when the bytes are not valid UTF-8. */
    static String decodeText(byte[] bytes) {
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
            return new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16BE);
        }
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE) {
            return new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16LE);
        }
        int off = bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB
                && (bytes[2] & 0xFF) == 0xBF ? 3 : 0;
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, off, bytes.length - off)).toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, off, bytes.length - off, Charset.forName("windows-1252"));
        }
    }

    static List<String> splitLines(String text) {
        return new ArrayList<>(text.lines().toList());
    }

    /** Drops blank lines, trims trailing space and collapses long space runs (saves tokens). */
    static List<String> prepLines(String text) {
        List<String> out = new ArrayList<>();
        for (String line : text.lines().toList()) {
            String t = line.stripTrailing();
            if (t.isBlank()) continue;
            out.add(SPACE_RUN_P.matcher(t).replaceAll("  "));
        }
        return out;
    }

    /**
     * True when at least a few lines split into three or more aligned columns
     * (gaps of 2+ spaces or tabs) — the layout a delimiter-based reader needs.
     * Single-space rows can never be split deterministically: the column gaps
     * are indistinguishable from the spaces inside cells.
     */
    static boolean looksLikeRows(List<String> lines) {
        int rowLike = 0;
        int considered = 0;
        for (String line : lines) {
            if (line == null || line.isBlank()) continue;
            if (++considered > 120) break;
            if (line.trim().split("[ \\u00A0]{2,}|\\t").length >= 3 && ++rowLike >= 3) return true;
        }
        return false;
    }

    // ---------------------------------------------------------- grid detection

    static List<String> splitLine(String line, Delim d) {
        List<String> out = new ArrayList<>();
        if (d == Delim.WHITESPACE) {
            for (String part : line.trim().split("\\s{2,}|\\t")) {
                out.add(part.trim());
            }
            return out;
        }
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
            } else if (c == '"' && cur.toString().isBlank()) {
                cur.setLength(0);
                inQuotes = true;
            } else if (c == d.ch) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString().trim());
        return out;
    }

    /**
     * Finds the delimiter that splits at least 70% of the (non-blank) lines into the same number
     * of columns. Returns null when the text is not a grid (free text, fixed layouts, scans).
     */
    static Grid detectGrid(List<String> lines, boolean allowWhitespace) {
        List<String> sample = new ArrayList<>();
        for (String l : lines) {
            if (l != null && !l.isBlank()) {
                sample.add(l);
                if (sample.size() >= 200) break;
            }
        }
        if (sample.size() < 2) return null;

        Delim best = null;
        double bestScore = 0;
        int bestWidth = 0;
        for (Delim d : Delim.values()) {
            if (d == Delim.WHITESPACE && !allowWhitespace) continue;
            Map<Integer, Integer> freq = new HashMap<>();
            for (String l : sample) {
                freq.merge(splitLine(l, d).size(), 1, Integer::sum);
            }
            int modal = 0;
            int modalCount = 0;
            for (Map.Entry<Integer, Integer> e : freq.entrySet()) {
                if (e.getValue() > modalCount || (e.getValue() == modalCount && e.getKey() > modal)) {
                    modal = e.getKey();
                    modalCount = e.getValue();
                }
            }
            double consistency = modalCount / (double) sample.size();
            int minWidth = (d == Delim.COMMA || d == Delim.WHITESPACE) ? 3 : 2;
            if (modal < minWidth || consistency < 0.7) continue;
            double score = consistency * Math.min(modal, 12) * (d == Delim.WHITESPACE ? 0.8 : 1.0);
            if (score > bestScore) {
                best = d;
                bestScore = score;
                bestWidth = modal;
            }
        }
        if (best == null) return null;
        List<List<String>> rows = new ArrayList<>(lines.size());
        for (String l : lines) {
            rows.add(l == null || l.isBlank() ? List.of() : splitLine(l, best));
        }
        return new Grid(rows, best, bestWidth);
    }

    // ---------------------------------------------------------------- Excel

    /** Reads the largest visible sheet. Row positions are preserved (empty rows are empty lists). */
    static List<List<String>> excelRows(byte[] bytes, int maxRows, int maxCols) throws IOException {
        try (InputStream in = new ByteArrayInputStream(bytes); Workbook wb = WorkbookFactory.create(in)) {
            Sheet best = null;
            int bestRows = 0;
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                if (wb.isSheetHidden(i) || wb.isSheetVeryHidden(i)) continue;
                Sheet s = wb.getSheetAt(i);
                if (s.getPhysicalNumberOfRows() > bestRows) {
                    best = s;
                    bestRows = s.getPhysicalNumberOfRows();
                }
            }
            if (best == null) return List.of();
            DataFormatter fmt = new DataFormatter();
            FormulaEvaluator evaluator = wb.getCreationHelper().createFormulaEvaluator();
            int last = Math.min(best.getLastRowNum(), maxRows - 1);
            List<List<String>> rows = new ArrayList<>(last + 1);
            for (int r = 0; r <= last; r++) {
                Row row = best.getRow(r);
                if (row == null) {
                    rows.add(List.of());
                    continue;
                }
                int lastCell = Math.min((int) row.getLastCellNum(), maxCols);
                List<String> cells = new ArrayList<>(Math.max(lastCell, 0));
                for (int c = 0; c < lastCell; c++) {
                    cells.add(cellText(row.getCell(c), fmt, evaluator));
                }
                int end = cells.size();
                while (end > 0 && cells.get(end - 1).isEmpty()) end--;
                rows.add(new ArrayList<>(cells.subList(0, end)));
            }
            return rows;
        }
    }

    private static String cellText(Cell cell, DataFormatter fmt, FormulaEvaluator evaluator) {
        if (cell == null) return "";
        String s;
        try {
            s = fmt.formatCellValue(cell, evaluator);
        } catch (Exception e) {
            s = cell.toString();
        }
        if (s == null) return "";
        s = s.trim();
        if (SCI_P.matcher(s).matches()) {
            try {
                s = new BigDecimal(s).toPlainString();
            } catch (NumberFormatException ignored) {
                // keep as is
            }
        }
        return s;
    }

    // ------------------------------------------------------------------ PDF

    /** Layout-preserving text per page (sorted by position keeps table columns aligned). */
    static List<String> pdfPageTexts(PDDocument doc, int maxPages) throws IOException {
        int pages = Math.min(doc.getNumberOfPages(), maxPages);
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setSortByPosition(true);
        List<String> out = new ArrayList<>(pages);
        for (int p = 1; p <= pages; p++) {
            stripper.setStartPage(p);
            stripper.setEndPage(p);
            out.add(stripper.getText(doc));
        }
        return out;
    }

    static byte[] renderPdfPage(PDFRenderer renderer, int pageIndex) throws IOException {
        return renderPdfPage(renderer, pageIndex, PDF_RENDER_DPI);
    }

    static byte[] renderPdfPage(PDFRenderer renderer, int pageIndex, int dpi) throws IOException {
        BufferedImage img = renderer.renderImageWithDPI(pageIndex, dpi, ImageType.RGB);
        return toPng(normalize(img));
    }

    // ---------------------------------------------- deterministic PDF table

    private record PdfGlyph(char c, double x, double y, double h, double adv) {}

    private record PdfWord(String text, double start, double end) {
        double center() {
            return (start + end) / 2;
        }
    }

    /**
     * Deterministic table extraction from a PDF text layer — no model call. These statements are
     * drawn as whole row segments with mid-word repositioning, so words are rebuilt from individual
     * character advances and intra-line gaps are measured against the document's own space width,
     * never a fixed point threshold. Column zones come from the page's header line (word centers),
     * which keeps cells together even when amount columns are right-aligned (starts vary, centers
     * stay put). Returns null when the document has no usable text layer (scanned PDF) so the
     * caller falls back to the vision path. Row filtering (headers, titles, totals) is left to the
     * caller's selectTransactionRows.
     */
    static List<List<String>> pdfGridRows(byte[] pdfBytes) {
        List<List<List<PdfWord>>> pageLines = new ArrayList<>();
        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            int pages = doc.getNumberOfPages();
            if (pages == 0) return null;
            for (int p = 0; p < pages; p++) {
                List<PdfGlyph> glyphs = new ArrayList<>();
                PDFTextStripper stripper = new PDFTextStripper() {
                    @Override
                    protected void processTextPosition(TextPosition tp) {
                        String u = tp.getUnicode();
                        if (u == null || u.isEmpty()) return;
                        float[] widths = tp.getIndividualWidths();
                        float total = Math.max(0f, tp.getWidthDirAdj());
                        float x = tp.getXDirAdj();
                        for (int i = 0; i < u.length(); i++) {
                            float adv = (widths != null && widths.length == u.length())
                                    ? widths[i] : total / Math.max(1, u.length());
                            glyphs.add(new PdfGlyph(u.charAt(i), x, tp.getYDirAdj(), tp.getHeightDir(), adv));
                            x += adv;
                        }
                    }
                };
                stripper.setSortByPosition(true);
                stripper.setStartPage(p + 1);
                stripper.setEndPage(p + 1);
                try {
                    stripper.getText(doc);
                } catch (IOException e) {
                    return null;
                }
                pageLines.add(glyphsToLines(glyphs));
            }
        } catch (Exception e) {
            return null;
        }
        if (pageLines.stream().allMatch(List::isEmpty)) return null;

        List<Double> zoneCenters = headerZoneCenters(pageLines);
        List<List<String>> rows = new ArrayList<>();
        for (List<List<PdfWord>> lines : pageLines) {
            for (List<PdfWord> line : lines) {
                if (zoneCenters.isEmpty()) {
                    rows.add(line.stream().map(PdfWord::text).toList());
                } else {
                    List<StringBuilder> cells = new ArrayList<>(zoneCenters.size());
                    for (int i = 0; i < zoneCenters.size(); i++) cells.add(new StringBuilder());
                    for (PdfWord w : line) {
                        int col = nearestZone(zoneCenters, w.center());
                        if (cells.get(col).length() > 0) cells.get(col).append(' ');
                        cells.get(col).append(w.text);
                    }
                    rows.add(cells.stream().map(StringBuilder::toString).toList());
                }
            }
        }
        return rows;
    }

    /** Clusters glyphs into lines (y) and words (x, space-aware). */
    private static List<List<PdfWord>> glyphsToLines(List<PdfGlyph> glyphs) {
        List<Double> heights = new ArrayList<>(glyphs.size());
        List<Double> spaces = new ArrayList<>();
        for (PdfGlyph g : glyphs) {
            heights.add(g.h());
            if (g.c() == ' ') spaces.add(g.adv());
        }
        double medianH = median(heights);
        double spaceAdv = spaces.isEmpty() ? 0 : median(spaces);
        double lineTol = Math.max(1.5, medianH * 0.5);
        double wordGapTol = spaceAdv > 0 ? spaceAdv * 0.55 : medianH * 0.35;

        glyphs.sort(java.util.Comparator.comparingDouble(PdfGlyph::y).thenComparingDouble(PdfGlyph::x));
        List<List<PdfGlyph>> lines = new ArrayList<>();
        List<PdfGlyph> current = new ArrayList<>();
        double lineY = 0;
        for (PdfGlyph g : glyphs) {
            if (current.isEmpty() || Math.abs(g.y() - lineY) <= lineTol) {
                if (current.isEmpty()) lineY = g.y();
                current.add(g);
            } else {
                lines.add(current);
                current = new ArrayList<>();
                lineY = g.y();
                current.add(g);
            }
        }
        if (!current.isEmpty()) lines.add(current);

        List<List<PdfWord>> out = new ArrayList<>(lines.size());
        for (List<PdfGlyph> line : lines) {
            line.sort(java.util.Comparator.comparingDouble(PdfGlyph::x));
            List<PdfWord> words = new ArrayList<>();
            StringBuilder sb = new StringBuilder();
            double ws = 0;
            double we = 0;
            PdfGlyph prev = null;
            for (PdfGlyph g : line) {
                if (g.c() == ' ') {
                    if (sb.length() > 0) {
                        words.add(new PdfWord(sb.toString(), ws, we));
                        sb.setLength(0);
                    }
                    prev = g;
                    continue;
                }
                if (prev != null && sb.length() > 0 && g.x() - (prev.x() + prev.adv()) > wordGapTol) {
                    words.add(new PdfWord(sb.toString(), ws, we));
                    sb.setLength(0);
                }
                if (sb.length() == 0) ws = g.x();
                sb.append(g.c());
                we = g.x() + g.adv();
                prev = g;
            }
            if (sb.length() > 0) words.add(new PdfWord(sb.toString(), ws, we));
            out.add(words);
        }
        return out;
    }

    /**
     * Column zone centers from the table's header line. The table body is the longest run of
     * consecutive data lines (lines carrying a date- or amount-shaped word); its header is the
     * nearest preceding all-text line with at least two words. Anchoring on the longest run
     * skips summary blocks, whose own label row would otherwise masquerade as the column header.
     * Empty when no recognizable header exists — the caller then falls back to line words as cells.
     */
    private static List<Double> headerZoneCenters(List<List<List<PdfWord>>> pageLines) {
        for (List<List<PdfWord>> lines : pageLines) {
            boolean[] data = new boolean[lines.size()];
            for (int i = 0; i < lines.size(); i++) {
                data[i] = isDataLine(lines.get(i));
            }
            int runStart = -1;
            int bestLen = 0;
            int i = 0;
            while (i < data.length) {
                if (!data[i]) {
                    i++;
                    continue;
                }
                int j = i;
                while (j < data.length && data[j]) j++;
                if (j - i > bestLen) {
                    bestLen = j - i;
                    runStart = i;
                }
                i = j;
            }
            if (runStart <= 0 || bestLen < 3) continue;
            for (int k = runStart - 1; k >= 0; k--) {
                List<PdfWord> line = lines.get(k);
                if (line.size() < 2) {
                    if (line.isEmpty()) continue;
                    break; // a non-text line sits between header and table — no clean header here
                }
                if (isDataLine(line) || !allTextLike(line)) break;
                List<Double> centers = new ArrayList<>(line.size());
                for (PdfWord w : line) centers.add(w.center());
                centers.sort(Double::compareTo);
                return centers;
            }
        }
        return List.of();
    }

    private static boolean isDataLine(List<PdfWord> line) {
        if (line.size() < 2) return false;
        for (PdfWord w : line) {
            Shape s = shapeOf(w.text());
            // INTEGER counts too: a date like "Oct 2026" arrives split into "Oct" + "2026" and
            // amounts like "300" are integer-shaped on their own.
            if (s == Shape.DATE || s == Shape.AMOUNT || s == Shape.INTEGER || s == Shape.LONG_DIGITS) return true;
        }
        return false;
    }

    private static boolean allTextLike(List<PdfWord> line) {
        for (PdfWord w : line) {
            Shape s = shapeOf(w.text());
            if (s == Shape.DATE || s == Shape.AMOUNT || s == Shape.INTEGER || s == Shape.LONG_DIGITS) return false;
        }
        return true;
    }

    private static int nearestZone(List<Double> centers, double x) {
        int best = 0;
        double bestDist = Math.abs(x - centers.get(0));
        for (int i = 1; i < centers.size(); i++) {
            double d = Math.abs(x - centers.get(i));
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    private static double median(List<Double> values) {
        if (values.isEmpty()) return 0;
        List<Double> sorted = new ArrayList<>(values);
        sorted.sort(Double::compareTo);
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
    }

    // --------------------------------------------------------------- images

    /** PNG / JPEG / GIF / BMP detection by magic bytes. */
    static String detectImageFormat(byte[] bytes) {
        if (bytes == null || bytes.length < 4) return null;
        if (bytes[0] == (byte) 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') return "png";
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) return "jpeg";
        if (bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F') return "gif";
        if (bytes[0] == 'B' && bytes[1] == 'M') return "bmp";
        return null;
    }

    /** Validates, flattens onto white, downsizes to MAX_IMAGE_WIDTH and re-encodes as PNG. */
    static byte[] prepareImage(byte[] bytes) {
        String format = detectImageFormat(bytes);
        if (format == null) {
            throw new IllegalArgumentException("The file is not a readable image (no PNG/JPEG/GIF/BMP signature found). "
                    + "Convert it to PNG or JPG and try again.");
        }
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            if (img == null) {
                throw new IllegalArgumentException("The " + format + " image could not be decoded. Convert it to PNG and try again.");
            }
            return toPng(normalize(img));
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Could not prepare the image for the vision model: " + e.getMessage(), e);
        }
    }

    private static BufferedImage normalize(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        if (w > MAX_IMAGE_WIDTH) {
            h = Math.max(1, (int) Math.round(h * (MAX_IMAGE_WIDTH / (double) w)));
            w = MAX_IMAGE_WIDTH;
        }
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(img, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    static byte[] toPng(BufferedImage img) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (!ImageIO.write(img, "png", out)) {
                throw new IllegalStateException("No PNG image writer available.");
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not encode the image: " + e.getMessage(), e);
        }
    }

    /** Splits a page image into top/bottom halves at the emptiest scanline near the middle.
     *  Each half carries its ink ratio so blank areas stop the empty-answer recovery immediately. */
    static ImageBand[] splitImage(byte[] png) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
            if (img == null || img.getHeight() < 100) return null;
            int h = img.getHeight();
            int cut = Math.max(1, Math.min(h - 1, emptiestScanline(img, (int) (h * 0.4), (int) (h * 0.6))));
            BufferedImage top = img.getSubimage(0, 0, img.getWidth(), cut);
            BufferedImage bottom = img.getSubimage(0, cut, img.getWidth(), h - cut);
            return new ImageBand[]{new ImageBand(toPng(top), inkRatio(top), countTextRows(top, 0)),
                    new ImageBand(toPng(bottom), inkRatio(bottom), countTextRows(bottom, 0))};
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Splits a page image into {@code bands} horizontal strips, each boundary cut at the
     * emptiest scanline near its ideal position so no table row is sliced. Bands after the first
     * carry the page's column-header strip above them — without the headings every call guesses
     * column meanings afresh and rows drift between bands. Bands are strictly disjoint: no upward
     * overlap, because an overlapped row would be transcribed twice and a genuine duplicate in the
     * source is indistinguishable from the re-read. Each band reports the ink ratio of its raw
     * pixels so callers can tell a genuinely empty band from one the model wrongly skipped. Falls
     * back to the whole image (single band) when the image is too small or anything goes wrong.
     */
    static ImageBand[] bandImage(byte[] png, int bands) {
        BufferedImage img;
        try {
            img = ImageIO.read(new ByteArrayInputStream(png));
        } catch (Exception e) {
            return new ImageBand[]{new ImageBand(png, -1, -1)};
        }
        if (img == null) return new ImageBand[]{new ImageBand(png, -1, -1)};
        try {
            if (bands <= 1 || img.getHeight() < bands * 100) {
                return new ImageBand[]{new ImageBand(png, inkRatio(img), countTextRows(img, 0))};
            }
            int h = img.getHeight();
            int w = img.getWidth();
            int reach = Math.max(10, (int) (h * 0.06));
            List<Integer> cuts = new ArrayList<>(bands - 1);
            for (int b = 1; b < bands; b++) {
                int ideal = (int) (h * b / (double) bands);
                int from = Math.max(0, ideal - reach);
                int to = Math.min(h - 1, ideal + reach);
                cuts.add(Math.max(1, Math.min(h - 1, emptiestScanline(img, from, to))));
            }
            for (int b = 1; b < cuts.size(); b++) {
                if (cuts.get(b) <= cuts.get(b - 1)) cuts.set(b, Math.min(h - 1, cuts.get(b - 1) + 1));
            }
            int headerBottom = headerBottom(img);
            ImageBand[] out = new ImageBand[bands];
            int top = 0;
            for (int b = 0; b < bands; b++) {
                int bottom = (b < bands - 1) ? cuts.get(b) : h;
                BufferedImage raw = img.getSubimage(0, top, w, Math.max(1, bottom - top));
                double ink = inkRatio(raw);
                // The first band's count starts below the detected header (title + column
                // headings): the model is told to skip headers, so counting them would always
                // flag a mismatch.
                int rows = countTextRows(raw, (b == 0 && headerBottom > 0) ? headerBottom : 0);
                BufferedImage strip = (b > 0 && headerBottom > 0) ? withHeaderStamp(img, headerBottom, raw) : raw;
                out[b] = new ImageBand(toPng(strip), ink, rows);
                top = bottom;
            }
            return out;
        } catch (Exception e) {
            return new ImageBand[]{new ImageBand(png, -1, -1)};
        }
    }

    /** One band of a page image: the PNG, the dark-pixel ratio of its raw pixels
     *  (-1 when unknown), and the pixel-counted printed-row count (-1 when unknown). */
    record ImageBand(byte[] png, double inkRatio, int textRows) {}

    /** Median distance between inked rows in the table body, scaled to a safe overlap (6–40px). */
    private static int bandOverlap(BufferedImage img) {
        int h = img.getHeight();
        int w = img.getWidth();
        int from = (int) (h * 0.3);
        int to = (int) (h * 0.8);
        List<Integer> pitches = new ArrayList<>();
        int lastInk = -1;
        for (int y = from; y < to; y++) {
            if (inkedPixels(img, y, w) >= 2) {
                if (lastInk >= 0 && y - lastInk >= 4) pitches.add(y - lastInk);
                lastInk = y;
            }
        }
        if (pitches.isEmpty()) return 12;
        pitches.sort(Integer::compareTo);
        return Math.max(6, Math.min(40, (int) (pitches.get(pitches.size() / 2) * 0.6)));
    }

    /**
     * Counts printed text rows at or below {@code fromY}. Rows are runs of inked scanlines
     * (min height 3px, at least 2 dark samples per row) with gaps up to 2px bridged; only the
     * largest group of rows separated by no more than twice the row pitch is counted, so
     * isolated summary or legend lines below the table do not inflate the count. -1 when no
     * rows are visible. The count is compared against the model's parsed rows to catch bands
     * the model skipped or padded — it can never prove rows exist (ink lies), so a mismatch is
     * retried once and then loudly warned about, never silently accepted.
     */
    static int countTextRows(BufferedImage img, int fromY) {
        int h = img.getHeight();
        int w = img.getWidth();
        List<int[]> clusters = new ArrayList<>();
        int start = -1;
        int gap = 0;
        for (int y = Math.max(0, fromY); y < h; y++) {
            if (inkedPixels(img, y, w) >= 2) {
                if (start < 0) start = y;
                gap = 0;
            } else if (start >= 0 && ++gap > 2) {
                clusters.add(new int[]{start, y - gap});
                start = -1;
                gap = 0;
            }
        }
        if (start >= 0) clusters.add(new int[]{start, h - 1});
        clusters.removeIf(c -> c[1] - c[0] + 1 < 3);
        if (clusters.isEmpty()) return -1;
        int pitch = bandOverlap(img) * 2;
        int best = 1;
        int run = 1;
        for (int i = 1; i < clusters.size(); i++) {
            if (clusters.get(i)[0] - clusters.get(i - 1)[1] <= pitch) {
                run++;
                if (run > best) best = run;
            } else {
                run = 1;
            }
        }
        return best;
    }

    /**
     * Bottom of the page's column-header block: ink clusters (row-gap tolerance 3) in the top 30%
     * of the page, ending at the second cluster (title line + header line) and capped at 25% of
     * the page height. 0 when no header could be located.
     */
    private static int headerBottom(BufferedImage img) {
        int h = img.getHeight();
        int w = img.getWidth();
        int scanTo = Math.max(1, (int) (h * 0.30));
        List<int[]> clusters = new ArrayList<>();
        int start = -1;
        int gap = 0;
        for (int y = 0; y < scanTo; y++) {
            if (inkedPixels(img, y, w) >= 2) {
                if (start < 0) start = y;
                gap = 0;
            } else if (start >= 0 && ++gap > 3) {
                clusters.add(new int[]{start, y - gap});
                start = -1;
                gap = 0;
            }
        }
        if (start >= 0) clusters.add(new int[]{start, scanTo - 1});
        if (clusters.isEmpty()) return 0;
        int bottom = (clusters.size() >= 2 ? clusters.get(1) : clusters.get(0))[1];
        return Math.min(bottom + 1, (int) (h * 0.25));
    }

    /** Stacks the page's header strip above a band with a small white gap so the cut between them is unmistakable. */
    private static BufferedImage withHeaderStamp(BufferedImage page, int headerBottom, BufferedImage strip) {
        int gap = 6;
        BufferedImage out = new BufferedImage(strip.getWidth(), headerBottom + gap + strip.getHeight(),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, out.getWidth(), out.getHeight());
        g.drawImage(page.getSubimage(0, 0, page.getWidth(), headerBottom), 0, 0, null);
        g.drawImage(strip, 0, headerBottom + gap, null);
        g.dispose();
        return out;
    }

    /** Fraction of sampled pixels darker than mid-grey; above ~0.002 the strip visibly contains print. */
    static double inkRatio(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        long dark = 0;
        long total = 0;
        for (int y = 0; y < h; y += 2) {
            for (int x = 0; x < w; x += 2) {
                total++;
                int rgb = img.getRGB(x, y);
                if ((((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF)) / 3 < 128) dark++;
            }
        }
        return total == 0 ? 0 : dark / (double) total;
    }

    private static int inkedPixels(BufferedImage img, int y, int w) {
        int dark = 0;
        for (int x = 0; x < w; x += 3) {
            int rgb = img.getRGB(x, y);
            if ((((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF)) / 3 < 200) dark++;
        }
        return dark;
    }

    private static int emptiestScanline(BufferedImage img, int from, int to) {
        int mid = (from + to) / 2;
        int best = mid;
        int bestDark = Integer.MAX_VALUE;
        for (int y = from; y <= to; y++) {
            int dark = 0;
            for (int x = 0; x < img.getWidth(); x += 3) {
                int rgb = img.getRGB(x, y);
                int lum = (((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF)) / 3;
                if (lum < 200) dark++;
            }
            if (dark < bestDark || (dark == bestDark && Math.abs(y - mid) < Math.abs(best - mid))) {
                best = y;
                bestDark = dark;
            }
        }
        return best;
    }

    // -------------------------------------------------------------- chunking

    /**
     * Groups lines into chunks of at most maxLines / maxChars. A chunk ends right before a line
     * that starts with a date when possible, so a transaction and its wrapped narration lines
     * are never separated.
     */
    static List<String> chunkLines(List<String> lines, int maxLines, int maxChars) {
        List<String> chunks = new ArrayList<>();
        int n = lines.size();
        int start = 0;
        while (start < n) {
            int end = start;
            int chars = 0;
            while (end < n && end - start < maxLines
                    && (end == start || chars + lines.get(end).length() + 1 <= maxChars)) {
                chars += lines.get(end).length() + 1;
                end++;
            }
            int cut = end;
            if (end < n) {
                int floor = start + (end - start) / 2;
                for (int j = end; j > floor; j--) {
                    if (startsWithDate(lines.get(j))) {
                        cut = j;
                        break;
                    }
                }
            }
            chunks.add(String.join("\n", lines.subList(start, cut)));
            start = cut;
        }
        return chunks;
    }

    // ----------------------------------------------------------------- JSON

    static String stripThinking(String raw) {
        if (raw == null) return "";
        String stripped = raw.replaceAll("(?is)<think>.*?</think>", " ");
        int lastClose = stripped.lastIndexOf("</think>");
        if (lastClose >= 0) {
            stripped = stripped.substring(lastClose + "</think>".length());
        }
        int firstOpen = stripped.indexOf("<think>");
        if (firstOpen >= 0) {
            stripped = stripped.substring(0, firstOpen);
        }
        stripped = stripped.replace("```json", " ").replace("```", " ");
        return stripped.trim();
    }

    /** Index of the bracket that closes the object/array starting at {@code start}, or -1. */
    static int findMatchingClose(String text, int start) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
            } else if (c == '"') {
                inString = true;
            } else if (c == '{' || c == '[') {
                depth++;
            } else if (c == '}' || c == ']') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    static String abbreviate(String text) {
        if (text == null) return "";
        String compact = text.replaceAll("\\s+", " ").trim();
        return compact.length() > 500 ? compact.substring(0, 500) + "…" : compact;
    }

    static String clip(String text, int max) {
        if (text == null) return "";
        return text.length() > max ? text.substring(0, max) : text;
    }

    static String normalizeKey(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    // ------------------------------------------------------- model plumbing

    static boolean isThinkingModel(String modelName) {
        if (modelName == null) return false;
        String name = modelName.toLowerCase(Locale.ROOT);
        return name.contains("qwen3") || name.contains("deepseek-r1")
                || name.contains("gpt-oss") || name.contains("magistral")
                || name.contains("reasoning") || name.contains("thinker");
    }

    private static boolean rejectsTemperature(String modelName) {
        if (modelName == null) return false;
        String n = modelName.toLowerCase(Locale.ROOT);
        return n.matches("^o[1-9].*") || n.contains("gpt-5") || n.contains("reasoner");
    }

    static String noThinkSuffix(AiModelConfig cfg) {
        return cfg != null && cfg.getProvider() == ModelProvider.OLLAMA && isThinkingModel(cfg.getName())
                ? "\n/no_think" : "";
    }

    /** Temperature 0 everywhere; JSON mode + thinking off + stable context window on Ollama. */
    static Prompt buildPrompt(List<Message> messages, AiModelConfig cfg, int numPredict, boolean json) {
        if (cfg == null) return new Prompt(messages);
        if (cfg.getProvider() == ModelProvider.OLLAMA) {
            var options = OllamaChatOptions.builder()
                    // Prompt-level options override model defaults, so the model name must be repeated.
                    .model(cfg.getName())
                    .numCtx(OLLAMA_NUM_CTX)
                    .numPredict(numPredict)
                    .temperature(0.0)
                    .seed(OLLAMA_SEED)
                    .keepAlive("30m");
            if (json) options.format("json");
            if (isThinkingModel(cfg.getName())) options.disableThinking();
            return new Prompt(messages, options.build());
        }
        if (!rejectsTemperature(cfg.getName())) {
            return new Prompt(messages, ChatOptions.builder().temperature(0.0).build());
        }
        return new Prompt(messages);
    }

    static ModelOutput call(ChatModel model, Prompt prompt) {
        ChatResponse response = model.call(prompt);
        String text = null;
        String finish = null;
        if (response != null && response.getResult() != null) {
            if (response.getResult().getOutput() != null) {
                text = response.getResult().getOutput().getText();
            }
            if (response.getResult().getMetadata() != null) {
                finish = response.getResult().getMetadata().getFinishReason();
            }
        }
        return new ModelOutput(text, finish);
    }

    /** Includes the provider's response body — the status line alone hides the actual reason. */
    static String describeFailure(Throwable t) {
        String body = null;
        Integer status = null;
        if (t instanceof org.springframework.web.reactive.function.client.WebClientResponseException wre) {
            body = wre.getResponseBodyAsString();
            status = wre.getStatusCode().value();
        } else if (t instanceof org.springframework.web.client.RestClientResponseException rre) {
            body = rre.getResponseBodyAsString();
            status = rre.getStatusCode().value();
        }
        String msg = t.getMessage();
        String detail = body != null && !body.isBlank() ? msg + " [body: " + body + "]" : msg;
        boolean gatewayTimeout = (status != null && status == 504)
                || (body != null && body.contains("Gateway Time-out"))
                || (msg != null && msg.contains("504"));
        if (gatewayTimeout) {
            return "504 Gateway Time-out from a proxy in front of the model server — the model took longer than "
                    + "the proxy allows and the connection was cut. Point the model's base URL directly at the "
                    + "model server (for Ollama: http://<host>:11434) in AI Assistant → Models instead of the "
                    + "gateway address. Original error: " + msg;
        }
        return detail;
    }

    /** True when re-sending the same payload cannot help (bad input or a 4xx from the provider). */
    static boolean isDeterministicInputError(Throwable t) {
        Throwable cur = t;
        int guard = 0;
        while (cur != null && guard++ < 8) {
            if (cur instanceof IllegalArgumentException) return true;
            if (cur instanceof org.springframework.web.reactive.function.client.WebClientResponseException wre
                    && wre.getStatusCode().is4xxClientError()) return true;
            if (cur instanceof org.springframework.web.client.HttpClientErrorException) return true;
            cur = cur.getCause();
        }
        return false;
    }

    static final String IMAGE_PNG = MimeTypeUtils.IMAGE_PNG_VALUE;
}