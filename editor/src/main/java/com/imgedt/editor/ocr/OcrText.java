package com.imgedt.editor.ocr;

import java.util.List;

/** Tidies what the reader found into the text that is shown and copied. */
public final class OcrText {

    private OcrText() {
    }

    /**
     * One part of the photo's text per block the reader found, in its reading order,
     * with a blank line between parts. Spaces at line ends and empty parts are dropped.
     */
    public static String join(List<String> blocks) {
        StringBuilder out = new StringBuilder();
        for (String b : blocks) {
            String t = tidy(b);
            if (t.isEmpty()) continue;
            if (out.length() > 0) out.append("\n\n");
            out.append(t);
        }
        return out.toString();
    }

    /** Trims each line's end, drops blank lines at both ends and keeps at most one blank line in a row. */
    public static String tidy(String s) {
        if (s == null) return "";
        String[] lines = s.replace("\r", "").split("\n", -1);
        StringBuilder out = new StringBuilder();
        int blanks = 0;
        for (String line : lines) {
            String l = stripEnd(line);
            if (l.trim().isEmpty()) {
                blanks++;
                continue;
            }
            if (out.length() > 0) out.append(blanks > 0 ? "\n\n" : "\n");
            blanks = 0;
            out.append(l);
        }
        return out.toString();
    }

    private static String stripEnd(String s) {
        int end = s.length();
        while (end > 0 && Character.isWhitespace(s.charAt(end - 1))) end--;
        return s.substring(0, end);
    }

    /** Parts joined one after another with a new line between them, as Copy all gives them. */
    public static String lines(List<String> parts) {
        StringBuilder out = new StringBuilder();
        for (String p : parts) {
            String t = tidy(p);
            if (t.isEmpty()) continue;
            if (out.length() > 0) out.append('\n');
            out.append(t);
        }
        return out.toString();
    }
}
