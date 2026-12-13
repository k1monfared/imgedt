package com.imgedt.editor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;

/**
 * A slider drawn like Telegram's photo editor seek bar: a thin gray track, a white
 * fill from zero (or from the middle for values that go both ways, with a tick there)
 * and a small white thumb. The thumb moves only when it is dragged, so a tap on the
 * track or a scroll of the list never changes a value by accident.
 */
public class ToolSlider extends View {

    public interface Listener {
        void onValueChanged(ToolSlider slider, int value, boolean fromUser);
    }

    private static final int TRACK = 0xFF4D4D4D;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int thumbRadius;
    private final int trackHeight;
    private final int touchSlop;
    private int min;
    private int max = 100;
    private int value;
    private boolean centered;
    private boolean dragging;
    private float dragOffset;
    private Listener listener;

    public ToolSlider(Context context) {
        super(context);
        thumbRadius = Ui.dp(context, 8);
        trackHeight = Ui.dp(context, 2);
        touchSlop = Ui.dp(context, 20);
        setFocusable(true);
    }

    /** Sets the range. Centered sliders fill from the middle of the range. */
    public void setRange(int min, int max, boolean centered) {
        this.min = min;
        this.max = Math.max(min + 1, max);
        this.centered = centered;
        value = clamp(value);
        invalidate();
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public int getValue() {
        return value;
    }

    public int getMin() {
        return min;
    }

    public int getMax() {
        return max;
    }

    public boolean isDragging() {
        return dragging;
    }

    public void setValue(int v) {
        int c = clamp(v);
        if (c == value) return;
        value = c;
        invalidate();
        if (listener != null) listener.onValueChanged(this, value, false);
    }

    private int clamp(int v) {
        return Math.max(min, Math.min(max, v));
    }

    private float left() {
        return getPaddingLeft() + thumbRadius;
    }

    private float width() {
        return Math.max(1, getWidth() - getPaddingLeft() - getPaddingRight() - thumbRadius * 2);
    }

    /** Where the thumb's center sits for a value, in view pixels. */
    float xFor(int v) {
        return left() + width() * (v - min) / (float) (max - min);
    }

    int valueAt(float x) {
        float f = (x - left()) / width();
        return clamp(Math.round(min + f * (max - min)));
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int h = resolveSize(Ui.dp(getContext(), 40), heightMeasureSpec);
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cy = getHeight() / 2f;
        float l = left();
        float r = l + width();
        float half = trackHeight / 2f;
        paint.setColor(TRACK);
        canvas.drawRect(l, cy - half, r, cy + half, paint);

        float zero = centered ? xFor(min + (max - min) / 2) : l;
        float x = xFor(value);
        paint.setColor(0xFFFFFFFF);
        canvas.drawRect(Math.min(zero, x), cy - half, Math.max(zero, x), cy + half, paint);
        if (centered) {
            float tick = Ui.dp(getContext(), 3);
            canvas.drawRect(zero - half, cy - tick, zero + half, cy + tick, paint);
        }
        canvas.drawCircle(x, cy, dragging ? thumbRadius * 1.15f : thumbRadius, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float thumb = xFor(value);
                if (Math.abs(e.getX() - thumb) > touchSlop + thumbRadius) return false;
                dragging = true;
                dragOffset = e.getX() - thumb;
                ViewParent p = getParent();
                if (p != null) p.requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return false;
                int v = valueAt(e.getX() - dragOffset);
                if (v != value) {
                    value = v;
                    invalidate();
                    if (listener != null) listener.onValueChanged(this, value, true);
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) return false;
                dragging = false;
                ViewParent p = getParent();
                if (p != null) p.requestDisallowInterceptTouchEvent(false);
                invalidate();
                return true;
        }
        return dragging;
    }
}
