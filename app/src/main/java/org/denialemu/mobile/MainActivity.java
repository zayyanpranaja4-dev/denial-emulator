package org.denialemu.mobile;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;

/** Home screen: hero status card, setup checklist, quick actions. */
public class MainActivity extends Activity {
    private static final int NEXT_GET_TERMUX = 0, NEXT_ALLOW = 1, NEXT_LINK = 2, NEXT_PREPARE = 3,
            NEXT_START = 4, NEXT_OPEN = 5;
    private static final int PENDING_NONE = 0, PENDING_LINK = 1, PENDING_DOCTOR = 2, PENDING_DOCTOR_SHOW = 3;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Prefs prefs;
    private Palette P;
    private String sig;

    private Widgets.EmblemView emblem;
    private TextView heroTitle;
    private TextView heroSub;
    private TextView heroBtn;
    private TextView heroStop;
    private Widgets.WavyProgressView heroWave;
    private LinearLayout stepsBox;
    private TextView footer;

    private boolean installed;
    private boolean perm;
    private boolean running;
    private boolean busy;
    private String busyText = "";
    private int pending = PENDING_NONE;
    private long lastDoctor;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        prefs = Ui.prefs;
        P = Ui.P;
        sig = Ui.signature(this, prefs);
        buildUi();
        if (prefs.autoUpdate()) checkUpdates(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!sig.equals(Ui.signature(this, prefs))) {
            recreate();
            return;
        }
        TermuxResultReceiver.setListener(this::onTermuxResult);
        footer.setText("Denial Emulator " + Updater.currentVersion(this) + "  \u2022  "
                + S.t("Unofficial", "Tidak resmi"));
        refreshState();
        if (prefs.awaitLink()) testLink();
        if (prefs.autoOpen()) openWhenRunning();
    }

    @Override
    protected void onPause() {
        TermuxResultReceiver.setListener(null);
        super.onPause();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refreshState();
    }

    // ------------------------------------------------------------------ UI
    private void buildUi() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        col.setPadding(pad, Ui.dp(this, 14), pad, Ui.dp(this, 28));
        sv.addView(col, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // top bar
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.text(this, "Denial", 32f, P.text, 3));
        titles.addView(Ui.text(this, S.t("Mobile emulator", "Emulator Mobile"), 14f, P.primary, 1),
                Ui.match(this, 2));
        bar.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        FrameLayout gear = Ui.iconButton(this, Widgets.IconView.GEAR, P.surfaceHigh, P.text, 48);
        gear.setOnClickListener(v -> {
            Ui.haptic(v);
            startActivity(new Intent(this, SettingsActivity.class));
        });
        bar.addView(gear);
        col.addView(bar, Ui.match(this, 0));

        // hero card
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable hg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {Palette.mix(P.container, P.surface, 0.35f), P.surface});
        hg.setCornerRadius(Ui.dp(this, 40));
        hg.setStroke(Ui.dp(this, 1), Palette.withAlpha(P.primary, 70));
        hero.setBackground(hg);
        int hp = Ui.dp(this, 22);
        hero.setPadding(hp, Ui.dp(this, 20), hp, hp);
        emblem = new Widgets.EmblemView(this, Ui.logo(this), P.primary);
        emblem.setAnimate(prefs.animations());
        hero.addView(emblem, new LinearLayout.LayoutParams(Ui.dp(this, 168), Ui.dp(this, 168)));
        heroTitle = Ui.text(this, "", 24f, P.text, 3);
        heroTitle.setGravity(Gravity.CENTER);
        hero.addView(heroTitle, Ui.match(this, 4));
        heroSub = Ui.text(this, "", 14.5f, P.textDim, 0);
        heroSub.setGravity(Gravity.CENTER);
        heroSub.setLineSpacing(0f, 1.15f);
        hero.addView(heroSub, Ui.match(this, 8));
        heroWave = new Widgets.WavyProgressView(this, P.primary, P.surfaceHighest);
        heroWave.setAnimate(prefs.animations());
        hero.addView(heroWave, Ui.lp(this, ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 20), 4, 16, 4, 0));
        heroBtn = Ui.pill(this, "", 0);
        heroBtn.setTextSize(17f);
        heroBtn.setMinHeight(Ui.dp(this, 60));
        heroBtn.setOnClickListener(v -> {
            Ui.haptic(v);
            onPrimary();
        });
        hero.addView(heroBtn, Ui.match(this, 18));
        heroStop = Ui.pill(this, S.t("Stop emulator", "Hentikan emulator"), 3);
        heroStop.setOnClickListener(v -> stopVm());
        hero.addView(heroStop, Ui.match(this, 10));
        col.addView(hero, Ui.match(this, 18));

        // setup checklist
        LinearLayout setup = Ui.card(this, P.surface, 32, 18);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.text(this, S.t("Setup", "Persiapan"), 19f, P.text, 3),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        FrameLayout refresh = Ui.iconButton(this, Widgets.IconView.REFRESH, P.surfaceHigh, P.primary, 40);
        refresh.setOnClickListener(v -> {
            Ui.haptic(v);
            refreshState();
            refreshDoctor(true);
        });
        head.addView(refresh);
        setup.addView(head);
        stepsBox = new LinearLayout(this);
        stepsBox.setOrientation(LinearLayout.VERTICAL);
        setup.addView(stepsBox, Ui.match(this, 6));
        col.addView(setup, Ui.match(this, 16));

        // quick actions
        LinearLayout row1 = tiles(
                tile(Widgets.IconView.PLAY, S.t("Open screen", "Buka layar"), v -> openScreen()),
                tile(Widgets.IconView.INFO, S.t("Status", "Status"), v -> showStatus()));
        LinearLayout row2 = tiles(
                tile(Widgets.IconView.TERMINAL, S.t("Diagnostics", "Diagnostik"), v -> runInTermux("report", false)),
                tile(Widgets.IconView.REFRESH, S.t("Fresh install", "Mulai dari awal"), v -> confirmReset()));
        col.addView(row1, Ui.match(this, 16));
        col.addView(row2, Ui.match(this, 12));

        footer = Ui.text(this, "", 12.5f, P.textDim, 1);
        footer.setGravity(Gravity.CENTER);
        footer.setOnClickListener(v -> checkUpdates(true));
        col.addView(footer, Ui.match(this, 22));
        TextView upd = Ui.text(this, S.t("Check for updates", "Cek pembaruan"), 13f, P.primary, 2);
        upd.setGravity(Gravity.CENTER);
        upd.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        upd.setOnClickListener(v -> checkUpdates(true));
        col.addView(upd, Ui.match(this, 2));

        setContentView(sv);
    }

    private LinearLayout tiles(View a, View b) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.addView(a, Ui.lp(this, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 6, 0));
        ((LinearLayout.LayoutParams) a.getLayoutParams()).weight = 1f;
        r.addView(b, Ui.lp(this, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 6, 0, 0, 0));
        ((LinearLayout.LayoutParams) b.getLayoutParams()).weight = 1f;
        return r;
    }

    private View tile(int icon, String label, View.OnClickListener l) {
        LinearLayout t = Ui.card(this, P.surfaceHigh, 28, 16);
        FrameLayout bubble = Ui.iconButton(this, icon, P.container, P.onContainer, 44);
        bubble.setClickable(false);
        t.addView(bubble);
        t.addView(Ui.text(this, label, 15f, P.text, 1), Ui.match(this, 12));
        t.setBackground(Ui.ripple(this, Ui.shape(this, P.surfaceHigh, 28), 28));
        t.setClickable(true);
        Ui.press(t);
        t.setOnClickListener(v -> {
            Ui.haptic(v);
            l.onClick(v);
        });
        return t;
    }

    // ------------------------------------------------------------------ state
    private void refreshState() {
        installed = TermuxBridge.isInstalled(this);
        perm = installed && TermuxBridge.hasPermission(this);
        render();
        new Thread(() -> {
            final boolean r = portOpen(ScreenActivity.VNC_PORT);
            ui.post(() -> {
                running = r;
                render();
            });
        }).start();
        if (!prefs.linkOk() || System.currentTimeMillis() - prefs.doctorTime() > 120000L) refreshDoctor(false);
    }

    private int nextStep() {
        if (running) return NEXT_OPEN;
        if (!installed) return NEXT_GET_TERMUX;
        if (!perm) return NEXT_ALLOW;
        if (!prefs.linkOk()) return NEXT_LINK;
        if (!(prefs.doctorQemu() && prefs.doctorImage() && prefs.doctorKernel())) return NEXT_PREPARE;
        return NEXT_START;
    }

    private void render() {
        if (heroTitle == null) return;
        int next = nextStep();
        String title;
        String sub;
        String btn;
        switch (next) {
            case NEXT_OPEN:
                title = S.t("Emulator is running", "Emulator sedang berjalan");
                sub = S.t("Tap to open the screen. The first boot to the home screen can take a while.",
                        "Ketuk untuk membuka layar. Boot pertama sampai layar utama bisa cukup lama.");
                btn = S.t("Open screen", "Buka layar");
                break;
            case NEXT_START:
                title = S.t("Ready to boot", "Siap dijalankan");
                sub = S.t("Everything is installed. Booting runs in software, so give it a few minutes.",
                        "Semua sudah terpasang. Booting berjalan lewat software, jadi butuh beberapa menit.");
                btn = S.t("Start emulator", "Jalankan emulator");
                break;
            case NEXT_PREPARE:
                title = S.t("Almost there", "Hampir selesai");
                sub = S.t("Installs QEMU, downloads Denial Mobile (2.4 GB) and the VM kernel, then starts it.",
                        "Memasang QEMU, mengunduh Denial Mobile (2,4 GB) dan kernel VM, lalu menjalankannya.");
                btn = S.t("Install & start", "Pasang & jalankan");
                break;
            case NEXT_LINK:
                title = S.t("Connect Termux", "Hubungkan Termux");
                sub = S.t("Paste one line into Termux so this app is allowed to control it. We copy it for you.",
                        "Tempel satu baris di Termux agar aplikasi ini boleh mengendalikannya. Kami salinkan untuk Anda.");
                btn = S.t("Copy & open Termux", "Salin & buka Termux");
                break;
            case NEXT_ALLOW:
                title = S.t("Allow control", "Izinkan kontrol");
                sub = S.t("Android needs your OK before this app can send commands to Termux.",
                        "Android perlu persetujuan Anda agar aplikasi ini bisa mengirim perintah ke Termux.");
                btn = S.t("Allow", "Izinkan");
                break;
            default:
                title = S.t("Get Termux", "Pasang Termux");
                sub = S.t("The emulator runs inside Termux. Install it from F-Droid or GitHub (not the Play Store).",
                        "Emulator berjalan di dalam Termux. Pasang dari F-Droid atau GitHub (bukan Play Store).");
                btn = S.t("Open F-Droid page", "Buka halaman F-Droid");
                break;
        }
        if (busy) {
            title = busyText;
            sub = S.t("Keep this app open. You can switch to Termux to watch the details.",
                    "Biarkan aplikasi terbuka. Anda boleh membuka Termux untuk melihat detailnya.");
        }
        heroTitle.setText(title);
        heroSub.setText(sub);
        heroBtn.setText(btn);
        heroBtn.setAlpha(busy ? 0.45f : 1f);
        heroBtn.setEnabled(!busy);
        heroWave.setVisibility(busy ? View.VISIBLE : View.GONE);
        heroStop.setVisibility(running && !busy ? View.VISIBLE : View.GONE);
        renderSteps();
    }

    private void renderSteps() {
        stepsBox.removeAllViews();
        boolean known = prefs.doctorTime() > 0 && prefs.linkOk();
        step(installed, S.t("Termux installed", "Termux terpasang"), null,
                installed ? null : S.t("Get", "Pasang"), v -> openUrl("https://f-droid.org/packages/com.termux/"));
        step(perm, S.t("Permission to control Termux", "Izin mengendalikan Termux"), null,
                perm || !installed ? null : S.t("Allow", "Izinkan"),
                v -> requestPermissions(new String[] {TermuxBridge.PERMISSION}, 1));
        step(prefs.linkOk(), S.t("Termux connection", "Koneksi Termux"),
                prefs.linkOk() ? null : S.t("One pasted line is needed", "Perlu menempel satu baris"),
                prefs.linkOk() || !perm ? null : S.t("Copy", "Salin"), v -> startLinkFlow());
        step(prefs.doctorQemu(), S.t("QEMU and tools", "QEMU dan alat bantu"),
                known ? null : S.t("Status unknown yet", "Status belum diketahui"),
                prefs.doctorQemu() || !prefs.linkOk() ? null : S.t("Install", "Pasang"),
                v -> runInTermux("setup", false));
        step(prefs.doctorImage(), S.t("Denial Mobile image (2.4 GB)", "Image Denial Mobile (2,4 GB)"),
                known ? null : S.t("Status unknown yet", "Status belum diketahui"),
                prefs.doctorImage() || !prefs.linkOk() ? null : S.t("Download", "Unduh"),
                v -> runInTermux("fetch", false));
        step(prefs.doctorKernel(), S.t("VM kernel", "Kernel VM"),
                known ? null : S.t("Status unknown yet", "Status belum diketahui"),
                prefs.doctorKernel() || !prefs.linkOk() ? null : S.t("Get", "Ambil"),
                v -> runInTermux("kernel", false));
    }

    private void step(boolean done, String title, String sub, String action, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout mark = new FrameLayout(this);
        int s = Ui.dp(this, 30);
        if (done) {
            mark.setBackground(Ui.shape(this, Palette.withAlpha(P.ok, 45), 15));
            mark.addView(new Widgets.IconView(this, Widgets.IconView.CHECK, P.ok),
                    new FrameLayout.LayoutParams(s - Ui.dp(this, 8), s - Ui.dp(this, 8), Gravity.CENTER));
        } else {
            mark.setBackground(Ui.outlined(this, 0, P.outline, 2f, 15));
        }
        row.addView(mark, new LinearLayout.LayoutParams(s, s));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Ui.text(this, title, 15f, done ? P.text : P.text, 1));
        if (sub != null) tx.addView(Ui.text(this, sub, 12.5f, P.textDim, 0), Ui.match(this, 2));
        row.addView(tx, Ui.lp(this, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 14, 0, 8, 0));
        ((LinearLayout.LayoutParams) tx.getLayoutParams()).weight = 1f;
        if (action != null) {
            TextView b = Ui.pill(this, action, 1);
            b.setMinHeight(Ui.dp(this, 40));
            b.setTextSize(13.5f);
            b.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
            b.setOnClickListener(l);
            row.addView(b);
        }
        row.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 9));
        stepsBox.addView(row);
    }

    // ------------------------------------------------------------------ actions
    private void onPrimary() {
        switch (nextStep()) {
            case NEXT_OPEN:
                openScreen();
                break;
            case NEXT_START:
                startVm();
                break;
            case NEXT_PREPARE:
                prefs.setAutoOpen(true);
                if (runInTermux("up", false)) {
                    Ui.toast(this, S.t("Follow the progress in Termux, then come back here.",
                            "Ikuti progresnya di Termux, lalu kembali ke sini."));
                }
                break;
            case NEXT_LINK:
                startLinkFlow();
                break;
            case NEXT_ALLOW:
                requestPermissions(new String[] {TermuxBridge.PERMISSION}, 1);
                break;
            default:
                openUrl("https://f-droid.org/packages/com.termux/");
                break;
        }
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Ui.toast(this, url);
        }
    }

    private void startLinkFlow() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("termux", TermuxBridge.ENABLE_EXTERNAL_APPS_CMD));
        prefs.setAwaitLink(true);
        Ui.toast(this, S.t("Copied. In Termux: long-press, Paste, press Enter. Then come back.",
                "Tersalin. Di Termux: tekan lama, Tempel, tekan Enter. Lalu kembali ke sini."));
        Intent i = getPackageManager().getLaunchIntentForPackage(TermuxBridge.PACKAGE);
        if (i != null) startActivity(i);
    }

    private void testLink() {
        if (!(installed && perm) || pending == PENDING_LINK) return;
        pending = PENDING_LINK;
        busy = true;
        busyText = S.t("Testing the Termux connection\u2026", "Menguji koneksi Termux\u2026");
        render();
        String err = TermuxBridge.runForResult(this, loadScriptSafe(), "", "ping");
        if (err != null) {
            finishPending();
            Ui.toast(this, S.t("Could not reach Termux.", "Tidak bisa menghubungi Termux."));
            return;
        }
        ui.postDelayed(() -> {
            if (pending == PENDING_LINK) {
                finishPending();
                prefs.setAwaitLink(false);
                Ui.toast(this, S.t("Not connected yet. Paste the copied line in Termux, press Enter, then reopen this app.",
                        "Belum terhubung. Tempel baris yang disalin di Termux, tekan Enter, lalu buka lagi aplikasi ini."));
                render();
            }
        }, 9000);
    }

    private void finishPending() {
        pending = PENDING_NONE;
        busy = false;
        render();
    }

    private void refreshDoctor(boolean show) {
        if (!(installed && perm && prefs.linkOk())) return;
        long now = System.currentTimeMillis();
        if (!show && now - lastDoctor < 15000L) return;
        if (pending != PENDING_NONE) return;
        lastDoctor = now;
        pending = show ? PENDING_DOCTOR_SHOW : PENDING_DOCTOR;
        String err = TermuxBridge.runForResult(this, loadScriptSafe(), prefs.buildEnv(), "doctor");
        if (err != null) pending = PENDING_NONE;
    }

    private void showStatus() {
        if (!prefs.linkOk()) {
            Ui.toast(this, S.t("Connect Termux first.", "Hubungkan Termux dulu."));
            return;
        }
        refreshDoctor(true);
        Ui.toast(this, S.t("Reading status\u2026", "Membaca status\u2026"));
    }

    private void onTermuxResult(int exit, String out, String err, String errmsg) {
        int kind = pending;
        if (kind == PENDING_LINK) {
            if (out != null && out.contains("termux-link-ok")) {
                prefs.setLinkOk(true);
                prefs.setAwaitLink(false);
                finishPending();
                Ui.toast(this, S.t("Connected to Termux \u2714", "Terhubung ke Termux \u2714"));
                refreshDoctor(false);
            } else {
                finishPending();
            }
        } else if (kind == PENDING_DOCTOR || kind == PENDING_DOCTOR_SHOW) {
            pending = PENDING_NONE;
            parseDoctor(out == null ? "" : out);
            render();
            if (kind == PENDING_DOCTOR_SHOW) showText(S.t("Status", "Status"), out == null ? "" : out);
        }
    }

    private void parseDoctor(String out) {
        boolean q = false;
        boolean img = false;
        boolean ker = false;
        boolean fix = false;
        boolean run = false;
        for (String line : out.split("\n")) {
            boolean ok = line.startsWith("[OK]");
            String l = line.toLowerCase();
            if (l.contains("qemu and tools installed")) q = ok;
            else if (l.contains("image ready")) img = ok;
            else if (l.contains("kernel present") || l.contains("custom kernel")) ker = ok;
            else if (l.contains("vm fix applied")) fix = ok;
            else if (l.contains("vm process running")) run = ok;
        }
        prefs.saveDoctor(q, img, ker, fix, run);
    }

    private void showText(String title, String text) {
        TextView t = Ui.text(this, text, 12.5f, P.text, 0);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        ScrollView sv = new ScrollView(this);
        sv.addView(t);
        Ui.dialog(this, title, null, sv, "OK", null, null, null, true);
    }

    private void openScreen() {
        startActivity(new Intent(this, ScreenActivity.class));
    }

    private void startVm() {
        if (busy) return;
        if (!runInTermux("boot", true)) return;
        busy = true;
        busyText = S.t("Starting the emulator\u2026", "Menjalankan emulator\u2026");
        render();
        new Thread(() -> {
            boolean up = false;
            for (int i = 0; i < 480 && !up; i++) {
                up = portOpen(ScreenActivity.VNC_PORT);
                if (!up) {
                    try {
                        Thread.sleep(1000);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
            final boolean ok = up;
            ui.post(() -> {
                busy = false;
                running = ok;
                render();
                if (ok) {
                    openScreen();
                } else {
                    Ui.dialog(this, S.t("It did not start", "Belum berjalan"),
                            S.t("The emulator did not answer in 8 minutes. Run Diagnostics and send the output to Claude.",
                                    "Emulator tidak merespons dalam 8 menit. Jalankan Diagnostik dan kirim hasilnya ke Claude."),
                            null, S.t("Diagnostics", "Diagnostik"), () -> runInTermux("report", false),
                            S.t("Close", "Tutup"), null, true);
                }
            });
        }).start();
    }

    private void stopVm() {
        prefs.setAutoOpen(false);
        runInTermux("stop", true);
        running = false;
        render();
    }

    private void confirmReset() {
        Ui.dialog(this, S.t("Fresh install?", "Mulai dari awal?"),
                S.t("This erases everything you did inside the emulator and starts from the original image.",
                        "Ini menghapus semua yang Anda lakukan di dalam emulator dan memulai dari image asli."),
                null, S.t("Reset", "Reset"), () -> runInTermux("reset", false), S.t("Cancel", "Batal"), null, true);
    }

    private void openWhenRunning() {
        new Thread(() -> {
            if (portOpen(ScreenActivity.VNC_PORT)) {
                prefs.setAutoOpen(false);
                ui.post(this::openScreen);
            }
        }).start();
    }

    // ------------------------------------------------------------------ Termux + script
    private String loadScriptSafe() {
        return TermuxBridge.loadScript(this);
    }

    private boolean runInTermux(String sub, boolean background) {
        if (!installed) {
            Ui.toast(this, S.t("Install Termux first.", "Pasang Termux dulu."));
            return false;
        }
        if (!perm) {
            requestPermissions(new String[] {TermuxBridge.PERMISSION}, 1);
            return false;
        }
        String err = TermuxBridge.run(this, loadScriptSafe(), prefs.buildEnv(), background, sub, null);
        if (err != null) {
            Ui.toast(this, "denied".equals(err)
                    ? S.t("Termux refused the command. Connect Termux first (see Setup).",
                    "Termux menolak perintah. Hubungkan Termux dulu (lihat Persiapan).")
                    : err);
            return false;
        }
        return true;
    }

    static boolean portOpen(int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", port), 400);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ updates
    private void checkUpdates(final boolean manual) {
        Updater.check(this, (newer, error) -> {
            if (isFinishing()) return;
            if (newer == null) {
                if (manual) {
                    Ui.toast(this, error != null
                            ? S.t("Could not check: ", "Gagal mengecek: ") + error
                            : S.t("You have the latest version.", "Anda sudah memakai versi terbaru."));
                }
                return;
            }
            if (!manual && newer.tag.equals(prefs.ignoredVersion())) return;
            showUpdateDialog(newer);
        });
    }

    private void showUpdateDialog(final Updater.Release r) {
        String notes = r.notes == null ? "" : r.notes.trim();
        if (notes.length() > 600) notes = notes.substring(0, 600) + "\u2026";
        TextView body = Ui.text(this, notes, 12.5f, P.textDim, 0);
        ScrollView sv = new ScrollView(this);
        sv.addView(body);
        String msg = S.t("Version " + r.tag + " is available. You have " + Updater.currentVersion(this) + ".",
                "Versi " + r.tag + " tersedia. Anda memakai " + Updater.currentVersion(this) + ".");
        Ui.dialog(this, S.t("Update available", "Pembaruan tersedia"), msg, notes.isEmpty() ? null : sv,
                S.t("Update", "Perbarui"), () -> startUpdate(r),
                S.t("Ignore", "Abaikan"), () -> prefs.setIgnoredVersion(r.tag), true);
    }

    private void startUpdate(final Updater.Release r) {
        if (!Updater.canInstall(this)) {
            Ui.toast(this, S.t("Allow \u201cInstall unknown apps\u201d for this app, then tap Update again.",
                    "Izinkan \u201cPasang aplikasi tidak dikenal\u201d untuk aplikasi ini, lalu ketuk Perbarui lagi."));
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()));
            startActivity(i);
            return;
        }
        final Widgets.WavyProgressView bar = new Widgets.WavyProgressView(this, P.primary, P.surfaceHighest);
        bar.setProgress(0f);
        final Dialog d = Ui.dialog(this, S.t("Downloading update\u2026", "Mengunduh pembaruan\u2026"), null, bar,
                null, null, null, null, false);
        Updater.downloadAndInstall(this, r, new Updater.ProgressCallback() {
            @Override
            public void progress(float f) {
                bar.setProgress(f);
            }

            @Override
            public void finished(String error) {
                d.dismiss();
                if (error != null) Ui.toast(MainActivity.this, S.t("Update failed: ", "Pembaruan gagal: ") + error);
            }
        });
    }
}
