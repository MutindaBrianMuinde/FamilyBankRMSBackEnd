package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Report;

import co.ke.emtechhousee.emtr.CardsRecon.GeneralVisa.GeneralVisaThirdparty;
import co.ke.emtechhousee.emtr.DTO.EntityResponse;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileRepository;
import co.ke.emtechhousee.emtr.Utils.DatesCalculator;
import co.ke.emtechhousee.emtr.Utils.StringHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class MastersetreportService {

    @Autowired
    MastersetreportRepo mastersetreportRepo;
    @Autowired
    ReconFileRepository reconFileRepository;
    @Autowired
    private DatesCalculator dateCalculator;


//    public EntityResponse<Object> procesT140(Date settlementDate) {
//        String dateString = dateCalculator.dateFormat(settlementDate, "yyMMdd");
//        // Fetch ReconFileConfig based on type and file
//        Optional<ReconFileConfig> reconFileConfigOpt = reconFileRepository.findByReconTypeAndFileType("MASTERCARD_SETTLEMENT", "T140");
//        if (reconFileConfigOpt.isEmpty()) {
//            log.warn("ReconFileConfig not found for the given criteria.");
//            return createResponse("ReconFileConfig not found for the given criteria.", 404);
//        }
//        ReconFileConfig reconFileConfig = reconFileConfigOpt.get();
//
//        // Construct the directory path
//        String directory = reconFileConfig.getLocalFilePath()+reconFileConfig.getFileName() + dateString + File.separator;
//        System.out.println("The directory is");
//        File directoryFile = new File(directory);
//
//        // Check if the directory exists
//        if (!directoryFile.exists() || !directoryFile.isDirectory()) {
//            log.error("Directory does not exist: {}", directory);
//            return createResponse("Directory not found: " + directory, 404);
//        }
//
//        log.info("Reading files from the directory: {}", directory);
//
//        // Get all files in the directory
//        File[] allFiles = directoryFile.listFiles();
//
//        if (allFiles == null || allFiles.length == 0) {
//            log.error("No files found in directory: {}", directory);
//            return createResponse("No files found in directory: " + directory, 404);
//        }
//
//        List<Mastersetreport> allSettlements = new ArrayList<>();
//        for (File fileToProcess : allFiles) {
//            if (fileToProcess.isFile()) {  // Ensure it's a file, not a subdirectory
//                String fullFilePathToProcess = fileToProcess.getAbsolutePath();
//                log.info("Processing file: {}", fullFilePathToProcess);
//
//                try {
//                    List<Mastersetreport> settlements = readNR491_Outgoing1(fullFilePathToProcess, settlementDate);
//                    log.info("size1 for {}: {}", fileToProcess.getName(), settlements.size());
//                    allSettlements.addAll(settlements);
//
//                    settlements = readNR491_Outgoing(fullFilePathToProcess, settlementDate);
//                    log.info("size2 for {}: {}", fileToProcess.getName(), settlements.size());
//                    allSettlements.addAll(settlements);
//                } catch (IOException e) {
//                    log.error("Error processing file: {}", fullFilePathToProcess, e);
//                    return createResponse("Error processing file: " + fileToProcess.getName(), 500);
//                }
//            }
//        }
//
//        mastersetreportRepo.saveAll(allSettlements);
//
//        return createResponse("All files processed successfully: " + allFiles.length, 200);
//    }
//
//    private EntityResponse<Object> createResponse(String message, int statusCode) {
//        EntityResponse<Object> response = new EntityResponse<>();
//        response.setMessage(message);
//        response.setStatusCode(statusCode);
//        return response;
//    }

    public EntityResponse<Object> procesT140(Date settlementDate) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(settlementDate);

        // Determine if the settlementDate is Monday
        boolean isMonday = calendar.get(Calendar.DAY_OF_WEEK) == Calendar.MONDAY;

        // Create a list to hold the dates to be processed
        List<Date> datesToProcess = new ArrayList<>();

        if (isMonday) {
            // Loop through Saturday, Sunday, and Monday, but only process as individual days
            for (int i = -2; i <= 0; i++) {
                Calendar tempCalendar = (Calendar) calendar.clone();
                tempCalendar.add(Calendar.DATE, i);
                datesToProcess.add(tempCalendar.getTime());
            }
        } else {
            // Only process the given settlementDate
            datesToProcess.add(settlementDate);
        }

        // Iterate through each date to process files individually
        List<String> allMissingFiles = new ArrayList<>();
        List<Mastersetreport> allSettlements = new ArrayList<>();

        for (Date dateToProcess : datesToProcess) {
            // Process the date while keeping the settlementDate as originally passed
            List<String> missingFiles = processFilesForDate(dateToProcess, settlementDate, allSettlements);
            allMissingFiles.addAll(missingFiles);
        }

        if (!allMissingFiles.isEmpty()) {
            String missingFilesMessage = String.join(", ", allMissingFiles);
            return createResponse("The following files are missing: " + missingFilesMessage, 404);
        }

        mastersetreportRepo.saveAll(allSettlements);
        return createResponse("All files processed successfully", 200);
    }

    private List<String> processFilesForDate(Date dateToProcess, Date originalSettlementDate, List<Mastersetreport> allSettlements) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(dateToProcess);

        // Prepare date strings for today and yesterday based on dateToProcess
        String todayDateString = dateCalculator.dateFormat(dateToProcess, "yyMMdd");
        calendar.add(Calendar.DATE, -1);  // Move to the previous day
        String yesterdayDateString = dateCalculator.dateFormat(calendar.getTime(), "yyMMdd");

        // Fetch ReconFileConfig based on type and file
        Optional<ReconFileConfig> reconFileConfigOpt = reconFileRepository.findByReconTypeAndFileType("MASTERCARD_SETTLEMENT", "T140");
        if (reconFileConfigOpt.isEmpty()) {
            log.warn("ReconFileConfig not found for the given criteria.");
            return Collections.singletonList("ReconFileConfig not found for the given criteria.");
        }
        ReconFileConfig reconFileConfig = reconFileConfigOpt.get();

        // Base directory
        String directory = reconFileConfig.getLocalFilePath();
        File directoryFile = new File(directory);

        if (!directoryFile.exists() || !directoryFile.isDirectory()) {
            log.error("Directory does not exist: {}", directory);
            return Collections.singletonList("Directory not found: " + directory);
        }

        log.info("Reading files from the directory: {}", directory);

        // Expected file extensions
        String[] fileExtensions = {"A001", "A002", "A003", "A004", "A005", "A006"};

        List<File> filesToProcess = new ArrayList<>();
        List<String> missingFiles = new ArrayList<>();

        // Generate and check for all expected files
        for (String extension : fileExtensions) {
            // Use yesterday's date for A001 and A002, today's date for others
            String currentDateString = (extension.equals("A001") || extension.equals("A002")) ? yesterdayDateString : todayDateString;
            String expectedPrefix = reconFileConfig.getFileName() + currentDateString;
            boolean found = false;

            // List all files in the directory and match against the expected pattern
            File[] matchingFiles = directoryFile.listFiles((dir, name) ->
                    name.startsWith(expectedPrefix) && name.endsWith("." + extension)
            );

            if (matchingFiles != null && matchingFiles.length > 0) {
                filesToProcess.addAll(Arrays.asList(matchingFiles));
                found = true;
            }

            if (!found) {
                String expectedFileName = expectedPrefix + "." + extension;
                missingFiles.add(expectedFileName);
            }
        }

        // Process all found files with the original settlementDate
        for (File fileToProcess : filesToProcess) {
            log.info("Processing file: {}", fileToProcess.getAbsolutePath());
            processFile(fileToProcess, originalSettlementDate, allSettlements);
        }

        return missingFiles;
    }

    private void processFile(File fileToProcess, Date settlementDate, List<Mastersetreport> allSettlements) {
        try {
            // Pass the original settlementDate as it is
            List<Mastersetreport> settlements = readNR491_Outgoing1(fileToProcess.getAbsolutePath(), settlementDate);
//            log.info("size1 for {}: {}", fileToProcess.getName(), settlements.size());
            allSettlements.addAll(settlements);

            settlements = readNR491_Outgoing(fileToProcess.getAbsolutePath(), settlementDate);
            log.info("size2 for {}: {}", fileToProcess.getName(), settlements.size());
            allSettlements.addAll(settlements);
        } catch (IOException e) {
            log.error("Error processing file: {}", fileToProcess.getAbsolutePath(), e);
        }
    }

    private EntityResponse<Object> createResponse(String message, int statusCode) {
        EntityResponse<Object> response = new EntityResponse<>();
        response.setMessage(message);
        response.setStatusCode(statusCode);
        return response;
    }




    private List<Mastersetreport> readNR491_Outgoing1(String filePath, Date settlementDate) throws IOException {
        List<Mastersetreport> settlements = new ArrayList<>();
        List<String> lines = Files.readAllLines(Paths.get(filePath));

        List<List<String>> pages = extractPages1(lines);

        for (List<String> page : pages) {
            Mastersetreport report = parsePage1(page, settlementDate);
            if (report != null) {
                settlements.add(report);
            }
        }

        return settlements;
    }

    private List<List<String>> extractPages1(List<String> lines) {
        List<List<String>> pages = new ArrayList<>();
        List<String> currentPage = new ArrayList<>();
        Pattern pagePattern = Pattern.compile("PAGE:\\s*\\d+", Pattern.CASE_INSENSITIVE);

        for (String line : lines) {
            Matcher matcher = pagePattern.matcher(line);
            if (matcher.find()) {
                if (!currentPage.isEmpty()) {
                    pages.add(new ArrayList<>(currentPage));
                    currentPage.clear();
                }
            }
            currentPage.add(line);
        }

        if (!currentPage.isEmpty()) {
            pages.add(currentPage);
        }

        return pages;
    }

    private String extractField1(List<String> block, String fieldName) {
        Pattern pattern1 = Pattern.compile(fieldName + "\\s*:\\s*(.+)");
        Pattern pattern2 = Pattern.compile(fieldName + "\\s+(\\S+)");
        for (String line : block) {
            Matcher matcher1 = pattern1.matcher(line);
            if (matcher1.find()) {
                return matcher1.group(1).trim();
            }
            Matcher matcher2 = pattern2.matcher(line);
            if (matcher2.find()) {
                return matcher2.group(1).trim();
            }
        }
        return null;
    }

    private Mastersetreport parsePage1(List<String> page, Date settlementDate) {
        String fileId = extractField1(page, "FILE ID");
        String reconAmount = extractField1(page, "D0004");
        String reconAmountDetails = extractField1(page, "D0037");
        String sourceAmount = extractField1(page, "SOURCE AMOUNT:");

        Double transAmount = parseDouble(sourceAmount);
        Double reconAmountDouble = parseDouble(reconAmount);


        if (fileId == null || reconAmount == null || reconAmountDetails == null) {
           // log.info("Skipping page due to missing required fields");
            return null;
        }

        return Mastersetreport.builder()
                .transFunc("ERROR")
                .country("N/A")
                .counts(0)
                .reconAmount(transAmount != null ? transAmount : reconAmountDouble)
                .reconAmountDetails(reconAmountDetails)
                .reconCurrencyCode("Rejected Trans")
                .transFee(0.00)
                .transFeeDetails("Rejected Trans")
                .transFeeCurrencyCode("NULL")
                .memberId("Rejected Trans")
                .mystatus("ERROR")
                .fileId(fileId)
                .amount(0.00)
                .reconDate(LocalDateTime.ofInstant(settlementDate.toInstant(), ZoneId.systemDefault()))
                .build();
    }

    private List<Mastersetreport> readNR491_Outgoing(String filePath, Date settlementDate) throws IOException {
        List<Mastersetreport> settlements = new ArrayList<>();
        List<String> lines = Files.readAllLines(Paths.get(filePath));

        List<List<String>> pages = extractPages(lines);

        for (List<String> page : pages) {
            String memberId = extractField(page, "MEMBER ID");
            String fileId = extractField(page, "FILE ID");

            if (fileId != null) {
                List<Mastersetreport> parsedData = parsePage(page, memberId, fileId, settlementDate);
                settlements.addAll(parsedData);
            }
        }

        return settlements;
    }

    private List<List<String>> extractPages(List<String> lines) {
        List<List<String>> pages = new ArrayList<>();
        List<String> currentPage = new ArrayList<>();
        Pattern pagePattern = Pattern.compile("PAGE NO:\\s*\\d+", Pattern.CASE_INSENSITIVE);

        boolean pageStarted = false;
        for (String line : lines) {
            Matcher matcher = pagePattern.matcher(line);
            if (matcher.find()) {
                if (pageStarted && !currentPage.isEmpty()) {
                    pages.add(new ArrayList<>(currentPage));
                    currentPage.clear();
                }
                pageStarted = true;
            }
            if (pageStarted) {
                currentPage.add(line);
            }
        }

        if (!currentPage.isEmpty()) {
            pages.add(currentPage);
        }

        return pages;
    }

    private String extractField(List<String> block, String fieldName) {
        Pattern pattern = Pattern.compile(fieldName + "\\s*:\\s*(.+)");
        for (String line : block) {
//            log.debug("Checking line for {}: {}", fieldName, line);
            Matcher matcher = pattern.matcher(line);
            if (matcher.find()) {
                String extractedValue = matcher.group(1).trim();
//                log.info("Extracted {}: {}", fieldName, extractedValue);
                return extractedValue;
            }
        }
//        log.info("Field  not found in block:");
//        log.info("Field {} not found in block: {}", fieldName, block);
        return null;
    }

    private List<Mastersetreport> parsePage(List<String> page, String memberId, String fileId, Date settlementDate) {
        List<Mastersetreport> settlements = new ArrayList<>();
        String blockContent = String.join("\n", page);

        List<String> blocks = extractBlocks(blockContent);
        for (String block : blocks) {
            List<Mastersetreport> parsedData = parseDataBlock(block, memberId, fileId, settlementDate);
            settlements.addAll(parsedData);
        }

        return settlements;
    }

