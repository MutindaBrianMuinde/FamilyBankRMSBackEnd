package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders;

import co.ke.emtechhousee.emtr.Settlements.MoneyGram.dto.MoneyGramTransactionRecord;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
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
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

@Slf4j
@Service
public class MoneyGramDailyActivityFileReader {

    static final int HEADER_ROWS_TO_SKIP = 8;
    // ── Transaction data columns ──────────────────────────────────────────────
    private static final int[] COLS_TRAN_DATE = {1, 2};        // B, C
    private static final int[] COLS_TRAN_ID = {3, 4, 5, 6};  // D, E, F, G
    private static final int[] COLS_TRAN_REF = {7, 8};        // H, I
    private static final int COL_TRAN_TYPE = 10;            // K
    private static final int COL_BASE_AMOUNT = 23;            // X
    private static final int[] COLS_FEE_AMOUNT = {24, 25, 26};  // Y, Z, AA
    private static final int[] COLS_FX_AMOUNT = {28, 29, 30};  // AC, AD, AE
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
    public MoneyGramDailyActivityFileReader(FileConfigRepository fileConfigRepository, SourceLocationRepository sourceLocationRepository, TransactionFilePreview transactionFilePreview) {
        this.fileConfigRepository = fileConfigRepository;
        this.sourceLocationRepository = sourceLocationRepository;
        this.transactionFilePreview = transactionFilePreview;
    }

