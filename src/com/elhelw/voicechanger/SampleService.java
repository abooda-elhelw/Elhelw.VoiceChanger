package com.elhelw.voicechanger;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import java.io.File;
import java.io.RandomAccessFile;

/** Records a clean 44.1 kHz mono WAV sample for voice cloning, straight to a file. */
public class SampleService extends Service {

    public interface Sink {
        void onDone(File file, int seconds, int clips);

        void onFail(String message);
    }

    public static volatile Sink sink;
    public static volatile boolean running;
    public static volatile float level;
    public static volatile int seconds;
    public static volatile int clips;
    public static volatile boolean clipping;

    public static final String ACTION_START = "start_sample";
    public static final String EXTRA_MAX = "max_sec";
    public static final String ACTION_STOP = "stop_sample";

    private static final String CHANNEL = "sample";
    private static final int NOTIF_ID = 43;
    private static final int SR = 44100;
    private static final int MAX_SEC = 1800;

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean stopFlag = false;
    private int maxSec = MAX_SEC;
    private Thread worker;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopFlag = true;
            return START_NOT_STICKY;
        }
        if (ACTION_START.equals(action)) {
            if (running) return START_NOT_STICKY;
            maxSec = intent.getIntExtra(EXTRA_MAX, MAX_SEC);
            if (maxSec < 5) maxSec = 5;
            if (!startForegroundNow()) {
                fail("مش قادر أبدأ التسجيل");
                return START_NOT_STICKY;
            }
            stopFlag = false;
            running = true;
            level = 0f;
            seconds = 0;
            clips = 0;
            clipping = false;
            worker = new Thread(new Runnable() {
                public void run() {
                    loop();
                }
            }, "sample");
            worker.start();
        }
        return START_NOT_STICKY;
    }

    private boolean startForegroundNow() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, "تسجيل عينة استنساخ",
                        NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
            Intent stop = new Intent(this, SampleService.class).setAction(ACTION_STOP);
            PendingIntent ps = PendingIntent.getService(this, 5, stop,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Intent open = new Intent(this, CloningActivity.class);
            PendingIntent po = PendingIntent.getActivity(this, 6, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, CHANNEL)
                    : new Notification.Builder(this);
            b.setContentTitle("بسجّل عينة استنساخ")
                    .setContentText("سيب التطبيق في الخلفية عادي — التسجيل شغال")
                    .setSmallIcon(R.drawable.ic_stat_mic)
                    .setOngoing(true)
                    .setContentIntent(po)
                    .addAction(new Notification.Action.Builder(null, "وقّف", ps).build());
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(NOTIF_ID, b.build());
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private void loop() {
        File file = new File(getCacheDir(), Saver.sampleName(maxSec <= 60));
        RandomAccessFile raf = null;
        AudioRecord rec = null;
        long frames = 0;
        int clipCount = 0;
        try {
            raf = new RandomAccessFile(file, "rw");
            raf.setLength(0);
            raf.write(Wav.header(0, SR));

            int min = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) min = 8192;
            rec = new AudioRecord(MediaRecorder.AudioSource.MIC, SR,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(min * 2, 16384));
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                throw new IllegalStateException("no audio record");
            }
            rec.startRecording();
        } catch (Throwable t) {
            if (rec != null) {
                try {
                    rec.release();
                } catch (Throwable ignored) {
                }
            }
            if (raf != null) {
                try {
                    raf.close();
                } catch (Throwable ignored) {
                }
            }
            fail("مش قادر أفتح المايك للتسجيل");
            return;
        }

        long t0 = SystemClock.elapsedRealtime();
        short[] buf = new short[2048];
        byte[] bytes = new byte[4096];
        int errors = 0;
        long lastClipAt = 0;
        while (!stopFlag) {
            int n = rec.read(buf, 0, buf.length);
            if (n < 0) {
                errors++;
                if (errors > 40) break;
                try {
                    Thread.sleep(20);
                } catch (InterruptedException e) {
                    break;
                }
                continue;
            }
            errors = 0;
            if (n == 0) continue;
            long sum = 0;
            int bi = 0;
            for (int i = 0; i < n; i++) {
                short v = buf[i];
                int a = Math.abs(v);
                if (a >= 32000) clipCount++;
                sum += (long) v * v;
                bytes[bi++] = (byte) (v & 0xff);
                bytes[bi++] = (byte) ((v >> 8) & 0xff);
            }
            try {
                raf.write(bytes, 0, bi);
            } catch (Throwable t) {
                break;
            }
            frames += n;
            level = Math.min(1f, (float) Math.sqrt(sum / (double) n) / 32768f * 4f);
            int sec = (int) ((SystemClock.elapsedRealtime() - t0) / 1000);
            seconds = sec;
            if (clipCount != clips) {
                clips = clipCount;
                lastClipAt = SystemClock.elapsedRealtime();
            }
            clipping = SystemClock.elapsedRealtime() - lastClipAt < 1200;
            if (sec >= maxSec) break;
        }
        try {
            rec.stop();
        } catch (Throwable ignored) {
        }
        try {
            rec.release();
        } catch (Throwable ignored) {
        }
        try {
            raf.seek(0);
            raf.write(Wav.header((int) Math.min(Integer.MAX_VALUE, frames * 2), SR));
            raf.close();
        } catch (Throwable ignored) {
        }
        done(file, (int) (frames / SR), clipCount);
    }

    private void done(final File file, final int secs, final int clipCount) {
        running = false;
        level = 0f;
        clipping = false;
        final Sink s = sink;
        if (s != null) {
            main.post(new Runnable() {
                public void run() {
                    s.onDone(file, secs, clipCount);
                    shut();
                }
            });
            return;
        }
        // started from the floating window: nobody is watching, so save it ourselves
        new Thread(new Runnable() {
            public void run() {
                final Saver.Result r = Saver.saveFile(SampleService.this, file, file.getName());
                main.post(new Runnable() {
                    public void run() {
                        notifySaved(r.error == null
                                ? "العينة اتحفظت في " + r.label + " (" + (secs / 60) + " دقيقة)"
                                : "العينة اتسجلت بس الحفظ فشل");
                        shut();
                    }
                });
            }
        }, "sample-save").start();
    }

    private void notifySaved(String text) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            Intent open = new Intent(this, CloningActivity.class);
            PendingIntent po = PendingIntent.getActivity(this, 7, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, CHANNEL)
                    : new Notification.Builder(this);
            b.setContentTitle("عينة الاستنساخ جاهزة")
                    .setContentText(text)
                    .setSmallIcon(R.drawable.ic_stat_mic)
                    .setAutoCancel(true)
                    .setContentIntent(po);
            nm.notify(44, b.build());
        } catch (Throwable ignored) {
        }
    }

    private void fail(final String message) {
        running = false;
        level = 0f;
        final Sink s = sink;
        main.post(new Runnable() {
            public void run() {
                if (s != null) s.onFail(message);
                shut();
            }
        });
    }

    private void shut() {
        try {
            stopForeground(true);
        } catch (Throwable ignored) {
        }
        stopSelf();
    }

    @Override
    public void onDestroy() {
        stopFlag = true;
        super.onDestroy();
    }
}
