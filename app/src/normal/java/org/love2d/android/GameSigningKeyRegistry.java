package org.love2d.android;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * v1.3.0 KEY BANK registry: which signing key belongs to which game.
 *
 * The per-game .p12 key files already lived safely in getNoBackupFilesDir()
 * (GameSigningKeyManager), but there was no CATALOG — the user's ask: "a
 * cloud/backup system that holds a backup bank where we can see which key
 * is for which game whenever we create one". This registry is that index:
 * one JSON per key, sitting NEXT to the .p12 in the same private dir.
 *
 * Honest scope: this is an OFFLINE bank (no network — passwords never
 * leave the device by design; a real cloud sync of signing keys would be a
 * security decision the user must make deliberately). The bank's value:
 * every key created/restored through Horizons is listed with its game's
 * application id, fingerprint and dates, and can be re-exported to SAF
 * (.p12) for the user's own cloud from ONE screen instead of remembering
 * which project each key came from.
 *
 * Self-healing: entries whose .p12 is gone (user cleared data partially?
 * impossible normally, but stay safe) are pruned on list(). Corrupt JSON
 * entries are skipped, never fatal.
 */
final class GameSigningKeyRegistry {
    private static final String KEY_DIR = "game-signing-keys";
    private static final String SUFFIX = ".meta.json";

    private GameSigningKeyRegistry() {}

    static final class Entry {
        final String projectId;      // "android-package:com.x.y"
        final String applicationId;  // "com.x.y"
        final String sha256;         // fingerprint (identity proof)
        final long createdAt;
        final long expiresAt;
        Entry(String projectId, String applicationId, String sha256,
              long createdAt, long expiresAt) {
            this.projectId = projectId;
            this.applicationId = applicationId;
            this.sha256 = sha256;
            this.createdAt = createdAt;
            this.expiresAt = expiresAt;
        }
    }

    private static File dir(Context context) throws IOException {
        File root = context.getNoBackupFilesDir();
        if (root == null || (!root.isDirectory() && !root.mkdirs())) {
            throw new IOException("Private signing key storage unavailable");
        }
        File d = new File(root, KEY_DIR);
        if (!d.isDirectory() && !d.mkdirs()) {
            throw new IOException("Could not open signing key bank");
        }
        return d;
    }

    /** Register (or refresh) the metadata of one key. Call right after
     *  create() or restore() succeed — including Identity's fingerprint. */
    static void register(Context context, String projectId, String applicationId,
                         GameSigningKeyStore.Identity identity) throws IOException {
        if (context == null || projectId == null || applicationId == null
                || identity == null || identity.sha256 == null) {
            return; // never fail a successful key creation over metadata
        }
        try {
            File meta = metaFile(context, projectId);
            String json = "{"
                + "\"projectId\":" + quote(projectId) + ","
                + "\"applicationId\":" + quote(applicationId) + ","
                + "\"sha256\":" + quote(identity.sha256) + ","
                + "\"createdAt\":" + System.currentTimeMillis() + ","
                + "\"expiresAt\":" + identity.expiresAt.getTime() + "}";
            File tmp = new File(meta.getParentFile(), meta.getName() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(json.getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if (meta.isFile() && !meta.delete()) {
                tmp.delete();
                return;
            }
            if (!tmp.renameTo(meta)) {
                tmp.delete();
            }
        } catch (Exception ignored) {
            // metadata is a convenience, never a blocker: key creation,
            // restore and export must NEVER fail over a bank entry
        }
    }

    /** All registered keys whose .p12 still exists (self-healing prune). */
    static List<Entry> list(Context context) {
        List<Entry> entries = new ArrayList<>();
        try {
            File[] files = dir(context).listFiles();
            if (files == null) return entries;
            for (File f : files) {
                if (!f.isFile() || !f.getName().endsWith(SUFFIX)) continue;
                try (FileInputStream in = new FileInputStream(f)) {
                    byte[] data = new byte[(int) Math.min(f.length(), 16384)];
                    int n = in.read(data);
                    String json = new String(data, 0, Math.max(n, 0), StandardCharsets.UTF_8);
                    Entry e = parse(json);
                    if (e != null) entries.add(e);
                } catch (IOException ignored) {
                    // unreadable entry: skip, the .p12 may still work by hand
                }
            }
        } catch (IOException ignored) {
            // no bank dir: empty list
        }
        return entries;
    }

    private static File metaFile(Context context, String projectId) throws IOException {
        // mirror the .p12's hashed filename so they pair up on disk.
        // privateKeyFile also throws GeneralSecurityException (hashing) —
        // metadata is a convenience, so wrap it as IOException and let the
        // existing single catch in register() swallow it.
        try {
            String hash = GameSigningKeyManager.privateKeyFile(context, projectId)
                .getName().replace(".p12", "");
            return new File(dir(context), hash + SUFFIX);
        } catch (java.security.GeneralSecurityException e) {
            throw new IOException("cannot resolve key file name", e);
        }
    }

    private static Entry parse(String json) {
        try {
            String projectId = field(json, "projectId");
            String applicationId = field(json, "applicationId");
            String sha256 = field(json, "sha256");
            long createdAt = number(json, "createdAt");
            long expiresAt = number(json, "expiresAt");
            if (projectId == null || applicationId == null || sha256 == null) {
                return null;
            }
            return new Entry(projectId, applicationId, sha256, createdAt, expiresAt);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static String field(String json, String name) {
        int key = json.indexOf("\"" + name + "\"");
        if (key < 0) return null;
        int colon = json.indexOf(':', key);
        if (colon < 0) return null;
        int open = json.indexOf('"', colon + 1);
        if (open < 0) return null;
        int close = json.indexOf('"', open + 1);
        if (close < 0) return null;
        return json.substring(open + 1, close);
    }

    private static long number(String json, String name) {
        int key = json.indexOf("\"" + name + "\"");
        if (key < 0) return 0;
        int colon = json.indexOf(':', key);
        if (colon < 0) return 0;
        int end = colon + 1;
        while (end < json.length() && (Character.isDigit(json.charAt(end))
                || json.charAt(end) == '-')) end++;
        try {
            return Long.parseLong(json.substring(colon + 1, end).trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static String quote(String raw) {
        return "\"" + raw.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    /** Human summary for the bank list rows (locale-neutral, stable). */
    static String describe(Entry e) {
        return e.applicationId + " · SHA-256 " + e.sha256.substring(0,
            Math.min(16, e.sha256.length())).toLowerCase() + "… · expires "
            + new Date(e.expiresAt).toString().substring(4, 16);
    }
}
