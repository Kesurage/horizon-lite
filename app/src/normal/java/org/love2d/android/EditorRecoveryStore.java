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
        Record(Target target, byte[] before, byte[] after) {
            this.target = target;
            this.before = before;
            this.after = after;
        }

        /** A completed or untouched save needs no manual repair. */
        boolean matchesSavedContents(byte[] observed) {
            return Arrays.equals(before, observed) || Arrays.equals(after, observed);
        }
    }

    private final File directory;
    EditorRecoveryStore(File directory) { this.directory = directory; }

    private File file(int kind, Target target) {
        if (kind != DRAFT && kind != SAVE) throw new IllegalArgumentException("Unknown recovery type");
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(
                    (target.project + "\u0000" + target.document).getBytes(StandardCharsets.UTF_8));
            StringBuilder name = new StringBuilder(kind == DRAFT ? "draft-" : "save-");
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
                Record record = new Record(stored, before, after);
                if (in.read() != -1) throw new IOException("Trailing recovery data");
                return record;
            }
        }
    }

    void write(int kind, Record record) throws IOException {
        synchronized (EditorRecoveryStore.class) {
            if (record.before.length > MAX_BYTES || record.after.length > MAX_BYTES)
                throw new IOException("Recovery text exceeds editor limit");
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

    boolean hasRecord(int kind, Target target) {
        synchronized (EditorRecoveryStore.class) {
            return file(kind, target).isFile();
        }
    }

    List<Target> pendingTargets(String project) throws IOException {
        return pendingTargets(project, false);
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

    private List<Target> pendingTargets(String project, boolean includeLocalHistory) throws IOException {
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
                int kind = name.startsWith("draft-") ? DRAFT : name.startsWith("save-") ? SAVE : 0;
                if (kind == 0 || !name.endsWith(".bin")) continue;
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
