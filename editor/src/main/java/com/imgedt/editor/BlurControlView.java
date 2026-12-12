package com.imgedt.editor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;

import com.imgedt.editor.filter.FilterParams;

/**
 * Sits over the photo preview while the blur tool is open and shows where the
 * photo stays sharp. Drag to move, pinch to resize, twist to rotate (linear).
 *
 * Positions are stored in {@link FilterParams} as fractions of the photo: the
 * center as (x / width, y / height) and sizes as a fraction of the width, which
 * is how the blur shader measures them.
 */
public class BlurControlView extends View {

    public interface Listener {
        void onBlurChanged();
    }

    private FilterParams params;
    private Listener listener;
    private boolean active;

    private float lastX, lastY;
    private float startDist, startAngle, startSize, startFalloff, startBlurAngle;
    private boolean pinching;

    private final Paint solid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dashed = new Paint(Paint.ANTI_ALIAS_FLAG);

    public BlurControlView(Context context) {
        super(context);
        solid.setStyle(Paint.Style.STROKE);
        solid.setColor(0xE6FFFFFF);
        solid.setStrokeWidth(dp(1.5f));
        solid.setShadowLayer(dp(2), 0, 0, 0x80000000);
        dashed.set(solid);
        dashed.setPathEffect(new DashPathEffect(new float[]{dp(6), dp(5)}, 0));
        setLayerType(LAYER_TYPE_SOFTWARE, null); // shadow layer on lines
    }

    public void setParams(FilterParams params) {
        this.params = params;
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** Shows the guides and takes touches only while the blur tool is open. */
    public void setActive(boolean active) {
        this.active = active;
        invalidate();
    }

    public boolean isActive() {
        return active;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!active || params == null || params.blurType == FilterParams.BLUR_OFF) return;
        float w = getWidth(), h = getHeight();
        float cx = params.blurCenterX * w, cy = params.blurCenterY * h;
        float inner = params.blurSize * w;
        float outer = (params.blurSize + params.blurFalloff) * w;

        if (params.blurType == FilterParams.BLUR_RADIAL) {
            canvas.drawCircle(cx, cy, inner, solid);
            canvas.drawCircle(cx, cy, outer, dashed);
        } else {
            float len = (float) Math.hypot(w, h);
            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate((float) Math.toDegrees(params.blurAngle));
            canvas.drawLine(-len, -inner, len, -inner, solid);
            canvas.drawLine(-len, inner, len, inner, solid);
            canvas.drawLine(-len, -outer, len, -outer, dashed);
            canvas.drawLine(-len, outer, len, outer, dashed);
            canvas.restore();
        }
        canvas.drawCircle(cx, cy, dp(5), solid);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!active || params == null || params.blurType == FilterParams.BLUR_OFF) return false;
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pinching = false;
                lastX = e.getX();
                lastY = e.getY();
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (e.getPointerCount() == 2) {
                    pinching = true;
                    startDist = distance(e);
                    startAngle = angle(e);
                    startSize = params.blurSize;
                    startFalloff = params.blurFalloff;
                    startBlurAngle = params.blurAngle;
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (pinching && e.getPointerCount() >= 2) {
                    float k = startDist > 0 ? distance(e) / startDist : 1f;
                    params.blurSize = clamp(startSize * k, 0.02f, 1.5f);
                    params.blurFalloff = clamp(startFalloff * k, 0.02f, 1f);
                    if (params.blurType == FilterParams.BLUR_LINEAR) {
                        params.blurAngle = startBlurAngle + (angle(e) - startAngle);
                    }
                } else if (!pinching) {
                    params.blurCenterX = clamp(params.blurCenterX + (e.getX() - lastX) / w, 0f, 1f);
                    params.blurCenterY = clamp(params.blurCenterY + (e.getY() - lastY) / h, 0f, 1f);
                    lastX = e.getX();
                    lastY = e.getY();
                }
                invalidate();
                if (listener != null) listener.onBlurChanged();
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                if (e.getPointerCount() == 2) {
                    // Continue dragging with the finger that stays down
                    int remaining = e.getActionIndex() == 0 ? 1 : 0;
                    lastX = e.getX(remaining);
                    lastY = e.getY(remaining);
                    pinching = false;
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                pinching = false;
                return true;
        }
        return super.onTouchEvent(e);
    }

    private static float distance(MotionEvent e) {
        return (float) Math.hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0));
    }

    private static float angle(MotionEvent e) {
        return (float) Math.atan2(e.getY(1) - e.getY(0), e.getX(1) - e.getX(0));
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
