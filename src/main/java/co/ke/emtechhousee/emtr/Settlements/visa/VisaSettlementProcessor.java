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
import co.ke.emtechhousee.emtr.Settlements.visa.readers.VcbVssReader;
import co.ke.emtechhousee.emtr.Settlements.visa.service.VisaFilePreparationService;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Models.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository.ReconMgtRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.*;
import java.time.Instant;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Visa Settlement processor.
 *
 * ── HOW THE SCHEMA WORKS ─────────────────────────────────────────────────────
 *
 * The schema is defined using two types of entries — no amounts, no entity names:
 *
 *   EXACT entries  (type = EXACT)
 *     Match a single fixed label. If not found in the reader output → zero-filled.
 *     Used for ROOT records that are always expected (e.g. FUNDS TRANSFER AMOUNT).
 *
 *   PATTERN entries  (type = PATTERN)
 *     Match ALL reader records whose label matches a regex pattern.
 *     Used for CHILD records whose entity names are discovered dynamically from the file.
 *     If none match → nothing emitted for that pattern (no zero-filling needed because
 *     we don't know which entities will appear on a given day).
 *
 * This means the schema works correctly for ANY set of entities — adding a new Visa
 * sub-entity automatically appears without any code change.
 *
 * ── EVNG (USD evening) SCHEMA ────────────────────────────────────────────────
 *
 *  EXACT   VSS-110 FUNDS TRANSFER AMOUNT                 DR USD  (root)
 *  EXACT   VSS-110 REIMBURSEMENT FEES TOTAL ISSUER       CR USD  (root)
 *  EXACT   VSS-110 TOTAL VISA CHARGES                    DR USD  (root)
 *  PATTERN VSS-110 NET SETTLEMENT AMOUNT .*              varies  (any child, any name)
 *  EXACT   VSS-120 TOTAL ACQUIRER INTERCHANGE            CR USD  (root KES clearing)
 *  PATTERN VSS-120 TOTAL ISSUER INTERCHANGE .+           varies  (child only — base label alone
 *                                                                 is excluded by the .+ pattern)
 *
 * ── MNG (KES morning) SCHEMA ─────────────────────────────────────────────────
 *
 *  EXACT   VSS-110 FUNDS TRANSFER AMOUNT                 DR KES  (root)
 *  EXACT   VSS-110 REIMBURSEMENT FEES TOTAL ISSUER       CR KES  (root)
 *  PATTERN VSS-110 INTERCHANGE VALUE TOTAL ISSUER .+     varies  (child only)
 *  PATTERN VSS-130 NET ISSUER REIMB FEES .+              varies  (child only)
 */
@Service("VISASETTLEMENTS")
@RequiredArgsConstructor
@Slf4j
public class VisaSettlementProcessor implements SettlementProcessor, PostingFileGenerator {

    // ── Dependencies ──────────────────────────────────────────────────────────

    private final SettlementRepository       settlementRepository;
    private final ModuleTypeRepo             moduleTypeRepo;
    private final FileConfigRepository       fileConfigRepository;
    private final SourceLocationRepository   sourceLocationRepository;
    private final TransactionFilePreview     transactionFilePreview;
    private final VisaFilePreparationService visaFilePreparationService;
    private final VssReportReader            vssReader;
    private final SmsReportReader            smsReader;
    private final EpinFileReader             epinReader;
    private final FblkCsvReader              fblkReader;
    private final VcbVssReader               vcbReader;

    private final ReconMgtRepo               reconMgtRepo;
    // ── Schema definition ─────────────────────────────────────────────────────

    /** Schema entry type */
    private enum MatchType { EXACT, PATTERN }

    /**
     * A schema entry.
     *
     * @param rep       VSS report type, e.g. "VSS-110"
     * @param labelSpec For EXACT: the exact referenceNumber label.
     *                  For PATTERN: a regex applied to the referenceNumber.
     * @param type      EXACT or PATTERN
     * @param dir       Expected posting direction "DR" or "CR" (used for zero-fill only)
     * @param ccy       Expected currency (used for zero-fill only)
     */
    private record SchemaEntry(String rep, String labelSpec, MatchType type, String dir, String ccy) {
        /** Compiled regex — only used when type == PATTERN */
        Pattern compiled() { return Pattern.compile(labelSpec, Pattern.CASE_INSENSITIVE); }
    }

    /**
     * EVNG schema — USD evening settlement.
     *
     * EXACT entries:  always expected; zero-filled if missing.
     * PATTERN entries: collect all reader records whose label matches the regex;
     *                  emit them all as-is; no zero-filling.
     *
     * Patterns ending in ".+" match only child records (which always have an
     * entity name appended after a space). The base ROOT label like
     * "TOTAL ISSUER INTERCHANGE" does NOT match ".+" — so it is excluded.
     * Use ".*" if you want to include the root record too.
     */
    private static final List<SchemaEntry> EVNG_SCHEMA = List.of(
            // ── VSS-110 ROOT — EXACT ──────────────────────────────────────────────
            new SchemaEntry("VSS-110", "FUNDS TRANSFER AMOUNT",              MatchType.EXACT,   "DR", "USD"),
            new SchemaEntry("VSS-110", "REIMBURSEMENT FEES TOTAL ISSUER",    MatchType.EXACT,   "CR", "USD"),
            new SchemaEntry("VSS-110", "TOTAL VISA CHARGES",                 MatchType.EXACT,   "DR", "USD"),
            new SchemaEntry("VSS-110", "INTERCHANGE VALUE TOTAL OTHER",      MatchType.EXACT,   "DR", "USD"),
            // ── VSS-120 ROOT — EXACT ──────────────────────────────────────────────
            // Summary interchange totals
            new SchemaEntry("VSS-120", "TOTAL ACQUIRER INTERCHANGE",         MatchType.EXACT,   "CR", "USD"),
            new SchemaEntry("VSS-120", "TOTAL OTHER INTERCHANGE",            MatchType.EXACT,   "DR", "USD"),
            // Transaction-type detail lines from ACQUIRER section (KES clearing)
            // Label format: "<SECTION> <CLEARING_CCY> <TYPE>" e.g. "ACQ KES TOTAL PURCHASE"
            new SchemaEntry("VSS-120", "ACQ KES TOTAL PURCHASE",             MatchType.EXACT,   "CR", "USD"),
            new SchemaEntry("VSS-120", "ACQ KES TOTAL ATM CASH",             MatchType.EXACT,   "CR", "USD"),
            // Transaction-type detail lines from ACQUIRER section (USD clearing)
            new SchemaEntry("VSS-120", "ACQ USD TOTAL PURCHASE",             MatchType.EXACT,   "CR", "USD"),
            // Transaction-type detail lines from ISSUER section (KES clearing)
            new SchemaEntry("VSS-120", "ISS KES DISPUTE FIN",                MatchType.EXACT,   "CR", "USD"),
            new SchemaEntry("VSS-120", "ISS KES DISPUTE RESP FIN",           MatchType.EXACT,   "DR", "USD"),
            // ── NEW: DISPUTE FIN RVRSL (reversal) — labelled "DISPUTE REV FIN" ────
            new SchemaEntry("VSS-120", "ISS KES DISPUTE REV FIN",            MatchType.EXACT,   "DR", "USD"),
            // Transaction-type detail lines from ACQUIRER section (USD clearing)
            new SchemaEntry("VSS-120", "ACQ USD DISPUTE FIN",                MatchType.EXACT,   "DR", "USD"),
            // ── VSS-130 ROOT — EXACT ──────────────────────────────────────────────
            // Per-transaction-type NET reimb fee debits (acquirer section)
            new SchemaEntry("VSS-130", "ACQ NET PURCHASE",                   MatchType.EXACT,   "DR", "USD"),
            // ── VSS-110 CHILDREN — PATTERN ───────────────────────────────────────
            new SchemaEntry("VSS-110", "NET SETTLEMENT AMOUNT .+",           MatchType.PATTERN, "DR", "USD"),
            new SchemaEntry("VSS-110", "INTERCHANGE VALUE TOTAL OTHER .+",   MatchType.PATTERN, "DR", "USD"),
            // ── VSS-120 CHILDREN — PATTERN ───────────────────────────────────────
            new SchemaEntry("VSS-120", "TOTAL ISSUER INTERCHANGE .+",        MatchType.PATTERN, "DR", "USD"),
            new SchemaEntry("VSS-120", "TOTAL OTHER INTERCHANGE .+",         MatchType.PATTERN, "DR", "USD")
    );

    /**
     * MNG schema — KES morning settlement.
     */
    private static final List<SchemaEntry> MNG_SCHEMA = List.of(
            // ── VSS-110 ROOT — EXACT ──────────────────────────────────────────────
            new SchemaEntry("VSS-110", "FUNDS TRANSFER AMOUNT",              MatchType.EXACT,   "DR", "KES"),
            new SchemaEntry("VSS-110", "REIMBURSEMENT FEES TOTAL ISSUER",    MatchType.EXACT,   "CR", "KES"),
            // ── VSS-120 ROOT — EXACT ──────────────────────────────────────────────
            // Transaction-type detail lines from ACQUIRER section (KES clearing)
            new SchemaEntry("VSS-120", "ACQ KES TOTAL PURCHASE",             MatchType.EXACT,   "CR", "KES"),
            new SchemaEntry("VSS-120", "ACQ KES TOTAL ATM CASH",             MatchType.EXACT,   "CR", "KES"),
            // Transaction-type detail lines from ISSUER section (KES clearing)
            new SchemaEntry("VSS-120", "ISS KES DISPUTE FIN",                MatchType.EXACT,   "CR", "KES"),
            // ── VSS-130 ROOT — EXACT ──────────────────────────────────────────────
            // Per-transaction-type NET reimb fee debits (acquirer section)
            new SchemaEntry("VSS-130", "ACQ NET PURCHASE",                   MatchType.EXACT,   "DR", "KES"),
            // ── VSS-110 CHILDREN — PATTERN ───────────────────────────────────────
            new SchemaEntry("VSS-110", "INTERCHANGE VALUE TOTAL ISSUER .+",  MatchType.PATTERN, "DR", "KES"),
            // ── VSS-130 CHILDREN — PATTERN ───────────────────────────────────────
            new SchemaEntry("VSS-130", "NET ISSUER REIMB FEES .+",           MatchType.PATTERN, "CR", "KES")
    );

    /**
     * VCB schema — single file, 6 transactions from both KES and USD blocks.
     */
    private static final List<SchemaEntry> VCB_SCHEMA = List.of(
            new SchemaEntry("VSS-110", "REIMBURSEMENT FEES TOTAL ISSUER USD",     MatchType.EXACT, "CR", "USD"),
            new SchemaEntry("VSS-110", "NET SETTLEMENT AMOUNT SUMM 45474004 USD", MatchType.EXACT, "DR", "USD"),
            new SchemaEntry("VSS-110", "REIMBURSEMENT FEES TOTAL ISSUER KES",     MatchType.EXACT, "CR", "KES"),
            new SchemaEntry("VSS-110", "NET SETTLEMENT AMOUNT SUMM 45474004",     MatchType.EXACT, "DR", "KES"),
            new SchemaEntry("VSS-110", "NET SETTLEMENT AMOUNT SUMM 49506605",     MatchType.EXACT, "DR", "KES"),
            // ── NEW: VCB SUMM 49506605 USD net settlement ─────────────────────────
            new SchemaEntry("VSS-110", "NET SETTLEMENT AMOUNT SUMM 49506605 USD", MatchType.EXACT, "DR", "USD")
    );

    // ── Numbered TOTAL OTHER INTERCHANGE label mapping (EVNG only) ───────────
    //
    // The user requires two additional records labelled exactly:
    //   "TOTAL OTHER INTERCHANGE 1"  →  value of the INTERNATIONAL B child
    //   "TOTAL OTHER INTERCHANGE 2"  →  value of the FAMILY BANK LIM child
    //
    // These are duplicates of the existing entity-suffixed PATTERN matches:
    //   "TOTAL OTHER INTERCHANGE INTERNATIONAL B"  →  emitted by the reader
    //   "TOTAL OTHER INTERCHANGE FAMILY BANK LIM"  →  emitted by the reader
    //
    // The numbered records are added on top of (not in place of) the entity-suffixed
    // ones, so both label styles coexist in the database.
    //
    // Matching is done against the SUFFIX of the referenceNumber, so any sub-id
    // (e.g. "FAMILY BANK LIM 0001") still maps correctly. Order of map entries =
    // numeric label order, so add new ones by appending below.
    private static final java.util.LinkedHashMap<String, String> EVNG_TOI_NUMBERED = new java.util.LinkedHashMap<>();
    static {
        EVNG_TOI_NUMBERED.put("1", "INTERNATIONAL B");   // TOTAL OTHER INTERCHANGE 1
        EVNG_TOI_NUMBERED.put("2", "FAMILY BANK LIM");   // TOTAL OTHER INTERCHANGE 2
    }

    // ── Main processor ────────────────────────────────────────────────────────

    @Override
    @Transactional
    public SettlementProcessResponse process(SettlementProcessRequest request) {
        int totalRead = 0, totalInserted = 0;
        List<Settlements> batch = new ArrayList<>();

        Instant startTime = Instant.now();
        try {
            ModuleType mt = moduleTypeRepo.findById(request.getModuleTypeId())
                    .orElseThrow(() -> new RuntimeException(
                            "ModuleType not found: " + request.getModuleTypeId()));
            GlMaintenance gl = mt.getGlMaintenances().stream().findFirst()
                    .orElseThrow(() -> new RuntimeException("No GL Maintenance linked"));

            String dateStr = request.getSettlementDate();
            log.info("[VisaSettlementProcessor] START date='{}'", dateStr);

            // ── Step 1: Build tag → FileConfig / SourceLocation maps ─────────
            // ── Duplicate-settlement guard ─────────────────────────────────────
            Date settlementDate;
            try { settlementDate = new SimpleDateFormat("yyyy-MM-dd").parse(dateStr); }
            catch (Exception e) { throw new IllegalArgumentException("Invalid settlement date: " + dateStr); }

            if (reconMgtRepo.existsByReconDateAndModuleTypeAndStatus(settlementDate, mt, ReconMgtStatus.COMPLETED)) {
                String msg = "Settlement for " + dateStr + " has already been completed. Duplicate settlement is not allowed.";
                log.warn("[VisaSettlementProcessor] {}", msg);
                return SettlementProcessResponse.builder()
                        .status("ALREADY_SETTLED").message(msg)
                        .totalLinesRead(0).totalInserted(0).totalSkipped(0).build();
            }

            Map<String, FileConfig>     tagToConfig = new LinkedHashMap<>();
            Map<String, SourceLocation> tagToSl     = new LinkedHashMap<>();

            for (FileConfig cfg : fileConfigRepository
                    .findAllByGlMaintenanceIdAndFileType(gl.getId(), SourceType.SETTLEMENT)) {
                String tag = resolveTag(cfg.getFileName());
                if (tag == null) continue;
                tagToConfig.put(tag, cfg);
                SourceLocation sl = sourceLocationRepository
                        .findByReconFileConfigId(cfg.getId()).orElse(null);
                if (sl != null) tagToSl.put(tag, sl);
            }

            // ── Step 2: Decrypt & prepare VSS1 (Morning) and VSS (Afternoon) ─
            String vss1Path = resolvedPath(tagToSl, "VSS1", dateStr);
            String vssPath  = resolvedPath(tagToSl, "VSS",  dateStr);

            if (vss1Path != null) {
                log.info("[VisaSettlementProcessor] Preparing VSS1 morning files …");
                visaFilePreparationService.prepareVss1(vss1Path, dateStr);
            } else {
                log.warn("[VisaSettlementProcessor] No SourceLocation for VSS1 — skipping decryption");
            }

            if (vssPath != null && vss1Path != null) {
                log.info("[VisaSettlementProcessor] Preparing VSS afternoon files …");
                visaFilePreparationService.prepareVss(vssPath, vss1Path, dateStr);
            } else if (vssPath != null) {
                log.warn("[VisaSettlementProcessor] No VSS1 path available for key lookup — skipping VSS decryption");
            } else {
                log.warn("[VisaSettlementProcessor] No SourceLocation for VSS — skipping decryption");
            }

            // ── Step 3: Validate all 6 settlement files exist ─────────────────
            validateAllFiles(tagToConfig, tagToSl, dateStr);

            // ── Step 4: Process each tag ───────────────────────────────────────
            for (Map.Entry<String, FileConfig> e : tagToConfig.entrySet()) {
                String tag = e.getKey();
                FileConfig cfg = e.getValue();

                log.info("[VisaSettlementProcessor] '{}' → tag={}", cfg.getFileName(), tag);
                List<Settlements> rows = processTag(tag, cfg, dateStr, mt, gl);
                batch.addAll(rows);
                totalRead += rows.size();
                log.info("[VisaSettlementProcessor] [{}] {} record(s) after enforcement", tag, rows.size());
            }

            if (!batch.isEmpty()) {
                settlementRepository.saveAll(batch);
                totalInserted = batch.size();
                log.info("[VisaSettlementProcessor] Saved {} record(s)", totalInserted);
            } else {
                log.warn("[VisaSettlementProcessor] No records produced");
            }
            // ── Mark settlement as COMPLETED in ReconMgt ──────────────────────
            Instant endTime = Instant.now();
            ReconMgt reconMgt = ReconMgt.builder()
                    .moduleType(mt)
                    .reconDate(settlementDate)
                    .status(ReconMgtStatus.COMPLETED)
                    .startTime(startTime)
                    .endTime(endTime)
                    .processingTimeSeconds(java.time.Duration.between(startTime, endTime).getSeconds())
                    .summaryMessage("VISA SETTLEMENT processed successfully. Records inserted: " + totalInserted)
                    .glCount((long) totalInserted)
                    .build();
            reconMgtRepo.save(reconMgt);
            log.info("[VisaSettlementProcessor] ReconMgt COMPLETED record saved for date={}", dateStr);

            return SettlementProcessResponse.builder()
                    .status("SUCCESS").message("VISA SETTLEMENT processed successfully")
                    .totalLinesRead(totalRead).totalInserted(totalInserted)
                    .totalSkipped(totalRead - totalInserted).build();

        } catch (Exception ex) {
            log.error("[VisaSettlementProcessor] Failed", ex);
            return SettlementProcessResponse.builder()
                    .status("FAILED").message(ex.getMessage())
                    .totalLinesRead(totalRead).totalInserted(totalInserted)
                    .totalSkipped(0).build();
        }
    }

    // ── File validation ───────────────────────────────────────────────────────

    /** All 6 settlement tags that must have at least one matching file. */
    private static final List<String> REQUIRED_TAGS =
            List.of("VSS", "VSS1", "VCB", "SMS", "EPIN", "FBLK");

    /**
     * Validates that every required settlement tag has at least one matching file
     * for the given date. Throws with a descriptive message on the first missing file.
     */
    private void validateAllFiles(Map<String, FileConfig> tagToConfig,
                                  Map<String, SourceLocation> tagToSl,
                                  String dateStr) {
        for (String tag : REQUIRED_TAGS) {
            FileConfig cfg = tagToConfig.get(tag);
            if (cfg == null) {
                throw new IllegalStateException(
                        "Settlement file not configured for: " + tag
                                + ". Please configure a file source for this tag.");
            }
            SourceLocation sl = tagToSl.get(tag);
            if (sl == null || sl.getLocalPath() == null) {
                throw new IllegalStateException(
                        "No source location configured for settlement file: " + tag);
            }
            String path = sl.getLocalPath();
            if (path.contains("{")) path = transactionFilePreview.resolvePath(path, dateStr, null);

            File dir = new File(path);
            if (!dir.exists() || !dir.isDirectory()) {
                throw new IllegalStateException(
                        "Source directory for " + tag + " does not exist: " + path);
            }
            List<File> files = transactionFilePreview.listMatchingFiles(dir, cfg, dateStr, null);
            if (files.isEmpty()) {
                throw new IllegalStateException(
                        "Settlement file missing for tag '" + tag + "' on date " + dateStr
                                + " in directory: " + path);
            }
            log.info("[VisaSettlementProcessor] [{}] ✔ file found: {}", tag, files.get(0).getName());
        }
    }

    /** Resolves the local path for a given tag, or returns null if unavailable. */
    private String resolvedPath(Map<String, SourceLocation> tagToSl, String tag, String dateStr) {
        SourceLocation sl = tagToSl.get(tag);
        if (sl == null || sl.getLocalPath() == null) return null;
        String path = sl.getLocalPath();
        if (path.contains("{")) path = transactionFilePreview.resolvePath(path, dateStr, null);
        return path;
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] generate(SettlementProcessRequest r) {
        throw new UnsupportedOperationException("Not yet implemented");
    }

    // ── Per-tag orchestration ─────────────────────────────────────────────────

    private List<Settlements> processTag(String tag, FileConfig cfg, String dateStr,
                                         ModuleType mt, GlMaintenance gl) {
        boolean isVss = "VSS".equals(tag) || "VSS1".equals(tag) || "VCB".equals(tag);

        SourceLocation sl = sourceLocationRepository
                .findByReconFileConfigId(cfg.getId()).orElse(null);
        if (sl == null || sl.getLocalPath() == null) {
            log.warn("[VisaSettlementProcessor] [{}] No SourceLocation", tag);
            return isVss ? zeroRoots(tag, mt, gl, dateStr) : List.of();
        }

        String path = sl.getLocalPath();
        if (path.contains("{")) path = transactionFilePreview.resolvePath(path, dateStr, null);

        File dir = new File(path);
        if (!dir.exists() || !dir.isDirectory()) {
            log.warn("[VisaSettlementProcessor] [{}] Dir not found: '{}'", tag, path);
            return isVss ? zeroRoots(tag, mt, gl, dateStr) : List.of();
        }

        List<File> files = transactionFilePreview.listMatchingFiles(dir, cfg, dateStr, null);
        if (files.isEmpty()) {
            log.warn("[VisaSettlementProcessor] [{}] No files for date='{}'", tag, dateStr);
            return isVss ? zeroRoots(tag, mt, gl, dateStr) : List.of();
        }

        List<Settlements> combined = new ArrayList<>();
        for (File f : files) {
            log.info("[VisaSettlementProcessor] [{}] Reading '{}'", tag, f.getName());
            List<Settlements> raw = readFile(tag, f, dateStr, mt, gl);
            log.info("[VisaSettlementProcessor] [{}] '{}' → {} raw records",
                    tag, f.getName(), raw.size());
            combined.addAll(raw);
        }

        return isVss ? enforce(combined, tag, mt, gl, dateStr) : combined;
    }

    // ── Schema enforcement (pattern-based) ────────────────────────────────────

    /**
     * Applies the schema to the reader's raw output.
     *
     * For each EXACT entry:
     *   - If a matching record exists → include it
     *   - If not → emit a zero-filled placeholder with the correct direction/currency
     *
     * For each PATTERN entry:
     *   - Collect every raw record whose (report, label) matches the regex
     *   - Emit them all (no zero-fill — we don't know which entities appear today)
     *
     * Records produced by the reader that do not match ANY schema entry are dropped.
     */
    private List<Settlements> enforce(List<Settlements> raw, String tag,
                                      ModuleType mt, GlMaintenance gl, String dateStr) {

        List<SchemaEntry> schema;
        String fileName;

        switch (tag) {
            case "VSS"  -> { schema = EVNG_SCHEMA; fileName = "VSS_EVNG"; }
            case "VSS1" -> { schema = MNG_SCHEMA;  fileName = "VSS_MNG";  }
            case "VCB"  -> { schema = VCB_SCHEMA;  fileName = "VSS_VCB";  }
            default     -> { schema = EVNG_SCHEMA; fileName = tag;         }
        }

        List<Settlements> result = new ArrayList<>();

        // Date metadata for zero-fill placeholders
        String proc = "-", rptDate = "-";
        Date sd = null;
        if (!raw.isEmpty()) {
            Settlements first = raw.get(0);
            proc    = first.getProcDate()    != null ? first.getProcDate()    : "-";
            rptDate = first.getReportDate()  != null ? first.getReportDate()  : "-";
            sd      = first.getSettlementDate();
        } else {
            try { sd = new SimpleDateFormat("yyyy-MM-dd").parse(dateStr); }
            catch (Exception ignored) {}
        }

        for (SchemaEntry entry : schema) {

            if (entry.type() == MatchType.EXACT) {
                // Find the one matching record (case-insensitive label compare)
                Optional<Settlements> found = raw.stream()
                        .filter(s -> entry.rep().equalsIgnoreCase(s.getTransactionType())
                                && entry.labelSpec().equalsIgnoreCase(s.getReferenceNumber()))
                        .findFirst();

                if (found.isPresent()) {
                    log.info("[VisaSettlementProcessor] [{}] ✔ EXACT {}|{} = {}",
                            tag, entry.rep(), entry.labelSpec(),
                            found.get().getSettlementAmount());
                    result.add(found.get());
                } else {
                    log.warn("[VisaSettlementProcessor] [{}] ✘ EXACT {}|{} — ZERO",
                            tag, entry.rep(), entry.labelSpec());
                    // Zero-fill placeholder — direction and currency from schema definition
                    result.add(Settlements.builder()
                            .fileName(fileName)
                            .transactionType(entry.rep())
                            .referenceNumber(entry.labelSpec())
                            .settlementAmount(BigDecimal.ZERO)
                            .partTranType(entry.dir())
                            .currency(entry.ccy())
                            .transParticular(entry.rep() + " | " + entry.labelSpec() + " | 0.00")
                            .terminalNumber(fileName)
                            .transactionCount(null)
                            .moduleType(mt)
                            .glMaintenance(gl)
                            .reportingFor("-").rollupTo("-").fundsXferEntity("-")
                            .procDate(proc).reportDate(rptDate).settlementDate(sd)
                            .build());
                }

            } else { // PATTERN
                Pattern p = entry.compiled();
                List<Settlements> matches = raw.stream()
                        .filter(s -> entry.rep().equalsIgnoreCase(s.getTransactionType())
                                && p.matcher(s.getReferenceNumber()).matches())
                        .collect(Collectors.toList());

                if (matches.isEmpty()) {
                    log.info("[VisaSettlementProcessor] [{}] PATTERN {}|{} — no matches on this date",
                            tag, entry.rep(), entry.labelSpec());
                } else {
                    matches.forEach(s -> log.info(
                            "[VisaSettlementProcessor] [{}] ✔ PATTERN {}|{} = {}",
                            tag, s.getTransactionType(), s.getReferenceNumber(),
                            s.getSettlementAmount()));
                    result.addAll(matches);
                }
            }
        }

        // ── EVNG-only post-step: numbered TOTAL OTHER INTERCHANGE duplicates ──
        // Adds "TOTAL OTHER INTERCHANGE 1" / "...2" mapped from the entity-suffixed
        // pattern matches, leaving the originals untouched. Mapping is fixed by entity
        // name (1 = INTERNATIONAL B, 2 = FAMILY BANK LIM) so the same numeric label
        // always points to the same business entity, even if the value changes.
        if ("VSS".equals(tag)) {
            addNumberedTotalOtherInterchange(result, fileName, proc, rptDate, sd, mt, gl);
        }

        log.info("[VisaSettlementProcessor] [{}] {} record(s) after enforcement", tag, result.size());
        return result;
    }

    /**
     * Adds the "TOTAL OTHER INTERCHANGE 1" / "TOTAL OTHER INTERCHANGE 2" duplicate
     * records to the result, mapped by entity name from already-enforced records.
     *
     * If no matching entity-suffixed record was found, a zero-filled placeholder
     * is emitted so downstream postings always have the slot.
     */
    private void addNumberedTotalOtherInterchange(
            List<Settlements> result, String fileName,
            String proc, String rptDate, Date sd,
            ModuleType mt, GlMaintenance gl) {

        for (Map.Entry<String, String> e : EVNG_TOI_NUMBERED.entrySet()) {
            String number     = e.getKey();      // "1", "2", ...
            String entityName = e.getValue();    // e.g. "INTERNATIONAL B"
            String numberedRef = "TOTAL OTHER INTERCHANGE " + number;

            // Find the entity-suffixed record produced by the PATTERN match
            // (the referenceNumber starts with "TOTAL OTHER INTERCHANGE <entity>")
            Optional<Settlements> source = result.stream()
                    .filter(s -> "VSS-120".equalsIgnoreCase(s.getTransactionType()))
                    .filter(s -> {
                        String ref = s.getReferenceNumber();
                        if (ref == null) return false;
                        // Match exact "TOTAL OTHER INTERCHANGE <entityName>" optionally
                        // followed by additional tokens (e.g. an entity ID).
                        String prefix = "TOTAL OTHER INTERCHANGE " + entityName;
                        return ref.equalsIgnoreCase(prefix)
                                || ref.toUpperCase().startsWith(prefix.toUpperCase() + " ");
                    })
                    .findFirst();

            if (source.isPresent()) {
                Settlements src = source.get();
                log.info("[VisaSettlementProcessor] [VSS] ✔ NUMBERED {} ← '{}' = {}",
                        numberedRef, src.getReferenceNumber(), src.getSettlementAmount());
                // Build a fresh row with the numbered reference number; copy all
                // other fields from the source so the duplicate is identical
                // except for the label.
                result.add(Settlements.builder()
                        .fileName(src.getFileName())
                        .transactionType(src.getTransactionType())
                        .referenceNumber(numberedRef)
                        .settlementAmount(src.getSettlementAmount())
                        .partTranType(src.getPartTranType())
                        .currency(src.getCurrency())
                        .transParticular(src.getTransactionType() + " | " + numberedRef
                                + " | " + src.getSettlementAmount().toPlainString()
                                + ("DR".equals(src.getPartTranType()) ? "DB" : "CR"))
                        .terminalNumber(src.getTerminalNumber())
                        .transactionCount(src.getTransactionCount())
                        .moduleType(mt)
                        .glMaintenance(gl)
                        .reportingFor(src.getReportingFor())
                        .rollupTo(src.getRollupTo())
                        .fundsXferEntity(src.getFundsXferEntity())
                        .procDate(src.getProcDate())
                        .reportDate(src.getReportDate())
                        .settlementDate(src.getSettlementDate())
                        .build());
            } else {
                log.warn("[VisaSettlementProcessor] [VSS] ✘ NUMBERED {} — no source for entity '{}', ZERO",
                        numberedRef, entityName);
                // Zero-fill so the slot always exists
                result.add(Settlements.builder()
                        .fileName(fileName)
                        .transactionType("VSS-120")
                        .referenceNumber(numberedRef)
                        .settlementAmount(BigDecimal.ZERO)
                        .partTranType("DR")
                        .currency("USD")
                        .transParticular("VSS-120 | " + numberedRef + " | 0.00")
                        .terminalNumber(fileName)
                        .transactionCount(null)
                        .moduleType(mt)
                        .glMaintenance(gl)
                        .reportingFor("-").rollupTo("-").fundsXferEntity("-")
                        .procDate(proc).reportDate(rptDate).settlementDate(sd)
                        .build());
            }
        }
    }

    /**
     * Returns zero-filled ROOT records only (EXACT entries) when no file is available.
     * PATTERN entries produce nothing — we can't know which entities to zero-fill.
     */
    private List<Settlements> zeroRoots(String tag, ModuleType mt, GlMaintenance gl, String dateStr) {
        log.warn("[VisaSettlementProcessor] [{}] No source file — emitting zero roots only", tag);
        return enforce(Collections.emptyList(), tag, mt, gl, dateStr);
    }

    // ── File dispatch ─────────────────────────────────────────────────────────

    private List<Settlements> readFile(String tag, File f, String dateStr,
                                       ModuleType mt, GlMaintenance gl) {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd").parse(dateStr);
            String fn = switch (tag) {
                case "VSS"  -> "VSS_EVNG";
                case "VSS1" -> "VSS_MNG";
                case "VCB"  -> "VSS_VCB";
                case "SMS"  -> "ATM";
                case "EPIN" -> "EPIN";
                case "FBLK" -> "FBLK";
                default     -> tag;
            };
            return switch (tag) {
                case "VSS", "VSS1" -> vssReader.read(f.getAbsolutePath(), fn, mt, gl);
                case "VCB"         -> vcbReader.read(f.getAbsolutePath(), fn, dateStr, mt, gl);
                case "SMS"         -> smsReader.read(f.getAbsolutePath(), fn, mt, gl);
                case "EPIN"        -> epinReader.read(f.getAbsolutePath(), fn, d, mt, gl);
                case "FBLK"        -> fblkReader.read(f.getAbsolutePath(), fn, d, mt, gl);
                default -> { log.warn("[VisaSettlementProcessor] Unknown tag: {}", tag); yield List.of(); }
            };
        } catch (Exception e) {
            log.error("[VisaSettlementProcessor] Failed reading '{}': {}",
                    f.getName(), e.getMessage());
            return List.of();
        }
    }

    // ── Tag resolution ────────────────────────────────────────────────────────

    private String resolveTag(String fn) {
        if (fn == null) return null;
        String l = fn.toLowerCase();
        if (l.contains("vic") || l.contains("vcb"))    return "VCB";
        if (l.contains("vss1") || l.contains("vss_1")) return "VSS1";
        if (l.contains("vss"))                          return "VSS";
        if (l.contains("sms"))                          return "SMS";
        if (l.contains("epin"))                         return "EPIN";
        if (l.contains("fblk") || l.contains("visa incoming")) return "FBLK";
        return null;
    }
}