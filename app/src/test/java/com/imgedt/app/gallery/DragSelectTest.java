package com.imgedt.app.gallery;

import com.imgedt.editor.SelectionModel;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;

public class DragSelectTest {

    private final SelectionModel model = new SelectionModel();

    @Test
    public void draggingPicksEverythingPassed() {
        model.toggle("a");
        DragSelect drag = new DragSelect(model, true);
        drag.cover(Arrays.asList("a", "b", "c"));
        assertEquals(Arrays.asList("a", "b", "c"), model.keys());
    }

    @Test
    public void draggingBackLetsGoOfWhatItPicked() {
        model.toggle("a");
        DragSelect drag = new DragSelect(model, true);
        drag.cover(Arrays.asList("a", "b", "c"));
        drag.cover(Arrays.asList("a", "b"));
        assertEquals(Arrays.asList("a", "b"), model.keys());
    }

    @Test
    public void draggingBackKeepsWhatWasPickedBefore() {
        model.toggle("c");
        model.toggle("a");
        DragSelect drag = new DragSelect(model, true);
        drag.cover(Arrays.asList("a", "b", "c"));
        drag.cover(Arrays.asList("a"));
        assertEquals(Arrays.asList("c", "a"), model.keys());
    }

    @Test
    public void draggingFromAnUnpickUnpicks() {
        model.setAll(Arrays.asList("b", "c"));
        DragSelect drag = new DragSelect(model, false);
        drag.cover(Arrays.asList("a", "b", "c"));
        assertEquals(0, model.size());
        drag.cover(Arrays.asList("a"));
        assertEquals(2, model.size());
    }
}
