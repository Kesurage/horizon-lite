# Horizon-Lite

**A native Lua & LÖVE game studio for Android — inspired by CodeLove, built for one open-world game.**

> Base: CodeLove by joa-no (GPL-3.0), as a fork of our own work — GPL-3.0 grants the right to use and modify the code, so no separate permission is needed.
> Runs LÖVE 12.0-dev (zlib; pinned 2026-12-10, tracks upstream main) via the love-android native runtime. Not affiliated with the LÖVE project, Defold, or CodeLove.

Horizon-Lite is a complete code-first game studio that runs entirely on your
phone: project folders, a Lua editor, the game runtime and console, and
multi-platform export — no PC needed at any step.

## What Horizon-Lite does

| Feature | What it does |
| --- | --- |
| **Horizon pure-LÖVE starter** (`lib/`) | plain love callbacks + camera/input/save helpers, ray-tracing system, g3d + menori 3D, 12 vendored MIT libraries (hump, bump, STI, STALKER-X, tiny-ecs, anim8, lighter, shadows, json, lurker) — Lua on LÖVE |
| **Starter open-world game** | Don't-Starve-like top-down: harvest trees/rocks/bushes, item drops, hotbar inventory, eating, day/night, autosave — ready to extend |
| **Typed file creation** | + → "New game file (choose type)" → Entity / Scene / World layer / Item / UI / Config / Script — lands in the right folder with runnable boilerplate |
| **New Horizon game project** | + → one tap writes the whole structured template into your project folder |
| **OLED HUD interface** | Near-black charcoal theme with amber accents, tuned for the phone — see Settings → Appearance |
| **Offline multi-platform export** | Android APK/AAB on device; Web (love.js) bundle on device; PC Windows + Linux zips on device (bundled official LÖVE 11.5 runtimes, fused on-phone) |
| **Per-game signing** | Each exported game gets its own offline signing identity — 30-year certificates, v1+v2+v3 signatures, installs on old and new Android |

Everything CodeLove had stays: Lua syntax editor (Sora), SAF project folders,
in-game console, `.love` import/export, offline per-game APK/AAB export,
themes, languages (EN/PT/ES).

## Repository layout

```
app/                     the Android app (CodeLove base + horizon additions)
  src/normal/java/…/     editor: Workspace, templates, exporters, …
  src/main/cpp/          LÖVE native runtime (love + megasource submodules)
  src/normal/assets/horizons-template/   the game template (framework + starter game)
docs/                    framework guide, engine manual, release notes
webapp/                  companion single-file web IDE (browser testing of Lua code)
tools/                   build & validation scripts
signing/                 release keystore (see docs/RELEASE.md)
vendor/love2d/           reference source snapshot (LÖVE 11.5 tag)
app/.../cpp/love         the actual runtime: LÖVE 12.0-dev submodule pin
submodules               love + megasource at the CodeLove 1.3.0 pins
```

## Building the APK

CI builds it on every push to `main` (GitHub Actions → artifact
`horizon-lite-apk`) and attaches signed APKs to `v*` tag releases. Locally:

```bash
git clone --recurse-submodules https://github.com/Kesurage/horizon-lite
cd horizon-lite
export CODELOVE_RELEASE_STORE_FILE=$PWD/signing/horizons-release.jks
export CODELOVE_RELEASE_STORE_PASSWORD=horizonslite2026
export CODELOVE_RELEASE_KEY_ALIAS=horizons
export CODELOVE_RELEASE_KEY_PASSWORD=horizonslite2026
bash ./gradlew assembleNormalRecordRelease
# → app/build/outputs/apk/normalRecord/release/app-normal-record-release.apk
```

Requirements: JDK 17, Android SDK platform 37, NDK 27.3.13750724, CMake +
Ninja. See `docs/codelove-upstream/rebuild-and-relink.md` for the native
runtime details.

## Credits

Horizon-Lite is a continuation of the CodeLove 1.3.0 codebase (GPL-3.0, by
joa-no); GPL-3.0 grants the right to use and modify it, so no separate
permission is needed. The engine
that runs games is LÖVE (love2d.org). The file editor is Sora (rosemoe).
Full attributions: `ATTRIBUTIONS.md`, `LICENSE`, `LICENSING.md`.

## License

GPL-3.0 (see LICENSE) — inherited from CodeLove. Third-party: LÖVE (zlib),
Sora Editor (LGPL, upstream AAR), Fengari (MIT, webapp only),
BouncyCastle/apksig (their licenses), full notices in-app. See
ATTRIBUTIONS.md and LICENSE.codelove.

## The game this engine is built for

Open-world top-down (galaxy-scale ambitions, chunked streaming),
Minecraft-ish survival loop, world items, Don't Starve Together vibe. The
template in `app/src/normal/assets/horizons-template/` is the starting
skeleton: chunk generation rules in `game/world/biomes.lua`, entities as
nodes in `game/entities/`, items as data in `data/items/`, balance in
`data/config/balance.lua`. Extend it from there.
