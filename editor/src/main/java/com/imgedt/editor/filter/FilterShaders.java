package com.imgedt.editor.filter;

/**
 * The GLSL programs of the filter pipeline: sharpen, the adjustments, the blur and
 * the final drawing of the photo with its drawing layer. Every program draws one
 * full-screen quad. An adjustment at its neutral value leaves a pixel as it was.
 */
public final class FilterShaders {

    private FilterShaders() {}

    private static final String PRECISION = ""
            + "#ifdef GL_FRAGMENT_PRECISION_HIGH\n"
            + "precision highp float;\n"
            + "#else\n"
            + "precision mediump float;\n"
            + "#endif\n";

    public static final String SIMPLE_VERTEX = ""
            + "attribute vec4 position;\n"
            + "attribute vec2 inputTexCoord;\n"
            + "varying vec2 vTextureCoord;\n"
            + "void main() {\n"
            + "    gl_Position = position;\n"
            + "    vTextureCoord = inputTexCoord;\n"
            + "}\n";

    public static final String SIMPLE_FRAGMENT = PRECISION
            + "varying vec2 vTextureCoord;\n"
            + "uniform sampler2D sTexture;\n"
            + "void main() {\n"
            + "    gl_FragColor = texture2D(sTexture, vTextureCoord);\n"
            + "}\n";

    /** Unsharp mask against the four neighbours. */
    public static final String SHARPEN_FRAGMENT = PRECISION
            + "varying vec2 vTextureCoord;\n"
            + "uniform sampler2D sTexture;\n"
            + "uniform float sharpen;\n"
            + "uniform float inputWidth;\n"
            + "uniform float inputHeight;\n"
            + "void main() {\n"
            + "    vec2 dx = vec2(1.0 / inputWidth, 0.0);\n"
            + "    vec2 dy = vec2(0.0, 1.0 / inputHeight);\n"
            + "    vec4 here = texture2D(sTexture, vTextureCoord);\n"
            + "    vec3 around = texture2D(sTexture, vTextureCoord - dx).rgb\n"
            + "            + texture2D(sTexture, vTextureCoord + dx).rgb\n"
            + "            + texture2D(sTexture, vTextureCoord - dy).rgb\n"
            + "            + texture2D(sTexture, vTextureCoord + dy).rgb;\n"
            + "    vec3 edge = 4.0 * here.rgb - around;\n"
            + "    gl_FragColor = vec4(clamp(here.rgb + 0.5 * sharpen * edge, 0.0, 1.0), here.a);\n"
            + "}\n";

    /**
     * Curves, exposure, contrast, saturation, warmth, shadows and highlights, tints,
     * fade, vignette and grain, in that order. The curves texture holds the red,
     * green and blue curves in its first three channels and the brightness curve in
     * the fourth, {@link ToneLut#SIZE} entries wide.
     */
    public static final String TOOLS_FRAGMENT = PRECISION
            + "varying vec2 vTextureCoord;\n"
            + "uniform sampler2D sTexture;\n"
            + "uniform sampler2D curvesImage;\n"
            + "uniform float skipTone;\n"
            + "uniform float exposure;\n"       // stops, -1 to 1
            + "uniform float contrast;\n"       // 1 is neutral
            + "uniform float saturation;\n"     // 1 is neutral
            + "uniform float warmth;\n"         // -1 to 1
            + "uniform float highlights;\n"     // 1 is neutral
            + "uniform float shadows;\n"        // 1 is neutral
            + "uniform float vignette;\n"       // 0 to 1
            + "uniform float grain;\n"          // largest change to a channel
            + "uniform float fadeAmount;\n"     // 0 to 1
            + "uniform float width;\n"
            + "uniform float height;\n"
            + "uniform float shadowsTintIntensity;\n"
            + "uniform float highlightsTintIntensity;\n"
            + "uniform vec3 shadowsTintColor;\n"
            + "uniform vec3 highlightsTintColor;\n"
            + "\n"
            + "float brightness(vec3 c) {\n"
            + "    return dot(c, vec3(0.2126, 0.7152, 0.0722));\n" // Rec. 709
            + "}\n"
            + "\n"
            + "vec4 curve(float x) {\n"
            + "    float n = " + ToneLut.SIZE + ".0;\n"
            + "    return texture2D(curvesImage, vec2((x * (n - 1.0) + 0.5) / n, 0.5));\n"
            + "}\n"
            + "\n"
            + "void main() {\n"
            + "    vec4 pixel = texture2D(sTexture, vTextureCoord);\n"
            + "    vec3 c = pixel.rgb;\n"
            + "    if (skipTone < 0.5) {\n"
            + "        c = vec3(curve(c.r).r, curve(c.g).g, curve(c.b).b);\n"
            + "        float was = brightness(c);\n"
            + "        c = clamp(c + (curve(was).a - was), 0.0, 1.0);\n"
            + "    }\n"
            + "    c *= pow(2.0, exposure);\n"
            + "    c = (c - 0.5) * contrast + 0.5;\n"
            + "    c = mix(vec3(brightness(c)), c, saturation);\n"
            + "    c += warmth * vec3(0.10, 0.01, -0.10);\n"
            + "    c = clamp(c, 0.0, 1.0);\n"
            + "\n"
            + "    float light = brightness(c);\n"
            + "    float dark = (1.0 - light) * (1.0 - light);\n"
            + "    float bright = light * light;\n"
            + "    c += (shadows - 1.0) * 0.35 * dark + (highlights - 1.0) * 0.25 * bright;\n"
            + "    c = clamp(c, 0.0, 1.0);\n"
            + "\n"
            + "    c = mix(c, clamp(c + 0.6 * (shadowsTintColor - 0.5), 0.0, 1.0),\n"
            + "            shadowsTintIntensity * (1.0 - light));\n"
            + "    c = mix(c, clamp(c + 0.6 * (highlightsTintColor - 0.5), 0.0, 1.0),\n"
            + "            highlightsTintIntensity * light);\n"
            + "\n"
            + "    c = mix(c, c * 0.7 + 0.18, fadeAmount);\n"
            + "\n"
            + "    float fromMiddle = length(vTextureCoord - 0.5) * 1.41421356;\n" // 1 at the corners
            + "    c *= 1.0 - 0.8 * vignette * smoothstep(0.35, 1.0, fromMiddle);\n"
            + "\n"
            + "    vec2 at = floor(vTextureCoord * vec2(width, height));\n"
            + "    float noise = fract(sin(dot(at, vec2(12.9898, 78.233))) * 43758.5453);\n"
            + "    c += (noise - 0.5) * 2.0 * grain;\n"
            + "\n"
            + "    gl_FragColor = vec4(clamp(c, 0.0, 1.0), pixel.a);\n"
            + "}\n";

