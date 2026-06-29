package co.ke.emtechhousee.emtr.Utils.GlobalFileReader;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ColumnConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.DynamicTransactionRecordBuilder;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.FileReadResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services.RRNBuilderService;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.FileTypeReaderUtils;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.GlobalFileReaderUtilities;
import com.opencsv.CSVReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FileUtils;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.util.IOUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.ObjectUtils;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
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
    private final GFRLineFiltersHelper gfrLineFiltersHelper;
    private final FileTypeReaderUtils fileTypeReaderUtils;

    // DataFormatter to handle cell formatting without exponential notation
    private static final DataFormatter dataFormatter = new DataFormatter();


    public List<TransactionRecord> processedTXTTransactionsFile(ReconTypeFileInfo fileInfo, File file) throws IOException {
        FileReadResult result = processedTXTTransactionsFileWithRawLines(fileInfo, file);
        return result.getTransactions();
    }

    public FileReadResult processedTXTTransactionsFileWithRawLines(ReconTypeFileInfo fileInfo, File file) throws IOException {
        List<TransactionRecord> transactionRecordList = new ArrayList<>();

        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            List<String> allLines = reader.lines()
                    .map(this::sanitizeLine)
                    .toList();

            // Extract file-level values once before filtering
            Map<String, String> fileValues = extractFileValues(allLines, fileInfo);

            List<String> filteredLines = applyLineFilter(allLines, fileInfo);

            for (String line : filteredLines) {
                transactionRecordList.add(extractFileData(fileInfo, line));
            }

            // Stamp file-level values onto every transaction (FIXED_POSITION + IDENTIFIER_ANCHORED GLOBAL)
            injectFileValues(transactionRecordList, fileValues);
            // IDENTIFIER_ANCHORED BLOCK_SCOPED — must run after transaction list is built
            applyBlockScopedBindings(allLines, transactionRecordList, fileInfo);

            return FileReadResult.builder()
                    .transactions(transactionRecordList)
                    .rawFileLines(allLines)
                    .build();
        }
    }


    public List<TransactionRecord> processedXLSXTransactionsFile(ReconTypeFileInfo fileInfo, File file) {
        FileReadResult result = processedXLSXTransactionsFileWithRawLines(fileInfo, file);
        return result.getTransactions();
    }

    public FileReadResult processedXLSXTransactionsFileWithRawLines(ReconTypeFileInfo fileInfo, File file) {

        List<TransactionRecord> transactionRecordList = new ArrayList<>();
        IOUtils.setByteArrayMaxOverride(1073741824);

        try (Workbook workbook = WorkbookFactory.create(new FileInputStream(file))) {
            Sheet sheet = workbook.getSheetAt(fileInfo.getSheetIndex());

            List<String> allLinesAsStrings = new ArrayList<>();
            for (Row row : sheet) {
                allLinesAsStrings.add(convertExcelRowToString(row, fileInfo.getDelimiter()));
            }

            // Extract file-level values once before filtering
            Map<String, String> fileValues = extractFileValues(allLinesAsStrings, fileInfo);

            List<String> filteredLines = applyLineFilter(allLinesAsStrings, fileInfo);

            for (String line : filteredLines) {
                transactionRecordList.add(extractFileData(fileInfo, line));
            }

            // Stamp file-level values (FIXED_POSITION + IDENTIFIER_ANCHORED GLOBAL)
            injectFileValues(transactionRecordList, fileValues);
            applyBlockScopedBindings(allLinesAsStrings, transactionRecordList, fileInfo);

            return FileReadResult.builder()
                    .transactions(transactionRecordList)
                    .rawFileLines(allLinesAsStrings)
                    .build();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Reads multiple sheets from an Excel file, merging all transactions and raw lines.
     * Each TransactionRecord is tagged with the sheet index it came from via {@code sourceSheet}.
     * Falls back to single-sheet behaviour if {@code dataSheetIndexes} is null or empty.
     */
    public FileReadResult processedXLSXMultiSheetTransactionsFileWithRawLines(ReconTypeFileInfo fileInfo, File file) {
        List<TransactionRecord> transactionRecordList = new ArrayList<>();
        List<String> allRawLines = new ArrayList<>();

        IOUtils.setByteArrayMaxOverride(1073741824);

        List<Integer> sheetIndexes = (fileInfo.getDataSheetIndexes() != null && !fileInfo.getDataSheetIndexes().isEmpty())
                ? fileInfo.getDataSheetIndexes()
                : List.of(fileInfo.getSheetIndex());

        try (Workbook workbook = WorkbookFactory.create(new FileInputStream(file))) {
            for (Integer sheetIdx : sheetIndexes) {
                Sheet sheet = workbook.getSheetAt(sheetIdx);
                List<String> sheetLines = new ArrayList<>();
                for (Row row : sheet) {
                    sheetLines.add(convertExcelRowToString(row, fileInfo.getDelimiter()));
                }
                allRawLines.addAll(sheetLines);

                // Extract file-level values once per sheet (uses raw lines from this sheet)
                Map<String, String> fileValues = extractFileValues(sheetLines, fileInfo);

                List<String> filteredLines = applyLineFilter(sheetLines, fileInfo);
                for (String line : filteredLines) {
                    TransactionRecord record = extractFileData(fileInfo, line);
                    record.setSourceSheet("Sheet" + sheetIdx);
                    transactionRecordList.add(record);
                }

                int fromIdx = transactionRecordList.size() - filteredLines.size();
                injectFileValues(transactionRecordList.subList(Math.max(0, fromIdx), transactionRecordList.size()), fileValues);
                applyBlockScopedBindings(sheetLines, transactionRecordList.subList(Math.max(0, fromIdx), transactionRecordList.size()), fileInfo);
                injectFileValues(transactionRecordList.subList(Math.max(0, fromIdx), transactionRecordList.size()), fileValues);
            }
            return FileReadResult.builder()
                    .transactions(transactionRecordList)
                    .rawFileLines(allRawLines)
                    .build();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Reads a single Excel sheet as raw delimiter-separated lines.
     * Used for extracting balance information from a dedicated balance sheet.
     */
    public List<String> readExcelSheetAsRawLines(File file, int sheetIndex, String delimiter) {
        IOUtils.setByteArrayMaxOverride(1073741824);
        try (Workbook workbook = WorkbookFactory.create(new FileInputStream(file))) {
            int totalSheets = workbook.getNumberOfSheets();
            if (sheetIndex < 0 || sheetIndex >= totalSheets) {
                String sheetNames = buildSheetNameList(workbook);
                throw new FileReaderException(String.format(
                        "Balance sheet index %d is out of bounds — '%s' has %d sheet(s) (valid indices: 0 to %d). " +
                        "Available sheets: [%s]. Please update the balance sheet index in your configuration.",
                        sheetIndex, file.getName(), totalSheets, totalSheets - 1, sheetNames));
            }
            Sheet sheet = workbook.getSheetAt(sheetIndex);
            List<String> lines = new ArrayList<>();
            for (Row row : sheet) {
                lines.add(convertExcelRowToString(row, delimiter));
            }
            log.info("Read {} raw lines from balance sheet index {} ('{}') in file {}",
                    lines.size(), sheetIndex, sheet.getSheetName(), file.getName());
            return lines;
        } catch (FileReaderException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error reading Excel sheet {} from file {}: {}", sheetIndex, file.getName(), e.getMessage(), e);
            throw new FileReaderException("Failed to read Excel sheet " + sheetIndex + " from '" + file.getName() + "': " + e.getMessage());
        }
    }

    private String buildSheetNameList(Workbook workbook) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(i).append("='").append(workbook.getSheetName(i)).append("'");
        }
        return sb.toString();
    }

    public List<TransactionRecord> processedCSVFinacleFile(ReconTypeFileInfo fileInfo, File file) {
        FileReadResult result = processedCSVFinacleFileWithRawLines(fileInfo, file);
        return result.getTransactions();
    }

    public FileReadResult processedCSVFinacleFileWithRawLines(ReconTypeFileInfo fileInfo, File file) {
        List<Charset> charsetPriority = Arrays.asList(
                StandardCharsets.UTF_8, StandardCharsets.ISO_8859_1, Charset.forName("windows-1252"), StandardCharsets.US_ASCII
        );

        Charset bestCharset = null;
        List<String[]> bestAllLines = null;
        int bestScore = -1;

        for (Charset charset : charsetPriority) {
            try {
                List<String[]> linesArray = fileTypeReaderUtils.readCsvWithCharset(file, charset);
                List<String> linesAsString = fileTypeReaderUtils.convertToStringLines(linesArray, fileInfo.getDelimiter());

                int score = fileTypeReaderUtils.evaluateDataQuality(linesAsString);

                if (score > bestScore) {
                    bestScore = score;
                    bestCharset = charset;
                    bestAllLines = linesArray;
                }

            } catch (Exception e) {
                System.err.println("Failed trying charset " + charset + ": " + e.getMessage());
            }
        }

        if (bestCharset == null || bestAllLines == null) {
            throw new FileReaderException("Could not successfully read the file with any charset");
        }

        List<TransactionRecord> transactionRecordList = new ArrayList<>();
        List<String> allLinesAsStrings = fileTypeReaderUtils.convertToStringLines(bestAllLines, fileInfo.getDelimiter());

        // Extract file-level values once from raw lines before filtering
        Map<String, String> fileValues = extractFileValues(allLinesAsStrings, fileInfo);

        List<String> filteredLines = applyLineFilter(allLinesAsStrings, fileInfo);

        for (String line : filteredLines) {
            transactionRecordList.add(extractFileData(fileInfo, line));
        }

        // Stamp file-level values onto every transaction
        injectFileValues(transactionRecordList, fileValues);
        applyBlockScopedBindings(allLinesAsStrings, transactionRecordList, fileInfo);

        return FileReadResult.builder()
                .transactions(transactionRecordList)
                .rawFileLines(allLinesAsStrings)
                .build();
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
     * Apply configured line filters to the lines with delimiter support for column-based filtering
     */
    private List<String> applyLineFilter(List<String> lines, ReconTypeFileInfo fileInfo) {
        if (fileInfo.getLineFilters() == null || fileInfo.getLineFilters().isEmpty()) {
            log.debug("No line filters configured, returning all lines");
            return lines;
        }

        // Get delimiter for column-based filtering
        String delimiter = fileInfo.getDelimiter() != null ? fileInfo.getDelimiter() : "~|~";
        
        return gfrLineFiltersHelper.applyMultipleFilters(lines, fileInfo.getLineFilters(), delimiter);
    }

    private String convertRowToString(String[] row, String delimiter) {
        String result = String.join(delimiter, row);
        log.info(result);
        return result;
    }

    private String convertExcelRowToString(Row row, String delimiter) {
        if (row == null) return "";

        StringBuilder record = new StringBuilder();
        int lastCell = row.getLastCellNum();

        for (int i = 0; i < lastCell; i++) {
            Cell cell = row.getCell(i);
            String cellValue = (cell != null) ? getCellValueAsPlainString(cell) : "";
            // Strip encoding artifacts that may be present in Excel string cells
            cellValue = sanitizeLine(cellValue);
            record.append(cellValue).append(delimiter);
        }

        return record.toString();
    }

    /**
     * Escape special regex characters in delimiter for use in String.split()
     * Handles special characters like: | . * + ? ^ $ { } ( ) [ ] \
     */
    private String escapeDelimiterForRegex(String delimiter) {
        if (delimiter == null) {
            return null;
        }
        // Pattern.quote() escapes all special regex characters
        return Pattern.quote(delimiter);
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
            String[] resValues = line.split(escapeDelimiterForRegex(fileInfo.getDelimiter()));
            values = fileReaderUtilities.resizeArray(resValues, fileInfo.getTotalColumns());
        }

        // Build base record using dynamic builder (handles most fields automatically)
        TransactionRecord record = dynamicRecordBuilder.buildFromColumnConfigs(line, values, fileInfo);

        // Extract raw amount (may be negative)
        BigDecimal rawAmount = extractRawAmountWithColumnConfig(line, values, fileInfo, fileInfo.getColumnConfigs());

        // Extract base transaction type (before negative handling)
        String baseTranType = extractBaseTranType(line, values, fileInfo, fileInfo.getColumnConfigs());

        // Apply negative amount handling to determine final tranType and absolute amount
        String finalTranType = applyNegativeAmountHandling(baseTranType, rawAmount, fileInfo);
        BigDecimal finalAmount = rawAmount != null ? rawAmount.abs() : BigDecimal.ZERO;

        dynamicRecordBuilder.setSpecificField(record, "tranAmount", finalAmount);
        dynamicRecordBuilder.setSpecificField(record, "tranType", finalTranType);

        // RRN extraction (uses reference pipeline)
        String rrn = extractRRN(fileInfo, values, line);
        dynamicRecordBuilder.setSpecificField(record, "rrn", rrn);

        // Store the raw source line so transaction filters can access correct columns
//        record.setRawLine(line);

        return record;
    }

    /**
     * LEGACY: Extraction method for index-based configs
     *
     * @deprecated Use extractFileDataDynamic for new implementations
     */
    @Deprecated
    private TransactionRecord extractFileDataLegacy(ReconTypeFileInfo fileInfo, String line) {
        String[] resValues = line.split(escapeDelimiterForRegex(fileInfo.getDelimiter()));
        String[] values = fileReaderUtilities.resizeArray(resValues, fileInfo.getTotalColumns());

        BigDecimal rawAmount = extractAmount(values, fileInfo);
        String baseTranType = extractBaseTranType(line, values, fileInfo, null);
        String tranType = applyNegativeAmountHandling(baseTranType, rawAmount, fileInfo);
        BigDecimal amount = rawAmount != null ? rawAmount.abs() : BigDecimal.ZERO;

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
//                .rawLine(line)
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
     * Parse date string to Date object using configured format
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
            return value.trim();
        }
    }

    /**
     * Extract raw amount with ColumnConfig support (supports both index and position-based).
     * Returns the RAW amount from the file (may be negative). Callers must apply abs() after negative handling.
     */
    private BigDecimal extractRawAmountWithColumnConfig(String line, String[] values,
                                                     ReconTypeFileInfo fileInfo,
                                                     Map<String, ColumnConfig> columnConfigs) {
        if (fileInfo.isColumnBasedParsing()) {
            switch (fileInfo.getAmountFormat()) {
                case "split_columns": {
                    ColumnConfig debitConfig = columnConfigs != null ? columnConfigs.get("debitAmount") : null;
                    ColumnConfig creditConfig = columnConfigs != null ? columnConfigs.get("creditAmount") : null;
                    BigDecimal debit = extractBigDecimalValue(line, values, debitConfig);
                    BigDecimal credit = extractBigDecimalValue(line, values, creditConfig);

                    if (!ObjectUtils.isEmpty(debit) && debit.abs().compareTo(BigDecimal.ZERO) > 0) return debit;
                    if (!ObjectUtils.isEmpty(credit) && credit.abs().compareTo(BigDecimal.ZERO) > 0) return credit;

                    // Fallback: if neither debitAmount nor creditAmount has a mapped column index,
                    // treat as single-column mode using tranAmount column.
                    boolean debitMapped = debitConfig != null && debitConfig.getIndex() != null && debitConfig.getIndex() >= 0;
                    boolean creditMapped = creditConfig != null && creditConfig.getIndex() != null && creditConfig.getIndex() >= 0;
                    if (!debitMapped && !creditMapped && columnConfigs != null && columnConfigs.containsKey("tranAmount")) {
                        log.debug("split_columns: debitAmount/creditAmount colIndex both null — falling back to tranAmount column");
                        BigDecimal tranAmount = extractBigDecimalValue(line, values, columnConfigs.get("tranAmount"));
                        return tranAmount != null ? tranAmount : BigDecimal.ZERO;
                    }

                    return BigDecimal.ZERO;
                }

                case "single_column":
                    if (columnConfigs != null && columnConfigs.containsKey("tranAmount")) {
                        BigDecimal tranAmount = extractBigDecimalValue(line, values, columnConfigs.get("tranAmount"));
                        return tranAmount != null ? tranAmount : BigDecimal.ZERO;
                    }
                    log.warn("No tranAmount in columnConfigs for single_column amount format");
                    return BigDecimal.ZERO;

                default:
                    throw new FileReaderException("Invalid amount format: " + fileInfo.getAmountFormat());
            }
        } else if (fileInfo.isPositionBasedParsing()) {
            if ("split_columns".equals(fileInfo.getAmountFormat())) {
                ColumnConfig debitConfig = columnConfigs != null ? columnConfigs.get("debitAmount") : null;
                ColumnConfig creditConfig = columnConfigs != null ? columnConfigs.get("creditAmount") : null;
                BigDecimal debit = extractBigDecimalValue(line, values, debitConfig);
                BigDecimal credit = extractBigDecimalValue(line, values, creditConfig);

                if (!ObjectUtils.isEmpty(debit) && debit.abs().compareTo(BigDecimal.ZERO) > 0) return debit;
                if (!ObjectUtils.isEmpty(credit) && credit.abs().compareTo(BigDecimal.ZERO) > 0) return credit;

                // Fallback: if neither split column is mapped, fall back to tranAmount column.
                boolean debitMapped = debitConfig != null && debitConfig.getIndex() != null && debitConfig.getIndex() >= 0;
                boolean creditMapped = creditConfig != null && creditConfig.getIndex() != null && creditConfig.getIndex() >= 0;
                if (!debitMapped && !creditMapped && columnConfigs != null && columnConfigs.containsKey("tranAmount")) {
                    log.debug("split_columns (position-based): debitAmount/creditAmount colIndex both null — falling back to tranAmount column");
                    BigDecimal tranAmount = fileReaderUtilities.extractBigDecimalValue(line, values, columnConfigs.get("tranAmount"));
                    return tranAmount != null ? tranAmount : BigDecimal.ZERO;
                }

                return BigDecimal.ZERO;
            } else {
                return fileReaderUtilities.extractBigDecimalValue(line, values, columnConfigs.get("tranAmount"));
            }
        }
        throw new FileReaderException("Could not extract amount from transaction records. Please check on your (Parsing method and Amount Structure) configurations and try again");
    }

    /**
     * Backward-compatible wrapper - calls extractRawAmountWithColumnConfig.
     * @deprecated Use extractRawAmountWithColumnConfig + applyNegativeAmountHandling instead.
     */
    @Deprecated
    private BigDecimal extractAmountWithColumnConfig(String line, String[] values,
                                                     ReconTypeFileInfo fileInfo,
                                                     Map<String, ColumnConfig> columnConfigs) {
        BigDecimal raw = extractRawAmountWithColumnConfig(line, values, fileInfo, columnConfigs);
        return raw != null ? raw.abs() : BigDecimal.ZERO;
    }

    /**
     * Extract base transaction type using dynamic identification rules.
     * Returns the base type BEFORE negative amount handling is applied.
     * Supports array-based identifiers and per-side identification methods.
     *
     * For amount_columns / static_type: delegates directly (unchanged).
     * For identifier-based methods (column, contains, starts_with, ends_with, regex):
     *   - Check debit identifiers using debitIdentifierMethod (fallback: tranTypeIdentifier)
     *   - Check credit identifiers using creditIdentifierMethod (fallback: tranTypeIdentifier)
     *   - If neither matches, apply unmatchedTranType fallback
     */
    private String extractBaseTranType(String line, String[] values, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        String trantypeIdentifier = fileInfo.getTrantypeIdentifier();

        if (trantypeIdentifier == null || trantypeIdentifier.trim().isEmpty()) {
            return "N/A";
        }

        String normalizedIdentifier = trantypeIdentifier.toLowerCase().trim();

        // Non-identifier methods: delegate directly (no per-side logic needed)
        switch (normalizedIdentifier) {
            case "amount_columns":
                return extractTranTypeFromAmountColumns(line, values, fileInfo, columnConfigs);
            case "static_type":
                return extractTranTypeFromStaticType(line, values, fileInfo, columnConfigs);
        }

        // Identifier-based methods: use per-side method dispatch
        String debitMethod = fileInfo.getDebitIdentifierMethod();
        String creditMethod = fileInfo.getCreditIdentifierMethod();

        // Fall back to global tranTypeIdentifier if per-side method not set
        if (debitMethod == null || debitMethod.trim().isEmpty()) {
            debitMethod = normalizedIdentifier;
        }
        if (creditMethod == null || creditMethod.trim().isEmpty()) {
            creditMethod = normalizedIdentifier;
        }

        java.util.List<String> debitIds = getEffectiveDebitIdentifiers(fileInfo);
        java.util.List<String> creditIds = getEffectiveCreditIdentifiers(fileInfo);

        // Check debit identifiers using debit-side method
        if (!debitIds.isEmpty() && matchIdentifiersWithMethod(line, values, fileInfo, columnConfigs, debitIds, debitMethod)) {
            return "D";
        }

        // Check credit identifiers using credit-side method
        if (!creditIds.isEmpty() && matchIdentifiersWithMethod(line, values, fileInfo, columnConfigs, creditIds, creditMethod)) {
            return "C";
        }

        // No match — apply unmatched fallback
        return resolveUnmatchedTranType(fileInfo);
    }

    /**
     * Generic identifier matching using a specified method.
     * Used by extractBaseTranType to check each side (debit/credit) independently.
     *
     * @param identifiers list of identifier strings to check
     * @param method      one of: column, contains, starts_with, ends_with, regex
     * @return true if the line/column value matches any identifier using the specified method
     */
    private boolean matchIdentifiersWithMethod(String line, String[] values, ReconTypeFileInfo fileInfo,
                                               Map<String, ColumnConfig> columnConfigs,
                                               java.util.List<String> identifiers, String method) {
        if (identifiers == null || identifiers.isEmpty()) {
            return false;
        }

        String normalizedMethod = method.toLowerCase().trim();

        switch (normalizedMethod) {
            case "column": {
                // Extract column value and exact-match against identifiers
                String colName = fileInfo.getTrantypeColName();
                String parsingMethod = fileInfo.getParsingMethod();
                if (ObjectUtils.isEmpty(parsingMethod)) return false;

                String tranType = null;
                if (parsingMethod.trim().equalsIgnoreCase("delimited") || parsingMethod.trim().equalsIgnoreCase("fixed_width")) {
                    if (columnConfigs != null && columnConfigs.containsKey(colName)) {
                        tranType = extractValue(line, values, columnConfigs.get(colName));
                    } else if (columnConfigs != null && columnConfigs.containsKey("tranType")) {
                        tranType = extractValue(line, values, columnConfigs.get("tranType"));
                    }
                }
                if (tranType == null || tranType.trim().isEmpty()) return false;
                return matchesAnyIdentifier(tranType.trim(), identifiers);
            }

            case "contains": {
                String cellValue = getColumnValue(line, values, fileInfo.getTrantypeColName(), fileInfo, columnConfigs);
                if (cellValue == null || cellValue.trim().isEmpty()) return false;
                String upper = cellValue.toUpperCase();
                for (String id : identifiers) {
                    if (id != null && upper.contains(id.toUpperCase())) return true;
                }
                return false;
            }

            case "starts_with": {
                String cellValue = getColumnValue(line, values, fileInfo.getTrantypeColName(), fileInfo, columnConfigs);
                String textToCheck = (cellValue != null && !cellValue.trim().isEmpty()) ? cellValue : line;
                if (textToCheck == null || textToCheck.trim().isEmpty()) return false;
                String upper = textToCheck.toUpperCase();
                for (String id : identifiers) {
                    if (id != null && upper.startsWith(id.toUpperCase())) return true;
                }
                return false;
            }

            case "ends_with": {
                String cellValue = getColumnValue(line, values, fileInfo.getTrantypeColName(), fileInfo, columnConfigs);
                if (cellValue == null || cellValue.trim().isEmpty()) return false;
                String upper = cellValue.toUpperCase();
                for (String id : identifiers) {
                    if (id != null && upper.endsWith(id.toUpperCase())) return true;
                }
                return false;
            }

            case "regex": {
                String cellValue = getColumnValue(line, values, fileInfo.getTrantypeColName(), fileInfo, columnConfigs);
                if (cellValue == null || cellValue.trim().isEmpty()) return false;
                try {
                    for (String pattern : identifiers) {
                        if (pattern != null && !pattern.isEmpty()) {
                            if (Pattern.compile(pattern, Pattern.CASE_INSENSITIVE).matcher(cellValue).find()) {
                                return true;
                            }
                        }
                    }
                } catch (Exception e) {
                    log.error("Invalid regex pattern for tranType matching", e);
                }
                return false;
            }

            default:
                log.warn("Unknown identifier method '{}' in per-side matching", method);
                return false;
        }
    }

    /**
     * Backward-compatible wrapper - calls extractBaseTranType.
     * @deprecated Use extractBaseTranType + applyNegativeAmountHandling instead.
     */
    @Deprecated
    private String extractUsingTrantypeIdentification(String line, String[] values, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        return extractBaseTranType(line, values, fileInfo, columnConfigs);
    }

    /**
     * Apply negative amount handling strategy to determine the final transaction type.
     * All amounts are stored as absolute values regardless of strategy.
     *
     * Strategies:
     * - ignore: Sign is irrelevant, use base type as-is
     * - invert_type: Negative amounts flip the transaction type (D↔C)
     * - negatives_as_debit: Any negative amount becomes Debit
     * - negatives_as_credit: Any negative amount becomes Credit
     */
    private String applyNegativeAmountHandling(String baseTranType, BigDecimal rawAmount, ReconTypeFileInfo fileInfo) {
        if (baseTranType == null) {
            return "N/A";
        }

        Boolean hasNeg = fileInfo.getHasNegativeAmounts();
        String handling = fileInfo.getNegativeAmountHandling();

        // If negative handling is not enabled or strategy is 'ignore', return base type
        if (hasNeg == null || !hasNeg || handling == null || "ignore".equalsIgnoreCase(handling)) {
            return baseTranType;
        }

        // Check if the amount is actually negative
        boolean isNegative = rawAmount != null && rawAmount.compareTo(BigDecimal.ZERO) < 0;

        if (!isNegative) {
            // Amount is positive or zero - no adjustment needed
            return baseTranType;
        }

        // Amount IS negative - apply the selected strategy
        switch (handling.toLowerCase()) {
            case "invert_type":
                // Flip D↔C
                if ("D".equalsIgnoreCase(baseTranType)) return "C";
                if ("C".equalsIgnoreCase(baseTranType)) return "D";
                return baseTranType; // N/A or other stays as-is

            case "negatives_as_debit":
                return "D";

            case "negatives_as_credit":
                return "C";

            default:
                log.warn("Unknown negativeAmountHandling '{}', returning base type", handling);
                return baseTranType;
        }
    }

    /**
     * Get effective debit identifiers list. Prefers array-based, falls back to legacy single.
     */
    private java.util.List<String> getEffectiveDebitIdentifiers(ReconTypeFileInfo fileInfo) {
        java.util.List<String> ids = fileInfo.getDebitIdentifiers();
        if (ids != null && !ids.isEmpty()) {
            return ids;
        }
        // Fallback to legacy single identifier
        if (fileInfo.getDebitIdentifier() != null && !fileInfo.getDebitIdentifier().isEmpty()) {
            return java.util.List.of(fileInfo.getDebitIdentifier());
        }
        return java.util.Collections.emptyList();
    }

    /**
     * Get effective credit identifiers list. Prefers array-based, falls back to legacy single.
     */
    private java.util.List<String> getEffectiveCreditIdentifiers(ReconTypeFileInfo fileInfo) {
        java.util.List<String> ids = fileInfo.getCreditIdentifiers();
        if (ids != null && !ids.isEmpty()) {
            return ids;
        }
        // Fallback to legacy single identifier
        if (fileInfo.getCreditIdentifier() != null && !fileInfo.getCreditIdentifier().isEmpty()) {
            return java.util.List.of(fileInfo.getCreditIdentifier());
        }
        return java.util.Collections.emptyList();
    }

    /**
     * Check if a value matches any identifier in the list (case-insensitive exact match).
     */
    private boolean matchesAnyIdentifier(String value, java.util.List<String> identifiers) {
        if (value == null || identifiers == null) return false;
        return identifiers.stream().anyMatch(id -> id != null && id.equalsIgnoreCase(value));
    }

    private String resolveUnmatchedTranType(ReconTypeFileInfo fileInfo) {
        String unmatched = fileInfo.getUnmatchedTranType();
        if (unmatched == null || unmatched.isEmpty()) {
            return "N/A"; // default: unknown
        }
        switch (unmatched.toLowerCase()) {
            case "debit":
                return "D";
            case "credit":
                return "C";
            case "unknown":
            default:
                return "N/A";
        }
    }

    private String extractTranTypeFromAmountColumns(String line, String[] values, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        BigDecimal debitAmount = null;
        BigDecimal creditAmount = null;

        if (columnConfigs != null) {
            if (columnConfigs.containsKey("debitAmount")) {
                debitAmount = extractBigDecimalValue(line, values, columnConfigs.get("debitAmount"));
            }
            if (columnConfigs.containsKey("creditAmount")) {
                creditAmount = extractBigDecimalValue(line, values, columnConfigs.get("creditAmount"));
            }
        }

        // Use absolute comparison — the sign is handled by applyNegativeAmountHandling
        if (debitAmount != null && debitAmount.abs().compareTo(BigDecimal.ZERO) > 0) {
            return "D";
        } else if (creditAmount != null && creditAmount.abs().compareTo(BigDecimal.ZERO) > 0) {
            return "C";
        }

        return "N/A";
    }

    /**
     * Extract transaction type directly from specified column.
     * Now supports array-based identifiers for matching.
     */
    private String extractTranTypeFromColumn(String line, String[] values, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        String colName = fileInfo.getTrantypeColName();
        String parsingMethod = fileInfo.getParsingMethod();

        if (ObjectUtils.isEmpty(parsingMethod)) {
            return "N/A";
        }

        String tranType = null;

        if (parsingMethod.trim().equalsIgnoreCase("delimited") || parsingMethod.trim().equalsIgnoreCase("fixed_width")) {
            if (columnConfigs != null && columnConfigs.containsKey(colName)) {
                tranType = extractValue(line, values, columnConfigs.get(colName));
            } else if (columnConfigs != null && columnConfigs.containsKey("tranType")) {
                tranType = extractValue(line, values, columnConfigs.get("tranType"));
            }
        }

        if (tranType == null || tranType.trim().isEmpty()) {
            return "N/A";
        }

        // Match against array-based identifiers (preferred), falling back to legacy single
        java.util.List<String> debitIds = getEffectiveDebitIdentifiers(fileInfo);
        java.util.List<String> creditIds = getEffectiveCreditIdentifiers(fileInfo);

        if (matchesAnyIdentifier(tranType.trim(), debitIds)) {
            return "D";
        } else if (matchesAnyIdentifier(tranType.trim(), creditIds)) {
            return "C";
        }

        // No identifier matched — apply unmatched fallback
        return resolveUnmatchedTranType(fileInfo);
    }

    private String extractTranTypeFromStaticType(String line, String[] values, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        String searchValue = fileInfo.getStaticTranType();
        if (searchValue == null || searchValue.trim().isEmpty()) {
            return "N/A";
        }
        return searchValue;
    }

    private String extractTranTypeUsingContains(String line, String[] values, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        String colName = fileInfo.getTrantypeColName();
        String cellValue = getColumnValue(line, values, colName, fileInfo, columnConfigs);

        if (cellValue == null || cellValue.trim().isEmpty()) {
            return "N/A";
        }

        String upperCellValue = cellValue.toUpperCase();

        // Check against all debit identifiers
        for (String id : getEffectiveDebitIdentifiers(fileInfo)) {
            if (id != null && upperCellValue.contains(id.toUpperCase())) {
                return "D";
            }
        }
        // Check against all credit identifiers
        for (String id : getEffectiveCreditIdentifiers(fileInfo)) {
            if (id != null && upperCellValue.contains(id.toUpperCase())) {
                return "C";
            }
        }

        // No identifier matched — apply unmatched fallback
        return resolveUnmatchedTranType(fileInfo);
    }

    private String extractTranTypeUsingStartsWith(String line, String[] values, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        String colName = fileInfo.getTrantypeColName();
        String cellValue = getColumnValue(line, values, colName, fileInfo, columnConfigs);
        // Fall back to using the full line if no column specified
        String textToCheck = (cellValue != null && !cellValue.trim().isEmpty()) ? cellValue : line;

        if (textToCheck == null || textToCheck.trim().isEmpty()) {
            return "N/A";
        }

        String upperText = textToCheck.toUpperCase();

        for (String id : getEffectiveDebitIdentifiers(fileInfo)) {
            if (id != null && upperText.startsWith(id.toUpperCase())) {
                return "D";
            }
        }
        for (String id : getEffectiveCreditIdentifiers(fileInfo)) {
            if (id != null && upperText.startsWith(id.toUpperCase())) {
                return "C";
            }
        }

        // No identifier matched — apply unmatched fallback
        return resolveUnmatchedTranType(fileInfo);
    }

    private String extractTranTypeUsingEndsWith(String line, String[] values, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        String colName = fileInfo.getTrantypeColName();
        String cellValue = getColumnValue(line, values, colName, fileInfo, columnConfigs);

        if (cellValue == null || cellValue.trim().isEmpty()) {
            return "N/A";
        }

        String upperCellValue = cellValue.toUpperCase();

        for (String id : getEffectiveDebitIdentifiers(fileInfo)) {
            if (id != null && upperCellValue.endsWith(id.toUpperCase())) {
                return "D";
            }
        }
        for (String id : getEffectiveCreditIdentifiers(fileInfo)) {
            if (id != null && upperCellValue.endsWith(id.toUpperCase())) {
                return "C";
            }
        }

        // No identifier matched — apply unmatched fallback
        return resolveUnmatchedTranType(fileInfo);
    }

    private String extractTranTypeUsingRegex(String line, String[] values, ReconTypeFileInfo fileInfo, Map<String, ColumnConfig> columnConfigs) {
        String colName = fileInfo.getTrantypeColName();
        String cellValue = getColumnValue(line, values, colName, fileInfo, columnConfigs);

        if (cellValue == null || cellValue.trim().isEmpty()) {
            return "N/A";
        }

        try {
            // Check debit identifiers as regex patterns
            for (String pattern : getEffectiveDebitIdentifiers(fileInfo)) {
                if (pattern != null && !pattern.isEmpty()) {
                    if (Pattern.compile(pattern, Pattern.CASE_INSENSITIVE).matcher(cellValue).find()) {
                        return "D";
                    }
                }
            }
            // Check credit identifiers as regex patterns
            for (String pattern : getEffectiveCreditIdentifiers(fileInfo)) {
                if (pattern != null && !pattern.isEmpty()) {
                    if (Pattern.compile(pattern, Pattern.CASE_INSENSITIVE).matcher(cellValue).find()) {
                        return "C";
                    }
                }
            }
        } catch (Exception e) {
            log.error("Invalid regex pattern for tranType matching", e);
        }

        // No identifier matched — apply unmatched fallback
        return resolveUnmatchedTranType(fileInfo);
    }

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
        if (value == null) return null;
        value = value.trim();
        // Normalize strict Excel scientific notation (e.g. "2.60518E+14" → "260518000000000")
        // Only matches: decimal mantissa + E + explicit sign (e.g. "2.60518E+14")
        // Does NOT match: "805035884e10", "8050745001sx8eo", hex references
        if (value.matches("-?\\d+\\.\\d+[Ee][+\\-]\\d+")) {
            try {
                BigDecimal bd = new BigDecimal(value);
                String plain = bd.toPlainString();
                if (plain.endsWith(".0")) {
                    plain = plain.substring(0, plain.length() - 2);
                } else if (plain.contains(".")) {
                    plain = bd.stripTrailingZeros().toPlainString();
                }
                return plain;
            } catch (NumberFormatException e) {
                // Shouldn't happen since regex matched, but return as-is
            }
        }
        return value;
    }

    private BigDecimal getBigDecimalValue(String[] values, Integer index) {
        if (index == null || index == -1) return null;
        if (index < 0 || index >= values.length) {
            throw new FileReaderException("Invalid amount index: " + index + ". Out of bounds. Please ensure you give an index that's within the columns size");
        }
        String value = values[index];
        if (value == null || value.isBlank()) return null;

        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            throw new FileReaderException("Invalid amount format at index " + index + ": '" + value + "'");
        }
    }

    private String getCellValue(Row row, int index) {
        if (index < 0 || row == null) return "";
        Cell cell = row.getCell(index);
        return (cell != null) ? getCellValueAsPlainString(cell) : "";
    }

    private String getCellValueAsPlainString(Cell cell) {
        if (cell == null) return "";

        CellType cellType = cell.getCellType();
        
        // Handle formula cells by getting their cached result type
        if (cellType == CellType.FORMULA) {
            cellType = cell.getCachedFormulaResultType();
        }

        switch (cellType) {
            case STRING:
                return cleanString(cell.getStringCellValue().trim());
            case NUMERIC:
                // Check if it's a date first
                if (DateUtil.isCellDateFormatted(cell)) {
                    return dataFormatter.formatCellValue(cell).trim();
                }

                String formatted = dataFormatter.formatCellValue(cell).trim();
                if (formatted.contains("E") || formatted.contains("e")) {
                    double numericValue = cell.getNumericCellValue();
                    BigDecimal bd = BigDecimal.valueOf(numericValue);
                    String plain = bd.toPlainString();

                    if (plain.endsWith(".0")) {
                        plain = plain.substring(0, plain.length() - 2);
                    }
                    return plain;
                }

                return formatted.replace(",", "");

            case BOOLEAN:
                return String.valueOf(cell.getBooleanCellValue());
            case BLANK:
                return "";
            default:
                return dataFormatter.formatCellValue(cell).trim();
        }
    }

    private String cleanString(String value) {
        return value
                .replace('\u00A0', ' ')
                .replaceAll("[\\u200B-\\u200D\\uFEFF]", "")
                .replaceAll("\\p{Cntrl}", "")
                .trim();
    }

    /**
     * Extracts file-level values from raw lines once per file.
     * Returns a map of targetField → extracted value, ready to stamp onto every transaction.
     * Called before the per-row processing loop.
     */

    // =========================================================================
    // FILE VALUE BINDING EXTRACTION ENGINE
    // Supports three modes:
    //   FIXED_POSITION      — extract from a known row+column (original behaviour)
    //   IDENTIFIER_ANCHORED / GLOBAL       — search all lines for a marker, extract value once, stamp all transactions
    //   IDENTIFIER_ANCHORED / BLOCK_SCOPED — scan for marker rows; each match starts a new block; transactions in each block get that block's value
    // =========================================================================

    /**
     * Entry point. Splits bindings by mode and applies each strategy.
     * Call sites remain unchanged — they still call extractFileValues + injectFileValues
     * for FIXED_POSITION, and this method additionally handles IDENTIFIER_ANCHORED.
     */
    private Map<String, String> extractFileValues(List<String> allRawLines,
                                                   ReconTypeFileInfo fileInfo) {
        if (fileInfo.getFileValueBindings() == null || fileInfo.getFileValueBindings().isEmpty()) {
            return java.util.Collections.emptyMap();
        }

        Map<String, String> extracted = new java.util.LinkedHashMap<>();

        for (co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.FileValueBindingInfo binding
                : fileInfo.getFileValueBindings()) {

            String mode = binding.getExtractionMode() != null ? binding.getExtractionMode() : "FIXED_POSITION";

            if ("FIXED_POSITION".equalsIgnoreCase(mode)) {
                String value = extractFixedPosition(allRawLines, binding, fileInfo.getDelimiter());
                if (value != null) {
                    extracted.put(binding.getTargetField(), value);
                }
            } else if ("IDENTIFIER_ANCHORED".equalsIgnoreCase(mode)) {
                String scopeMode = binding.getScopeMode() != null ? binding.getScopeMode() : "GLOBAL";
                if ("GLOBAL".equalsIgnoreCase(scopeMode)) {
                    // First match only — same as fixed but located by identifier
                    String value = extractIdentifierAnchored(allRawLines, binding, fileInfo.getDelimiter(), true);
                    if (value != null) {
                        extracted.put(binding.getTargetField(), value);
                    }
                }
                // BLOCK_SCOPED is handled separately in applyBlockScopedBindings (needs transaction list)
            }
        }

        return extracted;
    }

    /**
     * Extract from a fixed row+column position (original logic, now isolated).
     */
    private String extractFixedPosition(List<String> allRawLines,
                                         co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.FileValueBindingInfo binding,
                                         String delimiter) {
        if (binding.getSourceRow() == null || binding.getTargetField() == null) {
            log.warn("FileValueBinding FIXED_POSITION: missing sourceRow or targetField — skipping");
            return null;
        }
        if (binding.getSourceRow() >= allRawLines.size()) {
            log.warn("FileValueBinding FIXED_POSITION: sourceRow {} out of bounds ({} lines) — skipping '{}'",
                    binding.getSourceRow(), allRawLines.size(), binding.getTargetField());
            return null;
        }

        String rawLine = allRawLines.get(binding.getSourceRow());
        String value = extractValueFromLine(rawLine, binding, delimiter);
        if (value != null) {
            value = applyRegex(value, binding);
        }
        log.debug("FileValueBinding FIXED_POSITION: '{}' = '{}'", binding.getTargetField(), value);
        return value;
    }

    /**
     * Scan all lines for the first (or all) occurrences of an identifier marker,
     * then extract the associated value.
     *
     * @param firstMatchOnly true → GLOBAL mode (stop after first match)
     */
    private String extractIdentifierAnchored(List<String> allRawLines,
                                              co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.FileValueBindingInfo binding,
                                              String delimiter,
                                              boolean firstMatchOnly) {
        if (binding.getIdentifierValue() == null || binding.getTargetField() == null) {
            log.warn("FileValueBinding IDENTIFIER_ANCHORED: missing identifierValue or targetField — skipping");
            return null;
        }

        for (String rawLine : allRawLines) {
            if (lineMatchesIdentifier(rawLine, binding, delimiter)) {
                String value = extractValueFromIdentifierLine(rawLine, binding, delimiter);
                if (value != null) {
                    value = applyRegex(value, binding);
                }
                log.debug("FileValueBinding IDENTIFIER_ANCHORED (GLOBAL): '{}' = '{}'", binding.getTargetField(), value);
                if (firstMatchOnly) return value;
            }
        }
        return null;
    }

    /**
     * BLOCK_SCOPED extraction.
     * Scans raw lines (pre-filter) to find identifier rows and records their line positions.
     * Then for each TransactionRecord (which carries its rawLine), determines which block
     * it belongs to and injects the block's extracted value.
     *
     * Called AFTER the transaction list is built, separately from injectFileValues.
     */
    private void applyBlockScopedBindings(List<String> allRawLines,
                                           List<TransactionRecord> records,
                                           ReconTypeFileInfo fileInfo) {
        if (fileInfo.getFileValueBindings() == null || records == null || records.isEmpty()) return;

        for (co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.FileValueBindingInfo binding
                : fileInfo.getFileValueBindings()) {

            String mode = binding.getExtractionMode() != null ? binding.getExtractionMode() : "FIXED_POSITION";
            String scopeMode = binding.getScopeMode() != null ? binding.getScopeMode() : "GLOBAL";

            if (!"IDENTIFIER_ANCHORED".equalsIgnoreCase(mode) || !"BLOCK_SCOPED".equalsIgnoreCase(scopeMode)) {
                continue;
            }

            // Build ordered list of (lineIndex, extractedValue) for each identifier match
            String delimiter = fileInfo.getDelimiter();
            java.util.List<int[]> blockBoundaries = new java.util.ArrayList<>();  // [lineIndex]
            java.util.List<String> blockValues = new java.util.ArrayList<>();

            for (int i = 0; i < allRawLines.size(); i++) {
                String line = allRawLines.get(i);
                if (lineMatchesIdentifier(line, binding, delimiter)) {
                    String value = extractValueFromIdentifierLine(line, binding, delimiter);
                    if (value != null) value = applyRegex(value, binding);
                    blockBoundaries.add(new int[]{i});
                    blockValues.add(value != null ? value : "");
                    log.debug("FileValueBinding BLOCK_SCOPED: found block at line {}, value='{}'", i, value);
                }
            }

            if (blockBoundaries.isEmpty()) {
                log.warn("FileValueBinding BLOCK_SCOPED: no identifier matches for '{}' with value '{}'",
                        binding.getTargetField(), binding.getIdentifierValue());
                continue;
            }

            log.info("FileValueBinding BLOCK_SCOPED: {} block(s) found for '{}'",
                    blockBoundaries.size(), binding.getTargetField());

            // Build a line-index → rawLine lookup for each transaction
            // Match each TransactionRecord to its block by comparing rawLine text to allRawLines
            // Since rawLine is the original unfiltered line, find it in allRawLines
            java.util.Map<String, Integer> lineToIndex = new java.util.LinkedHashMap<>();
            for (int i = 0; i < allRawLines.size(); i++) {
                lineToIndex.putIfAbsent(allRawLines.get(i), i);
            }

            for (TransactionRecord record : records) {
                String rawLine = record.getRawLine();
                if (rawLine == null) continue;

                Integer recordLineIdx = lineToIndex.get(rawLine);
                if (recordLineIdx == null) continue;

                // Find which block this line falls into:
                // The block is the last boundary whose lineIndex <= recordLineIdx
                String assignedValue = blockValues.get(0); // default: first block
                for (int b = blockBoundaries.size() - 1; b >= 0; b--) {
                    if (blockBoundaries.get(b)[0] <= recordLineIdx) {
                        assignedValue = blockValues.get(b);
                        break;
                    }
                }

                try {
                    dynamicRecordBuilder.setSpecificField(record, binding.getTargetField(), assignedValue);
                } catch (Exception e) {
                    log.error("FileValueBinding BLOCK_SCOPED: failed to inject '{}' = '{}': {}",
                            binding.getTargetField(), assignedValue, e.getMessage());
                }
            }
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    /** Check if a raw line matches the identifier criteria. */
    private boolean lineMatchesIdentifier(String rawLine,
                                           co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.FileValueBindingInfo binding,
                                           String delimiter) {
        String text;
        if (binding.getIdentifierColumn() != null) {
            String[] parts = rawLine.split(escapeDelimiterForRegex(delimiter), -1);
            if (binding.getIdentifierColumn() >= parts.length) return false;
            text = parts[binding.getIdentifierColumn()].trim();
        } else {
            text = rawLine;
        }

        String marker = binding.getIdentifierValue();
        String matchType = binding.getIdentifierMatchType() != null ? binding.getIdentifierMatchType() : "CONTAINS";

        switch (matchType.toUpperCase()) {
            case "STARTS_WITH": return text.startsWith(marker);
            case "EQUALS":      return text.equals(marker);
            case "REGEX":       try { return java.util.regex.Pattern.compile(marker).matcher(text).find(); } catch (Exception e) { return false; }
            case "CONTAINS":
            default:            return text.contains(marker);
        }
    }

    /** Extract the target value from a line known to match the identifier. */
    private String extractValueFromIdentifierLine(String rawLine,
                                                   co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.FileValueBindingInfo binding,
                                                   String delimiter) {
        String extractionType = binding.getValueExtractionType() != null
                ? binding.getValueExtractionType() : "SAME_CELL_AFTER_MARKER";

        if ("COLUMN_ON_SAME_ROW".equalsIgnoreCase(extractionType)) {
            if (binding.getValueColumn() == null) return null;
            String[] parts = rawLine.split(escapeDelimiterForRegex(delimiter), -1);
            if (binding.getValueColumn() >= parts.length) return null;
            return parts[binding.getValueColumn()].trim();
        } else {
            // SAME_CELL_AFTER_MARKER — strip the identifier prefix from the matching cell
            String text;
            if (binding.getIdentifierColumn() != null) {
                String[] parts = rawLine.split(escapeDelimiterForRegex(delimiter), -1);
                if (binding.getIdentifierColumn() >= parts.length) return null;
                text = parts[binding.getIdentifierColumn()].trim();
            } else {
                text = rawLine;
            }
            // Strip the marker prefix and trim
            String marker = binding.getIdentifierValue();
            if (text.contains(marker)) {
                return text.substring(text.indexOf(marker) + marker.length()).trim();
            }
            return text.trim();
        }
    }

    /** Extract a value from a line at a fixed position (column index or character range). */
    private String extractValueFromLine(String rawLine,
                                         co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.FileValueBindingInfo binding,
                                         String delimiter) {
        if (binding.getSourceColIndex() != null) {
            String[] parts = rawLine.split(escapeDelimiterForRegex(delimiter), -1);
            if (binding.getSourceColIndex() < parts.length) {
                return parts[binding.getSourceColIndex()].trim();
            }
            return null;
        } else if (binding.getSourceStartPosition() != null && binding.getSourceEndPosition() != null) {
            int end = Math.min(binding.getSourceEndPosition(), rawLine.length());
            if (binding.getSourceStartPosition() < rawLine.length()) {
                return rawLine.substring(binding.getSourceStartPosition(), end).trim();
            }
        }
        return null;
    }

    /** Apply optional regex post-processing to an extracted value. */
    private String applyRegex(String value,
                               co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.FileValueBindingInfo binding) {
        if (value == null || value.isEmpty()
                || binding.getRegexPattern() == null || binding.getRegexPattern().isBlank()) {
            return value;
        }
        try {
            java.util.regex.Pattern p = java.util.regex.Pattern.compile(
                    binding.getRegexPattern(), java.util.regex.Pattern.CASE_INSENSITIVE);
            java.util.regex.Matcher m = p.matcher(value);
            if (m.find()) {
                int group = binding.getRegexGroup() != null ? binding.getRegexGroup() : 0;
                return m.group(group);
            }
            return "";
        } catch (Exception e) {
            log.error("FileValueBinding regex error for '{}': {}", binding.getTargetField(), e.getMessage());
            return value;
        }
    }

    /**
     * Stamps FIXED_POSITION / IDENTIFIER_ANCHORED GLOBAL extracted values onto every transaction record.
     */
    private void injectFileValues(List<TransactionRecord> records, Map<String, String> fileValues) {
        if (records == null || records.isEmpty() || fileValues == null || fileValues.isEmpty()) return;
        log.info("FileValueBindings: injecting {} value(s) into {} records", fileValues.size(), records.size());
        for (TransactionRecord record : records) {
            for (Map.Entry<String, String> entry : fileValues.entrySet()) {
                try {
                    dynamicRecordBuilder.setSpecificField(record, entry.getKey(), entry.getValue());
                } catch (Exception e) {
                    log.error("FileValueBinding: failed to inject '{}' = '{}': {}", entry.getKey(), entry.getValue(), e.getMessage());
                }
            }
        }
    }


    /**
     * Sanitizes a line read from file by removing problematic/invisible characters
     * that are artifacts of encoding mismatches (e.g. \uFFFD replacement characters,
     * C1 control chars, zero-width spaces).
     */
    private String sanitizeLine(String line) {
        if (line == null) return null;
        return line
                .replace('\u00A0', ' ')
                .replace("\uFFFD", "")
                .replace("\uFEFF", "")
                .replaceAll("[\\u200B-\\u200D]", "")
                .replaceAll("[\\u0080-\\u009F]", "")
                .replaceAll("\\p{Cntrl}", "");
    }

    private BigDecimal toBigDecimal(String value) {
        if (value == null || value.isBlank() || value.isBlank()) return null;
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }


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
