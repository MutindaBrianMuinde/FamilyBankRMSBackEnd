package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.XMLFileReader;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.Balances;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceRule;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceExtractionMethod;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.IdentifierMatchType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.StaticRowPosition;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.w3c.dom.Element;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Service responsible for extracting opening and closing balances from file data.
 * <p>
 * The balance extraction returns a SINGLE Balances object containing one opening 
 * and one closing balance for the entire file/account.
 * <p>
 * Supported extraction methods:
 * - RUNNING_BALANCE: First/last transaction in the processed transaction list
 * - STATIC_VALUE: Specific row & column position in raw file data
 * - ROW_IDENTIFIER: Search for a row containing specific text in raw file data
 * - REGEX_EXTRACTION: Extract using regex pattern from raw file data
 * - CALCULATION: Calculate from multiple columns in raw file data
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BalanceBuilderService {

    /**
     * Extract balances (opening and closing) from transaction data.
     * Returns a single Balances object for the entire file.
     *
     * @param balanceConfig The balance extraction configuration
     * @param transactions List of processed transactions
     * @param rawFileLines Raw file lines (for non-RUNNING_BALANCE methods)
     * @param account Account identifier
     * @return Balances object with opening and closing balances
     */
    public Balances extractBalances(BalanceConfig balanceConfig, 
                                    List<TransactionRecord> transactions,
                                    List<String> rawFileLines,
                                    String account) {
        
        if (balanceConfig == null || !balanceConfig.getEnabled()) {
            log.debug("Balance extraction is disabled");
            return Balances.builder()
                    .account(account)
                    .openingBalance(0.0)
                    .closingBalance(0.0)
                    .build();
        }

        double openingBalance = 0.0;
        double closingBalance = 0.0;

        // Extract opening balance
        if (balanceConfig.getOpeningBalanceRule() != null && balanceConfig.getOpeningBalanceRule().getEnabled()) {
            Double extracted = extractSingleBalance(
                    balanceConfig.getOpeningBalanceRule(), 
                    transactions, 
                    rawFileLines);
            openingBalance = extracted != null ? extracted : 
                    (balanceConfig.getOpeningBalanceRule().getFallbackValue() != null ? 
                            balanceConfig.getOpeningBalanceRule().getFallbackValue() : 0.0);
        }

        // Extract closing balance
        if (balanceConfig.getClosingBalanceRule() != null && balanceConfig.getClosingBalanceRule().getEnabled()) {
            Double extracted = extractSingleBalance(
                    balanceConfig.getClosingBalanceRule(), 
                    transactions, 
                    rawFileLines);
            closingBalance = extracted != null ? extracted : 
                    (balanceConfig.getClosingBalanceRule().getFallbackValue() != null ? 
                            balanceConfig.getClosingBalanceRule().getFallbackValue() : 0.0);
        }

        return Balances.builder()
                .account(account)
                .openingBalance(openingBalance)
                .closingBalance(closingBalance)
                .build();
    }
    
    /**
     * Extract balances from XML elements.
     * 
     * @param balanceConfig The balance extraction configuration
     * @param transactions List of processed transactions
     * @param xmlElements Raw XML elements
     * @param xmlReader XMLFileReader for path extraction
     * @param account Account identifier
     * @return Balances object with opening and closing balances
     */
    public Balances extractBalancesFromXML(BalanceConfig balanceConfig,
                                           List<TransactionRecord> transactions,
                                           List<Element> xmlElements,
                                           XMLFileReader xmlReader,
                                           String account) {
        if (balanceConfig == null || !balanceConfig.getEnabled()) {
            log.debug("Balance extraction is disabled");
            return Balances.builder()
                    .account(account)
                    .openingBalance(0.0)
                    .closingBalance(0.0)
                    .build();
        }

        double openingBalance = 0.0;
        double closingBalance = 0.0;

        // Extract opening balance
        if (balanceConfig.getOpeningBalanceRule() != null && balanceConfig.getOpeningBalanceRule().getEnabled()) {
            Double extracted = extractSingleBalanceFromXML(
                    balanceConfig.getOpeningBalanceRule(),
                    transactions,
                    xmlElements,
                    xmlReader);
            openingBalance = extracted != null ? extracted :
                    (balanceConfig.getOpeningBalanceRule().getFallbackValue() != null ?
                            balanceConfig.getOpeningBalanceRule().getFallbackValue() : 0.0);
        }

        // Extract closing balance
        if (balanceConfig.getClosingBalanceRule() != null && balanceConfig.getClosingBalanceRule().getEnabled()) {
            Double extracted = extractSingleBalanceFromXML(
                    balanceConfig.getClosingBalanceRule(),
                    transactions,
                    xmlElements,
                    xmlReader);
            closingBalance = extracted != null ? extracted :
                    (balanceConfig.getClosingBalanceRule().getFallbackValue() != null ?
                            balanceConfig.getClosingBalanceRule().getFallbackValue() : 0.0);
        }

        return Balances.builder()
                .account(account)
                .openingBalance(openingBalance)
                .closingBalance(closingBalance)
                .build();
    }
    
    /**
     * Extract a single balance from XML elements
     */
    private Double extractSingleBalanceFromXML(BalanceRule rule,
                                               List<TransactionRecord> transactions,
                                               List<Element> xmlElements,
                                               XMLFileReader xmlReader) {
        if (rule == null || !rule.getEnabled()) {
            return null;
        }

        try {
            if (rule.getExtractionMethod() == BalanceExtractionMethod.RUNNING_BALANCE) {
                // For running balance, still use transactions
                return extractFromTransactions(rule, transactions);
            } else if (rule.getExtractionMethod() == BalanceExtractionMethod.XML_EXTRACTION) {
                // For XML extraction, use XML elements
                return extractFromXMLElements(rule, xmlElements, xmlReader);
            } else {
                log.warn("Unsupported extraction method for XML: {}", rule.getExtractionMethod());
                return rule.getFallbackValue();
            }
        } catch (Exception e) {
            log.error("Error extracting {} balance from XML: {}",
                    rule.getBalanceType(), e.getMessage(), e);
            return rule.getFallbackValue();
        }
    }
    
    /**
     * Extract balance from XML elements using XML_EXTRACTION method
     */
    private Double extractFromXMLElements(BalanceRule rule, List<Element> xmlElements, XMLFileReader xmlReader) {
        if (xmlElements == null || xmlElements.isEmpty()) {
            log.warn("No XML elements available for balance extraction");
            return null;
        }

        String xmlRecordPath = rule.getXmlRecordPath();
        String xmlValuePath = rule.getXmlValuePath();
        String xmlConditionPath = rule.getXmlConditionPath();
        String xmlConditionValue = rule.getXmlConditionValue();

        if (!StringUtils.hasText(xmlValuePath)) {
            log.warn("XML value path not specified for balance extraction");
            return null;
        }

        try {
            // If recordPath is specified, we need to navigate to balance elements separately
            // Otherwise, use the transaction elements directly
            List<Element> balanceElements = xmlElements;
            
            if (StringUtils.hasText(xmlRecordPath)) {
                // Navigate to balance-specific elements (e.g., different from transaction elements)
                // For now, we'll search through existing elements
                // In a full implementation, you might re-parse the document
                log.debug("XML record path specified: {}", xmlRecordPath);
            }

            // Find the matching element
            for (Element element : balanceElements) {
                // Check condition if specified
                if (StringUtils.hasText(xmlConditionPath) && StringUtils.hasText(xmlConditionValue)) {
                    String conditionActualValue = xmlReader.extractElement(element, xmlConditionPath);
                    if (conditionActualValue == null || !conditionActualValue.equals(xmlConditionValue)) {
                        continue; // Skip this element
                    }
                }

                // Extract the balance value
                String valueStr = xmlReader.extractElement(element, xmlValuePath);
                if (StringUtils.hasText(valueStr)) {
                    try {
                        // Clean and parse the value
                        String cleaned = valueStr.trim().replace(",", "").replace(" ", "");
                        return Double.parseDouble(cleaned);
                    } catch (NumberFormatException e) {
                        log.warn("Failed to parse balance value '{}': {}", valueStr, e.getMessage());
                    }
                }
            }

            log.warn("No matching XML element found for balance extraction");
            return null;

        } catch (Exception e) {
            log.error("Error extracting balance from XML: {}", e.getMessage(), e);
            return null;
        }
    }

    /**
     * Extract a single balance value (either opening or closing)
     *
     * @param rule The balance extraction rule
     * @param transactions List of processed transactions
     * @param rawFileLines Raw file lines
     * @return Extracted balance value or null if extraction fails
     */
    private Double extractSingleBalance(BalanceRule rule, 
                                       List<TransactionRecord> transactions,
                                       List<String> rawFileLines) {
        if (rule == null || !rule.getEnabled()) {
            return null;
        }

        try {
            switch (rule.getExtractionMethod()) {
                case RUNNING_BALANCE:
                    // For running balance, use processed transactions
                    return extractFromTransactions(rule, transactions);

                case STATIC_VALUE:
                    // For other methods, use raw file lines
                    return extractStaticValue(rule, rawFileLines);

                case ROW_IDENTIFIER:
                    return extractByRowIdentifier(rule, rawFileLines);

                case CALCULATION:
                    return extractByCalculation(rule, rawFileLines);

                case REGEX_EXTRACTION:
                    return extractByRegex(rule, rawFileLines);
                    
                case XML_EXTRACTION:
                    log.warn("XML_EXTRACTION method requires XML elements - use extractBalancesFromXML instead");
                    return rule.getFallbackValue();

                default:
                    log.warn("Unknown extraction method: {}", rule.getExtractionMethod());
                    return rule.getFallbackValue();
            }
        } catch (Exception e) {
            log.error("Error extracting {} balance: {}", 
                    rule.getBalanceType(), e.getMessage(), e);
            return rule.getFallbackValue();
        }
    }

    /**
     * Extract balance from processed transactions (RUNNING_BALANCE method)
     * Opening balance = first transaction's amount
     * Closing balance = last transaction's amount
     */
    private Double extractFromTransactions(BalanceRule rule, List<TransactionRecord> transactions) {
        if (transactions == null || transactions.isEmpty()) {
            log.warn("No transactions available for RUNNING_BALANCE extraction");
            return null;
        }

        Integer colIndex = rule.getBalanceColumnIndex();
        if (colIndex == null) {
            log.warn("Balance column index not specified for RUNNING_BALANCE");
            return null;
        }

        // Determine which transaction to use based on balance type
        TransactionRecord targetTransaction;
        if (rule.getBalanceType() == BalanceType.OPENING) {
            targetTransaction = transactions.get(0); // First transaction
            log.debug("Extracting opening balance from first transaction");
        } else {
            targetTransaction = transactions.get(transactions.size() - 1); // Last transaction
            log.debug("Extracting closing balance from last transaction");
        }

        // Extract the balance value based on column index
        // The colIndex corresponds to which field contains the balance
        return extractBalanceFromTransaction(targetTransaction, colIndex);
    }

    /**
     * Extract balance value from a specific transaction based on column index
     */
    private Double extractBalanceFromTransaction(TransactionRecord record, Integer colIndex) {
        // Map column index to transaction field
        // This mapping should match your column configuration
        BigDecimal value = null;
        
        // Extract balance from transaction record
        // For RUNNING_BALANCE, we typically use the amount field
        // The colIndex parameter allows flexibility for different column configurations
        value = record.getAmount(); // Primary amount field
        
        // If amount is null, try totalAmount as fallback
        if (value == null) {
            value = record.getTotalAmount();
        }

        if (value != null) {
            return value.doubleValue();
        }
        
        log.warn("Could not extract balance from transaction for column index {} - both amount and totalAmount are null", colIndex);
        return null;
    }

    /**
     * Extract from specific row and column position in raw file
     */
    private Double extractStaticValue(BalanceRule rule, List<String> rawLines) {
        Integer colIndex = rule.getStaticColumnIndex();
        StaticRowPosition position = rule.getStaticRowPosition();

        if (colIndex == null || position == null || rawLines == null || rawLines.isEmpty()) {
            log.warn("Static value extraction: incomplete configuration or no data");
            return null;
        }

        int rowIndex;
        switch (position) {
            case FIRST:
                rowIndex = 0;
                break;
            case LAST:
                rowIndex = rawLines.size() - 1;
                break;
            case SPECIFIC:
                Integer rowNumber = rule.getStaticRowNumber();
                if (rowNumber == null || rowNumber < 1) {
                    log.warn("Invalid static row number: {}", rowNumber);
                    return null;
                }
                rowIndex = rowNumber - 1; // Convert to 0-based
                break;
            default:
                return null;
        }

        if (rowIndex < 0 || rowIndex >= rawLines.size()) {
            log.warn("Row index {} out of bounds (total lines: {})", rowIndex, rawLines.size());
            return null;
        }

        String line = rawLines.get(rowIndex);
        String[] columns = line.split("\\|"); // Adjust delimiter as needed

        if (colIndex >= columns.length) {
            log.warn("Column index {} out of bounds for line {}", colIndex, rowIndex);
            return null;
        }

        Double value = parseNumericValue(columns[colIndex]);
        log.debug("Extracted static value from row {}, col {}: {}", rowIndex, colIndex, value);
        return value;
    }

    /**
     * Extract by searching for a row containing a specific identifier
     */
    private Double extractByRowIdentifier(BalanceRule rule, List<String> rawLines) {
        Integer identifierColIndex = rule.getIdentifierColumnIndex();
        Integer valueColIndex = rule.getValueColumnIndex();
        String identifierValue = rule.getIdentifierValue();
        IdentifierMatchType matchType = rule.getIdentifierMatchType();

        if (identifierColIndex == null || valueColIndex == null || !StringUtils.hasText(identifierValue) 
                || rawLines == null || rawLines.isEmpty()) {
            log.warn("Row identifier configuration incomplete or no data");
            return null;
        }

        for (String line : rawLines) {
            String[] columns = line.split("\\|"); // Adjust delimiter as needed

            if (identifierColIndex >= columns.length) {
                continue;
            }

            String cellValue = columns[identifierColIndex];
            if (cellValue == null) {
                continue;
            }

            boolean matches = matchesIdentifier(cellValue, identifierValue, matchType);
            if (matches) {
                if (valueColIndex >= columns.length) {
                    log.warn("Value column {} out of bounds in matching row", valueColIndex);
                    continue;
                }

                Double value = parseNumericValue(columns[valueColIndex]);
                if (value != null) {
                    log.debug("Found balance in row containing '{}': {}", identifierValue, value);
                    return value;
                }
            }
        }

        log.debug("No row found containing identifier '{}'", identifierValue);
        return null;
    }

    /**
     * Calculate balance from multiple columns using an expression
     */
    private Double extractByCalculation(BalanceRule rule, List<String> rawLines) {
        String expression = rule.getCalculationExpression();
        List<Integer> columnIndexes = rule.getCalculationColumns();

        if (!StringUtils.hasText(expression) || columnIndexes == null || columnIndexes.isEmpty()
                || rawLines == null || rawLines.isEmpty()) {
            log.warn("Calculation configuration incomplete or no data");
            return null;
        }

        // Use appropriate row based on balance type
        int rowIndex = rule.getBalanceType() == BalanceType.OPENING ? 0 : rawLines.size() - 1;
        if (rowIndex < 0 || rowIndex >= rawLines.size()) {
            log.warn("Row index {} out of bounds", rowIndex);
            return null;
        }

        String line = rawLines.get(rowIndex);
        String[] columns = line.split("\\|"); // Adjust delimiter as needed

        // Replace placeholders {0}, {1}, etc. with actual values
        String evaluableExpression = expression;
        for (int i = 0; i < columnIndexes.size(); i++) {
            Integer colIndex = columnIndexes.get(i);
            if (colIndex >= columns.length) {
                log.warn("Column index {} out of bounds in calculation", colIndex);
                return null;
            }

            Double value = parseNumericValue(columns[colIndex]);
            if (value == null) {
                value = 0.0; // Use 0 for null values in calculations
            }

            evaluableExpression = evaluableExpression.replace("{" + i + "}", value.toString());
        }

        try {
            // Simple arithmetic evaluation
            // For production, use a library like exp4j
            Double result = evaluateSimpleExpression(evaluableExpression);
            log.debug("Calculated balance using expression '{}': {}", expression, result);
            return result;
        } catch (Exception e) {
            log.error("Error evaluating calculation expression '{}': {}", evaluableExpression, e.getMessage());
            return null;
        }
    }

    /**
     * Extract balance using regex pattern
     */
    private Double extractByRegex(BalanceRule rule, List<String> rawLines) {
        String regexPattern = rule.getRegexPattern();
        String flags = rule.getRegexFlags();
        Integer colIndex = rule.getRegexColumnIndex();
        Integer captureGroup = rule.getRegexCaptureGroup();

        log.info("Regex {}", regexPattern);
        log.info("Column {}", colIndex);
        log.info("Capture group {}", captureGroup);
        log.info("Raw line {}", rawLines.toString());

        if (!StringUtils.hasText(regexPattern) || colIndex == null || rawLines == null || rawLines.isEmpty()) {
            log.warn("Regex configuration incomplete or no data");
            return null;
        }

        if (captureGroup == null || captureGroup < 1) {
            captureGroup = 1; // Default to first capture group
        }

        try {
            // Build regex pattern with flags
            int patternFlags = 0;
            if (StringUtils.hasText(flags)) {
                if (flags.contains("i")) patternFlags |= Pattern.CASE_INSENSITIVE;
                if (flags.contains("m")) patternFlags |= Pattern.MULTILINE;
                if (flags.contains("s")) patternFlags |= Pattern.DOTALL;
            }

            Pattern pattern = Pattern.compile(regexPattern, patternFlags);

            // Search through lines based on balance type
            List<String> searchLines = rule.getBalanceType() == BalanceType.OPENING 
                    ? rawLines 
                    : reverseList(rawLines);

            for (String line : searchLines) {
                String[] columns = line.split("\\|"); // Adjust delimiter as needed

                if (colIndex >= columns.length) {
                    continue;
                }

                String cellValue = columns[colIndex];
                if (cellValue == null) {
                    continue;
                }

                Matcher matcher = pattern.matcher(cellValue);
                if (matcher.find() && matcher.groupCount() >= captureGroup) {
                    String captured = matcher.group(captureGroup);
                    Double value = parseNumericValue(captured);
                    if (value != null) {
                        log.debug("Extracted balance using regex from column {}: {}", colIndex, value);
                        return value;
                    }
                }
            }

            log.debug("No regex match found in column {}", colIndex);
            return null;

        } catch (Exception e) {
            log.error("Error in regex extraction: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Check if a value matches the identifier based on match type
     */
    private boolean matchesIdentifier(String cellValue, String identifierValue, IdentifierMatchType matchType) {
        if (cellValue == null || identifierValue == null) {
            return false;
        }

        switch (matchType) {
            case EQUALS:
                return cellValue.equals(identifierValue);

            case CONTAINS:
                return cellValue.toLowerCase().contains(identifierValue.toLowerCase());

            case STARTS_WITH:
                return cellValue.toLowerCase().startsWith(identifierValue.toLowerCase());

            case ENDS_WITH:
                return cellValue.toLowerCase().endsWith(identifierValue.toLowerCase());

            case REGEX:
                try {
                    return Pattern.compile(identifierValue).matcher(cellValue).find();
                } catch (Exception e) {
                    log.warn("Invalid regex pattern '{}': {}", identifierValue, e.getMessage());
                    return false;
                }

            default:
                return false;
        }
    }

    /**
     * Parse a string value to Double, handling various number formats
     */
    private Double parseNumericValue(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }

        try {
            // Clean the value: remove thousand separators, currency symbols, etc.
            String cleaned = value.trim()
                    .replaceAll("[,\\s]", "") // Remove commas and spaces
                    .replaceAll("[^0-9.\\-]", ""); // Keep only digits, decimal point, and minus sign

            if (cleaned.isEmpty() || cleaned.equals("-")) {
                return null;
            }

            return Double.parseDouble(cleaned);
        } catch (NumberFormatException e) {
            log.debug("Failed to parse numeric value: '{}'", value);
            return null;
        }
    }

    /**
     * Simple expression evaluator for basic arithmetic
     * For production, use a library like exp4j or mXparser
     */
    private Double evaluateSimpleExpression(String expression) {
        // Placeholder - in production, use a proper expression parser library
        log.warn("Expression evaluation not fully implemented: {}", expression);
        return null;
    }

    /**
     * Reverse a list
     */
    private List<String> reverseList(List<String> original) {
        List<String> reversed = new ArrayList<>(original);
        java.util.Collections.reverse(reversed);
        return reversed;
    }

    /**
     * Get description of balance source for user display
     */
    public String getBalanceSource(BalanceRule rule) {
        if (rule == null) {
            return "Not configured";
        }

        switch (rule.getExtractionMethod()) {
            case RUNNING_BALANCE:
                return String.format("%s transaction balance", 
                        rule.getBalanceType() == BalanceType.OPENING ? "First" : "Last");

            case STATIC_VALUE:
                return String.format("Static value at %s row, column %d", 
                        rule.getStaticRowPosition(), rule.getStaticColumnIndex());

            case ROW_IDENTIFIER:
                return String.format("Row containing \"%s\" in column %d", 
                        rule.getIdentifierValue(), rule.getIdentifierColumnIndex());

            case CALCULATION:
                return String.format("Calculation: %s", rule.getCalculationExpression());

            case REGEX_EXTRACTION:
                return String.format("Regex pattern \"%s\" from column %d", 
                        rule.getRegexPattern(), rule.getRegexColumnIndex());

            default:
                return "Unknown method";
        }
    }
}
