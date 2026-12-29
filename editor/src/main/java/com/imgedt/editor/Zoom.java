package com.imgedt.editor;

/** Zooming about a point. */
final class Zoom {

    private Zoom() {
    }

    /**
     * The translation, along one axis, that leaves whatever is under {@code focus}
     * where it is when the scale changes from {@code from} to {@code to}.
     *
     * @param center where the middle of the view is when it isn't translated
     * @param shift  its translation now
     */
    /** Below this, a pinch that ends counts as fully zoomed out. */
    static final float SNAP_OUT = 1.1f;

    /**
     * Where a pinch settles when the fingers lift: all the way out when it is nearly
     * out, so a photo is never left at 98% and can be swiped again.
     */
    static float settle(float zoom) {
        return zoom < SNAP_OUT ? 1f : zoom;
    }

    static float shift(float focus, float center, float shift, float from, float to) {
        return focus - center - (focus - center - shift) * to / from;
    }
}
