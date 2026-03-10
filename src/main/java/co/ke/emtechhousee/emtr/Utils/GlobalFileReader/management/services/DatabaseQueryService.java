package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Service for executing database queries with dynamic parameter resolution.
 * Handles parameterized SQL queries for DATABASE_QUERY balance source.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DatabaseQueryService {

    private final NamedParameterJdbcTemplate namedParameterJdbcTemplate;

    /**
     * Execute SQL query and return balance value.
     * 
     * @param query SQL query with named parameters
     * @param rawParameters Parameter expressions to resolve
     * @param transaction First transaction record for column mapping context (can be null)
     * @return Balance value from query result
     */
    public BigDecimal executeBalanceQuery(String query, Map<String, String> rawParameters, co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord transaction) {
        try {
            // Build column mappings from transaction
            Map<String, Object> columnMappings = new HashMap<>();
            if (transaction != null) {
                columnMappings.put("CUSTOMER_ACCOUNT", transaction.getCustomerAccount());
                columnMappings.put("TRAN_ID", transaction.getTranId());
                columnMappings.put("TRAN_DATE", transaction.getTranDate());
                columnMappings.put("VALUE_DATE", transaction.getValueDate());
                columnMappings.put("TRAN_STATUS", transaction.getTranStatus());
                columnMappings.put("BRANCH", transaction.getBranch());
                columnMappings.put("ACCOUNT_CURRENCY", transaction.getAccountCurrency());
                columnMappings.put("TRAN_AMOUNT", transaction.getTranAmount());
                columnMappings.put("TRAN_REMARKS", transaction.getTranRemarks());
                columnMappings.put("SOL_ID", transaction.getSolId());
            }
            ProcessingContext context = new ProcessingContext(columnMappings, LocalDate.now());

            // Resolve dynamic parameters
            MapSqlParameterSource parameters = new MapSqlParameterSource();
            if (rawParameters != null) {
                for (Map.Entry<String, String> entry : rawParameters.entrySet()) {
                    Object resolvedValue = resolveParameterValue(entry.getValue(), context);
                    parameters.addValue(entry.getKey(), resolvedValue);
                    log.debug("Resolved parameter {}: {} -> {}", entry.getKey(), entry.getValue(), resolvedValue);
                }
            }

            // Execute query with 30 second timeout
            List<Map<String, Object>> results = namedParameterJdbcTemplate.queryForList(query, parameters);

            if (results == null || results.isEmpty()) {
                log.warn("Query returned no results: {}", query);
                return null;
            }

            if (results.size() > 1) {
                log.warn("Query returned {} rows, using first result", results.size());
            }

            // Extract balance value from first row, first column
            Map<String, Object> firstRow = results.get(0);
            Object balanceValue = firstRow.values().iterator().next();

            if (balanceValue == null) {
                log.warn("Query returned NULL value");
                return null;
            }

            // Convert to BigDecimal
            if (balanceValue instanceof BigDecimal) {
                return (BigDecimal) balanceValue;
            } else if (balanceValue instanceof Number) {
                return BigDecimal.valueOf(((Number) balanceValue).doubleValue());
            } else {
                return new BigDecimal(balanceValue.toString());
            }

        } catch (Exception e) {
            log.error("Error executing balance query: {}", e.getMessage(), e);
            throw new FileReaderException("Database query execution failed: " + e.getMessage());
        }
    }

    /**
     * Resolve dynamic parameter value.
     * 
     * Supported expressions:
     * - ${columnMapping.COLUMN_NAME} - Value from current row
     * - ${currentDate} - Current processing date
     * - ${currentDate - N} - Date N days ago
     * - ${currentDate + N} - Date N days ahead
     * - Static values - Used as-is
     * 
     * @param paramExpression Parameter value expression
     * @param context Processing context
     * @return Resolved parameter value
     */
    private Object resolveParameterValue(String paramExpression, ProcessingContext context) {
        if (paramExpression == null) {
            return null;
        }

        // Column mapping reference: ${columnMapping.COLUMN_NAME}
        if (paramExpression.startsWith("${columnMapping.")) {
            String columnName = paramExpression.substring(17, paramExpression.length() - 1);
            Object value = context.getColumnValue(columnName);
            log.debug("Resolved column mapping {}: {}", columnName, value);
            return value;
        }

        // Current date: ${currentDate}
        if (paramExpression.equals("${currentDate}")) {
            LocalDate processingDate = context.getProcessingDate();
            log.debug("Resolved current date: {}", processingDate);
            return processingDate;
        }

        // Date arithmetic: ${currentDate - 1} or ${currentDate + 5}
        if (paramExpression.startsWith("${currentDate")) {
            Pattern pattern = Pattern.compile("\\$\\{currentDate\\s*([+-])\\s*(\\d+)\\}");
            Matcher matcher = pattern.matcher(paramExpression);
            if (matcher.matches()) {
                String operator = matcher.group(1);
                int days = Integer.parseInt(matcher.group(2));

                LocalDate processingDate = context.getProcessingDate();
                LocalDate result;
                if ("+".equals(operator)) {
                    result = processingDate.plusDays(days);
                } else {
                    result = processingDate.minusDays(days);
                }
                log.debug("Resolved date arithmetic {}: {}", paramExpression, result);
                return result;
            }
        }

        // Static value - return as-is
        log.debug("Using static parameter value: {}", paramExpression);
        return paramExpression;
    }

    /**
     * Processing context for parameter resolution.
     * Contains file data, column mappings, and processing metadata.
     */
    public static class ProcessingContext {
        private final Map<String, Object> columnMappings;
        private final LocalDate processingDate;

        public ProcessingContext(Map<String, Object> columnMappings, LocalDate processingDate) {
            this.columnMappings = columnMappings;
            this.processingDate = processingDate;
        }

        public Object getColumnValue(String columnName) {
            return columnMappings.get(columnName);
        }

        public LocalDate getProcessingDate() {
            return processingDate;
        }
    }
}
