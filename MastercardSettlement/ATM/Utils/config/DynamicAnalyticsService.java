package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;
import javax.persistence.Query;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dynamic Analytics Service - Uses UNIFIED ReportLineConfig table.
 * No separate mc_query_config table - SQL is embedded in mc_report_line_config.
 */
@Service
@Slf4j
public class DynamicAnalyticsService {

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    private ReportLineConfigRepository reportLineConfigRepository;

    @Autowired
    private CalculationConfigRepository calculationConfigRepository;

    @Autowired
    private CountryRepository countryRepository;

    private final Map<String, BigDecimal> resultCache = new ConcurrentHashMap<>();
    private String currentReconDate;

    /**
     * Execute all configured queries from ReportLineConfig and cache the results.
     * @param reconDate The reconciliation date
     * @return Map of line codes to their results
     */
    public Map<String, BigDecimal> executeAllQueries(String reconDate) {
        resultCache.clear();
        this.currentReconDate = reconDate;

        // Get all active report lines that have SQL queries
        List<ReportLineConfig> reportLines = reportLineConfigRepository.findByShowInReportTrueAndActiveTrueOrderByDisplayOrder();

        for (ReportLineConfig lineConfig : reportLines) {
            // Get effective SQL (prefers queryTemplate.generatedSql, falls back to sqlQuery)
            String effectiveSql = lineConfig.getEffectiveSqlQuery();
            if (effectiveSql != null && !effectiveSql.isBlank()) {
                try {
                    BigDecimal result = executeQueryWithSql(effectiveSql, reconDate, lineConfig);
                    resultCache.put(lineConfig.getLineCode(), result);
                    log.debug("Executed query for {}: {}", lineConfig.getLineCode(), result);
                } catch (Exception e) {
                    log.error("Error executing query for {}: {}", lineConfig.getLineCode(), e.getMessage());
                    resultCache.put(lineConfig.getLineCode(), BigDecimal.ZERO);
                }
            }
        }

        return new HashMap<>(resultCache);
    }

    /**
     * Execute a single query from ReportLineConfig.
     */
    public BigDecimal executeQuery(ReportLineConfig lineConfig, String reconDate) {
        String effectiveSql = lineConfig.getEffectiveSqlQuery();
        return executeQueryWithSql(effectiveSql, reconDate, lineConfig);
    }

    /**
     * Execute a query with provided SQL string.
     */
    public BigDecimal executeQueryWithSql(String sqlTemplate, String reconDate, ReportLineConfig lineConfig) {
        if (sqlTemplate == null || sqlTemplate.isBlank()) {
            return BigDecimal.ZERO;
        }

        String sql = sqlTemplate
                .replace(":recon_date", "'" + reconDate + "'")
                .replace("${recon_date}", "'" + reconDate + "'");

        try {
            Query query = entityManager.createNativeQuery(sql);
            Object result = query.getSingleResult();

            BigDecimal value = convertToBigDecimal(result);

            if (lineConfig != null && Boolean.TRUE.equals(lineConfig.getAbsoluteValue())) {
                value = value.abs();
            }

            return value;
        } catch (Exception e) {
            log.error("Query execution error for {}: {}",
                lineConfig != null ? lineConfig.getLineCode() : "unknown", e.getMessage());
            return BigDecimal.ZERO;
        }
    }

    /**
     * Execute an arbitrary SQL string (used for local amount SQL configured per line).
     */
    public BigDecimal executeSqlString(String sqlTemplate, String reconDate) {
        if (sqlTemplate == null || sqlTemplate.isBlank()) return BigDecimal.ZERO;
        String sql = sqlTemplate.replace(":recon_date", "'" + reconDate + "'")
                .replace("${recon_date}", "'" + reconDate + "'");
        try {
            Query query = entityManager.createNativeQuery(sql);
            Object result = query.getSingleResult();
            return convertToBigDecimal(result);
        } catch (Exception e) {
            log.error("Error executing local sql: {}", e.getMessage());
            return BigDecimal.ZERO;
        }
    }

