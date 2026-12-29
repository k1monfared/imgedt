package com.imgedt.editor.paint;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.imgedt.editor.EditSession;
import com.imgedt.editor.R;
import com.imgedt.editor.Ui;

/**
 * Draw on the photo: pen, arrow, marker, neon and eraser brushes, shapes, text
 * and emoji stickers. The result goes to the session's drawing layer, which sits
 * on top of the photo and is not changed by adjustments.
 */
public class PaintActivity extends Activity implements PaintView.Listener {

    private static final String[] BRUSH_NAMES = {"Pen", "Arrow", "Marker", "Neon", "Blur", "Censor", "Eraser"};
    private static final int[] BRUSHES = {
            DrawOp.Stroke.PEN, DrawOp.Stroke.ARROW, DrawOp.Stroke.MARKER, DrawOp.Stroke.NEON,
            DrawOp.Stroke.BLUR, DrawOp.Stroke.CENSOR, DrawOp.Stroke.ERASER};
    private static final String[] SHAPE_NAMES = {"Rectangle", "Ellipse", "Star", "Arrow"};
    private static final String[] TEXT_STYLES = {"Plain", "Outline", "Frame", "Soft frame"};
    private static final String[] FONTS = {"Sans", "Serif", "Mono", "Narrow"};
    private static final String[] ALIGN = {"Left", "Center", "Right"};

    private static final int[] BRUSH_ICONS = {
            R.drawable.ic_brush_pen, R.drawable.ic_brush_arrow, R.drawable.ic_brush_marker,
            R.drawable.ic_brush_neon, R.drawable.ic_brush_blur, R.drawable.ic_brush_censor,
            R.drawable.ic_paint_eraser};
    /** Brush width range, in dp, that the size slider covers. */
    static final float MIN_SIZE_DP = 1f;
    static final float MAX_SIZE_DP = 60f;
    static final float DEFAULT_SIZE_DP = 8f;

    /** Which of Draw (0), Sticker (1) or Text (2) to open on. */

    private EditSession session;
    private PaintView paintView;
    private SizeSlider sizeSlider;
    private ImageView undoBtn, redoBtn;
    private ImageView clearDrawingsBtn, clearTextsBtn;
    private LinearLayout toolRow, optionRow, colorRow;
    private View colorCircle;
    /** Brush buttons, then the shapes button. */
    private final ImageView[] toolButtons = new ImageView[BRUSH_NAMES.length + 1];
    private final TextView[] tabs = new TextView[3];
    private final java.util.List<View> swatches = new java.util.ArrayList<>();
    private final java.util.List<Integer> swatchColors = new java.util.ArrayList<>();
    private int shapeType = DrawOp.Shape.RECTANGLE;
    private boolean shapeFilled;
    private int selectedTool = -1; // index into toolButtons, -1 until one is chosen
    private int textStyle = DrawOp.Text.STYLE_PLAIN;
    private int textFont = DrawOp.Text.FONT_SANS;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.setupFullscreen(this);

