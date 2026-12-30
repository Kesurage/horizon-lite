// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

/** Detached parameter drafts, previews, validation and inline editing. */
final class NodeParameterDialogs {
    private final Activity activity;
    private final NodeEditorView editor;
    private final NodeEditorPresentation ui;
    private final NodeAssetPicker picker;
    private android.widget.PopupWindow inlineEditor;

    NodeParameterDialogs(Activity activity, NodeEditorView editor, NodeEditorPresentation ui) {
        this.activity = activity;
        this.editor = editor;
        this.ui = ui;
        picker = new NodeAssetPicker(activity, editor, ui);
    }

    boolean hasInlineEditor() { return inlineEditor != null; }
    void closePicker() { picker.close(); }

    void show(NodeGraph current, NodeGraph.Node node) {
        if (!editor.canOpenNodeDialog()) return;
        if (node.kind.isColor()) showColorParameters(current, node);
        else if (node.kind.isConfigurableVariant()) showVariantParameters(current, node);
        else showGenericParameters(current, node);
    }

    /** Shared compact form for configurable families; variants are detached until Apply. */
    private void showVariantParameters(NodeGraph current, NodeGraph.Node node) {
        final NodeGraph.Kind originalKind = node.kind;
        final String originalName = node.text();
        final boolean named = originalKind.hasNamedParameter();
        final boolean change = originalKind.isVariableChange();
        final boolean transport = originalKind.isAudioControl();
        final int count = originalKind.inputCount();
        final String[] originalInputs = new String[count];
        final NodeGraph.Node[] originalSources = new NodeGraph.Node[count];
        for (int i = 0; i < count; i++) {
            originalInputs[i] = node.inputText(i);
            originalSources[i] = node.dataSource(i);
        }
        final NodeGraph.Kind[] chosen = {originalKind};
        final NodeGraph.Node[] draftNode = {current.variantDraft(node, originalKind)};
        final String[][] values = {originalInputs.clone()};
        final String[] name = {originalName};
        final java.util.List<NodeGraph.Property> originalProperties = node.properties();
        final java.util.ArrayList<NodeGraph.Property> properties = new java.util.ArrayList<>(originalProperties);
        final java.util.EnumMap<NodeGraph.Kind, String[]> remembered = new java.util.EnumMap<>(NodeGraph.Kind.class);
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        LinearLayout panel = ui.dialogPanel();
        CodeLoveDialogHeader heading = new CodeLoveDialogHeader(activity, ui.familyTitle(originalKind),
                android.R.string.cancel, WorkspaceIconView.CHECK, R.string.cl_node_apply_parameter, false);
        TextView error = ui.catalogText("", 12, Workspace.COLOR_DANGER);
        TextView result = ui.catalogText("", 14, Workspace.COLOR_FOLDER);
        TextView variantTitle = ui.catalogText("", 13, Workspace.COLOR_MUTED);
        LinearLayout choices = new LinearLayout(activity);
        choices.setOrientation(LinearLayout.VERTICAL);
        panel.addView(variantTitle);
        panel.addView(choices);
        LinearLayout equalityTypes = new LinearLayout(activity);
        equalityTypes.setOrientation(LinearLayout.VERTICAL);
        panel.addView(equalityTypes);
        LinearLayout fieldsBox = new LinearLayout(activity);
        fieldsBox.setOrientation(LinearLayout.VERTICAL);
        panel.addView(fieldsBox);
        panel.addView(result);
        TextView compatibility = ui.catalogText(activity.getString(R.string.cl_node_variant_connected), 11, Workspace.COLOR_MUTED);
        panel.addView(compatibility);
        panel.addView(error);

        Runnable validate = () -> {
            NodeGraph.Kind kind = chosen[0];
            boolean valid = current.canChangeVariant(node, kind)
                    && (!named || NodeGraph.validatedParameter(kind, -1, name[0]) != null);
            for (int i = 0; i < kind.inputCount(); i++)
                if (NodeGraph.validatedParameter(kind, i, values[0][i]) == null) valid = false;
            boolean invalidFields = kind == NodeGraph.Kind.SET_TABLE && !NodeGraph.validProperties(properties);
            valid &= !invalidFields;
            heading.primary.setEnabled(valid);
            error.setVisibility(valid ? View.GONE : View.VISIBLE);
            error.setText(invalidFields ? R.string.cl_node_invalid_properties : R.string.cl_node_invalid_parameter);
            if (!named) {
                String preview = kind.hasMathPreview() ? draftNode[0].previewMath(values[0])
                        : draftNode[0].previewBoolean(values[0]);
                result.setText(activity.getString(R.string.cl_node_math_result) + ": "
                        + (preview == null ? activity.getString(R.string.cl_node_math_unavailable) : preview));
            }
        };
        if (named) result.setVisibility(View.GONE);
        // Keep the same name field when the type changes.
        final EditText variableField;
        final FrameLayout variableList;
        if (named) {
            TextView label = ui.catalogText(activity.getString(ui.parameterNameLabel(originalKind)), 12, Workspace.COLOR_MUTED);
            panel.addView(label, 3);
            variableField = new EditText(activity);
            styleVariantField(variableField, NodeGraph.ValueType.TEXT, originalName, originalKind.isVariable()
                    ? NodeGraph.MAX_VARIABLE_PATH : NodeGraph.MAX_VARIABLE_NAME_LENGTH);
            variableField.setContentDescription(label.getText());
            LinearLayout nameRow = new LinearLayout(activity);
            nameRow.setGravity(Gravity.CENTER_VERTICAL);
            nameRow.addView(variableField, new LinearLayout.LayoutParams(0, -2, 1f));
            int chooserTitle = transport || originalKind.isTable()
                    ? R.string.cl_node_existing_resources : R.string.cl_node_existing_variables;
            variableList = picker.pickerButton(WorkspaceIconView.CHEVRON_DOWN, chooserTitle);
            variableList.setOnClickListener(v -> picker.showNamePicker(dialog, variableField,
                    picker.existingNames(current, node, chosen[0]), chooserTitle));
            LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44));
            listParams.leftMargin = ui.dp(4);
            nameRow.addView(variableList, listParams);
            panel.addView(nameRow, 4, new LinearLayout.LayoutParams(-1, -2));
            variableField.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    name[0] = s.toString();
                    validate.run();
                }
                @Override public void afterTextChanged(Editable e) {}
            });
        } else {
            variableField = null;
            variableList = null;
        }

        Runnable renderFields = () -> {
            fieldsBox.removeAllViews();
            NodeGraph.Kind kind = chosen[0];
            if (variableField != null) {
                java.util.TreeSet<String> names = picker.existingNames(current, node, kind);
                variableList.setVisibility(names.isEmpty() ? View.GONE : View.VISIBLE);
            }
            if (kind == NodeGraph.Kind.SET_TABLE) {
                showProperties(dialog, fieldsBox, properties, validate);
                validate.run();
                return;
            }
            boolean pair = kind.category == NodeGraph.Category.MATH
                    || kind.category == NodeGraph.Category.COMPARISON;
            LinearLayout operandRow = new LinearLayout(activity);
            operandRow.setOrientation(LinearLayout.HORIZONTAL);
            if (pair) fieldsBox.addView(operandRow, new LinearLayout.LayoutParams(-1, -2));
            for (int i = 0; i < kind.inputCount(); i++) {
                LinearLayout cell = fieldsBox;
                if (pair) {
                    cell = new LinearLayout(activity);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1f);
                    if (i > 0) params.leftMargin = ui.dp(6);
                    operandRow.addView(cell, params);
                }
                final int index = i;
                NodeGraph.ValueType type = kind.inputAt(i).type;
                TextView label = ui.catalogText(ui.inputLabel(draftNode[0], i), 12, Workspace.COLOR_MUTED);
                cell.addView(label);
                if (draftNode[0].dataSource(i) != null) {
                    NodeGraph.Node source = draftNode[0].dataSource(i);
                    cell.addView(connectedParameter(ui.nodeTitle(source.kind)
                            + (source.kind.hasNamedParameter() ? " · " + source.text() : ""), 13, false));
                    TextView fallback = ui.catalogText(activity.getString(R.string.cl_node_value_fallback)
                            + ": " + values[0][i], 11, Workspace.COLOR_MUTED);
                    cell.addView(fallback);
                } else {
                    addScalarEditor(cell, type, values[0][i], label.getText(), text -> {
                        values[0][index] = text;
                        validate.run();
                    });
                }
            }
            validate.run();
        };
        Runnable[] renderChoices = new Runnable[1];
        java.util.function.Consumer<NodeGraph.Kind> changeVariant = kind -> {
            if (chosen[0] == kind) return;
            NodeGraph.Node next = current.variantDraft(node, kind);
            if (next == null) return;
            remembered.put(chosen[0], values[0].clone());
            String[] nextValues = remembered.get(kind);
            if (nextValues == null) {
                nextValues = new String[kind.inputCount()];
                for (int i = 0; i < nextValues.length; i++) {
                    String value = i < values[0].length ? values[0][i] : null;
                    nextValues[i] = next.dataSource(i) == null
                            && NodeGraph.validatedParameter(kind, i, value) != null
                            ? value : next.inputText(i);
                }
            }
            chosen[0] = kind;
            draftNode[0] = next;
            values[0] = nextValues;
            renderChoices[0].run();
            renderFields.run();
        };
        renderChoices[0] = () -> {
            choices.removeAllViews();
            equalityTypes.removeAllViews();
            variantTitle.setVisibility(chosen[0] == NodeGraph.Kind.SET_TABLE ? View.GONE : View.VISIBLE);
            variantTitle.setText(transport ? ui.variantLabel(chosen[0]) : change
                    ? ui.variantLabel(chosen[0]) + " · " + ui.valueTypeLabel(chosen[0].variableType())
                    : named ? ui.valueTypeLabel(chosen[0].variableType()) : ui.variantLabel(chosen[0]));
            boolean blocked = false;
            for (NodeGraph.Kind candidate : NodeGraph.Kind.values())
                if (candidate.catalogKind() == originalKind.catalogKind()
                        && !current.canChangeVariant(node, candidate)) blocked = true;
            compatibility.setVisibility(blocked ? View.VISIBLE : View.GONE);
            LinearLayout row = null;
            int index = 0;
            for (NodeGraph.Kind base : NodeGraph.Kind.values()) {
                if (base.catalogKind() != originalKind.catalogKind()) continue;
                if (base.isEquality() && base != NodeGraph.Kind.EQUAL && base != NodeGraph.Kind.NOT_EQUAL) continue;
                NodeGraph.Kind option = base;
                if (base.isEquality()) {
                    NodeGraph.ValueType preferred = chosen[0].isEquality()
                            ? chosen[0].inputAt(0).type : NodeGraph.ValueType.NUMBER;
                    option = base.equalityVariant(preferred);
                    if (!current.canChangeVariant(node, option)) option = base;
                }
                final NodeGraph.Kind kind = option;
                int columns = originalKind.catalogKind() == NodeGraph.Kind.SET_NUMBER ? 4 : 3;
                if (index++ % columns == 0) {
                    row = new LinearLayout(activity);
                    choices.addView(row, new LinearLayout.LayoutParams(-1, -2));
                }
                boolean active = named ? kind == chosen[0] : kind.operator.equals(chosen[0].operator);
                String label = change || transport ? ui.variantLabel(kind)
                        : named ? ui.valueTypeLabel(kind.variableType()) : kind.operator;
                addVariantChoice(row, label,
                        named && !change && !transport ? ui.valueTypeLabel(kind.variableType()) : ui.variantLabel(kind), active,
                        current.canChangeVariant(node, kind), () -> changeVariant.accept(kind));
            }
            if (chosen[0].isEquality()) {
                equalityTypes.addView(ui.catalogText(activity.getString(R.string.cl_node_operand_type), 12, Workspace.COLOR_MUTED));
                LinearLayout types = new LinearLayout(activity);
                equalityTypes.addView(types);
                for (NodeGraph.ValueType type : new NodeGraph.ValueType[]{
                        NodeGraph.ValueType.NUMBER, NodeGraph.ValueType.ANY, NodeGraph.ValueType.BOOLEAN}) {
                    NodeGraph.Kind kind = chosen[0].equalityVariant(type);
                    String label = ui.valueTypeLabel(type == NodeGraph.ValueType.ANY ? NodeGraph.ValueType.TEXT : type);
                    addVariantChoice(types, label, label, kind == chosen[0],
                            current.canChangeVariant(node, kind), () -> changeVariant.accept(kind));
                }
            }
        };
        heading.close.setOnClickListener(v -> dialog.dismiss());
        heading.primary.setOnClickListener(v -> {
            boolean unchanged = editor.currentGraph() == current && current.nodes().contains(node)
                    && node.kind == originalKind && node.text().equals(originalName)
                    && node.properties().equals(originalProperties);
            for (int i = 0; unchanged && i < count; i++)
                unchanged = node.dataSource(i) == originalSources[i] && node.inputText(i).equals(originalInputs[i]);
            if (!unchanged || !current.setVariantParameters(node, chosen[0], named ? name[0] : null, values[0],
                    chosen[0] == NodeGraph.Kind.SET_TABLE ? properties : java.util.Collections.emptyList())) {
                CodeLoveNotice.show(activity, R.string.cl_node_invalid_parameter);
                return;
            }
            dialog.dismiss();
            editor.refreshContent();
        });
        renderChoices[0].run();
        renderFields.run();
        openAdaptiveParameters(dialog, panel, heading, new View[0], new EditText[0], null);
    }

    private static void watchField(EditText field, java.util.function.Consumer<String> changed) {
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                changed.accept(s.toString());
            }
            @Override public void afterTextChanged(Editable e) {}
        });
    }

    private void addScalarEditor(LinearLayout cell, NodeGraph.ValueType type, String initial,
            CharSequence description, java.util.function.Consumer<String> changed) {
        if (type == NodeGraph.ValueType.BOOLEAN) {
            android.widget.RadioGroup group = new android.widget.RadioGroup(activity);
            group.setOrientation(LinearLayout.HORIZONTAL);
            int yes = View.generateViewId(), no = View.generateViewId();
            for (boolean value : new boolean[]{true, false}) {
                android.widget.RadioButton option = new android.widget.RadioButton(activity);
                option.setId(value ? yes : no);
                option.setText(Boolean.toString(value));
                option.setTextColor(Workspace.COLOR_TEXT);
                option.setButtonTintList(null);
                option.setButtonDrawable(booleanRadioIndicator());
                group.addView(option, new android.widget.RadioGroup.LayoutParams(0, ui.dp(44), 1f));
            }
            group.check("true".equals(initial) ? yes : no);
            group.setOnCheckedChangeListener((v, id) -> {
                if (id == -1) return;
                changed.accept(id == yes ? "true" : "false");
            });
            cell.addView(group);
        } else {
            EditText field = variantField(type, initial, NodeGraph.MAX_TEXT_LENGTH);
            if (type == NodeGraph.ValueType.TEXT) {
                field.setSingleLine(false);
                field.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                field.setMinLines(2);
                field.setMaxLines(3);
                field.setGravity(Gravity.TOP | Gravity.START);
                field.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_NONE);
            }
            field.setContentDescription(description);
            cell.addView(field, new LinearLayout.LayoutParams(-1, -2));
            watchField(field, text -> changed.accept(type == NodeGraph.ValueType.NUMBER
                    ? text.replace(',', '.') : text));
        }
    }

    private void showProperties(Dialog dialog, LinearLayout box,
            java.util.List<NodeGraph.Property> draft, Runnable validate) {
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        box.addView(rows);
        TextView add = ui.catalogText(activity.getString(R.string.cl_node_add_property), 14, Workspace.COLOR_FOLDER);
        add.setGravity(Gravity.CENTER);
        add.setBackground(ui.surface(Workspace.COLOR_FIELD, 8));
        add.setFocusable(true);
        add.setEnabled(draft.size() < NodeGraph.MAX_PROPERTIES);
        for (NodeGraph.Property field : draft) addPropertyRow(dialog, rows, draft, field, add, validate);
        add.setOnClickListener(v -> {
            if (draft.size() >= NodeGraph.MAX_PROPERTIES) return;
            NodeGraph.Property field = new NodeGraph.Property("", NodeGraph.ValueType.NUMBER, "0");
            draft.add(field);
            EditText key = addPropertyRow(dialog, rows, draft, field, add, validate);
            add.setEnabled(draft.size() < NodeGraph.MAX_PROPERTIES);
            validate.run();
            key.post(key::requestFocus);
        });
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(-1, ui.dp(44));
        addParams.topMargin = ui.dp(4);
        box.addView(add, addParams);
    }

    private EditText addPropertyRow(Dialog dialog, LinearLayout rows, java.util.List<NodeGraph.Property> draft,
            NodeGraph.Property field, TextView add, Runnable validate) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, ui.dp(6), 0, ui.dp(4));
        rows.addView(row, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout inputs = new LinearLayout(activity);
        inputs.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(inputs, new LinearLayout.LayoutParams(-1, -2));
        EditText key = variantField(NodeGraph.ValueType.TEXT, field.name(), NodeGraph.MAX_VARIABLE_NAME_LENGTH);
        key.setHint(R.string.cl_node_property_name);
        key.setHintTextColor(Workspace.COLOR_MUTED);
        key.setContentDescription(activity.getString(R.string.cl_node_property_name));
        inputs.addView(key, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout typeButton = new LinearLayout(activity);
        typeButton.setGravity(Gravity.CENTER_VERTICAL);
        typeButton.setPadding(ui.dp(8), 0, ui.dp(8), 0);
        typeButton.setMinimumHeight(ui.dp(44));
        typeButton.setBackground(ui.surface(Workspace.COLOR_FIELD, 8));
        typeButton.setFocusable(true);
        TextView typeLabel = ui.catalogText("", 13, Workspace.COLOR_FOLDER);
        typeLabel.setSingleLine(true);
        typeLabel.setGravity(Gravity.CENTER);
        typeButton.addView(typeLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(ui.dp(16), ui.dp(16));
        arrowParams.leftMargin = ui.dp(4);
        typeButton.addView(new WorkspaceIconView(activity, WorkspaceIconView.CHEVRON_DOWN,
                Workspace.COLOR_FOLDER), arrowParams);
        // Size for the longest translated type, not for the currently selected value.
        int typeWidth = 0;
        for (NodeGraph.ValueType type : new NodeGraph.ValueType[]{
                NodeGraph.ValueType.NUMBER, NodeGraph.ValueType.TEXT, NodeGraph.ValueType.BOOLEAN}) {
            typeWidth = Math.max(typeWidth, (int) Math.ceil(typeLabel.getPaint().measureText(ui.valueTypeLabel(type))));
        }
        typeWidth += ui.dp(38);
        LinearLayout.LayoutParams typeParams = new LinearLayout.LayoutParams(typeWidth, -2);
        typeParams.leftMargin = ui.dp(4);
        inputs.addView(typeButton, typeParams);

        LinearLayout value = new LinearLayout(activity);
        value.setOrientation(LinearLayout.VERTICAL);
        FrameLayout remove = picker.pickerButton(WorkspaceIconView.NODE_DELETE, R.string.cl_node_remove_property);
        LinearLayout.LayoutParams removeParams = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44));
        removeParams.leftMargin = ui.dp(4);
        inputs.addView(remove, removeParams);

        // The form is at most 460dp before padding. Narrow windows and large fonts
        // keep the value on a second line rather than clipping names or booleans.
        int available = Math.min(ui.dp(460), activity.getResources().getDisplayMetrics().widthPixels - ui.dp(24))
                - ui.dp(24);
        int keyMin = Math.max(ui.dp(100), (int) Math.ceil(key.getPaint().measureText(key.getHint().toString())) + ui.dp(20));
        TextView measure = ui.catalogText("false", 14, Workspace.COLOR_TEXT);
        int valueMin = Math.max(ui.dp(112), 2 * ((int) Math.ceil(measure.getPaint().measureText("false")) + ui.dp(12)));
        boolean wide = available >= typeWidth + ui.dp(56)
                + Math.max((int) Math.ceil(keyMin * 2.25f), (int) Math.ceil(valueMin * 2.25f / 1.25f));
        remove.setOnClickListener(v -> {
            draft.remove(rows.indexOfChild(row));
            rows.removeView(row);
            add.setEnabled(true);
            validate.run();
        });

        // Keep each type's draft when switching this row, even before Apply.
        java.util.EnumMap<NodeGraph.ValueType, String> values = new java.util.EnumMap<>(NodeGraph.ValueType.class);
        values.put(NodeGraph.ValueType.NUMBER, "0");
        values.put(NodeGraph.ValueType.TEXT, "");
        values.put(NodeGraph.ValueType.BOOLEAN, "false");
        values.put(field.type(), field.value());
        NodeGraph.ValueType[] selected = {field.type()};
        Runnable update = () -> {
            int index = rows.indexOfChild(row);
            if (index < 0) return;
            draft.set(index, new NodeGraph.Property(key.getText().toString(), selected[0], values.get(selected[0])));
            validate.run();
        };
        watchField(key, text -> update.run());
        Runnable[] render = new Runnable[1];
        render[0] = () -> {
            NodeGraph.ValueType type = selected[0];
            String label = ui.valueTypeLabel(type);
            typeLabel.setText(label);
            typeButton.setContentDescription(activity.getString(R.string.cl_node_operand_type) + ": " + label);
            value.removeAllViews();
            // Multiline text retains the full editor width. Numbers and booleans
            // usually fit on one row beside the name, type and delete control.
            boolean stacked = !wide || type == NodeGraph.ValueType.TEXT;
            LinearLayout target = stacked ? row : inputs;
            if (value.getParent() != target) {
                if (value.getParent() instanceof LinearLayout)
                    ((LinearLayout) value.getParent()).removeView(value);
                if (stacked) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                    lp.topMargin = ui.dp(4);
                    row.addView(value, lp);
                } else {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1.25f);
                    lp.leftMargin = ui.dp(4);
                    inputs.addView(value, inputs.getChildCount() - 1, lp);
                }
            }
            if (type == NodeGraph.ValueType.BOOLEAN) {
                LinearLayout options = new LinearLayout(activity);
                options.setGravity(Gravity.CENTER_VERTICAL);
                options.setMinimumHeight(ui.dp(44));
                value.addView(options, new LinearLayout.LayoutParams(-1, -2));
                // Use the full button width for the Lua value, without a radio
                // indicator consuming space or wrapping the word "false".
                for (String literal : new String[]{"true", "false"}) {
                    TextView option = addVariantChoice(options, literal, literal,
                            literal.equals(values.get(type)), true, () -> {
                                values.put(type, literal);
                                render[0].run();
                                update.run();
                            });
                    // Wrap for larger accessibility fonts while retaining a 44dp touch row.
                    option.getLayoutParams().height = -2;
                    option.setMinimumHeight(ui.dp(40));
                }
            } else {
                addScalarEditor(value, type, values.get(type), activity.getString(R.string.cl_node_value_input), text -> {
                    values.put(type, text);
                    update.run();
                });
            }
        };
        typeButton.setOnClickListener(v -> picker.showPropertyTypePicker(dialog, typeButton, selected[0], type -> {
            if (selected[0] == type) return;
            selected[0] = type;
            render[0].run();
            update.run();
        }));
        render[0].run();
        return key;
    }

    private TextView addVariantChoice(LinearLayout row, String label, String description,
            boolean active, boolean compatible, Runnable action) {
        TextView button = ui.catalogText(label, 14, active ? Workspace.COLOR_FOLDER : Workspace.COLOR_TEXT);
        button.setGravity(Gravity.CENTER);
        button.setSingleLine(true);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.setBackground(ui.surface(active ? Workspace.actionBackground(Workspace.COLOR_FOLDER)
                : Workspace.COLOR_FIELD, 8));
        button.setContentDescription(description);
        button.setSelected(active);
        button.setEnabled(compatible);
        button.setAlpha(compatible ? 1f : 0.45f);
        button.setFocusable(compatible);
        button.setOnClickListener(v -> { if (compatible) action.run(); });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ui.dp(38), 1f);
        params.setMargins(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(2));
        row.addView(button, params);
        return button;
    }

    // Install after the initial value so opening a legacy diagram never rewrites a channel.
    private static void restrictUnitInput(EditText field) {
        // Let the range filter see the entire paste, including signs and decimal commas.
        if (field.getKeyListener() instanceof android.text.method.DigitsKeyListener)
            field.setKeyListener(android.text.method.TextKeyListener.getInstance());
        field.setRawInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        android.text.InputFilter range = (source, start, end, dest, from, to) -> {
            if (end - start + dest.length() - (to - from) > NodeGraph.MAX_TEXT_LENGTH)
                return dest.subSequence(from, to);
            String next = (dest.subSequence(0, from).toString() + source.subSequence(start, end)
                    + dest.subSequence(to, dest.length())).replace(',', '.');
            if (next.isEmpty() || next.equals(".") || NodeGraph.inUnitInterval(next)) return null;
            return dest.subSequence(from, to);
        };
        field.setFilters(new android.text.InputFilter[]{range});
    }

    private EditText variantField(NodeGraph.ValueType type, String value, int maxLength) {
        EditText field = type == NodeGraph.ValueType.NUMBER ? new NodeScrubNumberField(activity) : new EditText(activity);
        styleVariantField(field, type, value, maxLength);
        return field;
    }

    private void styleVariantField(EditText field, NodeGraph.ValueType type, String value, int maxLength) {
        boolean numeric = type == NodeGraph.ValueType.NUMBER;
        field.setSingleLine(true);
        field.setTextSize(14);
        field.setTextColor(Workspace.COLOR_TEXT);
        int padding = field instanceof NodeScrubNumberField ? 23 : 10;
        field.setPadding(ui.dp(padding), ui.dp(6), ui.dp(padding), ui.dp(6));
        if (field instanceof NodeScrubNumberField) {
            field.setGravity(Gravity.CENTER);
            field.setOnFocusChangeListener((v, focused) ->
                    ((NodeScrubNumberField) field).setScrubEnabled(!focused));
        }
        field.setMinHeight(ui.dp(44));
        field.setBackground(ui.surface(Workspace.COLOR_FIELD, 8));
        ui.applyParameterSelectionAppearance(field);
        field.setInputType(numeric ? android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
                : android.text.InputType.TYPE_CLASS_TEXT);
        field.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_DONE);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(maxLength)});
        field.setText(value);
        field.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) return false;
            android.view.inputmethod.InputMethodManager ime =
                    (android.view.inputmethod.InputMethodManager) activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (ime != null) ime.hideSoftInputFromWindow(field.getWindowToken(), 0);
            field.clearFocus();
            return true;
        });
    }

    /** One draft panel for all non-color nodes, driven by their typed metadata. */
    private void showGenericParameters(NodeGraph current, NodeGraph.Node node) {
        final NodeGraph.Kind originalKind = node.kind;
        final NodeGraph.Kind[] draftKind = {originalKind};
        final boolean animationCreator = originalKind.isAnimationCreator();
        final boolean pairedLogic = originalKind == NodeGraph.Kind.AND || originalKind == NodeGraph.Kind.OR;
        final boolean drawMedia = originalKind == NodeGraph.Kind.IMAGE_DRAW
                || originalKind == NodeGraph.Kind.ANIMATION_DRAW;
        final boolean compactMedia = animationCreator || drawMedia || originalKind == NodeGraph.Kind.PHYSICS_BODY
                || originalKind == NodeGraph.Kind.AUDIO_LOAD;
        boolean separate = node.kind.parameterType != null && node.kind != NodeGraph.Kind.PRINT;
        final int offset = separate ? 1 : 0;
        int count = node.kind.inputCount() + (separate ? 1 : 0);
        if (count == 0) return;
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        LinearLayout panel = ui.dialogPanel();
        CodeLoveDialogHeader heading = new CodeLoveDialogHeader(activity, ui.nodeTitle(node.kind),
                android.R.string.cancel, WorkspaceIconView.CHECK, R.string.cl_node_apply_parameter, false);

        String originalText = node.text();
        String[] original = new String[count];
        String[] draft = new String[count];
        int[] ports = new int[count];
        String[] labels = new String[count];
        NodeGraph.Node[] sources = new NodeGraph.Node[count];
        NodeGraph.ValueType[] types = new NodeGraph.ValueType[count];
        View[] cells = new View[count];
        TextView[] fieldLabels = new TextView[count];
        EditText[] fields = new EditText[count];
        TextView error = ui.catalogText("", 12, Workspace.COLOR_DANGER);
        error.setVisibility(View.GONE);
        FrameLayout apply = heading.primary;
        FrameLayout cancel = heading.close;
        for (int i = 0; i < count; i++) {
            int port = i - (separate ? 1 : 0);
            ports[i] = port;
            types[i] = port < 0 ? node.kind.parameterType : node.kind.inputAt(port).type;
            labels[i] = port < 0 ? activity.getString(node.kind.hasNamedParameter()
                    ? ui.parameterNameLabel(node.kind) : R.string.cl_node_value_input) : ui.inputLabel(node, port);
            original[i] = port < 0 ? originalText : node.inputText(port);
            draft[i] = original[i];
            sources[i] = port < 0 ? null : node.dataSource(port);
        }
        LinearLayout graphicPreview = node.kind.hasShapePreview() || drawMedia ? new LinearLayout(activity) : null;
        TextView previewStatus = graphicPreview == null ? null : ui.catalogText("", 11, Workspace.COLOR_MUTED);
        TextView viewportStatus = graphicPreview == null ? null : ui.catalogText("", 11, Workspace.COLOR_MUTED);
        NodeGraphicPreview graphic = graphicPreview == null ? null : new NodeGraphicPreview(activity, node);
        PreviewReferenceDraft reference = graphic == null ? null : new PreviewReferenceDraft();
        LinearLayout previewDetails = graphicPreview == null ? null : new LinearLayout(activity);
        TextView positionLabel = graphicPreview == null ? null : ui.catalogText("", 11, Workspace.COLOR_MUTED);
        TextView positionValue = graphicPreview == null ? null : ui.catalogText("", 12, Workspace.COLOR_FOLDER);
        TextView dimensionLabel = graphicPreview == null ? null : ui.catalogText("", 11, Workspace.COLOR_MUTED);
        TextView dimensionValue = graphicPreview == null ? null : ui.catalogText("", 12, Workspace.COLOR_FOLDER);
        if (graphicPreview != null) {
            graphicPreview.setOrientation(LinearLayout.VERTICAL);
            graphicPreview.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6));
            graphicPreview.setBackground(ui.surface(Workspace.COLOR_FIELD, 8));
            previewStatus.setText(activity.getString(R.string.cl_node_graphic_preview,
                    reference.width(), reference.height()));
            graphicPreview.addView(reference.choices, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2);
            statusParams.topMargin = ui.dp(5);
            graphicPreview.addView(previewStatus, statusParams);
            previewStatus.setContentDescription(activity.getString(R.string.cl_node_reference_note)
                    + " " + previewStatus.getText());
            LinearLayout previewBody = new LinearLayout(activity);
            previewBody.setGravity(Gravity.CENTER_VERTICAL);
            previewBody.addView(graphic, new LinearLayout.LayoutParams(0, ui.dp(124), 1.65f));
            previewDetails.setOrientation(LinearLayout.VERTICAL);
            previewDetails.setPadding(ui.dp(6), 0, 0, 0);
            // Long numeric literals must not make the preview taller than the form.
            positionValue.setMaxLines(2);
            positionValue.setEllipsize(android.text.TextUtils.TruncateAt.END);
            dimensionValue.setMaxLines(2);
            dimensionValue.setEllipsize(android.text.TextUtils.TruncateAt.END);
            previewDetails.addView(positionLabel);
            previewDetails.addView(positionValue);
            dimensionLabel.setPadding(0, ui.dp(10), 0, 0);
            previewDetails.addView(dimensionLabel);
            previewDetails.addView(dimensionValue);
            previewBody.addView(previewDetails, new LinearLayout.LayoutParams(0, -2, 1f));
            graphicPreview.addView(previewBody, new LinearLayout.LayoutParams(-1, -2));
            graphicPreview.addView(viewportStatus, new LinearLayout.LayoutParams(-1, -2));
        }
        NodePhysicsPreview physics = hasPhysicsParameterPreview(node.kind)
                ? new NodePhysicsPreview(activity, sources, separate ? 1 : 0) : null;
        LinearLayout physicsPreview = physics == null ? null : new LinearLayout(activity);
        if (physicsPreview != null) {
            physicsPreview.setOrientation(LinearLayout.VERTICAL);
            physicsPreview.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6));
            physicsPreview.setBackground(ui.surface(Workspace.COLOR_FIELD, 8));
            physicsPreview.addView(physics, new LinearLayout.LayoutParams(-1, ui.dp(128)));
        }
        final Runnable[] refreshGraphic = {null};
        NodeAssetPreview assetPreview = node.kind.isMediaLoad() || animationCreator || drawMedia
                ? new NodeAssetPreview(activity, editor.currentStorage(), node.kind == NodeGraph.Kind.AUDIO_LOAD,
                        () -> editor.currentGraph() == current && editor.isCurrentDialog(dialog) && dialog.isShowing()
                                && editor.isShown() && editor.isLandscapeAvailable(), slider -> styleColorSlider(slider, Workspace.COLOR_FOLDER)) : null;
        if (drawMedia && assetPreview != null) {
            // Keep the SAF decoder attached to the dialog, but show its bitmap only in NodeGraphicPreview.
            assetPreview.setVisibility(View.GONE);
            assetPreview.setPreviewChangedListener(() -> {
                if (refreshGraphic[0] != null) refreshGraphic[0].run();
            });
            panel.addView(assetPreview, new LinearLayout.LayoutParams(-1, -2));
        }
        LinearLayout resultPanel = node.kind.hasMathPreview() || node.kind.hasBooleanPreview()
                ? new LinearLayout(activity) : null;
        TextView resultValue = resultPanel == null ? null : ui.catalogText("", 16, Workspace.COLOR_FOLDER);
        if (resultPanel != null) {
            resultPanel.setGravity(Gravity.CENTER_VERTICAL);
            resultPanel.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
            resultPanel.setBackground(ui.surface(Workspace.COLOR_FIELD, 8));
            TextView resultLabel = ui.catalogText(activity.getString(R.string.cl_node_math_result), 12,
                    Workspace.COLOR_MUTED);
            resultPanel.addView(resultLabel, new LinearLayout.LayoutParams(-2, -2));
            resultValue.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            resultValue.setTypeface(Typeface.DEFAULT_BOLD);
            resultValue.setPadding(ui.dp(8), 0, 0, 0);
            resultPanel.addView(resultValue, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        Runnable validate = () -> {
            String problem = null;
            boolean editable = false;
            for (int i = 0; i < count; i++) {
                if (sources[i] != null) continue;
                editable = true;
                if (NodeGraph.validatedParameter(draftKind[0], ports[i], draft[i]) == null) {
                    int message = ports[i] < 0 && node.kind.isVariable() ? R.string.cl_node_invalid_variable_name
                            : ports[i] < 0 && node.kind.isExternal() ? R.string.cl_node_invalid_external_reference
                            : (ports[i] < 0 ? draftKind[0].parameterType : draftKind[0].inputAt(ports[i]).type)
                                == NodeGraph.ValueType.NUMBER ? R.string.cl_node_invalid_number
                            : R.string.cl_node_invalid_parameter;
                    problem = labels[i] + ": " + activity.getString(message);
                    break;
                }
            }
            error.setText(problem);
            error.setVisibility(problem == null ? View.GONE : View.VISIBLE);
            heading.primary.setEnabled((editable || (reference != null && reference.isChanged()))
                    && problem == null);
            if (physics != null) physics.setValues(draft);
            if (assetPreview != null) updateAssetPreview(assetPreview, current, draftKind[0], draft, sources,
                    separate ? 1 : 0);
            if (resultValue != null) {
                String result = node.kind.hasBooleanPreview() ? node.previewBoolean(draft) : node.previewMath(draft);
                resultValue.setText(result == null
                        ? activity.getString(R.string.cl_node_math_unavailable) : result);
                resultValue.setTextColor(result == null ? Workspace.COLOR_MUTED : Workspace.COLOR_FOLDER);
                resultValue.setContentDescription(activity.getString(R.string.cl_node_math_result)
                        + ": " + resultValue.getText());
            }
            if (graphic != null) {
                graphic.setReference(reference.width(), reference.height());
                previewStatus.setText(activity.getString(R.string.cl_node_graphic_preview,
                        reference.width(), reference.height()));
                previewStatus.setContentDescription(activity.getString(R.string.cl_node_reference_note)
                        + " " + previewStatus.getText());
                if (drawMedia) {
                    String[] transform = new String[4];
                    boolean known = true;
                    for (int i = 0; i < transform.length; i++) {
                        NodeGraph.Node source = sources[offset + i];
                        String raw = source == null ? draft[offset + i]
                                : source.kind == NodeGraph.Kind.NUMBER ? source.text() : null;
                        transform[i] = raw == null ? null : NodeGraph.validatedParameter(draftKind[0], i, raw);
                        if (transform[i] == null) known = false;
                    }
                    graphic.setMediaPreview(assetPreview, known ? transform : null,
                            draftKind[0] == NodeGraph.Kind.ANIMATION_DRAW);
                    boolean available = known && graphic.hasMediaSize();
                    previewDetails.setVisibility(available ? View.VISIBLE : View.INVISIBLE);
                    viewportStatus.setText(graphic.statusResource());
                    if (available) {
                        positionLabel.setText(R.string.cl_node_graphic_position);
                        positionValue.setText(transform[0] + ", " + transform[1]);
                        dimensionLabel.setVisibility(View.VISIBLE);
                        dimensionValue.setVisibility(View.VISIBLE);
                        dimensionLabel.setText(R.string.cl_node_graphic_dimensions);
                        dimensionValue.setText(graphic.mediaDimensions());
                    }
                } else {
                    String[] values = node.previewGraphics(java.util.Arrays.copyOfRange(draft,
                            separate ? 1 : 0, draft.length));
                    boolean known = values != null;
                    previewDetails.setVisibility(known ? View.VISIBLE : View.INVISIBLE);
                    graphic.setValues(values);
                    viewportStatus.setText(graphic.statusResource());
                    if (known) {
                        boolean text = node.kind == NodeGraph.Kind.GRAPHICS_PRINT;
                        boolean line = node.kind == NodeGraph.Kind.GRAPHICS_LINE;
                        positionLabel.setText(line ? R.string.cl_node_graphic_start
                                : node.kind == NodeGraph.Kind.PHYSICS_BODY ? R.string.cl_node_graphic_center
                                : R.string.cl_node_graphic_position);
                        positionValue.setText(values[text ? 1 : 0] + ", " + values[text ? 2 : 1]);
                        dimensionLabel.setVisibility(text ? View.GONE : View.VISIBLE);
                        dimensionValue.setVisibility(text ? View.GONE : View.VISIBLE);
                        if (line) {
                            dimensionLabel.setText(R.string.cl_node_graphic_end);
                            dimensionValue.setText(values[2] + ", " + values[3]);
                        } else if (node.kind == NodeGraph.Kind.GRAPHICS_CIRCLE) {
                            dimensionLabel.setText(R.string.cl_node_graphics_radius_input);
                            dimensionValue.setText(values[2]);
                        } else if (!text) {
                            dimensionLabel.setText(R.string.cl_node_graphic_dimensions);
                            dimensionValue.setText(values[2] + " × " + values[3]);
                        }
                    }
                }
            }
        };
        if (drawMedia) refreshGraphic[0] = validate;

        if (reference != null) reference.changed = validate;
        LinearLayout row = null;
        for (int i = 0; i < count; i++) {
            final int index = i;
            int port = ports[i];
            NodeGraph.ValueType type = types[i];
            boolean numeric = type == NodeGraph.ValueType.NUMBER;
            boolean named = port < 0 && node.kind.hasNamedParameter();
            boolean pairable = numeric || pairedLogic
                    || (animationCreator && port == 3);
            boolean pair = pairable && row != null;
            if (!pair) {
                row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                panel.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            LinearLayout cell = new LinearLayout(activity);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setPadding(ui.dp(4), ui.dp(compactMedia ? 2 : 4), ui.dp(4), ui.dp(compactMedia ? 2 : 4));
            cells[i] = cell;
            row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView label = ui.catalogText(labels[i], 12, Workspace.COLOR_MUTED);
            fieldLabels[i] = label;
            cell.addView(label, new LinearLayout.LayoutParams(-1, -2));

            if (sources[i] != null) {
                NodeGraph.Node source = sources[i];
                String name = ui.nodeTitle(source.kind)
                        + (source.kind.parameterType == null ? "" : " · " + source.text());
                LinearLayout connected = connectedParameter(name, 13, false);
                cell.addView(connected, new LinearLayout.LayoutParams(-1, -2));
                TextView fallback = ui.catalogText(activity.getString(R.string.cl_node_value_fallback)
                        + ": " + original[i], 11, Workspace.COLOR_MUTED);
                fallback.setMaxLines(2);
                fallback.setEllipsize(android.text.TextUtils.TruncateAt.END);
                cell.addView(fallback, new LinearLayout.LayoutParams(-1, -2));
            } else if (type == NodeGraph.ValueType.BOOLEAN) {
                android.widget.RadioGroup choices = new android.widget.RadioGroup(activity);
                boolean horizontalChoices = node.kind == NodeGraph.Kind.PHYSICS_BODY && port == 4;
                choices.setOrientation(horizontalChoices ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
                int trueId = View.generateViewId();
                int falseId = View.generateViewId();
                for (boolean selected : new boolean[]{true, false}) {
                    android.widget.RadioButton option = new android.widget.RadioButton(activity);
                    option.setId(selected ? trueId : falseId);
                    if (node.kind == NodeGraph.Kind.AUDIO_LOAD && port == 1) {
                        option.setText(selected ? R.string.cl_node_media_stream_option : R.string.cl_node_media_static_option);
                    } else if (node.kind == NodeGraph.Kind.PHYSICS_BODY && port == 4) {
                        option.setText(selected ? R.string.cl_node_body_dynamic_option : R.string.cl_node_body_static_option);
                    } else option.setText(Boolean.toString(selected));
                    option.setTextSize(14);
                    option.setTextColor(Workspace.COLOR_TEXT);
                    option.setButtonTintList(null);
                    option.setButtonDrawable(booleanRadioIndicator());
                    option.setBackgroundColor(Color.TRANSPARENT);
                    option.setGravity(Gravity.CENTER_VERTICAL);
                    option.setPadding(ui.dp(4), 0, ui.dp(4), 0);
                    choices.addView(option, horizontalChoices
                            ? new android.widget.RadioGroup.LayoutParams(0, -2, 1f)
                            : new android.widget.RadioGroup.LayoutParams(-1, ui.dp(compactMedia ? 44 : 48)));
                    if (horizontalChoices) {
                        option.setMinHeight(ui.dp(44));
                        option.setSingleLine(false);
                    }
                }
                choices.check("true".equals(draft[index]) ? trueId : falseId);
                choices.setOnCheckedChangeListener((group, checkedId) -> {
                    if (checkedId == -1) return;
                    draft[index] = checkedId == trueId ? "true" : "false";
                    validate.run();
                });
                cell.addView(choices, new LinearLayout.LayoutParams(-1, -2));
            } else {
                boolean multiline = !numeric && !named && !node.kind.isMedia()
                        && !node.kind.isPhysics() && !node.kind.isAnimation()
                        && node.kind.category != NodeGraph.Category.COMPARISON;
                boolean chooseReferenceInput = port >= 0
                        && ("sheet".equals(node.kind.inputAt(port).name)
                            || "otherBody".equals(node.kind.inputAt(port).name));
                boolean chooseResource = chooseReferenceInput || named && ((node.kind.isMedia() && !node.kind.isMediaLoad())
                        || (node.kind.isTable() && node.kind != NodeGraph.Kind.TABLE_CREATE)
                        || (node.kind.isNamedPhysics() && node.kind != NodeGraph.Kind.PHYSICS_BODY)
                        || (node.kind.isAnimation() && !node.kind.isAnimationCreator()));
                boolean chooseAsset = port == 0 && node.kind.isMediaLoad();
                boolean frameField = animationCreator && port == 3;
                boolean volume = node.kind == NodeGraph.Kind.AUDIO_VOLUME && port == 0;
                EditText value = numeric && !frameField
                        ? new NodeScrubNumberField(activity, volume) : new EditText(activity);
                fields[i] = value;
                value.setSingleLine(!multiline);
                value.setTextSize(14);
                value.setTextColor(Workspace.COLOR_TEXT);
                value.setGravity(numeric || frameField ? Gravity.CENTER : (compactMedia && !multiline ? Gravity.CENTER_VERTICAL : Gravity.TOP) | Gravity.START);
                int horizontalPadding = value instanceof NodeScrubNumberField ? 23 : 10;
                value.setPadding(ui.dp(horizontalPadding), ui.dp(6), ui.dp(horizontalPadding), ui.dp(6));
                value.setBackground(ui.surface(Workspace.COLOR_FIELD, 8));
                ui.applyParameterSelectionAppearance(value);
                // The frame count and ordered sequence share the existing numeric IME.
                // Keep the text key listener so repeated comma separators are accepted.
                value.setRawInputType(numeric || frameField
                        ? android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                            | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
                        : android.text.InputType.TYPE_CLASS_TEXT
                            | (multiline ? android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
                value.setImeOptions((multiline ? EditorInfo.IME_ACTION_NONE : EditorInfo.IME_ACTION_DONE)
                        | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
                int max = named ? node.kind.isVariable() || node.kind.isMedia() || node.kind.isTable() || node.kind.isNamedPhysics() || node.kind.isAnimation() ? NodeGraph.MAX_VARIABLE_NAME_LENGTH
                        : NodeGraph.MAX_REFERENCE_LENGTH : NodeGraph.MAX_TEXT_LENGTH;
                android.text.InputFilter lengthFilter = new android.text.InputFilter.LengthFilter(max);
                if (frameField) {
                    android.text.InputFilter sequenceFilter = (source, start, end, dest, dstart, dend) -> {
                        if (draftKind[0] != NodeGraph.Kind.ANIMATION_CREATE_SEQUENCE) return null;
                        for (int j = start; j < end; j++) {
                            char ch = source.charAt(j);
                            if ((ch < '0' || ch > '9') && ch != ',')
                                return dest.subSequence(dstart, dend);
                        }
                        return null;
                    };
                    value.setFilters(new android.text.InputFilter[]{sequenceFilter, lengthFilter});
                } else value.setFilters(new android.text.InputFilter[]{lengthFilter});
                value.setContentDescription(labels[i]);
                value.setText(original[i]);
                if (volume) restrictUnitInput(value);
                value.setMinHeight(ui.dp(compactMedia ? 40 : 48));
                if (multiline) {
                    value.setMinLines(2);
                    value.setMaxLines(3);
                }
                if (chooseAsset) {
                    cell.addView(picker.assetPathRow(dialog, value, node.kind), new LinearLayout.LayoutParams(-1, -2));
                } else if (chooseResource) {
                    java.util.Collection<String> names = picker.existingNames(current, node, node.kind);
                    if (chooseReferenceInput && "sheet".equals(node.kind.inputAt(port).name))
                        names = picker.existingNames(current, node, NodeGraph.Kind.IMAGE_DRAW);
                    cell.addView(picker.resourceNameRow(dialog, value, names),
                            new LinearLayout.LayoutParams(-1, -2));
                } else cell.addView(value, new LinearLayout.LayoutParams(-1, -2));
                value.addTextChangedListener(new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
                    @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                        boolean number = port < 0 ? draftKind[0].parameterType == NodeGraph.ValueType.NUMBER
                                : draftKind[0].inputAt(port).type == NodeGraph.ValueType.NUMBER;
                        draft[index] = number ? text.toString().replace(',', '.') : text.toString();
                        validate.run();
                    }
                    @Override public void afterTextChanged(Editable text) {}
                });
            }
            // Keep logical operands and animation frame/FPS fields paired, even for a custom sequence.
            row = pairable && !pair && i + 1 < count
                    && (types[i + 1] == NodeGraph.ValueType.NUMBER || pairedLogic
                        || (animationCreator && ports[i + 1] == 3))
                    ? row : null;
        }
        if (animationCreator && assetPreview != null) {
            final int frameIndex = (separate ? 1 : 0) + 3;
            if (fields[frameIndex] != null) assetPreview.setFrameSelectionListener(selection -> {
                if (editor.currentGraph() != current || !current.nodes().contains(node) || node.kind != originalKind) return;
                NodeGraph.Kind next = selection == null ? NodeGraph.Kind.ANIMATION_CREATE
                        : NodeGraph.Kind.ANIMATION_CREATE_SEQUENCE;
                if (!current.canChangeVariant(node, next)) return;
                String value;
                if (selection == null) {
                    int[] previous = NodeGraph.frameSequence(draft[frameIndex]);
                    value = Integer.toString(previous == null ? 4 : previous.length);
                } else {
                    value = NodeGraph.validatedParameter(next, 3, selection);
                    if (value == null) {
                        CodeLoveNotice.show(activity, R.string.cl_node_invalid_parameter);
                        return;
                    }
                }
                draftKind[0] = next;
                boolean selected = next == NodeGraph.Kind.ANIMATION_CREATE_SEQUENCE;
                int labelId = selected ? R.string.cl_node_animation_sequence : R.string.cl_node_animation_frames;
                labels[frameIndex] = activity.getString(labelId);
                fieldLabels[frameIndex].setText(labelId);
                EditText field = fields[frameIndex];
                field.setContentDescription(labels[frameIndex]);
                // Both modes already use the same numeric keyboard. The draft kind
                // controls whether commas are preserved or normalized by the watcher.
                field.setText(value);
                validate.run();
            });
        }
        if (resultPanel != null) {
            LinearLayout.LayoutParams resultParams = new LinearLayout.LayoutParams(-1, -2);
            resultParams.setMargins(ui.dp(4), ui.dp(6), ui.dp(4), ui.dp(4));
            panel.addView(resultPanel, resultParams);
        }
        panel.addView(error);
        cancel.setOnClickListener(v -> dialog.dismiss());
        apply.setOnClickListener(v -> {
            if (editor.currentGraph() != current || !current.nodes().contains(node) || node.kind != originalKind
                    || !node.text().equals(originalText)) {
                dialog.dismiss();
                CodeLoveNotice.show(activity, R.string.cl_node_invalid_parameter);
                return;
            }
            for (int i = 0; i < count; i++) {
                int port = ports[i];
                if (port >= 0 && (node.dataSource(port) != sources[i]
                        || !node.inputText(port).equals(original[i]))) {
                    dialog.dismiss();
                    CodeLoveNotice.show(activity, R.string.cl_node_invalid_parameter);
                    return;
                }
            }
            String[] inputs = new String[node.kind.inputCount()];
            System.arraycopy(draft, separate ? 1 : 0, inputs, 0, inputs.length);
            boolean applied = draftKind[0] == originalKind
                    ? current.setParameters(node, separate ? draft[0] : null, inputs)
                    : current.setVariantParameters(node, draftKind[0], separate ? draft[0] : null, inputs);
            if (!applied) {
                validate.run();
                return;
            }
            if (reference != null) reference.save();
            dialog.dismiss();
            editor.refreshContent();
        });
        validate.run();
        openAdaptiveParameters(dialog, panel, heading, cells, fields,
                graphicPreview != null ? graphicPreview : physicsPreview != null ? physicsPreview : assetPreview);
    }

    /** Resolve literal project resources and values; a preview never executes graph code. */
    private void updateAssetPreview(NodeAssetPreview preview, NodeGraph current, NodeGraph.Kind kind,
            String[] draft, NodeGraph.Node[] sources, int offset) {
        String relative = null;
        int w = 0, h = 0, count = 0;
        int[] sequence = null;
        double fps = 0;
        if (kind == NodeGraph.Kind.IMAGE_DRAW || kind == NodeGraph.Kind.ANIMATION_DRAW) {
            boolean animation = kind == NodeGraph.Kind.ANIMATION_DRAW;
            NodeGraph.Node load = null;
            if (!animation) {
                for (NodeGraph.Node candidate : current.nodes()) {
                    if (candidate.kind != NodeGraph.Kind.IMAGE_LOAD || !candidate.text().equals(draft[0])) continue;
                    if (load != null) { load = null; break; }
                    load = candidate;
                }
            } else {
                NodeGraph.Node creator = null;
                for (NodeGraph.Node candidate : current.nodes()) {
                    if (!candidate.kind.isAnimationCreator() || !candidate.text().equals(draft[0])) continue;
                    if (creator != null) { creator = null; break; }
                    creator = candidate;
                }
                if (creator != null) {
                    boolean literal = true;
                    for (int i = 0; i < creator.kind.inputCount(); i++)
                        if (creator.dataSource(i) != null) literal = false;
                    if (literal) {
                        String sheet = creator.inputText(0);
                        for (NodeGraph.Node candidate : current.nodes()) {
                            if (candidate.kind != NodeGraph.Kind.IMAGE_LOAD || !candidate.text().equals(sheet)) continue;
                            if (load != null) { load = null; break; }
                            load = candidate;
                        }
                        if (load != null) {
                            w = (int) Double.parseDouble(creator.inputText(1));
                            h = (int) Double.parseDouble(creator.inputText(2));
                            if (creator.kind == NodeGraph.Kind.ANIMATION_CREATE_SEQUENCE) {
                                sequence = NodeGraph.frameSequence(creator.inputText(3));
                                count = sequence == null ? 0 : sequence.length;
                            } else count = (int) Double.parseDouble(creator.inputText(3));
                            fps = Double.parseDouble(creator.inputText(4));
                        }
                    }
                }
            }
            if (load != null && load.dataSource(0) == null)
                relative = NodeGraph.validatedParameter(load.kind, 0, load.inputText(0));
            String[] transform = new String[4];
            boolean knownTransform = true;
            for (int i = 0; i < transform.length; i++) {
                NodeGraph.Node source = sources[offset + i];
                String raw = source == null ? draft[offset + i]
                        : source.kind == NodeGraph.Kind.NUMBER ? source.text() : null;
                transform[i] = raw == null ? null : NodeGraph.validatedParameter(kind, i, raw);
                if (transform[i] == null) knownTransform = false;
            }
            if (!knownTransform || (animation && (w <= 0 || h <= 0 || count <= 0 || fps <= 0)))
                relative = null;
            preview.setRequest(relative, w, h, count, fps, sequence, animation && sequence != null);
            return;
        }
        if (kind.isMediaLoad()) {
            if (sources[offset] == null)
                relative = NodeGraph.validatedParameter(kind, 0, draft[offset]);
        } else {
            boolean known = true;
            for (int i = 0; i < kind.inputCount(); i++) {
                if (sources[offset + i] != null
                        || NodeGraph.validatedParameter(kind, i, draft[offset + i]) == null) known = false;
            }
            if (known) {
                NodeGraph.Node load = null;
                for (NodeGraph.Node candidate : current.nodes()) {
                    if (candidate.kind != NodeGraph.Kind.IMAGE_LOAD || !candidate.text().equals(draft[offset]))
                        continue;
                    if (load != null) { load = null; break; } // Ambiguous runtime name.
                    load = candidate;
                }
                if (load != null && load.dataSource(0) == null) {
                    relative = NodeGraph.validatedParameter(load.kind, 0, load.inputText(0));
                    w = (int) Double.parseDouble(draft[offset + 1]);
                    h = (int) Double.parseDouble(draft[offset + 2]);
                    if (kind == NodeGraph.Kind.ANIMATION_CREATE_SEQUENCE) {
                        sequence = NodeGraph.frameSequence(draft[offset + 3]);
                        count = sequence == null ? 0 : sequence.length;
                    } else count = (int) Double.parseDouble(draft[offset + 3]);
                    fps = Double.parseDouble(draft[offset + 4]);
                }
            }
        }
        preview.setRequest(relative, w, h, count, fps, sequence, kind == NodeGraph.Kind.ANIMATION_CREATE_SEQUENCE);
    }


    private static boolean hasPhysicsParameterPreview(NodeGraph.Kind kind) {
        return kind == NodeGraph.Kind.PHYSICS_WORLD
                || kind == NodeGraph.Kind.PHYSICS_VELOCITY || kind == NodeGraph.Kind.PHYSICS_IMPULSE;
    }

    /** Preserve native RadioGroup semantics while drawing CodeLove's own compact indicator. */
    private android.graphics.drawable.Drawable booleanRadioIndicator() {
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_checked}, radioCircle(true));
        states.addState(new int[0], radioCircle(false));
        return states;
    }

    private android.graphics.drawable.Drawable radioCircle(boolean checked) {
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setSize(ui.dp(20), ui.dp(20));
        ring.setColor(Color.TRANSPARENT);
        ring.setStroke(Math.max(1, ui.dp(1.5f)), checked ? Workspace.COLOR_FOLDER : Workspace.COLOR_MUTED);
        android.graphics.drawable.Drawable indicator = ring;
        if (checked) {
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(Workspace.COLOR_FOLDER);
            android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
                    new android.graphics.drawable.Drawable[]{ring, dot});
            layers.setLayerInset(1, ui.dp(5), ui.dp(5), ui.dp(5), ui.dp(5));
            indicator = layers;
        }
        // Extra trailing space separates the circle from the label without a surrounding box.
        return new android.graphics.drawable.InsetDrawable(indicator, ui.dp(3), ui.dp(2), ui.dp(9), ui.dp(2));
    }

    /** Connected inputs are informational, not text fields. */
    private LinearLayout connectedParameter(String name, int textSize, boolean compact) {
        LinearLayout info = new LinearLayout(activity);
        info.setGravity(Gravity.CENTER_VERTICAL);
        info.setMinimumHeight(ui.dp(48));
        info.setPadding(ui.dp(compact ? 2 : 6), ui.dp(4), ui.dp(compact ? 2 : 6), ui.dp(4));
        WorkspaceIconView link = new WorkspaceIconView(activity, WorkspaceIconView.NODE_LINK,
                Workspace.COLOR_FOLDER);
        link.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(ui.dp(16), ui.dp(16));
        iconParams.rightMargin = ui.dp(6);
        info.addView(link, iconParams);
        TextView text = ui.catalogText(activity.getString(R.string.cl_node_parameter_connected, name),
                textSize, Workspace.COLOR_MUTED);
        text.setMaxLines(2);
        text.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(text, new LinearLayout.LayoutParams(0, -2, 1f));
        return info;
    }

    /** Local display preferences scoped to the SAF project; never written to game files. */
    private final class PreviewReferenceDraft {
        private static final int HORIZONTAL = 0, VERTICAL = 1;
        private final android.content.SharedPreferences preferences = activity.getSharedPreferences(
                "node_preview_reference", android.content.Context.MODE_PRIVATE);
        private final String key = editor.currentStorage().recoveryProject() + ":";
        private final int deviceShort, deviceLong, originalMode;
        private int mode;
        private final LinearLayout choices = new LinearLayout(activity);
        private final TextView[] options = new TextView[2];
        private Runnable changed;

        PreviewReferenceDraft() {
            android.util.DisplayMetrics metrics = new android.util.DisplayMetrics();
            activity.getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
            // Estimate logical display dimensions; the game may use a different window or DPI policy.
            float density = metrics.density > 0 ? metrics.density : 1;
            int w = Math.max(1, Math.min(NodeGraph.GraphicViewport.MAX_DIMENSION,
                    Math.round(metrics.widthPixels / density)));
            int h = Math.max(1, Math.min(NodeGraph.GraphicViewport.MAX_DIMENSION,
                    Math.round(metrics.heightPixels / density)));
            deviceShort = Math.min(w, h);
            deviceLong = Math.max(w, h);
            // Previously saved custom mode is no longer offered.
            mode = preferences.getInt(key + "mode", HORIZONTAL) == VERTICAL ? VERTICAL : HORIZONTAL;
            originalMode = mode;
            choices.setOrientation(LinearLayout.HORIZONTAL);
            choices.setPadding(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(2));
            choices.setBackground(ui.surface(Workspace.COLOR_PANEL, 8));
            int[] labels = {R.string.cl_node_reference_horizontal, R.string.cl_node_reference_vertical};
            for (int i = 0; i < options.length; i++) {
                final int option = i;
                TextView item = ui.control();
                options[i] = item;
                item.setText(labels[i]);
                item.setTextSize(12);
                item.setSingleLine(true);
                item.setEllipsize(android.text.TextUtils.TruncateAt.END);
                item.setPadding(ui.dp(4), 0, ui.dp(4), 0);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ui.dp(44), 1f);
                if (i != 0) p.leftMargin = ui.dp(2);
                choices.addView(item, p);
                item.setOnClickListener(view -> {
                    if (mode == option) return;
                    mode = option;
                    update();
                });
            }
            update();
        }

        boolean isChanged() { return mode != originalMode; }
        int width() { return mode == HORIZONTAL ? deviceLong : deviceShort; }
        int height() { return mode == HORIZONTAL ? deviceShort : deviceLong; }
        private void update() {
            for (int i = 0; i < options.length; i++) {
                boolean selected = i == mode;
                options[i].setSelected(selected);
                options[i].setTextColor(selected ? Workspace.COLOR_FOLDER : Workspace.COLOR_TEXT);
                if (selected) {
                    GradientDrawable background = ui.surface(Workspace.COLOR_FIELD, 7);
                    background.setStroke(Math.max(1, ui.dp(1)), Workspace.COLOR_FOLDER);
                    options[i].setBackground(background);
                } else options[i].setBackgroundColor(Color.TRANSPARENT);
            }
            if (changed != null) changed.run();
        }
        void save() {
            preferences.edit().putInt(key + "mode", mode)
                    .remove(key + "width").remove(key + "height").apply();
        }
    }

    /** Edit a detached RGBA draft. Only Apply changes the graph. */
    private void showColorParameters(NodeGraph current, NodeGraph.Node node) {
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        LinearLayout panel = ui.dialogPanel();
        CodeLoveDialogHeader heading = new CodeLoveDialogHeader(activity, ui.nodeTitle(node.kind),
                android.R.string.cancel, WorkspaceIconView.CHECK, R.string.cl_node_apply_parameter, false);
        String[] original = new String[4];
        NodeGraph.Node[] sources = new NodeGraph.Node[4];
        for (int i = 0; i < 4; i++) {
            original[i] = node.inputText(i);
            sources[i] = node.dataSource(i);
        }
        String[] draft = original.clone();
        LinearLayout[] rows = new LinearLayout[4];
        EditText[] fields = new EditText[4];
        LinearLayout sample = new LinearLayout(activity);
        sample.setGravity(Gravity.CENTER_VERTICAL);
        TextView previewLabel = ui.catalogText("", 13, Workspace.COLOR_MUTED);
        sample.addView(previewLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        View swatch = new View(activity) {
            private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                NodeEditorPresentation.drawColorSwatch(canvas, brush, ui.dp(1), ui.dp(1),
                        getWidth() - ui.dp(1), getHeight() - ui.dp(1), node.previewColor(draft));
            }
        };
        swatch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        sample.addView(swatch, new LinearLayout.LayoutParams(ui.dp(90), ui.dp(32)));
        panel.addView(sample, new LinearLayout.LayoutParams(-1, -2));

        TextView error = ui.catalogText("", 12, Workspace.COLOR_DANGER);
        error.setPadding(0, ui.dp(4), 0, ui.dp(4));
        error.setVisibility(View.GONE);
        FrameLayout apply = heading.primary;
        FrameLayout cancel = heading.close;
        Runnable updatePreview = () -> {
            boolean valid = true;
            boolean editable = false;
            for (int i = 0; i < 4; i++) {
                if (sources[i] != null) continue;
                editable = true;
                if (!NodeGraph.validColorEdit(original[i], draft[i])) valid = false;
            }
            previewLabel.setText(!valid ? R.string.cl_node_color_range
                    : node.previewColor(draft) == null ? R.string.cl_node_color_dynamic
                    : R.string.cl_node_color_preview);
            error.setText(R.string.cl_node_color_range);
            error.setVisibility(valid ? View.GONE : View.VISIBLE);
            heading.primary.setEnabled(editable && valid);
            swatch.invalidate();
        };

        for (int i = 0; i < 4; i++) {
            final int port = i;
            NodeGraph.Node source = sources[i];
            String channel = ui.inputLabel(node, i);
            LinearLayout row = new LinearLayout(activity);
            rows[i] = row;
            row.setGravity(Gravity.CENTER_VERTICAL);
            int tint = i == 0 ? 0xffd86b6b : i == 1 ? 0xff52aa7b
                    : i == 2 ? 0xff6699e8 : Workspace.COLOR_MUTED;
            TextView label = ui.catalogText(channel, 14, Workspace.COLOR_TEXT);
            label.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(label, new LinearLayout.LayoutParams(ui.dp(26), -2));
            SeekBar slider = new SeekBar(activity);
            slider.setMax(10);
            styleColorSlider(slider, tint);
            slider.setContentDescription(channel);
            row.addView(slider, new LinearLayout.LayoutParams(0, ui.dp(48), 1f));
            if (source != null) {
                boolean literal = source.kind == NodeGraph.Kind.NUMBER;
                String name = literal ? source.text()
                        : source.kind.hasNamedParameter() ? source.text() : ui.nodeTitle(source.kind);
                LinearLayout connected = connectedParameter(name, 12, true);
                row.addView(connected, new LinearLayout.LayoutParams(ui.dp(132), -2));
                slider.setEnabled(false);
                slider.setAlpha(0.45f);
                slider.setContentDescription(channel + " — "
                        + activity.getString(R.string.cl_node_parameter_connected, name));
                if (literal) slider.setProgress(colorProgress(source.text()));
                else slider.setThumb(null);
            } else {
                EditText value = new EditText(activity);
                fields[i] = value;
                value.setSingleLine(true);
                value.setTextSize(14);
                value.setTextColor(Workspace.COLOR_TEXT);
                value.setGravity(Gravity.CENTER);
                value.setPadding(ui.dp(6), 0, ui.dp(6), 0);
                value.setBackground(ui.surface(Workspace.COLOR_FIELD, 8));
                ui.applyParameterSelectionAppearance(value);
                // Keep existing decimal/exponent literals intact while requesting a numeric keyboard.
                value.setRawInputType(android.text.InputType.TYPE_CLASS_NUMBER
                        | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                        | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
                value.setImeOptions(EditorInfo.IME_ACTION_DONE
                        | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
                value.setContentDescription(channel);
                value.setText(original[i]);
                restrictUnitInput(value);
                row.addView(value, new LinearLayout.LayoutParams(ui.dp(80), ui.dp(48)));
                slider.setProgress(colorProgress(original[i]));
                value.addTextChangedListener(new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                    @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                        draft[port] = s.toString().trim().replace(',', '.');
                        if (NodeGraph.validColorEdit(original[port], draft[port]))
                            slider.setProgress(colorProgress(draft[port]));
                        updatePreview.run();
                    }
                    @Override public void afterTextChanged(Editable s) {}
                });
                slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                        if (fromUser) value.setText(NodeGraph.scrubUnit("0", progress));
                    }
                    @Override public void onStartTrackingTouch(SeekBar bar) {}
                    @Override public void onStopTrackingTouch(SeekBar bar) {}
                });
            }
            panel.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        panel.addView(error);
        cancel.setOnClickListener(v -> dialog.dismiss());
        apply.setOnClickListener(v -> {
            if (editor.currentGraph() != current || !current.nodes().contains(node)) {
                dialog.dismiss();
                return;
            }
            for (int i = 0; i < 4; i++) {
                if (node.dataSource(i) != sources[i] || !node.inputText(i).equals(original[i])) {
                    dialog.dismiss();
                    CodeLoveNotice.show(activity, R.string.cl_node_invalid_parameter);
                    return;
                }
            }
            if (!current.setColorInputs(node, draft)) {
                updatePreview.run();
                return;
            }
            dialog.dismiss();
            editor.refreshContent();
        });
        updatePreview.run();
        openAdaptiveParameters(dialog, panel, heading, rows, fields, null);
    }

    void openAdaptiveParameters(Dialog dialog, LinearLayout panel, CodeLoveDialogHeader heading,
                                        View[] rows, EditText[] fields, View graphicPreview) {
        LinearLayout shell = new LinearLayout(activity);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackground(ui.surface(Workspace.COLOR_PANEL, 16));
        shell.setClipToOutline(true);
        shell.setFocusableInTouchMode(true);
        // Keep actions outside the scrolling form, even with the keyboard visible.
        heading.setPadding(ui.dp(12), ui.dp(4), ui.dp(8), ui.dp(4));
        shell.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        // The shell owns the dialog surface; the inner form has no second border.
        panel.setBackground(null);
        panel.setClipToOutline(false);
        panel.setPadding(ui.dp(12), ui.dp(2), ui.dp(12), ui.dp(10));

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.HORIZONTAL);
        ScrollView scroll = new ScrollView(activity);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroll.setFocusableInTouchMode(true);
        if (graphicPreview == null) {
            shell.addView(body, new LinearLayout.LayoutParams(-1, -2, 1f));
            scroll.addView(panel, new ScrollView.LayoutParams(-1, -2));
            body.addView(scroll, new LinearLayout.LayoutParams(0, -2, 1f));
        } else {
            // Scroll only when needed on unusually short displays. Both columns
            // share the same compact layout, with the fixed header outside it.
            body.setGravity(Gravity.CENTER_VERTICAL);
            body.addView(panel, new LinearLayout.LayoutParams(0, -2, 1f));
            scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
            shell.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1f));
        }
        if (graphicPreview != null) {
            LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(0, -2, 0.9f);
            previewParams.setMargins(0, ui.dp(4), ui.dp(12), ui.dp(8));
            body.addView(graphicPreview, previewParams);
        }
        Runnable finishEditing = () -> {
            android.view.inputmethod.InputMethodManager ime =
                    (android.view.inputmethod.InputMethodManager) activity.getSystemService(
                            android.content.Context.INPUT_METHOD_SERVICE);
            if (ime != null && shell.getWindowToken() != null)
                ime.hideSoftInputFromWindow(shell.getWindowToken(), 0);
            // Remove focus only after the IME hide request; drafts remain untouched.
            shell.requestFocus();
        };

        // As in the workspace, use IME insets on current Android and the visible
        // window frame on older versions. Keep the same views and detached draft.
        android.graphics.Rect visible = new android.graphics.Rect();
        activity.getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
        final int closedBottom = visible.bottom;
        final Runnable[] sync = new Runnable[1];
        final android.view.ViewTreeObserver.OnGlobalLayoutListener layout = () -> {
            if (sync[0] != null) sync[0].run();
        };
        editor.openNodeDialog(dialog, shell, graphicPreview == null ? 460 : 720,
                WindowManager.LayoutParams.WRAP_CONTENT, () -> {
            if (dialog.getWindow() != null) {
                View decor = dialog.getWindow().getDecorView();
                if (decor.getViewTreeObserver().isAlive())
                    decor.getViewTreeObserver().removeOnGlobalLayoutListener(layout);
            }
            scroll.setOnApplyWindowInsetsListener(null);
            sync[0] = null;
        });
        Window window = dialog.getWindow();
        if (window == null) return;
        View decor = window.getDecorView();
        final int[] compactPort = {-1};
        sync[0] = () -> {
            if (!dialog.isShowing()) return;
            android.view.WindowInsets insets = decor.getRootWindowInsets();
            boolean keyboard;
            if (android.os.Build.VERSION.SDK_INT >= 30 && insets != null) {
                keyboard = insets.isVisible(android.view.WindowInsets.Type.ime());
            } else {
                decor.getWindowVisibleDisplayFrame(visible);
                keyboard = closedBottom - visible.bottom > ui.dp(80);
            }
            // Keep the compact view until the keyboard is actually hidden, even
            // if the keyboard's Done action has moved focus away from the field.
            int active = keyboard ? compactPort[0] : -1;
            if (keyboard) {
                for (int i = 0; i < fields.length; i++) {
                    if (fields[i] != null && fields[i].hasFocus()) {
                        active = i;
                        break;
                    }
                }
            }
            if (compactPort[0] == active) return;
            compactPort[0] = active;
            boolean compact = active >= 0;
            // Reserve the reduced keyboard viewport for the focused field and fixed actions.
            if (graphicPreview != null) graphicPreview.setVisibility(compact ? View.GONE : View.VISIBLE);
            for (EditText field : fields) {
                if (field instanceof NodeScrubNumberField)
                    ((NodeScrubNumberField) field).setScrubEnabled(!compact);
            }
            for (int i = 0; i < rows.length; i++)
                rows[i].setVisibility(!compact || i == active ? View.VISIBLE : View.GONE);
            // Keep focus and draft values when switching the visible fields.
            scroll.post(() -> {
                if (dialog.isShowing()) scroll.scrollTo(0, 0);
            });
        };
        decor.getViewTreeObserver().addOnGlobalLayoutListener(layout);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            v.post(() -> { if (sync[0] != null) sync[0].run(); });
            return insets;
        });
        for (EditText field : fields) {
            if (field == null) continue;
            field.setOnFocusChangeListener((v, focused) ->
                    v.post(() -> { if (sync[0] != null) sync[0].run(); }));
            field.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId != EditorInfo.IME_ACTION_DONE) return false;
                finishEditing.run();
                return true;
            });
        }
        scroll.requestApplyInsets();
    }

    private void styleColorSlider(SeekBar slider, int tint) {
        GradientDrawable track = ui.surface(Workspace.COLOR_BORDER, 5);
        GradientDrawable fill = ui.surface(tint, 5);
        android.graphics.drawable.ClipDrawable progress =
                new android.graphics.drawable.ClipDrawable(fill, Gravity.LEFT,
                        android.graphics.drawable.ClipDrawable.HORIZONTAL);
        android.graphics.drawable.LayerDrawable layers =
                new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{track, progress});
        layers.setId(0, android.R.id.background);
        layers.setId(1, android.R.id.progress);
        for (int i = 0; i < 2; i++) {
            layers.setLayerHeight(i, ui.dp(8));
            layers.setLayerGravity(i, Gravity.FILL_HORIZONTAL | Gravity.CENTER_VERTICAL);
        }
        slider.setProgressDrawable(layers);
        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(tint);
        thumb.setSize(ui.dp(20), ui.dp(20));
        thumb.setStroke(ui.dp(2), Workspace.COLOR_PANEL);
        slider.setThumb(thumb);
        slider.setThumbOffset(ui.dp(10));
        slider.setPadding(ui.dp(12), 0, ui.dp(12), 0);
    }

    private static int colorProgress(String value) {
        return (int) Math.round(Math.max(0, Math.min(1, Double.parseDouble(value))) * 10);
    }

    void dismissInlineEditor() {
        if (inlineEditor != null) inlineEditor.dismiss();
        inlineEditor = null;
    }

    /** A small editor anchored over the tapped parameter; full Parameters stays available. */
    void editInline(NodeGraph current, NodeGraph.Node node, int port, float px, float py) {
        if (editor.currentGraph() != current || !editor.canOpenNodeDialog() || !current.nodes().contains(node)) return;
        final NodeGraph.Kind kind = node.kind;
        if (port < -1 || port >= kind.inputCount() || (port < 0 && kind.parameterType == null)
                || (port >= 0 && node.dataSource(port) != null) || kind.isColor()) return;
        final String original = port < 0 ? node.text() : node.inputText(port);
        if (kind == NodeGraph.Kind.SET_TABLE || original.indexOf('\n') >= 0 || original.indexOf('\r') >= 0) {
            editor.canvas().selected = node;
            show(current, node);
            return;
        }
        final NodeGraph.ValueType type = port < 0 ? kind.parameterType : kind.inputAt(port).type;
        final String[] draft = {original};
        LinearLayout panel = ui.dialogPanel();
        panel.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6));
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        panel.addView(row);
        String label = port < 0 ? activity.getString(kind.hasNamedParameter()
                ? ui.parameterNameLabel(kind) : R.string.cl_node_value_input) : ui.inputLabel(node, port);
        TextView title = ui.catalogText(label, 12, Workspace.COLOR_MUTED);
        panel.addView(title, 0);
        EditText field = null;
        TextView error = ui.catalogText("", 11, Workspace.COLOR_DANGER);
        error.setText(R.string.cl_node_invalid_parameter);
        error.setVisibility(View.GONE);
        final android.widget.PopupWindow popup = new android.widget.PopupWindow(panel,
                ui.dp(252), android.view.ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(ui.dp(8));
        popup.setInputMethodMode(android.widget.PopupWindow.INPUT_METHOD_NEEDED);
        popup.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        popup.setOnDismissListener(() -> { if (inlineEditor == popup) inlineEditor = null; });
        WorkspaceIconView ok = new WorkspaceIconView(activity, WorkspaceIconView.CHECK, Workspace.COLOR_FOLDER);
        WorkspaceIconView close = new WorkspaceIconView(activity, WorkspaceIconView.CLOSE, Workspace.COLOR_MUTED);
        FrameLayout accept = ui.iconControl(ok), cancel = ui.iconControl(close);
        ui.labelControl(accept, R.string.cl_node_apply_parameter);
        ui.labelControl(cancel, android.R.string.cancel);
        Runnable validate = () -> {
            boolean valid = NodeGraph.validatedParameter(kind, port, draft[0]) != null;
            accept.setEnabled(valid);
            accept.setAlpha(valid ? 1f : .45f);
            error.setVisibility(valid ? View.GONE : View.VISIBLE);
        };
        Runnable apply = () -> {
            if (editor.currentGraph() != current || !editor.isShown() || !current.nodes().contains(node) || node.kind != kind
                    || (port >= 0 && node.dataSource(port) != null)
                    || !original.equals(port < 0 ? node.text() : node.inputText(port))) {
                popup.dismiss();
                return;
            }
            boolean saved = port < 0 ? current.setText(node, draft[0])
                    : current.setInputText(node, port, draft[0]);
            if (!saved) { validate.run(); return; }
            popup.dismiss();
            editor.refreshContent();
        };
        if (type == NodeGraph.ValueType.BOOLEAN) {
            android.widget.RadioGroup choices = new android.widget.RadioGroup(activity);
            choices.setOrientation(LinearLayout.HORIZONTAL);
            int yes = View.generateViewId(), no = View.generateViewId();
            for (boolean value : new boolean[]{true, false}) {
                android.widget.RadioButton option = new android.widget.RadioButton(activity);
                option.setId(value ? yes : no);
                option.setText(Boolean.toString(value));
                option.setTextSize(12);
                option.setTextColor(Workspace.COLOR_TEXT);
                option.setButtonTintList(null);
                option.setButtonDrawable(booleanRadioIndicator());
                choices.addView(option, new android.widget.RadioGroup.LayoutParams(0, ui.dp(40), 1f));
            }
            choices.check("true".equals(original) ? yes : no);
            choices.setOnCheckedChangeListener((group, id) -> {
                if (id != -1) { draft[0] = id == yes ? "true" : "false"; validate.run(); }
            });
            row.addView(choices, new LinearLayout.LayoutParams(0, -2, 1f));
        } else {
            // A quick field is deliberately single-line. Multiline values keep
            // their existing full parameter editor and are not flattened.
            field = new EditText(activity);
            styleVariantField(field, type, original, port < 0 && kind.isVariable() ? NodeGraph.MAX_VARIABLE_PATH
                    : port < 0 && kind.hasNamedParameter()
                    ? kind.isVariable() || kind.isMedia() || kind.isTable() || kind.isNamedPhysics() || kind.isAnimation() ? NodeGraph.MAX_VARIABLE_NAME_LENGTH : NodeGraph.MAX_REFERENCE_LENGTH
                    : NodeGraph.MAX_TEXT_LENGTH);
            if (kind == NodeGraph.Kind.AUDIO_VOLUME && port == 0) restrictUnitInput(field);
            field.setContentDescription(label);
            field.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    draft[0] = type == NodeGraph.ValueType.NUMBER ? s.toString().replace(',', '.') : s.toString();
                    validate.run();
                }
                @Override public void afterTextChanged(Editable e) {}
            });
            field.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId != EditorInfo.IME_ACTION_DONE) return false;
                if (accept.isEnabled()) apply.run();
                return true;
            });
            row.addView(field, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        accept.setOnClickListener(v -> apply.run());
        cancel.setOnClickListener(v -> popup.dismiss());
        row.addView(accept, new LinearLayout.LayoutParams(ui.dp(36), ui.dp(44)));
        row.addView(cancel, new LinearLayout.LayoutParams(ui.dp(36), ui.dp(44)));
        panel.addView(error);
        validate.run();

        int[] location = new int[2];
        editor.canvas().getLocationOnScreen(location);
        android.graphics.Rect visible = new android.graphics.Rect();
        editor.canvas().getWindowVisibleDisplayFrame(visible);
        int width = Math.max(1, Math.min(ui.dp(252), visible.width() - ui.dp(12)));
        popup.setWidth(width);
        int left = Math.max(visible.left + ui.dp(6),
                Math.min(location[0] + (int) px, visible.right - width - ui.dp(6)));
        int top = Math.max(visible.top + ui.dp(6),
                Math.min(location[1] + (int) py - ui.dp(26), visible.bottom - ui.dp(100)));
        inlineEditor = popup;
        popup.showAtLocation(editor.canvas(), Gravity.TOP | Gravity.LEFT, left, top);
        if (field != null) {
            EditText input = field;
            input.requestFocus();
            input.selectAll();
            input.post(() -> {
                if (inlineEditor != popup || !popup.isShowing()) return;
                android.view.inputmethod.InputMethodManager ime =
                        (android.view.inputmethod.InputMethodManager) activity.getSystemService(
                                android.content.Context.INPUT_METHOD_SERVICE);
                if (ime != null) ime.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            });
        }
    }
}
