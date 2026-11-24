package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Banding is decided by what the page prints, not by an assumed density. The synthetic shapes
 * cover the extremes (narrow/dense, wide/sparse, wide/dense, narrow/sparse-relative) and the real
 * scanned statement is one regression case among them — a page whose old fixed-size plan sent
 * eight bands of which six were blank.
 */
class GfrImageBandingTests {

    private static final int W = 1000;
    private static final int H = 1400;

    // ------------------------------------------------------------- general shapes

    @Test
    void bandCountFollowsPrintedRowsAndColumns() throws Exception {
        assertEquals(2, bandsFor(page(3, 90), 3));     // 92 clusters × 3 columns = 276 cells
        assertEquals(1, bandsFor(page(20, 3), 20));    // 5 clusters × 20 columns = 100 cells
        assertEquals(6, bandsFor(page(22, 60), 22));   // 62 clusters × 22 columns = 1364 cells
        assertEquals(2, bandsFor(page(8, 45), 8));     // 47 clusters × 8 columns = 376 cells
    }

    @Test
    void bandCountScalesAtTheExtremes() {
        assertTrue(1 <= bandsFor(page(5, 40), 5) && bandsFor(page(5, 40), 5) <= 2);
        assertEquals(1, bandsFor(page(30, 4), 30));    // wide but sparse still fits one call
        assertEquals(3, bandsFor(page(30, 20), 30));   // wide and denser splits by budget
        assertEquals(2, bandsFor(page(10, 25), 10));
    }

    @Test
    void blankPageIsOneBandAndNoBandIsEverBlank() throws Exception {
        BufferedImage blank = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = blank.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, W, H);
        g.dispose();
        assertNull(GfrAiSupport.contentExtent(blank));
        assertEquals(1, GfrAiSupport.imageBandsFor(blank, 16, 240));

