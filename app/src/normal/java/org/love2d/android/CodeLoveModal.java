package org.love2d.android;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Arrays;

/** Editor-only dialogs using the same colors, spacing and corners as CodeLove. */
final class CodeLoveModal {
    interface PasswordAction {
        /** The recipient must clear the char[] once finished. */
        void onPassword(char[] secret);
    }

    private CodeLoveModal() {}

    static void message(Activity activity, String title, String detail, String label) {
        if (notReady(activity)) return;
        LinearLayout body = body(activity, title, detail);
        TextView okay = button(activity, label, true);
        LinearLayout.LayoutParams buttonParams =
                new LinearLayout.LayoutParams(-1, dp(activity, 46));
        buttonParams.topMargin = dp(activity, 20);
        body.addView(okay, buttonParams);
        Dialog dialog = show(activity, body);
        okay.setOnClickListener(v -> dialog.dismiss());
    }

    static void confirm(Activity activity, String title, String detail,
                        String label, Runnable onConfirm, Runnable onCancel) {
        if (notReady(activity)) return;
        confirm(activity, title, detail, label, activity.getString(R.string.cl_cancel), onConfirm, onCancel);
    }

    static void confirm(Activity activity, String title, String detail,
                        String label, String negativeLabel, Runnable onConfirm, Runnable onCancel) {
        if (notReady(activity) || onConfirm == null || onCancel == null) return;
        LinearLayout body = body(activity, title, detail);
        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        TextView cancel = button(activity, negativeLabel, false);
        TextView confirm = button(activity, label, true);
        LinearLayout.LayoutParams cancelParams =
                new LinearLayout.LayoutParams(0, dp(activity, 46), 1f);
        cancelParams.rightMargin = dp(activity, 10);
        actions.addView(cancel, cancelParams);
        actions.addView(confirm, new LinearLayout.LayoutParams(0, dp(activity, 46), 1f));
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(-1, -2);
        actionsParams.topMargin = dp(activity, 20);
        body.addView(actions, actionsParams);

        Dialog dialog = show(activity, body);
        dialog.setOnCancelListener(d -> onCancel.run());
        cancel.setOnClickListener(v -> dialog.cancel());
        confirm.setOnClickListener(v -> {
            dialog.dismiss();
            onConfirm.run();
        });
    }

