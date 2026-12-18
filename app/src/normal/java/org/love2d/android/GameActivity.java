/*
 * Copyright (c) 2006-2024 LOVE Development Team
 *
 * This software is provided 'as-is', without any express or implied
 * warranty.  In no event will the authors be held liable for any damages
 * arising from the use of this software.
 *
 * Permission is granted to anyone to use this software for any purpose,
 * including commercial applications, and to alter it and redistribute it
 * freely, subject to the following restrictions:
 *
 * 1. The origin of this software must not be misrepresented; you must not
 *    claim that you wrote the original software. If you use this software
 *    in a product, an acknowledgment in the product documentation would be
 *    appreciated but is not required.
 * 2. Altered source versions must be plainly marked as such, and must not be
 *    misrepresented as being the original software.
 * 3. This notice may not be removed or altered from any source distribution.
 */

package org.love2d.android;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.graphics.Rect;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.DisplayCutout;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.Keep;
import androidx.core.app.ActivityCompat;

import org.libsdl.app.SDLActivity;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public class GameActivity extends SDLActivity {
    private static final String TAG = "GameActivity";
    public static final int RECORD_AUDIO_REQUEST_CODE = 3;

    protected Vibrator vibrator;
    protected boolean shortEdgesMode;
    protected final int[] recordAudioRequestDummy = new int[1];
    private Uri delayedUri = null;
    private String[] args;
    private boolean isFused;
    private boolean standaloneRuntime;
    private boolean externalArchiveRuntime;
    private boolean leavingRuntime;
    private volatile boolean restartingRuntime;
    private final android.os.Binder restartToken = new android.os.Binder() {
        @Override protected boolean onTransact(int code, android.os.Parcel data,
                android.os.Parcel reply, int flags) throws android.os.RemoteException {
            if (code == RuntimeRestartActivity.FINISH_RUNTIME && restartingRuntime) {
                runOnUiThread(() -> {
                    if (restartingRuntime && !isFinishing() && !isDestroyed()) finish();
                });
                return true;
            }
            if (code == RuntimeRestartActivity.STOP_RUNTIME && restartingRuntime) {
                android.os.Process.killProcess(android.os.Process.myPid());
                return true;
            }
            return super.onTransact(code, data, reply, flags);
        }
    };
    private java.io.File stagedLoveArchive;
    private boolean defaultWindowOrientationPending;
    /** Exported games run LÖVE directly; CodeLove workspace is normal-flavor only. */
    private final boolean exportedGame = BuildConfig.FLAVOR.startsWith("embed");
    private CodeLoveConsolePanel standaloneConsole;
    private android.content.SharedPreferences floatingConsolePrefs;
    private final Rect floatingConsoleBounds = new Rect();
    private String floatingConsoleOrientation;
    private float floatingConsoleX = 0.5f, floatingConsoleY = 1f;
    private int floatingConsoleWidthDp, floatingConsoleHeightDp;
    private int floatingConsoleOpacity = 80;
    private int floatingStartLeft, floatingStartTop, floatingStartWidth, floatingStartHeight;
    private boolean standaloneConsoleOpen;
    private String lastStandaloneConsole;
    private boolean runtimeErrorShown;   // one error dialog per run
    private long lastStatsNanos;
    private int lastStatsFrames;
    private boolean statsUnavailable;
    private static native int nativeFrameStats();
    private final Runnable standaloneConsolePoller = new Runnable() {
        @Override public void run() {
            if (!standaloneRuntime || standaloneConsole == null
                || isFinishing() || isDestroyed()) return;
            // PATCH v1.0.2 (user: "logcat and live error handlers aren't
            // working"): the poller used to stop entirely when the in-game
            // console was closed, so the run log was never captured
            // (HorizonsRunLog.recordRunLog) and the live Lua-error dialog
            // never fired unless the user had the console panel open. The
            // snapshot itself is pure Java (the pipe reader), so the LOG
            // capture now always runs — only the visible panel + the JNI
            // stats call stay gated on the console being open.
            updateStandaloneConsoleOutput();
            if (!standaloneConsoleOpen) {
                standaloneConsole.postDelayed(this, 700L);
                return;
            }
            // PATCH 5: never call into the native runtime after its thread
            // ended — nativeFrameStats() on a dead runtime was the remaining
            // JNI fault window (the console could keep polling ~700 ms after
            // love.main() returned). The snapshot itself is pure Java (a
            // pipe reader) and stays safe.
            if (nativeInputClosed()) return;
            updateRuntimeStats();
            standaloneConsole.postDelayed(this, 700L);
        }
    };

    private static native void nativeSetDefaultStreamValues(int sampleRate, int framesPerBurst);

    @Override
    protected String getMainSharedObject() {
        String[] libs = getLibraries();
        // Since Lollipop, you can simply pass "libname.so" to dlopen
        // and it will resolve correct paths and load correct library.
        // This is mandatory for extractNativeLibs=false support in
        // Marshmallow.
        return "lib" + libs[libs.length - 1] + ".so";
    }

    @Override
    protected String[] getLibraries() {
        return new String[]{
            "c++_shared",
            "SDL3",
            "oboe",
            "openal",
            "luajit",
            "liblove",
            "love",
        };
    }

    private NativeRuntimeConsole nativeConsole;

    @Override
    protected String[] getArguments() {
        return args;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Log.d(TAG, "started");
        isFused = hasEmbeddedGame();
        args = new String[0];

        if (checkCallingOrSelfPermission(Manifest.permission.VIBRATE) == PackageManager.PERMISSION_GRANTED) {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        }

        Intent intent = getIntent();
        standaloneRuntime = !exportedGame && intent.getBooleanExtra(Workspace.EXTRA_RUNTIME_ONLY, false);
        runtimeErrorShown = false;   // fresh run: allow one error dialog
        externalArchiveRuntime = standaloneRuntime
            && intent.getStringExtra(LoveArchivePlayback.EXTRA_ARCHIVE) != null
            && intent.getBooleanExtra(LoveArchivePlayback.EXTRA_EXTERNAL, false);
        handleIntent(intent, true);
        // Prevent SDL sending filedropped event. Let us do that instead.
        intent.setData(null);

        // Native preview: use the prepared project directly, without Lua commands.
        if (standaloneRuntime) {
            String archive = intent.getStringExtra(LoveArchivePlayback.EXTRA_ARCHIVE);
            String project = intent.getStringExtra(Workspace.EXTRA_RUNTIME_PROJECT);
            String renderer = RuntimeRenderer.launchArgument(this);
            Log.i(TAG, "Runtime renderer preference: " + renderer);
            int restartOrientation = intent.getIntExtra(RuntimeRestartActivity.EXTRA_ORIENTATION,
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            boolean hasRestartOrientation = RuntimeRestartActivity.isHandoffOrientation(restartOrientation);
            if (hasRestartOrientation) setRequestedOrientation(restartOrientation);
            if (archive != null) {
                try {
                    stagedLoveArchive = LoveArchivePlayback.checkedArchive(this, archive);
                    // External archives must start independently of the editor's locked
                    // orientation. Do not change the saved editor preference. Later
                    // explicit orientation requests from the game still go through SDL.
                    if (!hasRestartOrientation) {
                        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_USER);
                    }
                    defaultWindowOrientationPending = !LoveArchivePlayback.hasConf(stagedLoveArchive);
                    args = new String[]{"--renderers", renderer, stagedLoveArchive.getAbsolutePath()};
                } catch (IOException | RuntimeException e) {
                    Log.e(TAG, "Invalid runtime archive");
                    super.onCreate(savedInstanceState);
                    finish();
                    return;
                }
            } else {
                if (project == null || !new java.io.File(project, "main.lua").isFile()) {
                    Log.e(TAG, "Missing runtime project");
                    super.onCreate(savedInstanceState);
                    finish();
                    return;
                }
                defaultWindowOrientationPending = !new java.io.File(project, "conf.lua").exists();
                args = new String[]{"--renderers", renderer, project};
            }
            try {
                nativeConsole = new NativeRuntimeConsole();
            } catch (Exception e) {
                Log.e(TAG, "Unable to capture runtime output", e);
            }
        }

        super.onCreate(savedInstanceState);
        // Tema da UI do executor (botao de voltar), sem alterar o jogo SDL.
        if (!exportedGame) {
            Workspace.configureTheme(this);
        }
        if (standaloneRuntime) hideStandaloneStatusBar();

        if (mBrokenLibraries) {
            return;
        }

        // Set low-latency audio values
        nativeSetDefaultStreamValues(getAudioFreq(), getAudioSMP());

        // Editor separado: o executor SDL fica livre de paineis.
        if (standaloneRuntime) {
            showStandaloneExit();
            // PATCH v1.0.2: start the log capture poller NOW, not only when
            // the in-game console is opened — the run-log handler and the
            // live error surfacing live on this data (issue: "logcat and
            // live error handlers aren't working"). Capture is pure Java.
            if (standaloneConsole != null) {
                standaloneConsole.removeCallbacks(standaloneConsolePoller);
                standaloneConsole.postDelayed(standaloneConsolePoller, 700L);
            }
            // The handoff stays behind this Activity until its initial orientation
            // is explicit and SDL has created the new runtime's views.
            RuntimeRestartActivity.notifyRuntimeReady(intent);
        }

        if (android.os.Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams attr = getWindow().getAttributes();
            attr.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(attr);
            shortEdgesMode = false;
        }

        if (delayedUri != null) {
            // This delayed fd is only sent if an embedded game is present.
            sendUriAsDroppedFile(delayedUri);
            delayedUri = null;
        }
    }

    /**
     * O SDL3 chama setWindowStyle(false) na inicializacao e pode repetir
     * o comando ao configurar a janela do jogo. No CodeLove, a barra de
     * status deve permanecer oculta na Activity isolada de execucao.
     *
     * Impedir apenas a transicao para o modo com barras evita o ciclo
     * ocultar/mostrar, sem alterar o SDL usado nas outras variantes
     * ou os pedidos explicitos de fullscreen dos jogos.
     */
    @Override
    protected boolean sendCommand(int command, Object data) {
        if (standaloneRuntime
                && command == COMMAND_CHANGE_WINDOW_STYLE
                && data instanceof Integer
                && ((Integer) data).intValue() == 0) {
            return true;
        }
        return super.sendCommand(command, data);
    }

    /**
     * A GameActivity e executada em processo SDL proprio, pois o encerramento
     * nativo do LOVE pode finalizar o processo da Activity.
     * Reordena a Activity de desenvolvimento existente antes de encerrar.
     */
    private void returnToEditor() {
        if (!standaloneRuntime || restartingRuntime || leavingRuntime || isFinishing() || isDestroyed()) return;
        leavingRuntime = true;
        // An archive opened from another app belongs to its launch task.
        // Finish only the runtime, never inject the editor into that task.
        // A restored archive that is already the task root also has no editor below.
        if (externalArchiveRuntime || (stagedLoveArchive != null && isTaskRoot())) {
            finish();
            return;
        }
        // EditorActivity exists only in the normal flavor. Do not reference
        // its class symbol here: GameActivity must compile in embed flavors.
        Intent editorIntent = new Intent();
        editorIntent.setClassName(this, "org.love2d.android.EditorActivity");
        editorIntent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            startActivity(editorIntent);
        } finally {
            finish();
        }
    }

    /** Restart exactly the current runtime input, not the editor's selected folder. */
    private void restartStandaloneRuntime() {
        if (!standaloneRuntime || restartingRuntime || leavingRuntime || isFinishing() || isDestroyed()) return;
        String archive = getIntent().getStringExtra(LoveArchivePlayback.EXTRA_ARCHIVE);
        String project = getIntent().getStringExtra(Workspace.EXTRA_RUNTIME_PROJECT);
        if ((archive == null) == (project == null)) return;
        restartingRuntime = true;
        Intent restart = new Intent(this, RuntimeRestartActivity.class);
        Bundle extras = new Bundle();
        extras.putBinder(RuntimeRestartActivity.EXTRA_TOKEN, restartToken);
        int current = getRequestedOrientation();
        boolean landscape = getResources().getConfiguration().orientation
            == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int orientation;
        if (landscape) {
            orientation = current == ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
                ? current : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
        } else {
            orientation = current == ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
                ? current : ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT;
        }
        extras.putInt(RuntimeRestartActivity.EXTRA_ORIENTATION, orientation);
        if (archive != null) {
            extras.putString(LoveArchivePlayback.EXTRA_ARCHIVE, archive);
            extras.putBoolean(LoveArchivePlayback.EXTRA_EXTERNAL, externalArchiveRuntime || isTaskRoot());
        }
        else extras.putString(Workspace.EXTRA_RUNTIME_PROJECT, project);
        restart.putExtras(extras);
        try {
            startActivity(restart);
            overridePendingTransition(0, 0);
            // The coordinator locks the handoff orientation before asking this
            // Activity to finish. Do not expose the editor underneath first.
        } catch (RuntimeException e) {
            restartingRuntime = false;
            android.widget.Toast.makeText(this,
                CodeLoveLocale.wrap(this).getString(R.string.cl_restart_game_failed),
                android.widget.Toast.LENGTH_LONG).show();
        }
    }

    /** Current top inset (status bar + display cutout), 0 pre-P or when none. */
    private int topCutoutInset() {
        if (android.os.Build.VERSION.SDK_INT < 30) return 0;
        android.view.WindowInsets insets =
            getWindow().getDecorView().getRootWindowInsets();
        if (insets == null) return 0;
        return insets.getInsets(android.view.WindowInsets.Type.statusBars()
            | android.view.WindowInsets.Type.displayCutout()).top;
    }

    /** Oculta a barra de status em modo de execucao; a navegacao permanece. */
    private void hideStandaloneStatusBar() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FORCE_NOT_FULLSCREEN);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(
            decor.getSystemUiVisibility()
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController controller =
                getWindow().getInsetsController();
            if (controller != null) {
                controller.setSystemBarsBehavior(
                    android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(android.view.WindowInsets.Type.statusBars());
            }
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (standaloneRuntime && hasFocus) {
            hideStandaloneStatusBar();
            if (standaloneConsole != null) standaloneConsole.post(this::layoutStandaloneConsole);
        }
    }

    /** Controles da visualizacao: console ao lado do X, sem sair do jogo. */
    private void showStandaloneExit() {
        android.content.Context localized = CodeLoveLocale.wrap(this);
        float density = getResources().getDisplayMetrics().density;
        int size = Math.round(44 * density);
        int margin = Math.round(12 * density);
        android.widget.LinearLayout actions = new android.widget.LinearLayout(this);
        actions.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        actions.setGravity(android.view.Gravity.CENTER_VERTICAL);
        actions.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        // One capsule for console, exit and the edge collapse handle.
        android.graphics.drawable.GradientDrawable actionsBackground =
            new android.graphics.drawable.GradientDrawable();
        // 70% transparent capsule background; keep the control icons opaque.
        actionsBackground.setColor((Workspace.COLOR_FIELD & 0x00FFFFFF) | 0x4D000000);
        actionsBackground.setCornerRadius(Math.round(12 * density));
        actionsBackground.setStroke(Math.max(1, Math.round(density)),
            (Workspace.COLOR_BORDER & 0x00FFFFFF) | 0x4D000000);
        actions.setBackground(actionsBackground);

        android.widget.LinearLayout controls = new android.widget.LinearLayout(this);
        controls.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        controls.setGravity(android.view.Gravity.CENTER_VERTICAL);
        actions.addView(controls, new android.widget.LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT, size));

        android.widget.LinearLayout consoleButton = CodeLoveConsolePanel.iconButton(this,
            WorkspaceIconView.CONSOLE, Workspace.COLOR_FOLDER,
            () -> setStandaloneConsoleOpen(!standaloneConsoleOpen),
            localized.getString(R.string.cl_toggle_console), 44);
        consoleButton.setBackground(null);
        controls.addView(consoleButton, new android.widget.LinearLayout.LayoutParams(size, size));

        android.widget.LinearLayout restart = CodeLoveConsolePanel.iconButton(this,
            WorkspaceIconView.RELOAD, Workspace.COLOR_FOLDER,
            this::restartStandaloneRuntime, localized.getString(R.string.cl_restart_game), 44);
        restart.setBackground(null);
        controls.addView(restart, new android.widget.LinearLayout.LayoutParams(size, size));

        android.view.View separator = new android.view.View(this);
        separator.setBackgroundColor((Workspace.COLOR_BORDER & 0x00FFFFFF) | 0x4D000000);
        controls.addView(separator, new android.widget.LinearLayout.LayoutParams(
            Math.max(1, Math.round(density)), Math.round(22 * density)));

        android.widget.LinearLayout close = CodeLoveConsolePanel.iconButton(this,
            WorkspaceIconView.CLOSE, Workspace.COLOR_TEXT,
            this::returnToEditor, localized.getString(R.string.cl_back_to_codelove), 44);
        close.setBackground(null);
        controls.addView(close, new android.widget.LinearLayout.LayoutParams(size, size));

        android.widget.LinearLayout toggle = new android.widget.LinearLayout(this);
        toggle.setGravity(android.view.Gravity.CENTER);
        WorkspaceIconView toggleIcon = new WorkspaceIconView(this,
            WorkspaceIconView.CHEVRON_RIGHT, Workspace.COLOR_TEXT);
        int iconSize = Math.round(20 * density);
        toggle.addView(toggleIcon, new android.widget.LinearLayout.LayoutParams(iconSize, iconSize));
        toggle.setContentDescription(localized.getString(R.string.cl_collapse_runtime_controls));
        actions.addView(toggle, 0, new android.widget.LinearLayout.LayoutParams(
            Math.round(32 * density), size));

        android.widget.RelativeLayout.LayoutParams buttonsLp =
            new android.widget.RelativeLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, size);
        buttonsLp.addRule(android.widget.RelativeLayout.ALIGN_PARENT_TOP);
        buttonsLp.addRule(android.widget.RelativeLayout.ALIGN_PARENT_RIGHT);
        // Notch fix (patch 2): offset below the status-bar/cutout inset so the
        // capsule never overlaps the camera cutout on notched phones.
        buttonsLp.topMargin = margin + topCutoutInset();
        buttonsLp.rightMargin = margin;
        mLayout.addView(actions, buttonsLp);
        mLayout.setOnApplyWindowInsetsListener((v, insets) -> {
            // Re-apply when insets arrive/change (rotation, cutout, keyboard).
            buttonsLp.topMargin = margin + topCutoutInset();
            actions.setLayoutParams(buttonsLp);
            return insets;
        });
        toggle.setOnClickListener(v -> {
            boolean collapse = controls.getVisibility() == View.VISIBLE;
            controls.setVisibility(collapse ? View.GONE : View.VISIBLE);
            if (collapse) setStandaloneConsoleOpen(false);
            toggleIcon.setRotation(collapse ? 180f : 0f);
            toggle.setContentDescription(localized.getString(collapse
                ? R.string.cl_expand_runtime_controls : R.string.cl_collapse_runtime_controls));
            float radius = 12 * density;
            actionsBackground.setCornerRadii(collapse
                ? new float[] {radius, radius, 0f, 0f, 0f, 0f, radius, radius}
                : new float[] {radius, radius, radius, radius, radius, radius, radius, radius});
            buttonsLp.rightMargin = collapse ? 0 : margin;
            actions.setLayoutParams(buttonsLp);
        });

        standaloneConsole = new CodeLoveConsolePanel(this,
            () -> setStandaloneConsoleOpen(false), null, null);
        standaloneConsole.enableRuntimeStats();
        floatingConsolePrefs = getSharedPreferences("codelove_floating_console", Context.MODE_PRIVATE);
        floatingConsoleOpacity = floatingConsolePrefs.getInt("opacity", 80);
        if (floatingConsoleOpacity != 60 && floatingConsoleOpacity != 80
                && floatingConsoleOpacity != 100) floatingConsoleOpacity = 80;
        standaloneConsole.enableFloatingControls(
            new CodeLoveConsolePanel.DragAction() {
                @Override public void start() { beginFloatingGesture(); }
                @Override public void move(float dx, float dy) { moveFloatingConsole(dx, dy, false); }
                @Override public void end() { saveFloatingConsole(); }
            },
            new CodeLoveConsolePanel.DragAction() {
                @Override public void start() { beginFloatingGesture(); }
                @Override public void move(float dx, float dy) { moveFloatingConsole(dx, dy, true); }
                @Override public void end() { saveFloatingConsole(); }
            },
            this::cycleFloatingOpacity, floatingConsoleOpacity);
        standaloneConsole.setVisibility(View.GONE);
        android.widget.RelativeLayout.LayoutParams consoleLp =
            new android.widget.RelativeLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                Math.round(220 * density));
        consoleLp.addRule(android.widget.RelativeLayout.ALIGN_PARENT_TOP);
        consoleLp.addRule(android.widget.RelativeLayout.ALIGN_PARENT_LEFT);
        mLayout.addView(standaloneConsole, consoleLp);
        // Keep exit and restart available even when the panel is moved nearby.
        actions.bringToFront();
        // Distinct fingers can operate the game and panel in parallel.
        mLayout.setMotionEventSplittingEnabled(true);

        // Recompute after a resize or navigation-bar inset change without
        // replacing SDL's own layout/inset handling.
        mLayout.addOnLayoutChangeListener((v, left, top, right, bottom,
                                            oldLeft, oldTop, oldRight, oldBottom) ->
            layoutStandaloneConsole());
        standaloneConsole.setOnApplyWindowInsetsListener((v, insets) -> {
            v.post(this::layoutStandaloneConsole);
            return insets;
        });
        mLayout.post(this::layoutStandaloneConsole);
    }

    private void layoutStandaloneConsole() {
        if (standaloneConsole == null || mLayout == null || isFinishing()
                || isDestroyed()) return;
        int width = mLayout.getWidth();
        int height = mLayout.getHeight();
        if (width <= 0 || height <= 0) return;
        android.content.res.Configuration config = getResources().getConfiguration();
        float density = getResources().getDisplayMetrics().density;
        int margin = Math.round(12 * density);
        int safeLeft = 0, safeRight = 0, safeTop = 0, safeBottom = 0;
        View decor = getWindow().getDecorView();
        android.view.WindowInsets insets = decor.getRootWindowInsets();
        if (insets != null && decor.getWidth() > 0 && decor.getHeight() > 0) {
            int left, right, top, bottom;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                    android.view.WindowInsets.Type.navigationBars()
                    | android.view.WindowInsets.Type.displayCutout());
                left = bars.left;
                right = bars.right;
                top = bars.top;
                bottom = bars.bottom;
            } else {
                left = insets.getSystemWindowInsetLeft();
                right = insets.getSystemWindowInsetRight();
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
                if (android.os.Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
                    android.view.DisplayCutout cutout = insets.getDisplayCutout();
                    left = Math.max(left, cutout.getSafeInsetLeft());
                    right = Math.max(right, cutout.getSafeInsetRight());
                    top = Math.max(top, cutout.getSafeInsetTop());
                    bottom = Math.max(bottom, cutout.getSafeInsetBottom());
                }
            }
            // Only add the part of the system inset overlapping the SDL root.
            // Its bounds may already exclude the navigation bar.
            int[] rootPosition = new int[2];
            int[] decorPosition = new int[2];
            mLayout.getLocationOnScreen(rootPosition);
            decor.getLocationOnScreen(decorPosition);
            safeLeft = Math.max(0, decorPosition[0] + left - rootPosition[0]);
            safeRight = Math.max(0, rootPosition[0] + width
                - (decorPosition[0] + decor.getWidth() - right));
            safeTop = Math.max(0, decorPosition[1] + top - rootPosition[1]);
            safeBottom = Math.max(0, rootPosition[1] + height
                - (decorPosition[1] + decor.getHeight() - bottom));
        }
        floatingConsoleBounds.set(safeLeft + margin, safeTop + margin,
            Math.max(safeLeft + margin + 1, width - safeRight - margin),
            Math.max(safeTop + margin + 1, height - safeBottom - margin));
        String orientation = width > height ? "landscape" : "portrait";
        if (!orientation.equals(floatingConsoleOrientation)) {
            floatingConsoleOrientation = orientation;
            floatingConsoleX = clampFraction(floatingConsolePrefs.getFloat(orientation + "_x", 0.5f));
            floatingConsoleY = clampFraction(floatingConsolePrefs.getFloat(orientation + "_y", 1f));
            floatingConsoleWidthDp = floatingConsolePrefs.getInt(orientation + "_width", 0);
            floatingConsoleHeightDp = floatingConsolePrefs.getInt(orientation + "_height", 0);
        }
        int usableWidth = floatingConsoleBounds.width();
        int usableHeight = floatingConsoleBounds.height();
        boolean compact = width > height && (config.smallestScreenWidthDp < 600
            || usableHeight < Math.round(420 * density));
        int defaultWidth = compact ? Math.min(Math.round(320 * density), Math.round(usableWidth * 0.62f))
            : Math.min(Math.round(520 * density), Math.round(usableWidth * 0.88f));
        int defaultHeight = compact ? Math.round(usableHeight * 0.40f)
            : Math.min(Math.round(240 * density), Math.round(usableHeight * 0.36f));
        int panelWidth = boundedSize(floatingConsoleWidthDp > 0
            ? Math.round(floatingConsoleWidthDp * density) : defaultWidth,
            Math.round(230 * density), usableWidth);
        int panelHeight = boundedSize(floatingConsoleHeightDp > 0
            ? Math.round(floatingConsoleHeightDp * density) : defaultHeight,
            Math.round(120 * density), usableHeight);
        int left = floatingConsoleBounds.left + Math.round((usableWidth - panelWidth) * floatingConsoleX);
        int top = floatingConsoleBounds.top + Math.round((usableHeight - panelHeight) * floatingConsoleY);
        applyFloatingConsoleBounds(left, top, panelWidth, panelHeight);
    }

    private static int boundedSize(int wanted, int minimum, int available) {
        return Math.min(available, Math.max(minimum, wanted));
    }

    private static float clampFraction(float value) {
        if (Float.isNaN(value)) return 0.5f;
        return Math.max(0f, Math.min(1f, value));
    }

    private void applyFloatingConsoleBounds(int left, int top, int width, int height) {
        android.widget.RelativeLayout.LayoutParams lp =
            (android.widget.RelativeLayout.LayoutParams) standaloneConsole.getLayoutParams();
        if (lp.width != width || lp.height != height || lp.leftMargin != left
                || lp.topMargin != top || lp.rightMargin != 0 || lp.bottomMargin != 0) {
            lp.width = width;
            lp.height = height;
            lp.leftMargin = left;
            lp.topMargin = top;
            lp.rightMargin = 0;
            lp.bottomMargin = 0;
            standaloneConsole.setLayoutParams(lp);
        }
    }

    private void beginFloatingGesture() {
        android.widget.RelativeLayout.LayoutParams lp =
            (android.widget.RelativeLayout.LayoutParams) standaloneConsole.getLayoutParams();
        floatingStartLeft = lp.leftMargin;
        floatingStartTop = lp.topMargin;
        floatingStartWidth = lp.width;
        floatingStartHeight = lp.height;
    }

    private void moveFloatingConsole(float dx, float dy, boolean resize) {
        if (floatingConsoleBounds.isEmpty() || floatingConsoleOrientation == null) return;
        float density = getResources().getDisplayMetrics().density;
        int width = resize ? boundedSize(floatingStartWidth + Math.round(dx),
            Math.round(230 * density), floatingConsoleBounds.width()) : floatingStartWidth;
        int height = resize ? boundedSize(floatingStartHeight + Math.round(dy),
            Math.round(120 * density), floatingConsoleBounds.height()) : floatingStartHeight;
        width = Math.min(width, floatingConsoleBounds.width());
        height = Math.min(height, floatingConsoleBounds.height());
        int left = Math.max(floatingConsoleBounds.left, Math.min(floatingConsoleBounds.right - width,
            floatingStartLeft + (resize ? 0 : Math.round(dx))));
        int top = Math.max(floatingConsoleBounds.top, Math.min(floatingConsoleBounds.bottom - height,
            floatingStartTop + (resize ? 0 : Math.round(dy))));
        int freeX = floatingConsoleBounds.width() - width;
        int freeY = floatingConsoleBounds.height() - height;
        if (freeX > 0) floatingConsoleX = clampFraction((float) (left - floatingConsoleBounds.left) / freeX);
        if (freeY > 0) floatingConsoleY = clampFraction((float) (top - floatingConsoleBounds.top) / freeY);
        if (resize) {
            floatingConsoleWidthDp = Math.round(width / density);
            floatingConsoleHeightDp = Math.round(height / density);
        }
        applyFloatingConsoleBounds(left, top, width, height);
    }

    private void saveFloatingConsole() {
        if (floatingConsolePrefs == null || floatingConsoleOrientation == null) return;
        String key = floatingConsoleOrientation;
        floatingConsolePrefs.edit().putFloat(key + "_x", floatingConsoleX)
            .putFloat(key + "_y", floatingConsoleY)
            .putInt(key + "_width", floatingConsoleWidthDp)
            .putInt(key + "_height", floatingConsoleHeightDp).apply();
    }

    private void cycleFloatingOpacity() {
        floatingConsoleOpacity = floatingConsoleOpacity == 80 ? 60
            : floatingConsoleOpacity == 60 ? 100 : 80;
        standaloneConsole.setPanelOpacity(floatingConsoleOpacity);
        floatingConsolePrefs.edit().putInt("opacity", floatingConsoleOpacity).apply();
    }

    private void setStandaloneConsoleOpen(boolean visible) {
        if (!standaloneRuntime || standaloneConsole == null) return;
        standaloneConsoleOpen = visible;
        lastStatsNanos = 0;
        standaloneConsole.setVisibility(visible ? View.VISIBLE : View.GONE);
        standaloneConsole.removeCallbacks(standaloneConsolePoller);
        if (visible) {
            layoutStandaloneConsole();
            standaloneConsole.requestApplyInsets();
            standaloneConsole.post(this::layoutStandaloneConsole);
            updateStandaloneConsole();
        }
        // PATCH v1.0.2: the poller re-arms in BOTH branches — closing the
        // console panel used to stop the run-log capture completely (the
        // "live error handler / logcat" died with it). Capture itself is
        // pure Java; only the visible refresh needs the panel.
        standaloneConsole.postDelayed(standaloneConsolePoller, 700L);
    }

    /** Exibe a saida capturada do processo nativo. */
    private void updateStandaloneConsole() {
        if (standaloneConsole == null) return;
        updateRuntimeStats();
        updateStandaloneConsoleOutput();
    }

    /** Console text refresh only — safe to run after the runtime died
     *  (reads the Java-side pipe buffer, no JNI). PATCH 5. */
    private void updateStandaloneConsoleOutput() {
        if (standaloneConsole == null) return;
        String value = nativeConsole != null ? nativeConsole.snapshot() : null;
        if (value == null) {
            value = CodeLoveLocale.wrap(this).getString(R.string.cl_console_waiting);
        }
        if (!value.equals(lastStandaloneConsole)) {
            lastStandaloneConsole = value;
            standaloneConsole.setOutput(value);
            maybeShowRuntimeError(value);
            // Run-log handoff (Gen 2): keep the editor-side analyzer's
            // copy fresh so it can work on the full run log after return.
            HorizonsRunLog.recordRunLog(value);
        }
    }

    /**
     * Runtime error surfacing (Gen 1 preview patch): when the captured
     * Lua output contains an error, show it once in a friendly dialog with
     * the file/line extracted — no hunting through the console log.
     */
    private void maybeShowRuntimeError(String consoleOutput) {
        if (runtimeErrorShown || consoleOutput == null || consoleOutput.isEmpty()) return;
        // error line patterns from LÖVE traces:
        //   main.lua:42: attempt to index a nil value
        //   lib/horizons/camera.lua:12: 'x' expected
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("([A-Za-z0-9_/.-]+\\.lua):(\\d+):\\s*([^\n]+)")
                .matcher(consoleOutput);
        String file = null, line = null, what = null;
        boolean sawErrorWord = consoleOutput.contains("Error")
                || consoleOutput.contains("error");
        while (m.find()) {
            file = m.group(1);
            line = m.group(2);
            what = m.group(3).trim();
            break; // first (outermost) frame is the interesting one
        }
        if (file == null || !sawErrorWord) return;
        runtimeErrorShown = true;

        // PATCH 1 (user request): the copy system must work even when the
        // engine hits an error — the dialog keeps the FULL trace in a
        // selectable text view and a COPY button puts it on the clipboard.
        final String fullTrace = consoleOutput.length() > 8000
                ? consoleOutput.substring(0, 8000) + "\n…(truncated)" : consoleOutput;

        android.app.Dialog dialog = new CodeLoveNotice.HostDialog(this);
        android.widget.LinearLayout card = new android.widget.LinearLayout(this);
        card.setOrientation(android.widget.LinearLayout.VERTICAL);
        card.setPadding(HorizonsKit.dp(16), HorizonsKit.dp(14), HorizonsKit.dp(16), HorizonsKit.dp(10));
        card.setBackground(HorizonsKit.plate(Workspace.COLOR_PANEL, 10, true, false));

        android.widget.TextView title = new android.widget.TextView(this);
        title.setText("Lua error — " + file + ":" + line);
        title.setTextSize(16);
        title.setTextColor(Workspace.COLOR_TEXT);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        card.addView(title, new android.widget.LinearLayout.LayoutParams(-1, -2));

        android.widget.TextView body = new android.widget.TextView(this);
        body.setText(what);
        body.setTextSize(13);
        body.setTextColor(Workspace.COLOR_TEXT);
        android.widget.LinearLayout.LayoutParams bLp =
                new android.widget.LinearLayout.LayoutParams(-1, -2);
        bLp.topMargin = HorizonsKit.dp(6);
        card.addView(body, bLp);

        // full trace, selectable so long-press copy works even without the button
        android.widget.TextView trace = new android.widget.TextView(this);
        trace.setText(fullTrace);
        trace.setTextSize(11);
        trace.setTextColor(Workspace.COLOR_MUTED);
        trace.setTypeface(android.graphics.Typeface.MONOSPACE);
        trace.setTextIsSelectable(true);
        android.widget.LinearLayout.LayoutParams tLp =
                new android.widget.LinearLayout.LayoutParams(-1, HorizonsKit.dp(140));
        tLp.topMargin = HorizonsKit.dp(8);
        android.widget.ScrollView traceScroll = new android.widget.ScrollView(this);
        traceScroll.addView(trace, new android.view.ViewGroup.LayoutParams(-1, -2));
        card.addView(traceScroll, tLp);

        android.widget.TextView hint = new android.widget.TextView(this);
        hint.setText("The console panel keeps the full trace. "
                + "Fix the line above and run again — the editor stays open with your tabs.");
        // PATCH 2: BACK TO EDITOR is the safe exit — a raw tap outside used
        // to drop you onto the crashed runtime screen.
        hint.setTextSize(11);
        hint.setTextColor(Workspace.COLOR_MUTED);
        android.widget.LinearLayout.LayoutParams hLp =
                new android.widget.LinearLayout.LayoutParams(-1, -2);
        hLp.topMargin = HorizonsKit.dp(8);
        card.addView(hint, hLp);

        android.widget.LinearLayout buttons = new android.widget.LinearLayout(this);
        buttons.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        buttons.setGravity(android.view.Gravity.RIGHT | android.view.Gravity.CENTER_VERTICAL);

        android.widget.Button copy = new android.widget.Button(this);
        copy.setText("COPY TRACE");
        copy.setTextColor(Workspace.SHEET_GOLD);
        copy.setAllCaps(false);
        copy.setOnClickListener(v -> {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager)
                        getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) {
                    android.content.ClipData clip = android.content.ClipData
                            .newPlainText("lua error trace", fullTrace);
                    cm.setPrimaryClip(clip);
                    android.widget.Toast.makeText(this,
                            "trace copied — editor/console unaffected", android.widget.Toast.LENGTH_SHORT)
                            .show();
                }
            } catch (Exception ignored) {
                // clipboard unavailable — selection copy still works
            }
        });
        buttons.addView(copy, new android.widget.LinearLayout.LayoutParams(-2, -2));

        // PATCH 2 (user request): touching the screen after an error used to
        // dismiss into a dead runtime and trigger the Android crash dialog.
        // The dialog is no longer cancelable by outside touch, and BACK TO
        // EDITOR closes this runtime Activity cleanly (finish()) instead.
        android.widget.Button back = new android.widget.Button(this);
        back.setText("BACK TO EDITOR");
        back.setTextColor(Workspace.COLOR_TEXT);
        back.setAllCaps(false);
        back.setOnClickListener(v -> {
            dialog.dismiss();
            // PATCH 6: returnToEditor() (not bare finish()): it reorders the
            // editor Activity to the front the same way the console's
            // back-to-editor capsule does, and its guards reject a second
            // exit while one is in flight. Bare finish() here is also what
            // used to race the (now removed) parked-SDL-thread trap.
            returnToEditor();
        });
        android.widget.LinearLayout.LayoutParams bLp2 =
                new android.widget.LinearLayout.LayoutParams(-2, -2);
        bLp2.leftMargin = HorizonsKit.dp(10);
        buttons.addView(back, bLp2);

        android.widget.Button ok = new android.widget.Button(this);
        ok.setText("OK");
        ok.setTextColor(Workspace.COLOR_TEXT);
        ok.setOnClickListener(v -> dialog.dismiss());
        android.widget.LinearLayout.LayoutParams oLp =
                new android.widget.LinearLayout.LayoutParams(-2, -2);
        oLp.leftMargin = HorizonsKit.dp(10);
        buttons.addView(ok, oLp);
        card.addView(buttons, new android.widget.LinearLayout.LayoutParams(-1, -2));

        dialog.setContentView(card);
        // PATCH 2: never dismiss-on-outside-touch — a dead runtime behind
        // this dialog must not be poked by a stray tap.
        dialog.setCanceledOnTouchOutside(false);
        dialog.setCancelable(false);
        dialog.show();
        HorizonsKit.assembleIn(card, 0);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.45f);
        }
    }

    private void updateRuntimeStats() {
        if (statsUnavailable) return;
        // PATCH 5: same dead-runtime guard as the poller — stats are pure
        // cosmetics, never worth a JNI call into a finished runtime.
        if (nativeInputClosed()) return;
        int packed;
        try {
            packed = nativeFrameStats();
        } catch (UnsatisfiedLinkError e) {
            statsUnavailable = true;
            return;
        } catch (RuntimeException e) {
            // runtime died between the guard and the call — stop asking.
            statsUnavailable = true;
            return;
        }
        int renderer = packed >>> 30;
        int frames = packed & 0x3fffffff;
        long now = android.os.SystemClock.elapsedRealtimeNanos();
        String fps = "—";
        String frameTime = "—";
        if (renderer != 0 && lastStatsNanos != 0) {
            int delta = (frames - lastStatsFrames) & 0x3fffffff;
            double seconds = (now - lastStatsNanos) / 1e9;
            if (seconds > 0) {
                java.util.Locale locale = CodeLoveLocale.wrap(this).getResources()
                    .getConfiguration().locale;
                fps = String.format(locale, "%.0f", delta / seconds);
                if (delta > 0) frameTime = String.format(locale, "%.1f", seconds * 1000 / delta);
            }
        }
        lastStatsNanos = now;
        lastStatsFrames = frames;
        String name = renderer == 1 ? "OpenGL" : renderer == 2 ? "Vulkan" : "—";
        standaloneConsole.setRuntimeStats(fps, frameTime, name);
    }

    @Override
    public void onBackPressed() {
        if (standaloneRuntime) {
            returnToEditor();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent, false);
    }

    @Override
    protected void onDestroy() {
        if (standaloneConsole != null) {
            standaloneConsole.removeCallbacks(standaloneConsolePoller);
        }
        if (vibrator != null) {
            Log.d(TAG, "Cancelling vibration");
            vibrator.cancel();
        }

        try {
            super.onDestroy();
        } finally {
            if (nativeConsole != null) nativeConsole.close();
            if (stagedLoveArchive != null && !restartingRuntime && isFinishing() && !isChangingConfigurations()) {
                stagedLoveArchive.delete();
            }
        }
    }

    @Override
    protected void onPause() {
        lastStatsNanos = 0;
        if (standaloneConsole != null) {
            standaloneConsole.removeCallbacks(standaloneConsolePoller);
        }
        if (vibrator != null) {
            Log.d(TAG, "Cancelling vibration");
            vibrator.cancel();
        }
        super.onPause();
    }

    /**
     * Standalone games and exported APKs use native SDL orientation requests.
     * The default preview window may follow the device orientation.
     */
    @Override
    public void setOrientationBis(int w, int h, boolean resizable, String hint) {
        if (standaloneRuntime && defaultWindowOrientationPending && w > 1 && h > 1) {
            defaultWindowOrientationPending = false;
            if (w == 800 && h == 600 && !resizable && (hint == null || hint.isEmpty())) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_USER);
                return;
            }
        }
        super.setOrientationBis(w, h, resizable, hint);
    }

    /**
     * PATCH 3 (user report): after a Lua error the SDL surface keeps
     * forwarding touches into the native runtime. The runtime loop is dead
     * at that point, so a tap on the error screen could hit freed JNI state
     * and take the whole process down (Android "app error" notification).
     * Once the error dialog has been shown for this run, no touch or click
     * reaches the native side: swallow it here, above SDLSurface.
     */
    /**
     * PATCH 4 (user: "preview STILL crashes, Android shows app error"):
     * gating taps on runtimeErrorShown was not enough — the dialog only
     * appears when the console poller happens to be running and the output
     * matches the strict error regex; with the console closed a dead runtime
     * got NO dialog, NO guard, and taps went straight into freed JNI state.
     * The authoritative dead-runtime signals are checked instead:
     *   - SDLActivity.mSDLMainFinished: SDL's own thread wrapper sets this
     *     and calls finish() right after love.main() returns (error exit),
     *   - this activity finishing/destroyed (restart or editor return).
     * While ANY of those is true, no touch, click or key reaches the native
     * side. Also a view-level catch: after finish() Android can still deliver
     * a few in-flight events; they are swallowed the same way.
     */
    /**
     * PATCH 6 (user: "preview crashes after a touch — this time just worse"):
     * the real crash is NOT a touch reaching freed JNI state. On a game
     * error LÖVE keeps running its blue error screen, and a TAP there makes
     * love.window.showMessageBox park the SDL main thread inside a blocking
     * messageboxSelection.wait() (SDLActivity.messageboxShowMessageBox).
     * Our error dialog's BACK TO EDITOR / finish() then tears the runtime
     * down while that thread is parked mid-dialog → SIGSEGV, the Android
     * "app error" notification. Every dispatchTouchEvent guard sits ABOVE
     * this trap, so none of them could ever help — that's why each patch
     * made it "worse": more dialogs stacked on a parked thread.
     * The fix: this preview runtime never opens SDL's dialog at all — the
     * first button ("OK" in love's quit confirmation, "OK"/"Cancel" pair)
     * is answered instantly, so the runtime loop continues normally and
     * clean finish() paths work. The message text is still captured in the
     * console (maybeShowRuntimeError already reads it from the run log).
     */
    @Override
    public int messageboxShowMessageBox(
            final int flags,
            final String title,
            final String message,
            final int[] buttonFlags,
            final int[] buttonIds,
            final String[] buttonTexts,
            final int[] colors) {
        Log.d(TAG, "SDL message box auto-answered (preview runtime): " + title);
        // First button id: LÖVE's error screen uses {"OK", "Cancel"} with
        // OK = button id 1 ( quits) — returning it unblocks love's loop
        // immediately, no dialog, no parked thread, no teardown race.
        return buttonIds != null && buttonIds.length > 0 ? buttonIds[0] : 1;
    }

    private boolean nativeInputClosed() {
        if (restartingRuntime || leavingRuntime || isFinishing() || isDestroyed()) return true;
        try {
            // PATCH v1.0.2: the SDL3 recreation gate (fixed via the manifest
            // allow-recreate meta) means a SECOND preview can relaunch the
            // runtime while the PREVIOUS run's mSDLMainFinished is still
            // true — it is process-static and only SDL's own recreate flow
            // clears it after a fresh nativeInitMainThread. Until the new
            // SDL thread exists, mSDLMainFinished must NOT block input on
            // this young instance: a stale true would swallow every touch
            // of the new run ("tap does nothing" / feels broken).
            if (org.libsdl.app.SDLActivity.mSDLThread != null
                    && org.libsdl.app.SDLActivity.mSDLMainFinished) {
                return true;
            }
            // PATCH 5: also treat a null/absent SDL thread as dead — between
            // a hard native exit and mSDLMainFinished being set there is a
            // gap where events would still be forwarded into freed state.
            if (org.libsdl.app.SDLActivity.mSDLThread == null
                    && org.libsdl.app.SDLActivity.mSDLMainFinished) {
                return true;
            }
        } catch (Throwable ignored) {
            // flag unreadable (very old SDL build) — fall back to dialog gate
        }
        return runtimeErrorShown;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (nativeInputClosed()) return true;
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent ev) {
        if (nativeInputClosed()) return true;
        return super.dispatchGenericMotionEvent(ev);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (nativeInputClosed()) {
            // keep system keys (volume etc.) working, swallow game keys
            int c = event.getKeyCode();
            if (c == KeyEvent.KEYCODE_VOLUME_UP || c == KeyEvent.KEYCODE_VOLUME_DOWN
                    || c == KeyEvent.KEYCODE_VOLUME_MUTE) {
                return super.dispatchKeyEvent(event);
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Reaplica a orientacao escolhida apos retornar do segundo plano.
        // O SDL/Android pode restaurar a orientacao do sistema durante a retomada.
        if (standaloneRuntime && standaloneConsoleOpen && standaloneConsole != null) {
            standaloneConsole.removeCallbacks(standaloneConsolePoller);
            updateStandaloneConsole();
            standaloneConsole.postDelayed(standaloneConsolePoller, 700L);
        }
        if (standaloneRuntime) {
            hideStandaloneStatusBar();
            getWindow().getDecorView().post(this::hideStandaloneStatusBar);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (grantResults.length > 0) {
            Log.d("GameActivity", "Received a request permission result");

            if (requestCode == RECORD_AUDIO_REQUEST_CODE) {
                if (grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    Log.d("GameActivity", "Mic permission granted");
                } else {
                    Log.d("GameActivity", "Did not get mic permission.");
                }

                Log.d("GameActivity", "Unlocking LÖVE thread");
                synchronized (recordAudioRequestDummy) {
                    recordAudioRequestDummy[0] = grantResults[0];
                    recordAudioRequestDummy.notify();
                }
            } else {
                super.onRequestPermissionsResult(requestCode, permissions, grantResults);
            }
        }
    }

    @Keep
    public boolean hasEmbeddedGame() {
        AssetManager am = getAssets();
        InputStream inputStream;

        try {
            // Prioritize main.lua in assets folder
            inputStream = am.open("main.lua");
        } catch (IOException e) {
            // Not found, try game.love in assets folder
            try {
                inputStream = am.open("game.love");
            } catch (IOException e2) {
                // Not found
                return false;
            }
        }

        try {
            inputStream.close();
        } catch (IOException ignored) {
        }

        return true;
    }

    @Keep
    public void vibrate(double seconds) {
        if (vibrator != null) {
            long duration = (long) (seconds * 1000.);
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                VibrationEffect ve = VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE);
                vibrator.vibrate(ve);
            } else {
                vibrator.vibrate(duration);
            }
        }
    }

    @Keep
    public boolean hasBackgroundMusic() {
        AudioManager audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        return audioManager.isMusicActive();
    }

    @Keep
    public String[] buildFileTree() {
        // Map key is path, value is directory flag
        HashMap<String, Boolean> map = buildFileTree(getAssets(), "", new HashMap<>());
        ArrayList<String> result = new ArrayList<>();

        for (Map.Entry<String, Boolean> data : map.entrySet()) {
            result.add((data.getValue() ? "d" : "f") + data.getKey());
        }

        String[] r = new String[result.size()];
        result.toArray(r);
        return r;
    }

    @Keep
    public float getDPIScale() {
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        return metrics.density;
    }

    @Keep
    public Rect getSafeArea() {
        Rect rect = null;

        if (android.os.Build.VERSION.SDK_INT >= 28) {
            DisplayCutout cutout = getWindow().getDecorView().getRootWindowInsets().getDisplayCutout();

            if (cutout != null) {
                rect = new Rect();
                rect.set(
                    cutout.getSafeInsetLeft(),
                    cutout.getSafeInsetTop(),
                    cutout.getSafeInsetRight(),
                    cutout.getSafeInsetBottom()
                );
            }
        }

        return rect;
    }

    @Keep
    public String getCRequirePath() {
        ApplicationInfo applicationInfo = getApplicationInfo();

        if (isNativeLibsExtracted()) {
            return applicationInfo.nativeLibraryDir + "/?.so";
        } else {
            // The native libs are inside the APK and can be loaded directly.
            // FIXME: What about split APKs?
            String abi = android.os.Build.SUPPORTED_ABIS[0];
            return applicationInfo.sourceDir + "!/lib/" + abi + "/?.so";
        }
    }

    @Keep
    public void setImmersiveMode(boolean enable) {
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams attr = getWindow().getAttributes();
            // Notch fix (patch 2): both modes keep SHORT_EDGES so the window
            // lays out under the cutout, and getAttributes() returns a COPY —
            // setAttributes() is required or the change never lands.
            attr.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(attr);
        }

        shortEdgesMode = enable;
    }

    @Keep
    public boolean getImmersiveMode() {
        return shortEdgesMode;
    }

    @Keep
    public boolean hasRecordAudioPermission() {
        return ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    @Keep
    public void requestRecordAudioPermission() {
        if (ActivityCompat.checkSelfPermission(this,
            Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED) {
            return;
        }

        Log.d("GameActivity", "Requesting mic permission and locking LÖVE thread until we have an answer.");
        ActivityCompat.requestPermissions(this,
            new String[]{Manifest.permission.RECORD_AUDIO},
            RECORD_AUDIO_REQUEST_CODE);

        synchronized (recordAudioRequestDummy) {
            try {
                recordAudioRequestDummy.wait();
            } catch (InterruptedException e) {
                Log.d("GameActivity", "requesting mic permission", e);
            }
        }
    }

    public int getAudioSMP() {
        int smp = 256;
        AudioManager a = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        if (a != null) {
            int b = Integer.parseInt(a.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER));
            smp = b > 0 ? b : smp;
        }

        return smp;
    }

    public int getAudioFreq() {
        int freq = 44100;
        AudioManager a = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        if (a != null) {
            int b = Integer.parseInt(a.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE));
            freq = b > 0 ? b : freq;
        }

        return freq;
    }

    public boolean isNativeLibsExtracted() {
        ApplicationInfo appInfo = getApplicationInfo();
        return (appInfo.flags & ApplicationInfo.FLAG_EXTRACT_NATIVE_LIBS) != 0;
    }

    public void sendUriAsDroppedFile(Uri uri) {
        SDLActivity.onNativeDropFile(uri.toString());
    }

    private void handleIntent(Intent intent, boolean onCreate) {
        Uri game = intent.getData();
        if (game == null) {
            return;
        }

        if (onCreate) {
            // Game is not running
            if (isFused) {
                // Send it as dropped file later
                delayedUri = game;
            } else {
                // Process for arguments
                processOpenGame(game);
            }
        } else {
            // Game is already running. Send it as dropped file.
            sendUriAsDroppedFile(game);
        }
    }

    private HashMap<String, Boolean> buildFileTree(AssetManager assetManager, String dir, HashMap<String, Boolean> map) {
        String strippedDir = dir.endsWith("/") ? dir.substring(0, dir.length() - 1) : dir;

        // Try open dir
        try {
            InputStream test = assetManager.open(strippedDir);
            // It's a file
            test.close();
            map.put(strippedDir, false);
        } catch (FileNotFoundException e) {
            // It's a directory
            String[] list = null;

            // List files
            try {
                list = assetManager.list(strippedDir);
            } catch (IOException e2) {
                Log.e(TAG, strippedDir, e2);
            }

            // Mark as file
            map.put(dir, true);

            if (!strippedDir.equals(dir)) {
                map.put(strippedDir, true);
            }

            if (list != null) {
                for (String path : list) {
                    buildFileTree(assetManager, dir + path + "/", map);
                }
            }
        } catch (IOException e) {
            Log.e(TAG, dir, e);
        }

        return map;
    }

    private void processOpenGame(Uri game) {
        String scheme = game.getScheme();
        String path = game.getPath();

        if (scheme != null) {
            if (scheme.equals("content")) {
                // Pass content URI as-is.
                args = new String[]{game.toString()};
            } else if (scheme.equals("file")) {
                // Regular file, pass as-is.
                args = new String[]{path};
            }
        }
    }
}
