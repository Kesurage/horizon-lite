package org.love2d.android;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

/**
 * Mark-IV HUD kit v2 — path-based geometry. Plates are real cut-corner
 * polygons (octagon silhouettes with 45° bevels), filled with a subtle
 * top-light / bottom-shadow gradient for the machined 3D look, stroked with a
 * hairline border, and optionally crowned with amber corner brackets.
 *
 * Everything is static geometry: paths rebuild only when bounds change, no
 * masks, no shadow layers, nothing runs per-frame — cheap while scrolling.
 */
final class HorizonsKit {
    private HorizonsKit() {}

    /** Amber accent used across the HUD (matches Workspace.COLOR_FOLDER). */
    static final int AMBER = Workspace.COLOR_FOLDER;

    // ------------------------------------------------------------- plates

    /**
     * Chamfered plate. {@code chamferDp} is the 45° cut applied to every
     * corner; {@code brackets} adds amber L-shaped corner ticks.
     */
    static Drawable plate(int fill, float chamferDp, boolean border, boolean brackets) {
        return new PlateDrawable(fill, chamferDp, border, brackets);
    }

    /** Plate with an amber glow halo behind it (primary actions like Run). */
    static Drawable glowPlate(int fill, float chamferDp, boolean brackets) {
        return new GlowPlate(fill, chamferDp, brackets);
    }






    /** Segmented HUD bar: dark … dark | AMBER | dark … dark (footer strips). */
    static Drawable segmentedBar(int base, int accent) {
        return new SegmentedBar(base, accent);
    }

    /** Compatibility shim: old rounded box routed to plate geometry. */
    static Drawable box2(int color, int radiusDp, boolean border) {
        if (radiusDp >= 16) {
            android.graphics.drawable.GradientDrawable d =
                new android.graphics.drawable.GradientDrawable();
            d.setColor(color);
            d.setCornerRadius(dp(radiusDp));
            if (border) d.setStroke(Math.max(1, dp(0.8f)), Workspace.COLOR_BORDER);
            return d;
        }
        float cut = Math.max(2.5f, Math.min(9f, radiusDp * 0.6f));
        return plate(color, cut, border, false);
    }

    /** Machined corner rivets decal (sheet 0R.CORNER_RIVETS): four screws
     *  pinned to the view corners of any host panel. */
    static Drawable rivets(int rimColor) {
        return new CornerRivets(rimColor);
    }

    // --------------------------------------------------- smooth sheet panels
    //
    // The Picsart sheet (864x1152) panels: vertical navy gradient
    // #27333f -> #1e2732, ~10dp corners, steel border #141e27, a soft
    // light sheen arc under the top edge, and NO internal lines. These
    // builders replicate that solid 3D look and are fully re-appliable
    // on theme changes (no cached colors).

    /** Solid 3D sheet panel: gradient + top sheen + border + 10dp radius. */
    static Drawable smoothPanel(int top, int bottom, int border) {
        return new SmoothPanel(top, bottom, border);
    }

    /** Sheet panel with the light theme's flat fill (no gradient). */
    static Drawable smoothPanelFlat(int fill, int border) {
        return new SmoothPanel(fill, fill, border);
    }

    /** Sheet-style raised control: vertical micro-gradient, gold-tinted rim
     *  on the top-left, soft shadow edge bottom-right. For buttons/dials. */
    static Drawable smoothControl(int fillTop, int fillBottom, int rim, float radiusDp) {
        return new SmoothControl(fillTop, fillBottom, rim, radiusDp);
    }

    private static final class SmoothPanel extends Drawable {
        private final int top, bottom, border;
        private android.graphics.Paint paint;

        SmoothPanel(int top, int bottom, int border) {
            this.top = top;
            this.bottom = bottom;
            this.border = border;
        }

