package org.love2d.android;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Generates the Node Academy template: every diagram is built with the real
 * NodeGraph model, encoded with the real NodeGraphStore codec (the app's own
 * ".node" sidecar format) and its Lua comes from the real code generator, so
 * the diagram the user opens and the file that runs can never disagree.
 *
 * Run from the repository root (see tools/build_node_academy.sh):
 *   outputs go to app/src/normal/assets/templates/node-academy (Lua) and
 *   .../templates/node-academy-nodes (sidecars).
 */
public final class NodeAcademy {
    static final float W = NodeEditorWidth.WIDTH, H = 60f, STEP_X = W + 64f, STEP_Y = 36f;

    /** Minimal layout helper: chains flow right, branches stack downwards, values sit under their user. */
    final class Diagram {
        final NodeGraph g = new NodeGraph();
        final String title;
        float row = 40f;
        final List<String[]> groups = new ArrayList<>();

        Diagram(String title) { this.title = title; }

        NodeGraph.Node at(NodeGraph.Kind kind, int col, float y) {
            return g.add(kind, 40f + col * STEP_X, y);
        }

        NodeGraph.Node event(NodeGraph.Kind kind, float bandHeight) {
            NodeGraph.Node n = at(kind, 0, row);
            groups.add(new String[]{title + " / " + kind.title, Float.toString(row - 34f), Float.toString(bandHeight)});
            row += bandHeight;
            return n;
        }

        /** Next action on the main (after) line of a chain. */
        NodeGraph.Node after(NodeGraph.Node prev, NodeGraph.Kind kind, int col) {
            NodeGraph.Node n = at(kind, col, prev.y);
            if (!g.connect(prev, n, 0)) throw new IllegalStateException("after link rejected: " + prev.kind + " -> " + kind);
            return n;
        }

        /** First action of a branch body: port 1 = then/body, port 2 = else. */
        NodeGraph.Node body(NodeGraph.Node flow, int port, NodeGraph.Kind kind, int col, float dy) {
            float y = flow.y + dy;
            NodeGraph.Node n = at(kind, col, y);
            if (!g.connect(flow, n, port)) throw new IllegalStateException("branch link rejected: " + flow.kind + " -> " + kind + " port " + port);
            return n;
        }

        NodeGraph.Node named(NodeGraph.Node n, String name, String... inputs) {
            if (!g.setText(n, name)) throw new IllegalStateException("name rejected: " + name + " on " + n.kind);
            inputs(n, inputs);
            return n;
        }

        /** Sets literal inputs; "" keeps the node's default (use it for ports that will be connected). */
        NodeGraph.Node inputs(NodeGraph.Node n, String... values) {
            for (int i = 0; i < values.length; i++) {
                if (values[i].isEmpty()) continue;
                if (!g.setInputText(n, i, values[i])) throw new IllegalStateException("input " + i + " rejected: " + values[i] + " on " + n.kind);
            }
            return n;
        }

        /** A free value node placed under {@code user}. */
        NodeGraph.Node value(NodeGraph.Kind kind, NodeGraph.Node user, String... inputs) {
            int slot = slots.merge(user, 1, Integer::sum) - 1;
            NodeGraph.Node n = at(kind, Math.max(0, Math.round((user.x - 40f) / STEP_X)), user.y + H + STEP_Y + slot * (H + STEP_Y));
            return inputs(n, inputs);
        }

        NodeGraph.Node namedValue(NodeGraph.Kind kind, NodeGraph.Node user, String name, String... inputs) {
            NodeGraph.Node n = value(kind, user, inputs);
            return named(n, name);
        }

        final Map<NodeGraph.Node, Integer> slots = new LinkedHashMap<>();

        void feed(NodeGraph.Node consumer, int port, NodeGraph.Node source) {
            if (!g.connectData(source, consumer, port))
                throw new IllegalStateException("data link rejected: " + source.kind + " -> " + consumer.kind + " port " + port);
        }

        // ---- expression helpers: value nodes placed under the consumer -----------------

        /** Reads a number variable. */
        NodeGraph.Node get(NodeGraph.Node consumer, String name) {
            return namedValue(NodeGraph.Kind.GET_NUMBER, consumer, name);
        }

        NodeGraph.Node getBoolean(NodeGraph.Node consumer, String name) {
            return namedValue(NodeGraph.Kind.GET_BOOLEAN, consumer, name);
        }

        /** screen == text */
        NodeGraph.Node isScreen(NodeGraph.Node consumer, String text) {
            NodeGraph.Node eq = value(NodeGraph.Kind.EQUAL, consumer, "", text);
            feed(eq, 0, getBooleanOrText(eq, "screen"));
            return eq;
        }

        private NodeGraph.Node getBooleanOrText(NodeGraph.Node consumer, String name) {
            return namedValue(NodeGraph.Kind.GET_TEXT, consumer, name);
        }

        NodeGraph.Node equalsNumber(NodeGraph.Node consumer, NodeGraph.Node number, String literal) {
            NodeGraph.Node eq = value(NodeGraph.Kind.EQUAL_NUMBER, consumer, "", literal);
            feed(eq, 0, number);
            return eq;
        }

        /** low <= value <= high (literals). */
        NodeGraph.Node between(NodeGraph.Node consumer, NodeGraph.Node value, String low, String high) {
            NodeGraph.Node and = value(NodeGraph.Kind.AND, consumer);
            NodeGraph.Node ge = value(NodeGraph.Kind.GREATER_EQUAL, consumer, "", low);
            feed(ge, 0, value);
            NodeGraph.Node le = value(NodeGraph.Kind.LESS_EQUAL, consumer, "", high);
            feed(le, 0, value);
            feed(and, 0, ge);
            feed(and, 1, le);
            return and;
        }

        /** 1 <= value <= max (a variable). */
        NodeGraph.Node betweenVariable(NodeGraph.Node consumer, NodeGraph.Node value, NodeGraph.Node max) {
            NodeGraph.Node and = value(NodeGraph.Kind.AND, consumer);
            NodeGraph.Node ge = value(NodeGraph.Kind.GREATER_EQUAL, consumer, "", "1");
            feed(ge, 0, value);
            NodeGraph.Node le = value(NodeGraph.Kind.LESS_EQUAL, consumer);
            feed(le, 0, value);
            feed(le, 1, max);
            feed(and, 0, ge);
            feed(and, 1, le);
            return and;
        }

        NodeGraph.Node join(NodeGraph.Node consumer, String prefix, NodeGraph.Node value) {
            NodeGraph.Node join = value(NodeGraph.Kind.JOIN, consumer, prefix);
            feed(join, 1, value);
            return join;
        }

