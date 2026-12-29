package org.love2d.android;

import android.app.Activity;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Offline terminal run-log handler — deterministic, no network, no editor
 * input lock. When a preview run happens, it captures the runtime log
 * (LÖVE error traces and print() output), extracts detailed findings
 * (file, line, message, severity, trace context, a quick-fix hint),
 * writes a full report under terminal_log/, and prints the detailed lines
 * in the editor terminal panel.
 */
final class HorizonsRunLog {
    private HorizonsRunLog() {}

    /** Toggle state, persisted like the other editor settings. */
    private static final String PREFS = "horizons_run_log";
    static final String PREF_ENABLED = "enabled";

    static boolean isEnabled(Activity a) {
        return a.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
            .getBoolean(PREF_ENABLED, false);
    }

    static void setEnabled(Activity a, boolean on) {
        a.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
            .edit().putBoolean(PREF_ENABLED, on).apply();
    }

    // ---------------------------------------------------------------- run-log handoff

    /** Last captured runtime output from the standalone preview process.
     *  GameActivity keeps this fresh on every console poll while it runs;
     *  the editor picks it up after the run ends. */
    private static volatile String lastRunLog = "";
    private static volatile long lastRunAt = 0;   // in-process handoff age (editor side adopts channel)

    // ---------------------------------------------------------------- cross-process LIVE channel

    /**
     * THE TERMINAL BUG (user: "can't receive the information live"): the
     * runtime log used to live ONLY in a static field — but GameActivity
     * runs in the :codelove_runtime PROCESS while the editor runs in the
     * default process. Static memory does not cross process boundaries,
     * so the editor never saw a single line while the preview ran; the
     * handoff only worked if anything at all happened to re-record it
     * in-process. The live channel is now a shared FILE both processes
     * can see: the runtime process appends each poll snapshot; the editor
     * process tails it with a light poll and prints new content into the
     * TERMINAL panel AS IT HAPPENS.
     */
    private static final String CHANNEL_NAME = "runtime_run_log.txt";

    static java.io.File channelFile(Activity activity) {
        return new java.io.File(activity.getExternalFilesDir(null), CHANNEL_NAME);
    }

    /** Runtime-process side: write the snapshot to the shared channel file.
     *  Whole-file rewrite (bounded snapshots, ≤64KB) keeps readers simple:
     *  no partial-line torn reads, no append-log compaction needed. */
    static void recordRunLog(String snapshot) {
        if (snapshot == null) return;
        lastRunLog = snapshot;
        lastRunAt = System.currentTimeMillis();
    }

    /**
     * PATCH v1.1.1: line-append channel. The whole-file rewrite had two
     * races the user saw as "terminal dead": (a) the editor tailed with a
     * stale length bookmark, so a rewrite SHORTER than the previous run
     * (or before the file existed) skipped everything new; (b) content
     * only landed on the 700ms UI poll, so a fast-exiting broken game
     * often died before its first channel write. Now every completed
     * runtime line is APPENDED to the channel the moment the pipe delivers
     * it (NativeRuntimeConsole's line listener), each run begins with a
     * RUN marker, and readers find the current run's start by scanning for
     * the LAST marker — no cross-process length bookkeeping at all.
     */
    static final String RUN_MARKER_PREFIX = "\n===== RUN ";

    /** Runtime-process side: append one completed output line to the shared
     *  channel file. Called from the console reader thread via the line
     *  listener; failures are non-fatal (the post-run handoff still works
     *  from the in-memory snapshot). */
    static void appendChannelLine(Activity activity, String line) {
        if (line == null || line.isEmpty()) return;
        try {
            java.io.File out = channelFile(activity);
            if (out.length() > 1024 * 1024) {
                // bounded: restart the channel rather than grow forever
                java.nio.file.Files.write(out.toPath(), new byte[0]);
            }
            java.nio.file.Files.write(out.toPath(), (line + "\n").getBytes(StandardCharsets.UTF_8),
                java.nio.file.StandardOpenOption.CREATE,
                java.nio.file.StandardOpenOption.APPEND);
        } catch (java.io.IOException ignored) {
            // channel unavailable: the editor falls back to the post-run
            // handoff; never worth crashing a preview over a log write.
        }
    }

