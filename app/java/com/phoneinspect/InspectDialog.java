package com.phoneinspect;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.widget.*;
import static android.view.ViewGroup.LayoutParams.*;

final class InspectDialog {
    private static TextView text(Context c, String value) {
        TextView v = new TextView(c);
        v.setTextSize(13);
        v.setTextColor(0xffe3ecfa);
        v.setTypeface(Typeface.MONOSPACE);
        v.setTextIsSelectable(true);
        v.setText(value);
        int padding = PanelAdapter.dp(c, 16);
        v.setPadding(padding, padding, padding, padding);
        return v;
    }

    static void tls(MainActivity host, TlsInfo info) {
        ScrollView scroll = new ScrollView(host);
        scroll.addView(text(host, info.details));
        AlertDialog.Builder dialog = new AlertDialog.Builder(host)
                .setTitle("TLS 与证书").setView(scroll)
                .setPositiveButton("复制信息", (d, w) -> Detail.copy(host, info.details))
                .setNegativeButton("关闭", null);
        if (!info.pem.isEmpty()) dialog.setNeutralButton("导出 PEM", (d, w) -> host.saveExport(info.pem, ".pem"));
        dialog.show();
    }

    static void curl(MainActivity host, Net.Record r) {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        String message = "适用于 Bash / sh。默认去除查询参数和正文，请求头仅保留 Accept、Content-Type。路径也可能含敏感信息。";
        if (!r.requestNotice.isEmpty() || (!r.requestBody.isEmpty() && !CurlCommand.canIncludeBody(r)))
            message += "\n请求体不完整或不支持，已省略。";
        else if (!"GET".equals(r.method) && !"HEAD".equals(r.method) && r.requestBody.isEmpty())
            message += "\n未采集到请求体。";
        message += "\n仅复制，执行命令可能重复提交操作。";
        TextView notice = text(host, message);
        notice.setTextColor(0xffffca87);
        box.addView(notice);
        CheckBox include = new CheckBox(host);
        include.setText("包含查询参数、敏感头和可用正文");
        include.setTextSize(13);
        box.addView(include);
        TextView command = text(host, CurlCommand.build(r, false));
        box.addView(command, MATCH_PARENT, WRAP_CONTENT);
        include.setOnCheckedChangeListener((button, enabled) ->
                command.setText(CurlCommand.build(r, enabled)));
        ScrollView scroll = new ScrollView(host);
        scroll.addView(box);
        new AlertDialog.Builder(host).setTitle("复制为 cURL").setView(scroll)
                .setPositiveButton("复制", (d, w) -> Detail.copy(host, command.getText().toString()))
                .setNegativeButton("取消", null).show();
    }
}
