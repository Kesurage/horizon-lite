package org.love2d.android;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.UUID;

/**
 * Offline APK export coordinator for the editor flavor.
 * Builds and signs in private cache, then saves through SAF; never changes
 * the project files, retains passwords, or invokes Gradle/network services.
 */
final class GameExportApk {
    static final int REQUEST_SAVE_APK = 4107;
    private static final int REQUEST_INSTALL_PERMISSION = 4108;
    // Only the user's explicitly chosen, already verified destination is retained
    // while Android displays its unknown-source permission screen.
    private static Uri pendingInstall;
    private static final String TAG = "CodeLoveApkExport";
    private static final Object LOCK = new Object();
    private static boolean busy;
    private static Activity owner;
    private static File stagedApk;

    private GameExportApk() {}

    static void prepare(Activity activity, DirectSafStorage storage,
                        String name, String packageName, String versionName,
                        int versionCode, Uri iconUri, String architecture,
                        int orientation, int permissions, int renderer, boolean bundle) {
        if (activity == null || storage == null || activity.isFinishing()) return;
        final OfflineApkIdentity identity;
        final File signingKey;
        try {
            if (!OfflineGameApk.isSupportedArchitecture(architecture)
                    || !OfflineBinaryManifest.validGameOptions(orientation, permissions)
                    || !OfflineBinaryManifest.validRenderer(renderer)) {
                throw new IOException("Invalid Android export options");
            }
            identity = OfflineApkIdentity.create(packageName, name, versionName, versionCode);
            if (bundle && versionCode > 2100000000) throw new IOException("Invalid AAB version code");
            String keyId = GameSigningKeyManager.projectIdForPackage(identity.packageName);
            signingKey = GameSigningKeyManager.privateKeyFile(activity, keyId);
            if (!signingKey.isFile()) {
                notifyUser(activity, R.string.cl_locale_sign_43);
                return;
            }
        } catch (GeneralSecurityException | IOException e) {
            reportError(activity, R.string.cl_export_stage_validate, e, bundle);
            return;
        }
        synchronized (LOCK) {
            if (busy) {
                notifyUser(activity, R.string.cl_locale_sign_44);
                return;
            }
        }
        CodeLoveModal.password(activity, activity.getString(bundle ? R.string.cl_export_generate_aab : R.string.cl_locale_export_10),
                activity.getString(R.string.cl_locale_sign_45),
                activity.getString(R.string.cl_locale_sign_46), password -> {
                    synchronized (LOCK) {
                        if (busy) {
                            Arrays.fill(password, '\0');
                            notifyUser(activity, R.string.cl_locale_sign_44);
                            return;
                        }
                        busy = true;
                        owner = activity;
                        stagedApk = null;
                    }
                    if (activity.isDestroyed() || activity.isFinishing()) {
                        Arrays.fill(password, '\0');
                        finish(activity, null);
                        return;
                    }
                    CodeLoveModal.ExportProgress progress = new CodeLoveModal.ExportProgress(
                        activity, R.string.cl_export_stage_archive, false, bundle);
                    new Thread(() -> build(activity, storage, identity, iconUri,
                            signingKey, password, architecture, orientation, permissions, renderer, progress, bundle),
                            "CodeLove-ApkExport").start();
                });
    }

