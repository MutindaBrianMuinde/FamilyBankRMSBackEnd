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
import co.ke.emtechhousee.emtr.ReconEngine.enums.PreConditionAction;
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
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


@Service
@Slf4j
@RequiredArgsConstructor
public class  FloatReconService {

    private final FloatCoreFileReader        coreFileReader;
    private final FloatThirdPartyFileReader  thirdPartyFileReader;
    private final BranchConfigRepository     branchConfigRepository;
    private final FloatReconRecordRepository floatReconRecordRepository;
    private final FloatCoreRecordRepository  floatCoreRecordRepository;
    private final FloatTpRecordRepository    floatTpRecordRepository;
    private final ModuleTypeRepo             moduleTypeRepo; // kept for future use
    private final GlMaintenanceRepository    glMaintenanceRepository;
    private final SubsidiaryConfigImpl       subsidiaryConfig;
    private final BranchConfigService        branchConfigService;
    private final FileConfigRepository       fileConfigRepository;
    private final SourceLocationRepository   sourceLocationRepository;
    private final ModuleSessionRepository    moduleSessionRepository;
    private final ReconMgtService            reconMgtService;
    private final ReconHelperMethods         helperMethods;
    private final FloatReconExportService    floatReconExportService;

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
        Instant executionStartTime = Instant.now();
        boolean reconSuccess  = false;
        // Only true once we have passed all pre-flight checks and started actual processing.
        // We must NOT write a ReconMgt entry for pure validation failures (missing files, no GLs)
        // because those FAILED entries would prevent the first-recon "is first recon?" check
        // from working correctly on subsequent attempts.
        boolean reconAttempted = false;

        log.info("[FloatRecon] ═══════════════════════════════════════════════");
        log.info("[FloatRecon] Starting float reconciliation  module={}, date={}", moduleTypeId, processingDateStr);

        // ── 1. Recon-Mgt: already-done + skip-date checks ─────────────────
        EntityResponse<?> preconditionResult = helperMethods.validatePreconditions(processingDate, moduleType, null, PreConditionAction.RECON);
        if (preconditionResult != null) {
            log.warn("[FloatRecon] Precondition failed: {}", preconditionResult.getMessage());
            return ResponseEntity.status(preconditionResult.getStatusCode()).body(preconditionResult);
        }

        // ── 2. Resolve session name (used for path/filename placeholders) ──
        String sessionName = null;
        if (sessionId != null) {
            ModuleSession session = moduleSessionRepository.findById(sessionId).orElse(null);
            if (session != null) {
                sessionName = session.getSessionName();
                log.info("[FloatRecon] Session: {} (id={})", sessionName, sessionId);
            }
        }

        // GL list declared here so finally block can access it for ReconMgt save
        List<GlMaintenance> gls = null;

        try {
            // ── 3. Load branch configs ─────────────────────────────────────
            List<BranchConfig> branches = branchConfigRepository.findByModuleType_IdAndStatusTrue(moduleTypeId);
            if (branches.isEmpty()) {
                log.warn("[FloatRecon] No active branch configurations found for module={}. Files will still be read but no rows will be matched.", moduleType.getModuleName());
            } else {
                log.info("[FloatRecon] {} active branch config(s) found", branches.size());
            }

            // ── 4. Get first GL for this module ───────────────────────────
            gls = glMaintenanceRepository.findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId);
            if (gls.isEmpty()) {
                throw new ResourceNotFoundException("No active GLs configured under this module");
            }
            Long firstGlId = gls.getFirst().getId();

            // ── 5. Resolve + read core files (SOURCE) ─────────────────────
            List<File> coreFiles = resolveFiles(firstGlId, SourceType.SOURCE, processingDateStr, sessionName);
            if (coreFiles.isEmpty()) {
                String missingMsg = "Core (SOURCE) file is missing for module=" + moduleType.getModuleName()
                        + ", date=" + processingDateStr + ". Please upload or configure the source file before retrying.";
                log.error("[FloatRecon] {}", missingMsg);
                return ResponseEntity.badRequest().body(EntityResponse.builder()
                        .message(missingMsg).statusCode(400).reconStatus(false).build());
            }
            List<CoreFileRow> coreRows = coreFileReader.read(coreFiles);

            // ── 6. Resolve + read third-party files (DESTINATION) ─────────
            List<File> tpFiles = resolveFiles(firstGlId, SourceType.DESTINATION, processingDateStr, sessionName);
            if (tpFiles.isEmpty()) {
                String missingMsg = "Third-party (DESTINATION) file is missing for module=" + moduleType.getModuleName()
                        + ", date=" + processingDateStr + ". Please upload or configure the destination file before retrying.";
                log.error("[FloatRecon] {}", missingMsg);
                return ResponseEntity.badRequest().body(EntityResponse.builder()
                        .message(missingMsg).statusCode(400).reconStatus(false).build());
            }
            List<ThirdPartyFileRow> tpRows = thirdPartyFileReader.read(tpFiles);

            // Both files are present and read — from here on we are doing real work,
            // so a ReconMgt entry must be written regardless of what happens next.
            reconAttempted = true;

            // ── 7. Build per-branch core entities in memory ───────────────
            // NEW STRUCTURE: Core rows now have branchCode, resolve branchName from BranchConfig
            String savedBy = subsidiaryConfig.getFullNameOrEmail();
            
            // Build branchCode -> BranchConfig map for quick lookups
            Map<Integer, BranchConfig> configByCode = new HashMap<>();
            for (BranchConfig cfg : branches) {
                configByCode.put(cfg.getBranchCode(), cfg);
            }
            
