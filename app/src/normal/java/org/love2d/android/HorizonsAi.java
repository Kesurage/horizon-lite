package org.love2d.android;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Horizons-Lite AI assistant — BYOK (bring your own key).
 * Keys live only in this device's SharedPreferences and requests go straight
 * from the app to the chosen provider.
 *
 * The interface follows the Claude mobile layout: a tall sheet, a clean
 * message list with a welcome state, and a bottom composer with attach (+),
 * model pill and send. A collapsible settings row carries key/model/url.
 *
 * The DeepSeek-harness agent loop lets capable providers call tools —
 * list_project_files, read_project_file, write_project_file, skill —
 * before answering; skills follow the Anthropic Agent Skills format.
 */
final class HorizonsAi {
    private HorizonsAi() {}

    /** Bridges the assistant into the current project. Implemented by Workspace. */
    interface Host {
        File projectRoot();
        DirectSafStorage storage();
        String projectTree();
        String currentFilePath();
        String currentFileContent();
        void writeProjectFile(String relPath, String content);
        /** Reads a file inside the project; null when unreadable. */
        String readProjectFile(String relPath);
    }

    // ---------------------------------------------------------------- providers
    private static final String[] PROVIDER_IDS = {
        "deepseek", "gemini", "glm", "openrouter", "ollama", "custom",
        "tokenator", "freepi"
    };
    private static final String[] PROVIDER_NAMES = {
        "DeepSeek", "Gemini", "GLM (Z.ai)", "OpenRouter", "Ollama (local)", "Custom",
        "Tokenator", "Freepi"
    };
    private static final String[] PROVIDER_MODELS = {
        "deepseek-chat", "gemini-2.0-flash", "glm-4.7-flash", "meta-llama/llama-3.3-70b:free",
        "qwen2.5:7b", "gpt-3.5-turbo",
        // Tokenator free tier (tokenator.cloud/en/free-models): daily
        // allowances per model, strongest first.
        "free-claude-opus-5.5",
        // Freepi default (inference.freepi.ai); more via /model selector.
        "deepseek-v4.1-flash"
    };
    private static final boolean[] PROVIDER_NEEDS_KEY = { true, true, true, true, false, true, true, true };

    /** Harness capability flags per provider: tool loop support. */
    private static final boolean[] PROVIDER_TOOLS = { true, false, true, true, true, true, true, true };

    /** Tokenator free-model catalog (docs: tokenator.cloud/en/free-models).
     *  Order = strongest first. [id, label, daily allowance, req/day]. */
    static final String[][] TOKENATOR_FREE_MODELS = {
        { "free-claude-opus-5.5", "Claude Opus 5.5 · 1M ctx · 3.5M tok/day · 20 req/day", "3.5M tokens / 20 requests a day" },
        { "free-gpt-6.3-astra", "GPT-6.3 Astra · 1.05M ctx · 4M tok/day · 40 req/day", "4M tokens / 40 requests a day" },
        { "free-glm-5.3-flash", "GLM 5.3 Flash · 1M ctx · 4M tok/day · 60 req/day", "4M tokens / 60 requests a day" },
        { "free-gemini-4-hydrogen", "Gemini 4 Hydrogen · 1.05M ctx · 4M tok/day · 25 req/day", "4M tokens / 25 requests a day" },
        { "free-minimax-m4", "MiniMax M4 · 1M ctx · 4M tok/day · 40 req/day", "4M tokens / 40 requests a day" },
        { "free-gemini-4-neon", "Gemini 4 Neon · 1.05M ctx · 4M tok/day · 20 req/day", "4M tokens / 20 requests a day" },
    };

    /** Freepi free-model catalog (freepi.ai CLI /model list + docs). */
    static final String[][] FREEPI_FREE_MODELS = {
        { "deepseek-v4.1-flash", "DeepSeek V4.1 Flash · default · fast", "daily free credits (~12k), resets 8 PM" },
        { "deepseek-v4.1-flash-600tps", "DeepSeek V4.1 Flash 600tps · fastest", "daily free credits, 600 tok/s" },
        { "deepseek-v4-pro", "DeepSeek V4 Pro · strongest free coder", "daily free credits, slower lane" },
        { "glm-5.3-flash", "GLM 5.3 Flash · strong all-rounder", "daily free credits" },
        { "gemini-4-carbon", "Gemini 4 Carbon", "daily free credits" },
        { "gemini-4-hydrogen", "Gemini 4 Hydrogen · top reasoning", "daily free credits" },
        { "particle-1", "Particle-1 · Freepi house model", "daily free credits" },
        { "amazon-ergo", "Amazon Ergo", "daily free credits" },
    };

    private static final String PREFS = "horizons_ai";
    private static final String KEY_MODE = "mode";
    private static final String KEY_PROVIDER = "provider";
    private static final String KEY_LETHAL = "lethal";
    private static final int HISTORY_MAX = 24;
    private static final int AGENT_TURNS_MAX = 6;

    private static Activity activity;
    private static Host host;
    private static Dialog dialog;
    private static LinearLayout chatList;
    private static ScrollView chatScroll;
    private static LinearLayout emptyState;
    private static LinearLayout composer;
    private static EditText input;
    private static TextView status;
    private static Button modelPill;
    private static Button sendButton;
    private static LinearLayout settingsSheet;

    // settings fields (collapsible; model pill flow can reopen them)
    private static EditText keyField;
    private static EditText modelField;
    private static EditText urlField;
    private static CheckBox lethalBox;

    private static String provider = "deepseek";
    private static String mode = "talk";
    private static boolean running;
    private static final List<String[]> history = new ArrayList<>(); // {role, content}

    // ---------------------------------------------------------------- sheet
    static Dialog show(Activity a, Host h) {
        activity = a;
        host = h;
        android.content.SharedPreferences prefs = a.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        provider = prefs.getString(KEY_PROVIDER, "deepseek");
        mode = prefs.getString(KEY_MODE, "talk");
        HorizonsSkills.ensureBuiltins(a);

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(10), dp(10), dp(10), dp(8));
        body.setBackground(box(Workspace.COLOR_PANEL, 22, false));
        body.setClipToOutline(true);

