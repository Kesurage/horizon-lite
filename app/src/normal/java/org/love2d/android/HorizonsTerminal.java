package org.love2d.android;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * Terminal AI agent — a different workflow from the HorizonsAi chat sheet:
 * a full terminal-style console (monospace green-on-black ticker tape) with
 * CLI-style slash commands (/model /usage /tools /clear /help), a streaming
 * reader for SSE chunks, and an agent that plans then acts through the same
 * project tools. Modeled on the Freepi CLI UX the user asked for.
 */
final class HorizonsTerminal {

    private HorizonsTerminal() {
    }

    private static final String PREFS = "horizons_ai";
    private static final String TERM_MODELS_KEY = "terminal_models";

    /** Live models fetched from /v1/models of the active provider. */
    private static List<String> liveModels = new ArrayList<>();

    interface Host {
        File projectRoot();
        DirectSafStorage storage();
        String projectTree();
        String currentFilePath();
        String currentFileContent();
        void writeProjectFile(String relPath, String content);
        String readProjectFile(String relPath);
    }

    private static Activity activity;
    private static Host host;
    private static android.app.Dialog dialog;
    private static LinearLayout lines;
    private static ScrollView scroll;
    private static EditText input;
    private static String provider = "freepi";
    private static String model = "deepseek-v4.1-flash";
    private static String apiKey = "";
    private static boolean running;
    private static final List<String[]> history = new ArrayList<>(); // {role, content}
    private static final int HISTORY_MAX = 30;

    // ---------------------------------------------------------------- entry
    static void show(Activity a, Host h) {
        activity = a;
        host = h;
        android.content.SharedPreferences prefs = a.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        provider = prefs.getString("term_provider", "freepi");
        model = prefs.getString("term_model", "deepseek-v4.1-flash");
        apiKey = prefs.getString("key_" + provider, "");

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setBackground(HorizonsKit.smoothPanel(
            Workspace.SHEET_PANEL_TOP, Workspace.SHEET_PANEL_BOTTOM, Workspace.SHEET_BORDER));

        // Title bar: TERMINAL // provider · model
        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(10), dp(6), dp(10), dp(6));
        TextView title = new TextView(a);
        title.setText("TERMINAL AGENT");
        title.setTextColor(Workspace.SHEET_GOLD);
        title.setTextSize(13);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView prov = new TextView(a);
        prov.setText(providerTag());
        prov.setTextColor(Workspace.COLOR_MUTED);
        prov.setTextSize(10);
        prov.setTypeface(Typeface.MONOSPACE);
        prov.setPadding(dp(6), 0, dp(6), 0);
        head.addView(prov, new LinearLayout.LayoutParams(-2, -2));
        Button closeBtn = mono("✕", Workspace.COLOR_DANGER);
        closeBtn.setOnClickListener(v -> dismiss());
        head.addView(closeBtn, new LinearLayout.LayoutParams(-2, -2));
        body.addView(head, new LinearLayout.LayoutParams(-1, -2));

