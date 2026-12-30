/*
 * horizons-lite — the public TODO list for the next major update.
 *
 * The user asked for a visible list of what the next big release will try
 * to add: a visual editor ported from LÖVE Forge, the layout adjustments,
 * lighting and physics work, and the rest of the queue. It lives in
 * Settings so it is always one tap away.
 *
 * Based on the CodeLove editor (GPL-3.0), part of horizons-lite.
 */

package org.love2d.android;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Roadmap sheet: what the next major update plans to add. */
final class HorizonsRoadmap {
    private HorizonsRoadmap() { }

    private static final int PLANNED = 0;
    private static final int PROGRESS = 1;
    private static final int LANDED = 2;

    private static final Object[][] ITEMS = {
        {LANDED, "Node editor (CodeLove 1.4 port)",
            "Node graph canvas, catalog, typed parameters, asset picker and graph files stored in the project."},
        {LANDED, "LoveForge scene editor (separate window)",
            "Drag-and-drop objects, pan/zoom canvas, properties panel and scenes saved as Lua tables the game can require()."},
        {LANDED, "LoveForge scene model",
            "Scene background, darkness, size and snap grid; entity tags, solid/visible/locked flags and spritesheet animation."},
        {LANDED, "Node editor ease of use",
            "Zoom in/out controls and a plain-language 'How nodes work' sheet (node help still opens for a selected node)."},
        {LANDED, "Workshop: Flux, shack and Baton",
            "Three MIT libraries from awesome-love2d vendored with CHECK support: tweening, screen shake and input bindings."},
        {LANDED, "Adaptive editor chrome",
            "CODE / NODES / FORGE mode row, marquee file titles, no bottom bar — the header adapts to portrait and landscape."},
        {PROGRESS, "LoveForge: animation tracks and tile painting",
            "Frame-by-frame animation editing and tilemap painting on the same canvas, ported from the L\u00d6VE Forge tools."},
        {LANDED, "Lighting presets",
            "lib/horizons/lighting.lua: low/medium/high presets, ambient darkness and distance culling of lights."},
        {PROGRESS, "Lighting 2.0: normal maps",
            "Normal-map support and softer shadow filtering on top of the new preset system."},
        {PLANNED, "Physics editor",
            "Fixture shape editing, a collision matrix and joint tools on top of love.physics."},
        {PLANNED, "Workshop 2.0",
            "One-click plugin install, update checks against the plugin sources, and a deeper L\u00d6VE 12 API scanner."},
        {PLANNED, "Export pipeline",
            "Signed AAB wizard, per-game identity and icon editing, and smaller exported packages."},
        {PLANNED, "Performance pass",
            "Lower cold-start time, a tighter RAM ceiling and a reusable engine cache for previews."},
        {PLANNED, "Code data tools",
            "Project-wide search & replace, Lua diagnostics in the status row and safer recovery of unsaved tabs."},
    };

    /** Opens the roadmap sheet. */
    static void show(Activity activity) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
        }

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable background = new GradientDrawable();
        background.setColor(Workspace.COLOR_PANEL);
        background.setCornerRadius(dp(activity, 14));
        background.setStroke(dp(activity, 1), Workspace.COLOR_BORDER);
        panel.setBackground(background);
        panel.setPadding(dp(activity, 16), dp(activity, 14), dp(activity, 16), dp(activity, 14));

        panel.addView(text(activity, "NEXT MAJOR UPDATE", 15, Workspace.COLOR_TEXT, Typeface.create(Typeface.DEFAULT, Typeface.BOLD)),
            new LinearLayout.LayoutParams(-2, -2));
        TextView subtitle = text(activity,
            "TODO list \u2014 what the next release plans to add.", 11,
            Workspace.COLOR_MUTED, Typeface.DEFAULT);
        LinearLayout.LayoutParams subtitleLp = new LinearLayout.LayoutParams(-2, -2);
        subtitleLp.topMargin = dp(activity, 2);
        panel.addView(subtitle, subtitleLp);

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams listLp = new LinearLayout.LayoutParams(-1, -2);
        listLp.topMargin = dp(activity, 10);
        scroll.addView(list, new FrameLayout.LayoutParams(-1, -2));

        for (Object[] item : ITEMS) {
            list.addView(row(activity, (Integer) item[0], (String) item[1], (String) item[2]),
                new LinearLayout.LayoutParams(-1, -2));
        }
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        panel.addView(scroll, scrollLp);

        TextView close = text(activity, "CLOSE", 11, Workspace.SHEET_GOLD, Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        close.setGravity(Gravity.CENTER);
        close.setPadding(dp(activity, 14), dp(activity, 8), dp(activity, 14), dp(activity, 8));
        GradientDrawable closeBackground = new GradientDrawable();
        closeBackground.setColor(Workspace.SHEET_GOLD_DARK);
        closeBackground.setCornerRadius(dp(activity, 8));
        close.setBackground(closeBackground);
        close.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(-1, -2);
        closeLp.topMargin = dp(activity, 12);
        panel.addView(close, closeLp);

        dialog.setContentView(panel);
        if (window != null) {
            window.setLayout(Math.min(dp(activity, 460),
                activity.getResources().getDisplayMetrics().widthPixels - dp(activity, 32)),
                (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.78f));
        }
        dialog.show();
    }

    private static LinearLayout row(Activity activity, int status, String title, String detail) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.setPadding(0, dp(activity, 8), 0, dp(activity, 8));

        TextView chip = text(activity,
            status == LANDED ? "LANDED" : status == PROGRESS ? "IN PROGRESS" : "PLANNED",
            8, status == LANDED ? Workspace.COLOR_FOLDER
                : status == PROGRESS ? Workspace.SHEET_GOLD : Workspace.COLOR_MUTED,
            Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(activity, 6), dp(activity, 3), dp(activity, 6), dp(activity, 3));
        GradientDrawable chipBackground = new GradientDrawable();
        chipBackground.setColor(Workspace.SHEET_PANEL_TOP);
        chipBackground.setCornerRadius(dp(activity, 6));
        chipBackground.setStroke(dp(activity, 1), Workspace.COLOR_BORDER);
        chip.setBackground(chipBackground);
        row.addView(chip, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams columnLp = new LinearLayout.LayoutParams(0, -2, 1f);
        columnLp.leftMargin = dp(activity, 10);
        row.addView(column, columnLp);
        column.addView(text(activity, title, 12, Workspace.COLOR_TEXT, Typeface.create(Typeface.DEFAULT, Typeface.BOLD)),
            new LinearLayout.LayoutParams(-2, -2));
        TextView description = text(activity, detail, 10, Workspace.COLOR_MUTED, Typeface.DEFAULT);
        LinearLayout.LayoutParams descriptionLp = new LinearLayout.LayoutParams(-2, -2);
        descriptionLp.topMargin = dp(activity, 1);
        column.addView(description, descriptionLp);
        return row;
    }

    private static TextView text(Activity activity, String value, int sizeSp, int color,
                                 Typeface typeface) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        view.setTypeface(typeface);
        return view;
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
