package org.love2d.android;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Asset management studio: browser (project image list), sprite editor
 * (pixel painting), and animation preview (frame strip + fps) — separate
 * panels with a dropdown switcher so nothing clutters the main workspace.
 * The workflow mirrors the sheet: smooth black panels, gold accents, no lines.
 */
final class HorizonsAssets {

    private HorizonsAssets() {
    }

    interface Host {
        File projectRoot();
        DirectSafStorage storage();
        void writeProjectFile(String relPath, String content);
        String readProjectFile(String relPath);
    }

    private static Activity activity;
    private static Host host;
    private static android.app.Dialog dialog;
    private static LinearLayout content;
    private static final List<String> assetPaths = new ArrayList<>();

    /** Active sub-panel: 0 = browser, 1 = sprite editor, 2 = animation. */
    private static int panelIndex;

    static final int REQUEST_IMPORT_IMAGE = 9021;

    static void show(Activity a, Host h) {
        activity = a;
        host = h;
        panelIndex = 0;

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setBackground(HorizonsKit.smoothPanel(
            Workspace.SHEET_PANEL_TOP, Workspace.SHEET_PANEL_BOTTOM, Workspace.SHEET_BORDER));

        // Header: title + panel dropdown + close.
        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(10), dp(6), dp(10), dp(6));
        TextView title = new TextView(a);
        title.setText("ASSETS");
        title.setTextColor(Workspace.SHEET_GOLD);
        title.setTextSize(13);
        title.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
        head.addView(title, new LinearLayout.LayoutParams(-2, -2));

        Button panelSwitch = new Button(a);
        panelSwitch.setText("▾ Browser");
        panelSwitch.setTextColor(Workspace.COLOR_TEXT);
        panelSwitch.setTextSize(11);
        panelSwitch.setAllCaps(false);
        panelSwitch.setPadding(dp(10), dp(2), dp(10), dp(2));
        panelSwitch.setBackground(HorizonsKit.smoothControl(
            Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
            Workspace.SHEET_BORDER, 8));
        panelSwitch.setOnClickListener(v -> showPanelMenu());
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(-2, dp(28));
        swLp.leftMargin = dp(8);
        head.addView(panelSwitch, swLp);
        headPanelSwitch = panelSwitch;