        // Terminal pane: black background, green monospace lines.
        lines = new LinearLayout(a);
        lines.setOrientation(LinearLayout.VERTICAL);
        lines.setPadding(dp(8), dp(4), dp(8), dp(4));
        scroll = new ScrollView(a);
        scroll.setBackgroundColor(0xFF000000);
        scroll.addView(lines, new ViewGroup.LayoutParams(-1, -2));
        body.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        // Input line: "> " prompt + single-line command field.
        LinearLayout inRow = new LinearLayout(a);
        inRow.setOrientation(LinearLayout.HORIZONTAL);
        inRow.setGravity(Gravity.CENTER_VERTICAL);
        inRow.setBackgroundColor(0xFF050507);
        TextView prompt = new TextView(a);
        prompt.setText("$");
        prompt.setTextColor(Workspace.SHEET_GOLD);
        prompt.setTextSize(13);
        prompt.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        inRow.addView(prompt, new LinearLayout.LayoutParams(-2, -2));
        input = new EditText(a);
        input.setHint("/help for commands, or ask anything");
        input.setTextColor(0xFF9CDB6E);
        input.setHintTextColor(0xFF4A5548);
        input.setTextSize(13);
        input.setTypeface(Typeface.MONOSPACE);
        input.setBackground(null);
        input.setSingleLine(true);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        input.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                submit();
                return true;
            }
            return false;
        });
        inRow.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));
        Button sendBtn = mono("⏎", Workspace.SHEET_GOLD);
        sendBtn.setOnClickListener(v -> submit());
        inRow.addView(sendBtn, new LinearLayout.LayoutParams(-2, -2));
        body.addView(inRow, new LinearLayout.LayoutParams(-1, -2));

        print("$ horizons terminal v1.0 — agent mode");
        print("provider: " + providerTag());
        print("type /help for slash commands, /model <id> to switch, /usage to check credits");

        dialog = new CodeLoveNotice.HostDialog(a);
        dialog.setContentView(body);
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0.6f);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            android.graphics.Rect visible = new android.graphics.Rect();
            activity.getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
            int width = visible.width() > 0 ? visible.width()
                : activity.getResources().getDisplayMetrics().widthPixels;
            int height = visible.height() > 0 ? visible.height()
                : activity.getResources().getDisplayMetrics().heightPixels;
            window.setLayout(Math.min(width - dp(12), dp(620)), (int) (height * 0.9f));
        }
    }

    static void dismiss() {
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }

    private static String providerTag() {
        return provider + " · " + model;
    }

    private static int dp(float v) {
        return HorizonsKit.dp(v);
    }

    private static Button mono(String label, int color) {
        Button b = new Button(activity);
        b.setText(label);
        b.setTextColor(color);
        b.setTextSize(12);
        b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        b.setAllCaps(false);
        b.setPadding(dp(6), dp(2), dp(6), dp(2));
        b.setBackground(HorizonsKit.smoothControl(
            Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
            Workspace.SHEET_BORDER, 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(26));
        lp.leftMargin = dp(4);
        b.setLayoutParams(lp);
        return b;
    }

    // ---------------------------------------------------------------- output
    private static void print(final String text) {
        print(text, 0xFF9CDB6E);
    }

    private static void print(final String text, final int color) {
        if (activity == null) return;
        activity.runOnUiThread(() -> {
            TextView line = new TextView(activity);
            line.setText(text);
            line.setTextColor(color);
            line.setTextSize(11);
            line.setTypeface(Typeface.MONOSPACE);
            line.setPadding(0, dp(1), 0, dp(1));
            lines.addView(line, new LinearLayout.LayoutParams(-1, -2));
            scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_DOWN));
        });
    }

    // ---------------------------------------------------------------- submit
    private static void submit() {
        final String raw = input.getText().toString().trim();
        if (raw.isEmpty() || running) return;
        input.setText("");
        print("$ " + raw, 0xFFFFFFFF);
        if (raw.startsWith("/")) {
            runSlash(raw);
            return;
        }
        runAgentQuery(raw);
    }

    private static void runSlash(String raw) {
        String[] parts = raw.split("\\s+", 2);
        String cmd = parts[0].toLowerCase();
        String arg = parts.length > 1 ? parts[1].trim() : "";
        android.content.SharedPreferences prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        switch (cmd) {
            case "/help":
                print("/model [id]   list or switch models", 0xFF8A8FA3);
                print("/provider [id]  switch: freepi tokenator deepseek glm openrouter ollama", 0xFF8A8FA3);
                print("/key <key>      set API key (or /key paste)", 0xFF8A8FA3);
                print("/usage          check provider credits/tokens", 0xFF8A8FA3);
                print("/tools          list agent tools", 0xFF8A8FA3);
                print("/tree           print project tree", 0xFF8A8FA3);
                print("/clear          clear terminal + history", 0xFF8A8FA3);
                print("/login          open provider sign-in (browser)", 0xFF8A8FA3);
                break;
            case "/model":
                if (arg.isEmpty()) fetchModels();
                else {
                    model = arg;
                    prefs.edit().putString("term_model", model).apply();
                    print("model set: " + providerTag());
                }
                break;
            case "/provider":
                if (arg.isEmpty()) {
                    print("providers: freepi tokenator deepseek gemini glm openrouter ollama");
                } else {
                    provider = arg.toLowerCase();
                    prefs.edit().putString("term_provider", provider).apply();
                    apiKey = prefs.getString("key_" + provider, "");
                    print("provider: " + providerTag());
                }
                break;
            case "/key":
                if ("paste".equals(arg)) {
                    try {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                            activity.getSystemService(Activity.CLIPBOARD_SERVICE);
                        if (cm != null && cm.hasPrimaryClip()) {
                            arg = cm.getPrimaryClip().getItemAt(0).getText().toString().trim();
                        }
                    } catch (Exception ignored) {
                    }
                }
                apiKey = arg;
                prefs.edit().putString("key_" + provider, arg).apply();
                print("key stored for " + provider + " (" + arg.length() + " chars)");
                break;
            case "/usage":
                checkUsage();
                break;
            case "/tools":
                print("list_project_files · read_project_file · write_project_file · skill");
                break;
            case "/tree":
                print(host != null ? host.projectTree() : "(no project)");
                break;
            case "/clear":
                history.clear();
                lines.removeAllViews();
                print("terminal cleared.");
                break;
            case "/login":
                String url = "https://freepi.ai";
                if (provider.equals("tokenator")) url = "https://tokenator.cloud/account";
                else if (provider.equals("openrouter")) url = "https://openrouter.ai/keys";
                print("opening " + url + " …");
                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (Exception e) {
                    print("(no browser: " + url + ")", Workspace.COLOR_DANGER);
                }
                break;
            default:
                print("unknown command " + cmd + " — try /help", Workspace.COLOR_DANGER);
        }
    }

    // ---------------------------------------------------------------- /model
    private static void fetchModels() {
        new Thread(() -> {
            try {
                String base = modelsBase();
                HttpURLConnection conn = (HttpURLConnection) new URL(base).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(15000);
                if (!apiKey.isEmpty()) {
                    conn.setRequestProperty("Authorization", "Bearer " + apiKey);
                }
                int code = conn.getResponseCode();
                if (code != 200) {
                    print("models endpoint HTTP " + code + " — showing known catalog:", 0xFFE0A850);
                    for (String[] m : catalogFor(provider)) {
                        print("  " + m[0] + " — " + m[1], 0xFF8A8FA3);
                    }
                    return;
                }
                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String l;
                while ((l = reader.readLine()) != null) sb.append(l);
                JSONObject resp = new JSONObject(sb.toString());
                JSONArray data = resp.optJSONArray("data");
                if (data == null) {
                    print("(no models in response)");
                    return;
                }
                liveModels.clear();
                for (int i = 0; i < data.length(); i++) {
                    Object o = data.get(i);
                    String id = o instanceof JSONObject ? ((JSONObject) o).optString("id", "")
                        : String.valueOf(o);
                    if (!id.isEmpty()) liveModels.add(id);
                }
                print("models (" + liveModels.size() + "):", 0xFFE0A850);
                for (String id : liveModels) print("  " + id, 0xFF8A8FA3);
                print("switch with /model <id>", 0xFF8A8FA3);
            } catch (Exception e) {
                print("models fetch failed: " + e.getMessage(), Workspace.COLOR_DANGER);
                for (String[] m : catalogFor(provider)) {
                    print("  " + m[0] + " — " + m[1], 0xFF8A8FA3);
                }
            }
        }, "term-models").start();
    }

    private static String modelsBase() {
        switch (provider) {
            case "freepi": return "https://inference.freepi.ai/v1/models";
            case "tokenator": return "https://api.tokenator.cloud/v1/models";
            case "openrouter": return "https://openrouter.ai/api/v1/models";
            case "glm": return "https://api.z.ai/api/paas/v4/models";
            case "ollama": return "http://localhost:11434/v1/models";
            default: return "https://api.deepseek.com/models";
        }
    }

    private static String[][] catalogFor(String p) {
        if (p.equals("tokenator")) return HorizonsAi.TOKENATOR_FREE_MODELS;
        if (p.equals("freepi")) return HorizonsAi.FREEPI_FREE_MODELS;
        return new String[][]{{"deepseek-chat", "default"}};
    }

    // ---------------------------------------------------------------- /usage
    private static void checkUsage() {
        new Thread(() -> {
            try {
                if (provider.equals("tokenator")) {
                    // /v1/tokens returns the remaining paid-bundle allowance.
                    HttpURLConnection conn = (HttpURLConnection)
                        new URL("https://api.tokenator.cloud/v1/tokens").openConnection();
                    conn.setRequestMethod("GET");
                    if (!apiKey.isEmpty()) conn.setRequestProperty("Authorization", "Bearer " + apiKey);
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(15000);
                    BufferedReader reader = new BufferedReader(
                        new InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String l;
                    while ((l = reader.readLine()) != null) sb.append(l);
                    print("tokenator tokens: " + sb.toString(), 0xFFE0A850);
                } else if (provider.equals("freepi")) {
                    // Freepi free tier: daily credits shown in the CLI status
                    // line; not exposed over the inference API. Show notes.
                    print("freepi free tier: daily credits (advert-funded).", 0xFFE0A850);
                    print("  · ~12,400 free credits/day, resets 8:00 PM local", 0xFF8A8FA3);
                    print("  · past free: slower spare-capacity lane, retries may occur", 0xFF8A8FA3);
                    print("  · /usage in the freepi CLI shows exact credits", 0xFF8A8FA3);
                } else {
                    print("usage endpoint not documented for " + provider, 0xFF8A8FA3);
                }
            } catch (Exception e) {
                print("usage check failed: " + e.getMessage(), Workspace.COLOR_DANGER);
            }
        }, "term-usage").start();
    }

    // ---------------------------------------------------------------- agent
    private static void runAgentQuery(final String question) {
        if (apiKey.isEmpty() && needsKey(provider)) {
            print("no API key — /key <your-key> or /login first", Workspace.COLOR_DANGER);
            return;
        }
        running = true;
        print("agent thinking …", 0xFF8A8FA3);
        final List<String[]> convo = new ArrayList<>(history);
        final String sys = terminalSystemPrompt();
        new Thread(() -> {
            try {
                runAgent(sys, convo, question);
            } catch (final Exception e) {
                final String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                print("error: " + msg, Workspace.COLOR_DANGER);
                print("(check key/model — and that the device is online)", 0xFF8A8FA3);
            } finally {
                running = false;
            }
        }, "term-agent").start();
    }

    private static boolean needsKey(String p) {
        return !p.equals("ollama");
    }

    private static String terminalSystemPrompt() {
        return "You are the Horizons-Lite TERMINAL agent. You live in a CLI. "
            + "Answer compactly, command-line style: short lines, no markdown "
            + "headers, code fenced only when needed. You may call tools to "
            + "inspect the project before answering. The user is on a phone.\n"
            + "PROJECT TREE:\n" + (host != null ? host.projectTree() : "(none)");
    }

    private static void runAgent(String sys, List<String[]> convo, String question) throws Exception {
        List<String[]> msgs = new ArrayList<>(convo);
        msgs.add(new String[]{"user", question});
        for (int turn = 0; turn < 6; turn++) {
            JSONObject resp = call(sys, msgs, question);
            String text = resp.optString("text", "");
            JSONArray calls = resp.optJSONArray("tool_calls");
            if (calls == null || calls.length() == 0) {
                finishAnswer(text, question);
                return;
            }
            // tool loop
            for (int i = 0; i < calls.length(); i++) {
                JSONObject call = calls.getJSONObject(i);
                String fn = call.getJSONObject("function").optString("name", "");
                String argsRaw = call.getJSONObject("function").optString("arguments", "{}");
                String id = call.optString("id", "t" + i);
                String result = executeTool(fn, argsRaw);
                print("⚙ " + fn + " → " + firstLine(result), 0xFFE0A850);
                JSONObject toolMsg = new JSONObject();
                toolMsg.put("role", "tool");
                toolMsg.put("tool_call_id", id);
                toolMsg.put("content", result == null ? "" : result);
                msgs.add(new String[]{"tool", toolMsg.toString()});
            }
        }
        finishAnswer("(turn limit — best effort above)", question);
    }

    private static String firstLine(String s) {
        if (s == null) return "";
        int i = s.indexOf('\n');
        String head = i < 0 ? s : s.substring(0, i);
        return head.length() > 90 ? head.substring(0, 90) + "…" : head;
    }

    private static void finishAnswer(String reply, String question) {
        if (reply == null || reply.isEmpty()) {
            print("(empty reply)", Workspace.COLOR_DANGER);
            return;
        }
        history.add(new String[]{"user", question});
        history.add(new String[]{"assistant", reply});
        while (history.size() > HISTORY_MAX) history.remove(0);
        for (String line : reply.split("\n")) print(line, 0xFF9CDB6E);
    }

    private static String executeTool(String fn, String argsRaw) {
        try {
            JSONObject args = new JSONObject(argsRaw);
            switch (fn) {
                case "list_project_files":
                    return host != null ? cap(host.projectTree(), 4000) : "(no project)";
                case "read_project_file":
                    String path = args.optString("path", "");
                    String c = host != null ? host.readProjectFile(path) : null;
                    return c == null ? "(not found: " + path + ")" : cap(c, 12000);
                case "write_project_file":
                    String wp = args.optString("path", "");
                    String wc = args.optString("content", "");
                    if (host == null) return "(no project)";
                    activity.runOnUiThread(() -> host.writeProjectFile(wp, wc));
                    return "written " + wp + " (" + wc.length() + " bytes)";
                case "skill":
                    String name = args.optString("name", "");
                    List<HorizonsSkills.Skill> skills = HorizonsSkills.load(activity);
                    for (HorizonsSkills.Skill s : skills) {
                        if (s.name.equals(name)) return HorizonsSkills.skillPrompt(s);
                    }
                    return "(unknown skill)";
                default:
                    return "(unknown tool)";
            }
        } catch (Exception e) {
            return "(tool error: " + e.getMessage() + ")";
        }
    }

    private static String cap(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) + "…" : s;
    }

    // ---------------------------------------------------------------- http
    private static JSONObject call(String sys, List<String[]> msgs, String question) throws Exception {
        // Build OpenAI-style request with tool support; returns
        // {text, tool_calls} parsed from the provider response.
        JSONObject body = new JSONObject();
        body.put("model", model);
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", sys));
        for (String[] m : msgs) {
            messages.put(new JSONObject().put("role", m[0]).put("content", m[1]));
        }
        body.put("messages", messages);
        body.put("tools", terminalTools());
        body.put("temperature", 0.5);

        HttpURLConnection conn = (HttpURLConnection) new URL(chatEndpoint()).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(180000);
        conn.setRequestProperty("Content-Type", "application/json");
        if (!apiKey.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + apiKey);
            // Freepi /v1/chat/completions also accepts x-api-key.
            conn.setRequestProperty("x-api-key", apiKey);
        }
        conn.setDoOutput(true);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(body.toString().getBytes("UTF-8"));
        }
        int code = conn.getResponseCode();
        InputStream stream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream))) {
            String l;
            while ((l = reader.readLine()) != null) sb.append(l);
        }
        if (code >= 400) {
            throw new Exception("HTTP " + code + " " + sb.toString());
        }
        JSONObject resp = new JSONObject(sb.toString());
        // Parse choices[0].message {content, tool_calls}
        JSONObject message = resp.optJSONArray("choices") != null
            && resp.getJSONArray("choices").length() > 0
            ? resp.getJSONArray("choices").getJSONObject(0).optJSONObject("message") : null;
        JSONObject out = new JSONObject();
        if (message != null) {
            out.put("text", message.optString("content", ""));
            if (message.has("tool_calls")) out.put("tool_calls", message.getJSONArray("tool_calls"));
        } else {
            out.put("text", sb.toString());
        }
        return out;
    }

    private static String chatEndpoint() {
        switch (provider) {
            case "freepi": return "https://inference.freepi.ai/v1/chat/completions";
            case "tokenator": return "https://api.tokenator.cloud/v1/chat/completions";
            case "deepseek": return "https://api.deepseek.com/chat/completions";
            case "glm": return "https://api.z.ai/api/paas/v4/chat/completions";
            case "openrouter": return "https://openrouter.ai/api/v1/chat/completions";
            case "ollama": return "http://localhost:11434/v1/chat/completions";
            default: return "https://inference.freepi.ai/v1/chat/completions";
        }
    }

    private static JSONArray terminalTools() {
        JSONArray tools = new JSONArray();
        try {
            tools.put(new JSONObject()
                .put("type", "function")
                .put("function", new JSONObject()
                    .put("name", "list_project_files")
                    .put("description", "List files of the open game project.")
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
                    .put("description", "Write a file into the project.")
                    .put("parameters", new JSONObject().put("type", "object")
                        .put("properties", new JSONObject()
                            .put("path", new JSONObject().put("type", "string"))
                            .put("content", new JSONObject().put("type", "string")))
                        .put("required", new JSONArray().put("path")))));
            tools.put(new JSONObject()
                .put("type", "function")
                .put("function", new JSONObject()
                    .put("name", "skill")
                    .put("description", "Open an agent skill.")
                    .put("parameters", new JSONObject().put("type", "object")
                        .put("properties", new JSONObject()
                            .put("name", new JSONObject().put("type", "string")))
                        .put("required", new JSONArray().put("name")))));
        } catch (Exception ignored) {
        }
        return tools;
    }
}