            List<FloatCoreRecord> coreEntities = coreRows.stream()
                    .map(r -> {
                        Integer branchCode = r.getBranchCode();
                        BranchConfig cfg = configByCode.get(branchCode);

                        String branchName = cfg != null ? cfg.getBranchName() : "UNKNOWN-" + branchCode;
                        if (cfg == null) {
                            log.warn("[FloatRecon] No branch config found for branchCode={} — using placeholder name", branchCode);
                        }

                        return FloatCoreRecord.builder()
                                .moduleType(moduleType)
                                .reconDate(processingDate)
                                .branchCode(branchCode)
                                .branchName(branchName)
                                .floatGlCode(r.getFloatGlCode())
                                .floatBalance(r.getFloatBalance())
                                .superAgencyGlCode(r.getSuperAgencyGlCode())
                                .superAgencyBalance(r.getSuperAgencyBalance())
                                .createdBy(savedBy)
                                .build();
                    })
                    .toList();

            // ── 8. Build per-store TP entities in memory ──────────────────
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

            // ── 9. Reconcile in memory ────────────────────────────────────
            performMatching(coreEntities, tpEntities, branches, configByCode, moduleTypeId);

            // ── 10. Persist ───────────────────────────────────────────────
            floatCoreRecordRepository.deleteByModuleType_IdAndReconDate(moduleTypeId, processingDate);
            floatCoreRecordRepository.saveAll(coreEntities);
            log.info("[FloatRecon] Saved {} core branch record(s) to float_core_record", coreEntities.size());

            floatTpRecordRepository.deleteByModuleType_IdAndReconDate(moduleTypeId, processingDate);
            floatTpRecordRepository.saveAll(tpEntities);
            log.info("[FloatRecon] Saved {} third-party store record(s) to float_tp_record", tpEntities.size());

            // ── 11. Derive summary status ─────────────────────────────────
            long totalCore      = coreEntities.size();
            long matchedCore    = coreEntities.stream().filter(c -> "Match".equals(c.getReconStatus())).count();
            long exceptionCore  = totalCore - matchedCore;

            long totalTp        = tpEntities.size();
            long matchedTp      = tpEntities.stream().filter(t -> "Match".equals(t.getReconStatus())).count();
            long exceptionTp    = totalTp - matchedTp;

            String summaryStatus;
            String remarks;

            if (totalCore == 0 || totalTp == 0) {
                summaryStatus = "PARTIAL";
                remarks = (totalCore == 0 ? "Core file produced no matching rows. " : "")
                        + (totalTp  == 0 ? "Third-party file produced no matching rows." : "");
            } else if (exceptionCore == 0 && exceptionTp == 0) {
                summaryStatus = "Match";
                remarks = "All records Match successfully.";
            } else {
                summaryStatus = "EXCEPTION";
                remarks = "Core exceptions: " + exceptionCore + "/" + totalCore
                        + " | TP exceptions: " + exceptionTp + "/" + totalTp;
            }
            log.info("[FloatRecon] Summary: status={} | {}", summaryStatus, remarks);

            // ── 12. Aggregate totals for the summary record ───────────────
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

            // ── 13. Upsert FloatReconRecord summary ───────────────────────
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
            record.setFloatVariance(totalFloatBalance.add(totalMpesaFloat));
            record.setSuperAgencyVariance(totalSuperAgencyBalance);
            record.setReconStatus(summaryStatus);
            record.setRemarks(remarks);
            record.setCreatedBy(subsidiaryConfig.getFullNameOrEmail());

            floatReconRecordRepository.save(record);
            log.info("[FloatRecon] Summary record saved id={}", record.getId());
            log.info("[FloatRecon] ═══════════════════════════════════════════════");

            reconSuccess = true;

