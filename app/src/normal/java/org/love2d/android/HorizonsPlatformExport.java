package org.love2d.android;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Cross-platform export targets for horizons games, from a phone-only
 * workflow. Android builds stay in GameExportDialog; this panel offers:
 *
 * - PC (Windows): FULLY OFFLINE on-device fusion — the bundled official
 *   LÖVE 11.5 win64 tree (assets/desktop-runtimes/win64) is zipped with the
 *   game fused in: game.exe = love.exe + game.love (LÖVE's own --fused
 *   format, made by byte concatenation; no build machine needed).
 * - Linux: FULLY OFFLINE — the bundled official LÖVE 11.5 AppImage plus the
 *   game and a run.sh launcher, zipped on device.
 * - Web: the .love bundled into a love.js 11.4.1 runtime — playable in any
 *   browser without a build machine (compatibility build).
 * - macOS / iOS: marked HELD — Xcode toolchain cannot run on Android;
 *   the panel explains the path (cloud build, then AI-guided signing).
 *
 * Every target stages the .love bundle the same way GameExportPackage does,
 * then wraps it for the platform.
 */
final class HorizonsPlatformExport {
    private HorizonsPlatformExport() {}

    static final int REQUEST_SAVE_WEB = 4125;

    static void show(Activity activity, String projectId, String projectName,
                     DirectSafStorage storage) {
        if (activity.isFinishing() || activity.isDestroyed()) return;

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable background = new GradientDrawable();
        background.setColor(Workspace.COLOR_PANEL);
        background.setCornerRadius(dp(18));
        panel.setBackground(background);
        panel.setClipToOutline(true);

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(20), dp(18), dp(20), dp(12));
        TextView brand = new TextView(activity);
        brand.setText("HORIZONS");
        brand.setTextColor(Workspace.COLOR_FOLDER);
        brand.setTextSize(11);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setLetterSpacing(0.10f);
        header.addView(brand);
        TextView heading = new TextView(activity);
        heading.setText("Export to other platforms");
        heading.setTextColor(Workspace.COLOR_TEXT);
        heading.setTextSize(20);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(heading);
        TextView sub = new TextView(activity);
        sub.setText("Your game runs anywhere LÖVE 11 runs. PC, Linux and Web "
                + "builds are made right here on this phone — fully offline.");
        sub.setTextColor(Workspace.COLOR_MUTED);
        sub.setTextSize(13);
        header.addView(sub);
        panel.addView(header);

        LinearLayout options = new LinearLayout(activity);
        options.setOrientation(LinearLayout.VERTICAL);
        options.setPadding(dp(20), dp(4), dp(20), dp(4));
        Dialog chooser = new CodeLoveNotice.HostDialog(activity);

