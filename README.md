# horizons-lite

**A native Lua & LÖVE game studio for Android — CodeLove's next chapter, built for one open-world game.**

horizons-lite takes the CodeLove 1.3.0 source (which we co-created) as its foundation and grows it into the engine we need: the same code-first Android studio you know — editor, runtime, console, exporter — plus a **Workshop** of ready LÖVE libraries you can install into any project with one tap.

> Base: CodeLove by joa-no (GPL-3.0), used with permission as a continuation of our own work.
> Runs LÖVE 12.0-dev via the love-android native runtime (upstream `love2d/love` main). Not affiliated with the LÖVE project or Defold.

## What horizons-lite adds on top of CodeLove

| Feature | What it does |
| --- | --- |
| **Workshop** (`LIB` button) | Browse, install and uninstall classic LÖVE libraries into the project's `lib/` — g3d, Menori, hump, bump.lua, STI, STALKER-X, anim8, tiny-ecs, lighter, shadows, json.lua, lurker — with category filters, offline install, and a deterministic **CHECK** that verifies the real files against the LÖVE 12 API, the require() graph and the project's `lib/` tree |
| **Console** | A Source-engine style console in the editor: timestamped output, a `>` command line with history, a filter box, and commands such as `run`, `stop`, `open <file>`, `find <text>`, `diag`, `renderer`, `status` |
| **Find & replace** | The find bar keeps typing focus (typing never jumps into the editor), supports a case toggle, and the extra-keys row types into it. A separate **REPLACE** button opens a draggable floating window with two fields — code to find and replacement — plus Replace, Replace All, a case toggle and a live match counter |
| **Node editor** (`NODES` button) | The CodeLove 1.4 node system, ported: a node-graph canvas with a catalog, typed parameters, asset picker, physics and graphics previews. Diagrams live in the project as `.codelove/…/*.node` companions and generate the Lua source |
| **Roadmap** | Settings → *Next update (TODO list)* shows what the next major release plans to add, starting with a visual editor ported from LÖVE Forge |
| **Renderer report** | Settings shows the backend that actually presented frames (requested Vulkan vs. last run), and the runtime console displays live FPS/frame time/backend |

Everything CodeLove had stays: Lua syntax editor (Sora), SAF project folders, in-game console, `.love` import/export, offline per-game APK/AAB export, themes, languages (EN/PT/ES).

Projects stay **true to the LÖVE engine structure**: `conf.lua` and `main.lua` at the root, whatever files and folders your game needs — the editor imposes no template layout. (The `horizons` node/scene framework and starter game from earlier versions live on in git history, tag `v1.4.0`.)

## Repository layout

```
app/                     the Android app (CodeLove base + horizons additions)
  src/normal/java/…/     editor: Workspace, HorizonsTemplates (Workshop installer), …
  src/main/cpp/          LÖVE native runtime (love + megasource submodules)
  src/normal/assets/horizons-template/lib/   vendored Workshop libraries
docs/
  ENGINE_MANUAL.md       LÖVE-from-zero manual (+ PDF)
  codelove-upstream/     archived upstream docs
webapp/                  companion single-file web IDE (browser testing of Lua code)
tools/                   build & validation scripts (from upstream, extended)
signing/                 release keystore (personal project key — see docs/RELEASE.md)
vendor/love2d/           reference source snapshot
submodules               love + megasource pins
```

## Building the APK

CI builds it on every push to `main` (GitHub Actions → artifact `horizons-lite-apk`) and attaches signed APKs to `v*` tag releases. Locally:

```bash
git clone --recurse-submodules https://github.com/Kesurage/horizons-lite
cd horizons-lite
export CODELOVE_RELEASE_STORE_FILE=$PWD/signing/horizons-release.jks
export CODELOVE_RELEASE_STORE_PASSWORD=horizonslite2026
export CODELOVE_RELEASE_KEY_ALIAS=horizons
export CODELOVE_RELEASE_KEY_PASSWORD=horizonslite2026
bash ./gradlew assembleNormalRecordRelease
# → app/build/outputs/apk/normalRecord/release/app-normal-record-release.apk
```

Requirements: JDK 17, Android SDK platform 37, NDK 27.3.13750724, CMake + Ninja. See `docs/codelove-upstream/rebuild-and-relink.md` for the native runtime details.

## The game this engine is built for

Open-world top-down (galaxy-scale ambitions, chunked streaming), Minecraft-ish survival loop, world items, Don't Starve Together vibe. Plain LÖVE project structure — `main.lua`, your modules, your folders — plus Workshop libraries (g3d for 3D, bump for collision, STI for Tiled maps) when you want them.

## License

GPL-3.0 (see LICENSE) — inherited from CodeLove. Third-party: LÖVE (zlib), Sora Editor (LGPL, upstream AAR), Fengari (MIT, webapp only), BouncyCastle/apksig (their licenses), full notices in-app. See ATTRIBUTIONS.md and LICENSE.codelove.
