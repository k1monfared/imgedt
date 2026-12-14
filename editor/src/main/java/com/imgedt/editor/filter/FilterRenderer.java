package com.imgedt.editor.filter;

import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.TextureView;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLContext;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.egl.EGLSurface;

/**
 * OpenGL ES 2.0 renderer for the photo: adjustments, tone curves, tint, blur,
 * and the drawing layer on top.
 *
 * Pipeline (each pass renders into an offscreen texture):
 * <ol>
 *   <li>Sharpen</li>
 *   <li>Tools: all adjustments, curves/enhance lookup table and tint in one pass</li>
 *   <li>Blur (optional): downscale, separable Gaussian, then mix sharp/blurred</li>
 *   <li>Composite: drawing layer over the result, to the screen or to a bitmap</li>
 * </ol>
 *
 * The preview renders from a copy of the photo scaled to the view size, which is
 * fast and avoids aliasing. Saving renders from the full-size photo.
 *
 * Textures keep the photo's top row at texture coordinate t = 0. Offscreen passes
 * copy rows straight through; only the on-screen pass flips, so a read-back from an
 * offscreen buffer is already top-down.
 */
public class FilterRenderer {

    private static final String TAG = "FilterRenderer";
    /** Longest side of the texture the blur runs on (preview and export alike). */
    private static final int BLUR_SIDE = 512;

    // EGL state
    private EGL10 egl;
    private EGLDisplay eglDisplay;
    private EGLContext eglContext;
    private EGLSurface eglSurface;
    private EGLConfig eglConfig;

    // Programs
    private int toolsProgram, sharpenProgram, simpleProgram;
    private int blurProgram, blurMixProgram, compositeProgram;

    // Tools uniforms
    private int toolsExposureLoc, toolsContrastLoc, toolsSaturationLoc;
    private int toolsWarmthLoc, toolsHighlightsLoc, toolsShadowsLoc;
    private int toolsVignetteLoc, toolsGrainLoc, toolsFadeLoc;
    private int toolsWidthLoc, toolsHeightLoc, toolsSkipToneLoc;
    private int toolsShadowsTintIntensityLoc, toolsHighlightsTintIntensityLoc;
    private int toolsShadowsTintColorLoc, toolsHighlightsTintColorLoc;
    private int toolsCurvesImageLoc;

    // Textures
    private int previewSourceTex;
    private int previewOverlayTex;
    private int curvesTexture;
    private Targets previewTargets;

    private final FloatBuffer vertexBuffer;
    private final FloatBuffer texCoordBuffer;        // offscreen passes
    private final FloatBuffer flippedTexCoordBuffer; // on-screen pass

    private int renderWidth, renderHeight;
    private int offscreenWidth, offscreenHeight; // used when there is no TextureView
    private int maxTextureSize = 2048;
    private volatile boolean initialized = false;
    private volatile boolean compareMode = false;
    private volatile boolean toneDirty = true;
    private final AtomicBoolean renderPending = new AtomicBoolean(false);

    private HandlerThread glThread;
    private Handler glHandler;
    private final TextureView textureView;
    private volatile Bitmap sourceBitmap;
    private volatile Bitmap overlayBitmap;
    private final FilterParams params;
    private int[] histogram;
    private Runnable onFirstFrameReady;

    private static final float[] VERTEX_DATA = {
            -1.0f, -1.0f,
             1.0f, -1.0f,
            -1.0f,  1.0f,
             1.0f,  1.0f
    };

    private static final float[] TEX_COORD_DATA = {
            0.0f, 0.0f,
            1.0f, 0.0f,
            0.0f, 1.0f,
            1.0f, 1.0f
    };

    private static final float[] FLIPPED_TEX_COORD_DATA = {
            0.0f, 1.0f,
            1.0f, 1.0f,
            0.0f, 0.0f,
            1.0f, 0.0f
    };

    /** A pair of full-size targets and a pair of small blur targets. */
    private static final class Targets {
        int width, height, blurWidth, blurHeight;
        final int[] tex = new int[4];
        final int[] fbo = new int[4];
    }

    public FilterRenderer(TextureView textureView, FilterParams params) {
        this.textureView = textureView;
        this.params = params;
        vertexBuffer = createFloatBuffer(VERTEX_DATA);
        texCoordBuffer = createFloatBuffer(TEX_COORD_DATA);
        flippedTexCoordBuffer = createFloatBuffer(FLIPPED_TEX_COORD_DATA);
    }

