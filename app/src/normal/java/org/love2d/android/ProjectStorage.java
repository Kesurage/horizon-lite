// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.content.Context;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Project filesystem, recovery journals and runtime snapshots.
 * All document I/O is delegated to ProjectFileAccess; no workspace copy is created.
 */
final class ProjectStorage implements CodeEditor.Storage {
    static final class Entry {
        final File file;
        final Uri uri;
        final String documentId;
        final boolean directory;
        final String name;
        final String mimeType;
        long size = -1;

        Entry(File file, Uri uri, String documentId, boolean directory,
              String name, String mimeType) {
            this.file = file;
            this.uri = uri;
            this.documentId = documentId;
            this.directory = directory;
            this.name = name;
            this.mimeType = mimeType;
        }
    }

    private static final int MAX_DEPTH = 32;
    private static final int MAX_ENTRIES = 10000;
    private static final long MAX_EDITOR_TEXT_BYTES = EditorRecoveryStore.MAX_BYTES;

    private final EditorRecoveryStore recovery;
    private final ProjectFileAccess access;
    private final String projectIdentity;
    private final String rootDocumentId;
    private final String displayName;
    private final File projectRoot;
    private final Map<String, Uri> uriByPath = new HashMap<String, Uri>();
    private final Map<String, String> idByPath = new HashMap<String, String>();
    private final Map<String, Boolean> dirByPath = new HashMap<String, Boolean>();

