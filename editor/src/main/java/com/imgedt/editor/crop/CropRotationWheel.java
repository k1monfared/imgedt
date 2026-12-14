package com.imgedt.editor.crop;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

/**
 * The control for rotating and the perspective dials: a ruler with a mark every 5 degrees that slides under
 * a fixed blue needle, with the angle written above it. The marks between zero and
 * the needle are blue. Turns from -90 to +90 degrees.
 */
public class CropRotationWheel extends View {

    public interface Listener {
        void onRotationStarted();
        void onRotationChanged(float angle);
        void onRotationEnded(float angle);
    }

    static final float MAX_ANGLE = 90f;
    private static final int STEP = 5;
    /** How far the finger, and the ruler with it, travels for one degree. */
    private static final float DP_PER_DEGREE = 5.2f;
    private static final int BLUE = 0xFF51BDF3;

    private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float angle;
    private float range = MAX_ANGLE;
    private float lastX;
    private Listener listener;

    public CropRotationWheel(Context context) {
        super(context);
        mark.setStrokeCap(Paint.Cap.ROUND);
        label.setColor(Color.WHITE);
        label.setTextSize(dp(14));
        label.setTextAlign(Paint.Align.CENTER);
        setContentDescription("Rotate");
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** How far the dial turns each way, and what it is for. */
    void setRange(float degrees, String name) {
        range = degrees;
        setContentDescription(name);
        setAngle(angle);
    }

    public float getAngle() {
        return angle;
    }

    public void setAngle(float value) {
        angle = clamp(value);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = event.getX();
                if (listener != null) listener.onRotationStarted();
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                turnBy((lastX - event.getX()) / dp(DP_PER_DEGREE));
                lastX = event.getX();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (listener != null) listener.onRotationEnded(angle);
                announceForAccessibility(readout());
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    /** Turns by the given degrees, with a tick felt at each mark passed and at the ends. */
    private void turnBy(float degrees) {
        float next = clamp(angle + degrees);
        if (next == angle) return;
        boolean passedMark = Math.floor(angle / STEP) != Math.floor(next / STEP);
        if (passedMark || Math.abs(next) == range) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        setAngle(next);
        if (listener != null) listener.onRotationChanged(angle);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float middle = getWidth() / 2f;
        float line = getHeight() / 2f;
        float reach = Math.max(1f, middle - dp(16));

        for (int degrees = -(int) range; degrees <= range; degrees += STEP) {
            float offset = (degrees - angle) * dp(DP_PER_DEGREE);
            float away = Math.abs(offset) / reach;
            if (away >= 1f) continue;
            boolean turned = degrees >= Math.min(0f, angle) && degrees <= Math.max(0f, angle)
                    && angle != 0f;
            mark.setColor(turned ? BLUE : Color.WHITE);
            mark.setAlpha(Math.round(255 * (1f - away * away)));
            mark.setStrokeWidth(dp(degrees == 0 ? 2f : 1f));
            float half = dp(degrees == 0 ? 8 : 5);
            canvas.drawLine(middle + offset, line - half, middle + offset, line + half, mark);
        }

        mark.setColor(BLUE);
        mark.setStrokeWidth(dp(2.5f));
        canvas.drawLine(middle, line - dp(10), middle, line + dp(10), mark);
        canvas.drawText(readout(), middle, dp(14), label);
    }

    private String readout() {
        float shown = Math.abs(angle) < 0.05f ? 0f : angle;
        return String.format(Locale.US, "%.1f\u00ba", shown);
    }

    private float clamp(float value) {
        return Math.max(-range, Math.min(range, value));
    }

    private float dp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }
}
