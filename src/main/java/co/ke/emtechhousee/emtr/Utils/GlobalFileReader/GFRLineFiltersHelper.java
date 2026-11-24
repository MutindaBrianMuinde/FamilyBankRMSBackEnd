package co.ke.emtechhousee.emtr.Utils.GlobalFileReader;


import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.LineFilterRuleInfo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class GFRLineFiltersHelper {

    /**
     * Apply multiple line filters with advanced logic
     * Phase 1: Pre-processing (skip_header/skip_footer)
     * Phase 2: Line-by-line filtering with column support
     */
    public List<String> applyMultipleFilters(List<String> lines, List<LineFilterRuleInfo> filterRules) {
        return applyMultipleFilters(lines, filterRules, ","); // Default delimiter
    }

    /**
     * Apply only preprocessing filters (skip_header/skip_footer) for balance extraction.
     * This ensures balance extraction is not affected by column-based data filters.
     */
    public List<String> applyPreProcessingFiltersOnly(List<String> lines, List<LineFilterRuleInfo> filterRules) {
        if (lines == null || lines.isEmpty()) {
            return new ArrayList<>();
        }
        return applyPreProcessingFilters(lines, filterRules);
    }

    /**
     * Apply multiple line filters with custom delimiter for column-based filtering
     */
    public List<String> applyMultipleFilters(List<String> lines, List<LineFilterRuleInfo> filterRules, String delimiter) {
        return applyMultipleFilters(lines, filterRules, delimiter, false);
    }

    /**
     * Apply multiple line filters with custom delimiter for column-based filtering.
     *
     * @param regexDelimiter when true, {@code delimiter} is a regex pattern used as-is to split
     *                       lines into columns; when false it is a literal separator
     */
    public List<String> applyMultipleFilters(List<String> lines, List<LineFilterRuleInfo> filterRules,
                                             String delimiter, boolean regexDelimiter) {
        if (lines == null || lines.isEmpty()) {
            return new ArrayList<>();
        }

        // Check if any filter uses advanced features (including grouped filters)
        boolean usesAdvancedFeatures = filterRules.stream()
                .anyMatch(rule ->
                    "column".equals(rule.getApplyTo()) ||
                    (rule.getNegate() != null && rule.getNegate()) ||
                    (rule.getAction() != null && !"INCLUDE".equals(rule.getAction())) ||
                    (rule.getLogicOperator() != null && "OR".equals(rule.getLogicOperator())) ||
                    (rule.getGroupId() != null && !rule.getGroupId().isEmpty())
                );

        if (usesAdvancedFeatures) {
            // Use new advanced filtering logic
            log.debug("Using advanced line filtering with column support");
            return applyAdvancedFilters(lines, filterRules, delimiter, regexDelimiter);
        } else {
            // Use legacy sequential filtering for backward compatibility
            log.debug("Using legacy line filtering (backward compatible mode)");
            return applyLegacyFilters(lines, filterRules);
        }
    }

    /**
     * Legacy sequential filtering - backward compatible with old configs
     */
    private List<String> applyLegacyFilters(List<String> lines, List<LineFilterRuleInfo> filterRules) {
        // Sort filters by priority
        List<LineFilterRuleInfo> sortedRules = filterRules.stream()
                .filter(rule -> rule.getEnabled() != null && rule.getEnabled())
                .sorted(Comparator.comparingInt(rule -> rule.getPriority() != null ? rule.getPriority() : 0))
                .collect(Collectors.toList());

        List<String> result = new ArrayList<>(lines);

        for (LineFilterRuleInfo rule : sortedRules) {
            result = applySingleFilterRule(result, rule);
            if (result.isEmpty()) {
                log.warn("All lines filtered out after applying rule: {} with priority {}", rule.getType(), rule.getPriority());
                break;
            }
        }

        return result;
    }

    /**
     * Apply a single filter rule based on type (legacy mode)
     */
    private List<String> applySingleFilterRule(List<String> lines, LineFilterRuleInfo rule) {
        if (lines == null || lines.isEmpty()) {
            return new ArrayList<>();
        }

        String type = rule.getType();
        String value = rule.getValue();

        switch (type.toLowerCase()) {
            case "skip_header":
                return skipHeader(lines, value);

            case "skip_footer":
                return skipFooter(lines, value);

            case "starts_with":
                return lines.stream()
                        .filter(line -> line.startsWith(value))
                        .collect(Collectors.toList());

            case "ends_with":
                return lines.stream()
                        .filter(line -> line.endsWith(value))
                        .collect(Collectors.toList());

            case "contains":
                return lines.stream()
                        .filter(line -> line.contains(value))
                        .collect(Collectors.toList());

            case "not_contains":
                return lines.stream()
                        .filter(line -> !line.contains(value))
                        .collect(Collectors.toList());

            case "equals":
                return lines.stream()
                        .filter(line -> line.equals(value))
                        .collect(Collectors.toList());

            case "not_equals":
                return lines.stream()
                        .filter(line -> !line.equals(value))
                        .collect(Collectors.toList());

            case "matches":
                return applyRegexFilterLegacy(lines, value, rule.getRegexFlags(), true);

            case "not_matches":
                return applyRegexFilterLegacy(lines, value, rule.getRegexFlags(), false);

            case "is_empty":
                return lines.stream()
                        .filter(line -> line == null || line.trim().isEmpty())
                        .collect(Collectors.toList());

            case "not_empty":
                return lines.stream()
                        .filter(line -> line != null && !line.trim().isEmpty())
                        .collect(Collectors.toList());

            case "length_greater":
                int minLength = parseIntValue(value, 0);
                return lines.stream()
                        .filter(line -> line.length() > minLength)
                        .collect(Collectors.toList());

            case "length_less":
                int maxLength = parseIntValue(value, Integer.MAX_VALUE);
                return lines.stream()
                        .filter(line -> line.length() < maxLength)
                        .collect(Collectors.toList());

            default:
                log.warn("Unknown line filter type: {}. Returning all lines.", type);
                return lines;
        }
    }

    /**
     * Apply regex filter with optional flags (legacy mode)
     */
    private List<String> applyRegexFilterLegacy(List<String> lines, String pattern, String flags, boolean shouldMatch) {
        if (pattern == null || pattern.isEmpty()) {
            throw new IllegalArgumentException("Regex pattern is required for 'matches' filter");
        }

        int regexFlags = parseRegexFlags(flags);
        Pattern compiledPattern = Pattern.compile(pattern, regexFlags);

        return lines.stream()
                .filter(line -> {
                    Matcher matcher = compiledPattern.matcher(line);
                    return shouldMatch ? matcher.find() : !matcher.find();
                })
                .collect(Collectors.toList());
    }

    /**
     * Advanced filtering with column support, negation, actions, and logic operators
     */
    private List<String> applyAdvancedFilters(List<String> lines, List<LineFilterRuleInfo> filterRules,
                                              String delimiter, boolean regexDelimiter) {
        // Phase 1: Pre-processing - handle skip_header and skip_footer
        List<String> result = applyPreProcessingFilters(lines, filterRules);

        // Phase 2: Line-by-line filtering
        result = applyLineByLineFilters(result, filterRules, delimiter, regexDelimiter);

        return result;
    }

    /**
     * Phase 1: Apply skip_header and skip_footer filters
     */
    private List<String> applyPreProcessingFilters(List<String> lines, List<LineFilterRuleInfo> filterRules) {
        List<String> result = new ArrayList<>(lines);

        // Sort by priority
        List<LineFilterRuleInfo> preProcessFilters = filterRules.stream()
                .filter(rule -> rule.getEnabled() != null && rule.getEnabled())
                .filter(rule -> "skip_header".equals(rule.getType()) || "skip_footer".equals(rule.getType()))
                .sorted(Comparator.comparingInt(rule -> rule.getPriority() != null ? rule.getPriority() : 0))
                .collect(Collectors.toList());

        for (LineFilterRuleInfo rule : preProcessFilters) {
            if ("skip_header".equals(rule.getType())) {
                result = skipHeader(result, rule.getValue());
            } else if ("skip_footer".equals(rule.getType())) {
                result = skipFooter(result, rule.getValue());
            }
        }

        return result;
    }

    /**
     * Phase 2: Apply line-by-line filters with advanced logic including grouped filters.
     *
     * Grouped filters (those sharing the same groupId) are evaluated as a single unit:
     * all conditions within the group must be satisfied (AND) or any one (OR) before
     * the group's action (INCLUDE/EXCLUDE) is applied. This enables compound conditions
     * like "exclude only when BOTH debit AND credit columns are zero".
     */
    private List<String> applyLineByLineFilters(List<String> lines, List<LineFilterRuleInfo> filterRules,
                                                String delimiter, boolean regexDelimiter) {
        // Get filters excluding skip_header/skip_footer, sorted by priority
        List<LineFilterRuleInfo> sortedRules = filterRules.stream()
                .filter(rule -> rule.getEnabled() != null && rule.getEnabled())
                .filter(rule -> !"skip_header".equals(rule.getType()) && !"skip_footer".equals(rule.getType()))
                .sorted(Comparator.comparingInt(rule -> rule.getPriority() != null ? rule.getPriority() : 0))
                .collect(Collectors.toList());

        if (sortedRules.isEmpty()) {
            return lines;
        }

        // Separate grouped filters from ungrouped filters
        // Use LinkedHashMap to preserve insertion order (priority-based)
        Map<String, List<LineFilterRuleInfo>> groupedFilters = new LinkedHashMap<>();
        List<LineFilterRuleInfo> ungroupedFilters = new ArrayList<>();

        for (LineFilterRuleInfo rule : sortedRules) {
            if (rule.getGroupId() != null && !rule.getGroupId().isEmpty()) {
                groupedFilters.computeIfAbsent(rule.getGroupId(), k -> new ArrayList<>()).add(rule);
            } else {
                ungroupedFilters.add(rule);
            }
        }

        // If there are no grouped filters, use the original sequential logic (zero regression)
        if (groupedFilters.isEmpty()) {
            List<String> result = new ArrayList<>();
            for (String line : lines) {
                if (shouldIncludeLine(line, sortedRules, delimiter, regexDelimiter)) {
                    result.add(line);
                }
            }
            return result;
        }

        // Process with group-aware logic
        log.debug("Processing {} grouped filter group(s) and {} ungrouped filter(s)",
                groupedFilters.size(), ungroupedFilters.size());

        List<String> result = new ArrayList<>();
        for (String line : lines) {
            if (shouldIncludeLineWithGroups(line, ungroupedFilters, groupedFilters, delimiter, regexDelimiter)) {
                result.add(line);
            }
        }

        return result;
    }

    /**
     * Determine if a line should be included based on all filters (original logic).
     * Used when NO grouped filters are present — preserves backward compatibility exactly.
     */
    private boolean shouldIncludeLine(String line, List<LineFilterRuleInfo> rules, String delimiter, boolean regexDelimiter) {
        boolean lineIncluded = true;

        for (int i = 0; i < rules.size(); i++) {
            LineFilterRuleInfo rule = rules.get(i);

            // Get text to match (entire line or specific column)
            String textToMatch = getTextToMatch(line, rule, delimiter, regexDelimiter);

            // Evaluate filter
            boolean matchResult = evaluateFilter(textToMatch, rule);

            // Apply negation
            if (rule.getNegate() != null && rule.getNegate()) {
                matchResult = !matchResult;
            }

            // Apply action
            String action = rule.getAction() != null ? rule.getAction() : "INCLUDE";

            if ("EXCLUDE".equals(action)) {
                if (matchResult) {
                    // Filter matched and action is EXCLUDE - remove line immediately
                    return false;
                }
            } else if ("INCLUDE".equals(action)) {
                if (!matchResult) {
                    // Filter didn't match and action is INCLUDE - check logic operator
                    String logicOp = rule.getLogicOperator() != null ? rule.getLogicOperator() : "AND";
                    if ("AND".equals(logicOp)) {
                        // Failed AND condition - exclude line
                        return false;
                    }
                    // OR logic - continue to next filter
                } else {
                    // Filter matched - check if we can skip next filter (OR short-circuit)
                    String logicOp = rule.getLogicOperator() != null ? rule.getLogicOperator() : "AND";
                    if ("OR".equals(logicOp) && i < rules.size() - 1) {
                        // Skip next filter in OR chain
                        i++;
                    }
                }
            }
        }

        return lineIncluded;
    }

    /**
     * Group-aware line inclusion logic.
     *
     * Grouped filters are evaluated as a unit: ALL filters in a group are evaluated,
     * then their individual results are combined using the group's groupLogic (AND/OR).
     * The combined group result determines whether the group's action (INCLUDE/EXCLUDE) fires.
     *
     * This solves the "exclude only when BOTH conditions match" problem:
     * - Group two EXCLUDE filters with groupLogic=AND → line is excluded only if ALL filters in the group match.
     * - Group two EXCLUDE filters with groupLogic=OR  → line is excluded if ANY filter in the group matches.
     *
     * Ungrouped filters continue to work exactly as before (sequential, immediate action).
     */
    private boolean shouldIncludeLineWithGroups(String line,
                                                List<LineFilterRuleInfo> ungroupedFilters,
                                                Map<String, List<LineFilterRuleInfo>> groupedFilters,
                                                String delimiter, boolean regexDelimiter) {

        // Step 1: Evaluate grouped filters (by priority of the first filter in each group)
        for (Map.Entry<String, List<LineFilterRuleInfo>> entry : groupedFilters.entrySet()) {
            String groupId = entry.getKey();
            List<LineFilterRuleInfo> groupRules = entry.getValue();

            if (groupRules.isEmpty()) continue;

            // Determine group logic from the first filter's groupLogic field
            // All filters in a group should share the same groupLogic value
            String groupLogic = groupRules.get(0).getGroupLogic() != null
                    ? groupRules.get(0).getGroupLogic() : "AND";

            // Determine group action from the first filter's action field
            // All filters in a group should share the same action value
            String groupAction = groupRules.get(0).getAction() != null
                    ? groupRules.get(0).getAction() : "INCLUDE";

            // Evaluate each filter in the group and combine results
            boolean groupResult = evaluateGroup(line, groupRules, groupLogic, delimiter, regexDelimiter);

            log.trace("Group '{}' (logic={}, action={}): combinedResult={} for line",
                    groupId, groupLogic, groupAction, groupResult);

            // Apply group action based on combined result
            if ("EXCLUDE".equals(groupAction)) {
                if (groupResult) {
                    // All/any conditions in the group are satisfied → EXCLUDE the line
                    return false;
                }
                // Group conditions not fully met → line survives this group, continue
            } else if ("INCLUDE".equals(groupAction)) {
                if (!groupResult) {
                    // Group INCLUDE conditions not met → exclude line
                    return false;
                }
                // Group conditions met → line passes this group, continue
            }
        }

        // Step 2: Evaluate ungrouped filters using the original sequential logic
        if (!ungroupedFilters.isEmpty()) {
            return shouldIncludeLine(line, ungroupedFilters, delimiter, regexDelimiter);
        }

        return true;
    }

    /**
     * Evaluate all filters within a group and combine their results using groupLogic.
     *
     * @param line       The raw line to evaluate
     * @param groupRules All filters belonging to this group
     * @param groupLogic "AND" = all must match, "OR" = any must match
     * @param delimiter  Delimiter for column splitting
     * @return Combined boolean result for the group
     */
    private boolean evaluateGroup(String line, List<LineFilterRuleInfo> groupRules,
                                  String groupLogic, String delimiter, boolean regexDelimiter) {
        if ("AND".equals(groupLogic)) {
            // ALL filters in the group must match for the group result to be true
            for (LineFilterRuleInfo rule : groupRules) {
                String textToMatch = getTextToMatch(line, rule, delimiter, regexDelimiter);
                boolean matchResult = evaluateFilter(textToMatch, rule);

                // Apply per-filter negation
                if (rule.getNegate() != null && rule.getNegate()) {
                    matchResult = !matchResult;
                }

                if (!matchResult) {
                    return false; // AND logic: one failure → group doesn't match
                }
            }
            return true; // All matched
        } else {
            // OR logic: ANY filter in the group matching is sufficient
            for (LineFilterRuleInfo rule : groupRules) {
                String textToMatch = getTextToMatch(line, rule, delimiter, regexDelimiter);
                boolean matchResult = evaluateFilter(textToMatch, rule);

                // Apply per-filter negation
                if (rule.getNegate() != null && rule.getNegate()) {
                    matchResult = !matchResult;
                }

                if (matchResult) {
                    return true; // OR logic: one match → group matches
                }
            }
            return false; // None matched
        }
    }

    /**
     * Get the text to match based on applyTo setting
     */
    private String getTextToMatch(String line, LineFilterRuleInfo rule, String delimiter, boolean regexDelimiter) {
        String applyTo = rule.getApplyTo() != null ? rule.getApplyTo() : "entire_line";

        if ("column".equals(applyTo) && rule.getColumnIndex() != null) {
            // Split line and extract column (delimiter is a raw regex when regexDelimiter is set)
            String splitPattern = regexDelimiter ? delimiter : Pattern.quote(delimiter);
            String[] columns = line.split(splitPattern, -1); // -1 to include trailing empty strings
            int colIndex = rule.getColumnIndex();

            if (colIndex >= 0 && colIndex < columns.length) {
                return columns[colIndex];
            } else {
                log.debug("Column index {} out of bounds for line with {} columns", colIndex, columns.length);
                return ""; // Treat missing column as empty string
            }
        }

        return line; // entire_line
    }

    /**
     * Evaluate filter against text
     */
    private boolean evaluateFilter(String text, LineFilterRuleInfo rule) {
        String type = rule.getType();
        String value = rule.getValue();
        Boolean caseSensitive = rule.getCaseSensitive() != null ? rule.getCaseSensitive() : true;

        switch (type.toLowerCase()) {
            case "contains":
                return evaluateContains(text, value, caseSensitive);

            case "equals":
                return evaluateEquals(text, value, caseSensitive);

            case "starts_with":
                return evaluateStartsWith(text, value, caseSensitive);

            case "ends_with":
                return evaluateEndsWith(text, value, caseSensitive);

            case "matches":
                return applyRegex(text, value, rule.getRegexFlags());

            case "is_empty":
                return text == null || text.trim().isEmpty();

            case "length_greater":
                int minLength = parseIntValue(value, 0);
                return text.length() > minLength;

            case "length_less":
                int maxLength = parseIntValue(value, Integer.MAX_VALUE);
                return text.length() < maxLength;

            case "length_equals":
                int exactLength = parseIntValue(value, -1);
                return text.length() == exactLength;

            default:
                log.warn("Unknown line filter type: {}. Treating as non-matching.", type);
                return false;
        }
    }

    private boolean evaluateContains(String text, String value, boolean caseSensitive) {
        if (value == null || text == null) return false;
        if (caseSensitive) {
            return text.contains(value);
        } else {
            return text.toLowerCase().contains(value.toLowerCase());
        }
    }

    private boolean evaluateEquals(String text, String value, boolean caseSensitive) {
        if (value == null || text == null) return false;

        // Trim whitespace from column values (common in delimited files)
        String trimmedText = text.trim();
        String trimmedValue = value.trim();

        // Attempt numeric comparison first — handles cases like "0.00" equals "0",
        // "100.0" equals "100", etc. This is critical for amount column filtering.
        try {
            java.math.BigDecimal numericText = new java.math.BigDecimal(trimmedText);
            java.math.BigDecimal numericValue = new java.math.BigDecimal(trimmedValue);
            return numericText.compareTo(numericValue) == 0;
        } catch (NumberFormatException e) {
            // Not numeric — fall through to string comparison
        }

        if (caseSensitive) {
            return trimmedText.equals(trimmedValue);
        } else {
            return trimmedText.equalsIgnoreCase(trimmedValue);
        }
    }

    private boolean evaluateStartsWith(String text, String value, boolean caseSensitive) {
        if (value == null || text == null) return false;
        if (caseSensitive) {
            return text.startsWith(value);
        } else {
            return text.toLowerCase().startsWith(value.toLowerCase());
        }
    }

    private boolean evaluateEndsWith(String text, String value, boolean caseSensitive) {
        if (value == null || text == null) return false;
        if (caseSensitive) {
            return text.endsWith(value);
        } else {
            return text.toLowerCase().endsWith(value.toLowerCase());
        }
    }

    private boolean applyRegex(String text, String pattern, String flags) {
        if (pattern == null || text == null) return false;

        try {
            int regexFlags = parseRegexFlags(flags);
            Pattern compiledPattern = Pattern.compile(pattern, regexFlags);
            return compiledPattern.matcher(text).find();
        } catch (Exception e) {
            log.error("Error applying regex pattern '{}': {}", pattern, e.getMessage());
            return false;
        }
    }

    /**
     * Parse regex flags (i=case insensitive, m=multiline, s=dotall, etc.)
     */
    private int parseRegexFlags(String flags) {
        if (flags == null || flags.isEmpty()) {
            return 0;
        }

        int result = 0;
        flags = flags.toLowerCase();

        if (flags.contains("i")) result |= Pattern.CASE_INSENSITIVE;
        if (flags.contains("m")) result |= Pattern.MULTILINE;
        if (flags.contains("s")) result |= Pattern.DOTALL;
        if (flags.contains("u")) result |= Pattern.UNICODE_CASE;
        if (flags.contains("d")) result |= Pattern.UNIX_LINES;

        return result;
    }

    /**
     * Skip N lines from the beginning
     */
    private List<String> skipHeader(List<String> lines, String value) {
        int skipCount = parseIntValue(value, 0);
        if (skipCount <= 0 || lines.size() <= skipCount) {
            return skipCount > 0 && lines.size() <= skipCount ? new ArrayList<>() : lines;
        }
        return lines.subList(skipCount, lines.size());
    }

    /**
     * Skip N lines from the end
     */
    private List<String> skipFooter(List<String> lines, String value) {
        int skipCount = parseIntValue(value, 0);
        if (skipCount <= 0 || lines.size() <= skipCount) {
            return skipCount > 0 && lines.size() <= skipCount ? new ArrayList<>() : lines;
        }
        return lines.subList(0, lines.size() - skipCount);
    }

    /**
     * Parse string value to int safely
     */
    private int parseIntValue(String value, int defaultValue) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            log.warn("Invalid integer value: {}. Using default: {}", value, defaultValue);
            return defaultValue;
        }
    }
}