    /**
     * Makes a renderer that draws its preview into an offscreen surface of the
     * given size instead of a TextureView. Used by the device tests.
     */
    public static FilterRenderer offscreen(FilterParams params, int width, int height) {
        FilterRenderer r = new FilterRenderer(null, params);
        r.offscreenWidth = Math.max(1, width);
        r.offscreenHeight = Math.max(1, height);
        return r;
    }

    public void setOnFirstFrameReady(Runnable callback) {
        this.onFirstFrameReady = callback;
    }

    public void setSourceBitmap(Bitmap bitmap) {
        this.sourceBitmap = bitmap;
        toneDirty = true;
        if (initialized && glHandler != null) {
            glHandler.post(() -> {
                uploadPreviewTextures();
                draw();
            });
        }
    }

    /** Sets the drawing layer (transparent bitmap, same size as the photo) or null. */
    public void setOverlayBitmap(Bitmap bitmap) {
        this.overlayBitmap = bitmap;
        if (initialized && glHandler != null) {
            glHandler.post(() -> {
                uploadPreviewTextures();
                draw();
            });
        }
    }

    /** While on, shows the photo without adjustments, blur or drawings. */
    public void setCompareMode(boolean compare) {
        compareMode = compare;
        requestRender();
    }

    /** Call after changing curves or enhance. */
    public void markToneDirty() {
        toneDirty = true;
        requestRender();
    }

    public void start() {
        glThread = new HandlerThread("FilterGLThread");
        glThread.start();
        glHandler = new Handler(glThread.getLooper());
        glHandler.post(this::initGL);
    }

    /** Called when the view size changes. */
    public void onSurfaceSizeChanged(int width, int height) {
        if (glHandler == null) return;
        glHandler.post(() -> {
            if (!initialized || width <= 0 || height <= 0) return;
            if (width != renderWidth || height != renderHeight) {
                renderWidth = width;
                renderHeight = height;
                deleteTargets(previewTargets);
                previewTargets = createTargets(width, height);
                uploadPreviewTextures();
            }
            // Drawn even when the size is already known: start-up can read the new view
            // size while the surface still has its old buffer, one pixel at first.
            // The first frame after a resize still goes into a buffer of the old size,
            // where it shows as a smaller copy over the last picture. The second fits.
            draw();
            draw();
        });
    }

    public void requestRender() {
        if (glHandler != null && renderPending.compareAndSet(false, true)) {
            glHandler.post(() -> {
                renderPending.set(false);
                draw();
            });
        }
    }

