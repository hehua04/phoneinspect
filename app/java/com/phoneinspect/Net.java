package com.phoneinspect;

import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;

public class Net {

    public static final int MODE_INTERCEPT = 0;
    public static final int MODE_RECORD = 1;
    public static final int MODE_OFF = 2;

    public static final int PROTO_AUTO = 0;
    public static final int PROTO_H1 = 1;
    public static final int PROTO_H2 = 2;

    public static class Record {
        /**
         * 一条记录最终落在哪个出口。status=-1 曾经同时代表"没发请求""发了但没回填""真的失败"
         * 三种情况，界面只能一律显示 ERR · 未拦截，把失败原因也吞掉了。
         */
        public static final int KIND_INTERCEPTED = 0;    // 有状态码，内容由本工具回填
        public static final int KIND_SKIPPED_BEFORE = 1; // 没发请求（非 GET / 仅记录模式）
        public static final int KIND_SKIPPED_AFTER = 2;  // 发了、有状态码，但内容没回填
        public static final int KIND_FAILED = 3;         // 抛异常

        public static final int KIND_CANCELED = 4;       // 换页时主动终止

        /** 稳定 id，由 Store 分配；列表点击靠它反查，不受头插影响 */
        public long id = 0;
        public int kind = KIND_INTERCEPTED;
        /** 属于第几次页面导航，用来在列表里分段 */
        public int navId = 0;
        /** 这条请求发生在哪个页面上（不是请求自身的 URL） */
        public String pageUrl = "";
        public String method = "";
        public String url = "";
        public String requestHeaders = "";
        public String responseHeaders = "";
        public String chain = "";
        public String bodyPreview = "";
        public String mime = "";
        public String protocol = "";
        public String finalUrl = "";
        public String note = "";
        public int status = -1;
        public long cost = 0;
        public long size = 0;
        public boolean mainFrame = false;
        public long time = System.currentTimeMillis();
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

        public void addRecord(final Record r) {
            synchronized (records) {
                if (r.id == 0) r.id = ++recordSeq;
                records.add(0, r);
                while (records.size() > 400) records.remove(records.size() - 1);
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
                if (l.id == 0) l.id = ++logSeq;
                logs.add(0, l);
                while (logs.size() > 500) logs.remove(logs.size() - 1);
            }
            touch();
        }

        public void clearRecords() {
            synchronized (records) { records.clear(); }
        }

        /** 只通知界面重画，不新增记录（流式响应读完后补大小用） */
        public void touch() {
            main.post(() -> {
                if (listener != null) listener.run();
            });
        }

        /** 用户点了「继续访问」的 host:port，只在本次进程内有效 */
        public final java.util.Set<String> insecureHosts =
                java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

        public volatile String elementInfo = "";

        public void setElement(String text) {
            elementInfo = text == null ? "" : text;
        }

        public void clearLogs() {
            synchronized (logs) { logs.clear(); }
        }

        public int recordCount() {
            synchronized (records) { return records.size(); }
        }

        public int logCount() {
            synchronized (logs) { return logs.size(); }
        }
    }
}
