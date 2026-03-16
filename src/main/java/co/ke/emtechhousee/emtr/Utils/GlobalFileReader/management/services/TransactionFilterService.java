package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.TransactionFilter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Service for evaluating transaction filters in CALCULATED balance source.
 * Uses the same LINE_IDENTIFIER_TYPES architecture as Step 2 line filtering:
 *   type + applyTo + columnIndex for targeting, action for INCLUDE/EXCLUDE.
 * 
 * Filters operate on raw file lines (split by delimiter into columns), NOT on
 * TransactionRecord field names. This ensures a uniform selection model across
 * line filters, transaction filters, and any future filter types.
 */
@Slf4j
@Service
public class TransactionFilterService {

    /**
     * Filter transactions based on configured filters.
     * Uses raw file lines for column-based filtering, and returns filtered TransactionRecords.
     * 
     * @param transactions List of transaction records (for return)
     * @param rawLines     Raw file lines corresponding to transactions (for column access)
     * @param delimiter    Column delimiter
     * @param filters      List of transaction filters
     * @param filterLogic  "AND" or "OR"
     * @return List of filtered TransactionRecords
     */
    public List<TransactionRecord> filterTransactions(
            List<TransactionRecord> transactions,
            List<String> rawLines,
            String delimiter,
            List<TransactionFilter> filters,
            String filterLogic) {

        // Filter out disabled filters and sort by priority
        List<TransactionFilter> activeFilters = filters.stream()
                .filter(f -> f.getEnabled() != null && f.getEnabled())
                .sorted(Comparator.comparing(TransactionFilter::getPriority))
                .collect(Collectors.toList());

        if (activeFilters.isEmpty()) {
            log.debug("No active filters, returning all transactions");
            return transactions;
        }

        // Precompile delimiter pattern for splitting
        String delimiterPattern = Pattern.quote(delimiter != null ? delimiter : ",");

        List<TransactionRecord> filteredResults = new ArrayList<>();
        int totalTransactions = transactions.size();

        for (int i = 0; i < totalTransactions; i++) {
            TransactionRecord transaction = transactions.get(i);

            // Prefer the rawLine stored directly on the TransactionRecord (always aligned),
            // fall back to the rawLines list by index (may be misaligned if line filters removed rows).
            String rawLine = null;
            String[] columns = null;
            if (transaction.getRawLine() != null && !transaction.getRawLine().isEmpty()) {
                rawLine = transaction.getRawLine();
                columns = rawLine.split(delimiterPattern, -1);
            } else if (rawLines != null && i < rawLines.size()) {
                rawLine = rawLines.get(i);
                columns = rawLine.split(delimiterPattern, -1);
            }

            // Evaluate all filters for this transaction/line
            List<Boolean> filterResults = new ArrayList<>();

            for (TransactionFilter filterConfig : activeFilters) {
                boolean matchResult = evaluateSingleFilter(columns, rawLine, filterConfig);
                filterResults.add(matchResult);
            }

            // Combine results using filter logic
            boolean includeTransaction;
            if ("AND".equalsIgnoreCase(filterLogic)) {
                includeTransaction = filterResults.stream().allMatch(result -> result);
            } else { // OR
                includeTransaction = filterResults.stream().anyMatch(result -> result);
            }

            if (includeTransaction) {
                filteredResults.add(transaction);
            }
        }

        log.info("Filtered {} transactions out of {} total (logic: {})",
                filteredResults.size(), totalTransactions, filterLogic);

        return filteredResults;
    }

