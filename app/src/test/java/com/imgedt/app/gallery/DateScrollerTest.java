package com.imgedt.app.gallery;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class DateScrollerTest {

    @Test
    public void handleSitsAtTheTopAndBottomOfTheList() {
        assertEquals(0f, DateScroller.fractionFor(0, 1000, 40), 0f);
        assertEquals(1f, DateScroller.fractionFor(960, 1000, 40), 0f);
        assertEquals(0.5f, DateScroller.fractionFor(480, 1000, 40), 0.001f);
    }

    @Test
    public void handleStaysInsideItsTrack() {
        assertEquals(1f, DateScroller.fractionFor(2000, 1000, 40), 0f);
        assertEquals(0f, DateScroller.fractionFor(-5, 1000, 40), 0f);
        assertEquals(0f, DateScroller.fractionFor(0, 20, 40), 0f);
    }

    @Test
    public void draggingMapsToAPhoto() {
        assertEquals(0, DateScroller.positionFor(0f, 1000, 40));
        assertEquals(960, DateScroller.positionFor(1f, 1000, 40));
        assertEquals(480, DateScroller.positionFor(0.5f, 1000, 40));
        assertEquals(960, DateScroller.positionFor(1.5f, 1000, 40));
        assertEquals(0, DateScroller.positionFor(-1f, 1000, 40));
        assertEquals(0, DateScroller.positionFor(0.7f, 0, 0));
    }

    @Test
    public void handleAndDragAgree() {
        for (int first = 0; first <= 960; first += 37) {
            float f = DateScroller.fractionFor(first, 1000, 40);
            assertEquals(first, DateScroller.positionFor(f, 1000, 40));
        }
    }
}
