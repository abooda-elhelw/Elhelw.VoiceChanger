package com.elhelw.voicechanger;

import android.Manifest;
import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final String[] NAMES = {
            "طبيعي", "بنت", "طفل", "راجل تخين", "وحش", "روبوت",
            "مكالمة", "راديو", "صدى", "كهف", "همس", "فضائي"
    };

    private static final int BG = 0xFF0E0E12;
    private static final int CARD = 0xFF1B1B23;
    private static final int ACCENT = 0xFFFF6B2C;
    private static final int TEXT = 0xFFF2F2F5;
    private static final int MUTED = 0xFF9A9AA8;
    private static final int CHIP = 0xFF26262F;
    private static final int CHIP_ON = 0xFFFF6B2C;
    private static final int REC_RED = 0xFFD93A3A;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService ex = Executors.newSingleThreadExecutor();

    private TextView timer;
    private TextView status;
    private Button recordBtn;
    private LinearLayout panel;
    private Button[] chips;
    private Button playBtn;
    private Button saveBtn;
    private SeekBar strengthBar;

    private AudioRecord rec;
    private Thread recThread;
    private volatile boolean isRec = false;
    private volatile int shownSec = -1;

    private short[] pcm;
    private short[] lastPreview;
    private int selected = 0;
    private double strength = 1.0;
    private MediaPlayer player;
    private int gen = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(buildUi());
    }

    // ---------------- UI ----------------

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private GradientDrawable bg(int color, int radius, int strokeW, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        if (strokeW > 0) d.setStroke(strokeW, strokeColor);
        return d;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private Button button(String text, int color, int textColor, int heightDp) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTextColor(textColor);
        b.setBackground(bg(color, dp(14), 0, 0));
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(10), 0, dp(10), 0);
        if (heightDp > 0) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(heightDp));
            b.setLayoutParams(lp);
        }
        return b;
    }

    private View buildUi() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(26), dp(18), dp(26));
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));

        TextView title = label("غيّر صوتك", 28, ACCENT, true);
        root.addView(title);

        TextView sub = label("سجّل صوتك، اختار التغيير، اسمع النتيجة، وبعدين احفظ وشارك", 14, MUTED, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = dp(6);
        root.addView(sub, slp);

        timer = label("0:00", 44, TEXT, true);
        timer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = dp(22);
        root.addView(timer, tlp);

        recordBtn = button("ابدأ التسجيل", ACCENT, 0xFF141414, 62);
        recordBtn.setTextSize(19);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, dp(62));
        rlp.topMargin = dp(14);
        recordBtn.setLayoutParams(rlp);
        recordBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (isRec) stopRecording();
                else askPermissionAndRecord();
            }
        });
        root.addView(recordBtn);

        status = label("", 14, MUTED, false);
        status.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(-1, -2);
        stlp.topMargin = dp(10);
        root.addView(status, stlp);

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(bg(CARD, dp(18), 0, 0));
        panel.setPadding(dp(14), dp(16), dp(14), dp(16));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
        plp.topMargin = dp(18);
        panel.setLayoutParams(plp);
        panel.setVisibility(View.GONE);
        root.addView(panel);

        panel.addView(label("اختار الصوت", 17, TEXT, true));

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(3);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, -2);
        glp.topMargin = dp(10);
        panel.addView(grid, glp);

        chips = new Button[NAMES.length];
        for (int i = 0; i < NAMES.length; i++) {
            final int idx = i;
            Button c = button(NAMES[i], CHIP, TEXT, 46);
            c.setTextSize(14);
            GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
            gp.width = 0;
            gp.height = dp(46);
            gp.columnSpec = GridLayout.spec(i % 3, 1f);
            gp.rowSpec = GridLayout.spec(i / 3);
            gp.setMargins(dp(4), dp(4), dp(4), dp(4));
            c.setLayoutParams(gp);
            c.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    selectPreset(idx);
                }
            });
            chips[i] = c;
            grid.addView(c);
        }

        TextView sh = label("شدة التغيير", 15, TEXT, true);
        LinearLayout.LayoutParams shlp = new LinearLayout.LayoutParams(-1, -2);
        shlp.topMargin = dp(16);
        panel.addView(sh, shlp);

        strengthBar = new SeekBar(this);
        strengthBar.setMax(10);
        strengthBar.setProgress(5);
        strengthBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                strength = 0.5 + p * 0.1;
            }

            public void onStartTrackingTouch(SeekBar sb) {}

            public void onStopTrackingTouch(SeekBar sb) {
                if (pcm != null && selected != 0) processAndPlay();
            }
        });
        panel.addView(strengthBar, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowlp = new LinearLayout.LayoutParams(-1, -2);
        rowlp.topMargin = dp(14);
        panel.addView(row, rowlp);

        playBtn = button("اسمع النتيجة", CHIP, TEXT, 54);
        LinearLayout.LayoutParams plp2 = new LinearLayout.LayoutParams(0, dp(54));
        plp2.weight = 1f;
        plp2.rightMargin = dp(6);
        playBtn.setLayoutParams(plp2);
        playBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                playPreview();
            }
        });
        row.addView(playBtn);

        Button orig = button("الأصلي", CHIP, TEXT, 54);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, dp(54));
        olp.weight = 1f;
        olp.leftMargin = dp(6);
        orig.setLayoutParams(olp);
        orig.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                playOriginal();
            }
        });
        row.addView(orig);

        saveBtn = button("احفظ وشارك", 0xFF2E7D4F, 0xFFFFFFFF, 58);
        saveBtn.setTextSize(18);
        LinearLayout.LayoutParams savlp = new LinearLayout.LayoutParams(-1, dp(58));
        savlp.topMargin = dp(14);
        saveBtn.setLayoutParams(savlp);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                saveAndShare();
            }
        });
        panel.addView(saveBtn);

        TextView hint = label("التسجيلات بتتحفظ في Music/غيّر صوتك", 12, MUTED, false);
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.topMargin = dp(14);
        root.addView(hint, hlp);

        paintChips();
        return sv;
    }

    private void paintChips() {
        for (int i = 0; i < chips.length; i++) {
            boolean on = i == selected;
            chips[i].setBackground(bg(on ? CHIP_ON : CHIP, dp(12), on ? 0 : dp(1), 0xFF33333D));
            chips[i].setTextColor(on ? 0xFF141414 : TEXT);
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void setStatus(String s) {
        status.setText(s);
    }

    // ---------------- recording ----------------

    private void askPermissionAndRecord() {
        if (Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startRecording();
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 7);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == 7) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) startRecording();
            else toast("لازم إذن المايك عشان أسجل");
        }
    }

    private void startRecording() {
        stopPlayer();
        int minBuf = AudioRecord.getMinBufferSize(Dsp.SR, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        if (minBuf <= 0) minBuf = 8192;
        try {
            rec = new AudioRecord(MediaRecorder.AudioSource.MIC, Dsp.SR,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(minBuf * 2, 16384));
        } catch (Throwable t) {
            rec = null;
        }
        if (rec == null || rec.getState() != AudioRecord.STATE_INITIALIZED) {
            if (rec != null) rec.release();
            rec = null;
            toast("مش قادر أفتح المايك");
            return;
        }
        isRec = true;
        shownSec = -1;
        pcm = null;
        lastPreview = null;
        panel.setVisibility(View.GONE);
        recordBtn.setText("وقّف التسجيل");
        recordBtn.setBackground(bg(REC_RED, dp(14), 0, 0));
        setStatus("بسجّل… اتكلم عادي");
        recThread = new Thread(new Runnable() {
            public void run() {
                recordLoop();
            }
        }, "rec");
        recThread.start();
    }

    private void recordLoop() {
        final int cap = Dsp.SR * 180;
        short[] all = new short[Dsp.SR * 15];
        int len = 0;
        short[] buf = new short[2048];
        long t0 = System.currentTimeMillis();
        try {
            rec.startRecording();
        } catch (Throwable t) {
            isRec = false;
        }
        int errors = 0;
        while (isRec) {
            int n = rec.read(buf, 0, buf.length);
            if (n < 0) {
                errors++;
                if (errors > 20) break;
                try { Thread.sleep(20); } catch (InterruptedException ignored) { break; }
                continue;
            }
            if (n > 0) {
                if (len + n > all.length) {
                    int want = Math.min(cap, Math.max(all.length * 2, len + n));
                    if (want <= all.length) break;
                    short[] na = new short[want];
                    System.arraycopy(all, 0, na, 0, len);
                    all = na;
                }
                System.arraycopy(buf, 0, all, len, n);
                len += n;
            }
            final int sec = (int) ((System.currentTimeMillis() - t0) / 1000);
            if (sec != shownSec) {
                shownSec = sec;
                ui.post(new Runnable() {
                    public void run() {
                        timer.setText(fmt(sec));
                    }
                });
            }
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
        short[] out = new short[len];
        System.arraycopy(all, 0, out, 0, len);
        final short[] done = out;
        ui.post(new Runnable() {
            public void run() {
                finishRecording(done);
            }
        });
    }

    private void stopRecording() {
        if (!isRec) return;
        isRec = false;
        recordBtn.setEnabled(false);
        setStatus("بجهّز التسجيل…");
        final Thread t = recThread;
        ui.postDelayed(new Runnable() {
            public void run() {
                recordBtn.setEnabled(true);
            }
        }, 900);
        if (t != null) {
            try {
                t.join(1500);
            } catch (InterruptedException ignored) {
            }
        }
    }

    private void finishRecording(short[] data) {
        recordBtn.setText("ابدأ تسجيل جديد");
        recordBtn.setBackground(bg(ACCENT, dp(14), 0, 0));
        if (data.length < Dsp.SR / 3) {
            setStatus("التسجيل قصير جدًا، جرّب تاني");
            return;
        }
        pcm = data;
        panel.setVisibility(View.VISIBLE);
        setStatus("التسجيل " + fmt(data.length / Dsp.SR) + " — اختار صوت من اللي تحت");
        selectPreset(1);
    }

    private String fmt(int sec) {
        return String.format(Locale.US, "%d:%02d", sec / 60, sec % 60);
    }

    // ---------------- preview ----------------

    private void selectPreset(int idx) {
        selected = idx;
        paintChips();
        processAndPlay();
    }

    private void processAndPlay() {
        if (pcm == null) return;
        stopPlayer();
        final int myGen = ++gen;
        final int idx = selected;
        final double s = strength;
        setStatus("بجهّز صوت «" + NAMES[idx] + "»…");
        playBtn.setEnabled(false);
        saveBtn.setEnabled(false);
        ex.execute(new Runnable() {
            public void run() {
                short[] res;
                try {
                    res = Dsp.apply(idx, pcm, s);
                } catch (Throwable t) {
                    res = pcm;
                }
                final short[] out = res;
                final File f = new File(getCacheDir(), "preview.wav");
                try {
                    Wav.write(f, out, Dsp.SR);
                } catch (Throwable ignored) {
                }
                ui.post(new Runnable() {
                    public void run() {
                        if (myGen != gen) return;
                        lastPreview = out;
                        playBtn.setEnabled(true);
                        saveBtn.setEnabled(true);
                        setStatus("الصوت: " + NAMES[idx]);
                        play(f.getAbsolutePath());
                    }
                });
            }
        });
    }

    private void playPreview() {
        if (lastPreview == null) {
            toast("اختار صوت الأول");
            return;
        }
        File f = new File(getCacheDir(), "preview.wav");
        play(f.getAbsolutePath());
    }

    private void playOriginal() {
        if (pcm == null) return;
        final short[] data = pcm;
        ex.execute(new Runnable() {
            public void run() {
                final File f = new File(getCacheDir(), "original.wav");
                try {
                    Wav.write(f, data, Dsp.SR);
                } catch (Throwable ignored) {
                }
                ui.post(new Runnable() {
                    public void run() {
                        play(f.getAbsolutePath());
                    }
                });
            }
        });
    }

    private void play(String path) {
        stopPlayer();
        try {
            player = new MediaPlayer();
            player.setDataSource(path);
            player.prepare();
            player.start();
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer mp) {
                    stopPlayer();
                }
            });
        } catch (Throwable t) {
            toast("مش قادر أشغّل الصوت");
        }
    }

    private void stopPlayer() {
        if (player != null) {
            try {
                player.stop();
            } catch (Throwable ignored) {
            }
            try {
                player.release();
            } catch (Throwable ignored) {
            }
            player = null;
        }
    }

    // ---------------- save ----------------

    private void saveAndShare() {
        if (lastPreview == null) {
            toast("اسمع النتيجة الأول وبعدين احفظ");
            return;
        }
        final short[] data = lastPreview;
        final String name = "sawt-"
                + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".wav";
        setStatus("بحفظ…");
        ex.execute(new Runnable() {
            public void run() {
                Uri uri = null;
                String where;
                try {
                    if (Build.VERSION.SDK_INT >= 29) {
                        ContentValues cv = new ContentValues();
                        cv.put(MediaStore.Audio.Media.DISPLAY_NAME, name);
                        cv.put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav");
                        cv.put(MediaStore.Audio.Media.RELATIVE_PATH,
                                Environment.DIRECTORY_MUSIC + "/غيّر صوتك");
                        cv.put(MediaStore.Audio.Media.IS_PENDING, 1);
                        uri = getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv);
                        if (uri == null) throw new Exception("insert فشل");
                        OutputStream os = getContentResolver().openOutputStream(uri);
                        Wav.write(os, data, Dsp.SR);
                        os.close();
                        ContentValues done = new ContentValues();
                        done.put(MediaStore.Audio.Media.IS_PENDING, 0);
                        getContentResolver().update(uri, done, null, null);
                        where = "Music/غيّر صوتك";
                    } else {
                        File dir = new File(Environment.getExternalStoragePublicDirectory(
                                Environment.DIRECTORY_MUSIC), "غيّر صوتك");
                        if (!dir.exists()) dir.mkdirs();
                        File f = new File(dir, name);
                        Wav.write(f, data, Dsp.SR);
                        MediaScannerConnection.scanFile(MainActivity.this,
                                new String[]{f.getAbsolutePath()}, null, null);
                        try {
                            ContentValues cv = new ContentValues();
                            cv.put(MediaStore.Audio.Media.DATA, f.getAbsolutePath());
                            cv.put(MediaStore.Audio.Media.DISPLAY_NAME, name);
                            cv.put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav");
                            uri = getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv);
                        } catch (Throwable ignored) {
                        }
                        where = "Music/غيّر صوتك";
                    }
                    final Uri u = uri;
                    final String w = where;
                    ui.post(new Runnable() {
                        public void run() {
                            setStatus("اتحفظ في " + w);
                            toast("اتحفظ في " + w);
                            if (u != null) share(u);
                        }
                    });
                } catch (final Throwable t) {
                    ui.post(new Runnable() {
                        public void run() {
                            setStatus("الحفظ فشل: " + t.getMessage());
                            toast("الحفظ فشل");
                        }
                    });
                }
            }
        });
    }

    private void share(Uri uri) {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("audio/wav");
        i.putExtra(Intent.EXTRA_STREAM, uri);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(i, "شارك التسجيل"));
        } catch (Throwable t) {
            toast("مفيش تطبيق للمشاركة");
        }
    }

    // ---------------- lifecycle ----------------

    @Override
    protected void onPause() {
        super.onPause();
        if (isRec) stopRecording();
        stopPlayer();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        isRec = false;
        stopPlayer();
        ex.shutdownNow();
    }
}
