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

/**
 * Reads the FBLK Visa Incoming Transactions CSV and maps each row
 * directly to the shared {@link Settlements} entity.
 *
 * CSV column layout (0-based):
 *   0  Reff Number       1  CARDNO          2  AccountNumber
 *   3  POSTDATE          4  EMBNAME         5  NARRATION
 *   6  ENTRY             7  DEBITS          8  CREDITS
 *   9  Control A/c      13  GL_ACCOUNT      15  Network
 *  16  Reference        17  National ID     18  Account Number
 *  19  Merchant Details
 *
 * Column mapping to {@link Settlements}:
 *   transactionType  → resolved from narration (PURCHASE, ATM CASH, MERCHANDISE CREDIT…)
 *   cardNumber       → CARDNO
 *   accountNumber    → AccountNumber (or Account Number col 18)
 *   referenceNumber  → Reference (col 16), fallback to Reff Number (col 0)
 *   settlementDate   → passed-in settlementDate
 *   valueDate        → POSTDATE
 *   settlementAmount → abs(DEBITS) or abs(CREDITS)
 *   currency         → KES
 *   partTranType     → DR if debits column is non-zero, else CR
 *   gl_account       → GL_ACCOUNT
 *   terminalNumber   → Network (Visa FN etc.)
 *   transParticular  → "EMBNAME | NARRATION | MERCHANT | AMT KES"
 *   subsidiary       → National ID (closest to customer identifier)
 */
@Slf4j
@Component
public class FblkCsvReader {

    public List<Settlements> read(String filePath, String fileName,
                                  Date settlementDate, ModuleType moduleType,
                                  GlMaintenance glMaintenance) throws IOException {
        List<Settlements> results = new ArrayList<>();
        int totalRead = 0, totalSkipped = 0;

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(filePath)))) {
            String line;
            boolean firstLine = true;

            while ((line = reader.readLine()) != null) {
                if (firstLine) { firstLine = false; continue; } // skip header
                totalRead++;
                String[] cols = parseCsvLine(line);
                if (cols.length < 10) { totalSkipped++; continue; }

                try {
                    String refNumber  = clean(safeGet(cols, 0));
                    String cardNumber = clean(safeGet(cols, 1));
                    String accountNum = clean(safeGet(cols, 2));
                    String postDateStr= clean(safeGet(cols, 3));
                    String embName    = clean(safeGet(cols, 4));
                    String narration  = clean(safeGet(cols, 5));
                    // col 6 = ENTRY type
                    String debitsStr  = clean(safeGet(cols, 7));
                    String creditsStr = clean(safeGet(cols, 8));
                    String glAccount  = clean(safeGet(cols, 13));
                    String network    = clean(safeGet(cols, 15));
                    String reference  = clean(safeGet(cols, 16));
                    String nationalId = clean(safeGet(cols, 17));
                    String accountNo2 = clean(safeGet(cols, 18));
                    String merchant   = clean(safeGet(cols, 19));

                    BigDecimal debits  = parseCsvAmt(debitsStr);
                    BigDecimal credits = parseCsvAmt(creditsStr);

                    BigDecimal txAmt;
                    String partTranType;
                    if (debits.compareTo(BigDecimal.ZERO) != 0) {
                        txAmt = debits.abs(); partTranType = "DR";
                    } else {
                        txAmt = credits.abs(); partTranType = "CR";
                    }

                    if (txAmt.compareTo(BigDecimal.ZERO) == 0) { totalSkipped++; continue; }

                    Date postDate = parsePostDate(postDateStr, settlementDate);
                    String effRef = !reference.isBlank() ? reference : refNumber;
                    String effAcct = !accountNum.isBlank() ? accountNum : accountNo2;
                    String txType = resolveType(narration);
                    String particular = embName + " | " + narration + " | " + merchant
                            + " | " + txAmt + " KES";

                    results.add(Settlements.builder()
                            .fileName(fileName)
                            .transactionType(txType)
                            .cardNumber(cardNumber)
                            .accountNumber(effAcct)
                            .referenceNumber(effRef)
                            .settlementDate(settlementDate != null ? settlementDate : postDate)
                            .valueDate(postDate)
                            .settlementAmount(txAmt)
                            .currency("KES")
                            .partTranType(partTranType)
                            .gl_account(glAccount)
                            .terminalNumber(network)       // network (Visa FN)
                            .subsidiary(nationalId)        // national ID as customer ID
                            .transParticular(particular)
                            .moduleType(moduleType)
                            .glMaintenance(glMaintenance)
                            .build());

                } catch (Exception e) {
                    log.warn("[FblkCsvReader] Skipping line {}: {}", totalRead, e.getMessage());
                    totalSkipped++;
                }
            }
        }

        log.info("[FblkCsvReader] Read {} records, skipped {} from {}",
                results.size(), totalSkipped, fileName);
        return results;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String resolveType(String narration) {
        if (narration == null) return "PURCHASE";
        String n = narration.toLowerCase();
        if (n.contains("atm") || n.contains("cash"))          return "ATM CASH";
        if (n.contains("return") || n.contains("refund"))     return "MERCHANDISE CREDIT";
        if (n.contains("dispute"))                            return "DISPUTES";
        if (n.contains("payment"))                            return "PAYMENT";
        return "PURCHASE";
    }

    /** Quote-aware CSV line splitter. */
    private String[] parseCsvLine(String line) {
        List<String> tokens = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (char c : line.toCharArray()) {
            if (c == '"') { inQuotes = !inQuotes; }
            else if (c == ',' && !inQuotes) { tokens.add(cur.toString()); cur = new StringBuilder(); }
            else { cur.append(c); }
        }
        tokens.add(cur.toString());
        return tokens.toArray(new String[0]);
    }

    private String safeGet(String[] arr, int idx) { return idx < arr.length ? arr[idx] : ""; }
    /** Strip leading apostrophe (Excel text-force) and whitespace. */
    private String clean(String raw) { return raw == null ? "" : raw.trim().replaceAll("^'", ""); }

    private BigDecimal parseCsvAmt(String raw) {
        if (raw == null || raw.isBlank() || raw.equals("-")) return BigDecimal.ZERO;
        try { return new BigDecimal(raw.replace(",", "").replace(" ", "")); }
        catch (NumberFormatException e) { return BigDecimal.ZERO; }
    }

    private Date parsePostDate(String raw, Date fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        for (String fmt : new String[]{"MMM d, yyyy", "MM/dd/yyyy", "yyyy-MM-dd"}) {
            try { return new SimpleDateFormat(fmt, Locale.ENGLISH).parse(raw); }
            catch (ParseException ignored) {}
        }
        return fallback;
    }
}
