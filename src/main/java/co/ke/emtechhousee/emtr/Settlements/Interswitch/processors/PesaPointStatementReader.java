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
import java.text.SimpleDateFormat;


/**
 * Extracts transaction charge lines from the Account Invoice page (page 2)
 * of a PesaPoint Statement PDF and maps them to Settlements objects.
 *
 * Transactions extracted:
 *  1. Merchant TXNs Acquired By Family Bank  → DEBIT  (settlement amount = debit column value)
 *  2. Merchant TXNs Acquired By Others       → CREDIT (settlement amount = credit column value)
 *  3. Cash Merchant Txns Acq By Family Bank  → CREDIT (settlement amount = credit column value)
 *  4. Manual Reversals PesaConnect Acq ...   → DEBIT  (optional – only added if the line exists)
 *  5. VERVE PesaConnect Acq By Family Bank   → CREDIT (settlement amount = rate column value)
 *  6. Transaction Charges (balance line)     → sign determines partTranType (D if negative, C if positive)
 *
 * Column structure on page 2:
 *   DESCRIPTION | RATE | DEBITS | CREDITS | BALANCE
 */

@Service
@Slf4j
public class PesaPointStatementReader {

    // ── Transaction type constants ────────────────────────────────────────────
    private static final String TXN_TYPE_MERCHANT_ACQ_FAMILY = "MERCHANT_ACQ_FAMILY";
    private static final String TXN_TYPE_MERCHANT_ACQ_OTHERS = "MERCHANT_ACQ_OTHERS";
    private static final String TXN_TYPE_CASH_MERCHANT_ACQ   = "CASH_MERCHANT_ACQ";
    private static final String TXN_TYPE_MANUAL_REVERSAL     = "MANUAL_REVERSAL_ACQ_FAMILY";
    private static final String TXN_TYPE_TXN_CHARGES         = "TXN_CHARGES";

    // Number patterns
    private static final Pattern DECIMAL_PATTERN          = Pattern.compile("-?[\\d,]+\\.\\d+");
    private static final Pattern DATE_PATTERN             = Pattern.compile("\\b(\\d{4}-\\d{2}-\\d{2})\\b");
    private static final Pattern REFERENCE_PATTERN        = Pattern.compile("Reference\\s*:\\s*([\\d\\-]+\\s*\\d+)");

    

