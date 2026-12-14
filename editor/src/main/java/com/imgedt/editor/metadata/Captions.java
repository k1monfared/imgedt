package com.imgedt.editor.metadata;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

/**
 * A photo's caption as the file itself holds it: XMP {@code dc:description}, which
 * other gallery apps read, in a JPEG or PNG. The picture data is never re-encoded.
 */
public final class Captions {

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final byte[] JPEG_XMP = "http://ns.adobe.com/xap/1.0/\0".getBytes(UTF8);
    private static final byte[] PNG_XMP = "XML:com.adobe.xmp\0\0\0\0\0".getBytes(UTF8);
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
    private static final Pattern DESCRIPTION = Pattern.compile(
            "<dc:description\\b[^>]*?(/>|>(.*?)</dc:description>)", Pattern.DOTALL);
    private static final Pattern ITEM = Pattern.compile("<rdf:li\\b[^>]*>(.*?)</rdf:li>", Pattern.DOTALL);
    private static final Pattern ENTITY = Pattern.compile("&(#x?[0-9a-fA-F]+|[a-z]+);");

    private Captions() {
    }

    /** The caption in the file, or null when it has none. */
    public static String read(byte[] file) {
        String xmp = xmpOf(file);
        if (xmp == null) return null;
        Matcher d = DESCRIPTION.matcher(xmp);
        if (!d.find() || d.group(2) == null) return null;
        Matcher li = ITEM.matcher(d.group(2));
        String text = unescape(li.find() ? li.group(1) : d.group(2)).trim();
        return text.isEmpty() ? null : text;
    }

    /**
     * The file with this caption, or without one when it is empty. Null when the
     * format can't hold one or the file can't be followed: it is then left alone.
     */
    public static byte[] with(byte[] file, String caption) {
        try {
            if (isJpeg(file)) return jpegWith(file, caption);
            if (isPng(file)) return pngWith(file, caption);
        } catch (IOException | RuntimeException e) {
            return null;
        }
        return null;
    }

