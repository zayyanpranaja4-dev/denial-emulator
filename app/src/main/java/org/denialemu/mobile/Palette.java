package org.denialemu.mobile;

/** Material-3-style tonal palette generated from one seed colour (pure Java, no Android classes). */
public final class Palette {
    public boolean dark;
    public int bg, surface, surfaceHigh, surfaceHighest;
    public int primary, onPrimary, container, onContainer;
    public int text, textDim, outline;
    public int ok, warn, danger;

    private Palette() {}

    public static Palette build(int seedRgb, boolean dark, boolean amoled) {
        float[] hsl = rgbToHsl(seedRgb);
        float h = hsl[0];
        float s = Math.max(hsl[1], 0.85f);
        Palette p = new Palette();
        p.dark = dark;
        if (dark) {
            p.bg = amoled ? 0xFF000000 : hslToRgb(h, 0.30f, 0.050f);
            p.surface = hslToRgb(h, amoled ? 0.26f : 0.28f, amoled ? 0.075f : 0.090f);
            p.surfaceHigh = hslToRgb(h, 0.26f, amoled ? 0.110f : 0.125f);
            p.surfaceHighest = hslToRgb(h, 0.24f, amoled ? 0.150f : 0.165f);
            p.primary = hslToRgb(h, s, clamp(hsl[2], 0.56f, 0.70f));
            p.container = hslToRgb(h, 0.75f, 0.20f);
            p.onContainer = hslToRgb(h, 1.00f, 0.88f);
            p.text = hslToRgb(h, 0.20f, 0.94f);
            p.textDim = hslToRgb(h, 0.12f, 0.70f);
            p.outline = hslToRgb(h, 0.20f, 0.28f);
        } else {
            p.bg = hslToRgb(h, 0.60f, 0.965f);
            p.surface = hslToRgb(h, 0.50f, 0.99f);
            p.surfaceHigh = hslToRgb(h, 0.45f, 0.94f);
            p.surfaceHighest = hslToRgb(h, 0.40f, 0.90f);
            float l = clamp(hsl[2], 0.34f, 0.44f);
            p.primary = hslToRgb(h, s, l);
            while (contrast(p.primary, p.bg) < 3.2 && l > 0.12f) {
                l -= 0.02f;
                p.primary = hslToRgb(h, s, l);
            }
            p.container = hslToRgb(h, 1.00f, 0.90f);
            p.onContainer = hslToRgb(h, 0.90f, 0.14f);
            p.text = hslToRgb(h, 0.35f, 0.09f);
            p.textDim = hslToRgb(h, 0.15f, 0.36f);
            p.outline = hslToRgb(h, 0.25f, 0.78f);
        }
        int navy = hslToRgb(h, 0.80f, 0.07f);
        p.onPrimary = contrast(p.primary, navy) >= contrast(p.primary, 0xFFFFFFFF) ? navy : 0xFFFFFFFF;
        p.ok = dark ? 0xFF3DDC84 : 0xFF0B8A4A;
        p.warn = dark ? 0xFFFFB74D : 0xFFB36200;
        p.danger = dark ? 0xFFFF5370 : 0xFFC4153A;
        return p;
    }

    public static int withAlpha(int argb, int alpha) {
        return (argb & 0x00FFFFFF) | (alpha << 24);
    }

    public static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    public static double luminance(int c) {
        double r = lin(((c >> 16) & 255) / 255.0);
        double g = lin(((c >> 8) & 255) / 255.0);
        double b = lin((c & 255) / 255.0);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double lin(double v) {
        return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    public static double contrast(int a, int b) {
        double la = luminance(a);
        double lb = luminance(b);
        double hi = Math.max(la, lb);
        double lo = Math.min(la, lb);
        return (hi + 0.05) / (lo + 0.05);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    public static float[] rgbToHsl(int c) {
        float r = ((c >> 16) & 255) / 255f;
        float g = ((c >> 8) & 255) / 255f;
        float b = (c & 255) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float l = (max + min) / 2f;
        float h;
        float s;
        if (max == min) {
            h = 0f;
            s = 0f;
        } else {
            float d = max - min;
            s = l > 0.5f ? d / (2f - max - min) : d / (max + min);
            if (max == r) h = (g - b) / d + (g < b ? 6f : 0f);
            else if (max == g) h = (b - r) / d + 2f;
            else h = (r - g) / d + 4f;
            h *= 60f;
        }
        return new float[] {h, s, l};
    }

    public static int hslToRgb(float h, float s, float l) {
        float c = (1f - Math.abs(2f * l - 1f)) * s;
        float hp = (((h % 360f) + 360f) % 360f) / 60f;
        float x = c * (1f - Math.abs(hp % 2f - 1f));
        float r = 0, g = 0, b = 0;
        if (hp < 1) { r = c; g = x; }
        else if (hp < 2) { r = x; g = c; }
        else if (hp < 3) { g = c; b = x; }
        else if (hp < 4) { g = x; b = c; }
        else if (hp < 5) { r = x; b = c; }
        else { r = c; b = x; }
        float m = l - c / 2f;
        int ri = Math.round((r + m) * 255f);
        int gi = Math.round((g + m) * 255f);
        int bi = Math.round((b + m) * 255f);
        return 0xFF000000 | (ri << 16) | (gi << 8) | bi;
    }
}
