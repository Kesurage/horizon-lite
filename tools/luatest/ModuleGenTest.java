package org.love2d.android;
import java.nio.file.*;
public class ModuleGenTest {
    public static void main(String[] a) throws Exception {
        NodeGraph g = new NodeGraph();
        NodeGraph.Node fn = g.add(NodeGraph.Kind.FUNCTION, 40, 40);
        g.setText(fn, "reset");
        NodeGraph.Node set = g.add(NodeGraph.Kind.SET_NUMBER, 260, 40);
        g.setText(set, "score");
        g.connect(fn, set);
        NodeGraph.Node ret = g.add(NodeGraph.Kind.RETURN_NUMBER, 460, 40);
        NodeGraph.Node expr = g.add(NodeGraph.Kind.EXPRESSION_NUMBER, 260, 160);
        g.setText(expr, "love.timer.getTime() * 2 + 1");
        g.connect(set, ret);
        g.connectData(expr, ret, 0);
        NodeGraph.Node fn2 = g.add(NodeGraph.Kind.FUNCTION, 40, 300);
        g.setText(fn2, "spin");
        NodeGraph.Node loop = g.add(NodeGraph.Kind.WHILE, 260, 300);
        NodeGraph.Node cond = g.add(NodeGraph.Kind.LESS, 260, 420);
        g.setInputText(cond, 1, "3");
        NodeGraph.Node get = g.add(NodeGraph.Kind.GET_NUMBER, 140, 520);
        g.setText(get, "score");
        g.connect(fn2, loop); g.connectData(cond, loop, 0); g.connectData(get, cond, 0);
        NodeGraph.Node inc = g.add(NodeGraph.Kind.INCREASE_VARIABLE, 460, 360);
        g.setText(inc, "score"); g.connect(loop, inc, 1);
        NodeGraph.Node text = g.add(NodeGraph.Kind.EXPRESSION_TEXT, 460, 520);
        g.setText(text, "\"points: \" .. tostring(1 + 1)");
        NodeGraph.Node print = g.add(NodeGraph.Kind.PRINT, 660, 360);
        g.connect(inc, print); g.connectData(text, print, 0);
        NodeGraph.Node bad = g.add(NodeGraph.Kind.FUNCTION, 40, 700);
        if (g.setText(bad, "1 bad")) System.out.println("FAIL: invalid name accepted");
        g.remove(bad);
        String enc = NodeGraphStore.encode(g);
        NodeGraph g2 = NodeGraphStore.decode(enc);
        NodeGraph.Preview p = g2.preview();
        if (p.invalidDeltaScope || p.tooLarge) throw new AssertionError("preview invalid " + p.scopeKind);
        Files.write(Paths.get(a[0]), p.code.getBytes("UTF-8"));
        System.out.println(p.code);
        System.out.println("disconnected=" + p.disconnectedActions);
    }
}
