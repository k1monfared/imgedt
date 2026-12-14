package com.imgedt.editor;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;

public class CopyNameTest {

    private static String next(String name, String... taken) {
        Set<String> set = new HashSet<>(Arrays.asList(taken));
        return CopyName.next(name, "jpg", set::contains);
    }

    @Test
    public void addsACounter() {
        assertEquals("beach-e1.jpg", next("beach.jpg"));
    }

    @Test
    public void countsUpUntilTheNameIsFree() {
        assertEquals("beach-e3.jpg", next("beach.jpg", "beach-e1.jpg", "beach-e2.jpg"));
    }

    @Test
    public void aCopyOfACopyKeepsOneCounter() {
        assertEquals("beach-e2.jpg", next("beach-e1.jpg", "beach-e1.jpg"));
    }

    @Test
    public void usesTheExtensionOfWhatIsWritten() {
        assertEquals("IMG.1-e1.jpg", next("IMG.1.heic"));
    }
}
