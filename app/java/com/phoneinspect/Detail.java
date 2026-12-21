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
    private final CodeReader[] pages = new CodeReader[4];
    private final TextView[] tabs = new TextView[4];
    private final FrameLayout content;
    private final TextView summary;
    private int current;
    private Net.Body lastBody;
    private final Runnable monitor = new Runnable() {
        public void run() {
            if (!isShowing()) return;
            if (lastBody != record.body) refreshBody();
            if (lastBody.pending) content.postDelayed(this, 500);
        }
    };

    static Detail show(Activity activity, Net.Record record, Runnable onClose) {
        Detail d = new Detail(activity, record);
        d.setOnDismissListener(ignored -> onClose.run());
        d.show();
        Window w = d.getWindow();
        w.setLayout(MATCH_PARENT, MATCH_PARENT);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (d.lastBody.pending) d.content.post(d.monitor);
        return d;
    }

    private Detail(Activity a, Net.Record r) {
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
        TextView all = title("复制全部");
        all.setTextColor(0xFF87BCFF);
        all.setOnClickListener(v -> copy(a, build(r)));
        top.addView(all, dp(78), MATCH_PARENT);

        summary = title("");
        summary.setBackgroundColor(0xFF161F2C);
        summary.setTextSize(12);
        summary.setPadding(dp(6), dp(6), dp(6), dp(6));
        root.addView(summary, MATCH_PARENT, WRAP_CONTENT);
        LinearLayout bar = new LinearLayout(getContext());
        root.addView(bar, MATCH_PARENT, dp(44));
        String[] labels = {"概览", "请求头", "响应头", "响应体"};
        for (int i = 0; i < tabs.length; i++) {
            final int index = i;
            tabs[i] = title(labels[i]);
            tabs[i].setOnClickListener(v -> select(index));
            bar.addView(tabs[i], new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
        }
        content = new FrameLayout(getContext());
        root.addView(content, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        refreshBody();
        select(0);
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

    private void select(int index) {
        if (current != index && pages[current] != null) pages[current].closeSearch();
        current = index;
        if (pages[index] == null) {
            CodeReader page = pages[index] = new CodeReader(getContext());
            content.addView(page, MATCH_PARENT, MATCH_PARENT);
            if (index == 0) refreshBody();
            else if (index == 3) showBody(record.body);
            else {
                String text = index == 1 ? record.requestHeaders : record.responseHeaders;
                page.showHeaders(text);
            }
        }
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setTextColor(i == index ? 0xFF98C6FF : 0xFF99A6B9);
            tabs[i].setBackgroundColor(i == index ? 0xFF20324A : 0xFF191F28);
            if (pages[i] != null) pages[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
        }
    }

    private void refreshBody() {
        Net.Body body = lastBody = record.body;
        String status = statusOf(record);
        if (record.kind == Net.Record.KIND_INTERCEPTED) {
            boolean streaming = record.body != null && record.body.pending;
            status += "   " + record.protocol + "   " + (streaming ? "≥" : "")
                    + record.cost + " ms   " + record.size + " B";
        }
        summary.setText("#" + record.navId + "   " + status);
        if (pages[0] != null) pages[0].show(overview(record), CodeDocument.HEADERS, "", true);
        if (pages[3] != null) showBody(body);
    }

    private void showBody(Net.Body body) {
        String info = body.notice;
        if (body.text.isEmpty() && info.isEmpty()) {
            info = record.kind == Net.Record.KIND_INTERCEPTED ? "响应体为空" : kindLine(record);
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

    public static void copy(Context c, String s) {
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("phoneinspect", s));
            Toast.makeText(c, "已复制到剪贴板", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(c, "复制失败", Toast.LENGTH_SHORT).show();
        }
    }

    private static String build(Net.Record r) {
        Net.Body body = r.body;
        return "注意：可能含敏感信息，请勿公开粘贴。\n\n" + overview(r)
                + "\n── 请求头 ──\n" + nz(r.requestHeaders)
                + "\n── 响应头 ──\n" + nz(r.responseHeaders)
                + "\n── 响应体 ──\n" + body.notice + "\n" + body.text;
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
        String kind = kindLine(r);
        if (kind.length() > 0) sb.append("状态: ").append(kind).append('\n');
        if (r.note != null && r.note.length() > 0) {
            sb.append("说明: ").append(r.note).append('\n');
        }
        sb.append('\n');

        String timing = Perf.recordTimingText(r);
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
