package com.imgedt.editor;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Names for copies: beach.jpg gives beach-e1.jpg, then beach-e2.jpg. */
public final class CopyName {

    private static final Pattern COUNTER = Pattern.compile("^(.*)-e(\\d{1,6})$");

    public interface Taken {
        boolean contains(String name);
    }

    private CopyName() {
    }

    /** The first free name for a copy of {@code name}, with the extension {@code ext}. */
    public static String next(String name, String ext, Taken taken) {
        String stem = name == null || name.isEmpty() ? "photo" : name;
        int dot = stem.lastIndexOf('.');
        if (dot > 0) stem = stem.substring(0, dot);
        int n = 1;
        Matcher m = COUNTER.matcher(stem);
        if (m.matches() && !m.group(1).isEmpty()) {
            stem = m.group(1);
            n = Integer.parseInt(m.group(2)) + 1;
        }
        String candidate = stem + "-e" + n + "." + ext;
        while (taken.contains(candidate)) candidate = stem + "-e" + (++n) + "." + ext;
        return candidate;
    }
}
