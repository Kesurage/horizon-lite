// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.*;

/** Private per-document recovery records, independent of the original files. */
final class EditorRecoveryStore {
    static final String DIRECTORY = "codelove-editor-recovery";
    static final int DRAFT = 1;
    static final int SAVE = 2;
    static final int NODE_SAVE = 3;
    static final int MAX_BYTES = 512 * 1024;
    private static final int MAGIC = 0x434C5231; // CLR1
    // Queued work holds a key, not a copy of every obsolete text revision.
    private static final ConcurrentHashMap<String, DraftTask> PENDING = new ConcurrentHashMap<>();

    private static final class DraftTask {
        final EditorRecoveryStore store;
        final Target target;
        final String original, text;
        final Runnable onFailure;

        DraftTask(EditorRecoveryStore store, Target target, String original,
                  String text, Runnable onFailure) {
            this.store = store;
            this.target = target;
            this.original = original;
            this.text = text;
            this.onFailure = onFailure;
        }
    }
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "CodeLove-DraftRecovery");
        thread.setDaemon(true);
        return thread;
    });

    static final class Target {
        final String project, document, path;
        Target(String project, String document, String path) {
            this.project = project;
            this.document = document;
            this.path = path;
        }
        boolean sameDocument(Target other) {
            return other != null && project.equals(other.project) && document.equals(other.document);
        }
    }

    static final class Record {
        final Target target;
        final byte[] before, after;
        final Target companion;
        final byte[] companionBefore, companionAfter;
        Record(Target target, byte[] before, byte[] after) {
            this(target, before, after, null, null, null);
        }
        Record(Target target, byte[] before, byte[] after, Target companion,
               byte[] companionBefore, byte[] companionAfter) {
            this.target = target;
            this.before = before;
            this.after = after;
            this.companion = companion;
            this.companionBefore = companionBefore;
            this.companionAfter = companionAfter;
        }

        boolean matchesIntendedPair(byte[] source, byte[] metadata) {
            return companion != null && Arrays.equals(after, source) && Arrays.equals(companionAfter, metadata);
        }

        boolean matchesCompanionContents(byte[] observed) {
            return companion != null && (Arrays.equals(companionBefore, observed)
                    || Arrays.equals(companionAfter, observed));
        }

        /** A completed or untouched save needs no manual repair. */
        boolean matchesSavedContents(byte[] observed) {
            return Arrays.equals(before, observed) || Arrays.equals(after, observed);
        }
    }

    private final File directory;
    EditorRecoveryStore(File directory) { this.directory = directory; }

    private File file(int kind, Target target) {
        if (kind != DRAFT && kind != SAVE && kind != NODE_SAVE) throw new IllegalArgumentException("Unknown recovery type");
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(
                    (target.project + "\u0000" + target.document).getBytes(StandardCharsets.UTF_8));
            StringBuilder name = new StringBuilder(kind == DRAFT ? "draft-" : kind == SAVE ? "save-" : "node-save-");
            for (byte b : hash) {
                name.append(Character.forDigit((b >>> 4) & 15, 16));
                name.append(Character.forDigit(b & 15, 16));
            }
            return new File(directory, name.append(".bin").toString());
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    Record load(int kind, Target target) throws IOException {
        synchronized (EditorRecoveryStore.class) {
            File source = file(kind, target);
            if (!source.exists()) return null;
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(source)))) {
                Target stored = header(in, kind);
                if (!target.sameDocument(stored)) throw new IOException("Recovery identity mismatch");
                byte[] before = readBytes(in), after = readBytes(in);
                Record record;
                if (kind == NODE_SAVE) {
                    Target companion = new Target(in.readUTF(), in.readUTF(), in.readUTF());
                    if (!stored.project.equals(companion.project) || stored.sameDocument(companion))
                        throw new IOException("Invalid companion identity");
                    record = new Record(stored, before, after, companion, readBytes(in), readBytes(in));
                } else record = new Record(stored, before, after);
                if (in.read() != -1) throw new IOException("Trailing recovery data");
                return record;
            }
        }
    }

    void write(int kind, Record record) throws IOException {
        synchronized (EditorRecoveryStore.class) {
            if (record.before.length > MAX_BYTES || record.after.length > MAX_BYTES)
                throw new IOException("Recovery text exceeds editor limit");
            if (kind == NODE_SAVE && (record.companion == null || record.companionBefore == null
                    || record.companionAfter == null || !record.target.project.equals(record.companion.project)
                    || record.target.sameDocument(record.companion)
                    || record.companionBefore.length > MAX_BYTES || record.companionAfter.length > MAX_BYTES))
                throw new IOException("Invalid paired recovery record");
            if (kind != NODE_SAVE && record.companion != null)
                throw new IOException("Unexpected paired recovery record");
            if (!directory.isDirectory() && !directory.mkdirs())
                throw new IOException("Cannot create private recovery directory");
            File destination = file(kind, record.target);
            File temporary = File.createTempFile("pending-", ".tmp", directory);
            try {
                try (FileOutputStream stream = new FileOutputStream(temporary);
                     DataOutputStream out = new DataOutputStream(new BufferedOutputStream(stream))) {
                    out.writeInt(MAGIC);
                    out.writeByte(kind);
                    out.writeUTF(record.target.project);
                    out.writeUTF(record.target.document);
                    out.writeUTF(record.target.path);
                    out.writeInt(record.before.length);
                    out.write(record.before);
                    out.writeInt(record.after.length);
                    out.write(record.after);
                    if (kind == NODE_SAVE) {
                        out.writeUTF(record.companion.project);
                        out.writeUTF(record.companion.document);
                        out.writeUTF(record.companion.path);
                        out.writeInt(record.companionBefore.length);
                        out.write(record.companionBefore);
                        out.writeInt(record.companionAfter.length);
                        out.write(record.companionAfter);
                    }
                    out.flush();
                    stream.getFD().sync();
                }
                // Android uses same-directory atomic rename; never truncate the previous record.
                if (!temporary.renameTo(destination)) throw new IOException("Cannot publish recovery record");
            } finally {
                if (temporary.exists()) temporary.delete();
            }
        }
    }

    void delete(int kind, Target target) throws IOException {
        synchronized (EditorRecoveryStore.class) {
            File source = file(kind, target);
            if (source.exists() && !source.delete()) throw new IOException("Cannot clear recovery record");
        }
    }

    void discardDetachedRecord(int kind, Record expected) throws IOException {
        if (kind == NODE_SAVE) {
            discardNodeSave(expected);
            return;
        }
        synchronized (EditorRecoveryStore.class) {
            Record current = load(kind, expected.target);
            if (current == null || !current.target.path.equals(expected.target.path)
                    || !Arrays.equals(current.before, expected.before)
                    || !Arrays.equals(current.after, expected.after))
                throw new IOException("Recovery record changed; review it again");
            if (kind == DRAFT) clearDraft(expected.target);
            else delete(kind, expected.target);
        }
    }

    /** Explicitly abandon only the reviewed pair and records for its exact transitions.
     * This method works entirely in private recovery storage, not on SAF files.
     */
    void discardNodeSave(Record expected) throws IOException {
        synchronized (EditorRecoveryStore.class) {
            Record pair = load(NODE_SAVE, expected.target);
            if (pair == null || expected.companion == null
                    || !pair.target.path.equals(expected.target.path)
                    || !pair.companion.sameDocument(expected.companion)
                    || !pair.companion.path.equals(expected.companion.path)
                    || !Arrays.equals(pair.before, expected.before)
                    || !Arrays.equals(pair.after, expected.after)
                    || !Arrays.equals(pair.companionBefore, expected.companionBefore)
                    || !Arrays.equals(pair.companionAfter, expected.companionAfter))
                throw new IOException("Paired recovery changed; review it again");

            discardPairTransitions(pair.target, pair.before, pair.after);
            discardPairTransitions(pair.companion, pair.companionBefore, pair.companionAfter);
            // Keep the durable pair until all associated cleanup has succeeded.
            delete(NODE_SAVE, pair.target);
        }
    }

    private void discardPairTransitions(Target target, byte[] before, byte[] after) throws IOException {
        for (int kind : new int[]{SAVE, DRAFT}) {
            Record record = load(kind, target);
            if (record == null || !record.target.path.equals(target.path)) continue;
            if ((Arrays.equals(record.before, before) && Arrays.equals(record.after, after))
                    || (Arrays.equals(record.before, after) && Arrays.equals(record.after, before))) {
                if (kind == DRAFT) clearDraft(target);
                else delete(kind, target);
            }
        }
    }

    boolean hasRecord(int kind, Target target) {
        synchronized (EditorRecoveryStore.class) {
            return file(kind, target).isFile();
        }
    }

    List<Target> pendingTargets(String project) throws IOException {
        return pendingTargets(project, false);
    }

    List<Target> pendingNodeTargets(String project) throws IOException {
        return pendingNodeTargets(project, false);
    }

    List<Target> pendingTargets(String project, boolean includeLocalHistory) throws IOException {
        return pendingTargets(project, 0, includeLocalHistory);
    }

    List<Target> pendingNodeTargets(String project, boolean includeLocalHistory) throws IOException {
        return pendingTargets(project, NODE_SAVE, includeLocalHistory);
    }

    /** A local folder path groups earlier mount identities for review only.
     * Loading or applying a recovery record still requires its exact recorded identity.
     */
    private static boolean sameProjectScope(String selected, String recorded, boolean includeLocalHistory) {
        if (selected.equals(recorded)) return true;
        if (!includeLocalHistory || !selected.startsWith("local:") || !recorded.startsWith("local:"))
            return false;
        int a = selected.lastIndexOf('#'), b = recorded.lastIndexOf('#');
        return a > 0 && a == b && selected.regionMatches(0, recorded, 0, a + 1);
    }

    boolean isPendingNodeCompanion(Target target) throws IOException {
        synchronized (EditorRecoveryStore.class) {
            for (Target source : pendingNodeTargets(target.project)) {
                Record pair = load(NODE_SAVE, source);
                if (pair != null && (target.sameDocument(pair.companion)
                        || target.path.equals(pair.companion.path))) return true;
            }
            return false;
        }
    }

    private List<Target> pendingTargets(String project, int onlyKind, boolean includeLocalHistory) throws IOException {
        synchronized (EditorRecoveryStore.class) {
            LinkedHashMap<String, Target> result = new LinkedHashMap<>();
            File[] files = directory.listFiles();
            if (files == null) return new ArrayList<>();
            Arrays.sort(files);
            for (File source : files) {
                String name = source.getName();
                if (name.startsWith("pending-") && name.endsWith(".tmp")) {
                    // Remove only abandoned, old private staging files.
                    if (System.currentTimeMillis() - source.lastModified() > 24L * 60 * 60 * 1000)
                        source.delete();
                    continue;
                }
                int kind = name.startsWith("draft-") ? DRAFT : name.startsWith("save-") ? SAVE
                        : name.startsWith("node-save-") ? NODE_SAVE : 0;
                if (kind == 0 || !name.endsWith(".bin") || (onlyKind != 0 && kind != onlyKind)) continue;
                try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(source)))) {
                    Target target = header(in, kind);
                    if (sameProjectScope(project, target.project, includeLocalHistory) && file(kind, target).equals(source)) {
                        // A draft may have a newer path than the earlier save journal.
                        String identity = target.project + "\u0000" + target.document;
                        if (kind == DRAFT || !result.containsKey(identity))
                            result.put(identity, target);
                    }
                } catch (IOException invalid) {
                    // Keep an unreadable record for possible manual recovery.
                }
            }
            return new ArrayList<>(result.values());
        }
    }

    List<String> pendingPaths(String project) throws IOException {
        List<String> paths = new ArrayList<>();
        for (Target target : pendingTargets(project)) paths.add(target.path);
        return paths;
    }

    void queueDraft(Target target, String original, String text, Runnable onFailure) {
        String key = file(DRAFT, target).getAbsolutePath();
        DraftTask next = new DraftTask(this, target, original, text, onFailure);
        if (PENDING.put(key, next) == null) IO.execute(() -> drainDraft(key));
    }

    private static void drainDraft(String key) {
        DraftTask task;
        boolean failed = false;
        synchronized (EditorRecoveryStore.class) {
            task = PENDING.remove(key);
            if (task == null) return;
            try {
                task.store.write(DRAFT, fromText(task.target, task.original, task.text));
            } catch (IOException | RuntimeException error) {
                failed = true;
            }
        }
        if (failed) task.onFailure.run();
    }

    void checkpointDraft(Target target, String original, String text) throws IOException {
        String key = file(DRAFT, target).getAbsolutePath();
        synchronized (EditorRecoveryStore.class) {
            PENDING.remove(key);
            write(DRAFT, fromText(target, original, text));
        }
    }

    void clearDraft(Target target) throws IOException {
        synchronized (EditorRecoveryStore.class) {
            PENDING.remove(file(DRAFT, target).getAbsolutePath());
            delete(DRAFT, target);
        }
    }

    private static Record fromText(Target target, String original, String text) throws IOException {
        return new Record(target, EditorTextCodec.encode(original), EditorTextCodec.encode(text));
    }

    private static Target header(DataInputStream in, int kind) throws IOException {
        if (in.readInt() != MAGIC || in.readUnsignedByte() != kind)
            throw new IOException("Invalid recovery record");
        return new Target(in.readUTF(), in.readUTF(), in.readUTF());
    }

    private static byte[] readBytes(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 0 || length > MAX_BYTES) throw new IOException("Invalid recovery length");
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return bytes;
    }
}
