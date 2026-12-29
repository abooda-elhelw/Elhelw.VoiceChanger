package com.elhelw.voicechanger;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.RandomAccessFile;

/** Turns a picked audio file into the app's working PCM (mono, Dsp.SR, short[]). */
public final class AudioFile {

    public static class Result {
        public short[] pcm;
        public int srcSeconds;
        public int seconds;
        public int clips;
        public boolean truncated;
        public String name;
    }

    private AudioFile() {}

    /** Decodes any playable file, resamples to the app's working rate and caps the length. */
    public static Result load(Context c, Uri uri, String name, int maxSec) throws Exception {
        AudioImport.Result d = AudioImport.decode(c, uri, maxSec + 2);
        Result r = new Result();
        r.name = name;
        r.srcSeconds = d.seconds;
        r.clips = d.clips;
        short[] raw = readWav(d.file);
        try {
            d.file.delete();
        } catch (Throwable ignored) {
        }
        if (raw == null || raw.length < 800) throw new Exception("مفيش صوت في الملف");
        short[] pcm = AudioImport.OUT_SR == Dsp.SR
                ? raw : resample(raw, AudioImport.OUT_SR, Dsp.SR);
        int max = Math.max(1, maxSec) * Dsp.SR;
        if (pcm.length > max) {
            short[] cut = new short[max];
            System.arraycopy(pcm, 0, cut, 0, max);
            pcm = cut;
            r.truncated = true;
        }
        r.pcm = pcm;
        r.seconds = pcm.length / Dsp.SR;
        return r;
    }

    /** Reads a 16-bit mono PCM WAV written by {@link AudioImport}. */
    public static short[] readWav(File f) throws Exception {
        RandomAccessFile raf = new RandomAccessFile(f, "r");
        try {
            long len = raf.length();
            if (len < 44) return null;
            byte[] hdr = new byte[12];
            raf.readFully(hdr);
            if (!"RIFF".equals(new String(hdr, 0, 4, "US-ASCII"))) return null;
            long pos = 12;
            long dataOff = -1;
            int dataLen = 0;
            byte[] ch = new byte[8];
            while (pos + 8 <= len) {
                raf.seek(pos);
                raf.readFully(ch);
                String id = new String(ch, 0, 4, "US-ASCII");
                int sz = (ch[4] & 0xff) | ((ch[5] & 0xff) << 8)
                        | ((ch[6] & 0xff) << 16) | ((ch[7] & 0xff) << 24);
                if ("data".equals(id)) {
                    dataOff = pos + 8;
                    dataLen = sz;
                    break;
                }
                if (sz < 0) return null;
                pos += 8 + sz + (sz & 1);
            }
            if (dataOff < 0) return null;
            if (dataLen <= 0 || dataOff + dataLen > len) dataLen = (int) (len - dataOff);
            if (dataLen < 2) return null;
            short[] out = new short[dataLen / 2];
            raf.seek(dataOff);
            byte[] buf = new byte[65536];
            int done = 0;
            int oi = 0;
            while (done < dataLen && oi < out.length) {
                int want = Math.min(buf.length, dataLen - done);
                int n = raf.read(buf, 0, want);
                if (n <= 0) break;
                for (int i = 0; i + 1 < n && oi < out.length; i += 2) {
                    out[oi++] = (short) ((buf[i] & 0xff) | (buf[i + 1] << 8));
                }
                done += n;
            }
            if (oi < out.length) {
                short[] t = new short[oi];
                System.arraycopy(out, 0, t, 0, oi);
                out = t;
            }
            return out;
        } finally {
            raf.close();
        }
    }

    /** Linear-interpolation resampler. */
    public static short[] resample(short[] in, int src, int dst) {
        if (src == dst || in.length == 0) return in;
        int n = (int) ((long) in.length * dst / src);
        if (n <= 0) return new short[0];
        short[] out = new short[n];
        double step = (double) src / dst;
        for (int i = 0; i < n; i++) {
            double p = i * step;
            int i0 = (int) p;
            if (i0 >= in.length - 1) {
                out[i] = in[in.length - 1];
                continue;
            }
            double f = p - i0;
            out[i] = (short) Math.round(in[i0] * (1 - f) + in[i0 + 1] * f);
        }
        return out;
    }
}
