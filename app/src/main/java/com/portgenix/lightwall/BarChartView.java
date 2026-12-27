package com.portgenix.lightwall;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import com.google.android.material.color.MaterialColors;

/**
 * Minimal vertical bar chart for the statistics screen: one bar per bucket, the peak value
 * at the top left, and a label under every {@code labelEvery}-th bar.
 */
public class BarChartView extends View {

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bar = new RectF();

    private int[] values = new int[0];
    private String[] labels = new String[0];
    private int labelEvery = 1;

    public BarChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        barPaint.setColor(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary));
        int textColor = MaterialColors.getColor(this, android.R.attr.textColorSecondary);
        axisPaint.setColor(textColor);
        axisPaint.setAlpha(80);
        axisPaint.setStrokeWidth(dp(1));
        textPaint.setColor(textColor);
        textPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11,
                getResources().getDisplayMetrics()));
    }

    /** {@code labels} has one entry per value; only every {@code labelEvery}-th is drawn. */
    public void setData(int[] values, String[] labels, int labelEvery) {
        this.values = values;
        this.labels = labels;
        this.labelEvery = Math.max(1, labelEvery);
        int total = 0;
        for (int v : values) total += v;
        setContentDescription(getContext().getString(R.string.stats_chart_description,
                total, max(), values.length));
        invalidate();
    }

    private int max() {
        int max = 0;
        for (int v : values) max = Math.max(max, v);
        return max;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (values.length == 0) return;
        float textHeight = textPaint.getTextSize();
        float top = textHeight + dp(6);
        float bottom = getHeight() - textHeight - dp(6);
        float left = getPaddingLeft();
        float width = getWidth() - getPaddingLeft() - getPaddingRight();
        float slot = width / values.length;
        float gap = Math.min(dp(4), slot * 0.25f);
        int max = max();

        canvas.drawText(String.valueOf(max), left, textHeight, textPaint);
        canvas.drawLine(left, bottom, left + width, bottom, axisPaint);

        for (int i = 0; i < values.length; i++) {
            float x = left + i * slot;
            if (max > 0 && values[i] > 0) {
                // Non-zero buckets stay visible next to a large peak
                float h = Math.max(dp(2), (bottom - top) * values[i] / max);
                bar.set(x + gap / 2, bottom - h, x + slot - gap / 2, bottom);
                canvas.drawRoundRect(bar, dp(2), dp(2), barPaint);
            }
            if (i % labelEvery == 0 && i < labels.length) {
                canvas.drawText(labels[i], x + gap / 2, getHeight() - dp(2), textPaint);
            }
        }
    }
}
