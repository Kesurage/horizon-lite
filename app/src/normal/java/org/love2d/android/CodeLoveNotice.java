package org.love2d.android;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;

/** In-window notifications for the editor, including its own modal dialogs. */
final class CodeLoveNotice {
    private enum Tone { INFO, SUCCESS, ERROR }
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ArrayList<WeakReference<HostDialog>> DIALOGS = new ArrayList<>();
    private static Notice current;

    private CodeLoveNotice() {}

    static void show(Activity activity, int message) {
        show(activity, activity.getText(message));
    }

    static void show(Activity activity, CharSequence message) {
        post(activity, message, Tone.INFO);
    }

    static void success(Activity activity, int message) {
        post(activity, activity.getText(message), Tone.SUCCESS);
    }

    static void error(Activity activity, int message) {
        post(activity, activity.getText(message), Tone.ERROR);
    }

    static void error(Activity activity, CharSequence message) {
        post(activity, message, Tone.ERROR);
    }

    private static void post(Activity activity, CharSequence message, Tone tone) {
        if (message == null || message.length() == 0) return;
        final String text = message.toString();
        // Resolve the window after the triggering action has completed, including
        // a dialog dismiss or show in the same UI callback.
        MAIN.post(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            FrameLayout host = findHost(activity);
            if (host == null || !host.isAttachedToWindow()) return;
            if (current != null) current.remove();
            current = new Notice(activity, host, text, tone);
            current.attach();
        });
    }

    static void clear(Activity activity) {
        if (current != null && current.owner == activity) current.remove();
    }

    /** Use the most recently shown CodeLove modal, not the activity behind it. */
    private static FrameLayout findHost(Activity activity) {
        for (int i = DIALOGS.size() - 1; i >= 0; i--) {
            HostDialog dialog = DIALOGS.get(i).get();
            if (dialog == null || !dialog.isShowing()) {
                DIALOGS.remove(i);
                continue;
            }
            if (dialog.getOwnerActivity() == activity) {
                Window window = dialog.getWindow();
                if (window != null && window.getDecorView() instanceof FrameLayout) {
                    return (FrameLayout) window.getDecorView();
                }
            }
        }
        Window window = activity.getWindow();
        return window != null && window.getDecorView() instanceof FrameLayout
            ? (FrameLayout) window.getDecorView() : null;
    }

    /** Tracks modal lifecycle without taking over any caller's dismiss listener. */
    static final class HostDialog extends Dialog {
        HostDialog(Activity activity) {
            super(activity);
            setOwnerActivity(activity);
            Window window = getWindow();
            if (window != null) {
                window.setWindowAnimations(R.style.HorizonDialogAnim);
            }
        }

        @Override protected void onStart() {
            super.onStart();
            for (int i = DIALOGS.size() - 1; i >= 0; i--) {
                HostDialog dialog = DIALOGS.get(i).get();
                if (dialog == null || dialog == this) DIALOGS.remove(i);
            }
            DIALOGS.add(new WeakReference<>(this));
            clear(getOwnerActivity());
        }

        @Override protected void onStop() {
            for (int i = DIALOGS.size() - 1; i >= 0; i--) {
                HostDialog dialog = DIALOGS.get(i).get();
                if (dialog == null || dialog == this) DIALOGS.remove(i);
            }
            Window window = getWindow();
            if (current != null && window != null && current.host == window.getDecorView()) {
                current.remove();
            }
            super.onStop();
        }
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    /** Limit only the viewport, never the number of lines or the text itself. */
    private static final class MessageScroll extends ScrollView {
        private int maxHeight = Integer.MAX_VALUE;

        MessageScroll(Context context) {
            super(context);
            setFillViewport(false);
        }

        void setMaxHeight(int height) {
            if (maxHeight != height) {
                maxHeight = height;
                requestLayout();
            }
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int mode = MeasureSpec.getMode(heightSpec);
            int height = mode == MeasureSpec.UNSPECIFIED ? maxHeight
                : Math.min(MeasureSpec.getSize(heightSpec), maxHeight);
            super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST));
        }
    }

    private static final class Notice implements ViewTreeObserver.OnGlobalLayoutListener,
            View.OnAttachStateChangeListener {
        final Activity owner;
        final FrameLayout host;
        final LinearLayout card;
        final MessageScroll scroll;
        final TextView message;
        final int timeout;
        final Runnable expiry = this::remove;
        boolean removed;
        boolean scrolling;
        boolean timerArmed;

        Notice(Activity owner, FrameLayout host, String text, Tone tone) {
            this.owner = owner;
            this.host = host;
            int accent = tone == Tone.ERROR ? Workspace.COLOR_DANGER : Workspace.COLOR_FOLDER;
            card = new LinearLayout(owner);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(owner, 12), dp(owner, 10), dp(owner, 6), dp(owner, 10));
            GradientDrawable background = new GradientDrawable();
            background.setColor(Workspace.COLOR_PANEL);
            background.setCornerRadius(dp(owner, 12));
            background.setStroke(Math.max(1, dp(owner, 1)), Workspace.COLOR_BORDER);
            card.setBackground(background);
            card.setElevation(dp(owner, 12));
            card.setClipToOutline(true);

            FrameLayout marker = new FrameLayout(owner);
            if (tone == Tone.SUCCESS) {
                WorkspaceIconView check = new WorkspaceIconView(owner,
                    WorkspaceIconView.CHECK, accent);
                marker.addView(check, new FrameLayout.LayoutParams(
                    dp(owner, 18), dp(owner, 18), Gravity.CENTER));
            } else {
                TextView symbol = new TextView(owner);
                symbol.setText(tone == Tone.ERROR ? "!" : "i");
                symbol.setTextSize(15);
                symbol.setTypeface(Typeface.DEFAULT_BOLD);
                symbol.setTextColor(accent);
                symbol.setGravity(Gravity.CENTER);
                marker.addView(symbol, new FrameLayout.LayoutParams(-1, -1));
            }
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(android.graphics.Color.TRANSPARENT);
            ring.setStroke(Math.max(1, dp(owner, 1)), accent);
            marker.setBackground(ring);
            marker.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams mark = new LinearLayout.LayoutParams(dp(owner, 24), dp(owner, 24));
            mark.rightMargin = dp(owner, 10);
            card.addView(marker, mark);

            scroll = new MessageScroll(owner);
            message = new TextView(owner);
            message.setText(text);
            message.setTextSize(14);
            message.setTextColor(Workspace.COLOR_TEXT);
            message.setLineSpacing(dp(owner, 2), 1f);
            message.setPadding(0, dp(owner, 4), dp(owner, 4), dp(owner, 4));
            message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            scroll.addView(message, new FrameLayout.LayoutParams(-1, -2));
            card.addView(scroll, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView close = new TextView(owner);
            close.setText("×");
            close.setTextSize(22);
            close.setTextColor(Workspace.COLOR_MUTED);
            close.setGravity(Gravity.CENTER);
            close.setContentDescription(owner.getText(R.string.cl_close));
            close.setFocusable(true);
            close.setOnClickListener(v -> remove());
            card.addView(close, new LinearLayout.LayoutParams(dp(owner, 44), dp(owner, 44)));

            int base = Math.max(3500, Math.min(15000, 2000 + text.length() * 65));
            AccessibilityManager accessibility =
                (AccessibilityManager) owner.getSystemService(Context.ACCESSIBILITY_SERVICE);
            timeout = Build.VERSION.SDK_INT >= 29 && accessibility != null
                ? accessibility.getRecommendedTimeoutMillis(base,
                    AccessibilityManager.FLAG_CONTENT_TEXT | AccessibilityManager.FLAG_CONTENT_CONTROLS)
                : base;
        }

        void attach() {
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -2,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            params.leftMargin = dp(owner, 8);
            params.rightMargin = dp(owner, 8);
            params.bottomMargin = dp(owner, 8);
            host.addView(card, params);
            host.addOnAttachStateChangeListener(this);
            host.getViewTreeObserver().addOnGlobalLayoutListener(this);
            onGlobalLayout();
        }

        @Override public void onGlobalLayout() {
            if (removed || host.getWidth() <= 0 || host.getHeight() <= 0) return;
            Rect visible = new Rect();
            host.getWindowVisibleDisplayFrame(visible);
            int[] location = new int[2];
            host.getLocationOnScreen(location);
            int top = Math.max(location[1], visible.top);
            int bottom = Math.min(location[1] + host.getHeight(), visible.bottom);
            if (bottom <= top) return;
            int margin = dp(owner, 8);
            int bottomMargin = Math.max(0, location[1] + host.getHeight() - bottom) + margin;
            int width = Math.max(1, Math.min(host.getWidth() - 2 * margin, dp(owner, 480)));
            // Leave space for the outer card and the close action. A long message
            // remains readable by scrolling even in a narrow landscape IME area.
            scroll.setMaxHeight(Math.max(1, bottom - top - 2 * margin - dp(owner, 20)));
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) card.getLayoutParams();
            if (params.width != width || params.bottomMargin != bottomMargin) {
                params.width = width;
                params.bottomMargin = bottomMargin;
                card.setLayoutParams(params);
            }
            if (scroll.getHeight() > 0 && message.getHeight() > 0) {
                boolean overflow = message.getHeight() > scroll.getHeight();
                if (overflow && !scrolling) {
                    scrolling = true;
                    MAIN.removeCallbacks(expiry);
                    timerArmed = false;
                } else if (!overflow && !timerArmed) {
                    scrolling = false;
                    timerArmed = true;
                    MAIN.postDelayed(expiry, timeout);
                }
            }
        }

        void remove() {
            if (removed) return;
            removed = true;
            MAIN.removeCallbacks(expiry);
            host.removeOnAttachStateChangeListener(this);
            if (host.getViewTreeObserver().isAlive()) {
                host.getViewTreeObserver().removeOnGlobalLayoutListener(this);
            }
            if (card.getParent() == host) host.removeView(card);
            if (current == this) current = null;
        }

        @Override public void onViewAttachedToWindow(View view) {}
        @Override public void onViewDetachedFromWindow(View view) { remove(); }
    }
}
