package com.imgedt.editor;

import static com.imgedt.editor.MetadataState.State.ERASED;
import static com.imgedt.editor.MetadataState.State.ORIGINAL;
import static com.imgedt.editor.MetadataState.State.SCRAMBLED;
import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.net.Uri;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MetadataStateTest {

    private final Context context = RuntimeEnvironment.getApplication();
    private final Uri photo = Uri.parse("content://media/external/images/media/7");

    @Test
    public void aPhotoNeverCleanedIsOriginal() {
        assertEquals(ORIGINAL, MetadataState.of(context, photo, 100));
    }

    @Test
    public void theNoteLastsWhileTheFileIsTheSize() {
        MetadataState.set(context, photo, ERASED, 100);

        assertEquals(ERASED, MetadataState.of(context, photo, 100));
        assertEquals("rewritten elsewhere", ORIGINAL, MetadataState.of(context, photo, 101));
        assertEquals("size unknown", ERASED, MetadataState.of(context, photo, 0));
    }

    @Test
    public void savingInTheAppCarriesTheNoteToTheNewSize() {
        MetadataState.set(context, photo, SCRAMBLED, 100);

        MetadataState.rewritten(context, photo, 250);

        assertEquals(SCRAMBLED, MetadataState.of(context, photo, 250));
    }

    @Test
    public void savingAnOriginalPhotoLeavesNoNote() {
        MetadataState.rewritten(context, photo, 250);

        assertEquals(ORIGINAL, MetadataState.of(context, photo, 250));
    }
}
