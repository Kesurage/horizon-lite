// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Shared-storage access and volume boundaries for the editor flavor. */
final class LocalStorageAccess {
    private LocalStorageAccess() {}

    static boolean hasPermission(Context context) {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return Environment.isExternalStorageLegacy()
                && context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
                && context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    static final class Volume {
        final File root;
        final String uuid;
        final boolean primary;

        Volume(File root, String uuid, boolean primary) {
            this.root = root;
            this.uuid = uuid;
            this.primary = primary;
        }
    }

    static List<Volume> volumes(Context context) {
        ArrayList<Volume> result = new ArrayList<>();
        addVolume(result, Environment.getExternalStorageDirectory(), null, true);
        StorageManager manager = (StorageManager) context.getSystemService(Context.STORAGE_SERVICE);
        if (manager == null) return result;
        if (Build.VERSION.SDK_INT >= 30) {
            for (StorageVolume volume : manager.getStorageVolumes()) {
                if (!volume.isPrimary() && Environment.MEDIA_MOUNTED.equals(volume.getState()))
                    addVolume(result, volume.getDirectory(), volume.getUuid(), false);
            }
        } else {
            // API 29 does not provide StorageVolume.getDirectory(). The app's external
            // directories identify mounted volume roots without assuming a UUID path.
            for (File appFolder : context.getExternalFilesDirs(null)) {
                if (appFolder == null) continue;
                File data = appFolder.getParentFile();
                if (data != null) data = data.getParentFile();
                if (data != null) data = data.getParentFile();
                if (data == null || !"Android".equals(data.getName())) continue;
                StorageVolume volume = manager.getStorageVolume(appFolder);
                if (volume != null && !volume.isPrimary() && Environment.MEDIA_MOUNTED.equals(volume.getState()))
                    addVolume(result, data.getParentFile(), volume.getUuid(), false);
            }
        }
        return result;
    }

    private static void addVolume(List<Volume> volumes, File candidate, String uuid, boolean primary) {
        if (candidate == null) return;
        try {
            File root = candidate.getCanonicalFile();
            if (!root.isDirectory() || !root.canRead()) return;
            for (Volume volume : volumes) if (volume.root.equals(root)) return;
            volumes.add(new Volume(root, uuid, primary));
        } catch (IOException | SecurityException ignored) {}
    }

    static boolean allowed(Volume volume, File file) throws IOException {
        return LocalStoragePaths.allowed(volume.root, file);
    }

    static File projectRoot(Context context, File candidate) throws IOException {
        if (!hasPermission(context)) throw new IOException("Storage permission unavailable");
        File folder = candidate.getCanonicalFile();
        for (Volume volume : volumes(context)) {
            if (LocalStoragePaths.selectable(volume.root, folder) && folder.isDirectory() && folder.canRead() && folder.canWrite())
                return folder;
        }
        throw new IOException("Select an accessible folder within shared storage");
    }

    /** A primary volume or a known removable volume, independent of its mount device number. */
    static String volumeKey(Context context, File folder) throws IOException {
        for (Volume volume : volumes(context)) {
            if (LocalStoragePaths.selectable(volume.root, folder))
                return volume.primary ? "primary" : volume.uuid == null ? null : "uuid:" + volume.uuid;
        }
        throw new IOException("Project volume unavailable");
    }

    /** Recognize the platform external-storage provider's local volume ID convention.
     * Other providers may be cloud-backed or virtual; never infer a path from their IDs.
     */
    static File importedFolder(Context context, android.net.Uri tree, String documentId) {
        if (!hasPermission(context) || tree == null
                || !"com.android.externalstorage.documents".equals(tree.getAuthority()) || documentId == null)
            return null;
        int colon = documentId.indexOf(':');
        if (colon <= 0) return null;
        String volumeId = documentId.substring(0, colon);
        String path = documentId.substring(colon + 1);
        if (!LocalStoragePaths.relativeDocumentPath(path)) return null;
        for (Volume volume : volumes(context)) {
            if (!(volume.primary ? "primary".equalsIgnoreCase(volumeId)
                    : volume.uuid != null && volume.uuid.equalsIgnoreCase(volumeId))) continue;
            try {
                return projectRoot(context, new File(volume.root, path));
            } catch (IOException | RuntimeException ignored) {
                return null;
            }
        }
        return null;
    }
}