    private static void build(Activity activity, DirectSafStorage storage,
                              OfflineApkIdentity identity, Uri iconUri,
                              File signingKey, char[] password, String architecture,
                              int orientation, int permissions, int renderer,
                              CodeLoveModal.ExportProgress progress, boolean bundle) {
        // Older versions placed unsigned APKs directly in the cache root.
        // This worker owns the APK/AAB export lock; only its exact old
        // temporary-file prefix is eligible for migration cleanup.
        File[] legacy = activity.getCacheDir().listFiles();
        if (legacy != null) for (File entry : legacy) {
            if (entry.isFile() && entry.getName().startsWith("codelove-unsigned-")
                    && entry.getName().endsWith(".apk")) entry.delete();
        }
        File love = null;
        File apk = null;
        try {
            File folder = new File(activity.getCacheDir(), "codelove-apk-export");
            if (!folder.isDirectory() && !folder.mkdirs()) {
                throw new IOException("Cannot create temporary export folder");
            }
            // Clean abandoned exports from earlier interrupted app processes.
            File[] leftovers = folder.listFiles();
            if (leftovers != null) for (File entry : leftovers) {
                if (entry.isFile() && (entry.getName().endsWith(".apk")
                        || entry.getName().endsWith(".love") || entry.getName().endsWith(".aab")
                        || (entry.getName().startsWith("aab-overlay-") && entry.getName().endsWith(".zip")))) entry.delete();
            }
            love = File.createTempFile("game-", ".love", folder);
            try (FileOutputStream output = new FileOutputStream(love)) {
                GameExportArchive.write(activity, storage, output);
                output.getFD().sync();
            }
            apk = new File(folder, "game-" + UUID.randomUUID() + (bundle ? ".aab" : ".apk"));
            progress.stage(R.string.cl_export_stage_runtime, 1);
            int signStage = bundle ? R.string.cl_export_aab_stage_sign : R.string.cl_export_stage_sign;
            if (bundle) {
                OfflineAabExportPipeline.export(activity, love, apk, signingKey, password,
                    identity, iconUri, orientation, permissions, renderer,
                    () -> progress.stage(R.string.cl_export_aab_stage_assembly, 2),
                    () -> progress.stage(signStage, 3));
            } else {
                OfflineApkExportPipeline.export(activity, love, apk,
                    signingKey, password, null, identity, iconUri, architecture, orientation, permissions, renderer,
                    () -> progress.stage(R.string.cl_export_stage_assembly, 2),
                    () -> progress.stage(signStage, 3));
            }
            File ready = apk;
            activity.runOnUiThread(() -> {
                progress.stage(signStage, 4);
                progress.close();
                if (!isCurrentOwner(activity) || activity.isDestroyed() || activity.isFinishing()) {
                    finish(activity, ready);
                    return;
                }
                synchronized (LOCK) { stagedApk = ready; }
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType(bundle ? "application/octet-stream" : "application/vnd.android.package-archive");
                String suffix = bundle || "universal".equals(architecture) ? "" : "-" + architecture;
                intent.putExtra(Intent.EXTRA_TITLE, safeFileName(identity.displayName) + suffix + (bundle ? ".aab" : ".apk"));
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                try {
                    activity.startActivityForResult(intent, REQUEST_SAVE_APK);
                } catch (RuntimeException e) {
                    finish(activity, ready);
                    reportError(activity, R.string.cl_export_stage_destination, e, bundle);
                }
            });
        } catch (Exception e) {
            if (apk != null) apk.delete();
            int failedStage = progress.currentStage();
            activity.runOnUiThread(() -> {
                progress.close();
                finish(activity, null);
                reportError(activity, failedStage, e, bundle);
            });
        } finally {
            Arrays.fill(password, '\0');
            if (love != null) love.delete();
        }
    }

