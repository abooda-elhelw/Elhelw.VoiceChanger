package com.elhelw.voicechanger;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {

    public static final int SRC_MIC = 0;
    public static final int SRC_INTERNAL = 1;

    public static final int DEST_MUSIC = 0;
    public static final int DEST_DOWNLOADS = 1;
    public static final int DEST_RECORDINGS = 2;
    public static final int DEST_CUSTOM = 3;

    private static final String NAME = "sawtak";

    private Prefs() {}

    public static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static int source(Context c) {
        return sp(c).getInt("source", SRC_MIC);
    }

    public static void setSource(Context c, int v) {
        sp(c).edit().putInt("source", v).apply();
    }

    public static int dest(Context c) {
        return sp(c).getInt("dest", DEST_MUSIC);
    }

    public static void setDest(Context c, int v) {
        sp(c).edit().putInt("dest", v).apply();
    }

    public static String tree(Context c) {
        return sp(c).getString("tree", "");
    }

    public static void setTree(Context c, String uri) {
        sp(c).edit().putString("tree", uri == null ? "" : uri).apply();
    }

    public static String treeName(Context c) {
        return sp(c).getString("tree_name", "مجلد مخصص");
    }

    public static void setTreeName(Context c, String n) {
        sp(c).edit().putString("tree_name", n == null ? "مجلد مخصص" : n).apply();
    }

    public static int effect(Context c) {
        return sp(c).getInt("effect", 1);
    }

    public static void setEffect(Context c, int v) {
        sp(c).edit().putInt("effect", v).apply();
    }

    public static int strength(Context c) {
        return sp(c).getInt("strength", 5);
    }

    public static void setStrength(Context c, int v) {
        sp(c).edit().putInt("strength", v).apply();
    }

    public static double strengthValue(Context c) {
        return 0.5 + strength(c) * 0.1;
    }

    public static boolean overlay(Context c) {
        return sp(c).getBoolean("overlay", false);
    }

    public static void setOverlay(Context c, boolean v) {
        sp(c).edit().putBoolean("overlay", v).apply();
    }

    public static boolean vibrate(Context c) {
        return sp(c).getBoolean("vibrate", true);
    }

    public static void setVibrate(Context c, boolean v) {
        sp(c).edit().putBoolean("vibrate", v).apply();
    }

    public static boolean autoShare(Context c) {
        return sp(c).getBoolean("autoshare", false);
    }

    public static void setAutoShare(Context c, boolean v) {
        sp(c).edit().putBoolean("autoshare", v).apply();
    }

    public static int bubbleX(Context c) {
        return sp(c).getInt("bx", -1);
    }

    public static int bubbleY(Context c) {
        return sp(c).getInt("by", -1);
    }

    public static void setBubblePos(Context c, int x, int y) {
        sp(c).edit().putInt("bx", x).putInt("by", y).apply();
    }

    public static boolean amoled(Context c) {
        return sp(c).getBoolean("amoled", false);
    }

    public static void setAmoled(Context c, boolean v) {
        sp(c).edit().putBoolean("amoled", v).apply();
    }

    public static String destLabel(Context c) {
        switch (dest(c)) {
            case DEST_DOWNLOADS:
                return "Downloads/غيّر صوتك";
            case DEST_RECORDINGS:
                return "Recordings/غيّر صوتك";
            case DEST_CUSTOM:
                return treeName(c);
            default:
                return "Music/غيّر صوتك";
        }
    }
}
