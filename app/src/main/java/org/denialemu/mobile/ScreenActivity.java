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
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Full-screen view of the running VM (VNC on 127.0.0.1:5901). */
public class ScreenActivity extends Activity implements RfbClient.Listener {
    static final int VNC_PORT = 5901;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private VncView view;
    private TextView overlay;
    private RfbClient client;
    private boolean alive;
    private boolean keyboardShown;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        view = new VncView(this);
        root.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        overlay = new TextView(this);
        overlay.setTextColor(Color.WHITE);
        overlay.setTextSize(16f);
        overlay.setGravity(Gravity.CENTER);
        overlay.setPadding(48, 48, 48, 48);
        root.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(0x99000000);
        bar.addView(barButton("Keyboard", v -> toggleKeyboard()));
        bar.addView(barButton("Esc", v -> {
            if (client != null) client.tap(Keysyms.ESCAPE);
        }));
        bar.addView(barButton("Close", v -> finish()));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        root.addView(bar, lp);

        setContentView(root);
    }

    private Button barButton(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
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
        overlay.setText("Connecting to the emulator…");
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
            overlay.setText("Waiting for the emulator…\n(" + reason + ")");
            overlay.setVisibility(View.VISIBLE);
            ui.postDelayed(this::connect, 2000);
        });
    }
}
