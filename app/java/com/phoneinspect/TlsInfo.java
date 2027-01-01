package com.phoneinspect;

import java.security.MessageDigest;
import java.security.cert.*;
import java.text.SimpleDateFormat;
import java.util.*;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLPeerUnverifiedException;
import okhttp3.Handshake;
import org.json.JSONArray;
import org.json.JSONObject;

/** An observation of one connection. Never substitutes a later probe for a browser response. */
final class TlsInfo {
    final String summary, details, fingerprint, pem;

    private TlsInfo(String summary, String details, String fingerprint, String pem) {
        this.summary = summary;
        this.details = details;
        this.fingerprint = fingerprint;
        this.pem = pem;
    }

    static String validity(long from, long to, long now) {
        if (to <= 0 || to < from) return "有效期未知";
        if (now < from) return "尚未生效";
        if (now >= to) return "已过期";
        long days = (to - now) / 86400000L;
        return days == 0 ? "不足 1 天到期" : "剩余 " + days + " 天";
    }

    private static String date(long ms) {
        if (ms <= 0) return "未知";
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        return fmt.format(new Date(ms)) + " UTC";
    }

    static TlsInfo browser(JSONObject obj, String state) {
        if (obj == null) return null;
        long start = obj.optLong("validFrom") * 1000, end = obj.optLong("validTo") * 1000;
        String summary = obj.optString("protocol") + " · " + validity(start, end, System.currentTimeMillis());
        StringBuilder out = new StringBuilder("WebView · CDP 摘要\n").append(summary)
                .append("\n安全状态  ").append(state).append("\n加密套件  ").append(obj.optString("cipher"))
                .append("\n主体  ").append(obj.optString("subjectName"))
                .append("\n签发者  ").append(obj.optString("issuer"))
                .append("\n生效  ").append(date(start)).append("\n到期  ").append(date(end));
        JSONArray names = obj.optJSONArray("sanList");
        if (names != null) {
            out.append("\n\n备用名称 (SAN)");
            for (int i = 0; i < names.length() && out.length() < 8192; i++)
                out.append('\n').append(names.optString(i));
        }
        return new TlsInfo(summary, Net.Body.prefix(out.toString(), 8192)
                + (out.length() >= 8192 ? "\n…摘要已截断" : "")
                + "\n\n本次事件未提供完整证书链。可在「诊断」中单独测试当前站点。", "", "");
    }

    private static String sha256(byte[] der) throws Exception {
        StringBuilder out = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(der)) {
            if (out.length() > 0) out.append(':');
            out.append(String.format(Locale.US, "%02X", b & 255));
        }
        return out.toString();
    }

    static TlsInfo peer(Handshake h, String source, boolean exception) {
        if (h == null) return null;
        String summary = h.tlsVersion().javaName();
        StringBuilder out = new StringBuilder(source).append(exception ? "\n已使用证书例外，未验证身份" : "\n使用默认 TLS 校验")
                .append('\n').append(summary).append(" · ").append(h.cipherSuite().javaName());
        StringBuilder pem = new StringBuilder();
        int i = 0;
        String leaf = "";
        try {
            for (Certificate cert : h.peerCertificates()) {
                if (!(cert instanceof X509Certificate)) continue;
                X509Certificate c = (X509Certificate) cert;
                byte[] der = c.getEncoded();
                String fp = sha256(der);
                long start = c.getNotBefore().getTime(), end = c.getNotAfter().getTime();
                String expiry = validity(start, end, System.currentTimeMillis());
                if (++i == 1) {
                    leaf = fp;
                    summary += " · " + expiry;
                }
                out.append("\n\n").append(i == 1 ? "站点证书" : "证书链 #" + i).append(" · ").append(expiry)
                        .append("\n主体  ").append(c.getSubjectX500Principal().getName())
                        .append("\n签发者  ").append(c.getIssuerX500Principal().getName())
                        .append("\n生效  ").append(date(start)).append("\n到期  ").append(date(end))
                        .append("\n公钥  ").append(c.getPublicKey().getAlgorithm())
                        .append("\n签名  ").append(c.getSigAlgName())
                        .append("\nSHA-256\n").append(fp);
                pem.append("-----BEGIN CERTIFICATE-----\n")
                        .append(Base64.getMimeEncoder(64, new byte[]{10}).encodeToString(der))
                        .append("\n-----END CERTIFICATE-----\n");
                if (i == 1) {
                    Collection<List<?>> names = c.getSubjectAlternativeNames();
                    if (names != null) {
                        out.append("\n\n备用名称 (SAN)");
                        for (List<?> name : names)
                            if (name.size() > 1 && (Integer.valueOf(2).equals(name.get(0))
                                    || Integer.valueOf(7).equals(name.get(0)))) out.append('\n').append(name.get(1));
                    }
                }
            }
        } catch (Exception bad) {
            out.append("\n证书链解析不完整");
            pem.setLength(0);
        }
        if (i == 0) out.append("\n未取得对端证书");
        return new TlsInfo(summary, out.toString(), leaf, pem.toString());
    }

    static String failure(Throwable e) {
        String reason = "";
        for (int i = 0; i < 12 && e != null; i++, e = e.getCause()) {
            if (e instanceof CertificateExpiredException) return "证书已过期";
            if (e instanceof CertificateNotYetValidException) return "证书尚未生效";
            if (e instanceof SSLPeerUnverifiedException) reason = "对端身份校验失败，请检查域名匹配";
            else if (e instanceof CertificateException || e instanceof java.security.cert.CertPathValidatorException)
                reason = "证书链校验失败";
            else if (e instanceof SSLHandshakeException) reason = "TLS 握手失败";
        }
        return reason;
    }
}
