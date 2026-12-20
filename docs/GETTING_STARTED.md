# Getting started — 10 minutes to your first game

## 1. Open the studio

Open the app. You see: the project tree on the left, the editor in the middle, and the console dock. Projects live in real folders on your device (SAF) — open one with **☰ → Select main folder**, or import a `.love` archive.

## 2. Run your game

Press **▶ Play**. The game boots on the real LÖVE runtime; the console shows `print` output live. That's the whole loop: edit → Play → look.

## 3. Make it yours

In `main.lua`, try changing things and pressing Run again:

```lua
function love.update(dt)
  x = x + vx * dt
  if x > 750 or x < 50 then vx = -vx end
  y = y + math.sin(love.timer.getTime() * 2) * 100 * dt   -- ← add a wave
end
```

Autocomplete: type `love.gra` — a popup lists every `love.graphics.*` function with its signature; Enter inserts it.

## 4. Input

```lua
function love.keypressed(key)
  print("pressed", key)          -- watch the Console tab
end

function love.update(dt)
  if love.keyboard.isDown("right") then vx = 300 else vx = 0 end
end
```

Touch: tap the game — `love.mousepressed(x, y, button, istouch)` fires on device too.

## 5. Assets

Put your PNGs, fonts and sounds into the project folder (tree → **＋ Add** → **New folder**, or copy files in with your file manager) and load them:

```lua
function love.load()
  img = love.graphics.newImage("hero.png")
end
function love.draw()
  love.graphics.draw(img, 400, 300)
end
```

## 6. Start a real project

**＋ Add** → **New file** in the project root — start with `main.lua` (LÖVE runs it directly). Add `conf.lua` for window settings, then whatever folders your game needs. Want a library? Sidebar → **LIB** (Workshop) installs classic LÖVE libraries (g3d, bump, STI, anim8…) into your `lib/` in one tap.

## 7. Save & share

- Your project lives in a real SAF folder on your device. **Export** produces a `mygame.love` — a real LÖVE project zip that runs on desktop LÖVE 12 unchanged — or a standalone signed APK you can install anywhere.

## 8. Learn the engine

**F1** opens the in-app guide and searchable API reference. For the full course (callbacks, drawing, filesystem, patterns, debugging, porting), read `docs/ENGINE_MANUAL.md` or its PDF.

That's everything you need. Ship something.
