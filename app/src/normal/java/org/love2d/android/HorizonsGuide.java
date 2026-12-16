package org.love2d.android;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * In-app guide: the plugin workshop, offline diagnostics, editor, export
 * and theme — everything a creator needs in one page, all local.
 */
final class HorizonsGuide {

    private HorizonsGuide() {
    }

    static void show(Activity a) {
        final android.app.Dialog d = new CodeLoveNotice.HostDialog(a);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setBackground(HorizonsKit.smoothPanel(
            Workspace.SHEET_PANEL_TOP, Workspace.SHEET_PANEL_BOTTOM, Workspace.SHEET_BORDER));

        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(10), dp(6), dp(10), dp(6));
        TextView title = new TextView(a);
        title.setText("GUIDE");
        title.setTextColor(Workspace.SHEET_GOLD);
        title.setTextSize(13);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        Button close = new Button(a);
        close.setText("✕");
        close.setTextColor(Workspace.COLOR_DANGER);
        close.setTextSize(11);
        close.setAllCaps(false);
        close.setPadding(dp(8), dp(2), dp(8), dp(2));
        close.setBackground(HorizonsKit.smoothControl(
            Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
            Workspace.SHEET_BORDER, 8));
        close.setOnClickListener(v -> d.dismiss());
        head.addView(close, new LinearLayout.LayoutParams(-2, -2));
        body.addView(head, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(a);
        LinearLayout rows = new LinearLayout(a);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(12), dp(4), dp(12), dp(12));

        section(rows, "WORKSHOP (plugins)");
        para(rows, "Browse the plugin catalog (Bundled filter shows what ships in the "
            + "template), INSTALL copies it into lib/, and the project's conf.lua "
            + "package.path resolves require 'lib.<id>' immediately. UNINSTALL "
            + "removes it again. Every card lists the folder form, the require "
            + "line and what the plugin needs (maps, sprite sheets, canvases…).");

        section(rows, "CHECK (deterministic)");
        para(rows, "Tap CHECK on any installed plugin for a full offline scan: entry-point "
            + "resolution (lib/<id>/init.lua or lib/<id>.lua), Lua syntax health via the "
            + "same block-balance engine as Diagnostics, empty-file detection, an "
            + "upstream-repo reachability probe when the network is up, and a "
            + "COMPATIBILITY/HEALTH verdict derived only from those findings — no "
            + "guesswork, no remote service. The report is identical on two runs "
            + "with the same files; it never says FAILED for being offline.");

        section(rows, "DIAGNOSTICS (offline)");
        para(rows, "Runs the deterministic LuaSyntax sweep across the whole project: "
            + "block-balance errors per file, spaced-comparison typos, "
            + "severity-tagged findings with quick-fix hints, and writes a full "
            + "report under terminal_log/. The preview RUN captures the runtime log "
            + "the same way — errors, traces and print() output land in the terminal "
            + "panel with file/line detail.");

        section(rows, "EDITOR");
        para(rows, "The editor is a full code workspace: tabbed files, tree sidebar, "
            + "Lua syntax coloring, search across the project, SAF folder import for "
            + "real Android storage, and the terminal panel for run logs. SAVE writes "
            + "straight into the project folder; RUN boots the game in the LÖVE "
            + "runtime preview.");

        section(rows, "EXPORT");
        para(rows, "One EXPORT flow builds a signed installable APK/AAB right on the "
            + "device (offline pipeline), plus cross-platform exports from the same "
            + "project. Signing keys are managed in-app; the export dialog walks "
            + "through icon, identity and destination.");

        section(rows, "ASSETS STUDIO");
        para(rows, "One panel, three sub-editors via the dropdown: Browser (project images with "
            + "thumbnails; Import copies any PNG/JPG into assets/; ⧉ copies the hz.img() "
            + "draw call), Sprite editor (16×16 pixel canvas — tap-drag to paint, Fill, "
            + "Undo, Clear; Save writes assets/sprite_*.png), and Animation (frame strip "
            + "from assets/frames/*.png with fps preview). Keep game art in assets/ and "
            + "frame sequences in assets/frames/.");

        section(rows, "DIALOGUE EDITOR");
        para(rows, "Twine-style passage tree: + Passage creates a node (id, title, body, "
            + "choices linking to other passage ids; 'Set start' marks the entry node). "
            + "Everything autosaves to data/dialogue.json. Export Lua writes "
            + "data/dialogue.lua — require() it in game code and call dlg.step(id) to "
            + "walk the tree; choices carry label + target.");

        section(rows, "OLED THEME & LAYOUT");
        para(rows, "The dark theme is true-black OLED (every panel #000000 with hairline "
            + "borders and gold accents), the app draws edge-to-edge under the notch, "
            + "and theme/accent changes apply instantly in place — no reload, unsaved "
            + "tabs are kept. Editor bezels are 8dp; the header centers telemetry with "
            + "SAVE beside RUN in the top corner.");

        scroll.addView(rows, new ViewGroup.LayoutParams(-1, -2));
        body.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        d.setContentView(body);
        d.setCanceledOnTouchOutside(true);
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(0.6f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            android.graphics.Rect visible = new android.graphics.Rect();
            a.getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
            int width = visible.width() > 0 ? visible.width()
                : a.getResources().getDisplayMetrics().widthPixels;
            int height = visible.height() > 0 ? visible.height()
                : a.getResources().getDisplayMetrics().heightPixels;
            w.setLayout(Math.min(width - dp(12), dp(640)), (int) (height * 0.9f));
        }
    }

    private static void section(LinearLayout rows, String label) {
        TextView t = new TextView(rows.getContext());
        t.setText(label);
        t.setTextColor(Workspace.SHEET_GOLD);
        t.setTextSize(12);
        t.setTypeface(Typeface.DEFAULT_BOLD, Typeface.BOLD);
        t.setLetterSpacing(0.1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(14);
        rows.addView(t, lp);
    }

    private static void para(LinearLayout rows, String text) {
        TextView t = new TextView(rows.getContext());
        t.setText(text);
        t.setTextColor(Workspace.COLOR_MUTED);
        t.setTextSize(11);
        t.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(4);
        rows.addView(t, lp);
    }

    private static void bullet(LinearLayout rows, String text) {
        TextView t = new TextView(rows.getContext());
        t.setText("· " + text);
        t.setTextColor(Workspace.COLOR_TEXT);
        t.setTextSize(11);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.leftMargin = dp(12);
        lp.topMargin = dp(2);
        rows.addView(t, lp);
    }

    private static int dp(float v) {
        return HorizonsKit.dp(v);
    }
}
