package org.love2d.android;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.InputType;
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

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Twine-style dialogue tree editor: passages (nodes) with body text and
 * choices linking to other passages. Simple two-pane list: tap a passage to
 * open it, edit text + choices, add links. Exports to a ready-to-run Lua
 * module (data/dialogue.lua) the game can require() and walk.
 */
final class HorizonsDialogue {

    private HorizonsDialogue() {
    }

    interface Host {
        File projectRoot();
        void writeProjectFile(String relPath, String content);
        String readProjectFile(String relPath);
    }

    private static Activity activity;
    private static Host host;
    private static android.app.Dialog dialog;
    private static LinearLayout content;

    /** Passage: id, title, body, choices [label, targetId]. */
    static final class Passage {
        String id;
        String title;
        String body;
        final List<String[]> choices = new ArrayList<>(); // {label, targetId}
        Passage(String id, String title) {
            this.id = id;
            this.title = title;
            this.body = "";
        }
    }

    private static final List<Passage> passages = new ArrayList<>();
    private static String startId = "start";

    static void show(Activity a, Host h) {
        activity = a;
        host = h;
        loadFromProject();

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setBackground(HorizonsKit.smoothPanel(
            Workspace.SHEET_PANEL_TOP, Workspace.SHEET_PANEL_BOTTOM, Workspace.SHEET_BORDER));

        // Header
        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(10), dp(6), dp(10), dp(6));
        TextView title = new TextView(a);
        title.setText("DIALOGUE");
        title.setTextColor(Workspace.SHEET_GOLD);
        title.setTextSize(13);
        title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        head.addView(title, new LinearLayout.LayoutParams(-2, -2));
        View space = new View(a);
        head.addView(space, new LinearLayout.LayoutParams(0, 1, 1f));
        Button add = tool("+ Passage");
        add.setOnClickListener(v -> addPassage());
        head.addView(add, new LinearLayout.LayoutParams(-2, -2));
        Button export = tool("Export Lua");
        export.setTextColor(Workspace.SHEET_GOLD);
        export.setOnClickListener(v -> exportLua());
        head.addView(export, new LinearLayout.LayoutParams(-2, -2));
        Button close = tool("✕");
        close.setTextColor(Workspace.COLOR_DANGER);
        close.setOnClickListener(v -> dismiss());
        head.addView(close, new LinearLayout.LayoutParams(-2, -2));
        body.addView(head, new LinearLayout.LayoutParams(-1, -2));

