package co.ke.emtechhousee.emtr.Settlements.Interswitch.processors;

import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class MpesaReversalRefundReader {



    /** Terminal header: e.g. "15010144 - LITEIN 1" */
    private static final Pattern TERMINAL_HEADER_PATTERN =
            Pattern.compile("^(\\d{8}\\s*-\\s*.+)$", Pattern.MULTILINE);

    /** Row anchor: 12-digit REFNUM at end of line */
    private static final Pattern REFNUM_PATTERN = 
            Pattern.compile("([A-Za-z0-9]{12})\\s*$");

    // Month and day are 1–2 digits; AM/PM immediately follows seconds.
    private static final Pattern DATE_TIME_PATTERN =
            Pattern.compile("(\\d{1,2}/\\d{1,2}/\\d{4})\\s+(\\d{1,2}:\\d{2}:\\d{2})(AM|PM)");

    /**
     * AMOUNT: numeric-with-optional-comma token sitting immediately before
     * the 7-digit TRACE number.
     * e.g. "40,000 2006693" → captures "40,000"
     */
    private static final Pattern AMOUNT_BEFORE_TRACE_PATTERN =
            Pattern.compile("([\\d,]+)\\s+\\d{7}\\b");

    /** Mpesa card token: e.g. UCH5S9MEDR|****5795 */
    private static final Pattern MPESA_CARD_TOKEN_PATTERN =
            Pattern.compile("([A-Z0-9]{10}\\|\\*{4}\\d{4})");


    public List<Settlements> readTransactionFile(File mpesaRefundFile, Date settlementDate) {
        List<Settlements> settlements = new ArrayList<>();

        try (PdfDocument pdf = new PdfDocument(new PdfReader(mpesaRefundFile))) {

            for (int p = 1; p <= pdf.getNumberOfPages(); p++) {
                String pageText = PdfTextExtractor.getTextFromPage(pdf.getPage(p));


                String currentTerminal = "";

                for (String rawLine : pageText.split("\\r?\\n")) {
                    String line = rawLine.trim();
                    if (line.isEmpty()) continue;

                    // ── Step 1: detect & track terminal header
                    Matcher terminalMatcher = TERMINAL_HEADER_PATTERN.matcher(line);
                    if (terminalMatcher.find()) {
                        currentTerminal = terminalMatcher.group(1).trim();
                        continue;
                    }

                    // ── Step 2: anchor — must end with a 12-digit REFNUM 
                    Matcher refMatcher = REFNUM_PATTERN.matcher(line);
                    if (!refMatcher.find()) continue;
                    String refNum = refMatcher.group(1);

                    // A valid transaction line must be inside a known terminal block
                    if (currentTerminal.isEmpty()) continue;

                    // ── Step 3: DATE & TIME 
                    Matcher dtMatcher = DATE_TIME_PATTERN.matcher(line);
                    if (!dtMatcher.find()) continue;
                    // Normalise to "M/d/yyyy H:mm:ssAM" — consistent for downstream parsing
                    String dateTimeStr = dtMatcher.group(1) + " "
                            + dtMatcher.group(2) + dtMatcher.group(3);
                    int dateEnd = dtMatcher.end();

                    // ── Step 4: AMOUNT — token immediately before the 7-digit TRACE ──
                    // Search only in the segment after the date to avoid false matches
                    // on any digits inside the date string itself.
                    String postDate = line.substring(dateEnd);
                    Matcher amtMatcher = AMOUNT_BEFORE_TRACE_PATTERN.matcher(postDate);
                    if (!amtMatcher.find()) continue;
                    String amountStr = amtMatcher.group(1).replace(",", "");

                    // ── Step 5: optional Mpesa card token 
                    String cardToken = null;
                    Matcher tokenMatcher = MPESA_CARD_TOKEN_PATTERN.matcher(line);
                    if (tokenMatcher.find()) {
                        cardToken = tokenMatcher.group(1);
                    }

                    // ── Build settlement 
                    BigDecimal settlementAmount = new BigDecimal(amountStr);
                    String transParticular = "Reversal MPESA Refunds " + dateTimeStr
                            + " " + cardToken
                            + " " + refNum
                            + " Amount " + amountStr
                            + " TID " + currentTerminal;

                    settlements.add(Settlements.builder()
                            .transactionType("INTERSWITCH_MPESA_REVERSAL_TRANSACTIONS")
                            .cardNumber(cardToken)
                            .gl_account("L50210049")
                            .terminalNumber(currentTerminal)
                            .settlementDate(settlementDate)
                            .settlementTimeStamp(dateTimeStr)
                            .referenceNumber(refNum)
                            .settlementAmount(settlementAmount)
                            .subsidiary("KEN")
                            .currency("KES")
                            .partTranType("D")
                            .transParticular(transParticular)
                            .build());
                }
            }

        } catch (IOException e) {
            log.error("Failed to read INTERSWITCH_MPESA_REVERSAL_TRANSACTIONS PDF: {}",
                    mpesaRefundFile.getName(), e);
        }

        logBoundaryTransactions(settlements);
        return settlements;
    }



    private void logBoundaryTransactions(List<Settlements> settlements) {
        int total = settlements.size();
        log.info("Total INTERSWITCH_MPESA_REVERSAL_TRANSACTIONS parsed: {}", total);
        if (total == 0) { log.warn("No INTERSWITCH_MPESA_REVERSAL_TRANSACTIONS were parsed."); return; }

        int firstCount = Math.min(3, total);
        log.info("--- First {} transaction(s) ---", firstCount);
        for (int i = 0; i < firstCount; i++) logTransaction("FIRST", i + 1, settlements.get(i));

        if (total > 3) {
            int lastStart = total - Math.min(3, total - firstCount);
            log.info("--- Last {} transaction(s) ---", total - lastStart);
            for (int i = lastStart; i < total; i++) logTransaction("LAST", i + 1, settlements.get(i));
        }
    }

    private void logTransaction(String label, int pos, Settlements txn) {
        log.info("[{}][#{}] refNum={} cardToken={} amount={} terminal={} date={}",
                label, pos,
                txn.getReferenceNumber(), txn.getCardNumber(),
                txn.getSettlementAmount(), txn.getTerminalNumber(),
                txn.getSettlementTimeStamp());
    }
}
