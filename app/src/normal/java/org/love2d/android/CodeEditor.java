/*
 * CodeLove - editor de codigo.
 *
 * Abre arquivos de texto, mostra numeros de linha e cores (Lua).
 * Usa o motor Sora; as gravacoes sao controladas pelo Workspace.
 *
 * Baseado no LOVE para Android (licenca zlib). Versao alterada.
 */

package org.love2d.android;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import android.widget.ImageButton;

import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Map;
import java.util.Locale;

final class CodeEditor {
    interface Storage {
        String readText(File file, long maxBytes) throws IOException;
        boolean writeText(File file, String text);
    }

    interface Listener {
        /** Chamado quando o usuario altera o texto do editor. */
        void onEdited();

        /** Chamado depois que o arquivo foi gravado no disco. */
        void onSaved(File file);

        /** Chamado quando o editor foi fechado. */
        void onClosed();
        void onFilesRequested();
        void onActiveTabChanged();

        /** Gen 2: the terminal AI toggle flipped — the host (Workspace)
         *  starts the offline log-agent flow when needed. */
        void onLogAgentToggled(boolean enabled);

    }

    private static final String TAG = "CodeLove";
    private static final long MAX_BYTES = 512L * 1024L;

    private static int COLOR_KEYWORD = 0xFFE0995A;
    private static int COLOR_NUMBER = 0xFFF5A623;
    private static int COLOR_STRING = 0xFF6FB8D8;
    private static int COLOR_COMMENT = 0xFF8A8D93;

    /** Mantem realce Lua legivel tanto no escuro quanto no claro. */
    static void configureSyntaxTheme(boolean light) {
        // Dark: amber HUD reference — tan keywords, amber numbers, blue strings.
        COLOR_KEYWORD = light ? 0xFFA44C0B : 0xFFE0995A;
        COLOR_NUMBER = light ? 0xFFA45112 : 0xFFF5A623;
        COLOR_STRING = light ? 0xFF1B6A8F : 0xFF6FB8D8;
        COLOR_COMMENT = light ? 0xFF66738B : 0xFF8A8D93;
    }

    private final Activity activity;
    private final OverlayUi ui;
    private final Listener listener;
    private Storage storage;
    private final LinearLayout view;
    private final LinearLayout header;
    private final View headerSpacer;
    private final TextView title;
    private final LinearLayout emptyState;
    private final View headerDivider;
    private final TextView emptyTitle;
    private final TextView filesMenuButton;
    private final HorizontalScrollView tabsScroller;
    private final LinearLayout tabsRow;
    private final LinkedHashMap<String, TabState> openTabs = new LinkedHashMap<>();
    private boolean verticalTabsLayout;
    private boolean tabsLayoutInitialized;
    private final TextView emptyHint;
    private final io.github.rosemoe.sora.widget.CodeEditor soraInput;
    private final CodeLoveParameterHints soraParameterHints;
    private final CodeLoveLuaOutdent soraOutdent;
    private final CodeLovePairedDeletion soraPairedDeletion;
    private final CodeLoveClosingOvertype soraClosingOvertype;
    // ---- Reference HTML: tab bar right controls + breadcrumb strip ----
    private LinearLayout tabsRightControls;
    private TextView quickAddButton;
    private LinearLayout breadcrumbStrip;
    private TextView breadcrumbFile;
    // ---- Reference HTML: collapsible TERMINAL panel ----
    private LinearLayout consolePanel;
    private TextView consoleBadge;
    private TextView consoleChevron;
    private LinearLayout consoleLogs;
    private ScrollView terminalScroll;   // PATCH v1.0.2: kept for auto-scroll
    private boolean consoleExpanded;
    // ---- Reference HTML: LN/COL cursor telemetry, top-right corner ----
    private TextView cursorInfo;    /** Center telemetry in the top header (survives theme change). */
    private TextView headerTelemetry;
    // PATCH 1: in-file find bar (SEARCH button beside SAVE).
    private LinearLayout findBar;
    private android.widget.EditText findField;
    private TextView findCount;
    private String findQuery = "";
    private int findIndex = -1;
    private java.util.ArrayList<int[]> findMatches = new ArrayList<>();
    /** Console panel height is animated between collapsed/expanded. */
    private android.view.ViewPropertyAnimator consoleAnimator;

    /** Estado de uma aba enquanto outro arquivo e editado. */
    private static final class TabState {
        final File file;
        final Storage storage;
        String text;
        String original;
        boolean dirty;
        int selection;
        int scrollY;
        TabState(File file, Storage storage, String text) {
            this.file = file;
            this.storage = storage;
            this.text = text;
            this.original = text;
        }
    }

    /** Copia temporaria dos textos/cursores, sem referencia a Activity ou SAF antigo. */
    static final class ThemeTab {
        final File file;
        final String text;
        final String original;
        final int selection;
        final int scrollY;
        ThemeTab(TabState tab) {
            file = tab.file;
            text = tab.text;
            original = tab.original;
            selection = tab.selection;
            scrollY = tab.scrollY;
        }
    }

    static final class ThemeTabs {
        final ArrayList<ThemeTab> tabs;
        final File activeFile;
        ThemeTabs(ArrayList<ThemeTab> tabs, File activeFile) {
            this.tabs = tabs;
            this.activeFile = activeFile;
        }
    }

