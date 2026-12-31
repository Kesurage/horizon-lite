# Release notes & signing

## v1.12.0 (node editor removed, crash-safe draft recovery)

- NODE EDITOR REMOVED — the visual scripting system (NODES mode, the
  `.codelove/…/*.node` sidecars, the node academy and the diagram entries in
  the + menu and the console) is gone from the app: ~8,000 lines of editor
  UI, its save journals and its string tables. Editor and project files stay
  plain LÖVE: `conf.lua` / `main.lua` at the root, hand-written Lua.
  Existing `.node` files open as ordinary text; the hidden `.codelove`
  mirror folders are inert and can be deleted. The roadmap drops the
  "Upstream CodeLove 1.5 node editor" item with it.
- CRASH-SAFE DRAFT RECOVERY — every dirty tab is journaled to private app
  storage after an 800 ms typing pause (coalesced per file, fsync'd,
  cleared the moment the tab is saved, including the silent save when the
  app leaves the foreground). If the process dies anyway, the next launch
  offers **Restore** (each file reopens as a dirty tab with the lost text)
  or **Discard**. Drafts never leave the app and only restore when the file
  still exists.
- SMALLER, FASTER START — with the node editor gone, startup no longer
  loads its view classes, the tools row is just SEARCH / REPLACE plus the
  live LUA diagnostics chip, and the APK carries fewer resources (371 node
  strings per language and the blank-nodes template removed).
- BLANK TEMPLATE — "New game project" now writes a plain runnable starter
  (love.load / love.update / love.draw) and node-free READMEs; the old
  template opened on instructions for a diagram that no longer exists.
- ROADMAP — "Code data tools (rest)" is landed (the draft recovery above);
  the performance pass keeps the preview-engine cache as its open item.

## v1.11.1 (preview and node canvas fixes, auto-save, simpler + menu, plain-language help)

- FIXED — "Code preview" and "Organise" in the node editor's More sheet did
  nothing: the sheet released itself one message later than the action ran,
  so the app refused to open a second dialog. The sheet now releases first.
- FIXED — node outlines were drawn around the wrong rectangle (the header
  patch of v1.11.0 left the wrong bounds), which made every node look
  broken; the header tint is also cleaner and still clipPath-free.
- FIXED — the node canvas was inset 52dp on the left (the ghost of the old
  side toolbar): the canvas is now full-bleed above the bottom bar.
- RUN ALWAYS PLAYS THE CANVAS — a dirty diagram is saved automatically when
  you press Run and when you leave NODES mode, so the preview and the text
  view can never lag one edit behind. Manual save stays in More.
- SIMPLER + MENU — New game project, New file, New folder, New node diagram,
  then one "Import & folders…" entry for .love import and changing the main
  folder (the old list had six items at once).
- PLAIN-LANGUAGE HELP — the node editor's help sheet now opens with the four
  things that make the system click: same file two views, events start the
  chain, grey arrows order and coloured lines carry values, and how nodes
  call your Lua (and become modules your Lua requires). The empty canvas
  repeats the model in one line.

## v1.11.0 (node editor rework: one bottom bar, fit-to-screen, Functions & Lua nodes, clear text sync, faster start)

- NODE EDITOR UI — reworked for phones in both orientations:
  - The nine-button left column (400dp tall, unreachable bottom half in
    landscape) is replaced by one horizontal bottom bar: Add, Delete,
    Disconnect, Parameters, More (Duplicate / Help / Organise / Code preview /
    Save) and − / fit % / +. The canvas uses the full width and height above it.
  - Nodes are wider (168dp) with larger text and 6dp ports; the connection
    touch radius is 26dp (was 16). Titles get a real ellipsis instead of being cut.
  - A diagram opens fitted to the screen instead of at its top-left corner;
    the percentage button re-fits. Pinch and buttons share one zoom range (25–250 %).
  - Only visible nodes are drawn, node captions are cached, and the header tint
    no longer uses clipPath — large diagrams pan smoothly.
  - The node library is a tall panel in portrait and a wide, full-height panel
    in landscape. The canvas and the find bar are built on first use, so the
    app starts faster.
- NODES ↔ TEXT SYNC — a file with a diagram is node-owned: its text tab is
  read-only with a banner ("Generated from the node diagram") and two actions:
  Open in NODES, or Unlock as Lua (removes the diagram, keeps the code). The
  old "Lua changed / saving blocked" conflict can no longer happen.
