package com.imgedt.app.gallery;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class GridZoomTest {

    @Test
    public void spreadingShowsFewerLargerPhotos() {
        assertEquals(2, GridZoom.columns(3, 1.3f));
    }

    @Test
    public void pinchingShowsMoreSmallerPhotos() {
        assertEquals(4, GridZoom.columns(3, 0.75f));
    }

    @Test
    public void aSmallMovementChangesNothing() {
        assertEquals(3, GridZoom.columns(3, 1.1f));
        assertEquals(3, GridZoom.columns(3, 0.9f));
    }

    @Test
    public void theGridStaysBetweenTwoAndSixAcross() {
        assertEquals(2, GridZoom.columns(2, 2f));
        assertEquals(6, GridZoom.columns(6, 0.5f));
        // A wide screen may already show more: pinching doesn't jump back.
        assertEquals(9, GridZoom.columns(9, 0.5f));
        assertEquals(8, GridZoom.columns(9, 2f));
    }
}
