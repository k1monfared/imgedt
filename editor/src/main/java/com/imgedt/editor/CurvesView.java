package com.imgedt.editor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;

import com.imgedt.editor.filter.CurveChannel;

/**
 * Edits one tone curve. Five points sit at fixed input levels (blacks, shadows,
 * midtones, highlights, whites); dragging up or down anywhere in a point's column
 * moves that point.
 */
public class CurvesView extends View {

    public interface Listener {
        void onCurveChanged();
    }

    private CurveChannel curve;
    private int curveColor = Color.WHITE;
    private Listener listener;
    private int activePoint = -1;
    private float startY, startValue;

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint curvePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    public CurvesView(Context context) {
        super(context);
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setColor(0x40FFFFFF);
        gridPaint.setStrokeWidth(dp(1));
        gridPaint.setPathEffect(new DashPathEffect(new float[]{dp(4), dp(4)}, 0));
        curvePaint.setStyle(Paint.Style.STROKE);
        curvePaint.setStrokeWidth(dp(2));
        pointPaint.setStyle(Paint.Style.FILL);
        labelPaint.setColor(0xB0FFFFFF);
        labelPaint.setTextSize(dp(11));
        labelPaint.setTextAlign(Paint.Align.CENTER);
    }

    public void setCurve(CurveChannel curve, int color) {
        this.curve = curve;
        this.curveColor = color;
        invalidate();
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    private float left() {
        return dp(20);
    }

    private float right() {
        return getWidth() - dp(20);
    }

    private float top() {
        return dp(10);
    }

    private float bottom() {
        return getHeight() - dp(20);
    }

    private float xFor(float in) {
        return left() + (right() - left()) * in;
    }

    private float yFor(float out) {
        return bottom() - (bottom() - top()) * out;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (curve == null) return;
        float l = left(), r = right(), t = top(), b = bottom();
        canvas.drawRect(l, t, r, b, gridPaint);
        for (int i = 1; i < CurveChannel.POINT_COUNT - 1; i++) {
            float x = xFor(CurveChannel.INPUTS[i]);
            canvas.drawLine(x, t, x, b, gridPaint);
            float y = yFor(CurveChannel.INPUTS[i]);
            canvas.drawLine(l, y, r, y, gridPaint);
        }

        path.reset();
        int steps = 64;
        for (int i = 0; i <= steps; i++) {
            float in = i / (float) steps;
            float x = xFor(in), y = yFor(curve.evaluate(in));
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        curvePaint.setColor(curveColor);
        canvas.drawPath(path, curvePaint);

        pointPaint.setColor(curveColor);
        for (int i = 0; i < CurveChannel.POINT_COUNT; i++) {
            float x = xFor(CurveChannel.INPUTS[i]), y = yFor(curve.outputs[i]);
            canvas.drawCircle(x, y, dp(i == activePoint ? 7 : 5), pointPaint);
            String label = String.valueOf(Math.round(curve.outputs[i] * 100));
            canvas.drawText(label, x, getHeight() - dp(5), labelPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (curve == null) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float in = (e.getX() - left()) / (right() - left());
                int nearest = Math.round(Math.max(0, Math.min(1, in)) * (CurveChannel.POINT_COUNT - 1));
                activePoint = nearest;
                startY = e.getY();
                startValue = curve.outputs[nearest];
                getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (activePoint >= 0) {
                    float delta = (startY - e.getY()) / (bottom() - top());
                    curve.set(activePoint, startValue + delta);
                    invalidate();
                    if (listener != null) listener.onCurveChanged();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                activePoint = -1;
                invalidate();
                return true;
        }
        return super.onTouchEvent(e);
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
