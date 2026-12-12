package com.imgedt.editor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Keeps the photo layers of an unsaved edit in the app's cache while the editor is in
 * the background, so the edit survives Android closing the app to free memory.
 *
 * Only layers that differ from the original are written: the cropped photo (JPEG) and
 * the drawings (PNG, for transparency). The sliders travel in the activity's saved state.
 * A token ties the files to one edit, so leftovers from another edit are never loaded.
 */
final class SessionStore {

    private static final String BASE = "base.jpg";
    private static final String OVERLAY = "overlay.png";
    private static final String TOKEN = "token";

    private SessionStore() {
    }

    static File dir(Context context) {
        return new File(context.getCacheDir(), "edit_session");
    }

    static synchronized void clear(Context context) {
        File[] files = dir(context).listFiles();
        if (files == null) return;
        for (File f : files) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    /** Writes the layers for the edit with this token. A null layer removes its file. */
    static synchronized void write(Context context, String token, Bitmap base, Bitmap overlay)
            throws IOException {
        File dir = dir(context);
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("Could not create " + dir);
        writeFile(new File(dir, TOKEN), null, token.getBytes("UTF-8"));
        writeLayer(new File(dir, BASE), base);
        writeLayer(new File(dir, OVERLAY), overlay);
    }

    /** True if the stored files belong to the edit with this token. */
    static synchronized boolean has(Context context, String token) {
        File f = new File(dir(context), TOKEN);
        if (!f.exists() || token == null) return false;
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[256];
            int n = in.read(buf);
            return n > 0 && token.equals(new String(buf, 0, n, "UTF-8"));
        } catch (IOException e) {
            return false;
        }
    }

    /** The stored cropped photo, or null if the photo wasn't cropped. */
    static Bitmap readBase(Context context) {
        return read(new File(dir(context), BASE));
    }

    /** The stored drawings, mutable, or null if there are none. */
    static Bitmap readOverlay(Context context) {
        Bitmap b = read(new File(dir(context), OVERLAY));
        if (b == null || b.isMutable()) return b;
        Bitmap copy = b.copy(Bitmap.Config.ARGB_8888, true);
        b.recycle();
        return copy;
    }

    private static Bitmap read(File f) {
        if (!f.exists()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inMutable = true;
        try {
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    /** The photo as JPEG and the drawings as PNG, by the file's extension. */
    private static void writeLayer(File target, Bitmap layer) throws IOException {
        if (layer == null) {
            //noinspection ResultOfMethodCallIgnored
            target.delete();
            return;
        }
        writeFile(target, layer, null);
    }

    /** Writes to a temporary file first and renames it, so a half-written file is never read. */
    private static void writeFile(File target, Bitmap bitmap, byte[] bytes) throws IOException {
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            if (bitmap != null) {
                boolean png = target.getName().endsWith(".png");
                if (!bitmap.compress(png ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG,
                        png ? 100 : 98, out)) {
                    throw new IOException("Could not write " + target.getName());
                }
            } else {
                out.write(bytes);
            }
        }
        if (!tmp.renameTo(target)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new IOException("Could not write " + target.getName());
        }
    }
}
