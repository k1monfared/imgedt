package com.imgedt.editor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import com.imgedt.editor.filter.FilterParams;
import com.imgedt.editor.history.EditHistory;
import com.imgedt.editor.history.EditStep;
import com.imgedt.editor.metadata.Captions;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.CRC32;

/**
 * Where each photo's edit history lives, in the app's private storage.
 *
 * One folder per photo, named after a hash of its URI: {@code steps} (the history),
 * {@code meta} (what was last written into the photo), {@code original} (the bytes as
 * they were, kept before the first write) and the layer files the steps point to.
 */
public final class PhotoHistory {

    private static final String STEPS = "steps";
    private static final String META = "meta";
    private static final String ORIGINAL = "original";
    /** Present when the photo file differs from its original. */
    private static final String EDITED = "edited";
    /** Present when the current step is not yet in the photo file. */
    private static final String PENDING = "pending";

    private PhotoHistory() {
    }

    /** What is in the photo file. */
    public static final class Meta {
        public Uri uri;
        /** Length and CRC-32 of the file as last seen. */
        public long[] written;
        /** The step whose pixels the file holds. */
        public EditStep saved;
        /** True while the file is being replaced, so a half-written file isn't taken for someone else's. */
        public boolean writing;
        /** Never write over this photo: edits go into a copy. */
        public boolean copyOnly;
    }

    /** The step every history starts from: the photo untouched. */
    public static EditStep untouched(String caption) {
        FilterParams p = new FilterParams();
        return new EditStep(p.floatState(), p.intState(), null, null, new byte[0], caption);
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

    /**
     * The photo's history, or null when it has none. A history that no longer describes
     * the file, because another app changed the photo, is dropped.
     */
    public static synchronized EditHistory load(Context context, Uri uri) {
        File d = dir(context, uri);
        if (!new File(d, STEPS).isFile() && new File(d, "state").isFile()) migrate(context, uri);
        File original = new File(d, ORIGINAL);
        if (original.isFile() && !readable(original)) {
            // Without its original the steps can't be replayed, and writing that file
            // back would destroy the photo. Start again from the photo as it is now.
            forgetOriginal(context, uri);
            return null;
        }
        Meta meta = meta(context, uri);
        if (meta == null) return null;
        if (!meta.writing) {
            long[] now = fingerprint(context, uri);
            if (now != null && (now[0] != meta.written[0] || now[1] != meta.written[1])) {
                forget(context, uri);
                return null;
            }
        }
        try (DataInputStream in = new DataInputStream(new FileInputStream(new File(d, STEPS)))) {
            return EditHistory.read(in);
        } catch (IOException e) {
            if (!original.isFile()) return null;
            // The steps are lost but not the original: keep what the photo shows now.
            EditHistory rebuilt = new EditHistory(untouched(meta.saved.caption));
            rebuilt.push(meta.saved);
            return rebuilt;
        }
    }

    /** Starts the folder for a photo that is about to be edited. */
    public static synchronized void begin(Context context, Uri uri, boolean copyOnly) throws IOException {
        if (meta(context, uri) != null) return;
        Meta m = new Meta();
        m.uri = uri;
        m.written = fingerprint(context, uri);
        if (m.written == null) throw new IOException("Could not read " + uri);
        m.saved = untouched(fileCaption(context, uri));
        m.copyOnly = copyOnly;
        writeMeta(context, m);
    }

    /** Stores the steps, and notes whether the file is now behind them. */
    public static synchronized void store(Context context, Uri uri, EditHistory history) throws IOException {
        File d = folder(context, uri);
        File tmp = new File(d, STEPS + ".tmp");
        try (FileOutputStream file = new FileOutputStream(tmp);
             DataOutputStream out = new DataOutputStream(file)) {
            history.write(out);
            sync(file);
        }
        rename(tmp, new File(d, STEPS));
        Meta m = meta(context, uri);
        mark(new File(d, PENDING), m == null || !history.current().equals(m.saved));
        sweep(d, history);
    }

    /** Removes layer files no step uses any more. */
    private static void sweep(File d, EditHistory history) {
        Set<String> used = history.layers();
        File[] files = d.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.getName().startsWith("layer-") && !used.contains(f.getName())) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    static synchronized Meta meta(Context context, Uri uri) {
        File f = new File(dir(context, uri), META);
        if (!f.isFile()) return null;
        try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
            Meta m = new Meta();
            m.uri = Uri.parse(in.readUTF());
            m.written = new long[]{in.readLong(), in.readLong()};
            m.writing = in.readBoolean();
            m.copyOnly = in.readBoolean();
            byte[] step = new byte[in.readInt()];
            in.readFully(step);
            m.saved = EditHistory.read(new DataInputStream(new java.io.ByteArrayInputStream(step))).current();
            return m;
        } catch (IOException e) {
            return null;
        }
    }