    static void choose(Activity activity, String title, String detail,
                       String firstLabel, Runnable firstAction,
                       String secondLabel, Runnable secondAction) {
        if (notReady(activity)) return;
        LinearLayout body = body(activity, title, detail);
        TextView first = button(activity, firstLabel, true);
        TextView second = button(activity, secondLabel, false);
        TextView cancel = button(activity, activity.getString(R.string.cl_cancel), false);
        for (TextView view : new TextView[]{first, second, cancel}) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(activity, 46));
            params.topMargin = dp(activity, 10);
            body.addView(view, params);
        }
        Dialog dialog = show(activity, body);
        first.setOnClickListener(v -> { dialog.dismiss(); firstAction.run(); });
        second.setOnClickListener(v -> { dialog.dismiss(); secondAction.run(); });
        cancel.setOnClickListener(v -> dialog.dismiss());
    }

    // Keep the header and actions visible; only the release notes scroll.
    static Dialog updateOffer(Activity activity, String detail, String notes,
                              Runnable download, Runnable skip) {
        if (notReady(activity)) return null;
        android.graphics.Rect visible = new android.graphics.Rect();
        activity.getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
        android.util.DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
        int width = visible.width() > 0 ? visible.width() : metrics.widthPixels;
        int height = visible.height() > 0 ? visible.height() : metrics.heightPixels;
        boolean landscape = width > height;
        int dialogWidth = Math.min(Math.max(dp(activity, 1), width - dp(activity, 24)),
            dp(activity, landscape ? 640 : 440));
        int dialogHeight = Math.min(Math.max(dp(activity, 1), height - dp(activity, 24)),
            dp(activity, 540));
        LinearLayout body = body(activity, activity.getString(R.string.cl_update_available), detail);
        if (landscape) {
            body.setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 12));
            body.getChildAt(1).setPadding(0, dp(activity, 4), 0, 0);
        }

        TextView description = text(activity, "", 14, Workspace.COLOR_MUTED);
        description.setText(ReleaseNotes.format(notes));
        description.setLineSpacing(dp(activity, 2), 1f);
        description.setPadding(0, 0, dp(activity, 8), dp(activity, 4));
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.setFillViewport(false);
        scroll.addView(description, new android.widget.ScrollView.LayoutParams(-1, -2));
        LinearLayout.LayoutParams notesParams = new LinearLayout.LayoutParams(-1, 0, 1f);
        notesParams.topMargin = dp(activity, 10);
        notesParams.bottomMargin = dp(activity, 8);
        body.addView(scroll, notesParams);

        TextView first = button(activity, activity.getString(R.string.cl_update_download), true);
        TextView second = button(activity, activity.getString(R.string.cl_update_skip), false);
        TextView later = button(activity, activity.getString(R.string.cl_update_later), false);
        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        int index = 0;
        for (TextView view : new TextView[]{first, second, later}) {
            view.setPadding(dp(activity, 4), 0, dp(activity, 4), 0);
            view.setTextSize(landscape ? 13 : 15);
            LinearLayout.LayoutParams params = landscape
                ? new LinearLayout.LayoutParams(0, dp(activity, 48), 1f)
                : new LinearLayout.LayoutParams(-1, dp(activity, 44));
            if (index++ > 0) {
                if (landscape) params.leftMargin = dp(activity, 6);
                else params.topMargin = dp(activity, 6);
            }
            actions.addView(view, params);
        }
        body.addView(actions, new LinearLayout.LayoutParams(-1, -2));
        Dialog dialog = show(activity, body);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setGravity(Gravity.CENTER);
            window.setLayout(dialogWidth, dialogHeight);
        }
        first.setOnClickListener(v -> { dialog.dismiss(); download.run(); });
        second.setOnClickListener(v -> { dialog.dismiss(); skip.run(); });
        later.setOnClickListener(v -> dialog.dismiss());
        return dialog;
    }

    static Dialog updateProgress(Activity activity, TextView status, Runnable cancel) {
        LinearLayout body = body(activity, activity.getString(R.string.cl_update_download), "");
        status.setTextColor(Workspace.COLOR_MUTED);
        status.setTextSize(14);
        body.addView(status);
        TextView stop = button(activity, activity.getString(R.string.cl_cancel), false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(activity, 46));
        params.topMargin = dp(activity, 16);
        body.addView(stop, params);
        Dialog dialog = show(activity, body);
        dialog.setCancelable(false);
        stop.setOnClickListener(v -> { cancel.run(); dialog.dismiss(); });
        return dialog;
    }

    static Dialog progress(Activity activity, String title, String detail) {
        LinearLayout content = body(activity, title, detail);
        Dialog dialog = show(activity, content);
        dialog.setCancelable(false);
        return dialog;
    }

    /** A real stage indicator, not a fabricated percentage of signing/assembly work. */
    static final class ExportProgress {
        private final Activity activity;
        private final Dialog dialog;
        private final TextView description;
        private final android.view.View bar;
        private final TextView counter;
        private float fraction;
        private final boolean savingFile;
        private volatile int stageLabel;

        ExportProgress(Activity activity, int stage, boolean savingFile) {
            this(activity, stage, savingFile, false);
        }

        ExportProgress(Activity activity, int stage, boolean savingFile, boolean bundle) {
            this.activity = activity;
            LinearLayout content = body(activity,
                activity.getString(bundle ? R.string.cl_export_aab_title : R.string.cl_export_title),
                activity.getString(stage));
            description = (TextView) content.getChildAt(1);
            description.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
            this.savingFile = savingFile;
            stageLabel = stage;
            bar = new android.view.View(activity) {
                private final android.graphics.Paint paint =
                    new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

                @Override protected void onDraw(android.graphics.Canvas canvas) {
                    super.onDraw(canvas);
                    float radius = getHeight() / 2f;
                    paint.setColor(Workspace.COLOR_FIELD);
                    canvas.drawRoundRect(0, 0, getWidth(), getHeight(), radius, radius, paint);
                    float fill = getWidth() * fraction;
                    if (fill > 0) {
                        paint.setColor(Workspace.COLOR_FOLDER);
                        canvas.drawRoundRect(0, 0, fill, getHeight(), radius, radius, paint);
                    }
                }
            };
            bar.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(activity, 8));
            params.topMargin = dp(activity, 18);
            content.addView(bar, params);
            counter = text(activity, "", 12, Workspace.COLOR_MUTED);
            counter.setPadding(0, dp(activity, 10), 0, 0);
            content.addView(counter);
            counter.setText(savingFile
                ? activity.getString(R.string.cl_export_progress_copy, 0)
                : activity.getString(R.string.cl_export_progress_steps, 1, 4));
            dialog = show(activity, content);
            dialog.setCancelable(false);
        }

        int currentStage() { return stageLabel; }

        void stage(int label, int completed) {
            stageLabel = label;
            activity.runOnUiThread(() -> {
                if (!dialog.isShowing() || notReady(activity)) return;
                description.setText(label);
                if (savingFile) {
                    // Verification starts only after all bytes have been copied.
                    fraction = 1f;
                    counter.setText(activity.getString(R.string.cl_export_progress_copy, 100));
                } else {
                    int done = Math.max(0, Math.min(4, completed));
                    fraction = done / 4f;
                    counter.setText(activity.getString(R.string.cl_export_progress_steps,
                        Math.min(4, done + 1), 4));
                }
                bar.invalidate();
            });
        }

        void saving(int percent) {
            activity.runOnUiThread(() -> {
                if (!dialog.isShowing() || notReady(activity)) return;
                fraction = Math.max(0, Math.min(100, percent)) / 100f;
                bar.invalidate();
                counter.setText(activity.getString(R.string.cl_export_progress_copy, percent));
            });
        }

        void close() {
            activity.runOnUiThread(() -> {
                if (dialog.isShowing()) dialog.dismiss();
            });
        }
    }

    static void exportError(Activity activity, String detail) {
        exportError(activity, detail, false);
    }

    static void exportError(Activity activity, String detail, boolean bundle) {
        if (notReady(activity)) return;
        LinearLayout content = body(activity, activity.getString(bundle
            ? R.string.cl_export_aab_error_title : R.string.cl_export_error_title), detail);
        TextView copy = button(activity, activity.getString(R.string.cl_export_error_copy), true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(activity, 46));
        params.topMargin = dp(activity, 18);
        content.addView(copy, params);
        TextView close = button(activity, activity.getString(R.string.cl_close), false);
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(-1, dp(activity, 46));
        closeParams.topMargin = dp(activity, 8);
        content.addView(close, closeParams);
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.addView(content, new android.widget.FrameLayout.LayoutParams(-1, -2));
        scroll.setBackground(background(activity, Workspace.COLOR_PANEL, 18, false));
        scroll.setClipToOutline(true);
        Dialog dialog = show(activity, scroll);
        copy.setOnClickListener(v -> {
            android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
                activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Horizons-Lite", detail));
                // Android 13+ already provides clipboard confirmation.
                if (android.os.Build.VERSION.SDK_INT < 33) {
                    CodeLoveNotice.success(activity, R.string.cl_export_error_copied);
                }
            }
        });
        close.setOnClickListener(v -> dialog.dismiss());
    }

    static void password(Activity activity, String title, String detail,
                         String label, PasswordAction action) {
        if (notReady(activity) || action == null) return;
        LinearLayout body = body(activity, title, detail);
        EditText field = new EditText(activity);
        field.setSingleLine(true);
        field.setTextSize(15);
        field.setTextColor(Workspace.COLOR_TEXT);
        field.setHintTextColor(Workspace.COLOR_MUTED);
        field.setHint(activity.getString(R.string.cl_locale_sign_51));
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setPadding(dp(activity, 14), 0, dp(activity, 14), 0);
        field.setBackground(background(activity, Workspace.COLOR_FIELD, 12, true));
        LinearLayout.LayoutParams fieldParams =
                new LinearLayout.LayoutParams(-1, dp(activity, 52));
        fieldParams.topMargin = dp(activity, 14);
        body.addView(field, fieldParams);

        TextView error = text(activity, "", 12, Workspace.COLOR_DANGER);
        LinearLayout.LayoutParams errorParams = new LinearLayout.LayoutParams(-1, -2);
        errorParams.topMargin = dp(activity, 8);
        body.addView(error, errorParams);

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        TextView cancel = button(activity, activity.getString(R.string.cl_cancel), false);
        TextView confirm = button(activity, label, true);
        LinearLayout.LayoutParams cancelParams =
                new LinearLayout.LayoutParams(0, dp(activity, 46), 1f);
        cancelParams.rightMargin = dp(activity, 10);
        actions.addView(cancel, cancelParams);
        actions.addView(confirm, new LinearLayout.LayoutParams(0, dp(activity, 46), 1f));
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(-1, -2);
        actionsParams.topMargin = dp(activity, 16);
        body.addView(actions, actionsParams);
        Dialog dialog = show(activity, body);

        cancel.setOnClickListener(v -> { field.setText(""); dialog.dismiss(); });
        confirm.setOnClickListener(v -> {
            char[] secret = field.getText().toString().toCharArray();
            if (secret.length == 0) {
                error.setText(activity.getString(R.string.cl_locale_sign_52));
                Arrays.fill(secret, '\0');
                return;
            }
            field.setText("");
            dialog.dismiss();
            try {
                action.onPassword(secret);
            } catch (RuntimeException ex) {
                Arrays.fill(secret, '\0');
                throw ex;
            }
        });
    }

    /** Themed checkbox row with the CodeLove check mark (node editor options). */
    static CheckBox checkboxRow(Activity activity, LinearLayout body, int label,
                                boolean enabled) {
        return checkboxRow(activity, body, activity.getString(label), enabled, null);
    }

    static CheckBox checkboxRow(Activity activity, LinearLayout body, String label,
                                boolean enabled, Runnable onChange) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(activity, 44));
        CheckBox check = new CheckBox(activity);
        check.setButtonDrawable(android.R.color.transparent);
        check.setPadding(0, 0, 0, 0);
        check.setMinWidth(0);
        check.setMinHeight(0);
        check.setContentDescription(label);
        GradientDrawable background = background(activity, Color.TRANSPARENT, 4, false);
        background.setStroke(Math.max(1, dp(activity, 1)), Workspace.COLOR_FOLDER);
        check.setBackground(background);
        FrameLayout frame = new FrameLayout(activity);
        frame.addView(check, new FrameLayout.LayoutParams(-1, -1));
        WorkspaceIconView mark = new WorkspaceIconView(activity, WorkspaceIconView.CHECK,
            Workspace.COLOR_ACCENT_TEXT);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        frame.addView(mark, new FrameLayout.LayoutParams(dp(activity, 16), dp(activity, 16),
            Gravity.CENTER));
        Runnable refresh = () -> {
            background.setColor(check.isChecked() ? Workspace.COLOR_FOLDER : Color.TRANSPARENT);
            mark.setVisibility(check.isChecked() ? View.VISIBLE : View.INVISIBLE);
        };
        check.setChecked(enabled);
        check.setOnCheckedChangeListener((button, checked) -> {
            refresh.run();
            if (onChange != null) onChange.run();
        });
        refresh.run();
        LinearLayout.LayoutParams checkParams =
            new LinearLayout.LayoutParams(dp(activity, 22), dp(activity, 22));
        checkParams.rightMargin = dp(activity, 12);
        row.addView(frame, checkParams);
        TextView text = new TextView(activity);
        text.setText(label);
        text.setTextSize(15);
        text.setTextColor(Workspace.COLOR_TEXT);
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1f));
        row.setOnClickListener(v -> check.setChecked(!check.isChecked()));
        row.setFocusable(true);
        body.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return check;
    }

    private static boolean notReady(Activity activity) {
        return activity == null || activity.isDestroyed() || activity.isFinishing();
    }

    private static LinearLayout body(Activity activity, String title, String detail) {
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(activity, 20), dp(activity, 22),
                dp(activity, 20), dp(activity, 20));
        body.setBackground(background(activity, Workspace.COLOR_PANEL, 18, false));
        body.setClipToOutline(true);
        TextView heading = text(activity, title, 20, Workspace.COLOR_TEXT);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        body.addView(heading);
        TextView description = text(activity, detail, 14, Workspace.COLOR_MUTED);
        description.setLineSpacing(dp(activity, 2), 1f);
        description.setPadding(0, dp(activity, 12), 0, 0);
        body.addView(description);
        return body;
    }

    private static Dialog show(Activity activity, android.view.View content) {
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        dialog.setContentView(content);
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0.65f);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            int width = activity.getResources().getDisplayMetrics().widthPixels;
            window.setLayout(Math.min(width - dp(activity, 32), dp(activity, 440)),
                    WindowManager.LayoutParams.WRAP_CONTENT);
        }
        return dialog;
    }

    private static TextView button(Activity activity, String name, boolean primary) {
        TextView view = text(activity, name, 15,
                primary ? Workspace.COLOR_ACCENT_TEXT : Workspace.COLOR_TEXT);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setGravity(Gravity.CENTER);
        view.setBackground(background(activity,
                primary ? Workspace.COLOR_FOLDER : Workspace.COLOR_FIELD, 12, !primary));
        view.setClickable(true);
        view.setFocusable(true);
        return view;
    }

    private static TextView text(Activity activity, String value, int size, int color) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(size);
        return view;
    }

    private static GradientDrawable background(Activity activity, int color,
                                               int radius, boolean border) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(activity, radius));
        if (border) bg.setStroke(Math.max(1, dp(activity, 1)), Workspace.COLOR_BORDER);
        return bg;
    }

    private static int dp(Activity activity, float size) {
        return Math.round(size * activity.getResources().getDisplayMetrics().density);
    }
}
