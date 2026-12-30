package org.love2d.android;

import java.nio.file.Files;
import java.nio.file.Paths;

/** Host entry point for real and synthetic manifest checks. */
public final class OfflineAabManifestCheck {
    public static void main(String[] args) throws Exception {
        OfflineApkIdentity identity = OfflineApkIdentity.create("org.example.bundlecheck",
            "Bundle Test Café", "2.3.4", 123);
        byte[] output = OfflineAabManifest.rewrite(Files.readAllBytes(Paths.get(args[0])),
            identity, Integer.parseInt(args[2]), Integer.parseInt(args[3]), Boolean.parseBoolean(args[4]), Integer.parseInt(args[5]));
        Files.write(Paths.get(args[1]), output);
    }
}