    static boolean handleResult(Activity activity, int request, int result, Intent data) {
        if (request == REQUEST_INSTALL_PERMISSION) {
            Uri uri = pendingInstall;
            pendingInstall = null;
            if (uri != null && !activity.isDestroyed() && !activity.isFinishing()) {
                try {
                    if (android.os.Build.VERSION.SDK_INT < 26
                            || activity.getPackageManager().canRequestPackageInstalls()) {
                        openInstaller(activity, uri);
                    } else {
                        CodeLoveNotice.show(activity, R.string.cl_export_install_manual);
                    }
                } catch (RuntimeException error) {
                    reportError(activity, R.string.cl_export_stage_install, error);
                }
            }
            return true;
        }
        if (request != REQUEST_SAVE_APK) return false;
        final File ready;
        synchronized (LOCK) {
            if (!busy) return true;
            if (owner != activity) {
                if (owner != null && !owner.isDestroyed() && !owner.isFinishing()) {
                    return true;
                }
                owner = activity;
            }
            ready = stagedApk;
            stagedApk = null;
        }
        if (ready == null || result != Activity.RESULT_OK || data == null
                || data.getData() == null
                || !"content".equals(data.getData().getScheme())) {
            finish(activity, ready);
            return true;
        }
        final Uri destination = data.getData();
        final boolean bundle = ready.getName().endsWith(".aab");
        if (activity.isFinishing() || activity.isDestroyed()) {
            finish(activity, ready);
            return true;
        }
        CodeLoveModal.ExportProgress progress = new CodeLoveModal.ExportProgress(
            activity, bundle ? R.string.cl_export_aab_stage_save : R.string.cl_export_stage_save, true, bundle);
        new Thread(() -> {
            boolean successful = false;
            Exception failure = null;
            try (FileInputStream input = new FileInputStream(ready)) {
                OutputStream stream = activity.getContentResolver()
                        .openOutputStream(destination, "wt");
                if (stream == null) throw new IOException("Cannot open APK destination");
                try (OutputStream output = stream) {
                    byte[] buffer = new byte[32768];
                    int n, previous = -1;
                    long copied = 0, total = ready.length();
                    while ((n = input.read(buffer)) != -1) {
                        if (n > 0) {
                            output.write(buffer, 0, n);
                            copied += n;
                            int percent = total > 0 ? (int) Math.min(100, copied * 100 / total) : 0;
                            if (percent != previous) {
                                previous = percent;
                                progress.saving(percent);
                            }
                        }
                    }
                    output.flush();
                }
                progress.stage(bundle ? R.string.cl_export_aab_stage_verify : R.string.cl_export_stage_verify, 4);
                ExportDocumentVerification.verify(activity.getContentResolver(), destination, ready);
                successful = true;
            } catch (IOException | RuntimeException e) {
                failure = e;
                try {
                    if (DocumentsContract.isDocumentUri(activity, destination)) {
                        DocumentsContract.deleteDocument(activity.getContentResolver(), destination);
                    }
                } catch (Exception cleanup) {
                    Log.w(TAG, "Could not remove incomplete APK: " + cleanup.getClass().getSimpleName());
                }
            } finally {
                boolean ok = successful;
                Exception error = failure;
                int failedStage = progress.currentStage();
                finish(activity, ready);
                activity.runOnUiThread(() -> {
                    progress.close();
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (ok && bundle) {
                        CodeLoveNotice.success(activity, R.string.cl_export_aab_saved);
                    } else if (ok) {
                        CodeLoveModal.confirm(activity,
                            activity.getString(R.string.cl_export_success_title),
                            activity.getString(R.string.cl_export_success_install),
                            activity.getString(R.string.cl_export_install),
                            activity.getString(R.string.cl_close),
                            () -> requestInstall(activity, destination), () -> {});
                    } else {
                        reportError(activity, failedStage, error, bundle);
                    }
                });
            }
        }, "CodeLove-ApkSave").start();
        return true;
    }

