package co.ke.emtechhousee.emtr.ReconEngine.services.kba.training;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;

import java.io.BufferedReader;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;


public class FileLoader {

    private static final SimpleDateFormat DATE_FMT = new SimpleDateFormat("dd-MM-yyyy");

    public List<Transactions> load(Path csvPath) throws IOException {
        List<Transactions> result = new ArrayList<>();

        try (BufferedReader reader = Files.newBufferedReader(csvPath)) {
            String headerLine = reader.readLine();
            if (headerLine == null) return result;
            String[] headers = headerLine.split(",", -1);

            String line;
            long rowNum = 0;
            while ((line = reader.readLine()) != null) {
                rowNum++;
                if (line.isBlank()) continue;
                String[] cols = line.split(",", -1);
                if (cols.length != headers.length) {
                    continue;
                }
                result.add(toTransaction(headers, cols, rowNum));
            }
        }
        return result;
    }

    private Transactions toTransaction(String[] headers, String[] cols, long rowNum) {
        String branch = col(headers, cols, "BRANCH");
        String acNo = col(headers, cols, "AC_NO");
        String entrySrNo = col(headers, cols, "AC_ENTRY_SR_NO");
        String trnRefNo = col(headers, cols, "TRN_REF_NO");
        String tranDt = col(headers, cols, "TRN_DT");
        String valueDt = col(headers, cols, "VALUE_DT");
        String remarks = col(headers, cols, "REMARKS");
        String ref = col(headers, cols, "REF");
        String ccy = col(headers, cols, "AC_CCY");
        String tranType = col(headers, cols, "TRAN_TYPE");
        String tranAmount = col(headers, cols, "TRAN_AMOUNT");
        String rrn = col(headers, cols, "XREF");
        String runningBalance = col(headers, cols, "RUNNING_BALANCE");
        String status = col(headers, cols, "STATUS");

        return Transactions.builder()
                .branch(branch)
                .accountNumber(acNo)
                .customerAccount(acNo)
                .tranId(isBlank(entrySrNo) ? "ROW_" + rowNum : entrySrNo)
                .refNum(isBlank(trnRefNo) ? ref : trnRefNo)
                .tranDate(parseDate(tranDt))
                .valueDate(parseDate(valueDt))
                .tranRemarks(remarks)
                .transactionCurrency(ccy)
                .accountCurrency(ccy)
                .tranType(tranType)
                .tranAmount(parseAmount(tranAmount))
                .rrn(isBlank(rrn) ? null : rrn)
                .runningBalance(parseAmount(runningBalance))
                .status(isBlank(status) ? null : status.trim())
                .build();
    }

    private String col(String[] headers, String[] cols, String name) {
        for (int i = 0; i < headers.length; i++) {
            if (headers[i].trim().equalsIgnoreCase(name)) {
                return i < cols.length ? cols[i] : null;
            }
        }
        return null;
    }

    private Date parseDate(String raw) {
        if (isBlank(raw)) return null;
        try {
            return DATE_FMT.parse(raw.trim());
        } catch (ParseException e) {
            return null;
        }
    }

    private BigDecimal parseAmount(String raw) {
        if (isBlank(raw)) return null;
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}