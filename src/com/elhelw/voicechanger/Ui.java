package com.elhelw.voicechanger;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.widget.TextView;

/** Design tokens and small widget helpers for the app. */
public final class Ui {

    public static int BG = 0xFF08070B;
    public static final int SURFACE = 0xFF12101A;
    public static final int SURFACE2 = 0xFF1A1726;
    public static final int BORDER = 0xFF272134;
    public static final int LIME = 0xFFC6FF3D;
    public static final int LIME_SOFT = 0x22C6FF3D;
    public static final int PURPLE = 0xFF7B5CFF;
    public static final int TEXT = 0xFFF6F4FB;
    public static final int DIM = 0xFFA9A2BA;
    public static final int FAINT = 0xFF6E677F;
    public static final int RED = 0xFFFF5470;
    public static final int ON_LIME = 0xFF0B0A10;

    private static Typeface bold;
    private static Typeface regular;

    private Ui() {}

    public static Typeface tf(Context c, boolean b) {
        if (b && bold != null) return bold;
        if (!b && regular != null) return regular;
        Typeface t = null;
        try {
            Typeface.Builder tb = new Typeface.Builder(c.getAssets(), "fonts/Cairo.ttf");
            tb.setFontVariationSettings(b ? "'wght' 700" : "'wght' 500");
            t = tb.build();
        } catch (Throwable e) {
            try {
                t = Typeface.createFromAsset(c.getAssets(), "fonts/Cairo.ttf");
            } catch (Throwable e2) {
                t = Typeface.DEFAULT;
            }
        }
        if (t == null) t = Typeface.DEFAULT;
        if (b) bold = t;
        else regular = t;
        return t;
    }

    public static TextView text(Context c, String s, float sp, int color, boolean b) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(tf(c, b));
        t.setIncludeFontPadding(false);
        return t;
    }

    public static GradientDrawable fill(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    public static GradientDrawable outline(int color, float radius, int strokeW, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        if (strokeW > 0) d.setStroke(strokeW, strokeColor);
        return d;
    }

    public static void ripple(View v) {
        Drawable bg = v.getBackground();
        if (bg == null) return;
        try {
            v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), bg, null));
        } catch (Throwable ignored) {
        }
    }
}
