package org.love2d.android;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.util.Base64;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Agent skills for the Horizons AI assistant, following the Anthropic
 * "Agent Skills" convention: a skill is a folder with a SKILL.md whose
 * YAML frontmatter carries `name` and `description`; the markdown body
 * is instructions injected into the system prompt when the skill runs.
 * Extra files inside the folder are read on demand by the agent.
 *
 * Skills are imported (zip via the system picker, or folder picked with
 * ACTION_OPEN_DOCUMENT_TREE) into app-internal storage and enabled
 * per-skill. Imported zips are scanned for every SKILL.md entry so a
 * ClawHub-style bundle installs all the skills it contains.
 */
final class HorizonsSkills {
    private HorizonsSkills() {}

    /** One imported skill. */
    static final class Skill {
        final File dir;          // .../skills/<name>/
        final String name;       // frontmatter name (unique key)
        String description;      // frontmatter description
        String body;             // markdown after the frontmatter
        boolean enabled;
        String source = "imported";

        Skill(File dir, String name) {
            this.dir = dir;
            this.name = name;
        }

        int totalKb() {
            return (int) Math.max(1, dirSize(dir) / 1024);
        }
    }

    static final String PREFS = "horizons_skills";
    private static final String DISABLED_KEY = "disabled_set";
    private static final Pattern FRONT = Pattern.compile(
            "^---\\s*\\n(.*?)\\n---\\s*\\n", Pattern.DOTALL);
    private static final Pattern NAME_P = Pattern.compile("(?m)^name:\\s*(.+)$");
    private static final Pattern DESC_P = Pattern.compile("(?m)^description:\\s*(.+)$");

    private static File storeDir(Context context) {
        return new File(context.getDir("horizons", Context.MODE_PRIVATE), "skills");
    }

    // ------------------------------------------------------------ state
    static synchronized List<Skill> load(Context context) {
        File root = storeDir(context);
        if (!root.isDirectory()) return new ArrayList<>();
        Map<String, Skill> found = new LinkedHashMap<>();
        File[] kids = root.listFiles();
        if (kids != null) {
            for (File f : kids) {
                if (f.isDirectory()) parseSkillDir(f, found);
            }
        }
        List<Skill> out = new ArrayList<>(found.values());
        Collections.sort(out, Comparator.comparing(s -> s.name.toLowerCase()));
        applyDisabled(context, out);
        return out;
    }

    private static void parseSkillDir(File dir, Map<String, Skill> found) {
        File md = new File(dir, "SKILL.md");
        if (!md.isFile()) return;
        String text = readFile(md);
        if (text == null) return;
        String name = dir.getName();
        String description = "";
        String body = text;
        Matcher fm = FRONT.matcher(text);
        if (fm.find()) {
            String yaml = fm.group(1);
            Matcher nm = NAME_P.matcher(yaml);
            if (nm.find()) {
                String parsed = nm.group(1).trim();
                if (!parsed.isEmpty()) name = parsed;
            }
            Matcher dm = DESC_P.matcher(yaml);
            if (dm.find()) description = dm.group(1).trim();
            body = text.substring(fm.end());
        }
        if (name.contains("/") || name.contains("..")) name = dir.getName();
        Skill skill = new Skill(dir, sanitize(name));
        skill.description = description;
        skill.body = body.trim();
        found.put(skill.name, skill);
    }

