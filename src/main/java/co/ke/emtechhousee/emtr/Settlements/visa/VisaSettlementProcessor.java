package co.ke.emtechhousee.emtr.Settlements.visa;

import co.ke.emtechhousee.emtr.Settlements.shared.Interface.PostingFileGenerator;
import co.ke.emtechhousee.emtr.Settlements.shared.Interface.SettlementProcessor;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessResponse;
import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.Settlements.visa.readers.EpinFileReader;
import co.ke.emtechhousee.emtr.Settlements.visa.readers.FblkCsvReader;
import co.ke.emtechhousee.emtr.Settlements.visa.readers.SmsReportReader;
import co.ke.emtechhousee.emtr.Settlements.visa.readers.VssReportReader;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Visa Settlement processor.
 *
 * File resolution follows the same pattern used across the codebase:
 *  1. Get all FileConfigs for the module's GL via
 *     {@code fileConfigRepository.findAllByGlMaintenanceIdAndFileType(glId, DESTINATION)}
 *  2. Match each config's fileName against the 5 Visa file tags (VSS, VSS1, SMS, EPIN, FBLK)
 *  3. Resolve the actual directory via
 *     {@code sourceLocationRepository.findByReconFileConfigId(configId)} → localPath
 *  4. List matching files via {@code transactionFilePreview.listMatchingFiles()}
 *  5. Pass the resolved {@link File} to the appropriate reader.
 */
@Service("VISASETTLEMENTS")
@RequiredArgsConstructor
@Slf4j
public class VisaSettlementProcessor implements SettlementProcessor, PostingFileGenerator {

    private final SettlementRepository       settlementRepository;
    private final ModuleTypeRepo             moduleTypeRepo;
    private final FileConfigRepository       fileConfigRepository;
    private final SourceLocationRepository   sourceLocationRepository;
    private final TransactionFilePreview     transactionFilePreview;
    private final VssReportReader   vssReader;
    private final SmsReportReader   smsReader;
    private final EpinFileReader    epinReader;
    private final FblkCsvReader     fblkReader;

