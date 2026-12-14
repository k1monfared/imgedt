package com.imgedt.editor.crop;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;

/**
 * The photo with four dots to drag onto the corners of something rectangular. A
 * magnifier shows what is under the finger.
 */
public class CornersView extends View {

    private final Paint photo = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);

    private Bitmap bitmap;
    /** Bitmap pixels to the space the corners are asked for in. */
    private Homography placed;
    private double spanX, spanY;
    /** From that space to this view: enlarged by zoom and moved by left, top. */
    private double zoom = 1, left, top;
    /** x, y in the view: top left, top right, bottom right, bottom left. */
    private final double[] dots = new double[8];
    private int held = -1;
    private float grabX, grabY;

    public CornersView(Context context) {
        super(context);
        setContentDescription("Corners");
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(dp(1.5f));
    }

    /** @param placed bitmap pixels to the space {@link #corners} answers in */
    void show(Bitmap bitmap, Homography placed, double spanX, double spanY) {
        this.bitmap = bitmap;
        this.placed = placed;
        this.spanX = spanX;
        this.spanY = spanY;
        held = -1;
        if (getWidth() > 0) place();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        if (bitmap != null) place();
    }

    /** Fits the photo into the view and puts the dots a little way inside it. */
    private void place() {
        double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        int w = bitmap.getWidth(), h = bitmap.getHeight();
        for (double[] c : new double[][]{{0, 0}, {w, 0}, {w, h}, {0, h}}) {
            double[] p = placed.apply(c[0], c[1]);
            // A strong correction can throw a corner far off; don't shrink the rest for it.
            double x = Math.max(-spanX, Math.min(spanX, p[0])), y = Math.max(-spanY, Math.min(spanY, p[1]));
            box[0] = Math.min(box[0], x);
            box[1] = Math.min(box[1], y);
            box[2] = Math.max(box[2], x);
            box[3] = Math.max(box[3], y);
        }
        double edge = dp(32);
        zoom = Math.min((getWidth() - 2 * edge) / (box[2] - box[0]), (getHeight() - 2 * edge) / (box[3] - box[1]));
        left = getWidth() / 2.0 - zoom * (box[0] + box[2]) / 2;
        top = getHeight() / 2.0 - zoom * (box[1] + box[3]) / 2;
        double x0 = left + zoom * (box[0] + 0.15 * (box[2] - box[0]));
        double x1 = left + zoom * (box[2] - 0.15 * (box[2] - box[0]));
        double y0 = top + zoom * (box[1] + 0.15 * (box[3] - box[1]));
        double y1 = top + zoom * (box[3] - 0.15 * (box[3] - box[1]));
        double[] start = {x0, y0, x1, y0, x1, y1, x0, y1};
        System.arraycopy(start, 0, dots, 0, 8);
    }

    /** The four dots, in the space given to {@link #show}. */
    double[] corners() {
        double[] out = new double[8];
        for (int i = 0; i < 8; i += 2) {
            out[i] = (dots[i] - left) / zoom;
            out[i + 1] = (dots[i + 1] - top) / zoom;
        }
        return out;
    }

    private Matrix drawing() {
        Matrix m = placed.toMatrix();
        m.postScale((float) zoom, (float) zoom);
        m.postTranslate((float) left, (float) top);
        return m;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (bitmap == null) return;
        Matrix m = drawing();
        canvas.drawBitmap(bitmap, m, photo);
        drawShape(canvas);
        for (int i = 0; i < 8; i += 2) {
            dot.setStyle(Paint.Style.FILL);
            dot.setColor(0x6651BDF3);
            canvas.drawCircle((float) dots[i], (float) dots[i + 1], dp(14), dot);
            dot.setStyle(Paint.Style.STROKE);
            dot.setStrokeWidth(dp(2));
            dot.setColor(Color.WHITE);
            canvas.drawCircle((float) dots[i], (float) dots[i + 1], dp(14), dot);
        }
        if (held >= 0) drawMagnifier(canvas, m);
    }

    /** The outline through the dots, red when they can't make a rectangle. */
    private void drawShape(Canvas canvas) {
        line.setColor(Perspective.isConvex(dots) ? 0xFF51BDF3 : 0xFFFF5252);
        for (int i = 0; i < 4; i++) {
            int a = 2 * i, b = 2 * ((i + 1) % 4);
            canvas.drawLine((float) dots[a], (float) dots[a + 1], (float) dots[b], (float) dots[b + 1], line);
        }
    }

    private void drawMagnifier(Canvas canvas, Matrix m) {
        float x = (float) dots[held], y = (float) dots[held + 1];
        float radius = dp(60);
        float cx = x < getWidth() / 2f ? getWidth() - radius - dp(8) : radius + dp(8);
        float cy = radius + dp(8);
        Path lens = new Path();
        lens.addCircle(cx, cy, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(lens);
        canvas.drawColor(Color.BLACK);
        canvas.translate(cx, cy);
        canvas.scale(3, 3);
        canvas.translate(-x, -y);
        canvas.drawBitmap(bitmap, m, photo);
        canvas.restore();
        line.setColor(Color.WHITE);
        canvas.drawCircle(cx, cy, radius, line);
        canvas.drawLine(cx - dp(10), cy, cx + dp(10), cy, line);
        canvas.drawLine(cx, cy - dp(10), cx, cy + dp(10), line);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX(), y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                held = -1;
                double near = dp(48);
                for (int i = 0; i < 8; i += 2) {
                    double d = Math.hypot(dots[i] - x, dots[i + 1] - y);
                    if (d < near) {
                        near = d;
                        held = i;
                    }
                }
                if (held >= 0) {
                    // The dot keeps its distance from the finger, so it doesn't jump.
                    grabX = (float) (dots[held] - x);
                    grabY = (float) (dots[held + 1] - y);
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (held >= 0) {
                    dots[held] = Math.max(0, Math.min(getWidth(), x + grabX));
                    dots[held + 1] = Math.max(0, Math.min(getHeight(), y + grabY));
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                held = -1;
                break;
        }
        invalidate();
        return true;
    }

    private float dp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }
}