    /** Releases GL resources and waits (briefly) for the GL thread to finish. */
    public void release() {
        if (glHandler == null) return;
        final CountDownLatch latch = new CountDownLatch(1);
        glHandler.post(() -> {
            cleanup();
            latch.countDown();
        });
        glThread.quitSafely();
        try {
            latch.await(2, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        glHandler = null;
    }

    /** Renders the full-size photo with everything applied. */
    public Bitmap renderToBitmap() {
        return renderToBitmap(0, true);
    }

    /**
     * Renders the photo to a bitmap on the GL thread and waits for it.
     *
     * @param maxSide        longest side of the output, or 0 for full size
     * @param includeOverlay whether to draw the drawing layer on top
     * @return the bitmap, or null on failure
     */
    public Bitmap renderToBitmap(int maxSide, boolean includeOverlay) {
        if (sourceBitmap == null || glHandler == null) return null;

        final CountDownLatch latch = new CountDownLatch(1);
        final Bitmap[] result = new Bitmap[1];
        glHandler.post(() -> {
            try {
                if (initialized) result[0] = renderToBitmapInternal(maxSide, includeOverlay);
            } catch (OutOfMemoryError e) {
                Log.e(TAG, "Out of memory while rendering", e);
            } finally {
                latch.countDown();
            }
        });

        try {
            if (!latch.await(15, TimeUnit.SECONDS)) {
                Log.e(TAG, "renderToBitmap timed out");
                return null;
            }
        } catch (InterruptedException e) {
            return null;
        }
        return result[0];
    }

    // ---------------------------------------------------------------- GL thread

    private void initGL() {
        egl = (EGL10) EGLContext.getEGL();
        eglDisplay = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY);
        int[] version = new int[2];
        egl.eglInitialize(eglDisplay, version);

        int[] configAttribs = {
                EGL10.EGL_RENDERABLE_TYPE, 4, // EGL_OPENGL_ES2_BIT
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_NONE
        };
        boolean offscreen = textureView == null && offscreenWidth > 0;
        if (offscreen) {
            configAttribs = new int[]{
                    EGL10.EGL_RENDERABLE_TYPE, 4,
                    EGL10.EGL_SURFACE_TYPE, EGL10.EGL_PBUFFER_BIT,
                    EGL10.EGL_RED_SIZE, 8,
                    EGL10.EGL_GREEN_SIZE, 8,
                    EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_ALPHA_SIZE, 8,
                    EGL10.EGL_NONE
            };
        }
        EGLConfig[] configs = new EGLConfig[1];
        int[] numConfigs = new int[1];
        egl.eglChooseConfig(eglDisplay, configAttribs, configs, 1, numConfigs);
        eglConfig = configs[0];

        int[] contextAttribs = {0x3098, 2, EGL10.EGL_NONE}; // EGL_CONTEXT_CLIENT_VERSION = 2
        eglContext = egl.eglCreateContext(eglDisplay, eglConfig, EGL10.EGL_NO_CONTEXT, contextAttribs);

        if (offscreen) {
            int[] pbufferAttribs = {
                    EGL10.EGL_WIDTH, offscreenWidth,
                    EGL10.EGL_HEIGHT, offscreenHeight,
                    EGL10.EGL_NONE
            };
            eglSurface = egl.eglCreatePbufferSurface(eglDisplay, eglConfig, pbufferAttribs);
            renderWidth = offscreenWidth;
            renderHeight = offscreenHeight;
        } else {
            SurfaceTexture surfaceTexture = textureView != null ? textureView.getSurfaceTexture() : null;
            if (surfaceTexture == null) {
                Log.e(TAG, "SurfaceTexture not available");
                return;
            }
            eglSurface = egl.eglCreateWindowSurface(eglDisplay, eglConfig, surfaceTexture, null);
            renderWidth = Math.max(1, textureView.getWidth());
            renderHeight = Math.max(1, textureView.getHeight());
        }
        egl.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext);

        int[] maxTex = new int[1];
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTex, 0);
        if (maxTex[0] > 0) maxTextureSize = maxTex[0];

        initShaders();
        curvesTexture = createEmptyTexture(ToneLut.SIZE, 1);
        previewTargets = createTargets(renderWidth, renderHeight);
        initialized = true;

