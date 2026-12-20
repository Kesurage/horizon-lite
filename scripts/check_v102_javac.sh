#!/usr/bin/env bash
# v1.0.2 compile check: stub the Android APIs the editor classes touch, then
# javac the patched files against the real SDL3 java + neighbors.
# Zero errors in the PATCHED files = clean. Stubs live in /tmp/javac-stubs
# (sandbox-recycled; rebuilt each run). SDL3's own HID/USB files will show
# stub-gap errors — those compile fine in CI with the real Android SDK and
# are excluded from the verdict.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
STUBS=/tmp/javac-stubs
rm -rf "$STUBS" && mkdir -p "$STUBS"

mk() { mkdir -p "$(dirname "$STUBS/$1")"; printf '%s\n' "$2" > "$STUBS/$1"; }

mk android/app/Activity.java 'package android.app;
public class Activity {
    public boolean isFinishing() { return false; }
    public boolean isDestroyed() { return false; }
    public boolean isTaskRoot() { return false; }
    public void runOnUiThread(Runnable r) { r.run(); }
    public void finish() {}
    public void startActivity(android.content.Intent i) {}
    public android.view.Window getWindow() { return null; }
}'
mk android/view/MotionEvent.java 'package android.view;
public class MotionEvent {
    public int getActionMasked() { return 0; }
    public int getPointerCount() { return 0; }
    public int getActionIndex() { return 0; }
    public int getPointerId(int i) { return 0; }
    public int getDeviceId() { return 0; }
    public int getToolType(int i) { return 0; }
    public float getX(int i) { return 0; }
    public float getY(int i) { return 0; }
    public float getPressure(int i) { return 0; }
    public int getButtonState() { return 0; }
    public float getRawX() { return 0; }
    public float getRawY() { return 0; }
}'
mk android/view/KeyEvent.java 'package android.view;
public class KeyEvent {
    public static final int KEYCODE_VOLUME_UP = 24;
    public static final int KEYCODE_VOLUME_DOWN = 25;
    public static final int KEYCODE_VOLUME_MUTE = 164;
    public int getKeyCode() { return 0; }
}'
mk android/util/Log.java 'package android.util;
public class Log {
    public static int d(String t, String m) { return 0; }
    public static int i(String t, String m) { return 0; }
    public static int w(String t, String m) { return 0; }
    public static int e(String t, String m) { return 0; }
    public static int v(String t, String m) { return 0; }
}'

# JDK location: sandbox layout moved between sessions; find javac dynamically
JAVAC_BIN=$(command -v javac || true)
if [ -z "$JAVAC_BIN" ]; then
    for c in /usr/lib/jvm/*/bin/javac \
             /home/z/my-project/.jdk21/usr/lib/jvm/*/bin/javac \
             /home/z/jdk21/bin/javac; do
        if [ -x "$c" ] && LD_LIBRARY_PATH="$(dirname "$c")/../lib:${LD_LIBRARY_PATH:-}" "$c" -version >/dev/null 2>&1; then
            JAVAC_BIN="$c"; break
        elif [ -x "$c" ]; then
            JAVAC_BIN="${JAVAC_BIN:-$c}"
        fi
    done
fi
# Prefer a javac that actually RUNS (the .jdk21 copy lost libjli.so in a
# sandbox move); verify by executing -version.
if [ -n "$JAVAC_BIN" ] && ! "$JAVAC_BIN" -version >/dev/null 2>&1; then
    for c in /usr/lib/jvm/*/bin/javac; do
        if [ -x "$c" ] && "$c" -version >/dev/null 2>&1; then JAVAC_BIN="$c"; break; fi
    done
fi
if [ -z "$JAVAC_BIN" ]; then
    echo "FATAL: no javac found — gate cannot run (stale exit paths below are then VOID)"
    exit 1
fi
# v1.3.1: the .jdk21 copy lost libjli.so in a sandbox move; the SYSTEM
# java-21 lib dir supplies it. Verified: javac 21.0.13.1 runs with this.
if [ -f /usr/lib/jvm/java-21-openjdk-amd64/lib/libjli.so ]; then
    export LD_LIBRARY_PATH=/usr/lib/jvm/java-21-openjdk-amd64/lib:${LD_LIBRARY_PATH:-}
fi
echo "javac: $JAVAC_BIN"
OUT=/tmp/javac-v102-classes
rm -rf "$OUT" && mkdir -p "$OUT"
SRCS=$(find app/src/main/cpp/megasource/libs/SDL3/android-project/app/src/main/java \
         app/src/normal/java -name '*.java' | sort)
ERR=/tmp/javac-v102.err
"$JAVAC_BIN" -nowarn -proc:none -d "$OUT" -cp "$STUBS" $SRCS 2> "$ERR" || true
echo "--- errors in the PATCHED files ---"
for f in GameActivity Workspace CodeEditor HorizonsKit; do
  n=$(grep -cE "app/src/normal/java/org/love2d/android/$f\.java:[0-9]+: error" "$ERR" || true)
  echo "$f.java: $n"
done
echo "--- total whole-tree errors (SDL3 HID stub gaps expected) ---"
grep -cE ": error" "$ERR" || true
echo "--- non-SDL3 errors (must be 0) ---"
grep -E ": error" "$ERR" | grep -vE "^app/src/main/cpp/megasource" | head -10