    private static void requestInstall(Activity activity, Uri uri) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26
                    && !activity.getPackageManager().canRequestPackageInstalls()) {
                CodeLoveModal.confirm(activity, activity.getString(R.string.cl_export_install),
                    activity.getString(R.string.cl_export_install_permission),
                    activity.getString(R.string.cl_export_install_settings), () -> {
                        pendingInstall = uri;
                        try {
                            activity.startActivityForResult(new Intent(
                                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + activity.getPackageName())), REQUEST_INSTALL_PERMISSION);
                        } catch (RuntimeException error) {
                            pendingInstall = null;
                            reportError(activity, R.string.cl_export_stage_install, error);
                        }
                    }, () -> {});
                return;
            }
            openInstaller(activity, uri);
        } catch (RuntimeException error) {
            reportError(activity, R.string.cl_export_stage_install, error);
        }
    }

    private static void openInstaller(Activity activity, Uri uri) {
        // Use the verified SAF document itself. No broad file-provider path,
        // extra cache copy, silent installation or persistable URI grant.
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(android.content.ClipData.newRawUri("APK", uri));
        try {
            activity.startActivity(intent);
        } catch (RuntimeException error) {
            reportError(activity, R.string.cl_export_stage_install, error);
        }
    }

    private static void reportError(Activity activity, int stage, Exception error) {
        reportError(activity, stage, error, false);
    }

    private static void reportError(Activity activity, int stage, Exception error, boolean bundle) {
        String type = error == null ? "Unknown" : error.getClass().getSimpleName();
        Log.w(TAG, "Export stage " + stage + ": " + type);
        if (activity.isFinishing() || activity.isDestroyed()) return;
        int hint = bundle ? R.string.cl_export_aab_error_assembly : R.string.cl_export_error_assembly;
        if (error instanceof OfflineApkSigner.SigningKeyReadException
                || error instanceof OfflineAabSigner.SigningKeyReadException) {
            hint = R.string.cl_export_error_key;
        } else if (error instanceof GameExportArchive.SigningMaterialException) {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            CodeLoveNotice.error(activity, activity.getString(R.string.cl_export_signing_material,
                    ((GameExportArchive.SigningMaterialException) error).filename));
            return;
        } else if (stage == R.string.cl_export_stage_validate) {
            hint = R.string.cl_export_error_validate;
        } else if (stage == R.string.cl_export_stage_archive) {
            hint = R.string.cl_export_error_archive;
        } else if (stage == R.string.cl_export_stage_runtime) {
            hint = R.string.cl_export_error_runtime;
        } else if (stage == R.string.cl_export_stage_sign || stage == R.string.cl_export_aab_stage_sign) {
            hint = bundle ? R.string.cl_export_aab_error_sign : R.string.cl_export_error_sign;
        } else if (stage == R.string.cl_export_stage_destination
                || stage == R.string.cl_export_stage_save || stage == R.string.cl_export_stage_verify
                || stage == R.string.cl_export_aab_stage_save || stage == R.string.cl_export_aab_stage_verify) {
            hint = bundle ? R.string.cl_export_aab_error_save : R.string.cl_export_error_save;
        } else if (stage == R.string.cl_export_stage_install) {
            hint = R.string.cl_export_install_manual;
        }
        // Deliberately omit exception messages, stack traces, paths, key aliases,
        // certificate details and user-entered passwords from the copyable report.
        String detail = activity.getString(hint) + "\n\n"
            + activity.getString(R.string.cl_export_error_stage, activity.getString(stage)) + "\n"
            + activity.getString(R.string.cl_export_error_type, type) + "\n"
            + "Horizon-Lite " + BuildConfig.VERSION_NAME;
        CodeLoveModal.exportError(activity, detail, bundle);
    }

    private static boolean isCurrentOwner(Activity activity) {
        synchronized (LOCK) { return busy && owner == activity; }
    }

    private static void finish(Activity activity, File ready) {
        if (ready != null) ready.delete();
        synchronized (LOCK) {
            if (owner == activity) {
                busy = false;
                stagedApk = null;
                owner = null;
            }
        }
    }

    private static String safeFileName(String name) {
        String safe = name.trim().replaceAll("[^\\p{L}\\p{N}._ -]", "_");
        if (safe.isEmpty() || ".".equals(safe) || "..".equals(safe)) safe = "game";
        return safe.length() > 64 ? safe.substring(0, 64).trim() : safe;
    }

    private static void notifyUser(Activity activity, int message) {
        if (message == R.string.cl_locale_sign_49) CodeLoveNotice.success(activity, message);
        else if (message == R.string.cl_locale_sign_44 || message == R.string.cl_locale_sign_47
                || message == R.string.cl_locale_sign_43) CodeLoveNotice.show(activity, message);
        else CodeLoveNotice.error(activity, message);
    }
}
