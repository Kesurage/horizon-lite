// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;

/** Read-only, dialog-scoped SAF preview. Android decoders are not the LÖVE runtime. */
final class NodeAssetPreview extends LinearLayout {
    private static final int MAX_BITMAP_EDGE = 2048;
    private final Activity activity;
    private final ProjectStorage storage;
    private final boolean audio;
    private final BooleanSupplier current;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final TextView status, play, stop;
    private final SeekBar progress;
    private final ImageSample sample;
    private TextView frameMode, frameHint;
    private java.util.function.Consumer<String> frameSelection;
    private int[] sequence;
    private boolean customFrames;
    private ExecutorService worker;
    private Future<?> pending;
    private String path;
    private int generation, frameWidth, frameHeight, frames;
    private double fps;
    private boolean seeking;
    private Bitmap bitmap;
    private int sourceWidth, sourceHeight;
    private Runnable previewChanged;
    private MediaPlayer player;
    private final Runnable loadImage = this::requestImage;
    private final Runnable loadAudio = this::prepareAudio;
    private final Runnable tick = this::updateAudioProgress;

    NodeAssetPreview(Activity activity, ProjectStorage storage, boolean audio, BooleanSupplier current,
                     java.util.function.Consumer<SeekBar> sliderStyle) {
        super(activity);
        this.activity = activity;
        this.storage = storage;
        this.audio = audio;
        this.current = current;
        setOrientation(VERTICAL);
        setPadding(dp(8), dp(8), dp(8), dp(8));
        setBackground(surface(Workspace.COLOR_FIELD));
        addView(label(activity.getString(R.string.cl_node_asset_preview), 13, Workspace.COLOR_TEXT));
        status = label(activity.getString(R.string.cl_node_graphic_unavailable), 11, Workspace.COLOR_MUTED);
        status.setPadding(0, dp(5), 0, dp(5));
        if (audio) {
            sample = null;
            LinearLayout controls = new LinearLayout(activity);
            controls.setGravity(Gravity.CENTER_VERTICAL);
            play = control(R.string.cl_node_audio_play);
            stop = control(R.string.cl_node_audio_stop);
            controls.addView(play, new LayoutParams(0, dp(42), 1f));
            LayoutParams stopParams = new LayoutParams(0, dp(42), 1f);
            stopParams.leftMargin = dp(6);
            controls.addView(stop, stopParams);
            addView(controls);
            progress = new SeekBar(activity);
            progress.setMax(1);
            progress.setProgressTintList(null);
            progress.setProgressBackgroundTintList(null);
            progress.setThumbTintList(null);
            sliderStyle.accept(progress);
            addView(progress, new LayoutParams(-1, dp(36)));
            progress.setContentDescription(activity.getString(R.string.cl_node_asset_preview));
            progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onStartTrackingTouch(SeekBar bar) { seeking = true; }
                @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                    if (fromUser && !seeking) seekAudio(value);
                }
                @Override public void onStopTrackingTouch(SeekBar bar) {
                    seeking = false;
                    seekAudio(bar.getProgress());
                }
            });
            play.setOnClickListener(v -> toggleAudio());
            stop.setOnClickListener(v -> stopAudio());
        } else {
            play = stop = null;
            progress = null;
            sample = new ImageSample();
            sample.setContentDescription(activity.getString(R.string.cl_node_asset_preview));
            addView(sample, new LayoutParams(-1, dp(160)));
        }
        addView(status);
        refreshControls();
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private GradientDrawable surface(int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), Workspace.COLOR_BORDER);
        return bg;
    }

    private TextView label(String text, int size, int color) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private TextView control(int title) {
        TextView view = label(activity.getString(title), 12, Workspace.COLOR_FOLDER);
        view.setGravity(Gravity.CENTER);
        view.setBackground(surface(Workspace.COLOR_PANEL));
        view.setClickable(true);
        view.setFocusable(true);
        return view;
    }

    void setFrameSelectionListener(java.util.function.Consumer<String> listener) {
        if (audio || frameSelection != null) return;
        frameSelection = listener;
        frameMode = control(R.string.cl_node_animation_select_frames);
        addView(frameMode, new LayoutParams(-1, dp(38)));
        // Animation forms have four parameter rows; keep the preview within their height.
        sample.getLayoutParams().height = dp(116);
        frameHint = label(activity.getString(R.string.cl_node_animation_select_hint), 11, Workspace.COLOR_MUTED);
        frameHint.setPadding(0, dp(4), 0, 0);
        addView(frameHint);
        frameMode.setOnClickListener(v -> {
            if (customFrames) frameSelection.accept(null);
            else if (bitmap != null && validFrames() && frames > 0) {
                int[] selected = new int[frames];
                for (int i = 0; i < frames; i++) selected[i] = i + 1;
                publishSelection(selected);
            }
        });
        updateFrameControls();
    }

    void setRequest(String relative, int w, int h, int count, double speed, int[] selected, boolean custom) {
        boolean changed = !Objects.equals(path, relative);
        boolean geometryChanged = frameWidth != w || frameHeight != h || frames != count || fps != speed
                || !java.util.Arrays.equals(sequence, selected) || customFrames != custom;
        sequence = selected == null ? null : selected.clone();
        customFrames = custom;
        path = relative;
        frameWidth = w;
        frameHeight = h;
        frames = count;
        fps = speed;
        if (changed) {
            cancelPending();
            releaseAudio();
            releaseImage();
        }
        if (audio) {
            if (changed) scheduleAudio();
        } else if (changed || geometryChanged) {
            if (bitmap != null) showImageStatus();
            else scheduleImage();
            sample.invalidate();
        }
        updateFrameControls();
    }

    void setPreviewChangedListener(Runnable listener) { previewChanged = listener; }
    Bitmap previewBitmap() { return bitmap; }
    int previewSourceWidth() { return sourceWidth; }
    int previewSourceHeight() { return sourceHeight; }
    int previewFrameWidth() { return frameWidth; }
    int previewFrameHeight() { return frameHeight; }
    int previewFrameCount() { return frames; }
    double previewFps() { return fps; }
    int previewFrameAt(int index) { return frameAt(index); }
    boolean previewFramesValid() { return bitmap != null && validFrames(); }

    private void updateFrameControls() {
        if (frameMode == null) return;
        frameMode.setText(customFrames ? R.string.cl_node_animation_first_frames
                : R.string.cl_node_animation_select_frames);
        boolean enabled = customFrames || (bitmap != null && frames > 0 && validFrames());
        frameMode.setEnabled(enabled);
        frameMode.setAlpha(enabled ? 1f : .45f);
        frameHint.setVisibility(bitmap != null && validFrames() ? VISIBLE : GONE);
    }

    private int frameAt(int i) { return sequence == null ? i : sequence[i] - 1; }

    private void publishSelection(int[] selected) {
        if (frameSelection == null || selected.length == 0) return;
        String text = NodeGraph.frameSequenceText(selected);
        if (NodeGraph.frameSequence(text) == null) {
            CodeLoveNotice.show(activity, R.string.cl_node_invalid_parameter);
            return;
        }
        frameSelection.accept(text);
    }

    private void toggleFrame(int index) {
        if (frameSelection == null || frames <= 0 || !validFrames()) return;
        java.util.ArrayList<Integer> order = new java.util.ArrayList<>();
        boolean found = false;
        for (int i = 0; i < frames; i++) {
            int n = frameAt(i) + 1;
            if (n == index) found = true;
            else order.add(n);
        }
        if (!found) order.add(index);
        if (order.isEmpty()) return;
        int[] selected = new int[order.size()];
        for (int i = 0; i < selected.length; i++) selected[i] = order.get(i);
        publishSelection(selected);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        worker = Executors.newSingleThreadExecutor();
        if (!audio) scheduleImage();
        else scheduleAudio();
    }

    @Override protected void onDetachedFromWindow() {
        cancelPending();
        releaseAudio();
        releaseImage();
        if (worker != null) { worker.shutdownNow(); worker = null; }
        super.onDetachedFromWindow();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (audio && play != null) {
            if (focused) scheduleAudio();
            else resetAudio();
        } else if (!audio && focused && sample != null) sample.invalidate();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (audio && play != null) {
            if (visibility != VISIBLE) resetAudio();
            else if (hasWindowFocus()) scheduleAudio();
        } else if (!audio && visibility == VISIBLE && sample != null) sample.invalidate();
    }

    private boolean active() {
        return isAttachedToWindow() && current.getAsBoolean() && !activity.isFinishing()
                && !activity.isDestroyed();
    }

    private void cancelPending() {
        generation++;
        main.removeCallbacks(loadImage);
        main.removeCallbacks(loadAudio);
        if (pending != null) { pending.cancel(true); pending = null; }
    }

    private void scheduleImage() {
        main.removeCallbacks(loadImage);
        if (path == null || storage == null) {
            status.setText(R.string.cl_node_graphic_unavailable);
            return;
        }
        status.setText(R.string.cl_node_asset_loading);
        if (worker != null) main.postDelayed(loadImage, 250);
    }

    /** Walk the existing SAF tree, verifying the chosen document identity before opening. */
    private Uri resolve(String relative) throws IOException {
        if (storage == null || relative == null) throw new IOException("No project asset");
        String[] parts = relative.split("/", -1);
        File directory = storage.getRoot();
        for (int i = 0; i < parts.length; i++) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("Preview cancelled");
            if (parts[i].isEmpty() || parts[i].equals(".") || parts[i].equals("..")
                    || parts[i].equals(NodeGraphStore.DIRECTORY)) throw new IOException("Invalid preview path");
            boolean last = i == parts.length - 1;
            ProjectStorage.Entry match = null;
            for (ProjectStorage.Entry entry : storage.list(directory)) {
                if (parts[i].equals(entry.name) && entry.directory != last) {
                    if (match != null) throw new IOException("Ambiguous asset");
                    match = entry;
                }
            }
            if (match == null) throw new IOException("Missing asset");
            storage.verifyExplorerDocument(match.file, match.documentId, match.directory);
            if (last) return storage.uriForExternalView(match.file);
            directory = match.file;
        }
        throw new IOException("Missing asset");
    }

    private void requestImage() {
        if (!active() || worker == null || path == null) return;
        if (pending != null && !pending.isDone()) return;
        final int ticket = generation;
        final String requested = path;
        pending = worker.submit(() -> {
            Bitmap decoded = null;
            int width = 0, height = 0;
            try {
                Uri uri = resolve(requested);
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                try (InputStream stream = activity.getContentResolver().openInputStream(uri)) {
                    if (stream == null) throw new IOException("Unreadable image");
                    BitmapFactory.decodeStream(stream, null, bounds);
                }
                width = bounds.outWidth; height = bounds.outHeight;
                if (width <= 0 || height <= 0) throw new IOException("Unsupported image");
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = 1;
                while ((long) Math.max(width, height) > (long) MAX_BITMAP_EDGE * options.inSampleSize)
                    options.inSampleSize *= 2;
                if (Thread.currentThread().isInterrupted()) throw new IOException("Preview cancelled");
                try (InputStream stream = activity.getContentResolver().openInputStream(uri)) {
                    if (stream == null) throw new IOException("Unreadable image");
                    decoded = BitmapFactory.decodeStream(stream, null, options);
                }
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                if (decoded != null) decoded.recycle();
                decoded = null;
            }
            final Bitmap result = decoded;
            final int originalWidth = width, originalHeight = height;
            main.post(() -> {
                if (ticket != generation || !active()) {
                    if (result != null) result.recycle();
                    return;
                }
                pending = null;
                releaseImage();
                bitmap = result;
                sourceWidth = originalWidth; sourceHeight = originalHeight;
                showImageStatus();
                updateFrameControls();
                sample.invalidate();
                if (previewChanged != null) previewChanged.run();
            });
        });
    }

    private boolean validFrames() {
        if (frames == 0) return true;
        if (frameWidth <= 0 || frameHeight <= 0 || fps <= 0 || !Double.isFinite(fps)) return false;
        long cols = sourceWidth / frameWidth, rows = sourceHeight / frameHeight;
        if (cols <= 0 || rows <= 0 || frames > cols * rows) return false;
        if (sequence != null) {
            if (sequence.length != frames) return false;
            for (int index : sequence) if (index < 1 || index > cols * rows) return false;
        }
        return true;
    }

    private void showImageStatus() {
        if (bitmap == null || !validFrames()) status.setText(R.string.cl_node_graphic_unavailable);
        else status.setText(sourceWidth + " × " + sourceHeight + " px"
                + (frames > 0 ? " · " + frames : ""));
    }

    private void releaseImage() {
        // A hardware display list may still hold the previously published bitmap.
        bitmap = null;
        sourceWidth = sourceHeight = 0;
        if (sample != null) sample.invalidate();
        updateFrameControls();
    }

    private void toggleAudio() {
        if (!active() || !hasWindowFocus() || player == null) return;
        try {
            if (player.isPlaying()) player.pause(); else player.start();
            updateAudioProgress();
        } catch (RuntimeException e) { failed(); }
    }

    private void seekAudio(int position) {
        if (player == null) return;
        try { player.seekTo(position); }
        catch (RuntimeException e) { failed(); }
    }

    private void stopAudio() {
        if (player == null) return;
        try {
            if (player.isPlaying()) player.pause();
            player.seekTo(0);
            progress.setProgress(0);
            updateAudioProgress();
        } catch (RuntimeException e) { failed(); }
    }

    private void scheduleAudio() {
        main.removeCallbacks(loadAudio);
        if (player != null || pending != null) return;
        refreshControls();
        if (path == null || storage == null) {
            status.setText(R.string.cl_node_graphic_unavailable);
            return;
        }
        status.setText(R.string.cl_node_asset_loading);
        if (worker != null && hasWindowFocus()) main.postDelayed(loadAudio, 250);
    }

    private void prepareAudio() {
        if (!active() || !hasWindowFocus() || path == null || storage == null || worker == null
                || player != null || pending != null) return;
        final int ticket = ++generation;
        final String requested = path;
        pending = worker.submit(() -> {
            MediaPlayer candidate = null;
            try {
                Uri uri = resolve(requested);
                if (Thread.currentThread().isInterrupted()) throw new IOException("Preview cancelled");
                candidate = new MediaPlayer();
                candidate.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
                candidate.setDataSource(activity, uri);
                candidate.prepare();
            } catch (IOException | RuntimeException e) {
                if (candidate != null) candidate.release();
                candidate = null;
            }
            final MediaPlayer ready = candidate;
            main.post(() -> {
                if (ticket != generation) {
                    if (ready != null) ready.release();
                    return;
                }
                pending = null;
                if (!active() || !hasWindowFocus() || !isShown()) {
                    if (ready != null) ready.release();
                    return;
                }
                if (ready == null) { failed(); return; }
                player = ready;
                player.setOnErrorListener((p, what, extra) -> {
                    if (player == p) failed();
                    return true;
                });
                player.setOnCompletionListener(p -> {
                    if (player == p) updateAudioProgress();
                });
                player.setOnSeekCompleteListener(p -> {
                    if (player == p) updateAudioProgress();
                });
                // Preparing verifies the file; sound starts only after an explicit tap.
                updateAudioProgress();
            });
        });
    }

    private void updateAudioProgress() {
        main.removeCallbacks(tick);
        if (player == null) return;
        try {
            if (!isShown() || !active()) { resetAudio(); return; }
            int duration = Math.max(0, player.getDuration());
            int position = Math.max(0, player.getCurrentPosition());
            progress.setMax(Math.max(1, duration));
            if (!seeking) progress.setProgress(position);
            progress.setEnabled(duration > 0);
            progress.setAlpha(duration > 0 ? 1f : .45f);
            status.setText(clock(position) + " / " + clock(duration));
            boolean playing = player.isPlaying();
            play.setText(playing ? R.string.cl_node_audio_pause : R.string.cl_node_audio_play);
            play.setEnabled(true);
            play.setAlpha(1f);
            stop.setEnabled(playing || position > 0);
            stop.setAlpha(stop.isEnabled() ? 1f : .45f);
            if (playing) main.postDelayed(tick, 250);
        } catch (RuntimeException e) { failed(); }
    }

    private String clock(int milliseconds) {
        int seconds = milliseconds / 1000;
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }

    private void releaseAudio() {
        main.removeCallbacks(tick);
        if (player != null) {
            player.release();
            player = null;
        }
        seeking = false;
        if (progress != null) {
            progress.setProgress(0);
            progress.setMax(1);
        }
    }

    private void resetAudio() {
        cancelPending();
        releaseAudio();
        status.setText(path == null ? R.string.cl_node_graphic_unavailable
                : R.string.cl_node_asset_preview_note);
        refreshControls();
    }

    private void failed() {
        cancelPending();
        releaseAudio();
        status.setText(R.string.cl_node_graphic_unavailable);
        refreshControls();
    }

    private void refreshControls() {
        if (!audio) return;
        boolean available = player != null;
        play.setText(R.string.cl_node_audio_play);
        play.setEnabled(available);
        play.setAlpha(available ? 1f : .45f);
        stop.setEnabled(false);
        stop.setAlpha(.45f);
        progress.setEnabled(false);
        progress.setAlpha(.45f);
    }

    private final class ImageSample extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect source = new Rect();
        private final RectF target = new RectF();
        private final RectF sheetRect = new RectF();
        private float downX, downY;
        private boolean tapped;

        ImageSample() { super(activity); paint.setFilterBitmap(false); }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (frameSelection == null || bitmap == null || frames <= 0 || !validFrames()) return false;
            float x = event.getX(), y = event.getY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    tapped = sheetRect.contains(x, y);
                    downX = x; downY = y;
                    return tapped;
                case MotionEvent.ACTION_MOVE:
                    if (Math.hypot(x - downX, y - downY) > ViewConfiguration.get(activity).getScaledTouchSlop())
                        tapped = false;
                    return true;
                case MotionEvent.ACTION_UP:
                    if (tapped && sheetRect.contains(x, y)) {
                        int cols = sourceWidth / frameWidth, rows = sourceHeight / frameHeight;
                        int col = (int) ((x - sheetRect.left) * sourceWidth / sheetRect.width() / frameWidth);
                        int row = (int) ((y - sheetRect.top) * sourceHeight / sheetRect.height() / frameHeight);
                        long index = (long) row * cols + col + 1;
                        if (col >= 0 && col < cols && row >= 0 && row < rows && index <= Integer.MAX_VALUE) {
                            toggleFrame((int) index);
                            performClick();
                        }
                    }
                    tapped = false;
                    return true;
                case MotionEvent.ACTION_CANCEL: tapped = false; return true;
                default: return true;
            }
        }

        @Override public boolean performClick() { super.performClick(); return true; }

        private void fit(RectF out, float width, float height, float top, float bottom) {
            float scale = Math.min((getWidth() - dp(8)) / width, (bottom - top) / height);
            float w = width * Math.max(0, scale), h = height * Math.max(0, scale);
            float x = (getWidth() - w) / 2, y = (top + bottom - h) / 2;
            out.set(x, y, x + w, y + h);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawColor(Workspace.COLOR_PANEL);
            Bitmap image = bitmap;
            sheetRect.setEmpty();
            if (image == null || image.isRecycled() || !validFrames() || getWidth() <= dp(8)) return;
            float split = frames > 0 ? getHeight() * .54f : getHeight();
            paint.setStyle(Paint.Style.FILL);
            fit(target, sourceWidth, sourceHeight, dp(3), split - dp(3));
            canvas.drawBitmap(image, null, target, paint);
            sheetRect.set(target);
            if (frames <= 0) return;
            int cols = sourceWidth / frameWidth, rows = sourceHeight / frameHeight;
            float dx = target.width() * frameWidth / sourceWidth;
            float dy = target.height() * frameHeight / sourceHeight;
            int index = frameAt((int) ((SystemClock.uptimeMillis() * fps / 1000.0) % frames));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            if (dx >= dp(6) && dy >= dp(6)) {
                paint.setColor(Workspace.COLOR_MUTED);
                for (int col = 0; col <= cols; col++)
                    canvas.drawLine(target.left + col * dx, target.top, target.left + col * dx,
                            target.top + rows * dy, paint);
                for (int row = 0; row <= rows; row++)
                    canvas.drawLine(target.left, target.top + row * dy, target.left + cols * dx,
                            target.top + row * dy, paint);
            }
            paint.setColor(Workspace.COLOR_FOLDER);
            if (dx >= dp(3) && dy >= dp(3)) {
                for (int i = 0; i < frames; i++) {
                    int n = frameAt(i), col = n % cols, row = n / cols;
                    canvas.drawRect(target.left + col * dx, target.top + row * dy,
                            target.left + (col + 1) * dx, target.top + (row + 1) * dy, paint);
                }
            }
            int col = index % cols, row = index / cols;
            paint.setStrokeWidth(dp(2));
            canvas.drawRect(target.left + col * dx, target.top + row * dy,
                    target.left + (col + 1) * dx, target.top + (row + 1) * dy, paint);
            int left = (int) ((long) col * frameWidth * image.getWidth() / sourceWidth);
            int top = (int) ((long) row * frameHeight * image.getHeight() / sourceHeight);
            int right = (int) ((long) (col + 1) * frameWidth * image.getWidth() / sourceWidth);
            int bottom = (int) ((long) (row + 1) * frameHeight * image.getHeight() / sourceHeight);
            source.set(left, top, Math.min(image.getWidth(), Math.max(left + 1, right)),
                    Math.min(image.getHeight(), Math.max(top + 1, bottom)));
            fit(target, frameWidth, frameHeight, split + dp(4), getHeight() - dp(4));
            paint.setStyle(Paint.Style.FILL);
            canvas.drawBitmap(image, source, target, paint);
            if (isShown() && hasWindowFocus() && getWindowVisibility() == VISIBLE)
                postInvalidateDelayed(33);
        }
    }
}
