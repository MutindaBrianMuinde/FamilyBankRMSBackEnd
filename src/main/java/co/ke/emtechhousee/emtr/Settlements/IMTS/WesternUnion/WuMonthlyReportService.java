package co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion;

import co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto.WesternUnionActivityRecord;
import co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto.WesternUnionCommissionRecord;
import co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto.WesternUnionSummaryRecord;
import co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto.WuDailySummaryData;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.enums.ConfigType;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.models.SettlementGlConfig;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.repository.SettlementGlConfigRepository;
import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.enums.RateType;
import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.repository.RatesConfigRepository;
import co.ke.emtechhousee.emtr.Settlements.shared.model.DailySettlementSummary;
import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.util.IOUtils;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.Map;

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
@RequiredArgsConstructor
public class WuMonthlyReportService {

    private static final int BLOCK1_START_ROW = 0;   // header row of block-1
    private static final int BLOCK2_START_ROW = 11;  // rows 9-10 are empty gap
    private static final int MAX_DATES_PER_BLOCK = 15;

    // ─────────────────────────────────────────────────────────────────────────
    // Summary sheet layout constants
    // ─────────────────────────────────────────────────────────────────────────
    private static final int FIXED_COLS = 2;   // col 0 = Account, col 1 = Description
    // Row offsets within a block (0 = date header row)
    private static final int ROW_HDR = 0;
    private static final int ROW_RECEIVE = 1;
    private static final int ROW_COMMS = 2;
    private static final int ROW_MKT_SHARE = 3;
    private static final int ROW_EXCISE = 4;
    private static final int ROW_SEND = 5;
    private static final int ROW_LOC = 6;
    private static final int ROW_PENDING = 7;
    private static final int ROW_NET = 8;
    /**
     * Row description labels (col 1 of summary, offset 1-7 within each block).
     */
    private static final String[] ROW_LABELS = {
            "RECEIVE TXNs",       // ROW_RECEIVE
            "COMMISSION 90%)", // ROW_COMMS
            "MKT SHARE (10%)",    // ROW_MKT_SHARE
            "EXCISE DUTY",        // ROW_EXCISE
            "SEND TXNs",          // ROW_SEND
            "H/O SETT",           // ROW_LOC
            "",                   // ROW_PENDING — GL account shown, description intentionally empty
            "NET"                 // ROW_NET
    };
    private static final String SUMMARY_SHEET = "Summary";
    private static final String DATE_PATTERN = "dd.MM.yyyy";
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern(DATE_PATTERN);
    // Rates loaded from DB (RatesConfigRepository) — COMMS_RATE, RATE_FX_GAIN, RATE_COMM_ACCT removed.
    // RateType.EXCHANGE   → fxGainRate (divide DB % by ONE_HUNDRED)
    // RateType.COMMISSION → commRate   (divide DB % by ONE_HUNDRED)
    // commsRate = fxGainRate + commRate  (= EXCHANGE + COMMISSION combined, formerly 0.90)
    // The remaining market-share is derived as totalAbs - fxGain - commAmt (exact remainder).
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final int SCALE = 2;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;
    private static final String ACCOUNTING_FMT = "#,##0.00_);(#,##0.00)";
    private static final String PLAIN_FMT = "#,##0.00";
    /**
     * Per-day sheet transaction column headers.
     */
    private static final String[] TXN_HEADERS = {
            "Ref (MTCN)", "Terminal ID", "File Amount", "Posting Amount",
            "Tran Type", "Account", "Branch Code", "Remarks"
    };
    private final SettlementGlConfigRepository settlementGlConfigRepository;
    private final RatesConfigRepository ratesConfigRepository;
    private final ModuleTypeRepo moduleTypeRepo;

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

