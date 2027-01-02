package com.imgedt.editor;

import com.imgedt.editor.tour.Tour;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.Menu;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.TextureView;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.imgedt.editor.crop.CropActivity;
import com.imgedt.editor.filter.CurveChannel;
import com.imgedt.editor.filter.FilterParams;
import com.imgedt.editor.filter.FilterRenderer;
import com.imgedt.editor.history.DrawOpCodec;
import com.imgedt.editor.history.EditHistory;
import com.imgedt.editor.history.EditSettings;
import com.imgedt.editor.history.EditStep;
import com.imgedt.editor.history.SharedEdits;
import com.imgedt.editor.paint.DrawOp;
import com.imgedt.editor.paint.PaintActivity;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The editor: one photo on screen, with crop, text and stickers, drawing and
 * adjustments, a caption, and a circle to pick it.
 *
 * Every change is a step in the photo's {@link PhotoHistory}, so Undo and Redo work
 * at any later time and nothing needs saving by hand: the {@link SaveQueue} writes
 * the photo when the person moves on.
 */
public class EditorActivity extends Activity {

    public static final String EXTRA_IMAGE_URI = "image_uri";
    /** The photos to edit together. */
    public static final String EXTRA_TOGETHER = "together";
    /** True for photos another app shared: edits go into a copy. */
    public static final String EXTRA_COPY_ONLY = "copy_only";

    private static final int REQUEST_CROP = 100;
    private static final int REQUEST_PAINT = 101;
    private static final int REQUEST_OCR = 109;
    /** The text screen reads a larger picture than crop and draw show, so small print still reads. */
    private static final int OCR_SIDE = 4096;
    /** Longest side of the previews handed to the crop and draw screens. */
    private static final int SCREEN_PREVIEW_SIDE = 2048;
    private static final int MAX_CAPTION = 1024;
    private static final float MAX_ZOOM = 5f;
    private static final float DOUBLE_TAP_ZOOM = 2.5f;

    // The three tune modes, in the order of their icons.
    private static final int PANEL_TOOLS = 0;
    private static final int PANEL_BLUR = 1;
    private static final int PANEL_CURVES = 2;

    // Slider rows, in the order shown. Indices into getToolValue/setToolValue.
    private static final String[] TOOL_NAMES = {
            "Enhance", "Exposure", "Contrast", "Saturation", "Warmth", "Fade",
            "Highlights", "Shadows", "Vignette", "Grain", "Sharpen"};
    private static final boolean[] TOOL_CENTERED = {
            false, true, true, true, true, false, true, true, false, false, false};

    private EditSession session;
    private FilterParams params;
    private FilterRenderer renderer;
    private EditHistory history;

    private FrameLayout previewArea;
    private FrameLayout photoFrame;
    private TextureView previewView;
    /** Stands in for the preview while a swiped-to photo loads in full. */
    private ImageView placeholder;
    /** The photo a swipe is bringing in, drawn beside the current one. */
    private ImageView beside;
    private BlurControlView blurControl;
    private ProgressBar progress;
    private View busyShield;
    private View topBar;
    private LinearLayout bottomArea;

    private ImageView undoButton, redoButton;
    private TextView pickCount;
    private ImageView pickCircle;
    private HorizontalScrollView strip;
    private LinearLayout stripRow;
    private EditText captionField;
    private LinearLayout adjustPanel;
    private FrameLayout panelContent;
    private final View[] panels = new View[3];
    private final ImageView[] panelTabs = new ImageView[3];
    private int currentPanel;
    private TuneToolRow[] toolRows;
    private ImageView adjustButton, cropButton, drawButton, menuButton;
    private CurvesView curvesView;
    private final RadioDot[] curveChannelButtons = new RadioDot[4];
    private final TextView[] blurButtons = new TextView[3];
    private TintToolRow shadowTintRow, highlightTintRow;

    /** The photos being edited together, or null when editing one. Nothing is saved then. */
    private ArrayList<Uri> together;
    private final SharedEdits shared = new SharedEdits();
    /** While editing together: the photo on screen as it was. */
    private EditStep own;
    private View toolBubble;

    private boolean busy;
    private boolean onSubScreen;
    private boolean copyOnly;
    private Uri photoUri;
    /** The drawings as they were when the Draw screen opened. */
    private List<DrawOp> drawingBefore = new ArrayList<>();
    private SaveConsent consent;
    private Deleter deleter;
    private WriteAccess writeAccess;
    private final SaveQueue.Listener saves = new SaveQueue.Listener() {
        @Override
        public void onSaved(Uri uri) {
            // The preloaded copy of that photo is out of date now.
            neighbors.drop(uri);
            if (session != null) prefetchNeighbors();
        }

        @Override
        public void onMoved(Uri from, Uri to) {
            PhotoNavigator.replace(from, to);
            Picks.MODEL.replace(from.toString(), to.toString());
            if (from.equals(photoUri)) {
                photoUri = to;
                copyOnly = false;
                setIntentPhoto(to);
            }
            Toast.makeText(EditorActivity.this, "Edits saved as a copy", Toast.LENGTH_SHORT).show();
        }

        @Override
        public void onFailed(Uri uri, String message) {
            Toast.makeText(EditorActivity.this, message, Toast.LENGTH_SHORT).show();
        }
    };

    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.setupFullscreen(this);
        photoUri = getIntent() != null ? getIntent().getParcelableExtra(EXTRA_IMAGE_URI) : null;
        copyOnly = getIntent() != null && getIntent().getBooleanExtra(EXTRA_COPY_ONLY, false);
        together = getIntent() != null ? getIntent().getParcelableArrayListExtra(EXTRA_TOGETHER) : null;
        consent = new SaveConsent(this);
        writeAccess = new WriteAccess(this);
        deleter = new Deleter(this, this::onDeleted);

        final ContentResolver resolver = getContentResolver();
        DisplayMetrics screen = getResources().getDisplayMetrics();
        final int side = Math.max(screen.widthPixels, screen.heightPixels) * 2 / 3;
        neighbors = new NeighborCache<>(prefetcher, main::post, uri -> {
            try {
                return ImageUtils.decodeBitmapWithOrientation(resolver, uri, side);
            } catch (RuntimeException | OutOfMemoryError e) {
                return null; // it loads the usual way when swiped to
            }
        });

