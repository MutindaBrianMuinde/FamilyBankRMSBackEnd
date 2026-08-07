package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders;

import co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto.MoneyGamDailySummaryRecord;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileCorruptedException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.GlobalFileReaderUtilities;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.util.IOUtils;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

@Slf4j
@Service
public class MoneyGramDailySummaryFileReader {

    private final FileConfigRepository fileConfigRepository;
    private final ModuleTypeRepo moduleTypeRepo;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final SourceLocationRepository sourceLocationRepository;
    private final TransactionFilePreview transactionFilePreview;
    private final GlobalFileReaderUtilities fileReaderUtilities;

    public MoneyGramDailySummaryFileReader(FileConfigRepository fileConfigRepository, ModuleTypeRepo moduleTypeRepo, GlMaintenanceRepository glMaintenanceRepository, SourceLocationRepository sourceLocationRepository, TransactionFilePreview transactionFilePreview, GlobalFileReaderUtilities fileReaderUtilities) {
        this.fileConfigRepository = fileConfigRepository;
        this.moduleTypeRepo = moduleTypeRepo;
        this.glMaintenanceRepository = glMaintenanceRepository;
        this.sourceLocationRepository = sourceLocationRepository;
        this.transactionFilePreview = transactionFilePreview;
        this.fileReaderUtilities = fileReaderUtilities;
    }

