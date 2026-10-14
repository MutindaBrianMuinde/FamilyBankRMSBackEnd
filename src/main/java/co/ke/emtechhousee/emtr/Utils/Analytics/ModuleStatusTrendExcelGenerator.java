package co.ke.emtechhousee.emtr.Utils.Analytics;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Component
public class ModuleStatusTrendExcelGenerator {

    private static final byte[] DARK_BLUE = rgb("1F3864");
    private static final byte[] MID_BLUE = rgb("2E75B6");
    private static final byte[] LIGHT_BLUE = rgb("BDD7EE");

    @SuppressWarnings("unchecked")
    public byte[] generate(String moduleName, int days, LocalDate anchorDate, List<Map<String, Object>> trend) throws IOException {
        List<String> statuses = distinctStatuses(trend);
        int nCols = statuses.size() + 1;

        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles s = new Styles(wb);
            XSSFSheet ws = wb.createSheet("Status Trend");
            ws.setDisplayGridlines(false);

            ws.setColumnWidth(0, 14 * 256);
            for (int i = 1; i < nCols; i++) ws.setColumnWidth(i, 16 * 256);

            int r = 0;

            XSSFRow r1 = ws.createRow(r++);
            r1.setHeightInPoints(24);
            mkCell(r1, 0, "MODULE STATUS TREND REPORT", s.title);
            ws.addMergedRegion(new CellRangeAddress(r - 1, r - 1, 0, nCols - 1));

            XSSFRow r2 = ws.createRow(r++);
            r2.setHeightInPoints(17);
            mkCell(r2, 0, "Module: " + moduleName + "  |  " + days + " day(s) ending "
                    + anchorDate.format(DateTimeFormatter.ofPattern("dd MMMM yyyy")), s.subtitle);
            ws.addMergedRegion(new CellRangeAddress(r - 1, r - 1, 0, nCols - 1));

            ws.createRow(r++);

            XSSFRow headerRow = ws.createRow(r++);
            headerRow.setHeightInPoints(18);
            mkCell(headerRow, 0, "Date", s.colHdr);
            for (int i = 0; i < statuses.size(); i++) {
                mkCell(headerRow, i + 1, statuses.get(i), s.colHdr);
            }

            for (int d = 0; d < trend.size(); d++) {
                Map<String, Object> day = trend.get(d);
                Map<String, Object> analyticsSummary = (Map<String, Object>) day.getOrDefault("analyticsSummary", Map.of());
                boolean alt = d % 2 == 1;

                XSSFRow row = ws.createRow(r++);
                row.setHeightInPoints(16);
                mkCell(row, 0, String.valueOf(day.get("date")), alt ? s.ctrAlt : s.ctr);
                for (int i = 0; i < statuses.size(); i++) {
                    mkNumCell(row, i + 1, extractCount(analyticsSummary, statuses.get(i)), alt ? s.numAlt : s.num);
                }
            }

            wb.write(out);
            return out.toByteArray();
        }
    }

    @SuppressWarnings("unchecked")
    private List<String> distinctStatuses(List<Map<String, Object>> trend) {
        TreeSet<String> statuses = new TreeSet<>();
        for (Map<String, Object> day : trend) {
            Map<String, Object> analyticsSummary = (Map<String, Object>) day.getOrDefault("analyticsSummary", Map.of());
            statuses.addAll(analyticsSummary.keySet());
        }
        return statuses.isEmpty() ? List.of("No Data") : new ArrayList<>(statuses);
    }

    private long extractCount(Map<String, Object> analyticsSummary, String status) {
        Object entry = analyticsSummary.get(status);
        if (entry instanceof Map<?, ?> map) {
            Object count = map.get("count");
            if (count instanceof Number number) return number.longValue();
        }
        return 0L;
    }

    private void mkCell(XSSFRow row, int col, String text, XSSFCellStyle st) {
        XSSFCell c = row.createCell(col);
        c.setCellValue(text);
        c.setCellStyle(st);
    }

    private void mkNumCell(XSSFRow row, int col, long value, XSSFCellStyle st) {
        XSSFCell c = row.createCell(col);
        c.setCellValue(value);
        c.setCellStyle(st);
    }

    private static class Styles {
        final XSSFCellStyle title, subtitle, colHdr, ctr, ctrAlt, num, numAlt;

        Styles(XSSFWorkbook wb) {
            XSSFFont w13b = f(wb, 13, true, "FFFFFF");
            XSSFFont w10 = f(wb, 10, false, "FFFFFF");
            XSSFFont a10b = f(wb, 10, true, "000000");
            XSSFFont a10 = f(wb, 10, false, "000000");

            title = st(wb, DARK_BLUE, w13b, HorizontalAlignment.CENTER);
            subtitle = st(wb, MID_BLUE, w10, HorizontalAlignment.CENTER);
            colHdr = st(wb, LIGHT_BLUE, a10b, HorizontalAlignment.CENTER);
            ctr = st(wb, null, a10, HorizontalAlignment.CENTER);
            ctrAlt = st(wb, rgb("EBF3FA"), a10, HorizontalAlignment.CENTER);
            num = st(wb, null, a10, HorizontalAlignment.CENTER);
            numAlt = st(wb, rgb("EBF3FA"), a10, HorizontalAlignment.CENTER);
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
