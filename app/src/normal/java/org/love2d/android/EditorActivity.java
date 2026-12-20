package org.love2d.android;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.MotionEvent;
import android.widget.RelativeLayout;

/** Editor CodeLove independente da superficie SDL. */
public final class EditorActivity extends Activity {
    private Context originalLanguageContext;
    private android.content.res.Resources localizedResources;
    private CodeLoveUpdater updater;

    void updateLanguageResources(String selected) {
        localizedResources = CodeLoveLocale.forLanguage(originalLanguageContext, selected)
            .getResources();
    }

    @Override
    public android.content.res.Resources getResources() {
        return localizedResources != null ? localizedResources : super.getResources();
    }

    @Override
    protected void attachBaseContext(Context base) {
        // Aplica a escolha antes de qualquer view/Resources ser criada.
        originalLanguageContext = base;
        super.attachBaseContext(CodeLoveLocale.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // v1.3.1: record uncaught exceptions (the default handler still
        // runs) so "crashes on clicking anything" can be READ from the
        // device instead of guessed at from a sandbox with no logcat.
        CrashNote.install(this);
        // The editor owns its insets; the SDL runtime keeps its existing window policy.
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        }
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        Workspace.applySavedOrientation(this);
        RelativeLayout root = new RelativeLayout(this);
        root.setFocusableInTouchMode(true);
        setContentView(root);
        Workspace.attachEditor(this, root);
        updater = new CodeLoveUpdater(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Workspace.applySavedOrientation(this);
        Workspace.onHostResume(this);
    }

    void checkForUpdates() {
        if (updater != null) updater.check(true);
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && updater != null) updater.onEditorFocus();
    }

    /**
     * Ao detectar o deslize, envia CANCEL ao componente tocado para nao
     * disparar cliques ou selecao de texto por acidente.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        int result = Workspace.handleEditorSwipe(this, event);
        if (result == 1) {
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            try {
                super.dispatchTouchEvent(cancel);
            } finally {
                cancel.recycle();
            }
            return true;
        }
        if (result == 2) return true;
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected void onStop() {
        CodeLoveNotice.clear(this);
        // Patch 2 (v1.0.2, re-applied post-merge): the auto-save throttle may
        // hold up to 60s of edits — leaving the app (home/recents/another
        // activity) flushes them.
        Workspace.flushSavesForStop(this);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        CodeLoveNotice.clear(this);
        if (updater != null) updater.close();
        Workspace.onHostDestroy(this);
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (updater != null && updater.onActivityResult(requestCode)) return;
        Workspace.handleActivityResult(this, requestCode, resultCode, data);
    }
}
