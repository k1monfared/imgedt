package com.imgedt.editor;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

/**
 * Which photos had their metadata erased or scrambled here. An erased photo can't say
 * so itself, so the app keeps the note, with the file's size: a photo another app has
 * since rewritten counts as original again.
 */
public final class MetadataState {

    public enum State { ORIGINAL, ERASED, SCRAMBLED }

    private static final String PREFS = "metadata_state";

    private MetadataState() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** @param size the file's size now, or 0 if it isn't known */
    public static State of(Context context, Uri uri, long size) {
        String stored = prefs(context).getString(uri.toString(), null);
        if (stored == null) return State.ORIGINAL;
        int colon = stored.indexOf(':');
        try {
            if (size > 0 && Long.parseLong(stored.substring(colon + 1)) != size) return State.ORIGINAL;
            return State.valueOf(stored.substring(0, colon));
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            return State.ORIGINAL;
        }
    }

    static void set(Context context, Uri uri, State state, long size) {
        SharedPreferences.Editor edit = prefs(context).edit();
        if (state == State.ORIGINAL) edit.remove(uri.toString());
        else edit.putString(uri.toString(), state.name() + ":" + size);
        edit.apply();
    }

    /** The app wrote the photo again, so the note goes with the new size. */
    static void rewritten(Context context, Uri uri, long size) {
        State state = of(context, uri, 0);
        if (state != State.ORIGINAL) set(context, uri, state, size);
    }

    /** A copy is what its source was. */
    static void inherit(Context context, Uri from, Uri copy) {
        State state = of(context, from, 0);
        if (state == State.ORIGINAL) return;
        long[] print = PhotoHistory.fingerprint(context, copy);
        if (print != null) set(context, copy, state, print[0]);
    }
}
