#!/usr/bin/env bash
# v1.12.0 REAL compile gate for horizons-lite.
#
# The old gate compiled against four tiny Android stubs, so javac's default
# 100-error cap was consumed by SDL3 HID stub gaps before any app file was
# type-checked — "0 errors in the patched files" was a false green (v1.12.0
# CI failed on a private-method call the gate had blessed).
#
# This gate compiles every Java source against the REAL Android API
# (Robolectric android-all-14) plus the app's real dependency jars, with a
# high error cap, and fails on any error outside SDL3's own HID/USB files
# (those need the SDL build's generated headers and compile fine in CI).
#
# Usage: bash scripts/check_v102_javac.sh
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1

API_JAR=/home/z/my-project/android-all-14.jar
LIB_DIR=/home/z/my-project/gate-libs
JAVAC_BIN=/home/z/my-project/jdk21-real/bin/javac
[ -x "$JAVAC_BIN" ] || JAVAC_BIN=$(command -v javac || true)
if [ -z "$JAVAC_BIN" ] || ! "$JAVAC_BIN" -version >/dev/null 2>&1; then
    echo "FATAL: no working javac (expected /home/z/my-project/jdk21-real/bin/javac)"
    exit 1
fi
if [ ! -f "$API_JAR" ]; then
    echo "FATAL: missing $API_JAR (Robolectric android-all-14)"
    exit 1
fi

OUT=/tmp/javac-gate-classes
STUBS=/tmp/javac-gate-stubs
rm -rf "$OUT" "$STUBS" && mkdir -p "$OUT" "$STUBS"

# ---- generated stubs: BuildConfig + R (from the references in the sources) --
mkdir -p "$STUBS/org/love2d/android"
cat > "$STUBS/org/love2d/android/BuildConfig.java" <<'EOF'
package org.love2d.android;
final class BuildConfig {
    static final String FLAVOR = "normal";
    static final int VERSION_CODE = 75;
    static final String VERSION_NAME = "1.12.0";
}
EOF

python3 - "$STUBS" <<'PYEOF'
import io, os, re, sys, glob

stubs = sys.argv[1]
refs = {}
for path in glob.glob("app/src/normal/java/**/*.java", recursive=True):
    src = io.open(path, encoding="utf-8").read()
    for m in re.finditer(r"\bR\.([a-zA-Z]+)\.([A-Za-z0-9_]+)", src):
        refs.setdefault(m.group(1), set()).add(m.group(2))

lines = ["package org.love2d.android;", "", "final class R {"]
i = 0x7f010000
for kind, names in sorted(refs.items()):
    lines.append("    static final class %s {" % kind)
    for name in sorted(names):
        lines.append("        public static final int %s = 0x%08x;" % (name, i))
        i += 1
    lines.append("    }")
lines.append("}")
os.makedirs(os.path.join(stubs, "org/love2d/android"), exist_ok=True)
io.open(os.path.join(stubs, "org/love2d/android/R.java"), "w", encoding="utf-8").write("\n".join(lines))
print("R stub: %d resource ids" % (i - 0x7f010000))
PYEOF

# bcprov.jar in gate-libs is trimmed: OfflineAabSigner's call chain needs
# org.bouncycastle.asn1.cms.ContentInfo for attribution. A compile-only stub
# fills the gap (Gradle's real bcprov has it in CI).
mkdir -p "$STUBS/org/bouncycastle/asn1/cms"
cat > "$STUBS/org/bouncycastle/asn1/cms/ContentInfo.java" <<'STUBEOF'
package org.bouncycastle.asn1.cms;
public class ContentInfo extends org.bouncycastle.asn1.ASN1Object {
    public ContentInfo(org.bouncycastle.asn1.ASN1Encodable content) {}
    public org.bouncycastle.asn1.ASN1Primitive toASN1Primitive() { return null; }
    public static ContentInfo getInstance(Object obj) { return null; }
}
STUBEOF

DEPS=$(find "$LIB_DIR" -name '*.jar' | tr '\n' ':')
SRCS=$(find app/src/main/java app/src/normal/java \
         app/src/main/cpp/megasource/libs/SDL3/android-project/app/src/main/java \
         -name '*.java' 2>/dev/null | sort)

ERR=/tmp/javac-gate.err
"$JAVAC_BIN" -nowarn -proc:none -Xmaxerrs 20000 -d "$OUT" \
    -cp "$API_JAR:$DEPS:$STUBS" $SRCS 2> "$ERR" || true

TOTAL=$(grep -cE ": error" "$ERR" || true)
SDL3=$(grep -E ": error" "$ERR" | grep -cE "^app/src/main/cpp/megasource" || true)
APP=$((TOTAL - SDL3))
echo "--- gate: real Android API, error cap 20000 ---"
echo "total errors: $TOTAL (SDL3 HID/USB stub gaps: $SDL3)"
echo "app errors: $APP"
if [ "$APP" -ne 0 ]; then
    echo "--- app errors (must be 0) ---"
    grep -E ": error" "$ERR" | grep -vE "^app/src/main/cpp/megasource" | head -40
    exit 1
fi
echo "GATE GREEN"
