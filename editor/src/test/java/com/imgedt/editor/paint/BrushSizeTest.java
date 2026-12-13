package com.imgedt.editor.paint;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** The size wedge on the Draw screen: where a brush size sits on it and back. */
public class BrushSizeTest {

    @Test
    public void endsOfTheWedgeAreTheSmallestAndLargestBrush() {
        assertEquals(PaintActivity.MIN_SIZE_DP, PaintActivity.sizeForFraction(0f), 1e-4f);
        assertEquals(PaintActivity.MAX_SIZE_DP, PaintActivity.sizeForFraction(1f), 1e-4f);
        assertEquals(PaintActivity.MIN_SIZE_DP, PaintActivity.sizeForFraction(-1f), 1e-4f);
        assertEquals(PaintActivity.MAX_SIZE_DP, PaintActivity.sizeForFraction(2f), 1e-4f);
    }

    @Test
    public void aSizeComesBackFromItsPlaceOnTheWedge() {
        for (float size : new float[]{1f, 2f, 8f, 20f, 45f, 60f}) {
            float f = PaintActivity.fractionForSize(size);
            assertEquals(size, PaintActivity.sizeForFraction(f), 1e-3f);
        }
    }

    @Test
    public void thinBrushesGetMostOfTheWedge() {
        // Half way up is still a thin brush, so fine sizes are easy to hit.
        assertTrue(PaintActivity.sizeForFraction(0.5f) < 20f);
        float a = PaintActivity.sizeForFraction(0.2f) - PaintActivity.sizeForFraction(0.1f);
        float b = PaintActivity.sizeForFraction(0.9f) - PaintActivity.sizeForFraction(0.8f);
        assertTrue(a < b);
    }
}