    static String readFile(File f) {
        try {
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
            }
            return sb.toString();
        } catch (IOException e) {
            return null;
        }
    }

    private static void applyDisabled(Context context, List<Skill> skills) {
        String csv = context.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
                .getString(DISABLED_KEY, "");
        List<String> disabled = new ArrayList<>();
        for (String s : csv.split(",")) if (!s.isEmpty()) disabled.add(s);
        for (Skill s : skills) s.enabled = !disabled.contains(s.name);
    }

    static synchronized void setEnabled(Context context, String name, boolean enabled) {
        List<Skill> skills = load(context);
        List<String> disabled = new ArrayList<>();
        for (Skill s : skills) {
            if (s.name.equals(name) ? !enabled : !s.enabled) disabled.add(s.name);
        }
        context.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit()
                .putString(DISABLED_KEY, String.join(",", disabled)).apply();
    }

    static synchronized boolean delete(Context context, String name) {
        for (Skill s : load(context)) {
            if (s.name.equals(name)) return deleteTree(s.dir);
        }
        return false;
    }

    private static boolean deleteTree(File f) {
        if (f == null) return false;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        return f.delete();
    }

    private static long dirSize(File f) {
        long total = 0;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) total += k.isDirectory() ? dirSize(k) : k.length();
        return total;
    }

    private static String sanitize(String name) {
        String s = name.replaceAll("[^A-Za-z0-9._-]", "-").trim();
        if (s.isEmpty()) s = "skill";
        return s;
    }

    // ------------------------------------------------------------ prompt
    /** Catalog line for the system prompt; description truncated like Claude's skills list. */
    static String catalog(List<Skill> skills) {
        StringBuilder sb = new StringBuilder();
        for (Skill s : skills) {
            if (!s.enabled) continue;
            sb.append("- ").append(s.name);
            String d = s.description == null ? "" : s.description;
            if (d.length() > 220) d = d.substring(0, 217) + "...";
            if (!d.isEmpty()) sb.append(": ").append(d);
            sb.append('\n');
        }
        return sb.toString();
    }

    /**
     * Skill instructions injected when the agent invokes the skill: the
     * full body plus the file index so it can request extra files.
     */
    static String skillPrompt(Skill skill) {
        List<String> files = new ArrayList<>();
        listFilesDeep(skill.dir, "", files, 0);
        StringBuilder sb = new StringBuilder();
        sb.append("SKILL '").append(skill.name).append("' — follow these instructions:\n\n");
        sb.append(skill.body);
        if (!files.isEmpty()) {
            sb.append("\n\nSkill folder files (request with the read tool):\n");
            for (String f : files) sb.append("- ").append(f).append('\n');
        }
        return sb.toString();
    }

    private static void listFilesDeep(File dir, String prefix, List<String> out, int depth) {
        if (depth > 3) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        List<File> sorted = new ArrayList<>();
        Collections.addAll(sorted, kids);
        Collections.sort(sorted, Comparator.comparing(File::getName));
        for (File k : sorted) {
            if (k.getName().equals("SKILL.md")) continue;
            String rel = prefix.isEmpty() ? k.getName() : prefix + "/" + k.getName();
            if (k.isDirectory()) listFilesDeep(k, rel, out, depth + 1);
            else out.add(rel);
        }
    }

    /** Reads a file inside a skill folder (relative path, no traversal). */
    static String readSkillFile(Context context, String skillName, String relPath) {
        if (relPath.contains("..")) return null;
        for (Skill s : load(context)) {
            if (!s.name.equals(skillName)) continue;
            File f = new File(s.dir, relPath);
            if (!f.isFile() || !isInside(f, s.dir)) return null;
            String text = readFile(f);
            return text == null ? null : truncate(text, 20000);
        }
        return null;
    }

    private static boolean isInside(File f, File root) {
        try {
            return f.getCanonicalPath().startsWith(root.getCanonicalPath() + File.separator);
        } catch (IOException e) {
            return false;
        }
    }

    // ------------------------------------------------------------ import
    /**
     * Installs skills from a picked zip. Accepts both a zip of skill
     * folders (pdf-report/SKILL.md) and a zipped single skill whose
     * entries start at the root (SKILL.md, references/…).
     */
    static synchronized String importZip(Context context, InputStream stream) {
        File root = storeDir(context);
        if (!root.isDirectory() && !root.mkdirs()) return "storage unavailable";
        try (ZipInputStream zin = new ZipInputStream(stream)) {
            ZipEntry e;
            byte[] buf = new byte[8192];
            while ((e = zin.getNextEntry()) != null) {
                String path = e.getName();
                if (path.contains("..") || path.startsWith("/") || path.startsWith("__MACOSX")) continue;
                File out = new File(root, path);
                if (e.isDirectory()) {
                    if (!out.isDirectory() && !out.mkdirs()) return "cannot create " + path;
                    continue;
                }
                File parent = out.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) continue;
                try (FileOutputStream fo = new FileOutputStream(out)) {
                    int n;
                    while ((n = zin.read(buf)) > 0) fo.write(buf, 0, n);
                }
            }
        } catch (IOException | RuntimeException ex) {
            return "bad zip: " + ex.getMessage();
        }
        List<Skill> skills = load(context);
        if (skills.isEmpty()) return "no SKILL.md found in zip";
        return "installed " + skills.size() + " skill(s)";
    }

    /**
     * Copies a picked SAF tree (a skill folder or a parent containing
     * several) into the store through the content resolver.
     */
    static synchronized String importTree(Activity activity, Uri treeUri) {
        File root = storeDir(activity);
        if (!root.isDirectory() && !root.mkdirs()) return "storage unavailable";
        android.content.ContentResolver cr = activity.getContentResolver();
        try {
            String treeDocId = android.provider.DocumentsContract.getTreeDocumentId(treeUri);
            Uri treeDoc = android.provider.DocumentsContract
                    .buildDocumentUriUsingTree(treeUri, treeDocId);
            copyDocumentTree(cr, treeDoc, root, 0);
        } catch (Exception ex) {
            return "cannot read folder: " + ex.getMessage();
        }
        // Re-parse: if the picked folder IS a single skill, its files landed
        // directly under store root — normalize into a named subfolder.
        normalizeRootSkills(root);
        List<Skill> skills = load(activity);
        if (skills.isEmpty()) return "no SKILL.md found in folder";
        return "installed " + skills.size() + " skill(s)";
    }

    /** A child document: uri + name + is-dir, walked via the resolver. */
    private static final class DocChild {
        final Uri uri;
        final String name;
        final boolean dir;
        DocChild(Uri uri, String name, boolean dir) {
            this.uri = uri;
            this.name = name;
            this.dir = dir;
        }
    }

    private static List<DocChild> listChildren(android.content.ContentResolver cr, Uri dirDoc)
            throws Exception {
        Uri childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(
                dirDoc, android.provider.DocumentsContract.getDocumentId(dirDoc));
        List<DocChild> out = new ArrayList<>();
        try (android.database.Cursor c = cr.query(childrenUri, null, null, null, null)) {
            while (c != null && c.moveToNext()) {
                String id = c.getString(c.getColumnIndexOrThrow(
                        android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID));
                String name = c.getString(c.getColumnIndexOrThrow(
                        android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME));
                String mime = c.getString(c.getColumnIndexOrThrow(
                        android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE));
                boolean isDir = android.provider.DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
                Uri doc = android.provider.DocumentsContract.buildDocumentUriUsingTree(dirDoc, id);
                out.add(new DocChild(doc, name, isDir));
            }
        }
        return out;
    }

    private static void copyDocumentTree(android.content.ContentResolver cr, Uri doc,
                                        File targetDir, int depth) throws Exception {
        if (depth > 4) return;
        for (DocChild child : listChildren(cr, doc)) {
            String name = child.name;
            if (name.contains("..") || name.contains("/")) continue;
            if (child.dir) {
                File sub = new File(targetDir, name);
                if (!sub.isDirectory() && !sub.mkdirs()) continue;
                copyDocumentTree(cr, child.uri, sub, depth + 1);
            } else {
                copyDocumentFile(cr, child.uri, new File(targetDir, name));
            }
        }
    }

    private static void copyDocumentFile(android.content.ContentResolver cr, Uri doc, File out) {
        try (InputStream in = cr.openInputStream(doc)) {
            try (FileOutputStream fo = new FileOutputStream(out)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
            }
        } catch (IOException | RuntimeException ignored) {
        }
    }

    /**
     * After importTree, if SKILL.md sits directly at the store root the
     * picked folder was one skill: move everything into a subfolder named
     * from its frontmatter so multiple imports cannot collide.
     */
    private static void normalizeRootSkills(File root) {
        File md = new File(root, "SKILL.md");
        if (!md.isFile()) return;
        String text = readFile(md);
        String name = "skill";
        if (text != null) {
            Matcher fm = FRONT.matcher(text);
            if (fm.find()) {
                Matcher nm = NAME_P.matcher(fm.group(1));
                if (nm.find() && !nm.group(1).trim().isEmpty()) name = nm.group(1).trim();
            }
        }
        File dest = new File(root, sanitize(name));
        if (dest.exists()) deleteTree(dest);
        if (!dest.mkdirs()) return;
        File[] kids = root.listFiles();
        if (kids != null) {
            for (File k : kids) {
                if (!k.getName().equals(dest.getName())) moveInto(k, dest);
            }
        }
    }

    private static void moveInto(File f, File dir) {
        File target = new File(dir, f.getName());
        if (target.exists()) deleteTree(target);
        //noinspection ResultOfMethodCallIgnored
        f.renameTo(target) /* best effort; fall back to copy */;
    }

    // ------------------------------------------------------------ built-ins
    /** Installs the three built-in horizons skills on first run. */
    static synchronized void ensureBuiltins(Context context) {
        File root = storeDir(context);
        if (!root.isDirectory() && !root.mkdirs()) return;
        if (new File(root, "horizons-tuning").isDirectory()) return;
        installBuiltin(root, "horizons-tuning", "Tune game feel: camera, movement and "
                + "difficulty balance for horizons games. Use when the user asks to make the "
                + "game feel better, faster, slower or harder.",
                "When tuning a horizons game, adjust numbers — do not rewrite files.\n\n"
                + "1. Movement feel lives in the player entity (game/entities/): acceleration, "
                + "friction and max_speed. Smooth start/stop = accelerate toward max_speed, "
                + "friction multiplies velocity when no input. Don't Starve-like: 0.2s ramp.\n"
                + "2. Camera: hz.Camera follow(target,dt,speed). Speed 4-8 = loose feel, "
                + "12+ = locked. Add :shake(power,time) on impacts.\n"
                + "3. Difficulty: spawn density in game/world/biomes.lua scatter rules and "
                + "harvest times in the entities' process(dt) timers.\n"
                + "4. Keep values as locals at the top of the file so they stay editable.\n"
                + "5. After edits, list each changed value as 'old → new' in your summary.");
        installBuiltin(root, "horizons-bugfix", "Debug a horizons/LÖVE game: read the code, "
                + "isolate the broken file, patch minimally. Use when something crashes or "
                + "behaves wrong.",
                "Debugging rules:\n\n"
                + "1. Read the failing file with the read tool before touching it.\n"
                + "2. LÖVE 11 LuaJIT 5.1: avoid goto-assignment bugs from 5.2+. nil arithmetic "
                + "and missing locals are the usual crash causes.\n"
                + "3. hz scenes: a crash at boot usually means hz.boot{start=\"game.scenes.x\"} "
                + "points to a scene that does not exist or does not return a Node.\n"
                + "4. Entities streaming from the world: on_spawn receives spawn{entity,x,y,key} "
                + "— if fields are read on ready() the world must pass them in the biome rule.\n"
                + "5. Patch the smallest possible region; never rewrite a whole file to fix one "
                + "line. State the root cause in one sentence before the patch.");
        installBuiltin(root, "horizons-export-ports", "Port a horizons game to PC, Linux or Web "
                + "targets: conf.lua flags, input differences, love.js restrictions, and the "
                + "cloud-build workflow for PC/Linux. Use when the user asks about exporting "
                + "or running the game outside Android.",
                "Port notes:\n\n"
                + "1. Android vs PC input: input/input_bindings.lua maps touch joystick + keys; "
                + "PC players use WASD — the template already binds both. Web (love.js) has no "
                + "right-side joystick: pointer events map to pointer_down/move.\n"
                + "2. conf.lua: keep t.window flags identical across targets; love.js ignores "
                + "highdpi quirks.\n"
                + "3. Web: no threads, no audio until first tap in some browsers, memory heap "
                + "sized to the .love — keep assets small (images below 2048px).\n"
                + "4. File writes: hz.save uses love.filesystem — works everywhere including "
                + "Web IndexedDB. Never write absolute paths.\n"
                + "5. PC/Linux export from the phone: the app writes the .love bundle; the "
                + "horizons-lite repo's 'game-cloud-build' workflow (Actions tab) wraps it with "
                + "the official LÖVE 11.5 binaries — win64 exe zip and AppImage zip — and "
                + "returns them as downloadable artifacts.\n"
                + "6. macOS/iOS: HELD — needs Xcode on a Mac or a cloud CI with the Apple "
                + "toolchain plus a paid developer account for iOS. Walk the user through "
                + "the steps; do not claim the phone can build these.");
    }

    private static void installBuiltin(File root, String name, String description, String body) {
        File dir = new File(root, name);
        if (dir.isDirectory() || !dir.mkdirs()) return;
        StringBuilder md = new StringBuilder();
        md.append("---\nname: ").append(name).append('\n');
        md.append("description: ").append(description).append('\n');
        md.append("---\n\n").append(body).append('\n');
        try (FileOutputStream fo = new FileOutputStream(new File(dir, "SKILL.md"))) {
            fo.write(md.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "\n…(truncated)";
    }

    static String[] readFileViaSaf(Activity activity, Uri uri) {
        try (InputStream in = activity.getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return new String[]{truncate(bo.toString("UTF-8"), 20000)};
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
