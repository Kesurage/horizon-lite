// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.util.List;
import java.util.Locale;

/** Nested resource-name and SAF asset pickers scoped to their parameter dialog. */
final class NodeAssetPicker {
    private final Activity activity;
    private final NodeEditorView editor;
    private final NodeEditorPresentation ui;
    private Dialog choiceDialog;
    private PopupWindow typePopup;

    NodeAssetPicker(Activity activity, NodeEditorView editor, NodeEditorPresentation ui) {
        this.activity = activity;
        this.editor = editor;
        this.ui = ui;
    }

    void close() {
        if (choiceDialog != null) choiceDialog.dismiss();
        choiceDialog = null;
        if (typePopup != null) typePopup.dismiss();
        typePopup = null;
    }

    java.util.TreeSet<String> existingNames(NodeGraph current, NodeGraph.Node excluded,
            NodeGraph.Kind kind) {
        java.util.TreeSet<String> names = new java.util.TreeSet<>();
        for (NodeGraph.Node candidate : current.nodes()) {
            if (candidate == excluded) continue;
            if (kind.isPhysics()) {
                if (candidate.kind == NodeGraph.Kind.PHYSICS_BODY) names.add(candidate.text());
            } else if (kind.isAnimation()) {
                if (candidate.kind.isAnimationCreator()) names.add(candidate.text());
            } else if (kind.isTable()) {
                if (candidate.kind == NodeGraph.Kind.TABLE_CREATE) names.add(candidate.text());
            } else if (kind.isMedia()) {
                if (candidate.kind.isMediaLoad() && candidate.kind.category == kind.category)
                    names.add(candidate.text());
            } else if (kind.isVariable() && kind != NodeGraph.Kind.SET_TABLE
                    && candidate.kind == NodeGraph.Kind.SET_TABLE) {
                for (NodeGraph.Property field : candidate.properties()) {
                    if (field.type() == kind.variableType())
                        names.add(candidate.text() + "." + field.name());
                }
            } else if (kind.isVariable() && candidate.kind.isVariable() && candidate.kind.input
                    && candidate.text().indexOf('.') < 0
                    && candidate.kind.variableType() == kind.variableType()) names.add(candidate.text());
        }
        return names;
    }

    FrameLayout pickerButton(int icon, int title) {
        FrameLayout button = ui.iconControl(new WorkspaceIconView(activity, icon, Workspace.COLOR_FOLDER));
        button.setBackground(ui.surface(Workspace.COLOR_FIELD, 8));
        ui.labelControl(button, title);
        return button;
    }

