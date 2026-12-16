package org.love2d.android;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Horizon-Lite typed file creation + game project scaffolding.
 *
 * Choosing a file type auto-places the new file in the Defold-style layout
 * (game/entities, game/scenes, data/items...) and fills in a runnable
 * boilerplate that uses the horizons framework (lib/horizons).
 */
final class HorizonsTemplates {
    private HorizonsTemplates() {}

    static final String[] TYPE_IDS = {
        "script", "entity", "scene", "biome", "item", "ui", "data", "plain"
    };
    static final String[] TYPE_LABELS = {
        "Script — game module",
        "Entity — world object (Godot-style node)",
        "Scene — full screen / level",
        "World layer — chunk generation rules",
        "Item — item definition",
        "UI — HUD / menu screen",
        "Config — balance table",
        "Plain file — no template"
    };
    static final String[] TYPE_FOLDERS = {
        "game",
        "game/entities",
        "game/scenes",
        "game/world",
        "data/items",
        "game/ui",
        "data/config",
        ""
    };
    static final String[] TYPE_DEFAULT_NAMES = {
        "mymodule", "slime", "mylevel", "desert", "gem", "shop", "difficulty", "notes"
    };

    interface TypePicked {
        void onPicked(String typeId);
    }

    /** Show the type chooser (Horizons-styled sheet). */
    static void chooseType(Activity activity, TypePicked callback) {
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(activity, 20), dp(activity, 22), dp(activity, 20), dp(activity, 16));
        body.setBackground(background(activity, Workspace.COLOR_PANEL, 18, false));
        body.setClipToOutline(true);

        TextView brand = text(activity, "HORIZON-LITE", 11, Workspace.COLOR_FOLDER);
        brand.setLetterSpacing(0.18f);
        body.addView(brand);
        TextView heading = text(activity, "New game file", 20, Workspace.COLOR_TEXT);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setPadding(0, dp(activity, 6), 0, 0);
        body.addView(heading);
        TextView desc = text(activity, "Pick what to create — it lands in the right folder with starter code.",
                13, Workspace.COLOR_MUTED);
        desc.setPadding(0, dp(activity, 8), 0, dp(activity, 6));
        body.addView(desc);