    public File updateMonthlyReport(
            List<WesternUnionActivityRecord> activity,
            List<WesternUnionCommissionRecord> commission,
            List<WesternUnionSummaryRecord> summary,
            String reconDate,
            String reportDir,
            Long moduleTypeId) {

        LocalDate date = LocalDate.parse(reconDate);
        String formattedDay = date.format(FMT);
        String workbookPath = reportDir + "wu_monthly_"
                              + date.getYear() + "_"
                              + String.format("%02d", date.getMonthValue()) + ".xlsx";

        File workbookFile = new File(workbookPath);
        boolean isNew = !workbookFile.exists();

        IOUtils.setByteArrayMaxOverride(1_073_741_824);

        BigDecimal fxGainRate = loadRatePct(moduleTypeId, RateType.EXCHANGE).divide(ONE_HUNDRED, 10, RoundingMode.HALF_UP);
        BigDecimal commRate = loadRatePct(moduleTypeId, RateType.COMMISSION).divide(ONE_HUNDRED, 10, RoundingMode.HALF_UP);
        BigDecimal commsRate = fxGainRate.add(commRate);
        String[] accounts = loadWuAccounts(moduleTypeId);
        String settlementAccount = accounts[ROW_RECEIVE];
        String moduleName = moduleTypeRepo.findById(moduleTypeId).map(ModuleType::getModuleName).orElse("");

        WuDailySummaryData todayData = computeDailySummary(activity, commission, summary, date, commsRate);
        log.info("WU Monthly [{}] receiveSett={} comms={} mkt={} excise={} send={} loc={}",
                formattedDay,
                todayData.getReceiveSett(), todayData.getCommsTotal(),
                todayData.getMktShare(), todayData.getExciseDuty(),
                todayData.getSendSett(), todayData.getLocTotal());

        try {
            Workbook workbook = isNew
                    ? new XSSFWorkbook()
                    : WorkbookFactory.create(new FileInputStream(workbookFile));

            Styles styles = buildStyles(workbook);

            if (isNew) {
                // Seed every prior day of this month with placeholder data
                for (int d = 1; d < date.getDayOfMonth(); d++) {
                    LocalDate prior = date.withDayOfMonth(d);
                    String priorFormatted = prior.format(FMT);
                    ensureSummaryBlockLabels(workbook, prior, styles, null);
                    writeSummaryColumn(workbook, prior, null, styles);  // null → all "-"
                    writeDaySheet(workbook, priorFormatted, Collections.emptyList(),
                            Collections.emptyList(), styles, true, fxGainRate, commRate, BigDecimal.ZERO, settlementAccount, moduleName);
                }
            }

            // Write today
            ensureSummaryBlockLabels(workbook, date, styles, null);
            writeSummaryColumn(workbook, date, todayData, styles);
            writeDaySheet(workbook, formattedDay, activity, commission, styles, false, fxGainRate, commRate, todayData.getLocTotal(), settlementAccount, moduleName);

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

    /**
     * Builds the monthly workbook in-memory from already-saved DB rows.
     *
     * @param rows      all {@link Settlements} rows for the full year/month range, ordered by date
     * @param summaries all {@link DailySettlementSummary} rows for the same range, ordered by date
     * @param yearMonth {@code "yyyy-MM"} — determines sheet naming
     * @return in-memory workbook bytes
     */
    public byte[] buildMonthlyReportFromDb(
            List<Settlements> rows,
            List<DailySettlementSummary> summaries,
            String yearMonth,
            Long moduleTypeId) {

        IOUtils.setByteArrayMaxOverride(1_073_741_824);
        String[] accounts = loadWuAccounts(moduleTypeId);
        String moduleName = moduleTypeRepo.findById(moduleTypeId).map(ModuleType::getModuleName).orElse("");

        BigDecimal fxGainRate = loadRatePct(moduleTypeId, RateType.EXCHANGE).divide(ONE_HUNDRED, 10, RoundingMode.HALF_UP);
        BigDecimal commRate = loadRatePct(moduleTypeId, RateType.COMMISSION).divide(ONE_HUNDRED, 10, RoundingMode.HALF_UP);

        Map<LocalDate, List<Settlements>> byDay = new java.util.LinkedHashMap<>();
        for (Settlements s : rows) {
            LocalDate d = new java.sql.Date(s.getSettlementDate().getTime()).toLocalDate();
            byDay.computeIfAbsent(d, k -> new java.util.ArrayList<>()).add(s);
        }
        Map<LocalDate, DailySettlementSummary> summaryByDay = new java.util.LinkedHashMap<>();
        for (DailySettlementSummary ds : summaries) {
            LocalDate d = new java.sql.Date(ds.getSettlementDate().getTime()).toLocalDate();
            summaryByDay.put(d, ds);
        }

        LocalDate monthStart = LocalDate.parse(yearMonth + "-01");
        int daysInMonth = monthStart.lengthOfMonth();

        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Styles styles = buildStyles(workbook);

            for (int d = 1; d <= daysInMonth; d++) {
                LocalDate date = monthStart.withDayOfMonth(d);
                String formattedDay = date.format(FMT);
                ensureSummaryBlockLabels(workbook, date, styles, accounts);

                DailySettlementSummary ds = summaryByDay.get(date);
                if (ds != null) {
                    WuDailySummaryData data = WuDailySummaryData.builder()
                            .date(date)
                            .receiveSett(ds.getReceiveSett() != null ? ds.getReceiveSett() : BigDecimal.ZERO)
                            .commsTotal(ds.getCommission() != null ? ds.getCommission() : BigDecimal.ZERO)
                            .mktShare(ds.getMktShare() != null ? ds.getMktShare() : BigDecimal.ZERO)
                            .exciseDuty(ds.getExciseDuty() != null ? ds.getExciseDuty() : BigDecimal.ZERO)
                            .sendSett(ds.getSendSett() != null ? ds.getSendSett() : BigDecimal.ZERO)
                            .locTotal(ds.getLocTotal() != null ? ds.getLocTotal() : BigDecimal.ZERO)
                            .fxVariance(ds.getFxVariance())
                            .pendingVariance(ds.getPendingVariance())
                            .build();
                    writeSummaryColumn(workbook, date, data, styles);
                    writeDaySheetFromDb(workbook, formattedDay, byDay.getOrDefault(date, Collections.emptyList()), styles, ds.getLocTotal() != null ? ds.getLocTotal() : BigDecimal.ZERO, accounts[ROW_RECEIVE], moduleName);
                } else {
                    writeSummaryColumn(workbook, date, null, styles);
                    writeDaySheet(workbook, formattedDay, Collections.emptyList(), Collections.emptyList(), styles, true, fxGainRate, commRate, BigDecimal.ZERO, accounts[ROW_RECEIVE], moduleName);
                }
            }

            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            workbook.write(bos);
            return bos.toByteArray();

        } catch (java.io.IOException e) {
            throw new RuntimeException("Failed to build WU monthly report from DB: " + e.getMessage(), e);
        }
    }

    private void writeDaySheetFromDb(Workbook workbook, String sheetName,
                                     List<Settlements> rows, Styles s, BigDecimal locTotal,
                                     String settlementAccount, String moduleName) {
        if (workbook.getSheet(sheetName) != null) {
            log.debug("WU Monthly (DB): sheet '{}' already exists — skipping.", sheetName);
            return;
        }

        Sheet sheet = workbook.createSheet(sheetName);
        int rowIdx = 0;

        // Split rows into settlements vs commissions
        List<Settlements> settRows = new java.util.ArrayList<>();
        List<Settlements> commRows = new java.util.ArrayList<>();
        for (Settlements r : rows) {
            String tp = r.getTransParticular();
            if (tp != null && tp.toUpperCase().startsWith("COMM")) {
                commRows.add(r);
            } else {
                settRows.add(r);
            }
        }

        // ── Section 1: SETTLEMENTS & EXCISE DUTY ────────────────────────────
        rowIdx = writeSectionHeader(sheet, rowIdx, "SETTLEMENTS & EXCISE DUTY", s.bold);
        rowIdx = writeTxnHeaderRow(sheet, rowIdx, s.bold);
        if (settRows.isEmpty()) {
            for (int i = 0; i < 3; i++) rowIdx = writeEmptyTxnRow(sheet, rowIdx);
        } else {
            for (Settlements r : settRows) {
                Row row = sheet.createRow(rowIdx++);
                setString(row, 0, r.getReferenceNumber());
                setString(row, 1, r.getTerminalNumber());
                setAmountCell(row, 2, r.getTotalAmount(), s.file);
                setAmountCell(row, 3, r.getSettlementAmount(), s.posting);
                setString(row, 4, r.getPartTranType());
                setString(row, 5, r.getGl_account());
                setString(row, 6, r.getBranchCode());
                setString(row, 7, r.getTransParticular());
            }
        }

        // gap row
        sheet.createRow(rowIdx++);

        // ── Section 2: COMMISSIONS ───────────────────────────────────────────
        rowIdx = writeSectionHeader(sheet, rowIdx, "COMMISSIONS", s.bold);
        rowIdx = writeTxnHeaderRow(sheet, rowIdx, s.bold);
        if (commRows.isEmpty()) {
            for (int i = 0; i < 3; i++) rowIdx = writeEmptyTxnRow(sheet, rowIdx);
        } else {
            for (Settlements r : commRows) {
                Row row = sheet.createRow(rowIdx++);
                setString(row, 0, r.getReferenceNumber());
                setString(row, 1, r.getTerminalNumber());
                setAmountCell(row, 2, r.getTotalAmount(), s.file);
                setAmountCell(row, 3, r.getSettlementAmount(), s.posting);
                setString(row, 4, r.getPartTranType());
                setString(row, 5, r.getGl_account());
                setString(row, 6, r.getBranchCode());
                setString(row, 7, r.getTransParticular());
            }
        }

        // H/O net settlement row
        if (locTotal != null && locTotal.compareTo(BigDecimal.ZERO) != 0) {
            String netTranType = locTotal.compareTo(BigDecimal.ZERO) >= 0 ? "C" : "D";
            rowIdx = writeTxnRow(sheet, rowIdx, "", "H/O",
                    null, locTotal, netTranType, settlementAccount, "000",
                    "H/O SETT " + moduleName + " " + sheetName, s);
        }

        for (int i = 0; i < TXN_HEADERS.length; i++) sheet.autoSizeColumn(i);
    }

    public WuDailySummaryData computeDailySummary(
            List<WesternUnionActivityRecord> activity,
            List<WesternUnionCommissionRecord> commission,
            List<WesternUnionSummaryRecord> summary,
            LocalDate date,
            Long moduleTypeId) {
        BigDecimal fxGainRatePct = loadRatePct(moduleTypeId, RateType.EXCHANGE);
        BigDecimal commRatePct = loadRatePct(moduleTypeId, RateType.COMMISSION);
        BigDecimal commsRate = fxGainRatePct.add(commRatePct).divide(ONE_HUNDRED, 10, RoundingMode.HALF_UP);
        return computeDailySummary(activity, commission, summary, date, commsRate);
    }

    public WuDailySummaryData computeDailySummary(
            List<WesternUnionActivityRecord> activity,
            List<WesternUnionCommissionRecord> commission,
            List<WesternUnionSummaryRecord> summary,
            LocalDate date,
            BigDecimal commsRate) {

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
                    BigDecimal fee = r.getFeeAmount() != null ? r.getFeeAmount().abs() : BigDecimal.ZERO;
                    BigDecimal tax = r.getTaxAmount() != null ? r.getTaxAmount().abs() : BigDecimal.ZERO;
                    return base.add(fee).add(tax).negate();
                })
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Sum all commission totals first, then split once with remainder approach.
        // Splitting per-record and rounding independently causes small cumulative variances.
        BigDecimal totalCommAbs = commission.stream()
                .map(r -> r.getTotalCommission() != null ? r.getTotalCommission().abs() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal commsTotal = totalCommAbs.multiply(commsRate).setScale(SCALE, ROUNDING);
        BigDecimal mktShare = totalCommAbs.subtract(commsTotal); // remainder — exact, zero rounding loss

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

    private void ensureSummaryBlockLabels(Workbook workbook, LocalDate date, Styles s, String[] accounts) {
        Sheet sheet = ensureSheet(workbook, SUMMARY_SHEET);
        int blockStart = blockStartRow(date.getDayOfMonth());

        // Header row labels
        Row hdr = getOrCreateRow(sheet, blockStart + ROW_HDR);
        setCellBold(hdr, 0, "Account", s.bold);
        setCellBold(hdr, 1, "Description", s.bold);

        // Data row labels — col 0 carries the GL account from SettlementGlConfig
        for (int i = 0; i < ROW_LABELS.length; i++) {
            Row row = getOrCreateRow(sheet, blockStart + ROW_RECEIVE + i);
            int rowOff = ROW_RECEIVE + i;
            String acct = (accounts != null && accounts.length > rowOff && accounts[rowOff] != null)
                    ? accounts[rowOff] : "";
            setString(row, 0, acct);
            setString(row, 1, ROW_LABELS[i]);
        }
        sheet.autoSizeColumn(0);
        sheet.autoSizeColumn(1);
    }

    private void writeSummaryColumn(Workbook workbook, LocalDate date,
                                    WuDailySummaryData data, Styles s) {
        Sheet sheet = ensureSheet(workbook, SUMMARY_SHEET);
        int day = date.getDayOfMonth();
        int blockStart = blockStartRow(day);
        int dayIdx = (day <= MAX_DATES_PER_BLOCK) ? day - 1 : day - MAX_DATES_PER_BLOCK - 1;
        int col = FIXED_COLS + dayIdx;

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
        setAmountCell(getOrCreateRow(sheet, blockStart + ROW_RECEIVE), col, data.getReceiveSett(), s.posting);
        setAmountCell(getOrCreateRow(sheet, blockStart + ROW_COMMS), col, data.getCommsTotal(), s.posting);
        setAmountCell(getOrCreateRow(sheet, blockStart + ROW_MKT_SHARE), col, data.getMktShare(), s.posting);
        setAmountCell(getOrCreateRow(sheet, blockStart + ROW_EXCISE), col, data.getExciseDuty(), s.posting);
        setAmountCell(getOrCreateRow(sheet, blockStart + ROW_SEND), col, data.getSendSett(), s.posting);
        setAmountCell(getOrCreateRow(sheet, blockStart + ROW_LOC), col, data.getLocTotal(), s.posting);

        // Pending Settlement row — yellow text; "-" when no pending variance
        BigDecimal pending = data.getPendingVariance();
        Row pendingRow = getOrCreateRow(sheet, blockStart + ROW_PENDING);
        if (pending != null && pending.compareTo(BigDecimal.ZERO) != 0) {
            setAmountCell(pendingRow, col, pending, s.pendingAmount);
        } else {
            setString(pendingRow, col, "-");
        }

        // Row NET: sum of all seven categories including any pending variance; display "-" if effectively zero
        BigDecimal net = safeAdd(safeAdd(safeAdd(data.getReceiveSett(), data.getCommsTotal()),
                        safeAdd(data.getMktShare(), data.getExciseDuty())),
                safeAdd(safeAdd(data.getSendSett(), data.getLocTotal()), data.getPendingVariance()))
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

    private void writeDaySheet(
            Workbook workbook,
            String sheetName,
            List<WesternUnionActivityRecord> activity,
            List<WesternUnionCommissionRecord> commission,
            Styles s,
            boolean empty,
            BigDecimal fxGainRate,
            BigDecimal commRate,
            BigDecimal locTotal,
            String settlementAccount,
            String moduleName) {

        // Avoid overwriting an already-populated sheet on subsequent runs
        if (workbook.getSheet(sheetName) != null) {
            log.debug("WU Monthly: sheet '{}' already exists — skipping.", sheetName);
            return;
        }

        Sheet sheet = workbook.createSheet(sheetName);
        int rowIdx = 0;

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
                        "C", r.getAccount(), r.getBranchCode(),
                        "MTCN: " + mtcn(r) + "  " + sheetName,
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
                        "C", r.getAccount(), r.getBranchCode(),
                        "EXCISE DUTY " + mtcn(r) + " " + sheetName,
                        s);
            }
            // Send rows (S transactions)
            for (WesternUnionActivityRecord r : activity) {
                if (!"S".equalsIgnoreCase(r.getTranType())) continue;
                BigDecimal base = r.getBaseAmount() != null ? r.getBaseAmount().abs() : BigDecimal.ZERO;
                BigDecimal fee = r.getFeeAmount() != null ? r.getFeeAmount().abs() : BigDecimal.ZERO;
                BigDecimal tax = r.getTaxAmount() != null ? r.getTaxAmount().abs() : BigDecimal.ZERO;
                BigDecimal fileAmt = base.add(fee).add(tax).negate();  // negative debit
                rowIdx = writeTxnRow(sheet, rowIdx,
                        mtcn(r), r.getTerminalId(),
                        fileAmt,
                        fileAmt,          // posting = same negative value → shown as (x) in Excel
                        "D", r.getAccount(), r.getBranchCode(),
                        "MTCN: " + mtcn(r) + "  " + sheetName,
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
                BigDecimal total = c.getTotalCommission() != null ? c.getTotalCommission() : BigDecimal.ZERO;
                String account = c.getAccount() != null ? c.getAccount() : "";

                // Remainder approach: fxGain + commAmt + mktShareThis == totalAbs exactly
                BigDecimal totalAbs = total.abs();
                BigDecimal fxGain = totalAbs.multiply(fxGainRate).setScale(SCALE, ROUNDING);
                BigDecimal commAmt = totalAbs.multiply(commRate).setScale(SCALE, ROUNDING);
                BigDecimal mktShareThis = totalAbs.subtract(fxGain).subtract(commAmt);

                rowIdx = writeTxnRow(sheet, rowIdx, "", "", BigDecimal.ZERO, fxGain,
                        "C", account, c.getBranchCode(), "COMM FXGAIN " + sheetName, s);
                rowIdx = writeTxnRow(sheet, rowIdx, "", "", BigDecimal.ZERO, commAmt,
                        "C", account, c.getBranchCode(), "COMM " + sheetName, s);

                mktAccumulator = mktAccumulator.add(mktShareThis);
            }
            // Market Share lump sum
            if (!commission.isEmpty()) {
                rowIdx = writeTxnRow(sheet, rowIdx, "", "", BigDecimal.ZERO,
                        mktAccumulator.abs(), "C", "", "000", "COMM MktShare " + sheetName, s);
            }
        }

        // H/O net settlement row
        if (!empty && locTotal != null && locTotal.compareTo(BigDecimal.ZERO) != 0) {
            String netTranType = locTotal.compareTo(BigDecimal.ZERO) >= 0 ? "C" : "D";
            rowIdx = writeTxnRow(sheet, rowIdx, "", "H/O",
                    locTotal, locTotal, netTranType, settlementAccount, "000",
                    "H/O SETT " + moduleName + " " + sheetName, s);
        }

        // Auto-size all transaction columns
        for (int i = 0; i < TXN_HEADERS.length; i++) sheet.autoSizeColumn(i);
    }

