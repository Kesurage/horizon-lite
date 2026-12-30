package org.love2d.android;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;

/** Internal Android AAB export: assemble and verify with the existing game key. */
final class OfflineAabExportPipeline {
    private static final String ASSET = "offline/embed-aab-overlay.zip";
    private static final long MAX_OVERLAY_BYTES = 256L * 1024 * 1024;

    private OfflineAabExportPipeline() {}

    /** Run on the export worker. The caller owns the verified destination. */
    static String export(Context context, File gameLove, File destination,
                         File gameKeyStore, char[] password,
                         OfflineApkIdentity identity, Uri iconUri,
                         int orientation, int permissions, int renderer,
                         Runnable onAssembly, Runnable onSigning)
            throws IOException, GeneralSecurityException {
        if (context == null || gameLove == null || !gameLove.isFile()
                || destination == null || destination.exists()
                || gameKeyStore == null || !gameKeyStore.isFile()
                || password == null || identity == null
                || identity.versionCode > 2100000000
                || !OfflineBinaryManifest.validGameOptions(orientation, permissions)
                || !OfflineBinaryManifest.validRenderer(renderer))
            throw new IOException("Invalid offline AAB export inputs");
        File parent = destination.getAbsoluteFile().getParentFile();
        if (parent == null || !parent.isDirectory())
            throw new IOException("Missing private export directory");

        File template = OfflineApkTemplateStore.get(context);
        File overlay = null;
        File unsigned = null;
        try {
            overlay = File.createTempFile("aab-overlay-", ".zip", parent);
            copyOverlay(context, overlay);
            unsigned = File.createTempFile("aab-unsigned-", ".aab", parent);
            if (onAssembly != null) onAssembly.run();
            try (FileOutputStream output = new FileOutputStream(unsigned)) {
                OfflineAabGame.writeUnsigned(template, overlay, gameLove, output, identity,
                    iconUri == null ? null : OfflineApkIcon.fromDocument(context, iconUri),
                    orientation, permissions, renderer);
            }
            if (onSigning != null) onSigning.run();
            return OfflineAabSigner.sign(unsigned, destination, gameKeyStore, password,
                GameSigningKeyStore.KEY_ALIAS);
        } finally {
            if (overlay != null) overlay.delete();
            if (unsigned != null) unsigned.delete();
        }
    }

    /** Build-time compressed runtime estimate, without reading native libraries. */
    static long estimateRuntimeBytes(Context context) throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new IOException("Estimate cancelled");
        try (InputStream input = context.getAssets().open(ASSET)) {
            return OfflineAabTemplate.estimateRuntimeBytes(input);
        }
    }

    /** Only the installed editor's internal asset is accepted; no network or SAF import. */
    private static void copyOverlay(Context context, File target) throws IOException {
        long total = 0;
        try (InputStream input = context.getAssets().open(ASSET);
             FileOutputStream output = new FileOutputStream(target)) {
            byte[] buffer = new byte[32768];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (count == 0) continue;
                total += count;
                if (total > MAX_OVERLAY_BYTES) throw new IOException("AAB template exceeds size limit");
                output.write(buffer, 0, count);
            }
        }
        if (total == 0) throw new IOException("Missing AAB template data");
    }
}
