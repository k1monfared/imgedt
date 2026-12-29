package com.imgedt.editor.filter;

/**
 * Holds all adjustment parameter values and converts them to shader uniform values.
 */
public class FilterParams {

    public static final int BLUR_OFF = 0;
    public static final int BLUR_RADIAL = 1;
    public static final int BLUR_LINEAR = 2;

    /** Tint colors offered for shadows and highlights (0 = none). */
    public static final int[] SHADOW_TINTS = {
            0, 0xFFFF4D4D, 0xFFF48022, 0xFFFFCD00, 0xFF81D281, 0xFF71C5D6, 0xFF0072BC, 0xFF662D91
    };
    public static final int[] HIGHLIGHT_TINTS = {
            0, 0xFFEF9286, 0xFFEACEA2, 0xFFF2E17C, 0xFFA4EDAE, 0xFF89DCE5, 0xFF2E8BC8, 0xFFCD98E5
    };

    // Slider values (user-facing, -100 to 100 or 0 to 100)
    public float enhanceValue = 0;      // 0 to 100
    public float exposureValue = 0;     // -100 to 100
    public float contrastValue = 0;     // -100 to 100
    public float saturationValue = 0;   // -100 to 100
    public float warmthValue = 0;       // -100 to 100
    public float highlightsValue = 0;   // -100 to 100
    public float shadowsValue = 0;      // -100 to 100
    public float vignetteValue = 0;     // 0 to 100
    public float grainValue = 0;        // 0 to 100
    public float sharpenValue = 0;      // 0 to 100
    public float fadeValue = 0;         // 0 to 100

    // Tint
    public int shadowsTintColor = 0;          // ARGB, 0 = none
    public float shadowsTintIntensity = 50;   // 0 to 100
    public int highlightsTintColor = 0;       // ARGB, 0 = none
    public float highlightsTintIntensity = 50; // 0 to 100

    // Curves
    public final CurveChannel curveLuminance = new CurveChannel();
    public final CurveChannel curveRed = new CurveChannel();
    public final CurveChannel curveGreen = new CurveChannel();
    public final CurveChannel curveBlue = new CurveChannel();

    // Blur (tilt-shift). Positions are relative to the photo (0 to 1).
    public int blurType = BLUR_OFF;
    public float blurCenterX = 0.5f;
    public float blurCenterY = 0.5f;
    /** Radius (radial) or half-height (linear) of the sharp area, relative to photo width. */
    public float blurSize = 0.25f;
    /** Width of the soft edge, relative to photo width. */
    public float blurFalloff = 0.15f;
    /** Angle of the sharp band for linear blur, radians. */
    public float blurAngle = 0f;

    // Shader uniform getters (transform slider values to shader-compatible ranges)

    public float getExposure() {
        return exposureValue / 100.0f;
    }

    public float getContrast() {
        return (contrastValue / 100.0f) * 0.6f + 1.0f;
    }

    public float getSaturation() {
        float v = saturationValue / 100.0f;
        if (v > 0) {
            return v * 1.50f + 1.0f;
        }
        return v + 1.0f;
    }

    public float getWarmth() {
        return warmthValue / 100.0f;
    }

    public float getHighlights() {
        return (highlightsValue * 0.90f + 100.0f) / 100.0f;
    }

    public float getShadows() {
        return (shadowsValue * 0.75f + 100.0f) / 100.0f;
    }

    public float getVignette() {
        return vignetteValue / 100.0f;
    }

    public float getGrain() {
        return grainValue / 100.0f * 0.04f;
    }

    public float getSharpen() {
        return 0.11f + sharpenValue / 100.0f * 0.6f;
    }

    public float getFade() {
        return fadeValue / 100.0f;
    }

    public float getShadowsTintIntensity() {
        return shadowsTintColor == 0 ? 0 : shadowsTintIntensity / 100f;
    }

    public float getHighlightsTintIntensity() {
        return highlightsTintColor == 0 ? 0 : highlightsTintIntensity / 100f;
    }

    /** True when the tone lookup table (curves or enhance) is not the identity. */
    public boolean hasToneCurve() {
        return enhanceValue > 0 || !curveLuminance.isDefault() || !curveRed.isDefault()
                || !curveGreen.isDefault() || !curveBlue.isDefault();
    }

