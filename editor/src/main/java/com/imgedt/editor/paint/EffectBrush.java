package com.imgedt.editor.paint;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

import java.util.ArrayList;
import java.util.List;

/**
 * The blur and censor brushes. They change the photo itself rather than draw on it:
 * where they pass, the photo shows blurred, or as large squares. While drawing they
 * are shown from the screen's picture; when the Draw screen closes they are made part
 * of the photo, so adjustments and crops treat them like the rest of it.
 */
public final class EffectBrush {

    private EffectBrush() {
    }

    public static boolean isEffect(int brush) {
        return brush == DrawOp.Stroke.BLUR || brush == DrawOp.Stroke.CENSOR;
    }

    public static boolean isEffect(DrawOp op) {
        return op instanceof DrawOp.Stroke && isEffect(((DrawOp.Stroke) op).brush);
    }

    /** True when any of the operations is a blur or censor stroke. */
    public static boolean any(List<DrawOp> ops) {
        for (DrawOp op : ops) {
            if (isEffect(op)) return true;
        }
        return false;
    }

    /** The operations without the blur and censor strokes. */
    public static List<DrawOp> withoutEffects(List<DrawOp> ops) {
        List<DrawOp> out = new ArrayList<>();
        for (DrawOp op : ops) {
            if (!isEffect(op)) out.add(op);
        }
        return out;
    }

    /** The side of a censor square, in photo pixels: about a fortieth of the photo. */
    static float cellSize(int width, int height) {
        return Math.max(6f, Math.min(width, height) / 40f);
    }

    /** How far the blur brush is scaled down before it is spread, so the blur is strong. */
    static int blurDivisor(int width, int height) {
        return Math.max(1, Math.round(Math.min(width, height) / 48f));
    }

    /**
     * A paint that fills a stroke with {@code photo} blurred or in squares. The paint's
     * shader is in the photo's own pixels, so draw with a canvas set up for them.
     *
     * @param photo  the picture to take the effect from, at any size
     * @param width  the photo's size in the drawing's own pixels, which {@code photo} is stretched to
     */
    public static Paint paintFor(int brush, Bitmap photo, int width, int height) {
        Bitmap source;
        Matrix local = new Matrix();
        boolean smooth;
        if (brush == DrawOp.Stroke.CENSOR) {
            float cell = cellSize(width, height);
            int cw = Math.max(1, Math.round(width / cell)), ch = Math.max(1, Math.round(height / cell));
            source = average(photo, cw, ch);
            smooth = false;
        } else {
            int div = blurDivisor(width, height);
            int bw = Math.max(1, width / div), bh = Math.max(1, height / div);
            source = boxBlur(average(photo, bw, bh), 2, 3);
            smooth = true;
        }
        local.setScale((float) width / source.getWidth(), (float) height / source.getHeight());
        BitmapShader shader = new BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        shader.setLocalMatrix(local);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setFilterBitmap(smooth);
        p.setShader(shader);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        return p;
    }

    /** Draws one blur or censor stroke with a paint from {@link #paintFor}. */
    public static void draw(Canvas canvas, DrawOp.Stroke s, Paint paint) {
        if (s.pointCount() == 0) return;
        paint.setStrokeWidth(s.width);
        Path path = OverlayPainter.strokePath(s);
        canvas.drawPath(path, paint);
    }

