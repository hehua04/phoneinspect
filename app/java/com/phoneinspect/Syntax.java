package com.phoneinspect;

import static com.phoneinspect.CodeDocument.*;

/** Lightweight lexical coloring, no evaluation or HTML rendering. Only visible rows emit spans. */
final class Syntax {
    interface Sink { void paint(int from, int to, int color); }
    static final int TAG = 0xFF75B9F5, KEY = 0xFF9CDCFE, VALUE = 0xFFF0AB89,
            COMMENT = 0xFF85B679, NUMBER = 0xFFB5CEA8, WORD = 0xFFD79DE5, FUNCTION = 0xFFE6DA98;
    private static final String KEYWORDS = " const let var if else switch case break continue function "
            + "return this true false null undefined typeof new class extends async await try catch "
            + "finally import export default throw void for while of in static yield delete ";
    private static final int TEXT = 0, NAME = 1, ATTR = 2, DQ = 3, SQ = 4, MARKUP_COMMENT = 5,
            BLOCK_COMMENT = 6, LINE_COMMENT = 7, TEMPLATE = 8, SCRIPT = 16, STYLE = 32;

    static int scan(String s, int start, int end, int lang, int initial, Sink sink) {
        if (lang == PLAIN) return 0;
        if (lang == HEADERS) {
            for (int i = start; i < end; i++) {
                if (s.charAt(i) == ':') {
                    if (sink != null && i > start) sink.paint(0, i-start, KEY);
                    break;
                }
            }
            return 0;
        }
        int mode = initial & 48, state = initial & 15;
        boolean inTag = (initial & 128) != 0;
        boolean escape = (initial & 64) != 0;
        for (int i = start; i < end;) {
            int a = i, color = 0;
            char c = s.charAt(i++);
            boolean html = lang == HTML && (mode == 0 || inTag);
            if (lang == HTML && mode != 0 && c == '<' &&
                    s.regionMatches(true, a, mode == SCRIPT ? "</script" : "</style", 0, mode == SCRIPT ? 8 : 7)) {
                mode = 0;
                inTag = true;
                state = NAME;
                escape = false;
                color = TAG;
            } else if (state == MARKUP_COMMENT || state == BLOCK_COMMENT || state == LINE_COMMENT) {
                color = COMMENT;
                if ((state == MARKUP_COMMENT && c == '>' && s.startsWith("--", a-2))
                        || (state == BLOCK_COMMENT && c == '/' && a > 0 && s.charAt(a-1) == '*')
                        || (state == LINE_COMMENT && c == '\n')) state = TEXT;
            } else if (state == DQ || state == SQ || state == TEMPLATE) {
                color = VALUE;
                if (escape) escape = false;
                else if (c == '\\' && !html) escape = true;
                else if (c == (state == DQ ? '"' : state == SQ ? '\'' : (char)96))
                    state = html ? ATTR : TEXT;
            } else if (html) {
                if (state == TEXT && c == '<') {
                    state = s.startsWith("<!--", a) ? MARKUP_COMMENT : NAME;
                    inTag = state == NAME;
                    color = state == NAME ? TAG : COMMENT;
                } else if (state != TEXT) {
                    if (c == '>') { state = TEXT; inTag = false; color = TAG; }
                    else if (c == '"' || c == '\'') {
                        state = c == '"' ? DQ : SQ;
                        color = VALUE;
                    } else if (Character.isWhitespace(c)) state = ATTR;
                    else if (state == NAME) {
                        color = TAG;
                        if (a > 0 && s.charAt(a-1) == '<') {
                            if (tag(s, a, "script")) mode = SCRIPT;
                            if (tag(s, a, "style")) mode = STYLE;
                        }
                    } else if (c != '=') color = KEY;
                }
            } else if (c == '/' && s.startsWith("/*", a)) {
                state = BLOCK_COMMENT;
                color = COMMENT;
            } else if (c == '/' && s.startsWith("//", a) && lang != CSS && mode != STYLE) {
                state = LINE_COMMENT;
                color = COMMENT;
            } else if (c == '"' || c == '\'' || c == 96) {
                if (lang == JSON && sink != null) {
                    boolean slash = false;
                    while (i < end) {
                        char v = s.charAt(i++);
                        if (!slash && v == c) break;
                        slash = !slash && v == '\\';
                    }
                    int j = i;
                    while (j < end && Character.isWhitespace(s.charAt(j))) j++;
                    color = j < end && s.charAt(j) == ':' ? KEY : VALUE;
                } else {
                    state = c == '"' ? DQ : c == '\'' ? SQ : TEMPLATE;
                    color = VALUE;
                }
            } else if (sink != null && (Character.isDigit(c) || (c == '-' && i < end && Character.isDigit(s.charAt(i))))) {
                while (i < end && "0123456789.eE+-".indexOf(s.charAt(i)) >= 0) i++;
                color = NUMBER;
            } else if (sink != null && (Character.isJavaIdentifierStart(c) || c == '-')) {
                while (i < end && (Character.isJavaIdentifierPart(s.charAt(i)) || s.charAt(i) == '-')) i++;
                if (lang == CSS || mode == STYLE) color = i < end && s.charAt(i) == ':' ? KEY : VALUE;
                else if (i-a < 12 && KEYWORDS.contains(" " + s.substring(a, i) + " ")) color = WORD;
                else color = i < end && s.charAt(i) == '(' ? FUNCTION : KEY;
            }
            if (color != 0 && sink != null) sink.paint(a-start, i-start, color);
        }
        return mode | state | (escape ? 64 : 0) | (inTag ? 128 : 0);
    }

    private static boolean tag(String s, int at, String name) {
        int after = at + name.length();
        return after < s.length() && s.regionMatches(true, at, name, 0, name.length())
                && (s.charAt(after) == '>' || Character.isWhitespace(s.charAt(after)));
    }
}
