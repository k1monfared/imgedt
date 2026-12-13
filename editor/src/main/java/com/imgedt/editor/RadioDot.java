package com.imgedt.editor;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.TypedValue;
import android.view.View;

/**
 * Telegram's small round radio button: a colored ring, filled in the middle
 * when chosen. Used for the tint colors and the curve channels.
 */
public class RadioDot extends View {

    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float progress;
    private boolean checked;
    private ValueAnimator animator;
    private final float sizePx;

    public RadioDot(Context context, float sizeDp) {
        super(context);
        sizePx = dp(sizeDp);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(dp(2));
        fill.setStyle(Paint.Style.FILL);
        setColor(0xFFFFFFFF);
    }

    public void setColor(int color) {
        ring.setColor(color);
        fill.setColor(color);
        invalidate();
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean value, boolean animated) {
        if (value == checked && animator == null) {
            progress = value ? 1 : 0;
            invalidate();
            return;
        }
        checked = value;
        setSelected(value);
        if (animator != null) animator.cancel();
        if (!animated) {
            animator = null;
            progress = value ? 1 : 0;
            invalidate();
            return;
        }
        animator = ValueAnimator.ofFloat(progress, value ? 1 : 0);
        animator.setDuration(200);
        animator.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    float progress() {
        return progress;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (animator != null) animator.cancel();
        animator = null;
        progress = checked ? 1 : 0;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float outer = sizePx / 2f - ring.getStrokeWidth() / 2f;
        canvas.drawCircle(cx, cy, outer, ring);
        if (progress > 0) {
            canvas.drawCircle(cx, cy, (outer - dp(3)) * progress, fill);
        }
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