    /**
     * The photo with the blur and censor strokes made part of it, in the order they
     * were drawn. An eraser stroke after them brings the photo back where it passes.
     *
     * @return a new bitmap, or {@code base} itself when there is nothing to do
     */
    public static Bitmap apply(Bitmap base, List<DrawOp> ops) {
        if (!any(ops)) return base;
        int w = base.getWidth(), h = base.getHeight();
        Bitmap out = base.copy(Bitmap.Config.ARGB_8888, true);
        Canvas c = new Canvas(out);
        Paint blur = null, censor = null, original = null;
        boolean effectSeen = false;
        for (DrawOp op : ops) {
            if (!(op instanceof DrawOp.Stroke)) continue;
            DrawOp.Stroke s = (DrawOp.Stroke) op;
            if (s.brush == DrawOp.Stroke.BLUR) {
                if (blur == null) blur = paintFor(DrawOp.Stroke.BLUR, base, w, h);
                draw(c, s, blur);
                effectSeen = true;
            } else if (s.brush == DrawOp.Stroke.CENSOR) {
                if (censor == null) censor = paintFor(DrawOp.Stroke.CENSOR, base, w, h);
                draw(c, s, censor);
                effectSeen = true;
            } else if (s.brush == DrawOp.Stroke.ERASER && effectSeen) {
                if (original == null) {
                    original = new Paint(Paint.ANTI_ALIAS_FLAG);
                    original.setShader(new BitmapShader(base, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
                    original.setStyle(Paint.Style.STROKE);
                    original.setStrokeCap(Paint.Cap.ROUND);
                    original.setStrokeJoin(Paint.Join.ROUND);
                }
                draw(c, s, original);
            }
        }
        return out;
    }

    /** {@code photo} shrunk to {@code w} by {@code h}, each pixel the average of what it covers. */
    static Bitmap average(Bitmap photo, int w, int h) {
        Bitmap at = photo;
        // Halving step by step averages every pixel, where one big step would skip most.
        while (at.getWidth() / 2 >= w && at.getHeight() / 2 >= h && at.getWidth() > 1 && at.getHeight() > 1) {
            Bitmap half = Bitmap.createScaledBitmap(at, Math.max(1, at.getWidth() / 2),
                    Math.max(1, at.getHeight() / 2), true);
            if (at != photo) at.recycle();
            at = half;
        }
        Bitmap out = Bitmap.createScaledBitmap(at, w, h, true);
        if (at != photo && at != out) at.recycle();
        return out;
    }

    /** A box blur of {@code radius} pixels, run {@code passes} times, which comes close to a Gaussian. */
    static Bitmap boxBlur(Bitmap in, int radius, int passes) {
        int w = in.getWidth(), h = in.getHeight();
        int[] px = new int[w * h];
        in.getPixels(px, 0, w, 0, 0, w, h);
        int[] tmp = new int[w * h];
        for (int i = 0; i < passes; i++) {
            blurLine(px, tmp, w, h, radius, true);
            blurLine(tmp, px, w, h, radius, false);
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(px, 0, w, 0, 0, w, h);
        return out;
    }

    /** One direction of a box blur, clamping at the edges. */
    static void blurLine(int[] src, int[] dst, int w, int h, int r, boolean across) {
        int lines = across ? h : w, length = across ? w : h;
        int span = r * 2 + 1;
        for (int line = 0; line < lines; line++) {
            long a = 0, red = 0, g = 0, b = 0;
            for (int k = -r; k <= r; k++) {
                int c = src[index(line, clamp(k, length), w, across)];
                a += c >>> 24;
                red += (c >> 16) & 0xFF;
                g += (c >> 8) & 0xFF;
                b += c & 0xFF;
            }
            for (int i = 0; i < length; i++) {
                dst[index(line, i, w, across)] = (int) (a / span) << 24 | (int) (red / span) << 16
                        | (int) (g / span) << 8 | (int) (b / span);
                int out = src[index(line, clamp(i - r, length), w, across)];
                int in = src[index(line, clamp(i + r + 1, length), w, across)];
                a += (in >>> 24) - (out >>> 24);
                red += ((in >> 16) & 0xFF) - ((out >> 16) & 0xFF);
                g += ((in >> 8) & 0xFF) - ((out >> 8) & 0xFF);
                b += (in & 0xFF) - (out & 0xFF);
            }
        }
    }

    private static int clamp(int i, int length) {
        return i < 0 ? 0 : i >= length ? length - 1 : i;
    }

    private static int index(int line, int i, int w, boolean across) {
        return across ? line * w + i : i * w + line;
    }
}
