// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Access through a granted Storage Access Framework document tree. */
final class SafProjectFileAccess implements ProjectFileAccess {
    private final ContentResolver resolver;
    private final Uri treeUri;

    SafProjectFileAccess(Context context, Uri treeUri) {
        this.resolver = context.getContentResolver();
        this.treeUri = treeUri;
    }

    @Override public List<ProjectStorage.Entry> list(ProjectStorage.Entry folder) throws IOException {
        File directory = folder.file;
        String dirId = folder.documentId;
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirId);
        Cursor cursor = resolver.query(childrenUri,
            new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
            }, null, null, null);
        if (cursor == null) throw new IOException("O Android nao conseguiu listar essa pasta.");

        ArrayList<ProjectStorage.Entry> result = new ArrayList<ProjectStorage.Entry>();
        try {
            int idColumn = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID);
            int nameColumn = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
            int mimeColumn = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE);
            if (idColumn < 0 || nameColumn < 0 || mimeColumn < 0) {
                throw new IOException("O provedor nao informou os dados necessarios.");
            }

            while (cursor.moveToNext()) {
                String id = cursor.getString(idColumn);
                String name = cursor.getString(nameColumn);
                String mime = cursor.getString(mimeColumn);
                if (id == null || name == null || name.isEmpty()) continue;

                boolean dir = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
                File child = new File(directory, name);
                Uri childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id);
                ProjectStorage.Entry entry = new ProjectStorage.Entry(child, childUri, id, dir, name, mime);
                int sizeColumn = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE);
                if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) entry.size = cursor.getLong(sizeColumn);
                result.add(entry);
            }
        } finally {
            cursor.close();
        }

        return result;
    }

    @Override public long size(ProjectStorage.Entry file) {
        Uri uri = file.uri;
        Cursor cursor = resolver.query(uri,
            new String[]{DocumentsContract.Document.COLUMN_SIZE}, null, null, null);
        try {
            if (cursor != null && cursor.moveToFirst()) {
                int sizeColumn = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE);
                if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) {
                    return cursor.getLong(sizeColumn);
                }
            }
        } finally {
            if (cursor != null) cursor.close();
        }

        return -1;
    }

    @Override public InputStream openRead(ProjectStorage.Entry file) throws IOException {
        return resolver.openInputStream(file.uri);
    }

    @Override public void write(ProjectStorage.Entry file, byte[] bytes) throws IOException {
        Uri uri = file.uri;
        OutputStream out = resolver.openOutputStream(uri, "wt");
        if (out == null) {
            throw new IOException("O provedor SAF nao abriu o documento para escrita.");
        }
        // O fechamento e parte da transacao do provedor; excecoes ao fechar
        // tambem precisam ser tratadas como falha de salvamento.
        try (OutputStream opened = out) {
            opened.write(bytes);
            opened.flush();
        }
    }

    @Override public ProjectStorage.Entry create(ProjectStorage.Entry parent, String name,
                                                   String mimeType, boolean directory) throws IOException {
        Uri created = DocumentsContract.createDocument(resolver, parent.uri, mimeType, name);
        if (created == null) throw new IOException("Provider refused to create document");
        return new ProjectStorage.Entry(new File(parent.file, name), created,
                DocumentsContract.getDocumentId(created), directory, name, mimeType);
    }

    @Override public boolean delete(ProjectStorage.Entry file) throws IOException {
        return DocumentsContract.deleteDocument(resolver, file.uri);
    }

    @Override public ProjectStorage.Entry rename(ProjectStorage.Entry file, String name) throws IOException {
        Uri renamed = DocumentsContract.renameDocument(resolver, file.uri, name);
        if (renamed == null) throw new IOException("Provider refused to rename document");
        return new ProjectStorage.Entry(new File(file.file.getParentFile(), name), renamed,
                DocumentsContract.getDocumentId(renamed), file.directory, name, file.mimeType);
    }

    @Override public ProjectStorage.Entry move(ProjectStorage.Entry file, ProjectStorage.Entry from,
                                                ProjectStorage.Entry to) throws IOException {
        Uri moved = DocumentsContract.moveDocument(resolver, file.uri, from.uri, to.uri);
        if (moved == null) throw new IOException("Provider refused to move document");
        return new ProjectStorage.Entry(new File(to.file, file.name), moved,
                DocumentsContract.getDocumentId(moved), file.directory, file.name, file.mimeType);
    }

    @Override public Uri externalUri(ProjectStorage.Entry file) {
        return file.uri;
    }
}
