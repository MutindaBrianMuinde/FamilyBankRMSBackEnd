package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.XMLFileReader;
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

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class RRNBuilderService {


    public String extractRRN(ReferencePipeline pipeline, String[] row, String line) {
        return extractRRN(pipeline, row, line, null);
    }

    public String extractRRN(ReferencePipeline pipeline, String[] row, String line,
                             Map<String, String> mappedColumnValues) {
        if (pipeline == null || pipeline.getRules() == null || pipeline.getRules().isEmpty()) {
            log.warn("No RRN extraction pipeline configured");
            return pipeline != null ? pipeline.getGlobalFallback() : null;
        }

        // For position-based extraction, we only need the line, not the row array
        boolean hasRow = row != null && row.length > 0;
        boolean hasLine = line != null && !line.isEmpty();
        boolean hasMappedValues = mappedColumnValues != null && !mappedColumnValues.isEmpty();
        
        if (!hasRow && !hasLine && !hasMappedValues) {
            log.warn("Both row and line are empty - cannot extract RRN");
            return pipeline.getGlobalFallback();
        }

        for (ReferenceRule rule : pipeline.getRules()) {
            try {
//                log.debug("Evaluating rule '{}' (type: {}, priority: {})",
//                        rule.getName(), rule.getType(), rule.getPriorityOrder());

                boolean isPositionBased = rule.getStartPosition() != null && rule.getEndPosition() != null;
                boolean isMappedCombine = rule.getType() == RuleType.COMBINE &&
                        "MAPPED_COLUMNS".equalsIgnoreCase(rule.getCombineSource());

                if (!isPositionBased && !hasRow && !isMappedCombine) {
                    continue;
                }
                
                // Step 1: Check if rule conditions are met (skip for position-based when no row)
                if (hasRow && !evaluateConditions(rule, row)) {
                    continue;
                }

                // Step 2: Apply the rule to extract RRN (pass both row and line for position-based extraction)
                String extractedRRN = applyRule(rule, row, line, mappedColumnValues);

                // Step 3: If extraction successful, return it
                if (StringUtils.hasText(extractedRRN)) {
//                    log.debug("Rule '{}' successfully extracted RRN: {}", rule.getName(), extractedRRN);
                    return extractedRRN;
                }

                // Step 4: If extraction failed but rule has a fallback, use it
                if (StringUtils.hasText(rule.getFallbackValue())) {
//                    log.debug("Rule '{}' extraction failed, using fallback: {}",
//                            rule.getName(), rule.getFallbackValue());
                    return rule.getFallbackValue();
                }

//                log.debug("Rule '{}' extracted no value and has no fallback, trying next rule", rule.getName());

            } catch (Exception e) {
                log.error("Error applying rule '{}': {}", rule.getName(), e.getMessage(), e);
            }
        }

        return pipeline.getGlobalFallback();
    }

    private boolean evaluateConditions(ReferenceRule rule, String[] row) {
        List<RuleCondition> conditions = rule.getConditions();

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
            case EQUALS -> numericAwareEquals(actualValue, expectedValue, caseSensitive);
            case NOT_EQUALS -> !numericAwareEquals(actualValue, expectedValue, caseSensitive);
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

    private boolean numericAwareEquals(String actualValue, String expectedValue, boolean caseSensitive) {
        if (actualValue == null || expectedValue == null) {
            return Objects.equals(actualValue, expectedValue);
        }

        String trimmedActual = actualValue.trim();
        String trimmedExpected = expectedValue.trim();

        try {
            BigDecimal numActual = new BigDecimal(trimmedActual);
            BigDecimal numExpected = new BigDecimal(trimmedExpected);
            return numActual.compareTo(numExpected) == 0;
        } catch (NumberFormatException e) {
        }

        if (caseSensitive) {
            return trimmedActual.equals(trimmedExpected);
        } else {
            return trimmedActual.equalsIgnoreCase(trimmedExpected);
        }
    }

    private String applyRule(ReferenceRule rule, String[] row, String line,
                             Map<String, String> mappedColumnValues) {
        RuleType ruleType = rule.getType();
        if (ruleType == null) {
            log.warn("Rule '{}' has no type specified", rule.getName());
            return null;
        }

        String rrn = switch (ruleType) {
            case DIRECT -> applyDirectRule(rule, row, line);
            case REGEX -> applyRegexRule(rule, row, line);
            case SUBSTRING -> applySubstringRule(rule, row, line);
            case COMBINE -> applyCombineRule(rule, row, line, mappedColumnValues);
            case DB_LOOKUP, CROSS_REFERENCE -> {
                yield null;
            }
            default -> {
                yield null;
            }
        };
         return rrn;
    }


    private String applyDirectRule(ReferenceRule rule, String[] row, String line) {
        // Check if using position-based extraction
        if (rule.getStartPosition() != null && rule.getEndPosition() != null) {
            return extractByPosition(line, rule.getStartPosition(), rule.getEndPosition());
        }
        
        // Otherwise use column index (requires row array)
        if (row == null || row.length == 0) {
            log.warn("Column-based extraction requires row array for rule '{}'", rule.getName());
            return null;
        }
        
//        log.debug("Using column-based extraction for rule '{}': column {}",
//                rule.getName(), rule.getColIndex());
        Integer colIndex = rule.getColIndex();
        if (colIndex == null || colIndex < 0 || colIndex >= row.length) {
            log.warn("Invalid column index {} for DirectRule '{}'", colIndex, rule.getName());
            return null;
        }

        String value = row[colIndex];
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private String applyRegexRule(ReferenceRule rule, String[] row, String line) {
        // Get source value - either from position or column
        String sourceValue;
        
        if (rule.getStartPosition() != null && rule.getEndPosition() != null) {
            sourceValue = extractByPosition(line, rule.getStartPosition(), rule.getEndPosition());
        } else {
            if (row == null || row.length == 0) {
                log.warn("Column-based regex extraction requires row array for rule '{}'", rule.getName());
                return null;
            }
            
            Integer colIndex = rule.getColIndex();
            if (colIndex == null || colIndex < 0 || colIndex >= row.length) {
                log.warn("Invalid column index {} for RegexRule '{}'", colIndex, rule.getName());
                return null;
            }
            sourceValue = row[colIndex];
        }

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
                    if (StringUtils.hasText(extracted)) {
                        extracted = applyPostTransforms(extracted.trim(), rule.getPostProcessSteps());
                        return StringUtils.hasText(extracted) ? extracted : null;
                    }
                    return null;
                } else if (captureGroup == 0) {
                    // Group 0 is the entire match
                    String extracted = matcher.group(0);
                    if (StringUtils.hasText(extracted)) {
                        extracted = applyPostTransforms(extracted.trim(), rule.getPostProcessSteps());
                        return StringUtils.hasText(extracted) ? extracted : null;
                    }
                    return null;
                } else {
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

    /**
     * Applies a list of post-extraction transforms to a string value in sequence.
     * Supported types: replace, split, trim, uppercase, lowercase.
     */
    private String applyPostTransforms(String value, List<co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.PostTransform> transforms) {
        if (transforms == null || transforms.isEmpty() || value == null) return value;
        String result = value;
        for (co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.PostTransform t : transforms) {
            if (t == null || !StringUtils.hasText(t.getType())) continue;
            try {
                switch (t.getType().toLowerCase()) {
                    case "replace":
                        if (StringUtils.hasText(t.getFrom())) {
                            String to = t.getTo() != null ? t.getTo() : "";
                            result = Boolean.TRUE.equals(t.getUseRegex())
                                    ? result.replaceAll(t.getFrom(), to)
                                    : result.replace(t.getFrom(), to);
                        }
                        break;
                    case "split":
                        if (StringUtils.hasText(t.getDelimiter())) {
                            String[] parts = result.split(Pattern.quote(t.getDelimiter()));
                            int idx = t.getIndex() != null ? t.getIndex() : 0;
                            if (idx < 0) idx = parts.length + idx;
                            if (idx >= 0 && idx < parts.length) result = parts[idx];
                        }
                        break;
                    case "trim":
                        result = result.trim();
                        break;
                    case "uppercase":
                        result = result.toUpperCase();
                        break;
                    case "lowercase":
                        result = result.toLowerCase();
                        break;
                    default:
                        log.warn("[PostTransform] Unknown transform type '{}' for rule, skipping", t.getType());
                }
            } catch (Exception e) {
                log.error("[PostTransform] Error applying transform type '{}': {}", t.getType(), e.getMessage());
            }
        }
        return result;
    }

    private String applySubstringRule(ReferenceRule rule, String[] row, String line) {
        // Get source value - either from position or column
        String sourceValue;
        
        if (rule.getStartPosition() != null && rule.getEndPosition() != null) {
            sourceValue = extractByPosition(line, rule.getStartPosition(), rule.getEndPosition());
        } else {
            if (row == null || row.length == 0) {
                log.warn("Column-based substring extraction requires row array for rule '{}'", rule.getName());
                return null;
            }
            
            Integer colIndex = rule.getColIndex();
            if (colIndex == null || colIndex < 0 || colIndex >= row.length) {
                log.warn("Invalid column index {} for SubstringRule '{}'", colIndex, rule.getName());
                return null;
            }
            sourceValue = row[colIndex];
        }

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

    private String applyCombineRule(ReferenceRule rule, String[] row, String line,
                                    Map<String, String> mappedColumnValues) {
        if ("MAPPED_COLUMNS".equalsIgnoreCase(rule.getCombineSource())) {
            return combineMappedColumnValues(rule, mappedColumnValues);
        }

        // Combine rule currently only supports column-based extraction
        if (row == null || row.length == 0) {
            log.warn("Combine rule requires row array for rule '{}'", rule.getName());
            return null;
        }
        
        List<Integer> columns = rule.getCols();
        if (columns == null || columns.isEmpty()) {
            log.warn("No columns specified for CombineRule '{}'", rule.getName());
            return null;
        }

        StringBuilder combined = new StringBuilder();
        String separator = rule.getValueSeparator();
        if (separator == null) {
            separator = "";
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

    private String combineMappedColumnValues(ReferenceRule rule, Map<String, String> mappedColumnValues) {
        if (mappedColumnValues == null || rule.getMappedColumns() == null || rule.getMappedColumns().isEmpty()) {
            return null;
        }

        String separator = rule.getValueSeparator() != null ? rule.getValueSeparator() : "";
        StringBuilder combined = new StringBuilder();
        for (String columnName : rule.getMappedColumns()) {
            String value = mappedColumnValues.get(columnName);
            if (!StringUtils.hasText(value)) {
                continue;
            }
            if (!combined.isEmpty() && !separator.isEmpty()) {
                combined.append(separator);
            }
            combined.append(value.trim());
        }

        if (combined.isEmpty()) {
            return null;
        }

        String result = combined.toString();
        if (StringUtils.hasText(rule.getPrefix())) {
            result = rule.getPrefix() + result;
        }
        if (StringUtils.hasText(rule.getSuffix())) {
            result += rule.getSuffix();
        }
        return result;
    }

    /**
     * Extract value from a fixed-width line using start and end positions
     * 
     * @param line The raw line from the file
     * @param startPos Start position (0-based, inclusive)
     * @param endPos End position (exclusive)
     * @return Extracted and trimmed value, or null if extraction fails
     */
    private String extractByPosition(String line, Integer startPos, Integer endPos) {
        if (line == null || line.isEmpty()) {
            log.warn("Cannot extract from null or empty line");
            return null;
        }

        if (startPos == null || endPos == null || startPos < 0 || endPos <= startPos) {
            log.warn("Invalid position range: start={}, end={}", startPos, endPos);
            return null;
        }

        try {
            // Handle case where positions exceed line length
            int actualStart = Math.min(startPos, line.length());
            int actualEnd = Math.min(endPos, line.length());

            if (actualStart >= line.length()) {
                log.debug("Start position {} exceeds line length {}", startPos, line.length());
                return null;
            }

            String extracted = line.substring(actualStart, actualEnd).trim();
            log.debug("Extracted from position {}-{}: '{}'", startPos, endPos, extracted);
            return StringUtils.hasText(extracted) ? extracted : null;

        } catch (Exception e) {
            log.error("Error extracting from position {}-{}: {}", startPos, endPos, e.getMessage());
            return null;
        }
    }
    

    public String extractRRNFromXML(ReferencePipeline pipeline, org.w3c.dom.Element element, 
                                    co.ke.emtechhousee.emtr.Utils.GlobalFileReader.XMLFileReader xmlReader) {
        return extractRRNFromXML(pipeline, element, xmlReader, null);
    }

    public String extractRRNFromXML(ReferencePipeline pipeline, org.w3c.dom.Element element,
                                    co.ke.emtechhousee.emtr.Utils.GlobalFileReader.XMLFileReader xmlReader,
                                    Map<String, String> mappedColumnValues) {
        if (pipeline == null || pipeline.getRules() == null || pipeline.getRules().isEmpty()) {
            log.warn("No RRN extraction pipeline configured for XML");
            return pipeline != null ? pipeline.getGlobalFallback() : null;
        }

        if (element == null) {
            log.warn("XML element is null - cannot extract RRN");
            return pipeline.getGlobalFallback();
        }

        log.debug("Extracting RRN from XML element with {} rules", pipeline.getRules().size());

        for (ReferenceRule rule : pipeline.getRules()) {
            try {
                log.debug("Evaluating XML rule '{}' (type: {}, priority: {}, xmlPath: '{}', colIndex: {})", 
                        rule.getName(), rule.getType(), rule.getPriorityOrder(), 
                        rule.getXmlPath(), rule.getColIndex());
                
                // For XML, conditions are evaluated using XML paths
                if (!evaluateXMLConditions(rule, element, xmlReader)) {
                    log.debug("Rule '{}' conditions not met, skipping", rule.getName());
                    continue;
                }

                // Apply the rule to extract RRN from XML
                String extractedRRN = applyXMLRule(rule, element, xmlReader, mappedColumnValues);

                if (org.springframework.util.StringUtils.hasText(extractedRRN)) {
                    log.debug("Rule '{}' successfully extracted RRN from XML: {}", rule.getName(), extractedRRN);
                    return extractedRRN;
                }

                if (org.springframework.util.StringUtils.hasText(rule.getFallbackValue())) {
                    log.debug("Rule '{}' extraction failed, using fallback: {}", 
                            rule.getName(), rule.getFallbackValue());
                    return rule.getFallbackValue();
                }

                log.debug("Rule '{}' extracted no value and has no fallback, trying next rule", rule.getName());

            } catch (Exception e) {
                log.error("Error applying XML rule '{}': {}", rule.getName(), e.getMessage(), e);
            }
        }

        log.debug("No XML rules succeeded in extracting RRN, using global fallback: {}", 
                pipeline.getGlobalFallback());
        return pipeline.getGlobalFallback();
    }

    private boolean evaluateXMLConditions(ReferenceRule rule, org.w3c.dom.Element element,
                                          co.ke.emtechhousee.emtr.Utils.GlobalFileReader.XMLFileReader xmlReader) {
        List<RuleCondition> conditions = rule.getConditions();
        
        if (conditions == null || conditions.isEmpty()) {
            return true;
        }

        ConditionLogic logic = rule.getConditionLogic();
        if (logic == null) {
            logic = ConditionLogic.AND;
        }

        boolean result;
        if (logic == ConditionLogic.OR) {
            result = conditions.stream().anyMatch(condition -> evaluateXMLCondition(condition, element, xmlReader));
        } else {
            result = conditions.stream().allMatch(condition -> evaluateXMLCondition(condition, element, xmlReader));
        }

        return result;
    }

    private boolean evaluateXMLCondition(RuleCondition condition, org.w3c.dom.Element element,
                                         co.ke.emtechhousee.emtr.Utils.GlobalFileReader.XMLFileReader xmlReader) {
        if (condition == null) {
            return true;
        }

        String xmlPath = condition.getXmlPath();
        if (xmlPath == null || xmlPath.trim().isEmpty()) {
            log.warn("No XML path specified for condition evaluation");
            return false;
        }

        // Extract value from XML using the path
        String cellValue = extractValueFromXMLPath(element, xmlPath, xmlReader);
        if (cellValue == null) {
            cellValue = "";
        }

        String compareValue = condition.getValue();
        if (compareValue == null) {
            compareValue = "";
        }

        boolean caseSensitive = condition.getCaseSensitive() != null && condition.getCaseSensitive();
        String actualValue = caseSensitive ? cellValue : cellValue.toLowerCase();
        String expectedValue = caseSensitive ? compareValue : compareValue.toLowerCase();

        ConditionOperator operator = condition.getOperator();
        if (operator == null) {
            operator = ConditionOperator.EQUALS;
        }

        return switch (operator) {
            case CONTAINS -> actualValue.contains(expectedValue);
            case NOT_CONTAINS -> !actualValue.contains(expectedValue);
            case EQUALS -> numericAwareEquals(actualValue, expectedValue, caseSensitive);
            case NOT_EQUALS -> !numericAwareEquals(actualValue, expectedValue, caseSensitive);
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

    private String applyXMLRule(ReferenceRule rule, org.w3c.dom.Element element,
                                co.ke.emtechhousee.emtr.Utils.GlobalFileReader.XMLFileReader xmlReader,
                                Map<String, String> mappedColumnValues) {
        RuleType ruleType = rule.getType();
        if (ruleType == null) {
            log.warn("Rule '{}' has no type specified", rule.getName());
            return null;
        }

        return switch (ruleType) {
            case DIRECT -> applyXMLDirectRule(rule, element, xmlReader);
            case REGEX -> applyXMLRegexRule(rule, element, xmlReader);
            case SUBSTRING -> applyXMLSubstringRule(rule, element, xmlReader);
            case COMBINE -> "MAPPED_COLUMNS".equalsIgnoreCase(rule.getCombineSource())
                    ? combineMappedColumnValues(rule, mappedColumnValues)
                    : applyXMLCombineRule(rule, element, xmlReader);
            case DB_LOOKUP, CROSS_REFERENCE -> {
                log.warn("Rule type {} not yet implemented for XML rule '{}'", ruleType, rule.getName());
                yield null;
            }
            default -> {
                log.warn("Unknown rule type: {} for XML rule '{}'", ruleType, rule.getName());
                yield null;
            }
        };
    }
    
    /**
     * Apply DIRECT rule to extract value from XML
     */
    private String applyXMLDirectRule(ReferenceRule rule, org.w3c.dom.Element element,
                                      co.ke.emtechhousee.emtr.Utils.GlobalFileReader.XMLFileReader xmlReader) {
        String xmlPath = rule.getXmlPath();
        if (xmlPath == null || xmlPath.trim().isEmpty()) {
            log.warn("No XML path specified for DirectRule '{}'", rule.getName());
            return null;
        }

        String value = extractValueFromXMLPath(element, xmlPath, xmlReader);
        return org.springframework.util.StringUtils.hasText(value) ? value.trim() : null;
    }

    private String applyXMLRegexRule(ReferenceRule rule, org.w3c.dom.Element element,
                                     co.ke.emtechhousee.emtr.Utils.GlobalFileReader.XMLFileReader xmlReader) {
        String xmlPath = rule.getXmlPath();
        if (xmlPath == null || xmlPath.trim().isEmpty()) {
            log.warn("No XML path specified for RegexRule '{}'", rule.getName());
            return null;
        }

        String sourceValue = extractValueFromXMLPath(element, xmlPath, xmlReader);
        if (!org.springframework.util.StringUtils.hasText(sourceValue)) {
            return null;
        }

        String regexPattern = rule.getRegex();
        if (!org.springframework.util.StringUtils.hasText(regexPattern)) {
            log.warn("No regex pattern specified for RegexRule '{}'", rule.getName());
            return null;
        }

        try {
            int flags = 0;
            if (rule.getFlags() != null && !rule.getFlags().isEmpty()) {
                if (rule.getFlags().contains("i")) flags |= Pattern.CASE_INSENSITIVE;
                if (rule.getFlags().contains("m")) flags |= Pattern.MULTILINE;
                if (rule.getFlags().contains("s")) flags |= Pattern.DOTALL;
            }
            
            Pattern pattern = Pattern.compile(regexPattern, flags);
            Matcher matcher = pattern.matcher(sourceValue);
            
            if (matcher.find()) {
                int captureGroup = rule.getCaptureGroup() != null ? rule.getCaptureGroup() : 1;
                if (captureGroup <= matcher.groupCount()) {
                    String extracted = matcher.group(captureGroup);
                    return org.springframework.util.StringUtils.hasText(extracted) ? extracted.trim() : null;
                }
            }
        } catch (Exception e) {
            log.error("Error applying regex for rule '{}': {}", rule.getName(), e.getMessage());
        }
        
        return null;
    }

    private String applyXMLSubstringRule(ReferenceRule rule, org.w3c.dom.Element element, XMLFileReader xmlReader) {
        String xmlPath = rule.getXmlPath();
        if (xmlPath == null || xmlPath.trim().isEmpty()) {
            log.warn("No XML path specified for SubstringRule '{}'", rule.getName());
            return null;
        }

        String sourceValue = extractValueFromXMLPath(element, xmlPath, xmlReader);
        if (!org.springframework.util.StringUtils.hasText(sourceValue)) {
            return null;
        }

        Integer start = rule.getSubstrStart();
        Integer length = rule.getSubstrLen();
        
        if (start == null || start < 0 || start >= sourceValue.length()) {
            log.warn("Invalid substring start {} for value length {} in rule '{}'", 
                    start, sourceValue.length(), rule.getName());
            return null;
        }

        try {
            String result;
            if (length != null && length > 0) {
                int end = Math.min(start + length, sourceValue.length());
                result = sourceValue.substring(start, end);
            } else {
                result = sourceValue.substring(start);
            }
            
            if (rule.getTrimResult() != null && rule.getTrimResult()) {
                result = result.trim();
            }
            
            return org.springframework.util.StringUtils.hasText(result) ? result : null;
        } catch (Exception e) {
            log.error("Error applying substring for rule '{}': {}", rule.getName(), e.getMessage());
            return null;
        }
    }
    
    /**
     * Apply COMBINE rule to extract and combine values from multiple XML paths
     */
    private String applyXMLCombineRule(ReferenceRule rule, org.w3c.dom.Element element, XMLFileReader xmlReader) {
        List<String> xmlPaths = rule.getXmlPaths();
        if (xmlPaths == null || xmlPaths.isEmpty()) {
            log.warn("No XML paths specified for CombineRule '{}'", rule.getName());
            return null;
        }

        StringBuilder combined = new StringBuilder();
        String separator = rule.getValueSeparator() != null ? rule.getValueSeparator() : "";

        for (int i = 0; i < xmlPaths.size(); i++) {
            String path = xmlPaths.get(i);
            String value = extractValueFromXMLPath(element, path, xmlReader);
            
            if (org.springframework.util.StringUtils.hasText(value)) {
                if (i > 0 && !separator.isEmpty()) {
                    combined.append(separator);
                }
                combined.append(value.trim());
            }
        }

        String result = combined.toString();
        
        if (rule.getPrefix() != null) {
            result = rule.getPrefix() + result;
        }
        if (rule.getSuffix() != null) {
            result = result + rule.getSuffix();
        }

        return org.springframework.util.StringUtils.hasText(result) ? result : null;
    }
    
    /**
     * Extract value from XML element using path
     */
    private String extractValueFromXMLPath(org.w3c.dom.Element element, String xmlPath, XMLFileReader xmlReader) {
        try {
            // Check if path contains @ for attribute extraction
            if (xmlPath.contains("@")) {
                return xmlReader.extractAttribute(element, xmlPath);
            } else {
                return xmlReader.extractElement(element, xmlPath);
            }
        } catch (Exception e) {
            log.error("Error extracting value from XML path '{}': {}", xmlPath, e.getMessage());
            return null;
        }
    }
}
