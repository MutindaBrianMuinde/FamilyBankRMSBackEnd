package co.ke.emtechhousee.emtr.Summary.Service;

import co.ke.emtechhousee.emtr.ChargeIdentifier.Models.ChargeIdentifier;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Repositories.ChargeIdentifierRepository;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.Reports.SummaryExcelStyles;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Summary.Models.SummaryConfig;
import co.ke.emtechhousee.emtr.Summary.Repository.SummaryConfigRepository;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import com.fasterxml.jackson.core.type.TypeReference;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.objecthunter.exp4j.Expression;
import net.objecthunter.exp4j.ExpressionBuilder;

@Service
@RequiredArgsConstructor
@Slf4j
public class SummaryService {

    private final GlMaintenanceRepository glMaintenanceRepo;
    private final SummaryConfigRepository summaryConfigRepository;
    private final ObjectMapper objectMapper;
    private final GLBalanceRepository glBalanceRepository;
    private final TransactionsRepository transactionsRepository;
    private final ChargeIdentifierRepository chargeIdentifierRepository;

    public byte[] generateSummaryExcel(Date reconDate, Long moduleId, String moduleName) throws Exception {
        Optional<SummaryConfig> configOpt = summaryConfigRepository.findByModuleTypeId(moduleId);
        List<GlMaintenance> activeGls = glMaintenanceRepo.findActiveReconciliationGlsManagedUnderModuleType(moduleId);
        String computationTreeJson = configOpt.map(SummaryConfig::getSummaryComputationTree).orElse(null);
        String customBalances = configOpt.map(SummaryConfig::getCustomBalances).orElse(null);
        if (activeGls.isEmpty()) {
            throw new IllegalStateException("No active reconciliation GLs found for this module");
        }


        Workbook workbook = new XSSFWorkbook();
        SummaryExcelStyles styles = new SummaryExcelStyles(workbook);

        for (GlMaintenance gl : activeGls) {
            Sheet sheet = workbook.createSheet(gl.getGlNumber());
            int rowIdx = 0;
            Row dateRow = sheet.createRow(rowIdx++);
            dateRow.setHeightInPoints(26);
            createCell(dateRow, 0, "STATEMENT DATE", styles.headerLabel);
            createCell(dateRow, 1, new SimpleDateFormat("dd/MM/yyyy").format(reconDate), styles.headerValue);

            Row glNoRow = sheet.createRow(rowIdx++);
            glNoRow.setHeightInPoints(26);
            createCell(glNoRow, 0, "GL NO", styles.headerLabel);
            createCell(glNoRow, 1, gl.getGlNumber(), styles.headerValue);

            Row glNameRow = sheet.createRow(rowIdx++);
            glNameRow.setHeightInPoints(26);
            createCell(glNameRow, 0, "GL NAME", styles.headerLabel);
            createCell(glNameRow, 1, gl.getGlName(), styles.headerValue);

            rowIdx ++;



            if (computationTreeJson != null) {
                Map<String, Object> tree = objectMapper.readValue(computationTreeJson, new TypeReference<LinkedHashMap<String, Object>>() {});

                rowIdx = renderComputationTree(sheet, rowIdx, tree, gl, reconDate, styles, customBalances);

                List<String> statusKeys = extractStatusKeys(tree);

                rowIdx += 2;

                for (String statusKey : statusKeys) {
                    rowIdx = renderStatusSection(
                            sheet,
                            rowIdx,
                            statusKey,
                            gl,
                            reconDate,
                            styles
                    );
                }


            }



            sheet.setColumnWidth(0, 40 * 256);
            sheet.setColumnWidth(1, 40 * 256);
            sheet.setColumnWidth(2, 40 * 256);
            sheet.setColumnWidth(3, 40 * 256);
            sheet.setColumnWidth(4, 40 * 256);
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        workbook.close();

        return out.toByteArray();
    }

    private int renderComputationTree(Sheet sheet, int rowIdx, Map<String, Object> tree, GlMaintenance gl, Date reconDate, SummaryExcelStyles styles, String customBalances) {
        int step = 1;
        String firstKey = (String) tree.get("value_1");
        double running = resolveValue(firstKey, gl, reconDate, customBalances);
        rowIdx = createSummaryLine(sheet, rowIdx, resolveLabel(firstKey), running, styles.amount);
        while (true) {
            String operator = (String) tree.get("operator_" + step);
            if (operator == null) break;
            String nextKey = (String) tree.get("value_" + (step + 1));
            double nextValue = resolveValue(nextKey, gl, reconDate, customBalances);

            rowIdx = createSummaryLine(sheet, rowIdx, resolveLabel(nextKey), nextValue, styles.amount);

            if ("minus".equalsIgnoreCase(operator)) {
                running -= nextValue;
            } else if ("plus".equalsIgnoreCase(operator)) {
                running += nextValue;
            }

            String computedName = (String) tree.get("computed_value_name_" + step);

            if (computedName != null) {
                rowIdx = createSummaryLine(sheet, rowIdx, computedName, running, styles.variance);
            }

            step++;
        }

        return rowIdx;
    }
    private String resolveLabel(String key) {

        if (key == null) return "";

        if (!key.startsWith("balance_") && !key.startsWith("status_")) {
            return key;
        }

        String label;

        if (key.startsWith("balance_")) {
            label = key.substring("balance_".length());
        } else {
            label = key.substring("status_".length());
        }

        if (label.contains("_plus")) {
            String firstPart = label.substring(0, label.indexOf("_plus"));
            String lastPart = label.substring(label.lastIndexOf("_") + 1);
            label = firstPart + "_" + lastPart;
        }

        label = label.replace("_", " ");
        return capitalize(label);
    }

    private String capitalize(String text) {
        String[] parts = text.split(" ");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            sb.append(Character.toUpperCase(p.charAt(0)))
                    .append(p.substring(1))
                    .append(" ");
        }
        return sb.toString().trim();
    }

