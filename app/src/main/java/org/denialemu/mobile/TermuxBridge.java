package org.denialemu.mobile;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

/** Runs the bundled helper script inside Termux through Termux's RUN_COMMAND intent. */
public final class TermuxBridge {
    public static final String PACKAGE = "com.termux";
    public static final String PERMISSION = "com.termux.permission.RUN_COMMAND";
    private static final String HOME = "/data/data/com.termux/files/home";
    private static final String BASH = "/data/data/com.termux/files/usr/bin/bash";

    /** Paste this into Termux once so it accepts commands from other apps. */
    public static final String ENABLE_EXTERNAL_APPS_CMD =
            "mkdir -p ~/.termux && grep -q '^allow-external-apps' ~/.termux/termux.properties 2>/dev/null"
                    + " || echo 'allow-external-apps=true' >> ~/.termux/termux.properties;"
                    + " termux-reload-settings; echo done";

    private TermuxBridge() {}

    /** The helper script bundled in the APK (assets/denial-mobile-vm.sh). */
    public static String loadScript(Context c) {
        try (java.io.InputStream in = c.getAssets().open("denial-mobile-vm.sh")) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return new String(bo.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            return "";
        }
    }

    public static boolean isInstalled(Context c) {
        try {
            c.getPackageManager().getPackageInfo(PACKAGE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    public static boolean hasPermission(Context c) {
        return c.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    /** bash -c wrapper: writes the script, exports the KEY=VALUE lines of $2, then runs the sub-command. */
    static String buildWrapper(String bashPath) {
        return "d=\"$HOME/denial-mobile-vm\"; mkdir -p \"$d\"; "
                + "printf '%s' \"$1\" > \"$d/denial-mobile-vm.sh\"; "
                + "while IFS= read -r l; do case \"$l\" in [A-Z_]*=*) export \"$l\";; esac; done <<< \"$2\"; "
                + "shift 2; exec " + bashPath + " \"$d/denial-mobile-vm.sh\" \"$@\"";
    }

    /**
     * @param env        KEY=VALUE lines (see Prefs.buildEnv), may be empty
     * @param background true = no terminal window; false = opens a Termux session so progress is visible
     * @param result     optional PendingIntent that receives stdout/exit code (background commands only)
     * @return null on success, otherwise a human-readable error
     */
    public static String run(Context c, String script, String env, boolean background, String subcommand,
                             PendingIntent result) {
        Intent i = new Intent();
        i.setClassName(PACKAGE, "com.termux.app.RunCommandService");
        i.setAction("com.termux.RUN_COMMAND");
        i.putExtra("com.termux.RUN_COMMAND_PATH", BASH);
        i.putExtra("com.termux.RUN_COMMAND_ARGUMENTS",
                new String[] {"-c", buildWrapper(BASH), "_", script, env == null ? "" : env, subcommand});
        i.putExtra("com.termux.RUN_COMMAND_WORKDIR", HOME);
        i.putExtra("com.termux.RUN_COMMAND_BACKGROUND", background);
        i.putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0");
        if (result != null) i.putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", result);
        try {
            c.startService(i);
            return null;
        } catch (SecurityException e) {
            return "denied";
        } catch (RuntimeException e) {
            try {
                c.startForegroundService(i);
                return null;
            } catch (RuntimeException e2) {
                return "Could not reach Termux: " + e2.getMessage();
            }
        }
    }

    /** Background command whose output comes back to {@link TermuxResultReceiver}. */
    public static String runForResult(Context c, String script, String env, String subcommand) {
        Intent back = new Intent(c, TermuxResultReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 4242, back,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
        return run(c, script, env, true, subcommand, pi);
    }
}
