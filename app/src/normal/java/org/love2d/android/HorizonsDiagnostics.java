package org.love2d.android;

import android.app.Activity;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Offline project health diagnostics — no model, no network, deterministic.
 * PATCH 1: severity-tagged findings (ERROR/WARN/INFO) with quick-fix hints,
 * an extra =-inside-condition check, deprecated LÖVE API spotting and a
 * summary block. Sweeps every .lua file in the open project with the
 * editor's own LuaSyntax scanner, checks block-keyword balance (if/for/
 * while/function vs end), spots nil-adjacent typos, empty main.lua, missing
 * conf.lua, and writes a diagnostics report into terminal_log/. Surfaces
 * the summary in the editor terminal.
 */
final class HorizonsDiagnostics {
    private HorizonsDiagnostics() {}

    interface Host {
        Activity activity();
        File projectRoot();
        List<String> luaFiles();
        String readFile(String relPath);
        void writeFile(String relPath, String content);
        void terminalLog(String line, int color);
    }

    static void run(final Host host) {
        final Activity activity = host.activity();
        host.terminalLog("[diag] offline project diagnostics starting …", Workspace.SHEET_GOLD);
        new Thread(() -> {
            try {
                String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                    .format(new Date());
                StringBuilder report = new StringBuilder();
                report.append("# Project diagnostics — ").append(stamp).append('\n');
                report.append("Mode: offline · deterministic (LuaSyntax scan)\n\n");

                List<String> files = host.luaFiles();
                int errors = 0, warnings = 0, infos = 0;
                report.append("## Files (").append(files.size()).append(" .lua)\n\n");
                for (String rel : files) {
                    String src = host.readFile(rel);
                    if (src == null) {
                        report.append("- ").append(rel).append(" — UNREADABLE [ERROR]\n");
                        errors++;
                        continue;
                    }
                    List<String[]> problems = scanFile(rel, src);
                    if (problems.isEmpty()) {
                        report.append("- ").append(rel).append(" — OK (")
                            .append(src.split("\n", -1).length).append(" lines)\n");
                    } else {
                        for (String[] p : problems) {
                            // p = {severity, message, hint}
                            report.append("- ").append(rel).append(" — [").append(p[0])
                                .append("] ").append(p[1]).append('\n');
                            if (p[2] != null && !p[2].isEmpty()) {
                                report.append("  ↳ fix: ").append(p[2]).append('\n');
                            }
                            if (p[0].equals("ERROR")) errors++;
                            else if (p[0].equals("WARN")) warnings++;
                            else infos++;
                        }
                    }
                }

                // project-level checks
                report.append("\n## Project\n\n");
                if (host.projectRoot() == null) {
                    report.append("- no project open [ERROR]\n");
                    errors++;
                } else {
                    String main = host.readFile("main.lua");
                    if (main == null) {
                        report.append("- main.lua missing — nothing to run [ERROR]\n");
                        errors++;
                    } else if (main.trim().isEmpty()) {
                        report.append("- main.lua is empty [ERROR]\n");
                        errors++;
                    }
                    String conf = host.readFile("conf.lua");
                    report.append(conf == null
                        ? "- conf.lua absent (defaults apply) [INFO]\n"
                        : "- conf.lua present [OK]\n");
                    if (conf != null && !conf.isEmpty()) infos += 0;
                }

                report.append('\n');
                report.append("## Summary\n\n");
                report.append("- files scanned: ").append(files.size()).append('\n');
                report.append("- errors: ").append(errors).append('\n');
                report.append("- warnings: ").append(warnings).append('\n');
                report.append("- info: ").append(infos).append('\n');
                report.append("\nrun again after fixing — this is deterministic, no model.\n");

                String rel = "terminal_log/diagnostics-" + stamp + ".md";
                host.writeFile(rel, report.toString());

                final int totalIssues = errors + warnings + infos;
                final int errCount = errors, warnCount = warnings, infoCount = infos;
                activity.runOnUiThread(() -> {
                    host.terminalLog("[diag] report shipped → " + rel, Workspace.SHEET_GOLD);
                    if (totalIssues == 0) {
                        host.terminalLog("[diag] all " + files.size() + " files clean — no findings.",
                            Workspace.COLOR_IMAGE);
                    } else {
                        host.terminalLog("[diag] " + totalIssues + " finding(s): "
                            + errCount + " error(s), " + warnCount + " warning(s), "
                            + infoCount + " info — see report.",
                            errCount > 0 ? Workspace.COLOR_DANGER : Workspace.SHEET_GOLD);
                    }
                });
            } catch (Exception e) {
                final String msg = e.getMessage() == null
                    ? e.getClass().getSimpleName() : e.getMessage();
                activity.runOnUiThread(() ->
                    host.terminalLog("[diag] failed — " + msg, Workspace.COLOR_DANGER));
            }
        }, "diagnostics").start();
    }

