package com.imgedt.editor.paint;

import android.app.AlertDialog;
import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.GridLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.imgedt.editor.Ui;

/**
 * Emoji used as stickers. The app ships no sticker artwork, which keeps it small;
 * emoji come from the device's own font.
 */
final class StickerPicker {

    interface Callback {
        void onPicked(String emoji);
    }

    static final String[] EMOJI = {
            "😀", "😂", "😍", "🥰", "😎", "🤩",
            "😘", "😜", "🤔", "😴", "😱", "😭",
            "😡", "🥳", "😇", "🤯", "👍", "👎",
            "👏", "🙌", "🙏", "💪", "✌️", "👌",
            "❤️", "🧡", "💛", "💚", "💙", "💜",
            "💔", "🔥", "⭐", "✨", "🎉", "🎈",
            "🎁", "🎂", "🌹", "🌻", "🌴", "☀️",
            "🌙", "⚡", "❄️", "🌈", "☁️", "💧",
            "🐶", "🐱", "🦊", "🐻", "🐼", "🦄",
            "🍕", "🍔", "🍩", "☕", "🍺", "🍷",
            "⚽", "🏀", "🎵", "📷", "🚗", "✈️",
            "💯", "✅", "❌", "❗", "❓", "👀"};

    private StickerPicker() {
    }

    static void show(Context context, Callback callback) {
        GridLayout grid = new GridLayout(context);
        grid.setColumnCount(6);
        int pad = Ui.dp(context, 12);
        grid.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(context);
        scroll.addView(grid);

        AlertDialog dialog = new AlertDialog.Builder(context, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Stickers")
                .setView(scroll)
                .setNegativeButton("Cancel", null)
                .create();

        int cell = Ui.dp(context, 48);
        for (String e : EMOJI) {
            TextView tv = new TextView(context);
            tv.setText(e);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
            tv.setGravity(Gravity.CENTER);
            tv.setOnClickListener(v -> {
                dialog.dismiss();
                callback.onPicked(e);
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = cell;
            lp.height = cell;
            grid.addView(tv, lp);
        }
        dialog.show();
    }
}
