package com.imgedt.editor.filter;

/**
 * Builds the 200-entry tone lookup table the tools shader reads from its
 * curves texture: R, G, B hold the per-channel curves and A holds the
 * luminance curve, combined with auto-enhance. Plain Java, unit-testable.
 */
public final class ToneLut {

    public static final int SIZE = 200;

    private ToneLut() {}

    /**
     * @param params    filter parameters (curves and enhance amount)
     * @param histogram 256-bin luminance histogram of the photo, or null if unknown
     * @return RGBA bytes, SIZE * 4 long
     */
    public static byte[] build(FilterParams params, int[] histogram) {
        float[] enhance = params.enhanceValue > 0 && histogram != null
                ? enhanceCurve(histogram, params.enhanceValue / 100f) : null;
        byte[] out = new byte[SIZE * 4];
        for (int i = 0; i < SIZE; i++) {
            float x = i / (float) (SIZE - 1);
            float lum = x;
            if (enhance != null) lum = sample(enhance, lum);
            lum = params.curveLuminance.evaluate(lum);
            out[i * 4] = toByte(params.curveRed.evaluate(x));
            out[i * 4 + 1] = toByte(params.curveGreen.evaluate(x));
            out[i * 4 + 2] = toByte(params.curveBlue.evaluate(x));
            out[i * 4 + 3] = toByte(lum);
        }
        return out;
    }

    /**
     * Contrast-limited histogram equalization of the luminance, blended with the
     * identity by {@code amount}. The clip limit keeps the result natural on
     * photos with large flat areas (sky, walls).
     *
     * @return 256-entry curve, values 0 to 1
     */
    public static float[] enhanceCurve(int[] histogram, float amount) {
        int bins = histogram.length;
        long total = 0;
        for (int v : histogram) total += v;
        float[] curve = new float[bins];
        if (total == 0) {
            for (int i = 0; i < bins; i++) curve[i] = i / (float) (bins - 1);
            return curve;
        }

        // Clip each bin at 3x the average and spread the excess evenly
        float limit = 3f * total / bins;
        float[] h = new float[bins];
        float excess = 0;
        for (int i = 0; i < bins; i++) {
            float v = histogram[i];
            if (v > limit) {
                excess += v - limit;
                v = limit;
            }
            h[i] = v;
        }
        float add = excess / bins;
        float cum = 0;
        float sum = 0;
        for (int i = 0; i < bins; i++) sum += h[i] + add;
        for (int i = 0; i < bins; i++) {
            cum += h[i] + add;
            float eq = cum / sum;
            float identity = i / (float) (bins - 1);
            curve[i] = identity + (eq - identity) * amount;
        }
        return curve;
    }

    /** Linear lookup in a curve sampled uniformly over 0 to 1. */
    static float sample(float[] curve, float x) {
        float pos = CurveChannel.clamp01(x) * (curve.length - 1);
        int i = (int) pos;
        if (i >= curve.length - 1) return curve[curve.length - 1];
        float f = pos - i;
        return curve[i] * (1 - f) + curve[i + 1] * f;
    }

    private static byte toByte(float v) {
        return (byte) Math.round(CurveChannel.clamp01(v) * 255f);
    }
}
