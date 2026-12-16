# The horizons starter — pure LÖVE, Gen 1

The starter lives in your project at `lib/` and keeps plain LÖVE as the
only structure: `main.lua` contains the love callbacks themselves. There
is **no scene-tree framework anymore** — the Godot-style node system was
removed in Gen 1 per user request. Helpers are plain modules you call
yourself, and community libraries sit beside them.

## Project layout (created by "+ → New Horizons game project")

```
main.lua                  entry: the love.load/update/draw callbacks themselves
conf.lua                  window + save identity (Defold's game.project role in LÖVE)
data/
  items/*.lua             item definitions (tables you load yourself)
  config/balance.lua      all tunable numbers
input/input_bindings.lua  action → keys map (lib/horizons/input.lua reads it)
lib/
  horizons/               our helpers: camera, input, save, util, raytrace
  g3d/                    3D models + first-person camera (groverburger)
  menori/                 scene-graph 3D renderer, glTF, shapes (rozenmad)
  hump/                   camera, vector, gamestate, timer, signal (vrld)
  bump/bump.lua           AABB collision world (kikito)
  sti/                    Tiled map loader (karai17)
  stalkerx/Camera.lua     smooth 2D camera with shake/zoom (a327ex)
  tiny-ecs/               entity-component-system (bakpakin)
  anim8/                  grid sprite-sheet animations (kikito)
  lighter/                2D dynamic lighting (Jesse Viikari)
  shadows/                2D shadows + light world (matiasah)
  json.lua                encode/decode save data (rxi)
  lurker/                 hot-reload changed .lua while running (rxi)
```

All vendored libraries are MIT-licensed; see ATTRIBUTIONS.md.

## main.lua shape

```lua
package.path = table.concat({"lib/?/init.lua", "lib/?.lua",
    "lib/bump/?.lua", "lib/horizons/?.lua", package.path}, ";")

local Camera = require("lib.horizons.camera")
local input   = require("lib.horizons.input")

function love.load()
    input.load()
end
function love.update(dt)
    if input.is_down("move_left") then ... end
    cam:follow(player, dt); cam:update(dt)
    input._end_frame()
end
function love.draw()
    cam:apply(); -- world drawing
    cam:unset();  -- HUD drawing
end
```

## Helpers (lib/horizons/)

- `Camera` — follow camera with dead-zone, shake, zoom, `to_world` conversion
- `input` — action bindings (`input.pressed("action")`, `input.is_down`)
- `save` — snapshot serializer via love.filesystem
- `util` — clamp/serialize helpers
- `raytrace` — the ray-tracing system (below)

## Ray tracing (`require 'lib.horizons.raytrace'`)

```lua
local Raytrace = require("lib.horizons.raytrace")
Raytrace.start()               -- picks the GPU shader automatically
Raytrace.update(dt, cam)       -- adopt yaw/pitch/dist camera
Raytrace.draw()                -- fullscreen path-traced pass
```

- GPU backend: GLSL fragment path tracer (bounces, cosine-weighted
  indirect light, soft shadows) — runs on GLES3/WebGL2/desktop, so every
  Android GPU vendor and the web export render it.
- CPU backend: automatic pure-Lua fallback when the shader can't compile
  (ancient WebGL1 / broken drivers), so a preview always renders.
- Scene: up to 6 spheres + ground box + directional light, all in
  `Raytrace.scene` — plain Lua tables you can mutate live.

## 3D (`lib/g3d`, `lib/menori`)

```lua
package.path = ... -- as above
local g3d    = require("lib.g3d")     -- model loading + first-person camera
local menori = require("lib.menori")  -- scene-graph renderer, glTF, shapes
```

Use either — g3d for tiny projects, menori for scene graphs, glTF models
and instanced meshes. Both run on the same universal GLSL surface.

## If a file is misplaced

main.lua runs a structure validator at boot that prints friendly notices
(e.g. `game.lua found — LÖVE only boots main.lua; rename it.`). The
console panel surfaces them; nothing crashes.

## Migration from the node framework (pre-Gen-1 projects)

- `hz.boot(...)` → write your own `love.load/update/draw`
- `hz.Node` subclasses → plain tables + your own update/draw lists
- `game/scenes/*.lua` self-registering scenes → plain modules
- camera/input/save helpers are the same modules, now node-free