- FUNCTIONS & LUA NODES (LuaNodeEditor-style) — new category:
  - Function: a named event that makes the file a Lua module
    (`function _cl_module.name()` … `return _cl_module`), so hand-written
    Lua can `require` it and other diagrams can call it with Call nodes.
  - Return / Return number / Return text / Return boolean.
  - While loop (re-evaluates its condition every pass; the generated code is
    `while true do if not cond then break end … end`).
  - Lua expression / Lua text expression: one line of real Lua as a value.
- REMOVED — the Node Academy sample project and its generator (app size).
  New game project now creates the Blank game directly.
- FIX — Workshop folder plugins installed one level too deep (from v1.10.0).
- GUIDE — a 23-page Node Editor Guide (PDF) ships with the release: every
  node, connections, variables, flow, input, graphics, mixing nodes with your
  own Lua (modules, external calls, expressions), reading generated code,
  debugging, a complete worked example and a learning path.

## v1.10.0 (Node Academy template, New game project, bigger node library, plugin install fix)

- NODE ACADEMY — a template project that teaches the node system 0 → 100 %:
  a complete Duolingo-style game (6 units × 3 lessons × 4 exercises, hearts,
  XP, streak, feedback, saved progress, nine runnable examples) whose
  `main.lua` is not hand-written: it is generated from a 209-node diagram you
  can open, read and change. Nine one-idea example diagrams (`examples/`) and
  a README with a step-by-step learning path are included. Everything is
  generated by `tools/NodeAcademy.java` through the app's own NodeGraph and
  codec, so the diagram and the Lua can never disagree. Verified headless by
  `tools/luatest/academy_test.lua` (full playthrough) and
  `tools/luatest/examples_test.lua`.
- NEW GAME PROJECT — the + menu now has "New game project": name it, pick
  Node Academy or Blank game, and the app creates the complete structure
  (`main.lua` with its diagram, `conf.lua`, `game.project`, `game/`, `assets/`,
  `lib/`, `README.md`), stores the diagrams in the standard `.codelove/`
  sidecars and opens `main.lua` straight in NODES mode. With no project open
  it first asks for the parent folder.
- BETTER NODE SYSTEM — new node kinds: Text (join, number↔text, length), Math
  functions (random, floor, ceil, abs, sqrt, min, max, time), Input (key down,
  mouse/touch position, vibrate, window title), external Call nodes that
  return a number / text / boolean with 0–2 arguments, call actions with two
  and three arguments, scope-checked event values (key, mouse button, focus,
  resize, loop index) and printf / set font / set line width. The canvas
  limit is 400 nodes. `conf.lua` is kept as text (it is settings, not a flow).
- FIX — Workshop folder plugins (hump, sti, menori, …) were copied one level
  too deep (`lib/hump/gamestate.lua/gamestate.lua`) and could never be
  required; they now install at `lib/hump/gamestate.lua`.
- ENGINE AUDIT — every `love.*` name used by the shipped Lua was checked
  against the LÖVE 12 catalog (477 entries): all valid; `love.physics.getMeter`,
  `setMeter`, `love.handlers` and `love._version_major/_minor` were added to
  the autocomplete catalog. Regenerate with `tools/build_node_academy.sh`.

## v1.9.0 (node editor that leads somewhere, lightmap lighting, physics fixes, upstream export ports)

- WHY THERE WAS NO v1.8.0 — the v1.8.0 commit never produced an APK: CI
  rejected two invalid casts in CodeEditor (`ProjectStorage` is not a
  `DirectSafStorage`). Everything v1.8.0 promised ships in this release.
- NODE EDITOR — the "no scene, no button, nothing opens" report, fixed the
  LuaNodeEditor way (that editor's right-click-to-create and node library
  were the reference):
  - NODES with nothing open no longer asks questions: it reopens the diagram
    you used last in this project, else any existing diagram, else it creates
    `untitled-nodes.lua` and lands on the canvas.
  - A brand-new visual script is never a blank void: it starts from a tiny
    runnable example (love.draw -> rectangle -> text, love.load -> print).
    Press RUN, see something, then change anything or delete the nodes.
  - Long-press or double-tap an empty spot of the canvas to open the node
    catalog; the chosen node lands where your finger was.
  - The empty canvas shows one-tap starters (love.draw / love.load /
    love.update / rectangle / text / print / if / variable) next to ADD NODE.
  - The toolbar's + control is labelled ADD; the + menu in the file drawer
    has a "Node diagram" entry that creates the script and opens the canvas
    in one step; `.node` files keep routing to the canvas.
