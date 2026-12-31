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
    static final String[] TEMPLATE_IDS = { "node-academy", "blank" };

    /**
     * v1.10.0: creates a complete game folder from a bundled template:
     * main.lua (with its node diagram), conf.lua, game.project, README.md and
     * the game/, assets/, lib/ folders. Diagrams go to the app's standard
     * .codelove/ sidecar location, so the project opens straight in NODES mode.
     *
     * @return the new project folder, or null (log explains why)
     */
    static File createProject(Activity activity, DirectSafStorage storage,
                              File parent, String name, String templateId, StringBuilder log) {
        if (parent == null || name == null || name.trim().isEmpty() || templateId == null) return null;
        final String folderName = name.trim();
        android.content.res.AssetManager assets = activity.getAssets();
        String assetRoot = "templates/" + templateId;
        String nodeRoot = "templates/" + templateId + "-nodes";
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
            // Diagrams: templates/<id>-nodes/<dir>_<file>.node -> .codelove/<dir>/<file>.lua.node
            if (storage != null && storage.contains(folder)) {
                copyDiagrams(assets, nodeRoot, storage, folder, assetRoot, "", log);
            }
            return folder;
        } catch (IOException | RuntimeException e) {
            if (log != null) log.append("template copy failed: ").append(e.getMessage()).append('\n');
            return null;
        }
    }

    private static void copyDiagrams(android.content.res.AssetManager assets, String nodeRoot,
                                     DirectSafStorage storage, File folder,
                                     String assetDir, String rel, StringBuilder log) throws IOException {
        String[] names = assets.list(assetDir);
        if (names == null) return;
        for (String name : names) {
            String childAsset = assetDir + "/" + name;
            String childRel = rel.isEmpty() ? name : rel + "/" + name;
            if (!isAssetFile(assets, childAsset)) {
                copyDiagrams(assets, nodeRoot, storage, folder, childAsset, childRel, log);
                continue;
            }
            if (!name.toLowerCase(java.util.Locale.ROOT).endsWith(".lua")) continue;
            String sidecar = childRel.substring(0, childRel.length() - 4).replace('/', '_') + ".node";
            try (InputStream in = assets.open(nodeRoot + "/" + sidecar)) {
                String encoded = new String(readAll(in), StandardCharsets.UTF_8);
                if (!writeDiagram(storage, folder, childRel, encoded)) {
                    if (log != null) log.append("diagram write failed: ").append(childRel).append('\n');
                }
            } catch (IOException noDiagram) {
                // a plain-text Lua file (conf.lua): nothing to copy
            }
        }
    }

    /**
     * Writes a diagram where ProjectStorage.nodeMetadata will look for it once
     * the new folder is the main folder: <root>/.codelove/<dirs>/<file>.lua.node.
     */
    private static boolean writeDiagram(DirectSafStorage storage, File root, String rel,
                                        String encoded) throws IOException {
        String[] parts = rel.split("/");
        File dir = ensureFolder(storage, root, NodeGraphStore.DIRECTORY);
        if (dir == null) return false;
        for (int i = 0; i < parts.length - 1; i++) {
            dir = ensureFolder(storage, dir, parts[i]);
            if (dir == null) return false;
        }
        String name = parts[parts.length - 1] + ".node";
        DirectSafStorage.Entry entry = storage.createFile(dir, name);
        return entry != null && storage.writeText(entry.file, encoded);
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
