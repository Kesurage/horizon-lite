package org.love2d.android;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.FrameLayout;
import android.widget.ArrayAdapter;
import android.widget.ListPopupWindow;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.view.View;

import java.util.regex.Pattern;

/**
 * Android game-export configuration UI for the CodeLove editor.
 * Delegates packaging and signing to the offline export coordinator.
 */
final class GameExportDialog {
    interface PrepareListener {
        void onPrepare(String name);
    }

    interface ExportAndroidListener {
        void onExport(String name, String packageName, String versionName,
                      int versionCode, Uri icon, String architecture, int orientation, int permissions, int renderer, boolean bundle);
    }

    static final int REQUEST_ICON = 4103;
    private static final String PREFS = "codelove_game_export";
    private static final Pattern PACKAGE = Pattern.compile(
        "[a-zA-Z_][a-zA-Z0-9_]*(\\.[a-zA-Z_][a-zA-Z0-9_]*)+");

    private GameExportDialog() {}

    static boolean handleIconResult(Activity activity, int request, int result, Intent data) {
        if (request != REQUEST_ICON) return false;
        SharedPreferences preferences = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String key = preferences.getString("pending_icon_key", "");
        // Clear even on cancellation; never reuse a stale pending picker request.
        preferences.edit().remove("pending_icon_key").apply();
        if (result != Activity.RESULT_OK || data == null || data.getData() == null
                || key.isEmpty()) return true;
        Uri uri = data.getData();
        if (!"content".equals(uri.getScheme())) return true;
        try {
            int flags = data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION;
            if (flags != 0) activity.getContentResolver().takePersistableUriPermission(uri, flags);
            preferences.edit().putString(key + "icon", uri.toString()).apply();
            CodeLoveNotice.success(activity, R.string.cl_export_icon_selected);
        } catch (SecurityException ex) {
            CodeLoveNotice.error(activity, R.string.cl_export_icon_failed);
        }
        return true;
    }

    static void show(Activity activity, String projectId, String projectName,
                     DirectSafStorage storage, PrepareListener onPrepareLove,
                     ExportAndroidListener onExport) {
        if (activity.isFinishing() || activity.isDestroyed()) return;

        // Match the workspace orientation chooser, not the Android settings form.
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable background = new GradientDrawable();
        background.setColor(Workspace.COLOR_PANEL);
        background.setCornerRadius(dp(activity, 18));
        panel.setBackground(background);
        panel.setClipToOutline(true);

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(activity, 20), dp(activity, 18), dp(activity, 20), dp(activity, 12));
        TextView brand = new TextView(activity);
        brand.setText("HORIZON-LITE");
        brand.setTextColor(Workspace.COLOR_FOLDER);
        brand.setTextSize(11);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setLetterSpacing(0.10f);
        header.addView(brand);

        TextView heading = new TextView(activity);
        heading.setText(R.string.cl_export_choose_format);
        heading.setTextColor(Workspace.COLOR_TEXT);
        heading.setTextSize(20);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(-1, -2);
        headingParams.setMargins(0, dp(activity, 5), 0, dp(activity, 5));
        header.addView(heading, headingParams);

