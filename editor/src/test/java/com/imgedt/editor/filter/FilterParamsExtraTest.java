package com.imgedt.editor.filter;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Tint, curves and blur settings added for the full editor. */
public class FilterParamsExtraTest {

    @Test
    public void tintIntensityIsZeroWithoutColor() {
        FilterParams p = new FilterParams();
        assertEquals(0f, p.getShadowsTintIntensity(), 0f);
        p.shadowsTintColor = FilterParams.SHADOW_TINTS[1];
        assertEquals(0.5f, p.getShadowsTintIntensity(), 1e-6f);
        assertTrue(p.hasAnyAdjustment());
    }

    @Test
    public void blurCountsAsAdjustmentAndResets() {
        FilterParams p = new FilterParams();
        p.blurType = FilterParams.BLUR_LINEAR;
        p.blurAngle = 1f;
        assertTrue(p.hasAnyAdjustment());
        p.resetBlur();
        assertEquals(FilterParams.BLUR_OFF, p.blurType);
        assertEquals(0f, p.blurAngle, 0f);
        assertFalse(p.hasAnyAdjustment());
    }

    @Test
    public void resetClearsEverything() {
        FilterParams p = new FilterParams();
        p.enhanceValue = 40;
        p.highlightsTintColor = FilterParams.HIGHLIGHT_TINTS[2];
        p.curveBlue.set(1, 0.9f);
        p.blurType = FilterParams.BLUR_RADIAL;
        p.reset();
        assertFalse(p.hasAnyAdjustment());
        assertFalse(p.hasToneCurve());
    }

    @Test
    public void colorToVec3() {
        float[] v = FilterParams.colorToVec3(0xFFFF8000);
        assertEquals(1f, v[0], 1e-6f);
        assertEquals(128 / 255f, v[1], 1e-6f);
        assertEquals(0f, v[2], 1e-6f);
    }
}
