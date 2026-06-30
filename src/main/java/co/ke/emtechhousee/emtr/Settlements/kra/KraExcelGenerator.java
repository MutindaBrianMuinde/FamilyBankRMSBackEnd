package co.ke.emtechhousee.emtr.Settlements.kra;

import co.ke.emtechhousee.emtr.Settlements.kra.records.KraPostingFile;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
@RequiredArgsConstructor
public class KraExcelGenerator {

    // ── Palette ───────────────────────────────────────────────────────────────
    private static final byte[] DARK_BLUE  = rgb("1F3864");
    private static final byte[] MID_BLUE   = rgb("2E75B6");
    private static final byte[] LIGHT_BLUE = rgb("BDD7EE");
    private static final byte[] ORANGE     = rgb("F4B942");
    private static final byte[] ITAX_ALT   = rgb("EBF3FA");
    private static final byte[] CUST_ALT   = rgb("E8F5E9");

    // Column indices for posting sheet (A-E)
    private static final int C_NO     = 0;  // A – serial #
    private static final int C_CODE   = 1;  // B – Tax Code
    private static final int C_NAME   = 2;  // C – Tax Obligation / Account Name
    private static final int C_CBK    = 3;  // D – CBK Account  ← added
    private static final int C_AMT    = 4;  // E – Amount
    private static final int N_COLS   = 5;

    // ── Public API ────────────────────────────────────────────────────────────

