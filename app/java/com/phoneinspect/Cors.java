package com.phoneinspect;

import java.util.Locale;

final class Cors {
    static String header(String headers, String name) {
        for (String line : headers.split("\n")) {
            int colon = line.indexOf(':');
            if (colon > 0 && name.equalsIgnoreCase(line.substring(0, colon).trim()))
                return line.substring(colon + 1).trim();
        }
        return "";
    }

    static String reason(String code) {
        String s = code.toLowerCase(Locale.US);
        if (s.contains("missingalloworigin")) return "缺少 Access-Control-Allow-Origin";
        if (s.contains("wildcardorigin")) return "携带凭据时不能使用通配来源 *，需返回具体来源";
        if (s.contains("multiplealloworigin")) return "返回了多个允许来源，请只返回一个";
        if (s.contains("alloworiginmismatch")) return "允许来源与请求 Origin 不匹配，请核对协议、主机及端口";
        if (s.contains("allowcredentials")) return "凭据请求需要 Access-Control-Allow-Credentials: true";
        if (s.contains("methoddisallowed")) return "预检未允许实际请求方法，请检查 Access-Control-Allow-Methods";
        if (s.contains("headerdisallowed")) return "预检未允许请求头，请检查 Access-Control-Allow-Headers";
        if (s.contains("invalidstatus")) return "预检响应需要 2xx 状态码";
        if (s.contains("redirect")) return "检查跨域重定向及目标地址";
        return "请按内核错误码核对跨域策略";
    }

    static boolean visible(Net.Record r) {
        return r.preflight || !r.corsError.isEmpty() || !header(r.requestHeaders, "Origin").isEmpty()
                || !header(r.responseHeaders, "Access-Control-Allow-Origin").isEmpty();
    }

    private static void field(StringBuilder out, String label, String value) {
        if (!value.isEmpty()) out.append(label).append("  ").append(value).append('\n');
    }

    static String report(Net.Record r) {
        StringBuilder out = new StringBuilder(r.preflight ? "CORS · 预检\n" : "CORS · 请求\n");
        if (!r.corsError.isEmpty()) {
            out.append("WebView 拦截 · ").append(r.corsError).append('\n')
                    .append(reason(r.corsError)).append('\n');
            field(out, "相关参数", r.corsParam);
        }
        String origin = header(r.requestHeaders, "Origin");
        String allow = header(r.responseHeaders, "Access-Control-Allow-Origin");
        field(out, "请求来源", origin);
        field(out, "申请方法", header(r.requestHeaders, "Access-Control-Request-Method"));
        field(out, "申请请求头", header(r.requestHeaders, "Access-Control-Request-Headers"));
        field(out, "允许来源", allow);
        field(out, "允许方法", header(r.responseHeaders, "Access-Control-Allow-Methods"));
        field(out, "允许请求头", header(r.responseHeaders, "Access-Control-Allow-Headers"));
        field(out, "允许凭据", header(r.responseHeaders, "Access-Control-Allow-Credentials"));
        field(out, "暴露响应头", header(r.responseHeaders, "Access-Control-Expose-Headers"));
        field(out, "预检缓存秒数", header(r.responseHeaders, "Access-Control-Max-Age"));
        if (r.preflight && r.status >= 0) {
            if (r.status < 200 || r.status >= 300) out.append("预检未返回 2xx\n");
            if (allow.isEmpty()) out.append("可见响应头缺少允许来源\n");
            else if (!origin.isEmpty() && !allow.equals("*") && !allow.equals(origin))
                out.append("允许来源与请求来源不匹配\n");
        }
        if (r.corsError.isEmpty()) out.append("仅列出可见字段，跨域结果以浏览器判定为准。\n");
        return out.toString();
    }

    static String related(Net.Record r) {
        if (r.cdpId.isEmpty() || r.session == null) return "";
        Net.Store store = Net.Store.get();
        synchronized (store.records) {
            for (Net.Record other : store.records) {
                if (other.session != r.session || other.preflight == r.preflight || !r.url.equals(other.url)) continue;
                if (!(r.preflight ? r.initiatorId.equals(other.cdpId) : other.initiatorId.equals(r.cdpId))) continue;
                return "\n关联" + (other.preflight ? "预检" : "请求") + " · " + other.method
                        + "  " + (other.status < 0 ? "未取得状态码" : "HTTP " + other.status) + "\n" + report(other);
            }
        }
        return "";
    }
}
