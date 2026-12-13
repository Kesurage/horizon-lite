package org.love2d.android;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * In-app guide for the AI providers, terminal agent, assets studio and
 * dialogue editor — including the free-tier rate limits the user asked
 * to have documented in-app.
 */
final class HorizonsGuide {

    private HorizonsGuide() {
    }

    static void show(Activity a) {
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setBackground(HorizonsKit.smoothPanel(
            Workspace.SHEET_PANEL_TOP, Workspace.SHEET_PANEL_BOTTOM, Workspace.SHEET_BORDER));

        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(10), dp(6), dp(10), dp(6));
        TextView title = new TextView(a);
        title.setText("GUIDE");
        title.setTextColor(Workspace.SHEET_GOLD);
        title.setTextSize(13);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        Button close = new Button(a);
        close.setText("✕");
        close.setTextColor(Workspace.COLOR_DANGER);
        close.setTextSize(11);
        close.setAllCaps(false);
        close.setPadding(dp(8), dp(2), dp(8), dp(2));
        close.setBackground(HorizonsKit.smoothControl(
            Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
            Workspace.SHEET_BORDER, 8));
        close.setOnClickListener(v -> d.dismiss());
        head.addView(close, new LinearLayout.LayoutParams(-2, -2));
        body.addView(head, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(a);
        LinearLayout rows = new LinearLayout(a);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(12), dp(4), dp(12), dp(12));

        section(rows, "AI PANEL (chat agent)");
        para(rows, "Tap the ★/⚙ header to open settings: paste your API key, pick a model, "
            + "set a custom base URL. Tap the provider pill (bottom left) for the model "
            + "picker — the strongest free models are listed first. The + menu has "
            + "Account & tokens for sign-in links and pasting keys from clipboard. "
            + "Talk mode explains; Build mode writes -- FILE: blocks into your project "
            + "when you tap Apply (Full-access checkbox lets it write directly).");

        section(rows, "TERMINAL AGENT");
        para(rows, "A CLI-style agent that works differently from the chat panel: it lives "
            + "in a black terminal, answers in short command-line style, and has slash "
            + "commands: /model (list live models from the provider, or /model <id> to "
            + "switch), /provider <freepi|tokenator|deepseek|glm|openrouter|ollama>, "
            + "/key <key> (or /key paste), /usage (credits check), /tools, /tree, /clear, "
            + "/login (browser sign-in). It can call the same project tools "
            + "(list/read/write/skill) while answering.");

        section(rows, "TOKENATOR — FREE TIER");
        para(rows, "Base: https://api.tokenator.cloud/v1 · Bearer key from tokenator.cloud/account. "
            + "Six free models with separate daily allowances that renew daily and don't "
            + "spend your paid bundle:");
        bullet(rows, "free-claude-opus-5.5 — 3.5M tokens/day, 20 requests/day (strongest)");
        bullet(rows, "free-gpt-6.3-astra — 4M tokens/day, 40 requests/day");
        bullet(rows, "free-glm-5.3-flash — 4M tokens/day, 60 requests/day (most requests)");
        bullet(rows, "free-gemini-4-hydrogen — 4M tokens/day, 25 requests/day");
        bullet(rows, "free-minimax-m4 — 4M tokens/day, 40 requests/day");
        bullet(rows, "free-gemini-4-neon — 4M tokens/day, 20 requests/day");
        para(rows, "Overall free allowance caps at ~4M tokens/day; when a model runs out it "
            + "stops answering until renewal while the others keep working. GET /v1/tokens "
            + "shows the remaining paid-bundle balance. Keys have no expiry; 90-day idle "
            + "keys may be disabled.");

