package org.love2d.android;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Sheet-style 3D surfaces (from the user's Picsart sheet, 864x1152):
 * smooth vertical gradients, a soft top sheen, hairline steel borders,
 * rounded corners — and no internal lines. Re-created for the new tree
 * after the external rebase dropped the original v0.8.0 HorizonsKit.
 */
final class HorizonsKit {

    private HorizonsKit() {
    }

    /** Solid 3D sheet panel: gradient + top sheen + border + 10dp radius. */
    static Drawable smoothPanel(int top, int bottom, int border) {
        return new SmoothPanel(top, bottom, border);
    }

    /** Sheet-style raised control: vertical micro-gradient + rim. */
    static Drawable smoothControl(int fillTop, int fillBottom, int rim, float radiusDp) {
        return new SmoothControl(fillTop, fillBottom, rim, radiusDp);
    }

    /** Flat OLED variant: true-black surface, hairline rim, sheen only. */
    static Drawable oledPanel(int border) {
        return new SmoothPanel(0xFF000000, 0xFF000000, border);
    }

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

    private static final class SmoothPanel extends Drawable {
        private final int top, bottom, border;
        private Paint paint;

        SmoothPanel(int top, int bottom, int border) {
            this.top = top;
            this.bottom = bottom;
            this.border = border;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect r = getBounds();
            if (r.isEmpty()) return;
            Paint p = ensurePaint();
            float rad = dp(10);
            RectF rf = new RectF(r);
            Path path = new Path();
            path.addRoundRect(rf, rad, rad, Path.Direction.CW);
            if (top != bottom) {
                p.setShader(new LinearGradient(0, r.top, 0, r.bottom,
                    top, bottom, Shader.TileMode.CLAMP));
            } else {
                p.setShader(null);
                p.setColor(top);
            }
            canvas.drawPath(path, p);
            // Top sheen: soft translucent band right under the top edge.
            p.setShader(null);
            p.setColor(0x1AFFFFFF);
            RectF sheen = new RectF(r.left + dp(1), r.top + dp(1),
                r.right - dp(1), r.top + dp(1) + dp(3));
            Path sheenPath = new Path();
            sheenPath.addRoundRect(sheen, rad * 0.7f, rad * 0.7f, Path.Direction.CW);
            canvas.drawPath(sheenPath, p);
            // Hairline border.
            p.setColor(border);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, dp(1)));
            canvas.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
        }

        private Paint ensurePaint() {
            if (paint == null) {
                paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            }
            return paint;
        }

        @Override
        public void setAlpha(int alpha) {
            ensurePaint().setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            ensurePaint().setColorFilter(filter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private static final class SmoothControl extends Drawable {
        private final int fillTop, fillBottom, rim;
        private final float radiusDp;
        private Paint paint;

        SmoothControl(int fillTop, int fillBottom, int rim, float radiusDp) {
            this.fillTop = fillTop;
            this.fillBottom = fillBottom;
            this.rim = rim;
            this.radiusDp = radiusDp;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect r = getBounds();
            if (r.isEmpty()) return;
            Paint p = ensurePaint();
            RectF rf = new RectF(r);
            Path path = new Path();
            path.addRoundRect(rf, dp(radiusDp), dp(radiusDp), Path.Direction.CW);
            if (fillTop != fillBottom) {
                p.setShader(new LinearGradient(0, r.top, 0, r.bottom,
                    fillTop, fillBottom, Shader.TileMode.CLAMP));
            } else {
                p.setShader(null);
                p.setColor(fillTop);
            }
            canvas.drawPath(path, p);
            p.setShader(null);
            p.setColor(rim);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, dp(0.8f)));
            canvas.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
        }

        private Paint ensurePaint() {
            if (paint == null) {
                paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            }
            return paint;
        }

        @Override
        public void setAlpha(int alpha) {
            ensurePaint().setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            ensurePaint().setColorFilter(filter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