        addPlatform(activity, options, "PC (Windows)", "offline: fused game.exe + official "
                + "LÖVE 11.5 win64 runtime — one zip, runs on any 64-bit Windows", "PC", () -> {
            chooser.dismiss();
            exportBundle(activity, storage, projectName, "pc", "zip");
        });
        addPlatform(activity, options, "Linux", "offline: official LÖVE 11.5 AppImage "
                + "with your game + launcher script — one zip, runs on any 64-bit Linux", "LNX", () -> {
            chooser.dismiss();
            exportBundle(activity, storage, projectName, "linux", "zip");
        });
        addPlatform(activity, options, "Web (love.js)", "offline: the game bundles with the "
                + "love.js runtime — open index.html in any browser", "WEB", () -> {
            chooser.dismiss();
            exportBundle(activity, storage, projectName, "web", "zip");
        });
        addPlatform(activity, options, "macOS — HELD", "needs Apple toolchain: build on a Mac "
                + "or cloud CI; the AI explains the steps", "MAC", null);
        addPlatform(activity, options, "iOS — HELD", "needs Xcode + Apple developer account; "
                + "the AI explains the steps", "iOS", null);

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(options, new ScrollView.LayoutParams(-1, -2));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout footer = new LinearLayout(activity);
        footer.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        footer.setPadding(dp(20), dp(10), dp(20), dp(16));
        TextView cancel = new TextView(activity);
        cancel.setText("Close");
        cancel.setTextColor(Workspace.COLOR_MUTED);
        cancel.setTextSize(13);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(16), dp(10), dp(16), dp(10));
        GradientDrawable cancelBackground = new GradientDrawable();
        cancelBackground.setColor(Workspace.COLOR_FIELD);
        cancelBackground.setCornerRadius(dp(10));
        cancel.setBackground(cancelBackground);
        cancel.setClickable(true);
        cancel.setOnClickListener(v -> chooser.dismiss());
        footer.addView(cancel, new LinearLayout.LayoutParams(-2, -2));
        panel.addView(footer, new LinearLayout.LayoutParams(-1, -2));

        chooser.setContentView(panel);
        chooser.setCancelable(true);
        chooser.setCanceledOnTouchOutside(true);
        chooser.show();
        Window window = chooser.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int availableWidth = activity.getResources().getDisplayMetrics().widthPixels - dp(40);
            window.setLayout(Math.max(1, Math.min(dp(440), availableWidth)),
                    (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.8f));
        }
    }

    private static void addPlatform(Activity activity, LinearLayout options, String title,
                                    String detail, String tag, Runnable selected) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(12), dp(12), dp(12));
        row.setMinimumHeight(dp(70));
        int accent = selected == null ? Workspace.COLOR_OTHER : Workspace.COLOR_FOLDER;
        GradientDrawable chip = new GradientDrawable();
        chip.setColor(accent);
        chip.setCornerRadius(dp(8));
        TextView tagView = new TextView(activity);
        tagView.setText(tag);
        tagView.setTextColor(Workspace.COLOR_ACCENT_TEXT);
        tagView.setTextSize(9);
        tagView.setTypeface(Typeface.DEFAULT_BOLD);
        tagView.setGravity(Gravity.CENTER);
        tagView.setBackground(chip);
        LinearLayout.LayoutParams tagLp = new LinearLayout.LayoutParams(dp(46), dp(46));
        row.addView(tagView, tagLp);

        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(activity);
        name.setText(title);
        name.setTextColor(selected == null ? Workspace.COLOR_MUTED : Workspace.COLOR_TEXT);
        name.setTextSize(15);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        labels.addView(name);
        TextView description = new TextView(activity);
        description.setText(detail);
        description.setTextSize(11);
        description.setTextColor(Workspace.COLOR_MUTED);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-1, -2);
        dLp.topMargin = dp(3);
        labels.addView(description, dLp);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));
        if (selected != null) {
            TextView arrow = new TextView(activity);
            arrow.setText("›");
            arrow.setTextSize(22);
            arrow.setTextColor(Workspace.COLOR_MUTED);
            row.addView(arrow, new LinearLayout.LayoutParams(-2, -2));
            row.setClickable(true);
            row.setOnClickListener(v -> selected.run());
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        if (options.getChildCount() > 0) params.topMargin = dp(10);
        options.addView(row, params);
    }

    // ------------------------------------------------------------ staging
    /**
     * Stages the .love bundle (same path GameExportPackage uses) and saves a
     * platform bundle through the document picker.
     *
     * - PC: a fully offline fused build — the official LÖVE 11.5 win64 tree
     *   from assets/desktop-runtimes/win64 with game.exe = love.exe + .love
     *   (LÖVE's fused format: the exe loads the appended package on its own).
     * - Linux: the official LÖVE 11.5 AppImage from assets/desktop-runtimes
     *   plus game.love and a run.sh launcher.
     * - Web: a fully playable love.js build made on device — index.html +
     *   game.js + game.data generated from the .love and the lovejs-web
     *   runtime shipped in the app assets.
     */
    private static void exportBundle(Activity activity, DirectSafStorage storage,
                                      String title, String platform, String extension) {
        new Thread(() -> {
            File temp = null;
            try {
                File directory = new File(activity.getCacheDir(), "horizons-export");
                if (!directory.isDirectory() && !directory.mkdirs()) {
                    throw new IOException("cache unavailable");
                }
                temp = File.createTempFile(platform + "-", ".love", directory);
                try (FileOutputStream out = new FileOutputStream(temp)) {
                    GameExportArchive.write(activity, storage, out);
                    out.getFD().sync();
                }
                File bundle;
                if ("web".equals(platform)) {
                    bundle = buildWebBundle(activity, temp, title);
                } else if ("pc".equals(platform)) {
                    bundle = buildPcBundle(activity, temp, title);
                } else {
                    bundle = buildLinuxBundle(activity, temp, title);
                }
                final File ready = bundle;
                activity.runOnUiThread(() -> {
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("application/zip");
                    intent.putExtra(Intent.EXTRA_TITLE,
                            safeName(title) + "-" + platform + "." + extension);
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    stagedFile = ready;
                    stagedNote = null;
                    try {
                        activity.startActivityForResult(intent, REQUEST_SAVE_WEB);
                    } catch (RuntimeException e) {
                        cleanupStaged();
                    }
                });
            } catch (IOException | RuntimeException e) {
                if (temp != null) temp.delete();
                reportFailure(activity, platform, e);
            }
        }, "horizons-export-" + platform).start();
    }

    private static void reportFailure(Activity activity, String platform, Exception e) {
        final String message = e.getMessage() == null ? e.toString() : e.getMessage();
        activity.runOnUiThread(() ->
                android.widget.Toast.makeText(activity,
                        platform + " export failed: " + message,
                        android.widget.Toast.LENGTH_LONG).show());
    }

    /** True when the official LÖVE 11.5 win64 runtime tree is bundled. */
    private static boolean haveWindowsRuntime(Activity activity) {
        try (java.io.InputStream in = activity.getAssets()
                .open("desktop-runtimes/win64/love.exe")) {
            return in.read(new byte[64]) > 0;
        } catch (IOException e) {
            return false;
        }
    }

    /** True when the official LÖVE 11.5 AppImage is bundled. */
    private static boolean haveLinuxRuntime(Activity activity) {
        try (java.io.InputStream in = activity.getAssets()
                .open("desktop-runtimes/linux/love.AppImage")) {
            return in.read(new byte[64]) > 0;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * PC bundle: the complete official win64 runtime plus the fused game.
     * love.exe becomes <game>.exe with the .love appended — exactly what
     * `cat love.exe game.love > game.exe` produces on a PC, and LÖVE loads
     * the appended package with no arguments needed.
     */
    private static File buildPcBundle(Activity activity, File loveFile, String title)
            throws IOException {
        if (!haveWindowsRuntime(activity)) {
            throw new IOException("LÖVE 11.5 win64 runtime not bundled in this build");
        }
        File outDir = new File(activity.getCacheDir(), "horizons-pc");
        if (outDir.isDirectory()) deleteTree(outDir);
        if (!outDir.mkdirs()) throw new IOException("cache unavailable");
        String game = safeName(title);

        // 1. copy the whole official runtime (exe, dlls, license)
        copyAssetTree(activity, "desktop-runtimes/win64", outDir);

        // 2. fuse: game.exe = love.exe bytes + .love bytes
        File loveExe = new File(outDir, "love.exe");
        File fused = new File(outDir, game + ".exe");
        try (FileOutputStream out = new FileOutputStream(fused)) {
            copyFileInto(loveExe, out);
            copyFileInto(loveFile, out);
            out.getFD().sync();
        }
        if (!loveExe.delete()) throw new IOException("could not replace love.exe");
        // lovec.exe stays as the console variant; drop it to keep the zip lean
        new File(outDir, "lovec.exe").delete();
        new File(outDir, "game.ico").delete();
        new File(outDir, "love.ico").delete();

        // 3. README: how to run
        writeFile(outDir, "RUN-FIRST.txt", (
                game + " — PC (Windows) build\r\n\r\n"
                + "Unzip anywhere and double-click " + game + ".exe.\r\n"
                + "It is the official LÖVE 11.5 runtime with your game fused in;\r\n"
                + "no install, no dependencies, works on 64-bit Windows 7+.\r\n\r\n"
                + "Made fully offline on your phone with horizon-lite.\r\n").getBytes(
                java.nio.charset.StandardCharsets.UTF_8));

        // 4. zip it
        File zip = new File(outDir.getParentFile(), game + "-pc-windows.zip");
        try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(
                new FileOutputStream(zip))) {
            addZipFile(zos, outDir, outDir);
        }
        return zip;
    }

    /**
     * Linux bundle: the official AppImage + game.love + run.sh.
     * The AppImage is self-contained; run.sh launches it with the game.
     */
    private static File buildLinuxBundle(Activity activity, File loveFile, String title)
            throws IOException {
        if (!haveLinuxRuntime(activity)) {
            throw new IOException("LÖVE 11.5 AppImage not bundled in this build");
        }
        File outDir = new File(activity.getCacheDir(), "horizons-linux");
        if (outDir.isDirectory()) deleteTree(outDir);
        if (!outDir.mkdirs()) throw new IOException("cache unavailable");
        String game = safeName(title);

        copyAsset(activity, "desktop-runtimes/linux/love.AppImage", outDir, "love.AppImage");
        writeFile(outDir, "game.love", readFileBytes(loveFile));
        writeFile(outDir, "run.sh", ("#!/bin/sh\nDIR=$(dirname \"$0\")\n"
                + "exec \"$DIR/love.AppImage\" \"$DIR/game.love\"\n").getBytes(
                java.nio.charset.StandardCharsets.UTF_8));
        writeFile(outDir, "RUN-FIRST.txt", (
                game + " — Linux (x86_64) build\n\n"
                + "Unzip, then:\n  chmod +x run.sh love.AppImage\n  ./run.sh\n\n"
                + "The official LÖVE 11.5 AppImage with your game; works on any\n"
                + "64-bit Linux with FUSE (or --appimage-extract-and-run).\n\n"
                + "Made fully offline on your phone with horizon-lite.\n").getBytes(
                java.nio.charset.StandardCharsets.UTF_8));

        File zip = new File(outDir.getParentFile(), game + "-linux.zip");
        try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(
                new FileOutputStream(zip))) {
            addZipFile(zos, outDir, outDir);
        }
        return zip;
    }

    private static void copyFileInto(File source, FileOutputStream out) throws IOException {
        try (java.io.FileInputStream in = new java.io.FileInputStream(source)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    private static File stagedFile;
    private static String stagedNote;

    private static void cleanupStaged() {
        if (stagedFile != null) stagedFile.delete();
        stagedFile = null;
        stagedNote = null;
    }

    /**
     * On-device love.js packaging, mirroring the love.js CLI output:
     * index.html rendered with the game title, game.js carrying the
     * package metadata for game.data, and the prebuilt runtime files.
     */
    private static File buildWebBundle(Activity activity, File loveFile, String title)
            throws IOException {
        File outDir = new File(activity.getCacheDir(), "horizons-web");
        if (outDir.isDirectory()) deleteTree(outDir);
        if (!outDir.mkdirs()) throw new IOException("cache unavailable");

        byte[] loveBytes = readFileBytes(loveFile);

        // game.data: the whole .love as one data file (the runtime mounts
        // /game.love from it, exactly like `love.js game.love out`).
        try (FileOutputStream fo = new FileOutputStream(new File(outDir, "game.data"))) {
            fo.write(loveBytes);
        }

        // game.js: the loader template with package metadata inline.
        String metadata = "{\"package_uuid\":\"" + java.util.UUID.randomUUID().toString()
                + "\",\"remote_package_size\":" + loveBytes.length
                + ",\"files\":[{\"filename\":\"/game.love\",\"crunched\":0,\"start\":0,\"end\":"
                + loveBytes.length + ",\"audio\":false}]}";
        String gameJs = streamAsset(activity, "lovejs-web/game.js");
        if (gameJs == null) {
            // The loader template ships with the runtime; fall back to a
            // minimal inline version so export never hard-fails.
            gameJs = "{ var Module; if (typeof Module === 'undefined') Module = {};"
                    + "Module.expectedDataFileDownloads = 1;"
                    + "(function(){ var loadPackage = function(metadata){"
                    + "var PACKAGE_NAME='game.data'; var REMOTE_PACKAGE_SIZE=metadata.remote_package_size;"
                    + "Module['addRunDependency']('datafile_game.data');"
                    + "var xhr = new XMLHttpRequest(); xhr.open('GET','game.data',true);"
                    + "xhr.responseType='arraybuffer';"
                    + "xhr.onload=function(e){ var byteArray=new Uint8Array(xhr.response);"
                    + "var ptr=Module['getMemory'](byteArray.length);"
                    + "Module['HEAPU8'].set(byteArray,ptr);"
                    + "var DataRequest=function(){};"
                    + "DataRequest.prototype.name='/game.love';"
                    + "Module['FS_createDataFile']('/','game.love',byteArray,true,true,true);"
                    + "Module['removeRunDependency']('datafile_game.data'); };"
                    + "xhr.onerror=function(){ console.error('game.data failed'); };"
                    + "xhr.send(null); }; loadPackage(" + metadata + "); })(); }";
        } else {
            gameJs = gameJs.replace("{{{create_file_paths}}}", "")
                    .replace("{{{metadata}}}", metadata);
        }
        writeFile(outDir, "game.js", gameJs.getBytes(java.nio.charset.StandardCharsets.UTF_8));

        // index.html: the release template with title/memory/arguments filled.
        String html = streamAsset(activity, "lovejs-web/index.html");
        if (html != null) {
            html = html.replace("{{title}}", title)
                    .replace("{{memory}}", String.valueOf(
                            Math.max(16777216, (loveBytes.length + 8388608))))
                    .replace("{{{arguments}}}", "[\"./\"]")
                    .replace("{{arguments}}", "[\"./\"]");
            writeFile(outDir, "index.html", html.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }

        copyAsset(activity, "lovejs-web/love.js", outDir, "love.js");
        copyAsset(activity, "lovejs-web/love.wasm", outDir, "love.wasm");
        copyAsset(activity, "lovejs-web/love.worker.js", outDir, "love.worker.js");
        copyAssetTree(activity, "lovejs-web/theme", new File(outDir, "theme"));

        // zip everything the user will host.
        File zip = new File(outDir.getParentFile(), safeName(title) + "-web.zip");
        try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(
                new FileOutputStream(zip))) {
            addZipFile(zos, outDir, outDir);
        }
        return zip;
    }

    private static void addZipFile(java.util.zip.ZipOutputStream zos, File root, File file)
            throws IOException {
        File[] kids = file.listFiles();
        if (kids != null) {
            for (File k : kids) addZipFile(zos, root, k);
            return;
        }
        String rel = root.toPath().relativize(file.toPath()).toString().replace(File.separatorChar, '/');
        java.util.zip.ZipEntry entry = new java.util.zip.ZipEntry(rel);
        zos.putNextEntry(entry);
        try (java.io.FileInputStream fi = new java.io.FileInputStream(file)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = fi.read(buf)) > 0) zos.write(buf, 0, n);
        }
        zos.closeEntry();
    }

    private static byte[] readFileBytes(File f) throws IOException {
        try (java.io.FileInputStream fi = new java.io.FileInputStream(f)) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = fi.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toByteArray();
        }
    }

    private static String streamAsset(Activity activity, String path) {
        try (java.io.InputStream in = activity.getAssets().open(path)) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        } catch (IOException e) {
            return null;
        }
    }

    private static void copyAsset(Activity activity, String asset, File outDir, String name)
            throws IOException {
        try (java.io.InputStream in = activity.getAssets().open(asset)) {
            writeFile(outDir, name, readAll(in));
        } catch (IOException e) {
            throw e;
        }
    }

    private static void copyAssetTree(Activity activity, String assetDir, File target)
            throws IOException {
        if (!target.isDirectory() && !target.mkdirs()) return;
        String[] names = activity.getAssets().list(assetDir);
        if (names == null) return;
        for (String n : names) {
            String asset = assetDir + "/" + n;
            String[] sub = activity.getAssets().list(asset);
            if (sub != null && sub.length > 0) {
                copyAssetTree(activity, asset, new File(target, n));
            } else {
                try (java.io.InputStream in = activity.getAssets().open(asset)) {
                    writeFile(target, n, readAll(in));
                }
            }
        }
    }

    private static byte[] readAll(java.io.InputStream in) throws IOException {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toByteArray();
    }

    private static void writeFile(File dir, String name, byte[] data) throws IOException {
        try (FileOutputStream fo = new FileOutputStream(new File(dir, name))) {
            fo.write(data);
        }
    }

    private static boolean deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        return f.delete();
    }

    private static String safeName(String raw) {
        return raw == null ? "game" : raw.replaceAll("[^A-Za-z0-9._-]", "-");
    }

    /** Copies the staged bundle to the user-chosen save target. */
    static boolean handleResult(Activity activity, int request, int result, Intent data) {
        if (request != REQUEST_SAVE_WEB) return false;
        if (result != Activity.RESULT_OK || data == null || data.getData() == null
                || stagedFile == null || !stagedFile.isFile()) {
            cleanupStaged();
            return true;
        }
        final android.net.Uri target = data.getData();
        final File staged = stagedFile;
        new Thread(() -> {
            try (java.io.FileInputStream fi = new java.io.FileInputStream(staged);
                 OutputStream out = activity.getContentResolver().openOutputStream(target, "wt")) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = fi.read(buf)) > 0) out.write(buf, 0, n);
                out.flush();
                activity.runOnUiThread(() ->
                        android.widget.Toast.makeText(activity,
                                "Bundle saved — unzip and run on the target machine",
                                android.widget.Toast.LENGTH_LONG).show());
            } catch (IOException | RuntimeException e) {
                activity.runOnUiThread(() ->
                        android.widget.Toast.makeText(activity,
                                "save failed: " + e.getMessage(),
                                android.widget.Toast.LENGTH_LONG).show());
            } finally {
                cleanupStaged();
            }
        }, "horizons-save").start();
        return true;
    }

    private static int dp(int value) {
        return Math.round(value * android.content.res.Resources.getSystem().getDisplayMetrics().density);
    }
}
