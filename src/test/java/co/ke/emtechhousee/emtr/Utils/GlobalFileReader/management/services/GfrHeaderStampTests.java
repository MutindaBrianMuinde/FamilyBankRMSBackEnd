package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The header stamp must be reported only where it was physically applied. The page fixture puts
 * header ink in the left margin and body ink well to the right, so a stamped band can be told
 * apart from an unstamped one by looking at the pixels at the top of the band.
 */
class GfrHeaderStampTests {

    private static final int W = 800;
    private static final int H = 600;

    @Test
    void bandsAfterTheFirstAreStampedWhenThePageHasAHeader() throws Exception {
        byte[] page = page(true);
        GfrAiSupport.ImageBand[] bands = GfrAiSupport.bandImage(page, 2);

        assertEquals(2, bands.length);
        assertFalse(bands[0].headerStamped(), "the first band carries its own header, nothing is stamped onto it");
        assertTrue(bands[1].headerStamped(), "the second band must report the stamp that was applied to it");

        BufferedImage second = decode(bands[1].png());
        assertTrue(hasInk(second, 0, 100, 0, 40), "band 2 is stamped, so the page header must appear at its top-left");
    }

    @Test
    void noBandIsStampedWhenThePageHasNoHeader() throws Exception {
        byte[] page = page(false);
        GfrAiSupport.ImageBand[] bands = GfrAiSupport.bandImage(page, 2);

        assertEquals(2, bands.length);
        for (int b = 0; b < bands.length; b++) {
            assertFalse(bands[b].headerStamped(), "band " + b + " has no header to stamp");
            assertFalse(hasInk(decode(bands[b].png()), 0, 100, 0, 40),
                    "band " + b + " must contain no header ink at its top-left");
        }
    }

    @Test
    void aSingleBandIsNeverStamped() throws Exception {
        GfrAiSupport.ImageBand[] bands = GfrAiSupport.bandImage(page(true), 1);
        assertEquals(1, bands.length);
        assertFalse(bands[0].headerStamped(), "a one-band read keeps the page header inside the band, nothing is stamped");
    }

    /** White page, header ink (title + column headings) at the left, body rows further right. */
    private static byte[] page(boolean withHeader) throws Exception {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, W, H);
        g.setColor(Color.BLACK);
        if (withHeader) {
            g.fillRect(10, 20, 290, 12);   // title line
            g.fillRect(10, 60, 490, 12);   // column-header line
        }
        for (int y = 200; y < 520; y += 40) {
            g.fillRect(300, y, 400, 12);   // transaction rows
        }
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private static BufferedImage decode(byte[] png) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(png));
    }

    private static boolean hasInk(BufferedImage img, int x0, int x1, int y0, int y1) {
        for (int y = y0; y < Math.min(y1, img.getHeight()); y++) {
            for (int x = x0; x < Math.min(x1, img.getWidth()); x++) {
                int rgb = img.getRGB(x, y);
                int lum = (((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF)) / 3;
                if (lum < 200) return true;
            }
        }
        return false;
    }
}