    private double resolveValue(
            String key,
            GlMaintenance gl,
            Date reconDate,
            String customBalances
    ) {
        if (key == null) return 0.0;

        if (key.startsWith("balance_")) {

            SourceType sourceType = extractSourceType(key);

            if (sourceType == SourceType.OTHER && customBalances != null) {
                try {
                    ObjectMapper mapper = new ObjectMapper();
                    JsonNode root = mapper.readTree(customBalances);

                    JsonNode matchingNode = root.get(key);

                    if (matchingNode != null) {

                        String from = matchingNode.path("from").asText();

                        log.info("Custom balance found for key {} -> {}", key, matchingNode.toPrettyString());

                        if ("CALCULATION".equalsIgnoreCase(from)) {

                            String calculation = matchingNode.path("calculation").asText();

                            return evaluateCalculationTree(
                                    calculation,
                                    gl,
                                    reconDate,
                                    customBalances
                            );
                        }

                    } else {
                        log.warn("No custom balance found for key {}", key);
                    }

                } catch (Exception e) {
                    log.error("Failed to parse custom balances JSON", e);
                }
            }

            return glBalanceRepository
                    .findByGlAccountAndReconDateAndSourceType(
                            gl.getGlNumber(),
                            reconDate,
                            sourceType
                    )
                    .map(GLBalance::getClosingBalance)
                    .orElse(0.0);
        }

        if (key.startsWith("status_")) {

            log.info("Key for status {}", key);

            SourceType sourceType = extractSourceType(key);
            String extractStatus = extractStatus(key);
            if (extractStatus.contains("_plus_")) {

                // status becomes the first part before _plus_
                String status = extractStatus.split("_plus_")[0];

                double baseAmount = 0.0;
                double chargesTotal = 0.0;

                if (extractStatus.contains("pending")) {
                    baseAmount = transactionsRepository
                            .sumTranAmountByStatusIgnoreCase(status, gl, reconDate, sourceType);
                } else {
                    baseAmount = transactionsRepository
                            .sumTranAmountByStatusAndSource(status, gl, reconDate, sourceType);
                }

                if (extractStatus.contains("charge")) {
                    List<String> transactionRrns =
                            transactionsRepository.findRrnsByStatusAndSourceAndReconDateAndGl(
                                    status, sourceType, reconDate, gl.getId());

                    List<Transactions> charges = findRelatedChargesByRrns(
                            gl,
                            sourceType,
                            reconDate,
                            transactionRrns
                    );

                     chargesTotal = charges.stream()
                            .map(Transactions::getTranAmount)
                            .filter(Objects::nonNull)
                            .reduce(BigDecimal.ZERO, BigDecimal::add).doubleValue();
                }

                return baseAmount + chargesTotal;
            }

            return transactionsRepository.sumTranAmountByStatusAndSource(extractStatus, gl, reconDate, sourceType);
        }

        return 0.0;
    }

