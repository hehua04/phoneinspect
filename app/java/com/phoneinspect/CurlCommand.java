package com.phoneinspect;

import java.util.Locale;
import okhttp3.HttpUrl;

/** Generate POSIX shell text only. Never execute it or open a network connection. */
final class CurlCommand {
    private static String quote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    static boolean supported(Net.Record r) {
        return !r.webSocket && (r.url.startsWith("http://") || r.url.startsWith("https://"))
                && HttpUrl.parse(r.url) != null && r.method.matches("[A-Za-z][A-Za-z0-9._-]*");
    }

    static boolean canIncludeBody(Net.Record r) {
        return !r.requestBody.isEmpty() && r.requestNotice.isEmpty() && r.requestBody.indexOf(0) < 0
                && !r.requestHeaders.toLowerCase(Locale.US).contains("multipart/form-data");
    }

    static String build(Net.Record r, boolean include) {
        if (!supported(r)) return "";
        HttpUrl.Builder url = HttpUrl.parse(r.url).newBuilder().username("").password("").fragment(null);
        if (!include) url.query(null);
        StringBuilder cmd = new StringBuilder("curl -q --globoff --proto '=http,https'");
        if ("HEAD".equalsIgnoreCase(r.method)) cmd.append(" --head");
        else if (!"GET".equalsIgnoreCase(r.method)) cmd.append(" --request ").append(quote(r.method));
        cmd.append(" --url ").append(quote(url.build().toString()));
        for (String line : r.requestHeaders.split("\n")) {
            int colon = line.indexOf(':');
            if (colon < 1 || line.indexOf(0) >= 0 || line.indexOf('\r') >= 0) continue;
            String key = line.substring(0, colon);
            if (!key.matches("[A-Za-z0-9_-]+")) continue;
            String name = key.toLowerCase(Locale.US);
            if (name.equals("host") || name.equals("content-length") || name.equals("connection")
                    || name.equals("accept-encoding") || name.equals("transfer-encoding") || name.equals("upgrade")
                    || name.equals("te") || name.equals("trailer") || name.startsWith("proxy-")) continue;
            if (!include && !name.equals("accept") && !name.equals("content-type")) continue;
            String value = line.substring(colon + 1).trim();
            cmd.append(" \\\n  --header ").append(quote(key + (value.isEmpty() ? ";" : ": " + value)));
        }
        if (include && canIncludeBody(r)) cmd.append(" \\\n  --data-raw ").append(quote(r.requestBody));
        return cmd.toString();
    }
}
