package org.love2d.android;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.OutputStream;
import java.util.Arrays;
import java.util.List;

/**
 * v1.3.0 KEY BANK browser: every signing key Horizons knows about, one
 * screen. Answers the user's ask — "a backup bank where we can put save
 * keys and identify which key it is for whenever we create a key".
 *
 * Rows come from GameSigningKeyRegistry (created/restored keys, with the
 * game's application id + fingerprint + expiry). Per row: re-enter the
 * password → export the .p12 to SAF (any destination: Drive, any cloud,
 * local Downloads — the BANK is wherever the user puts the backup).
 * Importing a .p12 stays in the per-game key dialog (it needs the target
 * game's application id; the export dialog flow already does that).
 *
 * No passwords are stored — exports re-verify the password against the
 * key itself (GameSigningKeyStore.inspect) before writing anything.
 */
final class GameSigningKeyBankUi {
    /** v1.3.0: UNIQUE code — 4107 is already GameExportApk.REQUEST_SAVE_APK
     *  (the collision would silently route the bank's picker result into
     *  the APK export flow and corrupt its busy/staged state). */
    private static final int REQUEST_BANK_EXPORT = 4115;
    private static String pendingProject;
    private static String pendingAppId;
    private static char[] pendingPassword;

    private GameSigningKeyBankUi() {}

    /** v1.3.1: crash surface guard — the bank dialog is reached from the
     *  signing dialog; a resource/theme failure there must never kill the
     *  app. Record what happened so the user can see WHY instead of a
     *  silent restart. */
    static void show(Activity activity) {
        try {
            showImpl(activity);
        } catch (Throwable t) {
            CrashNote.record(activity, "key-bank open", t);
        }
    }

