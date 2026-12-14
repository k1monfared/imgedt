package com.imgedt.editor;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;

import com.imgedt.editor.history.EditHistory;
import com.imgedt.editor.history.EditStep;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * The edit history and captions as one file the person keeps, with or without the
 * stored originals.
 *
 * A photo's address changes from one phone to the next, so each entry is matched by
 * the photo's exact bytes: either as it was before editing or as it was last saved.
 * A history is only put back where it can be replayed, which takes the unedited
 * photo: without the original in the backup, an already edited photo gets its
 * caption and nothing else, or each edit would be applied to it a second time.
 */
public final class Backup {

    private static final String HEADER = "imgedt-backup";
    private static final int VERSION = 1;
    private static final Pattern NAME = Pattern.compile(
            "(\\d{1,7})/(entry|steps|original|layer-[0-9a-f]{1,16}\\.(?:png|jpg))");

    /** What a restore did, counted in backup entries. */
    public static final class Result {
        public int restored;
        public int captionsOnly;
        public int kept;
        public int missing;
    }

    private Backup() {
    }

    /** Writes the backup and returns how many photos are in it. Call off the main thread. */
    public static int export(Context context, OutputStream to, boolean originals) throws IOException {
        int count = 0;
        try (ZipOutputStream zip = new ZipOutputStream(to)) {
            zip.setLevel(Deflater.BEST_SPEED);
            zip.putNextEntry(new ZipEntry(HEADER));
            zip.write(VERSION);
            for (Uri uri : PhotoHistory.all(context)) {
                PhotoHistory.Meta meta = PhotoHistory.meta(context, uri);
                File dir = PhotoHistory.dir(context, uri);
                File steps = new File(dir, "steps");
                if (meta == null || meta.writing || !steps.isFile()) continue;
                EditHistory history;
                try (DataInputStream in = new DataInputStream(new FileInputStream(steps))) {
                    history = EditHistory.read(in);
                }
                if (history.size() == 1 && history.current().caption.isEmpty()) continue;
                File original = PhotoHistory.originalFile(context, uri);
                long[] unedited = original.isFile() ? PhotoHistory.fingerprint(original) : meta.written;
                if (unedited == null) continue;
                String at = count + "/";

                zip.putNextEntry(new ZipEntry(at + "entry"));
                DataOutputStream out = new DataOutputStream(zip);
                out.writeLong(unedited[0]);
                out.writeLong(unedited[1]);
                out.writeLong(meta.written[0]);
                out.writeLong(meta.written[1]);
                out.writeBoolean(meta.copyOnly);
                new EditHistory(meta.saved).write(out);
                out.flush();

                add(zip, at + "steps", steps);
                for (String layer : history.layers()) add(zip, at + layer, new File(dir, layer));
                if (originals && original.isFile()) add(zip, at + "original", original);
                count++;
            }
        }
        return count;
    }

    private static void add(ZipOutputStream zip, String name, File file) throws IOException {
        if (!file.isFile()) return;
        zip.putNextEntry(new ZipEntry(name));
        try (InputStream in = new FileInputStream(file)) {
            PhotoHistory.copy(in, zip);
        }
    }

    private static final class Entry {
        File dir;
        long[] unedited, written;
        boolean copyOnly;
        EditStep saved;
        EditHistory history;
    }

    /**
     * Puts back what the backup holds for the photos on this device. No photo is
     * changed. Call off the main thread.
     */
    public static Result restore(Context context, InputStream from) throws IOException {
        File work = new File(context.getCacheDir(), "restore");
        delete(work);
        try {
            List<Entry> entries = unpack(from, work);
            Photos photos = new Photos(photosBySize(context));
            Map<Uri, long[]> seen = new HashMap<>();
            Result result = new Result();
            for (Entry e : entries) restore(context, e, photos, seen, result);
            return result;
        } finally {
            delete(work);
        }
    }

