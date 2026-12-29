package org.love2d.android;

import android.content.Context;
import java.io.File;

/**
 * v1.5.0: one-way control channel from the editor to the running preview.
 *
 * The preview runs in its own process, so a static flag cannot reach it. The
 * runtime already polls its console every ~700ms (pure Java, no native call),
 * so a tiny marker file in the shared files directory is both the simplest and
 * the most reliable transport: the editor writes it, the runtime's next poll
 * consumes it and returns to the editor. No binder lifetimes, no process
 * killing, no extra service.
 */
final class RuntimeControl {
    private static final String STOP_FILE = "runtime_stop.request";

    private RuntimeControl() {}

    private static File file(Context context) {
        File dir = context.getExternalFilesDir(null);
        if (dir == null) dir = context.getCacheDir();
        return new File(dir, STOP_FILE);
    }

    /** Editor side: ask the running preview to return to the editor. */
    static void requestStop(Context context) {
        try {
            java.nio.file.Files.write(file(context).toPath(),
                "stop".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception ignored) {
            // Stopping is best-effort; the back button still works.
        }
    }

    /** Runtime side: true exactly once when a stop was requested. */
    static boolean consumeStopRequest(Context context) {
        File marker = file(context);
        if (!marker.isFile()) return false;
        try {
            java.nio.file.Files.deleteIfExists(marker.toPath());
        } catch (Exception ignored) {
            // If it cannot be removed, still honour the request; the marker
            // would be rewritten only by a new explicit stop.
        }
        return true;
    }
}
