package co.ke.emtechhousee.emtr.Settlements.shared.service.processors;

import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessResponse;
import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.Settlements.shared.Interface.SettlementProcessor;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

@Service("KENSWITCH")
@RequiredArgsConstructor
@Slf4j
public class KenswitchSettlementProcessor implements SettlementProcessor {

    private final SettlementRepository settlementsRepository;
    private final ModuleTypeRepo moduleRepository;
    private final SourceLocationRepository sourceLocationRepository;

    
    private static final Set<String> FBL_BINS = Set.of(
            "464160",
            "522057",
            "411999",
            "558363",
            "459253",
            "423932",
            "423933"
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
           
            SourceLocation sourceLocation = sourceLocationRepository
                    .findByReconFileConfig_GlMaintenance_ModuleType_Id(request.getModuleTypeId())
                    .orElseThrow(() -> new RuntimeException("Source location not found"));

            
            FileConfig fileConfig = sourceLocation.getReconFileConfig();

           
            String fileName = fileConfig.getFileName();

            if (Boolean.TRUE.equals(fileConfig.getFileHasDate()) && fileConfig.getFileDateFormat() != null) {
                SimpleDateFormat sdf = new SimpleDateFormat(fileConfig.getFileDateFormat());
                String formattedDate = sdf.format(new SimpleDateFormat("yyyy-MM-dd").parse(request.getSettlementDate()));
                fileName += formattedDate;
            }

            fileName += fileConfig.getFileExtension();

            String fullPath = sourceLocation.getLocalPath() + "/" + fileName;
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

                        // =========================
                        // Extract required fields
                        // =========================
                        String cardNumber = safeGet(parts, 0);
                        String reference = safeGet(parts, 13);
                        String dateStr = safeGet(parts, parts.length - 1);
                        String transTime = safeGet(parts, 17);
                        Double amount = parseAmount(safeGet(parts, 4));

                        // Skip zero amounts
                        if (amount == 0.0) {
                            totalSkipped++;
                            continue;
                        }

                        // Divide amount by 100
                        amount = amount / 100;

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
                                .gl_account("AUTO")
                                .settlementDate(settlementDate)
                                .referenceNumber(reference)
                                .settlementAmount(amount)
                                .subsidiary(cardNumber)
                                .partTranType(partTranType)
                                .transParticular(transTime + " " + cardNumber + " " + reference + " Amount " + amount)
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

    private String resolvePartTranType(String bin) {
        return FBL_BINS.contains(bin) ? "D" : "C";
    }

    private String extractBin(String cardNumber) {
        if (cardNumber == null || cardNumber.length() < 6) {
            return "";
        }
        return cardNumber.substring(0, 6);
    }

  
    private String safeGet(String[] parts, int index) {
        return (index < parts.length) ? parts[index].trim() : "";
    }

    private Double parseAmount(String value) {
        try {
            return Double.parseDouble(value);
        } catch (Exception e) {
            return 0.0;
        }
    }

    private Date parseDate(String value) {
        try {
            return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS").parse(value);
        } catch (Exception e) {
            return new Date();
        }
    }
}