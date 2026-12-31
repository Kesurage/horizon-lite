// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.Arrays;
import java.util.List;

/** Experimental visual editor; the selected project's SAF files own its diagrams. */
final class NodeEditorView extends FrameLayout {
    private final Activity activity;
    private final NodeEditorPresentation ui;
    private final NodeEditorSession session;
    private final NodeEditorCatalog catalog;
    private final NodeParameterDialogs parameterDialogs;
    private final TextView hint, zoomReset, zoomIn, zoomOut;
    interface SaveGraph { void save(NodeGraph graph, String previousMetadata); }
    private final Runnable dirtyChanged;
    private final SaveGraph saveAction;
    private final LinearLayout add, delete, unlink, parameters, more;
    private final FrameLayout duplicate, help, organize, preview, save;
    private final WorkspaceIconView addIcon, deleteIcon, unlinkIcon, parametersIcon, duplicateIcon, helpIcon, organizeIcon, previewIcon, saveIcon, moreIcon;
    private final TextView saveStatus;
    private boolean lastDirty;
    private Dialog catalogDialog;
    static final int BAR_HEIGHT_DP = 54;
    private final LinearLayout bar, barLeft, barRight;
    private final HorizontalScrollView barScroll;
    private final java.util.ArrayList<View> barButtons = new java.util.ArrayList<>();
    private final NodeEditorCanvas grid;
    private boolean landscapeAvailable = true;
    private final LinearLayout emptyState;
    private final TextView emptyAdd, emptyGuide;

