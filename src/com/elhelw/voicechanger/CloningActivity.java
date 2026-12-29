package com.elhelw.voicechanger;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Records a sample for voice cloning: long (10-20 min) for RVC training, or quick (30 s) for zero-shot. */
public class CloningActivity extends Activity implements SampleService.Sink {

    private static final int REQ_MIC = 21;
    private static final int REQ_PICK_AUDIO = 22;
    private static final int LONG_TARGET = 600;
    private static final int LONG_MAX = 1200;
    private static final int LONG_CAP = 1800;
    private static final int QUICK_MAX = 30;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService ex = Executors.newSingleThreadExecutor();

    private int mode = 0; // 0 = long, 1 = quick

    private RecordButton rec;
    private LevelMeter meter;
    private TextView timer;
    private TextView status;
    private TextView clipWarn;
    private TextView targetLabel;
    private TextView notesList;
    private TextView modeLong;
    private TextView modeQuick;
    private ProgressBar targetBar;
    private LinearLayout resultCard;
    private TextView resultInfo;
    private TextView saveShareBtn;

    private File done;
    private int doneSec;
    private int doneClips;
    private boolean saving;
    private Runnable ticker;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.BG = Prefs.amoled(this) ? 0xFF000000 : 0xFF08070B;
        SampleService.sink = this;
        setContentView(build());
        paintMode();
        if (SampleService.running) {
            rec.setRecording(true);
            status.setText("بسجّل… سيب التطبيق شغال واتكلم عادي");
            startTicker();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        SampleService.sink = null;
        stopTicker();
        ex.shutdownNow();
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private TextView pill(String text, int bg, int fg, int strokeW, int strokeColor, float sp) {
        TextView t = Ui.text(this, text, sp, fg, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.outline(bg, dp(14), strokeW, strokeColor));
        t.setPadding(dp(16), dp(11), dp(16), dp(11));
        Ui.ripple(t);
        return t;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.outline(Ui.SURFACE, dp(20), dp(1), Ui.BORDER));
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(14);
        c.setLayoutParams(lp);
        return c;
    }

