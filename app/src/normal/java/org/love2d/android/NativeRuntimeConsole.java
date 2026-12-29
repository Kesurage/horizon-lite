package org.love2d.android;

import android.system.Os;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Process-local, bounded stdout/stderr capture for the standalone runtime.
 *
 * v1.5.0 stability: the pipe is 64 KB. If the reader thread ever died (a
 * transient read error), the pipe filled and the NEXT print() inside the game
 * blocked forever — the "game froze after a while" class of hang. The reader
 * now retries instead of exiting, and close() always unblocks it, so a capture
 * failure can never stall the game itself.
 */
final class NativeRuntimeConsole implements AutoCloseable {
    /** Receives each completed output line as soon as the pipe delivers it. */
    interface LineListener {
        void onLine(String line);
    }

    private static final int LIMIT = 32768;
    private final StringBuilder tail = new StringBuilder();
    private final LineListener listener;
    private FileDescriptor savedOut, savedErr, readEnd, writeEnd;
    /** Duplicate of the write end kept only to unblock the reader on close. */
    private FileDescriptor pokeEnd;
    private Thread reader;
    private volatile boolean closed;

    NativeRuntimeConsole(LineListener listener) throws Exception {
        this.listener = listener;
        try {
            savedOut = Os.dup(FileDescriptor.out);
            savedErr = Os.dup(FileDescriptor.err);
            FileDescriptor[] pipe = Os.pipe();
            readEnd = pipe[0];
            writeEnd = pipe[1];
            pokeEnd = Os.dup(writeEnd);
            reader = new Thread(this::readLoop, "CodeLove-native-console");
            reader.setDaemon(true);
            reader.start();
            Os.dup2(writeEnd, 1);
            Os.dup2(writeEnd, 2);
            closeFd(writeEnd);
            writeEnd = null;
        } catch (Exception e) {
            close();
            throw e;
        }
    }

    private void readLoop() {
        char[] buffer = new char[2048];
        StringBuilder partial = new StringBuilder();
        while (!closed) {
            try (InputStreamReader input = new InputStreamReader(
                    new FileInputStream(readEnd), StandardCharsets.UTF_8)) {
                int count;
                while (!closed && (count = input.read(buffer)) != -1) {
                    synchronized (tail) {
                        tail.append(buffer, 0, count);
                        if (tail.length() > LIMIT) tail.delete(0, tail.length() - LIMIT);
                    }
                    if (listener != null) deliverLines(partial, buffer, count);
                }
            } catch (Exception e) {
                if (closed) break;
                // Transient failure: back off and reopen instead of leaving
                // the write end undrained (a full pipe blocks the game).
                try {
                    Thread.sleep(50);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
    }

    /** Splits the chunk into complete lines and forwards each one. */
    private void deliverLines(StringBuilder partial, char[] buffer, int count) {
        for (int i = 0; i < count; i++) {
            char c = buffer[i];
            if (c == '\n') {
                String line = partial.toString();
                partial.setLength(0);
                if (!line.isEmpty()) listener.onLine(line);
            } else if (c != '\r') {
                partial.append(c);
                // Never let one pathological line grow without bound.
                if (partial.length() > LIMIT) {
                    String line = partial.toString();
                    partial.setLength(0);
                    listener.onLine(line);
                }
            }
        }
    }

    String snapshot() {
        synchronized (tail) {
            String raw = tail.toString();
            StringBuilder visible = new StringBuilder();
            for (String line : raw.split("\\n", -1)) {
                if (line.startsWith("Trying to create directory '")
                        && line.endsWith("'")
                        && (line.endsWith("/files/save'") || line.endsWith("/files/game'"))) continue;
                if (line.equals("pixel format wanted SDL_PIXELFORMAT_RGBA8888 (1), got SDL_PIXELFORMAT_RGBA8888 (1)")) continue;
                if (visible.length() > 0) visible.append('\n');
                visible.append(line.startsWith("[LOVE] ") ? line.substring(7) : line);
            }
            return visible.toString();
        }
    }

    private static void closeFd(FileDescriptor fd) {
        if (fd != null) try { Os.close(fd); } catch (Exception ignored) {}
    }

    @Override public void close() {
        closed = true;
        if (savedOut != null) try { Os.dup2(savedOut, 1); } catch (Exception ignored) {}
        if (savedErr != null) try { Os.dup2(savedErr, 2); } catch (Exception ignored) {}
        closeFd(savedOut);
        closeFd(savedErr);
        closeFd(writeEnd);
        // Nudge a reader parked in read() so it observes the flag and exits;
        // never close the read end underneath a live reader (fd reuse risk).
        if (pokeEnd != null) {
            try {
                android.system.Os.write(pokeEnd, new byte[]{'\n'}, 0, 1);
            } catch (Exception ignored) {
                // Already gone: the reader will see EOF on its own.
            }
        }
        Thread thread = reader;
        if (thread != null) {
            try {
                thread.join(150);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        closeFd(pokeEnd);
        closeFd(readEnd);
        savedOut = savedErr = writeEnd = readEnd = pokeEnd = null;
    }
}
