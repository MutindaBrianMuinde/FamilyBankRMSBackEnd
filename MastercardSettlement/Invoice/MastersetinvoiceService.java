package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Invoice;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.MastersetAtmTransactions;
import co.ke.emtechhousee.emtr.DTO.EntityResponse;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileRepository;
import co.ke.emtechhousee.emtr.Utils.DatesCalculator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class MastersetinvoiceService {

    @Autowired
    ReconFileRepository reconFileRepository;
    @Autowired
    DatesCalculator datesCalculator;
    @Autowired
    MastersetinvoiceRepo mastersetinvoiceRepository;

    public EntityResponse<Object> processInvoice(Date settlementDate) {
        String dateString = datesCalculator.customDateFormat(settlementDate, "ddMMyyyy");
        Optional<ReconFileConfig> reconFileConfigOpt = reconFileRepository.findByReconTypeAndFileType("MASTERCARD_SETTLEMENT", "invoice");

        if (!reconFileConfigOpt.isPresent()) {
            log.error("ReconFileConfig not found for MASTERCARD_SETTLEMENT and invoice.");
            EntityResponse<Object> response = new EntityResponse<>();
            response.setStatusCode(500);
            response.setMessage("ReconFileConfig not found for MASTERCARD_SETTLEMENT and invoice.");
            return response;
        }

        ReconFileConfig reconFileConfig = reconFileConfigOpt.get();
        String directoryPath = reconFileConfig.getLocalFilePath();

        // Convert settlementDate from Date to LocalDate
        LocalDate settlementLocalDate = settlementDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();

        // Calculate optional dates (previous day, next day)
        LocalDate previousDay = settlementLocalDate.minusDays(1);
        LocalDate nextDay = settlementLocalDate.plusDays(1);

        // Handle Monday logic to include the previous Friday
        if (settlementLocalDate.getDayOfWeek() == DayOfWeek.MONDAY) {
            previousDay = settlementLocalDate.minusDays(3); // Previous Friday
        }
        if (settlementLocalDate.getDayOfWeek() == DayOfWeek.FRIDAY) {
            nextDay = settlementLocalDate.plusDays(3);// Next Monday
        }

        // Format dates to match file naming convention
        String settlementDateString = datesCalculator.customDateFormat(Date.from(settlementLocalDate.atStartOfDay(ZoneId.systemDefault()).toInstant()), "ddMMyyyy");
        String previousDateString = datesCalculator.customDateFormat(Date.from(previousDay.atStartOfDay(ZoneId.systemDefault()).toInstant()), "ddMMyyyy");
        String nextDateString = datesCalculator.customDateFormat(Date.from(nextDay.atStartOfDay(ZoneId.systemDefault()).toInstant()), "ddMMyyyy");

        log.info("Looking for files with prefixes: {}, {}, {}", settlementDateString, previousDateString, nextDateString);

        // Prepare file name prefixes
        List<String> fileNamePrefixes = Arrays.asList(settlementDateString, previousDateString, nextDateString);

        // Find files matching the date prefixes
        File dir = new File(directoryPath);
        File[] matchingFiles = dir.listFiles((d, name) ->
                fileNamePrefixes.stream().anyMatch(name::startsWith)
        );

        if (matchingFiles == null || matchingFiles.length == 0) {
            log.warn("No matching files found in directory: {}", directoryPath);
            EntityResponse<Object> response = new EntityResponse<>();
            response.setStatusCode(404);
            response.setMessage("No Invoices  files found in directory with dates: " + fileNamePrefixes);
            return response;
        }

        try {
            List<Mastersetinvoice> allTransactions = new ArrayList<>();

            for (File file : matchingFiles) {
                String type = file.getName().contains("KES") ? "KES" : file.getName().contains("USD") ? "USD" : null;
                if (type != null) {
                    List<Mastersetinvoice> transactions = readFromPdf(file.getPath(), type, settlementLocalDate,settlementDate);
                    log.info("Transactions found in file {}: {}", file.getName(), transactions.size());
                    List<Mastersetinvoice> existingInvoices = mastersetinvoiceRepository.findAll();

                    for (Mastersetinvoice transaction : transactions) {
                        // Check if this transaction already exists in the database
                        boolean exists = existingInvoices.stream().anyMatch(existing ->
                                existing.getReconDate().equals(transaction.getReconDate()) &&
                                        existing.getReconCycle().equals(transaction.getReconCycle()) &&
                                        existing.getImputSource().equals(transaction.getImputSource()) &&
                                        existing.getFileRefId().equals(transaction.getFileRefId()) &&
                                        existing.getOriginatedAmount().equals(transaction.getOriginatedAmount()) &&
                                        existing.getOriginatedAmountDetails().equals(transaction.getOriginatedAmountDetails()) &&
                                        existing.getReceivedAmount().equals(transaction.getReceivedAmount()) &&
                                        existing.getReceivedAmountDetails().equals(transaction.getReceivedAmountDetails()) &&
                                        existing.getNetAmount().equals(transaction.getNetAmount()) &&
                                        existing.getNetAmountDetails().equals(transaction.getNetAmountDetails()) &&
                                        existing.getType().equals(transaction.getType())
                        );

                        if (!exists) {
                            allTransactions.add(transaction);
                        } else {
                            log.info("Skipping already existing record: {}", transaction);
                        }
                    }
                }
            }

            mastersetinvoiceRepository.saveAll(allTransactions);

            EntityResponse<Object> response = new EntityResponse<>();
            response.setStatusCode(200);
            response.setMessage("Files processed successfully.");
            return response;

        } catch (Exception e) {
            log.error("Error processing files.", e);
            EntityResponse<Object> response = new EntityResponse<>();
            response.setStatusCode(500);
            response.setMessage("Error processing files: " + e.getMessage());
            return response;
        }
    }



    private List<Mastersetinvoice> readFromPdf(String filePath, String type, LocalDate settlementLocalDate,Date settlementDate) throws IOException {
        List<Mastersetinvoice> invoices = new ArrayList<>();
        PDDocument document = PDDocument.load(new File(filePath));
        PDFTextStripper pdfStripper = new PDFTextStripper();

        String pdfText = pdfStripper.getText(document);
        log.info("Extracted PDF text:\n{}", pdfText);

        String[] lines = pdfText.split("\\n");

        Pattern standardPattern = Pattern.compile(
                "^\\d+\\s+\\d{4}-\\d{2}-\\d{2}\\s+\\d{2}\\s+\\w+\\s+\\d+\\s+[\\d,]+\\.\\d{2}\\s+[CD]\\s+[\\d,]+\\.\\d{2}\\s+[CD]\\s+[\\d,]+\\.\\d{2}\\s+[CD]$"
        );

        Pattern smsPattern = Pattern.compile(
                "^\\d+\\s+\\d{4}-\\d{2}-\\d{2}\\s+[A-Z]+\\s*\\d{3}\\s+\\w+\\s+\\d+\\s+[\\d,]+\\.\\d{2}\\s+[CD]\\s+[\\d,]+\\.\\d{2}\\s+[CD]\\s+[\\d,]+\\.\\d{2}\\s+[CD]$"
        );

        // Calculate the relevant dates
        LocalDate twoDaysBefore = settlementLocalDate.minusDays(2);
        LocalDate oneDayBefore = settlementLocalDate.minusDays(1);

        for (String line : lines) {
            line = line.trim();
            log.debug("Processing line: {}", line);

            LocalDate reconDate = extractReconDateFromLine(line);

            if (reconDate == null) {
                continue; // Skip lines where the recon date couldn't be extracted
            }

            // Determine if this line should be processed based on the settlement date and recon date
            boolean shouldProcess = reconDate.equals(settlementLocalDate)
                    || reconDate.equals(oneDayBefore)
                    || (settlementLocalDate.getDayOfWeek() == DayOfWeek.MONDAY && reconDate.equals(twoDaysBefore));

            if (!shouldProcess) {
                continue; // Skip lines that don't match the required dates
            }

            Matcher standardMatcher = standardPattern.matcher(line);
            Matcher smsMatcher = smsPattern.matcher(line);

            if (standardMatcher.matches()) {
                Mastersetinvoice invoice = parseStandardLine(line, type,settlementDate);
                if (invoice != null) {
                    invoices.add(invoice);
                }
            } else if (smsMatcher.matches()) {
                Mastersetinvoice invoice = parseSmsLine(line, type,settlementDate);
                if (invoice != null) {
                    invoices.add(invoice);
                }
            } else {
                log.warn("Line did not match any pattern: {}", line);
            }
        }

        document.close();
        return invoices;
    }


    private LocalDate extractReconDateFromLine(String line) {
        try {
            String[] parts = line.split("\\s+");
            if (parts.length < 2) {
//                log.warn("Unexpected line format for recon date extraction: {}", line);
                return null;
            }

            // Check if the second part of the line is a valid date format before attempting to parse
            String potentialDate = parts[1];
            if (potentialDate.matches("\\d{4}-\\d{2}-\\d{2}")) {  // Example format: "2024-08-22"
                return LocalDate.parse(potentialDate);
            } else {
//                log.warn("The part '{}' is not a valid date in line: {}", potentialDate, line);
                return null;
            }
        } catch (DateTimeParseException e) {
//            log.error("Error parsing recon date from line: {}", line, e);
            return null;
        }
    }


    private Mastersetinvoice parseStandardLine(String line, String type, Date  settlementDate) {
        try {
            String[] parts = line.split("\\s+");
            if (parts.length < 11) {
                log.warn("Unexpected line format: {}", line);
                return null;
            }

            String reconDate = parts[1];
            String reconCycle = parts[2];
            String inputSource = parts[3];
            String fileRefId = parts[4];
            String originatedAmount = parts[5].replace(",", "");
            String originatedAmountDetails = parts[6];
            String receivedAmount = parts[7].replace(",", "");
            String receivedAmountDetails = parts[8];
            String netAmount = parts[9].replace(",", "");
            String netAmountDetails = parts[10];

            return Mastersetinvoice.builder()
                    .reconDate(LocalDate.parse(reconDate).atStartOfDay())
                    .reconCycle(reconCycle)
                    .imputSource(inputSource)
                    .fileRefId(fileRefId)
                    .OriginatedAmount(Double.valueOf(originatedAmount))
                    .OriginatedAmountDetails(originatedAmountDetails)
                    .receivedAmount(Double.valueOf(receivedAmount))
                    .receivedAmountDetails(receivedAmountDetails)
                    .netAmount(Double.valueOf(netAmount))
                    .netAmountDetails(netAmountDetails)
                    .type(type)
                    .date(settlementDate.toInstant().atZone(ZoneId.systemDefault()) .toLocalDateTime())
                    .build();
        } catch (Exception e) {
            log.error("Error parsing standard line: {}", line, e);
            return null;
        }
    }

    // New parsing logic for SMS format lines
    private Mastersetinvoice parseSmsLine(String line, String type, Date  settlementDate) {
        try {
            String[] parts = line.split("\\s+");
            if (parts.length < 11) {
                log.warn("Unexpected line format: {}", line);
                return null;
            }

            String reconDate = parts[1];
            String reconCycle = parts[2] + " " + parts[3];  // Adjusted to concatenate reconCycle parts
            String inputSource = parts[4];
            String fileRefId = parts[5];
            String originatedAmount = parts[6].replace(",", "");
            String originatedAmountDetails = parts[7];
            String receivedAmount = parts[8].replace(",", "");
            String receivedAmountDetails = parts[9];
            String netAmount = parts[10].replace(",", "");
            String netAmountDetails = parts[11];

            return Mastersetinvoice.builder()
                    .reconDate(LocalDate.parse(reconDate).atStartOfDay())
                    .reconCycle(reconCycle)
                    .imputSource(inputSource)
                    .fileRefId(fileRefId)
                    .OriginatedAmount(Double.valueOf(originatedAmount))
                    .OriginatedAmountDetails(originatedAmountDetails)
                    .receivedAmount(Double.valueOf(receivedAmount))
                    .receivedAmountDetails(receivedAmountDetails)
                    .netAmount(Double.valueOf(netAmount))
                    .netAmountDetails(netAmountDetails)
                    .type(type)
                    .date(settlementDate.toInstant().atZone(ZoneId.systemDefault()) .toLocalDateTime())
                    .build();
        } catch (Exception e) {
            log.error("Error parsing SMS line: {}", line, e);
            return null;
        }
    }


}