    /** Runtime-process side: begin a new run section in the channel. */
    static void beginChannelRun(Activity activity) {
        try {
            java.io.File out = channelFile(activity);
            String marker = RUN_MARKER_PREFIX + new SimpleDateFormat(
                "HH:mm:ss", Locale.US).format(new Date()) + " =====\n";
            java.nio.file.Files.write(out.toPath(), marker.getBytes(StandardCharsets.UTF_8),
                java.nio.file.StandardOpenOption.CREATE,
                java.nio.file.StandardOpenOption.APPEND);
        } catch (java.io.IOException ignored) {
            // channel unavailable this run; lines still append if possible
        }
    }

    /** Editor-side: the byte offset where the CURRENT run's content starts
     *  (just after the last RUN marker). Reading from here gives the whole
     *  live session regardless of earlier runs in the file.
     *  v1.4.2 RAM fix: reads BACKWARD from the tail in a bounded window
     *  (the marker lives at most a few runs back) instead of decoding the
     *  whole file into a String; called once per run start, but the old
     *  full-file decode also showed up in memory traces. */
    static long currentRunStart(Activity activity) {
        try {
            java.io.File in = channelFile(activity);
            if (!in.isFile()) return 0;
            long len = in.length();
            long window = Math.min(len, 256L * 1024L);
            long from = len - window;
            byte[] data = new byte[(int) window];
            try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(in, "r")) {
                raf.seek(from);
                raf.readFully(data);
            }
            String text = new String(data, StandardCharsets.UTF_8);
            int marker = text.lastIndexOf(RUN_MARKER_PREFIX);
            if (marker < 0) return window >= len ? 0 : from + window;
            int newline = text.indexOf('\n', marker);
            if (newline < 0) return len;
            return from + Math.min(newline + 1, window);
        } catch (java.io.IOException | OutOfMemoryError e) {
            return 0;
        }
    }

    /** Runtime-process side of the channel — the line-append path above is
     *  the only writer (v1.5.0). The old whole-file rewrite destroyed the RUN
     *  marker mid-run and shifted the editor tail's byte offset, so the live
     *  console re-printed moved content; it has been removed. */

    /** Editor-side live tail: returns only the content newer than the
     *  given byte length, or null when nothing new / channel absent.
     *  The {@code bookmark} holder is advanced to the end of the returned
     *  text (always a line boundary), so the next call continues exactly
     *  where this one stopped. v1.5.0 fixes the caller that passed a
     *  constant offset and re-printed the same lines on every poll.
     *  v1.4.2 RAM fix: reads ONLY the delta bytes since the bookmark with
     *  a positioned RandomAccessFile — the old whole-file readAllBytes
     *  allocated the ENTIRE channel (up to the 1 MB cap) on every 700 ms
     *  poll, and the matching full-file String decode doubled it; that
     *  allocation churn is the "RAM increases with every trace line" the
     *  user measured (allocator fragmentation grows RSS even when GC
     *  reclaims the objects). The delta read costs O(new bytes) instead
     *  of O(channel). */
    static String readChannelSince(Activity activity, long[] bookmark) {
        try {
            java.io.File in = channelFile(activity);
            if (!in.isFile()) return null;
            long alreadyRead = bookmark[0];
            long len = in.length();
            if (len <= alreadyRead) return null;
            try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(in, "r")) {
                int delta = (int) Math.min(len - alreadyRead, 1024 * 1024);
                byte[] data = new byte[delta];
                raf.seek(alreadyRead);
                raf.readFully(data);
                // align to a line boundary so half-written tails are not printed
                int end = data.length;
                for (int i = data.length - 1; i >= 0; i--) {
                    if (data[i] == '\n') { end = i + 1; break; }
                }
                if (end <= 0) return null;
                bookmark[0] = alreadyRead + end;
                return new String(data, 0, end, StandardCharsets.UTF_8);
            }
        } catch (java.io.IOException | OutOfMemoryError e) {
            return null;
        }
    }

    /** Length of the channel file, 0 when absent (editor-side bookmark). */
    static long channelLength(Activity activity) {
        java.io.File in = channelFile(activity);
        return in.isFile() ? in.length() : 0;
    }

    /** Editor side of the post-run gate: a channel file EXISTS with content
     *  and its mtime is recent. v1.1.1: the old hasRecentRunLog() keyed on a
     *  static written by the runtime PROCESS — the editor process never saw
     *  it, so the "no reports show" symptom had a second cause here: the
     *  LOG flow decided no log existed even when the channel file had one. */
    static boolean hasRecentRunLog(Activity activity) {
        try {
            java.io.File in = channelFile(activity);
            return in.isFile() && in.length() > 0
                && System.currentTimeMillis() - in.lastModified() < 15L * 60L * 1000L;
        } catch (Exception e) {
            return false;
        }
    }

    static String lastRunLog() {
        return lastRunLog;
    }

    // ---------------------------------------------------------------- analysis

    interface Host {
        Activity activity();
        File projectRoot();
        String readFile(String relPath);
        void writeFile(String relPath, String content);
        void terminalLog(String line, int color);
        void badge(String text);
        void setInputEnabled(boolean enabled);
        void runPreview();
    }

    /** Entry from the terminal toggle when no fresh run log exists yet:
     *  the offline handler asks to start the preview first. */
    static void offlineStartFlow(final Host host) {
        host.terminalLog("[logs] no preview run captured yet — starting the preview for a live log …",
            Workspace.SHEET_GOLD);
        host.badge("LOGS ARM");
        host.runPreview();
        // The log lands when the user returns from the runtime; the editor
        // resume hook (Workspace.onHostResume) re-invokes maybeAnalyze().
    }

    /** Called after a preview returns (resume hook) when the handler is ON. */
    static void maybeAnalyze(final Host host) {
        if (!isEnabled(host.activity())) return;
        if (!hasRecentRunLog(host.activity())) return;
        analyze(host, lastRunLog());
    }

    /** One pass: scan the run log deterministically → detailed report →
     *  terminal lines. No model call, no input lock (patch 1). */
    static void analyze(final Host host, final String runLog) {
        final Activity activity = host.activity();
        host.badge("LOGS …");
        host.terminalLog("[logs] preview log captured (" + runLog.length()
            + " chars) — offline detailed scan …", Workspace.SHEET_GOLD);

        new Thread(() -> {
            try {
                String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                    .format(new Date());
                StringBuilder report = new StringBuilder();
                report.append("# Terminal log report — ").append(stamp).append('\n');
                report.append("Mode: offline · deterministic (no model)\n\n");

                // detailed findings: file, line, message + severity + hint
                List<String[]> findings = scanFindings(runLog);
                report.append("## Detailed log findings\n\n");
                if (findings.isEmpty()) {
                    report.append("- no error patterns detected in the run log\n");
                } else {
                    for (String[] f : findings) {
                        // f = {file, line, message, severity, hint}
                        report.append("- `").append(f[0]).append(":").append(f[1])
                            .append("` [").append(f[3]).append("] ")
                            .append(f[2]).append('\n');
                        if (f[4] != null && !f[4].isEmpty()) {
                            report.append("  ↳ fix: ").append(f[4]).append('\n');
                        }
                    }
                }
                report.append('\n');

                // the full run log rides along so nothing is lost
                report.append("## Full run log\n\n```text\n")
                    .append(runLog).append("\n```\n");

                String rel = "terminal_log/report-" + stamp + ".md";
                host.writeFile(rel, report.toString());
                final int issues = findings.size();
                final List<String[]> printed = findings;
                activity.runOnUiThread(() -> {
                    host.terminalLog("[logs] detailed report shipped → " + rel, Workspace.SHEET_GOLD);
                    for (String[] f : printed) {
                        host.terminalLog("[logs] " + f[0] + ":" + f[1]
                            + " [" + f[3] + "] " + f[2],
                            "ERROR".equals(f[3]) ? Workspace.COLOR_DANGER : Workspace.SHEET_GOLD);
                        if (f[4] != null && !f[4].isEmpty()) {
                            host.terminalLog("[logs]   ↳ fix: " + f[4], Workspace.COLOR_MUTED);
                        }
                    }
                    host.terminalLog(issues == 0
                        ? "[logs] no engine errors this run — log archived."
                        : "[logs] " + issues + " error trace(s) found — see report.",
                        issues == 0 ? Workspace.COLOR_IMAGE : Workspace.COLOR_DANGER);
                    host.badge("EXIT 0");
                });
            } catch (Exception e) {
                final String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                activity.runOnUiThread(() -> {
                    host.terminalLog("[logs] handler failed — " + msg, Workspace.COLOR_DANGER);
                    host.badge("LOGS ERR");
                });
            }
        }, "log-handler").start();
    }

    /** Deterministic scan using the same trace patterns the runtime error
     *  dialog uses (file:line: message) — detailed: severity + fix hint. */
    static List<String[]> scanFindings(String runLog) {
        List<String[]> out = new ArrayList<>();
        if (runLog == null) return out;
        java.util.regex.Matcher m = java.util.regex.Pattern
            .compile("([A-Za-z0-9_/.-]+\\.lua):(\\d+):\\s*([^\n]+)")
            .matcher(runLog);
        while (m.find()) {
            String file = m.group(1), line = m.group(2), what = m.group(3).trim();
            out.add(new String[]{file, line, what, severityOf(what), hintFor(what)});
            if (out.size() >= 30) break;
        }
        return out;
    }

    private static String severityOf(String what) {
        String w = what.toLowerCase(Locale.US);
        if (w.contains("attempt to index") || w.contains("attempt to call")
            || w.contains("attempt to compare") || w.contains("attempt to perform")
            || w.contains("runtime error")) return "ERROR";
        if (w.contains("deprecated") || w.contains("warning")) return "WARN";
        return "INFO";
    }

    private static String hintFor(String what) {
        String w = what.toLowerCase(Locale.US);
        if (w.contains("attempt to index a nil value")) {
            return "the value before the dot/bracket is nil — print it or check it is set before this line";
        }
        if (w.contains("attempt to call a nil value")) {
            return "the function does not exist — check spelling/require, or define it before use";
        }
        if (w.contains("attempt to compare")) {
            return "comparing incompatible types — convert with tonumber()/tostring() first";
        }
        if (w.contains("attempt to concatenate")) {
            return "use tostring() on the non-string side of ..";
        }
        if (w.contains("stack overflow")) {
            return "endless recursion — check the function calls itself without an exit";
        }
        if (w.contains("out of memory")) {
            return "free unneeded tables/canvas, or stream data instead of loading all";
        }
        if (w.contains("no file") || w.contains("not found")) {
            return "require path not in lib/ — check lib/README.md or install the plugin via +";
        }
        return "";
    }

    // ---------------------------------------------------------------- file write fallback

    /** Writes with java.nio like the AI host's writeProjectFile. */
    static void writeReport(File projectRoot, String relPath, String content) throws IOException {
        File out = new File(projectRoot, relPath);
        File parent = out.getParentFile();
        if (parent != null) parent.mkdirs();
        java.nio.file.Files.write(out.toPath(), content.getBytes(StandardCharsets.UTF_8));
    }
}
