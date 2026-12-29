package com.elhelw.voicechanger;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.GridLayout;
import android.widget.ProgressBar;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.Locale;
import com.elhelw.voicechanger.engine.RvcEngine;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity implements CaptureService.Sink {

    static final String[] NAMES = {
            "طبيعي", "بنت", "طفل", "راجل تخين", "وحش", "روبوت",
            "مكالمة", "راديو", "صدى", "كهف", "همس", "فضائي"
    };

    private static final int REQ_MIC = 7;
    private static final int REQ_PROJ = 9;
    private static final int REQ_PICK = 31;
    /** Imported files are capped so a long file can't blow the heap or hang the model. */
    private static final int MAX_IMPORT_SEC = 180;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService ex = Executors.newSingleThreadExecutor();

    private TextView timeLbl;
    private TextView statusLbl;
    private TextView srcHint;
    private TextView destHint;
    private TextView strengthVal;
    private RecordButton recBtn;
    private LinearLayout panel;
    private TextView[] chips;
    private WaveformView wave;
    private SeekBar strengthBar;
    private TextView playBtn;
    private TextView origBtn;
    private TextView saveBtn;
    private TextView shareBtn;
    private TextView srcMic;
    private TextView srcInt;

    private final MicRecorder mic = new MicRecorder();
    private short[] pcm;
    private short[] preview;
    private int selected = 1;
    private int source = Prefs.SRC_MIC;
    private double strength = 1.0;
    private MediaPlayer player;
    private boolean internalRecording;
    private Runnable ticker;
    private Runnable playTicker;
    private Uri lastSaved;
    private int gen;
    private int previewSr = Dsp.SR;
    private LinearLayout modelBox;
    private TextView modelName;
    private TextView modelBtn;
    private TextView modelPick;
    private TextView modelStatus;
    private ProgressBar modelBar;
    private boolean converting;
    private boolean importing;
    private String importName;
    private TextView panelSrc;
    private TextView importBtn;

    // ---------------- lifecycle ----------------

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.BG = Prefs.amoled(this) ? 0xFF000000 : 0xFF08070B;
        source = Prefs.source(this);
        selected = Prefs.effect(this);
        strength = Prefs.strengthValue(this);
        CaptureService.sink = this;
        setContentView(buildUi());
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 11);
        }
        paintSource();
        paintChips();
        strengthBar.setProgress(Prefs.strength(this));
    }

    @Override
    protected void onResume() {
        super.onResume();
        source = Prefs.source(this);
        strength = Prefs.strengthValue(this);
        paintSource();
        refreshModelCard();
        destHint.setText("الحفظ في: " + Prefs.destLabel(this));
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mic.isRecording()) {
            stopRecording();
        }
        stopPlayer();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        CaptureService.sink = null;
        stopPlayer();
        ex.shutdownNow();
    }

    // ---------------- ui ----------------

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private TextView pill(String text, int bg, int fg, int strokeW, int strokeColor, float sp) {
        TextView t = Ui.text(this, text, sp, fg, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.outline(bg, dp(14), strokeW, strokeColor));
        t.setPadding(dp(16), dp(10), dp(16), dp(10));
        Ui.ripple(t);
        return t;
    }

    private View buildUi() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(20), dp(26), dp(20), dp(30));
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));

        // header
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2);
        tlp.weight = 1f;
        head.addView(titles, tlp);

        View bar = new View(this);
        bar.setBackground(Ui.fill(Ui.LIME, dp(2)));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(34), dp(4));
        blp.bottomMargin = dp(12);
        titles.addView(bar, blp);

        TextView brand = Ui.text(this, "ELHELW", 11, Ui.LIME, true);
        brand.setLetterSpacing(0.28f);
        titles.addView(brand);

        TextView title = Ui.text(this, "غيّر صوتك", 30, Ui.TEXT, true);
        LinearLayout.LayoutParams titlp = new LinearLayout.LayoutParams(-1, -2);
        titlp.topMargin = dp(4);
        titles.addView(title, titlp);

        TextView settingsBtn = pill("إعدادات", Ui.SURFACE2, Ui.TEXT, dp(1), Ui.BORDER, 13);
        settingsBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        head.addView(settingsBtn);

        TextView sub = Ui.text(this, "سجّل من المايك أو من صوت الجهاز، اختار الصوت، اسمع، وبعدين احفظ",
                13, Ui.DIM, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = dp(10);
        root.addView(sub, slp);

        // source card
        LinearLayout srcCard = new LinearLayout(this);
        srcCard.setOrientation(LinearLayout.VERTICAL);
        srcCard.setBackground(Ui.outline(Ui.SURFACE, dp(20), dp(1), Ui.BORDER));
        srcCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(-1, -2);
        sclp.topMargin = dp(20);
        root.addView(srcCard, sclp);

        srcCard.addView(Ui.text(this, "مصدر التسجيل", 13, Ui.DIM, true));

        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(Ui.fill(Ui.SURFACE2, dp(16)));
        seg.setPadding(dp(4), dp(4), dp(4), dp(4));
        LinearLayout.LayoutParams seglp = new LinearLayout.LayoutParams(-1, -2);
        seglp.topMargin = dp(10);
        srcCard.addView(seg, seglp);

        srcMic = Ui.text(this, "المايك", 15, Ui.DIM, true);
        srcInt = Ui.text(this, "صوت الجهاز", 15, Ui.DIM, true);
        for (TextView t : new TextView[]{srcMic, srcInt}) {
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(11), 0, dp(11));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2);
            lp.weight = 1f;
            seg.addView(t, lp);
        }
        srcMic.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (isRecording()) return;
                source = Prefs.SRC_MIC;
                Prefs.setSource(MainActivity.this, source);
                paintSource();
            }
        });
        srcInt.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (isRecording()) return;
                source = Prefs.SRC_INTERNAL;
                Prefs.setSource(MainActivity.this, source);
                paintSource();
            }
        });

        srcHint = Ui.text(this, "", 12, Ui.FAINT, false);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
        hl.topMargin = dp(10);
        srcCard.addView(srcHint, hl);

        // record area
        LinearLayout recBox = new LinearLayout(this);
        recBox.setOrientation(LinearLayout.VERTICAL);
        recBox.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(-1, -2);
        rblp.topMargin = dp(26);
        root.addView(recBox, rblp);

        recBtn = new RecordButton(this);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(184), dp(184));
        recBox.addView(recBtn, rlp);
        recBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onRecord();
            }
        });

        timeLbl = Ui.text(this, "0:00", 34, Ui.TEXT, true);
        timeLbl.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = dp(16);
        recBox.addView(timeLbl, tl);

        statusLbl = Ui.text(this, "دوس الزرار وابدأ الكلام", 13, Ui.DIM, false);
        statusLbl.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(-1, -2);
        stl.topMargin = dp(6);
        recBox.addView(statusLbl, stl);

        importBtn = pill("ارفع ملف صوتي من الموبايل", Ui.SURFACE2, Ui.TEXT, dp(1), Ui.BORDER, 15);
        LinearLayout.LayoutParams iblp = new LinearLayout.LayoutParams(-1, dp(54));
        iblp.topMargin = dp(18);
        importBtn.setLayoutParams(iblp);
        importBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickAudio();
            }
        });
        recBox.addView(importBtn);

        TextView importHint = Ui.text(this,
                "WAV / MP3 / M4A / OGG — ملف موجود بدل المايك، ونفس التغييرات والحفظ", 12, Ui.FAINT, false);
        importHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ihlp = new LinearLayout.LayoutParams(-1, -2);
        ihlp.topMargin = dp(8);
        recBox.addView(importHint, ihlp);

        LinearLayout cloneCard = new LinearLayout(this);
        cloneCard.setOrientation(LinearLayout.VERTICAL);
        cloneCard.setBackground(Ui.outline(Ui.SURFACE, dp(20), dp(1), Ui.BORDER));
        cloneCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams cclp = new LinearLayout.LayoutParams(-1, -2);
        cclp.topMargin = dp(20);
        root.addView(cloneCard, cclp);

        cloneCard.addView(Ui.text(this, "عينة استنساخ صوت", 15, Ui.TEXT, true));
        TextView cloneSub = Ui.text(this,
                "سجّل 10–20 دقيقة نضيفة من المايك عشان ندرّب موديل صوتك", 12, Ui.FAINT, false);
        LinearLayout.LayoutParams cslp = new LinearLayout.LayoutParams(-1, -2);
        cslp.topMargin = dp(5);
        cloneCard.addView(cloneSub, cslp);
        cloneCard.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, CloningActivity.class));
            }
        });
        Ui.ripple(cloneCard);

        // results panel
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Ui.outline(Ui.SURFACE, dp(22), dp(1), Ui.BORDER));
        panel.setPadding(dp(16), dp(18), dp(16), dp(18));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
        plp.topMargin = dp(24);
        panel.setVisibility(View.GONE);
        root.addView(panel, plp);

        panelSrc = Ui.text(this, "", 12, Ui.DIM, false);
        LinearLayout.LayoutParams pslp = new LinearLayout.LayoutParams(-1, -2);
        pslp.bottomMargin = dp(10);
        panel.addView(panelSrc, pslp);

        wave = new WaveformView(this);
        panel.addView(wave, new LinearLayout.LayoutParams(-1, dp(72)));

        TextView pick = Ui.text(this, "اختار الصوت", 15, Ui.TEXT, true);
        LinearLayout.LayoutParams pklp = new LinearLayout.LayoutParams(-1, -2);
        pklp.topMargin = dp(20);
        panel.addView(pick, pklp);

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(3);
        grid.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, -2);
        glp.topMargin = dp(10);
        panel.addView(grid, glp);

        chips = new TextView[NAMES.length];
        for (int i = 0; i < NAMES.length; i++) {
            final int idx = i;
            TextView c = Ui.text(this, NAMES[i], 13, Ui.TEXT, false);
            c.setGravity(Gravity.CENTER);
            GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
            gp.width = 0;
            gp.height = dp(52);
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

        LinearLayout strengthHead = new LinearLayout(this);
        strengthHead.setOrientation(LinearLayout.HORIZONTAL);
        strengthHead.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams shlp = new LinearLayout.LayoutParams(-1, -2);
        shlp.topMargin = dp(20);
        panel.addView(strengthHead, shlp);

        TextView sh = Ui.text(this, "شدة التغيير", 14, Ui.TEXT, true);
        LinearLayout.LayoutParams shw = new LinearLayout.LayoutParams(0, -2);
        shw.weight = 1f;
        strengthHead.addView(sh, shw);

        strengthVal = Ui.text(this, "", 13, Ui.LIME, true);
        strengthHead.addView(strengthVal);

        strengthBar = new SeekBar(this);
        strengthBar.setMax(10);
        strengthBar.setSplitTrack(false);
        GradientDrawable trackBg = Ui.fill(Ui.SURFACE2, dp(4));
        GradientDrawable trackFg = Ui.fill(Ui.LIME, dp(4));
        android.graphics.drawable.ClipDrawable clip = new android.graphics.drawable.ClipDrawable(
                trackFg, Gravity.LEFT, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{trackBg, clip});
        layers.setLayerInset(1, dp(1), dp(1), dp(1), dp(1));
        strengthBar.setProgressDrawable(layers);
        GradientDrawable thumb = Ui.fill(Ui.LIME, dp(9));
        thumb.setSize(dp(18), dp(18));
        strengthBar.setThumb(thumb);
        strengthBar.setThumbOffset(dp(4));
        strengthBar.setPadding(dp(2), dp(8), dp(2), dp(8));
        strengthBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                strength = 0.5 + p * 0.1;
                strengthVal.setText(pct());
            }

            public void onStartTrackingTouch(SeekBar sb) {
            }

            public void onStopTrackingTouch(SeekBar sb) {
                Prefs.setStrength(MainActivity.this, sb.getProgress());
                if (pcm != null && selected != 0) processAndPlay();
            }
        });
        panel.addView(strengthBar, new LinearLayout.LayoutParams(-1, -2));

        modelBox = new LinearLayout(this);
        modelBox.setOrientation(LinearLayout.VERTICAL);
        modelBox.setBackground(Ui.outline(Ui.SURFACE2, dp(16), dp(1), Ui.BORDER));
        modelBox.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams mblp = new LinearLayout.LayoutParams(-1, -2);
        mblp.topMargin = dp(18);
        panel.addView(modelBox, mblp);

        modelBox.addView(Ui.text(this, "صوت مستنسخ (موديل)", 14, Ui.TEXT, true));
        modelName = Ui.text(this, "", 12, Ui.DIM, false);
        LinearLayout.LayoutParams mnlp = new LinearLayout.LayoutParams(-1, -2);
        mnlp.topMargin = dp(6);
        modelBox.addView(modelName, mnlp);

        modelBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        modelBar.setMax(1000);
        GradientDrawable mtb = Ui.fill(Ui.SURFACE, dp(4));
        GradientDrawable mtf = Ui.fill(Ui.PURPLE, dp(4));
        android.graphics.drawable.ClipDrawable mclip = new android.graphics.drawable.ClipDrawable(mtf,
                Gravity.LEFT, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        android.graphics.drawable.LayerDrawable mlayers = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{mtb, mclip});
        mlayers.setLayerInset(1, dp(1), dp(1), dp(1), dp(1));
        modelBar.setProgressDrawable(mlayers);
        LinearLayout.LayoutParams mblp2 = new LinearLayout.LayoutParams(-1, dp(8));
        mblp2.topMargin = dp(10);
        modelBar.setVisibility(View.GONE);
        modelBox.addView(modelBar, mblp2);

        modelStatus = Ui.text(this, "", 11, Ui.FAINT, false);
        LinearLayout.LayoutParams mslp2 = new LinearLayout.LayoutParams(-1, -2);
        mslp2.topMargin = dp(6);
        modelBox.addView(modelStatus, mslp2);

        LinearLayout mrow = new LinearLayout(this);
        mrow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mrlp = new LinearLayout.LayoutParams(-1, -2);
        mrlp.topMargin = dp(10);
        modelBox.addView(mrow, mrlp);

        modelBtn = pill("حوّل بالموديل", Ui.PURPLE, 0xFFFFFFFF, 0, 0, 14);
        LinearLayout.LayoutParams mbtnlp = new LinearLayout.LayoutParams(0, dp(50));
        mbtnlp.weight = 1.2f;
        mbtnlp.leftMargin = dp(5);
        modelBtn.setLayoutParams(mbtnlp);
        modelBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (ModelStore.ready(MainActivity.this)) convertWithModel();
                else {
                    startActivity(new Intent(MainActivity.this, ModelsActivity.class));
                }
            }
        });
        mrow.addView(modelBtn);

        modelPick = pill("تغيير الموديل", Ui.SURFACE, Ui.TEXT, dp(1), Ui.BORDER, 13);
        LinearLayout.LayoutParams mpklp = new LinearLayout.LayoutParams(0, dp(50));
        mpklp.weight = 1f;
        mpklp.rightMargin = dp(5);
        modelPick.setLayoutParams(mpklp);
        modelPick.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, ModelsActivity.class));
            }
        });
        mrow.addView(modelPick);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowlp = new LinearLayout.LayoutParams(-1, -2);
        rowlp.topMargin = dp(16);
        panel.addView(row, rowlp);

        playBtn = pill("اسمع النتيجة", Ui.PURPLE, 0xFFFFFFFF, 0, 0, 15);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(0, dp(52));
        pblp.weight = 1f;
        pblp.leftMargin = dp(5);
        playBtn.setLayoutParams(pblp);
        playBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                playPreview();
            }
        });
        row.addView(playBtn);

        origBtn = pill("الأصلي", Ui.SURFACE2, Ui.TEXT, dp(1), Ui.BORDER, 15);
        LinearLayout.LayoutParams oblp = new LinearLayout.LayoutParams(0, dp(52));
        oblp.weight = 1f;
        oblp.rightMargin = dp(5);
        origBtn.setLayoutParams(oblp);
        origBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                playOriginal();
            }
        });
        row.addView(origBtn);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams row2lp = new LinearLayout.LayoutParams(-1, -2);
        row2lp.topMargin = dp(10);
        panel.addView(row2, row2lp);

        saveBtn = pill("احفظ", Ui.LIME, Ui.ON_LIME, 0, 0, 17);
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(0, dp(56));
        sblp.weight = 1f;
        sblp.leftMargin = dp(5);
        saveBtn.setLayoutParams(sblp);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                saveTake();
            }
        });
        row2.addView(saveBtn);

        shareBtn = pill("شارك", Ui.SURFACE2, Ui.DIM, dp(1), Ui.BORDER, 15);
        LinearLayout.LayoutParams shblp = new LinearLayout.LayoutParams(0, dp(56));
        shblp.weight = 1f;
        shblp.rightMargin = dp(5);
        shareBtn.setLayoutParams(shblp);
        shareBtn.setEnabled(false);
        shareBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (lastSaved != null) share(lastSaved);
            }
        });
        row2.addView(shareBtn);

        destHint = Ui.text(this, "الحفظ في: " + Prefs.destLabel(this), 12, Ui.FAINT, false);
        destHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dhlp = new LinearLayout.LayoutParams(-1, -2);
        dhlp.topMargin = dp(16);
        root.addView(destHint, dhlp);

        return sv;
    }

    private String pct() {
        int p = strengthBar == null ? 5 : strengthBar.getProgress();
        return "٪" + (p * 10);
    }

    private void paintSource() {
        boolean mic = source == Prefs.SRC_MIC;
        srcMic.setBackground(Ui.fill(mic ? Ui.LIME : 0x00000000, dp(13)));
        srcMic.setTextColor(mic ? Ui.ON_LIME : Ui.DIM);
        srcInt.setBackground(Ui.fill(!mic ? Ui.LIME : 0x00000000, dp(13)));
        srcInt.setTextColor(!mic ? Ui.ON_LIME : Ui.DIM);
        srcHint.setText(mic
                ? "بيسجل من مايك الموبايل."
                : "بيسجل صوت الجهاز نفسه (أغاني/فيديوهات/مكالمات مش). هيطلب منك موافقة تسجيل الشاشة.");
    }

    private void paintChips() {
        if (chips == null) return;
        for (int i = 0; i < chips.length; i++) {
            boolean on = i == selected;
            chips[i].setBackground(Ui.outline(on ? Ui.LIME_SOFT : Ui.SURFACE2, dp(13),
                    dp(1), on ? Ui.LIME : Ui.BORDER));
            chips[i].setTextColor(on ? Ui.LIME : Ui.DIM);
            chips[i].setTypeface(Ui.tf(this, on));
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void buzz(int ms) {
        if (!Prefs.vibrate(this)) return;
        try {
            Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (v != null) v.vibrate(ms);
        } catch (Throwable ignored) {
        }
    }

    private void confirm(String title, String body, String ok, final Runnable onOk) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.outline(Ui.SURFACE, dp(22), dp(1), Ui.BORDER));
        box.setPadding(dp(20), dp(20), dp(20), dp(16));
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        box.addView(Ui.text(this, title, 17, Ui.TEXT, true));
        TextView b = Ui.text(this, body, 13, Ui.DIM, false);
        b.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = dp(10);
        box.addView(b, blp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = dp(18);
        box.addView(row, rlp);

        TextView cancel = pill("إلغاء", Ui.SURFACE2, Ui.DIM, dp(1), Ui.BORDER, 14);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(48));
        clp.weight = 1f;
        clp.leftMargin = dp(5);
        cancel.setLayoutParams(clp);
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
            }
        });
        row.addView(cancel);

        TextView okBtn = pill(ok, Ui.LIME, Ui.ON_LIME, 0, 0, 15);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, dp(48));
        olp.weight = 1f;
        olp.rightMargin = dp(5);
        okBtn.setLayoutParams(olp);
        okBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
                onOk.run();
            }
        });
        row.addView(okBtn);

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            w.setLayout(dp(300), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    // ---------------- recording ----------------

    private boolean isRecording() {
        return mic.isRecording() || internalRecording;
    }

    private void onRecord() {
        if (importing) {
            toast("بستورد الملف… استنى ثانية");
            return;
        }
        if (isRecording()) {
            stopRecording();
            return;
        }
        if (source == Prefs.SRC_MIC) {
            askMicThenStart();
        } else {
            askInternal();
        }
    }

    private void askMicThenStart() {
        if (Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startMic();
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == REQ_MIC) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) startMic();
            else toast("لازم إذن المايك عشان أسجل");
        }
    }

    private void startMic() {
        stopPlayer();
        if (!mic.start()) {
            toast("مش قادر أفتح المايك");
            return;
        }
        beginRecordingUi();
        statusLbl.setText("بسجّل من المايك…");
    }

    private void beginRecordingUi() {
        panel.setVisibility(View.GONE);
        preview = null;
        pcm = null;
        importName = null;
        if (panelSrc != null) panelSrc.setText("");
        lastSaved = null;
        shareBtn.setEnabled(false);
        shareBtn.setTextColor(Ui.DIM);
        recBtn.setRecording(true);
        recBtn.setTime("0:00");
        buzz(18);
        startTicker();
    }

    private void startTicker() {
        stopTicker();
        ticker = new Runnable() {
            public void run() {
                if (!isRecording()) return;
                float lvl;
                int sec;
                if (mic.isRecording()) {
                    lvl = mic.level();
                    sec = mic.seconds();
                } else {
                    lvl = CaptureService.level;
                    sec = CaptureService.seconds;
                }
                recBtn.setLevel(lvl);
                recBtn.setTime(fmt(sec));
                timeLbl.setText(fmt(sec));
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

    private void askInternal() {
        if (Build.VERSION.SDK_INT < 29) {
            toast("تسجيل صوت الجهاز محتاج أندرويد 10 أو أحدث");
            return;
        }
        confirm("تسجيل صوت الجهاز",
                "أندرويد هيظهرلك تحذير إن التطبيق هيقدر يشوف الشاشة. ده مطلوب من النظام لتسجيل الصوت الداخلي، وإحنا مش بنسجل الشاشة ولا بنبعتها في أي مكان.\n\nمش هيشتغل مع تطبيقات بتمنع التسجيل (بنوك، مكالمات، وبعض تطبيقات الفيديو).",
                "تمام", new Runnable() {
                    public void run() {
                        MediaProjectionManager mpm = (MediaProjectionManager)
                                getSystemService(MEDIA_PROJECTION_SERVICE);
                        try {
                            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJ);
                        } catch (Throwable t) {
                            toast("مش قادر أطلب موافقة تسجيل الشاشة");
                        }
                    }
                });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PICK) {
            importing = false;
            if (importBtn != null) importBtn.setEnabled(true);
            if (res == RESULT_OK && data != null && data.getData() != null) {
                importFile(data.getData());
            } else if (pcm == null) {
                timeLbl.setText("0:00");
                statusLbl.setText("دوس الزرار وابدأ الكلام");
            }
            return;
        }
        if (req != REQ_PROJ) return;
        if (res != RESULT_OK || data == null) {
            toast("لازم توافق على تسجيل الشاشة عشان نسجل صوت الجهاز");
            return;
        }
        stopPlayer();
        CaptureService.sink = this;
        Intent i = new Intent(this, CaptureService.class)
                .setAction(CaptureService.ACTION_START)
                .putExtra(CaptureService.EXTRA_CODE, res)
                .putExtra(CaptureService.EXTRA_DATA, data);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
        internalRecording = true;
        beginRecordingUi();
        statusLbl.setText("بسجّل صوت الجهاز… شغّل اللي انت عايزه");
    }

    private void stopRecording() {
        if (mic.isRecording()) {
            short[] data = mic.stop();
            buzz(12);
            doneRecording(data);
        } else if (internalRecording) {
            startService(new Intent(this, CaptureService.class).setAction(CaptureService.ACTION_STOP));
            statusLbl.setText("بجهّز التسجيل…");
        }
    }

    @Override
    public void onDone(short[] data) {
        internalRecording = false;
        buzz(12);
        doneRecording(data);
    }

    @Override
    public void onFail(String message) {
        internalRecording = false;
        recBtn.setRecording(false);
        stopTicker();
        statusLbl.setText(message);
        toast(message);
    }

    private void doneRecording(short[] data) {
        recBtn.setRecording(false);
        recBtn.setTime("");
        stopTicker();
        if (data == null || data.length < Dsp.SR / 3) {
            statusLbl.setText("التسجيل قصير جدًا، جرّب تاني");
            timeLbl.setText("0:00");
            return;
        }
        pcm = data;
        importName = null;
        panel.setVisibility(View.VISIBLE);
        panelSrc.setText("المصدر: "
                + (source == Prefs.SRC_MIC ? "تسجيل من المايك" : "تسجيل من صوت الجهاز")
                + "  •  " + fmt(pcm.length / Dsp.SR));
        wave.setData(pcm);
        wave.setProgress(0f);
        timeLbl.setText(fmt(pcm.length / Dsp.SR));
        statusLbl.setText("التسجيل " + fmt(pcm.length / Dsp.SR) + " — اختار صوت من اللي تحت");
        selectPreset(Prefs.effect(this));
    }

    private String fmt(int sec) {
        return String.format(Locale.US, "%d:%02d", sec / 60, sec % 60);
    }

    // ---------------- preview ----------------

    private void selectPreset(int idx) {
        selected = idx;
        Prefs.setEffect(this, idx);
        paintChips();
        processAndPlay();
    }

    private void processAndPlay() {
        if (pcm == null) return;
        stopPlayer();
        final int myGen = ++gen;
        final int idx = selected;
        final double s = strength;
        statusLbl.setText("بجهّز صوت «" + NAMES[idx] + "»…");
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
                        preview = out;
                        previewSr = Dsp.SR;
                        playBtn.setEnabled(true);
                        saveBtn.setEnabled(true);
                        statusLbl.setText("الصوت: " + NAMES[idx]);
                        play(f.getAbsolutePath(), true);
                    }
                });
            }
        });
    }

    private void playPreview() {
        if (preview == null) {
            toast("اختار صوت الأول");
            return;
        }
        play(new File(getCacheDir(), "preview.wav").getAbsolutePath(), true);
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
                        play(f.getAbsolutePath(), false);
                    }
                });
            }
        });
    }

    private void play(String path, boolean withProgress) {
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
            if (withProgress) startPlayTicker();
        } catch (Throwable t) {
            toast("مش قادر أشغّل الصوت");
        }
    }

    private void startPlayTicker() {
        stopPlayTicker();
        playTicker = new Runnable() {
            public void run() {
                if (player == null) {
                    wave.setProgress(0f);
                    return;
                }
                try {
                    int d = player.getDuration();
                    int p = player.getCurrentPosition();
                    if (d > 0) wave.setProgress((float) p / d);
                } catch (Throwable ignored) {
                }
                ui.postDelayed(playTicker, 100);
            }
        };
        ui.post(playTicker);
    }

    private void stopPlayTicker() {
        if (playTicker != null) {
            ui.removeCallbacks(playTicker);
            playTicker = null;
        }
    }

    private void stopPlayer() {
        stopPlayTicker();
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
        if (wave != null) wave.setProgress(0f);
    }

    // ---------------- save ----------------

    private void saveTake() {
        if (preview == null) {
            toast("اسمع النتيجة الأول وبعدين احفظ");
            return;
        }
        final short[] data = preview;
        final int sr = previewSr;
        saveBtn.setEnabled(false);
        statusLbl.setText("بحفظ…");
        ex.execute(new Runnable() {
            public void run() {
                final Saver.Result r = Saver.save(MainActivity.this, data, sr);
                ui.post(new Runnable() {
                    public void run() {
                        saveBtn.setEnabled(true);
                        if (r.error != null) {
                            statusLbl.setText("الحفظ فشل: " + r.error);
                            toast("الحفظ فشل");
                            return;
                        }
                        lastSaved = r.uri;
                        statusLbl.setText("اتحفظ في " + r.label);
                        toast("اتحفظ في " + r.label);
                        shareBtn.setEnabled(true);
                        shareBtn.setTextColor(Ui.TEXT);
                        if (Prefs.autoShare(MainActivity.this) && r.uri != null) share(r.uri);
                    }
                });
            }
        });
    }

    // ---------------- cloned model ----------------

    private void refreshModelCard() {
        if (modelName == null || modelBtn == null) return;
        int state = ModelStore.selectionState(this);
        boolean basics = ModelStore.basicsReady(this);
        File m = ModelStore.selectedFile(this);
        if (state == ModelStore.SEL_BAD) {
            modelName.setText("الاختيار الحالي غير صالح (ملف ناقص أو ملف أساسيات) — اختار صوت من القائمة");
            modelName.setTextColor(Ui.RED);
        } else if (m == null) {
            modelName.setText(basics
                    ? "مفيش موديل مختار — اختار صوت من القائمة"
                    : "مفيش موديل مختار — نزّل الأساسيات واختار صوت");
            modelName.setTextColor(Ui.DIM);
        } else {
            modelName.setText("المختار: " + m.getName() + (basics ? "" : "  (ناقص الأساسيات)"));
            modelName.setTextColor(basics ? Ui.LIME : 0xFFFFC24B);
        }
        boolean ready = basics && m != null;
        modelBtn.setEnabled(ready && !converting);
        modelBtn.setText(converting ? "بيحوّل…" : "حوّل بالموديل");
        modelBtn.setBackground(Ui.fill(ready ? Ui.PURPLE : 0xFF2A2438, dp(14)));
        modelBtn.setTextColor(ready ? 0xFFFFFFFF : Ui.FAINT);
        modelPick.setText(m == null ? "اختار موديل" : "تغيير الموديل");
    }

    private void convertWithModel() {
        if (pcm == null) {
            toast("ارفع ملف أو سجّل الأول");
            return;
        }
        if (converting) return;
        if (!ModelStore.ready(this)) {
            refreshModelCard();
            return;
        }
        final int secs = pcm.length / Dsp.SR;
        if (secs > 20) {
            final int est = Math.max(20, secs / 2);
            confirm("تحويل بالموديل",
                    "المقطع طوله " + fmt(secs) + ". التحويل على الموبايل بياخد تقريبًا "
                            + fmt(est) + " وممكن الموبايل يسخن شوية. نكمل؟",
                    "نكمل", new Runnable() {
                        public void run() {
                            doConvert();
                        }
                    });
            return;
        }
        doConvert();
    }

    private void doConvert() {
        if (pcm == null || converting) return;
        stopPlayer();
        converting = true;
        modelBtn.setEnabled(false);
        modelBar.setVisibility(View.VISIBLE);
        modelBar.setProgress(0);
        modelStatus.setText("بجهّز الموديل…");
        refreshModelCard();
        final short[] src = pcm;
        final String hub = ModelStore.hubert(this).getAbsolutePath();
        final String rmv = ModelStore.rmvpe(this).getAbsolutePath();
        File mf = ModelStore.selectedFile(this);
        final String model = mf == null ? "" : mf.getAbsolutePath();
        File idxf = ModelStore.indexFor(this, mf);
        final String index = idxf == null ? "" : idxf.getAbsolutePath();
        final int threads = Math.max(2, Runtime.getRuntime().availableProcessors() - 1);
        ex.execute(new Runnable() {
            public void run() {
                final RvcEngine eng = new RvcEngine();
                try {
                    String err = eng.load(hub, rmv, model, index, threads);
                    if (!"ok".equals(err)) {
                        finishModel(err);
                        return;
                    }
                    float[] f = new float[src.length];
                    for (int i = 0; i < src.length; i++) f[i] = src[i] / 32768f;
                    final float[] x16 = eng.to16k(f, Dsp.SR);
                    ui.post(new Runnable() {
                        public void run() {
                            modelStatus.setText("بيحوّل…");
                        }
                    });
                    float[] out = eng.convert(x16, 0f, 0.5f, new Progress() {
                        public void on(final String stage, final float p) {
                            ui.post(new Runnable() {
                                public void run() {
                                    modelBar.setProgress((int) (p * 1000));
                                    String st = (stage == null || stage.length() == 0) ? "التحويل" : stage;
                                    modelStatus.setText(st + " — ٪" + (int) (p * 100));
                                }
                            });
                        }
                    });
                    if (out == null || out.length < 1000) {
                        finishModel("مفيش ناتج من الموديل");
                        return;
                    }
                    short[] shorts = new short[out.length];
                    for (int i = 0; i < out.length; i++) {
                        float v = out[i];
                        if (v > 1f) v = 1f;
                        if (v < -1f) v = -1f;
                        shorts[i] = (short) Math.round(v * 32767f);
                    }
                    final short[] result = shorts;
                    final File file = new File(getCacheDir(), "preview.wav");
                    try {
                        Wav.write(file, result, 48000);
                    } catch (Throwable ignored) {
                    }
                    ui.post(new Runnable() {
                        public void run() {
                            preview = result;
                            previewSr = 48000;
                            converting = false;
                            modelBtn.setEnabled(true);
                            modelBar.setProgress(1000);
                            modelStatus.setText("خلص التحويل — اسمع النتيجة");
                            refreshModelCard();
                            playBtn.setEnabled(true);
                            saveBtn.setEnabled(true);
                            statusLbl.setText("الصوت: " + (ModelStore.selectedFile(MainActivity.this) == null
                                    ? "موديل" : ModelStore.selectedFile(MainActivity.this).getName()));
                            play(file.getAbsolutePath(), true);
                        }
                    });
                } catch (final Throwable t) {
                    finishModel("التحويل فشل: " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()));
                } finally {
                    try {
                        eng.release();
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
    }

    private void finishModel(final String msg) {
        if (msg != null && msg.contains("موديل صوت")) {
            ModelStore.setSelected(this, "");
        }
        ui.post(new Runnable() {
            public void run() {
                converting = false;
                modelBtn.setEnabled(true);
                modelBar.setVisibility(View.GONE);
                modelStatus.setText(msg);
                refreshModelCard();
                toast(msg);
            }
        });
    }

    // ---------------- imported audio file ----------------

    private void pickAudio() {
        if (importing) return;
        if (isRecording()) {
            toast("فيه تسجيل شغال — وقّفه الأول");
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("audio/*");
            startActivityForResult(i, REQ_PICK);
        } catch (Throwable t) {
            toast("مفيش تطبيق لاختيار الملفات");
        }
    }

    private String nameOf(Uri uri) {
        String n = null;
        try {
            android.database.Cursor c = getContentResolver().query(uri, null, null, null, null);
            if (c != null) {
                try {
                    int idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                    if (c.moveToFirst() && idx >= 0) n = c.getString(idx);
                } finally {
                    c.close();
                }
            }
        } catch (Throwable ignored) {
        }
        if (n == null || n.length() == 0) {
            String p = uri.getLastPathSegment();
            n = (p == null || p.length() == 0) ? "ملف صوتي" : p;
        }
        return n;
    }

    private void importFile(final Uri uri) {
        importing = true;
        stopPlayer();
        panel.setVisibility(View.GONE);
        pcm = null;
        preview = null;
        lastSaved = null;
        importName = null;
        shareBtn.setEnabled(false);
        shareBtn.setTextColor(Ui.DIM);
        importBtn.setEnabled(false);
        timeLbl.setText("…");
        statusLbl.setText("بستورد الملف…");
        final String nm = nameOf(uri);
        ex.execute(new Runnable() {
            public void run() {
                try {
                    final AudioFile.Result r = AudioFile.load(MainActivity.this, uri, nm, MAX_IMPORT_SEC);
                    ui.post(new Runnable() {
                        public void run() {
                            onImported(r);
                        }
                    });
                } catch (final Throwable t) {
                    ui.post(new Runnable() {
                        public void run() {
                            importing = false;
                            importBtn.setEnabled(true);
                            timeLbl.setText("0:00");
                            String m = t.getMessage() == null ? "الاستيراد فشل" : t.getMessage();
                            statusLbl.setText("الاستيراد فشل: " + m);
                            toast("الاستيراد فشل: " + m);
                        }
                    });
                }
            }
        });
    }

    private void onImported(AudioFile.Result r) {
        importing = false;
        importBtn.setEnabled(true);
        if (r == null || r.pcm == null || r.pcm.length < Dsp.SR / 2) {
            timeLbl.setText("0:00");
            statusLbl.setText("الملف قصير أوي أو مش مقروء");
            return;
        }
        importName = r.name;
        pcm = r.pcm;
        preview = null;
        lastSaved = null;
        shareBtn.setEnabled(false);
        shareBtn.setTextColor(Ui.DIM);
        panel.setVisibility(View.VISIBLE);
        panelSrc.setText("المصدر: " + r.name + "  •  " + fmt(r.seconds)
                + (r.truncated ? "  •  خدت أول " + fmt(MAX_IMPORT_SEC) + " بس" : ""));
        wave.setData(pcm);
        wave.setProgress(0f);
        timeLbl.setText(fmt(r.seconds));
        statusLbl.setText(r.truncated
                ? "الملف أطول من " + fmt(MAX_IMPORT_SEC) + " — خدت الأول بس"
                : "الملف جاهز — اختار صوت من اللي تحت");
        buzz(15);
        selectPreset(Prefs.effect(this));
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
}
