package co.ke.emtechhousee.emtr.Settlements.CreditCard.processors;

import co.ke.emtechhousee.emtr.Settlements.kra.KraService;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.Settlements.shared.Interface.SettlementProcessor;
import co.ke.emtechhousee.emtr.Settlements.shared.Interface.PostingFileGenerator;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessResponse;
import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.Settlements.shared.service.*;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig.FileType;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository.ReconMgtRepo;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import org.springframework.security.core.context.SecurityContextHolder;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import java.io.InputStream;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import java.io.*;
import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.stream.Stream;
import java.util.Objects;
import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;




@Service("CREDIT CARDS")
@Slf4j
@RequiredArgsConstructor
public class CreditCardSettlementService implements SettlementProcessor, PostingFileGenerator {

    // ── Movements file column indices 
    private static final int MOV_REFF_NUMBER    = 0;
    private static final int MOV_CARDNO         = 1;
    private static final int MOV_ACCOUNT_NUM    = 2;
    private static final int MOV_POST_DATE      = 3;
    private static final int MOV_EMBNAME        = 4;
    private static final int MOV_NARRATION      = 5;
    private static final int MOV_ENTRY          = 6;
    private static final int MOV_DEBITS         = 7;
    private static final int MOV_CREDITS        = 8;
    private static final int MOV_GL_ACCOUNT     = 13;
    private static final int MOV_REG_TIME       = 14;
    private static final int MOV_REFERENCE      = 16;
    private static final int MOV_NATIONAL_ID    = 17;
    private static final int MOV_ACCOUNT_FULL   = 18;
    private static final int MOV_MCC_ID         = 19;
    private static final int MOV_TERMINAL_OWNER = 20;
    private static final int MOV_TERMINAL_RID   = 21;
    private static final int MOV_CONTRACT_ID    = 25;
    private static final int MOV_AUTHCODE       = 26;
    private static final int MOV_RRN            = 27;

    private static final int FEE_TRAN_ID        = 0;
    private static final int FEE_POSTDATE       = 1;
    private static final int FEE_ENTRY          = 2;
    private static final int FEE_CARDNO         = 3;
    private static final int FEE_BANK_ACCOUNT   = 4;
    private static final int FEE_DEBIT          = 5;
    private static final int FEE_CREDIT         = 6;
    private static final int FEE_FIRST_NAME     = 8;
    private static final int FEE_MIDDLE_NAME    = 9;
    private static final int FEE_LAST_NAME      = 10;
    private static final int FEE_REG_TIME       = 12;
    private static final int FEE_NATIONAL_ID    = 13;
    private static final int FEE_PERFORMANCE    = 15;
    private static final int FEE_C_ID           = 16;


    /** Amount in both files is in KES base unit — no divide-by-100 needed. */
    private static final BigDecimal AMOUNT_SCALE = BigDecimal.ONE;

    private final ReconMgtService           reconMgtService;
    private final ReconMgtRepo              reconMgtRepo;
    private final AuditTrailProvider        audit;
    private final UserRepository            userRepository;
    private final SettlementRepository      settlementsRepository;
    private final ModuleTypeRepo            moduleRepository;
    private final SourceLocationRepository  sourceLocationRepository;
    private final FileConfigRepository      fileConfigRepository;
    private final KraService kraService;

    private static final String GL_COLLECTION_ACCOUNT = "000000000289";
    private static final String GL_DEBTORS_ACCOUNT    = "A20020040";
    private static final String CASH_WITHDRAWAL_FEES_ACCOUNT = "I03006021";
    private static final String EXCISE_FEES_CASH_ADVANCE_ACCOUNT  = "L50200013";
    private static final String INSUARANCE_PREMIUM_FEES_ACCOUNT  = "L50210062";
    private static final String INTEREST_FEES_ACCOUNT  = "I03006024";
    private static final String OVERDUE_FEES_ACCOUNT  = "I03006025";
    private static final String OVERLIMIT_FEES_ACCOUNT  = "I03006026";
    private static final String DEBTORS_SUSPENCE_NPA_ACCOUNT = "L50210057";
    private static final String CARD_REPLACEMENT_FEE_ACCOUNT = "I03006028";
    private static final String ANNUAL_SERVICE_FEE_ACCOUNT = "I03006022";

    /** Fixed batch number for all rows in every run */
    int BATCH_NO = generateBatchNo();


