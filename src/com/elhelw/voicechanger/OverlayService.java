package com.elhelw.voicechanger;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** Floating bubble that records and applies the chosen voice, over any app. */
public class OverlayService extends Service {

    public static volatile boolean active;

    private static final String CHANNEL = "overlay";
    private static final int NOTIF_ID = 42;
    private static final String ACTION_STOP = "stop_overlay";

    private WindowManager wm;
    private RecordButton bubble;
    private LinearLayout panel;
    private WindowManager.LayoutParams blp;
    private WindowManager.LayoutParams plp;
    private boolean expanded;
    private final MicRecorder mic = new MicRecorder();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView timer;
    private TextView hint;
    private TextView saveBtn;
    private TextView[] chips;
    private TextView dismiss;
    private WindowManager.LayoutParams dlp;
    private boolean overDismiss;
    private float dismissCx;
    private float dismissCy;
    private int effect;
    private Runnable ticker;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return;
        }
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        effect = Prefs.effect(this);
        if (!startForegroundNow()) {
            stopSelf();
            return;
        }
        active = true;
        addBubble();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            Prefs.setOverlay(this, false);
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private boolean startForegroundNow() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, "النافذة العائمة",
                        NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
            Intent stop = new Intent(this, OverlayService.class).setAction(ACTION_STOP);
            PendingIntent ps = PendingIntent.getService(this, 3, stop,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Intent open = new Intent(this, MainActivity.class);
            PendingIntent po = PendingIntent.getActivity(this, 4, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, CHANNEL)
                    : new Notification.Builder(this);
            b.setContentTitle("النافذة العائمة شغالة")
                    .setContentText("دوس على الزرار العايم عشان تسجل")
                    .setSmallIcon(R.drawable.ic_stat_mic)
                    .setOngoing(true)
                    .setContentIntent(po)
                    .addAction(new Notification.Action.Builder(null, "اقفل النافذة", ps).build());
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

    private void addBubble() {
        bubble = new RecordButton(this);
        blp = new WindowManager.LayoutParams(dp(58), dp(58),
                Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        blp.gravity = Gravity.TOP | Gravity.START;
        int sx = Prefs.bubbleX(this);
        int sy = Prefs.bubbleY(this);
        blp.x = sx >= 0 ? sx : dp(12);
        blp.y = sy >= 0 ? sy : dp(160);
        bubble.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                togglePanel();
            }
        });
        attachDrag(bubble);
        try {
            wm.addView(bubble, blp);
        } catch (Throwable t) {
            stopSelf();
        }
    }

    private void attachDrag(View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            float downX;
            float downY;
            int startX;
            int startY;
            boolean moved;

            public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = blp.x;
                        startY = blp.y;
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = (int) (e.getRawX() - downX);
                        int dy = (int) (e.getRawY() - downY);
                        if (!moved && (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6))) {
                            moved = true;
                            closePanel();
                            showDismiss();
                        }
                        if (!moved) return true;
                        blp.x = startX + dx;
                        blp.y = startY + dy;
                        try {
                            wm.updateViewLayout(bubble, blp);
                        } catch (Throwable ignored) {
                        }
                        checkDismiss();
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) {
                            view.performClick();
                            return true;
                        }
                        hideDismiss();
                        if (overDismiss) {
                            dismissOverlay();
                            return true;
                        }
                        Prefs.setBubblePos(OverlayService.this, blp.x, blp.y);
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void showDismiss() {
        if (dismiss != null) return;
        int size = dp(58);
        dismiss = Ui.text(this, "×", 26, 0xFFFFFFFF, true);
        dismiss.setGravity(Gravity.CENTER);
        dismiss.setBackground(Ui.outline(0xFF2A2438, size / 2f, dp(1), 0x66FFFFFF));
        dlp = new WindowManager.LayoutParams(size, size,
                Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        dlp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        dlp.y = dp(90);
        try {
            wm.addView(dismiss, dlp);
        } catch (Throwable t) {
            dismiss = null;
            return;
        }
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        dismissCx = dm.widthPixels / 2f;
        dismissCy = dm.heightPixels - dp(90) - size / 2f;
        overDismiss = false;
        dismiss.post(new Runnable() {
            public void run() {
                try {
                    int[] loc = new int[2];
                    dismiss.getLocationOnScreen(loc);
                    dismissCx = loc[0] + dismiss.getWidth() / 2f;
                    dismissCy = loc[1] + dismiss.getHeight() / 2f;
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private void hideDismiss() {
        if (dismiss == null) return;
        try {
            wm.removeView(dismiss);
        } catch (Throwable ignored) {
        }
        dismiss = null;
        overDismiss = false;
    }

    private void checkDismiss() {
        if (dismiss == null) return;
        float bx = blp.x + dp(29);
        float by = blp.y + dp(29);
        try {
            int[] loc = new int[2];
            bubble.getLocationOnScreen(loc);
            bx = loc[0] + bubble.getWidth() / 2f;
            by = loc[1] + bubble.getHeight() / 2f;
        } catch (Throwable ignored) {
        }
        float d = (float) Math.hypot(bx - dismissCx, by - dismissCy);
        boolean hot = d < dp(70);
        if (hot != overDismiss) {
            overDismiss = hot;
            dismiss.setBackground(Ui.outline(hot ? Ui.RED : 0xFF2A2438, dp(29),
                    dp(1), hot ? Ui.RED : 0x66FFFFFF));
            try {
                dismiss.setTextColor(0xFFFFFFFF);
                dismiss.setAlpha(hot ? 1f : 0.9f);
            } catch (Throwable ignored) {
            }
        }
    }

    private void dismissOverlay() {
        Prefs.setOverlay(this, false);
        stopSelf();
    }

    private void placePanel() {
        if (panel == null || plp == null) return;
        plp.x = Math.max(0, blp.x);
        plp.y = blp.y + dp(64);
        try {
            wm.updateViewLayout(panel, plp);
        } catch (Throwable ignored) {
        }
    }

    private void togglePanel() {
        if (expanded) {
            closePanel();
            return;
        }
        if (panel == null) panel = buildPanel();
        plp = new WindowManager.LayoutParams(dp(272), WindowManager.LayoutParams.WRAP_CONTENT,
                Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        plp.gravity = Gravity.TOP | Gravity.START;
        plp.x = Math.max(0, blp.x);
        plp.y = blp.y + dp(64);
        try {
            wm.addView(panel, plp);
            expanded = true;
        } catch (Throwable ignored) {
        }
    }

    private void closePanel() {
        if (panel != null && expanded) {
            try {
                wm.removeView(panel);
            } catch (Throwable ignored) {
            }
        }
        expanded = false;
    }

    private LinearLayout buildPanel() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setBackground(Ui.outline(Ui.SURFACE, dp(18), dp(1), Ui.BORDER));
        box.setPadding(dp(14), dp(14), dp(14), dp(14));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        box.addView(head, new LinearLayout.LayoutParams(-1, -2));

        TextView title = Ui.text(this, "تغيير الصوت", 14, Ui.TEXT, true);
        title.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    startActivity(new Intent(OverlayService.this, MainActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable ignored) {
                }
            }
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2);
        tlp.weight = 1f;
        head.addView(title, tlp);

        TextView close = Ui.text(this, "×", 20, Ui.DIM, true);
        close.setPadding(dp(8), 0, dp(8), 0);
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                closePanel();
            }
        });
        head.addView(close);

        final RecordButton rec = new RecordButton(this);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(84), dp(84));
        rlp.gravity = Gravity.CENTER_HORIZONTAL;
        rlp.topMargin = dp(10);
        box.addView(rec, rlp);
        rec.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                toggleRecord(rec);
            }
        });

        timer = Ui.text(this, "0:00", 13, Ui.DIM, true);
        timer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tmlp = new LinearLayout.LayoutParams(-1, -2);
        tmlp.topMargin = dp(8);
        box.addView(timer, tmlp);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams hslp = new LinearLayout.LayoutParams(-1, -2);
        hslp.topMargin = dp(12);
        box.addView(hs, hslp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        hs.addView(row, new LinearLayout.LayoutParams(-2, -2));

        chips = new TextView[MainActivity.NAMES.length];
        for (int i = 0; i < MainActivity.NAMES.length; i++) {
            final int idx = i;
            TextView c = Ui.text(this, MainActivity.NAMES[i], 12, Ui.DIM, false);
            c.setGravity(Gravity.CENTER);
            c.setPadding(dp(12), dp(8), dp(12), dp(8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = dp(4);
            lp.rightMargin = dp(4);
            c.setLayoutParams(lp);
            c.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    effect = idx;
                    Prefs.setEffect(OverlayService.this, idx);
                    paintChips();
                }
            });
            chips[i] = c;
            row.addView(c);
        }
        paintChips();

        saveBtn = Ui.text(this, "احفظ آخر تسجيل", 13, Ui.ON_LIME, true);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setBackground(Ui.fill(Ui.LIME, dp(13)));
        saveBtn.setPadding(0, dp(12), 0, dp(12));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = dp(12);
        box.addView(saveBtn, slp);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                saveTake();
            }
        });

        TextView sampleBtn = Ui.text(this, "عينة استنساخ (في الخلفية)", 12, Ui.TEXT, true);
        sampleBtn.setGravity(Gravity.CENTER);
        sampleBtn.setBackground(Ui.outline(Ui.SURFACE2, dp(12), dp(1), Ui.BORDER));
        sampleBtn.setPadding(0, dp(11), 0, dp(11));
        LinearLayout.LayoutParams smlp = new LinearLayout.LayoutParams(-1, -2);
        smlp.topMargin = dp(8);
        box.addView(sampleBtn, smlp);
        sampleBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (SampleService.running) {
                    hint.setText("فيه عينة بتتسجل بالفعل");
                    return;
                }
                if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    hint.setText("افتح التطبيق واسمح بالمايك الأول");
                    return;
                }
                Intent i = new Intent(OverlayService.this, SampleService.class)
                        .setAction(SampleService.ACTION_START)
                        .putExtra(SampleService.EXTRA_MAX, 1800);
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
                else startService(i);
                closePanel();
                android.widget.Toast.makeText(OverlayService.this,
                        "بدأت عينة استنساخ — هتسجل في الخلفية وتتحفظ لوحدها",
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });

        hint = Ui.text(this, "دوس على الزرار الأحمر واسجل", 11, Ui.FAINT, false);
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.topMargin = dp(8);
        box.addView(hint, hlp);

        return box;
    }

    private void paintChips() {
        if (chips == null) return;
        for (int i = 0; i < chips.length; i++) {
            boolean on = i == effect;
            chips[i].setBackground(Ui.outline(on ? Ui.LIME_SOFT : Ui.SURFACE2, dp(11),
                    dp(1), on ? Ui.LIME : Ui.BORDER));
            chips[i].setTextColor(on ? Ui.LIME : Ui.DIM);
            chips[i].setTypeface(Ui.tf(this, on));
        }
    }

    private void toggleRecord(RecordButton rec) {
        if (mic.isRecording()) {
            short[] data = mic.stop();
            stopTicker();
            rec.setRecording(false);
            rec.setTime("");
            timer.setText("0:00");
            if (data.length < Dsp.SR / 3) {
                hint.setText("التسجيل قصير جدًا");
                return;
            }
            take = data;
            hint.setText("بجهّز الصوت…");
            processAndSave();
        } else {
            if (Prefs.source(this) == Prefs.SRC_INTERNAL) {
                hint.setText("صوت الجهاز بيتسجل من التطبيق نفسه");
                return;
            }
            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                hint.setText("افتح التطبيق واسمح بالمايك الأول");
                return;
            }
            if (!mic.start()) {
                hint.setText("مش قادر أفتح المايك");
                return;
            }
            rec.setRecording(true);
            startTicker(rec);
        }
    }

    private short[] take;

    private void startTicker(final RecordButton rec) {
        stopTicker();
        ticker = new Runnable() {
            public void run() {
                if (!mic.isRecording()) return;
                rec.setLevel(mic.level());
                String t = String.format(Locale.US, "%d:%02d", mic.seconds() / 60, mic.seconds() % 60);
                rec.setTime(t);
                timer.setText(t);
                ui.postDelayed(ticker, 100);
            }
        };
        ui.post(ticker);
    }

    private void stopTicker() {
        if (ticker != null) {
            ui.removeCallbacks(ticker);
            ticker = null;
        }
    }

    private void processAndSave() {
        final short[] data = take;
        final int eff = effect;
        final double s = Prefs.strengthValue(this);
        new Thread(new Runnable() {
            public void run() {
                short[] out;
                try {
                    out = Dsp.apply(eff, data, s);
                } catch (Throwable t) {
                    out = data;
                }
                final Saver.Result r = Saver.save(OverlayService.this, out);
                ui.post(new Runnable() {
                    public void run() {
                        hint.setText(r.error == null
                                ? "اتحفظ في " + r.label
                                : "الحفظ فشل");
                    }
                });
            }
        }, "overlay-save").start();
    }

    private void saveTake() {
        if (take == null) {
            hint.setText("سجل الأول وبعدين احفظ");
            return;
        }
        hint.setText("بحفظ…");
        processAndSave();
    }

    @Override
    public void onDestroy() {
        active = false;
        stopTicker();
        if (mic.isRecording()) mic.stop();
        if (panel != null && expanded) {
            try {
                wm.removeView(panel);
            } catch (Throwable ignored) {
            }
        }
        hideDismiss();
        if (bubble != null) {
            try {
                wm.removeView(bubble);
            } catch (Throwable ignored) {
            }
        }
        try {
            stopForeground(true);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }
}