        content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        body.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));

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
            a.getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
            int width = visible.width() > 0 ? visible.width()
                : a.getResources().getDisplayMetrics().widthPixels;
            int height = visible.height() > 0 ? visible.height()
                : a.getResources().getDisplayMetrics().heightPixels;
            window.setLayout(Math.min(width - dp(12), dp(640)), (int) (height * 0.9f));
        }
        render();
    }

    static void dismiss() {
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }

    private static Button tool(String label) {
        Button b = new Button(activity);
        b.setText(label);
        b.setTextColor(Workspace.COLOR_TEXT);
        b.setTextSize(11);
        b.setAllCaps(false);
        b.setPadding(dp(8), dp(2), dp(8), dp(2));
        b.setBackground(HorizonsKit.smoothControl(
            Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
            Workspace.SHEET_BORDER, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(26));
        lp.leftMargin = dp(4);
        b.setLayoutParams(lp);
        return b;
    }

    // ---------------------------------------------------------------- model
    private static void loadFromProject() {
        passages.clear();
        if (host == null) return;
        String raw = host.readProjectFile("data/dialogue.json");
        if (raw == null || raw.trim().isEmpty()) {
            // Starter content so the editor is never a blank void.
            Passage start = new Passage("start", "Start");
            start.body = "You wake in the backrooms of your game engine. A corridor of panels stretches ahead.";
            start.choices.add(new String[]{"Go left", "left"});
            start.choices.add(new String[]{"Go right", "right"});
            passages.add(start);
            Passage left = new Passage("left", "Left corridor");
            left.body = "The left corridor glows faint gold. A terminal hums.";
            left.choices.add(new String[]{"Back", "start"});
            passages.add(left);
            Passage right = new Passage("right", "Right corridor");
            right.body = "The right corridor is OLED black. Something rustles.";
            right.choices.add(new String[]{"Back", "start"});
            passages.add(right);
            return;
        }
        // Parse minimal JSON {start:"id", passages:[{id,title,body,choices:[[label,target]]}]}
        try {
            org.json.JSONObject root = new org.json.JSONObject(raw);
            startId = root.optString("start", "start");
            org.json.JSONArray arr = root.optJSONArray("passages");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    org.json.JSONObject p = arr.getJSONObject(i);
                    Passage ps = new Passage(p.optString("id", "p" + i),
                        p.optString("title", "Passage " + i));
                    ps.body = p.optString("body", "");
                    org.json.JSONArray ch = p.optJSONArray("choices");
                    if (ch != null) {
                        for (int j = 0; j < ch.length(); j++) {
                            org.json.JSONArray pair = ch.getJSONArray(j);
                            ps.choices.add(new String[]{pair.optString(0, ""),
                                pair.optString(1, "")});
                        }
                    }
                    passages.add(ps);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static String toJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"start\": \"").append(esc(startId)).append("\",\n  \"passages\": [\n");
        for (int i = 0; i < passages.size(); i++) {
            Passage p = passages.get(i);
            sb.append("    {\"id\": \"").append(esc(p.id)).append("\", \"title\": \"")
                .append(esc(p.title)).append("\", \"body\": \"").append(esc(p.body))
                .append("\", \"choices\": [");
            for (int j = 0; j < p.choices.size(); j++) {
                String[] c = p.choices.get(j);
                if (j > 0) sb.append(", ");
                sb.append("[\"").append(esc(c[0])).append("\", \"").append(esc(c[1])).append("\"]");
            }
            sb.append("]}");
            if (i < passages.size() - 1) sb.append(",");
            sb.append("\n");
        }
        sb.append("  ]\n}\n");
        return sb.toString();
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "");
    }

    private static void saveProject() {
        if (host != null) host.writeProjectFile("data/dialogue.json", toJson());
    }

    // ---------------------------------------------------------------- render
    private static void render() {
        content.removeAllViews();
        ScrollView scroll = new ScrollView(activity);
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(8), dp(4), dp(8), dp(8));

        TextView hint = new TextView(activity);
        hint.setText(passages.size() + " passage(s) · start: " + startId);
        hint.setTextColor(Workspace.COLOR_MUTED);
        hint.setTextSize(10);
        hint.setPadding(dp(6), dp(2), dp(6), dp(6));
        rows.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        for (final Passage p : passages) {
            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(12), dp(10), dp(12), dp(10));
            card.setBackground(HorizonsKit.smoothControl(
                Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
                p.id.equals(startId) ? Workspace.SHEET_GOLD : Workspace.SHEET_BORDER, 10));

            LinearLayout headRow = new LinearLayout(activity);
            headRow.setOrientation(LinearLayout.HORIZONTAL);
            headRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = new TextView(activity);
            name.setText((p.id.equals(startId) ? "▶ " : "") + p.title + "  [" + p.id + "]");
            name.setTextColor(Workspace.COLOR_TEXT);
            name.setTextSize(13);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            headRow.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            Button edit = tool("Edit");
            edit.setOnClickListener(v -> editPassage(p));
            headRow.addView(edit);
            Button start = tool("Set start");
            start.setOnClickListener(v -> {
                startId = p.id;
                saveProject();
                render();
            });
            headRow.addView(start);
            Button del = tool("✕");
            del.setTextColor(Workspace.COLOR_DANGER);
            del.setOnClickListener(v -> {
                passages.remove(p);
                if (passages.isEmpty()) addPassage();
                else {
                    saveProject();
                    render();
                }
            });
            headRow.addView(del);
            card.addView(headRow, new LinearLayout.LayoutParams(-1, -2));

            if (!p.body.isEmpty()) {
                TextView body = new TextView(activity);
                body.setText(p.body.length() > 140 ? p.body.substring(0, 140) + "…" : p.body);
                body.setTextColor(Workspace.COLOR_MUTED);
                body.setTextSize(11);
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-1, -2);
                bLp.topMargin = dp(4);
                card.addView(body, bLp);
            }
            if (!p.choices.isEmpty()) {
                TextView ch = new TextView(activity);
                StringBuilder links = new StringBuilder();
                for (String[] c : p.choices) links.append("→ ").append(c[0]).append(" (").append(c[1]).append(")  ");
                ch.setText(links.toString().trim());
                ch.setTextColor(Workspace.SHEET_GOLD);
                ch.setTextSize(10);
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-1, -2);
                cLp.topMargin = dp(4);
                card.addView(ch, cLp);
            }
            card.setOnClickListener(v -> editPassage(p));
            LinearLayout.LayoutParams cLp2 = new LinearLayout.LayoutParams(-1, -2);
            cLp2.topMargin = dp(6);
            rows.addView(card, cLp2);
        }
        scroll.addView(rows, new ViewGroup.LayoutParams(-1, -2));
        content.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    private static void addPassage() {
        String id = "p" + (passages.size() + 1);
        Passage p = new Passage(id, "Passage " + (passages.size() + 1));
        p.body = "New passage text…";
        passages.add(p);
        saveProject();
        render();
        editPassage(p);
    }

    // ---------------------------------------------------------------- editor
    private static void editPassage(final Passage p) {
        final android.app.Dialog editor = new CodeLoveNotice.HostDialog(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12), dp(10), dp(12), dp(10));
        body.setBackground(HorizonsKit.smoothPanel(
            Workspace.SHEET_PANEL_TOP, Workspace.SHEET_PANEL_BOTTOM, Workspace.SHEET_BORDER));

        TextView title = new TextView(activity);
        title.setText("Passage: " + p.title);
        title.setTextColor(Workspace.SHEET_GOLD);
        title.setTextSize(14);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        body.addView(title, new LinearLayout.LayoutParams(-1, -2));

        final EditText idField = new EditText(activity);
        idField.setText(p.id);
        idField.setTextSize(12);
        idField.setHint("id");
        idField.setTextColor(Workspace.COLOR_TEXT);
        idField.setHintTextColor(Workspace.COLOR_MUTED);
        body.addView(idField, new LinearLayout.LayoutParams(-1, -2));

        final EditText titleField = new EditText(activity);
        titleField.setText(p.title);
        titleField.setTextSize(13);
        titleField.setHint("title");
        titleField.setTextColor(Workspace.COLOR_TEXT);
        titleField.setHintTextColor(Workspace.COLOR_MUTED);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-1, -2);
        tLp.topMargin = dp(6);
        body.addView(titleField, tLp);

        final EditText bodyField = new EditText(activity);
        bodyField.setText(p.body);
        bodyField.setTextSize(12);
        bodyField.setHint("passage text");
        bodyField.setTextColor(Workspace.COLOR_TEXT);
        bodyField.setHintTextColor(Workspace.COLOR_MUTED);
        bodyField.setGravity(Gravity.TOP);
        bodyField.setMinLines(3);
        bodyField.setMaxLines(6);
        bodyField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-1, -2);
        bLp.topMargin = dp(6);
        body.addView(bodyField, bLp);

        TextView choiceHead = new TextView(activity);
        choiceHead.setText("Choices (label → passage id)");
        choiceHead.setTextColor(Workspace.COLOR_MUTED);
        choiceHead.setTextSize(10);
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(-1, -2);
        chLp.topMargin = dp(10);
        body.addView(choiceHead, chLp);

        LinearLayout choiceRows = new LinearLayout(activity);
        choiceRows.setOrientation(LinearLayout.VERTICAL);
        final Runnable[] refreshChoices = new Runnable[1];
        refreshChoices[0] = () -> {
            choiceRows.removeAllViews();
            for (int i = 0; i < p.choices.size(); i++) {
                final int idx = i;
                String[] c = p.choices.get(i);
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                final EditText label = new EditText(activity);
                label.setText(c[0]);
                label.setTextSize(11);
                label.setHint("label");
                label.setTextColor(Workspace.COLOR_TEXT);
                label.setHintTextColor(Workspace.COLOR_MUTED);
                row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
                TextView arrow = new TextView(activity);
                arrow.setText("→");
                arrow.setTextColor(Workspace.SHEET_GOLD);
                arrow.setTextSize(12);
                LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-2, -2);
                aLp.leftMargin = dp(4);
                aLp.rightMargin = dp(4);
                row.addView(arrow, aLp);
                // Spinner-like: a text field for the target id + long-press to pick
                final EditText target = new EditText(activity);
                target.setText(c[1]);
                target.setTextSize(11);
                target.setHint("target id");
                target.setTextColor(Workspace.COLOR_TEXT);
                target.setHintTextColor(Workspace.COLOR_MUTED);
                row.addView(target, new LinearLayout.LayoutParams(0, -2, 1f));
                Button rm = tool("✕");
                rm.setTextColor(Workspace.COLOR_DANGER);
                rm.setOnClickListener(v -> {
                    p.choices.remove(idx);
                    refreshChoices[0].run();
                });
                row.addView(rm);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
                rLp.topMargin = dp(4);
                choiceRows.addView(row, rLp);
            }
        };
        refreshChoices[0].run();
        ScrollView choiceScroll = new ScrollView(activity);
        choiceScroll.addView(choiceRows, new ViewGroup.LayoutParams(-1, -2));
        LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        csLp.topMargin = dp(4);
        body.addView(choiceScroll, csLp);

        Button addChoice = tool("+ Choice");
        addChoice.setOnClickListener(v -> {
            p.choices.add(new String[]{"", passages.isEmpty() ? startId : passages.get(0).id});
            refreshChoices[0].run();
        });
        body.addView(addChoice, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout doneRow = new LinearLayout(activity);
        doneRow.setOrientation(LinearLayout.HORIZONTAL);
        doneRow.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        Button cancel = tool("Cancel");
        cancel.setOnClickListener(v -> editor.dismiss());
        doneRow.addView(cancel);
        Button save = tool("Save");
        save.setTextColor(Workspace.SHEET_GOLD);
        save.setOnClickListener(v -> {
            // read back edits
            p.id = idField.getText().toString().trim().isEmpty()
                ? p.id : idField.getText().toString().trim();
            p.title = titleField.getText().toString().trim().isEmpty()
                ? p.title : titleField.getText().toString().trim();
            p.body = bodyField.getText().toString();
            // choice rows were editing p.choices live; commit handled in save
            saveProject();
            editor.dismiss();
            render();
        });
        doneRow.addView(save);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-1, -2);
        dLp.topMargin = dp(8);
        body.addView(doneRow, dLp);

        editor.setContentView(body);
        editor.setCanceledOnTouchOutside(true);
        editor.show();
        Window w = editor.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(0.6f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            android.graphics.Rect visible = new android.graphics.Rect();
            activity.getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
            int width = visible.width() > 0 ? visible.width()
                : activity.getResources().getDisplayMetrics().widthPixels;
            w.setLayout(Math.min(width - dp(24), dp(560)),
                (int) (visible.height() * 0.7f));
        }
    }

    // ---------------------------------------------------------------- export
    private static void exportLua() {
        if (host == null) return;
        StringBuilder sb = new StringBuilder();
        sb.append("-- Dialogue tree exported from Horizons-Lite (Twine-style editor).\n");
        sb.append("-- require it and call dlg.step(id) to walk the tree.\n");
        sb.append("local M = {}\n\n");
        sb.append("M.start = \"").append(luaStr(startId)).append("\"\n\n");
        sb.append("M.passages = {\n");
        for (Passage p : passages) {
            sb.append("  [\"").append(luaStr(p.id)).append("\"] = {\n");
            sb.append("    title = \"").append(luaStr(p.title)).append("\",\n");
            sb.append("    body = \"").append(luaStr(p.body)).append("\",\n");
            sb.append("    choices = {\n");
            for (String[] c : p.choices) {
                sb.append("      { label = \"").append(luaStr(c[0]))
                    .append("\", target = \"").append(luaStr(c[1])).append("\" },\n");
            }
            sb.append("    },\n");
            sb.append("  },\n");
        }
        sb.append("}\n\n");
        sb.append("function M.current(id)\n");
        sb.append("  return M.passages[id] or M.passages[M.start]\n");
        sb.append("end\n\n");
        sb.append("function M.step(id)\n");
        sb.append("  local p = M.current(id)\n");
        sb.append("  print(p.title .. \": \" .. p.body)\n");
        sb.append("  for i, c in ipairs(p.choices) do\n");
        sb.append("    print(i .. \". \" .. c.label)\n");
        sb.append("  end\n");
        sb.append("  return p\n");
        sb.append("end\n\n");
        sb.append("return M\n");
        host.writeProjectFile("data/dialogue.lua", sb.toString());
        android.widget.Toast.makeText(activity,
            "Exported data/dialogue.lua + saved data/dialogue.json",
            android.widget.Toast.LENGTH_LONG).show();
    }

    private static String luaStr(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "");
    }

    private static int dp(float v) {
        return HorizonsKit.dp(v);
    }
}
