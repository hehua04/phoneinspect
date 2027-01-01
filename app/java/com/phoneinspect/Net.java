package com.phoneinspect;

import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;

public class Net {

    public static final int MODE_INTERCEPT = 0;
    public static final int MODE_RECORD = 1;
    public static final int MODE_OFF = 2;
    public static final int MODE_CDP = 3;

    public static final int PROTO_AUTO = 0;
    public static final int PROTO_H1 = 1;
    public static final int PROTO_H2 = 2;

    public static class Record implements Cloneable {
        // Body and string fields are immutable; a later stream update replaces the reference.
        Record snapshot() {
            try { return (Record) super.clone(); }
            catch (CloneNotSupportedException impossible) { throw new AssertionError(impossible); }
        }

        /**
         * 一条记录最终落在哪个出口。status=-1 曾经同时代表"没发请求""发了但没回填""真的失败"
         * 三种情况，界面只能一律显示 ERR · 未拦截，把失败原因也吞掉了。
         */
        public static final int KIND_INTERCEPTED = 0;    // 有状态码，内容由本工具回填
        public static final int KIND_SKIPPED_BEFORE = 1; // 没发请求（非 GET / 仅记录模式）
        public static final int KIND_SKIPPED_AFTER = 2;  // 发了、有状态码，但内容没回填
        public static final int KIND_FAILED = 3;         // 抛异常

        public static final int KIND_CANCELED = 4;
        public static final int KIND_CDP = 5;       // 换页时主动终止

        /** 稳定 id，由 Store 分配；列表点击靠它反查，不受头插影响 */
        public long id = 0;
        int captureEpoch = -1;
        public int kind = KIND_INTERCEPTED;
        /** 属于第几次页面导航，用来在列表里分段 */
        public int navId = 0;
        /** 这条请求发生在哪个页面上（不是请求自身的 URL） */
        public String pageUrl = "";
        public String method = "";
        public String url = "";
        public String requestHeaders = "";
        public boolean cdp, webSocket, preflight;
        boolean sse;
        Object session;
        String cdpId = "", initiatorId = "", corsError = "", corsParam = "";
        volatile TlsInfo browserTls;
        okhttp3.Handshake handshake;
        boolean tlsException;
        String tlsHost = "";
        public String requestBody = "";
        public String requestNotice = "";
        public String responseHeaders = "";
        public String chain = "";
        public volatile Body body = new Body("", "", false);
        public String mime = "";
        public String protocol = "";
        public String finalUrl = "";
        public String note = "";
        public int status = -1;
        /** 总耗时，毫秒；从发起重放到响应体读完，流式响应在关闭时补全 */
        public volatile long cost = 0;
        /** 分阶段耗时，毫秒；多跳重定向时为各跳之和 */
        public long dnsMs = 0;
        public long tcpMs = 0;
        public long tlsMs = 0;
        /** 从发起请求到收到响应头（各跳之和） */
        public long ttfbMs = 0;
        /** CDP sendEnd → receiveHeadersEnd，排除建连，不含请求发送。 */
        public long waitMs = -1;
        public String remoteAddress = "";
        /** 网络实际读到的字节数（压缩后），与 size 的解压后字节数对照 */
        public long wireSize = 0;
        /** 是否复用了已有连接（没有新建连接） */
        public boolean reused = false;
        public long size = 0;
        public boolean mainFrame = false;
        public long time = System.currentTimeMillis();
    }