        buildLayout();
        loadImage();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (session != null) prefetchNeighbors();
    }

    @Override
    protected void onResume() {
        super.onResume();
        SaveQueue.addListener(saves);
        SaveQueue.addListener(consent);
        offerTour();
    }

    /** The editor's part of the tour, the first time one photo is opened. */
    private void offerTour() {
        if (together != null) return; // no history or menu to show
        Tour.show(this, Tour.EDITOR, java.util.Arrays.asList(
                new Tour.Step(getString(R.string.tour_adjust_title),
                        getString(R.string.tour_adjust_body), adjustButton),
                new Tour.Step(getString(R.string.tour_crop_title),
                        getString(R.string.tour_crop_body), cropButton),
                new Tour.Step(getString(R.string.tour_draw_title),
                        getString(R.string.tour_draw_body), drawButton),
                new Tour.Step(getString(R.string.tour_undo_title),
                        getString(R.string.tour_undo_body), undoButton, redoButton),
                new Tour.Step(getString(R.string.tour_more_title),
                        getString(R.string.tour_more_body), menuButton)));
    }

    @Override
    protected void onPause() {
        super.onPause();
        SaveQueue.removeListener(saves);
        SaveQueue.removeListener(consent);
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Another app may change these photos while this one is away.
        neighbors.clear();
        // Not on the way to the crop or draw screen: the edit is still going on.
        if (!isFinishing() && !onSubScreen) requestSave();
    }

    @Override
    protected void onDestroy() {
        prefetcher.shutdownNow();
        super.onDestroy();
        main.removeCallbacksAndMessages(null);
        if (isFinishing()) {
            if (renderer != null) renderer.release();
            renderer = null;
            EditSession.end();
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        boolean handled = super.dispatchTouchEvent(e);
        int action = e.getActionMasked();
        // A lifted finger ends a change: a slider, a curve point, a tint. After
        // the click it may have caused.
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) main.post(this::commit);
        return handled;
    }

    // ------------------------------------------------------------- layout

    private void buildLayout() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        // So the caption field never takes the keyboard by itself.
        root.setFocusableInTouchMode(true);

        previewArea = new FrameLayout(this);
        FrameLayout.LayoutParams areaLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        areaLp.topMargin = dp(52);
        areaLp.bottomMargin = dp(120);
        root.addView(previewArea, areaLp);

        photoFrame = new FrameLayout(this);
        previewArea.addView(photoFrame, new FrameLayout.LayoutParams(1, 1, Gravity.CENTER));
        beside = new ImageView(this);
        beside.setScaleType(ImageView.ScaleType.FIT_CENTER);
        beside.setPadding(dp(8), dp(8), dp(8), dp(8));
        beside.setVisibility(View.GONE);
        previewArea.addView(beside, matchParent());
        previewView = new TextureView(this);
        photoFrame.addView(previewView, matchParent());
        blurControl = new BlurControlView(this);
        placeholder = new ImageView(this);
        placeholder.setScaleType(ImageView.ScaleType.FIT_CENTER);
        placeholder.setVisibility(View.GONE);
        photoFrame.addView(placeholder, matchParent());
        photoFrame.addView(blurControl, matchParent());
        setUpGestures();
        previewArea.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) previewArea.post(this::layoutPreview);
        });

        topBar = buildTopBar();
        root.addView(topBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52), Gravity.TOP));

        bottomArea = new LinearLayout(this);
        bottomArea.setOrientation(LinearLayout.VERTICAL);
        root.addView(bottomArea, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        strip = new HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setVisibility(View.GONE);
        stripRow = new LinearLayout(this);
        stripRow.setPadding(dp(8), dp(4), dp(8), dp(4));
        strip.addView(stripRow);
        bottomArea.addView(strip);

        captionField = buildCaptionField();
        LinearLayout.LayoutParams captionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        captionLp.setMargins(dp(12), dp(4), dp(12), dp(4));
        bottomArea.addView(captionField, captionLp);

        adjustPanel = new LinearLayout(this);
        adjustPanel.setOrientation(LinearLayout.VERTICAL);
        adjustPanel.setVisibility(View.GONE);
        adjustPanel.addView(buildPanelTabs(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
        panelContent = new FrameLayout(this);
        adjustPanel.addView(panelContent, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(150)));
        bottomArea.addView(adjustPanel);

        LinearLayout.LayoutParams bubbleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(52));
        bubbleLp.gravity = Gravity.CENTER_HORIZONTAL;
        bubbleLp.setMargins(0, dp(4), 0, dp(12));
        toolBubble = buildToolBubble();
        bottomArea.addView(toolBubble, bubbleLp);

        bottomArea.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) previewArea.getLayoutParams();
            if (lp.bottomMargin != b - t) {
                lp.bottomMargin = b - t;
                previewArea.post(() -> previewArea.setLayoutParams(lp));
            }
        });

        busyShield = new View(this);
        busyShield.setBackgroundColor(0x66000000);
        busyShield.setClickable(true);
        busyShield.setVisibility(View.GONE);
        root.addView(busyShield, matchParent());
        progress = new ProgressBar(this);
        progress.setVisibility(View.GONE);
        root.addView(progress, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER));

        if (together != null) {
            captionField.setVisibility(View.GONE);
            toolBubble.setVisibility(View.GONE);
            adjustPanel.setVisibility(View.VISIBLE);
            adjustPanel.setPadding(0, 0, 0, dp(8));
        }

        setContentView(root);
        Ui.installTooltips(root);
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
    }

    private static FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    /** Back, Undo and Redo at the left; the pick count, the circle and the menu at the right. */
    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(4), 0, dp(4), 0);

        ImageView back = Ui.iconButton(this, R.drawable.ic_back);
        back.setContentDescription("Back");
        back.setOnClickListener(v -> close());
        bar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));

        undoButton = Ui.iconButton(this, R.drawable.ic_undo);
        undoButton.setContentDescription("Undo");
        undoButton.setOnClickListener(v -> undo());
        bar.addView(undoButton, new LinearLayout.LayoutParams(dp(48), dp(48)));

        redoButton = Ui.iconButton(this, R.drawable.ic_redo);
        redoButton.setContentDescription("Redo");
        redoButton.setOnClickListener(v -> redo());
        bar.addView(redoButton, new LinearLayout.LayoutParams(dp(48), dp(48)));
        Ui.addSpacer(bar);

        pickCount = new Label(this);
        pickCount.setTextColor(Color.WHITE);
        pickCount.setTextSize(15);
        pickCount.setGravity(Gravity.CENTER);
        pickCount.setOnClickListener(v -> toggleStrip());
        bar.addView(pickCount, new LinearLayout.LayoutParams(dp(40), dp(48)));

        FrameLayout hit = new FrameLayout(this);
        pickCircle = new ImageView(this);
        pickCircle.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        pickCircle.setPadding(dp(4), dp(4), dp(4), dp(4));
        hit.addView(pickCircle, new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
        hit.setOnClickListener(v -> togglePick());
        bar.addView(hit, new LinearLayout.LayoutParams(dp(48), dp(48)));

        ImageView menu = Ui.iconButton(this, R.drawable.ic_more);
        menu.setContentDescription("More");
        menu.setOnClickListener(this::showMenu);
        menuButton = menu;
        bar.addView(menu, new LinearLayout.LayoutParams(dp(40), dp(48)));
        if (together != null) {
            // Cancel, how many, Done: history, picking and the menu belong to one photo.
            for (View v : new View[]{undoButton, redoButton, pickCount, hit, menu}) v.setVisibility(View.GONE);
            back.setImageResource(R.drawable.ic_close);
            back.setContentDescription("Cancel");
            TextView title = new Label(this);
            title.setText("Editing " + together.size() + (together.size() == 1 ? " photo" : " photos"));
            title.setTextColor(Color.WHITE);
            title.setTextSize(15);
            title.setPadding(dp(8), 0, 0, 0);
            bar.addView(title, 1);
            ImageView done = Ui.iconButton(this, R.drawable.ic_done);
            done.setContentDescription("Done");
            done.setColorFilter(Ui.ACCENT, PorterDuff.Mode.SRC_IN);
            done.setOnClickListener(v -> finishTogether());
            bar.addView(done, new LinearLayout.LayoutParams(dp(56), dp(48)));
        }
        return bar;
    }

    private EditText buildCaptionField() {
        EditText field = new EditText(this);
        field.setHint("Add a caption...");
        field.setTextColor(Color.WHITE);
        field.setHintTextColor(0xFF8A8A8E);
        field.setTextSize(15);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        field.setMaxLines(3);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setRawInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MAX_CAPTION)});
        field.setBackground(Ui.rounded(Ui.PANEL, dp(18)));
        field.setPadding(dp(16), dp(9), dp(16), dp(9));
        field.setIncludeFontPadding(false);
        field.setOnEditorActionListener((v, id, event) -> {
            if (id != EditorInfo.IME_ACTION_DONE) return false;
            finishCaption();
            return true;
        });
        return field;
    }

    /** The rounded bar of tools: crop, draw (with text and stickers), adjust. */
    private View buildToolBubble() {
        LinearLayout bubble = new LinearLayout(this);
        bubble.setGravity(Gravity.CENTER);
        bubble.setPadding(dp(8), 0, dp(8), 0);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(0xFF1F1F21);
        shape.setCornerRadius(dp(26));
        bubble.setBackground(shape);

        ImageView crop = Ui.iconButton(this, R.drawable.ic_tab_crop);
        crop.setContentDescription("Crop and rotate");
        crop.setOnClickListener(v -> openScreen(REQUEST_CROP));
        cropButton = crop;
        bubble.addView(crop, new LinearLayout.LayoutParams(dp(64), dp(48)));

        ImageView draw = Ui.iconButton(this, R.drawable.ic_tab_draw);
        draw.setContentDescription("Draw");
        draw.setOnClickListener(v -> openScreen(REQUEST_PAINT));
        drawButton = draw;
        bubble.addView(draw, new LinearLayout.LayoutParams(dp(64), dp(48)));

        if (together == null) {
            ImageView text = Ui.iconButton(this, R.drawable.ic_tab_text);
            text.setContentDescription("Text from photo");
            text.setOnClickListener(v -> openOcr(false));
            bubble.addView(text, new LinearLayout.LayoutParams(dp(64), dp(48)));
        }

        adjustButton = Ui.iconButton(this, R.drawable.ic_tab_tune);
        adjustButton.setContentDescription("Adjust");
        adjustButton.setOnClickListener(v -> showAdjust(adjustPanel.getVisibility() != View.VISIBLE));
        bubble.addView(adjustButton, new LinearLayout.LayoutParams(dp(64), dp(48)));
        return bubble;
    }

    private void showAdjust(boolean show) {
        finishCaption();
        adjustPanel.setVisibility(show ? View.VISIBLE : View.GONE);
        captionField.setVisibility(show ? View.GONE : View.VISIBLE);
        if (show) strip.setVisibility(View.GONE);
        adjustButton.setColorFilter(show ? Ui.ACCENT : Color.WHITE, PorterDuff.Mode.SRC_IN);
        if (params == null) return;
        if (show) {
            resetZoom();
            showPanel(currentPanel);
        } else {
            blurControl.setActive(false);
            if (curvesView != null) curvesView.setVisibility(View.GONE);
        }
    }

    // ------------------------------------------------------ tune panels

    private View buildPanelTabs() {
        // Reset for this tab at the left, the tune, blur and curves icons in the
        // middle, and a check mark to accept at the right.
        FrameLayout bar = new FrameLayout(this);
        ImageView reset = Ui.iconButton(this, R.drawable.ic_crop_reset);
        reset.setContentDescription("Reset this tab");
        reset.setOnClickListener(v -> resetPanel());
        bar.addView(reset, new FrameLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.START | Gravity.CENTER_VERTICAL));
        if (together == null) {
            ImageView accept = Ui.iconButton(this, R.drawable.ic_done);
            accept.setContentDescription("Accept and save");
            accept.setColorFilter(Ui.ACCENT, PorterDuff.Mode.SRC_IN);
            accept.setOnClickListener(v -> acceptAdjust());
            bar.addView(accept, new FrameLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.END | Gravity.CENTER_VERTICAL));
        }
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        bar.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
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
        return bar;
    }

    /** Puts only the open tab back to how it was before any adjustment. */
    private void resetPanel() {
        if (busy || params == null) return;
        if (currentPanel == PANEL_TOOLS) params.resetTools();
        else if (currentPanel == PANEL_BLUR) params.resetBlur();
        else if (currentPanel == PANEL_CURVES) params.resetCurves();
        if (renderer != null) renderer.markToneDirty();
        rebuildPanels();
        blurControl.invalidate();
        render();
        commit();
    }

    /** The check mark: keeps the adjustments, closes the panel and writes the photo. */
    private void acceptAdjust() {
        showAdjust(false);
        requestSave();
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
        currentPanel = index;
        for (int i = 0; i < panels.length; i++) {
            if (panels[i] != null) panels[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
            panelTabs[i].setColorFilter(i == index ? Ui.ACCENT : Color.WHITE, PorterDuff.Mode.SRC_IN);
        }
        blurControl.setActive(index == PANEL_BLUR);
        // The curve is drawn over the photo itself.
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
        // The list ends with the two tint rows; the tint strength is fixed at half.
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
        // with a colored radio button each.
        if (curvesView != null) photoFrame.removeView(curvesView);
        curvesView = new CurvesView(this);
        curvesView.setVisibility(View.GONE);
        curvesView.setListener(() -> {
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
            TextView tv = new Label(this);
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

    // Channel colors: white, red, green, blue.
    private static final int[] CURVE_COLORS = {Color.WHITE, 0xFFE64D4D, 0xFF5ABB5F, 0xFF3DADEE};

    private void selectCurve(int index) {
        CurveChannel[] curves = {params.curveLuminance, params.curveRed, params.curveGreen, params.curveBlue};
        curvesView.setCurve(curves[index], CURVE_COLORS[index]);
        for (int i = 0; i < curveChannelButtons.length; i++) {
            curveChannelButtons[i].setChecked(i == index, curvesView.isAttachedToWindow());
        }
    }

    private View buildBlurPanel() {
        // Three blur choices, each an icon over its name.
        FrameLayout box = new FrameLayout(this);
        LinearLayout row = new LinearLayout(this);
        String[] names = {"Off", "Radial", "Linear"};
        int[] icons = {R.drawable.ic_blur_off, R.drawable.ic_blur_radial, R.drawable.ic_blur_linear};
        int[] types = {FilterParams.BLUR_OFF, FilterParams.BLUR_RADIAL, FilterParams.BLUR_LINEAR};
        for (int i = 0; i < names.length; i++) {
            final int type = types[i];
            TextView tv = new Label(this);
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
        if (renderer != null) renderer.requestRender();
    }

    // ------------------------------------------------------------- loading

    private void loadImage() {
        final Uri uri = photoUri;
        if (uri == null) {
            finish();
            return;
        }
        setBusy(true);
        if (placeholder.getVisibility() == View.VISIBLE) {
            // The photo is already on screen: block touches without dimming it.
            progress.setVisibility(View.GONE);
            busyShield.setBackgroundColor(Color.TRANSPARENT);
        }
        final android.content.Context app = getApplicationContext();
        SaveQueue.disk(() -> {
            EditHistory kept = null;
            Bitmap base = null;
            Bitmap drawn = null;
            Bitmap overlay = null;
            List<DrawOp> ops = new ArrayList<>();
            EditStep step = PhotoHistory.untouched("");
            try {
                kept = PhotoHistory.load(app, uri);
                step = kept != null ? kept.current()
                        : PhotoHistory.untouched(PhotoHistory.fileCaption(app, uri));
                base = SaveQueue.baseFor(app, uri, step);
                if (base != null) {
                    if (step.drawingBase != null) drawn = PhotoHistory.readLayer(app, uri, step.drawingBase);
                    ops = DrawOpCodec.decode(step.ops);
                    overlay = SaveQueue.overlayFor(drawn, ops, base.getWidth(), base.getHeight());
                }
            } catch (OutOfMemoryError e) {
                base = null;
            }
            final EditHistory h = kept != null ? kept : new EditHistory(step);
            final EditStep s = step;
            final Bitmap b = base, d = drawn, o = overlay;
            final List<DrawOp> drawings = ops;
            main.post(() -> {
                if (isFinishing() || !uri.equals(photoUri)) return;
                setBusy(false);
                if (b == null) {
                    Toast.makeText(this, "Couldn't open this photo", Toast.LENGTH_SHORT).show();
                    finish();
                    return;
                }
                // Editing together keeps no history here, so nothing can be saved.
                history = together == null ? h : null;
                own = together == null ? null : s;
                session = EditSession.start(b);
                params = session.params;
                putStep(together == null ? s : shared.applyTo(s), b, d, o, drawings);
                onSessionReady();
            });
        });
    }

    /** Puts a step's layers and settings into the session. */
    private void putStep(EditStep s, Bitmap base, Bitmap drawn, Bitmap overlay, List<DrawOp> ops) {
        session.base = base;
        session.baseEdited = s.base != null;
        session.baseName = s.base;
        session.drawingBase = drawn;
        session.drawingBaseName = s.drawingBase;
        session.drawOps = ops;
        session.overlay = overlay;
        session.version++;
        session.params.restoreState(s.floats, s.ints);
        captionField.setText(s.caption);
    }

    private void onSessionReady() {
        blurControl.setParams(params);
        blurControl.setListener(this::render);
        rebuildPanels();
        if (together != null) showAdjust(true);
        layoutPreview();
        startRenderer();
        refreshHistoryButtons();
        refreshPicks();
        prefetchNeighbors();
        if (pendingSlideIn) {
            pendingSlideIn = false;
            // Give the new photo a moment to draw before it slides into place.
            main.postDelayed(() -> settleSwipe(0), 60);
        } else if (swipeAnim == null || !swipeAnim.isRunning()) {
            photoFrame.setTranslationX(0);
        }
    }

    private void rebuildPanels() {
        buildPanels();
        showPanel(currentPanel);
        if (adjustPanel.getVisibility() != View.VISIBLE) {
            blurControl.setActive(false);
            if (curvesView != null) curvesView.setVisibility(View.GONE);
        }
    }

    private void startRenderer() {
        if (renderer != null || session == null || session.base == null) return;
        if (!previewView.isAvailable()) return;
        renderer = new FilterRenderer(previewView, params);
        renderer.setSourceBitmap(session.base);
        renderer.setOverlayBitmap(session.overlay);
        renderer.setOnFirstFrameReady(() -> placeholder.setVisibility(View.GONE));
        renderer.start();
    }

    /** Sizes the preview to the photo's shape, centered in the free area. */
    private void layoutPreview() {
        if (session == null || session.base == null) return;
        sizePhotoFrame(session.base.getWidth(), session.base.getHeight());
    }

    private void sizePhotoFrame(int photoWidth, int photoHeight) {
        int availW = previewArea.getWidth() - dp(16);
        int availH = previewArea.getHeight() - dp(16);
        if (availW <= 0 || availH <= 0) return;
        float aspect = (float) photoWidth / photoHeight;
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

    // ------------------------------------------------------------- history

    /** Adds a step if anything changed since the last one. */
    private void commit() {
        if (busy || session == null || session.base == null || history == null) return;
        if (history.push(stepNow())) persist();
    }

    /** The session as a step. New crop and drawing layers are named and queued for writing. */
    private EditStep stepNow() {
        final android.content.Context app = getApplicationContext();
        final Uri uri = photoUri;
        final boolean copies = copyOnly;
        if (session.baseEdited && session.baseName == null) {
            session.baseName = PhotoHistory.newLayerName(false);
            writeLayer(app, uri, copies, session.baseName, session.base);
        }
        if (session.drawingBase != null && session.drawingBaseName == null) {
            session.drawingBaseName = PhotoHistory.newLayerName(true);
            writeLayer(app, uri, copies, session.drawingBaseName, session.drawingBase);
        }
        // While it is being typed, the caption isn't a step yet.
        String caption = captionField.hasFocus() ? history.current().caption
                : captionField.getText().toString().trim();
        return new EditStep(params.floatState(), params.intState(),
                session.baseEdited ? session.baseName : null,
                session.drawingBase != null ? session.drawingBaseName : null,
                DrawOpCodec.encode(session.drawOps), caption);
    }

    private void writeLayer(android.content.Context app, Uri uri, boolean copies, String name, Bitmap layer) {
        SaveQueue.disk(() -> {
            try {
                Uri at = SaveQueue.resolve(uri);
                PhotoHistory.begin(app, at, copies);
                PhotoHistory.writeLayer(app, at, name, layer);
            } catch (IOException | RuntimeException e) {
                main.post(() -> Toast.makeText(app, "Couldn't keep this change", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void persist() {
        refreshHistoryButtons();
        final android.content.Context app = getApplicationContext();
        final Uri uri = photoUri;
        final boolean copies = copyOnly;
        final EditHistory h = history.copy();
        SaveQueue.disk(() -> {
            try {
                Uri at = SaveQueue.resolve(uri);
                PhotoHistory.begin(app, at, copies);
                PhotoHistory.store(app, at, h);
            } catch (IOException | RuntimeException e) {
                main.post(() -> Toast.makeText(app, "Couldn't keep this change", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void undo() {
        finishCaption();
        if (busy || history == null) return;
        EditStep s = history.undo();
        if (s != null) apply(s);
    }

    private void redo() {
        finishCaption();
        if (busy || history == null) return;
        EditStep s = history.redo();
        if (s != null) apply(s);
    }

    /** Undoes everything at once: the photo before any edit, with redo leading back. */
    private void toOriginal() {
        finishCaption();
        commit();
        if (busy || history == null) return;
        EditStep s = history.toFirst();
        if (s != null) apply(s);
    }

    /** Redoes everything at once. */
    private void toLastEdit() {
        finishCaption();
        commit();
        if (busy || history == null) return;
        EditStep s = history.toLast();
        if (s != null) apply(s);
    }

    private void apply(final EditStep s) {
        persist();
        setBusy(true);
        progress.setVisibility(View.GONE);
        busyShield.setBackgroundColor(Color.TRANSPARENT);
        final android.content.Context app = getApplicationContext();
        final Uri uri = photoUri;
        final Bitmap oldBase = session.base, oldDrawn = session.drawingBase;
        final String oldBaseName = session.baseName, oldDrawnName = session.drawingBaseName;
        final boolean wasCropped = session.baseEdited;
        SaveQueue.disk(() -> {
            Bitmap base = null, drawn = null, overlay = null;
            List<DrawOp> ops = DrawOpCodec.decode(s.ops);
            try {
                boolean sameBase = s.base == null ? !wasCropped : s.base.equals(oldBaseName);
                base = sameBase ? oldBase : SaveQueue.baseFor(app, uri, s);
                if (s.drawingBase != null) {
                    drawn = s.drawingBase.equals(oldDrawnName) ? oldDrawn
                            : PhotoHistory.readLayer(app, uri, s.drawingBase);
                }
                if (base != null) overlay = SaveQueue.overlayFor(drawn, ops, base.getWidth(), base.getHeight());
            } catch (OutOfMemoryError e) {
                base = null;
            }
            final Bitmap b = base, d = drawn, o = overlay;
            main.post(() -> {
                if (isFinishing() || session == null) return;
                setBusy(false);
                if (b == null) {
                    Toast.makeText(this, "Not enough memory for that step", Toast.LENGTH_SHORT).show();
                    return;
                }
                putStep(s, b, d, o, ops);
                rebuildPanels();
                if (renderer != null) {
                    renderer.setSourceBitmap(b);
                    renderer.setOverlayBitmap(o);
                    renderer.markToneDirty();
                    renderer.requestRender();
                }
                layoutPreview();
                refreshHistoryButtons();
            });
        });
    }

    private void refreshHistoryButtons() {
        boolean undo = history != null && history.canUndo();
        boolean redo = history != null && history.canRedo();
        undoButton.setEnabled(undo);
        undoButton.setAlpha(undo ? 1f : 0.35f);
        redoButton.setEnabled(redo);
        redoButton.setAlpha(redo ? 1f : 0.35f);
    }

    /** Ends caption typing and keeps what was typed as a step. */
    private void finishCaption() {
        if (!captionField.hasFocus()) return;
        InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(captionField.getWindowToken(), 0);
        captionField.clearFocus();
        commit();
    }

    /** Has the photo written in the background, if it is behind its history. */
    private void requestSave() {
        if (together != null) {
            keepSharedChanges();
            return;
        }
        finishCaption();
        commit();
        if (photoUri != null) SaveQueue.save(this, photoUri);
    }

    private void close() {
        if (together != null) {
            cancelTogether();
            return;
        }
        requestSave();
        finish();
    }

    // --------------------------------------------------- editing together

    /** Notes what was changed on the photo on screen. */
    private void keepSharedChanges() {
        if (own == null || session == null || busy) return;
        shared.take(own, new EditStep(params.floatState(), params.intState(),
                own.base, own.drawingBase, own.ops, own.caption));
    }

    /** Hands the changed settings to the gallery, which applies them to every photo. */
    private void finishTogether() {
        keepSharedChanges();
        if (shared.isEmpty()) {
            Toast.makeText(this, "Nothing was changed", Toast.LENGTH_SHORT).show();
        } else {
            Intent result = new Intent().putParcelableArrayListExtra(EXTRA_TOGETHER, together);
            EditClipboard.Clip.of(shared).into(result);
            setResult(RESULT_OK, result);
        }
        finish();
    }

    private void cancelTogether() {
        keepSharedChanges();
        if (shared.isEmpty()) {
            finish();
            return;
        }
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setMessage("Discard these edits?")
                .setPositiveButton("Discard", (dialog, which) -> finish())
                .setNegativeButton("Keep editing", null)
                .show();
    }

    @Override
    public void onBackPressed() {
        if (Tour.dismiss(this)) return;
        if (captionField.hasFocus()) finishCaption();
        else if (strip.getVisibility() == View.VISIBLE) strip.setVisibility(View.GONE);
        else if (together == null && adjustPanel.getVisibility() == View.VISIBLE) showAdjust(false);
        else close();
    }

    // --------------------------------------------------------------- menu

    private void showMenu(View anchor) {
        finishCaption();
        PopupMenu menu = new PopupMenu(this, anchor);
        Menu m = menu.getMenu();
        m.add(0, 1, 1, "Share");
        m.add(0, 2, 2, "Save a copy");
        m.add(0, 3, 3, "Original").setEnabled(history != null && history.canUndo());
        m.add(0, 6, 3, "Last edit").setEnabled(history != null && history.canRedo());
        m.add(0, 5, 3, "Copy edits").setEnabled(history != null
                && !EditSettings.changed(history.current()).isEmpty());
        m.add(0, 7, 3, "Paste edits").setEnabled(history != null && EditClipboard.get(this) != null);
        if (Deleter.canDelete(photoUri) && !copyOnly) m.add(0, 4, 4, "Delete");
        if (PhotoWriter.isMediaStore(photoUri) && !copyOnly && together == null) {
            m.add(0, 8, 5, "Metadata");
        }
        if (PhotoWriter.isMediaStore(photoUri) && together == null
                && !com.imgedt.editor.ocr.OcrStore.load(this, photoUri).isEmpty()) {
            m.add(0, 9, 5, "Texts");
        }
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: share(); break;
                case 2: saveCopy(); break;
                case 3: toOriginal(); break;
                case 6: toLastEdit(); break;
                case 7: pasteEdits(); break;
                case 4: delete(); break;
                case 5: copyEdits(); break;
                case 8: showMetadata(); break;
                case 9: openOcr(true); break;
                default: break;
            }
            return true;
        });
        menu.show();
    }

    private void showMetadata() {
        commit();
        if (busy || history == null) return;
        MetadataDialog.show(this, writeAccess, java.util.Collections.singletonList(photoUri), () -> {
            setBusy(true);
            // Nothing from before the cleaning may be stored over it.
            history = null;
        }, () -> {
            if (!isFinishing()) openPhoto(SaveQueue.resolve(photoUri), 0);
        });
    }

    /** Puts the copied edits on this photo, as one step that undo takes back. */
    private void pasteEdits() {
        finishCaption();
        commit();
        EditClipboard.Clip clip = EditClipboard.get(this);
        if (busy || history == null || clip == null) return;
        if (history.push(clip.applyTo(history.current()))) apply(history.current());
        else Toast.makeText(this, "This photo already has those edits", Toast.LENGTH_SHORT).show();
    }

    /** A list of what was changed, to tick what should be copied. */
    private void copyEdits() {
        commit();
        if (busy || history == null) return;
        final EditStep now = history.current();
        final List<EditSettings.Setting> changed = EditSettings.changed(now);
        final boolean[] ticked = new boolean[changed.size()];
        String[] rows = new String[changed.size()];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = changed.get(i).label(now.floats);
            ticked[i] = true;
        }
        final boolean more = session != null
                && (session.baseEdited || session.drawingBase != null || !session.drawOps.isEmpty());
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Copy edits")
                .setMultiChoiceItems(rows, ticked, (d, i, on) -> ticked[i] = on)
                .setPositiveButton("Copy", (d, w) -> {
                    List<EditSettings.Setting> chosen = new ArrayList<>();
                    for (int i = 0; i < ticked.length; i++) {
                        if (ticked[i]) chosen.add(changed.get(i));
                    }
                    if (chosen.isEmpty()) return;
                    EditClipboard.copy(this, now, chosen);
                    Toast.makeText(this, "Copied. Paste from the three dots, here or with photos picked in the gallery."
                            + (more ? " Crop and drawings aren't included." : ""), Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void delete() {
        commit();
        deleter.delete(Arrays.asList(photoUri));
    }

    private void onDeleted(List<Uri> gone) {
        if (gone.isEmpty()) {
            // Only the original and history went: start again from the photo as it is.
            openPhoto(photoUri, 0);
            return;
        }
        Uri next = PhotoNavigator.neighbor(photoUri, 1);
        if (next == null) next = PhotoNavigator.neighbor(photoUri, -1);
        for (Uri u : gone) {
            PhotoNavigator.remove(u);
            if (Picks.MODEL.isSelected(u.toString())) Picks.MODEL.toggle(u.toString());
        }
        if (next == null) finish();
        else openPhoto(next, 1);
    }

    private void saveCopy() {
        commit();
        if (busy) return;
        Toast.makeText(this, "Saving a copy", Toast.LENGTH_SHORT).show();
        final android.content.Context app = getApplicationContext();
        SaveQueue.copy(this, photoUri, made -> Toast.makeText(app,
                made != null ? "Copy saved" : "Couldn't save a copy", Toast.LENGTH_SHORT).show());
    }

    // -------------------------------------------------------------- share

    /** Sends the picked photos, or the one on screen with its caption. */
    private void share() {
        commit();
        if (busy || renderer == null) return;
        final List<Uri> picked = new ArrayList<>();
        for (String key : Picks.MODEL.keys()) picked.add(Uri.parse(key));
        if (picked.isEmpty() || (picked.size() == 1 && picked.get(0).equals(photoUri))) {
            shareCurrent();
            return;
        }
        setBusy(true);
        for (Uri u : picked) SaveQueue.save(this, u);
        SaveQueue.whenDone(() -> {
            if (isFinishing()) return;
            setBusy(false);
            List<Uri> send = new ArrayList<>();
            for (Uri u : picked) send.add(SaveQueue.resolve(u));
            startSharing(ShareIntents.build(getContentResolver(), send), send.size(), "");
        });
    }

    private void shareCurrent() {
        setBusy(true);
        final FilterRenderer r = renderer;
        final Uri uri = photoUri;
        final String caption = history.current().caption;
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            Uri out = null;
            Bitmap result = null;
            try {
                result = r.renderToBitmap(0, true);
                if (result != null) {
                    out = ImageUtils.writeShareFile(app, result, ImageUtils.withoutLocation(
                            ImageUtils.readKeptExif(app.getContentResolver(),
                                    PhotoHistory.sourceFor(app, uri))));
                }
            } catch (Exception | OutOfMemoryError e) {
                out = null;
            } finally {
                if (result != null) result.recycle();
            }
            final Uri file = out;
            main.post(() -> {
                setBusy(false);
                if (isFinishing()) return;
                if (file == null) {
                    Toast.makeText(this, "Couldn't prepare the photo to share", Toast.LENGTH_SHORT).show();
                    return;
                }
                startSharing(ShareIntents.build(getContentResolver(),
                        java.util.Collections.singletonList(file)), 1, caption);
            });
        }, "ImgEdtExport").start();
    }

    private void startSharing(Intent send, int count, String caption) {
        if (send == null) return;
        if (!caption.isEmpty()) send.putExtra(Intent.EXTRA_TEXT, caption);
        try {
            startActivity(Intent.createChooser(send, count == 1 ? "Share photo" : "Share " + count + " photos"));
        } catch (RuntimeException e) {
            Toast.makeText(this, "No app found to share with", Toast.LENGTH_SHORT).show();
        }
    }

    // --------------------------------------------------------------- picks

    private void togglePick() {
        if (!Picks.MODEL.toggle(photoUri.toString())) {
            Toast.makeText(this, "You can pick up to " + Picks.MODEL.max() + " photos", Toast.LENGTH_SHORT).show();
        }
        refreshPicks();
    }

    private void refreshPicks() {
        if (together != null) return;
        boolean can = Deleter.canDelete(photoUri) || PhotoNavigator.canMove(photoUri);
        boolean picked = Picks.MODEL.isSelected(photoUri.toString());
        pickCircle.setImageResource(picked ? R.drawable.ic_done : 0);
        pickCircle.setBackground(Ui.circle(picked ? Ui.ACCENT : 0x33000000, Color.WHITE, dp(2)));
        ((View) pickCircle.getParent()).setVisibility(can ? View.VISIBLE : View.GONE);
        ((View) pickCircle.getParent()).setContentDescription(picked ? "Picked" : "Pick this photo");
        int n = Picks.MODEL.size();
        pickCount.setText(n > 0 ? String.valueOf(n) : "");
        pickCount.setContentDescription(n + " picked");
        if (n == 0) strip.setVisibility(View.GONE);
        if (strip.getVisibility() == View.VISIBLE) fillStrip();
    }

    private void toggleStrip() {
        if (Picks.MODEL.isEmpty()) return;
        boolean show = strip.getVisibility() != View.VISIBLE;
        if (show) showAdjust(false);
        strip.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) fillStrip();
    }

    /** Thumbnails of the picked photos: a tap goes to one, a long press drags it to a new place. */
    private void fillStrip() {
        stripRow.removeAllViews();
        final ContentResolver resolver = getContentResolver();
        for (String key : Picks.MODEL.keys()) {
            final Uri uri = Uri.parse(key);
            ImageView thumb = new ImageView(this);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setPadding(dp(2), dp(2), dp(2), dp(2));
            if (uri.equals(photoUri)) thumb.setBackgroundColor(Ui.ACCENT);
            thumb.setContentDescription("Picked photo");
            thumb.setOnClickListener(v -> {
                if (busy || uri.equals(photoUri)) return;
                requestSave();
                openPhoto(uri, 1);
            });
            dragToReorder(thumb, key);
            stripRow.addView(thumb, new LinearLayout.LayoutParams(dp(60), dp(60)));
            prefetcher.execute(() -> {
                Bitmap small = ImageUtils.decodeBitmapWithOrientation(resolver, uri, dp(60));
                main.post(() -> thumb.setImageBitmap(small));
            });
        }
    }

    private void dragToReorder(View thumb, String key) {
        final boolean[] dragging = {false};
        thumb.setOnLongClickListener(v -> {
            dragging[0] = true;
            v.setAlpha(0.6f);
            v.getParent().requestDisallowInterceptTouchEvent(true); // the strip stays put
            return true;
        });
        thumb.setOnTouchListener((v, event) -> {
            if (!dragging[0]) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_MOVE) {
                int[] row = new int[2];
                stripRow.getLocationOnScreen(row);
                int at = (int) ((event.getRawX() - row[0] - stripRow.getPaddingLeft()) / v.getWidth());
                at = Math.max(0, Math.min(stripRow.getChildCount() - 1, at));
                if (at != stripRow.indexOfChild(v)) {
                    Picks.MODEL.move(key, at);
                    // The others move around it: taking this one out would end the drag.
                    for (int i = stripRow.indexOfChild(v); i < at; i++) {
                        View next = stripRow.getChildAt(i + 1);
                        stripRow.removeView(next);
                        stripRow.addView(next, i);
                    }
                    for (int i = stripRow.indexOfChild(v); i > at; i--) {
                        View before = stripRow.getChildAt(i - 1);
                        stripRow.removeView(before);
                        stripRow.addView(before, i);
                    }
                }
                // Near either side the strip scrolls on.
                int[] edge = new int[2];
                strip.getLocationOnScreen(edge);
                float x = event.getRawX() - edge[0];
                if (x < dp(40)) strip.scrollBy(-dp(8), 0);
                else if (x > strip.getWidth() - dp(40)) strip.scrollBy(dp(8), 0);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                dragging[0] = false;
                v.setAlpha(1f);
                v.setPressed(false);
            }
            return true;
        });
    }

    // ------------------------------------------------------------ gestures

    private float downX, downY, lastX, lastY;
    private boolean swiping, closing, comparing, moved;
    private float zoom = 1f;
    private android.animation.ValueAnimator swipeAnim;
    private final Runnable compareOn = () -> {
        comparing = true;
        if (renderer != null) renderer.setCompareMode(true);
    };

    private void setUpGestures() {
        final ScaleGestureDetector pinch = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    private float focusX, focusY;

                    @Override
                    public boolean onScaleBegin(ScaleGestureDetector d) {
                        focusX = d.getFocusX();
                        focusY = d.getFocusY();
                        return true;
                    }

                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        setZoom(zoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                        // Two fingers moving together carry the photo with them.
                        pan(d.getFocusX() - focusX, d.getFocusY() - focusY);
                        focusX = d.getFocusX();
                        focusY = d.getFocusY();
                        return true;
                    }

                    @Override
                    public void onScaleEnd(ScaleGestureDetector d) {
                        if (Zoom.settle(zoom) == 1f && zoom != 1f) animateZoomOut();
                    }
                });
        final GestureDetector taps = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (captionField.hasFocus()) finishCaption();
                else if (!comparing) setControlsShown(topBar.getVisibility() != View.VISIBLE);
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (zoom > 1f) resetZoom();
                else setZoom(DOUBLE_TAP_ZOOM, e.getX(), e.getY());
                return true;
            }
        });
        previewArea.setOnTouchListener((v, e) -> {
            if (blurControl.isActive() && params != null && params.blurType != FilterParams.BLUR_OFF) {
                return false;
            }
            pinch.onTouchEvent(e);
            taps.onTouchEvent(e);
            onPhotoTouch(e);
            return true;
        });
    }

    private void onPhotoTouch(MotionEvent e) {
        boolean ready = !busy && session != null && renderer != null;
        int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = e.getX();
                downY = lastY = e.getY();
                swiping = closing = comparing = moved = false;
                main.postDelayed(compareOn, 250);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                endCompare();
                if (swiping) settleSwipe(0);
                if (closing) settleDrag();
                swiping = closing = false;
                moved = true;
                break;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - downX;
                float dy = e.getY() - downY;
                if (!moved && Math.hypot(dx, dy) > slop) {
                    moved = true;
                    if (!comparing) main.removeCallbacks(compareOn);
                    if (zoom <= 1f && e.getPointerCount() == 1 && !comparing) {
                        if (ready && Math.abs(dx) > Math.abs(dy) * 1.5f
                                && PhotoNavigator.canMove(photoUri)) {
                            swiping = true;
                        } else if (dy > Math.abs(dx) * 1.5f) {
                            closing = true;
                        }
                    }
                }
                if (swiping) {
                    // The photo follows the finger, slowed down where there is nothing to go to.
                    int step = dx < 0 ? 1 : -1;
                    boolean open = PhotoNavigator.neighbor(photoUri, step) != null;
                    photoFrame.setTranslationX(open ? dx : dx / 4f);
                    showBeside(open ? dx : 0);
                } else if (closing) {
                    photoFrame.setTranslationY(Math.max(0, dy));
                } else if (zoom > 1f && moved && e.getPointerCount() == 1) {
                    pan(e.getX() - lastX, e.getY() - lastY);
                }
                lastX = e.getX();
                lastY = e.getY();
                break;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                // Carry on panning with the finger that stays.
                int stays = e.getActionIndex() == 0 ? 1 : 0;
                lastX = e.getX(stays);
                lastY = e.getY(stays);
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                endCompare();
                boolean lifted = e.getActionMasked() == MotionEvent.ACTION_UP;
                float dx = e.getX() - downX;
                if (swiping) {
                    int step = dx < 0 ? 1 : -1;
                    if (lifted && Math.abs(dx) > previewArea.getWidth() / 4f
                            && PhotoNavigator.neighbor(photoUri, step) != null) {
                        moveTo(step);
                    } else {
                        settleSwipe(0);
                    }
                } else if (closing) {
                    if (lifted && e.getY() - downY > dp(140)) close();
                    else settleDrag();
                }
                swiping = closing = false;
                break;
            }
            default:
                break;
        }
    }

    private void endCompare() {
        main.removeCallbacks(compareOn);
        if (renderer != null) renderer.setCompareMode(false);
    }

    /** Zooms about a point of the preview area, such as where it was tapped. */
    private void setZoom(float z, float focusX, float focusY) {
        float from = zoom;
        zoom = Math.max(1f, Math.min(MAX_ZOOM, z));
        photoFrame.setTranslationX(Zoom.shift(focusX, photoFrame.getLeft() + photoFrame.getWidth() / 2f,
                photoFrame.getTranslationX(), from, zoom));
        photoFrame.setTranslationY(Zoom.shift(focusY, photoFrame.getTop() + photoFrame.getHeight() / 2f,
                photoFrame.getTranslationY(), from, zoom));
        photoFrame.setScaleX(zoom);
        photoFrame.setScaleY(zoom);
        pan(0, 0);
    }

    /** Moves a zoomed photo, never past its own edges. */
    private void pan(float dx, float dy) {
        float maxX = Math.max(0, (photoFrame.getWidth() * zoom - previewArea.getWidth()) / 2f);
        float maxY = Math.max(0, (photoFrame.getHeight() * zoom - previewArea.getHeight()) / 2f);
        photoFrame.setTranslationX(Math.max(-maxX, Math.min(maxX, photoFrame.getTranslationX() + dx)));
        photoFrame.setTranslationY(Math.max(-maxY, Math.min(maxY, photoFrame.getTranslationY() + dy)));
    }

    /** Eases a nearly zoomed out photo back to its full view. */
    private void animateZoomOut() {
        zoom = 1f;
        photoFrame.animate().scaleX(1f).scaleY(1f).translationX(0).translationY(0)
                .setDuration(150).start();
    }

    private void resetZoom() {
        zoom = 1f;
        photoFrame.setScaleX(1f);
        photoFrame.setScaleY(1f);
        photoFrame.setTranslationX(0);
        photoFrame.setTranslationY(0);
    }

    /** A tap on the photo hides everything around it, and another brings it back. */
    private void setControlsShown(boolean shown) {
        // Invisible rather than gone, so the photo doesn't move.
        topBar.setVisibility(shown ? View.VISIBLE : View.INVISIBLE);
        bottomArea.setVisibility(shown ? View.VISIBLE : View.INVISIBLE);
    }

    private void settleDrag() {
        photoFrame.animate().translationY(0).setDuration(150).start();
    }

    /** Slides the photo to {@code target} (a translation), then runs {@code then}. */
    private void slidePhoto(float target, Runnable then) {
        if (swipeAnim != null) swipeAnim.cancel();
        swipeAnim = android.animation.ValueAnimator.ofFloat(photoFrame.getTranslationX(), target);
        swipeAnim.setDuration(180);
        swipeAnim.setInterpolator(new android.view.animation.DecelerateInterpolator());
        swipeAnim.addUpdateListener(a -> {
            float x = (float) a.getAnimatedValue();
            photoFrame.setTranslationX(x);
            showBeside(x);
        });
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

    /** Places the neighbour a photo moved by {@code x} is uncovering, so no gap shows. */
    private void showBeside(float x) {
        Bitmap next = null;
        int step = x < 0 ? 1 : -1;
        if (x != 0 && zoom <= 1f) {
            Uri uri = PhotoNavigator.neighbor(photoUri, step);
            if (uri != null) next = neighbors.get(uri);
        }
        if (next == null) {
            beside.setVisibility(View.GONE);
            return;
        }
        beside.setImageBitmap(next);
        beside.setTranslationX(x + step * previewArea.getWidth());
        beside.setVisibility(View.VISIBLE);
    }

    private void settleSwipe(float target) {
        slidePhoto(target, null);
    }

    /** Opens the neighbour in the list's order: +1 the next photo, -1 the previous. */
    private void moveTo(int step) {
        Uri next = PhotoNavigator.neighbor(photoUri, step);
        if (next == null || busy || session == null) {
            settleSwipe(0);
            return;
        }
        requestSave();
        float width = previewArea.getWidth();
        slidePhoto(-step * width, () -> openPhoto(next, step));
    }

    private void setIntentPhoto(Uri uri) {
        Intent i = getIntent() != null ? new Intent(getIntent()) : new Intent();
        i.putExtra(EXTRA_IMAGE_URI, uri);
        i.putExtra(EXTRA_COPY_ONLY, copyOnly);
        i.setData(uri);
        setIntent(i);
    }

    /** Opens another photo in this same editor, sliding it in from the side it came from. */
    private void openPhoto(Uri uri, int step) {
        photoUri = uri;
        if (step != 0) PhotoNavigator.shown(uri);
        setIntentPhoto(uri);
        history = null;
        own = null;
        refreshHistoryButtons();
        if (session != null) session.end();
        session = null;
        if (renderer != null) renderer.release();
        renderer = null;
        resetZoom();
        captionField.setText("");
        Bitmap ready = neighbors.get(uri);
        pendingSlideIn = ready == null;
        // A photo that is ready has already slid in beside the last one.
        beside.setVisibility(View.GONE);
        photoFrame.setTranslationX(ready != null ? 0 : step * previewArea.getWidth());
        placeholder.setVisibility(View.GONE);
        if (ready != null) {
            placeholder.setImageBitmap(ready);
            placeholder.setVisibility(View.VISIBLE);
            sizePhotoFrame(ready.getWidth(), ready.getHeight());
        }
        // Start on the next neighbours now, ready for another swipe.
        prefetchNeighbors();
        refreshPicks();
        loadImage();
    }

    /** Set while a photo opened by a swipe waits to slide into place. */
    private boolean pendingSlideIn;

    /** Screen-sized copies of the photos a swipe can reach. */
    private NeighborCache<Uri, Bitmap> neighbors;
    private final ExecutorService prefetcher = Executors.newSingleThreadExecutor();

    private void prefetchNeighbors() {
        neighbors.keep(Arrays.asList(PhotoNavigator.neighbor(photoUri, 1),
                PhotoNavigator.neighbor(photoUri, -1)));
    }

    // --------------------------------------------------- crop and draw

    /** The text screen, over the photo as it looks now: adjusted, cropped and drawn on. */
    private void openOcr(final boolean showTexts) {
        finishCaption();
        commit();
        if (busy || renderer == null || session == null) return;
        setBusy(true);
        resetZoom();
        final FilterRenderer r = renderer;
        new Thread(() -> {
            Bitmap shown = r.renderToBitmap(OCR_SIDE, true);
            main.post(() -> {
                setBusy(false);
                if (isFinishing() || shown == null) return;
                session.preview = shown;
                onSubScreen = true;
                Intent ocr = new Intent(this, com.imgedt.editor.ocr.OcrActivity.class);
                // Texts are kept for photos in the gallery, which keep their address.
                if (PhotoWriter.isMediaStore(photoUri)) ocr.putExtra(com.imgedt.editor.ocr.OcrActivity.EXTRA_PHOTO, photoUri);
                ocr.putExtra(com.imgedt.editor.ocr.OcrActivity.EXTRA_SHOW_TEXTS, showTexts);
                startActivityForResult(ocr, REQUEST_OCR);
                overridePendingTransition(0, 0);
            });
        }, "ImgEdtOcrPreview").start();
    }

    private void openScreen(int request) {
        finishCaption();
        commit();
        if (busy || renderer == null || session == null) return;
        setBusy(true);
        resetZoom();
        drawingBefore = DrawOp.copyAll(session.drawOps);
        final FilterRenderer r = renderer;
        final boolean cropped = request == REQUEST_CROP && session.baseEdited;
        final FilterParams adjusted = new FilterParams();
        adjusted.restoreState(params.floatState(), params.intState());
        final android.content.Context app = getApplicationContext();
        final Uri uri = photoUri;
        new Thread(() -> {
            Bitmap withOverlay = r.renderToBitmap(SCREEN_PREVIEW_SIDE, true);
            Bitmap withoutOverlay = request == REQUEST_PAINT && session.overlay != null
                    ? r.renderToBitmap(SCREEN_PREVIEW_SIDE, false) : withOverlay;
            // A cropped photo can also be cropped again from the original.
            Bitmap original = null, originalPreview = null;
            if (cropped) {
                try {
                    original = SaveQueue.originalFor(app, uri);
                    if (original != null) originalPreview = SaveQueue.preview(original, adjusted, SCREEN_PREVIEW_SIDE);
                } catch (OutOfMemoryError | RuntimeException e) {
                    original = originalPreview = null;
                }
            }
            final Bitmap first = original, firstPreview = originalPreview;
            main.post(() -> {
                setBusy(false);
                if (isFinishing()) return;
                session.preview = withOverlay;
                session.previewNoOverlay = withoutOverlay;
                session.original = first;
                session.originalPreview = firstPreview;
                Class<?> target = request == REQUEST_CROP ? CropActivity.class : PaintActivity.class;
                onSubScreen = true;
                startActivityForResult(new Intent(this, target), request);
                overridePendingTransition(0, 0);
            });
        }, "ImgEdtPreview").start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        consent.onActivityResult(requestCode, resultCode);
        writeAccess.onActivityResult(requestCode, resultCode);
        deleter.onActivityResult(requestCode, resultCode);
        if (requestCode == REQUEST_OCR) {
            // Reading text changes nothing in the photo.
            onSubScreen = false;
            if (session != null) session.clearPreviews();
            return;
        }
        if (requestCode != REQUEST_CROP && requestCode != REQUEST_PAINT) return;
        onSubScreen = false;
        if (session == null) return;
        session.clearPreviews();
        if (resultCode != RESULT_OK) return;
        if (requestCode == REQUEST_PAINT) {
            // The Draw screen hands back a flat picture. Rebuild it from the
            // objects, one step for each that was added.
            EditStep now = stepNow();
            boolean pushed = false;
            for (byte[] ops : DrawOpCodec.encodedPrefixes(drawingBefore, session.drawOps)) {
                pushed |= history.push(now.withOps(ops));
            }
            if (pushed) persist();
        } else if (history.push(stepNow())) {
            persist();
        }
        if (renderer != null) {
            renderer.setSourceBitmap(session.base);
            renderer.setOverlayBitmap(session.overlay);
        }
        layoutPreview();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        consent.onRequestPermissionsResult(requestCode, results);
        writeAccess.onRequestPermissionsResult(requestCode, results);
    }

    private void setBusy(boolean b) {
        busy = b;
        progress.setVisibility(b ? View.VISIBLE : View.GONE);
        busyShield.setBackgroundColor(0x66000000);
        busyShield.setVisibility(b ? View.VISIBLE : View.GONE);
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
