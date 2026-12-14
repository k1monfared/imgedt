package com.imgedt.app.gallery;

/** How many photos go across the grid as two fingers pinch or spread. */
public final class GridZoom {

    private static final int FEWEST = 2, MOST = 6;
    /** How far apart or together the fingers go for one step. */
    private static final float STEP = 1.25f;

    private GridZoom() {
    }

    /** @param spread how far apart the fingers are, against where this step began */
    public static int columns(int now, float spread) {
        if (spread >= STEP) return Math.max(FEWEST, now - 1);
        if (spread <= 1 / STEP) return Math.max(now, Math.min(MOST, now + 1));
        return now;
    }
}
