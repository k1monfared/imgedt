package com.imgedt.app;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.imgedt.editor.Label;
import com.imgedt.editor.Ui;

/** The support section of Settings: one card per platform, each opening its page. */
final class SupportSection {

    private static final int GRAY = 0xFF9A9A9E;

    private SupportSection() {}

    static View create(Context context) {
        LinearLayout section = new LinearLayout(context);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 6));
        section.addView(text(context, context.getString(R.string.support_title), 16, Color.WHITE));
        TextView why = text(context, context.getString(R.string.support_text), 13, GRAY);
        why.setPadding(0, dp(context, 4), 0, dp(context, 4));
        section.addView(why);
        for (SupportLinks.Link link : SupportLinks.ALL) section.addView(card(context, link));
        return section;
    }

    private static View card(Context context, SupportLinks.Link link) {
        LinearLayout card = new LinearLayout(context);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(0x0FFFFFFF);
        shape.setCornerRadius(dp(context, 14));
        card.setBackground(shape);

        LinearLayout words = new LinearLayout(context);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView name = text(context, link.name, 15, Color.WHITE);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        words.addView(name);
        words.addView(text(context, link.blurb, 13, GRAY));
        card.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(text(context, "\u2192", 18, Ui.ACCENT));

        card.setContentDescription(link.name + ". " + link.blurb);
        card.setFocusable(true);
        card.setOnClickListener(v -> open(context, link.url));
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        place.topMargin = dp(context, 8);
        card.setLayoutParams(place);
        return card;
    }

    private static void open(Context context, String url) {
        try {
            context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(context, R.string.no_browser, Toast.LENGTH_SHORT).show();
        }
    }

    private static TextView text(Context context, String words, int size, int color) {
        TextView view = new Label(context);
        view.setText(words);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
