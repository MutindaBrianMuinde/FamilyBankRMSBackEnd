package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.AuthenticationModule.Security.jwt.CurrentUserContext;
import co.ke.emtechhousee.emtr.CardsRecon.GeneralVisa.GeneralVisaThirdparty;
import co.ke.emtechhousee.emtr.CardsRecon.KenswitchAcquiring.KenswitchAcquiring;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.SetMgt;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.SetMgtRepo;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.SetService;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.IP142110.Ip142110Service;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Invoice.MastersetinvoiceService;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.InwardClearing.InwardClearingService;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Issuing.IsuingService;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.POS.PosService;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Report.Mastersetreport;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Report.MastersetreportRepo;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Report.MastersetreportService;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.TQR4.Tqr4Service;
import co.ke.emtechhousee.emtr.DTO.Analytics;
import co.ke.emtechhousee.emtr.DTO.EntityResponse;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileRepository;
import co.ke.emtechhousee.emtr.Utils.DatesCalculator;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.StringHelper;
import co.ke.emtechhousee.emtr.Utils.datamappings.ExecutionPlan.ExecutionGroup;
import co.ke.emtechhousee.emtr.Utils.datamappings.MigratorFileReaders.MigratorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import javax.transaction.Transactional;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.text.DecimalFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class MastersetAtmService {
    @Autowired
    SetService setService;
    @Autowired
    AuditTrailProvider audit;
    @Autowired
    SetMgtRepo setMgtRepo;
    @Autowired
    private DatesCalculator dateCalculator;
    @Autowired
    DatesCalculator datesCalculator;
    @Autowired
    MastersetAtmPostingRepo mastersetAtmPostingRepo;
    @Autowired
    MastersetAtmTransactionsRepo mastersetAtmTransactionsRepo;
    @Autowired
    PosService posService;
    @Autowired
    IsuingService isuingService;
    @Autowired
    MigratorService migratorService;
    @Autowired
    MastersetreportService mastersetreportService;
    @Autowired
    ReconFileRepository reconFileRepository;
    @Autowired
    Ip142110Service ip142110Service;
    @Autowired
    Tqr4Service tqr4Service;
    @Autowired
    InwardClearingService inwardClearingService;
    @Autowired
    MastersetinvoiceService mastersetinvoiceService;
    @Autowired
    MastersetreportRepo mastersetreportRepo;

    public EntityResponse initiate(Date date) throws IOException {

        EntityResponse response = new EntityResponse();
        String reconName = "MASTERCARD_SETTLEMENT";
        SetMgt reconMgt = setService.keepAirtimeReconRecord(reconName, date);
        ReconMgt reconMgt1 = setService.keepAirtimeReconRecord1(reconName, date);

        if (reconMgt.getStatus()) {
            log.info("Settlement for the date {} has already been done", date);
            response.setMessage(String.format("Settlement for the date %s has already been done", date));
            response.setStatusCode(HttpStatus.OK.value());
            response.setReconStatus(reconMgt.getStatus());
            response.setReconDate(reconMgt.getReconDate());
            return response;
        } else {
            String dateString = dateCalculator.dateFormat(date);

            migratorService.initDatabase();
            List<EntityResponse> errorResponses = new ArrayList<>();

            EntityResponse processInvoice = mastersetinvoiceService.processInvoice(date);
            if (processInvoice.getStatusCode() >= 400) {
                audit.log("MASTERCARD SETTLEMENT", "Unsuccessful settlement / " + dateCalculator.dateFormat(date));
                return processInvoice;
            }
            EntityResponse nr491Response = isuingService.processIssuing(date);
            if (nr491Response.getStatusCode() >= 400) {
                audit.log("MASTERCARD SETTLEMENT", "Unsuccessful settlement / " + dateCalculator.dateFormat(date));
                migratorService.execute("""
                delete from mastersetinvoice
                 WHERE  recon_date = '%s';
                """.formatted(dateString), true);
                return nr491Response;
            }
            EntityResponse t140Response = mastersetreportService.procesT140(date);
            if (t140Response.getStatusCode() >= 400) {
                audit.log("MASTERCARD SETTLEMENT", "Unsuccessful settlement / " + dateCalculator.dateFormat(date));
                String[] deleteStatements = {
                        "DELETE FROM mastersetinvoice WHERE recon_date = '%s';",
                        "DELETE FROM masterset_issuing WHERE recon_date = '%s';"
                };

                for (String deleteStatement : deleteStatements) {
                    migratorService.execute(deleteStatement.formatted(dateString));
                }

                return t140Response;
            }

            EntityResponse posResponse = posService.processPoss(date);

//            if (posResponse.getStatusCode() >= 400) {
//                audit.log("MASTERCARD SETTLEMENT", "Unsuccessful settlement / " + dateCalculator.dateFormat(date));
//                String[] deleteStatements = {
//                        "DELETE FROM mastersetinvoice WHERE recon_date = '%s';",
//                        "DELETE FROM masterset_issuing WHERE recon_date = '%s';",
//                        "DELETE FROM mastersetreport WHERE recon_date = '%s';"
//                };
//
//                for (String deleteStatement : deleteStatements) {
//                    migratorService.execute(deleteStatement.formatted(dateString));
//                }
//                return posResponse;
//            }
            EntityResponse procesT461 = procesT461(date);
            if (procesT461.getStatusCode() >= 400) {
                audit.log("MASTERCARD SETTLEMENT", "Unsuccessful settlement / " + dateCalculator.dateFormat(date));
                String[] deleteStatements = {
                        "DELETE FROM mastersetinvoice WHERE recon_date = '%s';",
                        "DELETE FROM masterset_issuing WHERE recon_date = '%s';",
                        "DELETE FROM mastersetreport WHERE recon_date = '%s';",
                        "DELETE FROM mastersetpos WHERE recon_date = '%s';"
                };

                for (String deleteStatement : deleteStatements) {
                    migratorService.execute(deleteStatement.formatted(dateString));
                }
                return procesT461;
            }
            EntityResponse readBINSFile = readBINSFile(date);
            if (readBINSFile.getStatusCode() >= 400) {
                audit.log("MASTERCARD SETTLEMENT", "Unsuccessful settlement / " + dateCalculator.dateFormat(date));
                String[] deleteStatements = {
                        "DELETE FROM mastersetinvoice WHERE recon_date = '%s';",
                        "DELETE FROM masterset_issuing WHERE recon_date = '%s';",
                        "DELETE FROM mastersetreport WHERE recon_date = '%s';",
                        "DELETE FROM mastersetpos WHERE recon_date = '%s';",
                        "DELETE FROM masterset_atm_posting WHERE recon_date = '%s';"
                };

                for (String deleteStatement : deleteStatements) {
                    migratorService.execute(deleteStatement.formatted(dateString));
                }
                return readBINSFile;
            }


//            ip142110Service.procesIp142110(date);
//
//             tqr4Service.procesTqr4(date);
//
//             inwardClearingService.processInwardClearing(date);



            errorResponses.add(t140Response);
            errorResponses.add(nr491Response);
            errorResponses.add(posResponse);
            errorResponses.add(procesT461);
            errorResponses.add(readBINSFile);
            errorResponses.add(processInvoice);

            migratorService.initDatabase();
            matchFinacle(date);



            for (EntityResponse errorResponse : errorResponses) {
                if (errorResponse.getStatusCode() >= 400) {
                    audit.log(" MASTERCARD SETTLEMENT ", "Unsuccessful settlement " + "/" + dateCalculator.dateFormat(date));
                    return errorResponse;
                }
            }


            Optional<Analytics> analytics = mastersetreportRepo.getTransactionAnalytics( dateString);

            reconMgt.setStatus(true);
            reconMgt.setReconDate(date);
            if (analytics.isPresent()) {
                reconMgt.setMatchedRecords(analytics.get().getMatchedData());
                reconMgt.setExceptionRecords(analytics.get().getExceptionData());
                reconMgt.setAllRecords(analytics.get().getAllData());
                reconMgt.setInitiatedBy(CurrentUserContext.getCurrentActiveUser().getUsername());


            }

            if (analytics.isPresent()){
                reconMgt1.setMatchedRecords(analytics.get().getMatchedData());
                reconMgt1.setExceptionRecords(analytics.get().getExceptionData());
                reconMgt1.setAllRecords(analytics.get().getAllData());
                reconMgt1.setInitiatedBy(CurrentUserContext.getCurrentActiveUser().getUsername());

            }

            reconMgt = setMgtRepo.save(reconMgt);
            audit.log(" MASTERCARD SETTLEMENT ", "successful settlement " + "/" + dateCalculator.dateFormat(date));



            response.setMessage("Files Loaded successfully & Settlement process Completed");
            response.setStatusCode(HttpStatus.OK.value());
            response.setReconStatus(reconMgt.getStatus());
        }
        return response;
    }



    @Transactional
    private void matchFinacle(Date date) {
        String dateString = dateCalculator.dateFormat(date);

        migratorService.execute("""
    UPDATE masterset_issuing se
    JOIN (
        SELECT 
            ROUND(SUM(trans_amount) / SUM(settl_amount), 2) AS rate
        FROM 
            masterset_issuing
        WHERE 
            type = 'kenya' AND explanation = 'normal' AND s_curr ="USD" AND t_curr="KES"
            AND recon_date = '%s'
    ) rc
    SET 
        se.amount = ROUND(se.settl_amount * rc.rate * 1.06, 2)
    WHERE 
        se.type = 'INTERNATIONAL-YES'
        AND se.amount IS NULL;
    """.formatted(dateString, dateString), false);
        migratorService.execute("""
    UPDATE masterset_issuing se
    JOIN (
        SELECT 
            ROUND(SUM(trans_amount) / SUM(settl_amount), 2) AS rate
        FROM 
            masterset_issuing
        WHERE 
            type = 'kenya' AND explanation = 'normal' AND s_curr ="USD" AND t_curr="KES"
            AND recon_date = '%s'
    ) rc
    SET 
        se.amount1 = ROUND(se.settl_amount * rc.rate, 2)
    WHERE 
        se.type = 'INTERNATIONAL-YES'
        AND se.amount IS NULL;
    """.formatted(dateString, dateString), false);


        migratorService.execute("""
    UPDATE masterset_issuing se
    JOIN (
        SELECT 
            ROUND(SUM(trans_amount) / SUM(settl_amount), 2) AS rate
        FROM 
            masterset_issuing
        WHERE 
            type = 'kenya' AND explanation = 'normal' AND s_curr ="USD" AND t_curr="KES"
            AND recon_date = '%s'
    ) rc
    SET 
        se.amount = ROUND(se.settl_amount * rc.rate, 2)
    WHERE 
        se.type = 'INTERNATIONAL-NO'
        AND se.amount IS NULL;
    """.formatted(dateString, dateString), false);
        migratorService.execute("""
    UPDATE masterset_issuing se
    JOIN (
        SELECT 
            ROUND(SUM(trans_amount) / SUM(settl_amount), 2) AS rate
        FROM 
            masterset_issuing
        WHERE 
            type = 'kenya' AND explanation = 'normal' AND s_curr ="USD" AND t_curr="KES"
            AND recon_date = '%s'
    ) rc
    SET 
        se.amount1 = ROUND(se.settl_amount * rc.rate, 2)
    WHERE 
        se.type = 'INTERNATIONAL-NO'
        AND se.amount IS NULL;
    """.formatted(dateString, dateString), false);


        migratorService.execute("""
    UPDATE mastersetreport
    SET telcom = 'ISUING'
    WHERE (SUBSTRING_INDEX(file_id, '/', -1) IN ('05501', '03301', '06601', '04401', '99301','01301','02301'))
      AND recon_date = '%s';
""".formatted(dateString), false);
        migratorService.execute("""
        UPDATE mastersetreport SET telcom = 'POS' WHERE recon_date = '%s' AND telcom  IS NULL;
                """.formatted(dateString), false);

        migratorService.execute("""
    UPDATE mastersetreport
    SET country = CASE 
        WHEN member_id  = '00000012680' THEN 'KENYA'
        WHEN member_id = '00000026026' THEN 'KENYA ECOM'
        WHEN member_id = '00000013975' THEN 'RWANDA'
        WHEN member_id = '00000013974' THEN 'UGANDA'
        WHEN member_id = '00000013976' THEN 'TANZANIA'
        WHEN member_id = '00000030982' THEN 'CONGO'
        WHEN member_id = '00000032037' THEN 'RWANDA'
        WHEN member_id = '00000032038' THEN 'TANZANIA'
         WHEN member_id = '00000032039' THEN 'UGANDA'
        ELSE 'KENYA' 
    END
    WHERE recon_date = '%s';
""".formatted(dateString), false);

        migratorService.execute("""
    UPDATE mastersetpos 
    SET explanation = 'ERROR' 
    WHERE recon_date = '%s' 
      AND ret_ref_number IN (
          SELECT DISTINCT tt.recon_amount_details 
          FROM mastersetreport tt 
          WHERE tt.recon_date = '%s'
             AND mystatus = 'ERROR'
      );
""".formatted(dateString, dateString), false);


        migratorService.execute("""
        UPDATE mastersetreport SET mystatus = 'CHARGEBACK' WHERE trans_func LIKE '%%C/B%%'
         AND   recon_date = '%s';
                """.formatted(dateString), false);



        migratorService.execute("""
        UPDATE mastersetreport SET mystatus = 'CREDIT CHARGEBACK' WHERE trans_func LIKE '%%C/B CREDIT%%'
         AND   recon_date = '%s';
                """.formatted(dateString), false);



 migratorService.execute("""
        UPDATE mastersetreport SET mystatus = 'REVERSAL CR' WHERE recon_amount_details = 'CR'
        AND mystatus = 'REVERSAL'
        AND telcom = 'POS'
         AND   recon_date = '%s';
                """.formatted(dateString), false);

}

    @Transactional
    public EntityResponse<Object> procesT461(Date settlementDate) {
        String dateString = datesCalculator.customDateFormat(settlementDate, "yyMMdd");
        Optional<ReconFileConfig> reconFileConfigOpt = reconFileRepository.findByReconTypeAndFileType("MASTERCARD_SETTLEMENT", "T461");
        System.out.println("recon type: " + reconFileConfigOpt);
        ReconFileConfig reconFileConfig = reconFileConfigOpt.get();

        // Prepare the directory path
        String directoryPath = reconFileConfig.getLocalFilePath();
        List<File> filesToProcess = new ArrayList<>();
        List<String> missingFiles = new ArrayList<>();

        Calendar calendar = Calendar.getInstance();
        calendar.setTime(settlementDate);

        // If the settlement date is a Monday, look for files from the previous two days as well
        int daysToCheck = calendar.get(Calendar.DAY_OF_WEEK) == Calendar.MONDAY ? 3 : 1;

        for (int i = 0; i < daysToCheck; i++) {
            String dateStringToCheck = datesCalculator.customDateFormat(calendar.getTime(), "yyMMdd");
            String fileNamePrefix = reconFileConfig.getFileName() + dateStringToCheck;

            log.info("Looking for file starting with: {}", fileNamePrefix);

            File dir = new File(directoryPath);
            File[] matchingFiles = dir.listFiles((dir1, name) -> name.startsWith(fileNamePrefix));

            if (matchingFiles != null && matchingFiles.length > 0) {
                filesToProcess.add(matchingFiles[0]);
                log.info("Found matching file: {}", matchingFiles[0].getName());
            } else {
                log.error("No file found starting with: {}", fileNamePrefix);
                missingFiles.add(fileNamePrefix);
            }

            // Move to the previous day
            calendar.add(Calendar.DATE, -1);
        }

        if (!missingFiles.isEmpty()) {
            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("Missing files: " + String.join(", ", missingFiles));
            response.setStatusCode(404);
            return response;
        }

        try {
            for (File file : filesToProcess) {
                List<MastersetAtmPosting> postings = readNR491_Outgoing(file.getPath(), settlementDate);
                log.info("Postings found in file {}: {}", file.getName(), postings.size());

                // Map to track the highest posting for each currency and description
                Map<String, MastersetAtmPosting> highestPostings = new HashMap<>();

                for (MastersetAtmPosting posting : postings) {
                    String key = posting.getCurrency() + "-" + posting.getDescription();
                    MastersetAtmPosting existingPosting = highestPostings.get(key);

                    // Remove commas from the amount string before parsing
                    double amount = Double.parseDouble(posting.getAmount().replace(",", ""));
                    double existingAmount = existingPosting != null ? Double.parseDouble(existingPosting.getAmount().replace(",", "")) : 0.0;

                    if (existingPosting == null || amount > existingAmount) {
                        highestPostings.put(key, posting);
                    }
                }

                // Save only the postings with the highest amounts
                List<MastersetAtmPosting> postingsToSave = new ArrayList<>(highestPostings.values());
                mastersetAtmPostingRepo.saveAll(postingsToSave);
                log.info("Saved {} postings for file: {}", postingsToSave.size(), file.getName());
            }

            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("T461 files processed successfully.");
            response.setStatusCode(200);
            return response;
        } catch (IOException e) {
            log.error("Error processing files.", e);
            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("Error processing files: " + e.getMessage());
            response.setStatusCode(500);
            return response;
        }
    }



    private List<MastersetAtmPosting> readNR491_Outgoing(String filePath, Date settlementDate) throws IOException {
        List<MastersetAtmPosting> visaSettlements = new ArrayList<>();
        List<String> lines = Files.readAllLines(Paths.get(filePath));

        int currentPage = 1;
        while (true) {
            String startPagePattern = "PAGE\\s*:\\s*" + currentPage;
            String endPagePattern = "PAGE\\s*:\\s*" + (currentPage + 1);
            List<String> pageBlock = extractPageBlock(lines, startPagePattern, endPagePattern);

            if (pageBlock.isEmpty()) {
                break;  // No more pages found, exit loop
            }

//            log.info("Processing Page: {}", currentPage);

            // Process for POS data
            String processorId = extractField(pageBlock, "PROCESSOR ID");
            String currency = extractField(pageBlock, "CURRENCY");
            String settlementIca = extractField(pageBlock, "SETTLEMENT ICA");

            MastersetAtmPosting posting = parseNR491_Outgoing(pageBlock, settlementDate, processorId, currency, settlementIca, true);
            if (posting != null) {
                visaSettlements.add(posting);
            }

            // Process for TOTALS data
            visaSettlements.addAll(parseTotals(pageBlock, settlementDate));

            currentPage++;
        }

        return visaSettlements;
    }

    private String extractField(List<String> block, String fieldName) {
        Pattern pattern = Pattern.compile(fieldName + "\\s*:\\s*(.+)");
        for (String line : block) {
            Matcher matcher = pattern.matcher(line);
            if (matcher.find()) {
                return matcher.group(1).trim();
            }
        }
        return null;
    }

    private List<String> extractPageBlock(List<String> lines, String startPagePattern, String endPagePattern) {
        List<String> block = new ArrayList<>();
        boolean isPageFound = false;
        boolean isEndPageFound = false;
        Pattern startPattern = Pattern.compile(startPagePattern, Pattern.CASE_INSENSITIVE);
        Pattern endPattern = Pattern.compile(endPagePattern, Pattern.CASE_INSENSITIVE);

        for (String line : lines) {
            if (isPageFound) {
                if (endPattern.matcher(line).find()) {
                    isEndPageFound = true; // End of the current page
                    break;
                }
                block.add(line);
            } else if (startPattern.matcher(line).find()) {
                isPageFound = true; // Start of the required page
            }
        }

        if (!isPageFound) {
            log.warn("Start page pattern not found: {}", startPagePattern);
        }
        if (!isEndPageFound && isPageFound) {
            log.warn("End page pattern not found, page might be incomplete: {}", endPagePattern);
        }

        return block;
    }

    private MastersetAtmPosting parseNR491_Outgoing(List<String> block, Date settlementDate, String processorId, String currency, String settlementIca, boolean isPos) {
        String blockContent = String.join("\n", block);
        Pattern pattern;
        Matcher matcher;

        if (isPos) {
            pattern = Pattern.compile("MAESTRO POS\\s+PURCHASE\\s+(\\d+)\\s+(\\d+)\\s+([\\d,]+\\.\\d{2})\\s+(\\d+)\\s+(\\d+)\\s+(\\d+)\\s+(\\d+)\\s+([\\d,]+\\.\\d{2})");
            matcher = pattern.matcher(blockContent);

            if (matcher.find()) {
                log.info("MAESTRO POS PURCHASE found: {}", matcher.group());
                return MastersetAtmPosting.builder()
                        .numberApproved(matcher.group(1))
                        .numberDenials(matcher.group(2))
                        .amount(matcher.group(3))
                        .financial(matcher.group(4))
                        .based(matcher.group(5))
                        .nonFin(matcher.group(6))
                        .nonBill(matcher.group(7))
                        .description("POS")
                        .interchangeAmount(matcher.group(8))
                        .currency(currency)
                        .processorId(Long.parseLong(processorId))
                        .settlementIca(settlementIca)
                        .reconDate(LocalDateTime.ofInstant(settlementDate.toInstant(), ZoneId.systemDefault()))
                        .build();
            }
//            else {
//                log.warn("No MAESTRO POS PURCHASE pattern found in block: {}", blockContent);
//            }
        }

        return null;
    }
    private List<MastersetAtmPosting> parseTotals(List<String> block, Date settlementDate) {
        List<MastersetAtmPosting> postings = new ArrayList<>();
        String processorId = extractField(block, "PROCESSOR ID");
        String currency = extractField(block, "CURRENCY");
        String settlementIca = extractField(block, "SETTLEMENT ICA");
        String blockContent = String.join("\n", block);

        // Pattern to match the TOTALS lines
        Pattern pattern = Pattern.compile(
                "\\bTOTALS\\s+(\\d+)\\s+(\\d+)\\s+([\\d,\\.]+)(CR|DB)?\\s+(\\d+)\\s+(\\d+)\\s+(\\d+)\\s+(\\d+)\\s+([\\d,\\.]+)\\s*"
        );

        Matcher matcher = pattern.matcher(blockContent);
        MastersetAtmPosting lastPosting = null;

        // Iterate through all matches to find the last TOTALS entry
        while (matcher.find()) {
//            log.info("TOTALS found: {}", matcher.group());

            // Store the last TOTALS entry found
            lastPosting = MastersetAtmPosting.builder()
                    .numberApproved(matcher.group(1))
                    .numberDenials(matcher.group(2))
                    .amount(matcher.group(3).replace("CR", "").trim())
                    .financial(matcher.group(5))
                    .based(matcher.group(6))
                    .nonFin(matcher.group(7))
                    .description("TOTALS")
                    .nonBill(matcher.group(8))
                    .interchangeAmount(matcher.group(9).replace("CR", "").trim())
                    .currency(currency)
                    .processorId(Long.parseLong(processorId))
                    .settlementIca(settlementIca)
                    .reconDate(LocalDateTime.ofInstant(settlementDate.toInstant(), ZoneId.systemDefault()))
                    .build();
        }

        // Process only if the last TOTALS entry meets the requirement
        if (lastPosting != null && !lastPosting.getNumberApproved().equals("0") && !lastPosting.getAmount().equals("0.00")) {
            postings.add(lastPosting);
        } else if (lastPosting != null) {
            log.warn("Last TOTALS entry does not meet the requirement, skipping page: {}", lastPosting);
        }

        return postings;
    }


//    private List<MastersetAtmPosting> parseTotals(List<String> block, Date settlementDate) {
//        List<MastersetAtmPosting> postings = new ArrayList<>();
//        String processorId = extractField(block, "PROCESSOR ID");
//        String currency = extractField(block, "CURRENCY");
//        String settlementIca = extractField(block, "SETTLEMENT ICA");
//        String blockContent = String.join("\n", block);
//
//        Pattern pattern = Pattern.compile(
//                "\\bTOTALS\\s+(\\d+)\\s+(\\d+)\\s+([\\d,\\.]+)(CR|DB)\\s+(\\d+)\\s+(\\d+)\\s+(\\d+)\\s+(\\d+)\\s+([\\d,\\.]+)\\s*"
//        );
//
//        Matcher matcher = pattern.matcher(blockContent);
//        MastersetAtmPosting lastPosting = null;
//
//        while (matcher.find()) {
//            log.info("TOTALS found: {}", matcher.group());
//            lastPosting = MastersetAtmPosting.builder()
//                    .numberApproved(matcher.group(1))
//                    .numberDenials(matcher.group(2))
//                    .amount(matcher.group(3).replace("CR", "").trim())
//                    .financial(matcher.group(5))
//                    .based(matcher.group(6))
//                    .nonFin(matcher.group(7))
//                    .description("TOTALS")
//                    .nonBill(matcher.group(8))
//                    .interchangeAmount(matcher.group(9).replace("CR", "").trim())
//                    .currency(currency)
//                    .processorId(Long.parseLong(processorId))
//                    .settlementIca(settlementIca)
//                    .reconDate(LocalDateTime.ofInstant(settlementDate.toInstant(), ZoneId.systemDefault()))
//                    .build();
//        }
//
//        if (lastPosting != null) {
//            postings.add(lastPosting);
//        } else {
//            log.warn("No TOTALS pattern found in block: {}", blockContent);
//        }
//
//        return postings;
//    }
//



    @Transactional
    public EntityResponse<Object> readBINSFile(Date settlementDate) {
        String dateString = datesCalculator.customDateFormat(settlementDate, "yyMMdd");
        Optional<ReconFileConfig> reconFileConfigOpt = reconFileRepository.findByReconTypeAndFileType("MASTERCARD_SETTLEMENT", "T464");
        System.out.println("recon type: " + reconFileConfigOpt);
        ReconFileConfig reconFileConfig = reconFileConfigOpt.get();

        // Prepare the directory path
        String directoryPath = reconFileConfig.getLocalFilePath();
        List<File> filesToProcess = new ArrayList<>();
        List<String> missingFiles = new ArrayList<>();

        Calendar calendar = Calendar.getInstance();
        calendar.setTime(settlementDate);

        // If the settlement date is a Monday, look for files from the previous two days as well
        int daysToCheck = calendar.get(Calendar.DAY_OF_WEEK) == Calendar.MONDAY ? 3 : 1;

        for (int i = 0; i < daysToCheck; i++) {
            String dateStringToCheck = datesCalculator.customDateFormat(calendar.getTime(), "yyMMdd");
            String fileNamePrefix = reconFileConfig.getFileName() + dateStringToCheck;

            log.info("Looking for file starting with: {}", fileNamePrefix);

            File dir = new File(directoryPath);
            File[] matchingFiles = dir.listFiles((dir1, name) -> name.startsWith(fileNamePrefix));

            if (matchingFiles != null && matchingFiles.length > 0) {
                filesToProcess.add(matchingFiles[0]);
                log.info("Found matching file: {}", matchingFiles[0].getName());
            } else {
                log.error("No file found starting with: {}", fileNamePrefix);
                missingFiles.add(fileNamePrefix);
            }

            // Move to the previous day
            calendar.add(Calendar.DATE, -1);
        }

        if (!missingFiles.isEmpty()) {
            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("Missing files: " + String.join(", ", missingFiles));
            response.setStatusCode(404);
            return response;
        }

        try {
            List<MastersetAtmTransactions> allTransactions = new ArrayList<>();

            for (File file : filesToProcess) {
                List<MastersetAtmTransactions> transactions = readVisaFile(file.getPath(), settlementDate);
                log.info("Transactions found in file {}: {}", file.getName(), transactions.size());
                allTransactions.addAll(transactions);
            }

            List<MastersetAtmTransactions> savedTransactions = mastersetAtmTransactionsRepo.saveAll(allTransactions);
            log.info("Saved Transactions: {}", savedTransactions.size());

            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("Files processed successfully.");
            response.setStatusCode(200);
            return response;
        } catch (IOException e) {
            log.error("Error processing files.", e);
            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("Error processing files: " + e.getMessage());
            response.setStatusCode(500);
            return response;
        }
    }



    private List<MastersetAtmTransactions> readVisaFile(String filePath, Date settlementDate) throws IOException {
        List<MastersetAtmTransactions> visaSettlements = new ArrayList<>();

        try (BufferedReader br = new BufferedReader(new FileReader(filePath))) {
            String line;
            while ((line = br.readLine()) != null) {
//                 Convert Date to LocalDateTime
                Instant instant = settlementDate.toInstant();
                LocalDateTime localDateTime = instant.atZone(ZoneId.systemDefault()).toLocalDateTime();

                MastersetAtmTransactions settlement = parseVisaLine(line, localDateTime);
                if (settlement != null) {
//                    settlement.setFileName(fileName);
                    visaSettlements.add(settlement);
                }

            }
        }

        return visaSettlements;
    }


    private MastersetAtmTransactions parseVisaLine(String line, LocalDateTime date) {
        try {
            String tranType = line.substring(0, 4).trim();

            if (!tranTypes.containsKey(tranType)) {
                // Skip processing for unknown tranType
                return null;
            }

            String subCategory = tranTypes.getOrDefault(tranType, "UNKNOWN");



            String b = line.substring(4, 13).trim();
            String c = line.substring(13, 14).trim();
            String d = line.substring(14, 18).trim();
            String e = line.substring(18, 24).trim();
            String f = line.substring(24, 31).trim();
            String g = line.substring(31, 50).trim();
            String h = line.substring(50, 63).trim();
            String i = line.substring(63, 67).trim();
            String j = line.substring(67, 70).trim();
            String k = line.substring(70, 82).trim();
            String l = line.substring(82, 92).trim();
            String m = line.substring(92, 100).trim();
            String n = line.substring(100, 110).trim();
            String o = line.substring(110, 114).trim();
            String p = line.substring(114, 115).trim();
            String q = line.substring(115, 124).trim();
            String r = line.substring(124, 127).trim();
            String s = line.substring(127, 128).trim();
            String t = line.substring(128, 140).trim();
            String u = line.substring(140, 141).trim();
            String v = line.substring(141, 153).trim();
            String w = line.substring(153, 154).trim();
            String x = line.substring(154, 162).trim();
            String y = line.substring(162, 163).trim();
            String z = line.substring(163, 166).trim();
            String aa = line.substring(166, 172).trim();
            String ab = line.substring(172, 187).trim();
            String ac = line.substring(187, 188).trim();
            String ad = line.substring(188, 198).trim();
            String ae = line.substring(198, 199).trim();

            if (!ab.startsWith("00")) {
                ab = "00" + ab.substring(2);
            }
            double tranAmount = Double.parseDouble(t) / 100.0;

            DecimalFormat df = new DecimalFormat("#0.00");
            String formattedTranAmount = df.format(tranAmount);
            double tranAmountD = Double.parseDouble(ab) / 100.0;

            DecimalFormat df1 = new DecimalFormat("#0.00");
            String formattedTranAmountd = df1.format(tranAmountD);

            double ff = Double.parseDouble(ad) / 100.0;

            DecimalFormat df2 = new DecimalFormat("#0.00");
            String ff1 = df2.format(ff);

            String type = null;

            if ("404".equals(z) && type == null) {
                type = "local";
            } else if (m.startsWith("EBU") && type == null) {
                type = "uganda";
            } else if (m.startsWith("EBT") && type == null) {
                type = "tanzania";
            } else if (m.startsWith("EBR") && type == null) {
                type = "rwanda";
            } else if (m.startsWith("EBL") && type == null) {
                type = "kenya";
            } else if (m.startsWith("EBC") && type == null) {
                type = "congo";
            }

            // Set the default type if it is still null
            if (type == null) {
                type = "POS";
            }


            if ("EREC".equalsIgnoreCase(tranType)){
                type ="ERROR";

            }

            return MastersetAtmTransactions.builder()
                    .a(subCategory)
                    .b(b)
                    .c(c)
                    .d(d)
                    .e(e)
                    .f(f)
                    .g(g)
                    .h(h)
                    .i(i)
                    .j(j)
                    .k(k)
                    .l(l)
                    .m(m)
                    .n(n)
                    .o(o)
                    .p(p)
                    .q(q)
                    .r(r)
                    .s(s)
                    .t(formattedTranAmount)
                    .u(u)
                    .v(v)
                    .w(w)
                    .x(x)
                    .y(y)
                    .z(z)
                    .aa(aa)
                    .ab(formattedTranAmountd)
                    .ac(ac)
                    .ad(ff1)
                    .ae(ae)
                    .type(type)
                    .reconDate(date)
                    .build();




        } catch (Exception e) {
            // Handle any parsing errors
            log.error("Error parsing line: {}", line, e);
            return null; // Return null if unable to parse the line
        }
    }

    private Map<String, String> tranTypes = createTranTypesMap();

    private Map<String, String> createTranTypesMap() {
        Map<String, String> tranTypes = new HashMap<>();
        tranTypes.put("FREC", "FREC");
        tranTypes.put("EREC", "EREC");

        return tranTypes;
    }


    public Map<String, Object> fetchFinacleDataByStatus(int page, int size,  Date date) {
        Map<String, Object> response = new HashMap<>();
        {
            List<Mastersetreport> products;
            Pageable paging = PageRequest.of(page, size);
            Page<Mastersetreport> pageTuts = mastersetreportRepo.getAll(paging, dateCalculator.dateFormat(date));
            products = pageTuts.getContent();
            response.put("data", products);
            response.put("currentPage", pageTuts.getNumber());
            response.put("totalItems", pageTuts.getTotalElements());
            response.put("totalPages", pageTuts.getTotalPages());
        }
        return response;
    }

    public Map<String, Object> searchFinacleData(int page, int size,  String search,  Date date) {
        Map<String, Object> response = new HashMap<>();
        {
            List<Mastersetreport> products;
            Pageable paging = PageRequest.of(page, size);
            Page<Mastersetreport> pageTuts = mastersetreportRepo.getBySearch(paging,  search,  dateCalculator.dateFormat(date));
            products = pageTuts.getContent();
            response.put("data", products);
            response.put("currentPage", pageTuts.getNumber());
            response.put("totalItems", pageTuts.getTotalElements());
            response.put("totalPages", pageTuts.getTotalPages());
        }
        return response;
    }

    public EntityResponse getAnalytics( Date date) {
        EntityResponse res = new EntityResponse<>();
        try {
            Optional<Analytics> analytics = mastersetreportRepo.getTransactionAnalytics(
                    dateCalculator.dateFormat(date));
            if (analytics.isPresent()) {
                res.setStatusCode(HttpStatus.FOUND.value());
                res.setEntity(analytics.get());
                res.setMessage(HttpStatus.FOUND.getReasonPhrase());
            } else {
                res.setStatusCode(HttpStatus.NOT_FOUND.value());
                res.setEntity(null);
                res.setMessage(HttpStatus.NOT_FOUND.getReasonPhrase());
            }
        } catch (Exception e) {
            log.error("Caught Error {}" + e);
            res.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            res.setEntity(null);
            res.setMessage(HttpStatus.INTERNAL_SERVER_ERROR.getReasonPhrase());
        }
        return res;
    }
    public EntityResponse initRoleback(Date date) throws IOException {

        EntityResponse response = new EntityResponse();

        migratorService.initDatabase();
        String dateString = dateCalculator.dateFormat(date);

        String[] deleteStatements = {
                "DELETE FROM set_mgt  WHERE type ='MASTERCARD_SETTLEMENT' AND recon_date = '%s'; ",
                "DELETE FROM recon_mgt  WHERE type ='MASTERCARD_SETTLEMENT' AND recon_date = '%s'; ",
                "DELETE FROM mastersetinvoice WHERE recon_date = '%s';",
                "DELETE FROM masterset_issuing WHERE recon_date = '%s';",
                "DELETE FROM mastersetreport WHERE recon_date = '%s';",
                "DELETE FROM mastersetpos WHERE recon_date = '%s';",
                "DELETE FROM masterset_atm_transactions WHERE recon_date = '%s';",
                "DELETE FROM ip142110 WHERE recon_date = '%s';",
                "DELETE FROM inward_clearing WHERE recon_date = '%s';",
                "DELETE FROM tqr4 WHERE recon_date = '%s';",
                "DELETE FROM fxclass WHERE recon_date = '%s';",
                "DELETE FROM masterset_atm_posting WHERE recon_date = '%s';"
        };

        for (String deleteStatement : deleteStatements) {
            migratorService.execute(deleteStatement.formatted(dateString));
        }

        audit.log("MASTERCARD SETTLEMENT", "successful settlement " + "/" + dateCalculator.dateFormat(date));
        response.setMessage("Settlement process completed and data deleted successfully");
        response.setStatusCode(HttpStatus.OK.value());

        return response;
    }

    public String getRolebackStatusByDate(Date date) {
        // Assuming your repository returns an entity with a rollback status
        Optional<SetMgt> optionalEntity = setMgtRepo.findByReconDate(date);

        if (optionalEntity.isPresent()) {
            // Return the rollback status from the entity
            return optionalEntity.get().getRolebackStatus(); // Assuming 'Y' or 'N'
        } else {
            // Return null if no record found for the given date
            return null;
        }
    }
}
