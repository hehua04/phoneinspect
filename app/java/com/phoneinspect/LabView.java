package com.phoneinspect;

import android.content.Context;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.Date;
import okhttp3.HttpUrl;
import static android.view.ViewGroup.LayoutParams.*;

final class LabView extends LinearLayout {
    private static final int BLUE = 0xff91beff, DIM = 0xffacbbcd, WHITE = 0xffedf3fc, RED = 0xffff948a;
    private static final int[] COLORS = {0xff79afff, 0xffc99aff, 0xffffbb69, 0xff57d9bb};
    private final EditText target;
    private final TextView quick, full, status, source, copy, export;
    private final LinearLayout rows;
    private final ScrollView scroll;
    private final MainActivity host;
    private final StringBuilder report = new StringBuilder();
    private NetLab active;
    private String origin = "", reference = "";

    LabView(MainActivity host) {
        super(host);
        this.host = host;
        setOrientation(VERTICAL);
        setBackgroundColor(0xff10141a);
        setPadding(dp(12), dp(6), dp(12), 0);
        target = new EditText(host);
        target.setSingleLine();
        target.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        target.setHint("域名或 HTTP(S) 地址");
        target.setHintTextColor(DIM);
        target.setTextColor(WHITE);
        target.setTextSize(14);
        target.setPadding(dp(10), 0, dp(10), 0);
        target.setBackgroundColor(0xff202834);
        addView(target, MATCH_PARENT, dp(39));
        LinearLayout buttons = new LinearLayout(host);
        addView(buttons, MATCH_PARENT, dp(42));
        quick = action(buttons, "快速诊断", () -> { if (active == null) start(false); else stop("已停止"); });
        full = action(buttons, "完整诊断", () -> start(true));
        copy = action(buttons, "复制", () -> Detail.copy(host, report.toString()));
        export = action(buttons, "导出", () -> host.exportText(report.toString()));
        copy.setVisibility(GONE);
        export.setVisibility(GONE);
        status = label("仅 GET 根路径 · 不携带凭据 · 不跟随跳转", 12, DIM);
        addView(status);
        scroll = new ScrollView(host);
        addView(scroll, new LayoutParams(MATCH_PARENT, 0, 1));
        rows = new LinearLayout(host);
        rows.setOrientation(VERTICAL);
        scroll.addView(rows);
        source = label("", 12, BLUE);
        reset();
    }

    private int dp(int n) { return PanelAdapter.dp(getContext(), n); }
    private TextView label(String s, int size, int color) {
        TextView v = new TextView(host);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setPadding(0, dp(4), 0, dp(4));
        v.setLineSpacing(dp(2), 1f);
        return v;
    }

    private TextView action(LinearLayout row, String title, Runnable action) {
        TextView v = label(title, 13, BLUE);
        v.setGravity(Gravity.CENTER);
        v.setOnClickListener(ignored -> action.run());
        row.addView(v, new LayoutParams(0, MATCH_PARENT, title.length() > 2 ? 1.4f : 1));
        return v;
    }

    private void reset() {
        rows.removeAllViews();
        source.setText(reference);
        if (!reference.isEmpty()) rows.addView(source);
        rows.addView(label("快速  ·  系统解析、默认连接、同池再请求\n完整  ·  追加 IPv4 / IPv6、HTTPS 限定 HTTP/1.1、逐 IP（最多 8 个）\n每次最多读取 1 MiB，完整诊断可能消耗更多流量。", 13, DIM));
        scroll.scrollTo(0, 0);
    }

    void suggest(String url) {
        if (target.length() != 0 || url == null) return;
        HttpUrl u = NetLab.root(url);
        if (u != null) target.setText(u.toString());
    }

    void from(Net.Record record) {
        HttpUrl u = NetLab.root(record.url);
        if (u == null) return;
        if (active != null) {
            Toast.makeText(host, "请先停止当前诊断再切换目标", Toast.LENGTH_SHORT).show();
            return;
        }
        origin = u.toString();
        target.setText(origin);
        reference = NetLab.reference(record);
        report.setLength(0);
        copy.setVisibility(GONE);
        export.setVisibility(GONE);
        status.setText("仅 GET 根路径 · 不携带凭据 · 不跟随跳转");
        reset();
    }

    private final Runnable watch = new Runnable() {
        public void run() {
            if (active == null) return;
            if (active.changed()) stop("网络已切换 · 已排除进行中的测试");
            else postDelayed(this, 500);
        }
    };

