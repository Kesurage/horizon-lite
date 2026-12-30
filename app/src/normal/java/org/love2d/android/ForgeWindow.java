/*
 * horizons-lite — LoveForge window.
 *
 * A separate, full-screen visual editor (the GDevelop-style mode): scenes
 * hold draggable objects with properties, and every scene is saved as a
 * plain Lua table the game can require() and draw. It is deliberately a
 * window of its own — opening it never changes the text editor or the game.
 *
 * Based on the CodeLove editor (GPL-3.0), part of horizons-lite.
 */

package org.love2d.android;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Full-screen LoveForge scene editor, kept apart from the text editor. */
final class ForgeWindow {
    /** Project access the window needs (SAF or a plain folder). */
    interface Storage {
        String read(String rel);
        boolean write(String rel, String text);
        /** Scene names found under forge/, without the .lua suffix. */
        List<String> listScenes();
        /** Decodes a project image, or null when it cannot be read. */
        Bitmap image(String rel);
        /** Makes sure lib/horizons/forge.lua exists in the project. */
        boolean ensureRuntime();
    }

    interface CloseListener {
        void closed();
    }

    /** Minimal callbacks (java.util.function needs API 24; minSdk is 23). */
    private interface FlagToggle {
        void set(boolean value);
    }

    private interface IntChange {
        void set(int value);
    }

    private static final String[] PALETTE = {
        "7AA2F7", "A78BFA", "5EEAD4", "F0C674", "FF7B8A", "9CA3AF", "8BD17C", "F2994A",
    };

    private final Activity activity;
    private final RelativeLayout root;
    private final Storage storage;
    private final FrameLayout panel;
    private final LinearLayout column;
    private final LinearLayout body;
    private final TextView sceneLabel;
    private TextView status;
    private final LinearLayout objectStrip;
    private final LinearLayout properties;
    private EditText[] numberFields;
    private EditText nameInput;
    private EditText imageInput;
    private EditText layerInput;
    private TextView colorSwatch;
    private ForgeCanvas canvas;
    private ForgeScene scene;
    private String sceneName = "scene1";
    private CloseListener closeListener;
    private boolean visible;

    private final ForgeCanvas.Host canvasHost = new ForgeCanvas.Host() {
        @Override public ForgeScene scene() { return scene; }

        @Override public ForgeScene.Entity selected() {
            return selectedEntity;
        }

        @Override public void select(ForgeScene.Entity entity) {
            selectedEntity = entity;
            refreshProperties();
            refreshStrip();
        }

        @Override public void changed() {
            refreshProperties();
        }

        @Override public Bitmap image(String path) {
            return storage.image(path);
        }
    };

    private ForgeScene.Entity selectedEntity;

