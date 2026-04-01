package co.ke.emtechhousee.emtr.Settlements.MoneyGram;

import co.ke.emtechhousee.emtr.Settlements.MoneyGram.dto.MoneyGamDailySummaryRecord;
import co.ke.emtechhousee.emtr.Settlements.MoneyGram.dto.MoneyGramTransactionRecord;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

@Slf4j
@Service
public class IMTSettlementEngine {

    /** Date format used for sheet names and remarks. */
    private static final String SETTLEMENT_DATE_PATTERN = "dd.MM.yyyy";

    // ─────────────────────────────────────────────────────────────────────────
    // Public entry point
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Runs the MoneyGram settlement process:
     * <ol>
     *   <li>Sums {@code totalAmount} across all activity records.</li>
     *   <li>Locates the <em>Net Total (LOC)</em> row in the daily summary
     *       (the row whose {@code tranType} contains "net", case-insensitive).</li>
     *   <li>Asserts the two totals are equal — throws
     *       {@link ReconciliationMismatchException} if they differ.</li>
     *   <li>Derives {@code remarks} for every activity record and writes the
     *       settlement Excel report.</li>
     * </ol>
     *
     * @param activity   records from {@code MoneyGramDailyActivityFileReader}
     * @param summary    records from {@code MoneyGramDailySummaryFileReader}
     * @param reconDate  settlement date string, e.g. {@code "2026-03-09"}
     * @param outputPath absolute path of the XLSX file to create
     * @return the written {@link File}
     */
    public File settleMoneygram(
            List<MoneyGramTransactionRecord> activity,
            List<MoneyGamDailySummaryRecord>  summary,
            String reconDate,
            String outputPath) {

        if (activity == null || activity.isEmpty()) {
            throw new IllegalArgumentException("Activity records must not be null or empty.");
        }
        if (summary == null || summary.isEmpty()) {
            throw new IllegalArgumentException("Summary records must not be null or empty.");
        }

        // ── Step 1: sum activity totalAmounts ─────────────────────────────────
        BigDecimal activityTotal = activity.stream()
                .map(r -> r.getTotalAmount() != null ? r.getTotalAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        log.info("MoneyGram activity total ({}): {}", reconDate, activityTotal);

        // ── Step 2: locate the Net Total (LOC) row in the summary ─────────────
        MoneyGamDailySummaryRecord netTotalRow = summary.stream()
                .filter(r -> r.getTranType() != null
                        && r.getTranType().toLowerCase(Locale.ENGLISH).contains("net"))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Cannot find 'Net Total' row in MoneyGram daily summary for " + reconDate +
                        ". Verify the summary file is correct."));

        BigDecimal summaryLocTotal = netTotalRow.getTotalAmount();
        if (summaryLocTotal == null) {
            throw new IllegalStateException(
                    "Net Total row has a null totalAmount in the summary for " + reconDate + ".");
        }
        log.info("MoneyGram summary Net Total (LOC) ({}): {}", reconDate, summaryLocTotal);

        // ── Step 3: reconciliation check ──────────────────────────────────────
        if (activityTotal.compareTo(summaryLocTotal) != 0) {
            String message = String.format(
                    "MoneyGram reconciliation FAILED for %s: " +
                    "activity total = %s, summary Net Total (LOC) = %s, difference = %s",
                    reconDate,
                    activityTotal.toPlainString(),
                    summaryLocTotal.toPlainString(),
                    activityTotal.subtract(summaryLocTotal).toPlainString());
            log.error(message);
            throw new ReconciliationMismatchException(message);
        }
        log.info("MoneyGram reconciliation PASSED for {} — totals match: {}", reconDate, activityTotal);

        // ── Step 4: derive remarks and write settlement report ────────────────
        String formattedDate = formatSettlementDate(reconDate);
        List<MoneyGramTransactionRecord> enriched = activity.stream()
                .map(r -> {
                    String remarks = "REF: " + (r.getTranRef() != null ? r.getTranRef() : "") +
                                     "  " + formattedDate;
                    return MoneyGramTransactionRecord.builder()
                            .tranDate(r.getTranDate())
                            .tranId(r.getTranId())
                            .tranRef(r.getTranRef())
                            .legacyid(r.getLegacyid())
                            .branchName(r.getBranchName())
                            .branchCode(r.getBranchCode())
                            .accountNumber(r.getAccountNumber())
                            .tranType(r.getTranType())
                            .baseAmount(r.getBaseAmount())
                            .feeAmount(r.getFeeAmount())
                            .commAmount(r.getCommAmount())
                            .totalAmount(r.getTotalAmount())
                            .remarks(remarks)
                            .build();
                })
                .toList();

