package com.phoneinspect;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/**
 * 页面性能：里程碑、资源分类、重放耗时排行和瀑布条。
 * 纯 Java，不依赖 Android，可在 JVM 回归测试里直接调用。
 */
public final class Perf {
    private Perf() { }

    /** 瀑布图最多画出的条数，避免长页面一次画几百行 */
    public static final int BAR_LIMIT = 60;

    private static final String[] KINDS = {
            "文档", "脚本", "样式", "图片", "字体", "媒体", "数据", "其他"
    };

    public static final class Resource {
        public String url = "";
        public String initiator = "";
        public double startMs;
        public double durationMs;
        public long transfer;
        public long encoded;
        public long decoded;
        public double[] timing;
    }

    static final class Sample {
        final double duration, start;
        final String name;

        Sample(double duration, double start, String name) {
            this.duration = duration;
            this.start = start;
            this.name = name;
        }

        public String toString() {
            return ms(duration) + "  " + name + "  @" + ms(start);
        }
    }

    static final class RuntimeStats {
        int count = -1, interactions = -1;
        boolean estimated;
        double total, blocking;
        final List<Sample> slowest = new ArrayList<Sample>();
        Sample inp;

        void appendTo(StringBuilder sb) {
            sb.append("\n运行时（交互后点「刷新」更新）\n  INP  ");
            if (interactions < 0) sb.append("当前内核不支持或采集不可用");
            else {
                sb.append(inp == null ? "暂无有效样本" : inp.toString());
                sb.append("\n  交互次数  ").append(estimated ? "约 " : "").append(interactions);
            }
            sb.append("\n  长任务  ");
            if (count < 0) sb.append("当前内核不支持或采集不可用");
            else {
                sb.append(count).append(" 次");
                if (count > 0) sb.append(" · 共 ").append(ms(total))
                        .append("\n  超出每次 50 ms 的累计时间  ").append(blocking == 0 ? "0 ms" : ms(blocking));
                if (!slowest.isEmpty()) sb.append("\n  最慢任务（耗时 / 来源 / 开始时间）");
                for (Sample sample : slowest) sb.append("\n    ").append(sample);
            }
            sb.append('\n');
        }
    }

    /** 一次导航的性能数据：原生回调时间 + 从页面 Performance API 取到的指标 */
    public static final class Metrics {
        public int navId;
        public String url = "";
        /** onPageStarted 的墙钟时间，用于和请求记录 rec.time 对齐 */
        public long startedWall = 0;
        public long finishedWall = 0;
        /** onPageStarted → onPageFinished，单调时钟毫秒；-1 表示尚未结束 */
        public double nativeLoadMs = -1;
        /** JS performance.timeOrigin（epoch 毫秒）；0 表示未取得 */
        public double originMs = 0;
        public double ttfbMs = -1;
        public double domInteractiveMs = -1;
        public double dclMs = -1;
        public double loadMs = -1;
        public double fcpMs = -1;
        public double lcpMs = -1;
        public double cls = -1;
        public double responseEndMs = -1;
        public boolean js;
        RuntimeStats runtime = new RuntimeStats();
        double[] documentTiming;
        /** 页面报告的资源条目总数；resources 最多保留前 300 条 */
        public int resourceTotal;
        public long collectedWall;
        public final List<Resource> resources = new ArrayList<Resource>();

        /** 瀑布图的时间零点：优先用页面的 navigationStart，退回原生 onPageStarted */
        public double waterfallOrigin() {
            return originMs > 0 ? originMs : startedWall;
        }
    }

    public static final class Category {
        public final String name;
        public int count;
        public long bytes;
        public long wire;
        public long costMs;

        Category(String name) { this.name = name; }
    }

    /** 瀑布图里的一行 */
    public static final class Bar {
        public String label = "";
        public String kind = "";
        public double startMs;
        public double durationMs;
        String url;
        Net.Record record;
        Resource resource;
        boolean replay;
        double replayMs;

        double phaseSpan() { return replayMs > 0 ? replayMs : durationMs; }
        final List<Phase> phases = new ArrayList<Phase>();

        private void phase(int index, double from, double to) {
            double begin = Math.max(0, from);
            double end = Math.min(phaseSpan(), to);
            if (end > begin) phases.add(new Phase(index, begin, end));
        }

