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
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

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

            var columnMap = buildColumnIndexMap(headerRow);

            GlMaintenance glMaintenance = glMaintenanceRepository.findById(glMaintenanceId)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "GL Maintenance not found with id: " + glMaintenanceId));

            ModuleType moduleType = moduleTypeRepository.findById(moduleTypeId)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Module Type not found with id: " + moduleTypeId));

            for (int i = headerRowIndex + 1; i <= sheet.getLastRowNum(); i++) {

                Row row = sheet.getRow(i);
                if (row == null) continue;

                Date reconDate = getDate(row.getCell(columnMap.get("date")));
                if (reconDate == null) continue;

                BigDecimal rawAmount = getDecimal(row.getCell(columnMap.get("amount")));
                if (rawAmount == null || rawAmount.compareTo(BigDecimal.ZERO) == 0) continue;

                Transactions tx = new Transactions();
                tx.setReconDate(reconDate);
                tx.setRrn(getString(row.getCell(columnMap.get("ref"))));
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
                    tx.setTranType("C");
                    tx.setTranAmount(rawAmount.abs());
                    tx.setTotalAmount(rawAmount.abs());
                    totalCredit = totalCredit.add(rawAmount.abs());
                }

                /* ========= SOURCE LOGIC ========= */
                String sourceVal = getOptionalString(row, columnMap, "source");
                if ("core banking".equalsIgnoreCase(sourceVal)) {
                    tx.setSource(SourceType.SOURCE);
                } else if ("statement".equalsIgnoreCase(sourceVal)) {
                    tx.setSource(SourceType.DESTINATION);
                } else {
                    // fallback if column missing
                    tx.setSource(tx.getTranType().equals("D")
                            ? SourceType.SOURCE
                            : SourceType.DESTINATION);
                }

                transactions.add(tx);
            }

            if (transactions.isEmpty()) {
                return new TransactionUploadSummary(
                        0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        "File is not in the correct template"
                );
            }

            if (saveToDb) {
                transactionsRepository.saveAll(transactions);
            }

        } catch (Exception e) {
            return new TransactionUploadSummary(
                    0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    saveToDb
                            ? "Failed to save transactions"
                            : "Records could not be previewed"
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
                if (cell.getCellType() == CellType.STRING &&
                        "date".equalsIgnoreCase(cell.getStringCellValue().trim())) {
                    return i;
                }
            }
        }
        throw new ResourceNotFoundException("File is not in the correct template");
    }

    private java.util.Map<String, Integer> buildColumnIndexMap(Row headerRow) {
        java.util.Map<String, Integer> map = new java.util.HashMap<>();
        for (Cell cell : headerRow) {
            cell.setCellType(CellType.STRING);
            map.put(cell.getStringCellValue().trim().toLowerCase(), cell.getColumnIndex());
        }
        return map;
    }

    private String getOptionalString(Row row, java.util.Map<String, Integer> map, String key) {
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
        String val = cell.getStringCellValue().replace(",", "").trim();
        return val.isEmpty() ? BigDecimal.ZERO : new BigDecimal(val);
    }

    private Date getDate(Cell cell) {
        if (cell == null) return null;

        if (cell.getCellType() == CellType.NUMERIC) {
            return cell.getDateCellValue();
        }

        String val = cell.getStringCellValue().trim();
        if (val.isEmpty()) return null;

        LocalDate localDate = LocalDate.parse(val, DateTimeFormatter.ofPattern("d-MMM-yy"));
        return Date.from(localDate.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
}


