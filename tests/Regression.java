package com.phoneinspect;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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
        adapter.releaseRows();
        check(adapter.getCount() == 0, "release hidden panel");
        adapter.notifyDataSetChanged();
        check(adapter.visibleCount() == 2, "restore filtered rows");
        adapter.setFilter("absent", 0);
        check(adapter.visibleCount() == 0 && adapter.getCount() == 1, "hint");
        for (int i = 0; i < 401; i++) store.addRecord(new Net.Record());
        adapter.setFilter("", 0);
        check(store.recordCount() == 400 && adapter.getCount() == 401
                && adapter.recordFor(null, 400).id == 6, "unassigned and eviction");
    }

    private static void storage() {
        StorageData.Item item = new StorageData.Item("Token", "private-value", "example.org · HttpOnly", -1);
        check(item.matches("token") && item.matches("httponly") && item.matches("example.org"),
                "storage filter keys and cookie attributes");
        check(!item.matches("private-value"), "filter ignores hidden values");
        check(new StorageData.Item("", null, "", 0).label().contains("空键名"), "empty storage key");
        check(StorageData.expires(true, -1).equals("会话结束")
                && StorageData.expires(false, 1).equals("1970-01-01 00:00:01 UTC"), "cookie expiry UTC");
    }

    private static void preview6() {
        SseStream stream = new SseStream();
        byte[] bytes = ("\ufeff: ping\r\nid: 3\r\nevent: tick\r\ndata: 中文\r\ndata: next\r\n\r\n"
                + "data: again\r\rdata: unfinished").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        for (byte b : bytes) stream.feed(new byte[]{b}, 42);
        Net.Body live = stream.snapshot("live", true);
        check(stream.count == 2 && live.pending && live.text.contains("tick · id 3\n中文\nnext")
                && live.text.contains("message · id 3\nagain") && !live.text.contains("unfinished"),
                "SSE UTF8 splits, CRLF, comments, id persistence, EOF");
        SseStream split = new SseStream();
        split.chunk("ZGF0YTog", 1);
        split.chunk("YQoK", 2);
        check(split.count == 1 && split.snapshot("", false).text.contains("\na\n"), "fetch chunks");
        split.chunk("!!!", 3);
        check(!split.warning.isEmpty(), "invalid SSE chunk");
        stream.message("hello", "id", repeat('a', 10000), 0);
        check(stream.snapshot("", false).text.contains("截断"), "SSE truncation");
        for (int i = 0; i < 105; i++) stream.message("", "", "value" + i, i);
        Net.Body finalBody = stream.snapshot("done", false);
        check(!finalBody.pending && !finalBody.text.contains("tick") && finalBody.notice.contains("移除较早 8 条"),
                "bounded SSE history");
        Net.Record r = new Net.Record();
        r.url = "https://user:pass@example.org/demo?query=secret#fragment";
        r.method = "PUT";
        r.cdpId = "1";
        r.session = new Object();
        r.corsError = "PreflightMissingAllowOriginHeader";
        check(Cors.visible(r) && Cors.report(r).contains("缺少 Access-Control-Allow-Origin"), "native CORS error");
        Net.Record pre = new Net.Record();
        pre.session = r.session;
        pre.url = r.url;
        pre.method = "OPTIONS";
        pre.preflight = true;
        pre.status = 200;
        pre.cdpId = "2";
        pre.initiatorId = "1";
        pre.requestHeaders = "origin: https://a.example\nAccess-Control-Request-Method: PUT";
        pre.responseHeaders = "Access-Control-Allow-Origin: https://b.example";
        store.clearRecords();
        store.addRecord(pre);
        store.addRecord(r);
        check(Cors.report(pre).contains("不匹配") && Cors.related(r).contains("OPTIONS  HTTP 200")
                && Cors.related(pre).contains("关联请求"), "CORS association by initiator");
        pre.session = new Object();
        check(Cors.related(r).isEmpty(), "do not guess across CDP sessions");
        check(Cors.reason("HeaderDisallowedByPreflightResponse").contains("Allow-Headers")
                && Cors.reason("MethodDisallowedByPreflightResponse").contains("Allow-Methods"), "preflight reasons");
        check(Har.url(r.url, false).toString().equals("https://example.org/demo")
                && Har.url(r.url, true).toString().equals("https://example.org/demo?query=secret"), "HAR URL privacy");
        check(!Har.allowed("Cookie", false) && !Har.allowed("Set-Cookie", false)
                && !Har.allowed("aUthorization", false) && !Har.allowed("X-secret", false)
                && Har.allowed("Content-Type", false) && Har.allowed("Cookie", true), "HAR headers");
        r.cost = 140; r.ttfbMs = 100; r.tcpMs = 20; r.tlsMs = 30; r.dnsMs = 10; r.waitMs = 35;
        check(java.util.Arrays.equals(Har.timings(r), new long[]{10,50,30,5,35,40}), "HAR ssl included in connect");
        Net.Record blob = new Net.Record();
        blob.url = "blob:https://example.org/id";
        store.addRecord(blob);
        List<Net.Record> copy = Har.snapshot(store);
        r.url = "";
        check(copy.size() == 2 && !copy.get(1).url.isEmpty(), "HTTP-only snapshot");
        store.clearRecords();
    }

    private static void preview5() throws Exception {
        Net.Record r = new Net.Record();
        r.method = "POST";
        r.url = "https://user:passwd@example.org/api?token=secret#unused";
        r.requestHeaders = "Accept: application/json\nContent-Type: application/json\n"
                + "Authorization: Bearer auth\nCookie: sid=cookie\nX-Token: private\nHost: other\nContent-Length: 3";
        r.requestBody = "@hello 'world'";
        String safe = CurlCommand.build(r, false);
        check(safe.contains("https://example.org/api'") && safe.contains("Content-Type")
                && !safe.contains("secret") && !safe.contains("auth") && !safe.contains("private")
                && !safe.contains("cookie") && !safe.contains("hello"), "curl private fields omitted");
        String full = CurlCommand.build(r, true);
        check(full.contains("token=secret") && full.contains("Authorization: Bearer auth")
                && full.contains("Cookie: sid=cookie") && !full.contains("passwd") && !full.contains("unused")
                && !full.contains("Content-Length") && !full.contains("Host:"), "curl opt-in data");
        check(full.contains("--data-raw '@hello '\\''world'\\'''"), "curl shell quoting");
        r.requestNotice = "truncated";
        check(!CurlCommand.build(r, true).contains("--data"), "omit truncated payload");
        r.requestNotice = "";
        r.requestHeaders = "Content-Type: multipart/form-data";
        check(!CurlCommand.canIncludeBody(r), "omit multipart");
        r.method = "HEAD";
        r.requestBody = "";
        check(CurlCommand.build(r, false).contains("--head"), "curl HEAD");
        r.url = "blob:https://example.org/id";
        check(!CurlCommand.supported(r), "no blob curl");
        check(TlsInfo.validity(2, 3, 1).contains("尚未") && TlsInfo.validity(2, 3, 4).contains("过期")
                && TlsInfo.validity(1, 86400001, 1).contains("1 天"), "expiry boundaries");
        javax.net.ssl.SSLHandshakeException failure = new javax.net.ssl.SSLHandshakeException("handshake");
        failure.initCause(new java.security.cert.CertificateExpiredException());
        check(TlsInfo.failure(failure).contains("过期"), "nested expiry");
        check(NetLab.comparison(2, 1).contains("相同") && NetLab.comparison(2, 2).contains("差异")
                && NetLab.comparison(1, 1).contains("不足"), "compare certificates");
        javax.net.ssl.TrustManagerFactory tm = javax.net.ssl.TrustManagerFactory.getInstance(
                javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm());
        tm.init((java.security.KeyStore) null);
        java.security.cert.X509Certificate[] roots =
                ((javax.net.ssl.X509TrustManager) tm.getTrustManagers()[0]).getAcceptedIssuers();
        okhttp3.Handshake h = okhttp3.Handshake.get(okhttp3.TlsVersion.TLS_1_2,
                okhttp3.CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256,
                java.util.Arrays.asList(roots[0], roots[1]), java.util.Collections.emptyList());
        TlsInfo info = TlsInfo.peer(h, "test", true);
        check(info.details.contains("未验证身份") && info.fingerprint.length() == 95, "TLS exception and SHA-256");
        check(new ArrayList<>(java.security.cert.CertificateFactory.getInstance("X.509")
                .generateCertificates(new java.io.ByteArrayInputStream(info.pem.getBytes("US-ASCII"))))
                .equals(h.peerCertificates()), "PEM chain round trip");
    }

    private static void lab() throws Exception {
        check(NetLab.root("https://EXAMPLE.org:8443/demo?private=true#id").toString()
                .equals("https://example.org:8443/"), "diagnostics preserve port, strip path and query");
        check(NetLab.root("example.org").toString().equals("https://example.org/"), "diagnostic default HTTPS");
        check(NetLab.root("http://[::1]:8080/test").toString().equals("http://[::1]:8080/"), "IPv6 literal");
        check(NetLab.root("file:///abc") == null && NetLab.root("blob:https://example.org/file") == null
                && NetLab.root("https://user:pw@example.org") == null && NetLab.root("about:blank") == null,
                "unsupported targets and credentials");
        java.net.InetAddress v4 = java.net.InetAddress.getByName("127.0.0.1");
        java.net.InetAddress v6 = java.net.InetAddress.getByName("::1");
        check(NetLab.family(java.util.Arrays.asList(v6, v4), 4).get(0).equals(v4)
                && NetLab.family(java.util.Arrays.asList(v4, v6), 6).size() == 1, "address families");
        Net.Record record = new Net.Record();
        record.cdp = true;
        record.url = "https://example.org/sensitive";
        record.requestHeaders = "Authorization: secret";
        record.remoteAddress = "127.0.0.1";
        String ref = NetLab.reference(record);
        check(ref.contains("127.0.0.1") && !ref.contains("sensitive") && !ref.contains("secret"), "safe reference");
        check(CdpNetwork.preflight("OPTIONS", "Preflight", "")
                && CdpNetwork.preflight("OPTIONS", "Other", "Origin: test\naccess-control-request-method: POST"),
                "preflight type and header");
        check(!CdpNetwork.preflight("OPTIONS", "Fetch", "X-Note: Access-Control-Request-Method:")
                && !CdpNetwork.preflight("GET", "Fetch", "Access-Control-Request-Method: GET"), "ordinary requests");
        record.preflight = true;
        check(Net.Body.missing(record, "No resource with given identifier").notice.contains("预检"), "preflight notice");
    }

    private static void cdp() {
        CdpMessages ws = new CdpMessages();
        ws.frame(true, 1, "ping", 12);
        ws.frame(false, 2, "YWJj", 15);
        Net.Body live = ws.snapshot("已连接", true);
        check(live.pending && live.text.contains("+12 ms ↑ 发送 ping")
                && live.text.contains("↓ 接收 二进制 Base64 YWJj"), "WS directions and binary");
        for (int i = 0; i < 100; i++) ws.frame(false, 1, "msg" + i, i);
        Net.Body closed = ws.snapshot("关闭", false);
        check(!closed.pending && !closed.text.contains("ping") && closed.notice.contains("移除较早 2 条")
                && live.text.contains("ping"), "WS rolling snapshots");
        for (int i = 0; i < 15; i++) ws.frame(true, 1, repeat('x', 9000), i);
        Net.Body capped = ws.snapshot("", true);
        check(capped.text.length() <= 65536 && capped.text.contains("截断"), "WS cap");
        CdpPrefix prefix = new CdpPrefix();
        Net.Body missing = Net.Body.missing("evicted");
        check(prefix.recover(missing, "") == missing, "empty stream");
        prefix.add("5A==");
        check(prefix.complete(1, "UTF-8") == null, "partial UTF8");
        prefix.add("uK0=");
        check(prefix.complete(3, "utf-8").text.equals("中"), "complete streamed UTF8");
        check(prefix.complete(4, "utf-8") == null && prefix.complete(3, "") == null
                && prefix.complete(3, "gbk") == null, "prefer WebView on ambiguous stream");
        Net.Body backup = prefix.recover(missing, "unknown-encoding");
        check(!backup.complete && backup.text.equals("中") && backup.notice.contains("移除"), "split UTF8 stream");
        Net.Body valid = Net.Body.observed("full");
        check(prefix.recover(valid, "") == valid, "prefer original body");
        prefix.add(java.util.Base64.getEncoder().encodeToString(repeat('a', 70000).getBytes()));
        check(prefix.complete(65534, "") == null, "sealed stream");
        check(prefix.recover(missing, "").text.length() == 65534, "stream byte limit");
        check(CdpPrefix.blob("YWJj").complete && !CdpPrefix.blob(repeat('a', 70000)).complete, "binary blob cap");

        Navigation n = new Navigation();
        String url = "https://test.example/";
        n.cdpStarted(url, url);
        int first = n.current().id;
        check(n.cdpRequest(url).id == first, "WebView starts before CDP");
        int reload = n.cdpRequest(url).id;
        n.cdpStarted(url, url);
        check(reload != first && n.current().id == reload, "CDP starts before WebView");
        store.clearRecords();
        Net.Record r = new Net.Record();
        r.cdp = true; r.kind = Net.Record.KIND_CDP; r.navId = reload;
        r.status = 201; r.cost = 111; r.ttfbMs = 100; r.mainFrame = true;
        int epoch = store.generation();
        store.addObserved(r, epoch);
        r.body = new Net.Body("ok", "", true);
        store.addObserved(r, epoch);
        check(store.recordCount() == 1 && store.records.get(0).body.text.equals("ok"), "CDP update single row");
        Perf.Metrics m = new Perf.Metrics();
        m.navId = reload; m.js = true;
        String report = Perf.pageReport(m, store.records);
        check(report.contains("请求耗时 Top") && !report.contains("主文档重放"), "CDP timing label");
        store.clearRecords();
        store.addObserved(new Net.Record(), epoch);
        check(store.recordCount() == 0, "ignore late CDP reply");
        long nr = store.netRevision(), lr = store.logRevision();
        Net.Record late = new Net.Record();
        late.captureEpoch = epoch;
        store.addRecord(late);
        store.finishStream(late, Net.Body.observed("late"));
        check(store.recordCount() == 0 && store.netRevision() == nr, "ignore cleared GET");
        store.addRecord(new Net.Record());
        check(store.netRevision() > nr && store.logRevision() == lr, "independent list revisions");
        for (int i = 0; i < 75; i++) {
            Net.Record payload = new Net.Record();
            payload.requestBody = new String(new char[65536]);
            store.addRecord(payload);
        }
        int chars = 0;
        for (Net.Record row : store.records) chars += row.requestBody.length();
        check(chars <= Net.Store.BODY_CHARS, "request payload budget");
        store.clearRecords();
        int mb = 1024 * 1024;
        check(Net.Store.cdpBudget(64L * mb) == 4 * mb && Net.Store.cdpBudget(256L * mb) == 8 * mb
                && Net.Store.cdpBudget(512L * mb) == 12 * mb, "CDP history limits");
        Net.Record doc = new Net.Record();
        doc.cdp = doc.mainFrame = true;
        doc.body = Net.Body.observed(repeat('文', 400000));
        store.addRecord(doc);
        String big = repeat('中', mb);
        for (int i = 0; i < 14; i++) {
            Net.Record item = new Net.Record();
            item.cdp = true;
            item.body = Net.Body.observed(big);
            store.addRecord(item);
        }
        chars = 0;
        for (Net.Record row : store.records) chars += row.body.text.length();
        check(doc.body.complete && chars <= Net.Store.cdpBudget(Runtime.getRuntime().maxMemory()),
                "prefer main document within CDP history budget");
        store.clearRecords();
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
        check(Net.Body.observed(repeat('文', 816030)).complete, "CDP text above legacy replay limit");
        Net.Body clipped = Net.Body.observed(repeat('a', Net.Body.CDP_CHARS - 1) + "😀");
        check(!clipped.complete && clipped.text.length() == Net.Body.CDP_CHARS - 1, "CDP text cap");
        check(Net.Body.missing("Request content was evicted from inspector cache").notice.contains("移除"),
                "CDP evicted body reason");
        check(Net.Body.missing("No resource with given identifier found").notice.contains("换页"),
                "CDP stale id reason");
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


    private static void perfModel() {
        check(Perf.kindOf("text/html", false, "https://x.test/").equals("文档"), "kind doc");
        check(Perf.kindOf("application/javascript", false, "https://x.test/a").equals("脚本"), "kind js");
        check(Perf.kindOf("", false, "https://x.test/a.css?v=1").equals("样式"), "kind css ext");
        check(Perf.kindOf("image/webp", false, "https://x.test/a").equals("图片"), "kind img");
        check(Perf.kindOf("font/woff2", false, "https://x.test/a").equals("字体"), "kind font");
        check(Perf.kindOf("text/event-stream", false, "https://x.test/a").equals("媒体"), "kind media");
        check(Perf.kindOf("application/json", false, "https://x.test/a").equals("数据"), "kind data");
        check(Perf.kindOf("application/octet-stream", false, "https://x.test/a.bin").equals("其他"), "kind other");
        check(Perf.kindOf("image/png", true, "https://x.test/a").equals("文档"), "kind main");

        List<Net.Record> rs = new ArrayList<>();
        Net.Record a = new Net.Record();
        a.navId = 7; a.mainFrame = true; a.url = "https://x.test/p"; a.mime = "text/html";
        a.size = 100; a.wireSize = 40; a.cost = 120; a.status = 200; a.time = 1100;
        Net.Record b = new Net.Record();
        b.navId = 7; b.url = "https://x.test/app.js"; b.mime = "application/javascript";
        b.size = 300; b.wireSize = 90; b.cost = 80; b.status = 200; b.time = 1200;
        Net.Record c = new Net.Record();
        c.navId = 7; c.url = "https://x.test/app.js"; c.mime = "application/javascript";
        c.size = 50; c.cost = 0; c.kind = Net.Record.KIND_SKIPPED_BEFORE;
        Net.Record d = new Net.Record();
        d.navId = 8; d.url = "https://x.test/other.js"; d.mime = "application/javascript";
        d.size = 999; d.cost = 999;
        rs.add(a); rs.add(b); rs.add(c); rs.add(d);

        List<Perf.Category> cats = Perf.categorize(rs, 7);
        check(cats.size() == 2 && cats.get(0).name.equals("文档") && cats.get(0).count == 1
                && cats.get(0).bytes == 100, "cat doc");
        check(cats.get(1).name.equals("脚本") && cats.get(1).count == 2
                && cats.get(1).bytes == 350 && cats.get(1).costMs == 80, "cat js");
        List<Net.Record> top = Perf.slowest(rs, 7, 5);
        check(top.size() == 2 && top.get(0) == a && top.get(1) == b, "slowest filter and order");
        check(Perf.slowest(rs, 7, 1).size() == 1, "slowest limit");

        Perf.Metrics m = new Perf.Metrics();
        m.navId = 7; m.url = "https://x.test/p"; m.js = true; m.originMs = 5000;
        m.responseEndMs = 200; m.ttfbMs = 100; m.dclMs = 400; m.loadMs = 900; m.cls = 0.05;
        Perf.Resource r1 = new Perf.Resource();
        r1.url = "https://x.test/app.js"; r1.initiator = "script";
        r1.startMs = 120; r1.durationMs = 300; r1.transfer = 90; r1.decoded = 300;
        Perf.Resource r2 = new Perf.Resource();
        r2.url = "https://x.test/a.css"; r2.initiator = "link";
        r2.startMs = 60; r2.durationMs = 40; r2.transfer = 20; r2.decoded = 50;
        m.resources.add(r1); m.resources.add(r2); m.resourceTotal = 2;
        check(Perf.barTotal(m, rs) == 3, "bar total js");
        List<Perf.Bar> bars = Perf.bars(m, rs);
        check(bars.size() == 3 && bars.get(0).kind.equals("文档")
                && bars.get(1).label.equals("a.css") && bars.get(1).kind.equals("样式")
                && bars.get(2).kind.equals("脚本"), "bars js");
        String report = Perf.pageReport(m, rs);
        check(report.contains("DOMContentLoaded") && report.contains("900 ms")
                && report.contains("0.050") && report.contains("脚本")
                && report.contains("浏览器资源计时") && report.contains("110 B / 350 B")
                && report.contains("紫 DNS"), "report js");
        r1.timing = new double[]{122, 125, 125, 132, 150, 151, 340, 420};
        check(Perf.bars(m, rs).get(2).record == null, "duplicate records ambiguous");
        rs.remove(c);
        Perf.Bar js = Perf.bars(m, rs).get(2);
        check(js.record == b && js.phases.size() == 5 && js.phases.get(0).begin == 2
                && js.description().contains("TLS  18 ms"), "browser phases and request link");
        b.ttfbMs = 55;
        Perf.Bar intercepted = Perf.bars(m, rs).get(2);
        check(intercepted.durationMs == 300 && intercepted.phaseSpan() == 80
                && intercepted.phases.size() == 2 && intercepted.phases.get(0).end == 55
                && intercepted.description().contains("重放总计  80 ms"), "replay proportions on browser axis");
        b.ttfbMs = 0;
        r2.timing = new double[]{0,0,0,0,0,0,0,100};
        check(Perf.bars(m, rs).get(1).phases.isEmpty(), "opaque cross origin");
        m.resources.add(r1);
        check(Perf.bars(m, rs).get(2).record == null, "duplicate resource ambiguous");
        m.resources.remove(2);
        rs.add(c);
        m.runtime.count = 1; m.runtime.total = 90; m.runtime.blocking = 40;
        m.runtime.slowest.add(new Perf.Sample(90, 10, "self"));
        m.runtime.interactions = 2; m.runtime.inp = new Perf.Sample(160, 100, "click");
        String runtime = Perf.pageReport(m, rs);
        check(runtime.contains("160 ms  click") && runtime.contains("90 ms  self")
                && runtime.contains("累计时间  40 ms"), "runtime summary");
        Perf.Metrics zero = new Perf.Metrics();
        zero.navId = 7; zero.url = "https://x.test/p"; zero.js = true; zero.responseEndMs = 50;
        Perf.Resource zr = new Perf.Resource();
        zr.url = "https://x.test/a.js"; zr.initiator = "script"; zr.startMs = 10; zr.durationMs = 20;
        zero.resources.add(zr); zero.resourceTotal = 1;
        check(Perf.pageReport(zero, null).contains("页面未提供"), "report zero sizes");
        Net.Record mainRec = new Net.Record();
        mainRec.navId = 7; mainRec.mainFrame = true; mainRec.cost = 23; mainRec.ttfbMs = 18;
        rs.add(mainRec);
        check(Perf.pageReport(m, rs).contains("主文档重放首字节 18 ms、总耗时 23 ms"), "report main replay note");
        rs.remove(mainRec);

        Perf.Metrics m2 = new Perf.Metrics();
        m2.navId = 7; m2.url = "https://x.test/p"; m2.startedWall = 1000;
        check(Perf.barTotal(m2, rs) == 2, "bar total fallback");
        List<Perf.Bar> fb = Perf.bars(m2, rs);
        check(fb.size() == 2 && fb.get(0).label.equals("p") && fb.get(0).startMs == 100
                && fb.get(1).startMs == 200 && Math.abs(fb.get(0).durationMs - 120) < 0.001,
                "bars fallback");
        check(Perf.pageReport(m2, rs).contains("重放记录计时"), "report fallback");

        Net.Record t = new Net.Record();
        t.cost = 234; t.ttfbMs = 150; t.dnsMs = 12; t.tcpMs = 14; t.tlsMs = 20;
        t.wireSize = 1200; t.size = 4800; t.reused = true;
        Perf.Bar replay = new Perf.Bar();
        replay.durationMs = t.cost;
        replay.replayTiming(t, true);
        check(replay.phases.size() == 5 && replay.phases.get(3).begin == 46
                && replay.phases.get(3).end == 150 && replay.phases.get(4).end == 234,
                "replay TTFB includes connection");
        String tt = Perf.recordTimingText(t);
        check(tt.contains("234 ms") && tt.contains("12 ms") && tt.contains("TLS 20 ms")
                && tt.contains("等待首字节 150 ms") && tt.contains("读取响应")
                && tt.contains("84 ms")
                && tt.contains("连接复用") && tt.contains("1.2 KB") && tt.contains("4.7 KB"),
                "record timing");
        check(Perf.recordTimingText(new Net.Record()).isEmpty(), "record timing empty");

        Perf.Book book = new Perf.Book();
        for (int i = 1; i <= 14; i++) book.begin(i, "u" + i, 100L * i);
        check(book.size() == 12 && book.get(1) == null && book.get(2) == null
                && book.get(3) != null && book.get(14) != null, "book cap");
        book.nativeFinished(14, 1500, 321.0);
        Perf.Metrics parsed = new Perf.Metrics();
        parsed.js = true; parsed.ttfbMs = 50; parsed.originMs = 1400; parsed.resourceTotal = 5;
        book.applyJs(14, parsed);
        Perf.Metrics got = book.get(14);
        check(got.nativeLoadMs == 321.0 && got.js && got.ttfbMs == 50 && got.loadMs == -1
                && got.originMs == 1400 && got.startedWall == 1400, "book merge");
        book.clear();
        parsed.loadMs = 102;
        book.applyJs(14, parsed);
        check(book.get(14) == null, "late perf callback after clear");
        book.begin(14, "u14", 1400);
        book.applyJs(14, parsed);
        check(Perf.pageReport(book.get(14), new ArrayList<>()).contains("页面 load"), "page timing fallback");
        check(book.get(14).ttfbMs == 50 && book.get(14).nativeLoadMs < 0, "fresh snapshot after clear");
    }

    private static void replayTiming() throws Exception {
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        final byte[] body = repeat('a', 2048).getBytes("UTF-8");
        server.createContext("/ok", exchange -> {
            try {
                Thread.sleep(80);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/stream", exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            exchange.getResponseBody().write("data: hi\n\n".getBytes("UTF-8"));
            exchange.getResponseBody().flush();
            exchange.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            store.clearRecords();

            Navigation.Page p1 = store.navigation.request(base + "/ok?1");
            android.webkit.WebResourceResponse res = Replay.fetch(base + "/ok?1", null, true,
                    store, Net.PROTO_AUTO, p1.id, p1.url);
            check(res != null && res.getStatusCode() == 200 && store.recordCount() == 1, "timed ok");
            Net.Record first = store.records.get(0);
            check(first.cost >= 80 && first.ttfbMs >= 60 && first.ttfbMs <= first.cost + 2
                    && first.size == body.length && first.wireSize > 0
                    && first.tcpMs >= 0 && first.dnsMs >= 0, "phase breakdown");
            check(first.cost - first.ttfbMs < 60, "download is not server wait");
            check(!first.reused, "fresh connection");

            Navigation.Page p2 = store.navigation.request(base + "/ok?2");
            Replay.fetch(base + "/ok?2", null, true, store, Net.PROTO_AUTO, p2.id, p2.url);
            check(store.records.get(0).reused, "connection reused");

            Navigation.Page p3 = store.navigation.request(base + "/stream");
            android.webkit.WebResourceResponse s = Replay.fetch(base + "/stream", null, false,
                    store, Net.PROTO_AUTO, p3.id, p3.url);
            check(s != null && s.getStatusCode() == 200, "stream response");
            Net.Record streamRec = store.records.get(0);
            check(streamRec.body.pending, "stream pending at handoff");
            long handoffCost = streamRec.cost;
            java.io.InputStream in = s.getData();
            java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[64];
            int n;
            while ((n = in.read(buf)) > 0) all.write(buf, 0, n);
            in.close();
            check(all.toString("UTF-8").equals("data: hi\n\n"), "stream content");
            check(!streamRec.body.pending && streamRec.size == 10
                    && streamRec.cost >= handoffCost && streamRec.wireSize > 0,
                    "stream finished timing");
        } finally {
            server.stop(0);
        }
    }

    // Exercise the collector at capacity without starting a socket or Android WebView.
    @SuppressWarnings("unchecked")
    private static void pressure() throws Exception {
        int[] warnings = {0};
        CdpNetwork collector = new CdpNetwork(store, new CdpNetwork.Listener() {
            public void ready() {}
            public void failed(String reason) { throw new AssertionError(reason); }
            public void busy() { warnings[0]++; }
        });
        java.lang.reflect.Field field = CdpNetwork.class.getDeclaredField("running");
        field.setAccessible(true);
        java.util.Map<String,Object> running = (java.util.Map<String,Object>) field.get(collector);
        java.lang.reflect.Constructor<?> flight = Class.forName("com.phoneinspect.CdpNetwork$Flight")
                .getDeclaredConstructor(CdpNetwork.class);
        flight.setAccessible(true);
        java.lang.reflect.Method room = CdpNetwork.class.getDeclaredMethod("makeRoom", boolean.class);
        room.setAccessible(true);
        for (int i = 0; i < 400; i++) {
            if (!(boolean) room.invoke(collector, false)) throw new AssertionError("premature overflow");
            running.put("req"+i, flight.newInstance(collector));
        }
        check(!(boolean) room.invoke(collector, false) && !(boolean) room.invoke(collector, false)
                && warnings[0] == 1, "overflow skips observations with one warning");
        check((boolean) room.invoke(collector, true) && running.size() == 399
                && !running.containsKey("req0"), "main document takes priority");
        java.lang.reflect.Field rec = flight.getDeclaringClass().getDeclaredField("r");
        rec.setAccessible(true);
        Net.Record old = (Net.Record) rec.get(running.get("req1"));
        old.navId = 1;
        old.body = new Net.Body("", "", false, true);
        Net.Record current = (Net.Record) rec.get(running.get("req2"));
        current.navId = 2;
        collector.committed(2);
        check(running.size() == 1 && running.containsKey("req2") && !old.body.pending
                && old.note.contains("页面已切换"), "retire abandoned requests only after commit");
        collector.discardHistory();
        check(running.isEmpty() && (boolean) room.invoke(collector, false), "clear releases capacity");
    }

    public static void main(String[] args) throws Exception {
        crashHandler();
        groups();
        navigation();
        logs();
        cancelOnNavigation();
        reader();
        bodies();
        perfModel();
        replayTiming();
        storage();
        preview6();
        preview5();
        lab();
        cdp();
        pressure();
        System.out.println("PASS: " + passed + " checks");
    }
}
