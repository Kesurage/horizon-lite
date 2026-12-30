// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

import java.math.BigDecimal;

/** Local, automatically fitted shape sample; not a simulation of the game canvas. */
final class NodeGraphicPreview extends View {
    // Default font size in the pinned LÖVE 12 runtime (logical game units).
    private static final float DEFAULT_FONT_SIZE = 13f;
    private final NodeGraph.Kind kind;
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.DashPathEffect guides =
            new android.graphics.DashPathEffect(new float[]{dp(3), dp(3)}, 0);
    private String[] values;
    private NodeGraph.GraphicViewport viewport;
    private NodeGraph.GraphicViewport.Visibility visibility;
    private NodeAssetPreview assetPreview;
    private double mediaX, mediaY, mediaAngle, mediaScale = 1;
    private boolean mediaAnimation;
    private int mediaWidth, mediaHeight;
    private int referenceWidth = NodeGraph.GraphicViewport.WIDTH;
    private int referenceHeight = NodeGraph.GraphicViewport.HEIGHT;
    private double viewHeight() { return (double) referenceHeight / referenceWidth; }
    void setReference(int width, int height) {
        referenceWidth = width;
        referenceHeight = height;
    }

    NodeGraphicPreview(Activity activity, NodeGraph.Node node) {
        super(activity);
        kind = node.kind;
        // Coordinate values and visibility are also available as accessible text.
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setValues(String[] values) {
        this.values = values;
        assetPreview = null;
        viewport = values == null ? null : new NodeGraph.GraphicViewport(kind, values, referenceWidth, referenceHeight);
        visibility = viewport == null ? NodeGraph.GraphicViewport.Visibility.UNAVAILABLE
                : viewport.visibility();
        invalidate();
    }

    void setMediaPreview(NodeAssetPreview source, String[] transform, boolean animation) {
        assetPreview = source;
        values = transform;
        viewport = null;
        mediaAnimation = animation;
        mediaWidth = mediaHeight = 0;
        if (transform == null || source == null) {
            visibility = NodeGraph.GraphicViewport.Visibility.UNAVAILABLE;
            invalidate();
            return;
        }
        try {
            mediaX = bounded(Double.parseDouble(transform[0]));
            mediaY = bounded(Double.parseDouble(transform[1]));
            mediaAngle = bounded(Double.parseDouble(transform[2]));
            mediaScale = bounded(Double.parseDouble(transform[3]));
            Bitmap image = source.previewBitmap();
            if (image == null || image.isRecycled() || !source.previewFramesValid()
                    || (animation && (source.previewFrameCount() <= 0 || source.previewFps() <= 0))) {
                visibility = NodeGraph.GraphicViewport.Visibility.UNAVAILABLE;
            } else {
                mediaWidth = animation ? source.previewFrameWidth() : source.previewSourceWidth();
                mediaHeight = animation ? source.previewFrameHeight() : source.previewSourceHeight();
                if (mediaWidth <= 0 || mediaHeight <= 0) {
                    visibility = NodeGraph.GraphicViewport.Visibility.UNAVAILABLE;
                } else {
                    double w = mediaWidth * mediaScale;
                    double h = mediaHeight * mediaScale;
                    double radians = Math.toRadians(mediaAngle);
                    double cos = Math.cos(radians), sin = Math.sin(radians);
                    double[] xs = {0, w * cos, -h * sin, w * cos - h * sin};
                    double[] ys = {0, w * sin, h * cos, w * sin + h * cos};
                    double minX = mediaX, maxX = mediaX, minY = mediaY, maxY = mediaY;
                    for (int i = 0; i < 4; i++) {
                        minX = Math.min(minX, mediaX + xs[i]);
                        maxX = Math.max(maxX, mediaX + xs[i]);
                        minY = Math.min(minY, mediaY + ys[i]);
                        maxY = Math.max(maxY, mediaY + ys[i]);
                    }
                    if (maxX <= 0 || maxY <= 0 || minX >= referenceWidth || minY >= referenceHeight) {
                        visibility = NodeGraph.GraphicViewport.Visibility.OUTSIDE;
                    } else if (minX >= 0 && minY >= 0
                            && maxX <= referenceWidth && maxY <= referenceHeight) {
                        visibility = NodeGraph.GraphicViewport.Visibility.INSIDE;
                    } else {
                        visibility = NodeGraph.GraphicViewport.Visibility.PARTIAL;
                    }
                }
            }
        } catch (RuntimeException e) {
            visibility = NodeGraph.GraphicViewport.Visibility.UNAVAILABLE;
        }
        invalidate();
    }

    boolean hasMediaSize() { return mediaWidth > 0 && mediaHeight > 0; }

    String mediaDimensions() {
        BigDecimal factor = BigDecimal.valueOf(Math.abs(mediaScale));
        return factor.multiply(BigDecimal.valueOf(mediaWidth)).stripTrailingZeros().toPlainString()
                + " × " + factor.multiply(BigDecimal.valueOf(mediaHeight)).stripTrailingZeros().toPlainString();
    }

    private static double bounded(double value) {
        return Double.isFinite(value) ? Math.max(-100000, Math.min(100000, value)) : 0;
    }

    int statusResource() {
        switch (visibility) {
            case INSIDE:
                return kind == NodeGraph.Kind.GRAPHICS_PRINT
                        ? R.string.cl_node_graphic_anchor_inside : R.string.cl_node_graphic_inside;
            case OUTSIDE:
                return kind == NodeGraph.Kind.GRAPHICS_PRINT
                        ? R.string.cl_node_graphic_anchor_outside : R.string.cl_node_graphic_outside;
            case PARTIAL: return R.string.cl_node_graphic_partial;
            default: return R.string.cl_node_graphic_unavailable;
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float margin = dp(4), topInset = dp(15), bottomInset = dp(14);
        float width = getWidth() - 2 * margin, height = getHeight() - topInset - bottomInset;
        if (width <= 0 || height <= 0) return;
        // Fit the selected reference screen into the view, never fit to the shape.
        float scale = Math.min(width, height / (float) viewHeight());
        float screenHeight = scale * (float) viewHeight();
        float left = margin + (width - scale) / 2, top = topInset + (height - screenHeight) / 2;
        float right = left + scale, bottom = top + screenHeight;
        brush.setStyle(Paint.Style.FILL);
        brush.setColor(Workspace.COLOR_OUTER);
        canvas.drawRect(left, top, right, bottom, brush);
        brush.setStyle(Paint.Style.STROKE);
        brush.setStrokeWidth(dp(1));
        brush.setColor(Workspace.COLOR_BORDER);
        // Bound grid density for large reference sizes.
        int step = Math.max(100, ((Math.max(referenceWidth, referenceHeight) + 1199) / 1200) * 100);
        for (int grid = step; grid < referenceWidth; grid += step) {
            float x = left + scale * grid / referenceWidth;
            canvas.drawLine(x, top, x, bottom, brush);
        }
        for (int grid = step; grid < referenceHeight; grid += step) {
            float y = top + scale * grid / referenceWidth;
            canvas.drawLine(left, y, right, y, brush);
        }

        canvas.save();
        canvas.clipRect(left, top, right, bottom);
        if (assetPreview != null && visibility != NodeGraph.GraphicViewport.Visibility.UNAVAILABLE) {
            drawMedia(canvas, left, top, scale / referenceWidth);
        } else if (viewport != null && visibility != NodeGraph.GraphicViewport.Visibility.UNAVAILABLE) {
            drawShape(canvas, left, top, scale);
        }
        canvas.restore();

        brush.setStyle(Paint.Style.STROKE);
        brush.setStrokeWidth(dp(1));
        brush.setColor(Workspace.COLOR_MUTED);
        canvas.drawRect(left, top, right, bottom, brush);
        brush.setStyle(Paint.Style.FILL);
        brush.setTextSize(dp(9));
        // One label per corner row; narrow portrait references must not overlap axis labels.
        brush.setTextAlign(Paint.Align.LEFT);
        canvas.drawText("0,0", Math.min(left, getWidth() - margin - brush.measureText("0,0")),
                top - dp(3), brush);
        String end = referenceWidth + "," + referenceHeight;
        float endLeft = Math.max(margin, right - brush.measureText(end));
        canvas.drawText(end, endLeft, bottom + dp(10), brush);
    }

    private void drawMedia(Canvas canvas, float left, float top, float unitScale) {
        Bitmap image = assetPreview.previewBitmap();
        if (image == null || image.isRecycled() || mediaWidth <= 0 || mediaHeight <= 0) return;
        float x = left + (float) (mediaX * unitScale);
        float y = top + (float) (mediaY * unitScale);
        double magnitude = Math.abs(mediaScale);
        if (magnitude <= 0) return;
        Rect source = new Rect(0, 0, image.getWidth(), image.getHeight());
        if (mediaAnimation) {
            int cols = assetPreview.previewSourceWidth() / assetPreview.previewFrameWidth();
            int index = assetPreview.previewFrameAt((int) ((SystemClock.uptimeMillis()
                    * assetPreview.previewFps() / 1000.0) % assetPreview.previewFrameCount()));
            int col = index % cols, row = index / cols;
            int sw = assetPreview.previewSourceWidth(), sh = assetPreview.previewSourceHeight();
            int fw = assetPreview.previewFrameWidth(), fh = assetPreview.previewFrameHeight();
            int x1 = (int) ((long) col * fw * image.getWidth() / sw);
            int y1 = (int) ((long) row * fh * image.getHeight() / sh);
            int x2 = (int) ((long) (col + 1) * fw * image.getWidth() / sw);
            int y2 = (int) ((long) (row + 1) * fh * image.getHeight() / sh);
            source.set(x1, y1, Math.min(image.getWidth(), Math.max(x1 + 1, x2)),
                    Math.min(image.getHeight(), Math.max(y1 + 1, y2)));
        }
        float width = (float) (mediaWidth * magnitude * unitScale);
        float height = (float) (mediaHeight * magnitude * unitScale);
        RectF destination = new RectF(x, y, x + width, y + height);
        canvas.save();
        canvas.rotate((float) mediaAngle, x, y);
        if (mediaScale < 0) canvas.scale(-1, -1, x, y);
        brush.setStyle(Paint.Style.FILL);
        brush.setFilterBitmap(false);
        canvas.drawBitmap(image, source, destination, brush);
        canvas.restore();
        if (mediaAnimation && isShown() && hasWindowFocus()
                && getWindowVisibility() == VISIBLE) postInvalidateDelayed(33);
    }

    private void drawShape(Canvas canvas, float left, float top, float scale) {
        boolean anchorVisible = viewport.x >= 0 && viewport.x < 1
                && viewport.y >= 0 && viewport.y < viewHeight();
        boolean text = kind == NodeGraph.Kind.GRAPHICS_PRINT;
        if (visibility == NodeGraph.GraphicViewport.Visibility.OUTSIDE && !text) return;
        // A negative text anchor can still leave illustrative text visible inside the clip.
        if (text && (viewport.x >= 1 || viewport.y >= viewHeight()
                || viewport.x < -4 || viewport.y < -4)) return;
        // An offscreen rectangle anchor is not needed; its bounds are clipped below.
        boolean useAnchor = anchorVisible || (kind != NodeGraph.Kind.GRAPHICS_RECTANGLE
                && kind != NodeGraph.Kind.PHYSICS_BODY);
        float x = useAnchor ? left + (float) (viewport.x * scale) : left;
        float y = useAnchor ? top + (float) (viewport.y * scale) : top;
        if (anchorVisible) {
            brush.setStyle(Paint.Style.STROKE);
            brush.setStrokeWidth(dp(1));
            brush.setColor(Workspace.COLOR_FOLDER);
            brush.setPathEffect(guides);
            canvas.drawLine(left, y, x, y, brush);
            canvas.drawLine(x, top, x, y, brush);
            brush.setPathEffect(null);
        }
        brush.setStyle(Paint.Style.FILL);
        brush.setColor(Workspace.COLOR_FOLDER);
        if (kind == NodeGraph.Kind.GRAPHICS_RECTANGLE || kind == NodeGraph.Kind.PHYSICS_BODY) {
            // Clip normalized rectangle bounds before converting to float, including huge dimensions.
            float x1 = left + (float) (Math.max(0, Math.min(1, viewport.minX)) * scale);
            float y1 = top + (float) (Math.max(0, Math.min(viewHeight(), viewport.minY)) * scale);
            float x2 = left + (float) (Math.max(0, Math.min(1, viewport.maxX)) * scale);
            float y2 = top + (float) (Math.max(0, Math.min(viewHeight(), viewport.maxY)) * scale);
            if (kind == NodeGraph.Kind.PHYSICS_BODY) {
                // Clip each actual edge, rather than adding a false collision edge at the screen border.
                brush.setColor("true".equals(values[4]) ? Workspace.COLOR_FOLDER : Workspace.COLOR_MUTED);
                brush.setStrokeWidth(dp(1.5f));
                if (viewport.minX >= 0) canvas.drawLine(x1, y1, x1, y2, brush);
                if (viewport.maxX <= 1) canvas.drawLine(x2, y1, x2, y2, brush);
                if (viewport.minY >= 0) canvas.drawLine(x1, y1, x2, y1, brush);
                if (viewport.maxY <= viewHeight()) canvas.drawLine(x1, y2, x2, y2, brush);
            } else canvas.drawRect(x1, y1, x2, y2, brush);
        } else if (kind == NodeGraph.Kind.GRAPHICS_CIRCLE) {
            canvas.drawCircle(x, y, (float) (viewport.radius * scale), brush);
        } else if (kind == NodeGraph.Kind.GRAPHICS_LINE) {
            float ex = left + (float) (viewport.endX * scale), ey = top + (float) (viewport.endY * scale);
            brush.setStrokeWidth(dp(2));
            canvas.drawLine(x, y, ex, ey, brush);
            canvas.drawCircle(ex, ey, dp(2), brush);
        } else {
            // Use the same logical-unit scale as the shapes. The Android font
            // remains illustrative; print has explicit newlines, not automatic wrapping.
            canvas.save();
            canvas.translate(x, y);
            float unitScale = scale / referenceWidth;
            canvas.scale(unitScale, unitScale);
            brush.setTextSize(DEFAULT_FONT_SIZE);
            brush.setTextAlign(Paint.Align.LEFT);
            Paint.FontMetrics metrics = brush.getFontMetrics();
            float baseline = -metrics.ascent;
            float lineHeight = metrics.descent - metrics.ascent + metrics.leading;
            for (String line : values[0].split("\n", -1)) {
                canvas.drawText(line, 0, baseline, brush);
                baseline += lineHeight;
            }
            canvas.restore();
        }
        if (anchorVisible) {
            brush.setColor(Workspace.COLOR_TEXT);
            canvas.drawCircle(x, y, dp(2), brush);
        }
    }
    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