        NodeGraph.Node toText(NodeGraph.Node consumer, NodeGraph.Node number) {
            NodeGraph.Node text = value(NodeGraph.Kind.NUMBER_TO_TEXT, consumer);
            feed(text, 0, number);
            return text;
        }

        String finish() {
            for (String[] group : groups) {
                float y = Float.parseFloat(group[1]);
                float height = Float.parseFloat(group[2]);
                if (g.addAnnotation(-20f, y, 4200f, height, group[0]) == null)
                    throw new IllegalStateException("group rejected: " + group[0]);
            }
            g.markSaved();
            NodeGraph.Preview preview = g.preview();
            if (preview.invalidDeltaScope) throw new IllegalStateException(title + ": invalid scope " + preview.scopeKind);
            if (preview.tooLarge || preview.disconnectedActions > 0)
                throw new IllegalStateException(title + ": preview not runnable (disconnected " + preview.disconnectedActions + ")");
            return preview.code;
        }
    }

    /** NodeEditorCanvas.W is Android-side; keep the two in sync here. */
    static final class NodeEditorWidth { static final float WIDTH = 132f; }

    private final Path luaRoot, nodeRoot;

    NodeAcademy(Path luaRoot, Path nodeRoot) {
        this.luaRoot = luaRoot;
        this.nodeRoot = nodeRoot;
    }

    void write(String relative, Diagram d) throws IOException {
        String code = d.finish();
        Path lua = luaRoot.resolve(relative);
        Files.createDirectories(lua.getParent());
        Files.write(lua, ("-- " + relative + " — generated from the node diagram.\n"
                + "-- Open this file in NODES mode to edit the diagram; the code follows from it.\n"
                + code).getBytes(StandardCharsets.UTF_8));
        String sidecar = relative.replace('/', '_').replace(".lua", ".node");
        Path node = nodeRoot.resolve(sidecar);
        Files.createDirectories(node.getParent());
        Files.write(node, NodeGraphStore.encode(d.g).getBytes(StandardCharsets.UTF_8));
        System.out.println(relative + ": " + d.g.nodes().size() + " nodes, " + code.split("\n").length + " lines");
    }

    // ------------------------------------------------------------------ examples

    Diagram hello() {
        Diagram d = new Diagram("Example 1 - Hello");
        NodeGraph.Node load = d.event(NodeGraph.Kind.LOAD, 150f);
        d.named(d.after(load, NodeGraph.Kind.PRINT, 1), "Hello from the nodes!");
        NodeGraph.Node draw = d.event(NodeGraph.Kind.DRAW, 260f);
        NodeGraph.Node text = d.after(draw, NodeGraph.Kind.GRAPHICS_PRINT, 1);
        d.inputs(text, "Hello, nodes!", "40", "120");
        NodeGraph.Node box = d.after(text, NodeGraph.Kind.GRAPHICS_RECTANGLE, 2);
        d.inputs(box, "40", "180", "120", "60");
        return d;
    }

    Diagram events() {
        Diagram d = new Diagram("Example 2 - Events");
        NodeGraph.Node load = d.event(NodeGraph.Kind.LOAD, 150f);
        d.named(d.after(load, NodeGraph.Kind.SET_NUMBER, 1), "seconds");
        NodeGraph.Node update = d.event(NodeGraph.Kind.UPDATE, 300f);
        NodeGraph.Node set = d.after(update, NodeGraph.Kind.SET_NUMBER, 2);
        d.named(set, "seconds");
        NodeGraph.Node sum = d.value(NodeGraph.Kind.ADD, set);
        d.feed(sum, 0, d.namedValue(NodeGraph.Kind.GET_NUMBER, set, "seconds"));
        d.feed(sum, 1, update);
        d.feed(set, 0, sum);
        NodeGraph.Node draw = d.event(NodeGraph.Kind.DRAW, 300f);
        NodeGraph.Node text = d.after(draw, NodeGraph.Kind.GRAPHICS_PRINT, 1);
        d.inputs(text, "", "40", "100");
        NodeGraph.Node join = d.value(NodeGraph.Kind.JOIN, text, "Seconds since start: ");
        NodeGraph.Node toText = d.value(NodeGraph.Kind.NUMBER_TO_TEXT, text);
        d.feed(toText, 0, d.namedValue(NodeGraph.Kind.GET_NUMBER, text, "seconds"));
        d.feed(join, 1, toText);
        d.feed(text, 0, join);
        return d;
    }

    Diagram variables() {
        Diagram d = new Diagram("Example 3 - Variables");
        NodeGraph.Node load = d.event(NodeGraph.Kind.LOAD, 150f);
        d.named(d.after(load, NodeGraph.Kind.SET_NUMBER, 1), "clicks");
        NodeGraph.Node press = d.event(NodeGraph.Kind.MOUSE_PRESSED, 150f);
        d.named(d.after(press, NodeGraph.Kind.INCREASE_VARIABLE, 1), "clicks");
        NodeGraph.Node draw = d.event(NodeGraph.Kind.DRAW, 300f);
        NodeGraph.Node text = d.after(draw, NodeGraph.Kind.GRAPHICS_PRINT, 1);
        d.inputs(text, "", "40", "100");
        NodeGraph.Node join = d.value(NodeGraph.Kind.JOIN, text, "Clicks: ");
        NodeGraph.Node toText = d.value(NodeGraph.Kind.NUMBER_TO_TEXT, text);
        d.feed(toText, 0, d.namedValue(NodeGraph.Kind.GET_NUMBER, text, "clicks"));
        d.feed(join, 1, toText);
        d.feed(text, 0, join);
        return d;
    }

    Diagram decisions() {
        Diagram d = new Diagram("Example 4 - Decisions");
        NodeGraph.Node load = d.event(NodeGraph.Kind.LOAD, 150f);
        d.named(d.after(load, NodeGraph.Kind.SET_NUMBER, 1), "score");
        NodeGraph.Node press = d.event(NodeGraph.Kind.MOUSE_PRESSED, 150f);
        d.named(d.after(press, NodeGraph.Kind.INCREASE_VARIABLE, 1), "score");
        NodeGraph.Node draw = d.event(NodeGraph.Kind.DRAW, 420f);
        NodeGraph.Node flow = d.after(draw, NodeGraph.Kind.IF_ELSE, 1);
        NodeGraph.Node test = d.value(NodeGraph.Kind.GREATER_EQUAL, flow, "", "10");
        d.feed(test, 0, d.namedValue(NodeGraph.Kind.GET_NUMBER, flow, "score"));
        d.feed(flow, 0, test);
        d.inputs(d.body(flow, 1, NodeGraph.Kind.GRAPHICS_PRINT, 2, 110f), "You win! Tap to keep going.", "40", "100");
        d.inputs(d.body(flow, 2, NodeGraph.Kind.GRAPHICS_PRINT, 2, 220f), "Keep tapping...", "40", "100");
        return d;
    }

