package com.imgedt.app.gallery;

import com.imgedt.editor.SelectionModel;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * One finger's run across the grid, picking or unpicking every photo from where it
 * started to where it is. Dragging back puts the ones it leaves as they were.
 */
public final class DragSelect {

    private final SelectionModel model;
    private final boolean picking;
    private final Set<String> changed = new LinkedHashSet<>();

    public DragSelect(SelectionModel model, boolean picking) {
        this.model = model;
        this.picking = picking;
    }

    /** @param range the photos now between the start and the finger */
    public void cover(List<String> range) {
        Set<String> inside = new LinkedHashSet<>(range);
        for (String key : new LinkedHashSet<>(changed)) {
            if (inside.contains(key)) continue;
            if (model.isSelected(key) == picking) model.toggle(key);
            changed.remove(key);
        }
        for (String key : inside) {
            if (model.isSelected(key) == picking) continue;
            if (model.toggle(key)) changed.add(key);
        }
    }
}
