package com.imgedt.editor;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Ordered multi-select: photos are numbered 1, 2, 3... in the order they were
 * picked, and the numbers close up when one is unpicked, as in the original.
 */
public final class SelectionModel {
    /** Enough for a whole album. Android's delete request takes up to 2000. */
    public static final int DEFAULT_MAX = 1000;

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

    /** Picks all of these, or none of them when they don't fit. */
    public boolean addAll(List<String> more) {
        LinkedHashSet<String> next = new LinkedHashSet<>(keys);
        next.addAll(more);
        if (next.size() > max) return false;
        keys.addAll(more);
        return true;
    }

    public void removeAll(List<String> gone) {
        keys.removeAll(new java.util.HashSet<>(gone));
    }

    public boolean containsAll(List<String> wanted) {
        return keys.containsAll(wanted);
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

    /** Puts a new key where an old one was, keeping its number. */
    public void replace(String from, String to) {
        List<String> all = keys();
        int i = all.indexOf(from);
        if (i < 0) return;
        all.set(i, to);
        keys.clear();
        keys.addAll(all);
    }

    /** Moves a picked photo to another place in the order. */
    public void move(String key, int index) {
        List<String> all = keys();
        if (!all.remove(key)) return;
        all.add(Math.max(0, Math.min(all.size(), index)), key);
        keys.clear();
        keys.addAll(all);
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
