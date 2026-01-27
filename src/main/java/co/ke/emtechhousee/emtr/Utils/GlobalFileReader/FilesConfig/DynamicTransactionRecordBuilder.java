package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.GlobalFileReaderUtilities;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;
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

        return record;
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
                return new BigDecimal(value.trim().replace(",", ""));
            } else if (targetType.equals(Long.class)) {
                return Long.parseLong(value.trim().replace(",", ""));
            } else if (targetType.equals(Integer.class)) {
                return Integer.parseInt(value.trim().replace(",", ""));
            } else if (targetType.equals(Double.class)) {
                return Double.parseDouble(value.trim().replace(",", ""));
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
     * Check if field name is a date field that should be standardized
     */
    private boolean isDateFieldName(String fieldName) {
        if (fieldName == null) return false;
        String lower = fieldName.toLowerCase();
        return lower.contains("date") || lower.equals("trandate") || lower.equals("valuedate") || lower.equals("processeddate");
    }

    /**
     * Parse date from user's format and convert to standard yyyy-MM-dd format
     */
    private String parseDateToStandardFormat(String value, String userFormat) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }

        try {
            DateTimeFormatter userFormatter = DateTimeFormatter.ofPattern(userFormat);
            DateTimeFormatter standardFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
            
            // Try parsing with time first (if format includes time)
            if (userFormat.contains("HH") || userFormat.contains("hh")) {
                try {
                    LocalDateTime dateTime = LocalDateTime.parse(value.trim(), userFormatter);
                    return dateTime.toLocalDate().format(standardFormatter);
                } catch (Exception e) {
                    // Fall through to date-only parsing
                }
            }
            
            // Parse as date only
            java.time.LocalDate date = java.time.LocalDate.parse(value.trim(), userFormatter);
            return date.format(standardFormatter);
            
        } catch (Exception e) {
            log.error("Error parsing date '{}' with format '{}': {}. Returning original value.", value, userFormat, e.getMessage());
            // If parsing fails, try common formats as fallback
            String fallback = tryParseDateWithCommonFormats(value.trim());
            return fallback != null ? fallback : value.trim();
        }
    }

    /**
     * Try to parse date with common formats and return yyyy-MM-dd
     */
    private String tryParseDateWithCommonFormats(String value) {
        String[] commonFormats = {
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd",
            "dd/MM/yyyy",
            "MM/dd/yyyy",
            "dd-MM-yyyy",
            "yyyy/MM/dd",
            "dd/MM/yyyy HH:mm:ss",
            "MM/dd/yyyy HH:mm:ss"
        };
        
        DateTimeFormatter standardFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");

        for (String format : commonFormats) {
            try {
                DateTimeFormatter formatter = DateTimeFormatter.ofPattern(format);
                if (format.contains("HH") || format.contains("hh")) {
                    LocalDateTime dateTime = LocalDateTime.parse(value, formatter);
                    return dateTime.toLocalDate().format(standardFormatter);
                } else {
                    java.time.LocalDate date = java.time.LocalDate.parse(value, formatter);
                    return date.format(standardFormatter);
                }
            } catch (Exception e) {
                // Try next format
            }
        }

        log.warn("Could not parse date with any common format: {}", value);
        return null;
    }

    private LocalDateTime parseDateTime(String value, String format) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }

        try {
            if (format != null && !format.trim().isEmpty()) {
                DateTimeFormatter formatter = DateTimeFormatter.ofPattern(format);
                return LocalDateTime.parse(value.trim(), formatter);
            } else {
                // Try common formats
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
            "yyyy-MM-dd",
            "dd/MM/yyyy",
            "MM/dd/yyyy",
            "dd-MM-yyyy",
            "yyyy/MM/dd"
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
                return;
            }

            Field field = TransactionRecord.class.getDeclaredField(resolvedFieldName);
            field.setAccessible(true);
            field.set(record, value);
            
        } catch (NoSuchFieldException e) {
        } catch (IllegalAccessException e) {
        } catch (Exception e) {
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
