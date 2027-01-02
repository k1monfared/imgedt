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
 * The photo with the text boxes on top. Drag on the photo to draw a box, drag inside
 * it to move it, drag a corner to size it and the round knob above it to turn it.
 * Several boxes can be kept: the one being changed is bright, the others are numbered.
 * Two fingers zoom in and move the photo. What the reader found is outlined.
 */
public class OcrView extends View {

    public interface Listener {
        /** The boxes or the one being changed (-1 for none) changed. */
        void onBoxesChanged(int count, int active);
    }

    private static final int NONE = 0, NEW = 1, MOVE = 2, CORNER = 3, TURN = 4, ZOOM = 5;
    static final float MAX_ZOOM = 8f;

    private Bitmap bitmap;
    /** The photo's size in the pixels the boxes are measured in (may be larger than {@link #bitmap}). */
    private int photoW, photoH;
    private final Matrix fit = new Matrix();
    private final Matrix toScreen = new Matrix();
    private final Matrix toPhoto = new Matrix();
    /** The person's zoom on top of the fitted photo: screen = zoom * fitted + shift. */
    private float zoom = 1f, shiftX, shiftY;

    private final List<TextBox> boxes = new ArrayList<>();
    private int active = -1;
    private List<float[]> found = new ArrayList<>();
    private float[] highlight;
    private Listener listener;

