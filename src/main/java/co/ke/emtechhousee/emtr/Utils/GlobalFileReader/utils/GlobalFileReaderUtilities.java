package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils;


import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ColumnConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileDateFormatException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.ObjectUtils;

import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class GlobalFileReaderUtilities {

    public String[] resizeArray(String[] oldArray, int newArraySize) {
        if (oldArray.length < newArraySize) {
            String[] newValues = new String[newArraySize];
            System.arraycopy(oldArray, 0, newValues, 0, oldArray.length);
            oldArray = newValues;
        }
        for (int i = 0; i < oldArray.length; i++) {
            if (oldArray[i] == null) {
                oldArray[i] = "";
            }
        }
        return oldArray;
    }

    public String extractByPosition(String line, Integer startPosition, Integer endPosition) {
        if (line == null || startPosition == null || endPosition == null) {
            return null;
        }
        
        if (startPosition < 0 || endPosition <= startPosition) {
            log.warn("Invalid position range: start={}, end={}", startPosition, endPosition);
            return null;
        }
        
        // Handle case where line is shorter than expected
        if (startPosition >= line.length()) {
            log.debug("Start position {} exceeds line length {}", startPosition, line.length());
            return "";
        }
        
        // Adjust end position if it exceeds line length
        int actualEndPos = Math.min(endPosition, line.length());
        
        try {
            String extracted = line.substring(startPosition, actualEndPos);
            return extracted != null ? extracted.trim() : null;
        } catch (Exception e) {
            log.error("Error extracting substring from position {} to {}: {}", 
                     startPosition, actualEndPos, e.getMessage());
            return null;
        }
    }

    public String extractStringValue(String line, String[] values, ColumnConfig columnConfig) {
        if (columnConfig == null) {
            return null;
        }

        // Bridge columns are never extracted directly from this file — the value is
        // resolved later by matching this row against the bridge file via the configured
        // comparison columns, and backfilled onto the record at that point.
        if (columnConfig.isBridgeBased()) {
            return null;
        }

        String extractedValue = null;

        // 1. Extraction Phase
        if (columnConfig.isIndexBased()) {
            extractedValue = getStringValueByIndex(values, columnConfig.getIndex());
        } else if (columnConfig.isPositionBased()) {
            extractedValue = extractByPosition(line, columnConfig.getStartPosition(), columnConfig.getEndPosition());
        }

        if (extractedValue == null || extractedValue.isBlank()) return extractedValue;

        extractedValue = normalizeScientificNotation(extractedValue);

        // 2. Substring Phase (Applies to indexed columns if positions are also defined)
        if (columnConfig.isIndexBased() && columnConfig.isPositionBased()) {
             extractedValue = extractByPosition(extractedValue, columnConfig.getStartPosition(), columnConfig.getEndPosition());
        }

        if (extractedValue == null) return null;

        if (columnConfig.getAdvancedType() == null) return extractedValue;
        if (columnConfig.getAdvancedType().equalsIgnoreCase("start-end")){
            // 3. Formatting/Padding Phase (Using DefaultValue to preserve Format field for actual dates)
            if (columnConfig.getDefaultValue() != null && !columnConfig.getDefaultValue().isBlank()) {
                String paddingInst = columnConfig.getDefaultValue().trim();

                if (paddingInst.startsWith("PREPEND:")) {
                    String prefix = paddingInst.substring(8);
                    extractedValue = prefix + extractedValue;
                    log.debug("After PREPEND: '{}'", extractedValue);
                } else if (paddingInst.startsWith("PADLEFT:")) {
                    // Format e.g., PADLEFT:10:0
                    String[] parts = paddingInst.split(":");
                    if (parts.length == 3) {
                        try {
                            int targetLength = Integer.parseInt(parts[1]);
                            String padChar = parts[2];
                            if (padChar != null && !padChar.isEmpty()) {
                                while (extractedValue.length() < targetLength) {
                                    extractedValue = padChar + extractedValue;
                                }
                            }
                            log.debug("After PADLEFT: '{}'", extractedValue);
                        } catch (NumberFormatException ignored) {}
                    }
                }
            }
        }else if (columnConfig.getAdvancedType().equalsIgnoreCase("regex")){

            String regexPattern = columnConfig.getRegexPattern();
            Integer regexGroup = !ObjectUtils.isEmpty(columnConfig.getRegexGroup()) ? columnConfig.getRegexGroup() : 0;

            Pattern pattern = Pattern.compile(regexPattern, Pattern.CASE_INSENSITIVE);
            Matcher matcher = pattern.matcher(extractedValue);
            if (matcher.find()) {
                extractedValue = matcher.group(regexGroup);
            }else {
                extractedValue = "";
            }
        }
        return extractedValue;
    }

    public BigDecimal extractBigDecimalValue(String line, String[] values, ColumnConfig columnConfig) {
        if (columnConfig == null) {
            return null;
        }
        
        String strValue = extractStringValue(line, values, columnConfig);
        strValue = sanitizeAmountString(strValue);
        
        // Convert to BigDecimal
        if (strValue == null || strValue.isBlank()) {
            return null;
        }
        
        try {
            return new BigDecimal(strValue.trim());
        } catch (NumberFormatException e) {
            log.error("Invalid decimal format for field {}: '{}'", columnConfig.getColName(), strValue);
            throw new FileReaderException("Invalid amount format for field " + columnConfig.getColName() + ": '" + strValue + "'");
        }
    }

    private String sanitizeAmountString(String strValue) {
        if (strValue == null) return null;

        strValue = strValue.trim();
        if (strValue.isEmpty()) return strValue;

        if (strValue.startsWith("(") && strValue.endsWith(")")) {
            strValue = "-" + strValue.substring(1, strValue.length() - 1).trim();
        }

        if (strValue.endsWith("-") && !strValue.startsWith("-")) {
            strValue = "-" + strValue.substring(0, strValue.length() - 1);
        }

        strValue = strValue.replaceAll("[^\\d.+\\-]", "");

        return strValue;
    }

    private String getStringValueByIndex(String[] values, Integer index) {
        if (index == null || index == -1) return null;
        if (index < 0 || index >= values.length) {
            log.error("Invalid string index: {}. Out of bounds. Please ensure you give an index that's within the columns size", index);
            throw new FileReaderException("The file format appears incorrect. Column " + (index + 1) +
                                          " is missing or invalid. Please check that your file has all required columns mapped correctly and try again.");
        }
        String value = values[index];
        return (value != null) ? value.trim() : null;
    }

    /**
     * Only matches strict Excel scientific notation: digits.digitsE+digits or digits.digitsE-digits
     * e.g. "2.60518E+14" → "260518000000000"
     * Does NOT match: "805035884e10", "8050745001sx8eo", hex references, etc.
     */
    private String normalizeScientificNotation(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        // Strict pattern: must have decimal point in mantissa AND explicit +/- sign after E
        if (!value.matches("-?\\d+\\.\\d+[Ee][+\\-]\\d+")) {
            return value;
        }
        try {
            BigDecimal bd = new BigDecimal(value.trim());
            String plain = bd.toPlainString();
            if (plain.endsWith(".0")) {
                plain = plain.substring(0, plain.length() - 2);
            } else if (plain.contains(".")) {
                plain = bd.stripTrailingZeros().toPlainString();
            }
            return plain;
        } catch (NumberFormatException e) {
            return value;
        }
    }
}
