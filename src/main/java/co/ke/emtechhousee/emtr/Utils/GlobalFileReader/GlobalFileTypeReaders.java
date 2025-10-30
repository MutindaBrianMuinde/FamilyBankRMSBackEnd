package co.ke.emtechhousee.emtr.Utils.GlobalFileReader;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileDateFormatException;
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
import java.util.Arrays;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class GlobalFileTypeReaders {

    private final GlobalFileReaderUtilities fileReaderUtilities;


    public List<TransactionRecord> processedTXTTransactionsFile(ReconTypeFileInfo fileInfo, File file) throws IOException {
        List<TransactionRecord> transactionRecordList = new ArrayList<>();

        int linesToSkip = fileInfo.getSkipLines();
        int currentLine = 0;

        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (currentLine < linesToSkip) {
                    currentLine++;
                    continue;
                }
                transactionRecordList.add(extractFileData(fileInfo, line));
            }
        }

        return transactionRecordList;
    }


    public List<TransactionRecord> processedXLSXTransactionsFile(ReconTypeFileInfo fileInfo, File file) {

        List<TransactionRecord> transactionRecordList = new ArrayList<>();

        try (Workbook workbook = WorkbookFactory.create(new FileInputStream(file))) {
            Sheet sheet = workbook.getSheetAt(fileInfo.getSheetIndex());
            int linesToSkip = fileInfo.getSkipLines();
            int currentLine = 0;

            for (Row row : sheet) {
                if (currentLine < linesToSkip) {
                    currentLine++;
                    continue;
                }
                transactionRecordList.add(extractXLSXFileData(fileInfo, row));
            }

            return transactionRecordList;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public List<TransactionRecord> processedCSVFinacleFile(ReconTypeFileInfo fileInfo, File file) {

        List<TransactionRecord> transactionRecordList = new ArrayList<>();

        try (CSVReader csvReader = new CSVReader(new FileReader(file))) {
            csvReader.skip(fileInfo.getSkipLines());

            String[] nextLine;
            while ((nextLine = csvReader.readNext()) != null) {
                StringBuilder record = new StringBuilder();
                for (String value : nextLine) {
                    record.append(value).append(fileInfo.getDelimiter());
                }
                transactionRecordList.add(extractFileData(fileInfo, record.toString()));
            }

            return transactionRecordList;

        } catch (Exception e) {
            e.printStackTrace();
            throw new FileReaderException(e.getLocalizedMessage());
        }
    }

    private TransactionRecord extractXLSXFileData(ReconTypeFileInfo fileInfo, Row record) {
        try {
            String account    = getCellValue(record, fileInfo.getAccountNumberIdx());
            String tranId     = getCellValue(record, fileInfo.getTranIdIdx());
            String tranDate   = getCellValue(record, fileInfo.getTranDateIdx());
            String valueDate  = getCellValue(record, fileInfo.getValueDateIdx());
            String tranStatus     = getCellValue(record, fileInfo.getTranStatusIdx());
            String branchCode = getCellValue(record, fileInfo.getBranchIdx());
            String accountCurrency = getCellValue(record, fileInfo.getAccountCurrencyIdx());
            String refCurrency     = getCellValue(record, fileInfo.getRefCurrencyIdx());
            String amount     = getCellValue(record, fileInfo.getTranAmountIdx());
            String tranRemarks    = getCellValue(record, fileInfo.getTranRemarksIdx());
            String exchangeRate   = getCellValue(record, fileInfo.getRateIdx());

            String solid   = getCellValue(record, fileInfo.getSolIdIdx());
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



    private TransactionRecord extractFileData(ReconTypeFileInfo fileInfo, String line) {
            String[] resValues = line.split(fileInfo.getDelimiter());
            String[] values = fileReaderUtilities.resizeArray(resValues, fileInfo.getTotalColumns());

            Pair<BigDecimal, String> amountTrantypePair= extractAmount(values, fileInfo);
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
