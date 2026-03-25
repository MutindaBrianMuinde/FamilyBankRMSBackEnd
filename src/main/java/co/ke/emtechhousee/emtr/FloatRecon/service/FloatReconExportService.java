package co.ke.emtechhousee.emtr.FloatRecon.service;

import co.ke.emtechhousee.emtr.FloatRecon.model.BranchConfig;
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
import java.util.Date;
import java.util.List;

/**
 * Generates the Float Reconciliation Excel export file.
 *
 * Each active BranchConfig produces up to 3 rows in the sheet:
 *   1. Super-agency code row
 *   2. Float code row  (also carries BRANCH FLOAT TOTAL and FLOAT DIFFERENCE)
 *   3. Ext code row    (only when extCode is configured on the branch)
 *
 * Balance lookup strategy (applies to both TP and Core):
 *   → Try exact reconDate first.
 *   → If nothing found, fall back to the latest available record in the DB.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class FloatReconExportService {

    private final BranchConfigRepository  branchConfigRepository;
    private final FloatTpRecordRepository floatTpRecordRepository;
    private final FloatCoreRecordRepository floatCoreRecordRepository;

    // ── Column indices ─────────────────────────────────────────────────────
    private static final int COL_STORE_NO    = 0;
    private static final int COL_BRANCH      = 1;
    private static final int COL_BALANCE     = 2;
    private static final int COL_SA_FLOAT    = 3;   // Super Agency Float Account
    private static final int COL_GL_FLOAT    = 4;   // GL Branch Float Account
    private static final int COL_FLOAT_TOTAL = 5;   // Branch Float Total
    private static final int COL_SA_DIFF     = 6;   // SuperAgency Difference (Phone – GL)
    private static final int COL_FLOAT_DIFF  = 7;   // Float Difference (Phone – GL)
    private static final int COL_REMARKS     = 8;

    private static final String[] HEADERS = {
            "STORE NO",
            "BRANCH",
            "BALANCE",
            "Super Agency Float Account",
            "GL Branch Float Account",
            "BRANCH FLOAT TOTAL",
            "SUPERAGENCY DIFFERENCE BETWEEN PHONE AND GL",
            "FLOAT DIFFERENCE BETWEEN PHONE AND GL",
            "Remarks"
    };

    // ── Public API ─────────────────────────────────────────────────────────

    /**
     * Builds and returns the Excel workbook as a byte array.
     *
     * @param moduleTypeId  the module whose branch configs drive the report
     * @param reconDate     the reconciliation date to look up balances for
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
            CellStyle headerStyle = buildHeaderStyle(wb);
            CellStyle amountStyle = buildAmountStyle(wb);
            CellStyle textStyle   = buildTextStyle(wb);

            // Header row
            writeHeaderRow(sheet, headerStyle);

            int rowNum = 1;
            for (BranchConfig cfg : configs) {
                rowNum = writeConfigRows(sheet, rowNum, cfg, moduleTypeId, reconDate,
                        amountStyle, textStyle);
            }

            autoSizeColumns(sheet);

            wb.write(out);
            log.info("[FloatExport] Export generated successfully — {} data rows written", rowNum - 1);
            return out.toByteArray();
        }
    }

    // ── Row writing ────────────────────────────────────────────────────────

    /**
     * Writes 2 or 3 rows for a single BranchConfig and returns the next free row index.
     */
    private int writeConfigRows(Sheet sheet, int rowNum, BranchConfig cfg,
                                Long moduleTypeId, Date reconDate,
                                CellStyle amountStyle, CellStyle textStyle) {

        boolean hasExt = cfg.getExtCode() != null && !cfg.getExtCode().isBlank();

        // ── Resolve TP balances from M-Pesa file records ──────────────────
        BigDecimal floatTpBal = getTpBalance(cfg.getFloatCode(), moduleTypeId, reconDate);
        BigDecimal saAgencyTpBal = getTpBalance(cfg.getSuperAgencyCode(), moduleTypeId, reconDate);
        BigDecimal extTpBal = hasExt
                ? getTpBalance(cfg.getExtCode(), moduleTypeId, reconDate)
                : null;

        // ── Resolve Core record (one per branch) ──────────────────────────
        FloatCoreRecord core = getCoreRecord(cfg.getBranchName(), moduleTypeId, reconDate);
        BigDecimal coreFloatBal = core != null ? core.getFloatBalance()       : null;
        BigDecimal coreSaBal    = core != null ? core.getSuperAgencyBalance() : null;

        // ── Derived values ─────────────────────────────────────────────────
        // BRANCH FLOAT TOTAL = TP(float) + TP(ext)  [only TP(float) when no ext]
        BigDecimal branchFloatTotal = computeBranchFloatTotal(floatTpBal, extTpBal);

        // SUPERAGENCY DIFF = TP(superAgency) – Core superAgencyBalance
        BigDecimal saDiff    = subtract(saAgencyTpBal, coreSaBal);

        // FLOAT DIFF = Branch Float Total (TP) – Core floatBalance
        BigDecimal floatDiff = subtract(branchFloatTotal, coreFloatBal);

        // ── 1. Super-agency row ────────────────────────────────────────────
        rowNum = writeRow(sheet, rowNum, amountStyle, textStyle,
                cfg.getSuperAgencyCode(),
                cfg.getSuperAgencyMpesaName(),
                saAgencyTpBal,   // BALANCE
                coreSaBal,       // Super Agency Float Account
                null,            // GL Branch Float Account  → BLANK for SA row
                null,            // Branch Float Total        → BLANK for SA row
                saDiff,          // SuperAgency Difference
                null             // Float Difference          → BLANK for SA row
        );

        // ── 2. Float code row ──────────────────────────────────────────────
        rowNum = writeRow(sheet, rowNum, amountStyle, textStyle,
                cfg.getFloatCode(),
                cfg.getFloatMpesaName(),
                floatTpBal,      // BALANCE
                null,            // Super Agency Float Account → BLANK
                coreFloatBal,    // GL Branch Float Account
                branchFloatTotal,// Branch Float Total
                null,            // SuperAgency Difference     → BLANK
                floatDiff        // Float Difference
        );

        // ── 3. Ext code row (conditional) ─────────────────────────────────
        if (hasExt) {
            rowNum = writeRow(sheet, rowNum, amountStyle, textStyle,
                    cfg.getExtCode(),
                    cfg.getExtMpesaName(),
                    extTpBal,    // BALANCE
                    null,        // Super Agency Float Account → BLANK
                    null,        // GL Branch Float Account   → BLANK
                    null,        // Branch Float Total        → BLANK
                    null,        // SuperAgency Difference    → BLANK
                    null         // Float Difference          → BLANK
            );
        }

        return rowNum;
    }

    private int writeRow(Sheet sheet, int rowNum,
                         CellStyle amountStyle, CellStyle textStyle,
                         String storeNo, String branch,
                         BigDecimal balance,
                         BigDecimal superAgencyFloat,
                         BigDecimal glBranchFloat,
                         BigDecimal branchFloatTotal,
                         BigDecimal saAgencyDiff,
                         BigDecimal floatDiff) {

        Row row = sheet.createRow(rowNum);

        setText(row, COL_STORE_NO,    storeNo,           textStyle);
        setText(row, COL_BRANCH,      branch,            textStyle);
        setAmount(row, COL_BALANCE,     balance,         amountStyle);
        setAmount(row, COL_SA_FLOAT,    superAgencyFloat, amountStyle);
        setAmount(row, COL_GL_FLOAT,    glBranchFloat,   amountStyle);
        setAmount(row, COL_FLOAT_TOTAL, branchFloatTotal, amountStyle);
        setAmount(row, COL_SA_DIFF,     saAgencyDiff,    amountStyle);
        setAmount(row, COL_FLOAT_DIFF,  floatDiff,       amountStyle);
        setText(row, COL_REMARKS,     null,              textStyle);  // always blank

        return rowNum + 1;
    }

    // ── Balance lookup helpers ─────────────────────────────────────────────

    /**
     * Returns the closing balance for the given M-Pesa store code.
     * Tries the exact reconDate first; falls back to the most recent record in DB.
     */
    private BigDecimal getTpBalance(String storeCode, Long moduleTypeId, Date reconDate) {
        if (storeCode == null || storeCode.isBlank()) return null;

        return floatTpRecordRepository
                .findTopByStoreShortCodeAndModuleType_IdAndReconDateOrderByCreatedAtDesc(
                        storeCode, moduleTypeId, reconDate)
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
        return floatCoreRecordRepository
                .findTopByBranchNameAndModuleType_IdAndReconDateOrderByCreatedAtDesc(
                        branchName, moduleTypeId, reconDate)
                .orElseGet(() -> floatCoreRecordRepository
                        .findTopByBranchNameAndModuleType_IdOrderByReconDateDescCreatedAtDesc(
                                branchName, moduleTypeId)
                        .orElse(null));
    }

    // ── Calculation helpers ────────────────────────────────────────────────

    /**
     * BRANCH FLOAT TOTAL = TP(float) + TP(ext) when ext exists;
     *                      TP(float) alone when there is no ext code.
     */
    private BigDecimal computeBranchFloatTotal(BigDecimal floatTpBal, BigDecimal extTpBal) {
        if (floatTpBal == null && extTpBal == null) return null;
        if (floatTpBal == null) return extTpBal;
        if (extTpBal   == null) return floatTpBal;
        return floatTpBal.add(extTpBal);
    }

    /**
     * Returns a - b, or null if either operand is null (blank in the report).
     */
    private BigDecimal subtract(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) return null;
        return a.subtract(b);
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
            // Cap columns at a reasonable max width (≈ 60 chars)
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

    private void applyThinBorder(CellStyle s) {
        s.setBorderTop(BorderStyle.THIN);
        s.setBorderBottom(BorderStyle.THIN);
        s.setBorderLeft(BorderStyle.THIN);
        s.setBorderRight(BorderStyle.THIN);
    }
}
