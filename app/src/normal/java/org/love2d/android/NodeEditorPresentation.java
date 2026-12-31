// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Localized labels and shared Node Editor widget appearance. */
final class NodeEditorPresentation {
    private final Activity activity;
    NodeEditorPresentation(Activity activity) { this.activity = activity; }

    FrameLayout iconControl(WorkspaceIconView icon) {
        FrameLayout frame = new FrameLayout(activity);
        frame.setFocusable(true);
        frame.addView(icon, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        return frame;
    }

    void labelControl(View control, int resource) {
        String label = activity.getString(resource);
        control.setContentDescription(label);
        if (android.os.Build.VERSION.SDK_INT >= 26) control.setTooltipText(label);
    }

    TextView control() {
        TextView v = new TextView(activity);
        v.setGravity(Gravity.CENTER);
        v.setTextSize(12);
        v.setPadding(dp(10), 0, dp(10), 0);
        v.setFocusable(true);
        return v;
    }

    int categoryColor(boolean action) {
        return action ? (Workspace.isLightTheme() ? 0xFF247958 : 0xFF79C5A2)
                : Workspace.COLOR_LUA;
    }

    int dataColor() {
        return Workspace.COLOR_FOLDER;
    }

    int categoryColor(NodeGraph.Category category) {
        if (category == NodeGraph.Category.VARIABLES)
            return Workspace.isLightTheme() ? 0xFF236F88 : 0xFF83C8DF;
        if (category == NodeGraph.Category.MATH)
            return Workspace.isLightTheme() ? 0xFF91621B : 0xFFE1BD77;
        if (category == NodeGraph.Category.COMPARISON)
            return Workspace.isLightTheme() ? 0xFF7851A0 : 0xFFC2A5EF;
        if (category == NodeGraph.Category.LOGIC)
            return Workspace.isLightTheme() ? 0xFF356D54 : 0xFF87CDAA;
        if (category == NodeGraph.Category.TEXT)
            return Workspace.isLightTheme() ? 0xFF8A6D1F : 0xFFE3C870;
        if (category == NodeGraph.Category.INPUT)
            return Workspace.isLightTheme() ? 0xFF6B4FA0 : 0xFFBBA6E8;
        if (category == NodeGraph.Category.FLOW)
            return Workspace.isLightTheme() ? 0xFF975130 : 0xFFE6AC8C;
        if (category == NodeGraph.Category.EXTERNAL)
            return Workspace.isLightTheme() ? 0xFF3167A2 : 0xFF8CB8EF;
        if (category == NodeGraph.Category.GRAPHICS || category == NodeGraph.Category.IMAGES)
            return Workspace.isLightTheme() ? 0xFF9A446B : 0xFFEAA5C5;
        if (category == NodeGraph.Category.PHYSICS)
            return Workspace.isLightTheme() ? 0xFF925F35 : 0xFFE2B38A;
        if (category == NodeGraph.Category.ANIMATIONS)
            return Workspace.isLightTheme() ? 0xFF7851A0 : 0xFFC2A5EF;
        if (category == NodeGraph.Category.TABLES)
            return Workspace.isLightTheme() ? 0xFF527229 : 0xFFC1DA88;
        if (category == NodeGraph.Category.AUDIO)
            return Workspace.isLightTheme() ? 0xFF266D75 : 0xFF83CDD2;
        if (category == NodeGraph.Category.FUNCTIONS)
            return Workspace.isLightTheme() ? 0xFF8A4A1F : 0xFFF0A060;
        return category == NodeGraph.Category.VALUES ? dataColor()
                : categoryColor(category != NodeGraph.Category.EVENTS);
    }

    String familyTitle(NodeGraph.Kind kind) {
        switch (kind.catalogKind()) {
            case SET_NUMBER: return activity.getString(R.string.cl_node_define_variable);
            case GET_NUMBER: return activity.getString(R.string.cl_node_read_variable);
            case INCREASE_VARIABLE: return activity.getString(R.string.cl_node_change_variable);
            case AUDIO_PLAY: return activity.getString(R.string.cl_node_audio_control);
            case ADD: return activity.getString(R.string.cl_node_math_operation);
            case EQUAL: return activity.getString(R.string.cl_node_comparison);
            default: return variantLabel(kind);
        }
    }

    String nodeTitle(NodeGraph.Kind kind) {
        if (kind.isVariableChange() || kind.isAudioControl()) return variantLabel(kind);
        if (kind.operator != null && (kind.category == NodeGraph.Category.MATH
                || kind.category == NodeGraph.Category.COMPARISON || kind.category == NodeGraph.Category.TEXT))
            return variantLabel(kind) + " (" + kind.operator + ")";
        return familyTitle(kind);
    }

    String variantLabel(NodeGraph.Kind kind) {
        switch (kind) {
            case PRINT: return activity.getString(R.string.cl_node_console_print);
            case TEXT: return activity.getString(R.string.cl_node_value_text);
            case NUMBER: return activity.getString(R.string.cl_node_value_number);
            case BOOLEAN: return activity.getString(R.string.cl_node_value_boolean);
            case GET_NUMBER: return activity.getString(R.string.cl_node_get_number);
            case SET_NUMBER: return activity.getString(R.string.cl_node_set_number);
            case SET_TABLE: return activity.getString(R.string.cl_node_value_table);
            case GET_TEXT: return activity.getString(R.string.cl_node_get_text);
            case SET_TEXT: return activity.getString(R.string.cl_node_set_text);
            case GET_BOOLEAN: return activity.getString(R.string.cl_node_get_boolean);
            case SET_BOOLEAN: return activity.getString(R.string.cl_node_set_boolean);
            case INCREASE_VARIABLE: return activity.getString(R.string.cl_node_increase_variable);
            case DECREASE_VARIABLE: return activity.getString(R.string.cl_node_decrease_variable);
            case TOGGLE_VARIABLE: return activity.getString(R.string.cl_node_toggle_variable);
            case ADD: return activity.getString(R.string.cl_node_math_add);
            case SUBTRACT: return activity.getString(R.string.cl_node_math_subtract);
            case MULTIPLY: return activity.getString(R.string.cl_node_math_multiply);
            case DIVIDE: return activity.getString(R.string.cl_node_math_divide);
            case MODULO: return activity.getString(R.string.cl_node_math_modulo);
            case POWER: return activity.getString(R.string.cl_node_math_power);
            case EQUAL: case EQUAL_NUMBER: case EQUAL_BOOLEAN:
                return activity.getString(R.string.cl_node_logic_equal);
            case NOT_EQUAL: case NOT_EQUAL_NUMBER: case NOT_EQUAL_BOOLEAN:
                return activity.getString(R.string.cl_node_logic_not_equal);
            case GREATER: return activity.getString(R.string.cl_node_logic_greater);
            case LESS: return activity.getString(R.string.cl_node_logic_less);
            case GREATER_EQUAL: return activity.getString(R.string.cl_node_logic_greater_equal);
            case LESS_EQUAL: return activity.getString(R.string.cl_node_logic_less_equal);
            case AND: return activity.getString(R.string.cl_node_logic_and);
            case OR: return activity.getString(R.string.cl_node_logic_or);
            case NOT: return activity.getString(R.string.cl_node_logic_not);
            case IF: return activity.getString(R.string.cl_node_flow_if);
            case IF_ELSE: return activity.getString(R.string.cl_node_flow_if_else);
            case FOR: return activity.getString(R.string.cl_node_flow_for);
            case EXTERNAL_GET_NUMBER: return activity.getString(R.string.cl_node_external_get_number);
            case EXTERNAL_SET_NUMBER: return activity.getString(R.string.cl_node_external_set_number);
            case EXTERNAL_GET_TEXT: return activity.getString(R.string.cl_node_external_get_text);
            case EXTERNAL_SET_TEXT: return activity.getString(R.string.cl_node_external_set_text);
            case EXTERNAL_GET_BOOLEAN: return activity.getString(R.string.cl_node_external_get_boolean);
            case EXTERNAL_SET_BOOLEAN: return activity.getString(R.string.cl_node_external_set_boolean);
            case REQUIRE_MODULE: return activity.getString(R.string.cl_node_require_module);
            case CALL_FUNCTION: return activity.getString(R.string.cl_node_call_function);
            case CALL_FUNCTION_ARG: return activity.getString(R.string.cl_node_call_function_arg);
            case GRAPHICS_COLOR: return activity.getString(R.string.cl_node_graphics_color);
            case GRAPHICS_BACKGROUND: return activity.getString(R.string.cl_node_graphics_background);
            case GRAPHICS_RECTANGLE: return activity.getString(R.string.cl_node_graphics_rectangle);
            case GRAPHICS_CIRCLE: return activity.getString(R.string.cl_node_graphics_circle);
            case GRAPHICS_LINE: return activity.getString(R.string.cl_node_graphics_line);
            case GRAPHICS_PRINT: return activity.getString(R.string.cl_node_graphics_print);
            case GRAPHICS_WIDTH: return activity.getString(R.string.cl_node_graphics_width);
            case GRAPHICS_HEIGHT: return activity.getString(R.string.cl_node_graphics_height);
            case IMAGE_LOAD: return activity.getString(R.string.cl_node_image_load);
            case IMAGE_DRAW: return activity.getString(R.string.cl_node_image_draw);
            case AUDIO_LOAD: return activity.getString(R.string.cl_node_audio_load);
            case AUDIO_PLAY: return activity.getString(R.string.cl_node_audio_play);
            case AUDIO_PAUSE: return activity.getString(R.string.cl_node_audio_pause);
            case AUDIO_STOP: return activity.getString(R.string.cl_node_audio_stop);
            case AUDIO_LOOP: return activity.getString(R.string.cl_node_audio_loop);
            case AUDIO_VOLUME: return activity.getString(R.string.cl_node_audio_volume);
            case TABLE_CREATE: return activity.getString(R.string.cl_node_table_create);
            case TABLE_APPEND_NUMBER: case TABLE_APPEND_TEXT: case TABLE_APPEND_BOOLEAN:
                return activity.getString(R.string.cl_node_table_append);
            case TABLE_SET_NUMBER: case TABLE_SET_TEXT: case TABLE_SET_BOOLEAN:
                return activity.getString(R.string.cl_node_table_set);
            case TABLE_GET_NUMBER: case TABLE_GET_TEXT: case TABLE_GET_BOOLEAN:
                return activity.getString(R.string.cl_node_table_get);
            case TABLE_REMOVE: return activity.getString(R.string.cl_node_table_remove);
            case TABLE_LENGTH: return activity.getString(R.string.cl_node_table_length);
            case PHYSICS_WORLD: return activity.getString(R.string.cl_node_physics_world);
            case PHYSICS_STEP: return activity.getString(R.string.cl_node_physics_step);
            case PHYSICS_BODY: return activity.getString(R.string.cl_node_physics_body);
            case PHYSICS_VELOCITY: return activity.getString(R.string.cl_node_physics_velocity);
            case PHYSICS_IMPULSE: return activity.getString(R.string.cl_node_physics_impulse);
            case PHYSICS_X: return activity.getString(R.string.cl_node_physics_x);
            case PHYSICS_Y: return activity.getString(R.string.cl_node_physics_y);
            case PHYSICS_ANGLE: return activity.getString(R.string.cl_node_physics_angle);
            case PHYSICS_TOUCHING: return activity.getString(R.string.cl_node_physics_touching);
            case ANIMATION_CREATE: case ANIMATION_CREATE_SEQUENCE: return activity.getString(R.string.cl_node_animation_create);
            case ANIMATION_STEP: return activity.getString(R.string.cl_node_animation_step);
            case ANIMATION_DRAW: return activity.getString(R.string.cl_node_animation_draw);
            case KEY_VALUE: return activity.getString(R.string.cl_node_key_value);
            case MOUSE_X: return activity.getString(R.string.cl_node_mouse_x);
            case MOUSE_Y: return activity.getString(R.string.cl_node_mouse_y);
            case MOUSE_BUTTON: return activity.getString(R.string.cl_node_mouse_button);
            case TOUCH_X: return activity.getString(R.string.cl_node_touch_x);
            case TOUCH_Y: return activity.getString(R.string.cl_node_touch_y);
            case FOCUS_VALUE: return activity.getString(R.string.cl_node_focus);
            case RESIZE_WIDTH: return activity.getString(R.string.cl_node_resize_width);
            case RESIZE_HEIGHT: return activity.getString(R.string.cl_node_resize_height);
            case LOOP_INDEX: return activity.getString(R.string.cl_node_loop_index);
            case JOIN: return activity.getString(R.string.cl_node_join);
            case NUMBER_TO_TEXT: return activity.getString(R.string.cl_node_to_text);
            case TEXT_TO_NUMBER: return activity.getString(R.string.cl_node_to_number);
            case TEXT_LENGTH: return activity.getString(R.string.cl_node_text_length);
            case RANDOM: return activity.getString(R.string.cl_node_random);
            case FLOOR: return activity.getString(R.string.cl_node_floor);
            case CEIL: return activity.getString(R.string.cl_node_ceil);
            case ABS: return activity.getString(R.string.cl_node_abs);
            case SQRT: return activity.getString(R.string.cl_node_sqrt);
            case MINIMUM: return activity.getString(R.string.cl_node_min);
            case MAXIMUM: return activity.getString(R.string.cl_node_max);
            case TIME: return activity.getString(R.string.cl_node_time);
            case KEY_DOWN: return activity.getString(R.string.cl_node_key_down);
            case MOUSE_X_NOW: return activity.getString(R.string.cl_node_mouse_x_now);
            case MOUSE_Y_NOW: return activity.getString(R.string.cl_node_mouse_y_now);
            case MOUSE_DOWN: return activity.getString(R.string.cl_node_mouse_down);
            case VIBRATE: return activity.getString(R.string.cl_node_vibrate);
            case WINDOW_TITLE: return activity.getString(R.string.cl_node_window_title);
            case CALL_NUMBER: return activity.getString(R.string.cl_node_call_number);
            case CALL_NUMBER_WITH: return activity.getString(R.string.cl_node_call_number_with);
            case CALL_TEXT: return activity.getString(R.string.cl_node_call_text);
            case CALL_TEXT_WITH: return activity.getString(R.string.cl_node_call_text_with);
            case CALL_BOOLEAN: return activity.getString(R.string.cl_node_call_boolean);
            case CALL_BOOLEAN_WITH: return activity.getString(R.string.cl_node_call_boolean_with);
            case CALL_NUMBER_WITH2: return activity.getString(R.string.cl_node_call_number_with2);
            case CALL_TEXT_WITH2: return activity.getString(R.string.cl_node_call_text_with2);
            case CALL_BOOLEAN_WITH2: return activity.getString(R.string.cl_node_call_boolean_with2);
            case CALL_FUNCTION_ARG2: return activity.getString(R.string.cl_node_call_function_2);
            case CALL_FUNCTION_ARG3: return activity.getString(R.string.cl_node_call_function_3);
            case PRINTF: return activity.getString(R.string.cl_node_printf);
            case SET_NEW_FONT: return activity.getString(R.string.cl_node_set_new_font);
            case SET_LINE_WIDTH: return activity.getString(R.string.cl_node_set_line_width);
            case FUNCTION: return activity.getString(R.string.cl_node_function);
            case WHILE: return activity.getString(R.string.cl_node_while);
            case RETURN: return activity.getString(R.string.cl_node_return);
            case RETURN_NUMBER: return activity.getString(R.string.cl_node_return_number);
            case RETURN_TEXT: return activity.getString(R.string.cl_node_return_text);
            case RETURN_BOOLEAN: return activity.getString(R.string.cl_node_return_boolean);
            case EXPRESSION_NUMBER: return activity.getString(R.string.cl_node_expression_number);
            case EXPRESSION_TEXT: return activity.getString(R.string.cl_node_expression_text);
            default: return kind.title;
        }
    }

    TextView catalogText(String text, int size, int color) {
        TextView label = new TextView(activity);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        return label;
    }

    int catalogCategoryLabel(NodeGraph.Category category) {
        switch (category) {
            case EVENTS: return R.string.cl_node_events;
            case VALUES: return R.string.cl_node_category_values;
            case VARIABLES: return R.string.cl_node_category_variables;
            case MATH: return R.string.cl_node_category_math;
            case COMPARISON: return R.string.cl_node_category_comparison;
            case LOGIC: return R.string.cl_node_category_logic;
            case FLOW: return R.string.cl_node_category_flow;
            case DEBUG: return R.string.cl_node_category_debug;
            case EXTERNAL: return R.string.cl_node_category_external;
            case GRAPHICS: return R.string.cl_node_category_graphics;
            case IMAGES: return R.string.cl_node_category_images;
            case AUDIO: return R.string.cl_node_category_audio;
            case TABLES: return R.string.cl_node_category_tables;
            case PHYSICS: return R.string.cl_node_category_physics;
            case ANIMATIONS: return R.string.cl_node_category_animations;
            case TEXT: return R.string.cl_node_category_text;
            case INPUT: return R.string.cl_node_category_input;
            case FUNCTIONS: return R.string.cl_node_category_functions;
            default: throw new IllegalArgumentException("Unknown node category");
        }
    }

    LinearLayout dialogPanel() {
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), dp(10), dp(12), dp(10));
        panel.setBackground(surface(Workspace.COLOR_PANEL, 16));
        panel.setClipToOutline(true);
        panel.setFocusableInTouchMode(true);
        return panel;
    }

    String inputLabel(NodeGraph.Node node, int port) {
        String name = node.kind.inputAt(port).name;
        switch (name) {
            case "value": return activity.getString(R.string.cl_node_value_input);
            case "amount": return activity.getString(R.string.cl_node_change_amount);
            case "path": return activity.getString(R.string.cl_node_media_path);
            case "index": return activity.getString(R.string.cl_node_table_index);
            case "gravityX": return activity.getString(R.string.cl_node_physics_gravity_x);
            case "gravityY": return activity.getString(R.string.cl_node_physics_gravity_y);
            case "dynamic": return activity.getString(R.string.cl_node_physics_dynamic);
            case "velocityX": case "impulseX": return "X";
            case "velocityY": case "impulseY": return "Y";
            case "otherBody": return activity.getString(R.string.cl_node_physics_other);
            case "sheet": return activity.getString(R.string.cl_node_animation_sheet);
            case "frameWidth": return activity.getString(R.string.cl_node_animation_frame_width);
            case "frameHeight": return activity.getString(R.string.cl_node_animation_frame_height);
            case "frames": return activity.getString(R.string.cl_node_animation_frames);
            case "frameSequence": return activity.getString(R.string.cl_node_animation_sequence);
            case "fps": return activity.getString(R.string.cl_node_animation_fps);
            case "angle": return activity.getString(R.string.cl_node_media_angle);
            case "scale": return activity.getString(R.string.cl_node_media_scale);
            case "stream": return activity.getString(R.string.cl_node_media_stream);
            case "loop": return activity.getString(R.string.cl_node_media_loop);
            case "volume": return activity.getString(R.string.cl_node_media_volume);
            case "A":
            case "B":
                if (node.kind.category == NodeGraph.Category.COMPARISON
                        && node.kind.inputAt(port).type == NodeGraph.ValueType.ANY
                        && node.dataSource(port) == null)
                    return activity.getString(R.string.cl_node_comparison_text_operand, name);
                return name;
            case "argument": return activity.getString(R.string.cl_node_external_argument);
            case "condition": return activity.getString(R.string.cl_node_flow_condition);
            case "count": return activity.getString(R.string.cl_node_flow_count);
            case "width": return activity.getString(R.string.cl_node_graphics_width_input);
            case "height": return activity.getString(R.string.cl_node_graphics_height_input);
            case "radius": return activity.getString(R.string.cl_node_graphics_radius_input);
            default: return name;
        }
    }

    String executionLabel(NodeGraph.Kind kind, int port) {
        if (!kind.isFlow()) return activity.getString(R.string.cl_node_disconnect_action);
        if (port == 0) return activity.getString(R.string.cl_node_flow_after);
        if (port == 2) return activity.getString(R.string.cl_node_flow_false);
        if (kind == NodeGraph.Kind.FOR || kind == NodeGraph.Kind.WHILE)
            return activity.getString(R.string.cl_node_flow_body);
        return activity.getString(R.string.cl_node_flow_true);
    }

    String connectionNodeLabel(NodeGraph current, NodeGraph.Node node) {
        return nodeTitle(node.kind) + " #" + (current.nodes().indexOf(node) + 1);
    }

    String valueTypeLabel(NodeGraph.ValueType type) {
        switch (type) {
            case TABLE: return activity.getString(R.string.cl_node_value_table);
            case NUMBER: return activity.getString(R.string.cl_node_value_number);
            case TEXT: return activity.getString(R.string.cl_node_value_text);
            case BOOLEAN: return activity.getString(R.string.cl_node_value_boolean);
            default: return activity.getString(R.string.cl_node_context_any);
        }
    }

    int parameterNameLabel(NodeGraph.Kind kind) {
        if (kind == NodeGraph.Kind.REQUIRE_MODULE) return R.string.cl_node_module_name;
        if (kind == NodeGraph.Kind.FUNCTION) return R.string.cl_node_function_name;
        if (kind.isExpression()) return R.string.cl_node_expression_label;
        if (kind.isNamedPhysics()) return R.string.cl_node_physics_name;
        if (kind.isAnimation()) return R.string.cl_node_animation_name;
        if (kind.isTable()) return R.string.cl_node_table_name;
        if (kind.isMedia()) return R.string.cl_node_media_name;
        return kind.isExternal() ? R.string.cl_node_external_reference : R.string.cl_node_variable_name;
    }

    GradientDrawable surface(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        drawable.setStroke(Math.max(1, dp(1)), Workspace.COLOR_BORDER);
        return drawable;
    }

    int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    /** Checkerboard makes the alpha channel visible. Unknown runtime colors use a question mark. */
    static void drawColorSwatch(Canvas canvas, Paint paint, float left, float top,
                                float right, float bottom, Integer color) {
        paint.setStyle(Paint.Style.FILL);
        float midX = (left + right) / 2f, midY = (top + bottom) / 2f;
        paint.setColor(0xFFDDDDDD);
        canvas.drawRect(left, top, right, bottom, paint);
        paint.setColor(0xFF999999);
        canvas.drawRect(left, top, midX, midY, paint);
        canvas.drawRect(midX, midY, right, bottom, paint);
        if (color != null) {
            paint.setColor(color);
            canvas.drawRect(left, top, right, bottom, paint);
        } else {
            paint.setColor(Workspace.COLOR_FIELD);
            canvas.drawRect(left, top, right, bottom, paint);
            paint.setColor(Workspace.COLOR_MUTED);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize((bottom - top) * 0.72f);
            canvas.drawText("?", midX - paint.measureText("?") / 2f,
                    midY - (paint.ascent() + paint.descent()) / 2f, paint);
        }
        paint.setColor(Workspace.COLOR_BORDER);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f);
        canvas.drawRect(left, top, right, bottom, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    void applyParameterSelectionAppearance(EditText field) {
        field.setHighlightColor(Workspace.accent().selection(Workspace.isLightTheme()));
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            android.graphics.drawable.Drawable cursor = field.getTextCursorDrawable();
            if (cursor != null) {
                cursor = cursor.mutate();
                cursor.setTint(Workspace.COLOR_FOLDER);
                field.setTextCursorDrawable(cursor);
            }
            android.graphics.drawable.Drawable left = field.getTextSelectHandleLeft();
            if (left != null) {
                left = left.mutate();
                left.setTint(Workspace.COLOR_FOLDER);
                field.setTextSelectHandleLeft(left);
            }
            android.graphics.drawable.Drawable right = field.getTextSelectHandleRight();
            if (right != null) {
                right = right.mutate();
                right.setTint(Workspace.COLOR_FOLDER);
                field.setTextSelectHandleRight(right);
            }
            android.graphics.drawable.Drawable center = field.getTextSelectHandle();
            if (center != null) {
                center = center.mutate();
                center.setTint(Workspace.COLOR_FOLDER);
                field.setTextSelectHandle(center);
            }
        }
    }
}
