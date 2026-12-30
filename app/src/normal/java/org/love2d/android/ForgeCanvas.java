/*
 * horizons-lite — LoveForge scene canvas.
 *
 * Draws the scene's entities on a panning/zooming grid, lets the user drag
 * them with one finger, pinch to zoom, and tap to select. Everything is in
 * world coordinates; the canvas only owns the pan/zoom transform.
 *
 * Based on the CodeLove editor (GPL-3.0), part of horizons-lite.
 */

package org.love2d.android;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.HashMap;
import java.util.Map;

/** The LoveForge canvas: grid, entities, selection, pan and zoom. */
final class ForgeCanvas extends View {
    interface Host {
        ForgeScene scene();
        ForgeScene.Entity selected();
        void select(ForgeScene.Entity entity);
        /** Called after a drag so the properties panel can refresh. */
        void changed();
        /** Decoded project image, or null when unavailable. */
        Bitmap image(String path);
    }

    private final Host host;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;
    private final Map<String, Bitmap> imageCache = new HashMap<>();

    private float zoom = 1f;
    private float panX;
    private float panY;
    private float downRawX;
    private float downRawY;
    private float lastX;
    private float lastY;
    private boolean draggingEntity;
    private boolean draggingCanvas;
    private float grabOffsetX;
    private float grabOffsetY;