    public void readMoneyGramActivityFiles(SourceType sourceType, Long glMaintenanceId, String reconDate) {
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

            //TODO read the transactions into TransactionData
            for (File reconFile : reconFiles) {
                List<MoneyGramTransactionRecord> transactionRecords = processXLSXActivityFile(reconFile);
                for (MoneyGramTransactionRecord transactionRecord : transactionRecords) {
                    log.info("Processing {}", transactionRecord.toString());
                }
                generateExcelReport(transactionRecords, "/home/jamesmn/resource/bin/resources/FAM_MONEY_GRAM_SETTLEMENT/");
            }
        }
    }

    List<MoneyGramTransactionRecord> processXLSXActivityFile(File file) {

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
            log.info("Processing XLSX '{}': {} data row(s) (skipping {} header row(s))",
                    file.getName(),
                    Math.max(0, lastRow - HEADER_ROWS_TO_SKIP + 1),
                    HEADER_ROWS_TO_SKIP);

            // All transactions within a section inherit these values.
            String currentAccountNumber = null;
            String currentBranchName = null;
            String currentLegacyId = null;

            for (int rowIdx = HEADER_ROWS_TO_SKIP; rowIdx <= lastRow; rowIdx++) {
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
                            currentAccountNumber, currentBranchName, currentLegacyId));
                } catch (FileCorruptedException e) {
                    throw e;
                } catch (FileReaderException e) {
                    throw new FileReaderException("Row " + (rowIdx + 1) + ": " + e.getMessage());
                }
            }

            log.info("Extracted {} transaction record(s) from '{}'", records.size(), file.getName());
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

    private MoneyGramTransactionRecord extractIMTRecord(
            Row row, int rowIdx,
            String tranRef, String tranType,
            String accountNumber, String branchName, String legacyId) {

        Date tranDate = readDateCell(row, rowIdx, COLS_TRAN_DATE);
        String tranId = readFirstNonBlank(row, COLS_TRAN_ID);

        BigDecimal baseAmount = parseAmount(row, rowIdx, "baseAmount", COL_BASE_AMOUNT);
        BigDecimal feeAmount = parseAmount(row, rowIdx, "feeAmount", COLS_FEE_AMOUNT);
        BigDecimal fxAmount = parseAmount(row, rowIdx, "fxAmount", COLS_FX_AMOUNT);
        BigDecimal commAmount = parseAmount(row, rowIdx, "commAmount", COLS_COMM_AMOUNT);
        BigDecimal totalAmount = parseAmount(row, rowIdx, "totalAmount", COL_TOTAL_AMOUNT);

        return MoneyGramTransactionRecord.builder()
                .tranDate(tranDate)
                .tranId(tranId)
                .tranRef(tranRef)
                .legacyid(legacyId)
                .branchName(branchName)
                .accountNumber(accountNumber)
                .tranType(tranType)
                .baseAmount(baseAmount)
                .feeAmount(feeAmount)
                .fxAmount(fxAmount)
                .commAmount(commAmount)
                .totalAmount(totalAmount)
                .build();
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

            // Native Excel date – most reliable path
            if (type == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
                return cell.getDateCellValue();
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

        // Strip thousand separators and whitespace; keep digits, decimal point,
        // and a leading minus sign only.
        String cleaned = raw
                .replaceAll("[,\\s]", "")
                .replaceAll("[^0-9.\\-]", "")
                .trim();

        if (cleaned.isBlank()) {
            throw new FileCorruptedException(
                    "File corrupted: field '" + fieldName + "' at row " + (rowIdx + 1) +
                    " contains a non-numeric value '" + raw + "'. Expected a numeric amount.");
        }

        try {
            return new BigDecimal(cleaned);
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

    // ─────────────────────────────────────────────────────────────────────────
    // Excel report generator
    // ─────────────────────────────────────────────────────────────────────────

    private static final String[] REPORT_HEADERS = {
            "Tran Date", "Tran ID", "Tran Ref", "Legacy ID",
            "Branch Name", "Branch Code", "Account Number", "Tran Type",
            "Base Amount", "Fee Amount", "FX Amount", "Commission Amount", "Total Amount"
    };

    private static final SimpleDateFormat REPORT_DATE_FMT =
            new SimpleDateFormat("dd/MM/yyyy", Locale.ENGLISH);

    /**
     * Writes {@code records} to an XLSX file at {@code outputPath} and returns the
     * resulting {@link File}.
     *
     * <p>Column order matches {@link #REPORT_HEADERS}:
     * Tran Date | Tran ID | Tran Ref | Legacy ID | Branch Name | Branch Code |
     * Account Number | Tran Type | Base Amount | Fee Amount | FX Amount |
     * Commission Amount | Total Amount
     *
     * @param records    list of records to export (may be empty but not null)
     * @param outputPath full path of the file to create, e.g. {@code "/tmp/moneygram_export.xlsx"}
     * @return the written file
     * @throws FileReaderException if the file cannot be written
     */
    public File generateExcelReport(List<MoneyGramTransactionRecord> records, String outputPath) {

        try (XSSFWorkbook workbook = new XSSFWorkbook()) {

            Sheet sheet = workbook.createSheet("MoneyGram Transactions");

            // ── Cell styles ───────────────────────────────────────────────────
            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);

            CellStyle amountStyle = workbook.createCellStyle();
            DataFormat dataFormat = workbook.createDataFormat();
            amountStyle.setDataFormat(dataFormat.getFormat("#,##0.00"));

            CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat(dataFormat.getFormat("dd/MM/yyyy"));

            // ── Header row ────────────────────────────────────────────────────
            Row headerRow = sheet.createRow(0);
            for (int col = 0; col < REPORT_HEADERS.length; col++) {
                Cell cell = headerRow.createCell(col);
                cell.setCellValue(REPORT_HEADERS[col]);
                cell.setCellStyle(headerStyle);
            }

            // ── Data rows ─────────────────────────────────────────────────────
            int rowIdx = 1;
            for (MoneyGramTransactionRecord r : records) {
                Row row = sheet.createRow(rowIdx++);

                // Tran Date (0)
                Cell dateCell = row.createCell(0);
                if (r.getTranDate() != null) {
                    dateCell.setCellValue(r.getTranDate());
                    dateCell.setCellStyle(dateStyle);
                } else {
                    dateCell.setCellValue("");
                }

                // String fields
                setCellString(row, 1,  r.getTranId());
                setCellString(row, 2,  r.getTranRef());
                setCellString(row, 3,  r.getLegacyid());
                setCellString(row, 4,  r.getBranchName());
                setCellString(row, 5,  r.getBranchCode());
                setCellString(row, 6,  r.getAccountNumber());
                setCellString(row, 7,  r.getTranType());

                // Amount fields
                setCellAmount(row, 8,  r.getBaseAmount(),   amountStyle);
                setCellAmount(row, 9,  r.getFeeAmount(),    amountStyle);
                setCellAmount(row, 10, r.getFxAmount(),     amountStyle);
                setCellAmount(row, 11, r.getCommAmount(),   amountStyle);
                setCellAmount(row, 12, r.getTotalAmount(),  amountStyle);
            }

            // ── Auto-size all columns ─────────────────────────────────────────
            for (int col = 0; col < REPORT_HEADERS.length; col++) {
                sheet.autoSizeColumn(col);
            }

            // ── Write to disk ─────────────────────────────────────────────────
            File outFile = new File(outputPath);
            if (outFile.getParentFile() != null) {
                outFile.getParentFile().mkdirs();
            }
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(outFile)) {
                workbook.write(fos);
            }

            log.info("Excel report written to '{}' ({} record(s))", outFile.getAbsolutePath(), records.size());
            return outFile;

        } catch (IOException e) {
            throw new FileReaderException("Failed to generate Excel report: " + e.getMessage());
        }
    }

    private static void setCellString(Row row, int col, String value) {
        row.createCell(col).setCellValue(value != null ? value : "");
    }

    private static void setCellAmount(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        if (value != null) {
            cell.setCellValue(value.doubleValue());
            cell.setCellStyle(style);
        } else {
            cell.setCellValue("");
        }
    }
}
