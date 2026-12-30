// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/** Read-only content URIs for previews and external viewers, not a workspace filesystem. */
public final class LocalProjectMediaProvider extends ContentProvider {
    private static final String SUFFIX = ".projectmedia";

    static Uri uri(Context context, ProjectStorage.Entry root, ProjectStorage.Entry file) {
        String relative = file.file.getAbsolutePath().substring(root.file.getAbsolutePath().length() + 1);
        Uri.Builder builder = new Uri.Builder().scheme("content").authority(context.getPackageName() + SUFFIX)
                .appendPath("file");
        for (String part : relative.split("/", -1)) builder.appendPath(part);
        return builder.appendQueryParameter("project", ProjectStorage.localIdentity(root.file, root.documentId))
                .appendQueryParameter("id", file.documentId).build();
    }

    @Override public boolean onCreate() { return true; }

    private static final class Opened {
        final LocalProjectFileAccess access;
        final ProjectStorage.Entry file;

        Opened(LocalProjectFileAccess access, ProjectStorage.Entry file) {
            this.access = access;
            this.file = file;
        }
    }

    private Opened resolve(Uri uri) throws IOException {
        Context context = getContext();
        if (context == null || uri == null || !context.getPackageName().concat(SUFFIX).equals(uri.getAuthority())
                || uri.getPathSegments().size() < 2 || !"file".equals(uri.getPathSegments().get(0)))
            throw new IOException("Invalid project file URI");
        LocalProjectManager.Selection saved = LocalProjectManager.saved(context);
        if (saved == null) throw new IOException("No selected local project");
        LocalProjectFileAccess access = new LocalProjectFileAccess(context, saved.folder);
        ProjectStorage.Entry root = access.rootEntry();
        if (!root.documentId.equals(saved.identity)
                || !ProjectStorage.localIdentity(root.file, root.documentId).equals(uri.getQueryParameter("project")))
            throw new IOException("Selected project changed");
        File target = root.file;
        java.util.List<String> parts = uri.getPathSegments();
        for (int i = 1; i < parts.size(); i++) {
            String part = parts.get(i);
            ProjectStorage.validateName(part);
            target = new File(target, part);
        }
        ProjectStorage.Entry file = access.entry(target);
        if (file.directory || !file.documentId.equals(uri.getQueryParameter("id")))
            throw new IOException("Selected file changed");
        return new Opened(access, file);
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read-only project media");
        try {
            Opened opened = resolve(uri);
            return opened.access.openDescriptor(opened.file, ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (IOException | RuntimeException e) {
            FileNotFoundException failure = new FileNotFoundException("Project file unavailable");
            failure.initCause(e);
            throw failure;
        }
    }

    @Override public String getType(Uri uri) {
        try {
            ProjectStorage.Entry file = resolve(uri).file;
            String mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                    android.webkit.MimeTypeMap.getFileExtensionFromUrl(Uri.encode(file.name))
                            .toLowerCase(java.util.Locale.ROOT));
            return mime == null ? file.mimeType : mime;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
                                  String sortOrder) {
        String[] columns = projection == null
                ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor cursor = new MatrixCursor(columns, 1);
        try {
            ProjectStorage.Entry file = resolve(uri).file;
            Object[] row = new Object[columns.length];
            for (int i = 0; i < columns.length; i++) {
                if (OpenableColumns.DISPLAY_NAME.equals(columns[i])) row[i] = file.name;
                else if (OpenableColumns.SIZE.equals(columns[i])) row[i] = file.size;
            }
            cursor.addRow(row);
        } catch (IOException | RuntimeException ignored) {}
        return cursor;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }
    @Override public int delete(Uri uri, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }
}
