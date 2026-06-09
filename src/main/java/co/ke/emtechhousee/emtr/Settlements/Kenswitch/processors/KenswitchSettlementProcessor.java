package co.ke.emtechhousee.emtr.Settlements.Kenswitch.processors;

import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.Settlements.shared.Interface.PostingFileGenerator;
import co.ke.emtechhousee.emtr.Settlements.shared.Interface.SettlementProcessor;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessResponse;
import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import java.io.InputStream;

import java.io.*;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.*;

@Service("KENSWITCH")
@RequiredArgsConstructor
@Slf4j
public class KenswitchSettlementProcessor implements SettlementProcessor, PostingFileGenerator {

    private final SettlementRepository settlementsRepository;
    private final ModuleTypeRepo moduleRepository;
    private final SourceLocationRepository sourceLocationRepository;
    private final FileConfigRepository fileConfigRepository;

    
    private static final Set<String> FBL_BINS = Set.of(
            "464160",
            "522057",
            "411999",
            "558363",
            "459253",
            "423932",
            "423933",
            "53020044"
    );

    @Override
    public SettlementProcessResponse process(SettlementProcessRequest request) {

        int totalRead = 0;
        int totalInserted = 0;
        int totalSkipped = 0;

        List<Settlements> batch = new ArrayList<>();

        try {
           
            ModuleType moduleType = moduleRepository.findById(request.getModuleTypeId())
                    .orElseThrow(() -> new RuntimeException("Invalid moduleTypeId"));


            log.info("found module typE to be processsesd {}", moduleType);

           
            GlMaintenance glMaintenance = moduleType.getGlMaintenances().stream()
                    .findFirst()
                    .orElseThrow(() -> new RuntimeException("GL Maintenance not found"));

             log.info("found Gl maintenance to be processsesd {}", glMaintenance);       


            FileConfig reconfileConfig = fileConfigRepository
                    .findByGlMaintenanceIdAndSourceType(glMaintenance.getId(), SourceType.DESTINATION)
                    .orElseThrow(() -> new RuntimeException("File config not found"));

            log.info("found reconfile config to be processsesd {}", reconfileConfig);       
        


            SourceLocation sourceLocation = sourceLocationRepository
                    .findByReconFileConfigId(reconfileConfig.getId())
                    .orElseThrow(() -> new RuntimeException("Source location not found"));

            log.info("found sOurce location to be to be processsesd {}", sourceLocation);       
       

            
            FileConfig fileConfig = sourceLocation.getReconFileConfig();

           
            String fileName = fileConfig.getFileName();

            if (Boolean.TRUE.equals(fileConfig.getFileHasDate()) && fileConfig.getFileDateFormat() != null) {
                SimpleDateFormat sdf = new SimpleDateFormat(fileConfig.getFileDateFormat());
                String formattedDate = sdf.format(new SimpleDateFormat("yyyy-MM-dd").parse(request.getSettlementDate()));
                fileName += formattedDate;
            }

            fileName += fileConfig.getFileExtension();

            String fullPath = sourceLocation.getLocalPath() + fileName;
            log.info("Processing Kenswitch file: {}", fullPath);

            File file = new File(fullPath);
            if (!file.exists()) {
                throw new RuntimeException("File not found: " + fullPath);
            }

           
            try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
                String line;
                while ((line = reader.readLine()) != null) {

                    totalRead++;

                    try {
                        String[] parts = line.split(",");

                        if (parts.length < 5) {
                            totalSkipped++;
                            continue;
                        }

                       
                        String cardNumber = safeGet(parts, 0);
                        String reference = safeGet(parts, 13);
                        String dateStr = request.getSettlementDate();
                        String transTime = safeGet(parts, 17);
                        BigDecimal amount = parseAmount(safeGet(parts, 4));
                        String terminalNumber = safeGet(parts, 14);

                        // Skip zero amounts
                        if (Objects.equals(amount, BigDecimal.ZERO)) {
                            totalSkipped++;
                            continue;
                        }

                        // Divide amount by 100
                        amount = amount.divide(BigDecimal.valueOf(100));

                        Date settlementDate = parseDate(dateStr);

                        if (reference == null || reference.isEmpty()) {
                            totalSkipped++;
                            continue;
                        }

                        String bin = extractBin(cardNumber);
                        if (bin.isEmpty()) {
                            totalSkipped++;
                            continue;
                        }
                        String partTranType = resolvePartTranType(bin);

                       
                        Settlements settlement = Settlements.builder()
                                .transactionType("KENSWITCH")
                                .gl_account("L50210001")
                                .cardNumber(cardNumber)
                                .settlementDate(settlementDate)
                                .referenceNumber(reference)
                                .settlementAmount(amount)
                                .subsidiary("KEN")
                                .partTranType(partTranType)
                                .transParticular(transTime + " " + cardNumber + " " + reference + " Amount " + amount + " TID " + terminalNumber)
                                .terminalNumber(terminalNumber)
                                .moduleType(moduleType)
                                .glMaintenance(fileConfig.getGlMaintenance())
                                .build();

                        batch.add(settlement);
                        totalInserted++;

                        // Batch insert every 1000
                        if (batch.size() == 1000) {
                            settlementsRepository.saveAll(batch);
                            batch.clear();
                        }

                    } catch (Exception rowEx) {
                        log.error("Error processing line {}: {}", totalRead, rowEx.getMessage());
                        totalSkipped++;
                    }
                }

                // save remaining batch
                if (!batch.isEmpty()) {
                    settlementsRepository.saveAll(batch);
                }
            }

            return SettlementProcessResponse.builder()
                    .status("SUCCESS")
                    .message("Kenswitch TXT processed successfully")
                    .resolvedFilePath(fullPath)
                    .totalLinesRead(totalRead)
                    .totalInserted(totalInserted)
                    .totalSkipped(totalSkipped)
                    .build();

        } catch (Exception ex) {
            log.error("Kenswitch processing failed", ex);
            return SettlementProcessResponse.builder()
                    .status("FAILED")
                    .message(ex.getMessage())
                    .totalLinesRead(totalRead)
                    .totalInserted(totalInserted)
                    .totalSkipped(totalSkipped)
                    .build();
        }
    }

   

    @Transactional(readOnly = true)
    @Override
    public byte[] generate(SettlementProcessRequest request) {

        try {
            Date settlementDate = new SimpleDateFormat("yyyy-MM-dd")
                    .parse(request.getSettlementDate());

            List<Settlements> settlements = settlementsRepository
                    .findByModuleAndDate(request.getModuleTypeId(), settlementDate);

            if (settlements.isEmpty()) {
                throw new RuntimeException("No settlements found");
            }

            InputStream templateStream = getClass()
                    .getClassLoader()
                    .getResourceAsStream("templates/sample_posting_batch.xlsm");

            if (templateStream == null) {
                throw new RuntimeException("Template file not found in resources/templates/");
            }

            XSSFWorkbook workbook = new XSSFWorkbook(templateStream);

            //  GET EXISTING SHEET (DO NOT CREATE NEW)
            Sheet sheet = workbook.getSheetAt(0);


            //  DETECT TEMPLATE STRUCTURE

            Row templateRow = sheet.getRow(1); // sample/template row
            if (templateRow == null) {
                throw new RuntimeException("Template row not found (row 1)");
            }

            int lastColIndex = templateRow.getLastCellNum() - 1;

            Cell templateEndCell = templateRow.getCell(lastColIndex);
            if (templateEndCell == null) {
                throw new RuntimeException("END column not found in template");
            }

            // Extract END column style
            CellStyle endCellStyle = templateEndCell.getCellStyle();

            // Extract END value safely
            String endCellValue;
            if (templateEndCell.getCellType() == CellType.STRING) {
                endCellValue = templateEndCell.getStringCellValue();
            } else {
                endCellValue = "~~END~~";
            }

            //  CLEAR SAMPLE DATA (KEEP HEADER ROW 0)
            int lastRow = sheet.getLastRowNum();
            for (int i = 1; i <= lastRow; i++) {
                Row row = sheet.getRow(i);
                if (row != null) {
                    sheet.removeRow(row);
                }
            }

            // Reset row pointer
            int rowNum = 1;
            int currNo = 1;

            SimpleDateFormat initDateFormat = new SimpleDateFormat("dd/MM/yyyy");
            SimpleDateFormat valueDateFormat = new SimpleDateFormat("dd/MM/yyyy");

            Calendar cal = Calendar.getInstance();
            cal.setTime(settlementDate);

            String finCycle = "FY" + cal.get(Calendar.YEAR);
            String periodCode = new SimpleDateFormat("MMM").format(new Date());

            BigDecimal totalDebits = BigDecimal.ZERO;
            BigDecimal totalCredits = BigDecimal.ZERO;

            //  WRITE DATA FROM DB
            for (Settlements s : settlements) {

                Row row = sheet.createRow(rowNum++);

                row.createCell(0).setCellValue("EXTSYS");
                row.createCell(1).setCellValue("0050");
                row.createCell(2).setCellValue("000");
                row.createCell(3).setCellValue(currNo++);
                row.createCell(4).setCellValue("O");
                row.createCell(5).setCellValue(finCycle);
                row.createCell(6).setCellValue(periodCode);
                row.createCell(7).setCellValue("KES");
                row.createCell(8).setCellValue(initDateFormat.format(new Date()));

                row.createCell(9).setCellValue(s.getSettlementAmount().doubleValue());
                row.createCell(10).setCellValue(s.getSettlementAmount().doubleValue());
                row.createCell(11).setCellValue(1);

                row.createCell(12).setCellValue(
                        s.getGl_account() != null ? s.getGl_account() : "L50210001"
                );

                row.createCell(13).setCellValue("000");
                row.createCell(14).setCellValue("ATA");
                row.createCell(15).setCellValue(s.getPartTranType());

                row.createCell(16).setCellValue(valueDateFormat.format(new Date()));
                row.createCell(17).setCellValue(s.getTransParticular());

                // Reference number goes just before END column
                row.createCell(lastColIndex - 1)
                        .setCellValue(s.getReferenceNumber());

                //  DYNAMIC END COLUMN
                Cell endCell = row.createCell(lastColIndex);
                endCell.setCellValue(endCellValue);
                endCell.setCellStyle(endCellStyle);

                // Track totals
                if ("D".equalsIgnoreCase(s.getPartTranType())) {
                    totalDebits = totalDebits.add(s.getSettlementAmount());
                } else {
                    totalCredits = totalCredits.add(s.getSettlementAmount());
                }
            }

            //  BALANCING ROW
            BigDecimal difference = totalDebits.subtract(totalCredits);

            if (difference.compareTo(BigDecimal.ZERO) != 0) {

                BigDecimal balancingAmount = difference.abs();
                String balancingType = (difference.compareTo(BigDecimal.ZERO) > 0) ? "C" : "D";

                Row row = sheet.createRow(rowNum++);

                String formattedDateForText =
                        new SimpleDateFormat("dd.MM.yyyy").format(settlementDate);

                row.createCell(0).setCellValue("EXTSYS");
                row.createCell(1).setCellValue("0050");
                row.createCell(2).setCellValue("000");
                row.createCell(3).setCellValue(currNo++);
                row.createCell(4).setCellValue("O");
                row.createCell(5).setCellValue(finCycle);
                row.createCell(6).setCellValue(periodCode);
                row.createCell(7).setCellValue("KES");
                row.createCell(8).setCellValue(initDateFormat.format(new Date()));

                row.createCell(9).setCellValue(balancingAmount.doubleValue());
                row.createCell(10).setCellValue(balancingAmount.doubleValue());
                row.createCell(11).setCellValue(1);

                row.createCell(12).setCellValue("000000000002");
                row.createCell(13).setCellValue("000");
                row.createCell(14).setCellValue("ATA");
                row.createCell(15).setCellValue(balancingType);

                row.createCell(16).setCellValue(valueDateFormat.format(new Date()));

                row.createCell(17).setCellValue(
                        "KENSWITCH Net Settlement " + formattedDateForText
                );

                row.createCell(lastColIndex - 1).setCellValue("");

                // END column
                Cell endCell = row.createCell(lastColIndex);
                endCell.setCellValue(endCellValue);
                endCell.setCellStyle(endCellStyle);
            }

            Row endRow = sheet.createRow(rowNum++);
            for (int i = 0; i <= lastColIndex; i++) {
                Cell terminalEndCell = endRow.createCell(i);
                terminalEndCell.setCellValue(endCellValue);
                terminalEndCell.setCellStyle(endCellStyle); 
            }

            //  AUTO SIZE (OPTIONAL)
            for (int i = 0; i < 19; i++) {
                sheet.autoSizeColumn(i);
            }

            //  VERY IMPORTANT → PRESERVE FORMULAS / MACROS
            workbook.setForceFormulaRecalculation(true);

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            workbook.write(bos);
            workbook.close();

            return bos.toByteArray();

        } catch (Exception e) {
            throw new RuntimeException("Failed to generate posting file: " + e.getMessage(), e);
        }
    }

    private String resolvePartTranType(String bin) {
        return FBL_BINS.contains(bin) ? "D" : "C";
    }

    private String extractBin(String cardNumber) {
        if (cardNumber == null || cardNumber.length() < 6) return "";
        return cardNumber.substring(0, 6);
    }

    private String safeGet(String[] parts, int index) {
        return (index < parts.length) ? parts[index].trim() : "";
    }

    private BigDecimal parseAmount(String value) {
        try {
            return new BigDecimal(value);
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }


    private Date parseDate(String value) {
        try { return new SimpleDateFormat("yyyy-MM-dd").parse(value); }
        catch (Exception e) {
            throw new RuntimeException("Invalid settlement date format: " + value, e);
        }
    }
}