- TERMINAL FILTER — it was real, not a placeholder, but it hid the fact that
  it was active. The header now reads "12/48 lines" while filtering, terms
  are AND-ed, and `!word` excludes lines (`error !warning`).
- LIGHTING 2.1 — `lighting.draw()` was compositing coloured discs over the
  scene. It now renders the ambient darkness on a screen-sized canvas and
  erases a soft, shadow-aware hole around every light (with the lighter
  plugin the holes follow the visibility polygons; without it, soft radial
  holes), then adds a faint tint of the light colours. No shader needed.
- PHYSICS — lib/horizons/physics.lua fixes: builders return a rig (call
  `crate:getX()` or `crate.body:getPosition()`), collision categories use
  the right Box2D bits and the default mask collides with everything (it
  was colliding with nothing), joints and setSprite accept rigs. New
  Physics Fixture window (Settings-free: body type, box/circle/polygon/
  segment, material, live preview, COPY or INSERT the Lua).
- WORKSHOP — UPDATES button: checks every plugin's GitHub releases/tags on
  a background thread and lists what is newer than the vendored copy, with
  the repo one tap away. Rate limits are reported, never crash.
- UPSTREAM CodeLove (checked again 2026-12-30; main is still 1.4.0, the
  1.5 branch is Pixel Editor + node editor additions): ported the renderer
  selection for exported games (OpenGL / Vulkan / automatic, written into
  the APK and AAB manifests), the export archive safety (signing-key
  containers such as .jks/.p12 stop the export with a clear message; the
  `.codelove` editor folder and old .apk/.aab/.love files are no longer
  packaged into games), exported games target API 36, unsigned APK
  intermediates live in the export staging folder (old cache-root leftovers
  are cleaned), and external .love games close when hidden.
- LOCAL COMPILE GATE — this release was compiled locally against the real
  Android SDK before pushing (the v1.8.0 compile error would have been
  caught). The Lua template libraries pass a headless Lua 5.1 smoke test
  (lighting call order/state restoration, physics rig/filter semantics).

## v1.8.0 (NODES always opens, Lighting 2.0, physics library, live Lua diagnostics)

- NODES ENTRY POINTS — the "still doesn't work" report was three separate
  dead ends, all fixed:
  - With no file open the whole tools row was hidden, so there was
    literally no NODES button unless a .lua was already open. The row now
    stays visible (NODES only) and the empty-state hint mentions it;
    tapping NODES with nothing open offers to create a fresh node script
    (`untitled-nodes.lua` + diagram) in the project root and opens the
    canvas on it.
  - Tapping a `.node` file opened it as a blank text tab (the project's
    real diagrams live in a hidden `.codelove` mirror, so a user-made
    .node was just an empty file). A .node now routes to the node
    editor: `main.lua.node` opens `main.lua` on the canvas, a bare
    `graph.node` binds to `graph.lua` and offers to create that script,
    and a real diagram payload typed into the .node is migrated into the
    sidecar so it actually loads.
  - A non-Lua file in NODES mode showed a dead canvas (no toolbar, no
    options); it now routes through the create-a-visual-Lua flow, and
    switching tabs while in canvas mode correctly returns to CODE mode
    instead of leaving a stale graph over the new tab.
- EMPTY CANVAS — a loaded but empty diagram now shows a centered
  "The canvas is empty" panel with a gold ADD NODE button and a
  HOW NODES WORK button, instead of one small hint line. Console command
  `nodes` opens the canvas (and creates a script if nothing is open).
- TERMINAL FILTER — the FILTER button on the collapsed console strip
  showed a filter box with no visible logs, reading as a placeholder.
  Tapping FILTER now expands the console first, and re-expanding with a
  filter still typed restores the row so the active filter is always
  visible.
