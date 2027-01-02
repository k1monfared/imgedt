package com.imgedt.editor.ocr;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ZoomMathTest {

    @Test
    public void theSpotUnderTheFingersStaysUnderThem() {
        float startZoom = 1.5f, startShift = -40, focus = 300;
        float fitted = (focus - startShift) / startZoom;
        float shift = ZoomMath.shift(focus, startShift, startZoom, focus, 3f);
        assertEquals(focus, 3f * fitted + shift, 0.001f);
    }

    @Test
    public void movingTheFingersMovesThePhoto() {
        assertEquals(50f, ZoomMath.shift(200, 0, 2f, 250, 2f), 0.001f);
    }

    @Test
    public void theZoomedPhotoNeverLeavesAGap() {
        assertEquals(0f, ZoomMath.clamp(30, 2f, 1000), 0.001f);
        assertEquals(-1000f, ZoomMath.clamp(-1500, 2f, 1000), 0.001f);
        assertEquals(0f, ZoomMath.clamp(-20, 1f, 1000), 0.001f);
    }
}
