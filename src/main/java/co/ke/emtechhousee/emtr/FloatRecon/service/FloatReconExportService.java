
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
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

/**
 * Generates the Float Reconciliation Excel export file.
 *
 * NEW STRUCTURE (2024):
 * - ONE row per branch showing consolidated values
 * - M-Pesa balances are summed (main + all EXT stores)
 * - Core balances come directly from the consolidated CSV files
 * - Variances are pre-calculated during reconciliation
 *
 * Columns:
 *   Branch Code | Branch Name | M-Pesa Float | Core Float | Float Variance | M-Pesa SA | Core SA | SA Variance
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class FloatReconExportService {

    private final BranchConfigRepository    branchConfigRepository;
    private final FloatTpRecordRepository   floatTpRecordRepository;
    private final FloatCoreRecordRepository floatCoreRecordRepository;

    // ── Column indices (NEW consolidated structure) ────────────────────────
    private static final int COL_BRANCH_CODE     = 0;
    private static final int COL_BRANCH_NAME     = 1;
    private static final int COL_MPESA_FLOAT     = 2;   // Sum of all M-Pesa float stores
    private static final int COL_CORE_FLOAT      = 3;   // Core float balance from CSV
    private static final int COL_FLOAT_VARIANCE  = 4;   // Core + M-Pesa Float
    private static final int COL_MPESA_SA        = 5;   // Sum of all M-Pesa SA stores
    private static final int COL_CORE_SA         = 6;   // Core SA balance from CSV
    private static final int COL_SA_VARIANCE     = 7;   // Core + M-Pesa SA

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
            "Branch Code",
            "Branch Name",
            "M-Pesa Float Total",
            "Core Float Balance",
            "Float Variance",
            "M-Pesa Super Agency Total",
            "Core Super Agency Balance",
            "Super Agency Variance"
    };

    // ── Totals accumulator ─────────────────────────────────────────────────

    /**
     * Mutable accumulator for grand-total cells written in the summary block.
     * Collected across all BranchConfig rows during export generation.
     */
    private static class Totals {
        BigDecimal mpesaFloatTotal = BigDecimal.ZERO;   // Sum of all M-Pesa float stores
        BigDecimal coreFloatTotal  = BigDecimal.ZERO;   // Sum of all core float balances
        BigDecimal floatVariance   = BigDecimal.ZERO;   // Sum of float variances
        BigDecimal mpesaSaTotal    = BigDecimal.ZERO;   // Sum of all M-Pesa SA stores
        BigDecimal coreSaTotal     = BigDecimal.ZERO;   // Sum of all core SA balances
        BigDecimal saVariance      = BigDecimal.ZERO;   // Sum of SA variances

        void accumulate(BigDecimal mpFloat, BigDecimal coreFloat, BigDecimal floatVar,
                        BigDecimal mpSa, BigDecimal coreSa, BigDecimal saVar) {
            if (mpFloat   != null) mpesaFloatTotal = mpesaFloatTotal.add(mpFloat);
            if (coreFloat != null) coreFloatTotal  = coreFloatTotal.add(coreFloat);
            if (floatVar  != null) floatVariance   = floatVariance.add(floatVar);
            if (mpSa      != null) mpesaSaTotal    = mpesaSaTotal.add(mpSa);
            if (coreSa    != null) coreSaTotal     = coreSaTotal.add(coreSa);
            if (saVar     != null) saVariance      = saVariance.add(saVar);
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
            // COMMENTED OUT - hiding special GL accounts from report
            // rowNum++;  // blank separator
            // rowNum = writeSpecialGlSection(sheet, rowNum, moduleTypeId, reconDate,
            //         amountStyle, textStyle, diffGreen, diffRed);

            autoSizeColumns(sheet);

            wb.write(out);
            log.info("[FloatExport] Export generated successfully — {} data rows written", rowNum - 1);
            return out.toByteArray();
        }
    }

    // ── Row writing ────────────────────────────────────────────────────────

    /**
     * NEW STRUCTURE (2024):
     * - ONE row per branch with consolidated values
     * - M-Pesa balances summed from main + all EXT stores
     * - Core balances from FloatCoreRecord (already consolidated in CSV files)
     * - Variances pre-calculated during reconciliation
     */
    private int writeConfigRows(Sheet sheet, int rowNum, BranchConfig cfg,
                                Long moduleTypeId, Date reconDate,
                                CellStyle amountStyle, CellStyle textStyle,
                                CellStyle diffGreen, CellStyle diffRed,
                                Totals totals) {

        // Skip branches with no configuration
        boolean hasFloat = hasValue(cfg.getFloatCode());
        boolean hasSa = hasValue(cfg.getSuperAgencyCode());
        
        if (!hasFloat && !hasSa) {
            return rowNum; // No M-Pesa codes configured, skip this branch
        }

        List<BranchExtEntry> floatExts = cfg.getFloatExtEntries() != null ? new ArrayList<>(cfg.getFloatExtEntries()) : List.of();
        List<BranchExtEntry> saExts = cfg.getSuperAgencyExtEntries() != null ? new ArrayList<>(cfg.getSuperAgencyExtEntries()) : List.of();

        // ── Sum M-Pesa Float balances (main + all EXT) ────────────────────
        BigDecimal mpesaFloatTotal = BigDecimal.ZERO;
        if (hasFloat) {
            BigDecimal mainFloat = getTpBalance(cfg.getFloatCode(), moduleTypeId, reconDate);
            if (mainFloat != null) mpesaFloatTotal = mpesaFloatTotal.add(mainFloat);
            
            for (BranchExtEntry ext : floatExts) {
                if (hasValue(ext.getExtCode())) {
                    BigDecimal extBal = getTpBalance(ext.getExtCode(), moduleTypeId, reconDate);
                    if (extBal != null) mpesaFloatTotal = mpesaFloatTotal.add(extBal);
                }
            }
        }

        // ── Sum M-Pesa Super Agency balances (main + all EXT) ─────────────
        BigDecimal mpesaSaTotal = BigDecimal.ZERO;
        if (hasSa) {
            BigDecimal mainSa = getTpBalance(cfg.getSuperAgencyCode(), moduleTypeId, reconDate);
            if (mainSa != null) mpesaSaTotal = mpesaSaTotal.add(mainSa);
            
            for (BranchExtEntry ext : saExts) {
                if (hasValue(ext.getExtCode())) {
                    BigDecimal extBal = getTpBalance(ext.getExtCode(), moduleTypeId, reconDate);
                    if (extBal != null) mpesaSaTotal = mpesaSaTotal.add(extBal);
                }
            }
        }

        // ── Get Core record (consolidated values from CSV files) ──────────
        FloatCoreRecord core = getCoreRecordByBranchCode(cfg.getBranchCode(), moduleTypeId, reconDate);

        BigDecimal coreFloatBal = null;
        BigDecimal coreSaBal = null;
        BigDecimal floatVariance = null;
        BigDecimal saVariance = null;

        if (core != null) {
            coreFloatBal = core.getFloatBalance();
            coreSaBal = core.getSuperAgencyBalance();
            floatVariance = core.getFloatVariance();
            saVariance = core.getSuperAgencyVariance();
        }

        // ── Write single consolidated row for this branch ─────────────────
        Row row = sheet.createRow(rowNum);

        // Branch Code
        Cell codeCell = row.createCell(COL_BRANCH_CODE);
        if (cfg.getBranchCode() != null) {
            codeCell.setCellValue(cfg.getBranchCode());
        }
        codeCell.setCellStyle(textStyle);

        // Branch Name
        setText(row, COL_BRANCH_NAME, cfg.getBranchName(), textStyle);

        // M-Pesa Float Total
        setAmount(row, COL_MPESA_FLOAT, mpesaFloatTotal.compareTo(BigDecimal.ZERO) != 0 ? mpesaFloatTotal : null, amountStyle);

        // Core Float Balance
        setAmount(row, COL_CORE_FLOAT, coreFloatBal, amountStyle);

        // Float Variance (green if 0, red if not)
        setDiffAmount(row, COL_FLOAT_VARIANCE, floatVariance, amountStyle, diffGreen, diffRed);

        // M-Pesa SA Total
        setAmount(row, COL_MPESA_SA, mpesaSaTotal.compareTo(BigDecimal.ZERO) != 0 ? mpesaSaTotal : null, amountStyle);

        // Core SA Balance
        setAmount(row, COL_CORE_SA, coreSaBal, amountStyle);

        // SA Variance (green if 0, red if not)
        setDiffAmount(row, COL_SA_VARIANCE, saVariance, amountStyle, diffGreen, diffRed);

        // ── Accumulate totals ─────────────────────────────────────────────
        totals.accumulate(
            mpesaFloatTotal.compareTo(BigDecimal.ZERO) != 0 ? mpesaFloatTotal : null,
            coreFloatBal,
            floatVariance,
            mpesaSaTotal.compareTo(BigDecimal.ZERO) != 0 ? mpesaSaTotal : null,
            coreSaBal,
            saVariance
        );

        return rowNum + 1;
    }

    /** Returns true when a string is non-null and non-blank. */
    private boolean hasValue(String s) {
        return s != null && !s.isBlank();
    }

    // ── Special GL comparison section ──────────────────────────────────────

    /**
     * Writes the two special GL comparison pairs at the very bottom of the sheet.
     * These are special accounts not tied to a branch but need to be reconciled.
     */
    private int writeSpecialGlSection(Sheet sheet, int rowNum,
                                      Long moduleTypeId, Date reconDate,
                                      CellStyle amountStyle, CellStyle textStyle,
                                      CellStyle diffGreen, CellStyle diffRed) {

        // Header for special section
        Row headerRow = sheet.createRow(rowNum++);
        setText(headerRow, COL_BRANCH_NAME, "=== SPECIAL GL ACCOUNTS ===", textStyle);
        rowNum++; // blank

        // ── Pair 1: H/O Main Float ───────────────────────────────────────
        BigDecimal tpHoMain   = getTpBalance(TP_STORE_HO_MAIN, moduleTypeId, reconDate);
        BigDecimal coreHoMain = getCoreFloatBalance(CORE_NAME_HO_MAIN, moduleTypeId, reconDate);
        BigDecimal diffHoMain = addForVariance(coreHoMain, tpHoMain);

        Row hoRow = sheet.createRow(rowNum++);
        setText(hoRow, COL_BRANCH_CODE, TP_STORE_HO_MAIN, textStyle);
        setText(hoRow, COL_BRANCH_NAME, CORE_NAME_HO_MAIN, textStyle);
        setAmount(hoRow, COL_MPESA_FLOAT, tpHoMain, amountStyle);
        setAmount(hoRow, COL_CORE_FLOAT, coreHoMain, amountStyle);
        setDiffAmount(hoRow, COL_FLOAT_VARIANCE, diffHoMain, amountStyle, diffGreen, diffRed);

        log.info("[FloatExport] SpecialGL H/O Main: tpBal={} coreBal={} diff={}",
                tpHoMain, coreHoMain, diffHoMain);

        // ── Pair 2: MPesa Float For Corporates ───────────────────────────
        BigDecimal tpMpesaCorp   = getTpBalance(TP_STORE_MPESA_CORP, moduleTypeId, reconDate);
        BigDecimal coreMpesaCorp = getCoreFloatBalance(CORE_NAME_MPESA_CORP, moduleTypeId, reconDate);
        BigDecimal diffMpesaCorp = addForVariance(coreMpesaCorp, tpMpesaCorp);

        Row corpRow = sheet.createRow(rowNum++);
        setText(corpRow, COL_BRANCH_CODE, TP_STORE_MPESA_CORP, textStyle);
        setText(corpRow, COL_BRANCH_NAME, CORE_NAME_MPESA_CORP, textStyle);
        setAmount(corpRow, COL_MPESA_FLOAT, tpMpesaCorp, amountStyle);
        setAmount(corpRow, COL_CORE_FLOAT, coreMpesaCorp, amountStyle);
        setDiffAmount(corpRow, COL_FLOAT_VARIANCE, diffMpesaCorp, amountStyle, diffGreen, diffRed);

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
     * Writes the summary section with a clean professional layout.
     * Uses consistent table format with colored variance cells.
     */
    private int writeSummaryRows(Sheet sheet, int rowNum,
                                 Totals t,
                                 CellStyle amountStyle,
                                 CellStyle textStyle,
                                 CellStyle totalsRowStyle,
                                 CellStyle diffGreen,
                                 CellStyle diffRed,
                                 CellStyle diffOrange) {

        // ── Grand totals row (bold, grey background) ─────────────────────
        Row totalsRow = sheet.createRow(rowNum++);
        totalsRow.setHeightInPoints(18);
        
        for (int c = 0; c < HEADERS.length; c++) {
            totalsRow.createCell(c).setCellStyle(totalsRowStyle);
        }
        
        Cell labelCell = totalsRow.getCell(COL_BRANCH_NAME);
        labelCell.setCellValue("GRAND TOTALS");
        labelCell.setCellStyle(totalsRowStyle);

        setAmountStyled(totalsRow, COL_MPESA_FLOAT, t.mpesaFloatTotal, totalsRowStyle);
        setAmountStyled(totalsRow, COL_CORE_FLOAT, t.coreFloatTotal, totalsRowStyle);
        setDiffAmount(totalsRow, COL_FLOAT_VARIANCE, t.floatVariance, totalsRowStyle, diffGreen, diffRed);
        setAmountStyled(totalsRow, COL_MPESA_SA, t.mpesaSaTotal, totalsRowStyle);
        setAmountStyled(totalsRow, COL_CORE_SA, t.coreSaTotal, totalsRowStyle);
        setDiffAmount(totalsRow, COL_SA_VARIANCE, t.saVariance, totalsRowStyle, diffGreen, diffRed);

        // ── Blank separator ──────────────────────────────────────────────
        rowNum++;
        rowNum++;

        // Create a clean style without borders for summary section
        Workbook wb = sheet.getWorkbook();
        CellStyle summaryLabelStyle = buildSummaryLabelStyle(wb);
        CellStyle summaryAmountStyle = buildSummaryAmountStyle(wb);

        // ── FLOAT SUMMARY SECTION ────────────────────────────────────────
        Row floatHeader = sheet.createRow(rowNum++);
        Cell floatTitleCell = floatHeader.createCell(COL_BRANCH_NAME);
        floatTitleCell.setCellValue("FLOAT RECONCILIATION SUMMARY");
        floatTitleCell.setCellStyle(summaryLabelStyle);

        Row r1 = sheet.createRow(rowNum++);
        setText(r1, COL_BRANCH_NAME, "    M-Pesa Float Total", summaryLabelStyle);
        setAmount(r1, COL_MPESA_FLOAT, t.mpesaFloatTotal, summaryAmountStyle);

        Row r2 = sheet.createRow(rowNum++);
        setText(r2, COL_BRANCH_NAME, "    Core Float Balance", summaryLabelStyle);
        setAmount(r2, COL_CORE_FLOAT, t.coreFloatTotal, summaryAmountStyle);

        Row r3 = sheet.createRow(rowNum++);
        setText(r3, COL_BRANCH_NAME, "    Float Variance (Core + M-Pesa)", summaryLabelStyle);
        setDiffAmount(r3, COL_FLOAT_VARIANCE, t.floatVariance, summaryAmountStyle, diffGreen, diffRed);

        // ── Blank separator ──────────────────────────────────────────────
        rowNum++;

        // ── SUPER AGENCY SUMMARY SECTION ─────────────────────────────────
        Row saHeader = sheet.createRow(rowNum++);
        Cell saTitleCell = saHeader.createCell(COL_BRANCH_NAME);
        saTitleCell.setCellValue("SUPER AGENCY RECONCILIATION SUMMARY");
        saTitleCell.setCellStyle(summaryLabelStyle);

        Row r4 = sheet.createRow(rowNum++);
        setText(r4, COL_BRANCH_NAME, "    M-Pesa Super Agency Total", summaryLabelStyle);
        setAmount(r4, COL_MPESA_SA, t.mpesaSaTotal, summaryAmountStyle);

        Row r5 = sheet.createRow(rowNum++);
        setText(r5, COL_BRANCH_NAME, "    Core Super Agency Balance", summaryLabelStyle);
        setAmount(r5, COL_CORE_SA, t.coreSaTotal, summaryAmountStyle);

        Row r6 = sheet.createRow(rowNum++);
        setText(r6, COL_BRANCH_NAME, "    Super Agency Variance (Core + M-Pesa)", summaryLabelStyle);
        setDiffAmount(r6, COL_SA_VARIANCE, t.saVariance, summaryAmountStyle, diffGreen, diffRed);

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

    /**
     * Returns the core record for the given branch code (NEW).
     * This is the primary lookup method for the new CSV file structure.
     * Tries the exact reconDate first; falls back to the most recent record in DB.
     */
    private FloatCoreRecord getCoreRecordByBranchCode(Integer branchCode, Long moduleTypeId, Date reconDate) {
        if (branchCode == null) return null;
        Date dateOnly = truncateToDay(reconDate);
        return floatCoreRecordRepository
                .findTopByBranchCodeAndModuleType_IdAndReconDateOrderByCreatedAtDesc(
                        branchCode, moduleTypeId, dateOnly)
                .orElseGet(() -> floatCoreRecordRepository
                        .findTopByBranchCodeAndModuleType_IdOrderByReconDateDescCreatedAtDesc(
                                branchCode, moduleTypeId)
                        .orElse(null));
    }

    // ── Calculation helpers ────────────────────────────────────────────────

    /**
     * Returns a + b (for variance calculation where core is liability/negative).
     * null treated as ZERO — result is always computed when at least one side has a value.
     * Returns null only when BOTH operands are null (truly no data → blank cell).
     */
    private BigDecimal addForVariance(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) return null;
        BigDecimal safeA = a != null ? a : BigDecimal.ZERO;
        BigDecimal safeB = b != null ? b : BigDecimal.ZERO;
        return safeA.add(safeB);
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
        font.setFontHeightInPoints((short) 11);
        s.setFont(font);
        s.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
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

    /**
     * Label style for summary section - no borders, clean look.
     */
    private CellStyle buildSummaryLabelStyle(Workbook wb) {
        CellStyle s = wb.createCellStyle();
        s.setAlignment(HorizontalAlignment.LEFT);
        // No borders for clean summary look
        return s;
    }

    /**
     * Amount style for summary section - no borders, clean look.
     */
    private CellStyle buildSummaryAmountStyle(Workbook wb) {
        CellStyle s = wb.createCellStyle();
        DataFormat fmt = wb.createDataFormat();
        s.setDataFormat(fmt.getFormat("#,##0.00"));
        s.setAlignment(HorizontalAlignment.RIGHT);
        // No borders for clean summary look
        return s;
    }
}