package com.phoneinspect;

import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;

import java.io.IOException;
import java.io.InputStream;
import java.net.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import okhttp3.EventListener;

/** One user-initiated run. The DNS snapshot and all sockets belong to the same Android network. */
final class NetLab {
    interface Sink {
        default void row(String title, String detail, long[] phases, boolean error) {
            row(title, detail, phases, error, null);
        }
        void row(String title, String detail, long[] phases, boolean error, TlsInfo tls);
        void progress(String label);
        void finish(String status);
    }

    static HttpUrl root(String input) {
        String s = input.trim();
        if (s.isEmpty() || s.startsWith("/") || s.startsWith("?") || s.startsWith("#") || s.contains("\\") || s.matches(".*\\s.*")) return null;
        HttpUrl u = HttpUrl.parse(s.contains("://") ? s : "https://" + s);
        if (u == null || !u.username().isEmpty() || !u.password().isEmpty()) return null;
        return new HttpUrl.Builder().scheme(u.scheme()).host(u.host()).port(u.port()).build();
    }

    static String reference(Net.Record r) {
        if (!r.cdp && r.kind != Net.Record.KIND_INTERCEPTED)
            return "原记录 · " + r.method + " · 无可对照的浏览器计时";
        return (r.cdp ? "WebView · CDP" : "原记录 · GET 重放") + "  " + r.method
                + (r.status > 0 ? "  " + r.status : "") + "  " + r.protocol
                + (r.reused ? " · 复用" : "") + "\n"
                + (r.remoteAddress.isEmpty() ? "远端地址未知" : r.remoteAddress)
                + "  ·  " + (r.body.pending ? "进行中" : r.cost + " ms")
                + "\nDNS " + r.dnsMs + "   TCP " + r.tcpMs + "   TLS " + r.tlsMs
                + "   TTFB " + r.ttfbMs + " ms";
    }

    static List<InetAddress> family(List<InetAddress> all, int version) {
        List<InetAddress> group = new ArrayList<>();
        for (InetAddress a : all)
            if ((version == 4 && a instanceof Inet4Address) || (version == 6 && a instanceof Inet6Address))
                group.add(a);
        return group;
    }

    private final Sink sink;
    private final HttpUrl url;
    private final ConnectivityManager cm;
    private final Network net;
    private final boolean full;
    private volatile Call current;
    private volatile boolean stopped;
    private int ok, failed, ipCount, ipFailed;
    private long fastest = Long.MAX_VALUE, slowest;
    private String fastestAddress;
    private String reuse = "";
    private final Set<String> fingerprints = new HashSet<>();
    private int certificates;

    static String comparison(int samples, int unique) {
        if (samples < 2) return "可比证书不足两份";
        return samples + " 个地址 · " + (unique == 1 ? "站点证书相同"
                : unique + " 种站点证书，CDN 节点或证书轮换可能导致差异");
    }
    private static final int LIMIT = 1024 * 1024;
    private static long now() { return TimeUnit.NANOSECONDS.toMillis(System.nanoTime()); }

    NetLab(ConnectivityManager cm, HttpUrl url, boolean full, Sink sink) {
        this.cm = cm;
        net = cm.getActiveNetwork();
        this.url = url;
        this.full = full;
        this.sink = sink;
    }

    void cancel() {
        stopped = true;
        Call c = current;
        if (c != null) c.cancel();
    }

    boolean changed() { return net != null && !net.equals(cm.getActiveNetwork()); }
    private boolean valid() { return !stopped && !changed(); }