    ForgeCanvas(Context context, Host host) {
        super(context);
        this.host = host;
        setFocusable(true);
        text.setTextSize(28f);
        text.setColor(Color.WHITE);
        scaleDetector = new ScaleGestureDetector(context,
            new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector detector) {
                    float previous = zoom;
                    zoom = Math.max(0.25f, Math.min(4f, zoom * detector.getScaleFactor()));
                    // zoom around the pinch centre so the point under the
                    // fingers stays put
                    panX = detector.getFocusX() - (detector.getFocusX() - panX) * (zoom / previous);
                    panY = detector.getFocusY() - (detector.getFocusY() - panY) * (zoom / previous);
                    invalidate();
                    return true;
                }
            });
        gestureDetector = new GestureDetector(context,
            new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent event) {
                    return true;
                }

                @Override public boolean onSingleTapConfirmed(MotionEvent event) {
                    ForgeScene.Entity hit = hitTest(event.getX(), event.getY());
                    host.select(hit);
                    invalidate();
                    return true;
                }

                @Override public boolean onScroll(MotionEvent first, MotionEvent current,
                                                  float distanceX, float distanceY) {
                    if (!draggingEntity && !draggingCanvas) {
                        draggingCanvas = true;
                    }
                    return false;
                }
            });
    }

    float zoom() {
        return zoom;
    }

    void resetView() {
        zoom = 1f;
        panX = 0f;
        panY = 0f;
        invalidate();
    }

    void invalidateImages() {
        imageCache.clear();
    }

    // ------------------------------------------------------------- transforms

    private float toWorldX(float screenX) {
        return (screenX - panX) / zoom;
    }

    private float toWorldY(float screenY) {
        return (screenY - panY) / zoom;
    }

    private float toScreenX(float worldX) {
        return worldX * zoom + panX;
    }

    private float toScreenY(float worldY) {
        return worldY * zoom + panY;
    }

    private ForgeScene.Entity hitTest(float screenX, float screenY) {
        ForgeScene scene = host.scene();
        if (scene == null) return null;
        float worldX = toWorldX(screenX);
        float worldY = toWorldY(screenY);
        // topmost drawn entity wins: walk the draw order backwards
        java.util.List<ForgeScene.Entity> order = scene.drawOrder();
        for (int i = order.size() - 1; i >= 0; i--) {
            ForgeScene.Entity entity = order.get(i);
            if (entity.locked) continue;
            if (worldX >= entity.x && worldX <= entity.x + entity.w
                    && worldY >= entity.y && worldY <= entity.y + entity.h) {
                return entity;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ touch

    @Override public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                lastX = event.getRawX();
                lastY = event.getRawY();
                draggingEntity = false;
                draggingCanvas = false;
                ForgeScene.Entity hit = hitTest(event.getX(), event.getY());
                if (hit != null) {
                    host.select(hit);
                    draggingEntity = true;
                    grabOffsetX = toWorldX(event.getX()) - hit.x;
                    grabOffsetY = toWorldY(event.getY()) - hit.y;
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (scaleDetector.isInProgress()) return true;
                float dx = event.getRawX() - lastX;
                float dy = event.getRawY() - lastY;
                lastX = event.getRawX();
                lastY = event.getRawY();
                if (draggingEntity && host.selected() != null) {
                    ForgeScene.Entity entity = host.selected();
                    entity.x = toWorldX(event.getX()) - grabOffsetX;
                    entity.y = toWorldY(event.getY()) - grabOffsetY;
                    ForgeScene scene = host.scene();
                    int snap = scene == null ? 0 : scene.snap;
                    if (snap > 0) {
                        entity.x = Math.round(entity.x / snap) * (float) snap;
                        entity.y = Math.round(entity.y / snap) * (float) snap;
                    }
                    host.changed();
                    invalidate();
                } else if (!draggingEntity) {
                    panX += dx;
                    panY += dy;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                draggingEntity = false;
                draggingCanvas = false;
                return true;
            default:
                return true;
        }
    }

    // ------------------------------------------------------------------- draw

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        boolean light = Workspace.isLightTheme();
        ForgeScene scene = host.scene();
        if (scene != null && scene.background != null && !scene.background.isEmpty()) {
            canvas.drawColor(parseColor(scene.background));
        } else {
            canvas.drawColor(Workspace.COLOR_PANEL);
        }
        drawGrid(canvas, light);

        if (scene == null) return;
        for (ForgeScene.Entity entity : scene.drawOrder()) {
            drawEntity(canvas, entity, entity == host.selected());
        }
        if (scene.darkness > 0f) {
            // preview the scene's darkness level
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(Color.argb(Math.round(Math.min(0.95f, scene.darkness) * 255),
                0, 0, 0));
            canvas.drawRect(0f, 0f, getWidth(), getHeight(), fill);
        }
    }

    private void drawGrid(Canvas canvas, boolean light) {
        float step = 32f * zoom;
        if (step < 8f) step = 8f;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1f);
        stroke.setColor(light ? 0x22000000 : 0x22FFFFFF);
        float startX = panX % step;
        float startY = panY % step;
        for (float x = startX; x < getWidth(); x += step) {
            canvas.drawLine(x, 0, x, getHeight(), stroke);
        }
        for (float y = startY; y < getHeight(); y += step) {
            canvas.drawLine(0, y, getWidth(), y, stroke);
        }
        // world origin marker
        float originX = toScreenX(0f);
        float originY = toScreenY(0f);
        stroke.setStrokeWidth(2f);
        stroke.setColor(Workspace.COLOR_FOLDER);
        canvas.drawLine(originX - 12f, originY, originX + 12f, originY, stroke);
        canvas.drawLine(originX, originY - 12f, originX, originY + 12f, stroke);
    }

    private void drawEntity(Canvas canvas, ForgeScene.Entity entity, boolean selected) {
        float left = toScreenX(entity.x);
        float top = toScreenY(entity.y);
        float right = toScreenX(entity.x + entity.w);
        float bottom = toScreenY(entity.y + entity.h);
        RectF bounds = new RectF(left, top, right, bottom);
        int color = parseColor(entity.color);
        // hidden entities stay visible in the editor, faded
        int alpha = entity.visible ? 255 : 90;

        canvas.save();
        if (!entity.visible) canvas.saveLayerAlpha(0f, 0f, (float) getWidth(), (float) getHeight(), alpha);
        if (entity.rotation != 0f) {
            canvas.rotate(entity.rotation, bounds.centerX(), bounds.centerY());
        }

        boolean drewImage = false;
        if (ForgeScene.TYPE_IMAGE.equals(entity.type) && !entity.image.isEmpty()) {
            Bitmap bitmap = imageFor(entity.image);
            if (bitmap != null) {
                canvas.drawBitmap(bitmap, null, bounds, fill);
                drewImage = true;
            }
        }
        if (!drewImage) {
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(color);
            if (ForgeScene.TYPE_CIRCLE.equals(entity.type)) {
                canvas.drawOval(bounds, fill);
            } else {
                canvas.drawRect(bounds, fill);
            }
            if (ForgeScene.TYPE_IMAGE.equals(entity.type)) {
                text.setColor(Workspace.COLOR_TEXT);
                canvas.drawText(entity.image, left + 8f, top + 32f, text);
            }
        }
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(selected ? 3f : 1f);
        fill.setColor(selected ? Workspace.SHEET_GOLD : Color.argb(90, 255, 255, 255));
        if (ForgeScene.TYPE_CIRCLE.equals(entity.type)) {
            canvas.drawOval(bounds, fill);
        } else {
            canvas.drawRect(bounds, fill);
        }
        if (selected) {
            float handle = 10f;
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(Workspace.SHEET_GOLD);
            canvas.drawRect(left - handle / 2, top - handle / 2, left + handle / 2, top + handle / 2, fill);
            canvas.drawRect(right - handle / 2, top - handle / 2, right + handle / 2, top + handle / 2, fill);
            canvas.drawRect(left - handle / 2, bottom - handle / 2, left + handle / 2, bottom + handle / 2, fill);
            canvas.drawRect(right - handle / 2, bottom - handle / 2, right + handle / 2, bottom + handle / 2, fill);
        }
        text.setColor(Workspace.COLOR_MUTED);
        canvas.drawText(entity.name, left, top - 10f, text);
        if (entity.locked) {
            text.setColor(Workspace.SHEET_GOLD);
            canvas.drawText("[locked]", left, top - 28f, text);
        }
        if (!entity.visible) canvas.restore();
        canvas.restore();
    }

    private Bitmap imageFor(String path) {
        if (imageCache.containsKey(path)) return imageCache.get(path);
        Bitmap bitmap = null;
        try {
            bitmap = host.image(path);
        } catch (RuntimeException ignored) {
        }
        imageCache.put(path, bitmap);
        return bitmap;
    }

    private static int parseColor(String hex) {
        try {
            return Color.parseColor("#" + hex);
        } catch (IllegalArgumentException error) {
            return Workspace.COLOR_FOLDER;
        }
    }
}
