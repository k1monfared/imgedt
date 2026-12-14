package com.imgedt.editor.history;

import com.imgedt.editor.filter.CurveChannel;
import com.imgedt.editor.filter.FilterParams;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The settings that can be copied from one photo to another: the sliders, tints, blur
 * and curves. Each names the places it takes in {@code FilterParams.floatState()} and
 * {@code intState()}. Crop and drawings belong to one photo and aren't among them.
 */
public final class EditSettings {

    public static final class Setting {
        public final String id;
        public final String name;
        private final int[] floats;
        private final int[] ints;
        /** Sliders show their value. */
        private final boolean valued;

        private Setting(String id, String name, int[] floats, int[] ints, boolean valued) {
            this.id = id;
            this.name = name;
            this.floats = floats;
            this.ints = ints;
            this.valued = valued;
        }

        /** The name, with the value for a slider: "Exposure  +30". */
        public String label(float[] state) {
            if (!valued) return name;
            int v = Math.round(state[floats[0]]);
            return name + "  " + (v > 0 ? "+" : "") + v;
        }
    }

    private static final int[] NONE = new int[0];
    /** In the order the Adjust panel shows them. */
    private static final List<Setting> ALL = all();

    private EditSettings() {
    }

    private static Setting slider(String name, int index) {
        return new Setting(name.toLowerCase(java.util.Locale.ROOT), name, new int[]{index}, NONE, true);
    }

    private static List<Setting> all() {
        int[] curves = new int[4 * CurveChannel.POINT_COUNT];
        for (int i = 0; i < curves.length; i++) curves[i] = 18 + i;
        return Arrays.asList(
                slider("Enhance", 0), slider("Exposure", 1), slider("Contrast", 2),
                slider("Saturation", 3), slider("Warmth", 4), slider("Fade", 10),
                slider("Highlights", 5), slider("Shadows", 6), slider("Vignette", 7),
                slider("Grain", 8), slider("Sharpen", 9),
                new Setting("shadow-tint", "Tint shadows", new int[]{11}, new int[]{0}, false),
                new Setting("highlight-tint", "Tint highlights", new int[]{12}, new int[]{1}, false),
                new Setting("blur", "Blur", new int[]{13, 14, 15, 16, 17}, new int[]{2}, false),
                new Setting("curves", "Curves", curves, NONE, false));
    }

    static List<Setting> list() {
        return ALL;
    }

    static boolean same(Setting s, float[] f, int[] n, float[] f2, int[] n2) {
        for (int i : s.floats) if (f[i] != f2[i]) return false;
        for (int i : s.ints) if (n[i] != n2[i]) return false;
        return true;
    }

    static void copy(Setting s, float[] f, int[] n, float[] toF, int[] toN) {
        for (int i : s.floats) toF[i] = f[i];
        for (int i : s.ints) toN[i] = n[i];
    }

    public static Setting byId(String id) {
        for (Setting s : ALL) {
            if (s.id.equals(id)) return s;
        }
        return null;
    }

    /** The settings of a step that differ from an untouched photo. */
    public static List<Setting> changed(EditStep step) {
        FilterParams fresh = new FilterParams();
        float[] floats = fresh.floatState();
        int[] ints = fresh.intState();
        List<Setting> out = new ArrayList<>();
        for (Setting s : ALL) {
            // A tint or blur is on or off by its whole number: its fine settings alone mean nothing.
            boolean differs = false;
            if (s.ints.length > 0) {
                for (int i : s.ints) differs |= step.ints[i] != ints[i];
            } else {
                for (int i : s.floats) differs |= step.floats[i] != floats[i];
            }
            if (differs) out.add(s);
        }
        return out;
    }

    /** {@code target} with the chosen settings taken from the source's state. */
    public static EditStep apply(EditStep target, float[] floats, int[] ints, List<Setting> chosen) {
        float[] f = target.floats.clone();
        int[] n = target.ints.clone();
        for (Setting s : chosen) {
            for (int i : s.floats) f[i] = floats[i];
            for (int i : s.ints) n[i] = ints[i];
        }
        return new EditStep(f, n, target.base, target.drawingBase, target.ops, target.caption);
    }
}
