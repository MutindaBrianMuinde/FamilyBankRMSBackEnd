package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.GlobalFileReaderUtilities;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class DynamicTransactionRecordBuilder {

    private final GlobalFileReaderUtilities fileReaderUtilities;
    private final DynamicColumnMapper columnMapper;


    public TransactionRecord buildFromColumnConfigs(String line, String[] values, ReconTypeFileInfo fileInfo) {
        TransactionRecord record = new TransactionRecord();
        
        if (fileInfo.getColumnConfigs() == null || fileInfo.getColumnConfigs().isEmpty()) {
            log.warn("No columnConfigs found, cannot build TransactionRecord dynamically");
            return record;
        }

        // Iterate through all configured columns and populate TransactionRecord
        for (Map.Entry<String, ColumnConfig> entry : fileInfo.getColumnConfigs().entrySet()) {
            String fieldName = entry.getKey();
            ColumnConfig config = entry.getValue();
            
            try {
                // Extract value from line
                Object value = extractAndConvertValue(line, values, config, fileInfo);

                // Set value in TransactionRecord using reflection
                setFieldValue(record, fieldName, value);
            } catch (Exception e) {
                log.error("Error populating field '{}': {}", fieldName, e.getMessage());
                // Continue with other fields
            }
        }

        // Bridge columns extract null above (populated later by matching against the bridge
        // file); once every mapped column is set, capture this row's join-key value from the
        // configured comparison column so the later match has something to key on.
        for (ColumnConfig config : fileInfo.getColumnConfigs().values()) {
            if (config.isBridgeBased() && config.getComparisonSourceColumnName() != null) {
                String joinKeyValue = getFieldValueAsString(record, config.getComparisonSourceColumnName());
                if (joinKeyValue != null) {
                    record.setBridgeJoinKeyValue(joinKeyValue);
                    break;
                }
            }
        }

        return record;
    }

    /** Expose column-name alias resolution for callers that read fields off other record types. */
    public String resolveColumnName(String colName) {
        return columnMapper.resolveColumnName(colName);
    }

    /**
     * Reads the value a configured column left on the parsed record, rendered as a
     * matching-friendly string (BigDecimals lose trailing zeros so both files agree).
     */
    public String getFieldValueAsString(TransactionRecord record, String colName) {
        if (record == null || colName == null || colName.isBlank()) {
            return null;
        }
        String resolvedFieldName = columnMapper.resolveColumnName(colName);
        if (resolvedFieldName == null) {
            log.debug("getFieldValueAsString: could not resolve column name '{}'", colName);
            return null;
        }
        try {
            Field field = TransactionRecord.class.getDeclaredField(resolvedFieldName);
            field.setAccessible(true);
            Object value = field.get(record);
            if (value == null) {
                return null;
            }
            if (value instanceof BigDecimal decimal) {
                return decimal.stripTrailingZeros().toPlainString();
            }
            String str = value.toString().trim();
            return str.isEmpty() ? null : str;
        } catch (NoSuchFieldException e) {
            log.debug("getFieldValueAsString: field '{}' not found on TransactionRecord", resolvedFieldName);
            return null;
        } catch (Exception e) {
            log.warn("getFieldValueAsString: failed reading column '{}': {}", colName, e.getMessage());
            return null;
        }
    }

    private Object extractAndConvertValue(String line, String[] values, ColumnConfig config, ReconTypeFileInfo fileInfo) {
        // Determine the target type based on column metadata
        String fieldName = config.getColName();
        DynamicColumnMapper.ColumnMetadata metadata = columnMapper.getColumnMetadata(fieldName);
        
        if (metadata == null) {
            return null;
        }

        Class<?> targetType = metadata.getFieldType();

        // Extract raw string value
        String rawValue = fileReaderUtilities.extractStringValue(line, values, config);
        
        if (rawValue == null || rawValue.trim().isEmpty()) {
            return getDefaultValueForType(targetType);
        }

        // Convert to target type
        return convertToType(rawValue, targetType, config);
    }

    private Object convertToType(String value, Class<?> targetType, ColumnConfig config) {
        if (value == null || value.trim().isEmpty()) {
            return getDefaultValueForType(targetType);
        }

        try {
            if (targetType.equals(String.class)) {
                // Special handling for date fields - parse and convert to yyyy-MM-dd
                if (isDateFieldName(config.getColName()) && config.getFormat() != null && !config.getFormat().isEmpty()) {
                    return parseDateToStandardFormat(value.trim(), config.getFormat());
                }
                return value.trim();
            } else if (targetType.equals(BigDecimal.class)) {
                BigDecimal decimal = parseDecimal(value);
                return decimal != null ? decimal : getDefaultValueForType(targetType);
            } else if (targetType.equals(Long.class)) {
                BigDecimal decimal = parseDecimal(value);
                return decimal != null ? decimal.longValue() : getDefaultValueForType(targetType);
            } else if (targetType.equals(Integer.class)) {
                BigDecimal decimal = parseDecimal(value);
                return decimal != null ? decimal.intValue() : getDefaultValueForType(targetType);
            } else if (targetType.equals(Double.class)) {
                BigDecimal decimal = parseDecimal(value);
                return decimal != null ? decimal.doubleValue() : getDefaultValueForType(targetType);
            } else if (targetType.equals(Boolean.class)) {
                return Boolean.parseBoolean(value.trim());
            } else if (targetType.equals(LocalDateTime.class)) {
                return parseDateTime(value.trim(), config.getFormat());
            } else if (targetType.equals(Date.class)) {
                // Convert to LocalDateTime first, then to Date if needed
                LocalDateTime ldt = parseDateTime(value.trim(), config.getFormat());
                return ldt != null ? java.sql.Timestamp.valueOf(ldt) : null;
            } else {
                log.warn("Unsupported type conversion: {} for value: {}", targetType.getSimpleName(), value);
                return value.trim();
            }
        } catch (Exception e) {
            log.error("Error converting value '{}' to type {}: {}", value, targetType.getSimpleName(), e.getMessage());
            return getDefaultValueForType(targetType);
        }
    }

    /**
     * Printed money to a decimal: "KES 2,000", "$5.00", "(1,234.00)", "1,234.00 CR",
     * "1.55726E+12". The AI read copies values exactly as printed, so the currency prefix,
     * thousands separators, brackets (credit notation) and CR/DR markers must be handled here.
     * Returns null when the cell holds no number (headers, statuses) — the caller then uses the
     * type default, same as before.
     */
    private static final java.util.regex.Pattern NUMERIC_P = java.util.regex.Pattern.compile(
            "[-+]?\\d+(?:\\.\\d+)?(?:[eE][-+]?\\d+)?");

    private static BigDecimal parseDecimal(String value) {
        if (value == null) return null;
        String v = value.replace('\u00A0', ' ').trim();
        if (v.isEmpty()) return null;
        boolean negative = false;
        if (v.startsWith("(") && v.endsWith(")")) {
            negative = true;
            v = v.substring(1, v.length() - 1);
        }
        String upper = v.trim().toUpperCase(Locale.ROOT);
        if (upper.endsWith("DR") || upper.endsWith("DB") || upper.endsWith("DT")) negative = !negative;
        v = v.replaceAll("[\\s,'\\u2019]", "");
        java.util.regex.Matcher m = NUMERIC_P.matcher(v);
        if (!m.find()) return null;
        try {
            BigDecimal decimal = new BigDecimal(m.group());
            return negative ? decimal.negate() : decimal;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Check if field name is a date field that should be standardized
     */
    private boolean isDateFieldName(String fieldName) {
        if (fieldName == null) return false;
        String lower = fieldName.toLowerCase();
        return lower.contains("date") || lower.equals("trandate") || lower.equals("valuedate") || lower.equals("processeddate");
    }

    /**
     * Parse date from user's format and convert to Date object
     * Uses ONLY the configured format - no fallback
     */
    private String parseDateToStandardFormat(String value, String userFormat) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }

        if (userFormat == null || userFormat.trim().isEmpty()) {
            log.error("No date format configured for value: {}. Cannot parse date without format.", value);
            return value.trim();
        }

        try {

            SimpleDateFormat inputSdf = new SimpleDateFormat(userFormat);
            SimpleDateFormat outputSdf = new SimpleDateFormat("yyyy-MM-dd");

            return outputSdf.format(inputSdf.parse(value));

        } catch (Exception e) {
//            log.error("Failed to parse date '{}' with configured format '{}': {}. Returning null.",
//                     value, userFormat, e.getMessage());
            return value.trim();
        }
    }

    private LocalDateTime parseDateTime(String value, String format) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }

        try {
            if (format != null && !format.trim().isEmpty()) {
                DateTimeFormatter formatter = new DateTimeFormatterBuilder()
                        .parseCaseInsensitive()
                        .appendPattern(format)
                        .toFormatter(Locale.ENGLISH);
                return LocalDateTime.parse(value.trim(), formatter);
            } else {
                return tryCommonDateFormats(value.trim());
            }
        } catch (Exception e) {
            log.warn("Error parsing date '{}' with format '{}': {}", value, format, e.getMessage());
            return null;
        }
    }

    private LocalDateTime tryCommonDateFormats(String value) {
        String[] commonFormats = {
                "yyyy-MM-dd HH:mm:ss",
                "dd-MMM-yy hh.mm.ss.SSSSSSSSS a",
                "yyyy-MM-dd",
                "dd/MM/yyyy",
                "MM/dd/yyyy",
                "dd-MM-yyyy",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd HH:mm:ss.SSS",
                "yyyy-MM-dd HH:mm:ss.SSSSSS",
                "yyyy-MM-dd HH:mm:ss.SSSSSSSSS",
                "dd/MM/yyyy HH:mm:ss",
                "dd/MM/yyyy HH:mm",
                "dd/MM/yyyy",
                "dd-MM-yyyy HH:mm:ss",
                "dd-MM-yyyy",
                "MM/dd/yyyy HH:mm:ss",
                "MM/dd/yyyy",
                "yyyyMMddHHmmss",
                "yyyyMMdd",
                "yyyy/MM/dd",
        };

        for (String format : commonFormats) {
            try {
                DateTimeFormatter formatter = DateTimeFormatter.ofPattern(format);
                return LocalDateTime.parse(value, formatter);
            } catch (Exception e) {
                // Try next format
            }
        }

        log.warn("Could not parse date with any common format: {}", value);
        return null;
    }

    /**
     * Get default value for a given type
     */
    private Object getDefaultValueForType(Class<?> type) {
        if (type.equals(String.class)) {
            return null;
        } else if (type.equals(BigDecimal.class)) {
            return BigDecimal.ZERO;
        } else if (type.equals(Long.class)) {
            return 0L;
        } else if (type.equals(Integer.class)) {
            return 0;
        } else if (type.equals(Double.class)) {
            return 0.0;
        } else if (type.equals(Boolean.class)) {
            return false;
        } else if (type.equals(LocalDateTime.class) || type.equals(Date.class)) {
            return null;
        } else {
            return null;
        }
    }

    private void setFieldValue(TransactionRecord record, String fieldName, Object value) {
        try {
            // Resolve field name (handles aliases)
            String resolvedFieldName = columnMapper.resolveColumnName(fieldName);
            if (resolvedFieldName == null) {
//                log.debug("setFieldValue: could not resolve field name '{}' — skipping", fieldName);
                return;
            }

            Field field = TransactionRecord.class.getDeclaredField(resolvedFieldName);
            field.setAccessible(true);
            field.set(record, value);

        } catch (NoSuchFieldException e) {
//            log.debug("setFieldValue: field '{}' not found on TransactionRecord", fieldName);
        } catch (IllegalAccessException e) {
//            log.debug("setFieldValue: cannot access field '{}'", fieldName);
        } catch (Exception e) {
            log.error("setFieldValue: unexpected error setting field '{}': {}", fieldName, e.getMessage());
        }
    }

    /**
     * Set a specific field value directly (for special cases like tranType, rrn, etc.)
     */
    public void setSpecificField(TransactionRecord record, String fieldName, Object value) {
        setFieldValue(record, fieldName, value);
    }

    /**
     * Build TransactionRecord with overrides for special fields (tranType, rrn, amount)
     * This allows the dynamic builder to handle most fields while specific extraction
     * logic handles complex fields like tranType
     */
    public TransactionRecord buildWithOverrides(String line, String[] values, ReconTypeFileInfo fileInfo,
                                                Map<String, Object> overrides) {
        TransactionRecord record = buildFromColumnConfigs(line, values, fileInfo);
        
        // Apply overrides
        if (overrides != null) {
            overrides.forEach((fieldName, value) -> setFieldValue(record, fieldName, value));
        }
        
        return record;
    }
}
