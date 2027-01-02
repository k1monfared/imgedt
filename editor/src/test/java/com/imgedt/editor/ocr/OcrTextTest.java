package com.imgedt.editor.ocr;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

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

    @Test
    public void lettersAmongDigitsBecomeDigits() {
        assertEquals("Order 2027-0045, call 604 555 0199",
                OcrText.fixConfusions("Order 2O27-OO45, call 6O4 555 Ol99"));
        assertEquals("Total 10.50", OcrText.fixConfusions("Total l0.5O"));
    }

    @Test
    public void zerosAmongLettersBecomeLetters() {
        assertEquals("GOOD food", OcrText.fixConfusions("G00D f0od"));
    }

    @Test
    public void wordsThatMixOnPurposeStay() {
        assertEquals("B0A3 10am OK I a", OcrText.fixConfusions("B0A3 10am OK I a"));
    }

    @Test
    public void specksAreNotText() {
        assertTrue(OcrText.looksLikeText("5"));
        assertTrue(!OcrText.looksLikeText("~ |"));
        assertTrue(!OcrText.looksLikeText(",.;"));
    }
}