- LIGHTING 2.0 (roadmap) — lib/horizons/lighting.lua gains normal maps:
  `lighting.setNormalMap(sprite, image)` + `lighting.drawLit(...)` render
  per-pixel point lights (up to 8 nearest) with an adjustable relief
  strength, using newPixelEffect on LÖVE 12 and falling back to the
  classic API. Without the lighter plugin, `lighting.draw()` now composites
  soft radial gradient lights (generated Image, no shader) so every
  project gets readable lighting — including the web export.
- PHYSICS (roadmap) — new lib/horizons/physics.lua: world/box/circle/
  polygon/segment builders, a named collision matrix
  (`physics.category` + `physics.setFilter`), weld/hinge/rope joints,
  sprite binding with `physics.draw`, `physics.debug` wireframes, queries
  and a stepped update with a spike cap. The interactive fixture editor
  window stays on the roadmap as the next half.
- LIVE LUA DIAGNOSTICS (roadmap) — the tools row shows a LUA chip: OK or
  the first structural problem with its line (unbalanced brackets,
  unterminated strings/comments, missing end/until). Tapping the chip
  jumps to the line; saving reports the check in the console. Re-scans
  debounce 450 ms after typing.
- PERFORMANCE (roadmap) — DirectSafStorage caches folder listings for
  750 ms (dropped on every write through the storage, with expiry so
  writes through other handles appear on their own). The file tree no
  longer re-queries the DocumentsProvider for the same folder on every
  render (open, tab switch, theme change).
- UPSTREAM — checked CodeLove 1.4.0 (Dec 25): the node catalog header and
  labels were already ours; the recovery-callback fix does not apply to our
  rewritten recovery path; the one item genuinely missing is renderer
  selection for exported APKs/AABs (OpenGL/Vulkan/auto) — logged on the
  roadmap under Export pipeline as the next port.
- ROADMAP — statuses updated to match: Lighting 2.0 and diagnostics are
  LANDED; physics editor, Workshop 2.0, export pipeline and performance
  pass are IN PROGRESS with their remaining halves named.

## v1.7.1 (FORGE removed, NODES actually opens, first-open guide)

- REMOVED — the FORGE mode. It was a second visual editor nobody asked for
  and it made the app confusing. The CODE | NODES tools row is back to two
  modes, the Forge window/canvas/scene classes are deleted and the
  adaptive chrome no longer mentions it. (The game-side lighting library
  stays; only the editor UI is gone.)
- FIXED — NODES never opened on real projects. The node editor lazily
  creates its own project storage, and that fresh storage only knew the
  project root: asking for the open file's document id threw
  "document unavailable" and the whole toggle died with an error notice.
  The editor now makes the storage list the file's ancestors first
  (resolveOpenDocument), so the diagram sidecar, recovery target and
  -nodes.lua creation all resolve. This was the "it's broken" report.
- GUIDE — the first time NODES opens, a one-time sheet explains how the
  editor works, Blender-style: tap + to add a node, drag from a port to
  connect, drop a wire on empty space to create a connected node, tap a
  node twice to edit inline, pinch to zoom, toolbar actions, SAVE writes
  the Lua. The same sheet stays available on the help button (node help
  still wins when a node is selected), now titled "How the node editor
  works" with the Blender comparison in the first line.
- TODO LIST — finished the first "code data tools" item: the console
  command `grep <text>` searches every .lua in the project and lists
  matches as file:line: text (up to 8 hits per file), plus a summary.
  The roadmap now shows it landed and drops the removed FORGE rows.

## v1.7.0 (LoveForge scene model, node editor ease of use, Workshop libraries)

- LOVEFORGE MODEL (studied wayback09/LoveForge): scenes now carry a
  background colour, a darkness level (0..0.95), a logical size and a snap
  grid. Entities carry a gameplay tag, solid / visible / locked flags and
  spritesheet animation (frames, frameWidth/Height, fps, loop). The FORGE
  editor exposes all of it: a SCENE row (background, darkness, snap), a
  gameplay flag row, a TAG field and ANIMATION fields, while the canvas
  snaps drags to the grid, fades hidden objects and refuses to grab locked
  ones.
- FORGE RUNTIME: lib/horizons/forge.lua draws the scene background and
  darkness, skips invisible entities, plays spritesheet animations through
  cached quads and adds LoveForge-style gameplay helpers — findByTag,
  isSolid, solidsAt, move (axis-separated collision against solid entities)
  and applyPreset (top_down_rpg and platformer movement with coyote-free
  jumping, gravity and max fall speed).
