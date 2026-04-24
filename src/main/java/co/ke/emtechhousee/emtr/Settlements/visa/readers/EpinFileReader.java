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
 * Reads Base2/EPIN fixed-width transaction files and maps each row
 * directly to the shared {@link Settlements} entity.
 *
 * Fixed-width column offsets (0-based, end exclusive):
 *   [0,4]    → tran type code  (e.g. 0500, 0700)
 *   [4,24]   → card number
 *   [24,49]  → retrieval reference / description
 *   [49,57]  → date (YYMMDD)
 *   [57,61]  → time (HHMM)
 *   [61,73]  → transaction amount (12 chars, divide by 100)
 *   [73,76]  → currency numeric code
 *   [76,88]  → settlement amount (divide by 100)
 *   [88,91]  → settlement currency numeric code
 *   [91,131] → merchant / terminal details
 *
 * Column mapping to {@link Settlements}:
 *   transactionType  → resolved label (ATM CASH, PURCHASE, etc.)
 *   cardNumber       → card number
 *   referenceNumber  → retrieval reference
 *   settlementDate   → passed-in settlementDate
 *   valueDate        → parsed from file date field
 *   settlementAmount → settlement amount / 100
 *   currency         → settlement currency numeric (stored as-is)
 *   partTranType     → DR for purchases/cash, CR for credits/disputes
 *   terminalNumber   → merchant/terminal details (first 8 chars)
 *   transParticular  → "tranCode cardNo ref txAmt TID merchantStr"
 *   accountNumber    → "EPIN" tag to identify source file
 */
@Slf4j
@Component
public class EpinFileReader {

    private static final Map<String, String> ALLOWED_TRAN_TYPES = Map.of(
            "0500", "PURCHASE",
            "0510","ACC FUNDING",
            "0700", "ATM CASH",
            "0600", "MERCHANDISE CREDIT",
            "0620", "ORIGINAL CREDIT",
            "1500", "DISPUTES",
            "2500", "ATM CASH",
            "2700", "PURCHASE",
            "3300", "DISPUTES"
    );

    // Tran codes that are credits (inflows to the bank)
    private static final Set<String> CREDIT_CODES = Set.of("0600", "0620", "1500", "3300");

    private static final int COL_TRAN_TYPE_START  = 0,  COL_TRAN_TYPE_END  = 4;
    private static final int COL_CARD_START       = 4,  COL_CARD_END       = 20;
    private static final int COL_ENTRY_START      = 20,  COL_ENTRY_END     = 26;
    private static final int COL_REF_START        = 26, COL_REF_END        = 49;
    private static final int COL_DATE_START       = 49, COL_DATE_END       = 57;
    private static final int COL_REASON_START     = 57, COL_REASON_END     = 61;
    private static final int COL_AMOUNT_START     = 61, COL_AMOUNT_END     = 73;
    private static final int COL_PROCESSING_START = 73, COL_PROCESSING_END = 76;
    private static final int COL_SETTL_AMT_START  = 76, COL_SETTL_AMT_END  = 88;
    private static final int COL_SETTL_CURR_START = 88, COL_SETTL_CURR_END = 91;
    private static final int COL_MERCHANT_START   = 91, COL_MERCHANT_END   = 131;

