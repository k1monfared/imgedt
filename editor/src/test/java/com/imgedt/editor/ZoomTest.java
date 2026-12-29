package com.imgedt.editor;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ZoomTest {

    /** Where a point of the photo shows, along one axis. */
    private static float shown(float center, float shift, float zoom, float point) {
        return center + shift + zoom * point;
    }

    @Test
    public void theSpotUnderTheFingerStaysThere() {
        float center = 500, shift = 40, from = 1.5f, focus = 800;
        float point = (focus - center - shift) / from;

        float next = Zoom.shift(focus, center, shift, from, 4f);

        assertEquals(focus, shown(center, next, 4f, point), 0.001f);
    }

    @Test
    public void zoomingAtTheMiddleMovesNothing() {
        assertEquals(0f, Zoom.shift(500, 500, 0, 1f, 2.5f), 0.001f);
    }

    @Test
    public void nearlyOutSnapsToTheFullView() {
        assertEquals(1f, Zoom.settle(1.02f), 0f);
        assertEquals(1f, Zoom.settle(1.09f), 0f);
        assertEquals(1f, Zoom.settle(1f), 0f);
        assertEquals(1.5f, Zoom.settle(1.5f), 0f);
    }
}
