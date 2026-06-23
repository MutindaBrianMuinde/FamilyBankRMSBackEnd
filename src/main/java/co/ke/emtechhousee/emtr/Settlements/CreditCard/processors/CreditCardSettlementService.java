package co.ke.emtechhousee.emtr.Settlements.CreditCard.processors;

import co.ke.emtechhousee.emtr.Settlements.kra.KraService;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.Settlements.shared.Interface.SettlementProcessor;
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
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import org.springframework.security.core.context.SecurityContextHolder;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.*;
import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.time.Instant;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

/**
 * Settlement processor for FBLK Credit Card files.
 *
 * <p>Reads TWO files from the same date folder:
 * <ol>
 *   <li><b>Movements file</b> – Card Holder Transaction (movement) Details FBLK DD {dd.MM.yy}{ext}
 *       <br>Processes rows where ENTRY is {@code PaymentCredit} or {@code PaymentDebit} only.</li>
 *   <li><b>Fees file</b> – {@code Credit Card Fees .csv}
 *       <br>Processes every row that has a non-zero DEBIT or CREDIT value.</li>
 * </ol>
 *
 * <p>Both files write into the same {@code settlements} table under a single
 * {@code ReconMgt} lifecycle (IN_PROGRESS → COMPLETED / FAILED).
 *
 * ────────────────────────────────────────────────────────────────────
 *  MOVEMENTS file – column layout (0-based)
 * ────────────────────────────────────────────────────────────────────
 *  0  Reff Number
 *  1  CARDNO
 *  2  AccountNumber
 *  3  POSTDATE
 *  4  EMBNAME
 *  5  NARRATION
 *  6  ENTRY
 *  7  DEBITS
 *  8  CREDITS
 *  9  Control A/c
 * 10  I044_REASON_CODE
 * 11  ORIG_MSG_TYPE
 * 12  CONTRA_ACCOUNTS
 * 13  GL_ACCOUNT
 * 14  REG TIME
 * 15  Network
 * 16  Reference
 * 17  National ID
 * 18  Account Number (full)
 * 19  MCC ID
 * 20  Terminal Owner
 * 21  Terminal RID
 * 22  cycle
 * 23  Entry Mode
 * 24  ECI
 * 25  Contract ID
 * 26  AUTHCODE
 * 27  RRN
 *
 * ────────────────────────────────────────────────────────────────────
 *  FEES file – column layout (0-based)
 * ────────────────────────────────────────────────────────────────────
 *  0  Tran ID          → referenceNumber
 *  1  POSTDATE
 *  2  ENTRY            → transactionType
 *  3  CARDNO           → cardNumber
 *  4  Bank Account Number → accountNumber
 *  5  DEBIT            (negative values; abs() used)
 *  6  CREDIT
 *  7  TITLE            (ignored)
 *  8  FIRST NAME       ─┐
 *  9  MIDDLE NAME       ├─ joined → customerName
 * 10  LAST NAME        ─┘
 * 11  STATUS           (ignored)
 * 12  REG TIME         → settlementTimeStamp
 * 13  National ID      (ignored)
 * 14  Days In Arrears  (ignored)
 * 15  Performance      → performance
 * 16  c_id             → contractId
 */
@Service("CREDIT CARDS")
@Slf4j
@RequiredArgsConstructor
public class CreditCardSettlementService implements SettlementProcessor {

    // ── Movements file column indices ────────────────────────────────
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

        // Shared mutable counters — aggregated across both files
        Counters c = new Counters();
        List<Settlements> batch = new ArrayList<>();

        String movementsPath = null;
        String feesPath = null;

