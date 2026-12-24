package org.denialemu.mobile;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Settings: appearance, virtual machine, Termux link, updates, about. */
public class SettingsActivity extends Activity {
    private static final int[] SWATCHES = {0x00B4FF, 0x00E5FF, 0x7C4DFF, 0x00E676, 0xFF2D95, 0xFF9100, 0xFFEA00};
    private static final int[][] RESOLUTIONS = {{540, 1080}, {720, 1440}, {1080, 2160}};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Prefs prefs;
    private Palette P;
    private LinearLayout col;
    private EditText hexField;
    private EditText kernelField;
    private EditText argsField;
    private final Runnable applyTheme = this::recreate;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        prefs = Ui.prefs;
        P = Ui.P;
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        TermuxResultReceiver.setListener((exit, out, err, msg) -> {
            if (out != null && out.contains("termux-link-ok")) {
                prefs.setLinkOk(true);
                Ui.toast(this, S.t("Connected to Termux \u2714", "Terhubung ke Termux \u2714"));
            } else {
                Ui.toast(this, S.t("Termux did not answer correctly.", "Termux tidak menjawab dengan benar."));
            }
        });
    }

    @Override
    protected void onPause() {
        TermuxResultReceiver.setListener(null);
        saveFields();
        super.onPause();
    }

    private void saveFields() {
        if (kernelField != null) prefs.setKernelPath(kernelField.getText().toString());
        if (argsField != null) prefs.setKernelArgs(argsField.getText().toString());
    }

    // ----------------------------------------------------------------- layout
    private void build() {
        ScrollView sv = new ScrollView(this);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        col.setPadding(pad, Ui.dp(this, 14), pad, Ui.dp(this, 32));
        sv.addView(col, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout back = Ui.iconButton(this, Widgets.IconView.BACK, P.surfaceHigh, P.text, 48);
        back.setOnClickListener(v -> finish());
        bar.addView(back);
        bar.addView(Ui.text(this, S.t("Settings", "Pengaturan"), 26f, P.text, 3),
                Ui.lp(this, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 14, 0, 0, 0));
        col.addView(bar, Ui.match(this, 0));

        appearance();
        virtualMachine();
        termux();
        updates();
        about();
        setContentView(sv);
    }

    private LinearLayout section(String title, int icon) {
        LinearLayout c = Ui.card(this, P.surface, 32, 18);
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout b = Ui.iconButton(this, icon, P.container, P.onContainer, 38);
        b.setClickable(false);
        h.addView(b);
        h.addView(Ui.text(this, title, 18f, P.text, 3),
                Ui.lp(this, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 12, 0, 0, 0));
        c.addView(h);
        col.addView(c, Ui.match(this, 16));
        return c;
    }

    private TextView label(LinearLayout parent, String text, float topDp) {
        TextView t = Ui.text(this, text, 13.5f, P.textDim, 1);
        parent.addView(t, Ui.match(this, topDp));
        return t;
    }

    private LinearLayout switchRow(LinearLayout parent, String title, String sub, boolean on,
                                   Widgets.ToggleView.Listener l) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Ui.text(this, title, 15f, P.text, 1));
        if (sub != null) tx.addView(Ui.text(this, sub, 12.5f, P.textDim, 0), Ui.match(this, 2));
        row.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Widgets.ToggleView tg = new Widgets.ToggleView(this, P, on);
        tg.setListener(on2 -> {
            Ui.haptic(tg);
            l.changed(on2);
        });
        row.addView(tg, new LinearLayout.LayoutParams(Ui.dp(this, 54), Ui.dp(this, 32)));
        parent.addView(row, Ui.match(this, 14));
        return row;
    }

    private interface OnSelect {
        void select(int index);
    }

    private LinearLayout segmented(String[] labels, int selected, final OnSelect cb) {
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackground(Ui.shape(this, P.surfaceHigh, 28));
        int p = Ui.dp(this, 4);
        row.setPadding(p, p, p, p);
        final TextView[] items = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = Ui.text(this, labels[i], 13.5f, i == selected ? P.onPrimary : P.textDim, 2);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(Ui.dp(this, 44));
            t.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
            if (i == selected) t.setBackground(Ui.shape(this, P.primary, 24));
            t.setOnClickListener(v -> {
                Ui.haptic(v);
                cb.select(idx);
            });
            items[i] = t;
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return row;
    }

    private EditText field(String hint, String value, boolean mono) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        e.setTextSize(14f);
        e.setTextColor(P.text);
        e.setHintTextColor(P.textDim);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        if (mono) e.setTypeface(Typeface.MONOSPACE);
        e.setBackground(Ui.outlined(this, P.surfaceHigh, P.outline, 1.5f, 18));
        int p = Ui.dp(this, 14);
        e.setPadding(p, p, p, p);
        return e;
    }

    // ----------------------------------------------------------------- sections
    private void appearance() {
        LinearLayout c = section(S.t("Appearance", "Tampilan"), Widgets.IconView.PALETTE);

        label(c, S.t("Theme", "Tema"), 16);
        String m = prefs.themeMode();
        int sel = "light".equals(m) ? 1 : "system".equals(m) ? 2 : 0;
        c.addView(segmented(new String[] {S.t("Dark", "Gelap"), S.t("Light", "Terang"), S.t("System", "Sistem")}, sel,
                i -> {
                    prefs.setThemeMode(i == 1 ? "light" : i == 2 ? "system" : "dark");
                    recreate();
                }), Ui.match(this, 8));

        switchRow(c, S.t("Pure black (AMOLED)", "Hitam pekat (AMOLED)"),
                S.t("Dark theme uses true black.", "Tema gelap memakai hitam sebenarnya."), prefs.amoled(), on -> {
                    prefs.setAmoled(on);
                    ui.removeCallbacks(applyTheme);
                    ui.postDelayed(applyTheme, 250);
                });

        label(c, S.t("Accent colour", "Warna aksen"), 18);
        LinearLayout sw = new LinearLayout(this);
        sw.setOrientation(LinearLayout.HORIZONTAL);
        for (final int color : SWATCHES) {
            final boolean on = (prefs.seed() & 0xFFFFFF) == color;
            FrameLayout dot = new FrameLayout(this);
            int s = Ui.dp(this, 38);
            if (on) {
                dot.setBackground(Ui.outlined(this, 0xFF000000 | color, P.text, 3f, 19));
            } else {
                dot.setBackground(Ui.shape(this, 0xFF000000 | color, 19));
            }
            dot.setOnClickListener(v -> {
                Ui.haptic(v);
                prefs.setSeed(color);
                recreate();
            });
            Ui.press(dot);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
            lp.setMargins(0, 0, Ui.dp(this, 10), 0);
            sw.addView(dot, lp);
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(sw);
        c.addView(hs, Ui.match(this, 10));

        label(c, S.t("Custom colour (hue)", "Warna kustom (rona)"), 16);
        Widgets.SliderView hue = new Widgets.SliderView(this, P);
        hue.setRange(0, 359, 1);
        hue.setRainbow(true);
        hue.setValue(Math.round(Palette.rgbToHsl(prefs.seed())[0]));
        hue.setListener((v, user) -> {
            if (!user) return;
            prefs.setSeed(Palette.hslToRgb(v, 1f, 0.55f) & 0xFFFFFF);
            ui.removeCallbacks(applyTheme);
            ui.postDelayed(applyTheme, 450);
        });
        c.addView(hue, Ui.lp(this, ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 44), 0, 4, 0, 0));

        label(c, S.t("Or type a hex code", "Atau ketik kode hex"), 12);
        LinearLayout hexRow = new LinearLayout(this);
        hexRow.setOrientation(LinearLayout.HORIZONTAL);
        hexRow.setGravity(Gravity.CENTER_VERTICAL);
        hexField = field("#00B4FF", String.format("#%06X", prefs.seed() & 0xFFFFFF), true);
        hexRow.addView(hexField, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView apply = Ui.pill(this, S.t("Apply", "Terapkan"), 1);
        apply.setOnClickListener(v -> {
            String s = hexField.getText().toString().trim().replace("#", "");
            try {
                if (s.length() != 6) throw new NumberFormatException();
                prefs.setSeed(Integer.parseInt(s, 16));
                recreate();
            } catch (NumberFormatException e) {
                Ui.toast(this, S.t("Use 6 hex digits, e.g. 00B4FF", "Pakai 6 digit hex, contoh 00B4FF"));
            }
        });
        hexRow.addView(apply, Ui.lp(this, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                10, 0, 0, 0));
        c.addView(hexRow, Ui.match(this, 8));

        label(c, S.t("Language", "Bahasa"), 18);
        String lg = prefs.lang();
        int ls = "id".equals(lg) ? 1 : "en".equals(lg) ? 2 : 0;
        c.addView(segmented(new String[] {S.t("Auto", "Otomatis"), "Indonesia", "English"}, ls, i -> {
            prefs.setLang(i == 1 ? "id" : i == 2 ? "en" : "auto");
            recreate();
        }), Ui.match(this, 8));

        switchRow(c, S.t("Animations", "Animasi"), null, prefs.animations(), on -> {
            prefs.setAnimations(on);
            recreate();
        });
        switchRow(c, S.t("Haptic feedback", "Getaran sentuh"), null, prefs.haptics(), prefs::setHaptics);
    }

    private void virtualMachine() {
        LinearLayout c = section(S.t("Virtual machine", "Mesin virtual"), Widgets.IconView.CPU);
        TextView note = Ui.text(this, S.t("Applies the next time the emulator starts.",
                "Berlaku saat emulator dijalankan berikutnya."), 12.5f, P.textDim, 0);
        c.addView(note, Ui.match(this, 8));

        final TextView cpuLabel = label(c, "", 16);
        Widgets.SliderView cpu = new Widgets.SliderView(this, P);
        cpu.setRange(1, 8, 1);
        cpu.setValue(prefs.cpus());
        cpuLabel.setText(S.t("CPU cores: ", "Inti CPU: ") + prefs.cpus());
        cpu.setListener((v, user) -> {
            prefs.setCpus(v);
            cpuLabel.setText(S.t("CPU cores: ", "Inti CPU: ") + v);
        });
        c.addView(cpu, Ui.lp(this, ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 44), 0, 2, 0, 0));

        final TextView ramLabel = label(c, "", 10);
        Widgets.SliderView ram = new Widgets.SliderView(this, P);
        ram.setRange(1024, 6144, 512);
        ram.setValue(prefs.ramMb());
        ramLabel.setText("RAM: " + String.format("%.1f GB", prefs.ramMb() / 1024f));
        ram.setListener((v, user) -> {
            prefs.setRamMb(v);
            ramLabel.setText("RAM: " + String.format("%.1f GB", v / 1024f));
        });
        c.addView(ram, Ui.lp(this, ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 44), 0, 2, 0, 0));

        label(c, S.t("Screen resolution (lower = faster)", "Resolusi layar (lebih kecil = lebih cepat)"), 14);
        int rs = 0;
        for (int i = 0; i < RESOLUTIONS.length; i++) if (RESOLUTIONS[i][0] == prefs.resX()) rs = i;
        c.addView(segmented(new String[] {"540\u00D71080", "720\u00D71440", "1080\u00D72160"}, rs, i -> {
            prefs.setResolution(RESOLUTIONS[i][0], RESOLUTIONS[i][1]);
            recreate();
        }), Ui.match(this, 8));

        label(c, S.t("Custom kernel path in Termux (optional)", "Path kernel kustom di Termux (opsional)"), 18);
        kernelField = field("~/storage/downloads/Image", prefs.kernelPath(), true);
        c.addView(kernelField, Ui.match(this, 8));
        label(c, S.t("Extra kernel arguments (advanced)", "Argumen kernel tambahan (lanjutan)"), 14);
        argsField = field("root=/dev/vda rw \u2026", prefs.kernelArgs(), true);
        c.addView(argsField, Ui.match(this, 8));

        TextView reset = Ui.pill(this, S.t("Reset VM settings", "Reset pengaturan VM"), 3);
        reset.setOnClickListener(v -> {
            prefs.resetVm();
            recreate();
        });
        c.addView(reset, Ui.match(this, 16));
    }

    private void termux() {
        LinearLayout c = section("Termux", Widgets.IconView.TERMINAL);
        boolean ok = prefs.linkOk();
        TextView st = Ui.text(this, ok ? S.t("Connected \u2714", "Terhubung \u2714")
                : S.t("Not connected yet", "Belum terhubung"), 14f, ok ? P.ok : P.warn, 2);
        c.addView(st, Ui.match(this, 10));
        TextView copy = Ui.pill(this, S.t("Copy connect command", "Salin perintah koneksi"), 1);
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("termux", TermuxBridge.ENABLE_EXTERNAL_APPS_CMD));
            Ui.toast(this, S.t("Copied. Paste it in Termux and press Enter.", "Tersalin. Tempel di Termux lalu tekan Enter."));
        });
        c.addView(copy, Ui.match(this, 12));
        TextView open = Ui.pill(this, S.t("Open Termux", "Buka Termux"), 2);
        open.setOnClickListener(v -> {
            Intent i = getPackageManager().getLaunchIntentForPackage(TermuxBridge.PACKAGE);
            if (i != null) startActivity(i);
            else Ui.toast(this, S.t("Termux is not installed.", "Termux belum terpasang."));
        });
        c.addView(open, Ui.match(this, 10));
        TextView test = Ui.pill(this, S.t("Test connection", "Tes koneksi"), 2);
        test.setOnClickListener(v -> {
            if (!TermuxBridge.isInstalled(this)) {
                Ui.toast(this, S.t("Termux is not installed.", "Termux belum terpasang."));
            } else if (!TermuxBridge.hasPermission(this)) {
                requestPermissions(new String[] {TermuxBridge.PERMISSION}, 1);
            } else {
                String err = TermuxBridge.runForResult(this, TermuxBridge.loadScript(this), "", "ping");
                if (err != null) Ui.toast(this, err);
                else Ui.toast(this, S.t("Waiting for Termux\u2026", "Menunggu Termux\u2026"));
            }
        });
        c.addView(test, Ui.match(this, 10));
    }

    private void updates() {
        LinearLayout c = section(S.t("Updates", "Pembaruan"), Widgets.IconView.UPDATE);
        c.addView(Ui.text(this, S.t("Installed version: ", "Versi terpasang: ") + Updater.currentVersion(this),
                14f, P.textDim, 1), Ui.match(this, 10));
        switchRow(c, S.t("Check on launch", "Cek saat dibuka"),
                S.t("Shows a pop-up when a newer version exists.", "Menampilkan pop-up jika ada versi lebih baru."),
                prefs.autoUpdate(), prefs::setAutoUpdate);
        TextView now = Ui.pill(this, S.t("Check now", "Cek sekarang"), 1);
        now.setOnClickListener(v -> {
            prefs.setIgnoredVersion("");
            Ui.toast(this, S.t("Open the home screen to see the result.", "Buka layar utama untuk melihat hasilnya."));
            finish();
        });
        c.addView(now, Ui.match(this, 14));
    }

    private void about() {
        LinearLayout c = section(S.t("About", "Tentang"), Widgets.IconView.INFO);
        c.addView(Ui.text(this, S.t("Unofficial emulator for the Denial Mobile image. Not affiliated with the Denial project.",
                "Emulator tidak resmi untuk image Denial Mobile. Tidak berafiliasi dengan proyek Denial."),
                13.5f, P.textDim, 0), Ui.match(this, 10));
        c.addView(Ui.text(this, "Built with help from Claude (Anthropic).", 13.5f, P.textDim, 0), Ui.match(this, 8));
        TextView gh = Ui.pill(this, "GitHub", 4);
        gh.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://github.com/" + Updater.REPO)));
            } catch (Exception e) {
                Ui.toast(this, "github.com/" + Updater.REPO);
            }
        });
        c.addView(gh, Ui.match(this, 6));
    }
}
