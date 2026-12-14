package com.imgedt.editor.crop;

import android.graphics.Matrix;
import android.graphics.RectF;

/**
 * Holds the crop transform state: translation, scale, rotation, orientation, mirror.
 */
public class CropState {

    private static final float EPSILON = 0.00001f;

    public float width, height;
    public float x, y;
    public float scale;
    public float minimumScale;
    public float rotation; // free rotation (-90 to +90 degrees)
    public int orientation; // 0, 90, 180, 270
    public boolean mirrored;
    /** Which flips and quarter turns are in effect, for lighting their buttons. */
    public boolean flippedH, flippedV;
    public int quarterTurns;
    public final Matrix matrix = new Matrix();

    public CropState(float width, float height) {
        this.width = width;
        this.height = height;
        this.scale = 1.0f;
        this.minimumScale = 1.0f;
    }

    public float getOrientedWidth() {
        return orientation % 180 != 0 ? height : width;
    }

    public float getOrientedHeight() {
        return orientation % 180 != 0 ? width : height;
    }

    public void translate(float dx, float dy) {
        x += dx;
        y += dy;
        matrix.postTranslate(dx, dy);
    }

    public void scale(float s, float pivotX, float pivotY) {
        scale *= s;
        matrix.postScale(s, s, pivotX, pivotY);
    }

    public void rotate(float angle, float pivotX, float pivotY) {
        rotation += angle;
        matrix.postRotate(angle, pivotX, pivotY);
    }

    /**
     * Full reset: zeros everything including orientation and mirror.
     * Used by the Reset button.
     */
    public void reset(RectF cropRect) {
        orientation = 0;
        mirrored = false;
        resetTransform(cropRect);
    }

    /**
     * Partial reset: resets position, free rotation, and scale,
     * but preserves orientation and mirrored state.
     * Used after rotate90() and aspect ratio changes.
     */
    public void resetTransform(RectF cropRect) {
        x = 0;
        y = 0;
        rotation = 0;
        matrix.reset();

        updateMinimumScale(cropRect);
        scale = minimumScale;
        matrix.setScale(scale, scale);
    }

    public void updateMinimumScale(RectF cropRect) {
        if (cropRect == null) return;
        float ow = getOrientedWidth();
        float oh = getOrientedHeight();
        if (ow == 0 || oh == 0) return;

        float cropW = cropRect.width();
        float cropH = cropRect.height();
        minimumScale = Math.max(cropW / ow, cropH / oh);
    }

    public boolean hasChanges() {
        return Math.abs(x) > EPSILON
                || Math.abs(y) > EPSILON
                || Math.abs(scale - minimumScale) > EPSILON
                || Math.abs(rotation) > EPSILON
                || orientation != 0
                || mirrored;
    }

    // ------------------------------------------- keeping the frame inside the photo

    /**
     * True when no part of {@code frame} is off the photo. The frame is given from
     * the point the transform turns around, which is the middle of the crop frame.
     */
    public boolean covers(RectF frame) {
        RectF in = inPhoto(frame);
        if (in == null) return false;
        float slack = 0.5f / scale;
        float w = getOrientedWidth() / 2 + slack, h = getOrientedHeight() / 2 + slack;
        return in.left >= -w && in.right <= w && in.top >= -h && in.bottom <= h;
    }

    /** Zooms and moves the photo as little as needed to cover a frame of this size. */
    public void fit(float frameWidth, float frameHeight) {
        RectF frame = new RectF(-frameWidth / 2, -frameHeight / 2, frameWidth / 2, frameHeight / 2);
        RectF in = inPhoto(frame);
        if (in == null) return;
        float w = getOrientedWidth(), h = getOrientedHeight();
        float grow = Math.max(in.width() / w, in.height() / h);
        if (grow > 1) {
            scale(grow, 0, 0);
            in = inPhoto(frame);
        }
        float dx = in.left < -w / 2 ? -w / 2 - in.left : in.right > w / 2 ? w / 2 - in.right : 0;
        float dy = in.top < -h / 2 ? -h / 2 - in.top : in.bottom > h / 2 ? h / 2 - in.bottom : 0;
        if (dx == 0 && dy == 0) return;
        float[] move = {dx, dy};
        matrix.mapVectors(move);
        translate(-move[0], -move[1]);
    }

    /**
     * The furthest a frame being dragged from {@code from} towards {@code to} can go.
     * Each edge stops by itself, unless the shape is locked.
     */
    public RectF limit(RectF from, RectF to, boolean keepShape) {
        if (covers(to)) return new RectF(to);
        RectF out = new RectF(from);
        if (keepShape) return towards(out, to, true, true, true, true);
        out = towards(out, to, true, false, false, false);
        out = towards(out, to, false, true, false, false);
        out = towards(out, to, false, false, true, false);
        return towards(out, to, false, false, false, true);
    }

    /** {@code from} with the chosen edges moved towards {@code to} as far as is covered. */
    private RectF towards(RectF from, RectF to, boolean l, boolean t, boolean r, boolean b) {
        float low = 0, high = 1;
        RectF best = new RectF(from);
        for (int i = 0; i <= 16; i++) {
            float f = i == 0 ? 1 : (low + high) / 2;
            RectF at = new RectF(
                    l ? from.left + f * (to.left - from.left) : from.left,
                    t ? from.top + f * (to.top - from.top) : from.top,
                    r ? from.right + f * (to.right - from.right) : from.right,
                    b ? from.bottom + f * (to.bottom - from.bottom) : from.bottom);
            if (covers(at)) {
                best = at;
                if (i == 0) break;
                low = f;
            } else {
                high = f;
            }
        }
        return best;
    }

    /** The box around {@code frame} as it lies on the unscaled, untilted photo. */
    private RectF inPhoto(RectF frame) {
        Matrix back = new Matrix();
        if (!matrix.invert(back)) return null;
        RectF out = new RectF(frame);
        back.mapRect(out);
        return out;
    }

    // ------------------------------------------------------------------- flips

    public void flipHorizontal() {
        flip(-1, 1, 360);
        flippedH = !flippedH;
    }

    public void flipVertical() {
        flip(1, -1, 540);
        flippedV = !flippedV;
    }

    /**
     * Flips what is on screen. The turn and tilt come before the flip in the drawing
     * order, so they are mirrored along with it.
     */
    private void flip(int sx, int sy, int turn) {
        mirrored = !mirrored;
        orientation = (turn - orientation) % 360;
        matrix.preScale(sx, sy);
        matrix.postScale(sx, sy);
        rotation = -rotation;
        x *= sx;
        y *= sy;
    }
}
