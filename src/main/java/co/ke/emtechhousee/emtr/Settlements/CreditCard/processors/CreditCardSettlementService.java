package co.ke.emtechhousee.emtr.Settlements.CreditCard.processors;

import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.Settlements.shared.Interface.PostingFileGenerator;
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

import java.io.*;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.*;
import java.time.Instant;
import java.text.ParseException;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

/**
 * Settlement processor for FBLK Card Holder Transaction (movement) Details files.
 *
 * <p>Expected file location pattern:
 * <pre>
 *   {sourceLocation.localPath}/{folder}/Card Holder Transaction (movement) Details FBLK DD {dd.MM.yy}{fileExtension}
 * </pre>
 * where the folder itself is named after the processing date, e.g. {@code 05.05.2026-Afternoon}.
 *
 * <p>CSV column layout (0-based indices used throughout):
 * <pre>
 *  0  - Reff Number
 *  1  - CARDNO          (masked card number  e.g. 423932******0055)
 *  2  - AccountNumber   (customer account    e.g. 423932****5047 or CNTRxx****xxxx)
 *  3  - POSTDATE        (e.g. "May 5, 2026")
 *  4  - EMBNAME         (cardholder name)
 *  5  - NARRATION       (transaction category: Payment Credit, Interest, Charge, Purchase, …)
 *  6  - ENTRY           (sub-narration / entry type)
 *  7  - DEBITS
 *  8  - CREDITS
 *  9  - Control A/c
 * 10  - I044_REASON_CODE
 * 11  - ORIG_MSG_TYPE
 * 12  - CONTRA_ACCOUNTS
 * 13  - GL_ACCOUNT
 * 14  - REG TIME        (transaction timestamp)
 * 15  - Network
 * 16  - Reference       (payment reference / narration detail)
 * 17  - National ID
 * 18  - Account Number  (full account number)
 * 19  - MCC ID
 * 20  - Terminal Owner
 * 21  - Terminal RID    (terminal identifier)
 * 22  - cycle
 * 23  - Entry Mode
 * 24  - ECI
 * 25  - Contract ID
 * 26  - AUTHCODE
 * 27  - RRN
 * </pre>
 */
@Service("CREDIT CARDS")
@Slf4j
@RequiredArgsConstructor
public class CreditCardSettlementService implements SettlementProcessor {

    private static final int COL_REFF_NUMBER   = 0;
    private static final int COL_CARDNO        = 1;
    private static final int COL_ACCOUNT_NUM   = 2;
    private static final int COL_POST_DATE     = 3;
    private static final int COL_EMBNAME       = 4;
    private static final int COL_NARRATION     = 5;
    private static final int COL_ENTRY         = 6;
    private static final int COL_DEBITS        = 7;
    private static final int COL_CREDITS       = 8;
    private static final int COL_GL_ACCOUNT    = 13;
    private static final int COL_REG_TIME      = 14;
    private static final int COL_REFERENCE     = 16;
    private static final int COL_NATIONAL_ID   = 17;
    private static final int COL_ACCOUNT_FULL  = 18;
    private static final int COL_MCC_ID        = 19;
    private static final int COL_TERMINAL_OWNER = 20;
    private static final int COL_TERMINAL_RID  = 21;
    private static final int COL_CONTRACT_ID   = 25;
    private static final int COL_AUTHCODE      = 26;
    private static final int COL_RRN           = 27;

    /** Amount in the CSV is in the base currency unit (KES) – no divide-by-100 needed. */
    private static final BigDecimal AMOUNT_SCALE = BigDecimal.ONE;


    private final ReconMgtService reconMgtService;
    private final ReconMgtRepo reconMgtRepo;
    private final AuditTrailProvider audit;
    private final UserRepository userRepository;

    private final SettlementRepository settlementsRepository;
    private final ModuleTypeRepo moduleRepository;
    private final SourceLocationRepository sourceLocationRepository;
    private final FileConfigRepository fileConfigRepository;

