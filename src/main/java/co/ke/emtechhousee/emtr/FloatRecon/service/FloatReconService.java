package co.ke.emtechhousee.emtr.FloatRecon.service;

import co.ke.emtechhousee.emtr.FloatRecon.dto.*;
import co.ke.emtechhousee.emtr.FloatRecon.model.BranchConfig;
import co.ke.emtechhousee.emtr.FloatRecon.model.FloatReconRecord;
import co.ke.emtechhousee.emtr.FloatRecon.reader.FloatCoreFileReader;
import co.ke.emtechhousee.emtr.FloatRecon.reader.FloatThirdPartyFileReader;
import co.ke.emtechhousee.emtr.FloatRecon.repository.BranchConfigRepository;
import co.ke.emtechhousee.emtr.FloatRecon.model.FloatCoreRecord;
import co.ke.emtechhousee.emtr.FloatRecon.model.FloatTpRecord;
import co.ke.emtechhousee.emtr.FloatRecon.repository.FloatCoreRecordRepository;
import co.ke.emtechhousee.emtr.FloatRecon.repository.FloatReconRecordRepository;
import co.ke.emtechhousee.emtr.FloatRecon.repository.FloatTpRecordRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Orchestrates the FLOAT reconciliation.
 *
 * File location uses the existing FileConfig + SourceLocation configs (path, filename,
 * date format, session placeholder) — exactly as configured by the user.
 * Files are read directly by FloatCoreFileReader / FloatThirdPartyFileReader
 * without going through the GFR column-mapping layer.
 *
 *  1. Resolve files from disk using FileConfig + SourceLocation
 *  2. Log every resolved path and filename
 *  3. Read files via the float-specific readers → CoreFileRow / ThirdPartyFileRow
 *  4. Aggregate balances, compute variances, save FloatReconRecord, return response
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class FloatReconService {

    private final FloatCoreFileReader        coreFileReader;
    private final FloatThirdPartyFileReader  thirdPartyFileReader;
    private final BranchConfigRepository     branchConfigRepository;
    private final FloatReconRecordRepository floatReconRecordRepository;
    private final FloatCoreRecordRepository  floatCoreRecordRepository;
    private final FloatTpRecordRepository    floatTpRecordRepository;
    private final ModuleTypeRepo             moduleTypeRepo;
    private final GlMaintenanceRepository    glMaintenanceRepository;
    private final SubsidiaryConfigImpl       subsidiaryConfig;
    private final BranchConfigService        branchConfigService;
    private final FileConfigRepository       fileConfigRepository;
    private final SourceLocationRepository   sourceLocationRepository;
    private final ModuleSessionRepository    moduleSessionRepository;

    // ── Main entry-point called from ReconciliationEngine ──────────────────

    /**
     * Called from ReconciliationEngine when ReconType == FLOAT.
     *
     * @param moduleType    the module being reconciled
     * @param processingDateStr  the reconciliation date
     * @param processingDate
     * @param sessionId
     * @return ResponseEntity containing the reconciliation result
     */
    @Transactional
    public ResponseEntity<EntityResponse<?>> executeFloatRecon(
            ModuleType moduleType,
            String processingDateStr,
            Date processingDate,
            Long sessionId) throws Exception {

        Long moduleTypeId = moduleType.getId();
        log.info("[FloatRecon] ═══════════════════════════════════════════════");
        log.info("[FloatRecon] Starting float reconciliation  module={}, date={}", moduleTypeId, processingDateStr);

        // 1. Resolve session name (used for path/filename placeholders)
        String sessionName = null;
        if (sessionId != null) {
            ModuleSession session = moduleSessionRepository.findById(sessionId).orElse(null);
            if (session != null) {
                sessionName = session.getSessionName();
                log.info("[FloatRecon] Session: {} (id={})", sessionName, sessionId);
            }
        }

        // 2. Load branch configs — used AFTER file reading to identify rows
        List<BranchConfig> branches = branchConfigRepository.findByModuleType_IdAndStatusTrue(moduleTypeId);
        if (branches.isEmpty()) {
            log.warn("[FloatRecon] No active branch configurations found for module={}. Files will still be read but no rows will be matched.", moduleType.getModuleName());
        } else {
            log.info("[FloatRecon] {} active branch config(s) found", branches.size());
        }

        // 3. Get first GL for this module
        List<GlMaintenance> gls = glMaintenanceRepository.findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId);
        if (gls.isEmpty()) {
            throw new ResourceNotFoundException("No active GLs configured under this module");
        }
        Long firstGlId = gls.getFirst().getId();

        // 4. Resolve + read core files (SOURCE) directly from disk
        List<File> coreFiles = resolveFiles(firstGlId, SourceType.SOURCE, processingDateStr, sessionName);
        List<CoreFileRow> coreRows = coreFileReader.read(coreFiles);

        // 5. Resolve + read third-party files (DESTINATION) directly from disk
        List<File> tpFiles = resolveFiles(firstGlId, SourceType.DESTINATION, processingDateStr, sessionName);
        List<ThirdPartyFileRow> tpRows = thirdPartyFileReader.read(tpFiles);

        // 6. Build per-branch core entities in memory (RRN lookup from branch config)
        String savedBy = subsidiaryConfig.getFullNameOrEmail();
        List<FloatCoreRecord> coreEntities = coreRows.stream()
                .map(r -> {
                    BranchConfig cfg = branchConfigRepository
                            .findByBranchNameIgnoreCaseAndModuleType_Id(r.getBranchName(), moduleTypeId)
                            .orElse(null);

                    String floatRrn       = cfg != null ? cfg.getFloatCode()       : null;
                    String superAgencyRrn = cfg != null ? cfg.getSuperAgencyCode() : null;

                    // Build comma-separated EXT RRN strings for audit + matching
                    String floatExtRrns = null;
                    String superAgencyExtRrns = null;
                    if (cfg != null) {
                        if (cfg.getFloatExtEntries() != null && !cfg.getFloatExtEntries().isEmpty()) {
                            floatExtRrns = cfg.getFloatExtEntries().stream()
                                    .map(co.ke.emtechhousee.emtr.FloatRecon.model.BranchExtEntry::getExtCode)
                                    .filter(c -> c != null && !c.isBlank())
                                    .collect(java.util.stream.Collectors.joining(","));
                        }
                        if (cfg.getSuperAgencyExtEntries() != null && !cfg.getSuperAgencyExtEntries().isEmpty()) {
                            superAgencyExtRrns = cfg.getSuperAgencyExtEntries().stream()
                                    .map(co.ke.emtechhousee.emtr.FloatRecon.model.BranchExtEntry::getExtCode)
                                    .filter(c -> c != null && !c.isBlank())
                                    .collect(java.util.stream.Collectors.joining(","));
                        }
                    } else {
                        log.warn("[FloatRecon] No branch config found for branch='{}' — RRNs will be null", r.getBranchName());
                    }

                    return FloatCoreRecord.builder()
                            .moduleType(moduleType)
                            .reconDate(processingDate)
                            .branchName(r.getBranchName())
                            .floatGlCode(r.getFloatGlCode())
                            .floatBalance(r.getFloatBalance())
                            .superAgencyGlCode(r.getSuperAgencyGlCode())
                            .superAgencyBalance(r.getSuperAgencyBalance())
                            .floatRrn(floatRrn)
                            .floatExtRrns(floatExtRrns)
                            .superAgencyRrn(superAgencyRrn)
                            .superAgencyExtRrns(superAgencyExtRrns)
                            .createdBy(savedBy)
                            .build();
                })
                .toList();

        // 7. Build per-store TP entities in memory
        List<FloatTpRecord> tpEntities = tpRows.stream()
                .map(r -> FloatTpRecord.builder()
                        .moduleType(moduleType)
                        .reconDate(processingDate)
                        .storeShortCode(r.getStoreShortCode())
                        .accountTypeName(r.getAccountTypeName())
                        .receiptNumber(r.getReceiptNumber())
                        .startTimestamp(r.getStartTimestamp())
                        .endTimestamp(r.getEndTimestamp())
                        .transactionPartyDetails(r.getTransactionPartyDetails())
                        .creditAmount(r.getCreditAmount())
                        .debitAmount(r.getDebitAmount())
                        .balance(r.getBalance())
                        .createdBy(savedBy)
                        .build())
                .toList();

        // 8. Reconcile in memory — sets recon statuses on both lists before any DB write
        performMatching(coreEntities, tpEntities);

        // 9. Persist — delete previous run for same date first, then save matched results
        floatCoreRecordRepository.deleteByModuleType_IdAndReconDate(moduleTypeId, processingDate);
        floatCoreRecordRepository.saveAll(coreEntities);
        log.info("[FloatRecon] Saved {} core branch record(s) to float_core_record", coreEntities.size());

        floatTpRecordRepository.deleteByModuleType_IdAndReconDate(moduleTypeId, processingDate);
        floatTpRecordRepository.saveAll(tpEntities);
        log.info("[FloatRecon] Saved {} third-party store record(s) to float_tp_record", tpEntities.size());

        // 10. Derive summary status from per-record matching results
        long totalCore      = coreEntities.size();
        long matchedCore    = coreEntities.stream().filter(c -> "MATCHED".equals(c.getReconStatus())).count();
        long exceptionCore  = totalCore - matchedCore;

        long totalTp        = tpEntities.size();
        long matchedTp      = tpEntities.stream().filter(t -> "MATCHED".equals(t.getReconStatus())).count();
        long exceptionTp    = totalTp - matchedTp;

        String summaryStatus;
        String remarks;

        if (totalCore == 0 || totalTp == 0) {
            summaryStatus = "PARTIAL";
            remarks = (totalCore == 0 ? "Core file produced no matching rows. " : "")
                    + (totalTp  == 0 ? "Third-party file produced no matching rows." : "");
        } else if (exceptionCore == 0 && exceptionTp == 0) {
            summaryStatus = "MATCHED";
            remarks = "All records matched successfully.";
        } else {
            summaryStatus = "EXCEPTION";
            remarks = "Core exceptions: " + exceptionCore + "/" + totalCore
                    + " | TP exceptions: " + exceptionTp + "/" + totalTp;
        }
        log.info("[FloatRecon] Summary: status={} | {}", summaryStatus, remarks);

        // 11. Aggregate totals for the summary record
        BigDecimal totalFloatBalance       = coreEntities.stream()
                .map(FloatCoreRecord::getFloatBalance).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalSuperAgencyBalance = coreEntities.stream()
                .map(FloatCoreRecord::getSuperAgencyBalance).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalMpesaFloat         = tpEntities.stream()
                .map(FloatTpRecord::getBalance).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        log.info("[FloatRecon] Core    → floatBalance={}, superAgencyBalance={}", totalFloatBalance, totalSuperAgencyBalance);
        log.info("[FloatRecon] MpesaTP → mpesaFloat={}", totalMpesaFloat);

        // 12. Upsert FloatReconRecord summary
        FloatReconRecord record = floatReconRecordRepository
                .findByModuleType_IdAndReconDate(moduleTypeId, processingDate)
                .orElse(FloatReconRecord.builder()
                        .moduleType(moduleType)
                        .reconDate(processingDate)
                        .build());

        record.setFloatBalance(totalFloatBalance);
        record.setSuperAgencyBalance(totalSuperAgencyBalance);
        record.setMpesaFloat(totalMpesaFloat);
        record.setMpesaSuperAgencyFloat(BigDecimal.ZERO);
        record.setFloatVariance(totalFloatBalance.subtract(totalMpesaFloat));
        record.setSuperAgencyVariance(totalSuperAgencyBalance);
        record.setReconStatus(summaryStatus);
        record.setRemarks(remarks);
        record.setCreatedBy(subsidiaryConfig.getFullNameOrEmail());

        floatReconRecordRepository.save(record);
        log.info("[FloatRecon] Summary record saved id={}", record.getId());
        log.info("[FloatRecon] ═══════════════════════════════════════════════");

        return ResponseEntity.ok(EntityResponse.builder()
                .message("Float reconciliation completed — " + summaryStatus)
                .statusCode(200)
                .reconStatus("MATCHED".equals(summaryStatus))
                .entity(toDTO(record))
                .build());
    }

    // ── Per-record matching ────────────────────────────────────────────────

    /**
     * Reconciles in-memory lists before any DB write.
     *
     * Float side:
     *   Sum balances from main floatRrn store + all floatExtRrns stores in the TP file.
     *   Compare the sum against core.floatBalance.
     *
     * Super-agency side:
     *   Sum balances from main superAgencyRrn store + all superAgencyExtRrns stores in TP.
     *   Compare the sum against core.superAgencyBalance.
     *
     * core.floatReconStatus       → MATCHED / EXCEPTION
     * core.superAgencyReconStatus → MATCHED / EXCEPTION
     * core.reconStatus            → MATCHED only when both sides MATCHED, else EXCEPTION
     * tp.reconStatus              → MATCHED when used by either side, else EXCEPTION
     */
    private void performMatching(List<FloatCoreRecord> coreRecords, List<FloatTpRecord> tpRecords) {

        // Build storeShortCode → tp record map for O(1) lookups
        Map<String, FloatTpRecord> tpByCode = new HashMap<>();
        for (FloatTpRecord tp : tpRecords) {
            if (tp.getStoreShortCode() != null) {
                tpByCode.put(tp.getStoreShortCode().trim().toUpperCase(), tp);
            }
        }

        for (FloatCoreRecord core : coreRecords) {

            // ── Float side ────────────────────────────────────────────────
            String floatStatus = "EXCEPTION";
            if (core.getFloatRrn() != null && !core.getFloatRrn().isBlank()) {

                // Collect all store codes: main + EXT
                List<String> floatCodes = new ArrayList<>();
                floatCodes.add(core.getFloatRrn().trim().toUpperCase());
                if (core.getFloatExtRrns() != null && !core.getFloatExtRrns().isBlank()) {
                    for (String ec : core.getFloatExtRrns().split(",")) {
                        if (!ec.isBlank()) floatCodes.add(ec.trim().toUpperCase());
                    }
                }

                // Sum balances from all matched TP records
                BigDecimal tpFloatSum = BigDecimal.ZERO;
                List<FloatTpRecord> usedTpRecords = new ArrayList<>();
                for (String code : floatCodes) {
                    FloatTpRecord tp = tpByCode.get(code);
                    if (tp != null && tp.getBalance() != null) {
                        tpFloatSum = tpFloatSum.add(tp.getBalance());
                        usedTpRecords.add(tp);
                    }
                }

                if (core.getFloatBalance() != null
                        && core.getFloatBalance().compareTo(tpFloatSum) == 0
                        && !usedTpRecords.isEmpty()) {
                    floatStatus = "MATCHED";
                    usedTpRecords.forEach(tp -> tp.setReconStatus("MATCHED"));
                    log.info("[FloatRecon] Float MATCHED    branch='{}' codes={} coreBalance={} tpSum={}",
                            core.getBranchName(), floatCodes, core.getFloatBalance(), tpFloatSum);
                } else {
                    log.info("[FloatRecon] Float EXCEPTION  branch='{}' codes={} coreBalance={} tpSum={}",
                            core.getBranchName(), floatCodes, core.getFloatBalance(), tpFloatSum);
                }
            } else {
                log.warn("[FloatRecon] Float EXCEPTION  branch='{}' — floatRrn is null", core.getBranchName());
            }

            // ── Super-agency side ─────────────────────────────────────────
            String superAgencyStatus = "EXCEPTION";
            if (core.getSuperAgencyRrn() != null && !core.getSuperAgencyRrn().isBlank()) {

                // Collect all store codes: main + EXT
                List<String> saCodes = new ArrayList<>();
                saCodes.add(core.getSuperAgencyRrn().trim().toUpperCase());
                if (core.getSuperAgencyExtRrns() != null && !core.getSuperAgencyExtRrns().isBlank()) {
                    for (String ec : core.getSuperAgencyExtRrns().split(",")) {
                        if (!ec.isBlank()) saCodes.add(ec.trim().toUpperCase());
                    }
                }

                // Sum balances from all matched TP records
                BigDecimal tpSaSum = BigDecimal.ZERO;
                List<FloatTpRecord> usedTpRecords = new ArrayList<>();
                for (String code : saCodes) {
                    FloatTpRecord tp = tpByCode.get(code);
                    if (tp != null && tp.getBalance() != null) {
                        tpSaSum = tpSaSum.add(tp.getBalance());
                        usedTpRecords.add(tp);
                    }
                }

                if (core.getSuperAgencyBalance() != null
                        && core.getSuperAgencyBalance().compareTo(tpSaSum) == 0
                        && !usedTpRecords.isEmpty()) {
                    superAgencyStatus = "MATCHED";
                    usedTpRecords.forEach(tp -> tp.setReconStatus("MATCHED"));
                    log.info("[FloatRecon] SuperAgency MATCHED    branch='{}' codes={} coreBalance={} tpSum={}",
                            core.getBranchName(), saCodes, core.getSuperAgencyBalance(), tpSaSum);
                } else {
                    log.info("[FloatRecon] SuperAgency EXCEPTION  branch='{}' codes={} coreBalance={} tpSum={}",
                            core.getBranchName(), saCodes, core.getSuperAgencyBalance(), tpSaSum);
                }
            } else {
                log.warn("[FloatRecon] SuperAgency EXCEPTION branch='{}' — superAgencyRrn is null", core.getBranchName());
            }

            // ── Overall status: MATCHED only when both sides matched ───────
            core.setFloatReconStatus(floatStatus);
            core.setSuperAgencyReconStatus(superAgencyStatus);
            core.setReconStatus("MATCHED".equals(floatStatus) && "MATCHED".equals(superAgencyStatus)
                    ? "MATCHED" : "EXCEPTION");
        }

        // Any TP record never touched by either side → EXCEPTION
        for (FloatTpRecord tp : tpRecords) {
            if (tp.getReconStatus() == null) {
                tp.setReconStatus("EXCEPTION");
            }
        }

        log.info("[FloatRecon] Matching complete — {} core record(s), {} TP record(s) processed",
                coreRecords.size(), tpRecords.size());
    }

    // ── File resolution ────────────────────────────────────────────────────

    /**
     * Resolves the actual File objects on disk for a given GL, source type and date.
     * Uses FileConfig (fileName, fileDateFormat, fileExtension, fileHasDate) and
     * SourceLocation (localPath) — the same configs already set up by the user.
     * Logs every directory scanned and every file found.
     */
    private List<File> resolveFiles(Long glId, SourceType sourceType, String reconDateStr, String sessionName) {

        List<FileConfig> configs = fileConfigRepository.findAllByGlMaintenanceIdAndFileType(glId, sourceType);

        if (configs.isEmpty()) {
            log.warn("[FloatRecon] No FileConfig found for glId={}, sourceType={}. Continuing without files.", glId, sourceType);
            return Collections.emptyList();
        }

        List<File> result = new ArrayList<>();

        for (FileConfig cfg : configs) {

            Optional<SourceLocation> srcLocOpt = sourceLocationRepository.findByReconFileConfigId(cfg.getId());
            if (srcLocOpt.isEmpty()) {
                log.warn("[FloatRecon] No SourceLocation for FileConfig id={}. Skipping.", cfg.getId());
                continue;
            }

            String localPath = srcLocOpt.get().getLocalPath();

            // Resolve path placeholders ({year:yyyy}, {month:MMM}, {SESSION}, etc.)
            if (localPath != null && localPath.contains("{")) {
                localPath = resolvePath(localPath, reconDateStr, sessionName);
            }

            log.info("[FloatRecon] Scanning directory: {}", localPath);

            File dir = new File(localPath);
            if (!dir.isDirectory() || !dir.exists()) {
                log.warn("[FloatRecon] Directory not found: {}. Skipping.", dir.getAbsolutePath());
                continue;
            }

            // Resolve filename placeholders ({SESSION})
            String fileNameBase = resolveFileName(cfg.getFileName(), sessionName);
            String dateStr      = Boolean.TRUE.equals(cfg.getFileHasDate())
                    ? formatFileDate(reconDateStr, cfg.getFileDateFormat())
                    : "";
            String ext          = cfg.getFileExtension().toLowerCase();

            log.info("[FloatRecon] Looking for files — base='{}', date='{}', ext='{}'", fileNameBase, dateStr, ext);

            File[] files = dir.listFiles();
            if (files == null) {
                log.warn("[FloatRecon] Cannot list files in: {}", dir.getAbsolutePath());
                continue;
            }

            for (File f : files) {
                if (!f.isFile()) continue;

                String name     = f.getName();
                String nameLower = name.toLowerCase();

                boolean matchesBase = fileNameBase == null || name.contains(fileNameBase);
                boolean matchesDate = dateStr.isEmpty() || nameLower.contains(dateStr.toLowerCase());
                boolean matchesExt  = nameLower.endsWith(ext);

                if (matchesBase && matchesDate && matchesExt) {
                    log.info("[FloatRecon] ✔ FOUND  [{} / {}] path={}", sourceType, name, f.getAbsolutePath());
                    result.add(f);
                } else {
                    log.debug("[FloatRecon] ✘ skip   [{} / {}] base={}, date={}, ext={}", sourceType, name, matchesBase, matchesDate, matchesExt);
                }
            }
        }

        if (result.isEmpty()) {
            log.warn("[FloatRecon] No files resolved for sourceType={}, glId={}, date={}", sourceType, glId, reconDateStr);
        } else {
            log.info("[FloatRecon] Total {} file(s) resolved for sourceType={}", result.size(), sourceType);
        }

        return result;
    }

    // ── Path/filename helpers (same logic as TransactionFilePreview) ───────

    private String resolvePath(String path, String reconDate, String sessionName) {
        if (path == null || !path.contains("{")) return path;

        Date date;
        try { date = new SimpleDateFormat("yyyy-MM-dd").parse(reconDate); }
        catch (Exception e) { throw new RuntimeException("Invalid recon date: " + reconDate, e); }

        Matcher m = Pattern.compile("\\{([^}]+)}").matcher(path);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            m.appendReplacement(sb, Matcher.quoteReplacement(resolvePlaceholder(m.group(1), date, sessionName)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private String resolvePlaceholder(String content, Date date, String sessionName) {
        if ("SESSION".equals(content)) return sessionName != null ? sessionName : "";
        String[] parts = content.split(":", 3);
        if (parts.length < 2) throw new IllegalArgumentException("Invalid placeholder: {" + content + "}");
        String formatted = new SimpleDateFormat(parts[1], Locale.ENGLISH).format(date);
        if (parts.length > 2 && sessionName != null && !sessionName.isEmpty()) {
            formatted += parts[2].replace("SESSION", sessionName);
        }
        return formatted;
    }

    private String resolveFileName(String pattern, String sessionName) {
        if (pattern == null || !pattern.contains("{")) return pattern;
        return pattern.replace("{SESSION}", sessionName != null ? sessionName : "");
    }

    private String formatFileDate(String dateStr, String dateFormat) {
        if (dateFormat == null || dateFormat.isBlank()) return "";
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd").parse(dateStr);
            return new SimpleDateFormat(dateFormat, Locale.ENGLISH).format(d);
        } catch (Exception e) {
            log.warn("[FloatRecon] Could not format date '{}' with format '{}': {}", dateStr, dateFormat, e.getMessage());
            return "";
        }
    }

    // ── Branch Config CRUD ─────────────────────────────────────────────────

    public ResponseEntity<EntityResponse<?>> saveBranchConfig(BranchConfigDTO dto) {
        return branchConfigService.save(dto);
    }

    public ResponseEntity<EntityResponse<?>> updateBranchConfig(Long id, BranchConfigDTO dto) {
        return branchConfigService.update(id, dto);
    }

    public ResponseEntity<EntityResponse<?>> deleteBranchConfig(Long id) {
        return branchConfigService.delete(id);
    }

    public ResponseEntity<EntityResponse<?>> getBranchConfigs(Long moduleTypeId, String search, Pageable pageable) {
        return branchConfigService.getAll(moduleTypeId, search, pageable);
    }

    // ── Float Recon Records query ──────────────────────────────────────────

    public ResponseEntity<EntityResponse<?>> getReconRecords(Long moduleTypeId, Date reconDate, String status, Pageable pageable) {
        Page<FloatReconRecord> page = floatReconRecordRepository.search(moduleTypeId, reconDate, status, pageable);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("data",        page.getContent().stream().map(this::toDTO).toList());
        payload.put("currentPage", page.getNumber());
        payload.put("totalItems",  page.getTotalElements());
        payload.put("totalPages",  page.getTotalPages());
        return ResponseEntity.ok(EntityResponse.builder()
                .message("Float recon records fetched successfully")
                .statusCode(200)
                .entity(payload)
                .build());
    }

    // ── Mapper ─────────────────────────────────────────────────────────────

    private FloatReconResultDTO toDTO(FloatReconRecord r) {
        return FloatReconResultDTO.builder()
                .id(r.getId())
                .moduleTypeId(r.getModuleType().getId())
                .moduleTypeName(r.getModuleType().getModuleName())
                .reconDate(r.getReconDate())
                .superAgencyBalance(r.getSuperAgencyBalance())
                .floatBalance(r.getFloatBalance())
                .mpesaFloat(r.getMpesaFloat())
                .mpesaSuperAgencyFloat(r.getMpesaSuperAgencyFloat())
                .floatVariance(r.getFloatVariance())
                .superAgencyVariance(r.getSuperAgencyVariance())
                .reconStatus(r.getReconStatus())
                .remarks(r.getRemarks())
                .build();
    }
}

