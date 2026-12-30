package org.love2d.android;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Assembles a customized, unsigned AAB directly from the shared runtime. */
final class OfflineAabGame {
    private static final String ASSETS = "base/assets/";
    private static final String MANIFEST = "base/manifest/AndroidManifest.xml";
    private static final String STAMP = "base/root/META-INF/CODELOVE.txt";
    private static final String[] DENSITIES = {"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"};
    private static final int[] DPI = {160, 240, 320, 480, 640};
    private static final int MAX_RESOURCE_BYTES = 4 * 1024 * 1024;

    private OfflineAabGame() {}

    static void writeUnsigned(File apk, File overlay, File love, OutputStream output,
                              OfflineApkIdentity identity, Map<String, byte[]> icons,
                              int orientation, int permissions, int renderer) throws IOException {
        if (love == null || !love.isFile() || love.length() <= 0 || love.length() > 512L * 1024 * 1024)
            throw new IOException("Invalid LOVE archive size");
        OfflineGameApk.validateGame(love);
        Map<String, byte[]> replacements = new HashMap<>();
        try (ZipFile template = new ZipFile(overlay); ZipFile game = new ZipFile(love)) {
            if (template.getEntry(STAMP) != null) throw new IOException("Unexpected template stamp");
            Set<String> reserved = new HashSet<>();
            Enumeration<? extends ZipEntry> entries = template.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                if (e.getName().startsWith(ASSETS) && !e.isDirectory()) reserved.add(e.getName());
            }
            // Keep the placeholder name reserved as well, even though it is removed.
            entries = game.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                String name = ASSETS + e.getName();
                if (e.isDirectory()) name = name.substring(0, name.length() - 1);
                for (String existing : reserved) {
                    if (name.equals(existing) || name.startsWith(existing + "/")
                            || (!e.isDirectory() && existing.startsWith(name + "/")))
                        throw new IOException("Game asset conflicts with runtime: " + name);
                }
            }
            replacements.put(MANIFEST, OfflineAabManifest.rewrite(read(template, MANIFEST), identity,
                    orientation, permissions, icons != null, renderer));
            if (icons != null) {
                Map<String, String> targets = iconPaths(read(template, "base/resources.pb"));
                if (!icons.keySet().equals(targets.keySet())) throw new IOException("Invalid icon densities");
                for (String density : DENSITIES) {
                    String path = targets.get(density);
                    byte[] png = icons.get(density);
                    if (template.getEntry(path) == null || template.getEntry(path).isDirectory()
                        || png == null || png.length < 8 || png.length > MAX_RESOURCE_BYTES
                        || !Arrays.equals(Arrays.copyOf(png, 8), new byte[]{(byte)137,80,78,71,13,10,26,10}))
                        throw new IOException("Missing or invalid launcher PNG: " + density);
                    replacements.put(path, png);
                }
            }
            replacements.put(STAMP, OfflineGameApk.CODELOVE_STAMP_BYTES);
        }
        OfflineAabTemplate.reconstruct(apk, overlay, output, replacements, love);
    }

    /** Read the existing drawable/love file references, without changing resource IDs. */
    static Map<String, String> iconPaths(byte[] resourceTable) throws IOException {
        Map<String, String> targets = new HashMap<>();
        Set<String> paths = new HashSet<>();
        OfflineAabManifest.Message table = OfflineAabManifest.Message.parse(resourceTable);
        for (OfflineAabManifest.Field p : table.fields) {
            if (p.number != 2) continue;
            for (OfflineAabManifest.Field t : p.message().fields) {
                if (t.number != 3) continue;
                OfflineAabManifest.Message type = t.message();
                if (!"drawable".equals(type.string(2))) continue;
                for (OfflineAabManifest.Field e : type.fields) {
                    if (e.number != 3) continue;
                    OfflineAabManifest.Message entry = e.message();
                    if (!"love".equals(entry.string(2))) continue;
                    for (OfflineAabManifest.Field c : entry.fields) {
                        if (c.number != 6) continue;
                        OfflineAabManifest.Message config = c.message();
                        long dpi = config.message(1).number(18);
                        String density = null;
                        for (int i = 0; i < DPI.length; i++) if (dpi == DPI[i]) density = DENSITIES[i];
                        if (density == null) throw new IOException("Unexpected launcher density");
                        String path = config.message(2).message(4).message(5).string(1);
                        if (!path.startsWith("res/") || !path.endsWith(".png") || path.indexOf('\\') >= 0
                                || Arrays.asList(path.split("/", -1)).contains("..")
                                || !paths.add(path) || targets.put(density, "base/" + path) != null)
                            throw new IOException("Invalid launcher resource path");
                    }
                }
            }
        }
        if (targets.size() != DENSITIES.length) throw new IOException("Missing launcher resource densities");
        return targets;
    }

    private static byte[] read(ZipFile archive, String name) throws IOException {
        ZipEntry entry = archive.getEntry(name);
        if (entry == null || entry.isDirectory() || entry.getSize() <= 0 || entry.getSize() > MAX_RESOURCE_BYTES)
            throw new IOException("Missing or oversized bundle resource: " + name);
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        try (InputStream in = archive.getInputStream(entry)) {
            byte[] buffer = new byte[32768];
            int n;
            while ((n = in.read(buffer)) != -1) {
                if (n > MAX_RESOURCE_BYTES - result.size()) throw new IOException("Oversized bundle resource");
                result.write(buffer, 0, n);
            }
        }
        if (result.size() != entry.getSize()) throw new IOException("Truncated bundle resource");
        return result.toByteArray();
    }
}
