package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.TQR4;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.MastersetAtmTransactions;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Report.Mastersetreport;
import co.ke.emtechhousee.emtr.DTO.EntityResponse;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileRepository;
import co.ke.emtechhousee.emtr.Utils.DatesCalculator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.text.DecimalFormat;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;
@Service
@RequiredArgsConstructor
@Slf4j
public class Tqr4Service {
    @Autowired
    DatesCalculator dateCalculator;
    @Autowired
    ReconFileRepository reconFileRepository;
    @Autowired
    Tqr4Repo tqr4Repo;


    public EntityResponse<Object> procesTqr4(Date settlementDate) {
        String dateString = dateCalculator.dateFormat(settlementDate, "yyMMdd");
        // Fetch ReconFileConfig based on type and file
        Optional<ReconFileConfig> reconFileConfigOpt = reconFileRepository.findByReconTypeAndFileType("MASTERCARD_SETTLEMENT", "TQR4");
        if (reconFileConfigOpt.isEmpty()) {
            log.warn("ReconFileConfig not found for the given criteria.");
            return createResponse("ReconFileConfig not found for the given criteria.", 404);
        }
        ReconFileConfig reconFileConfig = reconFileConfigOpt.get();

        // Construct the directory path
        String directory = reconFileConfig.getLocalFilePath()+reconFileConfig.getFileName() + dateString + File.separator;
        System.out.println("The directory is");
        File directoryFile = new File(directory);

        // Check if the directory exists
        if (!directoryFile.exists() || !directoryFile.isDirectory()) {
            log.error("Directory does not exist: {}", directory);
            return createResponse("Folder with name " + directoryFile.getName()+" not found in the Directory: " , 404);
        }

        log.info("Reading files from the directory: {}", directory);

        // Get all files in the directory
        File[] allFiles = directoryFile.listFiles();

        if (allFiles == null || allFiles.length == 0) {
            log.error("No files found in directory: {}", directory);
            return createResponse("No files found in directory: " + directory, 404);
        }

        List<Tqr4> allSettlements = new ArrayList<>();
        for (File fileToProcess : allFiles) {
            if (fileToProcess.isFile()) {  // Ensure it's a file, not a subdirectory
                String fullFilePathToProcess = fileToProcess.getAbsolutePath();
                log.info("Processing file: {}", fullFilePathToProcess);

                try {
                    List<Tqr4> settlements = readtqr4(fullFilePathToProcess, settlementDate);
                    log.info("size1 for {}: {}", fileToProcess.getName(), settlements.size());
                    allSettlements.addAll(settlements);

                    settlements = readtqr4(fullFilePathToProcess, settlementDate);
                    log.info("size2 for {}: {}", fileToProcess.getName(), settlements.size());
                    allSettlements.addAll(settlements);
                } catch (IOException e) {
                    log.error("Error processing file: {}", fullFilePathToProcess, e);
                    return createResponse("Error processing file: " + fileToProcess.getName(), 500);
                }
            }
        }

        tqr4Repo.saveAll(allSettlements);

        return createResponse("All files processed successfully: " + allFiles.length, 200);
    }

    private EntityResponse<Object> createResponse(String message, int statusCode) {
        EntityResponse<Object> response = new EntityResponse<>();
        response.setMessage(message);
        response.setStatusCode(statusCode);
        return response;
    }



    private List<Tqr4> readtqr4(String filePath, Date settlementDate) throws IOException {
        List<Tqr4> visaSettlements = new ArrayList<>();

        try (BufferedReader br = new BufferedReader(new FileReader(filePath))) {
            String line;
            while ((line = br.readLine()) != null) {
//                 Convert Date to LocalDateTime
                Instant instant = settlementDate.toInstant();
                LocalDateTime localDateTime = instant.atZone(ZoneId.systemDefault()).toLocalDateTime();

                Tqr4 settlement = parseVisaLine(line, localDateTime);
                if (settlement != null) {
//                    settlement.setFileName(fileName);
                    visaSettlements.add(settlement);
                }

            }
        }

        return visaSettlements;
    }


    private Tqr4 parseVisaLine(String line, LocalDateTime date) {
        try {
            String a = line.substring(0, 81).trim();
            String b = line.substring(81, 114).trim();
            String c = line.substring(114, 125).trim();
            String d = line.substring(125, 153).trim();
            String e = line.substring(153, 164).trim();
            String f = line.substring(164, 168).trim();
            String g = line.substring(168, 176).trim();
            String h = line.substring(176, 179).trim();
            String i = line.substring(179, 182).trim();
            String j = line.substring(182, 185).trim();
            String k = line.substring(185, 188).trim();
            String l = line.substring(188, 192).trim();
            String m = line.substring(192, 193).trim();
            String n = line.substring(193, 202).trim();
            String o = line.substring(202, 228).trim();
            String p = line.substring(228, 250).trim();
            String q = line.substring(250, 291).trim();


            double tranAmount = Double.parseDouble(e) / 100.0;

            DecimalFormat df = new DecimalFormat("#0.00");
            String formattedTranAmount = df.format(tranAmount);

            return Tqr4.builder()
                    .a(a)
                    .b(b)
                    .c(c)
                    .d(d)
                    .e(formattedTranAmount)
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

                    .reconDate(date)
                    .build();




        } catch (Exception e) {
            // Handle any parsing errors
            log.error("Error parsing line: {}", line, e);
            return null; // Return null if unable to parse the line
        }
    }
}
