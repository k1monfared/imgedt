package com.imgedt.editor.crop;

import android.graphics.Matrix;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.List;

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
    /** The perspective dials, in degrees, as seen on screen. */
    public float vertical, horizontal, shear;
    /** Perspective already settled: four dragged corners, or a tilt carried through a quarter turn. */
    Homography flat = Homography.identity();
    /** The settled correction and the dials as they were before the four corners, or null. */
    private Homography uncornered;
    private float[] unDials;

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
        clearPerspective();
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
                || mirrored
                || !warp().isIdentity();
    }

    // ------------------------------------------------------------- perspective

    /** The mirroring and quarter turns, which come before any perspective correction. */
    Homography upright() {
        return Homography.scale(mirrored ? -1 : 1, 1).then(Homography.rotate(orientation));
    }

    /** All the perspective correction: what was settled, then the three dials. */
    Homography warp() {
        return flat.then(Perspective.sliders(vertical, horizontal, shear,
                getOrientedWidth(), getOrientedHeight()));
    }

    void clearPerspective() {
        uncornered = null;
        flat = Homography.identity();
        vertical = horizontal = shear = 0;
    }

    /**
     * Turns by a quarter, keeping the correction on the photo as it turns. Vertical
     * and horizontal trade places. Shear has no dial that means the same after the
     * turn, so a sheared correction is settled as it stands.
     */
    void quarterTurn(int degrees) {
        Homography turn = Homography.rotate(degrees), back = Homography.rotate(-degrees);
        float side = degrees < 0 ? -1 : 1;
        if (shear == 0) {
            flat = back.then(flat).then(turn);
            float was = vertical;
            vertical = -side * horizontal;
            horizontal = side * was;
        } else {
            flat = back.then(warp()).then(turn);
            vertical = horizontal = shear = 0;
        }
        if (uncornered != null) {
            Homography under = uncornered.then(Perspective.sliders(unDials[0], unDials[1], unDials[2],
                    getOrientedWidth(), getOrientedHeight()));
            uncornered = back.then(under).then(turn);
            unDials = new float[4];
        }
        orientation = (orientation + degrees + 360) % 360;
    }

    /** Takes a four corner map on top of everything so far. */
    void cornered(Homography map) {
        if (uncornered == null) {
            uncornered = flat;
            unDials = new float[]{vertical, horizontal, shear, rotation};
        }
        flat = warp().then(map);
        vertical = horizontal = shear = 0;
    }

    boolean isCornered() {
        return uncornered != null;
    }

    /**
     * Takes the four corners away again. Dials turned since then keep their values.
     *
     * @return the rotation from before the corners, for the caller to turn back to
     */
    float uncorner() {
        if (uncornered == null) return 0;
        float roll = unDials[3];
        flat = uncornered;
        if (vertical == 0) vertical = unDials[0];
        if (horizontal == 0) horizontal = unDials[1];
        if (shear == 0) shear = unDials[2];
        uncornered = null;
        return roll;
    }

    // ------------------------------------------- keeping the frame inside the photo

    /**
     * The part of the photo in front of the viewer after the correction, as a
     * shape with no dents, in the space {@link #matrix} starts from.
     */
    private List<double[]> outline() {
        Homography warp = warp(), back = warp.inverse();
        double[] seen = back.apply(0, 0); // the middle is always in view
        double sign = Math.signum(warp.depth(seen[0], seen[1]));
        // Stop well short of the horizon, where the photo runs off to nowhere.
        double nearest = 0.1 * Math.abs(warp.depth(seen[0], seen[1]));
        double w = getOrientedWidth() / 2, h = getOrientedHeight() / 2;
        List<double[]> corners = new ArrayList<>();
        corners.add(new double[]{-w, -h});
        corners.add(new double[]{w, -h});
        corners.add(new double[]{w, h});
        corners.add(new double[]{-w, h});
        double x = sign * warpRow(warp, 0), y = sign * warpRow(warp, 1);
        double z = sign * warp.depth(0, 0) - nearest;
        List<double[]> out = new ArrayList<>();
        for (double[] p : clip(corners, x, y, -z)) out.add(warp.apply(p[0], p[1]));
        return out;
    }

    /** How fast the depth grows along x (axis 0) or y (axis 1). */
    private static double warpRow(Homography warp, int axis) {
        return warp.depth(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0) - warp.depth(0, 0);
    }

    /** The part of a shape where x * nx + y * ny is at least d. */
    private static List<double[]> clip(List<double[]> shape, double nx, double ny, double d) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < shape.size(); i++) {
            double[] a = shape.get(i), b = shape.get((i + 1) % shape.size());
            double da = a[0] * nx + a[1] * ny - d, db = b[0] * nx + b[1] * ny - d;
            if (da >= 0) out.add(a);
            if (da * db < 0) {
                double t = da / (da - db);
                out.add(new double[]{a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1])});
            }
        }
        return out;
    }

    /** The inward unit normal and offset of each side of a shape: nx, ny, d. */
    private static List<double[]> sides(List<double[]> shape) {
        double area = 0;
        for (int i = 0; i < shape.size(); i++) {
            double[] a = shape.get(i), b = shape.get((i + 1) % shape.size());
            area += a[0] * b[1] - b[0] * a[1];
        }
        double turn = Math.signum(area);
        List<double[]> sides = new ArrayList<>();
        for (int i = 0; i < shape.size(); i++) {
            double[] a = shape.get(i), b = shape.get((i + 1) % shape.size());
            double length = Math.hypot(b[0] - a[0], b[1] - a[1]);
            if (length < 1e-9) continue;
            double nx = -turn * (b[1] - a[1]) / length, ny = turn * (b[0] - a[0]) / length;
            sides.add(new double[]{nx, ny, nx * a[0] + ny * a[1]});
        }
        return sides;
    }

    /** The frame's corners and its middle, brought back to where the photo's outline is. */
    private double[][] inPhoto(RectF frame) {
        Matrix back = new Matrix();
        if (!matrix.invert(back)) return null;
        float[] p = {frame.left, frame.top, frame.right, frame.top,
                frame.right, frame.bottom, frame.left, frame.bottom, 0, 0};
        back.mapPoints(p);
        double[][] out = new double[5][];
        for (int i = 0; i < 5; i++) out[i] = new double[]{p[2 * i], p[2 * i + 1]};
        return out;
    }

    /**
     * True when no part of {@code frame} is off the photo. The frame is given from
     * the point the transform turns around, which is the middle of the crop frame.
     */
    public boolean covers(RectF frame) {
        double[][] in = inPhoto(frame);
        if (in == null) return false;
        double slack = 0.5 / scale;
        for (double[] side : sides(outline())) {
            for (int i = 0; i < 4; i++) {
                if (side[0] * in[i][0] + side[1] * in[i][1] < side[2] - slack) return false;
            }
        }
        return true;
    }

    /** Where the frame's middle may be for it to fit, once zoomed in by {@code grow}. */
    private static List<double[]> room(List<double[]> outline, double[][] in, double grow) {
        List<double[]> room = outline;
        for (double[] side : sides(outline)) {
            double reach = Double.MAX_VALUE;
            for (int i = 0; i < 4; i++) {
                reach = Math.min(reach, side[0] * (in[i][0] - in[4][0]) + side[1] * (in[i][1] - in[4][1]));
            }
            room = clip(room, side[0], side[1], side[2] - reach / grow - 1e-4);
        }
        return room;
    }

    /** The point of a shape, or inside it, nearest to the given one. */
    private static double[] nearest(List<double[]> shape, double[] to) {
        double area = 0;
        for (int i = 0; i < shape.size(); i++) {
            double[] a = shape.get(i), b = shape.get((i + 1) % shape.size());
            area += a[0] * b[1] - b[0] * a[1];
        }
        // A shape squeezed to a point or a line has no inside: its sides point nowhere.
        boolean inside = Math.abs(area) > 1e-3;
        for (double[] side : sides(shape)) inside &= side[0] * to[0] + side[1] * to[1] >= side[2] - 1e-6;
        if (inside) return to;
        double[] best = shape.get(0);
        for (int i = 0; i < shape.size(); i++) {
            double[] a = shape.get(i), b = shape.get((i + 1) % shape.size());
            double dx = b[0] - a[0], dy = b[1] - a[1], length = dx * dx + dy * dy;
            double t = length == 0 ? 0 : ((to[0] - a[0]) * dx + (to[1] - a[1]) * dy) / length;
            t = Math.max(0, Math.min(1, t));
            double[] p = {a[0] + t * dx, a[1] + t * dy};
            if (Math.hypot(p[0] - to[0], p[1] - to[1]) < Math.hypot(best[0] - to[0], best[1] - to[1])) best = p;
        }
        return best;
    }

    /** Zooms and moves the photo as little as needed to cover a frame of this size. */
    public void fit(float frameWidth, float frameHeight) {
        RectF frame = new RectF(-frameWidth / 2, -frameHeight / 2, frameWidth / 2, frameHeight / 2);
        double[][] in = inPhoto(frame);
        if (in == null) return;
        List<double[]> outline = outline();
        double grow = 1;
        List<double[]> room = room(outline, in, grow);
        if (room.isEmpty()) {
            double low = 1, high = 2;
            while (room(outline, in, high).isEmpty() && high < 1e4) high *= 2;
            for (int i = 0; i < 30; i++) {
                double half = (low + high) / 2;
                if (room(outline, in, half).isEmpty()) low = half;
                else high = half;
            }
            grow = high;
            room = room(outline, in, grow);
            if (room.isEmpty()) return;
            scale((float) grow, 0, 0);
        }
        double[] to = nearest(room, in[4]);
        float[] move = {(float) (to[0] - in[4][0]), (float) (to[1] - in[4][1])};
        if (Math.abs(move[0]) < 1e-3f && Math.abs(move[1]) < 1e-3f) return;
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

    // ------------------------------------------------------------------- flips

    public void flipHorizontal() {
        horizontal = -horizontal;
        shear = -shear;
        if (unDials != null) {
            unDials[1] = -unDials[1];
            unDials[2] = -unDials[2];
            unDials[3] = -unDials[3];
        }
        flip(-1, 1, 360);
        flippedH = !flippedH;
    }

    public void flipVertical() {
        vertical = -vertical;
        shear = -shear;
        if (unDials != null) {
            unDials[0] = -unDials[0];
            unDials[2] = -unDials[2];
            unDials[3] = -unDials[3];
        }
        flip(1, -1, 540);
        flippedV = !flippedV;
    }

    /**
     * Flips what is on screen. The turn and tilt come before the flip in the drawing
     * order, so they are mirrored along with it.
     */
    private void flip(int sx, int sy, int turn) {
        Homography mirror = Homography.scale(sx, sy);
        flat = mirror.then(flat).then(mirror);
        if (uncornered != null) uncornered = mirror.then(uncornered).then(mirror);
        mirrored = !mirrored;
        orientation = (turn - orientation) % 360;
        matrix.preScale(sx, sy);
        matrix.postScale(sx, sy);
        rotation = -rotation;
        x *= sx;
        y *= sy;
    }
}
