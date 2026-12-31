package org.love2d.android;

import java.nio.file.*;

/** Generates the real Lua for the guide's worked examples (run from the repo root). */
public class GuideExamples {
    static void emit(String name, NodeGraph g) throws Exception {
        NodeGraph.Preview p = g.preview();
        if (p.invalidDeltaScope || p.tooLarge) throw new IllegalStateException(name + " invalid: " + p.scopeKind);
        Files.write(Paths.get("build/guide/" + name + ".lua"), p.code.getBytes("UTF-8"));
        Files.write(Paths.get("build/guide/" + name + ".nodes"), NodeGraphStore.encode(g).getBytes("UTF-8"));
        System.out.println("== " + name + " (" + g.nodes().size() + " nodes)\n" + p.code);
    }

    public static void main(String[] a) throws Exception {
        Files.createDirectories(Paths.get("build/guide"));

        // 1. Starter: draw a rectangle and text; print once on load.
        NodeGraph s = new NodeGraph();
        NodeGraph.Node draw = s.add(NodeGraph.Kind.DRAW, 40, 40);
        NodeGraph.Node rect = s.add(NodeGraph.Kind.GRAPHICS_RECTANGLE, 260, 40);
        s.setInputText(rect, 0, "140"); s.setInputText(rect, 1, "300"); s.setInputText(rect, 2, "80"); s.setInputText(rect, 3, "60");
        NodeGraph.Node text = s.add(NodeGraph.Kind.GRAPHICS_PRINT, 480, 40);
        s.setInputText(text, 0, "My first game"); s.setInputText(text, 1, "155"); s.setInputText(text, 2, "320");
        s.connect(draw, rect); s.connect(rect, text);
        NodeGraph.Node load = s.add(NodeGraph.Kind.LOAD, 40, 220);
        NodeGraph.Node hello = s.add(NodeGraph.Kind.PRINT, 260, 220);
        s.setText(hello, "Game loaded");
        s.connect(load, hello);
        emit("starter", s);

        // 2. Score module: functions other Lua can require().
        NodeGraph m = new NodeGraph();
        NodeGraph.Node reset = m.add(NodeGraph.Kind.FUNCTION, 40, 40);
        m.setText(reset, "reset");
        NodeGraph.Node zero = m.add(NodeGraph.Kind.SET_NUMBER, 260, 40);
        m.setText(zero, "score"); m.setInputText(zero, 0, "0");
        m.connect(reset, zero);
        NodeGraph.Node add = m.add(NodeGraph.Kind.FUNCTION, 40, 200);
        m.setText(add, "addPoints");
        NodeGraph.Node inc = m.add(NodeGraph.Kind.INCREASE_VARIABLE, 260, 200);
        m.setText(inc, "score"); m.setInputText(inc, 0, "10");
        m.connect(add, inc);
        NodeGraph.Node get = m.add(NodeGraph.Kind.FUNCTION, 40, 360);
        m.setText(get, "getScore");
        NodeGraph.Node read = m.add(NodeGraph.Kind.GET_NUMBER, 260, 460);
        m.setText(read, "score");
        NodeGraph.Node ret = m.add(NodeGraph.Kind.RETURN_NUMBER, 480, 360);
        m.connect(get, ret); m.connectData(read, ret, 0);
        emit("score_module", m);

        // 3. Tap the dot: main.lua in nodes, using the score module.
        NodeGraph t = new NodeGraph();
        NodeGraph.Node tload = t.add(NodeGraph.Kind.LOAD, 40, 40);
        NodeGraph.Node callReset = t.add(NodeGraph.Kind.CALL_FUNCTION, 260, 40);
        t.setText(callReset, "score:reset");
        t.connect(tload, callReset);
        NodeGraph.Node setX = t.add(NodeGraph.Kind.SET_NUMBER, 480, 40);
        t.setText(setX, "dotX");
        NodeGraph.Node rx = t.add(NodeGraph.Kind.RANDOM, 480, 180);
        t.setInputText(rx, 0, "20"); t.setInputText(rx, 1, "380");
        t.connect(callReset, setX); t.connectData(rx, setX, 0);
        NodeGraph.Node setY = t.add(NodeGraph.Kind.SET_NUMBER, 700, 40);
        t.setText(setY, "dotY");
        NodeGraph.Node ry = t.add(NodeGraph.Kind.RANDOM, 700, 180);
        t.setInputText(ry, 0, "40"); t.setInputText(ry, 1, "740");
        t.connect(setX, setY); t.connectData(ry, setY, 0);
        NodeGraph.Node tdraw = t.add(NodeGraph.Kind.DRAW, 40, 340);
        NodeGraph.Node circle = t.add(NodeGraph.Kind.GRAPHICS_CIRCLE, 260, 340);
        NodeGraph.Node gx = t.add(NodeGraph.Kind.GET_NUMBER, 260, 480); t.setText(gx, "dotX");
        NodeGraph.Node gy = t.add(NodeGraph.Kind.GET_NUMBER, 260, 600); t.setText(gy, "dotY");
        t.connectData(gx, circle, 0); t.connectData(gy, circle, 1); t.setInputText(circle, 2, "24");
        t.connect(tdraw, circle);
        NodeGraph.Node label = t.add(NodeGraph.Kind.GRAPHICS_PRINT, 480, 340);
        NodeGraph.Node score = t.add(NodeGraph.Kind.CALL_NUMBER, 480, 480);
        t.setText(score, "score:getScore");
        NodeGraph.Node join = t.add(NodeGraph.Kind.JOIN, 480, 600);
        t.setInputText(join, 0, "Score: ");
        t.connectData(score, join, 1);
        t.connectData(join, label, 0); t.setInputText(label, 1, "20"); t.setInputText(label, 2, "40");
        t.connect(circle, label);
        NodeGraph.Node touch = t.add(NodeGraph.Kind.TOUCH_PRESSED, 40, 760);
        NodeGraph.Node nearX = t.add(NodeGraph.Kind.LESS_EQUAL, 260, 900);
        NodeGraph.Node dx = t.add(NodeGraph.Kind.ABS, 260, 1020);
        NodeGraph.Node sub = t.add(NodeGraph.Kind.SUBTRACT, 260, 1140);
        NodeGraph.Node tx = t.add(NodeGraph.Kind.TOUCH_X, 260, 1260);
        NodeGraph.Node gx2 = t.add(NodeGraph.Kind.GET_NUMBER, 260, 1380); t.setText(gx2, "dotX");
        t.connectData(sub, dx, 0); t.setInputText(dx, 0, ""); t.setInputText(nearX, 1, "30");
        t.connectData(tx, sub, 0); t.connectData(gx2, sub, 1);
        t.connectData(dx, nearX, 0);
        NodeGraph.Node decide = t.add(NodeGraph.Kind.IF, 480, 760);
        t.connect(touch, decide); t.connectData(nearX, decide, 0);
        NodeGraph.Node hit = t.add(NodeGraph.Kind.CALL_FUNCTION, 700, 700);
        t.setText(hit, "score:addPoints");
        t.connect(decide, hit, 1);
        NodeGraph.Node again = t.add(NodeGraph.Kind.SET_NUMBER, 920, 700);
        t.setText(again, "dotX");
        NodeGraph.Node rx2 = t.add(NodeGraph.Kind.RANDOM, 920, 840);
        t.setInputText(rx2, 0, "20"); t.setInputText(rx2, 1, "380");
        t.connect(hit, again); t.connectData(rx2, again, 0);
        emit("tap_the_dot", t);
    }
}
