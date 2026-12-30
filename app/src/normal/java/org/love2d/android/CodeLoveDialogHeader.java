// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared dialog header actions. A primary action is optional and never inferred. */
final class CodeLoveDialogHeader extends LinearLayout {
    final Action close, primary;

    CodeLoveDialogHeader(Context context, String title, int closeLabel,
                         int primaryKind, int primaryLabel, boolean primaryFirst) {
        super(context);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        TextView label = new TextView(context);
        label.setText(title);
        label.setTextSize(16);
        label.setTextColor(Workspace.COLOR_TEXT);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setMaxLines(2);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
        close = closeAction(context, closeLabel);
        primary = primaryKind < 0 ? null : new Action(context, primaryKind, primaryLabel, true);
        if (primary != null && primaryFirst) addAction(primary);
        addAction(close);
        if (primary != null && !primaryFirst) addAction(primary);
    }

    private void addAction(Action action) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(getContext(), 44), dp(getContext(), 44));
        params.leftMargin = dp(getContext(), 4);
        addView(action, params);
    }

    static Action closeAction(Context context, int label) {
        return new Action(context, WorkspaceIconView.CLOSE, label, false);
    }

    static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static final class Action extends FrameLayout {
        private final WorkspaceIconView icon;
        private final boolean primary;

        Action(Context context, int kind, int label, boolean primary) {
            super(context);
            this.primary = primary;
            icon = new WorkspaceIconView(context, kind, Workspace.COLOR_TEXT);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(icon, new FrameLayout.LayoutParams(dp(context, 20), dp(context, 20), Gravity.CENTER));
            setMinimumWidth(dp(context, 44));
            setMinimumHeight(dp(context, 44));
            setFocusable(true);
            setClickable(true);
            String description = context.getString(label);
            setContentDescription(description);
            if (android.os.Build.VERSION.SDK_INT >= 26) setTooltipText(description);
            setEnabled(true);
        }

        @Override public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            if (icon == null) return;
            icon.setAppearanceColor(!enabled ? Workspace.COLOR_MUTED : primary
                    ? Workspace.actionText(Workspace.COLOR_FOLDER) : Workspace.COLOR_TEXT);
            if (!primary) return;
            GradientDrawable background = new GradientDrawable();
            background.setColor(enabled ? Workspace.actionBackground(Workspace.COLOR_FOLDER) : Workspace.COLOR_FIELD);
            background.setCornerRadius(dp(getContext(), 8));
            if (!enabled) background.setStroke(Math.max(1, dp(getContext(), 1)), Workspace.COLOR_BORDER);
            setBackground(background);
        }
    }
}
