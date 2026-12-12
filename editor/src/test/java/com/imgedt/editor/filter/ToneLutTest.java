package com.imgedt.editor.filter;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ToneLutTest {

    private static int u(byte b) {
        return b & 0xFF;
    }

    @Test
    public void defaultLutIsIdentity() {
        FilterParams p = new FilterParams();
        assertFalse(p.hasToneCurve());
        byte[] lut = ToneLut.build(p, null);
        assertEquals(ToneLut.SIZE * 4, lut.length);
        for (int i = 0; i < ToneLut.SIZE; i++) {
            int expected = Math.round(i / (float) (ToneLut.SIZE - 1) * 255f);
            for (int ch = 0; ch < 4; ch++) {
                assertTrue(Math.abs(u(lut[i * 4 + ch]) - expected) <= 1);
            }
        }
    }

    @Test
    public void redCurveOnlyChangesRedChannel() {
        FilterParams p = new FilterParams();
        p.curveRed.set(2, 0.8f);
        assertTrue(p.hasToneCurve());
        byte[] lut = ToneLut.build(p, null);
        int mid = ToneLut.SIZE / 2;
        assertTrue(u(lut[mid * 4]) > 180);           // red lifted
        assertTrue(Math.abs(u(lut[mid * 4 + 1]) - 128) <= 2); // green unchanged
        assertTrue(Math.abs(u(lut[mid * 4 + 3]) - 128) <= 2); // luminance unchanged
    }

    @Test
    public void enhanceStretchesALowContrastPhoto() {
        // All pixels between levels 100 and 150
        int[] hist = new int[256];
        for (int i = 100; i <= 150; i++) hist[i] = 1000;
        float[] curve = ToneLut.enhanceCurve(hist, 1f);
        assertEquals(256, curve.length);
        // The used range should spread out to cover more of 0..1
        float spread = curve[150] - curve[100];
        assertTrue("spread " + spread, spread > (150 - 100) / 255f * 1.5f);
        for (int i = 1; i < 256; i++) assertTrue(curve[i] >= curve[i - 1]);
    }

    @Test
    public void enhanceAmountZeroIsIdentity() {
        int[] hist = new int[256];
        hist[10] = 50;
        hist[200] = 5;
        float[] curve = ToneLut.enhanceCurve(hist, 0f);
        for (int i = 0; i < 256; i++) assertEquals(i / 255f, curve[i], 1e-5f);
    }

    @Test
    public void emptyHistogramIsIdentity() {
        float[] curve = ToneLut.enhanceCurve(new int[256], 1f);
        assertEquals(0f, curve[0], 1e-6f);
        assertEquals(1f, curve[255], 1e-6f);
    }

    @Test
    public void enhanceWithoutHistogramIsIgnored() {
        FilterParams p = new FilterParams();
        p.enhanceValue = 100;
        assertTrue(p.hasToneCurve());
        byte[] lut = ToneLut.build(p, null);
        assertTrue(Math.abs(u(lut[(ToneLut.SIZE / 2) * 4 + 3]) - 128) <= 2);
    }
}
