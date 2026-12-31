package org.love2d.android;

import android.app.Activity;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Installs Workshop plugins from the vendored template assets
 * (horizons-template/lib) into a project's lib/.
 *
 * v1.4.1: the typed "new game file" chooser and the full-project template
 * were removed from the app — project structure stays true to the LÖVE
 * engine (conf.lua / main.lua at the root, plain files and folders).
 * This class now only serves the Workshop's plugin install path.
 */
final class HorizonsTemplates {
    private HorizonsTemplates() {}

    /** True when the template assets carry this plugin id (vendored bundle). */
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

    /** Installs a plugin from the vendored template assets into the
     *  project's lib/ (Workshop install). */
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

    /** True when an asset path is a file (AssetManager.open fails on folders). */
    private static boolean isAssetFile(android.content.res.AssetManager assets, String assetPath) {
        try (InputStream probe = assets.open(assetPath, android.content.res.AssetManager.ACCESS_STREAMING)) {
            return true;
        } catch (IOException notAFile) {
            return false;
        }
    }

    private static boolean copyAssetDir(android.content.res.AssetManager assets,
                                        String assetDir, DirectSafStorage storage,
                                        File parent, String relParent,
                                        StringBuilder log) throws IOException {
        String[] names = assets.list(assetDir);
        if (names == null) return false;
        for (String name : names) {
            String childAsset = assetDir + "/" + name;
            String childRel = relParent.isEmpty() ? name : relParent + "/" + name;
            if (isAssetFile(assets, childAsset)) {
                // v1.10.0: files are copied next to their folder, not into a
                // folder named after the file (lib/hump/gamestate.lua/gamestate.lua
                // could never be required).
                if (!copyAssetFile(assets, childAsset, storage, parent, childRel, log)) return false;
                continue;
            }
            File child = ensureFolder(storage, parent, name);
            if (child == null) {
                if (log != null) log.append("cannot create folder ").append(childRel).append('\n');
                return false;
            }
            if (!copyAssetDir(assets, childAsset, storage, child, childRel, log)) return false;
        }
        return true;
    }

    // ------------------------------------------------------------ new game project

    /** Bundled project templates for "New game project" (assets/templates/<id>). */
    static final String[] TEMPLATE_IDS = { "blank" };

    /**
     * v1.10.0: creates a complete game folder from a bundled template:
     * main.lua, conf.lua, game.project, README.md and the game/, assets/,
     * lib/ folders.
     *
     * @return the new project folder, or null (log explains why)
     */
    static File createProject(Activity activity, DirectSafStorage storage,
                              File parent, String name, String templateId, StringBuilder log) {
        if (parent == null || name == null || name.trim().isEmpty() || templateId == null) return null;
        final String folderName = name.trim();
        android.content.res.AssetManager assets = activity.getAssets();
        String assetRoot = "templates/" + templateId;
        try {
            String[] top = assets.list(assetRoot);
            if (top == null || top.length == 0) {
                if (log != null) log.append("template missing: ").append(templateId).append('\n');
                return null;
            }
            // Refuse to overwrite an existing folder.
            if (storage != null && storage.contains(parent)) {
                for (DirectSafStorage.Entry e : storage.list(parent)) {
                    if (e.directory && e.name.equals(folderName)) {
                        if (log != null) log.append("folder exists: ").append(folderName).append('\n');
                        return null;
                    }
                }
            } else if (new File(parent, folderName).exists()) {
                if (log != null) log.append("folder exists: ").append(folderName).append('\n');
                return null;
            }
            File folder = ensureFolder(storage, parent, folderName);
            if (folder == null) {
                if (log != null) log.append("cannot create folder ").append(folderName).append('\n');
                return null;
            }
            if (!copyAssetDir(assets, assetRoot, storage, folder, "", log)) return null;
            return folder;
        } catch (IOException | RuntimeException e) {
            if (log != null) log.append("template copy failed: ").append(e.getMessage()).append('\n');
            return null;
        }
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
}
