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
 * Project filesystem, recovery journals, Node companions and runtime snapshots.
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

    /** Project root this storage owns; node-entry dialogs create starter files here. */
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

    private List<EditorRecoveryStore.Target> pendingNodeTargets() throws IOException {
        return recovery.pendingNodeTargets(recoveryProject(), isLocal());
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
        for (EditorRecoveryStore.Target target : pendingNodeTargets()) {
            EditorRecoveryStore.Record pair = recovery.load(EditorRecoveryStore.NODE_SAVE, target);
            if (pair != null) throw new InterruptedSaveException(pair, null);
        }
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

    synchronized boolean hasPendingNodeSave(File source) throws IOException {
        return recovery.hasRecord(EditorRecoveryStore.NODE_SAVE, recoveryTarget(source))
                || hasPendingNodeSaveInside(source);
    }

    /** A recorded source or companion path remains protected even if its ID changed. */
    private boolean hasPendingNodeSaveInside(File file) throws IOException {
        if (!contains(file)) return false;
        for (EditorRecoveryStore.Target target : pendingNodeTargets()) {
            EditorRecoveryStore.Record pair = recovery.load(EditorRecoveryStore.NODE_SAVE, target);
            if (pair == null) continue;
            if (containsPath(file, new File(projectRoot, pair.target.path))
                    || containsPath(file, new File(projectRoot, pair.companion.path))) return true;
        }
        return false;
    }

    private static boolean containsPath(File ancestor, File child) {
        return child.equals(ancestor)
                || child.getAbsolutePath().startsWith(ancestor.getAbsolutePath() + File.separator);
    }

    /** Publish both document identities and both versions before either write. */
    synchronized void prepareNodeSave(File source, EditorRecoveryStore.Target target, File sidecar,
            String current, String previousMetadata, String nextSource, String nextMetadata) throws IOException {
        EditorRecoveryStore.Target companion = recoveryTarget(sidecar);
        if (!source.equals(resolveRecoveryTarget(target)) || !sidecar.equals(resolveRecoveryTarget(companion))
                || !current.equals(readText(source, MAX_EDITOR_TEXT_BYTES))
                || !previousMetadata.equals(readText(sidecar, MAX_EDITOR_TEXT_BYTES)))
            throw new IOException("Node save pair changed");
        byte[] before = EditorTextCodec.encode(current), after = EditorTextCodec.encode(nextSource);
        byte[] oldGraph = EditorTextCodec.encode(previousMetadata), newGraph = EditorTextCodec.encode(nextMetadata);
        EditorRecoveryStore.Record pending = recovery.load(EditorRecoveryStore.NODE_SAVE, target);
        if (pending != null) {
            // A retry must complete the same transaction. Never replace its original recovery data.
            if (!companion.sameDocument(pending.companion) || !pending.matchesSavedContents(before)
                    || !pending.matchesCompanionContents(oldGraph) || !Arrays.equals(after, pending.after)
                    || !Arrays.equals(newGraph, pending.companionAfter))
                throw new IOException("Resolve the pending diagram save first");
            return;
        }
        if (hasPendingNodeSaveInside(source) || hasPendingNodeSaveInside(sidecar)
                || NodeGraphStore.obsoleteForSource(previousMetadata, current)
                || NodeGraphStore.obsoleteForSource(nextMetadata, nextSource))
            throw new IOException("Invalid Node save pair");
        recovery.write(EditorRecoveryStore.NODE_SAVE, new EditorRecoveryStore.Record(target, before, after,
                companion, oldGraph, newGraph));
    }

    /** Only remove the pair journal after both actual documents match the chosen state. */
    synchronized void finishNodeSave(EditorRecoveryStore.Target target, boolean intended) throws IOException {
        EditorRecoveryStore.Record pair = recovery.load(EditorRecoveryStore.NODE_SAVE, target);
        if (pair == null) throw new IOException("Missing Node save journal");
        File source = resolveRecoveryTarget(pair.target);
        File sidecar = resolveRecoveryTarget(pair.companion);
        String current = readText(source, MAX_EDITOR_TEXT_BYTES);
        String graph = readText(sidecar, MAX_EDITOR_TEXT_BYTES);
        if (current == null || graph == null
                || !Arrays.equals(EditorTextCodec.encode(current), intended ? pair.after : pair.before)
                || !Arrays.equals(EditorTextCodec.encode(graph), intended ? pair.companionAfter : pair.companionBefore))
            throw new IOException("Node save pair is not fully persisted");
        clearPairDraft(pair.target, pair.before, pair.after);
        clearPairDraft(pair.companion, pair.companionBefore, pair.companionAfter);
        recovery.delete(EditorRecoveryStore.NODE_SAVE, target);
    }

    private void clearPairDraft(EditorRecoveryStore.Target target, byte[] before, byte[] after) throws IOException {
        EditorRecoveryStore.Record draft = recovery.load(EditorRecoveryStore.DRAFT, target);
        if (draft != null && ((Arrays.equals(draft.before, before) && Arrays.equals(draft.after, after))
                || (Arrays.equals(draft.before, after) && Arrays.equals(draft.after, before))))
            recovery.clearDraft(target);
    }

    /** A retry can complete only the exact pair already confirmed by the user. */
    synchronized boolean completePendingNodeSave(EditorRecoveryStore.Target target,
            String source, String metadata) throws IOException {
        EditorRecoveryStore.Record pair = recovery.load(EditorRecoveryStore.NODE_SAVE, target);
        if (pair == null) return false;
        if (!pair.matchesIntendedPair(EditorTextCodec.encode(source), EditorTextCodec.encode(metadata)))
            throw new IOException("Resolve the pending diagram save before changing its contents");
        resolveNodeSave(target, true);
        return true;
    }

    /** Explicit recovery only; refuse any content outside the two recorded versions. */
    synchronized void resolveNodeSave(EditorRecoveryStore.Target target, boolean intended) throws IOException {
        EditorRecoveryStore.Record pair = recovery.load(EditorRecoveryStore.NODE_SAVE, target);
        if (pair == null) throw new IOException("Missing Node save journal");
        File source = resolveRecoveryTarget(pair.target);
        File sidecar = resolveRecoveryTarget(pair.companion);
        if (!sidecar.equals(nodeMetadata(source, false, false)))
            throw new IOException("Diagram path changed");
        String current = readText(source, MAX_EDITOR_TEXT_BYTES);
        String graph = readText(sidecar, MAX_EDITOR_TEXT_BYTES);
        if (current == null || graph == null || !pair.matchesSavedContents(EditorTextCodec.encode(current))
                || !pair.matchesCompanionContents(EditorTextCodec.encode(graph)))
            throw new IOException("Diagram recovery found unrelated contents");
        String desiredSource = EditorTextCodec.decode(intended ? pair.after : pair.before,
                (intended ? pair.after : pair.before).length);
        String desiredGraph = EditorTextCodec.decode(intended ? pair.companionAfter : pair.companionBefore,
                (intended ? pair.companionAfter : pair.companionBefore).length);
        if (!graph.equals(desiredGraph) && !writeTextChecked(sidecar, pair.companion, graph, desiredGraph))
            throw new IOException("Cannot recover diagram");
        if (!source.equals(resolveRecoveryTarget(pair.target))
                || !sidecar.equals(resolveRecoveryTarget(pair.companion))
                || !desiredGraph.equals(readText(sidecar, MAX_EDITOR_TEXT_BYTES))
                || (!current.equals(desiredSource) && !writeTextChecked(source, pair.target, current, desiredSource)))
            throw new IOException("Cannot recover Lua source");
        finishNodeSave(target, intended);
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

    /** A new visual Lua starts with a valid empty companion, never an existing source. */
    synchronized Entry createNodeFile(File parent, String name) throws IOException {
        validateName(name);
        File source = new File(parent, name);
        if (!isLua(source)) throw new IOException("Node source must be Lua");
        for (Entry entry : list(parent))
            if (name.equals(entry.name)) throw new IOException("Source already exists");
        if (nodeMetadata(source, false, false) != null)
            throw new IOException("Existing companion at new source path");
        Entry created = createFile(parent, name);
        boolean verified = false;
        for (Entry entry : list(parent))
            if (name.equals(entry.name) && !entry.directory
                    && created.documentId.equals(entry.documentId)) verified = true;
        if (!verified) throw new IOException("Provider changed source name");
        EditorRecoveryStore.Target target = recoveryTarget(source);
        if (!"".equals(readText(source, MAX_EDITOR_TEXT_BYTES)))
            throw new IOException("New Lua is not empty");
        try {
            if (nodeMetadata(source, false, false) != null)
                throw new IOException("Companion appeared during source creation");
            File metadata = nodeMetadata(source, false, true);
            if (metadata == null || !"".equals(readText(metadata, MAX_EDITOR_TEXT_BYTES))
                    || !source.equals(resolveRecoveryTarget(target))
                    || !"".equals(readText(source, MAX_EDITOR_TEXT_BYTES))
                    || !writeText(metadata, NodeGraphStore.encode(new NodeGraph())))
                throw new IOException("Cannot initialize diagram");
            return created;
        } catch (IOException | RuntimeException error) {
            // Leave the actual Lua intact; clear only a verified empty companion.
            // A pending interrupted save stays recoverable by the existing journal.
            try { reconcileNodeMetadata(source, target, readText(source, MAX_EDITOR_TEXT_BYTES)); }
            catch (IOException | RuntimeException cleanup) { error.addSuppressed(cleanup); }
            throw error;
        }
    }

    synchronized Entry createDirectory(File parent, String name) throws IOException {
        validateName(name);
        Entry created = access.create(requireEntry(parent), name,
                DocumentsContract.Document.MIME_TYPE_DIR, true);
        remember(created.file, created.uri, created.documentId, true);
        return created;
    }

    /** Resolve a project-relative companion, never an app-private copy of it. */
    synchronized File nodeMetadata(File source, boolean directory, boolean create) throws IOException {
        if (!contains(source) || source.equals(projectRoot)) return null;
        String path = source.getAbsolutePath().substring(projectRoot.getAbsolutePath().length() + 1);
        String[] parts = path.split("/", -1);
        if (parts.length == 0 || NodeGraphStore.DIRECTORY.equals(parts[0])) return null;
        File folder = nodeChild(projectRoot, NodeGraphStore.DIRECTORY, true, create);
        if (folder == null) return null;
        for (int i = 0; i < parts.length; i++) {
            validateName(parts[i]);
            boolean last = i == parts.length - 1;
            String name = last && !directory ? parts[i] + ".node" : parts[i];
            folder = nodeChild(folder, name, !last || directory, create);
            if (folder == null) return null;
        }
        return folder;
    }

    /** Read metadata without creating any project files. */
    synchronized String readNodeMetadata(File source) throws IOException {
        File metadata = nodeMetadata(source, false, false);
        if (metadata == null) return null;
        String raw = readText(metadata, MAX_EDITOR_TEXT_BYTES);
        if (raw == null) throw new IOException("Unreadable diagram");
        return raw.isEmpty() ? null : raw;
    }


    private boolean isLua(File source) {
        return contains(source) && !source.equals(projectRoot)
                && source.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".lua");
    }

    private void requireNoPendingRecovery(EditorRecoveryStore.Target target) throws IOException {
        if (target != null && (recovery.hasRecord(EditorRecoveryStore.SAVE, target)
                || recovery.hasRecord(EditorRecoveryStore.DRAFT, target)
                || recovery.hasRecord(EditorRecoveryStore.NODE_SAVE, target)))
            throw new IOException("Pending editor recovery");
    }

    /** Delete the verified companion only; never delete the Lua. */
    private void deleteObsoleteMetadata(File metadata, String expected) throws IOException {
        EditorRecoveryStore.Target target = recoveryTarget(metadata);
        if (hasPendingNodeSaveInside(metadata)) throw new IOException("Pending diagram recovery");
        requireNoPendingRecovery(target);
        if (!metadata.equals(resolveRecoveryTarget(target))
                || !expected.equals(readText(metadata, MAX_EDITOR_TEXT_BYTES)))
            throw new IOException("Diagram changed during reconciliation");
        requireNoPendingRecovery(target);
        if (!deleteDocument(metadata)) throw new IOException("Cannot remove obsolete diagram");
        pruneNodeDirectories(metadata.getParentFile());
    }

    private void pruneNodeDirectories(File folder) throws IOException {
        File metadataRoot = new File(projectRoot, NodeGraphStore.DIRECTORY);
        while (folder != null && (folder.equals(metadataRoot)
                || folder.getAbsolutePath().startsWith(metadataRoot.getAbsolutePath() + File.separator))) {
            if (!list(folder).isEmpty()) return;
            if (!deleteDocument(folder)) throw new IOException("Cannot remove empty Node metadata folder");
            if (folder.equals(metadataRoot)) return;
            folder = folder.getParentFile();
        }
    }

    /** Reconcile an unedited Lua/diagram pair using actual project files. */
    synchronized String reconcileNodeMetadata(File source, EditorRecoveryStore.Target target,
            String current) throws IOException {
        if (!isLua(source) || current == null || target == null) return readNodeMetadata(source);
        if (hasPendingNodeSave(source))
            throw new IOException("Pending diagram save recovery");
        File metadata = nodeMetadata(source, false, false);
        if (metadata == null) return null;
        String raw = readText(metadata, MAX_EDITOR_TEXT_BYTES);
        if (raw == null) throw new IOException("Unreadable diagram");
        if (!raw.isEmpty() && !NodeGraphStore.obsoleteForSource(raw, current)) return raw;
        if (!source.equals(resolveRecoveryTarget(target))
                || !current.equals(readText(source, MAX_EDITOR_TEXT_BYTES)))
            throw new IOException("Lua changed during diagram reconciliation");
        requireNoPendingRecovery(target);
        deleteObsoleteMetadata(metadata, raw);
        return null;
    }

    /**
     * v1.11.0 "Unlock as Lua": the user keeps the current Lua text and drops its
     * diagram, so the file becomes an ordinary, hand-editable script.
     */
    synchronized void detachNodeMetadata(File source) throws IOException {
        if (!isLua(source)) return;
        File metadata = nodeMetadata(source, false, false);
        if (metadata == null) return;
        String raw = readText(metadata, MAX_EDITOR_TEXT_BYTES);
        if (raw == null) throw new IOException("Unreadable diagram");
        deleteObsoleteMetadata(metadata, raw);
    }

    /** A missing path must be confirmed by the provider, not inferred from a read error. */
    synchronized void removeMissingNodeMetadata(File source, EditorRecoveryStore.Target target)
            throws IOException {
        // A missing local path may be an external move, including outside this project.
        // Only an explicit explorer deletion is allowed to remove its companion.
        if (isLocal() || !isLua(source)) return;
        File resolved = resolveOpenDocument(source);
        if (resolved != null && isFile(resolved)) return;
        // A missing or renamed ancestor is ambiguous: preserve its companions.
        // The explicit in-app delete path already handles confirmed folder deletion.
        File parent = source.getParentFile();
        if (!parent.equals(projectRoot) && !parent.equals(resolveOpenDocument(parent))) return;
        requireNoPendingRecovery(target);
        File metadata = nodeMetadata(source, false, false);
        if (metadata == null) return;
        String raw = readText(metadata, MAX_EDITOR_TEXT_BYTES);
        if (raw == null) throw new IOException("Unreadable diagram");
        deleteObsoleteMetadata(metadata, raw);
    }

    /** Follow renames/moves recognized by the ordinary editor's document identity. */
    synchronized void reconcileMovedNodeMetadata(File oldSource, File source,
            EditorRecoveryStore.Target oldTarget, EditorRecoveryStore.Target target, String current)
            throws IOException {
        if (!isLua(oldSource) || oldSource.equals(source) || oldTarget == null
                || !oldTarget.sameDocument(target) || current == null) return;
        File metadata = nodeMetadata(oldSource, false, false);
        if (metadata == null) return;
        requireNoPendingRecovery(oldTarget);
        requireNoPendingRecovery(recoveryTarget(metadata));
        String raw = readText(metadata, MAX_EDITOR_TEXT_BYTES);
        if (raw == null || !source.equals(resolveRecoveryTarget(target))
                || !current.equals(readText(source, MAX_EDITOR_TEXT_BYTES)))
            throw new IOException("Source or diagram unavailable during rename");
        if (!isLua(source) || raw.isEmpty() || NodeGraphStore.obsoleteForSource(raw, current)) {
            // A reused local inode or a moved-and-edited source is not proof that the
            // previous companion can be deleted. Keep it at its original metadata path.
            if (!isLocal()) deleteObsoleteMetadata(metadata, raw);
            return;
        }
        // Do not overwrite a separately existing companion at the destination.
        String destination = reconcileNodeMetadata(source, target, current);
        if (destination != null) {
            if (raw.equals(destination)) deleteObsoleteMetadata(metadata, raw);
            else throw new IOException("Different matching diagram already exists at destination");
            return;
        }
        File parent = source.getParentFile().equals(projectRoot)
                ? nodeChild(projectRoot, NodeGraphStore.DIRECTORY, true, true)
                : nodeMetadata(source.getParentFile(), true, true);
        if (parent == null) throw new IOException("Cannot prepare diagram destination");
        File oldParent = metadata.getParentFile();
        File moved = oldParent.equals(parent) ? metadata : moveDocument(metadata, parent);
        String name = source.getName() + ".node";
        try {
            if (!name.equals(moved.getName())) renameDocument(moved, name);
        } catch (IOException | RuntimeException error) {
            if (!oldParent.equals(parent)) try { moveDocument(moved, oldParent); }
            catch (IOException | RuntimeException rollback) { error.addSuppressed(rollback); }
            throw error;
        }
        if (!oldParent.equals(parent)) pruneNodeDirectories(oldParent);
    }

    /** Read-only, per-directory indicator lookup. Never creates or decodes diagrams. */
    synchronized java.util.Set<String> nodeDiagramNames(File sourceDirectory) {
        java.util.Set<String> names = new java.util.HashSet<>();
        if (!contains(sourceDirectory)) return names;
        try {
            File folder = sourceDirectory.equals(projectRoot)
                    ? nodeChild(projectRoot, NodeGraphStore.DIRECTORY, true, false)
                    : nodeMetadata(sourceDirectory, true, false);
            if (folder == null) return names;
            for (Entry entry : list(folder)) {
                if (entry.directory || entry.size == 0 || !entry.name.endsWith(".node")) continue;
                String sourceName = entry.name.substring(0, entry.name.length() - ".node".length());
                if (sourceName.toLowerCase(java.util.Locale.ROOT).endsWith(".lua")) names.add(sourceName);
            }
        } catch (IOException | RuntimeException error) {
            android.util.Log.w("CodeLove", "Cannot inspect Node diagram indicators", error);
        }
        return names;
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

    private File nodeChild(File parent, String name, boolean directory, boolean create) throws IOException {
        if (isLocal() && !create) {
            Entry item = ((LocalProjectFileAccess) access).lookupChild(requireEntry(parent), name);
            if (item == null) return null;
            if (item.directory != directory) throw new IOException("Conflicting Node metadata: " + name);
            String cached = idByPath.get(item.file.getAbsolutePath());
            if (cached != null && !item.documentId.equals(cached)) forgetRecursive(item.file);
            remember(item.file, item.uri, item.documentId, directory);
            return item.file;
        }
        Entry found = null;
        for (Entry entry : list(parent)) {
            if (!name.equals(entry.name)) continue;
            if (found != null || entry.directory != directory) throw new IOException("Conflicting Node metadata: " + name);
            found = entry;
        }
        if (found != null) return found.file;
        if (!create) return null;
        Entry made = directory ? createDirectory(parent, name) : createFile(parent, name);
        for (Entry entry : list(parent))
            if (name.equals(entry.name) && entry.directory == directory && made.documentId.equals(entry.documentId))
                return entry.file;
        throw new IOException("Provider changed Node metadata name");
    }

    synchronized boolean delete(File file) {
        return delete(file, null);
    }

    synchronized boolean delete(File file, Runnable onMetadataCleanupFailed) {
        File metadata = null;
        try {
            if (hasPendingNodeSaveInside(file)) throw new IOException("Pending diagram recovery");
            metadata = nodeMetadata(file, isDirectory(file), false);
        } catch (IOException | RuntimeException error) {
            android.util.Log.w("CodeLove", "Cannot inspect Node metadata before delete", error);
            return false;
        }
        if (!deleteDocument(file)) return false;
        if (metadata != null) {
            try {
                if (!deleteDocument(metadata)) throw new IOException("Cannot remove associated diagram");
                pruneNodeDirectories(metadata.getParentFile());
            } catch (IOException | RuntimeException error) {
                android.util.Log.w("CodeLove", "Source deleted; metadata cleanup failed", error);
                if (onMetadataCleanupFailed != null) onMetadataCleanupFailed.run();
            }
        }
        return true;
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
        if (hasPendingNodeSaveInside(target)) throw new IOException("Pending diagram recovery");
        boolean directory = isDirectory(target);
        File metadata = nodeMetadata(target, directory, false);
        if (metadata == null) return renameDocument(target, newName);
        File destination = new File(target.getParentFile(), newName);
        if (nodeMetadata(destination, directory, false) != null)
            throw new IOException("Destination already has Node metadata");
        String oldName = metadata.getName();
        File renamed = renameDocument(metadata, directory ? newName : newName + ".node");
        try {
            return renameDocument(target, newName);
        } catch (IOException | RuntimeException error) {
            try { renameDocument(renamed, oldName); }
            catch (IOException | RuntimeException rollback) {
                error.addSuppressed(rollback);
                android.util.Log.e("CodeLove", "Could not restore renamed Node metadata", rollback);
            }
            throw error;
        }
    }

    private File renameDocument(File target, String newName) throws IOException {
        validateName(newName);
        Entry renamed = access.rename(requireEntry(target), newName);
        forgetRecursive(target);
        remember(renamed.file, renamed.uri, renamed.documentId, renamed.directory);
        return renamed.file;
    }

    synchronized File move(File target, File destination) throws IOException {
        if (hasPendingNodeSaveInside(target)) throw new IOException("Pending diagram recovery");
        boolean directory = isDirectory(target);
        File metadata = nodeMetadata(target, directory, false);
        if (metadata == null) return moveDocument(target, destination);
        File targetAtDestination = new File(destination, target.getName());
        if (nodeMetadata(targetAtDestination, directory, false) != null)
            throw new IOException("Destination already has Node metadata");
        File metadataParent = destination.equals(projectRoot)
                ? nodeChild(projectRoot, NodeGraphStore.DIRECTORY, true, true)
                : nodeMetadata(destination, true, true);
        if (metadataParent == null) throw new IOException("Cannot prepare diagram destination");
        File oldParent = metadata.getParentFile();
        File moved = moveDocument(metadata, metadataParent);
        try {
            return moveDocument(target, destination);
        } catch (IOException | RuntimeException error) {
            try { moveDocument(moved, oldParent); }
            catch (IOException | RuntimeException rollback) {
                error.addSuppressed(rollback);
                android.util.Log.e("CodeLove", "Could not restore moved Node metadata", rollback);
            }
            throw error;
        }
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
        return createRuntimeSnapshot(destinationRoot, null, null, null);
    }

    static final class NodePreviewConflictException extends IOException {
        NodePreviewConflictException() { super("Node preview source or diagram changed"); }
    }

    /** Optional Node preview replaces only the copied root main.lua, never the original file. */
    synchronized File createRuntimeSnapshot(File destinationRoot,
            EditorRecoveryStore.Target previewTarget, String previewLua,
            NodeGraph.SourceBinding previewBinding) throws IOException {
        if ((previewTarget == null) != (previewLua == null)
                || (previewTarget == null) != (previewBinding == null)
                || (previewTarget != null && (!recoveryProject().equals(previewTarget.project)
                        || !"main.lua".equals(previewTarget.path)))) {
            throw new IOException("Invalid Node preview target");
        }
        byte[] generated = previewLua == null ? null : EditorTextCodec.encode(previewLua);
        if (!destinationRoot.isDirectory() && !destinationRoot.mkdirs()) {
            throw new IOException("Nao consegui preparar a pasta temporaria de execucao.");
        }
        try {
            requireNoPendingProjectSaves();
            int[] count = new int[]{0};
            copyTree(projectRoot, destinationRoot, 0, count, previewTarget, generated, previewBinding);
            requireNoPendingProjectSaves();
            if (!new File(destinationRoot, "main.lua").isFile()) {
                if (previewTarget != null) throw new NodePreviewConflictException();
                throw new IOException("O projeto nao contem main.lua na raiz.");
            }
            return destinationRoot;
        } catch (IOException | IllegalArgumentException | SecurityException | IllegalStateException e) {
            deleteLocal(destinationRoot);
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException("Cannot access project during runtime preparation", e);
        }
    }

    private void copyTree(File source, File destination, int depth, int[] count,
            EditorRecoveryStore.Target previewTarget, byte[] generated,
            NodeGraph.SourceBinding previewBinding) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("Projeto profundo demais.");
        List<Entry> children = list(source);
        java.util.Set<String> names = new java.util.HashSet<>();
        for (Entry entry : children) {
            if (ExportArtifactPolicy.editorMetadata(entry.name, entry.directory, depth)) continue;
            validateName(entry.name);
            if (!names.add(entry.name)) throw new IOException("Duplicate runtime path");
            if (++count[0] > MAX_ENTRIES) throw new IOException("Projeto grande demais.");
            File out = new File(destination, entry.name);
            boolean previewMain = previewTarget != null && depth == 0 && "main.lua".equals(entry.name);
            if (previewMain && (entry.directory || !previewTarget.document.equals(entry.documentId))) {
                throw new NodePreviewConflictException();
            }
            if (entry.directory) {
                if (out.exists() && !out.isDirectory()) deleteLocal(out);
                if (!out.isDirectory() && !out.mkdirs()) throw new IOException("Nao consegui criar " + out);
                copyTree(entry.file, out, depth + 1, count, previewTarget, generated, previewBinding);
            } else {
                inspectInterruptedWrite(entry.file);
                if (previewMain) {
                    // Recheck actual project content after the UI check, before writing generated bytes.
                    if (!previewBinding.matchesSource(readText(entry.file, MAX_EDITOR_TEXT_BYTES))
                            || !previewBinding.matchesMetadata(readNodeMetadata(entry.file)))
                        throw new NodePreviewConflictException();
                    if (out.isDirectory()) deleteLocal(out);
                    try (OutputStream output = new FileOutputStream(out)) {
                        output.write(generated);
                    }
                    continue;
                }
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
