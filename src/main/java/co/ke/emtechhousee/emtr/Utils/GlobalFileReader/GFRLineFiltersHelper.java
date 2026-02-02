package co.ke.emtechhousee.emtr.Utils.GlobalFileReader;


import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.LineFilterRuleInfo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class GFRLineFiltersHelper {

    /**
     * NEW: Apply multiple line filters in priority order
     */
    public List<String> applyMultipleFilters(List<String> lines, List<LineFilterRuleInfo> filterRules) {
        if (lines == null || lines.isEmpty()) {
            return new ArrayList<>();
        }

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
     * Apply a single filter rule based on type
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
                return applyRegexFilter(lines, value, rule.getRegexFlags(), true);

            case "not_matches":
                return applyRegexFilter(lines, value, rule.getRegexFlags(), false);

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
     * Apply regex filter with optional flags
     */
    private List<String> applyRegexFilter(List<String> lines, String pattern, String flags, boolean shouldMatch) {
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
