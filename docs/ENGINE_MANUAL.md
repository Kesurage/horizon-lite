# horizon-lite — Engine Manual

*The complete guide to LÖVE-style game development in horizon-lite — written for people who have never used LÖVE.*

This manual teaches the engine itself: how a LÖVE game is structured, how every module works, what the numbers mean, and how horizon-lite's preview implements them. Read it top to bottom for a course, or jump to a section as a reference.

---

## 1. What LÖVE is (and what horizon-lite gives you)

horizon-lite is a native Android studio (built on the CodeLove codebase) plus a companion web IDE; both run real LÖVE code. LÖVE (love2d.org) is a game **framework**, not an engine with an editor. You write plain Lua files; the framework calls your functions 60 times a second and draws whatever you asked for. There is no scene editor, no property panel — just code. That is exactly the philosophy CodeLove brought to Android and horizon-lite brings to any browser.

A LÖVE "game" is a folder (or zip) containing at minimum:

```
mygame/
  main.lua      the program
  conf.lua      (optional) window settings
  assets...     images, sounds, fonts (optional)
```

Zipped, that folder becomes `mygame.love`, which runs on desktop LÖVE. In horizon-lite, the **Project files** panel *is* that folder; **Run** boots it in the preview; **Export** zips it into a real `.love`.

## 2. The game loop — the only theory you need

Every LÖVE game runs this loop, managed by the engine:

```
boot → conf.lua → love.load()  (once)
   ┌──────────────────────────────────────────┐
   │  events (keys/mouse/touch) → callbacks   │
   │  love.update(dt)                         │
   │  love.draw()                              │
   └──────────── repeat ~60× per second ───────┘
```

- `love.update(dt)` changes your game's **state** (positions, score, logic).
- `love.draw()` turns that state into **pixels**. Never draw in update, never compute in draw.
- `dt` (delta time) is the fraction of seconds the previous frame took. **Always multiply movement by `dt`** so speed is "per second", identical on a 60 Hz phone and a 144 Hz monitor.

Minimal complete game:

```lua
x, vx = 100, 300          -- state lives in globals (simple) or locals

function love.load() end  -- optional if you initialize inline

function love.update(dt)
  x = x + vx * dt         -- 300 pixels per second, every second
  if x > 700 then vx = -vx end
end

function love.draw()
  love.graphics.circle("fill", x, 300, 40)
end
```

## 3. Callbacks — the engine's phone numbers

Define these functions and the engine calls them:

| Callback | When | Signature |
| --- | --- | --- |
| `love.load(arg)` | once at startup | command-line args table |
| `love.update(dt)` | every frame, before draw | seconds since last frame |
| `love.draw()` | every frame | — |
| `love.keypressed(key, scancode, isrepeat)` | key goes down | `key == "space"` etc. |
| `love.keyreleased(key, scancode)` | key comes up | |
| `love.textinput(text)` | typed text (IME-safe) | for text fields |
| `love.mousepressed(x, y, button, istouch, presses)` | press begins | **also fires for touch** |
| `love.mousereleased(x, y, button, istouch, presses)` | press ends | |
| `love.mousemoved(x, y, dx, dy, istouch)` | pointer moves | deltas in dx/dy |
| `love.wheelmoved(x, y)` | scroll | y>0 is up |
| `love.touchpressed(id, x, y, dx, dy, pressure)` | finger down | id identifies finger |
| `love.touchreleased/.touchmoved` | finger up/move | same shape |
| `love.resize(w, h)` | canvas resized / phone rotated | |
| `love.focus(f)` | window/app focus gained/lost | |
| `love.quit()` | about to exit | return `true` to abort |
| `love.filedropped(file)` | file dragged onto window | |
| `love.lowmemory()` | mobile memory pressure | unload things |
| `love.conf(t)` | **conf.lua only**, before load | set window options |

Two input styles, pick per situation:

```lua
-- polling: "is it held?" — movement, charging, dragging
function love.update(dt)
  if love.keyboard.isDown("left") then player.x = player.x - 300*dt end
end

-- events: "it just happened" — jumps, menu clicks, typing
function love.keypressed(key)
  if key == "escape" then love.event.quit() end
end
function love.mousepressed(x, y, button, istouch)   -- one handler = mouse AND phone
  player.target = {x, y}
end
```

On Android, a touch also arrives as a `mousepressed` with `istouch = true` — so mouse-only games are already touch-playable. (horizon-lite does the same in preview.)

## 4. Drawing — `love.graphics`

### Colors

Colors are 0–255 per channel; alpha 0–1 (or 0–255; the runtime normalizes).

