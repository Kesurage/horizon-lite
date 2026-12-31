// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.os.SystemClock;
import android.view.ScaleGestureDetector;
import android.view.View;
import java.util.List;

final class NodeEditorCanvas extends View {
    private final Activity activity;
    private final NodeEditorView editor;
    private final NodeEditorPresentation ui;
    NodeGraph.Node selected, pending;
    NodeGraph.Annotation selectedAnnotation;
    /** Node geometry in canvas units (1 unit = 1dp at 100 %). Wider nodes keep titles readable. */
    static final float W = 168f, H = 64f, PORT_Y = 46f, DATA_STEP = 36f;
    static final float MIN_ZOOM = 0.25f, MAX_ZOOM = 2.5f;
    private int barInset;

    private boolean hasParameterRow(NodeGraph.Kind kind) {
        return kind.input || kind.hasNamedParameter();
    }

    private float dataY(NodeGraph.Node node, int port) {
        return PORT_Y + DATA_STEP * (port + (hasParameterRow(node.kind) ? 1 : 0));
    }

    private float outputY(NodeGraph.Kind kind, int port) {
        if (kind == NodeGraph.Kind.UPDATE && kind.isDataOutput(port)) return PORT_Y + DATA_STEP;
        if (!kind.isFlow()) return PORT_Y;
        int row = port == 0 ? kind.executionOutputCount() - 1 : port - 1;
        return PORT_Y + DATA_STEP * (1 + kind.inputCount() + row);
    }

    float height(NodeGraph.Kind kind) {
        if (kind == NodeGraph.Kind.UPDATE) return outputY(kind, kind.dataOutputPort()) + 18f;
        if (kind.isFlow()) return outputY(kind, 0) + 18f;
        int count = kind.inputCount();
        return count == 0 ? H : Math.max(H,
                PORT_Y + DATA_STEP * (count - 1 + (hasParameterRow(kind) ? 1 : 0)) + 18f);
    }

    float height(NodeGraph.Node node) {
        return height(node.kind);
    }

    private int pendingOutput;
    private final class InputHit {
        final NodeGraph.Node node;
        final int port;
        InputHit(NodeGraph.Node node, int port) { this.node = node; this.port = port; }
    }
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path line = new Path();
    private final RectF rect = new RectF();
    private final ScaleGestureDetector pinch;
    private float zoom = 1f, offsetX, offsetY, lastX, lastY, startX, startY;
    private boolean panning, connecting, moved, multiTouch, editingTap;
    private NodeGraph.Node drag;
    private NodeGraph.Annotation dragAnnotation;
    // LuaNodeEditor-style creation: long-press (or double-tap) an empty spot
    // of the canvas to open the node catalog right there.
    private boolean longPressArmed, longPressFired;
    private float longPressX, longPressY, lastEmptyTapX, lastEmptyTapY;
    private long lastEmptyTapUp;
    private final Runnable longPress;
    private List<NodeGraph.Node> dragMembers = java.util.Collections.emptyList();

