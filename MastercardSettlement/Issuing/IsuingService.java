package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Issuing;

import co.ke.emtechhousee.emtr.DTO.EntityResponse;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileRepository;
import co.ke.emtechhousee.emtr.Utils.DatesCalculator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class IsuingService {
    @Autowired
    MastersetIssuingRepo mastersetIssuingRepo;
    @Autowired
    DatesCalculator datesCalculator;
    @Autowired
    ReconFileRepository reconFileRepository;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyMMdd");
    public EntityResponse<Object> processIssuing(Date settlementDate) {
        // Convert to LocalDate
//        LocalDate localSettlementDate = convertToLocalDateViaInstant(settlementDate);
        LocalDate nextDate = settlementDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDate().plusDays(1);
        Date nextDatetouse = Date.from(nextDate.atStartOfDay(ZoneId.systemDefault()).toInstant());

        // Fetch ReconFileConfig early
        Optional<ReconFileConfig> reconFileConfigOpt = reconFileRepository.findByReconTypeAndFileType("MASTERCARD_SETTLEMENT", "ISSUING");
        if (!reconFileConfigOpt.isPresent()) {
            log.error("ReconFileConfig not found for MASTERCARD_SETTLEMENT and ISSUING.");
            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("ReconFileConfig not found.");
            response.setStatusCode(404);
            return response;
        }

        ReconFileConfig reconFileConfig = reconFileConfigOpt.get();
        String fileDatePattern = reconFileConfig.getFileDateFormat();      // e.g., "yyyyMMdd"
        String displayDatePattern = reconFileConfig.getFileDateFormat(); // e.g., "dd-MMM-yyyy"
        String directoryPath = reconFileConfig.getLocalFilePath();

        if (fileDatePattern == null || displayDatePattern == null || directoryPath == null) {
            log.error("Invalid ReconFileConfig: missing format or directory path.");
            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("Invalid ReconFileConfig: missing format or path.");
            response.setStatusCode(500);
            return response;
        }

        // Determine relevant dates
        List<LocalDate> requiredDates = new ArrayList<>();
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(settlementDate);

        boolean isMonday = calendar.get(Calendar.DAY_OF_WEEK) == Calendar.MONDAY;
        requiredDates.add(nextDate);

        if (isMonday) {
            Calendar tempCalendar = (Calendar) calendar.clone();
            tempCalendar.add(Calendar.DAY_OF_MONTH, -1);
            requiredDates.add(convertToLocalDateViaInstant(tempCalendar.getTime()));
            tempCalendar.add(Calendar.DAY_OF_MONTH, 1);
            requiredDates.add(convertToLocalDateViaInstant(tempCalendar.getTime()));
        }



        // Prepare list of date strings for filename and logging
        List<String> formattedDateStrings = new ArrayList<>();
        for (LocalDate date : requiredDates) {
            Date javaDate = Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
            formattedDateStrings.add(datesCalculator.customDateFormat(javaDate, fileDatePattern));
        }

        List<File> matchingFiles = new ArrayList<>();

        for (String formattedDate : formattedDateStrings) {
            String expectedFileName = reconFileConfig.getFileName() + formattedDate.toUpperCase() + reconFileConfig.getFileExtension();
            String fullFilePath = directoryPath + expectedFileName;

            log.info("Looking for file with name: {}", fullFilePath);
            File dir = new File(directoryPath);
            File[] foundFiles = dir.listFiles((dir1, name) -> name.equals(expectedFileName));

            if (foundFiles == null || foundFiles.length == 0) {
                log.warn("No file found with the name: {}", fullFilePath);
                // Continue, some files might be optional
            } else {
                matchingFiles.add(foundFiles[0]);
            }
        }

        if (matchingFiles.isEmpty()) {
            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("No required MC Inward Clearing files found for dates: " +
                    String.join(", ", formattedDateStrings));
            response.setStatusCode(404);
            return response;
        }

        try {
            List<MastersetIssuing> allPosSettlements = new ArrayList<>();

            for (File matchingFile : matchingFiles) {
                log.info("Found matching file: {}", matchingFile.getName());
                List<MastersetIssuing> posSettlements = readNR491_Outgoing(matchingFile.getPath(), settlementDate);
                allPosSettlements.addAll(posSettlements);
            }

            log.info("Total size of settlements: {}", allPosSettlements.size());



            mastersetIssuingRepo.saveAll(allPosSettlements);

            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("NR491 files processed successfully.");
            response.setStatusCode(200);
            return response;

        } catch (IOException e) {
            log.error("Error processing NR491_Outgoing files: ", e);
            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("Error processing NR491_Outgoing files.");
            response.setStatusCode(500);
            return response;
        }
    }
    //            Set<String> missingFileIds = validateRequiredFileIds(allPosSettlements, settlementDate);
//            if (missingFileIds.size() > 2) {
//                EntityResponse<Object> response = new EntityResponse<>();
//                response.setMessage("Issuing Missing file IDs: " + String.join(", ", missingFileIds));
//                response.setStatusCode(400);
//                return response;
//            }

    private Set<String> validateRequiredFileIds(List<MastersetIssuing> posSettlements, Date settlementDate) {
        LocalDate localSettlementDate = convertToLocalDateViaInstant(settlementDate);
        Set<String> requiredFileIds = generateRequiredFileIds(localSettlementDate);

        Set<String> foundFileIds = new HashSet<>();
        for (MastersetIssuing issuing : posSettlements) {
            foundFileIds.add(issuing.getFileId());
        }

        // Count how many required file IDs are found
        int foundCount = 0;
        for (String fileId : requiredFileIds) {
            if (foundFileIds.contains(fileId)) {
                foundCount++;
            }
        }

        // If at least 4 out of 5 are found, validation is successful
        if (foundCount >= 4) {
            return Collections.emptySet(); // No missing file IDs
        } else {
            // Return the missing file IDs
            requiredFileIds.removeAll(foundFileIds);
            return requiredFileIds;
        }
    }
    private Set<String> generateRequiredFileIds(LocalDate settlementDate) {
        Set<String> fileIds = new HashSet<>();

        // Check if the settlement date is a Monday
        if (settlementDate.getDayOfWeek() == DayOfWeek.MONDAY) {
            // Generate IDs for Monday, Sunday, and Saturday
            LocalDate sunday = settlementDate.minusDays(1);
            LocalDate saturday = settlementDate.minusDays(2);

            fileIds.addAll(generateFileIdsForDate(settlementDate));
            fileIds.addAll(generateFileIdsForDate(sunday));
            fileIds.addAll(generateFileIdsForDate(saturday));
        } else {
            // Generate IDs only for the settlement date
            fileIds.addAll(generateFileIdsForDate(settlementDate));
        }

        return fileIds;
    }

    private Set<String> generateFileIdsForDate(LocalDate date) {
        String dateString = date.format(DATE_FORMAT);
        return Set.of(
                "001-" + dateString + "-00000012680-04401",
                "001-" + dateString + "-00000012680-05501",
                "001-" + dateString + "-00000012680-06601",
                "001-" + dateString + "-00000012680-99301",
                "001-" + dateString + "-00000012680-03301",
                "001-" + dateString + "-00000012680-01301",
                "001-" + dateString + "-00000012680-02301"
        );
    }



    private List<MastersetIssuing> readNR491_Outgoing(String filePath, Date settlementDate) throws IOException {
        List<MastersetIssuing> posSettlements = new ArrayList<>();
        List<String> lines = Files.readAllLines(Paths.get(filePath));

        if (lines.isEmpty()) {
            log.warn("File is empty: {}", filePath);
            return posSettlements;
        }

        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.trim().isEmpty()) continue;

            MastersetIssuing pos = parseLine(line, settlementDate);
            if (pos != null) {
                posSettlements.add(pos);
            }
        }

        return posSettlements;
    }

    private MastersetIssuing parseLine(String line, Date settlementDate) {
        String[] valuesArray = line.split("~", -1);
        List<String> values = Arrays.asList(valuesArray);

        log.debug("Parsed values: {}", values);

        if (values.size() < 31) {
            log.warn("Line has fewer fields than expected ({} < 31): {}", values.size(), line);
            return null;
        }

        return createMastersetIssuing(values, settlementDate);
    }

    private MastersetIssuing createMastersetIssuing(List<String> values, Date settlementDate) {
        LocalDate localSettlementDate = convertToLocalDateViaInstant(settlementDate);
//        Set<String> requiredFileIds = generateRequiredFileIds(localSettlementDate);

//        if (values.size() <= 27 || !requiredFileIds.contains(values.get(27))) {
//            log.warn("Invalid or missing fileId at index 27: {}", values.size() > 27 ? values.get(27) : "N/A");
//            return null;
//        }

        String explanation = "OTHERS";
        String type = null;

        try {
            String transType = values.get(1);
            String requestCategory = values.get(2);
            String transCurr = values.get(5);
            String settlCurr = values.get(9);
            String targetNumber = values.get(3);

            if (("ATM".equals(transType) || "Retail".equals(transType)) && "Advice".equals(requestCategory)) {
                explanation = "NORMAL";
            }
            if (explanation.equals("NORMAL") && transType.equals("ATM")) {
                explanation = "NORMAL ATM";
            }
            if (explanation.equals("OTHERS") && requestCategory.equals("Reversal") && transType.equals("ATM")) {
                explanation = "ATM REVERSAL";
            }
            if (explanation.equals("OTHERS") && requestCategory.equals("Reversal") && transType.equals("Credit")) {
                explanation = "CREDIT REVERSAL";
            }
            if (explanation.equals("OTHERS") && requestCategory.trim().equals("Reversal") && transType.equals("Retail")) {
                explanation = "RETAIL REVERSAL";
            }
            if (explanation.equals("OTHERS") && transType.trim().equals("Retail 2Prs")) {
                explanation = "2PRS";
            }
            if (explanation.equals("OTHERS") && transType.trim().equals("Retail Cbk")) {
                explanation = "CBK";
            }
            if (explanation.equals("OTHERS") && transType.trim().equals("ATM")) {
                explanation = "ATM";
            }
            if (explanation.equals("OTHERS") && transType.trim().equals("Credit")) {
                explanation = "CREDIT";
            }
            if (explanation.equals("OTHERS") && transType.equals("Rejected Item")) {
                explanation = "REJECTED";
            }
            if (explanation.equals("OTHERS") && transType.equals("Notif Pre Credit Item")) {
                explanation = "NotifPreCredit";
            }


            switch (settlCurr) {

                case "834":
                    settlCurr = "TZS";
                    break;

                case "404":
                    settlCurr = "KES";
                    break;
                case "800":
                    settlCurr = "UGX";
                    break;
                case "840":
                    settlCurr = "USD";
                    break;
                case "646":
                    settlCurr = "RWF";
                    break;

                default:
                    break;
            }

            switch (transCurr) {

                case "834":
                    transCurr = "TZS";
                    break;

                case "404":
                    transCurr = "KES";
                    break;
                case "800":
                    transCurr = "UGX";
                    break;
                case "840":
                    transCurr = "USD";
                    break;
                case "646":
                    transCurr = "RWF";
                    break;

                default:
                    break;
            }

            if ("KES".equalsIgnoreCase(transCurr.trim()) && "KES".equalsIgnoreCase(settlCurr.trim())) {
                type = "LOCAL";
            }
            if ("RWF".equalsIgnoreCase(transCurr.trim()) && "USD".equalsIgnoreCase(settlCurr.trim())) {
                type = "RWANDA";
            }
            if ("KES".equalsIgnoreCase(transCurr.trim()) && "USD".equalsIgnoreCase(settlCurr.trim()) && type == null) {
                type = "KENYA";
            }
            if (targetNumber.startsWith("516229") && type == null) {
                type = "INTERNATIONAL-NO";
            }
            if (type == null) {
                type = "INTERNATIONAL-YES";
            }
            if (targetNumber.startsWith("519896")) {
                type = "RWANDA";
            }
            if ("RWANDA".equals(type) && !targetNumber.startsWith("519896")) {
                type = "CONGO";
            }
            List<String> congoPrefixes = Arrays.asList("550980", "545427", "530787", "5454", "528065");
            for (String prefix : congoPrefixes) {
                if (targetNumber.startsWith(prefix)) {
                    type = "CONGO";
                    break;
                }
            }
            if (targetNumber.startsWith("523523") && "KES".equalsIgnoreCase(transCurr.trim()) && "USD".equalsIgnoreCase(settlCurr.trim())) {
                type = "KENYA";
            }
            if (targetNumber.startsWith("523523") && "KES".equalsIgnoreCase(transCurr.trim()) && "KES".equalsIgnoreCase(settlCurr.trim())) {
                type = "LOCAL";
            }
            if ("CONGO".equals(type) && targetNumber.startsWith("519601")) {
                type = "KENYA";
            }
            Double transAmount = parseAmount(values.get(4));
            Double settlAmount = parseAmount(values.get(8));

            return MastersetIssuing.builder()
                    .acqRefNumber(values.get(0))
                    .transType(transType)
                    .requestCategory(requestCategory)
                    .targetNumber(targetNumber)
                    .transAmount(transAmount)
                    .tCurr(transCurr)
                    .transDetails(values.get(6))
                    .mcc(values.get(7))
                    .settlAmount(settlAmount)
                    .sCurr(settlCurr)
                    .authCode(values.get(10))
                    .postingDate(values.get(11))
                    .transDate(values.get(12))
                    .sourceNumber(values.get(13))
                    .ecMtid(values.get(14))
                    .ecFuncCode(values.get(15))
                    .ecFmtCode(values.get(16))
                    .transCountry(values.get(17))
                    .reasonCd(values.get(18))
                    .docInd(values.get(19))
                    .reasonDetails(values.get(20))
                    .fxSettlDate(values.get(21))
                    .issRefNumber(values.get(22))
                    .retRefNumber(values.get(23))
                    .targetBinId(values.get(24))
                    .postingStatus(values.get(25))
                    .outwardStatus(values.get(26))
                    .fileId(values.get(27))
                    .batchId(values.get(28))
                    .creationDate(values.get(29))
                    .transLevel(values.get(30))
                    .reconDate(LocalDateTime.ofInstant(settlementDate.toInstant(), ZoneId.systemDefault()))
                    .explanation(explanation)
                    .type(type)
                    .amount(transAmount)
                    .amount1(transAmount)
                    .build();
        } catch (IndexOutOfBoundsException e) {
            log.error("Error parsing values (size: {}): {}", values.size(), values, e);
            return null;
        } catch (NumberFormatException e) {
            log.error("Error parsing numeric values: {}", values, e);
            return null;
        }
    }

    private Double parseAmount(String amount) {
        try {
            return Double.parseDouble(amount.replace(",", ""));
        } catch (NumberFormatException e) {
            log.error("Error parsing amount: {}", amount, e);
            throw e;
        }
    }