        // Resource Timing 的绝对时间戳转为条内偏移，空隙保留为灰色。
        void browserTiming(double[] t) {
            if (t == null) return;
            double dns = t[0], dnsEnd = t[1], connect = t[2], tls = t[3], connected = t[4];
            double request = t[5], response = t[6], end = t[7];
            if (response <= 0) return; // 跨域未公开计时
            if (dns >= startMs) phase(0, dns - startMs, dnsEnd - startMs);
            if (connect >= startMs) {
                boolean secure = tls > 0 && tls >= connect && tls <= connected;
                phase(1, connect - startMs, (secure ? tls : connected) - startMs);
                if (secure) phase(2, tls - startMs, connected - startMs);
            }
            if (request > 0) phase(3, request - startMs, response - startMs);
            phase(4, response - startMs, end - startMs);
        }

        void replayTiming(Net.Record r, boolean replayOnly) {
            replay = replayOnly;
            record = r;
            replayMs = r.cost;
            phases.clear();
            // 重放 TTFB 已包含 DNS、TCP 和 TLS，多跳时按阶段合并。
            if (r.ttfbMs <= 0) return;
            double dns = Math.min(r.ttfbMs, r.dnsMs);
            double tcp = Math.min(r.ttfbMs, dns + r.tcpMs);
            double tls = Math.min(r.ttfbMs, tcp + r.tlsMs);
            phase(0, 0, dns);
            phase(1, dns, tcp);
            phase(2, tcp, tls);
            phase(3, tls, r.ttfbMs);
            phase(4, r.ttfbMs, replayMs);
        }

        String description() {
            StringBuilder sb = new StringBuilder(url);
            sb.append(replay ? (record.cdp ? "\n\nCDP 计时" : "\n\n重放计时（按阶段汇总）") : "\n\n浏览器计时")
                    .append("\n开始  ").append(startMs == 0 ? "0 ms" : ms(startMs))
                    .append("\n总计  ").append(ms(durationMs));
            if (resource != null && resource.transfer > 0)
                sb.append("\n传输  ").append(bytes(resource.transfer));
            if (!replay && replayMs > 0)
                sb.append("\n分色按重放耗时占比 · 重放总计  ").append(ms(replayMs));
            if (phases.isEmpty()) sb.append("\n未提供分阶段计时");
            for (Phase part : phases) sb.append('\n').append(PHASE_NAMES[part.index])
                    .append("  ").append(ms(part.end - part.begin));
            return sb.toString();
        }
    }

    static final String[] PHASE_NAMES = {"DNS", "连接", "TLS", "请求与等待", "读取响应"};

    static final class Phase {
        final int index;
        final double begin, end;

        Phase(int index, double begin, double end) {
            this.index = index;
            this.begin = begin;
            this.end = end;
        }
    }

    /**
     * 按导航编号保存最近若干页的性能数据。记录和日志只在内存里，
     * 这里同样不落盘；只保留最近 12 次导航，避免无限增长。
     */
    public static final class Book {
        private static final int MAX_PAGES = 12;
        private final LinkedHashMap<Integer, Metrics> pages = new LinkedHashMap<Integer, Metrics>();

        public synchronized Metrics begin(int navId, String url, long wallMs) {
            Metrics m = new Metrics();
            m.navId = navId;
            m.url = url == null ? "" : url;
            m.startedWall = wallMs;
            pages.remove(navId);
            pages.put(navId, m);
            while (pages.size() > MAX_PAGES) {
                Integer first = pages.keySet().iterator().next();
                pages.remove(first);
            }
            return m;
        }

        public synchronized Metrics get(int navId) { return pages.get(navId); }

        public synchronized int size() { return pages.size(); }

        public synchronized void nativeFinished(int navId, long wallMs, double loadMs) {
            Metrics m = pages.get(navId);
            if (m == null) return;
            m.finishedWall = wallMs;
            m.nativeLoadMs = loadMs;
        }

        /** 合并页面侧采集的指标，保留原生回调记录的时间 */
        public synchronized void applyJs(int navId, Metrics parsed) {
            Metrics m = pages.get(navId);
            if (m == null || parsed == null) return;
            m.js = true;
            if (parsed.originMs > 0) m.originMs = parsed.originMs;
            m.ttfbMs = parsed.ttfbMs;
            m.domInteractiveMs = parsed.domInteractiveMs;
            m.dclMs = parsed.dclMs;
            m.loadMs = parsed.loadMs;
            m.fcpMs = parsed.fcpMs;
            m.lcpMs = parsed.lcpMs;
            m.cls = parsed.cls;
            m.runtime = parsed.runtime;
            m.documentTiming = parsed.documentTiming;
            m.responseEndMs = parsed.responseEndMs;
            m.resourceTotal = parsed.resourceTotal;
            m.collectedWall = parsed.collectedWall;
            m.resources.clear();
            m.resources.addAll(parsed.resources);
        }

