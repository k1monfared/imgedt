package com.imgedt.editor.ocr;

/**
 * Pinch zoom on the text screen, along one axis: a screen point is
 * {@code zoom * fitted + shift}. Plain math, tested on the computer.
 */
final class ZoomMath {

    private ZoomMath() {
    }

    /**
     * The shift that keeps the spot that was under the fingers at {@code startFocus},
     * with the start zoom and shift, under them now at {@code focus} with {@code zoom}.
     */
    static float shift(float startFocus, float startShift, float startZoom, float focus, float zoom) {
        float fitted = (startFocus - startShift) / startZoom;
        return focus - zoom * fitted;
    }

    /** Keeps the zoomed view over the screen: no shift at full view, no gap at the edges. */
    static float clamp(float shift, float zoom, float size) {
        return Math.max(size * (1 - zoom), Math.min(0, shift));
    }
}
