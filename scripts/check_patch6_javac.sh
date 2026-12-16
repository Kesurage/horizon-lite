#!/usr/bin/env bash
# Patch 6 compile check: regenerate android stubs (sandbox /tmp is recycled
# between sessions) and javac the four patched files. Zero direct errors =
# clean. Writes stubs to /tmp/javac-stubs.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
STUBS=/tmp/javac-stubs
rm -rf "$STUBS" && mkdir -p "$STUBS"

mk() { # mk <path> <content>
  mkdir -p "$(dirname "$STUBS/$1")"
  printf '%s\n' "$2" > "$STUBS/$1"
}

mk android/content/Context.java 'package android.content;
public abstract class Context {
    public android.content.SharedPreferences getSharedPreferences(String n, int m) { return null; }
    public Object getSystemService(String n) { return null; }
    public java.io.FileOutputStream openFileOutput(String n, int m) throws java.io.IOException { return null; }
    public static final int MODE_PRIVATE = 0;
}'
mk android/content/SharedPreferences.java 'package android.content;
public interface SharedPreferences {
    String getString(String k, String d);
    boolean getBoolean(String k, boolean d);
    boolean contains(String k);
    Editor edit();
    interface Editor {
        Editor putString(String k, String v);
        Editor putBoolean(String k, boolean v);
        Editor remove(String k);
        boolean commit();
        void apply();
    }
}'
mk android/app/Activity.java 'package android.app;
public class Activity extends android.content.Context {
    public void runOnUiThread(Runnable r) {}
    public boolean isFinishing() { return false; }
    public android.view.Window getWindow() { return null; }
    public boolean isDestroyed() { return false; }
    public void startActivity(android.content.Intent i) {}
    public android.content.Intent getIntent() { return null; }
    public android.content.res.Resources getResources() { return null; }
    public void startActivityForResult(android.content.Intent i, int c) {}
}'
mk android/app/Dialog.java 'package android.app;
public class Dialog {
    public void setContentView(android.view.View v) {}
    public void show() {}
    public void dismiss() {}
    public boolean isShowing() { return true; }
    public android.view.Window getWindow() { return null; }
    public void setCanceledOnTouchOutside(boolean b) {}
    public void setCancelable(boolean b) {}
}'
mk android/widget/Toast.java 'package android.widget;
public class Toast {
    public static Toast makeText(android.content.Context c, CharSequence s, int d) { return new Toast(); }
    public void show() {}
}'
mk android/util/Log.java 'package android.util;
public class Log {
    public static int d(String t, String m) { return 0; }
    public static int i(String t, String m) { return 0; }
    public static int e(String t, String m) { return 0; }
    public static int e(String t, String m, Throwable tr) { return 0; }
}'
mk android/view/View.java 'package android.view;
public class View {
    public interface OnClickListener { void onClick(View v); }
    public void setOnClickListener(OnClickListener l) {}
    public void setVisibility(int v) {}
    public boolean post(Runnable r) { return true; }
    public boolean postDelayed(Runnable r, long d) { return true; }
    public void removeCallbacks(Runnable r) {}
    public android.content.Context getContext() { return null; }
    public void setClickable(boolean b) {}
    public View getRootView() { return this; }
    public void getWindowVisibleDisplayFrame(android.graphics.Rect r) {}
}'
mk android/view/ViewGroup.java 'package android.view;
public abstract class ViewGroup extends View {
    public static class LayoutParams {
        public int width, height, leftMargin, topMargin, rightMargin, bottomMargin;
        public LayoutParams(int w, int h) { width = w; height = h; }
    }
    public void addView(View child) {}
    public void addView(View child, android.view.ViewGroup.LayoutParams p) {}
    public void removeAllViews() {}
}'
mk android/view/ViewTreeObserver.java 'package android.view;
public class ViewTreeObserver {
    public void addOnGlobalLayoutListener(OnGlobalLayoutListener l) {}
    public interface OnGlobalLayoutListener { void onGlobalLayout(); }
}'
mk android/view/Window.java 'package android.view;
public class Window {
    public void setBackgroundDrawable(android.graphics.drawable.Drawable d) {}
    public void setDimAmount(float f) {}
    public void addFlags(int f) {}
    public void setLayout(int w, int h) {}
    public void setSoftInputMode(int m) {}
    public android.view.View getDecorView() { return null; }
    public static final int SOFT_INPUT_ADJUST_RESIZE = 16;
    public static final int SOFT_INPUT_STATE_HIDDEN = 2;
    public static final int SOFT_INPUT_STATE_ALWAYS_VISIBLE = 5;
    public static final int SOFT_INPUT_ADJUST_PAN = 32;
}'
mk android/widget/TextView.java 'package android.widget;
public class TextView extends android.view.View {
    public CharSequence getText() { return ""; }
    public void setText(CharSequence c) {}
    public void setTextSize(float s) {}
    public void setTextColor(int c) {}
    public void setTypeface(android.graphics.Typeface t) {}
    public void setPadding(int l, int t, int r, int b) {}
    public void setHint(CharSequence h) {}
}'
mk android/widget/Button.java 'package android.widget;
public class Button extends TextView {
    public void setAllCaps(boolean b) {}
    public void setBackground(android.graphics.drawable.Drawable d) {}
    public void setOnLongClickListener(OnLongClickListener l) {}
    public interface OnLongClickListener { boolean onLongClick(android.view.View v); }
}'
mk android/widget/EditText.java 'package android.widget;
public class EditText extends TextView {
    public void setSingleLine(boolean b) {}
    public void setInputType(int t) {}
    public void addTextChangedListener(android.text.TextWatcher w) {}
    public void setMaxLines(int m) {}
}'
mk android/widget/CheckBox.java 'package android.widget;
public class CheckBox extends TextView {
    public boolean isChecked() { return false; }
    public void setChecked(boolean b) {}
    public void setOnCheckedChangeListener(OnCheckedChangeListener l) {}
    public interface OnCheckedChangeListener { void onCheckedChanged(CheckBox b, boolean c); }
}'
mk android/widget/LinearLayout.java 'package android.widget;
public class LinearLayout extends android.view.ViewGroup {
    public static final int VERTICAL = 1, HORIZONTAL = 0;
    public static class LayoutParams extends android.view.ViewGroup.LayoutParams {
        public float weight;
        public LayoutParams(int w, int h) { super(w, h); }
        public LayoutParams(int w, int h, float wt) { super(w, h); weight = wt; }
    }
    public void setOrientation(int o) {}
    public void setGravity(int g) {}
    public void addView(android.view.View child, LayoutParams p) {}
    public void addView(android.view.View child, android.view.ViewGroup.LayoutParams p) {}
}'
mk android/widget/ScrollView.java 'package android.widget;
public class ScrollView extends android.view.ViewGroup {
    public void addView(android.view.View child, android.view.ViewGroup.LayoutParams p) {}
    public void fullScroll(int dir) {}
    public static final int FOCUS_DOWN = 130;
}'
mk android/graphics/Typeface.java 'package android.graphics;
public class Typeface {
    public static final Typeface DEFAULT_BOLD = new Typeface();
    public static final Typeface MONOSPACE = new Typeface();
}'
mk android/graphics/Color.java 'package android.graphics;
public class Color { public static final int TRANSPARENT = 0; }'
mk android/graphics/Rect.java 'package android.graphics;
public class Rect { public int left, top, right, bottom; public int width() { return 0; } public int height() { return 0; } }'
mk android/graphics/drawable/Drawable.java 'package android.graphics.drawable;
public class Drawable {}'
mk android/graphics/drawable/ColorDrawable.java 'package android.graphics.drawable;
public class ColorDrawable extends Drawable { public ColorDrawable(int c) {} }'
mk android/graphics/drawable/GradientDrawable.java 'package android.graphics.drawable;
public class GradientDrawable extends Drawable { public void setOrientation(android.graphics.drawable.GradientDrawable.Orientation o) {} public static enum Orientation { BL_TR } }'
mk android/text/InputType.java 'package android.text;
public class InputType { public static final int TYPE_CLASS_TEXT = 1; public static final int TYPE_TEXT_VARIATION_PASSWORD = 128; }'
mk android/text/TextWatcher.java 'package android.text;
public interface TextWatcher {
    void beforeTextChanged(CharSequence s, int a, int b, int c);
    void onTextChanged(CharSequence s, int a, int b, int c);
    void afterTextChanged(Editable s);
}'
mk android/text/Editable.java 'package android.text;
public interface Editable extends CharSequence {}'
mk android/content/Intent.java 'package android.content;
public class Intent {
    public Intent() {}
    public Intent(String a) {}
    public Intent addCategory(String c) { return this; }
    public Intent setType(String t) { return this; }
    public Intent addFlags(int f) { return this; }
    public String getAction() { return null; }
    public static final String ACTION_OPEN_DOCUMENT = "a";
    public static final String ACTION_OPEN_DOCUMENT_TREE = "b";
    public static final String CATEGORY_OPENABLE = "c";
    public static final int FLAG_GRANT_READ_URI_PERMISSION = 1;
}'
mk android/net/Uri.java 'package android.net;
public class Uri { public static Uri parse(String s) { return new Uri(); } }'
mk android/os/Handler.java 'package android.os;
public class Handler {
    public Handler(android.os.Looper l) {}
    public boolean post(Runnable r) { return true; }
    public boolean postDelayed(Runnable r, long d) { return true; }
    public void removeCallbacks(Runnable r) {}
    public void removeCallbacksAndMessages(Object t) {}
}'
mk android/os/Looper.java 'package android.os;
public class Looper { public static Looper getMainLooper() { return new Looper(); } }'
mk android/os/SystemClock.java 'package android.os;
public class SystemClock { public static long elapsedRealtimeNanos() { return 0; } }'
mk android/view/Gravity.java 'package android.view;
public class Gravity { public static final int RIGHT=5, LEFT=3, CENTER=17, CENTER_VERTICAL=16, CENTER_HORIZONTAL=1, TOP=48, BOTTOM=80; }'
mk android/view/WindowManager.java 'package android.view;
public class WindowManager {
    public static class LayoutParams { public int width, height, flags;
        public static final int FLAG_DIM_BEHIND=2, FLAG_FULLSCREEN=1024; }
}'
mk android/widget/Toast.java 'package android.widget;
public class Toast {
    public static Toast makeText(android.content.Context c, CharSequence s, int d) { return new Toast(); }
    public void show() {}
    public static final int LENGTH_SHORT = 0, LENGTH_LONG = 1;
}'
mk org/json/JSONObject.java 'package org.json;
public class JSONObject {
    public JSONObject() {}
    public JSONObject(String json) {}
    public String optString(String key, String def) { return def; }
    public Object opt(String key) { return null; }
    public JSONObject put(String key, Object v) { return this; }
    public org.json.JSONArray optJSONArray(String key) { return null; }
    public org.json.JSONArray getJSONArray(String key) { return new org.json.JSONArray(); }
    public JSONObject optJSONObject(String key) { return null; }
    public JSONObject getJSONObject(String key) { return new JSONObject(); }
    public boolean has(String key) { return false; }
    public Object get(String key) { return null; }
    public long optLong(String key, long def) { return def; }
    public int optInt(String key, int def) { return def; }
    public boolean optBoolean(String key) { return false; }
    public String getString(String key) { return ""; }
    public java.util.Iterator keys() { return java.util.Collections.emptyIterator(); }
}'
mk org/json/JSONArray.java 'package org.json;
public class JSONArray {
    public JSONArray() {}
    public JSONArray(String json) {}
    public int length() { return 0; }
    public JSONObject getJSONObject(int i) { return new JSONObject(); }
    public Object get(int i) { return null; }
    public Object opt(int i) { return null; }
    public JSONArray put(Object v) { return this; }
    public String optString(int i, String def) { return def; }
}'
mk android/view/MotionEvent.java 'package android.view;
public class MotionEvent {}'
mk android/view/KeyEvent.java 'package android.view;
public class KeyEvent { public static final int KEYCODE_VOLUME_UP=24, KEYCODE_VOLUME_DOWN=25, KEYCODE_VOLUME_MUTE=164; public int getKeyCode(){return 0;} }'
mk android/content/res/Resources.java 'package android.content.res;
public class Resources { public android.util.DisplayMetrics getDisplayMetrics() { return new android.util.DisplayMetrics(); } public android.content.res.Configuration getConfiguration() { return new android.content.res.Configuration(); } }'
mk android/util/DisplayMetrics.java 'package android.util;
public class DisplayMetrics { public int widthPixels, heightPixels; public float density; }'
mk android/view/ViewConfiguration.java 'package android.view;
public class ViewConfiguration {}'

