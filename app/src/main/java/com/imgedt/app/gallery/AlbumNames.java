package com.imgedt.app.gallery;

import java.util.Calendar;
import java.util.Collection;
import java.util.Locale;
import java.util.TimeZone;

/** Album names: the date button's text, and a free name beside one that is taken. */
public final class AlbumNames {

    private AlbumNames() {
    }

    /**
     * The date for an album of photos taken at {@code dates} (milliseconds):
     * "20261214" for one day, "2026-12 03-14" for days of one month, and
     * "20261128-20261214" across months. Today's date when there are none.
     */
    public static String dateLabel(Collection<Long> dates, long now, TimeZone zone) {
        long first = Long.MAX_VALUE, last = Long.MIN_VALUE;
        for (Long d : dates) {
            if (d == null || d <= 0) continue;
            first = Math.min(first, d);
            last = Math.max(last, d);
        }
        if (first == Long.MAX_VALUE) first = last = now;
        Calendar a = Calendar.getInstance(zone, Locale.US);
        a.setTimeInMillis(first);
        Calendar b = Calendar.getInstance(zone, Locale.US);
        b.setTimeInMillis(last);
        String start = day(a), end = day(b);
        if (start.equals(end)) return start;
        if (a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.MONTH) == b.get(Calendar.MONTH)) {
            return String.format(Locale.US, "%04d-%02d %02d-%02d", a.get(Calendar.YEAR),
                    a.get(Calendar.MONTH) + 1, a.get(Calendar.DAY_OF_MONTH), b.get(Calendar.DAY_OF_MONTH));
        }
        return start + "-" + end;
    }

    private static String day(Calendar c) {
        return String.format(Locale.US, "%04d%02d%02d", c.get(Calendar.YEAR),
                c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    /** {@code text} with {@code insert} put where the cursor is, or over what is selected. */
    public static String insertAt(String text, int start, int end, String insert) {
        int a = Math.max(0, Math.min(Math.min(start, end), text.length()));
        int b = Math.max(a, Math.min(Math.max(start, end), text.length()));
        // Keep a space between the date and the words beside it.
        String before = text.substring(0, a), after = text.substring(b);
        String lead = !before.isEmpty() && !before.endsWith(" ") ? " " : "";
        String tail = !after.isEmpty() && !after.startsWith(" ") ? " " : "";
        return before + lead + insert + tail + after;
    }

    /** Where the cursor goes after {@link #insertAt}: just past the inserted text. */
    public static int cursorAfter(String text, int start, int end, String insert) {
        int a = Math.max(0, Math.min(Math.min(start, end), text.length()));
        String before = text.substring(0, a);
        return a + (!before.isEmpty() && !before.endsWith(" ") ? 1 : 0) + insert.length();
    }

    /** True when {@code name} is already one of {@code taken}, whatever the letter case. */
    public static boolean isTaken(String name, Collection<String> taken) {
        for (String t : taken) {
            if (t.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    /** "Trip 2", "Trip 3" and so on: the first that isn't taken. */
    public static String nextFree(String name, Collection<String> taken) {
        for (int n = 2; ; n++) {
            String candidate = name + " " + n;
            if (!isTaken(candidate, taken)) return candidate;
        }
    }
}
