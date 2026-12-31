// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** In-memory execution graph. Does not read or modify project files. */
final class NodeGraph {
    enum Category { EVENTS, VALUES, VARIABLES, MATH, TEXT, COMPARISON, LOGIC, FLOW, INPUT, EXTERNAL, GRAPHICS, IMAGES, AUDIO, TABLES, PHYSICS, ANIMATIONS, DEBUG, FUNCTIONS }

    enum ValueType { TEXT, NUMBER, BOOLEAN, ANY, TABLE;
        boolean accepts(ValueType output) {
            return output != null && (this == ANY || this == output);
        }
    }

    static final class Input {
        final String name;
        final ValueType type;
        final String fallback;
        Input(String name, ValueType type, String fallback) {
            this.name = name; this.type = type; this.fallback = fallback;
        }
    }

    private static Input numeric(String name, String fallback) {
        return new Input(name, ValueType.NUMBER, fallback);
    }

    enum Kind {
        LOAD("love.load", ""), UPDATE("love.update", "dt", Category.EVENTS, null, ValueType.NUMBER, null),
        DRAW("love.draw", ""),
        KEY_PRESSED("love.keypressed", "key, scancode, isrepeat"),
        KEY_RELEASED("love.keyreleased", "key, scancode"),
        MOUSE_PRESSED("love.mousepressed", "x, y, button, istouch, presses"),
        MOUSE_RELEASED("love.mousereleased", "x, y, button, istouch, presses"),
        TOUCH_PRESSED("love.touchpressed", "id, x, y, dx, dy, pressure"),
        TOUCH_MOVED("love.touchmoved", "id, x, y, dx, dy, pressure"),
        TOUCH_RELEASED("love.touchreleased", "id, x, y, dx, dy, pressure"),
        FOCUS("love.focus", "focus"),
        RESIZE("love.resize", "w, h"),
        TEXT("string", ValueType.TEXT), NUMBER("number", ValueType.NUMBER),
        BOOLEAN("boolean", ValueType.BOOLEAN),

        GET_NUMBER("get_number", ValueType.NUMBER, false),
        SET_NUMBER("set_number", ValueType.NUMBER, true),
        GET_TEXT("get_text", ValueType.TEXT, false),
        SET_TEXT("set_text", ValueType.TEXT, true),
        GET_BOOLEAN("get_boolean", ValueType.BOOLEAN, false),
        SET_BOOLEAN("set_boolean", ValueType.BOOLEAN, true),
        SET_TABLE("set_table", null, Category.VARIABLES, ValueType.TEXT, null, null),
        ADD("add", "+", "0"), SUBTRACT("subtract", "-", "0"),
        MULTIPLY("multiply", "*", "0"), DIVIDE("divide", "/", "1"),
        MODULO("modulo", "%", "1"), POWER("power", "^", "1"),
        PRINT("print", null, Category.DEBUG, ValueType.TEXT, null, null,
                new Input("value", ValueType.ANY, "")),

        EXTERNAL_GET_NUMBER("external_get_number", ValueType.NUMBER, false, Category.EXTERNAL),
        EXTERNAL_SET_NUMBER("external_set_number", ValueType.NUMBER, true, Category.EXTERNAL),
        EXTERNAL_GET_TEXT("external_get_text", ValueType.TEXT, false, Category.EXTERNAL),
        EXTERNAL_SET_TEXT("external_set_text", ValueType.TEXT, true, Category.EXTERNAL),
        EXTERNAL_GET_BOOLEAN("external_get_boolean", ValueType.BOOLEAN, false, Category.EXTERNAL),
        EXTERNAL_SET_BOOLEAN("external_set_boolean", ValueType.BOOLEAN, true, Category.EXTERNAL),
        REQUIRE_MODULE("require", null, Category.EXTERNAL, ValueType.TEXT, null, null),
        CALL_FUNCTION("call_function", null, Category.EXTERNAL, ValueType.TEXT, null, null),
        CALL_FUNCTION_ARG("call_function_arg", null, Category.EXTERNAL, ValueType.TEXT, null, null,
                new Input("argument", ValueType.ANY, "")),

        GRAPHICS_COLOR("love.graphics.setColor", null, Category.GRAPHICS, null, null, null,
                numeric("R", "1"), numeric("G", "1"), numeric("B", "1"), numeric("A", "1")),
        GRAPHICS_BACKGROUND("love.graphics.setBackgroundColor", null, Category.GRAPHICS, null, null, null,
                numeric("R", "0"), numeric("G", "0"), numeric("B", "0"), numeric("A", "1")),
        GRAPHICS_RECTANGLE("love.graphics.rectangle", null, Category.GRAPHICS, null, null, null,
                numeric("X", "100"), numeric("Y", "100"), numeric("width", "80"), numeric("height", "80")),
        GRAPHICS_CIRCLE("love.graphics.circle", null, Category.GRAPHICS, null, null, null,
                numeric("X", "100"), numeric("Y", "100"), numeric("radius", "40")),
        GRAPHICS_LINE("love.graphics.line", null, Category.GRAPHICS, null, null, null,
                numeric("X1", "0"), numeric("Y1", "0"), numeric("X2", "100"), numeric("Y2", "100")),
        GRAPHICS_PRINT("love.graphics.print", null, Category.GRAPHICS, null, null, null,
                new Input("value", ValueType.ANY, "Hello"), numeric("X", "20"), numeric("Y", "20")),
        GRAPHICS_WIDTH("love.graphics.getWidth", null, Category.GRAPHICS, null, ValueType.NUMBER, null),
        GRAPHICS_HEIGHT("love.graphics.getHeight", null, Category.GRAPHICS, null, ValueType.NUMBER, null),

        EQUAL("equal", Category.COMPARISON, "==", ValueType.ANY),
        NOT_EQUAL("not_equal", Category.COMPARISON, "~=", ValueType.ANY),
        GREATER("greater", Category.COMPARISON, ">", ValueType.NUMBER),
        LESS("less", Category.COMPARISON, "<", ValueType.NUMBER),
        GREATER_EQUAL("greater_equal", Category.COMPARISON, ">=", ValueType.NUMBER),
        LESS_EQUAL("less_equal", Category.COMPARISON, "<=", ValueType.NUMBER),
        AND("and", Category.LOGIC, "and", ValueType.BOOLEAN),
        OR("or", Category.LOGIC, "or", ValueType.BOOLEAN),
        NOT("not", null, Category.LOGIC, null, ValueType.BOOLEAN, "not",
                new Input("value", ValueType.BOOLEAN, "false")),

        IF("if", null, Category.FLOW, null, null, null,
                new Input("condition", ValueType.BOOLEAN, "false")),
        IF_ELSE("if/else", null, Category.FLOW, null, null, null,
                new Input("condition", ValueType.BOOLEAN, "false")),
        FOR("for", null, Category.FLOW, null, null, null, numeric("count", "10")),
        // Preserve legacy EQUAL/NOT_EQUAL (ANY with text fallbacks). New variants
        // provide typed literal comparisons without needing separate value nodes.
        EQUAL_NUMBER("equal_number", Category.COMPARISON, "==", ValueType.NUMBER),
        NOT_EQUAL_NUMBER("not_equal_number", Category.COMPARISON, "~=", ValueType.NUMBER),
        EQUAL_BOOLEAN("equal_boolean", Category.COMPARISON, "==", ValueType.BOOLEAN),
        NOT_EQUAL_BOOLEAN("not_equal_boolean", Category.COMPARISON, "~=", ValueType.BOOLEAN),

        INCREASE_VARIABLE("increase_variable", null, Category.VARIABLES, ValueType.TEXT, null, null,
                numeric("amount", "1")),
        DECREASE_VARIABLE("decrease_variable", null, Category.VARIABLES, ValueType.TEXT, null, null,
                numeric("amount", "1")),
        TOGGLE_VARIABLE("toggle_variable", null, Category.VARIABLES, ValueType.TEXT, null, null),

        IMAGE_LOAD("love.graphics.newImage", null, Category.IMAGES, ValueType.TEXT, null, null,
                new Input("path", ValueType.TEXT, "image.png")),
        IMAGE_DRAW("love.graphics.draw", null, Category.IMAGES, ValueType.TEXT, null, null,
                numeric("X", "0"), numeric("Y", "0"), numeric("angle", "0"), numeric("scale", "1")),
        AUDIO_LOAD("love.audio.newSource", null, Category.AUDIO, ValueType.TEXT, null, null,
                new Input("path", ValueType.TEXT, "sound.ogg"),
                new Input("stream", ValueType.BOOLEAN, "false")),
        AUDIO_PLAY("play", null, Category.AUDIO, ValueType.TEXT, null, null),
        AUDIO_PAUSE("pause", null, Category.AUDIO, ValueType.TEXT, null, null),
        AUDIO_STOP("stop", null, Category.AUDIO, ValueType.TEXT, null, null),
        AUDIO_LOOP("setLooping", null, Category.AUDIO, ValueType.TEXT, null, null,
                new Input("loop", ValueType.BOOLEAN, "true")),
        AUDIO_VOLUME("setVolume", null, Category.AUDIO, ValueType.TEXT, null, null,
                numeric("volume", "1")),

        TABLE_CREATE("create_list", null, Category.TABLES, ValueType.TEXT, null, null),
        TABLE_APPEND_NUMBER("append_number", false, false, ValueType.NUMBER),
        TABLE_APPEND_TEXT("append_text", false, false, ValueType.TEXT),
        TABLE_APPEND_BOOLEAN("append_boolean", false, false, ValueType.BOOLEAN),
        TABLE_SET_NUMBER("set_item_number", true, false, ValueType.NUMBER),
        TABLE_SET_TEXT("set_item_text", true, false, ValueType.TEXT),
        TABLE_SET_BOOLEAN("set_item_boolean", true, false, ValueType.BOOLEAN),
        TABLE_GET_NUMBER("get_item_number", true, true, ValueType.NUMBER),
        TABLE_GET_TEXT("get_item_text", true, true, ValueType.TEXT),
        TABLE_GET_BOOLEAN("get_item_boolean", true, true, ValueType.BOOLEAN),
        TABLE_REMOVE("remove_item", null, Category.TABLES, ValueType.TEXT, null, null,
                numeric("index", "1")),
        TABLE_LENGTH("list_length", null, Category.TABLES, ValueType.TEXT, ValueType.NUMBER, null),

        PHYSICS_WORLD("create_world", null, Category.PHYSICS, null, null, null,
                numeric("gravityX", "0"), numeric("gravityY", "500")),
        PHYSICS_STEP("update_world", null, Category.PHYSICS, null, null, null),
        PHYSICS_BODY("create_body", null, Category.PHYSICS, ValueType.TEXT, null, null,
                numeric("X", "100"), numeric("Y", "100"), numeric("width", "32"),
                numeric("height", "32"), new Input("dynamic", ValueType.BOOLEAN, "true")),
        PHYSICS_VELOCITY("setLinearVelocity", null, Category.PHYSICS, ValueType.TEXT, null, null,
                numeric("velocityX", "0"), numeric("velocityY", "0")),
        PHYSICS_IMPULSE("applyLinearImpulse", null, Category.PHYSICS, ValueType.TEXT, null, null,
                numeric("impulseX", "0"), numeric("impulseY", "-100")),
        PHYSICS_X("getX", null, Category.PHYSICS, ValueType.TEXT, ValueType.NUMBER, null),
        PHYSICS_Y("getY", null, Category.PHYSICS, ValueType.TEXT, ValueType.NUMBER, null),
        PHYSICS_ANGLE("getAngle", null, Category.PHYSICS, ValueType.TEXT, ValueType.NUMBER, null),
        PHYSICS_TOUCHING("isTouching", null, Category.PHYSICS, ValueType.TEXT, ValueType.BOOLEAN, null,
                new Input("otherBody", ValueType.TEXT, "ground")),

        ANIMATION_CREATE("create_animation", null, Category.ANIMATIONS, ValueType.TEXT, null, null,
                new Input("sheet", ValueType.TEXT, "image"), numeric("frameWidth", "32"),
                numeric("frameHeight", "32"), numeric("frames", "4"), numeric("fps", "8")),
        // Internal variant: old count-based graphs retain their exact Lua.
        ANIMATION_CREATE_SEQUENCE("create_animation_sequence", null, Category.ANIMATIONS, ValueType.TEXT, null, null,
                new Input("sheet", ValueType.TEXT, "image"), numeric("frameWidth", "32"),
                numeric("frameHeight", "32"), new Input("frameSequence", ValueType.TEXT, "1,2,3,4"), numeric("fps", "8")),
        ANIMATION_STEP("update_animation", null, Category.ANIMATIONS, ValueType.TEXT, null, null),
        ANIMATION_DRAW("draw_animation", null, Category.ANIMATIONS, ValueType.TEXT, null, null,
                numeric("X", "0"), numeric("Y", "0"), numeric("angle", "0"), numeric("scale", "1")),

