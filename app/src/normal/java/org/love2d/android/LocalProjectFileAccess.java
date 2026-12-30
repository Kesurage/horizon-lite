// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Direct filesystem I/O, confined to the selected folder. No SAF document operations. */
final class LocalProjectFileAccess implements ProjectFileAccess {
    private final Context context;
    private final File root;
    private final String rootId;

    LocalProjectFileAccess(Context context, File selected) throws IOException {
        this.context = context.getApplicationContext();
        this.root = LocalStorageAccess.projectRoot(context, selected);
        StructStat stat = stat(root);
        if (!OsConstants.S_ISDIR(stat.st_mode)) throw new IOException("Invalid project folder");
        this.rootId = identity(stat);
    }

    ProjectStorage.Entry rootEntry() throws IOException { return entry(root); }

    static String identity(StructStat stat) {
        return Long.toString(stat.st_dev) + ":" + Long.toString(stat.st_ino);
    }

    private static StructStat stat(File file) throws IOException {
        try { return Os.lstat(file.getPath()); }
        catch (ErrnoException e) { throw new IOException("Cannot access file", e); }
    }

    private void verifyRoot() throws IOException {
        if (!LocalStorageAccess.hasPermission(context)
                || !root.equals(root.getCanonicalFile())
                || !rootId.equals(identity(stat(root))) || !root.isDirectory())
            throw new IOException("Project folder unavailable or replaced");
    }

    private StructStat inspect(File file) throws IOException {
        verifyRoot();
        if (!LocalStoragePaths.canonicalInside(root, file))
            throw new IOException("File outside project or symbolic link");
        StructStat stat = stat(file);
        if (!OsConstants.S_ISREG(stat.st_mode) && !OsConstants.S_ISDIR(stat.st_mode))
            throw new IOException("Unsupported file type");
        return stat;
    }

    private StructStat verify(ProjectStorage.Entry item) throws IOException {
        StructStat stat = inspect(item.file);
        if (!identity(stat).equals(item.documentId)
                || OsConstants.S_ISDIR(stat.st_mode) != item.directory)
            throw new IOException("File identity changed");
        return stat;
    }

    void verifyListed(ProjectStorage.Entry item) throws IOException {
        verify(item);
    }