    /**
     * Parse EPIN fixed-width file and map each valid row to {@link Settlements}.
     */
    public List<Settlements> read(String filePath, String fileName,
                                  Date settlementDate, ModuleType moduleType,
                                  GlMaintenance glMaintenance) throws IOException {
        List<Settlements> results = new ArrayList<>();
        int totalRead = 0, totalSkipped = 0;

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(filePath)))) {
            String line;
            while ((line = reader.readLine()) != null) {
                totalRead++;
                if (line.length() < COL_TRAN_TYPE_END) { totalSkipped++; continue; }

                String tranCode = sub(line, COL_TRAN_TYPE_START, COL_TRAN_TYPE_END).trim();
                if (!ALLOWED_TRAN_TYPES.containsKey(tranCode)) { totalSkipped++; continue; }

                try {
                    String cardNumber      = sub(line, COL_CARD_START, COL_CARD_END).trim();
                    String entryMode    = sub(line, COL_ENTRY_START, COL_ENTRY_END).trim();
                    String reference    = sub(line, COL_REF_START, COL_REF_END).trim();
                    String dateStr      = sub(line, COL_DATE_START, COL_DATE_END).trim();
                    String reasonCode   = sub(line, COL_REASON_START, COL_REASON_END).trim();
                    String amountStr    = sub(line, COL_AMOUNT_START, COL_AMOUNT_END).trim();
                    String processingCode = sub(line, COL_PROCESSING_START, COL_PROCESSING_END).trim();
                    String settlAmtStr  = sub(line, COL_SETTL_AMT_START, COL_SETTL_AMT_END).trim();
                    String settlCurrStr = sub(line, COL_SETTL_CURR_START, COL_SETTL_CURR_END).trim();
                    String merchant     = sub(line, COL_MERCHANT_START, COL_MERCHANT_END).trim();

                    BigDecimal txAmt    = parseFixedAmt(amountStr);
                    BigDecimal settlAmt = parseFixedAmt(settlAmtStr);

                    // Skip entirely zero rows
                    if (txAmt.compareTo(BigDecimal.ZERO) == 0
                            && settlAmt.compareTo(BigDecimal.ZERO) == 0) {
                        totalSkipped++; continue;
                    }


                    Date valueDate     = parseTxDate(dateStr, settlementDate);
                    String partTranType = CREDIT_CODES.contains(tranCode) ? "CR" : "DR";
                    String txType      = ALLOWED_TRAN_TYPES.get(tranCode);
                    String terminalId  = merchant.length() > 8 ? merchant.substring(0, 8) : merchant;
                    String particular  = tranCode + " " + cardNumber + " " + reference
                            + " AMT:" + txAmt + " TID:" + terminalId;

                    results.add(Settlements.builder()
                            .fileName(fileName)
                            .transactionType(txType)
                            .cardNumber(cardNumber)
                            .referenceNumber(reference)
                            .settlementDate(settlementDate)
                            .valueDate(valueDate)
                            .amount(settlAmt.compareTo(BigDecimal.ZERO) != 0 ? settlAmt : txAmt)
                            .settlementAmount(txAmt.compareTo(BigDecimal.ZERO) != 0 ? txAmt : txAmt)
                            .currency(settlCurrStr.isBlank() ? "KES" : settlCurrStr)
                            .partTranType(partTranType)
                            .terminalNumber(terminalId)
                            .transParticular(particular)
                            .entryMode(entryMode.isBlank() ? null : entryMode)
                            .reasonCode(reasonCode.isBlank() ? null : reasonCode)
                            .processingCode(processingCode.isBlank() ? null : processingCode)
                            .moduleType(moduleType)
                            .glMaintenance(glMaintenance)
                            .build());

                } catch (Exception e) {
                    log.warn("[EpinFileReader] Skipping line {}: {}", totalRead, e.getMessage());
                    totalSkipped++;
                }
            }
        }

        log.info("[EpinFileReader] Read {} records, skipped {} from {}",
                results.size(), totalSkipped, fileName);
        return results;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String sub(String line, int start, int end) {
        if (start >= line.length()) return "";
        return line.substring(start, Math.min(end, line.length()));
    }

    /** Fixed-width implied-decimal: parse as long then divide by 100. */
    private BigDecimal parseFixedAmt(String raw) {
        if (raw == null || raw.isBlank()) return BigDecimal.ZERO;
        try {
            return BigDecimal.valueOf(Long.parseLong(raw.trim())).divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            try { return new BigDecimal(raw.trim()); }
            catch (NumberFormatException ex) { return BigDecimal.ZERO; }
        }
    }

    /** Try YYMMDD then DDMMYY; fall back to settlementDate. */
    private Date parseTxDate(String dateStr, Date fallback) {
        if (dateStr == null || dateStr.isBlank()) return fallback;
        for (String fmt : new String[]{"yyMMdd", "ddMMyy"}) {
            try { return new SimpleDateFormat(fmt).parse(dateStr.trim()); }
            catch (ParseException ignored) {}
        }
        return fallback;
    }
}