    private double evaluateCalculationTree(
            String calculation,
            GlMaintenance gl,
            Date reconDate,
            String customBalances
    ) {

        log.info("Evaluating calculation tree: {}", calculation);

        String resolvedExpression = calculation;

        Pattern pattern = Pattern.compile("[a-zA-Z_]+");
        Matcher matcher = pattern.matcher(calculation);

        while (matcher.find()) {

            String placeholder = matcher.group();

            double value = resolvePlaceholder(
                    placeholder,
                    gl,
                    reconDate,
                    customBalances
            );

            log.info("Resolved placeholder {} -> {}", placeholder, value);

            resolvedExpression = resolvedExpression.replace(
                    placeholder,
                    String.valueOf(value)
            );
        }

        log.info("Final expression after replacement: {}", resolvedExpression);

        return evaluateMathExpression(resolvedExpression);
    }
    private double evaluateMathExpression(String expression) {

        try {

            Expression exp = new ExpressionBuilder(expression).build();

            return exp.evaluate();

        } catch (Exception e) {

            log.error("Failed to evaluate expression {}", expression, e);

            return 0.0;
        }
    }

    private double resolvePlaceholder(
            String placeholder,
            GlMaintenance gl,
            Date reconDate,
            String customBalances
    ) {

        if (placeholder.contains("previous_day")) {

            String[] parts = placeholder.split("_");
            String sourceName = parts[parts.length - 1];

            Date previousDate = Date.from(reconDate.toInstant().minus(1, ChronoUnit.DAYS));

            return glBalanceRepository.findByGlAccountAndReconDateAndCustomSourceIgnoreCase(gl.getGlNumber(), previousDate, sourceName).map(GLBalance::getClosingBalance).orElse(0.0);
        }

        if ("float".equalsIgnoreCase(placeholder)) {

            Double sum = transactionsRepository.sumTranAmountByStatus("float", gl, reconDate);

            return sum != null ? sum : 0.0;
        }

        return 0.0;
    }

    private SourceType extractSourceType(String key) {
        if (key.endsWith("_source")) {
            return SourceType.SOURCE;
        }else if (key.endsWith("_destination")) {
            return SourceType.DESTINATION;
        }else if(key.contains("custom")){
            return SourceType.OTHER;

        }
        throw new IllegalArgumentException(
                "Invalid source type in computation key: " + key
        );
    }



    private int createSummaryLine(
            Sheet sheet,
            int rowIdx,
            String label,
            double value,
            CellStyle style
    ) {

        Row row = sheet.createRow(rowIdx++);
        row.setHeightInPoints(24);

        createCell(row, 0, label, null);
        createAmount(row, 3, value, style);

        return rowIdx;
    }



    private String extractStatus(String key) {
        String withoutPrefix = key.replace("status_", "");
        if (withoutPrefix.endsWith("_source")) {
            return withoutPrefix.replace("_source", "");
        }
        if (withoutPrefix.endsWith("_destination")) {
            return withoutPrefix.replace("_destination", "");
        }
        throw new IllegalArgumentException("Invalid status key: " + key);
    }

    private List<String> extractStatusKeys(Map<String, Object> tree) {
        return tree.values().stream()
                .filter(v -> v instanceof String)
                .map(String.class::cast)
                .filter(v -> v.startsWith("status_"))
                .distinct()
                .toList();
    }
    private StatusDescriptor parseStatusKey(String key) {
        if (key == null || !key.startsWith("status_")) {
            throw new IllegalArgumentException("Invalid status key: " + key);
        }

        return new StatusDescriptor(extractStatus(key), extractSourceType(key));
    }

    record StatusDescriptor(String status, SourceType sourceType) {
        boolean includesCharges() {
            return status != null && status.contains("_plus_charge");
        }

        String baseStatus() {
            if (!includesCharges()) {
                return status;
            }
            return status.split("_plus_")[0];
        }
    }