    private LinearLayout pickerRow(EditText field, FrameLayout button) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(field, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44));
        params.leftMargin = ui.dp(4);
        row.addView(button, params);
        return row;
    }

    private boolean pickerCurrent(Dialog parent, Dialog picker, NodeGraph current) {
        return editor.isCurrentDialog(parent) && parent.isShowing() && picker == choiceDialog
                && picker.isShowing() && editor.currentGraph() == current && editor.isShown() && editor.isLandscapeAvailable();
    }

    private Dialog openPicker(Dialog parent, int title, LinearLayout content) {
        if (!editor.isCurrentDialog(parent) || !parent.isShowing()
                || choiceDialog != null || typePopup != null) return null;
        View focused = parent.getCurrentFocus();
        if (focused != null) {
            android.view.inputmethod.InputMethodManager ime =
                    (android.view.inputmethod.InputMethodManager) activity.getSystemService(
                            android.content.Context.INPUT_METHOD_SERVICE);
            if (ime != null) ime.hideSoftInputFromWindow(focused.getWindowToken(), 0);
            focused.clearFocus();
        }
        Dialog picker = new CodeLoveNotice.HostDialog(activity);
        LinearLayout panel = ui.dialogPanel();
        CodeLoveDialogHeader heading = new CodeLoveDialogHeader(activity, activity.getString(title),
                android.R.string.cancel, -1, 0, false);
        heading.close.setOnClickListener(v -> picker.dismiss());
        panel.addView(heading);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        choiceDialog = picker;
        picker.setOnDismissListener(d -> { if (choiceDialog == picker) choiceDialog = null; });
        editor.showDialogWindow(picker, panel, 400, 270);
        Window window = picker.getWindow();
        if (window != null) window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        return picker;
    }

    private void pickerItem(LinearLayout list, String label, int icon, boolean selected, Runnable action) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
        row.setMinimumHeight(ui.dp(44));
        row.setBackground(ui.surface(selected ? Workspace.actionBackground(Workspace.COLOR_FOLDER)
                : Workspace.COLOR_FIELD, 8));
        if (icon >= 0) {
            WorkspaceIconView image = new WorkspaceIconView(activity, icon, Workspace.COLOR_FOLDER);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20));
            params.rightMargin = ui.dp(10);
            row.addView(image, params);
        }
        TextView text = ui.catalogText(label, 14, selected ? Workspace.COLOR_FOLDER : Workspace.COLOR_TEXT);
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1f));
        row.setFocusable(true);
        row.setContentDescription(label);
        row.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = ui.dp(4);
        list.addView(row, params);
    }

    private LinearLayout pickerContent() {
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        return content;
    }

    void showNamePicker(Dialog parent, EditText field, java.util.Collection<String> names, int title) {
        if (names.isEmpty()) return;
        NodeGraph current = editor.currentGraph();
        LinearLayout list = pickerContent();
        Dialog picker = openPicker(parent, title, list);
        if (picker == null) return;
        for (String name : names) pickerItem(list, name, -1, name.contentEquals(field.getText()), () -> {
            if (pickerCurrent(parent, picker, current) && field.isAttachedToWindow()) field.setText(name);
            picker.dismiss();
        });
    }

    /** Small, anchored selector rather than another full parameter dialog. */
    void showPropertyTypePicker(Dialog parent, View anchor, NodeGraph.ValueType selected,
            java.util.function.Consumer<NodeGraph.ValueType> onSelect) {
        if (!editor.isCurrentDialog(parent) || !parent.isShowing()
                || !anchor.isAttachedToWindow() || choiceDialog != null || typePopup != null) return;
        View focused = parent.getCurrentFocus();
        if (focused instanceof EditText) {
            android.view.inputmethod.InputMethodManager ime =
                    (android.view.inputmethod.InputMethodManager) activity.getSystemService(
                            android.content.Context.INPUT_METHOD_SERVICE);
            if (ime != null) ime.hideSoftInputFromWindow(focused.getWindowToken(), 0);
            focused.clearFocus();
        }
        NodeGraph graph = editor.currentGraph();
        LinearLayout list = pickerContent();
        list.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), 0);
        list.setBackground(ui.surface(Workspace.COLOR_PANEL, 10));
        int width = Math.max(anchor.getWidth(), ui.dp(140));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(list, new ScrollView.LayoutParams(-1, -2));
        PopupWindow popup = new PopupWindow(scroll, width,
                WindowManager.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setElevation(ui.dp(7));
        popup.setOutsideTouchable(true);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        for (NodeGraph.ValueType type : new NodeGraph.ValueType[]{
                NodeGraph.ValueType.NUMBER, NodeGraph.ValueType.TEXT, NodeGraph.ValueType.BOOLEAN}) {
            pickerItem(list, ui.valueTypeLabel(type), -1, type == selected, () -> {
                boolean current = typePopup == popup && popup.isShowing()
                        && editor.isCurrentDialog(parent) && parent.isShowing()
                        && editor.currentGraph() == graph && anchor.isAttachedToWindow();
                popup.dismiss();
                if (current) onSelect.accept(type);
            });
        }
        typePopup = popup;
        popup.setOnDismissListener(() -> { if (typePopup == popup) typePopup = null; });
        popup.showAsDropDown(anchor, 0, ui.dp(3));
    }

    LinearLayout resourceNameRow(Dialog dialog, EditText field, java.util.Collection<String> names) {
        if (names.isEmpty()) {
            LinearLayout row = pickerContent();
            row.addView(field, new LinearLayout.LayoutParams(-1, -2));
            return row;
        }
        FrameLayout button = pickerButton(WorkspaceIconView.CHEVRON_DOWN, R.string.cl_node_existing_resources);
        button.setOnClickListener(v -> showNamePicker(dialog, field, names, R.string.cl_node_existing_resources));
        return pickerRow(field, button);
    }

    LinearLayout assetPathRow(Dialog parent, EditText field, NodeGraph.Kind kind) {
        FrameLayout button = pickerButton(WorkspaceIconView.FOLDER, R.string.cl_node_choose_asset);
        button.setEnabled(editor.currentStorage() != null);
        button.setOnClickListener(v -> {
            ProjectStorage storage = editor.currentStorage();
            NodeGraph current = editor.currentGraph();
            if (storage == null) return;
            LinearLayout list = pickerContent();
            Dialog picker = openPicker(parent, R.string.cl_node_choose_asset, list);
            if (picker != null) browseAssets(parent, picker, list, field, storage, current,
                    storage.getRoot(), kind == NodeGraph.Kind.IMAGE_LOAD);
        });
        return pickerRow(field, button);
    }

    private static boolean matchesAsset(String name, boolean image) {
        String lower = name.toLowerCase(Locale.ROOT);
        String[] extensions = image
                ? new String[]{".png", ".jpg", ".jpeg", ".bmp", ".tga", ".hdr", ".dds", ".ktx", ".pkm", ".astc"}
                : new String[]{".ogg", ".oga", ".wav", ".mp3", ".flac", ".mod", ".xm", ".s3m", ".it"};
        for (String extension : extensions) if (lower.endsWith(extension)) return true;
        return false;
    }

    private String assetPath(ProjectStorage storage, File entry) {
        String root = storage.getRoot().getAbsolutePath() + File.separator;
        String path = entry.getAbsolutePath();
        return path.startsWith(root) ? path.substring(root.length()).replace(File.separatorChar, '/') : "";
    }

    private void browseAssets(Dialog parent, Dialog picker, LinearLayout list, EditText field,
            ProjectStorage storage, NodeGraph current, File directory, boolean image) {
        list.removeAllViews();
        TextView loading = ui.catalogText(activity.getString(R.string.cl_node_asset_loading), 13, Workspace.COLOR_MUTED);
        list.addView(loading);
        new Thread(() -> {
            java.util.List<ProjectStorage.Entry> entries;
            try {
                entries = new java.util.ArrayList<>(storage.list(directory));
                entries.sort((a, b) -> a.directory != b.directory ? (a.directory ? -1 : 1)
                        : a.name.compareToIgnoreCase(b.name));
            } catch (java.io.IOException | RuntimeException e) {
                entries = null;
            }
            final java.util.List<ProjectStorage.Entry> found = entries;
            activity.runOnUiThread(() -> {
                if (!pickerCurrent(parent, picker, current) || editor.currentStorage() != storage) return;
                list.removeAllViews();
                String path = assetPath(storage, directory);
                TextView location = ui.catalogText(path.isEmpty() ? "/" : path, 12, Workspace.COLOR_MUTED);
                location.setPadding(0, 0, 0, ui.dp(6));
                list.addView(location);
                if (!directory.equals(storage.getRoot()))
                    pickerItem(list, "..", WorkspaceIconView.FOLDER, false,
                            () -> browseAssets(parent, picker, list, field, storage, current,
                                    directory.getParentFile(), image));
                if (found == null) {
                    list.addView(ui.catalogText(activity.getString(R.string.cl_node_asset_error), 13, Workspace.COLOR_DANGER));
                    return;
                }
                int count = 0;
                for (ProjectStorage.Entry entry : found) {
                    if (NodeGraphStore.DIRECTORY.equals(entry.name)) continue;
                    if (!entry.directory && !matchesAsset(entry.name, image)) continue;
                    count++;
                    pickerItem(list, entry.name, entry.directory ? WorkspaceIconView.FOLDER : -1,
                            !entry.directory && assetPath(storage, entry.file).contentEquals(field.getText()), () -> {
                        if (!pickerCurrent(parent, picker, current) || editor.currentStorage() != storage) return;
                        if (entry.directory) {
                            browseAssets(parent, picker, list, field, storage, current, entry.file, image);
                        } else {
                            list.removeAllViews();
                            list.addView(ui.catalogText(activity.getString(R.string.cl_node_asset_loading), 13, Workspace.COLOR_MUTED));
                            new Thread(() -> {
                                boolean valid;
                                try {
                                    storage.verifyExplorerDocument(entry.file, entry.documentId, false);
                                    valid = true;
                                } catch (java.io.IOException | RuntimeException e) { valid = false; }
                                final boolean verified = valid;
                                activity.runOnUiThread(() -> {
                                    if (!pickerCurrent(parent, picker, current) || editor.currentStorage() != storage) return;
                                    if (verified && field.isAttachedToWindow()) {
                                        String relative = assetPath(storage, entry.file);
                                        NodeGraph.Kind loadKind = image ? NodeGraph.Kind.IMAGE_LOAD : NodeGraph.Kind.AUDIO_LOAD;
                                        if (NodeGraph.validatedParameter(loadKind, 0, relative) != null) {
                                            field.setText(relative);
                                            picker.dismiss();
                                        } else {
                                            picker.dismiss();
                                            CodeLoveNotice.show(activity, R.string.cl_node_invalid_parameter);
                                        }
                                    } else browseAssets(parent, picker, list, field, storage, current, directory, image);
                                });
                            }, "CodeLove-asset-verify").start();
                        }
                    });
                }
                if (count == 0) list.addView(ui.catalogText(activity.getString(R.string.cl_node_asset_empty), 13, Workspace.COLOR_MUTED));
            });
        }, "CodeLove-asset-list").start();
    }
}
