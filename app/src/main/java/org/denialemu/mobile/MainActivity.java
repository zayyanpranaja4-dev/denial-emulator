package org.denialemu.mobile;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** Setup + control panel. The heavy lifting (QEMU) runs in Termux; the screen is drawn by this app. */
public class MainActivity extends Activity {
    private static final String SCRIPT_ASSET = "denial-mobile-vm.sh";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private TextView status;
    private EditText kernelField;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("denial", MODE_PRIVATE);

        ScrollView scroll = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(40, 80, 40, 40);
        scroll.addView(col);

        TextView title = new TextView(this);
        title.setText("Denial Mobile Emulator");
        title.setTextSize(24f);
        col.addView(title);

        status = new TextView(this);
        status.setTextSize(15f);
        status.setPadding(0, 24, 0, 24);
        col.addView(status);

        addHeader(col, "Easy mode");
        col.addView(button("Install + Start (automatic)", v -> easyStart()));
        col.addView(button("Check status (opens Termux)", v -> runInTermux("doctor", false)));

        addHeader(col, "One-time setup");
        col.addView(button("1. Allow Termux control", v -> requestPermissions(
                new String[] {TermuxBridge.PERMISSION}, 1)));
        col.addView(button("Copy Termux fix command", v -> copyFix()));
        col.addView(button("Open Termux", v -> openTermux()));

        addHeader(col, "Manual steps");
        col.addView(button("2. Install QEMU (opens Termux)", v -> runInTermux("setup", false)));
        col.addView(button("3. Download Denial Mobile, 2.4 GB (opens Termux)", v -> runInTermux("fetch", false)));
        col.addView(button("4. Download VM kernel (opens Termux)", v -> runInTermux("kernel", false)));

        addHeader(col, "Use");
        col.addView(button("Start emulator", v -> startVm()));
        col.addView(button("Open screen", v -> startActivity(new Intent(this, ScreenActivity.class))));
        col.addView(button("Stop emulator", v -> {
            prefs.edit().putBoolean("autoOpen", false).apply();
            runInTermux("stop", true);
        }));

        addHeader(col, "Troubleshooting");
        kernelField = new EditText(this);
        kernelField.setHint("Custom ARM64 kernel path inside Termux (optional)");
        kernelField.setSingleLine(true);
        kernelField.setText(prefs.getString("kernel", ""));
        col.addView(kernelField);
        col.addView(button("Diagnostics (opens Termux)", v -> runInTermux("report", false)));
        col.addView(button("Fresh install (reset changes)", v -> runInTermux("reset", false)));

        TextView help = new TextView(this);
        help.setTextSize(13f);
        help.setPadding(0, 32, 0, 0);
        help.setText("Needs Termux from F-Droid or GitHub (not the Play Store). In Android developer options, "
                + "turn on \u201cDisable child process restrictions\u201d so the VM is not killed in the background. "
                + "Unofficial: not affiliated with the Denial project.");
        col.addView(help);

        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        if (prefs.getBoolean("autoOpen", false)) {
            new Thread(() -> {
                if (portOpen(ScreenActivity.VNC_PORT)) {
                    prefs.edit().putBoolean("autoOpen", false).apply();
                    ui.post(() -> startActivity(new Intent(this, ScreenActivity.class)));
                }
            }).start();
        }
    }

    @Override
    protected void onPause() {
        prefs.edit().putString("kernel", kernelField.getText().toString().trim()).apply();
        super.onPause();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refresh();
    }

    // ---- UI helpers -----------------------------------------------------------

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        b.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return b;
    }

    private void addHeader(LinearLayout col, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(18f);
        t.setPadding(0, 32, 0, 8);
        col.addView(t);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    private void refresh() {
        final boolean installed = TermuxBridge.isInstalled(this);
        final boolean perm = installed && TermuxBridge.hasPermission(this);
        new Thread(() -> {
            final boolean running = portOpen(ScreenActivity.VNC_PORT);
            ui.post(() -> status.setText(
                    (installed ? "\u2714" : "\u2718") + " Termux installed\n"
                            + (perm ? "\u2714" : "\u2718") + " Permission to control Termux\n"
                            + (running ? "\u2714 Emulator is running" : "\u2718 Emulator is not running")));
        }).start();
    }

    static boolean portOpen(int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", port), 400);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    // ---- actions --------------------------------------------------------------

    private void copyFix() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("termux", TermuxBridge.ENABLE_EXTERNAL_APPS_CMD));
            toast("Copied. Open Termux, paste it, press Enter, then come back.");
        }
    }

    private void openTermux() {
        Intent i = getPackageManager().getLaunchIntentForPackage(TermuxBridge.PACKAGE);
        if (i == null) toast("Termux is not installed (get it from F-Droid or GitHub).");
        else startActivity(i);
    }

    private boolean ready() {
        if (!TermuxBridge.isInstalled(this)) {
            toast("Install Termux first (F-Droid or GitHub).");
            return false;
        }
        if (!TermuxBridge.hasPermission(this)) {
            requestPermissions(new String[] {TermuxBridge.PERMISSION}, 1);
            return false;
        }
        return true;
    }

    private String loadScript() throws IOException {
        try (InputStream in = getAssets().open(SCRIPT_ASSET)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return new String(bo.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private boolean runInTermux(String sub, boolean background) {
        if (!ready()) return false;
        try {
            prefs.edit().putString("kernel", kernelField.getText().toString().trim()).apply();
            String err = TermuxBridge.run(this, loadScript(), kernelField.getText().toString().trim(),
                    background, sub);
            if (err != null) {
                toast(err);
                return false;
            }
            return true;
        } catch (IOException e) {
            toast("Could not read the bundled script: " + e.getMessage());
            return false;
        }
    }

    /** Runs "up" in a visible Termux session; the screen opens by itself when the VM answers. */
    private void easyStart() {
        new Thread(() -> {
            if (portOpen(ScreenActivity.VNC_PORT)) {
                ui.post(() -> startActivity(new Intent(this, ScreenActivity.class)));
                return;
            }
            ui.post(() -> {
                prefs.edit().putBoolean("autoOpen", true).apply();
                if (runInTermux("up", false)) {
                    toast("Follow the progress in Termux. When it says Done, come back here.");
                } else {
                    prefs.edit().putBoolean("autoOpen", false).apply();
                }
            });
        }).start();
    }

    private void startVm() {
        new Thread(() -> {
            if (portOpen(ScreenActivity.VNC_PORT)) {
                ui.post(() -> startActivity(new Intent(this, ScreenActivity.class)));
                return;
            }
            ui.post(() -> {
                if (!runInTermux("boot", true)) return;
                toast("Starting\u2026 this can take a moment.");
                waitForVm();
            });
        }).start();
    }

    private void waitForVm() {
        new Thread(() -> {
            for (int i = 0; i < 90; i++) {
                if (portOpen(ScreenActivity.VNC_PORT)) {
                    ui.post(() -> startActivity(new Intent(this, ScreenActivity.class)));
                    return;
                }
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }
            }
            ui.post(() -> toast("The emulator did not start. Run Diagnostics and send the output to Claude."));
        }).start();
    }
}
