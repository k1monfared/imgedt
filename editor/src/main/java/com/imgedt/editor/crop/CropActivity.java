package com.imgedt.editor.crop;

import com.imgedt.editor.Label;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.imgedt.editor.EditSession;
import com.imgedt.editor.ImageUtils;
import com.imgedt.editor.R;
import com.imgedt.editor.Ui;

/**
 * Crop, rotate, mirror and correct perspective. Shows the session's preview (with
 * adjustments and drawings) and applies the result to the full-size photo and
 * its drawing layer, so nothing loses resolution.
 */
public class CropActivity extends Activity {

    private CropView cropView;
    private CropAreaView areaView;
    private CropRotationWheel rotationWheel;
    private ImageView expandBtn, mirrorBtn, flipBtn, rotateBtn;
    private LinearLayout aspectRow;
    private Bitmap displayBitmap;
    /** Cropping the untouched photo again, not the one already cropped. */
    private boolean fromOriginal;
    private ImageView originalBtn;
    private static final String PREFS = "crop";
    /** Kept on: later crops start from the original too, until it is turned off. */
    private static final String PREF_FROM_ORIGINAL = "from_original";
    private EditSession session;

    /** What the dial turns, in the order of the labels above it, then the two other tools. */
    private static final String[] TOOLS = {"Rotate", "Vertical", "Horizontal", "Shear", "Corners", "Auto"};
    private static final int[] TOOL_ICONS = {R.drawable.ic_tool_rotate, R.drawable.ic_tool_vertical,
            R.drawable.ic_tool_horizontal, R.drawable.ic_tool_shear, R.drawable.ic_tool_corners,
            R.drawable.ic_tool_auto};
    private static final float[] DIAL_RANGE = {90, 30, 30, 20};
    private static final int CORNERS = 4;

    private int dial;
    private LinearLayout toolRow;
    private CornersView cornersView;
    private View cornersScreen;
    private ImageView resetDialBtn, resetCornersBtn;
    private boolean looking;

    /** 0 = free, -1 = the photo's own shape, otherwise width / height. */
    static final String[] ASPECT_NAMES = {
            "Free", "Original", "Square", "3:2", "2:3", "4:3", "3:4", "5:4", "4:5", "7:5", "5:7", "16:9", "9:16"};
    static final float[] ASPECT_RATIOS = {
            0, -1, 1f, 3f / 2f, 2f / 3f, 4f / 3f, 3f / 4f, 5f / 4f, 4f / 5f, 7f / 5f, 5f / 7f, 16f / 9f, 9f / 16f};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.setupFullscreen(this);

        session = EditSession.get();
        if (session == null || session.base == null) {
            finish();
            return;
        }
        fromOriginal = canUseOriginal()
                && getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(PREF_FROM_ORIGINAL, false);
        displayBitmap = shownBitmap();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        int panelHeight = dp(36 + 64 + 36 + 48);

        cropView = new CropView(this);
        FrameLayout.LayoutParams cropLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        cropLp.bottomMargin = panelHeight;
        root.addView(cropView, cropLp);

        areaView = new CropAreaView(this);
        FrameLayout.LayoutParams areaLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        areaLp.bottomMargin = panelHeight;
        root.addView(areaView, areaLp);

        cropView.setAreaView(areaView);
        areaView.setListener((cropRect, finished) -> {
            if (finished) {
                cropView.getState().updateMinimumScale(cropRect);
            }
        });

