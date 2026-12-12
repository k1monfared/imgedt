package com.imgedt.editor;

import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.os.Parcelable;

import java.util.ArrayList;
import java.util.List;

/** Builds share intents and reads photos handed over by other apps. */
public final class ShareIntents {

    private ShareIntents() {
    }

    /**
     * Builds an intent that sends one or more photos. The URIs go in both
     * EXTRA_STREAM and ClipData, because read grants travel with ClipData.
     * Returns null for an empty list.
     */
    public static Intent build(ContentResolver resolver, List<Uri> uris) {
        if (uris == null || uris.isEmpty()) return null;
        Intent send;
        if (uris.size() == 1) {
            send = new Intent(Intent.ACTION_SEND);
            send.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        } else {
            send = new Intent(Intent.ACTION_SEND_MULTIPLE);
            send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<Parcelable>(uris));
        }
        send.setType(mimeFor(resolver, uris));
        send.setClipData(clipOf(resolver, uris));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return send;
    }

    /** ClipData holding every URI, for passing read grants on. */
    public static ClipData clipOf(ContentResolver resolver, List<Uri> uris) {
        ClipData clip = ClipData.newRawUri("", uris.get(0));
        for (int i = 1; i < uris.size(); i++) clip.addItem(new ClipData.Item(uris.get(i)));
        return clip;
    }

    /** "image/jpeg" when every photo is a JPEG, otherwise "image/*". */
    static String mimeFor(ContentResolver resolver, List<Uri> uris) {
        String common = null;
        for (Uri u : uris) {
            String t = null;
            try {
                t = resolver != null ? resolver.getType(u) : null;
            } catch (RuntimeException ignored) {
            }
            if (t == null || !t.startsWith("image/")) return "image/*";
            if (common == null) common = t;
            else if (!common.equals(t)) return "image/*";
        }
        return common != null ? common : "image/*";
    }

    /**
     * Reads the photos another app handed over with SEND, SEND_MULTIPLE, EDIT or VIEW.
     * Duplicates and empty entries are dropped; the order is kept.
     */
    @SuppressWarnings("deprecation")
    public static List<Uri> incoming(Intent intent) {
        List<Uri> out = new ArrayList<>();
        if (intent == null || intent.getAction() == null) return out;
        String action = intent.getAction();
        if (Intent.ACTION_SEND.equals(action)) {
            Parcelable p = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (p instanceof Uri) addUnique(out, (Uri) p);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            ArrayList<Parcelable> list = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (list != null) {
                for (Parcelable p : list) {
                    if (p instanceof Uri) addUnique(out, (Uri) p);
                }
            }
        } else if (Intent.ACTION_EDIT.equals(action) || Intent.ACTION_VIEW.equals(action)) {
            if (intent.getData() != null) addUnique(out, intent.getData());
        }
        if (out.isEmpty() && intent.getClipData() != null) {
            ClipData clip = intent.getClipData();
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri u = clip.getItemAt(i).getUri();
                if (u != null) addUnique(out, u);
            }
        }
        return out;
    }

    /** Reads the photos a picker returned: one in getData, or several in ClipData. */
    public static List<Uri> picked(Intent data) {
        List<Uri> out = new ArrayList<>();
        if (data == null) return out;
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri u = clip.getItemAt(i).getUri();
                if (u != null) addUnique(out, u);
            }
        }
        if (out.isEmpty() && data.getData() != null) addUnique(out, data.getData());
        return out;
    }

    private static void addUnique(List<Uri> list, Uri u) {
        if (u != null && !list.contains(u)) list.add(u);
    }
}