    @Override
    public SettlementProcessResponse process(SettlementProcessRequest request) {

        Instant executionStartTime = Instant.now();

        ModuleType moduleType = moduleRepository.findById(request.getModuleTypeId())
                .orElseThrow(() -> new RuntimeException(
                        "Invalid moduleTypeId: " + request.getModuleTypeId()));
        log.info("Found moduleType: {}", moduleType);

        GlMaintenance glMaintenance = moduleType.getGlMaintenances().stream()
                .findFirst()
                .orElseThrow(() -> new RuntimeException(
                        "GL Maintenance not found for moduleType: " + moduleType.getId()));
        log.info("Found GL Maintenance: {}", glMaintenance);

        Date processingDate = parseDate(request.getSettlementDate());

        reconMgtRepo.findByModuleTypeAndReconDate(moduleType, processingDate).ifPresent(existing -> {
            if (ReconMgtStatus.COMPLETED.equals(existing.getStatus())) {
                audit.log("Credit Cards", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                        Map.of("moduleTypeId", request.getModuleTypeId(),
                               "date",         request.getSettlementDate(),
                               "module",        moduleType.getModuleName(),
                               "reason",        "Settlement already COMPLETED"),
                        "Credit card settlement blocked for " + request.getSettlementDate() + " – already COMPLETED");
                throw new ResourceValidationException(
                        "Credit card settlement for " + request.getSettlementDate()
                        + " has already been completed. Rollback or contact the system admin.");
            }
            if (ReconMgtStatus.IN_PROGRESS.equals(existing.getStatus())) {
                audit.log("Credit Card Movements", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                        Map.of("moduleTypeId", request.getModuleTypeId(),
                               "date",         request.getSettlementDate(),
                               "module",        moduleType.getModuleName(),
                               "reason",        "Settlement already IN_PROGRESS"),
                        "Credit card settlement blocked for " + request.getSettlementDate() + " – IN_PROGRESS");
                throw new ResourceValidationException(
                        "Credit card settlement for " + request.getSettlementDate()
                        + " is currently in progress. Wait for it to finish before re-initiating.");
            }
        });

        reconMgtService.saveReconMgtDetails(moduleType, List.of(glMaintenance), processingDate,
                executionStartTime, executionStartTime, ModuleType.ProcessType.SETTLEMENT,
                ReconMgtStatus.IN_PROGRESS, null);
        audit.log("Credit Card Movements", AuditEventType.INITIATE, AuditEventStatus.IN_PROGRESS,
                Map.of("moduleTypeId", request.getModuleTypeId(),
                       "date",         request.getSettlementDate(),
                       "module",        moduleType.getModuleName()),
                "Credit settlement initiated by " + getCurrentUser() + " for " + request.getSettlementDate());

        Counters c = new Counters();
        List<Settlements> batch = new ArrayList<>();

        try {

            FileConfig reconFileConfig = fileConfigRepository
                    .findByGlMaintenanceIdAndFileType(
                            glMaintenance.getId(),
                            FileType.SETTLEMENT)
                    .orElseThrow(() -> new RuntimeException(
                            "Movements File config not found for GL Maintenance: "
                                    + glMaintenance.getId()));

            FileConfig feeFileConfig = fileConfigRepository
                    .findByGlMaintenanceIdAndFileType(
                            glMaintenance.getId(),
                            FileType.CHARGES)
                    .orElseThrow(() -> new RuntimeException(
                            "Fees File config not found for GL Maintenance: "
                                    + glMaintenance.getId()));

            SourceLocation sourceLocation = sourceLocationRepository
                    .findByReconFileConfigId(reconFileConfig.getId())
                    .orElseThrow(() -> new RuntimeException(
                            "Movement Source location not found for file config: "
                                    + reconFileConfig.getId()));

            SourceLocation feeSourceLocation = sourceLocationRepository
                    .findByReconFileConfigId(feeFileConfig.getId())
                    .orElseThrow(() -> new RuntimeException(
                            "Fee Source location not found for file config: "
                                    + feeFileConfig.getId()));

            FileConfig movementFileConfig = sourceLocation.getReconFileConfig();
            FileConfig feeMovementFileConfig = feeSourceLocation.getReconFileConfig();

            /*
             * Resolve folder path from SourceLocation configuration.
             *
             * Example:
             * /home/kennyweche/DevApps/Springboot/recon_data/Credit_CARDS/{date:dd.MM.yyyy}-Afternoon/
             *
             * For 2026-09-22:
             * /home/kennyweche/DevApps/Springboot/recon_data/Credit_CARDS/22.09.2026-Afternoon/
             */
            String configuredPath = sourceLocation.getLocalPath();

            if (configuredPath == null || configuredPath.trim().isEmpty()) {
                throw new ResourceNotFoundException(
                        "Credit Card SourceLocation local path is not configured for FileConfig id: "
                                + movementFileConfig.getId());
            }

            Date settlementDate = parseDate(request.getSettlementDate());

            String dateFolderSegment =
                    new SimpleDateFormat("dd.MM.yyyy").format(settlementDate);

            String folderPath = configuredPath
                    .replace("{date:dd.MM.yyyy}", dateFolderSegment);

            folderPath = normaliseTrailingSlash(folderPath);

            log.info("Resolved Credit Card settlement path: {}", folderPath);

            String movementsFileName =
                    buildMovementsFileName(
                            movementFileConfig,
                            request.getSettlementDate());

            String feesFileName =
                    buildFeesFileName(
                            feeMovementFileConfig,
                            request.getSettlementDate());

            log.info("Resolved Credit Card movements file: {}", movementsFileName);
            log.info("Resolved Credit Card fees file: {}", feesFileName);

           parseMovementsFile(
                    folderPath,
                    movementsFileName,
                    "movement",                       // ← keyword fallback
                    moduleType,
                    glMaintenance,
                    request.getSettlementDate(),
                    batch,
                    c);

            parseFeesFile(
                    folderPath,
                    feesFileName,
                    new String[]{"Credit Card Fees", "creditcardfees", "fees"}, // ← priority order
                    moduleType,
                    glMaintenance,
                    request.getSettlementDate(),
                    batch,
                    c);

            if (!batch.isEmpty()) {
                settlementsRepository.saveAll(batch);
                batch.clear();
            }

            reconMgtService.saveReconMgtDetails(moduleType, List.of(glMaintenance), processingDate,
                    executionStartTime, Instant.now(), ModuleType.ProcessType.SETTLEMENT,
                    ReconMgtStatus.COMPLETED, null);
            audit.log("Credit Card Movements", AuditEventType.COMPLETE, AuditEventStatus.SUCCESS,
                    Map.of("moduleTypeId", request.getModuleTypeId(),
                           "date",         request.getSettlementDate(),
                           "module",        moduleType.getModuleName()),
                    "Credit settlement completed by " + getCurrentUser() + " for " + request.getSettlementDate());

            return SettlementProcessResponse.builder()
                    .status("SUCCESS")
                    .message("Credit Card settlement processed successfully (movements + fees)")
                    .resolvedFilePath(folderPath)
                    .totalLinesRead(c.read)
                    .totalInserted(c.inserted)
                    .totalSkipped(c.skipped)
                    .build();

        } catch (ResourceNotFoundException ex) {
            // ── File not found: audit, persist FAILED, then rethrow ──
            log.error("Credit file not found: {}", ex.getMessage());
            audit.log("Credit Card Movements", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                    Map.of("moduleTypeId", request.getModuleTypeId(),
                           "date",         request.getSettlementDate(),
                           "module",        moduleType.getModuleName(),
                           "error",         ex.getMessage()),
                    "Settlement FAILED - file not found: " + ex.getMessage());

            persistFailedStatus(moduleType, glMaintenance, processingDate, executionStartTime, request);
            throw ex;   // rethrow to global handler → HTTP 404

        } catch (Exception ex) {
            log.error("Credit settlement FAILED for moduleTypeId={}, date={}: {}",
                    request.getModuleTypeId(), request.getSettlementDate(), ex.getMessage(), ex);

            audit.log("Credit Card Movements", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                    Map.of("moduleTypeId", request.getModuleTypeId(),
                           "date",         request.getSettlementDate(),
                           "module",        moduleType.getModuleName(),
                           "error",         String.valueOf(ex.getMessage())),
                    "Credit settlement FAILED for " + request.getSettlementDate() + ": " + ex.getMessage());

            persistFailedStatus(moduleType, glMaintenance, processingDate, executionStartTime, request);

            return SettlementProcessResponse.builder()
                    .status("FAILED")
                    .message(ex.getMessage())
                    .totalLinesRead(c.read)
                    .totalInserted(c.inserted)
                    .totalSkipped(c.skipped)
                    .build();
        }
    }


    private void persistFailedStatus(ModuleType moduleType, GlMaintenance glMaintenance,
                                  Date processingDate, Instant executionStartTime,
                                  SettlementProcessRequest request) {
        try {
            reconMgtService.saveReconMgtDetails(moduleType, List.of(glMaintenance), processingDate,
                    executionStartTime, Instant.now(), ModuleType.ProcessType.SETTLEMENT,
                    ReconMgtStatus.FAILED, null);
        } catch (Exception statusEx) {
            log.error("Could not persist FAILED status for moduleTypeId={}, date={}: {}",
                    request.getModuleTypeId(), request.getSettlementDate(),
                    statusEx.getMessage(), statusEx);
        }
    }