    private void stop(String reason) {
        if (active == null) return;
        active.cancel();
        done(reason);
    }

    void destroy() { stop("已停止"); }

    private void done(String result) {
        active = null;
        removeCallbacks(watch);
        target.setEnabled(true);
        quick.setText("快速诊断");
        quick.setTextColor(BLUE);
        full.setVisibility(VISIBLE);
        status.setText(result);
        report.append(result).append('\n');
    }

    private void start(boolean complete) {
        if (active != null) return;
        HttpUrl url = NetLab.root(target.getText().toString());
        if (url == null) { target.setError("请输入不含账号密码的 HTTP(S) 地址"); return; }
        target.setText(url.toString());
        if (!origin.equals(url.toString())) reference = "";
        target.clearFocus();
        host.hideKeyboard();
        target.setEnabled(false);
        quick.setText("停止");
        quick.setTextColor(RED);
        full.setVisibility(GONE);
        copy.setVisibility(VISIBLE);
        export.setVisibility(VISIBLE);
        status.setText("准备诊断…");
        report.setLength(0);
        report.append("PhoneInspect · ").append(complete ? "完整诊断" : "快速诊断")
                .append(" · ").append(new Date()).append('\n');
        rows.removeAllViews();
        scroll.scrollTo(0, 0);
        if (!reference.isEmpty()) {
            rows.addView(source);
            report.append(reference).append('\n');
        }
        String note = "GET " + url + "\nOkHttp · 共用解析结果，耗时不含 DNS · 色条为各阶段占比";
        rows.addView(label(note, 12, DIM));
        report.append(note).append('\n');
        LinearLayout legend = new LinearLayout(host);
        String[] names = {"TCP", "TLS", "等待响应头", "其他 / 读取"};
        for (int i = 0; i < names.length; i++)
            legend.addView(label("● " + names[i] + "    ", 11, COLORS[i]));
        rows.addView(legend);
        class Receiver implements NetLab.Sink {
            NetLab run;
            private void send(Runnable update) {
                host.runOnUiThread(() -> { if (active == run) update.run(); });
            }
            public void row(String title, String detail, long[] phases, boolean error, TlsInfo tls) {
                send(() -> addResult(title, detail, phases, error, tls));
            }
            public void progress(String text) { send(() -> status.setText("测试中 · " + text)); }
            public void finish(String text) { send(() -> done(text)); }
        }
        Receiver receiver = new Receiver();
        active = receiver.run = new NetLab(host.getSystemService(ConnectivityManager.class), url, complete, receiver);
        postDelayed(watch, 500);
        new Thread(active::run, "PhoneInspect-NetLab").start();
    }

    private void addResult(String title, String detail, long[] phases, boolean error, TlsInfo tls) {
        report.append('\n').append(title).append('\n').append(detail).append('\n');
        TextView heading = label(title, 14, error ? RED : WHITE);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setPadding(0, dp(10), 0, dp(3));
        rows.addView(heading);
        if (phases != null) {
            LinearLayout bar = new LinearLayout(host);
            bar.setBackgroundColor(0xff28313b);
            for (int i = 0; i < phases.length; i++) {
                if (phases[i] <= 0) continue;
                View segment = new View(host);
                segment.setBackgroundColor(COLORS[i]);
                bar.addView(segment, new LayoutParams(0, MATCH_PARENT, phases[i]));
            }
            rows.addView(bar, MATCH_PARENT, dp(5));
        }
        TextView info = label(detail, 12, DIM);
        info.setTextIsSelectable(true);
        rows.addView(info);
        if (tls != null) {
            String shortId = tls.fingerprint.isEmpty() ? "" : " · " + tls.fingerprint.substring(0, 11) + "…";
            TextView inspect = label("证书  ›  " + tls.summary + shortId, 13, BLUE);
            inspect.setMinHeight(dp(38));
            inspect.setGravity(Gravity.CENTER_VERTICAL);
            inspect.setOnClickListener(v -> InspectDialog.tls(host, tls));
            rows.addView(inspect);
            report.append(tls.summary).append("\n站点证书 SHA-256 ").append(tls.fingerprint).append('\n');
        }
        View divider = new View(host);
        divider.setBackgroundColor(0xff27303b);
        rows.addView(divider, MATCH_PARENT, 1);
    }
}