    ForgeWindow(Activity activity, RelativeLayout root, Storage storage) {
        this.activity = activity;
        this.root = root;
        this.storage = storage;

        panel = new FrameLayout(activity);
        panel.setBackgroundColor(Workspace.COLOR_PANEL);
        panel.setElevation(dp(16));
        panel.setVisibility(View.GONE);
        panel.setClickable(true);

        column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        panel.addView(column, new FrameLayout.LayoutParams(-1, -1));

        // ---- top bar: title, scene, actions --------------------------------
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10), dp(6), dp(6), dp(6));
        bar.setBackgroundColor(Workspace.SHEET_CONTROL_TOP);

        TextView title = label("LOVEFORGE", 12, Workspace.COLOR_TEXT,
            Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        bar.addView(title, new LinearLayout.LayoutParams(-2, -2));
        sceneLabel = label("", 11, Workspace.COLOR_FOLDER, Typeface.MONOSPACE);
        LinearLayout.LayoutParams sceneLp = new LinearLayout.LayoutParams(0, -2, 1f);
        sceneLp.leftMargin = dp(8);
        bar.addView(sceneLabel, sceneLp);

        bar.addView(action("SCENES", v -> showSceneChooser()), new LinearLayout.LayoutParams(-2, -2));
        bar.addView(action("+ OBJECT", v -> addEntity()), new LinearLayout.LayoutParams(-2, -2));
        bar.addView(action("SAVE", v -> save()), new LinearLayout.LayoutParams(-2, -2));
        bar.addView(action("\u2715", v -> hide()), new LinearLayout.LayoutParams(-2, -2));
        column.addView(bar, new LinearLayout.LayoutParams(-1, dp(46)));

        // ---- body: canvas + objects + properties (adaptive) ---------------
        body = new LinearLayout(activity);
        column.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));

        objectStrip = new LinearLayout(activity);
        objectStrip.setOrientation(LinearLayout.HORIZONTAL);
        objectStrip.setGravity(Gravity.CENTER_VERTICAL);
        objectStrip.setPadding(dp(6), dp(2), dp(6), dp(2));

        properties = new LinearLayout(activity);
        properties.setOrientation(LinearLayout.VERTICAL);
        properties.setPadding(dp(10), dp(6), dp(10), dp(10));

        buildBody();
        loadScene(sceneName);
    }

    private void buildBody() {
        body.removeAllViews();
        boolean landscape = activity.getResources().getConfiguration().orientation
            == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        canvas = new ForgeCanvas(activity, canvasHost);

        ScrollView propertyScroll = new ScrollView(activity);
        propertyScroll.addView(properties, new FrameLayout.LayoutParams(-1, -2));
        propertyScroll.setBackgroundColor(Workspace.SHEET_CONTROL_TOP);

        HorizontalScrollView stripScroll = new HorizontalScrollView(activity);
        stripScroll.setHorizontalScrollBarEnabled(false);
        stripScroll.addView(objectStrip, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        stripScroll.setBackgroundColor(Workspace.SHEET_CONTROL_TOP);

        if (landscape) {
            body.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout side = new LinearLayout(activity);
            side.setOrientation(LinearLayout.VERTICAL);
            side.addView(stripScroll, new LinearLayout.LayoutParams(-1, dp(40)));
            side.addView(propertyScroll, new LinearLayout.LayoutParams(-1, 0, 1f));
            body.addView(side, new LinearLayout.LayoutParams(dp(250), -1));
            body.addView(canvas, new LinearLayout.LayoutParams(0, -1, 1f));
        } else {
            body.setOrientation(LinearLayout.VERTICAL);
            body.addView(canvas, new LinearLayout.LayoutParams(-1, 0, 1f));
            body.addView(stripScroll, new LinearLayout.LayoutParams(-1, dp(40)));
            body.addView(propertyScroll, new LinearLayout.LayoutParams(-1, dp(216)));
        }
    }

    // -------------------------------------------------------------- lifecycle

    void setCloseListener(CloseListener listener) {
        this.closeListener = listener;
    }

    void show() {
        if (panel.getParent() == null) {
            root.addView(panel, new RelativeLayout.LayoutParams(-1, -1));
        }
        // orientation may have changed since the last show()
        boolean landscape = activity.getResources().getConfiguration().orientation
            == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        boolean builtLandscape = body.getOrientation() == LinearLayout.HORIZONTAL;
        if (landscape != builtLandscape) buildBody();
        panel.setVisibility(View.VISIBLE);
        panel.bringToFront();
        visible = true;
        hideKeyboard();
    }

    void hide() {
        panel.setVisibility(View.GONE);
        visible = false;
        if (closeListener != null) closeListener.closed();
    }

    boolean isVisible() {
        return visible;
    }

    // ---------------------------------------------------------------- scenes

    private void loadScene(String name) {
        sceneName = name;
        String lua = storage.read("forge/" + name + ".lua");
        scene = ForgeScene.parse(lua, name);
        selectedEntity = null;
        sceneLabel.setText(name + ".lua");
        refreshStrip();
        refreshProperties();
        if (canvas != null) {
            canvas.resetView();
            canvas.invalidateImages();
            canvas.invalidate();
        }
    }

    private void showSceneChooser() {
        List<String> scenes = new ArrayList<>(storage.listScenes());
        if (!scenes.contains(sceneName)) scenes.add(0, sceneName);
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable background = new GradientDrawable();
        background.setColor(Workspace.COLOR_PANEL);
        background.setCornerRadius(dp(14));
        background.setStroke(dp(1), Workspace.COLOR_BORDER);
        list.setBackground(background);
        list.addView(label("SCENES", 13, Workspace.COLOR_TEXT,
            Typeface.create(Typeface.DEFAULT, Typeface.BOLD)),
            new LinearLayout.LayoutParams(-2, -2));
        for (String scene : scenes) {
            TextView row = label(scene + ".lua", 13, Workspace.COLOR_TEXT, Typeface.MONOSPACE);
            row.setPadding(0, dp(10), 0, dp(10));
            row.setOnClickListener(v -> {
                dialog.dismiss();
                loadScene(scene);
            });
            list.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        TextView create = label("+ NEW SCENE", 12, Workspace.SHEET_GOLD,
            Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        create.setPadding(0, dp(10), 0, dp(4));
        create.setOnClickListener(v -> {
            dialog.dismiss();
            int index = scenes.size() + 1;
            String name = "scene" + index;
            while (scenes.contains(name)) name = "scene" + (++index);
            storage.write("forge/" + name + ".lua", emptyScene(name));
            loadScene(name);
        });
        list.addView(create, new LinearLayout.LayoutParams(-1, -2));
        dialog.setContentView(list);
        dialog.show();
    }

    private static String emptyScene(String name) {
        return "-- LoveForge scene (horizons-lite)\n"
            + "-- Draw with: local forge = require(\"lib.horizons.forge\"); forge.draw(scene)\n"
            + "return {\n\tname = \"" + name + "\",\n\tentities = {\n\t},\n}\n";
    }

    private void save() {
        if (scene == null) return;
        if (!storage.write("forge/" + sceneName + ".lua", scene.toLua())) {
            CodeLoveNotice.error(activity, "Could not write forge/" + sceneName + ".lua");
            return;
        }
        storage.ensureRuntime();
        CodeLoveNotice.show(activity, "Saved forge/" + sceneName + ".lua");
    }

    // --------------------------------------------------------------- entities

    private void addEntity() {
        if (scene == null) return;
        ForgeScene.Entity entity = scene.addEntity(ForgeScene.TYPE_RECT);
        entity.x = 80f;
        entity.y = 60f;
        selectedEntity = entity;
        refreshStrip();
        refreshProperties();
        if (canvas != null) canvas.invalidate();
    }

    private void duplicateSelected() {
        if (scene == null || selectedEntity == null) return;
        ForgeScene.Entity copy = selectedEntity.copy();
        copy.name = copy.name + "_copy";
        copy.x += 24f;
        copy.y += 24f;
        scene.entities.add(copy);
        scene.markEntitiesChanged();
        selectedEntity = copy;
        refreshStrip();
        refreshProperties();
        if (canvas != null) canvas.invalidate();
    }

    private void deleteSelected() {
        if (scene == null || selectedEntity == null) return;
        scene.entities.remove(selectedEntity);
        scene.markEntitiesChanged();
        selectedEntity = null;
        refreshStrip();
        refreshProperties();
        if (canvas != null) canvas.invalidate();
    }

    // -------------------------------------------------------------------- ui

    private void refreshStrip() {
        objectStrip.removeAllViews();
        if (scene == null) return;
        for (ForgeScene.Entity entity : scene.entities) {
            TextView chip = label(entity.name, 11,
                entity == selectedEntity ? Workspace.COLOR_TEXT : Workspace.COLOR_MUTED,
                Typeface.MONOSPACE);
            chip.setPadding(dp(10), dp(4), dp(10), dp(4));
            chip.setBackground(round(entity == selectedEntity
                ? Workspace.actionBackground(Workspace.COLOR_FOLDER) : Workspace.COLOR_FIELD));
            chip.setOnClickListener(v -> {
                selectedEntity = entity;
                refreshStrip();
                refreshProperties();
                if (canvas != null) canvas.invalidate();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(6);
            objectStrip.addView(chip, lp);
        }
        if (scene.entities.isEmpty()) {
            objectStrip.addView(label("no objects — tap + OBJECT", 10,
                Workspace.COLOR_MUTED, Typeface.MONOSPACE),
                new LinearLayout.LayoutParams(-2, -2));
        }
    }

    private void refreshProperties() {
        properties.removeAllViews();
        appendSceneSettings();
        properties.addView(label("PROPERTIES", 10, Workspace.COLOR_MUTED,
            Typeface.create(Typeface.DEFAULT, Typeface.BOLD)),
            new LinearLayout.LayoutParams(-2, -2));
        ForgeScene.Entity entity = selectedEntity;
        if (entity == null) {
            properties.addView(label("Select an object on the canvas.", 11,
                Workspace.COLOR_MUTED, Typeface.MONOSPACE),
                new LinearLayout.LayoutParams(-2, -2));
            return;
        }

        properties.addView(label("NAME", 9, Workspace.COLOR_MUTED, Typeface.create(Typeface.DEFAULT, Typeface.BOLD)),
            new LinearLayout.LayoutParams(-2, -2));
        nameInput = input(entity.name, false);
        nameInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                entity.name = s.toString();
                refreshStrip();
                if (canvas != null) canvas.invalidate();
            }
        });
        properties.addView(nameInput, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout types = new LinearLayout(activity);
        types.setOrientation(LinearLayout.HORIZONTAL);
        types.addView(typeButton("RECT", entity, ForgeScene.TYPE_RECT),
            new LinearLayout.LayoutParams(0, -2, 1f));
        types.addView(typeButton("CIRCLE", entity, ForgeScene.TYPE_CIRCLE),
            new LinearLayout.LayoutParams(0, -2, 1f));
        types.addView(typeButton("IMAGE", entity, ForgeScene.TYPE_IMAGE),
            new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams typesLp = new LinearLayout.LayoutParams(-1, -2);
        typesLp.topMargin = dp(6);
        properties.addView(types, typesLp);

        String[] labels = {"X", "Y", "W", "H", "ROT", "SX", "SY"};
        float[] values = {entity.x, entity.y, entity.w, entity.h,
            entity.rotation, entity.sx, entity.sy};
        numberFields = new EditText[labels.length];
        LinearLayout grid = new LinearLayout(activity);
        grid.setOrientation(LinearLayout.VERTICAL);
        for (int row = 0; row < labels.length; row += 2) {
            LinearLayout line = new LinearLayout(activity);
            line.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 2 && row + col < labels.length; col++) {
                final int index = row + col;
                LinearLayout cell = new LinearLayout(activity);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.addView(label(labels[index], 9, Workspace.COLOR_MUTED, Typeface.create(Typeface.DEFAULT, Typeface.BOLD)),
                    new LinearLayout.LayoutParams(-2, -2));
                numberFields[index] = input(number(values[index]), true);
                numberFields[index].addTextChangedListener(new android.text.TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                    @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                    @Override public void afterTextChanged(android.text.Editable s) {
                        applyNumber(index, s.toString());
                    }
                });
                cell.addView(numberFields[index], new LinearLayout.LayoutParams(-1, -2));
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(0, -2, 1f);
                cellLp.rightMargin = col == 0 ? dp(6) : 0;
                line.addView(cell, cellLp);
            }
            grid.addView(line, new LinearLayout.LayoutParams(-1, -2));
        }
        LinearLayout.LayoutParams gridLp = new LinearLayout.LayoutParams(-1, -2);
        gridLp.topMargin = dp(6);
        properties.addView(grid, gridLp);

        LinearLayout extra = new LinearLayout(activity);
        extra.setOrientation(LinearLayout.HORIZONTAL);
        extra.setGravity(Gravity.CENTER_VERTICAL);
        extra.addView(label("COLOR", 9, Workspace.COLOR_MUTED, Typeface.create(Typeface.DEFAULT, Typeface.BOLD)),
            new LinearLayout.LayoutParams(-2, -2));
        colorSwatch = new TextView(activity);
        colorSwatch.setText(" " + entity.color + " ");
        colorSwatch.setTextSize(10);
        colorSwatch.setTypeface(Typeface.MONOSPACE);
        colorSwatch.setTextColor(Workspace.COLOR_TEXT);
        colorSwatch.setPadding(dp(8), dp(6), dp(8), dp(6));
        colorSwatch.setBackground(round(parseColor(entity.color)));
        colorSwatch.setOnClickListener(v -> {
            int at = 0;
            for (int i = 0; i < PALETTE.length; i++) {
                if (PALETTE[i].equals(entity.color)) at = i;
            }
            entity.color = PALETTE[(at + 1) % PALETTE.length];
            refreshProperties();
            if (canvas != null) canvas.invalidate();
        });
        LinearLayout.LayoutParams swatchLp = new LinearLayout.LayoutParams(-2, -2);
        swatchLp.leftMargin = dp(6);
        extra.addView(colorSwatch, swatchLp);

        extra.addView(label("LAYER", 9, Workspace.COLOR_MUTED, Typeface.create(Typeface.DEFAULT, Typeface.BOLD)),
            new LinearLayout.LayoutParams(-2, -2));
        layerInput = input(Integer.toString(entity.layer), true);
        layerInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                try {
                    entity.layer = Integer.parseInt(s.toString().trim());
                    if (scene != null) scene.markEntitiesChanged();
                } catch (NumberFormatException ignored) { }
            }
        });
        LinearLayout.LayoutParams layerLp = new LinearLayout.LayoutParams(dp(64), -2);
        layerLp.leftMargin = dp(6);
        extra.addView(layerInput, layerLp);
        LinearLayout.LayoutParams extraLp = new LinearLayout.LayoutParams(-1, -2);
        extraLp.topMargin = dp(6);
        properties.addView(extra, extraLp);

        // gameplay flags (LoveForge-style)
        LinearLayout flags = new LinearLayout(activity);
        flags.setOrientation(LinearLayout.HORIZONTAL);
        flags.addView(flagButton("SOLID", entity.solid, value -> entity.solid = value),
            new LinearLayout.LayoutParams(0, -2, 1f));
        flags.addView(flagButton("VISIBLE", entity.visible, value -> {
            entity.visible = value;
            if (canvas != null) canvas.invalidate();
        }), new LinearLayout.LayoutParams(0, -2, 1f));
        flags.addView(flagButton("LOCKED", entity.locked, value -> entity.locked = value),
            new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams flagsLp = new LinearLayout.LayoutParams(-1, -2);
        flagsLp.topMargin = dp(6);
        properties.addView(flags, flagsLp);

        properties.addView(label("TAG", 9, Workspace.COLOR_MUTED, Typeface.create(Typeface.DEFAULT, Typeface.BOLD)),
            new LinearLayout.LayoutParams(-2, -2));
        EditText tagInput = input(entity.tag, false);
        tagInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                entity.tag = s.toString().trim();
            }
        });
        properties.addView(tagInput, new LinearLayout.LayoutParams(-1, -2));

        // LoveForge-style behavior (bob / spin / patrol / draggable)
        LinearLayout behaviorRow = new LinearLayout(activity);
        behaviorRow.setOrientation(LinearLayout.HORIZONTAL);
        behaviorRow.setGravity(Gravity.CENTER_VERTICAL);
        final String[] behaviors = {"", "bob", "spin", "patrol", "draggable"};
        TextView behavior = action(entity.behavior.isEmpty()
            ? "BEHAVIOR none" : "BEHAVIOR " + entity.behavior, v -> {
            int at = 0;
            for (int i = 0; i < behaviors.length; i++) {
                if (behaviors[i].equals(entity.behavior)) at = i;
            }
            entity.behavior = behaviors[(at + 1) % behaviors.length];
            refreshProperties();
        });
        behaviorRow.addView(behavior, new LinearLayout.LayoutParams(-2, -2));
        behaviorRow.addView(numberCell("AMOUNT", (int) entity.behaviorAmount, value ->
            entity.behaviorAmount = value), new LinearLayout.LayoutParams(0, -2, 1f));
        behaviorRow.addView(numberCell("SPEED", (int) entity.behaviorSpeed, value ->
            entity.behaviorSpeed = value), new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams behaviorLp = new LinearLayout.LayoutParams(-1, -2);
        behaviorLp.topMargin = dp(6);
        properties.addView(behaviorRow, behaviorLp);

        properties.addView(label("IMAGE (project path, e.g. assets/hero.png)", 9,
            Workspace.COLOR_MUTED, Typeface.create(Typeface.DEFAULT, Typeface.BOLD)), new LinearLayout.LayoutParams(-2, -2));
        imageInput = input(entity.image, false);
        imageInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                entity.image = s.toString().trim();
                if (canvas != null) {
                    canvas.invalidateImages();
                    canvas.invalidate();
                }
            }
        });
        properties.addView(imageInput, new LinearLayout.LayoutParams(-1, -2));

        if (ForgeScene.TYPE_IMAGE.equals(entity.type)) {
            properties.addView(label("ANIMATION (spritesheet)", 9,
                Workspace.COLOR_MUTED, Typeface.create(Typeface.DEFAULT, Typeface.BOLD)),
                new LinearLayout.LayoutParams(-2, -2));
            LinearLayout animation = new LinearLayout(activity);
            animation.setOrientation(LinearLayout.HORIZONTAL);
            animation.addView(numberCell("FRAMES", entity.frames, value -> {
                entity.frames = Math.max(1, value);
                if (entity.frames > 1) {
                    if (entity.frameWidth <= 0) entity.frameWidth = (int) entity.w;
                    if (entity.frameHeight <= 0) entity.frameHeight = (int) entity.h;
                }
            }), new LinearLayout.LayoutParams(0, -2, 1f));
            animation.addView(numberCell("FPS", entity.fps, value ->
                entity.fps = Math.max(1, value)), new LinearLayout.LayoutParams(0, -2, 1f));
            animation.addView(numberCell("LOOP", entity.loop ? 1 : 0, value -> {
                entity.loop = value != 0;
            }), new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams animationLp = new LinearLayout.LayoutParams(-1, -2);
            animationLp.topMargin = dp(4);
            properties.addView(animation, animationLp);
        }

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.addView(action("DUPLICATE", v -> duplicateSelected()),
            new LinearLayout.LayoutParams(0, -2, 1f));
        actions.addView(action("DELETE", v -> deleteSelected()),
            new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(-1, -2);
        actionsLp.topMargin = dp(8);
        properties.addView(actions, actionsLp);

        status = label("", 9, Workspace.COLOR_MUTED, Typeface.MONOSPACE);
        properties.addView(status, new LinearLayout.LayoutParams(-2, -2));
    }

    /** Scene-level controls: background, darkness, grid snap. */
    private void appendSceneSettings() {
        ForgeScene scene = this.scene;
        if (scene == null) return;
        properties.addView(label("SCENE", 10, Workspace.COLOR_MUTED,
            Typeface.create(Typeface.DEFAULT, Typeface.BOLD)),
            new LinearLayout.LayoutParams(-2, -2));

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView background = action("BG", v -> {
            String[] choices = {"", "0B0E14", "101418", "1B1E2A", "F3F5F9", "2B3A42", "3B2B42"};
            int at = 0;
            for (int i = 0; i < choices.length; i++) {
                if (choices[i].equals(scene.background)) at = i;
            }
            scene.background = choices[(at + 1) % choices.length];
            refreshProperties();
            if (canvas != null) canvas.invalidate();
        });
        background.setText(scene.background.isEmpty() ? "BG default"
            : "BG " + scene.background);
        row.addView(background, new LinearLayout.LayoutParams(-2, -2));

        TextView darkness = action("DARK " + String.format(Locale.US, "%.2f", scene.darkness),
            v -> {
                scene.darkness = scene.darkness >= 0.8f ? 0f : scene.darkness + 0.2f;
                refreshProperties();
                if (canvas != null) canvas.invalidate();
            });
        row.addView(darkness, new LinearLayout.LayoutParams(-2, -2));

        TextView snap = action("SNAP " + (scene.snap <= 0 ? "off" : Integer.toString(scene.snap)),
            v -> {
                int[] steps = {16, 8, 32, 0};
                int at = 0;
                for (int i = 0; i < steps.length; i++) {
                    if (steps[i] == scene.snap) at = i;
                }
                scene.snap = steps[(at + 1) % steps.length];
                refreshProperties();
            });
        row.addView(snap, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.topMargin = dp(4);
        properties.addView(row, rowLp);
    }

    private TextView flagButton(String label, boolean value, FlagToggle toggle) {
        TextView button = action(label, v -> {
            toggle.set(!value);
            refreshProperties();
            if (canvas != null) canvas.invalidate();
        });
        button.setBackground(round(value
            ? Workspace.actionBackground(Workspace.COLOR_FOLDER) : Workspace.COLOR_FIELD));
        button.setTextColor(value
            ? Workspace.actionText(Workspace.COLOR_FOLDER) : Workspace.COLOR_MUTED);
        return button;
    }

    private LinearLayout numberCell(String label, int value, IntChange change) {
        LinearLayout cell = new LinearLayout(activity);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.addView(label(label, 9, Workspace.COLOR_MUTED, Typeface.create(Typeface.DEFAULT, Typeface.BOLD)),
            new LinearLayout.LayoutParams(-2, -2));
        EditText field = input(Integer.toString(value), true);
        field.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                try {
                    change.set(Integer.parseInt(s.toString().trim()));
                } catch (NumberFormatException ignored) { }
            }
        });
        cell.addView(field, new LinearLayout.LayoutParams(-1, -2));
        return cell;
    }

    private TextView typeButton(String label, ForgeScene.Entity entity, String type) {
        TextView button = action(label, v -> {
            entity.type = type;
            refreshProperties();
            if (canvas != null) canvas.invalidate();
        });
        button.setBackground(round(type.equals(entity.type)
            ? Workspace.actionBackground(Workspace.COLOR_FOLDER) : Workspace.COLOR_FIELD));
        button.setTextColor(type.equals(entity.type)
            ? Workspace.actionText(Workspace.COLOR_FOLDER) : Workspace.COLOR_MUTED);
        return button;
    }

    private void applyNumber(int index, String raw) {
        ForgeScene.Entity entity = selectedEntity;
        if (entity == null) return;
        float value;
        try {
            value = Float.parseFloat(raw.trim());
        } catch (NumberFormatException error) {
            return;
        }
        switch (index) {
            case 0: entity.x = value; break;
            case 1: entity.y = value; break;
            case 2: entity.w = Math.max(1f, value); break;
            case 3: entity.h = Math.max(1f, value); break;
            case 4: entity.rotation = value; break;
            case 5: entity.sx = value; break;
            case 6: entity.sy = value; break;
            default: break;
        }
        if (canvas != null) canvas.invalidate();
    }

    // ------------------------------------------------------------- widgets

    private EditText input(String value, boolean numeric) {
        EditText field = new EditText(activity);
        field.setText(value);
        field.setTextSize(11);
        field.setTypeface(Typeface.MONOSPACE);
        field.setTextColor(Workspace.COLOR_TEXT);
        field.setHintTextColor(Workspace.COLOR_MUTED);
        field.setSingleLine(true);
        field.setPadding(dp(6), dp(4), dp(6), dp(4));
        field.setBackground(round(Workspace.SHEET_PANEL_TOP));
        if (numeric) {
            field.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_FLAG_DECIMAL
                | InputType.TYPE_NUMBER_FLAG_SIGNED);
        }
        return field;
    }

    private TextView action(String label, View.OnClickListener click) {
        TextView button = new TextView(activity);
        button.setText(label);
        button.setTextSize(9);
        button.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        button.setTextColor(Workspace.COLOR_TEXT);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(8), dp(6), dp(8), dp(6));
        button.setBackground(round(Workspace.COLOR_FIELD));
        HorizonsKit.hudPress(button);
        button.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = dp(4);
        button.setLayoutParams(lp);
        return button;
    }

    private TextView label(String value, int sizeSp, int color, Typeface typeface) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        view.setTypeface(typeface);
        return view;
    }

    private GradientDrawable round(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(8));
        return drawable;
    }

    private static int parseColor(String hex) {
        try {
            return Color.parseColor("#" + hex);
        } catch (IllegalArgumentException error) {
            return Workspace.COLOR_FOLDER;
        }
    }

    private static String number(float value) {
        if (value == Math.rint(value) && !Float.isInfinite(value)) {
            return Integer.toString((int) value);
        }
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private void hideKeyboard() {
        View focused = panel.findFocus();
        if (focused == null) return;
        InputMethodManager imm = (InputMethodManager)
            activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(focused.getWindowToken(), 0);
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
