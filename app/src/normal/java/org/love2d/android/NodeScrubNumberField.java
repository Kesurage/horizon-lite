// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.widget.EditText;

/** Tap to type; horizontal motion adjusts a detached numeric draft without opening the IME. */
final class NodeScrubNumberField extends EditText {
    private final Paint arrows = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int slop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
    private boolean scrubEnabled = true, tracking, dragging;
    private final boolean unitInterval;
    private float downX, downY;
    private String initial;

    NodeScrubNumberField(Activity activity) { this(activity, false); }

    NodeScrubNumberField(Activity activity, boolean unitInterval) {
        super(activity);
        this.unitInterval = unitInterval;
    }

    void setScrubEnabled(boolean enabled) {
        scrubEnabled = enabled;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!scrubEnabled) return;
        arrows.setColor(Workspace.COLOR_FOLDER);
        arrows.setStyle(Paint.Style.STROKE);
        arrows.setStrokeCap(Paint.Cap.ROUND);
        arrows.setStrokeWidth(dp(1.5f));
        float y = getHeight() / 2f + getScrollY();
        float left = getScrollX() + dp(12);
        float right = getScrollX() + getWidth() - dp(12);
        float d = dp(3);
        canvas.drawLine(left + d, y - d, left, y, arrows);
        canvas.drawLine(left, y, left + d, y + d, arrows);
        canvas.drawLine(right - d, y - d, right, y, arrows);
        canvas.drawLine(right, y, right - d, y + d, arrows);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!scrubEnabled && !tracking) return super.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                tracking = true;
                dragging = false;
                initial = getText().toString();
                downX = event.getRawX();
                downY = event.getRawY();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) return true;
                float dx = event.getRawX() - downX;
                float dy = event.getRawY() - downY;
                if (!dragging && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (dragging) {
                    // Leave enough room for all ten steps after Android's touch threshold.
                    long delta = unitInterval
                            ? Math.round(Math.copySign(Math.max(0f, Math.abs(dx) - slop), dx) / dp(12))
                            : Math.round(dx / getResources().getDisplayMetrics().density);
                    String adjusted = unitInterval ? NodeGraph.scrubUnit(initial, delta)
                            : NodeGraph.scrubNumber(initial, delta);
                    if (adjusted != null && !adjusted.contentEquals(getText())) setText(adjusted);
                }
                return true;
            case MotionEvent.ACTION_UP:
                boolean tap = tracking && !dragging
                        && Math.abs(event.getRawX() - downX) <= slop
                        && Math.abs(event.getRawY() - downY) <= slop;
                tracking = dragging = false;
                getParent().requestDisallowInterceptTouchEvent(false);
                if (tap) {
                    performClick();
                    requestFocus();
                    setSelection(length());
                    android.view.inputmethod.InputMethodManager ime =
                            (android.view.inputmethod.InputMethodManager) getContext().getSystemService(
                                    android.content.Context.INPUT_METHOD_SERVICE);
                    if (ime != null) ime.showSoftInput(this, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                }
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                if (tracking && dragging && !initial.contentEquals(getText())) setText(initial);
                tracking = dragging = false;
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            default: return true;
        }
    }
    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
