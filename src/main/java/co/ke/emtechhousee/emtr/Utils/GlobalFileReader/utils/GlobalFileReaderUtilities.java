package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils;


import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ColumnConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileDateFormatException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;

@Slf4j
@Service
@RequiredArgsConstructor
public class GlobalFileReaderUtilities {

    /**
     * Format Transaction File date Value and transaction Dates, format yyyy-MM-dd
     *
     * @return Date
     */
    public Date formatTransactionDate(String dateStr, String dateFormat) {
        SimpleDateFormat inputSdf = new SimpleDateFormat(dateFormat);
        SimpleDateFormat outputSdf = new SimpleDateFormat("yyyy-MM-dd");

        Date date = null;
        try {
            date = inputSdf.parse(dateStr);
            String formatedDateString = outputSdf.format(date);
            return outputSdf.parse(formatedDateString);
        } catch (ParseException ex) {
            log.error("Corrupted or Invalid transaction date {}", dateStr);
            throw new FileDateFormatException("Corrupted or Invalid transaction date ");
        }
    }

    /**
     * Change array size i.e. number of columns. Maintain that they are equal throughout
     *
     * @return String[] size
     */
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
    
    /**
     * Extract value from a line using position-based extraction (startPos, endPos)
     * 
     * @param line The full line string
     * @param startPosition Start position (0-based, inclusive)
     * @param endPosition End position (0-based, exclusive)
     * @return Extracted and trimmed substring, or null if positions are invalid
     */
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
    
    /**
     * Extract String value using ColumnConfig (supports both index and position-based)
     * 
     * @param line The full line string (for position-based extraction)
     * @param values The split values array (for index-based extraction)
     * @param columnConfig The column configuration
     * @return Extracted string value
     */
    public String extractStringValue(String line, String[] values, ColumnConfig columnConfig) {
        if (columnConfig == null) {
            return null;
        }
        
        // Position-based extraction
        if (columnConfig.isPositionBased()) {
            return extractByPosition(line, columnConfig.getStartPosition(), columnConfig.getEndPosition());
        }
        
        // Index-based extraction (legacy/default)
        if (columnConfig.isIndexBased()) {
            return getStringValueByIndex(values, columnConfig.getIndex());
        }
        
        log.warn("ColumnConfig for {} has neither valid index nor position", columnConfig.getName());
        return null;
    }
    
    /**
     * Extract BigDecimal value using ColumnConfig (supports both index and position-based)
     * 
     * @param line The full line string (for position-based extraction)
     * @param values The split values array (for index-based extraction)
     * @param columnConfig The column configuration
     * @return Extracted BigDecimal value
     */
    public BigDecimal extractBigDecimalValue(String line, String[] values, ColumnConfig columnConfig) {
        if (columnConfig == null) {
            return null;
        }
        
        String strValue;
        
        // Position-based extraction
        if (columnConfig.isPositionBased()) {
            strValue = extractByPosition(line, columnConfig.getStartPosition(), columnConfig.getEndPosition());
        }
        // Index-based extraction
        else if (columnConfig.isIndexBased()) {
            strValue = getStringValueByIndex(values, columnConfig.getIndex());
        } else {
            log.warn("ColumnConfig for {} has neither valid index nor position", columnConfig.getName());
            return null;
        }
        
        // Convert to BigDecimal
        if (strValue == null || strValue.isBlank()) {
            return BigDecimal.ZERO;
        }
        
        try {
            return new BigDecimal(strValue.trim());
        } catch (NumberFormatException e) {
            log.error("Invalid decimal format for field {}: '{}'", columnConfig.getName(), strValue);
            throw new FileReaderException("Invalid amount format for field " + columnConfig.getName() + ": '" + strValue + "'");
        }
    }
    
    /**
     * Extract value from array by index (legacy method, kept for compatibility)
     */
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
}