    public byte[] generate(KraPostingFile postingFile, LocalDate postingDate) throws IOException {
        List<Kra> itax = postingFile.kraPosting().stream()
                .filter(k -> "INCOME".equalsIgnoreCase(k.getKraType().toString()))
                .sorted((a, b) -> a.getTaxCode().compareTo(b.getTaxCode()))
                .toList();

        List<Kra> customs = postingFile.kraPosting().stream()
                .filter(k -> "CUSTOMS".equalsIgnoreCase(k.getKraType().toString()))
                .sorted((a, b) -> a.getTaxCode().compareTo(b.getTaxCode()))
                .toList();

        KraBalances bal = postingFile.kraBalances();

        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles s = new Styles(wb);
            buildPostingSheet(wb, s, itax, customs, bal, postingDate);
            buildSummarySheet(wb, s, itax, customs);
            wb.write(out);
            return out.toByteArray();
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    // Sheet 1 – Posting Statement
    // ════════════════════════════════════════════════════════════════════════
    private void buildPostingSheet(XSSFWorkbook wb, Styles s,
                                   List<Kra> itax, List<Kra> customs,
                                   KraBalances bal, LocalDate date) {
        XSSFSheet ws = wb.createSheet("Posting Statement");
        ws.setDisplayGridlines(false);
        ws.createFreezePane(0, 5);

        ws.setColumnWidth(C_NO,   5  * 256);
        ws.setColumnWidth(C_CODE, 11 * 256);
        ws.setColumnWidth(C_NAME, 40 * 256);
        ws.setColumnWidth(C_CBK,  16 * 256);
        ws.setColumnWidth(C_AMT,  20 * 256);

        int r = 0;
        r = banner(ws, s, r,
                "FAMILY BANK LTD — KRA PAYMENTS POSTING STATEMENT",
                "Posting Date: " + date.format(DateTimeFormatter.ofPattern("dd MMMM yyyy")));

        // ── ITAX ────────────────────────────────────────────────────────────
        r = secHdr(ws, s, r, "SECTION A: ITAX COLLECTIONS");
        r = colHdrs(ws, s, r, "#", "TAX CODE", "TAX OBLIGATION", "CBK ACCOUNT", "AMOUNT (KES)");

        int itaxFirst = r + 1;      // first data row (1-based Excel)
        for (int i = 0; i < itax.size(); i++) {
            Kra k = itax.get(i);
            XSSFRow row = ws.createRow(r++);
            row.setHeightInPoints(17);
            boolean alt = (i % 2 == 1);
            dataRow(row, i + 1, k.getTaxCode(), k.getTaxObligation(),
                    k.getCbkAccount(), k.getAmount(), alt, s.itaxAltCtr, s.itaxAlt, s.itaxAltNum, s);
        }
        int itaxLast  = r;          // exclusive (= total row index, 1-based)
        int itaxTotEx = r + 1;      // 1-based Excel row of total
        XSSFRow itaxTot = ws.createRow(r++);
        itaxTot.setHeightInPoints(18);
        merge(ws, itaxTot, C_NO, C_CBK, "TOTAL ITAX", s.totLbl);
        fml(itaxTot, C_AMT, "SUM(E" + itaxFirst + ":E" + itaxLast + ")", s.totNum);

        r++; // spacer

        // ── CUSTOMS ─────────────────────────────────────────────────────────
        r = secHdr(ws, s, r, "SECTION B: CUSTOMS / ICMS COLLECTIONS");
        r = colHdrs(ws, s, r, "#", "TAX CODE", "CBK ACCOUNT NAME", "CBK ACCOUNT", "AMOUNT (KES)");

        int custFirst = r + 1;
        for (int i = 0; i < customs.size(); i++) {
            Kra k = customs.get(i);
            XSSFRow row = ws.createRow(r++);
            row.setHeightInPoints(17);
            boolean alt = (i % 2 == 1);
            dataRow(row, i + 1, k.getTaxCode(), k.getTaxObligation(),
                    k.getCbkAccount(), k.getAmount(), alt, s.custAltCtr, s.custAlt, s.custAltNum, s);
        }
        int custLast  = r;
        int custTotEx = r + 1;
        XSSFRow custTot = ws.createRow(r++);
        custTot.setHeightInPoints(18);
        merge(ws, custTot, C_NO, C_CBK, "TOTAL CUSTOMS", s.totLbl);
        fml(custTot, C_AMT, "SUM(E" + custFirst + ":E" + custLast + ")", s.totNum);

        r += 2;

        // ── Grand Total ──────────────────────────────────────────────────────
        XSSFRow grand = ws.createRow(r++);
        grand.setHeightInPoints(22);
        merge(ws, grand, C_NO, C_CBK, "GRAND TOTAL  (ITAX + CUSTOMS)", s.grandLbl);
        fml(grand, C_AMT, "E" + itaxTotEx + "+E" + custTotEx, s.grandNum);

        // ── Balances footer ──────────────────────────────────────────────────
        if (bal != null) {
            r++;
            r = secHdr(ws, s, r, "KRA BALANCE RECONCILIATION");
            r = kvRow(ws, s, r, "Total ITAX (Revenue Collection)",  bal.getIncomeBalance());
            r = kvRow(ws, s, r, "Total Customs (Sweeping Summary)", bal.getCustomsBalance());
            r = kvRow(ws, s, r, "GL Closing Balance",               bal.getFblBalance());
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    // Sheet 2 – Summary
    // ════════════════════════════════════════════════════════════════════════
    private void buildSummarySheet(XSSFWorkbook wb, Styles s,
                                   List<Kra> itax, List<Kra> customs) {
        XSSFSheet ws = wb.createSheet("Summary");
        ws.setDisplayGridlines(false);

        ws.setColumnWidth(0, 11 * 256);
        ws.setColumnWidth(1, 40 * 256);
        ws.setColumnWidth(2, 16 * 256);
        ws.setColumnWidth(3, 20 * 256);
        ws.setColumnWidth(4, 13 * 256);

        int r = 0;
        r = banner(ws, s, r,
                "KRA COLLECTIONS — SUMMARY",
                "Amounts in KES  |  Driven dynamically from kra entity");

        // ITAX summary
        r = secHdr(ws, s, r, "ITAX");
        r = colHdrs(ws, s, r, "TAX CODE", "TAX OBLIGATION", "CBK ACCOUNT", "AMOUNT (KES)", "% OF ITAX");

        int iFirst = r + 1;
        for (int i = 0; i < itax.size(); i++) {
            Kra k = itax.get(i);
            XSSFRow row = ws.createRow(r++);
            row.setHeightInPoints(16);
            boolean alt = (i % 2 == 1);
            cell(row, 0, k.getTaxCode(),        alt ? s.itaxAltCtr : s.ctr);
            cell(row, 1, k.getTaxObligation(),  alt ? s.itaxAlt    : s.plain);
            cell(row, 2, k.getCbkAccount(),     alt ? s.itaxAltCtr : s.ctr);
            cell(row, 3, k.getAmount(),         alt ? s.itaxAltNum : s.num);
        }
        int iLast = r, iTotEx = r + 1;
        XSSFRow iTot = ws.createRow(r++);
        iTot.setHeightInPoints(18);
        merge(ws, iTot, 0, 2, "TOTAL ITAX", s.totLbl);
        fml(iTot, 3, "SUM(D" + iFirst + ":D" + iLast + ")", s.totNum);

        // back-fill %
        for (int dr = iFirst; dr <= iLast; dr++) {
            XSSFCell pc = ws.getRow(dr - 1).createCell(4);
            pc.setCellFormula("IF(D" + iTotEx + "=0,0,D" + dr + "/D" + iTotEx + ")");
            pc.setCellStyle(s.pct);
        }

        r++; // spacer

        // CUSTOMS summary
        r = secHdr(ws, s, r, "CUSTOMS / ICMS");
        r = colHdrs(ws, s, r, "TAX CODE", "CBK ACCOUNT NAME", "CBK ACCOUNT", "AMOUNT (KES)", "% OF CUSTOMS");

        int cFirst = r + 1;
        for (int i = 0; i < customs.size(); i++) {
            Kra k = customs.get(i);
            XSSFRow row = ws.createRow(r++);
            row.setHeightInPoints(16);
            boolean alt = (i % 2 == 1);
            cell(row, 0, k.getTaxCode(),        alt ? s.custAltCtr : s.ctr);
            cell(row, 1, k.getTaxObligation(),  alt ? s.custAlt    : s.plain);
            cell(row, 2, k.getCbkAccount(),     alt ? s.custAltCtr : s.ctr);
            cell(row, 3, k.getAmount(),         alt ? s.custAltNum : s.num);
        }
        int cLast = r, cTotEx = r + 1;
        XSSFRow cTot = ws.createRow(r++);
        cTot.setHeightInPoints(18);
        merge(ws, cTot, 0, 2, "TOTAL CUSTOMS", s.totLbl);
        fml(cTot, 3, "SUM(D" + cFirst + ":D" + cLast + ")", s.totNum);

        for (int dr = cFirst; dr <= cLast; dr++) {
            XSSFCell pc = ws.getRow(dr - 1).createCell(4);
            pc.setCellFormula("IF(D" + cTotEx + "=0,0,D" + dr + "/D" + cTotEx + ")");
            pc.setCellStyle(s.pct);
        }

        r += 2;

        XSSFRow grand = ws.createRow(r);
        grand.setHeightInPoints(22);
        merge(ws, grand, 0, 2, "GRAND TOTAL", s.grandLbl);
        fml(grand, 3, "D" + iTotEx + "+D" + cTotEx, s.grandNum);
    }

    // ════════════════════════════════════════════════════════════════════════
    // Layout helpers
    // ════════════════════════════════════════════════════════════════════════
    private int banner(XSSFSheet ws, Styles s, int r, String title, String sub) {
        XSSFRow r1 = ws.createRow(r++); r1.setHeightInPoints(28);
        mkCell(r1, 0, title, s.title);
        ws.addMergedRegion(new CellRangeAddress(r - 1, r - 1, 0, N_COLS - 1));

        XSSFRow r2 = ws.createRow(r++); r2.setHeightInPoints(17);
        mkCell(r2, 0, sub, s.subtitle);
        ws.addMergedRegion(new CellRangeAddress(r - 1, r - 1, 0, N_COLS - 1));

        ws.createRow(r++); // spacer
        return r;
    }

    private int secHdr(XSSFSheet ws, Styles s, int r, String text) {
        XSSFRow row = ws.createRow(r++); row.setHeightInPoints(20);
        mkCell(row, 0, text, s.secHdr);
        ws.addMergedRegion(new CellRangeAddress(r - 1, r - 1, 0, N_COLS - 1));
        return r;
    }

    private int colHdrs(XSSFSheet ws, Styles s, int r, String... hdrs) {
        XSSFRow row = ws.createRow(r++); row.setHeightInPoints(18);
        for (int i = 0; i < hdrs.length; i++) mkCell(row, i, hdrs[i], s.colHdr);
        return r;
    }

    private void dataRow(XSSFRow row, int no, String code, String name, String cbk,
                         BigDecimal amt, boolean alt,
                         XSSFCellStyle ctrSt, XSSFCellStyle txtSt, XSSFCellStyle numSt, Styles s) {
        cell(row, C_NO,   no,   alt ? ctrSt : s.ctr);
        cell(row, C_CODE, code, alt ? ctrSt : s.ctr);
        cell(row, C_NAME, name, alt ? txtSt : s.plain);
        cell(row, C_CBK,  cbk,  alt ? ctrSt : s.ctr);
        cell(row, C_AMT,  amt,  alt ? numSt : s.num);
    }

    private int kvRow(XSSFSheet ws, Styles s, int r, String label, BigDecimal val) {
        XSSFRow row = ws.createRow(r++); row.setHeightInPoints(17);
        mkCell(row, 0, label, s.plain);
        ws.addMergedRegion(new CellRangeAddress(r - 1, r - 1, 0, C_CBK));
        if (val != null) { XSSFCell vc = row.createCell(C_AMT); vc.setCellValue(val.doubleValue()); vc.setCellStyle(s.num); }
        return r;
    }

    private void merge(XSSFSheet ws, XSSFRow row, int c1, int c2, String text, XSSFCellStyle st) {
        mkCell(row, c1, text, st);
        if (c2 > c1) ws.addMergedRegion(new CellRangeAddress(row.getRowNum(), row.getRowNum(), c1, c2));
    }

    private void cell(XSSFRow row, int col, Object val, XSSFCellStyle st) {
        XSSFCell c = row.createCell(col); c.setCellStyle(st);
        if (val instanceof BigDecimal bd) c.setCellValue(bd.doubleValue());
        else if (val instanceof Number n) c.setCellValue(n.doubleValue());
        else if (val != null)             c.setCellValue(val.toString());
    }

    private void mkCell(XSSFRow row, int col, String text, XSSFCellStyle st) {
        XSSFCell c = row.createCell(col); c.setCellValue(text); c.setCellStyle(st);
    }

    private void fml(XSSFRow row, int col, String formula, XSSFCellStyle st) {
        XSSFCell c = row.createCell(col); c.setCellFormula(formula); c.setCellStyle(st);
    }

    // ════════════════════════════════════════════════════════════════════════
    // Styles — one instance per workbook
    // ════════════════════════════════════════════════════════════════════════
    private static class Styles {
        final XSSFCellStyle title, subtitle, secHdr, colHdr;
        final XSSFCellStyle plain, ctr, num, pct;
        final XSSFCellStyle itaxAlt, itaxAltCtr, itaxAltNum;
        final XSSFCellStyle custAlt, custAltCtr, custAltNum;
        final XSSFCellStyle totLbl, totNum, grandLbl, grandNum;

        Styles(XSSFWorkbook wb) {
            XSSFFont a10  = f(wb, 10, false, "000000");
            XSSFFont a10b = f(wb, 10, true,  "000000");
            XSSFFont w10  = f(wb, 10, false, "FFFFFF");
            XSSFFont w11b = f(wb, 11, true,  "FFFFFF");
            XSSFFont w13b = f(wb, 13, true,  "FFFFFF");

            title    = st(wb, DARK_BLUE,  w13b, HorizontalAlignment.CENTER, null);
            subtitle = st(wb, MID_BLUE,   w10,  HorizontalAlignment.CENTER, null);
            secHdr   = st(wb, MID_BLUE,   w11b, HorizontalAlignment.CENTER, null);
            colHdr   = st(wb, LIGHT_BLUE, a10b, HorizontalAlignment.CENTER, null);

            plain = st(wb, null, a10, HorizontalAlignment.LEFT,   null);
            ctr   = st(wb, null, a10, HorizontalAlignment.CENTER, null);
            num   = st(wb, null, a10, HorizontalAlignment.RIGHT,  "#,##0.00");
            pct   = st(wb, null, a10, HorizontalAlignment.RIGHT,  "0.00%");

            itaxAlt    = st(wb, ITAX_ALT, a10, HorizontalAlignment.LEFT,   null);
            itaxAltCtr = st(wb, ITAX_ALT, a10, HorizontalAlignment.CENTER, null);
            itaxAltNum = st(wb, ITAX_ALT, a10, HorizontalAlignment.RIGHT,  "#,##0.00");

            custAlt    = st(wb, CUST_ALT, a10, HorizontalAlignment.LEFT,   null);
            custAltCtr = st(wb, CUST_ALT, a10, HorizontalAlignment.CENTER, null);
            custAltNum = st(wb, CUST_ALT, a10, HorizontalAlignment.RIGHT,  "#,##0.00");

            totLbl  = st(wb, ORANGE,     a10b, HorizontalAlignment.RIGHT, null);
            totNum  = st(wb, ORANGE,     a10b, HorizontalAlignment.RIGHT, "#,##0.00");
            grandLbl= st(wb, DARK_BLUE,  w11b, HorizontalAlignment.RIGHT, null);
            grandNum= st(wb, DARK_BLUE,  w11b, HorizontalAlignment.RIGHT, "#,##0.00");
        }

        private XSSFCellStyle st(XSSFWorkbook wb, byte[] bg, XSSFFont font,
                                 HorizontalAlignment align, String fmt) {
            XSSFCellStyle s = wb.createCellStyle();
            if (bg != null) { s.setFillForegroundColor(new XSSFColor(bg, null)); s.setFillPattern(FillPatternType.SOLID_FOREGROUND); }
            s.setFont(font);
            s.setAlignment(align);
            s.setVerticalAlignment(VerticalAlignment.CENTER);
            if (fmt != null) s.setDataFormat(wb.createDataFormat().getFormat(fmt));
            return s;
        }

        private XSSFFont f(XSSFWorkbook wb, int size, boolean bold, String hex) {
            XSSFFont font = wb.createFont();
            font.setFontName("Arial");
            font.setFontHeightInPoints((short) size);
            font.setBold(bold);
            font.setColor(new XSSFColor(rgb(hex), null));
            return font;
        }
    }

    private static byte[] rgb(String hex) {
        return new byte[]{
                (byte) Integer.parseInt(hex.substring(0, 2), 16),
                (byte) Integer.parseInt(hex.substring(2, 4), 16),
                (byte) Integer.parseInt(hex.substring(4, 6), 16)
        };
    }
}
