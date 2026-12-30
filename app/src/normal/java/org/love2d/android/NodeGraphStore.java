// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Portable diagram text codec. The existing SAF editor storage owns all file I/O. */
final class NodeGraphStore {
    static final String DIRECTORY = ".codelove";
    private static final String HEADER = "CLNODE1\n";
    private static final String DATA_HEADER = "CLNODE2\n";
    private static final String PORT_HEADER = "CLNODE3\n";
    private static final String FLOW_HEADER = "CLNODE4\n";
    private static final String ANNOTATION_HEADER = "CLNODE5\n";
    // Version 6 uses the annotation-capable layout with lazy operator evaluation.
    private static final String LAZY_HEADER = "CLNODE6\n";
    private static final String PROPERTY_HEADER = "CLNODE7\n";
    private static final int MAX_BYTES = 512 * 1024;

    private NodeGraphStore() {}


    /** Unreadable source or malformed metadata does not authorize deletion. */
    static boolean obsoleteForSource(String metadata, String current) throws IOException {
        if (metadata == null || current == null) return false;
        NodeGraph.Preview preview = decode(metadata).preview();
        if (preview.invalidDeltaScope) throw new IOException("Invalid love.update delta scope");
        if (preview.tooLarge) throw new IOException("Generated diagram source exceeds editor limit");
        return !preview.code.equals(current);
    }

