package com.elhelw.voicechanger;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

/** Microphone recorder: 32 kHz mono PCM held in memory. */
public class MicRecorder {

    public static final int MAX_SEC = 180;

    private AudioRecord rec;
    private Thread thread;
    private volatile boolean running;
    private volatile float level;
    private volatile int seconds;
    private short[] data;
    private int len;

    public boolean start() {
        int min = AudioRecord.getMinBufferSize(Dsp.SR, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) min = 8192;
        try {
            rec = new AudioRecord(MediaRecorder.AudioSource.MIC, Dsp.SR,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(min * 2, 16384));
        } catch (Throwable t) {
            rec = null;
        }
        if (rec == null || rec.getState() != AudioRecord.STATE_INITIALIZED) {
            if (rec != null) {
                try {
                    rec.release();
                } catch (Throwable ignored) {
                }
            }
            rec = null;
            return false;
        }
        running = true;
        level = 0;
        seconds = 0;
        data = new short[Dsp.SR * 15];
        len = 0;
        thread = new Thread(new Runnable() {
            public void run() {
                loop();
            }
        }, "mic");
        thread.start();
        return true;
    }

    private void loop() {
        try {
            rec.startRecording();
        } catch (Throwable t) {
            running = false;
        }
        final int cap = Dsp.SR * MAX_SEC;
        short[] buf = new short[2048];
        int errors = 0;
        long t0 = System.currentTimeMillis();
        while (running) {
            int n = rec.read(buf, 0, buf.length);
            if (n < 0) {
                if (++errors > 20) break;
                try {
                    Thread.sleep(20);
                } catch (InterruptedException e) {
                    break;
                }
                continue;
            }
            errors = 0;
            if (n > 0) {
                if (len + n > data.length) {
                    int want = Math.min(cap, Math.max(data.length * 2, len + n));
                    if (want <= data.length) break;
                    short[] bigger = new short[want];
                    System.arraycopy(data, 0, bigger, 0, len);
                    data = bigger;
                }
                System.arraycopy(buf, 0, data, len, n);
                len += n;
                long sum = 0;
                for (int i = 0; i < n; i++) sum += (long) buf[i] * buf[i];
                level = Math.min(1f, (float) Math.sqrt(sum / (double) n) / 32768f * 4f);
            }
            seconds = (int) ((System.currentTimeMillis() - t0) / 1000);
            if (len >= cap) break;
        }
        try {
            rec.stop();
        } catch (Throwable ignored) {
        }
        try {
            rec.release();
        } catch (Throwable ignored) {
        }
        rec = null;
    }

    public short[] stop() {
        running = false;
        if (thread != null) {
            try {
                thread.join(1500);
            } catch (InterruptedException ignored) {
            }
            thread = null;
        }
        if (data == null) return new short[0];
        short[] out = new short[len];
        System.arraycopy(data, 0, out, 0, len);
        level = 0;
        return out;
    }

    public boolean isRecording() {
        return running;
    }

    public float level() {
        return level;
    }

    public int seconds() {
        return seconds;
    }
}
