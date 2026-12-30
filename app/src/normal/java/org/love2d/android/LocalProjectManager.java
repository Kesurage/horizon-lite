// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

import java.io.File;
import java.io.IOException;

/** Stores exactly one selected local folder and its filesystem identity. */
final class LocalProjectManager {
    private static final String PREFS = "codelove_local_project";

    private LocalProjectManager() {}

    static final class Selection {
        final File folder;
        final String identity, volume;
        final int boot;

        Selection(File folder, String identity, String volume, int boot) {
            this.folder = folder;
            this.identity = identity;
            this.volume = volume;
            this.boot = boot;
        }
    }

    static Selection saved(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String path = prefs.getString("path", null);
        String identity = prefs.getString("identity", null);
        return path == null || identity == null ? null : new Selection(new File(path), identity,
                prefs.getString("volume", null), prefs.getInt("boot", -1));
    }

    private static int boot(Context context) {
        try {
            return Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (RuntimeException error) {
            return -1;
        }
    }

    static boolean register(Context context, ProjectStorage storage) throws IOException {
        if (!storage.isLocal()) throw new IllegalArgumentException("Local project required");
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("path", storage.getRoot().getAbsolutePath())
                .putString("identity", storage.rootIdentity())
                .putString("volume", LocalStorageAccess.volumeKey(context, storage.getRoot()))
                .putInt("boot", boot(context)).commit();
    }

    static ProjectStorage restore(Context context, Selection selection) throws IOException {
        ProjectStorage storage = ProjectStorage.local(context, selection.folder);
        if (!storage.getRoot().equals(selection.folder)
                || !LocalStoragePaths.canRestoreRegistration(selection.identity, storage.rootIdentity(),
                        selection.volume, LocalStorageAccess.volumeKey(context, storage.getRoot()),
                        selection.boot, boot(context)))
            throw new IOException("Saved folder identity changed");
        // Validate access before refreshing the registration for the current mount.
        storage.list(storage.getRoot());
        if (!register(context, storage)) throw new IOException("Cannot refresh project registration");
        return storage;
    }
}