    /**
     * Parses the Account Invoice page (page 2) and returns a list of Settlements.
     *
     * @param pdfPath       absolute path to the PesaPoint Statement PDF
     * @param accountNumber settlement account number (e.g. "41-102-1200001281")
     * @param glAccount     GL account to associate with all entries
     * @return list of populated Settlements objects ready for persistence
     * @throws IOException if the PDF cannot be read
     */
    public List<Settlements> readTransactionFile(File statementFile,  Date settlementDate) throws IOException {

        log.info("Now inside reading the statement file");

        List<Settlements> settlements = new ArrayList<>();

        try (PdfDocument pdf = new PdfDocument(new PdfReader(statementFile))) {

            // ── Extract text from page 2 only ────────────────────────────────
            String pageText = PdfTextExtractor.getTextFromPage(pdf.getPage(2));

            String referenceNumber = new SimpleDateFormat("ddMMyyyy").format(settlementDate);

            boolean pendingTransactionCharges = false;

        // ── Parse each line for known transaction descriptions ───────────
            for (String rawLine : pageText.split("\\r?\\n")) {
                String line = rawLine.trim();
                if (line.isEmpty()) continue;

                // ── 1. Merchant TXNs Acquired By Family Bank ─────────────────
                //    Column: DEBITS  →  partTranType = D
                if (line.startsWith("Merchant TXNs Acquired By Family Bank")) {
                    BigDecimal debit = extractLastNumber(line);
                    if (debit != null) {
                        settlements.add(build(
                                TXN_TYPE_MERCHANT_ACQ_FAMILY, "", "L50210026",
                                settlementDate, "", referenceNumber,
                                debit, "D",
                                "Merchant TXNs Acquired By Family Bank"));
                    }
                }

                // ── 2. Merchant TXNs Acquired By Others ──────────────────────
                //    Column: CREDITS  →  partTranType = C
                else if (line.startsWith("Merchant TXNs Acquired By Others")) {
                    BigDecimal credit = extractLastNumber(line);
                    if (credit != null) {
                        settlements.add(build(
                                TXN_TYPE_MERCHANT_ACQ_OTHERS, "", "L50210049",
                                settlementDate, "", referenceNumber,
                                credit, "C",
                                "Merchant TXNs Acquired By Others"));
                    }
                }

                // ── 3. Cash Merchant Txns Acq By Family Bank ─────────────────
                //    Column: CREDITS  →  partTranType = C
                else if (line.startsWith("Cash Merchant Txns Acq By Family Bank")) {
                    BigDecimal credit = extractLastNumber(line);
                    if (credit != null) {
                        settlements.add(build(
                                TXN_TYPE_CASH_MERCHANT_ACQ, "", "L50210049",
                                settlementDate, "", referenceNumber,
                                credit, "C",
                                "Cash Merchant Txns Acq By Family Bank"));
                    }
                }

                // ── 4. Manual Reversals PesaConnect Acq By Family Bank ────────
                //    Column: DEBITS  →  partTranType = D
                //    OPTIONAL: only added to settlements if the line exists in the PDF
                else if (line.startsWith("Manual Reversals PesaConnect Acq By Family Bank")
                      || line.startsWith("Manual Reversals for PesaConnect Acq By Family Bank")) {
                    BigDecimal debit = extractLastNumber(line);
                    if (debit != null) {
                        settlements.add(build(
                                TXN_TYPE_MANUAL_REVERSAL, "", "L50210049",
                                settlementDate, "", referenceNumber,
                                debit, "D",
                                "Manual Reversals PesaConnect Acq By Family Bank"));
                    }
                }    

                // ── 6. Transaction Charges summary line ───────────────────────
                //    Column: BALANCE  →  extract absolute value; sign → partTranType
                //    Negative balance  → partTranType = D
                //    Positive balance  → partTranType = C
                else if (line.startsWith("Transaction Charges") && line.contains("Credit Account")) {
                    log.info("Transction charge LINE LINE >> [{}]", line);

                    BigDecimal balance = extractLastNumber(line);
                    if (balance != null) {
                        String partTranType = balance.compareTo(BigDecimal.ZERO) < 0 ? "D" : "C";
                        settlements.add(build(
                                TXN_TYPE_TXN_CHARGES, "", "L50210026",
                                settlementDate, "", referenceNumber,
                                balance.abs(), partTranType,
                                "Transaction Charges"));
                        pendingTransactionCharges = false;
                    } else {
                        // Balance is on the next line — set flag and wait
                        pendingTransactionCharges = true;
                    }
                }
                // NEW: catch the orphaned balance value on the continuation line
                else if (pendingTransactionCharges) {
                    log.info("Transction charge LINE >> [{}]", line);

                    BigDecimal balance = extractLastNumber(line);
                    if (balance != null) {
                        String partTranType = balance.compareTo(BigDecimal.ZERO) < 0 ? "D" : "C";
                        settlements.add(build(
                                TXN_TYPE_TXN_CHARGES, "", "L50210026",
                                settlementDate, "", referenceNumber,
                                balance.abs(), partTranType,
                                "Transaction Charges"));
                    }
                    pendingTransactionCharges = false;
                }
            }
        }

        log.info("Transactions extracted from the statemt file  are .... {}", settlements);
        return settlements;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Builder helper
    // ─────────────────────────────────────────────────────────────────────────

    private static Settlements build(
            String transactionType,
            String accountNumber,
            String glAccount,
            Date settlementDate,
            String dateTimeStr,
            String referenceNumber,
            BigDecimal amount,
            String partTranType,
            String particular) {

        return Settlements.builder()
                .transactionType(transactionType)
                .cardNumber("")
                .accountNumber("")
                .gl_account(glAccount)
                .terminalNumber("")
                .settlementDate(settlementDate)
                .settlementTimeStamp(dateTimeStr)
                .referenceNumber(referenceNumber)
                .settlementAmount(amount)
                .subsidiary("KEN")
                .currency("KES")
                .partTranType(partTranType)
                .transParticular(particular)
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Parsing utilities
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Returns the LAST decimal number found in the line.
     * Handles comma-formatted values (e.g. "3,090.00") and negatives ("-3,235.11").
     */
    private static BigDecimal extractLastNumber(String text) {
        Matcher m = DECIMAL_PATTERN.matcher(text);
        String last = null;
        while (m.find()) last = m.group();
        return last != null ? new BigDecimal(last.replace(",", "")) : null;
    }

    /**
     * Returns the FIRST decimal number found in the string.
     * Used for the VERVE line where only the rate column is populated.
     */
    private static BigDecimal extractFirstNumber(String text) {
        Matcher m = DECIMAL_PATTERN.matcher(text);
        return m.find() ? new BigDecimal(m.group().replace(",", "")) : null;
    }

    /**
     * Extracts the statement date in yyyy-MM-dd format from the page header.
     */
    private static String extractDate(String text) {
        Matcher m = DATE_PATTERN.matcher(text);
        return m.find() ? m.group(1) : "";
    }

    /**
     * Extracts the Transaction Charges reference number from the page header
     * (e.g. "639485-04484-3").
     */
    private static String extractReference(String text) {
        Matcher m = REFERENCE_PATTERN.matcher(text);
        return m.find() ? m.group(1).replaceAll("\\s+", "") : "";
    }
}