- BEHAVIORS (LoveForge port): entities can carry one behavior — bob, spin,
  patrol or draggable — with amount and speed fields in the editor, and
  forge.applyBehavior() running it in the game after the movement preset.
- NODE EDITOR (LuaNodeEditor-inspired ease of use): zoom in / zoom out
  buttons that keep the canvas centre fixed, and a plain-language "How
  nodes work" sheet on the help button — tap + to add, drag a port to
  connect, drop a wire on empty space to create a connected node, tap a
  node twice to edit inline, pinch to zoom, toolbar actions, SAVE writes
  the Lua. Node-specific help still opens when a node is selected.
- WORKSHOP (awesome-love2d ports): three MIT libraries vendored and
  registered with CHECK support — Flux (fast tweening), shack (screen
  shake / rotation / zoom) and Baton (keyboard + gamepad input bindings).
- OPTIMIZED: the Forge canvas no longer allocates a draw-order list every
  frame (cached and invalidated only when entities or layers change), and
  lighting.update() reuses its scratch table instead of allocating per
  frame.

## v1.6.0 (three editor modes, LoveForge window, adaptive chrome)

- MODES: the editor now has three separate surfaces — CODE (plain text),
  NODES (the CodeLove 1.4 node graph) and FORGE (a LoveForge-style visual
  scene editor). A new adaptive tools row under the title switches between
  them and always highlights the live mode, so the buttons follow every
  change in the editor.
- LOVEFORGE WINDOW: a full-screen scene editor of its own (GDevelop style):
  a panning/zooming canvas with a grid, draggable rect/circle/image objects,
  pinch zoom, tap selection, a properties panel (name, type, X/Y/W/H,
  rotation, scale, layer, colour, image path) and scene management
  (+ NEW SCENE, chooser). Scenes are saved as plain Lua tables under
  forge/<scene>.lua and drawn in the game with the new
  lib/horizons/forge.lua (require the scene, forge.draw(scene)).
- CHROME: the bottom bar is gone — it only held a duplicate close button
  and wasted a row. The top cancel (X) is now always visible: file names
  marquee-scroll instead of pushing the buttons off-screen, and in portrait
  the title is capped so save/run/close always fit. The find bar and the
  floating find & replace window keep working from the tools row.
- NODE EDITOR FIX: the node editor only worked for projects opened through
  the Storage Access Framework. Projects created in the app's local games
  folder now get a local project storage, so NODES opens on them too.
- LIGHTING: new lib/horizons/lighting.lua — low/medium/high presets
  (ambient darkness, light budget, shadows), distance culling that removes
  off-screen lights from the light world and re-adds them when they return,
  and a graceful fallback when the lighter plugin is not installed.
- LIGHTING (plugins): the bundled lighter/shadows shims from v1.5.0 stay,
  so the LÖVE 12 stencil deprecation overlay never appears.
- ROADMAP: the TODO list now reflects what landed (node editor, Forge
  window, adaptive chrome, lighting presets) and what is next (animation
  tracks and tile painting, normal maps, physics editor, Workshop 2.0,
  export pipeline, performance, code data tools).

## v1.5.1 (find & replace remaster, node editor, data fixes)

- FIND: typing in the find bar no longer jumps into the editor. The root
  cause was Sora's `setSelectionRegion()`, which calls `requestFocus()` on
  the editor; every keystroke re-scanned and selected a match, so the second
  letter landed in the document. Typing now only re-scans and updates the
  counter, Enter and the arrows jump to a match and then hand focus back to
  the field, the extra-keys row types into the find field while it is
  focused, and a real tap on the editor is still allowed to take focus.
- REPLACE: a new header button (separate from SEARCH) opens a floating,
  draggable, collapsible Find & Replace window with two sections — the code
  to find and what to replace it with — plus Replace, Replace All, a case
  toggle and a live match counter. Replacements go through Sora's content
  model, so dirty tracking, autosave and undo keep working.
- NODE EDITOR: the CodeLove 1.4 node system is ported — NodeGraph,
  NodeEditorView (canvas, toolbar, zoom), NodeEditorCatalog,
  NodeParameterDialogs (typed properties, volume/RGBA scrubbing),
  NodeAssetPicker/Preview, NodeGraphicPreview and NodePhysicsPreview, with
  ProjectStorage, EditorRecoveryStore and the local/SAF file access classes
  they depend on. The new NODES header button switches the open Lua file
  between the text editor and its diagram; diagrams are stored as
  `.codelove/…/*.node` companions in the project and their generated Lua is
  written back through the same storage path the editor uses.