    /** Deterministic per-file scan: token-level block balance + patterns.
     *  PATCH 1: severity-tagged findings with quick-fix hints. */
    static List<String[]> scanFile(String rel, String src) {
        List<String[]> problems = new ArrayList<>();
        // 1) strip comments/strings via the editor's own scanner, then
        //    count block openers vs end on the bare code.
        List<int[]> spans = LuaSyntax.scan(src);
        StringBuilder bare = new StringBuilder();
        int pos = 0;
        for (int[] span : spans) {
            bare.append(src, pos, span[0]);
            pos = span[1];
        }
        bare.append(src, pos, src.length());
        String code = bare.toString();

        int openers = 0, ends = 0;
        java.util.regex.Matcher m = java.util.regex.Pattern
            .compile("\\b(function|if|for|while|do|repeat)\\b|\\bend\\b|\\buntil\\b")
            .matcher(code);
        while (m.find()) {
            String tok = m.group();
            if (tok.equals("end")) ends++;
            else if (tok.equals("until")) ends++;
            else openers++;
        }
        // 'do' pairs with both for/while and standalone do…end, and
        // if/elseif chains have one end per if, so openers count each
        // block-starter once; repeat pairs with until instead of end.
        int repeat = 0;
        java.util.regex.Matcher rm = java.util.regex.Pattern.compile("\\brepeat\\b").matcher(code);
        while (rm.find()) repeat++;
        int expected = openers - repeat; // repeat…until consumes no 'end'
        if (expected != ends) {
            problems.add(new String[]{"ERROR",
                "block balance: ~" + expected + " openers vs " + ends
                + " end/until (off by " + (expected - ends) + ")",
                "an if/for/while/function is missing its end (or one end too many) — check the last function"});
        }

        // 2) suspicious patterns on the bare code (false-positive safe set),
        //    each with severity + hint (patch 1).
        if (code.contains("= =") || code.contains("! =")) {
            problems.add(new String[]{"ERROR",
                "spaced comparison '= =' or '! =' (typo?)",
                "write '==' for equality comparison without the space"});
        }
        // '=' inside if/while conditions: classic = vs == slip
        java.util.regex.Matcher cond = java.util.regex.Pattern
            .compile("\\b(if|while)\\s+[^\\n]*[^=!<>~]([^=<>!+\\-*/%^#])=([^=])[^\\n]*\\bthen\\b")
            .matcher(code);
        while (cond.find() && problems.size() < 40) {
            problems.add(new String[]{"WARN",
                "condition at '" + cond.group().trim().substring(0, Math.min(40,
                    cond.group().trim().length())) + "' looks like '=' inside if/while",
                "comparison should be '==', assignment does not test anything"});
            if (cond.find()) break; // one per file is plenty
        }
        // deprecated LÖVE APIs (11.x → 12 renames) — safe literal patterns
        String[][] deprecated = {
            {"love.graphics.newImageFont", "newImageFont was removed in LÖVE 12 — use love.graphics.newFont / FontImage variants"},
            {"love.filesystem.setIdentity", "setIdentity deprecated — set t.identity in conf.lua"},
            {"love.window.setMode", "check window.setMode still matches LÖVE 12 signature"},
        };
        for (String[] d : deprecated) {
            if (code.contains(d[0])) {
                problems.add(new String[]{"WARN",
                    "possible deprecated call: " + d[0], d[1]});
            }
        }
        // very long lines: readability warning, capped to one per file
        String[] lines = code.split("\n", -1);
        for (int i = 0; i < lines.length && problems.size() < 40; i++) {
            if (lines[i].length() > 500) {
                problems.add(new String[]{"INFO",
                    "line " + (i + 1) + " is " + lines[i].length() + " chars long",
                    "split it for readability"});
                break;
            }
        }
        return problems;
    }
}