    public List<MoneyGamDailySummaryRecord> readMoneyGramDailySummaryFiles(SourceType sourceType, Long glMaintenanceId, String reconDate) {
        List<MoneyGamDailySummaryRecord> allRecords = new ArrayList<>();
        List<FileConfig> reconFileConfigs = fileConfigRepository.findAllByGlMaintenanceIdAndFileType(glMaintenanceId, sourceType);
        if (reconFileConfigs.isEmpty()) {
            throw new ResourceNotFoundException(sourceType + " file for selected date not available for processing");
        }

        for (FileConfig reconFileConfig : reconFileConfigs) {
            SourceLocation sourceLocation = sourceLocationRepository.findByReconFileConfigId(reconFileConfig.getId())
                    .orElseThrow(() -> new RuntimeException(
                            sourceType + " file configuration not found"));

            String localPath = sourceLocation.getLocalPath();

            // Resolve path with placeholders if they exist
            if (localPath.contains("{")) {
                localPath = transactionFilePreview.resolvePath(localPath, reconDate, null);
                log.info("Resolved path from '{}' to '{}'", sourceLocation.getLocalPath(), localPath);
            }

            File fileDir = new File(localPath);
            if (!fileDir.isDirectory() || !fileDir.exists()) {
                throw new RuntimeException("Directory not found: " + fileDir.getAbsolutePath());
            }

            List<File> reconFiles;

            switch (reconFileConfig.getFileExtension().toLowerCase()) {
                case ".txt", ".csv", ".xml", ".xls", ".xlsx" -> {
                    reconFiles = transactionFilePreview.listMatchingFiles(fileDir, reconFileConfig, reconDate, null);
                }
                default -> throw new FileReaderException(
                        "Unsupported file extension: " + reconFileConfig.getFileExtension());
            }

            if (reconFiles.isEmpty()) {
                String resolvedFileName = transactionFilePreview.resolveFileName(reconFileConfig.getFileName(), reconDate, null);
                String dateStr = transactionFilePreview.formatFileDate(reconDate, reconFileConfig.getFileDateFormat());
                log.warn("No reconciliation file found. Pattern: '{}', Resolved: '{}', Date: '{}', Extension: '{}'",
                        reconFileConfig.getFileName(), resolvedFileName, dateStr, reconFileConfig.getFileExtension());
                throw new FileNotFoundException(String.format(
                        "No reconciliation file found for prefix %s, date %s, and extension %s",
                        resolvedFileName, dateStr, reconFileConfig.getFileExtension()));
            }

            for (File reconFile : reconFiles) {
                List<MoneyGamDailySummaryRecord> batch = processXLSXDailySummaryFile(reconFile, reconDate);
                allRecords.addAll(batch);
            }
        }
        return allRecords;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Column index constants (0-based): A=0 B=1 C=2 D=3 … N=13 O=14 Q=16
    // ─────────────────────────────────────────────────────────────────────────
    private static final int   COL_PRODUCT      = 1;          // B
    private static final int[] COLS_TRAN_DATE   = {1, 2};     // B, C
    private static final int   COL_TRAN_TYPE    = 3;          // D
    private static final int[] COLS_TRAN_COUNT  = {6, 7};     // G, H
    private static final int[] COLS_BASE_AMOUNT = {8, 9};     // I, J
    private static final int   COL_FEE_AMOUNT   = 10;         // K
    private static final int   COL_FX_REV_SHARE = 11;         // L
    private static final int[] COLS_COMM_AMOUNT = {12, 13};   // M, N
    private static final int   COL_ADJUSTMENTS  = 14;         // O
    private static final int   COL_TOTAL_AMOUNT = 16;         // Q
    static final int HEADER_ROWS_TO_SKIP = 5;
    private static final DataFormatter CELL_FORMATTER = new DataFormatter();

    private static final List<String> DATE_FORMATS = List.of(
            "MM/dd/yyyy", "MM-dd-yyyy", "dd/MM/yyyy", "dd-MM-yyyy",
            "yyyy-MM-dd", "d/M/yyyy",   "d-M-yyyy",   "yyyyMMdd",
            "dd MMM yyyy", "dd MMMM yyyy"
    );

    List<MoneyGamDailySummaryRecord> processXLSXDailySummaryFile(File file, String reconDate) {

        if (file == null || !file.exists()) {
            throw new FileNotFoundException(
                    "File not found: " + (file != null ? file.getAbsolutePath() : "null"));
        }
        if (!file.canRead()) {
            throw new FileReaderException("File is not readable: " + file.getAbsolutePath());
        }

        IOUtils.setByteArrayMaxOverride(1_073_741_824);
        List<MoneyGamDailySummaryRecord> records = new ArrayList<>();

        try (Workbook workbook = WorkbookFactory.create(new FileInputStream(file))) {

            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                throw new FileReaderException(
                        "Excel workbook '" + file.getName() + "' is empty or contains no sheets.");
            }

            LocalDate targetDate = LocalDate.parse(reconDate); // yyyy-MM-dd
            int lastRow = sheet.getLastRowNum();

            // ── Detect end-of-month: more than one "Product" block header means the file
            // ── covers multiple periods (commission payout blocks + final settlement block).
            int productBlockCount = 0;
            for (int i = 0; i <= lastRow; i++) {
                Row r = sheet.getRow(i);
                if (r == null) continue;
                String bv = readCell(r, 1), cv = readCell(r, 2);
                if ("product".equalsIgnoreCase(bv) || "product".equalsIgnoreCase(cv)) productBlockCount++;
            }
            boolean endOfMonth = productBlockCount > 1;

            log.info("Processing daily-summary XLSX '{}': {} row(s) total, {} Product block(s) — {} mode, reconDate='{}'",
                    file.getName(), lastRow + 1, productBlockCount,
                    endOfMonth ? "END-OF-MONTH (all Net Total rows aggregated)" : "normal", reconDate);

            // tranDate propagates forward within a matching block
            Date lastSeenDate   = null;
            boolean inMatchingBlock = false;
            // End-of-month: accumulate all Net Total amounts into one synthetic record
            BigDecimal eomNetTotal = BigDecimal.ZERO;
            int eomNetRowCount = 0;

            for (int rowIdx = 0; rowIdx <= lastRow; rowIdx++) {
                Row row = sheet.getRow(rowIdx);
                if (row == null) continue;

                // Detect a "Product" block-header row in col B or C — resets block state
                String bVal = readCell(row, 1);
                String cVal = readCell(row, 2);
                if ("product".equalsIgnoreCase(bVal) || "product".equalsIgnoreCase(cVal)) {
                    inMatchingBlock = false;
                    lastSeenDate    = null;
                    continue;
                }

                // A date in col B-C determines whether this row (and subsequent rows)
                // belong to the target date block
                Date rowDate = readDateCell(row, rowIdx, COLS_TRAN_DATE);
                if (rowDate != null) {
                    Calendar cal = Calendar.getInstance();
                    cal.setTime(rowDate);
                    LocalDate ld = LocalDate.of(
                            cal.get(Calendar.YEAR),
                            cal.get(Calendar.MONTH) + 1,
                            cal.get(Calendar.DAY_OF_MONTH));
                    inMatchingBlock = ld.equals(targetDate);
                    lastSeenDate    = rowDate;
                }

                // Normal day: skip rows outside the matching date block.
                // End-of-month: process all blocks to accumulate Net Total amounts.
                if (!inMatchingBlock && !endOfMonth) continue;

                String product  = readCell(row, COL_PRODUCT);
                String totalRaw = readCell(row, COL_TOTAL_AMOUNT);
                if (product == null || product.isBlank() || totalRaw == null || totalRaw.isBlank()) {
                    log.debug("Row {}: skipped – product='{}' totalAmount='{}'", rowIdx + 1, product, totalRaw);
                    continue;
                }

                if (endOfMonth) {
                    // End-of-month: accumulate Net Total rows from all blocks into a single
                    // aggregated amount — do NOT add individual records.
                    String dt = readCell(row, COL_TRAN_TYPE);
                    String effectiveType = (dt != null && !dt.isBlank()) ? dt : product;
                    if (effectiveType.toLowerCase(Locale.ENGLISH).contains("net")) {
                        BigDecimal rowNetAmt = parseAmount(row, rowIdx, "totalAmount", COL_TOTAL_AMOUNT);
                        if (rowNetAmt != null) {
                            // Overwrite — last Net Total row wins (= final daily-settlement block).
                            // Commission-period blocks appear first; their Net Totals are discarded
                            // because they do not participate in the daily reconciliation check.
                            eomNetTotal = rowNetAmt;
                            eomNetRowCount++;
                            log.debug("Row {}: end-of-month Net Total row '{}' amount={} (last seen, block {})",
                                    rowIdx + 1, effectiveType, rowNetAmt, eomNetRowCount);
                        }
                    }
                    // Skip all other rows in end-of-month mode
                    continue;
                }

                try {
                    records.add(extractDailySummaryRecord(row, rowIdx, lastSeenDate));
                } catch (FileCorruptedException e) {
                    throw e;
                } catch (FileReaderException e) {
                    throw new FileReaderException("Row " + (rowIdx + 1) + ": " + e.getMessage());
                }
            }

            // End-of-month: emit ONE synthetic Net Total record with the aggregated amount
            if (endOfMonth) {
                if (eomNetRowCount == 0) {
                    log.warn("End-of-month summary '{}': no Net Total rows found across {} block(s)", file.getName(), productBlockCount);
                } else {
                    records.add(MoneyGamDailySummaryRecord.builder()
                            .tranType("Net Total")
                            .totalAmount(eomNetTotal)
                            .build());
                    log.info("End-of-month summary '{}': aggregated {} Net Total row(s) from {} block(s) → single Net Total = {}",
                            file.getName(), eomNetRowCount, productBlockCount, eomNetTotal);
                }
            }

            log.info("Extracted {} daily-summary record(s) from '{}'", records.size(), file.getName());
            return records;

        } catch (FileNotFoundException | FileReaderException | FileCorruptedException e) {
            throw e;
        } catch (IOException e) {
            throw new FileReaderException(
                    "Cannot open file '" + file.getName() + "': " + e.getMessage());
        } catch (Exception e) {
            log.error("Unexpected error reading '{}'", file.getName(), e);
            throw new FileReaderException(
                    "Failed to process '" + file.getName() + "': " + e.getMessage());
        }
    }