        // ---- v1.10: values that only exist inside their own callback (scoped)
        KEY_VALUE("key", new Kind[]{KEY_PRESSED, KEY_RELEASED}, "key", ValueType.TEXT),
        MOUSE_X("mouse x", new Kind[]{MOUSE_PRESSED, MOUSE_RELEASED}, "x", ValueType.NUMBER),
        MOUSE_Y("mouse y", new Kind[]{MOUSE_PRESSED, MOUSE_RELEASED}, "y", ValueType.NUMBER),
        MOUSE_BUTTON("mouse button", new Kind[]{MOUSE_PRESSED, MOUSE_RELEASED}, "button", ValueType.NUMBER),
        TOUCH_X("touch x", new Kind[]{TOUCH_PRESSED, TOUCH_MOVED, TOUCH_RELEASED}, "x", ValueType.NUMBER),
        TOUCH_Y("touch y", new Kind[]{TOUCH_PRESSED, TOUCH_MOVED, TOUCH_RELEASED}, "y", ValueType.NUMBER),
        FOCUS_VALUE("focus", new Kind[]{FOCUS}, "focus", ValueType.BOOLEAN),
        RESIZE_WIDTH("resize width", new Kind[]{RESIZE}, "w", ValueType.NUMBER),
        RESIZE_HEIGHT("resize height", new Kind[]{RESIZE}, "h", ValueType.NUMBER),
        // The counter of the nearest enclosing "for" body.
        LOOP_INDEX("index", (Kind[]) null, "_cl_i", ValueType.NUMBER),

        // ---- v1.10: text
        JOIN("join", null, Category.TEXT, null, ValueType.TEXT, "..",
                new Input("A", ValueType.ANY, ""), new Input("B", ValueType.ANY, "")),
        NUMBER_TO_TEXT("to text", null, Category.TEXT, null, ValueType.TEXT, null, "tostring",
                new Input("number", ValueType.NUMBER, "0")),
        TEXT_TO_NUMBER("to number", null, Category.TEXT, null, ValueType.NUMBER, null, "tonumber",
                new Input("text", ValueType.TEXT, "0")),
        TEXT_LENGTH("length", null, Category.TEXT, null, ValueType.NUMBER, "#",
                new Input("text", ValueType.ANY, "")),

        // ---- v1.10: math functions and randomness
        RANDOM("random", null, Category.MATH, null, ValueType.NUMBER, null, "love.math.random",
                numeric("minimum", "1"), numeric("maximum", "10")),
        FLOOR("floor", null, Category.MATH, null, ValueType.NUMBER, null, "math.floor", numeric("value", "0")),
        CEIL("ceil", null, Category.MATH, null, ValueType.NUMBER, null, "math.ceil", numeric("value", "0")),
        ABS("absolute", null, Category.MATH, null, ValueType.NUMBER, null, "math.abs", numeric("value", "0")),
        SQRT("square root", null, Category.MATH, null, ValueType.NUMBER, null, "math.sqrt", numeric("value", "1")),
        MINIMUM("minimum", null, Category.MATH, null, ValueType.NUMBER, null, "math.min",
                numeric("A", "0"), numeric("B", "0")),
        MAXIMUM("maximum", null, Category.MATH, null, ValueType.NUMBER, null, "math.max",
                numeric("A", "0"), numeric("B", "0")),
        TIME("time", null, Category.MATH, null, ValueType.NUMBER, null, "love.timer.getTime"),

        // ---- v1.10: live device input (usable anywhere)
        KEY_DOWN("key down", null, Category.INPUT, null, ValueType.BOOLEAN, null, "love.keyboard.isDown",
                new Input("key", ValueType.TEXT, "left")),
        MOUSE_X_NOW("love.mouse.getX", null, Category.INPUT, null, ValueType.NUMBER, null, "love.mouse.getX"),
        MOUSE_Y_NOW("love.mouse.getY", null, Category.INPUT, null, ValueType.NUMBER, null, "love.mouse.getY"),
        MOUSE_DOWN("mouse down", null, Category.INPUT, null, ValueType.BOOLEAN, null, "love.mouse.isDown",
                numeric("button", "1")),
        VIBRATE("love.system.vibrate", null, Category.INPUT, null, null, null, numeric("seconds", "0.3")),
        WINDOW_TITLE("love.window.setTitle", null, Category.INPUT, null, null, null,
                new Input("title", ValueType.TEXT, "My game")),

        // ---- v1.10: call a Lua function that returns a value
        CALL_NUMBER("call_number", ValueType.TEXT, true, ValueType.NUMBER),
        CALL_NUMBER_WITH("call_number_with", ValueType.TEXT, true, ValueType.NUMBER,
                new Input("argument", ValueType.ANY, "")),
        CALL_TEXT("call_text", ValueType.TEXT, true, ValueType.TEXT),
        CALL_TEXT_WITH("call_text_with", ValueType.TEXT, true, ValueType.TEXT,
                new Input("argument", ValueType.ANY, "")),
        CALL_BOOLEAN("call_boolean", ValueType.TEXT, true, ValueType.BOOLEAN),
        CALL_BOOLEAN_WITH("call_boolean_with", ValueType.TEXT, true, ValueType.BOOLEAN,
                new Input("argument", ValueType.ANY, "")),
        CALL_NUMBER_WITH2("call_number_with2", ValueType.TEXT, true, ValueType.NUMBER,
                new Input("argument1", ValueType.ANY, ""), new Input("argument2", ValueType.ANY, "")),
        CALL_TEXT_WITH2("call_text_with2", ValueType.TEXT, true, ValueType.TEXT,
                new Input("argument1", ValueType.ANY, ""), new Input("argument2", ValueType.ANY, "")),
        CALL_BOOLEAN_WITH2("call_boolean_with2", ValueType.TEXT, true, ValueType.BOOLEAN,
                new Input("argument1", ValueType.ANY, ""), new Input("argument2", ValueType.ANY, "")),

        // ---- v1.10: calls with several arguments, wrapped text, font size
        CALL_FUNCTION_ARG2("call_function_2", null, Category.EXTERNAL, ValueType.TEXT, null, null,
                new Input("argument1", ValueType.ANY, ""), new Input("argument2", ValueType.ANY, "")),
        CALL_FUNCTION_ARG3("call_function_3", null, Category.EXTERNAL, ValueType.TEXT, null, null,
                new Input("argument1", ValueType.ANY, ""), new Input("argument2", ValueType.ANY, ""),
                new Input("argument3", ValueType.ANY, "")),
        PRINTF("love.graphics.printf", null, Category.GRAPHICS, null, null, null,
                new Input("value", ValueType.ANY, "Hello"), numeric("X", "20"), numeric("Y", "20"),
                numeric("width", "300")),
        SET_NEW_FONT("love.graphics.setNewFont", null, Category.GRAPHICS, null, null, null,
                numeric("size", "24")),
        SET_LINE_WIDTH("love.graphics.setLineWidth", null, Category.GRAPHICS, null, null, null,
                numeric("width", "2")),
        // ---- functions and raw Lua (v1.11.0, LuaNodeEditor-style) -----------------
        // A diagram with one or more "function" events becomes a Lua module:
        // every function node is exported as M.name() and the file ends with
        // "return _cl_module", so ordinary Lua can use it with require().
        FUNCTION("function", "", Category.FUNCTIONS, ValueType.TEXT, null, null),
        WHILE("while", null, Category.FLOW, null, null, null,
                new Input("condition", ValueType.BOOLEAN, "false")),
        RETURN("return", null, Category.FUNCTIONS, null, null, null),
        RETURN_NUMBER("return number", null, Category.FUNCTIONS, null, null, null,
                new Input("value", ValueType.NUMBER, "0")),
        RETURN_TEXT("return text", null, Category.FUNCTIONS, null, null, null,
                new Input("value", ValueType.TEXT, "")),
        RETURN_BOOLEAN("return boolean", null, Category.FUNCTIONS, null, null, null,
                new Input("value", ValueType.BOOLEAN, "false")),
        EXPRESSION_NUMBER("Lua expression", null, Category.FUNCTIONS, ValueType.TEXT, ValueType.NUMBER, null),
        EXPRESSION_TEXT("Lua text expression", null, Category.FUNCTIONS, ValueType.TEXT, ValueType.TEXT, null);
        final String title;
        final boolean input;
        final String callbackParameters;
        final Category category;
        final ValueType parameterType, dataOutputType;
        final String operator;
        private final Input[] inputs;
        /** Lua function a value node evaluates to (its inputs are the arguments). */
        String luaFunction;
        /** Callbacks whose parameters a scoped value stands for, and the Lua name it emits. */
        private Kind[] scopeEvents;
        private String scopedValue;
        /** True for the external calls that produce a value. */
        boolean callResult;

        /** A callback parameter such as {@code key} or {@code x}, valid only inside its callbacks. */
        Kind(String title, Kind[] scopeEvents, String scopedValue, ValueType type) {
            this(title, null, Category.VALUES, null, type, null);
            this.scopeEvents = scopeEvents;
            this.scopedValue = scopedValue;
        }
        /** Function-style value: {@code luaFunction(inputs...)}. */
        Kind(String title, ValueType ignored, Category category, ValueType parameterType,
                ValueType dataOutputType, String operator, String luaFunction, Input... inputs) {
            this(title, null, category, parameterType, dataOutputType, operator, inputs);
            this.luaFunction = luaFunction;
        }
        /** External call returning a value (the name is the module:function reference). */
        Kind(String title, ValueType parameterType, boolean call, ValueType dataOutputType, Input... inputs) {
            this(title, null, Category.EXTERNAL, parameterType, dataOutputType, null, inputs);
            this.callResult = call;
        }

        Kind(String title, String callbackParameters) {
            this(title, callbackParameters, Category.EVENTS, null, null, null);
        }
        Kind(String title, ValueType type) {
            this(title, null, Category.VALUES, type, type, null);
        }
        Kind(String title, ValueType variableType, boolean write) {
            this(title, null, Category.VARIABLES, ValueType.TEXT,
                    write ? null : variableType, null,
                    write ? new Input[]{new Input("value", variableType, defaultValue(variableType))}
                            : new Input[0]);
        }
        Kind(String title, ValueType type, boolean write, Category category) {
            this(title, null, category, ValueType.TEXT, write ? null : type, null,
                    write ? new Input[]{new Input("value", type, defaultValue(type))} : new Input[0]);
        }
        Kind(String title, String operator, String rightDefault) {
            this(title, null, Category.MATH, null, ValueType.NUMBER, operator,
                    new Input("A", ValueType.NUMBER, "0"),
                    new Input("B", ValueType.NUMBER, rightDefault));
        }
        Kind(String title, Category category, String operator, ValueType operand) {
            this(title, null, category, null, ValueType.BOOLEAN, operator,
                    new Input("A", operand, defaultValue(operand)),
                    new Input("B", operand, defaultValue(operand)));
        }
        Kind(String title, boolean indexed, boolean read, ValueType type) {
            this(title, null, Category.TABLES, ValueType.TEXT, read ? type : null, null,
                    read ? new Input[]{numeric("index", "1")}
                    : indexed ? new Input[]{numeric("index", "1"), new Input("value", type, defaultValue(type))}
                    : new Input[]{new Input("value", type, defaultValue(type))});
        }

        Kind(String title, String callbackParameters, Category category,
                ValueType parameterType, ValueType dataOutputType, String operator, Input... inputs) {
            this.title = title;
            this.callbackParameters = callbackParameters;
            this.input = callbackParameters == null && dataOutputType == null;
            this.category = category;
            this.parameterType = parameterType;
            this.dataOutputType = dataOutputType;
            this.operator = operator;
            this.inputs = inputs;
            this.luaFunction = null;
            this.scopeEvents = null;
            this.scopedValue = null;
            this.callResult = false;
        }
        int inputCount() { return inputs.length; }
        boolean isScopedValue() { return scopedValue != null; }
        boolean isLoopIndex() { return this == LOOP_INDEX; }
        boolean isExpression() { return this == EXPRESSION_NUMBER || this == EXPRESSION_TEXT; }
        boolean isReturn() { return category == Category.FUNCTIONS && this != FUNCTION; }
        boolean isTextFunction() { return category == Category.TEXT; }
        Input inputAt(int index) { return inputs[index]; }

        /** Presentation families only: existing serialized Kind names and Lua semantics remain stable. */
        Kind catalogKind() {
            switch (this) {
                case TABLE_APPEND_NUMBER: case TABLE_APPEND_TEXT: case TABLE_APPEND_BOOLEAN:
                    return TABLE_APPEND_NUMBER;
                case TABLE_SET_NUMBER: case TABLE_SET_TEXT: case TABLE_SET_BOOLEAN:
                    return TABLE_SET_NUMBER;
                case TABLE_GET_NUMBER: case TABLE_GET_TEXT: case TABLE_GET_BOOLEAN:
                    return TABLE_GET_NUMBER;
                case ANIMATION_CREATE_SEQUENCE: return ANIMATION_CREATE;
                default: break;
            }
            if (isAudioControl()) return AUDIO_PLAY;
            if (isVariableChange()) return INCREASE_VARIABLE;
            if (isVariable()) return input ? SET_NUMBER : GET_NUMBER;
            if (category == Category.MATH && operator != null) return ADD;
            if (category == Category.COMPARISON) return EQUAL;
            return this;
        }

