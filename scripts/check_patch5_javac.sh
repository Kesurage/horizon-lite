#!/usr/bin/env bash
# Local javac syntax/semantics check for the Patch 5 files.
# Strategy: compile the five touched Horizons* files TOGETHER with the whole
# normal-flavor java source set, using minimal android/androidx/org.json stubs
# so javac can type-check cross-file references without an Android SDK.
# This catches the class of CI failures (missing members, bad types, bad
# overload resolution) that broke previous releases before they hit GitHub.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1   # repo root

WORK=/tmp/javac-patch5
rm -rf "$WORK" && mkdir -p "$WORK/stubs" "$WORK/out"

# ---- 1. minimal stubs for everything android the sources reference ------
gen_stub() {  # gen_stub <fqcn> <body>
  local fq="$1" body="$2"
  local path="$WORK/stubs/$(echo "$fq" | tr '.' '/')"
  mkdir -p "$(dirname "$path")"
  printf 'package %s; public %s\n' "${fq%.*}" "${fq##*.}: void marker();" > /dev/null
  {
    echo "package ${fq%.*};"
    echo "$body"
  } > "$path.java"
}

# android.* stubs (only the surface these files use)
mkdir -p "$WORK/stubs/android/content" "$WORK/stubs/android/app" \
         "$WORK/stubs/android/widget" "$WORK/stubs/android/view" \
         "$WORK/stubs/android/graphics" "$WORK/stubs/android/text" \
         "$WORK/stubs/android/os" "$WORK/stubs/android/util" \
         "$WORK/stubs/android/system" "$WORK/stubs/android/net" \
         "$WORK/stubs/org/json"