    private MoneyGamDailySummaryRecord extractDailySummaryRecord(
            Row row, int rowIdx, Date tranDate) {

        // tranCount: columns G / H – numeric string; null for the Settlement (USD) row.
        Integer tranCount = parseTranCount(row, rowIdx);
        // Column D holds "Send"/"Receive"; for the "Net Total" / "Settlement Amount" rows
        // column D is blank — fall back to column B (product) so the engine can identify them.
        String tranType = readCell(row, COL_TRAN_TYPE);
        if (tranType == null || tranType.isBlank()) {
            tranType = readCell(row, COL_PRODUCT);
        }
        BigDecimal baseAmount  = parseAmount(row, rowIdx, "baseAmount",  COLS_BASE_AMOUNT);
        BigDecimal feeAmount   = parseAmount(row, rowIdx, "feeAmount",   COL_FEE_AMOUNT);
        BigDecimal fxRevShare  = parseAmount(row, rowIdx, "fxRevShare",  COL_FX_REV_SHARE);
        BigDecimal commAmount  = parseAmount(row, rowIdx, "commAmount",  COLS_COMM_AMOUNT);
        BigDecimal adjustments = parseAmount(row, rowIdx, "adjustments", COL_ADJUSTMENTS);
        BigDecimal totalAmount = parseAmount(row, rowIdx, "totalAmount", COL_TOTAL_AMOUNT);

        return MoneyGamDailySummaryRecord.builder()
                .tranDate(tranDate)
                .tranType(tranType)
                .tranCount(tranCount)
                .baseAmount(baseAmount)
                .feeAmount(feeAmount)
                .fxRevShare(fxRevShare)
                .commAmount(commAmount)
                .adjustments(adjustments)
                .totalAmount(totalAmount)
                .build();
    }

