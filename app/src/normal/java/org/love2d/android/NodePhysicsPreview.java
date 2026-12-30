// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Diagram of literal parameters only; does not simulate the game or read runtime bodies. */
final class NodePhysicsPreview extends View {
    private final NodeGraph.Node[] sources;
    private final int offset;
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String[] values;

    NodePhysicsPreview(Activity activity, NodeGraph.Node[] sources, int offset) {
        super(activity);
        this.sources = sources;
        this.offset = offset;
    }

    void setValues(String[] draft) {
        values = draft.clone();
        invalidate();
    }

    private double number(int input) {
        int index = offset + input;
        if (values == null || sources[index] != null) return Double.NaN;
        try {
            double value = Double.parseDouble(values[index]);
            return Double.isFinite(value) ? value : Double.NaN;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth(), height = getHeight();
        if (width <= 0 || height <= 0) return;
        float cx = width / 2, cy = height / 2;
        brush.setStyle(Paint.Style.STROKE);
        brush.setStrokeWidth(dp(1));
        brush.setColor(Workspace.COLOR_BORDER);
        canvas.drawLine(dp(8), cy, width - dp(8), cy, brush);
        canvas.drawLine(cx, dp(8), cx, height - dp(8), brush);
        double a = number(0), b = number(1);
        if (!Double.isFinite(a) || !Double.isFinite(b)) {
            brush.setStyle(Paint.Style.FILL);
            brush.setColor(Workspace.COLOR_MUTED);
            brush.setTextSize(dp(11));
            brush.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(getContext().getString(R.string.cl_node_graphic_unavailable), cx, cy - dp(10), brush);
            return;
        }
        brush.setColor(Workspace.COLOR_FOLDER);
        brush.setStrokeWidth(dp(2));
        double largest = Math.max(Math.abs(a), Math.abs(b));
        if (largest > 0) {
            double nx = a / largest, ny = b / largest;
            double norm = Math.hypot(nx, ny);
            float radius = Math.max(1, Math.min(width, height) / 2 - dp(12));
            float dx = (float) (nx / norm * radius);
            float dy = (float) (ny / norm * radius);
            float ex = cx + dx, ey = cy + dy;
            canvas.drawLine(cx, cy, ex, ey, brush);
            float angle = (float) Math.atan2(dy, dx), head = dp(9);
            canvas.drawLine(ex, ey, ex - head * (float)Math.cos(angle - 0.45),
                    ey - head * (float)Math.sin(angle - 0.45), brush);
            canvas.drawLine(ex, ey, ex - head * (float)Math.cos(angle + 0.45),
                    ey - head * (float)Math.sin(angle + 0.45), brush);
        }
        brush.setStyle(Paint.Style.FILL);
        canvas.drawCircle(cx, cy, dp(3), brush);
        brush.setTextSize(dp(11));
        brush.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("X: " + values[offset] + "  Y: " + values[offset + 1], cx, height - dp(4), brush);
    }
    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