    private int mode = NONE;
    private int corner = -1;
    private float downX, downY, lastX, lastY;
    private float startZoom, startSpan, startShiftX, startShiftY, startFocusX, startFocusY;

    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint dim = new Paint();
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint quiet = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint number = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint numberBack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint foundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint foundFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint highlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public OcrView(Context c) {
        super(c);
        dim.setColor(0x80000000);
        edge.setStyle(Paint.Style.STROKE);
        edge.setColor(0xFFFFFFFF);
        edge.setStrokeWidth(dp(2));
        quiet.setStyle(Paint.Style.STROKE);
        quiet.setColor(0xCCFFFFFF);
        quiet.setStrokeWidth(dp(1.5f));
        quiet.setPathEffect(new android.graphics.DashPathEffect(new float[]{dp(6), dp(4)}, 0));
        dot.setColor(0xFFFFFFFF);
        arrow.setStyle(Paint.Style.STROKE);
        arrow.setStrokeWidth(dp(1.8f));
        arrow.setColor(0xFF000000);
        number.setColor(0xFF000000);
        number.setTextSize(dp(12));
        number.setTextAlign(Paint.Align.CENTER);
        number.setFakeBoldText(true);
        numberBack.setColor(0xFFFFFFFF);
        foundPaint.setStyle(Paint.Style.STROKE);
        foundPaint.setColor(Ui.ACCENT);
        foundPaint.setStrokeWidth(dp(1.5f));
        foundFill.setColor(Ui.ACCENT & 0x33FFFFFF);
        highlightPaint.setStyle(Paint.Style.STROKE);
        highlightPaint.setColor(0xFFFFD54F);
        highlightPaint.setStrokeWidth(dp(3));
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

    /** Copies of every box, in the order they were drawn. */
    public List<TextBox> getBoxes() {
        List<TextBox> out = new ArrayList<>();
        for (TextBox b : boxes) out.add(b.copy());
        return out;
    }

    public int getActive() {
        return active;
    }

    /** The box being changed, or null. */
    public TextBox getBox() {
        return active < 0 ? null : boxes.get(active).copy();
    }

    /** Puts {@code b} in place of the box being changed, or adds it when there is none. */
    public void setBox(TextBox b) {
        if (b == null) {
            removeActive();
            return;
        }
        if (active < 0) {
            boxes.add(b.copy());
            active = boxes.size() - 1;
        } else {
            boxes.set(active, b.copy());
        }
        changed();
    }

    /** Keeps the box being changed and lets the next drag draw a new one. */
    public void startAnother() {
        active = -1;
        changed();
    }

    public void removeActive() {
        if (active >= 0) boxes.remove(active);
        active = boxes.isEmpty() ? -1 : boxes.size() - 1;
        changed();
    }

    public void clearBoxes() {
        boxes.clear();
        active = -1;
        changed();
    }

    /** Outlines of the parts the reader found, four corners each in photo pixels. */
    public void setFound(List<float[]> quads) {
        found = quads == null ? new ArrayList<>() : new ArrayList<>(quads);
        invalidate();
    }

    /** One outline drawn strongly, such as a saved reading's box, or null. */
    public void setHighlight(float[] quad) {
        highlight = quad;
        invalidate();
    }

    private void changed() {
        invalidate();
        if (listener != null) listener.onBoxesChanged(boxes.size(), active);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        fit();
    }

    private void fit() {
        fit.reset();
        if (photoW <= 0 || photoH <= 0 || getWidth() == 0) return;
        float pad = dp(24);
        float s = Math.min((getWidth() - 2 * pad) / photoW, (getHeight() - 2 * pad) / photoH);
        fit.setScale(s, s);
        fit.postTranslate((getWidth() - photoW * s) / 2f, (getHeight() - photoH * s) / 2f);
        update();
    }

    private void update() {
        toScreen.set(fit);
        toScreen.postScale(zoom, zoom);
        toScreen.postTranslate(shiftX, shiftY);
        toScreen.invert(toPhoto);
        invalidate();
    }

    /** Back to the whole photo. */
    public void resetZoom() {
        zoom = 1f;
        shiftX = shiftY = 0;
        update();
    }

    public float getZoom() {
        return zoom;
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
        if (highlight != null) canvas.drawPath(path(highlight), highlightPaint);
        if (active >= 0) {
            // Dim around the box being changed, so it stands out.
            Path outside = new Path();
            outside.setFillType(Path.FillType.EVEN_ODD);
            RectF photo = new RectF(0, 0, photoW, photoH);
            toScreen.mapRect(photo);
            outside.addRect(photo, Path.Direction.CW);
            outside.addPath(path(boxes.get(active).corners()));
            canvas.drawPath(outside, dim);
        }
        for (int i = 0; i < boxes.size(); i++) {
            TextBox b = boxes.get(i);
            float[] c = b.corners();
            canvas.drawPath(path(c), i == active ? edge : quiet);
            if (boxes.size() > 1) {
                // The box's number, just outside its top left corner.
                float off = dp(13) / scale();
                float[] at = screen(b.toWorld(-b.width / 2f - off, -b.height / 2f - off));
                canvas.drawCircle(at[0], at[1], dp(9), numberBack);
                canvas.drawText(String.valueOf(i + 1), at[0], at[1] + dp(4.2f), number);
            }
            if (i != active) continue;
            float[] pts = screen(c);
            for (int k = 0; k < 4; k++) canvas.drawCircle(pts[2 * k], pts[2 * k + 1], dp(7), dot);
            float[] top = screen(b.toWorld(0, -b.height / 2f));
            float[] knob = screen(b.knob(dp(32) / scale()));
            canvas.drawLine(top[0], top[1], knob[0], knob[1], edge);
            canvas.drawCircle(knob[0], knob[1], dp(11), dot);
            float r = dp(5.5f);
            canvas.drawArc(new RectF(knob[0] - r, knob[1] - r, knob[0] + r, knob[1] + r), -60, 270, false, arrow);
        }
    }

    private Path path(float[] quad) {
        float[] s = screen(quad);
        Path p = new Path();
        p.moveTo(s[0], s[1]);
        for (int i = 1; i < s.length / 2; i++) p.lineTo(s[2 * i], s[2 * i + 1]);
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
                if (active >= 0) {
                    TextBox box = boxes.get(active);
                    float[] k = box.knob(dp(32) / s);
                    float kdx = k[0] - p[0], kdy = k[1] - p[1];
                    corner = box.cornerNear(p[0], p[1], dp(28) / s);
                    if (kdx * kdx + kdy * kdy <= sq(dp(26) / s)) mode = TURN;
                    else if (corner >= 0) mode = CORNER;
                    else if (box.contains(p[0], p[1])) mode = MOVE;
                }
                if (mode == NEW) {
                    // A touch inside a kept box picks it to change.
                    for (int i = boxes.size() - 1; i >= 0; i--) {
                        if (i != active && boxes.get(i).contains(p[0], p[1])) {
                            active = i;
                            mode = MOVE;
                            changed();
                            break;
                        }
                    }
                }
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
                if (e.getPointerCount() == 2) {
                    // A box being drawn by the first finger is dropped: two fingers zoom.
                    if (mode == NEW && pendingNew) {
                        if (replaced != null) boxes.set(active, replaced);
                        else removeActive();
                    }
                    pendingNew = false;
                    mode = ZOOM;
                    startZoom = zoom;
                    startShiftX = shiftX;
                    startShiftY = shiftY;
                    startSpan = Math.max(1f, span(e));
                    startFocusX = (e.getX(0) + e.getX(1)) / 2f;
                    startFocusY = (e.getY(0) + e.getY(1)) / 2f;
                }
                return true;
            case MotionEvent.ACTION_MOVE: {
                float[] p = photo(e.getX(), e.getY());
                if (mode == NEW) {
                    if (Math.hypot(e.getX() - downX, e.getY() - downY) < dp(8)) return true;
                    float[] d = photo(downX, downY);
                    TextBox b = clamp(TextBox.spanning(d[0], d[1], p[0], p[1]));
                    if (!pendingNew) {
                        // A drag off the box draws it anew; after +, it draws another one.
                        if (active >= 0) {
                            replaced = boxes.get(active);
                            boxes.set(active, b);
                        } else {
                            replaced = null;
                            boxes.add(b);
                            active = boxes.size() - 1;
                        }
                        pendingNew = true;
                    } else {
                        boxes.set(active, b);
                    }
                } else if (mode == MOVE) {
                    float[] a = photo(lastX, lastY);
                    TextBox box = boxes.get(active);
                    box.cx += p[0] - a[0];
                    box.cy += p[1] - a[1];
                } else if (mode == CORNER) {
                    boxes.get(active).dragCorner(corner, p[0], p[1], dp(24) / s);
                } else if (mode == TURN) {
                    boxes.get(active).turnTowards(p[0], p[1]);
                } else if (mode == ZOOM && e.getPointerCount() >= 2) {
                    float fx = (e.getX(0) + e.getX(1)) / 2f, fy = (e.getY(0) + e.getY(1)) / 2f;
                    float z = Math.max(1f, Math.min(MAX_ZOOM, startZoom * span(e) / startSpan));
                    shiftX = ZoomMath.shift(startFocusX, startShiftX, startZoom, fx, z);
                    shiftY = ZoomMath.shift(startFocusY, startShiftY, startZoom, fy, z);
                    zoom = z;
                    shiftX = ZoomMath.clamp(shiftX, zoom, getWidth());
                    shiftY = ZoomMath.clamp(shiftY, zoom, getHeight());
                    update();
                    return true;
                }
                lastX = e.getX();
                lastY = e.getY();
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP:
                if (mode == ZOOM) mode = NONE;
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (mode != NONE && mode != ZOOM) changed();
                pendingNew = false;
                mode = NONE;
                return true;
            default:
                return true;
        }
    }

    /** Set while a drag is drawing a box, and the box it took the place of, if any. */
    private boolean pendingNew;
    private TextBox replaced;

    /** A new box starts inside the photo. */
    private TextBox clamp(TextBox b) {
        float[] c = b.corners();
        float l = Math.max(0, Math.min(c[0], c[4])), r = Math.min(photoW, Math.max(c[0], c[4]));
        float t = Math.max(0, Math.min(c[1], c[5])), btm = Math.min(photoH, Math.max(c[1], c[5]));
        return TextBox.spanning(l, t, Math.max(l + 1, r), Math.max(t + 1, btm));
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
