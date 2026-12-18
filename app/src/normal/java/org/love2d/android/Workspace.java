/*
 * CodeLove - area de trabalho (painel lateral + area do jogo).
 *
 * Mostra, na MESMA tela do app, um painel lateral (abre/fecha e pode ficar
 * a esquerda ou a direita) com os arquivos do projeto em arvore, e deixa a
 * area do jogo do LOVE ocupar o espaco que sobra.
 *
 * Baseado no LOVE para Android (licenca zlib). Versao alterada.
 */

package org.love2d.android;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.SystemClock;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.ColorDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class Workspace {
    private static final String TAG = "CodeLove";
    private static final int REQUEST_ADD_PROJECT_TREE = 4102;
    private static final int REQUEST_IMPORT_LOVE_FILE = 4190;
    private static final int REQUEST_PICK_PROJECT_FILE = 4195;
    private static final int REQUEST_IMPORT_LOVE_DESTINATION = 4191;
    private Uri pendingLoveImport;
    /** Pending AI attach picker callback (rel path delivered on result). */
    private java.util.function.Consumer<String> filePickCallback;
    private String pendingLoveName;
    private boolean importingLove;
    private static final String PREF_WORKSPACE_ORIENTATION = "workspace_orientation";
    private static final String PREF_APPEARANCE = "appearance_theme";
    private static final String PREF_ACCENT = "appearance_accent";
    private static final String PREF_LANGUAGE = "workspace_language";
    private static final String PREF_PANEL_FRACTION = "landscape_panel_fraction";
    private static volatile Workspace currentInstance;

    /** Apenas caminhos: nenhuma Activity ou view e guardada na recriacao de tema. */
    private static final class ThemeSession {
        final String projectPath;
        final CodeEditor.ThemeTabs tabs;
        final boolean drawerOpen;

        ThemeSession(String projectPath, CodeEditor.ThemeTabs tabs,
                boolean drawerOpen) {
            this.projectPath = projectPath;
            this.tabs = tabs;
            this.drawerOpen = drawerOpen;
        }
    }
    private static ThemeSession pendingThemeSession;

    // Cores do tema OLED HUD (referencia de interface: carvao quase-preto,
    // paineis de grafite e acento ambar #F5A623).
    // Paleta ativa. O valor inicial mantem a aparencia aprovada na build #300.
    // Atualizada antes da criacao das views; nenhum jogo ou superficie SDL muda.
    // Painéis translúcidos (folhas de referência "backrooms"): o grid
    // blueprint por trás atravessa os painéis com ~8-14% de abertura.
    static int COLOR_OUTER = 0xFF0D0F12;
    static int COLOR_PANEL = 0xE616191E;
    static int COLOR_FIELD = 0xE61F2229;
    static int COLOR_BORDER = 0xFF2A2E36;
    static int COLOR_TEXT = 0xFFE8ECF0;
    static int COLOR_MUTED = 0xFF9AA5B1;
    static int COLOR_FOLDER = 0xFFF5A623;
    static int COLOR_LUA = 0xFF6FB8D8;
    static int COLOR_IMAGE = 0xFF8AC9A8;
    static int COLOR_OTHER = 0xFF8A94A0;
    static int COLOR_DANGER = 0xFFFF7B8A;
    static int COLOR_ACCENT_TEXT = 0xFF101114;
    private static boolean lightThemeActive;
    private static CodeLoveAccent activeAccent = CodeLoveAccent.AMBER;

    static CodeLoveAccent accent() {
        return activeAccent;
    }

    /** Resolve a preferencia persistente com a configuracao real do Android. */
    static void configureTheme(Context context) {
        SharedPreferences appearancePrefs = context.getSharedPreferences("codelove", Context.MODE_PRIVATE);
        String selected = appearancePrefs.getString(PREF_APPEARANCE, "dark");
        // Amber is the horizon-lite signature look (OLED charcoal + amber
        // HUD, per the interface reference). Older purple selections upgrade.
        String accentId = appearancePrefs.getString(PREF_ACCENT, CodeLoveAccent.AMBER.id);
        if ("purple".equals(accentId)) {
            accentId = CodeLoveAccent.AMBER.id;
            appearancePrefs.edit().putString(PREF_ACCENT, accentId).apply();
        }
        activeAccent = CodeLoveAccent.fromId(accentId);
        lightThemeActive = resolveLightTheme(selected, context);
        refreshSheetPalette();
        if (lightThemeActive) {
            // Bright HUD: warm paper with the same amber accents as dark.
            COLOR_OUTER = 0xFFF3EFE7;
            COLOR_PANEL = 0xE6FBF8F2;
            COLOR_FIELD = 0xE6ECE6D9;
            COLOR_BORDER = 0xFFD8CFBD;
            COLOR_TEXT = 0xFF262019;
            COLOR_MUTED = 0xFF7A7266;
            COLOR_LUA = 0xFF9A6206;
            COLOR_IMAGE = 0xFF187647;
            COLOR_OTHER = 0xFF6B6458;
            COLOR_DANGER = 0xFFB3263C;
            COLOR_ACCENT_TEXT = 0xFFFFFFFF;
        } else {
            // OLED smooth full black (user request): true-black surfaces,
            // near-black fields, hairline borders, same amber accents.
            COLOR_OUTER = 0xFF000000;
            COLOR_PANEL = 0xFF000000;
            COLOR_FIELD = 0xFF050507;
            COLOR_BORDER = 0xFF15181E;
            COLOR_TEXT = 0xFFE8ECF0;
            COLOR_MUTED = 0xFF9AA5B1;
            COLOR_LUA = 0xFF6FB8D8;
            COLOR_IMAGE = 0xFF8AC9A8;
            COLOR_OTHER = 0xFF8A94A0;
            COLOR_DANGER = 0xFFFF7B8A;
            COLOR_ACCENT_TEXT = 0xFF000000;
        }
        COLOR_FOLDER = activeAccent.color(lightThemeActive);
        CodeEditor.configureSyntaxTheme(lightThemeActive);
    }

    // ---- OLED smooth full-black sheet palette (user request): true-black
    // gradient panels with a soft top sheen, hairline borders, muted gold.
    // One source of truth, refreshed by applyAppearance.
    static int SHEET_PANEL_TOP = 0xFF000000;
    static int SHEET_PANEL_BOTTOM = 0xFF000000;
    static int SHEET_BORDER = 0xFF141414;
    static int SHEET_CONTROL_TOP = 0xFF101012;
    static int SHEET_CONTROL_BOTTOM = 0xFF060608;
    static int SHEET_GOLD = 0xFFE0A850;
    // Bottom shade of the gold gradient (run keys, play button). Derived,
    // never hardcoded, so accent + theme changes restyle them too (patch 2:
    // "the theme and color change should match").
    static int SHEET_GOLD_DARK = 0xFF9A6B24;
    // Tinted fill + halo used by the AI button's glow plate.
    static int SHEET_ACCENT_FILL = 0xE6F5A623;
    static int SHEET_ACCENT_HALO = 0x2EF5A623;

    /** Refreshes the sheet palette after a theme change. */
    private static void refreshSheetPalette() {
        int accent = activeAccent.color(lightThemeActive);
        if (lightThemeActive) {
            SHEET_PANEL_TOP = 0xFFEDE7DB;
            SHEET_PANEL_BOTTOM = 0xFFE3DCCB;
            SHEET_BORDER = 0xFFC9BFAC;
            SHEET_CONTROL_TOP = 0xFFF2EDE2;
            SHEET_CONTROL_BOTTOM = 0xFFE7E0D0;
            SHEET_GOLD = 0xFFB4761A;
        } else {
            // OLED smooth full black: true-black panels, near-black raised
            // controls, hairline rim (user request).
            SHEET_PANEL_TOP = 0xFF000000;
            SHEET_PANEL_BOTTOM = 0xFF000000;
            SHEET_BORDER = 0xFF141414;
            SHEET_CONTROL_TOP = 0xFF101012;
            SHEET_CONTROL_BOTTOM = 0xFF060608;
            SHEET_GOLD = 0xFFE0A850;
        }
        // Derive the gradient + glow tints from the live accent (about 60%
        // toward black keeps the gold depth at any accent hue).
        SHEET_GOLD_DARK = (accent & 0xFF000000) | shade(accent, 0.62f);
        SHEET_ACCENT_FILL = (accent & 0x00FFFFFF) | 0xE6000000;
        SHEET_ACCENT_HALO = (accent & 0x00FFFFFF) | 0x2E000000;
    }

    /** Multiplies an opaque color's RGB channels toward black (t in 0..1). */
    private static int shade(int color, float t) {
        int r = Math.round(((color >>> 16) & 0xFF) * (1f - t));
        int g = Math.round(((color >>> 8) & 0xFF) * (1f - t));
        int b = Math.round((color & 0xFF) * (1f - t));
        return (r << 16) | (g << 8) | b;
    }

    private static boolean resolveLightTheme(String selected, Context context) {
        boolean systemLight = (context.getResources().getConfiguration().uiMode
            & Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_YES;
        return "light".equals(selected) || ("auto".equals(selected) && systemLight);
    }

    static boolean isLightTheme() {
        return lightThemeActive;
    }

    private static final int PANEL_WIDTH_DP = 272;
    private static final int MARGIN_DP = 8;
    private static final int CONTROL_BUTTON_DP = 44;
    private static final int ROW_HEIGHT_DP = 36;
    private static final int LEVEL_WIDTH_DP = 16;
    private static final int MAX_DEPTH = 12;

    private final Activity activity;
    private final RelativeLayout root;
    private final File gamesDir;   // pasta onde ficam os projetos (pode ser nula)
    private final int panelWidth;
    private final int margin;
    private final Set<String> expanded = new HashSet<String>();

    private File activeProject = null; // identificador virtual do projeto aberto
    private volatile DirectSafStorage activeSafStorage = null; // fonte direta SAF, quando aplicavel
    private File runtimeProject = null; // snapshot temporario usado somente pelo LOVE
    private boolean playing = false;
    private boolean preparingPlayback = false;
    private boolean checkingExportProject;

    private OverlayUi ui;
    private SharedPreferences prefs;
    private CodeEditor editor;
    private View editorView;
    private View drawerScrim;
    private android.widget.FrameLayout splitDivider;
    private View splitGrip;
    private float landscapePanelFraction;
    private int displayedPanelWidth;
    private int splitPointerId = -1;
    private float splitDownX;
    private int splitStartWidth;
    private boolean splitStartOnLeft;
    private boolean fileDrawerOpen;
    // 0 = fora da tela; 1 = totalmente aberto. Independente de fileDrawerOpen
    // enquanto o usuario arrasta o painel ou a animacao termina.
    private float drawerProgress;
    private ValueAnimator drawerAnimator;
    private boolean swipeCandidate;
    private boolean swipeCaptured;
    private float swipeDownX;
    private float swipeDownY;
    private float swipeStartProgress;
    private long swipeDownTime;
    private LinearLayout panel;
    private View movePanelButton;
    private Dialog settingsDialog;
    private LinearLayout placeholder;
    private WorkspaceIconView headerPlayIcon;
    private WorkspaceIconView panelPlayIcon;
    private LinearLayout headerPlayButton;
    private LinearLayout headerSaveButton;
    private LinearLayout headerSearchButton;
    private WorkspaceIconView saveIcon;
    private LinearLayout panelPlayButton;
    private TextView projectTitle;
    private LinearLayout projectNotice;
    private LinearLayout treeBox;
    private final ArrayList<Row> visibleTreeRows = new ArrayList<Row>();
    private EditText search;

    private boolean onLeft = true; // restaurado das preferencias no construtor
    private int insetLeft;
    private int insetTop;
    private int insetRight;
    private int insetBottom;     // barras do sistema (sem o teclado)
    private int insetBottomIme;  // barras do sistema + teclado
    private int reportedImeBottom;
    private final android.graphics.Rect visibleWindow = new android.graphics.Rect();
    private final int[] rootScreenLocation = new int[2];
    private final android.view.ViewTreeObserver.OnGlobalLayoutListener imeLayoutListener =
        this::refreshImeOcclusion;

    private Workspace(Activity activity, RelativeLayout root, File gamesDir) {
        this.activity = activity;
        this.root = root;
        this.gamesDir = gamesDir;
        this.prefs = activity.getSharedPreferences("codelove", Context.MODE_PRIVATE);
        configureTheme(activity);
        this.onLeft = prefs.getBoolean("panel_left", true);
        this.panelWidth = dp(PANEL_WIDTH_DP);
        this.landscapePanelFraction = prefs.getFloat(PREF_PANEL_FRACTION, -1f);
        this.margin = dp(MARGIN_DP);
    }

    /** Aplica a orientacao salva antes de montar a interface do ambiente de trabalho. */
    public static void applySavedOrientation(Activity activity) {
        if (activity == null) return;
        SharedPreferences preferences =
            activity.getSharedPreferences("codelove", Context.MODE_PRIVATE);
        String saved = preferences.getString(PREF_WORKSPACE_ORIENTATION, "");
        if ("portrait".equals(saved)) {
            activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        } else if ("landscape".equals(saved)) {
            activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        }
        // Sem escolha salva, preserva a orientacao inicial definida por GameActivity.
        // Nao liberar para o SDL, pois ele pode voltar a impor o formato horizontal.
    }

    /** Ambiente de edicao Java sem uma superficie SDL sob os paineis. */
    public static void attachEditor(Activity activity, RelativeLayout layout) {
        if (activity == null || layout == null) return;
        File games = activity.getExternalFilesDir("games");
        if (games != null && !games.isDirectory()) games.mkdirs();
        Workspace workspace = new Workspace(activity, layout, games);
        currentInstance = workspace;
        // PATCH v1.0.2 (user: "the app lags when clicked — takes some time
        // to open"): paint the window in the SAVED theme color BEFORE the
        // heavy UI graph is built, so the cold start no longer shows a
        // black flash that "removes the light part" while the light theme
        // loads, and the first frame appears in the right color at once.
        try {
            layout.getRootView().setBackgroundColor(
                workspace.lightThemeActive ? 0xFFF3EFE7 : 0xFF000000);
        } catch (Throwable ignored) {
            // window not attached yet — the normal bind covers it
        }
        workspace.build();
        // PATCH v1.0.2: the SAF restore (documents-provider queries, grant
        // check, root listing) used to run ON THE MAIN THREAD during cold
        // start — the measurable "takes some time to open" lag. The slow
        // part (listing/validating) now runs on a background thread; only
        // the result application touches the UI.
        java.util.concurrent.Executors.newSingleThreadExecutor().execute(() -> {
            try {
                workspace.restoreRegisteredProjectInBackground();
            } catch (Throwable ignored) {
                // activity died during the handoff — nothing to restore
            }
        });
        workspace.restoreThemeSession();
        workspace.showInitialOrientationChooser();
    }

    /** Background half of the v1.0.2 SAF restore: all provider I/O off the
     *  main thread, then the UI application posted to it. */
    private void restoreRegisteredProjectInBackground() {
        final List<SafProjectManager.RegisteredProject> projects =
            SafProjectManager.getRegisteredProjects(activity);
        if (projects.isEmpty()) return;

        SafProjectManager.RegisteredProject project = projects.get(0);
        final DirectSafStorage storage;
        try {
            if (!SafProjectManager.hasPersistedReadWritePermission(activity, project.treeUri)) {
                throw new IOException("Saved project grant is unavailable");
            }
            storage = new DirectSafStorage(
                activity, project.treeUri, project.documentId, project.displayName);
            // A persisted URI grant is not proof that the directory still exists.
            // Validate before attaching storage to the editor or preparing the runtime.
            storage.list(storage.getRoot());
        } catch (IOException | IllegalArgumentException | SecurityException | IllegalStateException e) {
            Log.w(TAG, "Cannot restore saved SAF project", e);
            // Do not erase the registration: a temporarily unavailable provider may
            // return. Selecting another project replaces it through the normal flow.
            activity.runOnUiThread(() -> {
                if (!isAlive()) return;
                showProjectNotice(activity.getString(R.string.cl_access_lost));
            });
            return;
        }
        activity.runOnUiThread(() -> {
            if (!isAlive()) return;
            activeSafStorage = storage;
            activeProject = storage.getRoot();
            expanded.add(activeProject.getAbsolutePath());
            projectTitle.setText(storage.getDisplayName());
            placeholder.setVisibility(View.GONE);
            if (editor != null) editor.setStorage(storage);
            // O painel foi criado antes de recuperar o projeto salvo.
            // Reativa e atualiza o Play assim que o projeto SAF e restaurado.
            updatePlayButton();
            renderTree();
            queueRuntimePreparation();
        });
    }

    private boolean isAlive() {
        return !disposed && currentInstance == this && !activity.isFinishing();
    }

    /** Restaura visual e abas na mesma posicao, sem animar a gaveta nem reler codigo. */
    private void restoreThemeSession() {
        if (pendingThemeSession == null) return;
        ThemeSession session = pendingThemeSession;
        pendingThemeSession = null;
        String projectPath = activeProject == null ? null : activeProject.getAbsolutePath();
        if (!java.util.Objects.equals(session.projectPath, projectPath)) return;

        // Ao recriar o layout, nao simular um clique no menu: mostrar diretamente
        // o painel na posicao final evita o efeito de fechar/abrir que o usuario viu.
        cancelDrawerAnimation();
        fileDrawerOpen = session.drawerOpen;
        drawerProgress = session.drawerOpen ? 1f : 0f;

        if (editor != null) {
            editor.restoreThemeTabs(session.tabs, activeSafStorage);
        }
        applyLayout();
        renderTree();
        saveState();
    }

    /** Restaura o estado do editor ao voltar da execucao SDL. */
    public static void onHostResume(Activity activity) {
        Workspace workspace = currentInstance;
        if (workspace != null && workspace.activity == activity && !workspace.disposed) {
            if (workspace.playing) {
                workspace.playing = false;
                workspace.updatePlayButton();
                workspace.applyLayout();
                // Gen 2: returning from a preview with the run log armed —
                // it analyzes the captured run log now (offline handler flow).
                workspace.runLogAgentIfArmed();
            }
            workspace.editor.reconcileExternalTabs();
            workspace.renderTree();
            workspace.saveState();
        }
    }

    public static void onHostDestroy(Activity activity) {
        Workspace workspace = currentInstance;
        if (workspace != null && workspace.activity == activity) {
            workspace.disposed = true;
            // Cooldown safety net (patch 2): flush anything the 60s auto-save
            // throttle has not written yet, so leaving the editor never loses
            // the last burst of typing. saveNow() keeps its external-change
            // guard; a save-failure toast is fine at destroy time.
            if (workspace.editor != null) {
                workspace.editor.saveAllSilently();
            }
            if (workspace.root.getViewTreeObserver().isAlive()) {
                workspace.root.getViewTreeObserver().removeOnGlobalLayoutListener(workspace.imeLayoutListener);
            }
            workspace.deleteRuntimeProject();
            currentInstance = null;
        }
    }

    /** onStop safety net (patch 2): write out edits held by the 60s
     *  auto-save cooldown so backgrounding never loses the last burst. */
    static void flushSavesForStop(Activity activity) {
        Workspace workspace = currentInstance;
        if (workspace != null && workspace.activity == activity && !workspace.disposed
                && workspace.editor != null) {
            workspace.editor.saveAllSilently();
        }
    }

    static boolean canPromptForUpdate(Activity activity) {
        Workspace w = currentInstance;
        return w != null && w.activity == activity && !w.disposed
            && !w.playing && !w.preparingPlayback && !w.importingLove
            && w.prefs.contains(PREF_WORKSPACE_ORIENTATION);
    }

    static boolean canInstallUpdate(Activity activity) {
        Workspace w = currentInstance;
        return canPromptForUpdate(activity) && w.editor != null
            && !w.editor.hasUnsavedTabs();
    }

    /** Contrato entre editor Android e executor SDL. */
    public static final String EXTRA_RUNTIME_ONLY = "org.love2d.android.RUNTIME_ONLY";
    public static final String EXTRA_RUNTIME_PROJECT = "org.love2d.android.RUNTIME_PROJECT";

    private int dp(int value) {
        float density = activity.getResources().getDisplayMetrics().density;
        return Math.round(value * density);
    }

    private Drawable box(int color, int radiusDp, boolean border) {
        // Mark-IV plate via the path-based HUD kit. Returns the Drawable base
        // type: small radii are PlateDrawable instances and MUST NOT be cast
        // to GradientDrawable (that cast crashed the app at startup).
        if (radiusDp >= 16) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(color);
            d.setCornerRadius(dp(radiusDp));
            if (border) d.setStroke(Math.max(1, dp(1)), COLOR_BORDER);
            return d;
        }
        return HorizonsKit.box2(color, radiusDp, border);
    }

    // ------------------------------------------------------------------
    // Montagem da tela
    // ------------------------------------------------------------------

    private final ArrayList<Runnable> languageBindings = new ArrayList<Runnable>();
    private TextView treeLanguageNote;
    private int treeLanguageNoteRes;

    private void bindLanguage(Runnable update) {
        languageBindings.add(update);
        update.run();
    }

    private void refreshWorkspaceLanguage() {
        for (Runnable update : languageBindings) update.run();
        if (editor != null) editor.applyLanguage();
        if (treeLanguageNote != null) {
            treeLanguageNote.setText(activity.getString(treeLanguageNoteRes));
        }
    }

    private final ArrayList<Runnable> appearanceBindings = new ArrayList<Runnable>();

    private void bindAppearance(Runnable update) {
        appearanceBindings.add(update);
        update.run();
    }

    private WorkspaceIconView appearanceIcon(int kind, java.util.function.IntSupplier color) {
        WorkspaceIconView icon = new WorkspaceIconView(activity, kind, color.getAsInt());
        bindAppearance(() -> icon.setAppearanceColor(color.getAsInt()));
        return icon;
    }

    private void refreshWorkspaceAppearance() {
        for (Runnable update : appearanceBindings) update.run();
        if (editor != null) editor.applyAppearance();
        if (treeBox != null) refreshTreeAppearance();
    }

    private void build() {
        // Sheet look: plain outer surface; the blueprint grid lines are gone.
        bindAppearance(() -> root.setBackground(
            new android.graphics.drawable.ColorDrawable(COLOR_OUTER)));
        ui = new OverlayUi(activity, root);

        panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        // Sheet panel: smooth gradient + sheen + steel border, no rivets,
        // no grid lines (the sheet has none inside its panels).
        bindAppearance(() -> panel.setBackground(
            HorizonsKit.smoothPanel(SHEET_PANEL_TOP, SHEET_PANEL_BOTTOM, SHEET_BORDER)));
        panel.setPadding(dp(12), dp(12), dp(12), dp(12));

        panel.addView(buildHudStrip(), new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(buildHeader(), new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View divider = new View(activity);
        bindAppearance(() -> divider.setBackgroundColor(COLOR_BORDER));
        LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        dividerLp.setMargins(0, dp(10), 0, dp(10));
        panel.addView(divider, dividerLp);

        panel.addView(buildSearch(), new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(activity);
        treeBox = new LinearLayout(activity);
        treeBox.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(treeBox, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        scrollLp.setMargins(0, dp(10), 0, 0);
        panel.addView(scroll, scrollLp);

        // Rodape do painel: telemetria (diag-bar + SYS_INIT: OK // MARK-IV)
        // sobre a barra larga "+" — referencia .drawer-bottom do HTML.
        View footerDivider = new View(activity);
        bindAppearance(() -> footerDivider.setBackgroundColor(COLOR_BORDER));
        LinearLayout.LayoutParams footerDividerLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        footerDividerLp.setMargins(0, dp(8), 0, dp(8));
        panel.addView(footerDivider, footerDividerLp);

        LinearLayout drawerTelemetry = new LinearLayout(activity);
        drawerTelemetry.setOrientation(LinearLayout.HORIZONTAL);
        drawerTelemetry.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams telemetryLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        telemetryLp.bottomMargin = dp(8);
        // Diag-bar: segmented amber fill (reference .diag-bar).
        View diagBar = new View(activity);
        bindAppearance(() -> diagBar.setBackground(HorizonsKit.segmentedBar(COLOR_FIELD, COLOR_FOLDER)));
        LinearLayout.LayoutParams diagLp = new LinearLayout.LayoutParams(dp(56), dp(7));
        diagLp.rightMargin = dp(6);
        drawerTelemetry.addView(diagBar, diagLp);
        TextView diagText = new TextView(activity);
        diagText.setText("SYS_INIT: OK // MARK-IV");
        diagText.setTextColor(COLOR_FOLDER);
        diagText.setTextSize(9);
        diagText.setLetterSpacing(0.18f);
        diagText.setTypeface(Typeface.MONOSPACE);
        LinearLayout.LayoutParams diagTextLp = new LinearLayout.LayoutParams(0, -2, 1f);
        diagTextLp.rightMargin = dp(6);
        drawerTelemetry.addView(diagText, diagTextLp);
        panel.addView(drawerTelemetry, telemetryLp);

        LinearLayout footer = new LinearLayout(activity);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        // Wide "+" bar: chamfered plate with amber corner brackets (sheet 07).
        LinearLayout addButton = new LinearLayout(activity);
        addButton.setGravity(Gravity.CENTER);
        bindAppearance(() -> addButton.setBackground(
            HorizonsKit.plate(COLOR_FIELD, 6, true, true)));
        addButton.addView(appearanceIcon(WorkspaceIconView.PLUS, () -> COLOR_TEXT),
            new LinearLayout.LayoutParams(dp(20), dp(20)));
        bindLanguage(() -> setButtonHint(addButton, activity.getString(R.string.cl_add_file_here)));
        addButton.setOnClickListener(v -> showAddMenu(v));
        footer.addView(addButton, new LinearLayout.LayoutParams(
            0, dp(44), 1f));
        movePanelButton = footerGlyphButton("\u21C4", v -> {
            onLeft = !onLeft;
            applyLayout();
            saveState();
        });
        bindLanguage(() -> setButtonHint(movePanelButton, activity.getString(R.string.cl_move_panel)));
        LinearLayout.LayoutParams moveLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        moveLp.leftMargin = dp(8);
        footer.addView(movePanelButton, moveLp);
        panel.addView(footer, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));


        // Play no topo do editor, inclusive com a area vazia e nenhum arquivo aberto.
        // A acao e a mesma do Play original, sem salvar arquivos automaticamente.
        headerPlayIcon = appearanceIcon(WorkspaceIconView.PLAY, () -> COLOR_ACCENT_TEXT);
        headerPlayButton = new LinearLayout(activity);
        headerPlayButton.setGravity(Gravity.CENTER);
        bindAppearance(() -> headerPlayButton.setBackground(
            HorizonsKit.smoothControl(SHEET_GOLD, SHEET_GOLD_DARK, SHEET_GOLD, 8)));
        headerPlayButton.addView(headerPlayIcon,
            new LinearLayout.LayoutParams(dp(20), dp(20)));
        bindLanguage(() -> setButtonHint(headerPlayButton, activity.getString(R.string.cl_run_project)));
        headerPlayButton.setOnClickListener(v -> {
            HorizonsKit.chargePulse(headerPlayButton);
            togglePlayback();
        });
        pressScale(headerPlayButton);

        // SAVE no canto superior, ao lado do RUN (pedido do usuario). Icone
        // muda para CHECK apos gravar; auto-save tambem o dispara.
        saveIcon = appearanceIcon(WorkspaceIconView.SAVE, () -> COLOR_TEXT);
        headerSaveButton = new LinearLayout(activity);
        headerSaveButton.setGravity(Gravity.CENTER);
        bindAppearance(() -> headerSaveButton.setBackground(
            HorizonsKit.smoothControl(
                SHEET_CONTROL_TOP, SHEET_CONTROL_BOTTOM, SHEET_BORDER, 8)));
        headerSaveButton.addView(saveIcon, new LinearLayout.LayoutParams(dp(20), dp(20)));
        bindLanguage(() -> setButtonHint(headerSaveButton, activity.getString(R.string.cl_save_codelove)));
        headerSaveButton.setOnClickListener(v -> saveCurrentFile());
        pressScale(headerSaveButton);

        placeholder = buildPlaceholder();

        editor = new CodeEditor(activity, ui, new CodeEditor.Listener() {
            @Override
            public void onEdited() {
                if (saveIcon != null) saveIcon.setKind(WorkspaceIconView.SAVE);
                scheduleAutoSave();
            }

            @Override
            public void onSaved(File file) {
                onFileSaved(file);
            }

            @Override
            public void onClosed() {
                cancelDrawerAnimation();
                fileDrawerOpen = false;
                drawerProgress = 0f;
                applyLayout();
                renderTree();
                saveState();
            }

            @Override
            public void onFilesRequested() {
                if (!isVerticalEditor()) return;
                setDrawerOpen(!fileDrawerOpen);
            }

            @Override
            public void onActiveTabChanged() {
                applyLayout();
                renderTree();
                saveState();
            }

            @Override
            public void onLogAgentToggled(boolean enabled) {
                // Gen 2: terminal AI toggle landed — arm the offline flow
                // (asks to start the preview when there is no fresh log).
                // Qualify: the bare name would resolve to this interface
                // method itself (shadowing), not the Workspace helper.
                if (enabled) Workspace.this.onLogAgentToggled();
            }
        });
        // Save beside Run in the top corner: SAVE first, then RUN.
        editor.addHeaderControl(headerSaveButton, 42, 0);
        editor.addHeaderControl(headerPlayButton, 42, 8);
        // PATCH 1 (user request): SEARCH button beside SAVE in the top bar —
        // opens the in-file find bar (text, lines, anything).
        buildHeaderSearchButton();
        editor.addHeaderControl(headerSearchButton, 42, 8);
        editor.setRunAction(this::togglePlayback);
        // Tab-bar quick-add "+": same add menu as the sidebar's wide + bar.
        editor.setQuickAddAction(() -> showAddMenu(editor.getView()));
        editorView = editor.getView();
        editorView.setVisibility(View.GONE);

        root.addView(placeholder);
        root.addView(editorView);
        drawerScrim = new View(activity);
        drawerScrim.setBackgroundColor(0x90000000);
        drawerScrim.setVisibility(View.GONE);
        drawerScrim.setOnClickListener(v -> setDrawerOpen(false));
        root.addView(drawerScrim);
        root.addView(panel);
        buildSplitDivider();

        // Keep the editor footer above the IME, independently of system bars.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                insetLeft = bars.left;
                insetTop = bars.top;
                insetRight = bars.right;
                insetBottom = bars.bottom;
                reportedImeBottom = insets.getInsets(WindowInsets.Type.ime()).bottom;
            } else {
                insetLeft = insets.getSystemWindowInsetLeft();
                insetTop = insets.getSystemWindowInsetTop();
                insetRight = insets.getSystemWindowInsetRight();
                insetBottom = insets.getStableInsetBottom();
                reportedImeBottom = insets.getSystemWindowInsetBottom();
            }
            insetBottomIme = Math.max(insetBottom, reportedImeBottom);
            applyLayout();
            return insets;
        });
        // Older fullscreen windows may not dispatch an IME inset at all.
        root.getViewTreeObserver().addOnGlobalLayoutListener(imeLayoutListener);

        root.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if ((r - l) != (oldR - oldL) || (b - t) != (oldB - oldT)) {
                root.post(this::applyLayout);
            }
        });

        renderTree();
        applyLayout();
        updatePlayButton();
        root.requestApplyInsets();
        restoreState();
    }

    private View buildHeader() {
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        header.addView(appearanceIcon(WorkspaceIconView.FOLDER, () -> COLOR_FOLDER),
            new LinearLayout.LayoutParams(dp(22), dp(22)));

        TextView name = new TextView(activity);
        projectTitle = name;
        name.setText(activeProject != null ? activeProject.getName() : "CodeLove");
        bindAppearance(() -> name.setTextColor(COLOR_TEXT));
        // Mark-IV HUD plate: amber micro-caps "PROJECT:" label over the name.
        LinearLayout namePlate = new LinearLayout(activity);
        namePlate.setOrientation(LinearLayout.VERTICAL);
        namePlate.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        TextView nameLabel = new TextView(activity);
        nameLabel.setText("PROJECT:");
        nameLabel.setTextSize(8);
        nameLabel.setLetterSpacing(0.22f);
        nameLabel.setTypeface(Typeface.MONOSPACE);
        bindAppearance(() -> nameLabel.setTextColor(COLOR_FOLDER));
        namePlate.addView(nameLabel, new LinearLayout.LayoutParams(-2, -2));
        name.setTextSize(15);
        // Do not push the project name to a second line when adding export.
        // Auto-fit the name on Android 8+; older devices retain ellipsis.
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            name.setAutoSizeTextTypeUniformWithConfiguration(
                11, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        }
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        namePlate.addView(name, new LinearLayout.LayoutParams(-2, -2));
        bindAppearance(() -> namePlate.setBackground(HorizonsKit.plate(COLOR_FIELD, 5, true, false)));
        namePlate.setPadding(dp(10), dp(3), dp(10), dp(3));
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nameLp.setMargins(dp(8), 0, dp(4), 0);
        header.addView(namePlate, nameLp);

        // Single 40dp row: project title, Export and Settings.
        // Keep the sidebar's original header height and search position.
        LinearLayout exportButton = new LinearLayout(activity);
        exportButton.setGravity(Gravity.CENTER);
        exportButton.setPadding(dp(6), 0, dp(6), 0);
        // Subtle neutral style matching the Settings control.
        bindAppearance(() -> exportButton.setBackground(box(COLOR_FIELD, 10, false)));
        exportButton.addView(appearanceIcon(WorkspaceIconView.ANDROID, () -> COLOR_TEXT),
            new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView exportText = new TextView(activity);
        bindLanguage(() -> exportText.setText(activity.getString(R.string.cl_export_button)));
        bindAppearance(() -> exportText.setTextColor(COLOR_TEXT));
        exportText.setTextSize(13);
        exportText.setTypeface(Typeface.DEFAULT_BOLD);
        exportText.setSingleLine(true);
        LinearLayout.LayoutParams exportTextLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        exportTextLp.leftMargin = dp(4);
        exportButton.addView(exportText, exportTextLp);
        bindLanguage(() -> setButtonHint(exportButton, activity.getString(R.string.cl_export_title)));
        exportButton.setClickable(true);
        exportButton.setFocusable(true);
        exportButton.setOnClickListener(v -> showExportDialog());
        pressScale(exportButton);
        LinearLayout.LayoutParams exportLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        header.addView(exportButton, exportLp);

        // Configuracoes permanece ao lado do botao Exportar.
        LinearLayout settingsButton = new LinearLayout(activity);
        settingsButton.setGravity(Gravity.CENTER);
        bindAppearance(() -> settingsButton.setBackground(box(COLOR_FIELD, 10, false)));
        settingsButton.addView(appearanceIcon(WorkspaceIconView.SETTINGS, () -> COLOR_TEXT),
            new LinearLayout.LayoutParams(dp(20), dp(20)));
        bindLanguage(() -> setButtonHint(settingsButton, activity.getString(R.string.cl_settings)));
        settingsButton.setClickable(true);
        settingsButton.setFocusable(true);
        settingsButton.setOnClickListener(v -> showSettings());
        pressScale(settingsButton);
        LinearLayout.LayoutParams settingsLp = new LinearLayout.LayoutParams(dp(40), dp(40));
        settingsLp.leftMargin = dp(5);
        header.addView(settingsButton, settingsLp);

        // Plugins (workshop) — catalog browser + install + CHECK.
        LinearLayout plugButton = new LinearLayout(activity);
        plugButton.setGravity(Gravity.CENTER);
        bindAppearance(() -> plugButton.setBackground(HorizonsKit.glowPlate(SHEET_ACCENT_FILL, 7, false)));
        TextView plugLabel = new TextView(activity);
        plugLabel.setText("PLG");
        plugLabel.setTextSize(11);
        plugLabel.setTypeface(Typeface.DEFAULT_BOLD);
        bindAppearance(() -> plugLabel.setTextColor(COLOR_OUTER));
        plugButton.addView(plugLabel, new LinearLayout.LayoutParams(-2, -2));
        bindLanguage(() -> setButtonHint(plugButton, "Plugin workshop"));
        plugButton.setClickable(true);
        plugButton.setFocusable(true);
        pressScale(plugButton);
        plugButton.setOnClickListener(v -> showWorkshop());
        LinearLayout.LayoutParams plugLp = new LinearLayout.LayoutParams(dp(44), dp(40));
        plugLp.leftMargin = dp(5);
        header.addView(plugButton, plugLp);

        return header;
    }

    /**
     * Mark-IV HUD strip: amber gradient accent bar with micro-caps status
     * text ("SYS:ONLINE // PROJECT"), echoing the reference screenshots.
     */
    private View buildHudStrip() {
        LinearLayout strip = new LinearLayout(activity);
        strip.setOrientation(LinearLayout.VERTICAL);

        View bar = new View(activity);
        bindAppearance(() -> bar.setBackground(
            HorizonsKit.segmentedBar(COLOR_FIELD, COLOR_FOLDER)));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(2, dp(2)));
        strip.addView(bar, barLp);

        // Sprite sheet 04.BATTERY_STATUS_INDICATOR: SYS::ONLINE chip with the
        // battery glyph, docked on the right of the status row.
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView sys = new TextView(activity);
        bindAppearance(() -> HorizonsKit.microCaps(sys, COLOR_MUTED));
        // PATCH 2: version truth — the Android engine is LÖVE 12.0-dev
        // (src/common/version.h: VERSION_MAJOR 12) with LuaJIT. The old
        // "11.5 / LUA 5.1" labels were wrong for THIS runtime; the PC export
        // runtimes (win64/AppImage) genuinely are 11.5 and keep their labels.
        sys.setText("RUNTIME LÖVE 12.0 // LUAJIT // MARK-IV");
        sys.setPadding(dp(12), dp(3), dp(12), dp(3));
        row.addView(sys, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout chip = new LinearLayout(activity);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(8), dp(2), dp(9), dp(2));
        bindAppearance(() -> chip.setBackground(
            HorizonsKit.plate(COLOR_FIELD, 4, true, false)));
        TextView chipText = new TextView(activity);
        chipText.setText("SYS::ONLINE");
        bindAppearance(() -> HorizonsKit.microCaps(chipText, COLOR_FOLDER));
        chip.addView(chipText, new LinearLayout.LayoutParams(-2, -2));
        WorkspaceIconView battery = appearanceIcon(WorkspaceIconView.BATTERY,
            () -> COLOR_FOLDER);
        LinearLayout.LayoutParams batteryLp = new LinearLayout.LayoutParams(dp(13), dp(13));
        batteryLp.leftMargin = dp(6);
        chip.addView(battery, batteryLp);
        row.addView(chip, new LinearLayout.LayoutParams(-2, -2));

        strip.addView(row, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return strip;
    }

    /**
     * HUD press feedback — stateless and cheap: one animation per gesture
     * (down and up only), no interpolator allocation per frame, and it
     * never fights scroll containers (events outside the view cancel).
     */
    private static void pressScale(View view) {
        view.setOnTouchListener((android.view.View v, android.view.MotionEvent event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90).start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(200)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.4f))
                        .start();
                    break;
            }
            return false; // never consume — click listeners keep working
        });
    }

    /** Configuracoes nativas com a identidade visual do CodeLove. */
    private void showSettings() {
        if (activity.isFinishing()) return;
        if (settingsDialog != null && settingsDialog.isShowing()) return;

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(18), dp(20), dp(20));
        content.setBackground(box(COLOR_PANEL, 18, false));

        TextView brand = new TextView(activity);
        brand.setText("HORIZON-LITE");
        brand.setTextColor(COLOR_FOLDER);
        brand.setTextSize(11);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setLetterSpacing(0.10f);
        content.addView(brand);

        LinearLayout heading = new LinearLayout(activity);
        heading.setOrientation(LinearLayout.HORIZONTAL);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams headingLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headingLp.setMargins(0, dp(6), 0, dp(12));
        content.addView(heading, headingLp);

        TextView title = new TextView(activity);
        title.setText(activity.getString(R.string.cl_settings));
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(COLOR_TEXT);
        heading.addView(title, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout close = new LinearLayout(activity);
        close.setGravity(Gravity.CENTER);
        close.setBackground(box(COLOR_FIELD, 10, false));
        close.addView(new WorkspaceIconView(activity, WorkspaceIconView.CLOSE, COLOR_MUTED),
            new LinearLayout.LayoutParams(dp(18), dp(18)));
        setButtonHint(close, activity.getString(R.string.cl_settings_close));
        close.setClickable(true);
        close.setFocusable(true);
        heading.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));

        TextView explanation = new TextView(activity);
        explanation.setText(activity.getString(R.string.cl_settings_desc));
        explanation.setTextColor(COLOR_MUTED);
        explanation.setTextSize(13);
        LinearLayout.LayoutParams explanationLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        explanationLp.setMargins(0, 0, 0, dp(14));
        content.addView(explanation, explanationLp);

        String appearance = prefs.getString(PREF_APPEARANCE, "dark");
        String appearanceName = activity.getString("light".equals(appearance)
            ? R.string.cl_theme_light
            : ("auto".equals(appearance) ? R.string.cl_theme_auto_android
                : R.string.cl_theme_dark));
        LinearLayout appearanceRow = new LinearLayout(activity);
        appearanceRow.setGravity(Gravity.CENTER_VERTICAL);
        appearanceRow.addView(buildSettingsRow(
            WorkspaceIconView.PALETTE, activity.getString(R.string.cl_appearance),
            activity.getString(R.string.cl_theme_status, appearanceName),
            v -> {
                if (settingsDialog != null) settingsDialog.dismiss();
                showAppearanceChooser();
            }), new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout accentButton = new LinearLayout(activity);
        accentButton.setGravity(Gravity.CENTER);
        accentButton.setBackground(box(COLOR_FIELD, 12, true));
        View swatch = new View(activity);
        GradientDrawable swatchBackground = new GradientDrawable();
        swatchBackground.setShape(GradientDrawable.OVAL);
        swatchBackground.setColor(COLOR_FOLDER);
        swatch.setBackground(swatchBackground);
        accentButton.addView(swatch, new LinearLayout.LayoutParams(dp(26), dp(26)));
        setButtonHint(accentButton, activity.getString(R.string.cl_accent_status,
            activity.getString(activeAccent.label)));
        accentButton.setClickable(true);
        accentButton.setFocusable(true);
        accentButton.setOnClickListener(v -> {
            if (settingsDialog != null) settingsDialog.dismiss();
            CodeLoveAccentChooser.show(activity, activeAccent, this::changeAccent);
        });
        LinearLayout.LayoutParams accentLp = new LinearLayout.LayoutParams(dp(52), dp(52));
        accentLp.leftMargin = dp(8);
        appearanceRow.addView(accentButton, accentLp);
        content.addView(appearanceRow);

        View appearanceDivider = new View(activity);
        appearanceDivider.setBackgroundColor(COLOR_BORDER);
        LinearLayout.LayoutParams appearanceDividerLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        appearanceDividerLp.setMargins(0, dp(10), 0, dp(10));
        content.addView(appearanceDivider, appearanceDividerLp);

        String language = prefs.getString(PREF_LANGUAGE, "auto");
        int languageNameId = "pt".equals(language) ? R.string.cl_language_pt
            : "en".equals(language) ? R.string.cl_language_en
            : "es".equals(language) ? R.string.cl_language_es
            : R.string.cl_language_auto_android;
        content.addView(buildSettingsRow(
            WorkspaceIconView.LANGUAGE, activity.getString(R.string.cl_language),
            activity.getString(R.string.cl_language_status,
                activity.getString(languageNameId)),
            v -> {
                if (settingsDialog != null) settingsDialog.dismiss();
                showLanguageChooser();
            }));
        View languageDivider = new View(activity);
        languageDivider.setBackgroundColor(COLOR_BORDER);
        LinearLayout.LayoutParams languageDividerLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        languageDividerLp.setMargins(0, dp(10), 0, dp(10));
        content.addView(languageDivider, languageDividerLp);

        content.addView(buildSettingsRow(
            WorkspaceIconView.ORIENTATION, activity.getString(R.string.cl_orientation),
            activity.getString(R.string.cl_orientation_desc), v -> {
                if (settingsDialog != null) settingsDialog.dismiss();
                showOrientationChooser(true);
            }));

        View divider = new View(activity);
        divider.setBackgroundColor(COLOR_BORDER);
        LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        dividerLp.setMargins(0, dp(10), 0, dp(10));
        content.addView(divider, dividerLp);

        String renderer = RuntimeRenderer.selected(activity);
        content.addView(buildSettingsRow(
            WorkspaceIconView.RENDERER, activity.getString(R.string.cl_renderer),
            activity.getString(R.string.cl_renderer_status,
                RuntimeRenderer.VULKAN.equals(renderer) ? "Vulkan" : "OpenGL"),
            v -> {
                if (settingsDialog != null) settingsDialog.dismiss();
                showRendererChooser();
            }));
        View rendererDivider = new View(activity);
        rendererDivider.setBackgroundColor(COLOR_BORDER);
        LinearLayout.LayoutParams rendererDividerLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        rendererDividerLp.setMargins(0, dp(10), 0, dp(10));
        content.addView(rendererDivider, rendererDividerLp);

        String currentFolderName = activeSafStorage != null
            ? activeSafStorage.getDisplayName() : null;
        content.addView(buildSettingsRow(
            WorkspaceIconView.FOLDER, activity.getString(R.string.cl_main_folder),
            currentFolderName == null
                ? activity.getString(R.string.cl_main_folder_choose)
                : activity.getString(R.string.cl_main_folder_active, currentFolderName),
            v -> {
                if (settingsDialog != null) settingsDialog.dismiss();
                addExistingProject();
            }));

        View folderDivider = new View(activity);
        folderDivider.setBackgroundColor(COLOR_BORDER);
        LinearLayout.LayoutParams folderDividerLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        folderDividerLp.setMargins(0, dp(10), 0, dp(10));
        content.addView(folderDivider, folderDividerLp);

        addSettingsFooter(content);

        // Uma ScrollView evita cortes em celulares no modo horizontal.
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(false);
        scroll.addView(content, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        settingsDialog = dialog;
        dialog.setContentView(scroll);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d -> {
            if (settingsDialog == dialog) settingsDialog = null;
        });
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                new ColorDrawable(android.graphics.Color.TRANSPARENT));
            int availableWidth = activity.getResources().getDisplayMetrics().widthPixels - dp(32);
            int dialogWidth = Math.max(dp(220), Math.min(dp(420), availableWidth));
            dialog.getWindow().setLayout(dialogWidth,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private void addSettingsFooter(LinearLayout content) {
        LinearLayout legal = new LinearLayout(activity);
        legal.setGravity(Gravity.CENTER);
        legal.setOrientation(LinearLayout.HORIZONTAL);
        TextView credits = settingsFooterLink(R.string.cl_settings_licenses_credits, () -> {
            if (settingsDialog != null) settingsDialog.dismiss();
            showAbout();
        });
        legal.addView(credits, new LinearLayout.LayoutParams(0, -2, 1f));
        content.addView(legal, new LinearLayout.LayoutParams(-1, -2));

        TextView version = new TextView(activity);
        version.setText("Horizon-Lite " + BuildConfig.VERSION_NAME);
        version.setTextSize(12);
        version.setTextColor(COLOR_MUTED);
        version.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams versionLp = new LinearLayout.LayoutParams(-1, -2);
        versionLp.topMargin = dp(6);
        content.addView(version, versionLp);
    }

    private TextView settingsFooterLink(int label, Runnable action) {
        TextView link = new TextView(activity);
        link.setText(label);
        link.setTextSize(12);
        link.setTextColor(COLOR_MUTED);
        link.setGravity(Gravity.CENTER);
        link.setMinHeight(dp(48));
        link.setPadding(dp(4), dp(4), dp(4), dp(4));
        link.setFocusable(true);
        link.setOnClickListener(v -> action.run());
        return link;
    }

    private View buildSettingsRow(int iconKind, String name, String description,
        View.OnClickListener action) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(12), dp(12), dp(12));
        row.setBackground(HorizonsKit.plate(COLOR_FIELD, 6, true, true));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(name + ". " + description);
        row.setOnClickListener(action);

        row.addView(new WorkspaceIconView(activity, iconKind, COLOR_FOLDER),
            new LinearLayout.LayoutParams(dp(22), dp(22)));

        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams labelsLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        labelsLp.setMargins(dp(12), 0, dp(10), 0);
        row.addView(labels, labelsLp);

        TextView heading = new TextView(activity);
        heading.setText(name);
        heading.setTextColor(COLOR_TEXT);
        heading.setTextSize(15);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        labels.addView(heading);

        TextView hint = new TextView(activity);
        hint.setText(description);
        hint.setTextColor(COLOR_MUTED);
        hint.setTextSize(12);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.setMargins(0, dp(4), 0, 0);
        labels.addView(hint, hintLp);

        row.addView(new WorkspaceIconView(activity, WorkspaceIconView.CHEVRON_RIGHT, COLOR_MUTED),
            new LinearLayout.LayoutParams(dp(18), dp(18)));
        return row;
    }

    /** Select the renderer for the next integrated game execution. */
    private void showRendererChooser() {
        if (activity.isFinishing()) return;
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(18), dp(20), dp(20));
        content.setBackground(box(COLOR_PANEL, 18, false));

        TextView brand = new TextView(activity);
        brand.setText("HORIZON-LITE");
        brand.setTextColor(COLOR_FOLDER);
        brand.setTextSize(11);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        content.addView(brand);

        TextView title = new TextView(activity);
        title.setText(R.string.cl_renderer);
        title.setTextColor(COLOR_TEXT);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(-1, -2);
        titleLp.setMargins(0, dp(8), 0, dp(12));
        content.addView(title, titleLp);

        String current = RuntimeRenderer.selected(activity);
        boolean vulkanSupported = RuntimeRenderer.supportsVulkan(activity);
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        String[] values = {RuntimeRenderer.OPENGL, RuntimeRenderer.VULKAN};
        String[] names = {"OpenGL", "Vulkan"};
        int[] descriptions = {R.string.cl_renderer_opengl_desc,
            vulkanSupported ? R.string.cl_renderer_vulkan_desc : R.string.cl_renderer_vulkan_unavailable};
        for (int i = 0; i < values.length; i++) {
            final String value = values[i];
            final boolean selected = value.equals(current);
            final boolean enabled = i == 0 || vulkanSupported;
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(12), dp(12), dp(12));
            row.setBackground(selected
                    ? HorizonsKit.plate(COLOR_FIELD, 6, true, true)
                    : HorizonsKit.plate(COLOR_PANEL, 4, false, false));
            LinearLayout labels = new LinearLayout(activity);
            labels.setOrientation(LinearLayout.VERTICAL);
            TextView name = new TextView(activity);
            name.setText(names[i]);
            name.setTextColor(enabled ? COLOR_TEXT : COLOR_MUTED);
            name.setTextSize(15);
            name.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            labels.addView(name);
            TextView description = new TextView(activity);
            description.setText(descriptions[i]);
            description.setTextColor(COLOR_MUTED);
            description.setTextSize(12);
            labels.addView(description);
            row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));
            if (selected) {
                row.addView(new WorkspaceIconView(activity, WorkspaceIconView.CHECK, COLOR_FOLDER),
                    new LinearLayout.LayoutParams(dp(20), dp(20)));
            }
            row.setEnabled(enabled);
            row.setClickable(enabled);
            row.setFocusable(enabled);
            row.setContentDescription(names[i] + (selected ? activity.getString(R.string.cl_selected) : ""));
            if (enabled) row.setOnClickListener(v -> {
                RuntimeRenderer.select(activity, value);
                dialog.dismiss();
                showSettings();
            });
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
            if (i != 0) rowLp.topMargin = dp(8);
            content.addView(row, rowLp);
        }

        TextView cancel = new TextView(activity);
        cancel.setText(R.string.cl_cancel);
        cancel.setTextColor(COLOR_MUTED);
        cancel.setTextSize(13);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(12), dp(10), dp(12), dp(10));
        cancel.setBackground(box(COLOR_FIELD, 10, false));
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(-2, -2);
        cancelLp.gravity = Gravity.END;
        cancelLp.topMargin = dp(14);
        content.addView(cancel, cancelLp);
        cancel.setOnClickListener(v -> dialog.dismiss());

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        dialog.setContentView(scroll);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
            int width = activity.getResources().getDisplayMetrics().widthPixels - dp(40);
            dialog.getWindow().setLayout(Math.min(dp(420), width), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    /** Seleciona o tema, sem inserir controles inativos no painel principal. */
    private void showAppearanceChooser() {
        if (activity.isFinishing()) return;
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(18), dp(20), dp(20));
        content.setBackground(box(COLOR_PANEL, 18, false));

        TextView brand = new TextView(activity);
        brand.setText("HORIZON-LITE");
        brand.setTextColor(COLOR_FOLDER);
        brand.setTextSize(11);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        content.addView(brand);

        TextView title = new TextView(activity);
        title.setText(R.string.cl_appearance);
        title.setTextColor(COLOR_TEXT);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.setMargins(0, dp(8), 0, dp(12));
        content.addView(title, titleLp);

        String current = prefs.getString(PREF_APPEARANCE, "dark");
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        String[] values = {"auto", "dark", "light"};
        String[] names = {activity.getString(R.string.cl_theme_auto),
            activity.getString(R.string.cl_theme_dark),
            activity.getString(R.string.cl_theme_light)};
        String[] descriptions = {
            activity.getString(R.string.cl_theme_auto_desc),
            activity.getString(R.string.cl_theme_dark_desc),
            activity.getString(R.string.cl_theme_light_desc)
        };
        for (int i = 0; i < values.length; i++) {
            final String value = values[i];
            final boolean selected = value.equals(current);
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(12), dp(12), dp(12));
            row.setBackground(selected
                    ? HorizonsKit.plate(COLOR_FIELD, 6, true, true)
                    : HorizonsKit.plate(COLOR_PANEL, 4, false, false));
            LinearLayout labels = new LinearLayout(activity);
            labels.setOrientation(LinearLayout.VERTICAL);
            TextView name = new TextView(activity);
            name.setText(names[i]);
            name.setTextColor(COLOR_TEXT);
            name.setTextSize(15);
            name.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            labels.addView(name);
            TextView description = new TextView(activity);
            description.setText(descriptions[i]);
            description.setTextColor(COLOR_MUTED);
            description.setTextSize(12);
            labels.addView(description);
            row.addView(labels, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (selected) {
                row.addView(new WorkspaceIconView(activity, WorkspaceIconView.CHECK, COLOR_FOLDER),
                    new LinearLayout.LayoutParams(dp(20), dp(20)));
            }
            row.setClickable(true);
            row.setFocusable(true);
            row.setContentDescription(names[i] + (selected ? activity.getString(R.string.cl_selected) : ""));
            row.setOnClickListener(v -> {
                dialog.dismiss();
                changeAppearance(value);
            });
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i != 0) rowLp.topMargin = dp(8);
            content.addView(row, rowLp);
        }

        TextView cancel = new TextView(activity);
        cancel.setText(activity.getString(R.string.cl_cancel));
        cancel.setTextColor(COLOR_MUTED);
        cancel.setTextSize(13);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(12), dp(10), dp(12), dp(10));
        cancel.setBackground(box(COLOR_FIELD, 10, false));
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cancelLp.gravity = Gravity.END;
        cancelLp.topMargin = dp(14);
        content.addView(cancel, cancelLp);
        cancel.setOnClickListener(v -> dialog.dismiss());
        dialog.setContentView(content);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                new ColorDrawable(android.graphics.Color.TRANSPARENT));
            int width = activity.getResources().getDisplayMetrics().widthPixels - dp(40);
            dialog.getWindow().setLayout(Math.min(dp(420), width),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    /** Idioma do Android ou escolha manual. Sem alterar os comandos Lua. */
    private void showLanguageChooser() {
        if (activity.isFinishing()) return;

        // The header and Cancel stay anchored; only the language options scroll.
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(box(COLOR_PANEL, 18, false));
        panel.setClipToOutline(true);

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(20), dp(18), dp(20), dp(8));

        TextView brand = new TextView(activity);
        brand.setText("HORIZON-LITE");
        brand.setTextColor(COLOR_FOLDER);
        brand.setTextSize(11);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(brand);

        TextView title = new TextView(activity);
        title.setText(activity.getString(R.string.cl_language));
        title.setTextColor(COLOR_TEXT);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.setMargins(0, dp(8), 0, dp(4));
        header.addView(title, titleLp);
        panel.addView(header, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout options = new LinearLayout(activity);
        options.setOrientation(LinearLayout.VERTICAL);
        options.setPadding(dp(20), dp(4), dp(20), dp(8));

        String[] values = {"auto", "pt", "en", "es"};
        int[] names = {R.string.cl_theme_auto, R.string.cl_language_pt,
            R.string.cl_language_en, R.string.cl_language_es};
        int[] descriptions = {R.string.cl_language_auto_desc, R.string.cl_language_pt_desc,
            R.string.cl_language_en_desc, R.string.cl_language_es_desc};
        String current = prefs.getString(PREF_LANGUAGE, "auto");
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        for (int i = 0; i < values.length; i++) {
            final String value = values[i];
            boolean selected = value.equals(current);
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(12), dp(12), dp(12));
            row.setBackground(selected
                    ? HorizonsKit.plate(COLOR_FIELD, 6, true, true)
                    : HorizonsKit.plate(COLOR_PANEL, 4, false, false));
            LinearLayout labels = new LinearLayout(activity);
            labels.setOrientation(LinearLayout.VERTICAL);
            TextView name = new TextView(activity);
            name.setText(activity.getString(names[i]));
            name.setTextSize(15);
            name.setTextColor(COLOR_TEXT);
            name.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            labels.addView(name);
            TextView description = new TextView(activity);
            description.setText(activity.getString(descriptions[i]));
            description.setTextColor(COLOR_MUTED);
            description.setTextSize(12);
            labels.addView(description);
            row.addView(labels, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (selected) {
                row.addView(new WorkspaceIconView(activity, WorkspaceIconView.CHECK, COLOR_FOLDER),
                    new LinearLayout.LayoutParams(dp(20), dp(20)));
            }
            row.setClickable(true);
            row.setFocusable(true);
            row.setContentDescription(name.getText() +
                (selected ? activity.getString(R.string.cl_selected) : ""));
            row.setOnClickListener(v -> {
                dialog.dismiss();
                changeLanguage(value);
            });
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i != 0) rowLp.topMargin = dp(8);
            options.addView(row, rowLp);
        }

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(false);
        scroll.addView(options, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(scroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout footer = new LinearLayout(activity);
        footer.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        footer.setPadding(dp(20), dp(8), dp(20), dp(16));
        TextView cancel = new TextView(activity);
        cancel.setText(activity.getString(R.string.cl_cancel));
        cancel.setTextColor(COLOR_MUTED);
        cancel.setTextSize(13);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(12), dp(10), dp(12), dp(10));
        cancel.setBackground(box(COLOR_FIELD, 10, false));
        cancel.setClickable(true);
        cancel.setFocusable(true);
        footer.addView(cancel, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        cancel.setOnClickListener(v -> dialog.dismiss());
        panel.addView(footer, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog.setContentView(panel);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                new ColorDrawable(android.graphics.Color.TRANSPARENT));
            int width = activity.getResources().getDisplayMetrics().widthPixels - dp(40);
            int height = activity.getResources().getDisplayMetrics().heightPixels - dp(36);
            dialog.getWindow().setLayout(Math.min(dp(420), width), Math.min(dp(450), height));
        }
    }

    private void changeLanguage(String selected) {
        if (prefs.getString(PREF_LANGUAGE, "auto").equals(selected)) return;
        if (projectNotice == null && editor != null
                && activity instanceof EditorActivity) {
            prefs.edit().putString(PREF_LANGUAGE, selected).apply();
            ((EditorActivity) activity).updateLanguageResources(selected);
            refreshWorkspaceLanguage();
            return;
        }
        if (editor != null && editor.hasUnsavedTabs()) {
            toast(activity.getString(R.string.cl_save_tabs_language));
            return;
        }
        pendingThemeSession = new ThemeSession(
            activeProject == null ? null : activeProject.getAbsolutePath(),
            editor == null ? null : editor.captureThemeTabs(), fileDrawerOpen);
        prefs.edit().putString(PREF_LANGUAGE, selected).apply();
        if (activity.getWindow() != null) activity.getWindow().setWindowAnimations(0);
        activity.recreate();
    }

    private void changeAppearance(String selected) {
        String previous = prefs.getString(PREF_APPEARANCE, "dark");
        if (previous.equals(selected)) return;

        // A preference change does not require a new Activity if the effective palette is unchanged.
        if (resolveLightTheme(selected, activity) == lightThemeActive) {
            prefs.edit().putString(PREF_APPEARANCE, selected).apply();
            return;
        }

        applyAppearancePreference(PREF_APPEARANCE, selected);
    }

    private void changeAccent(CodeLoveAccent selected) {
        if (selected == activeAccent) return;
        applyAppearancePreference(PREF_ACCENT, selected.id);
    }

    private void applyAppearancePreference(String key, String selected) {
        // Theme and accent changes now ALWAYS apply in place (user request
        // "the colour change takes effect"): every sheet surface is re-set
        // from the refreshed palette, so no Activity recreate is needed and
        // unsaved tabs are never blocked.
        prefs.edit().putString(key, selected).apply();
        configureTheme(activity);
        refreshWorkspaceAppearance();
    }

    private void showInitialOrientationChooser() {
        root.post(() -> {
            if (!prefs.contains(PREF_WORKSPACE_ORIENTATION) && !activity.isFinishing()) {
                showOrientationChooser(false);
            }
        });
    }

    private void showOrientationChooser(boolean allowDismiss) {
        if (activity.isFinishing()) return;

        // Janela desenhada com os mesmos componentes, cores e superficies do CodeLove.
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(18), dp(20), dp(16));
        content.setBackground(box(COLOR_PANEL, 18, false));

        TextView brand = new TextView(activity);
        brand.setText("HORIZON-LITE");
        brand.setTextColor(COLOR_FOLDER);
        brand.setTextSize(11);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setLetterSpacing(0.10f);
        content.addView(brand);

        TextView title = new TextView(activity);
        title.setText(activity.getString(R.string.cl_orientation));
        title.setTextColor(COLOR_TEXT);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.setMargins(0, dp(5), 0, dp(5));
        content.addView(title, titleParams);

        TextView explanation = new TextView(activity);
        explanation.setText(activity.getString(R.string.cl_orientation_explanation));
        explanation.setTextColor(COLOR_MUTED);
        explanation.setTextSize(13);
        explanation.setPadding(0, 0, 0, dp(16));
        content.addView(explanation);

        View portraitOption = buildOrientationOption(true);
        LinearLayout.LayoutParams portraitParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        content.addView(portraitOption, portraitParams);

        View divider = new View(activity);
        divider.setBackgroundColor(COLOR_BORDER);
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        dividerParams.setMargins(0, dp(12), 0, dp(12));
        content.addView(divider, dividerParams);

        View landscapeOption = buildOrientationOption(false);
        content.addView(landscapeOption, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView cancel = null;
        if (allowDismiss) {
            cancel = new TextView(activity);
            cancel.setText(activity.getString(R.string.cl_cancel));
            cancel.setTextColor(COLOR_MUTED);
            cancel.setTextSize(13);
            cancel.setGravity(Gravity.CENTER);
            cancel.setPadding(dp(16), dp(10), dp(16), dp(10));
            cancel.setBackground(box(COLOR_FIELD, 10, false));
            cancel.setClickable(true);
            cancel.setFocusable(true);
            LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cancelParams.gravity = Gravity.END;
            cancelParams.setMargins(0, dp(14), 0, 0);
            content.addView(cancel, cancelParams);
        }

        // Usa Dialog simples em vez de AlertDialog: o AlertDialog envolve a view
        // em painéis internos do tema Android, que podem manter uma moldura quadrada
        // mesmo quando o background da janela é transparente.
        Dialog dialog = new CodeLoveNotice.HostDialog(activity);
        dialog.setContentView(content);
        dialog.setCancelable(allowDismiss);
        dialog.setCanceledOnTouchOutside(allowDismiss);

        content.findViewWithTag("orientation_portrait").setOnClickListener(v -> {
            saveOrientationChoice(true);
            dialog.dismiss();
        });
        content.findViewWithTag("orientation_landscape").setOnClickListener(v -> {
            saveOrientationChoice(false);
            dialog.dismiss();
        });
        if (cancel != null) {
            cancel.setOnClickListener(v -> dialog.dismiss());
        }

        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                new ColorDrawable(android.graphics.Color.TRANSPARENT));
            int availableWidth = activity.getResources().getDisplayMetrics().widthPixels - dp(40);
            dialog.getWindow().setLayout(Math.min(dp(420), availableWidth),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private View buildOrientationOption(boolean portrait) {
        LinearLayout option = new LinearLayout(activity);
        option.setTag(portrait ? "orientation_portrait" : "orientation_landscape");
        option.setOrientation(LinearLayout.HORIZONTAL);
        option.setGravity(Gravity.CENTER_VERTICAL);
        option.setPadding(dp(12), dp(12), dp(12), dp(12));
        option.setBackground(box(COLOR_FIELD, 12, true));
        option.setClickable(true);
        option.setFocusable(true);

        OrientationPreviewView preview = new OrientationPreviewView(activity, portrait);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(dp(76), dp(76));
        previewParams.setMargins(0, 0, dp(14), 0);
        option.addView(preview, previewParams);

        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(activity);
        title.setText(portrait ? activity.getString(R.string.cl_portrait) : activity.getString(R.string.cl_landscape));
        title.setTextColor(COLOR_TEXT);
        title.setTextSize(16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        labels.addView(title);

        TextView description = new TextView(activity);
        description.setText(portrait
            ? activity.getString(R.string.cl_portrait_desc)
            : activity.getString(R.string.cl_landscape_desc));
        description.setTextColor(COLOR_MUTED);
        description.setTextSize(12);
        LinearLayout.LayoutParams descriptionParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descriptionParams.setMargins(0, dp(4), 0, 0);
        labels.addView(description, descriptionParams);
        option.addView(labels, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return option;
    }

    private void saveOrientationChoice(boolean portrait) {
        String value = portrait ? "portrait" : "landscape";
        prefs.edit().putString(PREF_WORKSPACE_ORIENTATION, value).apply();
        activity.setRequestedOrientation(portrait
            ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            : ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        applyLayout();
    }

    private TextView footerGlyphButton(String glyph, View.OnClickListener listener) {
        TextView button = new TextView(activity);
        button.setText(glyph);
        button.setGravity(Gravity.CENTER);
        bindAppearance(() -> button.setTextColor(COLOR_TEXT));
        button.setTextSize(20);
        bindAppearance(() -> button.setBackground(box(COLOR_FIELD, 12, false)));
        button.setOnClickListener(listener);
        return button;
    }

    /** Dica visual por toque longo e descricao para leitores de tela. */
    private void setButtonHint(View button, String hint) {
        button.setContentDescription(hint);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            button.setTooltipText(hint);
        }
    }

    private void showAbout() {
        ui.showAbout("joa-no", activity.getString(R.string.cl_credits_full),
            new String[] {"CodeLove / Sora Editor", "GPL-3.0-only", "Runtime / zlib", "LÖVE / ENet / LuaHTTPS", activity.getString(R.string.cl_license_native), activity.getString(R.string.cl_license_jvm), activity.getString(R.string.cl_license_kotlin), "Android NDK / LLVM"},
            new String[] {readAssetText("codelove-licenses.txt"),
                readAssetText("codelove-own-license.txt"), readAssetText("runtime-own-license.txt"),
                readAssetText("love-upstream-notices.txt"), readAssetText("native-license-notices.txt"),
                readAssetText("jvm-dependency-notices.txt") + "\n\n" + readAssetText("jvm-source-notices.txt"), readAssetText("kotlin-third-party-notices.txt"),
                readAssetText("ndk-runtime-notice.txt")});
    }

    /** Le um arquivo de texto de dentro do app (assets). */
    private String readAssetText(String name) {
        try (java.io.InputStream in = activity.getAssets().open(name)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return activity.getString(R.string.cl_license_fallback, name);
        }
    }

    private View buildSearch() {
        search = new EditText(activity);
        bindLanguage(() -> search.setHint(activity.getString(R.string.cl_search_files)));
        bindAppearance(() -> search.setHintTextColor(COLOR_MUTED));
        bindAppearance(() -> search.setTextColor(COLOR_TEXT));
        search.setTextSize(14);
        search.setSingleLine(true);
        bindAppearance(() -> search.setBackground(HorizonsKit.plate(COLOR_FIELD, 7, true, true)));
        search.setPadding(dp(12), dp(8), dp(12), dp(8));
        // Sem a tela cheia de edicao do teclado na horizontal.
        search.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_DONE);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                renderTree();
            }
        });
        search.setOnEditorActionListener((v, actionId, event) -> {
            InputMethodManager imm =
                (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(search.getWindowToken(), 0);
            }
            root.requestFocus();
            return true;
        });
        return search;
    }

    // ------------------------------------------------------------------
    // Posicao do painel, do botao e da area do jogo
    // ------------------------------------------------------------------

    /** Animacao unica para o menu, o toque externo e os gestos. */
    private void setDrawerOpen(boolean opened) {
        if (opened && !fileDrawerOpen) {
            InputMethodManager imm = (InputMethodManager)
                activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(root.getWindowToken(), 0);
        }
        fileDrawerOpen = opened;
        animateDrawerTo(opened ? 1f : 0f);
    }

    private void cancelDrawerAnimation() {
        if (drawerAnimator != null) {
            ValueAnimator old = drawerAnimator;
            drawerAnimator = null;
            old.cancel();
        }
    }

    private float clampDrawer(float progress) {
        return Math.max(0f, Math.min(1f, progress));
    }

    private int currentDrawerWidth() {
        ViewGroup.LayoutParams params = panel.getLayoutParams();
        if (params != null && params.width > 0) return params.width;
        float width = root.getWidth() - insetLeft - insetRight;
        return Math.max(1, Math.min((int) (width * 0.86f), dp(340)));
    }

    /** Desloca o painel sem recalcular o layout nem interromper a rolagem. */
    private void updateDrawerProgress(float progress) {
        drawerProgress = clampDrawer(progress);
        if (!isVerticalEditor()) return;
        int width = currentDrawerWidth();
        boolean visible = drawerProgress > 0.0001f;
        panel.setVisibility(visible ? View.VISIBLE : View.GONE);
        panel.setTranslationX((drawerProgress - 1f) * width);
        drawerScrim.setAlpha(drawerProgress);
        drawerScrim.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void animateDrawerTo(float target) {
        cancelDrawerAnimation();
        target = clampDrawer(target);
        if (Math.abs(drawerProgress - target) < 0.001f) {
            updateDrawerProgress(target);
            return;
        }
        final float destination = target;
        ValueAnimator animation = ValueAnimator.ofFloat(drawerProgress, destination);
        drawerAnimator = animation;
        animation.setInterpolator(new DecelerateInterpolator());
        animation.setDuration(Math.max(120L,
            Math.round(260f * Math.abs(drawerProgress - destination))));
        animation.addUpdateListener(a -> updateDrawerProgress((Float) a.getAnimatedValue()));
        animation.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (drawerAnimator == animation) {
                    drawerAnimator = null;
                    updateDrawerProgress(destination);
                }
            }
        });
        animation.start();
    }

    /**
     * 0 = toque normal, 1 = gesto capturado (cancelar toque filho),
     * 2 = continuar consumindo ate levantar. Apenas editor vertical.
     */
    static int handleEditorSwipe(Activity activity, MotionEvent event) {
        Workspace w = currentInstance;
        if (w == null || w.activity != activity || w.disposed
            || w.root.getWidth() <= 0
            || !w.isVerticalEditor()) return 0;
        return w.handleDrawerTouch(event);
    }

    private int handleDrawerTouch(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            swipeCaptured = false;
            swipeDownX = event.getX();
            swipeDownY = event.getY();
            swipeDownTime = event.getEventTime();
            swipeStartProgress = drawerProgress;
            float left = insetLeft;
            float width = currentDrawerWidth();
            swipeCandidate = fileDrawerOpen || drawerProgress > 0.001f
                ? swipeDownX >= left && swipeDownX <= left + width * drawerProgress
                : swipeDownX >= left && swipeDownX <= left + dp(44);
            return 0;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            if (swipeCaptured) {
                swipeCaptured = false;
                swipeCandidate = false;
                setDrawerOpen(drawerProgress >= 0.5f);
                return 2;
            }
            swipeCandidate = false;
            return 0;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (!swipeCandidate && !swipeCaptured) return 0;
            if (event.getPointerCount() != 1) return swipeCaptured ? 2 : 0;
            float dx = event.getX() - swipeDownX;
            float dy = event.getY() - swipeDownY;
            boolean justCaptured = !swipeCaptured;
            if (!swipeCaptured) {
                // Nao capturar rolagem vertical na arvore nem no editor.
                if (Math.abs(dy) > dp(12) && Math.abs(dy) >= Math.abs(dx)) {
                    swipeCandidate = false;
                    return 0;
                }
                if (Math.abs(dx) < dp(12)
                    || Math.abs(dx) < Math.abs(dy) * 1.4f) return 0;
                if ((!fileDrawerOpen && dx <= 0) || (fileDrawerOpen && dx >= 0)) {
                    swipeCandidate = false;
                    return 0;
                }
                cancelDrawerAnimation();
                swipeCaptured = true;
                swipeStartProgress = fileDrawerOpen ? 1f : 0f;
            }
            updateDrawerProgress(swipeStartProgress + dx / currentDrawerWidth());
            return justCaptured ? 1 : 2;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            boolean consumed = swipeCaptured;
            if (consumed) {
                float dx = event.getX() - swipeDownX;
                long elapsed = Math.max(1L, event.getEventTime() - swipeDownTime);
                float speed = Math.abs(dx) * 1000f / elapsed;
                boolean fling = action != MotionEvent.ACTION_CANCEL
                    && Math.abs(dx) >= dp(45) && speed >= dp(550);
                boolean open = action == MotionEvent.ACTION_CANCEL
                    ? fileDrawerOpen
                    : fling ? dx > 0 : drawerProgress >= 0.5f;
                setDrawerOpen(open);
            }
            swipeCaptured = false;
            swipeCandidate = false;
            return consumed ? 2 : 0;
        }
        return swipeCaptured ? 2 : 0;
    }

    private void buildSplitDivider() {
        splitDivider = new android.widget.FrameLayout(activity);
        splitDivider.setVisibility(View.GONE);
        splitDivider.setFocusable(true);
        splitDivider.setClickable(true);
        bindLanguage(() -> splitDivider.setContentDescription(
            activity.getString(R.string.cl_resize_panel)));
        splitGrip = new View(activity);
        android.widget.FrameLayout.LayoutParams gripParams =
            new android.widget.FrameLayout.LayoutParams(dp(3), dp(36), Gravity.CENTER);
        splitDivider.addView(splitGrip, gripParams);
        bindAppearance(() -> splitGrip.setBackground(box(COLOR_MUTED, 2, false)));
        splitDivider.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (!canResizePanels()) return false;
                splitPointerId = event.getPointerId(0);
                splitDownX = event.getRawX();
                splitStartWidth = displayedPanelWidth;
                splitStartOnLeft = onLeft;
                v.getParent().requestDisallowInterceptTouchEvent(true);
                splitGrip.setBackground(box(COLOR_FOLDER, 2, false));
                return true;
            }
            if (splitPointerId == -1) return false;
            if (action == MotionEvent.ACTION_MOVE) {
                if (!canResizePanels() || splitStartOnLeft != onLeft
                    || event.getPointerCount() != 1) {
                    finishSplitResize();
                    return true;
                }
                float dx = event.getRawX() - splitDownX;
                resizePanelTo(splitStartWidth + Math.round(onLeft ? dx : -dx));
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                || action == MotionEvent.ACTION_POINTER_DOWN) {
                finishSplitResize();
                return true;
            }
            return true;
        });
        splitDivider.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != android.view.KeyEvent.ACTION_DOWN
                || !canResizePanels()) return false;
            int direction;
            if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT) direction = -1;
            else if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) direction = 1;
            else return false;
            resizePanelTo(displayedPanelWidth + dp(16) * (onLeft ? direction : -direction));
            saveSplitFraction();
            return true;
        });
        root.addView(splitDivider);
    }

    private int availableSplitWidth() {
        return Math.max(0, root.getWidth() - insetLeft - insetRight - 2 * margin);
    }

    private boolean canResizePanels() {
        return root.getWidth() > 0 && root.getHeight() > 0
            && !isVerticalEditor() && availableSplitWidth() > 1
            && splitDivider.getVisibility() == View.VISIBLE;
    }

    private int clampPanelWidth(int requested, int available) {
        if (available <= 1) return Math.max(0, available);
        // Preserve at least half of the usable width for the editor.
        int max = Math.min(available / 2, available - Math.min(dp(240), available / 2));
        int min = Math.min(max, Math.max(dp(220), Math.round(available * 0.20f)));
        return Math.max(min, Math.min(max, requested));
    }

    private void resizePanelTo(int requested) {
        int available = availableSplitWidth();
        if (available <= 1) return;
        int next = clampPanelWidth(requested, available);
        if (next == displayedPanelWidth) return;
        landscapePanelFraction = (float) next / available;
        applyLayout();
    }

    private void saveSplitFraction() {
        if (landscapePanelFraction >= 0f) {
            prefs.edit().putFloat(PREF_PANEL_FRACTION, landscapePanelFraction).apply();
        }
    }

    private void finishSplitResize() {
        splitPointerId = -1;
        splitGrip.setBackground(box(COLOR_MUTED, 2, false));
        splitDivider.getParent().requestDisallowInterceptTouchEvent(false);
        saveSplitFraction();
    }

    private void refreshImeOcclusion() {
        if (disposed || root.getHeight() <= 0) return;
        int next = Math.max(insetBottom, reportedImeBottom);
        if (android.os.Build.VERSION.SDK_INT < 30) {
            root.getWindowVisibleDisplayFrame(visibleWindow);
            root.getLocationOnScreen(rootScreenLocation);
            if (!visibleWindow.isEmpty()) {
                int covered = Math.max(0,
                    rootScreenLocation[1] + root.getHeight() - visibleWindow.bottom);
                // Use actual overlap on old Android, avoiding double subtraction
                // when adjustResize has already shortened the content view.
                next = Math.max(insetBottom, covered);
            }
        }
        if (next != insetBottomIme) {
            insetBottomIme = next;
            applyLayout();
        }
    }

    private boolean isVerticalEditor() {
        // IME resizing can make a portrait content area wider than it is tall.
        // Use configuration, not the temporary dimensions of the editor.
        int orientation = activity.getResources().getConfiguration().orientation;
        if (orientation == Configuration.ORIENTATION_PORTRAIT) return true;
        if (orientation == Configuration.ORIENTATION_LANDSCAPE) return false;
        return "portrait".equals(prefs.getString(PREF_WORKSPACE_ORIENTATION, ""));
    }

    private void applyLayout() {
        if (disposed) return;
        boolean verticalMode = isVerticalEditor();
        if (editor != null) {
            // As abas funcionam em ambas as orientacoes do editor Java;
            // o menu hamburguer e exclusivo do vertical.
            editor.setTabsOrientation(verticalMode);
        }
        if (!verticalMode) {
            fileDrawerOpen = false;
            cancelDrawerAnimation();
            drawerProgress = 0f;
            swipeCandidate = false;
            swipeCaptured = false;
        }
        boolean panelShown = !verticalMode || fileDrawerOpen;
        if (movePanelButton != null) {
            movePanelButton.setVisibility(verticalMode ? View.GONE : View.VISIBLE);
        }

        int sideInset = onLeft ? insetLeft : insetRight;
        if (ui != null) {
            ui.topInset = insetTop;
        }

        float baseW = root.getWidth() - insetLeft - insetRight;

        // Horizontal: keep the original default until the user resizes.
        // Portrait: keep the existing overlaid file drawer.
        int available = availableSplitWidth();
        int effectivePanelWidth = panelWidth;
        if (!verticalMode && available > 1) {
            int requested = landscapePanelFraction >= 0f
                ? Math.round(available * landscapePanelFraction) : panelWidth;
            effectivePanelWidth = clampPanelWidth(requested, available);
            displayedPanelWidth = effectivePanelWidth;
        }
        int cursor = sideInset;
        int panelOffset = 0;
        int editorOffset = 0;
        int reserved = 0;

        if (panelShown && !verticalMode) {
            panelOffset = cursor + margin;
            cursor += margin + effectivePanelWidth + margin;
            reserved = cursor - sideInset;
        }

        int editorWidth = ViewGroup.LayoutParams.MATCH_PARENT;
        if (verticalMode) {
            editorOffset = 0;
            editorWidth = baseW > 0f
                ? Math.max(0, (int) baseW)
                : ViewGroup.LayoutParams.MATCH_PARENT;
        } else {
            editorOffset = panelShown ? cursor : sideInset;
            if (baseW > 0f) {
                editorWidth = Math.max(0,
                    (int) baseW - (editorOffset - sideInset));
            }
        }

        RelativeLayout.LayoutParams placeholderLp = new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        placeholderLp.topMargin = insetTop;
        placeholderLp.bottomMargin = insetBottomIme;
        placeholderLp.leftMargin = insetLeft + (!verticalMode && onLeft ? reserved : 0);
        placeholderLp.rightMargin = insetRight + (!verticalMode && !onLeft ? reserved : 0);
        placeholder.setLayoutParams(placeholderLp);

        if (verticalMode) {
            int drawerWidth = Math.max(0, Math.min((int) (baseW * 0.86f), dp(340)));
            RelativeLayout.LayoutParams panelLp = new RelativeLayout.LayoutParams(
                drawerWidth, ViewGroup.LayoutParams.MATCH_PARENT);
            panelLp.addRule(RelativeLayout.ALIGN_PARENT_LEFT);
            panelLp.leftMargin = insetLeft;
            panelLp.rightMargin = insetRight;
            panelLp.topMargin = insetTop;
            panelLp.bottomMargin = insetBottomIme;
            panel.setLayoutParams(panelLp);
        } else {
            RelativeLayout.LayoutParams panelLp = new RelativeLayout.LayoutParams(
                effectivePanelWidth, ViewGroup.LayoutParams.MATCH_PARENT);
            panelLp.addRule(onLeft
                ? RelativeLayout.ALIGN_PARENT_LEFT : RelativeLayout.ALIGN_PARENT_RIGHT);
            panelLp.topMargin = insetTop;
            panelLp.bottomMargin = insetBottomIme;
            if (onLeft) {
                panelLp.leftMargin = panelOffset - margin;
            } else {
                panelLp.rightMargin = panelOffset - margin;
            }
            panel.setLayoutParams(panelLp);
        }
        // O painel da Activity de edicao vertical e posicionado por translacao.
        // Nao alternar a visibilidade aqui durante o arraste.
        if (!verticalMode) {
            panel.setTranslationX(0f);
            panel.setVisibility(panelShown ? View.VISIBLE : View.GONE);
        }
        RelativeLayout.LayoutParams scrimLp = new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        scrimLp.leftMargin = insetLeft;
        scrimLp.rightMargin = insetRight;
        scrimLp.topMargin = insetTop;
        scrimLp.bottomMargin = insetBottomIme;
        drawerScrim.setLayoutParams(scrimLp);
        if (verticalMode) {
            updateDrawerProgress(drawerProgress);
        } else {
            drawerScrim.setAlpha(1f);
            drawerScrim.setVisibility(View.GONE);
        }

        RelativeLayout.LayoutParams editorLp = new RelativeLayout.LayoutParams(
            editorWidth, ViewGroup.LayoutParams.MATCH_PARENT);
        editorLp.addRule(verticalMode || onLeft
            ? RelativeLayout.ALIGN_PARENT_LEFT : RelativeLayout.ALIGN_PARENT_RIGHT);
        editorLp.topMargin = insetTop;
        editorLp.bottomMargin = insetBottomIme;
        if (verticalMode || onLeft) {
            editorLp.leftMargin = verticalMode ? insetLeft + editorOffset : editorOffset;
        } else {
            editorLp.rightMargin = editorOffset;
        }
        editorView.setLayoutParams(editorLp);
        editorView.setVisibility(View.VISIBLE);

        if (verticalMode || available <= 1) {
            if (splitPointerId != -1) finishSplitResize();
            splitDivider.setVisibility(View.GONE);
        } else {
            RelativeLayout.LayoutParams splitLp = new RelativeLayout.LayoutParams(
                2 * margin, ViewGroup.LayoutParams.MATCH_PARENT);
            splitLp.addRule(onLeft ? RelativeLayout.ALIGN_PARENT_LEFT
                : RelativeLayout.ALIGN_PARENT_RIGHT);
            splitLp.topMargin = insetTop;
            splitLp.bottomMargin = insetBottomIme;
            if (onLeft) splitLp.leftMargin = insetLeft + effectivePanelWidth;
            else splitLp.rightMargin = insetRight + effectivePanelWidth;
            splitDivider.setLayoutParams(splitLp);
            splitDivider.setVisibility(View.VISIBLE);
        }

    }

    // ------------------------------------------------------------------
    // Arvore de arquivos
    // ------------------------------------------------------------------

    private static final class Row {
        final File file;
        final int depth;
        final boolean dir;
        final boolean expanded;

        Row(File file, int depth, boolean dir, boolean expanded) {
            this.file = file;
            this.depth = depth;
            this.dir = dir;
            this.expanded = expanded;
        }
    }

    private void renderTree() {
        treeBox.removeAllViews();
        visibleTreeRows.clear();
        treeLanguageNote = null;
        treeLanguageNoteRes = 0;

        File treeRoot = effectiveTreeRoot();

        if (treeRoot == null) {
            TextView note = new TextView(activity);
            treeLanguageNote = note;
            treeLanguageNoteRes = R.string.cl_folder_unavailable;
            note.setText(activity.getString(treeLanguageNoteRes));
            note.setTextColor(COLOR_MUTED);
            note.setTextSize(13);
            note.setPadding(dp(4), dp(4), dp(4), dp(4));
            treeBox.addView(note);
            return;
        }

        String query = search == null ? "" : search.getText().toString().trim().toLowerCase(Locale.ROOT);
        ArrayList<Row> rows = new ArrayList<Row>();
        collect(treeRoot, 0, query, rows);

        if (rows.isEmpty()) {
            TextView note = new TextView(activity);
            treeLanguageNote = note;
            treeLanguageNoteRes = query.isEmpty() ? R.string.cl_no_files : R.string.cl_no_results;
            note.setText(activity.getString(treeLanguageNoteRes));
            note.setTextColor(COLOR_MUTED);
            note.setTextSize(13);
            note.setPadding(dp(4), dp(4), dp(4), dp(4));
            treeBox.addView(note);
            return;
        }

        visibleTreeRows.addAll(rows);
        appendVisibleTreeRows();
    }

    private void appendVisibleTreeRows() {
        for (Row row : visibleTreeRows) {
            treeBox.addView(buildRow(row), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ROW_HEIGHT_DP)));
        }
    }

    /** Refreshes only the rendered file list; never enumerates storage. */
    private void refreshTreeAppearance() {
        if (visibleTreeRows.isEmpty()) {
            for (int i = 0; i < treeBox.getChildCount(); i++) {
                View child = treeBox.getChildAt(i);
                if (child instanceof TextView) ((TextView) child).setTextColor(COLOR_MUTED);
            }
            return;
        }
        treeBox.removeAllViews();
        appendVisibleTreeRows();
    }

    /** Monta a lista de linhas visiveis, usando SAF direto quando o projeto externo esta aberto. */
    private boolean collect(File dir, int depth, String query, ArrayList<Row> out) {
        if (depth > MAX_DEPTH) return false;

        if (activeSafStorage != null && activeSafStorage.contains(dir)) {
            try {
                List<DirectSafStorage.Entry> kids = activeSafStorage.list(dir);
                boolean any = false;
                for (DirectSafStorage.Entry entry : kids) {
                    File f = entry.file;
                    boolean isDir = entry.directory;
                    boolean nameMatch = query.isEmpty()
                        || entry.name.toLowerCase(Locale.ROOT).contains(query);

                    if (isDir) {
                        if (query.isEmpty()) {
                            boolean isOpen = expanded.contains(f.getAbsolutePath());
                            out.add(new Row(f, depth, true, isOpen));
                            if (isOpen) collect(f, depth + 1, query, out);
                            any = true;
                        } else {
                            int mark = out.size();
                            out.add(new Row(f, depth, true, true));
                            boolean childMatch = collect(f, depth + 1, query, out);
                            if (childMatch || nameMatch) any = true;
                            else while (out.size() > mark) out.remove(out.size() - 1);
                        }
                    } else if (nameMatch) {
                        out.add(new Row(f, depth, false, false));
                        any = true;
                    }
                }
                return any;
            } catch (IOException e) {
                showProjectNotice(activity.getString(R.string.cl_access_lost));
                return false;
            }
        }

        if (dir == null || !dir.isDirectory()) return false;
        File[] kids = dir.listFiles();
        if (kids == null) return false;

        Arrays.sort(kids, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                boolean da = a.isDirectory();
                boolean db = b.isDirectory();
                if (da != db) return da ? -1 : 1;
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });

        boolean any = false;
        for (File f : kids) {
            boolean isDir = f.isDirectory();
            boolean nameMatch = query.isEmpty()
                || f.getName().toLowerCase(Locale.ROOT).contains(query);

            if (isDir) {
                if (query.isEmpty()) {
                    boolean isOpen = expanded.contains(f.getAbsolutePath());
                    out.add(new Row(f, depth, true, isOpen));
                    if (isOpen) collect(f, depth + 1, query, out);
                    any = true;
                } else {
                    int mark = out.size();
                    out.add(new Row(f, depth, true, true));
                    boolean childMatch = collect(f, depth + 1, query, out);
                    if (childMatch || nameMatch) any = true;
                    else while (out.size() > mark) out.remove(out.size() - 1);
                }
            } else if (nameMatch) {
                out.add(new Row(f, depth, false, false));
                any = true;
            }
        }
        return any;
    }

    private View buildRow(final Row row) {
        LinearLayout line = new LinearLayout(activity);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(4), 0, dp(4), 0);
        boolean selected = (activeProject != null
                && row.file.getAbsolutePath().equals(activeProject.getAbsolutePath()))
            || (editor != null && editor.isOpen()
                && row.file.getAbsolutePath().equals(editor.getFile().getAbsolutePath()));
        if (selected) {
            // Sheet look: selected row is a gold-rimmed raised plate.
            // The circuit-line decal is gone.
            line.setBackground(HorizonsKit.smoothControl(
                SHEET_CONTROL_TOP, SHEET_CONTROL_BOTTOM, SHEET_GOLD, 6));
        }

        // Linhas guia verticais, uma por nivel de profundidade.
        for (int i = 0; i < row.depth; i++) {
            line.addView(new GuideView(activity), new LinearLayout.LayoutParams(
                dp(LEVEL_WIDTH_DP), ViewGroup.LayoutParams.MATCH_PARENT));
        }

        // Seta de abrir/fechar (so para pastas).
        if (row.dir) {
            line.addView(new WorkspaceIconView(activity,
                    row.expanded ? WorkspaceIconView.CHEVRON_DOWN : WorkspaceIconView.CHEVRON_RIGHT, COLOR_MUTED),
                new LinearLayout.LayoutParams(dp(14), dp(14)));
        } else {
            line.addView(new View(activity), new LinearLayout.LayoutParams(dp(14), dp(14)));
        }

        // Pastas preservam o icone existente. Arquivos usam a mesma
        // identificacao de linguagem exibida nas abas do editor.
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(18), dp(18));
        iconLp.setMargins(dp(6), 0, dp(8), 0);
        View fileIcon = row.dir
            ? new WorkspaceIconView(activity, WorkspaceIconView.FOLDER, colorFor(row))
            : new LanguageTabIcon(activity, row.file.getName());
        line.addView(fileIcon, iconLp);

        TextView label = new TextView(activity);
        label.setText(row.file.getName());
        label.setTextColor(COLOR_TEXT);
        label.setTextSize(14);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        line.addView(label, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Game-root tag: a folder holding game.project/main.lua is a game
        // root, distinct from the plain asset folders inside it.
        // Game-root tag: a folder holding game.project/main.lua is a game
        // root — tagged wherever it sits in the current view, so game
        // folders inside a focused root stay visually distinct from the
        // plain asset folders inside them.
        if (row.dir && depthOfRow(row) < 2 && isGameRoot(row.file)) {
            TextView tag = new TextView(activity);
            tag.setText(" game ");
            tag.setTextColor(COLOR_OUTER);
            tag.setTextSize(9);
            tag.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            tag.setBackground(box(COLOR_FOLDER, 6, false));
            tag.setPadding(dp(4), dp(1), dp(4), dp(1));
            LinearLayout.LayoutParams tagLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tagLp.leftMargin = dp(6);
            line.addView(tag, tagLp);
        }

        line.setOnClickListener(v -> onRowClicked(row));
        line.setOnLongClickListener(v -> {
            showRowMenu(row, v);
            return true;
        });
        return line;
    }

    /** Depth of a rendered row relative to the current tree view root. */
    private int depthOfRow(Row row) {
        File root = effectiveTreeRoot();
        if (root == null) return row.depth;
        int depth = 0;
        File cur = row.file;
        while (cur != null && !sameFile(cur, root)) {
            depth++;
            cur = cur.getParentFile();
            if (depth > 16) break;
        }
        return depth;
    }

    /** Pasta de projeto (filho direto da pasta de jogos) que contem este arquivo. */
    private File projectOf(File file) {
        if (activeSafStorage != null && activeSafStorage.contains(file)) {
            return activeProject;
        }
        if (gamesDir == null) return null;
        File current = file;
        while (current != null) {
            File parent = current.getParentFile();
            if (parent != null && parent.getAbsolutePath().equals(gamesDir.getAbsolutePath())) {
                return current;
            }
            current = parent;
        }
        return null;
    }


    private void onRowClicked(Row row) {
        if (row.dir) {
            String path = row.file.getAbsolutePath();
            if (!expanded.remove(path)) {
                expanded.add(path);
            }
        }

        // Tocar em qualquer pasta ou arquivo de outro projeto abre esse projeto.
        File project = projectOf(row.file);
        if (project != null
            && (activeProject == null
                || !project.getAbsolutePath().equals(activeProject.getAbsolutePath()))) {
            selectProject(project);
            if (activeProject == null || !sameFile(activeProject, project)) return;
            if (!row.dir) {
                openInEditor(row.file);
            }
            return;
        }

        if (row.dir) {
            renderTree();
        } else {
            openInEditor(row.file);
        }
    }

    // ------------------------------------------------------------------
    // Criar, renomear e apagar
    // ------------------------------------------------------------------

    private static boolean sameFile(File a, File b) {
        return a.getAbsolutePath().equals(b.getAbsolutePath());
    }

    private void toast(String message) {
        CodeLoveNotice.show(activity, message);
    }

    /**
     * Aviso persistente do CodeLove para erros de selecao de projeto.
     * O texto pode ter qualquer tamanho pratico: a area central rola quando
     * ultrapassa a altura disponivel do painel.
     */
    private void showProjectNotice(String message) {
        showNotice(activity.getString(R.string.cl_project_add_failure), message);
    }

    private void showNotice(String titleText, String message) {
        if (projectNotice != null) {
            root.removeView(projectNotice);
            projectNotice = null;
        }

        LinearLayout sheet = new LinearLayout(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(box(COLOR_PANEL, 18, true));
        sheet.setPadding(dp(16), dp(14), dp(16), dp(12));
        sheet.setElevation(dp(12));

        TextView title = new TextView(activity);
        title.setText(titleText);
        title.setTextColor(COLOR_TEXT);
        title.setTextSize(15);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        sheet.addView(title, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView messageScroll = new ScrollView(activity);
        messageScroll.setFillViewport(false);
        messageScroll.setVerticalScrollBarEnabled(true);
        TextView body = new TextView(activity);
        body.setText(message == null ? activity.getString(R.string.cl_unexpected_error) : message);
        body.setTextColor(COLOR_MUTED);
        body.setTextSize(13);
        body.setLineSpacing(dp(2), 1.0f);
        body.setTextIsSelectable(true);
        body.setPadding(0, dp(9), dp(4), dp(9));
        messageScroll.addView(body, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams messageLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        messageLp.setMargins(0, dp(2), 0, dp(10));
        sheet.addView(messageScroll, messageLp);

        View divider = new View(activity);
        divider.setBackgroundColor(COLOR_BORDER);
        sheet.addView(divider, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(10), 0, 0);

        TextView retry = new TextView(activity);
        retry.setText(activity.getString(R.string.cl_select_again));
        retry.setTextColor(COLOR_ACCENT_TEXT);
        retry.setTextSize(13);
        retry.setGravity(Gravity.CENTER);
        retry.setBackground(box(COLOR_FOLDER, 10, false));
        retry.setPadding(dp(12), 0, dp(12), 0);
        actions.addView(retry, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        retry.setOnClickListener(v -> {
            dismissProjectNotice();
            addExistingProject();
        });
        sheet.addView(actions);

        // Comeca com largura disponivel e ajusta a largura final depois que
        // o layout raiz tiver sido medido (root.getWidth() pode ser zero no inicio).
        RelativeLayout.LayoutParams sheetLp = new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sheetLp.addRule(RelativeLayout.CENTER_IN_PARENT);
        sheetLp.setMargins(dp(16), dp(12), dp(16), dp(12));
        projectNotice = sheet;
        root.addView(sheet, sheetLp);
        sheet.bringToFront();
        root.post(() -> {
            if (projectNotice != sheet) return;
            int rootWidth = root.getWidth();
            if (rootWidth <= 0) {
                rootWidth = activity.getWindow().getDecorView().getWidth();
            }
            if (rootWidth <= 0) {
                rootWidth = activity.getResources().getDisplayMetrics().widthPixels;
            }
            int availableWidth = Math.max(dp(1), rootWidth - dp(32));
            int sheetWidth = Math.min(availableWidth, dp(360));
            RelativeLayout.LayoutParams measuredLp =
                (RelativeLayout.LayoutParams) sheet.getLayoutParams();
            measuredLp.width = sheetWidth;
            measuredLp.leftMargin = 0;
            measuredLp.rightMargin = 0;
            sheet.setLayoutParams(measuredLp);
        });
    }

    private void dismissProjectNotice() {
        if (projectNotice != null) {
            root.removeView(projectNotice);
            projectNotice = null;
        }
    }

    private void showAddMenu(View anchor) {
        if (importingLove) return;
        if (activeProject == null || activeSafStorage == null) {
            List<String> labels = Arrays.asList(
                activity.getString(R.string.cl_select_main_folder),
                activity.getString(R.string.cl_love_import));
            List<Runnable> actions = Arrays.asList(this::addExistingProject, this::chooseLoveImport);
            ui.showMenu(anchor, labels, actions);
            return;
        }

        // O botao global cria na raiz; o menu de contexto cria dentro de uma pasta.
        final File folder = activeProject;

        List<String> labels = new ArrayList<String>();
        List<Runnable> actions = new ArrayList<Runnable>();
        labels.add(activity.getString(R.string.cl_add_file_in, folder.getName()));
        actions.add(() -> newFile(folder));
        // PATCH 1 (user request): "New game file (choose type)" and the
        // "New Horizons game project (full template)" entries are removed —
        // files are plain new files; plugins come from the + workshop path.
        labels.add(activity.getString(R.string.cl_add_folder_in, folder.getName()));
        actions.add(() -> newFolder(folder));
        labels.add(activity.getString(R.string.cl_change_main_folder));
        actions.add(this::addExistingProject);
        labels.add(activity.getString(R.string.cl_love_import));
        actions.add(this::chooseLoveImport);
        ui.showMenu(anchor, labels, actions);
    }

    /** Opens export from the Android button beside Settings. */
    private void showExportDialog() {
            final File project = activeProject;
            final DirectSafStorage storage = activeSafStorage;
            if (disposed || checkingExportProject) return;
            if (project == null || storage == null) {
                toast(activity.getString(R.string.cl_export_project_required));
                return;
            }
            // A SAF folder can be selected without being a valid LÖVE project.
            // Check its actual root, not the virtual File or the active editor tab.
            checkingExportProject = true;
            new Thread(() -> {
                int error = 0;
                try {
                    boolean hasMain = false;
                    for (DirectSafStorage.Entry entry : storage.list(storage.getRoot())) {
                        if (!entry.directory && "main.lua".equals(entry.name)) {
                            hasMain = true;
                            break;
                        }
                    }
                    if (!hasMain) error = R.string.cl_export_project_required;
                } catch (IOException | RuntimeException ex) {
                    Log.w(TAG, "Cannot verify export project", ex);
                    error = R.string.cl_export_project_unreadable;
                }
                final int result = error;
                activity.runOnUiThread(() -> {
                    checkingExportProject = false;
                    if (disposed || currentInstance != this || activity.isFinishing()
                            || activity.isDestroyed()) return;
                    if (activeSafStorage != storage || activeProject == null
                            || !sameFile(activeProject, project)) return;
                    if (result != 0) {
                        toast(activity.getString(result));
                        return;
                    }
                    openVerifiedExportDialog(project, storage);
                });
            }, "CodeLove-ExportPreflight").start();
    }

    private void openVerifiedExportDialog(File project, DirectSafStorage storage) {
            GameExportDialog.show(activity, project.getAbsolutePath(),
                projectDisplayName(project), storage, name -> {
                    if (disposed || activeSafStorage != storage || activeProject == null
                            || !sameFile(activeProject, project)) {
                        toast(activity.getString(R.string.cl_export_love_project_changed));
                        return;
                    }
                    if (editor != null && editor.hasUnsavedTabs()) {
                        toast(activity.getString(R.string.cl_export_love_save_first));
                        return;
                    }
                    GameExportPackage.prepare(activity, storage, name);
                }, (name, packageName, version, code, iconUri, architecture, orientation, permissions, bundle) -> {
                    if (disposed || activeSafStorage != storage || activeProject == null
                            || !sameFile(activeProject, project)) {
                        toast(activity.getString(R.string.cl_export_love_project_changed));
                        return;
                    }
                    if (editor != null && editor.hasUnsavedTabs()) {
                        toast(activity.getString(R.string.cl_export_love_save_first));
                        return;
                    }
                    if (BuildConfig.FLAVOR.startsWith("embed")) return;
                    try {
                        Class<?> type = Class.forName("org.love2d.android.GameExportApk");
                        java.lang.reflect.Method method = type.getDeclaredMethod(
                            "prepare", Activity.class, DirectSafStorage.class,
                            String.class, String.class, String.class, int.class, Uri.class, String.class,
                            int.class, int.class, boolean.class);
                        method.setAccessible(true);
                        method.invoke(null, activity, storage, name, packageName,
                            version, code, iconUri, architecture, orientation, permissions, bundle);
                    } catch (ReflectiveOperationException e) {
                        Log.e(TAG, "Offline Android export handler unavailable", e);
                        CodeLoveNotice.error(activity, R.string.cl_locale_export_13);
                    }
                });
    }

    private void chooseLoveImport() {
        if (disposed || importingLove || preparingPlayback || playing || LoveArchivePlayback.isBusy()) return;
        if (!editorChangesAreSaved(R.string.cl_save_before_play)) return;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        // Many providers report .love as a generic ZIP or binary document.
        intent.setType("*/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivityForResult(intent, REQUEST_IMPORT_LOVE_FILE);
        } catch (RuntimeException e) {
            CodeLoveNotice.error(activity, R.string.cl_love_import_failed);
        }
    }

    private void chooseLoveDestination(Uri source, String filename) {
        if (disposed || importingLove || preparingPlayback || playing || LoveArchivePlayback.isBusy()) return;
        if (!editorChangesAreSaved(R.string.cl_save_before_play)) return;
        String name = LoveProjectImport.projectName(filename);
        if (name == null) {
            toast(activity.getString(R.string.cl_love_import_invalid_name));
            return;
        }
        CodeLoveModal.confirm(activity, activity.getString(R.string.cl_love_import),
            activity.getString(R.string.cl_love_import_destination, name),
            activity.getString(R.string.cl_love_import_choose), () -> {
                pendingLoveImport = source;
                pendingLoveName = name;
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
                try {
                    activity.startActivityForResult(intent, REQUEST_IMPORT_LOVE_DESTINATION);
                } catch (RuntimeException e) {
                    pendingLoveImport = null;
                    pendingLoveName = null;
                    CodeLoveNotice.error(activity, R.string.cl_choose_folder_failure);
                }
            }, () -> {});
    }

    private void handleLoveImportResult(int request, int result, Intent data) {
        if (request == REQUEST_IMPORT_LOVE_FILE) {
            if (result != Activity.RESULT_OK || data == null || data.getData() == null) return;
            Uri source = data.getData();
            chooseLoveDestination(source, LoveArchivePlayback.displayName(activity, source));
            return;
        }
        Uri source = pendingLoveImport;
        String name = pendingLoveName;
        pendingLoveImport = null;
        pendingLoveName = null;
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) return;
        if (source == null || name == null || importingLove) {
            CodeLoveNotice.error(activity, R.string.cl_love_import_failed);
            return;
        }
        if (!editorChangesAreSaved(R.string.cl_save_before_play)) return;
        Uri treeUri = data.getData();
        int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        SafProjectManager.ProjectSelection selection = SafProjectManager.inspectProject(activity, treeUri);
        if (!selection.isValid()) {
            showProjectNotice(selection.error);
            return;
        }
        int required = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        if (flags != required && !SafProjectManager.hasPersistedReadWritePermission(activity, treeUri)) {
            toast(activity.getString(R.string.cl_saf_permission));
            return;
        }
        importingLove = true;
        android.app.Dialog progress = CodeLoveModal.progress(activity,
            activity.getString(R.string.cl_love_import), activity.getString(R.string.cl_love_import_working));
        new Thread(() -> {
            LoveProjectImport.Result imported = LoveProjectImport.extract(
                activity, source, treeUri, selection.documentId, selection.displayName, name);
            activity.runOnUiThread(() -> {
                importingLove = false;
                if (disposed || currentInstance != this || activity.isFinishing() || activity.isDestroyed()) return;
                progress.dismiss();
                if (imported.error != 0) {
                    CodeLoveModal.message(activity, activity.getString(R.string.cl_love_import),
                        activity.getString(imported.error), activity.getString(android.R.string.ok));
                    return;
                }
                // Never discard unsaved editor text or switch before extraction succeeds.
                if (!editorChangesAreSaved(R.string.cl_save_before_play)) {
                    CodeLoveNotice.success(activity, R.string.cl_love_import_saved_only);
                    return;
                }
                String error = SafProjectManager.register(activity, treeUri, flags,
                    imported.documentId, imported.name);
                if (error != null) {
                    showProjectNotice(error + "\n" + activity.getString(R.string.cl_love_import_saved_only));
                    return;
                }
                selectDirectProject(new DirectSafStorage(activity, treeUri,
                    imported.documentId, imported.name));
                dismissProjectNotice();
                CodeLoveNotice.success(activity, R.string.cl_love_import_done);
            });
        }, "CodeLove-love-import").start();
    }

    private void addExistingProject() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        try {
            activity.startActivityForResult(intent, REQUEST_ADD_PROJECT_TREE);
        } catch (Exception e) {
            CodeLoveNotice.error(activity, R.string.cl_choose_folder_failure);
            Log.e(TAG, "Falha ao abrir o seletor SAF", e);
        }
    }

    static void handleActivityResult(Activity activity, int requestCode,
                                     int resultCode, Intent data) {
        // Assets studio image import (studio is off the menu per patch 2, but
        // the result handler stays so in-flight picks never dead-end).
        if (HorizonsAssets.handleActivityResult(requestCode, resultCode, data)) return;
        if (requestCode == REQUEST_PICK_PROJECT_FILE) {
            Workspace workspace = currentInstance;
            if (workspace != null && workspace.filePickCallback != null
                    && resultCode == android.app.Activity.RESULT_OK && data != null
                    && data.getData() != null) {
                java.util.function.Consumer<String> cb = workspace.filePickCallback;
                workspace.filePickCallback = null;
                Uri uri = data.getData();
                String rel = uri.getLastPathSegment();
                if (rel != null && rel.contains(":")) rel = rel.substring(rel.indexOf(':') + 1);
                if (rel == null) rel = "";
                final String path = rel;
                workspace.activity.runOnUiThread(() -> cb.accept(path));
            }
            return;
        }
        if (requestCode == REQUEST_IMPORT_LOVE_FILE || requestCode == REQUEST_IMPORT_LOVE_DESTINATION) {
            Workspace workspace = currentInstance;
            if (workspace != null && workspace.activity == activity && !workspace.disposed) {
                workspace.handleLoveImportResult(requestCode, resultCode, data);
            }
            return;
        }
        // Signing controls exist only in the editor flavor.
        if (!BuildConfig.FLAVOR.startsWith("embed")) {
            try {
                Class<?> type = Class.forName("org.love2d.android.GameSigningKeyUi");
                java.lang.reflect.Method handler = type.getDeclaredMethod(
                    "handleResult", Activity.class, int.class, int.class, Intent.class);
                handler.setAccessible(true);
                if ((Boolean) handler.invoke(null, activity, requestCode, resultCode, data)) {
                    return;
                }
            } catch (ReflectiveOperationException e) {
                Log.w(TAG, "Signing key result handler unavailable", e);
            }
        }
        if (GameExportDialog.handleIconResult(activity, requestCode, resultCode, data)) return;
        if (HorizonsPlatformExport.handleResult(activity, requestCode, resultCode, data)) return;
        if (GameExportPackage.handleResult(activity, requestCode, resultCode, data)) return;
        if (!BuildConfig.FLAVOR.startsWith("embed")) {
            try {
                Class<?> type = Class.forName("org.love2d.android.GameExportApk");
                java.lang.reflect.Method handler = type.getDeclaredMethod(
                    "handleResult", Activity.class, int.class, int.class, Intent.class);
                handler.setAccessible(true);
                if ((Boolean) handler.invoke(null, activity, requestCode, resultCode, data)) {
                    return;
                }
            } catch (ReflectiveOperationException e) {
                Log.w(TAG, "APK result handler unavailable", e);
            }
        }
        if (requestCode != REQUEST_ADD_PROJECT_TREE) return;

        Workspace workspace = currentInstance;
        if (workspace == null || workspace.activity != activity
            || resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            return;
        }

        try {
            Uri treeUri = data.getData();
            int grantedFlags = data.getFlags()
                & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);

            SafProjectManager.ProjectSelection selection =
                SafProjectManager.inspectProject(activity, treeUri);
            if (!selection.isValid()) {
                workspace.showProjectNotice(selection.error);
                return;
            }

            // Nao substituir a pasta persistida se houver edicoes ainda nao salvas.
            // closeAllTabs apenas exibe o aviso existente, sem descartar alteracoes.
            if (workspace.editor != null && workspace.editor.hasUnsavedTabs()) {
                workspace.editor.closeAllTabs();
                return;
            }

            String error = SafProjectManager.register(activity, treeUri, grantedFlags,
                selection.documentId, selection.displayName);
            if (error != null) {
                workspace.showProjectNotice(error);
                return;
            }

            DirectSafStorage storage = new DirectSafStorage(
                activity, treeUri, selection.documentId, selection.displayName);
            workspace.selectDirectProject(storage);
            workspace.dismissProjectNotice();
            CodeLoveNotice.success(activity, R.string.cl_folder_selected);
        } catch (RuntimeException e) {
            Log.e(TAG, "Falha inesperada ao processar a pasta selecionada pelo SAF", e);
            workspace.showProjectNotice(
                activity.getString(R.string.cl_android_folder_error));
        }
    }


    private void showRowMenu(Row row, View anchor) {
        final File file = row.file;
        List<String> labels = new ArrayList<String>();
        List<Runnable> actions = new ArrayList<Runnable>();
        boolean externalProjectRoot = row.dir
            && activeSafStorage != null
            && sameFile(file, activeProject);
        if (row.dir) {
            labels.add(activity.getString(R.string.cl_add_file_here));
            actions.add(() -> newFile(file));
            labels.add(activity.getString(R.string.cl_add_folder_here));
            actions.add(() -> newFolder(file));
        }
        // A raiz do projeto aberto nao pode ser renomeada/apagada pelo menu.
        if (!externalProjectRoot) {
            labels.add(activity.getString(R.string.cl_rename));
            actions.add(() -> rename(file));
            labels.add(activity.getString(R.string.cl_delete));
            actions.add(() -> delete(file));
            if (activeProject != null && isInside(file, activeProject)) {
                labels.add(activity.getString(R.string.cl_move_to));
                actions.add(() -> showMoveDestinationMenu(file));
            }
        }
        ui.showMenu(anchor, labels, actions);
    }

    // ------------------------------------------------------- folder management
    /** The folder the file tree renders from. */
    private File effectiveTreeRoot() {
        return activeSafStorage != null
                ? activeProject
                : ((gamesDir != null && gamesDir.isDirectory()) ? gamesDir : activeProject);
    }

    /** True when a folder is a horizons game root (game.project or main.lua inside). */
    private boolean isGameRoot(File folder) {
        return childFile(folder, "game.project") != null
                || childFile(folder, "main.lua") != null;
    }

    private void showMoveDestinationMenu(final File target) {
        if (activeProject == null || sameFile(target, activeProject)
            || !isInside(target, activeProject)) {
            return;
        }

        ArrayList<File> destinations = new ArrayList<File>();
        collectMoveFolders(activeProject, target, destinations);

        if (destinations.isEmpty()) {
            toast(activity.getString(R.string.cl_no_move_targets));
            return;
        }

        List<String> labels = new ArrayList<String>();
        List<Runnable> actions = new ArrayList<Runnable>();
        File targetParent = target.getParentFile();
        for (File destination : destinations) {
            if (targetParent != null && sameFile(destination, targetParent)) {
                continue;
            }
            String label;
            if (sameFile(destination, activeProject)) {
                label = activity.getString(R.string.cl_project_root);
            } else {
                int depth = relativeDepth(destination, activeProject);
                StringBuilder prefix = new StringBuilder();
                for (int i = 0; i < depth; i++) prefix.append("  ");
                label = prefix.toString() + destination.getName();
            }
            labels.add(label);
            actions.add(() -> moveItem(target, destination));
        }

        if (labels.isEmpty()) {
            toast(activity.getString(R.string.cl_no_move_targets));
            return;
        }

        ui.showScrollableMenu(null, activity.getString(R.string.cl_move_to), labels, actions);
    }

    private void collectMoveFolders(File directory, File target, List<File> out) {
        if (directory == null || !isInside(directory, activeProject)) return;
        if (sameFile(directory, target) || isInside(directory, target)) return;
        out.add(directory);

        if (out.size() >= 200) return;
        try {
            if (activeSafStorage != null && activeSafStorage.contains(directory)) {
                List<DirectSafStorage.Entry> children = activeSafStorage.list(directory);
                for (DirectSafStorage.Entry entry : children) {
                    if (entry.directory) {
                        collectMoveFolders(entry.file, target, out);
                        if (out.size() >= 200) return;
                    }
                }
            } else {
                File[] children = directory.listFiles();
                if (children == null) return;
                Arrays.sort(children, new Comparator<File>() {
                    @Override public int compare(File a, File b) {
                        return a.getName().compareToIgnoreCase(b.getName());
                    }
                });
                for (File child : children) {
                    if (child.isDirectory()) {
                        collectMoveFolders(child, target, out);
                        if (out.size() >= 200) return;
                    }
                }
            }
        } catch (IOException e) {
            Log.w(TAG, "Falha ao listar destinos de movimento", e);
        }
    }

    private int relativeDepth(File file, File rootDir) {
        if (file == null || rootDir == null) return 0;
        String rootPath = rootDir.getAbsolutePath();
        String filePath = file.getAbsolutePath();
        if (!isInside(file, rootDir)) return 0;
        if (sameFile(file, rootDir)) return 0;
        String relative = filePath.substring(rootPath.length() + 1);
        if (relative.isEmpty()) return 0;
        int depth = 1;
        for (int i = 0; i < relative.length(); i++) {
            if (relative.charAt(i) == File.separatorChar) depth++;
        }
        return depth;
    }

    private void moveItem(final File target, final File destination) {
        if (activeProject == null || destination == null
            || sameFile(target, activeProject) || sameFile(target, destination)
            || !isInside(target, activeProject) || !isInside(destination, activeProject)
            || isInside(destination, target)) {
            toast(activity.getString(R.string.cl_invalid_destination));
            return;
        }

        final File targetParent = target.getParentFile();
        if (targetParent != null && sameFile(targetParent, destination)) {
            toast(activity.getString(R.string.cl_already_there));
            return;
        }

        final File editedFile = editor.isOpen() ? editor.getFile() : null;
        final boolean editedInsideTarget = editedFile != null && isInside(editedFile, target);
        if (editor.hasTabInside(target) && !editor.closeTabsInside(target)) return;

        playing = false;

        final String oldPath = target.getAbsolutePath();
        final String editedRelativePath = editedInsideTarget && editedFile != null
            ? relativePath(target, editedFile) : null;

        try {
            File moved;
            if (activeSafStorage != null && activeSafStorage.contains(target)) {
                moved = activeSafStorage.move(target, destination).getAbsoluteFile();
            } else {
                moved = FileOps.move(target, destination);
            }

            if (moved == null) {
                CodeLoveNotice.error(activity, R.string.cl_cannot_move);
                return;
            }

            Set<String> next = new HashSet<String>();
            String newPath = moved.getAbsolutePath();
            for (String path : expanded) {
                if (path.equals(oldPath)) {
                    next.add(newPath);
                } else if (path.startsWith(oldPath + File.separator)) {
                    next.add(newPath + path.substring(oldPath.length()));
                } else {
                    next.add(path);
                }
            }
            expanded.clear();
            expanded.addAll(next);
            expanded.add(destination.getAbsolutePath());

            if (activeSafStorage != null) {
                queueRuntimePreparation();
            }

            renderTree();
            if (editedInsideTarget && editedRelativePath != null) {
                File reopened = new File(moved, editedRelativePath);
                if (activeSafStorage != null) {
                    refreshSafPath(moved);
                }
                openInEditor(reopened);
            }
            saveState();
            toast(activity.getString(R.string.cl_locale_export_14));
        } catch (IOException e) {
            Log.w(TAG, "File operation failed", e);
            CodeLoveNotice.error(activity, R.string.cl_cannot_move);
            renderTree();
        }
    }

    private String relativePath(File rootDir, File file) {
        String rootPath = rootDir.getAbsolutePath();
        String filePath = file.getAbsolutePath();
        if (!isInside(file, rootDir) || sameFile(file, rootDir)) return "";
        return filePath.substring(rootPath.length() + 1);
    }

    private void refreshSafPath(File directory) throws IOException {
        if (activeSafStorage == null || directory == null
            || !activeSafStorage.contains(directory)) return;
        List<DirectSafStorage.Entry> children = activeSafStorage.list(directory);
        for (DirectSafStorage.Entry child : children) {
            if (child.directory) {
                refreshSafPath(child.file);
            }
        }
    }

    private void newFile(final File folder) {
        ui.askText(activity.getString(R.string.cl_add_file_in, folder.getName()),
            "", activity.getString(R.string.cl_create),
            text -> {
                String name = FileOps.withDefaultExtension(text);
                if (activeSafStorage != null && activeSafStorage.contains(folder)) {
                    return isSafeName(name) ? null : activity.getString(R.string.cl_invalid_file_name);
                }
                return FileOps.checkName(folder, name);
            },
            text -> {
                String name = FileOps.withDefaultExtension(text);
                File file;
                if (activeSafStorage != null && activeSafStorage.contains(folder)) {
                    try {
                        file = activeSafStorage.createFile(folder, name).file;
                    } catch (IOException e) {
                        Log.w(TAG, "File operation failed", e);
            CodeLoveNotice.error(activity, R.string.cl_cannot_create_file);
                        return;
                    }
                } else {
                    file = FileOps.createFile(folder, name);
                }
                if (file == null) {
                    CodeLoveNotice.error(activity, R.string.cl_cannot_create_file);
                    return;
                }
                enterProjectOf(file);
                expanded.add(folder.getAbsolutePath());
                renderTree();
                openInEditor(file);
            });
    }

    private void newFolder(final File parent) {
        ui.askText(activity.getString(R.string.cl_add_folder_in, parent.getName()),
            "", activity.getString(R.string.cl_create),
            text -> {
                if (activeSafStorage != null && activeSafStorage.contains(parent)) {
                    return isSafeName(text) ? null : activity.getString(R.string.cl_invalid_folder_name);
                }
                return translatedNameError(FileOps.checkName(parent, text));
            },
            text -> {
                File folder;
                if (activeSafStorage != null && activeSafStorage.contains(parent)) {
                    try {
                        folder = activeSafStorage.createDirectory(parent, text).file;
                    } catch (IOException e) {
                        Log.w(TAG, "File operation failed", e);
            CodeLoveNotice.error(activity, R.string.cl_cannot_create_folder);
                        return;
                    }
                } else {
                    folder = FileOps.createFolder(parent, text);
                }
                if (folder == null) {
                    CodeLoveNotice.error(activity, R.string.cl_cannot_create_folder);
                    return;
                }
                enterProjectOf(folder);
                expanded.add(parent.getAbsolutePath());
                expanded.add(folder.getAbsolutePath());
                renderTree();
            });
    }

    /** Creates file at rel (may contain folders) under folder, writing content. */
    private File createRelativeFile(File folder, String rel, String content) {
        String[] parts = rel.split("/");
        File dir = folder;
        for (int i = 0; i < parts.length - 1; i++) {
            final String seg = parts[i];
            File next = null;
            if (activeSafStorage != null && activeSafStorage.contains(dir)) {
                try {
                    for (DirectSafStorage.Entry e : activeSafStorage.list(dir)) {
                        if (e.directory && e.name.equals(seg)) { next = e.file; break; }
                    }
                    if (next == null) next = activeSafStorage.createDirectory(dir, seg).file;
                } catch (IOException e) {
                    return null;
                }
            } else {
                next = FileOps.createFolder(dir, seg);
            }
            if (next == null) return null;
            dir = next;
        }
        String fileName = parts[parts.length - 1];
        File file;
        if (activeSafStorage != null && activeSafStorage.contains(dir)) {
            try {
                DirectSafStorage.Entry entry = activeSafStorage.createFile(dir, fileName);
                if (entry == null || !activeSafStorage.writeText(entry.file, content)) return null;
                file = entry.file;
            } catch (IOException e) {
                return null;
            }
        } else {
            file = FileOps.createFile(dir, fileName);
            if (file != null) {
                try (java.io.FileWriter w = new java.io.FileWriter(file)) {
                    w.write(content);
                } catch (IOException e) {
                    return null;
                }
            }
        }
        return file;
    }

    private File childFile(File dir, String name) {
        if (activeSafStorage != null && activeSafStorage.contains(dir)) {
            try {
                for (DirectSafStorage.Entry e : activeSafStorage.list(dir)) {
                    if (!e.directory && e.name.equals(name)) return e.file;
                }
            } catch (IOException e) {
                return null;
            }
            return null;
        }
        File f = new File(dir, name);
        return f.isFile() ? f : null;
    }

    /** Walks a relative path ("game/entities/player.lua") to a file, SAF or plain File. */
    private File resolveRelativeFile(File root, String rel) {
        File dir = root;
        String[] parts = rel.replace('\\', '/').split("/");
        for (int i = 0; i < parts.length - 1; i++) {
            String seg = parts[i];
            if (seg.isEmpty() || seg.equals(".")) continue;
            if (seg.equals("..")) return null;
            if (activeSafStorage != null && activeSafStorage.contains(dir)) {
                try {
                    File next = null;
                    for (DirectSafStorage.Entry e : activeSafStorage.list(dir)) {
                        if (e.directory && e.name.equals(seg)) { next = e.file; break; }
                    }
                    if (next == null) return null;
                    dir = next;
                } catch (IOException e) {
                    return null;
                }
            } else {
                File next = new File(dir, seg);
                if (!next.isDirectory()) return null;
                dir = next;
            }
        }
        String leaf = parts[parts.length - 1];
        if (leaf.isEmpty()) return dir.isDirectory() ? dir : null;
        return childFile(dir, leaf);
    }


    /** Dropdown with the creator tools — one menu, no clutter. */
    private void showToolsMenu() {
        if (activity.isFinishing()) return;
        final android.app.Dialog menu = new CodeLoveNotice.HostDialog(activity);
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(8), dp(6), dp(8), dp(6));
        card.setBackground(HorizonsKit.plate(COLOR_PANEL, 8, true, false));

        // Gen 2: plugin workshop — install into lib/, CHECK scans locally + online.
        addToolItem(menu, card, "Workshop",
                "Plugin library · install/uninstall · compatibility check", () -> showWorkshop());
        // Gen 2 update 4: offline diagnostics — no model, deterministic scan.
        addToolItem(menu, card, "Diagnostics",
                "Offline LuaSyntax sweep · block balance · terminal_log report", () -> {
                    if (!activity.isFinishing()) runDiagnostics();
                });
        // Patch 2: assets studio + dialogue editor removed from the menu per
        // user request — the classes stay available for a future return.
        addToolItem(menu, card, "Guide",
                "How everything works · free-tier limits", () -> HorizonsGuide.show(activity));

        menu.setContentView(card);
        menu.setCanceledOnTouchOutside(true);
        menu.show();
        HorizonsKit.assembleIn(card, 0);
        Window w = menu.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
            w.setDimAmount(0.35f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
    }

    private void addToolItem(final android.app.Dialog menu, LinearLayout card,
                             String title, String subtitle, Runnable action) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(14), dp(8), dp(14), dp(8));
        row.setBackground(box(COLOR_FIELD, 6, false));
        TextView name = new TextView(activity);
        name.setText(title);
        name.setTextSize(14);
        name.setTextColor(COLOR_TEXT);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(name, new LinearLayout.LayoutParams(-1, -2));
        TextView sub = new TextView(activity);
        sub.setText(subtitle);
        sub.setTextSize(10);
        sub.setTextColor(COLOR_MUTED);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
        sLp.topMargin = dp(2);
        row.addView(sub, sLp);
        row.setOnClickListener(v -> {
            if (menu.isShowing()) menu.dismiss();
            action.run();
        });
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
        rLp.topMargin = dp(4);
        card.addView(row, rLp);
    }

    /** Gen 2: workshop host — plugin installs land in lib/, checked locally. */
    private void showWorkshop() {
        if (activity.isFinishing()) return;
        HorizonsWorkshop.Host host = new HorizonsWorkshop.Host() {
            public Activity activity() { return activity; }
            public File projectRoot() { return activeProject; }
            public boolean isInstalled(String id) {
                if (activeProject == null) return false;
                File dir = new File(activeProject, "lib/" + id);
                if (dir.isDirectory()) return true;
                return new File(activeProject, "lib/" + id + ".lua").isFile();
            }
            public void install(String id) {
                if (activeProject == null) return;
                // copy from the vendored template assets (single plugin dir)
                StringBuilder log = new StringBuilder();
                HorizonsTemplates.materializePlugin(activity, activeSafStorage,
                    activeProject, id, log);
                activity.runOnUiThread(Workspace.this::renderTree);
            }
            public void uninstall(String id) {
                if (activeProject == null) return;
                FileOps.deleteRecursive(new File(activeProject, "lib/" + id));
                File single = new File(activeProject, "lib/" + id + ".lua");
                if (single.isFile() && !single.delete()) { /* best effort */ }
                activity.runOnUiThread(Workspace.this::renderTree);
            }
            public String readPluginFile(String relPath) {
                try {
                    File f = activeProject == null ? null
                        : resolveRelativeFile(activeProject, relPath);
                    return f == null ? null : readProjectFileRaw(f);
                } catch (Exception e) {
                    return null;
                }
            }
            public java.util.List<String> pluginFiles(String id) {
                java.util.List<String> out = new java.util.ArrayList<>();
                if (activeProject == null) return out;
                collectPluginFiles(new File(activeProject, "lib/" + id),
                    "lib/" + id, out, 0);
                File single = new File(activeProject, "lib/" + id + ".lua");
                if (single.isFile()) out.add("lib/" + id + ".lua");
                return out;
            }
            public void onResult(String line) {
                activity.runOnUiThread(() ->
                    editor.appendLog(line, Workspace.SHEET_GOLD));
            }
        };
        HorizonsWorkshop.show(activity, host);
    }

    /** Lists plugin files (depth-limited) for the checker. */
    private void collectPluginFiles(File dir, String rel, java.util.List<String> out, int depth) {
        if (dir == null || !dir.isDirectory() || depth > 4 || out.size() >= 24) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            String childRel = rel + "/" + k.getName();
            if (k.isDirectory()) {
                collectPluginFiles(k, childRel, out, depth + 1);
            } else if (k.getName().endsWith(".lua")) {
                out.add(childRel);
            }
        }
    }




    /** SAF-aware attach picker for the AI panels: pick any file in the project. */
    private void pickProjectFileThen(java.util.function.Consumer<String> onPath) {
        try {
            filePickCallback = onPath;
            android.content.Intent i = new android.content.Intent(
                android.content.Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(android.content.Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            activity.startActivityForResult(i, REQUEST_PICK_PROJECT_FILE);
        } catch (Exception e) {
            filePickCallback = null;
            toast("file picker unavailable");
        }
    }

    /** Gen 2 update 4: offline diagnostics host. */
    private void runDiagnostics() {
        HorizonsDiagnostics.Host host = new HorizonsDiagnostics.Host() {
            public Activity activity() { return activity; }
            public File projectRoot() { return activeProject; }
            public java.util.List<String> luaFiles() {
                java.util.List<String> out = new java.util.ArrayList<>();
                collectLuaFiles(activeProject, "", out, 0);
                return out;
            }
            public String readFile(String relPath) {
                try {
                    File f = activeProject == null ? null
                        : resolveRelativeFile(activeProject, relPath);
                    return f == null ? null : readProjectFileRaw(f);
                } catch (Exception e) {
                    return null;
                }
            }
            public void writeFile(String relPath, String content) {
                if (activeProject == null) return;
                File file = createRelativeFile(activeProject, relPath, content);
                if (file != null) activity.runOnUiThread(Workspace.this::renderTree);
            }
            public void terminalLog(String line, int color) {
                activity.runOnUiThread(() -> editor.appendLog(line, color));
            }
        };
        HorizonsDiagnostics.run(host);
    }

    /** Recursive .lua listing (SAF-aware), depth- and count-limited. */
    private void collectLuaFiles(File dir, String rel, java.util.List<String> out, int depth) {
        if (dir == null || depth > 6 || out.size() >= 400) return;
        if (activeSafStorage != null && activeSafStorage.contains(dir)) {
            try {
                for (DirectSafStorage.Entry e : activeSafStorage.list(dir)) {
                    String childRel = rel.isEmpty() ? e.name : rel + "/" + e.name;
                    if (e.directory) collectLuaFiles(e.file, childRel, out, depth + 1);
                    else if (e.name.endsWith(".lua")) out.add(childRel);
                }
            } catch (Exception ignored) {
            }
            return;
        }
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            String childRel = rel.isEmpty() ? k.getName() : rel + "/" + k.getName();
            if (k.isDirectory()) collectLuaFiles(k, childRel, out, depth + 1);
            else if (k.getName().endsWith(".lua")) out.add(childRel);
        }
    }


    private void listRecursive(File root, File dir, StringBuilder sb, int depth) {
        if (depth > 4) return;
        File[] kids = null;
        if (activeSafStorage != null && activeSafStorage.contains(dir)) {
            try {
                java.util.List<DirectSafStorage.Entry> entries = activeSafStorage.list(dir);
                for (DirectSafStorage.Entry e : entries) {
                    String rel = root.getAbsolutePath().length() < e.file.getAbsolutePath().length()
                            ? e.file.getAbsolutePath().substring(root.getAbsolutePath().length() + 1)
                            : e.name;
                    sb.append(rel).append(e.directory ? "/" : "").append('\n');
                    if (e.directory) listRecursive(root, e.file, sb, depth + 1);
                }
                return;
            } catch (IOException e) {
                return;
            }
        }
        kids = dir.listFiles();
        if (kids == null) return;
        java.util.Arrays.sort(kids, java.util.Comparator.comparing(File::getName));
        for (File k : kids) {
            String rel = k.getAbsolutePath().substring(root.getAbsolutePath().length() + 1);
            sb.append(rel).append(k.isDirectory() ? "/" : "").append('\n');
            if (k.isDirectory()) listRecursive(root, k, sb, depth + 1);
        }
    }

    private String readProjectFileRaw(File file) throws IOException {
        if (activeSafStorage != null && activeSafStorage.contains(file)) {
            return activeSafStorage.readText(file, 20000);
        }
        byte[] data = java.nio.file.Files.readAllBytes(file.toPath());
        return new String(data, java.nio.charset.StandardCharsets.UTF_8);
    }

    private void enterProjectOf(File file) {
        File project = projectOf(file);
        if (project != null && (activeProject == null || !sameFile(project, activeProject))) {
            selectProject(project);
        }
    }

    /** FileOps e Java puro; apenas os textos mostrados sao traduzidos. */
    private String translatedNameError(String error) {
        if (error == null) return null;
        if (error.startsWith("Nome muito longo (maximo "))
            return activity.getString(R.string.cl_fileops_long);
        if (error.startsWith("O nome nao pode ter "))
            return activity.getString(R.string.cl_fileops_chars);
        if (error.equals("Digite um nome."))
            return activity.getString(R.string.cl_fileops_enter);
        if (error.equals("Esse nome nao e permitido."))
            return activity.getString(R.string.cl_fileops_disallowed);
        if (error.equals("O nome nao pode terminar com ponto ou espaco."))
            return activity.getString(R.string.cl_fileops_ending);
        if (error.equals("Nomes terminados em .tmp sao reservados."))
            return activity.getString(R.string.cl_fileops_reserved);
        if (error.equals("Ja existe um item com esse nome."))
            return activity.getString(R.string.cl_fileops_exists);
        return error;
    }

    private void rename(final File target) {
        final File parent = target.getParentFile();
        ui.askText(activity.getString(R.string.cl_rename), target.getName(), activity.getString(R.string.cl_rename),
            text -> text.equals(target.getName()) ? null
                : ((activeSafStorage != null && activeSafStorage.contains(target))
                    ? (isSafeName(text) ? null : activity.getString(R.string.cl_invalid_name))
                    : translatedNameError(FileOps.checkName(parent, text))),
            text -> {
                if (text.equals(target.getName())) return;
                if (activeSafStorage != null && activeSafStorage.contains(target)) {
                    doDirectRename(target, text);
                } else {
                    doRename(target, new File(parent, text));
                }
            });
    }

    private void doDirectRename(File target, String newName) {
        boolean isActiveProject = activeProject != null && sameFile(target, activeProject);
        File editedFile = editor.isOpen() ? editor.getFile() : null;
        if (editor.hasTabInside(target) && !editor.closeTabsInside(target)) return;

        try {
            File dest = activeSafStorage.rename(target, newName).getAbsoluteFile();
            String oldPath = target.getAbsolutePath();
            String newPath = dest.getAbsolutePath();
            Set<String> next = new HashSet<String>();
            for (String path : expanded) {
                if (path.equals(oldPath)) next.add(newPath);
                else if (path.startsWith(oldPath + File.separator))
                    next.add(newPath + path.substring(oldPath.length()));
                else next.add(path);
            }
            expanded.clear();
            expanded.addAll(next);

            if (isActiveProject) {
                activeProject = dest;
                projectTitle.setText(activeSafStorage.getDisplayName());
                queueRuntimePreparation();
            }
            renderTree();
            if (editedFile != null && sameFile(editedFile, target)) openInEditor(dest);
            saveState();
        } catch (IOException e) {
            Log.w(TAG, "File operation failed", e);
            CodeLoveNotice.error(activity, R.string.cl_cannot_rename);
        }
    }

    private void doRename(File target, File dest) {
        boolean isActiveProject = activeProject != null && sameFile(target, activeProject);
        File editedFile = editor.isOpen() ? editor.getFile() : null;
        if (editor.hasTabInside(target) && !editor.closeTabsInside(target)) return;

        if (!target.renameTo(dest)) {
            CodeLoveNotice.error(activity, R.string.cl_cannot_rename);
            renderTree();
            return;
        }

        String oldPath = target.getAbsolutePath();
        String newPath = dest.getAbsolutePath();
        Set<String> next = new HashSet<String>();
        for (String path : expanded) {
            if (path.equals(oldPath)) next.add(newPath);
            else if (path.startsWith(oldPath + File.separator))
                next.add(newPath + path.substring(oldPath.length()));
            else next.add(path);
        }
        expanded.clear();
        expanded.addAll(next);

        if (isActiveProject) {
            activeProject = dest;
            projectTitle.setText(dest.getName());
            playing = false;
            updatePlayButton();
        } else if (activeProject != null && isInside(target, activeProject)) {
            playing = false;
            updatePlayButton();
        }

        renderTree();
        if (editedFile != null && sameFile(editedFile, target)) openInEditor(dest);
        saveState();
    }

    private void delete(final File target) {
        String what = "\"" + target.getName() + "\"";
        boolean targetIsDirectory = activeSafStorage != null
            && activeSafStorage.contains(target)
            ? activeSafStorage.isDirectory(target)
            : target.isDirectory();
        String message = targetIsDirectory
            ? activity.getString(R.string.cl_confirm_delete_folder, what)
            : activity.getString(R.string.cl_confirm_delete_file, what);
        ui.confirm(message, activity.getString(R.string.cl_delete), () -> doDelete(target));
    }

    private void doDelete(File target) {
        boolean isActiveProject = activeProject != null && sameFile(target, activeProject);
        if (editor.hasTabInside(target) && !editor.closeTabsInside(target)) return;

        boolean ok;
        if (activeSafStorage != null && activeSafStorage.contains(target)) {
            ok = activeSafStorage.delete(target);
        } else {
            ok = FileOps.deleteRecursive(target);
        }
        if (!ok) {
            CodeLoveNotice.error(activity, R.string.cl_cannot_delete);
            return;
        }

        expanded.remove(target.getAbsolutePath());

        if (isActiveProject) {
            deleteRuntimeProject();
            activeProject = null;
            activeSafStorage = null;
            playing = false;
            projectTitle.setText("CodeLove");
            placeholder.setVisibility(View.VISIBLE);
            updatePlayButton();
            editor.setStorage(null);
        } else if (activeProject != null && isInside(target, activeProject)) {
            playing = false;
            queueRuntimePreparation();
            updatePlayButton();
        }
        renderTree();
        saveState();
    }

    private boolean isSafeName(String name) {
        return name != null && !name.trim().isEmpty()
            && !name.equals(".") && !name.equals("..")
            && name.indexOf('/') < 0 && name.indexOf('\\') < 0;
    }

    private void openInEditor(File file) {
        if (LoveArchivePlayback.isLoveName(file.getName())) {
            if (preparingPlayback || playing || disposed) return;
            if (!editorChangesAreSaved(R.string.cl_save_before_play)) return;
            try {
                Uri uri = activeSafStorage != null && activeSafStorage.contains(file)
                    ? activeSafStorage.uriForExternalView(file) : Uri.fromFile(file);
                CodeLoveModal.choose(activity, file.getName(),
                    activity.getString(R.string.cl_love_import_choice),
                    activity.getString(R.string.cl_love_open_run),
                    () -> LoveArchivePlayback.open(activity, uri, null, false),
                    activity.getString(R.string.cl_love_import),
                    () -> chooseLoveDestination(uri, file.getName()));
            } catch (IOException | RuntimeException e) {
                CodeLoveNotice.error(activity, R.string.cl_love_open_failed);
            }
            return;
        }
        String extension = android.webkit.MimeTypeMap.getFileExtensionFromUrl(
            android.net.Uri.encode(file.getName()));
        String mime = android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(extension.toLowerCase(java.util.Locale.ROOT));
        if (mime != null && (mime.startsWith("image/") || mime.startsWith("audio/"))) {
            openExternalMedia(file, mime);
            return;
        }
        editor.setStorage(activeSafStorage != null && activeSafStorage.contains(file)
            ? activeSafStorage : null);
        if (editor.open(file)) {
            setDrawerOpen(false);
            applyLayout();
            renderTree();
            saveState();
        } else if (!editor.hasUnsavedChanges()) {
            CodeLoveNotice.error(activity, R.string.cl_file_unopenable);
        }
    }

    private void openExternalMedia(File file, String mime) {
        try {
            Uri uri;
            if (activeSafStorage != null && activeSafStorage.contains(file)) {
                uri = activeSafStorage.uriForExternalView(file);
            } else {
                File root = activity.getExternalFilesDir(null);
                if (root == null) throw new IOException("Storage unavailable");
                String base = root.getCanonicalPath() + File.separator;
                String path = file.getCanonicalPath();
                if (!path.startsWith(base)) throw new IOException("Outside provider root");
                uri = android.provider.DocumentsContract.buildDocumentUri(
                    activity.getPackageName() + ".documents", "root:" + path.substring(base.length()));
            }
            Intent view = new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(uri, mime);
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            view.setClipData(android.content.ClipData.newRawUri(file.getName(), uri));
            activity.startActivity(view);
        } catch (android.content.ActivityNotFoundException e) {
            CodeLoveNotice.error(activity, R.string.cl_external_media_no_app);
        } catch (Exception e) {
            CodeLoveNotice.error(activity, R.string.cl_external_media_failed);
        }
    }

    private static boolean isInside(File file, File dir) {
        String f = file.getAbsolutePath();
        String d = dir.getAbsolutePath();
        return f.equals(d) || f.startsWith(d + File.separator);
    }

    private void onFileSaved(File file) {
        if (saveIcon != null) saveIcon.setKind(WorkspaceIconView.CHECK);
        if (activeProject != null && isInside(file, activeProject)) {
            boolean wasPlaying = playing;
            playing = false;
            if (activeSafStorage != null) {
                queueRuntimePreparation();
            }
            updatePlayButton();
            // Gen-1 preview patch: a save while the game is running restarts
            // the preview automatically, so edits appear without re-tapping
            // RUN (the runtime snapshot above has already picked them up).
            if (wasPlaying && autoRerunOnSave() && !preparingPlayback
                    && !LoveArchivePlayback.isBusy() && !disposed) {
                root.postDelayed(() -> {
                    if (!disposed && !playing && !preparingPlayback
                            && currentInstance == Workspace.this) {
                        togglePlayback();
                    }
                }, 250);
            }
        }
    }

    /** Setting: auto-rerun the preview after a save (default on). */
    private boolean autoRerunOnSave() {
        return !prefs.getBoolean("pref_disable_auto_rerun", false);
    }

    /** Auto-save throttle (user request, patch 2): background saves are
     *  limited to one write per minute, so typing never hammers storage.
     *  The manual header SAVE button stays instant (bypasses the cooldown),
     *  and run/preview still saves silently first — those paths call
     *  saveNow()/saveAllSilently() directly. */
    private static final long AUTO_SAVE_COOLDOWN_MS = 60_000L;
    private final Runnable autoSaveRunnable = this::runAutoSave;
    private boolean autoSaveScheduled;
    private long lastAutoSaveAt;

    private void scheduleAutoSave() {
        if (autoSaveScheduled) return;
        long now = SystemClock.elapsedRealtime();
        long wait = lastAutoSaveAt == 0L ? AUTO_SAVE_COOLDOWN_MS
            : Math.max(0L, AUTO_SAVE_COOLDOWN_MS - (now - lastAutoSaveAt));
        autoSaveScheduled = true;
        // First burst of a session also respects the cooldown: an edit at
        // t=0 saves at t=60s, not immediately (user request "1 minute").
        editor.getView().postDelayed(autoSaveRunnable,
            lastAutoSaveAt == 0L ? AUTO_SAVE_COOLDOWN_MS : wait);
    }

    private void runAutoSave() {
        autoSaveScheduled = false;
        if (editor == null || !editor.isOpen()) return;
        // saveNow's own external-change dialog still protects conflicts;
        // typing continues undisturbed otherwise.
        if (editor.saveNow()) {
            lastAutoSaveAt = SystemClock.elapsedRealtime();
        }
        // Edits that arrived during the write: reschedule only if still dirty.
        if (editor.hasUnsavedChanges()) scheduleAutoSave();
    }

    /** Manual save from the header SAVE icon: instant, cooldown-exempt. */
    private void saveCurrentFile() {
        if (editor == null || !editor.isOpen()) return;
        if (editor.saveNow()) {
            lastAutoSaveAt = SystemClock.elapsedRealtime();
            if (saveIcon != null) saveIcon.setKind(WorkspaceIconView.CHECK);
        }
    }

    private String projectDisplayName(File project) {
        if (activeSafStorage != null && activeSafStorage.contains(project)) {
            return activeSafStorage.getDisplayName();
        }
        return project == null ? "CodeLove" : project.getName();
    }

    private void selectDirectProject(DirectSafStorage storage) {
        selectProjectInternal(storage.getRoot(), storage);
    }

    private void selectProject(File project) {
        selectProjectInternal(project, null);
    }

    private void selectProjectInternal(File project, DirectSafStorage storage) {
        boolean changingProject = activeProject == null
            || !sameFile(activeProject, project)
            || activeSafStorage != storage;
        if (editor != null && editor.isOpen() && changingProject && !editor.closeAllTabs()) {
            return;
        }

        activeSafStorage = storage;
        activeProject = project;
        expanded.add(project.getAbsolutePath());
        playing = false;

        editor.setStorage(storage);
        if (storage != null) {
            queueRuntimePreparation();
        } else {
            deleteRuntimeProject();
        }

        projectTitle.setText(projectDisplayName(project));
        placeholder.setVisibility(View.GONE);
        updatePlayButton();
        renderTree();
        saveState();
    }

    /** Nunca gravar arquivos indiretamente ao executar ou reiniciar o jogo. */
    private boolean editorChangesAreSaved(int messageId) {
        if (editor != null && editor.hasUnsavedTabs()) {
            toast(activity.getString(messageId));
            return false;
        }
        return true;
    }

    private void openStandalonePlayback(File project) {
        if (project == null || !project.isDirectory()) return;
        if (editor != null && editor.hasUnsavedTabs()) {
            toast(activity.getString(R.string.cl_save_before_play));
            return;
        }
        Intent intent = new Intent(activity, GameActivity.class);
        intent.putExtra(EXTRA_RUNTIME_ONLY, true);
        intent.putExtra(EXTRA_RUNTIME_PROJECT, project.getAbsolutePath());
        playing = true;
        updatePlayButton();
        activity.startActivity(intent);
    }

    private void launchStandalonePlayback() {
        if (preparingPlayback || playing || disposed || LoveArchivePlayback.isBusy()) return;
        if (activeProject == null) {
            toast(activity.getString(R.string.cl_select_project_hint));
            return;
        }
        // Reference HTML: TERMINAL badge flips to COMPILING..., logs the run.
        editor.setConsoleBadge("COMPILING...");
        editor.appendLog("> Executing " + activeProject.getName()
            + " via MARK-IV VM...", COLOR_FOLDER);
        // Run/preview saves everything silently first — no save prompt.
        if (editor != null && editor.hasUnsavedTabs()
                && !editor.saveAllSilently()) {
            editor.setConsoleBadge("SAVE FAILED");
            editor.appendLog("Save failed — run aborted.", COLOR_DANGER);
            toast(activity.getString(R.string.cl_save_failure));
            return;
        }
        if (activeSafStorage != null) {
            final DirectSafStorage storage = activeSafStorage;
            final File selected = activeProject;
            preparingPlayback = true;
            RUNTIME_QUEUE.execute(() -> {
                File prepared = null;
                try {
                    prepared = prepareRuntimeSnapshot(storage, true);
                } finally {
                    final File ready = prepared;
                    activity.runOnUiThread(() -> {
                        preparingPlayback = false;
                        if (ready == null || disposed || currentInstance != this
                            || storage != activeSafStorage || activeProject == null
                            || !sameFile(activeProject, selected)) return;
                        editor.setConsoleBadge("EXIT 0");
                        openStandalonePlayback(ready);
                    });
                }
            });
        } else {
            editor.setConsoleBadge("EXIT 0");
            openStandalonePlayback(activeProject);
        }
    }

    private void togglePlayback() {
        launchStandalonePlayback();
    }


    private static final java.util.concurrent.ExecutorService RUNTIME_QUEUE =
        java.util.concurrent.Executors.newSingleThreadExecutor();

    // ---- Gen 2: editor terminal run-log handling ----------------------

    /** PATCH 1: header SEARCH button (next to SAVE) — toggles the editor's
     *  in-file find bar: text, words, anything in the open file. */
    private void buildHeaderSearchButton() {
        headerSearchButton = new LinearLayout(activity);
        headerSearchButton.setGravity(Gravity.CENTER);
        bindAppearance(() -> headerSearchButton.setBackground(
            HorizonsKit.smoothControl(
                SHEET_CONTROL_TOP, SHEET_CONTROL_BOTTOM, SHEET_BORDER, 8)));
        headerSearchButton.addView(appearanceIcon(WorkspaceIconView.SEARCH, () -> COLOR_TEXT),
            new LinearLayout.LayoutParams(dp(20), dp(20)));
        bindLanguage(() -> setButtonHint(headerSearchButton, "Search in file"));
        headerSearchButton.setOnClickListener(v -> editor.toggleFindBar());
        pressScale(headerSearchButton);
    }

    /** Terminal toggle landed (via the editor Listener): if turning ON with
     *  no fresh run log, the offline handler asks to start the preview
     *  first (user request). */
    void onLogAgentToggled() {
        if (HorizonsRunLog.isEnabled(activity) && !HorizonsRunLog.hasRecentRunLog()) {
            HorizonsRunLog.offlineStartFlow(logAgentHost());
        }
    }

    /** Resume-after-preview hook: armed = enabled AND a fresh captured log. */
    private void runLogAgentIfArmed() {
        if (!HorizonsRunLog.isEnabled(activity)) return;
        if (!HorizonsRunLog.hasRecentRunLog()) return;
        HorizonsRunLog.maybeAnalyze(logAgentHost());
    }

    private HorizonsRunLog.Host logAgentHost() {
        return new HorizonsRunLog.Host() {
            public Activity activity() { return activity; }
            public File projectRoot() { return activeProject; }
            public String readFile(String relPath) {
                try {
                    File f = activeProject == null ? null : resolveRelativeFile(activeProject, relPath);
                    return f == null ? null : readProjectFileRaw(f);
                } catch (Exception e) {
                    return null;
                }
            }
            public void writeFile(String relPath, String content) {
                if (activeProject == null) return;
                File file = createRelativeFile(activeProject, relPath, content);
                if (file != null) activity.runOnUiThread(Workspace.this::renderTree);
            }
            public void terminalLog(String line, int color) {
                activity.runOnUiThread(() -> editor.appendLog(line, color));
            }
            public void badge(String text) {
                activity.runOnUiThread(() -> editor.setConsoleBadge(text));
            }
            public void setInputEnabled(boolean enabled) {
                activity.runOnUiThread(() -> editor.setInputEnabled(enabled));
            }
            public void runPreview() {
                activity.runOnUiThread(Workspace.this::launchStandalonePlayback);
            }
        };
    }

    private void queueRuntimePreparation() {
        final DirectSafStorage storage = activeSafStorage;
        if (storage == null || disposed) return;
        RUNTIME_QUEUE.execute(() -> prepareRuntimeSnapshot(storage, false));
    }

    private File prepareRuntimeSnapshot(DirectSafStorage storage, boolean announceFailure) {
        if (disposed || currentInstance != this || storage != activeSafStorage) return null;
        File storageRoot = storage.getRoot();
        File storageKey = storageRoot == null ? null : storageRoot.getParentFile();
        String runtimeKey = storageKey == null ? "project" : storageKey.getName();
        File destination = new File(new File(activity.getCacheDir(), "codelove-runtime"),
            runtimeKey);
        try {
            storage.createRuntimeSnapshot(destination);
            if (runtimeProject != null && !sameFile(runtimeProject, destination)) {
                storage.deleteLocalSnapshot(runtimeProject);
            }
            runtimeProject = destination;
            return destination;
        } catch (IOException e) {
            Log.w(TAG, "Falha ao preparar o projeto para execucao", e);
            if (announceFailure) {
                activity.runOnUiThread(() -> {
                    if (!disposed && currentInstance == this && storage == activeSafStorage)
                        toast(activity.getString(R.string.cl_locale_export_15));
                });
            }
            return null;
        }
    }

    private void deleteRuntimeProject() {
        final DirectSafStorage storage = activeSafStorage;
        RUNTIME_QUEUE.execute(() -> {
            if (runtimeProject != null) {
                if (storage != null) storage.deleteLocalSnapshot(runtimeProject);
                else FileOps.deleteRecursive(runtimeProject);
                runtimeProject = null;
            }
            File fallback = new File(activity.getCacheDir(), "codelove-runtime");
            if (fallback.isDirectory()) {
                File[] children = fallback.listFiles();
                if (children != null) {
                    for (File child : children) FileOps.deleteRecursive(child);
                }
            }
        });
    }

    private void updatePlayButton() {
        int kind = playing ? WorkspaceIconView.PAUSE : WorkspaceIconView.PLAY;
        if (headerPlayIcon != null) headerPlayIcon.setKind(kind);
        if (panelPlayIcon != null) panelPlayIcon.setKind(kind);
        // Play sempre legivel e clicavel; sem projeto, o clique orienta
        // o usuario em vez de ficar escuro e ignorar o toque.
        if (headerPlayButton != null) {
            headerPlayButton.setEnabled(true);
            headerPlayButton.setAlpha(1f);
        }
        if (panelPlayButton != null) {
            panelPlayButton.setEnabled(true);
            panelPlayButton.setAlpha(1f);
        }
    }


    /** Guarda onde voce parou: projeto aberto, arquivo no editor e lado do painel. */
    private void saveState() {
        prefs.edit()
            .putString("project", activeProject == null ? "" : activeProject.getAbsolutePath())
            .putString("file", (editor != null && editor.isOpen()) ? editor.getFile().getAbsolutePath() : "")
            .putBoolean("panel_left", onLeft)
            .apply();
    }

    /** Ao abrir o app, volta para o projeto e o arquivo em que voce estava. */
    private void restoreState() {
        String projectPath = prefs.getString("project", "");
        String filePath = prefs.getString("file", "");
        if (projectPath.isEmpty() || gamesDir == null) {
            return;
        }
        File project = new File(projectPath);
        if (!project.isDirectory() || sameFile(project, gamesDir) || !isInside(project, gamesDir)) {
            return;
        }
        selectProject(project);
    }

    private volatile boolean disposed = false;

    /** Aviso que cobre a area do jogo enquanto nenhum projeto estiver aberto. */
    private LinearLayout buildPlaceholder() {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        bindAppearance(() -> box.setBackgroundColor(COLOR_OUTER));
        box.setClickable(true); // nao deixa o toque passar para o jogo escondido
        box.setVisibility(activeProject == null ? View.VISIBLE : View.GONE);

        TextView title = new TextView(activity);
        bindLanguage(() -> title.setText(activity.getString(R.string.cl_none_selected)));
        bindAppearance(() -> title.setTextColor(COLOR_TEXT));
        title.setTextSize(18);
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        TextView hint = new TextView(activity);
        bindLanguage(() -> hint.setText(activity.getString(R.string.cl_select_project_hint)));
        bindAppearance(() -> hint.setTextColor(COLOR_MUTED));
        hint.setTextSize(14);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(6), 0, 0);
        box.addView(hint);
        return box;
    }

    private int colorFor(Row row) {
        if (row.dir) {
            return COLOR_FOLDER;
        }
        String name = row.file.getName().toLowerCase(Locale.ROOT);
        if (name.endsWith(".lua")) {
            return COLOR_LUA;
        }
        if (name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg")
            || name.endsWith(".gif") || name.endsWith(".webp")) {
            return COLOR_IMAGE;
        }
        return COLOR_OTHER;
    }

    /** Ilustracao simples do formato de tela na escolha inicial de orientacao. */
    private final class OrientationPreviewView extends View {
        private final boolean portrait;
        private final Paint previewPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        OrientationPreviewView(Context context, boolean portrait) {
            super(context);
            this.portrait = portrait;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float width = getWidth();
            float height = getHeight();
            float screenWidth = portrait ? width * 0.46f : width * 0.84f;
            float screenHeight = portrait ? height * 0.84f : height * 0.52f;
            float left = (width - screenWidth) / 2f;
            float top = (height - screenHeight) / 2f;
            float radius = dp(5);

            // Moldura e superficie representam a janela do editor CodeLove.
            previewPaint.setStyle(Paint.Style.FILL);
            previewPaint.setColor(COLOR_OUTER);
            canvas.drawRoundRect(left, top, left + screenWidth, top + screenHeight,
                radius, radius, previewPaint);

            previewPaint.setStyle(Paint.Style.STROKE);
            previewPaint.setStrokeWidth(Math.max(1f, dp(1)));
            previewPaint.setColor(COLOR_BORDER);
            canvas.drawRoundRect(left, top, left + screenWidth, top + screenHeight,
                radius, radius, previewPaint);

            previewPaint.setStyle(Paint.Style.FILL);
            previewPaint.setColor(COLOR_FIELD);
            float headerHeight = Math.max(dp(5), screenHeight * 0.16f);
            canvas.drawRoundRect(left + dp(1), top + dp(1),
                left + screenWidth - dp(1), top + headerHeight, radius, radius, previewPaint);

            float innerTop = top + headerHeight + dp(3);
            float innerBottom = top + screenHeight - dp(4);
            if (!portrait) {
                float sidebarRight = left + screenWidth * 0.29f;
                previewPaint.setColor(COLOR_PANEL);
                canvas.drawRect(left + dp(2), innerTop, sidebarRight, innerBottom, previewPaint);
                previewPaint.setColor(COLOR_LUA);
                canvas.drawRect(left + dp(5), innerTop + dp(4),
                    left + dp(8), innerTop + dp(7), previewPaint);
                drawCodeLine(canvas, left + dp(12), innerTop + dp(5),
                    sidebarRight - dp(4), COLOR_MUTED);
                drawCodeLine(canvas, sidebarRight + dp(5), innerTop + dp(5),
                    left + screenWidth - dp(6), COLOR_FOLDER);
                drawCodeLine(canvas, sidebarRight + dp(5), innerTop + dp(11),
                    left + screenWidth - dp(12), COLOR_MUTED);
                drawCodeLine(canvas, sidebarRight + dp(5), innerTop + dp(17),
                    left + screenWidth - dp(18), COLOR_MUTED);
            } else {
                drawCodeLine(canvas, left + dp(6), innerTop + dp(5),
                    left + screenWidth - dp(6), COLOR_FOLDER);
                drawCodeLine(canvas, left + dp(6), innerTop + dp(11),
                    left + screenWidth - dp(12), COLOR_MUTED);
                drawCodeLine(canvas, left + dp(6), innerTop + dp(17),
                    left + screenWidth - dp(9), COLOR_MUTED);
                drawCodeLine(canvas, left + dp(6), innerTop + dp(23),
                    left + screenWidth - dp(18), COLOR_MUTED);
            }
        }

        private void drawCodeLine(Canvas canvas, float start, float y, float end, int color) {
            if (end <= start) return;
            previewPaint.setColor(color);
            previewPaint.setStrokeWidth(Math.max(1f, dp(2)));
            previewPaint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawLine(start, y, end, y, previewPaint);
        }
    }

    /** Linha vertical fina que liga pais e filhos na arvore. */
    private static final class GuideView extends View {
        private final Paint paint = new Paint();

        GuideView(Context context) {
            super(context);
            paint.setColor(COLOR_BORDER);
            paint.setStrokeWidth(2f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float x = getWidth() / 2f;
            canvas.drawLine(x, 0f, x, (float) getHeight(), paint);
        }
    }
}