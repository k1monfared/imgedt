package com.imgedt.editor;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.imgedt.editor.history.EditSettings;
import com.imgedt.editor.history.EditStep;
import com.imgedt.editor.history.SharedEdits;

import java.util.ArrayList;
import java.util.List;

/** The copied edits. They stay until others are copied, also after the app closes. */
public final class EditClipboard {

    private static final String PREFS = "clipboard";

    public static final class Clip {
        private final float[] floats;
        private final int[] ints;
        public final List<EditSettings.Setting> settings;

        private Clip(float[] floats, int[] ints, List<EditSettings.Setting> settings) {
            this.floats = floats;
            this.ints = ints;
            this.settings = settings;
        }

        /** Puts these settings in an intent, to hand them to another screen. */
        void into(Intent intent) {
            String[] ids = new String[settings.size()];
            for (int i = 0; i < ids.length; i++) ids[i] = settings.get(i).id;
            intent.putExtra("floats", floats).putExtra("ints", ints).putExtra("settings", ids);
        }

        /** The settings {@link #into} put there. */
        public static Clip from(Intent intent) {
            List<EditSettings.Setting> settings = new ArrayList<>();
            for (String id : intent.getStringArrayExtra("settings")) settings.add(EditSettings.byId(id));
            return new Clip(intent.getFloatArrayExtra("floats"), intent.getIntArrayExtra("ints"), settings);
        }

        static Clip of(SharedEdits edits) {
            return new Clip(edits.floats(), edits.ints(), edits.settings());
        }

        /** {@code step} with the copied settings in place of its own. */
        public EditStep applyTo(EditStep step) {
            return EditSettings.apply(step, floats, ints, settings);
        }

        /** "Exposure  +30, Contrast  +10". */
        public String describe() {
            StringBuilder out = new StringBuilder();
            for (EditSettings.Setting s : settings) {
                if (out.length() > 0) out.append(", ");
                out.append(s.label(floats));
            }
            return out.toString();
        }
    }

    private EditClipboard() {
    }

    public static void copy(Context context, EditStep from, List<EditSettings.Setting> chosen) {
        StringBuilder ids = new StringBuilder(), floats = new StringBuilder(), ints = new StringBuilder();
        for (EditSettings.Setting s : chosen) ids.append(s.id).append(' ');
        for (float f : from.floats) floats.append(f).append(' ');
        for (int i : from.ints) ints.append(i).append(' ');
        prefs(context).edit().putString("settings", ids.toString().trim())
                .putString("floats", floats.toString().trim())
                .putString("ints", ints.toString().trim()).apply();
    }

    /** What was copied, or null. */
    public static Clip get(Context context) {
        SharedPreferences p = prefs(context);
        try {
            List<EditSettings.Setting> settings = new ArrayList<>();
            for (String id : p.getString("settings", "").split(" ")) {
                EditSettings.Setting s = EditSettings.byId(id);
                if (s != null) settings.add(s);
            }
            if (settings.isEmpty()) return null;
            String[] f = p.getString("floats", "").split(" ");
            String[] n = p.getString("ints", "").split(" ");
            EditStep fresh = PhotoHistory.untouched("");
            if (f.length != fresh.floats.length || n.length != fresh.ints.length) return null;
            float[] floats = new float[f.length];
            for (int i = 0; i < f.length; i++) floats[i] = Float.parseFloat(f[i]);
            int[] ints = new int[n.length];
            for (int i = 0; i < n.length; i++) ints[i] = Integer.parseInt(n[i]);
            return new Clip(floats, ints, settings);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
