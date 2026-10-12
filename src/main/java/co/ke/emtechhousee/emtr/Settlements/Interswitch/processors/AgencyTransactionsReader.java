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

@Service
@Slf4j
public class AgencyTransactionsReader {

    private static final Set<String> FBL_BINS = Set.of(
            "464160", "522057", "411999", "558363",
            "459253", "423932", "423933", "53020044"
    );


    /** REFNUM: 12-digit number at end of line — the row anchor */
    private static final Pattern REFNUM_PATTERN = 
        Pattern.compile("([A-Za-z0-9]{12})\\s*$");

    /** PAN: e.g. 506192****9569 */
    private static final Pattern PAN_PATTERN =
            Pattern.compile("(\\d{6}\\*{4}\\d{4})");

    /** DATE & TIME: e.g. 22/03/2026 16:14:40 */
    private static final Pattern DATETIME_PATTERN =
            Pattern.compile("(\\d{2}/\\d{2}/\\d{4}\\s+\\d{2}:\\d{2}:\\d{2})");

    /** TERMID: exactly 8 digits (TRACE=7d, SAF=1d, so only TERMID hits this) */
    private static final Pattern TERMID_PATTERN =
            Pattern.compile("\\b(\\d{8})\\b");

    /** AMOUNT token: digits with optional comma — no decimal in agency PDF */
    private static final Pattern AMOUNT_TOKEN =
            Pattern.compile("^([\\d,]+)");


    public List<Settlements> readTransactionFile(File agencyFile, Date settlementDate) {
        List<Settlements> settlements = new ArrayList<>();

        try (PdfDocument pdf = new PdfDocument(new PdfReader(agencyFile))) {

            for (int p = 1; p <= pdf.getNumberOfPages(); p++) {
                String pageText = PdfTextExtractor.getTextFromPage(pdf.getPage(p));

                for (String rawLine : pageText.split("\\r?\\n")) {
                    String line = rawLine.trim();
                    if (line.isEmpty()) continue;

                    // ── Step 1: anchor — must end with a 12-digit REFNUM 
                    Matcher refMatcher = REFNUM_PATTERN.matcher(line);
                    if (!refMatcher.find()) continue;
                    String refNum = refMatcher.group(1);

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
                    // Either "0" (no account) or a long numeric string like 109300012304703
                    String acctRaw = line.substring(panEnd, dateStart).trim();
                    String acctNum = (acctRaw.isEmpty() || acctRaw.equals("0")) ? null : acctRaw;

                    // ── Step 5: TERMID — first 8-digit number on the line
                    Matcher termIdMatcher = TERMID_PATTERN.matcher(line);
                    if (!termIdMatcher.find()) continue;
                    String termId = termIdMatcher.group(1);
                    int termIdEnd = termIdMatcher.end();

                    // ── Step 6: TERMLOC — between TERMID end and "Agency Banking" ────
                    int agencyIdx = line.indexOf("Agency Banking");
                    if (agencyIdx < 0 || agencyIdx <= termIdEnd) continue;
                    String termLoc = line.substring(termIdEnd, agencyIdx).trim();

                    // ── Step 7: AMOUNT — first token in segment between DATE and TERMID
                    String midSegment = line.substring(dateEnd, termIdMatcher.start()).trim();
                    Matcher amtMatcher = AMOUNT_TOKEN.matcher(midSegment);
                    if (!amtMatcher.find()) continue;
                    String amountStr = amtMatcher.group(1).replace(",", "");

                    // ── Build settlement 
                    String partTranType = resolvePartTranType(bin);
                    BigDecimal settlementAmount = new BigDecimal(amountStr);
                    String transParticular  = dateTimeStr + " " + pan + " " + refNum
                            + " Amount " + amountStr + " TID " + termId + " " + termLoc;

                    settlements.add(Settlements.builder()
                            .transactionType("INTERSWITCH_AGENCY_TRANSACTIONS")
                            .cardNumber(pan)
                            .accountNumber(acctNum)
                            .gl_account("L50210049")
                            .terminalNumber(termId)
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
            log.error("Failed to read agency transactions file: {}", agencyFile.getName(), e);
        }

        logBoundaryTransactions(settlements);
        return settlements;
    }



    private String resolvePartTranType(String bin) {
        return FBL_BINS.contains(bin) ? "D" : "C";
    }

    private String extractBin(String pan) {
        return (pan != null && pan.length() >= 6) ? pan.substring(0, 6) : "";
    }

    private void logBoundaryTransactions(List<Settlements> settlements) {
        int total = settlements.size();
        log.info("Total INTERSWITCH_AGENCY_TRANSACTIONS parsed: {}", total);
        if (total == 0) { log.warn("No transactions were parsed."); return; }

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
        log.info("[{}][#{}] ref={} pan={} acct={} amount={} termId={} termLoc in particular={} date={} partTranType={}",
                label, pos,
                txn.getReferenceNumber(), txn.getCardNumber(),
                txn.getAccountNumber(), txn.getSettlementAmount(),
                txn.getTerminalNumber(), txn.getTransParticular(),
                txn.getSettlementTimeStamp(), txn.getPartTranType());
    }
}