- ROADMAP: Settings gains "Next update (TODO list)", a visible plan for the
  next major release — a visual editor ported from LÖVE Forge, layout
  adjustments, lighting 2.0, a physics editor, Workshop 2.0, the export
  pipeline, a performance pass and project-wide code data tools.
- CODE DATA: the horizons save serializer no longer loses the named fields
  of mixed tables, no longer recurses forever on circular references, and
  no longer writes NaN/infinity (which produced save files that could never
  be loaded). Save loading runs the chunk in an empty environment so a
  tampered file cannot reach the game's globals. hump/class was made
  Lua 5.4-safe (the loop variable is const there).
- RENDER: the chunk canvas cache releases evicted GPU textures immediately
  instead of waiting for the GC, refuses to cache chunks larger than 2048 px
  (drawn directly instead of risking an oversized mobile texture), and the
  ambient/shadow color resets use the 0..1 range LÖVE expects.
- UPSTREAM: 261 node-editor strings merged in EN/ES/PT from CodeLove 1.4,
  plus ExportArtifactPolicy, LocalProjectManager/MediaProvider and the
  CodeLoveModal checkbox row the node dialogs use.

## v1.5.0 (LÖVE 12 sync, console, workshop checker, lighting)

- ENGINE: the pinned LÖVE 12.0-dev runtime moves from ad0304f2 to cd273035
  (2026-12-26), integrating the upstream Vulkan fixes — graceful surface
  recreation, clampzero wrap mode — plus two compute-shader memory leaks.
  The preview-metrics and console-shim anchors were re-verified against the
  new sources, so the patched wrappers still generate.
- CONSOLE: the editor terminal is now a Source-engine style console — a
  dense timestamped monospace buffer, a `>` command line with up/down
  history, a FILTER box, and deterministic commands (help, clear, run, stop,
  open <file>, find <text>, diag, log on|off, renderer, status, version,
  crash, echo, history). `stop` reaches the running preview through a small
  marker file consumed by the runtime's existing 700 ms poll. A starting run
  opens the console automatically so the first output line is visible.
- RENDERER: Settings now reports the backend that ACTUALLY presented frames
  ("requested Vulkan · last run OpenGL (fell back)"), recorded by the
  runtime through the preview-metrics bridge into a shared file, plus a
  "run preview to verify" action. Selecting a renderer is no longer a
  blind toggle.
- STABILITY: the runtime stdout capture is self-healing — a transient read
  error used to kill the reader thread, the 64 KB pipe then filled and the
  next print() inside the game blocked forever. The reader now retries, and
  close() unblocks it safely without closing the read end under a live
  reader.
- WORKSHOP: redesigned browser (category chips ALL/3D/2D/MAPS/UTIL, search,
  source filter) and a structured CHECK sheet. The checker resolves the
  plugin's require() graph against the project's lib/ tree, verifies every
  love.* call against the real LÖVE 12 API catalog, reports syntax, file
  inventory, entry point, upstream reachability, and an explicit
  COMPATIBLE / WARNINGS / INCOMPATIBLE verdict, with copy-to-clipboard.
- LIGHTING: the vendored lighter and shadows plugins no longer call the
  LÖVE 11 stencil API, which in 12.0 draws a deprecation overlay on screen
  (the visible "lighting is broken" artefact). They use setStencilMode /
  setStencilState when available and fall back on 11.x; shadows' shaders use
  texture() instead of the deprecated texture2D().
- PREVIEW: in portrait the floating console opens under the action capsule
  (top, 32% height, min 180dp) instead of the bottom edge where the gesture
  bar could cover it, and it is raised above the SDL surface on every open.
- PERFORMANCE: console line timestamps reuse one formatter instead of one
  allocation per line, and the no-filter path no longer walks every log view
  on each append.

## v1.1.0 (lineages reunited, live terminal, startup lag fix)