    /**
     * Get a query result by line code - uses cache if available.
     */
    public BigDecimal getValueByKey(String lineCode) {
        if (resultCache.containsKey(lineCode)) {
            return resultCache.get(lineCode);
        }

        if (currentReconDate == null) {
            log.warn("No recon date set. Call executeAllQueries first or provide a date.");
            return BigDecimal.ZERO;
        }

        return reportLineConfigRepository.findByLineCode(lineCode)
                .map(config -> {
                    BigDecimal result = executeQuery(config, currentReconDate);
                    resultCache.put(lineCode, result);
                    return result;
                })
                .orElse(BigDecimal.ZERO);
    }

    /**
     * Get a query result by line code with a specific date.
     */
    public BigDecimal getValueByKey(String lineCode, String reconDate) {
        return reportLineConfigRepository.findByLineCode(lineCode)
                .map(config -> executeQuery(config, reconDate))
                .orElse(BigDecimal.ZERO);
    }

    /**
     * Execute a configured calculation.
     */
    public BigDecimal executeCalculation(String calculationKey) {
        return calculationConfigRepository.findByCalculationKey(calculationKey)
                .map(this::evaluateFormula)
                .orElse(BigDecimal.ZERO);
    }

    /**
     * Execute a configured calculation with a specific date.
     */
    public BigDecimal executeCalculation(String calculationKey, String reconDate) {
        if (!reconDate.equals(currentReconDate)) {
            executeAllQueries(reconDate);
        }
        return executeCalculation(calculationKey);
    }

    /**
     * Evaluate a calculation formula using cached query results.
     */
    public BigDecimal evaluateFormula(CalculationConfig config) {
        String formula = config.getFormula();
        String[] queryKeys = config.getQueryKeys() != null ?
                config.getQueryKeys().split(",") : new String[0];

        Map<String, BigDecimal> values = new HashMap<>();
        for (String key : queryKeys) {
            String trimmedKey = key.trim();
            values.put(trimmedKey, getValueByKey(trimmedKey));
        }

        BigDecimal result = evaluateExpression(formula, values);

        if (Boolean.TRUE.equals(config.getAbsoluteValue())) {
            result = result.abs();
        }

        if (Boolean.TRUE.equals(config.getConditionalSign()) && config.getConditionalSignField() != null) {
            BigDecimal signField = values.getOrDefault(config.getConditionalSignField(), BigDecimal.ZERO);
            if (signField.compareTo(BigDecimal.ZERO) < 0) {
                result = result.negate();
            }
        }

        return result;
    }

    /**
     * Evaluate a mathematical expression with variable substitution.
     */
    private BigDecimal evaluateExpression(String formula, Map<String, BigDecimal> values) {
        String expression = formula;

        for (Map.Entry<String, BigDecimal> entry : values.entrySet()) {
            expression = expression.replace("${" + entry.getKey() + "}", entry.getValue().toString());
        }

        try {
            return evaluateMathExpression(expression);
        } catch (Exception e) {
            log.error("Error evaluating expression: {}", expression, e);
            return BigDecimal.ZERO;
        }
    }

    /**
     * Evaluate a mathematical expression string.
     */
    private BigDecimal evaluateMathExpression(String expression) {
        expression = expression.replaceAll("\\s+", "");

        // Handle parentheses recursively
        Pattern pattern = Pattern.compile("\\(([^()]+)\\)");
        Matcher matcher = pattern.matcher(expression);
        while (matcher.find()) {
            String inner = matcher.group(1);
            BigDecimal innerResult = evaluateSimpleExpression(inner);
            expression = expression.replace("(" + inner + ")", innerResult.toString());
            matcher = pattern.matcher(expression);
        }

        return evaluateSimpleExpression(expression);
    }

