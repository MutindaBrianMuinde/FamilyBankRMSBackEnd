package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.TransactionUploadSummary;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class OnboardExceptionsService {

    private final TransactionsRepository transactionsRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final ModuleTypeRepo moduleTypeRepository;

    // Supported date formats
    private static final List<DateTimeFormatter> DATE_FORMATTERS = List.of(
            DateTimeFormatter.ofPattern("d-MMM-yy"),
            DateTimeFormatter.ofPattern("d-MMM-yyyy"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("d/M/yyyy"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("MM/dd/yyyy"),
            DateTimeFormatter.ofPattern("d MMM yyyy"),
            DateTimeFormatter.ofPattern("dd MMM yyyy"),
            DateTimeFormatter.ofPattern("dd.MM.yyyy")
    );

    public TransactionUploadSummary previewTransactions(MultipartFile file, Long moduleTypeId, Long glMaintenanceId) {
        return importTransactions(file, moduleTypeId, glMaintenanceId, false);
    }

    public TransactionUploadSummary saveTransactions(MultipartFile file, Long moduleTypeId, Long glMaintenanceId) {
        return importTransactions(file, moduleTypeId, glMaintenanceId, true);
    }

    public TransactionUploadSummary importTransactions(MultipartFile file, Long moduleTypeId, Long glMaintenanceId, boolean saveToDb) {
        BigDecimal totalDebit = BigDecimal.ZERO;
        BigDecimal totalCredit = BigDecimal.ZERO;
        List<Transactions> transactions = new ArrayList<>();

        try (Workbook workbook = WorkbookFactory.create(file.getInputStream())) {
            Sheet sheet = workbook.getSheetAt(0);
            int headerRowIndex = findHeaderRow(sheet);
            Row headerRow = sheet.getRow(headerRowIndex);
            Map<String, Integer> columnMap = buildColumnIndexMap(headerRow);

            GlMaintenance glMaintenance = glMaintenanceRepository.findById(glMaintenanceId)
                    .orElseThrow(() -> new ResourceNotFoundException("GL Maintenance not found with id: " + glMaintenanceId));

            ModuleType moduleType = moduleTypeRepository.findById(moduleTypeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Module Type not found with id: " + moduleTypeId));

            // Get indices for both possible date columns
            Integer valueDateIdx = columnMap.get("value date");
            Integer dateIdx = columnMap.get("date");

            for (int i = headerRowIndex + 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null) continue;

                // recon_date strictly from "date" column — skip row if missing
                Date reconDate = dateIdx != null ? getDate(row.getCell(dateIdx)) : null;
                
                if (reconDate == null) {
                    continue;
                }

                // value_date from "value date" column when present (can be null)
                Date valueDate = valueDateIdx != null ? getDate(row.getCell(valueDateIdx)) : null;

                BigDecimal rawAmount = getDecimal(row.getCell(columnMap.get("amount")));
                if (rawAmount == null || rawAmount.compareTo(BigDecimal.ZERO) == 0) {
                    continue;
                }

                Transactions tx = new Transactions();
                tx.setReconDate(reconDate);
                tx.setValueDate(valueDate);           // null-safe — only set when column exists & parseable
                tx.setRrn(getString(row.getCell(columnMap.get("ref"))));
                tx.setTranParticular(getString(row.getCell(columnMap.get("narration"))));
                tx.setGlMaintenance(glMaintenance);
                tx.setModuleType(moduleType);
                tx.setStatus(CONSTANTS.EXCEPTION);
                tx.setProcessedDate(new Date());

                /* DR / CR LOGIC */
                String drCr = getOptionalString(row, columnMap, "dr/cr");
                if ("D".equalsIgnoreCase(drCr) || rawAmount.signum() < 0) {
                    BigDecimal amount = rawAmount.abs();
                    tx.setTranType("D");
                    tx.setTranAmount(amount);
                    tx.setTotalAmount(amount);
                    totalDebit = totalDebit.add(amount);
                } else {
                    tx.setTranType("C");
                    tx.setTranAmount(rawAmount.abs());
                    tx.setTotalAmount(rawAmount.abs());
                    totalCredit = totalCredit.add(rawAmount.abs());
                }

                // Source logic
                String sourceVal = getOptionalString(row, columnMap, "source");
                if ("core banking".equalsIgnoreCase(sourceVal) || "source".equalsIgnoreCase(sourceVal)) {
                    tx.setSource(SourceType.SOURCE);
                } else if ("statement".equalsIgnoreCase(sourceVal) || "destination".equalsIgnoreCase(sourceVal)) {
                    tx.setSource(SourceType.DESTINATION);
                } else {
                    // Fallback based on transaction type
                    tx.setSource(tx.getTranType().equals("D") ? SourceType.SOURCE : SourceType.DESTINATION);
                }

                transactions.add(tx);
            }

            if (transactions.isEmpty()) {
                return new TransactionUploadSummary(
                        0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        "No valid transactions found in the uploaded file"
                );
            }

            if (saveToDb) {
                transactionsRepository.saveAll(transactions);
            }

        } catch (Exception e) {
            log.error("Error processing transaction file", e);
            return new TransactionUploadSummary(
                    0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    saveToDb
                            ? "Failed to save transactions: " + e.getMessage()
                            : "Records could not be previewed: " + e.getMessage()
            );
        }

        BigDecimal glBalance = totalCredit.subtract(totalDebit);
        return new TransactionUploadSummary(
                transactions.size(),
                totalDebit,
                totalCredit,
                glBalance,
                saveToDb ? "Transactions saved successfully" : "Records successfully previewed"
        );
    }

    /**
     * Finds the header row by looking for "date" or "value date"
     */
    private int findHeaderRow(Sheet sheet) {
        for (int i = 0; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;

            for (Cell cell : row) {
                if (cell != null && cell.getCellType() == CellType.STRING) {
                    String val = cell.getStringCellValue().trim().toLowerCase();
                    if ("date".equals(val) || "value date".equals(val)) {
                        return i;
                    }
                }
            }
        }
        throw new ResourceNotFoundException("File is not in the correct template - No 'Date' or 'Value Date' header found");
    }

    /**
     * Builds column name (lowercase) → column index map
     */
    private Map<String, Integer> buildColumnIndexMap(Row headerRow) {
        Map<String, Integer> map = new HashMap<>();
        for (Cell cell : headerRow) {
            if (cell != null) {
                cell.setCellType(CellType.STRING);
                String key = cell.getStringCellValue().trim().toLowerCase();
                map.put(key, cell.getColumnIndex());
            }
        }
        return map;
    }

    /**
     * Tries to get date from "Value Date" first, then falls back to "Date" column
     */
    private Date getDateFlexible(Row row, Integer valueDateIdx, Integer dateIdx) {
        // Priority 1: Value Date column
        if (valueDateIdx != null) {
            Date dateFromValueDate = getDate(row.getCell(valueDateIdx));
            if (dateFromValueDate != null) {
                return dateFromValueDate;
            }
        }

        // Priority 2: Regular Date column
        if (dateIdx != null) {
            return getDate(row.getCell(dateIdx));
        }

        return null; // No valid date found
    }

    /**
     * Improved date parser that gracefully handles empty or invalid cells
     */
    private Date getDate(Cell cell) {
        if (cell == null) return null;

        // Handle Excel native date format
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getDateCellValue();
        }

        // Convert to string and clean
        cell.setCellType(CellType.STRING);
        String val = cell.getStringCellValue().trim();

        if (val.isEmpty() || val.equalsIgnoreCase("null") || val.equals("-")) {
            return null;
        }

        // Try all supported date formats
        for (DateTimeFormatter fmt : DATE_FORMATTERS) {
            try {
                LocalDate localDate = LocalDate.parse(val, fmt);
                return Date.from(localDate.atStartOfDay(ZoneId.systemDefault()).toInstant());
            } catch (Exception ignored) {
                // Try next formatter
            }
        }

        log.warn("Unrecognized date format: '{}'. Skipping row.", val);
        return null; // Don't throw - just skip the row
    }

    private String getOptionalString(Row row, Map<String, Integer> map, String key) {
        Integer idx = map.get(key.toLowerCase());
        return idx == null ? null : getString(row.getCell(idx));
    }

    private String getString(Cell cell) {
        if (cell == null) return null;
        cell.setCellType(CellType.STRING);
        return cell.getStringCellValue().trim();
    }

    private BigDecimal getDecimal(Cell cell) {
        if (cell == null) return BigDecimal.ZERO;

        if (cell.getCellType() == CellType.NUMERIC) {
            return BigDecimal.valueOf(cell.getNumericCellValue());
        }

        cell.setCellType(CellType.STRING);
        String val = cell.getStringCellValue().replace(",", "").trim();

        if (val.isEmpty() || val.equals("-")) {
            return BigDecimal.ZERO;
        }

        try {
            return new BigDecimal(val);
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }
}