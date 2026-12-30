// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.app.Activity;
import java.io.File;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Objects;

/** Owns cached diagrams and their verified source/metadata bindings for one editor session. */
final class NodeEditorSession {
    private final Activity activity;
    private final Runnable resetView, changed;
    private final LinkedHashMap<String, NodeGraph.SourceBinding> bindings = new LinkedHashMap<>();
    private final LinkedHashMap<String, NodeGraph> graphs = new LinkedHashMap<>();
    private boolean sourceConflict, metadataConflict, loadFailed;
    private String observedSource, graphKey;
    private ProjectStorage graphStorage;
    private File file;
    private NodeGraph graph;

    NodeEditorSession(Activity activity, Runnable resetView, Runnable changed) {
        this.activity = activity;
        this.resetView = resetView;
        this.changed = changed;
    }

    NodeGraph graph() { return graph; }
    ProjectStorage storage() { return graphStorage; }
    boolean loadFailed() { return loadFailed; }
    NodeGraph.SourceBinding binding() { return bindings.get(graphKey); }

    private static String graphIdentity(File file, EditorRecoveryStore.Target target) {
        if (file == null) return null;
        return target == null ? "local:" + file.getAbsolutePath()
                : "saf:" + target.project + "\u0000" + target.document;
    }

    void setFile(File selectedFile, EditorRecoveryStore.Target target,
                 ProjectStorage storage, String originalLua) {
        String nextKey = graphIdentity(selectedFile, target);
        if (Objects.equals(file, selectedFile) && Objects.equals(graphKey, nextKey)
                && graphStorage == storage && graph != null) {
            observeSource(originalLua);
            changed.run();
            return;
        }
        file = selectedFile;
        graphKey = nextKey;
        graphStorage = storage;
        graph = null;
        loadFailed = false;
        sourceConflict = metadataConflict = false;
        observedSource = null;
        if (file != null && storage != null && target != null
                && file.getName().toLowerCase(Locale.ROOT).endsWith(".lua")) {
            graph = graphs.get(graphKey);
            if (graph == null || !graph.isDirty()) {
                try {
                    loadCleanDiagram(originalLua);
                } catch (java.io.IOException | RuntimeException error) {
                    android.util.Log.w("CodeLove", "Cannot load project Node diagram", error);
                    graphs.remove(graphKey);
                    bindings.remove(graphKey);
                    graph = null;
                    loadFailed = true;
                    metadataConflict = true;
                }
            }
            observeSource(originalLua);
        }
        resetView.run();
        changed.run();
    }

    boolean isCurrentGraph(NodeGraph expected) { return graph == expected && graphKey != null; }

    private void loadCleanDiagram(String current) throws java.io.IOException {
        String raw = graphStorage.reconcileNodeMetadata(file, graphStorage.recoveryTarget(file), current);
        // Only a persisted companion grants visual editing ownership.
        graph = raw == null ? null : NodeGraphStore.decode(raw);
        if (graph == null) {
            graphs.remove(graphKey);
            bindings.remove(graphKey);
        } else {
            graphs.put(graphKey, graph);
            bindings.put(graphKey, new NodeGraph.SourceBinding(graph.preview().code, raw));
        }
        loadFailed = false;
        metadataConflict = false;
        resetView.run();
    }

    private void observeSource(String current) {
        observedSource = current;
        NodeGraph.SourceBinding binding = bindings.get(graphKey);
        if (graph != null && !graph.isDirty() && binding != null && binding.metadata != null
                && current != null && !binding.matchesSource(current)) {
            try {
                loadCleanDiagram(current);
                binding = bindings.get(graphKey);
            } catch (java.io.IOException | RuntimeException error) {
                android.util.Log.w("CodeLove", "Cannot reconcile obsolete diagram", error);
                graphs.remove(graphKey);
                bindings.remove(graphKey);
                graph = null;
                resetView.run();
                loadFailed = true;
                metadataConflict = true;
                CodeLoveNotice.error(activity, R.string.cl_node_cleanup_failed);
            }
        }
        boolean differs = graph != null && (binding == null || !binding.matchesSource(current));
        if (differs && !sourceConflict)
            CodeLoveNotice.show(activity, R.string.cl_node_source_differs);
        sourceConflict = differs;
    }

