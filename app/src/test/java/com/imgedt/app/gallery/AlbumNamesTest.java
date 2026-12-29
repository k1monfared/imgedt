package com.imgedt.app.gallery;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.TimeZone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AlbumNamesTest {

    private static final TimeZone ZONE = TimeZone.getTimeZone("America/Vancouver");

    private static long at(int y, int m, int d, int hour) {
        GregorianCalendar c = new GregorianCalendar(ZONE);
        c.clear();
        c.set(y, m - 1, d, hour, 0);
        return c.getTimeInMillis();
    }

    @Test
    public void oneDayIsThatDate() {
        List<Long> dates = Arrays.asList(at(2026, 12, 14, 9), at(2026, 12, 14, 21));
        assertEquals("20261214", AlbumNames.dateLabel(dates, 0, ZONE));
    }

    @Test
    public void daysOfOneMonthAreARange() {
        List<Long> dates = Arrays.asList(at(2026, 12, 14, 9), at(2026, 12, 3, 9), at(2026, 12, 9, 9));
        assertEquals("2026-12 03-14", AlbumNames.dateLabel(dates, 0, ZONE));
    }

    @Test
    public void acrossMonthsGivesBothDays() {
        List<Long> dates = Arrays.asList(at(2026, 11, 28, 9), at(2026, 12, 14, 9));
        assertEquals("20261128-20261214", AlbumNames.dateLabel(dates, 0, ZONE));
    }

    @Test
    public void noPhotosGivesToday() {
        assertEquals("20261229", AlbumNames.dateLabel(Collections.<Long>emptyList(), at(2026, 12, 29, 8), ZONE));
    }

    @Test
    public void insertsAtTheCursorWithSpaces() {
        assertEquals("Trip 20261214", AlbumNames.insertAt("Trip", 4, 4, "20261214"));
        assertEquals("20261214 Trip", AlbumNames.insertAt("Trip", 0, 0, "20261214"));
        assertEquals("Trip 20261214 Rome", AlbumNames.insertAt("Trip Rome", 5, 5, "20261214"));
        assertEquals("20261214", AlbumNames.insertAt("", 0, 0, "20261214"));
        // A selection is replaced.
        assertEquals("Trip 20261214", AlbumNames.insertAt("Trip date", 5, 9, "20261214"));
        assertEquals(13, AlbumNames.cursorAfter("Trip", 4, 4, "20261214"));
    }

    @Test
    public void takenNamesIgnoreCaseAndGetANumber() {
        List<String> taken = Arrays.asList("Trip", "Trip 2", "Camera");
        assertTrue(AlbumNames.isTaken("trip", taken));
        assertFalse(AlbumNames.isTaken("Trips", taken));
        assertEquals("Trip 3", AlbumNames.nextFree("Trip", taken));
        assertEquals("Rome 2", AlbumNames.nextFree("Rome", taken));
    }
}
