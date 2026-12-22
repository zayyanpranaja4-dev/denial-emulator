package org.denialemu.mobile;

/** X11 keysyms used by the RFB KeyEvent message. */
public final class Keysyms {
    public static final int BACKSPACE = 0xFF08;
    public static final int TAB = 0xFF09;
    public static final int ENTER = 0xFF0D;
    public static final int ESCAPE = 0xFF1B;
    public static final int HOME = 0xFF50;
    public static final int LEFT = 0xFF51;
    public static final int UP = 0xFF52;
    public static final int RIGHT = 0xFF53;
    public static final int DOWN = 0xFF54;
    public static final int PAGE_UP = 0xFF55;
    public static final int PAGE_DOWN = 0xFF56;
    public static final int END = 0xFF57;
    public static final int DELETE = 0xFFFF;

    private Keysyms() {}

    public static int forCodePoint(int cp) {
        if (cp == '\n' || cp == '\r') return ENTER;
        if (cp == '\t') return TAB;
        if (cp >= 0x20 && cp <= 0x7E) return cp;
        if (cp >= 0xA0 && cp <= 0xFF) return cp;
        return 0x01000000 | cp;
    }
}
