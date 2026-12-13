package com.phoneinspect;

import java.util.Arrays;
import java.util.BitSet;
import java.util.Locale;

/** Immutable row offsets. Even a minified document is never handed to a single TextView. */
final class CodeDocument {
    static final int BLOCK = 512;
    static final int PLAIN = 0, HTML = 1, JSON = 2, JS = 3, CSS = 4, HEADERS = 5;
    final String text;
    final int language;
    private int[] starts = new int[128];
    private int[] continued = new int[16];
    private int extra;
    int count;
    final int[] folds;
    private volatile byte[] states;

    static String headerLayout(String input) {
        StringBuilder out = new StringBuilder();
        for (String line : input.split("\n", -1)) {
            if (out.length() != 0) out.append('\n');
            int colon = line.indexOf(':');
            if (colon > 0 && line.indexOf(' ') != 0 && line.charAt(0) != '(') {
                out.append(line, 0, colon + 1).append("\n  ").append(line.substring(colon + 1).trim());
            } else out.append(line);
        }
        return out.toString();
    }

    static int language(String mime, String text) {
        String type = mime.toLowerCase(Locale.ROOT);
        if (type.contains("json")) return JSON;
        if (type.contains("javascript") || type.contains("ecmascript")) return JS;
        if (type.contains("css")) return CSS;
        if (type.contains("html") || type.contains("xml")) return HTML;
        int i = 0;
        while (i < text.length() && Character.isWhitespace(text.charAt(i))) i++;
        return i < text.length() && "[{".indexOf(text.charAt(i)) >= 0 ? JSON : PLAIN;
    }

    CodeDocument(String text, int language, int[] folds) {
        this(text, language, folds, false);
    }

    CodeDocument(String text, int language, int[] folds, boolean deferLarge) {
        this.text = text;
        this.language = language;
        this.folds = folds;
        int at = 0;
        do {
            if (count == starts.length) starts = Arrays.copyOf(starts, count * 2);
            starts[count++] = at;
            int limit = Math.min(text.length(), at + BLOCK);
            while (at < limit && text.charAt(at) != '\n') at++;
            if (at == text.length()) break;
            if (text.charAt(at) == '\n') {
                at++;
            } else {
                if (Character.isHighSurrogate(text.charAt(at - 1))) at--;
                if (extra == continued.length) continued = Arrays.copyOf(continued, extra * 2);
                continued[extra++] = count;
            }
        } while (at <= text.length());
        if (!deferLarge || text.length() <= 20000) prepareSyntax();
    }

    boolean prepareSyntax() {
        if (states != null || language == PLAIN || language == HEADERS || count < 2) return false;
        byte[] ready = new byte[count];
        for (int i = 1; i < count; i++) {
            ready[i] = (byte) Syntax.scan(text, start(i-1), start(i), language, ready[i-1], null);
        }
        states = ready;
        return true;
    }

    int start(int row) { return starts[row]; }
    int end(int row) {
        int b = row + 1 == count ? text.length() : starts[row + 1];
        if (b > start(row) && text.charAt(b-1) == '\n') {
            b--;
            if (b > start(row) && text.charAt(b-1) == '\r') b--;
        }
        return b;
    }

    int rowAt(int offset) {
        int i = Arrays.binarySearch(starts, 0, count, offset);
        return i < 0 ? Math.max(0, -i - 2) : i;
    }

    int line(int row) {
        int i = Arrays.binarySearch(continued, 0, extra, row);
        return row - (i < 0 ? -i - 1 : i + 1);
    }

    boolean continuation(int row) { return Arrays.binarySearch(continued, 0, extra, row) >= 0; }

    void color(int row, Syntax.Sink sink) {
        if (language == HEADERS && (continuation(row) ||
                (start(row) < end(row) && text.charAt(start(row)) == ' '))) return;
        byte[] current = states;
        if (row > 0 && current == null && language != HEADERS) return;
        Syntax.scan(text, start(row), end(row), language, current == null ? 0 : current[row], sink);
    }

    int foldEnd(int row) {
        if (folds == null || continuation(row)) return 0;
        return folds[line(row)];
    }

    int[] visible(BitSet collapsed) {
        if (collapsed.isEmpty()) return null;
        int[] rows = new int[count];
        int n = 0, hideThrough = -1;
        for (int r = 0; r < count; r++) {
            if (line(r) <= hideThrough) continue;
            rows[n++] = r;
            if (collapsed.get(r)) hideThrough = foldEnd(r);
        }
        return Arrays.copyOf(rows, n);
    }

    // Linear, non-overlapping substring search across row boundaries. Offsets stay in UTF-16.
    BitSet find(String query, boolean exact) {
        BitSet hits = new BitSet();
        if (query.isEmpty() || query.length() > text.length()) return hits;
        char[] pat = query.toCharArray();
        if (!exact) for (int i = 0; i < pat.length; i++) pat[i] = fold(pat[i]);
        int[] prefix = new int[pat.length];
        for (int i = 1, j = 0; i < pat.length; i++) {
            while (j > 0 && pat[i] != pat[j]) j = prefix[j-1];
            if (pat[i] == pat[j]) j++;
            prefix[i] = j;
        }
        for (int i = 0, j = 0; i < text.length(); i++) {
            char c = exact ? text.charAt(i) : fold(text.charAt(i));
            while (j > 0 && c != pat[j]) j = prefix[j-1];
            if (c == pat[j]) j++;
            if (j == pat.length) {
                hits.set(i + 1 - j);
                j = 0;
            }
        }
        return hits;
    }

    private static char fold(char c) {
        return Character.toLowerCase(Character.toUpperCase(c));
    }
}
