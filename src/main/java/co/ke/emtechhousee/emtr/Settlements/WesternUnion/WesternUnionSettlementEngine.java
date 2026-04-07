package co.ke.emtechhousee.emtr.Settlements.WesternUnion;

import co.ke.emtechhousee.emtr.Settlements.WesternUnion.dto.WesternUnionActivityRecord;
import co.ke.emtechhousee.emtr.Settlements.WesternUnion.dto.WesternUnionCommissionRecord;
import co.ke.emtechhousee.emtr.Settlements.WesternUnion.dto.WesternUnionSummaryRecord;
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

/**
 * Settlement engine for Western Union IMT transactions.
 *
 * <p>Three input sources are required:
 * <ol>
 *   <li><b>Activity file</b>  — per-transaction Send ("S") / Pay ("P") records</li>
 *   <li><b>Commission file</b> — agent commission totals per account</li>
 *   <li><b>Summary file</b>   — one LOC settlement row used for reconciliation</li>
 * </ol>
 *
 * <h3>Reconciliation</h3>
 * <pre>
 *   locTotal            = principleAmountLoc + chargesAmountLoc + fxAmountLoc   (summary)
 *   activitySettlement  = Σ settlementAmount  (P→baseAmount, S→base+fee+tax)   (activity)
 *   commissionTotal     = Σ totalCommission                                      (commission)
 *
 *   locTotal + activitySettlement + commissionTotal  must equal  0
 * </pre>
 *
 * <h3>Settlement report row order</h3>
 * <ol>
 *   <li>Pay (P) rows</li>
 *   <li>Excise Duty rows (one per Send, taxAmount)</li>
 *   <li>Commission FX Gain rows (45% of each totalCommission)</li>
 *   <li>Commission rows (45% of each totalCommission)</li>
 *   <li>Market Share lump-sum (10% of each totalCommission, accumulated into one row)</li>
 *   <li>Send (S) rows</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WesternUnionSettlementEngine {

    private final SettlementRepository settlementRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;

    // ─────────────────────────────────────────────────────────────────────────
    // Rate constants — update here to adjust settlement computation rules
    // ─────────────────────────────────────────────────────────────────────────

    /** Portion of {@code totalCommission} booked as FX Gain per commission record. */
    private static final BigDecimal COMM_FX_GAIN_RATE   = new BigDecimal("0.45");

    /** Portion of {@code totalCommission} booked as Comm Account per commission record. */
    private static final BigDecimal COMM_ACCOUNT_RATE   = new BigDecimal("0.45");
    // Note: the remaining 10% market-share is derived as totalAbs - fxGain - commAmt (exact remainder).

    /** Decimal scale for all derived amounts (2 d.p., HALF_UP). */
    private static final int          AMOUNT_SCALE = 2;
    private static final RoundingMode ROUNDING     = RoundingMode.HALF_UP;

    /** Accounting-format pattern: positives as-is, negatives displayed as (x.xx). */
    private static final String ACCOUNTING_FORMAT   = "#,##0.00_);(#,##0.00)";
    private static final String PLAIN_AMOUNT_FORMAT = "#,##0.00";
    private static final String SETTLEMENT_DATE_PATTERN = "dd.MM.yyyy";

    // ─────────────────────────────────────────────────────────────────────────
    // Public entry point
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Runs the Western Union settlement process and writes the XLSX report.
     *
     * @param activity   records from {@code WesternUnionDailyActivityFileReader}
     * @param commission records from {@code WesternUnionCommissionFileReader}
     * @param summary    records from {@code WesternUnionSummaryFileReader}
     * @param reconDate  settlement date, e.g. {@code "2026-03-09"}
     * @param outputPath absolute path of the XLSX file to create
     * @return the written {@link File}
     */
    public File settleWesternUnion(
            List<WesternUnionActivityRecord>   activity,
            List<WesternUnionCommissionRecord> commission,
            List<WesternUnionSummaryRecord>    summary,
            String reconDate,
            Long glMaintenanceId,
            String outputPath) {

        if (activity   == null || activity.isEmpty())
            throw new IllegalArgumentException("WU activity records must not be null or empty.");
        if (commission == null || commission.isEmpty())
            throw new IllegalArgumentException("WU commission records must not be null or empty.");
        if (summary    == null || summary.isEmpty())
            throw new IllegalArgumentException("WU summary records must not be null or empty.");

        String formattedDate = formatSettlementDate(reconDate);

        // ── Step 1: derive settlementAmount for each activity record ──────────
        List<WesternUnionActivityRecord> enriched = deriveSettlementAmounts(activity, formattedDate);

        // ── Step 2: reconciliation check ──────────────────────────────────────
        reconcile(enriched, commission, summary, reconDate);

        // ── Step 3: build ordered settlement rows ─────────────────────────────
        List<WuSettlementRow> rows = buildSettlementRows(enriched, commission, formattedDate);

        log.info("WU settlement row breakdown ({}) — {} total rows", reconDate, rows.size());

        // ── Step 4: write report ──────────────────────────────────────────────
        File report = generateSettlementReport(rows, formattedDate, outputPath);
        saveToDatabase(rows, glMaintenanceId, reconDate);
        return report;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Step 1 — derive settlementAmount & narration on activity records
    // ─────────────────────────────────────────────────────────────────────────

    private List<WesternUnionActivityRecord> deriveSettlementAmounts(
            List<WesternUnionActivityRecord> activity, String formattedDate) {

        List<WesternUnionActivityRecord> result = new ArrayList<>(activity.size());
        for (WesternUnionActivityRecord r : activity) {
            BigDecimal settAmt = computeSettlementAmount(r);
            String narration = "REF: " + mtcn(r) + "  " + formattedDate;
            result.add(WesternUnionActivityRecord.builder()
                    .tranDate(r.getTranDate())
                    .mtcn(r.getMtcn())
                    .tranType(r.getTranType())
                    .terminalId(r.getTerminalId())
                    .account(r.getAccount())
                    .baseAmount(r.getBaseAmount())
                    .feeAmount(r.getFeeAmount())
                    .taxAmount(r.getTaxAmount())
                    .settlementAmount(settAmt)
                    .remarks(narration)
                    .build());
        }
        return result;
    }

    /**
     * P (Pay)  : settlementAmount = +|baseAmount|                          — positive credit
     * S (Send) : settlementAmount = -(|baseAmount| + |feeAmount| + |taxAmount|) — negative debit
     * abs() is applied before summing so mixed-sign file values don't cancel each other.
     */
    private static BigDecimal computeSettlementAmount(WesternUnionActivityRecord r) {
        BigDecimal base = r.getBaseAmount() != null ? r.getBaseAmount() : BigDecimal.ZERO;
        String type = r.getTranType();
        if ("P".equalsIgnoreCase(type)) {
            return base.abs();
        } else if ("S".equalsIgnoreCase(type)) {
            BigDecimal fee = r.getFeeAmount() != null ? r.getFeeAmount() : BigDecimal.ZERO;
            BigDecimal tax = r.getTaxAmount() != null ? r.getTaxAmount() : BigDecimal.ZERO;
            return base.abs().add(fee.abs()).add(tax.abs()).negate();
        } else {
            log.warn("Unknown WU tranType '{}' for MTCN '{}' — treating settlementAmount as baseAmount",
                    type, r.getMtcn());
            return base;
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Step 2 — reconciliation
    // ─────────────────────────────────────────────────────────────────────────

    private void reconcile(
            List<WesternUnionActivityRecord>   activity,
            List<WesternUnionCommissionRecord> commission,
            List<WesternUnionSummaryRecord>    summary,
            String reconDate) {

        // Sum summary LOC columns (single row — principle + charges + fx)
        BigDecimal locTotal = summary.stream()
                .map(r -> safeAdd(safeAdd(r.getPrincipleAmountLoc(), r.getChargesAmountLoc()),
                        r.getFxAmountLoc()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        log.info("WU summary LOC total ({}): {}", reconDate, locTotal);

        // Sum activity settlement amounts (signs respected: Pay +ve, Send -ve)
        BigDecimal activityTotal = activity.stream()
                .map(r -> r.getSettlementAmount() != null ? r.getSettlementAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        log.info("WU activity settlement total ({}): {}", reconDate, activityTotal);

        // Sum excise duty amounts from Send records (taxAmount, always taken as absolute/positive)
        BigDecimal exciseDutyTotal = activity.stream()
                .filter(r -> "S".equalsIgnoreCase(r.getTranType()))
                .map(r -> r.getTaxAmount() != null ? r.getTaxAmount().abs() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        log.info("WU excise duty total ({}): {}", reconDate, exciseDutyTotal);

        // Sum commission total commissions
        BigDecimal commissionTotal = commission.stream()
                .map(r -> r.getTotalCommission() != null ? r.getTotalCommission() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        log.info("WU commission total ({}): {}", reconDate, commissionTotal);

        BigDecimal netDiff = locTotal.add(activityTotal).add(exciseDutyTotal).add(commissionTotal)
                .setScale(AMOUNT_SCALE, ROUNDING);
        log.info("WU reconciliation net diff ({}): {} (should be 0)", reconDate, netDiff);

        if (netDiff.compareTo(BigDecimal.ZERO) != 0) {
            String msg = String.format(
                    "WU reconciliation FAILED for %s: " +
                    "locTotal=%s + activitySettlement=%s + exciseDuty=%s + commissions=%s = %s (expected 0)",
                    reconDate,
                    locTotal.toPlainString(),
                    activityTotal.toPlainString(),
                    exciseDutyTotal.toPlainString(),
                    commissionTotal.toPlainString(),
                    netDiff.toPlainString());
            log.error(msg);
            throw new ReconciliationMismatchException(msg);
        }
        log.info("WU reconciliation PASSED for {} — locTotal={} + activitySettlement={} + exciseDuty={} + commissions={} = 0",
                reconDate, locTotal, activityTotal, exciseDutyTotal, commissionTotal);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Step 3 — build ordered settlement rows
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Row order:
     * 1. Pay (P) rows
     * 2. Excise Duty rows (one per Send)
     * 3. Commission FX Gain rows (one per commission record, 45%)
     * 4. Commission rows (one per commission record, 45%)
     * 5. Market Share lump sum (one row, 10% accumulated from all records)
     * 6. Send (S) rows
     */
    private List<WuSettlementRow> buildSettlementRows(
            List<WesternUnionActivityRecord>   activity,
            List<WesternUnionCommissionRecord> commission,
            String formattedDate) {

        List<WuSettlementRow> payRows        = new ArrayList<>();
        List<WuSettlementRow> exciseDutyRows = new ArrayList<>();
        List<WuSettlementRow> fxGainRows     = new ArrayList<>();
        List<WuSettlementRow> commRows       = new ArrayList<>();
        List<WuSettlementRow> sendRows       = new ArrayList<>();

        // ── Activity rows ─────────────────────────────────────────────────────
        for (WesternUnionActivityRecord r : activity) {
            String type    = r.getTranType() != null ? r.getTranType().toUpperCase(Locale.ENGLISH) : "";
            BigDecimal sett = r.getSettlementAmount() != null ? r.getSettlementAmount() : BigDecimal.ZERO;

            if ("P".equals(type)) {
                // Pay: fileAmount = settlementAmount as-is; postingAmount = abs [credit]
                payRows.add(new WuSettlementRow(
                        mtcn(r), r.getTerminalId(),
                        sett,
                        sett.abs(),
                        "C", r.getAccount(),
                        "REF: " + mtcn(r) + "  " + formattedDate));

            } else if ("S".equals(type)) {
                BigDecimal tax = r.getTaxAmount() != null ? r.getTaxAmount() : BigDecimal.ZERO;

                // Excise Duty: fileAmount = 0 (derived); postingAmount = |taxAmount| [credit]
                exciseDutyRows.add(new WuSettlementRow(
                        mtcn(r), r.getTerminalId(),
                        BigDecimal.ZERO,
                        tax.abs(),
                        "C", r.getAccount(),
                        "EXCISE DUTY " + mtcn(r) + " " + formattedDate));

                // Send: fileAmount = settlementAmount as-is; postingAmount = -|settlementAmount| [debit]
                sendRows.add(new WuSettlementRow(
                        mtcn(r), r.getTerminalId(),
                        sett,
                        sett.abs().negate(),
                        "D", r.getAccount(),
                        "REF: " + mtcn(r) + "  " + formattedDate));

            } else {
                log.warn("Unknown WU tranType '{}' for MTCN '{}' — skipped in settlement rows", type, r.getMtcn());
            }
        }

        // ── Commission rows ───────────────────────────────────────────────────
        BigDecimal mktShareAccumulator = BigDecimal.ZERO;

        for (WesternUnionCommissionRecord c : commission) {
            BigDecimal total   = c.getTotalCommission() != null ? c.getTotalCommission() : BigDecimal.ZERO;
            String     account = c.getAccount() != null ? c.getAccount() : "";

            // Use remainder approach so fxGain + commAmt + mktShareThis == totalAbs exactly,
            // eliminating any per-record rounding variance in the totals.
            BigDecimal totalAbs = total.abs();

            // FX Gain: 45% of totalCommission [absolute, credit]
            BigDecimal fxGain  = totalAbs.multiply(COMM_FX_GAIN_RATE).setScale(AMOUNT_SCALE, ROUNDING);
            fxGainRows.add(new WuSettlementRow(
                    "", "",
                    BigDecimal.ZERO,
                    fxGain,
                    "C", account,
                    "COMM FXGAIN " + formattedDate));

            // Comm Account: 45% of totalCommission [absolute, credit]
            BigDecimal commAmt = totalAbs.multiply(COMM_ACCOUNT_RATE).setScale(AMOUNT_SCALE, ROUNDING);
            commRows.add(new WuSettlementRow(
                    "", "",
                    BigDecimal.ZERO,
                    commAmt,
                    "C", account,
                    "COMM " + formattedDate));

            // Market Share: remainder = totalAbs - fxGain - commAmt  (no rounding — guaranteed exact)
            BigDecimal mktShareThis = totalAbs.subtract(fxGain).subtract(commAmt);
            mktShareAccumulator = mktShareAccumulator.add(mktShareThis);
        }

        // Market Share lump sum: one row for the full accumulated amount [absolute, credit]
        if (!commission.isEmpty()) {
            commRows.add(new WuSettlementRow(
                    "", "",
                    BigDecimal.ZERO,
                    mktShareAccumulator.abs(),
                    "C", "",
                    "COMM MktShare " + formattedDate));
        }

        // ── Assemble in required order ────────────────────────────────────────
        List<WuSettlementRow> ordered = new ArrayList<>();
        ordered.addAll(payRows);
        ordered.addAll(exciseDutyRows);
        ordered.addAll(fxGainRows);
        ordered.addAll(commRows);
        ordered.addAll(sendRows);
        return ordered;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Step 4 — write XLSX report
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Column layout:
     * <pre>
     *  A  Ref (MTCN)
     *  B  Terminal ID
     *  C  File Amount      (raw file value; 0 for derived rows)
     *  D  Posting Amount   (accounting value: credits +ve, debits shown as (x.xx))
     *  E  Tran Type
     *  F  Account
     *  G  Remarks
     * </pre>
     */
    private File generateSettlementReport(
            List<WuSettlementRow> rows,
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

            CellStyle fileAmtStyle = workbook.createCellStyle();
            fileAmtStyle.setDataFormat(df.getFormat(PLAIN_AMOUNT_FORMAT));

            // Accounting format: negative values render as (x,xxx.xx) in Excel
            // while the underlying cell value remains negative for correct sums.
            CellStyle postingAmtStyle = workbook.createCellStyle();
            postingAmtStyle.setDataFormat(df.getFormat(ACCOUNTING_FORMAT));

            // ── Header row ────────────────────────────────────────────────────
            String[] headers = {"Ref (MTCN)", "Terminal ID", "File Amount", "Posting Amount",
                                 "Tran Type", "Account", "Remarks"};
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
            }

            // ── Data rows ─────────────────────────────────────────────────────
            int rowIdx = 1;
            for (WuSettlementRow r : rows) {
                Row row = sheet.createRow(rowIdx++);
                setString(row, 0, r.ref());
                setString(row, 1, r.terminalId());
                setAmount(row, 2, r.fileAmount(),    fileAmtStyle);
                setAmount(row, 3, r.postingAmount(), postingAmtStyle);
                setString(row, 4, r.tranType());
                setString(row, 5, r.account());
                setString(row, 6, r.remarks());
            }

            // ── Auto-size ─────────────────────────────────────────────────────
            for (int i = 0; i < headers.length; i++) {
                sheet.autoSizeColumn(i);
            }

            // ── Write file ────────────────────────────────────────────────────
            File out = new File(outputPath);
            if (out.getParentFile() != null) out.getParentFile().mkdirs();
            try (FileOutputStream fos = new FileOutputStream(out)) {
                workbook.write(fos);
            }

            log.info("WU settlement report written → '{}' ({} row(s))", out.getAbsolutePath(), rows.size());
            return out;

        } catch (IOException e) {
            throw new RuntimeException("Failed to write WU settlement report: " + e.getMessage(), e);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────────────────────

    private String formatSettlementDate(String reconDate) {
        try {
            SimpleDateFormat in  = new SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH);
            SimpleDateFormat out = new SimpleDateFormat(SETTLEMENT_DATE_PATTERN, Locale.ENGLISH);
            in.setLenient(false);
            return out.format(in.parse(reconDate));
        } catch (Exception e) {
            log.warn("Could not reformat WU reconDate '{}' — using as-is", reconDate);
            return reconDate;
        }
    }

    private static BigDecimal safeAdd(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) return BigDecimal.ZERO;
        if (a == null) return b;
        if (b == null) return a;
        return a.add(b);
    }

    private static String mtcn(WesternUnionActivityRecord r) {
        return r.getMtcn() != null ? r.getMtcn() : "";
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
    // Inner types
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Flat representation of a single row in the WU settlement report.
     * Used internally to unify activity rows and commission rows (which have
     * no ref/terminalId) into a single report structure.
     *
     * @param ref           MTCN for activity rows; empty for commission rows
     * @param terminalId    terminal ID for activity rows; empty for commission rows
     * @param fileAmount    raw file amount (0 for derived rows like excise duty / commission)
     * @param postingAmount core-banking posting value (credits +ve, debits -ve / shown as parenthetical)
     * @param tranType      "C" (credit) or "D" (debit)
     * @param account       agent account reference
     * @param remarks       narration string
     */
    record WuSettlementRow(
            String     ref,
            String     terminalId,
            BigDecimal fileAmount,
            BigDecimal postingAmount,
            String     tranType,
            String     account,
            String     remarks) {}

    // ─────────────────────────────────────────────────────────────────────────
    // Database persistence
    // ─────────────────────────────────────────────────────────────────────────

    private void saveToDatabase(List<WuSettlementRow> rows,
                                Long glMaintenanceId, String reconDate) {
        try {
            GlMaintenance gl = glMaintenanceRepository.findById(glMaintenanceId)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "GL Maintenance not found: " + glMaintenanceId));
            ModuleType moduleType = gl.getModuleType();
            Date settlementDate   = java.sql.Date.valueOf(LocalDate.parse(reconDate));

            List<Settlements> entities = rows.stream()
                    .map(r -> Settlements.builder()
                            .settlementDate(settlementDate)
                            .referenceNumber(r.ref())
                            .gl_account(r.account())
                            .partTranType(r.tranType())
                            .settlementAmount(r.postingAmount())
                            // fileAmount → totalAmount (zero for derived rows stored as null)
                            .totalAmount(r.fileAmount() != null
                                    && r.fileAmount().compareTo(BigDecimal.ZERO) != 0
                                    ? r.fileAmount() : null)
                            .terminalNumber(r.terminalId())
                            .remarks(r.remarks())
                            .glMaintenance(gl)
                            .moduleType(moduleType)
                            .build())
                    .collect(Collectors.toList());

            settlementRepository.saveAll(entities);
            log.info("Saved {} WU settlement rows to DB for {}", entities.size(), reconDate);
        } catch (Exception e) {
            log.error("Failed to save WU settlement rows to DB for {}: {}",
                    reconDate, e.getMessage(), e);
        }
    }

    /** Thrown when the three-way reconciliation (LOC + activity + commissions ≠ 0) fails. */
    public static class ReconciliationMismatchException extends RuntimeException {
        public ReconciliationMismatchException(String message) {
            super(message);
        }
    }
}
