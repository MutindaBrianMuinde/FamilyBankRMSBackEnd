package co.ke.emtechhousee.emtr.Utils.GlobalFileReader;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ColumnConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.GlobalFileReaderUtilities;
import com.opencsv.CSVReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.data.util.Pair;
import org.springframework.stereotype.Service;
import org.springframework.util.ObjectUtils;

import java.io.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class GlobalFileTypeReaders {

    private final GlobalFileReaderUtilities fileReaderUtilities;


    public List<TransactionRecord> processedTXTTransactionsFile(ReconTypeFileInfo fileInfo, File file) throws IOException {
        List<TransactionRecord> transactionRecordList = new ArrayList<>();

        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            List<String> allLines = reader.lines().toList();

            List<String> linesToProcess = applySkips(allLines, fileInfo.getSkipHeaderLines(), fileInfo.getSkipFooterLines());
            List<String> filteredLines = applyLineFilter(linesToProcess, fileInfo);

            // Process filtered lines
            for (String line : filteredLines) {
                transactionRecordList.add(extractFileData(fileInfo, line));
            }
        }

        return transactionRecordList;
    }


    public List<TransactionRecord> processedXLSXTransactionsFile(ReconTypeFileInfo fileInfo, File file) {

        List<TransactionRecord> transactionRecordList = new ArrayList<>();

        try (Workbook workbook = WorkbookFactory.create(new FileInputStream(file))) {
            Sheet sheet = workbook.getSheetAt(fileInfo.getSheetIndex());

            List<String> allLinesAsStrings = new ArrayList<>();
            for (Row row : sheet) {
                allLinesAsStrings.add(convertExcelRowToString(row, fileInfo.getDelimiter()));
            }


            // Apply header/footer skips
            List<String> linesToProcess = applySkips(allLinesAsStrings, fileInfo.getSkipHeaderLines(), fileInfo.getSkipFooterLines());
            List<String> filteredLines = applyLineFilter(linesToProcess, fileInfo);

            for (String line : filteredLines) {
                transactionRecordList.add(extractFileData(fileInfo, line));
            }

            return transactionRecordList;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public List<TransactionRecord> processedCSVFinacleFile(ReconTypeFileInfo fileInfo, File file) {

        List<TransactionRecord> transactionRecordList = new ArrayList<>();

        try (CSVReader csvReader = new CSVReader(new FileReader(file))) {
            List<String[]> allLines = csvReader.readAll();

            List<String> allLinesAsStrings = allLines.stream()
                    .map(row -> convertRowToString(row, fileInfo.getDelimiter()))
                    .collect(Collectors.toList());

            List<String> linesToProcess = applySkips(allLinesAsStrings, fileInfo.getSkipHeaderLines(), fileInfo.getSkipFooterLines());

            List<String> filteredLines = applyLineFilter(linesToProcess, fileInfo);

            for (String line : filteredLines) {
                transactionRecordList.add(extractFileData(fileInfo, line));
            }

            return transactionRecordList;

        } catch (Exception e) {
            e.printStackTrace();
            throw new FileReaderException(e.getLocalizedMessage());
        }
    }

    private TransactionRecord extractXLSXFileData(ReconTypeFileInfo fileInfo, Row record) {
        try {
            String account = getCellValue(record, fileInfo.getAccountNumberIdx());
            String tranId = getCellValue(record, fileInfo.getTranIdIdx());
            String tranDate = getCellValue(record, fileInfo.getTranDateIdx());
            String valueDate = getCellValue(record, fileInfo.getValueDateIdx());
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
            String finResponseCode = getCellValue(record, fileInfo.getFinResponseCodeIdx());

            return TransactionRecord.builder()
                    .amount(toBigDecimal(amount))
                    .branch(branchCode)
                    .account(account)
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
                    .finResponseCode(finResponseCode)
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

    private List<String> applySkips(List<String> lines, int skipHeader, int skipFooter) {
        if (lines.isEmpty()) {
            return lines;
        }

        int startIndex = Math.min(skipHeader, lines.size());
        int endIndex = Math.max(0, lines.size() - skipFooter);

        if (startIndex >= endIndex) {
            return new ArrayList<>();
        }

        return lines.subList(startIndex, endIndex);
    }

    private List<String> applyLineFilter(List<String> lines, ReconTypeFileInfo fileInfo) {
        String identifier = fileInfo.getLineFilterIdentifier();
        String value = fileInfo.getLineFilterValue();

        // Default to "all" if identifier is null or empty
        if (identifier == null || identifier.trim().isEmpty()) {
            identifier = "all";
        }

        switch (identifier.toLowerCase()) {
            case "all":
                return lines;
            case "starts_with":
                if (value == null || value.isEmpty()) {
                    throw new IllegalArgumentException("Value is required for 'starts_with' filter");
                }
                return lines.stream()
                        .filter(line -> line.startsWith(value))
                        .collect(Collectors.toList());

            case "ends_with":
                if (value == null || value.isEmpty()) {
                    throw new IllegalArgumentException("Value is required for 'ends_with' filter");
                }
                return lines.stream()
                        .filter(line -> line.endsWith(value))
                        .collect(Collectors.toList());

            case "contains":
                if (value == null || value.isEmpty()) {
                    throw new IllegalArgumentException("Value is required for 'contains' filter");
                }
                return lines.stream()
                        .filter(line -> line.contains(value))
                        .collect(Collectors.toList());

            case "not_contains":
                if (value == null || value.isEmpty()) {
                    throw new IllegalArgumentException("Value is required for 'not_contains' filter");
                }
                return lines.stream()
                        .filter(line -> !line.contains(value))
                        .collect(Collectors.toList());

            case "regex":
                if (value == null || value.isEmpty()) {
                    throw new IllegalArgumentException("Value is required for 'regex' filter");
                }
                Pattern pattern = Pattern.compile(value);
                return lines.stream()
                        .filter(line -> pattern.matcher(line).matches())
                        .collect(Collectors.toList());

            default:
                throw new IllegalArgumentException("Unknown line filter identifier: " + identifier);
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
        // Check if we should use new ColumnConfig-based extraction
        if (fileInfo.getColumnConfigs() != null && !fileInfo.getColumnConfigs().isEmpty()) {
            return extractFileDataWithColumnConfig(fileInfo, line);
        }
        
        // Fall back to legacy index-based extraction for backward compatibility
        return extractFileDataLegacy(fileInfo, line);
    }
    
    /**
     * New extraction method that supports both column-based and position-based parsing
     */
    private TransactionRecord extractFileDataWithColumnConfig(ReconTypeFileInfo fileInfo, String line) {
        Map<String, ColumnConfig> columnConfigs = fileInfo.getColumnConfigs();
        
        // For column-based parsing, split the line
        String[] values = null;
        if (fileInfo.isColumnBasedParsing()) {
            String[] resValues = line.split(fileInfo.getDelimiter());
            values = fileReaderUtilities.resizeArray(resValues, fileInfo.getTotalColumns());
        }
        
        // Extract amount and tranType using the appropriate method
        Pair<BigDecimal, String> amountTrantypePair = extractAmountWithColumnConfig(line, values, fileInfo, columnConfigs);
        BigDecimal amount = amountTrantypePair.getFirst();
        String tranType = amountTrantypePair.getSecond();
        
        // If tranType is "S/C", try to get it from the tranType column
        if ("S/C".equalsIgnoreCase(tranType) && columnConfigs.containsKey("tranType")) {
            String extractedTranType = extractValue(line, values, columnConfigs.get("tranType"));
            if (extractedTranType != null && !extractedTranType.isEmpty()) {
                tranType = extractedTranType;
            }
        }
        
        return TransactionRecord.builder()
                .solId(extractValue(line, values, columnConfigs.get("solId")))
                .account(extractValue(line, values, columnConfigs.get("accountNumber")))
                .tranId(extractValue(line, values, columnConfigs.get("tranId")))
                .tranDate(extractValue(line, values, columnConfigs.get("tranDate")))
                .valueDate(extractValue(line, values, columnConfigs.get("valueDate")))
                .tranParticular(extractValue(line, values, columnConfigs.get("tranParticular")))
                .transactionCurrency(extractValue(line, values, columnConfigs.get("transactionCurrency")))
                .accountCurrency(extractValue(line, values, columnConfigs.get("accountCurrency")))
                .refNum(extractValue(line, values, columnConfigs.get("refNum")))
                .tranRemarks(extractValue(line, values, columnConfigs.get("tranRemarks")))
                .amount(amount)
                .tranType(tranType)
                .invoiceId(extractValue(line, values, columnConfigs.get("invoiceId")))
                .consumerId(extractValue(line, values, columnConfigs.get("consumerId")))
                .tranEventCode(extractValue(line, values, columnConfigs.get("tranEventCode")))
                .paymentTrackingId(extractValue(line, values, columnConfigs.get("paymentTrackingId")))
                .channel(extractValue(line, values, columnConfigs.get("channel")))
                .rate(extractBigDecimalValue(line, values, columnConfigs.get("rate")))
                .refCurrency(extractValue(line, values, columnConfigs.get("refCurrency")))
                .branch(extractValue(line, values, columnConfigs.get("branchCode")))
                .finResponseCode(extractValue(line, values, columnConfigs.get("finResponseCode")))
                .tranStatus(extractValue(line, values, columnConfigs.get("tranStatus")))
                .build();
    }
    
    /**
     * Legacy extraction method for backward compatibility
     */
    private TransactionRecord extractFileDataLegacy(ReconTypeFileInfo fileInfo, String line) {
        String[] resValues = line.split(fileInfo.getDelimiter());
        String[] values = fileReaderUtilities.resizeArray(resValues, fileInfo.getTotalColumns());

        Pair<BigDecimal, String> amountTrantypePair = extractAmount(values, fileInfo);
        BigDecimal amount = amountTrantypePair.getFirst();
        String tranType = amountTrantypePair.getSecond().equalsIgnoreCase("S/C") ?
                getStringValue(values, fileInfo.getTranTypeIdx()) : amountTrantypePair.getSecond();

        return TransactionRecord.builder()
                .solId(getStringValue(values, fileInfo.getSolIdIdx()))
                .account(getStringValue(values, fileInfo.getAccountNumberIdx()))
                .tranId(getStringValue(values, fileInfo.getTranIdIdx()))
                .tranDate(getStringValue(values, fileInfo.getTranDateIdx()))
                .valueDate(getStringValue(values, fileInfo.getValueDateIdx()))
                .tranParticular(getStringValue(values, fileInfo.getTranParticularIdx()))
                .transactionCurrency(getStringValue(values, fileInfo.getTransactionCurrencyIdx()))
                .accountCurrency(getStringValue(values, fileInfo.getAccountCurrencyIdx()))
                .refNum(getStringValue(values, fileInfo.getRefNumIdx()))
                .tranRemarks(getStringValue(values, fileInfo.getTranRemarksIdx()))
                .amount(amount)
                .tranType(tranType)
                .invoiceId(getStringValue(values, fileInfo.getInvoiceIdIdx()))
                .consumerId(getStringValue(values, fileInfo.getConsumerIdIdx()))
                .tranEventCode(getStringValue(values, fileInfo.getTranEventCodeIdx()))
                .paymentTrackingId(getStringValue(values, fileInfo.getPaymentTrackingIdIdx()))
                .channel(getStringValue(values, fileInfo.getChannelIdx()))
                .rate(getBigDecimalValue(values, fileInfo.getRateIdx()))
                .refCurrency(getStringValue(values, fileInfo.getRefCurrencyIdx()))
                .branch(getStringValue(values, fileInfo.getBranchIdx()))
                .finResponseCode(getStringValue(values, fileInfo.getFinResponseCodeIdx()))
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
     * Extract amount and transaction type with ColumnConfig support
     */
    private Pair<BigDecimal, String> extractAmountWithColumnConfig(String line, String[] values, 
                                                                     ReconTypeFileInfo fileInfo, 
                                                                     Map<String, ColumnConfig> columnConfigs) {
        switch (fileInfo.getAmountFormat()) {
            case "split_columns":
                BigDecimal debit = extractBigDecimalValue(line, values, columnConfigs.get("debitAmount"));
                BigDecimal credit = extractBigDecimalValue(line, values, columnConfigs.get("creditAmount"));

                if (!ObjectUtils.isEmpty(debit) && debit.compareTo(BigDecimal.ZERO) > 0) return Pair.of(debit, "D");
                if (!ObjectUtils.isEmpty(credit) && credit.compareTo(BigDecimal.ZERO) > 0) return Pair.of(credit, "C");

                return Pair.of(BigDecimal.ZERO, "N/A");

            case "single_column":
                BigDecimal tranAmount = extractBigDecimalValue(line, values, columnConfigs.get("tranAmount"));
                return Pair.of(tranAmount != null ? tranAmount : BigDecimal.ZERO, "S/C");
                
            default:
                throw new FileReaderException("Invalid amount format: " + fileInfo.getAmountFormat());
        }
    }

    private Pair<BigDecimal, String> extractAmount(String[] values, ReconTypeFileInfo fileInfo) {
        switch (fileInfo.getAmountFormat()) {
            case "split_columns":
                BigDecimal debit = getBigDecimalValue(values, fileInfo.getDebitAmountIdx());
                BigDecimal credit = getBigDecimalValue(values, fileInfo.getCreditAmountIdx());

                if (!ObjectUtils.isEmpty(debit) && debit.compareTo(BigDecimal.ZERO) > 0) return Pair.of(debit, "D");
                if (!ObjectUtils.isEmpty(credit) && credit.compareTo(BigDecimal.ZERO) > 0) return Pair.of(credit, "C");

                return Pair.of(BigDecimal.ZERO, "N/A");

            case "single_column":
                return Pair.of(getBigDecimalValue(values, fileInfo.getTranAmountIdx()), "S/C");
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


}