echo "stubs: $(find "$STUBS" -name "*.java" | wc -l) files"

OUT=/tmp/javac-p6
rm -rf "$OUT" && mkdir -p "$OUT"
SDLDIR=app/src/main/cpp/megasource/libs/SDL3/android-project/app/src/main/java
~/jdk21/bin/javac -nowarn -d "$OUT" \
  -sourcepath "app/src/normal/java:$SDLDIR:$STUBS" \
  -encoding UTF-8 -cp "$STUBS" \
  app/src/normal/java/org/love2d/android/HorizonsWorkshop.java \
  app/src/normal/java/org/love2d/android/HorizonsGuide.java \
  app/src/normal/java/org/love2d/android/HorizonsRunLog.java \
  app/src/normal/java/org/love2d/android/GameActivity.java 2> /tmp/javac-p6.err

echo "--- errors in the touched files ---"
grep -E "^app/src/normal/java/org/love2d/android/(HorizonsWorkshop|HorizonsGuide|HorizonsRunLog|GameActivity)\.java:[0-9]+: error" /tmp/javac-p6.err | head -30
echo "--- total error lines ---"
grep -c "error:" /tmp/javac-p6.err || echo 0
echo "--- classes emitted ---"
ls "$OUT/org/love2d/android/" 2>/dev/null | grep -c '\.class$'