        public synchronized void clear() { pages.clear(); }
    }

    // ---- 分类 ----

    public static String kindOf(Net.Record r) {
        String u = r.finalUrl != null && r.finalUrl.length() > 0 ? r.finalUrl : r.url;
        return kindOf(r.mime, r.mainFrame, u);
    }

    public static String kindOf(String mime, boolean mainFrame, String url) {
        if (mainFrame) return "文档";
        String m = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        String ext = extOf(url);
        if (m.contains("text/html") || m.contains("xhtml") || "html".equals(ext) || "htm".equals(ext)) return "文档";
        if (m.contains("javascript") || m.contains("ecmascript") || "js".equals(ext) || "mjs".equals(ext)) return "脚本";
        if (m.contains("text/css") || "css".equals(ext)) return "样式";
        if (m.startsWith("image/") || isExt(ext, "png", "jpg", "jpeg", "gif", "webp", "svg", "ico", "avif", "bmp")) return "图片";
        if (m.startsWith("font/") || m.contains("font") || isExt(ext, "woff", "woff2", "ttf", "otf", "eot")) return "字体";
        if (m.startsWith("audio/") || m.startsWith("video/") || m.contains("event-stream")
                || isExt(ext, "mp4", "webm", "mp3", "m4a", "ogg")) return "媒体";
        if (m.contains("json") || m.contains("xml") || m.contains("urlencoded")) return "数据";
        return "其他";
    }

    private static boolean isExt(String ext, String... names) {
        if (ext == null || ext.length() == 0) return false;
        for (int i = 0; i < names.length; i++) if (ext.equals(names[i])) return true;
        return false;
    }

    static String extOf(String url) {
        if (url == null) return "";
        String s = url;
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        int h = s.indexOf('#');
        if (h >= 0) s = s.substring(0, h);
        int slash = s.lastIndexOf('/');
        int dot = s.lastIndexOf('.');
        if (dot < 0 || dot < slash) return "";
        String e = s.substring(dot + 1).toLowerCase(Locale.ROOT);
        return e.length() > 6 ? "" : e;
    }

    private static String initiatorKind(String initiator, String url) {
        String s = initiator == null ? "" : initiator.toLowerCase(Locale.ROOT);
        if (s.equals("script")) return "脚本";
        if (s.equals("css")) return "样式";
        if (s.equals("img") || s.equals("image")) return "图片";
        if (s.equals("xmlhttprequest") || s.equals("fetch") || s.equals("beacon")) return "请求";
        if (s.equals("iframe") || s.equals("frame") || s.equals("navigation")) return "文档";
        if (s.equals("video") || s.equals("audio")) return "媒体";
        return kindOf("", false, url);
    }

    /** 只统计指定导航编号的记录，按固定顺序返回非空分类 */
    public static List<Category> categorize(List<Net.Record> records, int navId) {
        LinkedHashMap<String, Category> map = new LinkedHashMap<String, Category>();
        for (int i = 0; i < KINDS.length; i++) map.put(KINDS[i], new Category(KINDS[i]));
        if (records != null) {
            for (int i = 0; i < records.size(); i++) {
                Net.Record r = records.get(i);
                if (r == null || r.navId != navId) continue;
                Category c = map.get(kindOf(r));
                if (c == null) c = map.get("其他");
                c.count++;
                c.bytes += r.size;
                c.wire += r.wireSize;
                if (r.cost > 0) c.costMs += r.cost;
            }
        }
        List<Category> out = new ArrayList<Category>();
        for (int i = 0; i < KINDS.length; i++) {
            Category c = map.get(KINDS[i]);
            if (c.count > 0) out.add(c);
        }
        return out;
    }

    /** 重放耗时最长的前 limit 条，只包含有时耗（cost > 0）的记录 */
    public static List<Net.Record> slowest(List<Net.Record> records, int navId, int limit) {
        List<Net.Record> out = new ArrayList<Net.Record>();
        if (records == null) return out;
        for (int i = 0; i < records.size(); i++) {
            Net.Record r = records.get(i);
            if (r != null && r.navId == navId && r.cost > 0) out.add(r);
        }
        Collections.sort(out, new Comparator<Net.Record>() {
            public int compare(Net.Record a, Net.Record b) {
                return Long.compare(b.cost, a.cost);
            }
        });
        if (limit >= 0 && out.size() > limit) return new ArrayList<Net.Record>(out.subList(0, limit));
        return out;
    }

