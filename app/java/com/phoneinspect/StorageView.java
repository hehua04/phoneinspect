package com.phoneinspect;

import android.app.Dialog;
import android.graphics.Typeface;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.webkit.WebView;
import android.widget.*;
import org.json.JSONObject;
import org.json.JSONException;
import okhttp3.HttpUrl;
import java.util.*;
import static android.view.ViewGroup.LayoutParams.*;

final class StorageView extends LinearLayout {
    private static final int BLUE = 0xff91beff, DIM = 0xffa1b0c4, INK = 0xffe4edfb;
    private final MainActivity host;
    private final WebView web;
    private final TextView[] buttons = new TextView[3];
    private final TextView origin, state;
    private final EditText search;
    private final ListView list;
    private final List<StorageData.Item> visible = new ArrayList<>();
    private final Rows adapter = new Rows();
    private int kind, ticket;
    private StorageData snapshot;
    private String location = "";
    private Dialog dialog;
    private final Runnable timeout = this::timedOut;

    private void timedOut() {
        ticket++;
        state.setText("读取超时，请刷新重试");
    }

    StorageView(MainActivity host, WebView web) {
        super(host);
        this.host = host;
        this.web = web;
        search = new EditText(host);
        setOrientation(VERTICAL);
        setBackgroundColor(0xff10141a);
        LinearLayout tabs = new LinearLayout(host);
        addView(tabs, MATCH_PARENT, dp(39));
        for (int i = 0; i < 3; i++) {
            final int index = i;
            TextView b = buttons[i] = action(StorageData.NAMES[i]);
            b.setOnClickListener(v -> {
                if (kind != index) search.setText("");
                kind = index;
                refresh();
            });
            tabs.addView(b, new LayoutParams(0, MATCH_PARENT, i == 0 ? 0.8f : 1.25f));
        }
        LinearLayout bar = new LinearLayout(host);
        addView(bar, MATCH_PARENT, dp(42));
        search.setSingleLine();
        search.setSaveEnabled(false);
        search.setTextSize(13);
        search.setTextColor(INK);
        search.setHintTextColor(DIM);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setFilters(new InputFilter[]{new InputFilter.LengthFilter(256)});
        search.setBackgroundColor(0xff1c2531);
        search.setPadding(dp(10),0,dp(8),0);
        search.addTextChangedListener(new TextWatcher() {
            public void afterTextChanged(Editable e) { filter(); }
            public void beforeTextChanged(CharSequence s, int i, int n, int a) {}
            public void onTextChanged(CharSequence s, int i, int n, int a) {}
        });
        search.setOnEditorActionListener((v, id, e) -> { host.hideKeyboard(); return true; });
        LayoutParams input = new LayoutParams(0, dp(34), 1);
        input.setMargins(dp(10), dp(4), 0, dp(4));
        bar.addView(search, input);
        TextView reload = action("刷新");
        reload.setOnClickListener(v -> refresh());
        bar.addView(reload, dp(62), MATCH_PARENT);
        origin = label(12, INK);
        origin.setSingleLine();
        origin.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        addView(origin, MATCH_PARENT, WRAP_CONTENT);
        state = label(12, DIM);
        addView(state, MATCH_PARENT, WRAP_CONTENT);
        list = new ListView(host);
        list.setAdapter(adapter);
        list.setDividerHeight(1);
        list.setOnItemClickListener((p, v, position, id) -> {
            if (position < visible.size()) open(visible.get(position));
        });
        addView(list, new LayoutParams(MATCH_PARENT, 0, 1));
    }

    private int dp(int n) { return PanelAdapter.dp(host, n); }

    private TextView label(int size, int color) {
        TextView v = new TextView(host);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setPadding(dp(12), dp(3), dp(12), dp(3));
        return v;
    }