    void run() {
        try {
            if (net == null) { sink.finish("无可用网络"); return; }
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            LinkProperties props = cm.getLinkProperties(net);
            if (caps == null || props == null) { sink.finish("无法读取当前网络"); return; }
            boolean v6 = false;
            for (RouteInfo route : props.getRoutes())
                if (route.isDefaultRoute() && route.getDestination().getAddress() instanceof Inet6Address) v6 = true;
            String transport = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ? "VPN"
                    : caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi"
                    : caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "移动数据" : "其他网络";
            sink.row(transport, v6 ? "有 IPv6 默认路由" : "无 IPv6 默认路由", null, false);
            if (props.getHttpProxy() != null || cm.getDefaultProxy() != null) {
                sink.finish("检测到系统代理，已跳过直连诊断"); return;
            }
            if (!valid()) return;
            sink.progress("解析 " + url.host());
            long start = now();
            List<InetAddress> all = new ArrayList<>(new LinkedHashSet<>(Arrays.asList(net.getAllByName(url.host()))));
            long dns = now() - start;
            if (!valid()) return;
            if (all.isEmpty()) throw new UnknownHostException();
            StringBuilder list = new StringBuilder();
            for (InetAddress a : all) list.append(a instanceof Inet4Address ? "A     " : "AAAA  ")
                    .append(a.getHostAddress()).append('\n');
            sink.row("系统解析 · " + dns + " ms", list.toString().trim(), null, false);
            probe("系统顺序", all, false, true);
            if (full && valid()) {
                List<InetAddress> four = family(all, 4), six = family(all, 6);
                if (!four.isEmpty()) probe("仅 IPv4", four, false, false);
                else sink.row("IPv4 · 跳过", "系统未返回 IPv4 地址", null, false);
                if (v6 && !six.isEmpty()) probe("仅 IPv6", six, false, false);
                else sink.row("IPv6 · 跳过", v6 ? "系统未返回 IPv6 地址" : "无默认路由", null, false);
                if (url.isHttps()) probe("仅 HTTP/1.1", all, true, false);
                int count = 0;
                for (InetAddress a : all) {
                    if (!valid() || count == 8) break;
                    if (a instanceof Inet6Address && !v6) continue;
                    probe("逐 IP · " + (++count), Collections.singletonList(a), false, false, true);
                }
                if (count == 8 && all.size() > 8) sink.row("逐 IP 上限", "本轮最多单测 8 个地址", null, false);
            }
            if (valid()) {
                if (ipCount > 1) {
                    String summary = "逐 IP · " + ipCount + " 个地址，失败 " + ipFailed + " 个";
                    if (fastestAddress != null) summary += "\n本轮最快 " + fastestAddress + " · " + fastest + " ms";
                    if (ipCount - ipFailed > 1) summary += "，最慢 " + slowest + " ms";
                    if (url.isHttps()) summary += "\n" + comparison(certificates, fingerprints.size());
                    sink.row("地址对照", summary, null, ipFailed > 0);
                }
                sink.finish("完成 " + ok + " 次 · 失败 " + failed + " 次" + reuse);
            }
        } catch (UnknownHostException e) {
            sink.finish("系统解析失败 · 未找到地址");
        } catch (RuntimeException e) {
            sink.finish("诊断中止 · " + e.getClass().getSimpleName());
        } finally {
            if (!valid()) sink.finish(stopped ? "已停止" : "网络已切换，本轮停止");
        }
    }

    private void probe(String title, List<InetAddress> addresses, boolean h1, boolean repeat) {
        probe(title, addresses, h1, repeat, false);
    }

