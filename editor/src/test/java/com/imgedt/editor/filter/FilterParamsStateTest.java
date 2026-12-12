package com.imgedt.editor.filter;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

public class FilterParamsStateTest {

    @Test
    public void everySettingSurvivesARoundTrip() {
        FilterParams a = new FilterParams();
        a.enhanceValue = 40;
        a.exposureValue = -12.5f;
        a.fadeValue = 3;
        a.shadowsTintColor = 0xFF123456;
        a.highlightsTintColor = 0xFFFEDCBA;
        a.highlightsTintIntensity = 70;
        a.curveRed.set(2, 0.8f);
        a.curveBlue.set(0, 0.1f);
        a.blurType = FilterParams.BLUR_LINEAR;
        a.blurAngle = 1.25f;
        a.blurCenterY = 0.3f;

        FilterParams b = new FilterParams();
        b.restoreState(a.floatState(), a.intState());

        assertArrayEquals(a.floatState(), b.floatState(), 0f);
        assertArrayEquals(a.intState(), b.intState());
        assertEquals(0xFF123456, b.shadowsTintColor);
        assertEquals(0.8f, b.curveRed.outputs[2], 0f);
        assertEquals(FilterParams.BLUR_LINEAR, b.blurType);
    }

    @Test
    public void wrongSizedStateIsIgnored() {
        FilterParams p = new FilterParams();
        p.contrastValue = 20;
        p.restoreState(new float[3], new int[3]);
        assertEquals(20, p.contrastValue, 0f);
        p.restoreState(null, null);
        assertEquals(20, p.contrastValue, 0f);
    }
}
