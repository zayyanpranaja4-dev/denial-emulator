package org.denialemu.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

/** Draws the VM framebuffer (fit to view) and turns touches / keys into VNC input. */
public class VncView extends View {
    private RfbClient client;
    private Bitmap bmp;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private float scale = 1f;
    private float offX;
    private float offY;
    private boolean leftDown;
    private boolean rightDown;

    public VncView(Context context) {
        super(context);
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    public void setClient(RfbClient c) {
        RfbClient old = client;
        if (old != null) {
            synchronized (old.lock) {
                bmp = null;
            }
        } else {
            bmp = null;
        }
        client = c;
        postInvalidate();
    }

    /** Called from the reader thread whenever pixels changed (or on connect/resize). */
    public void remoteFrame(int x, int y, int w, int h) {
        RfbClient c = client;
        if (c == null) return;
        synchronized (c.lock) {
            int fw = c.width;
            int fh = c.height;
            if (fw <= 0 || fh <= 0 || c.fb.length < fw * fh) return;
            if (bmp == null || bmp.getWidth() != fw || bmp.getHeight() != fh) {
                bmp = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888);
                x = 0;
                y = 0;
                w = fw;
                h = fh;
            }
            if (x < 0) x = 0;
            if (y < 0) y = 0;
            if (x >= fw || y >= fh) return;
            w = Math.min(w, fw - x);
            h = Math.min(h, fh - y);
            if (w <= 0 || h <= 0) return;
            bmp.setPixels(c.fb, y * fw + x, fw, x, y, w, h);
        }
        postInvalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(Color.BLACK);
        RfbClient c = client;
        if (c == null) return;
        synchronized (c.lock) {
            if (bmp == null) return;
            float vw = getWidth();
            float vh = getHeight();
            scale = Math.min(vw / bmp.getWidth(), vh / bmp.getHeight());
            offX = (vw - bmp.getWidth() * scale) / 2f;
            offY = (vh - bmp.getHeight() * scale) / 2f;
            canvas.save();
            canvas.translate(offX, offY);
            canvas.scale(scale, scale);
            canvas.drawBitmap(bmp, 0f, 0f, paint);
            canvas.restore();
        }
    }

    // ---- touch -> pointer ---------------------------------------------------

    private int toFbX(float ex) {
        RfbClient c = client;
        int w = c == null ? 1 : Math.max(1, c.width);
        int v = (int) ((ex - offX) / scale);
        return Math.max(0, Math.min(w - 1, v));
    }

    private int toFbY(float ey) {
        RfbClient c = client;
        int h = c == null ? 1 : Math.max(1, c.height);
        int v = (int) ((ey - offY) / scale);
        return Math.max(0, Math.min(h - 1, v));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        RfbClient c = client;
        if (c == null || !c.isConnected() || bmp == null) return true;
        int x = toFbX(e.getX(0));
        int y = toFbY(e.getY(0));
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                leftDown = true;
                rightDown = false;
                c.pointer(1, x, y);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                // second finger = right click at the first finger's position
                if (leftDown) {
                    c.pointer(0, x, y);
                    leftDown = false;
                }
                rightDown = true;
                c.pointer(4, x, y);
                break;
            case MotionEvent.ACTION_MOVE:
                if (leftDown) c.pointer(1, x, y);
                else if (rightDown) c.pointer(4, x, y);
                break;
            case MotionEvent.ACTION_POINTER_UP:
                if (rightDown) {
                    c.pointer(0, x, y);
                    rightDown = false;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                c.pointer(0, x, y);
                leftDown = false;
                rightDown = false;
                break;
            default:
                break;
        }
        return true;
    }

    // ---- keyboard -----------------------------------------------------------

    @Override
    public boolean onCheckIsTextEditor() {
        return true;
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_ACTION_NONE;
        return new BaseInputConnection(this, false) {
            @Override
            public boolean commitText(CharSequence text, int newCursorPosition) {
                typeText(text);
                return true;
            }

            @Override
            public boolean deleteSurroundingText(int beforeLength, int afterLength) {
                RfbClient c = client;
                if (c != null) for (int i = 0; i < Math.max(1, beforeLength); i++) c.tap(Keysyms.BACKSPACE);
                return true;
            }

            @Override
            public boolean sendKeyEvent(KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    int ks = mapKey(event.getKeyCode(), event);
                    RfbClient c = client;
                    if (ks != 0 && c != null) c.tap(ks);
                }
                return true;
            }
        };
    }

    private void typeText(CharSequence text) {
        RfbClient c = client;
        if (c == null) return;
        String s = text.toString();
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            c.tap(Keysyms.forCodePoint(cp));
        }
    }

    static int mapKey(int keyCode, KeyEvent e) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_ENTER: return Keysyms.ENTER;
            case KeyEvent.KEYCODE_DEL: return Keysyms.BACKSPACE;
            case KeyEvent.KEYCODE_FORWARD_DEL: return Keysyms.DELETE;
            case KeyEvent.KEYCODE_TAB: return Keysyms.TAB;
            case KeyEvent.KEYCODE_ESCAPE: return Keysyms.ESCAPE;
            case KeyEvent.KEYCODE_DPAD_UP: return Keysyms.UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return Keysyms.DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT: return Keysyms.LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return Keysyms.RIGHT;
            case KeyEvent.KEYCODE_MOVE_HOME: return Keysyms.HOME;
            case KeyEvent.KEYCODE_MOVE_END: return Keysyms.END;
            case KeyEvent.KEYCODE_PAGE_UP: return Keysyms.PAGE_UP;
            case KeyEvent.KEYCODE_PAGE_DOWN: return Keysyms.PAGE_DOWN;
            default:
                int u = e.getUnicodeChar();
                return u > 0 ? Keysyms.forCodePoint(u) : 0;
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        RfbClient c = client;
        if (keyCode != KeyEvent.KEYCODE_BACK && c != null) {
            int ks = mapKey(keyCode, event);
            if (ks != 0) {
                c.key(ks, true);
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        RfbClient c = client;
        if (keyCode != KeyEvent.KEYCODE_BACK && c != null) {
            int ks = mapKey(keyCode, event);
            if (ks != 0) {
                c.key(ks, false);
                return true;
            }
        }
        return super.onKeyUp(keyCode, event);
    }
}
