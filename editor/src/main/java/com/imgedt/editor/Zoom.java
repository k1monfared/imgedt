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
    static float shift(float focus, float center, float shift, float from, float to) {
        return focus - center - (focus - center - shift) * to / from;
    }
}
