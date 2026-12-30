package org.love2d.android;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;

/**
 * Offline APK assembly used by the CodeLove export UI.
 *
 * Requires a bundled unsigned embed template and an existing per-game
 * PKCS#12 identity. It never calls Gradle, downloads anything, or modifies
 * the SAF project. Package, version, display name and icon are personalized
 * before signing.
 */
final class OfflineApkExportPipeline {
    private OfflineApkExportPipeline() {}

    /**
     * Runs off the main thread. Destination must not exist and is only
     * retained when both assembly and signature verification succeed.
     */
    static OfflineApkSigner.Result export(
            Context context, File gameLove, File destination,
            File gameKeyStore, char[] password, String alias,
            OfflineApkIdentity identity, Uri iconUri, String architecture,
            int orientation, int permissions, int renderer, Runnable onAssembly, Runnable onSigning)
            throws IOException, GeneralSecurityException {
        if (context == null || gameLove == null || destination == null
                || gameKeyStore == null || password == null || identity == null) {
            throw new IOException("Missing offline export inputs");
        }
        File template = OfflineApkTemplateStore.get(context);
        File parent = destination.getAbsoluteFile().getParentFile();
        if (parent == null || !parent.isDirectory() || destination.exists()) {
            throw new IOException("Destination must be a new file in an existing directory");
        }
        // Keep intermediates with the other private export files so the next
        // export also reclaims leftovers from an interrupted app process.
        File unsigned = File.createTempFile("codelove-unsigned-", ".apk", parent);
        try {
            if (onAssembly != null) onAssembly.run();
            // Direct assets are the preferred embedding format for LÖVE 11.4+.
            try (FileOutputStream output = new FileOutputStream(unsigned)) {
                OfflineGameApk.writeUnsignedAssets(template, gameLove, output,
                        identity, iconUri == null ? null : OfflineApkIcon.fromDocument(context, iconUri), architecture,
                        orientation, permissions, renderer);
            }
            try {
                if (onSigning != null) onSigning.run();
                return OfflineApkSigner.sign(unsigned, destination,
                        gameKeyStore, password, alias);
            } catch (IOException | GeneralSecurityException | RuntimeException error) {
                // Never leave an unverified, apparently finished APK behind.
                if (destination.exists()) destination.delete();
                throw error;
            }
        } finally {
            if (unsigned.exists()) unsigned.delete();
        }
    }
}
