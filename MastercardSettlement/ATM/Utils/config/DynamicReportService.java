package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Dynamic Report Service - Generates reports based entirely on database configuration.
 * Uses UNIFIED mc_report_line_config table - no separate mc_query_config needed.
 */
@Service
@Slf4j
public class DynamicReportService {

    @Autowired
    private DynamicAnalyticsService analyticsService;

    @Autowired
    private ReportLineConfigRepository reportLineConfigRepository;

    @Autowired
    private CountryRepository countryRepository;

    /**
     * Generate a complete report for a given date.
     * All report lines come from database configuration.
     */
    public List<ReportLine> generateReport(String reconDate) {
        // Execute all queries first to populate cache
        analyticsService.executeAllQueries(reconDate);

        // Get all active report line configurations ordered by display order
        List<ReportLineConfig> lineConfigs = reportLineConfigRepository
                .findByShowInReportTrueAndActiveTrueOrderByDisplayOrder();

        List<ReportLine> reportLines = new ArrayList<>();

        for (ReportLineConfig config : lineConfigs) {
            ReportLine line = buildReportLine(config, reconDate);
            if (line != null && shouldIncludeLine(line)) {
                reportLines.add(line);
            }
        }

        return reportLines;
    }

    /**
     * Generate report for a specific currency.
     */
    public List<ReportLine> generateReportByCurrency(String currencyCode, String reconDate) {
        analyticsService.executeAllQueries(reconDate);

        List<ReportLineConfig> lineConfigs = reportLineConfigRepository
                .findByCurrencyCodeAndActiveTrueOrderByDisplayOrder(currencyCode);

        return lineConfigs.stream()
                .map(config -> buildReportLine(config, reconDate))
                .filter(line -> line != null && shouldIncludeLine(line))
                .collect(Collectors.toList());
    }

    /**
     * Generate report for a specific country/group.
     */
    public List<ReportLine> generateReportByCountry(String countryCode, String reconDate) {
        analyticsService.executeAllQueries(reconDate);

        List<ReportLineConfig> lineConfigs = reportLineConfigRepository
                .findByGroupNameAndActiveTrueOrderByDisplayOrder(countryCode);

        return lineConfigs.stream()
                .map(config -> buildReportLine(config, reconDate))
                .filter(line -> line != null && shouldIncludeLine(line))
                .collect(Collectors.toList());
    }

    /**
     * Build a single report line from configuration.
     * Entry type (DEBIT/CREDIT) comes directly from ReportLineConfig.entryType.
     */
    private ReportLine buildReportLine(ReportLineConfig config, String reconDate) {
        try {
            // Get amount from configured SQL query directly in ReportLineConfig
            BigDecimal amount = calculateAmount(config);

            ReportLine.ReportLineBuilder builder = ReportLine.builder()
                    .lineCode(config.getLineCode())
                    .displayName(config.getDisplayName())
                    .currencyCode(config.getCurrencyCode())
                    .displayOrder(config.getDisplayOrder())
                    .groupName(config.getGroupName())
                    .isSeparator(config.getLineType() == ReportLineConfig.ReportLineType.SEPARATOR)
                    .isTotal(config.getLineType() == ReportLineConfig.ReportLineType.TOTAL);

            // Get GL number from configuration
            if (config.getGlNumber() != null && !config.getGlNumber().isBlank()) {
                builder.glNumber(config.getGlNumber());
            }

            // Format posting narration using configured pattern
            String postingNarration = formatPostingNarration(config.getPostingNarrationPattern(), reconDate);
            builder.postingNarration(postingNarration);

            // Entry type comes directly from ReportLineConfig (unified table)
            ReportLineConfig.EntryType entryType = config.getEntryType();
            if (entryType != null) {
                builder.entryDirection(entryType.name());

                // Place amount in correct column based on entry_type and currency
                boolean isDebit = entryType == ReportLineConfig.EntryType.DEBIT;
                assignAmountToColumn(builder, amount, isDebit, config.getCurrencyCode());
            } else {
                // Default placement based on currency for TOTAL/SEPARATOR lines
                if (isLocalCurrency(config.getCurrencyCode())) {
                    builder.debitAmount(amount);
                } else {
                    builder.usdDebitAmount(amount);
                }
            }

            return builder.build();
        } catch (Exception e) {
            log.error("Error building report line for {}: {}", config.getLineCode(), e.getMessage());
            return null;
        }
    }

    /**
     * Calculate amount from configured SQL query directly in ReportLineConfig.
     */
    private BigDecimal calculateAmount(ReportLineConfig config) {
        // First try calculation formula
        if (config.getCalculationFormula() != null && !config.getCalculationFormula().isEmpty()) {
            return analyticsService.executeCalculation(config.getCalculationFormula());
        }

        // Get value from cache using line_code as key
        // DynamicAnalyticsService now executes SQL from ReportLineConfig.sqlQuery
        if (config.getSqlQuery() != null && !config.getSqlQuery().isBlank()) {
            return analyticsService.getValueByKey(config.getLineCode());
        }

        return BigDecimal.ZERO;
    }