        try {
            FileConfig reconFileConfig = fileConfigRepository
                    .findByGlMaintenanceIdAndFileType(glMaintenance.getId(), FileType.SETTLEMENT)
                    .orElseThrow(() -> new RuntimeException(
                            "Movements File config not found for GL Maintenance: " + glMaintenance.getId()));

            FileConfig feeFileConfig = fileConfigRepository
                    .findByGlMaintenanceIdAndFileType(glMaintenance.getId(), FileType.CHARGES)
                    .orElseThrow(() -> new RuntimeException(
                            "Fees File config not found for GL Maintenance: " + glMaintenance.getId()));
        

            SourceLocation sourceLocation = sourceLocationRepository
                    .findByReconFileConfigId(reconFileConfig.getId())
                    .orElseThrow(() -> new RuntimeException(
                            "Movement Source location not found for file config: " + reconFileConfig.getId()));

            SourceLocation feeSourceLocation = sourceLocationRepository
                    .findByReconFileConfigId(feeFileConfig.getId())
                    .orElseThrow(() -> new RuntimeException(
                            "Fee Source location not found for file config: " + feeFileConfig.getId()));        

            FileConfig movementFileConfig = sourceLocation.getReconFileConfig();
            FileConfig feeMovementFileConfig = feeSourceLocation.getReconFileConfig();



            String basePath   = normaliseTrailingSlash(sourceLocation.getLocalPath());
            String folderName = buildFolderName(request.getSettlementDate());
            String folderPath = basePath + folderName + "/";

            movementsPath = folderPath + buildMovementsFileName(movementFileConfig, request.getSettlementDate());
            feesPath = folderPath + buildFeesFileName(feeMovementFileConfig, request.getSettlementDate());

            log.info("Movements file : {}", movementsPath);
            log.info("Fees file      : {}", feesPath);

            parseMovementsFile(movementsPath, moduleType, glMaintenance,
                    request.getSettlementDate(), batch, c);

            parseFeesFile(feesPath, moduleType, glMaintenance,
                    request.getSettlementDate(), batch, c);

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
                    .resolvedFilePath(movementsPath)
                    .totalLinesRead(c.read)
                    .totalInserted(c.inserted)
                    .totalSkipped(c.skipped)
                    .build();

        } catch (Exception ex) {
            log.error("Credit settlement FAILED for moduleTypeId={}, date={}: {}",
                    request.getModuleTypeId(), request.getSettlementDate(), ex.getMessage(), ex);

            audit.log("Credit Card Movements", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                    Map.of("moduleTypeId", request.getModuleTypeId(),
                           "date",         request.getSettlementDate(),
                           "module",        moduleType.getModuleName(),
                           "error",         String.valueOf(ex.getMessage())),
                    "Credit settlement FAILED for " + request.getSettlementDate() + ": " + ex.getMessage());

            try {
                reconMgtService.saveReconMgtDetails(moduleType, List.of(glMaintenance), processingDate,
                        executionStartTime, Instant.now(), ModuleType.ProcessType.SETTLEMENT,
                        ReconMgtStatus.FAILED, null);
            } catch (Exception statusEx) {
                log.error("Could not persist FAILED status: {}", statusEx.getMessage(), statusEx);
            }

            return SettlementProcessResponse.builder()
                    .status("FAILED")
                    .message(ex.getMessage())
                    .totalLinesRead(c.read)
                    .totalInserted(c.inserted)
                    .totalSkipped(c.skipped)
                    .build();
        }
    }

    private void parseMovementsFile(String path,
                                    ModuleType moduleType,
                                    GlMaintenance glMaintenance,
                                    String settlementDate,
                                    List<Settlements> batch,
                                    Counters c) throws IOException {

        File file = new File(path);
        if (!file.exists()) {
            throw new RuntimeException("Movements file not found at: " + path);
        }

        try (CSVParser csv = buildCsvParser(file)) {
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
                    String effectiveRef = reference.isEmpty()
                            ? "" : reference.trim().split("\\s+")[0];

                    String cardNumber  = safeGet(record, MOV_CARDNO);
                    String embName     = safeGet(record, MOV_EMBNAME);
                    String regTime     = safeGet(record, MOV_REG_TIME);
                    String terminalRid = safeGet(record, MOV_TERMINAL_RID);
                    String accountFull = normalizeAccountNumber(safeGet(record, MOV_ACCOUNT_FULL));
                    String contractId  = safeGet(record, MOV_CONTRACT_ID);

                    Settlements s = Settlements.builder()
                            .transactionType(entry)
                            .cardNumber(cardNumber)
                            .accountNumber(accountFull)
                            .settlementDate(parseDate(settlementDate))
                            .settlementTimeStamp(regTime)
                            .referenceNumber(effectiveRef)
                            .settlementAmount(amount)
                            .subsidiary("KEN")
                            .currency("KES")
                            .partTranType(partTranType)
                            .transParticular(buildTransParticular(
                                    regTime, embName, entry, cardNumber, effectiveRef, amount, terminalRid))
                            .terminalNumber(terminalRid)
                            .customerName(embName)
                            .contractId(contractId)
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

    
    private void parseFeesFile(String path,
                                ModuleType moduleType,
                                GlMaintenance glMaintenance,
                                String settlementDate,
                                List<Settlements> batch,
                                Counters c) throws IOException {

        File file = new File(path);
        if (!file.exists()) {
            log.warn("Fees file not found at: {} — skipping fees processing", path);
            return;
        }

        int readBefore     = c.read;
        int insertedBefore = c.inserted;
        int skippedBefore  = c.skipped;

        try (CSVParser csv = buildCsvParser(file)) {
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

    
    private CSVParser buildCsvParser(File file) throws IOException {
        return CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setTrim(true)
                .setIgnoreEmptyLines(true)
                .build()
                .parse(new FileReader(file));
    }

    /** Flush the batch to the DB every 1 000 records. */
    private void flushIfFull(List<Settlements> batch) {
        if (batch.size() == 1_000) {
            settlementsRepository.saveAll(batch);
            batch.clear();
            log.debug("Flushed 1 000-record batch");
        }
    }

    
    private boolean isPaymentEntry(String entry) {
        if (entry == null || entry.trim().isEmpty()) return false;
        String e = entry.trim().toLowerCase();
        return e.equals("paymentcredit") || e.equals("paymentdebit");
    }

    /**
     * Builds the customer name by joining FIRST NAME, MIDDLE NAME, and LAST NAME,
     * skipping blank parts so double-spaces never appear.
     *
     * <p>Examples:
     * <pre>
     *   "DAVID", "MUMO", "LAI"       → "DAVID MUMO LAI"
     *   "NICKSON", "",   "KIPNGETICH" → "NICKSON KIPNGETICH"
     *   "LEWIS",  null,  "MUTHOMI"    → "LEWIS MUTHOMI"
     * </pre>
     */
    private String buildCustomerName(String firstName, String middleName, String lastName) {
        return Arrays.stream(new String[]{firstName, middleName, lastName})
                .filter(s -> s != null && !s.trim().isEmpty())
                .map(String::trim)
                .reduce((a, b) -> a + " " + b)
                .orElse("");
    }

    /**
     * Build the date-named sub-folder, e.g. {@code 05.05.2026-Afternoon}.
     */
    private String buildFolderName(String settlementDate) {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd").parse(settlementDate);
            return new SimpleDateFormat("dd.MM.yyyy").format(d) + "-Afternoon";
        } catch (ParseException e) {
            throw new RuntimeException("Cannot build folder name from date: " + settlementDate, e);
        }
    }

    /**
     * Build the movements file name, e.g.:
     * {@code Card Holder Transaction (movement) Details FBLK DD 05.05.26.csv}
     */
    private String buildMovementsFileName(FileConfig fileConfig, String settlementDate) {
        String baseName = (fileConfig.getFileName() != null && !fileConfig.getFileName().isEmpty())
                ? fileConfig.getFileName()
                : "Card Holder Transaction (movement) Details FBLK DD ";

        String dateSuffix;
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd").parse(settlementDate);
            if (Boolean.TRUE.equals(fileConfig.getFileHasDate()) && fileConfig.getFileDateFormat() != null) {
                dateSuffix = new SimpleDateFormat(fileConfig.getFileDateFormat()).format(d);
            } else {
                dateSuffix = new SimpleDateFormat("dd.MM.yy").format(d);
            }
        } catch (ParseException e) {
            throw new RuntimeException("Cannot format file date for: " + settlementDate, e);
        }

        String extension = (fileConfig.getFileExtension() != null) ? fileConfig.getFileExtension() : ".csv";
        return baseName + dateSuffix + extension;
    }


    private String buildFeesFileName(FileConfig fileConfig, String settlementDate) {
        String baseName = (fileConfig.getFileName() != null && !fileConfig.getFileName().isEmpty())
                ? fileConfig.getFileName()
                : "Credit Card Fees FBLK DD ";

        String dateSuffix;
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd").parse(settlementDate);
            if (Boolean.TRUE.equals(fileConfig.getFileHasDate()) && fileConfig.getFileDateFormat() != null) {
                dateSuffix = new SimpleDateFormat(fileConfig.getFileDateFormat()).format(d);
            } else {
                dateSuffix = new SimpleDateFormat("dd.MM.yy").format(d);
            }
        } catch (ParseException e) {
            throw new RuntimeException("Cannot format file date for: " + settlementDate, e);
        }

        String extension = (fileConfig.getFileExtension() != null) ? fileConfig.getFileExtension() : ".csv";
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