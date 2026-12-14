package com.imgedt.editor;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.imgedt.editor.filter.FilterParams;
import com.imgedt.editor.history.EditHistory;
import com.imgedt.editor.history.EditStep;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

@RunWith(AndroidJUnit4.class)
public class BackupTest {

    private Context ctx;
    private final List<Uri> made = new ArrayList<>();
    private Uri photo;
    private byte[] unedited;

    @Before
    public void setUp() throws Exception {
        org.junit.Assume.assumeTrue(Build.VERSION.SDK_INT >= 29);
        ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        for (Uri u : PhotoHistory.all(ctx)) PhotoHistory.forget(ctx, u);
        // A colour of its own, so no other photo on the device has the same bytes.
        Bitmap b = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFF000000 | new Random().nextInt(0xFFFFFF));
        b.setPixel(new Random().nextInt(64), new Random().nextInt(48), 0xFFFFFFFF);
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 92, jpeg);
        unedited = jpeg.toByteArray();
        photo = add(unedited);

        EditHistory h = new EditHistory(PhotoHistory.untouched(""));
        FilterParams p = new FilterParams();
        p.exposureValue = 40;
        h.push(new EditStep(p.floatState(), p.intState(), null, null, new byte[0], "backed up"));
        PhotoHistory.begin(ctx, photo, false);
        PhotoHistory.store(ctx, photo, h);
        SaveQueue.save(ctx, photo);
        CountDownLatch written = new CountDownLatch(1);
        SaveQueue.afterWrites(written::countDown);
        assertTrue(written.await(30, TimeUnit.SECONDS));
    }

    @After
    public void tearDown() {
        for (Uri u : made) {
            PhotoHistory.forget(ctx, u);
            ctx.getContentResolver().delete(u, null, null);
        }
    }

    private void remove(Uri u) {
        ctx.getContentResolver().delete(u, null, null);
        made.remove(u);
    }

    private Uri add(byte[] bytes) throws Exception {
        ContentResolver resolver = ctx.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, "imgedt_backup_" + System.nanoTime() + ".jpg");
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ImgEdtTest");
        Uri u = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        assertNotNull(u);
        made.add(u);
        try (OutputStream os = resolver.openOutputStream(u)) {
            os.write(bytes);
        }
        return u;
    }

    private byte[] export(boolean originals) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertEquals(1, Backup.export(ctx, out, originals));
        return out.toByteArray();
    }

    private static List<String> names(byte[] zip) throws Exception {
        List<String> out = new ArrayList<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = in.getNextEntry()) != null) out.add(e.getName());
        }
        return out;
    }

    private Backup.Result restore(byte[] zip) throws Exception {
        return Backup.restore(ctx, new ByteArrayInputStream(zip));
    }

    @Test
    public void onlyTheLargeBackupHoldsOriginals() throws Exception {
        assertFalse(names(export(false)).contains("0/original"));
        assertTrue(names(export(true)).contains("0/original"));
    }

    @Test
    public void withOriginalsUndoComesBack() throws Exception {
        byte[] zip = export(true);
        byte[] edited = PhotoHistoryTest.read(photo);
        PhotoHistory.forget(ctx, photo); // as after uninstalling

        Backup.Result r = restore(zip);

        assertEquals(1, r.restored);
        EditHistory h = PhotoHistory.load(ctx, photo);
        assertNotNull(h);
        assertEquals("backed up", h.current().caption);
        assertTrue(h.canUndo());
        assertArrayEquals(unedited, PhotoHistoryTest.read(PhotoHistory.sourceFor(ctx, photo)));
        assertArrayEquals("restoring changes no photo", edited, PhotoHistoryTest.read(photo));
        assertFalse(PhotoHistory.isPending(ctx, photo));
    }

    @Test
    public void theSmallBackupRedoesEditsOnTheUneditedPhoto() throws Exception {
        byte[] zip = export(false);
        // Another phone: the photo arrives under another address, never edited.
        PhotoHistory.forget(ctx, photo);
        remove(photo);
        Uri copy = add(unedited);
        long listed = -1;
        try (android.database.Cursor c = ctx.getContentResolver().query(copy,
                new String[]{MediaStore.Images.Media.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) listed = c.getLong(0);
        }

        Backup.Result r = restore(zip);

        assertEquals("kept " + r.kept + ", captions " + r.captionsOnly + ", missing " + r.missing
                + ", listed size " + listed + " of " + unedited.length, 1, r.restored);
        EditHistory h = PhotoHistory.load(ctx, copy);
        assertNotNull(h);
        assertFalse(h.canUndo());
        assertTrue(h.canRedo());
        assertEquals("backed up", h.redo().caption);
        assertArrayEquals(unedited, PhotoHistoryTest.read(copy));
    }

    @Test
    public void theSmallBackupCannotUndoAnAlreadyEditedPhoto() throws Exception {
        byte[] zip = export(false);
        PhotoHistory.forget(ctx, photo);

        Backup.Result r = restore(zip);

        assertEquals(0, r.restored);
        assertEquals(1, r.captionsOnly);
        assertEquals("backed up", PhotoHistory.caption(ctx, photo));
        EditHistory h = PhotoHistory.load(ctx, photo);
        assertTrue(h == null || !h.canUndo());
    }

    @Test
    public void aHistoryAlreadyThereIsLeftAlone() throws Exception {
        Backup.Result r = restore(export(true));
        assertEquals(1, r.kept);
        assertEquals(0, r.restored);
    }

    @Test
    public void aPhotoListedWithAnOldLengthIsStillFound() {
        org.junit.Assume.assumeTrue(Build.VERSION.SDK_INT < 30);
        long[] now = PhotoHistory.fingerprint(ctx, photo);
        java.util.Map<Long, List<Uri>> listed = new java.util.HashMap<>();
        listed.put(now[0] - 300, new ArrayList<>(java.util.Collections.singletonList(photo)));
        assertEquals(photo, Backup.find(ctx, now, new Backup.Photos(listed), new java.util.HashMap<>()));
    }

    @Test
    public void aPhotoThatIsNotThereIsCounted() throws Exception {
        byte[] zip = export(true);
        PhotoHistory.forget(ctx, photo);
        remove(photo);
        assertEquals(1, restore(zip).missing);
    }

    @Test(expected = java.io.IOException.class)
    public void anotherZipIsRefused() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("../../shared_prefs/evil.xml"));
            zip.write(1);
        }
        try {
            restore(out.toByteArray());
        } finally {
            assertFalse(new File(ctx.getFilesDir().getParentFile(), "shared_prefs/evil.xml").exists());
        }
    }
}