    /**
     * Resolves a file as an InputStream, transparently handling both:
     *  - Plain directories:  /path/to/folder/filename.csv
     *  - Zip archives:       /path/to/folder.zip  (file sits at folderName/filename inside the zip)
     *
     * @param folderPath  the folder path (may or may not exist — zip sibling is checked too)
     * @param fileName    the target file name inside the folder
     * @return            InputStream pointing at the file content
     */
    private InputStream resolveFileStream(String folderPath, String fileName, String... keywords) throws IOException {

        // ── 1. Exact plain file
        File plainFile = new File(folderPath + fileName);
        if (plainFile.exists()) {
            log.info("Resolved plain file by exact name: {}", plainFile.getAbsolutePath());
            return new FileInputStream(plainFile);
        }

        // ── 2. Keyword scan in plain folder
        File dir = new File(folderPath);
        if (dir.isDirectory()) {
            File match = findFileByKeywords(dir.listFiles(), fileName, keywords);
            if (match != null) {
                log.info("Resolved plain file by keyword(s) {}: {}",
                        Arrays.toString(keywords), match.getAbsolutePath());
                return new FileInputStream(match);
            }
        }

        // ── 3. Zip archive alongside folder
        String zipPath = folderPath.endsWith("/")
                ? folderPath.substring(0, folderPath.length() - 1) + ".zip"
                : folderPath + ".zip";

        File zipFile = new File(zipPath);
        if (!zipFile.exists()) {
            throw new ResourceNotFoundException(
                    "File not found as plain file (" + plainFile.getAbsolutePath()
                            + ") or inside zip (" + zipPath + ")");
        }

        String folderName = new File(
                folderPath.endsWith("/")
                        ? folderPath.substring(0, folderPath.length() - 1)
                        : folderPath).getName();

        String entryName = folderName + "/" + fileName;

        // ── 3a. Pass 1: enumerate entries so we can honour keyword priority
        String targetEntry = null;
        List<String> entryNames = new ArrayList<>();
        try (ZipInputStream scan = new ZipInputStream(new FileInputStream(zipFile))) {
            ZipEntry e;
            while ((e = scan.getNextEntry()) != null) {
                if (!e.isDirectory()) {
                    entryNames.add(e.getName().replace("\\", "/"));
                }
                scan.closeEntry();
            }
        }

        // 3a-i. exact match
        for (String name : entryNames) {
            if (name.equals(entryName) || name.endsWith("/" + fileName)) {
                targetEntry = name;
                break;
            }
        }

        // 3a-ii. keyword match — iterate keywords in priority order
        if (targetEntry == null && keywords != null) {
            outer:
            for (String kw : keywords) {
                if (kw == null || kw.isEmpty()) continue;
                String normKw = normalizeName(kw);
                for (String name : entryNames) {
                    String base = name.substring(name.lastIndexOf('/') + 1);
                    if (normalizeName(base).contains(normKw)) {
                        targetEntry = name;
                        break outer;
                    }
                }
            }
        }

        if (targetEntry == null) {
            throw new ResourceNotFoundException(
                    "Entry '" + entryName + "' not found inside zip: " + zipPath);
        }

        // ── 3b. Pass 2: reopen and stream the chosen entry
        ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile));
        ZipEntry e;
        while ((e = zis.getNextEntry()) != null) {
            if (e.getName().replace("\\", "/").equals(targetEntry)) {
                log.info("Resolved zip entry '{}' inside {}", targetEntry, zipPath);
                return zis;   // caller closes
            }
            zis.closeEntry();
        }
        zis.close();
        throw new ResourceNotFoundException("Entry vanished on second pass: " + targetEntry);
    }

    private File findFileByKeywords(File[] files, String exactName, String... keywords) {
        if (files == null) return null;

        // Exact case-insensitive match first
        for (File f : files) {
            if (f.isFile() && f.getName().equalsIgnoreCase(exactName)) return f;
        }

        // Keyword search — priority order of keywords
        if (keywords != null) {
            for (String kw : keywords) {
                if (kw == null || kw.isEmpty()) continue;
                String normKw = normalizeName(kw);
                for (File f : files) {
                    if (f.isFile() && normalizeName(f.getName()).contains(normKw)) {
                        return f;
                    }
                }
            }
        }
        return null;
    }

    /** lowercase + remove all whitespace → so "Credit Card Fees .csv" == "creditcardfees.csv" */
    private String normalizeName(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }


    @Transactional(readOnly = true)
    @Override
    public byte[] generate(SettlementProcessRequest request) {

        try {
            Date settlementDate = new SimpleDateFormat("yyyy-MM-dd")
                    .parse(request.getSettlementDate());

            // ── 1. Load PaymentCredit settlements 
            List<Settlements> paymentCreditSettlements = settlementsRepository
                    .findByModuleAndDateAndTransactionType(
                            request.getModuleTypeId(), settlementDate, "PaymentCredit");

            // ── 2. Load PaymentDebit Reversal settlements
            List<Settlements> paymentDebitReversals = settlementsRepository.findPaymentDebitReversals(request.getModuleTypeId(), settlementDate, "PaymentDebit");

            // ── 3. Load Cash withdrawl fees settlements
            List<Settlements> cashWithdrawalFees = settlementsRepository.findByModuleAndDateAndTransactionTypeAndPerformanceAndPartTranType(
                            request.getModuleTypeId(), settlementDate, "Cash Withdrawal Fee", "PA", "D");

            // ── 4 Load excise fees cash advance settlements
            List<Settlements> exciseFeeCashAdvance = settlementsRepository.findByModuleAndDateAndTransactionTypeAndPerformanceAndPartTranType(
                            request.getModuleTypeId(), settlementDate, "Excise Fee Cash Advance", "PA", "D");

            // ── 5. Load excise fees settlements
            List<Settlements> exciseFees = settlementsRepository.findByModuleAndDateAndTransactionTypeAndPerformanceAndPartTranType(
                            request.getModuleTypeId(), settlementDate, "Excise Fees", "PA", "D");

            // ── 6. Load insuarance fees settlements
            List<Settlements> insuaranceFees = settlementsRepository.findByModuleAndDateAndTransactionTypeAndPerformanceAndPartTranType(
                            request.getModuleTypeId(), settlementDate, "Insurance Fees FBLK", "PA", "D");

             // ── 7. Load interest fees settlements
            List<Settlements> interestFees = settlementsRepository.findByModuleAndDateAndTransactionTypeAndPerformanceAndPartTranType(
                            request.getModuleTypeId(), settlementDate, "Interest Fees", "PA", "D");

             // ── 8. Load overdue fees settlements
            List<Settlements> overdueFees = settlementsRepository.findByModuleAndDateAndTransactionTypeAndPerformanceAndPartTranType(
                            request.getModuleTypeId(), settlementDate, "Overdue Fees", "PA", "D");

             // ── 9. Load overdue fees settlements
            List<Settlements> overLimitFees = settlementsRepository.findByModuleAndDateAndTransactionTypeAndPerformanceAndPartTranType(
                            request.getModuleTypeId(), settlementDate, "Overlimit Fees", "PA", "D");

            List<Settlements> annualServiceFee = settlementsRepository.findByModuleAndDateAndTransactionTypeAndPerformanceAndPartTranType(
                            request.getModuleTypeId(), settlementDate, "Annual Service Fees", "PA", "D");

             // ── 9. Load overdue fees settlements
            List<Settlements> nonPerformingSettlements = settlementsRepository.findByModuleAndDateAndPerformance(request.getModuleTypeId(), settlementDate, "NPA");

            List<Settlements> cardReplacementFees = settlementsRepository.findCardReplacementFees(request.getModuleTypeId(), settlementDate, "PaymentDebit", "repla", "D");

            List<Settlements> exciseDutycardReplacementFees = settlementsRepository.findExciseCardReplacementFees(request.getModuleTypeId(), settlementDate, "PaymentDebit", "ex", "D");

            List<Settlements> allSettlements = new ArrayList<>();
            allSettlements.addAll(paymentCreditSettlements);
            allSettlements.addAll(paymentDebitReversals);
            allSettlements.addAll(cashWithdrawalFees);
            allSettlements.addAll(exciseFeeCashAdvance);
            allSettlements.addAll(exciseFees);
            allSettlements.addAll(insuaranceFees);
            allSettlements.addAll(interestFees);
            allSettlements.addAll(overdueFees);
            allSettlements.addAll(overLimitFees);
            allSettlements.addAll(annualServiceFee);
            allSettlements.addAll(nonPerformingSettlements);
            allSettlements.addAll(cardReplacementFees);
            allSettlements.addAll(exciseDutycardReplacementFees);

                // ── Identify Duplicates (same referenceNumber + settlementAmount + partTranType)
            Map<String, List<Settlements>> duplicateMap = new HashMap<>();
            for (Settlements s : allSettlements) {
                if (s.getReferenceNumber() == null || s.getSettlementAmount() == null || s.getPartTranType() == null) {
                    continue;
                }
                String key = s.getReferenceNumber().trim() + "|" 
                           + s.getSettlementAmount().toPlainString() + "|" 
                           + s.getPartTranType().trim();
                
                duplicateMap.computeIfAbsent(key, k -> new ArrayList<>()).add(s);
            }

            List<Settlements> duplicates = duplicateMap.values().stream()
                    .filter(list -> list.size() > 1)
                    .flatMap(List::stream)
                    .collect(Collectors.toList());

            if (paymentCreditSettlements.isEmpty()) {
                log.warn("No PaymentCredit settlements found for date: {} — skipping block", request.getSettlementDate());
            }

            if (paymentDebitReversals.isEmpty()) {
                log.warn("No PaymentDebit Reversal settlements found for date: {} — skipping block", request.getSettlementDate());
            }

            if (cashWithdrawalFees.isEmpty()) {
                log.warn("No Cash withdrawal fees found for date: {} — skipping block", request.getSettlementDate());
            }

            if (exciseFeeCashAdvance.isEmpty()) {
                log.warn("No excise fees cash advance found for date: {} — skipping block", request.getSettlementDate());
            }

            if (exciseFees.isEmpty()) {
                log.warn("No excise fees found for date: {} — skipping block", request.getSettlementDate());
            }

            if (insuaranceFees.isEmpty()) {
                log.warn("No Insuarance Premium fees found for date: {} — skipping block", request.getSettlementDate());
            }

            if (interestFees.isEmpty()) {
                log.warn("No Interest fees  found for date: {} — skipping block", request.getSettlementDate());
            }

            if (overdueFees.isEmpty()) {
                log.warn("No Overdue fees  found for date: {} — skipping block", request.getSettlementDate());
            }

            if (overLimitFees.isEmpty()) {
                log.warn("No Overlimit fees  found for date: {} — skipping block", request.getSettlementDate());
            }
          
            if (nonPerformingSettlements.isEmpty()) {
                log.warn("No Non perfoming settlements not found for date: {} — skipping block", request.getSettlementDate());
            }

            if (cardReplacementFees.isEmpty()) {
                log.warn("No Card replacement fee settlements found for date: {} — skipping block", request.getSettlementDate());
            }

            if (exciseDutycardReplacementFees.isEmpty()) {
                log.warn("No Excise Duty Card replacement fee settlements found for date: {} — skipping block", request.getSettlementDate());
            }

            if (annualServiceFee.isEmpty()) {
                log.warn("No annual service fee settlements found for date: {} — skipping block", request.getSettlementDate());
            }

            log.info("Generating Credit Card posting file — PaymentCredit: {}, PaymentDebit Reversals: {}, Cash withdrawal Fees: {}, " + 
            " Excise Fee Cash advance: {}, Excise Fees: {}, InsuarancePremium {}, " + " InterestFees: {}, OverdueFees: {}, OverLimit Fees {}, nonPerformingSettlements {}, card replacement fees {}, ExciseDutyCardCardreplacement {}, Annual Service fee {} ",
            paymentCreditSettlements.size(), paymentDebitReversals.size(), cashWithdrawalFees.size(), exciseFeeCashAdvance.size(), 
            exciseFees.size(), insuaranceFees.size(), interestFees.size(), overdueFees.size(), overLimitFees.size(), nonPerformingSettlements.size(), cardReplacementFees.size(), exciseDutycardReplacementFees.size(), annualServiceFee.size());

            // ── 3. Load macro-enabled template 
            InputStream templateStream = getClass()
                    .getClassLoader()
                    .getResourceAsStream("templates/sample_posting_batch.xlsm");

            if (templateStream == null) {
                throw new RuntimeException("Template not found at resources/templates/sample_posting_batch.xlsm");
            }

            XSSFWorkbook workbook = new XSSFWorkbook(templateStream);
            Sheet sheet = workbook.getSheetAt(0);

            Sheet duplicatesSheet = workbook.createSheet("Duplicates");
            createDuplicateSheetHeader(duplicatesSheet);

            // ── 4. Detect template structure (END column)
            Row templateRow = sheet.getRow(1);
            if (templateRow == null) {
                throw new RuntimeException("Template row not found (row 1)");
            }

            int lastColIndex = templateRow.getLastCellNum() - 1;

            Cell templateEndCell = templateRow.getCell(lastColIndex);
            if (templateEndCell == null) {
                throw new RuntimeException("END column not found in template row");
            }

            CellStyle endCellStyle = templateEndCell.getCellStyle();
            String endCellValue = (templateEndCell.getCellType() == CellType.STRING)
                    ? templateEndCell.getStringCellValue()
                    : "~~END~~";

            // ── 5. Clear sample data (keep header row 0) 
            int lastRow = sheet.getLastRowNum();
            for (int i = 1; i <= lastRow; i++) {
                Row row = sheet.getRow(i);
                if (row != null) sheet.removeRow(row);
            }

            // ── 6. Prepare date/cycle formatters 
            SimpleDateFormat initiationDateFmt  = new SimpleDateFormat("dd/MM/yyyy");
            SimpleDateFormat valueDateFmt       = new SimpleDateFormat("dd/MM/yyyy");
            SimpleDateFormat transParticularFmt = new SimpleDateFormat("dd.MM.yyyy");

            Calendar cal = Calendar.getInstance();
            cal.setTime(settlementDate);

            String finCycle            = "FY" + cal.get(Calendar.YEAR);
            String periodCode          = new SimpleDateFormat("MMM").format(new Date());
            String initiationDate      = initiationDateFmt.format(new Date());
            String valueDate           = valueDateFmt.format(new Date());
            String transParticularDate = transParticularFmt.format(settlementDate);

            int rowNum = 1;
            int currNo = 1;

            // Non perfoming accounts.
            for (Settlements s : nonPerformingSettlements) {
                String non_perfoming_details = s.getTransactionType() + " " + s.getCustomerName() + " " + s.getCardNumber() +
                        " " + " acc no. " + s.getAccountNumber() + " ID NO. " + s.getNationalId() + " c_id " + s.getContractId();
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        DEBTORS_SUSPENCE_NPA_ACCOUNT, "000", "C", valueDate,
                        "Credit card dd " + transParticularDate + " " + non_perfoming_details,
                        s.getContractId(),
                        lastColIndex, endCellValue, endCellStyle
                );
            }

            //Anual service fee
            for (Settlements s : annualServiceFee) {
                String annual_service_fee_details = s.getTransactionType() + " " + s.getCustomerName() + " " + s.getCardNumber() +
                        " " + " acc no. " + s.getAccountNumber() + " ID NO. " + s.getNationalId() + " c_id " + s.getContractId();
                String accountBranch = extractAccountBranch(s.getAccountNumber());
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        ANNUAL_SERVICE_FEE_ACCOUNT, accountBranch, "C", valueDate,
                        "Credit card dd " + transParticularDate + " " + annual_service_fee_details,
                        s.getContractId(),
                        lastColIndex, endCellValue, endCellStyle
                );
            }

              //  BLOCK 3 — Cash withdrawal fees
            for (Settlements s : cashWithdrawalFees) {
                String cash_withdrawal_extra_details = s.getTransactionType() + " " + s.getCustomerName() + " " + s.getCardNumber() + " " + 
                        " acc no. " + s.getAccountNumber() + " ID NO. " + s.getNationalId() + " c_id " + s.getContractId();
                String accountBranch = extractAccountBranch(s.getAccountNumber());
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        CASH_WITHDRAWAL_FEES_ACCOUNT, accountBranch, "C", valueDate,
                        "Credit card dd " + transParticularDate + " " + cash_withdrawal_extra_details,
                        s.getContractId(),
                        lastColIndex, endCellValue, endCellStyle
                );
            }

            //  BLOCK 4 — Excise Fee Cash Advance
            for (Settlements s : exciseFeeCashAdvance) {
                String excise_fee_cash_advance_extra_details = s.getTransactionType() + " " + s.getCustomerName() + " " + s.getCardNumber() +
                        " " + " acc no. " + s.getAccountNumber() + " ID NO. " + s.getNationalId() + " c_id " + s.getContractId();
                String accountBranch = extractAccountBranch(s.getAccountNumber());
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        EXCISE_FEES_CASH_ADVANCE_ACCOUNT, accountBranch, "C", valueDate,
                        "Credit card dd " + transParticularDate + " " + excise_fee_cash_advance_extra_details,
                        s.getContractId(),
                        lastColIndex, endCellValue, endCellStyle
                );
            } 

             //  BLOCK 5 — Excise Fees
            for (Settlements s : exciseFees) {
                String excise_fees_details = s.getTransactionType() + " " + s.getCustomerName() + " " + s.getCardNumber() +
                        " " + " acc no. " + s.getAccountNumber() + " ID NO. " + s.getNationalId() + " c_id " + s.getContractId();
                String accountBranch = extractAccountBranch(s.getAccountNumber());
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        EXCISE_FEES_CASH_ADVANCE_ACCOUNT, accountBranch, "C", valueDate,
                        "Credit card dd " + transParticularDate + " " + excise_fees_details,
                        s.getContractId(),
                        lastColIndex, endCellValue, endCellStyle
                );
            }

            //  BLOCK 6 — Insuarance premium Fees
            for (Settlements s : insuaranceFees) {
                String insuarance_premium_details = s.getTransactionType() + " " + s.getCustomerName() + " " + s.getCardNumber() +
                        " " + " acc no. " + s.getAccountNumber() + " ID NO. " + s.getNationalId() + " c_id " + s.getContractId();
                String accountBranch = extractAccountBranch(s.getAccountNumber());
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        INSUARANCE_PREMIUM_FEES_ACCOUNT, "000", "C", valueDate,
                        "Credit card dd " + transParticularDate + " " + insuarance_premium_details,
                        s.getContractId(),
                        lastColIndex, endCellValue, endCellStyle
                );
            }

            //  BLOCK 7 — Interest Fees 
            for (Settlements s : interestFees) {
                String interest_fee_details = s.getTransactionType() + " " + s.getCustomerName() + " " + s.getCardNumber() +
                        " " + " acc no. " + s.getAccountNumber() + " ID NO. " + s.getNationalId() + " c_id " + s.getContractId();
                String accountBranch = extractAccountBranch(s.getAccountNumber());
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        INTEREST_FEES_ACCOUNT, accountBranch, "C", valueDate,
                        "Credit card dd " + transParticularDate + " " + interest_fee_details,
                        s.getContractId(),
                        lastColIndex, endCellValue, endCellStyle
                );
            }

            //  BLOCK 8 — Overdue Fees 
            for (Settlements s : overdueFees) {
                String overdue_fee_details = s.getTransactionType() + " " + s.getCustomerName() + " " + s.getCardNumber() +
                        " " + " acc no. " + s.getAccountNumber() + " ID NO. " + s.getNationalId() + " c_id " + s.getContractId();
                String accountBranch = extractAccountBranch(s.getAccountNumber());
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        OVERDUE_FEES_ACCOUNT, accountBranch, "C", valueDate,
                        "Credit card dd " + transParticularDate + " " + overdue_fee_details,
                        s.getContractId(),
                        lastColIndex, endCellValue, endCellStyle
                );
            }

           
            //  BLOCK 9 — Overlimit Fees 
            for (Settlements s : overLimitFees) {
                String overlimit_fee_details = s.getTransactionType() + " " + s.getCustomerName() + " " + s.getCardNumber() +
                        " " + " acc no. " + s.getAccountNumber() + " ID NO. " + s.getNationalId() + " c_id " + s.getContractId();
                String accountBranch = extractAccountBranch(s.getAccountNumber());
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        OVERLIMIT_FEES_ACCOUNT, accountBranch, "C", valueDate,
                        "Credit card dd " + transParticularDate + " " + overlimit_fee_details,
                        s.getContractId(),
                        lastColIndex, endCellValue, endCellStyle
                );
            }

            // ── Aggregated Debit Row — sum of NPA + all fee settlements → GL Debtors Account
            BigDecimal aggregatedDebitAmount = Stream.of(
                    nonPerformingSettlements,
                    cashWithdrawalFees,
                    exciseFeeCashAdvance,
                    exciseFees,
                    insuaranceFees,
                    interestFees,
                    overdueFees,
                    overLimitFees, 
                    annualServiceFee
            )
            .flatMap(List::stream)
            .map(Settlements::getSettlementAmount)
            .filter(Objects::nonNull)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

            if (aggregatedDebitAmount.compareTo(BigDecimal.ZERO) > 0) {
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        aggregatedDebitAmount,
                        GL_DEBTORS_ACCOUNT, "000", "D", valueDate,
                        "Card fees dd " + transParticularDate,
                        "",
                        lastColIndex, endCellValue, endCellStyle
                );
            } else {
                log.warn("Aggregated debit amount is zero — skipping aggregated debit row");
            }

              //   — Card replacement fee 
            for (Settlements s : cardReplacementFees) {
                String card_replacemnt_fee_details = s.getCustomerName() + " " + s.getCardNumber() +
                        " " + " acc no. " + s.getAccountNumber() + " ID NO. " + s.getNationalId() + " c_id " + s.getContractId();
                String accountBranch = extractAccountBranch(s.getAccountNumber());
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        CARD_REPLACEMENT_FEE_ACCOUNT, accountBranch, "C", valueDate,
                        "Card replacement fee DD " + transParticularDate + " " + card_replacemnt_fee_details,
                        "",
                        lastColIndex, endCellValue, endCellStyle
                );
            }

             //  BLOCK 11 —Excise duty  Card replacement fee 
            for (Settlements s : exciseDutycardReplacementFees) {
                String excise_duty_card_replacemnt_fee_details = s.getCustomerName() + " " + s.getCardNumber() +
                        " " + " acc no. " + s.getAccountNumber() + " ID NO. " + s.getNationalId() + " c_id " + s.getContractId();
                String accountBranch = extractAccountBranch(s.getAccountNumber());
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        EXCISE_FEES_CASH_ADVANCE_ACCOUNT, accountBranch, "C", valueDate,
                        "Excise duty Card replacement fee DD " + transParticularDate + " " + excise_duty_card_replacemnt_fee_details,
                        "",
                        lastColIndex, endCellValue, endCellStyle
                );
            }

            for (Settlements s : cardReplacementFees) {
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        GL_DEBTORS_ACCOUNT, "000", "D", valueDate,
                        "Payment Debit DD " + transParticularDate + " " + s.getCardNumber(),
                        s.getContractId(),
                        lastColIndex, endCellValue, endCellStyle
                );
            }


            for (Settlements s : exciseDutycardReplacementFees) {
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        GL_DEBTORS_ACCOUNT, "000", "D", valueDate,
                        "Payment Debit DD " + transParticularDate + " " + s.getCardNumber(),
                        s.getContractId(),
                        lastColIndex, endCellValue, endCellStyle
                );
            }

               // ═════════════════════════════════════════════════════════════
            //  BLOCK 2 — PaymentDebit Reversals (referenceNumber = 'Reversal')
            //
            //  Pass 1 → ALL credits to accountNumber (customer account)
            //           ACCOUNT_BRANCH = first 3 digits of accountNumber
            //           INSTRUMENT_NO  = empty
            //
            //  Pass 2 → ALL debits  to A20020040     (Debtors Account)
            //           ACCOUNT_BRANCH = "000"
            //           INSTRUMENT_NO  = contractId
            // ═════════════════════════════════════════════════════════════

            for (Settlements s : paymentDebitReversals) {
                String cardInfo      = "CARD NO. " + (s.getCardNumber() != null ? s.getCardNumber() : "");
                String accountBranch = extractAccountBranch(s.getAccountNumber());
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        s.getAccountNumber(), accountBranch, "C", valueDate,
                        "Reversal CAD DD " + transParticularDate + " " + cardInfo,
                        "",
                        lastColIndex, endCellValue, endCellStyle
                );
            }

            for (Settlements s : paymentDebitReversals) {
                String cardInfo = "CARD NO. " + (s.getCardNumber() != null ? s.getCardNumber() : "");
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        GL_DEBTORS_ACCOUNT, "000", "D", valueDate,
                        "Payment Debit DD " + transParticularDate + " " + cardInfo,
                        s.getContractId(),
                        lastColIndex, endCellValue, endCellStyle
                );
            }

            
            // ═════════════════════════════════════════════════════════════
            //  BLOCK 1 — PaymentCredit
            //
            //  Pass 1 → ALL debits  to 000000000289 (Collection Account)
            //           ACCOUNT_BRANCH = "000"
            //           INSTRUMENT_NO  = referenceNumber
            //
            //  Pass 2 → ALL credits to A20020040    (Debtors Account)
            //           ACCOUNT_BRANCH = "000"
            //           INSTRUMENT_NO  = authCode
            // ═════════════════════════════════════════════════════════════

            for (Settlements s : paymentCreditSettlements) {
                String reference = s.getReferenceNumber();
                String effectiveRef = reference.isEmpty() ? "" : reference.trim().split("\\s+")[0];

                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        GL_COLLECTION_ACCOUNT, "000", "D", valueDate,
                        buildAddlText(s),
                        effectiveRef,
                        lastColIndex, endCellValue, endCellStyle
                );
            }

            for (Settlements s : paymentCreditSettlements) {
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        s.getSettlementAmount(),
                        GL_DEBTORS_ACCOUNT, "000", "C", valueDate,
                        "Payment credit dd " + transParticularDate,
                        s.getContractId(),
                        lastColIndex, endCellValue, endCellStyle
                );
            }

            // ── Aggregated Cash withdrwal fees
            /**BigDecimal aggregatedCashWithdrawalFees = Stream.of(
                    cashWithdrawalFees
            )
            .flatMap(List::stream)
            .map(Settlements::getSettlementAmount)
            .filter(Objects::nonNull)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

            if (aggregatedCashWithdrawalFees.compareTo(BigDecimal.ZERO) > 0) {
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        aggregatedCashWithdrawalFees,
                        CASH_WITHDRAWAL_FEES_ACCOUNT, "000", "C", valueDate,
                        "Cash Withdrawal fees dd " + transParticularDate,
                        "",
                        lastColIndex, endCellValue, endCellStyle
                );
            } else {
                log.warn("Aggregated Cash Withdrawal Fees is zero — skipping aggregated row");
            }**/

            // ── Aggregated Excise Duty Cash Advance fees
            /**BigDecimal aggregatedExciseCashAdvanceFees = Stream.of(
                    exciseFeeCashAdvance,
                    exciseFees,
                    exciseDutycardReplacementFees
            )
            .flatMap(List::stream)
            .map(Settlements::getSettlementAmount)
            .filter(Objects::nonNull)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

            if (aggregatedExciseCashAdvanceFees.compareTo(BigDecimal.ZERO) > 0) {
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        aggregatedExciseCashAdvanceFees,
                        EXCISE_FEES_CASH_ADVANCE_ACCOUNT, "000", "C", valueDate,
                        "Excise Duty Cash Advance fees dd " + transParticularDate,
                        "",
                        lastColIndex, endCellValue, endCellStyle
                );
            } else {
                log.warn("Aggregated Cash Withdrawal Fees is zero — skipping aggregated row");
            }**/


             // ── Aggregated Cards Fee(Cash withdrwal _ Excise Duty Fees)
            /**BigDecimal aggregatedExciseCashWithdrawalFees = Stream.of(
                    cashWithdrawalFees,
                    exciseFeeCashAdvance
            )
            .flatMap(List::stream)
            .map(Settlements::getSettlementAmount)
            .filter(Objects::nonNull)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

            if (aggregatedExciseCashWithdrawalFees.compareTo(BigDecimal.ZERO) > 0) {
                Row row = sheet.createRow(rowNum++);
                writePostingRow(
                        row, currNo++, finCycle, periodCode, initiationDate,
                        aggregatedExciseCashWithdrawalFees,
                        GL_DEBTORS_ACCOUNT, "000", "D", valueDate,
                        "Cards fees dd " + transParticularDate,
                        "",
                        lastColIndex, endCellValue, endCellStyle
                );
            } else {
                log.warn("Aggregated Cash Withdrawal Fees is zero — skipping aggregated row");
            }**/

                   

            // ── Terminal ~~END~~ row (all columns) 
            Row endRow = sheet.createRow(rowNum++);
            for (int i = 0; i <= lastColIndex; i++) {
                Cell cell = endRow.createCell(i);
                cell.setCellValue(endCellValue);
                cell.setCellStyle(endCellStyle);
            }

            // ── Auto-size & write 
            for (int i = 0; i <= lastColIndex; i++) {
                sheet.autoSizeColumn(i);
            }

            int dupRowNum = 1;
            for (Settlements s : duplicates) {
                Row row = duplicatesSheet.createRow(dupRowNum++);
                writeDuplicateRow(row, s, dupRowNum - 1);
            }

            for (int i = 0; i < 15; i++) {  // Adjust based on your header
                duplicatesSheet.autoSizeColumn(i);
            }

            workbook.setForceFormulaRecalculation(true);

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            workbook.write(bos);
            workbook.close();

            log.info("Credit Card posting file generated — total rows written: {}", rowNum - 1);

            return bos.toByteArray();

        } catch (Exception e) {
            throw new RuntimeException("Failed to generate Credit Card posting file: " + e.getMessage(), e);
        }
    }

    private void createDuplicateSheetHeader(Sheet sheet) {
        Row header = sheet.createRow(0);
        String[] headers = {
            "No", "Reference Number", "Settlement Amount", "Part Tran Type",
            "Transaction Type", "Account Number", "Card Number", "Customer Name",
            "Contract Id", "Settlement Date", "Particulars"
        };
        for (int i = 0; i < headers.length; i++) {
            header.createCell(i).setCellValue(headers[i]);
        }
    }

    private void writeDuplicateRow(Row row, Settlements s, int rowIndex) {
        row.createCell(0).setCellValue(rowIndex);
        row.createCell(1).setCellValue(s.getReferenceNumber());
        row.createCell(2).setCellValue(s.getSettlementAmount() != null ? s.getSettlementAmount().doubleValue() : 0);
        row.createCell(3).setCellValue(s.getPartTranType());
        row.createCell(4).setCellValue(s.getTransactionType());
        row.createCell(5).setCellValue(s.getAccountNumber());
        row.createCell(6).setCellValue(s.getCardNumber());
        row.createCell(7).setCellValue(s.getCustomerName());
        row.createCell(8).setCellValue(s.getContractId());
        row.createCell(9).setCellValue(s.getSettlementDate() != null ? 
                new SimpleDateFormat("dd/MM/yyyy").format(s.getSettlementDate()) : "");
        row.createCell(10).setCellValue(s.getTransParticular());
    }

    
    private void writePostingRow(Row row,
                                 int currNo,
                                 String finCycle,
                                 String periodCode,
                                 String initiationDate,
                                 BigDecimal amount,
                                 String account,
                                 String accountBranch,
                                 String drCr,
                                 String valueDate,
                                 String addlText,
                                 String instrumentNo,
                                 int lastColIndex,
                                 String endCellValue,
                                 CellStyle endCellStyle) {

        row.createCell(0).setCellValue("EXTSYS");
        row.createCell(1).setCellValue(BATCH_NO);
        row.createCell(2).setCellValue("000");
        row.createCell(3).setCellValue(currNo);
        row.createCell(4).setCellValue("O");
        row.createCell(5).setCellValue(finCycle);
        row.createCell(6).setCellValue(periodCode);
        row.createCell(7).setCellValue("KES");
        row.createCell(8).setCellValue(initiationDate);
        row.createCell(9).setCellValue(amount.doubleValue());
        row.createCell(10).setCellValue(amount.doubleValue());
        row.createCell(11).setCellValue(1);
        row.createCell(12).setCellValue(account);
        row.createCell(13).setCellValue(accountBranch);
        row.createCell(14).setCellValue("ATA");
        row.createCell(15).setCellValue(drCr);
        row.createCell(16).setCellValue(valueDate);
        row.createCell(17).setCellValue(addlText);

        row.createCell(lastColIndex - 1).setCellValue(instrumentNo != null ? instrumentNo : "");

        Cell endCell = row.createCell(lastColIndex);
        endCell.setCellValue(endCellValue);
        endCell.setCellStyle(endCellStyle);
    }

    /**
     * Builds ADDL_TEXT for PaymentCredit debit leg:
     * "Credit Card Transfer {transParticular}", truncated to 100 chars.
     */
    private String buildAddlText(Settlements s) {
        String raw = "Credit Card Transfer " + (s.getTransParticular() != null ? s.getTransParticular() : "");
        return raw.length() > 100 ? raw.substring(0, 100) : raw;
    }

    /**
     * Derives ACCOUNT_BRANCH from the first 3 characters of an account number.
     * e.g. "065000006071" → "065". Falls back to "000" if null or shorter than 3.
     */
    private String extractAccountBranch(String accountNumber) {
        if (accountNumber == null || accountNumber.trim().length() < 3) return "000";
        return accountNumber.trim().substring(0, 3);
    }


   private void parseMovementsFile(String folderPath,
                                String fileName,
                                String keyword,           // ← new
                                ModuleType moduleType,
                                GlMaintenance glMaintenance,
                                String settlementDate,
                                List<Settlements> batch,
                                Counters c) throws IOException {

        try (InputStream is = resolveFileStream(folderPath, fileName, keyword);
                 CSVParser csv = buildCsvParser(is)) {          // ← updated signature below
            for (CSVRecord record : csv) {
                    c.read++;
                    try {
                        if (record.size() < 18) {
                            log.warn("Movements row {}: too few columns ({}), skipping", c.read, record.size());
                            c.skipped++;
                            continue;
                        }

                        String entry = safeGet(record, MOV_ENTRY);
                        if (!isPaymentEntry(entry)) {
                            log.debug("Movements row {}: entry '{}' not in scope, skipping", c.read, entry);
                            c.skipped++;
                            continue;
                        }

                        BigDecimal credits = parseAmount(safeGet(record, MOV_CREDITS));
                        BigDecimal debits  = parseAmount(safeGet(record, MOV_DEBITS));

                        boolean hasCredit = credits != null && credits.compareTo(BigDecimal.ZERO) != 0;
                        boolean hasDebit  = debits  != null && debits.compareTo(BigDecimal.ZERO)  != 0;

                        BigDecimal amount;
                        String partTranType;
                        if (hasCredit) {
                            amount = credits;
                            partTranType = "C";
                        } else if (hasDebit) {
                            amount = debits.abs();
                            partTranType = "D";
                        } else {
                            log.debug("Movements row {}: both debit and credit are zero, skipping", c.read);
                            c.skipped++;
                            continue;
                        }

                        String reference = safeGet(record, MOV_REFERENCE);
                        String effectiveRef = reference.isEmpty() ? "" : reference.trim().split("\\s+")[0];

                        String cardNumber  = safeGet(record, MOV_CARDNO);
                        String embName     = safeGet(record, MOV_EMBNAME);
                        String regTime     = safeGet(record, MOV_REG_TIME);
                        String terminalRid = safeGet(record, MOV_TERMINAL_RID);
                        String accountFull = normalizeAccountNumber(safeGet(record, MOV_ACCOUNT_FULL));
                        String contractId  = safeGet(record, MOV_CONTRACT_ID);
                        String authCode    = safeGet(record, MOV_AUTHCODE);
                        String nationalId  = safeGet(record, MOV_NATIONAL_ID);

                        Settlements s = Settlements.builder()
                                .transactionType(entry)
                                .cardNumber(cardNumber)
                                .accountNumber(accountFull)
                                .settlementDate(parseDate(settlementDate))
                                .settlementTimeStamp(regTime)
                                .referenceNumber(reference)
                                .settlementAmount(amount)
                                .subsidiary("KEN")
                                .currency("KES")
                                .partTranType(partTranType)
                                .transParticular(buildTransParticular(
                                        regTime, embName, entry, cardNumber, effectiveRef, amount, terminalRid))
                                .terminalNumber(terminalRid)
                                .customerName(embName)
                                .nationalId(nationalId)
                                .contractId(contractId)
                                .authCode(authCode)
                                .moduleType(moduleType)
                                .glMaintenance(glMaintenance)
                                .build();

                        batch.add(s);
                        c.inserted++;
                        flushIfFull(batch);

                    } catch (Exception rowEx) {
                        log.error("Movements row {} error: {}", c.read, rowEx.getMessage(), rowEx);
                        c.skipped++;
                    }
                }
            }
            log.info("Movements file done — read: {}, inserted: {}, skipped: {}",
                    c.read, c.inserted, c.skipped);
    }

    
    private void parseFeesFile(String folderPath,
                           String fileName,
                           String[] keywords,        // ← new
                           ModuleType moduleType,
                           GlMaintenance glMaintenance,
                           String settlementDate,
                           List<Settlements> batch,
                           Counters c) throws IOException  {

        int readBefore     = c.read;
        int insertedBefore = c.inserted;
        int skippedBefore  = c.skipped;

       try (InputStream is = resolveFileStream(folderPath, fileName, keywords);

             CSVParser csv = buildCsvParser(is)) {
            for (CSVRecord record : csv) {
                c.read++;
                try {
                    if (record.size() < 17) {
                        log.warn("Fees row {}: too few columns ({}), skipping", c.read, record.size());
                        c.skipped++;
                        continue;
                    }

                    
                    String debitRaw  = safeGet(record, FEE_DEBIT);
                    String creditRaw = safeGet(record, FEE_CREDIT);

                    BigDecimal debit  = parseAmount(debitRaw);
                    BigDecimal credit = parseAmount(creditRaw);

                    boolean hasDebit  = debit  != null && debit.compareTo(BigDecimal.ZERO)  != 0;
                    boolean hasCredit = credit != null && credit.compareTo(BigDecimal.ZERO) != 0;

                    BigDecimal amount;
                    String partTranType;

                    if (hasDebit) {
                        // Raw value is negative → it's a debit charge
                        amount = debit; // already abs() from parseAmount
                        partTranType = "D";
                    } else if (hasCredit) {
                        amount = credit;
                        partTranType = "C";
                    } else {
                        log.debug("Fees row {}: both debit and credit are zero, skipping", c.read);
                        c.skipped++;
                        continue;
                    }

                    String tranId      = safeGet(record, FEE_TRAN_ID);
                    String entry       = safeGet(record, FEE_ENTRY);
                    String cardNumber  = safeGet(record, FEE_CARDNO);
                    String bankAccount = normalizeAccountNumber(safeGet(record, FEE_BANK_ACCOUNT));
                    String firstName   = safeGet(record, FEE_FIRST_NAME);
                    String middleName  = safeGet(record, FEE_MIDDLE_NAME);
                    String lastName    = safeGet(record, FEE_LAST_NAME);
                    String regTime     = safeGet(record, FEE_REG_TIME);
                    String performance = safeGet(record, FEE_PERFORMANCE);
                    String contractId  = safeGet(record, FEE_C_ID);
                    String nationalId  = safeGet(record, FEE_NATIONAL_ID);

                    String customerName = buildCustomerName(firstName, middleName, lastName);

                    Settlements s = Settlements.builder()
                            .transactionType(entry)
                            .cardNumber(cardNumber)
                            .accountNumber(bankAccount)
                            .settlementDate(parseDate(settlementDate))
                            .settlementTimeStamp(regTime)
                            .referenceNumber(tranId)
                            .settlementAmount(amount)
                            .subsidiary("KEN")
                            .currency("KES")
                            .partTranType(partTranType)
                            .transParticular(buildFeesTransParticular(
                                    regTime, customerName, entry, cardNumber, tranId, amount, performance))
                            .customerName(customerName)
                            .nationalId(nationalId)
                            .contractId(contractId)
                            .performance(performance)
                            .moduleType(moduleType)
                            .glMaintenance(glMaintenance)
                            .build();

                    batch.add(s);
                    c.inserted++;
                    flushIfFull(batch);

                } catch (Exception rowEx) {
                    log.error("Fees row {} error: {}", c.read, rowEx.getMessage(), rowEx);
                    c.skipped++;
                }
            }
        }
        log.info("Fees file done — fees read: {}, fees inserted: {}, fees skipped: {}",
                c.read - readBefore, c.inserted - insertedBefore, c.skipped - skippedBefore);
    }

    

    private CSVParser buildCsvParser(InputStream is) throws IOException {
        return CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setTrim(true)
                .setIgnoreEmptyLines(true)
                .build()
                .parse(new InputStreamReader(is, StandardCharsets.UTF_8));
    }


    /** Flush the batch to the DB every 1 000 records. */
    private void flushIfFull(List<Settlements> batch) {
        if (batch.size() == 1_000) {
            settlementsRepository.saveAll(batch);
            batch.clear();
            log.debug("Flushed 1000-record batch");
        }
    }

    
    private boolean isPaymentEntry(String entry) {
        if (entry == null || entry.trim().isEmpty()) return false;
        String e = entry.trim().toLowerCase();
        return e.equals("paymentcredit") || e.equals("paymentdebit");
    }

    
    private String buildCustomerName(String firstName, String middleName, String lastName) {
        return Arrays.stream(new String[]{firstName, middleName, lastName})
                .filter(s -> s != null && !s.trim().isEmpty())
                .map(String::trim)
                .reduce((a, b) -> a + " " + b)
                .orElse("");
    }

   
    /**
     * Build the movements file name, e.g.:
     * {@code Card Holder Transaction (movement) Details FBLK DD 05.05.26.csv}
     */
    private String buildMovementsFileName(FileConfig fileConfig, String settlementDate) {
        String baseName = (fileConfig.getFileName() != null && !fileConfig.getFileName().isEmpty())
                ? fileConfig.getFileName()
                : "Card Holder Transaction (movement) Details FBLK DD ";

        String extension = (fileConfig.getFileExtension() != null)
                ? fileConfig.getFileExtension()
                : ".csv";

        // If file should not contain a date, return immediately
        if (!Boolean.TRUE.equals(fileConfig.getFileHasDate())) {
            return baseName + extension;
        }

        String dateSuffix;
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd").parse(settlementDate);

            if (fileConfig.getFileDateFormat() != null) {
                dateSuffix = new SimpleDateFormat(fileConfig.getFileDateFormat()).format(d);
            } else {
                dateSuffix = new SimpleDateFormat("dd.MM.yy").format(d);
            }
        } catch (ParseException e) {
            throw new RuntimeException("Cannot format file date for: " + settlementDate, e);
        }

        return baseName + dateSuffix + extension;
    }


   private String buildFeesFileName(FileConfig fileConfig, String settlementDate) {
        String baseName = (fileConfig.getFileName() != null && !fileConfig.getFileName().isEmpty())
                ? fileConfig.getFileName()
                : "Credit Card Fees FBLK DD ";

        String extension = (fileConfig.getFileExtension() != null)
                ? fileConfig.getFileExtension()
                : ".csv";

        // If file should not contain a date, return immediately
        if (!Boolean.TRUE.equals(fileConfig.getFileHasDate())) {
            return baseName + extension;
        }

        String dateSuffix;
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd").parse(settlementDate);

            if (fileConfig.getFileDateFormat() != null) {
                dateSuffix = new SimpleDateFormat(fileConfig.getFileDateFormat()).format(d);
            } else {
                dateSuffix = new SimpleDateFormat("dd.MM.yy").format(d);
            }
        } catch (ParseException e) {
            throw new RuntimeException("Cannot format file date for: " + settlementDate, e);
        }

        return baseName + dateSuffix + extension;
    }

    /**
     * Parse an amount string that may be negative, quoted, or comma-formatted.
     * Always returns an absolute (positive) value, or {@code null} if blank / unparseable.
     *
     * <p>Examples: {@code "-1,300"} → {@code 1300}, {@code "780"} → {@code 780}.
     */
    private BigDecimal parseAmount(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            String cleaned = raw.trim().replace(",", "").replace("\"", "");
            if (cleaned.isEmpty()) return null;
            return new BigDecimal(cleaned).abs().multiply(AMOUNT_SCALE);
        } catch (NumberFormatException e) {
            log.warn("Cannot parse amount '{}': {}", raw, e.getMessage());
            return null;
        }
    }

    /** Parse a settlement date in {@code yyyy-MM-dd} format. */
    private Date parseDate(String dateStr) {
        try {
            return new SimpleDateFormat("yyyy-MM-dd").parse(dateStr);
        } catch (ParseException e) {
            throw new RuntimeException("Cannot parse date: " + dateStr, e);
        }
    }

    /** Ensure the path ends with {@code /}. */
    private String normaliseTrailingSlash(String path) {
        return (path != null && !path.endsWith("/")) ? path + "/" : path;
    }

    /** Safely retrieve a CSV column value; returns empty string if out of range. */
    private String safeGet(CSVRecord record, int index) {
        if (index < record.size()) {
            String val = record.get(index);
            return val == null ? "" : val.trim();
        }
        return "";
    }

    /** Human-readable transParticular for a movements row. */
    private String buildTransParticular(String regTime, String embName, String entry,
                                        String cardNumber, String reference,
                                        BigDecimal amount, String terminalRid) {
        return String.format("%s | %s | %s | %s | %s | Amt %s | TID %s",
                regTime, embName, entry, cardNumber, reference, amount.toPlainString(), terminalRid);
    }

    /** Human-readable transParticular for a fees row. */
    private String buildFeesTransParticular(String regTime, String customerName, String entry,
                                            String cardNumber, String tranId,
                                            BigDecimal amount, String performance) {
        return String.format("%s | %s | %s | %s | Ref %s | Amt %s | Perf %s",
                regTime, customerName, entry, cardNumber, tranId, amount.toPlainString(), performance);
    }

    /** Resolve the display name of the currently authenticated user. */
    private String getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .map(u -> u.getFirstName() + " " + u.getLastName())
                .orElse(email);
    }


    private int generateBatchNo() {
        return ThreadLocalRandom.current().nextInt(1000, 10000);
    }

    private String normalizeAccountNumber(String accountNo) {
        if (accountNo == null || accountNo.trim().isEmpty()) {
            return accountNo;
        }

        String cleaned = accountNo.trim().replaceAll("\\D", "");

        if (cleaned.length() > 12) {
            cleaned = cleaned.substring(cleaned.length() - 12);
        }

        return String.format("%12s", cleaned).replace(' ', '0');
    }

    
    private static class Counters {
        int read;
        int inserted;
        int skipped;
    }
}