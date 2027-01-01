package com.phoneinspect;

import android.util.JsonWriter;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import okhttp3.HttpUrl;

/** HAR 1.2. Write one entry at a time to avoid assembling a second copy of the history. */
final class Har {
    private static final Set<String> SAFE = new HashSet<>(Arrays.asList(
            "accept", "content-type", "content-length", "content-encoding", "cache-control",
            "date", "age", "vary", "access-control-allow-methods", "access-control-allow-credentials",
            "access-control-request-method", "access-control-max-age"));

    static HttpUrl url(String raw, boolean full) {
        HttpUrl parsed = HttpUrl.parse(raw);
        if (parsed == null) return null;
        HttpUrl.Builder b = parsed.newBuilder().username("").password("").fragment(null);
        if (!full) b.query(null);
        return b.build();
    }

    static boolean allowed(String name, boolean full) {
        return full || SAFE.contains(name.toLowerCase(Locale.US));
    }

    static List<Net.Record> snapshot(Net.Store store) {
        List<Net.Record> rows = new ArrayList<>();
        synchronized (store.records) {
            for (Net.Record r : store.records)
                if (!r.webSocket && (r.url.startsWith("http://") || r.url.startsWith("https://")))
                    rows.add(r.snapshot());
        }
        Collections.reverse(rows);
        rows.sort(Comparator.comparingLong(r -> r.time));
        return rows;
    }

    static void write(File file, List<Net.Record> rows, boolean full, String version) throws IOException {
        SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        date.setTimeZone(TimeZone.getTimeZone("UTC"));
        try (JsonWriter w = new JsonWriter(new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(file), StandardCharsets.UTF_8)))) {
            w.beginObject().name("log").beginObject().name("version").value("1.2");
            w.name("creator").beginObject().name("name").value("PhoneInspect").name("version").value(version).endObject();
            w.name("entries").beginArray();
            for (Net.Record r : rows) {
                HttpUrl u = url(r.url, full);
                if (u != null) entry(w, r, u, full, date.format(new Date(r.time)));
            }
            w.endArray().endObject().endObject();
        }
    }

    private static void pair(JsonWriter w, String name, String value) throws IOException {
        w.beginObject().name("name").value(name).name("value").value(value == null ? "" : value).endObject();
    }

    private static void headers(JsonWriter w, String raw, boolean full) throws IOException {
        w.name("headers").beginArray();
        for (String line : raw.split("\n")) {
            int p = line.indexOf(':');
            if (p <= 0) continue;
            String key = line.substring(0, p).trim();
            if (allowed(key, full)) pair(w, key, line.substring(p + 1).trim());
        }
        w.endArray().name("cookies").beginArray().endArray().name("headersSize").value(-1);
    }

    // HAR's connect already includes ssl. Keep the phase sum equal to the observed duration.
    static long[] timings(Net.Record r) {
        long total = Math.max(0, r.cost);
        long dns = Math.max(0, Math.min(total, r.dnsMs));
        long connect = Math.max(0, Math.min(total - dns, r.tcpMs + r.tlsMs));
        long before = Math.min(total, Math.max(dns + connect, r.ttfbMs > 0 ? r.ttfbMs : total));
        long wait = r.waitMs >= 0 ? Math.min(r.waitMs, before - dns - connect) : before - dns - connect;
        return new long[]{dns, connect, Math.min(connect, r.tlsMs), before - dns - connect - wait, wait, total - before};
    }

    private static void entry(JsonWriter w, Net.Record r, HttpUrl u, boolean full, String date) throws IOException {
        w.beginObject().name("startedDateTime").value(date).name("time").value(r.cost);
        String version = r.protocol.startsWith("http/") ? r.protocol.toUpperCase(Locale.US) : r.protocol;
        w.name("request").beginObject().name("method").value(r.method).name("url").value(u.toString())
                .name("httpVersion").value(version);
        headers(w, r.requestHeaders, full);
        w.name("queryString").beginArray();
        for (int i = 0; i < u.querySize(); i++) pair(w, u.queryParameterName(i), u.queryParameterValue(i));
        w.endArray().name("bodySize").value(-1);
        if (full && CurlCommand.canIncludeBody(r)) {
            w.name("postData").beginObject().name("mimeType").value(Cors.header(r.requestHeaders, "Content-Type"))
                    .name("text").value(r.requestBody).endObject();
        }
        w.endObject();
        w.name("response").beginObject().name("status").value(Math.max(0, r.status))
                .name("statusText").value("").name("httpVersion").value(version);
        headers(w, r.responseHeaders, full);
        w.name("redirectURL").value(full ? Cors.header(r.responseHeaders, "Location") : "")
                .name("bodySize").value(-1).name("content").beginObject()
                .name("size").value(r.size).name("mimeType").value(r.mime);
        if (full && !r.sse && !r.body.text.isEmpty()) {
            w.name("text").value(r.body.text);
            if (!r.body.complete) w.name("comment").value("Partial response");
        }
        w.endObject().endObject().name("cache").beginObject().endObject();
        long[] t = timings(r);
        w.name("timings").beginObject().name("dns").value(t[0] == 0 ? -1 : t[0])
                .name("connect").value(t[1] == 0 ? -1 : t[1]).name("ssl").value(t[2] == 0 ? -1 : t[2])
                .name("blocked").value(t[3]).name("send").value(0).name("wait").value(t[4])
                .name("receive").value(t[5]).endObject();
        if (!r.remoteAddress.isEmpty()) w.name("serverIPAddress").value(r.remoteAddress);
        w.name("_source").value(r.cdp ? "cdp" : r.kind == Net.Record.KIND_SKIPPED_BEFORE ? "record" : "replay");
        if (r.body.pending) w.name("_pending").value(true);
        if (r.sse) w.name("_eventStream").value(true);
        if (r.preflight) w.name("_preflight").value(true);
        if (!r.corsError.isEmpty()) w.name("_corsError").value(r.corsError);
        if (r.kind == Net.Record.KIND_FAILED || r.kind == Net.Record.KIND_CANCELED)
            w.name("_error").value(r.kind == Net.Record.KIND_FAILED ? "Failed" : "Canceled");
        w.endObject();
    }
}
