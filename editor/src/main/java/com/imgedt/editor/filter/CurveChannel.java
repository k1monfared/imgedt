package com.imgedt.editor.filter;

/**
 * One tone curve with five control points at fixed input levels
 * (blacks, shadows, midtones, highlights, whites). Each point's output
 * level is adjustable from 0 to 1. Plain Java so it is unit-testable.
 */
public class CurveChannel {

    public static final int POINT_COUNT = 5;
    /** Input level of each control point. */
    public static final float[] INPUTS = {0f, 0.25f, 0.5f, 0.75f, 1f};

    /** Output level of each control point, 0 to 1. */
    public final float[] outputs = new float[POINT_COUNT];

    public CurveChannel() {
        reset();
    }

    public void reset() {
        System.arraycopy(INPUTS, 0, outputs, 0, POINT_COUNT);
    }

    public boolean isDefault() {
        for (int i = 0; i < POINT_COUNT; i++) {
            if (Math.abs(outputs[i] - INPUTS[i]) > 0.001f) return false;
        }
        return true;
    }

    public void set(int index, float value) {
        outputs[index] = clamp01(value);
    }

    public void copyFrom(CurveChannel other) {
        System.arraycopy(other.outputs, 0, outputs, 0, POINT_COUNT);
    }

    /**
     * Evaluate the curve at input x (0 to 1) using monotone cubic (Fritsch-Carlson)
     * interpolation through the control points, so the curve never overshoots.
     */
    public float evaluate(float x) {
        x = clamp01(x);
        int n = POINT_COUNT;
        float[] xs = INPUTS;
        float[] ys = outputs;

        // Secant slopes
        float[] d = new float[n - 1];
        for (int i = 0; i < n - 1; i++) {
            d[i] = (ys[i + 1] - ys[i]) / (xs[i + 1] - xs[i]);
        }
        // Tangents
        float[] m = new float[n];
        m[0] = d[0];
        m[n - 1] = d[n - 2];
        for (int i = 1; i < n - 1; i++) {
            m[i] = (d[i - 1] * d[i] <= 0) ? 0 : (d[i - 1] + d[i]) / 2f;
        }
        for (int i = 0; i < n - 1; i++) {
            if (d[i] == 0) {
                m[i] = 0;
                m[i + 1] = 0;
            } else {
                float a = m[i] / d[i];
                float b = m[i + 1] / d[i];
                float s = a * a + b * b;
                if (s > 9f) {
                    float t = 3f / (float) Math.sqrt(s);
                    m[i] = t * a * d[i];
                    m[i + 1] = t * b * d[i];
                }
            }
        }

        int seg = Math.min(n - 2, (int) (x / 0.25f));
        float h = xs[seg + 1] - xs[seg];
        float t = (x - xs[seg]) / h;
        float t2 = t * t;
        float t3 = t2 * t;
        float h00 = 2 * t3 - 3 * t2 + 1;
        float h10 = t3 - 2 * t2 + t;
        float h01 = -2 * t3 + 3 * t2;
        float h11 = t3 - t2;
        return clamp01(h00 * ys[seg] + h10 * h * m[seg] + h01 * ys[seg + 1] + h11 * h * m[seg + 1]);
    }

    static float clamp01(float v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }
}
