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

    /**
     * Fixes the letters the reader mixes up with digits, judged by the word they are in:
     * in a word of digits, O becomes 0 and I, l or | becomes 1 ("2O27" is 2027); in a
     * word of letters with no other digit, 0 becomes O or o ("L0VE" is LOVE).
     */
    public static String fixConfusions(String text) {
        if (text == null || text.isEmpty()) return "";
        StringBuilder out = new StringBuilder(text.length());
        int i = 0, n = text.length();
        while (i < n) {
            int j = i;
            while (j < n && !Character.isWhitespace(text.charAt(j))) j++;
            out.append(fixWord(text.substring(i, j)));
            while (j < n && Character.isWhitespace(text.charAt(j))) out.append(text.charAt(j++));
            i = j;
        }
        return out.toString();
    }

    static String fixWord(String w) {
        int digits = 0, letters = 0, confusable = 0, zeros = 0, other = 0;
        for (int k = 0; k < w.length(); k++) {
            char c = w.charAt(k);
            if (c == '0') zeros++;
            if (Character.isDigit(c)) digits++;
            else if (c == 'O' || c == 'o' || c == 'I' || c == 'l' || c == '|') confusable++;
            else if (Character.isLetter(c)) letters++;
            else if (".,:;-/+%()#$€£".indexOf(c) < 0) other++;
        }
        if (digits > 0 && letters == 0 && confusable > 0 && other == 0 && digits >= confusable) {
            StringBuilder b = new StringBuilder(w);
            for (int k = 0; k < b.length(); k++) {
                char c = b.charAt(k);
                if (c == 'O' || c == 'o') b.setCharAt(k, '0');
                else if (c == 'I' || c == 'l' || c == '|') b.setCharAt(k, '1');
            }
            return b.toString();
        }
        if (zeros > 0 && digits == zeros && letters + confusable >= 2 && other == 0) {
            StringBuilder b = new StringBuilder(w);
            for (int k = 0; k < b.length(); k++) {
                if (b.charAt(k) != '0') continue;
                boolean upper = neighbourUpper(b, k);
                b.setCharAt(k, upper ? 'O' : 'o');
            }
            return b.toString();
        }
        return w;
    }

    private static boolean neighbourUpper(CharSequence s, int k) {
        for (int d = 1; d < s.length(); d++) {
            for (int at : new int[]{k - d, k + d}) {
                if (at < 0 || at >= s.length()) continue;
                char c = s.charAt(at);
                if (Character.isLetter(c)) return Character.isUpperCase(c);
            }
        }
        return true;
    }

    /** False for specks read as text: no letter or digit, or more other marks than letters and digits. */
    public static boolean looksLikeText(String t) {
        int alnum = 0, other = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isWhitespace(c)) continue;
            if (Character.isLetterOrDigit(c)) alnum++;
            else other++;
        }
        return alnum >= 1 && alnum >= other;
    }
}