    /**
     * Returns the raw DB percentage (e.g. 45) for the given module+rate combination. Divide by ONE_HUNDRED at call site.
     */
    private BigDecimal loadRatePct(Long moduleTypeId, RateType rateType) {
        return ratesConfigRepository
                .findFirstByModuleType_IdAndRateType(moduleTypeId, rateType)
                .map(rc -> rc.getPercentage() != null ? rc.getPercentage() : BigDecimal.ZERO)
                .orElseThrow(() -> new IllegalStateException(
                        "No RatesConfig found for moduleTypeId=" + moduleTypeId + ", rateType=" + rateType));
    }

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
                            String tranType, String account, String branchCode,
                            String remarks, Styles s) {
        Row row = sheet.createRow(rowIdx++);
        setString(row, 0, ref);
        setString(row, 1, terminalId);
        setAmountCell(row, 2, fileAmt, s.file);
        setAmountCell(row, 3, postingAmt, s.posting);
        setString(row, 4, tranType);
        setString(row, 5, account);
        setString(row, 6, branchCode);
        setString(row, 7, remarks);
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

        Font italicFont = workbook.createFont();
        italicFont.setItalic(true);
        CellStyle note = workbook.createCellStyle();
        note.setFont(italicFont);
        note.setDataFormat(df.getFormat(ACCOUNTING_FMT));

        Font yellowFont = workbook.createFont();
        yellowFont.setColor(IndexedColors.YELLOW.getIndex());
        CellStyle pendingAmount = workbook.createCellStyle();
//        pendingAmount.setFont(yellowFont);
        pendingAmount.setDataFormat(df.getFormat(ACCOUNTING_FMT));

        return new Styles(bold, file, posting, note, pendingAmount);
    }

    /**
     * Loads and validates SettlementGlConfig entries for WU.
     * WU requires: 1 SETTLEMENT (shared across all settlement rows), 1 COMMISSION, 1 MARKETING, 1 EXCESS_DUTY.
     * Throws if any config is not APPROVED or a required type is missing.
     */
    private String[] loadWuAccounts(Long moduleTypeId) {
        List<SettlementGlConfig> configs = settlementGlConfigRepository.findByModuleType_Id(moduleTypeId);
        if (configs.isEmpty()) {
            throw new IllegalStateException(
                    "No Settlement GL Configs found for module " + moduleTypeId +
                    ". Please configure Settlement, Commission, Marketing and Excise Duty accounts before generating the report.");
        }
        for (SettlementGlConfig cfg : configs) {
            if (cfg.getApprovalStatus() != ApprovalStatus.APPROVED) {
                throw new IllegalStateException(
                        "Settlement GL Config [" + cfg.getConfigType() + "] for module " + moduleTypeId +
                        " is not APPROVED (status: " + cfg.getApprovalStatus() + "). Cannot generate report.");
            }
        }
        java.util.Comparator<SettlementGlConfig> byId = java.util.Comparator.comparing(SettlementGlConfig::getId);
        List<String> settlements = configs.stream().filter(c -> c.getConfigType() == ConfigType.SETTLEMENT)
                .sorted(byId).map(SettlementGlConfig::getGlAccount).collect(java.util.stream.Collectors.toList());
        List<String> commissions = configs.stream().filter(c -> c.getConfigType() == ConfigType.COMMISSION)
                .sorted(byId).map(SettlementGlConfig::getGlAccount).collect(java.util.stream.Collectors.toList());
        List<String> marketings = configs.stream().filter(c -> c.getConfigType() == ConfigType.MARKETING)
                .sorted(byId).map(SettlementGlConfig::getGlAccount).collect(java.util.stream.Collectors.toList());
        List<String> excessDuties = configs.stream().filter(c -> c.getConfigType() == ConfigType.EXCISE_DUTY)
                .sorted(byId).map(SettlementGlConfig::getGlAccount).collect(java.util.stream.Collectors.toList());

        // Each type needs at least one account — the single SETTLEMENT account is shared across all settlement rows
        if (settlements.isEmpty()) {
            throw new IllegalStateException(
                    "No SETTLEMENT GL Config found for module " + moduleTypeId +
                    ". Please configure and approve a Settlement account before generating the report.");
        }
        if (commissions.isEmpty()) {
            throw new IllegalStateException(
                    "No COMMISSION GL Config found for module " + moduleTypeId +
                    ". Please configure and approve a Commission account before generating the report.");
        }
        if (marketings.isEmpty()) {
            throw new IllegalStateException(
                    "No MARKETING GL Config found for module " + moduleTypeId +
                    ". Please configure and approve a Marketing account before generating the report.");
        }
        if (excessDuties.isEmpty()) {
            throw new IllegalStateException(
                    "No EXCESS_DUTY GL Config found for module " + moduleTypeId +
                    ". Please configure and approve an Excise Duty account before generating the report.");
        }

        // Index 0 unused; indices map to row offsets ROW_RECEIVE=1 .. ROW_NET=8
        // The single settlement account is reused for all settlement rows (Receive, Send, LOC Total)
        String settlementAccount = settlements.get(0);
        String[] accounts = new String[9];
        accounts[ROW_RECEIVE] = settlementAccount;
        accounts[ROW_COMMS] = commissions.get(0);
        accounts[ROW_MKT_SHARE] = marketings.get(0);
        accounts[ROW_EXCISE] = excessDuties.get(0);
        accounts[ROW_SEND] = settlementAccount;
        accounts[ROW_LOC] = settlementAccount;
        accounts[ROW_PENDING] = marketings.get(0); // PENDING SETTLEMENT maps to MARKETING GL
        accounts[ROW_NET] = ""; // NET row is a calculated total — no GL account
        return accounts;
    }

    private record Styles(CellStyle bold, CellStyle file, CellStyle posting, CellStyle note, CellStyle pendingAmount) {
    }
}