    private static List<Entry> unpack(InputStream from, File work) throws IOException {
        int count = 0;
        try (ZipInputStream zip = new ZipInputStream(from)) {
            ZipEntry first = zip.getNextEntry();
            if (first == null || !HEADER.equals(first.getName()) || zip.read() != VERSION) {
                throw new IOException("Not an ImgEdt backup");
            }
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                // Only these names: nothing in the file can reach outside the work folder.
                Matcher m = NAME.matcher(e.getName());
                if (!m.matches()) continue;
                File dir = new File(work, m.group(1));
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Could not unpack");
                try (OutputStream out = new FileOutputStream(new File(dir, m.group(2)))) {
                    PhotoHistory.copy(zip, out);
                }
                count = Math.max(count, Integer.parseInt(m.group(1)) + 1);
            }
        }
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Entry e = new Entry();
            e.dir = new File(work, String.valueOf(i));
            try (DataInputStream in = new DataInputStream(new FileInputStream(new File(e.dir, "entry")));
                 DataInputStream steps = new DataInputStream(new FileInputStream(new File(e.dir, "steps")))) {
                e.unedited = new long[]{in.readLong(), in.readLong()};
                e.written = new long[]{in.readLong(), in.readLong()};
                e.copyOnly = in.readBoolean();
                e.saved = EditHistory.read(in).current();
                e.history = EditHistory.read(steps);
                entries.add(e);
            } catch (IOException damaged) {
                // The other entries are still good.
            }
        }
        return entries;
    }

    /** The photos on this device by their length in bytes. */
    static final class Photos {
        Map<Long, List<Uri>> bySize;
        /** True once every length was read from its file. */
        private boolean measured;

        Photos(Map<Long, List<Uri>> bySize) {
            this.bySize = bySize;
        }
    }

    private static Map<Long, List<Uri>> photosBySize(Context context) {
        Map<Long, List<Uri>> out = new HashMap<>();
        try (Cursor c = context.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Images.Media._ID, MediaStore.Images.Media.SIZE},
                null, null, null)) {
            while (c != null && c.moveToNext()) {
                Uri uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0));
                // A file just written can still be listed as empty: ask the file itself.
                long size = c.getLong(1) > 0 ? c.getLong(1) : length(context, uri);
                add(out, size, uri);
            }
        }
        return out;
    }

    private static long length(Context context, Uri uri) {
        try (ParcelFileDescriptor file = context.getContentResolver().openFileDescriptor(uri, "r")) {
            return file == null ? 0 : file.getStatSize();
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }

    /**
     * A photo whose bytes have this length and CRC, reading only those of that length.
     * Before Android 11 the listed length can stay as it was before the photo was
     * written over, so when nothing matches, every length is read from its file once.
     */
    static Uri find(Context context, long[] wanted, Photos photos, Map<Uri, long[]> seen) {
        Uri found = match(context, wanted, photos.bySize, seen);
        if (found != null || photos.measured || Build.VERSION.SDK_INT >= 30) return found;
        photos.measured = true;
        Map<Long, List<Uri>> real = new HashMap<>();
        for (Map.Entry<Long, List<Uri>> listed : photos.bySize.entrySet()) {
            for (Uri uri : listed.getValue()) {
                long size = length(context, uri);
                add(real, size > 0 ? size : listed.getKey(), uri);
            }
        }
        photos.bySize = real;
        return match(context, wanted, real, seen);
    }

    private static void add(Map<Long, List<Uri>> bySize, long size, Uri uri) {
        List<Uri> same = bySize.get(size);
        if (same == null) bySize.put(size, same = new ArrayList<>());
        same.add(uri);
    }

    private static Uri match(Context context, long[] wanted, Map<Long, List<Uri>> bySize,
                             Map<Uri, long[]> seen) {
        List<Uri> same = bySize.get(wanted[0]);
        if (same == null) return null;
        for (Uri uri : same) {
            long[] is = seen.get(uri);
            if (is == null) {
                is = PhotoHistory.fingerprint(context, uri);
                if (is == null) continue;
                seen.put(uri, is);
            }
            if (is[0] == wanted[0] && is[1] == wanted[1]) return uri;
        }
        return null;
    }

    private static void restore(Context context, Entry e, Photos photos,
                                Map<Uri, long[]> seen, Result result) throws IOException {
        boolean hasOriginal = new File(e.dir, "original").isFile();
        Uri uri = find(context, e.written, photos, seen);
        boolean unedited = e.written[0] == e.unedited[0] && e.written[1] == e.unedited[1];
        if (uri == null && !unedited) {
            uri = find(context, e.unedited, photos, seen);
            unedited = uri != null;
        }
        if (uri == null) {
            result.missing++;
        } else if (PhotoHistory.meta(context, uri) != null) {
            result.kept++;
        } else if (unedited) {
            // Back to the first step: the photo stays as it is, and redo brings the edits.
            e.history.toFirst();
            PhotoHistory.install(context, uri, e.unedited, e.history.current(), e.copyOnly, e.history, e.dir);
            result.restored++;
        } else if (hasOriginal) {
            PhotoHistory.install(context, uri, e.written, e.saved, e.copyOnly, e.history, e.dir);
            result.restored++;
        } else {
            String caption = e.saved.caption;
            if (!caption.isEmpty() && PhotoHistory.fileCaption(context, uri).isEmpty()) {
                PhotoHistory.begin(context, uri, e.copyOnly);
                PhotoHistory.store(context, uri, new EditHistory(PhotoHistory.untouched(caption)));
                PhotoHistory.wrote(context, PhotoHistory.meta(context, uri),
                        PhotoHistory.untouched(caption), e.written);
            }
            result.captionsOnly++;
        }
    }

    private static void delete(File f) {
        File[] inside = f.listFiles();
        if (inside != null) {
            for (File child : inside) delete(child);
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
