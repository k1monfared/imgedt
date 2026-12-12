package com.imgedt.editor;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ImageUtilsMathTest {

    @Test
    public void sampleSizeKeepsAtLeastMaxSide() {
        assertEquals(1, ImageUtils.computeSampleSize(4000, 3000, 4096));
        assertEquals(2, ImageUtils.computeSampleSize(9000, 6000, 4096));
        assertEquals(2, ImageUtils.computeSampleSize(8192, 6000, 4096));
        int s = ImageUtils.computeSampleSize(20000, 10000, 4096);
        assertTrue(20000 / s >= 4096);
        assertTrue(20000 / (s * 2) < 4096);
    }

    @Test
    public void fitScaleNeverEnlarges() {
        assertEquals(1f, ImageUtils.fitScale(1000, 800, 4096), 0f);
        assertEquals(0.5f, ImageUtils.fitScale(8192, 4000, 4096), 1e-6f);
        assertEquals(0.5f, ImageUtils.fitScale(3000, 8192, 4096), 1e-6f);
    }
}
