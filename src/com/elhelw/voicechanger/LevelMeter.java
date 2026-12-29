package com.elhelw.voicechanger;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Horizontal level bar with a clipping warning colour. */
public class LevelMeter extends View {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float level;
    private boolean hot;

    public LevelMeter(Context c) {
        super(c);
    }

    public void set(float level, boolean hot) {
        this.level = Math.max(0f, Math.min(1f, level));
        this.hot = hot;
        invalidate();
    }

    private float dp(float v) {
        return getResources().getDisplayMetrics().density * v;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        float r = h / 2f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF231F2E);
        canvas.drawRoundRect(new RectF(0, 0, w, h), r, r, p);

        float fill = Math.max(r * 1.2f, w * level);
        if (level > 0.01f) {
            p.setColor(hot ? Ui.RED : (level > 0.82f ? 0xFFFFC24B : Ui.LIME));
            canvas.drawRoundRect(new RectF(0, 0, Math.min(w, fill), h), r, r, p);
        }

        p.setColor(0x66FFFFFF);
        float x = w * 0.9f;
        canvas.drawRect(new RectF(x, dp(2), x + dp(1.5f), h - dp(2)), p);
    }
}
