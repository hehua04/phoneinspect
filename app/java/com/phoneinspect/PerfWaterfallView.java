package com.phoneinspect;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import java.util.Collections;
import java.util.List;

/** 瀑布图：每行一个请求，横条从开始时刻画到结束时刻，右侧标耗时。 */
final class PerfWaterfallView extends View {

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
        int h = (int) Math.ceil(dp(20) + bars.size() * dp(22) + dp(4));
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
        float bottom = top + bars.size() * dp(22);

        // 竖向网格
        float[] lines = {chartX, chartX + chartW / 2, chartX + chartW};
        for (int i = 0; i < lines.length; i++) {
            c.drawLine(lines[i], top, lines[i], bottom, linePaint);
        }

        float rowH = dp(22);
        float y = top;
        RectF rect = new RectF();
        for (int i = 0; i < bars.size(); i++) {
            Perf.Bar b = bars.get(i);
            String label = fit(b.label, labelW);
            c.drawText(label, left, y + rowH * 0.67f, labelPaint);

            float start = (float) (Math.max(0, b.startMs) / maxMs);
            float len = (float) (Math.max(0, b.durationMs) / maxMs);
            float sx = chartX + start * chartW;
            float sw = len * chartW;
            if (sw < dp(2)) sw = dp(2);
            if (sx + sw > chartX + chartW) {
                sw = Math.max(dp(2), chartX + chartW - sx);
                if (sx + sw > chartX + chartW) sx = chartX + chartW - sw;
            }
            barPaint.setColor(colorOf(b.kind));
            float bt = y + rowH * 0.28f;
            float bb = y + rowH * 0.72f;
            rect.set(sx, bt, sx + sw, bb);
            c.drawRoundRect(rect, dp(2), dp(2), barPaint);

            c.drawText(Perf.ms(b.durationMs), width - right, y + rowH * 0.67f, durPaint);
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

    private static int colorOf(String kind) {
        if ("文档".equals(kind)) return 0xFF4C8DFF;
        if ("脚本".equals(kind)) return 0xFFFFB454;
        if ("样式".equals(kind)) return 0xFFC58AF9;
        if ("图片".equals(kind)) return 0xFF3FD07A;
        if ("字体".equals(kind)) return 0xFFFF7EB6;
        if ("请求".equals(kind) || "数据".equals(kind)) return 0xFF4DD0E1;
        if ("媒体".equals(kind)) return 0xFFFF8A65;
        return 0xFF8B929E;
    }
}