- The two diverged development lines are MERGED: the v1.0.3 runtime-fix
  lineage (original CodeLove preview/run system, versionCode 55) and the
  AI-assistant lineage (AI chat, skills, templates, folder management,
  cross-platform export) had forked apart — the runtime fixes were missing
  from the AI tree, which is why the merged-lineage builds crashed the
  preview and lagged at open. Runtime layer (GameActivity, manifests) is
  v1.0.3 verbatim; AI/editor features carried on top; both shipped
  together now.
- STARTUP LAG fixed: the SAF project restore (binder + tree walk) ran on
  the FIRST FRAME of the main thread; it moved to the background thread
  (the v1.0.2 fix the AI lineage never had), exactly like the v1.0.3
  lineage's Workspace. Leave-flush (auto-save held ≤60s) re-applied.
- TERMINAL: the editor in this lineage never had a terminal panel at all;
  the v1.0.3 TERMINAL // OUTPUT console is ported in (34dp strip →
  180dp log area, auto-scroll, 200-line cap, LOG ● toggle, CLEAR).
- LIVE terminal + diagnostics (the real cross-process bug): the runtime
  log lived in a Java static — but GameActivity runs in the
  :codelove_runtime PROCESS while the editor runs in the default
  process; static memory never crossed that boundary, so the editor saw
  nothing while the game ran. Now the runtime process rewrites a shared
  channel file on every console poll (~700 ms) and the editor tails it
  LIVE while the preview runs: print()/error output appears in the
  TERMINAL panel as it happens; on return the final log feeds the
  offline analyzer (file:line findings + full report in terminal_log/).
- Defold evaluation (user request): Defold's runtime is NOT embeddable —
  dmengine builds as a standalone executable, Android delivery is
  self-contained APK/AAB, no library target or public C embedding API
  exists in the docs or the repo. In-app preview stays on LÖVE, which
  is embeddable via SDLActivity and already works.

## v1.0.3 (preview/run system ported from original CodeLove)

- The preview/run system is now the ORIGINAL CodeLove's, taken from the
  upstream repo (engine pins already identical: love 792690b, megasource
  5118c13): GameActivity is upstream's file with only these deltas —
  always-on pure-Java log capture, the live Lua-error dialog, notch-safe
  button insets. All the accumulated touch guards, the SDL message-box
  auto-answer and the v1.0.2 allow-recreate meta are REMOVED; that meta
  was the remaining crash: it made SDL re-run love main() in the same
  process with stale native/Lua state (SIGSEGV). Upstream's flow — gate
  `System.exit(0)` kills the runtime process, Android relaunches
  GameActivity fresh — is the user-confirmed-stable behavior
- Terminal / live error handlers: the console poller is armed at runtime
  start and keeps capturing (stdout+stderr, full Lua traces) with the
  console closed; errors surface once per run in a dialog with the
  file:line extracted, selectable full trace and COPY / BACK TO EDITOR
- Editor terminal auto-scroll and the v1.0.2 cold-start fixes (themed
  first frame, SAF restore off the main thread) are retained

## v1.0.2 (preview relaunch fix, live logs, terminal, cold start)

- Preview no longer dies on the SECOND run with no error on screen: SDL3's
  re-creation gate used to `System.exit(0)` the whole runtime process
  (`mSDLMainFinished`/`run_count` are process-static and never reset, and
  the normal flavor never declared `SDL_ANDROID_ALLOW_RECREATE_ACTIVITY`).
  The manifest now allows in-process recreation, and stale flags no longer
  swallow taps at the start of a new preview
- Live error handlers / run-log capture work with the in-game console
  closed too — the log poller now runs from runtime start in both states
- Terminal: new lines auto-scroll into view (they used to land below the
  fold and the panel looked dead) and the buffer is capped at 200 lines
- Cold start: the saved theme color is painted before the heavy UI is
  built (no black flash swallowing the light theme) and the SAF project
  restore moved off the main thread (the "takes some time to open" lag)

## v1.0.1 (preview stability + repo fixes)

- Preview: a tap on the engine's blue error screen no longer crashes the
  app — the SDL message-box that used to park the runtime thread is
  auto-answered, and the error dialog's BACK TO EDITOR returns through the
  same guarded path as the console capsule
- Docs: signing key labeled as a CI test key with the official-release path
  (private keystore + GitHub Actions Secrets) documented; stale
  permission-language removed — GPL-3.0 grants use and modification