    private void probe(String title, List<InetAddress> addresses, boolean h1, boolean repeat, boolean singleAddress) {
        if (!valid()) return;
        // A separate pool per group prevents reuse from defeating address selection.
        OkHttpClient.Builder builder = new OkHttpClient.Builder().socketFactory(net.getSocketFactory())
                .proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
                .connectTimeout(12, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS)
                .callTimeout(30, TimeUnit.SECONDS).dns(host -> {
                    if (!host.equals(url.host())) throw new UnknownHostException();
                    return addresses;
                });
        if (h1) builder.protocols(Collections.singletonList(Protocol.HTTP_1_1));
        ConnectionPool pool = new ConnectionPool();
        builder.connectionPool(pool);
        // Reuse the TLS configuration as well as the pool across the two calls.
        OkHttpClient group = builder.build();
        Request req = new Request.Builder().url(url).build();
        try {
            for (int i = 0; i < (repeat ? 2 : 1) && valid(); i++) {
                String name = i == 0 ? title : "同池再请求";
                sink.progress(name + (addresses.size() == 1 ? " · " + addresses.get(0).getHostAddress() : ""));
                Trace trace = new Trace();
                Call call = group.newBuilder().eventListener(trace).build().newCall(req);
                current = call;
                if (!valid()) { current = null; return; }
                int count = 0;
                boolean error = false;
                Handshake handshake = null;
                try (Response response = call.execute()) {
                    handshake = response.handshake();
                    InputStream in = response.body().byteStream();
                    byte[] buf = new byte[8192];
                    while (count < LIMIT) {
                        int n = in.read(buf, 0, Math.min(buf.length, LIMIT - count));
                        if (n < 0) break;
                        count += n;
                    }
                    trace.line(count + " B" + (count == LIMIT ? " · 已达读取上限" : ""));
                } catch (IOException e) {
                    error = true;
                    String why = TlsInfo.failure(e);
                    if (!why.isEmpty() && trace.log.indexOf(why) < 0) trace.line(why);
                    trace.line(trace.stage + "失败 · " + e.getClass().getSimpleName());
                } finally { current = null; }
                if (!valid()) return;
                long elapsed = now() - trace.begin;
                TlsInfo info = TlsInfo.peer(handshake, "主动诊断 · " + url.host(), false);
                if (error) failed++; else ok++;
                if (i == 1 && !error) reuse = trace.reused ? " · 已复用连接" : " · 再次建连";
                if (singleAddress) {
                    ipCount++;
                    if (info != null && !info.fingerprint.isEmpty()) {
                        certificates++;
                        fingerprints.add(info.fingerprint);
                    }
                    if (error) ipFailed++;
                    else {
                        if (elapsed < fastest) {
                            fastest = elapsed;
                            fastestAddress = addresses.get(0).getHostAddress();
                        }
                        slowest = Math.max(slowest, elapsed);
                    }
                }
                if ("等待响应头".equals(trace.stage)) trace.wait += Math.max(0, trace.begin + elapsed - trace.sent);
                sink.row(name + "  ·  " + elapsed + " ms", trace.describe(elapsed), trace.phases(elapsed), error, info);
                if (error) return;
            }
        } finally { pool.evictAll(); }
    }

    static final class Trace extends EventListener {
        final long begin = now();
        long start, secure, sent, tcp, tls, wait;
        int attempts;
        boolean reused;
        String stage = "连接";
        final StringBuilder log = new StringBuilder();
        void line(String s) { log.append(s).append('\n'); }
        @Override public void connectStart(Call c, InetSocketAddress a, Proxy proxy) {
            start = now(); secure = 0; stage = "TCP";
            line("#" + (++attempts) + "  " + a.getAddress().getHostAddress());
        }
        @Override public void secureConnectStart(Call c) {
            secure = now(); tcp += secure - start; stage = "TLS";
        }
        @Override public void secureConnectEnd(Call c, Handshake h) {
            tls += now() - secure; stage = "协议协商";
            if (h != null) line(h.tlsVersion().javaName());
        }
        @Override public void connectFailed(Call c, InetSocketAddress a, Proxy proxy, Protocol p, IOException e) {
            long ms = now() - start;
            if (secure == 0) tcp += ms;
            else if ("TLS".equals(stage)) tls += now() - secure;
            String why = TlsInfo.failure(e);
            if (!why.isEmpty()) line(why);
            line(stage + " 阶段失败 · 尝试 " + ms + " ms · " + e.getClass().getSimpleName());
        }
        @Override public void connectionAcquired(Call c, Connection conn) {
            reused = attempts == 0;
            if (reused) line("已复用 · " + conn.route().socketAddress().getAddress().getHostAddress());
            else if (secure == 0) tcp += now() - start;
            if (attempts > 1) line("前一次连接失败，后续尝试成功");
            stage = "发送";
        }
        @Override public void requestHeadersEnd(Call c, Request r) { sent = now(); stage = "等待响应头"; }
        @Override public void responseHeadersEnd(Call c, Response r) {
            long end = now();
            wait += end - sent;
            stage = "读取";
            line(r.protocol() + " · HTTP " + r.code() + " · 收到响应头 " + (end - begin) + " ms");
        }
        long[] phases(long elapsed) { return new long[]{tcp, tls, wait, Math.max(0, elapsed - tcp - tls - wait)}; }
        String describe(long elapsed) {
            return log + "TCP " + tcp + "   TLS " + tls + "   等待 " + wait + "   其他 " + phases(elapsed)[3] + " ms";
        }
    }
}
