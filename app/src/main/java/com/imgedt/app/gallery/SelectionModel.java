package com.imgedt.app.gallery;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Ordered multi-select: photos are numbered 1, 2, 3... in the order they were
 * picked, and the numbers close up when one is unpicked, as in the original.
 */
public final class SelectionModel {
    public static final int DEFAULT_MAX = 100;

    private final LinkedHashSet<String> keys = new LinkedHashSet<>();
    private final int max;

    public SelectionModel() {
        this(DEFAULT_MAX);
    }

    public SelectionModel(int max) {
        this.max = Math.max(1, max);
    }

    /** Picks or unpicks a photo. Returns false when the limit stops a pick. */
    public boolean toggle(String key) {
        if (keys.remove(key)) return true;
        if (keys.size() >= max) return false;
        keys.add(key);
        return true;
    }

    public boolean isSelected(String key) {
        return keys.contains(key);
    }

    /** 1-based position in the pick order, or 0 when not picked. */
    public int numberOf(String key) {
        int i = 1;
        for (String k : keys) {
            if (k.equals(key)) return i;
            i++;
        }
        return 0;
    }

    public int size() {
        return keys.size();
    }

    public boolean isEmpty() {
        return keys.isEmpty();
    }

    public int max() {
        return max;
    }

    public void clear() {
        keys.clear();
    }

    /** Keys in pick order. */
    public List<String> keys() {
        return new ArrayList<>(keys);
    }

    /** Restores a saved selection, keeping the order and the limit. */
    public void setAll(List<String> saved) {
        keys.clear();
        if (saved == null) return;
        for (String k : saved) {
            if (keys.size() >= max) break;
            keys.add(k);
        }
    }

    /** Drops keys that are no longer in the gallery, e.g. photos deleted meanwhile. */
    public void retainOnly(java.util.Collection<String> present) {
        keys.retainAll(present);
    }
}