        section(rows, "FREEPI — FREE TIER");
        para(rows, "Base: https://inference.freepi.ai/v1 · Bearer key from freepi.ai/dashboard/api "
            + "(sign in with GitHub for the larger daily allowance). CLI spirit: npx -y "
            + "free-pi-cli@latest, /model to switch, /usage for credits. Strong free models:");
        bullet(rows, "deepseek-v4.1-flash — default, fast");
        bullet(rows, "deepseek-v4.1-flash-600tps — 600 tokens/s");
        bullet(rows, "deepseek-v4-pro — strongest free coder");
        bullet(rows, "glm-5.3-flash, gemini-4-carbon, gemini-4-hydrogen, particle-1, amazon-ergo");
        para(rows, "Free tier: daily credits (~12,400/day, reset 8:00 PM) funded by tasteful "
            + "in-terminal ads. Past the daily allowance you drop to a slower "
            + "spare-capacity lane and the server may occasionally ask you to retry; "
            + "bought credits restore full speed. First-turn consent: reply 'I agree' "
            + "to ToS once. Ad-sponsored tool suggestions may appear mid-session.");

        section(rows, "ASSETS STUDIO");
        para(rows, "One panel, three sub-editors via the dropdown: Browser (project images with "
            + "thumbnails; Import copies any PNG/JPG into assets/; ⧉ copies the hz.img() "
            + "draw call), Sprite editor (16×16 pixel canvas — tap-drag to paint, Fill, "
            + "Undo, Clear; Save writes assets/sprite_*.png), and Animation (frame strip "
            + "from assets/frames/*.png with fps preview). Keep game art in assets/ and "
            + "frame sequences in assets/frames/.");

        section(rows, "DIALOGUE EDITOR");
        para(rows, "Twine-style passage tree: + Passage creates a node (id, title, body, "
            + "choices linking to other passage ids; 'Set start' marks the entry node). "
            + "Everything autosaves to data/dialogue.json. Export Lua writes "
            + "data/dialogue.lua — require() it in game code and call dlg.step(id) to "
            + "walk the tree; choices carry label + target.");

        section(rows, "OLED THEME & LAYOUT");
        para(rows, "The dark theme is true-black OLED (every panel #000000 with hairline "
            + "borders and gold accents), the app draws edge-to-edge under the notch, "
            + "and theme/accent changes apply instantly in place — no reload, unsaved "
            + "tabs are kept. Editor bezels are 8dp; the header centers telemetry with "
            + "SAVE beside RUN in the top corner.");

        scroll.addView(rows, new ViewGroup.LayoutParams(-1, -2));
        body.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        final android.app.Dialog d = new CodeLoveNotice.HostDialog(a);
        d.setContentView(body);
        d.setCanceledOnTouchOutside(true);
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(0.6f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            android.graphics.Rect visible = new android.graphics.Rect();
            a.getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
            int width = visible.width() > 0 ? visible.width()
                : a.getResources().getDisplayMetrics().widthPixels;
            int height = visible.height() > 0 ? visible.height()
                : a.getResources().getDisplayMetrics().heightPixels;
            w.setLayout(Math.min(width - dp(12), dp(640)), (int) (height * 0.9f));
        }
    }

    private static void section(LinearLayout rows, String label) {
        TextView t = new TextView(rows.getContext());
        t.setText(label);
        t.setTextColor(Workspace.SHEET_GOLD);
        t.setTextSize(12);
        t.setTypeface(Typeface.DEFAULT_BOLD, Typeface.BOLD);
        t.setLetterSpacing(0.1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(14);
        rows.addView(t, lp);
    }

    private static void para(LinearLayout rows, String text) {
        TextView t = new TextView(rows.getContext());
        t.setText(text);
        t.setTextColor(Workspace.COLOR_MUTED);
        t.setTextSize(11);
        t.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(4);
        rows.addView(t, lp);
    }

    private static void bullet(LinearLayout rows, String text) {
        TextView t = new TextView(rows.getContext());
        t.setText("· " + text);
        t.setTextColor(Workspace.COLOR_TEXT);
        t.setTextSize(11);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.leftMargin = dp(12);
        lp.topMargin = dp(2);
        rows.addView(t, lp);
    }

    private static int dp(float v) {
        return HorizonsKit.dp(v);
    }
}
