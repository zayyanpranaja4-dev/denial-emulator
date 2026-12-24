package org.denialemu.mobile;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/** Receives the output of background Termux commands started with TermuxBridge.runForResult. */
public class TermuxResultReceiver extends BroadcastReceiver {
    public interface Listener {
        void onResult(int exitCode, String stdout, String stderr, String error);
    }

    private static volatile Listener listener;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static void setListener(Listener l) {
        listener = l;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        Bundle r = intent.getBundleExtra("result");
        final Listener l = listener;
        if (r == null || l == null) return;
        final int exit = r.getInt("exitCode", -1);
        final String out = r.getString("stdout", "");
        final String err = r.getString("stderr", "");
        final String errmsg = r.getString("errmsg", "");
        MAIN.post(() -> l.onResult(exit, out, err, errmsg));
    }
}
