#!/usr/bin/env bash
# Regenerates the bundled node templates (Lua + .node sidecars) from the
# generator. The generator uses the app's own NodeGraph / NodeGraphStore, so
# the diagram and the Lua it runs can never disagree.
#
# Usage (from the repository root):  tools/build_node_academy.sh
# Needs a JDK (8+). Outputs:
#   app/src/normal/assets/templates/node-academy/*.lua
#   app/src/normal/assets/templates/node-academy-nodes/*.node
#   app/src/normal/assets/templates/blank/main.lua
#   app/src/normal/assets/templates/blank-nodes/main.node
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT
javac -d "$OUT" app/src/normal/java/org/love2d/android/NodeGraph.java \
  app/src/normal/java/org/love2d/android/NodeGraphStore.java tools/NodeAcademy.java
java -cp "$OUT" org.love2d.android.NodeAcademy
echo "Headless checks (need Lua 5.1):"
lua tools/luatest/examples_test.lua
lua tools/luatest/academy_test.lua
python3 -I tools/luatest/api_audit.py . | tail -1   # love.* names used vs the LÖVE 12 catalog
