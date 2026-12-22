package org.denialemu.mobile;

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

    /**
     * Writes the script into Termux's home, then runs it with the given sub-command.
     *
     * @param background true = no terminal window; false = opens a Termux session so progress is visible
     * @return null on success, otherwise a human-readable error
     */
    public static String run(Context c, String script, String kernelPath, boolean background, String subcommand) {
        String wrapper = "d=\"$HOME/denial-mobile-vm\"; mkdir -p \"$d\"; "
                + "printf '%s' \"$1\" > \"$d/denial-mobile-vm.sh\"; "
                + "if [ -n \"$2\" ]; then export KERNEL=\"$2\"; fi; "
                + "shift 2; exec " + BASH + " \"$d/denial-mobile-vm.sh\" \"$@\"";
        Intent i = new Intent();
        i.setClassName(PACKAGE, "com.termux.app.RunCommandService");
        i.setAction("com.termux.RUN_COMMAND");
        i.putExtra("com.termux.RUN_COMMAND_PATH", BASH);
        i.putExtra("com.termux.RUN_COMMAND_ARGUMENTS",
                new String[] {"-c", wrapper, "_", script, kernelPath == null ? "" : kernelPath, subcommand});
        i.putExtra("com.termux.RUN_COMMAND_WORKDIR", HOME);
        i.putExtra("com.termux.RUN_COMMAND_BACKGROUND", background);
        i.putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0");
        try {
            c.startService(i);
            return null;
        } catch (SecurityException e) {
            return "Termux refused the command. Grant the permission and enable allow-external-apps in Termux.";
        } catch (RuntimeException e) {
            try {
                c.startForegroundService(i);
                return null;
            } catch (RuntimeException e2) {
                return "Could not reach Termux: " + e2.getMessage();
            }
        }
    }
}
