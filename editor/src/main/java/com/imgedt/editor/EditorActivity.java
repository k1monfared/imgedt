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
import android.util.TypedValue;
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
import android.widget.TextView;
import android.widget.Toast;

import com.imgedt.editor.crop.CropActivity;

import com.imgedt.editor.filter.CurveChannel;
import com.imgedt.editor.filter.FilterParams;
import com.imgedt.editor.filter.FilterRenderer;
import com.imgedt.editor.paint.PaintActivity;

import java.io.File;
import java.io.IOException;

/**
 * The editor's main screen: a live preview of the photo with Crop, Draw and Tune
 * (adjustments, tint, curves, blur).
 *
 * Done (or Back) saves the edit over the photo it came from, keeping the original and
 * the edit in {@link PhotoHistory}, so the photo opens again with its edit still
 * adjustable and Original can bring the photo back as it was. Share is a side action.
 */
public class EditorActivity extends Activity {

    public static final String EXTRA_IMAGE_URI = "image_uri";
    /**
     * When true, the top bar shows Done instead of Share and Save, and the edited
     * photo is handed back with setResult: its content URI as the result's data,
     * and the photo that was opened in {@link #EXTRA_IMAGE_URI}.
     */
    public static final String EXTRA_RETURN_RESULT = "return_result";

    private static final int EXPORT_SHARE = 1;
    private static final int EXPORT_RETURN = 2;
    private static final int REQUEST_CROP = 100;
    private static final int REQUEST_PAINT = 101;
    private static final int REQUEST_WRITE_PERMISSION = 102;
    private static final int REQUEST_WRITE_ACCESS = 103;
    private static final int REQUEST_MANAGE_MEDIA = 104;
    private static final String PREFS = "editor";
    /** Set once the person has been offered Android 12's one-time "Media management" access. */
    private static final String PREF_MANAGE_MEDIA_OFFERED = "manage_media_offered";

    /** Panel tabs, then about three and a half slider rows (the cut row shows there's more), then the bottom bar. */
    private static final int PANEL_HEIGHT_DP = 40 + 150 + 48;
    /** Longest side of the previews handed to the crop and draw screens. */
    private static final int SCREEN_PREVIEW_SIDE = 2048;

    // Telegram's three tune modes, in the order of its icons.
    private static final int PANEL_TOOLS = 0;
    private static final int PANEL_BLUR = 1;
    private static final int PANEL_CURVES = 2;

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
    private final View[] panels = new View[3];
    private final ImageView[] panelTabs = new ImageView[3];
    private TuneToolRow[] toolRows;
    private ImageView cropTab, drawTab, tuneTab;
    private CurvesView curvesView;
    private final RadioDot[] curveChannelButtons = new RadioDot[4];
    private final TextView[] blurButtons = new TextView[3];
    private TintToolRow shadowTintRow, highlightTintRow;