```lua
love.graphics.setColor(255, 200, 60)        -- everything after draws orange
love.graphics.setColor(255, 255, 255, 0.5)  -- half-transparent white
```

### Shapes

```lua
love.graphics.setColor(255, 90, 90)
love.graphics.rectangle("fill", x, y, w, h)        -- "fill" or "line"; optional radius:
love.graphics.rectangle("fill", x, y, w, h, 10)   -- rounded corners
love.graphics.circle("line", 400, 300, 50)        -- mode, cx, cy, radius
love.graphics.arc("fill", 400, 300, 50, 0, math.pi) -- radians, clockwise
love.graphics.line(0, 0, 100, 200)                -- or a table of points
love.graphics.polygon("fill", 10,10, 200,10, 100,150)  -- "fill" needs convex
love.graphics.points(5, 5, 100, 100)              -- dots
love.graphics.setLineWidth(3)                     -- thickness for "line" mode
```

### Text

```lua
font = love.graphics.newFont(24)      -- built-in font at 24px
love.graphics.setFont(font)
love.graphics.print("Score: " .. score, 10, 10)   -- x,y = top-left of baseline
love.graphics.printf("long text that wraps", 100, 100, 300, "center")
-- limit=300px, align: left center right justify
```

Numbers don't auto-concat: `.. score` (Lua string concat) is required.

### Images (assets)

```lua
hero = love.graphics.newImage("hero.png")   -- upload hero.png in the Assets panel
love.graphics.draw(hero, x, y)               -- position
love.graphics.draw(hero, x, y, r, sx, sy)    -- rotation radians, scale
love.graphics.draw(hero, x, y, 0, 2, 2)     -- twice the size
```

In horizon-lite, upload the image first (sidebar → Assets → ＋ upload); the name you upload is the name the Lua reads.

### The transform stack (camera, rotation)

```lua
love.graphics.push()          -- remember current transform
  love.graphics.translate(400, 300)   -- move origin
  love.graphics.rotate(t)             -- spin everything after
  love.graphics.scale(2)              -- zoom ×2
  love.graphics.circle("fill", 0, 0, 30)  -- drawn at (400,300), doubled, rotated
love.graphics.pop()           -- back to normal
```

This is how cameras work: `push → translate(-camera.x, -camera.y) → draw world → pop`, then draw the HUD at normal coordinates.

## 5. Files — `love.filesystem`

The project folder *is* the filesystem. Reads and writes go through it (horizon-lite backs it with browser storage; desktop LÖVE backs it with the `.love` zip + a save dir).

```lua
local data = love.filesystem.read("levels/1.txt")   -- nil if missing
love.filesystem.write("save.txt", score)
love.filesystem.append("log.txt", "reached level 2\n")
if love.filesystem.exists("save.txt") then ... end
for line in love.filesystem.lines("save.txt") do print(line) end
for _, name in ipairs(love.filesystem.getDirectoryItems("levels")) do ... end
love.filesystem.createDirectory("levels")
```

Writing a save: serialize a table yourself (or store `key=value` lines and parse with `for line in ...`).

## 6. Time, random, math — `love.timer` / `love.math`

```lua
love.timer.getFPS()            -- current frames per second
love.timer.getTime()           -- seconds since boot (clock)
love.math.random(1, 6)         -- die roll (integers → integer result)
love.math.random()             -- float 0..1
love.math.random(1.0, 2.0)     -- float in range
love.math.randomNormal(1, 0)   -- gaussian
```

Plain Lua `math` is also always available: `math.sin/cos/abs/floor/max/min/huge/pi`, `string.format`, `table.insert/remove`, `#t` length. Angles are **radians** everywhere (`math.rad(180) == math.pi`).

## 7. Sound — `love.audio`

```lua
music = love.audio.newSource("music.ogg", "stream")  -- long files: stream
ping   = love.audio.newSource("ping.wav", "static")  -- short fx: static
music:setLooping(true)
music:play()
ping:play()          -- retriggered freely
music:setVolume(0.5) -- per source
love.audio.stop()    -- everything
```

Upload the files in Assets first. (`"static"` vs `"stream"` matters on real LÖVE; in preview both play via `<audio>`.)

## 8. `conf.lua` — settings before the game

```lua
function love.conf(t)
  t.window.title = "My Game"
  t.window.width = 800
  t.window.height = 600
  t.window.resizable = true
  -- t.identity = "mygame-saves"
  -- t.window.vsync = true
end
```

horizon-lite reads `width/height/title` at Run and sizes the preview canvas.

## 9. Structuring bigger games

The pattern that scales from 50 to 5000 lines:

