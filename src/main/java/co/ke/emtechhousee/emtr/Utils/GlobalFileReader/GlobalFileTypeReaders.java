package co.ke.emtechhousee.emtr.Utils.GlobalFileReader;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ColumnConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.DynamicTransactionRecordBuilder;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.LineFilterRuleInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.FileReadResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services.RRNBuilderService;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.GlobalFileReaderUtilities;
import com.opencsv.CSVReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.util.ObjectUtils;

import java.io.*;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class GlobalFileTypeReaders {

    private final GlobalFileReaderUtilities fileReaderUtilities;
    private final RRNBuilderService rrnBuilderService;
    private final XMLFileReader xmlFileReader;
    private final DynamicTransactionRecordBuilder dynamicRecordBuilder;


    public List<TransactionRecord> processedTXTTransactionsFile(ReconTypeFileInfo fileInfo, File file) throws IOException {
        FileReadResult result = processedTXTTransactionsFileWithRawLines(fileInfo, file);
        return result.getTransactions();
    }

    public FileReadResult processedTXTTransactionsFileWithRawLines(ReconTypeFileInfo fileInfo, File file) throws IOException {
        List<TransactionRecord> transactionRecordList = new ArrayList<>();

        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            List<String> allLines = reader.lines().toList();

            List<String> filteredLines = applyLineFilter(allLines, fileInfo);

            // Process filtered lines
            for (String line : filteredLines) {
                transactionRecordList.add(extractFileData(fileInfo, line));
            }

            return FileReadResult.builder()
                    .transactions(transactionRecordList)
                    .rawFileLines(allLines)  // Return ALL lines for balance extraction
                    .build();
        }
    }


    public List<TransactionRecord> processedXLSXTransactionsFile(ReconTypeFileInfo fileInfo, File file) {
        FileReadResult result = processedXLSXTransactionsFileWithRawLines(fileInfo, file);
        return result.getTransactions();
    }

    public FileReadResult processedXLSXTransactionsFileWithRawLines(ReconTypeFileInfo fileInfo, File file) {

        List<TransactionRecord> transactionRecordList = new ArrayList<>();

        try (Workbook workbook = WorkbookFactory.create(new FileInputStream(file))) {
            Sheet sheet = workbook.getSheetAt(fileInfo.getSheetIndex());

            List<String> allLinesAsStrings = new ArrayList<>();
            for (Row row : sheet) {
                allLinesAsStrings.add(convertExcelRowToString(row, fileInfo.getDelimiter()));
            }

            List<String> filteredLines = applyLineFilter(allLinesAsStrings, fileInfo);

            for (String line : filteredLines) {
                transactionRecordList.add(extractFileData(fileInfo, line));
            }

            return FileReadResult.builder()
                    .transactions(transactionRecordList)
                    .rawFileLines(allLinesAsStrings)  // Return ALL lines for balance extraction
                    .build();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public List<TransactionRecord> processedCSVFinacleFile(ReconTypeFileInfo fileInfo, File file) {
        FileReadResult result = processedCSVFinacleFileWithRawLines(fileInfo, file);
        return result.getTransactions();
    }

    public FileReadResult processedCSVFinacleFileWithRawLines(ReconTypeFileInfo fileInfo, File file) {

        List<TransactionRecord> transactionRecordList = new ArrayList<>();

        try (CSVReader csvReader = new CSVReader(new FileReader(file))) {
            List<String[]> allLines = csvReader.readAll();

            List<String> allLinesAsStrings = allLines.stream()
                    .map(row -> convertRowToString(row, fileInfo.getDelimiter()))
                    .collect(Collectors.toList());

            List<String> filteredLines = applyLineFilter(allLinesAsStrings, fileInfo);

            for (String line : filteredLines) {
                transactionRecordList.add(extractFileData(fileInfo, line));
            }

            return FileReadResult.builder()
                    .transactions(transactionRecordList)
                    .rawFileLines(allLinesAsStrings)  // Return ALL lines for balance extraction
                    .build();

        } catch (Exception e) {
            e.printStackTrace();
            throw new FileReaderException(e.getLocalizedMessage());
        }
    }

    private TransactionRecord extractXLSXFileData(ReconTypeFileInfo fileInfo, Row record) {
        try {
            String customerAccount = getCellValue(record, fileInfo.getAccountNumberIdx());
            String tranId = getCellValue(record, fileInfo.getTranIdIdx());
            String tranDate = extractDateValueLegacy(getCellValue(record, fileInfo.getTranDateIdx()), fileInfo.getTranDateFormat());
            String valueDate = extractDateValueLegacy(getCellValue(record, fileInfo.getValueDateIdx()), fileInfo.getValueDateFormat());
            String tranStatus = getCellValue(record, fileInfo.getTranStatusIdx());
            String branchCode = getCellValue(record, fileInfo.getBranchIdx());
            String accountCurrency = getCellValue(record, fileInfo.getAccountCurrencyIdx());
            String refCurrency = getCellValue(record, fileInfo.getRefCurrencyIdx());
            String amount = getCellValue(record, fileInfo.getTranAmountIdx());
            String tranRemarks = getCellValue(record, fileInfo.getTranRemarksIdx());
            String exchangeRate = getCellValue(record, fileInfo.getRateIdx());

            String solid = getCellValue(record, fileInfo.getSolIdIdx());
            String tranParticular = getCellValue(record, fileInfo.getTranParticularIdx());
            String transactionCurrency = getCellValue(record, fileInfo.getTransactionCurrencyIdx());
            String refNum = getCellValue(record, fileInfo.getRefNumIdx());
            String tranType = getCellValue(record, fileInfo.getTranTypeIdx());
            String invoiceId = getCellValue(record, fileInfo.getInvoiceIdIdx());
            String consumerId = getCellValue(record, fileInfo.getConsumerIdIdx());
            String tranEventCode = getCellValue(record, fileInfo.getTranEventCodeIdx());
            String paymentTrackingId = getCellValue(record, fileInfo.getPaymentTrackingIdIdx());
            String channel = getCellValue(record, fileInfo.getChannelIdx());

            return TransactionRecord.builder()
                    .tranAmount(toBigDecimal(amount))
                    .branch(branchCode)
                    .customerAccount(customerAccount)
                    .accountCurrency(accountCurrency)
                    .refCurrency(refCurrency)
                    .tranRemarks(tranRemarks)
                    .tranId(tranId)
                    .rate(toBigDecimal(exchangeRate))
                    .tranStatus(tranStatus)
                    .tranDate(tranDate)
                    .valueDate(valueDate)
                    .solId(solid)
                    .tranParticular(tranParticular)
                    .tranEventCode(tranEventCode)
                    .paymentTrackingId(paymentTrackingId)
                    .channel(channel)
                    .transactionCurrency(transactionCurrency)
                    .refNum(refNum)
                    .tranType(tranType)
                    .invoiceId(invoiceId)
                    .consumerId(consumerId)
                    .build();

        } catch (Exception e) {
            log.error("Error extracting XLSX file data", e);
            throw new FileReaderException(
                    "Something went wrong while reading transaction files. Please try again. " +
                    "If issue persists contact system admin for assistance"
            );
        }
    }

    /**
     * Process XML transaction file
     */
    public List<TransactionRecord> processedXMLTransactionsFile(ReconTypeFileInfo fileInfo, File file) {
        FileReadResult result = processedXMLTransactionsFileWithRawElements(fileInfo, file);
        return result.getTransactions();
    }

    /**
     * Process XML transaction file and return both transactions and raw XML elements
     */
    public FileReadResult processedXMLTransactionsFileWithRawElements(ReconTypeFileInfo fileInfo, File file) {
        return xmlFileReader.processXMLTransactionFile(fileInfo, file);
    }

    /**
     * Apply configured line filters to the lines
     */
    private List<String> applyLineFilter(List<String> lines, ReconTypeFileInfo fileInfo) {
        if (fileInfo.getLineFilters() == null || fileInfo.getLineFilters().isEmpty()) {
            log.debug("No line filters configured, returning all lines");
            return lines;
        }
        
        return applyMultipleFilters(lines, fileInfo.getLineFilters());
    }
    
    /**
     * NEW: Apply multiple line filters in priority order
     */
    private List<String> applyMultipleFilters(List<String> lines, List<LineFilterRuleInfo> filterRules) {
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

    private String convertRowToString(String[] row, String delimiter) {
        StringBuilder record = new StringBuilder();
        for (String value : row) {
            record.append(value).append(delimiter);
        }
        return record.toString();
    }

    private String convertExcelRowToString(Row row, String delimiter) {
        if (row == null) return "";

        StringBuilder record = new StringBuilder();
        int lastCell = row.getLastCellNum();

        for (int i = 0; i < lastCell; i++) {
            Cell cell = row.getCell(i);
            String cellValue = (cell != null) ? cell.toString().trim() : "";
            record.append(cellValue).append(delimiter);
        }

        return record.toString();
    }

    private TransactionRecord extractFileData(ReconTypeFileInfo fileInfo, String line) {
        // NEW DYNAMIC APPROACH: Use DynamicTransactionRecordBuilder for flexible field population
        if (fileInfo.getColumnConfigs() != null && !fileInfo.getColumnConfigs().isEmpty()) {
            return extractFileDataDynamic(fileInfo, line);
        }

        // LEGACY: Fall back to old manual extraction
        return extractFileDataLegacy(fileInfo, line);
    }

    /**
     * DYNAMIC: Extract file data using reflection-based dynamic builder
     * This is the new preferred method - automatically handles all TransactionRecord fields
     * No need to manually update this method when adding new columns to TransactionRecord
     */
    private TransactionRecord extractFileDataDynamic(ReconTypeFileInfo fileInfo, String line) {
        // For column-based parsing, split the line
        String[] values = null;
        if (fileInfo.isColumnBasedParsing()) {
            String[] resValues = line.split(fileInfo.getDelimiter());
            values = fileReaderUtilities.resizeArray(resValues, fileInfo.getTotalColumns());
        }

        // Build base record using dynamic builder (handles most fields automatically)
        TransactionRecord record = dynamicRecordBuilder.buildFromColumnConfigs(line, values, fileInfo);

        // Handle special fields that require custom extraction logic
        // Amount extraction (supports split_columns format)
        BigDecimal amount = extractAmountWithColumnConfig(line, values, fileInfo, fileInfo.getColumnConfigs());
        dynamicRecordBuilder.setSpecificField(record, "tranAmount", amount);

        // Transaction type extraction (supports multiple identification methods)
        String tranType = extractUsingTrantypeIdentification(line, values, fileInfo, fileInfo.getColumnConfigs());
        dynamicRecordBuilder.setSpecificField(record, "tranType", tranType);

        // RRN extraction (uses reference pipeline)
        String rrn = extractRRN(fileInfo, values, line);
        dynamicRecordBuilder.setSpecificField(record, "rrn", rrn);

        return record;
    }

    /**
     * LEGACY: Extraction method that supports ColumnConfig-based extraction
     * @deprecated Use extractFileDataDynamic for new implementations
     */
    @Deprecated
    private TransactionRecord extractFileDataWithColumnConfig(ReconTypeFileInfo fileInfo, String line) {
        Map<String, ColumnConfig> columnConfigs = fileInfo.getColumnConfigs();

        // For column-based parsing, split the line
        String[] values = null;
        if (fileInfo.isColumnBasedParsing()) {
            String[] resValues = line.split(fileInfo.getDelimiter());
            values = fileReaderUtilities.resizeArray(resValues, fileInfo.getTotalColumns());
        }

        // Extract amount and tranType separately - centralized transaction type extraction
        BigDecimal amount = extractAmountWithColumnConfig(line, values, fileInfo, columnConfigs);
        String tranType = extractUsingTrantypeIdentification(line, values, fileInfo, columnConfigs);

        // Extract RRN using the configured reference pipeline
        String rrn = extractRRN(fileInfo, values, line);

        return TransactionRecord.builder()
                .rrn(rrn)
                .solId(extractValue(line, values, columnConfigs.get("solId")))
                .customerAccount(extractValue(line, values, columnConfigs.get("customerAccount")))
                .tranId(extractValue(line, values, columnConfigs.get("tranId")))
                .tranDate(extractDateValue(line, values, columnConfigs.get("tranDate")))
                .valueDate(extractDateValue(line, values, columnConfigs.get("valueDate")))
                .tranParticular(extractValue(line, values, columnConfigs.get("tranParticular")))
                .transactionCurrency(extractValue(line, values, columnConfigs.get("transactionCurrency")))
                .accountCurrency(extractValue(line, values, columnConfigs.get("accountCurrency")))
                .refNum(extractValue(line, values, columnConfigs.get("refNum")))
                .tranRemarks(extractValue(line, values, columnConfigs.get("tranRemarks")))
                .tranAmount(amount)
                .tranType(tranType)
                .invoiceId(extractValue(line, values, columnConfigs.get("invoiceId")))
                .consumerId(extractValue(line, values, columnConfigs.get("consumerId")))
                .tranEventCode(extractValue(line, values, columnConfigs.get("tranEventCode")))
                .paymentTrackingId(extractValue(line, values, columnConfigs.get("paymentTrackingId")))
                .channel(extractValue(line, values, columnConfigs.get("channel")))
                .rate(extractBigDecimalValue(line, values, columnConfigs.get("rate")))
                .refCurrency(extractValue(line, values, columnConfigs.get("refCurrency")))
                .branch(extractValue(line, values, columnConfigs.get("branchCode")))
                .tranStatus(extractValue(line, values, columnConfigs.get("tranStatus")))
                .build();
    }

    /**
     * LEGACY: Extraction method for index-based configs
     * @deprecated Use extractFileDataDynamic for new implementations
     */
    @Deprecated
    private TransactionRecord extractFileDataLegacy(ReconTypeFileInfo fileInfo, String line) {
        String[] resValues = line.split(fileInfo.getDelimiter());
        String[] values = fileReaderUtilities.resizeArray(resValues, fileInfo.getTotalColumns());

        BigDecimal amount = extractAmount(values, fileInfo);
        String tranType = extractUsingTrantypeIdentification(line, values, fileInfo, null);

        // Extract RRN using the configured reference pipeline
        String rrn = extractRRN(fileInfo, values, line);

        return TransactionRecord.builder()
                .rrn(rrn)
                .solId(getStringValue(values, fileInfo.getSolIdIdx()))
                .customerAccount(getStringValue(values, fileInfo.getAccountNumberIdx()))
                .tranId(getStringValue(values, fileInfo.getTranIdIdx()))
                .tranDate(extractDateValueLegacy(getStringValue(values, fileInfo.getTranDateIdx()), fileInfo.getTranDateFormat()))
                .valueDate(extractDateValueLegacy(getStringValue(values, fileInfo.getValueDateIdx()), fileInfo.getValueDateFormat()))
                .tranParticular(getStringValue(values, fileInfo.getTranParticularIdx()))
                .transactionCurrency(getStringValue(values, fileInfo.getTransactionCurrencyIdx()))
                .accountCurrency(getStringValue(values, fileInfo.getAccountCurrencyIdx()))
                .refNum(getStringValue(values, fileInfo.getRefNumIdx()))
                .tranRemarks(getStringValue(values, fileInfo.getTranRemarksIdx()))
                .tranAmount(amount)
                .tranType(tranType)
                .invoiceId(getStringValue(values, fileInfo.getInvoiceIdIdx()))
                .consumerId(getStringValue(values, fileInfo.getConsumerIdIdx()))
                .tranEventCode(getStringValue(values, fileInfo.getTranEventCodeIdx()))
                .paymentTrackingId(getStringValue(values, fileInfo.getPaymentTrackingIdIdx()))
                .channel(getStringValue(values, fileInfo.getChannelIdx()))
                .rate(getBigDecimalValue(values, fileInfo.getRateIdx()))
                .refCurrency(getStringValue(values, fileInfo.getRefCurrencyIdx()))
                .branch(getStringValue(values, fileInfo.getBranchIdx()))
                .tranStatus(getStringValue(values, fileInfo.getTranStatusIdx()))
                .build();
    }

    /**
     * Extract string value using ColumnConfig (supports both index and position-based)
     */
    private String extractValue(String line, String[] values, ColumnConfig columnConfig) {
        if (columnConfig == null) {
            return null;
        }
        return fileReaderUtilities.extractStringValue(line, values, columnConfig);
    }

    /**
     * Extract BigDecimal value using ColumnConfig (supports both index and position-based)
     */
    private BigDecimal extractBigDecimalValue(String line, String[] values, ColumnConfig columnConfig) {
        if (columnConfig == null) {
            return null;
        }
        return fileReaderUtilities.extractBigDecimalValue(line, values, columnConfig);
    }

    /**
     * Extract and standardize date value to yyyy-MM-dd format
     * Uses the date format from ColumnConfig to parse, then converts to standard format
     */
    private String extractDateValue(String line, String[] values, ColumnConfig columnConfig) {
        if (columnConfig == null) {
            return null;
        }
        
        String rawValue = fileReaderUtilities.extractStringValue(line, values, columnConfig);
        if (rawValue == null || rawValue.trim().isEmpty()) {
            return null;
        }
        
        return standardizeDateFormat(rawValue.trim(), columnConfig.getFormat());
    }

    /**
     * Extract and standardize date from legacy index-based extraction
     * Tries to parse with common formats and convert to yyyy-MM-dd
     */
    private String extractDateValueLegacy(String rawValue, String format) {
        if (rawValue == null || rawValue.trim().isEmpty()) {
            return null;
        }
        return standardizeDateFormat(rawValue.trim(), format);
    }

    /**
     * Standardize date format to yyyy-MM-dd using ONLY the configured format
     */
    private String standardizeDateFormat(String value, String userFormat) {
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
            log.error("Failed to parse date '{}' with configured format '{}': {}. Returning original value.", 
                     value, userFormat, e.getMessage());
            return value.trim();
        }
    }

    /**
     * Extract amount with ColumnConfig support (supports both index and position-based)
     * Only returns the amount - transaction type extraction is handled separately
     */
    private BigDecimal extractAmountWithColumnConfig(String line, String[] values,
                                                     ReconTypeFileInfo fileInfo,
                                                     Map<String, ColumnConfig> columnConfigs) {
        if (fileInfo.isColumnBasedParsing()) {
            switch (fileInfo.getAmountFormat()) {
                case "split_columns":
                    BigDecimal debit = extractBigDecimalValue(line, values, columnConfigs.get("debitAmount"));
                    BigDecimal credit = extractBigDecimalValue(line, values, columnConfigs.get("creditAmount"));

                    if (!ObjectUtils.isEmpty(debit) && debit.compareTo(BigDecimal.ZERO) > 0) return debit;
                    if (!ObjectUtils.isEmpty(credit) && credit.compareTo(BigDecimal.ZERO) > 0) return credit;

                    return BigDecimal.ZERO;

                case "single_column":
                    // Use columnConfigs for dynamic extraction
                    if (columnConfigs != null && columnConfigs.containsKey("tranAmount")) {
                        BigDecimal tranAmount = extractBigDecimalValue(line, values, columnConfigs.get("tranAmount"));
                        return tranAmount != null ? tranAmount : BigDecimal.ZERO;
                    }
                    // If no columnConfigs, return zero (shouldn't happen with proper config)
                    log.warn("No tranAmount in columnConfigs for single_column amount format");
                    return BigDecimal.ZERO;

                default:
                    throw new FileReaderException("Invalid amount format: " + fileInfo.getAmountFormat());
            }
        } else if (fileInfo.isPositionBasedParsing()) {
            return fileReaderUtilities.extractBigDecimalValue(line, values, columnConfigs.get("tranAmount"));
        }
        throw new FileReaderException("Could not extract amount from transaction records. Please check on your (Parsing method and Amount Structure) configurations and try again");
    }

    /**
     * Extract transaction type using dynamic identification rules based on configuration
     * Supports both column-based and position-based (fixed-width) extraction
     * Handles: amount_columns, column, contains, starts_with, ends_with, regex
     * This is the centralized method for ALL transaction type extraction
     */
    private String extractUsingTrantypeIdentification(String line, String[] values, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        String trantypeIdentifier = fileInfo.getTrantypeIdentifier();

        switch (trantypeIdentifier.toLowerCase().trim()) {
            case "amount_columns":
                return extractTranTypeFromAmountColumns(line, values, fileInfo, columnConfigs);

            case "column":
                return extractTranTypeFromColumn(line, values, fileInfo, columnConfigs);

            case "contains":
                return extractTranTypeUsingContains(line, values, fileInfo, columnConfigs);

            case "starts_with":
                return extractTranTypeUsingStartsWith(line, values, fileInfo, columnConfigs);

            case "ends_with":
                return extractTranTypeUsingEndsWith(line, values, fileInfo, columnConfigs);

            case "regex":
                return extractTranTypeUsingRegex(line, values, fileInfo, columnConfigs);

            default:
                log.warn("Unknown trantype identifier: {}. Falling back to legacy extraction.", trantypeIdentifier);
                throw new RuntimeException("Unknown trantype identifier: " + trantypeIdentifier);
        }
    }

    /**
     * Extract transaction type based on amount columns (debit/credit)
     * Supports both column-based and position-based extraction
     */
    private String extractTranTypeFromAmountColumns(String line, String[] values, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        BigDecimal debitAmount = null;
        BigDecimal creditAmount = null;

        // Use ColumnConfigs if available (supports both column and position-based)
        if (columnConfigs != null) {
            if (columnConfigs.containsKey("debitAmount")) {
                debitAmount = extractBigDecimalValue(line, values, columnConfigs.get("debitAmount"));
            }
            if (columnConfigs.containsKey("creditAmount")) {
                creditAmount = extractBigDecimalValue(line, values, columnConfigs.get("creditAmount"));
            }
        }

        if (debitAmount != null && debitAmount.compareTo(BigDecimal.ZERO) > 0) {
            return "D";
        } else if (creditAmount != null && creditAmount.compareTo(BigDecimal.ZERO) > 0) {
            return "C";
        }

        return "N/A";
    }

    /**
     * Extract transaction type directly from specified column
     * Supports both column-based and position-based extraction
     */
    private String extractTranTypeFromColumn(String line, String[] values, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        String colName = fileInfo.getTrantypeColName();
        String parsingMethod = fileInfo.getParsingMethod();

        if (!ObjectUtils.isEmpty(parsingMethod)) {
            if (parsingMethod.trim().equalsIgnoreCase("delimited")) {
                // Use columnConfigs for extraction
                String tranType = null;
                if (columnConfigs != null && columnConfigs.containsKey(colName)) {
                    tranType = extractValue(line, values, columnConfigs.get(colName));
                } else if (columnConfigs != null && columnConfigs.containsKey("tranType")) {
                    tranType = extractValue(line, values, columnConfigs.get("tranType"));
                }
                
                if (tranType != null && !ObjectUtils.isEmpty(fileInfo.getCreditIdentifier()) && !ObjectUtils.isEmpty(fileInfo.getDebitIdentifier())) {
                    return !ObjectUtils.isEmpty(fileInfo.getCreditIdentifier()) && fileInfo.getCreditIdentifier().equalsIgnoreCase(tranType) ? "C" :
                            !ObjectUtils.isEmpty(fileInfo.getDebitIdentifier()) && fileInfo.getDebitIdentifier().equalsIgnoreCase(tranType) ? "D" : "N/A";
                }
            }
            if (parsingMethod.trim().equalsIgnoreCase("fixed_width")) {
                if (columnConfigs != null && columnConfigs.containsKey(colName)) {
                    String tranType = extractValue(line, values, columnConfigs.get(colName));
                    if (!ObjectUtils.isEmpty(fileInfo.getCreditIdentifier()) && !ObjectUtils.isEmpty(fileInfo.getDebitIdentifier())) {
                        return !ObjectUtils.isEmpty(fileInfo.getCreditIdentifier()) && fileInfo.getCreditIdentifier().equalsIgnoreCase(tranType) ? "C" :
                                !ObjectUtils.isEmpty(fileInfo.getDebitIdentifier()) && fileInfo.getDebitIdentifier().equalsIgnoreCase(tranType) ? "D" : "N/A";
                    }
                }
            }
        }
        return "N/A";
    }

    /**
     * Extract transaction type using contains pattern matching
     * Supports both column-based and position-based extraction
     */
    private String extractTranTypeUsingContains(String line, String[] values, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        String searchValue = fileInfo.getTrantypeIdentifierValue();
        String colName = fileInfo.getTrantypeColName();

        if (searchValue == null || searchValue.trim().isEmpty()) {
            return "N/A";
        }

        String cellValue = getColumnValue(line, values, colName, fileInfo, columnConfigs);
        if (cellValue != null && cellValue.toLowerCase().contains(searchValue.toLowerCase())) {
            return fileInfo.getDebitIdentifier() != null ? fileInfo.getDebitIdentifier() : "D";
        } else {
            return fileInfo.getCreditIdentifier() != null ? fileInfo.getCreditIdentifier() : "C";
        }
    }

    /**
     * Extract transaction type using starts_with pattern matching
     * Supports both column-based and position-based extraction
     */
    private String extractTranTypeUsingStartsWith(String line, String[] values, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        String debitSearchValue = fileInfo.getDebitIdentifier();
        String creditSearchValue = fileInfo.getCreditIdentifier();
        return !ObjectUtils.isEmpty(debitSearchValue) && line.toLowerCase().startsWith(debitSearchValue.toLowerCase()) ? "D" :
                !ObjectUtils.isEmpty(creditSearchValue) && line.toLowerCase().startsWith(creditSearchValue.toLowerCase()) ? "C" : "N/A";
    }

    /**
     * Extract transaction type using ends_with pattern matching
     * Supports both column-based and position-based extraction
     */
    private String extractTranTypeUsingEndsWith(String line, String[] values, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        String searchValue = fileInfo.getTrantypeIdentifierValue();
        String colName = fileInfo.getTrantypeColName();

        if (searchValue == null || searchValue.trim().isEmpty()) {
            return "N/A";
        }

        String cellValue = getColumnValue(line, values, colName, fileInfo, columnConfigs);
        if (cellValue != null && cellValue.toLowerCase().endsWith(searchValue.toLowerCase())) {
            return fileInfo.getDebitIdentifier() != null ? fileInfo.getDebitIdentifier() : "D";
        } else {
            return fileInfo.getCreditIdentifier() != null ? fileInfo.getCreditIdentifier() : "C";
        }
    }

    /**
     * Extract transaction type using regex pattern matching
     * Supports both column-based and position-based extraction
     */
    private String extractTranTypeUsingRegex(String line, String[] values, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        String regexPattern = fileInfo.getTrantypeIdentifierValue();
        String colName = fileInfo.getTrantypeColName();

        if (regexPattern == null || regexPattern.trim().isEmpty()) {
            return "N/A";
        }

        try {
            Pattern pattern = Pattern.compile(regexPattern, Pattern.CASE_INSENSITIVE);
            String cellValue = getColumnValue(line, values, colName, fileInfo, columnConfigs);

            if (cellValue != null && pattern.matcher(cellValue).find()) {
                return fileInfo.getDebitIdentifier() != null ? fileInfo.getDebitIdentifier() : "D";
            } else {
                return fileInfo.getCreditIdentifier() != null ? fileInfo.getCreditIdentifier() : "C";
            }
        } catch (Exception e) {
            log.error("Invalid regex pattern: {}", regexPattern, e);
            return "N/A";
        }
    }

    /**
     * Helper method to get column value by name with fallback options
     * Supports both column-based and position-based (fixed-width) extraction
     */
    private String getColumnValue(String line, String[] values, String colName, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        if (colName == null || colName.trim().isEmpty()) {
            // Fallback: check common transaction-related columns
            String[] fallbackColumns = {"tranParticular", "tranRemarks", "description", "narrative"};
            for (String fallbackCol : fallbackColumns) {
                // Try columnConfigs first (supports both column and position-based)
                if (columnConfigs != null && columnConfigs.containsKey(fallbackCol)) {
                    return extractValue(line, values, columnConfigs.get(fallbackCol));
                }
                // Try fileInfo columnConfigs
                if (fileInfo.getColumnConfigs() != null && fileInfo.getColumnConfigs().containsKey(fallbackCol)) {
                    ColumnConfig config = fileInfo.getColumnConfigs().get(fallbackCol);
                    return fileReaderUtilities.extractStringValue(line, values, config);
                }
            }
            return null;
        }

        // Try to get value from specified column name using columnConfigs (supports both column and position-based)
        if (columnConfigs != null && columnConfigs.containsKey(colName)) {
            return extractValue(line, values, columnConfigs.get(colName));
        }

        // Try fileInfo columnConfigs
        if (fileInfo.getColumnConfigs() != null && fileInfo.getColumnConfigs().containsKey(colName)) {
            ColumnConfig columnConfig = fileInfo.getColumnConfigs().get(colName);
            return fileReaderUtilities.extractStringValue(line, values, columnConfig);
        }

        // Fallback to legacy fields based on column name
        switch (colName.toLowerCase()) {
            case "tranparticular":
            case "particular":
                return getStringValue(values, fileInfo.getTranParticularIdx());
            case "tranremarks":
            case "remarks":
                return getStringValue(values, fileInfo.getTranRemarksIdx());
            case "description":
            case "narrative":
                return getStringValue(values, fileInfo.getTranParticularIdx()); // Fallback to particular
            default:
                return null;
        }
    }

    private BigDecimal extractAmount(String[] values, ReconTypeFileInfo fileInfo) {
        switch (fileInfo.getAmountFormat()) {
            case "split_columns":
                BigDecimal debit = getBigDecimalValue(values, fileInfo.getDebitAmountIdx());
                BigDecimal credit = getBigDecimalValue(values, fileInfo.getCreditAmountIdx());

                if (!ObjectUtils.isEmpty(debit) && debit.compareTo(BigDecimal.ZERO) > 0) return debit;
                if (!ObjectUtils.isEmpty(credit) && credit.compareTo(BigDecimal.ZERO) > 0) return credit;

                return BigDecimal.ZERO;

            case "single_column":
                return getBigDecimalValue(values, fileInfo.getTranAmountIdx());
            default:
                throw new FileReaderException("Invalid amount format");
        }
    }

    private String getStringValue(String[] values, Integer index) {
        if (index == null || index == -1) return null;
        if (index < 0 || index >= values.length) {
            log.error("Invalid string index: {}. Out of bounds. Please ensure you give an index that's within the columns size", index);
            throw new FileReaderException("The file format appears incorrect. Column " + (index + 1) +
                                          " is missing or invalid. Please check that your file has all required columns mapped correctly and try again.");
        }
        String value = values[index];
        return (value != null) ? value.trim() : null;
    }

    private BigDecimal getBigDecimalValue(String[] values, Integer index) {
        if (index == null || index == -1) return null;
        if (index < 0 || index >= values.length) {
            throw new FileReaderException("Invalid amount index: " + index + ". Out of bounds. Please ensure you give an index that's within the columns size");
        }
        String value = values[index];
        if (value == null || value.isBlank()) return BigDecimal.ZERO;

        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            throw new FileReaderException("Invalid amount format at index " + index + ": '" + value + "'");
        }
    }

    private String getCellValue(Row row, int index) {
        if (index < 0 || row == null) return "";
        Cell cell = row.getCell(index);
        return (cell != null) ? cell.toString().trim() : "";
    }

    private BigDecimal toBigDecimal(String value) {
        if (value == null || value.isBlank()) return BigDecimal.ZERO;
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    /**
     * Extract RRN (Reference Number) from transaction data using the configured pipeline.
     * This method delegates to the RRNBuilderService to apply extraction rules.
     *
     * @param fileInfo Configuration containing the reference pipeline
     * @param values   The parsed transaction row values
     * @param line
     * @return The extracted RRN, or null if extraction fails or no pipeline configured
     */
    private String extractRRN(ReconTypeFileInfo fileInfo, String[] values, String line) {
        if (fileInfo.getReferencePipeline() == null) {
            log.debug("No RRN extraction pipeline configured for this file type");
            return null;
        }

        try {
             String extractedRRN = rrnBuilderService.extractRRN(fileInfo.getReferencePipeline(), values, line);
            return extractedRRN;
        } catch (Exception e) {
            log.error("Error extracting RRN from transaction row: {}", e.getMessage(), e);
             return fileInfo.getReferencePipeline().getGlobalFallback();
        }
    }


}
