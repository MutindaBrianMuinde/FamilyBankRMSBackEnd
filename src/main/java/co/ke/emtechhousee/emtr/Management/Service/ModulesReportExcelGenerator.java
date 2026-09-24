package co.ke.emtechhousee.emtr.Management.Service;

import co.ke.emtechhousee.emtr.Management.DTO.AssigneeDTO;
import co.ke.emtechhousee.emtr.Management.DTO.ModuleInitiationStatusDTO;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
public class ModulesReportExcelGenerator {

    private static final byte[] DARK_BLUE = rgb("1F3864");
    private static final byte[] MID_BLUE = rgb("2E75B6");
    private static final byte[] LIGHT_BLUE = rgb("BDD7EE");
    private static final byte[] LIGHT_GREEN = rgb("E2F5E4");
    private static final byte[] LIGHT_RED = rgb("FAE2E2");

    private static final int N_COLS = 6;

    public byte[] generate(List<ModuleInitiationStatusDTO> initiated, List<ModuleInitiationStatusDTO> notInitiated, LocalDate reconDate) throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles s = new Styles(wb);

            buildSheet(wb, s, "Initiated", initiated, reconDate, true);
            buildSheet(wb, s, "Not Initiated", notInitiated, reconDate, false);

            wb.write(out);
            return out.toByteArray();
        }
    }

    private void buildSheet(XSSFWorkbook wb, Styles s, String sheetName, List<ModuleInitiationStatusDTO> rows, LocalDate reconDate, boolean initiatedSheet) {
        XSSFSheet ws = wb.createSheet(sheetName);
        ws.setDisplayGridlines(false);

        ws.setColumnWidth(0, 5 * 256);
        ws.setColumnWidth(1, 35 * 256);
        ws.setColumnWidth(2, 16 * 256);
        ws.setColumnWidth(3, initiatedSheet ? 18 * 256 : 13 * 256);
        ws.setColumnWidth(4, initiatedSheet ? 13 * 256 : 35 * 256);
        ws.setColumnWidth(5, 45 * 256);

        int r = 0;
        r = banner(ws, s, r,
                "MODULE INITIATION REPORT — " + sheetName.toUpperCase(),
                "Recon Date: " + reconDate.format(DateTimeFormatter.ofPattern("dd MMMM yyyy")) + "  |  " + rows.size() + " module(s)");

        r = colHdrs(ws, s, r, initiatedSheet
                ? new String[]{"#", "Module Name", "Recon Type", "Last Initiated Date", "Retry Count", "Initiated By"}
                : new String[]{"#", "Module Name", "Recon Type", "Retry Count", "Failure Reason", "Eligible To Initiate"});

        for (int i = 0; i < rows.size(); i++) {
            ModuleInitiationStatusDTO row = rows.get(i);
            XSSFRow xr = ws.createRow(r++);
            xr.setHeightInPoints(17);
            boolean alt = (i % 2 == 1);
            XSSFCellStyle plainSt = alt ? s.plainAlt(initiatedSheet) : s.plain;
            XSSFCellStyle ctrSt = alt ? s.ctrAlt(initiatedSheet) : s.ctr;

            cell(xr, 0, String.valueOf(i + 1), ctrSt);
            cell(xr, 1, row.getModuleName(), plainSt);
            cell(xr, 2, row.getReconType() != null ? row.getReconType().name() : "", plainSt);

            if (initiatedSheet) {
                cell(xr, 3, row.getLastInitiatedDate() != null ? row.getLastInitiatedDate() : "-", ctrSt);
                cell(xr, 4, row.getRetryCount() != null ? String.valueOf(row.getRetryCount()) : "-", ctrSt);
            } else {
                cell(xr, 3, row.getRetryCount() != null ? String.valueOf(row.getRetryCount()) : "-", ctrSt);
                cell(xr, 4, row.getFailureReason() != null ? row.getFailureReason() : "None", plainSt);
            }

            cell(xr, 5, formatAssignees(row.getAssignedTo()), plainSt);
        }

        if (rows.isEmpty()) {
            XSSFRow xr = ws.createRow(r++);
            merge(ws, xr, 0, N_COLS - 1, "No records", s.plain);
        }
    }

    private String formatAssignees(List<AssigneeDTO> assignees) {
        if (assignees == null || assignees.isEmpty()) {
            return "Unassigned";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < assignees.size(); i++) {
            AssigneeDTO assignee = assignees.get(i);
            if (i > 0) sb.append(", ");
            sb.append(assignee.getName());
            if (assignee.getEmail() != null && !assignee.getEmail().isBlank()) {
                sb.append(" (").append(assignee.getEmail()).append(")");
            }
        }
        return sb.toString();
    }

    private int banner(XSSFSheet ws, Styles s, int r, String title, String sub) {
        XSSFRow r1 = ws.createRow(r++);
        r1.setHeightInPoints(28);
        mkCell(r1, 0, title, s.title);
        ws.addMergedRegion(new CellRangeAddress(r - 1, r - 1, 0, N_COLS - 1));

        XSSFRow r2 = ws.createRow(r++);
        r2.setHeightInPoints(17);
        mkCell(r2, 0, sub, s.subtitle);
        ws.addMergedRegion(new CellRangeAddress(r - 1, r - 1, 0, N_COLS - 1));

        ws.createRow(r++);
        return r;
    }

    private int colHdrs(XSSFSheet ws, Styles s, int r, String[] headers) {
        XSSFRow row = ws.createRow(r++);
        row.setHeightInPoints(18);
        for (int i = 0; i < headers.length; i++) mkCell(row, i, headers[i], s.colHdr);
        return r;
    }

    private void merge(XSSFSheet ws, XSSFRow row, int c1, int c2, String text, XSSFCellStyle st) {
        mkCell(row, c1, text, st);
        if (c2 > c1) ws.addMergedRegion(new CellRangeAddress(row.getRowNum(), row.getRowNum(), c1, c2));
    }

    private void cell(XSSFRow row, int col, String val, XSSFCellStyle st) {
        XSSFCell c = row.createCell(col);
        c.setCellStyle(st);
        c.setCellValue(val != null ? val : "");
    }

    private void mkCell(XSSFRow row, int col, String text, XSSFCellStyle st) {
        XSSFCell c = row.createCell(col);
        c.setCellValue(text);
        c.setCellStyle(st);
    }

    private static class Styles {
        final XSSFCellStyle title, subtitle, colHdr;
        final XSSFCellStyle plain, ctr;
        private final XSSFCellStyle plainGreenAlt, ctrGreenAlt, plainRedAlt, ctrRedAlt;

        Styles(XSSFWorkbook wb) {
            XSSFFont a10 = f(wb, 10, false, "000000");
            XSSFFont w11b = f(wb, 11, true, "FFFFFF");
            XSSFFont a10b = f(wb, 10, true, "000000");
            XSSFFont w10 = f(wb, 10, false, "FFFFFF");

            title = st(wb, DARK_BLUE, w11b, HorizontalAlignment.CENTER);
            subtitle = st(wb, MID_BLUE, w10, HorizontalAlignment.CENTER);
            colHdr = st(wb, LIGHT_BLUE, a10b, HorizontalAlignment.CENTER);

            plain = st(wb, null, a10, HorizontalAlignment.LEFT);
            ctr = st(wb, null, a10, HorizontalAlignment.CENTER);

            plainGreenAlt = st(wb, LIGHT_GREEN, a10, HorizontalAlignment.LEFT);
            ctrGreenAlt = st(wb, LIGHT_GREEN, a10, HorizontalAlignment.CENTER);
            plainRedAlt = st(wb, LIGHT_RED, a10, HorizontalAlignment.LEFT);
            ctrRedAlt = st(wb, LIGHT_RED, a10, HorizontalAlignment.CENTER);
        }

        XSSFCellStyle plainAlt(boolean initiatedSheet) {
            return initiatedSheet ? plainGreenAlt : plainRedAlt;
        }

        XSSFCellStyle ctrAlt(boolean initiatedSheet) {
            return initiatedSheet ? ctrGreenAlt : ctrRedAlt;
        }

        private XSSFCellStyle st(XSSFWorkbook wb, byte[] bg, XSSFFont font, HorizontalAlignment align) {
            XSSFCellStyle style = wb.createCellStyle();
            if (bg != null) {
                style.setFillForegroundColor(new XSSFColor(bg, null));
                style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            }
            style.setFont(font);
            style.setAlignment(align);
            style.setVerticalAlignment(VerticalAlignment.CENTER);
            style.setWrapText(true);
            return style;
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
