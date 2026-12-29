package com.elhelw.voicechanger;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class SettingsActivity extends Activity {

    private static final int REQ_TREE = 11;

    private LinearLayout root;
    private TextView overlayState;
    private TextView segMic;
    private TextView segInt;
    private TextView destValue;
    private TextView effectValue;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.BG = Prefs.amoled(this) ? 0xFF000000 : 0xFF08070B;
        setContentView(build());
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        if (Prefs.overlay(this) && Settings.canDrawOverlays(this) && !OverlayService.active) {
            startService(new Intent(this, OverlayService.class));
        }
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private View build() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(20), dp(24), dp(20), dp(30));
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));

        TextView back = Ui.text(this, "رجوع", 13, Ui.TEXT, true);
        back.setGravity(Gravity.CENTER);
        back.setBackground(Ui.outline(Ui.SURFACE2, dp(14), dp(1), Ui.BORDER));
        back.setPadding(dp(16), dp(10), dp(16), dp(10));
        Ui.ripple(back);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(back);

        TextView title = Ui.text(this, "الإعدادات", 22, Ui.TEXT, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2);
        tlp.weight = 1f;
        tlp.rightMargin = dp(12);
        head.addView(title, tlp);

        // ---- recording
        section("التسجيل");
        LinearLayout rec = card();
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(Ui.fill(Ui.SURFACE2, dp(16)));
        seg.setPadding(dp(4), dp(4), dp(4), dp(4));
        final TextView mic = Ui.text(this, "المايك", 14, Ui.DIM, true);
        final TextView internal = Ui.text(this, "صوت الجهاز", 14, Ui.DIM, true);
        segMic = mic;
        segInt = internal;
        for (TextView t : new TextView[]{mic, internal}) {
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(10), 0, dp(10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2);
            lp.weight = 1f;
            seg.addView(t, lp);
        }
        rec.addView(seg, new LinearLayout.LayoutParams(-1, -2));
        View.OnClickListener srcClick = new View.OnClickListener() {
            public void onClick(View v) {
                boolean m = v == mic;
                Prefs.setSource(SettingsActivity.this, m ? Prefs.SRC_MIC : Prefs.SRC_INTERNAL);
                refresh();
            }
        };
        mic.setOnClickListener(srcClick);
        internal.setOnClickListener(srcClick);
        root.addView(rec);

        addRow("الصوت الافتراضي", "الصوت اللي يتختار أول ما تسجل", effectValue = Ui.text(this, "", 13, Ui.LIME, true),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        chooseEffect();
                    }
                });

        LinearLayout strengthCard = card();
        LinearLayout sh = new LinearLayout(this);
        sh.setOrientation(LinearLayout.HORIZONTAL);
        sh.setGravity(Gravity.CENTER_VERTICAL);
        strengthCard.addView(sh, new LinearLayout.LayoutParams(-1, -2));
        TextView shl = Ui.text(this, "شدة التغيير الافتراضية", 15, Ui.TEXT, true);
        LinearLayout.LayoutParams shw = new LinearLayout.LayoutParams(0, -2);
        shw.weight = 1f;
        sh.addView(shl, shw);
        final TextView shv = Ui.text(this, "", 13, Ui.LIME, true);
        sh.addView(shv);
        final SeekBar sb = new SeekBar(this);
        sb.setMax(10);
        sb.setSplitTrack(false);
        GradientDrawable tb = Ui.fill(Ui.SURFACE2, dp(4));
        GradientDrawable tf = Ui.fill(Ui.LIME, dp(4));
        android.graphics.drawable.ClipDrawable clip = new android.graphics.drawable.ClipDrawable(tf,
                Gravity.LEFT, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{tb, clip});
        layers.setLayerInset(1, dp(1), dp(1), dp(1), dp(1));
        sb.setProgressDrawable(layers);
        GradientDrawable thumb = Ui.fill(Ui.LIME, dp(9));
        thumb.setSize(dp(18), dp(18));
        sb.setThumb(thumb);
        sb.setThumbOffset(dp(4));
        sb.setPadding(dp(2), dp(10), dp(2), dp(10));
        sb.setProgress(Prefs.strength(this));
        shv.setText("٪" + (Prefs.strength(this) * 10));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                shv.setText("٪" + (p * 10));
            }

            public void onStartTrackingTouch(SeekBar s) {
            }

            public void onStopTrackingTouch(SeekBar s) {
                Prefs.setStrength(SettingsActivity.this, s.getProgress());
            }
        });
        strengthCard.addView(sb, new LinearLayout.LayoutParams(-1, -2));
        root.addView(strengthCard);

        addRow("اهتزاز", "اهتزاز خفيف مع بداية ونهاية التسجيل", switchFor(Prefs.vibrate(this),
                new Toggle() {
                    public void onToggle(boolean on) {
                        Prefs.setVibrate(SettingsActivity.this, on);
                    }
                }), null);

        // ---- saving
        section("الحفظ");
        addRow("مكان الحفظ", "المجلد اللي بتتحفظ فيه التسجيلات",
                destValue = Ui.text(this, "", 13, Ui.LIME, true), new View.OnClickListener() {
                    public void onClick(View v) {
                        chooseDest();
                    }
                });
        addRow("مشاركة تلقائية", "يفتح شيت المشاركة بعد كل حفظ",
                switchFor(Prefs.autoShare(this), new Toggle() {
                    public void onToggle(boolean on) {
                        Prefs.setAutoShare(SettingsActivity.this, on);
                    }
                }), null);

        // ---- overlay
        section("النافذة العائمة");
        addRow("تشغيل النافذة العائمة", "زرار عايم فوق أي تطبيق تسجل منه بسرعة",
                switchFor(Prefs.overlay(this), new Toggle() {
                    public void onToggle(boolean on) {
                        setOverlay(on);
                    }
                }), null);
        addRow("صلاحية الظهور فوق التطبيقات", "مطلوبة عشان النافذة تظهر",
                overlayState = Ui.text(this, "", 13, Ui.LIME, true), new View.OnClickListener() {
                    public void onClick(View v) {
                        openOverlayPermission();
                    }
                });

        // ---- look
        section("الشكل");
        addRow("أسود خالص", "خلفية سوداء تمامًا (أوفر للبطارية)", switchFor(Prefs.amoled(this),
                new Toggle() {
                    public void onToggle(boolean on) {
                        Prefs.setAmoled(SettingsActivity.this, on);
                        Ui.BG = on ? 0xFF000000 : 0xFF08070B;
                        recreate();
                    }
                }), null);

        TextView about = Ui.text(this, "غيّر صوتك — نسخة 1.1\nكل المعالجة على الموبايل، من غير إنترنت.",
                12, Ui.FAINT, false);
        about.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
        alp.topMargin = dp(24);
        root.addView(about, alp);

        return sv;
    }

    private interface Toggle {
        void onToggle(boolean on);
    }

    private void section(String title) {
        TextView t = Ui.text(this, title, 12, Ui.FAINT, true);
        t.setLetterSpacing(0.12f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(22);
        lp.bottomMargin = dp(8);
        root.addView(t, lp);
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.outline(Ui.SURFACE, dp(18), dp(1), Ui.BORDER));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(8);
        c.setLayoutParams(lp);
        return c;
    }

    private void addRow(String title, String sub, View control, View.OnClickListener click) {
        LinearLayout c = card();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        c.addView(row, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2);
        tlp.weight = 1f;
        row.addView(texts, tlp);
        texts.addView(Ui.text(this, title, 15, Ui.TEXT, true));
        if (sub != null) {
            TextView s = Ui.text(this, sub, 12, Ui.FAINT, false);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
            slp.topMargin = dp(3);
            texts.addView(s, slp);
        }
        if (control != null) row.addView(control);
        if (click != null) {
            c.setOnClickListener(click);
            Ui.ripple(c);
        }
        root.addView(c);
    }

    private Switch switchFor(boolean on, final Toggle cb) {
        Switch s = new Switch(this);
        s.setChecked(on);
        try {
            s.setThumbTintList(ColorStateList.valueOf(Ui.LIME));
            s.setTrackTintList(ColorStateList.valueOf(0xFF3B3450));
        } catch (Throwable ignored) {
        }
        s.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                cb.onToggle(checked);
            }
        });
        return s;
    }

    private void refresh() {
        boolean mic = Prefs.source(this) == Prefs.SRC_MIC;
        TextView m = segMic;
        TextView i = segInt;
        if (m == null || i == null) return;
        m.setBackground(Ui.fill(mic ? Ui.LIME : 0x00000000, dp(13)));
        m.setTextColor(mic ? Ui.ON_LIME : Ui.DIM);
        i.setBackground(Ui.fill(!mic ? Ui.LIME : 0x00000000, dp(13)));
        i.setTextColor(!mic ? Ui.ON_LIME : Ui.DIM);

        if (destValue != null) destValue.setText(Prefs.destLabel(this));
        if (effectValue != null) effectValue.setText(MainActivity.NAMES[Prefs.effect(this)]);
        if (overlayState != null) {
            boolean ok = Settings.canDrawOverlays(this);
            overlayState.setText(ok ? "مسموح" : "مش مسموح — دوس");
            overlayState.setTextColor(ok ? Ui.LIME : Ui.RED);
        }
    }

    private void chooseEffect() {
        choose("الصوت الافتراضي", MainActivity.NAMES, Prefs.effect(this), new Pick() {
            public void onPick(int idx) {
                Prefs.setEffect(SettingsActivity.this, idx);
                refresh();
            }
        });
    }

    private void chooseDest() {
        final String[] names = {"Music/غيّر صوتك", "Downloads/غيّر صوتك", "مجلد مخصص…"};
        final int[] dests = {Prefs.DEST_MUSIC, Prefs.DEST_DOWNLOADS, Prefs.DEST_CUSTOM};
        int cur = 0;
        for (int i = 0; i < dests.length; i++) if (dests[i] == Prefs.dest(this)) cur = i;
        choose("مكان الحفظ", names, cur, new Pick() {
            public void onPick(int idx) {
                int d = dests[idx];
                if (d == Prefs.DEST_CUSTOM) {
                    Prefs.setDest(SettingsActivity.this, Prefs.DEST_CUSTOM);
                    pickFolder();
                } else {
                    Prefs.setDest(SettingsActivity.this, d);
                }
                refresh();
            }
        });
    }

    private interface Pick {
        void onPick(int idx);
    }

    private void choose(String title, String[] options, int current, final Pick cb) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.outline(Ui.SURFACE, dp(22), dp(1), Ui.BORDER));
        box.setPadding(dp(18), dp(18), dp(18), dp(18));
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.addView(Ui.text(this, title, 16, Ui.TEXT, true));
        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            TextView t = Ui.text(this, options[i], 14, i == current ? Ui.LIME : Ui.TEXT, i == current);
            t.setPadding(dp(12), dp(13), dp(12), dp(13));
            t.setBackground(Ui.fill(i == current ? Ui.LIME_SOFT : Ui.SURFACE2, dp(13)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(8);
            t.setLayoutParams(lp);
            Ui.ripple(t);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    d.dismiss();
                    cb.onPick(idx);
                }
            });
            box.addView(t);
        }
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            w.setLayout(dp(300), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    private void pickFolder() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(i, REQ_TREE);
        } catch (Throwable t) {
            toast("مفيش تطبيق لاختيار مجلد");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_TREE) return;
        if (res != RESULT_OK || data == null || data.getData() == null) {
            Prefs.setDest(this, Prefs.DEST_MUSIC);
            refresh();
            return;
        }
        Uri tree = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Throwable ignored) {
        }
        Prefs.setTree(this, tree.toString());
        String name = tree.getLastPathSegment();
        if (name != null) {
            int c = name.indexOf(':');
            if (c >= 0 && c + 1 < name.length()) name = name.substring(c + 1);
        }
        Prefs.setTreeName(this, name == null ? "مجلد مخصص" : name);
        Prefs.setDest(this, Prefs.DEST_CUSTOM);
        refresh();
    }

    private void setOverlay(boolean on) {
        Prefs.setOverlay(this, on);
        if (on) {
            if (!Settings.canDrawOverlays(this)) {
                toast("اسمح بالظهور فوق التطبيقات الأول");
                openOverlayPermission();
                return;
            }
            startService(new Intent(this, OverlayService.class));
            toast("النافذة العائمة اتشغلت");
        } else {
            stopService(new Intent(this, OverlayService.class));
        }
        refresh();
    }

    private void openOverlayPermission() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
        } catch (Throwable t) {
            toast("افتح إعدادات الجهاز واسمح بالظهور فوق التطبيقات");
        }
    }
}