    /** One direction of a nine-sample Gaussian blur. */
    public static final String GAUSSIAN_BLUR_FRAGMENT = PRECISION
            + "varying vec2 vTextureCoord;\n"
            + "uniform sampler2D sTexture;\n"
            + "uniform vec2 texelOffset;\n"
            + "void main() {\n"
            + "    vec4 sum = texture2D(sTexture, vTextureCoord) * 0.227027;\n"
            + "    vec2 one = texelOffset;\n"
            + "    sum += (texture2D(sTexture, vTextureCoord + one)\n"
            + "            + texture2D(sTexture, vTextureCoord - one)) * 0.194595;\n"
            + "    sum += (texture2D(sTexture, vTextureCoord + 2.0 * one)\n"
            + "            + texture2D(sTexture, vTextureCoord - 2.0 * one)) * 0.121622;\n"
            + "    sum += (texture2D(sTexture, vTextureCoord + 3.0 * one)\n"
            + "            + texture2D(sTexture, vTextureCoord - 3.0 * one)) * 0.054054;\n"
            + "    sum += (texture2D(sTexture, vTextureCoord + 4.0 * one)\n"
            + "            + texture2D(sTexture, vTextureCoord - 4.0 * one)) * 0.016216;\n"
            + "    gl_FragColor = sum;\n"
            + "}\n";

    /**
     * Sharp near a point (radial) or a line (linear), blurred away from it.
     * Distances are in photo widths, the angle in radians.
     */
    public static final String BLUR_MIX_FRAGMENT = PRECISION
            + "varying vec2 vTextureCoord;\n"
            + "uniform sampler2D sTexture;\n"
            + "uniform sampler2D blurTexture;\n"
            + "uniform vec2 center;\n"
            + "uniform float aspect;\n"         // height over width
            + "uniform float sharpSize;\n"
            + "uniform float falloff;\n"
            + "uniform float angle;\n"
            + "uniform float linear;\n"
            + "void main() {\n"
            + "    vec2 p = (vTextureCoord - center) * vec2(1.0, aspect);\n"
            + "    float away = linear > 0.5\n"
            + "            ? abs(dot(p, vec2(-sin(angle), cos(angle))))\n"
            + "            : length(p);\n"
            + "    float amount = smoothstep(sharpSize, sharpSize + falloff, away);\n"
            + "    gl_FragColor = mix(texture2D(sTexture, vTextureCoord),\n"
            + "            texture2D(blurTexture, vTextureCoord), amount);\n"
            + "}\n";

    /** The photo with the drawing layer over it. Android's bitmaps are premultiplied. */
    public static final String COMPOSITE_FRAGMENT = PRECISION
            + "varying vec2 vTextureCoord;\n"
            + "uniform sampler2D sTexture;\n"
            + "uniform sampler2D overlayTexture;\n"
            + "uniform float hasOverlay;\n"
            + "void main() {\n"
            + "    vec4 photo = texture2D(sTexture, vTextureCoord);\n"
            + "    if (hasOverlay > 0.5) {\n"
            + "        vec4 over = texture2D(overlayTexture, vTextureCoord);\n"
            + "        photo.rgb = over.rgb + photo.rgb * (1.0 - over.a);\n"
            + "        photo.a = over.a + photo.a * (1.0 - over.a);\n"
            + "    }\n"
            + "    gl_FragColor = photo;\n"
            + "}\n";
}