cat > "$WORK/stubs/android/content/Context.java" <<'EOF'
package android.content;
public abstract class Context {
    public android.content.SharedPreferences getSharedPreferences(String name, int mode) { return null; }
    public Object getSystemService(String name) { return null; }
    public java.io.InputStream openFileInput(String name) throws java.io.IOException { return null; }
    public java.io.FileOutputStream openFileOutput(String name, int mode) throws java.io.IOException { return null; }
    public static final int MODE_PRIVATE = 0;
}
EOF
cat > "$WORK/stubs/android/content/SharedPreferences.java" <<'EOF'
package android.content;
public interface SharedPreferences {
    String getString(String key, String def);
    boolean getBoolean(String key, boolean def);
    boolean contains(String key);
    Editor edit();
    interface Editor {
        Editor putString(String key, String value);
        Editor putBoolean(String key, boolean value);
        Editor remove(String key);
        boolean commit();
        void apply();
    }
}
EOF
cat > "$WORK/stubs/android/app/Activity.java" <<'EOF'
package android.app;
public class Activity extends android.content.Context {
    public void runOnUiThread(Runnable r) {}
    public boolean isFinishing() { return false; }
    public android.view.Window getWindow() { return null; }
    public android.view.View findViewById(int id) { return null; }
    public void finish() {}
    public boolean isDestroyed() { return false; }
    public void startActivity(android.content.Intent i) {}
    public android.content.Intent getIntent() { return null; }
    public java.lang.String getString(int resId) { return ""; }
    public android.content.res.Resources getResources() { return null; }
}
EOF
cat > "$WORK/stubs/android/widget/Toast.java" <<'EOF'
package android.widget;
public class Toast {
    public static Toast makeText(android.content.Context c, CharSequence s, int d) { return new Toast(); }
    public void show() {}
}
EOF
cat > "$WORK/stubs/android/util/Log.java" <<'EOF'
package android.util;
public class Log {
    public static int d(String tag, String msg) { return 0; }
    public static int i(String tag, String msg) { return 0; }
    public static int e(String tag, String msg) { return 0; }
    public static int e(String tag, String msg, Throwable t) { return 0; }
}
EOF
cat > "$WORK/stubs/android/view/View.java" <<'EOF'
package android.view;
public class View {
    public interface OnClickListener { void onClick(View v); }
    public void setOnClickListener(OnClickListener l) {}
    public void setVisibility(int v) {}
    public boolean post(Runnable r) { return true; }
    public boolean postDelayed(Runnable r, long d) { return true; }
    public void removeCallbacks(Runnable r) {}
    public android.content.Context getContext() { return null; }
    public void setClickable(boolean b) {}
    public int getWidth() { return 0; }
    public int getHeight() { return 0; }
    public void setLayoutParams(ViewGroup.LayoutParams p) {}
}
EOF
cat > "$WORK/stubs/android/view/ViewGroup.java" <<'EOF'
package android.view;
public abstract class ViewGroup extends View {
    public static class LayoutParams {
        public int width, height, leftMargin, topMargin, rightMargin, bottomMargin;
        public LayoutParams(int w, int h) { width = w; height = h; }
    }
    public void addView(View child) {}
    public void addView(View child, LayoutParams p) {}
    public void addView(View child, android.view.ViewGroup.LayoutParams p) {}
    public void removeAllViews() {}
    public void removeView(View child) {}
}
EOF
cat > "$WORK/stubs/android/widget/TextView.java" <<'EOF'
package android.widget;
public class TextView extends android.view.View {
    public CharSequence getText() { return ""; }
    public void setText(CharSequence c) {}
    public void setTextSize(float s) {}
    public void setTextColor(int c) {}
    public void setTypeface(android.graphics.Typeface t) {}
    public void setPadding(int l, int t, int r, int b) {}
    public void setHint(CharSequence h) {}
}
EOF
cat > "$WORK/stubs/android/widget/Button.java" <<'EOF'
package android.widget;
public class Button extends TextView {
    public void setAllCaps(boolean b) {}
    public void setBackground(android.graphics.drawable.Drawable d) {}
}
EOF
cat > "$WORK/stubs/android/widget/EditText.java" <<'EOF'
package android.widget;
public class EditText extends TextView {
    public void setSingleLine(boolean b) {}
    public void setInputType(int t) {}
    public void addTextChangedListener(android.text.TextWatcher w) {}
    public static final int TYPE_CLASS_TEXT = 1;
    public static final int TYPE_TEXT_VARIATION_PASSWORD = 128;
}
EOF
cat > "$WORK/stubs/android/widget/CheckBox.java" <<'EOF'
package android.widget;
public class CheckBox extends TextView {
    public boolean isChecked() { return false; }
    public void setChecked(boolean b) {}
    public void setOnCheckedChangeListener(OnCheckedChangeListener l) {}
    public interface OnCheckedChangeListener { void onCheckedChanged(CheckBox b, boolean c); }
}
EOF
cat > "$WORK/stubs/android/widget/LinearLayout.java" <<'EOF'
package android.widget;
public class LinearLayout extends android.view.ViewGroup {
    public static final int VERTICAL = 1, HORIZONTAL = 0;
    public static class LayoutParams extends android.view.ViewGroup.LayoutParams {
        public float weight;
        public LayoutParams(int w, int h) { super(w, h); }
        public LayoutParams(int w, int h, float wt) { super(w, h); weight = wt; }
    }
    public void setOrientation(int o) {}
    public void setGravity(int g) {}
    public void setPadding(int l, int t, int r, int b) {}
    public void addView(android.view.View child) {}
    public void addView(android.view.View child, android.view.ViewGroup.LayoutParams p) {}
    public void addView(android.view.View child, LayoutParams p) {}
}
EOF
cat > "$WORK/stubs/android/widget/ScrollView.java" <<'EOF'
package android.widget;
public class ScrollView extends android.view.ViewGroup {
    public void addView(android.view.View child) {}
    public void addView(android.view.View child, android.view.ViewGroup.LayoutParams p) {}
    public void fullScroll(int dir) {}
    public static final int FOCUS_DOWN = 130;
}
EOF
cat > "$WORK/stubs/android/app/Dialog.java" <<'EOF'
package android.app;
public class Dialog {
    public void setContentView(android.view.View v) {}
    public void show() {}
    public void dismiss() {}
    public boolean isShowing() { return true; }
    public android.view.Window getWindow() { return null; }
    public void setCanceledOnTouchOutside(boolean b) {}
    public void setCancelable(boolean b) {}
}
EOF
cat > "$WORK/stubs/android/view/Window.java" <<'EOF'
package android.view;
public class Window {
    public void setBackgroundDrawable(android.graphics.drawable.Drawable d) {}
    public void setDimAmount(float f) {}
    public void addFlags(int f) {}
    public void setLayout(int w, int h) {}
    public void setSoftInputMode(int m) {}
    public android.view.View getDecorView() { return null; }
}
EOF
cat > "$WORK/stubs/android/graphics/Typeface.java" <<'EOF'
package android.graphics;
public class Typeface {
    public static final Typeface DEFAULT_BOLD = new Typeface();
    public static final Typeface MONOSPACE = new Typeface();
}
EOF
cat > "$WORK/stubs/android/graphics/Color.java" <<'EOF'
package android.graphics;
public class Color { public static final int TRANSPARENT = 0; }
EOF
cat > "$WORK/stubs/android/text/TextWatcher.java" <<'EOF'
package android.text;
public interface TextWatcher {
    default void beforeTextChanged(CharSequence s, int a, int b, int c) {}
    default void onTextChanged(CharSequence s, int a, int b, int c) {}
    default void afterTextChanged(Editable s) {}
}
EOF
cat > "$WORK/stubs/android/text/Editable.java" <<'EOF'
package android.text;
public interface Editable extends CharSequence {}
EOF
cat > "$WORK/stubs/android/os/SystemClock.java" <<'EOF'
package android.os;
public class SystemClock { public static long elapsedRealtimeNanos() { return 0; } }
EOF
cat > "$WORK/stubs/org/json/JSONObject.java" <<'EOF'
package org.json;
public class JSONObject {
    public JSONObject() {}
    public JSONObject(String json) {}
    public String optString(String key, String def) { return def; }
    public String getString(String key) { return ""; }
    public Object opt(String key) { return null; }
    public JSONObject put(String key, Object v) { return this; }
    public org.json.JSONArray optJSONArray(String key) { return null; }
    public org.json.JSONArray getJSONArray(String key) { return new org.json.JSONArray(); }
    public JSONObject optJSONObject(String key) { return null; }
    public JSONObject getJSONObject(String key) { return new JSONObject(); }
    public boolean has(String key) { return false; }
}
EOF
cat > "$WORK/stubs/org/json/JSONArray.java" <<'EOF'
package org.json;
public class JSONArray {
    public JSONArray() {}
    public int length() { return 0; }
    public JSONObject getJSONObject(int i) { return new JSONObject(); }
    public Object get(int i) { return null; }
    public JSONArray put(Object v) { return this; }
}
EOF

echo "stubs generated"

# ---- 2. compile the five touched files together --------------------------
# NOTE: full cross-file type-checking needs the entire source set; we compile
# the touched files and let javac pull referenced sibling sources from the
# sourcepath where possible. Errors in UNRELATED files that reference deeper
# android APIs are expected — we filter output down to the touched files.
SRCDIR=app/src/normal/java
SDLDIR=app/src/main/cpp/megasource/libs/SDL3/android-project/app/src/main/java

find "$SRCDIR/org/love2d/android" -name '*.java' > "$WORK/sources.txt"

~/jdk21/bin/javac -nowarn -d "$WORK/out" \
  -sourcepath "$SRCDIR:$SDLDIR:$WORK/stubs" \
  -encoding UTF-8 \
  -cp "$WORK/stubs" \
  @"$WORK/sources.txt" 2> "$WORK/javac.err"

# Filter: real errors only (not "cannot find symbol StubType")
echo "--- javac error lines mentioning the touched files (or their members) ---"
grep -E "HorizonsAiCore|HorizonsAi\.java|HorizonsWorkshop|HorizonsProviders|GameActivity" "$WORK/javac.err" | head -60
echo "--- total error count ---"
grep -c "error:" "$WORK/javac.err" || true