        ScrollView scroll = new ScrollView(activity);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < TYPE_IDS.length; i++) {
            final String typeId = TYPE_IDS[i];
            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setClickable(true);
            card.setFocusable(true);
            card.setBackground(background(activity, Workspace.COLOR_FIELD, 12, true));
            TextView name = text(activity, TYPE_LABELS[i], 14, Workspace.COLOR_TEXT);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            name.setPadding(dp(activity, 14), dp(activity, 10), dp(activity, 14), dp(activity, 2));
            TextView where = text(activity, targetHint(typeId), 12, Workspace.COLOR_MUTED);
            where.setPadding(dp(activity, 14), 0, dp(activity, 14), dp(activity, 10));
            card.addView(name);
            card.addView(where);
            card.setOnClickListener(v -> {
                dialogRef.dismiss();
                callback.onPicked(typeId);
            });
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
            cardParams.topMargin = dp(activity, 8);
            list.addView(card, cardParams);
        }
        scroll.addView(list, new ViewGroup.LayoutParams(-1, -2));
        body.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        dialog.setContentView(body);
        dialog.setCanceledOnTouchOutside(true);
        dialogRef = dialog;
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0.65f);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            int width = activity.getResources().getDisplayMetrics().widthPixels;
            window.setLayout(Math.min(width - dp(activity, 32), dp(activity, 440)),
                    WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private static Dialog dialogRef;

    static String targetHint(String typeId) {
        for (int i = 0; i < TYPE_IDS.length; i++) {
            if (TYPE_IDS[i].equals(typeId)) {
                String folder = TYPE_FOLDERS[i];
                return (folder.isEmpty() ? "project root" : folder + "/") + TYPE_DEFAULT_NAMES[i] + ".lua";
            }
        }
        return "";
    }

    static int indexOf(String typeId) {
        for (int i = 0; i < TYPE_IDS.length; i++) {
            if (TYPE_IDS[i].equals(typeId)) return i;
        }
        return 0;
    }

    static String defaultName(String typeId) {
        return TYPE_DEFAULT_NAMES[indexOf(typeId)];
    }

    static String relativePath(String typeId, String name) {
        String folder = TYPE_FOLDERS[indexOf(typeId)];
        return folder.isEmpty() ? name + ".lua" : folder + "/" + name + ".lua";
    }

    /** Boilerplate Lua for the chosen type, using the horizons framework. */
    static String boilerplate(String typeId, String name) {
        switch (typeId) {
            case "entity":
                return "-- game/entities/" + name + ".lua — world entity (Godot-style node)\n"
                    + "local hz = require(\"lib.horizons\")\n"
                    + "local Node = hz.Node\n\n"
                    + "local " + Name(name) + " = setmetatable({}, { __index = Node })\n"
                    + Name(name) + ".__index = " + Name(name) + "\n\n"
                    + "function " + Name(name) + ".new(x, y)\n"
                    + "\tlocal self = Node.new(\"" + name + "\")\n"
                    + "\tsetmetatable(self, " + Name(name) + ")\n"
                    + "\tself.x, self.y = x, y\n"
                    + "\tself.spawn_key = key\n"
                    + "\treturn self\n"
                    + "end\n\n"
                    + "function " + Name(name) + ":process(dt)\n"
                    + "\t-- game logic here; self.x/self.y are world pixels\n"
                    + "end\n\n"
                    + "function " + Name(name) + ":draw()\n"
                    + "\thz.render.draw_shadow(self.x, self.y + 6, 12)\n"
                    + "\tlove.graphics.setColor(200, 120, 60)\n"
                    + "\tlove.graphics.circle(\"fill\", self.x, self.y, 10)\n"
                    + "\tlove.graphics.setColor(255, 255, 255)\n"
                    + "end\n\n"
                    + "return " + Name(name) + "\n";
            case "scene":
                return "-- game/scenes/" + name + ".lua — scene (Defold-collection style)\n"
                    + "local hz = require(\"lib.horizons\")\n\n"
                    + "hz.scenes.define(\"game.scenes." + name + "\", function()\n"
                    + "\tlocal Node = hz.Node\n"
                    + "\tlocal root = Node.new(\"" + name + "_root\")\n\n"
                    + "\tfunction root:process(dt)\n"
                    + "\t\t-- update game state\n"
                    + "\tend\n\n"
                    + "\tfunction root:draw()\n"
                    + "\t\tlove.graphics.print(\"" + name + "\", 20, 20)\n"
                    + "\tend\n\n"
                    + "\tfunction root:on_key(key)\n"
                    + "\t\t-- switch back: hz.scenes.switch_to(\"game.scenes.world\")\n"
                    + "\tend\n\n"
                    + "\treturn root\n"
                    + "end)\n";
            case "biome":
                return "-- game/world/" + name + ".lua — added to biomes rules\n"
                    + "-- Copy this table INTO game/world/biomes.lua to enable the biome\n"
                    + "-- (the world picks one per region by large-scale noise):\n\n"
                    + "--[[\n"
                    + name + " = {\n"
                    + "\tname = \"" + cap(name) + "\",\n"
                    + "\ttiles = {\n"
                    + "\t\t{ id = \"grass\", weight = 8 },\n"
                    + "\t\t{ id = \"dirt\", weight = 2 },\n"
                    + "\t},\n"
                    + "\tscatter = {\n"
                    + "\t\t{ entity = \"tree\", chance = 0.02 },\n"
                    + "\t\t{ entity = \"rock\", chance = 0.02 },\n"
                    + "\t},\n"
                    + "},\n"
                    + "]]\n";
            case "item":
                return "-- data/items/" + name + ".lua — auto-registered at boot\n"
                    + "return {\n"
                    + "\tid = \"" + name + "\",\n"
                    + "\tname = \"" + cap(name) + "\",\n"
                    + "\tstack = 20,\n"
                    + "\tcolor = { 190, 120, 200 },\n"
                    + "\t-- food = 10,  -- uncomment to make it edible\n"
                    + "}\n";
            case "ui":
                return "-- game/ui/" + name + ".lua — HUD/menu node (screen space)\n"
                    + "local hz = require(\"lib.horizons\")\n"
                    + "local Node = hz.Node\n\n"
                    + "local " + Name(name) + " = setmetatable({}, { __index = Node })\n"
                    + Name(name) + ".__index = " + Name(name) + "\n\n"
                    + "function " + Name(name) + ".new()\n"
                    + "\tlocal self = Node.new(\"" + name + "\")\n"
                    + "\tsetmetatable(self, " + Name(name) + ")\n"
                    + "\treturn self\n"
                    + "end\n\n"
                    + "function " + Name(name) + ":draw()\n"
                    + "\tlocal w, h = love.graphics.getWidth(), love.graphics.getHeight()\n"
                    + "\tlove.graphics.setColor(10, 12, 20, 0.6)\n"
                    + "\tlove.graphics.rectangle(\"fill\", 12, 70, 220, 28, 8)\n"
                    + "\tlove.graphics.setColor(255, 255, 255)\n"
                    + "\tlove.graphics.print(\"" + name + "\", 20, 76)\n"
                    + "end\n\n"
                    + "return " + Name(name) + "\n";
            case "data":
                return "-- data/config/" + name + ".lua — tune numbers here\n"
                    + "-- Loaded at boot by lib/horizons when referenced from balance.lua\n"
                    + "return {\n"
                    + "\t-- example values; wire them into your systems\n"
                    + "\t enabled = true,\n"
                    + "\tmultiplier = 1.0,\n"
                    + "}\n";
            case "plain":
                return "-- " + name + ".lua\n\n";
            default:
                return "-- game/" + name + ".lua — plain game module\n"
                    + "local hz = require(\"lib.horizons\")\n\n"
                    + "local " + Name(name) + " = {}\n\n"
                    + "function " + Name(name) + ".update(dt)\n"
                    + "end\n\n"
                    + "return " + Name(name) + "\n";
        }
    }

    /**
     * PATCH 1 (user request, "big remove"): g3d and menori are NOT copied
     * into new projects anymore — they are available as plugins via the
     * workshop's + path instead. The vendored assets stay in the APK so
     * INSTALL can still copy them in on demand.
     */
    private static final java.util.Set<String> TEMPLATE_SKIP_LIBS =
        new java.util.HashSet<>(java.util.Arrays.asList("g3d", "menori"));

    /** Copy the horizons-template assets into a project folder (SAF or plain). */
    static boolean materializeProject(Activity activity, DirectSafStorage storage,
                                      File project, StringBuilder log) {
        try {
            return copyTemplateDir(activity.getAssets(), "horizons-template",
                    storage, project, "", log);
        } catch (IOException e) {
            if (log != null) log.append("asset copy failed: ").append(e.getMessage()).append('\n');
            return false;
        }
    }

    /** Template copy with the plugin-skip rule applied to lib/ children. */
    private static boolean copyTemplateDir(android.content.res.AssetManager assets,
                                           String assetDir, DirectSafStorage storage,
                                           File parent, String relParent,
                                           StringBuilder log) throws IOException {
        String[] names = assets.list(assetDir);
        if (names == null || names.length == 0) {
            return copyAssetFile(assets, assetDir, storage, parent, relParent, log);
        }
        boolean isLibDir = relParent.equals("lib");
        for (String name : names) {
            if (isLibDir && TEMPLATE_SKIP_LIBS.contains(name)) {
                if (log != null) log.append("skipped (plugin: + workshop) lib/").append(name).append('\n');
                continue;
            }
            String childAsset = assetDir + "/" + name;
            String childRel = relParent.isEmpty() ? name : relParent + "/" + name;
            File child = ensureFolder(storage, parent, name);
            if (child == null) {
                if (log != null) log.append("cannot create folder ").append(childRel).append('\n');
                return false;
            }
            String[] deeper = assets.list(childAsset);
            if (deeper == null || deeper.length == 0) {
                if (!copyAssetFile(assets, childAsset, storage, child, childRel, log)) return false;
            } else {
                if (!copyTemplateDir(assets, childAsset, storage, child, childRel, log)) return false;
            }
        }
        return true;
    }

    /** True when the plugin id ships in the template's vendored lib/ (the
     *  workshop's "Bundled" source filter). */
    static boolean isBundledPlugin(Activity activity, String id) {
        try {
            android.content.res.AssetManager assets = activity.getAssets();
            String[] names = assets.list("horizons-template/lib/" + id);
            if (names != null && names.length > 0) return true;
            try (InputStream probe = assets.open("horizons-template/lib/" + id + ".lua")) {
                probe.close();
                return true;
            } catch (IOException single) {
                return false;
            }
        } catch (IOException e) {
            return false;
        }
    }

    /** Copy ONE vendored plugin (lib/<id>) from the template assets into an
     *  existing project — the workshop's install path. Handles both the
     *  folder form (lib/<id>/) and the single-file form (lib/<id>.lua). */
    static boolean materializePlugin(Activity activity, DirectSafStorage storage,
                                      File project, String id, StringBuilder log) {
        try {
            android.content.res.AssetManager assets = activity.getAssets();
            String folderAsset = "horizons-template/lib/" + id;
            String[] names = assets.list(folderAsset);
            if (names != null && names.length > 0) {
                File lib = ensureFolder(storage, project, "lib");
                if (lib == null) {
                    if (log != null) log.append("cannot create lib/ in project\n");
                    return false;
                }
                File target = ensureFolder(storage, lib, id);
                if (target == null) {
                    if (log != null) log.append("cannot create lib/").append(id).append('\n');
                    return false;
                }
                return copyAssetDir(assets, folderAsset, storage, target, "lib/" + id, log);
            }
            String singleAsset = "horizons-template/lib/" + id + ".lua";
            try (InputStream probe = assets.open(singleAsset)) {
                probe.close();
            } catch (IOException single) {
                if (log != null) log.append("plugin not in template: ").append(id).append('\n');
                return false;
            }
            File lib = ensureFolder(storage, project, "lib");
            if (lib == null) {
                if (log != null) log.append("cannot create lib/ in project\n");
                return false;
            }
            return copyAssetFile(assets, singleAsset, storage, lib, "lib/" + id + ".lua", log);
        } catch (IOException e) {
            if (log != null) log.append("plugin copy failed: ").append(e.getMessage()).append('\n');
            return false;
        }
    }

    private static boolean copyAssetDir(android.content.res.AssetManager assets,
                                        String assetDir, DirectSafStorage storage,
                                        File parent, String relParent,
                                        StringBuilder log) throws IOException {
        String[] names = assets.list(assetDir);
        if (names == null || names.length == 0) {
            // a file: copy bytes
            return copyAssetFile(assets, assetDir, storage, parent, relParent, log);
        }
        for (String name : names) {
            String childAsset = assetDir + "/" + name;
            String childRel = relParent.isEmpty() ? name : relParent + "/" + name;
            File child = ensureFolder(storage, parent, name);
            if (child == null) {
                if (log != null) log.append("cannot create folder ").append(childRel).append('\n');
                return false;
            }
            String[] deeper = assets.list(childAsset);
            if (deeper == null || deeper.length == 0) {
                if (!copyAssetFile(assets, childAsset, storage, child, childRel, log)) return false;
            } else {
                if (!copyAssetDir(assets, childAsset, storage, child, childRel, log)) return false;
            }
        }
        return true;
    }

    private static File ensureFolder(DirectSafStorage storage, File parent, String name) {
        if (storage != null && storage.contains(parent)) {
            try {
                for (DirectSafStorage.Entry e : storage.list(parent)) {
                    if (e.directory && e.name.equals(name)) return e.file;
                }
                return storage.createDirectory(parent, name).file;
            } catch (IOException e) {
                return null;
            }
        }
        File f = new File(parent, name);
        if (!f.exists() && !f.mkdirs() && !f.isDirectory()) return null;
        return f;
    }

    private static boolean copyAssetFile(android.content.res.AssetManager assets,
                                         String assetPath, DirectSafStorage storage,
                                         File parent, String relName,
                                         StringBuilder log) throws IOException {
        String fileName = assetPath.substring(assetPath.lastIndexOf('/') + 1);
        byte[] bytes = readAll(assets.open(assetPath));
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (storage != null && storage.contains(parent)) {
            DirectSafStorage.Entry e = storage.createFile(parent, fileName);
            if (e == null || !storage.writeText(e.file, text)) {
                if (log != null) log.append("write failed: ").append(relName).append('\n');
                return false;
            }
        } else {
            java.io.FileOutputStream out = new java.io.FileOutputStream(new File(parent, fileName));
            try {
                out.write(bytes);
            } finally {
                out.close();
            }
        }
        if (log != null) log.append(relName).append('\n');
        return true;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int n;
        while ((n = in.read(chunk)) > 0) buffer.write(chunk, 0, n);
        in.close();
        return buffer.toByteArray();
    }

    // ---------------------------------------------------------------- helpers
    private static String Name(String lua) {
        // sanitize into a Lua identifier for class names
        String id = lua.replaceAll("[^A-Za-z0-9]", "");
        if (id.isEmpty()) id = "Thing";
        if (Character.isDigit(id.charAt(0))) id = "X" + id;
        return id;
    }

    private static String cap(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static TextView text(Activity activity, String value, int size, int color) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(size);
        return view;
    }

    private static GradientDrawable background(Activity activity, int color,
                                               int radius, boolean border) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(activity, radius));
        if (border) bg.setStroke(Math.max(1, dp(activity, 1)), Workspace.COLOR_BORDER);
        return bg;
    }

    private static int dp(Activity activity, float size) {
        return Math.round(size * activity.getResources().getDisplayMetrics().density);
    }
}