        private android.graphics.LinearGradient gradient() {
            return new android.graphics.LinearGradient(
                0f, getBounds().top, 0f, getBounds().bottom,
                new int[]{top, bottom},
                new float[]{0f, 1f},
                android.graphics.Shader.TileMode.CLAMP);
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect r = getBounds();
            if (r.isEmpty()) return;
            android.graphics.Paint p = ensurePaint();
            float rad = dp(10);
            android.graphics.Path path = roundRect(r, rad);
            p.setShader(gradient());
            canvas.drawPath(path, p);
            // Top sheen: brighter translucent band right under the top edge,
            // exactly like the sheet's bevel highlight (lum 90 vs 50).
            p.setShader(null);
            p.setColor(0x24FFFFFF);
            float sheen = Math.max(2f, dp(2));
            android.graphics.Path sheenPath = roundRect(
                new android.graphics.RectF(r.left + dp(1), r.top + dp(1),
                    r.right - dp(1), r.top + dp(1) + sheen * 2f), rad * 0.7f);
            canvas.drawPath(sheenPath, p);
            // Steel border.
            p.setColor(border);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, dp(1)));
            canvas.drawPath(path, p);
            p.setStyle(android.graphics.Paint.Style.FILL);
        }

        private android.graphics.Path roundRect(Object r, float rad) {
            android.graphics.RectF rf = r instanceof android.graphics.RectF
                ? (android.graphics.RectF) r
                : new android.graphics.RectF((android.graphics.Rect) r);
            // UI patch: clamp the radius to half the SHORTER side, like
            // PlateDrawable.rebuild() does. A 10dp radius on a panel that
            // is shorter or narrower than 20dp otherwise produces
            // self-intersecting corner arcs — the wobbly, misaligned panel
            // edges seen on thin rows and pills.
            float clamp = Math.min(rf.width(), rf.height()) / 2f;
            if (rad > clamp && clamp > 0f) rad = clamp;
            android.graphics.Path path = new android.graphics.Path();
            path.addRoundRect(rf, rad, rad, android.graphics.Path.Direction.CW);
            return path;
        }

        private android.graphics.Paint ensurePaint() {
            if (paint == null) {
                paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            }
            return paint;
        }

        @Override
        public void setAlpha(int alpha) {
            ensurePaint().setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter filter) {
            ensurePaint().setColorFilter(filter);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    private static final class SmoothControl extends Drawable {
        private final int fillTop, fillBottom, rim;
        private final float radiusDp;
        private android.graphics.Paint paint;

        SmoothControl(int fillTop, int fillBottom, int rim, float radiusDp) {
            this.fillTop = fillTop;
            this.fillBottom = fillBottom;
            this.rim = rim;
            this.radiusDp = radiusDp;
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect r = getBounds();
            if (r.isEmpty()) return;
            android.graphics.Paint p = ensurePaint();
            android.graphics.LinearGradient g = new android.graphics.LinearGradient(
                0f, r.top, 0f, r.bottom,
                new int[]{fillTop, fillBottom},
                new float[]{0f, 1f},
                android.graphics.Shader.TileMode.CLAMP);
            android.graphics.RectF rf = new android.graphics.RectF(r);
            android.graphics.Path path = new android.graphics.Path();
            path.addRoundRect(rf, dp(radiusDp), dp(radiusDp),
                android.graphics.Path.Direction.CW);
            p.setShader(g);
            canvas.drawPath(path, p);
            p.setShader(null);
            p.setColor(rim);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, dp(0.8f)));
            canvas.drawPath(path, p);
            p.setStyle(android.graphics.Paint.Style.FILL);
        }

        private android.graphics.Paint ensurePaint() {
            if (paint == null) {
                paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            }
            return paint;
        }

        @Override
        public void setAlpha(int alpha) {
            ensurePaint().setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter filter) {
            ensurePaint().setColorFilter(filter);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /** dp() that survives null/zero density on odd OEM ROMs. */
    static int dp(float value) {
        try {
            float d = android.content.res.Resources.getSystem()
                .getDisplayMetrics().density;
            if (d <= 0f) d = 2.5f;
            return Math.round(value * d);
        } catch (Throwable t) {
            return Math.round(value * 2.5f);
        }
    }

    // ------------------------------------------------------ PlateDrawable

    private static class PlateDrawable extends Drawable {
        final int fill;
        final float chamfer;
        final boolean border, brackets;
        final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint bevelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint bracketPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path path;
        // UI patch: the chamfer actually used by rebuild() for THIS bounds.
        // draw()'s bevel lines used the raw chamfer while rebuild() clamps
        // it against the panel size — on small panels the lines started
        // outside the corner arcs and crossed the border curve ("panel
        // lines a bit off"). Keep the applied value here so every stroke
        // follows the same corner geometry as the path.
        float chamferApplied;

        PlateDrawable(int fill, float chamferDp, boolean border, boolean brackets) {
            this.fill = fill;
            this.chamfer = dp(chamferDp);
            this.border = border;
            this.brackets = brackets;
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(Math.max(1f, dp(0.8f)));
            strokePaint.setColor(Workspace.COLOR_BORDER);
            bevelPaint.setStyle(Paint.Style.STROKE);
            bevelPaint.setStrokeWidth(dp(1));
            bracketPaint.setStyle(Paint.Style.STROKE);
            bracketPaint.setStrokeWidth(dp(1.6f));
            bracketPaint.setColor(AMBER);
            bracketPaint.setStrokeCap(Paint.Cap.ROUND);
        }

        void rebuild(Rect b) {
            if (b.width() <= 0 || b.height() <= 0) return; // not laid out yet
            path = new Path();
            float c = Math.min(chamfer, Math.min(b.width(), b.height()) / 2.5f);
            chamferApplied = c;
            path.moveTo(b.left + c, b.top);
            path.lineTo(b.right - c, b.top);
            path.lineTo(b.right, b.top + c);
            path.lineTo(b.right, b.bottom - c);
            path.lineTo(b.right - c, b.bottom);
            path.lineTo(b.left + c, b.bottom);
            path.lineTo(b.left, b.bottom - c);
            path.lineTo(b.left, b.top + c);
            path.close();
            int top = mix(fill, Color.WHITE, 0.10f);
            int bottom = mix(fill, Color.BLACK, 0.16f);
            fillPaint.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                new int[]{top, fill, bottom},
                new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            if (path == null) rebuild(b);
            if (path == null) return; // zero-size layout: nothing to draw yet
            try {
                if (fill != 0x00000000) canvas.drawPath(path, fillPaint);
                if (border) canvas.drawPath(path, strokePaint);
                // 3D bevel: light top edge, dark bottom edge (clipped).
                if (fill != 0x00000000 && b.height() > dp(8)) {
                    int save = canvas.save();
                    canvas.clipPath(path);
                    bevelPaint.setColor(mix(fill, Color.WHITE, 0.22f));
                    canvas.drawLine(b.left + chamferApplied, b.top + dp(0.5f),
                        b.right - chamferApplied, b.top + dp(0.5f), bevelPaint);
                    bevelPaint.setColor(mix(fill, Color.BLACK, 0.30f));
                    canvas.drawLine(b.left + chamferApplied, b.bottom - dp(0.5f),
                        b.right - chamferApplied, b.bottom - dp(0.5f), bevelPaint);
                    canvas.restoreToCount(save);
                }
                if (brackets) drawBrackets(canvas, b);
            } catch (Throwable ignored) {
                // GPU/driver edge case: degrade to a plain rect fill instead
                // of crashing the whole app.
                canvas.drawRect(b, fillPaint);
            }
        }

        void drawBrackets(Canvas canvas, Rect b) {
            float len = dp(9), inset = dp(4);
            float l = b.left + inset, r = b.right - inset;
            float t = b.top + inset, bt = b.bottom - inset;
            // top-left
            canvas.drawLine(l, t, l + len, t, bracketPaint);
            canvas.drawLine(l, t, l, t + len, bracketPaint);
            // top-right
            canvas.drawLine(r - len, t, r, t, bracketPaint);
            canvas.drawLine(r, t, r, t + len, bracketPaint);
            // bottom-right
            canvas.drawLine(r, bt - len, r, bt, bracketPaint);
            canvas.drawLine(r - len, bt, r, bt, bracketPaint);
            // bottom-left
            canvas.drawLine(l, bt - len, l, bt, bracketPaint);
            canvas.drawLine(l + len, bt, l, bt, bracketPaint);
        }

        @Override
        protected boolean onStateChange(int[] state) { return false; }

        @Override
        public boolean isStateful() { return false; }

        @Override
        public int getOpacity() { return PixelFormat.TRANSLUCENT; }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            fillPaint.setColorFilter(cf);
        }
    }

    /** Plate with a soft accent-colored halo behind the plate body. */
    private static final class GlowPlate extends PlateDrawable {
        final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        GlowPlate(int fill, float chamferDp, boolean brackets) {
            super(fill, chamferDp, true, brackets);
            haloPaint.setStyle(Paint.Style.STROKE);
            haloPaint.setStrokeWidth(dp(6));
            haloPaint.setColor(Workspace.SHEET_ACCENT_HALO);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            if (path == null) rebuild(b);
            canvas.drawPath(path, haloPaint);
            super.draw(canvas);
        }
    }


    /** Dark bar with a glowing amber center segment (sprite sheet
     *  02.TOP_STATUS_BAR): soft halo behind the bright core, hairline end
     *  ticks. */
    private static final class SegmentedBar extends Drawable {
        final int base, accent;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);

        SegmentedBar(int base, int accent) {
            this.base = base;
            this.accent = accent;
            halo.setStyle(Paint.Style.STROKE);
            halo.setStrokeWidth(dp(5));
            halo.setColor(Workspace.SHEET_ACCENT_HALO);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            float h = Math.max(dp(2), b.height());
            paint.setColor(base);
            float gap = dp(3);
            float[] weights = {0.30f, 0.14f, 0.12f, 0.14f, 0.30f};
            float x = b.left;
            float total = b.width() - gap * (weights.length - 1);
            for (int i = 0; i < weights.length; i++) {
                float w = total * weights[i];
                if (i == 2) {
                    // Glow: soft stroked frame around the bright core segment.
                    canvas.drawRect(x - dp(2), b.top, x + w + dp(2),
                        b.top + h, halo);
                    paint.setColor(accent);
                } else {
                    paint.setColor(base);
                }
                canvas.drawRect(x, b.top, x + w, b.top + h, paint);
                x += w + gap;
            }
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public void setAlpha(int a) { paint.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
    }



    /** Four corner rivets: filled metal dot with a slotted line through it,
     *  matching the sheet's machined fastener sprites. */
    private static final class CornerRivets extends Drawable {
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint slot = new Paint(Paint.ANTI_ALIAS_FLAG);

        CornerRivets(int rimColor) {
            fill.setColor(0x66E6EDF5);
            rim.setColor(rimColor);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(dp(1));
            slot.setColor(0x592A2E36);
            slot.setStrokeWidth(dp(0.8f));
            slot.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float r = dp(2.2f), in = dp(6);
            rivet(canvas, b.left + in, b.top + in, r);
            rivet(canvas, b.right - in, b.top + in, r);
            rivet(canvas, b.left + in, b.bottom - in, r);
            rivet(canvas, b.right - in, b.bottom - in, r);
        }

        private void rivet(Canvas c, float x, float y, float r) {
            c.drawCircle(x, y, r, fill);
            c.drawCircle(x, y, r, rim);
            c.drawLine(x - r * 0.6f, y, x + r * 0.6f, y, slot);
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public void setAlpha(int a) { fill.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { fill.setColorFilter(cf); }
    }

    private static int mix(int a, int b, float t) {
        int ar = (a >>> 16) & 0xFF, ag = (a >>> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >>> 16) & 0xFF, bg = (b >>> 8) & 0xFF, bb = b & 0xFF;
        int r = Math.round(ar + (br - ar) * t);
        int g = Math.round(ag + (bg - ag) * t);
        int bl = Math.round(ab + (bb - ab) * t);
        return (a & 0xFF000000) | (r << 16) | (g << 8) | bl;
    }

    /** Quick helper: attach press feedback (HUD sink + spring). */
    static void hudPress(View v) {
        v.setOnTouchListener((View view, android.view.MotionEvent event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    view.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90).start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f).setDuration(200)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.4f))
                        .start();
                    break;
            }
            return false;
        });
    }

    // ----------------------------------------------------------- animations
    // Machine assembly: the view arrives folded (translated + scaled) and
    // unfolds into place; dissolving reverses before removal/dismiss.
    // One-shot animators only — no repeating work, no battery cost.

    /** Panel assembles into place: slide up + unfold from 92% + fade. */
    static void assembleIn(View v, long delayMs) {
        v.setAlpha(0f);
        v.setScaleX(0.92f);
        v.setScaleY(0.92f);
        v.setTranslationY(dp(14));
        v.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
            .setDuration(240).setStartDelay(delayMs)
            .setInterpolator(new android.view.animation.DecelerateInterpolator(1.35f))
            .start();
    }

    /** Content block slides in from its edge (used for bubbles / rows). */
    static void slideIn(View v, boolean fromLeft, long delayMs) {
        v.setAlpha(0f);
        v.setTranslationX(fromLeft ? dp(-18) : dp(18));
        v.animate().alpha(1f).translationX(0f)
            .setDuration(210).setStartDelay(delayMs)
            .setInterpolator(new android.view.animation.DecelerateInterpolator(1.4f))
            .start();
    }

    /** Play button "charging" pulse: quick overshoot settle, no repeat. */
    static void chargePulse(View v) {
        v.animate().scaleX(1.15f).scaleY(1.15f).setDuration(90)
            .setInterpolator(new android.view.animation.AccelerateInterpolator())
            .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(220)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.8f)).start())
            .start();
    }

    /** Press feedback: sink slightly while pressed (called from touch). */
    static void pressSink(View v, boolean pressed) {
        v.animate().scaleX(pressed ? 0.96f : 1f).scaleY(pressed ? 0.96f : 1f)
            .setDuration(pressed ? 70 : 180)
            .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f))
            .start();
    }

    /** Disassembly: fold out before the dialog actually dismisses. */
    static void disassemble(View v, Runnable after) {
        v.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).translationY(dp(10))
            .setDuration(170)
            .setInterpolator(new android.view.animation.AccelerateInterpolator(1.3f))
            .withEndAction(after)
            .start();
    }

    // ----------------------------------------------------------- utilities

    /** Micro-caps HUD label ("SYS:ONLINE // …") helper text params. */
    static void microCaps(android.widget.TextView v, int color) {
        v.setTextSize(8);
        v.setLetterSpacing(0.22f);
        v.setTypeface(android.graphics.Typeface.MONOSPACE);
        v.setTextColor(color);
    }

}
