package com.phoneinspect;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Best-effort decoded resource prefix, independent of the inspector's body cache. */
final class CdpPrefix {
    static final int LIMIT = 65536;
    private static final class Buffer extends ByteArrayOutputStream {
        String text(Charset charset) { return new String(buf, 0, count, charset); }
    }
    private final Buffer bytes = new Buffer();
    private boolean sealed;

    void add(String encoded) {
        if (sealed || encoded.isEmpty()) return;
        int left = LIMIT - bytes.size();
        int end = Math.min(encoded.length(), (left + 2) / 3 * 4);
        try {
            byte[] data = Base64.getDecoder().decode(encoded.substring(0, end));
            bytes.write(data, 0, Math.min(left, data.length));
            sealed = data.length >= left;
        } catch (IllegalArgumentException invalid) {
            sealed = true;
        }
    }

    // Only reuse a complete, lossless stream. Keep the WebView decoder for ambiguous encodings.
    Net.Body complete(long expected, String encoding) {
        if (sealed || expected == 0 || expected != bytes.size()) return null;
        if (!encoding.isEmpty() && !encoding.equalsIgnoreCase("UTF-8")) return null;
        String text = bytes.text(StandardCharsets.UTF_8);
        if (text.indexOf('\uFFFD') >= 0 || text.startsWith("\uFEFF")) return null;
        if (encoding.isEmpty()) {
            for (int i = 0; i < text.length(); i++) if (text.charAt(i) >= 128) return null;
        }
        return Net.Body.observed(text);
    }

    static Net.Body blob(String encoded) {
        boolean clipped = encoded.length() > LIMIT;
        return new Net.Body(Net.Body.prefix(encoded, LIMIT),
                clipped ? "二进制 Blob · Base64 仅保留前 65536 字符" : "二进制 Blob · Base64", !clipped);
    }

    static Charset charset(String encoding) {
        try { if (!encoding.isEmpty()) return Charset.forName(encoding); }
        catch (IllegalArgumentException ignored) {}
        return StandardCharsets.UTF_8;
    }

    Net.Body recover(Net.Body original, String encoding) {
        if (!original.text.isEmpty() || bytes.size() == 0) return original;
        String text = bytes.text(charset(encoding));
        if (sealed && text.endsWith("\uFFFD")) text = text.substring(0, text.length() - 1);
        return new Net.Body(text, original.notice + " · 流式备份 " + bytes.size() + " B，可能不完整", false);
    }
}
