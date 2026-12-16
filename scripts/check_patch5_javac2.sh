#!/usr/bin/env bash
# Local javac check for Patch 5, round 2: generate ALL missing android stub
# symbols as permissive empty classes, then compile the whole normal source
# set. Any error then left in the five touched files is a REAL defect.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
WORK=/tmp/javac-patch5
mkdir -p "$WORK/stubs2"

# Map each missing symbol to its stub file with a permissive body.
declare -A CLASSES=(
  [android.graphics.Bitmap]="public class Bitmap {}"
  [android.graphics.BitmapFactory]="public class BitmapFactory {}"
  [android.graphics.Canvas]="public class Canvas {}"
  [android.graphics.Paint]="public class Paint {}"
  [android.graphics.Rect]="public class Rect {}"
  [android.graphics.RectF]="public class RectF {}"
  [android.graphics.drawable.Drawable]="public class Drawable {}"
  [android.graphics.drawable.GradientDrawable]="public class GradientDrawable {}"
  [android.view.Gravity]="public class Gravity { public static final int RIGHT=5, LEFT=3, CENTER=17, CENTER_VERTICAL=16, CENTER_HORIZONTAL=1, END=8388613, START=8388611, TOP=48, BOTTOM=80; }"
  [android.view.HandlerStub]="public class HandlerStub {}"
  [android.os.Handler]="public class Handler { public boolean post(Runnable r){return true;} public boolean postDelayed(Runnable r, long d){return true;} }"
  [android.widget.FrameLayout]="public class FrameLayout extends android.view.ViewGroup { public void setOrientation(int o){} }"
  [android.widget.HorizontalScrollView]="public class HorizontalScrollView extends android.widget.ScrollView {}"
  [android.widget.ImageButton]="public class ImageButton extends android.widget.Button {}"
  [android.widget.ImageView]="public class ImageView extends android.view.View {}"
  [android.widget.RelativeLayout]="public class RelativeLayout extends android.view.ViewGroup {}"
  [android.widget.PopupWindow]="public class PopupWindow {}"
  [android.text.InputType]="public class InputType { public static final int TYPE_CLASS_TEXT=1, TYPE_TEXT_VARIATION_PASSWORD=0x80, TYPE_TEXT_FLAG_MULTI_LINE=0x20000, TYPE_TEXT_FLAG_NO_SUGGESTIONS=0x80000; }"
  [android.text.TextUtils]="public class TextUtils { public static boolean isEmpty(CharSequence c){return c==null||c.length()==0;} }"
  [android.text.SpannableString]="public class SpannableString implements CharSequence { public CharSequence charAt(int i){return ' ';} public int length(){return 0;} public String toString(){return \"\";} }"
  [android.text.Spanned]="public interface Spanned extends CharSequence {}"
  [android.content.ContentResolver]="public class ContentResolver {}"
  [android.content.Intent]="public class Intent { public Intent(){} public Intent(String a){} public String getAction(){return null;} public android.os.Bundle getExtras(){return null;} }"
  [android.net.Uri]="public class Uri {}"
  [android.util.TypedValue]="public class TypedValue {}"
  [android.view.WindowManager]="public class WindowManager { public static class LayoutParams { public int width, height, flags; public static final int FLAG_DIM_BEHIND=2, FLAG_FULLSCREEN=1024; } }"
  [android.view.ViewPropertyAnimator]="public class ViewPropertyAnimator {}"
  [android.view.MotionEvent]="public class MotionEvent {}"
  [android.os.Bundle]="public class Bundle {}"
  [android.view.KeyEvent]="public class KeyEvent { public static final int KEYCODE_VOLUME_UP=24, KEYCODE_VOLUME_DOWN=25, KEYCODE_VOLUME_MUTE=164; public int getKeyCode(){return 0;} }"
)

for fqcn in "${!CLASSES[@]}"; do
  pkg="${fqcn%.*}"; cls="${fqcn##*.}"
  d="$WORK/stubs2/$(echo "$pkg" | tr '.' '/')"
  mkdir -p "$d"
  printf 'package %s;\n%s\n' "$pkg" "${CLASSES[$fqcn]}" > "$d/$cls.java"
done
echo "round-2 stubs: ${#CLASSES[@]} classes"

SRCDIR=app/src/normal/java
SDLDIR=app/src/main/cpp/megasource/libs/SDL3/android-project/app/src/main/java
find "$SRCDIR/org/love2d/android" -name '*.java' > "$WORK/sources.txt"

~/jdk21/bin/javac -nowarn -d "$WORK/out2" \
  -sourcepath "$SRCDIR:$SDLDIR:$WORK/stubs:$WORK/stubs2" \
  -encoding UTF-8 \
  -cp "$WORK/stubs:$WORK/stubs2" \
  @"$WORK/sources.txt" 2> "$WORK/javac2.err"

echo "--- errors per file ---"
grep "error:" "$WORK/javac2.err" | awk -F: '{print $1}' | sort | uniq -c | sort -rn | head -15
echo "--- errors in the FIVE touched files ---"
grep -E "HorizonsAi\.java|HorizonsAiCore\.java|HorizonsWorkshop\.java|HorizonsProviders\.java|GameActivity\.java" "$WORK/javac2.err" | head -40
echo "--- total ---"
grep -c "error:" "$WORK/javac2.err" || echo 0
