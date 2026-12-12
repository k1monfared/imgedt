package com.imgedt.editor;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.SurfaceTexture;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.imgedt.editor.crop.CropActivity;

import com.imgedt.editor.filter.CurveChannel;
import com.imgedt.editor.filter.FilterParams;
import com.imgedt.editor.filter.FilterRenderer;
import com.imgedt.editor.paint.PaintActivity;

import java.io.IOException;

/**
 * The editor's main screen: a live preview of the photo with Crop, Draw and Tune
 * (adjustments, tint, curves, blur), plus Save and Share.
 */
public class EditorActivity extends Activity {

    public static final String EXTRA_IMAGE_URI = "image_uri";
    /**
     * When true, the top bar shows Done instead of Share and Save, and the edited
     * photo is handed back with setResult: its content URI as the result's data,
     * and the photo that was opened in {@link #EXTRA_IMAGE_URI}.
     */
    public static final String EXTRA_RETURN_RESULT = "return_result";

    private static final int EXPORT_SAVE = 0;
    private static final int EXPORT_SHARE = 1;
    private static final int EXPORT_RETURN = 2;
    private static final int REQUEST_CROP = 100;
    private static final int REQUEST_PAINT = 101;
    private static final int REQUEST_WRITE_PERMISSION = 102;

    private static final int PANEL_HEIGHT_DP = 260;
    /** Longest side of the previews handed to the crop and draw screens. */
    private static final int SCREEN_PREVIEW_SIDE = 2048;

    private static final int PANEL_TOOLS = 0;
    private static final int PANEL_TINT = 1;
    private static final int PANEL_CURVES = 2;
    private static final int PANEL_BLUR = 3;

    // Slider rows, in Telegram's order. Indices into getToolValue/setToolValue.
    private static final String[] TOOL_NAMES = {
            "Enhance", "Exposure", "Contrast", "Saturation", "Warmth", "Fade",
            "Highlights", "Shadows", "Vignette", "Grain", "Sharpen"};
    private static final boolean[] TOOL_CENTERED = {
            false, true, true, true, true, false, true, true, false, false, false};

    private EditSession session;
    private FilterParams params;
    private FilterRenderer renderer;

    private FrameLayout previewArea;
    private FrameLayout photoFrame;
    private TextureView previewView;
    private BlurControlView blurControl;
    private ProgressBar progress;
    private View busyShield;

    private FrameLayout panelContent;
    private final View[] panels = new View[4];
    private final TextView[] panelTabs = new TextView[4];
    private TuneToolRow[] toolRows;
    private ImageView cropTab, drawTab, tuneTab;
    private CurvesView curvesView;
    private final TextView[] curveChannelButtons = new TextView[4];
    private final TextView[] blurButtons = new TextView[3];
    private LinearLayout shadowTintRow, highlightTintRow;
    private SeekBar shadowIntensity, highlightIntensity;

    private boolean unsaved;
    private boolean returnResult;
    private boolean busy;
    private boolean pendingSave;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable compareOn = () -> {
        if (renderer != null) renderer.setCompareMode(true);
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.setupFullscreen(this);
        returnResult = getIntent() != null && getIntent().getBooleanExtra(EXTRA_RETURN_RESULT, false);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        previewArea = new FrameLayout(this);
        FrameLayout.LayoutParams areaLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        areaLp.topMargin = dp(52);
        areaLp.bottomMargin = dp(PANEL_HEIGHT_DP);
        root.addView(previewArea, areaLp);

        photoFrame = new FrameLayout(this);
        previewArea.addView(photoFrame, new FrameLayout.LayoutParams(1, 1, Gravity.CENTER));
        previewView = new TextureView(this);
        photoFrame.addView(previewView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        blurControl = new BlurControlView(this);
        photoFrame.addView(blurControl, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        previewArea.setOnTouchListener(this::onPreviewTouch);
        previewArea.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) layoutPreview();
        });

