package com.imgedt.editor.ocr;

/**
 * The selection on the text screen: a rectangle in photo pixels that can be moved,
 * resized from its corners and turned to lie along a slanted line of text.
 *
 * Plain math with no Android classes, so it can be tested on the computer.
 * Angles are in degrees, clockwise, as on the screen.
 */
public final class TextBox {

    /** Corners in order: top left, top right, bottom right, bottom left (before turning). */
    private static final float[] SX = {-1, 1, 1, -1};
    private static final float[] SY = {-1, -1, 1, 1};
    /** Within this many degrees of a quarter turn, the box settles on it. */
    static final float SNAP_DEGREES = 3f;

    public float cx, cy, width, height, angle;

    public TextBox(float cx, float cy, float width, float height, float angle) {
        this.cx = cx;
        this.cy = cy;
        this.width = width;
        this.height = height;
        this.angle = angle;
    }

    /** The box that two opposite points span, not turned. */
    public static TextBox spanning(float x1, float y1, float x2, float y2) {
        return new TextBox((x1 + x2) / 2f, (y1 + y2) / 2f, Math.abs(x2 - x1), Math.abs(y2 - y1), 0);
    }

    public TextBox copy() {
        return new TextBox(cx, cy, width, height, angle);
    }

    /** Eight numbers: x and y of each corner, in the order of {@link #SX}. */
    public float[] corners() {
        float[] out = new float[8];
        for (int i = 0; i < 4; i++) {
            float[] p = toWorld(SX[i] * width / 2f, SY[i] * height / 2f);
            out[2 * i] = p[0];
            out[2 * i + 1] = p[1];
        }
        return out;
    }

    /** A point of the box's own frame (centre at 0, not turned) in photo pixels. */
    public float[] toWorld(float lx, float ly) {
        double a = Math.toRadians(angle);
        float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
        return new float[]{cx + lx * cos - ly * sin, cy + lx * sin + ly * cos};
    }

    /** A point in photo pixels in the box's own frame. */
    public float[] toLocal(float x, float y) {
        double a = Math.toRadians(angle);
        float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
        float dx = x - cx, dy = y - cy;
        return new float[]{dx * cos + dy * sin, -dx * sin + dy * cos};
    }

    public boolean contains(float x, float y) {
        float[] l = toLocal(x, y);
        return Math.abs(l[0]) <= width / 2f && Math.abs(l[1]) <= height / 2f;
    }

    /** The corner within {@code reach} of the point, or -1. */
    public int cornerNear(float x, float y, float reach) {
        float[] c = corners();
        int best = -1;
        float bestD = reach * reach;
        for (int i = 0; i < 4; i++) {
            float dx = c[2 * i] - x, dy = c[2 * i + 1] - y;
            float d = dx * dx + dy * dy;
            if (d <= bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    /** Where the turning knob sits: above the middle of the top edge, {@code gap} away. */
    public float[] knob(float gap) {
        return toWorld(0, -height / 2f - gap);
    }

    /** Drags corner {@code i} to the point, keeping the opposite corner where it is. */
    public void dragCorner(int i, float x, float y, float minSide) {
        int o = (i + 2) % 4;
        float[] fixed = toWorld(SX[o] * width / 2f, SY[o] * height / 2f);
        double a = Math.toRadians(angle);
        float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
        float dx = x - fixed[0], dy = y - fixed[1];
        float lx = dx * cos + dy * sin, ly = -dx * sin + dy * cos;
        width = Math.max(minSide, lx * SX[i]);
        height = Math.max(minSide, ly * SY[i]);
        float hx = SX[i] * width / 2f, hy = SY[i] * height / 2f;
        cx = fixed[0] + hx * cos - hy * sin;
        cy = fixed[1] + hx * sin + hy * cos;
    }

    /** Turns the box so the knob points from the centre towards the point. */
    public void turnTowards(float x, float y) {
        float deg = (float) Math.toDegrees(Math.atan2(x - cx, -(y - cy)));
        angle = snap(deg);
    }

    /** An angle in (-180, 180], settled on a quarter turn when close to one. */
    public static float snap(float deg) {
        float a = normalize(deg);
        float quarter = Math.round(a / 90f) * 90f;
        if (Math.abs(a - quarter) <= SNAP_DEGREES) a = normalize(quarter);
        return a;
    }

    static float normalize(float deg) {
        float a = deg % 360f;
        if (a <= -180f) a += 360f;
        if (a > 180f) a -= 360f;
        return a;
    }

    /**
     * How much to enlarge the upright copy that is read: small text reads better
     * larger, but the copy stays under {@code maxSide}.
     */
    public static float readScale(float width, float height, float minShort, float maxScale, float maxSide) {
        float shortSide = Math.max(1f, Math.min(width, height));
        float k = Math.max(1f, Math.min(maxScale, minShort / shortSide));
        float longSide = Math.max(width, height) * k;
        if (longSide > maxSide) k *= maxSide / longSide;
        return k;
    }

    /**
     * A point of the upright copy, read at scale {@code k}, back in photo pixels.
     * The copy is {@code width * k} by {@code height * k}, with the box's top edge at its top.
     */
    public float[] fromCopy(float qx, float qy, float k) {
        return toWorld(qx / k - width / 2f, qy / k - height / 2f);
    }
}
