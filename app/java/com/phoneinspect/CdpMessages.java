package com.phoneinspect;

import java.util.ArrayDeque;

/** One bounded transcript per connection. Payloads stay out of the panel export. */
final class CdpMessages {
    private final ArrayDeque<String> lines = new ArrayDeque<>();
    private int chars, dropped, sent, received;

    void frame(boolean outgoing, int opcode, String payload, long elapsed) {
        if (outgoing) sent++; else received++;
        String type = opcode == 1 ? "" : opcode == 2 ? "二进制 Base64 " : "opcode=" + opcode + " Base64 ";
        append("+" + elapsed + " ms " + (outgoing ? "↑ 发送 " : "↓ 接收 ") + type, payload);
    }

    void append(String label, String text) {
        String line = label + Net.Body.prefix(text, 8192) + (text.length() > 8192 ? "…[截断]" : "") + "\n";
        lines.addLast(line);
        chars += line.length();
        while (lines.size() > 100 || chars > 65536) {
            chars -= lines.removeFirst().length();
            dropped++;
        }
    }

    String counts() { return "↑ " + sent + "  ↓ " + received; }

    Net.Body snapshot(String state, boolean live) {
        return transcript(state + " · " + counts(), live);
    }

    Net.Body transcript(String state, boolean live) {
        StringBuilder text = new StringBuilder(chars);
        for (String line : lines) text.append(line);
        return new Net.Body(text.toString(), state
                + (dropped == 0 ? "" : " · 已移除较早 " + dropped + " 条"), false, live);
    }
}