        boolean isEquality() {
            return category == Category.COMPARISON && ("==".equals(operator) || "~=".equals(operator));
        }

        Kind equalityVariant(ValueType type) {
            if (!isEquality()) return this;
            boolean equal = "==".equals(operator);
            if (type == ValueType.NUMBER) return equal ? EQUAL_NUMBER : NOT_EQUAL_NUMBER;
            if (type == ValueType.BOOLEAN) return equal ? EQUAL_BOOLEAN : NOT_EQUAL_BOOLEAN;
            return equal ? EQUAL : NOT_EQUAL;
        }

        boolean isConfigurableVariant() {
            return isVariable() || (category == Category.MATH && operator != null) || category == Category.COMPARISON
                    || isAudioControl() || isTypedTableOperation();
        }

        boolean isVariable() { return category == Category.VARIABLES; }
        boolean isVariableChange() {
            return this == INCREASE_VARIABLE || this == DECREASE_VARIABLE || this == TOGGLE_VARIABLE;
        }
        boolean isPhysics() { return category == Category.PHYSICS; }
        boolean isAnimation() { return category == Category.ANIMATIONS; }
        boolean isAnimationCreator() { return this == ANIMATION_CREATE || this == ANIMATION_CREATE_SEQUENCE; }
        boolean isNamedPhysics() { return isPhysics() && parameterType != null; }
        boolean isCalculatedRead() { return isTableRead() || this == PHYSICS_TOUCHING; }
        boolean isTable() { return category == Category.TABLES; }
        boolean isTableRead() { return isTable() && isValue() && this != TABLE_LENGTH; }
        boolean isTypedTableOperation() {
            Kind family = catalogKind();
            return family == TABLE_GET_NUMBER || family == TABLE_SET_NUMBER || family == TABLE_APPEND_NUMBER;
        }
        boolean isMedia() { return category == Category.IMAGES || category == Category.AUDIO; }
        boolean isMediaLoad() { return this == IMAGE_LOAD || this == AUDIO_LOAD; }
        boolean isAudioControl() { return this == AUDIO_PLAY || this == AUDIO_PAUSE || this == AUDIO_STOP; }
        boolean isExternal() { return category == Category.EXTERNAL; }
        boolean isColor() { return this == GRAPHICS_COLOR || this == GRAPHICS_BACKGROUND; }
        boolean hasMathPreview() { return operator != null && inputCount() == 2
                && inputAt(0).type == ValueType.NUMBER && inputAt(1).type == ValueType.NUMBER
                && dataOutputType == ValueType.NUMBER; }
        boolean hasBooleanPreview() { return category == Category.COMPARISON || category == Category.LOGIC; }
        boolean hasShapePreview() {
            return this == GRAPHICS_RECTANGLE || this == GRAPHICS_CIRCLE
                    || this == GRAPHICS_LINE || this == GRAPHICS_PRINT || this == PHYSICS_BODY;
        }
        boolean hasNamedParameter() { return isVariable() || isExternal() || isMedia() || isTable()
                || isNamedPhysics() || isAnimation(); }
        ValueType variableType() {
            if (this == SET_TABLE) return ValueType.TABLE;
            if (this == TOGGLE_VARIABLE) return ValueType.BOOLEAN;
            if (isTypedTableOperation()) return isValue() ? dataOutputType : inputAt(inputCount() - 1).type;
            return input ? inputAt(0).type : dataOutputType;
        }
        boolean isEvent() { return callbackParameters != null; }
        boolean isValue() { return !isEvent() && dataOutputType != null; }
        // UPDATE has an execution output at 0 and its one data output at 1.
        int dataOutputPort() { return this == UPDATE ? 1 : isValue() ? 0 : -1; }
        boolean isDataOutput(int port) { return port >= 0 && port == dataOutputPort(); }
        int outputCount() { return executionOutputCount() + (dataOutputType == null ? 0 : 1); }
        boolean hasExecutionOutput() { return isEvent() || input; }
        boolean isFlow() { return category == Category.FLOW; }

        int executionOutputCount() {
            return this == IF_ELSE ? 3 : isFlow() ? 2 : hasExecutionOutput() ? 1 : 0;
        }
    }
    static final int MAX_PROPERTIES = 64;
    record Property(String name, ValueType type, String value) {}

    static boolean validProperties(List<Property> properties) {
        if (properties == null || properties.size() > MAX_PROPERTIES) return false;
        if (properties.isEmpty()) return true;
        java.util.HashSet<String> names = new java.util.HashSet<>();
        for (Property field : properties) {
            if (field == null || field.name == null || !VARIABLE_NAME.matcher(field.name).matches()
                    || !names.add(field.name)
                    || (field.type != ValueType.NUMBER && field.type != ValueType.TEXT && field.type != ValueType.BOOLEAN)
                    || field.value == null || !field.value.equals(validatedText(field.type, field.value))) return false;
        }
        return true;
    }

    static final int MAX_NODES = 400;
    static final int MAX_SOURCE_BYTES = 512 * 1024;
    static final class Node {
        Kind kind;
        float x, y;
        Node next;
        private Node branch, otherwise;

        Node executionTarget(int port) {
            if (port < 0 || port >= kind.executionOutputCount()) throw new IndexOutOfBoundsException();
            return port == 0 ? next : port == 1 ? branch : otherwise;
        }
        private void setExecutionTarget(int port, Node target) {
            if (port == 0) next = target;
            else if (port == 1) branch = target;
            else otherwise = target;
        }

        private Node[] sources;
        private List<Property> properties = Collections.emptyList();
        List<Property> properties() { return properties; }
        boolean usesProperties() {
            return kind == Kind.SET_TABLE || (kind.isVariable() && text.indexOf('.') >= 0);
        }
        private String[] fallbacks;
        private String text;
        Node dataSource() { return sources.length == 0 ? null : sources[0]; }
        Node dataSource(int port) { return sources[port]; }
        String text() { return text; }
        String inputText(int port) { return kind == Kind.PRINT ? text : fallbacks[port]; }

        /** Pure editor preview: only fixed numeric inputs are evaluated, never Lua. */
        Integer previewColor() { return previewColor(fallbacks); }

        Integer previewColor(String[] values) {
            if (!kind.isColor() || values == null || values.length != 4) return null;
            int rgba = 0;
            for (int i = 0; i < 4; i++) {
                Node source = sources[i];
                if (source != null && source.kind != Kind.NUMBER) return null;
                String literal = source == null ? values[i] : source.text;
                if (literal == null || !validNumber(literal)) return null;
                double value = Double.parseDouble(literal);
                int channel = (int) Math.round(Math.max(0, Math.min(1, value)) * 255);
                rgba = (rgba << 8) | channel;
            }
            return (rgba >>> 8) | (rgba << 24);
        }
        /** Isolated arithmetic preview; never evaluate variables, other nodes or Lua. */
        String previewMath(String[] draft) {
            if (!kind.hasMathPreview() || draft == null || draft.length != 2) return null;
            double[] values = new double[2];
            for (int i = 0; i < values.length; i++) {
                Node source = sources[i];
                if (source != null && source.kind != Kind.NUMBER) return null;
                String literal = validatedParameter(kind, i, source == null ? draft[i] : source.text);
                if (literal == null) return null;
                values[i] = Double.parseDouble(literal);
            }
            double a = values[0], b = values[1], result;
            switch (kind.operator) {
                case "+": result = a + b; break;
                case "-": result = a - b; break;
                case "*": result = a * b; break;
                case "/":
                    if (b == 0) return null;
                    result = a / b;
                    break;
                case "%":
                    if (b == 0) return null;
                    // Lua modulo follows the divisor's sign, unlike Java remainder.
                    result = a % b;
                    if (result != 0 && (result < 0) != (b < 0)) result += b;
                    break;
                case "^": result = Math.pow(a, b); break;
                default: return null;
            }
            if (Double.isNaN(result) || Double.isInfinite(result)) return null;
            if (result == 0) return "0";
            java.math.BigDecimal display = java.math.BigDecimal.valueOf(result).stripTrailingZeros();
            double magnitude = Math.abs(result);
            return magnitude >= 0.000001 && magnitude < 1e12
                    ? display.toPlainString() : display.toString();
        }

        /** Literal-only preview. Unconnected ANY ports are text, just like Print. */
        String previewBoolean(String[] draft) {
            if (!kind.hasBooleanPreview() || draft == null || draft.length != kind.inputCount()) return null;
            String[] values = new String[draft.length];
            ValueType[] types = new ValueType[draft.length];
            for (int i = 0; i < draft.length; i++) {
                Node source = sources[i];
                if (source != null && source.kind != Kind.NUMBER && source.kind != Kind.TEXT
                        && source.kind != Kind.BOOLEAN) return null;
                types[i] = source == null ? kind.inputAt(i).type : source.kind.dataOutputType;
                if (types[i] == ValueType.ANY) types[i] = ValueType.TEXT;
                values[i] = validatedText(types[i], source == null ? draft[i] : source.text);
                if (values[i] == null) return null;
            }
            boolean result;
            if (kind == Kind.NOT) result = !Boolean.parseBoolean(values[0]);
            else if (kind == Kind.AND) result = Boolean.parseBoolean(values[0]) && Boolean.parseBoolean(values[1]);
            else if (kind == Kind.OR) result = Boolean.parseBoolean(values[0]) || Boolean.parseBoolean(values[1]);
            else if (kind.isEquality()) {
                boolean equal = types[0] == types[1] && (types[0] == ValueType.NUMBER
                        ? Double.parseDouble(values[0]) == Double.parseDouble(values[1])
                        : values[0].equals(values[1]));
                result = "==".equals(kind.operator) ? equal : !equal;
            } else {
                double a = Double.parseDouble(values[0]), b = Double.parseDouble(values[1]);
                switch (kind) {
                    case GREATER: result = a > b; break;
                    case LESS: result = a < b; break;
                    case GREATER_EQUAL: result = a >= b; break;
                    case LESS_EQUAL: result = a <= b; break;
                    default: return null;
                }
            }
            return Boolean.toString(result);
        }

        /** Isolated graphic preview: resolve only literal sources, never evaluate a graph or Lua. */
        String[] previewGraphics(String[] draft) {
            if (!kind.hasShapePreview() || draft == null || draft.length != kind.inputCount()) return null;
            String[] result = new String[draft.length];
            for (int i = 0; i < draft.length; i++) {
                Node source = sources[i];
                if (source == null) {
                    result[i] = validatedParameter(kind, i, draft[i]);
                } else if (source.kind == Kind.NUMBER || source.kind == Kind.TEXT || source.kind == Kind.BOOLEAN) {
                    result[i] = validatedParameter(kind, i, source.text);
                } else return null;
                if (result[i] == null) return null;
            }
            if (kind == Kind.GRAPHICS_CIRCLE && Double.parseDouble(result[2]) < 0) return null;
            return result;
        }

        Node(Kind kind, float x, float y) {
            this.kind = kind; this.x = x; this.y = y;
            sources = new Node[kind.inputCount()];
            fallbacks = new String[kind.inputCount()];
            for (int i = 0; i < fallbacks.length; i++) fallbacks[i] = kind.inputAt(i).fallback;
            text = kind.isNamedPhysics() ? "body" : kind.isAnimation() ? "animation"
                    : kind.isTable() ? "items" : kind.isMedia() ? kind.category == Category.IMAGES ? "image" : "sound"
                    : kind.hasNamedParameter() ? kind == Kind.REQUIRE_MODULE ? "module"
                    : kind == Kind.CALL_FUNCTION || kind == Kind.CALL_FUNCTION_ARG
                        || kind == Kind.CALL_FUNCTION_ARG2 || kind == Kind.CALL_FUNCTION_ARG3 ? "print"
                    : kind == Kind.CALL_NUMBER || kind == Kind.CALL_NUMBER_WITH ? "os.clock"
                    : kind == Kind.CALL_TEXT || kind == Kind.CALL_TEXT_WITH ? "os.date"
                    : kind.callResult ? "love.window.hasFocus"
                    : "value" : defaultValue(kind.parameterType);
        }
    }
    /** Configurable illustrative viewport, independent of the running game.
     * Normalize by its width before adding dimensions to avoid overflowing finite inputs. */
    static final class GraphicViewport {
        static final int WIDTH = 800, HEIGHT = 600;
        static final int MAX_DIMENSION = 32768;
        final double viewHeight;
        private final double maxComplexCoordinate;
        enum Visibility { INSIDE, PARTIAL, OUTSIDE, UNAVAILABLE }

