package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ColumnConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The no-model reads must produce byte-identical output on every run. Five repeats per file type
 * were measured before this test existed; it now guards that result permanently.
 */
class GfrReadDeterminismTests {

    private static final int ROWS = 20;

    private static ReconTypeFileInfo fileInfo() {
        Map<String, ColumnConfig> cols = new LinkedHashMap<>();
        cols.put("tranDate", ColumnConfig.builder().colName("tranDate").index(0).type("date").build());
        cols.put("tranRef", ColumnConfig.builder().colName("tranRef").index(1).type("text").build());
        cols.put("tranAmount", ColumnConfig.builder().colName("tranAmount").index(2).type("amount").build());
        cols.put("runningBalance", ColumnConfig.builder().colName("runningBalance").index(3).type("balance").build());
        ReconTypeFileInfo info = new ReconTypeFileInfo();
        info.setColumnConfigs(cols);
        return info;
    }

    private static void assertStable(GfrAiReadService service, File file, String type) {
        ReconTypeFileInfo firstInfo = fileInfo();
        List<String> first = service.readTransactionLines(firstInfo, file);
        assertEquals(ROWS, first.size(), type + ": every data row must be returned");
        assertTrue(first.stream().noneMatch(l -> l.contains("Balance") || l.contains("Reference")),
                type + ": the printed header must not appear in the transaction output");
        assertNull(firstInfo.getAiReadQuality(), type + ": a model-free read must not carry a read-quality flag");
        for (int i = 2; i <= 5; i++) {
            List<String> run = service.readTransactionLines(fileInfo(), file);
            assertEquals(first, run, type + ": run " + i + " drifted from run 1");
        }
    }

    @Test
    void excelRunsAreIdentical() throws Exception {
        File file = File.createTempFile("gfr-det-excel", ".xlsx");
        file.deleteOnExit();
        try (XSSFWorkbook wb = new XSSFWorkbook(); FileOutputStream out = new FileOutputStream(file)) {
            var sheet = wb.createSheet("Statement");
            var header = sheet.createRow(0);
            String[] names = {"Date", "Reference", "Amount", "Balance"};
            for (int c = 0; c < names.length; c++) header.createCell(c).setCellValue(names[c]);
            for (int r = 1; r <= ROWS; r++) {
                var row = sheet.createRow(r);
                row.createCell(0).setCellValue("2026-01-0" + ((r % 9) + 1));
                row.createCell(1).setCellValue("REF" + (1000 + r));
                row.createCell(2).setCellValue(100.0 + r);
                row.createCell(3).setCellValue(1000.0 + r * 10);
            }
            wb.write(out);
        }
        assertStable(new GfrAiReadService(null, new ObjectMapper()), file, "xlsx");
    }

    @Test
    void delimitedTextRunsAreIdentical() throws Exception {
        File file = File.createTempFile("gfr-det-text", ".csv");
        file.deleteOnExit();
        StringBuilder sb = new StringBuilder("Date,Reference,Amount,Balance\n");
        for (int r = 1; r <= ROWS; r++) {
            sb.append("2026-01-0").append((r % 9) + 1).append(",REF").append(1000 + r)
                    .append(",100.0").append(r % 10).append(',').append(1000 + r * 10).append('\n');
        }
        Files.writeString(file.toPath(), sb.toString(), StandardCharsets.UTF_8);
        assertStable(new GfrAiReadService(null, new ObjectMapper()), file, "csv");
    }

    @Test
    void textLayerPdfRunsAreIdentical() throws Exception {
        File file = File.createTempFile("gfr-det-pdf", ".pdf");
        file.deleteOnExit();
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                float[] xs = {50, 200, 340, 470};
                String[] header = {"Date", "Reference", "Amount", "Balance"};
                float y = 760;
                row(cs, font, xs, header, y);
                for (int r = 1; r <= ROWS; r++) {
                    y -= 18;
                    row(cs, font, xs, new String[]{"2026-01-0" + ((r % 9) + 1), "REF" + (1000 + r),
                            "100.0" + (r % 10), String.valueOf(1000 + r * 10)}, y);
                }
            }
            doc.save(file);
        }
        assertStable(new GfrAiReadService(null, new ObjectMapper()), file, "text-layer pdf");
    }

    private static void row(PDPageContentStream cs, PDType1Font font, float[] xs, String[] cells, float y)
            throws Exception {
        for (int c = 0; c < cells.length; c++) {
            cs.beginText();
            cs.setFont(font, 10);
            cs.newLineAtOffset(xs[c], y);
            cs.showText(cells[c]);
            cs.endText();
        }
    }

    @Test
    void scannedPdfDoesNotSilentlyUseTheGridPath() throws Exception {
        // A raster-only PDF has no text layer: the deterministic read must decline (null), never
        // emit an empty or partial grid that would look like a successful read.
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage());
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            doc.save(out);
            assertNull(GfrAiSupport.pdfGridRows(out.toByteArray()),
                    "an empty/text-free page must not produce grid rows");
        }
    }
}