    NodeEditorView(Activity activity, Runnable dirtyChanged, SaveGraph saveAction) {
        super(activity);
        this.activity = activity;
        this.dirtyChanged = dirtyChanged;
        this.saveAction = saveAction;
        setFocusableInTouchMode(true);
        ui = new NodeEditorPresentation(activity);
        session = new NodeEditorSession(activity, this::resetSessionView, this::refreshContent);
        catalog = new NodeEditorCatalog(activity, this, ui);
        parameterDialogs = new NodeParameterDialogs(activity, this, ui);
        grid = new NodeEditorCanvas(activity, this, ui);
        // v1.11.1: full-bleed canvas — the old left toolbar's 52dp strip is gone.
        addView(grid, new LayoutParams(-1, -1));
        hint = new TextView(activity);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(ui.dp(24), ui.dp(12), ui.dp(24), ui.dp(BAR_HEIGHT_DP + 12));
        addView(hint, new LayoutParams(-1, -1));

        // ---- empty-canvas call to action (v1.8.0) -------------------------
        // A loaded but empty diagram shows a big centered "ADD NODE" button.
        // The v1.7.1 build showed nothing but a small hint line — users read
        // the canvas as broken and reported "no options at all".
        emptyState = new LinearLayout(activity);
        emptyState.setOrientation(LinearLayout.VERTICAL);
        emptyState.setGravity(Gravity.CENTER);
        emptyState.setPadding(0, 0, 0, ui.dp(BAR_HEIGHT_DP));
        addView(emptyState, new LayoutParams(-1, -1));
        WorkspaceIconView emptyIcon = new WorkspaceIconView(activity,
                WorkspaceIconView.NODE, Workspace.COLOR_FOLDER);
        LinearLayout.LayoutParams emptyIconParams =
                new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44));
        emptyIconParams.bottomMargin = ui.dp(10);
        emptyState.addView(emptyIcon, emptyIconParams);
        TextView emptyTitle = new TextView(activity);
        emptyTitle.setText(activity.getString(R.string.cl_node_empty_canvas_title));
        emptyTitle.setGravity(Gravity.CENTER);
        emptyTitle.setTextColor(Workspace.COLOR_TEXT);
        emptyTitle.setTextSize(16);
        emptyTitle.setTypeface(Typeface.DEFAULT_BOLD);
        emptyState.addView(emptyTitle, new LinearLayout.LayoutParams(-2, -2));
        TextView emptyIntro = new TextView(activity);
        emptyIntro.setText(activity.getString(R.string.cl_node_empty_intro));
        emptyIntro.setGravity(Gravity.CENTER);
        emptyIntro.setTextColor(Workspace.COLOR_FOLDER);
        emptyIntro.setTextSize(12);
        emptyIntro.setPadding(ui.dp(34), ui.dp(6), ui.dp(34), 0);
        emptyState.addView(emptyIntro, new LinearLayout.LayoutParams(-2, -2));
        TextView emptyBody = new TextView(activity);
        emptyBody.setText(activity.getString(R.string.cl_node_empty_canvas_hint));
        emptyBody.setGravity(Gravity.CENTER);
        emptyBody.setTextColor(Workspace.COLOR_MUTED);
        emptyBody.setTextSize(12);
        emptyBody.setPadding(ui.dp(28), ui.dp(6), ui.dp(28), ui.dp(4));
        emptyState.addView(emptyBody, new LinearLayout.LayoutParams(-2, -2));
        emptyAdd = ui.control();
        emptyAdd.setText(activity.getString(R.string.cl_node_empty_canvas_add));
        emptyAdd.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        emptyAdd.setTextColor(Workspace.SHEET_GOLD);
        emptyAdd.setOnClickListener(v -> {
            if (session.graph() != null && canOpenNodeDialog()) catalog.showCatalog();
        });
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(ui.dp(190), ui.dp(42));
        addParams.topMargin = ui.dp(12);
        emptyState.addView(emptyAdd, addParams);
        TextView quickTitle = ui.catalogText(activity.getString(R.string.cl_node_quick_start), 11,
                Workspace.COLOR_MUTED);
        LinearLayout.LayoutParams quickTitleParams = new LinearLayout.LayoutParams(-2, -2);
        quickTitleParams.topMargin = ui.dp(14);
        emptyState.addView(quickTitle, quickTitleParams);
        for (int from = 0; from < QUICK_STARTERS.length; from += 3) {
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(ui.dp(236), -2);
            rowParams.topMargin = ui.dp(6);
            emptyState.addView(quickStartRow(from), rowParams);
        }
        emptyGuide = ui.control();
        emptyGuide.setText(activity.getString(R.string.cl_node_empty_canvas_guide));
        emptyGuide.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        emptyGuide.setTextColor(Workspace.COLOR_MUTED);
        emptyGuide.setOnClickListener(v -> showHelp());
        LinearLayout.LayoutParams guideParams = new LinearLayout.LayoutParams(ui.dp(190), ui.dp(36));
        guideParams.topMargin = ui.dp(8);
        emptyState.addView(emptyGuide, guideParams);
        emptyState.setVisibility(GONE);

        // ---- v1.11.0 bottom bar (LuaNodeEditor-style): one horizontal bar in
        // portrait AND landscape. The old left column was 400dp tall and its
        // lower buttons were unreachable in landscape; the canvas was also
        // pushed 52dp right for no reason. Everything now sits at the bottom.
        bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        barLeft = new LinearLayout(activity);
        barLeft.setOrientation(LinearLayout.HORIZONTAL);
        barLeft.setGravity(Gravity.CENTER_VERTICAL);
        barScroll = new HorizontalScrollView(activity);
        barScroll.setHorizontalScrollBarEnabled(false);
        barScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        barScroll.addView(barLeft, new FrameLayout.LayoutParams(-2, -1));
        bar.addView(barScroll, new LinearLayout.LayoutParams(0, -1, 1f));
        barRight = new LinearLayout(activity);
        barRight.setOrientation(LinearLayout.HORIZONTAL);
        barRight.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(barRight, new LinearLayout.LayoutParams(-2, -1));

        addIcon = new WorkspaceIconView(activity, WorkspaceIconView.PLUS, Workspace.COLOR_FOLDER);
        deleteIcon = new WorkspaceIconView(activity, WorkspaceIconView.NODE_DELETE, Workspace.COLOR_TEXT);
        unlinkIcon = new WorkspaceIconView(activity, WorkspaceIconView.NODE_UNLINK, Workspace.COLOR_TEXT);
        parametersIcon = new WorkspaceIconView(activity, WorkspaceIconView.SETTINGS, Workspace.COLOR_TEXT);
        previewIcon = new WorkspaceIconView(activity, WorkspaceIconView.CODE, Workspace.COLOR_TEXT);
        duplicateIcon = new WorkspaceIconView(activity, WorkspaceIconView.COPY, Workspace.COLOR_TEXT);
        helpIcon = new WorkspaceIconView(activity, WorkspaceIconView.INFO, Workspace.COLOR_TEXT);
        organizeIcon = new WorkspaceIconView(activity, WorkspaceIconView.NODE, Workspace.COLOR_TEXT);
        saveIcon = new WorkspaceIconView(activity, WorkspaceIconView.SAVE, Workspace.COLOR_TEXT);
        moreIcon = new WorkspaceIconView(activity, WorkspaceIconView.MORE, Workspace.COLOR_TEXT);
        add = barButton(addIcon, R.string.cl_node_add, true);
        delete = barButton(deleteIcon, R.string.cl_node_delete, false);
        unlink = barButton(unlinkIcon, R.string.cl_node_disconnect, false);
        parameters = barButton(parametersIcon, R.string.cl_node_parameters, false);
        more = barButton(moreIcon, R.string.cl_node_more, false);
        // Secondary actions stay reachable through one "More" menu.
        duplicate = ui.iconControl(duplicateIcon);
        help = ui.iconControl(helpIcon);
        organize = ui.iconControl(organizeIcon);
        preview = ui.iconControl(previewIcon);
        save = ui.iconControl(saveIcon);
        for (View control : new View[]{add, delete, unlink, parameters, more}) barLeft.addView(control);
        zoomOut = ui.control();
        zoomOut.setText("\u2212");
        zoomOut.setTextSize(18);
        zoomOut.setOnClickListener(v -> grid.zoomBy(0.8f));
        barRight.addView(zoomOut, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        zoomReset = ui.control();
        zoomReset.setTextSize(12);
        zoomReset.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        zoomReset.setOnClickListener(v -> grid.fitToContent());
        barRight.addView(zoomReset, new LinearLayout.LayoutParams(ui.dp(52), ui.dp(40)));
        zoomIn = ui.control();
        zoomIn.setText("+");
        zoomIn.setTextSize(18);
        zoomIn.setOnClickListener(v -> grid.zoomBy(1.25f));
        barRight.addView(zoomIn, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        LayoutParams barParams = new LayoutParams(-1, BAR_HEIGHT_DP == 0 ? -2 : ui.dp(BAR_HEIGHT_DP), Gravity.BOTTOM);
        addView(bar, barParams);

        add.setOnClickListener(v -> catalog.showCatalog());
        delete.setOnClickListener(v -> {
            if (session.graph() != null && grid.selectedAnnotation != null) {
                session.graph().removeAnnotation(grid.selectedAnnotation);
                grid.selectedAnnotation = null;
                refreshContent();
            } else if (session.graph() != null && grid.selected != null) {
                session.graph().remove(grid.selected);
                grid.selected = grid.pending = null;
                grid.selectedAnnotation = null;
                refreshContent();
            }
        });

        unlink.setOnClickListener(v -> showDisconnectOptions());

        parameters.setOnClickListener(v -> showParameters());
        more.setOnClickListener(v -> showMoreMenu());
        duplicate.setOnClickListener(v -> duplicateSelected());
        organize.setOnClickListener(v -> showOrganization());
        help.setOnClickListener(v -> {
            if (grid.selected != null) catalog.showNodeHelp(grid.selected);
            else showHelp();
        });
        preview.setOnClickListener(v -> showPreview());
        save.setOnClickListener(v -> saveGraph());

        saveStatus = new TextView(activity);
        saveStatus.setTextSize(11);
        saveStatus.setPadding(ui.dp(8), ui.dp(5), ui.dp(8), ui.dp(5));
        LayoutParams status = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        status.setMargins(ui.dp(6), 0, 0, ui.dp(BAR_HEIGHT_DP) + ui.dp(4));
        addView(saveStatus, status);
        // The canvas leaves the bar's strip free so nothing hides under it.
        grid.setBarInset(ui.dp(BAR_HEIGHT_DP));

        applyLanguage();
        applyAppearance();
        updateZoom();
    }

    /** An icon with a small caption underneath: labelled like a desktop node IDE, 46dp wide. */
    private LinearLayout barButton(WorkspaceIconView icon, int labelRes, boolean accent) {
        LinearLayout button = new LinearLayout(activity);
        button.setOrientation(LinearLayout.VERTICAL);
        button.setGravity(Gravity.CENTER);
        button.setFocusable(true);
        FrameLayout iconFrame = new FrameLayout(activity);
        iconFrame.addView(icon, new FrameLayout.LayoutParams(ui.dp(20), ui.dp(20), Gravity.CENTER));
        button.addView(iconFrame, new LinearLayout.LayoutParams(-2, ui.dp(24)));
        TextView caption = ui.catalogText(activity.getString(labelRes), 9,
                accent ? Workspace.COLOR_FOLDER : Workspace.COLOR_TEXT);
        caption.setGravity(Gravity.CENTER);
        caption.setSingleLine(true);
        caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.addView(caption, new LinearLayout.LayoutParams(ui.dp(46), -2));
        button.setTag(caption);
        barButtons.add(button);
        return button;
    }

    /** Secondary actions in one compact sheet; same rows in portrait and landscape. */
    private void showMoreMenu() {
        if (!canOpenNodeDialog()) return;
        final NodeGraph current = session.graph();
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        LinearLayout panel = ui.dialogPanel();
        CodeLoveDialogHeader heading = new CodeLoveDialogHeader(activity,
                activity.getString(R.string.cl_node_more), android.R.string.cancel, -1, 0, false);
        heading.close.setOnClickListener(v -> dialog.dismiss());
        panel.addView(heading);
        int[] labels = { R.string.cl_node_duplicate, R.string.cl_node_context_help,
                R.string.cl_node_organize, R.string.cl_node_preview, R.string.cl_node_save };
        boolean[] enabled = { duplicate.isEnabled(), help.isEnabled(), organize.isEnabled(),
                preview.isEnabled(), save.isEnabled() };
        Runnable[] actions = { this::duplicateSelected, () -> {
            if (grid.selected != null) catalog.showNodeHelp(grid.selected);
            else showHelp();
        }, this::showOrganization, this::showPreview, this::saveGraph };
        for (int i = 0; i < labels.length; i++) {
            final Runnable action = actions[i];
            TextView row = ui.catalogText(activity.getString(labels[i]), 14, Workspace.COLOR_TEXT);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(ui.dp(14), 0, ui.dp(14), 0);
            row.setBackground(ui.surface(Workspace.COLOR_FIELD, 9));
            row.setEnabled(enabled[i]);
            row.setAlpha(enabled[i] ? 1f : 0.45f);
            row.setOnClickListener(v -> {
                // Release the sheet BEFORE the action: Dialog.dismiss() delivers
                // its listener on the next loop pass, so an action that opens a
                // second dialog (code preview, organise) would otherwise be
                // blocked by canOpenNodeMode() and silently do nothing.
                dialog.dismiss();
                releaseDialog(dialog);
                if (session.graph() == current) action.run();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, ui.dp(44));
            p.topMargin = ui.dp(6);
            panel.addView(row, p);
        }
        openNodeDialog(dialog, panel, 300, WindowManager.LayoutParams.WRAP_CONTENT, null);
    }

    private void saveGraph() {
        if (session.graph() == null || !session.isCurrentGraph(session.graph()) || !session.graph().isDirty()) return;
        if (hasSourceConflict()) {
            CodeLoveNotice.show(activity, R.string.cl_node_run_conflict);
            return;
        }
        NodeGraph.SourceBinding binding = session.binding();
        if (binding != null) saveAction.save(session.graph(), binding.metadata);
    }

    void updateSaveState() {
        boolean dirty = session.graph() != null && session.graph().isDirty();
        boolean conflict = hasSourceConflict();
        boolean canSave = landscapeAvailable && dirty && !conflict;
        save.setEnabled(canSave);
        save.setAlpha(save.isEnabled() ? 1f : 0.45f);
        saveIcon.setAppearanceColor(canSave ? Workspace.COLOR_FOLDER : Workspace.COLOR_TEXT);
        saveStatus.setVisibility(landscapeAvailable && session.graph() != null ? VISIBLE : GONE);
        NodeGraph.SourceBinding binding = session.binding();
        saveStatus.setText(conflict
                ? (dirty ? R.string.cl_node_conflict_unsaved : R.string.cl_node_conflict)
                : dirty ? R.string.cl_node_unsaved
                : binding == null || binding.metadata == null ? R.string.cl_node_no_diagram
                : R.string.cl_node_saved);
        saveStatus.setTextColor(conflict ? Workspace.COLOR_DANGER
                : dirty ? Workspace.COLOR_FOLDER : Workspace.COLOR_MUTED);
        if (lastDirty != dirty) {
            lastDirty = dirty;
            dirtyChanged.run();
        }
    }

    /**
     * Shows the guide sheet once per install, the first time the node editor
     * opens — the editor works like Blender's node editor, and saying so up
     * front saves the confusion.
     */
    void maybeShowGuide() {
        try {
            android.content.SharedPreferences prefs = activity
                .getSharedPreferences("codelove", android.content.Context.MODE_PRIVATE);
            if (prefs.getBoolean("node_guide_shown", false)) return;
            prefs.edit().putBoolean("node_guide_shown", true).apply();
        } catch (RuntimeException ignored) {
        }
        post(() -> showHelp());
    }

    /** Plain-language "how nodes work" sheet (help button on empty canvas). */
    private void showHelp() {
        android.app.Dialog dialog = new android.app.Dialog(activity);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        }
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        android.graphics.drawable.GradientDrawable background =
            new android.graphics.drawable.GradientDrawable();
        background.setColor(Workspace.COLOR_PANEL);
        background.setCornerRadius(ui.dp(14));
        background.setStroke(ui.dp(1), Workspace.COLOR_BORDER);
        panel.setBackground(background);

        TextView title = new TextView(activity);
        title.setText(activity.getString(R.string.cl_node_help_title));
        title.setTextColor(Workspace.COLOR_TEXT);
        title.setTextSize(15);
        title.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        panel.addView(title, new LinearLayout.LayoutParams(-2, -2));

        int[] intro = {
            R.string.cl_node_help_point1,
            R.string.cl_node_help_point2,
            R.string.cl_node_help_point3,
            R.string.cl_node_help_point4,
        };
        for (int line : intro) {
            TextView text = new TextView(activity);
            text.setText(activity.getString(line));
            text.setTextColor(Workspace.COLOR_TEXT);
            text.setTextSize(12);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.topMargin = ui.dp(8);
            panel.addView(text, lp);
        }
        TextView gesturesTitle = new TextView(activity);
        gesturesTitle.setText(activity.getString(R.string.cl_node_help_gestures));
        gesturesTitle.setTextColor(Workspace.SHEET_GOLD);
        gesturesTitle.setTextSize(11);
        gesturesTitle.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams gesturesLp = new LinearLayout.LayoutParams(-2, -2);
        gesturesLp.topMargin = ui.dp(14);
        panel.addView(gesturesTitle, gesturesLp);
        int[] lines = {
            R.string.cl_node_help_add,
            R.string.cl_node_help_press,
            R.string.cl_node_help_connect,
            R.string.cl_node_help_drop,
            R.string.cl_node_help_edit,
            R.string.cl_node_help_zoom,
            R.string.cl_node_help_save,
        };
        for (int line : lines) {
            TextView text = new TextView(activity);
            text.setText(activity.getString(line));
            text.setTextColor(Workspace.COLOR_MUTED);
            text.setTextSize(12);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.topMargin = ui.dp(6);
            panel.addView(text, lp);
        }

        TextView close = new TextView(activity);
        close.setText(activity.getString(R.string.cl_node_help_close));
        close.setTextColor(Workspace.SHEET_GOLD);
        close.setTextSize(11);
        close.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
        close.setGravity(android.view.Gravity.CENTER);
        close.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
        close.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(-1, -2);
        closeLp.topMargin = ui.dp(12);
        panel.addView(close, closeLp);

        dialog.setContentView(panel);
        dialog.show();
    }

    void setLandscapeAvailable(boolean available) {
        if (landscapeAvailable == available) return;
        if (!available) closeTransientEditors();
        landscapeAvailable = available;
        refreshContent();
    }

    void applyLanguage() {
        ui.labelControl(add, R.string.cl_node_add);
        ui.labelControl(delete, R.string.cl_node_delete);
        ui.labelControl(unlink, R.string.cl_node_disconnect);
        ui.labelControl(parameters, R.string.cl_node_parameters);
        ui.labelControl(more, R.string.cl_node_more);
        ui.labelControl(duplicate, R.string.cl_node_duplicate);
        ui.labelControl(help, R.string.cl_node_context_help);
        ui.labelControl(organize, R.string.cl_node_organize);
        ui.labelControl(preview, R.string.cl_node_preview);
        ui.labelControl(save, R.string.cl_node_save);
        ((TextView) add.getTag()).setText(R.string.cl_node_add);
        ((TextView) delete.getTag()).setText(R.string.cl_node_delete);
        ((TextView) unlink.getTag()).setText(R.string.cl_node_disconnect);
        ((TextView) parameters.getTag()).setText(R.string.cl_node_parameters);
        ((TextView) more.getTag()).setText(R.string.cl_node_more);
        zoomReset.setContentDescription(activity.getString(R.string.cl_node_fit));
        zoomIn.setContentDescription(activity.getString(R.string.cl_node_zoom_in));
        zoomOut.setContentDescription(activity.getString(R.string.cl_node_zoom_out));
        grid.setContentDescription(activity.getString(R.string.cl_node_canvas));
        refreshContent();
    }

    void refreshContent() {
        boolean active = landscapeAvailable && session.graph() != null;
        boolean empty = active && session.graph().nodes().isEmpty()
                && session.graph().annotations().isEmpty();
        grid.setVisibility(active ? VISIBLE : GONE);
        bar.setVisibility(active ? VISIBLE : GONE);
        emptyState.setVisibility(empty ? VISIBLE : GONE);
        // The centered ADD NODE overlay replaces the old one-line hint when the
        // diagram is loaded but empty, so the canvas never looks dead.
        hint.setVisibility(!active ? VISIBLE : GONE);
        hint.setText(!landscapeAvailable ? R.string.cl_node_landscape_required
                : session.loadFailed() ? R.string.cl_node_load_failed
                : session.graph() == null ? R.string.cl_node_choose_lua : R.string.cl_node_empty);
        if (active && grid.selectedAnnotation != null && !session.graph().annotations().contains(grid.selectedAnnotation))
            grid.selectedAnnotation = null;
        delete.setEnabled(active && (grid.selected != null || grid.selectedAnnotation != null));
        unlink.setEnabled(active && grid.selected != null && session.graph().hasConnections(grid.selected));
        delete.setAlpha(delete.isEnabled() ? 1f : 0.45f);
        restyleBarButton(delete);
        unlink.setAlpha(unlink.isEnabled() ? 1f : 0.45f);
        restyleBarButton(unlink);
        parameters.setEnabled(active && ((grid.selectedAnnotation != null) || (grid.selected != null
                && (grid.selected.kind.parameterType != null || grid.selected.kind.inputCount() > 0))));
        parameters.setAlpha(parameters.isEnabled() ? 1f : 0.45f);
        restyleBarButton(parameters);
        duplicate.setEnabled(active && grid.selected != null && !grid.selected.kind.isEvent()
                && session.graph().nodes().size() < NodeGraph.MAX_NODES);
        help.setEnabled(active && grid.selected != null);
        organize.setEnabled(active);
        duplicate.setAlpha(duplicate.isEnabled() ? 1f : 0.45f);
        help.setAlpha(help.isEnabled() ? 1f : 0.45f);
        preview.setEnabled(active);
        updateSaveState();
        grid.labelsChanged();
        grid.invalidate();
    }

    private void restyleBarButton(View button) {
        View caption = (View) button.getTag();
        if (caption == null) return;
        boolean accent = button == add;
        ((TextView) caption).setTextColor(accent ? Workspace.COLOR_FOLDER
                : button.isEnabled() ? Workspace.COLOR_TEXT : Workspace.COLOR_MUTED);
    }

    void openNodeDialog(Dialog dialog, View panel, int widthDp, int heightDp,
                                Runnable onDismiss) {
        registerDialog(dialog, onDismiss);
        showDialogWindow(dialog, panel, widthDp, heightDp);
    }

    void showDialogWindow(Dialog dialog, View panel, int widthDp, int heightDp) {
        dialog.setContentView(panel);
        dialog.setCanceledOnTouchOutside(true);
        panel.requestFocus();
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.45f);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            android.util.DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
            int availableHeight = Math.min(metrics.heightPixels, getRootView().getHeight());
            if (availableHeight <= 0) availableHeight = metrics.heightPixels;
            window.setLayout(Math.min(ui.dp(widthDp), Math.max(1, metrics.widthPixels - ui.dp(24))),
                    heightDp == WindowManager.LayoutParams.WRAP_CONTENT
                            ? WindowManager.LayoutParams.WRAP_CONTENT
                            : Math.min(ui.dp(heightDp), Math.max(1, availableHeight - ui.dp(24))));
        }
    }

    boolean canOpenNodeDialog() {
        return landscapeAvailable && session.graph() != null && catalogDialog == null && !parameterDialogs.hasInlineEditor() && isShown()
                && !activity.isFinishing() && !activity.isDestroyed();
    }


    private void showDisconnectOptions() {
        if (!canOpenNodeDialog() || grid.selected == null) return;
        final NodeGraph current = session.graph();
        final NodeGraph.Node node = grid.selected;
        List<NodeGraph.Connection> connections = current.connectionsOf(node);
        if (connections.isEmpty()) return;
        if (connections.size() == 1) {
            if (current.disconnectConnection(connections.get(0))) {
                grid.pending = null;
                refreshContent();
            }
            return;
        }
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        LinearLayout panel = ui.dialogPanel();
        CodeLoveDialogHeader heading = new CodeLoveDialogHeader(activity,
                activity.getString(R.string.cl_node_disconnect), android.R.string.cancel,
                WorkspaceIconView.CHECK, R.string.cl_node_disconnect, false);
        heading.close.setOnClickListener(v -> dialog.dismiss());
        panel.addView(heading);

        LinearLayout choices = new LinearLayout(activity);
        choices.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(choices, new ScrollView.LayoutParams(-1, -2));
        // Measure the actual rows, including wrapped labels. Keep the header fixed,
        // and scroll all selection controls together on short landscape displays.
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1f));

        java.util.ArrayList<android.widget.CheckBox> checks = new java.util.ArrayList<>();
        TextView selectAll = ui.control();
        selectAll.setTextColor(Workspace.COLOR_TEXT);
        selectAll.setBackground(ui.surface(Workspace.COLOR_FIELD, 8));
        TextView count = ui.catalogText("", 12, Workspace.COLOR_MUTED);
        count.setPadding(0, ui.dp(4), 0, 0);
        Runnable update = () -> {
            int selectedCount = 0;
            for (android.widget.CheckBox check : checks) if (check.isChecked()) selectedCount++;
            heading.primary.setEnabled(selectedCount > 0);
            selectAll.setText(selectedCount == connections.size()
                    ? R.string.cl_node_disconnect_clear : R.string.cl_node_disconnect_all);
            count.setText(activity.getString(R.string.cl_node_disconnect_count, selectedCount, connections.size()));
        };
        for (NodeGraph.Connection edge : connections) {
            boolean incoming = edge.to == node;
            NodeGraph.Node other = incoming ? edge.from : edge.to;
            String port = edge.port < 0 ? ui.executionLabel(edge.from.kind, -1 - edge.port)
                    : ui.inputLabel(edge.to, edge.port);
            String label = activity.getString(incoming ? R.string.cl_node_disconnect_incoming
                    : R.string.cl_node_disconnect_outgoing, port, ui.connectionNodeLabel(current, other));
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(ui.dp(10), ui.dp(2), ui.dp(10), ui.dp(2));
            row.setBackground(ui.surface(Workspace.COLOR_FIELD, 8));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.bottomMargin = ui.dp(6);
            choices.addView(row, params);
            checks.add(CodeLoveModal.checkboxRow(activity, row, label, false, update));
        }
        selectAll.setOnClickListener(v -> {
            boolean all = true;
            for (android.widget.CheckBox check : checks) all &= check.isChecked();
            for (android.widget.CheckBox check : checks) check.setChecked(!all);
        });
        choices.addView(selectAll, new LinearLayout.LayoutParams(-1, ui.dp(40)));
        choices.addView(count);
        heading.primary.setOnClickListener(v -> {
            if (session.graph() != current || !current.nodes().contains(node)) {
                dialog.dismiss();
                return;
            }
            for (int i = 0; i < checks.size(); i++)
                if (checks.get(i).isChecked()) current.disconnectConnection(connections.get(i));
            grid.pending = null;
            dialog.dismiss();
            refreshContent();
        });
        update.run();
        openNodeDialog(dialog, panel, 460, WindowManager.LayoutParams.WRAP_CONTENT, null);
    }

    private void showParameters() {
        if (!canOpenNodeDialog()) return;
        if (grid.selectedAnnotation != null) {
            showGroupEditor(grid.selectedAnnotation);
            return;
        }
        if (grid.selected == null) return;
        NodeGraph current = session.graph();
        NodeGraph.Node node = grid.selected;
        parameterDialogs.show(current, node);
    }

    private void showPreview() {
        if (!canOpenNodeDialog()) return;
        NodeGraph.Preview result = session.graph().preview();
        if (result.invalidDeltaScope) {
            if (result.scopeKind == NodeGraph.Kind.FUNCTION)
                CodeLoveNotice.show(activity, R.string.cl_node_function_name_invalid);
            else CodeLoveNotice.show(activity, result.scopeKind == NodeGraph.Kind.LOOP_INDEX
                    ? R.string.cl_node_loop_scope : result.scopeKind != null && result.scopeKind != NodeGraph.Kind.UPDATE
                    ? R.string.cl_node_scope_value : R.string.cl_node_delta_scope);
            return;
        }
        if (result.tooLarge) {
            CodeLoveNotice.show(activity, R.string.cl_node_code_too_large);
            return;
        }
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        LinearLayout panel = ui.dialogPanel();
        CodeLoveDialogHeader heading = new CodeLoveDialogHeader(activity,
                activity.getString(R.string.cl_node_preview), R.string.cl_close,
                WorkspaceIconView.COPY, R.string.cl_node_copy_code, true);
        panel.addView(heading);
        TextView notice = ui.catalogText(activity.getString(R.string.cl_node_preview_notice),
                12, Workspace.COLOR_MUTED);
        panel.addView(notice);
        if (result.disconnectedActions > 0) {
            TextView warning = ui.catalogText(activity.getString(R.string.cl_node_unconnected,
                    result.disconnectedActions), 12, Workspace.COLOR_FOLDER);
            warning.setPadding(0, ui.dp(4), 0, 0);
            panel.addView(warning);
        }
        LinearLayout.LayoutParams source = new LinearLayout.LayoutParams(-1, 0, 1f);
        source.setMargins(0, ui.dp(6), 0, ui.dp(6));
        final io.github.rosemoe.sora.widget.CodeEditor code;
        if (result.code.isEmpty()) {
            code = null;
            TextView empty = ui.catalogText(activity.getString(R.string.cl_node_preview_empty),
                    13, Workspace.COLOR_MUTED);
            empty.setGravity(Gravity.CENTER);
            panel.addView(empty, source);
        } else {
            code = new io.github.rosemoe.sora.widget.CodeEditor(activity);
            code.setEditable(false);
            code.setTypefaceText(Typeface.MONOSPACE);
            code.setTextSize(13f);
            code.setTabWidth(4);
            code.setWordwrap(true);
            code.setScalable(false);
            code.setLineNumberEnabled(true);
            code.setDividerWidth(0f);
            code.setHighlightCurrentLine(false);
            code.setColorScheme(CodeEditor.createSoraColorScheme());
            code.setText(result.code);
            FrameLayout frame = new FrameLayout(activity);
            frame.setPadding(ui.dp(1), ui.dp(1), ui.dp(1), ui.dp(1));
            frame.setBackground(ui.surface(Workspace.COLOR_BORDER, 9));
            frame.setClipToOutline(true);
            frame.addView(code, new LayoutParams(-1, -1));
            panel.addView(frame, source);
        }
        CodeLoveDialogHeader.Action copy = heading.primary;
        copy.setEnabled(code != null);
        copy.setOnClickListener(v -> {
            if (code == null) return;
            android.content.ClipboardManager clipboard =
                    (android.content.ClipboardManager) activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Lua", result.code));
                // Android 13+ already provides clipboard confirmation.
                if (android.os.Build.VERSION.SDK_INT < 33) {
                    CodeLoveNotice.show(activity, R.string.cl_node_code_copied);
                }
            }
        });
        heading.close.setOnClickListener(v -> dialog.dismiss());
        openNodeDialog(dialog, panel, 520, 360, () -> { if (code != null) code.release(); });
        if (code != null) code.post(() -> {
            if (dialog.isShowing()) code.setEditorLanguage(new CodeLoveLuaLanguage());
        });
    }

    private void showOrganization() {
        if (!canOpenNodeDialog()) return;
        NodeGraph current = session.graph();
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        LinearLayout panel = ui.dialogPanel();
        CodeLoveDialogHeader heading = new CodeLoveDialogHeader(activity,
                activity.getString(R.string.cl_node_organize), android.R.string.cancel, -1, 0, false);
        heading.close.setOnClickListener(view -> dialog.dismiss());
        panel.addView(heading);
        int[] labels = {R.string.cl_node_add_group, R.string.cl_node_auto_arrange};
        int[] icons = {WorkspaceIconView.PLUS, WorkspaceIconView.NODE};
        for (int i = 0; i < labels.length; i++) {
            final int action = i;
            LinearLayout item = new LinearLayout(activity);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(ui.dp(12), 0, ui.dp(12), 0);
            item.setBackground(ui.surface(Workspace.COLOR_FIELD, 8));
            item.setFocusable(true);
            WorkspaceIconView icon = new WorkspaceIconView(activity, icons[i], Workspace.COLOR_FOLDER);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20));
            iconParams.rightMargin = ui.dp(10);
            item.addView(icon, iconParams);
            TextView label = ui.catalogText(activity.getString(labels[i]), 13, Workspace.COLOR_TEXT);
            item.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
            item.setContentDescription(activity.getString(labels[i]));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, ui.dp(44));
            p.topMargin = ui.dp(4);
            panel.addView(item, p);
            item.setOnClickListener(view -> {
                dialog.dismiss();
                post(() -> {
                    if (session.graph() != current || !canOpenNodeDialog()) return;
                    if (action == 0) showGroupEditor(null);
                    else CodeLoveModal.confirm(activity, activity.getString(R.string.cl_node_auto_arrange),
                            activity.getString(R.string.cl_node_auto_arrange_detail),
                            activity.getString(R.string.cl_node_arrange_action), () -> {
                                if (session.graph() != current) return;
                                if (!current.arrange(NodeEditorCanvas.W, grid::height)) {
                                    CodeLoveNotice.show(activity, R.string.cl_node_arrange_unavailable);
                                    return;
                                }
                                grid.pending = null;
                                if (grid.selected != null) grid.center(grid.selected);
                                else if (!current.nodes().isEmpty()) grid.center(current.nodes().get(0));
                                refreshContent();
                            }, () -> {});
                });
            });
        }
        openNodeDialog(dialog, panel, 360, WindowManager.LayoutParams.WRAP_CONTENT, null);
    }

    private void showGroupEditor(NodeGraph.Annotation original) {
        if (!canOpenNodeDialog()) return;
        NodeGraph current = session.graph();
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        LinearLayout panel = ui.dialogPanel();
        int title = original == null ? R.string.cl_node_add_group : R.string.cl_node_edit_group;
        CodeLoveDialogHeader heading = new CodeLoveDialogHeader(activity, activity.getString(title),
                android.R.string.cancel, WorkspaceIconView.CHECK, R.string.cl_node_apply_parameter, false);
        heading.close.setOnClickListener(view -> dialog.dismiss());
        View[] cells = new View[4];
        EditText[] fields = new EditText[3];
        EditText text = new EditText(activity);
        text.setTextSize(14);
        text.setTextColor(Workspace.COLOR_TEXT);
        text.setHintTextColor(Workspace.COLOR_MUTED);
        text.setHint(R.string.cl_node_group_name);
        text.setSingleLine(true);
        text.setImeOptions(EditorInfo.IME_ACTION_DONE
                | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        text.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        text.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
        text.setBackground(ui.surface(Workspace.COLOR_FIELD, 8));
        ui.applyParameterSelectionAppearance(text);
        text.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(NodeGraph.MAX_TEXT_LENGTH)});
        if (original != null) text.setText(original.text);
        cells[0] = fields[0] = text;
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(-1, ui.dp(48));
        nameParams.setMargins(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        panel.addView(text, nameParams);
        LinearLayout dimensions = new LinearLayout(activity);
        dimensions.setPadding(0, 0, 0, ui.dp(4));
        EditText[] sizes = new EditText[2];
        for (int i = 0; i < 2; i++) {
            LinearLayout cell = new LinearLayout(activity);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
            int label = i == 0 ? R.string.cl_node_graphics_width_input : R.string.cl_node_graphics_height_input;
            cell.addView(ui.catalogText(activity.getString(label), 12, Workspace.COLOR_MUTED));
            EditText field = new EditText(activity);
            sizes[i] = field;
            fields[i + 1] = field;
            cells[i + 1] = cell;
            field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            field.setSingleLine(true);
            field.setImeOptions(EditorInfo.IME_ACTION_DONE
                    | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
            field.setTextSize(14);
            field.setTextColor(Workspace.COLOR_TEXT);
            field.setGravity(Gravity.CENTER);
            field.setBackground(ui.surface(Workspace.COLOR_FIELD, 8));
            ui.applyParameterSelectionAppearance(field);
            float initial = original != null ? (i == 0 ? original.width : original.height)
                    : i == 0 ? 420 : 320;
            field.setText(Integer.toString(Math.round(initial)));
            field.setContentDescription(activity.getString(label));
            cell.addView(field, new LinearLayout.LayoutParams(-1, ui.dp(48)));
            dimensions.addView(cell, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        panel.addView(dimensions);
        cells[3] = ui.catalogText(activity.getString(R.string.cl_node_group_hint), 12, Workspace.COLOR_MUTED);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(-1, -2);
        hintParams.setMargins(ui.dp(4), 0, ui.dp(4), ui.dp(4));
        panel.addView(cells[3], hintParams);
        TextView error = ui.catalogText("", 12, Workspace.COLOR_DANGER);
        error.setVisibility(View.GONE);
        panel.addView(error);
        heading.primary.setOnClickListener(view -> {
            if (session.graph() != current || (original != null && !current.annotations().contains(original))) {
                dialog.dismiss(); return;
            }
            float width, height;
            try {
                width = Integer.parseInt(sizes[0].getText().toString());
                height = Integer.parseInt(sizes[1].getText().toString());
            } catch (NumberFormatException invalid) {
                error.setText(R.string.cl_node_annotation_invalid);
                error.setVisibility(View.VISIBLE);
                return;
            }
            String value = text.getText().toString();
            if (original == null) {
                float x = grid.selected != null ? grid.selected.x - 20
                        : grid.worldX(grid.getWidth() / 2f) - width / 2f;
                float y = grid.selected != null ? grid.selected.y - 48
                        : grid.worldY(grid.getHeight() / 2f) - height / 2f;
                grid.selectedAnnotation = current.addAnnotation(x, y, width, height, value);
                if (grid.selectedAnnotation == null) {
                    error.setText(R.string.cl_node_annotation_invalid);
                    error.setVisibility(View.VISIBLE);
                    return;
                }
            } else if (!current.updateAnnotation(original, width, height, value)) {
                error.setText(R.string.cl_node_annotation_invalid);
                error.setVisibility(View.VISIBLE);
                return;
            }
            grid.selected = grid.pending = null;
            dialog.dismiss();
            refreshContent();
        });
        parameterDialogs.openAdaptiveParameters(dialog, panel, heading, cells, fields, null);
    }

    private void duplicateSelected() {
        if (session.graph() == null || grid.selected == null || grid.selected.kind.isEvent()) return;
        NodeGraph.Node original = grid.selected;
        float x = original.x + NodeEditorCanvas.W + 24f;
        float y = session.graph().freeNodeY(x, original.y + 24f, NodeEditorCanvas.W,
                grid.height(original), grid::height);
        if (Float.isNaN(y)) {
            CodeLoveNotice.show(activity, R.string.cl_node_placement_unavailable);
            return;
        }
        NodeGraph.Node copy = session.graph().duplicate(original, x, y);
        if (copy == null) CodeLoveNotice.show(activity, R.string.cl_node_add_unavailable);
        else {
            grid.selected = copy;
            grid.selectedAnnotation = null;
            grid.pending = null;
            grid.center(copy);
        }
        refreshContent();
    }

    void chooseConnectedInput(NodeGraph current, NodeGraph.Node source, int output,
            NodeGraph.Kind kind, float x, float y) {
        int first = current.newConnectionInput(source, output, kind);
        if (first == -2) return;
        if (first == -1) {
            addConnectedNode(current, source, output, kind, first, x, y);
            return;
        }
        java.util.ArrayList<Integer> ports = new java.util.ArrayList<>();
        for (int i = 0; i < kind.inputCount(); i++)
            if (kind.inputAt(i).type.accepts(source.kind.dataOutputType)) ports.add(i);
        if (ports.size() == 1) {
            addConnectedNode(current, source, output, kind, first, x, y);
            return;
        }
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        LinearLayout panel = ui.dialogPanel();
        CodeLoveDialogHeader heading = new CodeLoveDialogHeader(activity,
                activity.getString(R.string.cl_node_choose_input), android.R.string.cancel, -1, 0, false);
        heading.close.setOnClickListener(v -> dialog.dismiss());
        panel.addView(heading);
        ScrollView scroll = new ScrollView(activity);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        NodeGraph.Node example = new NodeGraph.Node(kind, 0, 0);
        for (int port : ports) {
            TextView item = ui.catalogText(ui.inputLabel(example, port), 14, Workspace.COLOR_TEXT);
            item.setPadding(ui.dp(12), 0, ui.dp(12), 0);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setBackground(ui.surface(Workspace.COLOR_FIELD, 8));
            item.setFocusable(true);
            item.setOnClickListener(v -> {
                dialog.dismiss();
                releaseDialog(dialog);
                addConnectedNode(current, source, output, kind, port, x, y);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, ui.dp(42));
            params.bottomMargin = ui.dp(4);
            list.addView(item, params);
        }
        scroll.addView(list);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1f));
        openNodeDialog(dialog, panel, 340, WindowManager.LayoutParams.WRAP_CONTENT, null);
    }

    private void addConnectedNode(NodeGraph current, NodeGraph.Node source, int output,
            NodeGraph.Kind kind, int input, float x, float y) {
        if (session.graph() != current || !canOpenNodeDialog()) return;
        float height = grid.height(kind);
        // Place the new node at the released cable, not over an existing card.
        float top = current.freeNodeY(x, y - NodeEditorCanvas.PORT_Y, NodeEditorCanvas.W, height, grid::height);
        if (Float.isNaN(top)) {
            CodeLoveNotice.show(activity, R.string.cl_node_placement_unavailable);
            return;
        }
        NodeGraph.Node node = current.addConnected(source, output, kind, input, x, top);
        if (node == null) CodeLoveNotice.show(activity, R.string.cl_node_invalid_connection);
        else {
            grid.selected = node;
            grid.selectedAnnotation = null;
            grid.pending = null;
            grid.center(node);
        }
        refreshContent();
    }

    void addNode(NodeGraph.Kind kind) {
        float x = grid.worldX(grid.getWidth() * 0.5f) - NodeEditorCanvas.W / 2f;
        float nodeHeight = grid.height(kind);
        float y = session.graph().freeNodeY(x, grid.worldY(grid.getHeight() * 0.5f) - nodeHeight / 2f,
                NodeEditorCanvas.W, nodeHeight, grid::height);
        if (Float.isNaN(y)) {
            CodeLoveNotice.show(activity, R.string.cl_node_placement_unavailable);
            return;
        }
        NodeGraph.Node n = session.graph().add(kind, x, y);
        if (n == null) CodeLoveNotice.show(activity, R.string.cl_node_add_unavailable);
        else {
            grid.selected = n;
            grid.selectedAnnotation = null;
            grid.pending = null;
            grid.center(n);
        }
        refreshContent();
    }

    /** Adds a node with its header under the point the user tapped. */
    void addNodeAt(NodeGraph.Kind kind, float worldX, float worldY) {
        if (session.graph() == null || kind == null) return;
        float x = worldX - NodeEditorCanvas.W / 2f;
        float nodeHeight = grid.height(kind);
        float y = session.graph().freeNodeY(x, worldY - 20f, NodeEditorCanvas.W, nodeHeight, grid::height);
        if (Float.isNaN(y)) {
            addNode(kind);
            return;
        }
        NodeGraph.Node n = session.graph().add(kind, x, y);
        if (n == null) {
            CodeLoveNotice.show(activity, R.string.cl_node_add_unavailable);
            return;
        }
        grid.selected = n;
        grid.selectedAnnotation = null;
        grid.pending = null;
        refreshContent();
    }

    /**
     * One-tap starters for an empty canvas (the LuaNodeEditor "nodes
     * library" idea): the handful of nodes every script begins with.
     */
    private static final NodeGraph.Kind[] QUICK_STARTERS = {
        NodeGraph.Kind.DRAW, NodeGraph.Kind.LOAD, NodeGraph.Kind.UPDATE,
        NodeGraph.Kind.GRAPHICS_RECTANGLE, NodeGraph.Kind.GRAPHICS_PRINT,
        NodeGraph.Kind.PRINT, NodeGraph.Kind.IF, NodeGraph.Kind.GET_NUMBER,
    };

    /** Short chip captions: full node titles do not fit a one-tap button. */
    private static String quickLabel(NodeGraph.Kind kind) {
        switch (kind) {
            case GRAPHICS_RECTANGLE: return "rectangle";
            case GRAPHICS_PRINT: return "text";
            case GET_NUMBER: return "variable";
            default: break;
        }
        return kind.title;
    }

    private TextView quickStarter(NodeGraph.Kind kind) {
        TextView chip = ui.control();
        chip.setText(quickLabel(kind));
        chip.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        chip.setTextSize(10);
        chip.setTextColor(Workspace.COLOR_TEXT);
        chip.setSingleLine(true);
        chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chip.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        chip.setOnClickListener(v -> addNode(kind));
        return chip;
    }

    private LinearLayout.LayoutParams quickStarterParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ui.dp(32), 1f);
        p.leftMargin = ui.dp(3);
        p.rightMargin = ui.dp(3);
        return p;
    }

    /** Three starters per row so every caption fits without ellipsizing. */
    private LinearLayout quickStartRow(int from) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        for (int i = from; i < Math.min(QUICK_STARTERS.length, from + 3); i++)
            row.addView(quickStarter(QUICK_STARTERS[i]), quickStarterParams());
        return row;
    }

    @Override protected void onDetachedFromWindow() {
        closeTransientEditors();
        super.onDetachedFromWindow();
    }

    void applyAppearance() {
        hint.setTextColor(Workspace.COLOR_MUTED);
        addIcon.setAppearanceColor(Workspace.COLOR_FOLDER);
        deleteIcon.setAppearanceColor(Workspace.COLOR_TEXT);
        unlinkIcon.setAppearanceColor(Workspace.COLOR_TEXT);
        parametersIcon.setAppearanceColor(Workspace.COLOR_TEXT);
        duplicateIcon.setAppearanceColor(Workspace.COLOR_TEXT);
        helpIcon.setAppearanceColor(Workspace.COLOR_TEXT);
        organizeIcon.setAppearanceColor(Workspace.COLOR_TEXT);
        previewIcon.setAppearanceColor(Workspace.COLOR_TEXT);
        saveStatus.setBackground(ui.surface(Workspace.COLOR_FIELD, 8));
        moreIcon.setAppearanceColor(Workspace.COLOR_TEXT);
        bar.setBackground(ui.surface(Workspace.COLOR_PANEL, 0));
        updateSaveState();
        for (View control : new View[]{zoomReset, zoomIn, zoomOut})
            control.setBackground(ui.surface(Workspace.COLOR_FIELD, 9));
        for (View button : barButtons) {
            TextView caption = (TextView) button.getTag();
            boolean accent = button == add;
            caption.setTextColor(accent ? Workspace.COLOR_FOLDER
                    : button.isEnabled() ? Workspace.COLOR_TEXT : Workspace.COLOR_MUTED);
            button.setBackground(ui.surface(Workspace.COLOR_FIELD, 9));
        }
        zoomReset.setTextColor(Workspace.COLOR_TEXT);
        grid.setBackground(ui.surface(Workspace.COLOR_OUTER, 8));
        grid.setClipToOutline(true);
        grid.invalidate();
    }

    void updateZoom() {
        if (zoomReset != null) zoomReset.setText(Math.round(grid.zoom() * 100f) + "%");
    }


    NodeGraph currentGraph() { return session.graph(); }
    ProjectStorage currentStorage() { return session.storage(); }
    NodeEditorCanvas canvas() { return grid; }
    boolean isLandscapeAvailable() { return landscapeAvailable; }
    boolean wasDirty() { return lastDirty; }

    void setFile(File file, EditorRecoveryStore.Target target, ProjectStorage storage, String originalLua) {
        session.setFile(file, target, storage, originalLua);
    }

    void reconcileFile(File file, EditorRecoveryStore.Target target, ProjectStorage storage, String current) {
        session.reconcileFile(file, target, storage, current);
    }

    boolean isCurrentGraph(NodeGraph expected) { return session.isCurrentGraph(expected); }
    boolean hasSourceConflict() { return session.hasSourceConflict(); }
    boolean showsDiagram() { return session.showsDiagram(); }
    boolean hasOtherDirtyGraphs() { return session.hasOtherDirtyGraphs(); }
    boolean hasDirtyGraphs() { return session.hasDirtyGraphs(); }
    NodeGraph.SourceBinding playbackBinding() { return session.playbackBinding(); }
    NodeGraph.Preview playbackPreview(EditorRecoveryStore.Target target) {
        return landscapeAvailable ? session.playbackPreview(target) : null;
    }

    void forgetDeletedGraph(File file, EditorRecoveryStore.Target target) {
        session.forgetDeletedGraph(file, target);
    }

    void sourceUnavailable() { session.sourceUnavailable(); }
    void metadataWritten(NodeGraph expected, String metadata) { session.metadataWritten(expected, metadata); }
    void graphSaved(NodeGraph expected) { session.graphSaved(expected); }
    void forgetCleanGraph(File file, EditorRecoveryStore.Target target) { session.forgetCleanGraph(file, target); }
    boolean isDirty(File file, EditorRecoveryStore.Target target) { return session.isDirty(file, target); }

    void clearSession() {
        lastDirty = false;
        session.clear();
    }

    private void resetSessionView() {
        closeTransientEditors();
        grid.selected = grid.pending = null;
        grid.selectedAnnotation = null;
        grid.labelsChanged();
        // Open on the whole diagram, not on its top-left corner.
        grid.fitToContent();
    }

    void showCatalog(NodeGraph.Node source, int output, float x, float y) {
        catalog.showCatalog(source, output, x, y);
    }

    void editInline(NodeGraph current, NodeGraph.Node node, int port, float x, float y) {
        parameterDialogs.editInline(current, node, port, x, y);
    }

    void dismissInlineEditor() { parameterDialogs.dismissInlineEditor(); }

    boolean isCurrentDialog(Dialog dialog) { return catalogDialog == dialog; }

    void registerDialog(Dialog dialog, Runnable onDismiss) {
        catalogDialog = dialog;
        dialog.setOnDismissListener(d -> {
            releaseDialog(dialog);
            if (onDismiss != null) onDismiss.run();
        });
    }

    void releaseDialog(Dialog dialog) {
        if (catalogDialog != dialog) return;
        parameterDialogs.closePicker();
        catalogDialog = null;
    }

    void closeTransientEditors() {
        parameterDialogs.closePicker();
        if (catalogDialog != null) {
            Dialog dialog = catalogDialog;
            dialog.dismiss();
            releaseDialog(dialog);
        }
        dismissInlineEditor();
    }
}
