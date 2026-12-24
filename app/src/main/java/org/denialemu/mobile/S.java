package org.denialemu.mobile;

import java.util.Locale;

/** Tiny bilingual (English / Indonesian) string helper. */
public final class S {
    private static boolean indonesian;

    private S() {}

    public static void init(String pref) {
        if ("id".equals(pref)) {
            indonesian = true;
        } else if ("en".equals(pref)) {
            indonesian = false;
        } else {
            String l = Locale.getDefault().getLanguage();
            indonesian = "in".equals(l) || "id".equals(l);
        }
    }

    public static String t(String en, String id) {
        return indonesian ? id : en;
    }
}
