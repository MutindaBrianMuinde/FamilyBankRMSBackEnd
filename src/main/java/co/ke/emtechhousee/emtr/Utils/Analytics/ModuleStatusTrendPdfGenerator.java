package co.ke.emtechhousee.emtr.Utils.Analytics;

import com.itextpdf.text.*;
import com.itextpdf.text.pdf.*;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

@Component
public class ModuleStatusTrendPdfGenerator {

    private static final BaseColor DARK_BLUE = new BaseColor(31, 56, 100);
    private static final BaseColor MID_BLUE = new BaseColor(46, 117, 182);
    private static final BaseColor LIGHT_BLUE = new BaseColor(189, 215, 238);
    private static final BaseColor WHITE = BaseColor.WHITE;

    @SuppressWarnings("unchecked")
    public byte[] generate(String moduleName, int days, LocalDate anchorDate, List<Map<String, Object>> trend) throws Exception {
        List<String> statuses = distinctStatuses(trend);

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4.rotate(), 36, 36, 50, 50);
            PdfWriter.getInstance(document, out);
            document.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, DARK_BLUE);
            Font subFont = FontFactory.getFont(FontFactory.HELVETICA, 11, MID_BLUE);
            Font headerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, WHITE);
            Font normalFont = FontFactory.getFont(FontFactory.HELVETICA, 9);

            Paragraph title = new Paragraph("MODULE STATUS TREND REPORT", titleFont);
            title.setAlignment(Element.ALIGN_CENTER);
            document.add(title);

            String sub = "Module: " + moduleName + "  |  " + days + " day(s) ending "
                    + anchorDate.format(DateTimeFormatter.ofPattern("dd MMMM yyyy"));
            Paragraph subPara = new Paragraph(sub, subFont);
            subPara.setAlignment(Element.ALIGN_CENTER);
            document.add(subPara);
            document.add(new Paragraph("\n"));

            float[] widths = new float[statuses.size() + 1];
            widths[0] = 14f;
            for (int i = 1; i < widths.length; i++) widths[i] = 86f / statuses.size();
            PdfPTable table = new PdfPTable(widths);
            table.setWidthPercentage(100);

            addHeaderCell(table, "Date", headerFont);
            for (String status : statuses) {
                addHeaderCell(table, status, headerFont);
            }

            for (Map<String, Object> day : trend) {
                String date = String.valueOf(day.get("date"));
                Map<String, Object> analyticsSummary = (Map<String, Object>) day.getOrDefault("analyticsSummary", Map.of());

                table.addCell(dataCell(date, normalFont, Element.ALIGN_CENTER));
                for (String status : statuses) {
                    table.addCell(dataCell(String.valueOf(extractCount(analyticsSummary, status)), normalFont, Element.ALIGN_CENTER));
                }
            }

            document.add(table);
            document.close();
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

    @SuppressWarnings("unchecked")
    private long extractCount(Map<String, Object> analyticsSummary, String status) {
        Object entry = analyticsSummary.get(status);
        if (entry instanceof Map<?, ?> map) {
            Object count = map.get("count");
            if (count instanceof Number number) return number.longValue();
        }
        return 0L;
    }

    private void addHeaderCell(PdfPTable table, String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBackgroundColor(LIGHT_BLUE);
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        cell.setPadding(6);
        table.addCell(cell);
    }

    private PdfPCell dataCell(String content, Font font, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(content != null ? content : "", font));
        cell.setHorizontalAlignment(alignment);
        cell.setPadding(5);
        return cell;
    }
}
