package ru.firun.targum;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * Lets "12 minutes left" reuse the translation of "13 minutes left", so a countdown
 * on the screen does not cost a paid request every second.
 */
final class NumberTemplate {
    final String source;
    final String target;

    private NumberTemplate(String source, String target) {
        this.source = source;
        this.target = target;
    }

    static List<String> numbers(String s) {
        List<String> runs = new ArrayList<String>();
        int i = 0;
        while (i < s.length()) {
            if (isDigit(s.charAt(i))) {
                int j = i;
                while (j < s.length() && isDigit(s.charAt(j))) j++;
                runs.add(s.substring(i, j));
                i = j;
            } else {
                i++;
            }
        }
        return runs;
    }

    /** Replaces each run of digits with one placeholder. */
    static String mask(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (!isDigit(s.charAt(i))) out.append(s.charAt(i));
            else if (i == 0 || !isDigit(s.charAt(i - 1))) out.append('\u0001');
        }
        return out.toString();
    }

    /** Null when the numbers can't be matched one to one between the two texts. */
    static NumberTemplate from(String source, String target) {
        List<String> src = numbers(source);
        List<String> dst = numbers(target);
        if (src.isEmpty() || src.size() != dst.size()) return null;
        if (new HashSet<String>(src).size() != src.size()) return null;
        if (!new HashSet<String>(src).equals(new HashSet<String>(dst))) return null;
        StringBuilder out = new StringBuilder();
        int n = 0;
        for (int i = 0; i < target.length(); i++) {
            if (!isDigit(target.charAt(i))) {
                out.append(target.charAt(i));
            } else if (i == 0 || !isDigit(target.charAt(i - 1))) {
                out.append('\u0001').append((char) ('\u0100' + src.indexOf(dst.get(n++))));
            }
        }
        return new NumberTemplate(mask(source), out.toString());
    }

    static String fill(String targetTemplate, String newSource) {
        List<String> values = numbers(newSource);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < targetTemplate.length(); i++) {
            char c = targetTemplate.charAt(i);
            if (c == '\u0001' && i + 1 < targetTemplate.length()) {
                int index = targetTemplate.charAt(++i) - '\u0100';
                if (index < 0 || index >= values.size()) return null;
                out.append(values.get(index));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }
}
