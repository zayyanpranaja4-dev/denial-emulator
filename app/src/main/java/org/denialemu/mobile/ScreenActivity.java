package org.denialemu.mobile;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Full-screen view of the running VM (VNC on 127.0.0.1:5901) with a floating toolbar. */
public class ScreenActivity extends Activity implements RfbClient.Listener {
    static final int VNC_PORT = 5901;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private VncView view;
    private LinearLayout overlay;
    private TextView overlayText;
    private RfbClient client;
    private boolean alive;
    private boolean keyboardShown;
    private Palette P;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        P = Ui.P;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        view = new VncView(this);
        root.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setGravity(Gravity.CENTER_HORIZONTAL);
        overlay.setBackground(Ui.shape(this, Palette.withAlpha(P.surface, 235), 32));
        int p = Ui.dp(this, 24);
        overlay.setPadding(p, p, p, p);
        overlayText = Ui.text(this, "", 15f, P.text, 1);
        overlayText.setGravity(Gravity.CENTER);
        overlay.addView(overlayText);
        Widgets.WavyProgressView wave = new Widgets.WavyProgressView(this, P.primary, P.surfaceHighest);
        wave.setAnimate(Ui.prefs.animations());
        overlay.addView(wave, Ui.lp(this, Ui.dp(this, 200), Ui.dp(this, 20), 0, 14, 0, 0));
        FrameLayout.LayoutParams op = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        root.addView(overlay, op);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(Ui.outlined(this, Palette.withAlpha(P.surface, 225), Palette.withAlpha(P.primary, 90), 1f, 36));
        int bp = Ui.dp(this, 8);
        bar.setPadding(bp, bp, bp, bp);
        bar.addView(barButton(Widgets.IconView.KEYBOARD, v -> toggleKeyboard()));
        TextView esc = Ui.pill(this, "Esc", 1);
        esc.setMinHeight(Ui.dp(this, 48));
        esc.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
        esc.setOnClickListener(v -> {
            if (client != null) client.tap(Keysyms.ESCAPE);
        });
        bar.addView(esc, Ui.lp(this, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0, 8, 0));
        bar.addView(barButton(Widgets.IconView.CLOSE, v -> finish()));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bl.bottomMargin = Ui.dp(this, 22);
        root.addView(bar, bl);

        setContentView(root);
    }

    private View barButton(int icon, View.OnClickListener l) {
        View b = Ui.iconButton(this, icon, P.container, P.onContainer, 48);
        b.setOnClickListener(v -> {
            Ui.haptic(v);
            l.onClick(v);
        });
        return b;
    }

    @Override
    protected void onResume() {
        super.onResume();
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        alive = true;
        connect();
    }

    @Override
    protected void onPause() {
        alive = false;
        ui.removeCallbacksAndMessages(null);
        RfbClient c = client;
        client = null;
        if (c != null) c.stop();
        view.setClient(null);
        super.onPause();
    }

    private void connect() {
        if (!alive) return;
        overlayText.setText(S.t("Connecting to the emulator\u2026", "Menyambung ke emulator\u2026"));
        overlay.setVisibility(View.VISIBLE);
        client = new RfbClient("127.0.0.1", VNC_PORT, this);
        view.setClient(client);
        client.start();
    }

    private void toggleKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm == null) return;
        if (keyboardShown) {
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        } else {
            view.requestFocus();
            imm.showSoftInput(view, InputMethodManager.SHOW_FORCED);
        }
        keyboardShown = !keyboardShown;
    }

    // ---- RfbClient.Listener (reader thread) ---------------------------------

    @Override
    public void onConnected(RfbClient src, int width, int height, String name) {
        if (src != client) return;
        view.remoteFrame(0, 0, width, height);
        ui.post(() -> overlay.setVisibility(View.GONE));
    }

    @Override
    public void onFrame(RfbClient src, int x, int y, int w, int h) {
        if (src != client) return;
        view.remoteFrame(x, y, w, h);
    }

    @Override
    public void onResize(RfbClient src, int width, int height) {
        if (src != client) return;
        view.remoteFrame(0, 0, width, height);
    }

    @Override
    public void onClosed(RfbClient src, String reason) {
        ui.post(() -> {
            if (!alive || src != client) return;
            overlayText.setText(S.t("Waiting for the emulator\u2026", "Menunggu emulator\u2026") + "\n(" + reason + ")");
            overlay.setVisibility(View.VISIBLE);
            ui.postDelayed(this::connect, 2000);
        });
    }
}