    private int renderStatusSection(
            Sheet sheet,
            int rowIdx,
            String statusKey,
            GlMaintenance gl,
            Date reconDate,
            SummaryExcelStyles styles
    ) {

        StatusDescriptor descriptor = parseStatusKey(statusKey);

        String title = resolveLabel(statusKey).toUpperCase() + " " +
                descriptor.sourceType().name();
        log.info("Title {}", title);
        log.info("Status Key {}", statusKey);

        Row titleRow = sheet.createRow(rowIdx++);
        createCell(titleRow, 0, title, styles.sectionHeader);
        sheet.addMergedRegion(new CellRangeAddress(
                titleRow.getRowNum(),
                titleRow.getRowNum(),
                0, 4
        ));

        // ===== TABLE HEADER =====
        Row header = sheet.createRow(rowIdx++);
        createCell(header, 0, "Date", styles.tableHeader);
        createCell(header, 1, "Ref No", styles.tableHeader);
        createCell(header, 2, "Narration", styles.tableHeader);
        createCell(header, 3, "Amount", styles.tableHeader);
        createCell(header, 4, "Aging", styles.tableHeader);

        List<Transactions> txs = transactionsRepository.findByStatusIgnoreCaseAndGlAndDateAndSource(
                descriptor.baseStatus(),
                gl,
                reconDate,
                descriptor.sourceType()
        );
        List<Transactions> charges = descriptor.includesCharges()
                ? findRelatedChargesByRrns(
                        gl,
                        descriptor.sourceType(),
                        reconDate,
                        txs.stream()
                                .map(Transactions::getRrn)
                                .filter(Objects::nonNull)
                                .distinct()
                                .toList()
                )
                : Collections.emptyList();

        for (Transactions tx : txs) {
            Row r = sheet.createRow(rowIdx++);
            double amount = toSignedAmount(tx);
            createCell(r, 0, safeFormatDate(tx.getTranDate()), null);
            createCell(r, 1, tx.getRrn(), null);
            createCell(r, 2, tx.getTranParticular(), null);
            createAmount(r, 3, amount, styles.amount);
            createCell(r, 4, tx.getAgeInDays(), null);
        }

        if (!charges.isEmpty()) {
            Row chargesTitleRow = sheet.createRow(rowIdx++);
            createCell(chargesTitleRow, 0, "CHARGES", styles.sectionHeader);
            sheet.addMergedRegion(new CellRangeAddress(
                    chargesTitleRow.getRowNum(),
                    chargesTitleRow.getRowNum(),
                    0, 4
            ));

            Row chargesHeader = sheet.createRow(rowIdx++);
            createCell(chargesHeader, 0, "Date", styles.tableHeader);
            createCell(chargesHeader, 1, "Ref No", styles.tableHeader);
            createCell(chargesHeader, 2, "Narration", styles.tableHeader);
            createCell(chargesHeader, 3, "Amount", styles.tableHeader);
            createCell(chargesHeader, 4, "Aging", styles.tableHeader);

            for (Transactions charge : charges) {
                Row chargeRow = sheet.createRow(rowIdx++);
                createCell(chargeRow, 0, safeFormatDate(charge.getTranDate()), null);
                createCell(chargeRow, 1, charge.getRrn(), null);
                createCell(chargeRow, 2, buildChargeNarration(charge), null);
                createAmount(chargeRow, 3, toSignedAmount(charge), styles.amount);
                createCell(chargeRow, 4, charge.getAgeInDays(), null);
            }
        }
        return rowIdx + 1;
    }

    private double toSignedAmount(Transactions tx) {
        double amount = tx.getTranAmount() != null ? tx.getTranAmount().doubleValue() : 0.0;
        if ("D".equalsIgnoreCase(tx.getTranType())) {
            return -amount;
        }
        return amount;
    }

    private String buildChargeNarration(Transactions charge) {
        String statusLabel = charge.getStatus() == null ? "Charge" : capitalize(charge.getStatus().replace("_", " "));
        String particulars = charge.getTranParticular();
        if (particulars == null || particulars.isBlank()) {
            return statusLabel;
        }
        return statusLabel + ": " + particulars;
    }

    private List<Transactions> findRelatedChargesByRrns(
            GlMaintenance gl,
            SourceType sourceType,
            Date reconDate,
            List<String> rrns
    ) {
        if (rrns == null || rrns.isEmpty()) {
            return Collections.emptyList();
        }

        List<String> chargeStatuses = getChargeStatuses(gl.getId(), sourceType);
        if (chargeStatuses.isEmpty()) {
            return Collections.emptyList();
        }

        return transactionsRepository.findTransactionsByStatusRrnReconDateAndGl(
                chargeStatuses,
                rrns,
                reconDate,
                gl.getId(),
                sourceType
        );
    }

    private List<String> getChargeStatuses(Long glId, SourceType sourceType) {
        return chargeIdentifierRepository.findByGlMaintenance_IdAndSourceType(glId, sourceType).stream()
                .map(ChargeIdentifier::getConditions)
                .map(this::extractChargeStatus)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    private String extractChargeStatus(String conditions) {
        try {
            JsonNode node = objectMapper.readTree(conditions);
            JsonNode statusNode = node.get("status");
            if (statusNode == null || statusNode.asText().isBlank()) {
                return null;
            }
            return statusNode.asText();
        } catch (Exception e) {
            log.error("Error parsing charge identifier", e);
            return null;
        }
    }

    private void createCell(Row row, int col, long value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        if (style != null) cell.setCellStyle(style);
    }


    private void createCell(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        if (style != null) cell.setCellStyle(style);
    }

    private void createAmount(Row row, int col, double value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        if (style != null) cell.setCellStyle(style);
    }

    private String safeFormatDate(Date date) {
        return date == null ? "" : new SimpleDateFormat("dd/MM/yyyy").format(date);
    }


}
