package com.imgedt.editor.ocr;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OcrCleanupTest {

    /** Paper that goes from bright on the left to deep shadow on the right, with a dark bar as text. */
    private static byte[] shadedPage(int w, int h) {
        byte[] g = new byte[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int paper = 230 - 150 * x / w;           // 230 down to 80
                boolean ink = y > h / 2 - 3 && y < h / 2 + 3 && x % 20 < 12;
                g[y * w + x] = (byte) (ink ? paper / 3 : paper);
            }
        }
        return g;
    }

    @Test
    public void paperInShadowComesOutAsWhiteAsPaperInLight() {
        int w = 400, h = 200;
        byte[] g = shadedPage(w, h);
        OcrCleanup.clean(g, w, h);
        int left = g[10 * w + 10] & 0xFF, right = g[10 * w + w - 10] & 0xFF;
        assertTrue("left " + left + " right " + right, Math.abs(left - right) < 30); // before: 230 and 80
        assertTrue(left > 220);
        // The text stays dark on both sides.
        assertTrue((g[(h / 2) * w + 5] & 0xFF) < 120);
        assertTrue((g[(h / 2) * w + w - 15] & 0xFF) < 120);
    }

    @Test
    public void aDarkScreenIsTurnedOver() {
        int w = 200, h = 100;
        byte[] g = new byte[w * h];
        for (int i = 0; i < g.length; i++) g[i] = (byte) 20;
        for (int x = 20; x < 180; x++) g[50 * w + x] = (byte) 240; // light text
        OcrCleanup.clean(g, w, h);
        assertTrue((g[10 * w + 10] & 0xFF) > 200);
        assertTrue((g[50 * w + 100] & 0xFF) < 60);
    }

    @Test
    public void grayWeighsGreenMost() {
        byte[] out = new byte[3];
        OcrCleanup.gray(new int[]{0xFFFF0000, 0xFF00FF00, 0xFFFFFFFF}, out, 0);
        assertEquals(76, out[0] & 0xFF);
        assertEquals(149, out[1] & 0xFF);
        assertEquals(255, out[2] & 0xFF);
    }
}
