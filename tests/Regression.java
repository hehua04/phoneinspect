package com.phoneinspect;

import java.text.SimpleDateFormat;
import java.util.HashSet;
import java.util.Locale;
import java.util.TimeZone;

public final class Regression {
    private static final Net.Store store = Net.Store.get();
    private static int passed;

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        passed++;
    }

    private static void groups() {
        PanelAdapter adapter = new PanelAdapter(null);
        for (int page : new int[]{1, 2, 1, 2}) {
            Net.Record r = new Net.Record();
            r.navId = page;
            r.status = page == 1 ? 404 : 200;
            store.addRecord(r);
            Net.LogItem log = new Net.LogItem();
            log.navId = page;
            log.level = page == 1 ? "error" : "info";
            store.addLog(log);
        }
        for (int tab : new int[]{PanelAdapter.TAB_NET, PanelAdapter.TAB_LOG}) {
            adapter.setTab(tab);
            HashSet<Long> ids = new HashSet<>();
            for (int i = 0; i < adapter.getCount(); i++) ids.add(adapter.getItemId(i));
            check(adapter.getCount() == 6 && ids.size() == 6, "unique groups");
            check(adapter.getItemId(1) == 4 && adapter.getItemId(2) == 2
                    && adapter.getItemId(4) == 3 && adapter.getItemId(5) == 1, "order");
            if (tab == PanelAdapter.TAB_NET) adapter.setFilter("", PanelAdapter.FILTER_FAIL);
            else adapter.setLogFilter("", PanelAdapter.FILTER_FAIL);
            check(adapter.getCount() == 3 && adapter.visibleCount() == 2, "filtered groups");
        }
        adapter.setTab(PanelAdapter.TAB_NET);
        adapter.setFilter("absent", 0);
        check(adapter.visibleCount() == 0 && adapter.getCount() == 1, "hint");
        for (int i = 0; i < 401; i++) store.addRecord(new Net.Record());
        adapter.setFilter("", 0);
        check(store.recordCount() == 400 && adapter.getCount() == 401
                && adapter.recordFor(null, 400).id == 6, "unassigned and eviction");
    }

    private static void navigation() {
        Navigation n = new Navigation();
        String a = "https://example.test/1", b = "https://example.test/2";
        int first = n.request(a).id;
        n.setSource(first, "first");
        n.started(a, a);
        check(n.source().equals("first"), "source before start");
        long old = n.beginDom();
        n.append(old, "old");
        int second = n.request(b).id;
        n.started(a, b);
        check(n.beginDom() == 0, "ignore stale start");
        check(n.current().id == second, "preserve newest request");
        n.started(b, b);
        check(n.current().id == second, "match newest start");
        n.setSource(first, "late");
        check(n.source().isEmpty() && !n.finish(old, a), "late navigation");
        long dropped = n.beginDom(), latest = n.beginDom();
        n.append(dropped, "wrong");
        n.append(latest, "new");
        n.append(latest, "!");
        check(!n.finish(dropped, b) && n.finish(latest, b) && !n.finish(latest, b), "tickets");
        check(n.dom(b).equals("new!") && n.dom(a).isEmpty(), "URL");
        n.setSource(second, "second");
        n.request(b);
        n.started(b, b);
        check(n.dom(b).isEmpty() && n.source().isEmpty(), "reload");
        n.started(a, a);
        check(n.current().url.equals(a), "history");
        n.started("about:blank", "about:blank");
        check(n.current().id == 0 && n.source().isEmpty(), "home");
    }

    private static void logs() {
        int[] calls = {0};
        Runnable old = () -> calls[0] += 10, next = () -> calls[0]++;
        store.attach(old);
        store.attach(next);
        store.detach(old);
        store.touch();
        store.detach(next);
        store.touch();
        check(calls[0] == 1, "listener ownership");
        Net.LogItem l = new Net.LogItem();
        l.msg = new String(new char[Net.Store.MAX_LOG]).replace((char) 0, 'a');
        store.addLog(l);
        check(l.msg.endsWith("a"), "boundary");
        Net.LogItem big = new Net.LogItem();
        big.msg = l.msg + "more";
        store.addLog(big);
        check(big.msg.length() <= Net.Store.MAX_LOG && big.msg.contains("已截断"), "truncate");
        for (int i = 0; i < 500; i++) store.addLog(new Net.LogItem());
        check(store.logCount() == 500, "log count");
        SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US);
        df.setTimeZone(TimeZone.getTimeZone("UTC"));
        check(Net.exportPrefix(df, 123, 7).equals("[1970-01-01 00:00:00.123 +0000] [#7] "), "export");
    }

    private static void crashHandler() throws Exception {
        Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        try {
            int[] forwarded = {0};
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> forwarded[0]++);
            java.lang.reflect.Method install = MainActivity.class.getDeclaredMethod(
                    "installCrashHandler", android.content.Context.class);
            install.setAccessible(true);
            install.invoke(null, new Object[]{null});
            Thread.UncaughtExceptionHandler first = Thread.getDefaultUncaughtExceptionHandler();
            install.invoke(null, new Object[]{null});
            check(first == Thread.getDefaultUncaughtExceptionHandler(), "install once");
            first.uncaughtException(Thread.currentThread(), new Exception("test"));
            check(forwarded[0] == 1, "forward once");
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before);
        }
    }

    private static void cancelOnNavigation() throws Exception {
        java.util.concurrent.CountDownLatch arrived = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger hits = new java.util.concurrent.atomic.AtomicInteger();
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/slow", exchange -> {
            hits.incrementAndGet();
            arrived.countDown();
            try {
                release.await(5, java.util.concurrent.TimeUnit.SECONDS);
                exchange.sendResponseHeaders(200, -1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/slow";
            store.clearRecords();
            Navigation.Page page = store.navigation.request(url + "?page=1");
            java.util.concurrent.FutureTask<android.webkit.WebResourceResponse> slow =
                    new java.util.concurrent.FutureTask<>(() -> Replay.fetch(url, null, false,
                            store, Net.PROTO_AUTO, page.id, page.url));
            new Thread(slow).start();
            check(arrived.await(5, java.util.concurrent.TimeUnit.SECONDS), "request arrived");
            Replay.cancelBefore(page.id);
            Navigation.Page next = store.navigation.request(url + "?page=2");
            Replay.cancelBefore(next.id);
            android.webkit.WebResourceResponse response = slow.get(3, java.util.concurrent.TimeUnit.SECONDS);
            check(response != null && response.getStatusCode() == 204, "no native fallback");
            check(hits.get() == 1 && store.recordCount() == 1, "one call, one row");
            Net.Record record = store.records.get(0);
            check(record.kind == Net.Record.KIND_CANCELED && record.status == -1
                    && record.navId == page.id && record.pageUrl.equals(page.url), "old page, no fake status");
            PanelAdapter adapter = new PanelAdapter(null);
            adapter.setFilter("", PanelAdapter.FILTER_FAIL);
            check(adapter.visibleCount() == 0, "cancel is not a failure");
            release.countDown();
            check(Replay.fetch(url, null, false, store, Net.PROTO_AUTO, next.id, next.url)
                    .getStatusCode() == 200, "new page still loads");
            check(hits.get() == 2 && store.recordCount() == 2, "next page once");
        } finally {
            release.countDown();
            server.stop(0);
        }
    }

    private static String repeat(char c, int n) {
        char[] chars = new char[n];
        java.util.Arrays.fill(chars, c);
        return new String(chars);
    }

    private static void reader() {
        String text = repeat('a', 511) + "😀XY\r\n\nSecond\n";
        CodeDocument doc = new CodeDocument(text, CodeDocument.HTML, null);
        check(doc.count == 5 && doc.start(1) == 511 && doc.end(1) == 515, "CRLF and surrogate");
        check(doc.line(1) == 0 && doc.continuation(1) && doc.line(2) == 1, "logical lines");
        check(doc.find("a😀xy", false).get(510) && doc.find("a😀xy", true).isEmpty(), "boundary search");
        check(doc.find("", false).isEmpty() && doc.find("aa", true).cardinality() == 255, "nonoverlap");
        check(doc.rowAt(510) == 0 && doc.rowAt(511) == 1 && doc.rowAt(text.length()) == 4, "jump");
        String json = "{\"id\":1234567890123456789012345,\"id\":[true,null,{\"q\":\"},\\\"\"}],\"empty\":[]}";
        JsonLayout.Result formatted = JsonLayout.parse(json);
        check(formatted != null && formatted.text.replace(" ", "").replace("\n", "").equals(json),
                "preserve duplicate keys, numbers, string escapes");
        CodeDocument tree = new CodeDocument(formatted.text, CodeDocument.JSON, formatted.foldEnd);
        java.util.BitSet collapsed = new java.util.BitSet();
        collapsed.set(2);
        int[] visible = tree.visible(collapsed);
        check(visible.length == 5 && visible[3] == tree.foldEnd(2)+1, "fold child");
        collapsed.set(0);
        check(tree.visible(collapsed).length == 1, "fold root");
        check(tree.find("true", false).cardinality() == 1, "find folded value");
        for (String bad : new String[]{"", "[", "01", "false?", "{\"x\":}", "{\"x\":1,}", "[1,]",
                "\"\\q\"", "\"\\u1\"", "[NaN]", repeat('[', 200) + repeat(']', 200)}) {
            check(JsonLayout.parse(bad) == null, "reject malformed or excessive JSON");
        }
        String longLine = "<div class=\"" + repeat('x', 900) + "\">OK</div>\n<!-- note\nmore -->";
        CodeDocument html = new CodeDocument(longLine, CodeDocument.HTML, null);
        int[] ink = new int[longLine.length()];
        for (int i = 0; i < html.count; i++) {
            int base = html.start(i);
            html.color(i, (from, to, color) -> java.util.Arrays.fill(ink, base+from, base+to, color));
        }
        check(ink[0] == Syntax.TAG && ink[5] == Syntax.KEY && ink[640] == Syntax.VALUE
                && ink[longLine.length()-2] == Syntax.COMMENT, "multirow lexical state");
        for (String snippet : new String[]{"const n = 9;", "font-size: 10px;", "\"id\": 1", "Host: abc"}) {
            int lang = snippet.startsWith("const") ? CodeDocument.JS : snippet.startsWith("font")
                    ? CodeDocument.CSS : snippet.startsWith("Host") ? CodeDocument.HEADERS : CodeDocument.JSON;
            int[] first = {0};
            new CodeDocument(snippet, lang, null).color(0, (a, b, c) -> { if (a == 0) first[0] = c; });
            check(first[0] == (lang == CodeDocument.JS ? Syntax.WORD : Syntax.KEY), "color " + snippet);
        }
        check(CodeDocument.headerLayout("A: 1\nB: 12:34\nA: 2").equals("A:\n  1\nB:\n  12:34\nA:\n  2"), "headers");
        String big = "<html>" + repeat('x', 799985) + "needleEND";
        long begin = System.nanoTime();
        CodeDocument full = new CodeDocument(big, CodeDocument.HTML, null, true);
        check(full.prepareSyntax() && !full.prepareSyntax(), "deferred state built once");
        int offset = full.find("needle", false).nextSetBit(0);
        check(offset == big.length() - 9 && full.rowAt(offset) == full.count - 1, "long single line");
        check(full.count == 1563 && full.line(full.count - 1) == 0, "bounded rows");
        System.out.println("800k index + search (desktop JVM, ms): " + (System.nanoTime()-begin)/1000000);
    }

    private static void bodies() {
        store.clearRecords();
        java.nio.charset.Charset utf = java.nio.charset.StandardCharsets.UTF_8;
        check(Replay.decodePrefix("abc中文".getBytes(utf), 5, utf).equals("abc"), "UTF-8 byte limit");
        String limit = repeat('x', Net.Body.LIMIT);
        check(Net.Body.decoded(limit, limit.length()).complete, "exact body limit");
        check(!Net.Body.decoded(limit, limit.length()+1).complete, "above body limit");
        check(Net.Body.prefix("a😀b", 2).equals("a"), "preview surrogate");
        for (int i = 0; i < 10; i++) {
            Net.Record r = new Net.Record();
            r.body = Net.Body.decoded(limit, limit.length());
            store.addRecord(r);
        }
        Net.Record newest = store.records.get(0);
        check(newest.body.complete && !store.records.get(9).body.complete, "trim oldest");
        store.finishStream(newest, new Net.Body("abc", "sample", false));
        check(!newest.body.complete && newest.body.text.equals("abc"), "late stream");
        int size = 0;
        for (Net.Record r : store.records) size += r.body.text.length();
        check(size <= Net.Store.BODY_CHARS, "history budget");
        store.clearRecords();
    }

    public static void main(String[] args) throws Exception {
        crashHandler();
        groups();
        navigation();
        logs();
        cancelOnNavigation();
        reader();
        bodies();
        System.out.println("PASS: " + passed + " checks");
    }
}
