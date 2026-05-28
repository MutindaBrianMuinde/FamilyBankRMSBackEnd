package co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram;

import co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto.MgDailySummaryData;
import co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto.MoneyGamDailySummaryRecord;
import co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto.MoneyGramTransactionRecord;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.enums.ConfigType;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.models.SettlementGlConfig;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.repository.SettlementGlConfigRepository;
import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.enums.RateType;
import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.repository.RatesConfigRepository;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.Branch;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.BranchRepository;
import co.ke.emtechhousee.emtr.Settlements.shared.model.DailySettlementSummary;
import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.util.IOUtils;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class MgMonthlyReportService {

    private static final int BLOCK1_START_ROW = 0;   // header row of block-1
    private static final int BLOCK2_START_ROW = 10;  // rows 8-9 are empty gap
    private static final int MAX_DATES_PER_BLOCK = 15;
    private static final int FIXED_COLS = 2;   // col 0 = Account, col 1 = Description
    // Row offsets within a block (0 = date header row)
    private static final int ROW_HDR = 0;
    private static final int ROW_RECEIVE = 1;
    private static final int ROW_EXCISE = 2;
    private static final int ROW_COMMISSION = 3;
    private static final int ROW_SEND = 4;
    private static final int ROW_LOC = 5;
    private static final int ROW_PENDING = 6;
    private static final int ROW_NET = 7;
    /**
     * Row description labels (col 1 of summary, offsets 1-6 within each block).
     */
    private static final String[] ROW_LABELS = {
            "RECEIVE TXNs",
            "EXCISE DUTY",
            "COMMISSION",
            "SEND TXNs",
            "H/O SETT",
            "",      // ROW_PENDING — GL account shown, description intentionally empty
            "NET"
    };
    private static final String SUMMARY_SHEET = "Summary";
    private static final String DATE_PATTERN = "dd.MM.yyyy";
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern(DATE_PATTERN);
    // SEND_FEE_INCLUSION_RATE (RateType.SETTLEMENT) and SEND_COMMISSION_RATE (RateType.COMMISSION)
    // are loaded from RatesConfig at runtime — no longer hardcoded.
    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);
    private static final int SCALE = 2;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;
    private static final String ACCOUNTING_FMT = "#,##0.00_);(#,##0.00)";
    private static final String PLAIN_FMT = "#,##0.00";
    private static final String[] TXN_HEADERS = {
            "Ref", "Branch Name", "File Amount", "Posting Amount",
            "Tran Type", "Account", "Branch Code", "Remarks"
    };
    private final SettlementGlConfigRepository settlementGlConfigRepository;
    private final ModuleTypeRepo moduleTypeRepo;
    private final RatesConfigRepository ratesConfigRepository;
    private final BranchRepository branchRepository;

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

    private static String ref(MoneyGramTransactionRecord r) {
        return r.getTranRef() != null ? r.getTranRef() : "";
    }

    private static BigDecimal safeAdd(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) return BigDecimal.ZERO;
        if (a == null) return b;
        if (b == null) return a;
        return a.add(b);
    }

    public byte[] buildMonthlyReportFromDb(List<Settlements> rows, List<DailySettlementSummary> summaries, String yearMonth, Long moduleTypeId) {

        IOUtils.setByteArrayMaxOverride(1_073_741_824);
        String[] accounts = loadMgAccounts(moduleTypeId);
        String moduleName = moduleTypeRepo.findById(moduleTypeId).map(ModuleType::getModuleName).orElse("");

        BigDecimal sendFeeRate = loadRate(moduleTypeId, RateType.SETTLEMENT);
        BigDecimal sendCommRate = loadRate(moduleTypeId, RateType.COMMISSION);

        Branch headOfficeBranch = branchRepository.findFirstByModuleType_IdAndIsHeadOfficeTrue(moduleTypeId)
                .orElseThrow(() -> new IllegalStateException(
                        "No head office branch configured for moduleTypeId=" + moduleTypeId
                        + ". Please designate a head office branch before generating the report."));
        String headOfficeName = headOfficeBranch.getName();
        String headOfficeCode = headOfficeBranch.getBranchCode();

        // Group settlement rows by day
        Map<LocalDate, List<Settlements>> byDay = new java.util.LinkedHashMap<>();
        for (Settlements s : rows) {
            LocalDate d = new java.sql.Date(s.getSettlementDate().getTime()).toLocalDate();
            byDay.computeIfAbsent(d, k -> new ArrayList<>()).add(s);
        }
        // Group summaries by day
        Map<LocalDate, DailySettlementSummary> summaryByDay = new java.util.LinkedHashMap<>();
        for (DailySettlementSummary ds : summaries) {
            LocalDate d = new java.sql.Date(ds.getSettlementDate().getTime()).toLocalDate();
            summaryByDay.put(d, ds);
        }

        // Determine the full range of days in the month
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
                    // Build MgDailySummaryData from saved aggregate
                    MgDailySummaryData data = MgDailySummaryData.builder()
                            .date(date)
                            .receiveSett(ds.getReceiveSett() != null ? ds.getReceiveSett() : BigDecimal.ZERO)
                            .exciseDuty(ds.getExciseDuty() != null ? ds.getExciseDuty() : BigDecimal.ZERO)
                            .commission(ds.getCommission() != null ? ds.getCommission() : BigDecimal.ZERO)
                            .sendSett(ds.getSendSett() != null ? ds.getSendSett() : BigDecimal.ZERO)
                            .locTotal(ds.getLocTotal() != null ? ds.getLocTotal() : BigDecimal.ZERO)
                            .fxVariance(ds.getFxVariance())
                            .pendingVariance(ds.getPendingVariance())
                            .build();
                    writeSummaryColumn(workbook, date, data, styles);
                    writeDaySheetFromDb(workbook, formattedDay, byDay.getOrDefault(date, Collections.emptyList()), styles, ds.getLocTotal() != null ? ds.getLocTotal() : BigDecimal.ZERO, accounts[ROW_RECEIVE], moduleName, headOfficeName, headOfficeCode);
                } else {
                    writeSummaryColumn(workbook, date, null, styles);
                    writeDaySheet(workbook, formattedDay, Collections.emptyList(), Collections.emptyList(), styles, true, sendFeeRate, sendCommRate, BigDecimal.ZERO, accounts[ROW_RECEIVE], moduleName, headOfficeName, headOfficeCode);
                }
            }

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            workbook.write(bos);
            return bos.toByteArray();

        } catch (IOException e) {
            throw new RuntimeException("Failed to build MG monthly report from DB: " + e.getMessage(), e);
        }
    }

    private void writeDaySheetFromDb(Workbook workbook, String sheetName,
                                     List<Settlements> rows, Styles s, BigDecimal locTotal,
                                     String settlementAccount, String moduleName,
                                     String headOfficeName, String headOfficeCode) {
        if (workbook.getSheet(sheetName) != null) {
            log.debug("MG Monthly (DB): sheet '{}' already exists — skipping.", sheetName);
            return;
        }

        Sheet sheet = workbook.createSheet(sheetName);
        int rowIdx = 0;

        rowIdx = writeSectionHeader(sheet, rowIdx, "SETTLEMENTS", s.bold);
        rowIdx = writeTxnHeaderRow(sheet, rowIdx, s.bold);

        if (rows.isEmpty()) {
            for (int i = 0; i < 4; i++) rowIdx = writeEmptyTxnRow(sheet, rowIdx);
        } else {
            for (Settlements r : rows) {
                Row row = sheet.createRow(rowIdx++);
                setString(row, 0, r.getReferenceNumber());
                setString(row, 1, r.getBranchName());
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
            rowIdx = writeTxnRow(sheet, rowIdx, "", headOfficeName,
                    null, locTotal, netTranType, settlementAccount, headOfficeCode,
                    "H/O SETT " + moduleName + " " + sheetName, s);
        }

        for (int i = 0; i < TXN_HEADERS.length; i++) sheet.autoSizeColumn(i);
    }

    public MgDailySummaryData computeDailySummary(List<MoneyGramTransactionRecord> activity, List<MoneyGamDailySummaryRecord> summary, LocalDate date, Long moduleTypeId) {
        BigDecimal sendFeeRate = loadRate(moduleTypeId, RateType.SETTLEMENT);
        BigDecimal sendCommRate = loadRate(moduleTypeId, RateType.COMMISSION);
        return computeDailySummary(activity, summary, date, sendFeeRate, sendCommRate);
    }

    public MgDailySummaryData computeDailySummary(List<MoneyGramTransactionRecord> activity, List<MoneyGamDailySummaryRecord> summary, LocalDate date, BigDecimal sendFeeRate,
                                                  BigDecimal sendCommRate) {

        // Receive: Σ |baseAmount| for C records (col X — the credited receive amount)
        BigDecimal receiveSett = activity.stream()
                .filter(r -> "C".equals(r.getTranType()))
                .map(r -> r.getBaseAmount() != null ? r.getBaseAmount().abs() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Excise Duty: Σ |commAmount| for D records
        BigDecimal exciseDuty = activity.stream()
                .filter(r -> "D".equals(r.getTranType()))
                .map(r -> r.getCommAmount() != null ? r.getCommAmount().abs() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Commission: Σ |sendCommRate × feeAmount| for D records
        BigDecimal commission = activity.stream()
                .filter(r -> "D".equals(r.getTranType()))
                .map(r -> {
                    BigDecimal fee = r.getFeeAmount() != null ? r.getFeeAmount() : BigDecimal.ZERO;
                    return fee.multiply(sendCommRate).setScale(SCALE, ROUNDING).abs();
                })
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Send: Σ -(baseAmount + sendFeeRate × feeAmount) for D records.
        // baseAmount for SEN = col AJ; posting includes the fee portion at the settlement rate.
        BigDecimal sendSett = activity.stream()
                .filter(r -> "D".equals(r.getTranType()))
                .map(r -> {
                    BigDecimal base = r.getBaseAmount() != null ? r.getBaseAmount() : BigDecimal.ZERO;
                    BigDecimal fee = r.getFeeAmount() != null ? r.getFeeAmount() : BigDecimal.ZERO;
                    return base.add(fee.multiply(sendFeeRate).setScale(SCALE, ROUNDING)).abs().negate();
                })
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Net Total (LOC): from the summary file's Net Total row
        BigDecimal locTotal = summary.stream()
                .filter(r -> r.getTranType() != null
                             && r.getTranType().toLowerCase(Locale.ENGLISH).contains("net"))
                .map(r -> r.getTotalAmount() != null ? r.getTotalAmount() : BigDecimal.ZERO)
                .findFirst()
                .orElse(BigDecimal.ZERO);

        return MgDailySummaryData.builder()
                .date(date)
                .receiveSett(receiveSett)
                .exciseDuty(exciseDuty)
                .commission(commission)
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
                                    MgDailySummaryData data, Styles s) {
        Sheet sheet = ensureSheet(workbook, SUMMARY_SHEET);
        int day = date.getDayOfMonth();
        int blockStart = blockStartRow(day);
        int dayIdx = (day <= MAX_DATES_PER_BLOCK) ? day - 1 : day - MAX_DATES_PER_BLOCK - 1;
        int col = FIXED_COLS + dayIdx;

        // Date header — bold
        Row hdrRow = getOrCreateRow(sheet, blockStart + ROW_HDR);
        setCellBold(hdrRow, col, date.format(FMT), s.bold);

        if (data == null) {
            for (int offset = ROW_RECEIVE; offset <= ROW_NET; offset++) {
                setString(getOrCreateRow(sheet, blockStart + offset), col, "-");
            }
            return;
        }

        setAmountCell(getOrCreateRow(sheet, blockStart + ROW_RECEIVE), col, data.getReceiveSett(), s.posting);
        setAmountCell(getOrCreateRow(sheet, blockStart + ROW_EXCISE), col, data.getExciseDuty(), s.posting);
        setAmountCell(getOrCreateRow(sheet, blockStart + ROW_COMMISSION), col, data.getCommission(), s.posting);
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

        // NET — sum of all six categories including any pending variance; "-" if effectively zero
        BigDecimal net = safeAdd(safeAdd(safeAdd(data.getReceiveSett(), data.getExciseDuty()),
                        safeAdd(data.getCommission(), data.getSendSett())),
                safeAdd(data.getLocTotal(), data.getPendingVariance()))
                .setScale(SCALE, ROUNDING);

        Row netRow = getOrCreateRow(sheet, blockStart + ROW_NET);
        if (net.compareTo(BigDecimal.ZERO) == 0) {
            setString(netRow, col, "-");
        } else {
            setAmountCell(netRow, col, net, s.posting);
        }

        sheet.autoSizeColumn(col);
    }

    private void writeDaySheet(
            Workbook workbook,
            String sheetName,
            List<MoneyGramTransactionRecord> activity,
            List<MoneyGamDailySummaryRecord> summary,
            Styles s,
            boolean empty,
            BigDecimal sendFeeRate,
            BigDecimal sendCommRate,
            BigDecimal locTotal,
            String settlementAccount,
            String moduleName,
            String headOfficeName,
            String headOfficeCode) {

        if (workbook.getSheet(sheetName) != null) {
            log.debug("MG Monthly: sheet '{}' already exists — skipping.", sheetName);
            return;
        }

        Sheet sheet = workbook.createSheet(sheetName);
        int rowIdx = 0;

        // ── Section header ────────────────────────────────────────────────────
        rowIdx = writeSectionHeader(sheet, rowIdx, "SETTLEMENTS", s.bold);
        rowIdx = writeTxnHeaderRow(sheet, rowIdx, s.bold);

        if (empty) {
            for (int i = 0; i < 4; i++) rowIdx = writeEmptyTxnRow(sheet, rowIdx);
        } else {
            // ── Receive rows (C) ──────────────────────────────────────────────
            for (MoneyGramTransactionRecord r : activity) {
                if (!"C".equals(r.getTranType())) continue;
                BigDecimal fileAmt = r.getBaseAmount() != null ? r.getBaseAmount() : BigDecimal.ZERO;
                BigDecimal postingAmt = fileAmt.abs();
                rowIdx = writeTxnRow(sheet, rowIdx,
                        ref(r), r.getBranchName(),
                        fileAmt, postingAmt,
                        "C", r.getAccountNumber(), r.getBranchCode(),
                        "REF: " + ref(r) + "  " + sheetName, s);
            }

            // ── Excise Duty rows (one per D record) ───────────────────────────
            for (MoneyGramTransactionRecord r : activity) {
                if (!"D".equals(r.getTranType())) continue;
                BigDecimal comm = r.getCommAmount() != null ? r.getCommAmount().abs() : BigDecimal.ZERO;
                if (comm.compareTo(BigDecimal.ZERO) == 0) continue;
                rowIdx = writeTxnRow(sheet, rowIdx,
                        ref(r), r.getBranchName(),
                        BigDecimal.ZERO, comm,
                        "C", r.getAccountNumber(), r.getBranchCode(),
                        "EXCISE DUTY " + ref(r) + " " + sheetName, s);
            }

            // ── Commission rows (one per D record) ────────────────────────────
            for (MoneyGramTransactionRecord r : activity) {
                if (!"D".equals(r.getTranType())) continue;
                BigDecimal fee = r.getFeeAmount() != null ? r.getFeeAmount() : BigDecimal.ZERO;
                BigDecimal commPosting = fee.multiply(sendCommRate)
                        .setScale(SCALE, ROUNDING).abs();
                if (commPosting.compareTo(BigDecimal.ZERO) == 0) continue;
                rowIdx = writeTxnRow(sheet, rowIdx,
                        ref(r), r.getBranchName(),
                        BigDecimal.ZERO, commPosting,
                        "C", r.getAccountNumber(), r.getBranchCode(),
                        "COMMISSION " + ref(r) + " " + sheetName, s);
            }

            // ── Send rows (D) ─────────────────────────────────────────────────
            for (MoneyGramTransactionRecord r : activity) {
                if (!"D".equals(r.getTranType())) continue;
                BigDecimal base = r.getBaseAmount() != null ? r.getBaseAmount() : BigDecimal.ZERO;
                BigDecimal fee = r.getFeeAmount() != null ? r.getFeeAmount() : BigDecimal.ZERO;
                // File amount = baseAmount (col AJ); posting = -(base + sendFeeRate × fee)
                BigDecimal posting = base
                        .add(fee.multiply(sendFeeRate).setScale(SCALE, ROUNDING))
                        .abs().negate();
                rowIdx = writeTxnRow(sheet, rowIdx,
                        ref(r), r.getBranchName(),
                        base, posting,
                        "D", r.getAccountNumber(), r.getBranchCode(),
                        "REF: " + ref(r) + "  " + sheetName, s);
            }
        }

        // H/O net settlement row
        if (!empty && locTotal != null && locTotal.compareTo(BigDecimal.ZERO) != 0) {
            String netTranType = locTotal.compareTo(BigDecimal.ZERO) >= 0 ? "C" : "D";
            rowIdx = writeTxnRow(sheet, rowIdx, "", headOfficeName,
                    locTotal, locTotal, netTranType, settlementAccount, headOfficeCode,
                    "H/O SETT " + moduleName + " " + sheetName, s);
        }

        // Auto-size all columns
        for (int i = 0; i < TXN_HEADERS.length; i++) sheet.autoSizeColumn(i);
    }

    private BigDecimal loadRate(Long moduleTypeId, RateType rateType) {
        return ratesConfigRepository
                .findFirstByModuleType_IdAndRateType(moduleTypeId, rateType)
                .map(r -> r.getPercentage().divide(ONE_HUNDRED, 4, ROUNDING))
                .orElseThrow(() -> new IllegalStateException(
                        "No RatesConfig found for moduleTypeId=" + moduleTypeId
                        + ", rateType=" + rateType
                        + ". Please configure this rate before generating the report."));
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
                            String ref, String branchName,
                            BigDecimal fileAmt, BigDecimal postingAmt,
                            String tranType, String account, String branchCode,
                            String remarks, Styles s) {
        Row row = sheet.createRow(rowIdx++);
        setString(row, 0, ref);
        setString(row, 1, branchName);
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
     * Loads and validates SettlementGlConfig entries for MG.
     * MG requires exactly: 1 SETTLEMENT (shared across all settlement rows), 1 EXCESS_DUTY, 1 COMMISSION.
     * Throws if any config is not APPROVED or a required type is missing.
     */
    private String[] loadMgAccounts(Long moduleTypeId) {
        ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId).orElseThrow(() -> new ResourceNotFoundException("Unavailable module type with id " + moduleTypeId));
        List<SettlementGlConfig> configs = settlementGlConfigRepository.findByModuleType_Id(moduleTypeId);
        if (configs.isEmpty()) {
            throw new IllegalStateException(
                    "No Settlement GL Configs found for module " + moduleType.getModuleName() +
                    ". Please configure Settlement, Commission and Excise Duty accounts before generating the report.");
        }
        for (SettlementGlConfig cfg : configs) {
            if (cfg.getApprovalStatus() != ApprovalStatus.APPROVED) {
                throw new IllegalStateException(
                        "Settlement GL Config [" + cfg.getConfigType() + "] for module " + moduleType.getModuleName() +
                        " is not APPROVED (status: " + cfg.getApprovalStatus() + "). Cannot generate report.");
            }
        }
        Comparator<SettlementGlConfig> byId = Comparator.comparing(SettlementGlConfig::getId);
        List<String> settlements = configs.stream().filter(c -> c.getConfigType() == ConfigType.SETTLEMENT)
                .sorted(byId).map(SettlementGlConfig::getGlAccount).    collect(java.util.stream.Collectors.toList());
        List<String> excessDuties = configs.stream().filter(c -> c.getConfigType() == ConfigType.EXCISE_DUTY)
                .sorted(byId).map(SettlementGlConfig::getGlAccount).collect(java.util.stream.Collectors.toList());
        List<String> commissions = configs.stream().filter(c -> c.getConfigType() == ConfigType.COMMISSION)
                .sorted(byId).map(SettlementGlConfig::getGlAccount).collect(java.util.stream.Collectors.toList());

        // Each type needs at least one account — the single SETTLEMENT account is shared across all settlement rows
        if (settlements.isEmpty()) {
            throw new IllegalStateException(
                    "No SETTLEMENT GL Config found for module " + moduleTypeId +
                    ". Please configure and approve a Settlement account before generating the report.");
        }
        if (excessDuties.isEmpty()) {
            throw new IllegalStateException(
                    "No EXCESS_DUTY GL Config found for module " + moduleTypeId +
                    ". Please configure and approve an Excise Duty account before generating the report.");
        }
        if (commissions.isEmpty()) {
            throw new IllegalStateException(
                    "No COMMISSION GL Config found for module " + moduleTypeId +
                    ". Please configure and approve a Commission account before generating the report.");
        }

        // Index 0 unused; indices map to row offsets ROW_RECEIVE=1 .. ROW_NET=6
        // The single settlement account is reused for all settlement rows (Receive, Send, Net Total)
        String settlementAccount = settlements.get(0);
        String[] accounts = new String[8];
        accounts[ROW_RECEIVE] = settlementAccount;
        accounts[ROW_EXCISE] = excessDuties.get(0);
        accounts[ROW_COMMISSION] = commissions.get(0);
        accounts[ROW_SEND] = settlementAccount;
        accounts[ROW_LOC] = settlementAccount;
        accounts[ROW_PENDING] = settlementAccount; // PENDING SETTLEMENT maps to the same SETTLEMENT GL
        accounts[ROW_NET] = ""; // NET row is a calculated total — no GL account
        return accounts;
    }

    private record Styles(CellStyle bold, CellStyle file, CellStyle posting, CellStyle note, CellStyle pendingAmount) {
    }
}