```lua
-- main.lua — the state machine
states = {}
local current

function setState(name, ...)
  current = states[name]
  if current.enter then current.enter(...) end
end

states.menu = {
  draw = function() love.graphics.print("press space", 300, 280) end,
  keypressed = function(key) if key == "space" then setState("game") end end,
}

states.game = {
  enter = function() score = 0 end,
  update = function(dt) score = score + dt end,
  draw = function() love.graphics.print("score " .. math.floor(score), 10, 10) end,
}

function love.load() setState("menu") end
function love.update(dt) if current.update then current.update(dt) end end
function love.draw() current.draw() end
function love.keypressed(key) if current.keypressed then current.keypressed(key) end end
```

Multiple files: put `player.lua` in the project, then `local player = require("player")` (`require` uses the project FS, no `.lua` suffix). Objects-as-tables:

```lua
-- player.lua
local Player = {}
Player.__index = Player
function Player.new(x, y) return setmetatable({x=x, y=y}, Player) end
function Player:update(dt) self.x = self.x + 100*dt end
function Player:draw() love.graphics.circle("fill", self.x, self.y, 10) end
return Player
```

## 10. Debugging in horizon-lite

- **`print()` → Console tab.** Everything: values, tables (`print(#list)`), markers. Repeats collapse automatically.
- **Debug tab**: live FPS, frame time, draw calls per frame, frame count, heap.
- **Inspect tab**: every global your game created, with live values — watch `score` change as you play.
- **Errors**: a Lua error stops the run, paints the LÖVE-style blue error screen with the message + line, and logs in red to the console. The editor's line numbers + `Ctrl+F`-style Find get you there.
- Classic checks: `print(type(x))` when something is nil; wrap suspicious calls in `print(pcall(f))`.

## 11. Preview vs desktop LÖVE — porting notes

Code you write here is real LÖVE code. What differs:

| Thing | horizons-lite preview | desktop LÖVE 11.5/12 |
| --- | --- | --- |
| VM | Lua 5.3 (Fengari) | LuaJIT (5.1-compatible) |
| graphics backend | 2D canvas | OpenGL/Vulkan |
| images | uploaded assets only | any file in the project |
| audio | `<audio>` for uploads | OpenAL, full Source API |
| physics/threads/shaders | stubbed/omitted | full |
| `love.filesystem` writes | browser localStorage | real save dir |

To move a project to desktop: **Export** the `.love` and drag it onto LÖVE. Physics-heavy games need porting the sim (Box2D calls are stubbed here); everything else transfers as-is.

## 11a. Native runtime engine (Patch 1, Dec 2026)

The on-device runtime (what RUN plays) is built from **LÖVE 12.0-dev** —
the same codebase upstream ships as `main` — pinned at `bbd573c`
(2026-12-10), with SDL 3.4.10 through Megasource and NDK r27. The
web-preview panel above is a different thing (Fengari in JS) and is not
the engine the APK runs. Consequences you may notice on-device:

- **WebP images decode natively** (`simplewebp`, header-only, zlib) —
  `.webp` assets work without conversion.
- `isDown()` with no arguments raises a proper error instead of returning
  an empty result (matches upstream #2377).
- Shader-layer rendering (`shaderlayer` render-target flag, MRT with
  `gl_Layer`) and `defines` in newShader options exist — advanced 3D
  code that uses them now runs; the Gen-1 template's raytracer doesn't
  need them and keeps working unchanged.
- Vulkan and OpenGL renderers both carry the newest upstream fixes; the
  app's renderer picker (OpenGL/Vulkan) maps straight onto them.

We track the 12.0 branch, not a release tag: upstream calls it "in
development" (milestone ~91%), so pins advance deliberately — each patch
release moves them forward when the tree looks stable, exactly as this
one does. If a future pin ever breaks, the last tag (`v0.10.0`) is the
fallback.

## 12. Recipe book

Bounce with walls: reverse velocity on bounds. Orbit: `x = cx + r*cos(t); y = cy + r*sin(t)`. Grids: nested `for`. Timers: `t = t + dt; if t > interval then t = 0; ... end`. Blinking: `visible = (t % 1) < 0.5`. Screen shake: `translate(random(-s,s), random(-s,s))` after push. Particles: table of `{x,y,vx,vy,life}` updated with dt, drawn as points. All of these run in the preview today — and identically on desktop LÖVE.

---

*horizons-lite vendors the LÖVE source for reference (`vendor/love2d`, zlib license — 11.5 tag, plus the 12.0-dev submodule pin the native runtime actually builds from) and CodeLove (`vendor/codelove`, GPL-3.0); the preview API mirrors their documented behavior. Fengari (MIT) powers the Lua VM.*
