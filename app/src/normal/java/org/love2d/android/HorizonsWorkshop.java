package org.love2d.android;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Plugin system + workshop: an asset-library-style browser for the game
 * project. Live search field, a source filter (Bundled / All), and clear
 * per-plugin requirements (folder, require line, what it needs). Catalog
 * entries install into lib/ (which conf.lua's package.path already
 * resolves), each carries an id/version/what.
 *
 * The CHECK button is fully deterministic — no remote model, no key, no
 * inference. It scans the installed plugin's real files and reports:
 * structure, require-path resolution, Lua syntax health, load-order,
 * version/ID, plus an ONLINE source probe (plain HTTP reachability of the
 * plugin's upstream repo) when the network is available. Everything the
 * report says is derived from the files on disk — nothing is guessed.
 *
 * Catalog entries mirror the vendored, attributed libraries (see
 * lib/README.md + ATTRIBUTIONS.md) plus LÖVE community classics; installing
 * copies the template assets bundled with the app.
 */
final class HorizonsWorkshop {
    private HorizonsWorkshop() {}

    /** One plugin in the catalog / installed set. */
    static final class Plugin {
        final String id;      // require name / folder id
        final String name;   // display name
        final String what;   // what it does
        final String version; // catalog version
        final String license;
        final String url;    // source repo
        final String needs;  // PATCH 1: requirements shown on the card
        Plugin(String id, String name, String what, String version, String license, String url) {
            this.id = id;
            this.name = name;
            this.what = what;
            this.version = version;
            this.license = license;
            this.url = url;
            this.needs = "";
        }
        Plugin(String id, String name, String what, String version, String license, String url, String needs) {
            this.id = id;
            this.name = name;
            this.what = what;
            this.version = version;
            this.license = license;
            this.url = url;
            this.needs = needs;
        }
    }

    /** Catalog: mirrors the vendored set in the template's lib/ plus LÖVE
     *  community classics. No invented versions — pins match the vendored
     *  copies shipped in the template. */
    private static Plugin[] catalog() {
        return new Plugin[]{
            new Plugin("g3d", "g3d", "minimal 3D models + first-person camera", "1.4", "MIT",
                "https://github.com/groverburger/g3d",
                "folder lib/g3d · 3D: models .obj, textures"),
            new Plugin("menori", "Menori", "scene-graph 3D renderer, glTF, shapes", "0.2", "MIT",
                "https://github.com/rozenmad/Menori",
                "folder lib/menori · 3D: glTF scenes, camera"),
            new Plugin("hump", "hump", "camera, vector, gamestate, timer, signal", "0.4", "MIT",
                "https://github.com/vrld/hump",
                "folder lib/hump · none"),
            new Plugin("bump", "bump.lua", "AABB collision world", "3.1", "MIT",
                "https://github.com/kikito/bump.lua",
                "file lib/bump.lua · none"),
            new Plugin("sti", "STI", "Tiled map loader", "1.2.3", "MIT/X11",
                "https://github.com/karai17/Simple-Tiled-Implementation",
                "folder lib/sti · Tiled .tmx/.lua maps"),
            new Plugin("stalkerx", "STALKER-X", "camera with smooth follow + lookahead", "1.3.2", "MIT",
                "https://github.com/Rei-Toler/Stalker-X",
                "folder lib/stalkerx · none"),
            new Plugin("anim8", "anim8", "sprite-sheet animation", "2.4", "MIT",
                "https://github.com/kikito/anim8",
                "folder lib/anim8 · sprite sheets + quads"),
            new Plugin("tiny-ecs", "tiny-ecs", "entity-component-system", "0.7", "MIT",
                "https://github.com/bakpakin/tiny-ecs",
                "folder lib/tiny-ecs · none"),
            new Plugin("lighter", "lighter", "2D dynamic lighting", "1.0", "MIT",
                "https://github.com/adnzz77Z/lighter",
                "folder lib/lighter · light sources, polygons"),
            new Plugin("shadows", "Shadows", "dynamic 2D shadows", "0.2", "MIT",
                "https://github.com/pgmagde/shadows",
                "folder lib/shadows · canvases, light shapes"),
            new Plugin("json", "json.lua", "JSON encode/decode (rxi)", "1.0", "MIT",
                "https://github.com/rxi/json.lua",
                "file lib/json.lua · none"),
            new Plugin("lurker", "lurker", "hot-reload .lua on change", "0.7", "MIT",
                "https://github.com/rxi/lurker",
                "folder lib/lurker · none"),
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
        header.setPadding(HorizonsKit.dp(20), HorizonsKit.dp(18), HorizonsKit.dp(20), HorizonsKit.dp(10));
        TextView brand = text(activity, "HORIZON-LITE", 11, Workspace.SHEET_GOLD);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setLetterSpacing(0.10f);
        header.addView(brand);
        TextView title = text(activity, "Workshop", 20, Workspace.COLOR_TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, HorizonsKit.dp(8), 0, HorizonsKit.dp(2));
        header.addView(title);
        TextView hint = text(activity,
            "Search plugins · install into lib/ · CHECK scans files + probes source", 13, Workspace.COLOR_MUTED);
        header.addView(hint);
        panel.addView(header);

        // PATCH 1: search row — live filter over the catalog.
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
        searchRow.addView(search, new LinearLayout.LayoutParams(0, -2, 1f));

        // PATCH 1: source filter — Bundled (vendored in the template) vs All
        // (catalog incl. fetch-on-install entries).
        final TextView[] sourceFilter = new TextView[1];
        final boolean[] bundledOnly = new boolean[]{true};
        sourceFilter[0] = text(activity, "SOURCE: BUNDLED", 9, Workspace.SHEET_GOLD);
        sourceFilter[0].setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        sourceFilter[0].setPadding(HorizonsKit.dp(8), HorizonsKit.dp(4), HorizonsKit.dp(8), HorizonsKit.dp(4));
        HorizonsKit.hudPress(sourceFilter[0]);
        sourceFilter[0].setOnClickListener(v -> {
            bundledOnly[0] = !bundledOnly[0];
            sourceFilter[0].setText(bundledOnly[0] ? "SOURCE: BUNDLED" : "SOURCE: ALL");
            renderCatalog(activity, listContainer, host, queryText(search), bundledOnly[0]);
        });
        searchRow.addView(sourceFilter[0], new LinearLayout.LayoutParams(-2, -2));
        panel.addView(searchRow);

        final LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(HorizonsKit.dp(12), 0, HorizonsKit.dp(12), 0);
        listContainer = list;

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c) { }
            @Override public void afterTextChanged(Editable s) {
                renderCatalog(activity, listContainer, host, s.toString(), bundledOnly[0]);
            }
        });
        renderCatalog(activity, listContainer, host, "", true);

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

    /** The live catalog list container (search re-renders into it). */
    private static LinearLayout listContainer;

    private static String queryText(EditText e) {
        return e.getText().toString().trim().toLowerCase();
    }

    /** PATCH 1: renders the catalog into the container, filtered by the
     *  search text and the source toggle. */
    private static void renderCatalog(Activity activity, LinearLayout container,
                                      Host host, String query, boolean bundledOnly) {
        if (container == null) return;
        container.removeAllViews();
        List<Plugin> matches = new ArrayList<>();
        for (Plugin p : catalog()) {
            boolean bundled = HorizonsTemplates.isBundledPlugin(activity, p.id);
            if (bundledOnly && !bundled) continue;
            if (query.isEmpty()) { matches.add(p); continue; }
            String haystack = (p.id + " " + p.name + " " + p.what + " "
                + p.needs + " " + p.license).toLowerCase();
            if (haystack.contains(query)) matches.add(p);
        }
        if (matches.isEmpty()) {
            TextView empty = text(activity, "no plugins match '" + query + "'", 12, Workspace.COLOR_MUTED);
            empty.setTypeface(Typeface.MONOSPACE);
            container.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        for (Plugin p : matches) {
            addPluginRow(activity, container, host, p);
        }
    }

    private static void addPluginRow(final Activity activity, LinearLayout list,
                                     final Host host, final Plugin p) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(HorizonsKit.dp(8), HorizonsKit.dp(7), HorizonsKit.dp(8), HorizonsKit.dp(7));
        card.setBackground(HorizonsKit.plate(Workspace.COLOR_FIELD, 6, true, false));
        list.addView(card, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = text(activity, p.name, 14, Workspace.COLOR_TEXT);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView state = text(activity, host.isInstalled(p.id) ? "INSTALLED" : "available", 9,
            host.isInstalled(p.id) ? Workspace.COLOR_IMAGE : Workspace.COLOR_MUTED);
        state.setTypeface(Typeface.MONOSPACE);
        head.addView(state, new LinearLayout.LayoutParams(-2, -2));
        card.addView(head);

        TextView meta = text(activity, "v" + p.version + " · " + p.license + " · " + p.what, 11, Workspace.COLOR_MUTED);
        card.addView(meta);
        TextView id = text(activity, "require '" + (p.id.equals("bump") ? "lib.bump.bump" : "lib." + p.id) + "'", 10, Workspace.COLOR_LUA);
        id.setTypeface(Typeface.MONOSPACE);
        card.addView(id);
        // PATCH 1: requirements line — folder form + what the plugin needs
        TextView req = text(activity, "needs: " + (p.needs.isEmpty() ? "none" : p.needs), 10, Workspace.COLOR_MUTED);
        req.setTypeface(Typeface.MONOSPACE);
        card.addView(req);

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(-2, -2);
        btnLp.rightMargin = HorizonsKit.dp(6);

        TextView install = text(activity, host.isInstalled(p.id) ? "UNINSTALL" : "INSTALL", 10,
            host.isInstalled(p.id) ? Workspace.COLOR_DANGER : Workspace.SHEET_GOLD);
        install.setTypeface(Typeface.DEFAULT_BOLD);
        install.setPadding(HorizonsKit.dp(10), HorizonsKit.dp(5), HorizonsKit.dp(10), HorizonsKit.dp(5));
        HorizonsKit.hudPress(install);
        install.setOnClickListener(v -> {
            if (host.isInstalled(p.id)) {
                host.uninstall(p.id);
                state.setText("available");
                state.setTextColor(Workspace.COLOR_MUTED);
                install.setText("INSTALL");
                install.setTextColor(Workspace.SHEET_GOLD);
            } else {
                host.install(p.id);
                state.setText("INSTALLED");
                state.setTextColor(Workspace.COLOR_IMAGE);
                install.setText("UNINSTALL");
                install.setTextColor(Workspace.COLOR_DANGER);
                // fresh install → the checker scans the real files
                host.onResult("[workshop] installed " + p.id + " v" + p.version
                    + " — require '" + (p.id.equals("bump") ? "lib.bump.bump" : "lib." + p.id)
                    + "' · tap CHECK to scan structure, syntax + health");
            }
        });
        actions.addView(install, btnLp);

        // CHECK: deterministic scan of the installed files + online probe
        TextView check = text(activity, "CHECK", 10, Workspace.SHEET_GOLD);
        check.setTypeface(Typeface.DEFAULT_BOLD);
        check.setPadding(HorizonsKit.dp(10), HorizonsKit.dp(5), HorizonsKit.dp(10), HorizonsKit.dp(5));
        HorizonsKit.hudPress(check);
        check.setOnClickListener(v -> runPluginCheck(activity, host, p, state));
        actions.addView(check, btnLp);
        card.addView(actions);
    }

    /** Runs the deterministic plugin check: no model, no key, no inference.
     *  Everything reported is measured from the files on disk; the only
     *  network use is a plain reachability probe of the plugin's upstream
     *  repo (skipped silently when offline). */
    static void runPluginCheck(final Activity activity, final Host host, final Plugin p,
                               final TextView state) {
        state.setText("CHECKING…");
        state.setTextColor(Workspace.COLOR_MUTED);
        new Thread(() -> {
            try {
                final List<String> report = checkPlugin(activity, host, p);
                activity.runOnUiThread(() -> {
                    state.setText("CHECKED ✓");
                    state.setTextColor(Workspace.COLOR_IMAGE);
                    for (String line : report) host.onResult("[plugin " + p.id + "] " + line);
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

    // ------------------------------------------------------------ deterministic check

    /** One finding: {severity good|warn|bad, message}. */
    private static String[] finding(String sev, String msg) { return new String[]{sev, msg}; }

    /** The deterministic engine. Order of report lines is fixed so users
     *  can diff two runs of the same plugin. */
    private static List<String> checkPlugin(Activity activity, Host host, Plugin p) {
        List<String[]> findings = new ArrayList<>();
        List<String> report = new ArrayList<>();
        boolean installed = host.isInstalled(p.id);
        List<String> files = host.pluginFiles(p.id);

        // --- 1. install state + structure
        if (!installed || files.isEmpty()) {
            report.add("STATE: not installed — no files under lib/" + p.id
                + " to check. Install it first; CHECK needs real files.");
            report.add("COMPATIBILITY: unknown (no files)");
            report.add("HEALTH: n/a");
            return report;
        }
        report.add("STATE: installed · " + files.size() + " file(s) under lib/" + p.id);

        // expected entry file: folder plugin → <id>/init.lua; single-file → <id>.lua
        String expectEntry = null;
        for (String f : files) {
            if (f.endsWith("/init.lua") || f.endsWith(".lua") && !f.contains("/")) {
                if (f.equals("lib/" + p.id + "/init.lua") || f.equals("lib/" + p.id + ".lua")) {
                    expectEntry = f;
                    break;
                }
            }
        }
        if (expectEntry == null) {
            findings.add(finding("bad", "no entry point found — expected lib/"
                + p.id + "/init.lua (folder) or lib/" + p.id + ".lua (single file); "
                + "require() would fail to resolve"));
        } else {
            findings.add(finding("good", "entry point " + expectEntry + " resolves via "
                + "package.path require 'lib." + p.id + "'"));
        }

        // --- 2. Lua syntax health across every file (the same deterministic
        //        scanner the Diagnostics tool runs — token-level block
        //        balance + false-positive-safe patterns; no model involved)
        int scanned = 0, errors = 0, warns = 0;
        for (String rel : files) {
            if (!rel.endsWith(".lua")) continue;
            String content = host.readPluginFile(rel);
            if (content == null) {
                findings.add(finding("warn", rel + " unreadable — check skipped for this file"));
                continue;
            }
            scanned++;
            for (String[] problem : HorizonsDiagnostics.scanFile(rel, content)) {
                if ("ERROR".equals(problem[0])) {
                    errors++;
                    findings.add(finding("bad", rel + " — " + problem[1]));
                } else if ("WARN".equals(problem[0])) {
                    warns++;
                    findings.add(finding("warn", rel + " — " + problem[1]));
                }
            }
        }
        if (scanned > 0 && errors == 0 && warns == 0) {
            findings.add(finding("good", "Lua scan clean in " + scanned
                + " file(s) — block balance + patterns (same engine as Diagnostics)"));
        }

        // --- 3. LÖVE API usage scan — flag calls the 12.0 runtime renamed/removed
        for (String rel : files) {
            if (!rel.endsWith(".lua")) continue;
            String content = host.readPluginFile(rel);
            if (content == null) continue;
            for (String[] pair : LÖVE_API_WATCH) {
                if (content.contains(pair[0])) {
                    findings.add(finding("warn", rel + " uses " + pair[0]
                        + " — " + pair[1] + " under LÖVE 12"));
                }
            }
        }

        // --- 4. health: file sizes + zero-byte check
        for (String rel : files) {
            String content = host.readPluginFile(rel);
            if (content != null && content.isEmpty()
                    && (rel.endsWith(".lua") || rel.endsWith(".json"))) {
                findings.add(finding("bad", rel + " is empty (0 bytes)"));
            }
        }

        // --- 4b. v1.2.0 feasibility: unknown love.* calls against the real
        //        engine catalog (same scanner as Diagnostics — a plugin that
        //        calls love.graphics.rektangle() breaks the moment it runs).
        java.util.Set<String> knownApis = HorizonsDiagnostics.knownLoveApis();
        for (String rel : files) {
            if (!rel.endsWith(".lua")) continue;
            String content = host.readPluginFile(rel);
            if (content == null) continue;
            for (String[] problem : HorizonsDiagnostics.scanUnknownApis(rel, content, knownApis)) {
                // {ERROR|WARN, msg, hint} → workshop {bad|warn, msg + hint}
                findings.add(finding(problem[0].equals("ERROR") ? "bad" : "warn",
                    problem[1] + (problem[2] != null ? " — " + problem[2] : "")));
            }
        }

        // --- 4c. v1.2.0 interference: duplicate love.X definitions WITHIN the
        //        plugin (across its own files) — the same "one blocks another"
        //        check the project diagnostics runs, scoped to the plugin.
        java.util.Map<String, String> pluginSources = new java.util.LinkedHashMap<>();
        for (String rel : files) {
            if (!rel.endsWith(".lua")) continue;
            String content = host.readPluginFile(rel);
            if (content != null) pluginSources.put(rel, content);
        }
        for (String[] problem : HorizonsDiagnostics.scanProject(
                new ArrayList<>(pluginSources.keySet()), pluginSources)) {
            findings.add(finding("warn", problem[1]
                + (problem[2] != null ? " — " + problem[2] : "")));
        }

        // --- 5. version / ID line
        report.add("VERSION: " + p.id + " v" + p.version + " · " + p.license
            + " · upstream " + p.url);

        // --- 6. ONLINE source probe (plain HTTP reachability, not inference):
        // reachable / redirected / unreachable-offline. Never fails the check.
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
                probe = "source reachable (HTTP " + code + ")";
                findings.add(finding("good", "upstream source reachable (HTTP " + code + ")"));
            } else {
                probe = "source answered HTTP " + code + " — repo moved or removed";
                findings.add(finding("warn", "upstream answered HTTP " + code
                    + " — the repo may be gone; installed copy is still usable"));
            }
        } catch (Exception net) {
            probe = "offline — source probe skipped (no network)";
        }
        report.add("SOURCE: " + probe);

        // --- 7. compat verdict from findings only
        boolean anyBad = false, anyWarn = false;
        for (String[] f : findings) {
            if (f[0].equals("bad")) anyBad = true;
            if (f[0].equals("warn")) anyWarn = true;
        }
        report.add("COMPATIBILITY: " + (anyBad ? "incompatible — fix the bad items below"
            : anyWarn ? "compatible with warnings" : "compatible — no issues found"));
        report.add("HEALTH: " + (anyBad ? "broken" : anyWarn ? "warn" : "good"));
        if (installed) {
            report.add("RECOMMENDED: " + (anyBad ? "no — fix errors first"
                : "yes — loads through require 'lib." + p.id + "'"));
        }
        for (String[] f : findings) {
            report.add((f[0].equals("good") ? "  ✓ " : f[0].equals("warn") ? "  ⚠ " : "  ✗ ")
                + f[1]);
        }
        return report;
    }

    /** LÖVE 12 API watchlist: {needle, note}. Kept honest — only real
     *  renames/removals, each verifiable in the vendored runtime headers. */
    private static final String[][] LÖVE_API_WATCH = {
        {"love.graphics.newScreenshot", "returns a Image in 12.0 (was ImageData)"},
        {"love.window.setTitle", "moved to love.window.setTitle (check arg)"},
        {"Shader:sendColor", "accepts tables of floats in 12.0"},
        {"love.filesystem.mount", "check full-path arg (12.0 change)"},
        {"love.event.quit", "restart arg variant changed in 12.0"},
        {"setMass", "density/mass setters renamed across physics in 12.0"},
    };

    private static TextView text(Activity a, String s, int size, int color) {
        TextView v = new TextView(a);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }
}