- UI: panel corner geometry — bevel lines now follow the clamped chamfer,
  and sheet-panel radii clamp to half the shorter side (no self-intersecting
  arcs on thin rows)

## v1.0.0 (first public build)

LÖVE game studio for Android: Lua editor, project manager, runtime with
console and diagnostics, plugin workshop with offline CHECK, and offline
APK export. Details in the README.

## Signing key (read this first)

`signing/horizons-release.jks` is a **CI test key, not a production release
key**. It is committed on purpose so every CI build produces the same
signature and can install over previous CI builds — nothing more. It is
public, it is NOT safe for any official distribution, and it should be
treated as a debug key:

- Anyone with repo access can build an identically-signed APK. That is fine
  for a test channel and unacceptable for an official one.
- Never ship an app-store or official GitHub release signed with this key.

**Before any official release** (GitHub official builds, app stores):

1. Generate a private keystore locally — never commit it:

   ```bash
   keytool -genkeypair -keystore horizon-release-prod.jks \
     -alias horizons -keyalg RSA -keysize 4096 \
     -validity 10950 -storetype PKCS12   # ~30 years
   ```

2. Store its four values as GitHub Actions Secrets on the repo
   (Settings → Secrets and variables → Actions):
   `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`,
   `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` (store file as a secret file
   or base64-decode it into the workflow — never push the .jks).
3. Point the workflow's signing env at the secrets instead of the committed
   key, and label the resulting builds as official.

The v1/v2/v3 signature schemes and their verification stay exactly as they
are — only the key material changes when you go official.

## Signing details (current CI/test channel)

PKCS12, alias `horizons`, password `horizonslite2026` — same values live in
`.github/workflows/build-apk.yml`. Certificate valid until 2056 (30 years),
above the 25-year floor Google requires. Every CI APK is signed with all
three schemes:

- **v1 (JAR signing)** — Android 6.0 and older (API < 24)
- **v2 (APK Signature Scheme v2)** — Android 7.0+
- **v3 (APK Signature Scheme v3)** — Android 9.0+, enables key rotation

CI enforces this: `apksigner verify --verbose` must show v1+v2+v3 before the
APK is uploaded or attached to a release. (v4 is skipped: it is incremental
and device-tied, not needed for installs.)

Per-game identities exported on device (`GameSigningKeyStore`) use the same
rules: 30-year certificates, v1+v2+v3, verified after signing.

## Update channel

The in-app updater checks GitHub Releases of `Kesurage/horizon-lite`
(latest release → APK download). Publish updates by tagging:

```bash
git tag v1.0.2 && git push origin v1.0.2   # CI builds + attaches the APK
```

Bump `app.version_code` / `app.version_name` in `gradle.properties` first
(version_code must increase for Android updates).

## v1.2.0 size audit (measured, not guessed)

The APK is 81.7 MB installed-APK / ~81 MB compressed payload. Contributors
(measured from the shipped v1.1.1 artifact with zipfile):

- `assets/offline/embed-unsigned.apk` — 51.1 MB raw / **22.8 MB compressed**:
  the universal *export template* (contains all 3 ABIs) used to build
  standalone game APKs offline. This is the flagship offline-export feature,
  not waste.
- native libs — **49 MB compressed total** (arm64-v8a 17.5 · armeabi-v7a
  13.0 · x86_64 18.5): the LÖVE engine once per ABI. arm64+v7a cover every
  physical phone; x86_64 is Android-emulator users. Dropping it saves 18.5 MB
  but breaks emulator preview.
- `assets/lovejs-web/` — 5.3 MB raw / ~2 MB compressed: the offline Web
  export runtime.
- `classes*.dex` — 3.7+1.2 MB compressed: all Java/Kotlin code.

Decision for v1.2.0: **no stripping.** A 3-ABI universal APK is the channel
the in-app updater uses; ABI splits would fragment updates, and cutting the
embedded export template or the emulator runtime removes real features
users asked for by name. The "lightweight" work went where it does not
cost features: the tracer is ~7 KB of Lua, the live console line channel
is bounded (32 KB in-memory tail, 1 MB channel file cap), and diagnostics
scanners are pure regex over already-loaded text. If a future "lite lite"
build is wanted, the split point is: drop x86_64 + move embed-unsigned.apk
to a first-run download → saves ~41 MB at the cost of emulator support and
offline export until downloaded.