        final Kind kind;
        final double x, y, endX, endY, radius, minX, minY, maxX, maxY;

        static boolean validDimension(int value) { return value > 0 && value <= MAX_DIMENSION; }

        GraphicViewport(Kind kind, String[] values) {
            this(kind, values, WIDTH, HEIGHT);
        }

        GraphicViewport(Kind kind, String[] values, int width, int height) {
            if (!validDimension(width) || !validDimension(height))
                throw new IllegalArgumentException("Invalid preview reference");
            this.kind = kind;
            viewHeight = (double) height / width;
            maxComplexCoordinate = 1_000_000.0 / width;
            int start = kind == Kind.GRAPHICS_PRINT ? 1 : 0;
            x = Double.parseDouble(values[start]) / width;
            y = Double.parseDouble(values[start + 1]) / width;
            radius = kind == Kind.GRAPHICS_CIRCLE ? Double.parseDouble(values[2]) / width : 0;
            endX = kind == Kind.GRAPHICS_RECTANGLE ? x + Double.parseDouble(values[2]) / width
                    : kind == Kind.GRAPHICS_LINE ? Double.parseDouble(values[2]) / width : x;
            endY = kind == Kind.GRAPHICS_RECTANGLE ? y + Double.parseDouble(values[3]) / width
                    : kind == Kind.GRAPHICS_LINE ? Double.parseDouble(values[3]) / width : y;
            if (kind == Kind.PHYSICS_BODY) {
                // Box2D places a rectangular body by its center, not its top-left.
                double halfW = Double.parseDouble(values[2]) / width / 2;
                double halfH = Double.parseDouble(values[3]) / width / 2;
                minX = x - halfW;
                minY = y - halfH;
                maxX = x + halfW;
                maxY = y + halfH;
            } else {
                minX = Math.min(x - radius, endX);
                minY = Math.min(y - radius, endY);
                maxX = Math.max(x + radius, endX);
                maxY = Math.max(y + radius, endY);
            }
        }

        private boolean inside(double x, double y) {
            return x >= 0 && x < 1 && y >= 0 && y < viewHeight;
        }

        private static double clamp(double value, double limit) {
            return Math.max(0, Math.min(limit, value));
        }

        Visibility visibility() {
            // The runtime font and text dimensions are unknown; classify only the anchor.
            if (kind == Kind.GRAPHICS_PRINT)
                return inside(x, y) ? Visibility.INSIDE : Visibility.OUTSIDE;
            if (maxX < 0 || maxY < 0 || minX >= 1 || minY >= viewHeight)
                return Visibility.OUTSIDE;
            if (minX >= 0 && minY >= 0 && maxX <= 1 && maxY <= viewHeight)
                return Visibility.INSIDE;
            if (kind == Kind.GRAPHICS_RECTANGLE || kind == Kind.PHYSICS_BODY) return Visibility.PARTIAL;
            if (Math.max(Math.max(Math.abs(minX), Math.abs(maxX)),
                    Math.max(Math.abs(minY), Math.abs(maxY))) > maxComplexCoordinate)
                return Visibility.UNAVAILABLE;
            if (kind == Kind.GRAPHICS_CIRCLE) {
                double distance = Math.hypot(x - clamp(x, 1), y - clamp(y, viewHeight));
                return distance <= radius ? Visibility.PARTIAL : Visibility.OUTSIDE;
            }
            // Intersect the segment's parameter interval with each viewport axis.
            double low = 0, high = 1;
            double dx = endX - x, dy = endY - y;
            if (dx != 0) {
                double a = -x / dx, b = (1 - x) / dx;
                low = Math.max(low, Math.min(a, b));
                high = Math.min(high, Math.max(a, b));
            }
            if (dy != 0) {
                double a = -y / dy, b = (viewHeight - y) / dy;
                low = Math.max(low, Math.min(a, b));
                high = Math.min(high, Math.max(a, b));
            }
            return low <= high ? Visibility.PARTIAL : Visibility.OUTSIDE;
        }
    }

    private static String defaultValue(ValueType type) {
        return type == ValueType.NUMBER ? "0" : type == ValueType.BOOLEAN ? "false" : "";
    }

    private final ArrayList<Node> nodes = new ArrayList<>();
    private final List<Node> readOnly = Collections.unmodifiableList(nodes);
    List<Node> nodes() { return readOnly; }
    static final int MAX_ANNOTATIONS = 100;
    static final class Annotation {
        float x, y, width, height;
        String text;
        private Annotation(float x, float y, float width, float height, String text) {
            this.x = x; this.y = y; this.width = width; this.height = height;
            this.text = text;
        }
    }
    private final ArrayList<Annotation> annotations = new ArrayList<>();
    private final List<Annotation> readOnlyAnnotations = Collections.unmodifiableList(annotations);
    List<Annotation> annotations() { return readOnlyAnnotations; }

    static boolean validAnnotationSize(float size) {
        return size >= 100f && size <= 10000f;
    }

    static boolean validAnnotationParameters(float x, float y, float width, float height, String text) {
        return validPosition(x) && validPosition(y) && validAnnotationSize(width)
                && validAnnotationSize(height) && validatedText(ValueType.TEXT, text) != null
                && !text.trim().isEmpty();
    }

    Annotation addAnnotation(float x, float y, float width, float height, String text) {
        if (annotations.size() >= MAX_ANNOTATIONS
                || !validAnnotationParameters(x, y, width, height, text)) return null;
        Annotation result = new Annotation(x, y, width, height, text);
        annotations.add(result);
        dirty = true;
        return result;
    }

    boolean updateAnnotation(Annotation annotation, float width, float height, String text) {
        if (!annotations.contains(annotation) || !validAnnotationSize(width) || !validAnnotationSize(height)
                || validatedText(ValueType.TEXT, text) == null || text.trim().isEmpty()) return false;
        if (annotation.width != width || annotation.height != height || !annotation.text.equals(text)) {
            annotation.width = width;
            annotation.height = height;
            annotation.text = text;
            dirty = true;
        }
        return true;
    }

    void removeAnnotation(Annotation annotation) {
        if (annotations.remove(annotation)) dirty = true;
    }

    /** Membership is spatial, using the node's upper-left corner below the group header. */
    List<Node> members(Annotation annotation) {
        List<Node> result = new ArrayList<>();
        if (!annotations.contains(annotation)) return result;
        for (Node node : nodes)
            if (node.x >= annotation.x && node.x < annotation.x + annotation.width
                    && node.y >= annotation.y + 30f && node.y < annotation.y + annotation.height)
                result.add(node);
        return result;
    }

    boolean moveAnnotation(Annotation annotation, float x, float y, List<Node> members) {
        if (!annotations.contains(annotation) || !validPosition(x) || !validPosition(y)) return false;
        float dx = x - annotation.x, dy = y - annotation.y;
        if (dx == 0 && dy == 0) return true;
        for (Node node : members)
            if (!nodes.contains(node) || !validPosition(node.x + dx) || !validPosition(node.y + dy))
                return false;
        for (Node node : members) move(node, node.x + dx, node.y + dy);
        annotation.x = x;
        annotation.y = y;
        dirty = true;
        return true;
    }

    /** Layer ungrouped nodes left-to-right by dependency. Hand-arranged groups stay put. */
    boolean arrange(float nodeWidth, java.util.function.ToDoubleFunction<Node> height) {
        int size = nodes.size();
        int[] ranks = new int[size];
        for (int pass = 0; pass < size; pass++) {
            boolean changed = false;
            for (int i = 0; i < size; i++) {
                Node node = nodes.get(i);
                for (Node source : node.sources) if (source != null) {
                    int rank = ranks[nodes.indexOf(source)] + 1;
                    if (ranks[i] < rank) { ranks[i] = rank; changed = true; }
                }
                for (int port = 0; port < node.kind.executionOutputCount(); port++) {
                    Node target = node.executionTarget(port);
                    if (target == null) continue;
                    int j = nodes.indexOf(target);
                    if (ranks[j] <= ranks[i]) { ranks[j] = ranks[i] + 1; changed = true; }
                }
            }
            if (!changed) break;
        }
        java.util.HashSet<Node> grouped = new java.util.HashSet<>();
        float startX = 40f;
        for (Annotation annotation : annotations) {
            grouped.addAll(members(annotation));
            startX = Math.max(startX, annotation.x + annotation.width + 48f);
        }
        float[] nextY = new float[Math.max(1, size)];
        float[] proposedX = new float[size], proposedY = new float[size];
        java.util.Arrays.fill(nextY, 90f);
        for (int i = 0; i < size; i++) {
            Node node = nodes.get(i);
            if (grouped.contains(node)) continue;
            int rank = Math.min(size - 1, ranks[i]);
            float x = startX + rank * (nodeWidth + 70f);
            float y = nextY[rank];
            if (!validPosition(x) || !validPosition(y)) return false;
            proposedX[i] = x;
            proposedY[i] = y;
            nextY[rank] += (float) height.applyAsDouble(node) + 35f;
        }
        for (int i = 0; i < size; i++) {
            Node node = nodes.get(i);
            if (!grouped.contains(node)) move(node, proposedX[i], proposedY[i]);
        }
        return true;
    }

    /** Find a free vertical slot without accepting a position that still overlaps a card. */
    float freeNodeY(float x, float y, float width, float newHeight,
                    java.util.function.ToDoubleFunction<Node> height) {
        if (!validPosition(x) || !validPosition(y)) return Float.NaN;
        // Every collision advances beyond at least one existing node.
        for (int pass = 0; pass <= nodes.size(); pass++) {
            float next = y;
            for (Node node : nodes) {
                float bottom = node.y + (float) height.applyAsDouble(node);
                if (x < node.x + width && x + width > node.x
                        && y < bottom && y + newHeight > node.y)
                    next = Math.max(next, bottom + 24f);
            }
            if (next == y) return y;
            if (!validPosition(next)) return Float.NaN;
            y = next;
        }
        return Float.NaN;
    }

    private boolean dirty;
    // CLNODE1–5 retain their original generated Lua until a programming edit.
    private boolean legacyEvaluation;
    boolean isDirty() { return dirty; }
    void markSaved() { dirty = false; }
    void retainLegacyEvaluation() { legacyEvaluation = true; }

    private void codeChanged() {
        legacyEvaluation = false;
        dirty = true;
    }

    boolean usesLazyExpressions() {
        if (legacyEvaluation) return false;
        for (Node node : nodes) {
            if (node.kind != Kind.AND && node.kind != Kind.OR) continue;
            Node right = node.dataSource(1);
            if (right != null && (right.kind.operator != null || right.kind.isCalculatedRead())) return true;
        }
        return false;
    }
    /** The persisted association is independent of in-memory diagram edits. */
    static final class SourceBinding {
        final String source, metadata;
        SourceBinding(String source, String metadata) {
            this.source = source;
            this.metadata = metadata;
        }

        boolean matchesSource(String current) {
            return source != null && source.equals(current);
        }

        boolean matchesMetadata(String current) {
            return java.util.Objects.equals(metadata, current);
        }
    }

    private static boolean validPosition(float value) {
        return !Float.isNaN(value) && !Float.isInfinite(value) && Math.abs(value) <= 1000000f;
    }

    boolean move(Node node, float x, float y) {
        if (!nodes.contains(node) || !validPosition(x) || !validPosition(y)) return false;
        if (node.x != x || node.y != y) {
            node.x = x;
            node.y = y;
            dirty = true;
        }
        return true;
    }

    Node add(Kind kind, float x, float y) {
        if (kind == null || nodes.size() >= MAX_NODES || !validPosition(x) || !validPosition(y)) return null;
        if (kind.isEvent() && kind != Kind.FUNCTION) for (Node n : nodes) if (n.kind == kind) return null;
        Node node = new Node(kind, x, y);
        nodes.add(node);
        codeChanged();
        return node;
    }

    /** Duplicate only parameters, not data links, execution edges or unique events. */
    Node duplicate(Node original, float x, float y) {
        if (!nodes.contains(original) || original.kind.isEvent()) return null;
        Node copy = add(original.kind, x, y);
        if (copy == null) return null;
        copy.text = original.text;
        copy.properties = original.properties;
        System.arraycopy(original.fallbacks, 0, copy.fallbacks, 0, original.fallbacks.length);
        return copy;
    }