        View spacer = new View(a);
        head.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        Button importBtn = tool("Import");
        importBtn.setOnClickListener(v -> importImage());
        head.addView(importBtn, new LinearLayout.LayoutParams(-2, -2));
        Button closeBtn = tool("✕");
        closeBtn.setTextColor(Workspace.COLOR_DANGER);
        closeBtn.setOnClickListener(v -> dismiss());
        head.addView(closeBtn, new LinearLayout.LayoutParams(-2, -2));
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
        renderPanel();
    }

    private static Button headPanelSwitch;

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

    // ---------------------------------------------------------------- panels
    private static void showPanelMenu() {
        final android.app.Dialog menu = new CodeLoveNotice.HostDialog(activity);
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(8), dp(6), dp(8), dp(6));
        card.setBackground(HorizonsKit.smoothPanel(
            Workspace.SHEET_PANEL_TOP, Workspace.SHEET_PANEL_BOTTOM, Workspace.SHEET_BORDER));
        String[] names = {"Browser", "Sprite editor", "Animation"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView item = new TextView(activity);
            item.setText((panelIndex == i ? "● " : "  ") + names[i]);
            item.setTextSize(14);
            item.setTextColor(panelIndex == i ? Workspace.SHEET_GOLD : Workspace.COLOR_TEXT);
            item.setPadding(dp(16), 0, dp(16), 0);
            item.setOnClickListener(v -> {
                panelIndex = idx;
                headPanelSwitch.setText("▾ " + names[idx]);
                menu.dismiss();
                renderPanel();
            });
            card.addView(item, new LinearLayout.LayoutParams(-1, dp(44)));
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

    private static void renderPanel() {
        content.removeAllViews();
        if (panelIndex == 0) renderBrowser();
        else if (panelIndex == 1) renderSpriteEditor();
        else renderAnimation();
    }

    // ---------------------------------------------------------------- browser
    private static void renderBrowser() {
        assetPaths.clear();
        File root = host != null ? host.projectRoot() : null;
        if (root != null) walkImages(root, root, assetPaths, 0);

        TextView info = new TextView(activity);
        info.setText(assetPaths.size() + " image asset(s) in project");
        info.setTextColor(Workspace.COLOR_MUTED);
        info.setTextSize(11);
        info.setPadding(dp(12), dp(8), dp(12), dp(4));
        content.addView(info, new LinearLayout.LayoutParams(-1, -2));

        ScrollView list = new ScrollView(activity);
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        if (assetPaths.isEmpty()) {
            TextView none = new TextView(activity);
            none.setText("No images yet. Tap Import to bring a PNG/JPG into the project's assets folder, then draw it with hz.img().");
            none.setTextColor(Workspace.COLOR_MUTED);
            none.setTextSize(12);
            none.setPadding(dp(12), dp(16), dp(12), dp(16));
            rows.addView(none, new LinearLayout.LayoutParams(-1, -2));
        }
        for (final String rel : assetPaths) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(6), dp(10), dp(6));
            row.setBackground(HorizonsKit.smoothControl(
                Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
                Workspace.SHEET_BORDER, 8));
            try {
                Bitmap thumb = loadThumb(new File(root, rel), dp(36));
                if (thumb != null) {
                    ImageView iv = new ImageView(activity);
                    iv.setImageBitmap(thumb);
                    iv.setPadding(dp(2), dp(2), dp(2), dp(2));
                    row.addView(iv, new LinearLayout.LayoutParams(dp(36), dp(36)));
                }
            } catch (Throwable ignored) {
            }
            TextView name = new TextView(activity);
            name.setText(rel);
            name.setTextColor(Workspace.COLOR_TEXT);
            name.setTextSize(12);
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(0, -2, 1f);
            nLp.leftMargin = dp(10);
            row.addView(name, nLp);
            Button copyBtn = tool("⧉");
            copyBtn.setOnClickListener(v -> {
                android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    activity.getSystemService(Activity.CLIPBOARD_SERVICE);
                if (cm != null) {
                    android.content.ClipData clip = android.content.ClipData.newPlainText(
                        "path", "hz.img(\"" + rel + "\")");
                    cm.setPrimaryClip(clip);
                    Toast.makeText(activity, "Copied draw call", Toast.LENGTH_SHORT).show();
                }
            });
            row.addView(copyBtn);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
            rLp.topMargin = dp(4);
            rows.addView(row, rLp);
        }
        list.addView(rows, new ViewGroup.LayoutParams(-1, -2));
        content.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    private static void walkImages(File root, File dir, List<String> out, int depth) {
        if (depth > 6) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.isDirectory()) {
                walkImages(root, f, out, depth + 1);
            } else {
                String n = f.getName().toLowerCase();
                if (n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg")) {
                    out.add(relative(root, f));
                }
            }
        }
    }

    private static String relative(File root, File f) {
        String r = root.getAbsolutePath();
        String p = f.getAbsolutePath();
        return p.startsWith(r + "/") ? p.substring(r.length() + 1) : p;
    }

    private static Bitmap loadThumb(File f, int maxSide) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
            int sample = 1;
            while (opts.outWidth / (sample * 2) >= maxSide
                && opts.outHeight / (sample * 2) >= maxSide) {
                sample *= 2;
            }
            opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------------------------------------------------------- import
    private static void importImage() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        activity.startActivityForResult(intent, REQUEST_IMPORT_IMAGE);
    }

    static boolean handleActivityResult(int requestCode, int dataResultCode, Intent data) {
        if (requestCode != REQUEST_IMPORT_IMAGE) return false;
        final Uri uri = data != null ? data.getData() : null;
        if (uri == null) return true;
        new Thread(() -> {
            String message;
            try {
                File root = host != null ? host.projectRoot() : null;
                if (root == null) {
                    message = "no project open — import needs an open project";
                } else {
                    File assetsDir = new File(root, "assets");
                    if (!assetsDir.exists()) assetsDir.mkdirs();
                    String name = "sprite_" + System.currentTimeMillis() + ".png";
                    File out = new File(assetsDir, name);
                    try (InputStream in = activity.getContentResolver().openInputStream(uri);
                         OutputStream os = new FileOutputStream(out)) {
                        byte[] buf = new byte[8192];
                        int r;
                        while (in != null && (r = in.read(buf)) > 0) os.write(buf, 0, r);
                    }
                    message = "imported: assets/" + name;
                }
            } catch (Exception e) {
                message = "import failed: " + e.getMessage();
            }
            final String note = message;
            activity.runOnUiThread(() -> {
                Toast.makeText(activity, note, Toast.LENGTH_LONG).show();
                if (dialog != null && dialog.isShowing() && panelIndex == 0) renderPanel();
            });
        }, "asset-import").start();
        return true;
    }

    // ---------------------------------------------------------------- sprite editor
    private static SpriteCanvas spriteCanvas;
    private static TextView spriteInfo;

    private static void renderSpriteEditor() {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(6), dp(8), dp(2));

        spriteCanvas = new SpriteCanvas(activity);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        cLp.topMargin = dp(4);
        content.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        content.addView(spriteCanvas, cLp);

        spriteInfo = new TextView(activity);
        spriteInfo.setText("16×16 · tap-drag to paint · buttons below");
        spriteInfo.setTextColor(Workspace.COLOR_MUTED);
        spriteInfo.setTextSize(10);
        spriteInfo.setPadding(dp(8), dp(2), dp(8), 0);
        content.addView(spriteInfo, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout controls = new LinearLayout(activity);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(dp(8), dp(4), dp(8), dp(8));

        Button clear = tool("Clear");
        clear.setOnClickListener(v -> spriteCanvas.clear());
        controls.addView(clear);
        Button fill = tool("Fill");
        fill.setOnClickListener(v -> spriteCanvas.floodFill());
        controls.addView(fill);
        Button undo = tool("Undo");
        undo.setOnClickListener(v -> spriteCanvas.undo());
        controls.addView(undo);
        View space = new View(activity);
        controls.addView(space, new LinearLayout.LayoutParams(0, 1, 1f));
        Button save = tool("Save");
        save.setTextColor(Workspace.SHEET_GOLD);
        save.setOnClickListener(v -> saveSprite());
        controls.addView(save);
        content.addView(controls, new LinearLayout.LayoutParams(-1, -2));
    }

    private static void saveSprite() {
        if (spriteCanvas == null) return;
        new Thread(() -> {
            String message;
            try {
                File root = host != null ? host.projectRoot() : null;
                if (root == null) {
                    message = "no project open";
                } else {
                    File assetsDir = new File(root, "assets");
                    if (!assetsDir.exists()) assetsDir.mkdirs();
                    String name = "sprite_" + System.currentTimeMillis() + ".png";
                    File out = new File(assetsDir, name);
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        spriteCanvas.bitmap().compress(Bitmap.CompressFormat.PNG, 100, fos);
                    }
                    message = "saved assets/" + name;
                }
            } catch (Exception e) {
                message = "save failed: " + e.getMessage();
            }
            final String note = message;
            activity.runOnUiThread(() ->
                Toast.makeText(activity, note, Toast.LENGTH_LONG).show());
        }, "sprite-save").start();
    }

    /**
     * Pixel-canvas view: 16x16 grid scaled to the panel, checker background,
     * tap-drag painting with the selected color, undo stack.
     */
    private final static class SpriteCanvas extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int grid = 16;
        private final int[] pixels = new int[grid * grid];
        private final List<int[]> undoStack = new ArrayList<>();
        private float cell;
        private int currentColor = 0xFFF5A623;

        SpriteCanvas(android.content.Context ctx) {
            super(ctx);
            clearTo(0x00000000);
        }

        void clear() {
            pushUndo();
            clearTo(0x00000000);
            invalidate();
        }

        private void clearTo(int color) {
            for (int i = 0; i < pixels.length; i++) pixels[i] = color;
        }

        void undo() {
            if (undoStack.isEmpty()) return;
            int[] prev = undoStack.remove(undoStack.size() - 1);
            System.arraycopy(prev, 0, pixels, 0, pixels.length);
            invalidate();
        }

        private void pushUndo() {
            int[] snap = new int[pixels.length];
            System.arraycopy(pixels, 0, snap, 0, pixels.length);
            undoStack.add(snap);
            if (undoStack.size() > 40) undoStack.remove(0);
        }

        void floodFill() {
            pushUndo();
            // Fill all transparent pixels with the current color.
            for (int i = 0; i < pixels.length; i++) {
                if ((pixels[i] >>> 24) == 0) pixels[i] = currentColor;
            }
            invalidate();
        }

        Bitmap bitmap() {
            Bitmap bmp = Bitmap.createBitmap(grid, grid, Bitmap.Config.ARGB_8888);
            bmp.setPixels(pixels, 0, grid, 0, 0, grid, grid);
            return Bitmap.createScaledBitmap(bmp, 256, 256, false);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            cell = Math.min(w, h) / (float) grid;
        }

        @Override
        public boolean onTouchEvent(android.view.MotionEvent event) {
            int action = event.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) pushUndo();
            if (action == android.view.MotionEvent.ACTION_DOWN
                || action == android.view.MotionEvent.ACTION_MOVE) {
                float ox = (getWidth() - cell * grid) / 2f;
                float oy = (getHeight() - cell * grid) / 2f;
                int gx = (int) ((event.getX() - ox) / cell);
                int gy = (int) ((event.getY() - oy) / cell);
                if (gx >= 0 && gx < grid && gy >= 0 && gy < grid) {
                    pixels[gy * grid + gx] = currentColor;
                    invalidate();
                }
                return true;
            }
            return false; // untouched actions fall through (static nested view)
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawColor(0xFF000000);
            float size = cell * grid;
            float ox = (getWidth() - size) / 2f;
            float oy = (getHeight() - size) / 2f;
            // checker so transparency reads
            for (int y = 0; y < grid; y++) {
                for (int x = 0; x < grid; x++) {
                    int c = pixels[y * grid + x];
                    if ((c >>> 24) == 0) continue;
                    paint.setColor(c);
                    canvas.drawRect(ox + x * cell, oy + y * cell,
                        ox + (x + 1) * cell, oy + (y + 1) * cell, paint);
                }
            }
            // hairline grid at low alpha (paint aid, not decoration)
            paint.setColor(0x22FFFFFF);
            paint.setStrokeWidth(1);
            for (int i = 0; i <= grid; i++) {
                canvas.drawLine(ox + i * cell, oy, ox + i * cell, oy + size, paint);
                canvas.drawLine(ox, oy + i * cell, ox + size, oy + i * cell, paint);
            }
        }
    }

    // ---------------------------------------------------------------- animation
    private static LinearLayout framesRow;
    private static TextView fpsLabel;
    private static int fps = 8;
    private static android.os.Handler animHandler;
    private static android.widget.HorizontalScrollView framesScroll;

    private static void renderAnimation() {
        TextView info = new TextView(activity);
        info.setText("Frame strip — paint frames in the Sprite editor, they collect here. Preview loops them at the set fps.");
        info.setTextColor(Workspace.COLOR_MUTED);
        info.setTextSize(11);
        info.setPadding(dp(12), dp(8), dp(12), dp(4));
        content.addView(info, new LinearLayout.LayoutParams(-1, -2));

        framesScroll = new android.widget.HorizontalScrollView(activity);
        framesRow = new LinearLayout(activity);
        framesRow.setOrientation(LinearLayout.HORIZONTAL);
        framesRow.setPadding(dp(8), dp(8), dp(8), dp(8));
        framesScroll.addView(framesRow, new ViewGroup.LayoutParams(-2, -2));
        content.addView(framesScroll, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(4), dp(8), dp(8));
        Button slower = tool("− fps");
        slower.setOnClickListener(v -> {
            fps = Math.max(1, fps - 1);
            fpsLabel.setText(fps + " fps");
        });
        bar.addView(slower);
        fpsLabel = new TextView(activity);
        fpsLabel.setText(fps + " fps");
        fpsLabel.setTextColor(Workspace.COLOR_TEXT);
        fpsLabel.setTextSize(11);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(-2, -2);
        fLp.leftMargin = dp(10);
        fLp.rightMargin = dp(10);
        bar.addView(fpsLabel, fLp);
        Button faster = tool("+ fps");
        faster.setOnClickListener(v -> {
            fps = Math.min(24, fps + 1);
            fpsLabel.setText(fps + " fps");
        });
        bar.addView(faster);
        View space = new View(activity);
        bar.addView(space, new LinearLayout.LayoutParams(0, 1, 1f));
        Button play = tool("▶");
        play.setTextColor(Workspace.SHEET_GOLD);
        play.setOnClickListener(v -> previewAnimation());
        bar.addView(play);
        content.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        refreshFrames();
    }

    private static void refreshFrames() {
        if (framesRow == null) return;
        framesRow.removeAllViews();
        File root = host != null ? host.projectRoot() : null;
        if (root == null) return;
        File framesDir = new File(root, "assets/frames");
        File[] kids = framesDir.listFiles();
        if (kids == null || kids.length == 0) {
            TextView none = new TextView(activity);
            none.setText("No frames yet — save sprites as assets/frames/*.png");
            none.setTextColor(Workspace.COLOR_MUTED);
            none.setTextSize(11);
            framesRow.addView(none, new LinearLayout.LayoutParams(-2, -2));
            return;
        }
        java.util.Arrays.sort(kids);
        for (File f : kids) {
            Bitmap thumb = loadThumb(f, dp(48));
            if (thumb == null) continue;
            android.widget.ImageView iv = new android.widget.ImageView(activity);
            iv.setImageBitmap(thumb);
            iv.setBackground(HorizonsKit.smoothControl(
                Workspace.SHEET_CONTROL_TOP, Workspace.SHEET_CONTROL_BOTTOM,
                Workspace.SHEET_BORDER, 6));
            iv.setPadding(dp(3), dp(3), dp(3), dp(3));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(54), dp(54));
            lp.rightMargin = dp(6);
            framesRow.addView(iv, lp);
        }
    }

    private static void previewAnimation() {
        File root = host != null ? host.projectRoot() : null;
        if (root == null) return;
        File framesDir = new File(root, "assets/frames");
        File[] kids = framesDir.listFiles();
        if (kids == null || kids.length == 0) {
            Toast.makeText(activity, "No frames to preview", Toast.LENGTH_SHORT).show();
            return;
        }
        java.util.Arrays.sort(kids);
        List<Bitmap> frames = new ArrayList<>();
        for (File f : kids) {
            Bitmap b = loadThumb(f, dp(96));
            if (b != null) frames.add(b);
        }
        if (frames.isEmpty()) return;
        final int[] idx = {0};
        if (animHandler == null) animHandler = new android.os.Handler();
        animHandler.removeCallbacksAndMessages(null);
        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (dialog == null || !dialog.isShowing() || framesRow == null) return;
                for (int i = 0; i < framesRow.getChildCount(); i++) {
                    View c = framesRow.getChildAt(i);
                    c.setAlpha(i == idx[0] % framesRow.getChildCount() ? 1f : 0.25f);
                }
                idx[0]++;
                animHandler.postDelayed(this, 1000 / Math.max(1, fps));
            }
        };
        animHandler.post(tick);
        // Ensure the frames are visible even after re-render.
        refreshFrames();
        animHandler.post(tick);
    }

    private static int dp(float v) {
        return HorizonsKit.dp(v);
    }
}