    Diagram loops() {
        Diagram d = new Diagram("Example 5 - Loops");
        NodeGraph.Node draw = d.event(NodeGraph.Kind.DRAW, 420f);
        NodeGraph.Node color = d.after(draw, NodeGraph.Kind.GRAPHICS_COLOR, 1);
        d.inputs(color, "0.2", "0.45", "0.9");
        NodeGraph.Node loop = d.after(color, NodeGraph.Kind.FOR, 2);
        d.inputs(loop, "8");
        NodeGraph.Node box = d.body(loop, 1, NodeGraph.Kind.GRAPHICS_RECTANGLE, 3, 110f);
        NodeGraph.Node times = d.value(NodeGraph.Kind.MULTIPLY, box, "", "1");
        d.feed(times, 0, d.value(NodeGraph.Kind.LOOP_INDEX, box));
        d.feed(box, 0, times);
        d.inputs(box, "0", "150", "36", "36");
        NodeGraph.Node text = d.after(loop, NodeGraph.Kind.GRAPHICS_PRINT, 3);
        d.inputs(text, "index * 45 puts every box 45 pixels further right", "40", "220");
        return d;
    }

    Diagram input() {
        Diagram d = new Diagram("Example 6 - Input");
        NodeGraph.Node load = d.event(NodeGraph.Kind.LOAD, 150f);
        d.named(d.after(load, NodeGraph.Kind.SET_NUMBER, 1), "x");
        NodeGraph.Node update = d.event(NodeGraph.Kind.UPDATE, 520f);
        NodeGraph.Node right = d.after(update, NodeGraph.Kind.IF, 1);
        d.feed(right, 0, d.value(NodeGraph.Kind.KEY_DOWN, right, "right"));
        NodeGraph.Node move = d.body(right, 1, NodeGraph.Kind.INCREASE_VARIABLE, 2, 110f);
        d.named(move, "x");
        NodeGraph.Node speed = d.value(NodeGraph.Kind.MULTIPLY, move);
        d.inputs(speed, "300");
        d.feed(speed, 1, update);
        d.feed(move, 0, speed);
        NodeGraph.Node left = d.after(right, NodeGraph.Kind.IF, 2);
        d.feed(left, 0, d.value(NodeGraph.Kind.KEY_DOWN, left, "left"));
        NodeGraph.Node back = d.body(left, 1, NodeGraph.Kind.DECREASE_VARIABLE, 3, 110f);
        d.named(back, "x");
        d.feed(back, 0, speed);
        NodeGraph.Node key = d.event(NodeGraph.Kind.KEY_PRESSED, 150f);
        NodeGraph.Node reset = d.after(key, NodeGraph.Kind.IF, 1);
        NodeGraph.Node isSpace = d.value(NodeGraph.Kind.EQUAL, reset, "", "space");
        d.feed(isSpace, 0, d.value(NodeGraph.Kind.KEY_VALUE, reset));
        d.feed(reset, 0, isSpace);
        d.named(d.body(reset, 1, NodeGraph.Kind.SET_NUMBER, 2, 110f), "x");
        NodeGraph.Node draw = d.event(NodeGraph.Kind.DRAW, 150f);
        NodeGraph.Node circle = d.after(draw, NodeGraph.Kind.GRAPHICS_CIRCLE, 1);
        d.feed(circle, 0, d.namedValue(NodeGraph.Kind.GET_NUMBER, circle, "x"));
        d.inputs(circle, "0", "200", "30");
        return d;
    }

    Diagram lists() {
        Diagram d = new Diagram("Example 7 - Lists");
        NodeGraph.Node load = d.event(NodeGraph.Kind.LOAD, 150f);
        NodeGraph.Node create = d.after(load, NodeGraph.Kind.TABLE_CREATE, 1);
        d.named(create, "friends");
        NodeGraph.Node a = d.after(create, NodeGraph.Kind.TABLE_APPEND_TEXT, 2);
        d.named(a, "friends");
        d.inputs(a, "Ana");
        NodeGraph.Node b = d.after(a, NodeGraph.Kind.TABLE_APPEND_TEXT, 3);
        d.named(b, "friends");
        d.inputs(b, "Ben");
        NodeGraph.Node c = d.after(b, NodeGraph.Kind.TABLE_APPEND_TEXT, 4);
        d.named(c, "friends");
        d.inputs(c, "Cleo");
        NodeGraph.Node draw = d.event(NodeGraph.Kind.DRAW, 420f);
        NodeGraph.Node loop = d.after(draw, NodeGraph.Kind.FOR, 1);
        d.feed(loop, 0, d.namedValue(NodeGraph.Kind.TABLE_LENGTH, loop, "friends"));
        NodeGraph.Node text = d.body(loop, 1, NodeGraph.Kind.GRAPHICS_PRINT, 2, 110f);
        NodeGraph.Node item = d.namedValue(NodeGraph.Kind.TABLE_GET_TEXT, text, "friends");
        d.feed(item, 0, d.value(NodeGraph.Kind.LOOP_INDEX, text));
        d.feed(text, 0, item);
        NodeGraph.Node y = d.value(NodeGraph.Kind.MULTIPLY, text, "", "1");
        d.feed(y, 0, d.value(NodeGraph.Kind.LOOP_INDEX, text));
        d.feed(text, 1, y);
        d.inputs(text, "", "0", "40");
        return d;
    }

    Diagram random() {
        Diagram d = new Diagram("Example 8 - Random");
        NodeGraph.Node press = d.event(NodeGraph.Kind.MOUSE_PRESSED, 300f);
        NodeGraph.Node set = d.after(press, NodeGraph.Kind.SET_NUMBER, 1);
        d.named(set, "dice");
        d.feed(set, 0, d.value(NodeGraph.Kind.RANDOM, set, "1", "6"));
        NodeGraph.Node draw = d.event(NodeGraph.Kind.DRAW, 420f);
        NodeGraph.Node text = d.after(draw, NodeGraph.Kind.GRAPHICS_PRINT, 1);
        d.inputs(text, "", "40", "120");
        NodeGraph.Node join = d.value(NodeGraph.Kind.JOIN, text, "You rolled ");
        NodeGraph.Node toText = d.value(NodeGraph.Kind.NUMBER_TO_TEXT, text);
        d.feed(toText, 0, d.namedValue(NodeGraph.Kind.GET_NUMBER, text, "dice"));
        d.feed(join, 1, toText);
        d.feed(text, 0, join);
        NodeGraph.Node flow = d.after(text, NodeGraph.Kind.IF, 2);
        NodeGraph.Node six = d.value(NodeGraph.Kind.EQUAL_NUMBER, flow, "", "6");
        d.feed(six, 0, d.namedValue(NodeGraph.Kind.GET_NUMBER, flow, "dice"));
        d.feed(flow, 0, six);
        d.inputs(d.body(flow, 1, NodeGraph.Kind.GRAPHICS_PRINT, 3, 110f), "Six! Tap to roll again", "40", "200");
        return d;
    }

