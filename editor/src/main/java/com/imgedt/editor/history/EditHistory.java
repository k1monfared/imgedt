package com.imgedt.editor.history;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A photo's steps, oldest first, and which one it is on. */
public final class EditHistory {

    private static final int VERSION = 1;

    private final List<EditStep> steps = new ArrayList<>();
    private int at;

    public EditHistory(EditStep first) {
        steps.add(first);
    }

    private EditHistory() {
    }

    /** A snapshot that later changes don't touch, for writing on another thread. */
    public synchronized EditHistory copy() {
        EditHistory h = new EditHistory();
        h.steps.addAll(steps);
        h.at = at;
        return h;
    }

    /** The same steps with no captions. Steps that only changed one are dropped. */
    public synchronized EditHistory withoutCaptions() {
        EditHistory h = new EditHistory();
        for (int i = 0; i < steps.size(); i++) {
            EditStep s = steps.get(i).withCaption("");
            if (h.steps.isEmpty() || !s.equals(h.steps.get(h.steps.size() - 1))) h.steps.add(s);
            if (i == at) h.at = h.steps.size() - 1;
        }
        return h;
    }

    public synchronized EditStep current() {
        return steps.get(at);
    }

    /** The photo as it was before any edit. */
    public synchronized EditStep first() {
        return steps.get(0);
    }

    public synchronized int size() {
        return steps.size();
    }

    public synchronized boolean canUndo() {
        return at > 0;
    }

    public synchronized boolean canRedo() {
        return at < steps.size() - 1;
    }

    /** Adds a step after the current one, dropping any ahead. False if nothing changed. */
    public synchronized boolean push(EditStep step) {
        if (step.equals(current())) return false;
        while (steps.size() > at + 1) steps.remove(steps.size() - 1);
        steps.add(step);
        at++;
        return true;
    }

    /** The step now current, or null at the start. */
    public synchronized EditStep undo() {
        return canUndo() ? steps.get(--at) : null;
    }

    /** The step now current, or null at the end. */
    public synchronized EditStep redo() {
        return canRedo() ? steps.get(++at) : null;
    }

    /** Undoes every step: the step now current, or null if already at the start. */
    public synchronized EditStep toFirst() {
        if (!canUndo()) return null;
        at = 0;
        return steps.get(at);
    }

    /** Redoes every step: the step now current, or null if already at the end. */
    public synchronized EditStep toLast() {
        if (!canRedo()) return null;
        at = steps.size() - 1;
        return steps.get(at);
    }

    /** Layer files any step still needs. */
    public synchronized Set<String> layers() {
        Set<String> out = new HashSet<>();
        for (EditStep s : steps) {
            if (s.base != null) out.add(s.base);
            if (s.drawingBase != null) out.add(s.drawingBase);
        }
        return out;
    }

    public synchronized void write(DataOutputStream out) throws IOException {
        out.writeInt(VERSION);
        out.writeInt(at);
        out.writeInt(steps.size());
        for (EditStep s : steps) s.write(out);
        out.flush();
    }

    public static EditHistory read(DataInputStream in) throws IOException {
        if (in.readInt() != VERSION) throw new IOException("Unknown history version");
        EditHistory h = new EditHistory();
        int at = in.readInt();
        int n = EditStep.bounded(in.readInt(), 100000);
        for (int i = 0; i < n; i++) h.steps.add(EditStep.read(in));
        if (at < 0 || at >= h.steps.size()) throw new IOException("Damaged history");
        h.at = at;
        return h;
    }
}
