// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Locale;

/** Searchable node catalog and node-specific help. */
final class NodeEditorCatalog {
    private final Activity activity;
    private final NodeEditorView editor;
    private final NodeEditorPresentation ui;

    NodeEditorCatalog(Activity activity, NodeEditorView editor, NodeEditorPresentation ui) {
        this.activity = activity;
        this.editor = editor;
        this.ui = ui;
    }

    void showCatalog() {
        showCatalog(null, 0, 0, 0);
    }

    private NodeGraph.Kind compatibleCatalogVariant(NodeGraph current, NodeGraph.Node source,
            int output, NodeGraph.Kind family) {
        NodeGraph.Kind preferred = family == NodeGraph.Kind.EQUAL ? NodeGraph.Kind.EQUAL_NUMBER : family;
        if (source == null || current.newConnectionInput(source, output, preferred) != -2) return preferred;
        for (NodeGraph.Kind kind : NodeGraph.Kind.values())
            if (kind.catalogKind() == family && current.newConnectionInput(source, output, kind) != -2) return kind;
        return null;
    }

    void showCatalog(NodeGraph.Node source, int output, float dropX, float dropY) {
        if (!editor.canOpenNodeDialog()) return;
        final NodeGraph current = editor.currentGraph();
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        editor.registerDialog(dialog, null);
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        panel.setBackground(ui.surface(Workspace.COLOR_PANEL, 16));
        panel.setClipToOutline(true);
        panel.setFocusableInTouchMode(true);

        // Match the shared dialog header and let search fill the row beneath it.
        CodeLoveDialogHeader heading = new CodeLoveDialogHeader(activity,
                activity.getString(R.string.cl_node_catalog), android.R.string.cancel, -1, 0, false);
        heading.close.setOnClickListener(v -> dialog.dismiss());
        panel.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        EditText search = new EditText(activity);
        search.setSingleLine(true);
        search.setTextSize(13);
        search.setTextColor(Workspace.COLOR_TEXT);
        search.setHintTextColor(Workspace.COLOR_MUTED);
        search.setHint(R.string.cl_node_search);
        search.setContentDescription(activity.getString(R.string.cl_node_search));
        search.setPadding(ui.dp(10), 0, ui.dp(10), 0);
        search.setBackground(ui.surface(Workspace.COLOR_FIELD, 10));
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_DONE);
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1, ui.dp(38));
        searchParams.bottomMargin = ui.dp(4);
        panel.addView(search, searchParams);
        if (source != null) {
            TextView context = ui.catalogText(activity.getString(R.string.cl_node_compatible_catalog),
                    12, Workspace.COLOR_FOLDER);
            context.setPadding(ui.dp(4), ui.dp(3), ui.dp(4), ui.dp(6));
            panel.addView(context);
        }
        search.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) return false;
            android.view.inputmethod.InputMethodManager ime =
                    (android.view.inputmethod.InputMethodManager) activity.getSystemService(
                            android.content.Context.INPUT_METHOD_SERVICE);
            if (ime != null) ime.hideSoftInputFromWindow(search.getWindowToken(), 0);
            panel.requestFocus();
            return true;
        });

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(false);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new ScrollView.LayoutParams(-1, -2));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        java.util.EnumSet<NodeGraph.Category> expanded = java.util.EnumSet.noneOf(NodeGraph.Category.class);
        Runnable filter = () -> {
            list.removeAllViews();
            String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            boolean any = false;
            for (NodeGraph.Category group : NodeGraph.Category.values()) {
                boolean action = group != NodeGraph.Category.EVENTS;
                String category = activity.getString(ui.catalogCategoryLabel(group));
                java.util.ArrayList<NodeGraph.Kind> matches = new java.util.ArrayList<>();
                for (NodeGraph.Kind kind : NodeGraph.Kind.values()) {
                    if (kind.category != group || kind.catalogKind() != kind
                            || compatibleCatalogVariant(current, source, output, kind) == null) continue;
                    boolean matched = ui.familyTitle(kind).toLowerCase(Locale.ROOT).contains(query)
                            || category.toLowerCase(Locale.ROOT).contains(query);
                    if (!matched) for (NodeGraph.Kind variant : NodeGraph.Kind.values()) {
                        if (variant.catalogKind() == kind && (variant.title.toLowerCase(Locale.ROOT).contains(query)
                                || ui.variantLabel(variant).toLowerCase(Locale.ROOT).contains(query))) {
                            matched = true;
                            break;
                        }
                    }
                    if (matched) matches.add(kind);
                }
                if (matches.isEmpty()) continue;
                any = true;
                boolean open = source != null || !query.isEmpty() || expanded.contains(group);
                LinearLayout section = new LinearLayout(activity);
                section.setOrientation(LinearLayout.VERTICAL);
                LinearLayout header = new LinearLayout(activity);
                header.setGravity(Gravity.CENTER_VERTICAL);
                header.setPadding(ui.dp(10), 0, ui.dp(10), 0);
                header.setBackground(ui.surface(Workspace.COLOR_FIELD, 9));
                WorkspaceIconView categoryIcon = new WorkspaceIconView(activity,
                        action ? WorkspaceIconView.CODE : WorkspaceIconView.NODE, ui.categoryColor(group));
                LinearLayout.LayoutParams categoryIconParams = new LinearLayout.LayoutParams(ui.dp(19), ui.dp(19));
                categoryIconParams.rightMargin = ui.dp(9);
                header.addView(categoryIcon, categoryIconParams);
                TextView label = ui.catalogText(category, 13, ui.categoryColor(group));
                label.setTypeface(Typeface.DEFAULT_BOLD);
                header.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
                TextView count = ui.catalogText(Integer.toString(matches.size()), 12, Workspace.COLOR_MUTED);
                header.addView(count);
                WorkspaceIconView arrow = new WorkspaceIconView(activity,
                        open ? WorkspaceIconView.CHEVRON_DOWN : WorkspaceIconView.CHEVRON_RIGHT,
                        Workspace.COLOR_MUTED);
                LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(ui.dp(18), ui.dp(18));
                arrowParams.leftMargin = ui.dp(8);
                header.addView(arrow, arrowParams);
                LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(-1, ui.dp(40));
                headerParams.bottomMargin = ui.dp(4);
                section.addView(header, headerParams);
                LinearLayout children = new LinearLayout(activity);
                children.setOrientation(LinearLayout.VERTICAL);
                children.setPadding(ui.dp(10), 0, 0, 0);
                children.setVisibility(open ? View.VISIBLE : View.GONE);
                section.addView(children, new LinearLayout.LayoutParams(-1, -2));
                list.addView(section, new LinearLayout.LayoutParams(-1, -2));
                header.setFocusable(source == null && query.isEmpty());
                if (source == null && query.isEmpty()) header.setOnClickListener(v -> {
                    boolean nextOpen = !expanded.contains(group);
                    if (nextOpen) expanded.add(group); else expanded.remove(group);
                    children.setVisibility(nextOpen ? View.VISIBLE : View.GONE);
                    arrow.setKind(nextOpen ? WorkspaceIconView.CHEVRON_DOWN : WorkspaceIconView.CHEVRON_RIGHT);
                    header.setSelected(nextOpen);
                });
                header.setSelected(open);
                for (NodeGraph.Kind kind : matches) {
                    LinearLayout row = new LinearLayout(activity);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(ui.dp(10), 0, ui.dp(10), 0);
                    row.setBackground(ui.surface(Workspace.COLOR_FIELD, 9));
                    WorkspaceIconView icon = new WorkspaceIconView(activity,
                            action ? WorkspaceIconView.CODE : WorkspaceIconView.NODE, ui.categoryColor(group));
                    LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(ui.dp(19), ui.dp(19));
                    iconParams.rightMargin = ui.dp(9);
                    row.addView(icon, iconParams);
                    TextView name = ui.catalogText(ui.familyTitle(kind), 13, Workspace.COLOR_TEXT);
                    row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
                    row.setFocusable(true);
                    row.setOnClickListener(view -> {
                        dialog.dismiss();
                        editor.releaseDialog(dialog);
                        if (editor.currentGraph() != current || !editor.isLandscapeAvailable() || !editor.isShown()) return;
                        NodeGraph.Kind chosen = compatibleCatalogVariant(current, source, output, kind);
                        if (chosen == null) return;
                        if (source == null) {
                            // Opened from a long-press / double-tap on the canvas:
                            // the node lands where the finger was, not centred.
                            if (dropX != 0f || dropY != 0f) editor.addNodeAt(chosen, dropX, dropY);
                            else editor.addNode(chosen);
                        }
                        else editor.chooseConnectedInput(current, source, output, chosen, dropX, dropY);
                    });
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, ui.dp(40));
                    p.bottomMargin = ui.dp(4);
                    children.addView(row, p);
                }
            }
            if (!any) {
                TextView empty = ui.catalogText(activity.getString(R.string.cl_node_no_results), 13, Workspace.COLOR_MUTED);
                empty.setPadding(ui.dp(4), ui.dp(12), ui.dp(4), ui.dp(12));
                list.addView(empty);
            }
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                filter.run();
                scroll.scrollTo(0, 0);
            }
            @Override public void afterTextChanged(Editable text) {}
        });
        filter.run();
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
            int availableHeight = Math.min(metrics.heightPixels, editor.getRootView().getHeight());
            if (availableHeight <= 0) availableHeight = metrics.heightPixels;
            // v1.11.0: the library adapts to the orientation — a tall panel in
            // portrait, a wide side panel that uses the full height in landscape.
            boolean landscape = metrics.widthPixels > metrics.heightPixels;
            int maxWidth = Math.max(ui.dp(160), metrics.widthPixels - ui.dp(24));
            int maxHeight = Math.max(ui.dp(120), availableHeight - ui.dp(24));
            window.setLayout(Math.min(ui.dp(landscape ? 620 : 380), maxWidth),
                    landscape ? maxHeight : Math.min(ui.dp(440), maxHeight));
        }
    }

    void showNodeHelp(NodeGraph.Node node) {
        NodeGraph.Kind kind = node.kind;
        int detail;
        switch (kind.category) {
            case EVENTS: detail = R.string.cl_node_help_events; break;
            case VALUES: detail = R.string.cl_node_help_values; break;
            case VARIABLES: detail = kind.isVariableChange() ? R.string.cl_node_help_variable_change
                    : R.string.cl_node_help_variables; break;
            case MATH: detail = R.string.cl_node_help_math; break;
            case COMPARISON: detail = R.string.cl_node_help_comparison; break;
            case LOGIC: detail = R.string.cl_node_help_logic; break;
            case FLOW: detail = kind == NodeGraph.Kind.FOR ? R.string.cl_node_help_for
                    : kind == NodeGraph.Kind.WHILE ? R.string.cl_node_help_while : R.string.cl_node_help_condition; break;
            case EXTERNAL: detail = R.string.cl_node_context_external; break;
            case GRAPHICS: detail = R.string.cl_node_help_graphics; break;
            case IMAGES: detail = R.string.cl_node_help_images; break;
            case AUDIO: detail = R.string.cl_node_help_audio; break;
            case TABLES: detail = R.string.cl_node_help_tables; break;
            case PHYSICS: detail = R.string.cl_node_help_physics; break;
            case ANIMATIONS: detail = R.string.cl_node_help_animations; break;
            case TEXT: detail = R.string.cl_node_help_text; break;
            case INPUT: detail = R.string.cl_node_help_input; break;
            case FUNCTIONS: detail = R.string.cl_node_help_functions; break;
            default: detail = R.string.cl_node_help_debug;
        }
        StringBuilder message = new StringBuilder(activity.getString(detail));
        if (kind.operator != null) message.append("\n\n").append(activity.getString(R.string.cl_node_help_operator, kind.operator));
        if (kind.input) message.append("\n\n").append(activity.getString(R.string.cl_node_help_execution_in));
        if (kind.hasExecutionOutput()) message.append("\n").append(activity.getString(R.string.cl_node_help_execution_out));
        if (kind.inputCount() > 0 || kind.dataOutputType != null)
            message.append("\n").append(activity.getString(R.string.cl_node_help_data_ports));
        for (int port = 0; port < kind.inputCount(); port++)
            message.append("\n").append(ui.inputLabel(node, port)).append(": ")
                    .append(ui.valueTypeLabel(kind.inputAt(port).type));
        if (kind == NodeGraph.Kind.UPDATE)
            message.append("\n\n").append(activity.getString(R.string.cl_node_delta_help));
        else if (kind.isValue()) message.append("\n").append(activity.getString(R.string.cl_node_context_output))
                .append(": ").append(ui.valueTypeLabel(kind.dataOutputType));
        if (kind.isFlow()) {
            for (int port = 1; port < kind.executionOutputCount(); port++)
                message.append("\n").append(ui.executionLabel(kind, port));
            message.append("\n").append(ui.executionLabel(kind, 0));
        }
        CodeLoveModal.message(activity, ui.nodeTitle(kind), message.toString(), activity.getString(android.R.string.ok));
    }
}