    private String getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .map(u -> u.getFirstName() + " " + u.getLastName())
                .orElse(email);
    }

 
    /**
     * Process the FBLK Card Holder Transaction movement file for the given date.
     *
     * @param request contains {@code moduleTypeId} and {@code settlementDate} (yyyy-MM-dd)
     * @return a {@link SettlementProcessResponse} summarising the run
     */
    @Override
    public SettlementProcessResponse process(SettlementProcessRequest request) {

        Instant executionStartTime = Instant.now();
        int totalRead     = 0;
        int totalInserted = 0;
        int totalSkipped  = 0;

        List<Settlements> batch = new ArrayList<>();

        // ── 1. Resolve module & GL configuration 
        ModuleType moduleType = moduleRepository.findById(request.getModuleTypeId())
                .orElseThrow(() -> new RuntimeException("Invalid moduleTypeId: " + request.getModuleTypeId()));
        log.info("Found moduleType to be processed: {}", moduleType);

        GlMaintenance glMaintenance = moduleType.getGlMaintenances().stream()
                .findFirst()
                .orElseThrow(() -> new RuntimeException("GL Maintenance not found for moduleType: " + moduleType.getId()));
        log.info("Found GL Maintenance to be processed: {}", glMaintenance);

        Date processingDate = parseDate(request.getSettlementDate());

        // ── 2. Guard: block if COMPLETED or IN_PROGRESS 
        reconMgtRepo.findByModuleTypeAndReconDate(moduleType, processingDate).ifPresent(existing -> {
            if (ReconMgtStatus.COMPLETED.equals(existing.getStatus())) {
                audit.log("Credit Cards", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                        Map.of("moduleTypeId", request.getModuleTypeId(),
                               "date",         request.getSettlementDate(),
                               "module",        moduleType.getModuleName(),
                               "reason",        "Settlement already COMPLETED"),
                        "Credit card Settlement initiation blocked for " + request.getSettlementDate() + " – already COMPLETED");
                throw new ResourceValidationException(
                        "Credit card settlement for " + request.getSettlementDate() + " has already been completed. "
                        + "Rollback the settlement or contact the system admin if reprocessing is required.");
            }
            if (ReconMgtStatus.IN_PROGRESS.equals(existing.getStatus())) {
                audit.log("Credit card Card Movements", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                        Map.of("moduleTypeId", request.getModuleTypeId(),
                               "date",         request.getSettlementDate(),
                               "module",        moduleType.getModuleName(),
                               "reason",        "Settlement already IN_PROGRESS"),
                        "Credit card Settlement initiation blocked for " + request.getSettlementDate() + " – currently IN_PROGRESS");
                throw new ResourceValidationException(
                        "Credit card settlement for " + request.getSettlementDate() + " is currently in progress. "
                        + "Wait for it to complete or fail before re-initiating.");
            }
        });

        // ── 3. Mark IN_PROGRESS 
        reconMgtService.saveReconMgtDetails(moduleType, List.of(glMaintenance), processingDate,
                executionStartTime, executionStartTime, ModuleType.ProcessType.SETTLEMENT,
                ReconMgtStatus.IN_PROGRESS, null);
        audit.log("Credit Card Movements", AuditEventType.INITIATE, AuditEventStatus.IN_PROGRESS,
                Map.of("moduleTypeId", request.getModuleTypeId(),
                       "date",         request.getSettlementDate(),
                       "module",        moduleType.getModuleName()),
                "Credit Settlement initiated by " + getCurrentUser() + " for " + request.getSettlementDate());

        try {
            // ── 4. Resolve file path 
            FileConfig reconFileConfig = fileConfigRepository
                    .findByGlMaintenanceIdAndSourceType(glMaintenance.getId(), SourceType.SETTLEMENT)
                    .orElseThrow(() -> new RuntimeException("File config not found for GL Maintenance: " + glMaintenance.getId()));
            log.info("Found recon file config: {}", reconFileConfig);

            SourceLocation sourceLocation = sourceLocationRepository
                    .findByReconFileConfigId(reconFileConfig.getId())
                    .orElseThrow(() -> new RuntimeException("Source location not found for file config: " + reconFileConfig.getId()));
            log.info("Found source location: {}", sourceLocation);

            FileConfig fileConfig = sourceLocation.getReconFileConfig();

            /*
             * Build the full file path.
             *
             * The FBLK file sits inside a date-named sub-folder:
             *   {localPath}/{dd.MM.yyyy}-Afternoon/Card Holder Transaction (movement) Details FBLK DD {dd.MM.yy}{ext}
             *
             * The folder name and the date suffix in the file name both derive from the
             * settlement date supplied in the request.
             */
            String basePath    = normaliseTrailingSlash(sourceLocation.getLocalPath());
            String folderName  = buildFolderName(request.getSettlementDate());    // e.g. "05.05.2026-Afternoon"
            String fileName    = buildFileName(fileConfig, request.getSettlementDate()); // e.g. "Card Holder Transaction (movement) Details FBLK DD 05.05.26.csv"
            String fullPath    = basePath + folderName + "/" + fileName;

            log.info("Processing Movement file: {}", fullPath);

            File file = new File(fullPath);
            if (!file.exists()) {
                throw new RuntimeException("Movement file not found at: " + fullPath);
            }

            // ── 5. Parse CSV and build Settlement records 
            try (CSVParser csvParser = CSVFormat.DEFAULT
                    .builder()
                    .setHeader()
                    .setSkipHeaderRecord(true)
                    .setTrim(true)
                    .setIgnoreEmptyLines(true)
                    .build()
                    .parse(new FileReader(file))) {

                for (CSVRecord record : csvParser) {
                    totalRead++;

                    try {
                        // ── Minimum column count guard 
                        if (record.size() < 18) {
                            log.warn("Row {}: too few columns ({}), skipping", totalRead, record.size());
                            totalSkipped++;
                            continue;
                        }

                        // ── Extract raw fields 
                        String reffNumber   = cleanReffNumber(safeGet(record, COL_REFF_NUMBER)); // strip leading apostrophe
                        String cardNumber   = safeGet(record, COL_CARDNO);
                        String accountNum   = safeGet(record, COL_ACCOUNT_NUM);
                        String embName      = safeGet(record, COL_EMBNAME);
                        String narration    = safeGet(record, COL_NARRATION);
                        String entry        = safeGet(record, COL_ENTRY);
                        String debitsStr    = safeGet(record, COL_DEBITS);
                        String creditsStr   = safeGet(record, COL_CREDITS);
                        String glAccount    = safeGet(record, COL_GL_ACCOUNT);
                        String regTime      = safeGet(record, COL_REG_TIME);
                        String reference    = safeGet(record, COL_REFERENCE);
                        String nationalId   = safeGet(record, COL_NATIONAL_ID);
                        String accountFull  = safeGet(record, COL_ACCOUNT_FULL);
                        String mccId        = safeGet(record, COL_MCC_ID);
                        String termOwner    = safeGet(record, COL_TERMINAL_OWNER);
                        String terminalRid  = safeGet(record, COL_TERMINAL_RID);
                        String contractId   = safeGet(record, COL_CONTRACT_ID);
                        String authCode     = safeGet(record, COL_AUTHCODE);
                        String rrn          = safeGet(record, COL_RRN);

                        // ── Filter: only process rows where entry is a fee,
                        //    PaymentCredit, or PaymentDebit 
                        if (!isIncludedEntry(entry)) {
                            log.debug("Row {}: entry '{}' not in scope, skipping", totalRead, entry);
                            totalSkipped++;
                            continue;
                        }

                        // ── Determine settlement amount & DR/CR 
                        // If Credits column has a non-zero value  → Credit (C)
                        // If Debits  column has a non-zero value  → Debit  (D)
                        BigDecimal credits = parseAmount(creditsStr);
                        BigDecimal debits  = parseAmount(debitsStr);

                        BigDecimal amount;
                        String partTranType;

                        boolean hasCredit = credits != null && credits.compareTo(BigDecimal.ZERO) != 0;
                        boolean hasDebit  = debits  != null && debits.compareTo(BigDecimal.ZERO)  != 0;

                        if (hasCredit) {
                            amount       = credits;
                            partTranType = "C";
                        } else if (hasDebit) {
                            amount       = debits.abs();
                            partTranType = "D";
                        } else {
                            log.debug("Row {}: both debit and credit are zero, skipping", totalRead);
                            totalSkipped++;
                            continue;
                        }

                        // ── Reference: take as-is from the Reference column 
                        String effectiveReference = (reference != null && !reference.isEmpty())
                                ? reference.trim().split("\\s+")[0]
                                : "";
                        
                        String transParticular = buildTransParticular(
                                regTime, embName, entry, cardNumber, effectiveReference, amount, terminalRid);

                        // ── Settlement date 
                        Date settlementDate = parseDate(request.getSettlementDate());

                        // ── Assemble entity 
                        Settlements settlement = Settlements.builder()
                                .transactionType(entry)
                                .cardNumber(cardNumber)
                                .accountNumber(accountFull)
                                .settlementDate(settlementDate)
                                .settlementTimeStamp(regTime)
                                .referenceNumber(effectiveReference)
                                .settlementAmount(amount)
                                .subsidiary("KEN")
                                .currency("KES")
                                .partTranType(partTranType)
                                .transParticular(transParticular)
                                .terminalNumber(terminalRid)
                                .customerName(embName)
                                .contractId(contractId)
                                .moduleType(moduleType)
                                .glMaintenance(glMaintenance)
                                .build();

                        batch.add(settlement);
                        totalInserted++;

                        // ── Flush batch every 1 000 records
                        if (batch.size() == 1000) {
                            settlementsRepository.saveAll(batch);
                            batch.clear();
                            log.debug("Flushed 1000-record batch; totalInserted so far: {}", totalInserted);
                        }

                    } catch (Exception rowEx) {
                        log.error("Error processing row {}: {}", totalRead, rowEx.getMessage(), rowEx);
                        totalSkipped++;
                    }
                }

                // ── Flush remaining records 
                if (!batch.isEmpty()) {
                    settlementsRepository.saveAll(batch);
                    batch.clear();
                }
            }

            //  6. Mark COMPLETED 
            reconMgtService.saveReconMgtDetails(moduleType, List.of(glMaintenance), processingDate,
                    executionStartTime, Instant.now(), ModuleType.ProcessType.SETTLEMENT,
                    ReconMgtStatus.COMPLETED, null);
            audit.log("Credit Card Movements", AuditEventType.COMPLETE, AuditEventStatus.SUCCESS,
                    Map.of("moduleTypeId", request.getModuleTypeId(),
                           "date",         request.getSettlementDate(),
                           "module",        moduleType.getModuleName()),
                    "Credit Settlement completed by " + getCurrentUser() + " for " + request.getSettlementDate());

            return SettlementProcessResponse.builder()
                    .status("SUCCESS")
                    .message("Credit Card Movement Settlement processed successfully")
                    .resolvedFilePath(fullPath)
                    .totalLinesRead(totalRead)
                    .totalInserted(totalInserted)
                    .totalSkipped(totalSkipped)
                    .build();

        } catch (Exception ex) {
            log.error("Credit Settlement FAILED for moduleTypeId={}, date={}: {}",
                    request.getModuleTypeId(), request.getSettlementDate(), ex.getMessage(), ex);

            audit.log("Credit Card Movements", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                    Map.of("moduleTypeId", request.getModuleTypeId(),
                           "date",         request.getSettlementDate(),
                           "module",        moduleType.getModuleName(),
                           "error",         String.valueOf(ex.getMessage())),
                    "Credit Settlement FAILED for " + request.getSettlementDate() + ": " + ex.getMessage());

            //  Mark FAILED (best effort – must not throw)
            try {
                reconMgtService.saveReconMgtDetails(moduleType, List.of(glMaintenance), processingDate,
                        executionStartTime, Instant.now(), ModuleType.ProcessType.SETTLEMENT,
                        ReconMgtStatus.FAILED, null);
            } catch (Exception statusEx) {
                log.error("Could not persist FAILED status for moduleTypeId={}, date={}: {}",
                        request.getModuleTypeId(), request.getSettlementDate(), statusEx.getMessage(), statusEx);
            }

            return SettlementProcessResponse.builder()
                    .status("FAILED")
                    .message(ex.getMessage())
                    .totalLinesRead(totalRead)
                    .totalInserted(totalInserted)
                    .totalSkipped(totalSkipped)
                    .build();
        }
    }

    // ================================================================== //
    //  PRIVATE HELPERS                                                    //
    // ================================================================== //

    /**
     * Build the date-named sub-folder, e.g. {@code 05.05.2026-Afternoon}.
     * The suffix {@code -Afternoon} is fixed per the file-naming convention observed.
     * Adjust if morning / evening batches use different suffixes.
     */
    private String buildFolderName(String settlementDate) {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd").parse(settlementDate);
            String ddMMyyyy = new SimpleDateFormat("dd.MM.yyyy").format(d);
            return ddMMyyyy + "-Afternoon";
        } catch (ParseException e) {
            throw new RuntimeException("Cannot build folder name from date: " + settlementDate, e);
        }
    }

    /**
     * Build the file name according to the FBLK naming convention.
     * Base name is always {@code "Card Holder Transaction (movement) Details FBLK DD "}.
     * If the {@link FileConfig} has a date suffix configured it is appended;
     * otherwise the date is formatted as {@code dd.MM.yy} (two-digit year) as seen in the sample.
     *
     * <p>Example output: {@code Card Holder Transaction (movement) Details FBLK DD 05.05.26.csv}
     */
    private String buildFileName(FileConfig fileConfig, String settlementDate) {
        String baseName = (fileConfig.getFileName() != null && !fileConfig.getFileName().isEmpty())
                ? fileConfig.getFileName()
                : "Card Holder Transaction (movement) Details FBLK DD ";

        String dateSuffix;
        if (Boolean.TRUE.equals(fileConfig.getFileHasDate()) && fileConfig.getFileDateFormat() != null) {
            try {
                Date d = new SimpleDateFormat("yyyy-MM-dd").parse(settlementDate);
                dateSuffix = new SimpleDateFormat(fileConfig.getFileDateFormat()).format(d);
            } catch (ParseException e) {
                throw new RuntimeException("Cannot format file date for: " + settlementDate, e);
            }
        } else {
            // Default two-digit year format observed in the actual file name
            try {
                Date d = new SimpleDateFormat("yyyy-MM-dd").parse(settlementDate);
                dateSuffix = new SimpleDateFormat("dd.MM.yy").format(d);
            } catch (ParseException e) {
                throw new RuntimeException("Cannot format default file date for: " + settlementDate, e);
            }
        }

        String extension = (fileConfig.getFileExtension() != null) ? fileConfig.getFileExtension() : ".csv";
        return baseName + dateSuffix + extension;
    }

    /**
     * Returns true if the row's ENTRY value is in scope for posting:
     * <ul>
     *   <li>Any entry whose text contains "fee" (case-insensitive) — e.g. Interest Fees, Insurance Fees FBLK, Excise Fees, etc.</li>
     *   <li>{@code PaymentCredit}</li>
     *   <li>{@code PaymentDebit}</li>
     * </ul>
     */
    private boolean isIncludedEntry(String entry) {
        if (entry == null || entry.trim().isEmpty()) return false;
        String e = entry.trim().toLowerCase();
        return e.contains("fee")
                || e.equals("paymentcredit")
                || e.equals("paymentdebit");
    }

    /**
     * Parse an amount string that may contain commas and leading/trailing whitespace.
     * Returns {@code null} if blank or unparseable.
     */
    private BigDecimal parseAmount(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            String cleaned = raw.trim().replace(",", "").replace("\"", "");
            if (cleaned.isEmpty()) return null;
            BigDecimal value = new BigDecimal(cleaned);
            return value.abs().multiply(AMOUNT_SCALE);
        } catch (NumberFormatException e) {
            log.warn("Cannot parse amount '{}': {}", raw, e.getMessage());
            return null;
        }
    }

    /**
     * Parse a settlement date in {@code yyyy-MM-dd} format.
     */
    private Date parseDate(String dateStr) {
        try {
            return new SimpleDateFormat("yyyy-MM-dd").parse(dateStr);
        } catch (ParseException e) {
            throw new RuntimeException("Cannot parse date: " + dateStr, e);
        }
    }

    /**
     * The CSV prepends an apostrophe to the reference number to prevent Excel
     * from converting it to scientific notation.  Strip it here.
     */
    private String cleanReffNumber(String raw) {
        if (raw == null) return null;
        return raw.startsWith("'") ? raw.substring(1) : raw;
    }

    /** Safely retrieve a column value; returns empty string if out of range. */
    private String safeGet(CSVRecord record, int index) {
        if (index < record.size()) {
            String val = record.get(index);
            return val == null ? "" : val.trim();
        }
        return "";
    }

    /** Build the human-readable transaction particular stored on each settlement. */
    private String buildTransParticular(String regTime, String embName, String entry,
                                        String cardNumber, String reference,
                                        BigDecimal amount, String terminalRid) {
        return String.format("%s | %s | %s | %s | %s | Amt %s | TID %s",
                regTime, embName, entry, cardNumber, reference, amount.toPlainString(), terminalRid);
    }

    /** Ensure the path ends with a {@code /}. */
    private String normaliseTrailingSlash(String path) {
        return (path != null && !path.endsWith("/")) ? path + "/" : path;
    }

   
}
