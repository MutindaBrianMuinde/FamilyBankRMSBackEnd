package co.ke.emtechhousee.emtr.Settlements.MoneyGram;

import co.ke.emtechhousee.emtr.Settlements.MoneyGram.dto.MoneyGamDailySummaryRecord;
import co.ke.emtechhousee.emtr.Settlements.MoneyGram.dto.MoneyGramTransactionRecord;
import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MoneyGramSettlementEngine {

    private final SettlementRepository settlementRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;

    // ─────────────────────────────────────────────────────────────────────────
    // Rate constants — update here to adjust settlement computation rules
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Portion of {@code feeAmount} included in the send transaction's posted total.
     * Formula: sendTotal = baseAmount + (SEND_FEE_INCLUSION_RATE × feeAmount)
     */
    private static final BigDecimal SEND_FEE_INCLUSION_RATE = new BigDecimal("0.40");

    /**
     * Portion of {@code feeAmount} used for the standalone Commission settlement row.
     * Formula: commissionTotal = SEND_COMMISSION_RATE × feeAmount
     */
    private static final BigDecimal SEND_COMMISSION_RATE = new BigDecimal("0.20");

    /** Decimal scale applied to all derived amounts (2 d.p., HALF_UP). */
    private static final int          AMOUNT_SCALE = 2;
    private static final RoundingMode ROUNDING     = RoundingMode.HALF_UP;

    /** Date format used for Excel sheet names and narration strings. */
    private static final String SETTLEMENT_DATE_PATTERN = "dd.MM.yyyy";

    // ─────────────────────────────────────────────────────────────────────────
    // Public entry point
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Runs the MoneyGram settlement process:
     * <ol>
     *   <li>Reconciles the sum of activity {@code totalAmount} values against the
     *       Net Total (LOC) row in the daily summary.</li>
     *   <li>Expands each Send record ("D") into three settlement rows:
     *       <ul>
     *         <li>Modified Send  — totalAmount = baseAmount + 20% × feeAmount</li>
     *         <li>Excise Duty    — totalAmount = commAmount</li>
     *         <li>Commission     — totalAmount = 40% × feeAmount</li>
     *       </ul></li>
     *   <li>Writes the settlement XLSX in the order:
     *       Receive → Excise Duty → Commission → Send.</li>
     * </ol>
     *
     * @param activity   records from {@code MoneyGramDailyActivityFileReader}
     * @param summary    records from {@code MoneyGramDailySummaryFileReader}
     * @param reconDate  settlement date, e.g. {@code "2026-03-09"}
     * @param outputPath absolute path of the XLSX file to create
     * @return the written {@link File}
     */
    public File settleMoneygram(
            List<MoneyGramTransactionRecord> activity,
            List<MoneyGamDailySummaryRecord>  summary,
            String reconDate,
            Long glMaintenanceId,
            String outputPath) {

        if (activity == null || activity.isEmpty())
            throw new IllegalArgumentException("Activity records must not be null or empty.");
        if (summary == null || summary.isEmpty())
            throw new IllegalArgumentException("Summary records must not be null or empty.");

        // ── Step 1: sum original totalAmounts for reconciliation ──────────────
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
        if (summaryLocTotal == null)
            throw new IllegalStateException(
                    "Net Total row has a null totalAmount in the summary for " + reconDate + ".");
        log.info("MoneyGram summary Net Total (LOC) ({}): {}", reconDate, summaryLocTotal);

        // ── Step 3: reconciliation check ──────────────────────────────────────
        if (activityTotal.compareTo(summaryLocTotal) != 0) {
            String msg = String.format(
                    "MoneyGram reconciliation FAILED for %s: " +
                    "activity total = %s, summary Net Total (LOC) = %s, difference = %s",
                    reconDate,
                    activityTotal.toPlainString(),
                    summaryLocTotal.toPlainString(),
                    activityTotal.subtract(summaryLocTotal).toPlainString());
            log.error(msg);
            throw new ReconciliationMismatchException(msg);
        }
        log.info("MoneyGram reconciliation PASSED for {} — totals match: {}", reconDate, activityTotal);

        // ── Step 4: build ordered settlement rows and write report ────────────
        String formattedDate = formatSettlementDate(reconDate);
        List<MoneyGramTransactionRecord> settlementRows = buildSettlementRows(activity, formattedDate);

        long sendCount    = activity.stream().filter(r -> "D".equals(r.getTranType())).count();
        long receiveCount = activity.stream().filter(r -> "C".equals(r.getTranType())).count();
        log.info("Settlement row breakdown — {} receive | {} excise-duty | {} commission | {} send = {} total rows",
                receiveCount, sendCount, sendCount, sendCount, settlementRows.size());

        File report = generateSettlementReport(settlementRows, formattedDate, outputPath);
        saveToDatabase(settlementRows, glMaintenanceId, reconDate);
        return report;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Settlement row construction
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Builds the final ordered list of settlement rows.
     *
     * <p>Output order:
     * <ol>
     *   <li>Receive rows ("C") — passed through unchanged, REF narration.</li>
     *   <li>Excise Duty rows  — one per Send; totalAmount = commAmount.</li>
     *   <li>Commission rows   — one per Send; totalAmount = 40% × feeAmount.</li>
     *   <li>Modified Send rows — one per Send; totalAmount = baseAmount + 20% × feeAmount.</li>
     * </ol>
     */
    private List<MoneyGramTransactionRecord> buildSettlementRows(
            List<MoneyGramTransactionRecord> activity, String formattedDate) {

        List<MoneyGramTransactionRecord> receiveRows     = new ArrayList<>();
        List<MoneyGramTransactionRecord> exciseDutyRows  = new ArrayList<>();
        List<MoneyGramTransactionRecord> commissionRows  = new ArrayList<>();
        List<MoneyGramTransactionRecord> sendRows        = new ArrayList<>();

        for (MoneyGramTransactionRecord r : activity) {
            String type = r.getTranType();

            if ("C".equals(type)) {
                // ── Receive ──────────────────────────────────────────────────
                // File amount  : raw totalAmount from the activity file
                // Posting amount: absolute value — always a positive credit
                BigDecimal fileAmt    = r.getTotalAmount() != null ? r.getTotalAmount() : BigDecimal.ZERO;
                BigDecimal postingAmt = fileAmt.abs();
                receiveRows.add(settlementRow(r, fileAmt, postingAmt, "C",
                        "REF: " + ref(r) + "  " + formattedDate));

            } else if ("D".equals(type)) {
                BigDecimal fee  = r.getFeeAmount()  != null ? r.getFeeAmount()  : BigDecimal.ZERO;
                BigDecimal base = r.getBaseAmount() != null ? r.getBaseAmount() : BigDecimal.ZERO;
                BigDecimal comm = r.getCommAmount() != null ? r.getCommAmount() : BigDecimal.ZERO;

                // ── Excise Duty row ──────────────────────────────────────────
                // File amount  : ZERO (this row is derived; it has no direct file column)
                // Posting amount: |commAmount| — positive credit
                exciseDutyRows.add(settlementRow(r, BigDecimal.ZERO, comm.abs(), "C",
                        "EXCISE DUTY " + ref(r) + " " + formattedDate));

                // ── Commission row ───────────────────────────────────────────
                // File amount  : ZERO (derived row)
                // Posting amount: |20% × feeAmount| — positive credit
                BigDecimal commPosting = fee.multiply(SEND_COMMISSION_RATE)
                                            .setScale(AMOUNT_SCALE, ROUNDING)
                                            .abs();
                commissionRows.add(settlementRow(r, BigDecimal.ZERO, commPosting, "C",
                        "COMMISSION " + ref(r) + " " + formattedDate));

                // ── Modified Send row ────────────────────────────────────────
                // File amount  : raw totalAmount from the activity file
                // Posting amount: -(|baseAmount + 40% × feeAmount|) — negative debit
                BigDecimal rawFileAmt  = r.getTotalAmount() != null ? r.getTotalAmount() : BigDecimal.ZERO;
                BigDecimal sendPosting = base.add(
                        fee.multiply(SEND_FEE_INCLUSION_RATE).setScale(AMOUNT_SCALE, ROUNDING))
                        .abs().negate();  // always a negative debit
                sendRows.add(settlementRow(r, rawFileAmt, sendPosting, "D",
                        "REF: " + ref(r) + "  " + formattedDate));

            } else {
                // ── Unknown type: include as-is, warn ────────────────────────
                log.warn("Unexpected tranType '{}' for tranRef '{}' — included unchanged", type, r.getTranRef());
                BigDecimal fileAmt = r.getTotalAmount() != null ? r.getTotalAmount() : BigDecimal.ZERO;
                receiveRows.add(settlementRow(r, fileAmt, fileAmt.abs(), type,
                        "REF: " + ref(r) + "  " + formattedDate));
            }
        }

        List<MoneyGramTransactionRecord> ordered = new ArrayList<>();
        ordered.addAll(receiveRows);
        ordered.addAll(exciseDutyRows);
        ordered.addAll(commissionRows);
        ordered.addAll(sendRows);
        return ordered;
    }

    // ── Builder helper ────────────────────────────────────────────────────────

    /**
     * Builds one settlement row from a source activity record, overriding:
     * <ul>
     *   <li>{@code totalAmount}   — raw file amount (zero for derived rows)</li>
     *   <li>{@code postingAmount} — core-banking posting value (credits +ve, debits -ve)</li>
     *   <li>{@code tranType}      — final posting type ("C" or "D")</li>
     *   <li>{@code remarks}       — narration string</li>
     * </ul>
     * All other fields are carried over unchanged from the source record.
     */
    private static MoneyGramTransactionRecord settlementRow(
            MoneyGramTransactionRecord r,
            BigDecimal fileAmount,
            BigDecimal postingAmount,
            String tranType,
            String remarks) {
        return MoneyGramTransactionRecord.builder()
                .tranDate(r.getTranDate())
                .tranId(r.getTranId())
                .tranRef(r.getTranRef())
                .legacyid(r.getLegacyid())
                .branchName(r.getBranchName())
                .branchCode(r.getBranchCode())
                .accountNumber(r.getAccountNumber())
                .tranType(tranType)
                .baseAmount(r.getBaseAmount())
                .feeAmount(r.getFeeAmount())
                .commAmount(r.getCommAmount())
                .totalAmount(fileAmount)
                .postingAmount(postingAmount)
                .remarks(remarks)
                .build();
    }

    private static String ref(MoneyGramTransactionRecord r) {
        return r.getTranRef() != null ? r.getTranRef() : "";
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
     *  A  Ref            (tranRef)
     *  B  Branch Name    (branchName)
     *  C  Tran Amount    (totalAmount — #,##0.00)
     *  D  Tran Type      (tranType)
     *  E  Account        (accountNumber)
     *  F  Branch Code    (branchCode)
     *  G  Remarks        (narration)
     * </pre>
     */
    private File generateSettlementReport(
            List<MoneyGramTransactionRecord> records,
            String formattedDate,
            String outputPath) {

        try (XSSFWorkbook workbook = new XSSFWorkbook()) {

            Sheet sheet = workbook.createSheet(formattedDate);

            // ── Styles ────────────────────────────────────────────────────────
            CellStyle headerStyle = workbook.createCellStyle();
            Font font = workbook.createFont();
            font.setBold(true);
            headerStyle.setFont(font);

            DataFormat df = workbook.createDataFormat();

            // Standard amount format for the raw file amounts column
            CellStyle fileAmountStyle = workbook.createCellStyle();
            fileAmountStyle.setDataFormat(df.getFormat("#,##0.00"));

            // Accounting format: positives as-is, negatives in parentheses (Excel convention)
            // e.g.  1,234.56  →  1,234.56
            //      -1,234.56  →  (1,234.56)
            CellStyle postingAmountStyle = workbook.createCellStyle();
            postingAmountStyle.setDataFormat(df.getFormat("#,##0.00_);(#,##0.00)"));

            // ── Header row ────────────────────────────────────────────────────
            String[] headers = {"Ref", "Branch Name", "File Amount", "Posting Amount",
                                 "Tran Type", "Account", "Branch Code", "Remarks"};
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
            }

            // ── Data rows ─────────────────────────────────────────────────────
            // Column layout:
            //  A  Ref             B  Branch Name
            //  C  File Amount     (raw activity-file value; 0 for derived rows)
            //  D  Posting Amount  (core-banking value; credits +ve, debits shown as (x))
            //  E  Tran Type       F  Account   G  Branch Code   H  Remarks
            int rowIdx = 1;
            for (MoneyGramTransactionRecord r : records) {
                Row row = sheet.createRow(rowIdx++);
                setString(row, 0, r.getTranRef());
                setString(row, 1, r.getBranchName());
                setAmount(row, 2, r.getTotalAmount(),   fileAmountStyle);
                setAmount(row, 3, r.getPostingAmount(), postingAmountStyle);
                setString(row, 4, r.getTranType());
                setString(row, 5, r.getAccountNumber());
                setString(row, 6, r.getBranchCode());
                setString(row, 7, r.getRemarks());
            }

            // ── Auto-size all columns ─────────────────────────────────────────
            for (int i = 0; i < headers.length; i++) {
                sheet.autoSizeColumn(i);
            }

            // ── Write file ────────────────────────────────────────────────────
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
    // Generic helpers
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Converts an ISO reconDate ({@code yyyy-MM-dd}) to the settlement display format
     * ({@code dd.MM.yyyy}).  Falls back to the raw string on parse failure so the
     * engine never crashes due to date formatting.
     */
    private String formatSettlementDate(String reconDate) {
        try {
            SimpleDateFormat in  = new SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH);
            SimpleDateFormat out = new SimpleDateFormat(SETTLEMENT_DATE_PATTERN, Locale.ENGLISH);
            in.setLenient(false);
            return out.format(in.parse(reconDate));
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
    // Exception
    // ─────────────────────────────────────────────────────────────────────────

    // ─────────────────────────────────────────────────────────────────────────
    // Database persistence
    // ─────────────────────────────────────────────────────────────────────────

    private void saveToDatabase(List<MoneyGramTransactionRecord> rows,
                                Long glMaintenanceId, String reconDate) {
        try {
            GlMaintenance gl = glMaintenanceRepository.findById(glMaintenanceId)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "GL Maintenance not found: " + glMaintenanceId));
            ModuleType moduleType = gl.getModuleType();
            Date settlementDate   = java.sql.Date.valueOf(LocalDate.parse(reconDate));

            List<Settlements> entities = rows.stream()
                    .map(r -> Settlements.builder()
                            .settlementDate(r.getTranDate() != null ? r.getTranDate() : settlementDate)
                            .referenceNumber(r.getTranRef())
                            .gl_account(r.getAccountNumber())
                            .partTranType(r.getTranType())
                            .settlementAmount(r.getPostingAmount())
                            .tranId(r.getTranId())
                            .legacyId(r.getLegacyid())
                            .branchCode(r.getBranchCode())
                            .branchName(r.getBranchName())
                            .baseAmount(r.getBaseAmount())
                            .feeAmount(r.getFeeAmount())
                            .commAmount(r.getCommAmount())
                            .totalAmount(r.getTotalAmount())
                            .remarks(r.getRemarks())
                            .glMaintenance(gl)
                            .moduleType(moduleType)
                            .build())
                    .collect(Collectors.toList());

            settlementRepository.saveAll(entities);
            log.info("Saved {} MoneyGram settlement rows to DB for {}", entities.size(), reconDate);
        } catch (Exception e) {
            log.error("Failed to save MoneyGram settlement rows to DB for {}: {}",
                    reconDate, e.getMessage(), e);
        }
    }

    /** Thrown when the activity total does not match the summary Net Total (LOC). */
    public static class ReconciliationMismatchException extends RuntimeException {
        public ReconciliationMismatchException(String message) {
            super(message);
        }
    }
}

