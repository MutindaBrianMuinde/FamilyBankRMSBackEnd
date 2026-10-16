package co.ke.emtechhousee.emtr.Settlements.Interswitch.processors;

import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor;
import org.springframework.stereotype.Service;
import java.util.*;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;


@Slf4j
@Service
public class MpesaTransactionsReader {

    private static final Pattern TERMINAL_HEADER_PATTERN =
            Pattern.compile("^(\\d{8}\\s*-\\s*.+)$", Pattern.MULTILINE);

    private static final Pattern DATE_TIME_PATTERN =
            Pattern.compile("(\\d{1,2}/\\d{1,2}/\\d{4})\\s+(\\d{1,2}:\\d{2}:\\d{2})(AM|PM)");

    private static final Pattern AMOUNT_PATTERN =
            Pattern.compile("([\\d,]+)(?=\\s+\\d{6,})");

    private static final Pattern REFNUM_PATTERN = 
        Pattern.compile("([A-Za-z0-9]{12})\\s*$");        

    /** Matches Mpesa masked card token e.g. "UCO4XAKYSN|****4716" */
    private static final Pattern MPESA_CARD_TOKEN_PATTERN =
            Pattern.compile("([A-Z0-9]{10}\\|\\*{4}\\d{4})");


    public List<Settlements> readTransactionFile(File mpesaFile, Date settlementDate) {
        List<Settlements> settlements = new ArrayList<>();

        int totalRead = 0;
        int totalInserted = 0;
        int totalSkipped = 0;

        try (PdfDocument pdfDocument = new PdfDocument(new PdfReader(mpesaFile))) {
            int numberOfPages = pdfDocument.getNumberOfPages();

            for (int i = 1; i <= numberOfPages; i++) {
                String pageContent = PdfTextExtractor.getTextFromPage(pdfDocument.getPage(i));
                String[] lines = pageContent.split("\\r?\\n");

                String currentTerminal = "";

                for (String rawLine : lines) {
                    String line = rawLine.trim();
                    if (line.isEmpty()) continue;

                    // 1. Terminal header
                    Matcher terminalMatcher = TERMINAL_HEADER_PATTERN.matcher(line);
                    if (terminalMatcher.find()) {
                        currentTerminal = terminalMatcher.group(1).trim();
                        continue;
                    }

                    // 2. Only process lines with a REFNUM
                    Matcher refMatcher = REFNUM_PATTERN.matcher(line);
                    if (!refMatcher.find() || currentTerminal.isEmpty()) continue;

                    String refNum = refMatcher.group(1);

                    // Date & time
                    String dateTimeStr = "";
                    Matcher dtMatcher = DATE_TIME_PATTERN.matcher(line);
                    if (dtMatcher.find()) {
                        dateTimeStr = dtMatcher.group(1) + " " + dtMatcher.group(2) + dtMatcher.group(3);
                    }

                    // Amount
                    String amountStr = "";
                    Matcher amtMatcher = AMOUNT_PATTERN.matcher(line);
                    if (amtMatcher.find()) {
                        amountStr = amtMatcher.group(1).replace(",", "");
                    }

                    if (dateTimeStr.isEmpty() || amountStr.isEmpty()) continue;

                    // Mpesa card token e.g. "UCO4XAKYSN|****4716"
                    String cardToken = null;
                    Matcher tokenMatcher = MPESA_CARD_TOKEN_PATTERN.matcher(line);
                    if (tokenMatcher.find()) {
                        cardToken = tokenMatcher.group(1);
                    }

                    String transParticular = dateTimeStr + " " + cardToken + " " + refNum
                                + " Amount " + amountStr + " TID " + currentTerminal;

                    BigDecimal settlementAmount = new BigDecimal(amountStr);


                    Settlements transaction = Settlements.builder()
                            .transactionType("INTERSWITCH_MPESA_TRANSACTIONS")
                            .cardNumber(cardToken)          // null when token not present on line
                            .terminalNumber(currentTerminal)
                            .gl_account("L50210049")
                            .settlementDate(settlementDate)
                            .settlementTimeStamp(dateTimeStr)
                            .referenceNumber(refNum)
                            .settlementAmount(settlementAmount)
                            .subsidiary("KEN")
                            .currency("KES")
                            .partTranType("C")              // Mpesa is always a credit
                            .transParticular(transParticular)
                            .build();

                    settlements.add(transaction);
                }
            }
        } catch (IOException e) {
            log.error("Failed to read Mpesa PDF file: {}", mpesaFile.getName(), e);
        }

        logBoundaryTransactions(settlements);

        return settlements;
    }


    private void logBoundaryTransactions(List<Settlements> settlements) {
        int total = settlements.size();
        log.info("TotalINTERSWITCH_MPESA_TRANSACTIONSs parsed: {}", total);

        if (total == 0) {
            log.warn("NoINTERSWITCH_MPESA_TRANSACTIONS were parsed.");
            return;
        }

        int firstCount = Math.min(3, total);
        log.info("--- First {} INTERSWITCH_MPESA_TRANSACTIONS(s) ---", firstCount);
        for (int i = 0; i < firstCount; i++) {
            logTransaction("FIRST", i + 1, settlements.get(i));
        }

        if (total > 3) {
            int lastStart = total - Math.min(3, total - firstCount);
            log.info("--- Last {} INTERSWITCH_MPESA_TRANSACTIONS(s) ---", total - lastStart);
            for (int i = lastStart; i < total; i++) {
                logTransaction("LAST", i + 1, settlements.get(i));
            }
        }
    }

    private void logTransaction(String label, int position, Settlements txn) {
        log.info("[{}][#{}] refNum={} cardToken={} amount={} terminal={} date={}",
                label,
                position,
                txn.getReferenceNumber(),
                txn.getCardNumber(),
                txn.getSettlementAmount(),
                txn.getTerminalNumber(),
                txn.getSettlementTimeStamp());
    }
}