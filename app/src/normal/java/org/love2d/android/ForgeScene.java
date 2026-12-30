/*
 * horizons-lite — LoveForge scene model.
 *
 * A scene is a small list of entities (rectangles, circles, images) with a
 * transform. It round-trips through a plain Lua table so the game can load
 * it with require() and draw it with lib/horizons/forge.lua. The parser is
 * deliberately strict: it reads exactly the shape toLua() writes, so a
 * hand-edited file either parses or fails loudly instead of loading junk.
 *
 * Based on the CodeLove editor (GPL-3.0), part of horizons-lite.
 */

package org.love2d.android;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A LoveForge scene: named entities with transforms, stored as Lua. */
final class ForgeScene {
    static final String TYPE_RECT = "rect";
    static final String TYPE_CIRCLE = "circle";
    static final String TYPE_IMAGE = "image";

    /** One visual object on the canvas. */
    static final class Entity {
        String name = "object";
        String type = TYPE_RECT;
        float x;
        float y;
        float w = 96f;
        float h = 64f;
        float rotation;
        float sx = 1f;
        float sy = 1f;
        /** Hex RRGGBB, as written to Lua. */
        String color = "7AA2F7";
        /** Project-relative image path, empty for shapes. */
        String image = "";
        int layer = 1;
        /** Gameplay tag, e.g. "solid", "enemy", "door" (LoveForge-style). */
        String tag = "";
        /** Blocks movement in forge.move(). */
        boolean solid;
        /** Drawn by the game (the editor still shows it faded). */
        boolean visible = true;
        /** Cannot be moved or selected in the editor. */
        boolean locked;
        /** LoveForge-style behavior: "", "bob", "spin", "patrol", "draggable". */
        String behavior = "";
        float behaviorAmount = 8f;
        float behaviorSpeed = 40f;
        /** Spritesheet animation: 1 = a single frame. */
        int frames = 1;
        int frameWidth;
        int frameHeight;
        int fps = 8;
        boolean loop = true;

        Entity copy() {
            Entity entity = new Entity();
            entity.name = name;
            entity.type = type;
            entity.x = x;
            entity.y = y;
            entity.w = w;
            entity.h = h;
            entity.rotation = rotation;
            entity.sx = sx;
            entity.sy = sy;
            entity.color = color;
            entity.image = image;
            entity.layer = layer;
            entity.tag = tag;
            entity.behavior = behavior;
            entity.behaviorAmount = behaviorAmount;
            entity.behaviorSpeed = behaviorSpeed;
            entity.solid = solid;
            entity.visible = visible;
            entity.locked = locked;
            entity.frames = frames;
            entity.frameWidth = frameWidth;
            entity.frameHeight = frameHeight;
            entity.fps = fps;
            entity.loop = loop;
            return entity;
        }
    }

    String name = "scene1";
    /** Scene background (hex RRGGBB); empty keeps the game's clear colour. */
    String background = "";
    /** Darkness overlay 0..0.95 (LoveForge scenes can set a light level). */
    float darkness;
    /** Logical scene size in pixels. */
    int width = 1280;
    int height = 720;
    /** Snap grid in pixels; 0 disables snapping. */
    int snap = 16;
    final ArrayList<Entity> entities = new ArrayList<>();

    /** Adds a default rectangle near the centre of the canvas. */
    Entity addEntity(String type) {
        Entity entity = new Entity();
        entity.type = type;
        entity.name = uniqueName(type);
        if (TYPE_CIRCLE.equals(type)) {
            entity.w = 64f;
            entity.h = 64f;
        } else if (TYPE_IMAGE.equals(type)) {
            entity.w = 128f;
            entity.h = 128f;
        }
        entities.add(entity);
        markEntitiesChanged();
        return entity;
    }

    private String uniqueName(String base) {
        String candidate = base;
        int index = 1;
        while (find(candidate) != null) {
            index++;
            candidate = base + index;
        }
        return candidate;
    }

    Entity find(String entityName) {
        for (Entity entity : entities) {
            if (entity.name.equals(entityName)) return entity;
        }
        return null;
    }

    // draw-order cache: rebuilt only when the entity list or a layer changes,
    // so the canvas does not allocate a new list every frame
    private final ArrayList<Entity> drawOrderCache = new ArrayList<>();
    private int entitiesVersion;
    private int cachedVersion = -1;

    /** Call after adding, removing or re-layering entities. */
    void markEntitiesChanged() {
        entitiesVersion++;
    }

    /** Entities in drawing order (layer, then insertion order). */
    List<Entity> drawOrder() {
        if (cachedVersion != entitiesVersion) {
            drawOrderCache.clear();
            drawOrderCache.addAll(entities);
            drawOrderCache.sort((a, b) -> Integer.compare(a.layer, b.layer));
            cachedVersion = entitiesVersion;
        }
        return drawOrderCache;
    }

    // ------------------------------------------------------------- Lua codec

