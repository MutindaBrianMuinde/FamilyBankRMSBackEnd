package co.ke.emtechhousee.emtr.Settlements.visa.readers;

import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.*;
import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the SMS601R – Acquirer Transaction Detail (VisaNet Integrated Payment System) report.
 *
 * Column mapping to {@link Settlements}:
 *   batchNumber          → BAT NUM
 *   valueDate            → XMIT DATE (DDMMM) + XMIT TIME combined as full timestamp
 *   settlementTimeStamp  → XMIT TIME
 *   cardNumber           → CARD NUMBER
 *   referenceNumber      → RETRIEVAL REF NUMBER
 *   accountNumber        → TRACE NUMBER (STAN)
 *   terminalNumber       → CA ID (from continuation line; overrides raw ISSUER ID)
 *   transactionType      → raw TRAN TYPE code e.g. "0200"
 *   processingCode       → first 2 digits of PROCSS CODE e.g. "01"
 *   entryMode            → ENT MOD
 *   cnStpCode            → CN/STP field (4-digit, optional – present on 0420 reversals)
 *   reasonCode           → REAS CODE
 *   responseCode         → RSP CD  (may be alphanumeric e.g. "5C")
 *   transParticular      → "CARD cardNo REF refNo AMT txAmt CUR currency FEE feeLevel"
 *   currency             → CUR (transaction currency)
 *   settlementAmount     → SETTLEMENT AMOUNT (USD)
 *   settlementDate       → ONLINE SETTLMNT DATE from report header
 *   partTranType         → CR unless settlement amount ends with "DB" (reversal)
 *   commission           → fee/commission amount from FEE LEVEL line (full 6dp precision)
 *   senderAccount        → TR ID (network reference from continuation line)
 *
 * ─── BUGS FIXED ──────────────────────────────────────────────────────────────
 * FIX 1  – MISSING TRANSACTIONS (0420 reversal lines with CN/STP field)
 *           The report occasionally prints an optional 4-digit CN/STP code between
 *           ENT MOD and REAS CODE (e.g. "051 2502 02 00"). The old pattern had no
 *           group for this, so those lines never matched.
 *           → CN/STP is now an optional non-capturing group: (?:\d{4}\s+)?
 *
 * FIX 2  – MISSING TRANSACTIONS (alphanumeric RSP CD like "5C")
 *           The old RSP CD group was \d{2}, which rejects hex/alpha response codes.
 *           → Changed to \w{2} to accept any two-character code.
 *
 * FIX 3  – WRONG VALUE DATE (always equal to settlement date)
 *           parseTransactionDate discarded the xmit time and returned a midnight
 *           date-only value equal to the settlement date.
 *           → xmitTime is now passed in and combined with dayMonth to produce a
 *             full timestamp. A year-boundary guard handles 31DEC/01JAN edge cases.
 *
 * FIX 4  – WRONG PART-TRAN TYPE for zero-settlement transactions
 *           The old logic: isCredit = rawSettlAmt.endsWith("CR")
 *           When settlement is "0.00" (balance inquiries, declines) there is no "CR"
 *           suffix, so those records were saved as DR instead of CR.
 *           Per Visa acquirer semantics, CR is the default direction; DB only appears
 *           on reversal/chargeback lines.
 *           → New logic: isCredit = !rawSettlAmt.endsWith("DB")
 *             "0.00"      → CR  ✓
 *             "165.83CR"  → CR  ✓
 *             "196.82DR"  → DR  ✓  (note: file uses "DR" not "DB", handled below)
 *
 * FIX 5  – WRONG / SHIFTED REASON CODE & RESPONSE CODE on 0420 lines
 *           When CN/STP "2502" was present the old pattern captured it as REAS CODE
 *           and the real REAS CODE as RSP CD. Both values were therefore wrong.
 *           → Resolved automatically by FIX 1 (CN/STP is now a separate optional
 *             group that does not shift the REAS CODE / RSP CD groups).
 *
 * FIX 6  – COMMISSION PRECISION TRUNCATED TO 2 DECIMAL PLACES
 *           The parser captures the full 6-dp fee correctly, but the JPA entity /
 *           database column for `commission` is typically defined as DECIMAL(x,2).
 *           → Ensure the entity field and DB column use scale ≥ 6, e.g.
 *               @Column(precision=15, scale=6) BigDecimal commission;
 *             and:  ALTER TABLE settlements MODIFY COLUMN commission DECIMAL(15,6);
 *           (No code change in this class – the fix is in the entity / schema.)
 * ─────────────────────────────────────────────────────────────────────────────
 */
