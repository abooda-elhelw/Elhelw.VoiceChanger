package com.elhelw.voicechanger;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Round record control: mic glyph when idle, live level ring and stop when recording. */
public class RecordButton extends View {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean recording;
    private float level;
    private String time = "";

    public RecordButton(Context c) {
        super(c);
        setContentDescription("زرار التسجيل");
    }

    public void setRecording(boolean r) {
        recording = r;
        if (!r) level = 0;
        invalidate();
    }

    public void setLevel(float v) {
        level = Math.max(0f, Math.min(1f, v));
        if (recording) invalidate();
    }

    public void setTime(String t) {
        time = t == null ? "" : t;
        if (recording) invalidate();
    }

    private float dp(float v) {
        return getResources().getDisplayMetrics().density * v;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float r = Math.min(w, h) / 2f - dp(2);
        float ri = r * 0.80f;

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(dp(1.2f), r * 0.03f));
        p.setColor(Ui.BORDER);
        canvas.drawCircle(cx, cy, r, p);

        if (recording) {
            p.setColor(Ui.LIME);
            p.setStrokeWidth(Math.max(dp(2f), r * 0.055f));
            p.setStrokeCap(Paint.Cap.ROUND);
            RectF oval = new RectF(cx - r * 0.93f, cy - r * 0.93f, cx + r * 0.93f, cy + r * 0.93f);
            canvas.drawArc(oval, -90f, Math.max(10f, level * 350f), false, p);
        }

        p.setStrokeCap(Paint.Cap.BUTT);
        if (recording) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.SURFACE2);
            canvas.drawCircle(cx, cy, ri, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(dp(1.2f), r * 0.025f));
            p.setColor(Ui.LIME);
            canvas.drawCircle(cx, cy, ri, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.LIME);
            float s = ri * 0.52f;
            float cyc = cy - ri * 0.18f;
            canvas.drawRoundRect(new RectF(cx - s / 2f, cyc - s / 2f, cx + s / 2f, cyc + s / 2f),
                    s * 0.26f, s * 0.26f, p);
            if (time.length() > 0) {
                p.setColor(Ui.TEXT);
                p.setTextSize(ri * 0.34f);
                p.setTypeface(Ui.tf(getContext(), true));
                p.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(time, cx, cy + ri * 0.74f, p);
            }
        } else {
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.LIME);
            canvas.drawCircle(cx, cy, ri, p);

            p.setColor(Ui.ON_LIME);
            float bw = ri * 0.34f;
            canvas.drawRoundRect(new RectF(cx - bw / 2f, cy - ri * 0.54f, cx + bw / 2f, cy + ri * 0.06f),
                    bw / 2f, bw / 2f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(dp(1.6f), ri * 0.075f));
            p.setStrokeCap(Paint.Cap.ROUND);
            RectF o2 = new RectF(cx - ri * 0.42f, cy - ri * 0.34f, cx + ri * 0.42f, cy + ri * 0.50f);
            canvas.drawArc(o2, 0f, 180f, false, p);
            canvas.drawLine(cx, cy + ri * 0.50f, cx, cy + ri * 0.70f, p);
        }
    }
}
