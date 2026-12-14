package com.imgedt.app.gallery;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;

/**
 * A handle on the right edge of the gallery for fast scrolling, like the ones in
 * photo apps: it shows while the grid scrolls, can be dragged to jump anywhere, and
 * while dragged shows the month and year of the photos under it.
 *
 * It sits over the grid's right edge. Touches that don't start on the handle fall
 * through to the grid.
 */
public class DateScroller extends View {

    public interface Host {
        /** Number of photos. */
        int count();

        /** How many photos fit on screen, to know when a handle is worth showing. */
        int visibleCount();

        /** Index of the first photo on screen. */
        int firstVisible();

        /** Scrolls so the photo at {@code position} is at the top. */
        void scrollTo(int position);

        /** The label for the photo at {@code position}, such as "March 2024". */
        String labelFor(int position);
    }

    private static final long HIDE_DELAY_MS = 1500;

    private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubblePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path arrow = new Path();
    private final float handleW, handleH, edge;

    private Host host;
    private float fraction;
    private boolean dragging;
    private float grabOffset;
    private float alpha;
    private ValueAnimator fade;
    private final Runnable hide = () -> fadeTo(0f);

    public DateScroller(Context context) {
        super(context);
        handleW = dp(40);
        handleH = dp(44);
        edge = dp(4);
        handlePaint.setColor(0xFF2C2C2E);
        arrowPaint.setColor(0xFFFFFFFF);
        arrowPaint.setStyle(Paint.Style.FILL);
        bubblePaint.setColor(0xFF2C2C2E);
        textPaint.setColor(0xFFFFFFFF);
        textPaint.setTextSize(dp(15));
        textPaint.setFakeBoldText(true);
        textPaint.setTextAlign(Paint.Align.RIGHT);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setHost(Host host) {
        this.host = host;
    }

    /** Call when the grid scrolls, so the handle follows and shows for a moment. */
    public void onScrolled() {
        if (dragging || host == null) return;
        if (!worthShowing()) {
            fadeTo(0f);
            return;
        }
        fraction = fractionFor(host.firstVisible(), host.count(), host.visibleCount());
        showNow();
        removeCallbacks(hide);
        postDelayed(hide, HIDE_DELAY_MS);
        invalidate();
    }

    private boolean worthShowing() {
        // Whenever there is something to scroll to.
        return host != null && host.count() > host.visibleCount() && host.visibleCount() > 0;
    }

    /** Where the handle sits (0 top, 1 bottom) for the first photo on screen. */
    static float fractionFor(int first, int count, int visible) {
        int scrollable = count - visible;
        if (scrollable <= 0) return 0f;
        return Math.max(0f, Math.min(1f, first / (float) scrollable));
    }

    /** The photo to scroll to when the handle is at {@code fraction}. */
    static int positionFor(float fraction, int count, int visible) {
        int scrollable = Math.max(0, count - visible);
        float f = Math.max(0f, Math.min(1f, fraction));
        return Math.min(Math.max(0, count - 1), Math.round(f * scrollable));
    }

    private float track() {
        return getHeight() - handleH - edge * 2;
    }

    private float handleTop() {
        return edge + fraction * track();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (host == null) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                if (alpha < 0.5f || !worthShowing()) return false;
                float top = handleTop();
                boolean onHandle = e.getX() >= getWidth() - handleW - dp(16)
                        && e.getY() >= top - dp(12) && e.getY() <= top + handleH + dp(12);
                if (!onHandle) return false;
                dragging = true;
                grabOffset = e.getY() - top;
                removeCallbacks(hide);
                fadeTo(1f);
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return false;
                if (track() > 0) {
                    fraction = Math.max(0f, Math.min(1f, (e.getY() - grabOffset - edge) / track()));
                }
                host.scrollTo(positionFor(fraction, host.count(), host.visibleCount()));
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) return false;
                dragging = false;
                postDelayed(hide, HIDE_DELAY_MS);
                invalidate();
                return true;
        }
        return false;
    }

    /**
     * Shows the handle at once. This runs on every scroll frame, so it must not start
     * an animation: restarting a fade each frame keeps the handle nearly invisible.
     */
    private void showNow() {
        if (fade != null) fade.cancel();
        alpha = 1f;
    }

    private void fadeTo(float target) {
        if (fade != null) fade.cancel();
        if (alpha == target) return;
        fade = ValueAnimator.ofFloat(alpha, target);
        fade.setDuration(target > alpha ? 120 : 250);
        fade.addUpdateListener(a -> {
            alpha = (float) a.getAnimatedValue();
            invalidate();
        });
        fade.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(hide);
        if (fade != null) fade.cancel();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (alpha <= 0f || host == null) return;
        int a = Math.round(alpha * 255);
        float top = handleTop();
        float right = getWidth() - edge;
        float left = right - handleW;

        // The handle: a rounded pill with an up and a down arrow.
        handlePaint.setAlpha(a);
        rect.set(left, top, right, top + handleH);
        canvas.drawRoundRect(rect, handleH / 2f, handleH / 2f, handlePaint);
        arrowPaint.setAlpha(a);
        float cx = (left + right) / 2f, cy = top + handleH / 2f, s = dp(5);
        arrow.reset();
        arrow.moveTo(cx - s, cy - dp(3));
        arrow.lineTo(cx + s, cy - dp(3));
        arrow.lineTo(cx, cy - dp(3) - s);
        arrow.close();
        arrow.moveTo(cx - s, cy + dp(3));
        arrow.lineTo(cx + s, cy + dp(3));
        arrow.lineTo(cx, cy + dp(3) + s);
        arrow.close();
        canvas.drawPath(arrow, arrowPaint);

        // While dragged: the month and year of the photos under the handle.
        if (dragging) {
            String label = host.labelFor(positionFor(fraction, host.count(), host.visibleCount()));
            if (label != null && !label.isEmpty()) {
                float textW = textPaint.measureText(label);
                float bh = dp(36);
                float br = left - dp(12);
                float bl = br - textW - dp(32);
                float bt = cy - bh / 2f;
                bubblePaint.setAlpha(a);
                rect.set(bl, bt, br, bt + bh);
                canvas.drawRoundRect(rect, bh / 2f, bh / 2f, bubblePaint);
                textPaint.setAlpha(a);
                canvas.drawText(label, br - dp(16), com.imgedt.editor.Label.baseline(textPaint, cy), textPaint);
            }
        }
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