        session = EditSession.get();
        if (session == null || session.base == null) {
            finish();
            return;
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        // Colors, options, tools, then the bottom bar
        int panelHeight = dp(44 + 40 + 48 + 48);

        FrameLayout paintArea = new FrameLayout(this);
        FrameLayout.LayoutParams areaLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        areaLp.topMargin = dp(52);
        areaLp.bottomMargin = panelHeight;
        root.addView(paintArea, areaLp);

        paintView = new PaintView(this);
        paintView.setListener(this);
        Bitmap bg = session.previewNoOverlay != null ? session.previewNoOverlay : session.base;
        // Earlier drawings come back editable; only what went through a crop is flat.
        paintView.setPhoto(session.base.getWidth(), session.base.getHeight(), bg,
                session.drawingBase, session.drawOps);
        paintView.setBrushSize(dp(DEFAULT_SIZE_DP));
        paintArea.addView(paintView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Brush size: a wedge on the left edge, over the photo
        sizeSlider = new SizeSlider(this);
        sizeSlider.setFraction(fractionForSize(DEFAULT_SIZE_DP));
        sizeSlider.setListener(f -> {
            float px = dp(sizeForFraction(f));
            paintView.setBrushSize(px);
            sizeSlider.setPreview(px / 2f, previewColor());
        });
        sizeSlider.setPreview(dp(DEFAULT_SIZE_DP) / 2f, Color.WHITE);
        paintArea.addView(sizeSlider, new FrameLayout.LayoutParams(
                dp(112), dp(240), Gravity.LEFT | Gravity.CENTER_VERTICAL));

        root.addView(buildTopBar(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52), Gravity.TOP));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Ui.PANEL);
        root.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, panelHeight, Gravity.BOTTOM));

        // Colors: the one in use has a white ring
        colorRow = new LinearLayout(this);
        colorRow.setGravity(Gravity.CENTER_VERTICAL);
        colorRow.setPadding(dp(8), 0, dp(8), 0);
        for (int c : ColorPicker.PALETTE) addSwatch(c);
        TextView custom = Ui.textButton(this, "+");
        custom.setTextSize(20);
        custom.setContentDescription("More colors");
        custom.setOnClickListener(v -> ColorPicker.show(this, currentColor(), this::setColor));
        colorRow.addView(custom);
        panel.addView(scroll(colorRow), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        optionRow = new LinearLayout(this);
        optionRow.setGravity(Gravity.CENTER_VERTICAL);
        optionRow.setPadding(dp(4), 0, dp(4), 0);
        panel.addView(scroll(optionRow), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));

        // Tools: the current color first, then the brushes and shapes
        toolRow = new LinearLayout(this);
        toolRow.setGravity(Gravity.CENTER);
        colorCircle = new View(this);
        colorCircle.setContentDescription("Color in use. Tap for more colors");
        colorCircle.setOnClickListener(v -> ColorPicker.show(this, currentColor(), this::setColor));
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(dp(30), dp(30));
        ccLp.leftMargin = dp(9);
        ccLp.rightMargin = dp(9);
        toolRow.addView(colorCircle, ccLp);
        for (int i = 0; i < BRUSH_NAMES.length; i++) {
            final int index = i;
            toolButtons[i] = toolButton(BRUSH_ICONS[i], BRUSH_NAMES[i], v -> selectBrush(index));
        }
        int s = BRUSH_NAMES.length;
        toolButtons[s] = toolButton(R.drawable.ic_brush_shape, "Shapes", v -> selectShapeTool());
        LinearLayout toolLine = new LinearLayout(this);
        toolLine.setGravity(Gravity.CENTER);
        toolLine.addView(scroll(toolRow), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        panel.addView(toolLine, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        panel.addView(buildBottomBar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        setContentView(root);
        Ui.installTooltips(root);
        Ui.padForSystemBars(root);

        // The user picks what to do first.
        paintView.setTool(PaintView.TOOL_NONE);
        refreshColorViews(paintView.getBrushColor());
        onHistoryChanged();
    }

    static float sizeForFraction(float f) {
        // Squared, so the thin sizes get most of the wedge
        float c = Math.max(0f, Math.min(1f, f));
        return MIN_SIZE_DP + (MAX_SIZE_DP - MIN_SIZE_DP) * c * c;
    }

    static float fractionForSize(float sizeDp) {
        float t = (sizeDp - MIN_SIZE_DP) / (MAX_SIZE_DP - MIN_SIZE_DP);
        return (float) Math.sqrt(Math.max(0f, Math.min(1f, t)));
    }

    /** Undo and redo at the top left, the two ways of clearing at the top right. */
    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(4), 0, dp(4), 0);

        undoBtn = Ui.iconButton(this, R.drawable.ic_undo);
        undoBtn.setContentDescription("Undo");
        undoBtn.setOnClickListener(v -> paintView.undo());
        bar.addView(undoBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        redoBtn = Ui.iconButton(this, R.drawable.ic_redo);
        redoBtn.setContentDescription("Redo");
        redoBtn.setOnClickListener(v -> paintView.redo());
        bar.addView(redoBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        Ui.addSpacer(bar);

        clearDrawingsBtn = clearButton(R.drawable.ic_clear_drawings, "Clear all drawings",
                "Remove all drawings, shapes and stickers?", () -> paintView.clearDrawings());
        bar.addView(clearDrawingsBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        clearTextsBtn = clearButton(R.drawable.ic_clear_texts, "Delete all texts",
                "Delete all texts?", () -> paintView.clearTexts());
        bar.addView(clearTextsBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        return bar;
    }

    private ImageView clearButton(int icon, String name, String question, Runnable clear) {
        ImageView button = Ui.iconButton(this, icon);
        button.setContentDescription(name);
        button.setOnClickListener(v -> new AlertDialog.Builder(this,
                android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setMessage(question)
                .setPositiveButton("Remove", (d, w) -> clear.run())
                .setNegativeButton("Keep", null)
                .show());
        return button;
    }

    /** Cancel at the bottom left, Done at the bottom right, Draw, Sticker and Text between. */
    private View buildBottomBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        ImageView cancel = Ui.iconButton(this, R.drawable.ic_close);
        cancel.setContentDescription("Cancel");
        cancel.setOnClickListener(v -> confirmCancel());
        bar.addView(cancel, new LinearLayout.LayoutParams(dp(56), dp(48)));

        String[] names = {"Draw", "Sticker", "Text"};
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            TextView tab = Ui.textButton(this, names[i]);
            tab.setTextSize(13);
            tab.setOnClickListener(v -> onTab(index));
            tabs[i] = tab;
            bar.addView(tab, new LinearLayout.LayoutParams(0, dp(48), 1));
        }
        highlightTab(-1);

        ImageView done = Ui.iconButton(this, R.drawable.ic_done);
        done.setContentDescription("Done");
        done.setColorFilter(Ui.ACCENT, android.graphics.PorterDuff.Mode.SRC_IN);
        done.setOnClickListener(v -> applyDrawing());
        bar.addView(done, new LinearLayout.LayoutParams(dp(56), dp(48)));
        return bar;
    }

    private void onTab(int index) {
        if (index == 0) {
            paintView.select(null);
            if (selectedTool == BRUSH_NAMES.length) selectShapeTool();
            else selectBrush(Math.max(0, selectedTool));
        } else if (index == 1) {
            StickerPicker.show(this, this::addSticker);
        } else {
            addText();
        }
    }

    private void highlightTab(int index) {
        for (int i = 0; i < tabs.length; i++) {
            if (tabs[i] != null) tabs[i].setTextColor(i == index ? Color.WHITE : 0x99FFFFFF);
        }
    }

    // ------------------------------------------------------------- tools

    private ImageView toolButton(int icon, String name, View.OnClickListener l) {
        ImageView iv = Ui.iconButton(this, icon);
        iv.setContentDescription(name);
        iv.setOnClickListener(l);
        toolRow.addView(iv, new LinearLayout.LayoutParams(dp(44), dp(44)));
        return iv;
    }

    private void highlightTool(int index) {
        selectedTool = index;
        refreshToolButtons();
        highlightTab(0);
    }

    /**
     * The chosen brush sits on a light circle and is drawn in the color in use, so
     * the color shows on the brush itself. The eraser stays white.
     */
    private void refreshToolButtons() {
        int color = paintView.getBrushColor();
        for (int i = 0; i < toolButtons.length; i++) {
            boolean on = i == selectedTool;
            boolean eraser = i < BRUSH_NAMES.length && colorless(BRUSHES[i]);
            int tint = on && !eraser ? visibleTint(color) : Color.WHITE;
            toolButtons[i].setColorFilter(tint, android.graphics.PorterDuff.Mode.SRC_IN);
            toolButtons[i].setBackground(on ? Ui.circle(0x30FFFFFF, 0, 0) : null);
            toolButtons[i].setAlpha(on ? 1f : 0.75f);
        }
    }

    /** The eraser, blur and censor brushes take no color: picking one goes back to the pen. */
    static boolean colorless(int brush) {
        return brush == DrawOp.Stroke.ERASER || EffectBrush.isEffect(brush);
    }

    /** Black and very dark colors would vanish on the dark panel, so they show as gray. */
    static int visibleTint(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        if (hsv[2] < 0.25f) return 0xFF8E8E93;
        return color | 0xFF000000;
    }

    private void selectBrush(int index) {
        paintView.select(null);
        paintView.setBrush(BRUSHES[index]);
        highlightTool(index);
        optionRow.removeAllViews();
        boolean eraser = colorless(BRUSHES[index]);
        colorRow.setAlpha(eraser ? 0.3f : 1f);
        colorCircle.setAlpha(eraser ? 0.3f : 1f);
    }

    private void selectShapeTool() {
        paintView.select(null);
        paintView.setShape(shapeType, shapeFilled);
        highlightTool(BRUSH_NAMES.length);
        colorRow.setAlpha(1f);
        colorCircle.setAlpha(1f);
        showShapeOptions();
    }

    private void showShapeOptions() {
        optionRow.removeAllViews();
        for (int i = 0; i < SHAPE_NAMES.length; i++) {
            final int type = i;
            addOption(SHAPE_NAMES[i], i == shapeType, v -> {
                shapeType = type;
                paintView.setShape(shapeType, shapeFilled);
                showShapeOptions();
            });
        }
        addOption(shapeFilled ? "Filled" : "Outline", shapeFilled, v -> {
            shapeFilled = !shapeFilled;
            paintView.setShape(shapeType, shapeFilled);
            showShapeOptions();
        });
    }

    private void addOption(String name, boolean active, View.OnClickListener l) {
        TextView tv = Ui.textButton(this, name);
        tv.setTextColor(active ? Ui.ACCENT : 0xCCFFFFFF);
        tv.setOnClickListener(l);
        optionRow.addView(tv);
    }

    private void addSwatch(int color) {
        View sw = new View(this);
        sw.setOnClickListener(v -> setColor(color));
        sw.setContentDescription("Color");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(28), dp(28));
        lp.leftMargin = dp(4);
        lp.rightMargin = dp(4);
        colorRow.addView(sw, lp);
        swatches.add(sw);
        swatchColors.add(color);
    }

    /** The color of the selected text or shape, or the brush color. */
    private int currentColor() {
        DrawOp.Entity e = paintView.getSelected();
        return e != null ? e.color : paintView.getBrushColor();
    }

    private int previewColor() {
        return colorless(paintView.getBrush()) && selectedTool < BRUSH_NAMES.length
                ? 0x80FFFFFF : paintView.getBrushColor();
    }

    private void setColor(int color) {
        paintView.setBrushColor(color);
        if (colorless(paintView.getBrush()) && paintView.getSelected() == null
                && selectedTool < BRUSH_NAMES.length) {
            selectBrush(0);
        }
        refreshColorViews(color);
    }

    /** Shows the color in use: on the color circle, the chosen brush and a ring on its swatch. */
    private void refreshColorViews(int color) {
        colorCircle.setBackground(Ui.circle(color, Color.WHITE, dp(2)));
        for (int i = 0; i < swatches.size(); i++) {
            int c = swatchColors.get(i);
            boolean on = (c | 0xFF000000) == (color | 0xFF000000);
            View sw = swatches.get(i);
            sw.setBackground(Ui.circle(c, on ? Color.WHITE : 0x80FFFFFF, dp(on ? 3 : 1)));
            sw.setScaleX(on ? 1.15f : 1f);
            sw.setScaleY(on ? 1.15f : 1f);
            sw.setSelected(on);
        }
        refreshToolButtons();
        sizeSlider.setPreview(paintView.getBrushSize() / 2f, previewColor());
    }

    // ---------------------------------------------------------- entities

    private void addText() {
        editText(null);
    }

    private void editText(DrawOp.Text existing) {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setMinLines(2);
        if (existing != null) {
            input.setText(existing.text);
            input.setSelection(existing.text.length());
        }
        FrameLayout box = new FrameLayout(this);
        int pad = dp(20);
        box.setPadding(pad, dp(8), pad, 0);
        box.addView(input);

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(existing == null ? "Add text" : "Edit text")
                .setView(box)
                .setPositiveButton("Done", (d, w) -> {
                    String text = input.getText().toString();
                    if (existing != null) {
                        if (text.trim().isEmpty()) {
                            paintView.deleteSelected();
                        } else {
                            existing.text = text;
                            paintView.entityChanged();
                        }
                        return;
                    }
                    if (text.trim().isEmpty()) return;
                    DrawOp.Text t = new DrawOp.Text();
                    t.text = text;
                    t.color = paintView.getBrushColor();
                    t.style = textStyle;
                    t.font = textFont;
                    paintView.addEntity(t);
                })
                .setNegativeButton("Cancel", null)
                .show();
        input.requestFocus();
    }

    private void addSticker(String emoji) {
        DrawOp.Sticker s = new DrawOp.Sticker();
        s.emoji = emoji;
        s.color = Color.WHITE;
        paintView.addEntity(s);
    }

    private void showEntityOptions(DrawOp.Entity e) {
        optionRow.removeAllViews();
        if (e instanceof DrawOp.Text) {
            DrawOp.Text t = (DrawOp.Text) e;
            addOption("Edit", false, v -> editText(t));
            addOption(TEXT_STYLES[t.style], true, v -> {
                t.style = (t.style + 1) % TEXT_STYLES.length;
                textStyle = t.style;
                paintView.entityChanged();
                showEntityOptions(t);
            });
            addOption(FONTS[t.font], true, v -> {
                t.font = (t.font + 1) % FONTS.length;
                textFont = t.font;
                paintView.entityChanged();
                showEntityOptions(t);
            });
            addOption(ALIGN[t.align + 1], true, v -> {
                t.align = t.align >= 1 ? -1 : t.align + 1;
                paintView.entityChanged();
                showEntityOptions(t);
            });
        } else {
            addOption("Mirror", e.mirrored, v -> {
                e.mirrored = !e.mirrored;
                paintView.entityChanged();
                showEntityOptions(e);
            });
        }
        addOption("Delete", false, v -> paintView.deleteSelected());
    }

    // ---------------------------------------------------------- listener

    private static void enable(ImageView button, boolean on) {
        button.setEnabled(on);
        button.setAlpha(on ? 1f : 0.35f);
    }

    @Override
    public void onHistoryChanged() {
        enable(clearDrawingsBtn, paintView.hasDrawings());
        enable(clearTextsBtn, paintView.hasTexts());
        undoBtn.setEnabled(paintView.canUndo());
        undoBtn.setAlpha(paintView.canUndo() ? 1f : 0.35f);
        redoBtn.setEnabled(paintView.canRedo());
        redoBtn.setAlpha(paintView.canRedo() ? 1f : 0.35f);
    }

    @Override
    public void onSelectionChanged(DrawOp.Entity selected) {
        refreshColorViews(selected != null ? selected.color : paintView.getBrushColor());
        if (selected != null) {
            colorRow.setAlpha(selected instanceof DrawOp.Text ? 1f : 0.3f);
            showEntityOptions(selected);
        } else if (selectedTool == BRUSH_NAMES.length) {
            showShapeOptions();
        } else if (selectedTool >= 0) {
            selectBrush(selectedTool);
        } else {
            optionRow.removeAllViews();
            colorRow.setAlpha(1f);
        }
    }

    @Override
    public void onEntityTapped(DrawOp.Entity entity) {
        if (entity instanceof DrawOp.Text) editText((DrawOp.Text) entity);
    }

    // ------------------------------------------------------------- finish

    @Override
    public void onBackPressed() {
        confirmCancel();
    }

    private void confirmCancel() {
        if (!paintView.hasChanges()) {
            setResult(RESULT_CANCELED);
            finish();
            return;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setMessage("Discard your drawing?")
                .setPositiveButton("Discard", (d, w) -> {
                    setResult(RESULT_CANCELED);
                    finish();
                })
                .setNegativeButton("Keep editing", null)
                .show();
    }

    private void applyDrawing() {
        if (!paintView.hasChanges()) {
            setResult(RESULT_CANCELED);
            finish();
            return;
        }
        try {
            paintView.select(null);
            Bitmap layer = paintView.getResult();
            if (paintView.droppedFlatDrawings()) session.dropDrawingBase();
            java.util.List<DrawOp> ops = paintView.getOps();
            if (EffectBrush.any(ops)) {
                // Blur and censor become part of the photo, under the drawings.
                session.setBase(EffectBrush.apply(session.base, ops));
                ops = EffectBrush.withoutEffects(ops);
            }
            session.setDrawing(layer, ops);
            session.dirty = true;
            setResult(RESULT_OK);
            finish();
        } catch (OutOfMemoryError e) {
            Toast.makeText(this, "Not enough memory to save the drawing", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (paintView != null && isFinishing()) paintView.recycle();
    }

    private HorizontalScrollView scroll(View content) {
        HorizontalScrollView sv = new HorizontalScrollView(this);
        sv.setHorizontalScrollBarEnabled(false);
        sv.addView(content);
        return sv;
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
