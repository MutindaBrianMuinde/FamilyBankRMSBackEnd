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
        Pattern.compile("([A-Za-z0-9]{12})\\s*$");        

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
                String[] rawLines = pageText.split("\\r?\\n");

                String pendingPan   = null;
                String pendingRefNum = null;

                for (String rawLine : rawLines) {
                    String line = rawLine.trim();
                    if (line.isEmpty()) continue;

                    // ── Detect a PAN-only split line: has PAN + REFNUM but NO date ──
                    Matcher panCheck  = PAN_PATTERN.matcher(line);
                    Matcher refCheck  = REFNUM_PATTERN.matcher(line);
                    Matcher dateCheck = DATETIME_PATTERN.matcher(line);

                    if (panCheck.find() && refCheck.find() && !dateCheck.find()) {
                        // Buffer PAN and REFNUM; the rest of the data is on the next line
                        pendingPan    = panCheck.group(1);
                        pendingRefNum = refCheck.group(1);
                        continue;
                    }

                    // ── If we have a buffered PAN, try to parse this line as the data half ──
                    if (pendingPan != null) {
                        Settlements txn = parseSplitDataLine(
                                line, pendingPan, pendingRefNum, settlementDate);
                        if (txn != null) settlements.add(txn);
                        // Always clear buffer whether parse succeeded or not
                        pendingPan    = null;
                        pendingRefNum = null;
                        continue;
                    }

                    // ── Normal single-line row (future-proofing for other PDF layouts) ──
                    Settlements txn = parseSingleLine(line, settlementDate);
                    if (txn != null) settlements.add(txn);
                }
            }

        } catch (IOException e) {
            log.error("Failed to read INTERSWITCH_REVERSAL_TRANSACTIONS PDF: {}", refundFile.getName(), e);
        }

        logBoundaryTransactions(settlements);
        return settlements;
    }


    /**
     * Parses the "data half" of a split row.
     * line  = "01243001553800 08/03/2026  08:53:17 2000554 -40,000.00 15010120 NAROK 2 0"
     * pan   = "445971****1609"
     * refNum = "000188427241"
     */
    private Settlements parseSplitDataLine(String line, String pan,
                                           String refNum, Date settlementDate) {
        // ── DATE & TIME ──
        Matcher dateMatcher = DATETIME_PATTERN.matcher(line);
        if (!dateMatcher.find()) {
            log.warn("No date found in data-half line: [{}]", line);
            return null;
        }
        String dateTimeStr = dateMatcher.group(1).replaceAll("\\s+", " ");
        int dateEnd = dateMatcher.end();

        // ── ACCTNUM — everything before the date ──
        String acctRaw = line.substring(0, dateMatcher.start()).trim();
        String acctNum = (acctRaw.isEmpty() || acctRaw.equals("0")) ? null : acctRaw;

        // ── REV_AMOUNT — first decimal token after date ──
        String postDate = line.substring(dateEnd);
        Matcher amtMatcher = AMOUNT_PATTERN.matcher(postDate);
        if (!amtMatcher.find()) {
            log.warn("No amount found in data-half line: [{}]", line);
            return null;
        }
        String amountStr = amtMatcher.group(1).replace(",", "");
        BigDecimal settlementAmount = new BigDecimal(amountStr).abs();

        // ── TERMID — first 8-digit token in data line ──
        Matcher termIdMatcher = TERMID_PATTERN.matcher(line);
        if (!termIdMatcher.find()) {
            log.warn("No terminal ID found in data-half line: [{}]", line);
            return null;
        }
        String termId    = termIdMatcher.group(1);
        int    termIdEnd = termIdMatcher.end();

        // ── TERMLOC — everything after TERMID, strip trailing single digit (Resp) ──
        String afterTermId = line.substring(termIdEnd).trim();
        // Remove trailing "0" or single-digit resp code
        String termLoc = afterTermId.replaceAll("\\s+\\d\\s*$", "").trim();
        String terminal = (termId + " " + termLoc).trim();

        String bin = extractBin(pan);
        String partTranType = resolvePartTranType(bin);

        String transParticular = "Reversal Refund Details " + dateTimeStr
                + " " + pan + " " + refNum
                + " Amount " + amountStr
                + " TID " + terminal;

        return Settlements.builder()
                .transactionType("INTERSWITCH_PESAPOINT_REVERSAL_TRANSACTIONS")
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
                .build();
    }


    /**
     * Future-proof: handles a single-line row where PAN, date, amount,
     * and REFNUM all appear on one line (other PDF variants).
     */
    private Settlements parseSingleLine(String line, Date settlementDate) {
        Matcher refMatcher = REFNUM_PATTERN.matcher(line);
        if (!refMatcher.find()) return null;

        Matcher panMatcher = PAN_PATTERN.matcher(line);
        if (!panMatcher.find()) return null;

        Matcher dateMatcher = DATETIME_PATTERN.matcher(line);
        if (!dateMatcher.find()) return null;

        String refNum      = refMatcher.group(1);
        String pan         = panMatcher.group(1);
        int    panEnd      = panMatcher.end();
        String dateTimeStr = dateMatcher.group(1).replaceAll("\\s+", " ");
        int    dateStart   = dateMatcher.start();
        int    dateEnd     = dateMatcher.end();

        String acctRaw = line.substring(panEnd, dateStart).trim();
        String acctNum = (acctRaw.isEmpty() || acctRaw.equals("0")) ? null : acctRaw;

        String postDate = line.substring(dateEnd);
        Matcher amtMatcher = AMOUNT_PATTERN.matcher(postDate);
        if (!amtMatcher.find()) return null;
        String     amountStr        = amtMatcher.group(1).replace(",", "");
        BigDecimal settlementAmount = new BigDecimal(amountStr).abs();

        Matcher termIdMatcher = TERMID_PATTERN.matcher(line);
        if (!termIdMatcher.find()) return null;
        String termId    = termIdMatcher.group(1);
        int    termIdEnd = termIdMatcher.end();

        Matcher respMatcher = RESP_PATTERN.matcher(line);
        int termLocEnd = refMatcher.start();
        if (respMatcher.find()) termLocEnd = respMatcher.start();

        String termLoc = (termIdEnd < termLocEnd)
                ? line.substring(termIdEnd, termLocEnd).trim() : "";
        String terminal = (termId + " " + termLoc).trim();

        String bin          = extractBin(pan);
        String partTranType = resolvePartTranType(bin);

        String transParticular = "Reversal Refund Details " + dateTimeStr
                + " " + pan + " " + refNum
                + " Amount " + amountStr
                + " TID " + terminal;

        return Settlements.builder()
                .transactionType("INTERSWITCH_PESAPOINT_REVERSAL_TRANSACTIONS")
                .cardNumber(pan).accountNumber(acctNum)
                .gl_account("L50210049").terminalNumber(terminal)
                .settlementDate(settlementDate).settlementTimeStamp(dateTimeStr)
                .referenceNumber(refNum).settlementAmount(settlementAmount)
                .subsidiary("KEN").currency("KES")
                .partTranType(partTranType).transParticular(transParticular)
                .build();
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
        log.info("Total PESAPOINT_REVERSAL_TRANSACTIONS parsed: {}", total);
        if (total == 0) { log.warn("No PESAPOINT_REVERSAL_TRANSACTIONS were parsed."); return; }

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