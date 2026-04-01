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
public class OnboardExceptionsService {

    private final TransactionsRepository transactionsRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final ModuleTypeRepo moduleTypeRepository;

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

            //  Validate required columns
            if (!columnMap.containsKey("amount") || !columnMap.containsKey("ref")) {
                throw new ResourceNotFoundException("Missing required columns: amount and/or ref");
            }

            GlMaintenance glMaintenance = glMaintenanceRepository.findById(glMaintenanceId)
                    .orElseThrow(() -> new ResourceNotFoundException("GL Maintenance not found with id: " + glMaintenanceId));

            ModuleType moduleType = moduleTypeRepository.findById(moduleTypeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Module Type not found with id: " + moduleTypeId));

            for (int i = headerRowIndex + 1; i <= sheet.getLastRowNum(); i++) {

                Row row = sheet.getRow(i);
                if (row == null) continue;

                Date reconDate = getDate(row.getCell(columnMap.get("date")));

                BigDecimal rawAmount = getDecimal(row.getCell(columnMap.get("amount")));
                String rrn = getString(row.getCell(columnMap.get("ref")));

                //  Mandatory checks
                if (rawAmount == null || rawAmount.compareTo(BigDecimal.ZERO) == 0) continue;
                if (rrn == null || rrn.isEmpty()) continue;

                Transactions tx = new Transactions();
                tx.setReconDate(reconDate);
                tx.setRrn(rrn);
                tx.setTranParticular(getString(row.getCell(columnMap.get("narration"))));
                tx.setGlMaintenance(glMaintenance);
                tx.setModuleType(moduleType);
                tx.setStatus(CONSTANTS.EXCEPTION);
                tx.setProcessedDate(new Date());

                /* ========= DR / CR LOGIC ========= */
                String drCr = getOptionalString(row, columnMap, "dr/cr");

                if ("D".equalsIgnoreCase(drCr) || rawAmount.signum() < 0) {
                    BigDecimal amount = rawAmount.abs();
                    tx.setTranType("D");
                    tx.setTranAmount(amount);
                    tx.setTotalAmount(amount);
                    totalDebit = totalDebit.add(amount);
                } else {
                    BigDecimal amount = rawAmount.abs();
                    tx.setTranType("C");
                    tx.setTranAmount(amount);
                    tx.setTotalAmount(amount);
                    totalCredit = totalCredit.add(amount);
                }

                /* ========= SOURCE LOGIC ========= */
                String sourceVal = getOptionalString(row, columnMap, "source");

                if ("core banking".equalsIgnoreCase(sourceVal)) {
                    tx.setSource(SourceType.SOURCE);
                } else if ("statement".equalsIgnoreCase(sourceVal)) {
                    tx.setSource(SourceType.DESTINATION);
                } else {
                    tx.setSource(tx.getTranType().equals("D")
                            ? SourceType.SOURCE
                            : SourceType.DESTINATION);
                }

                transactions.add(tx);
            }

            if (transactions.isEmpty()) {
                return new TransactionUploadSummary(
                        0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        "No valid records found (check template, date, amount, ref)"
                );
            }

            if (saveToDb) {
                transactionsRepository.saveAll(transactions);
            }

        } catch (Exception e) {
            e.printStackTrace(); 

            return new TransactionUploadSummary(
                    0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    saveToDb
                            ? "Failed to save transactions: " + e.getMessage()
                            : "Preview failed: " + e.getMessage()
            );
        }

        BigDecimal glBalance = totalCredit.subtract(totalDebit);

        return new TransactionUploadSummary(
                transactions.size(),
                totalDebit,
                totalCredit,
                glBalance,
                saveToDb
                        ? "Transactions saved successfully"
                        : "Records successfully previewed"
        );
    }

    /* ===================== HELPERS ===================== */

    private int findHeaderRow(Sheet sheet) {
        for (int i = 0; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;

            for (Cell cell : row) {
                if (cell.getCellType() == CellType.STRING) {
                    String val = cell.getStringCellValue().toLowerCase().trim();
                    if (val.contains("date")) {
                        return i;
                    }
                }
            }
        }
        throw new ResourceNotFoundException("Header row not found (missing date column)");
    }

    private Map<String, Integer> buildColumnIndexMap(Row headerRow) {
        Map<String, Integer> map = new HashMap<>();

        for (Cell cell : headerRow) {
            cell.setCellType(CellType.STRING);
            String header = cell.getStringCellValue().toLowerCase().trim();

            if (header.contains("date")) map.put("date", cell.getColumnIndex());
            else if (header.contains("amount")) map.put("amount", cell.getColumnIndex());
            else if (header.contains("ref")) map.put("ref", cell.getColumnIndex());
            else if (header.contains("narration") || header.contains("particular")) map.put("narration", cell.getColumnIndex());
            else if (header.contains("dr") && header.contains("cr")) map.put("dr/cr", cell.getColumnIndex());
            else if (header.contains("source")) map.put("source", cell.getColumnIndex());
        }

        return map;
    }

    private String getOptionalString(Row row, Map<String, Integer> map, String key) {
        Integer idx = map.get(key);
        return idx == null ? null : getString(row.getCell(idx));
    }

    private String getString(Cell cell) {
        if (cell == null) return null;
        try {
            cell.setCellType(CellType.STRING);
            return cell.getStringCellValue().trim();
        } catch (Exception e) {
            return null;
        }
    }

    private BigDecimal getDecimal(Cell cell) {
        if (cell == null) return null;

        try {
            if (cell.getCellType() == CellType.NUMERIC) {
                return BigDecimal.valueOf(cell.getNumericCellValue());
            }

            String val = cell.getStringCellValue().replace(",", "").trim();
            return val.isEmpty() ? null : new BigDecimal(val);

        } catch (Exception e) {
            return null;
        }
    }

    private Date getDate(Cell cell) {
        if (cell == null) return null;

        try {
            if (cell.getCellType() == CellType.NUMERIC) {
                return cell.getDateCellValue();
            }

            String val = cell.getStringCellValue().trim();
            if (val.isEmpty()) return null;

            DateTimeFormatter[] formats = new DateTimeFormatter[]{
                    DateTimeFormatter.ofPattern("d-MMM-yy"),
                    DateTimeFormatter.ofPattern("dd-MM-yyyy"),
                    DateTimeFormatter.ofPattern("yyyy-MM-dd"),
                    DateTimeFormatter.ofPattern("dd/MM/yyyy"),
                    DateTimeFormatter.ofPattern("MM/dd/yyyy")
            };

            for (DateTimeFormatter fmt : formats) {
                try {
                    LocalDate ld = LocalDate.parse(val, fmt);
                    return Date.from(ld.atStartOfDay(ZoneId.systemDefault()).toInstant());
                } catch (Exception ignored) {}
            }

        } catch (Exception ignored) {}

        return null;
    }
}