    /**
     * A tiny, runnable first diagram for a brand-new visual script, in the
     * spirit of the sample files other node editors ship: two event chains
     * (love.draw -> rectangle -> text, love.load -> print) so the canvas is
     * never a blank void and RUN shows something on the very first try.
     */
    static NodeGraph starter() {
        NodeGraph graph = new NodeGraph();
        Node draw = graph.add(Kind.DRAW, 40f, 40f);
        Node rectangle = graph.add(Kind.GRAPHICS_RECTANGLE, 236f, 40f);
        Node message = graph.add(Kind.GRAPHICS_PRINT, 432f, 40f);
        Node load = graph.add(Kind.LOAD, 40f, 220f);
        Node hello = graph.add(Kind.PRINT, 236f, 220f);
        if (draw == null || rectangle == null || message == null || load == null || hello == null) {
            return new NodeGraph();
        }
        graph.connect(draw, rectangle);
        graph.connect(rectangle, message);
        graph.connect(load, hello);
        graph.setInputText(message, 0, "Hello from the node editor");
        graph.setText(hello, "Node diagram loaded");
        graph.markSaved();
        return graph;
    }

    /** Returns the first compatible input of a new node, or -2 when unavailable.
     * -1 represents an execution input; data inputs use their actual index. */
    int newConnectionInput(Node source, int output, Kind kind) {
        if (source == null || !nodes.contains(source) || kind == null || nodes.size() >= MAX_NODES)
            return -2;
        if (source.kind.isDataOutput(output)) {
            for (int i = 0; i < kind.inputCount(); i++)
                if (kind.inputAt(i).type.accepts(source.kind.dataOutputType)) return i;
        } else if (output >= 0 && output < source.kind.executionOutputCount()
                && source.executionTarget(output) == null && kind.input) return -1;
        return -2;
    }

    /** One atomic edit: a cancelled or invalid suggestion never creates a loose node. */
    Node addConnected(Node source, int output, Kind kind, int input, float x, float y) {
        if (newConnectionInput(source, output, kind) == -2
                || !validPosition(x) || !validPosition(y)) return null;
        if (source.kind.isDataOutput(output)) {
            if (input < 0 || input >= kind.inputCount()
                    || !kind.inputAt(input).type.accepts(source.kind.dataOutputType)) return null;
        } else if (input != -1) return null;
        Node node = new Node(kind, x, y);
        if (source.kind.isDataOutput(output)) node.sources[input] = source;
        else source.setExecutionTarget(output, node);
        nodes.add(node);
        codeChanged();
        return node;
    }

    boolean connect(Node from, Node to) { return connect(from, to, 0); }

    boolean connect(Node from, Node to, int port) {
        if (from == null || to == null || from == to || !nodes.contains(from)
                || !nodes.contains(to) || port < 0 || port >= from.kind.executionOutputCount()
                || !to.kind.input) return false;
        if (from.executionTarget(port) == to) return true;
        if (from.executionTarget(port) != null || hasExecutionInput(to)
                || reachesExecution(to, from)) return false;
        from.setExecutionTarget(port, to);
        codeChanged();
        return true;
    }

    boolean hasExecutionInput(Node target) {
        for (Node node : nodes)
            for (int port = 0; port < node.kind.executionOutputCount(); port++)
                if (node.executionTarget(port) == target) return true;
        return false;
    }

    // Execution is a forest: one parent per action, no cycles, distinct branch bodies.
    private boolean reachesExecution(Node node, Node target) {
        if (node == target) return true;
        for (int port = 0; port < node.kind.executionOutputCount(); port++) {
            Node child = node.executionTarget(port);
            if (child != null && reachesExecution(child, target)) return true;
        }
        return false;
    }


    // Data links form an acyclic graph independent of the execution chain.
    boolean connectData(Node from, Node to) { return connectData(from, to, 0); }

    boolean connectData(Node from, Node to, int port) {
        if (from == null || to == null || from == to || !nodes.contains(from)
                || !nodes.contains(to) || port < 0 || port >= to.kind.inputCount()
                || !to.kind.inputAt(port).type.accepts(from.kind.dataOutputType)) return false;
        if (to.sources[port] == from) return true;
        if (to.sources[port] != null || dependsOn(from, to, new java.util.HashSet<>())) return false;
        to.sources[port] = from;
        codeChanged();
        return true;
    }

    private boolean dependsOn(Node node, Node target, java.util.Set<Node> visited) {
        if (node == target) return true;
        if (!visited.add(node)) return false;
        for (Node source : node.sources)
            if (source != null && dependsOn(source, target, visited)) return true;
        return false;
    }

    /** A single edge, independent of which end is selected in the editor.
     * Negative ports encode execution outputs (-1 is continuation, -2 branch, -3 else).
     * Nonnegative ports represent data inputs. */
    static final class Connection {
        final Node from, to;
        final int port;
        Connection(Node from, Node to, int port) {
            this.from = from; this.to = to; this.port = port;
        }
    }

    boolean hasConnections(Node node) {
        if (!nodes.contains(node)) return false;
        if (hasDataInputs(node) || hasDataConsumers(node) || hasExecutionInput(node)) return true;
        for (int port = 0; port < node.kind.executionOutputCount(); port++)
            if (node.executionTarget(port) != null) return true;
        return false;
    }

    List<Connection> connectionsOf(Node node) {
        List<Connection> result = new ArrayList<>();
        if (!nodes.contains(node)) return result;
        for (Node other : nodes) {
            for (int port = 0; port < other.kind.executionOutputCount(); port++) {
                Node target = other.executionTarget(port);
                if (target != null && (other == node || target == node))
                    result.add(new Connection(other, target, -1 - port));
            }
            for (int port = 0; port < other.sources.length; port++) {
                Node source = other.sources[port];
                if (source != null && (other == node || source == node))
                    result.add(new Connection(source, other, port));
            }
        }
        return result;
    }

    /** Ignore stale selection entries; never disconnect a replacement edge. */
    boolean disconnectConnection(Connection edge) {
        if (edge == null || !nodes.contains(edge.from) || !nodes.contains(edge.to)) return false;
        if (edge.port < 0) {
            int port = -1 - edge.port;
            if (port >= edge.from.kind.executionOutputCount()
                    || edge.from.executionTarget(port) != edge.to) return false;
            disconnect(edge.from, port);
        } else {
            if (edge.port < 0 || edge.port >= edge.to.sources.length
                    || edge.to.sources[edge.port] != edge.from) return false;
            disconnectDataInput(edge.to, edge.port);
        }
        return true;
    }

    boolean hasDataConsumers(Node from) {
        for (Node n : nodes) for (Node source : n.sources) if (source == from) return true;
        return false;
    }

    boolean hasDataInputs(Node node) {
        for (Node source : node.sources) if (source != null) return true;
        return false;
    }

    void disconnectDataInput(Node node) { disconnectDataInput(node, 0); }
    void disconnectDataInput(Node node, int port) {
        if (nodes.contains(node) && port >= 0 && port < node.sources.length && node.sources[port] != null) {
            node.sources[port] = null;
            codeChanged();
        }
    }

    void disconnectDataOutput(Node node) {
        if (!nodes.contains(node)) return;
        for (Node n : nodes) for (int i = 0; i < n.sources.length; i++)
            if (n.sources[i] == node) disconnectDataInput(n, i);
    }

    static final int MAX_TEXT_LENGTH = 1024;
    static final int MAX_VARIABLE_NAME_LENGTH = 64;
    static final int MAX_VARIABLE_PATH = MAX_VARIABLE_NAME_LENGTH * 2 + 1;
    private static final java.util.regex.Pattern VARIABLE_NAME =
            java.util.regex.Pattern.compile("[A-Za-z_][A-Za-z0-9_]{0,63}");
    private static final java.util.regex.Pattern NUMBER_LITERAL = java.util.regex.Pattern.compile(
            "-?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?");

    // A reference is either a global path or module.name:export.path.
    // These strings are names, never executable Lua expressions.
    static final int MAX_REFERENCE_LENGTH = 128;
    private static final java.util.regex.Pattern REFERENCE_PATH = java.util.regex.Pattern.compile(
            "[A-Za-z_][A-Za-z0-9_]*(?:\\.[A-Za-z_][A-Za-z0-9_]*)*");

    private static boolean validReference(Kind kind, String value) {
        if (value.length() > MAX_REFERENCE_LENGTH) return false;
        int colon = value.indexOf(':');
        if (colon < 0) return REFERENCE_PATH.matcher(value).matches();
        return kind != Kind.REQUIRE_MODULE
                && REFERENCE_PATH.matcher(value.substring(0, colon)).matches()
                && REFERENCE_PATH.matcher(value.substring(colon + 1)).matches();
    }

    private static boolean validNumber(String value) {
        if (!NUMBER_LITERAL.matcher(value).matches()) return false;
        try {
            double number = Double.parseDouble(value);
            return !Double.isNaN(number) && !Double.isInfinite(number);
        } catch (NumberFormatException error) { return false; }
    }


    static boolean inUnitInterval(String value) {
        if (validatedText(ValueType.NUMBER, value) == null) return false;
        try {
            java.math.BigDecimal number = new java.math.BigDecimal(value.trim());
            return number.signum() >= 0 && number.compareTo(java.math.BigDecimal.ONE) <= 0;
        } catch (NumberFormatException invalidExponent) {
            return false;
        }
    }

    static String scrubUnit(String original, long steps) {
        if (original == null) return null;
        String normalized = original.replace(',', '.');
        if (!inUnitInterval(normalized)) return null;
        if (steps == 0) return original;
        // Convert through the runtime number to bound the scale of exponent literals.
        return java.math.BigDecimal.valueOf(Double.parseDouble(normalized))
                .add(java.math.BigDecimal.valueOf(steps, 1))
                .max(java.math.BigDecimal.ZERO).min(java.math.BigDecimal.ONE)
                .stripTrailingZeros().toPlainString();
    }

    /** Numeric scrub uses the same finite-number grammar as manual edits. */
    static String scrubNumber(String original, long delta) {
        String normalized = validatedText(ValueType.NUMBER, original == null ? null : original.replace(',', '.'));
        if (normalized == null) return null;
        if (delta == 0) return original;
        double initial = Double.parseDouble(normalized);
        double adjusted = initial + delta;
        if (Double.isNaN(adjusted) || Double.isInfinite(adjusted) || adjusted == initial) return original;
        return java.math.BigDecimal.valueOf(initial).add(java.math.BigDecimal.valueOf(delta))
                .stripTrailingZeros().toPlainString();
    }

    boolean setText(Node node, String value) {
        if (!nodes.contains(node)) return false;
        String valid = validatedParameter(node.kind, -1, value);
        if (valid == null) return false;
        if (!node.text.equals(valid)) {
            node.text = valid;
            codeChanged();
        }
        return true;
    }

    boolean setInputText(Node node, int port, String value) {
        if (!nodes.contains(node) || port < 0 || port >= node.kind.inputCount()) return false;
        if (node.kind == Kind.PRINT) return setText(node, value);
        String valid = validatedParameter(node.kind, port, value);
        if (valid == null) return false;
        if (!node.fallbacks[port].equals(valid)) {
            node.fallbacks[port] = valid;
            codeChanged();
        }
        return true;
    }

    /** The same validation is used by the editor draft and individual setters. */
    static String validatedParameter(Kind kind, int port, String value) {
        if (port < -1 || port >= kind.inputCount()) return null;
        String valid = validatedText(port < 0 ? kind.parameterType : kind.inputAt(port).type, value);
        if (valid == null) return null;
        if (port < 0 && kind.isVariable() && kind != Kind.SET_TABLE) {
            int dot = valid.indexOf('.');
            if (dot >= 0) return VARIABLE_NAME.matcher(valid.substring(0, dot)).matches()
                    && VARIABLE_NAME.matcher(valid.substring(dot + 1)).matches() ? valid : null;
        }
        if (port < 0 && (kind.isVariable() || kind.isMedia() || kind.isTable() || kind.isNamedPhysics() || kind.isAnimation()) && !VARIABLE_NAME.matcher(valid).matches()) return null;
        if (port < 0 && kind.isExternal() && !validReference(kind, valid)) return null;
        // v1.11.0: function names are Lua identifiers; expressions are one line of Lua.
        if (port < 0 && kind == Kind.FUNCTION && !VARIABLE_NAME.matcher(valid).matches()) return null;
        if (port < 0 && kind.isExpression() && (valid.trim().isEmpty() || valid.indexOf('\n') >= 0
                || valid.indexOf('\r') >= 0)) return null;
        if (port >= 0 && kind.isTable() && "index".equals(kind.inputAt(port).name)) {
            double index = Double.parseDouble(valid);
            if (index < 1 || index > Integer.MAX_VALUE || index != Math.floor(index)) return null;
        }
        if (kind == Kind.ANIMATION_CREATE_SEQUENCE && port == 3) {
            int[] sequence = frameSequence(valid);
            return sequence == null ? null : frameSequenceText(sequence);
        }
        if (port >= 0 && (kind.isPhysics() || kind.isAnimation())) {
            String input = kind.inputAt(port).name;
            if (input.equals("sheet") || input.equals("otherBody")) {
                if (!VARIABLE_NAME.matcher(valid).matches()) return null;
            } else if (input.equals("width") || input.equals("height") || input.equals("fps")
                    || input.equals("frameWidth") || input.equals("frameHeight") || input.equals("frames")) {
                double number = Double.parseDouble(valid);
                if (number <= 0 || (input.equals("fps") && number > 1000)) return null;
                if (input.startsWith("frame") && (number != Math.floor(number)
                        || number > (input.equals("frames") ? 1024 : 32768))) return null;
            }
        }
        if (port == 0 && kind.isMediaLoad() && !validMediaPath(valid)) return null;
        if (port == 0 && kind == Kind.AUDIO_VOLUME && !inUnitInterval(valid)) return null;
        return valid;
    }

