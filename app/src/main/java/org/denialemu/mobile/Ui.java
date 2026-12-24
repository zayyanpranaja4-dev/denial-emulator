package org.denialemu.mobile;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;

/** Theme state and view factories for the whole app (Material 3 Expressive look, drawn in code). */
public final class Ui {
    public static Palette P;
    public static Prefs prefs;
    private static Bitmap logo;

    private Ui() {}

    public static void init(Activity a) {
        prefs = new Prefs(a);
        S.init(prefs.lang());
        P = Palette.build(prefs.seed(), isDark(a, prefs), prefs.amoled());
        Window w = a.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(P.bg));
        w.setStatusBarColor(P.bg);
        w.setNavigationBarColor(P.bg);
        int flags = w.getDecorView().getSystemUiVisibility();
        int light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        flags = P.dark ? (flags & ~light) : (flags | light);
        w.getDecorView().setSystemUiVisibility(flags);
    }

    public static boolean isDark(Context c, Prefs p) {
        String m = p.themeMode();
        if ("light".equals(m)) return false;
        if ("system".equals(m)) {
            int night = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return night == Configuration.UI_MODE_NIGHT_YES;
        }
        return true;
    }

    /** Changes whenever something that affects colours/language changes (used to recreate activities). */
    public static String signature(Context c, Prefs p) {
        return p.themeMode() + "|" + p.seed() + "|" + p.amoled() + "|" + p.lang() + "|" + isDark(c, p);
    }

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    // ---------------------------------------------------------------- drawables
    public static GradientDrawable shape(Context c, int fill, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static GradientDrawable outlined(Context c, int fill, int strokeColor, float strokeDp, float radiusDp) {
        GradientDrawable g = shape(c, fill, radiusDp);
        g.setStroke(Math.max(1, dp(c, strokeDp)), strokeColor);
        return g;
    }

    public static Drawable ripple(Context c, Drawable content, float radiusDp) {
        int rc = Palette.withAlpha(P.primary, 60);
        GradientDrawable mask = shape(c, 0xFFFFFFFF, radiusDp);
        return new RippleDrawable(ColorStateList.valueOf(rc), content, mask);
    }

    // ---------------------------------------------------------------- text
    public static Typeface face(int weight) {
        switch (weight) {
            case 1: return Typeface.create("sans-serif-medium", Typeface.NORMAL);
            case 2: return Typeface.create("sans-serif", Typeface.BOLD);
            case 3: return Typeface.create("sans-serif-black", Typeface.NORMAL);
            default: return Typeface.create("sans-serif", Typeface.NORMAL);
        }
    }

    /** weight: 0 regular, 1 medium, 2 bold, 3 black. */
    public static TextView text(Context c, CharSequence s, float sp, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(face(weight));
        t.setIncludeFontPadding(false);
        return t;
    }

    public static LinearLayout.LayoutParams lp(Context c, int w, int h, float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return p;
    }

    public static LinearLayout.LayoutParams match(Context c, float top) {
        return lp(c, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, top, 0, 0);
    }

    public static LinearLayout card(Context c, int fill, float radiusDp, float padDp) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(shape(c, fill, radiusDp));
        int p = dp(c, padDp);
        l.setPadding(p, p, p, p);
        return l;
    }

    // ---------------------------------------------------------------- controls
    /** kind: 0 filled, 1 tonal, 2 outlined, 3 danger-tonal, 4 text-only. */
    public static TextView pill(Context c, String label, int kind) {
        TextView t = text(c, label, 15f, P.onPrimary, 2);
        int fill;
        int fg;
        Drawable bg;
        switch (kind) {
            case 1:
                fill = P.container;
                fg = P.onContainer;
                bg = shape(c, fill, 40);
                break;
            case 2:
                fill = 0;
                fg = P.primary;
                bg = outlined(c, 0, P.outline, 1.5f, 40);
                break;
            case 3:
                fill = Palette.withAlpha(P.danger, 40);
                fg = P.danger;
                bg = shape(c, fill, 40);
                break;
            case 4:
                fill = 0;
                fg = P.primary;
                bg = shape(c, 0, 40);
                break;
            default:
                fill = P.primary;
                fg = P.onPrimary;
                bg = shape(c, fill, 40);
                break;
        }
        t.setTextColor(fg);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, 52));
        t.setPadding(dp(c, 24), 0, dp(c, 24), 0);
        t.setBackground(ripple(c, bg, 40));
        t.setClickable(true);
        press(t);
        return t;
    }

    public static FrameLayout iconButton(Context c, int icon, int bg, int fg, float sizeDp) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(ripple(c, shape(c, bg, sizeDp / 2f), sizeDp / 2f));
        int s = dp(c, sizeDp);
        f.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        Widgets.IconView iv = new Widgets.IconView(c, icon, fg);
        int pad = dp(c, sizeDp * 0.24f);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(s - 2 * pad, s - 2 * pad, Gravity.CENTER);
        f.addView(iv, ip);
        f.setClickable(true);
        press(f);
        return f;
    }

    public static void press(final View v) {
        v.setOnTouchListener((view, e) -> {
            if (prefs != null && !prefs.animations()) return false;
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(260)
                        .setInterpolator(new OvershootInterpolator(2.4f)).start();
            }
            return false;
        });
    }

    public static void haptic(View v) {
        if (prefs != null && prefs.haptics()) v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    public static void toast(Context c, String m) {
        Toast.makeText(c, m, Toast.LENGTH_LONG).show();
    }

    public static Bitmap logo(Context c) {
        if (logo == null) {
            try (InputStream in = c.getAssets().open("logo.png")) {
                logo = BitmapFactory.decodeStream(in);
            } catch (Exception e) {
                logo = null;
            }
        }
        return logo;
    }

    // ---------------------------------------------------------------- dialog
    public interface Action {
        void run();
    }

    /** A rounded, themed dialog. body/neg/pos may be null. Returns the dialog (already shown). */
    public static Dialog dialog(Activity a, String title, String message, View body,
                                String pos, final Action onPos, String neg, final Action onNeg, boolean cancelable) {
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = card(a, P.surfaceHigh, 32, 24);
        box.addView(text(a, title, 21f, P.text, 3));
        if (message != null && !message.isEmpty()) {
            TextView m = text(a, message, 14.5f, P.textDim, 0);
            m.setLineSpacing(0f, 1.15f);
            box.addView(m, match(a, 12));
        }
        if (body != null) box.addView(body, match(a, 14));
        if (pos != null || neg != null) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.END);
            if (neg != null) {
                TextView n = pill(a, neg, 4);
                n.setOnClickListener(v -> {
                    d.dismiss();
                    if (onNeg != null) onNeg.run();
                });
                row.addView(n);
            }
            if (pos != null) {
                TextView p = pill(a, pos, 0);
                p.setOnClickListener(v -> {
                    d.dismiss();
                    if (onPos != null) onPos.run();
                });
                row.addView(p, lp(a, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0, 0, 0));
            }
            box.addView(row, match(a, 22));
        }
        d.setContentView(box);
        d.setCancelable(cancelable);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setLayout((int) (a.getResources().getDisplayMetrics().widthPixels * 0.92f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
        return d;
    }
}