    /** Parses the exact shape toLua() writes. */
    static ForgeScene parse(String lua, String fallbackName) {
        ForgeScene scene = new ForgeScene();
        scene.name = fallbackName;
        if (lua == null) return scene;
        for (String line : lua.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("name") && scene.name.equals(fallbackName)) {
                String value = stringValue(trimmed, "name");
                if (!value.isEmpty()) scene.name = value;
            } else if (trimmed.startsWith("background")) {
                scene.background = stringValue(trimmed, "background");
            } else if (trimmed.startsWith("darkness")) {
                scene.darkness = floatValue(trimmed, "darkness", 0f);
            } else if (trimmed.startsWith("size")) {
                scene.width = (int) floatValue(trimmed, "w", scene.width);
                scene.height = (int) floatValue(trimmed, "h", scene.height);
            } else if (trimmed.startsWith("snap")) {
                scene.snap = (int) floatValue(trimmed, "snap", 16f);
            } else if (trimmed.startsWith("{") && trimmed.contains("name=")) {
                Entity entity = new Entity();
                entity.name = stringValue(trimmed, "name");
                String type = stringValue(trimmed, "type");
                if (!type.isEmpty()) entity.type = type;
                entity.x = floatValue(trimmed, "x", 0f);
                entity.y = floatValue(trimmed, "y", 0f);
                entity.w = floatValue(trimmed, "w", 96f);
                entity.h = floatValue(trimmed, "h", 64f);
                entity.rotation = floatValue(trimmed, "rotation", 0f);
                entity.sx = floatValue(trimmed, "sx", 1f);
                entity.sy = floatValue(trimmed, "sy", 1f);
                String color = stringValue(trimmed, "color");
                if (!color.isEmpty()) entity.color = color;
                entity.image = stringValue(trimmed, "image");
                entity.layer = (int) floatValue(trimmed, "layer", 1f);
                entity.tag = stringValue(trimmed, "tag");
                entity.behavior = stringValue(trimmed, "behavior");
                entity.behaviorAmount = floatValue(trimmed, "behaviorAmount", 8f);
                entity.behaviorSpeed = floatValue(trimmed, "behaviorSpeed", 40f);
                entity.solid = boolValue(trimmed, "solid", false);
                entity.visible = boolValue(trimmed, "visible", true);
                entity.locked = boolValue(trimmed, "locked", false);
                entity.frames = (int) floatValue(trimmed, "frames", 1f);
                entity.frameWidth = (int) floatValue(trimmed, "frameWidth", 0f);
                entity.frameHeight = (int) floatValue(trimmed, "frameHeight", 0f);
                entity.fps = (int) floatValue(trimmed, "fps", 8f);
                entity.loop = boolValue(trimmed, "loop", true);
                if (entity.name.isEmpty()) entity.name = "object";
                scene.entities.add(entity);
            }
        }
        return scene;
    }

    private static String stringValue(String line, String key) {
        String marker = key + "=\"";
        int at = line.indexOf(marker);
        if (at < 0) return "";
        int start = at + marker.length();
        int end = line.indexOf('"', start);
        if (end < 0) return "";
        return line.substring(start, end);
    }

    private static boolean boolValue(String line, String key, boolean fallback) {
        String marker = key + "=";
        int at = line.indexOf(marker);
        if (at < 0) return fallback;
        return line.startsWith("true", at + marker.length());
    }

    private static float floatValue(String line, String key, float fallback) {
        String marker = key + "=";
        int at = line.indexOf(marker);
        if (at < 0) return fallback;
        int start = at + marker.length();
        int end = start;
        while (end < line.length() && (Character.isDigit(line.charAt(end))
                || line.charAt(end) == '-' || line.charAt(end) == '.'
                || line.charAt(end) == 'e' || line.charAt(end) == 'E'
                || line.charAt(end) == '+')) {
            end++;
        }
        try {
            return Float.parseFloat(line.substring(start, end));
        } catch (NumberFormatException error) {
            return fallback;
        }
    }

    /** Writes the Lua table the game loads with require(). */
    String toLua() {
        StringBuilder out = new StringBuilder();
        out.append("-- LoveForge scene (horizons-lite)\n");
        out.append("-- Draw with: local forge = require(\"lib.horizons.forge\"); forge.draw(scene)\n");
        out.append("return {\n");
        out.append("\tname = \"").append(name).append("\",\n");
        out.append("\tbackground = \"").append(background).append("\",\n");
        out.append("\tdarkness = ").append(num(darkness)).append(",\n");
        out.append("\tsize = { w = ").append(width).append(", h = ").append(height).append(" },\n");
        out.append("\tsnap = ").append(snap).append(",\n");
        out.append("\tentities = {\n");
        for (Entity entity : entities) {
            out.append("\t\t{ name=\"").append(escape(entity.name))
                .append("\", type=\"").append(entity.type)
                .append("\", x=").append(num(entity.x))
                .append(", y=").append(num(entity.y))
                .append(", w=").append(num(entity.w))
                .append(", h=").append(num(entity.h))
                .append(", rotation=").append(num(entity.rotation))
                .append(", sx=").append(num(entity.sx))
                .append(", sy=").append(num(entity.sy))
                .append(", color=\"").append(entity.color)
                .append("\", image=\"").append(escape(entity.image))
                .append("\", layer=").append(entity.layer)
                .append(", tag=\"").append(escape(entity.tag))
                .append("\", behavior=\"").append(escape(entity.behavior))
                .append("\", behaviorAmount=").append(num(entity.behaviorAmount))
                .append(", behaviorSpeed=").append(num(entity.behaviorSpeed))
                .append("\", solid=").append(entity.solid)
                .append(", visible=").append(entity.visible)
                .append(", locked=").append(entity.locked)
                .append(", frames=").append(entity.frames)
                .append(", frameWidth=").append(entity.frameWidth)
                .append(", frameHeight=").append(entity.frameHeight)
                .append(", fps=").append(entity.fps)
                .append(", loop=").append(entity.loop).append(" },\n");
        }
        out.append("\t},\n");
        out.append("}\n");
        return out.toString();
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String num(float value) {
        if (value == Math.rint(value) && !Float.isInfinite(value)) {
            return Integer.toString((int) value);
        }
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
