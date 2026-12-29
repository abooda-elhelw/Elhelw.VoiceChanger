package com.elhelw.voicechanger;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

/** Records the phone's internal audio through MediaProjection (Android 10+). */
public class CaptureService extends Service {

    public interface Sink {
        void onDone(short[] pcm);

        void onFail(String message);
    }

    public static volatile Sink sink;
    public static volatile float level;
    public static volatile int seconds;
    public static volatile boolean running;

    public static final String ACTION_START = "start";
    public static final String ACTION_STOP = "stop";
    public static final String EXTRA_CODE = "code";
    public static final String EXTRA_DATA = "data";

    private static final String CHANNEL = "capture";
    private static final int NOTIF_ID = 41;
    private static final int SR_IN = 44100;
    private static final int MAX_SEC = 180;

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean stopFlag = false;
    private MediaProjection projection;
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
            startForegroundNow();
            int code = intent.getIntExtra(EXTRA_CODE, 0);
            Intent data = intent.getParcelableExtra(EXTRA_DATA);
            begin(code, data);
        }
        return START_NOT_STICKY;
    }

    private void startForegroundNow() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "تسجيل صوت الجهاز",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Intent stop = new Intent(this, CaptureService.class).setAction(ACTION_STOP);
        PendingIntent ps = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent po = PendingIntent.getActivity(this, 2, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        b.setContentTitle("بسجّل صوت الجهاز")
                .setContentText("دوس وقّف لما تخلص")
                .setSmallIcon(R.drawable.ic_stat_mic)
                .setOngoing(true)
                .setContentIntent(po)
                .addAction(new Notification.Action.Builder(null, "وقّف", ps).build());
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIF_ID, b.build());
        }
    }

    private void begin(int code, Intent data) {
        if (Build.VERSION.SDK_INT < 29) {
            fail("تسجيل صوت الجهاز محتاج أندرويد 10 أو أحدث");
            return;
        }
        if (data == null) {
            fail("موافقة تسجيل الشاشة مطلوبة عشان نسجل صوت الجهاز");
            return;
        }
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        try {
            projection = mpm.getMediaProjection(code, data);
        } catch (Throwable t) {
            projection = null;
        }
        if (projection == null) {
            fail("مش قادر أبدأ تسجيل صوت الجهاز — جرّب تاني");
            return;
        }
        try {
            projection.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    stopFlag = true;
                }
            }, main);
        } catch (Throwable ignored) {
        }
        stopFlag = false;
        running = true;
        level = 0f;
        seconds = 0;
        worker = new Thread(new Runnable() {
            public void run() {
                loop();
            }
        }, "capture");
        worker.start();
    }

    private void loop() {
        AudioRecord rec = null;
        short[] all = new short[SR_IN * 20];
        int len = 0;
        try {
            AudioPlaybackCaptureConfiguration cfg =
                    new AudioPlaybackCaptureConfiguration.Builder(projection)
                            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                            .addMatchingUsage(AudioAttributes.USAGE_GAME)
                            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                            .build();
            AudioFormat fmt = new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SR_IN)
                    .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                    .build();
            int min = AudioRecord.getMinBufferSize(SR_IN, AudioFormat.CHANNEL_IN_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) min = 8192;
            rec = new AudioRecord.Builder()
                    .setAudioFormat(fmt)
                    .setBufferSizeInBytes(min * 4)
                    .setAudioPlaybackCaptureConfig(cfg)
                    .build();
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                throw new IllegalStateException("AudioRecord not initialized");
            }
            rec.startRecording();
        } catch (Throwable t) {
            if (rec != null) {
                try {
                    rec.release();
                } catch (Throwable ignored) {
                }
            }
            stopProjection();
            fail("مش قادر أسجل صوت الجهاز — يمكن التطبيق اللي بتشغله مش بيسمح بالتسجيل");
            return;
        }

        long t0 = SystemClock.elapsedRealtime();
        short[] buf = new short[2048 * 2];
        int errors = 0;
        int cap = SR_IN * MAX_SEC;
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
            int frames = n / 2;
            if (frames <= 0) continue;
            if (len + frames > all.length) {
                int want = Math.min(cap, Math.max(all.length * 2, len + frames));
                if (want <= all.length) break;
                short[] bigger = new short[want];
                System.arraycopy(all, 0, bigger, 0, len);
                all = bigger;
            }
            long sum = 0;
            for (int i = 0; i < frames; i++) {
                int v = (buf[i * 2] + buf[i * 2 + 1]) / 2;
                all[len + i] = (short) v;
                sum += (long) v * v;
            }
            len += frames;
            float rms = (float) Math.sqrt(sum / (double) Math.max(1, frames)) / 32768f;
            level = Math.min(1f, rms * 4f);
            seconds = (int) ((SystemClock.elapsedRealtime() - t0) / 1000);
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
        stopProjection();

        short[] mono = new short[len];
        System.arraycopy(all, 0, mono, 0, len);
        short[] out = mono;
        if (len > 2000) {
            short[] lp = Dsp.filter(mono, 15000, 1, 0.7);
            out = Dsp.resample(lp, (double) SR_IN / Dsp.SR);
        }
        done(out);
    }

    private void stopProjection() {
        try {
            if (projection != null) projection.stop();
        } catch (Throwable ignored) {
        }
        projection = null;
    }

    private void done(final short[] pcm) {
        running = false;
        level = 0f;
        final Sink s = sink;
        main.post(new Runnable() {
            public void run() {
                if (s != null) s.onDone(pcm);
                shut();
            }
        });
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