    /**
     * Evaluate a simple expression without parentheses.
     */
    private BigDecimal evaluateSimpleExpression(String expression) {
        List<BigDecimal> numbers = new ArrayList<>();
        List<Character> operators = new ArrayList<>();

        StringBuilder currentNumber = new StringBuilder();
        for (int i = 0; i < expression.length(); i++) {
            char c = expression.charAt(i);
            if (c == '+' || c == '-' || c == '*' || c == '/') {
                if (currentNumber.length() > 0 || (c == '-' && numbers.isEmpty())) {
                    if (c == '-' && (currentNumber.length() == 0 ||
                        (i > 0 && "+-*/".indexOf(expression.charAt(i-1)) >= 0))) {
                        currentNumber.append(c);
                        continue;
                    }
                    if (currentNumber.length() > 0) {
                        numbers.add(new BigDecimal(currentNumber.toString()));
                        currentNumber = new StringBuilder();
                    }
                    operators.add(c);
                }
            } else {
                currentNumber.append(c);
            }
        }
        if (currentNumber.length() > 0) {
            numbers.add(new BigDecimal(currentNumber.toString()));
        }

        // Handle multiplication and division first
        for (int i = 0; i < operators.size(); i++) {
            if (operators.get(i) == '*' || operators.get(i) == '/') {
                BigDecimal left = numbers.get(i);
                BigDecimal right = numbers.get(i + 1);
                BigDecimal result = operators.get(i) == '*' ?
                        left.multiply(right) :
                        left.divide(right, 10, RoundingMode.HALF_UP);
                numbers.set(i, result);
                numbers.remove(i + 1);
                operators.remove(i);
                i--;
            }
        }

        // Handle addition and subtraction
        BigDecimal result = numbers.isEmpty() ? BigDecimal.ZERO : numbers.get(0);
        for (int i = 0; i < operators.size(); i++) {
            if (operators.get(i) == '+') {
                result = result.add(numbers.get(i + 1));
            } else if (operators.get(i) == '-') {
                result = result.subtract(numbers.get(i + 1));
            }
        }

        return result;
    }

    /**
     * Convert various types to BigDecimal.
     */
    private BigDecimal convertToBigDecimal(Object value) {
        if (value == null) return BigDecimal.ZERO;
        if (value instanceof BigDecimal) return (BigDecimal) value;
        if (value instanceof Double) return BigDecimal.valueOf((Double) value);
        if (value instanceof Long) return BigDecimal.valueOf((Long) value);
        if (value instanceof Integer) return BigDecimal.valueOf((Integer) value);
        if (value instanceof String) {
            try {
                String strValue = ((String) value).replace(",", "");
                return new BigDecimal(strValue);
            } catch (NumberFormatException e) {
                return BigDecimal.ZERO;
            }
        }
        return BigDecimal.ZERO;
    }

    /**
     * Get all transactions for a specific country based on configured report lines.
     */
    public Map<String, TransactionResult> getTransactionsByCountry(String countryCode, String reconDate) {
        if (!reconDate.equals(currentReconDate)) {
            executeAllQueries(reconDate);
        }

        Map<String, TransactionResult> results = new HashMap<>();

        List<ReportLineConfig> reportLines = reportLineConfigRepository.findByShowInReportTrueAndActiveTrueOrderByDisplayOrder();
        for (ReportLineConfig lineConfig : reportLines) {
            if (lineConfig.getLineCode().toUpperCase().startsWith(countryCode.toUpperCase())) {
                BigDecimal amount = resultCache.getOrDefault(lineConfig.getLineCode(), BigDecimal.ZERO);
                results.put(lineConfig.getLineCode(), TransactionResult.builder()
                        .queryKey(lineConfig.getLineCode())
                        .countryCode(countryCode)
                        .amount(amount)
                        .build());
            }
        }

        return results;
    }

    /**
     * Clear the result cache.
     */
    public void clearCache() {
        resultCache.clear();
        currentReconDate = null;
    }

    /**
     * Get all cached results.
     */
    public Map<String, BigDecimal> getCachedResults() {
        return new HashMap<>(resultCache);
    }

    /**
     * Check if cache is populated for a date.
     */
    public boolean isCacheValid(String reconDate) {
        return reconDate.equals(currentReconDate) && !resultCache.isEmpty();
    }

    /**
     * Get local amount for a configured ReportLineConfig (localAmountSql or localQueryTemplate).
     * Returns zero if not configured.
     */
    public BigDecimal getLocalAmountForLine(String lineCode) {
        if (currentReconDate == null) {
            log.warn("No recon date set. Call executeAllQueries first or provide a date.");
            return BigDecimal.ZERO;
        }
        return reportLineConfigRepository.findByLineCode(lineCode)
                .map(cfg -> executeSqlString(cfg.getEffectiveLocalAmountSql(), currentReconDate))
                .orElse(BigDecimal.ZERO);
    }
}
