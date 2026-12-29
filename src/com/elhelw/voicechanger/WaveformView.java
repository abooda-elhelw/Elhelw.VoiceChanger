package com.elhelw.voicechanger;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Draws the recorded envelope, with the played part highlighted. */
public class WaveformView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private short[] pcm;
    private float progress = 0f;

    public WaveformView(Context c) {
        super(c);
    }

    public void setData(short[] data) {
        pcm = data;
        invalidate();
    }

    public void setProgress(float p) {
        progress = Math.max(0f, Math.min(1f, p));
        invalidate();
    }

    private float dp(float v) {
        return getResources().getDisplayMetrics().density * v;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (pcm == null || pcm.length < 64) {
            paint.setColor(0xFF2A2438);
            float y = h / 2f;
            canvas.drawRoundRect(new RectF(0, y - dp(1), w, y + dp(1)), dp(1), dp(1), paint);
            return;
        }
        float barW = dp(3.2f);
        float gap = dp(2.4f);
        int n = Math.max(1, (int) (w / (barW + gap)));
        int per = Math.max(1, pcm.length / n);
        float mid = h / 2f;
        float maxH = h - dp(6);
        float playedX = progress * w;
        for (int i = 0; i < n; i++) {
            int start = i * per;
            int end = Math.min(pcm.length, start + per);
            int peak = 0;
            for (int k = start; k < end; k += 3) {
                int v = Math.abs(pcm[k]);
                if (v > peak) peak = v;
            }
            float v = Math.min(1f, peak / 22000f);
            float bh = dp(3) + v * maxH;
            float left = i * (barW + gap);
            boolean played = left < playedX;
            paint.setColor(played ? Ui.LIME : 0xFF3B3450);
            canvas.drawRoundRect(new RectF(left, mid - bh / 2f, left + barW, mid + bh / 2f),
                    barW / 2f, barW / 2f, paint);
        }
    }
}
