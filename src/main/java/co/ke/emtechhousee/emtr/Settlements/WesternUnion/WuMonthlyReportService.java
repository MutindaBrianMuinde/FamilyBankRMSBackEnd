package co.ke.emtechhousee.emtr.Settlements.WesternUnion;

import co.ke.emtechhousee.emtr.Settlements.WesternUnion.dto.WesternUnionActivityRecord;
import co.ke.emtechhousee.emtr.Settlements.WesternUnion.dto.WesternUnionCommissionRecord;
import co.ke.emtechhousee.emtr.Settlements.WesternUnion.dto.WesternUnionSummaryRecord;
import co.ke.emtechhousee.emtr.Settlements.WesternUnion.dto.WuDailySummaryData;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.util.IOUtils;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Builds and maintains the WU <em>monthly</em> XLSX workbook.
 *
 * <h3>Workbook structure</h3>
 * <ul>
 *   <li><b>Sheet "Summary"</b> — rolling month view.  Two layout blocks (days 1-15 / 16-31)
 *       each containing a header row (dates, bold) and seven data rows  per category.
 *       Unprocessed date columns show "-".</li>
 *   <li><b>Per-day sheets</b> named {@code dd.MM.yyyy} — full settlement transaction list.
 *       Top section: Pay + Excise Duty + Send.  Bottom section: commissions.
 *       Unprocessed sheets carry only headers with "-" amount cells.</li>
 * </ul>
 *
 * <h3>Monthly workbook file</h3>
 * {@code <reportDir>/wu_monthly_<yyyy>_<MM>.xlsx}  — one file per calendar month,
 * accumulates on every daily run.  A new month starts a fresh workbook.
 */
@Slf4j
@Service
public class WuMonthlyReportService {

    // ─────────────────────────────────────────────────────────────────────────
    // Summary sheet layout constants
    // ─────────────────────────────────────────────────────────────────────────

    private static final int BLOCK1_START_ROW    = 0;   // header row of block-1
    private static final int BLOCK2_START_ROW    = 10;  // rows 8-9 are empty gap
    private static final int MAX_DATES_PER_BLOCK = 15;
    private static final int FIXED_COLS          = 2;   // col 0 = Account, col 1 = Description

    // Row offsets within a block (0 = date header row)
    private static final int ROW_HDR       = 0;
    private static final int ROW_RECEIVE   = 1;
    private static final int ROW_COMMS     = 2;
    private static final int ROW_MKT_SHARE = 3;
    private static final int ROW_EXCISE    = 4;
    private static final int ROW_SEND      = 5;
    private static final int ROW_LOC       = 6;
    private static final int ROW_NET       = 7;

    /** Row description labels (col 1 of summary, offset 1-7 within each block). */
    private static final String[] ROW_LABELS = {
        "Receive Sett",       // ROW_RECEIVE
        "COMMS (FXGain+90%)", // ROW_COMMS
        "MKT Share (10%)",    // ROW_MKT_SHARE
        "Excise Duty",        // ROW_EXCISE
        "Send Trxns",         // ROW_SEND
        "LOC Total",          // ROW_LOC
        "NET"                 // ROW_NET
    };

    private static final String SUMMARY_SHEET    = "Summary";
    private static final String DATE_PATTERN     = "dd.MM.yyyy";
    private static final DateTimeFormatter FMT   = DateTimeFormatter.ofPattern(DATE_PATTERN);

    // Rate constants — must stay in sync with WesternUnionSettlementEngine
    private static final BigDecimal COMMS_RATE     = new BigDecimal("0.90");
    // MKT_SHARE_RATE (0.10) is not declared; derived as remainder = total - COMMS portion
    private static final BigDecimal RATE_FX_GAIN   = new BigDecimal("0.45");
    private static final BigDecimal RATE_COMM_ACCT = new BigDecimal("0.45");
    // Note: the remaining 10% market-share is derived as totalAbs - fxGain - commAmt (exact remainder).

    private static final int          SCALE    = 2;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

    private static final String ACCOUNTING_FMT = "#,##0.00_);(#,##0.00)";
    private static final String PLAIN_FMT      = "#,##0.00";