        // header — skills (★), title, settings (⚙), close (✕)
        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(iconButton("★", v -> showSkillsManager()), dp(2));
        TextView title = text("Horizons AI", 17, Workspace.COLOR_TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, -2, 1f);
        titleLp.leftMargin = dp(6);
        head.addView(title, titleLp);
        head.addView(iconButton(mode.equals("build") ? "Ⓑ" : "Ⓣ", v ->
                setMode(mode.equals("talk") ? "build" : "talk")), dp(2));
        head.addView(iconButton("⚙", v -> toggleSettings()), dp(2));
        head.addView(iconButton("✕", v -> dismiss()), dp(2));
        body.addView(head);

        // settings sheet (key/model/url/full-access)
        settingsSheet = new LinearLayout(activity);
        settingsSheet.setOrientation(LinearLayout.VERTICAL);
        keyField = field("API key (" + providerLabel() + ")", true);
        settingsSheet.addView(keyField, rowParams());
        modelField = field("Model id (" + modelFor(provider) + ")", false);
        settingsSheet.addView(modelField, rowParams());
        urlField = field("Base URL (https://…/v1)", false);
        urlField.setVisibility(provider.equals("custom") ? View.VISIBLE : View.GONE);
        settingsSheet.addView(urlField, rowParams());
        lethalBox = new CheckBox(activity);
        lethalBox.setText("Full access — agent writes files without asking");
        lethalBox.setTextColor(Workspace.COLOR_MUTED);
        lethalBox.setTextSize(12);
        lethalBox.setChecked(prefs.getBoolean(KEY_LETHAL, false));
        settingsSheet.addView(lethalBox, rowParams());
        settingsSheet.setVisibility(View.GONE);
        body.addView(settingsSheet);

