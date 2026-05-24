package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders;

import co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto.MoneyGramTransactionRecord;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.Branch;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.BranchRepository;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums.BranchType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileCorruptedException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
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
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class MoneyGramDailyActivityFileReader {

    // ── Transaction data columns ──────────────────────────────────────────────
    private static final int[] COLS_TRAN_DATE = {1, 2};        // B, C
    private static final int[] COLS_TRAN_ID = {3, 4, 5, 6};  // D, E, F, G
    private static final int[] COLS_TRAN_REF = {7, 8};        // H, I
    private static final int COL_TRAN_TYPE = 10;            // K
    private static final int COL_BASE_AMOUNT = 23;            // X
    private static final int[] COLS_FEE_AMOUNT = {24, 25, 26};  // Y, Z, AA
    private static final int[] COLS_COMM_AMOUNT = {32, 33};      // AG, AH
    private static final int COL_TOTAL_AMOUNT = 35;            // AJ
    // "Account Number" label: B-E (1-4), value: F-N (5-13)
    private static final int[] COLS_ACCT_LABEL = {1, 2, 3, 4};
    private static final int[] COLS_ACCT_VALUE = {5, 6, 7, 8, 9, 10, 11, 12, 13};
    // "Agent Name :" / "Legacy ID :" label: E-H (4-7)
    private static final int[] COLS_CTX_LABEL = {4, 5, 6, 7};
    private static final int[] COLS_BRANCH_VAL = {8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24};
    private static final int[] COLS_LEGACY_VAL = {8, 9, 10};
    private static final DataFormatter CELL_FORMATTER = new DataFormatter();
    private static final List<String> DATE_FORMATS = List.of(
            "dd/MM/yyyy", "dd-MM-yyyy", "yyyy-MM-dd", "MM/dd/yyyy",
            "d/M/yyyy", "d-M-yyyy", "yyyyMMdd", "dd MMM yyyy",
            "dd MMMM yyyy"
    );
    private final FileConfigRepository fileConfigRepository;
    private final SourceLocationRepository sourceLocationRepository;
    private final TransactionFilePreview transactionFilePreview;
    private final BranchRepository branchRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;

    public MoneyGramDailyActivityFileReader(FileConfigRepository fileConfigRepository,
                                            SourceLocationRepository sourceLocationRepository,
                                            TransactionFilePreview transactionFilePreview,
                                            BranchRepository branchRepository,
                                            GlMaintenanceRepository glMaintenanceRepository) {
        this.fileConfigRepository = fileConfigRepository;
        this.sourceLocationRepository = sourceLocationRepository;
        this.transactionFilePreview = transactionFilePreview;
        this.branchRepository = branchRepository;
        this.glMaintenanceRepository = glMaintenanceRepository;
    }

    /**
     * Returns a + b treating null as zero; returns null only when both operands are null.
     */
    private static BigDecimal safeAdd(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) return null;
        return (a != null ? a : BigDecimal.ZERO).add(b != null ? b : BigDecimal.ZERO);
    }

    public List<MoneyGramTransactionRecord> readMoneyGramActivityFiles(SourceType sourceType, Long glMaintenanceId, String reconDate) {
        List<MoneyGramTransactionRecord> allRecords = new ArrayList<>();
        List<FileConfig> reconFileConfigs = fileConfigRepository.findAllByGlMaintenanceIdAndFileType(glMaintenanceId, sourceType);
        if (reconFileConfigs.isEmpty()) {
            throw new ResourceNotFoundException(sourceType + " file for selected date not available for processing");
        }

        // Build legacyCode → branchCode map for the module so transaction records carry the branch code.
        Long moduleTypeId = glMaintenanceRepository.findById(glMaintenanceId)
                .map(GlMaintenance::getModuleType)
                .map(mt -> mt.getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "GL Maintenance not found: " + glMaintenanceId));

        List<Branch> branches = branchRepository.findAllByTypeAndModuleType_Id(BranchType.BRANCH, moduleTypeId);
        Map<String, String> accntBranchesMap = branches.stream()
                .filter(b -> b.getLegacyCode() != null && b.getBranchCode() != null)
                .collect(Collectors.toMap(
                        b -> b.getLegacyCode().trim().toUpperCase(),
                        b -> b.getBranchCode().trim().toUpperCase(),
                        (existing, duplicate) -> existing
                ));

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
                List<MoneyGramTransactionRecord> batch = processXLSXActivityFile(reconFile, accntBranchesMap, reconDate);
                allRecords.addAll(batch);
            }
        }
        return allRecords;
    }

    List<MoneyGramTransactionRecord> processXLSXActivityFile(File file, Map<String, String> accntBranchesMap, String reconDate) {

        if (file == null || !file.exists()) {
            throw new FileNotFoundException(
                    "File not found: " + (file != null ? file.getAbsolutePath() : "null"));
        }
        if (!file.canRead()) {
            throw new FileReaderException("File is not readable: " + file.getAbsolutePath());
        }


        IOUtils.setByteArrayMaxOverride(1_073_741_824);
        List<MoneyGramTransactionRecord> records = new ArrayList<>();

        try (Workbook workbook = WorkbookFactory.create(new FileInputStream(file))) {

            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                throw new FileReaderException(
                        "Excel workbook '" + file.getName() + "' is empty or contains no sheets.");
            }

            int lastRow = sheet.getLastRowNum();
            int dataStartRow = findDataStartRow(sheet, reconDate, file.getName());
            log.info("Processing XLSX '{}': data starts at row {} ({} data row(s))",
                    file.getName(), dataStartRow + 1, Math.max(0, lastRow - dataStartRow + 1));

            // All transactions within a section inherit these values.
            String currentAccountNumber = null;
            String currentBranchName = null;
            String currentLegacyId = null;

            for (int rowIdx = dataStartRow; rowIdx <= lastRow; rowIdx++) {
                Row row = sheet.getRow(rowIdx);
                if (row == null) continue;

                // ── Detect section-header rows and update context ─────────────────────
                String acctLabel = readFirstNonBlank(row, COLS_ACCT_LABEL);
                if (acctLabel != null && acctLabel.toLowerCase().contains("account number")) {
                    currentAccountNumber = readFirstNonBlank(row, COLS_ACCT_VALUE);
                    currentBranchName = null; // reset until Agent Name row appears
                    currentLegacyId = null; // reset until Legacy ID row appears
                    log.debug("Row {}: account-number section → '{}'", rowIdx + 1, currentAccountNumber);
                    continue;
                }

                String ctxLabel = readFirstNonBlank(row, COLS_CTX_LABEL);
                if (ctxLabel != null) {
                    String ctxLower = ctxLabel.toLowerCase();
                    if (ctxLower.contains("agent name")) {
                        currentBranchName = readFirstNonBlank(row, COLS_BRANCH_VAL);
                        log.debug("Row {}: branch-name → '{}'", rowIdx + 1, currentBranchName);
                        continue;
                    }
                    if (ctxLower.contains("legacy id")) {
                        currentLegacyId = readFirstNonBlank(row, COLS_LEGACY_VAL);
                        log.debug("Row {}: legacy-id → '{}'", rowIdx + 1, currentLegacyId);
                        continue;
                    }
                }

                // ── Guard: skip rows that are not real transactions i.e tranRef (H, I) must be present ───────────
                String tranRef = readFirstNonBlank(row, COLS_TRAN_REF);
                if (tranRef == null || tranRef.isBlank()) {
                    log.debug("Row {}: skipped – tranRef blank", rowIdx + 1);
                    continue;
                }

                // tranType (col K) distinguishes real transactions from metadata rows
                String tranType = readCell(row, COL_TRAN_TYPE);
                if (tranType == null || tranType.isBlank()) {
                    log.debug("Row {}: skipped – tranType blank [tranRef={}]", rowIdx + 1, tranRef);
                    continue;
                }

                try {
                    records.add(extractIMTRecord(
                            row, rowIdx, tranRef, tranType,
                            currentAccountNumber, currentBranchName, currentLegacyId,
                            accntBranchesMap));
                } catch (FileCorruptedException e) {
                    throw e;
                } catch (FileReaderException e) {
                    throw new FileReaderException("Row " + (rowIdx + 1) + ": " + e.getMessage());
                }
            }

            // ── Deduplicate by tranRef: sum amounts across rows with the same ref ──────
            // Typically occurs for SEN transactions where a second row carries excise duty amount only.
            LinkedHashMap<String, MoneyGramTransactionRecord> mergedMap = new LinkedHashMap<>();
            for (MoneyGramTransactionRecord r : records) {
                MoneyGramTransactionRecord existing = mergedMap.get(r.getTranRef());
                if (existing != null) {
                    log.debug("Merging duplicate tranRef '{}' — accumulating commAmount only", r.getTranRef());
                    mergedMap.put(r.getTranRef(), MoneyGramTransactionRecord.builder()
                            .tranDate(existing.getTranDate())
                            .tranId(existing.getTranId())
                            .tranRef(existing.getTranRef())
                            .legacyid(existing.getLegacyid())
                            .branchName(existing.getBranchName())
                            .branchCode(existing.getBranchCode())
                            .accountNumber(existing.getAccountNumber())
                            .tranType(existing.getTranType())
                            .baseAmount(existing.getBaseAmount())
                            .feeAmount(existing.getFeeAmount())
                            .commAmount(safeAdd(existing.getCommAmount(), r.getCommAmount()))
                            .build());
                } else {
                    mergedMap.put(r.getTranRef(), r);
                }
            }

            List<MoneyGramTransactionRecord> deduped = new ArrayList<>(mergedMap.values());
            log.info("Extracted {} raw row(s) from '{}' → {} record(s) after dedup by tranRef",
                    records.size(), file.getName(), deduped.size());
            return deduped;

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

    private MoneyGramTransactionRecord extractIMTRecord(
            Row row, int rowIdx,
            String tranRef, String tranType,
            String accountNumber, String branchName, String legacyId,
            Map<String, String> accntBranchesMap) {

        Date tranDate = readDateCell(row, rowIdx, COLS_TRAN_DATE);
        String tranId = readFirstNonBlank(row, COLS_TRAN_ID);

        // Map internal type codes to ledger-side indicators
        String mappedTranType = switch (tranType.trim().toUpperCase()) {
            case "SEN" -> "D";   // Debit  / Send
            case "REC" -> "C";   // Credit / Receive
            default -> tranType;
        };

        // SEN transactions: base amount is taken from col AJ (the total send amount).
        // REC transactions: base amount is taken from col X.
        BigDecimal baseAmount = "SEN".equalsIgnoreCase(tranType.trim())
                ? parseAmount(row, rowIdx, "baseAmount", COL_TOTAL_AMOUNT)
                : parseAmount(row, rowIdx, "baseAmount", COL_BASE_AMOUNT);
        BigDecimal feeAmount = parseAmount(row, rowIdx, "feeAmount", COLS_FEE_AMOUNT);
        BigDecimal commAmount = parseAmount(row, rowIdx, "commAmount", COLS_COMM_AMOUNT);

        // Resolve branch code from the section-level legacy ID using the branches map.
        String branchCode = (legacyId != null)
                ? accntBranchesMap.get(legacyId.trim().toUpperCase())
                : null;
        if (branchCode == null) {
            log.warn("Row {}: legacyId '{}' not matched to any branch legacy code [tranRef={}]",
                    rowIdx + 1, legacyId, tranRef);
        }

        return MoneyGramTransactionRecord.builder()
                .tranDate(tranDate)
                .tranId(tranId)
                .tranRef(tranRef)
                .legacyid(legacyId)
                .branchName(branchName)
                .branchCode(branchCode)
                .accountNumber(accountNumber)
                .tranType(mappedTranType)
                .baseAmount(baseAmount)
                .feeAmount(feeAmount)
                .commAmount(commAmount)
                .build();
    }

    /**
     * Scans the sheet from the top to find the "Settlement Id:" / "Business Date:" header block.
     * Validates that the Business Date (MM/dd/yyyy) matches {@code reconDate}, then skips
     * the 3 descriptor/column-header rows that follow and returns the 0-based row index
     * where actual transaction data begins.
     */
    private int findDataStartRow(Sheet sheet, String reconDate, String fileName) {
        LocalDate targetDate = parseReconDate(reconDate, fileName);
        int lastRow = sheet.getLastRowNum();

        // Only scan the top of the file — the block always appears within the first ~10 rows.
        for (int rowIdx = 0; rowIdx <= Math.min(lastRow, 15); rowIdx++) {
            Row row = sheet.getRow(rowIdx);
            if (row == null) continue;

            String rowText = rowText(row);
            if (!rowText.toLowerCase().contains("settlement id:")) continue;

            // ── Found "Settlement Id:" — next row must be "Business Date:" ────────
            if (rowIdx + 1 > lastRow)
                throw new FileReaderException(
                        "'" + fileName + "': 'Settlement Id:' found at row " + (rowIdx + 1) +
                        " but no following row for 'Business Date:'.");

            Row nextRow = sheet.getRow(rowIdx + 1);
            String nextText = nextRow != null ? rowText(nextRow) : "";
            if (!nextText.toLowerCase().contains("business date:"))
                throw new FileReaderException(
                        "'" + fileName + "': expected 'Business Date:' immediately after 'Settlement Id:' row " +
                        (rowIdx + 1) + " but got: \"" + nextText + "\".");

            // ── Extract and validate the Business Date ───────────────────────────
            // Read date from the specific cell containing "Business Date:" rather than
            // the full concatenated row text — other cells on the same row (e.g.
            // "Payment Due Date : ...") would otherwise corrupt the extracted value.
            String rawDate = null;
            if (nextRow != null) {
                for (int col = 1; col <= 35; col++) {
                    String cellVal = readCell(nextRow, col);
                    if (cellVal != null && cellVal.toLowerCase().contains("business date:")) {
                        rawDate = extractAfterLabel(cellVal, "business date:").trim();
                        break;
                    }
                }
            }
            if (rawDate == null || rawDate.isBlank())
                throw new FileReaderException(
                        "'" + fileName + "': 'Business Date:' label found at row " + (rowIdx + 2) +
                        " but its value is empty.");
            LocalDate fileDate;
            try {
                fileDate = LocalDate.parse(rawDate, DateTimeFormatter.ofPattern("MM/dd/yyyy"));
            } catch (DateTimeParseException e) {
                throw new FileReaderException(
                        "'" + fileName + "': cannot parse Business Date '" + rawDate +
                        "' at row " + (rowIdx + 2) + ". Expected format MM/dd/yyyy.");
            }

            if (!fileDate.equals(targetDate)) {
                throw new FileReaderException(String.format(
                        "'%s': Business Date in file (%s) does not match recon date (%s).",
                        fileName, rawDate.trim(), reconDate));
            }

            // ── Skip the 3 rows (currency line + 2 column-header lines) that follow ──
            // Settlement Id  → rowIdx
            // Business Date  → rowIdx + 1
            // skip row 1     → rowIdx + 2
            // skip row 2     → rowIdx + 3
            // skip row 3     → rowIdx + 4
            // data starts    → rowIdx + 5
            int dataStart = rowIdx + 5;
            log.info("'{}': header block at rows {}-{}; Business Date = {}. Data starts at row {}.",
                    fileName, rowIdx + 1, rowIdx + 2, rawDate, dataStart + 1);
            return dataStart;
        }

        throw new FileReaderException(
                "'" + fileName + "': could not locate 'Settlement Id:' marker in the first 16 rows.");
    }

    /** Concatenates all non-blank cell values in columns B–AJ (0-based 1–35) of a row. */
    private String rowText(Row row) {
        StringBuilder sb = new StringBuilder();
        for (int col = 1; col <= 35; col++) {
            String val = readCell(row, col);
            if (val != null && !val.isBlank()) {
                if (sb.length() > 0) sb.append(" ");
                sb.append(val.trim());
            }
        }
        return sb.toString();
    }

    /** Returns the substring in {@code text} that follows {@code label} (case-insensitive). */
    private String extractAfterLabel(String text, String label) {
        int idx = text.toLowerCase().indexOf(label);
        return idx < 0 ? "" : text.substring(idx + label.length());
    }

    /** Parses the {@code reconDate} string to a {@link LocalDate} using common formats. */
    private LocalDate parseReconDate(String reconDate, String fileName) {
        List<DateTimeFormatter> formatters = List.of(
                DateTimeFormatter.ofPattern("yyyy-MM-dd"),
                DateTimeFormatter.ofPattern("dd/MM/yyyy"),
                DateTimeFormatter.ofPattern("MM/dd/yyyy"),
                DateTimeFormatter.ofPattern("dd-MM-yyyy"),
                DateTimeFormatter.ofPattern("yyyyMMdd")
        );
        for (DateTimeFormatter fmt : formatters) {
            try {
                return LocalDate.parse(reconDate.trim(), fmt);
            } catch (DateTimeParseException ignored) {
            }
        }
        throw new FileReaderException(
                "'" + fileName + "': cannot parse recon date '" + reconDate + "' — unsupported format.");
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
                return parseDate(raw, rowIdx, "tranDate");
            }
        }
        return null;
    }

    private BigDecimal parseAmount(Row row, int rowIdx, String fieldName, int... cols) {
        String raw = readFirstNonBlank(row, cols);
        if (raw == null || raw.isBlank()) {
            return null;
        }

        String trimmed = raw.trim();

        // Detect negative in all common formats: (leading minus: -1,234.56, trailing minus: 1,234.56- (some accounting exports),
        // parenthetical negative: (1,234.56)   (standard accounting / Excel format)
        boolean negative = trimmed.startsWith("-") || trimmed.endsWith("-") || (trimmed.startsWith("(") && trimmed.endsWith(")"));

        // Strip everything except digits and the decimal point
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

}
