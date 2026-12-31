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
        /** v1.0.3 port: the LOG toggle on the terminal changed state. */
        default void onLogAgentToggled(boolean on) {}
        /** v1.5.0 console: a command the editor itself does not handle.
         *  Return true when the host executed it. */
        default boolean onConsoleCommand(String command) { return false; }

    }

    private static final String TAG = "CodeLove";
    private static final long MAX_BYTES = 512L * 1024L;

    private static int COLOR_KEYWORD = 0xFFC4A5FF;
    private static int COLOR_NUMBER = 0xFFF2A65A;
    private static int COLOR_STRING = 0xFF7EE0B5;
    private static int COLOR_COMMENT = 0xFF6B7189;

    /** Mantem realce Lua legivel tanto no escuro quanto no claro. */
    static void configureSyntaxTheme(boolean light) {
        COLOR_KEYWORD = light ? 0xFF6E47B9 : 0xFFC4A5FF;
        COLOR_NUMBER = light ? 0xFFA45112 : 0xFFF2A65A;
        COLOR_STRING = light ? 0xFF16805A : 0xFF7EE0B5;
        COLOR_COMMENT = light ? 0xFF66738B : 0xFF6B7189;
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

    // ---- adaptive tools row: CODE | NODES + SEARCH + REPLACE ----------
    /** Editor modes: plain text and the CodeLove node graph. */
    static final int MODE_CODE = 0;
    static final int MODE_NODES = 1;
    interface Tools {
        void onMode(int mode);
        void onSearch();
        void onReplace();
    }
    private final HorizontalScrollView toolsScroller;
    private final LinearLayout toolsRow;
    private final TextView modeCodeButton;
    private final TextView modeNodesButton;
    private final TextView toolSearchButton;
    private final TextView toolReplaceButton;
    private Tools tools;
    private int activeMode = MODE_CODE;
    // ---- Lua diagnostics (code data tools): live balance check chip ------
    private TextView diagChip;
    private int diagProblemLine = -1;
    private String diagProblemMessage;
    private final Runnable diagScanRunnable = this::runLuaDiagnostics;

    // ---- Console (v1.5.0: Source-engine style) ------------------------
    // Output buffer + a real command line: `>` prompt, history with the
    // up/down keys, deterministic built-in commands, timestamped lines.
    private LinearLayout consolePanel;
    private TextView consoleBadge;
    private TextView consoleChevron;
    private LinearLayout consoleLogs;
    private android.widget.ScrollView terminalScroll; // auto-scroll
    private boolean consoleExpanded;
    private android.widget.EditText consoleInput;
    private android.view.View consoleInputRow;
    private TextView consoleFilterButton;
    private android.widget.EditText consoleFilter;
    private boolean consoleFilterActive;
    private TextView consoleCount;
    private final java.util.ArrayDeque<String> consoleHistory = new java.util.ArrayDeque<>();
    private int consoleHistoryIndex;
    private boolean consoleAtBottom = true;
    private static final int CONSOLE_MAX_LINES = 400;
    private java.text.SimpleDateFormat consoleStamp;

    // ---- find bar (v1.5.1 remaster: typing never leaves the field) ----
    private LinearLayout findBar;
    private android.widget.EditText findField;
    private TextView findCount;
    private TextView findCaseButton;
    private String findQuery = "";
    private int findIndex = -1;
    private boolean findCaseSensitive;
    private final Runnable findScanRunnable = this::refreshFindMatches;
    private java.util.ArrayList<int[]> findMatches = new ArrayList<>();
    /** Set for one touch on the Sora surface so a real tap may take focus. */
    private boolean editorTouched;

    // ---- node editor (CodeLove 1.4 node system port) ---------------------
    private NodeEditorView nodeEditor;
    private LinearLayout nodeBanner;
    private TextView viewBannerText, viewBannerOpen, viewBannerUnlock;
    /** Absolute paths of tabs known to own a diagram (cleared when diagrams change). */
    private final java.util.HashSet<String> nodeOwnedCache = new java.util.HashSet<>();
    private final java.util.HashSet<String> nodePlainCache = new java.util.HashSet<>();
    private boolean nodeMode;
    private ProjectStorage nodeStorage;
    /** Supplies the project storage the node editor reads and writes. */
    interface NodeStorageSource { ProjectStorage storage(); }
    private NodeStorageSource nodeStorageSource;

    // ---- v1.4.3 restore: Termux-style extra keys row -------------------
    /** Run hook for the "run" key in the extra keys row. */
    private Runnable runAction;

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
        // O editor acompanha os paineis: superficie retangular, sem moldura
        // arredondada ou borda externa. O espacamento interno do conteudo permanece.
        view.setBackground(box(Workspace.COLOR_PANEL, 0, false));
        view.setPadding(dp(12), dp(12), dp(12), dp(12));

        // ---- cabecalho: nome do arquivo e controle de arquivos ----
        header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        filesMenuButton = new TextView(activity);
        filesMenuButton.setText("\u2630");
        filesMenuButton.setTextColor(Workspace.COLOR_TEXT);
        filesMenuButton.setTextSize(24);
        filesMenuButton.setGravity(Gravity.CENTER);
        filesMenuButton.setContentDescription(activity.getString(R.string.cl_open_files));
        filesMenuButton.setBackground(box(Workspace.COLOR_FIELD, 10, false));
        filesMenuButton.setVisibility(View.GONE);
        filesMenuButton.setOnClickListener(v -> listener.onFilesRequested());
        LinearLayout.LayoutParams menuLp = new LinearLayout.LayoutParams(dp(42), dp(40));
        menuLp.setMargins(0, 0, dp(10), 0);
        header.addView(filesMenuButton, menuLp);

        title = new TextView(activity);
        title.setTextColor(Workspace.COLOR_TEXT);
        title.setTextSize(15);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        // Long file names scroll instead of pushing the header buttons off
        // the screen — the buttons keep their fixed width.
        title.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        title.setMarqueeRepeatLimit(-1);
        title.setSelected(true);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        // No vertical, o titulo tem largura natural e este espaco flexivel
        // ancora o Play no extremo direito sem deslocar o nome do arquivo.
        headerSpacer = new View(activity);
        headerSpacer.setVisibility(View.GONE);
        header.addView(headerSpacer, new LinearLayout.LayoutParams(
            0, dp(1), 1f));

        view.addView(header, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- adaptive tools row: editor modes + find/replace -------------
        // The bottom bar is gone: close (X) lives at the top, and the modes
        // get their own row so a long title can never squeeze them out.
        toolsScroller = new HorizontalScrollView(activity);
        toolsScroller.setHorizontalScrollBarEnabled(false);
        toolsRow = new LinearLayout(activity);
        toolsRow.setOrientation(LinearLayout.HORIZONTAL);
        toolsRow.setGravity(Gravity.CENTER_VERTICAL);
        toolsRow.setPadding(dp(4), dp(3), dp(4), dp(3));
        modeCodeButton = modeButton("CODE", MODE_CODE);
        modeNodesButton = modeButton("NODES", MODE_NODES);
        toolSearchButton = toolButton("SEARCH", () -> { if (tools != null) tools.onSearch(); });
        toolReplaceButton = toolButton("REPLACE", () -> { if (tools != null) tools.onReplace(); });
        diagChip = new TextView(activity);
        diagChip.setTextSize(9);
        diagChip.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        diagChip.setGravity(Gravity.CENTER);
        diagChip.setPadding(dp(10), 0, dp(10), 0);
        HorizonsKit.hudPress(diagChip);
        diagChip.setOnClickListener(v -> jumpToDiagProblem());
        LinearLayout.LayoutParams diagParams = new LinearLayout.LayoutParams(-2, -1);
        diagParams.leftMargin = dp(4);
        toolsRow.addView(diagChip, diagParams);
        toolsScroller.addView(toolsRow, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams toolsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
        toolsLp.setMargins(0, dp(4), 0, 0);
        view.addView(toolsScroller, toolsLp);
        styleTools();

        // Abas representam apenas os arquivos abertos, nao todos de uma pasta.
        tabsRow = new LinearLayout(activity);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        tabsRow.setGravity(Gravity.CENTER_VERTICAL);
        tabsScroller = new HorizontalScrollView(activity);
        tabsScroller.setHorizontalScrollBarEnabled(false);
        // Faixa de abas integrada ao painel, sem o preto quase absoluto.
        tabsScroller.setBackgroundColor(Workspace.isLightTheme()
            ? Workspace.COLOR_FIELD : Workspace.SHEET_CONTROL_TOP);
        tabsScroller.addView(tabsRow, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        tabsScroller.setVisibility(View.GONE);
        LinearLayout.LayoutParams tabsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        tabsLp.setMargins(0, dp(8), 0, 0);
        view.addView(tabsScroller, tabsLp);

        // v1.4.3 restore: in-file FIND bar — hidden until the header SEARCH
        // button opens it. Query + live count + prev/next + close.
        // v1.11.0: the find bar is built on first use (see findBar()), right here.

        headerDivider = new View(activity);
        View divider = headerDivider;
        divider.setBackgroundColor(Workspace.COLOR_BORDER);
        LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        dividerLp.setMargins(0, dp(10), 0, dp(6));
        view.addView(divider, dividerLp);

        // v1.11.0: a file that owns a node diagram is generated code. Its text
        // tab is read-only and says so, instead of letting hand edits and the
        // diagram drift apart (the old "Lua changed / saving blocked" conflict).
        nodeBanner = new LinearLayout(activity);
        nodeBanner.setOrientation(LinearLayout.VERTICAL);
        nodeBanner.setPadding(dp(12), dp(8), dp(12), dp(8));
        nodeBanner.addView(viewBannerText = new TextView(activity), new LinearLayout.LayoutParams(-1, -2));
        viewBannerText.setTextSize(12);
        viewBannerText.setTextColor(Workspace.COLOR_TEXT);
        LinearLayout bannerActions = new LinearLayout(activity);
        bannerActions.setOrientation(LinearLayout.HORIZONTAL);
        bannerActions.setGravity(Gravity.END);
        viewBannerOpen = bannerButton(R.string.cl_node_open_in_nodes, true);
        viewBannerUnlock = bannerButton(R.string.cl_node_unlock_lua, false);
        LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(-2, dp(32));
        actionLp.leftMargin = dp(8);
        bannerActions.addView(viewBannerUnlock, actionLp);
        bannerActions.addView(viewBannerOpen, actionLp);
        nodeBanner.addView(bannerActions, new LinearLayout.LayoutParams(-1, -2));
        viewBannerOpen.setOnClickListener(v -> {
            if (!nodeMode) toggleNodeMode();
        });
        viewBannerUnlock.setOnClickListener(v -> unlockDiagram());
        nodeBanner.setVisibility(View.GONE);
        view.addView(nodeBanner, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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
        // Focus guard: a match jump makes Sora call requestFocus() on itself
        // (setSelectionRegion does that internally). Remember whether the
        // user actually touched the editor; if not, hand focus straight back
        // to the find field so typing a query never falls into the document.
        soraInput.setOnTouchListener((v, event) -> {
            editorTouched = true;
            return false;
        });
        soraInput.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && !editorTouched && findBar != null
                    && findBar.getVisibility() == View.VISIBLE
                    && findField != null && !findField.isFocused()) {
                refocusFindField();
            }
            editorTouched = false;
        });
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
                // Live diagnostics: re-scan after a short typing pause. Only
                // Lua files run the balance check.
                if (highlightLua) {
                    soraInput.removeCallbacks(diagScanRunnable);
                    soraInput.postDelayed(diagScanRunnable, 450);
                }
            });
        view.addView(soraInput, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Node editor (CodeLove 1.4 port): a second full-area surface that
        // replaces the text editor while node mode is on. Same weight, so
        // only the visible one takes the space.
        // v1.11.0: the canvas is built on first use (see nodeEditor(boolean)),
        // so startup no longer pays for ~80 views nobody sees yet.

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

        // Terminal // Output console (v1.0.3 port): a 34dp header strip that
        // expands into a 180dp scrolling log area, between the editor and
        // the footer. The AI lineage never carried this panel; without it
        // the run-log had no place to land — the "terminal doesn't work"
        // report. All log lines route through appendLog (auto-scrolled,
        // 200-line cap) — v1.0.2 fixes included.
        applyHudChrome();

        // v1.4.3 restore: Termux-style symbol toolbar, always last (bottom
        // bezel) — caret arrows first (move the typer), then code punctuation.
        view.addView(buildExtraKeys(), new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

    }

    /**
     * v1.5.0 console: the Source-engine console model — a dense monospace
     * output buffer, a command line at the bottom (`>`), and no decoration
     * that does not carry information. Tapping the header collapses it to a
     * 34dp strip; the input line only exists while expanded.
     */
    private void applyHudChrome() {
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
        consoleTitle.setText("CONSOLE");
        consoleTitle.setTextColor(Workspace.COLOR_FOLDER);
        consoleTitle.setTextSize(11);
        consoleTitle.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        consoleTitle.setLetterSpacing(0.10f);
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
        consoleCount = new TextView(activity);
        consoleCount.setText("");
        consoleCount.setTextColor(Workspace.COLOR_MUTED);
        consoleCount.setTextSize(9);
        consoleCount.setTypeface(Typeface.MONOSPACE);
        LinearLayout.LayoutParams countLp = new LinearLayout.LayoutParams(-2, -2);
        countLp.leftMargin = dp(8);
        titleGroup.addView(consoleCount, countLp);
        consoleHeader.addView(titleGroup, new LinearLayout.LayoutParams(0, -2, 1f));

        // Filter: show only lines containing the text (Source console filter).
        consoleFilterButton = new TextView(activity);
        consoleFilterButton.setText("FILTER");
        consoleFilterButton.setTextColor(Workspace.COLOR_MUTED);
        consoleFilterButton.setTextSize(9);
        consoleFilterButton.setTypeface(Typeface.MONOSPACE);
        consoleFilterButton.setPadding(dp(6), dp(2), dp(6), dp(2));
        consoleFilterButton.setBackground(HorizonsKit.smoothControl(
            Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
            Workspace.SHEET_BORDER, 2));
        consoleFilterButton.setOnClickListener(v -> toggleConsoleFilter());
        LinearLayout.LayoutParams filterLp = new LinearLayout.LayoutParams(-2, -2);
        filterLp.rightMargin = dp(8);
        consoleHeader.addView(consoleFilterButton, filterLp);

        TextView clearButton = new TextView(activity);
        clearButton.setText("CLEAR");
        clearButton.setTextColor(Workspace.COLOR_MUTED);
        clearButton.setTextSize(9);
        clearButton.setTypeface(Typeface.MONOSPACE);
        clearButton.setPadding(dp(6), dp(2), dp(6), dp(2));
        clearButton.setBackground(HorizonsKit.smoothControl(
            Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
            Workspace.SHEET_BORDER, 2));
        clearButton.setOnClickListener(v -> clearConsole());
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(-2, -2);
        clearLp.rightMargin = dp(8);
        consoleHeader.addView(clearButton, clearLp);

        consoleChevron = new TextView(activity);
        consoleChevron.setText("▼");
        consoleChevron.setTextColor(Workspace.COLOR_MUTED);
        consoleChevron.setTextSize(11);
        consoleChevron.setGravity(Gravity.CENTER);
        consoleHeader.addView(consoleChevron, new LinearLayout.LayoutParams(-2, -2));

        consoleLogs = new LinearLayout(activity);
        consoleLogs.setOrientation(LinearLayout.VERTICAL);
        consoleLogs.setPadding(dp(10), dp(6), dp(10), dp(6));
        consoleLogs.setBackgroundColor(Workspace.SHEET_BORDER);

        terminalScroll = new android.widget.ScrollView(activity);
        terminalScroll.addView(consoleLogs, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        terminalScroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            View child = terminalScroll.getChildAt(0);
            if (child == null) return;
            int max = child.getBottom() - terminalScroll.getHeight()
                - terminalScroll.getPaddingTop() - terminalScroll.getPaddingBottom();
            consoleAtBottom = max <= 0 || y >= max - dp(4);
        });

        // Command line: `>` prompt + input + RUN. Enter runs the command.
        LinearLayout inputRow = new LinearLayout(activity);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.setPadding(dp(10), dp(4), dp(6), dp(4));
        inputRow.setBackgroundColor(Workspace.SHEET_CONTROL_TOP);
        TextView prompt = new TextView(activity);
        prompt.setText(">");
        prompt.setTextColor(Workspace.SHEET_GOLD);
        prompt.setTextSize(13);
        prompt.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        prompt.setPadding(0, 0, dp(6), 0);
        inputRow.addView(prompt, new LinearLayout.LayoutParams(-2, -2));
        consoleInput = new android.widget.EditText(activity);
        consoleInput.setHint("type help for commands");
        consoleInput.setTextSize(12);
        consoleInput.setTextColor(Workspace.COLOR_TEXT);
        consoleInput.setHintTextColor(Workspace.COLOR_MUTED);
        consoleInput.setTypeface(Typeface.MONOSPACE);
        consoleInput.setBackgroundColor(Workspace.SHEET_PANEL_TOP);
        consoleInput.setPadding(dp(8), dp(5), dp(8), dp(5));
        consoleInput.setSingleLine(true);
        consoleInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        consoleInput.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND
                || (ev != null && ev.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER
                    && ev.getAction() == android.view.KeyEvent.ACTION_DOWN)) {
                submitConsoleInput();
                return true;
            }
            return false;
        });
        // Up/down recall the command history, like the Source console.
        consoleInput.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
            if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP) {
                recallHistory(-1);
                return true;
            }
            if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN) {
                recallHistory(1);
                return true;
            }
            return false;
        });
        consoleInputRow = inputRow;
        inputRow.addView(consoleInput, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView runKey = new TextView(activity);
        runKey.setText("RUN");
        runKey.setTextColor(Workspace.SHEET_GOLD);
        runKey.setTextSize(10);
        runKey.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        runKey.setGravity(Gravity.CENTER);
        runKey.setPadding(dp(10), dp(6), dp(10), dp(6));
        runKey.setBackground(HorizonsKit.smoothControl(
            Workspace.SHEET_CONTROL_BOTTOM, Workspace.SHEET_CONTROL_TOP,
            Workspace.SHEET_BORDER, 6));
        runKey.setOnClickListener(v -> submitConsoleInput());
        LinearLayout.LayoutParams runLp = new LinearLayout.LayoutParams(-2, -2);
        runLp.leftMargin = dp(6);
        inputRow.addView(runKey, runLp);

        // Filter row (hidden until FILTER is tapped).
        LinearLayout filterRow = new LinearLayout(activity);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterRow.setGravity(Gravity.CENTER_VERTICAL);
        filterRow.setPadding(dp(10), dp(2), dp(6), dp(2));
        consoleFilter = new android.widget.EditText(activity);
        consoleFilter.setHint("filter output — words to keep, !word to hide");
        consoleFilter.setTextSize(11);
        consoleFilter.setTextColor(Workspace.COLOR_TEXT);
        consoleFilter.setHintTextColor(Workspace.COLOR_MUTED);
        consoleFilter.setTypeface(Typeface.MONOSPACE);
        consoleFilter.setBackgroundColor(Workspace.SHEET_PANEL_TOP);
        consoleFilter.setPadding(dp(8), dp(4), dp(8), dp(4));
        consoleFilter.setSingleLine(true);
        consoleFilter.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                applyConsoleFilter();
            }
        });
        filterRow.addView(consoleFilter, new LinearLayout.LayoutParams(0, -2, 1f));
        filterRow.setVisibility(View.GONE);
        consoleFilter.setTag(filterRow);

        consolePanel.addView(consoleHeader, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));
        consolePanel.addView(filterRow, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, -2));
        consolePanel.addView(terminalScroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        consolePanel.addView(inputRow, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, -2));

        view.addView(consolePanel, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));
        setConsoleState(false);

        appendLogRaw("SYS_INIT: OK // CONSOLE READY", Workspace.COLOR_FOLDER);
        appendLogRaw("type help for commands, or run the project to stream its output here",
            Workspace.COLOR_MUTED);
    }

    /** Collapsed/expanded console (34dp strip <-> 220dp console). */
    private void setConsoleState(boolean expand) {
        consoleExpanded = expand;
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams)
            consolePanel.getLayoutParams();
        lp.height = expand ? dp(220) : dp(34);
        consolePanel.setLayoutParams(lp);
        consoleChevron.setText(expand ? "\u25B2" : "\u25BC");
        // Collapsed: only the 34dp header stays, so a 48dp EditText can never
        // squeeze the strip or grab focus behind the editor.
        int bodyVisibility = expand ? View.VISIBLE : View.GONE;
        if (terminalScroll != null) terminalScroll.setVisibility(bodyVisibility);
        if (consoleInputRow != null) consoleInputRow.setVisibility(bodyVisibility);
        if (!expand && consoleFilter != null && consoleFilter.getTag() instanceof View) {
            ((View) consoleFilter.getTag()).setVisibility(View.GONE);
            consoleFilterButton.setTextColor(Workspace.COLOR_MUTED);
        }
        // Re-expanding with a filter still typed restores the row, so the
        // filtered state is always visible and never looks like a dead box.
        if (expand && consoleFilter != null && consoleFilter.getTag() instanceof View
                && consoleFilter.getText().length() > 0) {
            ((View) consoleFilter.getTag()).setVisibility(View.VISIBLE);
            consoleFilterButton.setTextColor(Workspace.SHEET_GOLD);
        }
        if (consoleInput != null) {
            boolean focusable = expand;
            consoleInput.setFocusable(focusable);
            consoleInput.setFocusableInTouchMode(focusable);
            if (!focusable) consoleInput.clearFocus();
        }
    }

    /** Shows/hides the filter row and applies (or clears) the filter. */
    private void toggleConsoleFilter() {
        if (consoleFilter == null) return;
        android.view.View row = (android.view.View) consoleFilter.getTag();
        boolean show = row.getVisibility() != View.VISIBLE;
        if (show && !consoleExpanded) setConsoleState(true);
        row.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            consoleFilterButton.setTextColor(Workspace.SHEET_GOLD);
            consoleFilter.requestFocus();
        } else {
            consoleFilterButton.setTextColor(Workspace.COLOR_MUTED);
            consoleFilter.setText("");
            applyConsoleFilter();
        }
    }

    /**
     * Hides console lines that do not match the filter. Terms are
     * space-separated and all must appear (case-insensitive); a term written
     * as {@code !word} must NOT appear, so {@code error !warning} shows the
     * error lines without warnings. The header count reads "12/48 lines"
     * while a filter is active, so the filtered state is never a dead box.
     */
    private void applyConsoleFilter() {
        if (consoleLogs == null || consoleFilter == null) return;
        String raw = consoleFilter.getText().toString().trim().toLowerCase(Locale.ROOT);
        String[] terms = raw.isEmpty() ? new String[0] : raw.split("\\s+");
        boolean filtering = terms.length > 0;
        if (!filtering && !consoleFilterActive) return;
        consoleFilterActive = filtering;
        int visible = 0, total = 0;
        for (int i = 0; i < consoleLogs.getChildCount(); i++) {
            View line = consoleLogs.getChildAt(i);
            if (!(line instanceof TextView)) continue;
            total++;
            boolean show = true;
            if (filtering) {
                String text = ((TextView) line).getText().toString().toLowerCase(Locale.ROOT);
                for (String term : terms) {
                    boolean exclude = term.startsWith("!");
                    String needle = exclude ? term.substring(1) : term;
                    boolean hit = !needle.isEmpty() && text.contains(needle);
                    if (exclude ? hit : !hit) { show = false; break; }
                }
            }
            if (show) visible++;
            if ((line.getVisibility() == View.VISIBLE) != show) line.setVisibility(show ? View.VISIBLE : View.GONE);
        }
        if (consoleCount != null)
            consoleCount.setText(filtering ? visible + "/" + total + " lines" : total + " lines");
    }

    /** Clears the console buffer (Source console: `clear`). */
    private void clearConsole() {
        if (consoleLogs == null) return;
        consoleLogs.removeAllViews();
        updateConsoleCount();
    }

    /** Handles one command line: built-ins first, then the host (Workspace). */
    private void submitConsoleInput() {
        if (consoleInput == null) return;
        String raw = consoleInput.getText().toString().trim();
        consoleInput.setText("");
        if (raw.isEmpty()) return;
        String command = raw.toLowerCase(Locale.ROOT);
        appendLogRaw("] " + raw, Workspace.SHEET_GOLD);
        if (consoleHistory.isEmpty() || !consoleHistory.peekLast().equals(raw)) {
            consoleHistory.addLast(raw);
            while (consoleHistory.size() > 50) consoleHistory.removeFirst();
        }
        consoleHistoryIndex = consoleHistory.size();

        if (command.equals("help")) {
            printHelp();
        } else if (command.equals("clear") || command.equals("cls")) {
            clearConsole();
        } else if (command.startsWith("echo ")) {
            appendLogRaw(raw.substring(5), Workspace.COLOR_TEXT);
        } else if (command.equals("history")) {
            int n = 1;
            for (String h : consoleHistory) appendLogRaw("  " + (n++) + "  " + h, Workspace.COLOR_MUTED);
        } else if (command.equals("log on") || command.equals("log off")) {
            boolean on = command.endsWith("on");
            HorizonsRunLog.setEnabled(activity, on);
            appendLogRaw("[logs] log handler " + (on ? "ON" : "OFF"),
                on ? Workspace.SHEET_GOLD : Workspace.COLOR_MUTED);
            listener.onLogAgentToggled(on);
        } else if (command.startsWith("find ")) {
            String query = raw.substring(5).trim();
            if (query.isEmpty()) {
                appendLogRaw("usage: find <text>", Workspace.COLOR_MUTED);
            } else {
                // Open (not toggle) so a second `find x` refines instead of
                // closing the bar.
                if (findBar == null || findBar.getVisibility() != View.VISIBLE) toggleFindBar();
                if (findField != null) findField.setText(query);
            }
        } else if (command.equals("renderer")) {
            appendLogRaw("[renderer] " + RuntimeRenderer.status(activity), Workspace.COLOR_TEXT);
        } else if (command.equals("version")) {
            appendLogRaw("[version] Horizon-Lite " + BuildConfig.VERSION_NAME
                + " · engine LÖVE 12.0", Workspace.COLOR_TEXT);
        } else if (command.equals("crash")) {
            String last = CrashNote.last(activity);
            appendLogRaw(last == null ? "[crash] no crash recorded" : "[crash] " + last,
                last == null ? Workspace.COLOR_MUTED : Workspace.COLOR_DANGER);
        } else if (command.equals("nodes")) {
            appendLogRaw("[nodes] opening the node canvas …", Workspace.SHEET_GOLD);
            if (tools != null) tools.onMode(MODE_NODES);
        } else if (!listener.onConsoleCommand(raw)) {
            appendLogRaw("unknown command \"" + raw + "\" — type help", Workspace.COLOR_DANGER);
        }
    }

    /** Up/down through the command history (Source console behaviour). */
    private void recallHistory(int direction) {
        if (consoleHistory.isEmpty() || consoleInput == null) return;
        java.util.ArrayList<String> all = new java.util.ArrayList<>(consoleHistory);
        consoleHistoryIndex = Math.max(0, Math.min(all.size(), consoleHistoryIndex + direction));
        if (consoleHistoryIndex == all.size()) {
            consoleInput.setText("");
            consoleInput.setSelection(0);
            return;
        }
        consoleInput.setText(all.get(consoleHistoryIndex));
        consoleInput.setSelection(consoleInput.getText().length());
    }

    private void printHelp() {
        String[] lines = {
            "console commands:",
            "  help              this list",
            "  clear             clear the buffer",
            "  run               run the project (streams its output here)",
            "  stop              stop the running preview",
            "  open <file>       open a project file in the editor",
            "  find <text>       search the open file",
            "  grep <text>       search every .lua in the project",
            "  nodes             open the node canvas (creates a script if none is open)",
            "  diag              scan the project for errors",
            "  log on|off        detailed run-log reports",
            "  renderer          requested vs actual backend",
            "  status            project + app status",
            "  version           app + engine version",
            "  crash             last recorded crash",
            "  echo <text>       print text",
            "  history           command history",
        };
        for (String line : lines) appendLogRaw(line, Workspace.COLOR_MUTED);
    }

    /** One console line, timestamped like the Source console. */
    private void appendLogRaw(String text, int color) {
        if (consoleLogs == null) return;
        if (consoleStamp == null) {
            // One formatter instead of one per line: long print() runs were
            // allocating thousands of SimpleDateFormat objects on the UI thread.
            consoleStamp = new java.text.SimpleDateFormat("HH:mm:ss", Locale.US);
        }
        TextView entry = new TextView(activity);
        entry.setText("[" + consoleStamp.format(new java.util.Date()) + "] " + text);
        entry.setTextColor(color);
        entry.setTextSize(11);
        entry.setTypeface(Typeface.MONOSPACE);
        consoleLogs.addView(entry, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        while (consoleLogs.getChildCount() > CONSOLE_MAX_LINES) {
            consoleLogs.removeViewAt(0);
        }
        updateConsoleCount();
        if (consoleAtBottom && terminalScroll != null) {
            terminalScroll.post(() -> terminalScroll.fullScroll(View.FOCUS_DOWN));
        }
        applyConsoleFilter();
    }

    private void updateConsoleCount() {
        if (consoleFilterActive) {
            applyConsoleFilter();
        } else if (consoleCount != null) {
            consoleCount.setText(consoleLogs.getChildCount() + " lines");
        }
    }

    /** Appends one log line to the console (timestamped, auto-scrolled). */
    void appendLog(String text, int color) {
        appendLogRaw(text, color);
    }

    /** Opens the console so a starting run's output is visible immediately. */
    void expandConsole() {
        if (consolePanel != null && !consoleExpanded) setConsoleState(true);
    }

    /** Updates the TERMINAL badge (READY / RUNNING / EXIT 0). */
    void setConsoleBadge(String text) {
        if (consoleBadge != null) consoleBadge.setText(text);
    }

    // ---- Lua diagnostics (code data tools) ---------------------------

    /** Schedules the balance scan after the typing debounce. */
    private void scheduleLuaDiagnostics() {
        if (diagChip == null) return;
        soraInput.removeCallbacks(diagScanRunnable);
        soraInput.postDelayed(diagScanRunnable, 250);
    }

    /** Runs the balance scan now and updates the tools-row chip. */
    private void runLuaDiagnostics() {
        if (diagChip == null) return;
        LuaDiagnostics.Problem problem = file != null && highlightLua && !nodeMode
            ? LuaDiagnostics.scan(soraInput.getText().toString()) : null;
        diagProblemLine = problem == null ? -1 : problem.line;
        diagProblemMessage = problem == null ? null : problem.message;
        boolean lua = file != null && highlightLua;
        diagChip.setVisibility(lua ? View.VISIBLE : View.GONE);
        diagChip.setText(problem == null ? "LUA OK" : "LUA " + problem.line);
        diagChip.setContentDescription(problem == null
            ? activity.getString(R.string.cl_diag_ok)
            : activity.getString(R.string.cl_diag_problem, problem.line, problem.message));
        styleDiagChip();
    }

    private void styleDiagChip() {
        if (diagChip == null) return;
        boolean problem = diagProblemLine > 0;
        diagChip.setTextColor(problem ? Workspace.COLOR_DANGER : Workspace.COLOR_FOLDER);
        diagChip.setBackground(box(problem
            ? Workspace.actionBackground(Workspace.COLOR_DANGER)
            : Workspace.actionBackground(Workspace.COLOR_FOLDER), 8, false));
    }

    /** Tapping the chip jumps to the reported line. */
    private void jumpToDiagProblem() {
        if (file == null || !highlightLua) return;
        if (diagProblemLine < 0) runLuaDiagnostics();
        if (diagProblemLine < 0) return;
        int target = Math.min(diagProblemLine - 1, Math.max(0, soraInput.getLineCount() - 1));
        soraInput.setSelection(target, 0);
        soraInput.ensureSelectionVisible();
    }

    /** Log-agent lock: while the analyst works, the editor must not accept
     *  input. Read-only on the Sora surface + disabled keys. */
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

    /** Refresh localized editor chrome without replacing the document. */
    void applyLanguage() {
        if (nodeEditor != null) nodeEditor.applyLanguage();
        filesMenuButton.setContentDescription(activity.getString(R.string.cl_open_files));
        emptyTitle.setText(activity.getString(R.string.cl_empty_open));
        emptyHint.setText(activity.getString(verticalTabsLayout
            ? R.string.cl_empty_hint : R.string.cl_empty_hint_horizontal));
        if (nodeEditor != null) nodeEditor.applyLanguage();
        renderTabStrip();
    }

    void applyAppearance() {
        if (nodeEditor != null) nodeEditor.applyAppearance();
        view.setBackground(box(Workspace.COLOR_PANEL, 0, false));
        filesMenuButton.setTextColor(Workspace.COLOR_TEXT);
        filesMenuButton.setBackground(box(Workspace.COLOR_FIELD, 10, false));
        title.setTextColor(Workspace.COLOR_TEXT);
        tabsScroller.setBackgroundColor(Workspace.isLightTheme()
            ? Workspace.COLOR_FIELD : Workspace.SHEET_CONTROL_TOP);
        headerDivider.setBackgroundColor(Workspace.COLOR_BORDER);
        emptyTitle.setTextColor(Workspace.COLOR_TEXT);
        emptyHint.setTextColor(Workspace.COLOR_MUTED);
        styleTools();
        // v1.4.3 restore: find bar + extra keys follow the live palette.
        if (findBar != null) findBar.setBackgroundColor(Workspace.SHEET_CONTROL_TOP);
        if (findField != null) {
            findField.setTextColor(Workspace.COLOR_TEXT);
            findField.setHintTextColor(Workspace.COLOR_MUTED);
            findField.setBackgroundColor(Workspace.SHEET_PANEL_TOP);
        }
        if (findCount != null) findCount.setTextColor(Workspace.COLOR_MUTED);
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

    // ------------------------------------------------ adaptive tools row

    /** Workspace wires the mode and find/replace actions here. */
    void setTools(Tools listener) {
        this.tools = listener;
    }

    /** Highlights CODE / NODES / FORGE so the row always shows the live mode. */
    void setActiveMode(int mode) {
        activeMode = mode;
        styleTools();
    }

    private TextView modeButton(String label, int mode) {
        TextView button = new TextView(activity);
        button.setText(label);
        button.setTextSize(9);
        button.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(10), 0, dp(10), 0);
        HorizonsKit.hudPress(button);
        button.setOnClickListener(v -> {
            if (tools != null) tools.onMode(mode);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -1);
        params.rightMargin = dp(4);
        toolsRow.addView(button, params);
        return button;
    }

    private TextView toolButton(String label, Runnable action) {
        TextView button = new TextView(activity);
        button.setText(label);
        button.setTextSize(9);
        button.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(10), 0, dp(10), 0);
        HorizonsKit.hudPress(button);
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -1);
        params.leftMargin = dp(4);
        toolsRow.addView(button, params);
        return button;
    }

    /** Re-paints the row for the active mode and the current theme. */
    private void styleTools() {
        styleMode(modeCodeButton, activeMode == MODE_CODE);
        styleMode(modeNodesButton, activeMode == MODE_NODES);
        styleTool(toolSearchButton);
        styleTool(toolReplaceButton);
        styleDiagChip();
        if (toolsScroller != null) {
            toolsScroller.setBackgroundColor(Workspace.isLightTheme()
                ? Workspace.COLOR_FIELD : Workspace.SHEET_CONTROL_TOP);
        }
    }

    private void styleMode(TextView button, boolean active) {
        if (button == null) return;
        button.setTextColor(active ? Workspace.actionText(Workspace.COLOR_FOLDER)
            : Workspace.COLOR_MUTED);
        button.setBackground(box(active ? Workspace.actionBackground(Workspace.COLOR_FOLDER)
            : Workspace.COLOR_FIELD, 8, false));
    }

    private void styleTool(TextView button) {
        if (button == null) return;
        button.setTextColor(Workspace.COLOR_TEXT);
        button.setBackground(box(Workspace.COLOR_FIELD, 8, false));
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
            // Portrait: keep the title narrow so save/run/close always fit;
            // long names marquee instead of pushing the buttons off-screen.
            title.setMaxWidth(dp(116));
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
        // With nothing open the row shows NODES only — v1.7.1 hid the whole
        // row, so "there is no button for the node unless I open a .lua" was
        // literally true and NODES had no entry point. NODES with no file now
        // offers to create a node script, so the button must stay reachable.
        toolsScroller.setVisibility(View.VISIBLE);
        modeCodeButton.setVisibility(noFile ? View.GONE : View.VISIBLE);
        toolSearchButton.setVisibility(noFile ? View.GONE : View.VISIBLE);
        toolReplaceButton.setVisibility(noFile ? View.GONE : View.VISIBLE);
        if (diagChip != null) diagChip.setVisibility(noFile ? View.GONE : View.VISIBLE);
        if (noFile) title.setText("Horizon-Lite");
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
        // A tab switch while the node canvas is showing must leave canvas mode:
        // otherwise the stale graph stays visible over the newly opened file.
        exitNodeModeForSwitch();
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
        updateNodeOwnedState();
        scheduleLuaDiagnostics();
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
        // A faixa de abas existe no vertical e no horizontal, mas desaparece
        // inteiramente quando nenhum arquivo estiver aberto.
        tabsScroller.setVisibility(!openTabs.isEmpty()
            ? View.VISIBLE : View.GONE);
        tabsRow.removeAllViews();
        for (TabState tab : openTabs.values()) {
            String key = tab.file.getAbsolutePath();
            boolean active = file != null && file.getAbsolutePath().equals(key);
            boolean unsaved = active ? dirty : tab.dirty;
            LinearLayout cell = new LinearLayout(activity);
            cell.setGravity(Gravity.CENTER_VERTICAL);
            cell.setOrientation(LinearLayout.HORIZONTAL);
            cell.setPadding(dp(9), 0, dp(7), 0);
            cell.setBackground(box(active ? Workspace.COLOR_FIELD : Workspace.COLOR_PANEL,
                8, active));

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
            cell.addView(dirtyMark, new LinearLayout.LayoutParams(dp(12), dp(36)));
            TextView close = new TextView(activity);
            close.setText("\u00D7");
            close.setTextSize(21);
            close.setGravity(Gravity.CENTER);
            close.setTextColor(Workspace.COLOR_MUTED);
            close.setContentDescription(activity.getString(R.string.cl_close_file, tab.file.getName()));
            cell.addView(close, new LinearLayout.LayoutParams(dp(30), dp(36)));
            close.setOnClickListener(v -> closeTab(key));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
            lp.setMargins(0, 0, dp(6), 0);
            tabsRow.addView(cell, lp);
        }
    }

    /** Selecionar uma aba preserva texto nao salvo nas demais. */
    boolean open(File target) {
        if (target == null) return false;
        // A tapped .node file is a node diagram request, never a text tab:
        // the v1.7.1 build opened it as a blank text tab and users read that
        // as "the node editor is broken". Route it to the diagram flow.
        if (target.getName().toLowerCase(Locale.ROOT).endsWith(".node")) {
            openDiagramFile(target);
            return true;
        }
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
        exitNodeModeForSwitch();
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
        updateNodeOwnedState();
        runLuaDiagnostics();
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

    /** O X do rodape fecha a aba atual. */
    boolean close() {
        if (file == null) return true;
        return closeTab(file.getAbsolutePath());
    }

    boolean hasUnsavedTabs() {
        if (dirty) return true;
        for (TabState tab : openTabs.values()) {
            if (tab.dirty) return true;
        }
        return false;
    }

    /**
     * v1.0.2 Patch 2 (re-applied post-merge): flush ALL dirty tabs without
     * dialogs — called when the app leaves the foreground so the auto-save
     * throttle can never hold unsaved edits hostage. The active tab keeps
     * its in-memory state; only disk gets updated, mirroring the upstream
     * CodeLove v1.0.3 saveAllSilently contract.
     */
    void saveAllSilently() {
        snapshotActiveTab();
        for (Map.Entry<String, TabState> entry : openTabs.entrySet()) {
            TabState tab = entry.getValue();
            if (!tab.dirty || tab.text == null) continue;
            boolean ok;
            if (tab.storage != null) {
                ok = tab.storage.writeText(tab.file, tab.text);
            } else {
                ok = writeLocalAtomically(tab.file, tab.text);
            }
            if (ok) {
                tab.dirty = false;
                tab.original = tab.text;
                if (tab.file.equals(file != null ? file.getAbsolutePath() : null)) {
                    originalText = tab.text;
                    dirty = false;
                }
            }
        }
        renderTabStrip();
    }

    /** Atomic local write shared by saveAllSilently (temp file + rename). */
    private boolean writeLocalAtomically(File target, String text) {
        if (target == null) return false;
        File parent = target.getParentFile();
        File temp = new File(parent, target.getName() + ".tmp");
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
            if (!temp.renameTo(target)) {
                throw new IOException("Nao foi possivel substituir o arquivo original.");
            }
            return true;
        } catch (IOException e) {
            Log.w(TAG, "Falha ao salvar em segundo plano: " + target, e);
            return false;
        }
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
        // Saved text is committed: report the balance check immediately
        // instead of waiting for the debounce.
        runLuaDiagnostics();
        if (diagProblemLine > 0) {
            appendLogRaw("[lua] " + file.getName() + ":" + diagProblemLine + " — "
                + diagProblemMessage, Workspace.COLOR_DANGER);
        } else if (highlightLua) {
            appendLogRaw("[lua] " + file.getName() + ": structure OK",
                Workspace.COLOR_FOLDER);
        }
        listener.onSaved(file);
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

    /** Theme colors for any Sora surface (main editor + node code preview). */
    static io.github.rosemoe.sora.widget.schemes.EditorColorScheme createSoraColorScheme() {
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
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.SCROLL_BAR_THUMB,
            Workspace.isLightTheme() ? 0xFF777777 : 0xFFAAAAAA);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.SCROLL_BAR_THUMB_PRESSED,
            Workspace.isLightTheme() ? 0xFF555555 : 0xFFCCCCCC);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.SCROLL_BAR_TRACK,
            0x00000000);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.TEXT_ACTION_WINDOW_BACKGROUND,
            Workspace.COLOR_FIELD);
        soraColors.setColor(
            io.github.rosemoe.sora.widget.schemes.EditorColorScheme.TEXT_ACTION_WINDOW_ICON_COLOR,
            Workspace.isLightTheme() ? 0xFF596173 : 0xFFC9CEDA);
        return soraColors;
    }

    /** Updates the existing Sora instance without replacing its document or listeners. */
    void applySoraAppearance() {
        soraInput.setColorScheme(createSoraColorScheme());
        final int scrollNormalColor = Workspace.isLightTheme() ? 0xFF777777 : 0xFFAAAAAA;
        final int scrollPressedColor = Workspace.isLightTheme() ? 0xFF555555 : 0xFFCCCCCC;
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

    // ------------------------------------------------- find bar (v1.4.3 restore)

    /** Opens/toggles the in-file find bar (header SEARCH button). */
    void toggleFindBar() {
        if (findBar() == null) return;
        if (findBar.getVisibility() == View.VISIBLE) {
            closeFindBar();
        } else {
            findBar.setVisibility(View.VISIBLE);
            refreshFindMatches();
            if (findField != null) {
                findField.requestFocus();
                android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager)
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
        if (findField != null) findField.setText("");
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
                jumpToMatch(1); // enter → next match
                return true;
            }
            return false;
        });
        // Typing only re-scans and updates the counter. It must NOT select a
        // match: Sora's setSelectionRegion() calls requestFocus(), which
        // pulled the caret (and every following letter) into the editor.
        field.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                scheduleFindScan();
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

        findCaseButton = findButton("Aa", v -> {
            findCaseSensitive = !findCaseSensitive;
            findCaseButton.setTextColor(findCaseSensitive
                ? Workspace.SHEET_GOLD : Workspace.COLOR_MUTED);
            findQuery = "\u0000"; // force a re-scan with the new rule
            refreshFindMatches();
            refocusFindField();
        });
        findCaseButton.setTextSize(11);
        findCaseButton.setTextColor(Workspace.COLOR_MUTED);
        bar.addView(findCaseButton, new LinearLayout.LayoutParams(-2, -2));

        TextView prev = findButton("\u2191", v -> jumpToMatch(-1));
        bar.addView(prev, new LinearLayout.LayoutParams(-2, -2));
        TextView next = findButton("\u2193", v -> jumpToMatch(1));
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
     * Plain-text search over the open file. Case-insensitive, no regex
     * (safe for any input). Typing re-scans and refreshes the counter only;
     * Enter and the arrows jump to the next/previous match (wrapped). The
     * field keeps focus the whole time so a full word can be typed.
     */
    private void jumpToMatch(int step) {
        if (findField == null) return;
        refreshFindMatches();
        if (findMatches.isEmpty()) {
            if (findCount != null) findCount.setText("0");
            return;
        }
        findIndex += step;
        if (findIndex < 0) findIndex = findMatches.size() - 1;
        if (findIndex >= findMatches.size()) findIndex = 0;
        if (findCount != null) {
            findCount.setText((findIndex + 1) + "/" + findMatches.size());
        }
        int[] hit = findMatches.get(findIndex);
        // select the match via (line, column) pairs — the API sora exposes
        selectRange(hit[0], hit[1]);
        // Sora's setSelectionRegion() grabbed the focus; take it back so the
        // next letter still lands in the search field.
        refocusFindField();
    }

    /** Debounced re-scan while the user types in the find field. */
    private void scheduleFindScan() {
        if (findField == null) return;
        findField.removeCallbacks(findScanRunnable);
        findField.postDelayed(findScanRunnable, 140);
    }

    /** Recomputes matches for the typed query. Never moves the caret. */
    private void refreshFindMatches() {
        if (findField == null) return;
        String query = findField.getText().toString();
        if (!query.equals(findQuery)) {
            findQuery = query;
            findMatches = findMatches(query);
            findIndex = findMatches.isEmpty() ? -1 : 0;
        }
        if (findCount != null) {
            findCount.setText(findMatches.isEmpty() ? "0"
                : (findIndex + 1) + "/" + findMatches.size());
        }
    }

    /** Selects a character range in the Sora document (find bar + replace window). */
    void selectRange(int start, int end) {
        try {
            io.github.rosemoe.sora.text.CharPosition from =
                soraInput.getText().getIndexer().getCharPosition(start);
            io.github.rosemoe.sora.text.CharPosition to =
                soraInput.getText().getIndexer().getCharPosition(end);
            soraInput.setSelectionRegion(from.line, from.column, to.line, to.column);
        } catch (Exception ignored) {
        }
        // sora scrolls the caret into view on selection changes; the caret
        // IS the selected match, so that is the whole job.
    }

    /** Puts typing focus back on the search field after a programmatic jump. */
    private void refocusFindField() {
        if (findField == null) return;
        findField.post(() -> {
            if (findBar == null || findBar.getVisibility() != View.VISIBLE
                    || findField == null || findField.isFocused()) return;
            if (findField.requestFocus()) {
                android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager)
                    activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(findField, 0);
            }
        });
    }

    /** Match ranges for a query; used by the floating find & replace window. */
    java.util.ArrayList<int[]> matchesFor(String query, boolean caseSensitive) {
        return scanMatches(query, caseSensitive);
    }

    /** Full document text (for the floating find & replace window). */
    String documentText() {
        return soraInput.getText().toString();
    }

    /** Replaces one character range; Sora fires the content-change event. */
    void replaceRange(int start, int end, String replacement) {
        try {
            soraInput.getText().replace(start, end, replacement);
        } catch (Exception ignored) {
        }
    }

    /** Case-insensitive plain-text matches as {start, end} index pairs. */
    private java.util.ArrayList<int[]> findMatches(String query) {
        return scanMatches(query, findCaseSensitive);
    }

    /** Plain-text scan that keeps indices stable in every locale. */
    private java.util.ArrayList<int[]> scanMatches(
            String query, boolean caseSensitive) {
        java.util.ArrayList<int[]> out = new java.util.ArrayList<>();
        if (query == null || query.isEmpty()) return out;
        String text = soraInput.getText().toString();
        int n = text.length();
        int m = query.length();
        for (int i = 0; i + m <= n && out.size() < 2000; i++) {
            if (text.regionMatches(!caseSensitive, i, query, 0, m)) {
                out.add(new int[]{i, i + m});
                i += Math.max(1, m) - 1;
            }
        }
        return out;
    }

    // ------------------------------------------ node editor (CodeLove 1.4 port)

    /** The in-file find bar, created the first time SEARCH opens it. */
    private LinearLayout findBar() {
        if (findBar == null) {
            findBar = buildFindBar();
            findBar.setVisibility(View.GONE);
            findBar.setBackgroundColor(Workspace.SHEET_CONTROL_TOP);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            int index = headerDivider == null ? -1 : view.indexOfChild(headerDivider);
            if (index >= 0) view.addView(findBar, index, lp);
            else view.addView(findBar, lp);
        }
        return findBar;
    }

    /**
     * The node canvas, created on demand and inserted above the empty state so
     * the z-order matches the old eager layout.
     */
    private NodeEditorView nodeEditor(boolean create) {
        if (nodeEditor == null && create) {
            nodeEditor = new NodeEditorView(activity, this::renderTabStrip, this::saveNodeDiagram);
            nodeEditor.setVisibility(View.GONE);
            int index = emptyState == null ? -1 : view.indexOfChild(emptyState);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            if (index >= 0) view.addView(nodeEditor, index, lp);
            else view.addView(nodeEditor, lp);
        }
        return nodeEditor;
    }

    /** Workspace supplies the project storage for the active project. */
    void setNodeStorageSource(NodeStorageSource source) {
        this.nodeStorageSource = source;
    }

    boolean isNodeMode() { return nodeMode; }

    /** Workspace entry (the "Node diagram" menu item): land on the canvas. */
    void openNodeMode() {
        if (!nodeMode) toggleNodeMode();
    }

    /** Switches between the text editor and the node canvas for this file. */
    void toggleNodeMode() {
        if (nodeEditor(true) == null) return;
        if (!nodeMode) {
            ProjectStorage storage = nodeStorageSource == null ? null : nodeStorageSource.storage();
            if (file == null) {
                // NODES with nothing open must still lead somewhere: reopen
                // the last diagram (or any existing one) and, failing that,
                // create a fresh node script right away — no dead end, no
                // "open a Lua file" notice.
                if (storage != null) openNodeHome(storage);
                else CodeLoveNotice.show(activity, R.string.cl_node_need_project);
                return;
            }
            if (storage == null) {
                CodeLoveNotice.show(activity, R.string.cl_node_need_project);
                return;
            }
            if (!file.getName().toLowerCase(Locale.ROOT).endsWith(".lua")) {
                // Diagrams only bind to Lua sources; a non-Lua tab would open a
                // dead canvas (graph stays null, no toolbar) — offer the flow
                // that works instead of the blank screen v1.7.1 showed.
                offerNewNodeFile(storage);
                return;
            }
            if ("conf.lua".equals(file.getName().toLowerCase(Locale.ROOT))) {
                // conf.lua holds settings, not a flow; a diagram there would
                // generate callbacks and break the configuration.
                CodeLoveNotice.show(activity, R.string.cl_node_conf_text);
                return;
            }
            try {
                // The node storage is created lazily and only knows the
                // project root; make it list the file's ancestors so the
                // document id (and thus recoveryTarget) resolves. Without
                // this the whole open failed with "document unavailable".
                if (storage.resolveOpenDocument(file) == null) {
                    try {
                        storage.list(file.getParentFile());
                    } catch (IOException learned) { }
                    if (storage.resolveOpenDocument(file) == null) {
                        CodeLoveNotice.show(activity, R.string.cl_node_need_file);
                        return;
                    }
                }
                String existing = storage.readNodeMetadata(file);
                boolean seeded = false;
                if (existing == null) {
                    // A diagram may only be created for a file that is still
                    // empty; otherwise the generated code would fight the
                    // source already written by hand. Offer a fresh visual
                    // Lua file instead of silently doing nothing.
                    if (!soraInput.getText().toString().trim().isEmpty()) {
                        offerNewNodeFile(storage);
                        return;
                    }
                    // A brand-new visual script starts from the runnable
                    // starter diagram (two event chains) — never a blank void.
                    seedNewDiagram(storage, file);
                    seeded = true;
                    nodeOwnedCache.add(file.getAbsolutePath());
                    nodePlainCache.remove(file.getAbsolutePath());
                }
                EditorRecoveryStore.Target target = storage.recoveryTarget(file);
                nodeStorage = storage;
                nodeMode = true;
                nodeEditor.setFile(file, target, storage, soraInput.getText().toString());
                soraInput.setVisibility(View.GONE);
                nodeEditor.setVisibility(View.VISIBLE);
                nodeEditor.requestFocus();
                nodeEditor.maybeShowGuide();
                rememberNodeScript(storage, file);
                if (seeded) CodeLoveNotice.success(activity, R.string.cl_node_starter_seeded);
            } catch (IOException | RuntimeException error) {
                Log.w(TAG, "Cannot open node editor", error);
                CodeLoveNotice.error(activity, R.string.cl_node_cleanup_failed);
            }
        } else {
            exitNodeModeForSwitch();
            soraInput.requestFocus();
        }
        setActiveMode(nodeMode ? MODE_NODES : MODE_CODE);
        updateNodeOwnedState();
        renderTabStrip();
    }

    /** Leaves canvas mode without touching tabs (tab switch / close / empty). */
    private void exitNodeModeForSwitch() {
        if (!nodeMode) return;
        // The text tab shows the saved file: save the diagram first so the
        // two views of the same file cannot disagree.
        try {
            flushActiveDiagram();
        } catch (RuntimeException error) {
            Log.w(TAG, "Diagram auto-save on switch failed", error);
        }
        nodeMode = false;
        if (nodeEditor != null) {
            nodeEditor.closeTransientEditors();
            nodeEditor.setVisibility(View.GONE);
        }
        soraInput.setVisibility(View.VISIBLE);
        setActiveMode(MODE_CODE);
    }

    /**
     * A tapped .node file opens the node canvas. The project's real diagrams
     * live in the hidden .codelove mirror; a user-made .node is treated as a
     * request to edit that script visually: bind it to a sibling .lua (a
     * main.lua.node taps straight into main.lua, a bare graph.node binds to
     * graph.lua) and, when the script does not exist yet, offer to create it.
     * A .node carrying a real diagram payload is migrated into the sidecar.
     */
    private void openDiagramFile(File nodeFile) {
        ProjectStorage storage = nodeStorageSource == null ? null : nodeStorageSource.storage();
        if (storage == null) {
            CodeLoveNotice.show(activity, R.string.cl_node_need_project);
            return;
        }
        File parent = nodeFile.getParentFile();
        // Real sidecars live in the hidden .codelove mirror of the project
        // tree; a sidecar tapped there must bind to the Lua it mirrors, not
        // offer to create a script inside the mirror.
        File root = storage.root();
        if (root != null && parent != null) {
            String mirrorPrefix = root.getAbsolutePath() + File.separator
                    + NodeGraphStore.DIRECTORY + File.separator;
            String parentPath = parent.getAbsolutePath() + File.separator;
            if (parentPath.startsWith(mirrorPrefix)) {
                String relative = parentPath.substring(mirrorPrefix.length());
                parent = relative.isEmpty() ? root : new File(root, relative);
            }
        }
        String name = nodeFile.getName();
        String base = name.substring(0, name.length() - ".node".length());
        if (!base.toLowerCase(Locale.ROOT).endsWith(".lua")) base = base + ".lua";
        final String scriptName = base;
        final File scriptParent = parent;
        File bound = new File(parent, base);
        try {
            storage.list(parent);
        } catch (IOException learned) { }
        boolean exists;
        try {
            exists = projectChildExists(storage, parent, base);
        } catch (IOException error) {
            exists = false;
        }
        if (!exists) {
            CodeLoveModal.confirm(activity,
                activity.getString(R.string.cl_node_open_diagram_title),
                activity.getString(R.string.cl_node_open_diagram_message, scriptName),
                activity.getString(R.string.cl_node_open_diagram_create),
                () -> createBoundLuaAndOpen(storage, scriptParent, scriptName, nodeFile), null);
            return;
        }
        if (!open(bound)) {
            CodeLoveNotice.error(activity, R.string.cl_file_unopenable);
            return;
        }
        migrateNodePayload(storage, bound, nodeFile);
        if (!nodeMode) toggleNodeMode();
    }

    /** Creates the Lua script a bare .node file stands for, then opens the canvas. */
    private void createBoundLuaAndOpen(ProjectStorage storage, File parent, String base, File nodeFile) {
        try {
            storage.createNodeFile(parent, base);
            // The editor reads through its own tab storage (a DirectSafStorage
            // for SAF projects): make it learn the new document before open().
            // v1.8.0 cast the ProjectStorage here — the two classes are
            // siblings, so CI rejected it and the build never shipped.
            if (this.storage instanceof DirectSafStorage) ((DirectSafStorage) this.storage).list(parent);
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "Cannot create node script", error);
            CodeLoveNotice.error(activity, R.string.cl_node_create_failed);
            return;
        }
        File bound = new File(parent, base);
        migrateNodePayload(storage, bound, nodeFile);
        if (!open(bound)) {
            CodeLoveNotice.error(activity, R.string.cl_file_unopenable);
            return;
        }
        if (!nodeMode) toggleNodeMode();
    }

    /** Best effort: adopt a real diagram payload typed into the tapped .node. */
    private void migrateNodePayload(ProjectStorage storage, File bound, File nodeFile) {
        try {
            if (storage.readNodeMetadata(bound) != null) return;
            String raw = null;
            try {
                raw = storage.contains(nodeFile)
                    ? storage.readText(nodeFile, MAX_BYTES) : readText(nodeFile);
            } catch (IOException unreadable) {
                return;
            }
            if (raw == null || raw.trim().isEmpty()) return;
            if (NodeGraphStore.decode(raw) == null) return;
            File metadata = storage.nodeMetadata(bound, false, true);
            if (metadata != null) storage.writeText(metadata, raw);
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "Node payload migration skipped", error);
        }
    }

    /**
     * NODES with no file open: reopen the diagram used last in this project,
     * else any existing diagram, else create a fresh visual script (starter
     * diagram included) in the project root and open the canvas on it.
     */
    private void openNodeHome(ProjectStorage storage) {
        File root = storage.root();
        if (root == null) {
            CodeLoveNotice.show(activity, R.string.cl_node_need_project);
            return;
        }
        File last = rememberedNodeScript(storage);
        if (last != null && openKnownFile(last)) {
            if (!nodeMode) toggleNodeMode();
            return;
        }
        File existing = findNodeScript(storage, root, 0);
        if (existing != null && openKnownFile(existing)) {
            if (!nodeMode) toggleNodeMode();
            return;
        }
        createScriptAndOpen(storage, root);
    }

    /** Opens a file the tab storage may not have listed yet (SAF subfolders). */
    private boolean openKnownFile(File target) {
        ProjectStorage project = nodeStorageSource == null ? null : nodeStorageSource.storage();
        if (project == null || target.getParentFile() == null) return false;
        try {
            if (this.storage instanceof DirectSafStorage)
                ((DirectSafStorage) this.storage).list(target.getParentFile());
            else project.list(target.getParentFile());
        } catch (IOException | RuntimeException learned) { }
        return open(target);
    }

    /** First diagram source in a folder (then its subfolders, two levels). */
    private File findNodeScript(ProjectStorage storage, File folder, int depth) {
        try {
            java.util.TreeSet<String> names = new java.util.TreeSet<>(storage.nodeDiagramNames(folder));
            if (!names.isEmpty()) return new File(folder, names.first());
            if (depth >= 2) return null;
            for (ProjectStorage.Entry entry : storage.list(folder)) {
                if (!entry.directory || entry.name.startsWith(".") || entry.name.equals("lib")) continue;
                File found = findNodeScript(storage, entry.file, depth + 1);
                if (found != null) return found;
            }
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "Cannot look for node scripts", error);
        }
        return null;
    }

    private static final String NODE_LAST_PREF = "node_last_script";

    private void rememberNodeScript(ProjectStorage storage, File file) {
        try {
            android.content.SharedPreferences prefs = activity
                    .getSharedPreferences("codelove", android.content.Context.MODE_PRIVATE);
            prefs.edit().putString(NODE_LAST_PREF, storage.rootIdentity() + "|" + file.getAbsolutePath())
                    .apply();
        } catch (RuntimeException ignored) {
        }
    }

    private File rememberedNodeScript(ProjectStorage storage) {
        try {
            android.content.SharedPreferences prefs = activity
                    .getSharedPreferences("codelove", android.content.Context.MODE_PRIVATE);
            String value = prefs.getString(NODE_LAST_PREF, null);
            if (value == null) return null;
            int split = value.indexOf('|');
            if (split < 0 || !value.substring(0, split).equals(storage.rootIdentity())) return null;
            File candidate = new File(value.substring(split + 1));
            return candidate;
        } catch (RuntimeException error) {
            return null;
        }
    }

    /**
     * A brand-new visual script starts from the starter diagram: the diagram
     * sidecar and the generated Lua are written together so CODE and NODES
     * agree from the first second (no "source differs" conflict).
     */
    private void seedNewDiagram(ProjectStorage storage, File file) {
        try {
            NodeGraph starter = NodeGraph.starter();
            File metadata = storage.nodeMetadata(file, false, true);
            if (metadata == null || !storage.writeText(metadata, NodeGraphStore.encode(starter))
                    || !storage.writeText(file, starter.preview().code)) {
                throw new IOException("Starter diagram write failed");
            }
            reloadNodeDocument();
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "Cannot seed starter diagram", error);
            CodeLoveNotice.show(activity, R.string.cl_node_cleanup_failed);
        }
    }

    /** Creates a fresh visual script in {@code root} and opens the canvas on it. */
    private void createScriptAndOpen(ProjectStorage storage, File root) {
        String base = "untitled-nodes.lua";
        int index = 1;
        try {
            while (projectChildExists(storage, root, base)) {
                base = "untitled-nodes" + (++index) + ".lua";
            }
        } catch (IOException error) {
            Log.w(TAG, "Cannot scan project for new script name", error);
        }
        try {
            File created = storage.createNodeFile(root, base).file;
            if (this.storage instanceof DirectSafStorage) ((DirectSafStorage) this.storage).list(root);
            if (!open(created)) {
                CodeLoveNotice.error(activity, R.string.cl_file_unopenable);
                return;
            }
            if (!nodeMode) toggleNodeMode();
            CodeLoveNotice.show(activity, activity.getString(R.string.cl_node_created, base));
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "Cannot create node script", error);
            CodeLoveNotice.error(activity, R.string.cl_node_create_failed);
        }
    }

    /** Offers to create a fresh visual Lua file with its own diagram. */
    private void offerNewNodeFile(ProjectStorage storage) {
        CodeLoveModal.confirm(activity, "No diagram for this file",
            "This file was written by hand. Create a new visual Lua file "
                + "(empty, with a diagram) next to it and open it in the node editor?",
            "CREATE", () -> createNodeFileAndOpen(storage), null);
    }

    private void createNodeFileAndOpen(ProjectStorage storage) {
        if (file == null || storage == null) return;
        try {
            File parent = file.getParentFile();
            try {
                storage.resolveOpenDocument(file);
            } catch (IOException learned) { }
            String base = file.getName();
            if (base.toLowerCase(java.util.Locale.ROOT).endsWith(".lua")) {
                base = base.substring(0, base.length() - 4);
            }
            String name = base + "-nodes.lua";
            int index = 1;
            while (projectChildExists(storage, parent, name)) {
                name = base + "-nodes" + (++index) + ".lua";
            }
            File created = storage.createNodeFile(parent, name).file;
            if (this.storage instanceof DirectSafStorage) {
                // learn the new document so the editor can read it back
                ((DirectSafStorage) this.storage).list(parent);
            }
            open(created);
            toggleNodeMode();
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "Cannot create node file", error);
            CodeLoveNotice.error(activity, R.string.cl_node_cleanup_failed);
        }
    }

    private static boolean projectChildExists(ProjectStorage storage, File parent,
                                              String name) throws IOException {
        for (ProjectStorage.Entry entry : storage.list(parent)) {
            if (!entry.directory && entry.name.equals(name)) return true;
        }
        return false;
    }

    private TextView bannerButton(int label, boolean accent) {
        TextView button = new TextView(activity);
        button.setText(label);
        button.setTextSize(12);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(12), 0, dp(12), 0);
        button.setTextColor(accent ? Workspace.COLOR_ACCENT_TEXT : Workspace.COLOR_TEXT);
        button.setBackground(box(accent ? Workspace.COLOR_FOLDER : Workspace.COLOR_FIELD, 10, false));
        return button;
    }

    /** True when the Lua file currently owns a node diagram (cached per path). */
    private boolean ownsDiagram(File f) {
        if (f == null) return false;
        String key = f.getAbsolutePath();
        if (nodeOwnedCache.contains(key)) return true;
        if (nodePlainCache.contains(key)) return false;
        ProjectStorage project = nodeStorageSource == null ? null : nodeStorageSource.storage();
        boolean owned = false;
        if (project != null) {
            try {
                owned = project.readNodeMetadata(f) != null;
            } catch (IOException | RuntimeException error) {
                owned = false;
            }
        }
        (owned ? nodeOwnedCache : nodePlainCache).add(key);
        return owned;
    }

    /** Applies the read-only + banner policy for the active tab. Call after every tab/mode change. */
    private void updateNodeOwnedState() {
        boolean owned = file != null && ownsDiagram(file);
        boolean readOnly = owned && !nodeMode;
        if (soraInput.isEditable() == readOnly) soraInput.setEditable(!readOnly);
        if (readOnly) {
            viewBannerText.setText(R.string.cl_node_generated_banner);
            nodeBanner.setVisibility(View.VISIBLE);
        } else nodeBanner.setVisibility(View.GONE);
    }

    /** "Unlock as Lua": keep the code, drop the diagram. */
    private void unlockDiagram() {
        final File target = file;
        ProjectStorage project = nodeStorageSource == null ? null : nodeStorageSource.storage();
        if (target == null || project == null || nodeMode) return;
        if (dirty) {
            CodeLoveNotice.show(activity, R.string.cl_node_code_dirty);
            return;
        }
        if (nodeEditor != null && nodeEditor.hasDirtyGraphs()) {
            CodeLoveNotice.show(activity, R.string.cl_node_code_dirty);
            return;
        }
        CodeLoveModal.confirm(activity,
                activity.getString(R.string.cl_node_unlock_lua),
                activity.getString(R.string.cl_node_unlock_confirm),
                activity.getString(R.string.cl_node_unlock_lua), () -> {
            try {
                project.detachNodeMetadata(target);
            } catch (IOException | RuntimeException error) {
                Log.w(TAG, "Cannot unlock diagram", error);
                CodeLoveNotice.error(activity, R.string.cl_node_cleanup_failed);
                return;
            }
            nodeOwnedCache.remove(target.getAbsolutePath());
            nodePlainCache.add(target.getAbsolutePath());
            if (nodeEditor != null) {
                try {
                    nodeEditor.forgetCleanGraph(target, project.recoveryTarget(target));
                } catch (IOException | RuntimeException ignored) { }
            }
            updateNodeOwnedState();
            CodeLoveNotice.success(activity, R.string.cl_node_unlocked);
        }, () -> { });
    }

    /**
     * v1.11.1: saves a dirty diagram automatically. Run (preview) and leaving
     * NODES mode both call this, so the code that runs and the text you read
     * always match the canvas — the Save entry lives in the More menu and
     * hunting for it left previews running one edit behind.
     */
    void flushActiveDiagram() {
        if (nodeEditor == null || file == null || nodeStorage == null) return;
        NodeGraph graph = nodeEditor.currentGraph();
        if (graph == null || !nodeEditor.isCurrentGraph(graph) || !graph.isDirty()) return;
        NodeGraph.SourceBinding binding = nodeEditor.playbackBinding();
        if (binding == null || binding.metadata == null) return;
        nodeAutosaving = true;
        try {
            saveNodeDiagram(graph, binding.metadata);
        } finally {
            nodeAutosaving = false;
        }
    }

    /** Set while flushActiveDiagram() runs, so the save notice is skipped. */
    private boolean nodeAutosaving;

    /** Writes the generated Lua plus its diagram metadata, then reloads. */
    private void saveNodeDiagram(NodeGraph graph, String previousMetadata) {
        if (!nodeMode || file == null || nodeStorage == null || nodeEditor == null
                || !nodeEditor.isCurrentGraph(graph) || previousMetadata == null
                || nodeEditor.hasSourceConflict()) return;
        if (dirty) {
            CodeLoveNotice.show(activity, R.string.cl_node_code_dirty);
            return;
        }
        try {
            NodeGraph.Preview preview = graph.preview();
            if (preview.invalidDeltaScope) {
                if (preview.scopeKind == NodeGraph.Kind.FUNCTION) {
                    CodeLoveNotice.show(activity, R.string.cl_node_function_name_invalid);
                    return;
                }
                CodeLoveNotice.show(activity, preview.scopeKind == NodeGraph.Kind.LOOP_INDEX
                        ? R.string.cl_node_loop_scope : preview.scopeKind != null && preview.scopeKind != NodeGraph.Kind.UPDATE
                        ? R.string.cl_node_scope_value : R.string.cl_node_delta_scope);
                return;
            }
            String metadata = NodeGraphStore.encode(graph);
            if (preview.tooLarge || preview.code.getBytes(
                    java.nio.charset.StandardCharsets.UTF_8).length > MAX_BYTES) {
                CodeLoveNotice.show(activity, R.string.cl_node_code_too_large);
                return;
            }
            File sidecar = nodeStorage.nodeMetadata(file, false, true);
            if (sidecar == null || !nodeStorage.writeText(file, preview.code)
                    || !nodeStorage.writeText(sidecar, metadata)) {
                throw new IOException("Diagram save failed");
            }
            nodeOwnedCache.add(file.getAbsolutePath());
            nodePlainCache.remove(file.getAbsolutePath());
            reloadNodeDocument();
            updateNodeOwnedState();
            // v1.11.1: auto-saves are silent — the save chip already updates.
            if (!nodeAutosaving) CodeLoveNotice.success(activity, R.string.cl_node_saved);
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "Cannot save node diagram", error);
            CodeLoveNotice.error(activity, R.string.cl_node_cleanup_failed);
        }
    }

    /** Reloads the active tab from storage without marking it dirty. */
    private void reloadNodeDocument() {
        TabState tab = file == null ? null : openTabs.get(file.getAbsolutePath());
        if (tab == null) return;
        String text;
        try {
            text = storage != null ? storage.readText(file, MAX_BYTES) : readText(file);
        } catch (IOException error) {
            return;
        }
        if (text == null) return;
        loading = true;
        try {
            soraInput.setText(text);
        } finally {
            loading = false;
        }
        tab.text = text;
        tab.original = text;
        originalText = text;
        dirty = false;
        renderTabStrip();
    }

    // ------------------------------------------------ extra keys (v1.4.3 restore)

    /** Hooks the "run" key of the extra keys row. */
    void setRunAction(Runnable action) {
        runAction = action;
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

        // Caret arrows — move the typer, Termux style.
        key(row, "\u25C0", Workspace.COLOR_FOLDER, () -> moveCaret(-1));
        key(row, "\u25B6", Workspace.COLOR_FOLDER, () -> moveCaret(1));
        // Code punctuation.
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

    /** Moves the caret left/right one char (extra-keys arrows). */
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
        // The extra-keys row belongs to whichever field has focus: with the
        // find bar open, punctuation and letters keep building the query.
        if (findBar != null && findBar.getVisibility() == View.VISIBLE
                && findField != null && findField.isFocused()) {
            int a = Math.max(0, findField.getSelectionStart());
            int b = Math.max(a, findField.getSelectionEnd());
            findField.getText().replace(a, b, s);
            return;
        }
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
}
