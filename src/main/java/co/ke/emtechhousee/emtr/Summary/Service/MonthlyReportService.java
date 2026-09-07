package co.ke.emtechhousee.emtr.Summary.Service;


import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Models.ChargeIdentifier;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Repositories.ChargeIdentifierRepository;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.repository.ReconBranchesRepository;
import co.ke.emtechhousee.emtr.ReconEngine.models.CreditAmortizationMovement;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.CreditAmortizationMovementRepository;
import co.ke.emtechhousee.emtr.Reports.MonthlyReportExcelStyles;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Summary.Models.SummaryConfig;
import co.ke.emtechhousee.emtr.Summary.Repository.SummaryConfigRepository;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.Consants.SYSTEM_MODULES;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository.ReconMgtRepo;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.springframework.beans.BeanUtils;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.commons.compress.archivers.zip.Zip64Mode;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;
import com.fasterxml.jackson.core.type.TypeReference;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.objecthunter.exp4j.Expression;
import net.objecthunter.exp4j.ExpressionBuilder;


@Service
@RequiredArgsConstructor
@Slf4j
public class MonthlyReportService {
    private final GlMaintenanceRepository glMaintenanceRepo;
    private final SummaryConfigRepository summaryConfigRepository;
    private final ObjectMapper objectMapper;
    private final GLBalanceRepository glBalanceRepository;
    private final AuditTrailProvider audit;
    private final SummaryService summaryService;
    private final ModuleTypeRepo moduleTypeRepo;
    private final ReconMgtRepo reconMgtRepo;



    private static final int MONTHLY_REPORT_STREAMING_ROW_WINDOW = 1000;
    private static final int MONTHLY_REPORT_LONG_TEXT_COLUMN_WIDTH = 45 * 256;

