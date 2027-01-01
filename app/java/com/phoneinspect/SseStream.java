package com.phoneinspect;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Native EventSource events or incremental UTF-8 parsing for streamed fetch/XHR. */
final class SseStream {
    private final CdpMessages history = new CdpMessages();
    private final ByteArrayOutputStream line = new ByteArrayOutputStream();
    private final StringBuilder data = new StringBuilder();
    private String event = "", id = "";
    private boolean first = true, cr, clipped, hasData;
    int count;
    String warning = "";

    void message(String name, String lastId, String value, long ms) {
        count++;
        String label = "+" + ms + " ms · " + (name.isEmpty() ? "message" : Net.Body.prefix(name, 128))
                + (lastId.isEmpty() ? "" : " · id " + Net.Body.prefix(lastId, 128)) + "\n";
        history.append(label, value);
    }

    void chunk(String encoded, long ms) {
        if (encoded.isEmpty() || !warning.isEmpty()) return;
        try {
            feed(Base64.getDecoder().decode(encoded), ms);
        } catch (IllegalArgumentException invalid) {
            warning = "流数据解码失败";
        }
    }

    void feed(byte[] chunk, long ms) {
        for (byte b : chunk) {
            if (b == '\n' && cr) { cr = false; continue; }
            cr = b == '\r';
            if (cr || b == '\n') {
                String s = new String(line.toByteArray(), StandardCharsets.UTF_8);
                line.reset();
                if (first && s.startsWith("\ufeff")) s = s.substring(1);
                first = false;
                accept(s, ms);
            } else if (line.size() < 32768) line.write(b);
            else clipped = true;
        }
    }

    private void accept(String s, long ms) {
        if (s.isEmpty()) {
            if (hasData) message(event, id, data.toString() + (clipped ? "…[截断]" : ""), ms);
            hasData = clipped = false;
            data.setLength(0);
            event = "";
            return;
        }
        int p = s.indexOf(':');
        if (p == 0) return;
        String key = p < 0 ? s : s.substring(0, p);
        String value = p < 0 ? "" : s.substring(p + 1);
        if (value.startsWith(" ")) value = value.substring(1);
        switch (key) {
            case "event": event = Net.Body.prefix(value, 128); break;
            case "id": if (value.indexOf(0) < 0) id = Net.Body.prefix(value, 128); break;
            case "data":
                if (hasData && data.length() < 8193) data.append('\n');
                hasData = true;
                data.append(Net.Body.prefix(value, 8193 - data.length()));
                break;
            default: break;
        }
    }

    Net.Body snapshot(String state, boolean live) {
        String notice = state + " · " + count + " 条事件";
        if (!warning.isEmpty()) notice += " · " + warning;
        return history.transcript(notice, live);
    }
}