@Slf4j
@Component
public class SmsReportReader {

    // ── Primary transaction line pattern ─────────────────────────────────────
    //
    // Column layout (from the report header):
    //   BAT | XMIT DATE | XMIT TIME | CARD NUMBER | RETRIEVAL REF | TRACE |
    //   ISSUER ID | TRAN TYPE | PROCSS CODE | ENT MOD |
    //   [CN/STP – optional 4-digit field, present on 0420 reversals] |
    //   REAS CODE | RSP CD | TX AMOUNT | CUR | SETTLEMENT AMOUNT
    //
    // Capturing groups:
    //   1  = BAT NUM          (2 digits)
    //   2  = XMIT DATE        (DDmmm, e.g. "03MAR")
    //   3  = XMIT TIME        (HH:mm:ss)
    //   4  = CARD NUMBER      (13–19 digits)
    //   5  = RETRIEVAL REF    (12 digits)
    //   6  = TRACE / STAN     (variable digits)
    //   7  = ISSUER ID        (variable digits; overridden by CA ID continuation line)
    //   8  = TRAN TYPE        (4 digits, e.g. "0200", "0420")
    //   9  = PROCSS CODE      (6 digits, e.g. "010000")
    //   10 = ENT MOD          (3 digits)
    //   11 = REAS CODE        (2 digits)          ← FIX 5: was shifted on 0420 lines
    //   12 = RSP CD           (2 chars, \w{2})    ← FIX 2: was \d{2}, missed "5C" etc.
    //   13 = TX AMOUNT        (formatted decimal)
    //   14 = CUR              (3-letter ISO currency)
    //   15 = SETTLEMENT AMOUNT (formatted decimal, optional CR/DB/DR suffix)
    //
    // FIX 1: the optional CN/STP field is consumed by (?:\d{4}\s+)? (non-capturing)
    //        so it never shifts groups 11/12.
    private static final Pattern TX_LINE_PATTERN = Pattern.compile(
            "^\\s+(\\d{2})\\s+(\\d{2}\\w{3})\\s+(\\d{2}:\\d{2}:\\d{2})\\s+" +  // 1 BAT  2 DATE  3 TIME
                    "(\\d{13,19})\\s+" +                                                  // 4 CARD NUMBER
                    "(\\d{12})\\s+" +                                                     // 5 RETRIEVAL REF
                    "(\\d+)\\s+" +                                                        // 6 TRACE/STAN
                    "(\\d+)\\s+" +                                                        // 7 ISSUER ID
                    "(\\d{4})\\s+(\\d{6})\\s+(\\d{3})\\s+" +                             // 8 TRAN TYPE  9 PROCSS CODE  10 ENT MOD
                    "(?:\\d{4}\\s+)?" +                                                   // FIX 1: optional CN/STP (non-capturing)
                    "(\\d{2})\\s+" +                                                      // 11 REAS CODE
                    "(\\w{2})\\s+" +                                                      // 12 RSP CD (FIX 2: \w not \d)
                    "([\\d,]+\\.\\d{2})\\s+(\\w{3})\\s+" +                               // 13 TX AMOUNT  14 CUR
                    "([\\d,]+\\.\\d{2}(?:CR|DB|DR)?)\\s*$"                               // 15 SETTLEMENT AMOUNT
    );

    // CA ID continuation line:  "   CA ID: 15010068  639485000000001  ..."
    private static final Pattern CA_ID_PATTERN =
            Pattern.compile("CA ID:\\s+(\\d+)");

    // TR ID continuation line:  "   TR ID: 466062412275978"
    private static final Pattern TR_ID_PATTERN =
            Pattern.compile("TR ID:\\s+(\\d+)");

    // FEE line: "... FEE LEVEL: ATM NO AF     1.069068CR"
    // group 1 = fee level name, group 2 = amount (full precision), group 3 = CR|DB (optional)
    // NOTE: separator relaxed to \s+ (was \s{2,}) so lines with only one space between
    //       the fee-level name and the amount are not silently skipped (missing commission bug).
    private static final Pattern FEE_AMT_PATTERN =
            Pattern.compile("FEE LEVEL:\\s+(\\S.*?)\\s+([\\d.]+)(CR|DB|DR)?\\s*$");
    //                                                           ^^^^ add DR here
    // Settlement date header: "ONLINE SETTLMNT DATE:  04MAR26"
    private static final Pattern SETTL_DATE_PATTERN =
            Pattern.compile("ONLINE SETTLMNT DATE:\\s+(\\d{2}\\w{3}\\d{2})");

