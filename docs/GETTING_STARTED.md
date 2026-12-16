# Getting started — 10 minutes to your first game

## 1. Open the studio

Open `app/index.html` (or the standalone `download/horizon-lite/index.html`). You see: files on the left, the editor in the middle, **Preview** on the right, and a Console/Debug/Inspect dock at the bottom. It runs from a single file — save it anywhere, open it offline, it works.

## 2. Run the sample

Press **▶ Run** (or Ctrl+Enter). The preview boots the sample: a bouncing ball, 60 fps. Open the **Debug** tab — FPS, draw calls. Open **Inspect** — the game's globals. That's the whole loop: edit → Run → look.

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

Mouse/touch: click in the preview — `love.mousepressed(x, y, button, istouch)` fires. On a phone the touch arrives there too.

## 5. Assets

Sidebar → **Assets** → **＋ upload**, choose a PNG. Then:

```lua
function love.load()
  img = love.graphics.newImage("hero.png")
end
function love.draw()
  love.graphics.draw(img, 400, 300)
end
```

## 6. Start a real project

**＋ Project** → pick a template (Pong, Clicker, Shooter, Platformer…). Each is a complete readable game — open `main.lua` and read it top to bottom; they're written to teach.

## 7. Save & share

- Your project auto-saves in the browser. **Export** produces a `mygame.love` — a real LÖVE project zip that runs on desktop LÖVE 11.5 unchanged.

## 8. Learn the engine

**F1** opens the in-app guide and searchable API reference. For the full course (callbacks, drawing, filesystem, patterns, debugging, porting), read `docs/ENGINE_MANUAL.md` or its PDF.

That's everything you need. Ship something.
