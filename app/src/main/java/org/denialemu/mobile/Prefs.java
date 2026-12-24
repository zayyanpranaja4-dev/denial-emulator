package org.denialemu.mobile;

import android.content.Context;
import android.content.SharedPreferences;

/** Typed access to all app settings. */
public final class Prefs {
    public static final int DEFAULT_SEED = 0x00B4FF;

    private final SharedPreferences sp;

    public Prefs(Context c) {
        sp = c.getSharedPreferences("denial", Context.MODE_PRIVATE);
    }

    // ---- appearance ----
    public String themeMode() { return sp.getString("themeMode", "dark"); }
    public void setThemeMode(String v) { sp.edit().putString("themeMode", v).apply(); }
    public int seed() { return sp.getInt("seed", DEFAULT_SEED); }
    public void setSeed(int v) { sp.edit().putInt("seed", v & 0xFFFFFF).apply(); }
    public boolean amoled() { return sp.getBoolean("amoled", true); }
    public void setAmoled(boolean v) { sp.edit().putBoolean("amoled", v).apply(); }
    public String lang() { return sp.getString("lang", "auto"); }
    public void setLang(String v) { sp.edit().putString("lang", v).apply(); }
    public boolean haptics() { return sp.getBoolean("haptics", true); }
    public void setHaptics(boolean v) { sp.edit().putBoolean("haptics", v).apply(); }
    public boolean animations() { return sp.getBoolean("anim", true); }
    public void setAnimations(boolean v) { sp.edit().putBoolean("anim", v).apply(); }

    // ---- virtual machine ----
    public int cpus() { return sp.getInt("vmCpus", 4); }
    public void setCpus(int v) { sp.edit().putInt("vmCpus", v).apply(); }
    public int ramMb() { return sp.getInt("vmRam", 3072); }
    public void setRamMb(int v) { sp.edit().putInt("vmRam", v).apply(); }
    public int resX() { return sp.getInt("resX", 540); }
    public int resY() { return sp.getInt("resY", 1080); }
    public void setResolution(int x, int y) { sp.edit().putInt("resX", x).putInt("resY", y).apply(); }
    public String kernelPath() { return sp.getString("kernel", ""); }
    public void setKernelPath(String v) { sp.edit().putString("kernel", v == null ? "" : v.trim()).apply(); }
    public String kernelArgs() { return sp.getString("kernelArgs", ""); }
    public void setKernelArgs(String v) { sp.edit().putString("kernelArgs", v == null ? "" : v.trim()).apply(); }

    // ---- updates ----
    public boolean autoUpdate() { return sp.getBoolean("autoUpdate", true); }
    public void setAutoUpdate(boolean v) { sp.edit().putBoolean("autoUpdate", v).apply(); }
    public String ignoredVersion() { return sp.getString("ignoredVersion", ""); }
    public void setIgnoredVersion(String v) { sp.edit().putString("ignoredVersion", v).apply(); }

    // ---- runtime state ----
    public boolean linkOk() { return sp.getBoolean("linkOk", false); }
    public void setLinkOk(boolean v) { sp.edit().putBoolean("linkOk", v).apply(); }
    public boolean awaitLink() { return sp.getBoolean("awaitLink", false); }
    public void setAwaitLink(boolean v) { sp.edit().putBoolean("awaitLink", v).apply(); }
    public boolean autoOpen() { return sp.getBoolean("autoOpen", false); }
    public void setAutoOpen(boolean v) { sp.edit().putBoolean("autoOpen", v).apply(); }

    public void saveDoctor(boolean qemu, boolean image, boolean kernel, boolean fix, boolean running) {
        sp.edit().putBoolean("d_qemu", qemu).putBoolean("d_image", image).putBoolean("d_kernel", kernel)
                .putBoolean("d_fix", fix).putBoolean("d_running", running)
                .putLong("d_time", System.currentTimeMillis()).apply();
    }
    public boolean doctorQemu() { return sp.getBoolean("d_qemu", false); }
    public boolean doctorImage() { return sp.getBoolean("d_image", false); }
    public boolean doctorKernel() { return sp.getBoolean("d_kernel", false); }
    public boolean doctorFix() { return sp.getBoolean("d_fix", false); }
    public long doctorTime() { return sp.getLong("d_time", 0L); }

    public void resetVm() {
        sp.edit().remove("vmCpus").remove("vmRam").remove("resX").remove("resY")
                .remove("kernel").remove("kernelArgs").apply();
    }

    /** KEY=VALUE lines that the Termux wrapper exports before running the script. */
    public String buildEnv() {
        return envBlock(cpus(), ramMb(), resX(), resY(), kernelPath(), kernelArgs());
    }

    public static String envBlock(int cpus, int ramMb, int resX, int resY, String kernel, String append) {
        StringBuilder b = new StringBuilder();
        b.append("VM_CPUS=").append(Math.max(1, Math.min(8, cpus))).append('\n');
        b.append("VM_RAM=").append(Math.max(512, Math.min(8192, ramMb))).append('\n');
        b.append("RES_X=").append(Math.max(240, Math.min(2160, resX))).append('\n');
        b.append("RES_Y=").append(Math.max(240, Math.min(3840, resY))).append('\n');
        String k = clean(kernel);
        if (!k.isEmpty()) b.append("KERNEL=").append(k).append('\n');
        String a = clean(append);
        if (!a.isEmpty()) b.append("KERNEL_APPEND=").append(a).append('\n');
        return b.toString();
    }

    private static String clean(String s) {
        if (s == null) return "";
        String t = s.replace('\n', ' ').replace('\r', ' ').trim();
        return t.length() > 600 ? t.substring(0, 600) : t;
    }
}
