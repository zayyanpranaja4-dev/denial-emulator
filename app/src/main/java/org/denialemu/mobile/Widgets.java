package org.denialemu.mobile;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** Custom-drawn views used by the Material-3-Expressive-style UI. */
public final class Widgets {
    private Widgets() {}

    // ------------------------------------------------------------------ icons
    public static class IconView extends View {
        public static final int GEAR = 0, CHECK = 1, CLOSE = 2, BACK = 3, PLAY = 4, STOP = 5, DOWNLOAD = 6,
                REFRESH = 7, KEYBOARD = 8, TERMINAL = 9, INFO = 10, CHEVRON = 11, PHONE = 12, CPU = 13,
                PALETTE = 14, UPDATE = 15, BOLT = 16, DOT = 17;

        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int type;
        private int color;

        public IconView(Context c, int type, int color) {
            super(c);
            this.type = type;
            this.color = color;
        }

        public void set(int type, int color) {
            this.type = type;
            this.color = color;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            float u = Math.min(w, h) / 24f;
            float cx = w / 2f;
            float cy = h / 2f;
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.2f * u);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            Path path = new Path();
            switch (type) {
                case CHECK:
                    path.moveTo(cx - 6f * u, cy + 0.5f * u);
                    path.lineTo(cx - 2f * u, cy + 4.5f * u);
                    path.lineTo(cx + 6.5f * u, cy - 4.5f * u);
                    c.drawPath(path, p);
                    break;
                case CLOSE:
                    c.drawLine(cx - 5f * u, cy - 5f * u, cx + 5f * u, cy + 5f * u, p);
                    c.drawLine(cx + 5f * u, cy - 5f * u, cx - 5f * u, cy + 5f * u, p);
                    break;
                case BACK:
                    c.drawLine(cx + 6f * u, cy, cx - 6f * u, cy, p);
                    path.moveTo(cx - 1f * u, cy - 5.5f * u);
                    path.lineTo(cx - 6.5f * u, cy);
                    path.lineTo(cx - 1f * u, cy + 5.5f * u);
                    c.drawPath(path, p);
                    break;
                case CHEVRON:
                    path.moveTo(cx - 2.5f * u, cy - 5.5f * u);
                    path.lineTo(cx + 3f * u, cy);
                    path.lineTo(cx - 2.5f * u, cy + 5.5f * u);
                    c.drawPath(path, p);
                    break;
                case GEAR:
                    c.drawCircle(cx, cy, 3.4f * u, p);
                    c.drawCircle(cx, cy, 7.2f * u, p);
                    for (int i = 0; i < 8; i++) {
                        double a = Math.PI * i / 4.0;
                        float x1 = cx + (float) Math.cos(a) * 7.2f * u;
                        float y1 = cy + (float) Math.sin(a) * 7.2f * u;
                        float x2 = cx + (float) Math.cos(a) * 10.4f * u;
                        float y2 = cy + (float) Math.sin(a) * 10.4f * u;
                        c.drawLine(x1, y1, x2, y2, p);
                    }
                    break;
                case PLAY:
                    p.setStyle(Paint.Style.FILL);
                    path.moveTo(cx - 4.5f * u, cy - 7f * u);
                    path.lineTo(cx + 7.5f * u, cy);
                    path.lineTo(cx - 4.5f * u, cy + 7f * u);
                    path.close();
                    c.drawPath(path, p);
                    break;
                case STOP:
                    p.setStyle(Paint.Style.FILL);
                    c.drawRoundRect(new RectF(cx - 6f * u, cy - 6f * u, cx + 6f * u, cy + 6f * u), 2f * u, 2f * u, p);
                    break;
                case DOWNLOAD:
                    c.drawLine(cx, cy - 8f * u, cx, cy + 4f * u, p);
                    path.moveTo(cx - 5f * u, cy - 1f * u);
                    path.lineTo(cx, cy + 4.5f * u);
                    path.lineTo(cx + 5f * u, cy - 1f * u);
                    c.drawPath(path, p);
                    c.drawLine(cx - 7f * u, cy + 8.5f * u, cx + 7f * u, cy + 8.5f * u, p);
                    break;
                case UPDATE:
                    c.drawLine(cx, cy + 8f * u, cx, cy - 4f * u, p);
                    path.moveTo(cx - 5f * u, cy + 1f * u);
                    path.lineTo(cx, cy - 4.5f * u);
                    path.lineTo(cx + 5f * u, cy + 1f * u);
                    c.drawPath(path, p);
                    c.drawLine(cx - 7f * u, cy - 8.5f * u, cx + 7f * u, cy - 8.5f * u, p);
                    break;
                case REFRESH:
                    c.drawArc(new RectF(cx - 7f * u, cy - 7f * u, cx + 7f * u, cy + 7f * u), -50f, 280f, false, p);
                    path.moveTo(cx + 3.5f * u, cy - 9f * u);
                    path.lineTo(cx + 6.5f * u, cy - 5.5f * u);
                    path.lineTo(cx + 2f * u, cy - 4f * u);
                    c.drawPath(path, p);
                    break;
                case KEYBOARD:
                    c.drawRoundRect(new RectF(cx - 10f * u, cy - 6f * u, cx + 10f * u, cy + 6f * u), 2.5f * u, 2.5f * u, p);
                    p.setStyle(Paint.Style.FILL);
                    for (int i = 0; i < 4; i++) c.drawCircle(cx - 6f * u + i * 4f * u, cy - 2f * u, 0.9f * u, p);
                    c.drawRect(cx - 5f * u, cy + 1.6f * u, cx + 5f * u, cy + 3f * u, p);
                    break;
                case TERMINAL:
                    path.moveTo(cx - 7f * u, cy - 5f * u);
                    path.lineTo(cx - 2f * u, cy);
                    path.lineTo(cx - 7f * u, cy + 5f * u);
                    c.drawPath(path, p);
                    c.drawLine(cx + 1f * u, cy + 6f * u, cx + 8f * u, cy + 6f * u, p);
                    break;
                case INFO:
                    c.drawCircle(cx, cy, 9f * u, p);
                    c.drawLine(cx, cy - 0.5f * u, cx, cy + 5f * u, p);
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx, cy - 4.5f * u, 1.3f * u, p);
                    break;
                case PHONE:
                    c.drawRoundRect(new RectF(cx - 5.5f * u, cy - 9.5f * u, cx + 5.5f * u, cy + 9.5f * u), 3f * u, 3f * u, p);
                    c.drawLine(cx - 1.5f * u, cy + 6.5f * u, cx + 1.5f * u, cy + 6.5f * u, p);
                    break;
                case CPU:
                    c.drawRoundRect(new RectF(cx - 5.5f * u, cy - 5.5f * u, cx + 5.5f * u, cy + 5.5f * u), 2f * u, 2f * u, p);
                    for (int i = -1; i <= 1; i++) {
                        c.drawLine(cx + i * 3.5f * u, cy - 9f * u, cx + i * 3.5f * u, cy - 5.5f * u, p);
                        c.drawLine(cx + i * 3.5f * u, cy + 5.5f * u, cx + i * 3.5f * u, cy + 9f * u, p);
                        c.drawLine(cx - 9f * u, cy + i * 3.5f * u, cx - 5.5f * u, cy + i * 3.5f * u, p);
                        c.drawLine(cx + 5.5f * u, cy + i * 3.5f * u, cx + 9f * u, cy + i * 3.5f * u, p);
                    }
                    break;
                case PALETTE:
                    c.drawCircle(cx, cy, 9f * u, p);
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx - 3.5f * u, cy - 2.5f * u, 1.5f * u, p);
                    c.drawCircle(cx + 1f * u, cy - 4.5f * u, 1.5f * u, p);
                    c.drawCircle(cx + 4.5f * u, cy - 0.5f * u, 1.5f * u, p);
                    c.drawCircle(cx - 2f * u, cy + 3f * u, 1.5f * u, p);
                    break;
                case BOLT:
                    p.setStyle(Paint.Style.FILL);
                    path.moveTo(cx + 2f * u, cy - 9f * u);
                    path.lineTo(cx - 5f * u, cy + 1.5f * u);
                    path.lineTo(cx - 0.5f * u, cy + 1.5f * u);
                    path.lineTo(cx - 2f * u, cy + 9f * u);
                    path.lineTo(cx + 5f * u, cy - 1.5f * u);
                    path.lineTo(cx + 0.5f * u, cy - 1.5f * u);
                    path.close();
                    c.drawPath(path, p);
                    break;
                default:
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx, cy, 3f * u, p);
                    break;
            }
        }
    }

    // ---------------------------------------------------------- wavy progress
    /** Material 3 Expressive style wavy progress. progress < 0 = indeterminate. */
    public static class WavyProgressView extends View {
        private final Paint wave = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float progress = -1f;
        private float phase;
        private ValueAnimator anim;
        private boolean animate = true;

        public WavyProgressView(Context c, int color, int trackColor) {
            super(c);
            wave.setColor(color);
            wave.setStyle(Paint.Style.STROKE);
            wave.setStrokeCap(Paint.Cap.ROUND);
            track.setColor(trackColor);
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeCap(Paint.Cap.ROUND);
        }

        public void setAnimate(boolean a) {
            animate = a;
        }

        public void setProgress(float p) {
            progress = p;
            invalidate();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (!animate) return;
            anim = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2));
            anim.setDuration(1100);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(a -> {
                phase = (Float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (anim != null) anim.cancel();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            float d = getResources().getDisplayMetrics().density;
            float sw = 4.5f * d;
            float amp = Math.min(h / 2f - sw, 3.2f * d);
            float wl = 24f * d;
            float mid = h / 2f;
            wave.setStrokeWidth(sw);
            track.setStrokeWidth(sw);
            float pad = sw / 2f;
            float split = progress < 0f ? w - pad : pad + (w - 2 * pad) * Math.max(0f, Math.min(1f, progress));
            if (split < w - pad) c.drawLine(split + 2f * d, mid, w - pad, mid, track);
            Path path = new Path();
            boolean first = true;
            for (float x = pad; x <= split; x += 2f) {
                float y = mid + amp * (float) Math.sin((x / wl) * 2.0 * Math.PI - phase);
                if (first) {
                    path.moveTo(x, y);
                    first = false;
                } else {
                    path.lineTo(x, y);
                }
            }
            if (!first) c.drawPath(path, wave);
        }
    }

    // ------------------------------------------------------------------ emblem
    /** App logo with a softly pulsing neon glow. */
    public static class EmblemView extends View {
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Bitmap logo;
        private int color;
        private float t;
        private ValueAnimator anim;
        private boolean animate = true;

        public EmblemView(Context c, Bitmap logo, int color) {
            super(c);
            this.logo = logo;
            this.color = color;
            ring.setStyle(Paint.Style.STROKE);
        }

        public void setColor(int c) {
            color = c;
            invalidate();
        }

        public void setAnimate(boolean a) {
            animate = a;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (!animate) return;
            anim = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2));
            anim.setDuration(3600);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(a -> {
                t = (Float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (anim != null) anim.cancel();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            float cx = w / 2f;
            float cy = h / 2f;
            float s = Math.min(w, h);
            float pulse = 0.5f + 0.5f * (float) Math.sin(t);
            float r = s * (0.50f + 0.04f * pulse);
            int a0 = Palette.withAlpha(color, 90 + (int) (50 * pulse));
            glow.setShader(new RadialGradient(cx, cy, r, new int[] {a0, Palette.withAlpha(color, 0)},
                    new float[] {0.25f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, glow);
            ring.setColor(Palette.withAlpha(color, 70));
            ring.setStrokeWidth(Math.max(1.5f, s * 0.012f));
            c.drawCircle(cx, cy, s * 0.40f, ring);
            if (logo != null) {
                float half = s * 0.36f;
                c.drawBitmap(logo, null, new RectF(cx - half, cy - half, cx + half, cy + half), bmp);
            }
        }
    }

    // ------------------------------------------------------------------ toggle
    public static class ToggleView extends View {
        public interface Listener {
            void changed(boolean on);
        }

        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean on;
        private float frac;
        private Listener listener;
        private final int onTrack, offTrack, onThumb, offThumb, outline;
        private ValueAnimator anim;

        public ToggleView(Context c, Palette pal, boolean initial) {
            super(c);
            onTrack = pal.primary;
            offTrack = pal.surfaceHighest;
            onThumb = pal.onPrimary;
            offThumb = pal.textDim;
            outline = pal.outline;
            on = initial;
            frac = initial ? 1f : 0f;
            setOnClickListener(v -> {
                setChecked(!on, true);
                if (listener != null) listener.changed(on);
            });
        }

        public void setListener(Listener l) {
            listener = l;
        }

        public boolean isChecked() {
            return on;
        }

        public void setChecked(boolean v, boolean animated) {
            on = v;
            if (!animated) {
                frac = v ? 1f : 0f;
                invalidate();
                return;
            }
            if (anim != null) anim.cancel();
            anim = ValueAnimator.ofFloat(frac, v ? 1f : 0f);
            anim.setDuration(180);
            anim.addUpdateListener(a -> {
                frac = (Float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            RectF r = new RectF(0, 0, w, h);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Palette.mix(offTrack, onTrack, frac));
            c.drawRoundRect(r, h / 2f, h / 2f, p);
            if (frac < 1f) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(getResources().getDisplayMetrics().density * 1.6f);
                p.setColor(Palette.withAlpha(outline, (int) (255 * (1f - frac))));
                float in = p.getStrokeWidth() / 2f;
                c.drawRoundRect(new RectF(in, in, w - in, h - in), h / 2f, h / 2f, p);
            }
            float rOff = h * 0.25f;
            float rOn = h * 0.38f;
            float rad = rOff + (rOn - rOff) * frac;
            float x0 = h / 2f;
            float x1 = w - h / 2f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(Palette.mix(offThumb, onThumb, frac));
            c.drawCircle(x0 + (x1 - x0) * frac, h / 2f, rad, p);
        }
    }

    // ------------------------------------------------------------------ slider
    public static class SliderView extends View {
        public interface Listener {
            void changed(int value, boolean fromUser);
        }

        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int min = 0;
        private int max = 100;
        private int step = 1;
        private int value;
        private Listener listener;
        private boolean rainbow;
        private final int active, inactive, thumb;

        public SliderView(Context c, Palette pal) {
            super(c);
            active = pal.primary;
            inactive = pal.surfaceHighest;
            thumb = pal.primary;
        }

        public void setRange(int min, int max, int step) {
            this.min = min;
            this.max = Math.max(min + 1, max);
            this.step = Math.max(1, step);
            invalidate();
        }

        public void setRainbow(boolean r) {
            rainbow = r;
            invalidate();
        }

        public void setValue(int v) {
            value = Math.max(min, Math.min(max, v));
            invalidate();
        }

        public int getValue() {
            return value;
        }

        public void setListener(Listener l) {
            listener = l;
        }

        @Override
        protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            float w = getWidth();
            float h = getHeight();
            float th = 14f * d;
            float pad = 14f * d;
            float top = h / 2f - th / 2f;
            RectF track = new RectF(pad, top, w - pad, top + th);
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            if (rainbow) {
                int[] cols = new int[7];
                for (int i = 0; i < 7; i++) cols[i] = Palette.hslToRgb(i * 60f, 1f, 0.55f);
                p.setShader(new LinearGradient(track.left, 0, track.right, 0, cols, null, Shader.TileMode.CLAMP));
                c.drawRoundRect(track, th / 2f, th / 2f, p);
                p.setShader(null);
            } else {
                p.setColor(inactive);
                c.drawRoundRect(track, th / 2f, th / 2f, p);
            }
            float f = (value - min) / (float) (max - min);
            float x = track.left + track.width() * f;
            if (!rainbow) {
                p.setColor(active);
                c.drawRoundRect(new RectF(track.left, top, Math.max(track.left + th, x), top + th), th / 2f, th / 2f, p);
            }
            p.setColor(Palette.withAlpha(0xFF000000, 60));
            c.drawRoundRect(new RectF(x - 3.5f * d, h / 2f - 15f * d + 1.5f * d, x + 3.5f * d, h / 2f + 15f * d + 1.5f * d), 3.5f * d, 3.5f * d, p);
            p.setColor(thumb);
            c.drawRoundRect(new RectF(x - 3.5f * d, h / 2f - 15f * d, x + 3.5f * d, h / 2f + 15f * d), 3.5f * d, 3.5f * d, p);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP) {
                float d = getResources().getDisplayMetrics().density;
                float pad = 14f * d;
                float f = (e.getX() - pad) / Math.max(1f, getWidth() - 2 * pad);
                f = Math.max(0f, Math.min(1f, f));
                int raw = min + Math.round(f * (max - min));
                int snapped = min + Math.round((raw - min) / (float) step) * step;
                snapped = Math.max(min, Math.min(max, snapped));
                if (snapped != value) {
                    value = snapped;
                    invalidate();
                    if (listener != null) listener.changed(value, true);
                }
            }
            return true;
        }
    }
}
