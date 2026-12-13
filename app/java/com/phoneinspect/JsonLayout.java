package com.phoneinspect;

import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bounded JSON formatter. Copy tokens verbatim, including duplicate keys and large numbers. */
final class JsonLayout {
    private static final Pattern NUMBER = Pattern.compile("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?");
    private static final int MAX_OUTPUT = 1200000;
    private final String src;
    private final Matcher number;
    private final StringBuilder out = new StringBuilder();
    private int pos, line;
    private int[] ends = new int[64];

    private JsonLayout(String src) {
        this.src = src;
        number = NUMBER.matcher(src);
    }

    static final class Result {
        final String text;
        final int[] foldEnd;
        Result(String text, int[] ends) { this.text = text; foldEnd = ends; }
    }

    static Result parse(String text) {
        JsonLayout j = new JsonLayout(text);
        try {
            j.value(0);
            j.space();
            if (j.pos != text.length() || j.out.length() > MAX_OUTPUT) return null;
            return new Result(j.out.toString(), Arrays.copyOf(j.ends, j.line + 1));
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private void space() {
        while (pos < src.length() && " \r\n\t".indexOf(src.charAt(pos)) >= 0) pos++;
    }

    private boolean take(char c) {
        if (pos >= src.length() || src.charAt(pos) != c) return false;
        out.append(c);
        pos++;
        return true;
    }

    private void newline(int depth) {
        if (++line > 60000 || out.length() > MAX_OUTPUT) throw new IllegalArgumentException();
        if (line == ends.length) ends = Arrays.copyOf(ends, line * 2);
        out.append('\n');
        for (int i = 0; i < depth; i++) out.append("  ");
    }

    private void string() {
        if (!take('"')) throw new IllegalArgumentException();
        while (pos < src.length()) {
            char c = src.charAt(pos++);
            out.append(c);
            if (c == '"') return;
            if (c < 32) break;
            if (c == '\\') {
                if (pos == src.length()) break;
                char esc = src.charAt(pos++);
                out.append(esc);
                if (esc == 'u') {
                    for (int i = 0; i < 4; i++) {
                        if (pos == src.length() || "0123456789abcdefABCDEF".indexOf(src.charAt(pos)) < 0)
                            throw new IllegalArgumentException();
                        out.append(src.charAt(pos++));
                    }
                } else if ("\"\\/bfnrt".indexOf(esc) < 0) break;
            }
        }
        throw new IllegalArgumentException();
    }

    private void value(int depth) {
        space();
        if (pos == src.length() || depth > 64) throw new IllegalArgumentException();
        char c = src.charAt(pos);
        if (c == '"') {
            string();
        } else if (c == '{' || c == '[') {
            int open = line;
            char close = c == '{' ? '}' : ']';
            take(c);
            space();
            if (take(close)) return;
            do {
                newline(depth + 1);
                space();
                if (c == '{') {
                    string();
                    space();
                    if (!take(':')) throw new IllegalArgumentException();
                    out.append(' ');
                }
                value(depth + 1);
                space();
            } while (take(','));
            newline(depth);
            if (!take(close)) throw new IllegalArgumentException();
            ends[open] = line;
        } else {
            int start = pos;
            if (src.startsWith("null", pos) || src.startsWith("true", pos)) pos += 4;
            else if (src.startsWith("false", pos)) pos += 5;
            else if (number.region(pos, src.length()).lookingAt()) pos = number.end();
            else throw new IllegalArgumentException();
            out.append(src, start, pos);
        }
    }
}
