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
public class PesaConnectTransactionsReader {

    private static final Set<String> FBL_BINS = Set.of(
            "464160", "522057", "411999", "558363",
            "459253", "423932", "423933", "53020044"
    );

    // Anchor: a valid transaction line MUST end with a 12-character reference number.
    // Was digits-only (\d{12}); widened to alphanumeric to also catch refs like
    // "6224H686HTI8" that were previously skipped at Step 1.
    private static final Pattern REFNUM_PATTERN  = Pattern.compile("([A-Za-z0-9]{12})\\s*$");

    // A purely numeric refnum keeps the normal BIN-based classification below.
    // Anything containing a letter is the new alphanumeric-ref category and is
    // always forced to Debit / L50210049, regardless of BIN or POS/CWD.
    private static final Pattern NUMERIC_REFNUM  = Pattern.compile("\\d{12}");

    // Masked PAN: 6 digits, 4 asterisks, 4 digits  e.g. 418087****5609
    private static final Pattern PAN_PATTERN     = Pattern.compile("(\\d{6}\\*{4}\\d{4})");

    // Date + time as it appears in the PDF  e.g. 22/03/2026 21:11:41
    private static final Pattern DATE_PATTERN    = Pattern.compile("(\\d{2}/\\d{2}/\\d{4}\\s+\\d{2}:\\d{2}:\\d{2})");

    // Transaction type: CWD (Cash Withdrawal) or POS (Point of Sale)
    private static final Pattern TRNTYPE_PATTERN = Pattern.compile("\\b(CWD|POS)\\b");

    // Settlement amount – last decimal value on the line before ACCTNUM/REFNUM
    private static final Pattern AMOUNT_PATTERN  = Pattern.compile("([\\d,]+\\.\\d{2})");

    // Account number: numeric (10-14 digits) OR alphanumeric CNTR-prefixed (credit cards)
    // Extracted only from the segment between AMOUNT and REFNUM, so no collision risk.
    private static final Pattern ACCTNUM_PATTERN = Pattern.compile("(CNTR[A-Za-z0-9]+|\\d{10,14})");

    private static final String TX_TYPE_POS             = "INTERSWITCH_POS_TRANSACTION";
    private static final String TX_TYPE_CASH_WITHDRAWAL = "INTERSWITCH_CASH_WITHDRAWAL";

    private static final String GL_POS             = "A20020040";
    private static final String GL_DEFAULT         = "L50210049";

    private static final String PART_TRAN_DEBIT  = "D";
    private static final String PART_TRAN_CREDIT = "C";