    /** Puts the caption into the file, if its format can hold one. */
    public static void apply(File file, String caption) throws IOException {
        byte[] bytes = new byte[(int) file.length()];
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
            in.readFully(bytes);
        }
        byte[] changed = with(bytes, caption);
        if (changed == null || changed == bytes) return;
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(changed);
        }
    }

    private static boolean isJpeg(byte[] f) {
        return f.length > 3 && f[0] == (byte) 0xFF && f[1] == (byte) 0xD8;
    }

    private static boolean isPng(byte[] f) {
        return f.length > 8 && startsWith(f, 0, PNG_SIGNATURE);
    }

    private static boolean startsWith(byte[] data, int at, byte[] prefix) {
        if (at + prefix.length > data.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (data[at + i] != prefix[i]) return false;
        }
        return true;
    }

    private static String xmpOf(byte[] file) {
        try {
            if (isJpeg(file)) {
                int at = 2;
                while (at + 4 <= file.length && file[at] == (byte) 0xFF && file[at + 1] != (byte) 0xDA) {
                    int end = at + 2 + length16(file, at + 2);
                    if (file[at + 1] == (byte) 0xE1 && startsWith(file, at + 4, JPEG_XMP)) {
                        int from = at + 4 + JPEG_XMP.length;
                        return new String(file, from, end - from, UTF8);
                    }
                    at = end;
                }
            } else if (isPng(file)) {
                int at = 8;
                while (at + 12 <= file.length) {
                    int n = length32(file, at);
                    if (isPngXmp(file, at)) {
                        int from = at + 8 + PNG_XMP.length;
                        return new String(file, from, at + 8 + n - from, UTF8);
                    }
                    at += 12 + n;
                }
            }
        } catch (RuntimeException e) {
            return null;
        }
        return null;
    }

    private static boolean isPngXmp(byte[] file, int at) {
        return file[at + 4] == 'i' && file[at + 5] == 'T' && file[at + 6] == 'X' && file[at + 7] == 't'
                && startsWith(file, at + 8, PNG_XMP);
    }

    private static int length16(byte[] f, int at) {
        int n = (f[at] & 0xFF) << 8 | (f[at + 1] & 0xFF);
        if (n < 2 || at + n > f.length) throw new IllegalArgumentException("Damaged");
        return n;
    }

    private static int length32(byte[] f, int at) {
        int n = (f[at] & 0xFF) << 24 | (f[at + 1] & 0xFF) << 16 | (f[at + 2] & 0xFF) << 8 | (f[at + 3] & 0xFF);
        if (n < 0 || n > f.length - at - 12) throw new IllegalArgumentException("Damaged");
        return n;
    }

    private static byte[] jpegWith(byte[] file, String caption) throws IOException {
        // Where the XMP segment is, or where a new one goes: after JFIF and Exif.
        int start = -1, end = -1, insert = 2;
        boolean leading = true;
        int at = 2;
        while (true) {
            if (at + 4 > file.length || file[at] != (byte) 0xFF) return null;
            int marker = file[at + 1] & 0xFF;
            if (marker == 0xDA) break;
            int next = at + 2 + length16(file, at + 2);
            boolean xmp = marker == 0xE1 && startsWith(file, at + 4, JPEG_XMP);
            if (xmp && start < 0) {
                start = at;
                end = next;
            }
            leading = leading && (marker == 0xE0 || marker == 0xE1);
            if (leading) insert = next;
            at = next;
        }
        String old = start < 0 ? null
                : new String(file, start + 4 + JPEG_XMP.length, end - start - 4 - JPEG_XMP.length, UTF8);
        if (old == null && caption.isEmpty()) return file;
        byte[] xmp = merged(old, caption).getBytes(UTF8);
        int size = xmp.length + JPEG_XMP.length + 2;
        if (size > 0xFFFF) return null;
        ByteArrayOutputStream out = new ByteArrayOutputStream(file.length + size);
        int cut = start < 0 ? insert : start;
        out.write(file, 0, cut);
        out.write(0xFF);
        out.write(0xE1);
        out.write(size >> 8);
        out.write(size & 0xFF);
        out.write(JPEG_XMP);
        out.write(xmp);
        int rest = start < 0 ? cut : end;
        out.write(file, rest, file.length - rest);
        return out.toByteArray();
    }

    private static byte[] pngWith(byte[] file, String caption) throws IOException {
        int start = -1, end = -1, idat = -1;
        for (int at = 8; at + 12 <= file.length; ) {
            int n = length32(file, at);
            if (start < 0 && isPngXmp(file, at)) {
                start = at;
                end = at + 12 + n;
            }
            if (idat < 0 && file[at + 4] == 'I' && file[at + 5] == 'D') idat = at;
            at += 12 + n;
        }
        if (idat < 0) return null;
        String old = start < 0 ? null : new String(file, start + 8 + PNG_XMP.length,
                end - 4 - start - 8 - PNG_XMP.length, UTF8);
        if (old == null && caption.isEmpty()) return file;
        byte[] xmp = merged(old, caption).getBytes(UTF8);
        byte[] body = Arrays.copyOf("iTXt".getBytes(UTF8), 4 + PNG_XMP.length + xmp.length);
        System.arraycopy(PNG_XMP, 0, body, 4, PNG_XMP.length);
        System.arraycopy(xmp, 0, body, 4 + PNG_XMP.length, xmp.length);
        CRC32 crc = new CRC32();
        crc.update(body);
        ByteArrayOutputStream out = new ByteArrayOutputStream(file.length + body.length + 8);
        int cut = start < 0 ? idat : start;
        out.write(file, 0, cut);
        writeInt(out, body.length - 4);
        out.write(body);
        writeInt(out, (int) crc.getValue());
        int rest = start < 0 ? cut : end;
        out.write(file, rest, file.length - rest);
        return out.toByteArray();
    }

    private static void writeInt(ByteArrayOutputStream out, int v) {
        out.write(v >>> 24);
        out.write(v >>> 16);
        out.write(v >>> 8);
        out.write(v);
    }

    /** {@code old} with its description replaced, keeping everything else in it. */
    private static String merged(String old, String caption) {
        String description = caption.isEmpty() ? "" : "<dc:description><rdf:Alt>"
                + "<rdf:li xml:lang=\"x-default\">" + escape(caption) + "</rdf:li></rdf:Alt></dc:description>";
        String block = caption.isEmpty() ? "" : "<rdf:Description rdf:about=\"\" "
                + "xmlns:dc=\"http://purl.org/dc/elements/1.1/\">" + description + "</rdf:Description>";
        if (old != null) {
            Matcher d = DESCRIPTION.matcher(old);
            if (d.find()) return old.substring(0, d.start()) + description + old.substring(d.end());
            int close = old.lastIndexOf("</rdf:RDF>");
            if (close >= 0) return old.substring(0, close) + block + old.substring(close);
        }
        return "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">"
                + "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">"
                + block + "</rdf:RDF></x:xmpmeta>";
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String unescape(String s) {
        Matcher m = ENTITY.matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String name = m.group(1);
            String value;
            if (name.startsWith("#x")) value = new String(Character.toChars(Integer.parseInt(name.substring(2), 16)));
            else if (name.startsWith("#")) value = new String(Character.toChars(Integer.parseInt(name.substring(1))));
            else if (name.equals("amp")) value = "&";
            else if (name.equals("lt")) value = "<";
            else if (name.equals("gt")) value = ">";
            else if (name.equals("quot")) value = "\"";
            else if (name.equals("apos")) value = "'";
            else value = m.group();
            m.appendReplacement(out, Matcher.quoteReplacement(value));
        }
        m.appendTail(out);
        return out.toString();
    }
}