        uploadPreviewTextures();
        draw();
    }

    private void initShaders() {
        simpleProgram = createProgram(FilterShaders.SIMPLE_VERTEX, FilterShaders.SIMPLE_FRAGMENT);
        toolsProgram = createProgram(FilterShaders.SIMPLE_VERTEX, FilterShaders.TOOLS_FRAGMENT);
        sharpenProgram = createProgram(FilterShaders.SIMPLE_VERTEX, FilterShaders.SHARPEN_FRAGMENT);
        blurProgram = createProgram(FilterShaders.SIMPLE_VERTEX, FilterShaders.GAUSSIAN_BLUR_FRAGMENT);
        blurMixProgram = createProgram(FilterShaders.SIMPLE_VERTEX, FilterShaders.BLUR_MIX_FRAGMENT);
        compositeProgram = createProgram(FilterShaders.SIMPLE_VERTEX, FilterShaders.COMPOSITE_FRAGMENT);

        toolsExposureLoc = GLES20.glGetUniformLocation(toolsProgram, "exposure");
        toolsContrastLoc = GLES20.glGetUniformLocation(toolsProgram, "contrast");
        toolsSaturationLoc = GLES20.glGetUniformLocation(toolsProgram, "saturation");
        toolsWarmthLoc = GLES20.glGetUniformLocation(toolsProgram, "warmth");
        toolsHighlightsLoc = GLES20.glGetUniformLocation(toolsProgram, "highlights");
        toolsShadowsLoc = GLES20.glGetUniformLocation(toolsProgram, "shadows");
        toolsVignetteLoc = GLES20.glGetUniformLocation(toolsProgram, "vignette");
        toolsGrainLoc = GLES20.glGetUniformLocation(toolsProgram, "grain");
        toolsFadeLoc = GLES20.glGetUniformLocation(toolsProgram, "fadeAmount");
        toolsWidthLoc = GLES20.glGetUniformLocation(toolsProgram, "width");
        toolsHeightLoc = GLES20.glGetUniformLocation(toolsProgram, "height");
        toolsSkipToneLoc = GLES20.glGetUniformLocation(toolsProgram, "skipTone");
        toolsShadowsTintIntensityLoc = GLES20.glGetUniformLocation(toolsProgram, "shadowsTintIntensity");
        toolsHighlightsTintIntensityLoc = GLES20.glGetUniformLocation(toolsProgram, "highlightsTintIntensity");
        toolsShadowsTintColorLoc = GLES20.glGetUniformLocation(toolsProgram, "shadowsTintColor");
        toolsHighlightsTintColorLoc = GLES20.glGetUniformLocation(toolsProgram, "highlightsTintColor");
        toolsCurvesImageLoc = GLES20.glGetUniformLocation(toolsProgram, "curvesImage");
    }

    /** Uploads copies of the photo and drawing layer scaled to the preview size. */
    private void uploadPreviewTextures() {
        if (!initialized) return;
        deleteTexture(previewSourceTex);
        deleteTexture(previewOverlayTex);
        previewSourceTex = 0;
        previewOverlayTex = 0;

        Bitmap src = sourceBitmap;
        if (src == null || src.isRecycled()) return;
        Bitmap scaled = scaleTo(src, renderWidth, renderHeight);
        previewSourceTex = createTexture(scaled);
        histogram = computeHistogram(scaled);
        toneDirty = true;
        if (scaled != src) scaled.recycle();

        Bitmap ov = overlayBitmap;
        if (ov != null && !ov.isRecycled()) {
            Bitmap scaledOv = scaleTo(ov, renderWidth, renderHeight);
            previewOverlayTex = createTexture(scaledOv);
            if (scaledOv != ov) scaledOv.recycle();
        }
    }

    private void draw() {
        if (!initialized || previewSourceTex == 0 || previewTargets == null) return;
        updateToneTexture();

        int result = runChain(previewSourceTex, previewTargets, !compareMode);
        int overlay = compareMode ? 0 : previewOverlayTex;

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glViewport(0, 0, renderWidth, renderHeight);
        drawComposite(result, overlay, flippedTexCoordBuffer);
        egl.eglSwapBuffers(eglDisplay, eglSurface);

        if (onFirstFrameReady != null && textureView != null) {
            Runnable r = onFirstFrameReady;
            onFirstFrameReady = null;
            textureView.post(r);
        }
    }

    /**
     * Draws the preview and reads back what is on the screen surface, top row first.
     * Lets the device tests check that the preview is the right way up.
     */
    public Bitmap readPreviewPixels() {
        if (glHandler == null) return null;
        final CountDownLatch latch = new CountDownLatch(1);
        final Bitmap[] result = new Bitmap[1];
        glHandler.post(() -> {
            try {
                if (!initialized || previewSourceTex == 0) return;
                draw();
                int w = renderWidth, h = renderHeight;
                ByteBuffer buffer = ByteBuffer.allocateDirect(w * h * 4);
                buffer.order(ByteOrder.nativeOrder());
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
                GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buffer);
                // A window surface's first row is its bottom row
                byte[] rows = new byte[w * h * 4];
                buffer.get(rows);
                byte[] flipped = new byte[rows.length];
                int stride = w * 4;
                for (int y = 0; y < h; y++) {
                    System.arraycopy(rows, y * stride, flipped, (h - 1 - y) * stride, stride);
                }
                Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                out.copyPixelsFromBuffer(ByteBuffer.wrap(flipped));
                result[0] = out;
            } finally {
                latch.countDown();
            }
        });
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        return result[0];
    }

    private Bitmap renderToBitmapInternal(int maxSide, boolean includeOverlay) {
        Bitmap src = sourceBitmap;
        if (src == null || src.isRecycled()) return null;
        updateToneTexture();

        int limit = maxTextureSize;
        if (maxSide > 0) limit = Math.min(limit, maxSide);
        float scale = Math.min(1f, (float) limit / Math.max(src.getWidth(), src.getHeight()));
        int w = Math.max(1, Math.round(src.getWidth() * scale));
        int h = Math.max(1, Math.round(src.getHeight() * scale));

        Bitmap scaledSrc = scaleTo(src, w, h);
        int srcTex = createTexture(scaledSrc);
        if (scaledSrc != src) scaledSrc.recycle();

        int overlayTex = 0;
        Bitmap ov = overlayBitmap;
        if (includeOverlay && ov != null && !ov.isRecycled()) {
            Bitmap scaledOv = scaleTo(ov, w, h);
            overlayTex = createTexture(scaledOv);
            if (scaledOv != ov) scaledOv.recycle();
        }

        Targets targets = createTargets(w, h);
        int result = runChain(srcTex, targets, true);

        // Composite into the full-size target the chain did not end in
        int outIndex = result == targets.tex[0] ? 1 : 0;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets.fbo[outIndex]);
        GLES20.glViewport(0, 0, w, h);
        drawComposite(result, overlayTex, texCoordBuffer);

        ByteBuffer buffer = ByteBuffer.allocateDirect(w * h * 4);
        buffer.order(ByteOrder.nativeOrder());
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buffer);
        buffer.rewind();

        deleteTexture(srcTex);
        deleteTexture(overlayTex);
        deleteTargets(targets);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glViewport(0, 0, renderWidth, renderHeight);

        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.copyPixelsFromBuffer(buffer);
        return out;
    }

    /**
     * Runs sharpen, tools and blur from {@code srcTex}. Returns the texture holding
     * the result: one of the targets' full-size textures, or srcTex if filters are off.
     */
    private int runChain(int srcTex, Targets t, boolean filters) {
        if (!filters) return srcTex;
        int w = t.width, h = t.height;

        GLES20.glViewport(0, 0, w, h);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, t.fbo[0]);
        drawSharpenPass(srcTex, w, h);

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, t.fbo[1]);
        drawToolsPass(t.tex[0], w, h);

        if (params.blurType == FilterParams.BLUR_OFF) return t.tex[1];

        // Downscale, then two rounds of separable blur
        GLES20.glViewport(0, 0, t.blurWidth, t.blurHeight);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, t.fbo[2]);
        drawSimplePass(t.tex[1]);
        float dx = 1f / t.blurWidth;
        float dy = 1f / t.blurHeight;
        for (int i = 0; i < 2; i++) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, t.fbo[3]);
            drawBlurPass(t.tex[2], dx, 0);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, t.fbo[2]);
            drawBlurPass(t.tex[3], 0, dy);
        }

        GLES20.glViewport(0, 0, w, h);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, t.fbo[0]);
        drawBlurMixPass(t.tex[1], t.tex[2], (float) h / w);
        return t.tex[0];
    }

    private void updateToneTexture() {
        if (!toneDirty || curvesTexture == 0) return;
        toneDirty = false;
        byte[] lut = ToneLut.build(params, histogram);
        ByteBuffer buf = ByteBuffer.allocateDirect(lut.length);
        buf.put(lut);
        buf.rewind();
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, curvesTexture);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, ToneLut.SIZE, 1, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf);
    }

    // ------------------------------------------------------------------ passes

    private void bindQuad(int program, FloatBuffer texCoords) {
        int posLoc = GLES20.glGetAttribLocation(program, "position");
        int texLoc = GLES20.glGetAttribLocation(program, "inputTexCoord");
        GLES20.glEnableVertexAttribArray(posLoc);
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer);
        GLES20.glEnableVertexAttribArray(texLoc);
        GLES20.glVertexAttribPointer(texLoc, 2, GLES20.GL_FLOAT, false, 0, texCoords);
    }

    private void drawQuad(int program) {
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(GLES20.glGetAttribLocation(program, "position"));
        GLES20.glDisableVertexAttribArray(GLES20.glGetAttribLocation(program, "inputTexCoord"));
    }

    private void bindTexture(int program, String name, int unit, int texture) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, name), unit);
    }

    private void drawSharpenPass(int inputTexture, int w, int h) {
        GLES20.glUseProgram(sharpenProgram);
        bindQuad(sharpenProgram, texCoordBuffer);
        bindTexture(sharpenProgram, "sTexture", 0, inputTexture);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(sharpenProgram, "sharpen"), params.getSharpen());
        GLES20.glUniform1f(GLES20.glGetUniformLocation(sharpenProgram, "inputWidth"), (float) w);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(sharpenProgram, "inputHeight"), (float) h);
        drawQuad(sharpenProgram);
    }

    private void drawToolsPass(int inputTexture, int w, int h) {
        GLES20.glUseProgram(toolsProgram);
        bindQuad(toolsProgram, texCoordBuffer);
        bindTexture(toolsProgram, "sTexture", 0, inputTexture);

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, curvesTexture);
        GLES20.glUniform1i(toolsCurvesImageLoc, 1);

        GLES20.glUniform1f(toolsExposureLoc, params.getExposure());
        GLES20.glUniform1f(toolsContrastLoc, params.getContrast());
        GLES20.glUniform1f(toolsSaturationLoc, params.getSaturation());
        GLES20.glUniform1f(toolsWarmthLoc, params.getWarmth());
        GLES20.glUniform1f(toolsHighlightsLoc, params.getHighlights());
        GLES20.glUniform1f(toolsShadowsLoc, params.getShadows());
        GLES20.glUniform1f(toolsVignetteLoc, params.getVignette());
        GLES20.glUniform1f(toolsGrainLoc, params.getGrain());
        GLES20.glUniform1f(toolsFadeLoc, params.getFade());
        GLES20.glUniform1f(toolsWidthLoc, (float) w);
        GLES20.glUniform1f(toolsHeightLoc, (float) h);
        GLES20.glUniform1f(toolsSkipToneLoc, params.hasToneCurve() ? 0.0f : 1.0f);

        float[] sc = FilterParams.colorToVec3(params.shadowsTintColor);
        float[] hc = FilterParams.colorToVec3(params.highlightsTintColor);
        GLES20.glUniform1f(toolsShadowsTintIntensityLoc, params.getShadowsTintIntensity());
        GLES20.glUniform1f(toolsHighlightsTintIntensityLoc, params.getHighlightsTintIntensity());
        GLES20.glUniform3f(toolsShadowsTintColorLoc, sc[0], sc[1], sc[2]);
        GLES20.glUniform3f(toolsHighlightsTintColorLoc, hc[0], hc[1], hc[2]);

        drawQuad(toolsProgram);
    }

    private void drawSimplePass(int inputTexture) {
        GLES20.glUseProgram(simpleProgram);
        bindQuad(simpleProgram, texCoordBuffer);
        bindTexture(simpleProgram, "sTexture", 0, inputTexture);
        drawQuad(simpleProgram);
    }

    private void drawBlurPass(int inputTexture, float dx, float dy) {
        GLES20.glUseProgram(blurProgram);
        bindQuad(blurProgram, texCoordBuffer);
        bindTexture(blurProgram, "sTexture", 0, inputTexture);
        GLES20.glUniform2f(GLES20.glGetUniformLocation(blurProgram, "texelOffset"), dx, dy);
        drawQuad(blurProgram);
    }

    private void drawBlurMixPass(int sharpTex, int blurTex, float aspect) {
        int p = blurMixProgram;
        GLES20.glUseProgram(p);
        bindQuad(p, texCoordBuffer);
        bindTexture(p, "sTexture", 0, sharpTex);
        bindTexture(p, "blurTexture", 1, blurTex);
        GLES20.glUniform2f(GLES20.glGetUniformLocation(p, "center"), params.blurCenterX, params.blurCenterY);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(p, "aspect"), aspect);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(p, "sharpSize"), params.blurSize);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(p, "falloff"), Math.max(0.001f, params.blurFalloff));
        GLES20.glUniform1f(GLES20.glGetUniformLocation(p, "angle"), params.blurAngle);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(p, "linear"),
                params.blurType == FilterParams.BLUR_LINEAR ? 1f : 0f);
        drawQuad(p);
    }

    private void drawComposite(int baseTex, int overlayTex, FloatBuffer texCoords) {
        int p = compositeProgram;
        GLES20.glUseProgram(p);
        bindQuad(p, texCoords);
        bindTexture(p, "sTexture", 0, baseTex);
        bindTexture(p, "overlayTexture", 1, overlayTex != 0 ? overlayTex : baseTex);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(p, "hasOverlay"), overlayTex != 0 ? 1f : 0f);
        drawQuad(p);
    }

    // ----------------------------------------------------------------- cleanup

    private void cleanup() {
        if (!initialized) return;
        deleteTexture(previewSourceTex);
        deleteTexture(previewOverlayTex);
        deleteTexture(curvesTexture);
        deleteTargets(previewTargets);
        GLES20.glDeleteProgram(toolsProgram);
        GLES20.glDeleteProgram(sharpenProgram);
        GLES20.glDeleteProgram(simpleProgram);
        GLES20.glDeleteProgram(blurProgram);
        GLES20.glDeleteProgram(blurMixProgram);
        GLES20.glDeleteProgram(compositeProgram);

        egl.eglMakeCurrent(eglDisplay, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT);
        egl.eglDestroySurface(eglDisplay, eglSurface);
        egl.eglDestroyContext(eglDisplay, eglContext);
        egl.eglTerminate(eglDisplay);
        initialized = false;
    }

    // ------------------------------------------------------------- GL helpers

    private Targets createTargets(int w, int h) {
        Targets t = new Targets();
        t.width = w;
        t.height = h;
        float s = Math.min(1f, (float) BLUR_SIDE / Math.max(w, h));
        t.blurWidth = Math.max(1, Math.round(w * s));
        t.blurHeight = Math.max(1, Math.round(h * s));
        GLES20.glGenFramebuffers(4, t.fbo, 0);
        for (int i = 0; i < 4; i++) {
            int tw = i < 2 ? w : t.blurWidth;
            int th = i < 2 ? h : t.blurHeight;
            t.tex[i] = createEmptyTexture(tw, th);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, t.fbo[i]);
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                    GLES20.GL_TEXTURE_2D, t.tex[i], 0);
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        return t;
    }

    private static void deleteTargets(Targets t) {
        if (t == null) return;
        GLES20.glDeleteTextures(4, t.tex, 0);
        GLES20.glDeleteFramebuffers(4, t.fbo, 0);
    }

    private static void deleteTexture(int tex) {
        if (tex != 0) GLES20.glDeleteTextures(1, new int[]{tex}, 0);
    }

    private static void setTexParams() {
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
    }

    private static int createEmptyTexture(int w, int h) {
        int[] texId = new int[1];
        GLES20.glGenTextures(1, texId, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId[0]);
        setTexParams();
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        return texId[0];
    }

    private static int createTexture(Bitmap bitmap) {
        int[] texId = new int[1];
        GLES20.glGenTextures(1, texId, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId[0]);
        setTexParams();
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
        return texId[0];
    }

    private static Bitmap scaleTo(Bitmap src, int w, int h) {
        if (src.getWidth() == w && src.getHeight() == h) return src;
        return Bitmap.createScaledBitmap(src, w, h, true);
    }

    /** 256-bin luminance histogram, sampled on a grid of at most 256 x 256 pixels. */
    static int[] computeHistogram(Bitmap bitmap) {
        int[] hist = new int[256];
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int step = Math.max(1, Math.max(w, h) / 256);
        int[] row = new int[w];
        for (int y = 0; y < h; y += step) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x += step) {
                int c = row[x];
                int r = (c >> 16) & 0xFF;
                int g = (c >> 8) & 0xFF;
                int b = c & 0xFF;
                hist[(r * 299 + g * 587 + b * 114) / 1000]++;
            }
        }
        return hist;
    }

    private static int createProgram(String vertexSource, String fragmentSource) {
        int vertexShader = loadShader(GLES20.GL_VERTEX_SHADER, vertexSource);
        int fragmentShader = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource);

        int program = GLES20.glCreateProgram();
        GLES20.glAttachShader(program, vertexShader);
        GLES20.glAttachShader(program, fragmentShader);
        GLES20.glLinkProgram(program);

        int[] linkStatus = new int[1];
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0);
        if (linkStatus[0] != GLES20.GL_TRUE) {
            Log.e(TAG, "Program link error: " + GLES20.glGetProgramInfoLog(program));
            GLES20.glDeleteProgram(program);
            return 0;
        }
        return program;
    }

    private static int loadShader(int type, String source) {
        int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, source);
        GLES20.glCompileShader(shader);

        int[] compiled = new int[1];
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0);
        if (compiled[0] != GLES20.GL_TRUE) {
            Log.e(TAG, "Shader compile error: " + GLES20.glGetShaderInfoLog(shader));
            GLES20.glDeleteShader(shader);
            return 0;
        }
        return shader;
    }

    private static FloatBuffer createFloatBuffer(float[] data) {
        ByteBuffer bb = ByteBuffer.allocateDirect(data.length * 4);
        bb.order(ByteOrder.nativeOrder());
        FloatBuffer fb = bb.asFloatBuffer();
        fb.put(data);
        fb.position(0);
        return fb;
    }
}