        TextView explanation = new TextView(activity);
        explanation.setText(R.string.cl_export_choose_format_detail);
        explanation.setTextColor(Workspace.COLOR_MUTED);
        explanation.setTextSize(13);
        header.addView(explanation);
        panel.addView(header, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout options = new LinearLayout(activity);
        options.setOrientation(LinearLayout.VERTICAL);
        options.setPadding(dp(activity, 20), dp(activity, 4), dp(activity, 20), dp(activity, 4));
        Dialog chooser = new CodeLoveNotice.HostDialog(activity);
        addFormat(activity, options, R.string.cl_export_format_love, R.string.cl_export_format_love_detail,
            "love", () -> {
                chooser.dismiss();
                if (onPrepareLove != null) onPrepareLove.onPrepare(projectName);
            });
        addFormat(activity, options, R.string.cl_export_format_apk, R.string.cl_export_format_apk_detail,
            "apk", () -> {
                chooser.dismiss();
                showAndroid(activity, projectId, projectName, storage, false, onExport);
            });
        addFormat(activity, options, R.string.cl_export_format_aab, R.string.cl_export_format_aab_detail,
            "aab", () -> {
                chooser.dismiss();
                showAndroid(activity, projectId, projectName, storage, true, onExport);
            });
        // Cross-platform targets: PC, Linux, Web (offline) — macOS/iOS held.
        addOtherPlatforms(activity, options, storage, chooser, projectName);

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(options, new ScrollView.LayoutParams(-1, -2));
        // Wrap naturally when space permits. Weight lets only this region shrink
        // when Android constrains the dialog height in landscape or split screen.
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1f));

        LinearLayout footer = new LinearLayout(activity);
        footer.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        footer.setPadding(dp(activity, 20), dp(activity, 10), dp(activity, 20), dp(activity, 16));
        TextView cancel = new TextView(activity);
        cancel.setText(R.string.cl_cancel);
        cancel.setTextColor(Workspace.COLOR_MUTED);
        cancel.setTextSize(13);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(activity, 16), dp(activity, 10), dp(activity, 16), dp(activity, 10));
        GradientDrawable cancelBackground = new GradientDrawable();
        cancelBackground.setColor(Workspace.COLOR_FIELD);
        cancelBackground.setCornerRadius(dp(activity, 10));
        cancel.setBackground(cancelBackground);
        cancel.setClickable(true);
        cancel.setFocusable(true);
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
            int availableWidth = activity.getResources().getDisplayMetrics().widthPixels - dp(activity, 40);
            window.setLayout(Math.max(1, Math.min(dp(activity, 420), availableWidth)),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    /** One row that opens the cross-platform panel (PC / Linux / Web / held). */
    private static void addOtherPlatforms(Activity activity, LinearLayout options,
                                          DirectSafStorage storage, Dialog chooser,
                                          String projectName) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(activity, 12), dp(activity, 12), dp(activity, 12), dp(activity, 12));
        row.setMinimumHeight(dp(activity, 80));
        row.setBackground(new RippleDrawable(
            ColorStateList.valueOf((Workspace.COLOR_IMAGE & 0x00ffffff) | 0x22000000),
            rounded(activity, Workspace.COLOR_FIELD, Workspace.COLOR_BORDER, 12), null));
        TextView tag = new TextView(activity);
        tag.setText("PC·LNX·WEB");
        tag.setTextColor(Workspace.COLOR_TEXT);
        tag.setTextSize(10);
        tag.setTypeface(Typeface.DEFAULT_BOLD);
        tag.setGravity(Gravity.CENTER);
        GradientDrawable chip = new GradientDrawable();
        chip.setColor(Workspace.COLOR_IMAGE);
        chip.setCornerRadius(dp(activity, 8));
        tag.setBackground(chip);
        LinearLayout.LayoutParams tagLp = new LinearLayout.LayoutParams(dp(activity, 52), dp(activity, 40));
        row.addView(tag, tagLp);

        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(activity);
        name.setText("Other platforms");
        name.setTextColor(Workspace.COLOR_TEXT);
        name.setTextSize(16);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        labels.addView(name, new LinearLayout.LayoutParams(-1, -2));
        TextView description = new TextView(activity);
        description.setText("PC (Windows), Linux and Web builds — plus macOS/iOS guidance.");
        description.setTextSize(12);
        description.setTextColor(Workspace.COLOR_MUTED);
        labels.addView(description, new LinearLayout.LayoutParams(-1, -2));
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            chooser.dismiss();
            HorizonsPlatformExport.show(activity, null, projectName, storage);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        if (options.getChildCount() > 0) params.topMargin = dp(activity, 10);
        options.addView(row, params);
    }

    private static void addFormat(Activity activity, LinearLayout options, int title, int detail,
                                  String format, Runnable selected) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(activity, 12), dp(activity, 12), dp(activity, 12), dp(activity, 12));
        row.setMinimumHeight(dp(activity, 80));
        int accent = Workspace.COLOR_FOLDER;
        row.setBackground(new RippleDrawable(
            ColorStateList.valueOf((accent & 0x00ffffff) | 0x22000000),
            rounded(activity, Workspace.COLOR_FIELD, Workspace.COLOR_BORDER, 12), null));
        View preview = formatPreview(activity, format);
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(dp(activity, 40), dp(activity, 40));
        previewParams.rightMargin = dp(activity, 12);
        row.addView(preview, previewParams);

        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(activity);
        name.setText(title);
        name.setTextColor(Workspace.COLOR_TEXT);
        name.setTextSize(16);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        labels.addView(name, new LinearLayout.LayoutParams(-1, -2));
        TextView description = new TextView(activity);
        description.setText(detail);
        description.setTextSize(12);
        description.setTextColor(Workspace.COLOR_MUTED);
        LinearLayout.LayoutParams descriptionParams = new LinearLayout.LayoutParams(-1, -2);
        descriptionParams.topMargin = dp(activity, 4);
        labels.addView(description, descriptionParams);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView arrow = new TextView(activity);
        arrow.setText("›");
        arrow.setTextSize(22);
        arrow.setTextColor(Workspace.COLOR_MUTED);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(-2, -2);
        arrowParams.leftMargin = dp(activity, 6);
        row.addView(arrow, arrowParams);

        row.setContentDescription(activity.getString(title) + ". " + activity.getString(detail));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> selected.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        if (options.getChildCount() > 0) params.topMargin = dp(activity, 10);
        options.addView(row, params);
    }

    /** Standalone format symbols, without decorative backgrounds or repeated labels. */
    private static View formatPreview(Activity activity, String format) {
        return new View(activity) {
            final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                canvas.save();
                canvas.scale(getWidth() / 56f, getHeight() / 56f);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.5f);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setColor(Workspace.COLOR_FOLDER);
                if ("love".equals(format)) {
                    canvas.drawRoundRect(16, 11, 40, 45, 3, 3, paint);
                    canvas.drawLine(28, 11, 28, 35, paint);
                    for (int y = 16; y <= 31; y += 5)
                        canvas.drawLine(23, y, 33, y, paint);
                    canvas.drawLine(25, 38, 31, 38, paint);
                } else if ("apk".equals(format)) {
                    canvas.drawArc(10, 18, 46, 54, 180, 180, false, paint);
                    canvas.drawLine(10, 36, 46, 36, paint);
                    canvas.drawLine(17, 21, 12, 14, paint);
                    canvas.drawLine(39, 21, 44, 14, paint);
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(20, 29, 1.8f, paint);
                    canvas.drawCircle(36, 29, 1.8f, paint);
                } else {
                    android.graphics.Path layers = new android.graphics.Path();
                    layers.moveTo(28, 10); layers.lineTo(47, 19); layers.lineTo(28, 28);
                    layers.lineTo(9, 19); layers.close();
                    canvas.drawPath(layers, paint);
                    canvas.drawLine(9, 27, 28, 36, paint);
                    canvas.drawLine(28, 36, 47, 27, paint);
                    canvas.drawLine(9, 35, 28, 44, paint);
                    canvas.drawLine(28, 44, 47, 35, paint);
                }
                canvas.restore();
            }
        };
    }

    private static void showAndroid(Activity activity, String projectId, String projectName,
                                    DirectSafStorage storage, boolean bundle, ExportAndroidListener onExport) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        final SharedPreferences prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        final String key = Integer.toHexString(projectId.hashCode()) + "_";
        final float density = activity.getResources().getDisplayMetrics().density;
        final int padding = dp(activity, 16);

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(padding, dp(activity, 12), padding, dp(activity, 8));
        body.setBackgroundColor(Workspace.COLOR_PANEL);
        body.setFocusableInTouchMode(true);
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(padding, dp(activity, 14), padding, 0);

        TextView heading = new TextView(activity);
        heading.setText(bundle ? R.string.cl_export_aab_title : R.string.cl_export_title);
        heading.setTextSize(20);
        heading.setTextColor(Workspace.COLOR_TEXT);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout headerRow = new LinearLayout(activity);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.addView(symbol(activity, bundle ? "layers" : "package", Workspace.COLOR_FOLDER), new LinearLayout.LayoutParams(
            dp(activity, 20), dp(activity, 20)));
        LinearLayout.LayoutParams headerLabelParams = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        headerLabelParams.leftMargin = Math.round(10*density);
        headerLabelParams.rightMargin = dp(activity, 8);
        headerRow.addView(heading, headerLabelParams);

        // Match the close control in Workspace.showSettings().
        LinearLayout close = new LinearLayout(activity);
        close.setGravity(Gravity.CENTER);
        GradientDrawable closeBackground = new GradientDrawable();
        closeBackground.setColor(Workspace.COLOR_FIELD);
        closeBackground.setCornerRadius(dp(activity, 10));
        close.setBackground(closeBackground);
        WorkspaceIconView closeIcon = new WorkspaceIconView(activity, WorkspaceIconView.CLOSE, Workspace.COLOR_MUTED);
        closeIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        close.addView(closeIcon, new LinearLayout.LayoutParams(dp(activity, 18), dp(activity, 18)));
        String closeLabel = activity.getString(R.string.cl_settings_close);
        close.setContentDescription(closeLabel);
        if (android.os.Build.VERSION.SDK_INT >= 26) close.setTooltipText(closeLabel);
        close.setClickable(true);
        close.setFocusable(true);
        headerRow.addView(close, new LinearLayout.LayoutParams(dp(activity, 40), dp(activity, 40)));
        header.addView(headerRow);

        divider(activity, header, 12, 0);

        sectionHeading(activity, body, activity.getString(R.string.cl_export_identity_section), "settings");
        EditText name = field(activity, body, R.string.cl_export_name,
            prefs.getString(key + "name", ""), projectName, false);
        EditText pack = field(activity, body, R.string.cl_export_package,
            prefs.getString(key + "package", ""), "com.example.mygame", false);
        EditText version = field(activity, body, R.string.cl_export_version,
            prefs.getString(key + "version", ""), "1.0.0", false);
        EditText versionCode = field(activity, body, R.string.cl_export_version_code,
            prefs.getString(key + "version_code", ""), "1", true);

        section(activity, body, activity.getString(R.string.cl_export_icon_section), "image");
        LinearLayout icon = secondaryAction(activity,
            activity.getString(R.string.cl_export_game_icon), "image");
        body.addView(icon, new LinearLayout.LayoutParams(-1, -2));
        TextView iconValue = addActionDescription(activity, icon,
            activity.getString(R.string.cl_export_select_image));
        FrameLayout preview = new FrameLayout(activity);
        GradientDrawable previewBackground = new GradientDrawable();
        previewBackground.setColor(Workspace.COLOR_FOLDER);
        previewBackground.setCornerRadius(dp(activity, 12));
        preview.setBackground(previewBackground);
        preview.setClipToOutline(true);
        View placeholder = symbol(activity, "image", Workspace.COLOR_ACCENT_TEXT);
        FrameLayout.LayoutParams placeholderParams = new FrameLayout.LayoutParams(
            dp(activity, 24), dp(activity, 24), Gravity.CENTER);
        preview.addView(placeholder, placeholderParams);
        ImageView iconPreview = new ImageView(activity);
        iconPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iconPreview.setVisibility(View.GONE);
        preview.addView(iconPreview, new FrameLayout.LayoutParams(-1, -1));
        icon.removeViewAt(0);
        icon.addView(preview, 0, new LinearLayout.LayoutParams(dp(activity, 52), dp(activity, 52)));

        section(activity, body, activity.getString(R.string.cl_export_android_settings), "phone");
        final String[] architectures = {"universal", "arm64-v8a", "armeabi-v7a", "x86_64"};
        final String[] architectureLabels = {
            activity.getString(R.string.cl_export_abi_universal),
            "ARM64 — arm64-v8a", "ARMv7 — armeabi-v7a", "x86_64"
        };
        final String savedArchitecture = prefs.getString(key + "architecture", "universal");
        final int[] selectedArchitecture = {0};
        for (int i = 0; i < architectures.length; i++) {
            if (!bundle && architectures[i].equals(savedArchitecture)) selectedArchitecture[0] = i;
        }
        TextView estimatedSize = new TextView(activity);
        estimatedSize.setTextSize(12);
        estimatedSize.setTextColor(Workspace.COLOR_MUTED);
        estimatedSize.setPadding(0, dp(activity, 8), 0, dp(activity, 2));
        estimatedSize.setText(R.string.cl_export_size_calculating);
        final long[][] estimate = {null};
        final boolean[] estimateFailed = {false};
        Runnable refreshSize = () -> {
            if (estimateFailed[0]) {
                estimatedSize.setText(R.string.cl_export_size_unavailable);
            } else if (estimate[0] != null) {
                long megabytes = Math.max(1, Math.round(estimate[0][selectedArchitecture[0]] / 1000000d));
                String formatted = java.text.NumberFormat.getIntegerInstance(
                    activity.getResources().getConfiguration().locale).format(megabytes);
                estimatedSize.setText(activity.getString(R.string.cl_export_size_estimated, formatted));
            }
        };
        ListPopupWindow architecturePopup = bundle ? null : addChoice(activity, body,
            R.string.cl_export_architecture, architectureLabels, selectedArchitecture, refreshSize);
        if (bundle) {
            TextView allArchitectures = new TextView(activity);
            allArchitectures.setText(R.string.cl_export_aab_architectures);
            allArchitectures.setTextColor(Workspace.COLOR_TEXT);
            allArchitectures.setTextSize(14);
            body.addView(allArchitectures, new LinearLayout.LayoutParams(-1, -2));
        }
        body.addView(estimatedSize, new LinearLayout.LayoutParams(-1, -2));
        final int[] orientations = {OfflineBinaryManifest.AUTOMATIC,
            OfflineBinaryManifest.HORIZONTAL, OfflineBinaryManifest.VERTICAL};
        final String[] orientationLabels = {
            activity.getString(R.string.cl_export_orientation_auto),
            activity.getString(R.string.cl_export_orientation_horizontal),
            activity.getString(R.string.cl_export_orientation_vertical)
        };
        final int[] selectedOrientation = {0};
        int savedOrientation = prefs.getInt(key + "orientation", OfflineBinaryManifest.AUTOMATIC);
        for (int i = 0; i < orientations.length; i++) {
            if (orientations[i] == savedOrientation) selectedOrientation[0] = i;
        }
        View orientationSpace = new View(activity);
        body.addView(orientationSpace, new LinearLayout.LayoutParams(-1, dp(activity, 12)));
        ListPopupWindow orientationPopup = addChoice(activity, body,
            R.string.cl_export_orientation, orientationLabels, selectedOrientation, null);

        // v1.9.0 (upstream CodeLove 1.4 port): renderer for the exported game.
        final int[] renderers = {OfflineBinaryManifest.RENDERER_OPENGL,
            OfflineBinaryManifest.RENDERER_VULKAN, OfflineBinaryManifest.RENDERER_AUTO};
        final String[] rendererLabels = {"OpenGL", "Vulkan",
            activity.getString(R.string.cl_export_renderer_auto)};
        final int[] selectedRenderer = {0};
        int savedRenderer = prefs.getInt(key + "renderer", OfflineBinaryManifest.RENDERER_OPENGL);
        for (int i = 0; i < renderers.length; i++) {
            if (renderers[i] == savedRenderer) selectedRenderer[0] = i;
        }
        View rendererSpace = new View(activity);
        body.addView(rendererSpace, new LinearLayout.LayoutParams(-1, dp(activity, 12)));
        ListPopupWindow rendererPopup = addChoice(activity, body,
            R.string.cl_export_renderer, rendererLabels, selectedRenderer, null);

        section(activity, body, activity.getString(R.string.cl_export_permissions), "shield");
        final int[] bits = {OfflineBinaryManifest.INTERNET, OfflineBinaryManifest.VIBRATE,
            OfflineBinaryManifest.BLUETOOTH, OfflineBinaryManifest.MICROPHONE};
        final int[] labels = {R.string.cl_export_permission_internet, R.string.cl_export_permission_vibration,
            R.string.cl_export_permission_bluetooth, R.string.cl_export_permission_microphone};
        final int savedPermissions = prefs.getInt(key + "permissions", OfflineBinaryManifest.DEFAULT_PERMISSIONS);
        final CheckBox[] checks = new CheckBox[bits.length];
        for (int i = 0; i < bits.length; i++) {
            checks[i] = permissionRow(activity, body, labels[i], (savedPermissions & bits[i]) != 0);
        }
        Runnable saveAndroidOptions = () -> {
            SharedPreferences.Editor settings = prefs.edit();
            if (!bundle) settings.putString(key + "architecture", architectures[selectedArchitecture[0]]);
            settings.putInt(key + "orientation", orientations[selectedOrientation[0]])
                .putInt(key + "permissions", permissionMask(checks, bits))
                .putInt(key + "renderer", renderers[selectedRenderer[0]]).apply();
        };

        divider(activity, body, 14, 6);
        // Normal editor flavor provides the signing UI; exported games do not.
        if (!BuildConfig.FLAVOR.startsWith("embed")) {
            LinearLayout signing = secondaryAction(activity, activity.getString(R.string.cl_export_signing_key),
                "key");
            LinearLayout.LayoutParams signingParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            body.addView(signing, signingParams);
            addActionDescription(activity, signing, activity.getString(R.string.cl_export_manage_signing));
            signing.setOnClickListener(v -> {
                String packageName = identityValue(pack);
                if (!PACKAGE.matcher(packageName).matches()) {
                    CodeLoveNotice.error(activity, R.string.cl_export_invalid);
                    return;
                }
                // Only the normal source set contains the signing implementation.
                try {
                    Class<?> type = Class.forName("org.love2d.android.GameSigningKeyUi");
                    java.lang.reflect.Method method = type.getDeclaredMethod(
                        "show", Activity.class, String.class);
                    method.setAccessible(true);
                    method.invoke(null, activity, packageName);
                } catch (ReflectiveOperationException ex) {
                    CodeLoveNotice.error(activity, activity.getString(R.string.cl_locale_export_7));
                }
            });
        }

        // Fixed primary Android export action; configuration save remains secondary.
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(body);

        LinearLayout footer = new LinearLayout(activity);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setPadding(padding, 0, padding, dp(activity, 10));
        footer.setBackgroundColor(Workspace.COLOR_PANEL);
        divider(activity, footer, 0, 8);
        TextView prepareApk = action(activity, activity.getString(bundle ? R.string.cl_export_generate_aab : R.string.cl_locale_export_10));
        footer.addView(prepareApk, new LinearLayout.LayoutParams(-1, dp(activity, 44)));
        LinearLayout secondary = new LinearLayout(activity);
        secondary.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout save = secondaryButton(activity, R.string.cl_export_save_short, R.string.cl_export_save, "save");
        secondary.addView(save, new LinearLayout.LayoutParams(-1, dp(activity, 44)));
        LinearLayout.LayoutParams secondaryParams = new LinearLayout.LayoutParams(-1, -2);
        secondaryParams.topMargin = dp(activity, 8);
        footer.addView(secondary, secondaryParams);

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable panelBackground = new GradientDrawable();
        panelBackground.setColor(Workspace.COLOR_PANEL);
        panelBackground.setCornerRadius(18*density);
        panel.setBackground(panelBackground);
        panel.setClipToOutline(true);
        panel.addView(header, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(scroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        panel.addView(footer, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        close.setOnClickListener(v -> dialog.dismiss());
        // Load a bounded thumbnail using the actual export crop; ignore stale results.
        final int[] previewGeneration = {0};
        final boolean[] closed = {false};
        Runnable refreshIcon = () -> {
            final int generation = ++previewGeneration[0];
            final String value = prefs.getString(key + "icon", "");
            iconPreview.setImageDrawable(null);
            iconPreview.setVisibility(View.GONE);
            previewBackground.setColor(Workspace.COLOR_FOLDER);
            placeholder.setVisibility(View.VISIBLE);
            iconValue.setText(value.isEmpty() ? R.string.cl_export_icon_default : R.string.cl_export_icon_selected);
            if (value.isEmpty()) {
                iconPreview.setImageDrawable(activity.getPackageManager().getDefaultActivityIcon());
                previewBackground.setColor(Workspace.COLOR_FIELD);
                iconPreview.setVisibility(View.VISIBLE);
                placeholder.setVisibility(View.GONE);
                return;
            }
            new Thread(() -> {
                Bitmap bitmap = null;
                try {
                    byte[] png = OfflineApkIcon.fromDocument(activity.getApplicationContext(), Uri.parse(value)).get("xhdpi");
                    if (png != null) bitmap = BitmapFactory.decodeByteArray(png, 0, png.length);
                } catch (java.io.IOException | RuntimeException ignored) {
                    // Missing/revoked document: retain the placeholder and allow reselection.
                }
                final Bitmap result = bitmap;
                activity.runOnUiThread(() -> {
                    if (closed[0] || generation != previewGeneration[0] || activity.isDestroyed()) {
                        if (result != null) result.recycle();
                        return;
                    }
                    if (result == null) {
                        iconValue.setText(R.string.cl_export_icon_failed);
                        return;
                    }
                    showLauncherPreview(activity, iconPreview,
                        new android.graphics.drawable.BitmapDrawable(activity.getResources(), result));
                    previewBackground.setColor(Workspace.COLOR_FIELD);
                    iconPreview.setVisibility(View.VISIBLE);
                    placeholder.setVisibility(View.GONE);
                });
            }, "CodeLove-IconPreview").start();
        };
        SharedPreferences.OnSharedPreferenceChangeListener iconListener = (shared, changed) -> {
            if ((key + "icon").equals(changed)) refreshIcon.run();
        };
        prefs.registerOnSharedPreferenceChangeListener(iconListener);
        dialog.setContentView(panel);
        dialog.show();
        body.requestFocus();
        refreshIcon.run();
        Thread estimateWorker = new Thread(() -> {
            try {
                long projectBytes = GameExportArchive.estimateProjectBytes(storage);
                if (Thread.currentThread().isInterrupted()) return;
                long[] sizes = bundle
                    ? new long[]{OfflineAabExportPipeline.estimateRuntimeBytes(activity.getApplicationContext())}
                    : OfflineGameApk.estimateRuntimeSizes(
                        OfflineApkTemplateStore.get(activity.getApplicationContext()), architectures);
                for (int i = 0; i < sizes.length; i++) {
                    // Project bytes before compression; the final APK can be smaller.
                    sizes[i] += projectBytes;
                }
                activity.runOnUiThread(() -> {
                    if (closed[0] || activity.isDestroyed()) return;
                    estimate[0] = sizes;
                    refreshSize.run();
                });
            } catch (Exception error) {
                activity.runOnUiThread(() -> {
                    if (closed[0] || activity.isDestroyed()) return;
                    estimateFailed[0] = true;
                    refreshSize.run();
                });
            }
        }, "CodeLove-ApkEstimate");
        estimateWorker.start();
        final Window window = dialog.getWindow();
        final View decor = window == null ? null : window.getDecorView();
        final ViewTreeObserver.OnGlobalLayoutListener resize = () -> {
            if (window == null || decor == null || !dialog.isShowing()) return;
            Rect visible = new Rect();
            decor.getWindowVisibleDisplayFrame(visible);
            android.util.DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
            int available = visible.height() > 0 ? visible.height() : metrics.heightPixels;
            int preferredHeight = Math.min(Math.round(metrics.heightPixels * 0.88f), dp(activity, 840));
            int height = Math.max(1, Math.min(preferredHeight, available - dp(activity, 16)));
            int width = Math.max(1, Math.min(metrics.widthPixels - dp(activity, 24),
                dp(activity, metrics.widthPixels > metrics.heightPixels ? 560 : 480)));
            // In very short landscape IME space the header can yield to the form.
            // Keep the actions accessible and restore the title when space returns.
            int titleVisibility = height < dp(activity, 240) ? View.GONE : View.VISIBLE;
            if (header.getVisibility() != titleVisibility) header.setVisibility(titleVisibility);
            // When even the reduced header leaves too little editing space, let the
            // keyboard's Done/Back action restore the full panel.
            int secondaryVisibility = height < dp(activity, 180) ? View.GONE : View.VISIBLE;
            if (secondary.getVisibility() != secondaryVisibility) secondary.setVisibility(secondaryVisibility);
            WindowManager.LayoutParams attrs = window.getAttributes();
            if (attrs.width != width || attrs.height != height) window.setLayout(width, height);
        };
        if (window != null && decor != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            decor.getViewTreeObserver().addOnGlobalLayoutListener(resize);
            resize.onGlobalLayout();
        }
        dialog.setOnDismissListener(d -> {
            closed[0] = true;
            estimateWorker.interrupt();
            if (architecturePopup != null) architecturePopup.dismiss();
            orientationPopup.dismiss();
            rendererPopup.dismiss();
            prefs.unregisterOnSharedPreferenceChangeListener(iconListener);
            if (decor != null && decor.getViewTreeObserver().isAlive()) {
                decor.getViewTreeObserver().removeOnGlobalLayoutListener(resize);
            }
            iconPreview.setImageDrawable(null);
        });

        Runnable chooseImage = () -> {
            prefs.edit().putString("pending_icon_key", key).apply();
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.setType("image/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            try {
                activity.startActivityForResult(intent, REQUEST_ICON);
            } catch (Exception ex) {
                prefs.edit().remove("pending_icon_key").apply();
                CodeLoveNotice.error(activity, R.string.cl_export_icon_failed);
            }
        };
        icon.setOnClickListener(v -> {
            if (prefs.getString(key + "icon", "").isEmpty()) {
                chooseImage.run();
            } else {
                CodeLoveModal.choose(activity, activity.getString(R.string.cl_export_game_icon),
                    activity.getString(R.string.cl_export_icon_optional),
                    activity.getString(R.string.cl_export_select_image), chooseImage,
                    activity.getString(R.string.cl_export_icon_reset),
                    () -> prefs.edit().remove(key + "icon").apply());
            }
        });

        save.setOnClickListener(v -> {
            String value = saveFields(activity, prefs, key,
                name, pack, version, versionCode, bundle);
            if (value == null) return;
            saveAndroidOptions.run();
            CodeLoveNotice.success(activity, R.string.cl_export_saved);
            dialog.dismiss();
        });
        prepareApk.setOnClickListener(v -> {
            String value = saveFields(activity, prefs, key,
                name, pack, version, versionCode, bundle);
            if (value == null) return;
            saveAndroidOptions.run();
            String iconString = prefs.getString(key + "icon", "");
            if (onExport == null) return;
            dialog.dismiss();
            onExport.onExport(value, identityValue(pack),
                identityValue(version),
                Integer.parseInt(identityValue(versionCode)),
                iconString.isEmpty() ? null : Uri.parse(iconString), architectures[selectedArchitecture[0]],
                orientations[selectedOrientation[0]], permissionMask(checks, bits),
                renderers[selectedRenderer[0]], bundle);
        });
    }

    private static void showLauncherPreview(Activity activity, ImageView view, Drawable foreground) {
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            // Match the compiled embed launcher for both custom and default images.
            view.setImageDrawable(new android.graphics.drawable.AdaptiveIconDrawable(
                new ColorDrawable(0xff20242c),
                new android.graphics.drawable.InsetDrawable(foreground, 0.20f)));
        } else {
            view.setImageDrawable(foreground);
        }
    }

    private static ListPopupWindow addChoice(Activity activity, LinearLayout body,
                                               int label, String[] labels, int[] selectedIndex,
                                               Runnable onChanged) {
        TextView choiceLabel = new TextView(activity);
        choiceLabel.setText(label);
        choiceLabel.setTextSize(13);
        choiceLabel.setTextColor(Workspace.COLOR_MUTED);
        body.addView(choiceLabel);
        LinearLayout choiceAction = new LinearLayout(activity);
        choiceAction.setGravity(Gravity.CENTER_VERTICAL);
        choiceAction.setPadding(dp(activity, 12), 0, dp(activity, 12), 0);
        GradientDrawable dropdown = new GradientDrawable();
        dropdown.setColor(Workspace.COLOR_PANEL);
        dropdown.setCornerRadius(dp(activity, 24));
        dropdown.setStroke(dp(activity, 1), Workspace.COLOR_BORDER);
        choiceAction.setBackground(dropdown);
        choiceAction.setFocusable(true);
        choiceAction.setClickable(true);
        TextView choiceValue = new TextView(activity);
        choiceValue.setTextSize(15);
        choiceValue.setTypeface(Typeface.DEFAULT_BOLD);
        choiceValue.setTextColor(Workspace.COLOR_TEXT);
        choiceValue.setSingleLine(true);
        choiceValue.setEllipsize(android.text.TextUtils.TruncateAt.END);
        choiceAction.addView(choiceValue, new LinearLayout.LayoutParams(0, -2, 1f));
        choiceAction.addView(symbol(activity, "down", Workspace.COLOR_MUTED),
            new LinearLayout.LayoutParams(dp(activity, 18), dp(activity, 18)));
        LinearLayout.LayoutParams choiceParams = new LinearLayout.LayoutParams(-1, dp(activity, 44));
        choiceParams.topMargin = dp(activity, 6);
        body.addView(choiceAction, choiceParams);
        Runnable refreshChoice = () -> {
            choiceValue.setText(labels[selectedIndex[0]]);
            choiceAction.setContentDescription(activity.getString(label)
                + ": " + labels[selectedIndex[0]]);
        };
        refreshChoice.run();
        ListPopupWindow popup = new ListPopupWindow(activity);
        popup.setAnchorView(choiceAction);
        popup.setModal(true);
        GradientDrawable popupBackground = new GradientDrawable();
        popupBackground.setColor(Workspace.COLOR_PANEL);
        popupBackground.setCornerRadius(dp(activity, 12));
        popupBackground.setStroke(dp(activity, 1), Workspace.COLOR_BORDER);
        popup.setBackgroundDrawable(popupBackground);
        // Override the platform's amber list selector with the active CodeLove accent.
        popup.setListSelector(new ColorDrawable(
            (Workspace.COLOR_FOLDER & 0x00ffffff) | 0x33000000));
        popup.setAdapter(new ArrayAdapter<String>(activity, android.R.layout.simple_list_item_1,
                labels) {
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                boolean selected = position == selectedIndex[0];
                LinearLayout row = new LinearLayout(activity);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(activity, 14), dp(activity, 8), dp(activity, 14), dp(activity, 8));
                row.setMinimumHeight(dp(activity, 44));
                if (selected) row.setBackgroundColor(Workspace.COLOR_FIELD);
                TextView item = new TextView(activity);
                item.setText(getItem(position));
                item.setTextColor(Workspace.COLOR_TEXT);
                item.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                item.setTextSize(14);
                item.setGravity(Gravity.CENTER_VERTICAL);
                row.addView(item, new LinearLayout.LayoutParams(0, -2, 1f));
                WorkspaceIconView check = new WorkspaceIconView(activity,
                    WorkspaceIconView.CHECK, Workspace.COLOR_FOLDER);
                check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                check.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
                LinearLayout.LayoutParams checkParams = new LinearLayout.LayoutParams(
                    dp(activity, 20), dp(activity, 20));
                checkParams.leftMargin = dp(activity, 8);
                row.addView(check, checkParams);
                row.setContentDescription(item.getText() +
                    (selected ? activity.getString(R.string.cl_selected) : ""));
                return row;
            }
        });
        popup.setOnItemClickListener((parent, view, position, id) -> {
            selectedIndex[0] = position;
            refreshChoice.run();
            popup.dismiss();
            if (onChanged != null) onChanged.run();
        });
        choiceAction.setOnClickListener(v -> {
            popup.setWidth(choiceAction.getWidth());
            popup.show();
            if (popup.getListView() != null) {
                popup.getListView().setDivider(null);
                popup.getListView().setDividerHeight(0);
                popup.getListView().setDrawSelectorOnTop(true);
            }
            popup.setSelection(selectedIndex[0]);
        });

        return popup;
    }

    private static CheckBox permissionRow(Activity activity, LinearLayout body, int label,
                                          boolean enabled) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(activity, 44));
        CheckBox check = new CheckBox(activity);
        check.setButtonDrawable(android.R.color.transparent);
        check.setPadding(0, 0, 0, 0);
        check.setMinWidth(0);
        check.setMinHeight(0);
        check.setContentDescription(activity.getString(label));
        GradientDrawable background = rounded(activity, Color.TRANSPARENT, Workspace.COLOR_FOLDER, 4);
        check.setBackground(background);
        FrameLayout frame = new FrameLayout(activity);
        frame.addView(check, new FrameLayout.LayoutParams(-1, -1));
        WorkspaceIconView mark = new WorkspaceIconView(activity, WorkspaceIconView.CHECK,
            Workspace.COLOR_ACCENT_TEXT);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        frame.addView(mark, new FrameLayout.LayoutParams(dp(activity, 16), dp(activity, 16), Gravity.CENTER));
        Runnable refresh = () -> {
            background.setColor(check.isChecked() ? Workspace.COLOR_FOLDER : Color.TRANSPARENT);
            mark.setVisibility(check.isChecked() ? View.VISIBLE : View.INVISIBLE);
        };
        check.setOnCheckedChangeListener((button, checked) -> refresh.run());
        check.setChecked(enabled);
        refresh.run();
        LinearLayout.LayoutParams checkParams = new LinearLayout.LayoutParams(dp(activity, 22), dp(activity, 22));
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

    private static int permissionMask(CheckBox[] checks, int[] bits) {
        int mask = 0;
        for (int i = 0; i < checks.length; i++) if (checks[i].isChecked()) mask |= bits[i];
        return mask;
    }

    private static String saveFields(Activity activity, SharedPreferences prefs,
                                     String key, EditText name, EditText pack,
                                     EditText version, EditText versionCode, boolean bundle) {
        String n = identityValue(name);
        String p = identityValue(pack);
        String ver = identityValue(version);
        String code = identityValue(versionCode);
        int number;
        try { number = Integer.parseInt(code); }
        catch (NumberFormatException ex) { number = 0; }
        if (n.isEmpty() || n.length() > 80 || n.contains("\n") || n.contains("\r")
                || !PACKAGE.matcher(p).matches() || p.length() > 223
                || !ver.matches("[0-9A-Za-z][0-9A-Za-z._+-]{0,63}")
                || number < 1 || (bundle && number > 2100000000)) {
            CodeLoveNotice.error(activity, R.string.cl_export_invalid);
            return null;
        }
        SharedPreferences.Editor settings = prefs.edit();
        saveIdentityValue(settings, key + "name", name);
        saveIdentityValue(settings, key + "package", pack);
        saveIdentityValue(settings, key + "version", version);
        saveIdentityValue(settings, key + "version_code", versionCode);
        settings.apply();
        return n;
    }

    /** Resolve the same default for validation, signing-key lookup and export. */
    private static String identityValue(EditText field) {
        String entered = field.getText().toString().trim();
        return entered.isEmpty() ? (String) field.getTag() : entered;
    }

    private static void saveIdentityValue(SharedPreferences.Editor settings, String key, EditText field) {
        String entered = field.getText().toString().trim();
        if (entered.isEmpty() || entered.equals(field.getTag())) settings.remove(key);
        else settings.putString(key, entered);
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private static void divider(Activity activity, LinearLayout body, int top, int bottom) {
        View separator = new View(activity);
        separator.setBackgroundColor(Workspace.COLOR_BORDER);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, Math.max(1, dp(activity, 1)));
        params.topMargin = dp(activity, top);
        params.bottomMargin = dp(activity, bottom);
        body.addView(separator, params);
    }

    private static void section(Activity activity, LinearLayout body,
                                String title, String iconType) {
        divider(activity, body, 12, 12);
        sectionHeading(activity, body, title, iconType);
    }

    private static void sectionHeading(Activity activity, LinearLayout body,
                                       String title, String iconType) {
        LinearLayout heading = new LinearLayout(activity);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(symbol(activity, iconType, Workspace.COLOR_FOLDER),
            new LinearLayout.LayoutParams(dp(activity, 16), dp(activity, 16)));
        TextView label = new TextView(activity);
        label.setText(title);
        label.setTextSize(15);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextColor(Workspace.COLOR_FOLDER);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(-2, -2);
        labelParams.leftMargin = dp(activity, 6);
        heading.addView(label, labelParams);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(activity, 8);
        body.addView(heading, params);
    }

    private static TextView addActionDescription(Activity activity, LinearLayout action,
                                              String description) {
        TextView label = new TextView(activity);
        label.setText(description);
        label.setTextSize(12);
        label.setTextColor(Workspace.COLOR_MUTED);
        label.setPadding(0, dp(activity, 3), 0, 0);
        ((LinearLayout) action.getChildAt(1)).addView(label);
        return label;
    }

    private static EditText field(Activity activity, LinearLayout body, int title,
                                  String saved, String defaultValue, boolean numeric) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(activity, 48));
        TextView label = new TextView(activity);
        label.setText(title);
        label.setTextSize(13);
        label.setTextColor(Workspace.COLOR_MUTED);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 2f));
        EditText input = new EditText(activity);
        input.setInputType(numeric ? InputType.TYPE_CLASS_NUMBER
            : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setSingleLine(true);
        // Existing preferences may contain the old prefilled defaults.
        // Keep custom values, but display unchanged defaults as empty hints.
        input.setTag(defaultValue);
        input.setText(saved.equals(defaultValue) ? "" : saved);
        input.setHint(defaultValue);
        input.setOnFocusChangeListener((view, focused) ->
            input.setHint(focused ? null : defaultValue));
        input.setTextSize(15);
        input.setTextColor(Workspace.COLOR_TEXT);
        input.setHintTextColor(Workspace.COLOR_MUTED);
        input.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        input.setBackgroundColor(Color.TRANSPARENT);
        input.setPadding(dp(activity, 4), dp(activity, 6), dp(activity, 8), dp(activity, 6));
        input.setSelectAllOnFocus(false);
        input.setMinimumHeight(dp(activity, 44));
        input.setId(View.generateViewId());
        label.setLabelFor(input.getId());
        input.setHighlightColor((Workspace.COLOR_FOLDER & 0x00ffffff) | 0x44000000);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            tintTextDrawable(input.getTextCursorDrawable());
            tintTextDrawable(input.getTextSelectHandle());
            tintTextDrawable(input.getTextSelectHandleLeft());
            tintTextDrawable(input.getTextSelectHandleRight());
        }
        LinearLayout editorBox = new LinearLayout(activity);
        editorBox.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable normal = rounded(activity, Workspace.COLOR_FIELD, Workspace.COLOR_BORDER, 8);
        GradientDrawable focused = rounded(activity, Workspace.COLOR_FIELD, Workspace.COLOR_FOLDER, 8);
        StateListDrawable fieldStates = new StateListDrawable();
        fieldStates.addState(new int[]{android.R.attr.state_focused}, focused);
        fieldStates.addState(new int[]{}, normal);
        editorBox.setAddStatesFromChildren(true);
        editorBox.setBackground(fieldStates);
        View edit = symbol(activity, "pencil", Workspace.COLOR_FOLDER);
        edit.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(dp(activity, 16), dp(activity, 16));
        editParams.leftMargin = dp(activity, 8);
        editParams.rightMargin = dp(activity, 4);
        editorBox.addView(edit, editParams);
        editorBox.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));
        editorBox.setOnClickListener(v -> {
            input.requestFocus();
            input.setSelection(input.length());
            android.view.inputmethod.InputMethodManager ime =
                (android.view.inputmethod.InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (ime != null) ime.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        });
        row.addView(editorBox, new LinearLayout.LayoutParams(0, -2, 3f));
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.bottomMargin = dp(activity, 4);
        body.addView(row, rowParams);
        return input;
    }

    private static LinearLayout secondaryAction(Activity activity, String label, String iconType) {
        LinearLayout button = new LinearLayout(activity);
        button.setGravity(Gravity.CENTER_VERTICAL);
        button.setPadding(0, dp(activity, 6), 0, dp(activity, 6));
        button.setMinimumHeight(dp(activity, 48));
        button.setClickable(true);
        button.setFocusable(true);
        button.setContentDescription(label);
        button.addView(symbol(activity, iconType, Workspace.COLOR_FOLDER),
            new LinearLayout.LayoutParams(dp(activity, 20), dp(activity, 20)));
        LinearLayout textGroup = new LinearLayout(activity);
        textGroup.setOrientation(LinearLayout.VERTICAL);
        TextView text = new TextView(activity);
        text.setText(label);
        text.setTextSize(15);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextColor(Workspace.COLOR_TEXT);
        textGroup.addView(text);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1f);
        params.leftMargin = dp(activity, 10);
        button.addView(textGroup, params);
        TextView chevron = new TextView(activity);
        chevron.setText("›");
        chevron.setTextSize(22);
        chevron.setTextColor(Workspace.COLOR_MUTED);
        button.addView(chevron);
        return button;
    }

    private static void tintTextDrawable(Drawable drawable) {
        if (drawable != null) drawable.mutate().setTint(Workspace.COLOR_FOLDER);
    }

    private static GradientDrawable rounded(Activity activity, int fill, int stroke, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fill);
        bg.setCornerRadius(dp(activity, radius));
        bg.setStroke(Math.max(1, dp(activity, 1)), stroke);
        return bg;
    }

    private static LinearLayout secondaryButton(Activity activity, int label, int description, String icon) {
        LinearLayout button = new LinearLayout(activity);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(activity, 6), 0, dp(activity, 6), 0);
        int foreground = Workspace.COLOR_TEXT;
        button.setBackground(new RippleDrawable(
            ColorStateList.valueOf((foreground & 0x00ffffff) | 0x22000000),
            rounded(activity, Workspace.COLOR_FIELD, Workspace.COLOR_BORDER, 10), null));
        button.addView(symbol(activity, icon, foreground),
            new LinearLayout.LayoutParams(dp(activity, 16), dp(activity, 16)));
        TextView text = new TextView(activity);
        text.setText(label);
        text.setTextColor(foreground);
        text.setTextSize(13);
        text.setGravity(Gravity.CENTER);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.leftMargin = dp(activity, 6);
        button.addView(text, params);
        button.setContentDescription(activity.getString(description));
        button.setClickable(true);
        button.setFocusable(true);
        return button;
    }

    private static View symbol(Activity activity, String type, int color) {
        return new View(activity) {
            final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                canvas.save();
                canvas.scale(getWidth()/24f, getHeight()/24f);
                paint.setColor(color);
                paint.setStrokeWidth(1.9f);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStyle(Paint.Style.STROKE);
                switch (type) {
                    case "down":
                        canvas.drawLine(6, 9, 12, 15, paint);
                        canvas.drawLine(12, 15, 18, 9, paint);
                        break;
                    case "phone":
                        canvas.drawRoundRect(new RectF(6, 2, 18, 22), 2, 2, paint);
                        canvas.drawLine(10, 18, 14, 18, paint);
                        break;
                    case "settings":
                        canvas.drawLine(3, 7, 21, 7, paint);
                        canvas.drawLine(3, 17, 21, 17, paint);
                        paint.setStyle(Paint.Style.FILL);
                        canvas.drawCircle(9, 7, 3, paint);
                        canvas.drawCircle(16, 17, 3, paint);
                        break;
                    case "shield":
                        android.graphics.Path shield = new android.graphics.Path();
                        shield.moveTo(12, 2); shield.lineTo(21, 6);
                        shield.lineTo(20, 15); shield.quadTo(18, 20, 12, 22);
                        shield.quadTo(6, 20, 4, 15); shield.lineTo(3, 6);
                        shield.close(); canvas.drawPath(shield, paint);
                        break;
                    case "pencil":
                        android.graphics.Path pencil = new android.graphics.Path();
                        pencil.moveTo(4, 16); pencil.lineTo(16, 4);
                        pencil.lineTo(20, 8); pencil.lineTo(8, 20);
                        pencil.lineTo(3, 21); pencil.close();
                        canvas.drawPath(pencil, paint);
                        canvas.drawLine(13, 7, 17, 11, paint);
                        break;
                    case "save":
                        canvas.drawRoundRect(new RectF(3, 3, 21, 21), 2, 2, paint);
                        canvas.drawRect(7, 3, 17, 10, paint);
                        canvas.drawRect(7, 14, 17, 21, paint);
                        break;
                    case "key":
                        canvas.drawCircle(8, 9, 4, paint);
                        canvas.drawLine(11, 12, 20, 21, paint);
                        canvas.drawLine(16, 17, 19, 14, paint);
                        canvas.drawLine(18, 19, 21, 16, paint);
                        break;
                    case "image":
                        canvas.drawRoundRect(new RectF(3, 4, 21, 20), 2, 2, paint);
                        canvas.drawCircle(9, 9, 2, paint);
                        canvas.drawLine(4, 18, 10, 12, paint);
                        canvas.drawLine(10, 12, 14, 16, paint);
                        canvas.drawLine(14, 16, 17, 13, paint);
                        canvas.drawLine(17, 13, 21, 17, paint);
                        break;
                    case "layers":
                        canvas.drawLine(12, 3, 22, 8, paint);
                        canvas.drawLine(22, 8, 12, 13, paint);
                        canvas.drawLine(12, 13, 2, 8, paint);
                        canvas.drawLine(2, 8, 12, 3, paint);
                        canvas.drawLine(2, 13, 12, 18, paint);
                        canvas.drawLine(12, 18, 22, 13, paint);
                        canvas.drawLine(2, 18, 12, 23, paint);
                        canvas.drawLine(12, 23, 22, 18, paint);
                        break;
                    case "archive":
                        canvas.drawRoundRect(new RectF(5, 3, 19, 21), 2, 2, paint);
                        canvas.drawLine(12, 3, 12, 15, paint);
                        canvas.drawLine(10, 6, 14, 6, paint);
                        canvas.drawLine(10, 10, 14, 10, paint);
                        canvas.drawLine(10, 15, 14, 15, paint);
                        break;
                    default:
                        canvas.drawRect(4, 5, 20, 19, paint);
                        canvas.drawLine(4, 9, 20, 9, paint);
                        canvas.drawLine(8, 5, 8, 19, paint);
                }
                canvas.restore();
            }
        };
    }

    private static TextView action(Activity activity, String label) {
        TextView button = new TextView(activity);
        button.setText(label);
        button.setTextSize(15);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setTextColor(Workspace.COLOR_ACCENT_TEXT);
        button.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Workspace.COLOR_FOLDER);
        bg.setCornerRadius(12 * activity.getResources().getDisplayMetrics().density);
        button.setBackground(bg);
        button.setPadding(dp(activity, 8), 0, dp(activity, 8), 0);
        button.setClickable(true);
        button.setFocusable(true);
        return button;
    }
}
