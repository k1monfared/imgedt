package com.imgedt.editor.ocr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import com.imgedt.editor.Ui;

import java.util.ArrayList;
import java.util.List;

/**
 * The photo with the text selection on top. Drag on the photo to draw a box, drag
 * inside it to move it, drag a corner to size it and the round knob above it to turn
 * it. Two fingers turn and size it too. What the reader found is outlined.
 */
public class OcrView extends View {

    public interface Listener {
        void onBoxChanged(TextBox box);
    }

    private static final int NONE = 0, NEW = 1, MOVE = 2, CORNER = 3, TURN = 4, TWO = 5;

    private Bitmap bitmap;
    /** The photo's size in the pixels the box is measured in (may be larger than {@link #bitmap}). */
    private int photoW, photoH;
    private final Matrix toScreen = new Matrix();
    private final Matrix toPhoto = new Matrix();
    private TextBox box;
    private List<float[]> found = new ArrayList<>();
    private Listener listener;

    private int mode = NONE;
    private int corner = -1;
    private float downX, downY, lastX, lastY;
    private TextBox startBox;
    private float startAngle, startSpan;

    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint dim = new Paint();
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint foundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint foundFill = new Paint(Paint.ANTI_ALIAS_FLAG);

    public OcrView(Context c) {
        super(c);
        dim.setColor(0x99000000);
        edge.setStyle(Paint.Style.STROKE);
        edge.setColor(0xFFFFFFFF);
        edge.setStrokeWidth(dp(2));
        dot.setColor(0xFFFFFFFF);
        foundPaint.setStyle(Paint.Style.STROKE);
        foundPaint.setColor(Ui.ACCENT);
        foundPaint.setStrokeWidth(dp(1.5f));
        foundFill.setColor(Ui.ACCENT & 0x33FFFFFF);
    }

    public void setListener(Listener l) {
        listener = l;
    }

    /** The picture shown, for a photo of {@code photoW} by {@code photoH} pixels. */
    public void setPhoto(Bitmap shown, int photoW, int photoH) {
        bitmap = shown;
        this.photoW = photoW;
        this.photoH = photoH;
        fit();
        invalidate();
    }

    public TextBox getBox() {
        return box == null ? null : box.copy();
    }

    public void setBox(TextBox b) {
        box = b == null ? null : b.copy();
        invalidate();
        if (listener != null) listener.onBoxChanged(getBox());
    }

    /** Outlines of the parts the reader found, four corners each in photo pixels. */
    public void setFound(List<float[]> quads) {
        found = quads == null ? new ArrayList<>() : new ArrayList<>(quads);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        fit();
    }

    private void fit() {
        toScreen.reset();
        if (photoW <= 0 || photoH <= 0 || getWidth() == 0) return;
        float pad = dp(24);
        float s = Math.min((getWidth() - 2 * pad) / photoW, (getHeight() - 2 * pad) / photoH);
        toScreen.setScale(s, s);
        toScreen.postTranslate((getWidth() - photoW * s) / 2f, (getHeight() - photoH * s) / 2f);
        toScreen.invert(toPhoto);
    }

    private float scale() {
        float[] v = new float[9];
        toScreen.getValues(v);
        return v[Matrix.MSCALE_X] == 0 ? 1 : v[Matrix.MSCALE_X];
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (bitmap == null) return;
        canvas.save();
        canvas.concat(toScreen);
        canvas.scale((float) photoW / bitmap.getWidth(), (float) photoH / bitmap.getHeight());
        canvas.drawBitmap(bitmap, 0, 0, bitmapPaint);
        canvas.restore();

        for (float[] q : found) {
            Path p = path(q);
            canvas.drawPath(p, foundFill);
            canvas.drawPath(p, foundPaint);
        }
        if (box == null) return;
        float[] c = box.corners();
        Path outline = path(c);
        Path outside = new Path();
        outside.setFillType(Path.FillType.EVEN_ODD);
        RectF photo = new RectF(0, 0, photoW, photoH);
        toScreen.mapRect(photo);
        outside.addRect(photo, Path.Direction.CW);
        outside.addPath(outline);
        canvas.drawPath(outside, dim);
        canvas.drawPath(outline, edge);
        float[] pts = screen(c);
        for (int i = 0; i < 4; i++) canvas.drawCircle(pts[2 * i], pts[2 * i + 1], dp(7), dot);
        float[] top = screen(box.toWorld(0, -box.height / 2f));
        float[] knob = screen(box.knob(dp(32) / scale()));
        canvas.drawLine(top[0], top[1], knob[0], knob[1], edge);
        canvas.drawCircle(knob[0], knob[1], dp(11), dot);
        // A small turning arrow on the knob.
        Paint arrow = new Paint(Paint.ANTI_ALIAS_FLAG);
        arrow.setStyle(Paint.Style.STROKE);
        arrow.setStrokeWidth(dp(1.8f));
        arrow.setColor(0xFF000000);
        float r = dp(5.5f);
        canvas.drawArc(new RectF(knob[0] - r, knob[1] - r, knob[0] + r, knob[1] + r), -60, 270, false, arrow);
    }