    /** Immutable snapshots also keep open detail views consistent while older bodies are trimmed. */
    static final class Body {
        static final int LIMIT = 512 * 1024;
        final String text, notice;
        final boolean complete, pending;
        Body(String text, String notice, boolean complete) {
            this(text, notice, complete, false);
        }
        Body(String text, String notice, boolean complete, boolean pending) {
            this.pending = pending;
            this.text = text;
            this.notice = notice;
            this.complete = complete;
        }
        static Body decoded(String text, int bytes) {
            if (bytes <= LIMIT && text.length() <= LIMIT) return new Body(text, "", true);
            return new Body(prefix(text, LIMIT), "超过 512 KiB，仅保留开头部分", false);
        }
        // CDP sends decoded Unicode. A byte count from the wire is not the size of the stored String.
        static final int CDP_CHARS = 1024 * 1024;
        static Body observed(String text) {
            if (text.length() <= CDP_CHARS) return new Body(text, "", true);
            return new Body(prefix(text, CDP_CHARS), "长文本仅保留前 1,048,576 个 UTF-16 单元", false);
        }

        static Body missing(Record r, String error) {
            if (r.preflight) return new Body("", "CORS 预检请求，WebView 未提供响应正文", false);
            return missing(error);
        }

        static Body missing(String error) {
            String reason;
            if (error.contains("evicted")) reason = "WebView 已从调试缓存移除正文";
            else if (error.contains("No resource with given identifier"))
                reason = "WebView 已找不到这次请求，可能已换页";
            else if (error.contains("No data found")) reason = "WebView 没有保存这次请求的正文";
            else reason = "WebView 无法提供正文";
            return new Body("", reason + (error.isEmpty() ? "" : " · " + prefix(error, 160)), false);
        }

        static String prefix(String s, int cap) {
            int end = Math.min(cap, s.length());
            if (end > 0 && Character.isHighSurrogate(s.charAt(end - 1))) end--;
            return s.substring(0, end);
        }
    }

    public static class LogItem {
        public long id = 0;
        public int navId = 0;
        public String pageUrl = "";
        public String level = "log";
        public String msg = "";
        public long time = System.currentTimeMillis();
    }

    public static String exportPrefix(java.text.DateFormat clock, long time, int navId) {
        return "[" + clock.format(new java.util.Date(time)) + "] [#" + navId + "] ";
    }

    public static class Store {

        private static Store INSTANCE;

        public static synchronized Store get() {
            if (INSTANCE == null) INSTANCE = new Store();
            return INSTANCE;
        }

        public final Handler main = new Handler(Looper.getMainLooper());
        public final List<Record> records = new ArrayList<Record>();
        public final List<LogItem> logs = new ArrayList<LogItem>();
        // 注册、解绑和调用都在主线程，旧 Activity 销毁时不能解绑新实例。
        private Runnable listener;

        public void attach(Runnable callback) { listener = callback; }

        public void detach(Runnable callback) {
            if (listener == callback) listener = null;
        }

        private long recordSeq = 0;
        private long logSeq = 0;
        public final Navigation navigation = new Navigation();
        /** 最近几次导航的页面性能数据，仅存内存 */
        public final Perf.Book perf = new Perf.Book();

        // A late CDP reply must not repopulate a cleared network panel.
        private volatile int generation;
        private volatile long netRevision, logRevision;
        long netRevision() { return netRevision; }
        long logRevision() { return logRevision; }
        int generation() { return generation; }

        void addObserved(Record r, int epoch) {
            synchronized (records) {
                if (generation != epoch) return;
                if (r.mainFrame && r.mime.contains("html") && !r.body.text.isEmpty() && r.kind == Record.KIND_CDP
                        && (r.body.complete || r.body.text.length() == Body.CDP_CHARS))
                    navigation.setSource(r.navId, r.body.text);
                if (r.id == 0) addRecord(r);
                else {
                    netRevision++;
                    trimBodies();
                    touch();
                }
            }
        }

        public void addRecord(final Record r) {
            synchronized (records) {
                if (r.captureEpoch >= 0 && r.captureEpoch != generation) return;
                netRevision++;
                if (r.id == 0) r.id = ++recordSeq;
                records.add(0, r);
                while (records.size() > 400) records.remove(records.size() - 1);
                trimBodies();
            }
            touch();
        }

