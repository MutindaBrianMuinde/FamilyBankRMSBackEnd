package co.ke.emtechhousee.emtr.Settlements.service.processors.pesalink.processors;


import co.ke.emtechhousee.emtr.Settlements.service.processors.pesalink.dtos.ReviewRow;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Slf4j
@Component
public class CsvGenerator {

    private static final String HEADER =
            "SOURCE_CODE,BATCH_NO,BRANCH_CODE,CURR_NO,UPLOAD_STAT," +
                    "FIN_CYCLE,PERIOD_CODE,CCY_CD,INITIATION_DATE,AMOUNT," +
                    "LCY_EQUIVALENT,EXCH_RATE,ACCOUNT,ACCOUNT_BRANCH,TXN_CODE," +
                    "DR_CR,VALUE_DATE,ADDL_TEXT,INSTRUMENT_NO";

    public byte[] generate(List<ReviewRow> rows) {

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             PrintWriter writer = new PrintWriter(
                     new OutputStreamWriter(baos, StandardCharsets.UTF_8))) {

            writer.println(HEADER);

            for (ReviewRow row : rows) {
                writer.println(buildCsvLine(row));
            }

            writer.flush();
            return baos.toByteArray();

        } catch (Exception e) {
            log.error("Failed to generate Pesalink CSV", e);
            throw new RuntimeException("CSV generation failed: " + e.getMessage(), e);
        }
    }

    private String buildCsvLine(ReviewRow row) {
        return String.join(",",
                safe(row.getSourceCode()),
                safe(row.getBatchNo()),
                safe(row.getBranchCode()),
                String.valueOf(row.getCurrNo()),
                safe(row.getUploadStat()),
                safe(row.getFinCycle()),
                safe(row.getPeriodCode()),
                safe(row.getCcyCd()),
                safe(row.getInitiationDate()),
                row.getAmount() != null ? row.getAmount().toPlainString() : "0.00",
                row.getLcyEquivalent() != null ? row.getLcyEquivalent().toPlainString() : "0.00",
                row.getExchRate() != null ? row.getExchRate().toPlainString() : "1",
                safe(row.getAccount()),
                safe(row.getAccountBranch()),
                safe(row.getTxnCode()),
                safe(row.getDrCr()),
                safe(row.getValueDate() != null ? row.getValueDate().toString() : ""),
                escapeCsv(row.getAddlText()),
                safe(row.getInstrumentNo())
        ) + ",~~END~~";
    }


    private String escapeCsv(String value) {
        if (value == null) return "";
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }
}