    private File file;           // arquivo aberto (nulo se nenhum)
    private String originalText; // conteudo lido na abertura, usado para detectar conflito externo
    private boolean dirty;       // tem alteracao ainda nao gravada no arquivo original
    private boolean saveFailureNotified; // evita repetir o mesmo aviso a cada tentativa
    private boolean loading;     // true enquanto trocamos o texto por codigo
    private boolean highlightLua; // arquivo .lua usa linguagem e ajudas especificas
    CodeEditor(Activity activity, OverlayUi ui, Listener listener) {
        this.activity = activity;
        this.ui = ui;
        this.listener = listener;

        view = new LinearLayout(activity);
        view.setOrientation(LinearLayout.VERTICAL);
        // Sheet panel: smooth navy gradient + top sheen + steel border, no
        // rivets, no crosshair — the "lines on the panels" are gone.
        view.setBackground(HorizonsKit.smoothPanel(
            Workspace.SHEET_PANEL_TOP, Workspace.SHEET_PANEL_BOTTOM,
            Workspace.SHEET_BORDER));
        view.setPadding(dp(12), dp(12), dp(12), dp(12));

        // ---- Sheet top header: menu | telemetry (no brand) | save | run ----
        // 52dp slim bezel. The CodeLove name is gone; only telemetry remains.
        header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackground(HorizonsKit.smoothControl(
            Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
            Workspace.SHEET_BORDER, 6));

        filesMenuButton = new TextView(activity);
        filesMenuButton.setText("\u2630");
        filesMenuButton.setTextColor(Workspace.COLOR_TEXT);
        filesMenuButton.setTextSize(20);
        filesMenuButton.setGravity(Gravity.CENTER);
        filesMenuButton.setContentDescription(activity.getString(R.string.cl_open_files));
        filesMenuButton.setBackground(HorizonsKit.smoothControl(
            Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
            Workspace.SHEET_BORDER, 5));
        filesMenuButton.setVisibility(View.GONE);
        filesMenuButton.setOnClickListener(v -> listener.onFilesRequested());
        LinearLayout.LayoutParams menuLp = new LinearLayout.LayoutParams(dp(40), dp(36));
        menuLp.setMargins(0, 0, dp(8), 0);
        header.addView(filesMenuButton, menuLp);

        // Centro: telemetria apenas (SYS: ONLINE // MARK-IV). Nome removido.
        TextView telemetry = new TextView(activity);
        telemetry.setText("SYS: ONLINE // MARK-IV");
        telemetry.setTextColor(Workspace.COLOR_FOLDER);
        telemetry.setTextSize(9);
        telemetry.setLetterSpacing(0.22f);
        telemetry.setTypeface(Typeface.MONOSPACE);
        telemetry.setGravity(Gravity.CENTER);
        headerTelemetry = telemetry;
        LinearLayout.LayoutParams telemetryLp = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        telemetryLp.leftMargin = dp(6);
        telemetryLp.rightMargin = dp(6);
        header.addView(telemetry, telemetryLp);

        // O titulo do arquivo vive agora na faixa de breadcrumb; o centro e a marca.
        title = new TextView(activity);
        title.setTextColor(Workspace.COLOR_TEXT);
        title.setTextSize(15);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setVisibility(View.GONE); // compat: horizontal layout o usa invisivel

        // No vertical, este espaco flexivel ancora controles extras a direita.
        headerSpacer = new View(activity);
        headerSpacer.setVisibility(View.GONE);
        header.addView(headerSpacer, new LinearLayout.LayoutParams(
            0, dp(1), 1f));

        view.addView(header, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        // Abas representam apenas os arquivos abertos, nao todos de uma pasta.
        // Faixa com controles a direita: hazard pill + "+" (reference HTML).
        tabsRow = new LinearLayout(activity);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        tabsRow.setGravity(Gravity.CENTER_VERTICAL);
        tabsScroller = new HorizontalScrollView(activity);
        tabsScroller.setHorizontalScrollBarEnabled(false);
        tabsScroller.setBackgroundColor(Workspace.SHEET_CONTROL_BOTTOM);
        tabsScroller.addView(tabsRow, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout tabsBar = new LinearLayout(activity);
        tabsBar.setOrientation(LinearLayout.HORIZONTAL);
        tabsBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tabsScrollerLp = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        tabsBar.addView(tabsScroller, tabsScrollerLp);

        tabsRightControls = new LinearLayout(activity);
        tabsRightControls.setOrientation(LinearLayout.HORIZONTAL);
        tabsRightControls.setGravity(Gravity.CENTER_VERTICAL);
        // Solid gold pill (sheet style) — the striped hazard lines are gone.
        View hazardPill = new View(activity);
        hazardPill.setBackground(HorizonsKit.smoothControl(
            Workspace.SHEET_GOLD, Workspace.SHEET_GOLD_DARK, Workspace.SHEET_BORDER, 3));
        LinearLayout.LayoutParams hazardLp = new LinearLayout.LayoutParams(dp(32), dp(10));
        hazardLp.rightMargin = dp(6);
        tabsRightControls.addView(hazardPill, hazardLp);
        quickAddButton = new TextView(activity);
        quickAddButton.setText("+");
        quickAddButton.setTextColor(Workspace.SHEET_GOLD);
        quickAddButton.setTextSize(18);
        quickAddButton.setTypeface(Typeface.DEFAULT_BOLD);
        quickAddButton.setGravity(Gravity.CENTER);
        quickAddButton.setBackground(HorizonsKit.smoothControl(
            Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
            Workspace.SHEET_BORDER, 5));
        quickAddButton.setContentDescription(activity.getString(R.string.cl_add_file_here));
        quickAddButton.setOnClickListener(v -> {
            if (quickAddAction != null) quickAddAction.run();
        });
        HorizonsKit.hudPress(quickAddButton);
        tabsRightControls.addView(quickAddButton, new LinearLayout.LayoutParams(dp(24), dp(24)));
        tabsBar.addView(tabsRightControls, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        tabsScroller.setVisibility(View.GONE);
        LinearLayout.LayoutParams tabsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        tabsLp.setMargins(0, dp(6), 0, 0);
        view.addView(tabsBar, tabsLp);

        // Breadcrumb: projeto > arquivo | MARK-IV (reference HTML strip).
        breadcrumbStrip = new LinearLayout(activity);
        breadcrumbStrip.setOrientation(LinearLayout.HORIZONTAL);
        breadcrumbStrip.setGravity(Gravity.CENTER_VERTICAL);
        breadcrumbFile = new TextView(activity);
        breadcrumbFile.setTextColor(Workspace.COLOR_TEXT);
        breadcrumbFile.setTextSize(11);
        breadcrumbFile.setTypeface(Typeface.MONOSPACE);
        breadcrumbFile.setSingleLine(true);
        breadcrumbFile.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        breadcrumbStrip.addView(breadcrumbFile, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        // LN/COL cursor telemetry (reference .hud-corner-info), bottom-right
        // of the breadcrumb strip, updating with the caret.
        cursorInfo = new TextView(activity);
        cursorInfo.setText("LN 1, COL 1");
        cursorInfo.setTextColor(Workspace.COLOR_MUTED);
        cursorInfo.setTextSize(9);
        cursorInfo.setTypeface(Typeface.MONOSPACE);
        LinearLayout.LayoutParams cursorLp = new LinearLayout.LayoutParams(-2, -2);
        cursorLp.rightMargin = dp(10);
        breadcrumbStrip.addView(cursorInfo, cursorLp);
        TextView stripMark = new TextView(activity);
        // PATCH 2: engine truth is LÖVE 12.0-dev (was mislabeled 11.5).
        stripMark.setText("MARK-IV // L\u00D6VE 12.0");
        stripMark.setTextColor(Workspace.COLOR_FOLDER);
        stripMark.setTextSize(9);
        stripMark.setLetterSpacing(0.18f);
        stripMark.setTypeface(Typeface.MONOSPACE);
        breadcrumbStrip.addView(stripMark, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams breadcrumbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        breadcrumbLp.setMargins(dp(2), dp(4), dp(2), dp(4));
        view.addView(breadcrumbStrip, breadcrumbLp);

        // PATCH 1: in-file FIND bar — hidden until the header SEARCH button
        // opens it. Query + match count + prev/next + close.
        findBar = buildFindBar();
        findBar.setVisibility(View.GONE);
        view.addView(findBar, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        headerDivider = new View(activity);
        View divider = headerDivider;
        divider.setBackgroundColor(Workspace.COLOR_BORDER);
        LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        view.addView(divider, dividerLp);

        // Sora gerencia a edicao, os numeros de linha, a selecao e a rolagem.
        soraInput = new io.github.rosemoe.sora.widget.CodeEditor(activity);
        // Keep blinking, but move the caret immediately with each edit.
        soraInput.setCursorAnimationEnabled(false);
        soraInput.setTypefaceText(Typeface.MONOSPACE);
        soraInput.setTextSize(13f);
        // Desativa apenas o zoom com dois dedos; rolagens seguem nativas.
        soraInput.setScalable(false);
        soraInput.setTabWidth(4);
        // Mantem o recuo em quatro espacos e permite apagar um nivel
        // por Backspace no inicio da linha. Sem TextWatcher legado.
        soraInput.getProps().autoIndent = true;
        soraInput.getProps().symbolPairAutoCompletion = true;
        soraInput.getProps().deleteMultiSpaces = 4;
        soraInput.getProps().deleteEmptyLineFast = false;
        soraInput.setWordwrap(false);
        soraInput.setLineNumberEnabled(true);
        // O Sora desenha um divisor vertical padrao ao lado da numeracao.
        // Remove somente essa linha, mantendo os numeros e sua coluna.
        soraInput.setDividerWidth(0f);
        soraInput.setInputType(InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        applySoraAppearance();
        // Restaura o design compacto do autocomplete do CodeLove sobre
        // o mecanismo de sugestoes do Sora, sem acionar o EditText legado.
        soraInput.replaceComponent(
            io.github.rosemoe.sora.widget.component.EditorAutoCompletion.class,
            new CodeLoveCompletionWindow(soraInput));
        soraParameterHints = new CodeLoveParameterHints(activity, soraInput);
        soraOutdent = new CodeLoveLuaOutdent(soraInput);
        soraPairedDeletion = new CodeLovePairedDeletion(soraInput);
        soraClosingOvertype = new CodeLoveClosingOvertype(soraInput);
        soraInput.subscribeAlways(io.github.rosemoe.sora.event.ContentChangeEvent.class,
            event -> {
                if (loading || file == null || event.getAction()
                    == io.github.rosemoe.sora.event.ContentChangeEvent.ACTION_SET_NEW_TEXT) {
                    return;
                }
                boolean firstDirty = !dirty;
                dirty = true;
                saveFailureNotified = false;
                if (firstDirty) renderTabStrip();
                listener.onEdited();
            });
        // LN/COL telemetry follows the caret (reference .hud-corner-info).
        soraInput.subscribeAlways(io.github.rosemoe.sora.event.SelectionChangeEvent.class,
            event -> updateCursorInfo());
        view.addView(soraInput, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Tela inicial do modo vertical, sem criar nenhum arquivo ficticio.
        emptyState = new LinearLayout(activity);
        emptyState.setOrientation(LinearLayout.VERTICAL);
        emptyState.setGravity(Gravity.CENTER);
        emptyState.setPadding(dp(24), dp(24), dp(24), dp(24));
        emptyTitle = new TextView(activity);
        emptyTitle.setText(activity.getString(R.string.cl_empty_open));
        emptyTitle.setTextColor(Workspace.COLOR_TEXT);
        emptyTitle.setTextSize(18);
        emptyTitle.setTypeface(Typeface.DEFAULT_BOLD);
        emptyTitle.setGravity(Gravity.CENTER);
        emptyState.addView(emptyTitle, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        emptyHint = new TextView(activity);
        emptyHint.setText(activity.getString(R.string.cl_empty_hint));
        emptyHint.setTextColor(Workspace.COLOR_MUTED);
        emptyHint.setTextSize(13);
        emptyHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams emptyHintLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        emptyHintLp.topMargin = dp(10);
        emptyState.addView(emptyHint, emptyHintLp);
        emptyState.setVisibility(View.GONE);
        view.addView(emptyState, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        applyHudChrome();
    }

    /** Refresh localized editor chrome without replacing the document. */
    void applyLanguage() {
        filesMenuButton.setContentDescription(activity.getString(R.string.cl_open_files));
        emptyTitle.setText(activity.getString(R.string.cl_empty_open));
        emptyHint.setText(activity.getString(verticalTabsLayout
            ? R.string.cl_empty_hint : R.string.cl_empty_hint_horizontal));
        renderTabStrip();
    }

    void applyAppearance() {
        // Full refresh: every sheet color is re-set from the constants here,
        // so flipping the theme can never leave a stale color behind.
        view.setBackground(HorizonsKit.smoothPanel(
            Workspace.SHEET_PANEL_TOP, Workspace.SHEET_PANEL_BOTTOM,
            Workspace.SHEET_BORDER));
        header.setBackground(HorizonsKit.smoothControl(
            Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
            Workspace.SHEET_BORDER, 6));
        filesMenuButton.setTextColor(Workspace.COLOR_TEXT);
        filesMenuButton.setBackground(HorizonsKit.smoothControl(
            Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
            Workspace.SHEET_BORDER, 5));
        if (headerTelemetry != null) {
            headerTelemetry.setTextColor(Workspace.COLOR_FOLDER);
        }
        title.setTextColor(Workspace.COLOR_TEXT);
        breadcrumbFile.setTextColor(Workspace.COLOR_TEXT);
        if (cursorInfo != null) cursorInfo.setTextColor(Workspace.COLOR_MUTED);
        if (quickAddButton != null) {
            quickAddButton.setTextColor(Workspace.SHEET_GOLD);
            quickAddButton.setBackground(HorizonsKit.smoothControl(
                Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
                Workspace.SHEET_BORDER, 5));
        }
        tabsScroller.setBackgroundColor(Workspace.SHEET_CONTROL_BOTTOM);
        headerDivider.setBackgroundColor(Workspace.SHEET_BORDER);
        consoleBadge.setTextColor(Workspace.COLOR_FOLDER);
        consolePanel.setBackgroundColor(Workspace.SHEET_PANEL_BOTTOM);
        consoleLogs.setBackgroundColor(Workspace.SHEET_BORDER);
        emptyTitle.setTextColor(Workspace.COLOR_TEXT);
        emptyHint.setTextColor(Workspace.COLOR_MUTED);
        applySoraAppearance();
        renderTabStrip();
    }

    View getView() {
        return view;
    }

    /** Anexa um controle ao extremo direito do cabecalho, mesmo sem arquivo. */
    void addHeaderControl(View control, int widthDp, int gapDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            dp(widthDp), dp(40));
        if (gapDp > 0) params.leftMargin = dp(gapDp);
        header.addView(control, params);
    }

    boolean isOpen() {
        return file != null;
    }

    File getFile() {
        return file;
    }

    /** Preserva o texto JA VISIVEL em cada aba, sem reler arquivos na troca de tema. */
    ThemeTabs captureThemeTabs() {
        snapshotActiveTab();
        ArrayList<ThemeTab> tabs = new ArrayList<>();
        for (TabState tab : openTabs.values()) {
            tabs.add(new ThemeTab(tab));
        }
        return new ThemeTabs(tabs, file);
    }

    /** Restaura as abas limpas na interface nova, mantendo foco e rolagem. */
    void restoreThemeTabs(ThemeTabs state, Storage newStorage) {
        if (state == null) return;
        openTabs.clear();
        for (ThemeTab saved : state.tabs) {
            TabState tab = new TabState(saved.file, newStorage, saved.text);
            tab.original = saved.original;
            tab.selection = saved.selection;
            tab.scrollY = saved.scrollY;
            openTabs.put(saved.file.getAbsolutePath(), tab);
        }
        TabState active = state.activeFile == null ? null
            : openTabs.get(state.activeFile.getAbsolutePath());
        if (active == null && !openTabs.isEmpty()) {
            for (TabState tab : openTabs.values()) active = tab;
        }
        if (active != null) showTab(active);
        else renderTabStrip();
    }

    void setStorage(Storage storage) {
        this.storage = storage;
    }

    /** Abas nos dois formatos da EditorActivity; menu de arquivos so no vertical. */
    void setTabsOrientation(boolean vertical) {
        if (tabsLayoutInitialized && verticalTabsLayout == vertical) return;
        tabsLayoutInitialized = true;
        verticalTabsLayout = vertical;
        filesMenuButton.setVisibility(vertical ? View.VISIBLE : View.GONE);
        headerSpacer.setVisibility(vertical ? View.VISIBLE : View.GONE);

        // Conserva o cabecalho horizontal: sem menu e com o titulo flexivel.
        if (vertical) {
            title.setMaxWidth(dp(210));
            title.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            title.setMaxWidth(Integer.MAX_VALUE);
            title.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        updateEmptyState();
        renderTabStrip();
    }

    /** Somente a apresentacao muda; o editor real continua fechado sem arquivo. */
    private void updateEmptyState() {
        boolean noFile = file == null;
        emptyHint.setText(activity.getString(verticalTabsLayout
            ? R.string.cl_empty_hint : R.string.cl_empty_hint_horizontal));
        emptyState.setVisibility(noFile ? View.VISIBLE : View.GONE);
        soraInput.setVisibility(noFile ? View.GONE : View.VISIBLE);
        // Header/tab bar/breadcrumb/console persist without a file, like the
        // reference HTML shell — only the editor surface itself is swapped.
        breadcrumbFile.setText(noFile ? "\u2014" : file.getName());
        if (noFile) title.setText("CodeLove");
    }

    private void snapshotActiveTab() {
        if (file == null) return;
        TabState tab = openTabs.get(file.getAbsolutePath());
        if (tab == null) return;
        tab.text = soraInput.getText().toString();
        tab.original = originalText;
        tab.dirty = dirty;
        tab.selection = Math.max(0, soraInput.getCursor().getLeft());
        tab.scrollY = soraInput.getOffsetY();
    }

    private void showTab(TabState tab) {
        soraParameterHints.setEnabled(false);
        soraOutdent.setEnabled(false);
        soraPairedDeletion.setEnabled(false);
        soraClosingOvertype.setEnabled(false);
        file = tab.file;
        storage = tab.storage;
        originalText = tab.original;
        highlightLua = file.getName().toLowerCase(Locale.ROOT).endsWith(".lua");
        // O novo analisador Sora substitui a recoloracao de spans do EditText.
        // Arquivos de outras extensoes usam linguagem vazia.
        soraInput.setEditorLanguage(highlightLua ? new CodeLoveLuaLanguage() : null);
        loading = true;
        try {
            soraInput.setText(tab.text);
            int position = Math.min(Math.max(0, tab.selection), soraInput.getText().length());
            io.github.rosemoe.sora.text.CharPosition cursor =
                soraInput.getText().getIndexer().getCharPosition(position);
            soraInput.setSelection(cursor.line, cursor.column, false);
        } finally {
            loading = false;
        }
        dirty = tab.dirty;
        saveFailureNotified = false;
        title.setText(file.getName());
        updateEmptyState();
        soraParameterHints.setEnabled(highlightLua);
        soraOutdent.setEnabled(highlightLua);
        soraPairedDeletion.setEnabled(highlightLua);
        soraClosingOvertype.setEnabled(highlightLua);
        // Preserva a rolagem de cada aba independentemente da posicao do cursor.
        // Adia o reposicionamento ate o Sora concluir o novo layout, inclusive
        // quando o tema reconstroi toda a interface do editor.
        final var displayedContent = soraInput.getText();
        final int savedY = Math.max(0, tab.scrollY);
        renderTabStrip();
        listener.onActiveTabChanged();
        soraInput.post(() -> {
            // Evita uma restauracao antiga se o usuario ja mudou de aba.
            if (file == null || !file.equals(tab.file)
                || soraInput.getText() != displayedContent) return;
            int y = Math.min(savedY, soraInput.getScrollMaxY());
            var scroller = soraInput.getScroller();
            scroller.forceFinished(true);
            scroller.startScroll(0, y, 0, 0, 0);
            scroller.abortAnimation();
            soraInput.invalidate();
        });
    }

    private void renderTabStrip() {
        // A faixa de abas existe no vertical e no horizontal; sem arquivos o
        // lado esquerdo colapsa e so os controles a direita (hazard + "+")
        // continuam visiveis, como no HTML de referencia.
        tabsScroller.setVisibility(!openTabs.isEmpty()
            ? View.VISIBLE : View.GONE);
        tabsRightControls.setVisibility(View.VISIBLE);
        tabsRow.removeAllViews();
        for (TabState tab : openTabs.values()) {
            String key = tab.file.getAbsolutePath();
            boolean active = file != null && file.getAbsolutePath().equals(key);
            boolean unsaved = active ? dirty : tab.dirty;
            LinearLayout cell = new LinearLayout(activity);
            cell.setGravity(Gravity.CENTER_VERTICAL);
            cell.setOrientation(LinearLayout.HORIZONTAL);
            cell.setPadding(dp(9), 0, dp(7), 0);
            // Sheet-style tabs: active tab is a raised gold-rimmed plate,
            // inactive tabs are quiet dark plates. No circuit lines.
            cell.setBackground(active
                ? HorizonsKit.smoothControl(
                    Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
                    Workspace.SHEET_GOLD, 7)
                : HorizonsKit.smoothControl(
                    Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
                    Workspace.SHEET_BORDER, 7));

            // Icone da linguagem antes do nome, independente da pasta aberta.
            LanguageTabIcon icon = new LanguageTabIcon(activity, tab.file.getName());
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(
                dp(18), dp(18));
            iconLp.rightMargin = dp(7);
            cell.addView(icon, iconLp);
            cell.setOnClickListener(v -> open(tab.file));

            TextView name = new TextView(activity);
            // Keep the filename and its ellipsis independent of the dirty indicator.
            name.setText(tab.file.getName());
            name.setContentDescription(tab.file.getName() + (unsaved
                ? ". " + activity.getString(R.string.cl_unsaved_mark) : ""));
            name.setTextSize(12);
            name.setTextColor(active ? Workspace.COLOR_TEXT : Workspace.COLOR_MUTED);
            name.setSingleLine(true);
            name.setMaxWidth(dp(130));
            name.setEllipsize(TextUtils.TruncateAt.END);
            cell.addView(name);
            name.setOnClickListener(v -> open(tab.file));
            // Reserve the same space for clean and dirty tabs.
            TextView dirtyMark = new TextView(activity);
            dirtyMark.setText("\u2022");
            dirtyMark.setTextSize(17.4f);
            dirtyMark.setGravity(Gravity.CENTER);
            dirtyMark.setTextColor(Workspace.isLightTheme() ? 0xFF303849 : 0xFFF1F3F8);
            dirtyMark.setVisibility(unsaved ? View.VISIBLE : View.INVISIBLE);
            dirtyMark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cell.addView(dirtyMark, new LinearLayout.LayoutParams(dp(12), dp(40)));
            TextView close = new TextView(activity);
            close.setText("\u00D7");
            close.setTextSize(21);
            close.setGravity(Gravity.CENTER);
            close.setTextColor(Workspace.COLOR_MUTED);
            close.setContentDescription(activity.getString(R.string.cl_close_file, tab.file.getName()));
            cell.addView(close, new LinearLayout.LayoutParams(dp(30), dp(40)));
            close.setOnClickListener(v -> closeTab(key));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
            lp.setMargins(0, 0, dp(6), 0);
            tabsRow.addView(cell, lp);
        }
    }

    /** Selecionar uma aba preserva texto nao salvo nas demais. */
    boolean open(File target) {
        if (target == null) return false;
        String key = target.getAbsolutePath();
        if (file != null && file.getAbsolutePath().equals(key)) return true;
        TabState next = openTabs.get(key);
        if (next == null) {
            String text;
            try {
                text = storage != null ? storage.readText(target, MAX_BYTES) : readText(target);
            } catch (IOException error) {
                Log.w(TAG, "Falha ao ler " + target, error);
                return false;
            }
            if (text == null) return false;
            next = new TabState(target, storage, text);
        }
        snapshotActiveTab();
        openTabs.put(key, next);
        showTab(next);
        return true;
    }

    private void emptyEditor() {
        soraParameterHints.setEnabled(false);
        soraOutdent.setEnabled(false);
        soraPairedDeletion.setEnabled(false);
        soraClosingOvertype.setEnabled(false);
        file = null;
        originalText = null;
        dirty = false;
        loading = true;
        try { soraInput.setText(""); }
        finally { loading = false; }
        title.setText("");
        updateEmptyState();
        renderTabStrip();
        listener.onClosed();
    }

    void reconcileExternalTabs() {
        snapshotActiveTab();
        String active = file == null ? null : file.getAbsolutePath();
        boolean changed = false;
        boolean conflict = false;
        for (String key : new ArrayList<>(openTabs.keySet())) {
            TabState tab = openTabs.get(key);
            if (!(tab.storage instanceof DirectSafStorage)) continue;
            DirectSafStorage saf = (DirectSafStorage) tab.storage;
            try {
                File resolved = saf.resolveOpenDocument(tab.file);
                if (resolved == null || !saf.isFile(resolved)) {
                    if (tab.dirty) conflict = true;
                    else { openTabs.remove(key); changed = true; }
                    continue;
                }
                String current = saf.readText(resolved, MAX_BYTES);
                if (current == null) continue;
                if (tab.dirty) {
                    if (!resolved.equals(tab.file) || !current.equals(tab.original)) conflict = true;
                    continue;
                }
                if (!resolved.equals(tab.file)) {
                    TabState renamed = new TabState(resolved, tab.storage, current);
                    renamed.selection = tab.selection;
                    renamed.scrollY = tab.scrollY;
                    openTabs.remove(key);
                    String newKey = resolved.getAbsolutePath();
                    if (!openTabs.containsKey(newKey)) openTabs.put(newKey, renamed);
                    if (key.equals(active)) active = newKey;
                    changed = true;
                } else if (!current.equals(tab.original)) {
                    tab.text = current;
                    tab.original = current;
                    changed = true;
                }
            } catch (IOException | RuntimeException error) {
                Log.w(TAG, "Unable to reconcile open document", error);
            }
        }
        if (changed) {
            TabState selected = active == null ? null : openTabs.get(active);
            if (selected == null && !openTabs.isEmpty()) {
                for (TabState tab : openTabs.values()) selected = tab;
            }
            if (selected == null) emptyEditor();
            else showTab(selected);
        }
        if (conflict) {
            ui.message(activity.getString(R.string.cl_file_changed_title),
                activity.getString(R.string.cl_file_changed_message), null,
                activity.getString(android.R.string.ok), () -> {});
        }
    }

    private boolean closeTab(String key) {
        snapshotActiveTab();
        TabState target = openTabs.get(key);
        if (target == null) return true;
        if (target.dirty) {
            notifyUnsavedChanges();
            return false;
        }
        boolean activeRemoved = file != null && file.getAbsolutePath().equals(key);
        openTabs.remove(key);
        if (activeRemoved) {
            if (openTabs.isEmpty()) emptyEditor();
            else {
                TabState last = null;
                for (TabState tab : openTabs.values()) last = tab;
                showTab(last);
            }
        } else renderTabStrip();
        return true;
    }

    boolean hasUnsavedTabs() {
        if (dirty) return true;
        for (TabState tab : openTabs.values()) {
            if (tab.dirty) return true;
        }
        return false;
    }

    boolean closeAllTabs() {
        snapshotActiveTab();
        if (hasUnsavedTabs()) {
            notifyUnsavedChanges();
            return false;
        }
        openTabs.clear();
        emptyEditor();
        return true;
    }

    /** Mantem exclusao, movimento e renomeacao seguros para todas as abas. */
    boolean closeTabsInside(File target) {
        if (target == null) return true;
        snapshotActiveTab();
        ArrayList<String> affected = new ArrayList<>();
        String prefix = target.getAbsolutePath();
        for (Map.Entry<String, TabState> entry : openTabs.entrySet()) {
            String path = entry.getKey();
            if (path.equals(prefix) || path.startsWith(prefix + File.separator)) {
                if (entry.getValue().dirty) {
                    notifyUnsavedChanges();
                    return false;
                }
                affected.add(path);
            }
        }
        if (affected.isEmpty()) return true;
        boolean activeRemoved = file != null && affected.contains(file.getAbsolutePath());
        for (String path : affected) openTabs.remove(path);
        if (activeRemoved) {
            if (openTabs.isEmpty()) emptyEditor();
            else {
                TabState last = null;
                for (TabState tab : openTabs.values()) last = tab;
                showTab(last);
            }
        } else renderTabStrip();
        return true;
    }

    boolean hasTabInside(File target) {
        if (target == null) return false;
        String prefix = target.getAbsolutePath();
        for (String path : openTabs.keySet()) {
            if (path.equals(prefix) || path.startsWith(prefix + File.separator)) return true;
        }
        return false;
    }

    boolean hasUnsavedChanges() {
        return dirty;
    }

    /** Grava agora, mas nunca sobrescreve silenciosamente uma alteracao externa. */
    boolean saveNow() {
        if (file == null || !dirty) {
            return true;
        }

        final String text = soraInput.getText().toString();
        final String current;
        try {
            current = storage != null ? storage.readText(file, MAX_BYTES) : readText(file);
        } catch (IOException e) {
            Log.w(TAG, "Nao foi possivel verificar o arquivo antes de salvar: " + file, e);
            notifySaveFailure();
            return false;
        }

        if (current == null) {
            notifySaveFailure();
            return false;
        }

        if (originalText == null || !originalText.equals(current)) {
            final File confirmedFile = file;
            final Storage confirmedStorage = storage;
            ui.message(activity.getString(R.string.cl_file_changed_title),
                activity.getString(R.string.cl_file_changed_message),
                activity.getString(R.string.cl_cancel),
                activity.getString(R.string.cl_overwrite), () -> {
                    if (!confirmedFile.equals(file) || storage != confirmedStorage
                        || !text.equals(soraInput.getText().toString())) return;
                    try {
                        String latest = storage != null
                            ? storage.readText(file, MAX_BYTES) : readText(file);
                        if (latest == null) {
                            notifySaveFailure();
                        } else if (!current.equals(latest)) {
                            saveNow();
                        } else {
                            writeTextNow(text);
                        }
                    } catch (IOException e) {
                        Log.w(TAG, "Falha ao verificar confirmacao de sobrescrita", e);
                        notifySaveFailure();
                    }
                });
            return false;
        }

        return writeTextNow(text);
    }

    private boolean writeTextNow(String text) {
        if (file == null) return false;

        if (storage != null) {
            if (!storage.writeText(file, text)) {
                notifySaveFailure();
                return false;
            }
        } else {
            File parent = file.getParentFile();
            File temp = new File(parent, file.getName() + ".tmp");
            byte[] data = text.getBytes(StandardCharsets.UTF_8);

            try {
                if (parent == null || !parent.isDirectory()) {
                    throw new IOException("A pasta do arquivo nao esta disponivel.");
                }

                try (FileOutputStream out = new FileOutputStream(temp)) {
                    out.write(data);
                    out.flush();
                    out.getFD().sync();
                }

                if (!temp.renameTo(file)) {
                    throw new IOException("Nao foi possivel substituir o arquivo original.");
                }
            } catch (IOException e) {
                Log.w(TAG, "Falha ao salvar " + file, e);
                temp.delete();
                notifySaveFailure();
                return false;
            }
        }

        originalText = text;
        dirty = false;
        saveFailureNotified = false;
        TabState tab = openTabs.get(file.getAbsolutePath());
        if (tab != null) {
            tab.text = text;
            tab.original = text;
            tab.dirty = false;
        }
        renderTabStrip();
        listener.onSaved(file);
        return true;
    }

    /**
     * Saves every dirty tab without asking (run/preview path). Background
     * tabs are written straight to storage; the active tab goes through
     * saveNow() so its external-change protection still applies.
     * Returns false when any write fails.
     */
    boolean saveAllSilently() {
        snapshotActiveTab();
        boolean ok = true;
        for (Map.Entry<String, TabState> entry : openTabs.entrySet()) {
            TabState tab = entry.getValue();
            if (!tab.dirty) continue;
            if (file != null && entry.getKey().equals(file.getAbsolutePath())) {
                continue; // active tab handled by saveNow() below
            }
            boolean written;
            if (storage != null) {
                written = storage.writeText(tab.file, tab.text);
            } else {
                written = writeTextDirect(tab.file, tab.text);
            }
            if (written) {
                tab.dirty = false;
                tab.original = tab.text;
            } else {
                ok = false;
            }
        }
        if (file != null && dirty) {
            return saveNow() && ok;
        }
        if (ok) renderTabStrip();
        return ok;
    }

    /** File write without a Storage backend (same temp+rename as writeTextNow). */
    private boolean writeTextDirect(File target, String text) {
        File parent = target.getParentFile();
        if (parent == null || !parent.isDirectory()) return false;
        File temp = new File(parent, target.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
            out.getFD().sync();
        } catch (IOException e) {
            Log.w(TAG, "Falha ao salvar " + target, e);
            temp.delete();
            return false;
        }
        if (!temp.renameTo(target)) {
            temp.delete();
            return false;
        }
        return true;
    }

    private void notifyUnsavedChanges() {
        CodeLoveNotice.show(activity, activity.getString(R.string.cl_save_before_switch));
    }

    private void notifySaveFailure() {
        if (saveFailureNotified) {
            return;
        }
        saveFailureNotified = true;
        CodeLoveNotice.error(activity, activity.getString(R.string.cl_save_failure));
    }

    /** Le um arquivo de texto. Devolve nulo se for grande demais ou binario. */
    private static String readText(File target) {
        if (!target.isFile() || target.length() > MAX_BYTES) {
            return null;
        }
        try (FileInputStream in = new FileInputStream(target)) {
            byte[] data = new byte[(int) target.length()];
            int total = 0;
            while (total < data.length) {
                int read = in.read(data, total, data.length - total);
                if (read < 0) {
                    break;
                }
                total += read;
            }
            for (int i = 0; i < total; i++) {
                if (data[i] == 0) {
                    return null; // tem byte nulo: e binario
                }
            }
            return new String(data, 0, total, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    /** Indicadores arredondados, sem alterar o gesto de arrastar do Sora. */
    /** Updates the existing Sora instance without replacing its document or listeners. */
    void applySoraAppearance() {
        io.github.rosemoe.sora.widget.schemes.EditorColorScheme soraColors =
            new io.github.rosemoe.sora.widget.schemes.EditorColorScheme();
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.WHOLE_BACKGROUND,
            Workspace.COLOR_PANEL);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.LINE_NUMBER_BACKGROUND,
            Workspace.COLOR_PANEL);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.TEXT_NORMAL,
            Workspace.COLOR_TEXT);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.LINE_NUMBER,
            Workspace.COLOR_MUTED);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.LINE_NUMBER_CURRENT,
            Workspace.COLOR_FOLDER);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.SELECTION_INSERT,
            Workspace.COLOR_FOLDER);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.SELECTED_TEXT_BACKGROUND,
            Workspace.accent().selection(Workspace.isLightTheme()));
        // Janela de autocomplete: reutiliza a paleta real do CodeLove,
        // inclusive quando a aparencia estiver no tema claro/automatico.
        // O layout padrao do Sora ja suporta bordas arredondadas (8dp).
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.COMPLETION_WND_BACKGROUND,
            Workspace.COLOR_FIELD);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.COMPLETION_WND_CORNER,
            Workspace.COLOR_BORDER);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.COMPLETION_WND_TEXT_PRIMARY,
            Workspace.COLOR_TEXT);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.COMPLETION_WND_TEXT_SECONDARY,
            Workspace.COLOR_MUTED);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.COMPLETION_WND_TEXT_MATCHED,
            Workspace.COLOR_FOLDER);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.COMPLETION_WND_ITEM_CURRENT,
            Workspace.accent().completionBackground(Workspace.isLightTheme()));
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.SELECTION_HANDLE,
            Workspace.COLOR_FOLDER);
        soraColors.setColor(CodeLoveLuaLanguage.KEYWORD_COLOR_ID, COLOR_KEYWORD);
        soraColors.setColor(CodeLoveLuaLanguage.NUMBER_COLOR_ID, COLOR_NUMBER);
        soraColors.setColor(CodeLoveLuaLanguage.STRING_COLOR_ID, COLOR_STRING);
        soraColors.setColor(CodeLoveLuaLanguage.COMMENT_COLOR_ID, COLOR_COMMENT);
        // Paleta neutra para controles utilitarios; a cor primaria fica nos destaques.
        // Cores compartilhadas entre o tema Sora e os indicadores arredondados.
        final int scrollNormalColor = Workspace.isLightTheme() ? 0xFF777777 : 0xFFAAAAAA;
        final int scrollPressedColor = Workspace.isLightTheme() ? 0xFF555555 : 0xFFCCCCCC;
        final int actionIconColor = Workspace.isLightTheme() ? 0xFF596173 : 0xFFC9CEDA;
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.SCROLL_BAR_THUMB,
            scrollNormalColor);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.SCROLL_BAR_THUMB_PRESSED,
            scrollPressedColor);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.SCROLL_BAR_TRACK,
            0x00000000);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.TEXT_ACTION_WINDOW_BACKGROUND,
            Workspace.COLOR_FIELD);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.TEXT_ACTION_WINDOW_ICON_COLOR,
            actionIconColor);
        soraInput.setColorScheme(soraColors);
        // Mantem o scroll arrastavel do Sora, com indicador neutro arredondado.
        StateListDrawable scrollbarThumb = new StateListDrawable();
        scrollbarThumb.addState(new int[]{android.R.attr.state_pressed},
            thinScrollThumb(scrollPressedColor, true));
        scrollbarThumb.addState(new int[]{},
            thinScrollThumb(scrollNormalColor, true));
        soraInput.setVerticalScrollbarThumbDrawable(scrollbarThumb);
        StateListDrawable horizontalThumb = new StateListDrawable();
        horizontalThumb.addState(new int[]{android.R.attr.state_pressed},
            thinScrollThumb(scrollPressedColor, false));
        horizontalThumb.addState(new int[]{},
            thinScrollThumb(scrollNormalColor, false));
        soraInput.setHorizontalScrollbarThumbDrawable(horizontalThumb);
        // Reutiliza o painel de selecao do Sora: mesmos comandos e gestos,
        // somente a superficie e os botoes sao tematizados.
        io.github.rosemoe.sora.widget.component.EditorTextActionWindow selectionWindow =
            soraInput.getComponent(
                io.github.rosemoe.sora.widget.component.EditorTextActionWindow.class);
        GradientDrawable selectionBackground = box(Workspace.COLOR_FIELD, 14, true);
        selectionWindow.getView().setBackground(selectionBackground);
        selectionWindow.getView().setElevation(dp(7));
        styleSelectionActions(selectionWindow.getView());
    }

    private Drawable thinScrollThumb(int color, boolean vertical) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(2));
        // Sora retains its full 10dp touch rectangle; only the visible thumb
        // is inset to 3dp, near the outer edge like the file tree scrollbar.
        int inset = dp(6);
        int edge = dp(1);
        return vertical ? new InsetDrawable(drawable, inset, 0, edge, 0)
            : new InsetDrawable(drawable, 0, inset, 0, edge);
    }

    /** Tematiza os botoes existentes; nao recria suas acoes de edicao. */
    private void styleSelectionActions(View root) {
        if (!(root instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) root;
        for (int i = 0; i < group.getChildCount(); i++) {
            View item = group.getChildAt(i);
            if (item instanceof ImageButton) {
                GradientDrawable pressed = box(
                    Workspace.accent().pressedBackground(Workspace.isLightTheme()), 10, false);
                RippleDrawable ripple = new RippleDrawable(
                    ColorStateList.valueOf(Workspace.accent().ripple(Workspace.isLightTheme())),
                    box(Workspace.COLOR_FIELD, 10, false), pressed);
                item.setBackground(ripple);
            } else if (item instanceof ViewGroup) {
                styleSelectionActions(item);
            }
        }
    }

    private int dp(int value) {
        float density = activity.getResources().getDisplayMetrics().density;
        return Math.round(value * density);
    }

    private GradientDrawable box(int color, int radiusDp, boolean border) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        if (border) {
            drawable.setStroke(Math.max(1, dp(1)), Workspace.COLOR_BORDER);
        }
        return drawable;
    }

    // ------------------------------------------------------------------
    // Mark-IV HUD: terminal console panel + extra keys row
    // ------------------------------------------------------------------

    private Runnable runAction;
    /** Opens the new-file dialog (drawer "+" and tab-bar quick-add "+"). */
    private Runnable quickAddAction;

    /** Registers the new-file action used by the tab-bar quick-add button. */
    void setQuickAddAction(Runnable action) {
        quickAddAction = action;
    }

    /** Registers the Run action used by the HUD extra-keys row. */
    void setRunAction(Runnable action) {
        runAction = action;
    }

    /** Moves the caret left/right without reaching across the screen. */
    void moveCaret(int delta) {
        try {
            int pos = soraInput.getCursor().getLeft();
            int target = Math.max(0, Math.min(soraInput.getText().length(), pos + delta));
            if (target == pos) return;
            io.github.rosemoe.sora.text.CharPosition cp =
                soraInput.getText().getIndexer().getCharPosition(target);
            soraInput.setSelection(cp.line, cp.column, false);
        } catch (Exception ignored) {
        }
    }

    /** Types a snippet at the caret (brackets, operators, indent). */
    void typeText(String s) {
        try {
            int pos = soraInput.getCursor().getLeft();
            io.github.rosemoe.sora.text.CharPosition at =
                soraInput.getText().getIndexer().getCharPosition(pos);
            soraInput.getText().insert(at.line, at.column, s);
            io.github.rosemoe.sora.text.CharPosition cp =
                soraInput.getText().getIndexer().getCharPosition(pos + s.length());
            soraInput.setSelection(cp.line, cp.column, false);
        } catch (Exception ignored) {
        }
    }

    /** Termux-style extra keys: caret arrows first, then code punctuation. */
    private View buildExtraKeys() {
        android.widget.HorizontalScrollView scroller =
            new android.widget.HorizontalScrollView(activity);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setHorizontalFadingEdgeEnabled(false);
        scroller.setBackgroundColor(Workspace.SHEET_CONTROL_BOTTOM);

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), dp(4), dp(6), dp(4));

        // Caret arrows — the user's main ask (move the typer, Termux style).
        key(row, "\u25C0", Workspace.COLOR_FOLDER, () -> moveCaret(-1));
        key(row, "\u25B6", Workspace.COLOR_FOLDER, () -> moveCaret(1));
        // Code punctuation, straight from the Mark-IV reference bar.
        String[] keys = {"{", "}", "(", ")", "[", "]", "=", ":", ".", ",", "\""};
        for (String s : keys) key(row, s, Workspace.COLOR_TEXT, () -> typeText(s));
        key(row, "tab", Workspace.COLOR_TEXT, () -> typeText("    "));
        key(row, "run", Workspace.COLOR_FOLDER, () -> {
            if (runAction != null) {
                HorizonsKit.chargePulse(row);
                runAction.run();
            }
        });

        scroller.addView(row, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return scroller;
    }

    private void key(LinearLayout row, String label, int color, Runnable action) {
        TextView k = new TextView(activity);
        k.setText(label);
        k.setTextSize(label.length() > 1 ? 11 : 14);
        k.setGravity(Gravity.CENTER);
        k.setTypeface(Typeface.MONOSPACE);
        k.setTextColor(color);
        k.setPadding(dp(12), 0, dp(12), 0);
        // Sheet-style raised keys; the run key carries the gold gradient.
        boolean isRun = "run".equals(label);
        k.setBackground(isRun
            ? HorizonsKit.smoothControl(Workspace.SHEET_GOLD,
                Workspace.SHEET_GOLD_DARK, Workspace.SHEET_GOLD, 4)
            : HorizonsKit.smoothControl(
                Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
                Workspace.SHEET_BORDER, 4));
        if (isRun) k.setTextColor(Workspace.isLightTheme() ? 0xFFFFFFFF : 0xFF1A1A18);
        k.setClickable(true);
        k.setOnClickListener(v -> action.run());
        HorizonsKit.hudPress(k);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(30));
        lp.leftMargin = dp(4);
        row.addView(k, lp);
    }

    /** Builds the reference HTML console: a 34dp header strip that expands
     *  into a 180dp scrolling log area. Lives between the editor and the
     *  symbol keys row. */
    private void applyHudChrome() {
        // TERMINAL // OUTPUT panel (reference HTML .console-panel): collapsed
        // to a 34dp header by default, expands on tap.
        consolePanel = new LinearLayout(activity);
        consolePanel.setOrientation(LinearLayout.VERTICAL);
        consolePanel.setBackgroundColor(Workspace.SHEET_CONTROL_BOTTOM);

        LinearLayout consoleHeader = new LinearLayout(activity);
        consoleHeader.setOrientation(LinearLayout.HORIZONTAL);
        consoleHeader.setGravity(Gravity.CENTER_VERTICAL);
        consoleHeader.setPadding(dp(12), 0, dp(12), 0);
        consoleHeader.setOnClickListener(v -> setConsoleState(!consoleExpanded));

        LinearLayout titleGroup = new LinearLayout(activity);
        titleGroup.setOrientation(LinearLayout.HORIZONTAL);
        titleGroup.setGravity(Gravity.CENTER_VERTICAL);
        View consoleDot = new View(activity);
        consoleDot.setBackgroundColor(Workspace.COLOR_FOLDER);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dotLp.rightMargin = dp(8);
        titleGroup.addView(consoleDot, dotLp);
        TextView consoleTitle = new TextView(activity);
        consoleTitle.setText("TERMINAL // OUTPUT");
        consoleTitle.setTextColor(Workspace.COLOR_FOLDER);
        consoleTitle.setTextSize(11);
        consoleTitle.setTypeface(Typeface.MONOSPACE);
        consoleTitle.setLetterSpacing(0.08f);
        titleGroup.addView(consoleTitle, new LinearLayout.LayoutParams(-2, -2));
        consoleBadge = new TextView(activity);
        consoleBadge.setText("READY");
        consoleBadge.setTextColor(Workspace.COLOR_FOLDER);
        consoleBadge.setTextSize(9);
        consoleBadge.setTypeface(Typeface.MONOSPACE);
        consoleBadge.setPadding(dp(6), dp(1), dp(6), dp(1));
        consoleBadge.setBackground(box(0x24F5A623, 2, false));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(-2, -2);
        badgeLp.leftMargin = dp(8);
        titleGroup.addView(consoleBadge, badgeLp);
        consoleHeader.addView(titleGroup, new LinearLayout.LayoutParams(0, -2, 1f));

        // PATCH 1: offline terminal log handler toggle. The analyst AI was
        // removed per user request — ON = detailed deterministic run-log
        // reports after every preview; OFF = editor as before.
        TextView agentToggle = new TextView(activity);
        agentToggle.setText("LOG ✕");
        agentToggle.setTextColor(Workspace.COLOR_MUTED);
        agentToggle.setTextSize(9);
        agentToggle.setTypeface(Typeface.MONOSPACE);
        agentToggle.setPadding(dp(6), dp(2), dp(6), dp(2));
        agentToggle.setBackground(HorizonsKit.smoothControl(
            Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
            Workspace.SHEET_BORDER, 2));
        HorizonsKit.hudPress(agentToggle);
        // chip visual binding, re-runnable so the toggle updates on click
        final Runnable bind = () -> {
            boolean on = HorizonsRunLog.isEnabled(activity);
            agentToggle.setText(on ? "LOG ●" : "LOG ✕");
            agentToggle.setTextColor(on ? Workspace.SHEET_GOLD : Workspace.COLOR_MUTED);
        };
        bind.run();
        agentToggle.setOnClickListener(v -> {
            boolean on = !HorizonsRunLog.isEnabled(activity);
            HorizonsRunLog.setEnabled(activity, on);
            bind.run(); // re-run the chip's visual binding
            appendLog(on
                ? "[logs] offline log handler ON — detailed reports to terminal_log/"
                : "[logs] log handler OFF — editor back to normal.",
                Workspace.SHEET_GOLD);
            listener.onLogAgentToggled(on);
        });
        LinearLayout.LayoutParams agentLp = new LinearLayout.LayoutParams(-2, -2);
        agentLp.rightMargin = dp(8);
        consoleHeader.addView(agentToggle, agentLp);

        TextView clearButton = new TextView(activity);
        clearButton.setText("CLEAR");
        clearButton.setTextColor(Workspace.COLOR_MUTED);
        clearButton.setTextSize(9);
        clearButton.setTypeface(Typeface.MONOSPACE);
        clearButton.setPadding(dp(6), dp(2), dp(6), dp(2));
        clearButton.setBackground(HorizonsKit.smoothControl(
            Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
            Workspace.SHEET_BORDER, 2));
        clearButton.setOnClickListener(v -> {
            consoleLogs.removeAllViews();
            appendLog("[CLEARED] Terminal buffer purged.", Workspace.COLOR_MUTED);
        });
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(-2, -2);
        clearLp.rightMargin = dp(8);
        consoleHeader.addView(clearButton, clearLp);

        consoleChevron = new TextView(activity);
        consoleChevron.setText("\u25BC");
        consoleChevron.setTextColor(Workspace.COLOR_MUTED);
        consoleChevron.setTextSize(11);
        consoleChevron.setGravity(Gravity.CENTER);
        consoleHeader.addView(consoleChevron, new LinearLayout.LayoutParams(-2, -2));

        consoleLogs = new LinearLayout(activity);
        consoleLogs.setOrientation(LinearLayout.VERTICAL);
        consoleLogs.setPadding(dp(12), dp(8), dp(12), dp(8));
        consoleLogs.setBackgroundColor(Workspace.SHEET_BORDER);

        // ScrollView wrapper gives the log area its own scroll.
        // PATCH v1.0.2: keep the reference — new log lines now scroll the
        // view to the newest entry (appendLog) instead of silently
        // landing below the fold, which made the terminal look dead.
        terminalScroll = new ScrollView(activity);
        terminalScroll.addView(consoleLogs, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        consolePanel.addView(consoleHeader, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));
        consolePanel.addView(terminalScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(146)));

        appendLog("SYS_INIT: OK // NEURAL_LINK: SYNCED", Workspace.COLOR_FOLDER);
        appendLog("Tap run or \u25B6 to execute Lua script.", Workspace.COLOR_MUTED);

        view.addView(consolePanel, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));
        // Termux-style symbol toolbar, always last (bottom bezel).
        view.addView(buildExtraKeys(), new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
    }

    /** Collapsed/expanded terminal console (34dp <-> 180dp), animated. */
    private void setConsoleState(boolean expand) {
        consoleExpanded = expand;
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams)
            consolePanel.getLayoutParams();
        lp.height = expand ? dp(180) : dp(34);
        consolePanel.setLayoutParams(lp);
        consoleChevron.setText(expand ? "\u25B2" : "\u25BC");
    }

    /** Appends one log line to the TERMINAL panel (muted HUD readout).
     *  PATCH v1.0.2 (user: "terminal doesn't work"): after adding the
     *  line, the terminal now (a) scrolls itself to the newest entry —
     *  new lines used to land below the fold, so the panel looked stale
     *  or dead — and (b) caps the buffer at 200 lines so a long session
     *  cannot grow the view unbounded. */
    void appendLog(String text, int color) {
        if (consoleLogs == null) return;
        TextView entry = new TextView(activity);
        entry.setText(text);
        entry.setTextColor(color);
        entry.setTextSize(11);
        entry.setTypeface(Typeface.MONOSPACE);
        consoleLogs.addView(entry, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // cap: drop the oldest entries beyond 200
        while (consoleLogs.getChildCount() > 200) {
            consoleLogs.removeViewAt(0);
        }
        // keep the newest line in view
        if (terminalScroll != null) {
            terminalScroll.post(() -> terminalScroll.fullScroll(View.FOCUS_DOWN));
        }
    }

    /** Updates the TERMINAL badge (READY / COMPILING... / EXIT 0). */
    void setConsoleBadge(String text) {
        if (consoleBadge != null) consoleBadge.setText(text);
    }

    /** Log-agent lock (Gen 2): while the analyst works, the editor must not
     *  accept input ("I should not be able to write anything until the AI
     *  does its job"). Read-only on the Sora surface + disabled keys. */
    void setInputEnabled(boolean enabled) {
        soraInput.setEnabled(enabled);
        soraInput.setFocusable(enabled);
        soraInput.setFocusableInTouchMode(enabled);
        if (enabled) {
            soraInput.requestFocus();
        } else {
            soraInput.clearFocus();
        }
    }

    boolean isInputEnabled() {
        return soraInput.isEnabled();
    }

    // ---------------------------------------------------------------- find bar (patch 1)

    /** Opens/toggles the in-file find bar (header SEARCH button). */
    void toggleFindBar() {
        if (findBar == null) return;
        if (findBar.getVisibility() == View.VISIBLE) {
            closeFindBar();
        } else {
            findBar.setVisibility(View.VISIBLE);
            runFind(null);
            if (findField != null) {
                findField.requestFocus();
                android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                    activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(findField, 0);
            }
        }
    }

    private void closeFindBar() {
        if (findBar == null) return;
        findBar.setVisibility(View.GONE);
        findQuery = "";
        findMatches.clear();
        findIndex = -1;
        if (findCount != null) findCount.setText("");
        try {
            int caret = soraInput.getCursor().getLeft();
            io.github.rosemoe.sora.text.CharPosition pos =
                soraInput.getText().getIndexer().getCharPosition(caret);
            soraInput.setSelection(pos.line, pos.column, false); // drop highlight
        } catch (Exception ignored) {
        }
    }
    /** Builds the FIND bar: field + live count + prev/next + close. */
    private LinearLayout buildFindBar() {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(4), dp(8), dp(4));
        bar.setBackgroundColor(Workspace.SHEET_CONTROL_TOP);

        android.widget.EditText field = new android.widget.EditText(activity);
        field.setHint("find text in file");
        field.setTextSize(12);
        field.setTextColor(Workspace.COLOR_TEXT);
        field.setHintTextColor(Workspace.COLOR_MUTED);
        field.setTypeface(Typeface.MONOSPACE);
        field.setBackgroundColor(Workspace.SHEET_PANEL_TOP);
        field.setPadding(dp(8), dp(4), dp(8), dp(4));
        field.setSingleLine(true);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        field.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                runFind(1); // enter → next match
                return true;
            }
            return false;
        });
        field.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                runFind(null);
            }
        });
        findField = field;
        bar.addView(field, new LinearLayout.LayoutParams(0, -2, 1f));

        findCount = new TextView(activity);
        findCount.setText("0");
        findCount.setTextColor(Workspace.COLOR_MUTED);
        findCount.setTextSize(10);
        findCount.setTypeface(Typeface.MONOSPACE);
        findCount.setPadding(dp(6), 0, dp(6), 0);
        bar.addView(findCount, new LinearLayout.LayoutParams(-2, -2));

        TextView prev = findButton("\u2191", v -> runFind(-1));
        bar.addView(prev, new LinearLayout.LayoutParams(-2, -2));
        TextView next = findButton("\u2193", v -> runFind(1));
        bar.addView(next, new LinearLayout.LayoutParams(-2, -2));
        TextView close = findButton("\u2715", v -> closeFindBar());
        bar.addView(close, new LinearLayout.LayoutParams(-2, -2));
        return bar;
    }

    private TextView findButton(String glyph, View.OnClickListener click) {
        TextView b = new TextView(activity);
        b.setText(glyph);
        b.setTextColor(Workspace.SHEET_GOLD);
        b.setTextSize(13);
        b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        b.setPadding(dp(8), dp(4), dp(8), dp(4));
        HorizonsKit.hudPress(b);
        b.setOnClickListener(click);
        return b;
    }

    /**
     * Plain-text search over the open file. PATCH 1: case-insensitive,
     * no regex (safe for any input). Re-scan when the query changes;
     * +1/-1 jumps to the next/previous match (wrapped). Selecting a match
     * puts the caret there so the LINE jumps with it — searching for a
     * line number text or any word works the same.
     */
    private void runFind(Integer step) {
        if (findField == null) return;
        String query = findField.getText().toString();
        if (!query.equals(findQuery)) {
            findQuery = query;
            findMatches = findMatches(query);
            findIndex = findMatches.isEmpty() ? -1 : 0;
        }
        if (findMatches.isEmpty()) {
            if (findCount != null) findCount.setText("0");
            return;
        }
        if (step != null) {
            findIndex += step;
            if (findIndex < 0) findIndex = findMatches.size() - 1;
            if (findIndex >= findMatches.size()) findIndex = 0;
        }
        if (findCount != null) {
            findCount.setText((findIndex + 1) + "/" + findMatches.size());
        }
        int[] hit = findMatches.get(findIndex);
        // select the match via (line, column) pairs — the API sora exposes
        try {
            io.github.rosemoe.sora.text.CharPosition start =
                soraInput.getText().getIndexer().getCharPosition(hit[0]);
            io.github.rosemoe.sora.text.CharPosition end =
                soraInput.getText().getIndexer().getCharPosition(hit[1]);
            soraInput.setSelectionRegion(start.line, start.column, end.line, end.column);
        } catch (Exception ignored) {
        }
        // sora scrolls the caret into view on selection changes; the caret
        // IS the selected match, so that is the whole job.
    }

    /** Case-insensitive plain-text matches as {start, end} index pairs. */
    private java.util.ArrayList<int[]> findMatches(String query) {
        java.util.ArrayList<int[]> out = new java.util.ArrayList<>();
        if (query == null || query.isEmpty()) return out;
        String text = soraInput.getText().toString();
        String hay = text.toLowerCase();
        String needle = query.toLowerCase();
        int from = 0;
        while (out.size() < 2000) {
            int at = hay.indexOf(needle, from);
            if (at < 0) break;
            out.add(new int[]{at, at + needle.length()});
            from = at + Math.max(1, needle.length());
        }
        return out;
    }


    /** LN/COL readout in the breadcrumb strip. */
    private void updateCursorInfo() {
        if (cursorInfo == null) return;
        io.github.rosemoe.sora.text.Cursor cursor = soraInput.getCursor();
        cursorInfo.setText("LN " + (cursor.getLeftLine() + 1)
            + ", COL " + (cursor.getLeftColumn() + 1));
    }
}