        static final int BODY_CHARS = 4 * 1024 * 1024;
        // Two bytes per UTF-16 unit. For CDP, budget 1/16 of the heap, clamped to 8–24 MiB.
        static int cdpBudget(long heapBytes) {
            return (int) Math.max(BODY_CHARS, Math.min(12L * 1024 * 1024, heapBytes / 32));
        }

        private void trimBodies() {
            int chars = 0;
            boolean observed = false;
            for (Record r : records) {
                chars += r.body.text.length() + r.requestBody.length();
                observed |= r.cdp;
            }
            int limit = observed ? cdpBudget(Runtime.getRuntime().maxMemory()) : BODY_CHARS;
            if (chars <= limit) return;

            // Keep the two most recent CDP documents until other payloads have been trimmed.
            Record first = null, second = null;
            for (Record r : records) {
                if (!r.cdp || !r.mainFrame || r.body.text.length() <= 2048) continue;
                if (first == null) first = r;
                else { second = r; break; }
            }
            for (int pass = 0; pass < 2 && chars > limit; pass++) {
                for (int i = records.size() - 1; i >= 0 && chars > limit; i--) {
                    Record r = records.get(i);
                    if ((r == first || r == second) != (pass == 1)) continue;
                    if (r.requestBody.length() > 2048) {
                        String prefix = Body.prefix(r.requestBody, 2048);
                        chars -= r.requestBody.length() - prefix.length();
                        r.requestBody = prefix;
                        r.requestNotice = "历史记录内存达到上限，仅保留开头部分";
                    }
                    String text = r.body.text;
                    if (chars <= limit || text.length() <= 2048) continue;
                    String keep = Body.prefix(text, 2048);
                    chars -= text.length() - keep.length();
                    r.body = new Body(keep, "历史记录内存达到上限，仅保留开头部分", false, r.body.pending);
                }
            }
        }

        void finishStream(Record r, Body body) {
            synchronized (records) {
                if (r.captureEpoch >= 0 && r.captureEpoch != generation) return;
                r.body = body;
                netRevision++;
                trimBodies();
            }
            touch();
        }

        public static final int MAX_LOG = 16384;

        public void addLog(final LogItem l) {
            if (l.msg.length() > MAX_LOG) {
                String suffix = "…（已截断，原长 " + l.msg.length() + " 字符）";
                int end = MAX_LOG - suffix.length();
                if (Character.isHighSurrogate(l.msg.charAt(end - 1))) end--;
                l.msg = l.msg.substring(0, end) + suffix;
            }
            synchronized (logs) {
                logRevision++;
                if (l.id == 0) l.id = ++logSeq;
                logs.add(0, l);
                while (logs.size() > 500) logs.remove(logs.size() - 1);
            }
            touch();
        }

        public void clearRecords() {
            synchronized (records) { generation++; netRevision++; records.clear(); }
        }

        /** 只通知界面重画，不新增记录（流式响应读完后补大小用） */
        private final java.util.concurrent.atomic.AtomicBoolean queued = new java.util.concurrent.atomic.AtomicBoolean();
        private final Runnable dispatch = () -> {
            queued.set(false);
            if (listener != null) listener.run();
        };

        public void touch() {
            // Throttle before crossing threads. A burst gets one callback even while the UI is busy.
            if (queued.compareAndSet(false, true)) main.postDelayed(dispatch, 200);
        }

        /** 用户点了「继续访问」的 host:port，只在本次进程内有效 */
        public final java.util.Set<String> insecureHosts =
                java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

        public volatile String elementInfo = "";

        public void setElement(String text) {
            elementInfo = text == null ? "" : text;
        }

        public void clearLogs() {
            synchronized (logs) { logRevision++; logs.clear(); }
        }

        public int recordCount() {
            synchronized (records) { return records.size(); }
        }

        public int logCount() {
            synchronized (logs) { return logs.size(); }
        }
    }
}
