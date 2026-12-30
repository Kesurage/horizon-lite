package org.love2d.android;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Plugin Workshop — a LÖVE 12 aware library browser with a deterministic
 * checker. Nothing here talks to a model or needs a key: the CHECK report is
 * computed from the files that are really on disk.
 *
 * v1.5.0 redesign:
 *  - category filter (ALL / 3D / 2D / MAPS / UTIL) on top of search;
 *  - a structured report sheet instead of a wall of console lines;
 *  - the checker resolves the plugin's own require() graph against the
 *    project's lib/ tree, verifies every love.* call against the real LÖVE 12
 *    API catalog, and reports an explicit engine verdict;
 *  - install state, entry point, file inventory and sizes stay in the report
 *    so a broken install is obvious at a glance.
 *
 * Update checks: the UPDATES button compares the catalog against each source
 * repo's newest GitHub release (anonymous API, so rate limited), caches the
 * answer per plugin id, and the per-plugin CHECK report reuses that cache.
 */
final class HorizonsWorkshop {
    private HorizonsWorkshop() {}

    /** One plugin in the catalog / installed set. */
    static final class Plugin {
        final String id;       // require name / folder id
        final String name;     // display name
        final String what;     // what it does
        final String version;  // catalog version
        final String license;
        final String url;      // source repo
        final String needs;    // requirements shown on the card
        final String category; // 3D / 2D / MAPS / UTIL
        Plugin(String id, String name, String what, String version,
               String license, String url, String needs, String category) {
            this.id = id;
            this.name = name;
            this.what = what;
            this.version = version;
            this.license = license;
            this.url = url;
            this.needs = needs;
            this.category = category;
        }
    }

    /** Catalog: mirrors the vendored set in the template's lib/ plus LÖVE
     *  community classics. Versions match the vendored copies. */
    private static Plugin[] catalog() {
        return new Plugin[]{
            new Plugin("g3d", "g3d", "minimal 3D models + first-person camera", "1.4", "MIT",
                "https://github.com/groverburger/g3d",
                "folder lib/g3d · 3D: models .obj, textures", "3D"),
            new Plugin("menori", "Menori", "scene-graph 3D renderer, glTF, shapes", "0.2", "MIT",
                "https://github.com/rozenmad/Menori",
                "folder lib/menori · 3D: glTF scenes, camera", "3D"),
            new Plugin("hump", "hump", "camera, vector, gamestate, timer, signal", "0.4", "MIT",
                "https://github.com/vrld/hump",
                "folder lib/hump · none", "UTIL"),
            new Plugin("bump", "bump.lua", "AABB collision world", "3.1", "MIT",
                "https://github.com/kikito/bump.lua",
                "file lib/bump.lua · none", "2D"),
            new Plugin("sti", "STI", "Tiled map loader", "1.2.3", "MIT/X11",
                "https://github.com/karai17/Simple-Tiled-Implementation",
                "folder lib/sti · Tiled .tmx/.lua maps", "MAPS"),
            new Plugin("stalkerx", "STALKER-X", "camera with smooth follow + lookahead", "1.3.2", "MIT",
                "https://github.com/Rei-Toler/Stalker-X",
                "folder lib/stalkerx · none", "2D"),
            new Plugin("anim8", "anim8", "sprite-sheet animation", "2.4", "MIT",
                "https://github.com/kikito/anim8",
                "folder lib/anim8 · sprite sheets + quads", "2D"),
            new Plugin("tiny-ecs", "tiny-ecs", "entity-component-system", "0.7", "MIT",
                "https://github.com/bakpakin/tiny-ecs",
                "folder lib/tiny-ecs · none", "UTIL"),
            new Plugin("lighter", "lighter", "2D dynamic lighting", "1.0", "MIT",
                "https://github.com/adnzz77Z/lighter",
                "folder lib/lighter · light sources, polygons", "2D"),
            new Plugin("shadows", "Shadows", "dynamic 2D shadows", "0.2", "MIT",
                "https://github.com/pgmagde/shadows",
                "folder lib/shadows · canvases, light shapes", "2D"),
            new Plugin("json", "json.lua", "JSON encode/decode (rxi)", "1.0", "MIT",
                "https://github.com/rxi/json.lua",
                "file lib/json.lua · none", "UTIL"),
            new Plugin("lurker", "lurker", "hot-reload .lua on change", "0.7", "MIT",
                "https://github.com/rxi/lurker",
                "folder lib/lurker · none", "UTIL"),
            new Plugin("flux", "Flux", "fast lightweight tweening (rxi)", "0.2", "MIT",
                "https://github.com/rxi/flux",
                "single file lib/flux.lua · none", "UTIL"),
            new Plugin("shack", "shack", "screen shake, rotation and zoom effects", "0.1", "MIT",
                "https://github.com/Ulydev/shack",
                "single file lib/shack.lua · none", "UTIL"),
            new Plugin("baton", "Baton", "keyboard + gamepad input bindings", "1.0.2", "MIT",
                "https://github.com/tesselode/baton",
                "single file lib/baton.lua · none", "UTIL"),
        };
    }

    interface Host {
        Activity activity();
        File projectRoot();
        boolean isInstalled(String id);   // copy template lib/<id> into the project
        void install(String id);
        void uninstall(String id);
        String readPluginFile(String relPath);
        List<String> pluginFiles(String id);
        void onResult(String line);
    }

    // ------------------------------------------------------------- catalog UI

    private static final String[] CATEGORIES = {"ALL", "3D", "2D", "MAPS", "UTIL"};

