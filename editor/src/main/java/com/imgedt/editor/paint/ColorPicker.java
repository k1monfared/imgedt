package com.imgedt.editor.paint;

import com.imgedt.editor.Label;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import com.imgedt.editor.Ui;

/** A small hue / saturation / brightness picker shown in a dialog. */
final class ColorPicker {

    interface Callback {
        void onColor(int color);
    }

    static final int[] PALETTE = {
            0xFFFFFFFF, 0xFF000000, 0xFFFF3B30, 0xFFFF9500, 0xFFFFCC00, 0xFF34C759,
            0xFF00C7BE, 0xFF32ADE6, 0xFF007AFF, 0xFF5856D6, 0xFFAF52DE, 0xFFFF2D55,
            0xFFA2845E, 0xFF8E8E93};

    private ColorPicker() {
    }

    static void show(Context context, int initial, Callback callback) {
        float[] hsv = new float[3];
        Color.colorToHSV(initial, hsv);

        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(context, 20);
        box.setPadding(pad, pad, pad, 0);

        View preview = new View(context);
        preview.setBackgroundColor(initial);
        box.addView(preview, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                Ui.dp(context, 48)));

        SeekBar hue = addBar(context, box, "Hue", 360, Math.round(hsv[0]));
        SeekBar sat = addBar(context, box, "Saturation", 100, Math.round(hsv[1] * 100));
        SeekBar val = addBar(context, box, "Brightness", 100, Math.round(hsv[2] * 100));

        SeekBar.OnSeekBarChangeListener update = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                preview.setBackgroundColor(current(hue, sat, val));
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        };
        hue.setOnSeekBarChangeListener(update);
        sat.setOnSeekBarChangeListener(update);
        val.setOnSeekBarChangeListener(update);

        new AlertDialog.Builder(context, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Color")
                .setView(box)
                .setPositiveButton("Use", (d, w) -> callback.onColor(current(hue, sat, val)))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static int current(SeekBar h, SeekBar s, SeekBar v) {
        return Color.HSVToColor(new float[]{h.getProgress(), s.getProgress() / 100f, v.getProgress() / 100f});
    }

    private static SeekBar addBar(Context context, LinearLayout box, String label, int max, int value) {
        TextView tv = new Label(context);
        tv.setText(label);
        tv.setPadding(0, Ui.dp(context, 12), 0, 0);
        box.addView(tv);
        SeekBar bar = new SeekBar(context);
        bar.setMax(max);
        bar.setProgress(value);
        box.addView(bar);
        return bar;
    }
}
