package org.love2d.android;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

/**
 * v1.3.1 crash DIAGNOSTICS: the user reported "the app crashes on clicking
 * anything" right after installing v1.3.0 — but every v1.2.0→v1.3.0 diff was
 * audited (icons, engine, Java) and none can crash at click time. From this
 * sandbox I have no emulator and no logcat, so v1.3.1 makes the app itself
 * carry the evidence: a default UNCAUGHT-exception handler that records the
 * last crash (class, message, top stack frames, time, app version) in
 * SharedPreferences and ALSO shows it on screen for a moment (if a thread
 * with a Looper died) — so the NEXT report from the user says exactly what
 * crashed instead of "glitchy".
 *
 * Nothing is sent anywhere: purely local, shown in Settings.
 */
final class CrashNote {
    private static final String PREFS = "horizons_crash_note";
    private static final String KEY_LAST = "last_crash";
    private static final String KEY_AT = "last_crash_at";
    private static final int MAX = 600;

    private CrashNote() {}

    static void install(final Activity seed) {
        final Thread.UncaughtExceptionHandler prior =
            Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                record(seed.getApplicationContext(),
                    "thread " + thread.getName(), throwable);
            } catch (Throwable ignored) {
            }
            if (prior != null) prior.uncaughtException(thread, throwable);
        });
    }

    /** Called from guarded catch sites — never throws. Null activity is OK
     *  (a View context that is not an Activity): the note is still stored,
     *  just not toasted. */
    static void record(Activity activity, String where, Throwable t) {
        try {
            record(activity != null ? activity.getApplicationContext() : null,
                where, t);
            if (activity != null && !activity.isFinishing()
                    && !activity.isDestroyed()) {
                CodeLoveNotice.error(activity, activity.getString(
                    R.string.cl_crash_note_1, brief(where, t)));
            }
        } catch (Throwable ignored) {
        }
    }

    private static void record(Context context, String where, Throwable t) {
        if (context == null) return;
        SharedPreferences prefs =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_LAST, brief(where, t))
            .putLong(KEY_AT, System.currentTimeMillis()).apply();
    }

    /** Last crash summary for Settings display, null when none. */
    static String last(Context context) {
        SharedPreferences prefs =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String last = prefs.getString(KEY_LAST, null);
        if (last == null) return null;
        long at = prefs.getLong(KEY_AT, 0);
        String ago = at > 0
            ? new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",
                java.util.Locale.US).format(new java.util.Date(at))
            : "?";
        return last + " @ " + ago;
    }

    private static String brief(String where, Throwable t) {
        String type = t == null ? "?" : t.getClass().getSimpleName();
        String msg = t == null || t.getMessage() == null ? "" : t.getMessage();
        String top = "";
        if (t != null) {
            StackTraceElement[] stack = t.getStackTrace();
            if (stack.length > 0) top = " @ " + stack[0].toString();
        }
        String raw = where + ": " + type + (msg.isEmpty() ? "" : ": " + msg)
            + top + " (v" + BuildConfig.VERSION_NAME + ")";
        return raw.length() > MAX ? raw.substring(0, MAX) + "…" : raw;
    }
}