    private View build() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(20), dp(24), dp(20), dp(30));
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));

        TextView back = pill("رجوع", Ui.SURFACE2, Ui.TEXT, dp(1), Ui.BORDER, 13);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(back);

        TextView title = Ui.text(this, "عينة استنساخ", 22, Ui.TEXT, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2);
        tlp.weight = 1f;
        tlp.rightMargin = dp(12);
        head.addView(title, tlp);

        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(Ui.fill(Ui.SURFACE2, dp(16)));
        seg.setPadding(dp(4), dp(4), dp(4), dp(4));
        LinearLayout.LayoutParams seglp = new LinearLayout.LayoutParams(-1, -2);
        seglp.topMargin = dp(16);
        root.addView(seg, seglp);

        modeLong = Ui.text(this, "عينة طويلة 10–20 د", 14, Ui.DIM, true);
        modeQuick = Ui.text(this, "عينة سريعة 30 ث", 14, Ui.DIM, true);
        for (TextView t : new TextView[]{modeLong, modeQuick}) {
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(11), 0, dp(11));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2);
            lp.weight = 1f;
            seg.addView(t, lp);
        }
        modeLong.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (SampleService.running) return;
                mode = 0;
                paintMode();
            }
        });
        modeQuick.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (SampleService.running) return;
                mode = 1;
                paintMode();
            }
        });

        LinearLayout notes = card();
        notes.addView(Ui.text(this, "قبل ما تبدأ", 14, Ui.TEXT, true));
        notesList = Ui.text(this, "", 12, Ui.DIM, false);
        notesList.setLineSpacing(dp(5), 1f);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, -2);
        llp.topMargin = dp(8);
        notes.addView(notesList, llp);
        root.addView(notes);

        if (Prefs.source(this) == Prefs.SRC_INTERNAL) {
            LinearLayout warn = card();
            TextView w = Ui.text(this, "الإعداد الافتراضي عندك «صوت الجهاز» — هنا بنسجل من المايك بس، لأن صوت الجهاز مش صالح لتدريب موديل.",
                    12, 0xFFFFC24B, false);
            w.setLineSpacing(dp(4), 1f);
            warn.addView(w);
            root.addView(warn);
        }

        LinearLayout recBox = new LinearLayout(this);
        recBox.setOrientation(LinearLayout.VERTICAL);
        recBox.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(-1, -2);
        rblp.topMargin = dp(20);
        root.addView(recBox, rblp);

        rec = new RecordButton(this);
        recBox.addView(rec, new LinearLayout.LayoutParams(dp(168), dp(168)));
        rec.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (SampleService.running) stopSample();
                else askAndStart();
            }
        });

        timer = Ui.text(this, "0:00", 32, Ui.TEXT, true);
        timer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = dp(14);
        recBox.addView(timer, tl);

        TextView importBtn = pill("ارفع ملف صوتي موجود", Ui.SURFACE2, Ui.TEXT, dp(1), Ui.BORDER, 13);
        LinearLayout.LayoutParams iblp = new LinearLayout.LayoutParams(dp(230), dp(46));
        iblp.topMargin = dp(14);
        importBtn.setLayoutParams(iblp);
        importBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (SampleService.running) {
                    toast("فيه تسجيل شغال — وقّفه الأول");
                    return;
                }
                pickAudio();
            }
        });
        recBox.addView(importBtn);

        status = Ui.text(this, "دوس على الزرار وابدأ اتكلم", 13, Ui.DIM, false);
        status.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(-1, -2);
        stl.topMargin = dp(6);
        recBox.addView(status, stl);

        LinearLayout meterCard = card();
        meterCard.addView(Ui.text(this, "مستوى الصوت", 12, Ui.DIM, true));
        meter = new LevelMeter(this);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, dp(14));
        mlp.topMargin = dp(10);
        meterCard.addView(meter, mlp);

        clipWarn = Ui.text(this, "الصوت بيقص — بعّد شوية عن المايك", 12, Ui.RED, true);
        clipWarn.setVisibility(View.GONE);
        LinearLayout.LayoutParams cwlp = new LinearLayout.LayoutParams(-1, -2);
        cwlp.topMargin = dp(8);
        meterCard.addView(clipWarn, cwlp);

        targetLabel = Ui.text(this, "", 12, Ui.FAINT, false);
        LinearLayout.LayoutParams tglp = new LinearLayout.LayoutParams(-1, -2);
        tglp.topMargin = dp(12);
        meterCard.addView(targetLabel, tglp);

        targetBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        GradientDrawable tb = Ui.fill(Ui.SURFACE2, dp(4));
        GradientDrawable tf = Ui.fill(Ui.LIME, dp(4));
        android.graphics.drawable.ClipDrawable clip = new android.graphics.drawable.ClipDrawable(tf,
                Gravity.LEFT, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{tb, clip});
        layers.setLayerInset(1, dp(1), dp(1), dp(1), dp(1));
        targetBar.setProgressDrawable(layers);
        LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(-1, dp(8));
        tblp.topMargin = dp(8);
        meterCard.addView(targetBar, tblp);
        root.addView(meterCard);

        resultCard = card();
        resultCard.setVisibility(View.GONE);
        resultCard.addView(Ui.text(this, "العينة جاهزة", 16, Ui.TEXT, true));
        resultInfo = Ui.text(this, "", 13, Ui.DIM, false);
        resultInfo.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams rilp = new LinearLayout.LayoutParams(-1, -2);
        rilp.topMargin = dp(8);
        resultCard.addView(resultInfo, rilp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = dp(14);
        resultCard.addView(row, rlp);

        saveShareBtn = pill("احفظ وشارك", Ui.LIME, Ui.ON_LIME, 0, 0, 16);
        LinearLayout.LayoutParams sslp = new LinearLayout.LayoutParams(0, dp(54));
        sslp.weight = 1f;
        sslp.leftMargin = dp(5);
        saveShareBtn.setLayoutParams(sslp);
        saveShareBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                saveAndShare();
            }
        });
        row.addView(saveShareBtn);

        TextView again = pill("سجّل تاني", Ui.SURFACE2, Ui.TEXT, dp(1), Ui.BORDER, 14);
        LinearLayout.LayoutParams aglp = new LinearLayout.LayoutParams(0, dp(54));
        aglp.weight = 1f;
        aglp.rightMargin = dp(5);
        again.setLayoutParams(aglp);
        again.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                resultCard.setVisibility(View.GONE);
                done = null;
            }
        });
        row.addView(again);
        root.addView(resultCard);

        return sv;
    }

    private boolean quick() {
        return mode == 1;
    }

    private void paintMode() {
        boolean q = quick();
        modeLong.setBackground(Ui.fill(!q ? Ui.LIME : 0x00000000, dp(13)));
        modeLong.setTextColor(!q ? Ui.ON_LIME : Ui.DIM);
        modeQuick.setBackground(Ui.fill(q ? Ui.LIME : 0x00000000, dp(13)));
        modeQuick.setTextColor(q ? Ui.ON_LIME : Ui.DIM);

        if (notesList != null) {
            notesList.setText(q
                    ? "• اتكلم 30 ثانية بجمل كاملة واضحة، من غير سكتات طويلة\n"
                    + "• مكان هادي من غير دوشة أو موسيقى\n"
                    + "• مسافة ثابتة من المايك، ومتعليش صوتك عشان ميقصّش\n"
                    + "• التسجيل هيقف لوحده عند 30 ثانية\n"
                    + "• العينة السريعة للاستنساخ اللحظي (zero-shot) — الجودة أقل من عينة 10–20 دقيقة"
                    : "• مكان هادي من غير دوشة أو موسيقى\n"
                    + "• متكلم واحد بس (انت)\n"
                    + "• مسافة ثابتة من المايك، من غير ما تقرب وتعيد\n"
                    + "• اتكلم طبيعي بجمل كاملة، ومتعليش أوي عشان الصوت ميقصّش\n"
                    + "• سيب التطبيق مفتوح أو في الخلفية وهو بيسجل — هيوقف لوحده عند 30 دقيقة");
        }
        if (targetBar != null) {
            targetBar.setMax(q ? QUICK_MAX : LONG_MAX);
            targetBar.setProgress(0);
        }
        if (targetLabel != null) {
            targetLabel.setTextColor(Ui.FAINT);
            targetLabel.setText(q ? "0:00 من 0:30" : "0:00 من 10:00");
        }
        if (status != null && !SampleService.running) {
            status.setText(q
                    ? "عينة سريعة: 30 ثانية بالكتير"
                    : "دوس على الزرار وابدأ اتكلم");
        }
        if (timer != null && !SampleService.running) timer.setText("0:00");
    }

    // ---------------- recording ----------------

    private void askAndStart() {
        if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        startSample();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == REQ_MIC) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) startSample();
            else toast("لازم إذن المايك عشان نسجل العينة");
        }
    }

    private void startSample() {
        resultCard.setVisibility(View.GONE);
        done = null;
        SampleService.sink = this;
        Intent i = new Intent(this, SampleService.class)
                .setAction(SampleService.ACTION_START)
                .putExtra(SampleService.EXTRA_MAX, quick() ? QUICK_MAX : LONG_CAP);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
        rec.setRecording(true);
        rec.setTime("0:00");
        status.setText(quick() ? "بسجّل 30 ثانية… اتكلم" : "بسجّل… سيب التطبيق شغال واتكلم عادي");
        startTicker();
    }

    private void pickAudio() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("audio/*");
            startActivityForResult(i, REQ_PICK_AUDIO);
        } catch (Throwable t) {
            toast("مفيش تطبيق لاختيار الملفات");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK_AUDIO) return;
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final android.net.Uri uri = data.getData();
        status.setText("بستورد الملف…");
        rec.setEnabled(false);
        ex.execute(new Runnable() {
            public void run() {
                try {
                    final AudioImport.Result r = AudioImport.decode(CloningActivity.this, uri);
                    ui.post(new Runnable() {
                        public void run() {
                            rec.setEnabled(true);
                            showResult(r.file, r.seconds, r.clips);
                        }
                    });
                } catch (final Throwable t) {
                    ui.post(new Runnable() {
                        public void run() {
                            rec.setEnabled(true);
                            status.setText("الاستيراد فشل: " + t.getMessage());
                            toast("الاستيراد فشل");
                        }
                    });
                }
            }
        });
    }

    private void showResult(File file, int secs, int clips) {
        int minSec = quick() ? 8 : 10;
        if (file == null || !file.exists() || secs < minSec) {
            status.setText("الملف قصير أوي — لازم " + (quick() ? "٨ ثواني" : "١٠ ثواني") + " على الأقل");
            timer.setText("0:00");
            return;
        }
        done = file;
        doneSec = secs;
        doneClips = clips;
        status.setText("العينة جاهزة — راجعها وبعدين احفظها");
        timer.setText(fmt(secs));
        resultCard.setVisibility(View.VISIBLE);
        long mb = Math.max(1, file.length() / (1024 * 1024));
        String verdict;
        if (quick()) {
            verdict = secs < 15
                    ? "العينة قصيرة للاستنساخ السريع — ٢٠-٣٠ ثانية أفضل."
                    : "عينة سريعة: تنفع للاستنساخ اللحظي (zero-shot)، مش للتدريب الكامل.";
        } else if (secs >= LONG_TARGET) {
            verdict = "الطول كويس للتدريب.";
        } else {
            verdict = "المدة أقل من 10 دقايق — ينفع بس الجودة هتقل. الأفضل 10–20 دقيقة.";
        }
        String clipNote = clips > 0
                ? "\nفي " + clips + " نقطة صوت قصّت (clipping) — لو كتير، الأفضل ملف أنضف."
                : "\nمفيش قص في الصوت.";
        resultInfo.setText("الملف: " + file.getName()
                + "\nالمدة: " + fmt(secs) + "  •  الحجم: ~" + mb + " ميجا"
                + "\n" + verdict + clipNote);
    }

    private void stopSample() {
        startService(new Intent(this, SampleService.class).setAction(SampleService.ACTION_STOP));
        status.setText("بجهّز الملف…");
    }

    private void startTicker() {
        stopTicker();
        ticker = new Runnable() {
            public void run() {
                float lvl = SampleService.level;
                int sec = SampleService.seconds;
                boolean hot = SampleService.clipping;
                meter.set(lvl, hot);
                clipWarn.setVisibility(hot ? View.VISIBLE : View.GONE);
                String t = fmt(sec);
                timer.setText(t);
                rec.setLevel(lvl);
                rec.setTime(t);

                if (quick()) {
                    targetBar.setProgress(Math.min(QUICK_MAX, sec));
                    int left = QUICK_MAX - sec;
                    if (left <= 0) {
                        targetLabel.setText("خلص الوقت — بوقف");
                        targetLabel.setTextColor(Ui.LIME);
                    } else if (left <= 5) {
                        targetLabel.setText("فاضل " + left + " ثواني — خلّص جملتك");
                        targetLabel.setTextColor(Ui.RED);
                    } else if (left <= 10) {
                        targetLabel.setText(t + " من 0:30");
                        targetLabel.setTextColor(0xFFFFC24B);
                    } else {
                        targetLabel.setText(t + " من 0:30");
                        targetLabel.setTextColor(Ui.LIME);
                    }
                } else {
                    targetBar.setProgress(Math.min(LONG_MAX, sec));
                    targetLabel.setText(t + " من 10:00");
                    if (sec < 180) targetLabel.setTextColor(Ui.RED);
                    else if (sec < LONG_TARGET) targetLabel.setTextColor(0xFFFFC24B);
                    else if (sec <= LONG_MAX) targetLabel.setTextColor(Ui.LIME);
                    else targetLabel.setTextColor(0xFFFFC24B);
                }

                if (SampleService.running) ui.postDelayed(ticker, 100);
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

    @Override
    public void onDone(File file, int secs, int clips) {
        stopTicker();
        rec.setRecording(false);
        rec.setTime("");
        meter.set(0f, false);
        clipWarn.setVisibility(View.GONE);
        showResult(file, secs, clips);
    }

    @Override
    public void onFail(String message) {
        stopTicker();
        rec.setRecording(false);
        status.setText(message);
        toast(message);
    }

    private String fmt(int sec) {
        return String.format(Locale.US, "%d:%02d", sec / 60, sec % 60);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void saveAndShare() {
        if (done == null || saving) return;
        saving = true;
        saveShareBtn.setEnabled(false);
        status.setText("بحفظ…");
        final File src = done;
        final String name = done.getName();
        ex.execute(new Runnable() {
            public void run() {
                final Saver.Result r = Saver.saveFile(CloningActivity.this, src, name);
                ui.post(new Runnable() {
                    public void run() {
                        saving = false;
                        saveShareBtn.setEnabled(true);
                        if (r.error != null) {
                            status.setText("الحفظ فشل: " + r.error);
                            toast("الحفظ فشل");
                            return;
                        }
                        status.setText("اتحفظ في " + r.label);
                        toast("اتحفظ في " + r.label);
                        if (r.uri != null) share(r.uri);
                    }
                });
            }
        });
    }

    private void share(Uri uri) {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("audio/wav");
        i.putExtra(Intent.EXTRA_STREAM, uri);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(i, "شارك العينة"));
        } catch (Throwable t) {
            toast("مفيش تطبيق للمشاركة");
        }
    }
}