            return ResponseEntity.ok(EntityResponse.builder()
                    .message("Reconciliation completed successfully")
                    .statusCode(200)
                    .reconStatus(true)
                    .build());

        } finally {
            // ── 14. Save ReconMgt entry only when actual processing ran ───
            // Skipping for pure pre-flight failures (missing files, no GLs) keeps
            // the management table clean and lets the first-recon check work correctly.
            if (reconAttempted) {
                try {
                    reconMgtService.saveReconMgtDetails(
                            moduleType,
                            gls != null ? gls : Collections.emptyList(),
                            processingDate,
                            executionStartTime,
                            Instant.now(),
                            ModuleType.ProcessType.RECONCILIATION,
                            reconSuccess ? ReconMgtStatus.COMPLETED : ReconMgtStatus.FAILED,
                            null);
                } catch (Exception e) {
                    log.warn("[FloatRecon] Could not save ReconMgt entry: {}", e.getMessage());
                }
            } else {
                log.info("[FloatRecon] Skipping ReconMgt save — reconciliation did not reach processing stage.");
            }
        }
    }

    // ── Per-record matching ────────────────────────────────────────────────

    /**
     * Reconciles in-memory lists before any DB write.
     *
     * NEW STRUCTURE (2024):
     * - Core balances are CONSOLIDATED (single value per branch from CSV files)
     * - M-Pesa stores are SUMMED (main store + all EXT stores for that branch)
     * - Match when: Core balance == Sum of all M-Pesa stores for that branch
     * - FALLBACK: If a store code is not in today's file, use the last recorded balance from DB
     *
     * Float side:
     *   Sum balances from main floatCode + all floatExtEntries stores in the TP file.
     *   Compare the sum against core.floatBalance (already consolidated in core file).
     *
     * Super-agency side:
     *   Sum balances from main superAgencyCode + all superAgencyExtEntries stores in TP.
     *   Compare the sum against core.superAgencyBalance (already consolidated in core file).
     *
     * Results stored in core record:
     *   - mpesaFloatTotal: sum of all M-Pesa float stores for this branch
     *   - mpesaSuperAgencyTotal: sum of all M-Pesa SA stores for this branch
     *   - floatVariance: floatBalance - mpesaFloatTotal
     *   - superAgencyVariance: superAgencyBalance - mpesaSuperAgencyTotal
     *   - floatReconStatus: Match / EXCEPTION
     *   - superAgencyReconStatus: Match / EXCEPTION
     *   - reconStatus: Match only when all configured sides match
     */
    private void performMatching(List<FloatCoreRecord> coreRecords, List<FloatTpRecord> tpRecords,
                                 List<BranchConfig> branchConfigs, Map<Integer, BranchConfig> configByCode,
                                 Long moduleTypeId) {

        // Build storeShortCode → tp record map for O(1) lookups
        Map<String, FloatTpRecord> tpByCode = new HashMap<>();
        for (FloatTpRecord tp : tpRecords) {
            if (tp.getStoreShortCode() != null) {
                tpByCode.put(tp.getStoreShortCode().trim().toUpperCase(), tp);
            }
        }

        for (FloatCoreRecord core : coreRecords) {

            Integer branchCode = core.getBranchCode();
            BranchConfig cfg = configByCode.get(branchCode);

            // Determine which sides are actually configured for this branch
            boolean hasFloatSide = cfg != null
                    && cfg.getFloatCode() != null && !cfg.getFloatCode().isBlank()
                    && core.getFloatBalance() != null;
            boolean hasSaSide = cfg != null
                    && cfg.getSuperAgencyCode() != null && !cfg.getSuperAgencyCode().isBlank()
                    && core.getSuperAgencyBalance() != null;

            // ── Float side ────────────────────────────────────────────────
            String floatStatus = "EXCEPTION";
            BigDecimal mpesaFloatTotal = BigDecimal.ZERO;
            
            if (hasFloatSide) {
                // Collect all float store codes (main + all EXT)
                List<String> floatCodes = new ArrayList<>();
                floatCodes.add(cfg.getFloatCode().trim().toUpperCase());
                
                if (cfg.getFloatExtEntries() != null) {
                    for (var ext : cfg.getFloatExtEntries()) {
                        if (ext.getExtCode() != null && !ext.getExtCode().isBlank()) {
                            floatCodes.add(ext.getExtCode().trim().toUpperCase());
                        }
                    }
                }

                // Sum M-Pesa balances for all float stores
                // FALLBACK: If store not in today's file, use last recorded balance from DB
                List<FloatTpRecord> usedTpRecords = new ArrayList<>();
                boolean usedFallback = false;
                for (String code : floatCodes) {
                    FloatTpRecord tp = tpByCode.get(code);
                    if (tp != null && tp.getBalance() != null) {
                        mpesaFloatTotal = mpesaFloatTotal.add(tp.getBalance());
                        usedTpRecords.add(tp);
                    } else {
                        // Fallback: query database for last recorded balance
                        Optional<FloatTpRecord> fallbackTp = floatTpRecordRepository
                                .findTopByStoreShortCodeAndModuleType_IdOrderByReconDateDescCreatedAtDesc(code, moduleTypeId);
                        if (fallbackTp.isPresent() && fallbackTp.get().getBalance() != null) {
                            mpesaFloatTotal = mpesaFloatTotal.add(fallbackTp.get().getBalance());
                            usedFallback = true;
                            log.info("[FloatRecon] Float FALLBACK  branchCode={} store='{}' using balance={} from date={}",
                                    branchCode, code, fallbackTp.get().getBalance(), fallbackTp.get().getReconDate());
                        }
                    }
                }

                // Calculate variance (Core + M-Pesa since core is liability/negative)
                BigDecimal floatVar = core.getFloatBalance().add(mpesaFloatTotal);
                
                // Match: Variance is 0
                // - If variance = 0 AND we found TP records (or used fallback) → Match
                // - If variance = 0 AND both core and mpesa are 0 (no data) → Match (nothing to reconcile)
                // - Otherwise → EXCEPTION
                boolean bothZero = core.getFloatBalance().compareTo(BigDecimal.ZERO) == 0 
                        && mpesaFloatTotal.compareTo(BigDecimal.ZERO) == 0;
                boolean hasData = !usedTpRecords.isEmpty() || usedFallback;
                
                if (floatVar.compareTo(BigDecimal.ZERO) == 0 && (hasData || bothZero)) {
                    floatStatus = "Match";
                    usedTpRecords.forEach(tp -> tp.setReconStatus("Match"));
                    log.info("[FloatRecon] Float Match    branchCode={} branch='{}' codes={} coreBalance={} tpSum={} variance={} fallback={}",
                            branchCode, core.getBranchName(), floatCodes, core.getFloatBalance(), mpesaFloatTotal, floatVar, usedFallback);
                } else {
                    floatStatus = "EXCEPTION";
                    log.info("[FloatRecon] Float EXCEPTION  branchCode={} branch='{}' codes={} coreBalance={} tpSum={} variance={} fallback={}",
                            branchCode, core.getBranchName(), floatCodes, core.getFloatBalance(), mpesaFloatTotal, floatVar, usedFallback);
                }
            }

            // ── Super-agency side ─────────────────────────────────────────
            String superAgencyStatus = "EXCEPTION";
            BigDecimal mpesaSuperAgencyTotal = BigDecimal.ZERO;
            
            if (hasSaSide) {
                // Collect all super-agency store codes (main + all EXT)
                List<String> saCodes = new ArrayList<>();
                saCodes.add(cfg.getSuperAgencyCode().trim().toUpperCase());
                
                if (cfg.getSuperAgencyExtEntries() != null) {
                    for (var ext : cfg.getSuperAgencyExtEntries()) {
                        if (ext.getExtCode() != null && !ext.getExtCode().isBlank()) {
                            saCodes.add(ext.getExtCode().trim().toUpperCase());
                        }
                    }
                }

                // Sum M-Pesa balances for all super-agency stores
                // FALLBACK: If store not in today's file, use last recorded balance from DB
                List<FloatTpRecord> usedTpRecords = new ArrayList<>();
                boolean usedFallback = false;
                for (String code : saCodes) {
                    FloatTpRecord tp = tpByCode.get(code);
                    if (tp != null && tp.getBalance() != null) {
                        mpesaSuperAgencyTotal = mpesaSuperAgencyTotal.add(tp.getBalance());
                        usedTpRecords.add(tp);
                    } else {
                        // Fallback: query database for last recorded balance
                        Optional<FloatTpRecord> fallbackTp = floatTpRecordRepository
                                .findTopByStoreShortCodeAndModuleType_IdOrderByReconDateDescCreatedAtDesc(code, moduleTypeId);
                        if (fallbackTp.isPresent() && fallbackTp.get().getBalance() != null) {
                            mpesaSuperAgencyTotal = mpesaSuperAgencyTotal.add(fallbackTp.get().getBalance());
                            usedFallback = true;
                            log.info("[FloatRecon] SuperAgency FALLBACK  branchCode={} store='{}' using balance={} from date={}",
                                    branchCode, code, fallbackTp.get().getBalance(), fallbackTp.get().getReconDate());
                        }
                    }
                }

                // Calculate variance (Core + M-Pesa since core is liability/negative)
                BigDecimal saVar = core.getSuperAgencyBalance().add(mpesaSuperAgencyTotal);
                
                // Match: Variance is 0
                // - If variance = 0 AND we found TP records (or used fallback) → Match
                // - If variance = 0 AND both core and mpesa are 0 (no data) → Match (nothing to reconcile)
                // - Otherwise → EXCEPTION
                boolean bothZero = core.getSuperAgencyBalance().compareTo(BigDecimal.ZERO) == 0 
                        && mpesaSuperAgencyTotal.compareTo(BigDecimal.ZERO) == 0;
                boolean hasData = !usedTpRecords.isEmpty() || usedFallback;
                
                if (saVar.compareTo(BigDecimal.ZERO) == 0 && (hasData || bothZero)) {
                    superAgencyStatus = "Match";
                    usedTpRecords.forEach(tp -> tp.setReconStatus("Match"));
                    log.info("[FloatRecon] SuperAgency Match    branchCode={} branch='{}' codes={} coreBalance={} tpSum={} variance={} fallback={}",
                            branchCode, core.getBranchName(), saCodes, core.getSuperAgencyBalance(), mpesaSuperAgencyTotal, saVar, usedFallback);
                } else {
                    superAgencyStatus = "EXCEPTION";
                    log.info("[FloatRecon] SuperAgency EXCEPTION  branchCode={} branch='{}' codes={} coreBalance={} tpSum={} variance={} fallback={}",
                            branchCode, core.getBranchName(), saCodes, core.getSuperAgencyBalance(), mpesaSuperAgencyTotal, saVar, usedFallback);
                }
            }

            // Store M-Pesa totals and variances in core record
            core.setMpesaFloatTotal(mpesaFloatTotal);
            core.setMpesaSuperAgencyTotal(mpesaSuperAgencyTotal);
            
            // Calculate variances (Core + M-Pesa since core is liability/negative)
            BigDecimal floatVariance = core.getFloatBalance() != null 
                    ? core.getFloatBalance().add(mpesaFloatTotal) 
                    : BigDecimal.ZERO;
            BigDecimal saVariance = core.getSuperAgencyBalance() != null 
                    ? core.getSuperAgencyBalance().add(mpesaSuperAgencyTotal) 
                    : BigDecimal.ZERO;
            core.setFloatVariance(floatVariance);
            core.setSuperAgencyVariance(saVariance);

            core.setFloatReconStatus(floatStatus);
            core.setSuperAgencyReconStatus(superAgencyStatus);

            // Overall Match only when all configured sides match
            boolean floatOk = !hasFloatSide || "Match".equals(floatStatus);
            boolean saOk = !hasSaSide || "Match".equals(superAgencyStatus);
            boolean anyActive = hasFloatSide || hasSaSide;
            core.setReconStatus(anyActive && floatOk && saOk ? "Match" : "EXCEPTION");
        }

        // Any TP record not matched → EXCEPTION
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

    public ResponseEntity<EntityResponse<?>> getBranchConfigById(Long id) {
        return branchConfigService.getById(id);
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

    // ── Float Analytics ────────────────────────────────────────────────────

    /** Strips the time component so queries against DATE columns match correctly. */
    private Date truncateToDay(Date date) {
        if (date == null) return null;
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTime();
    }

    /**
     * Summary — same shape as DynamicAnalyticsService.getAnalyticsSummary:
     * {
     *   mode: "module_aggregate",
     *   aggregate: { totalCount, totalAmount, statusBreakdown: { Match:{count,amount,percentage}, EXCEPTION:{...} } },
     *   glBreakdown: [
     *     { glName:"CORE",       reconDate, totalCount, totalAmount, statusBreakdown, distinctStatuses },
     *     { glName:"THIRDPARTY", reconDate, totalCount, totalAmount, statusBreakdown, distinctStatuses }
     *   ],
     *   moduleId
     * }
     */
    @Transactional(readOnly = true)
    public co.ke.emtechhousee.emtr.Auth.AuthenticationModule.utils.EntityResponse getFloatAnalyticsSummary(
            Long moduleTypeId, Date reconDate) {

        co.ke.emtechhousee.emtr.Auth.AuthenticationModule.utils.EntityResponse response =
                new co.ke.emtechhousee.emtr.Auth.AuthenticationModule.utils.EntityResponse();
        try {
            String dateStr = new SimpleDateFormat("yyyy-MM-dd").format(truncateToDay(reconDate));

            List<FloatCoreRecord> coreRecords = floatCoreRecordRepository.findByModuleIdAndDate(moduleTypeId, dateStr);
            List<FloatTpRecord>   tpRecords   = floatTpRecordRepository.findByModuleIdAndDate(moduleTypeId, dateStr);

            // ── Build per-"GL" summaries (CORE table, THIRDPARTY table) ───
            Map<String, Object> coreSummary  = buildFloatGlSummary("CORE",       "SOURCE",      coreRecords, tpRecords, dateStr, true);
            Map<String, Object> tpSummary    = buildFloatGlSummary("THIRDPARTY", "DESTINATION", coreRecords, tpRecords, dateStr, false);

            List<Map<String, Object>> glBreakdown = List.of(coreSummary, tpSummary);

            // ── Aggregate across both ─────────────────────────────────────
            Map<String, Object> aggregate = buildFloatAggregate(glBreakdown);

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("mode",        "module_aggregate");
            payload.put("aggregate",   aggregate);
            payload.put("glBreakdown", glBreakdown);
            payload.put("moduleId",    moduleTypeId);

            response.setStatusCode(200);
            response.setEntity(payload);
            response.setMessage("Analytics summary retrieved successfully");
        } catch (Exception e) {
            log.error("[FloatAnalytics] Error building summary: {}", e.getMessage(), e);
            response.setStatusCode(500);
            response.setMessage("Error: " + e.getMessage());
        }
        return response;
    }

    /**
     * Transactions — same shape as DynamicAnalyticsService.getTransactionsByStatus:
     * entity: { content:[TransactionDTO-shaped], totalElements, totalPages, currentPage, size }
     *
     * Core records  → source = "SOURCE"
     * TP records    → source = "DESTINATION"
     * Both combined → source filter not applied (returns all)
     */
    @Transactional(readOnly = true)
    public co.ke.emtechhousee.emtr.Auth.AuthenticationModule.utils.EntityResponse getFloatRecordsByStatus(
            Long moduleTypeId, Date reconDate, String status,
            co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType sourceType,
            Pageable pageable) {

        co.ke.emtechhousee.emtr.Auth.AuthenticationModule.utils.EntityResponse response =
                new co.ke.emtechhousee.emtr.Auth.AuthenticationModule.utils.EntityResponse();
        try {
            // Use date string for the native query — avoids any timezone/temporal mismatch
            String dateStr = new SimpleDateFormat("yyyy-MM-dd").format(truncateToDay(reconDate));
            boolean allStatuses = status == null || "ALL".equalsIgnoreCase(status) || "*".equals(status);

            log.info("[FloatAnalytics] getFloatRecordsByStatus — moduleTypeId={}, dateStr={}, status='{}', sourceType={}",
                    moduleTypeId, dateStr, status, sourceType);

            List<co.ke.emtechhousee.emtr.FloatRecon.dto.FloatReconTransactionDTO> all = new ArrayList<>();

            boolean includeCore = sourceType == null
                    || sourceType == co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType.SOURCE;
            boolean includeTp   = sourceType == null
                    || sourceType == co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType.DESTINATION;

            if (includeCore) {
                List<FloatCoreRecord> coreList = floatCoreRecordRepository.findByModuleIdAndDate(moduleTypeId, dateStr);
                log.info("[FloatAnalytics] Core records found={}", coreList.size());
                coreList.stream()
                        .filter(r -> allStatuses || status.equalsIgnoreCase(r.getReconStatus()))
                        .map(this::coreToDTO)
                        .forEach(all::add);
            }
            if (includeTp) {
                List<FloatTpRecord> tpList = floatTpRecordRepository.findByModuleIdAndDate(moduleTypeId, dateStr);
                log.info("[FloatAnalytics] TP records found={}", tpList.size());
                tpList.stream()
                        .filter(r -> allStatuses || status.equalsIgnoreCase(r.getReconStatus()))
                        .map(this::tpToDTO)
                        .forEach(all::add);
            }

            int pageNum  = pageable.getPageNumber();
            int pageSize = pageable.getPageSize();
            int from     = Math.min(pageNum * pageSize, all.size());
            int to       = Math.min(from + pageSize, all.size());

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("content",       all.subList(from, to));
            result.put("totalElements", (long) all.size());
            result.put("totalPages",    pageSize > 0 ? (int) Math.ceil((double) all.size() / pageSize) : 1);
            result.put("currentPage",   pageNum);
            result.put("size",          pageSize);

            response.setStatusCode(200);
            response.setEntity(result);
            response.setMessage("Transactions retrieved successfully");
        } catch (Exception e) {
            log.error("[FloatAnalytics] Error fetching records: {}", e.getMessage(), e);
            response.setStatusCode(500);
            response.setMessage("Error: " + e.getMessage());
        }
        return response;
    }

    // ── Float Analytics helpers ────────────────────────────────────────────

    /** Builds a per-"GL" summary map for one side (CORE or THIRDPARTY). */
    private Map<String, Object> buildFloatGlSummary(
            String glName, String sourceName,
            List<FloatCoreRecord> coreRecords, List<FloatTpRecord> tpRecords,
            String dateStr, boolean isCore) {

        Map<String, Long>       statusCounts  = new LinkedHashMap<>();
        Map<String, BigDecimal> statusAmounts = new LinkedHashMap<>();

        if (isCore) {
            for (FloatCoreRecord r : coreRecords) {
                String s = r.getReconStatus() != null ? r.getReconStatus() : "UNKNOWN";
                BigDecimal amt = r.getFloatBalance() != null ? r.getFloatBalance() : BigDecimal.ZERO;
                statusCounts.merge(s, 1L, Long::sum);
                statusAmounts.merge(s, amt, BigDecimal::add);
            }
        } else {
            for (FloatTpRecord r : tpRecords) {
                String s = r.getReconStatus() != null ? r.getReconStatus() : "UNKNOWN";
                BigDecimal amt = r.getBalance() != null ? r.getBalance() : BigDecimal.ZERO;
                statusCounts.merge(s, 1L, Long::sum);
                statusAmounts.merge(s, amt, BigDecimal::add);
            }
        }

        long       totalCount  = statusCounts.values().stream().mapToLong(Long::longValue).sum();
        BigDecimal totalAmount = statusAmounts.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Map<String, Object>> statusBreakdown = new LinkedHashMap<>();
        statusCounts.forEach((s, cnt) -> {
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("count",  cnt);
            info.put("amount", statusAmounts.get(s));
            info.put("percentage", totalCount > 0
                    ? java.math.BigDecimal.valueOf((cnt * 100.0) / totalCount)
                              .setScale(2, java.math.RoundingMode.HALF_UP) + "%"
                    : "0%");
            statusBreakdown.put(s, info);
        });

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("glName",           glName);
        summary.put("glNumber",         sourceName);
        summary.put("reconDate",        dateStr);
        summary.put("totalCount",       totalCount);
        summary.put("totalAmount",      totalAmount);
        summary.put("statusBreakdown",  statusBreakdown);
        summary.put("distinctStatuses", statusCounts.keySet());
        return summary;
    }

    /** Combines two per-GL summaries into a module-level aggregate. */
    @SuppressWarnings("unchecked")
    private Map<String, Object> buildFloatAggregate(List<Map<String, Object>> glBreakdowns) {
        long       totalCount  = 0;
        BigDecimal totalAmount = BigDecimal.ZERO;
        Map<String, Long>       combinedCounts  = new LinkedHashMap<>();
        Map<String, BigDecimal> combinedAmounts = new LinkedHashMap<>();

        for (Map<String, Object> gl : glBreakdowns) {
            totalCount  += ((Number) gl.get("totalCount")).longValue();
            totalAmount  = totalAmount.add((BigDecimal) gl.get("totalAmount"));
            Map<String, Map<String, Object>> bd =
                    (Map<String, Map<String, Object>>) gl.get("statusBreakdown");
            if (bd != null) {
                bd.forEach((s, data) -> {
                    combinedCounts.merge(s,  ((Number) data.get("count")).longValue(),   Long::sum);
                    combinedAmounts.merge(s, (BigDecimal) data.get("amount"),            BigDecimal::add);
                });
            }
        }

        final long ft = totalCount;
        Map<String, Map<String, Object>> breakdown = new LinkedHashMap<>();
        combinedCounts.forEach((s, cnt) -> {
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("count",  cnt);
            info.put("amount", combinedAmounts.get(s));
            info.put("percentage", ft > 0
                    ? java.math.BigDecimal.valueOf((cnt * 100.0) / ft)
                              .setScale(2, java.math.RoundingMode.HALF_UP) + "%"
                    : "0%");
            breakdown.put(s, info);
        });

        Map<String, Object> agg = new LinkedHashMap<>();
        agg.put("totalCount",      totalCount);
        agg.put("totalAmount",     totalAmount);
        agg.put("statusBreakdown", breakdown);
        return agg;
    }

    /** Maps a FloatCoreRecord to FloatReconTransactionDTO using frontend-aligned field names. */
    private co.ke.emtechhousee.emtr.FloatRecon.dto.FloatReconTransactionDTO coreToDTO(FloatCoreRecord r) {
        long age = computeAgeInDays(r.getReconDate());
        String exReason = null;
        if (r.getFloatReconStatus() != null || r.getSuperAgencyReconStatus() != null) {
            exReason = (r.getFloatReconStatus() != null ? r.getFloatReconStatus() : "N/A")
                     + " | "
                     + (r.getSuperAgencyReconStatus() != null ? r.getSuperAgencyReconStatus() : "N/A");
        }
        return co.ke.emtechhousee.emtr.FloatRecon.dto.FloatReconTransactionDTO.builder()
                .id(r.getId())
                .source("SOURCE")
                .status(r.getReconStatus())
                .reconDate(r.getReconDate())
                .createdAt(r.getCreatedAt())
                .createdBy(r.getCreatedBy())
                .branchCode(r.getBranchCode())
                .rrn(String.valueOf(r.getBranchCode()))
                .tranId(r.getFloatGlCode())
                .tranAmount(r.getFloatBalance())
                .details(r.getBranchName())
                .tranParticular(r.getSuperAgencyGlCode())
                .exceptionReason(exReason)
                .initiationTime(r.getMpesaFloatTotal() != null ? r.getMpesaFloatTotal().toPlainString() : null)
                .completionTime(r.getMpesaSuperAgencyTotal() != null ? r.getMpesaSuperAgencyTotal().toPlainString() : null)
                .currentSourceClosingBal(r.getFloatBalance())
                .currentDestinationClosingBal(r.getSuperAgencyBalance())
                .floatVariance(r.getFloatVariance())
                .superAgencyVariance(r.getSuperAgencyVariance())
                .mpesaFloatTotal(r.getMpesaFloatTotal())
                .mpesaSuperAgencyTotal(r.getMpesaSuperAgencyTotal())
                .ageInDays(age)
                .hasMTs(false)
                .build();
    }

    /** Maps a FloatTpRecord to FloatReconTransactionDTO using frontend-aligned field names. */
    private co.ke.emtechhousee.emtr.FloatRecon.dto.FloatReconTransactionDTO tpToDTO(FloatTpRecord r) {
        long age = computeAgeInDays(r.getReconDate());
        return co.ke.emtechhousee.emtr.FloatRecon.dto.FloatReconTransactionDTO.builder()
                .id(r.getId())
                .source("DESTINATION")
                .status(r.getReconStatus())
                .reconDate(r.getReconDate())
                .createdAt(r.getCreatedAt())
                .createdBy(r.getCreatedBy())
                .rrn(r.getStoreShortCode())
                .receiptNo(r.getReceiptNumber())
                .tranAmount(r.getBalance())
                .details(r.getTransactionPartyDetails())
                .tranParticular(r.getAccountTypeName())
                .initiationTime(r.getStartTimestamp())
                .completionTime(r.getEndTimestamp())
                .currentSourceClosingBal(r.getCreditAmount())
                .currentDestinationClosingBal(r.getDebitAmount())
                .ageInDays(age)
                .hasMTs(false)
                .build();
    }

    /**
     * Safely computes days between the given date and today.
     * Uses Calendar to avoid java.sql.Date.toInstant() UnsupportedOperationException.
     */
    private long computeAgeInDays(Date date) {
        if (date == null) return 0L;
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long todayMs = cal.getTimeInMillis();
        // Normalise reconDate to midnight as well (handles java.sql.Date)
        Calendar reconCal = Calendar.getInstance();
        reconCal.setTimeInMillis(date.getTime());
        reconCal.set(Calendar.HOUR_OF_DAY, 0);
        reconCal.set(Calendar.MINUTE, 0);
        reconCal.set(Calendar.SECOND, 0);
        reconCal.set(Calendar.MILLISECOND, 0);
        long diffMs = todayMs - reconCal.getTimeInMillis();
        return diffMs / (1000L * 60 * 60 * 24);
    }

    @Transactional(readOnly = true)
    public byte[] generateFloatAnalyticsExcel(Long moduleTypeId, Date reconDate, String status) throws Exception {

        String dateStr      = new SimpleDateFormat("yyyy-MM-dd").format(truncateToDay(reconDate));
        boolean allStatuses = status == null || "ALL".equalsIgnoreCase(status) || "*".equals(status);

        List<FloatCoreRecord> coreAll = floatCoreRecordRepository.findByModuleIdAndDate(moduleTypeId, dateStr);
        List<FloatTpRecord>   tpAll   = floatTpRecordRepository.findByModuleIdAndDate(moduleTypeId, dateStr);

        List<FloatCoreRecord> coreFiltered = allStatuses ? coreAll
                : coreAll.stream().filter(r -> status.equalsIgnoreCase(r.getReconStatus())).toList();
        List<FloatTpRecord>   tpFiltered   = allStatuses ? tpAll
                : tpAll.stream().filter(r -> status.equalsIgnoreCase(r.getReconStatus())).toList();

        if (allStatuses) {
            // ── 3-sheet workbook: All (branded export) + CORE + THIRDPARTY ──
            byte[] exportBytes = floatReconExportService.generateExport(moduleTypeId, truncateToDay(reconDate));
            try (XSSFWorkbook wb = new XSSFWorkbook(new java.io.ByteArrayInputStream(exportBytes));
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {

                wb.setSheetName(0, "All");

                CellStyle headerStyle    = buildAnalyticsHeaderStyle(wb);
                CellStyle amountStyle    = buildAnalyticsAmountStyle(wb);
                CellStyle matchedStyle   = buildAnalyticsStatusStyle(wb, IndexedColors.BRIGHT_GREEN);
                CellStyle exceptionStyle = buildAnalyticsStatusStyle(wb, IndexedColors.ROSE);
                CellStyle textStyle      = wb.createCellStyle();

                writeCoreSheet(wb, "CORE",       coreFiltered, headerStyle, amountStyle, textStyle, matchedStyle, exceptionStyle);
                writeTpSheet(wb,   "THIRDPARTY", tpFiltered,   headerStyle, amountStyle, textStyle, matchedStyle, exceptionStyle);

                wb.write(out);
                log.info("[FloatExport/Analytics] 3-sheet Excel — coreRows={}, tpRows={}", coreFiltered.size(), tpFiltered.size());
                return out.toByteArray();
            }
        } else {
            // ── 2-sheet workbook: CORE + THIRDPARTY only ──────────────────
            try (XSSFWorkbook wb = new XSSFWorkbook();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {

                CellStyle headerStyle    = buildAnalyticsHeaderStyle(wb);
                CellStyle amountStyle    = buildAnalyticsAmountStyle(wb);
                CellStyle matchedStyle   = buildAnalyticsStatusStyle(wb, IndexedColors.BRIGHT_GREEN);
                CellStyle exceptionStyle = buildAnalyticsStatusStyle(wb, IndexedColors.ROSE);
                CellStyle textStyle      = wb.createCellStyle();

                writeCoreSheet(wb, "CORE",       coreFiltered, headerStyle, amountStyle, textStyle, matchedStyle, exceptionStyle);
                writeTpSheet(wb,   "THIRDPARTY", tpFiltered,   headerStyle, amountStyle, textStyle, matchedStyle, exceptionStyle);

                wb.write(out);
                log.info("[FloatExport/Analytics] 2-sheet Excel (status={}) — coreRows={}, tpRows={}", status, coreFiltered.size(), tpFiltered.size());
                return out.toByteArray();
            }
        }
    }

    // ── Analytics Excel helpers ────────────────────────────────────────────


    private void writeCoreSheet(Workbook wb, String sheetName,
                                List<FloatCoreRecord> records,
                                CellStyle headerStyle, CellStyle amountStyle,
                                CellStyle textStyle,
                                CellStyle matchedStyle, CellStyle exceptionStyle) {
        Sheet sheet = wb.createSheet(sheetName);
        String[] headers = {
                "Branch Code", "Branch Name", "Float GL Code", "Float Balance",
                "SA GL Code", "SA Balance",
                "M-Pesa Float Total", "M-Pesa SA Total",
                "Float Variance", "SA Variance",
                "Float Status", "SA Status",
                "Recon Status", "Recon Date"
        };
        Row hRow = sheet.createRow(0);
        hRow.setHeightInPoints(16);
        for (int i = 0; i < headers.length; i++) {
            Cell c = hRow.createCell(i);
            c.setCellValue(headers[i]);
            c.setCellStyle(headerStyle);
        }
        int rowNum = 1;
        for (FloatCoreRecord r : records) {
            Row row = sheet.createRow(rowNum++);
            setCell(row, 0, r.getBranchCode() != null ? String.valueOf(r.getBranchCode()) : "", textStyle);
            setCell(row, 1, r.getBranchName(),              textStyle);
            setCell(row, 2, r.getFloatGlCode(),             textStyle);
            setAmountCell(row, 3, r.getFloatBalance(),      amountStyle);
            setCell(row, 4, r.getSuperAgencyGlCode(),       textStyle);
            setAmountCell(row, 5, r.getSuperAgencyBalance(),amountStyle);
            setAmountCell(row, 6, r.getMpesaFloatTotal(),   amountStyle);
            setAmountCell(row, 7, r.getMpesaSuperAgencyTotal(), amountStyle);
            setAmountCell(row, 8, r.getFloatVariance(),     amountStyle);
            setAmountCell(row, 9, r.getSuperAgencyVariance(), amountStyle);
            setCell(row, 10, r.getFloatReconStatus(),       textStyle);
            setCell(row, 11, r.getSuperAgencyReconStatus(), textStyle);
            setStatusCell(row, 12,  r.getReconStatus(),     matchedStyle, exceptionStyle, textStyle);
            setCell(row, 13, r.getReconDate() != null ? new SimpleDateFormat("yyyy-MM-dd").format(r.getReconDate()) : "", textStyle);
        }
        for (int i = 0; i < headers.length; i++) { sheet.autoSizeColumn(i); }
    }

    private void writeTpSheet(Workbook wb, String sheetName,
                              List<FloatTpRecord> records,
                              CellStyle headerStyle, CellStyle amountStyle,
                              CellStyle textStyle,
                              CellStyle matchedStyle, CellStyle exceptionStyle) {
        Sheet sheet = wb.createSheet(sheetName);
        String[] headers = {
                "Store Short Code", "Account Type", "Receipt Number",
                "Start Timestamp", "End Timestamp",
                "Transaction Party Details",
                "Credit Amount", "Debit Amount", "Balance",
                "Recon Status", "Recon Date"
        };
        Row hRow = sheet.createRow(0);
        hRow.setHeightInPoints(16);
        for (int i = 0; i < headers.length; i++) {
            Cell c = hRow.createCell(i);
            c.setCellValue(headers[i]);
            c.setCellStyle(headerStyle);
        }
        int rowNum = 1;
        for (FloatTpRecord r : records) {
            Row row = sheet.createRow(rowNum++);
            setCell(row, 0, r.getStoreShortCode(),          textStyle);
            setCell(row, 1, r.getAccountTypeName(),         textStyle);
            setCell(row, 2, r.getReceiptNumber(),           textStyle);
            setCell(row, 3, r.getStartTimestamp(),          textStyle);
            setCell(row, 4, r.getEndTimestamp(),            textStyle);
            // Truncate long party details to keep the column readable
            String partyDetails = r.getTransactionPartyDetails();
            if (partyDetails != null && partyDetails.length() > 50) {
                partyDetails = partyDetails.substring(0, 50) + "…";
            }
            setCell(row, 5, partyDetails,                   textStyle);
            setAmountCell(row, 6, r.getCreditAmount(),      amountStyle);
            setAmountCell(row, 7, r.getDebitAmount(),       amountStyle);
            setAmountCell(row, 8, r.getBalance(),           amountStyle);
            setStatusCell(row, 9, r.getReconStatus(),       matchedStyle, exceptionStyle, textStyle);
            setCell(row, 10, r.getReconDate() != null ? new SimpleDateFormat("yyyy-MM-dd").format(r.getReconDate()) : "", textStyle);
        }
        for (int i = 0; i < headers.length; i++) { sheet.autoSizeColumn(i); }
        // Cap the Transaction Party Details column to a sensible width (≈30 chars)
        sheet.setColumnWidth(5, 30 * 256);
    }

    private void setCell(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        if (value != null) cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private void setAmountCell(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        if (value != null) cell.setCellValue(value.doubleValue());
        cell.setCellStyle(style);
    }

    private void setStatusCell(Row row, int col, String status,
                               CellStyle matchedStyle, CellStyle exceptionStyle, CellStyle plainStyle) {
        Cell cell = row.createCell(col);
        if (status != null) cell.setCellValue(status);
        if ("Match".equalsIgnoreCase(status)) {
            cell.setCellStyle(matchedStyle);
        } else if ("EXCEPTION".equalsIgnoreCase(status)) {
            cell.setCellStyle(exceptionStyle);
        } else {
            cell.setCellStyle(plainStyle);
        }
    }

    private CellStyle buildAnalyticsHeaderStyle(Workbook wb) {
        CellStyle s = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        font.setColor(IndexedColors.WHITE.getIndex());
        s.setFont(font);
        s.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        s.setAlignment(HorizontalAlignment.CENTER);
        return s;
    }

    private CellStyle buildAnalyticsAmountStyle(Workbook wb) {
        CellStyle s = wb.createCellStyle();
        DataFormat fmt = wb.createDataFormat();
        s.setDataFormat(fmt.getFormat("#,##0.00"));
        s.setAlignment(HorizontalAlignment.RIGHT);
        return s;
    }

    private CellStyle buildAnalyticsStatusStyle(Workbook wb, IndexedColors color) {
        CellStyle s = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        s.setFont(font);
        s.setFillForegroundColor(color.getIndex());
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        s.setAlignment(HorizontalAlignment.CENTER);
        return s;
    }
}

