package co.ke.emtechhousee.emtr.Management.Service;

import co.ke.emtechhousee.emtr.Management.DTO.AssigneeDTO;
import co.ke.emtechhousee.emtr.Management.DTO.ModuleInitiationStatusDTO;
import com.itextpdf.text.*;
import com.itextpdf.text.pdf.*;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
public class ModulesReportPdfGenerator {

    private static final BaseColor DARK_BLUE = new BaseColor(31, 56, 100);
    private static final BaseColor MID_BLUE = new BaseColor(46, 117, 182);
    private static final BaseColor LIGHT_BLUE = new BaseColor(189, 215, 238);
    private static final BaseColor LIGHT_GREEN = new BaseColor(226, 245, 228);
    private static final BaseColor LIGHT_RED = new BaseColor(250, 226, 226);
    private static final BaseColor WHITE = BaseColor.WHITE;

    public byte[] generate(List<ModuleInitiationStatusDTO> initiated, List<ModuleInitiationStatusDTO> notInitiated, LocalDate reconDate) throws Exception {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4.rotate(), 36, 36, 50, 50);
            PdfWriter.getInstance(document, out);
            document.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, DARK_BLUE);
            Font subFont = FontFactory.getFont(FontFactory.HELVETICA, 11, MID_BLUE);
            Font sectionFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13, MID_BLUE);
            Font headerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, WHITE);
            Font normalFont = FontFactory.getFont(FontFactory.HELVETICA, 9);

            addBanner(document, titleFont, subFont, reconDate);

            addSection(document, sectionFont, "INITIATED MODULES (" + initiated.size() + ")");
            addTable(document, initiated, headerFont, normalFont, LIGHT_GREEN, true);

            addSection(document, sectionFont, "NOT INITIATED MODULES (" + notInitiated.size() + ")");
            addTable(document, notInitiated, headerFont, normalFont, LIGHT_RED, false);

            document.close();
            return out.toByteArray();
        }
    }

    private void addBanner(Document doc, Font titleFont, Font subFont, LocalDate reconDate) throws DocumentException {
        Paragraph title = new Paragraph("MODULE INITIATION REPORT", titleFont);
        title.setAlignment(Element.ALIGN_CENTER);
        doc.add(title);

        Paragraph sub = new Paragraph("Recon Date: " + reconDate.format(DateTimeFormatter.ofPattern("dd MMMM yyyy")), subFont);
        sub.setAlignment(Element.ALIGN_CENTER);
        doc.add(sub);
        doc.add(new Paragraph("\n"));
    }

    private void addSection(Document doc, Font font, String text) throws DocumentException {
        Paragraph p = new Paragraph(text, font);
        p.setSpacingBefore(10);
        p.setSpacingAfter(8);
        doc.add(p);
    }

    private void addTable(Document doc, List<ModuleInitiationStatusDTO> rows, Font headerFont, Font normalFont, BaseColor headerBg, boolean initiatedTable) throws DocumentException {
        float[] widths = initiatedTable
                ? new float[]{4f, 22f, 14f, 14f, 10f, 36f}
                : new float[]{4f, 22f, 14f, 10f, 22f, 28f};
        PdfPTable table = new PdfPTable(widths);
        table.setWidthPercentage(100);

        String[] headers = initiatedTable
                ? new String[]{"#", "Module Name", "Recon Type", "Last Initiated Date", "Retry Count", "Initiated By"}
                : new String[]{"#", "Module Name", "Recon Type", "Retry Count", "Failure Reason", "Assigned to"};
        for (String h : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(h, headerFont));
            cell.setBackgroundColor(headerBg);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setPadding(6);
            table.addCell(cell);
        }

        if (rows.isEmpty()) {
            PdfPCell empty = new PdfPCell(new Phrase("No records", normalFont));
            empty.setColspan(widths.length);
            empty.setHorizontalAlignment(Element.ALIGN_CENTER);
            empty.setPadding(8);
            table.addCell(empty);
        }

        for (int i = 0; i < rows.size(); i++) {
            ModuleInitiationStatusDTO row = rows.get(i);
            table.addCell(createCell(String.valueOf(i + 1), normalFont, Element.ALIGN_CENTER));
            table.addCell(createCell(row.getModuleName(), normalFont, Element.ALIGN_LEFT));
            table.addCell(createCell(row.getReconType() != null ? row.getReconType().name() : "", normalFont, Element.ALIGN_LEFT));

            if (initiatedTable) {
                table.addCell(createCell(row.getLastInitiatedDate() != null ? row.getLastInitiatedDate() : "-", normalFont, Element.ALIGN_CENTER));
                table.addCell(createCell(row.getRetryCount() != null ? String.valueOf(row.getRetryCount()) : "-", normalFont, Element.ALIGN_CENTER));
            } else {
                table.addCell(createCell(row.getRetryCount() != null ? String.valueOf(row.getRetryCount()) : "-", normalFont, Element.ALIGN_CENTER));
                table.addCell(createCell(row.getFailureReason() != null ? row.getFailureReason() : "None", normalFont, Element.ALIGN_LEFT));
            }

            table.addCell(createCell(formatAssignees(row.getAssignedTo()), normalFont, Element.ALIGN_LEFT));
        }

        doc.add(table);
        doc.add(new Paragraph("\n"));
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

    private PdfPCell createCell(String content, Font font, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(content != null ? content : "", font));
        cell.setHorizontalAlignment(alignment);
        cell.setPadding(5);
        return cell;
    }
}
