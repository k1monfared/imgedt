package com.imgedt.editor.history;

import com.imgedt.editor.paint.DrawOp;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Writes drawings as separate objects, so they stay editable after the app closes. */
public final class DrawOpCodec {

    private static final int STROKE = 1;
    private static final int SHAPE = 2;
    private static final int TEXT = 3;
    private static final int STICKER = 4;

    private DrawOpCodec() {
    }

    /** No drawings encode to an empty array. */
    public static byte[] encode(List<DrawOp> ops) {
        if (ops == null || ops.isEmpty()) return new byte[0];
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeInt(ops.size());
            for (DrawOp op : ops) write(out, op);
            out.flush();
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e); // memory streams don't fail
        }
    }

    public static List<DrawOp> decode(byte[] data) {
        List<DrawOp> ops = new ArrayList<>();
        if (data == null || data.length == 0) return ops;
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
            int n = EditStep.bounded(in.readInt(), 100000);
            for (int i = 0; i < n; i++) ops.add(read(in));
        } catch (IOException e) {
            ops.clear();
        }
        return ops;
    }

    /**
     * The drawing steps that lead from {@code before} to {@code after}: one per object
     * when objects were only added, otherwise just the end result.
     */
    public static List<byte[]> encodedPrefixes(List<DrawOp> before, List<DrawOp> after) {
        List<byte[]> out = new ArrayList<>();
        int n = before.size();
        if (after.size() > n && Arrays.equals(encode(before), encode(after.subList(0, n)))) {
            for (int i = n + 1; i <= after.size(); i++) out.add(encode(after.subList(0, i)));
        } else {
            out.add(encode(after));
        }
        return out;
    }

    private static void write(DataOutputStream out, DrawOp op) throws IOException {
        if (op instanceof DrawOp.Stroke) {
            DrawOp.Stroke s = (DrawOp.Stroke) op;
            out.writeByte(STROKE);
            out.writeInt(s.brush);
            out.writeInt(s.color);
            out.writeFloat(s.width);
            out.writeInt(s.pointCount());
            for (int i = 0; i < s.pointCount(); i++) {
                out.writeFloat(s.x(i));
                out.writeFloat(s.y(i));
            }
        } else if (op instanceof DrawOp.Shape) {
            DrawOp.Shape s = (DrawOp.Shape) op;
            out.writeByte(SHAPE);
            out.writeInt(s.type);
            out.writeInt(s.color);
            out.writeFloat(s.width);
            out.writeBoolean(s.filled);
            out.writeFloat(s.x0);
            out.writeFloat(s.y0);
            out.writeFloat(s.x1);
            out.writeFloat(s.y1);
        } else {
            DrawOp.Entity e = (DrawOp.Entity) op;
            out.writeByte(op instanceof DrawOp.Text ? TEXT : STICKER);
            out.writeInt(e.color);
            out.writeFloat(e.cx);
            out.writeFloat(e.cy);
            out.writeFloat(e.size);
            out.writeFloat(e.rotation);
            out.writeBoolean(e.mirrored);
            if (op instanceof DrawOp.Text) {
                DrawOp.Text t = (DrawOp.Text) op;
                out.writeUTF(t.text);
                out.writeInt(t.style);
                out.writeInt(t.font);
                out.writeInt(t.align);
            } else {
                out.writeUTF(((DrawOp.Sticker) op).emoji);
            }
        }
    }

    private static DrawOp read(DataInputStream in) throws IOException {
        int kind = in.readByte();
        if (kind == STROKE) {
            DrawOp.Stroke s = new DrawOp.Stroke(in.readInt(), in.readInt(), in.readFloat());
            int n = EditStep.bounded(in.readInt(), 1000000);
            for (int i = 0; i < n; i++) s.add(in.readFloat(), in.readFloat());
            return s;
        }
        if (kind == SHAPE) {
            DrawOp.Shape s = new DrawOp.Shape(in.readInt(), in.readInt(), in.readFloat(),
                    in.readBoolean(), in.readFloat(), in.readFloat());
            s.x1 = in.readFloat();
            s.y1 = in.readFloat();
            return s;
        }
        if (kind != TEXT && kind != STICKER) throw new IOException("Unknown drawing");
        DrawOp.Entity e = kind == TEXT ? new DrawOp.Text() : new DrawOp.Sticker();
        e.color = in.readInt();
        e.cx = in.readFloat();
        e.cy = in.readFloat();
        e.size = in.readFloat();
        e.rotation = in.readFloat();
        e.mirrored = in.readBoolean();
        if (kind == TEXT) {
            DrawOp.Text t = (DrawOp.Text) e;
            t.text = in.readUTF();
            t.style = in.readInt();
            t.font = in.readInt();
            t.align = in.readInt();
        } else {
            ((DrawOp.Sticker) e).emoji = in.readUTF();
        }
        return e;
    }
}
