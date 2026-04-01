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
public class InterswitchReversalRefundReader {

    private static final Set<String> FBL_BINS = Set.of(
            "464160", "522057", "411999", "558363",
            "459253", "423932", "423933", "53020044"
    );


    /** Row anchor: 12-digit REFNUM at end of line */
    private static final Pattern REFNUM_PATTERN =
            Pattern.compile("(\\d{12})\\s*$");

    /** PAN: e.g. 445971****1609 */
    private static final Pattern PAN_PATTERN =
            Pattern.compile("(\\d{6}\\*{4}\\d{4})");

    /** DATE & TIME: e.g. 08/03/2026 08:53:17 */
    private static final Pattern DATETIME_PATTERN =
            Pattern.compile("(\\d{2}/\\d{2}/\\d{4}\\s+\\d{2}:\\d{2}:\\d{2})");

    /** REV_AMOUNT: negative or positive decimal, e.g. -40,000.00 or 40,000.00 */
    private static final Pattern AMOUNT_PATTERN =
            Pattern.compile("(-?[\\d,]+\\.\\d{2})");

    /** TERMID: exactly 8 digits (TRACE is 7d, REFNUM is 12d — no collision) */
    private static final Pattern TERMID_PATTERN =
            Pattern.compile("\\b(\\d{8})\\b");

    /** Resp code: single digit just before REFNUM — used to bound TERMLOC extraction */
    private static final Pattern RESP_PATTERN =
            Pattern.compile("\\b(\\d{1})\\s+\\d{12}\\s*$");


    public List<Settlements> readTransactionFile(File refundFile, Date settlementDate) {
        List<Settlements> settlements = new ArrayList<>();

        try (PdfDocument pdf = new PdfDocument(new PdfReader(refundFile))) {

            for (int p = 1; p <= pdf.getNumberOfPages(); p++) {
                String pageText = PdfTextExtractor.getTextFromPage(pdf.getPage(p));

                for (String rawLine : pageText.split("\\r?\\n")) {
                    String line = rawLine.trim();
                    if (line.isEmpty()) continue;

                    // ── Step 1: anchor — must end with a 12-digit REFNUM 
                    Matcher refMatcher = REFNUM_PATTERN.matcher(line);
                    if (!refMatcher.find()) continue;
                    String refNum    = refMatcher.group(1);
                    int    refStart  = refMatcher.start();

                    // ── Step 2: PAN must be present 
                    Matcher panMatcher = PAN_PATTERN.matcher(line);
                    if (!panMatcher.find()) continue;
                    String pan = panMatcher.group(1);
                    int panEnd = panMatcher.end();

                    String bin = extractBin(pan);
                    if (bin.isEmpty()) continue;

                    // ── Step 3: DATE & TIME
                    Matcher dateMatcher = DATETIME_PATTERN.matcher(line);
                    if (!dateMatcher.find()) continue;
                    String dateTimeStr = dateMatcher.group(1).replaceAll("\\s+", " ");
                    int dateStart = dateMatcher.start();
                    int dateEnd = dateMatcher.end();

                    // ── Step 4: ACCTNUM — segment between PAN end and DATE start 
                    // "0" means no account on record; long numerics are real account numbers
                    String acctRaw = line.substring(panEnd, dateStart).trim();
                    String acctNum = (acctRaw.isEmpty() || acctRaw.equals("0")) ? null : acctRaw;

                    // ── Step 5: REV_AMOUNT — first decimal token after DATE end 
                    String postDate = line.substring(dateEnd);
                    Matcher amtMatcher = AMOUNT_PATTERN.matcher(postDate);
                    if (!amtMatcher.find()) continue;
                    String amountStr = amtMatcher.group(1).replace(",", "");
                    // Absolute value — reversal amounts are negative in the PDF
                    BigDecimal settlementAmount = new BigDecimal(amountStr).abs();

                    // ── Step 6: TERMID — first 8-digit token on the line
                    Matcher termIdMatcher = TERMID_PATTERN.matcher(line);
                    if (!termIdMatcher.find()) continue;
                    String termId = termIdMatcher.group(1);
                    int termIdEnd = termIdMatcher.end();

                    // ── Step 7: TERMLOC — between TERMID end and Resp code before REFNUM
                    // Resp is a single digit sitting just before the 12-digit REFNUM
                    Matcher respMatcher = RESP_PATTERN.matcher(line);
                    int termLocEnd = refStart; // fallback: everything up to REFNUM
                    if (respMatcher.find()) {
                        termLocEnd = respMatcher.start();
                    }
                    String termLoc = (termIdEnd < termLocEnd)
                            ? line.substring(termIdEnd, termLocEnd).trim()
                            : "";

                    // Full terminal label stored in terminalNumber field
                    String terminal = (termId + " " + termLoc).trim();

                    // ── Build settlement 
                    String partTranType = resolvePartTranType(bin);
                    
                    String transParticular = "Reversal Refund Details " + dateTimeStr
                            + " " + pan + " " + refNum
                            + " Amount " + amountStr
                            + " TID " + terminal;

                    settlements.add(Settlements.builder()
                            .transactionType("INTERSWITCH_REVERSAL_TRANSACTIONS")
                            .cardNumber(pan)
                            .accountNumber(acctNum)
                            .gl_account("L50210049")
                            .terminalNumber(terminal)
                            .settlementDate(settlementDate)
                            .settlementTimeStamp(dateTimeStr)
                            .referenceNumber(refNum)
                            .settlementAmount(settlementAmount)
                            .subsidiary("KEN")
                            .currency("KES")
                            .partTranType(partTranType)
                            .transParticular(transParticular)
                            .build());
                }
            }

        } catch (IOException e) {
            log.error("Failed to read INTERSWITCH_REVERSAL_TRANSACTIONS PDF: {}", refundFile.getName(), e);
        }

        logBoundaryTransactions(settlements);
        return settlements;
    }


    /**
     * Reversal logic is inverted vs normal transactions:
     * FBL cards get a CREDIT (money going back to FBL customer),
     * foreign cards get a DEBIT (FBL collecting from acquirer).
     */
    private String resolvePartTranType(String bin) {
        return FBL_BINS.contains(bin) ? "C" : "D";
    }

    private String extractBin(String pan) {
        return (pan != null && pan.length() >= 6) ? pan.substring(0, 6) : "";
    }

    private void logBoundaryTransactions(List<Settlements> settlements) {
        int total = settlements.size();
        log.info("Total INTERSWITCH_REVERSAL_TRANSACTIONS parsed: {}", total);
        if (total == 0) { log.warn("No INTERSWITCH_REVERSAL_TRANSACTIONS were parsed."); return; }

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
        log.info("[{}][#{}] refNum={} pan={} acctNum={} amount={} partTranType={} terminal={} date={}",
                label, pos,
                txn.getReferenceNumber(), txn.getCardNumber(),
                txn.getAccountNumber(), txn.getSettlementAmount(),
                txn.getPartTranType(), txn.getTerminalNumber(),
                txn.getSettlementTimeStamp());
    }
}