package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders;

import co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto.WesternUnionCommissionRecord;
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
public class WesternUnionCommissionFileReader {

    private final FileConfigRepository fileConfigRepository;
    private final SourceLocationRepository sourceLocationRepository;
    private final TransactionFilePreview transactionFilePreview;
    private final BranchRepository branchRepository;

    public WesternUnionCommissionFileReader(FileConfigRepository fileConfigRepository,
                                            SourceLocationRepository sourceLocationRepository,
                                            TransactionFilePreview transactionFilePreview, BranchRepository branchRepository) {
        this.fileConfigRepository = fileConfigRepository;
        this.sourceLocationRepository = sourceLocationRepository;
        this.transactionFilePreview = transactionFilePreview;
        this.branchRepository = branchRepository;
    }

    public List<WesternUnionCommissionRecord> readWesternUnionCommissionFiles(SourceType sourceType, Long moduleTypeId, Long glMaintenanceId, String reconDate) {
        List<WesternUnionCommissionRecord> allRecords = new ArrayList<>();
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
                List<WesternUnionCommissionRecord> batch = processXLSXCommissionFile(reconFile, moduleTypeId);
                allRecords.addAll(batch);
            }
        }
        return allRecords;
    }

    private static final int COL_ACCOUNT        = 6;   // G
    private static final int COL_SHARE_FX       = 39;  // AN
    private static final int COL_SHARE_CHARGES  = 40;  // AO

    static final int HEADER_ROWS_TO_SKIP = 1;
    private static final DataFormatter CELL_FORMATTER = new DataFormatter();

    private static final List<String> DATE_FORMATS = List.of(
            "dd/MM/yyyy", "dd-MM-yyyy", "yyyy-MM-dd", "MM/dd/yyyy",
            "d/M/yyyy",   "d-M-yyyy",   "yyyyMMdd",   "dd MMM yyyy",
            "dd MMMM yyyy", "M/d/yyyy", "M/d/yy"
    );

    List<WesternUnionCommissionRecord> processXLSXCommissionFile(File file, Long moduleTypeId) {

        List<Branch> branches = branchRepository.findAllByTypeAndModuleType_Id(BranchType.BRANCH, moduleTypeId);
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
        List<WesternUnionCommissionRecord> records = new ArrayList<>();

        try (Workbook workbook = WorkbookFactory.create(new FileInputStream(file))) {

            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                throw new FileReaderException(
                        "Excel workbook '" + file.getName() + "' is empty or contains no sheets.");
            }

            int lastRow = sheet.getLastRowNum();
            log.info("Processing WU commission XLSX '{}': {} data row(s) (skipping {} header row(s))",
                    file.getName(),
                    Math.max(0, lastRow - HEADER_ROWS_TO_SKIP + 1),
                    HEADER_ROWS_TO_SKIP);

            for (int rowIdx = HEADER_ROWS_TO_SKIP; rowIdx <= lastRow; rowIdx++) {
                Row row = sheet.getRow(rowIdx);
                if (row == null) continue;

                // Guard: account (col G) must be present
                String account = readCell(row, COL_ACCOUNT);
                if (account == null || account.isBlank()) {
                    log.debug("Row {}: skipped – account blank", rowIdx + 1);
                    continue;
                }

                try {
                    records.add(extractCommissionRecord(row, rowIdx, account, accntBranchesMap));
                } catch (FileCorruptedException e) {
                    throw e;
                } catch (FileReaderException e) {
                    throw new FileReaderException("Row " + (rowIdx + 1) + ": " + e.getMessage());
                }
            }

            log.info("Extracted {} WU commission record(s) from '{}'", records.size(), file.getName());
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

    private WesternUnionCommissionRecord extractCommissionRecord(Row row, int rowIdx, String account, Map<String, String> accntBranchesMap) {

        BigDecimal shareOfFX      = parseAmount(row, rowIdx, "shareOfFX",      COL_SHARE_FX);
        BigDecimal shareOfCharges = parseAmount(row, rowIdx, "shareOfCharges",  COL_SHARE_CHARGES);
        BigDecimal totalCommission = safeAdd(shareOfFX, shareOfCharges);

        // Resolve file account number → branch code using the legacyCode→branchCode map
        String branchCode = (account != null)
                ? accntBranchesMap.get(account.trim().toUpperCase())
                : null;
        if (branchCode == null) {
            log.warn("Row {}: account '{}' not matched to any branch legacy code", rowIdx + 1, account);
        }

        log.info("Account number is {} and branch code {}", account, branchCode);


        return WesternUnionCommissionRecord.builder()
                .tranDate(null)
                .account(account)
                .branchCode(branchCode)
                .shareOfFX(shareOfFX)
                .shareOfCharges(shareOfCharges)
                .totalCommission(totalCommission)
                .build();
    }

    private static BigDecimal safeAdd(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) return null;
        return (a != null ? a : BigDecimal.ZERO).add(b != null ? b : BigDecimal.ZERO);
    }

    private BigDecimal parseAmount(Row row, int rowIdx, String fieldName, int col) {
        String raw = readCell(row, col);
        if (raw == null || raw.isBlank()) {
            return null;
        }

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

        String raw = CELL_FORMATTER.formatCellValue(cell).trim();
        if (!raw.isBlank()) {
            return parseDate(raw, rowIdx, "tranDate");
        }
        return null;
    }
}
