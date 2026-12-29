package com.elhelw.voicechanger;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/** Base assets (HuBERT + RMVPE) and the user's imported RVC ONNX models. */
public final class ModelStore {

    public static final String BASE = "https://raw.githubusercontent.com/abooda-elhelw/MicMask-Egyptian-Voices/main/";

    public static final String[] HUBERT_PARTS = {"hub.part0", "hub.part1", "hub.part2", "hub.part3", "hub.part4"};
    public static final long HUBERT_SIZE = 123262434L;
    public static final String HUBERT_SHA = "a2e68d92b6f172c5bbffcae0c957c21e2edfd638f91bd1833ecdd6c176f65cd0";

    public static final String[] RMVPE_PARTS = {"rmv.part0", "rmv.part1", "rmv.part2", "rmv.part3"};
    public static final long RMVPE_SIZE = 98579742L;
    public static final String RMVPE_SHA = "ef3d4ffedb4da891b5535c055211d39918fd45839159191e7588c847bbb84129";

    public interface Dl {
        void onProgress(String stage, long done, long total);
    }

    private ModelStore() {}

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "models");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File hubert(Context c) {
        return new File(dir(c), "hubert_dyn8.onnx");
    }

    public static File rmvpe(Context c) {
        return new File(dir(c), "rmvpe_q8.onnx");
    }

    public static boolean basicsReady(Context c) {
        return hubert(c).isFile() && hubert(c).length() == HUBERT_SIZE
                && rmvpe(c).isFile() && rmvpe(c).length() == RMVPE_SIZE;
    }

    public static long basicsBytes(Context c) {
        long n = 0;
        if (hubert(c).isFile()) n += hubert(c).length();
        if (rmvpe(c).isFile()) n += rmvpe(c).length();
        return n;
    }

    public static List<File> models(Context c) {
        List<File> out = new ArrayList<>();
        File[] all = dir(c).listFiles();
        if (all == null) return out;
        for (File f : all) {
            String n = f.getName();
            if (n.endsWith(".onnx") && !n.equals("hubert_dyn8.onnx") && !n.equals("rmvpe_q8.onnx")) {
                out.add(f);
            }
        }
        return out;
    }

    public static String selected(Context c) {
        return Prefs.sp(c).getString("model", "");
    }

    public static void setSelected(Context c, String path) {
        Prefs.sp(c).edit().putString("model", path == null ? "" : path).apply();
    }

    public static File selectedFile(Context c) {
        String p = selected(c);
        if (p == null || p.length() == 0) return null;
        File f = new File(p);
        return f.isFile() ? f : null;
    }

    public static boolean ready(Context c) {
        return basicsReady(c) && selectedFile(c) != null;
    }

    public static File importModel(Context c, Uri uri, String name) throws Exception {
        String clean = name == null ? "model.onnx" : name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (!clean.toLowerCase().endsWith(".onnx")) clean = clean + ".onnx";
        File dst = new File(dir(c), clean);
        InputStream in = c.getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("مش قادر أقرأ الملف");
        try {
            OutputStream out = new FileOutputStream(dst);
            try {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            } finally {
                out.close();
            }
        } finally {
            in.close();
        }
        if (dst.length() < 1024 * 1024) {
            dst.delete();
            throw new Exception("الملف صغير أوي — مش موديل ONNX");
        }
        return dst;
    }

    /** Downloads HuBERT + RMVPE once. Returns null on success, else an Arabic error. */
    public static String downloadBasics(Context c, Dl cb) {
        File hubTmp = new File(dir(c), "hubert.tmp");
        File rmvTmp = new File(dir(c), "rmvpe.tmp");
        try {
            fetch(HUBERT_PARTS, hubTmp, "HuBERT", cb, 0, HUBERT_SIZE + RMVPE_SIZE);
            if (hubTmp.length() != HUBERT_SIZE || !HUBERT_SHA.equals(sha256(hubTmp))) {
                hubTmp.delete();
                return "ملف HuBERT مش مطابق — جرّب تاني";
            }
            fetch(RMVPE_PARTS, rmvTmp, "RMVPE", cb, HUBERT_SIZE, HUBERT_SIZE + RMVPE_SIZE);
            if (rmvTmp.length() != RMVPE_SIZE || !RMVPE_SHA.equals(sha256(rmvTmp))) {
                rmvTmp.delete();
                return "ملف RMVPE مش مطابق — جرّب تاني";
            }
            File h = hubert(c);
            File r = rmvpe(c);
            if (h.exists()) h.delete();
            if (r.exists()) r.delete();
            if (!hubTmp.renameTo(h) || !rmvTmp.renameTo(r)) return "مش قادر أحفظ الملفات";
            return null;
        } catch (Throwable t) {
            return "التنزيل فشل: " + (t.getMessage() == null ? "شبكة" : t.getMessage());
        } finally {
            if (hubTmp.exists() && !hubTmp.renameTo(hubert(c))) hubTmp.delete();
        }
    }

    private static void fetch(String[] parts, File out, String stage, Dl cb, long already, long total)
            throws Exception {
        OutputStream os = new FileOutputStream(out, false);
        long done = already;
        try {
            for (String part : parts) {
                URL url = new URL(BASE + part);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(20000);
                conn.setReadTimeout(30000);
                conn.setInstanceFollowRedirects(true);
                conn.connect();
                int code = conn.getResponseCode();
                if (code != 200) throw new Exception("HTTP " + code + " على " + part);
                InputStream in = conn.getInputStream();
                try {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        os.write(buf, 0, n);
                        done += n;
                        if (cb != null) cb.onProgress(stage, done, total);
                    }
                } finally {
                    in.close();
                }
                conn.disconnect();
            }
        } finally {
            os.close();
        }
    }

    public static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        FileInputStream in = new FileInputStream(f);
        try {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        } finally {
            in.close();
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
