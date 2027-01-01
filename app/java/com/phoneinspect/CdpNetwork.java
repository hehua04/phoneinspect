package com.phoneinspect;

import android.util.Base64;

import java.io.IOException;
import java.net.Proxy;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/** One read-only Network session for the Activity's single WebView. */
final class CdpNetwork extends WebSocketListener {
    interface Listener {
        void ready();
        void failed(String reason);
        void busy();
    }

    private static final String HOST = "http://127.0.0.1";
    // WebView may count both raw bytes and decoded UTF-16 against its inspector budget.
    // This is independent of the smaller in-app text history and GET replay limits.
    private static final int RESOURCE_BUFFER = 4 * 1024 * 1024;
    private static final int TOTAL_BUFFER = 24 * 1024 * 1024;
    private static final int MAX_TEXT_BYTES = 2 * 1024 * 1024;
    private static final int POST_LIMIT = 64 * 1024;
    private static final int MAX_PENDING = 400;
    private boolean overflowReported;

    // Drop observations under pressure, never detach the session or change browser requests.
    private boolean makeRoom(boolean main) {
        if (running.size() + bodies.size() < MAX_PENDING) return true;
        if (!overflowReported) {
            overflowReported = true;
            store.main.post(() -> listener.busy());
        }
        if (!main) return false;
        for (Iterator<Flight> it = running.values().iterator(); it.hasNext();) {
            Flight old = it.next();
            if (old.r.mainFrame || old.events != null) continue;
            it.remove();
            streams.remove(old.streamId);
            if (old.r.body.pending) {
                old.body = new Net.Body("", "待采集请求已满，停止采集此响应", false);
                old.publish();
            }
            return true;
        }
        return false;
    }
    private static final int FRAME = 1, ENABLE = 2;
    private final Net.Store store;
    private final Object session = new Object();
    private final Listener listener;
    private final OkHttpClient client = new OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY).socketFactory(DevToolsSocket.FACTORY)
            .followRedirects(false).retryOnConnectionFailure(false)
            .readTimeout(4, TimeUnit.SECONDS).build();
    private final Map<String, Flight> running = new LinkedHashMap<>();
    private final Map<Integer, Flight> streams = new LinkedHashMap<>();
    private boolean streamUnsupported;
    private final Map<Integer, Flight> bodies = new LinkedHashMap<>();
    private final Map<String, Navigation.Page> pages = new LinkedHashMap<>();
    private final Map<String, Channel> channels = new LinkedHashMap<>();
    private final Runnable timeout = () -> fail("连接超时");
    private WebSocket socket;
    private boolean stopped;
    private String mainFrame;
    private int nextId = ENABLE;
    private int cookieId = -1;
    interface CookieReply { void accept(JSONArray cookies); }
    private CookieReply cookieReply;

    synchronized void cookies(String url, CookieReply reply) {
        if (stopped || socket == null) { store.main.post(() -> reply.accept(null)); return; }
        cookieId = ++nextId;
        cookieReply = reply;
        try {
            send(cookieId, "Network.getCookies", new JSONObject().put("urls", new JSONArray().put(url)));
        } catch (JSONException e) {
            cookieReply = null;
            store.main.post(() -> reply.accept(null));
        }
    }

    CdpNetwork(Net.Store store, Listener listener) {
        this.store = store;
        this.listener = listener;
    }

    void start() {
        store.main.postDelayed(timeout, 6000);
        client.newCall(new Request.Builder().url(HOST + "/json/list").build()).enqueue(new Callback() {
            @Override public void onFailure(Call c, IOException e) { fail("本机调试接口不可用"); }
            @Override public void onResponse(Call c, Response response) {
                try (Response r = response) {
                    if (!r.isSuccessful()) throw new IOException();
                    JSONArray list = new JSONArray(r.body().string());
                    String target = null;
                    for (int i = 0; i < list.length(); i++) {
                        JSONObject entry = list.getJSONObject(i);
                        if (!"page".equals(entry.optString("type"))) continue;
                        if (target != null) { fail("存在多个页面，无法确定目标"); return; }
                        target = entry.getString("id");
                    }
                    if (target == null || !target.matches("[a-zA-Z0-9_-]+")) {
                        fail("找不到当前页面"); return;
                    }
                    synchronized (CdpNetwork.this) {
                        if (!stopped) socket = client.newWebSocket(new Request.Builder()
                                .url(HOST + "/devtools/page/" + target).build(), CdpNetwork.this);
                    }
                } catch (Exception e) { fail("无法读取调试页面"); }
            }
        });
    }

    // WebView can omit loadingFailed for requests abandoned on a document swap.
    // Give in-flight CDP messages time to arrive. Never cancel the browser's request.
    private int committedPage;
    private final Runnable retireOld = this::retireOldFlights;

    synchronized void committed(int page) {
        if (stopped || page <= committedPage) return;
        committedPage = page;
        store.main.removeCallbacks(retireOld);
        store.main.postDelayed(retireOld, 5000);
    }

    private synchronized void retireOldFlights() {
        if (stopped) return;
        retire(running.values().iterator());
        retire(bodies.values().iterator());
    }

    private void retire(Iterator<Flight> flights) {
        while (flights.hasNext()) {
            Flight f = flights.next();
            if (f.r.navId >= committedPage) continue;
            flights.remove();
            streams.remove(f.streamId);
            if (f.events != null) f.endEvents("页面已切换，采集结束");
            else if (f.r.body.pending) {
                f.r.note = "页面已切换，未收到完整响应";
                f.r.size = f.bytes;
                f.body = new Net.Body("", f.r.note, false);
                f.publish();
            }
        }
    }

    synchronized void discardHistory() {
        for (Flight f : running.values()) if (f.scheduled) store.main.removeCallbacks(f.flush);
        for (Channel c : channels.values()) {
            c.closed = true;
            store.main.removeCallbacks(c);
        }
        running.clear();
        bodies.clear();
        streams.clear();
        channels.clear();
        overflowReported = false;
        store.clearRecords();
    }

    synchronized void stop() {
        if (stopped) return;
        stopped = true;
        store.main.removeCallbacks(retireOld);
        cookieReply = null;
        store.main.removeCallbacks(timeout);
        if (socket != null) socket.cancel();
        client.dispatcher().cancelAll();
        client.connectionPool().evictAll();
        for (Flight f : running.values()) f.interrupt();
        for (Flight f : bodies.values()) f.interrupt();
        for (Channel channel : channels.values()) channel.close("监听结束");
        channels.clear();
        running.clear();
        bodies.clear();
        streams.clear();
        pages.clear();
        store.navigation.endCdp();
    }

    private synchronized void fail(String why) {
        if (stopped) return;
        stop();
        store.main.post(() -> listener.failed(why));
    }

    @Override public void onFailure(WebSocket ws, Throwable e, Response r) { fail("调试连接中断"); }
    @Override public void onClosing(WebSocket ws, int code, String reason) { fail("页面调试已关闭"); }

    @Override public synchronized void onOpen(WebSocket ws, Response response) {
        if (stopped) { ws.cancel(); return; }
        socket = ws;
        try { send(FRAME, "Page.getFrameTree", new JSONObject()); }
        catch (JSONException e) { fail("初始化失败"); }
    }

    private void send(int id, String method, JSONObject args) throws JSONException {
        if (!socket.send(new JSONObject().put("id", id).put("method", method)
                .put("params", args).toString())) fail("发送失败");
    }

    @Override public synchronized void onMessage(WebSocket ws, String message) {
        if (stopped) return;
        try {
            JSONObject msg = new JSONObject(message);
            if (msg.has("id")) {
                reply(msg.getInt("id"), msg.optJSONObject("result"), msg.optJSONObject("error"));
                return;
            }
            JSONObject p = msg.optJSONObject("params");
            if (p == null) return;
            String id = p.optString("requestId");
            String method = msg.optString("method");
            if (method.startsWith("Network.webSocket")) {
                webSocket(method, id, p);
                return;
            }
            switch (method) {
                case "Network.requestWillBeSent": begin(id, p); break;
                case "Network.responseReceived":
                    Flight f = running.get(id);
                    if (f != null) {
                        if ("Preflight".equals(p.optString("type"))) f.r.preflight = true;
                        f.response(p.getJSONObject("response"));
                        f.r.cost = f.r.ttfbMs;
                        String type = p.optString("type");
                        if ("text/event-stream".equalsIgnoreCase(f.r.mime.split(";", 2)[0].trim())
                                && f.r.status == 200 && !"HEAD".equals(f.r.method)) {
                            f.events = new SseStream();
                            f.r.sse = true;
                            f.nativeEvents = "EventSource".equals(type);
                            if (!f.nativeEvents && streamUnsupported) f.events.warning = "内核不支持流式读取";
                        }
                        f.pending();
                        if ((f.r.sse || f.r.mainFrame || running.size() + bodies.size() <= 64)
                                && !f.nativeEvents && !streamUnsupported && f.streamId == 0 && Replay.isText(f.r.mime)
                                && !"HEAD".equals(f.r.method) && f.r.status != 204 && f.r.status != 304
                                && (f.r.sse || f.r.mainFrame || f.r.url.startsWith("blob:")
                                    || "XHR".equals(type) || "Fetch".equals(type))) {
                            f.streamId = ++nextId;
                            streams.put(nextId, f);
                            send(nextId, "Network.streamResourceContent", new JSONObject().put("requestId", id));
                        }
                    }
                    break;
                case "Network.eventSourceMessageReceived":
                    Flight source = running.get(id);
                    if (source != null && source.nativeEvents) {
                        source.r.cost = source.elapsed(p);
                        source.events.message(p.optString("eventName"), p.optString("eventId"),
                                p.optString("data"), source.elapsed(p));
                        source.schedule();
                    }
                    break;
                case "Network.dataReceived":
                    Flight data = running.get(id);
                    if (data != null) {
                        data.bytes += Math.max(0, p.optLong("dataLength"));
                        if (data.events != null) data.r.cost = data.elapsed(p);
                        if (data.events != null && !data.nativeEvents && p.has("data"))
                            data.chunk(p.optString("data"), data.elapsed(p));
                        if (data.prefix != null) data.prefix.add(p.optString("data"));
                    }
                    break;
                case "Network.loadingFinished": finish(id, p, false); break;
                case "Network.loadingFailed": finish(id, p, true); break;
                case "Inspector.detached": fail("调试已断开"); break;
                default: break;
            }
        } catch (JSONException e) { fail("调试协议不兼容"); }
    }

    private void reply(int id, JSONObject result, JSONObject error) throws JSONException {
        if (id == cookieId && cookieReply != null) {
            CookieReply reply = cookieReply;
            cookieReply = null;
            JSONArray cookies = result == null ? null : result.optJSONArray("cookies");
            store.main.post(() -> reply.accept(cookies));
        } else if (id == FRAME) {
            if (result == null) { fail("无法读取主框架"); return; }
            mainFrame = result.getJSONObject("frameTree").getJSONObject("frame").getString("id");
            send(ENABLE, "Network.enable", new JSONObject()
                    .put("maxPostDataSize", POST_LIMIT).put("maxResourceBufferSize", RESOURCE_BUFFER)
                    .put("maxTotalBufferSize", TOTAL_BUFFER));
        } else if (id == ENABLE) {
            if (result == null) { fail("内核不支持网络监听"); return; }
            store.main.removeCallbacks(timeout);
            store.main.post(listener::ready);
        } else {
            Flight stream = streams.remove(id);
            if (stream != null) {
                if (stream.events != null) {
                    if (result == null) {
                        stream.events.warning = "内核未提供流式数据";
                        stream.schedule();
                    } else stream.chunk(result.optString("bufferedData"), stream.r.ttfbMs);
                } else if (result != null) {
                    stream.prefix = new CdpPrefix();
                    stream.prefix.add(result.optString("bufferedData"));
                }
                if (error != null && error.optInt("code") == -32601) streamUnsupported = true;
                return;
            }
            Flight f = bodies.remove(id);
            if (f == null) return;
            if (f.events != null) {
                // A short Fetch response can finish before streamResourceContent is acknowledged.
                if (result != null && result.has("body")) {
                    String raw = result.optString("body");
                    f.events = new SseStream();
                    if (result.optBoolean("base64Encoded")) f.events.chunk(raw, f.r.cost);
                    else f.events.feed(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8), f.r.cost);
                    f.endEvents("结束后补读");
                } else f.endEvents("未取得流内容");
                return;
            }
            if (error != null) {
                f.body = Net.Body.missing(f.r, error.optString("message"));
            } else if (result != null && result.has("body")) {
                String text = result.optString("body");
                if (result.optBoolean("base64Encoded")) {
                    if (!Replay.isText(f.r.mime) && f.r.url.startsWith("blob:")) {
                        f.body = CdpPrefix.blob(text);
                        f.publish();
                        return;
                    }
                    try { text = new String(Base64.decode(text, Base64.DEFAULT), CdpPrefix.charset(f.encoding)); }
                    catch (IllegalArgumentException badData) {
                        f.body = new Net.Body("", "WebView 返回的 Base64 正文无法解码", false);
                        f.publish();
                        return;
                    }
                }
                f.body = Net.Body.observed(text);
            }
            f.publish();
        }
    }

    private void webSocket(String method, String id, JSONObject p) {
        if ("Network.webSocketCreated".equals(method)) {
            if (channels.size() >= 32) channels.remove(channels.keySet().iterator().next()).close("连接记录达到上限");
            Channel added = new Channel(p.optString("url"));
            Channel old = channels.put(id, added);
            if (old != null) old.close("连接已替换");
            added.update();
            return;
        }
        Channel c = channels.get(id);
        if (c == null) return;
        if (c.epoch != store.generation()) {
            channels.remove(id);
            c.close("记录已清空");
            return;
        }
        JSONObject res = p.optJSONObject("response");
        long elapsed = Math.max(0, Math.round((p.optDouble("timestamp", c.start) - c.start) * 1000));
        switch (method) {
            case "Network.webSocketWillSendHandshakeRequest":
                c.start = p.optDouble("timestamp", 0);
                JSONObject req = p.optJSONObject("request");
                if (req != null) c.r.requestHeaders = headers(req.optJSONObject("headers"));
                break;
            case "Network.webSocketHandshakeResponseReceived":
                if (res == null) return;
                c.r.responseHeaders = headers(res.optJSONObject("headers"));
                c.r.status = res.optInt("status", -1);
                c.r.cost = elapsed;
                c.state = c.r.status == 101 || c.r.status == 200 ? "已连接" : "握手异常";
                break;
            case "Network.webSocketFrameSent":
            case "Network.webSocketFrameReceived":
                if (res == null) return;
                c.messages.frame(method.endsWith("Sent"), res.optInt("opcode", -1),
                        res.optString("payloadData"), elapsed);
                break;
            case "Network.webSocketFrameError":
                c.r.kind = Net.Record.KIND_FAILED;
                c.messages.append("错误 ", p.optString("errorMessage"));
                c.state = "连接异常";
                break;
            case "Network.webSocketClosed":
                channels.remove(id);
                c.close("已关闭");
                return;
            default: return;
        }
        if (!c.scheduled) {
            c.scheduled = true;
            store.main.postDelayed(c, 350);
        }
    }

    private final class Channel implements Runnable {
        final Net.Record r = new Net.Record();
        final CdpMessages messages = new CdpMessages();
        final int epoch = store.generation();
        double start;
        boolean scheduled, closed;
        String state = "握手中";

        Channel(String url) {
            Navigation.Page page = store.navigation.current();
            r.navId = page.id;
            r.pageUrl = page.url;
            r.cdp = r.webSocket = true;
            r.kind = Net.Record.KIND_CDP;
            r.method = "WS";
            r.url = url;
            r.protocol = "WebSocket";
        }

        public void run() {
            synchronized (CdpNetwork.this) {
                scheduled = false;
                if (!closed) update();
            }
        }

        void close(String reason) {
            store.main.removeCallbacks(this);
            closed = true;
            state = reason;
            update();
        }

        void update() {
            r.note = state + " · " + messages.counts();
            r.body = messages.snapshot(state, !closed);
            store.addObserved(r, epoch);
        }
    }

    private void begin(String id, JSONObject p) throws JSONException {
        JSONObject req = p.getJSONObject("request");
        String url = req.optString("url");
        Flight prior = running.remove(id);
        JSONObject redirect = p.optJSONObject("redirectResponse");
        if (prior == null && redirect != null) return; // Cleared or skipped redirect chain.
        if (prior != null) streams.remove(prior.streamId);
        if (prior != null && redirect != null) {
            prior.response(redirect);
            prior.end(p);
            prior.body = new Net.Body("", "重定向响应不提供正文", false);
            prior.publish();
        }
        if (!url.startsWith("http://") && !url.startsWith("https://") && !url.startsWith("blob:")) return;
        String loader = p.optString("loaderId");
        boolean main = "Document".equals(p.optString("type")) && mainFrame.equals(p.optString("frameId"));
        Navigation.Page page = pages.get(loader);
        if (main && redirect == null) {
            page = store.navigation.cdpRequest(url);
            if (pages.size() >= 32) pages.remove(pages.keySet().iterator().next());
            pages.put(loader, page);
        }
        if (page == null) page = store.navigation.current();
        if (!makeRoom(main)) return;
        Flight f = new Flight();
        running.put(id, f);
        f.start = p.optDouble("timestamp", 0);
        Net.Record r = f.r;
        r.cdp = true;
        r.kind = Net.Record.KIND_CDP;
        r.url = url;
        r.method = req.optString("method");
        r.session = session;
        r.cdpId = id;
        JSONObject initiator = p.optJSONObject("initiator");
        if (initiator != null) r.initiatorId = initiator.optString("requestId");
        r.requestHeaders = headers(req.optJSONObject("headers"));
        r.preflight = preflight(r.method, p.optString("type"), r.requestHeaders);
        r.navId = page.id;
        r.pageUrl = page.url;
        r.mainFrame = main;
        r.time = Math.round(p.optDouble("wallTime", System.currentTimeMillis() / 1000.0) * 1000);
        if (req.has("postData")) f.payload(req.optString("postData"));
        // Do not fetch unbounded binary uploads via getRequestPostData.
        else if (req.optBoolean("hasPostData")) r.requestNotice = "内核未提供请求体或超过 64 KiB";
        if (main) {
            r.body = new Net.Body("", "WebView 正在等待响应头", false, true);
            store.addObserved(r, f.epoch);
        }
    }

    private void finish(String id, JSONObject p, boolean failed) throws JSONException {
        Flight f = running.remove(id);
        if (f == null) return;
        streams.remove(f.streamId);
        f.end(p);
        Net.Record r = f.r;
        if (failed) {
            r.kind = p.optBoolean("canceled") ? Net.Record.KIND_CANCELED : Net.Record.KIND_FAILED;
            r.note = p.optString("errorText", "加载失败");
            JSONObject cors = p.optJSONObject("corsErrorStatus");
            if (cors != null) {
                r.corsError = cors.optString("corsError");
                r.corsParam = Net.Body.prefix(cors.optString("failedParameter"), 256);
                r.note = "CORS · " + r.corsError;
            }
            String stage = r.status < 0 ? "未收到响应头" : "响应未读完";
            f.body = new Net.Body("", stage + " · " + r.note + " · " + Perf.ms(r.cost), false);
        } else if (f.events != null) {
            if (!f.nativeEvents && f.events.count == 0 && f.bytes > 0 && f.bytes <= MAX_TEXT_BYTES) {
                bodies.put(++nextId, f);
                send(nextId, "Network.getResponseBody", new JSONObject().put("requestId", id));
            } else f.endEvents("已结束");
            return;
        } else if (!"HEAD".equals(r.method) && r.status != 204 && r.status != 304) {
            if (!r.preflight && !Replay.isText(r.mime) && !r.url.startsWith("blob:")) f.body = new Net.Body("", "非文本响应，未读取正文 · " + r.mime, false);
            else if (r.size > MAX_TEXT_BYTES) f.body = new Net.Body("", "响应超过 2 MiB，跳过完整读取", false);
            else {
                Net.Body complete = f.prefix == null || r.mainFrame ? null : f.prefix.complete(r.size, f.encoding);
                if (complete != null) {
                    f.body = complete;
                    f.publish();
                    return;
                }
                f.body = Net.Body.missing(r, "");
                bodies.put(++nextId, f);
                send(nextId, "Network.getResponseBody", new JSONObject().put("requestId", id));
                return;
            }
        } else {
            f.body = new Net.Body("", r.method + " · HTTP " + r.status + " 不含响应正文", true);
        }
        if (f.events != null) f.endEvents(r.kind == Net.Record.KIND_CANCELED ? "连接已取消" : r.note);
        else f.publish();
    }

    static boolean preflight(String method, String type, String headers) {
        if ("Preflight".equals(type)) return true;
        if (!"OPTIONS".equalsIgnoreCase(method)) return false;
        for (String h : headers.split("\n")) {
            int colon = h.indexOf(':');
            if (colon > 0 && "Access-Control-Request-Method".equalsIgnoreCase(h.substring(0, colon).trim()))
                return true;
        }
        return false;
    }

    private static String headers(JSONObject h) {
        if (h == null) return "";
        StringBuilder out = new StringBuilder();
        for (Iterator<String> keys = h.keys(); keys.hasNext();) {
            String key = keys.next();
            out.append(key).append(": ").append(h.optString(key)).append('\n');
        }
        return Net.Body.prefix(out.toString(), POST_LIMIT);
    }

    private final class Flight {
        final Net.Record r = new Net.Record();
        final int epoch = store.generation();
        double start;
        long bytes;
        int streamId;
        CdpPrefix prefix;
        SseStream events;
        boolean nativeEvents, scheduled;
        final Runnable flush = () -> {
            synchronized (CdpNetwork.this) {
                scheduled = false;
                if (!stopped && events != null && epoch == store.generation()) pending();
            }
        };

        long elapsed(JSONObject p) {
            return Math.max(0, Math.round((p.optDouble("timestamp", start) - start) * 1000));
        }

        void chunk(String encoded, long ms) {
            int before = events.count;
            events.chunk(encoded, ms);
            if (before != events.count || !events.warning.isEmpty()) schedule();
        }

        void schedule() {
            if (!scheduled && epoch == store.generation()) {
                scheduled = true;
                store.main.postDelayed(flush, 300);
            }
        }

        void endEvents(String state) {
            store.main.removeCallbacks(flush);
            r.size = bytes;
            r.note = "SSE · " + events.count + " 条 · " + state;
            body = events.snapshot(state, false);
            events = null;
            r.body = body;
            store.addObserved(r, epoch);
        }
        String encoding = "";
        Net.Body body = new Net.Body("", "", true);

        void pending() {
            if (events != null) {
                r.note = "SSE · " + events.count + " 条 · 接收中";
                r.size = bytes;
                r.body = events.snapshot("接收中", true);
            } else r.body = new Net.Body("", "已收到响应头，正在等待正文", false, true);
            store.addObserved(r, epoch);
        }

        void interrupt() {
            if (events != null) { endEvents("监听结束"); return; }
            if (r.body.pending) {
                Net.Body interrupted = new Net.Body("", "CDP 已断开，正文未采集完成", false);
                store.finishStream(r, prefix == null ? interrupted : prefix.recover(interrupted, encoding));
            }
        }

        void payload(String text) {
            r.requestBody = Net.Body.prefix(text, POST_LIMIT);
            r.requestNotice = text.length() > POST_LIMIT ? "仅保留前 64 Ki 字符"
                    : r.requestHeaders.toLowerCase(java.util.Locale.US).contains("multipart/form-data")
                    ? "仅展示内核提供的表单数据，可能省略文件内容" : "";
        }

        void response(JSONObject res) {
            r.status = res.optInt("status", -1);
            r.mime = res.optString("mimeType");
            encoding = res.optString("charset");
            r.protocol = res.optString("protocol");
            r.browserTls = TlsInfo.browser(res.optJSONObject("securityDetails"), res.optString("securityState", "未知"));
            r.responseHeaders = headers(res.optJSONObject("headers"));
            r.reused = res.optBoolean("connectionReused");
            r.remoteAddress = res.optString("remoteIPAddress");
            JSONObject t = res.optJSONObject("timing");
            if (t == null) return;
            r.dnsMs = span(t, "dnsStart", "dnsEnd");
            r.tlsMs = span(t, "sslStart", "sslEnd");
            r.tcpMs = Math.max(0, span(t, "connectStart", "connectEnd") - r.tlsMs);
            double end = t.optDouble("receiveHeadersEnd", -1);
            double sent = t.optDouble("sendEnd", -1);
            if (sent >= 0 && end >= sent) r.waitMs = Math.round(end - sent);
            if (end >= 0) r.ttfbMs = Math.max(0, Math.round((t.optDouble("requestTime", start) - start) * 1000 + end));
        }

        void end(JSONObject p) {
            r.size = bytes;
            r.cost = Math.max(0, Math.round((p.optDouble("timestamp", start) - start) * 1000));
            r.wireSize = Math.max(0, p.optLong("encodedDataLength"));
        }

        void publish() {
            if (!stopped) {
                if (prefix != null && body.text.isEmpty() && (!body.complete || bytes > 0)) {
                    if (body.complete) body = new Net.Body("", "内核返回空正文", false);
                    body = prefix.recover(body, encoding);
                }
                r.body = body;
                store.addObserved(r, epoch);
            }
        }
    }

    private static long span(JSONObject t, String from, String to) {
        double a = t.optDouble(from, -1), b = t.optDouble(to, -1);
        return a < 0 || b <= a ? 0 : Math.round(b - a);
    }
}
