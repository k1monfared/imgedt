package com.imgedt.editor;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class MoveNameTest {

    @Test
    public void aFreeNameIsKept() {
        assertEquals("a.jpg", Mover.freeName("a.jpg", n -> false));
    }

    @Test
    public void aTakenNameGetsACounter() {
        Set<String> taken = new HashSet<>(Arrays.asList("a.jpg", "a (1).jpg"));
        assertEquals("a (2).jpg", Mover.freeName("a.jpg", taken::contains));
        assertEquals("noext (1)", Mover.freeName("noext", "noext"::equals));
    }

    @Test
    public void albumNamesBecomeOneFolderName() {
        assertEquals("Trip to Japan", Mover.albumName("  Trip to Japan "));
        assertEquals("a b c", Mover.albumName("a/b\\c"));
        assertEquals("hidden", Mover.albumName("..hidden"));
        assertNull(Mover.albumName("  /. "));
        assertNull(Mover.albumName(null));
    }
}
