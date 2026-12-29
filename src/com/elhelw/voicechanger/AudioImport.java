package com.elhelw.voicechanger;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;

/** Decodes any audio the system can play (wav/mp3/m4a/ogg/…) into a mono 44.1 kHz WAV sample. */
public final class AudioImport {

    public static final int OUT_SR = 44100;
    private static final int MAX_SEC = 1500;

    public static class Result {
        public File file;
        public int seconds;
        public int clips;
    }

    private AudioImport() {}

    private static final class Linear {
        final double ratio;
        double pos = 0;

        Linear(int src, int dst) {
            ratio = (double) src / (double) dst;
        }

        int process(short[] in, int n, short[] out) {
            int oi = 0;
            while (pos + 1 < n && oi < out.length) {
                int i0 = (int) pos;
                double f = pos - i0;
                out[oi++] = (short) (in[i0] * (1 - f) + in[i0 + 1] * f);
                pos += ratio;
            }
            pos -= n;
            if (pos < 0) pos = 0;
            return oi;
        }
    }

    private static final class Sink {
        final RandomAccessFile raf;
        final byte[] bytes = new byte[65536];
        int bi;
        long frames;
        int clips;

        Sink(RandomAccessFile raf) {
            this.raf = raf;
        }

        void write(short[] data, int n) throws Exception {
            for (int i = 0; i < n; i++) {
                short v = data[i];
                if (Math.abs(v) >= 32000) clips++;
                bytes[bi++] = (byte) (v & 0xff);
                bytes[bi++] = (byte) ((v >> 8) & 0xff);
                if (bi == bytes.length) {
                    raf.write(bytes, 0, bi);
                    bi = 0;
                }
            }
            frames += n;
        }

        void flush() throws Exception {
            if (bi > 0) {
                raf.write(bytes, 0, bi);
                bi = 0;
            }
        }
    }

    public static Result decode(Context c, Uri uri) throws Exception {
        return decode(c, uri, MAX_SEC);
    }

    public static Result decode(Context c, Uri uri, int maxSec) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        ex.setDataSource(c, uri, null);
        int track = -1;
        MediaFormat fmt = null;
        for (int i = 0; i < ex.getTrackCount(); i++) {
            MediaFormat f = ex.getTrackFormat(i);
            String m = f.getString(MediaFormat.KEY_MIME);
            if (m != null && m.startsWith("audio/")) {
                track = i;
                fmt = f;
                break;
            }
        }
        if (track < 0 || fmt == null) {
            ex.release();
            throw new Exception("الملف مفيهوش مسار صوت");
        }
        ex.selectTrack(track);
        String mime = fmt.getString(MediaFormat.KEY_MIME);
        int srcSr = fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                ? fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) : OUT_SR;
        int channels = fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                ? fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 1;
        if (srcSr <= 0) srcSr = OUT_SR;
        if (channels <= 0) channels = 1;

        boolean raw = "audio/raw".equals(mime);
        MediaCodec codec = null;
        if (!raw) {
            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(fmt, null, null, 0);
            codec.start();
        }

        File out = new File(c.getCacheDir(), Saver.sampleName(false));
        RandomAccessFile raf = new RandomAccessFile(out, "rw");
        raf.setLength(0);
        raf.write(Wav.header(0, OUT_SR));

        Linear rs = new Linear(srcSr, OUT_SR);
        short[] mono = new short[32768];
        short[] res = new short[65536];
        Sink sink = new Sink(raf);
        boolean floatOut = false;
        boolean inputDone = false;
        boolean outputDone = false;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long deadline = System.currentTimeMillis() + 10 * 60 * 1000L;

        try {
            if (raw) {
                ByteBuffer buf = ByteBuffer.allocate(1 << 16);
                while (true) {
                    if (System.currentTimeMillis() > deadline) break;
                    if (sink.frames >= (long) OUT_SR * Math.max(1, maxSec)) break;
                    buf.clear();
                    int sz = ex.readSampleData(buf, 0);
                    if (sz < 0) break;
                    int framesIn = (sz / 2) / channels;
                    if (framesIn <= 0) {
                        ex.advance();
                        continue;
                    }
                    if (mono.length < framesIn) mono = new short[framesIn];
                    buf.position(0);
                    buf.limit(sz);
                    for (int i = 0; i < framesIn; i++) {
                        int acc = 0;
                        for (int k = 0; k < channels; k++) acc += buf.getShort();
                        mono[i] = (short) (acc / channels);
                    }
                    int w = rs.process(mono, framesIn, res);
                    sink.write(res, w);
                    ex.advance();
                }
            } else {
                while (!outputDone) {
                    if (System.currentTimeMillis() > deadline) break;
                    if (sink.frames >= (long) OUT_SR * Math.max(1, maxSec)) break;
                    if (!inputDone) {
                        int inIdx = codec.dequeueInputBuffer(10000);
                        if (inIdx >= 0) {
                            ByteBuffer ib = codec.getInputBuffer(inIdx);
                            if (ib == null) {
                                inputDone = true;
                            } else {
                                int sz = ex.readSampleData(ib, 0);
                                if (sz < 0) {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0,
                                            MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                    inputDone = true;
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, sz, ex.getSampleTime(), 0);
                                    ex.advance();
                                }
                            }
                        }
                    }
                    int outIdx = codec.dequeueOutputBuffer(info, 10000);
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        MediaFormat of = codec.getOutputFormat();
                        if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            floatOut = of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                                    == android.media.AudioFormat.ENCODING_PCM_FLOAT;
                        }
                        continue;
                    }
                    if (outIdx >= 0) {
                        if (info.size > 0) {
                            ByteBuffer ob = codec.getOutputBuffer(outIdx);
                            if (ob != null) {
                                ob.position(info.offset);
                                ob.limit(info.offset + info.size);
                                int framesIn;
                                if (floatOut) {
                                    int n = info.size / 4;
                                    framesIn = n / channels;
                                    if (mono.length < framesIn) mono = new short[framesIn];
                                    for (int i = 0; i < framesIn; i++) {
                                        float acc = 0;
                                        for (int k = 0; k < channels; k++) acc += ob.getFloat();
                                        acc /= channels;
                                        if (acc > 1f) acc = 1f;
                                        if (acc < -1f) acc = -1f;
                                        mono[i] = (short) Math.round(acc * 32767f);
                                    }
                                } else {
                                    int n = info.size / 2;
                                    framesIn = n / channels;
                                    if (mono.length < framesIn) mono = new short[framesIn];
                                    for (int i = 0; i < framesIn; i++) {
                                        int acc = 0;
                                        for (int k = 0; k < channels; k++) acc += ob.getShort();
                                        mono[i] = (short) (acc / channels);
                                    }
                                }
                                int w = rs.process(mono, framesIn, res);
                                sink.write(res, w);
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true;
                    }
                }
            }
            sink.flush();
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (Throwable ignored) {
                }
                try {
                    codec.release();
                } catch (Throwable ignored) {
                }
            }
            try {
                ex.release();
            } catch (Throwable ignored) {
            }
            try {
                raf.seek(0);
                raf.write(Wav.header((int) Math.min(Integer.MAX_VALUE, sink.frames * 2), OUT_SR));
            } catch (Throwable ignored) {
            }
            try {
                raf.close();
            } catch (Throwable ignored) {
            }
        }

        Result r = new Result();
        r.file = out;
        r.seconds = (int) (sink.frames / OUT_SR);
        r.clips = sink.clips;
        if (sink.frames < 1000) {
            out.delete();
            throw new Exception("الملف قصير أوي أو مش مقروء");
        }
        return r;
    }
}
