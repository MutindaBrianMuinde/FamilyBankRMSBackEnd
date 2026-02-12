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

    public TransactionUploadSummary previewTransactions(MultipartFile file, Long moduleTypeId, Long glMaintenanceId, boolean saveToDb) {
        return importTransactions(file, moduleTypeId, glMaintenanceId, false);
    }

    public TransactionUploadSummary saveTransactions(MultipartFile file, Long moduleTypeId, Long glMaintenanceId, boolean saveToDb) {
        return importTransactions(file, moduleTypeId, glMaintenanceId, true);
    }

    public TransactionUploadSummary importTransactions(MultipartFile file, Long moduleTypeId, Long glMaintenanceId, boolean saveToDb) {

        BigDecimal totalDebit = BigDecimal.ZERO;
        BigDecimal totalCredit = BigDecimal.ZERO;
        List<Transactions> transactions = new ArrayList<>();

        try (Workbook workbook = WorkbookFactory.create(file.getInputStream())) {

            Sheet sheet = workbook.getSheetAt(0);
            int startRow = findTransactionStartRow(sheet);

            GlMaintenance glMaintenance = glMaintenanceRepository.findById(glMaintenanceId)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "GL Maintenance not found with id: " + glMaintenanceId));

            ModuleType moduleType = moduleTypeRepository.findById(moduleTypeId)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Module Type not found with id: " + moduleTypeId));

            for (int i = startRow; i <= sheet.getLastRowNum(); i++) {

                Row row = sheet.getRow(i);
                if (row == null) continue;

                Cell dateCell = row.getCell(0);
                if (dateCell == null || dateCell.getCellType() == CellType.BLANK) {
                    continue; // skip summary/footer rows
                }

                Date reconDate = getDate(dateCell);
                if (reconDate == null) continue;

                BigDecimal rawAmount = getDecimal(row.getCell(3));
                if (rawAmount == null || rawAmount.compareTo(BigDecimal.ZERO) == 0) continue;

                Transactions tx = new Transactions();
                tx.setReconDate(reconDate);
                tx.setRrn(getString(row.getCell(1)));
                tx.setTranParticular(getString(row.getCell(2)));

                if (rawAmount.signum() < 0) {
                    BigDecimal amount = rawAmount.abs();
                    tx.setTranType("D");
                    tx.setTranAmount(amount);
                    tx.setTotalAmount(amount);
                    tx.setSource(SourceType.SOURCE);
                    totalDebit = totalDebit.add(amount);
                } else {
                    tx.setTranType("C");
                    tx.setTranAmount(rawAmount);
                    tx.setTotalAmount(rawAmount);
                    tx.setSource(SourceType.DESTINATION);
                    totalCredit = totalCredit.add(rawAmount);
                }

                tx.setGlMaintenance(glMaintenance);
                tx.setModuleType(moduleType);
                tx.setStatus(CONSTANTS.EXCEPTION);
                tx.setProcessedDate(new Date());

                transactions.add(tx);
            }

            if (transactions.isEmpty()) {
                return new TransactionUploadSummary(
                        0,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        "File is not in the correct template"
                );
            }

            if (saveToDb) {
                transactionsRepository.saveAll(transactions);
            }

        } catch (Exception e) {
            return new TransactionUploadSummary(
                    0,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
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

    private int findTransactionStartRow(Sheet sheet) {
        for (int i = 0; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;

            Cell cell = row.getCell(0);
            if (cell != null &&
                cell.getCellType() == CellType.STRING &&
                "date".equalsIgnoreCase(cell.getStringCellValue().trim())) {
                return i + 1;
            }
        }
        throw new ResourceNotFoundException("File is not in the correct template");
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

        String value = cell.getStringCellValue().replace(",", "").trim();
        return value.isEmpty() ? BigDecimal.ZERO : new BigDecimal(value);
    }

    private Date getDate(Cell cell) {
        if (cell.getCellType() == CellType.NUMERIC) {
            return cell.getDateCellValue();
        }

        if (cell.getCellType() == CellType.STRING) {
            String value = cell.getStringCellValue().trim();
            if (value.isEmpty()) return null;

            LocalDate localDate = LocalDate.parse(value, DateTimeFormatter.ofPattern("d-MMM-yy"));
            return Date.from(localDate.atStartOfDay(ZoneId.systemDefault()).toInstant());
        }
        return null;
    }
}