    /**
     * Assign amount to the correct column based on entry type and currency.
     */
    private void assignAmountToColumn(ReportLine.ReportLineBuilder builder, BigDecimal amount,
            boolean isDebit, String currencyCode) {

        boolean isLocal = isLocalCurrency(currencyCode);

        if (isDebit) {
            if (isLocal) {
                builder.debitAmount(amount);
            } else {
                builder.usdDebitAmount(amount);
            }
        } else {
            if (isLocal) {
                builder.creditAmount(amount);
            } else {
                builder.usdCreditAmount(amount);
            }
        }
    }

    /**
     * Check if currency is a local currency (not USD).
     */
    private boolean isLocalCurrency(String currencyCode) {
        if (currencyCode == null) return true;
        return !"USD".equalsIgnoreCase(currencyCode);
    }

    /**
     * Format posting narration using the configured pattern.
     */
    private String formatPostingNarration(String pattern, String reconDate) {
        if (pattern == null || pattern.isEmpty()) {
            return "";
        }

        DateTimeFormatter inputFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        DateTimeFormatter outputFormatter = DateTimeFormatter.ofPattern("ddMMyy");
        DateTimeFormatter dayFormatter = DateTimeFormatter.ofPattern("dd");

        LocalDate date = LocalDate.parse(reconDate, inputFormatter);

        String formattedDate;
        if (date.getDayOfWeek() == DayOfWeek.MONDAY) {
            LocalDate saturday = date.minusDays(2);
            formattedDate = saturday.format(dayFormatter) + "-" + date.format(outputFormatter);
        } else {
            formattedDate = date.format(outputFormatter);
        }

        return pattern.replace("{DATE}", formattedDate)
                .replace("{RECON_DATE}", reconDate);
    }

    /**
     * Determine if a line should be included in the report.
     * Exclude lines with zero values unless they are separators or totals.
     */
    private boolean shouldIncludeLine(ReportLine line) {
        if (Boolean.TRUE.equals(line.getIsSeparator()) || Boolean.TRUE.equals(line.getIsTotal())) {
            return true;
        }

        BigDecimal total = BigDecimal.ZERO;
        if (line.getDebitAmount() != null) total = total.add(line.getDebitAmount().abs());
        if (line.getCreditAmount() != null) total = total.add(line.getCreditAmount().abs());
        if (line.getUsdDebitAmount() != null) total = total.add(line.getUsdDebitAmount().abs());
        if (line.getUsdCreditAmount() != null) total = total.add(line.getUsdCreditAmount().abs());

        return total.compareTo(new BigDecimal("0.01")) >= 0;
    }

    /**
     * Generate reports grouped by country.
     */
    public Map<String, List<ReportLine>> generateReportGroupedByCountry(String reconDate) {
        List<Country> countries = countryRepository.findByActiveTrueOrderByName();
        Map<String, List<ReportLine>> countryReports = new LinkedHashMap<>();

        // Execute all queries first
        analyticsService.executeAllQueries(reconDate);

        for (Country country : countries) {
            List<ReportLineConfig> lineConfigs = reportLineConfigRepository
                    .findByGroupNameAndActiveTrueOrderByDisplayOrder(country.getName());

            List<ReportLine> countryLines = lineConfigs.stream()
                    .map(config -> buildReportLine(config, reconDate))
                    .filter(line -> line != null && shouldIncludeLine(line))
                    .collect(Collectors.toList());

            if (!countryLines.isEmpty()) {
                countryReports.put(country.getName(), countryLines);
            }
        }

        return countryReports;
    }

    /**
     * Calculate totals for a list of report lines.
     */
    public ReportSummary calculateTotals(List<ReportLine> lines, String currencyCode) {
        BigDecimal totalDebits = BigDecimal.ZERO;
        BigDecimal totalCredits = BigDecimal.ZERO;

        for (ReportLine line : lines) {
            if (!Boolean.TRUE.equals(line.getIsTotal()) && !Boolean.TRUE.equals(line.getIsSeparator())) {
                if ("USD".equalsIgnoreCase(currencyCode)) {
                    if (line.getUsdDebitAmount() != null) {
                        totalDebits = totalDebits.add(line.getUsdDebitAmount());
                    }
                    if (line.getUsdCreditAmount() != null) {
                        totalCredits = totalCredits.add(line.getUsdCreditAmount());
                    }
                } else {
                    if (line.getDebitAmount() != null) {
                        totalDebits = totalDebits.add(line.getDebitAmount());
                    }
                    if (line.getCreditAmount() != null) {
                        totalCredits = totalCredits.add(line.getCreditAmount());
                    }
                }
            }
        }

        return ReportSummary.builder()
                .currencyCode(currencyCode)
                .totalDebits(totalDebits)
                .totalCredits(totalCredits)
                .variance(totalCredits.subtract(totalDebits))
                .build();
    }

    @lombok.Data
    @lombok.Builder
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class ReportSummary {
        private String currencyCode;
        private BigDecimal totalDebits;
        private BigDecimal totalCredits;
        private BigDecimal variance;
    }
}