    /** Reuse the ordinary editor's external-file reconciliation. */
    void reconcileFile(File selectedFile, EditorRecoveryStore.Target target,
            ProjectStorage storage, String current) {
        if (graph == null || !Objects.equals(graphKey, graphIdentity(selectedFile, target))
                || graphStorage != storage || !Objects.equals(file, selectedFile)) {
            setFile(selectedFile, target, storage, current);
            return;
        }
        NodeGraph.SourceBinding binding = bindings.get(graphKey);
        try {
            String raw = storage.readNodeMetadata(selectedFile);
            if (binding == null || !binding.matchesMetadata(raw)) {
                if (graph.isDirty()) {
                    if (!metadataConflict) CodeLoveNotice.show(activity, R.string.cl_node_metadata_changed);
                    metadataConflict = true;
                } else {
                    graphs.remove(graphKey);
                    bindings.remove(graphKey);
                    graph = null;
                    setFile(selectedFile, target, storage, current);
                    return;
                }
            } else metadataConflict = false;
        } catch (java.io.IOException | RuntimeException error) {
            android.util.Log.w("CodeLove", "Cannot reconcile project Node diagram", error);
            metadataConflict = true;
        }
        observeSource(current);
        changed.run();
    }

    void sourceUnavailable() {
        observeSource(null);
        changed.run();
    }

    boolean hasSourceConflict() { return sourceConflict || metadataConflict; }

    boolean showsDiagram() { return graph != null || loadFailed; }

    boolean hasOtherDirtyGraphs() {
        for (NodeGraph value : graphs.values())
            if (value != graph && value.isDirty()) return true;
        return false;
    }

    NodeGraph.SourceBinding playbackBinding() {
        return graph == null || hasSourceConflict() ? null : bindings.get(graphKey);
    }

    void metadataWritten(NodeGraph expected, String metadata) {
        if (isCurrentGraph(expected)) {
            // Keep the last verified source until the second write succeeds.
            // A retry may update the same Lua, but never a new external version.
            NodeGraph.SourceBinding previous = bindings.get(graphKey);
            NodeGraph.SourceBinding binding = new NodeGraph.SourceBinding(
                    previous == null ? null : previous.source, metadata);
            bindings.put(graphKey, binding);
            sourceConflict = !binding.matchesSource(observedSource);
            changed.run();
        }
    }

    void graphSaved(NodeGraph expected) {
        if (isCurrentGraph(expected)) {
            graph.markSaved();
            observedSource = expected.preview().code;
            NodeGraph.SourceBinding previous = bindings.get(graphKey);
            if (previous != null)
                bindings.put(graphKey, new NodeGraph.SourceBinding(observedSource, previous.metadata));
            sourceConflict = metadataConflict = false;
            changed.run();
        }
    }

    void forgetCleanGraph(File file, EditorRecoveryStore.Target target) {
        String key = graphIdentity(file, target);
        NodeGraph cached = graphs.get(key);
        if (cached != null && !cached.isDirty()) {
            graphs.remove(key);
            bindings.remove(key);
        }
    }

    void forgetDeletedGraph(File file, EditorRecoveryStore.Target target) {
        String key = graphIdentity(file, target);
        graphs.remove(key);
        bindings.remove(key);
        if (Objects.equals(key, graphKey)) setFile(null, null, null, null);
    }

    boolean isDirty(File file, EditorRecoveryStore.Target target) {
        NodeGraph value = graphs.get(graphIdentity(file, target));
        return value != null && value.isDirty();
    }

    boolean hasDirtyGraphs() {
        for (NodeGraph value : graphs.values()) if (value.isDirty()) return true;
        return false;
    }

    void clear() {
        graphs.clear();
        bindings.clear();
        graphStorage = null;
        file = null;
        graphKey = null;
        graph = null;
        loadFailed = false;
        sourceConflict = metadataConflict = false;
        observedSource = null;
        resetView.run();
        changed.run();
    }

    NodeGraph.Preview playbackPreview(EditorRecoveryStore.Target target) {
        if (target == null || graph == null || hasSourceConflict()
                || !Objects.equals(graphKey, graphIdentity(file, target))) return null;
        return graph.preview();
    }
}
