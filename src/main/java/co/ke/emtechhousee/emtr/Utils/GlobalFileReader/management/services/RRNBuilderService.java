package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferencePipeline;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferenceRule;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.RuleCondition;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.enums.ConditionLogic;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.enums.ConditionOperator;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.enums.RuleType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Service responsible for extracting RRNs (Reference Numbers) from transaction data
 * using a configurable pipeline of extraction rules with conditions.
 * <p>
 * This service implements a priority-based rule engine that:
 * - Evaluates rules in order of priority
 * - Supports multiple extraction strategies (direct mapping, regex, substring, combine columns, etc.)
 * - Allows conditional rule application based on row data
 * - Provides fallback values when extraction fails
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RRNBuilderService {


    public String extractRRN(ReferencePipeline pipeline, String[] row, String line) {
        if (pipeline == null || pipeline.getRules() == null || pipeline.getRules().isEmpty()) {
            log.warn("No RRN extraction pipeline configured");
            return pipeline != null ? pipeline.getGlobalFallback() : null;
        }

        if (row == null || row.length == 0) {
            log.warn("Empty transaction row provided for RRN extraction");
            return pipeline.getGlobalFallback();
        }

        for (ReferenceRule rule : pipeline.getRules()) {
            try {
                // Step 1: Check if rule conditions are met
                if (!evaluateConditions(rule, row)) {
                    log.debug("Rule '{}' conditions not met, skipping", rule.getName());
                    continue;
                }

                log.info("Rule to apply {}", rule.getName());

                // Step 2: Apply the rule to extract RRN
                String extractedRRN = applyRule(rule, row);

                // Step 3: If extraction successful, return it
                if (StringUtils.hasText(extractedRRN)) {
                    log.debug("Rule '{}' successfully extracted RRN: {}", rule.getName(), extractedRRN);
                    return extractedRRN;
                }

                // Step 4: If extraction failed but rule has a fallback, use it
                if (StringUtils.hasText(rule.getFallbackValue())) {
                    log.debug("Rule '{}' extraction failed, using fallback: {}", 
                            rule.getName(), rule.getFallbackValue());
                    return rule.getFallbackValue();
                }

                log.debug("Rule '{}' extracted no value and has no fallback, trying next rule", rule.getName());

            } catch (Exception e) {
                log.error("Error applying rule '{}': {}", rule.getName(), e.getMessage(), e);
            }
        }

        // No rules succeeded, return global fallback
        log.debug("No rules succeeded in extracting RRN, using global fallback: {}", 
                pipeline.getGlobalFallback());
        return pipeline.getGlobalFallback();
    }

    private boolean evaluateConditions(ReferenceRule rule, String[] row) {
        List<RuleCondition> conditions = rule.getConditions();
        
        // No conditions means rule always applies
        if (conditions == null || conditions.isEmpty()) {
            return true;
        }

        ConditionLogic logic = rule.getConditionLogic();
        if (logic == null) {
            logic = ConditionLogic.AND;
        }

        boolean result;
        if (logic == ConditionLogic.OR) {
             result = conditions.stream().anyMatch(condition -> evaluateCondition(condition, row));
        } else {
             result = conditions.stream().allMatch(condition -> evaluateCondition(condition, row));
        }

        return result;
    }

    private boolean evaluateCondition(RuleCondition condition, String[] row) {
        if (condition == null) {
            return true;
        }

        Integer colIndex = condition.getCol();
        if (colIndex == null || colIndex < 0 || colIndex >= row.length) {
            log.warn("Invalid column index {} for condition evaluation", colIndex);
            return false;
        }

        String cellValue = row[colIndex];
        if (cellValue == null) {
            cellValue = "";
        }

        String compareValue = condition.getValue();
        if (compareValue == null) {
            compareValue = "";
        }

        // Apply case sensitivity
        boolean caseSensitive = condition.getCaseSensitive() != null && condition.getCaseSensitive();
        String actualValue = caseSensitive ? cellValue : cellValue.toLowerCase();
        String expectedValue = caseSensitive ? compareValue : compareValue.toLowerCase();

        ConditionOperator operator = condition.getOperator();
        if (operator == null) {
            log.warn("No operator specified for condition, defaulting to EQUALS");
            operator = ConditionOperator.EQUALS;
        }

        return switch (operator) {
            case CONTAINS -> actualValue.contains(expectedValue);
            case NOT_CONTAINS -> !actualValue.contains(expectedValue);
            case EQUALS -> actualValue.equals(expectedValue);
            case NOT_EQUALS -> !actualValue.equals(expectedValue);
            case MATCHES -> {
                try {
                    Pattern pattern = Pattern.compile(compareValue);
                    yield pattern.matcher(cellValue).find();
                } catch (Exception e) {
                    log.error("Invalid regex pattern '{}': {}", compareValue, e.getMessage());
                    yield false;
                }
            }
            case NOT_MATCHES -> {
                try {
                    Pattern pattern = Pattern.compile(compareValue);
                    yield !pattern.matcher(cellValue).find();
                } catch (Exception e) {
                    log.error("Invalid regex pattern '{}': {}", compareValue, e.getMessage());
                    yield false;
                }
            }
            case IS_EMPTY -> actualValue.trim().isEmpty();
            case NOT_EMPTY -> !actualValue.trim().isEmpty();
            case STARTS_WITH -> actualValue.startsWith(expectedValue);
            case ENDSS_WITH -> actualValue.endsWith(expectedValue);
            case IN -> {
                // For IN operator, expected value should be comma-separated list
                String[] values = expectedValue.split(",");
                boolean found = false;
                for (String val : values) {
                    if (actualValue.equals(val.trim())) {
                        found = true;
                        break;
                    }
                }
                yield found;
            }
            case NOT_IN -> {
                String[] values = expectedValue.split(",");
                boolean found = false;
                for (String val : values) {
                    if (actualValue.equals(val.trim())) {
                        found = true;
                        break;
                    }
                }
                yield !found;
            }
            default -> {
                log.warn("Unknown operator: {}, defaulting to false", operator);
                yield false;
            }
        };
    }

    private String applyRule(ReferenceRule rule, String[] row) {
        RuleType ruleType = rule.getType();
        if (ruleType == null) {
            log.warn("Rule '{}' has no type specified", rule.getName());
            return null;
        }

        return switch (ruleType) {
            case DIRECT -> applyDirectRule(rule, row);
            case REGEX -> applyRegexRule(rule, row);
            case SUBSTRING -> applySubstringRule(rule, row);
            case COMBINE -> applyCombineRule(rule, row);
            case DB_LOOKUP, CROSS_REFERENCE -> {
                log.warn("Rule type {} not yet implemented for rule '{}'", ruleType, rule.getName());
                yield null;
            }
            default -> {
                log.warn("Unknown rule type: {} for rule '{}'", ruleType, rule.getName());
                yield null;
            }
        };
    }


    private String applyDirectRule(ReferenceRule rule, String[] row) {
        Integer colIndex = rule.getColIndex();
        if (colIndex == null || colIndex < 0 || colIndex >= row.length) {
            log.warn("Invalid column index {} for DirectRule '{}'", colIndex, rule.getName());
            return null;
        }

        String value = row[colIndex];
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private String applyRegexRule(ReferenceRule rule, String[] row) {

        log.info("Applying regex rules {}", rule.getName());

        Integer colIndex = rule.getColIndex();
        if (colIndex == null || colIndex < 0 || colIndex >= row.length) {
            log.warn("Invalid column index {} for RegexRule '{}'", colIndex, rule.getName());
            return null;
        }

        String sourceValue = row[colIndex];
        if (!StringUtils.hasText(sourceValue)) {
            return null;
        }

        String regexPattern = rule.getRegex();
        if (!StringUtils.hasText(regexPattern)) {
            log.warn("No regex pattern specified for RegexRule '{}'", rule.getName());
            return null;
        }

        try {
            // Build regex with flags if specified
            int flags = 0;
            String flagsStr = rule.getFlags();
            if (StringUtils.hasText(flagsStr)) {
                if (flagsStr.contains("i")) flags |= Pattern.CASE_INSENSITIVE;
                if (flagsStr.contains("m")) flags |= Pattern.MULTILINE;
                if (flagsStr.contains("s")) flags |= Pattern.DOTALL;
            }

            log.info("Regex rule PATTERN {}", regexPattern);
            log.info("Regex rule FLAGS {}", rule.getFlags());
            log.info("Column index {}", colIndex);
            log.info("Source values {}", sourceValue);

            Pattern pattern = Pattern.compile(regexPattern, flags);
            Matcher matcher = pattern.matcher(sourceValue);

            if (matcher.find()) {
                Integer captureGroup = rule.getCaptureGroup();
                if (captureGroup == null) {
                    captureGroup = 1; // Default to first group
                }

                // Ensure the capture group exists
                if (captureGroup <= matcher.groupCount()) {
                    String extracted = matcher.group(captureGroup);
                    return StringUtils.hasText(extracted) ? extracted.trim() : null;
                } else if (captureGroup == 0) {
                    // Group 0 is the entire match
                    String extracted = matcher.group(0);
                    return StringUtils.hasText(extracted) ? extracted.trim() : null;
                } else {
                    log.warn("Capture group {} not found in regex match for RegexRule '{}'", 
                            captureGroup, rule.getName());
                    return null;
                }
            }

             return null;

        } catch (Exception e) {
            log.error("Error applying regex pattern '{}' for RegexRule '{}': {}", 
                    regexPattern, rule.getName(), e.getMessage());
            return null;
        }
    }

    private String applySubstringRule(ReferenceRule rule, String[] row) {
        Integer colIndex = rule.getColIndex();
        if (colIndex == null || colIndex < 0 || colIndex >= row.length) {
            log.warn("Invalid column index {} for SubstringRule '{}'", colIndex, rule.getName());
            return null;
        }

        String sourceValue = row[colIndex];
        if (!StringUtils.hasText(sourceValue)) {
            return null;
        }

        Integer start = rule.getSubstrStart();
        if (start == null || start < 0) {
            log.warn("Invalid start position {} for SubstringRule '{}'", start, rule.getName());
            return null;
        }

        try {
            String extracted;
            Integer length = rule.getSubstrLen();
            
            if (length != null && length > 0) {
                // Extract substring with specific length
                int endPos = Math.min(start + length, sourceValue.length());
                if (start >= sourceValue.length()) {
                    log.warn("Start position {} exceeds source length {} for SubstringRule '{}'", 
                            start, sourceValue.length(), rule.getName());
                    return null;
                }
                extracted = sourceValue.substring(start, endPos);
            } else {
                // Extract from start to end
                if (start >= sourceValue.length()) {
                    log.warn("Start position {} exceeds source length {} for SubstringRule '{}'", 
                            start, sourceValue.length(), rule.getName());
                    return null;
                }
                extracted = sourceValue.substring(start);
            }

            // Apply trim if configured
            Boolean shouldTrim = rule.getTrimResult();
            if (shouldTrim == null || shouldTrim) {
                extracted = extracted.trim();
            }

            return StringUtils.hasText(extracted) ? extracted : null;

        } catch (Exception e) {
            log.error("Error extracting substring for SubstringRule '{}': {}", rule.getName(), e.getMessage());
            return null;
        }
    }

    private String applyCombineRule(ReferenceRule rule, String[] row) {
        List<Integer> columns = rule.getCols();
        if (columns == null || columns.isEmpty()) {
            log.warn("No columns specified for CombineRule '{}'", rule.getName());
            return null;
        }

        StringBuilder combined = new StringBuilder();
        String separator = rule.getValueSeparator();
        if (separator == null) {
            separator = ""; // Default to no separator
        }

        boolean hasValue = false;
        for (int i = 0; i < columns.size(); i++) {
            Integer colIndex = columns.get(i);
            if (colIndex == null || colIndex < 0 || colIndex >= row.length) {
                log.warn("Invalid column index {} in CombineRule '{}'", colIndex, rule.getName());
                continue;
            }

            String value = row[colIndex];
            if (StringUtils.hasText(value)) {
                if (hasValue && separator.length() > 0) {
                    combined.append(separator);
                }
                combined.append(value.trim());
                hasValue = true;
            }
        }

        if (!hasValue) {
            return null;
        }

        String result = combined.toString();

        // Add prefix if configured
        String prefix = rule.getPrefix();
        if (StringUtils.hasText(prefix)) {
            result = prefix + result;
        }

        // Add suffix if configured
        String suffix = rule.getSuffix();
        if (StringUtils.hasText(suffix)) {
            result = result + suffix;
        }

        return StringUtils.hasText(result) ? result : null;
    }
}
