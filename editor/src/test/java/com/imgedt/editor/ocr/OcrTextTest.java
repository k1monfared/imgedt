package com.imgedt.editor.ocr;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;

public class OcrTextTest {

    @Test
    public void blocksAreSeparatedByABlankLine() {
        assertEquals("Title\n\nFirst line\nsecond line",
                OcrText.join(Arrays.asList("Title\n\n", "  \n", "First line  \nsecond line\n")));
    }

    @Test
    public void tidyKeepsOneBlankLineAtMost() {
        assertEquals("a\n\nb", OcrText.tidy("\n\na \n\n\n\nb\n\n"));
        assertEquals("", OcrText.tidy(null));
        assertEquals("x  y", OcrText.tidy("x  y\r\n"));
    }

    @Test
    public void copyAllPutsEachPartOnItsOwnLine() {
        assertEquals("one\ntwo lines\n\nhere\nthree",
                OcrText.lines(Arrays.asList("one\n", "", "two lines\n\nhere", "three ")));
    }
}