    static synchronized void writeMeta(Context context, Meta m) throws IOException {
        File d = folder(context, m.uri);
        java.io.ByteArrayOutputStream step = new java.io.ByteArrayOutputStream();
        new EditHistory(m.saved).write(new DataOutputStream(step));
        File tmp = new File(d, META + ".tmp");
        try (FileOutputStream file = new FileOutputStream(tmp);
             DataOutputStream out = new DataOutputStream(file)) {
            out.writeUTF(m.uri.toString());
            out.writeLong(m.written[0]);
            out.writeLong(m.written[1]);
            out.writeBoolean(m.writing);
            out.writeBoolean(m.copyOnly);
            out.writeInt(step.size());
            step.writeTo(out);
            sync(file);
        }
        rename(tmp, new File(d, META));
    }

    /** Records that the file now holds {@code saved}. */
    static synchronized void wrote(Context context, Meta m, EditStep saved, long[] fingerprint) throws IOException {
        m.saved = saved;
        m.written = fingerprint;
        m.writing = false;
        writeMeta(context, m);
        File d = dir(context, m.uri);
        mark(new File(d, EDITED), !saved.samePixels(untouched("")));
        EditHistory now = null;
        try (DataInputStream in = new DataInputStream(new FileInputStream(new File(d, STEPS)))) {
            now = EditHistory.read(in);
        } catch (IOException ignored) {
        }
        mark(new File(d, PENDING), now != null && !now.current().equals(saved));
    }

    /** True when the current step still has to be written into the photo. */
    public static synchronized boolean isPending(Context context, Uri uri) {
        return new File(dir(context, uri), PENDING).isFile();
    }

    /** Photos whose file is behind their history. */
    public static synchronized List<Uri> pending(Context context) {
        List<Uri> out = new ArrayList<>();
        File[] dirs = root(context).listFiles();
        if (dirs == null) return out;
        for (File d : dirs) {
            if (!new File(d, PENDING).isFile()) continue;
            Uri uri = uriIn(d);
            if (uri != null) out.add(uri);
        }
        return out;
    }

    /** Every photo with a history. */
    public static synchronized List<Uri> all(Context context) {
        List<Uri> out = new ArrayList<>();
        File[] dirs = root(context).listFiles();
        if (dirs == null) return out;
        for (File d : dirs) {
            Uri uri = uriIn(d);
            if (uri != null) out.add(uri);
        }
        return out;
    }

    private static Uri uriIn(File d) {
        try (DataInputStream in = new DataInputStream(new FileInputStream(new File(d, META)))) {
            return Uri.parse(in.readUTF());
        } catch (IOException e) {
            return null;
        }
    }

    /** True if the photo was edited and its history is kept. */
    public static boolean has(Context context, Uri uri) {
        return new File(dir(context, uri), EDITED).isFile();
    }

    /** Keys ({@link #keyFor}) of every edited photo, for marking them in a grid. */
    public static Set<String> keys(Context context) {
        Set<String> out = new HashSet<>();
        File[] dirs = root(context).listFiles();
        if (dirs == null) return out;
        for (File d : dirs) {
            if (new File(d, EDITED).isFile()) out.add(d.getName());
        }
        return out;
    }

    /** The caption kept for a photo, or an empty string. */
    public static synchronized String caption(Context context, Uri uri) {
        try (DataInputStream in = new DataInputStream(new FileInputStream(new File(dir(context, uri), STEPS)))) {
            return EditHistory.read(in).current().caption;
        } catch (IOException e) {
            return fileCaption(context, uri);
        }
    }

    /** How much of a file is read to find its caption, which sits near the start. */
    private static final int CAPTION_SEARCH = 512 * 1024;