    private Path path(float[] quad) {
        float[] s = screen(quad);
        Path p = new Path();
        p.moveTo(s[0], s[1]);
        for (int i = 1; i < 4; i++) p.lineTo(s[2 * i], s[2 * i + 1]);
        p.close();
        return p;
    }

    private float[] screen(float[] photoPts) {
        float[] out = photoPts.clone();
        toScreen.mapPoints(out);
        return out;
    }

    private float[] photo(float x, float y) {
        float[] p = {x, y};
        toPhoto.mapPoints(p);
        return p;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (bitmap == null) return false;
        float s = scale();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downX = lastX = e.getX();
                downY = lastY = e.getY();
                float[] p = photo(e.getX(), e.getY());
                mode = NEW;
                if (box != null) {
                    float[] k = box.knob(dp(32) / s);
                    float kdx = k[0] - p[0], kdy = k[1] - p[1];
                    corner = box.cornerNear(p[0], p[1], dp(28) / s);
                    if (kdx * kdx + kdy * kdy <= sq(dp(26) / s)) mode = TURN;
                    else if (corner >= 0) mode = CORNER;
                    else if (box.contains(p[0], p[1])) mode = MOVE;
                }
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
                if (e.getPointerCount() == 2 && box != null) {
                    mode = TWO;
                    startBox = box.copy();
                    startAngle = angle(e);
                    startSpan = Math.max(1f, span(e));
                }
                return true;
            case MotionEvent.ACTION_MOVE: {
                float[] p = photo(e.getX(), e.getY());
                if (mode == NEW) {
                    if (Math.hypot(e.getX() - downX, e.getY() - downY) < dp(8)) return true;
                    float[] d = photo(downX, downY);
                    box = clamp(TextBox.spanning(d[0], d[1], p[0], p[1]));
                } else if (mode == MOVE) {
                    float[] a = photo(lastX, lastY);
                    box.cx += p[0] - a[0];
                    box.cy += p[1] - a[1];
                } else if (mode == CORNER) {
                    box.dragCorner(corner, p[0], p[1], dp(24) / s);
                } else if (mode == TURN) {
                    box.turnTowards(p[0], p[1]);
                } else if (mode == TWO && e.getPointerCount() >= 2) {
                    float f = span(e) / startSpan;
                    box = startBox.copy();
                    box.width = Math.max(dp(24) / s, startBox.width * f);
                    box.height = Math.max(dp(24) / s, startBox.height * f);
                    box.angle = TextBox.snap(startBox.angle + angle(e) - startAngle);
                }
                lastX = e.getX();
                lastY = e.getY();
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP:
                if (mode == TWO) mode = NONE;
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (mode != NONE && box != null && listener != null) listener.onBoxChanged(getBox());
                mode = NONE;
                return true;
            default:
                return true;
        }
    }

    /** A new box starts inside the photo. */
    private TextBox clamp(TextBox b) {
        float[] c = b.corners();
        float l = Math.max(0, Math.min(c[0], c[4])), r = Math.min(photoW, Math.max(c[0], c[4]));
        float t = Math.max(0, Math.min(c[1], c[5])), btm = Math.min(photoH, Math.max(c[1], c[5]));
        return TextBox.spanning(l, t, Math.max(l + 1, r), Math.max(t + 1, btm));
    }

    private static float angle(MotionEvent e) {
        return (float) Math.toDegrees(Math.atan2(e.getY(1) - e.getY(0), e.getX(1) - e.getX(0)));
    }

    private static float span(MotionEvent e) {
        return (float) Math.hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0));
    }

    private static float sq(float v) {
        return v * v;
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