    private TextView action(String title) {
        TextView b = label(13, BLUE);
        b.setText(title);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(3),0,dp(3),0);
        return b;
    }

    void reset() {
        invalidateRead();
        search.setText("");
        search.clearFocus();
        state.setText("页面切换中，稍后可刷新");
    }

    private void invalidateRead() {
        ticket++;
        removeCallbacks(timeout);
        if (dialog != null) dialog.dismiss();
        dialog = null;
        location = "";
        origin.setText("");
        snapshot = null;
        visible.clear();
        adapter.notifyDataSetChanged();
    }

    void locationChanged() {
        if (!location.equals(web.getUrl())) { search.setText(""); refresh(); }
    }

    private boolean valid(int token) {
        return token == ticket && !host.isDestroyed() && location.equals(web.getUrl()) && isShown();
    }

    void refresh() {
        invalidateRead();
        for (int i = 0; i < buttons.length; i++) {
            buttons[i].setBackgroundColor(kind == i ? 0xff203550 : 0xff161e29);
            buttons[i].setTextColor(kind == i ? BLUE : DIM);
        }
        search.setHint(kind == StorageData.COOKIE ? "搜索名称、域名或属性" : "搜索键名");
        String url = web.getUrl();
        HttpUrl root = url == null ? null : NetLab.root(url);
        if (root == null) { state.setText("打开 HTTP(S) 页面后查看站点存储"); return; }
        if (!isShown()) return;
        location = url;
        origin.setText(root.toString());
        state.setText("正在读取…");
        int token = ticket;
        postDelayed(timeout, 5000);
        CdpNetwork cdp = host.storageSession();
        if (kind == StorageData.COOKIE && cdp != null) {
            cdp.cookies(url, rows -> {
                if (!valid(token)) return;
                try {
                    if (rows != null) { display(StorageData.cookies(rows)); return; }
                } catch (JSONException ignored) {}
                read(token, null);
            });
        } else read(token, null);
    }

    private void read(int token, StorageData.Item item) {
        int index = item == null ? -1 : item.index;
        web.evaluateJavascript(StorageData.READ + "(" + kind + "," + index + ")", raw -> {
            if (!valid(token)) return;
            removeCallbacks(timeout);
            try {
                if (raw == null || !raw.startsWith("{")) throw new JSONException("unavailable");
                JSONObject result = new JSONObject(raw);
                if (!location.equals(result.getString("url"))) throw new JSONException("changed");
                if (item == null) display(StorageData.page(result, kind));
                else {
                    if (!item.key.equals(result.getString("key"))) throw new JSONException("changed");
                    String value = Net.Body.prefix(result.getString("value"), StorageData.MAX_VALUE);
                    showValue(item, value, value.length() < result.getInt("length"));
                }
            } catch (JSONException e) {
                state.setText(item == null ? "页面存储不可用或访问受限，请稍后刷新" : "条目已变化或不可用，请刷新列表");
            }
        });
    }

    private void display(StorageData data) {
        removeCallbacks(timeout);
        snapshot = data;
        filter();
    }

    private void filter() {
        if (snapshot == null) return;
        String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        visible.clear();
        for (StorageData.Item item : snapshot.items) if (item.matches(query)) visible.add(item);
        adapter.notifyDataSetChanged();
        list.setSelection(0);
        state.setText(snapshot.source + " · " + visible.size() + " / " + snapshot.total
                + (snapshot.total > snapshot.items.size() ? " · 列表达到上限" : "")
                + (visible.isEmpty() ? (snapshot.total == 0 ? " · 暂无数据" : " · 没有匹配项") : " · 点条目查看值"));
    }

    private void open(StorageData.Item item) {
        if (!valid(ticket)) { refresh(); return; }
        host.hideKeyboard();
        if (item.index < 0) showValue(item, item.value, false);
        else {
            removeCallbacks(timeout);
            postDelayed(timeout, 5000);
            read(++ticket, item);
        }
    }

    private void showValue(StorageData.Item item, String value, boolean clipped) {
        Dialog d = dialog = new Dialog(host, android.R.style.Theme_Material_NoActionBar);
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(VERTICAL);
        box.setBackgroundColor(0xff10141a);
        LinearLayout bar = new LinearLayout(host);
        box.addView(bar, MATCH_PARENT, dp(46));
        TextView back = action("‹ 返回");
        back.setOnClickListener(v -> d.dismiss());
        bar.addView(back, dp(64), MATCH_PARENT);
        bar.addView(action(StorageData.NAMES[kind]), new LayoutParams(0, MATCH_PARENT, 1));
        TextView copyKey = action("复制键名");
        copyKey.setOnClickListener(v -> Detail.copy(host, item.key, true));
        bar.addView(copyKey, dp(74), MATCH_PARENT);
        TextView copyValue = action(clipped ? "复制片段" : "复制原值");
        copyValue.setOnClickListener(v -> Detail.copy(host, value, true));
        bar.addView(copyValue, dp(74), MATCH_PARENT);
        TextView name = label(15, INK);
        name.setText(item.label());
        name.setMaxLines(3);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(name);
        TextView meta = label(12, DIM);
        meta.setMaxLines(4);
        meta.setText(origin.getText() + (item.meta.isEmpty()
                ? " · " + (clipped ? "长文本" : value.length() + " 个 UTF-16 单元") : "\n" + item.meta));
        box.addView(meta);
        CodeReader reader = new CodeReader(host, true);
        box.addView(reader, new LayoutParams(MATCH_PARENT, 0, 1));
        String notice = clipped ? "值过长，仅展示前 " + value.length() + " 个 UTF-16 单元" : value.isEmpty() ? "值为空字符串" : "";
        reader.show(value, CodeDocument.language("", value), notice, !clipped);
        d.setContentView(box);
        d.setOnDismissListener(ignored -> {
            reader.clear();
            if (dialog == d) dialog = null;
        });
        d.show();
        d.getWindow().setLayout(MATCH_PARENT, MATCH_PARENT);
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private final class Rows extends BaseAdapter {
        public int getCount() { return visible.size(); }
        public Object getItem(int i) { return visible.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View old, ViewGroup parent) {
            LinearLayout row = (LinearLayout) old;
            if (row == null) {
                row = new LinearLayout(host);
                row.setOrientation(VERTICAL);
                row.setPadding(0, dp(6), 0, dp(6));
                TextView key = label(14, INK);
                key.setSingleLine();
                key.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                row.addView(key);
                TextView meta = label(12, DIM);
                meta.setMaxLines(2);
                meta.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(meta);
            }
            StorageData.Item item = visible.get(i);
            ((TextView) row.getChildAt(0)).setText(item.label() + "  ›");
            TextView meta = (TextView) row.getChildAt(1);
            meta.setVisibility(item.meta.isEmpty() ? GONE : VISIBLE);
            meta.setText(item.meta);
            return row;
        }
    }
}
