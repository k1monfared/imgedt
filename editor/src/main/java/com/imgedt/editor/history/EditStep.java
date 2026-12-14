package com.imgedt.editor.history;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;

/** Everything about a photo's edit at one moment. Never changed once made. */
public final class EditStep {

    /** {@code FilterParams.floatState()} and {@code intState()}. */
    public final float[] floats;
    public final int[] ints;
    /** Layer file holding the cropped photo, or null when it isn't cropped. */
    public final String base;
    /** Layer file holding drawings that went through a crop, or null. */
    public final String drawingBase;
    /** The drawings on top, as {@link DrawOpCodec} writes them. */
    public final byte[] ops;
    public final String caption;

    public EditStep(float[] floats, int[] ints, String base, String drawingBase, byte[] ops, String caption) {
        this.floats = floats.clone();
        this.ints = ints.clone();
        this.base = base;
        this.drawingBase = drawingBase;
        this.ops = ops.clone();
        this.caption = caption == null ? "" : caption;
    }

    public EditStep withCaption(String text) {
        return new EditStep(floats, ints, base, drawingBase, ops, text);
    }

    public EditStep withOps(byte[] newOps) {
        return new EditStep(floats, ints, base, drawingBase, newOps, caption);
    }

    /** True when both give the same pixels: everything but the caption matches. */
    public boolean samePixels(EditStep o) {
        return o != null && Arrays.equals(floats, o.floats) && Arrays.equals(ints, o.ints)
                && same(base, o.base) && same(drawingBase, o.drawingBase) && Arrays.equals(ops, o.ops);
    }

    private static boolean same(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof EditStep && samePixels((EditStep) o) && caption.equals(((EditStep) o).caption);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(floats) * 31 + Arrays.hashCode(ops) + caption.hashCode();
    }

    void write(DataOutputStream out) throws IOException {
        out.writeInt(floats.length);
        for (float f : floats) out.writeFloat(f);
        out.writeInt(ints.length);
        for (int i : ints) out.writeInt(i);
        out.writeUTF(base == null ? "" : base);
        out.writeUTF(drawingBase == null ? "" : drawingBase);
        out.writeInt(ops.length);
        out.write(ops);
        out.writeUTF(caption);
    }

    static EditStep read(DataInputStream in) throws IOException {
        float[] floats = new float[bounded(in.readInt(), 4096)];
        for (int i = 0; i < floats.length; i++) floats[i] = in.readFloat();
        int[] ints = new int[bounded(in.readInt(), 4096)];
        for (int i = 0; i < ints.length; i++) ints[i] = in.readInt();
        String base = in.readUTF();
        String drawingBase = in.readUTF();
        byte[] ops = new byte[bounded(in.readInt(), 64 * 1024 * 1024)];
        in.readFully(ops);
        return new EditStep(floats, ints, base.isEmpty() ? null : base,
                drawingBase.isEmpty() ? null : drawingBase, ops, in.readUTF());
    }

    static int bounded(int n, int max) throws IOException {
        if (n < 0 || n > max) throw new IOException("Damaged history");
        return n;
    }
}