//    private List<String> extractBlocks(String blockContent) {
//        List<String> blocks = new ArrayList<>();
//        Pattern blockPattern = Pattern.compile(
//                "------------ --------------- --- -------- -------------------------- ------- ----------------------- -------",
//                Pattern.DOTALL
//        );
//        Matcher matcher = blockPattern.matcher(blockContent);
//
//        int firstIndex = -1;
//        int lastIndex = -1;
//        while (matcher.find()) {
//            if (firstIndex == -1) {
//                firstIndex = matcher.start();
//            }
//            lastIndex = matcher.end();
//        }
//
//        if (firstIndex != -1 && lastIndex != -1) {
//            String block = blockContent.substring(firstIndex, lastIndex);
//            blocks.add(block);
//        }
//
//        return blocks;
//    }

    private List<String> extractBlocks(String blockContent) {
        List<String> blocks = new ArrayList<>();
        Pattern blockPattern = Pattern.compile(
                "------------ --------------- --- -------- -------------------------- ------- ----------------------- -------",
                Pattern.DOTALL
        );
        Matcher matcher = blockPattern.matcher(blockContent);

        int firstIndex = -1;
        int lastIndex = -1;

        while (matcher.find()) {
            if (firstIndex == -1) {
                firstIndex = matcher.start();  // Capture the start of the first block
            } else {
                lastIndex = matcher.start();  // Capture the start of the next block (end of the current one)
                String block = blockContent.substring(firstIndex, lastIndex);
                blocks.add(block);
                firstIndex = lastIndex;  // Start the next block
            }
        }

        // Handle the last block if no ending separator is found
        if (firstIndex != -1) {
            String block = blockContent.substring(firstIndex).trim();
            if (!block.isEmpty()) {
                blocks.add(block);
            }
        }

        return blocks;
    }


    private List<Mastersetreport> parseDataBlock(String block, String memberId, String fileId, Date settlementDate) {
        List<Mastersetreport> postings = new ArrayList<>();

//        log.info("Processing block:\n{}", block);

        String[] lines = block.split("\n");
        String transFunc = "";
        boolean includeCB = false;
        boolean checkCB = false;

        Pattern pattern = Pattern.compile(
                "(\\S.+?)\\s+(\\d+)\\s+([\\d,\\.]+)\\s+(CR|DR)\\s+(\\S{3}-\\w+)\\s+([\\d,\\.]+)\\s+(CR|DR)\\s+(\\S{3}-\\w*|\\s*-)"
        );

        for (String line : lines) {
            Matcher matcher = pattern.matcher(line);
            if (matcher.find()) {
                transFunc = matcher.group(1).trim();

                if (transFunc.contains("FIRST C/B")) {
                    checkCB = true;
                } else if (transFunc.startsWith("FIRST PRES.") || transFunc.startsWith("FEE")) {
                    checkCB = false;
                }

                if (checkCB && !includeCB) {
                    includeCB = true;
                } else if (!checkCB && includeCB) {
                    includeCB = false;
                }

                if (includeCB) {
                    transFunc = "C/B " + transFunc;
                }

                if (transFunc.toUpperCase().contains("SUBTOTAL") || transFunc.toUpperCase().contains("TOTAL")) {
                    log.debug("Skipping line with SUBTOTAL or TOTAL in transFunc: {}", line);
                    continue;
                }



                Double amount = 0.0;

                String counts = matcher.group(2);
                String reconAmount = matcher.group(3);
                String reconAmountDetails = matcher.group(4);
                String reconCurrencyCode = matcher.group(5);
                String transFee = matcher.group(6);
                String transFeeDetails = matcher.group(7);
                String transFeeCurrencyCode = matcher.group(8);

                Double reconAmountDouble = parseDouble(reconAmount);
                Double transFeeDouble = parseDouble(transFee);


                if (reconAmountDetails.equals("DR") && transFeeDetails.equals("DR")) {
                    amount = (reconAmountDouble - transFeeDouble);
                } else if (reconAmountDetails.equals("DR") && transFeeDetails.equals("CR")) {
                    amount = (reconAmountDouble + transFeeDouble);
                } else if (reconAmountDetails.equals("CR") && transFeeDetails.equals("CR")) {
                    amount = (reconAmountDouble - transFeeDouble);
                } else if (reconAmountDetails.equals("CR") && transFeeDetails.equals("DR")) {
                    amount = (reconAmountDouble + transFeeDouble);
                }
                String mystatus ="NULL";
                if(transFunc.contains("PURCHASE")){
                    mystatus= "PURCHASE";
                }
                if(transFunc.contains("CREDIT")){
                    mystatus= "CREDIT";
                }
                if(transFunc.contains("PAYM")){
                    mystatus= "PAYMENT";
                }
                if(transFunc.contains("RVSL")){
                    mystatus= "REVERSAL";
                }
                if(transFunc.contains("ATM")){
                    mystatus= "ATM";
                }
                if(transFunc.contains("FEE COL")  && transFunc.contains("DR")){
                    mystatus= "FEE COL DR";
                }
                if(transFunc.contains("SEC. PRES")){
                    mystatus= "SEC PRES";
                }
                if(transFunc.contains("ATM") && transFunc.contains("RVSL")){
                    mystatus= "ATM REVERSAL";

                }
                if(transFunc.contains("FEE COL") && transFunc.contains("CR")){
                    mystatus= "FEE COL CR";
                }

                if(transFunc.contains("FEE COL") && transFunc.contains("CR") && transFunc.contains("MBG")){
                    mystatus= "MBG FEE";
                }
                if(transFunc.contains("FEE COL") && transFunc.contains("CR") && reconCurrencyCode.contains("840-USD")  && !transFunc.contains("MBG")  && amount > 500){
                    mystatus= "INVOICE";
                }


                amount = round(amount, 2);


                Mastersetreport report = Mastersetreport.builder()
                        .transFunc(transFunc)
                        .counts(Integer.parseInt(counts))
                        .reconAmount(reconAmountDouble)
                        .reconAmountDetails(reconAmountDetails)
                        .reconCurrencyCode(reconCurrencyCode)
                        .transFee(transFeeDouble)
                        .transFeeDetails(transFeeDetails)
                        .transFeeCurrencyCode(transFeeCurrencyCode)
                        .memberId(memberId)
                        .mystatus(mystatus)
                        .fileId(fileId)
                        .amount(amount)
                        .reconDate(LocalDateTime.ofInstant(settlementDate.toInstant(), ZoneId.systemDefault()))
                        .build();
                postings.add(report);
            } else {
                log.debug("No match for line: {}", line);
            }
        }

        return postings;
    }

    private Double round(Double value, int places) {
        if (places < 0) throw new IllegalArgumentException();

        BigDecimal bd = BigDecimal.valueOf(value);
        bd = bd.setScale(places, RoundingMode.HALF_UP);
        return bd.doubleValue();
    }

    private Double parseDouble(String value) {
        if (value == null || value.trim().isEmpty()) {
            return 0.0;
        }
        try {
            return Double.parseDouble(value.replace(",", ""));
        } catch (NumberFormatException e) {
            log.error("Failed to parse double value: {}", value, e);
            return 0.0;
        }
    }


}