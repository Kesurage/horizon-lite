# lib/ — vendored Lua libraries (all MIT/permissive, see ATTRIBUTIONS.md)

Loaded from conf.lua package.path. Prefer `require 'lib.<name>'`.

| Path | What it is |
|---|---|
| lib/horizons/ | the template's own helpers (camera, input, save, raytrace …) |
| lib/hump/ | hump — camera, vector, gamestate, timer, signal (vrld, MIT) |
| lib/bump/bump.lua | bump.lua — AABB collision world (kikito, MIT) |
| lib/sti/ | STI — Tiled map loader (karai17, MIT/X11) |
| lib/stalkerx/Camera.lua | STALKER-X — smooth 2D camera, shake/zoom (a327ex, MIT) |
| lib/tiny-ecs/ | tiny-ecs — ECS for modular entity composition (bakpakin, MIT) |
| lib/anim8/ | anim8 — grid sprite-sheet animations (kikito, MIT) |
| lib/lighter/ | Lighter — 2D dynamic lighting (Jesse Viikari, MIT) |
| lib/shadows/ | Shädows — 2D shadows + light world (matiasah, MIT) |
| lib/json.lua | json.lua — encode/decode save data (rxi, MIT) |
| lib/lurker/ | lurker — hot-reload changed .lua while running (rxi, MIT) |

3D (g3d, menori) is NOT bundled in new projects anymore — install from
the workshop (+ → INSTALL) into lib/, then `require 'lib.g3d'` /
`require 'lib.menori'`.