    ProjectStorage.Entry lookupChild(ProjectStorage.Entry parent, String name) throws IOException {
        File path = child(parent, name);
        if (Files.notExists(path.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) return null;
        return entry(path);
    }

    ProjectStorage.Entry entry(File file) throws IOException {
        return entry(file, inspect(file));
    }

    private ProjectStorage.Entry entry(File file, StructStat stat) {
        boolean directory = OsConstants.S_ISDIR(stat.st_mode);
        ProjectStorage.Entry result = new ProjectStorage.Entry(file, Uri.fromFile(file), identity(stat),
                directory, file.getName(), directory ? DocumentsContract.Document.MIME_TYPE_DIR
                        : ProjectStorage.mimeFor(file.getName()));
        result.size = directory ? -1 : stat.st_size;
        return result;
    }

    @Override public List<ProjectStorage.Entry> list(ProjectStorage.Entry directory) throws IOException {
        verify(directory);
        if (!directory.directory) throw new IOException("Not a directory");
        File[] children = directory.file.listFiles();
        if (children == null) throw new IOException("Cannot list folder");
        ArrayList<ProjectStorage.Entry> result = new ArrayList<>();
        for (File child : children) {
            // Shared storage normally exposes regular files and folders only; do
            // not follow symbolic links even when a filesystem permits them.
            StructStat stat = stat(child);
            if (OsConstants.S_ISLNK(stat.st_mode)) continue;
            if (!OsConstants.S_ISREG(stat.st_mode) && !OsConstants.S_ISDIR(stat.st_mode)) continue;
            if (!LocalStoragePaths.canonicalInside(root, child))
                throw new IOException("File outside project or symbolic link");
            result.add(entry(child, stat));
        }
        verify(directory);
        return result;
    }

    @Override public long size(ProjectStorage.Entry file) throws IOException {
        return verify(file).st_size;
    }

    /** Verify the opened descriptor, not just the path observed before opening. */
    ParcelFileDescriptor openDescriptor(ProjectStorage.Entry file, int mode) throws IOException {
        verify(file);
        if (file.directory) throw new IOException("Not a file");
        ParcelFileDescriptor opened = ParcelFileDescriptor.open(file.file, mode);
        try {
            StructStat stat = Os.fstat(opened.getFileDescriptor());
            if (!OsConstants.S_ISREG(stat.st_mode) || !identity(stat).equals(file.documentId))
                throw new IOException("File changed before opening");
            verify(file);
            return opened;
        } catch (ErrnoException | IOException | RuntimeException failure) {
            try { opened.close(); } catch (IOException close) { failure.addSuppressed(close); }
            throw new IOException("Cannot verify opened file", failure);
        }
    }

    @Override public InputStream openRead(ProjectStorage.Entry file) throws IOException {
        return new ParcelFileDescriptor.AutoCloseInputStream(
                openDescriptor(file, ParcelFileDescriptor.MODE_READ_ONLY));
    }

    @Override public void write(ProjectStorage.Entry file, byte[] bytes) throws IOException {
        // ProjectStorage already persisted a recovery journal. Open WITHOUT
        // truncation; only truncate the verified inode; fsync before confirmation.
        ParcelFileDescriptor fd = openDescriptor(file, ParcelFileDescriptor.MODE_WRITE_ONLY);
        try (ParcelFileDescriptor.AutoCloseOutputStream out =
                     new ParcelFileDescriptor.AutoCloseOutputStream(fd)) {
            try { Os.ftruncate(fd.getFileDescriptor(), 0); }
            catch (ErrnoException e) { throw new IOException("Cannot truncate file", e); }
            out.write(bytes);
            out.flush();
            out.getFD().sync();
        }
        verify(file);
    }

    private File child(ProjectStorage.Entry parent, String name) throws IOException {
        verify(parent);
        if (!parent.directory) throw new IOException("Not a directory");
        ProjectStorage.validateName(name);
        File child = new File(parent.file, name);
        if (!LocalStoragePaths.canonicalInside(root, child))
            throw new IOException("Invalid destination");
        return child;
    }

    @Override public ProjectStorage.Entry create(ProjectStorage.Entry parent, String name,
                                                  String mimeType, boolean directory) throws IOException {
        File child = child(parent, name);
        if (directory) Files.createDirectory(child.toPath());
        else Files.createFile(child.toPath());
        return entry(child);
    }

    @Override public boolean delete(ProjectStorage.Entry file) throws IOException {
        if (file.file.equals(root)) throw new IOException("Cannot delete project root");
        // Preflight the entire tree so unreadable or unsupported descendants do
        // not become silently skipped files. Delete from leaves to root.
        ArrayList<ProjectStorage.Entry> items = new ArrayList<>();
        collect(file, items);
        for (int i = items.size() - 1; i >= 0; i--) {
            ProjectStorage.Entry item = items.get(i);
            verify(item);
            Files.delete(item.file.toPath());
        }
        return true;
    }

    private void collect(ProjectStorage.Entry file, List<ProjectStorage.Entry> items) throws IOException {
        java.util.ArrayDeque<ProjectStorage.Entry> pending = new java.util.ArrayDeque<>();
        pending.add(file);
        while (!pending.isEmpty()) {
            ProjectStorage.Entry item = pending.removeLast();
            verify(item);
            items.add(item);
            if (!item.directory) continue;
            File[] children = item.file.listFiles();
            if (children == null) throw new IOException("Cannot list folder for deletion");
            for (File child : children) pending.add(entry(child));
        }
    }

    private ProjectStorage.Entry relocate(ProjectStorage.Entry file, ProjectStorage.Entry parent,
                                           String name) throws IOException {
        if (file.file.equals(root)) throw new IOException("Cannot move project root");
        StructStat original = verify(file);
        File destination = child(parent, name);
        if (file.directory && LocalStoragePaths.inside(file.file, destination))
            throw new IOException("Cannot move folder into itself");
        if (original.st_dev != verify(parent).st_dev) throw new IOException("Different storage volume");
        // No REPLACE_EXISTING, no copy/delete fallback across storage volumes.
        Files.move(file.file.toPath(), destination.toPath());
        ProjectStorage.Entry moved = entry(destination);
        if (!moved.documentId.equals(file.documentId)) throw new IOException("File identity changed during move");
        return moved;
    }

    @Override public ProjectStorage.Entry rename(ProjectStorage.Entry file, String name) throws IOException {
        return relocate(file, entry(file.file.getParentFile()), name);
    }

    @Override public ProjectStorage.Entry move(ProjectStorage.Entry file, ProjectStorage.Entry from,
                                               ProjectStorage.Entry to) throws IOException {
        verify(from);
        if (!from.file.equals(file.file.getParentFile())) throw new IOException("Source folder changed");
        return relocate(file, to, file.name);
    }

    @Override public Uri externalUri(ProjectStorage.Entry file) throws IOException {
        verify(file);
        if (file.directory) throw new IOException("Cannot share folder");
        return LocalProjectMediaProvider.uri(context, rootEntry(), file);
    }
}
