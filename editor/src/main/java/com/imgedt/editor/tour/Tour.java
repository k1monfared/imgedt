package com.imgedt.editor.tour;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;

import java.util.List;

/**
 * The short guided tour: which parts have been seen, and showing one. There are
 * two parts, each shown the first time its screen is reached.
 */
public final class Tour {

    public static final String GALLERY = "gallery";
    public static final String EDITOR = "editor";

    /** One stop: what is said, and the views ringed while saying it. */
    public static final class Step {
        final CharSequence title, body;
        final View[] targets;

        public Step(CharSequence title, CharSequence body, View... targets) {
            this.title = title;
            this.body = body;
            this.targets = targets;
        }
    }

    private static final String PREFS = "tour";

    private Tour() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean seen(Context c, String part) {
        return prefs(c).getBoolean(part, false);
    }

    public static void markSeen(Context c, String part) {
        prefs(c).edit().putBoolean(part, true).apply();
    }

    /** Both parts are shown again. */
    public static void reset(Context c) {
        prefs(c).edit().clear().apply();
    }

    /** Shows a part over the activity, unless it was seen or one is showing. */
    public static boolean show(Activity activity, String part, List<Step> steps) {
        if (steps.isEmpty() || seen(activity, part) || overlay(activity) != null) return false;
        ViewGroup content = activity.findViewById(android.R.id.content);
        content.addView(new TourOverlay(activity, part, steps), new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return true;
    }

    /** Ends the part on screen, as Skip does. False when none is showing. */
    public static boolean dismiss(Activity activity) {
        TourOverlay showing = overlay(activity);
        if (showing == null) return false;
        showing.finish();
        return true;
    }

    private static TourOverlay overlay(Activity activity) {
        ViewGroup content = activity.findViewById(android.R.id.content);
        for (int i = content.getChildCount() - 1; i >= 0; i--) {
            View child = content.getChildAt(i);
            if (child instanceof TourOverlay) return (TourOverlay) child;
        }
        return null;
    }
}
