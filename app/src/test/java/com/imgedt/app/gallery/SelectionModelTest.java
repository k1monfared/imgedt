package com.imgedt.app.gallery;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SelectionModelTest {

    @Test
    public void numbersFollowPickOrder() {
        SelectionModel s = new SelectionModel();
        s.toggle("c");
        s.toggle("a");
        s.toggle("b");
        assertEquals(1, s.numberOf("c"));
        assertEquals(2, s.numberOf("a"));
        assertEquals(3, s.numberOf("b"));
        assertEquals(Arrays.asList("c", "a", "b"), s.keys());
    }

    @Test
    public void unpickClosesTheGap() {
        SelectionModel s = new SelectionModel();
        s.toggle("a");
        s.toggle("b");
        s.toggle("c");
        s.toggle("b");
        assertFalse(s.isSelected("b"));
        assertEquals(0, s.numberOf("b"));
        assertEquals(2, s.numberOf("c"));
        assertEquals(2, s.size());
    }

    @Test
    public void limitStopsExtraPicksButAllowsUnpick() {
        SelectionModel s = new SelectionModel(2);
        assertTrue(s.toggle("a"));
        assertTrue(s.toggle("b"));
        assertFalse(s.toggle("c"));
        assertFalse(s.isSelected("c"));
        assertTrue(s.toggle("a"));
        assertTrue(s.toggle("c"));
        assertEquals(Arrays.asList("b", "c"), s.keys());
    }

    @Test
    public void setAllKeepsOrderAndLimit() {
        SelectionModel s = new SelectionModel(2);
        s.setAll(Arrays.asList("x", "y", "z"));
        assertEquals(Arrays.asList("x", "y"), s.keys());
    }

    @Test
    public void retainOnlyDropsMissingPhotos() {
        SelectionModel s = new SelectionModel();
        s.setAll(Arrays.asList("a", "b", "c"));
        s.retainOnly(Arrays.asList("c", "a"));
        assertEquals(Arrays.asList("a", "c"), s.keys());
        assertEquals(2, s.numberOf("c"));
    }

    @Test
    public void clearEmptiesSelection() {
        SelectionModel s = new SelectionModel();
        s.toggle("a");
        s.clear();
        assertTrue(s.isEmpty());
    }
}