    // ---- 瀑布数据 ----

    /** 页面侧采集到了 navigation / resource timing 时优先用浏览器视角的条目 */
    static boolean jsBars(Metrics m) {
        return m != null && m.js && (m.responseEndMs > 0 || m.ttfbMs > 0 || !m.resources.isEmpty());
    }

    public static int barTotal(Metrics m, List<Net.Record> recs) {
        if (m == null) return 0;
        if (jsBars(m)) return 1 + m.resources.size();
        int n = 0;
        if (recs != null) {
            for (int i = 0; i < recs.size(); i++) {
                Net.Record r = recs.get(i);
                if (r != null && r.navId == m.navId && r.cost > 0) n++;
            }
        }
        return n;
    }

    /**
     * 瀑布条：优先用页面自己的资源计时（三种模式都能采集，反映用户真实等待）；
     * 没有页面指标时退回重放层的请求记录（只有拦截 GET 才有耗时）。
     */
    public static List<Bar> bars(Metrics m, List<Net.Record> recs) {
        List<Bar> out = new ArrayList<Bar>();
        if (m == null) return out;
        if (jsBars(m)) {
            Bar doc = new Bar();
            doc.label = "文档 " + shortName(m.url);
            doc.kind = "文档";
            doc.startMs = 0;
            doc.durationMs = m.responseEndMs > 0 ? m.responseEndMs : Math.max(m.ttfbMs, 0);
            doc.url = m.url;
            doc.browserTiming(m.documentTiming);
            out.add(doc);
            for (int i = 0; i < m.resources.size(); i++) {
                Resource r = m.resources.get(i);
                Bar b = new Bar();
                b.url = r.url;
                b.resource = r;
                b.label = shortName(r.url);
                b.kind = initiatorKind(r.initiator, r.url);
                b.startMs = Math.max(0, r.startMs);
                b.durationMs = Math.max(0, r.durationMs);
                b.browserTiming(r.timing);
                out.add(b);
            }
        } else if (recs != null) {
            double origin = m.waterfallOrigin();
            for (int i = 0; i < recs.size(); i++) {
                Net.Record r = recs.get(i);
                if (r == null || r.navId != m.navId || r.cost <= 0) continue;
                Bar b = new Bar();
                String u = r.finalUrl != null && r.finalUrl.length() > 0 ? r.finalUrl : r.url;
                b.label = shortName(u);
                b.kind = kindOf(r);
                b.startMs = Math.max(0, r.time - origin);
                b.durationMs = r.cost;
                b.url = u;
                b.replayTiming(r, true);
                out.add(b);
            }
        }
        Collections.sort(out, new Comparator<Bar>() {
            public int compare(Bar a, Bar b) {
                return Double.compare(a.startMs, b.startMs);
            }
        });
        // 同一 URL 重复出现时不能仅凭 URL 确认对应的网络记录。
        if (jsBars(m) && recs != null) {
            for (int i = 0; i < Math.min(BAR_LIMIT, out.size()); i++) {
                Bar bar = out.get(i);
                if (bar.resource != null && m.resourceTotal > 300) continue;
                boolean duplicate = false;
                for (Bar other : out) {
                    if (other != bar && (other.resource == null) == (bar.resource == null)
                            && bar.url.equals(other.url)) { duplicate = true; break; }
                }
                if (duplicate) continue;
                for (Net.Record r : recs) {
                    if (r == null || r.navId != m.navId || r.mainFrame != (bar.resource == null)) continue;
                    if (!bar.url.equals(r.url) && !bar.url.equals(r.finalUrl)) continue;
                    if (bar.record != null) { bar.record = null; break; }
                    bar.record = r;
                }
                // WebView 将拦截层等待也算作读取。保留浏览器时间轴，按重放各阶段占比分色。
                Net.Record matched = bar.record;
                if (matched != null && matched.kind == Net.Record.KIND_INTERCEPTED
                        && matched.ttfbMs > 0 && matched.cost > 0
                        && (matched.body == null || !matched.body.pending)) {
                    bar.replayTiming(matched, false);
                }
            }
        }
        if (out.size() > BAR_LIMIT) return new ArrayList<Bar>(out.subList(0, BAR_LIMIT));
        return out;
    }

    // ---- 文本 ----