    public List<Settlements> readTransactionFile(File pesaConnectFile, Date settlementDate) {
        List<Settlements> settlements = new ArrayList<>();

        try (PdfDocument pdf = new PdfDocument(new PdfReader(pesaConnectFile))) {

            for (int p = 1; p <= pdf.getNumberOfPages(); p++) {
                String pageText = PdfTextExtractor.getTextFromPage(pdf.getPage(p));

                for (String rawLine : pageText.split("\\r?\\n")) {
                    String line = rawLine.trim();
                    if (line.isEmpty()) continue;

                    // ── Step 1: anchor on REFNUM at end of line (now alphanumeric-aware)
                    Matcher refMatcher = REFNUM_PATTERN.matcher(line);
                    if (!refMatcher.find()) continue;
                    String refNum    = refMatcher.group(1);
                    int    refStart  = refMatcher.start();
                    boolean isAlphaRef = !NUMERIC_REFNUM.matcher(refNum).matches();

                    // ── Step 2: masked PAN must be present
                    Matcher panMatcher = PAN_PATTERN.matcher(line);
                    if (!panMatcher.find()) continue;
                    String pan      = panMatcher.group(1);
                    int    panStart = panMatcher.start();

                    String bin = extractBin(pan);
                    if (bin.isEmpty()) continue;

                    // ── Step 3: date & time
                    Matcher dateMatcher = DATE_PATTERN.matcher(line);
                    if (!dateMatcher.find()) continue;
                    // Normalise any multi-space between date and time tokens
                    String dateTimeStr = dateMatcher.group(1).replaceAll("\\s+", " ");

                    // ── Step 4: transaction type (CWD or POS) – search after the date
                    Matcher trnTypeMatcher = TRNTYPE_PATTERN.matcher(line);
                    if (!trnTypeMatcher.find(dateMatcher.end())) continue;
                    String trnType = trnTypeMatcher.group(1);

                    // ── Step 5: settlement amount
                    Matcher amtMatcher = AMOUNT_PATTERN.matcher(line);
                    if (!amtMatcher.find()) continue;
                    String amountStr = amtMatcher.group(1);
                    int    amtEnd    = amtMatcher.end();

                    // ── Step 6: optional ACCTNUM – lives between AMOUNT end and REFNUM start
                    String acctNum = "";
                    if (amtEnd < refStart) {
                        String segment = line.substring(amtEnd, refStart).trim();
                        Matcher acctMatcher = ACCTNUM_PATTERN.matcher(segment);
                        if (acctMatcher.find()) {
                            acctNum = acctMatcher.group(1);
                        }
                    }

                    // ── Step 7: terminal is everything before the PAN
                    String terminal = panStart > 0 ? line.substring(0, panStart).trim() : "";

                    // ── Build settlement object

                    String transactionType = resolveTransactionType(trnType);

                    
                    String partTranType;
                    String glAccount;

                    if (isAlphaRef) {
                        // Alphanumeric-refnum lines remain Debit against the default GL.
                        partTranType = PART_TRAN_DEBIT;
                        glAccount = GL_DEFAULT;

                    } else {
                        partTranType = resolvePartTranType(bin);

                        // FBL BIN + Cash Withdrawal:
                        // Debit the POS GL.
                        if (TX_TYPE_CASH_WITHDRAWAL.equals(transactionType)
                                && FBL_BINS.contains(bin)) {

                            partTranType = PART_TRAN_DEBIT;
                            glAccount = GL_DEFAULT;

                        } else {
                            glAccount = PART_TRAN_CREDIT.equals(partTranType)
                                    ? GL_DEFAULT
                                    : (transactionType.equals(TX_TYPE_POS)
                                        ? GL_POS
                                        : GL_DEFAULT);
                        }
                    }

                    String transParticular = dateTimeStr + " " + pan + " " + refNum
                            + " Amount " + amountStr + " TID " + terminal;
                    if (GL_POS.equals(glAccount)) {
                        transParticular = "DOMESTIC " + transParticular;
                    }
                    BigDecimal settlementAmount = new BigDecimal(amountStr.replace(",", ""));

                    settlements.add(Settlements.builder()
                            .transactionType(transactionType)
                            .cardNumber(pan)
                            .accountNumber(acctNum)
                            .gl_account(glAccount)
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
            log.error("Failed to read PesaConnect PDF file: {}", pesaConnectFile.getName(), e);
        }

        logBoundaryTransactions(settlements);
        return settlements;
    }

    /**
     * Maps the PDF TRNTYPE field to the internal transaction type string.
     *
     * @param trnType "CWD" or "POS" as extracted from the PDF line
     * @return the corresponding transaction type constant
     */
    private String resolveTransactionType(String trnType) {
        return switch (trnType) {
            case "POS" -> TX_TYPE_POS;
            case "CWD" -> TX_TYPE_CASH_WITHDRAWAL;
            default -> {
                log.warn("Unknown TRNTYPE '{}' encountered – defaulting to cash withdrawal type", trnType);
                yield TX_TYPE_CASH_WITHDRAWAL;
            }
        };
    }

    private String resolvePartTranType(String bin) {
        return FBL_BINS.contains(bin) ? PART_TRAN_DEBIT : PART_TRAN_CREDIT;
    }

    private String extractBin(String pan) {
        return (pan != null && pan.length() >= 6) ? pan.substring(0, 6) : "";
    }

    private void logBoundaryTransactions(List<Settlements> settlements) {
        int total = settlements.size();
        log.info("Total INTERSWITCH transactions parsed: {}", total);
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
        log.info("[{}][#{}] refNum={} pan={} amount={} trnType={} partTranType={} terminal={} date={}",
                label, pos,
                txn.getReferenceNumber(), txn.getCardNumber(),
                txn.getSettlementAmount(), txn.getTransactionType(),
                txn.getPartTranType(), txn.getTerminalNumber(),
                txn.getSettlementTimeStamp());
    }
}