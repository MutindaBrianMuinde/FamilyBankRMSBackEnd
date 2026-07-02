package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.InwardClearing;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.POS.Mastersetpos;
import co.ke.emtechhousee.emtr.DTO.EntityResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.checkerframework.checker.units.qual.A;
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
public class InwardClearingService {
    @Autowired
    InwardClearingRepo inwardClearingRepo;

    public EntityResponse<Object> processInwardClearing(Date settlementDate) {
        String filePath = "C:\\Users\\Calvince\\Desktop\\Recon\\backend\\recon-master-backend\\src\\main\\resources\\mastercard\\MC Inward Clearing1907.txt";

//        String dateString2 = datesCalculator.customDateFormat(settlementDate, "ddMMyy");
//
//        Optional<ReconFileConfig> reconFileConfigOpt = reconFileRepository.findByReconTypeAndFileType("MASTERCARD_SETTLEMENT", "POS");
//        System.out.println("recon type"+ reconFileConfigOpt);
//        ReconFileConfig reconFileConfig = reconFileConfigOpt.get();
//
//        String fileName = reconFileConfig.getFileName()+dateString2+reconFileConfig.getFileExtension();
//
//        String directory = reconFileConfig.getLocalFilePath()
//                .replace("{year}", datesCalculator.customDateFormat(settlementDate, "yyyy"))
//                .replace("{month}", datesCalculator.customDateFormat(settlementDate, "MMM"));
//        String filePath = StringHelper.appendFileNameToPath(directory, fileName);

        log.info("File path: {}", filePath);

        List<InwardClearing> posSettlements;
        try {
            posSettlements = readNR491_Outgoing(filePath, settlementDate);
            log.info("size: {}", posSettlements.size());
            inwardClearingRepo.saveAll(posSettlements);

            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("NR491 file processed successfully.");
            response.setStatusCode(200);
            return response;
        } catch (IOException e) {
            log.error("Error processing NR491_Outgoing file: {}", filePath, e);
            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("Error processing NR491_Outgoing file/file not found:: ");
            response.setStatusCode(500);
            return response;
        }
    }

    private List<InwardClearing> readNR491_Outgoing(String filePath, Date settlementDate) throws IOException {
        List<InwardClearing> posSettlements = new ArrayList<>();
        List<String> lines = Files.readAllLines(Paths.get(filePath));

        if (lines.isEmpty()) {
            return posSettlements;
        }

        String headerLine = lines.get(0);
        List<int[]> headerPositions = getHeaderPositions(headerLine);

        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.trim().isEmpty()) continue;

            InwardClearing pos = parseLine(line, headerPositions, settlementDate);
            if (pos != null) {
                posSettlements.add(pos);
            }
        }

        return posSettlements;
    }

    private List<int[]> getHeaderPositions(String headerLine) {
        List<int[]> positions = new ArrayList<>();
        Matcher matcher = Pattern.compile("\\S+").matcher(headerLine);
        int lastEnd = -1;
        while (matcher.find()) {
            int start = matcher.start();
            if (lastEnd != -1) {
                positions.get(positions.size() - 1)[1] = start;
            }
            positions.add(new int[]{start, headerLine.length()});
            lastEnd = start;
        }
        return positions;
    }

    private InwardClearing parseLine(String line, List<int[]> positions, Date settlementDate) {
        List<String> values = new ArrayList<>();
        for (int[] position : positions) {
            int start = position[0];
            int end = position[1];
            if (start > line.length()) {
                values.add("");
            } else if (end > line.length()) {
                values.add(line.substring(start).trim());
            } else {
                values.add(line.substring(start, end).trim());
            }
        }

        return createMastersetpos(values, settlementDate);
    }

    private InwardClearing createMastersetpos(List<String> values, Date settlementDate) {


        try {
            Double transAmount = parseAmount(values.get(4));
            Double settlAmount = parseAmount(values.get(8));

            return InwardClearing.builder()

                    .acqRefNumber(values.get(0))
                    .transType(values.get(1))
                    .requestCategory(values.get(2))
                    .transAmount(transAmount)
                    .tCurr(values.get(5))
                    .settlAmount(settlAmount)
                    .sCurr(values.get(9))
                    .transDate(values.get(12))
                    .sourceNumber(values.get(13))
                    .ecMtid(values.get(14))
                    .ecFuncCode(values.get(15))
                    .ecFmtCode(values.get(16))
                    .reasonCd(values.get(18))
                    .reasonDetails(values.get(20))
                    .fxSettlDate(values.get(21))
                    .issRefNumber(values.get(22))
                    .postingStatus(values.get(25))
                    .outwardStatus(values.get(26))
                    .fileId(values.get(27))
                    .creationDate(values.get(29))
                    .transLevel(values.get(30))
                    .reconDate(LocalDateTime.ofInstant(settlementDate.toInstant(), ZoneId.systemDefault()))
                    .build();
        } catch (IndexOutOfBoundsException e) {
            log.error("Error parsing values: {}", values, e);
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
}