    public static String ms(double v) {
        if (v < 0) return "—";
        if (v < 1) return "<1 ms";
        if (v < 1000) return Math.round(v) + " ms";
        return String.format(Locale.US, "%.2f s", v / 1000.0);
    }

    public static String bytes(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(Locale.US, "%.1f KB", b / 1024.0);
        return String.format(Locale.US, "%.2f MB", b / 1048576.0);
    }

    static String shortName(String url) {
        if (url == null) return "";
        String s = url;
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        int h = s.indexOf('#');
        if (h >= 0) s = s.substring(0, h);
        int scheme = s.indexOf("://");
        int start = scheme >= 0 ? scheme + 3 : 0;
        int slash = s.indexOf('/', start);
        String tail = slash >= 0 && slash < s.length() - 1 ? s.substring(slash + 1) : s.substring(start);
        if (tail.length() == 0) tail = s;
        if (tail.length() > 48) tail = tail.substring(0, 47) + "…";
        return tail;
    }

    private static String shortUrl(String url, int max) {
        if (url == null) return "";
        if (url.length() <= max) return url;
        return url.substring(0, max - 1) + "…";
    }

    private static String padRight(String s, int width) {
        StringBuilder sb = new StringBuilder(s == null ? "" : s);
        while (sb.length() < width) sb.append(' ');
        return sb.toString();
    }

    /** 单条请求的分阶段耗时，用于详情页和导出 */
    public static String recordTimingText(Net.Record r) {
        if (r == null) return "";
        if (r.ttfbMs <= 0 && r.cost <= 0) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("── 耗时 ──\n");
        sb.append("总计  ").append(r.ttfbMs <= 0 && r.cost <= 0 ? "—" : ms(r.cost));
        if (r.body != null && r.body.pending) sb.append("（流式传输中，进度会继续更新）");
        sb.append('\n');
        if (r.ttfbMs > 0) {
            if (r.dnsMs > 0) sb.append("  DNS        ").append(ms(r.dnsMs)).append('\n');
            if (r.tcpMs > 0 || r.tlsMs > 0) {
                sb.append("  建立连接   ").append(ms(r.tcpMs + r.tlsMs));
                if (r.tlsMs > 0) sb.append("（含 TLS ").append(ms(r.tlsMs)).append("）");
                sb.append('\n');
            }
            if (r.reused) sb.append("  连接复用   是\n");
            if (r.cdp && r.waitMs >= 0)
                sb.append("  发送后等待 ").append(ms(r.waitMs)).append('\n');
            sb.append(r.cdp ? "  首字节累计 " : "  等待首字节 ").append(ms(r.ttfbMs)).append('\n');
            sb.append("  读取响应   ").append(ms(Math.max(0, r.cost - r.ttfbMs))).append('\n');
            if (r.wireSize > 0) {
                sb.append("  传输       ").append(bytes(r.wireSize));
                if (r.size > 0 && r.size != r.wireSize) sb.append(" → 解压 ").append(bytes(r.size));
                sb.append('\n');
            }
            if (r.note != null && r.note.indexOf("流式") >= 0) {
                sb.append("  注：流式响应的总耗时在内容读取结束时才完整。\n");
            }
        }
        return sb.toString();
    }

