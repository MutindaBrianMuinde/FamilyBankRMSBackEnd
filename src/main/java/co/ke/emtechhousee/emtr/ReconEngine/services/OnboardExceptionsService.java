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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional
public class OnboardExceptionsService {

    private final TransactionsRepository transactionsRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final ModuleTypeRepo moduleTypeRepository;

    // Supported date formats — add more here as needed
    private static final List<DateTimeFormatter> DATE_FORMATTERS = List.of(
            DateTimeFormatter.ofPattern("d-MMM-yy"),        // 5-Jan-25
            DateTimeFormatter.ofPattern("d-MMM-yyyy"),      // 5-Jan-2025
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),      // 05/01/2025
            DateTimeFormatter.ofPattern("d/M/yyyy"),        // 5/1/2025
            DateTimeFormatter.ofPattern("yyyy-MM-dd"),      // 2025-01-05  (ISO)
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),      // 05-01-2025
            DateTimeFormatter.ofPattern("MM/dd/yyyy"),      // 01/05/2025  (US)
            DateTimeFormatter.ofPattern("d MMM yyyy"),      // 5 Jan 2025
            DateTimeFormatter.ofPattern("dd MMM yyyy"),     // 05 Jan 2025
            DateTimeFormatter.ofPattern("dd.MM.yyyy")       // 05.01.2025
    );

    // ─────────────────────────────────────────────────────────────────────────
    // Public API
    // ─────────────────────────────────────────────────────────────────────────

    public TransactionUploadSummary previewTransactions(MultipartFile file, Long moduleTypeId, Long glMaintenanceId) {
        return importTransactions(file, moduleTypeId, glMaintenanceId, false);
    }

    public TransactionUploadSummary saveTransactions(MultipartFile file, Long moduleTypeId, Long glMaintenanceId) {
        return importTransactions(file, moduleTypeId, glMaintenanceId, true);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Core import logic
    // ─────────────────────────────────────────────────────────────────────────

    public TransactionUploadSummary importTransactions(MultipartFile file, Long moduleTypeId, Long glMaintenanceId, boolean saveToDb) {

        BigDecimal totalDebit  = BigDecimal.ZERO;
        BigDecimal totalCredit = BigDecimal.ZERO;
        List<Transactions> transactions = new ArrayList<>();

        try (Workbook workbook = WorkbookFactory.create(file.getInputStream())) {

            Sheet sheet = workbook.getSheetAt(0);
            int headerRowIndex = findHeaderRow(sheet);
            Row headerRow = sheet.getRow(headerRowIndex);

            Map<String, Integer> columnMap = buildColumnIndexMap(headerRow);

            GlMaintenance glMaintenance = glMaintenanceRepository.findById(glMaintenanceId)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "GL Maintenance not found with id: " + glMaintenanceId));

            ModuleType moduleType = moduleTypeRepository.findById(moduleTypeId)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Module Type not found with id: " + moduleTypeId));

            // Resolve date column index once — supports both "date" and "value date"
            int dateColumnIndex = resolveDateColumnIndex(columnMap);

            for (int i = headerRowIndex + 1; i <= sheet.getLastRowNum(); i++) {

                Row row = sheet.getRow(i);
                if (row == null) continue;

                Date reconDate = getDate(row.getCell(dateColumnIndex));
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

                /* ── DR / CR LOGIC ─────────────────────────────────────────── */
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

                /* ── SOURCE LOGIC ───────────────────────────────────────────── */
                String sourceVal = getOptionalString(row, columnMap, "source");
                if ("core banking".equalsIgnoreCase(sourceVal) || "source".equalsIgnoreCase(sourceVal)) {
                    tx.setSource(SourceType.SOURCE);
                } else if ("statement".equalsIgnoreCase(sourceVal) || "destination".equalsIgnoreCase(sourceVal)) {
                    tx.setSource(SourceType.DESTINATION);
                } else {
                    // Fallback when source column is absent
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
                saveToDb
                        ? "Transactions saved successfully"
                        : "Records successfully previewed"
        );
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Scans rows until it finds a cell whose text equals "date" or "value date",
     * which marks the header row.
     */
    private int findHeaderRow(Sheet sheet) {
        for (int i = 0; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;

            for (Cell cell : row) {
                if (cell.getCellType() == CellType.STRING) {
                    String val = cell.getStringCellValue().trim().toLowerCase();
                    if ("date".equals(val) || "value date".equals(val)) {
                        return i;
                    }
                }
            }
        }
        throw new ResourceNotFoundException("File is not in the correct template");
    }

    /**
     * Builds a lowercase key → column-index map from the header row.
     */
    private Map<String, Integer> buildColumnIndexMap(Row headerRow) {
        Map<String, Integer> map = new HashMap<>();
        for (Cell cell : headerRow) {
            cell.setCellType(CellType.STRING);
            map.put(cell.getStringCellValue().trim().toLowerCase(), cell.getColumnIndex());
        }
        return map;
    }

    /**
     * Resolves the date column — prefers "value date", falls back to "date".
     * Throws a clear error when neither is present.
     */
    private int resolveDateColumnIndex(Map<String, Integer> columnMap) {
        if (columnMap.containsKey("value date")) return columnMap.get("value date");
        if (columnMap.containsKey("date"))       return columnMap.get("date");
        throw new ResourceNotFoundException("No 'date' or 'value date' column found in file");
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
        return val.isEmpty() ? BigDecimal.ZERO : new BigDecimal(val);
    }

    /**
     * Parses a date cell that may be:
     *  - A real Excel date (NUMERIC + date-formatted)
     *  - A text string in any of the formats listed in DATE_FORMATTERS
     */
    private Date getDate(Cell cell) {
        if (cell == null) return null;

        // Excel native date — use POI's safe check to avoid treating plain numbers as dates
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getDateCellValue();
        }

        // Force to string and try every registered formatter
        cell.setCellType(CellType.STRING);
        String val = cell.getStringCellValue().trim();
        if (val.isEmpty()) return null;

        for (DateTimeFormatter fmt : DATE_FORMATTERS) {
            try {
                LocalDate localDate = LocalDate.parse(val, fmt);
                return Date.from(localDate.atStartOfDay(ZoneId.systemDefault()).toInstant());
            } catch (Exception ignored) {
                // Try next format
            }
        }

        throw new IllegalArgumentException("Unrecognised date format: '" + val + "'. " +
                "Supported formats: d-MMM-yy, dd/MM/yyyy, yyyy-MM-dd, dd-MM-yyyy, MM/dd/yyyy, dd MMM yyyy, dd.MM.yyyy");
    }
}