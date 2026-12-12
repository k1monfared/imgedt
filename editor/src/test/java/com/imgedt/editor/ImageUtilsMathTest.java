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

    @Test
    public void degreesMapToExifOrientation() {
        assertEquals(1, ImageUtils.exifFromDegrees(0));
        assertEquals(6, ImageUtils.exifFromDegrees(90));
        assertEquals(3, ImageUtils.exifFromDegrees(180));
        assertEquals(8, ImageUtils.exifFromDegrees(270));
        assertEquals(6, ImageUtils.exifFromDegrees(450));
        assertEquals(8, ImageUtils.exifFromDegrees(-90));
        assertEquals(1, ImageUtils.exifFromDegrees(45));
    }

    @Test
    public void staleShareFilesAreOlderThanADay() {
        long now = 10L * 24 * 60 * 60 * 1000;
        assertTrue(ImageUtils.isStaleShareFile(now - ImageUtils.SHARE_FILE_MAX_AGE_MS - 1, now));
        assertTrue(!ImageUtils.isStaleShareFile(now - 1000, now));
    }
}