    @Override
    @Transactional
    public SettlementProcessResponse process(SettlementProcessRequest request) {
        int totalRead = 0, totalInserted = 0;
        List<Settlements> batch = new ArrayList<>();

        try {
            ModuleType moduleType = moduleTypeRepo.findById(request.getModuleTypeId())
                    .orElseThrow(() -> new RuntimeException(
                            "ModuleType not found: " + request.getModuleTypeId()));

            GlMaintenance glMaintenance = moduleType.getGlMaintenances().stream()
                    .findFirst()
                    .orElseThrow(() -> new RuntimeException(
                            "No GL Maintenance linked to module"));

            String settlementDateStr = request.getSettlementDate(); // "yyyy-MM-dd"

            log.info("[VisaSettlementProcessor] START — moduleTypeId={} glMaintenanceId={} settlementDate='{}'",
                    moduleType.getId(), glMaintenance.getId(), settlementDateStr);

            // Fetch all DESTINATION FileConfigs for the GL
            List<FileConfig> configs = fileConfigRepository.findAllByGlMaintenanceIdAndFileType(
                    glMaintenance.getId(), SourceType.SETTLEMENT);

            log.info("[VisaSettlementProcessor] Found {} FileConfig(s) for GL id={}",
                    configs.size(), glMaintenance.getId());

            for (FileConfig config : configs) {
                log.info("[VisaSettlementProcessor] Evaluating FileConfig id={} fileName='{}' extension='{}' fileType='{}'",
                        config.getId(), config.getFileName(),
                        config.getFileExtension(), config.getFileType());

                String tag = resolveTag(config.getFileName());
                if (tag == null) {
                    log.info("[VisaSettlementProcessor] fileName='{}' does not match any Visa tag (VSS/VSS1/SMS/EPIN/FBLK) — skipping",
                            config.getFileName());
                    continue;
                }
                log.info("[VisaSettlementProcessor] fileName='{}' matched tag={}", config.getFileName(), tag);

                // Get local directory from SourceLocation
                SourceLocation sourceLocation = sourceLocationRepository
                        .findByReconFileConfigId(config.getId())
                        .orElse(null);

                if (sourceLocation == null || sourceLocation.getLocalPath() == null) {
                    log.warn("[VisaSettlementProcessor] [{}] No SourceLocation found for FileConfig id={} — skipping",
                            tag, config.getId());
                    continue;
                }
                log.info("[VisaSettlementProcessor] [{}] Raw localPath='{}'", tag, sourceLocation.getLocalPath());

                // Resolve path placeholders (e.g. {year:yyyy}, {month:MMM})
                String localPath = sourceLocation.getLocalPath();
                if (localPath.contains("{")) {
                    localPath = transactionFilePreview.resolvePath(localPath, settlementDateStr, null);
                    log.info("[VisaSettlementProcessor] [{}] Resolved localPath='{}'", tag, localPath);
                }

                File dir = new File(localPath);
                log.info("[VisaSettlementProcessor] [{}] Checking directory: exists={} isDirectory='{}'",
                        tag, dir.exists(), dir.getAbsolutePath());

                if (!dir.exists() || !dir.isDirectory()) {
                    log.warn("[VisaSettlementProcessor] [{}] Directory not found or not a directory: '{}'",
                            tag, dir.getAbsolutePath());
                    continue;
                }

                // Find matching files in the directory
                List<File> matchingFiles = transactionFilePreview.listMatchingFiles(
                        dir, config, settlementDateStr, null);

                log.info("[VisaSettlementProcessor] [{}] Found {} matching file(s) in '{}'",
                        tag, matchingFiles.size(), dir.getAbsolutePath());

                if (matchingFiles.isEmpty()) {
                    log.warn("[VisaSettlementProcessor] [{}] No files matched pattern='{}' date='{}' ext='{}' in '{}'",
                            tag, config.getFileName(), settlementDateStr,
                            config.getFileExtension(), dir.getAbsolutePath());
                    continue;
                }

                for (File file : matchingFiles) {
                    log.info("[VisaSettlementProcessor] [{}] Reading file: '{}' (size={} bytes)",
                            tag, file.getAbsolutePath(), file.length());
                    List<Settlements> rows = readFile(tag, file, settlementDateStr,
                            moduleType, glMaintenance);
                    batch.addAll(rows);
                    totalRead += rows.size();
                    log.info("[VisaSettlementProcessor] [{}] Finished '{}' → {} records parsed",
                            tag, file.getName(), rows.size());
                }
            }

            if (!batch.isEmpty()) {
                settlementRepository.saveAll(batch);
                totalInserted = batch.size();
                log.info("[VisaSettlementProcessor] Saved {} records total", totalInserted);
            } else {
                log.warn("[VisaSettlementProcessor] No records found across all Visa files");
            }

            return SettlementProcessResponse.builder()
                    .status("SUCCESS")
                    .message("VISA SETTLEMENT processed successfully")
                    .totalLinesRead(totalRead)
                    .totalInserted(totalInserted)
                    .totalSkipped(totalRead - totalInserted)
                    .build();

        } catch (Exception ex) {
            log.error("[VisaSettlementProcessor] Processing failed", ex);
            return SettlementProcessResponse.builder()
                    .status("FAILED")
                    .message(ex.getMessage())
                    .totalLinesRead(totalRead)
                    .totalInserted(totalInserted)
                    .totalSkipped(0)
                    .build();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] generate(SettlementProcessRequest request) {
        throw new UnsupportedOperationException("Visa posting file generation not yet implemented");
    }

    // ── File dispatch ──────────────────────────────────────────────────────────

    private List<Settlements> readFile(String tag, File file, String settlementDateStr,
                                       ModuleType moduleType, GlMaintenance glMaintenance) {
        try {
            Date settlementDate = new SimpleDateFormat("yyyy-MM-dd").parse(settlementDateStr);

            // Human-readable file name stored on every Settlements record
            String fileName = switch (tag) {
                case "VSS"  -> "VSS_EVNG";
                case "VSS1" -> "VSS_MNG";
                case "SMS"  -> "ATM";
                case "EPIN" -> "EPIN";
                case "FBLK" -> "FBLK";
                default     -> tag;
            };

            return switch (tag) {
                case "VSS"  -> vssReader.read(file.getAbsolutePath(), fileName, moduleType, glMaintenance);
                case "VSS1" -> vssReader.read(file.getAbsolutePath(), fileName, moduleType, glMaintenance);
                case "SMS"  -> smsReader.read(file.getAbsolutePath(), fileName, moduleType, glMaintenance);
                case "EPIN" -> epinReader.read(file.getAbsolutePath(), fileName, settlementDate, moduleType, glMaintenance);
                case "FBLK" -> fblkReader.read(file.getAbsolutePath(), fileName, settlementDate, moduleType, glMaintenance);
                default     -> { log.warn("Unknown tag: {}", tag); yield List.of(); }
            };
        } catch (Exception e) {
            log.error("[VisaSettlementProcessor] Failed reading {} file {}: {}",
                    tag, file.getName(), e.getMessage());
            return List.of();
        }
    }

    // ── Tag resolution ─────────────────────────────────────────────────────────

    /**
     * Match a FileConfig fileName against the 5 Visa file tags.
     * Returns null if no match (config belongs to a different file type).
     */
    private String resolveTag(String configFileName) {
        if (configFileName == null) return null;
        String lower = configFileName.toLowerCase();
        if (lower.contains("vss1") || lower.contains("vss_1")) return "VSS1";
        if (lower.contains("vss"))                              return "VSS";
        if (lower.contains("sms"))                              return "SMS";
        if (lower.contains("epin"))                             return "EPIN";
        if (lower.contains("fblk") || lower.contains("visa incoming")) return "FBLK";
        return null;
    }
}
