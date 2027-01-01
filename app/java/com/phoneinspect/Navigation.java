package com.phoneinspect;

/** 主文档在后台开始，WebView 页面回调在主线程，DOM 分片来自 JS 桥。 */
final class Navigation {
    static final class Page {
        final int id;
        final String url;

        Page(int id, String url) {
            this.id = id;
            this.url = url == null ? "" : url;
        }
    }

    private int sequence;
    private Page page = new Page(0, "");
    private boolean awaitingStart;
    private boolean awaitingCdp;

    // WebView and DevTools deliver the same main navigation on different threads.
    synchronized Page cdpRequest(String url) {
        if (awaitingCdp && page.url.equals(url)) {
            awaitingCdp = false;
            return page;
        }
        return request(url);
    }

    synchronized void cdpStarted(String url, String visibleUrl) {
        boolean first = !awaitingStart;
        started(url, visibleUrl);
        awaitingCdp = first && page.id != 0;
    }

    synchronized void endCdp() { awaitingCdp = false; }

    private String source = "";
    private String dom = "";
    private String domUrl = "";
    private long token;
    private StringBuilder chunks;

    synchronized Page current() { return page; }

    synchronized Page request(String url) {
        awaitingCdp = false;
        awaitingStart = true;
        return reset(++sequence, url);
    }

    // 内置主页、历史恢复等可能没有主文档拦截回调。
    synchronized void started(String url, String visibleUrl) {
        // 快速连跳时，上一页的开始回调可能晚于新请求。允许 WebView 自行跟随重定向。
        if (awaitingStart && !page.url.equals(url) && page.url.equals(visibleUrl)) return;
        if (!awaitingStart || isHome(url)) {
            reset(isHome(url) ? 0 : ++sequence, url);
        }
        awaitingStart = false;
    }

    private boolean isHome(String url) {
        return url == null || url.startsWith("about:") || url.startsWith("data:");
    }

    private Page reset(int id, String url) {
        page = new Page(id, id == 0 ? "" : url);
        source = dom = domUrl = "";
        chunks = null;
        return page;
    }

    synchronized void setSource(int id, String html) {
        if (id == page.id) source = html;
    }

    synchronized String source() { return source; }

    synchronized String dom(String url) {
        return domUrl.equals(url) ? dom : "";
    }

    synchronized long beginDom() {
        // 主文档请求已到，但旧文档的 JS 可能仍在运行。
        if (awaitingStart) return 0;
        dom = domUrl = "";
        chunks = new StringBuilder();
        return ++token;
    }

    synchronized void append(long ticket, String part) {
        if (ticket != token || chunks == null || part == null) return;
        int room = 900000 - chunks.length();
        chunks.append(part, 0, Math.min(room, part.length()));
    }

    synchronized boolean finish(long ticket, String href) {
        if (ticket != token || chunks == null || href == null) return false;
        dom = chunks.toString();
        domUrl = href;
        chunks = null;
        return true;
    }
}