//    private Set<String> generateRequiredFileIds(LocalDate settlementDate) {
//        Set<String> fileIds = new HashSet<>();

        // Generate file IDs for the day before, same day, and day after
        //LocalDate dayBefore = settlementDate.minusDays(1);
        //LocalDate dayAfter = settlementDate.plusDays(1);

//        fileIds.addAll(generateFileIdsForDate(dayBefore));
//        fileIds.addAll(generateFileIdsForDate(settlementDate));
//        fileIds.addAll(generateFileIdsForDate(dayAfter));

//        return fileIds;
//    }

//    private Set<String> generateFileIdsForDate(LocalDate date) {
//        String dateString = date.format(DATE_FORMAT);
//        return Set.of(
//                "001-" + dateString + "-00000012680-04401",
//                "001-" + dateString + "-00000012680-05501",
//                "001-" + dateString + "-00000012680-06601",
//                "001-" + dateString + "-00000012680-99301",
//                "001-" + dateString + "-00000012680-03301",
//                "001-" + dateString + "-00000012680-01301",
//                "001-" + dateString + "-00000012680-02301"
//        );
//    }

    private LocalDate convertToLocalDateViaInstant(Date dateToConvert) {
        return dateToConvert.toInstant()
                .atZone(ZoneId.systemDefault())
                .toLocalDate();
    }

//    private Set<String> validateRequiredFileIds(List<MastersetIssuing> posSettlements, Date settlementDate) {
//        LocalDate localSettlementDate = convertToLocalDateViaInstant(settlementDate);
////        Set<String> requiredFileIds = generateRequiredFileIds(localSettlementDate);
//
//        Set<String> foundFileIds = new HashSet<>();
//        for (MastersetIssuing issuing : posSettlements) {
//            foundFileIds.add(issuing.getFileId());
//        }
//
//        // Count how many required file IDs are found
//        int foundCount = 0;
//        for (String fileId : requiredFileIds) {
//            if (foundFileIds.contains(fileId)) {
//                foundCount++;
//            }
//        }
//
//        // Total required fileIds = 7 per day * 3 days = 21
//        // Require at least 4 fileIds to be present (adjust this threshold as needed)
//        if (foundCount >= 4) {
//            return Collections.emptySet(); // No missing file IDs
//        } else {
//            requiredFileIds.removeAll(foundFileIds);
//            return requiredFileIds;
//        }
//    }
}