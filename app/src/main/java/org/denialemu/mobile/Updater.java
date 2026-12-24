package org.denialemu.mobile;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Checks GitHub Releases for a newer version and installs it in place (same signing key required). */
public final class Updater {
    public static final String REPO = "zayyanpranaja4-dev/denial-emulator";

    public static final class Release {
        public String tag;
        public String notes;
        public String apkUrl;
        public long size;
    }

    public interface CheckCallback {
        /** newer == null means "up to date" (or error != null). */
        void done(Release newer, String error);
    }

    public interface ProgressCallback {
        void progress(float fraction);

        void finished(String error);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Updater() {}

    public static String currentVersion(Context c) {
        try {
            String v = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
            return v == null ? "0" : v;
        } catch (Exception e) {
            return "0";
        }
    }

    public static void check(final Context c, final CheckCallback cb) {
        final String current = currentVersion(c);
        new Thread(() -> {
            Release found = null;
            String error = null;
            try {
                String json = httpGet("https://api.github.com/repos/" + REPO + "/releases?per_page=20");
                JSONArray arr = new JSONArray(json);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    if (o.optBoolean("draft") || o.optBoolean("prerelease")) continue;
                    String tag = o.optString("tag_name", "");
                    if (!Versions.isReleaseTag(tag)) continue;
                    JSONArray assets = o.optJSONArray("assets");
                    if (assets == null) continue;
                    for (int j = 0; j < assets.length(); j++) {
                        JSONObject a = assets.getJSONObject(j);
                        String name = a.optString("name", "");
                        if (name.endsWith(".apk")) {
                            if (found == null || Versions.compare(tag, found.tag) > 0) {
                                Release r = new Release();
                                r.tag = tag;
                                r.notes = o.optString("body", "");
                                r.apkUrl = a.optString("browser_download_url", "");
                                r.size = a.optLong("size", 0L);
                                found = r;
                            }
                            break;
                        }
                    }
                }
            } catch (Exception e) {
                error = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            final Release newer = (found != null && Versions.compare(found.tag, current) > 0) ? found : null;
            final String err = error;
            MAIN.post(() -> cb.done(newer, err));
        }, "update-check").start();
    }

    private static String httpGet(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("User-Agent", "DenialMobileEmulator");
        c.setConnectTimeout(8000);
        c.setReadTimeout(12000);
        int code = c.getResponseCode();
        if (code != 200) throw new Exception("GitHub answered HTTP " + code);
        try (InputStream in = c.getInputStream()) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return new String(bo.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    public static boolean canInstall(Context c) {
        return c.getPackageManager().canRequestPackageInstalls();
    }

    /** Downloads the APK to the cache dir, then hands it to PackageInstaller. Callbacks run on the main thread. */
    public static void downloadAndInstall(final Activity a, final Release r, final ProgressCallback cb) {
        new Thread(() -> {
            String error = null;
            try {
                File apk = new File(a.getCacheDir(), "update.apk");
                HttpURLConnection c = (HttpURLConnection) new URL(r.apkUrl).openConnection();
                c.setRequestProperty("User-Agent", "DenialMobileEmulator");
                c.setConnectTimeout(10000);
                c.setReadTimeout(20000);
                if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
                long total = c.getContentLengthLong() > 0 ? c.getContentLengthLong() : r.size;
                long done = 0;
                try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(apk)) {
                    byte[] buf = new byte[32768];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        done += n;
                        if (total > 0) {
                            final float f = Math.min(1f, (float) done / total);
                            MAIN.post(() -> cb.progress(f));
                        }
                    }
                }
                install(a, apk);
            } catch (Exception e) {
                error = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            final String err = error;
            MAIN.post(() -> cb.finished(err));
        }, "update-download").start();
    }

    private static void install(Context c, File apk) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setSize(apk.length());
        int id = pi.createSession(params);
        PackageInstaller.Session s = pi.openSession(id);
        try {
            try (InputStream in = new FileInputStream(apk); OutputStream out = s.openWrite("update.apk", 0, apk.length())) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                s.fsync(out);
            }
            Intent back = new Intent(c, InstallResultReceiver.class);
            PendingIntent pend = PendingIntent.getBroadcast(c, id, back,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            s.commit(pend.getIntentSender());
        } finally {
            s.close();
        }
    }
}
