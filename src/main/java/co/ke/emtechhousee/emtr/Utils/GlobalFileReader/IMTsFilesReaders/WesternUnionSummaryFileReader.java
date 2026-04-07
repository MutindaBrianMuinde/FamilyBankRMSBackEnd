package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders;

import co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto.WesternUnionSummaryRecord;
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
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

@Slf4j
@Service
public class WesternUnionSummaryFileReader {

    private final FileConfigRepository fileConfigRepository;
    private final SourceLocationRepository sourceLocationRepository;
    private final TransactionFilePreview transactionFilePreview;

    public WesternUnionSummaryFileReader(FileConfigRepository fileConfigRepository,
                                         SourceLocationRepository sourceLocationRepository,
                                         TransactionFilePreview transactionFilePreview) {
        this.fileConfigRepository = fileConfigRepository;
        this.sourceLocationRepository = sourceLocationRepository;
        this.transactionFilePreview = transactionFilePreview;
    }

    public List<WesternUnionSummaryRecord> readWesternUnionSummaryFiles(SourceType sourceType, Long glMaintenanceId, String reconDate) {
        List<WesternUnionSummaryRecord> allRecords = new ArrayList<>();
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
                List<WesternUnionSummaryRecord> batch = processXLSXSummaryFile(reconFile);
                batch.forEach(r -> log.info("Processing {}", r));
                allRecords.addAll(batch);
            }
        }
        return allRecords;
    }

    private static final int COL_SETTLEMENT_DATE      = 0;   // A
    private static final int COL_PRINCIPLE_AMT_USD    = 5;   // F
    private static final int COL_CHARGES_AMT_USD      = 6;   // G
    private static final int COL_FX_AMT_USD           = 7;   // H
    private static final int COL_PRINCIPLE_AMT_LOC    = 8;   // I
    private static final int COL_CHARGES_AMT_LOC      = 9;   // J
    private static final int COL_FX_AMT_LOC           = 10;  // K

    static final int HEADER_ROWS_TO_SKIP = 1;
    private static final DataFormatter CELL_FORMATTER = new DataFormatter();

    private static final List<String> DATE_FORMATS = List.of(
            "dd/MM/yyyy", "dd-MM-yyyy", "yyyy-MM-dd", "MM/dd/yyyy",
            "d/M/yyyy",   "d-M-yyyy",   "yyyyMMdd",   "dd MMM yyyy",
            "dd MMMM yyyy", "M/d/yyyy", "M/d/yy"
    );

    List<WesternUnionSummaryRecord> processXLSXSummaryFile(File file) {

        if (file == null || !file.exists()) {
            throw new FileNotFoundException(
                    "File not found: " + (file != null ? file.getAbsolutePath() : "null"));
        }
        if (!file.canRead()) {
            throw new FileReaderException("File is not readable: " + file.getAbsolutePath());
        }

        IOUtils.setByteArrayMaxOverride(1_073_741_824);
        List<WesternUnionSummaryRecord> records = new ArrayList<>();

        try (Workbook workbook = WorkbookFactory.create(new FileInputStream(file))) {

            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                throw new FileReaderException(
                        "Excel workbook '" + file.getName() + "' is empty or contains no sheets.");
            }

            int lastRow = sheet.getLastRowNum();
            log.info("Processing WU summary XLSX '{}': {} data row(s) (skipping {} header row(s))",
                    file.getName(),
                    Math.max(0, lastRow - HEADER_ROWS_TO_SKIP + 1),
                    HEADER_ROWS_TO_SKIP);

            for (int rowIdx = HEADER_ROWS_TO_SKIP; rowIdx <= lastRow; rowIdx++) {
                Row row = sheet.getRow(rowIdx);
                if (row == null) continue;

                // Guard: settlementSummaryDate (col A) must be present
                String dateRaw = readCell(row, COL_SETTLEMENT_DATE);
                if (dateRaw == null || dateRaw.isBlank()) {
                    log.debug("Row {}: skipped – settlementSummaryDate blank", rowIdx + 1);
                    continue;
                }

                try {
                    records.add(extractSummaryRecord(row, rowIdx));
                } catch (FileCorruptedException e) {
                    throw e;
                } catch (FileReaderException e) {
                    throw new FileReaderException("Row " + (rowIdx + 1) + ": " + e.getMessage());
                }
            }

            log.info("Extracted {} WU summary record(s) from '{}'", records.size(), file.getName());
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

    private WesternUnionSummaryRecord extractSummaryRecord(Row row, int rowIdx) {

        Date       settlementDate    = readDateCell(row, rowIdx, COL_SETTLEMENT_DATE);
        BigDecimal principleAmtUsd   = parseAmount(row, rowIdx, "principleAmountUsd",  COL_PRINCIPLE_AMT_USD);
        BigDecimal chargesAmtUsd     = parseAmount(row, rowIdx, "chargesAmountUsd",    COL_CHARGES_AMT_USD);
        BigDecimal fxAmtUsd          = parseAmount(row, rowIdx, "fxAmountUsd",         COL_FX_AMT_USD);
        BigDecimal principleAmtLoc   = parseAmount(row, rowIdx, "principleAmountLoc",  COL_PRINCIPLE_AMT_LOC);
        BigDecimal chargesAmtLoc     = parseAmount(row, rowIdx, "chargesAmountLoc",    COL_CHARGES_AMT_LOC);
        BigDecimal fxAmtLoc          = parseAmount(row, rowIdx, "fxAmountLoc",         COL_FX_AMT_LOC);

        return WesternUnionSummaryRecord.builder()
                .settlementSummaryDate(settlementDate)
                .principleAmountUsd(principleAmtUsd)
                .chargesAmountUsd(chargesAmtUsd)
                .fxAmountUsd(fxAmtUsd)
                .principleAmountLoc(principleAmtLoc)
                .chargesAmountLoc(chargesAmtLoc)
                .fxAmountLoc(fxAmtLoc)
                .build();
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
            return parseDate(raw, rowIdx, "settlementSummaryDate");
        }
        return null;
    }
}
