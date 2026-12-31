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
        {LANDED, "Node editor ease of use",
            "Zoom in/out controls, a first-open guide and a plain-language 'How the node editor works' sheet (Blender-style nodes: sockets, drag to connect)."},
        {LANDED, "Node editor entry points (v1.8.0)",
            "A .node file now opens the canvas instead of a blank text tab, NODES with nothing open offers to create a node script, and an empty diagram shows a big ADD NODE button instead of a dead screen."},
        {LANDED, "Node editor 1.9 (LuaNodeEditor-style creation)",
            "Long-press or double-tap an empty spot to add a node right there, one-tap starters on an empty canvas, a labelled ADD control, a 'Node diagram' entry in the + menu, NODES reopens your last diagram, and every new visual script starts from a tiny runnable example instead of a blank void."},
        {LANDED, "Node editor rework (v1.11.0)",
            "One bottom bar in portrait and landscape, wider nodes with bigger touch targets, diagrams open fitted to the screen, only visible nodes are drawn, and the node library adapts to the orientation. Node-owned files are read-only in text mode with an 'Unlock as Lua' action, so hand edits and the diagram can no longer drift apart."},
        {LANDED, "Functions & Lua nodes (v1.11.0)",
            "Function nodes turn a diagram into a Lua module (file ends with return), Return nodes, While loops that re-check their condition, and raw Lua expression nodes for one-line formulas."},
        {LANDED, "New game project + fixed file structure (v1.10.0)",
            "The + menu creates a whole game folder (main.lua with its diagram, conf.lua, game.project, game/, assets/, lib/) from the Node Academy or Blank template. Workshop folder plugins now install at the right depth (lib/hump/gamestate.lua, not lib/hump/gamestate.lua/gamestate.lua)."},
        {LANDED, "Lighting 2.1: lightmap with soft holes",
            "lighting.draw() renders the ambient darkness on a screen-sized canvas and erases a soft, shadow-aware hole around every light (works with or without the lighter plugin, no shader), plus a faint tint of the light colours."},
        {LANDED, "Physics library fixes + fixture editor",
            "Builders return a rig (body methods callable directly, .body/.fixture reachable), collision categories use the right bits and collide with everything by default, joints accept rigs, and the new Physics Fixture window designs a shape with a live preview and inserts ready Lua."},
        {LANDED, "Workshop: Flux, shack and Baton",
            "Three MIT libraries from awesome-love2d vendored with CHECK support: tweening, screen shake and input bindings."},
        {LANDED, "Adaptive editor chrome",
            "CODE / NODES mode row, marquee file titles, no bottom bar — the header adapts to portrait and landscape."},
        {LANDED, "Lighting presets",
            "lib/horizons/lighting.lua: low/medium/high presets, ambient darkness and distance culling of lights."},
        {LANDED, "Lighting 2.0: normal maps",
            "Per-sprite normal maps with a pixel-effect point light pass (lighting.drawLit) and adjustable relief strength."},
        {LANDED, "Physics foundation (lib/horizons/physics.lua)",
            "World/box/circle/polygon/segment builders, a named collision matrix, weld/hinge/rope joints, sprite binding, queries and debug wireframes on top of love.physics."},
        {LANDED, "Physics fixture editor",
            "Settings-free window: body type, shape, material, live preview, COPY or INSERT the Lua that uses lib/horizons/physics. Joint gizmos on the canvas would be a later step."},
        {LANDED, "Workshop 2.0",
            "One-click INSTALL, the LÖVE 12 CHECK report and UPDATES (release check against every plugin's GitHub repo, with rate-limit handling) all ship."},
        {LANDED, "Export pipeline",
            "Signed AAB, per-game identity, icon editing and the CodeLove 1.4 renderer selection (OpenGL / Vulkan / automatic) for exported games. Exports now also refuse to ship signing-key files and skip editor metadata and old packages."},
        {PLANNED, "Upstream CodeLove 1.5 node editor",
            "The 1.5 branch adds Lua math functions, configurable custom calls, geometry/clamp/interpolation nodes and multiple return values. Parity port is the next big editor item."},
        {PROGRESS, "Performance pass",
            "The file tree now caches SAF folder listings (750 ms mirror) instead of re-querying the provider on every render. Cold-start work and a reusable engine cache for previews remain."},
        {LANDED, "Code data tools: project-wide search",
            "Console command: grep <text> lists every match with file and line across the project's .lua files."},
        {LANDED, "Code data tools: live Lua diagnostics",
            "The tools row shows a LUA chip with the first structural problem and its line; tap it to jump there, and saving reports the check in the console."},
        {PROGRESS, "Code data tools (rest)",
            "Safer recovery of unsaved tabs is the remaining item."},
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