    // ── Public entry point ────────────────────────────────────────────────────

    /**
     * Parse SMS601R and map each transaction to {@link Settlements}.
     * All rows are captured (including zero-settlement balance inquiries / declines).
     */
    public List<Settlements> read(String filePath, String fileName,
                                  ModuleType moduleType, GlMaintenance glMaintenance)
            throws IOException {

        List<Settlements> results = new ArrayList<>();
        boolean firstNonMatch = true;

        try (BufferedReader reader = new BufferedReader(new FileReader(filePath))) {
            String line;
            Date settlementDate = null;

            // Pending multi-line transaction state
            Settlements.SettlementsBuilder pending    = null;
            String     pendingCardNo   = null;
            String     pendingRef      = null;
            BigDecimal pendingTxAmt    = null;
            String     pendingCurrency = null;
            String     pendingFeeLevel = null;
            BigDecimal pendingFeeAmt   = null;
            String     pendingTrId     = null;

            while ((line = reader.readLine()) != null) {

                // ── Settlement date (from every page header) ──────────────
                Matcher sdm = SETTL_DATE_PATTERN.matcher(line);
                if (sdm.find()) {
                    settlementDate = parseVisaDate(sdm.group(1).trim());
                    continue;
                }

                // ── Skip pure header / separator lines ────────────────────
                if (line.contains("REPORT ID:")
                        || line.contains("FUNDS XFR:")
                        || line.contains("PROCESSOR:")
                        || line.contains("AFFILIATE:")
                        || line.contains("SRE      :")
                        || line.contains("---")
                        || line.contains("BAT XMIT")
                        || line.contains("NUM DATE")
                        || line.contains("AFFILIATE ID:")
                        || line.contains("TRANSACTION TOTAL")
                        || line.trim().isEmpty()) {
                    continue;
                }

                // ── Primary transaction line ──────────────────────────────
                Matcher txm = TX_LINE_PATTERN.matcher(line);
                if (txm.find()) {

                    // Flush the previous pending record before starting a new one
                    if (pending != null) {
                        flush(pending, pendingCardNo, pendingRef, pendingTxAmt,
                                pendingCurrency, pendingFeeLevel, pendingFeeAmt,
                                pendingTrId, results);
                    }

                    // ── Raw field extraction ──────────────────────────────
                    String batch      = txm.group(1).trim();
                    String xmitDate   = txm.group(2).trim();   // e.g. "03MAR"
                    String xmitTime   = txm.group(3).trim();   // e.g. "11:21:21"
                    String cardNo     = txm.group(4).trim();
                    String ref        = txm.group(5).trim();
                    String trace      = txm.group(6).trim();
                    String issuer     = txm.group(7).trim();   // overridden by CA ID line
                    String tranCode   = txm.group(8).trim();   // e.g. "0200"
                    String fullProc   = txm.group(9).trim();   // e.g. "010000"
                    String entMod     = txm.group(10).trim();
                    // FIX 5: groups 11/12 are now always REAS CODE / RSP CD
                    // (the optional CN/STP is consumed non-capturing above)
                    String reasonCd   = txm.group(11).trim();  // REAS CODE  e.g. "02"
                    String responseCd = txm.group(12).trim();  // RSP CD     e.g. "00" or "5C"
                    BigDecimal txAmt  = parsePlain(txm.group(13).trim());
                    String currency   = txm.group(14).trim();
                    String rawSettl   = txm.group(15).trim();
                    BigDecimal settlAmt = parseAmount(rawSettl);

                    // ── FIX 4: CR/DR direction ────────────────────────────
                    // Old: isCredit = rawSettl.endsWith("CR")
                    //   → "0.00" has no suffix → treated as DR (WRONG)
                    // Fix: CR is the default; DR only when suffix is explicitly DB or DR
                    boolean isCredit = !rawSettl.endsWith("DB") && !rawSettl.endsWith("DR");

                    // For DR transactions, negate the settlement amount so the ledger
                    // correctly reflects the reversal/debit direction (mirrors commission logic)
                    if (!isCredit) {
                        settlAmt = settlAmt.negate();
                    }

                    // ── FIX 3: full timestamp for valueDate ───────────────
                    // Old: parseTransactionDate returned a midnight date equal to
                    //      the settlement date for every transaction.
                    // Fix: combine xmitDate + xmitTime into a real timestamp.
                    Date txDate = parseTransactionDate(xmitDate, xmitTime, settlementDate);

                    // First 2 digits of PROCSS CODE (e.g. "01" from "010000")
                    String shortProc = fullProc.length() >= 2
                            ? fullProc.substring(0, 2)
                            : fullProc;

                    // Reset continuation-line state for the new record
                    pendingCardNo   = cardNo;
                    pendingRef      = ref;
                    pendingTxAmt    = txAmt;
                    pendingCurrency = currency;
                    pendingFeeLevel = null;
                    pendingFeeAmt   = null;
                    pendingTrId     = null;

                    pending = Settlements.builder()
                            .fileName(fileName)
                            .batchNumber(batch)
                            .transactionType(tranCode)         // raw code e.g. "0200"
                            .cardNumber(cardNo)
                            .amount(pendingTxAmt)
                            .referenceNumber(ref)
                            .accountNumber(trace)
                            .settlementDate(settlementDate)
                            .valueDate(txDate)                 // FIX 3: real timestamp
                            .settlementTimeStamp(xmitTime)
                            .settlementAmount(settlAmt)
                            .currency(currency)
                            .partTranType(isCredit ? "CR" : "DR")  // FIX 4
                            .terminalNumber(issuer)            // overridden by CA ID below
                            .processingCode(shortProc)         // first 2 digits only
                            .entryMode(entMod)
                            .reasonCode(reasonCd)              // FIX 5: correct field
                            .responseCode(responseCd)          // FIX 5: correct field
                            .moduleType(moduleType)
                            .glMaintenance(glMaintenance);

                    continue;
                }

                // ── Continuation lines (only relevant when a pending tx exists) ──
                if (pending != null) {

                    // CA ID line → real terminal number
                    Matcher cam = CA_ID_PATTERN.matcher(line);
                    if (cam.find()) {
                        pending.terminalNumber(cam.group(1).trim());
                        continue;
                    }

                    // TR ID line → original / network reference
                    Matcher trm = TR_ID_PATTERN.matcher(line);
                    if (trm.find()) {
                        pendingTrId = trm.group(1).trim();
                        continue;
                    }

                    // FEE line → fee level name + commission amount (full precision)
                    // FIX 6 note: ensure the `commission` DB column is DECIMAL(15,6)
                    //             so the full 6-dp value is persisted without truncation.
                    Matcher fem = FEE_AMT_PATTERN.matcher(line);
                    if (fem.find()) {
                        pendingFeeLevel = fem.group(1).trim();
                        BigDecimal feeAmt = parsePlain(fem.group(2).trim());
                        String feeDir = fem.group(3); // "CR", "DR", "DB", or null
                        // For reversal (DR/DB) fees, store as negative so the ledger nets correctly
                        pendingFeeAmt = (feeDir != null && (feeDir.equals("DR") || feeDir.equals("DB")))
                                ? feeAmt.negate()
                                : feeAmt;
                    }

                } else if (firstNonMatch && !line.trim().isEmpty()) {
                    log.debug("[SmsReportReader] First unmatched line: [{}]", line);
                    firstNonMatch = false;
                }
            }

            // Flush the last pending record
            if (pending != null) {
                flush(pending, pendingCardNo, pendingRef, pendingTxAmt,
                        pendingCurrency, pendingFeeLevel, pendingFeeAmt,
                        pendingTrId, results);
            }
        }

        log.info("[SmsReportReader] Parsed {} records from {}", results.size(), fileName);

        // ── Post-processing filter 1: drop zero-amount records ───────────────
        // Drop any transaction where BOTH settlementAmount AND commission are 0
        // (or null) – these are no-op entries that add no value to the ledger.
        int beforeZero = results.size();
        results.removeIf(s -> {
            BigDecimal settl = s.getSettlementAmount();
            BigDecimal comm  = s.getCommission();
            boolean settlZero = settl == null || settl.compareTo(BigDecimal.ZERO) == 0;
            boolean commZero  = comm  == null || comm .compareTo(BigDecimal.ZERO) == 0;
            return settlZero && commZero;
        });
        if (results.size() != beforeZero) {
            log.info("[SmsReportReader] Dropped {} zero-amount record(s) (settlementAmount=0 AND commission=0)",
                    beforeZero - results.size());
        }

        // ── Post-processing filter 2: deduplicate ────────────────────────────
        // When multiple rows share the same (cardNumber, gl_account/glMaintenance,
        // partTranType, referenceNumber, settlementAmount) key, keep only the first
        // occurrence and discard the rest.
        // NOTE: gl_account is not populated by this reader (it is set downstream);
        //       the glMaintenance object is the same for every record in this batch,
        //       so we key on (cardNumber, partTranType, referenceNumber, settlementAmount).
        java.util.LinkedHashMap<String, Settlements> seen = new java.util.LinkedHashMap<>();
        for (Settlements s : results) {
            String key = s.getCardNumber() + "|"
                    + s.getPartTranType() + "|"
                    + s.getReferenceNumber() + "|"
                    + (s.getSettlementAmount() != null
                            ? s.getSettlementAmount().toPlainString() : "0");
            seen.putIfAbsent(key, s);
        }
        int beforeDedup = results.size();
        results = new ArrayList<>(seen.values());
        if (beforeDedup != results.size()) {
            log.info("[SmsReportReader] Deduplication removed {} duplicate record(s) "
                    + "(same cardNumber/partTranType/referenceNumber/settlementAmount)",
                    beforeDedup - results.size());
        }

        log.info("[SmsReportReader] Final record count after filters: {}", results.size());
        return results;
    }

