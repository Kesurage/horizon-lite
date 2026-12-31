/*
 * horizons-lite — crash-safe draft journal for unsaved editor tabs.
 *
 * The editor already auto-saves when the app leaves the foreground, but a
 * crash or an out-of-memory kill in the middle of typing lost everything
 * since the last save. This store keeps a private copy of each dirty tab
 * (debounced, off the main thread, coalesced per file) and the workspace
 * offers to restore it on the next launch. Drafts never leave the app's
 * no-backup directory and are cleared the moment a tab is saved.
 *
 * Based on the CodeLove editor (GPL-3.0), part of horizons-lite.
 */

package org.love2d.android;

import android.content.Context;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Per-file draft journal for unsaved editor tabs (v1.12.0). */
final class EditorDraftStore {
    private static final int MAGIC = 0x434C4431; // CLD1
    private static final int MAX_BYTES = 512 * 1024;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "CodeLove-DraftJournal");
        thread.setDaemon(true);
        return thread;
    });

    static final class Draft {
        final String path;
        final String text;
        Draft(String path, String text) {
            this.path = path;
            this.text = text;
        }
    }

    private static final class DraftTask {
        final File file;
        String projectKey;
        String text;
        long revision;
        boolean cancelled;

        DraftTask(File file, String projectKey, String text) {
            this.file = file;
            this.projectKey = projectKey;
            this.text = text;
        }
    }

    private final File directory;
    private final Map<String, DraftTask> pending = new HashMap<>();

    EditorDraftStore(Context context) {
        directory = new File(context.getNoBackupFilesDir(), "codelove-editor-drafts");
    }

    /** Queues a draft write; repeated edits of one file collapse into one write. */
    void save(String projectKey, File file, String text) {
        if (projectKey == null || file == null || text == null) return;
        if (text.length() > MAX_BYTES) return;
        DraftTask task;
        boolean schedule = false;
        synchronized (EditorDraftStore.class) {
            task = pending.get(file.getAbsolutePath());
            if (task == null) {
                task = new DraftTask(file, projectKey, text);
                pending.put(file.getAbsolutePath(), task);
                schedule = true;
            } else {
                task.projectKey = projectKey;
                task.text = text;
                task.revision++;
            }
        }
        if (schedule) {
            DraftTask queued = task;
            IO.execute(() -> drain(queued));
        }
    }

    /** Writes until the queued payload stops changing, then leaves the queue. */
    private void drain(DraftTask task) {
        while (true) {
            String projectKey;
            String text;
            long seen;
            synchronized (EditorDraftStore.class) {
                if (task.cancelled) {
                    pending.remove(task.file.getAbsolutePath(), task);
                    break;
                }
                seen = task.revision;
                projectKey = task.projectKey;
                text = task.text;
            }
            try {
                write(projectKey, task.file, text);
            } catch (IOException | RuntimeException error) {
                android.util.Log.w("CodeLove", "Cannot journal unsaved tab: " + task.file);
                break;
            }
            synchronized (EditorDraftStore.class) {
                if (task.cancelled || task.revision == seen) {
                    pending.remove(task.file.getAbsolutePath(), task);
                    break;
                }
            }
        }
    }

    /** Drops the draft of a saved (or deliberately closed) file. */
    void clear(String projectKey, File file) {
        if (file == null) return;
        synchronized (EditorDraftStore.class) {
            DraftTask task = pending.remove(file.getAbsolutePath());
            if (task != null) task.cancelled = true;
        }
        File draft = draftFile(projectKey, file);
        IO.execute(() -> {
            synchronized (EditorDraftStore.class) {
                if (draft.exists() && !draft.delete()) {
                    android.util.Log.w("CodeLove", "Cannot clear draft: " + draft);
                }
            }
        });
    }

    /** All readable drafts of one project (call off the main thread). */
    List<Draft> list(String projectKey) {
        List<Draft> result = new ArrayList<>();
        if (projectKey == null) return result;
        synchronized (EditorDraftStore.class) {
            File[] files = directory.listFiles();
            if (files == null) return result;
            for (File source : files) {
                if (!source.getName().endsWith(".draft")) continue;
                try {
                    Draft draft = read(source);
                    if (draft != null && projectKey.equals(projectOf(source))) result.add(draft);
                } catch (IOException | RuntimeException ignored) {
                    // An unreadable draft is skipped, not deleted: manual recovery stays possible.
                }
            }
        }
        return result;
    }

    /** Removes every draft of a project (the user chose Discard). */
    void clearAll(String projectKey) {
        if (projectKey == null) return;
        synchronized (EditorDraftStore.class) {
            File[] files = directory.listFiles();
            if (files == null) return;
            for (File source : files) {
                if (source.getName().endsWith(".draft") && projectKey.equals(projectOf(source))) {
                    if (!source.delete()) {
                        android.util.Log.w("CodeLove", "Cannot discard draft: " + source);
                    }
                }
            }
        }
    }

    private String projectOf(File source) {
        try (DataInputStream in = new DataInputStream(new FileInputStream(source))) {
            if (in.readInt() != MAGIC) return null;
            //noinspection ResultOfMethodCallIgnored
            in.readByte(); // version
            return in.readUTF();
        } catch (IOException e) {
            return null;
        }
    }

    private File draftFile(String projectKey, File file) {
        String identity;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(
                (projectKey + "\u0000" + file.getAbsolutePath())
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder name = new StringBuilder();
            for (byte b : hash) {
                name.append(Character.forDigit((b >>> 4) & 15, 16));
                name.append(Character.forDigit(b & 15, 16));
            }
            identity = name.toString();
        } catch (Exception error) {
            identity = Integer.toHexString((projectKey + file.getAbsolutePath()).hashCode());
        }
        return new File(directory, identity + ".draft");
    }

    private void write(String projectKey, File file, String text) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("Cannot create draft directory");
        }
        File destination = draftFile(projectKey, file);
        File temporary = File.createTempFile("pending-", ".tmp", directory);
        try {
            try (FileOutputStream stream = new FileOutputStream(temporary);
                 DataOutputStream out = new DataOutputStream(stream)) {
                out.writeInt(MAGIC);
                out.writeByte(1);
                out.writeUTF(projectKey);
                out.writeUTF(file.getAbsolutePath());
                byte[] data = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                out.writeInt(data.length);
                out.write(data);
                out.flush();
                stream.getFD().sync();
            }
            if (!temporary.renameTo(destination)) {
                throw new IOException("Cannot publish draft");
            }
        } finally {
            if (temporary.exists()) temporary.delete();
        }
    }

    private static Draft read(File source) throws IOException {
        try (DataInputStream in = new DataInputStream(new FileInputStream(source))) {
            if (in.readInt() != MAGIC || in.readUnsignedByte() != 1) {
                throw new IOException("Unknown draft record");
            }
            //noinspection ResultOfMethodCallIgnored
            in.readUTF(); // project key (checked by the caller)
            String path = in.readUTF();
            int length = in.readInt();
            if (length < 0 || length > MAX_BYTES) throw new IOException("Invalid draft length");
            byte[] data = new byte[length];
            in.readFully(data);
            if (in.read() != -1) throw new IOException("Trailing draft data");
            return new Draft(path, new String(data, java.nio.charset.StandardCharsets.UTF_8));
        }
    }
}