    NodeEditorCanvas(Activity activity, NodeEditorView editor, NodeEditorPresentation ui) {
        super(activity);
        this.activity = activity;
        this.editor = editor;
        this.ui = ui;
        longPress = () -> {
            if (!longPressArmed) return;
            longPressFired = true;
            longPressArmed = false;
            if (editor.currentGraph() == null) return;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            openCatalogAt(worldX(longPressX), worldY(longPressY));
        };
        pinch = new ScaleGestureDetector(activity, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                float next = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * detector.getScaleFactor()));
                float ratio = next / zoom;
                float x = detector.getFocusX(), y = detector.getFocusY();
                offsetX = x - (x - offsetX) * ratio;
                offsetY = y - (y - offsetY) * ratio;
                zoom = next;
                editor.updateZoom();
                invalidate();
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
    }

    float zoom() { return zoom; }

    private float scale() { return getResources().getDisplayMetrics().density * zoom; }
    float worldX(float px) { return (px - offsetX) / scale(); }
    float worldY(float py) { return (py - offsetY) / scale(); }

    void center(NodeGraph.Node n) {
        offsetX = getWidth() / 2f - (n.x + W / 2f) * scale();
        offsetY = getHeight() / 2f - (n.y + height(n) / 2f) * scale();
        invalidate();
    }

    /** Zooms around the canvas centre (toolbar + / - buttons). */
    void zoomBy(float factor) {
        editor.dismissInlineEditor();
        float next = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * factor));
        if (next == zoom) return;
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float worldCx = (cx - offsetX) / scale();
        float worldCy = (cy - offsetY) / scale();
        zoom = next;
        offsetX = cx - worldCx * scale();
        offsetY = cy - worldCy * scale();
        editor.updateZoom();
        invalidate();
    }

    /** Height of the bottom bar in pixels: fit-to-screen keeps that strip free. */
    void setBarInset(int px) {
        barInset = Math.max(0, px);
    }

    private boolean fitPending;

    /** Fits every node on screen; waits for a layout when the canvas has no size yet. */
    void fitToContent() {
        editor.dismissInlineEditor();
        if (getWidth() <= 0 || getHeight() <= 0) {
            fitPending = true;
            invalidate();
            return;
        }
        NodeGraph graph = editor.currentGraph();
        if (graph == null || (graph.nodes().isEmpty() && graph.annotations().isEmpty())) {
            zoom = 1f;
            offsetX = ui.dp(16);
            offsetY = ui.dp(16);
        } else {
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (NodeGraph.Node n : graph.nodes()) {
                minX = Math.min(minX, n.x); minY = Math.min(minY, n.y);
                maxX = Math.max(maxX, n.x + W); maxY = Math.max(maxY, n.y + height(n));
            }
            for (NodeGraph.Annotation a : graph.annotations()) {
                minX = Math.min(minX, a.x); minY = Math.min(minY, a.y);
                maxX = Math.max(maxX, a.x + a.width); maxY = Math.max(maxY, a.y + a.height);
            }
            float pad = ui.dp(24);
            float availableW = Math.max(ui.dp(100), getWidth() - pad * 2);
            float availableH = Math.max(ui.dp(100), getHeight() - barInset - pad * 2);
            // Never zoom in past 100 % for a tiny diagram: nodes keep their natural size.
            zoom = Math.max(MIN_ZOOM, Math.min(1f,
                    Math.min(availableW / Math.max(1, maxX - minX), availableH / Math.max(1, maxY - minY))));
            float cx = (minX + maxX) / 2f, cy = (minY + maxY) / 2f;
            offsetX = getWidth() / 2f - cx * scale();
            offsetY = (getHeight() - barInset) / 2f - cy * scale();
        }
        fitPending = false;
        editor.updateZoom();
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (fitPending) fitToContent();
    }

    /** Node captions depend on resources and connections; rebuild them only when the graph changes. */
    private final java.util.IdentityHashMap<NodeGraph.Node, String> titleCache = new java.util.IdentityHashMap<>();
    private final java.util.IdentityHashMap<NodeGraph.Node, String[]> labelCache = new java.util.IdentityHashMap<>();

    void labelsChanged() {
        titleCache.clear();
        labelCache.clear();
    }

    private String title(NodeGraph.Node n) {
        String t = titleCache.get(n);
        if (t == null) { t = ui.nodeTitle(n.kind); titleCache.put(n, t); }
        return t;
    }

    void reset() {
        editor.dismissInlineEditor();
        zoom = 1f;
        offsetX = offsetY = 0f;
        drag = null;
        dragAnnotation = null;
        dragMembers = java.util.Collections.emptyList();
        panning = connecting = moved = multiTouch = editingTap = false;
        editor.updateZoom();
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float step = 22f * scale();
        float sx = (offsetX % step + step) % step;
        float sy = (offsetY % step + step) % step;
        paint.setColor(Workspace.COLOR_BORDER);
        paint.setStyle(Paint.Style.FILL);
        float dot = Math.max(1f, ui.dp(1) * 0.8f);
        // Dots only while they are still dots (sub-pixel at low zoom): one cheap pass, no objects.
        for (float y = sy; y < getHeight() - barInset; y += step)
            for (float x = sx; x < getWidth(); x += step)
                c.drawCircle(x, y, dot, paint);
        if (editor.currentGraph() == null) return;
        // Visible world rectangle: nodes outside it are not drawn at all.
        float sc = scale();
        float left = -offsetX / sc - W, top = -offsetY / sc - 200f;
        float right = (getWidth() - offsetX) / sc + W, bottom = (getHeight() - barInset - offsetY) / sc + 200f;
        c.save();
        c.translate(offsetX, offsetY);
        c.scale(sc, sc);
        c.clipRect(left, top, right, bottom);
        for (NodeGraph.Annotation annotation : editor.currentGraph().annotations())
            if (annotation.x + annotation.width >= left && annotation.x <= right
                    && annotation.y + annotation.height >= top && annotation.y <= bottom)
                drawAnnotation(c, annotation);
        for (NodeGraph.Node n : editor.currentGraph().nodes()) {
            if (n.x + W < left || n.x > right || n.y + height(n) < top || n.y > bottom) continue;
            for (int port = 0; port < n.kind.executionOutputCount(); port++) {
                NodeGraph.Node target = n.executionTarget(port);
                if (target != null) edge(c, n.x + W, n.y + outputY(n.kind, port),
                        target.x, target.y + PORT_Y, Workspace.COLOR_MUTED);
            }
            for (int i = 0; i < n.kind.inputCount(); i++) {
                NodeGraph.Node source = n.dataSource(i);
                if (source != null) edge(c, source.x + W, source.y + outputY(source.kind, source.kind.dataOutputPort()), n.x, n.y + dataY(n, i), ui.dataColor());
            }
        }
        if (pending != null && connecting)
            edge(c, pending.x + W, pending.y + outputY(pending.kind, pendingOutput), worldX(lastX), worldY(lastY),
                    pending.kind.isDataOutput(pendingOutput) ? ui.dataColor() : Workspace.COLOR_FOLDER);
        for (NodeGraph.Node n : editor.currentGraph().nodes()) {
            if (n.x + W < left || n.x > right || n.y + height(n) < top || n.y > bottom) continue;
            drawNode(c, n);
        }
        c.restore();
    }

    private void drawAnnotation(Canvas c, NodeGraph.Annotation annotation) {
        float x = annotation.x, y = annotation.y;
        rect.set(x, y, x + annotation.width, y + annotation.height);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor((Workspace.COLOR_FOLDER & 0x00ffffff) | 0x12000000);
        c.drawRoundRect(rect, 9, 9, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(annotation == selectedAnnotation ? 2f : 1f);
        paint.setColor(annotation == selectedAnnotation ? Workspace.COLOR_FOLDER : Workspace.COLOR_MUTED);
        c.drawRoundRect(rect, 9, 9, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(13);
        paint.setColor(Workspace.COLOR_FOLDER);
        c.save();
        c.clipRect(x + 8, y + 4, x + annotation.width - 8, y + 29);
        String title = annotation.text.split("\\n", 2)[0];
        c.drawText(title, x + 10, y + 20, paint);
        c.restore();
        paint.setTypeface(Typeface.DEFAULT);
    }

    private NodeGraph.Annotation hitAnnotation(float x, float y) {
        List<NodeGraph.Annotation> items = editor.currentGraph().annotations();
        for (int i = items.size() - 1; i >= 0; i--) {
            NodeGraph.Annotation annotation = items.get(i);
            if (x >= annotation.x && x <= annotation.x + annotation.width
                    && y >= annotation.y && y <= annotation.y + 30f)
                return annotation;
        }
        return null;
    }

    private final android.graphics.Rect textBounds = new android.graphics.Rect();

    /** Clips a caption to the node width with a real ellipsis, measured once per title. */
    private String ellipsis(String text) {
        float available = W - 24f;
        if (paint.measureText(text) <= available) return text;
        int end = paint.breakText(text, true, available - paint.measureText("…"), null);
        return end > 0 ? text.substring(0, end) + "…" : "…";
    }

    private void edge(Canvas c, float x1, float y1, float x2, float y2, int color) {
        float bend = Math.max(32, Math.abs(x2 - x1) * 0.45f);
        line.reset();
        line.moveTo(x1, y1);
        line.cubicTo(x1 + bend, y1, x2 - bend, y2, x2, y2);
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.4f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        c.drawPath(line, paint);
    }

    private void drawNode(Canvas c, NodeGraph.Node n) {
        float x = n.x, y = n.y;
        int accent = ui.categoryColor(n.kind.category);
        float height = height(n);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Workspace.COLOR_PANEL);
        rect.set(x, y, x + W, y + height);
        c.drawRoundRect(rect, 9, 9, paint);
        // Tint only the header (rounded top, square bottom) without clipPath,
        // which is very slow on phone GPUs. Same look, two rectangles.
        int header = (accent & 0x00FFFFFF) | (Workspace.isLightTheme() ? 0x22000000 : 0x33000000);
        rect.set(x, y, x + W, y + 28);
        paint.setColor(header);
        c.drawRoundRect(rect, 9, 9, paint);
        paint.setColor(header);
        c.drawRect(x, y + 14, x + W, y + 28, paint);
        paint.setColor(accent);
        c.drawRect(x, y + 14, x + 4, y + 28, paint);
        rect.set(x + 1, y + 1, x + 13, y + 27);
        paint.setColor(accent);
        c.drawRoundRect(rect, 6, 6, paint);
        c.drawRect(x + 6, y + 14, x + 13, y + 27, paint);
        paint.setColor(header);
        c.drawRect(x + 8, y + 14, x + W, y + 28, paint);
        paint.setColor(n == selected ? Workspace.COLOR_FOLDER : Workspace.COLOR_BORDER);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(n == selected ? 1.6f : 1f);
        c.drawRoundRect(rect, 9, 9, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(12.5f);
        paint.setColor(accent);
        c.save();
        c.clipRect(x + 16, y, x + W - 6, y + 28);
        c.drawText(ellipsis(title(n)), x + 17, y + 18, paint);
        c.restore();
        paint.setTypeface(Typeface.DEFAULT);
        paint.setColor(Workspace.COLOR_MUTED);
        paint.setTextSize(10.5f);
        if (n.kind.inputCount() == 0 || hasParameterRow(n.kind)) {
            String detail = n.kind.category == NodeGraph.Category.GRAPHICS && n.kind.isValue()
                    ? n.kind.title + "()"
                    : n.kind.isValue() || n.kind.hasNamedParameter() ? n.text()
                    : activity.getString(n.kind.input ? R.string.cl_node_action : R.string.cl_node_event);
            c.save();
            c.clipRect(x + 10, y + 28, x + W - 10, y + 58);
            if (n.kind == NodeGraph.Kind.SET_TABLE) {
                int count = n.properties().size();
                String summary = " · " + activity.getResources().getQuantityString(
                        R.plurals.cl_node_properties, count, count);
                float available = W - 28 - paint.measureText(summary);
                if (paint.measureText(detail) > available) {
                    int end = paint.breakText(detail, true, Math.max(0, available - paint.measureText("…")), null);
                    detail = detail.substring(0, end) + "…";
                }
                detail += summary;
            } else if (n.kind.isVariable() || n.kind.isTypedTableOperation())
                detail += " · " + ui.valueTypeLabel(n.kind.variableType());
            c.drawText(detail.replace('\n', ' ').replace('\r', ' ').replace('\t', ' '),
                    x + 11, y + 43, paint);
            c.restore();
            if (n == selected && n.kind.parameterType != null && n.kind != NodeGraph.Kind.PRINT
                    && !n.kind.isColor()) drawEditableMarker(c, x + W - 10, y + 42);
        }
        for (int i = 0; i < n.kind.inputCount(); i++) {
            NodeGraph.Node source = n.dataSource(i);
            String value = source == null ? n.inputText(i)
                    : source.kind == NodeGraph.Kind.UPDATE ? "dt"
                        : source.kind.hasNamedParameter() ? source.text() : ui.nodeTitle(source.kind);
            String[] labels = labelCache.get(n);
            if (labels == null || labels.length != n.kind.inputCount()) {
                labels = new String[n.kind.inputCount()];
                labelCache.put(n, labels);
            }
            String label = labels[i];
            if (label == null || source != null) {
                label = ui.inputLabel(n, i) + ": " + value;
                if (source == null) labels[i] = label;
            }
            float rowY = dataY(n, i);
            // Drawing a port changes the paint to stroke; labels must always be filled.
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(ui.dataColor());
            c.save();
            c.clipRect(x + 10, y + rowY - 14, x + W - 10, y + rowY + 10);
            c.drawText(label.replace('\n', ' ').replace('\r', ' ').replace('\t', ' '),
                    x + 11, y + rowY, paint);
            c.restore();
            if (n == selected && source == null && !n.kind.isColor())
                drawEditableMarker(c, x + W - 10, y + rowY - 2);
            port(c, x, y + rowY, source != null, false, ui.dataColor());
        }
        if (n.kind.input)
            executionPort(c, x, y + PORT_Y, editor.currentGraph().hasExecutionInput(n), false);
        if (n.kind.isValue())
            port(c, x + W, y + PORT_Y, editor.currentGraph().hasDataConsumers(n), n == pending, ui.dataColor());
        else for (int output = 0; output < n.kind.executionOutputCount(); output++) {
            float rowY = outputY(n.kind, output);
            if (n.kind.isFlow()) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Workspace.COLOR_MUTED);
                paint.setTextAlign(Paint.Align.RIGHT);
                c.save();
                c.clipRect(x + 9, y + rowY - 14, x + W - 9, y + rowY + 10);
                c.drawText(ui.executionLabel(n.kind, output), x + W - 11, y + rowY, paint);
                c.restore();
                paint.setTextAlign(Paint.Align.LEFT);
            }
            executionPort(c, x + W, y + rowY, n.executionTarget(output) != null,
                    n == pending && pendingOutput == output);
        }
        if (n.kind == NodeGraph.Kind.UPDATE) {
            float rowY = outputY(n.kind, n.kind.dataOutputPort());
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(ui.dataColor());
            paint.setTextAlign(Paint.Align.RIGHT);
            c.drawText("dt", x + W - 11, y + rowY, paint);
            paint.setTextAlign(Paint.Align.LEFT);
            port(c, x + W, y + rowY, editor.currentGraph().hasDataConsumers(n),
                    n == pending && pendingOutput == n.kind.dataOutputPort(), ui.dataColor());
        }
        if (n.kind.isColor()) NodeEditorPresentation.drawColorSwatch(c, paint, x + W - 40, y + 34,
                x + W - 12, y + 48, n.previewColor());
    }

    private void executionPort(Canvas c, float x, float y, boolean linked, boolean active) {
        line.reset();
        line.moveTo(x - 4.5f, y - 5f);
        line.lineTo(x + 5.5f, y);
        line.lineTo(x - 4.5f, y + 5f);
        line.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(linked || active ? Workspace.COLOR_TEXT : Workspace.COLOR_OUTER);
        c.drawPath(line, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.3f);
        paint.setColor(active ? Workspace.COLOR_FOLDER : Workspace.COLOR_MUTED);
        c.drawPath(line, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void port(Canvas c, float x, float y, boolean linked, boolean active, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Workspace.COLOR_OUTER);
        c.drawCircle(x, y, 6f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.3f);
        paint.setColor(active ? Workspace.COLOR_FOLDER : color);
        c.drawCircle(x, y, 6f, paint);
        if (linked || active) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(active ? Workspace.COLOR_FOLDER : Workspace.COLOR_TEXT);
            c.drawCircle(x, y, 2.8f, paint);
        }
    }


    private int hitEditableParameter(NodeGraph.Node node, float x, float y) {
        if (node.kind.isColor() || x < node.x + 12 || x > node.x + W - 12) return -2;
        for (int i = 0; i < node.kind.inputCount(); i++)
            if (node.dataSource(i) == null && Math.abs(y - node.y - dataY(node, i)) <= 12f)
                return i;
        if (node.kind.parameterType != null && node.kind != NodeGraph.Kind.PRINT
                && Math.abs(y - node.y - PORT_Y) <= 12f) return -1;
        return -2;
    }

    private void drawEditableMarker(Canvas canvas, float x, float y) {
        paint.setColor(Workspace.COLOR_FOLDER);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f);
        // Closed pencil silhouette, with a distinct tip and cap.
        Path pencil = line;
        pencil.reset();
        pencil.moveTo(x - 5, y + 4);
        pencil.lineTo(x - 4, y);
        pencil.lineTo(x + 1, y - 5);
        pencil.lineTo(x + 4, y - 2);
        pencil.lineTo(x - 1, y + 3);
        pencil.close();
        canvas.drawPath(pencil, paint);
        canvas.drawLine(x - 0.5f, y - 3.5f, x + 2.5f, y - 0.5f, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private InputHit hitInput(float x, float y) {
        if (editor.currentGraph() == null || pending == null) return null;
        List<NodeGraph.Node> nodes = editor.currentGraph().nodes();
        float radius = Math.max(14, ui.dp(26) / scale());
        for (int i = nodes.size() - 1; i >= 0; i--) {
            NodeGraph.Node n = nodes.get(i);
            if (pending.kind.isDataOutput(pendingOutput)) {
                for (int port = 0; port < n.kind.inputCount(); port++)
                    if (Math.abs(y - n.y - dataY(n, port)) <= Math.min(18, radius)
                            && Math.hypot(x - n.x, y - n.y - dataY(n, port)) <= radius)
                        return new InputHit(n, port);
            } else if (n.kind.input && Math.abs(y - n.y - PORT_Y) <= Math.min(18, radius)
                    && Math.hypot(x - n.x, y - n.y - PORT_Y) <= radius) return new InputHit(n, -1);
        }
        return null;
    }

    private InputHit hitOutput(float x, float y) {
        List<NodeGraph.Node> nodes = editor.currentGraph().nodes();
        float radius = Math.max(14, ui.dp(26) / scale());
        for (int i = nodes.size() - 1; i >= 0; i--) {
            NodeGraph.Node n = nodes.get(i);
            int count = n.kind.outputCount();
            for (int port = 0; port < count; port++) {
                float dy = y - n.y - outputY(n.kind, port);
                if (Math.abs(dy) <= Math.min(18, radius)
                        && Math.hypot(x - n.x - W, dy) <= radius) return new InputHit(n, port);
            }
        }
        return null;
    }

    private NodeGraph.Node hitNode(float x, float y) {
        List<NodeGraph.Node> nodes = editor.currentGraph().nodes();
        for (int i = nodes.size() - 1; i >= 0; i--) {
            NodeGraph.Node n = nodes.get(i);
            if (x >= n.x && x <= n.x + W && y >= n.y && y <= n.y + height(n)) return n;
        }
        return null;
    }

    private void finishConnection(InputHit target) {
        if (pending != null && target != null) {
            boolean linked = pending.kind.isDataOutput(pendingOutput) ? editor.currentGraph().connectData(pending, target.node, target.port)
                    : editor.currentGraph().connect(pending, target.node, pendingOutput);
            if (!linked) CodeLoveNotice.show(activity, R.string.cl_node_invalid_connection);
        }
        pending = null;
        connecting = false;
        editor.refreshContent();
    }

    private void cancelLongPressGesture() {
        longPressArmed = false;
        removeCallbacks(longPress);
    }

    /** Opens the full catalog; the chosen node lands where the user tapped. */
    private void openCatalogAt(float worldX, float worldY) {
        final float x = worldX, y = worldY;
        post(() -> {
            if (editor.currentGraph() == null || !editor.canOpenNodeDialog()) return;
            editor.showCatalog(null, 0, x, y);
        });
    }

    private void armLongPress(float x, float y) {
        cancelLongPressGesture();
        longPressArmed = true;
        longPressFired = false;
        longPressX = x;
        longPressY = y;
        postDelayed(longPress, 450);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (editor.currentGraph() == null || !editor.isLandscapeAvailable()) return false;
        pinch.onTouchEvent(e);
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                startX = lastX = x; startY = lastY = y;
                panning = connecting = moved = multiTouch = editingTap = false;
                drag = null;
                dragAnnotation = null;
                dragMembers = java.util.Collections.emptyList();
                selectedAnnotation = null;
                float wx = worldX(x), wy = worldY(y);
                InputHit input = hitInput(wx, wy);
                InputHit output = hitOutput(wx, wy);
                if (pending != null && input != null) finishConnection(input);
                else if (output != null) {
                    selected = pending = output.node;
                    pendingOutput = output.port;
                    connecting = true;
                } else {
                    pending = null;
                    NodeGraph.Node previouslySelected = selected;
                    selected = drag = hitNode(wx, wy);
                    editingTap = drag != null && drag == previouslySelected;
                    if (drag == null) {
                        selectedAnnotation = dragAnnotation = hitAnnotation(wx, wy);
                        if (dragAnnotation != null) dragMembers = editor.currentGraph().members(dragAnnotation);
                    }
                    panning = drag == null && dragAnnotation == null;
                    if (drag == null && dragAnnotation == null && output == null) armLongPress(x, y);
                }
                editor.refreshContent();
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                cancelLongPressGesture();
                multiTouch = true;
                drag = pending = null;
                dragAnnotation = null;
                dragMembers = java.util.Collections.emptyList();
                connecting = panning = false;
                editor.refreshContent();
                break;
            case MotionEvent.ACTION_MOVE:
                if (!multiTouch && e.getPointerCount() == 1 && !pinch.isInProgress()) {
                    float dx = x - lastX, dy = y - lastY;
                    if (Math.abs(x - startX) + Math.abs(y - startY) > ui.dp(4)) {
                        moved = true;
                        cancelLongPressGesture();
                    }
                    if (!connecting && drag != null && moved) {
                        editor.currentGraph().move(drag, drag.x + dx / scale(), drag.y + dy / scale());
                        if (!editor.wasDirty() && editor.currentGraph().isDirty()) editor.updateSaveState();
                    }
                    else if (!connecting && dragAnnotation != null) {
                        editor.currentGraph().moveAnnotation(dragAnnotation, dragAnnotation.x + dx / scale(),
                                dragAnnotation.y + dy / scale(), dragMembers);
                        if (!editor.wasDirty() && editor.currentGraph().isDirty()) editor.updateSaveState();
                    }
                    else if (panning) { offsetX += dx; offsetY += dy; }
                    lastX = x; lastY = y;
                    invalidate();
                }
                break;
            case MotionEvent.ACTION_UP:
                cancelLongPressGesture();
                if (!longPressFired && panning && !connecting && !moved && !multiTouch
                        && drag == null && dragAnnotation == null) {
                    long now = SystemClock.uptimeMillis();
                    boolean doubleTap = now - lastEmptyTapUp < 350
                            && Math.hypot(x - lastEmptyTapX, y - lastEmptyTapY) < ui.dp(48);
                    lastEmptyTapUp = now;
                    lastEmptyTapX = x;
                    lastEmptyTapY = y;
                    if (doubleTap) {
                        lastEmptyTapUp = 0;
                        openCatalogAt(worldX(x), worldY(y));
                    }
                }
                longPressFired = false;
                if (!connecting && editingTap && !moved && !multiTouch && drag != null) {
                    NodeGraph.Node node = drag;
                    int port = hitEditableParameter(node, worldX(x), worldY(y));
                    if (port != -2) {
                        NodeGraph current = editor.currentGraph();
                        float left = node.x * scale() + offsetX + ui.dp(8);
                        post(() -> editor.editInline(current, node, port, left, y));
                    }
                }
                if (connecting) {
                    InputHit target = hitInput(worldX(x), worldY(y));
                    if (target != null) finishConnection(target);
                    else if (moved) {
                        NodeGraph.Node source = pending;
                        int sourceOutput = pendingOutput;
                        float dropX = worldX(x), dropY = worldY(y);
                        pending = null;
                        if (source != null && x >= 0 && y >= 0 && x < getWidth() && y < getHeight()
                                && hitNode(dropX, dropY) == null) {
                            final NodeGraph current = editor.currentGraph();
                            post(() -> {
                                if (editor.currentGraph() == current && editor.canOpenNodeDialog())
                                    editor.showCatalog(source, sourceOutput, dropX, dropY);
                            });
                        }
                    }
                }
                drag = null;
                dragAnnotation = null;
                dragMembers = java.util.Collections.emptyList();
                panning = connecting = multiTouch = false;
                getParent().requestDisallowInterceptTouchEvent(false);
                editor.refreshContent();
                break;
            case MotionEvent.ACTION_CANCEL:
                cancelLongPressGesture();
                drag = pending = null;
                dragAnnotation = null;
                dragMembers = java.util.Collections.emptyList();
                panning = connecting = multiTouch = false;
                getParent().requestDisallowInterceptTouchEvent(false);
                editor.refreshContent();
                break;
            default: break;
        }
        return true;
    }
}
