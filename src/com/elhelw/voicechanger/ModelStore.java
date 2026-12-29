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
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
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

    public static final String CATALOG = BASE + "models.json";

    public static class Remote {
        public String id;
        public String name;
        public String desc;
        public String author;
        public String license;
        public int sr;
        public String gender;
        public String fileName;
        public long size;
        public String sha256;
        public String[] parts;
        public String indexName;
        public long indexSize;
        public String indexSha;
        public String[] indexParts;

        public String label() {
            String g = "female".equalsIgnoreCase(gender) ? "ست" : "راجل";
            return (sr > 0 ? (sr / 1000) + "k" : "") + " · " + g;
        }
    }

    private ModelStore() {}

    /** Reads the shared models.json catalog. */
    public static List<Remote> fetchCatalog() throws Exception {
        String json = httpGet(CATALOG);
        JSONObject root = new JSONObject(json);
        JSONArray arr = root.optJSONArray("models");
        List<Remote> out = new ArrayList<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject m = arr.getJSONObject(i);
            Remote r = new Remote();
            r.id = m.optString("id", "model" + i);
            r.name = m.optString("name", r.id);
            r.desc = m.optString("desc", "");
            r.author = m.optString("author", "");
            r.license = m.optString("license", "");
            r.sr = m.optInt("sr", 40000);
            r.gender = m.optString("gender", "");
            JSONArray files = m.optJSONArray("files");
            if (files == null) continue;
            for (int k = 0; k < files.length(); k++) {
                JSONObject f = files.getJSONObject(k);
                String fn = f.optString("name", "");
                String[] parts = strArray(f.optJSONArray("parts"));
                if (fn.toLowerCase().endsWith(".index") || fn.toLowerCase().endsWith(".bin")) {
                    r.indexName = fn;
                    r.indexSize = f.optLong("size", 0);
                    r.indexSha = f.optString("sha256", "");
                    r.indexParts = parts;
                } else {
                    r.fileName = fn;
                    r.size = f.optLong("size", 0);
                    r.sha256 = f.optString("sha256", "");
                    r.parts = parts;
                }
            }
            if (r.parts != null && r.parts.length > 0) out.add(r);
        }
        return out;
    }

    private static String[] strArray(JSONArray a) {
        if (a == null) return new String[0];
        String[] out = new String[a.length()];
        for (int i = 0; i < a.length(); i++) out[i] = a.optString(i, "");
        return out;
    }

    private static String httpGet(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(30000);
        conn.setInstanceFollowRedirects(true);
        conn.connect();
        int code = conn.getResponseCode();
        if (code != 200) throw new Exception("HTTP " + code);
        InputStream in = conn.getInputStream();
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), "UTF-8");
        } finally {
            in.close();
            conn.disconnect();
        }
    }

    public static File modelFile(Context c, Remote r) {
        return new File(dir(c), r.id + ".onnx");
    }

    public static File indexFile(Context c, Remote r) {
        return new File(dir(c), r.id + ".index");
    }

    public static boolean installed(Context c, Remote r) {
        File f = modelFile(c, r);
        return f.isFile() && (r.size <= 0 || f.length() == r.size);
    }

    public static File indexFor(Context c, File model) {
        if (model == null) return null;
        String n = model.getName();
        String base = n.endsWith(".onnx") ? n.substring(0, n.length() - 5) : n;
        File idx = new File(dir(c), base + ".index");
        return idx.isFile() && idx.length() > 1024 ? idx : null;
    }

    /** Downloads one catalog model (and its index when listed). Returns null on success. */
    public static String downloadModel(Context c, Remote r, Dl cb) {
        File tmp = new File(dir(c), r.id + ".tmp");
        File tmpIdx = new File(dir(c), r.id + ".idx.tmp");
        try {
            long total = r.size + (r.indexParts != null ? r.indexSize : 0);
            fetchParts(r.parts, tmp, "الصوت", cb, 0, total);
            if (r.size > 0 && tmp.length() != r.size) {
                tmp.delete();
                return "حجم الملف مش مطابق";
            }
            if (r.sha256 != null && r.sha256.length() > 0) {
                String h = sha256(tmp);
                if (!h.equalsIgnoreCase(r.sha256)) {
                    tmp.delete();
                    return "sha256 مش مطابق — التنزيل تلف، جرّب تاني";
                }
            }
            File dst = modelFile(c, r);
            if (dst.exists()) dst.delete();
            if (!tmp.renameTo(dst)) return "مش قادر أحفظ الملف";

            if (r.indexParts != null && r.indexParts.length > 0) {
                fetchParts(r.indexParts, tmpIdx, "الفهرس", cb, r.size, total);
                boolean ok = r.indexSize <= 0 || tmpIdx.length() == r.indexSize;
                if (ok && r.indexSha != null && r.indexSha.length() > 0) {
                    ok = sha256(tmpIdx).equalsIgnoreCase(r.indexSha);
                }
                if (ok) {
                    File idxDst = indexFile(c, r);
                    if (idxDst.exists()) idxDst.delete();
                    tmpIdx.renameTo(idxDst);
                } else {
                    tmpIdx.delete();
                }
            }
            return null;
        } catch (Throwable t) {
            return "التنزيل فشل: " + (t.getMessage() == null ? "شبكة" : t.getMessage());
        } finally {
            if (tmp.exists()) tmp.delete();
        }
    }

    private static void fetchParts(String[] parts, File out, String stage, Dl cb, long already, long total)
            throws Exception {
        if (parts == null || parts.length == 0) throw new Exception("مفيش أجزاء");
        OutputStream os = new FileOutputStream(out, false);
        long done = already;
        try {
            for (String part : parts) {
                String url = part.startsWith("http") ? part : BASE + part;
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(20000);
                conn.setReadTimeout(30000);
                conn.setInstanceFollowRedirects(true);
                conn.connect();
                int code = conn.getResponseCode();
                if (code != 200) throw new Exception("HTTP " + code);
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
            if (!n.endsWith(".onnx")) continue;
            if (n.equals("hubert_dyn8.onnx") || n.equals("rmvpe_q8.onnx")) continue;
            if (isBaseFile(c, f)) continue;
            out.add(f);
        }
        return out;
    }

    public static boolean isBaseFile(Context c, File f) {
        try {
            String p = f.getCanonicalPath();
            if (p.equals(hubert(c).getCanonicalPath()) || p.equals(rmvpe(c).getCanonicalPath())) return true;
        } catch (Throwable ignored) {
        }
        String n = f.getName().toLowerCase();
        return n.equals("hubert_dyn8.onnx") || n.equals("rmvpe_q8.onnx");
    }

    public static String selected(Context c) {
        return Prefs.sp(c).getString("model", "");
    }

    public static void setSelected(Context c, String path) {
        Prefs.sp(c).edit().putString("model", path == null ? "" : path).apply();
    }

    public static final int SEL_NONE = 0;
    public static final int SEL_OK = 1;
    public static final int SEL_BAD = 2;

    public static int selectionState(Context c) {
        String p = selected(c);
        if (p == null || p.length() == 0) return SEL_NONE;
        File f = new File(p);
        if (!f.isFile()) return SEL_BAD;
        if (isBaseFile(c, f)) return SEL_BAD;
        return SEL_OK;
    }

    public static File selectedFile(Context c) {
        String p = selected(c);
        if (p == null || p.length() == 0) return null;
        File f = new File(p);
        if (!f.isFile()) return null;
        if (isBaseFile(c, f)) {
            setSelected(c, "");
            return null;
        }
        return f;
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
        if (isBaseFile(c, dst)) {
            dst.delete();
            throw new Exception("ده ملف أساسيات (HuBERT/RMVPE) مش موديل صوت");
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
