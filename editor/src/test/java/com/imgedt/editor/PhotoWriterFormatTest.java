package com.imgedt.editor;

import android.graphics.Bitmap;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** A photo saved over its original keeps its file type, or isn't written over at all. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PhotoWriterFormatTest {

    @Test
    public void jpegPngAndWebpKeepTheirType() {
        assertEquals(Bitmap.CompressFormat.JPEG, PhotoWriter.formatFor("image/jpeg"));
        assertEquals(Bitmap.CompressFormat.JPEG, PhotoWriter.formatFor("image/JPEG"));
        assertEquals(Bitmap.CompressFormat.JPEG, PhotoWriter.formatFor("image/jpg"));
        assertEquals(Bitmap.CompressFormat.PNG, PhotoWriter.formatFor("image/png"));
        assertEquals(Bitmap.CompressFormat.WEBP, PhotoWriter.formatFor("image/webp"));
    }

    @Test
    public void otherTypesAreNotWrittenOver() {
        assertNull(PhotoWriter.formatFor(null));
        assertNull(PhotoWriter.formatFor("image/heic"));
        assertNull(PhotoWriter.formatFor("image/heif"));
        assertNull(PhotoWriter.formatFor("image/gif"));
        assertNull(PhotoWriter.formatFor("application/octet-stream"));
    }
}