        byte[] png = toPng(page(22, 60));
        GfrAiSupport.ImageBand[] bands = GfrAiSupport.bandImage(png, 22, 240);
        assertEquals(6, bands.length);
        for (int b = 0; b < bands.length; b++) {
            assertTrue(bands[b].inkRatio() > 0, "band " + (b + 1) + " must contain print");
            assertTrue(bands[b].textRows() > 0, "band " + (b + 1) + " must contain printed rows");
        }
    }

    @Test
    void cutsStayInsideTheInkedExtentAndNeverSliceAPrintedRow() throws Exception {
        for (int[] shape : new int[][]{{3, 90}, {22, 60}, {8, 45}}) {
            BufferedImage img = page(shape[0], shape[1]);
            int[] extent = GfrAiSupport.contentExtent(img);
            assertNotNull(extent);
            assertEquals(40, extent[0], "the crop must start at the first inked line");
            assertTrue(extent[1] < H - 1, "the crop must stop at the last inked line");

            int bands = GfrAiSupport.imageBandsFor(img, shape[0], 240);
            int[] cuts = GfrAiSupport.bandCuts(img, extent[0], extent[1], bands);
            assertEquals(bands - 1, cuts.length);
            for (int c = 0; c < cuts.length; c++) {
                assertTrue(cuts[c] > extent[0] && cuts[c] <= extent[1], "cut outside the content");
                if (c > 0) assertTrue(cuts[c] > cuts[c - 1], "cuts must increase");
                assertEquals(0, darkSamples(img, cuts[c]),
                        "a cut must land on a blank scanline, not inside a printed row");
            }
        }
    }

    @Test
    void aPageThatFitsOneCallIsSentAsOneCroppedImage() throws Exception {
        BufferedImage img = page(20, 3);
        byte[] png = toPng(img);
        GfrAiSupport.ImageBand[] bands = GfrAiSupport.bandImage(png, 20, 240);
        assertEquals(1, bands.length);
        BufferedImage sent = decode(bands[0].png());
        assertTrue(sent.getHeight() < img.getHeight() / 2, "blank margins must not be sent");
        assertEquals(GfrAiSupport.contentExtent(img)[1] - 40 + 1, sent.getHeight());
        assertTrue(bands[0].textRows() >= 3, "the printed rows must all be inside the crop");
        assertFalse(bands[0].headerStamped());
    }

    @Test
    void splitBandsCarryThePageHeaderAfterTheFirst() throws Exception {
        byte[] png = toPng(page(22, 60));
        GfrAiSupport.ImageBand[] bands = GfrAiSupport.bandImage(png, 22, 240);
        assertFalse(bands[0].headerStamped());
        for (int b = 1; b < bands.length; b++) {
            assertTrue(bands[b].headerStamped(), "band " + (b + 1) + " must carry the header");
        }
    }

    // ----------------------------------------------------- regression: real scanned page

    @Test
    void realScannedPageIsOneBandThatCoversEveryPrintedRow() throws Exception {
        byte[] png = renderRealPage();
        BufferedImage img = decode(png);
        int[] extent = GfrAiSupport.contentExtent(img);
        assertNotNull(extent);
        // This fixture prints two heading lines (spreadsheet column letters + column names)
        // followed by its eight transactions; the crop must hold all ten lines.
        assertEquals(10, GfrAiSupport.printedRows(img));
        assertEquals(1, GfrAiSupport.imageBandsFor(img, 16, 240),
                "16 columns × 10 printed lines fits one call");

        GfrAiSupport.ImageBand[] bands = GfrAiSupport.bandImage(png, 16, 240);
        assertEquals(1, bands.length);
        BufferedImage sent = decode(bands[0].png());
        assertEquals(extent[1] - extent[0] + 1, sent.getHeight(), "the crop is exactly the inked extent");
        assertTrue(bands[0].textRows() >= 8, "every printed line stays inside the single band");
        assertTrue(bands[0].inkRatio() > 0.01);
        assertFalse(bands[0].headerStamped());
    }

    @Test
    void realScannedPageBandsTheSameWayOnEveryRun() throws Exception {
        byte[] png = renderRealPage();
        List<String> first = describe(GfrAiSupport.bandImage(png, 16, 240));
        for (int i = 2; i <= 5; i++) {
            assertEquals(first, describe(GfrAiSupport.bandImage(png, 16, 240)),
                    "run " + i + " must band identically");
        }
    }

    @Test
    void realScannedPageHasNoTextLayer() throws Exception {
        // Documents why this file takes the vision path at all: nothing to read deterministically.
        try (PDDocument doc = Loader.loadPDF(realFile())) {
            String text = GfrAiSupport.pdfPageTexts(doc, 1).get(0).replaceAll("\\s+", "");
            assertTrue(text.length() < 30, "a scanned page must not be mistaken for a text layer");
        }
    }

    // ------------------------------------------------------------------ helpers

    private static int bandsFor(BufferedImage img, int cols) {
        return GfrAiSupport.imageBandsFor(img, cols, 240);
    }

    private static List<String> describe(GfrAiSupport.ImageBand[] bands) {
        List<String> out = new ArrayList<>(bands.length);
        for (GfrAiSupport.ImageBand b : bands) {
            out.add(b.png().length + ":" + b.textRows() + ":" + b.headerStamped() + ":" + b.inkRatio());
        }
        return out;
    }

    private static File realFile() {
        File f = new File("src/test/resources/gfr/L5021008501112026.pdf");
        assertTrue(f.isFile(), "fixture missing: " + f.getAbsolutePath());
        return f;
    }

    private static byte[] renderRealPage() throws Exception {
        try (PDDocument doc = Loader.loadPDF(realFile())) {
            return GfrAiSupport.renderPdfPage(new PDFRenderer(doc), 0, 120);
        }
    }

    /** White page with a title, a column-heading line, then {@code rows} evenly spaced rows. */
    private static BufferedImage page(int cols, int rows) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, W, H);
        g.setColor(Color.BLACK);
        g.fillRect(40, 40, 300, 14);
        int colW = (W - 80) / cols;
        for (int c = 0; c < cols; c++) g.fillRect(40 + c * colW, 85, Math.max(8, colW - 12), 12);
        int top = 140;
        int pitch = Math.min(20, (H - top - 40) / Math.max(1, rows));
        for (int r = 0; r < rows; r++) {
            int y = top + r * pitch;
            for (int c = 0; c < cols; c++) g.fillRect(40 + c * colW, y, Math.max(8, colW - 12), 7);
        }
        g.dispose();
        return img;
    }

    /** Same sampling as the bander's ink test: every third pixel darker than light grey. */
    private static int darkSamples(BufferedImage img, int y) {
        int dark = 0;
        for (int x = 0; x < img.getWidth(); x += 3) {
            int rgb = img.getRGB(x, y);
            if ((((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF)) / 3 < 200) dark++;
        }
        return dark;
    }

    private static byte[] toPng(BufferedImage img) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private static BufferedImage decode(byte[] png) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(png));
    }
}