        LinearLayout bottomPanel = new LinearLayout(this);
        bottomPanel.setOrientation(LinearLayout.VERTICAL);
        bottomPanel.setBackgroundColor(Ui.PANEL);
        FrameLayout.LayoutParams bottomLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, panelHeight);
        bottomLp.gravity = Gravity.BOTTOM;
        root.addView(bottomPanel, bottomLp);

        HorizontalScrollView toolScroll = new HorizontalScrollView(this);
        toolScroll.setHorizontalScrollBarEnabled(false);
        toolScroll.setFillViewport(true);
        toolRow = new LinearLayout(this);
        toolRow.setGravity(Gravity.CENTER);
        for (int i = 0; i < TOOLS.length; i++) {
            final int index = i;
            ImageView btn = Ui.iconButton(this, TOOL_ICONS[i]);
            btn.setPadding(dp(6), dp(6), dp(6), dp(6));
            btn.setContentDescription(TOOLS[i]);
            btn.setOnClickListener(v -> selectTool(index));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(44), dp(36));
            blp.leftMargin = blp.rightMargin = dp(2);
            toolRow.addView(btn, blp);
        }
        toolScroll.addView(toolRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bottomPanel.addView(toolScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));

        // Flips at the left of the wheel, rotate at the right.
        FrameLayout wheelRow = new FrameLayout(this);
        rotationWheel = new CropRotationWheel(this);
        rotationWheel.setListener(new CropRotationWheel.Listener() {
            @Override
            public void onRotationStarted() {
                cropView.beginTilt();
            }

            @Override
            public void onRotationChanged(float angle) {
                areaView.showNinths(true);
                turnDial(angle);
            }

            @Override
            public void onRotationEnded(float angle) {
                areaView.showNinths(false);
                turnDial(angle);
            }
        });
        FrameLayout.LayoutParams wheelLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        // Room for the two flips on one side, and the same on the other to stay centred.
        wheelLp.leftMargin = wheelLp.rightMargin = dp(96);
        wheelRow.addView(rotationWheel, wheelLp);

        mirrorBtn = flipButton(R.drawable.ic_crop_mirror, "Flip left to right", () -> cropView.flipHorizontal());
        wheelRow.addView(mirrorBtn, new FrameLayout.LayoutParams(dp(48), dp(64),
                Gravity.LEFT | Gravity.CENTER_VERTICAL));
        flipBtn = flipButton(R.drawable.ic_crop_flip, "Flip top to bottom", () -> cropView.flipVertical());
        FrameLayout.LayoutParams flipLp = new FrameLayout.LayoutParams(dp(48), dp(64),
                Gravity.LEFT | Gravity.CENTER_VERTICAL);
        flipLp.leftMargin = dp(48);
        wheelRow.addView(flipBtn, flipLp);

        ImageView rotate90Btn = Ui.iconButton(this, R.drawable.ic_crop_rotate);
        rotate90Btn.setContentDescription("Rotate 90 degrees");
        rotate90Btn.setOnClickListener(v -> {
            cropView.rotate90(-90);
            showDial();
            refreshWheelButtons();
        });
        this.rotateBtn = rotate90Btn;
        wheelRow.addView(rotate90Btn, new FrameLayout.LayoutParams(dp(70), dp(64),
                Gravity.RIGHT | Gravity.CENTER_VERTICAL));
        bottomPanel.addView(wheelRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));

        HorizontalScrollView aspectScroll = new HorizontalScrollView(this);
        aspectScroll.setHorizontalScrollBarEnabled(false);
        aspectRow = new LinearLayout(this);
        aspectRow.setOrientation(LinearLayout.HORIZONTAL);
        aspectRow.setGravity(Gravity.CENTER_VERTICAL);
        aspectRow.setPadding(dp(8), 0, dp(8), 0);
        for (int i = 0; i < ASPECT_NAMES.length; i++) {
            final int index = i;
            TextView btn = new Label(this);
            btn.setText(ASPECT_NAMES[i]);
            btn.setTextColor(i == 0 ? Ui.ACCENT : Color.WHITE);
            btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            btn.setGravity(Gravity.CENTER);
            btn.setPadding(dp(10), 0, dp(10), 0);
            btn.setOnClickListener(v -> selectAspect(index));
            aspectRow.addView(btn, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        aspectScroll.addView(aspectRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bottomPanel.addView(aspectScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));

        // Bottom bar as in the editor: cancel at the left, done at the right.
        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView cancelBtn = Ui.iconButton(this, R.drawable.ic_close);
        cancelBtn.setContentDescription("Cancel");
        cancelBtn.setOnClickListener(v -> {
            setResult(RESULT_CANCELED);
            finish();
        });
        actionRow.addView(cancelBtn, new LinearLayout.LayoutParams(dp(56), dp(48)));
        Ui.addSpacer(actionRow);

        expandBtn = Ui.iconButton(this, R.drawable.ic_expand);
        expandBtn.setContentDescription("Allow empty areas");
        expandBtn.setOnClickListener(v -> {
            boolean allow = !cropView.getAllowBlackAreas();
            cropView.setAllowBlackAreas(allow);
            Ui.tint(expandBtn, allow);
        });
        actionRow.addView(expandBtn, new LinearLayout.LayoutParams(dp(56), dp(48)));

        originalBtn = Ui.iconButton(this, R.drawable.ic_crop_original);
        originalBtn.setContentDescription("Crop the original photo, not the cropped one");
        originalBtn.setOnClickListener(v -> toggleOriginal());
        originalBtn.setVisibility(session.original != null ? View.VISIBLE : View.GONE);
        Ui.tint(originalBtn, fromOriginal);
        actionRow.addView(originalBtn, new LinearLayout.LayoutParams(dp(56), dp(48)));

        resetDialBtn = Ui.iconButton(this, R.drawable.ic_crop_reset);
        resetDialBtn.setOnClickListener(v -> {
            cropView.resetDial(dial);
            showDial();
        });
        actionRow.addView(resetDialBtn, new LinearLayout.LayoutParams(dp(56), dp(48)));
        ImageView resetAllBtn = Ui.iconButton(this, R.drawable.ic_crop_reset_all);
        resetAllBtn.setContentDescription("Reset all");
        resetAllBtn.setOnClickListener(v -> resetAll());
        actionRow.addView(resetAllBtn, new LinearLayout.LayoutParams(dp(56), dp(48)));
        Ui.addSpacer(actionRow);

        ImageView doneBtn = Ui.iconButton(this, R.drawable.ic_done);
        doneBtn.setContentDescription("Done");
        doneBtn.setColorFilter(Ui.ACCENT, android.graphics.PorterDuff.Mode.SRC_IN);
        doneBtn.setOnClickListener(v -> applyCrop());
        actionRow.addView(doneBtn, new LinearLayout.LayoutParams(dp(56), dp(48)));

        bottomPanel.addView(actionRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        cornersScreen = buildCornersScreen();
        cornersScreen.setVisibility(View.GONE);
        root.addView(cornersScreen, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        Ui.installTooltips(root);
        Ui.padForSystemBars(root);

        cropView.setBitmap(displayBitmap);
        showDial();
        root.post(() -> {
            areaView.calculateInitialRect(photoAspect());
            cropView.resetToFit(areaView.getCropRect());
        });
    }

    /**
     * Tools in effect are blue, like the flips; the one the dial turns is on a lighter patch.
     * The first reset button is for that one, and works only when there is something to undo.
     */
    private void refreshTools() {
        CropState s = cropView.getState();
        for (int i = 0; i <= CORNERS; i++) {
            ImageView tool = (ImageView) toolRow.getChildAt(i);
            boolean on = s != null && (i == CORNERS ? s.isCornered() : Math.abs(dialValue(i)) >= 0.05f);
            Ui.tint(tool, on);
            tool.setSelected(on);
            // The one the dial turns sits on a lighter patch.
            tool.setBackground(i == dial ? Ui.rounded(0x33FFFFFF, dp(8)) : null);
        }
        resetDialBtn.setContentDescription(
                "Reset " + (dial == 0 ? "rotation" : TOOLS[dial].toLowerCase(java.util.Locale.US)));
        boolean something = s != null && Math.abs(dialValue(dial)) >= 0.05f;
        resetDialBtn.setEnabled(something);
        resetDialBtn.setAlpha(something ? 1f : 0.4f);
    }

    private float dialValue(int which) {
        CropState s = cropView.getState();
        if (s == null) return 0;
        return which == 0 ? s.rotation : cropView.getTilt(which);
    }

    private ImageView flipButton(int icon, String name, Runnable flip) {
        ImageView button = Ui.iconButton(this, icon);
        button.setContentDescription(name);
        button.setOnClickListener(v -> {
            flip.run();
            showDial(); // the tilts flip too
            refreshWheelButtons();
        });
        return button;
    }

    private void selectTool(int index) {
        if (index == CORNERS) {
            cropView.showCorners(cornersView);
            resetCornersBtn.setVisibility(cropView.getState().isCornered() ? View.VISIBLE : View.GONE);
            cornersScreen.setVisibility(View.VISIBLE);
        } else if (index > CORNERS) {
            autoLevel();
        } else {
            dial = index;
            showDial();
        }
    }

    /** Points the dial at what it now turns. */
    private void showDial() {
        rotationWheel.setRange(DIAL_RANGE[dial], TOOLS[dial]);
        rotationWheel.setAngle(dialValue(dial));
        refreshTools();
    }

    private void turnDial(float angle) {
        if (dial == 0) cropView.setFreeRotation(angle);
        else cropView.setTilt(dial, angle);
        refreshTools();
    }

    /** Reads the photo's lines off the main thread, then sets the dials from them. */
    private void autoLevel() {
        if (looking) return;
        looking = true;
        new Thread(() -> {
            java.util.List<double[]> lines = CropView.edges(displayBitmap);
            runOnUiThread(() -> {
                looking = false;
                if (isFinishing()) return;
                String said = null;
                if (!cropView.level(lines)) said = "No straight lines to go by";
                else if (cropView.isLevel()) said = "The photo already looks straight";
                showDial();
                if (said != null) Toast.makeText(this, said, Toast.LENGTH_SHORT).show();
            });
        }).start();
    }

    /** The screen for dragging four corners, laid over the crop screen. */
    private View buildCornersScreen() {
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(Color.BLACK);
        screen.setClickable(true);
        cornersView = new CornersView(this);
        screen.addView(cornersView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Ui.PANEL);
        ImageView cancel = Ui.iconButton(this, R.drawable.ic_close);
        cancel.setContentDescription("Cancel corners");
        cancel.setOnClickListener(v -> screen.setVisibility(View.GONE));
        bar.addView(cancel, new LinearLayout.LayoutParams(dp(56), dp(48)));
        TextView hint = new Label(this);
        hint.setText("Drag the dots onto the corners");
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hint.setGravity(Gravity.CENTER);
        bar.addView(hint, new LinearLayout.LayoutParams(0, dp(48), 1));
        resetCornersBtn = Ui.iconButton(this, R.drawable.ic_crop_reset);
        resetCornersBtn.setContentDescription("Reset corners");
        resetCornersBtn.setOnClickListener(v -> {
            cropView.resetCorners();
            screen.setVisibility(View.GONE);
            selectAspectLabel(0);
            showDial();
        });
        bar.addView(resetCornersBtn, new LinearLayout.LayoutParams(dp(56), dp(48)));
        ImageView done = Ui.iconButton(this, R.drawable.ic_done);
        done.setContentDescription("Apply corners");
        done.setColorFilter(Ui.ACCENT, android.graphics.PorterDuff.Mode.SRC_IN);
        done.setOnClickListener(v -> {
            if (!cropView.flatten(cornersView.corners())) {
                Toast.makeText(this, "Put the dots on the four corners, without crossing", Toast.LENGTH_SHORT).show();
                return;
            }
            screen.setVisibility(View.GONE);
            selectAspectLabel(0);
            showDial();
        });
        bar.addView(done, new LinearLayout.LayoutParams(dp(56), dp(48)));
        screen.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        return screen;
    }

    @Override
    public void onBackPressed() {
        if (cornersScreen != null && cornersScreen.getVisibility() == View.VISIBLE) {
            cornersScreen.setVisibility(View.GONE);
            return;
        }
        super.onBackPressed();
    }

    private void selectAspectLabel(int index) {
        for (int i = 0; i < aspectRow.getChildCount(); i++) {
            ((TextView) aspectRow.getChildAt(i)).setTextColor(i == index ? Ui.ACCENT : Color.WHITE);
        }
    }

    /**
     * The original can be cropped afresh when the photo was cropped before. Drawings
     * are placed on the cropped photo, so a photo with drawings keeps its crop.
     */
    private boolean canUseOriginal() {
        return session.original != null && session.overlay == null;
    }

    private Bitmap shownBitmap() {
        if (fromOriginal) {
            return session.originalPreview != null ? session.originalPreview : session.original;
        }
        return session.preview != null ? session.preview : session.base;
    }

    /** Switches between cropping the photo as it is and cropping the original again. */
    private void toggleOriginal() {
        if (!fromOriginal && !canUseOriginal()) {
            Toast.makeText(this, "Photos with drawings keep their crop. Undo the drawings first.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        fromOriginal = !fromOriginal;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_FROM_ORIGINAL, fromOriginal).apply();
        Ui.tint(originalBtn, fromOriginal);
        Toast.makeText(this, fromOriginal ? "Cropping the original photo. Later crops start from it too."
                : "Cropping the photo as it is now", Toast.LENGTH_SHORT).show();
        displayBitmap = shownBitmap();
        cropView.setBitmap(displayBitmap);
        cropView.setAllowBlackAreas(false);
        Ui.tint(expandBtn, false);
        areaView.setLockedAspectRatio(0);
        areaView.calculateInitialRect(photoAspect());
        cropView.resetToFit(areaView.getCropRect());
        selectAspectLabel(0);
        showDial();
        refreshWheelButtons();
    }

    private float photoAspect() {
        CropState s = cropView.getState();
        if (s == null) return (float) displayBitmap.getWidth() / displayBitmap.getHeight();
        return s.getOrientedWidth() / s.getOrientedHeight();
    }

    private void selectAspect(int index) {
        float ratio = ASPECT_RATIOS[index];
        if (ratio < 0) ratio = photoAspect();
        areaView.setLockedAspectRatio(ratio);
        areaView.calculateInitialRect(ratio > 0 ? ratio : photoAspect());
        RectF cropRect = areaView.getCropRect();
        cropView.resetToFit(cropRect); // a new shape starts level
        showDial();
        selectAspectLabel(index);
    }

    private void resetAll() {
        CropState before = cropView.getState();
        if (before != null) before.clearPerspective();
        cropView.setAllowBlackAreas(false);
        Ui.tint(expandBtn, false);
        CropState s = cropView.getState();
        if (s != null) {
            s.orientation = 0;
            s.mirrored = false;
            s.flippedH = s.flippedV = false;
            s.quarterTurns = 0;
        }
        selectAspect(0);
        refreshWheelButtons();
    }

    /** Flip and rotate turn blue while they are in effect. */
    private void refreshWheelButtons() {
        CropState s = cropView.getState();
        Ui.tint(mirrorBtn, s != null && s.flippedH);
        Ui.tint(flipBtn, s != null && s.flippedV);
        Ui.tint(rotateBtn, s != null && s.quarterTurns != 0);
    }

    private void applyCrop() {
        // From the original, even no change is one: the old crop goes.
        if (!cropView.hasChanges() && !fromOriginal) {
            setResult(RESULT_CANCELED);
            finish();
            return;
        }
        try {
            Bitmap source = fromOriginal ? session.original : session.base;
            Bitmap newBase = cropView.cropBitmap(source, Color.BLACK, ImageUtils.MAX_SIDE);
            Bitmap newOverlay = session.overlay != null && !fromOriginal
                    ? cropView.cropBitmap(session.overlay, 0, ImageUtils.MAX_SIDE) : null;
            if (newBase == null) {
                Toast.makeText(this, "Couldn't crop the photo", Toast.LENGTH_SHORT).show();
                return;
            }
            if (newOverlay != null
                    && (newOverlay.getWidth() != newBase.getWidth() || newOverlay.getHeight() != newBase.getHeight())) {
                Bitmap fixed = Bitmap.createScaledBitmap(newOverlay, newBase.getWidth(), newBase.getHeight(), true);
                newOverlay.recycle();
                newOverlay = fixed;
            }
            session.setBase(newBase);
            session.setOverlay(newOverlay);
            session.dirty = true;
            setResult(RESULT_OK);
            finish();
        } catch (OutOfMemoryError e) {
            Toast.makeText(this, "Not enough memory to crop this photo", Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
