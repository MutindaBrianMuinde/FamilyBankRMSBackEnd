

package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.POS;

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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class PosService {
    @Autowired
    MastersetposRepo mastersetposRepo;
    @Autowired
    DatesCalculator datesCalculator;
    @Autowired
    ReconFileRepository reconFileRepository;

    public EntityResponse<Object> processPoss(Date settlementDate) {
        // Convert to LocalDate
        LocalDate localSettlementDate = convertToLocalDateViaInstant(settlementDate);

        try {
            // Fetch ReconFileConfig first
            Optional<ReconFileConfig> reconFileConfigOpt = reconFileRepository.findByReconTypeAndFileType("MASTERCARD_SETTLEMENT", "POS");
            if (!reconFileConfigOpt.isPresent()) {
                log.error("ReconFileConfig not found for MASTERCARD_SETTLEMENT and POS.");
                EntityResponse<Object> response = new EntityResponse<>();
                response.setStatusCode(500);
                response.setMessage("ReconFileConfig not found for MASTERCARD_SETTLEMENT and POS.");
                return response;
            }

            ReconFileConfig reconFileConfig = reconFileConfigOpt.get();
            String directoryPath = reconFileConfig.getLocalFilePath();
            String fileDatePattern = reconFileConfig.getFileDateFormat();      // e.g., "yyyyMMdd"
            String displayDatePattern = reconFileConfig.getFileDateFormat(); // e.g., "yyyy-MM-dd"

            if (fileDatePattern == null || displayDatePattern == null || directoryPath == null) {
                log.error("Invalid ReconFileConfig: missing format or directory path.");
                EntityResponse<Object> response = new EntityResponse<>();
                response.setMessage("Invalid ReconFileConfig: missing format or path.");
                response.setStatusCode(500);
                return response;
            }

            // Prepare relevant dates
            List<LocalDate> requiredDates = new ArrayList<>();
            Calendar calendar = Calendar.getInstance();
            calendar.setTime(settlementDate);

            requiredDates.add(localSettlementDate); // Always include current date

            if (calendar.get(Calendar.DAY_OF_WEEK) == Calendar.MONDAY) {
                calendar.add(Calendar.DAY_OF_MONTH, -1);
                requiredDates.add(convertToLocalDateViaInstant(calendar.getTime())); // Sunday
                calendar.add(Calendar.DAY_OF_MONTH, -1);
                requiredDates.add(convertToLocalDateViaInstant(calendar.getTime())); // Saturday
            }

            List<String> dateStrings = new ArrayList<>();
            List<String> dbDateStrings = new ArrayList<>();

            for (LocalDate date : requiredDates) {
                Date javaDate = Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
                dateStrings.add(datesCalculator.customDateFormat(javaDate, fileDatePattern));
                String dbSafeDatePattern = "yyyy-MM-dd";
                dbDateStrings.add(datesCalculator.customDateFormat(javaDate, dbSafeDatePattern));

            }

            Set<String> combinedDbFileIds = new HashSet<>();
            List<String> missingFiles = new ArrayList<>();
            Set<String> combinedFoundFileIds = new HashSet<>();
            List<Mastersetpos> combinedPosSettlements = new ArrayList<>();

            // Fetch DB file IDs for all relevant dates
            for (String dbDateString : dbDateStrings) {
                List<String> dbFileIds = mastersetposRepo.findDistinctFileIdsByTelcomAndReconDate(dbDateString);
                List<String> normalizedDbFileIds = dbFileIds.stream()
                        .map(this::normalizeFileId)
                        .distinct()
                        .collect(Collectors.toList());
                combinedDbFileIds.addAll(normalizedDbFileIds);
            }

            if (combinedDbFileIds.isEmpty()) {
                log.error("No file IDs found in DB for dates: {}", String.join(", ", dbDateStrings));
                EntityResponse<Object> response = new EntityResponse<>();
                response.setStatusCode(404);
                response.setMessage("No file IDs found in DB for dates: " + String.join(", ", dbDateStrings));
                return response;
            }

            // Process all files by date
            for (String dateString : dateStrings) {
                String fileNamePrefix = reconFileConfig.getFileName() + dateString.toUpperCase();
                log.info("Looking for files starting with: {}", fileNamePrefix);

                File dir = new File(directoryPath);
                log.warn("File directory path: {}", directoryPath);

                File[] matchingFiles = dir.listFiles((dir1, name) -> name.startsWith(fileNamePrefix));

                if (matchingFiles == null || matchingFiles.length == 0) {
                    log.warn("No matching files found for date: {}", dateString);
                    missingFiles.add(dateString);
                } else {
                    for (File file : matchingFiles) {
                        List<String> dbFileIdsList = new ArrayList<>(combinedDbFileIds);
                        LocalDate fileDate = LocalDate.parse(dateString, DateTimeFormatter.ofPattern(fileDatePattern));
                        Date fileSettlementDate = Date.from(fileDate.atStartOfDay(ZoneId.systemDefault()).toInstant());

                        List<Mastersetpos> filePosSettlements = readNR491_Outgoing(file.getPath(), fileSettlementDate, dbFileIdsList);
                        combinedPosSettlements.addAll(filePosSettlements);
                        System.out.println("pos before normalizing "+ filePosSettlements.size());

                        List<String> fileIdsFromFile = filePosSettlements.stream()
                                .map(pos -> normalizeFileId(pos.getFileId()))
                                .distinct()
                                .collect(Collectors.toList());
                        combinedFoundFileIds.addAll(fileIdsFromFile);
                    }
                }
            }

            if (combinedPosSettlements.isEmpty()) {
                log.warn("No POS settlement data found for dates: {}", String.join(", ", dateStrings));
                EntityResponse<Object> response = new EntityResponse<>();
                response.setStatusCode(404);
                response.setMessage("No POS settlement data found for dates: " + String.join(", ", dateStrings));
                return response;
            }

            log.info("Combined found normalized file IDs: {}", combinedFoundFileIds);

            // Validate all DB file IDs are found in files
            for (String dbFileId : combinedDbFileIds) {
                if (!combinedFoundFileIds.contains(dbFileId)) {
                    log.error("Missing file ID: {}", dbFileId);
                    EntityResponse<Object> response = new EntityResponse<>();
                    response.setStatusCode(400);
                    response.setMessage("File ID missing from combined files: " + dbFileId);
                    return response;
                }
            }

            // Save all processed settlements
            mastersetposRepo.saveAll(combinedPosSettlements);
            System.out.println("Saved pos trans are " + combinedPosSettlements.size());

            EntityResponse<Object> response = new EntityResponse<>();
            response.setStatusCode(200);
            response.setMessage("POS files processed successfully for dates: " + String.join(", ", dateStrings));
            return response;

        } catch (Exception e) {
            log.error("Error processing POS files.", e);
            EntityResponse<Object> response = new EntityResponse<>();
            response.setStatusCode(500);
            response.setMessage("Error processing POS files: " + e.getMessage());
            return response;
        }
    }


    private String normalizeFileId(String fileId) {
        return fileId.replaceAll("[-/\\s]", "");
    }

    private List<Mastersetpos> readNR491_Outgoing(String filePath, Date settlementDate, List<String> dbFileIds) throws IOException {
        List<Mastersetpos> posSettlements = new ArrayList<>();
        List<String> lines = Files.readAllLines(Paths.get(filePath));

        if (lines.isEmpty()) {
            log.warn("File {} is empty", filePath);
            return posSettlements;
        }

        // Validate header
        String headerLine = lines.get(0);
        String[] headers = headerLine.split("~", -1);
        int expectedFieldCount = 32; // Based on the provided document's header
        if (headers.length != expectedFieldCount) {
            log.error("Invalid header format in file {}: expected {} fields, got {}", filePath, expectedFieldCount, headers.length);
            return posSettlements;
        }

        // Process data lines
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.trim().isEmpty()) {
                continue; // Skip empty lines
            }

            Mastersetpos pos = parseLine(line, settlementDate);


            if (pos != null) {
                String fileId = normalizeFileId(pos.getFileId());
                if (dbFileIds.contains(fileId)) {
                    posSettlements.add(pos);
                } else {
                    log.debug("File ID {} not found in dbFileIds, skipping", fileId);
                }
            }
        }

        return posSettlements;
    }

    private Mastersetpos parseLine(String line, Date settlementDate) {
        String[] values = line.split("~", -1);
        int expectedFieldCount = 32; // Match header field count
        if (values.length != expectedFieldCount) {
            log.error("Invalid line format: expected {} fields, got {}. Line: {}", expectedFieldCount, values.length, line);
            return null;
        }

        return createMastersetpos(Arrays.asList(values), settlementDate);
    }

    private Mastersetpos createMastersetpos(List<String> values, Date settlementDate) {
        String explanation = "OTHERS";
        String type = null;

        try {
            String requestCategory = values.get(2);
            String transType = values.get(1);
            String transCurr = values.get(5);
            String settlCurr = values.get(9);
            String transCountry = values.get(17);


            if ("Advice".equals(requestCategory) && "Retail".equals(transType)) {
                explanation = "NORMAL";
            }
            if (explanation.equals("OTHERS") && requestCategory.equals("Adjustment")) {
                explanation = "ADJUSTMENT";
            }
            if (explanation.equals("OTHERS") && requestCategory.equals("Reversal")) {
                explanation = "REVERSAL";
            }
            if (explanation.equals("OTHERS") && transType.equals("Credit")) {
                explanation = "CREDIT";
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

            if ("KES".equals(transCurr) && "KES".equals(settlCurr)) {
                type = "LOCAL";
            }

            if (type == null) {
                switch (transCountry) {
                    case "ZAR":
                        type = "CONGO";
                        break;
                    case "TANZANIA, UNITED REPUBLIC OF":
                        type = "TANZANIA";
                        break;

                    case "KEN":
                        type = "KENYA";
                        break;
                    case "TZA":
                        type = "TANZANIA";
                        break;
                    case "SSD":
                        type = "REPUBLIC OF SOUTH SUDAN";
                        break;
                    case "UGA":
                        type = "uganda";
                        break;
                    case "RWA":
                        type = "RWANDA";
                        break;


                    default:
                        type = transCountry;
                        break;
                }
            }


            Double transAmount = parseAmount(values.get(4));
            Double settlAmount = parseAmount(values.get(8));
            return Mastersetpos.builder()
                    .acqRefNumber(values.get(0))
                    .transType(transType)
                    .requestCategory(requestCategory)
                    .targetNumber(values.get(3))
                    .transAmount(transAmount)
                    .transCurr(transCurr)
                    .transDetails(values.get(6))
                    .mcc(values.get(7))
                    .settlAmount(settlAmount)
                    .settlCurr(settlCurr)
                    .authCode(values.get(10))
                    .postingDate(values.get(11))
                    .transDate(values.get(12))
                    .sourceNumber(values.get(13))
                    .ecMtid(values.get(14))
                    .ecFuncCode(values.get(15))
                    .ecTmtCode(values.get(16))
                    .transCountry(transCountry)
                    .reasonCd(values.get(18))
                    .docInd(values.get(19))
                    .reasonDetails(values.get(20))
                    .fxSettleDate(values.get(21))
                    .issRefNumber(values.get(22))
                    .retRefNumber(values.get(23))
                    .targetBinId(values.get(24))
                    .postingStatus(values.get(25))
                    .outwardStatus(values.get(26))
                    .fileId(values.get(27))
                    .batchId(values.get(28))
                    .creationDate(values.get(29))
                    .transLeve(values.get(30))
                    .reconDate(LocalDateTime.ofInstant(settlementDate.toInstant(), ZoneId.systemDefault()))
                    .explanation(explanation)
                    .type(type)
                    .build();
        } catch (IndexOutOfBoundsException e) {
            log.error("Error parsing values: {}", values, e);
            return null;
        }
    }

    private Double parseAmount(String amount) {
        try {
            return Double.parseDouble(amount.replace(",", "").trim());
        } catch (NumberFormatException e) {
            log.error("Error parsing amount: {}", amount, e);
            throw e;
        }
    }

    private LocalDate convertToLocalDateViaInstant(Date dateToConvert) {
        return dateToConvert.toInstant()
                .atZone(ZoneId.systemDefault())
                .toLocalDate();
    }
}