package com.imgedt.editor;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import com.imgedt.editor.filter.FilterParams;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.CRC32;

/**
 * The edit history of photos that were saved over their original.
 *
 * Before the editor first replaces a photo, the photo's bytes are copied here, in the
 * app's private storage. Each save also keeps the edit itself: the sliders, the cropped
 * photo and the drawings. So an edited photo opens again with its edit in place, still
 * adjustable, and can go back to the original at any time.
 *
 * A fingerprint of what the editor wrote is kept too. If the photo changed since (another
 * app edited it), the history no longer describes it and is not used.
 *
 * Layout, one folder per photo, named after a hash of the photo's URI:
 * original (the bytes as they were), state (sliders), base.jpg (only if cropped),
 * overlay.png (only if drawn on) and written (length and CRC-32 of the saved photo).
 */
public final class PhotoHistory {

    private static final String ORIGINAL = "original";
    private static final String STATE = "state";
    private static final String BASE = "base.jpg";
    private static final String OVERLAY = "overlay.png";
    private static final String WRITTEN = "written";
    private static final int STATE_VERSION = 1;

    private PhotoHistory() {
    }

    /** What a saved edit looked like, read back from the history. */
    public static final class State {
        public float[] floats;
        public int[] ints;
        /** The cropped photo, or null if it wasn't cropped. */
        public Bitmap base;
        /** The drawings, flat, or null if there are none. */
        public Bitmap overlay;
    }

    static File root(Context context) {
        return new File(context.getFilesDir(), "history");
    }