    public byte[] generateSummaryMonthlyReport(
            Date reconDate,
            Long moduleId,
            String moduleName,
            Long glMaintenanceId,
            Long sessionId,
            String branchCode
    ) throws Exception {
        SXSSFWorkbook workbook = null;
        try {
            String requestedBranchMode = summaryService.resolveRequestedBranchMode(branchCode);
            Optional<SummaryConfig> configOpt = summaryService.findSummaryConfigByScope(moduleId, "GENERAL", requestedBranchMode)
                    .or(() -> "PER_BRANCH".equals(requestedBranchMode)
                            ? summaryService.findSummaryConfigByScope(moduleId, "GENERAL", "ACCUMULATED")
                            : Optional.empty())
                    .or(() -> summaryConfigRepository.findByModuleTypeId(moduleId));
            String computationTreeJson = configOpt.map(SummaryConfig::getSummaryComputationTree).orElse(null);
            Map<String, Object> tree = computationTreeJson != null
                    ? objectMapper.readValue(computationTreeJson, new TypeReference<LinkedHashMap<String, Object>>() {})
                    : null;
            List<SummaryService.StatusDisplayColumn> configuredColumns = summaryService.parseStatusDisplayColumns(tree != null ? tree.get("displayColumns") : null);
            List<SummaryService.StatusDisplayColumn> displayColumns = summaryService.prependGlColumns(configuredColumns);

            List<GlMaintenance> gls = glMaintenanceId != null
                    ? glMaintenanceRepo.findById(glMaintenanceId).map(List::of).orElse(List.of())
                    : glMaintenanceRepo.findActiveReconciliationGlsManagedUnderModuleType(moduleId);
            if (gls.isEmpty()) {
                throw new IllegalStateException("No active reconciliation GLs found for this module");
            }

            LocalDate reconLocalDate = reconDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            LocalDate previousMonthEndLocal = reconLocalDate.withDayOfMonth(1).minusDays(1);
            Date previousMonthEndDate = Date.from(previousMonthEndLocal.atStartOfDay(ZoneId.systemDefault()).toInstant());
            String previousMonthLabel = new SimpleDateFormat("MMMM").format(previousMonthEndDate) + " Balance";
            String currentMonthLabel = new SimpleDateFormat("MMMM").format(reconDate) + " Balance";
            Optional<ModuleType> moduleTypeOpt = moduleTypeRepo.findById(moduleId);
            boolean includePreviousMonthColumn = moduleTypeOpt
                    .map(moduleType -> reconMgtRepo.existsByReconDateAndModuleTypeAndStatus(previousMonthEndDate, moduleType, ReconMgtStatus.COMPLETED))
                    .orElse(false);
            // Debits are the balance being amortized normally, but credits for a reversed
            // (amortizeCredits) module — see CreditService/ModuleType.
            String balanceSideCreditDebit = moduleTypeOpt
                    .map(moduleType -> Boolean.TRUE.equals(moduleType.getAmortizeCredits()) ? "credit" : "debit")
                    .orElse("debit");
            String exceptionSideCreditDebit =
                    "credit".equals(balanceSideCreditDebit) ? "debit" : "credit";

            List<Transactions> debits = new ArrayList<>();
            Set<Long> debitIds = new HashSet<>();
            for (GlMaintenance gl : gls) {
                for (Transactions debit : summaryService.findTransactionsByStatus("balance", gl, reconDate, SourceType.SOURCE, sessionId, true, balanceSideCreditDebit)) {
                    if (debitIds.add(debit.getId())) {
                        debits.add(debit);
                    }
                }
                for (Transactions credit : summaryService.findTransactionsByStatus(
                        "exception", gl, reconDate, SourceType.SOURCE, sessionId, true, exceptionSideCreditDebit)) {

                    if (debitIds.add(credit.getId())) {
                        debits.add(credit);
                    }
                }

            }
            if (includePreviousMonthColumn) {
                for (GlMaintenance gl : gls) {
                    for (Transactions debit : summaryService.findTransactionsByStatus("balance", gl, previousMonthEndDate, SourceType.SOURCE, sessionId, true, balanceSideCreditDebit)) {
                        if (debitIds.add(debit.getId())) {
                            debits.add(debit);
                        }
                    }
                    for (Transactions credit : summaryService.findTransactionsByStatus(
                            "exception", gl, previousMonthEndDate, SourceType.SOURCE, sessionId, true, exceptionSideCreditDebit)) {

                        if (debitIds.add(credit.getId())) {
                            debits.add(credit);
                        }
                    }
                }

            }
            debits.sort(Comparator.comparing(Transactions::getReconDate, Comparator.nullsLast(Comparator.naturalOrder())));

            workbook = new SXSSFWorkbook(MONTHLY_REPORT_STREAMING_ROW_WINDOW);
            workbook.setZip64Mode(Zip64Mode.AsNeeded);
            workbook.setForceFormulaRecalculation(true);
            MonthlyReportExcelStyles styles = new MonthlyReportExcelStyles(workbook);
            Sheet sheet = workbook.createSheet("Monthly Report");


            List<BigDecimal> previousMonthValues = new ArrayList<>(debits.size());
            List<BigDecimal> currentMonthValues = new ArrayList<>(debits.size());
            List<BigDecimal> movementValues = new ArrayList<>(debits.size());
            BigDecimal totalPreviousMonth = BigDecimal.ZERO;
            BigDecimal totalCurrentMonth = BigDecimal.ZERO;
            BigDecimal totalMovement = BigDecimal.ZERO;
            for (Transactions debit : debits) {
                BigDecimal currentMonthBalance = summaryService.resolveCreditAmortizationTrackedAmount(debit, reconDate);
                currentMonthBalance = currentMonthBalance != null
                        ? currentMonthBalance
                        : BigDecimal.ZERO;

                if (CONSTANTS.Debit.equalsIgnoreCase(debit.getTranType())) {
                    currentMonthBalance = currentMonthBalance.negate();
                }
                currentMonthValues.add(currentMonthBalance);
                totalCurrentMonth = totalCurrentMonth.add(currentMonthBalance);

                if (includePreviousMonthColumn) {

                    boolean existedAsOfPreviousMonth = debit.getReconDate() == null || !debit.getReconDate().after(previousMonthEndDate);

                    BigDecimal previousMonthBalance = existedAsOfPreviousMonth
                            ? summaryService.resolveCreditAmortizationTrackedAmount(debit, previousMonthEndDate)
                            : BigDecimal.ZERO;

                    previousMonthBalance = previousMonthBalance != null
                            ? previousMonthBalance
                            : BigDecimal.ZERO;

                    if (CONSTANTS.Debit.equalsIgnoreCase(debit.getTranType())) {
                        previousMonthBalance = previousMonthBalance.negate();
                    }
                    previousMonthValues.add(previousMonthBalance);
                    totalPreviousMonth = totalPreviousMonth.add(previousMonthBalance);
                    if (existedAsOfPreviousMonth) {
                        BigDecimal movement = currentMonthBalance.subtract(previousMonthBalance);
                        movementValues.add(movement);
                        totalMovement = totalMovement.add(movement);
                    } else {
                        movementValues.add(null);
                    }
                }
            }

            int nextColIdx = displayColumns.size();
            int previousMonthColIdx = includePreviousMonthColumn ? nextColIdx++ : -1;
            int currentMonthColIdx = nextColIdx++;
            int movementColIdx = includePreviousMonthColumn ? nextColIdx++ : -1;
            String movementLabel = "Movement";
            int labelColIdx = (includePreviousMonthColumn ? previousMonthColIdx : currentMonthColIdx) - 1;


            double glBalancePreviousMonth = includePreviousMonthColumn ? gls.stream()
                    .map(gl -> glBalanceRepository.findByGlMaintenance_IdAndReconDateAndSourceType(gl.getId(), previousMonthEndDate, SourceType.SOURCE))
                    .filter(Optional::isPresent).map(Optional::get)
                    .map(GLBalance::getClosingBalance).filter(Objects::nonNull)
                    .mapToDouble(Double::doubleValue).sum() : 0d;
            double glBalanceCurrentMonth = gls.stream()
                    .map(gl -> glBalanceRepository.findByGlMaintenance_IdAndReconDateAndSourceType(gl.getId(), reconDate, SourceType.SOURCE))
                    .filter(Optional::isPresent).map(Optional::get)
                    .map(GLBalance::getClosingBalance).filter(Objects::nonNull)
                    .mapToDouble(Double::doubleValue).sum();


            double variancePreviousMonth = glBalancePreviousMonth - totalPreviousMonth.doubleValue();
            double varianceCurrentMonth = glBalanceCurrentMonth - totalCurrentMonth.doubleValue();

            String accountLabel = gls.size() == 1 ? gls.get(0).getGlNumber() : moduleName;

            double varianceAlertThreshold = 0.01;

            Row accountHeaderRow = sheet.createRow(0);
            Cell accountLabelCell = accountHeaderRow.createCell(2);
            accountLabelCell.setCellValue("Account");
            accountLabelCell.setCellStyle(styles.headerLabel);
            Cell descriptionLabelCell = accountHeaderRow.createCell(3);
            descriptionLabelCell.setCellValue("Description");
            descriptionLabelCell.setCellStyle(styles.headerLabel);

            Row accountValueRow = sheet.createRow(1);
            accountValueRow.createCell(2).setCellValue(Objects.toString(accountLabel, ""));
            accountValueRow.createCell(3).setCellValue(Objects.toString(moduleName, ""));

            Row reconDateRow = sheet.createRow(2);
            reconDateRow.createCell(2).setCellValue(new SimpleDateFormat("yyyy-MM-dd").format(reconDate));

            sheet.createRow(3);

            Row varianceRow = sheet.createRow(4);
            Cell varianceLabelCell = varianceRow.createCell(labelColIdx);
            varianceLabelCell.setCellValue("VAR");
            varianceLabelCell.setCellStyle(styles.boxedLabel);
            if (includePreviousMonthColumn) {
                Cell variancePreviousCell = varianceRow.createCell(previousMonthColIdx);
                variancePreviousCell.setCellValue(variancePreviousMonth);
                variancePreviousCell.setCellStyle(Math.abs(variancePreviousMonth) > varianceAlertThreshold ? styles.boxedAmountAlert : styles.boxedAmount);
            }
            Cell varianceCurrentCell = varianceRow.createCell(currentMonthColIdx);
            varianceCurrentCell.setCellValue(varianceCurrentMonth);
            varianceCurrentCell.setCellStyle(Math.abs(varianceCurrentMonth) > varianceAlertThreshold ? styles.boxedAmountAlert : styles.boxedAmount);

            Row glBalRow = sheet.createRow(5);
            Cell glBalLabelCell = glBalRow.createCell(labelColIdx);
            glBalLabelCell.setCellValue("GL BAL");
            glBalLabelCell.setCellStyle(styles.boxedLabel);
            if (includePreviousMonthColumn) {
                Cell glBalPreviousCell = glBalRow.createCell(previousMonthColIdx);
                glBalPreviousCell.setCellValue(glBalancePreviousMonth);
                glBalPreviousCell.setCellStyle(styles.boxedAmount);
            }
            Cell glBalCurrentCell = glBalRow.createCell(currentMonthColIdx);
            glBalCurrentCell.setCellValue(glBalanceCurrentMonth);
            glBalCurrentCell.setCellStyle(styles.boxedAmount);

            Row totalsRow = sheet.createRow(6);
            Cell totalsLabelCell = totalsRow.createCell(labelColIdx);
            totalsLabelCell.setCellValue("Grand Total");
            totalsLabelCell.setCellStyle(styles.boxedLabel);
            if (includePreviousMonthColumn) {
                Cell previousMonthTotalCell = totalsRow.createCell(previousMonthColIdx);
                previousMonthTotalCell.setCellValue(totalPreviousMonth.doubleValue());
                previousMonthTotalCell.setCellStyle(styles.boxedAmount);
            }
            Cell currentMonthTotalCell = totalsRow.createCell(currentMonthColIdx);
            currentMonthTotalCell.setCellValue(totalCurrentMonth.doubleValue());
            currentMonthTotalCell.setCellStyle(styles.boxedAmount);
            if (includePreviousMonthColumn) {
                Cell movementTotalCell = totalsRow.createCell(movementColIdx);
                movementTotalCell.setCellValue(totalMovement.doubleValue());
                movementTotalCell.setCellStyle(styles.boxedAmount);
            }

            Row headerRow = sheet.createRow(7);
            int headerCol = 0;
            for (SummaryService.StatusDisplayColumn column : displayColumns) {
                Cell cell = headerRow.createCell(headerCol++);
                cell.setCellValue(column.label());
                cell.setCellStyle(styles.tableHeader);
            }
            if (includePreviousMonthColumn) {
                Cell previousMonthHeader = headerRow.createCell(headerCol++);
                previousMonthHeader.setCellValue(previousMonthLabel);
                previousMonthHeader.setCellStyle(styles.tableHeader);
            }
            Cell currentMonthHeader = headerRow.createCell(headerCol++);
            currentMonthHeader.setCellValue(currentMonthLabel);
            currentMonthHeader.setCellStyle(styles.tableHeader);
            if (includePreviousMonthColumn) {
                Cell movementHeader = headerRow.createCell(headerCol);
                movementHeader.setCellValue(movementLabel);
                movementHeader.setCellStyle(styles.tableHeader);
            }

            int rowIdx = 8;
            for (int i = 0; i < debits.size(); i++) {
                Transactions debit = debits.get(i);
                Row row = sheet.createRow(rowIdx++);
                int colIdx = 0;
                for (SummaryService.StatusDisplayColumn column : displayColumns) {
                    summaryService.writeStatusColumnValue(row, colIdx++, column, debit, styles.amount, false, reconDate);
                }

                if (includePreviousMonthColumn) {
                    Cell previousMonthCell = row.createCell(colIdx++);
                    previousMonthCell.setCellValue(previousMonthValues.get(i).doubleValue());
                    previousMonthCell.setCellStyle(styles.amount);
                }

                Cell currentMonthCell = row.createCell(colIdx++);
                currentMonthCell.setCellValue(currentMonthValues.get(i).doubleValue());
                currentMonthCell.setCellStyle(styles.amount);

                if (includePreviousMonthColumn) {
                    Cell movementCell = row.createCell(colIdx);
                    BigDecimal movementValue = movementValues.get(i);
                    if (movementValue != null) {
                        movementCell.setCellValue(movementValue.doubleValue());
                    } else {
                        movementCell.setCellValue("-");
                    }
                    movementCell.setCellStyle(styles.amount);
                }
            }

            List<SummaryService.StatusDisplayColumn> columnsForWidth = new ArrayList<>(displayColumns);
            if (includePreviousMonthColumn) {
                columnsForWidth.add(new SummaryService.StatusDisplayColumn("tranAmount", previousMonthLabel, "field", ""));
            }
            columnsForWidth.add(new SummaryService.StatusDisplayColumn("tranAmount", currentMonthLabel, "field", ""));
            if (includePreviousMonthColumn) {
                columnsForWidth.add(new SummaryService.StatusDisplayColumn("tranAmount", movementLabel, "field", ""));
            }
            summaryService.applyStatusColumnWidths(sheet, columnsForWidth);
            widenLongTextColumn(sheet, displayColumns, "tranParticular");


            int maxUsedColIdx = Math.max(3, Math.max(currentMonthColIdx, movementColIdx));
            int columnWidthPadding = 2 * 256;
            for (int col = 0; col <= maxUsedColIdx; col++) {
                sheet.setColumnWidth(col, sheet.getColumnWidth(col) + columnWidthPadding);
            }

            log.info("Monthly report rendered {} debit(s) for module={}, reconDate={}", debits.size(), moduleId, reconDate);

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            workbook.close();

            audit.log(SYSTEM_MODULES.SUMMARY, AuditEventType.DOWNLOAD, AuditEventStatus.SUCCESS,
                    Map.of("moduleId", moduleId, "moduleName", moduleName, "reconDate", reconDate, "debitCount", debits.size()),
                    "Generated monthly report for module: " + moduleName);
            return out.toByteArray();
        } catch (Exception e) {
            audit.log(SYSTEM_MODULES.SUMMARY, AuditEventType.DOWNLOAD, AuditEventStatus.FAILED,
                    Map.of("moduleId", String.valueOf(moduleId), "moduleName", String.valueOf(moduleName), "reconDate", String.valueOf(reconDate), "reason", String.valueOf(e.getMessage())),
                    "Failed to generate monthly report for module: " + moduleName);
            throw e;
        } finally {
            if (workbook != null) {
                workbook.dispose();
            }
        }
    }

    private void widenLongTextColumn(Sheet sheet, List<SummaryService.StatusDisplayColumn> displayColumns, String field) {
        for (int i = 0; i < displayColumns.size(); i++) {
            if (field.equalsIgnoreCase(displayColumns.get(i).field())) {
                if (sheet.getColumnWidth(i) < MONTHLY_REPORT_LONG_TEXT_COLUMN_WIDTH) {
                    sheet.setColumnWidth(i, MONTHLY_REPORT_LONG_TEXT_COLUMN_WIDTH);
                }
                return;
            }
        }
    }
}