    /** Unique one-based row-major indices, in playback order. */
    static int[] frameSequence(String value) {
        if (value == null || value.length() > MAX_TEXT_LENGTH || value.trim().isEmpty()) return null;
        String[] parts = value.split(",", -1);
        if (parts.length > 1024) return null;
        int[] result = new int[parts.length];
        java.util.HashSet<Integer> seen = new java.util.HashSet<>();
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i].trim();
            if (!part.matches("[0-9]+")) return null;
            try {
                int index = Integer.parseInt(part);
                if (index < 1 || !seen.add(index)) return null;
                result[i] = index;
            } catch (NumberFormatException e) { return null; }
        }
        return result;
    }

    static String frameSequenceText(int[] sequence) {
        StringBuilder text = new StringBuilder();
        for (int index : sequence) {
            if (text.length() != 0) text.append(',');
            text.append(index);
        }
        return text.toString();
    }

    /** Literal paths refer to files in the virtual game filesystem, never host paths. */
    private static boolean validMediaPath(String path) {
        if (path.trim().isEmpty() || path.indexOf('\\') >= 0 || path.indexOf(':') >= 0) return false;
        for (int i = 0; i < path.length(); i++) if (Character.isISOControl(path.charAt(i))) return false;
        for (String part : path.split("/", -1))
            if (part.isEmpty() || part.equals(".") || part.equals("..")) return false;
        return true;
    }

    /** Validate every field before applying a non-color parameter draft. */
    boolean setParameters(Node node, String nameOrValue, String[] inputs) {
        if (!nodes.contains(node) || node.kind.isColor() || inputs == null
                || inputs.length != node.kind.inputCount()) return false;
        boolean separate = node.kind.parameterType != null && node.kind != Kind.PRINT;
        if (separate ? validatedParameter(node.kind, -1, nameOrValue) == null
                : nameOrValue != null) return false;
        for (int i = 0; i < inputs.length; i++) {
            if (node.sources[i] != null) {
                if (!node.inputText(i).equals(inputs[i])) return false;
            } else if (validatedParameter(node.kind, i, inputs[i]) == null) return false;
        }
        if (separate) setText(node, nameOrValue);
        for (int i = 0; i < inputs.length; i++) {
            if (node.sources[i] == null) setInputText(node, i, inputs[i]);
        }
        return true;
    }

    /** Variant changes may remove a scalar input only when it is unconnected. */
    boolean canChangeVariant(Node node, Kind kind) {
        if (!nodes.contains(node) || kind == null
                || (!node.kind.isConfigurableVariant() && !(node.kind.isAnimationCreator() && kind.isAnimationCreator()))
                || node.kind.catalogKind() != kind.catalogKind()
                || (node.kind.inputCount() != kind.inputCount() && !node.kind.isVariableChange()
                    && node.kind != Kind.SET_TABLE && kind != Kind.SET_TABLE)
                || node.kind.executionOutputCount() != kind.executionOutputCount()) return false;
        for (int i = 0; i < node.sources.length; i++) {
            if (node.sources[i] != null && (i >= kind.inputCount()
                    || !kind.inputAt(i).type.accepts(node.sources[i].kind.dataOutputType)))
                return false;
        }
        for (Node consumer : nodes) for (int i = 0; i < consumer.sources.length; i++) {
            if (consumer.sources[i] == node && !consumer.kind.inputAt(i).type.accepts(kind.dataOutputType))
                return false;
        }
        return true;
    }

    /** Detached preview retains links, coordinates and compatible fallbacks. */
    Node variantDraft(Node node, Kind kind) {
        if (!canChangeVariant(node, kind)) return null;
        Node draft = new Node(kind, node.x, node.y);
        draft.text = node.text;
        if (kind == Kind.SET_TABLE) draft.properties = node.properties;
        for (int i = 0; i < Math.min(node.sources.length, draft.sources.length); i++) {
            draft.sources[i] = node.sources[i];
            String previous = node.inputText(i);
            if (node.kind.inputAt(i).type == kind.inputAt(i).type
                    || validatedParameter(kind, i, previous) != null)
                draft.fallbacks[i] = previous;
        }
        return draft;
    }

    /** Commit the selected variant and all parameters together, preserving node identity. */
    boolean setVariantParameters(Node node, Kind kind, String name, String[] inputs) {
        return setVariantParameters(node, kind, name, inputs,
                kind == Kind.SET_TABLE ? node.properties : Collections.emptyList());
    }

    boolean setVariantParameters(Node node, Kind kind, String name, String[] inputs, List<Property> properties) {
        if (!validProperties(properties) || (kind != Kind.SET_TABLE && !properties.isEmpty())) return false;
        Node draft = variantDraft(node, kind);
        if (draft == null || inputs == null || inputs.length != kind.inputCount()) return false;
        String validName = kind.hasNamedParameter() ? validatedParameter(kind, -1, name) : node.text;
        if (validName == null || (!kind.hasNamedParameter() && name != null)) return false;
        String[] valid = new String[inputs.length];
        for (int i = 0; i < inputs.length; i++) {
            if (draft.sources[i] != null) {
                if (!draft.inputText(i).equals(inputs[i])) return false;
                valid[i] = inputs[i];
            } else {
                valid[i] = validatedParameter(kind, i, inputs[i]);
                if (valid[i] == null) return false;
            }
        }
        if (node.kind != kind || !node.text.equals(validName) || !node.properties.equals(properties)
                || !java.util.Arrays.equals(node.fallbacks, valid)) {
            node.kind = kind;
            node.text = validName;
            node.properties = properties.isEmpty() ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(properties));
            node.sources = draft.sources;
            node.fallbacks = valid;
            codeChanged();
        }
        return true;
    }

    /** A color edit is normalized; an unchanged legacy fallback is preserved exactly. */
    static boolean validColorEdit(String previous, String value) {
        if (value == null) return false;
        if (value.equals(previous)) return true;
        return inUnitInterval(value);
    }

    /** Validate the entire draft before changing any channel. Connected fallbacks stay intact. */
    boolean setColorInputs(Node node, String[] values) {
        if (!nodes.contains(node) || !node.kind.isColor() || values == null || values.length != 4)
            return false;
        for (int i = 0; i < 4; i++) {
            if (node.sources[i] != null) {
                if (!node.fallbacks[i].equals(values[i])) return false;
            } else if (!validColorEdit(node.fallbacks[i], values[i])) return false;
        }
        for (int i = 0; i < 4; i++) {
            if (node.sources[i] == null) setInputText(node, i, values[i]);
        }
        return true;
    }

    private static String validatedText(ValueType type, String value) {
        if (type == null || value == null || value.length() > MAX_TEXT_LENGTH) return null;
        if (type == ValueType.NUMBER || type == ValueType.BOOLEAN) {
            value = value.trim();
            if (type == ValueType.NUMBER && !validNumber(value)) return null;
            if (type == ValueType.BOOLEAN && !"true".equals(value) && !"false".equals(value)) return null;
        }
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (Character.isHighSurrogate(ch)) {
                if (++i == value.length() || !Character.isLowSurrogate(value.charAt(i))) return null;
            } else if (Character.isLowSurrogate(ch)) return null;
        }
        return value;
    }

    static final class Preview {
        final String code;
        final int disconnectedActions;
        final boolean tooLarge, invalidDeltaScope;
        /** The scoped value that was used outside its callback, when invalidDeltaScope is set. */
        final Kind scopeKind;
        Preview(String code, int disconnectedActions, boolean tooLarge) {
            this(code, disconnectedActions, tooLarge, false);
        }
        Preview(String code, int disconnectedActions, boolean tooLarge, boolean invalidDeltaScope) {
            this(code, disconnectedActions, tooLarge, invalidDeltaScope, null);
        }
        Preview(String code, int disconnectedActions, boolean tooLarge, boolean invalidDeltaScope, Kind scopeKind) {
            this.code = code;
            this.disconnectedActions = disconnectedActions;
            this.tooLarge = tooLarge;
            this.invalidDeltaScope = invalidDeltaScope;
            this.scopeKind = scopeKind;
        }

        boolean isRunnable() {
            return !tooLarge && !invalidDeltaScope && !code.isEmpty() && disconnectedActions == 0;
        }
    }

    private static final class SourceLimitExceeded extends RuntimeException {}

    // Every valid UTF-16 code unit needs at least one UTF-8 byte. Stop building
    // once even this lower bound exceeds the limit, then check the exact bytes.
    private static void checkSourceLength(StringBuilder code) {
        if (code.length() > MAX_SOURCE_BYTES) throw new SourceLimitExceeded();
    }

    // A data expression can be shared by multiple callbacks. Follow both execution
    // and data dependencies from every other event before emitting any Lua.
    private boolean usesScoped(Node node, Kind scoped, java.util.Set<Node> visited) {
        if (node == null || !visited.add(node)) return false;
        if (node.kind == scoped) return true;
        for (Node source : node.sources)
            if (usesScoped(source, scoped, visited)) return true;
        for (int port = 0; port < node.kind.executionOutputCount(); port++)
            if (usesScoped(node.executionTarget(port), scoped, visited)) return true;
        return false;
    }

    /** dt, key, x, y... may only be consumed by the callback that provides them. */
    boolean hasInvalidDeltaScope() {
        for (Kind scoped : Kind.values()) {
            if (!scoped.isScopedValue() || scoped.isLoopIndex() || scoped.scopeEvents == null) continue;
            for (Node event : nodes) {
                if (!event.kind.isEvent()) continue;
                boolean allowed = false;
                for (Kind owner : scoped.scopeEvents) if (owner == event.kind) allowed = true;
                if (!allowed && usesScoped(event, scoped, new java.util.HashSet<>())) {
                    scopeKind = scoped;
                    return true;
                }
            }
        }
        return hasInvalidLoopScope();
    }

    /** Set when hasInvalidDeltaScope() finds a misuse, so the editor can name it. */
    private Kind scopeKind;

    /** The loop index may only feed actions inside the body of a "for". */
    private boolean hasInvalidLoopScope() {
        boolean anyIndex = false;
        for (Node node : nodes) if (node.kind.isLoopIndex()) anyIndex = true;
        if (!anyIndex) return false;
        java.util.Set<Node> inside = new java.util.HashSet<>();
        java.util.ArrayDeque<Node> queue = new java.util.ArrayDeque<>();
        for (Node node : nodes)
            if (node.kind == Kind.FOR && node.executionTarget(1) != null) queue.add(node.executionTarget(1));
        while (!queue.isEmpty()) {
            Node node = queue.poll();
            if (!inside.add(node)) continue;
            for (int port = 0; port < node.kind.executionOutputCount(); port++)
                if (node.executionTarget(port) != null) queue.add(node.executionTarget(port));
        }
        for (Node action : nodes)
            if (action.kind.input && !inside.contains(action) && dependsOnLoopIndex(action, new java.util.HashSet<>())) {
                scopeKind = Kind.LOOP_INDEX;
                return true;
            }
        return false;
    }

    private boolean dependsOnLoopIndex(Node node, java.util.Set<Node> visited) {
        if (node == null || !visited.add(node)) return false;
        if (node.kind.isLoopIndex()) return true;
        for (Node source : node.sources)
            if (dependsOnLoopIndex(source, visited)) return true;
        return false;
    }

    /** Generate deterministic Lua source from event-rooted execution chains only. */
    Preview preview() {
        scopeKind = null;
        if (hasInvalidDeltaScope()) return new Preview("", 0, false, true, scopeKind);
        StringBuilder code = new StringBuilder();
        int disconnected = 0;
        boolean variables = false, media = false, tables = false, physics = false, animations = false;
        boolean selectedFrames = false, fields = false;
        for (Node node : nodes) {
            if (node.kind.input) disconnected++;
            if (node.kind.isVariable()) variables = true;
            if (node.kind != Kind.SET_TABLE && node.usesProperties()) fields = true;
            if (node.kind.isMedia()) media = true;
            if (node.kind.isTable()) tables = true;
            if (node.kind.isPhysics()) physics = true;
            if (node.kind.isAnimation()) { animations = true; media = true; }
            if (node.kind == Kind.ANIMATION_CREATE_SEQUENCE) selectedFrames = true;
        }
        boolean functions = false;
        for (Node node : nodes) if (node.kind == Kind.FUNCTION) functions = true;
        try {
            for (Kind kind : Kind.values()) {
                if (!kind.isEvent()) continue;
                for (Node node : nodes) {
                    if (node.kind != kind) continue;
                    if (code.length() == 0) {
                        if (variables) code.append("local _cl_variables = {}\n");
                        if (fields) code.append("local function _cl_record(name, key, expected)\n")
                                .append("    local t = assert(_cl_variables[\"table:\" .. name], \"Missing table: \" .. name)\n")
                                .append("    assert(type(t[key]) == expected, \"Invalid property: \" .. name .. \".\" .. key)\n")
                                .append("    return t\nend\n");
                        if (media) code.append("local _cl_media = {}\n");
                        if (tables) emitListHelpers(code);
                        if (physics) emitPhysicsHelpers(code);
                        if (animations) emitAnimationHelpers(code);
                        if (selectedFrames) emitAnimationSequenceHelper(code);
                        if (functions) code.append("local _cl_module = {}\n");
                    }
                    if (code.length() > 0) code.append('\n');
                    if (kind == Kind.FUNCTION) {
                        if (!VARIABLE_NAME.matcher(node.text).matches()) {
                            scopeKind = Kind.FUNCTION;
                            return new Preview("", 0, false, true, scopeKind);
                        }
                        code.append("function _cl_module.").append(node.text).append("()\n");
                    } else code.append("function ").append(kind.title)
                            .append('(').append(kind.callbackParameters).append(")\n");
                    disconnected -= emitChain(code, node.next, "    ");
                    code.append("end\n");
                    checkSourceLength(code);
                }
            }
            // A file with function events is a module: hand it to require().
            if (functions) {
                code.append("\nreturn _cl_module\n");
                checkSourceLength(code);
            }
            String source = code.toString();
            if (source.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= MAX_SOURCE_BYTES)
                return new Preview(source, disconnected, false);
        } catch (SourceLimitExceeded oversized) {
            // Do not expose a partial Lua program as a valid preview.
        }
        return new Preview("", 0, true);
    }


    /** Each structured body has its own expression cache; re-evaluate after branches and loops. */
    private int emitChain(StringBuilder code, Node first, String indent) {
        DataExpressions expressions = new DataExpressions(code, indent);
        int emittedActions = 0;
        for (Node action = first; action != null; action = action.next) {
            if (action.kind.isFlow() && action.kind == Kind.WHILE) {
                // The condition must be re-evaluated on every iteration: the
                // value cache is cleared at the top of each pass.
                expressions.ensureTable();
                code.append(indent).append("while true do\n");
                expressions.indent = indent + "    ";
                expressions.invalidate();
                String condition = expressions.input(action, 0);
                expressions.indent = indent;
                code.append(indent).append("    if not (").append(condition).append(") then break end\n");
                emittedActions += emitChain(code, action.executionTarget(1), indent + "    ");
                code.append(indent).append("end\n");
                expressions.invalidate();
            } else if (action.kind.isFlow()) {
                String value = expressions.input(action, 0);
                if (action.kind == Kind.FOR)
                    code.append(indent).append("for _cl_i = 1, (").append(value).append(") do\n");
                else code.append(indent).append("if ").append(value).append(" then\n");
                emittedActions += emitChain(code, action.executionTarget(1), indent + "    ");
                if (action.kind == Kind.IF_ELSE) {
                    code.append(indent).append("else\n");
                    emittedActions += emitChain(code, action.executionTarget(2), indent + "    ");
                }
                code.append(indent).append("end\n");
                // Either body may have written variables or called external Lua.
                expressions.invalidate();
            } else if (action.kind.category == Category.INPUT) {
                StringBuilder call = new StringBuilder().append(indent).append(action.kind.title).append('(');
                for (int port = 0; port < action.kind.inputCount(); port++) {
                    if (port > 0) call.append(", ");
                    String value = expressions.input(action, port);
                    if (action.kind.inputAt(port).type == ValueType.ANY) value = "tostring(" + value + ")";
                    call.append(value);
                }
                code.append(call).append(")\n");
            } else if (action.kind.category == Category.GRAPHICS) {
                // Evaluate dependencies before writing the complete statement.
                java.util.ArrayList<String> arguments = new java.util.ArrayList<>();
                if (action.kind == Kind.GRAPHICS_RECTANGLE || action.kind == Kind.GRAPHICS_CIRCLE)
                    arguments.add(quoteLua("fill"));
                for (int port = 0; port < action.kind.inputCount(); port++) {
                    String value = expressions.input(action, port);
                    if ((action.kind == Kind.GRAPHICS_PRINT || action.kind == Kind.PRINTF) && port == 0)
                        value = "tostring(" + value + ")";
                    arguments.add(value);
                }
                code.append(indent).append(action.kind.title).append('(');
                for (int i = 0; i < arguments.size(); i++) {
                    if (i > 0) code.append(", ");
                    code.append(arguments.get(i));
                }
                code.append(")\n");
            } else if (action.kind.isPhysics()) {
                emitPhysics(code, expressions, action, indent);
                expressions.invalidate();
            } else if (action.kind.isAnimation()) {
                emitAnimation(code, expressions, action, indent);
            } else if (action.kind.isTable()) {
                emitTable(code, expressions, action, indent);
                expressions.invalidate();
            } else if (action.kind.isMedia()) {
                emitMedia(code, expressions, action, indent);
            } else if (action.kind.isExternal()) {
                if (action.kind == Kind.REQUIRE_MODULE) {
                    code.append(indent).append("require(").append(quoteLua(action.text)).append(")\n");
                } else if (action.kind.inputCount() > 0 || action.kind == Kind.CALL_FUNCTION) {
                    // call_function / call_function_arg / call_function_2 / call_function_3
                    StringBuilder call = new StringBuilder().append(indent)
                            .append(externalAccess(action.text)).append('(');
                    for (int port = 0; port < action.kind.inputCount(); port++) {
                        if (port > 0) call.append(", ");
                        call.append(expressions.input(action, port));
                    }
                    code.append(call).append(")\n");
                } else {
                    String value = expressions.input(action, 0);
                    code.append(indent).append(externalAccess(action.text)).append(" = ")
                            .append(value).append('\n');
                }
                // External calls and writes may change any shared value.
                expressions.invalidate();
            } else if (action.kind == Kind.SET_TABLE) {
                code.append(indent).append(variableAccess(action)).append(" = {\n");
                for (Property field : action.properties) {
                    code.append(indent).append("    [").append(quoteLua(field.name)).append("] = ")
                            .append(literalLua(field.type, field.value)).append(",\n");
                }
                code.append(indent).append("}\n");
                expressions.invalidate();
            } else if (action.kind.isVariable()) {
                String access = variableAccess(action);
                String value;
                if (action.kind == Kind.TOGGLE_VARIABLE) {
                    value = "not (" + access + " or false)";
                } else {
                    String operand = expressions.input(action, 0);
                    if (action.kind.isVariableChange()) {
                        String op = action.kind == Kind.INCREASE_VARIABLE ? "+" : "-";
                        value = "(" + access + " or 0) " + op + " (" + operand + ")";
                    } else value = operand;
                }
                code.append(indent).append(access).append(" = ").append(value).append('\n');
                // A subsequent expression must observe the new value, even in loops.
                expressions.invalidate();
            } else if (action.kind.isReturn()) {
                if (action.kind.inputCount() == 0) code.append(indent).append("return\n");
                else code.append(indent).append("return ").append(expressions.input(action, 0)).append('\n');
                expressions.invalidate();
            } else if (action.kind.isExpression()) {
                // A bare expression node in a flow does nothing; keep the chain valid.
                expressions.output(action);
            } else {
                String value = expressions.input(action, 0);
                code.append(indent).append("print(").append(value).append(")\n");
            }
            checkSourceLength(code);
            emittedActions++;
        }
        return emittedActions;
    }

    private static void emitPhysicsHelpers(StringBuilder code) {
        code.append("local _cl_world, _cl_bodies = nil, {}\n")
                .append("local function _cl_body(name)\n")
                .append("    return assert(_cl_bodies[name], \"Body not created: \" .. name)\nend\n")
                .append("local function _cl_create_body(name, x, y, w, h, dynamic)\n")
                .append("    if _cl_bodies[name] then return end\n")
                .append("    assert(w > 0 and h > 0, \"Invalid body dimensions\")\n")
                .append("    local shape = love.physics.newRectangleShape(w, h)\n")
                .append("    local body = love.physics.newBody(assert(_cl_world, \"World not created\"), x, y, dynamic and \"dynamic\" or \"static\")\n")
                .append("    love.physics.newFixture(body, shape, 1)\n")
                .append("    _cl_bodies[name] = body\nend\n");
    }

    private static String bodyAccess(Node node) {
        return "_cl_body(" + quoteLua(node.text) + ")";
    }

    private static String physicsRead(Node node, String other) {
        return bodyAccess(node) + ":isTouching(_cl_body(" + other + "))";
    }

    private void emitPhysics(StringBuilder code, DataExpressions expressions, Node node, String indent) {
        java.util.ArrayList<String> args = new java.util.ArrayList<>();
        for (int i = 0; i < node.kind.inputCount(); i++) args.add(expressions.input(node, i));
        String joined = String.join(", ", args);
        switch (node.kind) {
            case PHYSICS_WORLD:
                code.append(indent).append("if not _cl_world then _cl_world = love.physics.newWorld(")
                        .append(joined).append(", true) end\n");
                break;
            case PHYSICS_STEP:
                code.append(indent).append("assert(_cl_world, \"World not created\"):update(love.timer.getDelta())\n");
                break;
            case PHYSICS_BODY:
                code.append(indent).append("_cl_create_body(").append(quoteLua(node.text))
                        .append(", ").append(joined).append(")\n");
                break;
            case PHYSICS_VELOCITY: case PHYSICS_IMPULSE:
                code.append(indent).append(bodyAccess(node)).append(':').append(node.kind.title)
                        .append('(').append(joined).append(")\n");
                break;
            default: throw new IllegalStateException("Unknown physics action");
        }
    }

    private static void emitAnimationHelpers(StringBuilder code) {
        code.append("local _cl_animations = {}\n")
                .append("local function _cl_animation(name)\n")
                .append("    return assert(_cl_animations[name], \"Animation not created: \" .. name)\nend\n")
                .append("local function _cl_create_animation(name, sheet, w, h, count, fps)\n")
                .append("    if _cl_animations[name] then return end\n")
                .append("    assert(w >= 1 and h >= 1 and w % 1 == 0 and h % 1 == 0 and count >= 1 and count <= 1024 and count % 1 == 0 and fps > 0 and fps <= 1000, \"Invalid animation parameters\")\n")
                .append("    local image = assert(_cl_media[\"image:\" .. sheet], \"Image not loaded: \" .. sheet)\n")
                .append("    local iw, ih = image:getDimensions()\n")
                .append("    local cols, rows = math.floor(iw / w), math.floor(ih / h)\n")
                .append("    assert(cols >= 1 and rows >= 1 and count <= cols * rows, \"Frames exceed image bounds\")\n")
                .append("    local quads = {}\n")
                .append("    for i = 0, count - 1 do\n")
                .append("        quads[i + 1] = love.graphics.newQuad((i % cols) * w, math.floor(i / cols) * h, w, h, iw, ih)\n")
                .append("    end\n")
                .append("    _cl_animations[name] = {image = image, quads = quads, fps = fps, frame = 0}\nend\n")
                .append("local function _cl_step_animation(name)\n")
                .append("    local a = _cl_animation(name)\n")
                .append("    a.frame = (a.frame + love.timer.getDelta() * a.fps) % #a.quads\nend\n")
                .append("local function _cl_draw_animation(name, x, y, angle, scale)\n")
                .append("    local a = _cl_animation(name)\n")
                .append("    love.graphics.draw(a.image, a.quads[math.floor(a.frame) + 1], x, y, math.rad(angle), scale)\nend\n");
    }

    private static void emitAnimationSequenceHelper(StringBuilder code) {
        code.append("local function _cl_create_animation_sequence(name, sheet, w, h, sequence, fps)\n")
                .append("    if _cl_animations[name] then return end\n")
                .append("    assert(w >= 1 and h >= 1 and w % 1 == 0 and h % 1 == 0 and fps > 0 and fps <= 1000, \"Invalid animation parameters\")\n")
                .append("    assert(type(sequence) == \"string\" and #sequence <= 1024 and sequence:match(\"^%d[%d,]*$\") and sequence:sub(-1) ~= \",\" and not sequence:find(\",,\", 1, true), \"Invalid frame sequence\")\n")
                .append("    local image = assert(_cl_media[\"image:\" .. sheet], \"Image not loaded: \" .. sheet)\n")
                .append("    local iw, ih = image:getDimensions()\n")
                .append("    local cols, rows = math.floor(iw / w), math.floor(ih / h)\n")
                .append("    assert(cols >= 1 and rows >= 1, \"Frames exceed image bounds\")\n")
                .append("    local quads, seen = {}, {}\n")
                .append("    for token in sequence:gmatch(\"[^,]+\") do\n")
                .append("        local n = tonumber(token)\n")
                .append("        assert(n and n >= 1 and n <= 2147483647 and n <= cols * rows and not seen[n] and #quads < 1024, \"Invalid selected frame\")\n")
                .append("        seen[n] = true\n")
                .append("        local i = n - 1\n")
                .append("        quads[#quads + 1] = love.graphics.newQuad((i % cols) * w, math.floor(i / cols) * h, w, h, iw, ih)\n")
                .append("    end\n")
                .append("    assert(#quads > 0, \"Empty frame sequence\")\n")
                .append("    _cl_animations[name] = {image = image, quads = quads, fps = fps, frame = 0}\nend\n");
    }

    private void emitAnimation(StringBuilder code, DataExpressions expressions, Node node, String indent) {
        java.util.ArrayList<String> args = new java.util.ArrayList<>();
        args.add(quoteLua(node.text));
        for (int i = 0; i < node.kind.inputCount(); i++) args.add(expressions.input(node, i));
        String helper = node.kind == Kind.ANIMATION_CREATE ? "_cl_create_animation"
                : node.kind == Kind.ANIMATION_CREATE_SEQUENCE ? "_cl_create_animation_sequence"
                : node.kind == Kind.ANIMATION_STEP ? "_cl_step_animation" : "_cl_draw_animation";
        code.append(indent).append(helper).append('(').append(String.join(", ", args)).append(")\n");
    }

    /** Dense, one-based lists with explicit type checks for reads. */
    private static void emitListHelpers(StringBuilder code) {
        code.append("local _cl_lists = {}\n")
                .append("local function _cl_list(name)\n")
                .append("    return assert(_cl_lists[name], \"List not created: \" .. name)\nend\n")
                .append("local function _cl_index(list, index)\n")
                .append("    assert(type(index) == \"number\" and index >= 1 and index <= #list and index % 1 == 0, \"Invalid list index\")\n")
                .append("    return index\nend\n")
                .append("local function _cl_item(list, index, expected)\n")
                .append("    local value = list[_cl_index(list, index)]\n")
                .append("    assert(type(value) == expected, \"Unexpected list item type: \" .. type(value))\n")
                .append("    return value\nend\n");
    }

    private static String listAccess(Node node) {
        return "_cl_list(" + quoteLua(node.text) + ")";
    }

    private static String listRead(Node node, String index) {
        String type = node.kind.dataOutputType == ValueType.TEXT ? "string"
                : node.kind.dataOutputType.name().toLowerCase(java.util.Locale.ROOT);
        return "_cl_item(" + listAccess(node) + ", " + index + ", " + quoteLua(type) + ")";
    }

    private void emitTable(StringBuilder code, DataExpressions expressions, Node action, String indent) {
        String list = listAccess(action);
        Kind family = action.kind.catalogKind();
        if (family == Kind.TABLE_CREATE) {
            code.append(indent).append("_cl_lists[").append(quoteLua(action.text)).append("] = {}\n");
        } else if (family == Kind.TABLE_APPEND_NUMBER) {
            String value = expressions.input(action, 0);
            code.append(indent).append("table.insert(").append(list).append(", ").append(value).append(")\n");
        } else if (family == Kind.TABLE_SET_NUMBER) {
            String index = expressions.input(action, 0);
            String value = expressions.input(action, 1);
            code.append(indent).append(list).append("[_cl_index(").append(list).append(", ")
                    .append(index).append(")] = ").append(value).append('\n');
        } else if (family == Kind.TABLE_REMOVE) {
            String index = expressions.input(action, 0);
            code.append(indent).append("table.remove(").append(list).append(", _cl_index(")
                    .append(list).append(", ").append(index).append("))\n");
        }
    }

    /** Resource creation is explicit and idempotent per name for the game's lifetime. */
    private void emitMedia(StringBuilder code, DataExpressions expressions, Node action, String indent) {
        Kind kind = action.kind;
        String key = (kind.category == Category.IMAGES ? "image:" : "audio:") + action.text;
        String access = "_cl_media[" + quoteLua(key) + "]";
        if (kind.isMediaLoad()) {
            String path = expressions.input(action, 0);
            String argument = kind == Kind.AUDIO_LOAD
                    ? ", (" + expressions.input(action, 1) + ") and \"stream\" or \"static\"" : "";
            code.append(indent).append("if not ").append(access).append(" then\n")
                    .append(indent).append("    ").append(access).append(" = ")
                    .append(kind.title).append('(').append(path).append(argument).append(")\n")
                    .append(indent).append("end\n");
            return;
        }
        String resource = "assert(" + access + ", " + quoteLua("Resource not loaded: " + key) + ")";
        if (kind == Kind.IMAGE_DRAW) {
            String x = expressions.input(action, 0);
            String y = expressions.input(action, 1);
            String angle = expressions.input(action, 2);
            String scale = expressions.input(action, 3);
            code.append(indent).append("love.graphics.draw(").append(resource).append(", ")
                    .append(x).append(", ").append(y).append(", math.rad(").append(angle)
                    .append("), ").append(scale).append(")\n");
        } else {
            String argument = "";
            if (kind == Kind.AUDIO_LOOP) argument = expressions.input(action, 0);
            else if (kind == Kind.AUDIO_VOLUME)
                argument = "math.max(0, math.min(1, " + expressions.input(action, 0) + "))";
            code.append(indent).append(resource).append(':').append(kind.title)
                    .append('(').append(argument).append(")\n");
        }
    }

    private static String variableAccess(Node node) {
        // Separate type namespaces; names are data, never raw Lua identifiers.
        String type = node.kind.variableType().name().toLowerCase(java.util.Locale.ROOT);
        int dot = node.text.indexOf('.');
        if (dot >= 0) {
            String field = quoteLua(node.text.substring(dot + 1));
            String expected = type.equals("text") ? "string" : type;
            return "_cl_record(" + quoteLua(node.text.substring(0, dot)) + ", " + field
                    + ", " + quoteLua(expected) + ")[" + field + "]";
        }
        String key = type + ":" + node.text;
        return "_cl_variables[" + quoteLua(key) + "]";
    }

    private static String externalAccess(String reference) {
        int colon = reference.indexOf(':');
        StringBuilder access = new StringBuilder(colon < 0 ? "_G"
                : "require(" + quoteLua(reference.substring(0, colon)) + ")");
        for (String field : reference.substring(colon + 1).split("\\."))
            access.append('[').append(quoteLua(field)).append(']');
        return access.toString();
    }

    // Emit reachable calculations in dependency order, reusing them until a variable write or external call.
    // A single local table avoids exponential expression expansion and Lua's local limit.
    private final class DataExpressions {
        final StringBuilder code;
        final boolean lazy = usesLazyExpressions();
        final boolean[] emitted = new boolean[nodes.size()];
        boolean tableCreated;
        String indent;
        DataExpressions(StringBuilder code, String indent) { this.code = code; this.indent = indent; }

        String input(Node node, int port) {
            Node source = node.sources[port];
            if (source != null) return output(source);
            return literalLua(node.kind.inputAt(port).type, node.inputText(port));
        }

        /** Declare the value cache here, before a loop that clears it each pass. */
        void ensureTable() {
            if (tableCreated) return;
            code.append(indent).append(lazy ? "local _cl_calc = { values = {}, ready = {} }\n"
                    : "local _cl_values = {}\n");
            tableCreated = true;
        }

        void invalidate() {
            if (lazy) {
                // Evaluator declarations survive a cache reset.
                if (tableCreated) code.append(indent).append("_cl_calc.values, _cl_calc.ready = {}, {}\n");
            } else java.util.Arrays.fill(emitted, false);
        }

        String output(Node node) {
            if (node.kind == Kind.UPDATE) return "dt";
            if (node.kind.isScopedValue()) return node.kind.scopedValue;
            if (node.kind.isVariable()) {
                ValueType type = node.kind.variableType();
                return "(" + variableAccess(node) + " or " + literalLua(type, defaultValue(type)) + ")";
            }
            if (node.kind.isExternal() && !node.kind.callResult) return externalAccess(node.text);
            if (node.kind.category == Category.GRAPHICS) return node.kind.title + "()";
            if (node.kind == Kind.TABLE_LENGTH) return "(#" + listAccess(node) + ")";
            if (node.kind.isPhysics() && node.kind != Kind.PHYSICS_TOUCHING) {
                String value = bodyAccess(node) + ":" + node.kind.title + "()";
                return node.kind == Kind.PHYSICS_ANGLE ? "math.deg(" + value + ")" : value;
            }
            if (node.kind.isExpression()) return "(" + node.text.trim() + ")";
            if (node.kind.operator == null && node.kind.luaFunction == null && !node.kind.callResult
                    && !node.kind.isCalculatedRead())
                return literalLua(node.kind.parameterType, node.text);
            int index = nodes.indexOf(node);
            if (lazy) return lazyOutput(node, index);
            String name = "_cl_values[" + (index + 1) + "]";
            if (!emitted[index]) {
                String left = node.kind.inputCount() > 0 ? input(node, 0) : null;
                String right = node.kind.inputCount() == 2 ? input(node, 1) : null;
                if (!tableCreated) {
                    code.append(indent).append("local _cl_values = {}\n");
                    tableCreated = true;
                }
                code.append(indent).append(name).append(" = ");
                code.append(expression(node, left, right));
                code.append('\n');
                checkSourceLength(code);
                emitted[index] = true;
            }
            return name;
        }

        /** The Lua expression for a computed value: operator, function call or external call. */
        private String expression(Node node, String left, String right) {
            Kind kind = node.kind;
            if (kind.isTableRead()) return listRead(node, left);
            if (kind == Kind.PHYSICS_TOUCHING) return physicsRead(node, left);
            if (kind == Kind.NOT) return "not (" + left + ")";
            if (kind.luaFunction != null || kind.callResult) {
                StringBuilder call = new StringBuilder(kind.callResult ? externalAccess(node.text) : kind.luaFunction);
                call.append('(');
                for (int port = 0; port < kind.inputCount(); port++) {
                    if (port > 0) call.append(", ");
                    call.append(input(node, port));
                }
                return call.append(')').toString();
            }
            if (right == null) return kind.operator + " (" + left + ")";
            return "(" + left + ") " + kind.operator + " (" + right + ")";
        }

        /** Declare each operator once; Lua invokes its dependencies only when needed. */
        private String lazyOutput(Node node, int index) {
            String key = "[" + (index + 1) + "]";
            String function = "_cl_calc" + key;
            if (!emitted[index]) {
                if (!tableCreated) {
                    code.append(indent).append("local _cl_calc = { values = {}, ready = {} }\n");
                    tableCreated = true;
                }
                // Recursive calls emit declarations, not evaluations.
                String left = node.kind.inputCount() > 0 ? input(node, 0) : null;
                String right = node.kind.inputCount() == 2 ? input(node, 1) : null;
                code.append(indent).append(function).append(" = function()\n")
                        .append(indent).append("    if not _cl_calc.ready").append(key).append(" then\n")
                        .append(indent).append("        _cl_calc.values").append(key).append(" = ");
                code.append(expression(node, left, right));
                code.append('\n').append(indent).append("        _cl_calc.ready").append(key).append(" = true\n")
                        .append(indent).append("    end\n")
                        .append(indent).append("    return _cl_calc.values").append(key).append('\n')
                        .append(indent).append("end\n");
                checkSourceLength(code);
                emitted[index] = true;
            }
            return function + "()";
        }
    }

    private static String literalLua(ValueType type, String value) {
        return type == ValueType.TEXT || type == ValueType.ANY ? quoteLua(value) : value;
    }

    /** Lua 5.1/LuaJIT short-string literal; never interpret parameters as code. */
    private static String quoteLua(String value) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (ch < 32 || ch == 127) {
                        out.append('\\').append((char) ('0' + ch / 100))
                                .append((char) ('0' + ch / 10 % 10)).append((char) ('0' + ch % 10));
                    } else out.append(ch);
            }
        }
        return out.append('"').toString();
    }

    void disconnect(Node from) { disconnect(from, 0); }

    void disconnect(Node from, int port) {
        if (nodes.contains(from) && port >= 0 && port < from.kind.executionOutputCount()
                && from.executionTarget(port) != null) {
            from.setExecutionTarget(port, null);
            codeChanged();
        }
    }

    void remove(Node node) {
        if (!nodes.contains(node)) return;
        disconnectDataOutput(node);
        nodes.remove(node);
        for (Node n : nodes)
            for (int port = 0; port < n.kind.executionOutputCount(); port++)
                if (n.executionTarget(port) == node) n.setExecutionTarget(port, null);
        for (int port = 0; port < node.kind.executionOutputCount(); port++)
            node.setExecutionTarget(port, null);
        java.util.Arrays.fill(node.sources, null);
        codeChanged();
    }
}