    ProjectStorage(Context context, Uri treeUri, String rootDocumentId, String displayName) {
        this(context, new SafProjectFileAccess(context.getApplicationContext(), treeUri),
                safRoot(context, treeUri, rootDocumentId, displayName),
                DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocumentId),
                rootDocumentId, displayName, treeUri.toString() + "#" + rootDocumentId);
    }

    static ProjectStorage local(Context context, File selected) throws IOException {
        LocalProjectFileAccess access = new LocalProjectFileAccess(context, selected);
        Entry root = access.rootEntry();
        return new ProjectStorage(context, access, root.file, root.uri, root.documentId,
                root.name, localIdentity(root.file, root.documentId));
    }

    static String localIdentity(File root, String documentId) {
        return "local:" + Uri.fromFile(root).toString() + "#" + documentId;
    }

    boolean isLocal() { return access instanceof LocalProjectFileAccess; }

    String rootIdentity() { return rootDocumentId; }

    private ProjectStorage(Context context, ProjectFileAccess access, File root, Uri rootUri,
                           String rootDocumentId, String displayName, String projectIdentity) {
        this.access = access;
        this.recovery = new EditorRecoveryStore(new File(context.getApplicationContext().getNoBackupFilesDir(),
                EditorRecoveryStore.DIRECTORY));
        this.projectIdentity = projectIdentity;
        this.rootDocumentId = rootDocumentId;
        this.displayName = displayName(displayName);
        this.projectRoot = root;
        remember(root, rootUri, rootDocumentId, true);
    }

    private static String displayName(String name) {
        return name == null || name.trim().isEmpty() ? "Projeto" : name.trim();
    }

    private static File safRoot(Context context, Uri treeUri, String rootDocumentId, String displayName) {
        String key = sha1(treeUri.toString() + "#" + rootDocumentId);
        displayName = displayName(displayName);
        String safeName = displayName.replaceAll("[\\/:*?\"<>|]", "_");
        if (safeName.isEmpty()) safeName = "Projeto";
        return new File(new File(context.getApplicationContext().getCacheDir(),
                ".codelove-direct"), key + File.separator + safeName);
    }

    File getRoot() {
        return projectRoot;
    }

    String getDisplayName() {
        return displayName;
    }

    synchronized boolean contains(File file) {
        if (file == null) return false;
        String root = projectRoot.getAbsolutePath();
        String path = file.getAbsolutePath();
        return path.equals(root) || path.startsWith(root + File.separator);
    }

    synchronized boolean isKnown(File file) {
        return file != null && uriByPath.containsKey(file.getAbsolutePath());
    }

    synchronized boolean isDirectory(File file) {
        Boolean value = file == null ? null : dirByPath.get(file.getAbsolutePath());
        return value != null && value;
    }

    /** Project root this storage owns. */
    synchronized File root() {
        return projectRoot;
    }

    // Rescan ancestors so a collapsed folder cannot hide a deletion.
    synchronized File resolveOpenDocument(File file) throws IOException {
        if (!contains(file) || file.equals(projectRoot)) return null;
        String previousId = idByPath.get(file.getAbsolutePath());
        File parent = file.getParentFile();
        if (!parent.equals(projectRoot)) {
            File resolvedParent = resolveOpenDocument(parent);
            if (resolvedParent == null || !resolvedParent.equals(parent)) return null;
        }
        for (Entry entry : list(parent)) {
            if (entry.file.equals(file)) return entry.file;
        }
        if (previousId != null) {
            for (Map.Entry<String, String> entry : idByPath.entrySet()) {
                if (previousId.equals(entry.getValue())) return new File(entry.getKey());
            }
        }
        return null;
    }

    /** An external move can leave no cached entry in the destination directory. */
    synchronized File resolveOpenDocument(File file, EditorRecoveryStore.Target expected) throws IOException {
        File resolved = resolveOpenDocument(file);
        if (!isLocal() || expected == null || !recoveryProject().equals(expected.project))
            return resolved;
        if (resolved != null && expected.document.equals(idByPath.get(resolved.getAbsolutePath())))
            return resolved;
        Entry moved = findLocalDocument(requireEntry(projectRoot), expected.document, 0, new int[]{0});
        if (moved == null) return resolved;
        // Populate and recheck only the destination ancestors, not the entire editor cache.
        String relative = moved.file.getAbsolutePath().substring(projectRoot.getAbsolutePath().length() + 1);
        return resolveRecoveryTarget(new EditorRecoveryStore.Target(recoveryProject(), expected.document, relative));
    }

    // Call only after resolveOpenDocument(file, target) completed without finding a match.
    // A failed lookup, replacement, or a previous mount is not evidence of deletion.
    boolean confirmedLocalDeletion(File file, EditorRecoveryStore.Target target) {
        // java.nio.file.Files needs API 26; horizons-lite still supports 23.
        // File.exists() answers the same question for this guard.
        return isLocal() && target != null && recoveryProject().equals(target.project)
                && LocalStoragePaths.relativeDocumentPath(target.path)
                && new File(projectRoot, target.path).equals(file)
                && !file.exists();
    }

    synchronized boolean deletedDraftSource(EditorRecoveryStore.Target target) {
        if (!isLocal() || !recoveryProject().equals(target.project)
                || !LocalStoragePaths.relativeDocumentPath(target.path)) return false;
        File source = new File(projectRoot, target.path);
        try {
            return resolveOpenDocument(source, target) == null && confirmedLocalDeletion(source, target);
        } catch (IOException | RuntimeException unavailable) {
            return false;
        }
    }

    /** Only a unique, verified identity within the project can authorize moving a companion. */
    private Entry findLocalDocument(Entry directory, String identity, int depth, int[] count)
            throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("Project too deep to locate moved file");
        Entry match = null;
        for (Entry item : access.list(directory)) {
            if (++count[0] > MAX_ENTRIES) throw new IOException("Project too large to locate moved file");
            if (ExportArtifactPolicy.editorMetadata(item.name, item.directory, depth)) continue;
            Entry found = item.directory ? findLocalDocument(item, identity, depth + 1, count)
                    : identity.equals(item.documentId) ? item : null;
            if (found == null) continue;
            if (match != null) throw new IOException("Ambiguous moved file identity");
            match = found;
        }
        return match;
    }

    synchronized boolean isFile(File file) {
        Boolean value = file == null ? null : dirByPath.get(file.getAbsolutePath());
        return value != null && !value;
    }

    String recoveryProject() {
        return projectIdentity;
    }

    List<EditorRecoveryStore.Target> pendingRecoveryTargets() throws IOException {
        return recovery.pendingTargets(recoveryProject(), isLocal());
    }

    synchronized EditorRecoveryStore.Target recoveryTarget(File file) throws IOException {
        if (!contains(file) || file.equals(projectRoot)) throw new IOException("Invalid recovery document");
        return new EditorRecoveryStore.Target(recoveryProject(), requireDocumentId(file),
                file.getAbsolutePath().substring(projectRoot.getAbsolutePath().length() + 1));
    }

    /** Compare the confirmed bytes in the same write path that publishes the journal. */
    synchronized boolean writeTextChecked(File file, EditorRecoveryStore.Target expected,
            String current, String replacement) throws IOException {
        if (expected == null || current == null || !file.equals(resolveRecoveryTarget(expected)))
            throw new IOException("Project document changed before save");
        return writeText(file, replacement, expected, EditorTextCodec.encode(current));
    }

    /** Resolve a recovery record by its recorded path AND document identity. */
    synchronized File resolveRecoveryTarget(EditorRecoveryStore.Target target) throws IOException {
        return resolveTarget(target, false);
    }

    /** Explorer selections retain the identity seen at selection time, including directories. */
    synchronized String explorerDocumentId(File file) throws IOException {
        if (!contains(file)) throw new IOException("Document outside project");
        return requireDocumentId(file);
    }

    synchronized void verifyExplorerDocument(File file, String documentId, boolean directory) throws IOException {
        if (documentId == null || !contains(file)) throw new IOException("Invalid explorer document");
        if (isLocal()) {
            Entry listed = requireEntry(file);
            if (directory != listed.directory || !documentId.equals(listed.documentId))
                throw new IOException("Explorer selection changed");
            ((LocalProjectFileAccess) access).verifyListed(listed);
            return;
        }
        if (file.equals(projectRoot)) {
            if (!directory || !rootDocumentId.equals(documentId))
                throw new IOException("Project identity changed");
            list(projectRoot);
            return;
        }
        EditorRecoveryStore.Target target = new EditorRecoveryStore.Target(recoveryProject(), documentId,
                file.getAbsolutePath().substring(projectRoot.getAbsolutePath().length() + 1));
        if (!file.equals(resolveTarget(target, directory)))
            throw new IOException("Explorer document changed");
    }

    private File resolveTarget(EditorRecoveryStore.Target target, boolean directory) throws IOException {
        if (!recoveryProject().equals(target.project)) throw new IOException("Recovery project mismatch");
        File folder = projectRoot;
        String[] parts = target.path.split("/", -1);
        for (int i = 0; i < parts.length; i++) {
            validateName(parts[i]);
            Entry found = null;
            for (Entry entry : list(folder)) {
                if (!parts[i].equals(entry.name)) continue;
                if (found != null) throw new IOException("Ambiguous recovery document path");
                found = entry;
            }
            boolean last = i == parts.length - 1;
            if (found == null || found.directory != (!last || directory))
                throw new IOException("Recovery document is unavailable");
            if (last) {
                if (!target.document.equals(found.documentId))
                    throw new IOException("Recovery document identity changed");
                return found.file;
            }
            folder = found.file;
        }
        throw new IOException("Invalid recovery path");
    }

    synchronized void inspectInterruptedWrite(File file) throws IOException {
        checkInterruptedSave(file);
    }

    /** Check paired and detached save journals independently of the current directory listing.
     * A removed or renamed file may no longer be visited by the copy.
     * This exception is only used by Play/export to display the recorded path.
     */
    synchronized void requireNoPendingProjectSaves() throws IOException {
        if (isLocal()) {
            for (EditorRecoveryStore.Target target : pendingRecoveryTargets()) {
                EditorRecoveryStore.Record saved = recovery.load(EditorRecoveryStore.SAVE, target);
                if (saved == null) continue;
                try {
                    resolveRecoveryTarget(saved.target);
                } catch (IOException | RuntimeException unavailable) {
                    // The current file may contain a partial save from the previous mount.
                    throw new InterruptedSaveException(saved, null);
                }
            }
        }
    }

    static final class InterruptedSaveException extends IOException {
        final EditorRecoveryStore.Record record;
        final byte[] observed;
        InterruptedSaveException(EditorRecoveryStore.Record record, byte[] observed) {
            super("Interrupted project save requires a recovery decision");
            this.record = record;
            this.observed = observed;
        }
    }

    private void checkInterruptedSave(File file) throws IOException {
        EditorRecoveryStore.Target target = recoveryTarget(file);
        EditorRecoveryStore.Record record = recovery.load(EditorRecoveryStore.SAVE, target);
        if (record == null) return;
        byte[] current = readDocumentBytes(requireEntry(file));
        if (record.matchesSavedContents(current)) {
            if (Arrays.equals(current, record.before) && !Arrays.equals(record.before, record.after)
                    && recovery.load(EditorRecoveryStore.DRAFT, target) == null) {
                // A durable save record may be the only surviving edited text.
                recovery.write(EditorRecoveryStore.DRAFT, record);
            }
            recovery.delete(EditorRecoveryStore.SAVE, target);
            return;
        }
        throw new InterruptedSaveException(record, current);
    }

    synchronized void resolveInterruptedSave(File file, InterruptedSaveException expected,
                                            boolean restore) throws IOException {
        EditorRecoveryStore.Target target = recoveryTarget(file);
        EditorRecoveryStore.Record record = recovery.load(EditorRecoveryStore.SAVE, target);
        Entry document = requireEntry(file);
        if (record == null || !target.sameDocument(expected.record.target)
                || !Arrays.equals(record.before, expected.record.before)
                || !Arrays.equals(record.after, expected.record.after)
                || !Arrays.equals(readDocumentBytes(document), expected.observed))
            throw new IOException("Recovery document changed; reopen before deciding");
        if (restore) {
            writeDocumentBytes(document, record.before);
            if (!Arrays.equals(record.before, readDocumentBytes(document)))
                throw new IOException("Storage did not confirm restored contents");
        }
        if (!Arrays.equals(record.before, record.after)
                && recovery.load(EditorRecoveryStore.DRAFT, target) == null) {
            recovery.write(EditorRecoveryStore.DRAFT, record);
        }
        recovery.delete(EditorRecoveryStore.SAVE, target);
    }

    public synchronized String readText(File file, long maxBytes) throws IOException {
        checkInterruptedSave(file);
        Entry document = requireEntry(file);
        if (access.size(document) > maxBytes) throw new IOException("Arquivo grande demais.");
        InputStream in = access.openRead(document);
        if (in == null) throw new IOException("Nao foi possivel abrir o arquivo.");
        try {
            byte[] data = readAll(in, maxBytes);
            for (byte b : data) {
                if (b == 0) return null;
            }
            return EditorTextCodec.decode(data, data.length);
        } finally {
            in.close();
        }
    }

    /**
     * Grava DIRETAMENTE no arquivo original. Antes de truncar, publica
     * um registro privado com os bytes anteriores e os pretendidos. Se o
     * processo morrer, o proximo acesso compara os bytes e pede uma decisao
     * explicita quando o resultado nao corresponde a nenhum dos dois.
     */
    public synchronized boolean writeText(File file, String text) {
        return writeText(file, text, null, null);
    }

    private boolean writeText(File file, String text, EditorRecoveryStore.Target expected,
                              byte[] confirmed) {
        if (file == null || text == null) return false;
        final byte[] replacement;
        try {
            replacement = EditorTextCodec.encode(text);
        } catch (EditorTextCodec.InvalidEncodingException error) {
            android.util.Log.w("CodeLove", "Invalid UTF-8 text", error);
            return false;
        }
        if (replacement.length > MAX_EDITOR_TEXT_BYTES) {
            android.util.Log.w("CodeLove", "Arquivo editado excede o limite de tamanho: " + file);
            return false;
        }

        final Entry document;
        final byte[] original;
        final EditorRecoveryStore.Target target;
        try {
            checkInterruptedSave(file);
            document = requireEntry(file);
            target = recoveryTarget(file);
            // Never truncate unless the previous content is durably staged.
            original = readDocumentBytes(document);
            if (expected != null && (!expected.sameDocument(target) || !Arrays.equals(confirmed, original)))
                throw new IOException("Project contents changed before journaling");
            recovery.write(EditorRecoveryStore.SAVE,
                    new EditorRecoveryStore.Record(target, original, replacement));
            try {
                if (!file.equals(resolveRecoveryTarget(target))
                        || !Arrays.equals(original, readDocumentBytes(document)))
                    throw new IOException("Project contents changed before truncation");
            } catch (IOException | RuntimeException verificationError) {
                // No write was attempted, even if the provider threw instead of
                // returning different bytes. Remove only this unused journal.
                try {
                    recovery.delete(EditorRecoveryStore.SAVE, target);
                } catch (IOException cleanupError) {
                    verificationError.addSuppressed(cleanupError);
                }
                throw verificationError;
            }
        } catch (Exception e) {
            android.util.Log.w("CodeLove", "Falha ao proteger arquivo antes do Save: "
                + file, e);
            return false;
        }

        try {
            writeDocumentBytes(document, replacement);
            if (!Arrays.equals(replacement, readDocumentBytes(document))) {
                throw new IOException("O armazenamento nao confirmou o conteudo salvo.");
            }
            try {
                recovery.delete(EditorRecoveryStore.SAVE, target);
            } catch (IOException cleanupError) {
                // Verified saved bytes take precedence; the next read will reconcile.
                android.util.Log.w("CodeLove", "Could not clear verified save record", cleanupError);
            }
            return true;
        } catch (Exception writeError) {
            android.util.Log.w("CodeLove", "Falha ao salvar arquivo: " + file,
                writeError);
            // A partial write and a concurrent external edit cannot reliably
            // be distinguished. Never overwrite unknown bytes here.
            // Reuse the normal journal reconciliation for known contents only.
            try {
                if (!file.equals(resolveRecoveryTarget(target)))
                    throw new IOException("Project document changed after write failure");
                checkInterruptedSave(file);
            } catch (IOException | RuntimeException recoveryError) {
                android.util.Log.w("CodeLove", "Save recovery retained for explicit review", recoveryError);
            }
            // Keep the editor dirty until the user retries a verified save.
            return false;
        }
    }

    private byte[] readDocumentBytes(Entry document) throws IOException {
        try (InputStream opened = access.openRead(document)) {
            if (opened == null) throw new IOException("Nao foi possivel abrir o documento para leitura.");
            return readAll(opened, MAX_EDITOR_TEXT_BYTES);
        }
    }

    private void writeDocumentBytes(Entry document, byte[] bytes) throws IOException {
        access.write(document, bytes);
    }

    synchronized List<Entry> list(File directory) throws IOException {
        // DocumentsProvider may throw unchecked exceptions when a persisted
        // tree grant still exists but the granted folder was moved or removed.
        // Expose these access failures through the existing checked I/O contract.
        try {
            return listDocuments(directory);
        } catch (IllegalArgumentException | SecurityException | IllegalStateException e) {
            throw new IOException("Cannot access project directory", e);
        }
    }

    private List<Entry> listDocuments(File directory) throws IOException {
        List<Entry> result = access.list(requireEntry(directory));

        // Reconcilia o cache de identificadores com o estado atual do provider.
        // Novos itens entram; removidos ou substituidos perdem os mapeamentos
        // antigos, inclusive os descendentes de pastas que mudaram de identidade.
        reconcileChildren(directory, result);

        Collections.sort(result, new Comparator<Entry>() {
            @Override public int compare(Entry a, Entry b) {
                if (a.directory != b.directory) return a.directory ? -1 : 1;
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        return result;
    }

    synchronized Entry createFile(File parent, String name) throws IOException {
        validateName(name);
        Entry created = access.create(requireEntry(parent), name, mimeFor(name), false);
        remember(created.file, created.uri, created.documentId, false);
        return created;
    }

    synchronized Entry createDirectory(File parent, String name) throws IOException {
        validateName(name);
        Entry created = access.create(requireEntry(parent), name,
                DocumentsContract.Document.MIME_TYPE_DIR, true);
        remember(created.file, created.uri, created.documentId, true);
        return created;
    }

    private void requireNoPendingRecovery(EditorRecoveryStore.Target target) throws IOException {
        if (target != null && (recovery.hasRecord(EditorRecoveryStore.SAVE, target)
                || recovery.hasRecord(EditorRecoveryStore.DRAFT, target)))
            throw new IOException("Pending editor recovery");
    }

    synchronized void verifyMoveDestination(File parent, String name) throws IOException {
        if (isLocal()) {
            if (((LocalProjectFileAccess) access).lookupChild(requireEntry(parent), name) != null)
                throw new IOException("Destination already contains item");
            return;
        }
        for (Entry entry : list(parent))
            if (entry.name.equals(name)) throw new IOException("Destination already contains item");
    }

    synchronized boolean delete(File file) {
        return delete(file, null);
    }

    synchronized boolean delete(File file, Runnable onMetadataCleanupFailed) {
        return deleteDocument(file);
    }

    private boolean deleteDocument(File file) {
        try {
            Entry document = requireEntry(file);
            boolean ok = access.delete(document);
            if (ok) {
                forgetRecursive(file);
            }
            return ok;
        } catch (Exception e) {
            android.util.Log.w("CodeLove", "Falha ao apagar documento: " + file, e);
            return false;
        }
    }

    synchronized File rename(File target, String newName) throws IOException {
        validateName(newName);
        return renameDocument(target, newName);
    }

    private File renameDocument(File target, String newName) throws IOException {
        validateName(newName);
        Entry renamed = access.rename(requireEntry(target), newName);
        forgetRecursive(target);
        remember(renamed.file, renamed.uri, renamed.documentId, renamed.directory);
        return renamed.file;
    }

    synchronized File move(File target, File destination) throws IOException {
        return moveDocument(target, destination);
    }

    private File moveDocument(File target, File destination) throws IOException {
        Entry moved = access.move(requireEntry(target), requireEntry(target.getParentFile()),
                requireEntry(destination));
        forgetRecursive(target);
        remember(moved.file, moved.uri, moved.documentId, moved.directory);
        return moved.file;
    }

    /**
     * Cria uma copia temporaria SOMENTE para o runtime do LOVE.
     * A copia nao e usada pelo editor nem e fonte de dados do projeto.
     */
    synchronized File createRuntimeSnapshot(File destinationRoot) throws IOException {
        if (!destinationRoot.isDirectory() && !destinationRoot.mkdirs()) {
            throw new IOException("Nao consegui preparar a pasta temporaria de execucao.");
        }
        try {
            requireNoPendingProjectSaves();
            int[] count = new int[]{0};
            copyTree(projectRoot, destinationRoot, 0, count);
            requireNoPendingProjectSaves();
            if (!new File(destinationRoot, "main.lua").isFile()) {
                throw new IOException("O projeto nao contem main.lua na raiz.");
            }
            return destinationRoot;
        } catch (IOException | IllegalArgumentException | SecurityException | IllegalStateException e) {
            deleteLocal(destinationRoot);
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException("Cannot access project during runtime preparation", e);
        }
    }

    private void copyTree(File source, File destination, int depth, int[] count) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("Projeto profundo demais.");
        List<Entry> children = list(source);
        java.util.Set<String> names = new java.util.HashSet<>();
        for (Entry entry : children) {
            if (ExportArtifactPolicy.editorMetadata(entry.name, entry.directory, depth)) continue;
            validateName(entry.name);
            if (!names.add(entry.name)) throw new IOException("Duplicate runtime path");
            if (++count[0] > MAX_ENTRIES) throw new IOException("Projeto grande demais.");
            File out = new File(destination, entry.name);
            if (entry.directory) {
                if (out.exists() && !out.isDirectory()) deleteLocal(out);
                if (!out.isDirectory() && !out.mkdirs()) throw new IOException("Nao consegui criar " + out);
                copyTree(entry.file, out, depth + 1, count);
            } else {
                inspectInterruptedWrite(entry.file);
                // Re-read every asset: matching identity, size and timestamps do not prove
                // that its bytes are unchanged.
                if (out.isDirectory()) deleteLocal(out);
                try (InputStream in = openInputStream(entry)) {
                    if (in == null) throw new IOException("Nao consegui ler " + entry.name);
                    try (OutputStream outStream = new FileOutputStream(out)) {
                        byte[] buffer = new byte[8192];
                        int n;
                        while ((n = in.read(buffer)) >= 0) {
                            if (n > 0) outStream.write(buffer, 0, n);
                        }
                        outStream.flush();
                    }
                }
            }
        }
        File[] existing = destination.listFiles();
        if (existing == null) throw new IOException("Nao consegui listar copia temporaria.");
        for (File child : existing) if (!names.contains(child.getName())) {
            deleteLocal(child);
            if (child.exists()) throw new IOException("Nao consegui remover copia antiga.");
        }
    }

    synchronized void deleteLocalSnapshot(File directory) {
        deleteLocal(directory);
    }

    synchronized Uri uriForExternalView(File file) throws IOException {
        return access.externalUri(requireEntry(file));
    }

    /** Read the exact entry listed by the workspace (also used by export). */
    synchronized InputStream openInputStream(Entry entry) throws IOException {
        return access.openRead(entry);
    }

    private Entry requireEntry(File file) throws IOException {
        if (file == null || !contains(file)) throw new IOException("Documento invalido.");
        String path = file.getAbsolutePath();
        Uri uri = uriByPath.get(path);
        String id = idByPath.get(path);
        Boolean directory = dirByPath.get(path);
        if (uri == null || id == null || directory == null)
            throw new IOException("Documento nao esta mais disponivel.");
        return new Entry(file, uri, id, directory, file.getName(),
                directory ? DocumentsContract.Document.MIME_TYPE_DIR : mimeFor(file.getName()));
    }

    synchronized private String requireDocumentId(File file) throws IOException {
        String id = idByPath.get(file.getAbsolutePath());
        if (id == null) throw new IOException("Documento nao esta mais disponivel.");
        return id;
    }

    synchronized private void remember(File file, Uri uri, String id, boolean directory) {
        uriByPath.put(file.getAbsolutePath(), uri);
        idByPath.put(file.getAbsolutePath(), id);
        dirByPath.put(file.getAbsolutePath(), directory);
    }

    synchronized private void reconcileChildren(File directory, List<Entry> current) {
        String parentPath = directory.getAbsolutePath();
        Map<String, Entry> currentByPath = new HashMap<String, Entry>();
        for (Entry entry : current) {
            currentByPath.put(entry.file.getAbsolutePath(), entry);
        }

        ArrayList<String> knownPaths = new ArrayList<String>(uriByPath.keySet());
        for (String path : knownPaths) {
            File known = new File(path);
            if (!parentPath.equals(known.getParent())) continue;

            Entry entry = currentByPath.get(path);
            String previousId = idByPath.get(path);
            Boolean previousDirectory = dirByPath.get(path);
            if (entry == null || !entry.documentId.equals(previousId)
                || previousDirectory == null || previousDirectory != entry.directory) {
                forgetRecursive(known);
            }
        }

        for (Entry entry : current) {
            remember(entry.file, entry.uri, entry.documentId, entry.directory);
        }
    }

    synchronized private void forgetRecursive(File file) {
        String path = file.getAbsolutePath();
        if (Boolean.FALSE.equals(dirByPath.get(path))) {
            uriByPath.remove(path);
            idByPath.remove(path);
            dirByPath.remove(path);
            return;
        }
        ArrayList<String> paths = new ArrayList<String>(uriByPath.keySet());
        for (String item : paths) {
            if (item.equals(path) || item.startsWith(path + File.separator)) {
                uriByPath.remove(item);
                idByPath.remove(item);
                dirByPath.remove(item);
            }
        }
    }

    static void validateName(String name) throws IOException {
        if (name == null || name.trim().isEmpty()
            || name.equals(".") || name.equals("..")
            || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
            throw new IOException("Nome invalido.");
        }
    }

    static String mimeFor(String name) {
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        // text/plain faz alguns DocumentsProviders acrescentarem .txt ao nome.
        // Lua e texto para o editor, mas usa um MIME proprio para preservar .lua.
        if (lower.endsWith(".lua")) return "application/x-lua";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".txt")) return "text/plain";
        return "application/octet-stream";
    }

    private static byte[] readAll(InputStream in, long maxBytes) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        long total = 0;
        int n;
        while ((n = in.read(buffer)) >= 0) {
            if (n == 0) continue;
            total += n;
            if (total > maxBytes) throw new IOException("Arquivo grande demais.");
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    private static void deleteLocal(File file) {
        if (!file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteLocal(child);
        file.delete();
    }

    private static String sha1(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (byte b : digest) out.append(String.format("%02x", b));
            return out.toString();
        } catch (Exception e) {
            return Integer.toHexString(value.hashCode());
        }
    }
}