    static String encode(NodeGraph graph) throws IOException {
        List<NodeGraph.Node> nodes = graph.nodes();
        int version = 1;
        for (NodeGraph.Node node : nodes) {
            if (node.kind.isFlow()) { version = 4; break; }
            if (node.kind.inputCount() > 1 || node.kind.hasNamedParameter() || node.kind.operator != null)
                version = 3;
            else if (version < 2 && (node.kind.isValue() || node.dataSource() != null)) version = 2;
        }
        if (!graph.annotations().isEmpty()) version = 5;
        if (graph.usesLazyExpressions()) version = 6;
        for (NodeGraph.Node node : nodes) if (node.usesProperties()) version = 7;
        StringBuilder out = new StringBuilder(version == 7 ? PROPERTY_HEADER : version == 6 ? LAZY_HEADER : version == 5 ? ANNOTATION_HEADER : version == 4 ? FLOW_HEADER
                : version == 3 ? PORT_HEADER : version == 2 ? DATA_HEADER : HEADER);
        out.append(nodes.size()).append('\n');
        for (NodeGraph.Node node : nodes) {
            out.append(node.kind.name()).append(' ').append(node.x).append(' ')
                    .append(node.y).append(' ').append(index(nodes, node.next)).append(' ');
            if (version == 2) out.append(index(nodes, node.dataSource())).append(' ');
            if (version >= 3) {
                if (version >= 4) {
                    int outputs = node.kind.executionOutputCount();
                    out.append(outputs > 1 ? index(nodes, node.executionTarget(1)) : -1).append(' ')
                            .append(outputs > 2 ? index(nodes, node.executionTarget(2)) : -1).append(' ');
                }
                out.append(node.kind.inputCount()).append(' ');
                writeValue(out, node.kind.inputCount() == 0 || node.kind.hasNamedParameter() ? node.text() : "");
                if (node.kind == NodeGraph.Kind.SET_TABLE) {
                    out.append(node.properties().size()).append('\n');
                    for (NodeGraph.Property field : node.properties()) {
                        out.append(field.name()).append(' ').append(field.type().name()).append(' ');
                        writeValue(out, field.value());
                    }
                }
                for (int i = 0; i < node.kind.inputCount(); i++) {
                    out.append(index(nodes, node.dataSource(i))).append(' ');
                    writeValue(out, node.inputText(i));
                }
            } else writeValue(out, node.text());
        }
        if (version >= 5) {
            out.append(graph.annotations().size()).append('\n');
            for (NodeGraph.Annotation annotation : graph.annotations()) {
                out.append("GROUP").append(' ')
                        .append(annotation.x).append(' ').append(annotation.y).append(' ')
                        .append(annotation.width).append(' ').append(annotation.height).append(' ');
                writeValue(out, annotation.text);
            }
        }
        String text = out.toString();
        if (text.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IOException("Diagram exceeds editor size limit");
        return text;
    }

    private static int index(List<NodeGraph.Node> nodes, NodeGraph.Node node) {
        return node == null ? -1 : nodes.indexOf(node);
    }

    private static void writeValue(StringBuilder out, String value) {
        String escaped = value.replace("\\", "\\\\").replace("\0", "\\0");
        out.append(escaped.length()).append('\n').append(escaped).append('\n');
    }

    private static final class Reader {
        final String text;
        int pos;
        Reader(String text, int pos) { this.text = text; this.pos = pos; }

        String line() throws IOException {
            int end = text.indexOf('\n', pos);
            if (end < 0) throw new IOException("Missing record");
            String result = text.substring(pos, end);
            pos = end + 1;
            return result;
        }

        String value(int length) throws IOException {
            if (length < 0 || length > NodeGraph.MAX_TEXT_LENGTH * 2
                    || length >= text.length() - pos || text.charAt(pos + length) != '\n')
                throw new IOException("Invalid parameter length");
            StringBuilder value = new StringBuilder();
            int end = pos + length;
            while (pos < end) {
                char ch = text.charAt(pos++);
                if (ch == '\\') {
                    if (pos >= end) throw new IOException("Incomplete escape");
                    char escaped = text.charAt(pos++);
                    if (escaped == '0') ch = 0;
                    else if (escaped == '\\') ch = '\\';
                    else throw new IOException("Invalid escape");
                }
                value.append(ch);
            }
            pos++;
            return value.toString();
        }
    }

    private static int edge(String value, int count) throws IOException {
        int index = Integer.parseInt(value);
        if (index < -1 || index >= count) throw new IOException("Invalid connection index");
        return index;
    }

    static NodeGraph decode(String text) throws IOException {
        if (text == null || text.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IOException("Unknown or oversized diagram");
        int version = text.startsWith(HEADER) ? 1 : text.startsWith(DATA_HEADER) ? 2
                : text.startsWith(PORT_HEADER) ? 3 : text.startsWith(FLOW_HEADER) ? 4 : text.startsWith(ANNOTATION_HEADER) ? 5 : text.startsWith(LAZY_HEADER) ? 6
                : text.startsWith(PROPERTY_HEADER) ? 7 : 0;
        if (version == 0) throw new IOException("Unknown diagram version");
        NodeGraph graph = new NodeGraph();
        Reader reader = new Reader(text, HEADER.length());
        try {
            int count = Integer.parseInt(reader.line());
            if (count < 0 || count > NodeGraph.MAX_NODES) throw new IOException("Invalid node count");
            int[][] edges = new int[count][3];
            int[][] sources = new int[count][];
            for (int i = 0; i < count; i++) {
                String[] parts = reader.line().split(" ", -1);
                if (parts.length != (version == 1 ? 5 : version >= 4 ? 8 : 6)) throw new IOException("Invalid node header");
                NodeGraph.Kind kind = NodeGraph.Kind.valueOf(parts[0]);
                if ((version < 4 && kind.isFlow()) || (version == 1 && kind.isValue()) || (version < 3 && (kind.inputCount() > 1 || kind.hasNamedParameter() || kind.operator != null)))
                    throw new IOException("Node incompatible with diagram version");
                NodeGraph.Node node = graph.add(kind, Float.parseFloat(parts[1]), Float.parseFloat(parts[2]));
                if (node == null) throw new IOException("Invalid node");
                java.util.Arrays.fill(edges[i], -1);
                edges[i][0] = edge(parts[3], count);
                if (version >= 4) {
                    edges[i][1] = edge(parts[4], count);
                    edges[i][2] = edge(parts[5], count);
                    for (int port = 0; port < 3; port++)
                        if (port >= kind.executionOutputCount() && edges[i][port] != -1)
                            throw new IOException("Unexpected execution output");
                }
                sources[i] = new int[kind.inputCount()];
                java.util.Arrays.fill(sources[i], -1);
                String value = reader.value(Integer.parseInt(parts[version == 1 ? 4 : version >= 4 ? 7 : 5]));
                if (version >= 3) {
                    if (Integer.parseInt(parts[version >= 4 ? 6 : 4]) != kind.inputCount())
                        throw new IOException("Invalid port count");
                    if (kind.inputCount() > 0 && !kind.hasNamedParameter()) {
                        if (!value.isEmpty()) throw new IOException("Unexpected literal");
                    } else if (kind.parameterType != null ? !graph.setText(node, value) : !value.isEmpty())
                        throw new IOException("Invalid literal parameter");
                    if (version < 7 && node.usesProperties()) throw new IOException("Unexpected table property");
                    if (kind == NodeGraph.Kind.SET_TABLE) {
                        int size = Integer.parseInt(reader.line());
                        if (size < 0 || size > NodeGraph.MAX_PROPERTIES) throw new IOException("Invalid property count");
                        java.util.ArrayList<NodeGraph.Property> fields = new java.util.ArrayList<>(size);
                        for (int field = 0; field < size; field++) {
                            String[] entry = reader.line().split(" ", -1);
                            if (entry.length != 3) throw new IOException("Invalid property");
                            fields.add(new NodeGraph.Property(entry[0], NodeGraph.ValueType.valueOf(entry[1]),
                                    reader.value(Integer.parseInt(entry[2]))));
                        }
                        if (!graph.setVariantParameters(node, kind, value, new String[0], fields))
                            throw new IOException("Invalid table properties");
                    }
                    for (int port = 0; port < kind.inputCount(); port++) {
                        String[] record = reader.line().split(" ", -1);
                        if (record.length != 2) throw new IOException("Invalid port record");
                        sources[i][port] = edge(record[0], count);
                        if (!graph.setInputText(node, port, reader.value(Integer.parseInt(record[1]))))
                            throw new IOException("Invalid port fallback");
                    }
                } else {
                    if (kind.parameterType != null ? !graph.setText(node, value) : !value.isEmpty())
                        throw new IOException("Invalid parameter");
                    if (version == 2) {
                        int source = edge(parts[4], count);
                        if (kind.inputCount() == 0 && source != -1) throw new IOException("Unexpected data input");
                        if (kind.inputCount() == 1) sources[i][0] = source;
                    }
                }
            }
            if (version >= 5) {
                int annotations = Integer.parseInt(reader.line());
                if (annotations < (version == 5 ? 1 : 0) || annotations > NodeGraph.MAX_ANNOTATIONS)
                    throw new IOException("Invalid annotation count");
                for (int i = 0; i < annotations; i++) {
                    String[] parts = reader.line().split(" ", -1);
                    if (parts.length != 6 || (!"GROUP".equals(parts[0]) && !"NOTE".equals(parts[0])))
                        throw new IOException("Invalid annotation");
                    float x = Float.parseFloat(parts[1]), y = Float.parseFloat(parts[2]);
                    float width = Float.parseFloat(parts[3]), height = Float.parseFloat(parts[4]);
                    String value = reader.value(Integer.parseInt(parts[5]));
                    // Development-only notes are consumed, never instantiated or written again.
                    if (!NodeGraph.validAnnotationParameters(x, y, width, height, value))
                        throw new IOException("Invalid annotation parameters");
                    if ("GROUP".equals(parts[0]) && graph.addAnnotation(x, y, width, height, value) == null)
                        throw new IOException("Invalid group parameters");
                }
            }
            if (reader.pos != text.length()) throw new IOException("Trailing diagram data");
            List<NodeGraph.Node> nodes = graph.nodes();
            for (int i = 0; i < count; i++) {
                for (int port = 0; port < 3; port++)
                    if (edges[i][port] >= 0 && !graph.connect(nodes.get(i), nodes.get(edges[i][port]), port))
                        throw new IOException("Invalid connection");
                for (int port = 0; port < sources[i].length; port++)
                    if (sources[i][port] >= 0 && !graph.connectData(nodes.get(sources[i][port]), nodes.get(i), port))
                        throw new IOException("Invalid data connection");
            }
            if (version < 6) graph.retainLegacyEvaluation();
            else if (version == 6 && !graph.usesLazyExpressions()) throw new IOException("Invalid lazy-evaluation diagram");
            if (version == 7 && nodes.stream().noneMatch(NodeGraph.Node::usesProperties))
                throw new IOException("Missing table properties");
            graph.markSaved();
            return graph;
        } catch (IllegalArgumentException | IndexOutOfBoundsException error) {
            throw new IOException("Invalid diagram", error);
        }
    }
}
