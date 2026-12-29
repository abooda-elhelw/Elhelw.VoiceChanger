package com.elhelw.voicechanger;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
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
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Base assets download and model import/selection. */
public class ModelsActivity extends Activity {

    private static final int REQ_PICK = 31;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService ex = Executors.newSingleThreadExecutor();

    private TextView basicsStatus;
    private TextView basicsBtn;
    private ProgressBar basicsBar;
    private TextView basicsProgress;
    private LinearLayout listBox;
    private boolean busy;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.BG = Prefs.amoled(this) ? 0xFF000000 : 0xFF08070B;
        setContentView(build());
        refresh();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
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

        TextView title = Ui.text(this, "الموديلات", 22, Ui.TEXT, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2);
        tlp.weight = 1f;
        tlp.rightMargin = dp(12);
        head.addView(title, tlp);

        TextView sub = Ui.text(this, "التحويل بيشتغل على الموبايل من غير إنترنت. الأساسيات بتتنزّل مرة واحدة بس.",
                13, Ui.DIM, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = dp(12);
        root.addView(sub, slp);

        LinearLayout basics = card();
        basics.addView(Ui.text(this, "الأساسيات", 15, Ui.TEXT, true));
        basicsStatus = Ui.text(this, "", 12, Ui.DIM, false);
        LinearLayout.LayoutParams bslp = new LinearLayout.LayoutParams(-1, -2);
        bslp.topMargin = dp(6);
        basics.addView(basicsStatus, bslp);

        basicsBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        basicsBar.setMax(1000);
        android.graphics.drawable.GradientDrawable tb = Ui.fill(Ui.SURFACE2, dp(4));
        android.graphics.drawable.GradientDrawable tf = Ui.fill(Ui.LIME, dp(4));
        android.graphics.drawable.ClipDrawable clip = new android.graphics.drawable.ClipDrawable(tf,
                Gravity.LEFT, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{tb, clip});
        layers.setLayerInset(1, dp(1), dp(1), dp(1), dp(1));
        basicsBar.setProgressDrawable(layers);
        LinearLayout.LayoutParams bblp = new LinearLayout.LayoutParams(-1, dp(8));
        bblp.topMargin = dp(10);
        basics.addView(basicsBar, bblp);

        basicsProgress = Ui.text(this, "", 11, Ui.FAINT, false);
        LinearLayout.LayoutParams bplp = new LinearLayout.LayoutParams(-1, -2);
        bplp.topMargin = dp(6);
        basics.addView(basicsProgress, bplp);

        basicsBtn = pill("نزّل الأساسيات (٢٢١ ميجا)", Ui.LIME, Ui.ON_LIME, 0, 0, 15);
        LinearLayout.LayoutParams btlp = new LinearLayout.LayoutParams(-1, dp(52));
        btlp.topMargin = dp(12);
        basicsBtn.setLayoutParams(btlp);
        basicsBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startDownload();
            }
        });
        basics.addView(basicsBtn);
        root.addView(basics);

        LinearLayout models = card();
        models.addView(Ui.text(this, "موديلات الصوت", 15, Ui.TEXT, true));
        TextView msub = Ui.text(this, "ملف RVC بصيغة ONNX (زي <name>_stream_b50_qdq.onnx). دوس على الموديل تختاره.",
                12, Ui.FAINT, false);
        LinearLayout.LayoutParams mslp = new LinearLayout.LayoutParams(-1, -2);
        mslp.topMargin = dp(6);
        models.addView(msub, mslp);

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lblp = new LinearLayout.LayoutParams(-1, -2);
        lblp.topMargin = dp(10);
        models.addView(listBox, lblp);

        TextView importBtn = pill("استيراد موديل .onnx", Ui.SURFACE2, Ui.TEXT, dp(1), Ui.BORDER, 14);
        LinearLayout.LayoutParams iblp = new LinearLayout.LayoutParams(-1, dp(50));
        iblp.topMargin = dp(12);
        importBtn.setLayoutParams(iblp);
        importBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickModel();
            }
        });
        models.addView(importBtn);

        TextView pth = Ui.text(this, "ملفات .pth مش مدعومة هنا — حوّلها ONNX الأول (زي موديلات المستودع).",
                11, Ui.FAINT, false);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
        plp.topMargin = dp(10);
        models.addView(pth, plp);
        root.addView(models);

        TextView note = Ui.text(this, "الموديلات المستخدمة من MicMask (GPL-3.0) — التطبيق مفتوح المصدر.",
                11, Ui.FAINT, false);
        note.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, -2);
        nlp.topMargin = dp(20);
        root.addView(note, nlp);

        return sv;
    }

    private String mb(long bytes) {
        return String.format(Locale.US, "%.0f", bytes / (1024.0 * 1024.0)) + " ميجا";
    }

    private void refresh() {
        if (basicsStatus == null) return;
        boolean ready = ModelStore.basicsReady(this);
        basicsStatus.setText(ready
                ? "جاهزة — HuBERT وRMVPE محفوظين على الجهاز."
                : (ModelStore.basicsBytes(this) > 0
                ? "ناقصة — فيه ملفات مش مكتملة، نزّلها تاني."
                : "مش موجودة — لازم تنزّلهم مرة واحدة (٢٢١ ميجا)."));
        basicsStatus.setTextColor(ready ? Ui.LIME : Ui.DIM);
        basicsBtn.setVisibility(ready || busy ? View.GONE : View.VISIBLE);

        listBox.removeAllViews();
        List<File> models = ModelStore.models(this);
        String sel = ModelStore.selected(this);
        if (models.isEmpty()) {
            TextView empty = Ui.text(this, "مفيش موديلات لسه — استورد ملف .onnx.", 12, Ui.FAINT, false);
            empty.setPadding(0, dp(6), 0, dp(6));
            listBox.addView(empty);
        }
        for (final File f : models) {
            boolean on = f.getAbsolutePath().equals(sel);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.outline(on ? Ui.LIME_SOFT : Ui.SURFACE2, dp(13), dp(1),
                    on ? Ui.LIME : Ui.BORDER));
            row.setPadding(dp(12), dp(12), dp(12), dp(12));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.topMargin = dp(8);
            row.setLayoutParams(rlp);

            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2);
            tlp.weight = 1f;
            row.addView(texts, tlp);
            texts.addView(Ui.text(this, f.getName(), 13, on ? Ui.LIME : Ui.TEXT, on));
            TextView sz = Ui.text(this, mb(f.length()), 11, Ui.FAINT, false);
            LinearLayout.LayoutParams szlp = new LinearLayout.LayoutParams(-1, -2);
            szlp.topMargin = dp(2);
            texts.addView(sz, szlp);

            TextView del = Ui.text(this, "حذف", 12, Ui.RED, true);
            del.setPadding(dp(10), dp(6), dp(10), dp(6));
            del.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (f.getAbsolutePath().equals(ModelStore.selected(ModelsActivity.this))) {
                        ModelStore.setSelected(ModelsActivity.this, "");
                    }
                    f.delete();
                    refresh();
                }
            });
            row.addView(del);

            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    ModelStore.setSelected(ModelsActivity.this, f.getAbsolutePath());
                    refresh();
                    toast("اختارت: " + f.getName());
                }
            });
            Ui.ripple(row);
            listBox.addView(row);
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void startDownload() {
        if (busy) return;
        busy = true;
        basicsBar.setVisibility(View.VISIBLE);
        basicsBar.setProgress(0);
        basicsBtn.setVisibility(View.GONE);
        basicsProgress.setText("ببدأ التنزيل…");
        ex.execute(new Runnable() {
            public void run() {
                String err = ModelStore.downloadBasics(ModelsActivity.this, new ModelStore.Dl() {
                    public void onProgress(final String stage, final long done, final long total) {
                        ui.post(new Runnable() {
                            public void run() {
                                int p = (int) (1000L * done / Math.max(1, total));
                                basicsBar.setProgress(p);
                                basicsProgress.setText(stage + " — " + mb(done) + " من " + mb(total));
                            }
                        });
                    }
                });
                final String e = err;
                ui.post(new Runnable() {
                    public void run() {
                        busy = false;
                        basicsBar.setVisibility(View.GONE);
                        if (e == null) {
                            basicsProgress.setText("خلص التنزيل ✓");
                            toast("الأساسيات جاهزة");
                        } else {
                            basicsProgress.setText(e);
                            toast(e);
                        }
                        refresh();
                    }
                });
            }
        });
    }

    private void pickModel() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_PICK);
        } catch (Throwable t) {
            toast("مفيش تطبيق لاختيار الملفات");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK) return;
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        String name = null;
        try {
            android.database.Cursor cur = getContentResolver().query(uri, null, null, null, null);
            if (cur != null) {
                try {
                    if (cur.moveToFirst()) {
                        int idx = cur.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                        if (idx >= 0) name = cur.getString(idx);
                    }
                } finally {
                    cur.close();
                }
            }
        } catch (Throwable ignored) {
        }
        final String nm = name;
        toast("بستورد…");
        ex.execute(new Runnable() {
            public void run() {
                try {
                    final File f = ModelStore.importModel(ModelsActivity.this, uri, nm);
                    ModelStore.setSelected(ModelsActivity.this, f.getAbsolutePath());
                    ui.post(new Runnable() {
                        public void run() {
                            toast("اتضاف: " + f.getName());
                            refresh();
                        }
                    });
                } catch (final Throwable t) {
                    ui.post(new Runnable() {
                        public void run() {
                            toast("الاستيراد فشل: " + t.getMessage());
                        }
                    });
                }
            }
        });
    }
}
