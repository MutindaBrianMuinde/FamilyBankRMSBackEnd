package co.ke.emtechhousee.emtr.Settlements.kra;

import co.ke.emtechhousee.emtr.Settlements.kra.records.KraPostingFile;
import com.itextpdf.text.*;
import com.itextpdf.text.pdf.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;

@Component
@RequiredArgsConstructor
public class KraPdfGenerator {

    private static final BaseColor DARK_BLUE = new BaseColor(31, 56, 100);
    private static final BaseColor MID_BLUE = new BaseColor(46, 117, 182);
    private static final BaseColor LIGHT_BLUE = new BaseColor(189, 215, 238);
    private static final BaseColor ORANGE = new BaseColor(244, 185, 66);
    private static final BaseColor WHITE = BaseColor.WHITE;

    public byte[] generate(KraPostingFile postingFile, LocalDate postingDate) throws Exception {
        List<Kra> itax = postingFile.kraPosting().stream()
                .filter(k -> "INCOME".equalsIgnoreCase(k.getKraType().toString()))
                .sorted(Comparator.comparing(Kra::getTaxCode, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();

        List<Kra> customs = postingFile.kraPosting().stream()
                .filter(k -> "CUSTOMS".equalsIgnoreCase(k.getKraType().toString()))
                .sorted(Comparator.comparing(Kra::getTaxCode, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();

        KraBalances bal = postingFile.kraBalances();

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 36, 36, 50, 50);
            PdfWriter.getInstance(document, out);
            document.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, DARK_BLUE);
            Font subFont = FontFactory.getFont(FontFactory.HELVETICA, 11, MID_BLUE);
            Font sectionFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13, MID_BLUE);
            Font headerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, WHITE);
            Font normalFont = FontFactory.getFont(FontFactory.HELVETICA, 10);
            Font boldFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);

            // Banner
            addBanner(document, titleFont, subFont, postingDate);

            // ITAX Section
            addSection(document, sectionFont, "SECTION A: ITAX COLLECTIONS");
            addPostingTable(document, itax, "ITAX", headerFont, normalFont, LIGHT_BLUE, boldFont);

            // CUSTOMS Section
            addSection(document, sectionFont, "SECTION B: CUSTOMS / ICMS COLLECTIONS");
            addPostingTable(document, customs, "CUSTOMS", headerFont, normalFont, LIGHT_BLUE, boldFont);

            // Grand Total
            addGrandTotal(document, itax, customs, boldFont);

            // Reconciliation
            if (bal != null) {
                addReconciliation(document, bal, sectionFont, normalFont);
            }

            document.close();
            return out.toByteArray();
        }
    }

    private void addBanner(Document doc, Font titleFont, Font subFont, LocalDate date) throws DocumentException {
        Paragraph title = new Paragraph("FAMILY BANK LTD — KRA PAYMENTS POSTING STATEMENT", titleFont);
        title.setAlignment(Element.ALIGN_CENTER);
        doc.add(title);

        Paragraph sub = new Paragraph("Collection Date: " + date.format(DateTimeFormatter.ofPattern("dd MMMM yyyy")), subFont);
        sub.setAlignment(Element.ALIGN_CENTER);
        doc.add(sub);
        doc.add(new Paragraph("\n"));
    }

    private void addSection(Document doc, Font font, String text) throws DocumentException {
        Paragraph p = new Paragraph(text, font);
        p.setSpacingBefore(10);
        p.setSpacingAfter(10);
        doc.add(p);
    }

    private void addPostingTable(Document doc, List<Kra> data, String type, Font headerFont,
                                 Font normalFont, BaseColor headerBg, Font boldFont) throws DocumentException {

        float[] columnWidths = {5f, 12f, 35f,0f, 30f};
        PdfPTable table = new PdfPTable(columnWidths);
        table.setWidthPercentage(100);

        // Headers
        String[] headers = {"#", "TAX CODE", type.equals("ITAX") ? "TAX OBLIGATION" : "CBK ACCOUNT NAME", "CBK ACCOUNT", "AMOUNT (KES)"};
        for (String h : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(h, headerFont));
            cell.setBackgroundColor(headerBg);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setPadding(8);
            table.addCell(cell);
        }

        BigDecimal total = BigDecimal.ZERO;

        for (int i = 0; i < data.size(); i++) {
            Kra k = data.get(i);
            boolean alt = i % 2 == 1;

            table.addCell(createCell(String.valueOf(i + 1), normalFont, alt));
            table.addCell(createCell(k.getTaxCode(), normalFont, alt));
            table.addCell(createCell(k.getTaxObligation(), normalFont, alt));
            table.addCell(createCell(k.getCbkAccount(), normalFont, alt));
            table.addCell(createAmountCell(k.getAmount(), normalFont, alt));

            total = total.add(k.getAmount() != null ? k.getAmount() : BigDecimal.ZERO);
        }

        // Total Row
        PdfPCell totalLabel = new PdfPCell(new Phrase("TOTAL " + type, boldFont));
        totalLabel.setColspan(4);
        totalLabel.setBackgroundColor(ORANGE);
        totalLabel.setHorizontalAlignment(Element.ALIGN_RIGHT);
        table.addCell(totalLabel);

        PdfPCell totalAmt = new PdfPCell(new Phrase(formatAmount(total), boldFont));
        totalAmt.setBackgroundColor(ORANGE);
        totalAmt.setHorizontalAlignment(Element.ALIGN_RIGHT);
        table.addCell(totalAmt);

        doc.add(table);
        doc.add(new Paragraph("\n"));
    }

    private void addGrandTotal(Document doc, List<Kra> itax, List<Kra> customs, Font boldFont) throws DocumentException {
        BigDecimal grand = calculateTotal(itax).add(calculateTotal(customs));
        Paragraph p = new Paragraph("GRAND TOTAL (ITAX + CUSTOMS): " + formatAmount(grand), boldFont);
        p.setAlignment(Element.ALIGN_RIGHT);
        p.setSpacingBefore(10);
        p.setSpacingAfter(15);
        doc.add(p);
    }

    private void addReconciliation(Document doc, KraBalances bal, Font sectionFont, Font normalFont) throws DocumentException {
        addSection(doc, sectionFont, "KRA BALANCE RECONCILIATION");

        float[] widths = {70f, 30f};
        PdfPTable table = new PdfPTable(widths);
        table.setWidthPercentage(100);

        addReconRow(table, "Total ITAX (Revenue Collection)", bal.incomeBalance(), normalFont);
        addReconRow(table, "Total Customs (Sweeping Summary)", bal.customsBalance(), normalFont);
        addReconRow(table, "GL Closing Balance", bal.fblBalance(), normalFont);

        doc.add(table);
    }

    private void addReconRow(PdfPTable table, String label, BigDecimal value, Font font) {
        table.addCell(new PdfPCell(new Phrase(label, font)));
        table.addCell(new PdfPCell(new Phrase(formatAmount(value), font)));
    }

    private BigDecimal calculateTotal(List<Kra> list) {
        return list.stream()
                .map(k -> k.getAmount() != null ? k.getAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private PdfPCell createCell(String content, Font font, boolean alt) {
        PdfPCell cell = new PdfPCell(new Phrase(content, font));
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        return cell;
    }

    private PdfPCell createAmountCell(BigDecimal amount, Font font, boolean alt) {
        PdfPCell cell = new PdfPCell(new Phrase(formatAmount(amount), font));
        cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        return cell;
    }

    private String formatAmount(BigDecimal amt) {
        return amt != null ? amt.toPlainString() : "0.00";
    }
}