    /** Per-day sheet transaction column headers. */
    private static final String[] TXN_HEADERS = {
        "Ref (MTCN)", "Terminal ID", "File Amount", "Posting Amount",
        "Tran Type", "Account", "Remarks"
    };

    // ─────────────────────────────────────────────────────────────────────────
    // Public entry point
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Updates the monthly workbook for {@code reconDate}.
     *
     * <ol>
     *   <li>Derives {@link WuDailySummaryData} from raw inputs.</li>
     *   <li>Loads the monthly workbook if it already exists; otherwise creates a new one
     *       and pre-populates placeholder sheets + summary columns for all prior days
     *       in the same month.</li>
     *   <li>Writes today's per-day sheet and today's summary column.</li>
     *   <li>Saves the workbook back to disk.</li>
     * </ol>
     *
     * @param activity   enriched activity records (settlementAmount already set or re-derived here)
     * @param commission commission records
     * @param summary    summary records (for LOC total)
     * @param reconDate  e.g. {@code "2026-03-10"}
     * @param reportDir  directory to store the monthly file (trailing slash required)
     * @return the written workbook {@link File}
     */
    public File updateMonthlyReport(
            List<WesternUnionActivityRecord>   activity,
            List<WesternUnionCommissionRecord> commission,
            List<WesternUnionSummaryRecord>    summary,
            String reconDate,
            String reportDir) {

        LocalDate date         = LocalDate.parse(reconDate);
        String    formattedDay = date.format(FMT);
        String    workbookPath = reportDir + "wu_monthly_"
                + date.getYear() + "_"
                + String.format("%02d", date.getMonthValue()) + ".xlsx";

        File   workbookFile = new File(workbookPath);
        boolean isNew       = !workbookFile.exists();

        IOUtils.setByteArrayMaxOverride(1_073_741_824);

        WuDailySummaryData todayData = computeDailySummary(activity, commission, summary, date);
        log.info("WU Monthly [{}] receiveSett={} comms={} mkt={} excise={} send={} loc={}",
                formattedDay,
                todayData.getReceiveSett(), todayData.getCommsTotal(),
                todayData.getMktShare(),    todayData.getExciseDuty(),
                todayData.getSendSett(),    todayData.getLocTotal());

        try {
            Workbook workbook = isNew
                    ? new XSSFWorkbook()
                    : WorkbookFactory.create(new FileInputStream(workbookFile));

            Styles styles = buildStyles(workbook);

            if (isNew) {
                // Seed every prior day of this month with placeholder data
                for (int d = 1; d < date.getDayOfMonth(); d++) {
                    LocalDate prior           = date.withDayOfMonth(d);
                    String    priorFormatted  = prior.format(FMT);
                    ensureSummaryBlockLabels(workbook, prior, styles);
                    writeSummaryColumn(workbook, prior, null,   styles);  // null → all "-"
                    writeDaySheet(workbook, priorFormatted, Collections.emptyList(),
                                  Collections.emptyList(), styles, true);
                }
            }

            // Write today
            ensureSummaryBlockLabels(workbook, date, styles);
            writeSummaryColumn(workbook, date, todayData, styles);
            writeDaySheet(workbook, formattedDay, activity, commission, styles, false);

            // Save
            if (workbookFile.getParentFile() != null) workbookFile.getParentFile().mkdirs();
            try (FileOutputStream fos = new FileOutputStream(workbookFile)) {
                workbook.write(fos);
            }
            workbook.close();

            log.info("WU monthly workbook saved → '{}' (new={})", workbookPath, isNew);
            return workbookFile;

        } catch (IOException e) {
            throw new RuntimeException("Failed to update WU monthly workbook: " + e.getMessage(), e);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Daily summary derivation
    // ─────────────────────────────────────────────────────────────────────────

    public WuDailySummaryData computeDailySummary(
            List<WesternUnionActivityRecord>   activity,
            List<WesternUnionCommissionRecord> commission,
            List<WesternUnionSummaryRecord>    summary,
            LocalDate date) {

        BigDecimal receiveSett = activity.stream()
                .filter(r -> "P".equalsIgnoreCase(r.getTranType()))
                .map(r -> r.getBaseAmount() != null ? r.getBaseAmount().abs() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal exciseDuty = activity.stream()
                .filter(r -> "S".equalsIgnoreCase(r.getTranType()))
                .map(r -> r.getTaxAmount() != null ? r.getTaxAmount().abs() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal sendSett = activity.stream()
                .filter(r -> "S".equalsIgnoreCase(r.getTranType()))
                .map(r -> {
                    BigDecimal base = r.getBaseAmount() != null ? r.getBaseAmount().abs() : BigDecimal.ZERO;
                    BigDecimal fee  = r.getFeeAmount()  != null ? r.getFeeAmount().abs()  : BigDecimal.ZERO;
                    BigDecimal tax  = r.getTaxAmount()  != null ? r.getTaxAmount().abs()  : BigDecimal.ZERO;
                    return base.add(fee).add(tax).negate();
                })
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Sum all commission totals first, then split once with remainder approach.
        // Splitting per-record and rounding independently causes small cumulative variances.
        BigDecimal totalCommAbs = commission.stream()
                .map(r -> r.getTotalCommission() != null ? r.getTotalCommission().abs() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal commsTotal = totalCommAbs.multiply(COMMS_RATE).setScale(SCALE, ROUNDING);
        BigDecimal mktShare   = totalCommAbs.subtract(commsTotal); // remainder — exact, zero rounding loss

        BigDecimal locTotal = summary.stream()
                .map(r -> safeAdd(safeAdd(r.getPrincipleAmountLoc(), r.getChargesAmountLoc()),
                        r.getFxAmountLoc()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return WuDailySummaryData.builder()
                .date(date)
                .receiveSett(receiveSett)
                .commsTotal(commsTotal)
                .mktShare(mktShare)
                .exciseDuty(exciseDuty)
                .sendSett(sendSett)
                .locTotal(locTotal)
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Summary sheet — fixed labels per block
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Writes the "Account" and "Description" label cells for the block that
     * contains {@code date}.  Safe to call multiple times (idempotent).
     */
    private void ensureSummaryBlockLabels(Workbook workbook, LocalDate date, Styles s) {
        Sheet sheet = ensureSheet(workbook, SUMMARY_SHEET);
        int blockStart = blockStartRow(date.getDayOfMonth());

        // Header row labels
        Row hdr = getOrCreateRow(sheet, blockStart + ROW_HDR);
        setCellBold(hdr, 0, "Account",     s.bold);
        setCellBold(hdr, 1, "Description", s.bold);

        // Data row labels
        for (int i = 0; i < ROW_LABELS.length; i++) {
            Row row = getOrCreateRow(sheet, blockStart + ROW_RECEIVE + i);
            setString(row, 0, "");                  // Account column — placeholder for GL account
            setString(row, 1, ROW_LABELS[i]);
        }

        // Ensure columns A and B are auto-sized (do it once won't hurt)
        sheet.autoSizeColumn(0);
        sheet.autoSizeColumn(1);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Summary sheet — write one date column
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Writes the date header (bold) and 7 value rows into the column that
     * corresponds to {@code date} within its block.
     *
     * @param data today's computed summary; {@code null} → write "-" for all values
     */
    private void writeSummaryColumn(Workbook workbook, LocalDate date,
                                    WuDailySummaryData data, Styles s) {
        Sheet sheet    = ensureSheet(workbook, SUMMARY_SHEET);
        int   day      = date.getDayOfMonth();
        int   blockStart = blockStartRow(day);
        int   dayIdx   = (day <= MAX_DATES_PER_BLOCK) ? day - 1 : day - MAX_DATES_PER_BLOCK - 1;
        int   col      = FIXED_COLS + dayIdx;

        // Date header — bold
        Row hdrRow = getOrCreateRow(sheet, blockStart + ROW_HDR);
        setCellBold(hdrRow, col, date.format(FMT), s.bold);

        if (data == null) {
            // Unprocessed day — fill all rows with "-"
            for (int offset = ROW_RECEIVE; offset <= ROW_NET; offset++) {
                setString(getOrCreateRow(sheet, blockStart + offset), col, "-");
            }
            return;
        }

        // Rows 1-6: actual values (use accounting format)
        setAmountCell(getOrCreateRow(sheet, blockStart + ROW_RECEIVE),   col, data.getReceiveSett(), s.posting);
        setAmountCell(getOrCreateRow(sheet, blockStart + ROW_COMMS),     col, data.getCommsTotal(),  s.posting);
        setAmountCell(getOrCreateRow(sheet, blockStart + ROW_MKT_SHARE), col, data.getMktShare(),    s.posting);
        setAmountCell(getOrCreateRow(sheet, blockStart + ROW_EXCISE),    col, data.getExciseDuty(),  s.posting);
        setAmountCell(getOrCreateRow(sheet, blockStart + ROW_SEND),      col, data.getSendSett(),    s.posting);
        setAmountCell(getOrCreateRow(sheet, blockStart + ROW_LOC),       col, data.getLocTotal(),    s.posting);

        // Row 7: NET — sum of all six categories; display "-" if effectively zero
        BigDecimal net = safeAdd(safeAdd(safeAdd(data.getReceiveSett(), data.getCommsTotal()),
                        safeAdd(data.getMktShare(), data.getExciseDuty())),
                safeAdd(data.getSendSett(), data.getLocTotal()))
                .setScale(SCALE, ROUNDING);

        Row netRow = getOrCreateRow(sheet, blockStart + ROW_NET);
        if (net.compareTo(BigDecimal.ZERO) == 0) {
            setString(netRow, col, "-");
        } else {
            // Non-zero net — show the value (should not happen after reconciliation passes)
            setAmountCell(netRow, col, net, s.posting);
        }

        sheet.autoSizeColumn(col);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Per-day sheet
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Writes (or re-uses) the per-day sheet named {@code sheetName}.
     *
     * <p>Layout:
     * <pre>
     *  Section 1 — SETTLEMENTS & EXCISE DUTY
     *    header row
     *    Pay rows
     *    Excise Duty rows
     *    Send rows
     *  (blank separator)
     *  Section 2 — COMMISSIONS
     *    header row
     *    FX Gain rows (45 %)
     *    COMM rows     (45 %)
     *    MKT Share row (10 % lump)
     * </pre>
     *
     * @param empty when {@code true}, all amount cells are written as "-" strings
     */
    private void writeDaySheet(
            Workbook workbook,
            String sheetName,
            List<WesternUnionActivityRecord>   activity,
            List<WesternUnionCommissionRecord> commission,
            Styles s,
            boolean empty) {

        // Avoid overwriting an already-populated sheet on subsequent runs
        if (workbook.getSheet(sheetName) != null) {
            log.debug("WU Monthly: sheet '{}' already exists — skipping.", sheetName);
            return;
        }

        Sheet sheet = workbook.createSheet(sheetName);
        int rowIdx  = 0;

        // ── Section 1 header ──────────────────────────────────────────────────
        rowIdx = writeSectionHeader(sheet, rowIdx, "SETTLEMENTS & EXCISE DUTY", s.bold);
        rowIdx = writeTxnHeaderRow(sheet, rowIdx, s.bold);

        if (empty) {
            // Three placeholder rows (Pay representative, Excise Duty, Send)
            for (int i = 0; i < 3; i++) rowIdx = writeEmptyTxnRow(sheet, rowIdx);
        } else {
            // Pay rows (P transactions)
            for (WesternUnionActivityRecord r : activity) {
                if (!"P".equalsIgnoreCase(r.getTranType())) continue;
                BigDecimal base = r.getBaseAmount() != null ? r.getBaseAmount().abs() : BigDecimal.ZERO;
                rowIdx = writeTxnRow(sheet, rowIdx,
                        mtcn(r), r.getTerminalId(),
                        base,             // file amount  = |baseAmount|
                        base,             // posting      = |baseAmount| (credit)
                        "C", r.getAccount(),
                        "REF: " + mtcn(r) + "  " + sheetName,
                        s);
            }
            // Excise Duty rows (one per Send)
            for (WesternUnionActivityRecord r : activity) {
                if (!"S".equalsIgnoreCase(r.getTranType())) continue;
                BigDecimal tax = r.getTaxAmount() != null ? r.getTaxAmount().abs() : BigDecimal.ZERO;
                if (tax.compareTo(BigDecimal.ZERO) == 0) continue;
                rowIdx = writeTxnRow(sheet, rowIdx,
                        mtcn(r), r.getTerminalId(),
                        BigDecimal.ZERO, // no direct file amount for derived row
                        tax,             // posting = |taxAmount| (credit)
                        "C", r.getAccount(),
                        "EXCISE DUTY " + mtcn(r) + " " + sheetName,
                        s);
            }
            // Send rows (S transactions)
            for (WesternUnionActivityRecord r : activity) {
                if (!"S".equalsIgnoreCase(r.getTranType())) continue;
                BigDecimal base    = r.getBaseAmount() != null ? r.getBaseAmount().abs() : BigDecimal.ZERO;
                BigDecimal fee     = r.getFeeAmount()  != null ? r.getFeeAmount().abs()  : BigDecimal.ZERO;
                BigDecimal tax     = r.getTaxAmount()  != null ? r.getTaxAmount().abs()  : BigDecimal.ZERO;
                BigDecimal fileAmt = base.add(fee).add(tax).negate();  // negative debit
                rowIdx = writeTxnRow(sheet, rowIdx,
                        mtcn(r), r.getTerminalId(),
                        fileAmt,
                        fileAmt,          // posting = same negative value → shown as (x) in Excel
                        "D", r.getAccount(),
                        "REF: " + mtcn(r) + "  " + sheetName,
                        s);
            }
        }

        // Blank separator row
        sheet.createRow(rowIdx++);

        // ── Section 2 header ──────────────────────────────────────────────────
        rowIdx = writeSectionHeader(sheet, rowIdx, "COMMISSIONS", s.bold);
        rowIdx = writeTxnHeaderRow(sheet, rowIdx, s.bold);

        if (empty) {
            for (int i = 0; i < 3; i++) rowIdx = writeEmptyTxnRow(sheet, rowIdx);
        } else {
            BigDecimal mktAccumulator = BigDecimal.ZERO;

            for (WesternUnionCommissionRecord c : commission) {
                BigDecimal total   = c.getTotalCommission() != null ? c.getTotalCommission() : BigDecimal.ZERO;
                String     account = c.getAccount() != null ? c.getAccount() : "";

                // Remainder approach: fxGain + commAmt + mktShareThis == totalAbs exactly
                BigDecimal totalAbs    = total.abs();
                BigDecimal fxGain      = totalAbs.multiply(RATE_FX_GAIN).setScale(SCALE, ROUNDING);
                BigDecimal commAmt     = totalAbs.multiply(RATE_COMM_ACCT).setScale(SCALE, ROUNDING);
                BigDecimal mktShareThis = totalAbs.subtract(fxGain).subtract(commAmt);

                rowIdx = writeTxnRow(sheet, rowIdx, "", "", BigDecimal.ZERO, fxGain,
                        "C", account, "COMM FXGAIN " + sheetName, s);
                rowIdx = writeTxnRow(sheet, rowIdx, "", "", BigDecimal.ZERO, commAmt,
                        "C", account, "COMM " + sheetName, s);

                mktAccumulator = mktAccumulator.add(mktShareThis);
            }
            // Market Share lump sum
            if (!commission.isEmpty()) {
                rowIdx = writeTxnRow(sheet, rowIdx, "", "", BigDecimal.ZERO,
                        mktAccumulator.abs(), "C", "", "COMM MktShare " + sheetName, s);
            }
        }

        // Auto-size all transaction columns
        for (int i = 0; i < TXN_HEADERS.length; i++) sheet.autoSizeColumn(i);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Row-writing helpers
    // ─────────────────────────────────────────────────────────────────────────

    private int writeSectionHeader(Sheet sheet, int rowIdx, String title, CellStyle bold) {
        Row row = sheet.createRow(rowIdx++);
        Cell cell = row.createCell(0);
        cell.setCellValue(title);
        cell.setCellStyle(bold);
        return rowIdx;
    }

    private int writeTxnHeaderRow(Sheet sheet, int rowIdx, CellStyle bold) {
        Row row = sheet.createRow(rowIdx++);
        for (int i = 0; i < TXN_HEADERS.length; i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(TXN_HEADERS[i]);
            cell.setCellStyle(bold);
        }
        return rowIdx;
    }

    private int writeTxnRow(Sheet sheet, int rowIdx,
                             String ref, String terminalId,
                             BigDecimal fileAmt, BigDecimal postingAmt,
                             String tranType, String account, String remarks,
                             Styles s) {
        Row row = sheet.createRow(rowIdx++);
        setString(row, 0, ref);
        setString(row, 1, terminalId);
        setAmountCell(row, 2, fileAmt,    s.file);
        setAmountCell(row, 3, postingAmt, s.posting);
        setString(row, 4, tranType);
        setString(row, 5, account);
        setString(row, 6, remarks);
        return rowIdx;
    }

    private int writeEmptyTxnRow(Sheet sheet, int rowIdx) {
        Row row = sheet.createRow(rowIdx++);
        // Cols 0-1 text; cols 2-3 amounts → "-"; 4-6 text
        for (int i = 0; i < TXN_HEADERS.length; i++) {
            row.createCell(i).setCellValue(i == 2 || i == 3 ? "-" : "");
        }
        return rowIdx;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Style factory
    // ─────────────────────────────────────────────────────────────────────────

    private Styles buildStyles(Workbook workbook) {
        DataFormat df = workbook.createDataFormat();

        Font boldFont = workbook.createFont();
        boldFont.setBold(true);

        CellStyle bold = workbook.createCellStyle();
        bold.setFont(boldFont);

        CellStyle file = workbook.createCellStyle();
        file.setDataFormat(df.getFormat(PLAIN_FMT));

        // Accounting format: negatives render as (1,234.56), actual value stays negative for SUM()
        CellStyle posting = workbook.createCellStyle();
        posting.setDataFormat(df.getFormat(ACCOUNTING_FMT));

        return new Styles(bold, file, posting);
    }

    private record Styles(CellStyle bold, CellStyle file, CellStyle posting) {}

    // ─────────────────────────────────────────────────────────────────────────
    // Misc helpers
    // ─────────────────────────────────────────────────────────────────────────

    /** Returns the absolute starting row index in the Summary sheet for {@code dayOfMonth}. */
    private static int blockStartRow(int dayOfMonth) {
        return dayOfMonth <= MAX_DATES_PER_BLOCK ? BLOCK1_START_ROW : BLOCK2_START_ROW;
    }

    private static Sheet ensureSheet(Workbook workbook, String name) {
        Sheet s = workbook.getSheet(name);
        return s != null ? s : workbook.createSheet(name);
    }

    private static Row getOrCreateRow(Sheet sheet, int rowIdx) {
        Row r = sheet.getRow(rowIdx);
        return r != null ? r : sheet.createRow(rowIdx);
    }

    private static void setString(Row row, int col, String value) {
        Cell cell = row.getCell(col);
        if (cell == null) cell = row.createCell(col);
        cell.setCellValue(value != null ? value : "");
    }

    private static void setCellBold(Row row, int col, String value, CellStyle bold) {
        Cell cell = row.getCell(col);
        if (cell == null) cell = row.createCell(col);
        cell.setCellValue(value != null ? value : "");
        cell.setCellStyle(bold);
    }

    private static void setAmountCell(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.getCell(col);
        if (cell == null) cell = row.createCell(col);
        if (value != null) {
            cell.setCellValue(value.doubleValue());
            cell.setCellStyle(style);
        } else {
            cell.setCellValue("");
        }
    }

    private static String mtcn(WesternUnionActivityRecord r) {
        return r.getMtcn() != null ? r.getMtcn() : "";
    }

    private static BigDecimal safeAdd(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) return BigDecimal.ZERO;
        if (a == null) return b;
        if (b == null) return a;
        return a.add(b);
    }
}