    Diagram miniGame() {
        Diagram d = new Diagram("Example 9 - Mini game");
        NodeGraph.Node load = d.event(NodeGraph.Kind.LOAD, 150f);
        NodeGraph.Node secret = d.after(load, NodeGraph.Kind.SET_NUMBER, 1);
        d.named(secret, "secret");
        d.feed(secret, 0, d.value(NodeGraph.Kind.RANDOM, secret, "1", "3"));
        NodeGraph.Node guess = d.after(secret, NodeGraph.Kind.SET_NUMBER, 2);
        d.named(guess, "guess");
        d.named(d.after(guess, NodeGraph.Kind.SET_NUMBER, 3), "tries");
        NodeGraph.Node press = d.event(NodeGraph.Kind.MOUSE_PRESSED, 760f);
        NodeGraph.Node top = d.after(press, NodeGraph.Kind.IF, 1);
        NodeGraph.Node first = d.value(NodeGraph.Kind.LESS, top, "", "250");
        d.feed(first, 0, d.value(NodeGraph.Kind.MOUSE_Y, top));
        d.feed(top, 0, first);
        d.named(d.body(top, 1, NodeGraph.Kind.SET_NUMBER, 2, 110f), "guess", "1");
        NodeGraph.Node mid = d.after(top, NodeGraph.Kind.IF, 2);
        NodeGraph.Node second = d.value(NodeGraph.Kind.AND, mid);
        NodeGraph.Node ge = d.value(NodeGraph.Kind.GREATER_EQUAL, mid, "", "250");
        d.feed(ge, 0, d.value(NodeGraph.Kind.MOUSE_Y, mid));
        NodeGraph.Node lt = d.value(NodeGraph.Kind.LESS, mid, "", "350");
        d.feed(lt, 0, d.value(NodeGraph.Kind.MOUSE_Y, mid));
        d.feed(second, 0, ge);
        d.feed(second, 1, lt);
        d.feed(mid, 0, second);
        d.named(d.body(mid, 1, NodeGraph.Kind.SET_NUMBER, 2, 220f), "guess", "2");
        NodeGraph.Node bottom = d.after(mid, NodeGraph.Kind.IF, 3);
        NodeGraph.Node third = d.value(NodeGraph.Kind.GREATER_EQUAL, bottom, "", "350");
        d.feed(third, 0, d.value(NodeGraph.Kind.MOUSE_Y, bottom));
        d.feed(bottom, 0, third);
        d.named(d.body(bottom, 1, NodeGraph.Kind.SET_NUMBER, 2, 330f), "guess", "3");
        NodeGraph.Node count = d.after(bottom, NodeGraph.Kind.IF, 4);
        NodeGraph.Node any = d.value(NodeGraph.Kind.GREATER, count, "", "0");
        d.feed(any, 0, d.namedValue(NodeGraph.Kind.GET_NUMBER, count, "guess"));
        d.feed(count, 0, any);
        d.named(d.body(count, 1, NodeGraph.Kind.INCREASE_VARIABLE, 3, 440f), "tries");
        NodeGraph.Node draw = d.event(NodeGraph.Kind.DRAW, 520f);
        NodeGraph.Node flow = d.after(draw, NodeGraph.Kind.IF_ELSE, 1);
        NodeGraph.Node right = d.value(NodeGraph.Kind.EQUAL_NUMBER, flow);
        d.feed(right, 0, d.namedValue(NodeGraph.Kind.GET_NUMBER, flow, "guess"));
        d.feed(right, 1, d.namedValue(NodeGraph.Kind.GET_NUMBER, flow, "secret"));
        d.feed(flow, 0, right);
        NodeGraph.Node win = d.body(flow, 1, NodeGraph.Kind.GRAPHICS_PRINT, 2, 110f);
        d.inputs(win, "", "40", "100");
        NodeGraph.Node join = d.value(NodeGraph.Kind.JOIN, win, "Right! Tries: ");
        NodeGraph.Node toText = d.value(NodeGraph.Kind.NUMBER_TO_TEXT, win);
        d.feed(toText, 0, d.namedValue(NodeGraph.Kind.GET_NUMBER, win, "tries"));
        d.feed(join, 1, toText);
        d.feed(win, 0, join);
        NodeGraph.Node hint = d.body(flow, 2, NodeGraph.Kind.GRAPHICS_PRINT, 2, 220f);
        d.inputs(hint, "I picked 1, 2 or 3. Tap a box to guess.", "40", "100");
        NodeGraph.Node b1 = d.after(hint, NodeGraph.Kind.GRAPHICS_RECTANGLE, 3);
        d.inputs(b1, "40", "200", "300", "50");
        NodeGraph.Node b2 = d.after(b1, NodeGraph.Kind.GRAPHICS_RECTANGLE, 4);
        d.inputs(b2, "40", "300", "300", "50");
        NodeGraph.Node b3 = d.after(b2, NodeGraph.Kind.GRAPHICS_RECTANGLE, 5);
        d.inputs(b3, "40", "400", "300", "50");
        return d;
    }

    // ------------------------------------------------------------------ the game

