package org.love2d.android;

import android.system.Os;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Process-local, bounded stdout/stderr capture for the standalone runtime.
 *
 * PATCH v1.1.1 (user: "terminal shows nothing while I play — only fps"):
 * two changes make the capture LIVE.
 *  (a) The reader thread no longer only appends to an in-memory tail — it
 *      invokes a lineListener callback on every completed line, the moment
 *      it is read from the pipe. NativeRuntimeConsole is created BEFORE
 *      super.onCreate() starts LÖVE, so lines reach listeners while the
 *      game runs, not only after the next 700ms UI poll.
 *  (b) The native side (ConsoleShim.h via the generated love.cpp wrapper)
 *      now sets stdout/stderr unbuffered, so each print() line is in the
 *      pipe immediately instead of sitting in a 4KB stdio buffer until
 *      process exit — the actual root cause of the empty console.
 * The in-memory tail + snapshot() stay for the floating console panel and
 * the post-run analysis.
 */
final class NativeRuntimeConsole implements AutoCloseable {
    private static final int LIMIT = 32768;
    /** v1.3.0 RAM fix: lineBuf held the current INCOMPLETE line and had no
     *  cap — a game printing one huge string with no '\n' (io.write spam,
     *  a giant table concat) grew it without bound, which is the "RAM
     *  increases with every trace line" the user measured. Cap it hard:
     *  a line longer than this is pathological output, not diagnostics —
     *  keep the head and drop the rest of THAT line. */
    private static final int LINE_CAP = 16384;
    /** Listener receives each completed line as it arrives. */
    interface LineListener { void onLine(String line); }

    private final StringBuilder tail = new StringBuilder();
    private final StringBuilder lineBuf = new StringBuilder();
    private LineListener lineListener;
    private FileDescriptor savedOut, savedErr, readEnd, writeEnd;
    private Thread reader;

    NativeRuntimeConsole() throws Exception {
        this(null);
    }

    NativeRuntimeConsole(LineListener listener) throws Exception {
        lineListener = listener;
        try {
            savedOut = Os.dup(FileDescriptor.out);
            savedErr = Os.dup(FileDescriptor.err);
            FileDescriptor[] pipe = Os.pipe();
            readEnd = pipe[0];
            writeEnd = pipe[1];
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
        try (InputStreamReader input = new InputStreamReader(
                new FileInputStream(readEnd), StandardCharsets.UTF_8)) {
            char[] buffer = new char[2048];
            int count;
            while ((count = input.read(buffer)) != -1) {
                synchronized (tail) {
                    tail.append(buffer, 0, count);
                    if (tail.length() > LIMIT) tail.delete(0, tail.length() - LIMIT);
                }
                // v1.1.1: dispatch each completed line immediately. Partial
                // trailing data (no newline yet) waits in lineBuf for the rest.
                // v1.3.0: cap the incomplete line — pathological no-newline
                // output can no longer grow lineBuf without bound.
                synchronized (lineBuf) {
                    lineBuf.append(buffer, 0, count);
                    if (lineBuf.length() > LINE_CAP) {
                        lineBuf.delete(0, lineBuf.length() - LINE_CAP);
                    }
                    dispatchCompleteLines();
                }
            }
        } catch (Exception ignored) {
            // Do not write to stderr from the capture thread.
        }
    }

    private void dispatchCompleteLines() {
        int nl;
        while ((nl = lineBuf.indexOf("\n")) >= 0) {
            String line = lineBuf.substring(0, nl);
            lineBuf.delete(0, nl + 1);
            if (lineListener != null) {
                try {
                    lineListener.onLine(clean(line));
                } catch (Exception ignored) {
                    // a broken listener must never kill the capture thread
                }
            }
        }
    }

    /** Same noise filter as snapshot(): drop the two known chatty lines,
     *  strip the [LOVE] prefix. */
    private static String clean(String line) {
        if (line.startsWith("Trying to create directory '")
                && line.endsWith("'")
                && (line.endsWith("/files/save'") || line.endsWith("/files/game'"))) return null;
        if (line.equals("pixel format wanted SDL_PIXELFORMAT_RGBA8888 (1), got SDL_PIXELFORMAT_RGBA8888 (1)")) return null;
        return line.startsWith("[LOVE] ") ? line.substring(7) : line;
    }

    String snapshot() {
        synchronized (tail) {
            String raw = tail.toString();
            StringBuilder visible = new StringBuilder();
            for (String line : raw.split("\\n", -1)) {
                String cleaned = clean(line);
                if (cleaned == null) continue;
                if (visible.length() > 0) visible.append('\n');
                visible.append(cleaned);
            }
            return visible.toString();
        }
    }

    private static void closeFd(FileDescriptor fd) {
        if (fd != null) try { Os.close(fd); } catch (Exception ignored) {}
    }

    @Override public void close() {
        if (savedOut != null) try { Os.dup2(savedOut, 1); } catch (Exception ignored) {}
        if (savedErr != null) try { Os.dup2(savedErr, 2); } catch (Exception ignored) {}
        closeFd(savedOut);
        closeFd(savedErr);
        closeFd(writeEnd);
        if (reader == null) closeFd(readEnd);
        savedOut = savedErr = writeEnd = null;
    }
}