    /** 性能面板和导出共用的文本报告 */
    public static String pageReport(Metrics m, List<Net.Record> recs) {
        StringBuilder sb = new StringBuilder();
        boolean cdp = false;
        if (recs != null) for (Net.Record r : recs)
            if (r != null && r.navId == m.navId && r.cdp) { cdp = true; break; }
        sb.append("页面  ").append(m.url).append('\n');
        sb.append("加载  ");
        if (m.nativeLoadMs >= 0) {
            sb.append(ms(m.nativeLoadMs)).append("（onPageStarted → onPageFinished）");
        } else {
            if (m.js && m.loadMs > 0) sb.append(ms(m.loadMs)).append("（页面 load）");
            else sb.append("加载中…");
        }
        int n = recs == null ? 0 : recs.size();
        sb.append(" · 记录 ").append(n).append(" 条\n");

        if (m.js) {
            sb.append("\n里程碑（页面 Performance API）\n");
            sb.append("  首字节 TTFB       ").append(ms(m.ttfbMs)).append('\n');
            Net.Record main = mainRecord(recs, m.navId);
            if (main != null && main.ttfbMs > 0) {
                sb.append("    拦截模式下响应由本工具回填，页面 TTFB 偏小；主文档重放首字节 ")
                        .append(ms(main.ttfbMs)).append("、总耗时 ").append(ms(main.cost)).append('\n');
            }
            sb.append("  DOMInteractive    ").append(ms(m.domInteractiveMs)).append('\n');
            sb.append("  DOMContentLoaded  ").append(ms(m.dclMs)).append('\n');
            if (m.fcpMs >= 0) sb.append("  首次绘制 FCP      ").append(ms(m.fcpMs)).append('\n');
            if (m.lcpMs >= 0) sb.append("  最大内容 LCP      ").append(ms(m.lcpMs)).append('\n');
            sb.append("  load              ").append(ms(m.loadMs)).append('\n');
            if (m.cls >= 0) sb.append("  布局偏移 CLS      ").append(String.format(Locale.US, "%.3f", m.cls)).append('\n');
            m.runtime.appendTo(sb);
        } else {
            sb.append("\n里程碑  尚未取得页面指标（等待加载完成，或点右上角「刷新」）\n");
        }

        if (m.js && !m.resources.isEmpty()) {
            long tr = 0, dec = 0;
            for (int i = 0; i < m.resources.size(); i++) {
                tr += m.resources.get(i).transfer;
                dec += m.resources.get(i).decoded;
            }
            sb.append("\n资源（浏览器条目）\n");
            sb.append("  数量        ").append(m.resourceTotal).append(" 个");
            if (m.resourceTotal > m.resources.size()) {
                sb.append("（明细保留前 ").append(m.resources.size()).append(" 个）");
            }
            sb.append('\n');
            sb.append("  传输 / 解压 ");
            if (tr == 0 && dec == 0) {
                sb.append("页面未提供（拦截模式下 WebView 不报告条目大小）");
            } else {
                sb.append(bytes(tr)).append(" / ").append(bytes(dec));
            }
            sb.append('\n');
        }

        List<Category> cats = categorize(recs, m.navId);
        if (!cats.isEmpty()) {
            sb.append("\n分类（当前页记录，解压后大小）\n");
            for (int i = 0; i < cats.size(); i++) {
                Category c = cats.get(i);
                sb.append("  ").append(padRight(c.name, 4)).append(' ')
                        .append(c.count).append(" 个 · ").append(bytes(c.bytes));
                if (c.costMs > 0) sb.append(cdp ? " · 请求 " : " · 重放 ").append(ms(c.costMs));
                sb.append('\n');
            }
        }

        List<Net.Record> top = slowest(recs, m.navId, 5);
        if (!top.isEmpty()) {
            sb.append(cdp ? "\n请求耗时 Top " : "\n重放耗时 Top ").append(top.size()).append('\n');
            for (int i = 0; i < top.size(); i++) {
                Net.Record r = top.get(i);
                String u = r.finalUrl != null && r.finalUrl.length() > 0 ? r.finalUrl : r.url;
                sb.append("  ").append(i + 1).append(". ").append(padRight(ms(r.cost), 8))
                        .append(' ').append(padRight(bytes(r.size), 8))
                        .append(' ').append(shortUrl(u, 70)).append('\n');
            }
        }

        int totalBars = barTotal(m, recs == null ? Collections.<Net.Record>emptyList() : recs);
        if (totalBars > 0) {
            sb.append("\n瀑布  ").append(jsBars(m) ? "浏览器资源计时" : cdp ? "请求记录计时" : "重放记录计时")
                    .append(" · 共 ").append(totalBars).append(" 条");
            if (totalBars > BAR_LIMIT) sb.append("（画前 ").append(BAR_LIMIT).append(" 条）");
            sb.append('\n');
            sb.append("  点行查看详情 · 紫 DNS · 蓝 连接 · 粉 TLS · 橙 等待 · 绿 读取 · 灰 其他或未知\n");
        }

        if (cdp) sb.append("\n提示：CDP 记录来自 WebView，主文档在收到响应头前即可查看。CLS 为简化累计值。\n");
        else sb.append("\n提示：已匹配的拦截请求按重放耗时占比分色，条长仍为页面计时。拦截模式下页面 TTFB 偏小、资源条目不报大小；耗时含调试层开销；"
                + "流式响应读取结束后才有完整耗时；CLS 为简化累计值。\n");
        return sb.toString();
    }

    private static Net.Record mainRecord(List<Net.Record> recs, int navId) {
        if (recs == null) return null;
        for (int i = 0; i < recs.size(); i++) {
            Net.Record r = recs.get(i);
            if (r != null && r.navId == navId && !r.cdp && r.mainFrame && r.ttfbMs > 0) return r;
        }
        return null;
    }
}
