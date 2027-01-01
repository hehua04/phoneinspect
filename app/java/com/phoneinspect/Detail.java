package com.phoneinspect;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import static android.view.ViewGroup.LayoutParams.*;

/** A full-window overlay. The host WebView and the filtered network list stay attached. */
final class Detail extends Dialog {
    private final Net.Record record;
    private final CodeReader[] pages;
    private final TextView[] tabs;
    private final FrameLayout content;
    private final TextView summary;
    private final TextView tls;
    private int current;
    private boolean paused;
    private Net.Body lastBody;
    private String lastRequest, lastResponse;
    private final Runnable monitor = new Runnable() {
        public void run() {
            if (!isShowing()) return;
            if (!paused && lastBody != record.body) refreshBody();
            if (!paused && lastBody.pending) content.postDelayed(this, 500);
        }
    };

    static Detail show(MainActivity activity, Net.Record record, Runnable onClose) {
        Detail d = new Detail(activity, record);
        d.setOnDismissListener(ignored -> onClose.run());
        d.show();
        Window w = d.getWindow();
        w.setLayout(MATCH_PARENT, MATCH_PARENT);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (d.lastBody.pending) d.content.post(d.monitor);
        return d;
    }

    private Detail(MainActivity a, Net.Record r) {
        super(a, android.R.style.Theme_Material_NoActionBar);
        record = r;
        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF10141A);
        setContentView(root);
        LinearLayout top = new LinearLayout(getContext());
        root.addView(top, MATCH_PARENT, dp(48));
        TextView back = title("‹ 返回");
        back.setOnClickListener(v -> dismiss());
        top.addView(back, dp(62), MATCH_PARENT);
        TextView name = title(r.method + "  " + r.url);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        name.setOnLongClickListener(v -> { copy(a, r.url); return true; });
        top.addView(name, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
        if (NetLab.root(r.url) != null) {
            TextView diagnose = title("诊断");
            diagnose.setTextColor(0xFF87BCFF);
            diagnose.setOnClickListener(v -> { dismiss(); a.diagnose(r); });
            top.addView(diagnose, dp(48), MATCH_PARENT);
        }
        TextView all = title("复制全部");
        all.setTextColor(0xFF87BCFF);
        all.setOnClickListener(v -> copy(a, build(r)));
        top.addView(all, dp(78), MATCH_PARENT);

        summary = title("");
        summary.setBackgroundColor(0xFF161F2C);
        summary.setTextSize(12);
        summary.setPadding(dp(6), dp(6), dp(6), dp(6));
        root.addView(summary, MATCH_PARENT, WRAP_CONTENT);
        LinearLayout actions = new LinearLayout(getContext());
        root.addView(actions, MATCH_PARENT, WRAP_CONTENT);
        tls = title("TLS 与证书");
        tls.setTextColor(0xff91beff);
        tls.setOnClickListener(v -> {
            TlsInfo info = r.browserTls != null ? r.browserTls
                    : TlsInfo.peer(r.handshake, "GET 重放 · " + r.tlsHost, r.tlsException);
            if (info != null) InspectDialog.tls(a, info);
        });
        actions.addView(tls, new LinearLayout.LayoutParams(0, dp(36), 1));
        if (CurlCommand.supported(r)) {
            TextView curl = title("复制为 cURL");
            curl.setTextColor(0xff91beff);
            curl.setOnClickListener(v -> InspectDialog.curl(a, r));
            actions.addView(curl, new LinearLayout.LayoutParams(0, dp(36), 1));
        }
        LinearLayout bar = new LinearLayout(getContext());
        root.addView(bar, MATCH_PARENT, dp(44));
        String[] labels = r.cdp && (!r.requestBody.isEmpty() || !r.requestNotice.isEmpty())
                ? new String[]{"概览", "请求头", "响应头", "响应体", "请求体"}
                : new String[]{"概览", "请求头", "响应头", "响应体"};
        if (r.webSocket || r.sse) labels[3] = r.sse ? "事件" : "消息";
        tabs = new TextView[labels.length];
        pages = new CodeReader[labels.length];
        for (int i = 0; i < tabs.length; i++) {
            final int index = i;
            tabs[i] = title(labels[i]);
            tabs[i].setOnClickListener(v -> select(index));
            bar.addView(tabs[i], i == 4 ? 2 : i, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
        }
        content = new FrameLayout(getContext());
        root.addView(content, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        refreshBody();
        if (record.webSocket || record.sse) summary.setOnClickListener(v -> {
            if (!paused) pauseLive();
            else {
                paused = false;
                if (pages[3] != null) pages[3].closeSearch();
                refreshBody();
                if (lastBody.pending) content.postDelayed(monitor, 500);
            }
        });
        select(r.webSocket || r.sse ? 3 : 0);
    }

    private int dp(int n) { return PanelAdapter.dp(getContext(), n); }

    private TextView title(String text) {
        TextView v = new TextView(getContext());
        v.setText(text);
        v.setTextSize(13);
        v.setTextColor(0xFFDFE8F5);
        v.setGravity(Gravity.CENTER);
        return v;
    }

    private void pauseLive() {
        if (paused || !lastBody.pending) return;
        paused = true;
        content.removeCallbacks(monitor);
        summary.setText("已暂停显示 · 点此继续");
    }

    private void select(int index) {
        if (current != index && pages[current] != null) pages[current].closeSearch();
        current = index;
        if (pages[index] == null) {
            CodeReader page = pages[index] = new CodeReader(getContext());
            content.addView(page, MATCH_PARENT, MATCH_PARENT);
            if (index == 0) {
                if (!record.webSocket && !record.sse) page.show(overview(record), CodeDocument.HEADERS, "", true);
            }
            else if (index == 3) {
                if ((record.webSocket || record.sse) && lastBody.pending) page.followMessages(this::pauseLive);
            }
            else if (index == 4) {
                String text = record.requestBody;
                page.show(text, CodeDocument.language("", text), record.requestNotice, record.requestNotice.isEmpty());
            }
            else {
                String text = index == 1 ? record.requestHeaders : record.responseHeaders;
                page.showHeaders(text);
            }
        }
        if (index == 3) showBody(lastBody);
        if (index == 0 && (record.webSocket || record.sse))
            pages[0].show(overview(record), CodeDocument.HEADERS, "", true);
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setTextColor(i == index ? 0xFF98C6FF : 0xFF99A6B9);
            tabs[i].setBackgroundColor(i == index ? 0xFF20324A : 0xFF191F28);
            if (pages[i] != null) pages[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
        }
    }

    private void refreshBody() {
        Net.Body body = lastBody = record.body;
        tls.setVisibility(record.browserTls != null || record.handshake != null ? View.VISIBLE : View.GONE);
        String status = statusOf(record);
        if (record.webSocket || record.sse) status = (record.sse ? "" : "WS  ") + status + "  " + record.note + (body.pending ? " · 点此暂停" : "");
        else if (record.cdp && record.status < 0 && body.pending) status = "等待响应头";
        else if (record.kind == Net.Record.KIND_INTERCEPTED || record.kind == Net.Record.KIND_CDP) {
            boolean streaming = record.body != null && record.body.pending;
            status += "   " + record.protocol + "   " + (streaming ? "≥" : "")
                    + record.cost + " ms   " + record.size + " B";
        }
        summary.setText("#" + record.navId + "   " + status);
        if (pages[0] != null && (current == 0 || !(record.webSocket || record.sse))) pages[0].show(overview(record), CodeDocument.HEADERS, "", true);
        if (pages[1] != null && !record.requestHeaders.equals(lastRequest)) pages[1].showHeaders(record.requestHeaders);
        if (pages[2] != null && !record.responseHeaders.equals(lastResponse)) pages[2].showHeaders(record.responseHeaders);
        lastRequest = record.requestHeaders;
        lastResponse = record.responseHeaders;
        if (current == 3 && pages[3] != null) showBody(body);
    }

    private void showBody(Net.Body body) {
        String info = body.notice;
        if (body.text.isEmpty() && info.isEmpty()) {
            info = (record.kind == Net.Record.KIND_INTERCEPTED || record.kind == Net.Record.KIND_CDP) ? "响应体为空" : kindLine(record);
        }
        pages[3].show(body.text, CodeDocument.language(record.mime, body.text), info, body.complete);
    }

    @Override public void onBackPressed() {
        if (!pages[current].closeSearch()) dismiss();
    }

    @Override protected void onStop() {
        content.removeCallbacks(monitor);
        for (CodeReader page : pages) if (page != null) page.clear();
        super.onStop();
    }

    public static void copy(Context c, String s) { copy(c, s, false); }

    static void copy(Context c, String s, boolean sensitive) {
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip = ClipData.newPlainText("phoneinspect", s);
            if (sensitive) {
                android.os.PersistableBundle extras = new android.os.PersistableBundle();
                extras.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true);
                clip.getDescription().setExtras(extras);
            }
            cm.setPrimaryClip(clip);
            Toast.makeText(c, "已复制到剪贴板", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(c, "复制失败", Toast.LENGTH_SHORT).show();
        }
    }

    private static String build(Net.Record r) {
        Net.Body body = r.body;
        return "注意：可能含敏感信息，请勿公开粘贴。\n\n" + overview(r)
                + "\n── 请求头 ──\n" + nz(r.requestHeaders)
                + (r.requestBody.isEmpty() ? "" : "\n── 请求体 ──\n" + r.requestNotice + "\n" + r.requestBody)
                + "\n── 响应头 ──\n" + nz(r.responseHeaders)
                + (r.sse ? "\n── SSE 事件 ──\n" : r.webSocket ? "\n── 消息 ──\n" : "\n── 响应体 ──\n") + body.notice + "\n" + body.text;
    }

    private static String overview(Net.Record r) {
        StringBuilder sb = new StringBuilder();

        sb.append("时间: ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
                .format(new Date(r.time))).append("\n");
        if (!r.mime.isEmpty()) sb.append("类型: ").append(r.mime).append("\n");
        head(sb, "请求");
        sb.append(r.method).append(' ').append(r.url).append('\n');
        if (r.mainFrame) sb.append("(主文档请求)\n");
        if (r.pageUrl != null && r.pageUrl.length() > 0 && !r.pageUrl.equals(r.url)) {
            sb.append("所在页面: ").append(r.pageUrl).append('\n');
        }
        if (r.finalUrl != null && r.finalUrl.length() > 0 && !r.finalUrl.equals(r.url)) {
            sb.append("最终地址: ").append(r.finalUrl).append('\n');
        }
        sb.append('\n');

        head(sb, "响应");
        if (r.protocol != null && !r.protocol.isEmpty()) sb.append(r.protocol).append(' ');
        sb.append(statusOf(r));
        if (r.cost > 0) sb.append("    ").append(r.cost).append("ms");
        if (r.size > 0) sb.append("    ").append(r.size).append(" bytes");
        sb.append('\n');
        if (r.cdp && !r.remoteAddress.isEmpty()) sb.append("远端地址: ").append(r.remoteAddress).append('\n');
        String kind = kindLine(r);
        if (kind.length() > 0) sb.append("状态: ").append(kind).append('\n');
        if (r.note != null && r.note.length() > 0) {
            sb.append("说明: ").append(r.note).append('\n');
        }
        sb.append('\n');

        if (!r.webSocket && Cors.visible(r)) sb.append(Cors.report(r)).append(Cors.related(r)).append('\n');
        String timing = r.webSocket ? "" : Perf.recordTimingText(r);
        if (timing.length() > 0) sb.append(timing).append('\n');

        if (r.chain != null && r.chain.length() > 0) {
            head(sb, "重定向链");
            sb.append(r.chain).append('\n');
        }

        return sb.toString();
    }

    private static String statusOf(Net.Record r) {
        if (r.kind == Net.Record.KIND_SKIPPED_BEFORE) return "—（未重放）";
        if (r.kind == Net.Record.KIND_CANCELED) return "已取消";
        if (r.kind == Net.Record.KIND_FAILED) return "失败";
        return r.status < 0 ? "—" : String.valueOf(r.status);
    }

    /** 详情页把「这条到底发生了什么」说透，而不是只给一个 ERR */
    private static String kindLine(Net.Record r) {
        if (r.preflight) return "CORS 预检请求，检查服务器允许的来源、方法和请求头。";
        if (r.cdp) return "CDP 观察 WebView 原始请求，未重放。请求头和响应头以内核提供的字段为准。";
        switch (r.kind) {
            case Net.Record.KIND_SKIPPED_BEFORE:
                return "本工具未重放，交由 WebView 处理，无法确认响应状态。";
            case Net.Record.KIND_SKIPPED_AFTER:
                return "请求已经发出并拿到响应，但内容没有回填给 WebView；"
                        + "WebView 会再发一次，所以服务端可能收到两次。";
            case Net.Record.KIND_CANCELED:
                return "换页时已停止重放，未交回 WebView 重试。服务器可能已收到请求。";
            case Net.Record.KIND_FAILED:
                return "重放失败，已回退到 WebView 的原生请求。";
            default:
                return r.mainFrame ? "已接管，主文档内容由本工具回填。" : "";
        }
    }

    private static void head(StringBuilder sb, String t) {
        sb.append("── ").append(t).append(" ──\n");
    }

    private static String nz(String s) {
        return (s == null || s.length() == 0) ? "(空)" : s;
    }

}
