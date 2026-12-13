package com.imgedt.editor.crop;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

/**
 * The straightening wheel, drawn and dragged like Telegram's CropRotationWheel:
 * ticks every 5 degrees on a turning drum that fades at its edges, the turned
 * part in blue, a blue marker in the middle and the angle written above it.
 * Turns from -45 to +45 degrees.
 */
public class CropRotationWheel extends View {

    public interface Listener {
        void onRotationChanged(float angle);
        void onRotationEnded(float angle);
    }

    static final float MAX_ANGLE = 45f;
    private static final float DELTA_ANGLE = 5f;
    private static final int BLUE = 0xFF51BDF3;

    private final Paint whitePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bluePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tempRect = new RectF();

    private float angle = 0;
    private float prevX;
    private String degreesText = "0.0º";
    private Listener listener;

    public CropRotationWheel(Context context) {
        super(context);
        whitePaint.setColor(Color.WHITE);
        bluePaint.setColor(BLUE);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(dp(14));
        setContentDescription("Straighten");
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public float getAngle() {
        return angle;
    }

    public void setAngle(float value) {
        angle = Math.max(-MAX_ANGLE, Math.min(MAX_ANGLE, value));
        float shown = Math.abs(angle) < 0.099f ? Math.abs(angle) : angle;
        degreesText = String.format(Locale.US, "%.1fº", shown);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        float x = ev.getX();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                prevX = x;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float density = getResources().getDisplayMetrics().density;
                float next = angle + (float) ((prevX - x) / density / Math.PI / 1.65f);
                next = Math.max(-MAX_ANGLE, Math.min(MAX_ANGLE, next));
                if (Math.abs(next - angle) > 0.001f) {
                    if (Math.abs(next) < 0.05f) next = 0;
                    if (Math.floor(angle / 2.5f) != Math.floor(next / 2.5f)
                            || (Math.abs(Math.abs(next) - MAX_ANGLE) < 0.001f
                            && Math.abs(Math.abs(angle) - MAX_ANGLE) >= 0.001f)) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    setAngle(next);
                    if (listener != null) listener.onRotationChanged(angle);
                    prevX = x;
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (listener != null) listener.onRotationEnded(angle);
                announceForAccessibility(degreesText);
                return true;
        }
        return super.onTouchEvent(ev);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();

        float turned = -angle * 2;
        float delta = turned % DELTA_ANGLE;
        int segments = (int) Math.floor(turned / DELTA_ANGLE);

        for (int i = 0; i < 16; i++) {
            int a = i;
            Paint paint = (a < segments || (a == 0 && delta < 0)) ? bluePaint : whitePaint;
            drawLine(canvas, a, delta, width, height, a == segments || (a == 0 && segments == -1), paint);
            if (i != 0) {
                a = -i;
                paint = a > segments ? bluePaint : whitePaint;
                drawLine(canvas, a, delta, width, height, a == segments + 1, paint);
            }
        }

        bluePaint.setAlpha(255);
        tempRect.set((width - dp(2.5f)) / 2f, (height - dp(22)) / 2f,
                (width + dp(2.5f)) / 2f, (height + dp(22)) / 2f);
        canvas.drawRoundRect(tempRect, dp(2), dp(2), bluePaint);

        float tx = (width - textPaint.measureText(degreesText)) / 2f;
        canvas.drawText(degreesText, tx, dp(14), textPaint);
    }

    private void drawLine(Canvas canvas, int i, float delta, int width, int height,
                          boolean center, Paint paint) {
        float radius = width / 2f - dp(70);
        if (radius <= 0) return;
        double a = 90 - (i * DELTA_ANGLE + delta);
        float val = (float) (radius * Math.cos(Math.toRadians(a)));
        float x = width / 2f + val;
        float f = Math.abs(val) / radius;
        int alpha = Math.min(255, Math.max(0, (int) ((1f - f * f) * 255)));
        if (center) paint = bluePaint;
        paint.setAlpha(alpha);
        float w = center ? 4 : 2;
        float h = center ? dp(16) : dp(12);
        canvas.drawRect(x - w / 2, (height - h) / 2, x + w / 2, (height + h) / 2, paint);
    }

    private float dp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }
}
