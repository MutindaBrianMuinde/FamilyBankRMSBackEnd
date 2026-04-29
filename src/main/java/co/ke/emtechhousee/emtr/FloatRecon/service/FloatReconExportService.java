
package co.ke.emtechhousee.emtr.FloatRecon.service;

import co.ke.emtechhousee.emtr.FloatRecon.model.BranchConfig;
import co.ke.emtechhousee.emtr.FloatRecon.model.BranchExtEntry;
import co.ke.emtechhousee.emtr.FloatRecon.model.FloatCoreRecord;
import co.ke.emtechhousee.emtr.FloatRecon.model.FloatTpRecord;
import co.ke.emtechhousee.emtr.FloatRecon.repository.BranchConfigRepository;
import co.ke.emtechhousee.emtr.FloatRecon.repository.FloatCoreRecordRepository;
import co.ke.emtechhousee.emtr.FloatRecon.repository.FloatTpRecordRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

/**
 * Generates the Float Reconciliation Excel export file.
 *
 * Each active BranchConfig produces up to 4 row groups in the sheet:
 *   1. Super-agency main row
 *   2. Super-agency EXT rows (one per superAgencyExtEntry, if any)
 *   3. Float main row  (also carries BRANCH FLOAT TOTAL and FLOAT DIFFERENCE)
 *   4. Float EXT rows  (one per floatExtEntry, if any)
 *
 * Balance lookup strategy (applies to both TP and Core):
 *   → Try exact reconDate first.
 *   → If nothing found, fall back to the latest available record in the DB.
 *
 * Diff calculation:
 *   → A null balance is treated as ZERO so diffs are always computed
 *     when at least one side has a value.
 *   → Only when BOTH sides are null is the diff left blank.
 *
 * Summary block (written after all data rows):
 *   → Grand totals row (bold, grey background)
 *   → Total super agent float
 *   → Total branch float
 *   → Balance as per safaricom
 *   → DIFF row (green = 0, orange = variance)
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class FloatReconExportService {

    private final BranchConfigRepository    branchConfigRepository;
    private final FloatTpRecordRepository   floatTpRecordRepository;
    private final FloatCoreRecordRepository floatCoreRecordRepository;

    // ── Column indices ─────────────────────────────────────────────────────
    private static final int COL_STORE_NO    = 0;
    private static final int COL_BRANCH      = 1;
    private static final int COL_BALANCE     = 2;
    private static final int COL_SA_FLOAT    = 3;   // Super Agency Float Account
    private static final int COL_GL_FLOAT    = 4;   // GL Branch Float Account
    private static final int COL_FLOAT_TOTAL = 5;   // Branch Float Total
    private static final int COL_SA_DIFF     = 6;   // SuperAgency Difference (GL – Phone)
    private static final int COL_FLOAT_DIFF  = 7;   // Float Difference (GL – Phone)
    private static final int COL_REMARKS     = 8;

    // ── Special GL pair constants ──────────────────────────────────────────
    /** TP store code for Family Bank Limited (maps to H/O Main Float Account) */
    private static final String TP_STORE_HO_MAIN        = "325000";
    private static final String TP_NAME_HO_MAIN         = "FAMILY BANK LIMITED";
    private static final String CORE_GL_HO_MAIN         = "A01040005";
    private static final String CORE_NAME_HO_MAIN       = "H/O Main Float Account";

    /** TP store code for Family Bank Corporate Float Purchase (maps to MPesa Float For Corporates) */
    private static final String TP_STORE_MPESA_CORP     = "2135470";
    private static final String TP_NAME_MPESA_CORP      = "Family Bank Corporate Float Purchase";
    private static final String CORE_GL_MPESA_CORP      = "A01040040";
    private static final String CORE_NAME_MPESA_CORP    = "MPesa Float For Corporates";

    private static final String[] HEADERS = {
            "STORE NO",
            "BRANCH",
            "BALANCE",
            "Super Agency Float Account",
            "GL Branch Float Account",
            "BRANCH FLOAT TOTAL",
            "SUPERAGENCY DIFF",
            "FLOAT DIFF",
            "Remarks"
    };

    // ── Totals accumulator ─────────────────────────────────────────────────

    /**
     * Mutable accumulator for grand-total cells written in the summary block.
     * Collected across all BranchConfig rows during export generation.
     */
    private static class Totals {
        BigDecimal balance     = BigDecimal.ZERO;  // COL_BALANCE    (TP / Safaricom — all)
        BigDecimal saFloat     = BigDecimal.ZERO;  // COL_SA_FLOAT   (core SA balance)
        BigDecimal glFloat     = BigDecimal.ZERO;  // COL_GL_FLOAT   (core GL float)
        BigDecimal floatTotal  = BigDecimal.ZERO;  // COL_FLOAT_TOTAL
        BigDecimal saDiff      = BigDecimal.ZERO;  // COL_SA_DIFF
        BigDecimal floatDiff   = BigDecimal.ZERO;  // COL_FLOAT_DIFF
        // TP totals split by side — used for the labelled summary rows
        BigDecimal tpSaTotal   = BigDecimal.ZERO;  // SA main TP + all SA EXT TP
        BigDecimal tpFloatTotal = BigDecimal.ZERO; // Float main TP + all float EXT TP

        void accumulate(BigDecimal bal, BigDecimal sa, BigDecimal gl,
                        BigDecimal ft,  BigDecimal sad, BigDecimal fd) {
            if (bal != null) balance    = balance.add(bal);
            if (sa  != null) saFloat    = saFloat.add(sa);
            if (gl  != null) glFloat    = glFloat.add(gl);
            if (ft  != null) floatTotal = floatTotal.add(ft);
            if (sad != null) saDiff     = saDiff.add(sad);
            if (fd  != null) floatDiff  = floatDiff.add(fd);
        }

        void accumulateTpSa(BigDecimal tp) {
            if (tp != null) tpSaTotal = tpSaTotal.add(tp);
        }

        void accumulateTpFloat(BigDecimal tp) {
            if (tp != null) tpFloatTotal = tpFloatTotal.add(tp);
        }
    }

    // ── Public API ─────────────────────────────────────────────────────────

    /**
     * Builds and returns the Excel workbook as a byte array.
     *
     * @param moduleTypeId the module whose branch configs drive the report
     * @param reconDate    the reconciliation date to look up balances for
     */
    @Transactional(readOnly = true)
    public byte[] generateExport(Long moduleTypeId, Date reconDate) throws IOException {

        List<BranchConfig> configs =
                branchConfigRepository.findByModuleType_IdAndStatusTrue(moduleTypeId);

        log.info("[FloatExport] Generating export for moduleTypeId={}, reconDate={}, branches={}",
                moduleTypeId, reconDate, configs.size());

        try (Workbook wb = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            Sheet sheet = wb.createSheet("Float Recon");
            sheet.setDefaultRowHeightInPoints(15);

            // Build shared styles once
            CellStyle headerStyle    = buildHeaderStyle(wb);
            CellStyle amountStyle    = buildAmountStyle(wb);
            CellStyle textStyle      = buildTextStyle(wb);
            CellStyle diffGreen      = buildDiffStyle(wb, IndexedColors.BRIGHT_GREEN);
            CellStyle diffRed        = buildDiffStyle(wb, IndexedColors.RED);
            CellStyle totalsRowStyle = buildTotalsRowStyle(wb);
            CellStyle diffOrange     = buildDiffStyle(wb, IndexedColors.ORANGE);

            // Header row
            writeHeaderRow(sheet, headerStyle);

            int rowNum = 1;
            Totals totals = new Totals();

            for (BranchConfig cfg : configs) {
                rowNum = writeConfigRows(sheet, rowNum, cfg, moduleTypeId, reconDate,
                        amountStyle, textStyle, diffGreen, diffRed, totals);
            }

            // Blank separator between data and summary
            rowNum++;

            // Grand totals + labelled summary block
            rowNum = writeSummaryRows(sheet, rowNum, totals,
                    amountStyle, textStyle, totalsRowStyle, diffGreen, diffRed, diffOrange);

            // Special GL comparison section (H/O Main Float + MPesa Corporate)
            rowNum++;  // blank separator
            rowNum = writeSpecialGlSection(sheet, rowNum, moduleTypeId, reconDate,
                    amountStyle, textStyle, diffGreen, diffRed);

            autoSizeColumns(sheet);

            wb.write(out);
            log.info("[FloatExport] Export generated successfully — {} data rows written", rowNum - 1);
            return out.toByteArray();
        }
    }

    // ── Row writing ────────────────────────────────────────────────────────

    private int writeConfigRows(Sheet sheet, int rowNum, BranchConfig cfg,
                                Long moduleTypeId, Date reconDate,
                                CellStyle amountStyle, CellStyle textStyle,
                                CellStyle diffGreen, CellStyle diffRed,
                                Totals totals) {

        // ── Determine which sides are actually configured ─────────────────
        boolean hasSa    = hasValue(cfg.getSuperAgencyCode()) && hasValue(cfg.getSuperAgencyMpesaName());
        boolean hasFloat = hasValue(cfg.getFloatCode())       && hasValue(cfg.getFloatMpesaName());

        List<BranchExtEntry> floatExts = hasFloat && cfg.getFloatExtEntries()       != null ? cfg.getFloatExtEntries()       : List.of();
        List<BranchExtEntry> saExts    = hasSa    && cfg.getSuperAgencyExtEntries() != null ? cfg.getSuperAgencyExtEntries() : List.of();

        // ── Resolve TP balances (only for configured sides) ───────────────
        BigDecimal floatTpBal    = hasFloat ? getTpBalance(cfg.getFloatCode(),       moduleTypeId, reconDate) : null;
        BigDecimal saAgencyTpBal = hasSa    ? getTpBalance(cfg.getSuperAgencyCode(), moduleTypeId, reconDate) : null;

        // Sum all float EXT TP balances
        BigDecimal floatExtTpSum = floatExts.stream()
                .filter(e -> hasValue(e.getExtCode()))
                .map(e -> getTpBalance(e.getExtCode(), moduleTypeId, reconDate))
                .filter(b -> b != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Sum all super-agency EXT TP balances
        BigDecimal saExtTpSum = saExts.stream()
                .filter(e -> hasValue(e.getExtCode()))
                .map(e -> getTpBalance(e.getExtCode(), moduleTypeId, reconDate))
                .filter(b -> b != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // ── Resolve Core record (one per branch) ─────────────────────────
        FloatCoreRecord core = getCoreRecord(cfg.getBranchName(), moduleTypeId, reconDate);

        BigDecimal coreFloatBal = null;
        BigDecimal coreSaBal    = null;
        if (core != null) {
            if (hasFloat && cfg.getFloatCode().equals(core.getFloatRrn())) {
                coreFloatBal = core.getFloatBalance();
            } else if (hasFloat && core.getFloatRrn() == null) {
                coreFloatBal = core.getFloatBalance();
            }

            if (hasSa && cfg.getSuperAgencyCode().equals(core.getSuperAgencyRrn())) {
                coreSaBal = core.getSuperAgencyBalance();
            } else if (hasSa && core.getSuperAgencyRrn() == null) {
                coreSaBal = core.getSuperAgencyBalance();
            }

            log.debug("[FloatExport] branch='{}' configFloatCode='{}' coreFloatRrn='{}' coreFloatBal={} | configSaCode='{}' coreSaRrn='{}' coreSaBal={}",
                    cfg.getBranchName(),
                    cfg.getFloatCode(), core.getFloatRrn(), coreFloatBal,
                    cfg.getSuperAgencyCode(), core.getSuperAgencyRrn(), coreSaBal);
        }

        // ── Derived values ────────────────────────────────────────────────

        // BRANCH FLOAT TOTAL = TP(float) + all float EXT TP balances
        BigDecimal extTpBalForTotal = floatExts.isEmpty() ? null
                : (floatExtTpSum.compareTo(BigDecimal.ZERO) == 0 ? null : floatExtTpSum);
        BigDecimal branchFloatTotal = hasFloat ? computeBranchFloatTotal(floatTpBal, extTpBalForTotal) : null;

        // Total SA TP (main + any EXT)
        BigDecimal totalSaTp = saAgencyTpBal;
        if (!saExts.isEmpty() && saExtTpSum.compareTo(BigDecimal.ZERO) != 0) {
            totalSaTp = totalSaTp != null ? totalSaTp.add(saExtTpSum) : saExtTpSum;
        }

        // DIFFS — null treated as ZERO so diff is always computed when at least one side exists
        BigDecimal saDiff    = hasSa    ? subtract(coreSaBal,    totalSaTp)        : null;
        BigDecimal floatDiff = hasFloat ? subtract(coreFloatBal, branchFloatTotal) : null;

        // ── 1. Super-agency main row (skip if SA not configured) ──────────
        if (hasSa) {
            rowNum = writeRow(sheet, rowNum, amountStyle, textStyle, diffGreen, diffRed,
                    cfg.getSuperAgencyCode(),
                    cfg.getSuperAgencyMpesaName(),
                    saAgencyTpBal,
                    coreSaBal,
                    null, null,
                    saDiff,
                    null
            );
        }

        // ── 2. Super-agency EXT rows (skip entries without code/name) ─────
        for (BranchExtEntry saExt : saExts) {
            if (!hasValue(saExt.getExtCode()) || !hasValue(saExt.getExtMpesaName())) continue;
            BigDecimal saExtBal = getTpBalance(saExt.getExtCode(), moduleTypeId, reconDate);
            rowNum = writeRow(sheet, rowNum, amountStyle, textStyle, diffGreen, diffRed,
                    saExt.getExtCode(),
                    saExt.getExtMpesaName(),
                    saExtBal,
                    null, null, null, null, null
            );
        }

        // ── 3. Float main row (skip if float not configured) ──────────────
        if (hasFloat) {
            rowNum = writeRow(sheet, rowNum, amountStyle, textStyle, diffGreen, diffRed,
                    cfg.getFloatCode(),
                    cfg.getFloatMpesaName(),
                    floatTpBal,
                    null,
                    coreFloatBal,
                    branchFloatTotal,
                    null,
                    floatDiff
            );
        }

        // ── 4. Float EXT rows (skip entries without code/name) ────────────
        for (BranchExtEntry floatExt : floatExts) {
            if (!hasValue(floatExt.getExtCode()) || !hasValue(floatExt.getExtMpesaName())) continue;
            BigDecimal extBal = getTpBalance(floatExt.getExtCode(), moduleTypeId, reconDate);
            rowNum = writeRow(sheet, rowNum, amountStyle, textStyle, diffGreen, diffRed,
                    floatExt.getExtCode(),
                    floatExt.getExtMpesaName(),
                    extBal,
                    null, null, null, null, null
            );
        }

        // ── Accumulate into grand totals ──────────────────────────────────
        // SA main: balance column = saAgencyTpBal, saFloat column = coreSaBal
        if (hasSa) {
            totals.accumulate(saAgencyTpBal, coreSaBal, null, null, saDiff, null);
            totals.accumulateTpSa(saAgencyTpBal);
        }
        // SA EXT rows contribute to the BALANCE column and to tpSaTotal
        for (BranchExtEntry saExt : saExts) {
            if (!hasValue(saExt.getExtCode())) continue;
            BigDecimal extBal = getTpBalance(saExt.getExtCode(), moduleTypeId, reconDate);
            totals.accumulate(extBal, null, null, null, null, null);
            totals.accumulateTpSa(extBal);
        }
        // Float main: balance = floatTpBal, glFloat = coreFloatBal, floatTotal = branchFloatTotal
        if (hasFloat) {
            totals.accumulate(floatTpBal, null, coreFloatBal, branchFloatTotal, null, floatDiff);
            totals.accumulateTpFloat(floatTpBal);
        }
        // Float EXT rows contribute to the BALANCE column and to tpFloatTotal
        for (BranchExtEntry floatExt : floatExts) {
            if (!hasValue(floatExt.getExtCode())) continue;
            BigDecimal extBal = getTpBalance(floatExt.getExtCode(), moduleTypeId, reconDate);
            totals.accumulate(extBal, null, null, null, null, null);
            totals.accumulateTpFloat(extBal);
        }

        return rowNum;
    }

    /** Returns true when a string is non-null and non-blank. */
    private boolean hasValue(String s) {
        return s != null && !s.isBlank();
    }

    private int writeRow(Sheet sheet, int rowNum,
                         CellStyle amountStyle, CellStyle textStyle,
                         CellStyle diffGreen, CellStyle diffRed,
                         String storeNo, String branch,
                         BigDecimal balance,
                         BigDecimal superAgencyFloat,
                         BigDecimal glBranchFloat,
                         BigDecimal branchFloatTotal,
                         BigDecimal saAgencyDiff,
                         BigDecimal floatDiff) {

        Row row = sheet.createRow(rowNum);

        setText(row,   COL_STORE_NO,    storeNo,          textStyle);
        setText(row,   COL_BRANCH,      branch,           textStyle);
        setAmount(row, COL_BALANCE,     balance,          amountStyle);
        setAmount(row, COL_SA_FLOAT,    superAgencyFloat, amountStyle);
        setAmount(row, COL_GL_FLOAT,    glBranchFloat,    amountStyle);
        setAmount(row, COL_FLOAT_TOTAL, branchFloatTotal, amountStyle);
        setDiffAmount(row, COL_SA_DIFF,    saAgencyDiff, amountStyle, diffGreen, diffRed);
        setDiffAmount(row, COL_FLOAT_DIFF, floatDiff,    amountStyle, diffGreen, diffRed);
        setText(row,   COL_REMARKS,     null,             textStyle);

        return rowNum + 1;
    }

    // ── Special GL comparison section ──────────────────────────────────────

    /**
     * Writes the two special GL comparison pairs at the very bottom of the sheet.
     *
     * Pair 1 — H/O Main Float Account:
     *   Row A: STORE_NO=325000   BRANCH="FAMILY BANK LIMITED"         BALANCE=TP balance
     *   Row B: STORE_NO=A01040005 BRANCH="H/O Main Float Account"    GL_FLOAT=core floatBalance  FLOAT_DIFF=variance
     *
     * Pair 2 — MPesa Float For Corporates:
     *   Row A: STORE_NO=2135470  BRANCH="Family Bank Corporate Float Purchase"  BALANCE=TP balance
     *   Row B: STORE_NO=A01040040 BRANCH="MPesa Float For Corporates"  GL_FLOAT=core floatBalance  FLOAT_DIFF=variance
     */
    private int writeSpecialGlSection(Sheet sheet, int rowNum,
                                      Long moduleTypeId, Date reconDate,
                                      CellStyle amountStyle, CellStyle textStyle,
                                      CellStyle diffGreen, CellStyle diffRed) {

        // ── Pair 1: H/O Main Float ───────────────────────────────────────
        BigDecimal tpHoMain   = getTpBalance(TP_STORE_HO_MAIN, moduleTypeId, reconDate);
        BigDecimal coreHoMain = getCoreFloatBalance(CORE_NAME_HO_MAIN, moduleTypeId, reconDate);
        BigDecimal diffHoMain = subtract(coreHoMain, tpHoMain);

        // TP row
        rowNum = writeRow(sheet, rowNum, amountStyle, textStyle, diffGreen, diffRed,
                TP_STORE_HO_MAIN, TP_NAME_HO_MAIN,
                tpHoMain, null, null, null, null, null);
        // Core row
        rowNum = writeRow(sheet, rowNum, amountStyle, textStyle, diffGreen, diffRed,
                CORE_GL_HO_MAIN, CORE_NAME_HO_MAIN,
                null, null, coreHoMain, null, null, diffHoMain);

        log.info("[FloatExport] SpecialGL H/O Main: tpBal={} coreBal={} diff={}",
                tpHoMain, coreHoMain, diffHoMain);

        // Blank separator
        rowNum++;

        // ── Pair 2: MPesa Float For Corporates ───────────────────────────
        BigDecimal tpMpesaCorp   = getTpBalance(TP_STORE_MPESA_CORP, moduleTypeId, reconDate);
        BigDecimal coreMpesaCorp = getCoreFloatBalance(CORE_NAME_MPESA_CORP, moduleTypeId, reconDate);
        BigDecimal diffMpesaCorp = subtract(tpMpesaCorp, coreMpesaCorp);

        // TP row (Family Bank Corporate Float Purchase)
        rowNum = writeRow(sheet, rowNum, amountStyle, textStyle, diffGreen, diffRed,
                TP_STORE_MPESA_CORP, TP_NAME_MPESA_CORP,
                tpMpesaCorp, null, null, null, null, null);
        // Core row (MPesa Float For Corporates)
        rowNum = writeRow(sheet, rowNum, amountStyle, textStyle, diffGreen, diffRed,
                CORE_GL_MPESA_CORP, CORE_NAME_MPESA_CORP,
                null, null, coreMpesaCorp, null, null, diffMpesaCorp);

        log.info("[FloatExport] SpecialGL MPesa Corp: tpBal={} coreBal={} diff={}",
                tpMpesaCorp, coreMpesaCorp, diffMpesaCorp);

        return rowNum;
    }

    /**
     * Returns the floatBalance from the core record for a given branch name.
     * Tries exact reconDate first; falls back to most recent record.
     */
    private BigDecimal getCoreFloatBalance(String branchName, Long moduleTypeId, Date reconDate) {
        FloatCoreRecord rec = getCoreRecord(branchName, moduleTypeId, reconDate);
        return rec != null ? rec.getFloatBalance() : null;
    }

    // ── Summary block ──────────────────────────────────────────────────────

    /**
     * Writes the grand-totals row followed by the labelled summary block:
     *
     *   [grand totals row — bold grey]
     *   [blank]
     *   [blank]
     *   Total super agent float  |  Σ SA-side TP balances (main + EXTs)  |  GL Branch Float Account − BRANCH FLOAT TOTAL
     *   Total branch float       |  Σ float-side TP balances (main + EXTs)
     *   Balance as per safaricom |  Σ all TP balances                    |  SUPERAGENCY DIFF + FLOAT DIFF
     *   [blank]
     *   DIFF  |  tpSaTotal − coreSaTotal  |  (glFloat − floatTotal) − (saDiff + floatDiff)
     */
    private int writeSummaryRows(Sheet sheet, int rowNum,
                                 Totals t,
                                 CellStyle amountStyle,
                                 CellStyle textStyle,
                                 CellStyle totalsRowStyle,
                                 CellStyle diffGreen,
                                 CellStyle diffRed,
                                 CellStyle diffOrange) {

        // ── Grand totals row ─────────────────────────────────────────────
        Row totalsRow = sheet.createRow(rowNum++);
        totalsRow.setHeightInPoints(16);
        // Pre-fill every cell with the totals style so borders are consistent
        for (int c = 0; c < HEADERS.length; c++) {
            totalsRow.createCell(c).setCellStyle(totalsRowStyle);
        }
        setAmountStyled(totalsRow, COL_BALANCE,     t.balance,    totalsRowStyle);
        setAmountStyled(totalsRow, COL_SA_FLOAT,    t.saFloat,    totalsRowStyle);
        setAmountStyled(totalsRow, COL_GL_FLOAT,    t.glFloat,    totalsRowStyle);
        setAmountStyled(totalsRow, COL_FLOAT_TOTAL, t.floatTotal, totalsRowStyle);
        // Show a dash (empty cell) for diff columns when zero — mirrors template behaviour
        if (t.saDiff.compareTo(BigDecimal.ZERO) != 0) {
            setAmountStyled(totalsRow, COL_SA_DIFF, t.saDiff, totalsRowStyle);
        }
        if (t.floatDiff.compareTo(BigDecimal.ZERO) != 0) {
            setAmountStyled(totalsRow, COL_FLOAT_DIFF, t.floatDiff, totalsRowStyle);
        }

        // ── Two blank rows ───────────────────────────────────────────────
        rowNum++; // blank
        rowNum++; // blank

        // ── "Total super agent float" row ────────────────────────────────
        // COL_BALANCE  = sum of all SA-side TP balances (SA main + SA EXTs)
        // COL_GL_FLOAT = GL Branch Float Account − BRANCH FLOAT TOTAL  (t.glFloat − t.floatTotal)
        BigDecimal glMinusFloatTotal = t.glFloat.subtract(t.floatTotal);
        Row r1 = sheet.createRow(rowNum++);
        setText(r1,   COL_BRANCH,  "Total super agent float", textStyle);
        setAmount(r1, COL_BALANCE, t.tpSaTotal,               amountStyle);
        setAmount(r1, COL_GL_FLOAT, glMinusFloatTotal,         amountStyle);

        // ── "Total branch float" row ─────────────────────────────────────
        // COL_BALANCE = sum of all float-side TP balances (float main + float EXTs)
        Row r2 = sheet.createRow(rowNum++);
        setText(r2,   COL_BRANCH,  "Total  branch float", textStyle);
        setAmount(r2, COL_BALANCE, t.tpFloatTotal,        amountStyle);

        // ── "Balance as per safaricom" row ───────────────────────────────
        // COL_BALANCE  = sum of all TP (Safaricom) balances
        // COL_GL_FLOAT = SUPERAGENCY DIFF + FLOAT DIFF  (t.saDiff + t.floatDiff)
        BigDecimal totalDiffs = t.saDiff.add(t.floatDiff);
        Row r3 = sheet.createRow(rowNum++);
        setText(r3,   COL_BRANCH,  "Balance as per safaricom", textStyle);
        setAmount(r3, COL_BALANCE, t.balance,                  amountStyle);
        setAmount(r3, COL_GL_FLOAT, totalDiffs,                amountStyle);

        // ── Blank row ────────────────────────────────────────────────────
        rowNum++;

        // ── DIFF row ─────────────────────────────────────────────────────
        // diff1: core SA balance − tpSaTotal
        BigDecimal diff1 = t.saFloat.subtract(t.tpSaTotal);
        // diff2: (GL Branch Float − BRANCH FLOAT TOTAL) − (SUPERAGENCY DIFF + FLOAT DIFF)
        BigDecimal diff2 = glMinusFloatTotal.subtract(totalDiffs);

        Row diffRow = sheet.createRow(rowNum++);
        setText(diffRow, COL_BRANCH, "DIFF", textStyle);
        setDiffAmount(diffRow, COL_BALANCE,  diff1, amountStyle, diffGreen, diffOrange);
        setDiffAmount(diffRow, COL_GL_FLOAT, diff2, amountStyle, diffGreen, diffOrange);

        return rowNum;
    }

    // ── Balance lookup helpers ─────────────────────────────────────────────

    /**
     * Strips the time component from a Date so it matches DATE-typed DB columns exactly.
     */
    private Date truncateToDay(Date date) {
        if (date == null) return null;
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTime();
    }

    /**
     * Returns the closing balance for the given M-Pesa store code.
     * Tries the exact reconDate first; falls back to the most recent record in DB.
     */
    private BigDecimal getTpBalance(String storeCode, Long moduleTypeId, Date reconDate) {
        if (storeCode == null || storeCode.isBlank()) return null;

        Date dateOnly = truncateToDay(reconDate);

        return floatTpRecordRepository
                .findTopByStoreShortCodeAndModuleType_IdAndReconDateOrderByCreatedAtDesc(
                        storeCode, moduleTypeId, dateOnly)
                .map(FloatTpRecord::getBalance)
                .orElseGet(() -> floatTpRecordRepository
                        .findTopByStoreShortCodeAndModuleType_IdOrderByReconDateDescCreatedAtDesc(
                                storeCode, moduleTypeId)
                        .map(FloatTpRecord::getBalance)
                        .orElse(null));
    }

    /**
     * Returns the core record for the given branch.
     * Tries the exact reconDate first; falls back to the most recent record in DB.
     */
    private FloatCoreRecord getCoreRecord(String branchName, Long moduleTypeId, Date reconDate) {
        Date dateOnly = truncateToDay(reconDate);
        return floatCoreRecordRepository
                .findTopByBranchNameIgnoreCaseAndModuleType_IdAndReconDateOrderByCreatedAtDesc(
                        branchName, moduleTypeId, dateOnly)
                .orElseGet(() -> floatCoreRecordRepository
                        .findTopByBranchNameIgnoreCaseAndModuleType_IdOrderByReconDateDescCreatedAtDesc(
                                branchName, moduleTypeId)
                        .orElse(null));
    }

    // ── Calculation helpers ────────────────────────────────────────────────

    /**
     * BRANCH FLOAT TOTAL = TP(float) + TP(ext) when ext exists;
     *                      TP(float) alone when there is no ext code.
     * null treated as ZERO — total is always computed when at least one side has a value.
     */
    private BigDecimal computeBranchFloatTotal(BigDecimal floatTpBal, BigDecimal extTpBal) {
        if (floatTpBal == null && extTpBal == null) return null;
        BigDecimal f = floatTpBal != null ? floatTpBal : BigDecimal.ZERO;
        BigDecimal e = extTpBal   != null ? extTpBal   : BigDecimal.ZERO;
        return f.add(e);
    }

    /**
     * Returns a - b.
     * null treated as ZERO — diff is always computed when at least one side has a value.
     * Returns null only when BOTH operands are null (truly no data → blank cell).
     */
    private BigDecimal subtract(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) return null;
        BigDecimal safeA = a != null ? a : BigDecimal.ZERO;
        BigDecimal safeB = b != null ? b : BigDecimal.ZERO;
        return safeA.subtract(safeB);
    }

    // ── Cell helpers ───────────────────────────────────────────────────────

    private void setText(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        if (value != null) cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private void setAmount(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        if (value != null) cell.setCellValue(value.doubleValue());
        cell.setCellStyle(style);
    }

    /**
     * Writes a numeric cell with a pre-chosen style.
     * Zero values are written as empty (mirrors the dash shown in the template totals row).
     */
    private void setAmountStyled(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        if (value != null && value.compareTo(BigDecimal.ZERO) != 0) {
            cell.setCellValue(value.doubleValue());
        }
        cell.setCellStyle(style);
    }

    /**
     * Writes a diff value cell and colours it:
     *   null  → plain amountStyle  (no value, no colour)
     *   == 0  → diffGreen          (fully matched)
     *   != 0  → diffRed/diffOrange (variance exists)
     */
    private void setDiffAmount(Row row, int col, BigDecimal value,
                               CellStyle plain, CellStyle green, CellStyle red) {
        Cell cell = row.createCell(col);
        if (value == null) {
            cell.setCellStyle(plain);
        } else {
            cell.setCellValue(value.doubleValue());
            cell.setCellStyle(value.compareTo(BigDecimal.ZERO) == 0 ? green : red);
        }
    }

    // ── Header row ─────────────────────────────────────────────────────────

    private void writeHeaderRow(Sheet sheet, CellStyle headerStyle) {
        Row row = sheet.createRow(0);
        row.setHeightInPoints(30);
        for (int i = 0; i < HEADERS.length; i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(HEADERS[i]);
            cell.setCellStyle(headerStyle);
        }
    }

    private void autoSizeColumns(Sheet sheet) {
        for (int i = 0; i < HEADERS.length; i++) {
            sheet.autoSizeColumn(i);
            int max = 15_000;
            if (sheet.getColumnWidth(i) > max) sheet.setColumnWidth(i, max);
        }
    }

    // ── Style builders ─────────────────────────────────────────────────────

    private CellStyle buildHeaderStyle(Workbook wb) {
        CellStyle s = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        font.setColor(IndexedColors.WHITE.getIndex());
        font.setFontHeightInPoints((short) 11);
        s.setFont(font);
        s.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        s.setAlignment(HorizontalAlignment.CENTER);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        s.setWrapText(true);
        applyThinBorder(s);
        return s;
    }

    private CellStyle buildAmountStyle(Workbook wb) {
        CellStyle s = wb.createCellStyle();
        DataFormat fmt = wb.createDataFormat();
        s.setDataFormat(fmt.getFormat("#,##0.00"));
        s.setAlignment(HorizontalAlignment.RIGHT);
        applyThinBorder(s);
        return s;
    }

    private CellStyle buildTextStyle(Workbook wb) {
        CellStyle s = wb.createCellStyle();
        applyThinBorder(s);
        return s;
    }

    /**
     * Builds an amount-formatted cell style with a solid background colour.
     * Used for diff columns (green = 0, red/orange = non-zero).
     */
    private CellStyle buildDiffStyle(Workbook wb, IndexedColors colour) {
        CellStyle s = wb.createCellStyle();
        DataFormat fmt = wb.createDataFormat();
        s.setDataFormat(fmt.getFormat("#,##0.00"));
        s.setAlignment(HorizontalAlignment.RIGHT);
        s.setFillForegroundColor(colour.getIndex());
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        applyThinBorder(s);
        return s;
    }

    /**
     * Bold, right-aligned amount style with a light-grey background.
     * Used for the grand-totals row at the bottom of the data section.
     */
    private CellStyle buildTotalsRowStyle(Workbook wb) {
        CellStyle s = wb.createCellStyle();
        DataFormat fmt = wb.createDataFormat();
        s.setDataFormat(fmt.getFormat("#,##0.00"));
        s.setAlignment(HorizontalAlignment.RIGHT);
        Font font = wb.createFont();
        font.setBold(true);
        s.setFont(font);
        s.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        applyThinBorder(s);
        return s;
    }

    private void applyThinBorder(CellStyle s) {
        s.setBorderTop(BorderStyle.THIN);
        s.setBorderBottom(BorderStyle.THIN);
        s.setBorderLeft(BorderStyle.THIN);
        s.setBorderRight(BorderStyle.THIN);
    }
}