    Diagram game() {
        Diagram d = new Diagram("Node Academy");

        // ---- love.load: starting values -------------------------------------------------
        NodeGraph.Node load = d.event(NodeGraph.Kind.LOAD, 620f);
        // read the saved file first (also refreshes the streak for today)
        NodeGraph.Node saved = d.after(load, NodeGraph.Kind.CALL_FUNCTION, 1);
        d.named(saved, "game.progress:load");
        NodeGraph.Node screen = d.after(saved, NodeGraph.Kind.SET_TEXT, 2);
        d.named(screen, "screen", "home");
        NodeGraph.Node hearts = d.after(screen, NodeGraph.Kind.SET_NUMBER, 3);
        d.named(hearts, "hearts", "3");
        NodeGraph.Node xp = d.after(hearts, NodeGraph.Kind.SET_NUMBER, 4);
        d.named(xp, "xp");
        d.feed(xp, 0, d.namedValue(NodeGraph.Kind.CALL_NUMBER, xp, "game.progress:getXp"));
        NodeGraph.Node streak = d.after(xp, NodeGraph.Kind.SET_NUMBER, 5);
        d.named(streak, "streak");
        d.feed(streak, 0, d.namedValue(NodeGraph.Kind.CALL_NUMBER, streak, "game.progress:getStreak"));
        NodeGraph.Node selected = d.after(streak, NodeGraph.Kind.SET_NUMBER, 6);
        d.named(selected, "selected", "0");
        NodeGraph.Node tapped = d.after(selected, NodeGraph.Kind.SET_NUMBER, 7);
        d.named(tapped, "tapped", "0");
        NodeGraph.Node home = d.after(tapped, NodeGraph.Kind.SET_NUMBER, 8);
        d.named(home, "home", "0");
        NodeGraph.Node unit = d.after(home, NodeGraph.Kind.SET_NUMBER, 9);
        d.named(unit, "unit", "1");
        NodeGraph.Node lesson = d.after(unit, NodeGraph.Kind.SET_NUMBER, 10);
        d.named(lesson, "lesson", "1");
        NodeGraph.Node exercise = d.after(lesson, NodeGraph.Kind.SET_NUMBER, 11);
        d.named(exercise, "exercise", "1");
        NodeGraph.Node count = d.after(exercise, NodeGraph.Kind.SET_NUMBER, 12);
        d.named(count, "count", "4");
        NodeGraph.Node seconds = d.after(count, NodeGraph.Kind.SET_NUMBER, 12);
        d.named(seconds, "seconds", "0");
        NodeGraph.Node good = d.after(seconds, NodeGraph.Kind.SET_BOOLEAN, 13);
        d.named(good, "good", "false");
        NodeGraph.Node font = d.after(good, NodeGraph.Kind.SET_NEW_FONT, 14);
        d.inputs(font, "20");
        NodeGraph.Node title = d.after(font, NodeGraph.Kind.WINDOW_TITLE, 15);
        d.inputs(title, "Node Academy");

        // ---- love.update: a timer --------------------------------------------------------
        NodeGraph.Node update = d.event(NodeGraph.Kind.UPDATE, 300f);
        NodeGraph.Node tick = d.after(update, NodeGraph.Kind.SET_NUMBER, 2);
        d.named(tick, "seconds");
        NodeGraph.Node sum = d.value(NodeGraph.Kind.ADD, tick);
        d.feed(sum, 0, d.namedValue(NodeGraph.Kind.GET_NUMBER, tick, "seconds"));
        d.feed(sum, 1, update);
        d.feed(tick, 0, sum);

        // ---- love.draw: one "if" per screen ---------------------------------------------
        NodeGraph.Node draw = d.event(NodeGraph.Kind.DRAW, 1500f);
        NodeGraph.Node back = d.after(draw, NodeGraph.Kind.CALL_FUNCTION, 1);
        d.named(back, "game.ui:background");

        // home
        NodeGraph.Node homeIf = d.after(back, NodeGraph.Kind.IF, 2);
        d.feed(homeIf, 0, d.isScreen(homeIf, "home"));
        NodeGraph.Node path = d.body(homeIf, 1, NodeGraph.Kind.CALL_FUNCTION_ARG2, 3, 110f);
        d.named(path, "game.ui:path");
        d.feed(path, 0, d.get(path, "unit"));
        d.feed(path, 1, d.get(path, "lesson"));
        NodeGraph.Node heading = d.after(path, NodeGraph.Kind.CALL_FUNCTION_ARG, 3);
        d.named(heading, "game.ui:title");
        d.inputs(heading, "Node Academy");
        NodeGraph.Node xpText = d.after(heading, NodeGraph.Kind.CALL_FUNCTION_ARG3, 3);
        d.named(xpText, "game.ui:label");
        d.feed(xpText, 0, d.join(xpText, "XP: ", d.toText(xpText, d.get(xpText, "xp"))));
        d.inputs(xpText, "", "24", "112");

        // lesson + feedback share the exercise drawing
        NodeGraph.Node lessonIf = d.after(homeIf, NodeGraph.Kind.IF, 2);
        NodeGraph.Node either = d.value(NodeGraph.Kind.OR, lessonIf);
        d.feed(either, 0, d.isScreen(either, "lesson"));
        d.feed(either, 1, d.isScreen(either, "feedback"));
        d.feed(lessonIf, 0, either);
        NodeGraph.Node progress = d.body(lessonIf, 1, NodeGraph.Kind.CALL_FUNCTION_ARG, 3, 460f);
        d.named(progress, "game.ui:progress");
        NodeGraph.Node fraction = d.value(NodeGraph.Kind.DIVIDE, progress);
        NodeGraph.Node done = d.value(NodeGraph.Kind.SUBTRACT, progress, "", "1");
        d.feed(done, 0, d.get(progress, "exercise"));
        d.feed(fraction, 0, done);
        d.feed(fraction, 1, d.get(progress, "count"));
        d.feed(progress, 0, fraction);
        NodeGraph.Node heartsDraw = d.after(progress, NodeGraph.Kind.CALL_FUNCTION_ARG, 3);
        d.named(heartsDraw, "game.ui:hearts");
        d.feed(heartsDraw, 0, d.get(heartsDraw, "hearts"));
        NodeGraph.Node question = d.after(heartsDraw, NodeGraph.Kind.CALL_FUNCTION_ARG3, 3);
        d.named(question, "game.ui:wrapped");
        d.feed(question, 0, d.namedValue(NodeGraph.Kind.CALL_TEXT, question, "game.academy:question"));
        d.inputs(question, "", "110", "20");
        NodeGraph.Node loop = d.after(question, NodeGraph.Kind.FOR, 3);
        d.feed(loop, 0, d.namedValue(NodeGraph.Kind.CALL_NUMBER, loop, "game.academy:optionCount"));
        NodeGraph.Node option = d.body(loop, 1, NodeGraph.Kind.CALL_FUNCTION_ARG3, 4, 110f);
        d.named(option, "game.ui:optionBox");
        d.feed(option, 0, d.value(NodeGraph.Kind.LOOP_INDEX, option));
        d.feed(option, 1, d.get(option, "selected"));
        NodeGraph.Node optionText = d.value(NodeGraph.Kind.CALL_TEXT_WITH, option);
        d.named(optionText, "game.academy:option");
        d.feed(optionText, 0, d.value(NodeGraph.Kind.LOOP_INDEX, optionText));
        d.feed(option, 2, optionText);

        // feedback banner + tip
        NodeGraph.Node feedbackIf = d.after(lessonIf, NodeGraph.Kind.IF_ELSE, 2);
        d.feed(feedbackIf, 0, d.isScreen(feedbackIf, "feedback"));
        NodeGraph.Node banner = d.body(feedbackIf, 1, NodeGraph.Kind.CALL_FUNCTION_ARG, 3, 1100f);
        d.named(banner, "game.ui:banner");
        d.feed(banner, 0, d.getBoolean(banner, "good"));
        NodeGraph.Node tip = d.after(banner, NodeGraph.Kind.CALL_FUNCTION_ARG3, 3);
        d.named(tip, "game.ui:wrapped");
        d.feed(tip, 0, d.namedValue(NodeGraph.Kind.CALL_TEXT, tip, "game.academy:tip"));
        d.inputs(tip, "", "430", "16");
        NodeGraph.Node continueButton = d.after(tip, NodeGraph.Kind.CALL_FUNCTION_ARG2, 3);
        d.named(continueButton, "game.ui:button");
        d.inputs(continueButton, "1", "CONTINUE");
        // else (lesson screen): CHECK, enabled once an answer is chosen
        NodeGraph.Node checkIf = d.body(feedbackIf, 2, NodeGraph.Kind.IF_ELSE, 3, 1500f);
        NodeGraph.Node chosen = d.value(NodeGraph.Kind.GREATER, checkIf, "", "0");
        d.feed(chosen, 0, d.get(checkIf, "selected"));
        d.feed(checkIf, 0, chosen);
        NodeGraph.Node enabled = d.body(checkIf, 1, NodeGraph.Kind.CALL_FUNCTION_ARG2, 4, 110f);
        d.named(enabled, "game.ui:button");
        d.inputs(enabled, "1", "CHECK");
        NodeGraph.Node disabled = d.body(checkIf, 2, NodeGraph.Kind.CALL_FUNCTION_ARG2, 4, 220f);
        d.named(disabled, "game.ui:button");
        d.inputs(disabled, "0", "CHECK");

        // done
        NodeGraph.Node doneIf = d.after(feedbackIf, NodeGraph.Kind.IF, 2);
        d.feed(doneIf, 0, d.isScreen(doneIf, "done"));
        NodeGraph.Node confetti = d.body(doneIf, 1, NodeGraph.Kind.CALL_FUNCTION, 3, 2100f);
        d.named(confetti, "game.ui:confetti");
        NodeGraph.Node doneTitle = d.after(confetti, NodeGraph.Kind.CALL_FUNCTION_ARG, 3);
        d.named(doneTitle, "game.ui:title");
        d.inputs(doneTitle, "Lesson complete!");
        NodeGraph.Node timeText = d.after(doneTitle, NodeGraph.Kind.CALL_FUNCTION_ARG3, 3);
        d.named(timeText, "game.ui:label");
        NodeGraph.Node secsText = d.value(NodeGraph.Kind.JOIN, timeText, "", " s");
        d.feed(secsText, 0, d.toText(timeText, d.get(timeText, "seconds")));
        d.feed(timeText, 0, d.join(timeText, "Time: ", secsText));
        d.inputs(timeText, "", "24", "112");
        NodeGraph.Node xpGain = d.after(timeText, NodeGraph.Kind.CALL_FUNCTION_ARG3, 3);
        d.named(xpGain, "game.ui:label");
        d.feed(xpGain, 0, d.join(xpGain, "XP: ", d.toText(xpGain, d.get(xpGain, "xp"))));
        d.inputs(xpGain, "", "24", "146");
        NodeGraph.Node doneButton = d.after(xpGain, NodeGraph.Kind.CALL_FUNCTION_ARG2, 3);
        d.named(doneButton, "game.ui:button");
        d.inputs(doneButton, "1", "CONTINUE");

        // dead
        NodeGraph.Node deadIf = d.after(doneIf, NodeGraph.Kind.IF, 2);
        d.feed(deadIf, 0, d.isScreen(deadIf, "dead"));
        NodeGraph.Node deadTitle = d.body(deadIf, 1, NodeGraph.Kind.CALL_FUNCTION_ARG, 3, 2500f);
        d.named(deadTitle, "game.ui:title");
        d.inputs(deadTitle, "Out of hearts");
        NodeGraph.Node deadText = d.after(deadTitle, NodeGraph.Kind.CALL_FUNCTION_ARG3, 3);
        d.named(deadText, "game.ui:wrapped");
        d.inputs(deadText, "Read the tips, take a breath, and try the lesson again.", "110", "18");
        NodeGraph.Node retryButton = d.after(deadText, NodeGraph.Kind.CALL_FUNCTION_ARG2, 3);
        d.named(retryButton, "game.ui:button");
        d.inputs(retryButton, "1", "TRY AGAIN");

        // ---- love.mousepressed: taps -----------------------------------------------------
        NodeGraph.Node press = d.event(NodeGraph.Kind.MOUSE_PRESSED, 2900f);
        NodeGraph.Node hit = d.after(press, NodeGraph.Kind.SET_NUMBER, 1);
        d.named(hit, "tapped");
        NodeGraph.Node tappedCall = d.value(NodeGraph.Kind.CALL_NUMBER_WITH2, hit);
        d.named(tappedCall, "game.ui:tapped");
        d.feed(tappedCall, 0, d.value(NodeGraph.Kind.MOUSE_X, hit));
        d.feed(tappedCall, 1, d.value(NodeGraph.Kind.MOUSE_Y, hit));
        d.feed(hit, 0, tappedCall);
        NodeGraph.Node homeHit = d.after(hit, NodeGraph.Kind.SET_NUMBER, 2);
        d.named(homeHit, "home");
        NodeGraph.Node homeCall = d.value(NodeGraph.Kind.CALL_NUMBER_WITH2, homeHit);
        d.named(homeCall, "game.ui:homeHit");
        d.feed(homeCall, 0, d.value(NodeGraph.Kind.MOUSE_X, homeHit));
        d.feed(homeCall, 1, d.value(NodeGraph.Kind.MOUSE_Y, homeHit));
        d.feed(homeHit, 0, homeCall);

        // home: unit rows and example tiles
        NodeGraph.Node homeTap = d.after(homeHit, NodeGraph.Kind.IF_ELSE, 3);
        d.feed(homeTap, 0, d.isScreen(homeTap, "home"));
        NodeGraph.Node unitIf = d.body(homeTap, 1, NodeGraph.Kind.IF, 4, 110f);
        d.feed(unitIf, 0, d.between(unitIf, d.get(unitIf, "home"), "1", "6"));
        NodeGraph.Node openUnit = d.body(unitIf, 1, NodeGraph.Kind.CALL_FUNCTION_ARG, 5, 110f);
        d.named(openUnit, "game.academy:openUnit");
        d.feed(openUnit, 0, d.get(openUnit, "home"));
        NodeGraph.Node setUnit = d.after(openUnit, NodeGraph.Kind.SET_NUMBER, 5);
        d.named(setUnit, "unit");
        d.feed(setUnit, 0, d.get(setUnit, "home"));
        NodeGraph.Node setLesson = d.after(setUnit, NodeGraph.Kind.SET_NUMBER, 6);
        d.named(setLesson, "lesson");
        NodeGraph.Node resume = d.value(NodeGraph.Kind.MINIMUM, setLesson, "", "3");
        NodeGraph.Node plusOne = d.value(NodeGraph.Kind.ADD, setLesson, "", "1");
        NodeGraph.Node finished = d.namedValue(NodeGraph.Kind.CALL_NUMBER_WITH, plusOne, "game.progress:lessonsDone");
        d.feed(finished, 0, d.get(finished, "home"));
        d.feed(plusOne, 0, finished);
        d.feed(resume, 0, plusOne);
        d.feed(setLesson, 0, resume);
        NodeGraph.Node openLesson = d.after(setLesson, NodeGraph.Kind.CALL_FUNCTION_ARG, 6);
        d.named(openLesson, "game.academy:openLesson");
        d.feed(openLesson, 0, d.get(openLesson, "lesson"));
        NodeGraph.Node resetExercise = d.after(openLesson, NodeGraph.Kind.SET_NUMBER, 7);
        d.named(resetExercise, "exercise", "1");
        NodeGraph.Node resetHearts = d.after(resetExercise, NodeGraph.Kind.SET_NUMBER, 7);
        d.named(resetHearts, "hearts", "3");
        NodeGraph.Node resetSelected = d.after(resetHearts, NodeGraph.Kind.SET_NUMBER, 8);
        d.named(resetSelected, "selected", "0");
        NodeGraph.Node resetCount = d.after(resetSelected, NodeGraph.Kind.SET_NUMBER, 8);
        d.named(resetCount, "count");
        d.feed(resetCount, 0, d.namedValue(NodeGraph.Kind.CALL_NUMBER, resetCount, "game.academy:exerciseCount"));
        NodeGraph.Node enter = d.after(resetCount, NodeGraph.Kind.SET_TEXT, 9);
        d.named(enter, "screen", "lesson");
        NodeGraph.Node beep = d.after(enter, NodeGraph.Kind.CALL_FUNCTION_ARG, 9);
        d.named(beep, "game.ui:beep");
        d.inputs(beep, "2");
        NodeGraph.Node exampleIf = d.after(unitIf, NodeGraph.Kind.IF, 6);
        d.feed(exampleIf, 0, d.between(exampleIf, d.get(exampleIf, "home"), "21", "29"));
        NodeGraph.Node run = d.body(exampleIf, 1, NodeGraph.Kind.CALL_FUNCTION_ARG, 5, 110f);
        d.named(run, "game.academy:runExample");
        d.feed(run, 0, d.get(run, "home"));

        // lesson: choose an answer, then CHECK
        NodeGraph.Node lessonTap = d.body(homeTap, 2, NodeGraph.Kind.IF_ELSE, 3, 1500f);
        d.feed(lessonTap, 0, d.isScreen(lessonTap, "lesson"));
        NodeGraph.Node chooseIf = d.body(lessonTap, 1, NodeGraph.Kind.IF, 4, 110f);
        d.feed(chooseIf, 0, d.betweenVariable(chooseIf, d.get(chooseIf, "tapped"), d.get(chooseIf, "count")));
        NodeGraph.Node choose = d.body(chooseIf, 1, NodeGraph.Kind.SET_NUMBER, 5, 110f);
        d.named(choose, "selected");
        d.feed(choose, 0, d.get(choose, "tapped"));
        NodeGraph.Node chooseBeep = d.after(choose, NodeGraph.Kind.CALL_FUNCTION_ARG, 5);
        d.named(chooseBeep, "game.ui:beep");
        d.inputs(chooseBeep, "2");
        NodeGraph.Node checkTap = d.after(chooseIf, NodeGraph.Kind.IF, 6);
        NodeGraph.Node checkCond = d.value(NodeGraph.Kind.AND, checkTap);
        d.feed(checkCond, 0, d.equalsNumber(checkTap, d.get(checkTap, "tapped"), "10"));
        NodeGraph.Node hasChoice = d.value(NodeGraph.Kind.GREATER, checkTap, "", "0");
        d.feed(hasChoice, 0, d.get(checkTap, "selected"));
        d.feed(checkCond, 1, hasChoice);
        d.feed(checkTap, 0, checkCond);
        NodeGraph.Node judge = d.body(checkTap, 1, NodeGraph.Kind.SET_BOOLEAN, 5, 110f);
        d.named(judge, "good");
        NodeGraph.Node answer = d.value(NodeGraph.Kind.EQUAL_NUMBER, judge);
        d.feed(answer, 0, d.get(judge, "selected"));
        d.feed(answer, 1, d.namedValue(NodeGraph.Kind.CALL_NUMBER, judge, "game.academy:answer"));
        d.feed(judge, 0, answer);
        NodeGraph.Node goodIf = d.after(judge, NodeGraph.Kind.IF_ELSE, 6);
        d.feed(goodIf, 0, d.getBoolean(goodIf, "good"));
        NodeGraph.Node gain = d.body(goodIf, 1, NodeGraph.Kind.INCREASE_VARIABLE, 7, 110f);
        d.named(gain, "xp");
        d.inputs(gain, "10");
        NodeGraph.Node goodBeep = d.after(gain, NodeGraph.Kind.CALL_FUNCTION_ARG, 7);
        d.named(goodBeep, "game.ui:beep");
        d.inputs(goodBeep, "1");
        NodeGraph.Node lose = d.body(goodIf, 2, NodeGraph.Kind.DECREASE_VARIABLE, 7, 220f);
        d.named(lose, "hearts");
        d.inputs(lose, "1");
        NodeGraph.Node badBeep = d.after(lose, NodeGraph.Kind.CALL_FUNCTION_ARG, 7);
        d.named(badBeep, "game.ui:beep");
        d.inputs(badBeep, "0");
        NodeGraph.Node toFeedback = d.after(goodIf, NodeGraph.Kind.SET_TEXT, 6);
        d.named(toFeedback, "screen", "feedback");

        // feedback: CONTINUE
        NodeGraph.Node feedbackTap = d.body(lessonTap, 2, NodeGraph.Kind.IF_ELSE, 3, 1100f);
        d.feed(feedbackTap, 0, d.isScreen(feedbackTap, "feedback"));
        NodeGraph.Node continueIf = d.body(feedbackTap, 1, NodeGraph.Kind.IF, 4, 110f);
        d.feed(continueIf, 0, d.equalsNumber(continueIf, d.get(continueIf, "tapped"), "10"));
        NodeGraph.Node deadCheck = d.body(continueIf, 1, NodeGraph.Kind.IF_ELSE, 5, 110f);
        NodeGraph.Node noHearts = d.value(NodeGraph.Kind.LESS_EQUAL, deadCheck, "", "0");
        d.feed(noHearts, 0, d.get(deadCheck, "hearts"));
        d.feed(deadCheck, 0, noHearts);
        NodeGraph.Node toDead = d.body(deadCheck, 1, NodeGraph.Kind.SET_TEXT, 6, 110f);
        d.named(toDead, "screen", "dead");
        NodeGraph.Node wasGood = d.body(deadCheck, 2, NodeGraph.Kind.IF_ELSE, 5, 220f);
        d.feed(wasGood, 0, d.getBoolean(wasGood, "good"));
        NodeGraph.Node advance = d.body(wasGood, 1, NodeGraph.Kind.INCREASE_VARIABLE, 6, 110f);
        d.named(advance, "exercise");
        d.inputs(advance, "1");
        NodeGraph.Node lastIf = d.after(advance, NodeGraph.Kind.IF_ELSE, 6);
        NodeGraph.Node pastEnd = d.value(NodeGraph.Kind.GREATER, lastIf);
        d.feed(pastEnd, 0, d.get(lastIf, "exercise"));
        d.feed(pastEnd, 1, d.get(lastIf, "count"));
        d.feed(lastIf, 0, pastEnd);
        NodeGraph.Node toDone = d.body(lastIf, 1, NodeGraph.Kind.SET_TEXT, 7, 110f);
        d.named(toDone, "screen", "done");
        NodeGraph.Node complete = d.after(toDone, NodeGraph.Kind.CALL_FUNCTION_ARG2, 7);
        d.named(complete, "game.progress:complete");
        d.feed(complete, 0, d.get(complete, "unit"));
        d.feed(complete, 1, d.get(complete, "lesson"));
        NodeGraph.Node saveXp = d.after(complete, NodeGraph.Kind.CALL_FUNCTION_ARG, 7);
        d.named(saveXp, "game.progress:setXp");
        d.feed(saveXp, 0, d.get(saveXp, "xp"));
        NodeGraph.Node openNext = d.body(lastIf, 2, NodeGraph.Kind.CALL_FUNCTION_ARG, 7, 220f);
        d.named(openNext, "game.academy:openExercise");
        d.feed(openNext, 0, d.get(openNext, "exercise"));
        NodeGraph.Node backToLesson = d.after(openNext, NodeGraph.Kind.SET_TEXT, 7);
        d.named(backToLesson, "screen", "lesson");
        NodeGraph.Node retry = d.body(wasGood, 2, NodeGraph.Kind.SET_TEXT, 6, 220f);
        d.named(retry, "screen", "lesson");
        NodeGraph.Node clearChoice = d.after(wasGood, NodeGraph.Kind.SET_NUMBER, 5);
        d.named(clearChoice, "selected", "0");

        // done: CONTINUE goes home
        NodeGraph.Node doneTap = d.body(feedbackTap, 2, NodeGraph.Kind.IF_ELSE, 3, 900f);
        d.feed(doneTap, 0, d.isScreen(doneTap, "done"));
        NodeGraph.Node doneContinue = d.body(doneTap, 1, NodeGraph.Kind.IF, 4, 110f);
        d.feed(doneContinue, 0, d.equalsNumber(doneContinue, d.get(doneContinue, "tapped"), "10"));
        NodeGraph.Node toHome = d.body(doneContinue, 1, NodeGraph.Kind.SET_TEXT, 5, 110f);
        d.named(toHome, "screen", "home");

        // dead: TRY AGAIN restarts the lesson
        NodeGraph.Node deadTap = d.body(doneTap, 2, NodeGraph.Kind.IF, 3, 400f);
        d.feed(deadTap, 0, d.isScreen(deadTap, "dead"));
        NodeGraph.Node retryTap = d.body(deadTap, 1, NodeGraph.Kind.IF, 4, 110f);
        d.feed(retryTap, 0, d.equalsNumber(retryTap, d.get(retryTap, "tapped"), "10"));
        NodeGraph.Node againHearts = d.body(retryTap, 1, NodeGraph.Kind.SET_NUMBER, 5, 110f);
        d.named(againHearts, "hearts", "3");
        NodeGraph.Node againExercise = d.after(againHearts, NodeGraph.Kind.SET_NUMBER, 5);
        d.named(againExercise, "exercise", "1");
        NodeGraph.Node againOpen = d.after(againExercise, NodeGraph.Kind.CALL_FUNCTION_ARG, 5);
        d.named(againOpen, "game.academy:openExercise");
        d.inputs(againOpen, "1");
        NodeGraph.Node againLesson = d.after(againOpen, NodeGraph.Kind.SET_TEXT, 6);
        d.named(againLesson, "screen", "lesson");
        NodeGraph.Node againChoice = d.after(againLesson, NodeGraph.Kind.SET_NUMBER, 6);
        d.named(againChoice, "selected", "0");

        return d;
    }