    /**
     * Evaluate a single filter against a transaction line.
     * Uses the Line Filter architecture:
     *   type: Filter type (contains, equals, starts_with, ends_with, matches, is_empty, length_*)
     *   applyTo: "entire_line" or "column"
     *   columnIndex: Zero-based column index (when applyTo = "column")
     *   action: "INCLUDE" or "EXCLUDE"
     * 
     * @param columns     Parsed column values (split by delimiter)
     * @param rawLine     Full raw line string
     * @param filterConfig TransactionFilter configuration
     * @return True if transaction should be included after evaluating this filter
     */
    private boolean evaluateSingleFilter(String[] columns, String rawLine, TransactionFilter filterConfig) {
        String type = filterConfig.getType();
        String filterValue = filterConfig.getValue();
        String applyTo = filterConfig.getApplyTo();
        Integer columnIndex = filterConfig.getColumnIndex();
        Boolean caseSensitive = filterConfig.getCaseSensitive() != null ? filterConfig.getCaseSensitive() : false;
        Boolean negate = filterConfig.getNegate() != null ? filterConfig.getNegate() : false;
        String action = filterConfig.getAction() != null ? filterConfig.getAction() : "INCLUDE";

        // Determine the target value to test
        String targetValue;
        if ("column".equalsIgnoreCase(applyTo)) {
            if (columns == null || columnIndex == null || columnIndex < 0 || columnIndex >= columns.length) {
                // Column doesn't exist — filter cannot match
                targetValue = "";
            } else {
                targetValue = columns[columnIndex];
            }
        } else {
            // entire_line: use the full raw line
            targetValue = rawLine != null ? rawLine : (columns != null ? String.join(",", columns) : "");
        }

        if (targetValue == null) {
            targetValue = "";
        }

        // Apply case sensitivity for non-length, non-regex filters
        String compareValue = targetValue;
        String compareFilterValue = filterValue;
        if (!caseSensitive && !isLengthFilter(type) && !"matches".equalsIgnoreCase(type)) {
            compareValue = targetValue.toLowerCase();
            if (compareFilterValue != null) {
                compareFilterValue = compareFilterValue.toLowerCase();
            }
        }

        // Evaluate based on type (matches LINE_IDENTIFIER_TYPES)
        boolean matchResult = evaluateFilterType(compareValue, targetValue, type, compareFilterValue, filterConfig);

        // Apply negation
        if (negate) {
            matchResult = !matchResult;
        }

        // Apply action: INCLUDE means keep if matches, EXCLUDE means remove if matches
        if ("EXCLUDE".equalsIgnoreCase(action)) {
            return !matchResult; // If it matches exclusion criteria, DON'T include
        }
        return matchResult; // INCLUDE: keep if matches
    }

    /**
     * Check if filter type is a length comparison.
     */
    private boolean isLengthFilter(String type) {
        return "length_greater".equalsIgnoreCase(type) ||
                "length_less".equalsIgnoreCase(type) ||
                "length_equals".equalsIgnoreCase(type);
    }

    /**
     * Evaluate filter by type using LINE_IDENTIFIER_TYPES values.
     * 
     * Supported types:
     *   starts_with, ends_with, contains, equals,
     *   matches (regex), is_empty,
     *   length_greater, length_less, length_equals
     */
    private boolean evaluateFilterType(
            String caseAdjustedValue,
            String originalValue,
            String type,
            String caseAdjustedFilter,
            TransactionFilter filterConfig) {

        try {
            if (type == null) {
                log.error("Filter type is null");
                return false;
            }

            switch (type.toLowerCase()) {
                case "starts_with":
                    return caseAdjustedValue.startsWith(caseAdjustedFilter);

                case "ends_with":
                    return caseAdjustedValue.endsWith(caseAdjustedFilter);

                case "contains":
                    return caseAdjustedValue.contains(caseAdjustedFilter);

                case "equals":
                    return caseAdjustedValue.equals(caseAdjustedFilter);

                case "matches": {
                    // Regex matching — the pattern is in filterConfig.getValue()
                    String pattern = filterConfig.getValue();
                    if (pattern == null || pattern.isEmpty()) {
                        log.error("Regex pattern required for 'matches' filter type");
                        return false;
                    }
                    int flags = 0;
                    String regexFlags = filterConfig.getRegexFlags();
                    if (regexFlags != null) {
                        if (regexFlags.contains("i")) flags |= Pattern.CASE_INSENSITIVE;
                        if (regexFlags.contains("m")) flags |= Pattern.MULTILINE;
                        if (regexFlags.contains("s")) flags |= Pattern.DOTALL;
                    }
                    Pattern compiledPattern = Pattern.compile(pattern, flags);
                    Matcher matcher = compiledPattern.matcher(originalValue);
                    if (!matcher.find()) return false;

                    // If capture group specified, check it exists
                    Integer captureGroup = filterConfig.getCaptureGroup();
                    if (captureGroup != null && captureGroup > 0) {
                        try {
                            return matcher.group(captureGroup) != null;
                        } catch (IndexOutOfBoundsException e) {
                            return false;
                        }
                    }
                    return true;
                }

                case "is_empty":
                    return originalValue.trim().isEmpty();

                case "length_greater":
                    try {
                        return originalValue.length() > Integer.parseInt(caseAdjustedFilter);
                    } catch (NumberFormatException e) {
                        return false;
                    }

                case "length_less":
                    try {
                        return originalValue.length() < Integer.parseInt(caseAdjustedFilter);
                    } catch (NumberFormatException e) {
                        return false;
                    }

                case "length_equals":
                    try {
                        return originalValue.length() == Integer.parseInt(caseAdjustedFilter);
                    } catch (NumberFormatException e) {
                        return false;
                    }

                default:
                    log.error("Unknown filter type: {}", type);
                    return false;
            }
        } catch (Exception e) {
            log.error("Error evaluating filter type {}: {}", type, e.getMessage());
            return false;
        }
    }
}
