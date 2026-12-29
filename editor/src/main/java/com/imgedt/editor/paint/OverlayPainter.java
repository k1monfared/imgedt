package com.imgedt.editor.paint;

import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.util.List;

/**
 * Draws {@link DrawOp}s onto a canvas whose matrix maps photo pixels to canvas
 * pixels. The same code renders the on-screen preview and the full-size layer.
 */
public final class OverlayPainter {

    private OverlayPainter() {
    }

    /**
     * @param deviceScale canvas pixels per photo pixel; used for effects that ignore
     *                    the canvas matrix (the neon glow radius)
     */
    public static void drawAll(Canvas canvas, List<DrawOp> ops, float deviceScale) {
        for (DrawOp op : ops) draw(canvas, op, deviceScale);
    }

    public static void draw(Canvas canvas, DrawOp op, float deviceScale) {
        if (op instanceof DrawOp.Stroke) {
            drawStroke(canvas, (DrawOp.Stroke) op, deviceScale);
        } else if (op instanceof DrawOp.Shape) {
            drawShape(canvas, (DrawOp.Shape) op);
        } else if (op instanceof DrawOp.Text) {
            drawText(canvas, (DrawOp.Text) op);
        } else if (op instanceof DrawOp.Sticker) {
            drawSticker(canvas, (DrawOp.Sticker) op);
        }
    }

    // ----------------------------------------------------------------- strokes

    static Path strokePath(DrawOp.Stroke s) {
        Path path = new Path();
        int n = s.pointCount();
        if (n == 0) return path;
        path.moveTo(s.x(0), s.y(0));
        if (n == 1) {
            path.lineTo(s.x(0) + 0.01f, s.y(0));
            return path;
        }
        for (int i = 1; i < n - 1; i++) {
            float mx = (s.x(i) + s.x(i + 1)) / 2f;
            float my = (s.y(i) + s.y(i + 1)) / 2f;
            path.quadTo(s.x(i), s.y(i), mx, my);
        }
        path.lineTo(s.x(n - 1), s.y(n - 1));
        return path;
    }