    private Integer parseTranCount(Row row, int rowIdx) {
        String raw = readFirstNonBlank(row, COLS_TRAN_COUNT);
        if (raw == null || raw.isBlank()) return null;

        String cleaned = raw.replaceAll("[,\\s]", "").replaceAll("[^0-9\\-]", "").trim();
        if (cleaned.isBlank()) {
            throw new FileCorruptedException(
                    "File corrupted: field 'tranCount' at row " + (rowIdx + 1) +
                    " contains a non-numeric value '" + raw + "'. Expected an integer.");
        }
        try {
            return Integer.parseInt(cleaned);
        } catch (NumberFormatException e) {
            throw new FileCorruptedException(
                    "File corrupted: cannot parse '" + raw + "' as an integer for field 'tranCount'" +
                    " at row " + (rowIdx + 1) + ".");
        }
    }

    private BigDecimal parseAmount(Row row, int rowIdx, String fieldName, int... cols) {
        String raw = readFirstNonBlank(row, cols);
        if (raw == null || raw.isBlank()) {
            return null;
        }

        String trimmed = raw.trim();

        // Detect negative in all common formats:
        boolean negative = trimmed.startsWith("-") || trimmed.endsWith("-") || (trimmed.startsWith("(") && trimmed.endsWith(")"));

        String digitsOnly = trimmed.replaceAll("[,\\s]", "").replaceAll("[^0-9.]", "").trim();

        if (digitsOnly.isBlank()) {
            throw new FileCorruptedException(
                    "File corrupted: field '" + fieldName + "' at row " + (rowIdx + 1) +
                    " contains a non-numeric value '" + raw + "'. Expected a numeric amount.");
        }

        try {
            BigDecimal value = new BigDecimal(digitsOnly);
            return negative ? value.negate() : value;
        } catch (NumberFormatException e) {
            throw new FileCorruptedException(
                    "File corrupted: cannot parse '" + raw + "' as a number for field '" +
                    fieldName + "' at row " + (rowIdx + 1) + ".");
        }
    }

    private Date parseDate(String raw, int rowIdx, String fieldName) {
        String value = raw.trim();
        for (String fmt : DATE_FORMATS) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(fmt, Locale.ENGLISH);
                sdf.setLenient(false);
                return sdf.parse(value);
            } catch (ParseException ignored) {
                // try next format
            }
        }
        throw new FileReaderException(
                "Invalid date value '" + value + "' for field '" + fieldName +
                "' at row " + (rowIdx + 1) +
                ". Accepted formats: dd/MM/yyyy, yyyy-MM-dd, dd-MM-yyyy, dd MMM yyyy, yyyyMMdd.");
    }

    private String readFirstNonBlank(Row row, int... cols) {
        for (int col : cols) {
            String value = readCell(row, col);
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private String readCell(Row row, int col) {
        if (row == null || col < 0) return null;
        Cell cell = row.getCell(col);
        if (cell == null) return null;

        CellType type = cell.getCellType() == CellType.FORMULA
                ? cell.getCachedFormulaResultType()
                : cell.getCellType();
        if (type == CellType.BLANK) return null;

        String value = CELL_FORMATTER.formatCellValue(cell).trim();
        return value.isBlank() ? null : value;
    }

    private Date readDateCell(Row row, int rowIdx, int... cols) {
        for (int col : cols) {
            if (row == null || col < 0) continue;
            Cell cell = row.getCell(col);
            if (cell == null) continue;

            CellType type = cell.getCellType() == CellType.FORMULA
                    ? cell.getCachedFormulaResultType()
                    : cell.getCellType();
            if (type == CellType.BLANK) continue;

            // Native Excel date – read local date to avoid timezone/locale day-month swap
            if (type == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
                return java.sql.Date.valueOf(cell.getLocalDateTimeCellValue().toLocalDate());
            }

            String raw = CELL_FORMATTER.formatCellValue(cell).trim();
            if (!raw.isBlank()) {
                try {
                    return parseDate(raw, rowIdx, "tranDate");
                } catch (FileReaderException ignored) {
                }
            }
        }
        return null;
    }
}
