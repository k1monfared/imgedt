package com.imgedt.editor.metadata;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;

import androidx.exifinterface.media.ExifInterface;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

@RunWith(AndroidJUnit4.class)
public class MetadataListTest {

    private static String everything(File file) throws Exception {
        StringBuilder out = new StringBuilder();
        try (InputStream in = new FileInputStream(file)) {
            for (MetadataList.Group group : MetadataList.read(in)) {
                for (String[] entry : group.entries) out.append(entry[0]).append('=').append(entry[1]).append('\n');
            }
        }
        return out.toString();
    }

    @Test
    public void showsCameraPlaceAndCaptionAndTheyGoWhenErased() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File photo = new File(context.getCacheDir(), "list.jpg");
        File erased = new File(context.getCacheDir(), "list_erased.jpg");
        try (OutputStream out = new FileOutputStream(photo)) {
            Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, out);
        }
        ExifInterface exif = new ExifInterface(photo);
        exif.setAttribute(ExifInterface.TAG_MAKE, "Acme");
        exif.setLatLong(48.5, 2.25);
        exif.saveAttributes();
        Captions.apply(photo, "a red boat");

        String shown = everything(photo);
        assertTrue(shown, shown.contains("Make=Acme"));
        assertTrue(shown, shown.contains("GPS Latitude="));
        assertTrue(shown, shown.contains("a red boat"));

        PhotoMetadata.erase(photo, erased);
        String after = everything(erased);
        assertFalse(after, after.contains("Acme"));
        assertFalse(after, after.contains("GPS Latitude"));
        assertFalse(after, after.contains("a red boat"));
    }
}