        // chat area
        chatList = new LinearLayout(activity);
        chatList.setOrientation(LinearLayout.VERTICAL);
        chatScroll = new ScrollView(activity);
        chatScroll.addView(chatList, new ViewGroup.LayoutParams(-1, -2));
        body.addView(chatScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        // welcome empty state (shown until the first message)
        emptyState = new LinearLayout(activity);
        emptyState.setOrientation(LinearLayout.VERTICAL);
        emptyState.setGravity(Gravity.CENTER_HORIZONTAL);
        emptyState.setPadding(0, dp(36), 0, dp(36));
        TextView mark = text("✶", 44, Workspace.COLOR_FOLDER);
        mark.setGravity(Gravity.CENTER);
        emptyState.addView(mark);
        TextView welcome = text("How can I help your game today?", 21, Workspace.COLOR_TEXT);
        welcome.setTypeface(Typeface.DEFAULT_BOLD);
        welcome.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(-1, -2);
        wLp.topMargin = dp(14);
        emptyState.addView(welcome, wLp);
        TextView sub = text("Talk explains — Build writes files into the project.",
                12, Workspace.COLOR_MUTED);
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
        sLp.topMargin = dp(8);
        emptyState.addView(sub, sLp);
        chatList.addView(emptyState);

        status = text("", 11, Workspace.COLOR_MUTED);
        body.addView(status, rowParams());

        // composer — attach (+), model pill, send (↑)
        composer = new LinearLayout(activity);
        composer.setOrientation(LinearLayout.VERTICAL);
        composer.setPadding(dp(14), dp(10), dp(14), dp(12));
        composer.setBackground(box(Workspace.COLOR_FIELD, 18, true));
        input = new EditText(activity);
        input.setHint("Ask anything…");
        input.setTextSize(15);
        input.setTextColor(Workspace.COLOR_TEXT);
        input.setHintTextColor(Workspace.COLOR_MUTED);
        input.setMaxLines(4);
        input.setBackground(null);
        input.setPadding(0, dp(2), 0, dp(8));
        composer.addView(input, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout rowIn = new LinearLayout(activity);
        rowIn.setOrientation(LinearLayout.HORIZONTAL);
        rowIn.setGravity(Gravity.BOTTOM);
        rowIn.addView(iconButton("+", v -> showAttachMenu()), dp(2));
        modelPill = smallButton(providerLabel(), Workspace.COLOR_FIELD);
        // Tap opens the real model picker (strongest free models first);
        // long-press still cycles providers quickly.
        modelPill.setOnClickListener(v -> showModelPicker());
        modelPill.setOnLongClickListener(v -> {
            cycleProvider();
            return true;
        });
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(-2, dp(34));
        pillLp.leftMargin = dp(4);
        rowIn.addView(modelPill, pillLp);
        TextView spacer = new TextView(activity);
        rowIn.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        sendButton = smallButton("↑", Workspace.COLOR_FOLDER);
        sendButton.setTextSize(16);
        sendButton.setBackground(circle(Workspace.COLOR_FOLDER));
        sendButton.setOnClickListener(v -> send());
        rowIn.addView(sendButton, dp(2));
        composer.addView(rowIn, new LinearLayout.LayoutParams(-1, -2));
        body.addView(composer, rowParams());

        restoreKey();

        dialog = new CodeLoveNotice.HostDialog(activity);
        dialog.setContentView(body);
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0.6f);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
            android.graphics.Rect visible = new android.graphics.Rect();
            activity.getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
            int width = visible.width() > 0 ? visible.width() : activity.getResources().getDisplayMetrics().widthPixels;
            int height = visible.height() > 0 ? visible.height() : activity.getResources().getDisplayMetrics().heightPixels;
            window.setLayout(Math.min(width - dp(16), dp(580)), (int) (height * 0.92f));
        }
        refreshProviderUi();
        return dialog;
    }

    static void dismiss() {
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }

    // ---------------------------------------------------------------- skills manager
    private static Dialog skillsDialog;

    private static void showSkillsManager() {
        List<HorizonsSkills.Skill> skills = HorizonsSkills.load(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(16), dp(16), dp(12));

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("AI skills", 18, Workspace.COLOR_TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        Button importZip = smallButton("Zip", Workspace.COLOR_FOLDER);
        importZip.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/zip");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivityForResult(intent, REQUEST_SKILL_ZIP);
        });
        head.addView(importZip, dp(2));
        Button importFolder = smallButton("Folder", Workspace.COLOR_LUA);
        importFolder.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivityForResult(intent, REQUEST_SKILL_TREE);
        });
        head.addView(importFolder, dp(2));
        body.addView(head);

        TextView hint = text("Claude Agent-Skills format: a folder with SKILL.md (name + "
                + "description); its body is injected as instructions. Enabled skills are "
                + "offered to the AI; it opens one with the skill tool.",
                11, Workspace.COLOR_MUTED);
        LinearLayout.LayoutParams hLp = rowParams();
        hLp.topMargin = dp(8);
        body.addView(hint, hLp);

        ScrollView list = new ScrollView(activity);
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        if (skills.isEmpty()) {
            TextView none = text("No skills installed yet. Import a zip or pick a folder "
                    + "with a SKILL.md inside.", 12, Workspace.COLOR_MUTED);
            none.setPadding(0, dp(12), 0, dp(12));
            rows.addView(none);
        }
        for (final HorizonsSkills.Skill s : skills) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            row.setBackground(box(Workspace.COLOR_FIELD, 10, false));
            LinearLayout info = new LinearLayout(activity);
            info.setOrientation(LinearLayout.VERTICAL);
            TextView name = text(s.name, 13, Workspace.COLOR_TEXT);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            info.addView(name);
            TextView desc = text(firstLine(s.description), 11, Workspace.COLOR_MUTED);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-1, -2);
            dLp.topMargin = dp(2);
            info.addView(desc, dLp);
            TextView kb = text(s.totalKb() + " KB · " + (s.enabled ? "on" : "off"),
                    10, Workspace.COLOR_MUTED);
            LinearLayout.LayoutParams kLp = new LinearLayout.LayoutParams(-1, -2);
            kLp.topMargin = dp(2);
            info.addView(kb, kLp);
            row.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));
            CheckBox on = new CheckBox(activity);
            on.setChecked(s.enabled);
            on.setOnCheckedChangeListener((btn, checked) ->
                    HorizonsSkills.setEnabled(activity, s.name, checked));
            row.addView(on, dp(2));
            Button del = smallButton("✕", Workspace.COLOR_DANGER);
            del.setOnClickListener(v -> {
                HorizonsSkills.delete(activity, s.name);
                dismissSkillsManager();
                showSkillsManager();
            });
            row.addView(del, dp(2));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
            rLp.topMargin = dp(6);
            rows.addView(row, rLp);
        }
        list.addView(rows, new ViewGroup.LayoutParams(-1, -2));
        LinearLayout.LayoutParams listLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        listLp.topMargin = dp(8);
        body.addView(list, listLp);

        Button done = smallButton("Done", Workspace.COLOR_FOLDER);
        done.setOnClickListener(v -> dismissSkillsManager());
        body.addView(done, rowParams());

        skillsDialog = new CodeLoveNotice.HostDialog(activity);
        skillsDialog.setContentView(body);
        skillsDialog.setCanceledOnTouchOutside(true);
        skillsDialog.show();
        Window w = skillsDialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(0.6f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            android.graphics.Rect visible = new android.graphics.Rect();
            activity.getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
            int width = visible.width() > 0 ? visible.width() : activity.getResources().getDisplayMetrics().widthPixels;
            int vh = visible.height() > 0 ? visible.height() : activity.getResources().getDisplayMetrics().heightPixels;
            w.setLayout(Math.min(width - dp(24), dp(520)), (int) (vh * 0.8f));
        }
    }

    private static void dismissSkillsManager() {
        if (skillsDialog != null && skillsDialog.isShowing()) skillsDialog.dismiss();
    }

    static final int REQUEST_SKILL_ZIP = 4120;
    static final int REQUEST_SKILL_TREE = 4121;

    /** Result hook wired from Workspace.handleActivityResult. */
    static boolean handleSkillImportResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQUEST_SKILL_ZIP && requestCode != REQUEST_SKILL_TREE) return false;
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        final Uri uri = data.getData();
        final Activity act = activity;
        new Thread(() -> {
            String message;
            if (requestCode == REQUEST_SKILL_ZIP) {
                try (java.io.InputStream in = act.getContentResolver().openInputStream(uri)) {
                    message = HorizonsSkills.importZip(act, in);
                } catch (Exception e) {
                    message = "cannot open zip";
                }
            } else {
                message = HorizonsSkills.importTree(act, uri);
            }
            final String note = message;
            act.runOnUiThread(() -> {
                Toast.makeText(act, note, Toast.LENGTH_LONG).show();
                dismissSkillsManager();
                showSkillsManager();
            });
        }, "skill-import").start();
        return true;
    }

    // ---------------------------------------------------------------- attach (+)
    private static void showAttachMenu() {
        final Dialog menu = new CodeLoveNotice.HostDialog(activity);
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(8), dp(6), dp(8), dp(6));
        card.setBackground(box(Workspace.COLOR_PANEL, 14, true));
        addItem(menu, card, "Attach current file to next message", () -> attachCurrentFile());
        addItem(menu, card, "Account & tokens (sign in / keys)", () -> showAccountLogin());
        addItem(menu, card, "Skills…", () -> showSkillsManager());
        addItem(menu, card, "Clear conversation", () -> {
            history.clear();
            chatList.removeAllViews();
            chatList.addView(emptyState);
            bubble("system", "Conversation cleared.");
        });
        addItem(menu, card, mode.equals("build") ? "Switch to Talk mode" : "Switch to Build mode",
                () -> setMode(mode.equals("talk") ? "build" : "talk"));
        menu.setContentView(card);
        menu.setCanceledOnTouchOutside(true);
        menu.show();
        Window w = menu.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(0.35f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
    }

    private static void addItem(Dialog menu, LinearLayout card, String label, Runnable action) {
        TextView item = new TextView(activity);
        item.setText(label);
        item.setTextSize(15);
        item.setTextColor(Workspace.COLOR_TEXT);
        item.setPadding(dp(16), 0, dp(16), 0);
        item.setOnClickListener(v -> {
            if (menu != null && menu.isShowing()) menu.dismiss();
            action.run();
        });
        card.addView(item, new LinearLayout.LayoutParams(-1, dp(44)));
    }

    private static void attachCurrentFile() {
        if (host == null) return;
        String path = host.currentFilePath();
        String content = host.currentFileContent();
        if (content == null) {
            bubble("system", "No file is open in the editor.");
            return;
        }
        history.add(new String[]{"user", "[Attached file " + path + "]\n" + content});
        bubble("user", "📎 attached " + path);
    }

    // ---------------------------------------------------------------- behavior
    private static void toggleSettings() {
        settingsSheet.setVisibility(settingsSheet.getVisibility() == View.VISIBLE
                ? View.GONE : View.VISIBLE);
    }

    private static void setMode(String m) {
        mode = m;
        prefs().edit().putString(KEY_MODE, m).apply();
        bubble("system", m.equals("build")
                ? "Build mode ON — I write files. Tools: list, read, write, skill."
                : "Talk mode ON — I explain; ask before writing.");
    }

    private static void cycleProvider() {
        int idx = index();
        provider = PROVIDER_IDS[(idx + 1) % PROVIDER_IDS.length];
        prefs().edit().putString(KEY_PROVIDER, provider).apply();
        refreshProviderUi();
        boolean tools = PROVIDER_TOOLS[index()];
        bubble("system", providerLabel() + (tools
                ? " — agent harness active (tools + skills)."
                : " — single-shot replies (no tool loop on this provider)."));
    }

    // ---------------------------------------------------------------- model selector
    /**
     * Real model picker (dropdown): provider-aware list with the strongest
     * free models first, plus a custom-id row. Replaces pill cycling.
     */
    private static void showModelPicker() {
        final Dialog menu = new CodeLoveNotice.HostDialog(activity);
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(8), dp(6), dp(8), dp(6));
        card.setBackground(box(Workspace.COLOR_PANEL, 14, true));

        TextView head = text(providerLabel() + " — choose a model", 14, Workspace.COLOR_TEXT);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setPadding(dp(12), dp(8), dp(12), dp(4));
        card.addView(head, new LinearLayout.LayoutParams(-1, -2));

        String current = modelField.getText().toString().trim();
        String[][] catalog = provider.equals("tokenator")
                ? TOKENATOR_FREE_MODELS
                : provider.equals("freepi") ? FREEPI_FREE_MODELS : null;
        if (catalog != null) {
            for (final String[] m : catalog) {
                final String id = m[0];
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(12), dp(8), dp(12), dp(8));
                boolean active = id.equals(current) || (current.isEmpty() && id.equals(modelFor(provider)));
                row.setBackground(box(active ? Workspace.COLOR_FIELD : Workspace.COLOR_PANEL, 8, active));
                TextView name = text(m[1], 13, active ? Workspace.COLOR_FOLDER : Workspace.COLOR_TEXT);
                name.setTypeface(Typeface.DEFAULT_BOLD, active ? Typeface.BOLD : Typeface.NORMAL);
                row.addView(name, new LinearLayout.LayoutParams(-1, -2));
                TextView note = text(m[2], 10, Workspace.COLOR_MUTED);
                LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(-1, -2);
                nLp.topMargin = dp(2);
                row.addView(note, nLp);
                row.setOnClickListener(v -> {
                    modelField.setText(id);
                    prefs().edit().putString("model_" + provider, id).apply();
                    menu.dismiss();
                    bubble("system", "Model set: " + id + "\n" + m[2]);
                });
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
                rLp.topMargin = dp(4);
                card.addView(row, rLp);
            }
        } else {
            // Generic providers: the editable field stays the source, but
            // offer the default plus a few common ids as quick picks.
            String[][] quick = provider.equals("deepseek")
                    ? new String[][]{{"deepseek-chat", "balanced default", "general coding"}, {"deepseek-reasoner", "stronger reasoning", "slower, deeper answers"}}
                    : provider.equals("glm")
                        ? new String[][]{{"glm-4.7-flash", "fast default", "general coding"}, {"glm-4.7", "stronger", "heavier tasks"}}
                        : provider.equals("gemini")
                            ? new String[][]{{"gemini-2.0-flash", "fast default", "general coding"}}
                            : new String[][]{{modelFor(provider), "default", "provider default"}};
            for (final String[] m : quick) {
                final String id = m[0];
                TextView row = text(id + "  ·  " + m[1], 13, Workspace.COLOR_TEXT);
                row.setPadding(dp(12), dp(10), dp(12), dp(10));
                row.setOnClickListener(v -> {
                    modelField.setText(id);
                    prefs().edit().putString("model_" + provider, id).apply();
                    menu.dismiss();
                });
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
                rLp.topMargin = dp(2);
                card.addView(row, rLp);
            }
            TextView custom = text("Type any model id in Settings ⚙", 10, Workspace.COLOR_MUTED);
            custom.setPadding(dp(12), dp(8), dp(12), dp(4));
            card.addView(custom, new LinearLayout.LayoutParams(-1, -2));
        }
        menu.setContentView(card);
        menu.setCanceledOnTouchOutside(true);
        menu.show();
        Window w = menu.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(0.35f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
    }

    // ---------------------------------------------------------------- account login
    /** Provider account sign-in links (browser) + saved-token management. */
    private static void showAccountLogin() {
        final Dialog menu = new CodeLoveNotice.HostDialog(activity);
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(8), dp(6), dp(8), dp(6));
        card.setBackground(box(Workspace.COLOR_PANEL, 14, true));

        TextView head = text("Account & tokens", 14, Workspace.COLOR_TEXT);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setPadding(dp(12), dp(8), dp(12), dp(4));
        card.addView(head, new LinearLayout.LayoutParams(-1, -2));

        addItem(menu, card, "Tokenator — sign in / get API key",
                () -> openUrl("https://tokenator.cloud/account"));
        addItem(menu, card, "Freepi — sign in (GitHub recommended)",
                () -> openUrl("https://freepi.ai"));
        addItem(menu, card, "Freepi — API dashboard",
                () -> openUrl("https://freepi.ai/dashboard/api"));
        addItem(menu, card, "OpenRouter — keys",
                () -> openUrl("https://openrouter.ai/keys"));
        addItem(menu, card, "Paste key from clipboard",
                () -> pasteKeyFromClipboard());
        TextView note = text("Keys are stored only on this device "
                + "(horizons_ai preferences) and sent solely to the chosen "
                + "provider's endpoint.", 10, Workspace.COLOR_MUTED);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(-1, -2);
        nLp.topMargin = dp(6);
        note.setPadding(dp(12), 0, dp(12), dp(8));
        card.addView(note, nLp);
        menu.setContentView(card);
        menu.setCanceledOnTouchOutside(true);
        menu.show();
        Window w = menu.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(0.35f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
    }

    private static void openUrl(String url) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            bubble("system", "No browser available:\n" + url);
        }
    }

    private static void pasteKeyFromClipboard() {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    activity.getSystemService(Activity.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return;
            String clip = cm.getPrimaryClip().getItemAt(0).getText().toString().trim();
            if (clip.isEmpty()) return;
            keyField.setText(clip);
            prefs().edit().putString("key_" + provider, clip).apply();
            bubble("system", "Key pasted for " + providerLabel() + " ("
                    + clip.length() + " chars).");
        } catch (Exception e) {
            bubble("system", "Clipboard unavailable.");
        }
    }

    private static void refreshProviderUi() {
        modelPill.setText(providerLabel());
        keyField.setHint(PROVIDER_NEEDS_KEY[index()] ? "API key (" + providerLabel() + ")" : "no key needed (local)");
        modelField.setHint("Model id (" + modelFor(provider) + ")");
        urlField.setVisibility(provider.equals("custom") ? View.VISIBLE : View.GONE);
        restoreKey();
    }

    private static int index() {
        for (int i = 0; i < PROVIDER_IDS.length; i++) {
            if (PROVIDER_IDS[i].equals(provider)) return i;
        }
        return 0;
    }

    private static String providerLabel() {
        return PROVIDER_NAMES[index()];
    }

    private static String modelFor(String p) {
        return PROVIDER_MODELS[index()];
    }

    private static android.content.SharedPreferences prefs() {
        return activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
    }

    private static void restoreKey() {
        String key = prefs().getString("key_" + provider, "");
        keyField.setText(key);
        String model = prefs().getString("model_" + provider, "");
        modelField.setText(model);
        String url = prefs().getString("url_" + provider, "");
        urlField.setText(url);
    }

    // ---------------------------------------------------------------- send / agent loop
    private static void send() {
        final String question = input.getText().toString().trim();
        if (question.isEmpty() || running) return;
        final String apiKey = keyField.getText().toString().trim();
        final String model = modelField.getText().toString().trim().isEmpty()
                ? modelFor(provider) : modelField.getText().toString().trim();
        final String customUrl = urlField.getText().toString().trim();
        final boolean lethal = lethalBox.isChecked();
        prefs().edit().putString("key_" + provider, apiKey)
                .putString("model_" + provider, modelField.getText().toString().trim())
                .putString("url_" + provider, customUrl)
                .putBoolean(KEY_LETHAL, lethal).apply();

        input.setText("");
        chatList.removeView(emptyState);
        bubble("user", question);
        running = true;
        sendButton.setEnabled(false);
        status.setText("thinking with " + providerLabel() + " …");

        final List<String[]> convo = new ArrayList<>(history);
        final boolean useTools = PROVIDER_TOOLS[index()];
        final String sys = buildSystemPrompt();
        new Thread(() -> {
            try {
                runAgent(sys, convo, question, apiKey, model, customUrl, lethal, useTools);
            } catch (final Exception e) {
                final String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                ui(() -> {
                    running = false;
                    sendButton.setEnabled(true);
                    status.setText("request failed");
                    bubble("system", "⚠ " + msg
                            + "\nCheck key/model — and that the device is online (or the local server is running).");
                });
            }
        }, "horizons-ai").start();
    }

    /**
     * Agent loop: asks the provider, executes tool calls, feeds results
     * back until a plain answer or the turn cap. Providers without tool
     * support get one straight completion.
     */
    private static void runAgent(String sys, List<String[]> convo, String question,
                                 String apiKey, String model, String customUrl,
                                 boolean lethal, boolean useTools) throws Exception {
        List<String[]> msgs = new ArrayList<>(convo);
        msgs.add(new String[]{"user", question});
        for (int turn = 0; turn < AGENT_TURNS_MAX; turn++) {
            JSONObject resp = callProvider(sys, msgs, apiKey, model, customUrl, useTools);
            final String text = extractText(resp);
            JSONArray toolCalls = extractToolCalls(resp);
            if (toolCalls == null || toolCalls.length() == 0) {
                finishAnswer(text, question, model, lethal);
                return;
            }
            // record the assistant's tool-call turn, then each result
            JSONObject assistantTurn = new JSONObject();
            try {
                assistantTurn.put("role", "assistant");
                assistantTurn.put("content", text == null ? "" : text);
                assistantTurn.put("tool_calls", toolCalls);
            } catch (Exception ignored) {
            }
            msgs.add(new String[]{"assistant", text == null ? "" : text});
            msgToolCalls.add(assistantTurn.toString());
            for (int i = 0; i < toolCalls.length(); i++) {
                JSONObject call = toolCalls.getJSONObject(i);
                final String id = call.optString("id", "t" + i);
                final String fn = call.getJSONObject("function").optString("name", "");
                final String argsRaw = call.getJSONObject("function").optString("arguments", "{}");
                String result = executeTool(fn, argsRaw, lethal);
                ui(() -> bubble("system", "⚙ " + fn + "\n" + firstLine(result)));
                msgs.add(new String[]{"tool", toolResultJson(id, result)});
            }
            status("tool results in — continuing…");
        }
        finishAnswer("(turn limit reached — here is my best so far)", question, model, lethal);
    }

    /** Serialized assistant tool_call turns for providers needing them inline. */
    private static final List<String> msgToolCalls = new ArrayList<>();

    private static String toolResultJson(String id, String result) {
        JSONObject o = new JSONObject();
        try {
            o.put("tool_call_id", id);
            o.put("content", result == null ? "" : result);
        } catch (Exception ignored) {
        }
        return o.toString();
    }

    /** Runs one tool; returns a compact result string for the model. */
    private static String executeTool(String fn, String argsRaw, boolean lethal) {
        try {
            JSONObject args = new JSONObject(argsRaw);
            switch (fn) {
                case "list_project_files": {
                    return host != null ? truncate(host.projectTree(), 4000) : "(no project)";
                }
                case "read_project_file": {
                    String path = args.optString("path", "");
                    String content = host != null ? host.readProjectFile(path) : null;
                    return content == null ? "(not found: " + path + ")" : truncate(content, 12000);
                }
                case "write_project_file": {
                    String path = args.optString("path", "");
                    String content = args.optString("content", "");
                    if (host == null) return "(no project)";
                    if (!lethal) {
                        pendingWrite = new String[]{path, content};
                        return "(write needs Full access — enable it or use a -- FILE: block)";
                    }
                    ui(() -> host.writeProjectFile(path, content));
                    return "written " + path + " (" + content.length() + " bytes)";
                }
                case "skill": {
                    String name = args.optString("name", "");
                    List<HorizonsSkills.Skill> skills = HorizonsSkills.load(activity);
                    for (HorizonsSkills.Skill s : skills) {
                        if (s.name.equals(name)) return HorizonsSkills.skillPrompt(s);
                    }
                    return "(unknown skill — available:\n" + HorizonsSkills.catalog(skills) + ")";
                }
                default:
                    return "(unknown tool " + fn + ")";
            }
        } catch (Exception e) {
            return "(tool error: " + e.getMessage() + ")";
        }
    }

    /** Last write proposed without full access — offered as an Apply button. */
    private static String[] pendingWrite;

    private static void finishAnswer(final String reply, String question, String model, boolean lethal) {
        if (reply == null || reply.isEmpty()) {
            ui(() -> {
                running = false;
                sendButton.setEnabled(true);
                status.setText("empty reply");
            });
            return;
        }
        history.add(new String[]{"user", question});
        history.add(new String[]{"assistant", reply});
        while (history.size() > HISTORY_MAX) history.remove(0);
        ui(() -> {
            running = false;
            sendButton.setEnabled(true);
            status.setText("done — " + providerLabel() + " · " + model);
            bubble("assistant", reply);
            if (mode.equals("build")) handleBuildReply(reply, lethal);
        });
    }

    private static void handleBuildReply(String reply, boolean lethal) {
        List<String[]> blocks = parseFileBlocks(reply);
        if (blocks.isEmpty()) {
            if (pendingWrite != null && !lethal) {
                offerApply(pendingWrite[0], pendingWrite[1]);
                pendingWrite = null;
            }
            return;
        }
        StringBuilder list = new StringBuilder();
        for (String[] b : blocks) list.append("  ").append(b[0]).append("  (").append(b[1].length()).append(" b)\n");
        if (lethal && host != null) {
            for (String[] b : blocks) host.writeProjectFile(b[0], b[1]);
            bubble("system", "Full access: wrote " + blocks.size() + " file(s):\n" + list
                    + "Opened main file in the editor.");
        } else {
            bubble("system", "Proposed " + blocks.size() + " file(s):\n" + list);
            for (final String[] b : blocks) offerApply(b[0], b[1]);
        }
    }

    private static void offerApply(final String path, final String content) {
        Button apply = smallButton("Apply " + path, Workspace.COLOR_FOLDER);
        apply.setOnClickListener(v -> {
            if (host != null) host.writeProjectFile(path, content);
            apply.setEnabled(false);
            apply.setText("✓ " + path);
        });
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(6), dp(2), dp(6), dp(2));
        wrap.addView(apply, new LinearLayout.LayoutParams(-1, dp(34)));
        chatList.addView(wrap);
        chatScroll.post(() -> chatScroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    private static final java.util.regex.Pattern FILE_BLOCK =
            java.util.regex.Pattern.compile("--\\s*FILE:\\s*([^\\n]+)\\n");

    static List<String[]> parseFileBlocks(String reply) {
        List<String[]> out = new ArrayList<>();
        if (reply == null) return out;
        java.util.regex.Matcher m = FILE_BLOCK.matcher(reply);
        while (m.find()) {
            String path = m.group(1).trim();
            int start = m.end();
            int next = reply.indexOf("-- FILE:", start);
            int fence = reply.indexOf("```", start);
            int end = reply.length();
            if (next >= 0 && (fence < 0 || next < fence)) end = next;
            else if (fence >= 0) end = fence;
            String content = reply.substring(start, end);
            content = content.replaceAll("```[a-z]*\\n?", "").trim();
            if (!content.endsWith("\n")) content += "\n";
            if (path.contains("..")) continue; // stay inside the project
            out.add(new String[]{path, content + "\n"});
        }
        return out;
    }

    // ---------------------------------------------------------------- prompt
    private static String FRAMEWORK_DOC = String.join("\n",
        "HORIZONS-LITE ENGINE REFERENCE (LÖVE 11.5 on Android, LuaJIT 5.1 — avoid Lua 5.2+ only syntax)",
        "main.lua calls hz.boot{start=\"game.scenes.world\", seed=N}, hz.update(dt), hz.draw(), hz.keypressed/keyreleased, hz.pointer_down/up/move, hz.touch_*.",
        "lib/horizons exposes:",
        "- hz.Node: Godot-style node. Node.new(name); fields children/parent/active/dead. Override init(), ready(), process(dt), draw(), on_key(key), on_pointer_down/up/move(x,y,istouch). tree:add(child), tree:remove(child), node:kill().",
        "- Subclass: local E = setmetatable({}, {__index = hz.Node}); E.__index = E; function E.new(...) local self = Node.new(\"e\") setmetatable(self, E) ... end; return E. Scene requires it with require(\"game.entities.name\").",
        "- hz.scenes.define(\"game.scenes.name\", builder) in game/scenes/*.lua; builder returns root Node; hz.scenes.switch_to(\"game.scenes.x\") between scenes.",
        "- hz.make_world{seed=} chunked infinite world: fields tile_size 32, chunk_size 16, load_radius 2, day_time 0..1, day_count, overrides; :update(px,py) streams spawns via on_spawn(spawn{entity,x,y,key}) / on_despawn; :tile_at(wx,wy), :is_blocked (water), :mark_harvested(key), :serialize().",
        "- hz.Camera: follow(target,dt,speed), apply()/unset() around world drawing, to_world(sx,sy), shake(power,time).",
        "- hz.items: data/items/*.lua auto-registered {id,name,stack,color,food?}; hz.items.get(id).",
        "- hz.Inventory.new(slots): add(id,n) returns added, consume_selected(n), selected_item(), select(i), serialize/deserialize.",
        "- hz.input: actions from input/input_bindings.lua (move_up/down/left/right, action, eat, run, pause, slot_1..8): is_down(action), pressed(action).",
        "- hz.render: draw_tile, draw_chunk(chunk, world, painter), draw_ambient(day_time,w,h), draw_shadow(x,y,r), TILES colors.",
        "- hz.save.write{world=,inventory=,player=}, hz.save.read(), hz.save.clear().",
        "- hz.util: hash01(x,y,seed), noise01, clamp, lerp, distance, serialize/deserialize.",
        "Project layout (Defold-style): main.lua, conf.lua, game.project, game/entities/*, game/scenes/*, game/world/biomes.lua, game/ui/*, data/items/*, data/config/balance.lua, lib/horizons/*, input/input_bindings.lua.",
        "Entities stream in around the player from biome scatter rules; harvested keys persist via world overrides.",
        "Drawing is LÖVE 11 API: love.graphics.setColor(0-255), rectangle/circle/arc/line/polygon/points, print/printf, newFont/setFont; images only from uploaded assets via love.graphics.newImage(\"file.png\").",
        "Physics/audio/shaders are stubs — design without them.",
        "EXPORT TARGETS: Android (in-app APK/AAB, fully offline); Web (in-app love.js bundle — playable in any browser, works from the phone); PC Windows + Linux (export the .love, then the repo's game-cloud-build workflow wraps it with official LÖVE 11.5 binaries and returns an exe zip / AppImage zip); macOS and iOS are HELD (Apple toolchain cannot run on Android — needs a Mac or cloud CI with Xcode; explain the steps when asked).");

    private static String buildSystemPrompt() {
        String skills = HorizonsSkills.catalog(HorizonsSkills.load(activity));
        StringBuilder sb = new StringBuilder(FRAMEWORK_DOC);
        if (!skills.isEmpty()) {
            sb.append("\n\nAGENT SKILLS available via the skill tool (open one before working in its domain):\n");
            sb.append(skills);
        }
        if (PROVIDER_TOOLS[index()]) {
            sb.append("\nYou have tools: list_project_files, read_project_file, ");
            sb.append("write_project_file (only when the user enabled Full access), ");
            sb.append("skill(name) to load skill instructions. Use them before answering ");
            sb.append("code questions about the project.");
        }
        if (mode.equals("talk")) {
            sb.append("\n\nYou are the Horizons-Lite assistant. Answer concisely with real, complete Lua code in fenced blocks. The user is on a phone.");
        } else {
            sb.append("\n\nBUILD MODE: You modify the user's game project. For every file you create or change, output a fenced lua block that starts with a line '-- FILE: <relative/path.lua>' followed by the COMPLETE file content. Keep main.lua as the entry (it already calls hz.boot). Use only the project layout above; add new entities under game/entities, scenes under game/scenes, items under data/items, generation rules into game/world/biomes.lua. Explain briefly BEFORE the code what you are building and after the code what to try. No physics/audio/shaders.")
                    .append("\n\nPROJECT TREE:\n").append(host != null ? host.projectTree() : "(unknown)")
                    .append("\n\nCURRENT FILE ").append(host != null ? host.currentFilePath() : "").append(":\n")
                    .append(host != null && host.currentFileContent() != null ? host.currentFileContent() : "(none)");
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- http
    private static JSONObject callProvider(String sys, List<String[]> msgs,
                                            String apiKey, String model,
                                            String customUrl, boolean useTools) throws Exception {
        if (provider.equals("gemini")) return callGemini(sys, msgs, apiKey, model);
        return callOpenAiStyle(sys, msgs, apiKey, model, customUrl, useTools);
    }

    private static String endpointFor(String customUrl) {
        switch (provider) {
            case "deepseek": return "https://api.deepseek.com/chat/completions";
            case "glm": return "https://api.z.ai/api/paas/v4/chat/completions";
            case "openrouter": return "https://openrouter.ai/api/v1/chat/completions";
            case "ollama": return "http://localhost:11434/v1/chat/completions";
            // Tokenator (docs: tokenator.cloud/en/docs): OpenAI-compatible
            // entry point; free models don't spend the paid bundle.
            case "tokenator": return "https://api.tokenator.cloud/v1/chat/completions";
            // Freepi (docs: freepi.ai/docs/api): ad-supported free inference.
            case "freepi": return "https://inference.freepi.ai/v1/chat/completions";
            default: return customUrl; // custom provider: user supplies full endpoint
        }
    }

    /** Builds the OpenAI-style message array, replaying tool turns faithfully. */
    private static JSONArray buildMessages(String sys, List<String[]> msgs) {
        JSONArray messages = new JSONArray();
        try {
            messages.put(new JSONObject().put("role", "system").put("content", sys));
            int toolTurn = 0;
            for (String[] m : msgs) {
                if (m[0].equals("assistant") && toolTurn < msgToolCalls.size()
                        && msgToolCalls.get(toolTurn).contains("\"tool_calls\"")) {
                    messages.put(new JSONObject(msgToolCalls.get(toolTurn)));
                    toolTurn++;
                } else if (m[0].equals("tool")) {
                    messages.put(new JSONObject(m[1]));
                } else {
                    messages.put(new JSONObject().put("role", m[0]).put("content", m[1]));
                }
            }
        } catch (Exception ignored) {
        }
        return messages;
    }

    private static JSONArray toolDefs() {
        JSONArray tools = new JSONArray();
        try {
            tools.put(new JSONObject()
                    .put("type", "function")
                    .put("function", new JSONObject()
                            .put("name", "list_project_files")
                            .put("description", "List the files of the open game project tree.")
                            .put("parameters", new JSONObject().put("type", "object")
                                    .put("properties", new JSONObject()))));
            tools.put(new JSONObject()
                    .put("type", "function")
                    .put("function", new JSONObject()
                            .put("name", "read_project_file")
                            .put("description", "Read one file inside the project.")
                            .put("parameters", new JSONObject().put("type", "object")
                                    .put("properties", new JSONObject()
                                            .put("path", new JSONObject().put("type", "string")))
                                    .put("required", new JSONArray().put("path")))));
            tools.put(new JSONObject()
                    .put("type", "function")
                    .put("function", new JSONObject()
                            .put("name", "write_project_file")
                            .put("description", "Write a file into the project (Full access only).")
                            .put("parameters", new JSONObject().put("type", "object")
                                    .put("properties", new JSONObject()
                                            .put("path", new JSONObject().put("type", "string"))
                                            .put("content", new JSONObject().put("type", "string")))
                                    .put("required", new JSONArray().put("path")))));
            tools.put(new JSONObject()
                    .put("type", "function")
                    .put("function", new JSONObject()
                            .put("name", "skill")
                            .put("description", "Open an agent skill and return its instructions.")
                            .put("parameters", new JSONObject().put("type", "object")
                                    .put("properties", new JSONObject()
                                            .put("name", new JSONObject().put("type", "string")))
                                    .put("required", new JSONArray().put("name")))));
        } catch (Exception ignored) {
        }
        return tools;
    }

    private static JSONObject callOpenAiStyle(String sys, List<String[]> msgs,
                                              String apiKey, String model,
                                              String customUrl, boolean useTools) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", model);
        body.put("messages", buildMessages(sys, msgs));
        body.put("temperature", 0.6);
        if (useTools) body.put("tools", toolDefs());
        HttpURLConnection conn = open(endpointFor(customUrl));
        if (!apiKey.isEmpty()) conn.setRequestProperty("Authorization", "Bearer " + apiKey);
        return new JSONObject(postAndRead(conn, body));
    }

    private static JSONObject callGemini(String sys, List<String[]> msgs,
                                         String apiKey, String model) throws Exception {
        JSONObject body = new JSONObject();
        JSONObject sysPart = new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", sys)));
        body.put("system_instruction", sysPart);
        JSONArray contents = new JSONArray();
        for (String[] m : msgs) {
            contents.put(new JSONObject()
                    .put("role", m[0].equals("assistant") ? "model" : "user")
                    .put("parts", new JSONArray().put(new JSONObject().put("text", m[1]))));
        }
        body.put("contents", contents);

        String url = "https://generativelanguage.googleapis.com/v1beta/models/" + model
                + ":generateContent?key=" + apiKey;
        HttpURLConnection conn = open(url);
        return new JSONObject(postAndRead(conn, body));
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(180000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json");
        return conn;
    }

    private static String postAndRead(HttpURLConnection conn, JSONObject body) throws Exception {
        OutputStream os = conn.getOutputStream();
        os.write(body.toString().getBytes(StandardCharsets.UTF_8));
        os.close();
        int code = conn.getResponseCode();
        java.io.InputStream stream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        StringBuilder sb = new StringBuilder();
        if (stream != null) {
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) sb.append(line).append('\n');
            reader.close();
        }
        String raw = sb.toString();
        if (code >= 400) throw new Exception("HTTP " + code + ": " + raw.substring(0, Math.min(200, raw.length())));
        return raw;
    }

    /** Extracts assistant text from either provider's JSON. */
    private static String extractText(JSONObject json) {
        try {
            if (provider.equals("gemini")) {
                return json.getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
                        .getString("text");
            }
            JSONObject msg = json.getJSONArray("choices").getJSONObject(0).getJSONObject("message");
            return msg.optString("content", "");
        } catch (Exception e) {
            return "";
        }
    }

    /** Extracts OpenAI-style tool_calls (null on Gemini single-shot). */
    private static JSONArray extractToolCalls(JSONObject json) {
        if (provider.equals("gemini")) return null;
        try {
            JSONObject msg = json.getJSONArray("choices").getJSONObject(0).getJSONObject("message");
            return msg.optJSONArray("tool_calls");
        } catch (Exception e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- ui helpers
    private static void ui(Runnable r) {
        activity.runOnUiThread(r);
    }

    private static void status(String s) {
        ui(() -> status.setText(s));
    }

    private static String firstLine(String s) {
        if (s == null) return "";
        int nl = s.indexOf('\n');
        String line = nl < 0 ? s : s.substring(0, nl);
        return line.length() > 90 ? line.substring(0, 87) + "…" : line;
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "\n…(truncated)";
    }

    private static void bubble(String role, String content) {
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(-1, -2);
        wrapLp.topMargin = dp(8);
        TextView text = new TextView(activity);
        String label = role.equals("user") ? "you" : role.equals("assistant") ? "AI" : "·";
        text.setText(role.equals("system") ? content : label + "\n" + content);
        text.setTextSize(12.5f);
        text.setTextColor(role.equals("user") ? Workspace.COLOR_TEXT : Workspace.COLOR_MUTED);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-1, -2);
        if (role.equals("user")) bLp.leftMargin = dp(28);
        if (role.equals("assistant")) bLp.rightMargin = dp(28);
        text.setBackground(box(role.equals("user") ? Workspace.COLOR_FOLDER : Workspace.COLOR_FIELD, 12, role.equals("assistant")));
        text.setPadding(dp(12), dp(10), dp(12), dp(10));
        wrap.addView(text, bLp);
        chatList.addView(wrap, wrapLp);
        chatScroll.post(() -> chatScroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    private static Button iconButton(String glyph, View.OnClickListener l) {
        Button b = new Button(activity, null, 0);
        b.setText(glyph);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(Workspace.COLOR_TEXT);
        b.setBackground(circle(Workspace.COLOR_FIELD));
        b.setOnClickListener(l);
        return b;
    }

    private static Button smallButton(String label, int accent) {
        Button b = new Button(activity, null, 0);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Workspace.COLOR_TEXT);
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setBackground(box(accent, 10, false));
        return b;
    }

    private static EditText field(String hint, boolean password) {
        EditText f = new EditText(activity);
        f.setHint(hint);
        f.setTextSize(13);
        f.setTextColor(Workspace.COLOR_TEXT);
        f.setHintTextColor(Workspace.COLOR_MUTED);
        f.setSingleLine(true);
        if (password) {
            f.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        f.setBackground(box(Workspace.COLOR_FIELD, 10, true));
        f.setPadding(dp(12), dp(8), dp(12), dp(8));
        return f;
    }

    private static LinearLayout.LayoutParams rowParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        return lp;
    }

    private static TextView text(String value, int size, int color) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(size);
        return view;
    }

    private static GradientDrawable box(int color, int radius, boolean border) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        if (border) bg.setStroke(Math.max(1, dp(1)), Workspace.COLOR_BORDER);
        return bg;
    }

    private static GradientDrawable circle(int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setShape(GradientDrawable.OVAL);
        return bg;
    }

    private static int dp(float size) {
        return Math.round(size * activity.getResources().getDisplayMetrics().density);
    }
}