    private static Paint strokePaint(int color, float width) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(width);
        p.setColor(color);
        return p;
    }

    private static void drawStroke(Canvas canvas, DrawOp.Stroke s, float deviceScale) {
        if (s.pointCount() == 0) return;
        // Blur and censor change the photo, not the drawing layer: see EffectBrush.
        if (EffectBrush.isEffect(s.brush)) return;
        Path path = strokePath(s);
        switch (s.brush) {
            case DrawOp.Stroke.MARKER: {
                Paint p = strokePaint(s.color, s.width * 1.6f);
                p.setAlpha(Math.round(Color.alpha(s.color) * 0.5f));
                p.setStrokeCap(Paint.Cap.SQUARE);
                canvas.drawPath(path, p);
                break;
            }
            case DrawOp.Stroke.NEON: {
                Paint glow = strokePaint(s.color, s.width);
                float radius = Math.max(1f, s.width * 0.9f * deviceScale);
                glow.setMaskFilter(new BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL));
                canvas.drawPath(path, glow);
                canvas.drawPath(path, strokePaint(Color.WHITE, s.width * 0.35f));
                break;
            }
            case DrawOp.Stroke.ERASER: {
                Paint p = strokePaint(Color.BLACK, s.width);
                p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
                canvas.drawPath(path, p);
                break;
            }
            case DrawOp.Stroke.ARROW: {
                Paint p = strokePaint(s.color, s.width);
                canvas.drawPath(path, p);
                drawArrowHeadForStroke(canvas, s, p);
                break;
            }
            default:
                canvas.drawPath(path, strokePaint(s.color, s.width));
        }
    }

    private static void drawArrowHeadForStroke(Canvas canvas, DrawOp.Stroke s, Paint p) {
        int n = s.pointCount();
        if (n < 2) return;
        float ex = s.lastX(), ey = s.lastY();
        float headLen = Math.max(s.width * 4f, 12f);
        // Direction from a point roughly one arrowhead back along the line
        float sx = s.x(0), sy = s.y(0);
        for (int i = n - 2; i >= 0; i--) {
            float dx = ex - s.x(i), dy = ey - s.y(i);
            if (dx * dx + dy * dy >= headLen * headLen) {
                sx = s.x(i);
                sy = s.y(i);
                break;
            }
        }
        drawArrowHead(canvas, sx, sy, ex, ey, headLen, p);
    }

    private static void drawArrowHead(Canvas canvas, float sx, float sy, float ex, float ey,
                                      float headLen, Paint p) {
        double angle = Math.atan2(ey - sy, ex - sx);
        double spread = Math.toRadians(28);
        Path head = new Path();
        head.moveTo((float) (ex - headLen * Math.cos(angle - spread)),
                (float) (ey - headLen * Math.sin(angle - spread)));
        head.lineTo(ex, ey);
        head.lineTo((float) (ex - headLen * Math.cos(angle + spread)),
                (float) (ey - headLen * Math.sin(angle + spread)));
        canvas.drawPath(head, p);
    }

    // ------------------------------------------------------------------ shapes

    static Path starPath(RectF r) {
        Path path = new Path();
        float cx = r.centerX(), cy = r.centerY();
        float rx = r.width() / 2f, ry = r.height() / 2f;
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float k = (i % 2 == 0) ? 1f : 0.42f;
            float x = cx + (float) Math.cos(a) * rx * k;
            float y = cy + (float) Math.sin(a) * ry * k;
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
        return path;
    }

    private static void drawShape(Canvas canvas, DrawOp.Shape s) {
        Paint p = strokePaint(s.color, s.width);
        if (s.type == DrawOp.Shape.ARROW) {
            canvas.drawLine(s.x0, s.y0, s.x1, s.y1, p);
            drawArrowHead(canvas, s.x0, s.y0, s.x1, s.y1, Math.max(s.width * 4f, 12f), p);
            return;
        }
        if (s.filled) p.setStyle(Paint.Style.FILL_AND_STROKE);
        RectF r = new RectF(Math.min(s.x0, s.x1), Math.min(s.y0, s.y1),
                Math.max(s.x0, s.x1), Math.max(s.y0, s.y1));
        switch (s.type) {
            case DrawOp.Shape.ELLIPSE:
                canvas.drawOval(r, p);
                break;
            case DrawOp.Shape.STAR:
                canvas.drawPath(starPath(r), p);
                break;
            default:
                float radius = Math.min(s.width, Math.min(r.width(), r.height()) / 4f);
                canvas.drawRoundRect(r, radius, radius, p);
        }
    }

    // ---------------------------------------------------------------- entities

    /** Picks black or white, whichever reads better against {@code color}. */
    public static int contrastColor(int color) {
        double lum = 0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color);
        return lum > 160 ? Color.BLACK : Color.WHITE;
    }

    static Typeface typeface(int font) {
        switch (font) {
            case DrawOp.Text.FONT_SERIF:
                return Typeface.create(Typeface.SERIF, Typeface.BOLD);
            case DrawOp.Text.FONT_MONO:
                return Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
            case DrawOp.Text.FONT_CONDENSED:
                return Typeface.create("sans-serif-condensed", Typeface.BOLD);
            default:
                return Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
        }
    }

    @SuppressWarnings("deprecation")
    static StaticLayout layout(DrawOp.Text t, TextPaint paint) {
        paint.setTextSize(t.size);
        paint.setTypeface(typeface(t.font));
        String text = t.text.isEmpty() ? " " : t.text;
        float width = 0;
        for (String line : text.split("\n", -1)) {
            width = Math.max(width, paint.measureText(line));
        }
        Layout.Alignment alignment = t.align < 0 ? Layout.Alignment.ALIGN_NORMAL
                : t.align > 0 ? Layout.Alignment.ALIGN_OPPOSITE : Layout.Alignment.ALIGN_CENTER;
        return new StaticLayout(text, paint, (int) Math.ceil(width) + 1, alignment, 1f, 0f, false);
    }

    /** Unrotated size of an entity in photo pixels: {width, height}. */
    public static float[] measure(DrawOp.Entity e) {
        if (e instanceof DrawOp.Text) {
            DrawOp.Text t = (DrawOp.Text) e;
            StaticLayout l = layout(t, new TextPaint(Paint.ANTI_ALIAS_FLAG));
            float pad = framePadding(t);
            return new float[]{l.getWidth() + pad * 2, l.getHeight() + pad * 2};
        }
        DrawOp.Sticker s = (DrawOp.Sticker) e;
        Paint p = new Paint();
        p.setTextSize(s.size);
        Paint.FontMetrics fm = p.getFontMetrics();
        return new float[]{p.measureText(s.emoji), fm.descent - fm.ascent};
    }

    private static float framePadding(DrawOp.Text t) {
        return t.style == DrawOp.Text.STYLE_FRAME || t.style == DrawOp.Text.STYLE_SOFT_FRAME
                ? t.size * 0.35f : t.size * 0.1f;
    }

    private static void applyEntityTransform(Canvas canvas, DrawOp.Entity e) {
        canvas.translate(e.cx, e.cy);
        canvas.rotate(e.rotation);
        if (e.mirrored) canvas.scale(-1, 1);
    }

    private static void drawText(Canvas canvas, DrawOp.Text t) {
        if (t.text.trim().isEmpty()) return;
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        StaticLayout layout = layout(t, paint);
        float pad = framePadding(t);
        float w = layout.getWidth(), h = layout.getHeight();

        canvas.save();
        applyEntityTransform(canvas, t);
        canvas.translate(-w / 2f, -h / 2f);

        switch (t.style) {
            case DrawOp.Text.STYLE_FRAME:
            case DrawOp.Text.STYLE_SOFT_FRAME: {
                Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
                boolean soft = t.style == DrawOp.Text.STYLE_SOFT_FRAME;
                bg.setColor(soft ? 0x80000000 : t.color);
                RectF r = new RectF(-pad, -pad * 0.6f, w + pad, h + pad * 0.6f);
                canvas.drawRoundRect(r, pad, pad, bg);
                paint.setColor(soft ? t.color : contrastColor(t.color));
                layout.draw(canvas);
                break;
            }
            case DrawOp.Text.STYLE_OUTLINE: {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeWidth(t.size * 0.14f);
                paint.setColor(contrastColor(t.color));
                layout.draw(canvas);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(t.color);
                layout.draw(canvas);
                break;
            }
            default:
                paint.setColor(t.color);
                paint.setShadowLayer(t.size * 0.06f, 0, t.size * 0.02f, 0x66000000);
                layout.draw(canvas);
        }
        canvas.restore();
    }

    private static void drawSticker(Canvas canvas, DrawOp.Sticker s) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(s.size);
        p.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = p.getFontMetrics();
        canvas.save();
        applyEntityTransform(canvas, s);
        canvas.drawText(s.emoji, 0, -(fm.ascent + fm.descent) / 2f, p);
        canvas.restore();
    }

    /** True if photo point (x, y) falls on the entity, with {@code slop} extra margin. */
    public static boolean hitTest(DrawOp.Entity e, float x, float y, float slop) {
        float[] size = measure(e);
        double a = Math.toRadians(-e.rotation);
        float dx = x - e.cx, dy = y - e.cy;
        float lx = (float) (dx * Math.cos(a) - dy * Math.sin(a));
        float ly = (float) (dx * Math.sin(a) + dy * Math.cos(a));
        return Math.abs(lx) <= size[0] / 2f + slop && Math.abs(ly) <= size[1] / 2f + slop;
    }
}
