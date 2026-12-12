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
import android.widget.SeekBar;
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

    private static final String[] BRUSH_NAMES = {"Pen", "Arrow", "Marker", "Neon", "Eraser"};
    private static final int[] BRUSHES = {
            DrawOp.Stroke.PEN, DrawOp.Stroke.ARROW, DrawOp.Stroke.MARKER, DrawOp.Stroke.NEON, DrawOp.Stroke.ERASER};
    private static final String[] SHAPE_NAMES = {"Rectangle", "Ellipse", "Star", "Arrow"};
    private static final String[] TEXT_STYLES = {"Plain", "Outline", "Frame", "Soft frame"};
    private static final String[] FONTS = {"Sans", "Serif", "Mono", "Narrow"};
    private static final String[] ALIGN = {"Left", "Center", "Right"};

    private EditSession session;
    private PaintView paintView;
    private ImageView undoBtn, redoBtn;
    private LinearLayout toolRow, optionRow, colorRow;
    private SeekBar sizeBar;
    private final TextView[] toolButtons = new TextView[BRUSH_NAMES.length + 3];
    private int shapeType = DrawOp.Shape.RECTANGLE;
    private boolean shapeFilled;
    private int selectedTool; // index into toolButtons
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
        int panelHeight = dp(168);

        paintView = new PaintView(this);
        paintView.setListener(this);
        Bitmap bg = session.previewNoOverlay != null ? session.previewNoOverlay : session.base;
        // Earlier drawings come back editable; only what went through a crop is flat.
        paintView.setPhoto(session.base.getWidth(), session.base.getHeight(), bg,
                session.drawingBase, session.drawOps);
        paintView.setBrushSize(dp(8));
        FrameLayout.LayoutParams pvLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        pvLp.topMargin = dp(52);
        pvLp.bottomMargin = panelHeight;
        root.addView(paintView, pvLp);

        root.addView(buildTopBar(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52), Gravity.TOP));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Ui.PANEL);
        root.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, panelHeight, Gravity.BOTTOM));

        // Brush size and colors
        LinearLayout sizeRow = new LinearLayout(this);
        sizeRow.setGravity(Gravity.CENTER_VERTICAL);
        sizeRow.setPadding(dp(12), 0, dp(12), 0);
        TextView sizeLabel = new TextView(this);
        sizeLabel.setText("Size");
        sizeLabel.setTextColor(Color.WHITE);
        sizeRow.addView(sizeLabel);
        sizeBar = new SeekBar(this);
        sizeBar.setMax(60);
        sizeBar.setProgress(8);
        sizeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                paintView.setBrushSize(dp(Math.max(1, p)));
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        });
        sizeRow.addView(sizeBar, new LinearLayout.LayoutParams(0, dp(40), 1));
        panel.addView(sizeRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));

        colorRow = new LinearLayout(this);
        colorRow.setGravity(Gravity.CENTER_VERTICAL);
        colorRow.setPadding(dp(8), 0, dp(8), 0);
        for (int c : ColorPicker.PALETTE) addSwatch(c);
        TextView custom = Ui.textButton(this, "+");
        custom.setContentDescription("Pick a color");
        custom.setOnClickListener(v -> ColorPicker.show(this, paintView.getBrushColor(), this::setColor));
        colorRow.addView(custom);
        panel.addView(scroll(colorRow), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));

        optionRow = new LinearLayout(this);
        optionRow.setGravity(Gravity.CENTER_VERTICAL);
        optionRow.setPadding(dp(4), 0, dp(4), 0);
        panel.addView(scroll(optionRow), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));

        toolRow = new LinearLayout(this);
        toolRow.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < BRUSH_NAMES.length; i++) {
            final int index = i;
            toolButtons[i] = toolButton(BRUSH_NAMES[i], v -> selectBrush(index));
        }
        int s = BRUSH_NAMES.length;
        toolButtons[s] = toolButton("Shape", v -> selectShapeTool());
        toolButtons[s + 1] = toolButton("Text", v -> addText());
        toolButtons[s + 2] = toolButton("Sticker", v -> StickerPicker.show(this, this::addSticker));
        panel.addView(scroll(toolRow), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        setContentView(root);
        Ui.padForSystemBars(root);

        selectBrush(0);
        onHistoryChanged();
    }

    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Ui.PANEL);
        bar.setPadding(dp(4), 0, dp(4), 0);

        TextView cancel = Ui.textButton(this, "Cancel");
        cancel.setOnClickListener(v -> confirmCancel());
        bar.addView(cancel);
        Ui.addSpacer(bar);

        undoBtn = Ui.iconButton(this, R.drawable.ic_undo);
        undoBtn.setContentDescription("Undo");
        undoBtn.setOnClickListener(v -> paintView.undo());
        bar.addView(undoBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        redoBtn = Ui.iconButton(this, R.drawable.ic_redo);
        redoBtn.setContentDescription("Redo");
        redoBtn.setOnClickListener(v -> paintView.redo());
        bar.addView(redoBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));

        TextView clear = Ui.textButton(this, "Clear");
        clear.setOnClickListener(v -> {
            if (!paintView.canUndo()) return;
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setMessage("Remove everything you drew in this session?")
                    .setPositiveButton("Clear", (d, w) -> paintView.clearAll())
                    .setNegativeButton("Keep", null)
                    .show();
        });
        bar.addView(clear);
        Ui.addSpacer(bar);

        TextView done = Ui.textButton(this, "Done");
        done.setTextColor(Ui.ACCENT);
        done.setOnClickListener(v -> applyDrawing());
        bar.addView(done);
        return bar;
    }

    // ------------------------------------------------------------- tools

    private TextView toolButton(String name, View.OnClickListener l) {
        TextView tv = Ui.textButton(this, name);
        tv.setOnClickListener(l);
        toolRow.addView(tv);
        return tv;
    }

    private void highlightTool(int index) {
        selectedTool = index;
        for (int i = 0; i < toolButtons.length; i++) {
            toolButtons[i].setTextColor(i == index ? Ui.ACCENT : Color.WHITE);
        }
    }

    private void selectBrush(int index) {
        paintView.select(null);
        paintView.setBrush(BRUSHES[index]);
        highlightTool(index);
        optionRow.removeAllViews();
        colorRow.setAlpha(BRUSHES[index] == DrawOp.Stroke.ERASER ? 0.3f : 1f);
    }

    private void selectShapeTool() {
        paintView.select(null);
        paintView.setShape(shapeType, shapeFilled);
        highlightTool(BRUSH_NAMES.length);
        colorRow.setAlpha(1f);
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
        sw.setBackground(Ui.circle(color, 0x80FFFFFF, dp(1)));
        sw.setOnClickListener(v -> setColor(color));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(26), dp(26));
        lp.leftMargin = dp(5);
        lp.rightMargin = dp(5);
        colorRow.addView(sw, lp);
    }

    private void setColor(int color) {
        paintView.setBrushColor(color);
        if (paintView.getBrush() == DrawOp.Stroke.ERASER && paintView.getSelected() == null
                && selectedTool < BRUSH_NAMES.length) {
            selectBrush(0);
        }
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

    @Override
    public void onHistoryChanged() {
        undoBtn.setEnabled(paintView.canUndo());
        undoBtn.setAlpha(paintView.canUndo() ? 1f : 0.35f);
        redoBtn.setEnabled(paintView.canRedo());
        redoBtn.setAlpha(paintView.canRedo() ? 1f : 0.35f);
    }

    @Override
    public void onSelectionChanged(DrawOp.Entity selected) {
        if (selected != null) {
            colorRow.setAlpha(selected instanceof DrawOp.Text ? 1f : 0.3f);
            showEntityOptions(selected);
        } else if (selectedTool == BRUSH_NAMES.length) {
            showShapeOptions();
        } else if (selectedTool < BRUSH_NAMES.length) {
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
            session.setDrawing(layer, paintView.getOps());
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
