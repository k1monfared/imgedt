package com.imgedt.editor.paint;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

import com.imgedt.editor.Ui;

/**
 * Brush size chooser on the left edge of the Draw screen, like the original's: a wedge
 * that is thin at the bottom and wide at the top, with a thumb that slides along it.
 * While it is dragged, a dot of the brush's real size and color shows beside it.
 *
 * Only the wedge takes touches; the rest of the view lets them through to the photo.
 */
public class SizeSlider extends View {

    public interface Listener {
        void onSizeChanged(float fraction);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wedge = new Path();
    private final int strip;
    private final int pad;
    private float fraction = 0.12f;
    private boolean dragging;
    private float previewRadius;
    private int previewColor = 0xFFFFFFFF;
    private Listener listener;

    public SizeSlider(Context context) {
        super(context);
        strip = Ui.dp(context, 36);
        pad = Ui.dp(context, 18);
        setContentDescription("Brush size");
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public float getFraction() {
        return fraction;
    }

    public void setFraction(float f) {
        fraction = Math.max(0f, Math.min(1f, f));
        invalidate();
    }

    /** The brush dot shown while dragging: its radius on screen, in pixels, and its color. */
    public void setPreview(float radiusPx, int color) {
        previewRadius = radiusPx;
        previewColor = color;
        if (dragging) invalidate();
    }

    private float top() {
        return pad;
    }

    private float bottom() {
        return getHeight() - pad;
    }

    private float thumbY() {
        return bottom() - (bottom() - top()) * fraction;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = strip / 2f;
        float wide = Ui.dp(getContext(), 7);
        float thin = Ui.dp(getContext(), 1.5f);
        wedge.reset();
        wedge.moveTo(cx - wide, top());
        wedge.lineTo(cx + wide, top());
        wedge.lineTo(cx + thin, bottom());
        wedge.lineTo(cx - thin, bottom());
        wedge.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(dragging ? 0x99FFFFFF : 0x55FFFFFF);
        canvas.drawPath(wedge, paint);

        float y = thumbY();
        paint.setColor(0xFFFFFFFF);
        paint.setShadowLayer(Ui.dp(getContext(), 2), 0, 0, 0x80000000);
        canvas.drawCircle(cx, y, Ui.dp(getContext(), dragging ? 10 : 8), paint);
        paint.clearShadowLayer();

        if (dragging && previewRadius > 0) {
            float r = Math.min(previewRadius, (getWidth() - strip) / 2f - Ui.dp(getContext(), 4));
            float px = strip + Ui.dp(getContext(), 8) + r;
            paint.setColor(previewColor);
            canvas.drawCircle(px, y, Math.max(1, r), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Ui.dp(getContext(), 1));
            paint.setColor(0xCCFFFFFF);
            canvas.drawCircle(px, y, Math.max(1, r), paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    private void moveTo(float y) {
        float f = (bottom() - y) / Math.max(1, bottom() - top());
        f = Math.max(0f, Math.min(1f, f));
        if (f != fraction) {
            fraction = f;
            if (listener != null) listener.onSizeChanged(fraction);
        }
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (e.getX() > strip || e.getY() < top() - pad || e.getY() > bottom() + pad) return false;
                dragging = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                moveTo(e.getY());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return false;
                moveTo(e.getY());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) return false;
                dragging = false;
                invalidate();
                return true;
        }
        return false;
    }
}
