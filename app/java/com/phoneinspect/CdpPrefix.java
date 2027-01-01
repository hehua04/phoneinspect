package com.phoneinspect;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Best-effort decoded resource prefix, independent of the inspector's body cache. */
final class CdpPrefix {
    static final int LIMIT = 65536;
    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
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
        byte[] data = bytes.toByteArray();
        String text = new String(data, charset(encoding));
        if (sealed && text.endsWith("\uFFFD")) text = text.substring(0, text.length() - 1);
        return new Net.Body(text, original.notice + " · 流式备份 " + data.length + " B，可能不完整", false);
    }
}