        root.addView(buildTopBar(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52), Gravity.TOP));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackgroundColor(Ui.PANEL);
        root.addView(bottom, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(PANEL_HEIGHT_DP), Gravity.BOTTOM));

        bottom.addView(buildPanelTabs(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
        panelContent = new FrameLayout(this);
        bottom.addView(panelContent, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        bottom.addView(buildTabBar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        busyShield = new View(this);
        busyShield.setBackgroundColor(0x66000000);
        busyShield.setClickable(true);
        busyShield.setVisibility(View.GONE);
        root.addView(busyShield, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        progress = new ProgressBar(this);
        progress.setVisibility(View.GONE);
        root.addView(progress, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER));

        setContentView(root);
        Ui.padForSystemBars(root);

        previewView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
                startRenderer();
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
                if (renderer != null) renderer.onSurfaceSizeChanged(width, height);
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
                if (renderer != null) renderer.release();
                renderer = null;
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture surface) {
            }
        });

        session = EditSession.get();
        if (savedInstanceState != null && session != null && session.base != null) {
            sessionToken = savedInstanceState.getString(STATE_TOKEN);
            onSessionReady(savedInstanceState.getBoolean(STATE_UNSAVED));
        } else if (savedInstanceState != null && savedInstanceState.getString(STATE_TOKEN) != null) {
            // Android closed the app while it was in the background: rebuild the edit.
            restoreSession(savedInstanceState);
        } else {
            loadImage();
        }
    }

    private static final String STATE_UNSAVED = "unsaved";
    private static final String STATE_TOKEN = "session_token";
    private static final String STATE_FLOATS = "params_f";
    private static final String STATE_INTS = "params_i";

    /** Ties the layers kept in the cache to this edit. */
    private String sessionToken;
    /** The layers' version last written to the cache, or -1. */
    private int storedVersion = -1;

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean(STATE_UNSAVED, unsaved);
        if (session != null && sessionToken != null) {
            out.putString(STATE_TOKEN, sessionToken);
            out.putFloatArray(STATE_FLOATS, session.params.floatState());
            out.putIntArray(STATE_INTS, session.params.intState());
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Keep the cropped photo and drawings on disk while in the background. Sliders
        // travel in the saved state, so only crop and draw changes need writing.
        if (isFinishing() || session == null || session.base == null || sessionToken == null) return;
        if (session.version == storedVersion) return;
        final int version = session.version;
        final String token = sessionToken;
        final Bitmap base = session.baseEdited ? session.base : null;
        final Bitmap overlay = session.overlay;
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            try {
                SessionStore.write(app, token, base, overlay);
                main.post(() -> storedVersion = version);
            } catch (IOException | RuntimeException ignored) {
                // Without the files a restart falls back to the original photo and the sliders.
            }
        }, "ImgEdtKeep").start();
    }

    private void restoreSession(Bundle state) {
        final Uri uri = getIntent() != null ? getIntent().getParcelableExtra(EXTRA_IMAGE_URI) : null;
        final String token = state.getString(STATE_TOKEN);
        final float[] floats = state.getFloatArray(STATE_FLOATS);
        final int[] ints = state.getIntArray(STATE_INTS);
        final boolean wasUnsaved = state.getBoolean(STATE_UNSAVED);
        setBusy(true);
        new Thread(() -> {
            Bitmap base = null;
            Bitmap overlay = null;
            boolean baseEdited = false;
            try {
                if (SessionStore.has(this, token)) {
                    base = SessionStore.readBase(this);
                    baseEdited = base != null;
                    overlay = SessionStore.readOverlay(this);
                }
                if (base == null && uri != null) {
                    base = ImageUtils.decodeBitmapWithOrientation(getContentResolver(), uri);
                }
                if (overlay != null && base != null && (overlay.getWidth() != base.getWidth()
                        || overlay.getHeight() != base.getHeight())) {
                    overlay = null; // never draw a layer that doesn't line up
                }
            } catch (OutOfMemoryError e) {
                base = null;
            }
            final Bitmap b = base;
            final Bitmap o = overlay;
            final boolean edited = baseEdited;
            main.post(() -> {
                if (isFinishing()) return;
                setBusy(false);
                if (b == null) {
                    Toast.makeText(this, "Couldn't open this photo", Toast.LENGTH_SHORT).show();
                    finish();
                    return;
                }
                session = EditSession.start(b);
                session.overlay = o;
                session.drawingBase = o; // drawings come back flat after Android closes the app
                session.baseEdited = edited;
                session.params.restoreState(floats, ints);
                sessionToken = token;
                storedVersion = session.version;
                onSessionReady(wasUnsaved);
            });
        }, "ImgEdtRestore").start();
    }

    // ------------------------------------------------------------- loading

    private void loadImage() {
        Uri uri = getIntent() != null ? getIntent().getParcelableExtra(EXTRA_IMAGE_URI) : null;
        if (uri == null) {
            finish();
            return;
        }
        setBusy(true);
        sessionToken = Long.toHexString(System.nanoTime()) + Integer.toHexString(hashCode());
        storedVersion = -1;
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            SessionStore.clear(app);
            Bitmap bitmap;
            try {
                bitmap = ImageUtils.decodeBitmapWithOrientation(getContentResolver(), uri);
            } catch (OutOfMemoryError e) {
                bitmap = null;
            }
            final Bitmap result = bitmap;
            main.post(() -> {
                if (isFinishing()) return;
                setBusy(false);
                if (result == null) {
                    Toast.makeText(this, "Couldn't open this photo", Toast.LENGTH_SHORT).show();
                    finish();
                    return;
                }
                session = EditSession.start(result);
                onSessionReady(false);
            });
        }, "ImgEdtDecode").start();
    }

    private void onSessionReady(boolean wasUnsaved) {
        params = session.params;
        unsaved = wasUnsaved;
        blurControl.setParams(params);
        blurControl.setListener(this::render);
        buildPanels();
        showPanel(PANEL_TOOLS);
        selectTab(tuneTab);
        layoutPreview();
        startRenderer();
    }

    private void startRenderer() {
        if (renderer != null || session == null || session.base == null) return;
        if (!previewView.isAvailable()) return;
        renderer = new FilterRenderer(previewView, params);
        renderer.setSourceBitmap(session.base);
        renderer.setOverlayBitmap(session.overlay);
        renderer.start();
    }

    /** Sizes the preview to the photo's shape, centered in the free area. */
    private void layoutPreview() {
        if (session == null || session.base == null) return;
        int availW = previewArea.getWidth() - dp(16);
        int availH = previewArea.getHeight() - dp(16);
        if (availW <= 0 || availH <= 0) return;
        float aspect = (float) session.base.getWidth() / session.base.getHeight();
        int w, h;
        if (aspect > (float) availW / availH) {
            w = availW;
            h = Math.round(availW / aspect);
        } else {
            h = availH;
            w = Math.round(availH * aspect);
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) photoFrame.getLayoutParams();
        if (lp.width != w || lp.height != h) {
            lp.width = w;
            lp.height = h;
            photoFrame.setLayoutParams(lp);
        }
    }

    // ---------------------------------------------------------- top bar

    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Ui.PANEL);
        bar.setPadding(dp(4), 0, dp(4), 0);

        TextView cancel = Ui.textButton(this, "Cancel");
        cancel.setOnClickListener(v -> confirmExit());
        bar.addView(cancel);
        Ui.addSpacer(bar);

        TextView revert = Ui.textButton(this, "Revert");
        revert.setOnClickListener(v -> confirmRevert());
        bar.addView(revert);

        if (returnResult) {
            TextView done = Ui.textButton(this, "Done");
            done.setTextColor(Ui.ACCENT);
            done.setOnClickListener(v -> done());
            bar.addView(done);
            return bar;
        }

        TextView share = Ui.textButton(this, "Share");
        share.setOnClickListener(v -> share());
        bar.addView(share);

        TextView save = Ui.textButton(this, "Save");
        save.setTextColor(Ui.ACCENT);
        save.setOnClickListener(v -> save());
        bar.addView(save);
        return bar;
    }

    // -------------------------------------------------------- tab bar

    private View buildTabBar() {
        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setGravity(Gravity.CENTER);
        tabBar.setBackgroundColor(0x20FFFFFF);

        cropTab = Ui.iconButton(this, R.drawable.ic_tab_crop);
        cropTab.setContentDescription("Crop and rotate");
        cropTab.setOnClickListener(v -> openScreen(REQUEST_CROP));
        tabBar.addView(cropTab, new LinearLayout.LayoutParams(0, dp(52), 1));

        tuneTab = Ui.iconButton(this, R.drawable.ic_tab_tune);
        tuneTab.setContentDescription("Adjust");
        tuneTab.setOnClickListener(v -> selectTab(tuneTab));
        tabBar.addView(tuneTab, new LinearLayout.LayoutParams(0, dp(52), 1));

        drawTab = Ui.iconButton(this, R.drawable.ic_tab_draw);
        drawTab.setContentDescription("Draw, text and stickers");
        drawTab.setOnClickListener(v -> openScreen(REQUEST_PAINT));
        tabBar.addView(drawTab, new LinearLayout.LayoutParams(0, dp(52), 1));
        return tabBar;
    }

    private void selectTab(ImageView selected) {
        for (ImageView t : new ImageView[]{cropTab, drawTab, tuneTab}) {
            t.setColorFilter(t == selected ? Ui.ACCENT : Color.WHITE, PorterDuff.Mode.SRC_IN);
        }
    }

    // ------------------------------------------------------ tune panels

    private View buildPanelTabs() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        String[] names = {"Tools", "Tint", "Curves", "Blur"};
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            TextView tv = Ui.textButton(this, names[i]);
            tv.setOnClickListener(v -> showPanel(index));
            panelTabs[i] = tv;
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        return row;
    }

    private void buildPanels() {
        panelContent.removeAllViews();
        panels[PANEL_TOOLS] = buildToolsPanel();
        panels[PANEL_TINT] = buildTintPanel();
        panels[PANEL_CURVES] = buildCurvesPanel();
        panels[PANEL_BLUR] = buildBlurPanel();
        for (View p : panels) {
            p.setVisibility(View.GONE);
            panelContent.addView(p, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    private void showPanel(int index) {
        selectTab(tuneTab);
        for (int i = 0; i < panels.length; i++) {
            if (panels[i] != null) panels[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
            panelTabs[i].setTextColor(i == index ? Ui.ACCENT : Color.WHITE);
        }
        blurControl.setActive(index == PANEL_BLUR);
    }

    private View buildToolsPanel() {
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(4), 0, dp(4));
        scroll.addView(list);

        toolRows = new TuneToolRow[TOOL_NAMES.length];
        for (int i = 0; i < TOOL_NAMES.length; i++) {
            TuneToolRow row = new TuneToolRow(this, i, TOOL_NAMES[i], TOOL_CENTERED[i], getToolValue(i),
                    (tool, value) -> {
                        setToolValue(tool, value);
                        if (tool == 0 && renderer != null) renderer.markToneDirty();
                        render();
                    });
            toolRows[i] = row;
            list.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return scroll;
    }

    private float getToolValue(int index) {
        switch (index) {
            case 0: return params.enhanceValue;
            case 1: return params.exposureValue;
            case 2: return params.contrastValue;
            case 3: return params.saturationValue;
            case 4: return params.warmthValue;
            case 5: return params.fadeValue;
            case 6: return params.highlightsValue;
            case 7: return params.shadowsValue;
            case 8: return params.vignetteValue;
            case 9: return params.grainValue;
            case 10: return params.sharpenValue;
            default: return 0;
        }
    }

    private void setToolValue(int index, float value) {
        switch (index) {
            case 0: params.enhanceValue = value; break;
            case 1: params.exposureValue = value; break;
            case 2: params.contrastValue = value; break;
            case 3: params.saturationValue = value; break;
            case 4: params.warmthValue = value; break;
            case 5: params.fadeValue = value; break;
            case 6: params.highlightsValue = value; break;
            case 7: params.shadowsValue = value; break;
            case 8: params.vignetteValue = value; break;
            case 9: params.grainValue = value; break;
            case 10: params.sharpenValue = value; break;
        }
    }

    private View buildTintPanel() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(8));

        box.addView(label("Shadows"));
        shadowTintRow = new LinearLayout(this);
        box.addView(shadowTintRow);
        shadowIntensity = intensityBar(true);
        box.addView(shadowIntensity);

        box.addView(label("Highlights"));
        highlightTintRow = new LinearLayout(this);
        box.addView(highlightTintRow);
        highlightIntensity = intensityBar(false);
        box.addView(highlightIntensity);

        refreshTintRows();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        return scroll;
    }

    private TextView label(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(0xCCFFFFFF);
        tv.setPadding(0, dp(4), 0, dp(4));
        return tv;
    }

    private SeekBar intensityBar(boolean shadows) {
        SeekBar bar = new SeekBar(this);
        bar.setMax(100);
        bar.setProgress(Math.round(shadows ? params.shadowsTintIntensity : params.highlightsTintIntensity));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (!fromUser) return;
                if (shadows) params.shadowsTintIntensity = p;
                else params.highlightsTintIntensity = p;
                render();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        return bar;
    }

    private void refreshTintRows() {
        fillTintRow(shadowTintRow, FilterParams.SHADOW_TINTS, params.shadowsTintColor, true);
        fillTintRow(highlightTintRow, FilterParams.HIGHLIGHT_TINTS, params.highlightsTintColor, false);
        shadowIntensity.setEnabled(params.shadowsTintColor != 0);
        highlightIntensity.setEnabled(params.highlightsTintColor != 0);
        shadowIntensity.setProgress(Math.round(params.shadowsTintIntensity));
        highlightIntensity.setProgress(Math.round(params.highlightsTintIntensity));
    }

    private void fillTintRow(LinearLayout row, int[] colors, int selected, boolean shadows) {
        row.removeAllViews();
        for (int color : colors) {
            View sw = new View(this);
            boolean isSel = color == selected;
            int fill = color == 0 ? 0x30FFFFFF : color;
            sw.setBackground(Ui.circle(fill, isSel ? Color.WHITE : 0x40FFFFFF, dp(isSel ? 3 : 1)));
            sw.setContentDescription(color == 0 ? "No tint" : "Tint color");
            sw.setOnClickListener(v -> {
                if (shadows) params.shadowsTintColor = color;
                else params.highlightsTintColor = color;
                refreshTintRows();
                render();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(30), dp(30));
            lp.rightMargin = dp(10);
            row.addView(sw, lp);
        }
    }

    private View buildCurvesPanel() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout channels = new LinearLayout(this);
        channels.setGravity(Gravity.CENTER);
        String[] names = {"All", "Red", "Green", "Blue"};
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            TextView tv = Ui.textButton(this, names[i]);
            tv.setOnClickListener(v -> selectCurve(index));
            curveChannelButtons[i] = tv;
            channels.addView(tv);
        }
        TextView reset = Ui.textButton(this, "Reset");
        reset.setOnClickListener(v -> {
            params.curveLuminance.reset();
            params.curveRed.reset();
            params.curveGreen.reset();
            params.curveBlue.reset();
            curvesView.invalidate();
            if (renderer != null) renderer.markToneDirty();
            unsaved = true;
        });
        channels.addView(reset);
        box.addView(channels, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));

        curvesView = new CurvesView(this);
        curvesView.setListener(() -> {
            unsaved = true;
            if (renderer != null) renderer.markToneDirty();
        });
        box.addView(curvesView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        selectCurve(0);
        return box;
    }

    private void selectCurve(int index) {
        CurveChannel[] curves = {params.curveLuminance, params.curveRed, params.curveGreen, params.curveBlue};
        int[] colors = {Color.WHITE, 0xFFFF6B6B, 0xFF6BDB7B, 0xFF6BA8FF};
        curvesView.setCurve(curves[index], colors[index]);
        for (int i = 0; i < curveChannelButtons.length; i++) {
            curveChannelButtons[i].setTextColor(i == index ? Ui.ACCENT : Color.WHITE);
        }
    }

    private View buildBlurPanel() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        String[] names = {"Off", "Radial", "Linear"};
        int[] types = {FilterParams.BLUR_OFF, FilterParams.BLUR_RADIAL, FilterParams.BLUR_LINEAR};
        for (int i = 0; i < names.length; i++) {
            final int type = types[i];
            TextView tv = Ui.textButton(this, names[i]);
            tv.setOnClickListener(v -> {
                params.blurType = type;
                refreshBlurButtons();
                blurControl.invalidate();
                render();
            });
            blurButtons[i] = tv;
            row.addView(tv);
        }
        box.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        TextView hint = label("Drag on the photo to move the sharp area. Pinch to resize; twist to turn the linear band.");
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(24), dp(8), dp(24), 0);
        box.addView(hint);
        refreshBlurButtons();
        return box;
    }

    private void refreshBlurButtons() {
        for (int i = 0; i < blurButtons.length; i++) {
            blurButtons[i].setTextColor(i == params.blurType ? Ui.ACCENT : Color.WHITE);
        }
    }

    private void render() {
        unsaved = true;
        if (renderer != null) renderer.requestRender();
    }

    // --------------------------------------------------- compare (hold)

    private boolean onPreviewTouch(View v, MotionEvent e) {
        if (blurControl.isActive() && params != null && params.blurType != FilterParams.BLUR_OFF) {
            return false;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                main.postDelayed(compareOn, 120);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                main.removeCallbacks(compareOn);
                if (renderer != null) renderer.setCompareMode(false);
                return true;
        }
        return true;
    }

    // --------------------------------------------------- crop and draw

    private void openScreen(int request) {
        if (busy || renderer == null || session == null) return;
        setBusy(true);
        FilterRenderer r = renderer;
        new Thread(() -> {
            Bitmap withOverlay = r.renderToBitmap(SCREEN_PREVIEW_SIDE, true);
            Bitmap withoutOverlay = request == REQUEST_PAINT && session.overlay != null
                    ? r.renderToBitmap(SCREEN_PREVIEW_SIDE, false) : withOverlay;
            main.post(() -> {
                setBusy(false);
                if (isFinishing()) return;
                session.preview = withOverlay;
                session.previewNoOverlay = withoutOverlay;
                Class<?> target = request == REQUEST_CROP ? CropActivity.class : PaintActivity.class;
                selectTab(request == REQUEST_CROP ? cropTab : drawTab);
                startActivityForResult(new Intent(this, target), request);
                overridePendingTransition(0, 0);
            });
        }, "ImgEdtPreview").start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (session == null) return;
        session.clearPreviews();
        if (resultCode == RESULT_OK) {
            unsaved = true;
            if (renderer != null) {
                renderer.setSourceBitmap(session.base);
                renderer.setOverlayBitmap(session.overlay);
            }
            layoutPreview();
        }
        selectTab(tuneTab);
    }

    // ---------------------------------------------------- save / share

    private void save() {
        if (busy || renderer == null) return;
        if (ImageUtils.needsLegacyWritePermission()
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            pendingSave = true;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST_WRITE_PERMISSION);
            return;
        }
        export(EXPORT_SAVE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        if (requestCode == REQUEST_WRITE_PERMISSION) {
            boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            if (granted && pendingSave) export(EXPORT_SAVE);
            else if (!granted) Toast.makeText(this, "Saving needs access to your photos", Toast.LENGTH_SHORT).show();
            pendingSave = false;
        }
    }

    private void share() {
        if (busy || renderer == null) return;
        export(EXPORT_SHARE);
    }

    /** Hands the edited photo back to the screen that opened the editor. */
    private void done() {
        if (busy || renderer == null) return;
        if (!unsaved) {
            setResult(RESULT_CANCELED);
            finish();
            return;
        }
        export(EXPORT_RETURN);
    }

    private void export(int mode) {
        final boolean forShare = mode != EXPORT_SAVE;
        setBusy(true);
        FilterRenderer r = renderer;
        new Thread(() -> {
            String error = null;
            Uri uri = null;
            Bitmap result = null;
            try {
                result = r.renderToBitmap(0, true);
                Uri source = getIntent() != null
                        ? (Uri) getIntent().getParcelableExtra(EXTRA_IMAGE_URI) : null;
                java.util.Map<String, String> exif =
                        ImageUtils.readKeptExif(getContentResolver(), source);
                if (result == null) {
                    error = "Couldn't render the photo";
                } else if (forShare) {
                    uri = ImageUtils.writeShareFile(this, result, exif);
                } else {
                    uri = ImageUtils.saveToGallery(this, result, exif);
                }
            } catch (Exception e) {
                error = forShare ? "Couldn't prepare the photo to share" : "Couldn't save the photo";
            } catch (OutOfMemoryError e) {
                error = "Not enough memory for this photo";
            } finally {
                if (result != null) result.recycle();
            }
            final String err = error;
            final Uri out = uri;
            main.post(() -> {
                setBusy(false);
                if (isFinishing()) return;
                if (err != null) {
                    Toast.makeText(this, err, Toast.LENGTH_SHORT).show();
                    return;
                }
                unsaved = false;
                if (mode == EXPORT_RETURN) {
                    Intent back = new Intent();
                    back.setData(out);
                    back.putExtra(EXTRA_IMAGE_URI, (Uri) getIntent().getParcelableExtra(EXTRA_IMAGE_URI));
                    back.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    setResult(RESULT_OK, back);
                    finish();
                } else if (mode == EXPORT_SHARE) {
                    Intent send = ShareIntents.build(getContentResolver(),
                            java.util.Collections.singletonList(out));
                    startActivity(Intent.createChooser(send, "Share photo"));
                } else {
                    Toast.makeText(this, "Saved to Pictures/" + ImageUtils.SAVE_FOLDER, Toast.LENGTH_SHORT).show();
                }
            });
        }, "ImgEdtExport").start();
    }

    private void setBusy(boolean b) {
        busy = b;
        progress.setVisibility(b ? View.VISIBLE : View.GONE);
        busyShield.setVisibility(b ? View.VISIBLE : View.GONE);
    }

    // ------------------------------------------------ revert and exit

    private void confirmRevert() {
        if (session == null || busy) return;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setMessage("Undo all edits and go back to the original photo?")
                .setPositiveButton("Revert", (d, w) -> {
                    session.end();
                    if (renderer != null) renderer.release();
                    renderer = null;
                    loadImage(); // starts a new renderer once the photo is loaded
                })
                .setNegativeButton("Keep", null)
                .show();
    }

    @Override
    public void onBackPressed() {
        confirmExit();
    }

    private void confirmExit() {
        if (!unsaved) {
            finish();
            return;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setMessage("Discard your edits?")
                .setPositiveButton("Discard", (d, w) -> finish())
                .setNegativeButton("Keep editing", null)
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        main.removeCallbacksAndMessages(null);
        if (isFinishing()) {
            if (renderer != null) renderer.release();
            renderer = null;
            EditSession.end();
            final android.content.Context app = getApplicationContext();
            new Thread(() -> SessionStore.clear(app), "ImgEdtClear").start();
        }
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
