package com.phoneinspect;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import java.util.Collections;
import java.util.List;

/** 瀑布图：每行一个请求，横条从开始时刻画到结束时刻，右侧标耗时。 */
final class PerfWaterfallView extends View {

    interface OnBar { void open(Perf.Bar bar); }
    OnBar onBar;
    private static final int[] COLORS = {
            0xFFC58AF9, 0xFF4C8DFF, 0xFFFF7EB6, 0xFFFFB454, 0xFF3FD07A
    };
    private final GestureDetector taps;

    static CharSequence colorLegend(String report) {
        int start = report.lastIndexOf("点行查看详情");
        if (start < 0) return report;
        SpannableString text = new SpannableString(report);
        String[] labels = {"紫 DNS", "蓝 连接", "粉 TLS", "橙 等待", "绿 读取"};
        for (int i = 0; i < labels.length; i++) {
            int pos = report.indexOf(labels[i], start);
            if (pos >= 0) text.setSpan(new ForegroundColorSpan(COLORS[i]), pos,
                    pos + labels[i].length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return text;
    }

    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint durPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint();
    private final float density, scaled;

    private List<Perf.Bar> bars = Collections.emptyList();
    private double maxMs = 1;

    PerfWaterfallView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        scaled = c.getResources().getDisplayMetrics().scaledDensity;

        taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            private Perf.Bar pressed;

            @Override public boolean onDown(MotionEvent e) {
                pressed = hit(e.getY());
                return pressed != null;
            }

            @Override public boolean onSingleTapUp(MotionEvent e) {
                if (pressed == null || pressed != hit(e.getY()) || onBar == null) return false;
                onBar.open(pressed);
                return true;
            }
        });
        taps.setIsLongpressEnabled(false);

        labelPaint.setTextSize(10f * scaled);
        labelPaint.setColor(0xFFC7CDD6);

        durPaint.setTextSize(9f * scaled);
        durPaint.setColor(0xFF9AA4B2);
        durPaint.setTypeface(Typeface.MONOSPACE);
        durPaint.setTextAlign(Paint.Align.RIGHT);

        axisPaint.setTextSize(8.5f * scaled);
        axisPaint.setColor(0xFF6E7681);
        axisPaint.setTypeface(Typeface.MONOSPACE);

        linePaint.setColor(0x14FFFFFF);
        linePaint.setStrokeWidth(dp(1));
        setBackgroundColor(0xFF0F1115);
    }

    private float dp(float v) { return v * density; }

    private Perf.Bar hit(float y) {
        int row = (int) Math.floor((y - dp(16)) / dp(40));
        return row >= 0 && row < bars.size() ? bars.get(row) : null;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        return taps.onTouchEvent(event);
    }

    void setBars(List<Perf.Bar> list) {
        bars = list == null ? Collections.<Perf.Bar>emptyList() : list;
        double mx = 0;
        for (int i = 0; i < bars.size(); i++) {
            Perf.Bar b = bars.get(i);
            mx = Math.max(mx, Math.max(0, b.startMs) + Math.max(0, b.durationMs));
        }
        maxMs = niceCeil(mx);
        requestLayout();
        invalidate();
    }

    /** 1 / 2 / 5 × 10^n 的刻度上限，轴上的数字好读 */
    static double niceCeil(double v) {
        if (v <= 0) return 1;
        double p = Math.pow(10, Math.floor(Math.log10(v)));
        double n = v / p;
        if (n <= 1) return p;
        if (n <= 2) return 2 * p;
        if (n <= 5) return 5 * p;
        return 10 * p;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        if (bars.isEmpty()) {
            setMeasuredDimension(w, 0);
            return;
        }
        int h = (int) Math.ceil(dp(20) + bars.size() * dp(40) + dp(4));
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (bars.isEmpty()) return;
        float width = getWidth();
        if (width <= 0) return;
        float left = dp(10), right = dp(8);
        float labelW = (width - left - right) * 0.36f;
        float durW = dp(46);
        float chartX = left + labelW + dp(6);
        float chartW = width - right - durW - dp(6) - chartX;
        if (chartW < dp(30)) chartW = Math.max(dp(12), width - right - durW - dp(6) - chartX);

        // 顶部刻度：0、中间、上限
        float axisY = dp(11);
        c.drawText("0", chartX, axisY, axisPaint);
        axisPaint.setTextAlign(Paint.Align.CENTER);
        c.drawText(Perf.ms(maxMs / 2), chartX + chartW / 2, axisY, axisPaint);
        axisPaint.setTextAlign(Paint.Align.RIGHT);
        c.drawText(Perf.ms(maxMs), chartX + chartW, axisY, axisPaint);
        axisPaint.setTextAlign(Paint.Align.LEFT);

        float top = dp(16);
        float bottom = top + bars.size() * dp(40);

        // 竖向网格
        float[] lines = {chartX, chartX + chartW / 2, chartX + chartW};
        for (int i = 0; i < lines.length; i++) {
            c.drawLine(lines[i], top, lines[i], bottom, linePaint);
        }

        float rowH = dp(40);
        float y = top;

        for (int i = 0; i < bars.size(); i++) {
            Perf.Bar b = bars.get(i);
            String label = fit(b.label, labelW);
            c.drawText(label, left, y + rowH * 0.59f, labelPaint);

            float start = (float) (Math.max(0, b.startMs) / maxMs);
            float len = (float) (Math.max(0, b.durationMs) / maxMs);
            float sx = chartX + start * chartW;
            float sw = len * chartW;
            if (sw < dp(2)) sw = dp(2);
            if (sx + sw > chartX + chartW) {
                sw = Math.max(dp(2), chartX + chartW - sx);
                if (sx + sw > chartX + chartW) sx = chartX + chartW - sw;
            }
            float bt = y + rowH * 0.34f;
            float bb = y + rowH * 0.66f;
            barPaint.setColor(0xFF606A79);
            c.drawRect(sx, bt, sx + sw, bb, barPaint);
            if (b.durationMs > 0) {
                for (Perf.Phase part : b.phases) {
                    barPaint.setColor(COLORS[part.index]);
                    c.drawRect(sx + (float) (sw * part.begin / b.phaseSpan()), bt,
                            sx + (float) (sw * part.end / b.phaseSpan()), bb, barPaint);
                }
            }
            c.drawLine(left, y + rowH, width - right, y + rowH, linePaint);

            c.drawText(Perf.ms(b.durationMs), width - right, y + rowH * 0.59f, durPaint);
            y += rowH;
        }
    }

    private String fit(String s, float maxW) {
        if (s == null) return "";
        if (labelPaint.measureText(s) <= maxW) return s;
        String ell = "…";
        float ew = labelPaint.measureText(ell);
        int n = s.length();
        while (n > 0 && labelPaint.measureText(s, 0, n) + ew > maxW) n--;
        return s.substring(0, n) + ell;
    }
}