    public boolean hasAnyAdjustment() {
        return exposureValue != 0 || contrastValue != 0 || saturationValue != 0
                || warmthValue != 0 || highlightsValue != 0 || shadowsValue != 0
                || vignetteValue != 0 || grainValue != 0 || sharpenValue != 0
                || fadeValue != 0 || shadowsTintColor != 0 || highlightsTintColor != 0
                || hasToneCurve() || blurType != BLUR_OFF;
    }

    /** Resets the sliders, tint, curves and blur. */
    public void reset() {
        resetTools();
        resetCurves();
        resetBlur();
    }

    /** Resets the Adjust list only: every slider and both tints. */
    public void resetTools() {
        enhanceValue = 0;
        exposureValue = 0;
        contrastValue = 0;
        saturationValue = 0;
        warmthValue = 0;
        highlightsValue = 0;
        shadowsValue = 0;
        vignetteValue = 0;
        grainValue = 0;
        sharpenValue = 0;
        fadeValue = 0;
        shadowsTintColor = 0;
        shadowsTintIntensity = 50;
        highlightsTintColor = 0;
        highlightsTintIntensity = 50;
    }

    /** Resets the four curves only. */
    public void resetCurves() {
        curveLuminance.reset();
        curveRed.reset();
        curveGreen.reset();
        curveBlue.reset();
    }

    public void resetBlur() {
        blurType = BLUR_OFF;
        blurCenterX = 0.5f;
        blurCenterY = 0.5f;
        blurSize = 0.25f;
        blurFalloff = 0.15f;
        blurAngle = 0f;
    }

    /**
     * The decimal settings as one array, so the edit can be kept across Android
     * closing the app. Read back with {@link #restoreState(float[], int[])}.
     */
    public float[] floatState() {
        float[] out = new float[18 + 4 * CurveChannel.POINT_COUNT];
        int i = 0;
        out[i++] = enhanceValue;
        out[i++] = exposureValue;
        out[i++] = contrastValue;
        out[i++] = saturationValue;
        out[i++] = warmthValue;
        out[i++] = highlightsValue;
        out[i++] = shadowsValue;
        out[i++] = vignetteValue;
        out[i++] = grainValue;
        out[i++] = sharpenValue;
        out[i++] = fadeValue;
        out[i++] = shadowsTintIntensity;
        out[i++] = highlightsTintIntensity;
        out[i++] = blurCenterX;
        out[i++] = blurCenterY;
        out[i++] = blurSize;
        out[i++] = blurFalloff;
        out[i++] = blurAngle;
        for (CurveChannel c : new CurveChannel[]{curveLuminance, curveRed, curveGreen, curveBlue}) {
            for (float v : c.outputs) out[i++] = v;
        }
        return out;
    }

    /** The whole-number settings: tint colors and blur type. */
    public int[] intState() {
        return new int[]{shadowsTintColor, highlightsTintColor, blurType};
    }

    /** Restores settings saved with {@link #floatState()} and {@link #intState()}. Ignores arrays of the wrong size. */
    public void restoreState(float[] f, int[] n) {
        if (f == null || n == null || f.length != 18 + 4 * CurveChannel.POINT_COUNT || n.length != 3) return;
        int i = 0;
        enhanceValue = f[i++];
        exposureValue = f[i++];
        contrastValue = f[i++];
        saturationValue = f[i++];
        warmthValue = f[i++];
        highlightsValue = f[i++];
        shadowsValue = f[i++];
        vignetteValue = f[i++];
        grainValue = f[i++];
        sharpenValue = f[i++];
        fadeValue = f[i++];
        shadowsTintIntensity = f[i++];
        highlightsTintIntensity = f[i++];
        blurCenterX = f[i++];
        blurCenterY = f[i++];
        blurSize = f[i++];
        blurFalloff = f[i++];
        blurAngle = f[i++];
        for (CurveChannel c : new CurveChannel[]{curveLuminance, curveRed, curveGreen, curveBlue}) {
            for (int k = 0; k < CurveChannel.POINT_COUNT; k++) c.outputs[k] = f[i++];
        }
        shadowsTintColor = n[0];
        highlightsTintColor = n[1];
        blurType = n[2];
    }

    /** Converts an ARGB color int to the 0..1 RGB triple the shader expects. */
    public static float[] colorToVec3(int color) {
        return new float[]{
                ((color >> 16) & 0xFF) / 255f,
                ((color >> 8) & 0xFF) / 255f,
                (color & 0xFF) / 255f
        };
    }
}
