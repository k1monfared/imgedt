package com.imgedt.editor.history;

import com.imgedt.editor.filter.FilterParams;

import java.util.ArrayList;
import java.util.List;

/**
 * The settings changed while editing several photos together. Each photo keeps its
 * own values for everything that wasn't touched.
 */
public final class SharedEdits {

    private final float[] floats;
    private final int[] ints;
    private final List<EditSettings.Setting> chosen = new ArrayList<>();

    public SharedEdits() {
        FilterParams fresh = new FilterParams();
        floats = fresh.floatState();
        ints = fresh.intState();
    }

    /**
     * Notes what was changed while a photo was on screen.
     *
     * @param own the photo as it was
     * @param now the settings showing on it
     */
    public void take(EditStep own, EditStep now) {
        for (EditSettings.Setting s : EditSettings.list()) {
            if (chosen.contains(s) && EditSettings.same(s, now.floats, now.ints, floats, ints)) continue;
            chosen.remove(s);
            if (EditSettings.same(s, now.floats, now.ints, own.floats, own.ints)) continue;
            chosen.add(s);
            EditSettings.copy(s, now.floats, now.ints, floats, ints);
        }
    }

    /** A photo's step with the shared settings on it. */
    public EditStep applyTo(EditStep own) {
        return EditSettings.apply(own, floats, ints, chosen);
    }

    public boolean isEmpty() {
        return chosen.isEmpty();
    }

    public float[] floats() {
        return floats.clone();
    }

    public int[] ints() {
        return ints.clone();
    }

    public List<EditSettings.Setting> settings() {
        return new ArrayList<>(chosen);
    }
}
