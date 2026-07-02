package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.IP142110;

import co.ke.emtechhousee.emtr.DTO.EntityResponse;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileRepository;
import co.ke.emtechhousee.emtr.Utils.DatesCalculator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class Ip142110Service {

    @Autowired
    private DatesCalculator dateCalculator;
    @Autowired
    private Ip142110Repo ip142110Repo;
    @Autowired
    private ReconFileRepository reconFileRepository;

    public EntityResponse<Object> procesIp142110(Date settlementDate) {
        String filePath = "C:\\Users\\Calvince\\Desktop\\Recon\\backend\\recon-master-backend\\src\\main\\resources\\mastercard\\IP142110-AA_07-19-2024_12680.txt";

        log.info("File path: {}", filePath);

        List<Ip142110> posSettlements;
        try {
            posSettlements = readIp142110File(filePath, settlementDate);
            log.info("Size: {}", posSettlements.size());
            ip142110Repo.saveAll(posSettlements);

            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("IP142110 file processed successfully.");
            response.setStatusCode(200);
            return response;
        } catch (IOException e) {
            log.error("Error processing IP142110 file: {}", filePath, e);
            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("Error processing IP142110 file/file not found.");
            response.setStatusCode(500);
            return response;
        }
    }

    private static final Pattern MEMBER_ID_PATTERN = Pattern.compile("MEMBER ID:\\s*(\\d{11})");
    private static final Pattern FIELD_PATTERN = Pattern.compile("\\s*(\\S+)\\s*");

    private List<Ip142110> readIp142110File(String filePath, Date settlementDate) throws IOException {
        List<Ip142110> settlements = new ArrayList<>();
        List<String> lines = Files.readAllLines(Paths.get(filePath));

        log.info("Total lines read from file: {}", lines.size());

        String memberId = null;
        boolean dataSection = false;
        int lineNumber = 0;

        for (int i = 0; i < lines.size(); i++) {
            lineNumber++;
            String line = lines.get(i);
            log.debug("Processing line {}: {}", lineNumber, line);

            if (line.contains("MEMBER ID:")) {
                Matcher memberIdMatcher = MEMBER_ID_PATTERN.matcher(line);
                if (memberIdMatcher.find()) {
                    memberId = memberIdMatcher.group(1);
                    log.info("Found Member ID: {} on line {}", memberId, lineNumber);
                }
            } else if (line.startsWith("====")) {
                dataSection = true;
                log.info("Data section started on line {}", lineNumber);
                continue;
            }

            if (dataSection && !line.trim().isEmpty()) {
                if (i + 1 < lines.size()) {
                    String nextLine = lines.get(i + 1);
                    lineNumber++;
                    log.debug("Processing next line {}: {}", lineNumber, nextLine);

                    // Combine the two lines
                    String combinedLine = line + " " + nextLine;
                    Matcher fieldMatcher = FIELD_PATTERN.matcher(combinedLine);
                    List<String> fields = new ArrayList<>();
                    while (fieldMatcher.find()) {
                        fields.add(fieldMatcher.group(1));
                    }

                    if (fields.size() >= 13 && memberId != null) {
                        try {
                            Ip142110 record = createIp142110Record(fields, memberId, settlementDate);
                            settlements.add(record);
                            log.info("Added record on line {}: {}", lineNumber, record);
                        } catch (Exception e) {
                            log.error("Error processing line {}: {}", lineNumber, combinedLine, e);
                        }
                    } else {
                        log.warn("Combined lines {}-{} did not match expected number of fields or member ID is null: {}", lineNumber - 1, lineNumber, combinedLine);
                    }

                    // Skip the next line as it's already processed
                    i++;
                }
            }

            if (line.contains("S   U   M   M   A   R   Y")) {
                log.info("Summary section reached on line {}, stopping processing", lineNumber);
                break;
            }
        }

        log.info("Total records processed: {}", settlements.size());
        return settlements;
    }

    private Ip142110 createIp142110Record(List<String> fields, String memberId, Date settlementDate) {
        Ip142110 record = Ip142110.builder()
                .proCode(fields.get(0))
                .transAmount(parseDouble(fields.get(1)))
                .transAmountDetails(fields.get(2))
                .transCurrencyCode(fields.get(4))
                .reconAmount(parseDouble(fields.get(5)))
                .reconAmountDetails(fields.get(6))
                .reconCurrencyCode(fields.get(8))
                .transDestination(fields.get(9))
                .fowrInst(fields.get(10))
                .feecollNo(fields.get(11))
                .cardPgm(fields.get(12))
                .rcvgInst(fields.get(13))
                .primAcc(fields.get(14))
                .memberId(memberId)
                .reconDate(LocalDateTime.ofInstant(settlementDate.toInstant(), ZoneId.systemDefault()))
                .build();
        log.debug("Created record: {}", record);
        return record;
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
