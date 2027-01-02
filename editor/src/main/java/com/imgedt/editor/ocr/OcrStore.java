package com.imgedt.editor.ocr;

import android.content.Context;
import android.net.Uri;

import com.imgedt.editor.PhotoHistory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The texts read from each photo, kept in the app so they stay with the photo: one file
 * per photo in {@code files/texts}, named like the photo's history. Moving a photo to an
 * album keeps it, and a history handed to a copy takes its texts along.
 */
public final class OcrStore {

    private static final int VERSION = 1;

    /** One reading: its text, and the box it came from (null for the whole photo). */
    public static final class Reading {
        public long id;
        public long time;
        public String text;
        /** In the pixels of a picture {@link #photoW} by {@link #photoH}. */
        public TextBox box;
        public int photoW, photoH;

        public Reading(long id, long time, String text, TextBox box, int photoW, int photoH) {
            this.id = id;
            this.time = time;
            this.text = text;
            this.box = box;
            this.photoW = photoW;
            this.photoH = photoH;
        }

        /** The box's corners on a picture of the photo {@code w} pixels wide, or null. */
        public float[] quadFor(int w) {
            if (box == null || photoW <= 0) return null;
            float s = (float) w / photoW;
            float[] c = box.corners();
            for (int i = 0; i < c.length; i++) c[i] *= s;
            return c;
        }
    }

    private OcrStore() {
    }

    static File file(Context context, Uri uri) {
        return new File(new File(context.getFilesDir(), "texts"), PhotoHistory.keyFor(uri) + ".bin");
    }

    public static synchronized List<Reading> load(Context context, Uri uri) {
        File f = file(context, uri);
        if (!f.isFile()) return new ArrayList<>();
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) all.write(buf, 0, n);
            return decode(all.toByteArray());
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    public static synchronized void save(Context context, Uri uri, List<Reading> readings) throws IOException {
        File f = file(context, uri);
        if (readings.isEmpty()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            return;
        }
        File dir = f.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("No room for texts");
        File part = new File(dir, f.getName() + ".part");
        try (FileOutputStream out = new FileOutputStream(part)) {
            out.write(encode(readings));
            out.getFD().sync();
        }
        if (!part.renameTo(f)) throw new IOException("Could not save the texts");
    }

    /** Adds readings after the ones kept, and returns them all. */
    public static synchronized List<Reading> add(Context context, Uri uri, List<Reading> more) throws IOException {
        List<Reading> all = load(context, uri);
        all.addAll(more);
        save(context, uri, all);
        return all;
    }

    /** Hands a photo's texts to another photo, as its history goes to a copy. */
    public static synchronized void move(Context context, Uri from, Uri to) {
        File a = file(context, from);
        if (!a.isFile()) return;
        File b = file(context, to);
        //noinspection ResultOfMethodCallIgnored
        b.delete();
        //noinspection ResultOfMethodCallIgnored
        a.renameTo(b);
    }

    public static synchronized void forget(Context context, Uri uri) {
        //noinspection ResultOfMethodCallIgnored
        file(context, uri).delete();
    }

    static byte[] encode(List<Reading> readings) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(VERSION);
        out.writeInt(readings.size());
        for (Reading r : readings) {
            out.writeLong(r.id);
            out.writeLong(r.time);
            byte[] text = (r.text == null ? "" : r.text).getBytes(StandardCharsets.UTF_8);
            out.writeInt(text.length);
            out.write(text);
            out.writeInt(r.photoW);
            out.writeInt(r.photoH);
            out.writeBoolean(r.box != null);
            if (r.box != null) {
                out.writeFloat(r.box.cx);
                out.writeFloat(r.box.cy);
                out.writeFloat(r.box.width);
                out.writeFloat(r.box.height);
                out.writeFloat(r.box.angle);
            }
        }
        out.flush();
        return bytes.toByteArray();
    }

    static List<Reading> decode(byte[] data) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
        int version = in.readInt();
        if (version != VERSION) throw new IOException("Unknown texts file");
        int n = in.readInt();
        if (n < 0 || n > 100_000) throw new IOException("Broken texts file");
        List<Reading> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            long id = in.readLong();
            long time = in.readLong();
            int len = in.readInt();
            if (len < 0 || len > data.length) throw new IOException("Broken texts file");
            byte[] text = new byte[len];
            in.readFully(text);
            int w = in.readInt(), h = in.readInt();
            TextBox box = null;
            if (in.readBoolean()) {
                box = new TextBox(in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat());
            }
            out.add(new Reading(id, time, new String(text, StandardCharsets.UTF_8), box, w, h));
        }
        return out;
    }
}
