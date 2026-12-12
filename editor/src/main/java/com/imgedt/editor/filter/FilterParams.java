package com.imgedt.editor.filter;

/**
 * Holds all adjustment parameter values and converts them to shader uniform values.
 * Slider ranges match Telegram's photo editor.
 */
public class FilterParams {

    public static final int BLUR_OFF = 0;
    public static final int BLUR_RADIAL = 1;
    public static final int BLUR_LINEAR = 2;

    /** Tint colors offered for shadows and highlights (0 = none). */
    public static final int[] SHADOW_TINTS = {
            0, 0xFFE25555, 0xFFEE8A3A, 0xFFE8C53A, 0xFF7CC47F, 0xFF5FB6CC, 0xFF2F6FB8, 0xFF7A4CA8
    };
    public static final int[] HIGHLIGHT_TINTS = {
            0, 0xFFF0A08F, 0xFFF0C99A, 0xFFF0E08A, 0xFFAEE6B4, 0xFF9AD9E3, 0xFF6FA3D6, 0xFFD0A6E6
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
        curveLuminance.reset();
        curveRed.reset();
        curveGreen.reset();
        curveBlue.reset();
        resetBlur();
    }

    public void resetBlur() {
        blurType = BLUR_OFF;
        blurCenterX = 0.5f;
        blurCenterY = 0.5f;
        blurSize = 0.25f;
        blurFalloff = 0.15f;
        blurAngle = 0f;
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
