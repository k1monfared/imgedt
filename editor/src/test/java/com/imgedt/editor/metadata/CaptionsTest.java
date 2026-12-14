package com.imgedt.editor.metadata;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.zip.CRC32;

public class CaptionsTest {

    private static final String TEXT = "Café <by> the \"sea\" & more: 海";

    private static byte[] segment(int marker, byte[] body) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xFF);
        out.write(marker);
        out.write((body.length + 2) >> 8);
        out.write((body.length + 2) & 0xFF);
        out.write(body);
        return out.toByteArray();
    }

    private static byte[] cat(byte[]... parts) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] p : parts) out.write(p);
        return out.toByteArray();
    }

    private static final byte[] SOI = {(byte) 0xFF, (byte) 0xD8};
    private static final byte[] SCAN = {(byte) 0xFF, (byte) 0xDA, 0, 2, 1, 2, 3, (byte) 0xFF, (byte) 0xD9};

    private static byte[] jpeg(byte[]... segments) throws IOException {
        return cat(SOI, cat(segments), SCAN);
    }

    private static byte[] chunk(String type, byte[] data) throws IOException {
        CRC32 crc = new CRC32();
        crc.update(type.getBytes("US-ASCII"));
        crc.update(data);
        int n = data.length, c = (int) crc.getValue();
        return cat(new byte[]{(byte) (n >> 24), (byte) (n >> 16), (byte) (n >> 8), (byte) n},
                type.getBytes("US-ASCII"), data,
                new byte[]{(byte) (c >> 24), (byte) (c >> 16), (byte) (c >> 8), (byte) c});
    }

    private static byte[] png() throws IOException {
        return cat(new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10},
                chunk("IHDR", new byte[13]), chunk("IDAT", new byte[]{1, 2}), chunk("IEND", new byte[0]));
    }

    @Test
    public void aCaptionComesBackFromAJpeg() throws IOException {
        byte[] out = Captions.with(jpeg(), TEXT);
        assertEquals(TEXT, Captions.read(out));
    }

    @Test
    public void aCaptionComesBackFromAPng() throws IOException {
        assertEquals(TEXT, Captions.read(Captions.with(png(), TEXT)));
    }

    @Test
    public void changingACaptionLeavesOneCopy() throws IOException {
        byte[] once = Captions.with(jpeg(), "first");
        byte[] twice = Captions.with(once, "second");
        assertEquals("second", Captions.read(twice));
        assertFalse(new String(twice, "UTF-8").contains("first"));
    }

    @Test
    public void anEmptyCaptionTakesItAway() throws IOException {
        byte[] out = Captions.with(Captions.with(jpeg(), "gone"), "");
        assertNull(Captions.read(out));
    }

    @Test
    public void otherXmpIsKept() throws IOException {
        String xmp = "http://ns.adobe.com/xap/1.0/\0<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">"
                + "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">"
                + "<rdf:Description rdf:about=\"\" keep=\"me\"/></rdf:RDF></x:xmpmeta>";
        byte[] out = Captions.with(jpeg(segment(0xE1, xmp.getBytes("UTF-8"))), "added");
        assertEquals("added", Captions.read(out));
        assertTrue(new String(out, "UTF-8").contains("keep=\"me\""));
    }

    @Test
    public void thePictureDataIsUntouched() throws IOException {
        byte[] exif = segment(0xE1, "Exif\0\0abc".getBytes("US-ASCII"));
        byte[] out = Captions.with(jpeg(exif), "x");
        byte[] tail = java.util.Arrays.copyOfRange(out, out.length - SCAN.length, out.length);
        assertArrayEquals(SCAN, tail);
        // Exif stays first, where readers look for it.
        assertArrayEquals(exif, java.util.Arrays.copyOfRange(out, 2, 2 + exif.length));
    }

    @Test
    public void otherFormatsAreLeftAlone() throws IOException {
        byte[] gif = "GIF89a".getBytes("US-ASCII");
        assertNull(Captions.with(gif, "x"));
        assertNull(Captions.read(gif));
    }

    @Test
    public void aDamagedFileIsLeftAlone() throws IOException {
        assertNull(Captions.with(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE1, 0x7F}, "x"));
    }
}