    /** The caption the photo file itself holds, or an empty string. */
    public static String fileCaption(Context context, Uri uri) {
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) return "";
            byte[] head = new byte[CAPTION_SEARCH];
            int length = 0, n;
            while (length < head.length && (n = in.read(head, length, head.length - length)) > 0) length += n;
            String caption = Captions.read(java.util.Arrays.copyOf(head, length));
            return caption == null ? "" : caption;
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    // ------------------------------------------------------------ layers

    /** A new layer file name. PNG keeps transparency, JPEG is for photos. */
    public static String newLayerName(boolean png) {
        return "layer-" + Long.toHexString(System.nanoTime()) + (png ? ".png" : ".jpg");
    }

    public static void writeLayer(Context context, Uri uri, String name, Bitmap layer) throws IOException {
        File d = folder(context, uri);
        File tmp = new File(d, name + ".tmp");
        boolean png = name.endsWith(".png");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            if (!layer.compress(png ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG,
                    png ? 100 : 98, out)) {
                throw new IOException("Could not write " + name);
            }
            sync(out);
        }
        rename(tmp, new File(d, name));
    }

    public static Bitmap readLayer(Context context, Uri uri, String name) {
        File f = new File(dir(context, uri), name);
        if (!f.isFile()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inMutable = true;
        try {
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    // ---------------------------------------------------------- original

    /** Where the untouched pixels are: the kept original once there is one, else the photo. */
    public static Uri sourceFor(Context context, Uri uri) {
        File f = originalFile(context, uri);
        return f.isFile() ? Uri.fromFile(f) : uri;
    }

    static File originalFile(Context context, Uri uri) {
        return new File(dir(context, uri), ORIGINAL);
    }

    /** Copies {@code from}'s bytes as the original of {@code uri}, unless one is already kept. */
    static synchronized void keepOriginal(Context context, Uri uri, Uri from) throws IOException {
        File d = folder(context, uri);
        File original = new File(d, ORIGINAL);
        if (original.isFile() && readable(original)) return;
        File tmp = new File(d, ORIGINAL + ".tmp");
        try (InputStream in = context.getContentResolver().openInputStream(ImageUtils.unredacted(context, from));
             FileOutputStream out = new FileOutputStream(tmp)) {
            if (in == null) throw new IOException("Could not read " + from);
            copy(in, out);
            sync(out);
        }
        if (tmp.length() == 0) throw new IOException("Could not read " + from);
        rename(tmp, original);
    }

    /** Rewrites one file into another. */
    interface Rewrite {
        void apply(File in, File out) throws IOException;
    }

    /**
     * After a photo's metadata was removed or replaced: does the same to the kept
     * original, so going back doesn't bring it back, and drops the captions.
     *
     * @param written the fingerprint of the photo as it is now
     */
    static synchronized void cleaned(Context context, Uri uri, long[] written, Rewrite rewrite)
            throws IOException {
        Meta m = meta(context, uri);
        if (m == null) return;
        File d = dir(context, uri);
        File original = new File(d, ORIGINAL);
        if (original.isFile()) {
            File tmp = new File(d, ORIGINAL + ".tmp");
            rewrite.apply(original, tmp);
            rename(tmp, original);
        }
        EditHistory h = null;
        try (DataInputStream in = new DataInputStream(new FileInputStream(new File(d, STEPS)))) {
            h = EditHistory.read(in);
        } catch (IOException ignored) {
        }
        m.saved = m.saved.withCaption("");
        m.written = written;
        m.writing = false;
        writeMeta(context, m);
        if (h != null) store(context, uri, h.withoutCaptions());
    }

    /**
     * Gives a photo a history read from a backup: {@code from} holds its layer files
     * and, if the backup has it, the original.
     *
     * @param written the fingerprint of the photo as it is now
     * @param saved   the step whose pixels it holds
     */
    static synchronized void install(Context context, Uri uri, long[] written, EditStep saved,
                                     boolean copyOnly, EditHistory history, File from) throws IOException {
        File d = folder(context, uri);
        File[] files = from.listFiles();
        if (files != null) {
            for (File f : files) {
                if (!f.getName().equals(ORIGINAL) && !f.getName().startsWith("layer-")) continue;
                try (InputStream in = new FileInputStream(f);
                     FileOutputStream out = new FileOutputStream(new File(d, f.getName()))) {
                    copy(in, out);
                    sync(out);
                }
            }
        }
        Meta m = new Meta();
        m.uri = uri;
        m.written = written;
        m.saved = saved;
        m.copyOnly = copyOnly;
        writeMeta(context, m);
        store(context, uri, history);
        mark(new File(d, EDITED), !saved.samePixels(untouched("")));
    }

    /** Hands a history over to another photo, such as the copy its edits went into. */
    static synchronized void move(Context context, Uri from, Uri to) throws IOException {
        com.imgedt.editor.ocr.OcrStore.move(context, from, to);
        File source = dir(context, from);
        Meta m = meta(context, from);
        forget(context, to);
        if (!source.renameTo(dir(context, to)) || m == null) throw new IOException("Could not move the history");
        m.uri = to;
        m.copyOnly = false;
        writeMeta(context, m);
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

    /**
     * Drops the original and every earlier step, keeping the photo as it looks now.
     * The caption stays.
     */
    public static synchronized void forgetOriginal(Context context, Uri uri) {
        String caption = caption(context, uri);
        Meta m = meta(context, uri);
        boolean copyOnly = m != null && m.copyOnly;
        forget(context, uri);
        if (caption.isEmpty()) return;
        try {
            begin(context, uri, copyOnly);
            store(context, uri, new EditHistory(untouched(caption)));
        } catch (IOException ignored) {
            // Only the caption is lost.
        }
    }

    /** Histories kept by version 0.3.0 test builds: one edit on top of the original. */
    private static void migrate(Context context, Uri uri) {
        File d = dir(context, uri);
        File written = new File(d, "written");
        File state = new File(d, "state");
        if (!written.isFile()) return;
        try (DataInputStream w = new DataInputStream(new FileInputStream(written));
             DataInputStream in = new DataInputStream(new FileInputStream(state))) {
            Meta m = new Meta();
            m.uri = uri;
            m.written = new long[]{w.readLong(), w.readLong()};
            in.readInt(); // version
            float[] floats = new float[in.readInt()];
            for (int k = 0; k < floats.length; k++) floats[k] = in.readFloat();
            int[] ints = new int[in.readInt()];
            for (int k = 0; k < ints.length; k++) ints[k] = in.readInt();
            String base = adopt(d, "base.jpg", ".jpg");
            String drawing = adopt(d, "overlay.png", ".png");
            EditStep edit = new EditStep(floats, ints, base, drawing, new byte[0], "");
            EditHistory h = new EditHistory(untouched(""));
            h.push(edit);
            m.saved = edit;
            writeMeta(context, m);
            store(context, uri, h);
            mark(new File(d, EDITED), true);
            //noinspection ResultOfMethodCallIgnored
            state.delete();
        } catch (IOException | RuntimeException ignored) {
            // The photo keeps its saved look; only the old edit can't be reopened.
        }
    }

    private static String adopt(File d, String old, String ext) {
        File f = new File(d, old);
        String name = "layer-" + Long.toHexString(System.nanoTime()) + ext;
        return f.isFile() && f.renameTo(new File(d, name)) ? name : null;
    }

    // ------------------------------------------------------------- files

    /** Length and CRC-32 of a photo's bytes, or null if it can't be read. */
    static long[] fingerprint(Context context, Uri uri) {
        try (InputStream in = context.getContentResolver().openInputStream(ImageUtils.unredacted(context, uri))) {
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

    /** Makes sure the bytes are on storage, not only on their way there. */
    static void sync(OutputStream out) throws IOException {
        out.flush();
        if (out instanceof FileOutputStream) ((FileOutputStream) out).getFD().sync();
    }

    /** False for a file that was left empty or damaged, as after a sudden power loss. */
    private static boolean readable(File image) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(image.getAbsolutePath(), bounds);
        return bounds.outWidth > 0 && bounds.outHeight > 0;
    }

    static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }

    private static File folder(Context context, Uri uri) throws IOException {
        File d = dir(context, uri);
        if (!d.isDirectory() && !d.mkdirs()) throw new IOException("Could not create " + d);
        return d;
    }

    private static void mark(File f, boolean on) throws IOException {
        if (!on) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        } else if (!f.isFile() && !f.createNewFile()) {
            throw new IOException("Could not write " + f);
        }
    }

    private static void rename(File tmp, File target) throws IOException {
        if (!tmp.renameTo(target)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new IOException("Could not write " + target.getName());
        }
    }
}
