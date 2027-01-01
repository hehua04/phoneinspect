package com.phoneinspect;

import android.content.Context;
import android.graphics.Typeface;
import android.text.*;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

import java.util.BitSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static android.view.ViewGroup.LayoutParams.*;

/** Shared virtualized source/body reader. All offsets and clipboard data refer to the backing text. */
final class CodeReader extends LinearLayout {
    private static final int INK = 0xFFDAE2EC, MUTED = 0xFF98A6B8, BLUE = 0xFF87BCFF;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "PhoneInspect-reader");
        t.setDaemon(true);
        return t;
    });
    private final ListView list;
    private final Rows rows = new Rows();
    private final LinearLayout findBar;
    private final TextView result, status, format, highlight, wrapping, exactButton, numbers;
    private final EditText query;
    private final BitSet folded = new BitSet();
    private BitSet hits = new BitSet();
    private int hit = -1, ordinal, total, querySize, range = -1;
    private boolean exact, color = true, wrap = true, gutter = true, pretty;
    private int font = 12;
    private String original, notice = "";
    private boolean headers;
    private final android.util.LruCache<Integer, CharSequence> styledRows = new android.util.LruCache<>(48);
    private int language;
    private volatile int revision, searchId;
    private CodeDocument doc;
    private int[] visible;
    private final Runnable findLater = () -> search();

    private final boolean sensitive;
    private Runnable pauseLive;

    void followMessages(Runnable pause) {
        pauseLive = pause;
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            public void onScrollStateChanged(AbsListView v, int state) {
                if (state == SCROLL_STATE_TOUCH_SCROLL) pause.run();
            }
            public void onScroll(AbsListView v, int first, int count, int total) {}
        });
    }

    CodeReader(Context c) { this(c, false); }

    CodeReader(Context c, boolean sensitive) {
        super(c);
        this.sensitive = sensitive;
        setOrientation(VERTICAL);
        setBackgroundColor(0xFF10141A);
        HorizontalScrollView tools = new HorizontalScrollView(c);
        tools.setHorizontalScrollBarEnabled(false);
        LinearLayout bar = new LinearLayout(c);
        bar.setBackgroundColor(0xFF191F28);
        tools.addView(bar);
        addView(tools, MATCH_PARENT, dp(36));
        button(bar, "搜索", this::openSearch);
        format = button(bar, "原文", () -> load(!pretty));
        button(bar, "复制", () -> {
            if (doc != null) Detail.copy(c, headers ? original : doc.text, sensitive);
        });
        highlight = button(bar, "高亮", () -> { color = !color; restyle(); });
        wrapping = button(bar, "换行", () -> { wrap = !wrap; restyle(); });
        numbers = button(bar, "行号", () -> { gutter = !gutter; restyle(); });
        button(bar, "A−", () -> { font = Math.max(9, font - 1); restyle(); });
        button(bar, "A+", () -> { font = Math.min(22, font + 1); restyle(); });

        findBar = new LinearLayout(c);
        findBar.setBackgroundColor(0xFF202A37);
        findBar.setGravity(Gravity.CENTER_VERTICAL);
        addView(findBar, MATCH_PARENT, dp(40));
        findBar.setVisibility(GONE);
        query = new EditText(c);
        query.setTextColor(INK);
        query.setTextSize(13);
        query.setHint("搜索当前文本");
        query.setHintTextColor(MUTED);
        query.setBackgroundColor(0xFF10141A);
        query.setPadding(dp(8),0,dp(4),0);
        query.setSingleLine();
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        query.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        query.setFilters(new InputFilter[]{new InputFilter.LengthFilter(512)});
        findBar.addView(query, new LayoutParams(0, dp(34), 1));
        result = label("", MUTED);
        result.setTextSize(10);
        findBar.addView(result);
        exactButton = button(findBar, "Aa", () -> { exact = !exact; schedule(); });
        button(findBar, "↑", () -> move(-1));
        button(findBar, "↓", () -> move(1));
        button(findBar, "关闭", this::closeSearch);
        query.setOnEditorActionListener((v, id, e) -> { if (hit >= 0) jump(); hideIme(); return true; });
        query.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) { schedule(); }
        });

        status = label("", 0xFFFFC276);
        status.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        status.setPadding(dp(10), dp(4), dp(10), dp(4));
        status.setVisibility(GONE);
        addView(status, MATCH_PARENT, WRAP_CONTENT);
        list = new ListView(c);
        list.setDivider(null);
        list.setItemsCanFocus(true);
        list.setAdapter(rows);
        addView(list, new LayoutParams(MATCH_PARENT, 0, 1));
        restyle();
    }

    private int dp(int n) { return PanelAdapter.dp(getContext(), n); }
    private TextView label(String name, int ink) {
        TextView v = new TextView(getContext());
        v.setText(name);
        v.setTextColor(ink);
        v.setGravity(Gravity.CENTER);
        v.setTextSize(12);
        return v;
    }

    private TextView button(LinearLayout parent, String name, Runnable action) {
        TextView v = label(name, INK);
        v.setPadding(dp(10), 0, dp(10), 0);
        v.setMinWidth(dp(40));
        v.setOnClickListener(x -> action.run());
        parent.addView(v, WRAP_CONTENT, MATCH_PARENT);
        return v;
    }

    void showHeaders(String text) {
        headers = true;
        show(text, CodeDocument.HEADERS, text.isEmpty() ? "没有可用的头信息" : "", true);
    }

    void show(String text, int lang, String info, boolean complete) {
        if (original == text && language == lang && notice.equals(info)) return;
        original = text;
        language = lang;
        notice = info;
        format.setVisibility((headers || lang == CodeDocument.JSON) && complete && !text.isEmpty() ? VISIBLE : GONE);
        load(format.getVisibility() == VISIBLE);
    }

    void clear() {
        revision++;
        searchId++;
        removeCallbacks(findLater);
        original = null;
        doc = null;
        visible = null;
        range = -1;
        folded.clear();
        resetHits();
        rows.notifyDataSetChanged();
    }

    private void load(boolean formatted) {
        if (original == null) return;
        int id = ++revision;
        String input = original;
        int lang = language;
        pretty = formatted;
        format.setText(pretty ? "原文" : headers ? "分行" : "格式化");
        folded.clear();
        range = -1;
        visible = null;
        resetHits();
        if (pauseLive == null || input.isEmpty() || doc == null) {
            doc = null;
            rows.notifyDataSetChanged();
            message(input.isEmpty() ? notice : "正在准备文本…");
        }
        if (input.isEmpty()) return;
        WORK.execute(() -> {
            if (id != revision) return;
            JsonLayout.Result json = formatted && !headers ? JsonLayout.parse(input) : null;
            String display = formatted && headers ? CodeDocument.headerLayout(input) : input;
            if (id != revision) return;
            // Expose the line index first. On large documents syntax state can finish later.
            CodeDocument model = json == null ? new CodeDocument(display, lang, null, true)
                    : new CodeDocument(json.text, lang, json.foldEnd, true);
            post(() -> {
                if (id != revision) return;
                styledRows.evictAll();
                doc = model;
                if (formatted && !headers && json == null) {
                    pretty = false;
                    format.setVisibility(GONE);
                    notice = "JSON 无法完整解析或超出格式化限制，已显示原文";
                }
                message(notice);
                rows.notifyDataSetChanged();
                list.setSelection(pauseLive == null ? 0 : Math.max(0, rows.getCount() - 1));
                if (findBar.getVisibility() == VISIBLE) schedule();
            });
            if (id != revision || !model.prepareSyntax()) return;
            post(() -> {
                if (id == revision && doc == model && color) {
                    styledRows.evictAll();
                    rows.notifyDataSetChanged();
                }
            });
        });
    }

    private void message(String text) {
        status.setText(text);
        status.setVisibility(text.isEmpty() ? GONE : VISIBLE);
    }

    private void restyle() {
        styledRows.evictAll();
        highlight.setTextColor(color ? BLUE : MUTED);
        wrapping.setTextColor(wrap ? BLUE : MUTED);
        numbers.setTextColor(gutter ? BLUE : MUTED);
        rows.notifyDataSetChanged();
    }

    private void openSearch() {
        if (pauseLive != null) pauseLive.run();
        if (original == null || original.isEmpty()) return;
        if (!folded.isEmpty()) {
            styledRows.evictAll();
            visible = null;
            folded.clear();
            rows.notifyDataSetChanged();
        }
        findBar.setVisibility(VISIBLE);
        query.requestFocus();
        query.post(() -> {
            if (query.isShown()) getContext().getSystemService(InputMethodManager.class)
                    .showSoftInput(query, InputMethodManager.SHOW_IMPLICIT);
        });
        schedule();
    }

    private void hideIme() {
        if (query.hasFocus()) getContext().getSystemService(InputMethodManager.class)
                .hideSoftInputFromWindow(query.getWindowToken(), 0);
        query.clearFocus();
    }

    boolean closeSearch() {
        if (range != -1) { range = -1; message(notice); if (findBar.getVisibility() != VISIBLE) return true; }
        if (findBar.getVisibility() != VISIBLE) return false;
        hideIme();
        findBar.setVisibility(GONE);
        resetHits();
        rows.notifyDataSetChanged();
        return true;
    }

    private void resetHits() {
        searchId++;
        styledRows.evictAll();
        removeCallbacks(findLater);
        hits = new BitSet();
        hit = -1;
        total = ordinal = querySize = 0;
        result.setText("");
    }

    private void schedule() {
        resetHits();
        exactButton.setTextColor(exact ? BLUE : MUTED);
        if (query.length() > 0) {
            result.setText(" … ");
            postDelayed(findLater, 145);
        } else rows.notifyDataSetChanged();
    }

    private void search() {
        int id = ++searchId;
        CodeDocument model = doc;
        if (model == null) return;
        String q = query.getText().toString();
        boolean sensitive = exact;
        WORK.execute(() -> {
            if (id != searchId) return;
            BitSet found = model.find(q, sensitive);
            int count = found.cardinality();
            post(() -> {
                if (id != searchId || doc != model) return;
                hits = found;
                total = count;
                querySize = q.length();
                hit = hits.nextSetBit(0);
                ordinal = total == 0 ? 0 : 1;
                jump();
            });
        });
    }

    private void move(int direction) {
        if (total == 0) return;
        ordinal = (ordinal - 1 + direction + total) % total + 1;
        if (direction > 0) {
            hit = hits.nextSetBit(hit + 1);
            if (hit < 0) hit = hits.nextSetBit(0);
        } else {
            hit = hits.previousSetBit(hit - 1);
            if (hit < 0) hit = hits.length() - 1;
        }
        jump();
    }

    private void jump() {
        styledRows.evictAll();
        result.setText(" " + ordinal + "/" + total);
        rows.notifyDataSetChanged();
        if (hit < 0 || doc == null) return;
        int row = doc.rowAt(hit);
        int target = hit - doc.start(row);
        int generation = searchId, offset = hit;
        list.setSelectionFromTop(row, 0);
        list.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            public boolean onPreDraw() {
                list.getViewTreeObserver().removeOnPreDrawListener(this);
                if (generation == searchId && offset == hit) reveal(row, target);
                return true;
            }
        });
    }

    private void reveal(int row, int target) {
        int i = row - list.getFirstVisiblePosition();
        if (i < 0 || i >= list.getChildCount()) return;
        Row v = (Row) list.getChildAt(i);
        Layout layout = v.code.getLayout();
        if (layout == null || target > v.code.length()) return;
        if (v.horizontal == null) {
            int y = layout.getLineTop(layout.getLineForOffset(target));
            if (v.getTop() + y > list.getHeight() / 2) list.setSelectionFromTop(row, -y + dp(6));
        } else v.horizontal.scrollTo(Math.max(0, (int) layout.getPrimaryHorizontal(target)-dp(16)), 0);
    }

    private void toggle(int row) {
        if (doc == null || row >= doc.count || doc.foldEnd(row) == 0 || findBar.getVisibility() == VISIBLE) return;
        styledRows.remove(row);
        folded.flip(row);
        visible = doc.visible(folded);
        rows.notifyDataSetChanged();
    }

    // Long-press two line numbers to copy an exact range including original line endings.
    private boolean range(int row) {
        if (doc == null || row >= doc.count) return false;
        if (headers) {
            int at = doc.start(row);
            int start = doc.text.lastIndexOf('\n', at-1) + 1;
            if (pretty && doc.text.startsWith("  ", start)) start = doc.text.lastIndexOf('\n', start-2)+1;
            int end = doc.text.indexOf('\n', start);
            if (pretty && end >= 0 && doc.text.startsWith("  ", end+1)) end = doc.text.indexOf('\n', end+1);
            String field = doc.text.substring(start, end < 0 ? doc.text.length() : end);
            Detail.copy(getContext(), pretty ? field.replace("\n  ", " ") : field, sensitive);
            return true;
        }
        if (range < 0) {
            range = row;
            message("已选起点，长按结束行号复制 · 返回取消");
        } else {
            int first = Math.min(range, row), last = Math.max(range, row);
            Detail.copy(getContext(), doc.text.substring(doc.start(first), doc.end(last)), sensitive);
            range = -1;
            message(notice);
        }
        return true;
    }

    private final class Rows extends BaseAdapter {
        public int getCount() { return doc == null ? 0 : visible == null ? doc.count : visible.length; }
        public Integer getItem(int i) { return visible == null ? i : visible[i]; }
        public long getItemId(int i) { return getItem(i); }
        public int getViewTypeCount() { return 2; }
        public int getItemViewType(int i) { return wrap ? 0 : 1; }
        public View getView(int i, View old, ViewGroup parent) {
            Row row = old == null ? new Row(wrap) : (Row) old;
            row.bind(getItem(i));
            return row;
        }
    }

    private final class Row extends LinearLayout {
        final TextView number = label("", MUTED);
        final TextView code = label("", INK);
        final HorizontalScrollView horizontal;
        int position;

        Row(boolean wrapping) {
            super(CodeReader.this.getContext());
            setOrientation(HORIZONTAL);
            setGravity(Gravity.TOP);
            number.setPadding(0, dp(1), dp(6), dp(1));
            number.setGravity(Gravity.END);
            number.setOnClickListener(v -> toggle(position));
            number.setOnLongClickListener(v -> range(position));
            addView(number, dp(54), WRAP_CONTENT);
            code.setGravity(Gravity.START);
            code.setTypeface(Typeface.MONOSPACE);
            code.setTextIsSelectable(true);
            code.setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE);
            code.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
            code.setPadding(dp(5), dp(1), dp(6), dp(1));
            if (wrapping) {
                horizontal = null;
                addView(code, new LayoutParams(0, WRAP_CONTENT, 1));
            } else {
                horizontal = new HorizontalScrollView(getContext());
                horizontal.addView(code, WRAP_CONTENT, WRAP_CONTENT);
                addView(horizontal, new LayoutParams(0, WRAP_CONTENT, 1));
            }
        }

        void bind(int r) {
            position = r;
            boolean expandable = doc.foldEnd(r) > 0 && findBar.getVisibility() != VISIBLE;
            number.setVisibility(gutter || (doc.folds != null && findBar.getVisibility() != VISIBLE) ? VISIBLE : GONE);
            number.setTextSize(Math.min(12, font - 1));
            number.setTextColor(expandable ? BLUE : MUTED);
            number.setText((expandable ? folded.get(r) ? "▸ " : "▾ " : "") +
                    (!gutter ? "" : doc.continuation(r) ? "↳" : String.valueOf(doc.line(r)+1)));
            code.setTextSize(TypedValue.COMPLEX_UNIT_SP, font);
            code.setText(styled(r));
            if (horizontal != null) horizontal.scrollTo(0, 0);
        }
    }

    private CharSequence styled(int r) {
        CharSequence cached = styledRows.get(r);
        if (cached != null) return cached;
        int start = doc.start(r), end = doc.end(r);
        String slice = doc.text.substring(start, end);
        if (folded.get(r)) slice += " …";
        if (!color && total == 0) return slice;
        SpannableString out = new SpannableString(slice);
        if (color) {
            Syntax.Sink spans = new Syntax.Sink() {
                int from = -1, to, ink;
                public void paint(int a, int b, int next) {
                    if (from >= 0 && (a != to || ink != next)) {
                        out.setSpan(new ForegroundColorSpan(ink), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        from = -1;
                    }
                    if (a < 0) return;
                    if (from < 0) from = a;
                    to = b;
                    ink = next;
                    if (b == end - start) {
                        out.setSpan(new ForegroundColorSpan(ink), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        from = -1;
                    }
                }
            };
            doc.color(r, spans);
            spans.paint(-1, -1, 0); // Flush the last run when followed by plain text.
        }
        if (total > 0) {
            for (int h = hits.nextSetBit(Math.max(0,start-querySize+1)); h >= 0 && h < end; h = hits.nextSetBit(h+1)) {
                int a = Math.max(start, h) - start, b = Math.min(end, h+querySize) - start;
                if (b > a) out.setSpan(new BackgroundColorSpan(h == hit ? 0xFFD46510 : 0xFF776011), a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        styledRows.put(r, out);
        return out;
    }
}
