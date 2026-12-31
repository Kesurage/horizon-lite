package org.love2d.android;

import java.nio.file.Files;
import java.nio.file.Paths;

/** Standalone check of the v1.10 node kinds: encode/decode round trip, generated Lua, scope errors. */
public class NodeGenTest {
    static void in(NodeGraph g, NodeGraph.Node n, int port, String v) {
        if (!g.setInputText(n, port, v)) throw new AssertionError("input " + port + " rejected on " + n.kind);
    }

    public static void main(String[] args) throws Exception {
        NodeGraph g = new NodeGraph();
        NodeGraph.Node kp = g.add(NodeGraph.Kind.KEY_PRESSED, 40, 40);
        NodeGraph.Node key = g.add(NodeGraph.Kind.KEY_VALUE, 40, 300);
        NodeGraph.Node eq = g.add(NodeGraph.Kind.EQUAL, 240, 300);
        g.connectData(key, eq, 0); in(g, eq, 1, "left");
        NodeGraph.Node iff = g.add(NodeGraph.Kind.IF, 240, 40); g.connect(kp, iff); g.connectData(eq, iff, 0);
        NodeGraph.Node join = g.add(NodeGraph.Kind.JOIN, 440, 300); g.connectData(key, join, 0); in(g, join, 1, "!");
        NodeGraph.Node pr = g.add(NodeGraph.Kind.GRAPHICS_PRINT, 440, 40); g.connect(iff, pr, 1); g.connectData(join, pr, 0);
        NodeGraph.Node upd = g.add(NodeGraph.Kind.UPDATE, 40, 500);
        NodeGraph.Node rnd = g.add(NodeGraph.Kind.RANDOM, 240, 700); in(g, rnd, 0, "3"); in(g, rnd, 1, "6");
        NodeGraph.Node loop = g.add(NodeGraph.Kind.FOR, 240, 500); g.connect(upd, loop); g.connectData(rnd, loop, 0);
        NodeGraph.Node idx = g.add(NodeGraph.Kind.LOOP_INDEX, 440, 700);
        NodeGraph.Node mult = g.add(NodeGraph.Kind.MULTIPLY, 440, 760); g.connectData(idx, mult, 0); in(g, mult, 1, "10");
        NodeGraph.Node pr2 = g.add(NodeGraph.Kind.PRINT, 440, 500); g.connect(loop, pr2, 1); g.connectData(mult, pr2, 0);
        NodeGraph.Node mp = g.add(NodeGraph.Kind.MOUSE_PRESSED, 40, 900);
        NodeGraph.Node mx = g.add(NodeGraph.Kind.MOUSE_X, 240, 1000);
        NodeGraph.Node setx = g.add(NodeGraph.Kind.SET_NUMBER, 240, 900); g.setText(setx, "lastX");
        g.connect(mp, setx); g.connectData(mx, setx, 0);
        NodeGraph.Node draw = g.add(NodeGraph.Kind.DRAW, 40, 1100);
        NodeGraph.Node clock = g.add(NodeGraph.Kind.CALL_NUMBER, 240, 1200); g.setText(clock, "os.clock");
        NodeGraph.Node toText = g.add(NodeGraph.Kind.NUMBER_TO_TEXT, 440, 1200); g.connectData(clock, toText, 0);
        NodeGraph.Node join2 = g.add(NodeGraph.Kind.JOIN, 440, 1260); g.connectData(toText, join2, 0); in(g, join2, 1, " s");
        NodeGraph.Node len = g.add(NodeGraph.Kind.TEXT_LENGTH, 440, 1320); g.connectData(join2, len, 0);
        NodeGraph.Node printf = g.add(NodeGraph.Kind.PRINTF, 440, 1100); g.connect(draw, printf);
        g.connectData(join2, printf, 0); in(g, printf, 3, "200");
        NodeGraph.Node p2 = g.add(NodeGraph.Kind.GRAPHICS_PRINT, 640, 1100); g.connect(printf, p2); g.connectData(len, p2, 0);
        NodeGraph.Node setf = g.add(NodeGraph.Kind.SET_NEW_FONT, 840, 1100); g.connect(p2, setf); in(g, setf, 0, "28");
        NodeGraph.Node call2 = g.add(NodeGraph.Kind.CALL_FUNCTION_ARG2, 1040, 1100); g.connect(setf, call2);
        g.setText(call2, "game.ui:box"); in(g, call2, 0, "10"); in(g, call2, 1, "20");
        NodeGraph.Node vib = g.add(NodeGraph.Kind.VIBRATE, 1240, 1100); g.connect(call2, vib); in(g, vib, 0, "0.2");
        NodeGraph.Node kd = g.add(NodeGraph.Kind.KEY_DOWN, 1240, 1200); in(g, kd, 0, "space");
        NodeGraph.Node iff2 = g.add(NodeGraph.Kind.IF, 1440, 1100); g.connect(vib, iff2); g.connectData(kd, iff2, 0);
        NodeGraph.Node mxn = g.add(NodeGraph.Kind.MOUSE_X_NOW, 1440, 1200);
        NodeGraph.Node pr3 = g.add(NodeGraph.Kind.PRINT, 1640, 1100); g.connect(iff2, pr3, 1); g.connectData(mxn, pr3, 0);
        NodeGraph.Node fl = g.add(NodeGraph.Kind.FLOOR, 1640, 1200); g.connectData(mxn, fl, 0); in(g, fl, 0, "1.7");
        NodeGraph.Node t2n = g.add(NodeGraph.Kind.TEXT_TO_NUMBER, 1640, 1260); in(g, t2n, 0, "42");
        NodeGraph.Node sum = g.add(NodeGraph.Kind.ADD, 1840, 1200); g.connectData(fl, sum, 0); g.connectData(t2n, sum, 1);
        NodeGraph.Node pr4 = g.add(NodeGraph.Kind.PRINT, 1840, 1100); g.connect(pr3, pr4); g.connectData(sum, pr4, 0);
        NodeGraph.Node ct = g.add(NodeGraph.Kind.CALL_TEXT_WITH, 1840, 1260); g.setText(ct, "game.ui:label"); g.connectData(sum, ct, 0);
        NodeGraph.Node pr5 = g.add(NodeGraph.Kind.PRINT, 2040, 1100); g.connect(pr4, pr5); g.connectData(ct, pr5, 0);
        NodeGraph.Node title = g.add(NodeGraph.Kind.WINDOW_TITLE, 2240, 1100); g.connect(pr5, title); in(g, title, 0, "Nodes");

        String enc = NodeGraphStore.encode(g);
        NodeGraph g2 = NodeGraphStore.decode(enc);
        String code = g2.preview().code;
        if (g2.preview().invalidDeltaScope || g2.preview().tooLarge) throw new AssertionError("round trip preview invalid");
        Files.write(Paths.get(args[0]), code.getBytes("UTF-8"));
        System.out.println(code);

        NodeGraph bad = new NodeGraph();
        NodeGraph.Node d = bad.add(NodeGraph.Kind.DRAW, 0, 0);
        NodeGraph.Node k = bad.add(NodeGraph.Kind.KEY_VALUE, 0, 100);
        NodeGraph.Node p = bad.add(NodeGraph.Kind.PRINT, 100, 0);
        bad.connect(d, p); bad.connectData(k, p, 0);
        check(bad.preview().invalidDeltaScope, "key inside love.draw must be rejected");
        NodeGraph bad2 = new NodeGraph();
        NodeGraph.Node u = bad2.add(NodeGraph.Kind.UPDATE, 0, 0);
        NodeGraph.Node f = bad2.add(NodeGraph.Kind.FOR, 100, 0); bad2.connect(u, f); bad2.setInputText(f, 0, "3");
        NodeGraph.Node ix = bad2.add(NodeGraph.Kind.LOOP_INDEX, 100, 200);
        NodeGraph.Node after = bad2.add(NodeGraph.Kind.PRINT, 300, 0); bad2.connect(f, after); bad2.connectData(ix, after, 0);
        check(bad2.preview().invalidDeltaScope, "index after the loop must be rejected");
        NodeGraph ok2 = new NodeGraph();
        NodeGraph.Node u2 = ok2.add(NodeGraph.Kind.UPDATE, 0, 0);
        NodeGraph.Node f2 = ok2.add(NodeGraph.Kind.FOR, 100, 0); ok2.connect(u2, f2); ok2.setInputText(f2, 0, "3");
        NodeGraph.Node ix2 = ok2.add(NodeGraph.Kind.LOOP_INDEX, 100, 200);
        NodeGraph.Node inside = ok2.add(NodeGraph.Kind.PRINT, 300, 100); ok2.connect(f2, inside, 1); ok2.connectData(ix2, inside, 0);
        check(!ok2.preview().invalidDeltaScope, "index inside the loop must be accepted");
        NodeGraph ok3 = new NodeGraph();
        NodeGraph.Node kp3 = ok3.add(NodeGraph.Kind.KEY_PRESSED, 0, 0);
        NodeGraph.Node k3 = ok3.add(NodeGraph.Kind.KEY_VALUE, 0, 100);
        NodeGraph.Node p3 = ok3.add(NodeGraph.Kind.PRINT, 100, 0); ok3.connect(kp3, p3); ok3.connectData(k3, p3, 0);
        check(!ok3.preview().invalidDeltaScope, "key inside love.keypressed must be accepted");
        System.out.println("NODE GEN TESTS PASSED");
    }

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
