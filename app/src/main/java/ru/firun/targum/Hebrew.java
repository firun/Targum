package ru.firun.targum;

import java.util.ArrayList;
import java.util.List;

/** Pure text helpers, no Android dependencies. */
final class Hebrew {
    static final int MAX_SEGMENT = 4000;

    private Hebrew() {}

    static boolean hasHebrew(CharSequence s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= '\u05D0' && c <= '\u05EA') || (c >= '\uFB1D' && c <= '\uFB4F')) return true;
        }
        return false;
    }

    /** Drops invisible direction marks, collapses whitespace, and caps the length. */
    static String normalize(CharSequence s) {
        StringBuilder out = new StringBuilder(s.length());
        boolean space = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\u200E' || c == '\u200F' || (c >= '\u202A' && c <= '\u202E')
                    || (c >= '\u2066' && c <= '\u2069') || c == '\uFEFF') continue;
            if (Character.isWhitespace(c) || c == '\u00A0') {
                space = out.length() > 0;
            } else {
                if (space) out.append(' ');
                space = false;
                out.append(c);
            }
        }
        if (out.length() > MAX_SEGMENT) {
            int end = MAX_SEGMENT;
            if (Character.isHighSurrogate(out.charAt(end - 1))) end--;
            out.setLength(end);
        }
        return out.toString();
    }

    /** Splits texts into requests that respect both a count and a character limit. */
    static List<List<String>> batches(List<String> texts, int maxItems, int maxChars) {
        List<List<String>> result = new ArrayList<List<String>>();
        List<String> batch = new ArrayList<String>();
        int chars = 0;
        for (String t : texts) {
            if (!batch.isEmpty() && (batch.size() >= maxItems || chars + t.length() > maxChars)) {
                result.add(batch);
                batch = new ArrayList<String>();
                chars = 0;
            }
            batch.add(t);
            chars += t.length();
        }
        if (!batch.isEmpty()) result.add(batch);
        return result;
    }
}
