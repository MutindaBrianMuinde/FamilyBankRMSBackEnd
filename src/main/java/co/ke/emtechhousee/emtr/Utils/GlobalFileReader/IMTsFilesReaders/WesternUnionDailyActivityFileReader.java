package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders;

import co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto.WesternUnionActivityRecord;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.Branch;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.BranchRepository;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums.BranchType;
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
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class WesternUnionDailyActivityFileReader {


    private final FileConfigRepository fileConfigRepository;
    private final SourceLocationRepository sourceLocationRepository;
    private final TransactionFilePreview transactionFilePreview;
    private final BranchRepository branchRepository;

    public WesternUnionDailyActivityFileReader(FileConfigRepository fileConfigRepository, SourceLocationRepository sourceLocationRepository, TransactionFilePreview transactionFilePreview, BranchRepository branchRepository) {
        this.fileConfigRepository = fileConfigRepository;
        this.sourceLocationRepository = sourceLocationRepository;
        this.transactionFilePreview = transactionFilePreview;
        this.branchRepository = branchRepository;
    }

    public List<WesternUnionActivityRecord> readWesternUnionActivityFiles(SourceType sourceType, Long moduletypeId, Long glMaintenanceId, String reconDate) {
        List<WesternUnionActivityRecord> allRecords = new ArrayList<>();
        List<FileConfig> reconFileConfigs = fileConfigRepository.findAllByGlMaintenanceIdAndFileType(glMaintenanceId, sourceType);
        if (reconFileConfigs.isEmpty()) {
            throw new ResourceNotFoundException(sourceType + " file for selected date not available for processing");
        }

        for (FileConfig reconFileConfig : reconFileConfigs) {
            SourceLocation sourceLocation = sourceLocationRepository.findByReconFileConfigId(reconFileConfig.getId())
                    .orElseThrow(() -> new RuntimeException(
                            sourceType + " file configuration not found"));

            String localPath = sourceLocation.getLocalPath();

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
                List<WesternUnionActivityRecord> batch = processXLSXActivityFile(reconFile, moduletypeId);
                allRecords.addAll(batch);
            }
        }
        return allRecords;
    }

    private static final int COL_ACCOUNT     = 3;   // D
    private static final int COL_MTCN        = 5;   // F
    private static final int COL_TRAN_TYPE   = 7;   // H  ("S" = Send, "P" = Pay)
    private static final int COL_TRAN_DATE   = 8;   // I
    private static final int COL_TERMINAL_ID = 12;  // M
    private static final int COL_BASE_SEND   = 14;  // O  – used when tranType = "S"
    private static final int COL_FEE_AMOUNT  = 15;  // P
    private static final int COL_TAX_AMOUNT  = 16;  // Q
    private static final int COL_BASE_PAY    = 18;  // S  – used when tranType = "P"

    static final int HEADER_ROWS_TO_SKIP = 1;

    private static final DataFormatter CELL_FORMATTER = new DataFormatter();

    private static final List<String> DATE_FORMATS = List.of(
            "dd/MM/yyyy", "dd-MM-yyyy", "yyyy-MM-dd", "MM/dd/yyyy",
            "d/M/yyyy",   "d-M-yyyy",   "yyyyMMdd",   "dd MMM yyyy",
            "dd MMMM yyyy", "M/d/yyyy", "M/d/yy"
    );

    List<WesternUnionActivityRecord> processXLSXActivityFile(File file, Long moduletypeId) {

        List<Branch> branches = branchRepository.findAllByTypeAndModuleType_Id(BranchType.BRANCH, moduletypeId);
        Map<String, String> accntBranchesMap = branches.stream()
                .filter(b -> b.getLegacyCode() != null && b.getBranchCode() != null)
                .collect(Collectors.toMap(
                        b -> b.getLegacyCode().trim().toUpperCase(),
                        b -> b.getBranchCode().trim().toUpperCase(),
                        (existing, duplicate) -> existing  // keep first on duplicate legacy code
                ));

        if (file == null || !file.exists()) {
            throw new FileNotFoundException(
                    "File not found: " + (file != null ? file.getAbsolutePath() : "null"));
        }
        if (!file.canRead()) {
            throw new FileReaderException("File is not readable: " + file.getAbsolutePath());
        }

        IOUtils.setByteArrayMaxOverride(1_073_741_824);
        List<WesternUnionActivityRecord> records = new ArrayList<>();

        try (Workbook workbook = WorkbookFactory.create(new FileInputStream(file))) {

            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                throw new FileReaderException(
                        "Excel workbook '" + file.getName() + "' is empty or contains no sheets.");
            }

            int lastRow = sheet.getLastRowNum();
            log.info("Processing WU activity XLSX '{}': {} data row(s) (skipping {} header row(s))",
                    file.getName(),
                    Math.max(0, lastRow - HEADER_ROWS_TO_SKIP + 1),
                    HEADER_ROWS_TO_SKIP);

            for (int rowIdx = HEADER_ROWS_TO_SKIP; rowIdx <= lastRow; rowIdx++) {
                Row row = sheet.getRow(rowIdx);
                if (row == null) continue;

                // Guard: mtcn must be present – blank means an empty/summary row
                String mtcn = readCell(row, COL_MTCN);
                if (mtcn == null || mtcn.isBlank()) {
                    log.debug("Row {}: skipped – mtcn blank", rowIdx + 1);
                    continue;
                }

                // Guard: tranType must be present
                String tranType = readCell(row, COL_TRAN_TYPE);
                if (tranType == null || tranType.isBlank()) {
                    log.debug("Row {}: skipped – tranType blank [mtcn={}]", rowIdx + 1, mtcn);
                    continue;
                }

                try {
                    records.add(extractActivityRecord(row, rowIdx, mtcn, tranType, accntBranchesMap));
                } catch (FileCorruptedException e) {
                    throw e;
                } catch (FileReaderException e) {
                    throw new FileReaderException("Row " + (rowIdx + 1) + ": " + e.getMessage());
                }
            }

            log.info("Extracted {} WU activity record(s) from '{}'", records.size(), file.getName());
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

    private WesternUnionActivityRecord extractActivityRecord(Row row, int rowIdx, String mtcn, String tranType,
                                                              Map<String, String> accntBranchesMap) {

        Date tranDate = readDateCell(row, rowIdx, COL_TRAN_DATE);
        String terminalId = readCell(row, COL_TERMINAL_ID);
        String account = readCell(row, COL_ACCOUNT);

        // Resolve file account number → branch code using the legacyCode→branchCode map
        String branchCode = (account != null)
                ? accntBranchesMap.get(account.trim().toUpperCase())
                : null;
        if (branchCode == null) {
            log.warn("Row {}: account '{}' not matched to any branch legacy code [mtcn={}]", rowIdx + 1, account, mtcn);
        }

        // baseAmount column depends on tranType:
        //   "S" (Send)  → col 14
        //   "P" (Pay)   → col 18  (fee & tax not applicable for Pay transactions)
        boolean isPay = tranType.equalsIgnoreCase("P");
        int baseAmountCol = isPay ? COL_BASE_PAY : COL_BASE_SEND;
        BigDecimal baseAmount = parseAmount(row, rowIdx, "baseAmount", baseAmountCol);
        BigDecimal feeAmount  = isPay ? null : parseAmount(row, rowIdx, "feeAmount", COL_FEE_AMOUNT);
        BigDecimal taxAmount  = isPay ? null : parseAmount(row, rowIdx, "taxAmount", COL_TAX_AMOUNT);
        String remarks = buildRemarks(mtcn, tranDate);

        return WesternUnionActivityRecord.builder()
                .tranDate(tranDate)
                .mtcn(mtcn)
                .tranType(tranType)
                .terminalId(terminalId)
                .account(account)
                .branchCode(branchCode)
                .baseAmount(baseAmount)
                .feeAmount(feeAmount)
                .taxAmount(taxAmount)
                .remarks(remarks)
                .build();
    }

    private static final SimpleDateFormat REMARKS_DATE_FMT =
            new SimpleDateFormat("dd.MM.yy", Locale.ENGLISH);

    private static String buildRemarks(String mtcn, Date tranDate) {
        String dateStr = tranDate != null ? REMARKS_DATE_FMT.format(tranDate) : "";
        return "MTCN: " + (mtcn != null ? mtcn : "") + "  " + dateStr;
    }

    private BigDecimal parseAmount(Row row, int rowIdx, String fieldName, int col) {
        String raw = readCell(row, col);
        if (raw == null || raw.isBlank()) {
            return null;
        }

        // Strip thousand separators, currency symbols, and whitespace;
        // keep digits, decimal point, and a leading minus sign only.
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

    private Date readDateCell(Row row, int rowIdx, int col) {
        if (row == null || col < 0) return null;
        Cell cell = row.getCell(col);
        if (cell == null) return null;

        CellType type = cell.getCellType() == CellType.FORMULA
                ? cell.getCachedFormulaResultType()
                : cell.getCellType();
        if (type == CellType.BLANK) return null;

        // Native Excel date – read local date to avoid timezone/locale day-month swap
        if (type == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return java.sql.Date.valueOf(cell.getLocalDateTimeCellValue().toLocalDate());
        }

        // String or number-as-string: fall back to pattern parsing
        String raw = CELL_FORMATTER.formatCellValue(cell).trim();
        if (!raw.isBlank()) {
            return parseDate(raw, rowIdx, "tranDate");
        }
        return null;
    }
}
