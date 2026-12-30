package org.love2d.android;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

public final class OfflineAabGameCheck {
    public static void main(String[] args) throws Exception {
        Map<String, byte[]> icons = null;
        if (args.length == 5) {
            icons = new HashMap<>();
            byte[] png = Files.readAllBytes(Paths.get(args[4]));
            for (String density : new String[]{"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"})
                icons.put(density, png);
        }
        try (FileOutputStream out = new FileOutputStream(args[3])) {
            OfflineAabGame.writeUnsigned(new File(args[0]), new File(args[1]), new File(args[2]), out,
                OfflineApkIdentity.create(icons == null ? "org.example.bundledefault" : "org.example.bundlecustom",
                    "Bundle Test Café", "2.3.4", 123), icons, OfflineBinaryManifest.HORIZONTAL,
                OfflineBinaryManifest.INTERNET | OfflineBinaryManifest.VIBRATE,
                icons == null ? OfflineBinaryManifest.RENDERER_OPENGL : OfflineBinaryManifest.RENDERER_VULKAN);
        }
    }
}
