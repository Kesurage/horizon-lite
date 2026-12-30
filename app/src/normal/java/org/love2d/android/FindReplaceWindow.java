/*
 * horizons-lite — floating FIND & REPLACE window.
 *
 * A separate surface from the editor's find bar: two fields (the code to
 * find and what to replace it with), Replace, Replace All, a case toggle
 * and a live match counter. The window is draggable so it never has to sit
 * on top of the code being edited, and it keeps its own typing focus —
 * opening it never moves the caret in the document.
 *
 * Based on the CodeLove editor (GPL-3.0), part of horizons-lite.
 */

package org.love2d.android;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import java.util.ArrayList;

/** Draggable find & replace panel that floats above the editor. */
final class FindReplaceWindow {
    private final Activity activity;
    private final RelativeLayout root;
    private final CodeEditor editor;
    private final FrameLayout panel;
    private final LinearLayout body;
    private final EditText findField;
    private final EditText replaceField;
    private final TextView count;
    private final TextView status;
    private final TextView caseButton;
    private boolean caseSensitive;
    private boolean collapsed;

    FindReplaceWindow(Activity activity, RelativeLayout root, CodeEditor editor) {
        this.activity = activity;
        this.root = root;
        this.editor = editor;

        panel = new FrameLayout(activity);
        panel.setBackground(roundRect(Workspace.COLOR_PANEL, Workspace.COLOR_BORDER, 12));
        panel.setElevation(dp(10));
        panel.setClickable(true);
        panel.setVisibility(View.GONE);

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        panel.addView(column, new FrameLayout.LayoutParams(-1, -2));

        // ---- title bar: drag handle, title, collapse, close ---------------
        LinearLayout titleBar = new LinearLayout(activity);
        titleBar.setOrientation(LinearLayout.HORIZONTAL);
        titleBar.setGravity(Gravity.CENTER_VERTICAL);
        titleBar.setPadding(dp(10), dp(8), dp(6), dp(8));
        titleBar.setBackground(roundRect(Workspace.SHEET_CONTROL_TOP, 0, 0));
        titleBar.addView(label("\u2261", 15, Workspace.COLOR_FOLDER, Typeface.create(Typeface.DEFAULT, Typeface.BOLD)),
            new LinearLayout.LayoutParams(-2, -2));
        titleBar.addView(label("  FIND / REPLACE", 11, Workspace.COLOR_TEXT, Typeface.create(Typeface.DEFAULT, Typeface.BOLD)),
            new LinearLayout.LayoutParams(0, -2, 1f));
        TextView collapse = label("\u2212", 16, Workspace.COLOR_MUTED, Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        collapse.setPadding(dp(8), dp(2), dp(8), dp(2));
        collapse.setOnClickListener(v -> setCollapsed(!collapsed));
        titleBar.addView(collapse, new LinearLayout.LayoutParams(-2, -2));
        TextView close = label("\u2715", 13, Workspace.COLOR_MUTED, Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        close.setPadding(dp(8), dp(2), dp(8), dp(2));
        close.setOnClickListener(v -> hide());
        titleBar.addView(close, new LinearLayout.LayoutParams(-2, -2));
        titleBar.setOnTouchListener(new DragListener());
        column.addView(titleBar, new LinearLayout.LayoutParams(-1, -2));

        // ---- body: two fields + actions -----------------------------------
        body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(10), dp(10), dp(10), dp(10));
        column.addView(body, new LinearLayout.LayoutParams(-1, -2));

        body.addView(label("FIND", 9, Workspace.COLOR_MUTED, Typeface.create(Typeface.DEFAULT, Typeface.BOLD)),
            new LinearLayout.LayoutParams(-2, -2));
        findField = field("code to find");
        body.addView(findField, new LinearLayout.LayoutParams(-1, -2));

        body.addView(label("REPLACE WITH", 9, Workspace.COLOR_MUTED, Typeface.create(Typeface.DEFAULT, Typeface.BOLD)),
            new LinearLayout.LayoutParams(-2, -2));
        replaceField = field("replacement");
        body.addView(replaceField, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(-1, -2);
        actionsLp.topMargin = dp(8);
        body.addView(actions, actionsLp);

        caseButton = button("Aa", Workspace.SHEET_GOLD);
        caseButton.setOnClickListener(v -> {
            caseSensitive = !caseSensitive;
            caseButton.setTextColor(caseSensitive
                ? Workspace.COLOR_TEXT : Workspace.COLOR_MUTED);
            updateCount();
            refocus();
        });
        actions.addView(caseButton, new LinearLayout.LayoutParams(-2, -2));

        TextView replace = button("REPLACE", Workspace.SHEET_GOLD);
        replace.setOnClickListener(v -> replaceOne());
        LinearLayout.LayoutParams replaceLp = new LinearLayout.LayoutParams(-2, -2);
        replaceLp.leftMargin = dp(6);
        actions.addView(replace, replaceLp);

        TextView replaceAll = button("REPLACE ALL", Workspace.SHEET_GOLD);
        replaceAll.setOnClickListener(v -> replaceAll());
        LinearLayout.LayoutParams allLp = new LinearLayout.LayoutParams(-2, -2);
        allLp.leftMargin = dp(6);
        actions.addView(replaceAll, allLp);

        LinearLayout counterRow = new LinearLayout(activity);
        counterRow.setOrientation(LinearLayout.HORIZONTAL);
        counterRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams counterLp = new LinearLayout.LayoutParams(-1, -2);
        counterLp.topMargin = dp(6);
        body.addView(counterRow, counterLp);
        count = label("0 matches", 10, Workspace.COLOR_MUTED, Typeface.MONOSPACE);
        counterRow.addView(count, new LinearLayout.LayoutParams(0, -2, 1f));
        status = label("", 10, Workspace.COLOR_FOLDER, Typeface.MONOSPACE);
        counterRow.addView(status, new LinearLayout.LayoutParams(-2, -2));

        findField.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                updateCount();
            }
        });
    }

    private EditText field(String hint) {
        EditText field = new EditText(activity);
        field.setHint(hint);
        field.setSingleLine(true);
        field.setTextSize(12);
        field.setTypeface(Typeface.MONOSPACE);
        field.setTextColor(Workspace.COLOR_TEXT);
        field.setHintTextColor(Workspace.COLOR_MUTED);
        field.setBackgroundColor(Workspace.SHEET_PANEL_TOP);
        field.setPadding(dp(8), dp(6), dp(8), dp(6));
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(2);
        lp.bottomMargin = dp(6);
        field.setLayoutParams(lp);
        return field;
    }

    private TextView label(String text, int sizeSp, int color, Typeface typeface) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        view.setTypeface(typeface);
        return view;
    }

    private TextView button(String text, int color) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(10);
        view.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        view.setTextColor(Workspace.COLOR_TEXT);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(10), dp(6), dp(10), dp(6));
        view.setBackground(roundRect(Workspace.SHEET_GOLD_DARK, color, 8));
        HorizonsKit.hudPress(view);
        return view;
    }

    private GradientDrawable roundRect(int fill, int stroke, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(radiusDp <= 0 ? 0 : dp(radiusDp));
        if (stroke != 0) drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    /** Shows the window near the top-left of the editor and focuses FIND. */
    void toggle() {
        if (panel.getVisibility() == View.VISIBLE) {
            hide();
            return;
        }
        if (panel.getParent() == null) {
            int width = Math.min(dp(440),
                activity.getResources().getDisplayMetrics().widthPixels - dp(24));
            RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(width, -2);
            lp.leftMargin = dp(12);
            lp.topMargin = dp(96);
            root.addView(panel, lp);
        }
        panel.setVisibility(View.VISIBLE);
        panel.bringToFront();
        updateCount();
        findField.requestFocus();
        InputMethodManager imm = (InputMethodManager)
            activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(findField, 0);
    }

    void hide() {
        panel.setVisibility(View.GONE);
    }

    boolean isVisible() {
        return panel.getVisibility() == View.VISIBLE;
    }

    private void setCollapsed(boolean value) {
        collapsed = value;
        body.setVisibility(collapsed ? View.GONE : View.VISIBLE);
    }

    private String query() {
        return findField == null ? "" : findField.getText().toString();
    }

    private void updateCount() {
        if (count == null) return;
        String q = query();
        if (q.isEmpty()) {
            count.setText("0 matches");
            return;
        }
        ArrayList<int[]> matches = editor.matchesFor(q, caseSensitive);
        count.setText(matches.size() + (matches.size() == 1 ? " match" : " matches"));
    }

    /** Replaces the first remaining match, then selects the next one. */
    private void replaceOne() {
        String q = query();
        if (q.isEmpty()) return;
        ArrayList<int[]> matches = editor.matchesFor(q, caseSensitive);
        if (matches.isEmpty()) {
            status.setText("0 matches");
            return;
        }
        int[] hit = matches.get(0);
        editor.replaceRange(hit[0], hit[1], replaceField.getText().toString());
        ArrayList<int[]> next = editor.matchesFor(q, caseSensitive);
        if (!next.isEmpty()) editor.selectRange(next.get(0)[0], next.get(0)[1]);
        status.setText("replaced 1 \u00b7 " + next.size() + " left");
        updateCount();
        refocus();
    }

    /** Replaces every match, last-to-first so earlier offsets stay valid. */
    private void replaceAll() {
        String q = query();
        if (q.isEmpty()) return;
        ArrayList<int[]> matches = editor.matchesFor(q, caseSensitive);
        if (matches.isEmpty()) {
            status.setText("0 matches");
            return;
        }
        String replacement = replaceField.getText().toString();
        for (int i = matches.size() - 1; i >= 0; i--) {
            int[] hit = matches.get(i);
            editor.replaceRange(hit[0], hit[1], replacement);
        }
        status.setText("replaced " + matches.size());
        updateCount();
        refocus();
    }

    /** Keeps typing in the window after an action touched the document. */
    private void refocus() {
        View target = replaceField != null ? replaceField : findField;
        if (target == null) return;
        target.post(() -> {
            if (panel.getVisibility() != View.VISIBLE) return;
            if (target.requestFocus()) {
                InputMethodManager imm = (InputMethodManager)
                    activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(target, 0);
            }
        });
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    /** Title-bar drag: moves the panel and clamps it to the window. */
    private final class DragListener implements View.OnTouchListener {
        private float downX, downY;
        private int left, top;

        @Override public boolean onTouch(View view, MotionEvent event) {
            if (!(panel.getLayoutParams() instanceof RelativeLayout.LayoutParams)) return false;
            RelativeLayout.LayoutParams lp =
                (RelativeLayout.LayoutParams) panel.getLayoutParams();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getRawX();
                    downY = event.getRawY();
                    left = lp.leftMargin;
                    top = lp.topMargin;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    lp.leftMargin = clamp(left + Math.round(event.getRawX() - downX),
                        0, Math.max(0, root.getWidth() - panel.getWidth()));
                    lp.topMargin = clamp(top + Math.round(event.getRawY() - downY),
                        0, Math.max(0, root.getHeight() - dp(48)));
                    root.updateViewLayout(panel, lp);
                    return true;
                default:
                    return false;
            }
        }

        private int clamp(int value, int min, int max) {
            return value < min ? min : (value > max ? max : value);
        }
    }
}