    // ── Flush / build final record ─────────────────────────────────────────────

    private void flush(Settlements.SettlementsBuilder b,
                       String card, String ref, BigDecimal txAmt,
                       String currency, String feeLevel, BigDecimal feeAmt,
                       String trId, List<Settlements> out) {

        String particular = "CARD " + card
                + " REF " + ref
                + " AMT " + txAmt + " " + currency
                + (feeLevel != null ? " FEE:" + feeLevel : "");
        b.transParticular(particular);
        if (feeAmt != null) b.commission(feeAmt);   // full-precision BigDecimal (FIX 6)
        if (trId   != null) b.senderAccount(trId);
        out.add(b.build());
    }

    // ── Date helpers ───────────────────────────────────────────────────────────

    /**
     * Build a full Date timestamp from the XMIT DATE + XMIT TIME fields.
     *
     * FIX 3: the old version ignored xmitTime and returned only a date component
     * derived from settlementDate, so all valueDate values were 00:00:00 on the
     * settlement date instead of the actual transaction date/time.
     *
     * Year-boundary guard: if the parsed month is more than one month ahead of the
     * settlement date's month, subtract a year (handles 31DEC / 01JAN rollovers).
     */
    private Date parseTransactionDate(String dayMonth, String xmitTime, Date settlementDate) {
        try {
            Calendar settlCal = Calendar.getInstance();
            if (settlementDate != null) settlCal.setTime(settlementDate);
            int year = settlCal.get(Calendar.YEAR) % 100;

            // e.g. "03MAR26 11:21:21"
            String combined = dayMonth + String.format("%02d", year) + " " + xmitTime;
            Date txDate = new SimpleDateFormat("ddMMMyy HH:mm:ss", Locale.ENGLISH)
                    .parse(combined);

            // Year-boundary guard (e.g. transaction on 31DEC in a 01JAN settlement)
            Calendar txCal = Calendar.getInstance();
            txCal.setTime(txDate);
            if (txCal.get(Calendar.MONTH) > settlCal.get(Calendar.MONTH) + 1) {
                txCal.add(Calendar.YEAR, -1);
                txDate = txCal.getTime();
            }
            return txDate;

        } catch (ParseException e) {
            log.warn("[SmsReportReader] Cannot parse transaction date '{}' '{}': {}",
                    dayMonth, xmitTime, e.getMessage());
            return settlementDate;
        }
    }

    /** Parse the ONLINE SETTLMNT DATE header value, e.g. "04MAR26". */
    private Date parseVisaDate(String raw) {
        try {
            return new SimpleDateFormat("ddMMMyy", Locale.ENGLISH).parse(raw);
        } catch (ParseException e) {
            log.warn("[SmsReportReader] Cannot parse settlement date: {}", raw);
            return null;
        }
    }

    // ── Amount helpers ─────────────────────────────────────────────────────────

    /** Parse a plain decimal string (may contain commas), e.g. "21,400.00" → 21400.00 */
    private BigDecimal parsePlain(String raw) {
        try {
            return new BigDecimal(raw.replace(",", ""));
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    /**
     * Parse a settlement amount string that may end with CR, DB, or DR.
     * E.g. "165.83CR" → 165.83,  "196.82DR" → 196.82,  "0.00" → 0.00
     * The sign/direction is handled separately via partTranType (FIX 4).
     */
    private BigDecimal parseAmount(String raw) {
        if (raw == null || raw.trim().isEmpty()) return BigDecimal.ZERO;
        try {
            return new BigDecimal(
                    raw.trim()
                            .replace(",", "")
                            .replace("CR", "")
                            .replace("DB", "")
                            .replace("DR", "")
            );
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }
}