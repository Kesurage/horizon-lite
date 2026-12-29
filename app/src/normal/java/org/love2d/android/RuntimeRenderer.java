package org.love2d.android;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import java.io.File;
import java.nio.charset.StandardCharsets;

/**
 * Preview-only renderer preference. Exported games retain their own configuration.
 *
 * v1.5.0: the preference alone never proves anything — LÖVE 12 tries the
 * requested backends in order and silently falls back (Vulkan -> OpenGL) when
 * a device rejects the instance. The runtime records the backend that ACTUALLY
 * presented frames (via the preview metrics bridge) into a small shared file,
 * and this class exposes it so Settings can say "requested Vulkan, running
 * OpenGL" instead of guessing.
 */
final class RuntimeRenderer {
    private static final String PREF = "runtime_renderer";
    private static final String ACTUAL_FILE = "runtime_renderer.txt";
    static final String OPENGL = "opengl";
    static final String VULKAN = "vulkan";

    private RuntimeRenderer() {}

    static boolean supportsVulkan(Context context) {
        // LÖVE's Android Vulkan backend rejects devices below Vulkan 1.1.
        return Build.VERSION.SDK_INT >= 24
            && context.getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, 0x00401000);
    }

    static String selected(Context context) {
        String saved = context.getSharedPreferences("codelove", Context.MODE_PRIVATE)
            .getString(PREF, OPENGL);
        return VULKAN.equals(saved) && supportsVulkan(context) ? VULKAN : OPENGL;
    }

    static void select(Context context, String renderer) {
        String value = VULKAN.equals(renderer) && supportsVulkan(context) ? VULKAN : OPENGL;
        context.getSharedPreferences("codelove", Context.MODE_PRIVATE)
            .edit().putString(PREF, value).apply();
    }

    static String launchArgument(Context context) {
        // The pinned LÖVE version tries Vulkan first, then OpenGL if creating
        // the Vulkan graphics instance fails. This is not a crash recovery.
        return VULKAN.equals(selected(context)) ? "vulkan,opengl" : "opengl";
    }

    // -------------------------------------------------- actual backend report

    private static File actualFile(Context context) {
        File dir = context.getExternalFilesDir(null);
        // getExternalFilesDir can be null when the volume is unmounted; the
        // report is informational, so fall back to cache storage.
        if (dir == null) dir = context.getCacheDir();
        return new File(dir, ACTUAL_FILE);
    }

    /**
     * Runtime-process side: remember which backend really presented frames.
     * Written to a file (not SharedPreferences) because the preview runs in the
     * separate :codelove_runtime process and must not depend on cross-process
     * preference caching.
     */
    static void recordActual(Context context, String renderer) {
        if (renderer == null || renderer.isEmpty()) return;
        try {
            byte[] stamp = (renderer + " " + System.currentTimeMillis())
                .getBytes(StandardCharsets.UTF_8);
            java.nio.file.Files.write(actualFile(context).toPath(), stamp);
        } catch (Exception ignored) {
            // The report is cosmetic; never let it break a preview.
        }
    }

    /** Editor side: "Vulkan" / "OpenGL" from the last preview, or null. */
    static String lastActual(Context context) {
        try {
            byte[] data = java.nio.file.Files.readAllBytes(actualFile(context).toPath());
            String value = new String(data, StandardCharsets.UTF_8).trim();
            int space = value.indexOf(' ');
            if (space > 0) value = value.substring(0, space);
            return value.isEmpty() ? null : value;
        } catch (Exception e) {
            return null;
        }
    }

    /** Editor side: one-line status for the Settings row. */
    static String status(Context context) {
        String requested = VULKAN.equals(selected(context)) ? "Vulkan" : "OpenGL";
        String actual = lastActual(context);
        if (actual == null) {
            return requested.equals("Vulkan")
                ? "Requested Vulkan · no preview run yet"
                : "Requested OpenGL · no preview run yet";
        }
        boolean fellBack = requested.equals("Vulkan") && actual.equalsIgnoreCase("OpenGL");
        return "Requested " + requested + " · last run " + actual
            + (fellBack ? " (fell back)" : " ✓");
    }

    static String requestedLabel(Context context) {
        return VULKAN.equals(selected(context)) ? "Vulkan" : "OpenGL";
    }
}