    /** The folder name for a photo: a short hash of its URI. */
    public static String keyFor(Uri uri) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] d = md.digest(uri.toString().getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) sb.append(String.format("%02x", d[i] & 0xFF));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(uri.toString().hashCode());
        }
    }

    static File dir(Context context, Uri uri) {
        return new File(root(context), keyFor(uri));
    }

    /** True if the photo was saved over by the editor and its original is kept. */
    public static boolean has(Context context, Uri uri) {
        File d = dir(context, uri);
        return new File(d, ORIGINAL).isFile() && new File(d, WRITTEN).isFile();
    }

    /** Keys ({@link #keyFor}) of every photo with a history, for marking them in a grid. */
    public static Set<String> keys(Context context) {
        Set<String> out = new HashSet<>();
        File[] dirs = root(context).listFiles();
        if (dirs == null) return out;
        for (File d : dirs) {
            if (new File(d, ORIGINAL).isFile() && new File(d, WRITTEN).isFile()) out.add(d.getName());
        }
        return out;
    }

    /** The kept original as a file URI, or null if there is none. */
    public static Uri originalUri(Context context, Uri uri) {
        File f = new File(dir(context, uri), ORIGINAL);
        return f.isFile() ? Uri.fromFile(f) : null;
    }

    static File originalFile(Context context, Uri uri) {
        return new File(dir(context, uri), ORIGINAL);
    }

    /**
     * Copies the photo's current bytes as its original, unless one is already kept.
     * Returns true if it copied (this is the photo's first save over its original).
     */
    static synchronized boolean keepOriginal(Context context, Uri uri) throws IOException {
        File d = dir(context, uri);
        File original = new File(d, ORIGINAL);
        if (original.isFile()) return false;
        if (!d.exists() && !d.mkdirs()) throw new IOException("Could not create " + d);
        File tmp = new File(d, ORIGINAL + ".tmp");
        try (InputStream in = context.getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(tmp)) {
            if (in == null) throw new IOException("Could not read " + uri);
            copy(in, out);
        }
        if (!tmp.renameTo(original)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new IOException("Could not keep the original");
        }
        return true;
    }

    /** Keeps the edit: sliders always, the cropped photo and the drawings when there are any. */
    static synchronized void writeState(Context context, Uri uri, FilterParams params,
                                        Bitmap croppedBase, Bitmap overlay) throws IOException {
        File d = dir(context, uri);
        if (!d.exists() && !d.mkdirs()) throw new IOException("Could not create " + d);
        File tmp = new File(d, STATE + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(tmp))) {
            float[] f = params.floatState();
            int[] i = params.intState();
            out.writeInt(STATE_VERSION);
            out.writeInt(f.length);
            for (float v : f) out.writeFloat(v);
            out.writeInt(i.length);
            for (int v : i) out.writeInt(v);
        }
        rename(tmp, new File(d, STATE));
        writeLayer(new File(d, BASE), croppedBase);
        writeLayer(new File(d, OVERLAY), overlay);
    }

    /** Remembers what was written over the photo, to tell later whether it changed since. */
    static synchronized void recordWritten(Context context, Uri uri, long[] fingerprint) throws IOException {
        File d = dir(context, uri);
        File tmp = new File(d, WRITTEN + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(tmp))) {
            out.writeLong(fingerprint[0]);
            out.writeLong(fingerprint[1]);
        }
        rename(tmp, new File(d, WRITTEN));
    }

    /** True if the photo is still exactly what the editor last wrote over it. */
    static synchronized boolean matches(Context context, Uri uri, long[] current) {
        if (current == null) return false;
        File f = new File(dir(context, uri), WRITTEN);
        if (!f.isFile()) return false;
        try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
            return in.readLong() == current[0] && in.readLong() == current[1];
        } catch (IOException e) {
            return false;
        }
    }

    /** Reads the kept edit, or null if it can't be read. */
    static State readState(Context context, Uri uri) {
        File d = dir(context, uri);
        State s = new State();
        try (DataInputStream in = new DataInputStream(new FileInputStream(new File(d, STATE)))) {
            if (in.readInt() != STATE_VERSION) return null;
            int nf = in.readInt();
            if (nf < 0 || nf > 4096) return null;
            s.floats = new float[nf];
            for (int k = 0; k < nf; k++) s.floats[k] = in.readFloat();
            int ni = in.readInt();
            if (ni < 0 || ni > 4096) return null;
            s.ints = new int[ni];
            for (int k = 0; k < ni; k++) s.ints[k] = in.readInt();
        } catch (IOException e) {
            return null;
        }
        s.base = readBitmap(new File(d, BASE));
        s.overlay = readBitmap(new File(d, OVERLAY));
        if (s.overlay != null && !s.overlay.isMutable()) {
            Bitmap copy = s.overlay.copy(Bitmap.Config.ARGB_8888, true);
            s.overlay.recycle();
            s.overlay = copy;
        }
        return s;
    }

    /** Deletes the photo's history, original included. */
    public static synchronized void forget(Context context, Uri uri) {
        File d = dir(context, uri);
        File[] files = d.listFiles();
        if (files != null) {
            for (File f : files) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        //noinspection ResultOfMethodCallIgnored
        d.delete();
    }

    /** Length and CRC-32 of a photo's bytes, or null if it can't be read. */
    static long[] fingerprint(ContentResolver resolver, Uri uri) {
        try (InputStream in = resolver.openInputStream(uri)) {
            return in == null ? null : fingerprint(in);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static long[] fingerprint(File file) {
        try (InputStream in = new FileInputStream(file)) {
            return fingerprint(in);
        } catch (IOException e) {
            return null;
        }
    }

    static long[] fingerprint(InputStream in) throws IOException {
        CRC32 crc = new CRC32();
        byte[] buf = new byte[64 * 1024];
        long length = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            crc.update(buf, 0, n);
            length += n;
        }
        return new long[]{length, crc.getValue()};
    }

    static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }

    private static Bitmap readBitmap(File f) {
        if (!f.isFile()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inMutable = true;
        try {
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    private static void writeLayer(File target, Bitmap layer) throws IOException {
        if (layer == null) {
            //noinspection ResultOfMethodCallIgnored
            target.delete();
            return;
        }
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        boolean png = target.getName().endsWith(".png");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            if (!layer.compress(png ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG,
                    png ? 100 : 98, out)) {
                throw new IOException("Could not write " + target.getName());
            }
        }
        rename(tmp, target);
    }

    private static void rename(File tmp, File target) throws IOException {
        if (!tmp.renameTo(target)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new IOException("Could not write " + target.getName());
        }
    }
}
