package com.imgedt.editor.ocr;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

public class OcrStoreTest {

    @Test
    public void readingsComeBackAsTheyWent() throws IOException {
        OcrStore.Reading box = new OcrStore.Reading(7, 1700000000000L, "Fresh bread\ndaily, 5 €",
                new TextBox(10.5f, 20, 300, 40, -14), 4096, 3072);
        OcrStore.Reading whole = new OcrStore.Reading(8, 1700000001000L, "ناهار", null, 4096, 3072);

        List<OcrStore.Reading> back = OcrStore.decode(OcrStore.encode(Arrays.asList(box, whole)));

        assertEquals(2, back.size());
        assertEquals("Fresh bread\ndaily, 5 €", back.get(0).text);
        assertEquals(7, back.get(0).id);
        assertEquals(-14, back.get(0).box.angle, 0);
        assertEquals(300, back.get(0).box.width, 0);
        assertEquals("ناهار", back.get(1).text);
        assertNull(back.get(1).box);
        assertEquals(3072, back.get(1).photoH);
    }

    @Test(expected = IOException.class)
    public void aBrokenFileIsRefused() throws IOException {
        OcrStore.decode(new byte[]{0, 0, 0, 9});
    }

    @Test
    public void aBoxScalesToASmallerPictureOfThePhoto() {
        OcrStore.Reading r = new OcrStore.Reading(1, 1, "x", TextBox.spanning(100, 100, 300, 200), 4000, 3000);
        float[] q = r.quadFor(2000);
        assertEquals(50, q[0], 0.01f);
        assertEquals(150, q[4], 0.01f);
        assertTrue(new OcrStore.Reading(1, 1, "x", null, 4000, 3000).quadFor(2000) == null);
    }
}
