package org.love2d.android;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Map;
import java.util.LinkedHashMap;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** JVM-executable tests; no JUnit, Android SDK or network required. */
public final class OfflineGameApkTest {
    private OfflineGameApkTest() {}

    private static byte[] love(String main) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(buffer)) {
            zip.putNextEntry(new ZipEntry("main.lua"));
            zip.write(main.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("scripts/data.lua"));
            zip.write("return 42".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return buffer.toByteArray();
    }

    private static void add(ZipOutputStream zip, String name, byte[] bytes,
                            boolean stored) throws Exception {
        ZipEntry item = new ZipEntry(name);
        if (stored) {
            CRC32 crc = new CRC32();
            crc.update(bytes);
            item.setMethod(ZipEntry.STORED);
            item.setSize(bytes.length);
            item.setCrc(crc.getValue());
        }
        zip.putNextEntry(item);
        zip.write(bytes);
        zip.closeEntry();
    }

    private static void makeTemplate(File file, boolean gameSlot, boolean loose)
            throws Exception {
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            add(zip, "AndroidManifest.xml", new byte[]{3, 0, 5, 1}, false);
            add(zip, "classes.dex", new byte[]{100, 101, 120}, false);
            add(zip, "resources.arsc", new byte[]{1, 2, 3}, true);
            add(zip, "lib/arm64-v8a/liblove.so", new byte[]{1, 2, 3, 4}, true);
            add(zip, "lib/armeabi-v7a/liblove.so", new byte[]{9, 8, 7}, true);
            add(zip, "lib/x86_64/liblove.so", new byte[]{6, 5, 4}, true);
            for (String abi : new String[]{"arm64-v8a", "armeabi-v7a", "x86_64"}) {
                add(zip, "lib/" + abi + "/libSDL3.so", new byte[]{1, 2}, true);
                add(zip, "lib/" + abi + "/libc++_shared.so", new byte[]{3, 4}, true);
            }
            add(zip, "META-INF/MANIFEST.MF", new byte[]{1}, false);
            add(zip, "META-INF/OLD.SF", new byte[]{1}, false);
            add(zip, "META-INF/OLD.RSA", new byte[]{2}, false);
            add(zip, "META-INF/androidx.core_core.version", new byte[]{3}, false);
            // The exporter must replace any previous attribution, not duplicate it.
            add(zip, "META-INF/CODELOVE.txt", "obsolete stamp".getBytes(
                    java.nio.charset.StandardCharsets.UTF_8), false);
            if (gameSlot) add(zip, "assets/game.love", love("error('placeholder')"), false);
            if (loose) add(zip, "assets/main.lua", new byte[]{5}, false);
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void expectReject(File template, File game, File output)
            throws Exception {
        try (FileOutputStream out = new FileOutputStream(output)) {
            OfflineGameApk.writeUnsigned(template, game, out);
            throw new AssertionError("Expected malformed input to be rejected");
        } catch (java.io.IOException expected) {
            // Partial output is discarded by the caller.
            Files.deleteIfExists(output.toPath());
        }
    }


    private static void checkStamp(ZipFile apk) throws Exception {
        String path = "META-INF/CODELOVE.txt";
        check(apk.stream().filter(entry -> path.equals(entry.getName())).count() == 1,
                "CodeLove attribution is absent or duplicated");
        try (java.io.InputStream stream = apk.getInputStream(apk.getEntry(path))) {
            String content = new String(stream.readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8);
            check(content.contains("Built with CodeLove\n"), "Wrong CodeLove attribution");
            check(content.contains("https://github.com/joa-no/CodeLove"),
                    "Missing attribution link");
            check(content.contains("Powered by LÖVE2D\n"),
                    "Missing underlying LÖVE2D attribution");
            check(!content.contains("obsolete stamp"), "Old stamp was not replaced");
        }
    }

    private static void testArchitectureSelection() throws Exception {
        File directory = Files.createTempDirectory("offline-abi-jvm-").toFile();
        File template = new File(directory, "template.apk");
        File game = new File(directory, "game.love");
        File output = new File(directory, "output.apk");
        try {
            makeTemplate(template, true, false);
            Files.write(game.toPath(), love("print('ABI selection')"));
            String[] abis = {"arm64-v8a", "armeabi-v7a", "x86_64"};
            for (String selected : new String[]{"universal", "arm64-v8a", "armeabi-v7a", "x86_64"}) {
                try (FileOutputStream stream = new FileOutputStream(output)) {
                    OfflineGameApk.writeUnsignedAssets(template, game, stream, null, null, selected);
                }
                try (ZipFile apk = new ZipFile(output)) {
                    checkStamp(apk);
                    check(apk.getEntry("assets/main.lua") != null, "Game lost after ABI selection");
                    for (String abi : abis) {
                        boolean expected = selected.equals("universal") || selected.equals(abi);
                        for (String lib : new String[]{"liblove.so", "libSDL3.so", "libc++_shared.so"}) {
                            check((apk.getEntry("lib/" + abi + "/" + lib) != null) == expected,
                                "Wrong native library selection: " + selected + "/" + abi + "/" + lib);
                        }
                    }
                }
            }
            try (ByteArrayOutputStream stream = new ByteArrayOutputStream()) {
                try {
                    OfflineGameApk.writeUnsignedAssets(template, game, stream, null, null, "x86");
                    throw new AssertionError("Unknown ABI accepted");
                } catch (java.io.IOException expected) {
                    check(stream.size() == 0, "Invalid architecture produced output");
                }
            }
            try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(template))) {
                add(zip, "AndroidManifest.xml", new byte[]{1}, false);
                add(zip, "classes.dex", new byte[]{1}, false);
                add(zip, "assets/game.love", love("error('placeholder')"), false);
                add(zip, "lib/arm64-v8a/liblove.so", new byte[]{1}, true);
            }
            try (ByteArrayOutputStream stream = new ByteArrayOutputStream()) {
                try {
                    OfflineGameApk.writeUnsignedAssets(template, game, stream, null, null, "arm64-v8a");
                    throw new AssertionError("Incomplete ABI runtime accepted");
                } catch (java.io.IOException expected) {
                    check(stream.size() == 0, "Incomplete ABI produced output");
                }
            }
        } finally {
            File[] entries = directory.listFiles();
            if (entries != null) for (File item : entries) item.delete();
            directory.delete();
        }
    }

    private static void testDirectAssets() throws Exception {
        File directory = Files.createTempDirectory("offline-assets-jvm-").toFile();
        try {
            File template = new File(directory, "template.apk");
            File game = new File(directory, "direct.love");
            File output = new File(directory, "direct-unsigned.apk");
            makeTemplate(template, true, false);
            byte[] originalTemplate = Files.readAllBytes(template.toPath());
            Files.write(game.toPath(), love("print('direct embed')"));

            try (FileOutputStream stream = new FileOutputStream(output)) {
                OfflineGameApk.writeUnsignedAssets(template, game, stream);
            }
            check(Arrays.equals(originalTemplate, Files.readAllBytes(template.toPath())),
                  "Direct export modified the original APK base");
            try (ZipFile apk = new ZipFile(output)) {
                checkStamp(apk);
                check(apk.getEntry("assets/game.love") == null,
                      "Legacy ZIP should not remain in direct-asset APK");
                ZipEntry main = apk.getEntry("assets/main.lua");
                ZipEntry nested = apk.getEntry("assets/scripts/data.lua");
                check(main != null && nested != null,
                      "Direct game Lua assets are missing");
                try (java.io.InputStream stream = apk.getInputStream(main)) {
                    check(Arrays.equals(stream.readAllBytes(),
                          "print('direct embed')".getBytes(
                            java.nio.charset.StandardCharsets.UTF_8)),
                          "Direct main.lua differs from original");
                }
                check(apk.getEntry("lib/arm64-v8a/liblove.so") != null,
                      "Native engine missing from direct asset output");
                check(apk.getEntry("META-INF/OLD.RSA") == null,
                      "Stale signature remained in direct asset output");
            }

            // The recommended template has assets/main.lua instead of
            // assets/game.love. Replacing that placeholder must work too.
            makeTemplate(template, false, true);
            File recommended = new File(directory, "direct-from-main.apk");
            try (FileOutputStream stream = new FileOutputStream(recommended)) {
                OfflineGameApk.writeUnsignedAssets(template, game, stream);
            }
            try (ZipFile apk = new ZipFile(recommended)) {
                checkStamp(apk);
                check(apk.getEntry("assets/game.love") == null,
                      "The recommended template should not add a legacy slot");
                ZipEntry main = apk.getEntry("assets/main.lua");
                check(main != null, "Recommended template lost main.lua");
                try (java.io.InputStream input = apk.getInputStream(main)) {
                    check(Arrays.equals(input.readAllBytes(),
                          "print('direct embed')".getBytes(
                              java.nio.charset.StandardCharsets.UTF_8)),
                          "Failed to replace recommended template placeholder");
                }
            }
            makeTemplate(template, true, true);
            try (FileOutputStream stream = new FileOutputStream(
                    new File(directory, "invalid-duplicate-slot.apk"))) {
                try {
                    OfflineGameApk.writeUnsignedAssets(template, game, stream);
                    throw new AssertionError("Template with both slots was accepted");
                } catch (java.io.IOException expected) {
                    // A template containing game.love AND main.lua is invalid.
                }
            }
        } finally {
            File[] entries = directory.listFiles();
            if (entries != null) for (File item : entries) item.delete();
            directory.delete();
        }
    }

    private static void test() throws Exception {
        File directory = Files.createTempDirectory("offline-apk-java-").toFile();
        try {
            File template = new File(directory, "base.apk");
            File game = new File(directory, "game.love");
            File output = new File(directory, "unsigned.apk");
            makeTemplate(template, true, false);
            byte[] originalGame = love("print('offline java')");
            Files.write(game.toPath(), originalGame);
            byte[] originalApk = Files.readAllBytes(template.toPath());
            try (FileOutputStream stream = new FileOutputStream(output)) {
                OfflineGameApk.writeUnsigned(template, game, stream);
            }
            check(Arrays.equals(Files.readAllBytes(template.toPath()), originalApk),
                  "Must not change template");
            try (ZipFile apk = new ZipFile(output)) {
                checkStamp(apk);
                ZipEntry entry = apk.getEntry("assets/game.love");
                check(entry != null && entry.getMethod() == ZipEntry.STORED,
                      "Must have stored embedded LOVE");
                try (java.io.InputStream in = apk.getInputStream(entry)) {
                    check(Arrays.equals(in.readAllBytes(), originalGame),
                          "Embedded LOVE bytes changed");
                }
                check(apk.getEntry("AndroidManifest.xml") != null, "Lost manifest");
                check(apk.getEntry("lib/arm64-v8a/liblove.so") != null, "Lost native library");
                check(apk.getEntry("META-INF/OLD.RSA") == null, "Stale signature remained");
                check(apk.getEntry("META-INF/OLD.SF") == null, "Stale signature remained");
                check(apk.getEntry("META-INF/androidx.core_core.version") != null,
                      "Removed non-signature metadata");
            }
            makeTemplate(template, false, false);
            expectReject(template, game, new File(directory, "bad1.apk"));
            makeTemplate(template, true, true);
            expectReject(template, game, new File(directory, "bad2.apk"));
            makeTemplate(template, true, false);
            try (ZipOutputStream malformed = new ZipOutputStream(new FileOutputStream(game))) {
                add(malformed, "../main.lua", new byte[]{1}, false);
            }
            expectReject(template, game, new File(directory, "bad3.apk"));
            testDirectAssets();
            testArchitectureSelection();
            System.out.println("OfflineGameApk JVM tests passed");
        } finally {
            File[] entries = directory.listFiles();
            if (entries != null) for (File item : entries) item.delete();
            directory.delete();
        }
    }

    /** Find the actual compiled adaptive resource, independent of AGP ZIP names. */
    private static Map<String, byte[]> adaptiveResources(ZipFile apk) throws Exception {
        Map<String, byte[]> result = new LinkedHashMap<>();
        java.util.Enumeration<? extends ZipEntry> entries = apk.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            if (!entry.getName().startsWith("res/") || !entry.getName().endsWith(".xml")
                    || entry.getSize() <= 0 || entry.getSize() > 4 * 1024 * 1024) continue;
            byte[] data;
            try (java.io.InputStream in = apk.getInputStream(entry)) { data = in.readAllBytes(); }
            try {
                java.util.List<String> strings = Arrays.asList(OfflineBinaryManifest.readStrings(data));
                if (strings.contains("adaptive-icon") && strings.contains("foreground")
                        && strings.contains("background") && strings.contains("inset")) {
                    result.put(entry.getName(), data);
                }
            } catch (java.io.IOException ignored) {
                // Other resource XML types need not use the manifest's string-pool format.
            }
        }
        return result;
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 2 && "--launcher-png".equals(args[0])) {
            try (ZipFile apk = new ZipFile(args[1]);
                 java.io.InputStream in = apk.getInputStream(apk.getEntry("resources.arsc"))) {
                check(!adaptiveResources(apk).isEmpty(), "Missing compiled adaptive launcher");
                System.out.println(OfflineApkIconResources.find(in.readAllBytes()).get("mdpi"));
            }
        } else if (args.length == 4 && "--repack".equals(args[0])) {
            try (FileOutputStream out = new FileOutputStream(args[3])) {
                OfflineGameApk.writeUnsigned(
                    new File(args[1]), new File(args[2]), out);
            }
            System.out.println("Java offline APK created: unsigned");
        } else if (args.length == 4 && "--repack-assets".equals(args[0])) {
            try (FileOutputStream out = new FileOutputStream(args[3])) {
                OfflineGameApk.writeUnsignedAssets(
                    new File(args[1]), new File(args[2]), out);
            }
            System.out.println("Direct asset APK created: unsigned");
        } else if ((args.length == 7 || args.length == 8) && ("--repack-assets-identity".equals(args[0])
                || "--repack-assets-identity-icon".equals(args[0]))) {
            OfflineApkIdentity identity = OfflineApkIdentity.create(
                    args[4], "Fixture Test", args[5], Integer.parseInt(args[6]));
            boolean withIcon = "--repack-assets-identity-icon".equals(args[0]);
            Map<String, byte[]> icons = null;
            if (withIcon) {
                icons = new LinkedHashMap<>();
                String[] densities = {"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"};
                int[] sizes = {48, 72, 96, 144, 192};
                for (int i = 0; i < densities.length; i++) {
                    BufferedImage image = new BufferedImage(
                            sizes[i], sizes[i], BufferedImage.TYPE_INT_ARGB);
                    image.setRGB(0, 0, 0xff4488ff);
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    check(ImageIO.write(image, "png", bytes), "Cannot encode test PNG");
                    icons.put(densities[i], bytes.toByteArray());
                }
            }
            try (FileOutputStream out = new FileOutputStream(args[3])) {
                OfflineGameApk.writeUnsignedAssets(
                        new File(args[1]), new File(args[2]), out, identity, icons, "universal",
                        OfflineBinaryManifest.AUTOMATIC, OfflineBinaryManifest.ALL_PERMISSIONS,
                        args.length == 8 ? Integer.valueOf(args[7]) : null);
            }
            try (ZipFile apk = new ZipFile(args[3])) {
                ZipEntry manifest = apk.getEntry("AndroidManifest.xml");
                check(manifest != null, "Personalized APK lost manifest");
                byte[] xml;
                try (java.io.InputStream input = apk.getInputStream(manifest)) {
                    xml = input.readAllBytes();
                }
                check(Arrays.asList(OfflineBinaryManifest.rootAttributes(xml))
                        .contains("package=" + identity.packageName), "Wrong package");
                if (args.length == 8)
                    check(OfflineBinaryManifest.readRenderer(xml) == Integer.parseInt(args[7]),
                            "Wrong exported renderer");
                check(Arrays.asList(OfflineBinaryManifest.rootAttributes(xml))
                        .contains("versionName=" + identity.versionName), "Wrong versionName");
                check(Arrays.asList(OfflineBinaryManifest.rootAttributes(xml))
                        .contains("versionCode=type=0x10,data=" + identity.versionCode),
                        "Wrong versionCode");
                check(Arrays.asList(OfflineBinaryManifest.componentReferences(xml))
                        .contains("provider.authorities=" + identity.packageName
                                + ".androidx-startup"), "Wrong Startup authority");
                check(apk.getEntry("assets/main.lua") != null, "Embedded game missing");
                check("Fixture Test".equals(OfflineBinaryManifest.applicationLabel(xml)),
                        "Application label was not rewritten");
                // Default exports must leave icon selection to Android itself.
                check(OfflineBinaryManifest.applicationIconCount(xml) == (withIcon ? 2 : 0),
                    "Unexpected explicit launcher icon attributes");
                if (!withIcon) {
                    check(Arrays.equals(xml, OfflineBinaryManifest.withoutApplicationIcons(xml)),
                        "Removing absent icons should be idempotent");
                    try (ZipFile source = new ZipFile(args[1]);
                         java.io.InputStream in = source.getInputStream(source.getEntry("resources.arsc"))) {
                        for (String path : OfflineApkIconResources.find(in.readAllBytes()).values()) {
                            check(apk.getEntry(path) != null, "Template icon resource missing");
                            try (java.io.InputStream oldIcon = source.getInputStream(source.getEntry(path));
                                 java.io.InputStream newIcon = apk.getInputStream(apk.getEntry(path))) {
                                check(Arrays.equals(oldIcon.readAllBytes(), newIcon.readAllBytes()),
                                    "Unused template icon resource changed");
                            }
                        }
                    }
                }
                if (withIcon) {
                    byte[] table;
                    try (java.io.InputStream in =
                            apk.getInputStream(apk.getEntry("resources.arsc"))) {
                        table = in.readAllBytes();
                    }
                    Map<String, String> paths = OfflineApkIconResources.find(table);
                    check(paths.keySet().equals(icons.keySet()),
                            "Launcher icon density map was altered");
                    for (Map.Entry<String, byte[]> iconEntry : icons.entrySet()) {
                        String path = paths.get(iconEntry.getKey());
                        ZipEntry item = apk.getEntry(path);
                        check(item != null, "Missing compiled launcher icon: " + path);
                        try (java.io.InputStream in = apk.getInputStream(item)) {
                            check(Arrays.equals(in.readAllBytes(), iconEntry.getValue()),
                                    "Launcher PNG not replaced: " + iconEntry.getKey());
                        }
                    }
                    try (ZipFile source = new ZipFile(args[1])) {
                        Map<String, byte[]> before = adaptiveResources(source);
                        Map<String, byte[]> after = adaptiveResources(apk);
                        check(!before.isEmpty(), "Template lacks compiled adaptive launcher");
                        check(before.keySet().equals(after.keySet()), "Adaptive launcher resources lost");
                        for (String path : before.keySet()) {
                            check(Arrays.equals(before.get(path), after.get(path)),
                                "Adaptive launcher XML changed: " + path);
                        }
                    }
                    byte[] corrupt = table.clone();
                    corrupt[0] = 0;
                    try {
                        OfflineApkIconResources.find(corrupt);
                        throw new AssertionError("Corrupt resource table was accepted");
                    } catch (java.io.IOException expected) {
                        // Fail closed if the template resource table is invalid.
                    }
                }
            }
            System.out.println("Manifest rewrite in assembled APK verified");
        } else if (args.length == 0) {
            test();
        } else {
            throw new IllegalArgumentException(
                "Usage: OfflineGameApkTest [--repack template.apk game.love output.apk]");
        }
    }
}
