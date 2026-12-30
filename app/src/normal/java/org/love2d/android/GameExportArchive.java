package org.love2d.android;

import android.content.ContentResolver;
import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Builds a standard .love archive directly from saved SAF documents.
 *
 * The archive is an intermediate build input, NOT an installable APK.
 * Call off the main thread. The caller owns the OutputStream and must discard
 * its contents if an IOException is thrown (a ZIP may then be incomplete).
 * Does not change SAF files, the selected root or the editor's save state.
 */
final class GameExportArchive {
    private static final int MAX_DEPTH = 32;
    private static final int MAX_ENTRIES = 10000;
    private static final long MAX_BYTES = 512L * 1024L * 1024L;
    private static final int BUFFER_BYTES = 32 * 1024;

    /** A signing-key container was found where only game assets belong. */
    static final class SigningMaterialException extends IOException {
        final String filename;
        SigningMaterialException(String filename) {
            super("Possible signing-key container in game project");
            this.filename = filename;
        }
    }

    private static void requireSafeAsset(DirectSafStorage.Entry entry) throws SigningMaterialException {
        if (ExportArtifactPolicy.signingContainer(entry.name, entry.directory))
            throw new SigningMaterialException(entry.name);
    }

    static final class Summary {
        final int files;
        final long bytes;

        Summary(int files, long bytes) {
            this.files = files;
            this.bytes = bytes;
        }
    }

    private final DirectSafStorage storage;
    private final ContentResolver resolver;
    private final Set<String> names = new HashSet<>();
    private int fileCount;
    private int entryCount;
    private long totalBytes;
    private boolean hasMainLua;

    private GameExportArchive(Context context, DirectSafStorage storage) {
        this.storage = storage;
        this.resolver = context.getContentResolver();
    }

    static Summary write(Context context, DirectSafStorage storage, OutputStream target)
            throws IOException {
        if (context == null || storage == null || target == null) {
            throw new IllegalArgumentException("Missing archive input.");
        }
        GameExportArchive writer = new GameExportArchive(context, storage);
        // Validate the root before writing any bytes. Do not trust the synthetic
        // File as a real filesystem directory; read exclusively through SAF.
        List<DirectSafStorage.Entry> root = storage.list(storage.getRoot());
        for (DirectSafStorage.Entry entry : root) {
            validateName(entry.name);
            if (!entry.directory && "main.lua".equals(entry.name)) {
                writer.hasMainLua = true;
            }
        }
        if (!writer.hasMainLua) {
            throw new IOException("O projeto precisa conter main.lua na raiz.");
        }
        // Close the ZIP wrapper to release its native compressor, but keep
        // the caller's stream open for its final file descriptor sync.
        OutputStream nonClosing = new OutputStream() {
            @Override public void write(int value) throws IOException {
                target.write(value);
            }
            @Override public void write(byte[] data, int offset, int length) throws IOException {
                target.write(data, offset, length);
            }
            @Override public void flush() throws IOException {
                target.flush();
            }
            @Override public void close() throws IOException {
                target.flush();
            }
        };
        try (ZipOutputStream zip = new ZipOutputStream(nonClosing)) {
            writer.copyEntries(zip, root, "", 0);
            zip.finish();
            zip.flush();
        }
        return new Summary(writer.fileCount, writer.totalBytes);
    }

    private void copyEntries(ZipOutputStream zip, List<DirectSafStorage.Entry> entries,
            String prefix, int depth) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("Projeto profundo demais.");
        for (DirectSafStorage.Entry entry : entries) {
            // v1.9.0 (upstream CodeLove port): never ship the editor's own
            // metadata folder, previously exported packages, or a signing-key
            // container inside a game.
            if (ExportArtifactPolicy.editorMetadata(entry.name, entry.directory, depth)) continue;
            validateName(entry.name);
            if (++entryCount > MAX_ENTRIES) {
                throw new IOException("O projeto excede o limite de 10.000 entradas.");
            }
            requireSafeAsset(entry);
            String path = prefix + entry.name;
            if (entry.directory) {
                String directory = path + "/";
                reserve(directory);
                zip.putNextEntry(new ZipEntry(directory));
                zip.closeEntry();
                copyEntries(zip, storage.list(entry.file), directory, depth + 1);
                continue;
            }
            if (ExportArtifactPolicy.skip(entry.name, false, false)) continue;
            reserve(path);
            if (++fileCount > MAX_ENTRIES) {
                throw new IOException("O projeto excede o limite de 10.000 arquivos.");
            }
            zip.putNextEntry(new ZipEntry(path));
            try (InputStream input = resolver.openInputStream(entry.uri)) {
                if (input == null) throw new IOException("Nao foi possivel ler " + path);
                byte[] buffer = new byte[BUFFER_BYTES];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    if (read == 0) continue;
                    totalBytes += read;
                    if (totalBytes > MAX_BYTES) {
                        throw new IOException("Projeto maior que 512 MiB.");
                    }
                    zip.write(buffer, 0, read);
                }
            }
            zip.closeEntry();
        }
    }

    /** Metadata-only estimate: no file content reads or temporary archive. */
    static long estimateProjectBytes(DirectSafStorage storage) throws IOException {
        return estimateEntries(storage, storage.getRoot(), 0, new int[1]);
    }

    private static long estimateEntries(DirectSafStorage storage, File folder, int depth,
                                        int[] entries) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("Project depth exceeds export limit");
        long bytes = 0;
        for (DirectSafStorage.Entry entry : storage.list(folder)) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Estimate cancelled");
            if (ExportArtifactPolicy.editorMetadata(entry.name, entry.directory, depth)) continue;
            if (++entries[0] > MAX_ENTRIES) throw new IOException("Project exceeds export entry limit");
            requireSafeAsset(entry);
            if (ExportArtifactPolicy.skip(entry.name, entry.directory, false)) continue;
            long size = entry.directory ? estimateEntries(storage, entry.file, depth + 1, entries)
                                        : entry.size;
            if (size < 0 || size > MAX_BYTES || bytes > MAX_BYTES - size)
                throw new IOException("Project size unavailable or exceeds export limit");
            bytes += size;
        }
        return bytes;
    }

    private void reserve(String path) throws IOException {
        if (!names.add(path)) {
            throw new IOException("Nome de arquivo duplicado: " + path);
        }
    }

    private static void validateName(String name) throws IOException {
        if (name == null || name.isEmpty() || ".".equals(name) || "..".equals(name)
                || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0
                || name.indexOf('\u0000') >= 0) {
            throw new IOException("Nome de arquivo nao suportado na exportacao.");
        }
    }
}