    static void show(final Activity activity, final Host host) {
        if (activity.isFinishing()) return;
        final Dialog dialog = new CodeLoveNotice.HostDialog(activity);

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(HorizonsKit.smoothPanel(
            Workspace.SHEET_PANEL_TOP, Workspace.SHEET_PANEL_BOTTOM, Workspace.SHEET_BORDER));
        panel.setPadding(0, 0, 0, HorizonsKit.dp(8));

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(HorizonsKit.dp(20), HorizonsKit.dp(18), HorizonsKit.dp(20), HorizonsKit.dp(8));
        TextView brand = text(activity, "HORIZON-LITE", 11, Workspace.SHEET_GOLD);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setLetterSpacing(0.10f);
        header.addView(brand);
        TextView title = text(activity, "Workshop", 22, Workspace.COLOR_TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, HorizonsKit.dp(6), 0, HorizonsKit.dp(2));
        header.addView(title);
        TextView hint = text(activity,
            "LÖVE 12 plugin library · install into lib/ · CHECK verifies the real files",
            12, Workspace.COLOR_MUTED);
        header.addView(hint);
        panel.addView(header);

        // Search + source filter.
        final String[] category = {"ALL"};
        final boolean[] bundledOnly = new boolean[]{true};
        LinearLayout searchRow = new LinearLayout(activity);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(HorizonsKit.dp(12), HorizonsKit.dp(2), HorizonsKit.dp(12), HorizonsKit.dp(2));
        final EditText search = new EditText(activity);
        search.setHint("search plugins — name, tag, use");
        search.setTextSize(12);
        search.setTextColor(Workspace.COLOR_TEXT);
        search.setHintTextColor(Workspace.COLOR_MUTED);
        search.setBackgroundColor(Workspace.SHEET_CONTROL_TOP);
        search.setPadding(HorizonsKit.dp(8), HorizonsKit.dp(6), HorizonsKit.dp(8), HorizonsKit.dp(6));
        search.setSingleLine(true);
        searchRow.addView(search, new LinearLayout.LayoutParams(0, -2, 1f));

        final TextView[] sourceFilter = new TextView[1];
        sourceFilter[0] = text(activity, "SOURCE: BUNDLED", 9, Workspace.SHEET_GOLD);
        sourceFilter[0].setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        sourceFilter[0].setPadding(HorizonsKit.dp(8), HorizonsKit.dp(4), HorizonsKit.dp(8), HorizonsKit.dp(4));
        sourceFilter[0].setBackground(HorizonsKit.plate(Workspace.SHEET_CONTROL_BOTTOM, 4, true, false));
        sourceFilter[0].setOnClickListener(v -> {
            bundledOnly[0] = !bundledOnly[0];
            sourceFilter[0].setText(bundledOnly[0] ? "SOURCE: BUNDLED" : "SOURCE: ALL");
            renderCatalog(activity, listContainer, host, queryText(search),
                bundledOnly[0], category[0]);
        });
        LinearLayout.LayoutParams sourceLp = new LinearLayout.LayoutParams(-2, -2);
        sourceLp.leftMargin = HorizonsKit.dp(8);
        searchRow.addView(sourceFilter[0], sourceLp);

        // UPDATES: compare the catalog with the source repos' newest releases.
        TextView updates = text(activity, "UPDATES", 10, Workspace.SHEET_GOLD);
        updates.setTypeface(Typeface.DEFAULT_BOLD);
        updates.setPadding(HorizonsKit.dp(12), HorizonsKit.dp(6), HorizonsKit.dp(12), HorizonsKit.dp(6));
        updates.setBackground(HorizonsKit.plate(Workspace.SHEET_CONTROL_BOTTOM, 6, true, false));
        HorizonsKit.hudPress(updates);
        updates.setOnClickListener(v -> runUpdatesScan(activity, host, updates));
        LinearLayout.LayoutParams updatesLp = new LinearLayout.LayoutParams(-2, -2);
        updatesLp.leftMargin = HorizonsKit.dp(8);
        searchRow.addView(updates, updatesLp);
        panel.addView(searchRow);

        // Category chips.
        HorizontalScrollView chipScroll = new HorizontalScrollView(activity);
        chipScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(activity);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(HorizonsKit.dp(12), HorizonsKit.dp(4), HorizonsKit.dp(12), HorizonsKit.dp(4));
        final List<TextView> chipViews = new ArrayList<>();
        for (String cat : CATEGORIES) {
            final String name = cat;
            TextView chip = text(activity, cat, 10, Workspace.COLOR_MUTED);
            chip.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            chip.setPadding(HorizonsKit.dp(10), HorizonsKit.dp(5), HorizonsKit.dp(10), HorizonsKit.dp(5));
            chip.setBackground(HorizonsKit.plate(Workspace.COLOR_FIELD, 8, true, false));
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(-2, -2);
            chipLp.rightMargin = HorizonsKit.dp(6);
            chips.addView(chip, chipLp);
            chipViews.add(chip);
            chip.setOnClickListener(v -> {
                category[0] = name;
                for (int i = 0; i < CATEGORIES.length; i++) {
                    boolean on = CATEGORIES[i].equals(name);
                    chipViews.get(i).setTextColor(on ? Workspace.COLOR_ACCENT_TEXT : Workspace.COLOR_MUTED);
                    chipViews.get(i).setBackground(HorizonsKit.plate(
                        on ? Workspace.COLOR_FOLDER : Workspace.COLOR_FIELD, 8, true, false));
                }
                renderCatalog(activity, listContainer, host, queryText(search),
                    bundledOnly[0], category[0]);
            });
        }
        chipViews.get(0).setTextColor(Workspace.COLOR_ACCENT_TEXT);
        chipViews.get(0).setBackground(HorizonsKit.plate(Workspace.COLOR_FOLDER, 8, true, false));
        chipScroll.addView(chips, new android.view.ViewGroup.LayoutParams(-2, -2));
        panel.addView(chipScroll);

        final LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(HorizonsKit.dp(12), 0, HorizonsKit.dp(12), 0);
        listContainer = list;

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                renderCatalog(activity, listContainer, host, s.toString(),
                    bundledOnly[0], category[0]);
            }
        });
        renderCatalog(activity, listContainer, host, "", true, "ALL");

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(list, new android.view.ViewGroup.LayoutParams(-1, -2));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout footer = new LinearLayout(activity);
        footer.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        footer.setPadding(HorizonsKit.dp(20), HorizonsKit.dp(4), HorizonsKit.dp(20), HorizonsKit.dp(8));
        TextView close = text(activity, activity.getString(R.string.cl_close), 14, Workspace.SHEET_GOLD);
        close.setTypeface(Typeface.DEFAULT_BOLD);
        close.setPadding(HorizonsKit.dp(14), HorizonsKit.dp(8), HorizonsKit.dp(14), HorizonsKit.dp(8));
        HorizonsKit.hudPress(close);
        close.setOnClickListener(v -> dialog.dismiss());
        footer.addView(close);
        panel.addView(footer);

        dialog.setContentView(panel);
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        HorizonsKit.assembleIn(panel, 0);
    }

    private static LinearLayout listContainer;

    private static String queryText(EditText e) {
        return e.getText().toString().trim().toLowerCase(Locale.ROOT);
    }

    /** Renders the catalog, filtered by search text, source and category. */
    private static void renderCatalog(Activity activity, LinearLayout container,
                                      Host host, String query, boolean bundledOnly,
                                      String category) {
        if (container == null) return;
        container.removeAllViews();
        List<Plugin> matches = new ArrayList<>();
        for (Plugin p : catalog()) {
            boolean bundled = HorizonsTemplates.isBundledPlugin(activity, p.id);
            if (bundledOnly && !bundled) continue;
            if (!"ALL".equals(category) && !category.equals(p.category)) continue;
            if (query.isEmpty()) { matches.add(p); continue; }
            String haystack = (p.id + " " + p.name + " " + p.what + " "
                + p.needs + " " + p.license + " " + p.category).toLowerCase(Locale.ROOT);
            if (haystack.contains(query)) matches.add(p);
        }
        if (matches.isEmpty()) {
            TextView empty = text(activity,
                "no plugins match '" + query + "' in " + category, 12, Workspace.COLOR_MUTED);
            empty.setTypeface(Typeface.MONOSPACE);
            empty.setPadding(HorizonsKit.dp(4), HorizonsKit.dp(12), HorizonsKit.dp(4), HorizonsKit.dp(12));
            container.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        for (Plugin p : matches) {
            addPluginRow(activity, container, host, p);
        }
    }

    private static void addPluginRow(final Activity activity, LinearLayout list,
                                     final Host host, final Plugin p) {
        boolean installed = host.isInstalled(p.id);
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(HorizonsKit.dp(10), HorizonsKit.dp(8), HorizonsKit.dp(10), HorizonsKit.dp(8));
        card.setBackground(HorizonsKit.plate(Workspace.COLOR_FIELD, 8, true, false));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        cardLp.bottomMargin = HorizonsKit.dp(6);
        list.addView(card, cardLp);

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = text(activity, p.name, 15, Workspace.COLOR_TEXT);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView cat = text(activity, p.category, 9, Workspace.COLOR_MUTED);
        cat.setTypeface(Typeface.MONOSPACE);
        cat.setPadding(HorizonsKit.dp(6), dp2(activity, 1), HorizonsKit.dp(6), dp2(activity, 1));
        cat.setBackground(HorizonsKit.plate(Workspace.COLOR_PANEL, 4, true, false));
        LinearLayout.LayoutParams catLp = new LinearLayout.LayoutParams(-2, -2);
        catLp.rightMargin = HorizonsKit.dp(6);
        head.addView(cat, catLp);
        final TextView state = text(activity, installed ? "INSTALLED" : "available", 9,
            installed ? Workspace.COLOR_IMAGE : Workspace.COLOR_MUTED);
        state.setTypeface(Typeface.MONOSPACE);
        head.addView(state, new LinearLayout.LayoutParams(-2, -2));
        card.addView(head);

        TextView meta = text(activity, "v" + p.version + " · " + p.license + " · " + p.what,
            11, Workspace.COLOR_MUTED);
        meta.setPadding(0, HorizonsKit.dp(2), 0, 0);
        card.addView(meta);
        TextView id = text(activity,
            "require '" + (p.id.equals("bump") ? "lib.bump.bump" : "lib." + p.id) + "'",
            10, Workspace.COLOR_LUA);
        id.setTypeface(Typeface.MONOSPACE);
        card.addView(id);
        TextView req = text(activity, "needs: " + (p.needs.isEmpty() ? "none" : p.needs),
            10, Workspace.COLOR_MUTED);
        req.setTypeface(Typeface.MONOSPACE);
        card.addView(req);

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, HorizonsKit.dp(6), 0, 0);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(-2, -2);
        btnLp.rightMargin = HorizonsKit.dp(6);

        TextView install = text(activity, installed ? "UNINSTALL" : "INSTALL", 10,
            installed ? Workspace.COLOR_DANGER : Workspace.SHEET_GOLD);
        install.setTypeface(Typeface.DEFAULT_BOLD);
        install.setPadding(HorizonsKit.dp(12), HorizonsKit.dp(6), HorizonsKit.dp(12), HorizonsKit.dp(6));
        install.setBackground(HorizonsKit.plate(Workspace.SHEET_CONTROL_BOTTOM, 6, true, false));
        HorizonsKit.hudPress(install);
        install.setOnClickListener(v -> {
            if (host.isInstalled(p.id)) {
                host.uninstall(p.id);
                state.setText("available");
                state.setTextColor(Workspace.COLOR_MUTED);
                install.setText("INSTALL");
                install.setTextColor(Workspace.SHEET_GOLD);
                host.onResult("[workshop] removed " + p.id);
            } else {
                host.install(p.id);
                state.setText("INSTALLED");
                state.setTextColor(Workspace.COLOR_IMAGE);
                install.setText("UNINSTALL");
                install.setTextColor(Workspace.COLOR_DANGER);
                host.onResult("[workshop] installed " + p.id + " v" + p.version
                    + " — tap CHECK for the LÖVE 12 compatibility report");
            }
        });
        actions.addView(install, btnLp);

        TextView check = text(activity, "CHECK", 10, Workspace.SHEET_GOLD);
        check.setTypeface(Typeface.DEFAULT_BOLD);
        check.setPadding(HorizonsKit.dp(12), HorizonsKit.dp(6), HorizonsKit.dp(12), HorizonsKit.dp(6));
        check.setBackground(HorizonsKit.plate(Workspace.SHEET_CONTROL_BOTTOM, 6, true, false));
        HorizonsKit.hudPress(check);
        check.setOnClickListener(v -> runPluginCheck(activity, host, p, state));
        actions.addView(check, btnLp);

        TextView detail = text(activity, "DETAILS", 9, Workspace.COLOR_MUTED);
        detail.setTypeface(Typeface.MONOSPACE);
        detail.setPadding(HorizonsKit.dp(10), HorizonsKit.dp(6), HorizonsKit.dp(10), HorizonsKit.dp(6));
        HorizonsKit.hudPress(detail);
        detail.setOnClickListener(v -> showDetails(activity, host, p));
        actions.addView(detail, btnLp);
        card.addView(actions);
    }

    private static int dp2(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------- details

    /** Static card: catalog facts + requirements, no file access. */
    private static void showDetails(Activity activity, Host host, Plugin p) {
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(HorizonsKit.smoothPanel(
            Workspace.SHEET_PANEL_TOP, Workspace.SHEET_PANEL_BOTTOM, Workspace.SHEET_BORDER));
        panel.setPadding(HorizonsKit.dp(20), HorizonsKit.dp(18), HorizonsKit.dp(20), HorizonsKit.dp(16));

        TextView title = text(activity, p.name, 20, Workspace.COLOR_TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(title);
        TextView sub = text(activity,
            "v" + p.version + " · " + p.license + " · " + p.category, 12, Workspace.COLOR_MUTED);
        sub.setPadding(0, dp2(activity, 2), 0, HorizonsKit.dp(10));
        panel.addView(sub);

        String[][] rows = {
            {"what", p.what},
            {"require", (p.id.equals("bump") ? "lib.bump.bump" : "lib." + p.id)},
            {"needs", p.needs.isEmpty() ? "none" : p.needs},
            {"upstream", p.url},
            {"engine", "LÖVE 12.0 (checked by CHECK after install)"},
        };
        for (String[] row : rows) {
            LinearLayout line = new LinearLayout(activity);
            line.setOrientation(LinearLayout.HORIZONTAL);
            TextView key = text(activity, row[0], 11, Workspace.SHEET_GOLD);
            key.setTypeface(Typeface.MONOSPACE);
            key.setWidth(HorizonsKit.dp(76));
            line.addView(key, new LinearLayout.LayoutParams(HorizonsKit.dp(76), -2));
            TextView value = text(activity, row[1], 11, Workspace.COLOR_TEXT);
            value.setTypeface(Typeface.MONOSPACE);
            line.addView(value, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(-1, -2);
            lineLp.topMargin = dp2(activity, 4);
            panel.addView(line, lineLp);
        }

        TextView close = text(activity, activity.getString(R.string.cl_close), 13,
            Workspace.SHEET_GOLD);
        close.setTypeface(Typeface.DEFAULT_BOLD);
        close.setGravity(Gravity.CENTER);
        close.setPadding(0, HorizonsKit.dp(12), 0, 0);
        close.setOnClickListener(v -> dialog.dismiss());
        panel.addView(close, new LinearLayout.LayoutParams(-1, -2));

        dialog.setContentView(new ScrollView(activity) {{
            addView(panel, new android.view.ViewGroup.LayoutParams(-1, -2));
        }});
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        HorizonsKit.assembleIn(panel, 0);
    }

    // ------------------------------------------------------------- check

    /** One finding: severity good|warn|bad, message. */
    private static String[] finding(String sev, String msg) {
        return new String[]{sev, msg};
    }

    /** Structured report rendered in the sheet. */
    private static final class Report {
        final List<String[]> sections = new ArrayList<>(); // {title, body}
        String verdict = "UNKNOWN";
        int bad, warn, good;
    }

    static void runPluginCheck(final Activity activity, final Host host, final Plugin p,
                               final TextView state) {
        state.setText("CHECKING…");
        state.setTextColor(Workspace.COLOR_MUTED);
        new Thread(() -> {
            try {
                final Report report = checkPlugin(activity, host, p);
                activity.runOnUiThread(() -> {
                    state.setText(report.bad > 0 ? "CHECK ✗" : report.warn > 0 ? "CHECK ⚠" : "CHECK ✓");
                    state.setTextColor(report.bad > 0 ? Workspace.COLOR_DANGER
                        : report.warn > 0 ? Workspace.SHEET_GOLD : Workspace.COLOR_IMAGE);
                    // Short console summary; the sheet carries the detail.
                    host.onResult("[plugin " + p.id + "] " + report.verdict
                        + " · " + report.bad + " bad · " + report.warn + " warn · "
                        + report.good + " ok");
                    for (String[] section : report.sections) {
                        host.onResult("[plugin " + p.id + "] " + section[0] + ": "
                            + firstLine(section[1]));
                    }
                    showReport(activity, host, p, report);
                });
            } catch (final Exception e) {
                activity.runOnUiThread(() -> {
                    state.setText("CHECK FAILED");
                    state.setTextColor(Workspace.COLOR_DANGER);
                    host.onResult("[plugin " + p.id + "] check failed — "
                        + (e.getMessage() == null ? e.toString() : e.getMessage()));
                });
            }
        }, "plugin-check").start();
    }

    private static String firstLine(String body) {
        int newline = body.indexOf('\n');
        String line = newline < 0 ? body : body.substring(0, newline);
        return line.replaceFirst("^[✓⚠✗] ", "");
    }

    /** The deterministic engine. Everything is measured from disk. */
    private static Report checkPlugin(Activity activity, Host host, Plugin p) {
        Report report = new Report();
        boolean installed = host.isInstalled(p.id);
        List<String> files = host.pluginFiles(p.id);

        if (!installed || files.isEmpty()) {
            report.verdict = "NOT INSTALLED";
            report.sections.add(new String[]{"STATE",
                "✗ not installed — no files under lib/" + p.id
                    + ". Install it first; CHECK needs real files."});
            report.bad++;
            report.sections.add(new String[]{"LÖVE 12", "— no files to check"});
            return report;
        }

        // ---- 1. structure + entry point
        StringBuilder structure = new StringBuilder();
        structure.append("✓ installed · ").append(files.size()).append(" file(s) under lib/")
            .append(p.id).append('\n');
        String expectEntry = null;
        for (String f : files) {
            if (f.equals("lib/" + p.id + "/init.lua") || f.equals("lib/" + p.id + ".lua")) {
                expectEntry = f;
                break;
            }
        }
        if (expectEntry == null) {
            structure.append("✗ no entry point — expected lib/").append(p.id)
                .append("/init.lua or lib/").append(p.id).append(".lua; require() will fail\n");
            report.bad++;
        } else {
            structure.append("✓ entry point ").append(expectEntry)
                .append(" resolves via require 'lib.").append(p.id).append("'\n");
            report.good++;
        }
        long totalBytes = 0;
        int zeroBytes = 0;
        for (String rel : files) {
            String content = host.readPluginFile(rel);
            if (content == null) continue;
            totalBytes += content.length();
            if (content.isEmpty() && (rel.endsWith(".lua") || rel.endsWith(".json"))) {
                structure.append("✗ ").append(rel).append(" is empty (0 bytes)\n");
                zeroBytes++;
                report.bad++;
            }
        }
        structure.append("✓ inventory ").append(files.size()).append(" file(s), ")
            .append(totalBytes / 1024).append(" KB of Lua\n");
        report.good++;
        report.sections.add(new String[]{"STRUCTURE", structure.toString().trim()});

        // ---- 2. Lua syntax health
        int scanned = 0, errors = 0, warns = 0;
        StringBuilder syntax = new StringBuilder();
        for (String rel : files) {
            if (!rel.endsWith(".lua")) continue;
            String content = host.readPluginFile(rel);
            if (content == null) {
                syntax.append("⚠ ").append(rel).append(" unreadable — skipped\n");
                warns++;
                continue;
            }
            scanned++;
            for (String[] problem : HorizonsDiagnostics.scanFile(rel, content)) {
                if ("ERROR".equals(problem[0])) {
                    errors++;
                    syntax.append("✗ ").append(rel).append(" — ").append(problem[1]).append('\n');
                } else if ("WARN".equals(problem[0])) {
                    warns++;
                    syntax.append("⚠ ").append(rel).append(" — ").append(problem[1]).append('\n');
                }
            }
        }
        if (scanned > 0 && errors == 0 && warns == 0) {
            syntax.append("✓ Lua scan clean in ").append(scanned).append(" file(s)\n");
        }
        report.good += errors == 0 ? 1 : 0;
        report.bad += errors;
        report.warn += warns;
        report.sections.add(new String[]{"SYNTAX", syntax.toString().trim()});

        // ---- 3. LÖVE 12 API compatibility
        StringBuilder api = new StringBuilder();
        java.util.Set<String> knownApis = HorizonsDiagnostics.knownLoveApis();
        int unknownCalls = 0, watched = 0, apiCalls = 0;
        for (String rel : files) {
            if (!rel.endsWith(".lua")) continue;
            String content = host.readPluginFile(rel);
            if (content == null) continue;
            apiCalls += countLoveCalls(content);
            for (String[] pair : LOVE12_WATCH) {
                if (content.contains(pair[0])) {
                    watched++;
                    api.append("⚠ ").append(rel).append(" uses ").append(pair[0])
                        .append(" — ").append(pair[1]).append('\n');
                }
            }
            for (String[] problem : HorizonsDiagnostics.scanUnknownApis(rel, content, knownApis)) {
                unknownCalls++;
                api.append(problem[0].equals("ERROR") ? "✗ " : "⚠ ").append(rel)
                    .append(" — ").append(problem[1]);
                if (problem[2] != null) api.append(" — ").append(problem[2]);
                api.append('\n');
            }
        }
        if (unknownCalls == 0 && watched == 0) {
            api.append("✓ ").append(apiCalls).append(" love.* call(s) checked — all exist in LÖVE 12.0\n");
            report.good++;
        } else {
            api.insert(0, apiCalls + " love.* call(s) checked\n");
            report.bad += unknownCalls;
            report.warn += watched;
        }
        report.sections.add(new String[]{"LÖVE 12 API", api.toString().trim()});

        // ---- 4. require() dependency graph
        StringBuilder deps = new StringBuilder();
        List<String> unresolved = new ArrayList<>();
        int requireCount = 0;
        for (String rel : files) {
            if (!rel.endsWith(".lua")) continue;
            String content = host.readPluginFile(rel);
            if (content == null) continue;
            for (String name : extractRequires(content)) {
                requireCount++;
                if (!resolvesInProject(host, name)) unresolved.add(name + " (from " + rel + ")");
            }
        }
        if (requireCount == 0) {
            deps.append("✓ no require() dependencies — self-contained\n");
            report.good++;
        } else if (unresolved.isEmpty()) {
            deps.append("✓ ").append(requireCount)
                .append(" require() target(s) all resolve in the project\n");
            report.good++;
        } else {
            for (String u : unresolved) {
                deps.append("✗ require '").append(u).append("' does not resolve — install it or fix the path\n");
                report.bad++;
            }
        }
        report.sections.add(new String[]{"DEPENDENCIES", deps.toString().trim()});

        // ---- 5. upstream source probe
        String probe;
        try {
            java.net.HttpURLConnection conn = (java.net.HttpURLConnection)
                new java.net.URL(p.url).openConnection();
            conn.setRequestMethod("HEAD");
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(4000);
            conn.setInstanceFollowRedirects(true);
            int code = conn.getResponseCode();
            conn.disconnect();
            if (code >= 200 && code < 400) {
                probe = "✓ upstream reachable (HTTP " + code + ")";
                report.good++;
            } else {
                probe = "⚠ upstream answered HTTP " + code + " — repo may have moved";
                report.warn++;
            }
        } catch (Exception net) {
            probe = "— offline — source probe skipped";
        }
        report.sections.add(new String[]{"SOURCE",
            probe + "\n" + p.url + upstreamReleaseLine(report, p)});

        // ---- 6. verdict
        if (report.bad > 0) {
            report.verdict = "INCOMPATIBLE — fix the ✗ items";
        } else if (report.warn > 0) {
            report.verdict = "COMPATIBLE WITH WARNINGS";
        } else {
            report.verdict = "COMPATIBLE WITH LÖVE 12";
        }
        return report;
    }

    /** LÖVE 12 watchlist: {needle, note}. Real renames/removals only. */
    private static final String[][] LOVE12_WATCH = {
        {"love.graphics.setStencilTest", "replaced by love.graphics.setStencilMode / setStencilState in 12.0"},
        {"love.graphics.stencil", "replaced by love.graphics.setStencilMode / setStencilState in 12.0"},
        {"love.graphics.getStencilTest", "replaced by love.graphics.getStencilMode / getStencilState in 12.0"},
        {"love.math.noise", "replaced by love.math.perlinNoise or love.math.simplexNoise in 12.0"},
        {"love.graphics.newScreenshot", "returns an Image in 12.0 (was ImageData)"},
        {"Shader:sendColor", "accepts tables of floats in 12.0"},
        {"love.window.setTitle", "check the argument list (12.0 change)"},
        {"love.filesystem.mount", "check the full-path argument (12.0 change)"},
        {"love.event.quit", "restart argument variant changed in 12.0"},
        {"setMass", "density/mass setters renamed across physics in 12.0"},
    };

    /** Counts `love.<module>.<function>` occurrences in a source. */
    private static int countLoveCalls(String content) {
        java.util.regex.Matcher m = java.util.regex.Pattern
            .compile("\\blove\\.[a-zA-Z_][a-zA-Z0-9_]*\\.[a-zA-Z_][a-zA-Z0-9_]*")
            .matcher(content);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    /** Extracts require("name") / require 'name' targets from a source. */
    private static List<String> extractRequires(String content) {
        List<String> out = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern
            .compile("require\\s*\\(\\s*[\"']([^\"']+)[\"']\\s*\\)")
            .matcher(content);
        while (m.find()) out.add(m.group(1));
        return out;
    }

    /** True when a require name resolves in the project (lib/ tree or a
     *  LÖVE built-in module). */
    private static boolean resolvesInProject(Host host, String name) {
        String path = name.replace('.', '/');
        String[] candidates = {
            "lib/" + path + ".lua",
            "lib/" + path + "/init.lua",
            path + ".lua",
            path + "/init.lua",
        };
        for (String candidate : candidates) {
            if (host.readPluginFile(candidate) != null) return true;
        }
        String head = name.contains(".") ? name.substring(0, name.indexOf('.')) : name;
        return "love".equals(head) || "string".equals(head) || "table".equals(head)
            || "math".equals(head) || "os".equals(head) || "io".equals(head)
            || "coroutine".equals(head) || "utf8".equals(head) || "debug".equals(head);
    }

    // ------------------------------------------------------------- report UI

    private static void showReport(Activity activity, Host host, Plugin p, Report report) {
        final Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(HorizonsKit.smoothPanel(
            Workspace.SHEET_PANEL_TOP, Workspace.SHEET_PANEL_BOTTOM, Workspace.SHEET_BORDER));
        panel.setPadding(HorizonsKit.dp(20), HorizonsKit.dp(18), HorizonsKit.dp(20), HorizonsKit.dp(14));

        TextView brand = text(activity, "PLUGIN CHECK", 10, Workspace.SHEET_GOLD);
        brand.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        brand.setLetterSpacing(0.12f);
        panel.addView(brand);
        TextView title = text(activity, p.name + " · " + p.version, 20, Workspace.COLOR_TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, HorizonsKit.dp(4), 0, HorizonsKit.dp(2));
        panel.addView(title);

        int verdictColor = report.bad > 0 ? Workspace.COLOR_DANGER
            : report.warn > 0 ? Workspace.SHEET_GOLD : Workspace.COLOR_IMAGE;
        TextView verdict = text(activity, report.verdict, 12, verdictColor);
        verdict.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        verdict.setPadding(0, 0, 0, HorizonsKit.dp(8));
        panel.addView(verdict);

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        for (String[] section : report.sections) {
            TextView heading = text(activity, section[0], 10, Workspace.SHEET_GOLD);
            heading.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            heading.setPadding(0, HorizonsKit.dp(10), 0, HorizonsKit.dp(2));
            content.addView(heading, new LinearLayout.LayoutParams(-1, -2));
            TextView body = text(activity, section[1], 11, Workspace.COLOR_TEXT);
            body.setTypeface(Typeface.MONOSPACE);
            body.setTextIsSelectable(true);
            content.addView(body, new LinearLayout.LayoutParams(-1, -2));
        }

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(content, new android.view.ViewGroup.LayoutParams(-1, -2));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.setPadding(0, HorizonsKit.dp(10), 0, 0);

        TextView copy = text(activity, "COPY", 11, Workspace.COLOR_MUTED);
        copy.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        copy.setPadding(HorizonsKit.dp(12), HorizonsKit.dp(8), HorizonsKit.dp(12), HorizonsKit.dp(8));
        copy.setBackground(HorizonsKit.plate(Workspace.COLOR_FIELD, 6, true, false));
        HorizonsKit.hudPress(copy);
        copy.setOnClickListener(v -> {
            StringBuilder sb = new StringBuilder();
            sb.append("Horizon-Lite plugin check — ").append(p.name)
                .append(" v").append(p.version).append('\n');
            sb.append("verdict: ").append(report.verdict).append("\n\n");
            for (String[] section : report.sections) {
                sb.append(section[0]).append(":\n").append(section[1]).append("\n\n");
            }
            ClipboardManager clipboard = (ClipboardManager)
                activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("plugin check", sb.toString()));
                host.onResult("[plugin " + p.id + "] report copied to clipboard");
            }
        });
        actions.addView(copy, new LinearLayout.LayoutParams(-2, -2));

        TextView close = text(activity, activity.getString(R.string.cl_close), 13,
            Workspace.SHEET_GOLD);
        close.setTypeface(Typeface.DEFAULT_BOLD);
        close.setPadding(HorizonsKit.dp(16), HorizonsKit.dp(8), HorizonsKit.dp(4), HorizonsKit.dp(8));
        HorizonsKit.hudPress(close);
        close.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(-2, -2);
        closeLp.leftMargin = HorizonsKit.dp(10);
        actions.addView(close, closeLp);
        panel.addView(actions);

        dialog.setContentView(panel);
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        if (dialog.getWindow() != null) {
            int width = activity.getResources().getDisplayMetrics().widthPixels
                - HorizonsKit.dp(24);
            dialog.getWindow().setLayout(Math.min(HorizonsKit.dp(520), width),
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    // ------------------------------------------------------------- updates

    /** Newest release/tag per plugin id, filled by the last UPDATES scan and
     *  read by the per-plugin CHECK report. Thread-safe: a scan and a CHECK
     *  can run on their own threads at the same time. */
    private static final Map<String, String> UPSTREAM_VERSIONS = new ConcurrentHashMap<>();

    /** True while a scan runs. The Workshop (and its button) is rebuilt every
     *  time it opens, so the guard has to outlive the button. */
    private static volatile boolean updatesRunning;

    /** Connect and read timeout for one GitHub API request. */
    private static final int HTTP_TIMEOUT_MS = 5000;

    /** Most characters kept from one API reply; a release object is a few KB. */
    private static final int MAX_REPLY_CHARS = 256 * 1024;

    /** Pre-release words that sort below any number: "1.0-beta" is older than "1.0". */
    private static final String[] PRE_RELEASE = {"alpha", "beta", "rc", "pre", "dev",
        "nightly", "snapshot", "canary"};

    /** GitHub answered, but not with a version: rate limit, another HTTP
     *  error, or a repository with neither releases nor tags. */
    private static final class UpstreamRefused extends IOException {
        private static final long serialVersionUID = 1L;
        final boolean rateLimited;   // true when the hourly API budget is gone

        UpstreamRefused(String message, boolean rateLimited) {
            super(message);
            this.rateLimited = rateLimited;
        }
    }

    /** One plugin's outcome in an update scan. */
    private static final class UpdateRow {
        static final int UPDATE = 0, CURRENT = 1, UNREACHABLE = 2, UNKNOWN = 3;
        final Plugin plugin;
        final String upstream;   // newest release/tag, leading "v" removed; null when unreachable
        final String reason;     // why no version was found; null when simply unreachable
        final int state;

        UpdateRow(Plugin plugin, String upstream, String reason) {
            this.plugin = plugin;
            this.upstream = upstream == null ? null : stripLeadingV(upstream.trim());
            this.reason = reason;
            if (upstream == null) state = UNREACHABLE;
            else if (!looksLikeVersion(upstream) || !looksLikeVersion(plugin.version)) state = UNKNOWN;
            else state = compareVersions(plugin.version, upstream) < 0 ? UPDATE : CURRENT;
        }
    }

    /** Runs one update scan for the whole catalog. The button reads
     *  "CHECKING…" while the background thread works; the sheet (or an error
     *  notice) replaces it, and the label is always restored. */
    private static void runUpdatesScan(final Activity activity, final Host host, final TextView button) {
        if (updatesRunning) {
            CodeLoveNotice.show(activity, "update check already running — the result sheet opens shortly");
            return;
        }
        updatesRunning = true;
        button.setText("CHECKING…");
        new Thread(() -> {
            try {
                final List<UpdateRow> rows = scanUpdates();
                onUi(activity, () -> {
                    button.setText("UPDATES");
                    logUpdates(host, rows);
                    showUpdates(activity, rows);
                });
            } catch (final Exception e) {
                onUi(activity, () -> {
                    button.setText("UPDATES");
                    CodeLoveNotice.error(activity, "update check failed — "
                        + (e.getMessage() == null ? e.toString() : e.getMessage()));
                });
            } finally {
                updatesRunning = false;
            }
        }, "plugin-updates").start();
    }

    /** Runs an action on the UI thread unless the activity is already gone. */
    private static void onUi(Activity activity, Runnable action) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            action.run();
        });
    }

    /** Asks GitHub about every catalog plugin in turn. Never throws: a plugin
     *  whose upstream cannot be resolved simply becomes an "unreachable" row,
     *  and once the hourly rate limit is hit the rest are skipped, not asked. */
    private static List<UpdateRow> scanUpdates() {
        List<UpdateRow> rows = new ArrayList<>();
        UPSTREAM_VERSIONS.clear();
        Plugin[] all = catalog();
        for (int i = 0; i < all.length; i++) {
            Plugin p = all[i];
            String upstream = null, reason = null, rateLimit = null;
            try {
                upstream = fetchUpstreamVersion(p);
            } catch (UpstreamRefused e) {
                reason = e.getMessage();
                rateLimit = e.rateLimited ? reason : null;
            } catch (IOException offline) {
                reason = "offline or timed out";
            } catch (RuntimeException bug) {
                reason = "unexpected: " + bug;
            }
            if (upstream != null) UPSTREAM_VERSIONS.put(p.id, upstream);
            rows.add(new UpdateRow(p, upstream, reason));
            if (rateLimit != null) return skipRest(rows, all, i + 1, rateLimit);
        }
        return rows;
    }

    /** Closes a rate-limited scan: every plugin from {@code from} on becomes an
     *  "unreachable" row carrying the reason, without sending doomed requests. */
    private static List<UpdateRow> skipRest(List<UpdateRow> rows, Plugin[] all, int from, String reason) {
        for (; from < all.length; from++) rows.add(new UpdateRow(all[from], null, reason));
        return rows;
    }

    /** The CHECK UPDATES line of a CHECK report's SOURCE section: empty until
     *  an UPDATES scan cached this plugin's release. A newer upstream release is
     *  information only — it never changes the compatibility verdict. */
    private static String upstreamReleaseLine(Report report, Plugin p) {
        String upstream = UPSTREAM_VERSIONS.get(p.id);
        if (upstream == null) return "";
        String line = "CHECK UPDATES · upstream release: " + upstream + " (catalog has " + p.version + ")";
        if (!looksLikeVersion(upstream) || !looksLikeVersion(p.version)) {
            return "\n— " + line + " — cannot compare";
        }
        if (compareVersions(p.version, upstream) >= 0) return "\n✓ " + line;
        return "\n• " + line + " — INSTALL copies the vendored " + p.version;
    }

    // ---- GitHub

    /** Newest release of the plugin's GitHub repo, or its newest tag when
     *  there is no release; a leading "v" is removed.
     *  @throws UpstreamRefused when GitHub answered but not with a version
     *  @throws IOException    when the network did not cooperate at all */
    private static String fetchUpstreamVersion(Plugin p) throws IOException {
        String[] repo = githubRepo(p.url);
        if (repo == null) throw new UpstreamRefused("not a GitHub repository", false);
        String base = "https://api.github.com/repos/" + repo[0] + "/" + repo[1];
        String body = httpGet(base + "/releases/latest");
        String tag = body == null ? null : jsonString(body, "tag_name");
        if (tag != null) tag = tag.trim();
        if (tag == null || tag.isEmpty()) {       // no release (404 or empty): newest tag
            body = httpGet(base + "/tags?per_page=100");
            if (body == null) throw new UpstreamRefused("repository not found on GitHub", false);
            tag = newestTag(body);
        }
        if (tag == null) throw new UpstreamRefused("no releases or tags", false);
        return stripLeadingV(tag);
    }

    /** Picks the newest tag out of a /tags reply. GitHub does not sort tags by
     *  version, so the highest version wins; the first name is kept when none
     *  of them looks like a version (reported as "unknown", never misjudged). */
    private static String newestTag(String json) {
        String best = null, first = null;
        for (int at = json.indexOf("\"name\""); at >= 0; at = json.indexOf("\"name\"", at + 6)) {
            String name = jsonString(json, "name", at);
            if (name == null || name.trim().isEmpty()) continue;
            name = name.trim();
            if (first == null) first = name;
            if (looksLikeVersion(name) && (best == null || compareVersions(name, best) > 0)) best = name;
        }
        return best != null ? best : first;
    }

    /** GETs a URL with 5 s timeouts. Returns the body for 2xx and null for
     *  404; every other status (403/429 rate limit, 5xx…) is refused. */
    private static String httpGet(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(HTTP_TIMEOUT_MS);
            conn.setReadTimeout(HTTP_TIMEOUT_MS);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "horizons-lite-workshop");
            int code = conn.getResponseCode();
            if (code == 404) return null;
            if ((code == 403 && "0".equals(conn.getHeaderField("X-RateLimit-Remaining"))) || code == 429) {
                throw new UpstreamRefused(rateLimitMessage(conn), true);
            }
            if (code < 200 || code >= 300) throw new UpstreamRefused("GitHub answered HTTP " + code, false);
            return readUtf8(conn.getInputStream());
        } finally {
            conn.disconnect();
        }
    }

    /** "GitHub rate limit reached — retry in about 42 min", worked out from the
     *  reset time GitHub sends; a plain hint when that header is missing or odd. */
    private static String rateLimitMessage(HttpURLConnection conn) {
        long minutes = -1;
        try {
            long resetMs = Long.parseLong(conn.getHeaderField("X-RateLimit-Reset")) * 1000L;
            minutes = (resetMs - System.currentTimeMillis() + 59999L) / 60000L;   // rounded up
        } catch (NumberFormatException ignored) {
            // no usable header: fall through to the generic hint
        }
        if (minutes < 1 || minutes > 60) return "GitHub rate limit reached — retry later";
        return "GitHub rate limit reached — retry in about " + minutes + " min";
    }

    /** Reads a stream as UTF-8 text, keeping at most MAX_REPLY_CHARS. */
    private static String readUtf8(InputStream in) throws IOException {
        InputStreamReader reader = new InputStreamReader(in, "UTF-8");
        StringBuilder out = new StringBuilder();
        char[] buffer = new char[4096];
        int n;
        while (out.length() < MAX_REPLY_CHARS && (n = reader.read(buffer)) > 0) {
            out.append(buffer, 0, n);
        }
        return out.toString();
    }

    /** Tiny JSON reader for one string field: finds `"key"` and returns the
     *  next quoted string with escapes resolved, or null when there is none. */
    private static String jsonString(String json, String key) {
        return jsonString(json, key, 0);
    }

    /** {@code jsonString} starting the search at {@code from}. */
    private static String jsonString(String json, String key, int from) {
        if (json == null) return null;
        String token = "\"" + key + "\"";
        int at = json.indexOf(token, from);
        if (at < 0) return null;
        int colon = json.indexOf(':', at + token.length());
        if (colon < 0) return null;
        int p = colon + 1;
        while (p < json.length() && Character.isWhitespace(json.charAt(p))) p++;
        if (p >= json.length() || json.charAt(p) != '"') return null;   // not a string value
        StringBuilder value = new StringBuilder();
        for (int i = p + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) { value.append(json.charAt(++i)); continue; }
            if (c == '"') return value.toString();
            value.append(c);
        }
        return null;
    }

    /** Splits a GitHub repo URL into {owner, repo}; null for anything else. */
    private static String[] githubRepo(String url) {
        String s = url == null ? "" : url.trim();
        int scheme = s.indexOf("://");
        if (scheme >= 0) s = s.substring(scheme + 3);
        if (s.startsWith("www.")) s = s.substring(4);
        if (!s.regionMatches(true, 0, "github.com/", 0, "github.com/".length())) return null;
        String[] parts = s.substring("github.com/".length()).split("/");
        if (parts.length < 2 || parts[0].isEmpty() || parts[1].isEmpty()) return null;
        String repo = parts[1].endsWith(".git") ? parts[1].substring(0, parts[1].length() - 4) : parts[1];
        return repo.isEmpty() ? null : new String[]{parts[0], repo};
    }

    // ---- versions

    /** "v1.4" → "1.4"; anything else (including "version-2") is unchanged. */
    private static String stripLeadingV(String tag) {
        boolean prefixed = tag.length() > 1 && (tag.charAt(0) == 'v' || tag.charAt(0) == 'V')
            && Character.isDigit(tag.charAt(1));
        return prefixed ? tag.substring(1) : tag;
    }

    /** True when a string looks like a version number (a digit after an
     *  optional "v"). Anything else is reported as unknown, never judged. */
    private static boolean looksLikeVersion(String s) {
        String v = stripLeadingV(s == null ? "" : s.trim());
        return !v.isEmpty() && Character.isDigit(v.charAt(0));
    }

    /** Tolerant compare of two version strings that both lookLikeVersion:
     *  split on . - _ +, numeric parts as numbers, other parts as words,
     *  missing parts count as 0. Negative when a is older than b, 0 when equal. */
    private static int compareVersions(String a, String b) {
        String[] pa = splitVersion(a), pb = splitVersion(b);
        int parts = Math.max(pa.length, pb.length);
        for (int i = 0; i < parts; i++) {
            String x = i < pa.length ? pa[i] : "0";
            String y = i < pb.length ? pb[i] : "0";
            int c = compareParts(x, y);
            if (c != 0) return c < 0 ? -1 : 1;
        }
        return 0;
    }

    /** Splits a version into its parts: "1.4.0-beta" → {1, 4, 0, beta}. */
    private static String[] splitVersion(String version) {
        return stripLeadingV(version.trim()).split("[.\\-+_]+");
    }

    /** Orders one version part against another: numbers numerically, then
     *  pre-release words, then plain words lexically. */
    private static int compareParts(String x, String y) {
        if (isDigits(x) && isDigits(y)) return compareDigits(x, y);
        boolean preX = isPreRelease(x), preY = isPreRelease(y);
        if (preX != preY) return preX ? -1 : 1;
        return x.compareTo(y);
    }

    /** True for pre-release parts such as "beta", "rc2" or "dev-3". */
    private static boolean isPreRelease(String part) {
        String p = part.toLowerCase(Locale.ROOT);
        for (String word : PRE_RELEASE) {
            if (p.startsWith(word)) return true;
        }
        return false;
    }

    /** True when every character is a digit (false for ""). */
    private static boolean isDigits(String s) {
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) return false;
        }
        return true;
    }

    /** Orders two digit strings as numbers without parsing them (no overflow). */
    private static int compareDigits(String x, String y) {
        String a = x.replaceFirst("^0+(?!$)", ""), b = y.replaceFirst("^0+(?!$)", "");
        if (a.length() != b.length()) return a.length() < b.length() ? -1 : 1;
        return a.compareTo(b);
    }

    // ---- updates sheet

    /** Result sheet for an update scan: summary, notes, then one row per plugin. */
    private static void showUpdates(Activity activity, List<UpdateRow> rows) {
        final Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(HorizonsKit.smoothPanel(
            Workspace.SHEET_PANEL_TOP, Workspace.SHEET_PANEL_BOTTOM, Workspace.SHEET_BORDER));
        panel.setPadding(HorizonsKit.dp(20), HorizonsKit.dp(18), HorizonsKit.dp(20), HorizonsKit.dp(14));
        addUpdateHeader(activity, panel, rows);

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        addNote(activity, content,
            "INSTALL copies the vendored version — it does not download a newer release.");
        addNote(activity, content,
            "Tap a gold row to open the source repo in the browser; Releases lists the newest version.");
        if (countState(rows, UpdateRow.UNREACHABLE) == rows.size()) {
            addNote(activity, content, "Nothing answered — the device may be offline, or GitHub's "
                + "anonymous rate limit (60 requests per hour) is used up.");
        }
        for (UpdateRow row : rows) addUpdateRow(activity, content, row);

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(content, new android.view.ViewGroup.LayoutParams(-1, -2));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout actions = new LinearLayout(activity);
        actions.setGravity(Gravity.END);
        actions.setPadding(0, HorizonsKit.dp(10), 0, 0);
        TextView close = text(activity, activity.getString(R.string.cl_close), 13, Workspace.SHEET_GOLD);
        close.setTypeface(Typeface.DEFAULT_BOLD);
        close.setPadding(HorizonsKit.dp(16), HorizonsKit.dp(8), HorizonsKit.dp(4), HorizonsKit.dp(8));
        HorizonsKit.hudPress(close);
        close.setOnClickListener(v -> dialog.dismiss());
        actions.addView(close, new LinearLayout.LayoutParams(-2, -2));
        panel.addView(actions);

        dialog.setContentView(panel);
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        if (dialog.getWindow() != null) {
            int width = activity.getResources().getDisplayMetrics().widthPixels - HorizonsKit.dp(24);
            dialog.getWindow().setLayout(Math.min(HorizonsKit.dp(520), width),
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    /** Brand, title and the coloured summary line at the top of the sheet. */
    private static void addUpdateHeader(Activity activity, LinearLayout panel, List<UpdateRow> rows) {
        TextView brand = text(activity, "HORIZON-LITE · WORKSHOP", 10, Workspace.SHEET_GOLD);
        brand.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        brand.setLetterSpacing(0.12f);
        panel.addView(brand);
        TextView title = text(activity, "PLUGIN UPDATES", 20, Workspace.COLOR_TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, HorizonsKit.dp(4), 0, HorizonsKit.dp(2));
        panel.addView(title);
        int updates = countState(rows, UpdateRow.UPDATE);
        TextView summary = text(activity, updatesSummary(rows), 12,
            updates > 0 ? Workspace.SHEET_GOLD : Workspace.COLOR_MUTED);
        summary.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        summary.setPadding(0, 0, 0, HorizonsKit.dp(8));
        panel.addView(summary);
    }

    /** One muted explanatory line in the updates sheet. */
    private static void addNote(Activity activity, LinearLayout content, String note) {
        TextView line = text(activity, note, 11, Workspace.COLOR_MUTED);
        line.setPadding(0, HorizonsKit.dp(2), 0, HorizonsKit.dp(2));
        content.addView(line, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Adds one result row; a row with an update opens the source repo when tapped. */
    private static void addUpdateRow(Activity activity, LinearLayout content, UpdateRow row) {
        boolean update = row.state == UpdateRow.UPDATE;
        TextView line = text(activity, rowText(row), 11, update ? Workspace.SHEET_GOLD : Workspace.COLOR_MUTED);
        line.setTypeface(Typeface.MONOSPACE, update ? Typeface.BOLD : Typeface.NORMAL);
        line.setPadding(0, HorizonsKit.dp(4), 0, HorizonsKit.dp(4));
        if (update) {
            HorizonsKit.hudPress(line);
            line.setOnClickListener(v -> openUrl(activity, row.plugin.url));
        }
        content.addView(line, new LinearLayout.LayoutParams(-1, -2));
    }

    /** The text of one row: "name  catalog → upstream  UPDATE AVAILABLE", etc. */
    private static String rowText(UpdateRow row) {
        Plugin p = row.plugin;
        if (row.state == UpdateRow.UPDATE) {
            return p.name + "  " + p.version + " → " + row.upstream + "  UPDATE AVAILABLE";
        }
        if (row.state == UpdateRow.CURRENT) {
            return p.name + "  " + p.version + " = " + row.upstream + "  up to date";
        }
        if (row.state == UpdateRow.UNKNOWN) {
            return p.name + "  " + p.version + " vs " + row.upstream + "  version unknown";
        }
        return p.name + "  upstream unreachable" + (row.reason == null ? "" : " — " + row.reason);
    }

    /** "3 updates available · 9 up to date · 2 unreachable", plus " · n unknown" when any. */
    private static String updatesSummary(List<UpdateRow> rows) {
        int updates = countState(rows, UpdateRow.UPDATE), unknown = countState(rows, UpdateRow.UNKNOWN);
        return updates + (updates == 1 ? " update available" : " updates available")
            + " · " + countState(rows, UpdateRow.CURRENT) + " up to date"
            + " · " + countState(rows, UpdateRow.UNREACHABLE) + " unreachable"
            + (unknown > 0 ? " · " + unknown + " unknown" : "");
    }

    /** Number of rows in a given state. */
    private static int countState(List<UpdateRow> rows, int state) {
        int n = 0;
        for (UpdateRow row : rows) {
            if (row.state == state) n++;
        }
        return n;
    }

    /** Short console summary of a scan; the sheet carries the detail. */
    private static void logUpdates(Host host, List<UpdateRow> rows) {
        host.onResult("[workshop] updates — " + updatesSummary(rows));
        for (UpdateRow row : rows) {
            if (row.state == UpdateRow.UPDATE) {
                host.onResult("[workshop] update available: " + row.plugin.name + " "
                    + row.plugin.version + " → " + row.upstream);
            }
        }
    }

    /** Opens a URL in the browser; without one, a notice replaces the crash. */
    private static void openUrl(Activity activity, String url) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception ignored) {
            CodeLoveNotice.error(activity, "no app can open " + url);
        }
    }

    private static TextView text(Activity a, String s, int size, int color) {
        TextView v = new TextView(a);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }
}
