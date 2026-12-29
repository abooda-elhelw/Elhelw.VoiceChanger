package com.elhelw.voicechanger;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Writes a take as WAV to the destination chosen in settings. */
public final class Saver {

    public static class Result {
        public String label;
        public Uri uri;
        public String error;
    }

    private Saver() {}

    public static String sampleName() {
        return sampleName(false);
    }

    public static String sampleName(boolean quick) {
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date());
        return (quick ? "voice-sample-30s-" : "voice-sample-") + stamp + ".wav";
    }

    /** Copies an already written WAV file into the destination chosen in settings. */
    public static Result saveFile(Context c, File src, String name) {
        Result r = new Result();
        int dest = Prefs.dest(c);
        try {
            if (dest == Prefs.DEST_CUSTOM) {
                String tree = Prefs.tree(c);
                if (tree != null && tree.length() > 0 && copyTree(c, Uri.parse(tree), name, src)) {
                    r.label = Prefs.treeName(c);
                    return r;
                }
                dest = Prefs.DEST_MUSIC;
            }
            if (Build.VERSION.SDK_INT >= 29) {
                r.uri = copyMediaStore(c, dest, name, src);
                r.label = labelFor(dest);
                return r;
            }
            File dir = new File(Environment.getExternalStoragePublicDirectory(baseDir(dest)), "غيّر صوتك");
            if (!dir.exists() && !dir.mkdirs()) throw new Exception("مش قادر أعمل المجلد");
            File f = new File(dir, name);
            copy(src, f);
            r.label = dir.getAbsolutePath();
            return r;
        } catch (Throwable t) {
            r.error = t.getMessage() == null ? "فشل الحفظ" : t.getMessage();
            return r;
        }
    }

    private static void copy(File src, File dst) throws Exception {
        java.io.InputStream in = new java.io.FileInputStream(src);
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
    }

    private static Uri copyMediaStore(Context c, int dest, String name, File src) throws Exception {
        ContentResolver cr = c.getContentResolver();
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        cv.put(MediaStore.MediaColumns.MIME_TYPE, "audio/wav");
        String rel;
        Uri collection;
        if (dest == Prefs.DEST_DOWNLOADS) {
            collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            rel = Environment.DIRECTORY_DOWNLOADS + "/غيّر صوتك";
        } else {
            collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            rel = Environment.DIRECTORY_MUSIC + "/غيّر صوتك";
        }
        cv.put(MediaStore.MediaColumns.RELATIVE_PATH, rel);
        cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = cr.insert(collection, cv);
        if (uri == null) throw new Exception("insert فشل");
        java.io.InputStream in = new java.io.FileInputStream(src);
        try {
            OutputStream os = cr.openOutputStream(uri);
            try {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            } finally {
                os.close();
            }
        } finally {
            in.close();
        }
        ContentValues done = new ContentValues();
        done.put(MediaStore.MediaColumns.IS_PENDING, 0);
        cr.update(uri, done, null, null);
        return uri;
    }

    private static boolean copyTree(Context c, Uri tree, String name, File src) {
        try {
            ContentResolver cr = c.getContentResolver();
            String docId = DocumentsContract.getTreeDocumentId(tree);
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, docId);
            Uri file = DocumentsContract.createDocument(cr, parent, "audio/wav", name);
            if (file == null) return false;
            java.io.InputStream in = new java.io.FileInputStream(src);
            try {
                OutputStream os = cr.openOutputStream(file);
                try {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                } finally {
                    os.close();
                }
            } finally {
                in.close();
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static String fileName() {
        return "sawt-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".wav";
    }

    public static Result save(Context c, short[] pcm) {
        return save(c, pcm, Dsp.SR);
    }

    public static Result save(Context c, short[] pcm, int sr) {
        Result r = new Result();
        String name = fileName();
        int dest = Prefs.dest(c);
        try {
            if (dest == Prefs.DEST_CUSTOM) {
                String tree = Prefs.tree(c);
                if (tree != null && tree.length() > 0) {
                    if (saveTree(c, Uri.parse(tree), name, pcm)) {
                        r.label = Prefs.treeName(c);
                        return r;
                    }
                }
                dest = Prefs.DEST_MUSIC;
            }
            if (Build.VERSION.SDK_INT >= 29) {
                r.uri = saveMediaStore(c, dest, name, pcm, sr);
                r.label = labelFor(dest);
                return r;
            }
            r.label = saveLegacy(c, dest, name, pcm, sr);
            return r;
        } catch (Throwable t) {
            r.error = t.getMessage() == null ? "فشل الحفظ" : t.getMessage();
            return r;
        }
    }

    private static String labelFor(int dest) {
        switch (dest) {
            case Prefs.DEST_DOWNLOADS:
                return "Downloads/غيّر صوتك";
            case Prefs.DEST_RECORDINGS:
                return "Recordings/غيّر صوتك";
            default:
                return "Music/غيّر صوتك";
        }
    }

    private static String baseDir(int dest) {
        switch (dest) {
            case Prefs.DEST_DOWNLOADS:
                return Environment.DIRECTORY_DOWNLOADS;
            case Prefs.DEST_RECORDINGS:
                return Environment.DIRECTORY_MUSIC;
            default:
                return Environment.DIRECTORY_MUSIC;
        }
    }

    private static Uri saveMediaStore(Context c, int dest, String name, short[] pcm, int sr) throws Exception {
        ContentResolver cr = c.getContentResolver();
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        cv.put(MediaStore.MediaColumns.MIME_TYPE, "audio/wav");
        String rel;
        Uri collection;
        if (dest == Prefs.DEST_DOWNLOADS) {
            collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            rel = Environment.DIRECTORY_DOWNLOADS + "/غيّر صوتك";
        } else if (dest == Prefs.DEST_RECORDINGS) {
            collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            rel = "Recordings/غيّر صوتك";
        } else {
            collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            rel = Environment.DIRECTORY_MUSIC + "/غيّر صوتك";
        }
        cv.put(MediaStore.MediaColumns.RELATIVE_PATH, rel);
        cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = cr.insert(collection, cv);
        if (uri == null) throw new Exception("insert فشل");
        OutputStream os = cr.openOutputStream(uri);
        Wav.write(os, pcm, sr);
        os.close();
        ContentValues done = new ContentValues();
        done.put(MediaStore.MediaColumns.IS_PENDING, 0);
        cr.update(uri, done, null, null);
        return uri;
    }

    private static String saveLegacy(Context c, int dest, String name, short[] pcm, int sr) throws Exception {
        File dir = new File(Environment.getExternalStoragePublicDirectory(baseDir(dest)), "غيّر صوتك");
        if (!dir.exists() && !dir.mkdirs()) throw new Exception("مش قادر أعمل المجلد");
        File f = new File(dir, name);
        FileOutputStream fos = new FileOutputStream(f);
        try {
            Wav.write(fos, pcm, sr);
        } finally {
            fos.close();
        }
        return f.getParentFile() == null ? dir.getAbsolutePath() : dir.getAbsolutePath();
    }

    private static boolean saveTree(Context c, Uri tree, String name, short[] pcm) {
        try {
            ContentResolver cr = c.getContentResolver();
            String docId = DocumentsContract.getTreeDocumentId(tree);
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, docId);
            Uri file = DocumentsContract.createDocument(cr, parent, "audio/wav", name);
            if (file == null) return false;
            OutputStream os = cr.openOutputStream(file);
            Wav.write(os, pcm, Dsp.SR);
            os.close();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