    private boolean unsaved;
    private boolean returnResult;
    private boolean busy;
    /** Runs again once Android 9 or older grants the storage permission. */
    private Runnable pendingPermission;
    /** What to do once the current photo is saved: open the next one, or null to close. */
    private Runnable afterSave;
    /** On Android 10, the person said no to the storage permission: ask per photo instead. */
    private static boolean legacyPermissionRefused;
    /** Swiping the photo sideways to the next or previous one. */
    private float swipeDownX, swipeDownY;
    private boolean swiping;
    private android.animation.ValueAnimator swipeAnim;
    /** The photo being edited, as it was opened. */
    private Uri photoUri;
    /** Where the photo's pixels come from: the kept original once the photo was edited before. */
    private Uri sourceUri;
    /** True when the photo was saved over before and its original is kept. */
    private boolean hasHistory;
    /** A write over the photo that waits for the person's agreement in a system dialog. */
    private File pendingWrite;
    private boolean pendingWriteIsRevert;
    private boolean pendingFirstSave;
    private TextView originalButton;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable compareOn = () -> {
        if (renderer != null) renderer.setCompareMode(true);
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.setupFullscreen(this);
        returnResult = getIntent() != null && getIntent().getBooleanExtra(EXTRA_RETURN_RESULT, false);
        photoUri = getIntent() != null ? getIntent().getParcelableExtra(EXTRA_IMAGE_URI) : null;
        sourceUri = photoUri;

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
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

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
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            Bitmap base = null;
            Bitmap overlay = null;
            boolean baseEdited = false;
            Source src = findSource(app, uri, false);
            try {
                if (SessionStore.has(this, token)) {
                    base = SessionStore.readBase(this);
                    baseEdited = base != null;
                    overlay = SessionStore.readOverlay(this);
                }
                if (base == null && src.uri != null) {
                    base = ImageUtils.decodeBitmapWithOrientation(getContentResolver(), src.uri);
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
                sourceUri = src.uri;
                hasHistory = src.history;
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
            Source src = findSource(app, uri, true);
            PhotoHistory.State state = src.state;
            Bitmap bitmap;
            try {
                bitmap = state != null && state.base != null ? state.base
                        : ImageUtils.decodeBitmapWithOrientation(getContentResolver(), src.uri);
            } catch (OutOfMemoryError e) {
                bitmap = null;
            }
            if (state != null && state.overlay != null && bitmap != null
                    && (state.overlay.getWidth() != bitmap.getWidth()
                    || state.overlay.getHeight() != bitmap.getHeight())) {
                state.overlay = null; // never draw a layer that doesn't line up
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
                sourceUri = src.uri;
                hasHistory = src.history;
                session = EditSession.start(result);
                if (state != null) {
                    // Saved before: the edit comes back on top of the original, still adjustable.
                    session.baseEdited = state.base != null;
                    session.overlay = state.overlay;
                    session.drawingBase = state.overlay;
                    if (state.floats != null && state.ints != null) {
                        session.params.restoreState(state.floats, state.ints);
                    }
                }
                onSessionReady(false);
            });
        }, "ImgEdtDecode").start();
    }

    /** Where to read a photo from, and its kept edit when it was saved over before. */
    static final class Source {
        Uri uri;
        boolean history;
        PhotoHistory.State state;
    }

    private Source findSource(android.content.Context app, Uri uri, boolean withState) {
        Source src = new Source();
        src.uri = uri;
        if (returnResult || uri == null || !PhotoHistory.has(app, uri)) return src;
        long[] now = PhotoHistory.fingerprint(app.getContentResolver(), uri);
        if (PhotoHistory.matches(app, uri, now)) {
            src.uri = PhotoHistory.originalUri(app, uri);
            src.history = true;
            if (withState) src.state = PhotoHistory.readState(app, uri);
        } else if (now != null) {
            // Another app changed the photo since: the kept edit no longer describes it.
            PhotoHistory.forget(app, uri);
        }
        return src;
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
        refreshOriginalButton();
        if (pendingSlideIn) {
            pendingSlideIn = false;
            // Give the new photo a moment to draw before it slides into place.
            main.postDelayed(() -> settleSwipe(0), 60);
        } else {
            photoFrame.setTranslationX(0);
        }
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

    /** Original at the top left; Share, a side action, at the top right. */
    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(4), 0, dp(4), 0);

        originalButton = Ui.textButton(this, "Original");
        originalButton.setContentDescription("Go back to the original photo");
        originalButton.setOnClickListener(v -> confirmRevert());
        bar.addView(originalButton);
        Ui.addSpacer(bar);

        if (!returnResult) {
            ImageView share = Ui.iconButton(this, R.drawable.ic_share);
            share.setContentDescription("Share");
            share.setOnClickListener(v -> share());
            bar.addView(share, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        return bar;
    }

    /** Dims Original when there is nothing to go back from. */
    private void refreshOriginalButton() {
        if (originalButton == null) return;
        boolean any = hasHistory || unsaved;
        originalButton.setAlpha(any ? 1f : 0.4f);
    }

    // -------------------------------------------------------- tab bar

    /** Cancel at the bottom left, Done at the bottom right, the tools between: Telegram's layout. */
    private View buildTabBar() {
        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setGravity(Gravity.CENTER_VERTICAL);

        ImageView cancel = Ui.iconButton(this, R.drawable.ic_close);
        cancel.setContentDescription("Cancel");
        cancel.setOnClickListener(v -> confirmExit());
        tabBar.addView(cancel, new LinearLayout.LayoutParams(dp(56), dp(48)));

        cropTab = Ui.iconButton(this, R.drawable.ic_tab_crop);
        cropTab.setContentDescription("Crop and rotate");
        cropTab.setOnClickListener(v -> openScreen(REQUEST_CROP));
        tabBar.addView(cropTab, new LinearLayout.LayoutParams(0, dp(48), 1));

        tuneTab = Ui.iconButton(this, R.drawable.ic_tab_tune);
        tuneTab.setContentDescription("Adjust");
        tuneTab.setOnClickListener(v -> selectTab(tuneTab));
        tabBar.addView(tuneTab, new LinearLayout.LayoutParams(0, dp(48), 1));

        drawTab = Ui.iconButton(this, R.drawable.ic_tab_draw);
        drawTab.setContentDescription("Draw, text and stickers");
        drawTab.setOnClickListener(v -> openScreen(REQUEST_PAINT));
        tabBar.addView(drawTab, new LinearLayout.LayoutParams(0, dp(48), 1));

        ImageView done = Ui.iconButton(this, R.drawable.ic_done);
        done.setContentDescription(returnResult ? "Done" : "Save");
        done.setColorFilter(Ui.ACCENT, PorterDuff.Mode.SRC_IN);
        done.setOnClickListener(v -> finishEditing());
        tabBar.addView(done, new LinearLayout.LayoutParams(dp(56), dp(48)));
        return tabBar;
    }

    private void selectTab(ImageView selected) {
        for (ImageView t : new ImageView[]{cropTab, drawTab, tuneTab}) {
            t.setColorFilter(t == selected ? Ui.ACCENT : Color.WHITE, PorterDuff.Mode.SRC_IN);
        }
    }

    // ------------------------------------------------------ tune panels

    private View buildPanelTabs() {
        // Telegram's tune, blur and curves icons, side by side in the middle.
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        int[] icons = {R.drawable.ic_tab_tune, R.drawable.ic_mode_blur, R.drawable.ic_mode_curves};
        String[] names = {"Adjust", "Blur", "Curves"};
        for (int i = 0; i < icons.length; i++) {
            final int index = i;
            ImageView iv = Ui.iconButton(this, icons[i]);
            iv.setContentDescription(names[i]);
            iv.setOnClickListener(v -> showPanel(index));
            panelTabs[i] = iv;
            row.addView(iv, new LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.MATCH_PARENT));
        }
        return row;
    }

    private void buildPanels() {
        panelContent.removeAllViews();
        panels[PANEL_TOOLS] = buildToolsPanel();
        panels[PANEL_BLUR] = buildBlurPanel();
        panels[PANEL_CURVES] = buildCurvesPanel();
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
            panelTabs[i].setColorFilter(i == index ? Ui.ACCENT : Color.WHITE, PorterDuff.Mode.SRC_IN);
        }
        blurControl.setActive(index == PANEL_BLUR);
        // As in Telegram, the curve is drawn over the photo itself.
        if (curvesView != null) curvesView.setVisibility(index == PANEL_CURVES ? View.VISIBLE : View.GONE);
    }

    private View buildToolsPanel() {
        ScrollView scroll = new ScrollView(this);
        // The panel shows three and a half rows, so the cut row, the fade and the
        // scroll bar all say the list goes on.
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(28));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, dp(4));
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
        // Telegram ends the list with the two tint rows; its tint strength is fixed at half.
        shadowTintRow = new TintToolRow(this, "Tint shadows", FilterParams.SHADOW_TINTS,
                params.shadowsTintColor, color -> {
                    params.shadowsTintColor = color;
                    params.shadowsTintIntensity = 50;
                    render();
                });
        list.addView(shadowTintRow);
        highlightTintRow = new TintToolRow(this, "Tint highlights", FilterParams.HIGHLIGHT_TINTS,
                params.highlightsTintColor, color -> {
                    params.highlightsTintColor = color;
                    params.highlightsTintIntensity = 50;
                    render();
                });
        list.addView(highlightTintRow);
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

    private View buildCurvesPanel() {
        // The curve itself sits over the photo; the panel only picks the channel,
        // with Telegram's colored radio buttons.
        if (curvesView != null) photoFrame.removeView(curvesView);
        curvesView = new CurvesView(this);
        curvesView.setVisibility(View.GONE);
        curvesView.setListener(() -> {
            unsaved = true;
            refreshOriginalButton();
            if (renderer != null) renderer.markToneDirty();
        });
        photoFrame.addView(curvesView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        FrameLayout box = new FrameLayout(this);
        LinearLayout channels = new LinearLayout(this);
        String[] names = {"All", "Red", "Green", "Blue"};
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            RadioDot dot = new RadioDot(this, 20);
            dot.setColor(CURVE_COLORS[i]);
            item.addView(dot, new LinearLayout.LayoutParams(dp(30), dp(30)));
            TextView tv = new TextView(this);
            tv.setText(names[i]);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            tv.setTextColor(CURVE_COLORS[i]);
            tv.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = dp(8);
            item.addView(tv, tlp);
            item.setContentDescription(names[i] + " curve");
            item.setOnClickListener(v -> selectCurve(index));
            curveChannelButtons[i] = dot;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = i == 0 ? 0 : dp(30);
            channels.addView(item, lp);
        }
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        clp.topMargin = dp(24);
        box.addView(channels, clp);
        selectCurve(0);
        return box;
    }

    // Telegram's channel colors: white, red, green, blue.
    private static final int[] CURVE_COLORS = {Color.WHITE, 0xFFE64D4D, 0xFF5ABB5F, 0xFF3DADEE};

    private void selectCurve(int index) {
        CurveChannel[] curves = {params.curveLuminance, params.curveRed, params.curveGreen, params.curveBlue};
        curvesView.setCurve(curves[index], CURVE_COLORS[index]);
        for (int i = 0; i < curveChannelButtons.length; i++) {
            curveChannelButtons[i].setChecked(i == index, curvesView.isAttachedToWindow());
        }
    }

    private View buildBlurPanel() {
        // Telegram's three blur choices, each an icon over its name.
        FrameLayout box = new FrameLayout(this);
        LinearLayout row = new LinearLayout(this);
        String[] names = {"Off", "Radial", "Linear"};
        int[] icons = {R.drawable.ic_blur_off, R.drawable.ic_blur_radial, R.drawable.ic_blur_linear};
        int[] types = {FilterParams.BLUR_OFF, FilterParams.BLUR_RADIAL, FilterParams.BLUR_LINEAR};
        for (int i = 0; i < names.length; i++) {
            final int type = types[i];
            TextView tv = new TextView(this);
            tv.setText(names[i]);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            tv.setGravity(Gravity.CENTER_HORIZONTAL);
            tv.setCompoundDrawablePadding(dp(2));
            tv.setCompoundDrawablesWithIntrinsicBounds(0, icons[i], 0, 0);
            tv.setOnClickListener(v -> {
                params.blurType = type;
                refreshBlurButtons();
                blurControl.invalidate();
                render();
            });
            blurButtons[i] = tv;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(80), dp(60));
            lp.leftMargin = i == 0 ? 0 : dp(20);
            row.addView(tv, lp);
        }
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        rlp.topMargin = dp(24);
        box.addView(row, rlp);
        refreshBlurButtons();
        return box;
    }

    private void refreshBlurButtons() {
        for (int i = 0; i < blurButtons.length; i++) {
            int color = i == params.blurType ? Ui.ACCENT : Color.WHITE;
            blurButtons[i].setTextColor(color);
            for (android.graphics.drawable.Drawable d : blurButtons[i].getCompoundDrawables()) {
                if (d != null) d.mutate().setColorFilter(color, PorterDuff.Mode.SRC_IN);
            }
        }
    }

    private void render() {
        unsaved = true;
        refreshOriginalButton();
        if (renderer != null) renderer.requestRender();
    }

    // --------------------------------------------------- compare (hold)

    private boolean onPreviewTouch(View v, MotionEvent e) {
        if (blurControl.isActive() && params != null && params.blurType != FilterParams.BLUR_OFF) {
            return false;
        }
        boolean canSwipe = !returnResult && !busy && session != null && renderer != null
                && PhotoNavigator.canMove(photoUri);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                swipeDownX = e.getX();
                swipeDownY = e.getY();
                swiping = false;
                main.postDelayed(compareOn, 120);
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (swiping) settleSwipe(0);
                swiping = false;
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - swipeDownX;
                float dy = e.getY() - swipeDownY;
                if (!swiping && canSwipe && e.getPointerCount() == 1
                        && Math.abs(dx) > dp(12) && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    swiping = true;
                    main.removeCallbacks(compareOn);
                    if (renderer != null) renderer.setCompareMode(false);
                }
                if (swiping) {
                    // The photo follows the finger, slowed down where there is nothing to go to.
                    int step = dx < 0 ? 1 : -1;
                    boolean open = PhotoNavigator.neighbor(photoUri, step) != null;
                    photoFrame.setTranslationX(open ? dx : dx / 4f);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                main.removeCallbacks(compareOn);
                if (renderer != null) renderer.setCompareMode(false);
                if (swiping) {
                    swiping = false;
                    float dx = e.getX() - swipeDownX;
                    int step = dx < 0 ? 1 : -1;
                    boolean far = Math.abs(dx) > previewArea.getWidth() / 4f;
                    if (e.getActionMasked() == MotionEvent.ACTION_UP && far
                            && PhotoNavigator.neighbor(photoUri, step) != null) {
                        moveTo(step);
                    } else {
                        settleSwipe(0);
                    }
                }
                return true;
        }
        return true;
    }

    /** Slides the photo to {@code target} (a translation), then runs {@code then}. */
    private void slidePhoto(float target, Runnable then) {
        if (swipeAnim != null) swipeAnim.cancel();
        swipeAnim = android.animation.ValueAnimator.ofFloat(photoFrame.getTranslationX(), target);
        swipeAnim.setDuration(180);
        swipeAnim.setInterpolator(new android.view.animation.DecelerateInterpolator());
        swipeAnim.addUpdateListener(a -> photoFrame.setTranslationX((float) a.getAnimatedValue()));
        if (then != null) {
            swipeAnim.addListener(new android.animation.AnimatorListenerAdapter() {
                private boolean cancelled;

                @Override
                public void onAnimationCancel(android.animation.Animator animation) {
                    cancelled = true;
                }

                @Override
                public void onAnimationEnd(android.animation.Animator animation) {
                    if (!cancelled) then.run();
                }
            });
        }
        swipeAnim.start();
    }

    private void settleSwipe(float target) {
        slidePhoto(target, null);
    }

    /**
     * Saves this photo the way Done does, then opens its neighbour in the gallery's
     * order: +1 the next (older) photo, -1 the previous (newer) one.
     */
    private void moveTo(int step) {
        Uri next = PhotoNavigator.neighbor(photoUri, step);
        if (next == null || busy || renderer == null || session == null) {
            settleSwipe(0);
            return;
        }
        float width = previewArea.getWidth();
        slidePhoto(-step * width, () -> {
            afterSave = () -> openPhoto(next, step);
            finishEditing();
        });
    }

    /** Opens another photo in this same editor, sliding it in from the side it came from. */
    private void openPhoto(Uri uri, int step) {
        Intent i = getIntent() != null ? new Intent(getIntent()) : new Intent();
        i.putExtra(EXTRA_IMAGE_URI, uri);
        i.setData(uri);
        setIntent(i);
        photoUri = uri;
        sourceUri = uri;
        hasHistory = false;
        unsaved = false;
        closeAfterRevert = false;
        if (session != null) session.end();
        session = null;
        if (renderer != null) renderer.release();
        renderer = null;
        photoFrame.setTranslationX(step * previewArea.getWidth());
        pendingSlideIn = true;
        loadImage();
    }

    /** Set while a photo opened by a swipe waits to slide into place. */
    private boolean pendingSlideIn;

    /**
     * Leaves the photo once it is saved (or needed no saving): opens the next photo when
     * a swipe asked for it, otherwise closes the editor.
     */
    private void leave() {
        Runnable then = afterSave;
        afterSave = null;
        if (then != null) then.run();
        else finish();
    }

    /** The save didn't happen: stay on this photo and bring it back into place. */
    private void stayHere() {
        afterSave = null;
        if (photoFrame.getTranslationX() != 0) settleSwipe(0);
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
        if (requestCode == REQUEST_MANAGE_MEDIA) {
            // Whatever was chosen, ask Android again: with the access on it says yes by itself.
            File file = pendingWrite;
            pendingWrite = null;
            if (file != null && session != null) writeOver(file, pendingWriteIsRevert, pendingFirstSave);
            return;
        }
        if (requestCode == REQUEST_WRITE_ACCESS) {
            File file = pendingWrite;
            pendingWrite = null;
            if (file == null || session == null) return;
            if (resultCode == RESULT_OK) writeOver(file, pendingWriteIsRevert, pendingFirstSave);
            else onWriteRefused(file, pendingWriteIsRevert, pendingFirstSave);
            return;
        }
        if (session == null) return;
        session.clearPreviews();
        if (resultCode == RESULT_OK) {
            unsaved = true;
            refreshOriginalButton();
            if (renderer != null) {
                renderer.setSourceBitmap(session.base);
                renderer.setOverlayBitmap(session.overlay);
            }
            layoutPreview();
        }
        selectTab(tuneTab);
    }

    // ---------------------------------------------------- save / share

    /** Done and Back: hand the photo back, or save it over the original. */
    private void finishEditing() {
        if (busy || renderer == null || session == null) return;
        if (returnResult) {
            done();
            return;
        }
        if (!unsaved) {
            leave();
            return;
        }
        if (!session.baseEdited && session.overlay == null && !params.hasAnyAdjustment()) {
            // Every edit was taken back: the photo goes back to how it was.
            if (hasHistory) revertToOriginal(true);
            else leave();
            return;
        }
        saveOverOriginal();
    }

    /**
     * Saves the edit over the photo it came from. The original is kept first, so the
     * photo can always go back. Photos that can't be changed get an edited copy.
     */
    private void saveOverOriginal() {
        if (needsPermissionFirst(this::saveOverOriginal)) return;
        setBusy(true);
        FilterRenderer r = renderer;
        final android.content.Context app = getApplicationContext();
        final Uri target = photoUri;
        final Uri source = sourceUri;
        new Thread(() -> {
            Bitmap result = null;
            File encoded = null;
            String error = null;
            boolean copy = false;
            boolean firstSave = false;
            try {
                result = r.renderToBitmap(0, true);
                if (result == null) throw new IOException("Couldn't render the photo");
                java.util.Map<String, String> exif = ImageUtils.readKeptExif(getContentResolver(), source);
                Bitmap.CompressFormat format = PhotoWriter.formatFor(getContentResolver().getType(target));
                if (format == null) {
                    // A type that can't be written back, such as HEIF: keep an edited copy.
                    ImageUtils.saveToGallery(app, result, exif);
                    copy = true;
                } else {
                    encoded = PhotoWriter.encode(app, result, format, exif);
                    firstSave = PhotoHistory.keepOriginal(app, target);
                }
            } catch (Exception e) {
                error = "Couldn't save the photo";
            } catch (OutOfMemoryError e) {
                error = "Not enough memory for this photo";
            } finally {
                if (result != null) result.recycle();
            }
            final String err = error;
            final boolean savedCopy = copy;
            final File file = encoded;
            final boolean first = firstSave;
            main.post(() -> {
                if (isFinishing()) return;
                if (err != null || file == null) {
                    setBusy(false);
                    if (err != null) {
                        if (file != null) //noinspection ResultOfMethodCallIgnored
                            file.delete();
                        Toast.makeText(this, err, Toast.LENGTH_SHORT).show();
                        stayHere();
                    } else if (savedCopy) {
                        unsaved = false;
                        Toast.makeText(this, "This kind of photo can't be replaced, so the edit was saved as a copy in Pictures/"
                                + ImageUtils.SAVE_FOLDER, Toast.LENGTH_LONG).show();
                        leave();
                    }
                    return;
                }
                writeOver(file, false, first);
            });
        }, "ImgEdtSave").start();
    }

    /**
     * Writes {@code file} over the photo. On success a save records the edit in the
     * history and closes; a revert drops the history and reloads the original.
     */
    private void writeOver(File file, boolean revert, boolean firstSave) {
        setBusy(true);
        final android.content.Context app = getApplicationContext();
        final Uri target = photoUri;
        final FilterParams p = session.params;
        final Bitmap croppedBase = session.baseEdited ? session.base : null;
        final Bitmap overlay = session.overlay;
        new Thread(() -> {
            PhotoWriter.Result res = PhotoWriter.writeOver(app, file, target, !legacyPermissionRefused);
            if (res.written) {
                try {
                    if (revert) {
                        PhotoHistory.forget(app, target);
                    } else {
                        PhotoHistory.writeState(app, target, p, croppedBase, overlay);
                        long[] fp = PhotoHistory.fingerprint(file);
                        if (fp != null) PhotoHistory.recordWritten(app, target, fp);
                    }
                } catch (IOException | RuntimeException ignored) {
                    // The photo is saved; only reopening it with its edit is lost.
                }
                if (!revert) //noinspection ResultOfMethodCallIgnored
                    file.delete();
            }
            main.post(() -> {
                if (isFinishing()) return;
                setBusy(false);
                if (res.written) {
                    onWritten(revert);
                } else if (res.consent != null) {
                    pendingWrite = file;
                    pendingWriteIsRevert = revert;
                    pendingFirstSave = firstSave;
                    if (!offerManageMedia(res.consent)) askConsent(res.consent);
                } else if (res.needsPermission) {
                    pendingPermission = () -> writeOver(file, revert, firstSave);
                    requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                            REQUEST_WRITE_PERMISSION);
                } else {
                    onWriteRefused(file, revert, firstSave);
                }
            });
        }, "ImgEdtWrite").start();
    }

    private void askConsent(android.content.IntentSender consent) {
        try {
            startIntentSenderForResult(consent, REQUEST_WRITE_ACCESS, null, 0, 0, 0);
        } catch (android.content.IntentSender.SendIntentException e) {
            File file = pendingWrite;
            pendingWrite = null;
            if (file != null) onWriteRefused(file, pendingWriteIsRevert, pendingFirstSave);
        }
    }

    /**
     * Android 12 and later: before the first per-photo question, offer the one-time
     * "Media management" access that lets ImgEdt save edits without asking each time.
     * Returns true when the offer is showing; the write goes on once it is answered.
     */
    private boolean offerManageMedia(android.content.IntentSender consent) {
        if (android.os.Build.VERSION.SDK_INT < 31) return false;
        if (android.provider.MediaStore.canManageMedia(this)) return false;
        android.content.SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        if (prefs.getBoolean(PREF_MANAGE_MEDIA_OFFERED, false)) return false;
        prefs.edit().putBoolean(PREF_MANAGE_MEDIA_OFFERED, true).apply();
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Save edits without asking each time?")
                .setMessage("Android asks before ImgEdt changes each photo. Turn on \"Media management\" for ImgEdt once, and edits save straight away.")
                .setPositiveButton("Turn on", (d, w) -> {
                    Intent settings = new Intent(android.provider.Settings.ACTION_REQUEST_MANAGE_MEDIA,
                            Uri.fromParts("package", getPackageName(), null));
                    try {
                        startActivityForResult(settings, REQUEST_MANAGE_MEDIA);
                    } catch (RuntimeException e) {
                        askConsent(consent);
                    }
                })
                .setNegativeButton("Ask each time", (d, w) -> askConsent(consent))
                .setCancelable(false)
                .show();
        return true;
    }

    private void onWritten(boolean revert) {
        if (revert && !closeAfterRevert) {
            hasHistory = false;
            unsaved = false;
            session.end();
            if (renderer != null) renderer.release();
            renderer = null;
            loadImage();
            return;
        }
        unsaved = false;
        leave();
    }

    /** Set when a revert is the last step before closing (every edit was taken back). */
    private boolean closeAfterRevert;

    /** Android or the person said no to changing the photo. */
    private void onWriteRefused(File file, boolean revert, boolean firstSave) {
        if (revert) {
            Toast.makeText(this, "ImgEdt wasn't allowed to change this photo", Toast.LENGTH_SHORT).show();
            closeAfterRevert = false;
            stayHere();
            return;
        }
        final android.content.Context app = getApplicationContext();
        if (firstSave) PhotoHistory.forget(app, photoUri); // the photo is untouched
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setMessage("ImgEdt can't change this photo. Save the edit as a copy in Pictures/"
                        + ImageUtils.SAVE_FOLDER + " instead?")
                .setPositiveButton("Save a copy", (d, w) -> saveCopy(file))
                .setNegativeButton("Keep editing", (d, w) -> {
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                    stayHere();
                })
                .setCancelable(false)
                .show();
    }

    private void saveCopy(File file) {
        setBusy(true);
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            boolean ok;
            try {
                ImageUtils.copyToGallery(app, Uri.fromFile(file));
                ok = true;
            } catch (IOException | RuntimeException e) {
                ok = false;
            }
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            final boolean saved = ok;
            main.post(() -> {
                setBusy(false);
                if (isFinishing()) return;
                if (!saved) {
                    Toast.makeText(this, "Couldn't save the photo", Toast.LENGTH_SHORT).show();
                    stayHere();
                    return;
                }
                unsaved = false;
                Toast.makeText(this, "Saved a copy in Pictures/" + ImageUtils.SAVE_FOLDER, Toast.LENGTH_SHORT).show();
                leave();
            });
        }, "ImgEdtCopy").start();
    }

    /** Puts the kept original back over the photo, and drops the history. */
    private void revertToOriginal(boolean thenClose) {
        File original = PhotoHistory.originalFile(getApplicationContext(), photoUri);
        if (!original.isFile()) {
            hasHistory = false;
            return;
        }
        if (needsPermissionFirst(() -> revertToOriginal(thenClose))) return;
        closeAfterRevert = thenClose;
        writeOver(original, true, false);
    }

    /** Android 9 and older ask for the storage permission before a photo can change. */
    private boolean needsPermissionFirst(Runnable then) {
        if (ImageUtils.needsLegacyWritePermission() && PhotoWriter.isMediaStore(photoUri)
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            pendingPermission = then;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST_WRITE_PERMISSION);
            return true;
        }
        return false;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        if (requestCode == REQUEST_WRITE_PERMISSION) {
            boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            Runnable then = pendingPermission;
            pendingPermission = null;
            if (granted && then != null) {
                then.run();
            } else if (!granted && android.os.Build.VERSION.SDK_INT == 29 && then != null) {
                // Android 10 can still ask about this one photo instead.
                legacyPermissionRefused = true;
                then.run();
            } else if (!granted) {
                Toast.makeText(this, "Saving needs access to your photos", Toast.LENGTH_SHORT).show();
                stayHere();
            }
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
        setBusy(true);
        FilterRenderer r = renderer;
        final Uri source = sourceUri;
        new Thread(() -> {
            String error = null;
            Uri uri = null;
            Bitmap result = null;
            try {
                result = r.renderToBitmap(0, true);
                java.util.Map<String, String> exif =
                        ImageUtils.readKeptExif(getContentResolver(), source);
                if (result == null) {
                    error = "Couldn't render the photo";
                } else {
                    uri = ImageUtils.writeShareFile(this, result, exif);
                }
            } catch (Exception e) {
                error = "Couldn't prepare the photo to share";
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
                if (mode == EXPORT_RETURN) {
                    unsaved = false;
                    Intent back = new Intent();
                    back.setData(out);
                    back.putExtra(EXTRA_IMAGE_URI, (Uri) getIntent().getParcelableExtra(EXTRA_IMAGE_URI));
                    back.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    setResult(RESULT_OK, back);
                    finish();
                } else {
                    Intent send = ShareIntents.build(getContentResolver(),
                            java.util.Collections.singletonList(out));
                    startActivity(Intent.createChooser(send, "Share photo"));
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
        if (hasHistory) {
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setMessage("Go back to the original photo? The edited version is replaced by the photo as it was before you edited it.")
                    .setPositiveButton("Original", (d, w) -> revertToOriginal(false))
                    .setNegativeButton("Keep edit", null)
                    .show();
            return;
        }
        if (!unsaved) return;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setMessage("Undo all edits and go back to the original photo?")
                .setPositiveButton("Undo all", (d, w) -> {
                    session.end();
                    if (renderer != null) renderer.release();
                    renderer = null;
                    unsaved = false;
                    loadImage(); // starts a new renderer once the photo is loaded
                })
                .setNegativeButton("Keep", null)
                .show();
    }

    /** Back saves, like Done: editing is the point, and the original is kept. */
    @Override
    public void onBackPressed() {
        if (busy) return;
        if (returnResult) confirmExit();
        else finishEditing();
    }

    /** Cancel: leave without saving, after asking if there are edits. */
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