        return generateSettlementReport(enriched, formattedDate, outputPath);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Settlement report writer
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Writes the settlement activity report as an XLSX file.
     *
     * <p>Sheet name = {@code formattedDate} (dd.MM.yyyy).
     * Column order:
     * <pre>
     *  1  Ref            (tranRef)
     *  2  Branch Name    (branchName)
     *  3  Tran Amount    (totalAmount  — #,##0.00)
     *  4  Tran Type      (tranType)
     *  5  Account        (empty for now)
     *  6  Branch Code    (empty for now)
     *  7  Remarks        (REF: {ref}  dd.MM.yyyy)
     * </pre>
     */
    private File generateSettlementReport(List<MoneyGramTransactionRecord> records, String formattedDate, String outputPath) {

        try (XSSFWorkbook workbook = new XSSFWorkbook()) {

            Sheet sheet = workbook.createSheet(formattedDate);

            // ── Styles ────────────────────────────────────────────────────────
            CellStyle headerStyle = workbook.createCellStyle();
            Font font = workbook.createFont();
            font.setBold(true);
            headerStyle.setFont(font);

            DataFormat df = workbook.createDataFormat();
            CellStyle amountStyle = workbook.createCellStyle();
            amountStyle.setDataFormat(df.getFormat("#,##0.00"));

            // ── Header row ────────────────────────────────────────────────────
            String[] headers = {"Ref", "Branch Name", "Tran Amount", "Tran Type",
                                 "Account", "Branch Code", "Remarks"};
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
            }

            // ── Data rows ─────────────────────────────────────────────────────
            int rowIdx = 1;
            for (MoneyGramTransactionRecord r : records) {
                Row row = sheet.createRow(rowIdx++);

                setString(row, 0, r.getTranRef());
                setString(row, 1, r.getBranchName());
                setAmount(row, 2, r.getTotalAmount(), amountStyle);
                setString(row, 3, r.getTranType());
                setString(row, 4, "");   // Account — empty for now
                setString(row, 5, "");   // Branch Code — empty for now
                setString(row, 6, r.getRemarks());
            }

            // ── Auto-size ─────────────────────────────────────────────────────
            for (int i = 0; i < headers.length; i++) {
                sheet.autoSizeColumn(i);
            }

            // ── Write ─────────────────────────────────────────────────────────
            File out = new File(outputPath);
            if (out.getParentFile() != null) out.getParentFile().mkdirs();
            try (FileOutputStream fos = new FileOutputStream(out)) {
                workbook.write(fos);
            }

            log.info("Settlement report written → '{}' ({} row(s))", out.getAbsolutePath(), records.size());
            return out;

        } catch (IOException e) {
            throw new RuntimeException("Failed to write settlement report: " + e.getMessage(), e);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Converts an ISO-style reconDate ({@code yyyy-MM-dd}) to {@code dd.MM.yyyy}.
     * Falls back to the raw string if parsing fails so the engine never crashes on date format.
     */
    private String formatSettlementDate(String reconDate) {
        try {
            SimpleDateFormat in  = new SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH);
            SimpleDateFormat out = new SimpleDateFormat(SETTLEMENT_DATE_PATTERN, Locale.ENGLISH);
            in.setLenient(false);
            Date d = in.parse(reconDate);
            return out.format(d);
        } catch (Exception e) {
            log.warn("Could not reformat reconDate '{}' — using as-is", reconDate);
            return reconDate;
        }
    }

    private static void setString(Row row, int col, String value) {
        row.createCell(col).setCellValue(value != null ? value : "");
    }

    private static void setAmount(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        if (value != null) {
            cell.setCellValue(value.doubleValue());
            cell.setCellStyle(style);
        } else {
            cell.setCellValue("");
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Exceptions
    // ─────────────────────────────────────────────────────────────────────────

    /** Thrown when the activity total does not match the summary Net Total (LOC). */
    public static class ReconciliationMismatchException extends RuntimeException {
        public ReconciliationMismatchException(String message) {
            super(message);
        }
    }
}

