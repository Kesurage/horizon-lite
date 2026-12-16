#!/usr/bin/env bash
# Patch 5 javac check, round 3: compile ONLY the dependency closure of the
# five touched files (HorizonsAi, HorizonsAiCore, HorizonsProviders,
# HorizonsWorkshop, GameActivity) with permissive stubs, so a clean compile
# proves the patch itself is sound. Unrelated files with stub-gap errors are
# simply not on the compile list.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
WORK=/tmp/javac-patch5
rm -rf "$WORK/out3" && mkdir -p "$WORK/out3"
SRCDIR=app/src/normal/java
SDLDIR=app/src/main/cpp/megasource/libs/SDL3/android-project/app/src/main/java
S="$SRCDIR/org/love2d/android"

# The 5 touched + every Horizons*/CodeLove* sibling they reference textually
# (grep-driven closure over this directory only, avoiding stub-broken files
# like CodeEditor/Sora/Workspace that the touched files do not use).
FILES="$S/HorizonsAi.java $S/HorizonsAiCore.java $S/HorizonsProviders.java \
 $S/HorizonsWorkshop.java $S/GameActivity.java $S/HorizonsHarness.java \
 $S/HorizonsSkills.java $S/HorizonsLogAgent.java $S/HorizonsDiagnostics.java \
 $S/HorizonsKit.java $S/HorizonsTemplates.java $S/HorizonsGuide.java \
 $S/HorizonsAssets.java $S/HorizonsPlatformExport.java $S/HorizonsDialogue.java \
 $S/CodeLoveNotice.java $S/CodeLoveConsolePanel.java $S/CodeLoveLocale.java \
 $S/NativeRuntimeConsole.java $S/Workspace.java $S/RuntimeRestartActivity.java \
 $S/LoveArchivePlayback.java $S/RuntimeRenderer.java"

~/jdk21/bin/javac -nowarn -d "$WORK/out3" \
  -sourcepath "$SRCDIR:$SDLDIR:$WORK/stubs:$WORK/stubs2" \
  -encoding UTF-8 \
  -cp "$WORK/stubs:$WORK/stubs2" \
  $FILES 2> "$WORK/javac3.err"

echo "--- errors in this closure ---"
grep -c "error:" "$WORK/javac3.err" || true
grep "error:" "$WORK/javac3.err" | head -25
echo "--- classes emitted ---"
ls "$WORK/out3/org/love2d/android/" 2>/dev/null | grep -c '\.class$'
ls "$WORK/out3/org/love2d/android/" 2>/dev/null | grep -E "HorizonsAi|HorizonsProviders|HorizonsWorkshop|GameActivity" | head -6