    private static void showImpl(Activity activity) {
        final float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding((int)(20*density), (int)(20*density),
            (int)(20*density), (int)(14*density));

        TextView heading = text(activity, activity.getString(R.string.cl_sign_bank_1),
            20, Workspace.COLOR_TEXT);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(heading);
        TextView intro = text(activity, activity.getString(R.string.cl_sign_bank_2),
            13, Workspace.COLOR_MUTED);
        intro.setPadding(0, (int)(8*density), 0, (int)(12*density));
        panel.addView(intro);

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        List<GameSigningKeyRegistry.Entry> entries =
            GameSigningKeyRegistry.list(activity);
        if (entries.isEmpty()) {
            TextView empty = text(activity, activity.getString(R.string.cl_sign_bank_3),
                13, Workspace.COLOR_MUTED);
            empty.setPadding(0, (int)(10*density), 0, (int)(10*density));
            list.addView(empty);
        } else {
            for (final GameSigningKeyRegistry.Entry e : entries) {
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.VERTICAL);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Workspace.COLOR_PANEL);
                bg.setStroke(Math.max(1, (int)density), Workspace.COLOR_BORDER);
                bg.setCornerRadius(12*density);
                row.setBackground(bg);
                row.setPadding((int)(14*density), (int)(12*density),
                    (int)(14*density), (int)(12*density));
                TextView appId = text(activity, e.applicationId, 15, Workspace.COLOR_TEXT);
                appId.setTypeface(Typeface.DEFAULT_BOLD);
                row.addView(appId);
                TextView meta = text(activity, GameSigningKeyRegistry.describe(e),
                    12, Workspace.COLOR_MUTED);
                meta.setPadding(0, (int)(4*density), 0, (int)(6*density));
                row.addView(meta);
                TextView export = text(activity,
                    activity.getString(R.string.cl_sign_bank_4), 13,
                    Workspace.COLOR_ACCENT_TEXT);
                export.setGravity(Gravity.CENTER);
                GradientDrawable btn = new GradientDrawable();
                btn.setColor(Workspace.COLOR_FOLDER);
                btn.setCornerRadius(10*density);
                export.setBackground(btn);
                export.setPadding(0, (int)(10*density), 0, (int)(10*density));
                row.addView(export, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, (int)(40*density)));
                export.setOnClickListener(v -> {
                    pendingProject = e.projectId;
                    pendingAppId = e.applicationId;
                    askPasswordThenExport(activity, e.projectId, e.applicationId);
                });
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rp.bottomMargin = (int)(10*density);
                list.addView(row, rp);
            }
        }

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(list);
        panel.addView(scroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (int)(300*density)));

        TextView cancel = text(activity, activity.getString(R.string.cl_cancel),
            15, Workspace.COLOR_FOLDER);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(0, (int)(10*density), 0, (int)(4*density));
        panel.addView(cancel);
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        cancel.setOnClickListener(v -> dialog.dismiss());
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(Workspace.COLOR_PANEL);
        panelBg.setCornerRadius(18*density);
        panel.setBackground(panelBg);
        dialog.setContentView(panel);
        dialog.show();
    }

    /** password prompt → verify against the real key → SAF picker. */
    private static void askPasswordThenExport(Activity activity,
                                              final String projectId,
                                              final String applicationId) {
        final float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding((int)(20*density), (int)(20*density),
            (int)(20*density), (int)(12*density));
        TextView title = text(activity, activity.getString(R.string.cl_sign_bank_5,
            applicationId), 16, Workspace.COLOR_TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(title);
        final android.widget.EditText field = new android.widget.EditText(activity);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setHint(activity.getString(R.string.cl_locale_sign_51));
        field.setTextSize(14);
        panel.addView(field, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (int)(46*density)));
        final TextView error = text(activity, "", 12, 0xFFFFA6A6);
        error.setPadding(0, (int)(6*density), 0, 0);
        panel.addView(error);
        TextView go = text(activity, activity.getString(R.string.cl_sign_bank_4),
            15, Workspace.COLOR_ACCENT_TEXT);
        go.setTypeface(Typeface.DEFAULT_BOLD);
        go.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Workspace.COLOR_FOLDER);
        bg.setCornerRadius(12*density);
        go.setBackground(bg);
        panel.addView(go, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (int)(46*density)));
        TextView cancel = text(activity, activity.getString(R.string.cl_cancel),
            15, Workspace.COLOR_FOLDER);
        cancel.setGravity(Gravity.CENTER);
        panel.addView(cancel, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (int)(40*density)));
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        cancel.setOnClickListener(v -> dialog.dismiss());
        go.setOnClickListener(v -> {
            final char[] password = field.getText().toString().toCharArray();
            field.setText("");
            // verify BEFORE opening the picker: a wrong password must never
            // produce a zero-byte placeholder in the user's cloud
            new Thread(() -> {
                try {
                    GameSigningKeyManager.inspect(activity, projectId, password);
                    synchronized (GameSigningKeyBankUi.class) {
                        pendingPassword = password;
                    }
                    activity.runOnUiThread(() -> {
                        if (activity.isFinishing() || activity.isDestroyed()) {
                            synchronized (GameSigningKeyBankUi.class) {
                                if (pendingPassword == password) pendingPassword = null;
                            }
                            Arrays.fill(password, '\0');
                            return;
                        }
                        dialog.dismiss();
                        try {
                            Intent intent = GameSigningKeySaf.createBackupDocumentIntent(applicationId);
                            activity.startActivityForResult(intent, REQUEST_BANK_EXPORT);
                        } catch (RuntimeException e) {
                            synchronized (GameSigningKeyBankUi.class) {
                                if (pendingPassword == password) pendingPassword = null;
                            }
                            Arrays.fill(password, '\0');
                            CodeLoveNotice.error(activity, R.string.cl_locale_sign_48);
                        }
                    });
                } catch (Exception e) {
                    Arrays.fill(password, '\0');
                    activity.runOnUiThread(() -> error.setText(
                        activity.getString(R.string.cl_locale_sign_58)));
                }
            }, "CodeLove-KeyBankVerify").start();
        });
        dialog.setContentView(panel);
        dialog.show();
    }

    /** Export flow result handler — Workspace.handleActivityResult calls this
     *  for 4107 (the password travels in the class's pending field). */
    static boolean handleBankExportResult(Activity activity, int request, int result,
                                           Intent data) {
        if (request != REQUEST_BANK_EXPORT) return false;
        final String projectId, appId;
        final char[] password;
        synchronized (GameSigningKeyBankUi.class) {
            projectId = pendingProject;
            appId = pendingAppId;
            password = pendingPassword;
            pendingProject = null;
            pendingAppId = null;
            pendingPassword = null;
        }
        if (projectId == null || appId == null || password == null) return true;
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) {
            Arrays.fill(password, '\0');
            return true;
        }
        final Uri uri = data.getData();
        new Thread(() -> {
            try (OutputStream out = activity.getContentResolver().openOutputStream(uri, "w")) {
                if (out == null) throw new java.io.IOException("no stream");
                GameSigningKeyManager.backup(activity, projectId, password, out);
                activity.runOnUiThread(() ->
                    CodeLoveNotice.success(activity, R.string.cl_locale_sign_41));
            } catch (Exception e) {
                android.util.Log.w("CodeLove", "Key bank export failed", e);
                activity.runOnUiThread(() ->
                    CodeLoveNotice.error(activity, R.string.cl_locale_sign_61));
            } finally {
                Arrays.fill(password, '\0');
            }
        }, "CodeLove-KeyBankExport").start();
        return true;
    }

    private static TextView text(Activity activity, String s, int size, int color) {
        TextView v = new TextView(activity);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }
}