    /** The "Blank game" template: the smallest diagram that already runs and draws. */
    Diagram blank() {
        Diagram d = new Diagram("Blank game");
        NodeGraph.Node load = d.event(NodeGraph.Kind.LOAD, 260f);
        d.named(d.after(load, NodeGraph.Kind.PRINT, 1), "Game loaded - open this diagram and add nodes");
        NodeGraph.Node draw = d.event(NodeGraph.Kind.DRAW, 260f);
        NodeGraph.Node rectangle = d.after(draw, NodeGraph.Kind.GRAPHICS_RECTANGLE, 1);
        d.inputs(rectangle, "160", "300", "80", "60");
        NodeGraph.Node message = d.after(rectangle, NodeGraph.Kind.GRAPHICS_PRINT, 2);
        d.inputs(message, "My first game", "175", "320");
        return d;
    }

    public static void main(String[] args) throws IOException {
        Path luaRoot = Paths.get(args.length > 0 ? args[0] : "app/src/normal/assets/templates/node-academy");
        Path nodeRoot = Paths.get(args.length > 1 ? args[1] : "app/src/normal/assets/templates/node-academy-nodes");
        NodeAcademy academy = new NodeAcademy(luaRoot, nodeRoot);
        academy.write("examples/01_hello.lua", academy.hello());
        academy.write("examples/02_events.lua", academy.events());
        academy.write("examples/03_variables.lua", academy.variables());
        academy.write("examples/04_decisions.lua", academy.decisions());
        academy.write("examples/05_loops.lua", academy.loops());
        academy.write("examples/06_input.lua", academy.input());
        academy.write("examples/07_lists.lua", academy.lists());
        academy.write("examples/08_random.lua", academy.random());
        academy.write("examples/09_mini_game.lua", academy.miniGame());
        academy.write("main.lua", academy.game());
        NodeAcademy blank = new NodeAcademy(Paths.get("app/src/normal/assets/templates/blank"),
            Paths.get("app/src/normal/assets/templates/blank-nodes"));
        blank.write("main.lua", blank.blank());
        System.out.println("NODE ACADEMY GENERATED");
    }
}
