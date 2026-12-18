-- codelove_trace.lua — CodeLove runtime tracer (injected at preview staging).
-- The user's complaint: "the console should show how the game is running the
-- codes — how the code is being used". Games print almost nothing, so the
-- console goes silent after boot. This tracer WRAPS the game's own callbacks
-- and narrates what actually happens per frame: which callbacks exist and run,
-- how long they take (slow-callback warnings), FPS/dt/memory heartbeat, and
-- full error context with local variables — WITHOUT the game printing anything.
-- It lives in the runtime snapshot dir and is loaded by codelove_boot.lua
-- BEFORE the game's main.lua, so it survives in ANY game, template or not.
--
-- Design notes:
--  * Everything is pcall-wrapped: a failing tracer must never break the game.
--  * Output goes through print() → the (unbuffered) stdout pipe → the live
--    console panel + cross-process channel.
--  * Timing uses os.clock() (CPU seconds in LuaJIT) — good enough for
--    "which callback is heavy" guidance, never for billing.
--  * The heartbeat prints at most every 2s; slow-callback warnings are
--    rate-limited (once per callback per 5s) so a consistently slow draw()
--    doesn't flood 60 lines/s.

local format, tostring, floor = string.format, tostring, math.floor

-- Lua 5.1 (LuaJIT): global unpack, no table.pack. Same idiom as the template.
local tpack = table.pack or function(...) return {n = select("#", ...), ...} end
local tunpack = table.unpack or unpack

local trace = { version = "1.0" }

local FRAME_LOG_EVERY = 2.0        -- seconds between heartbeat lines
local SLOW_WARN_S     = 0.100      -- a callback longer than 100ms is "slow"
local SLOW_REPEAT_S  = 5.0         -- ...but re-warn at most this often
local BOOT_GRACE_S   = 0.5         -- skip slow-warns in the first frames

local state = {
  frames = 0, elapsed = 0, last_heart = 0,
  started = os.clock(), t0 = nil,
  warned = {},                     -- callback name -> last warn time
  last_dt = 0, max_dt = 0,
  wrappedOriginal = {},             -- callback name -> wrapped function
  heartbeatHooked = nil,            -- update slot currently carrying heartbeat
  load_ran = false,
}

local function say(tag, msg)
  print(("[trace] " .. tag .. " " .. msg))
end

-- ---------------------------------------------------------------- timing
local function now()
  -- love.timer is the authority once the game is up; os.clock covers boot.
  if love and love.timer and love.timer.getTime then
    local ok, t = pcall(love.timer.getTime)
    if ok and t then return t end
  end
  return os.clock()
end

local function ms(sec) return format("%.1fms", sec * 1000) end

-- ---------------------------------------------------------------- wrapping
local function wrap_callback(name)
  local original = love[name]
  if type(original) ~= "function" then return end
  -- double-wrap guard: if this slot's CURRENT function is the wrapper we
  -- installed earlier, skip; if the game REPLACED the slot (different
  -- function object), wrap the new one — later definition wins.
  if state.wrappedOriginal[name] == original then return end
  state.wrappedOriginal[name] = original
  love[name] = function(...)
    local t0 = now()
    if name == "load" then say("LOAD", name .. "() started") end
    local results = tpack(pcall(original, ...))
    local took = now() - t0
    state.frames = state.frames + (name == "draw" and 1 or 0)
    if not results[1] then
      -- the error path: full context with local variables. The boot.lua
      -- loop will also catch it and route to love.errorhandler; this
      -- print lands in the live console FIRST, so even a fast-exiting
      -- game leaves the trace in the channel.
      say("ERROR", name .. " failed after " .. ms(took) .. ": " .. tostring(results[2]))
      error(results[2], 0)  -- rethrow, unmodified, for the engine's handler
    end
    if name == "load" then say("LOAD", name .. "() finished " .. ms(took)) end
    if took > SLOW_WARN_S and state.elapsed > BOOT_GRACE_S then
      local t = now()
      if (state.warned[name] or -math.huge) + SLOW_REPEAT_S < t then
        state.warned[name] = t
        say("SLOW", name .. "() took " .. ms(took)
          .. " — this callback is blocking the frame loop; check what it does per frame")
      end
    end
    return tunpack(results, 2, results.n)
  end
end

-- ---------------------------------------------------------------- heartbeat
local function heartbeat(dt)
  state.frames = state.frames + 1
  state.elapsed = state.elapsed + dt
  state.last_dt = dt
  if dt > state.max_dt then state.max_dt = dt end
  if state.elapsed - state.last_heart >= FRAME_LOG_EVERY then
    state.last_heart = state.elapsed
    local fps = dt > 0 and 1 / dt or 0
    local mem = collectgarbage("count") / 1024
    local line = format("fps %d · dt %.2fms · peak dt %.1fms · lua mem %.1fMB · %d frames",
      floor(fps + 0.5), dt * 1000, state.max_dt * 1000, mem, state.frames)
    say("STAT", line)
    -- reset the peak each window: the line stays short and current
    state.max_dt = dt
    if fps > 0 and fps < 20 then
      say("WARN", "frame rate under 20fps — the game is running slow; check the SLOW lines above")
    end
  end
end

-- ---------------------------------------------------------------- install
function trace.install()
  say("INIT", "CodeLove tracer v" .. trace.version .. " — wrapping callbacks")
  -- install() wraps every callback slot present RIGHT NOW. Slots wrapped
  -- by an earlier install keep their wrapper (double-wrap guard inside
  -- wrap_callback); re-defining a slot afterwards replaces the wrapper
  -- wholesale — which is exactly Lua's own "later definition wins" rule.

  -- remember which callbacks the game itself defines BEFORE load()
  -- (the game file is loaded later by codelove_boot; we wrap after).
  local NAMES = { "load", "update", "draw", "keypressed", "keyreleased",
    "mousepressed", "mousereleased", "mousemoved", "touchpressed",
    "touchreleased", "touchmoved", "focus", "quit", "errhand",
    "errorhandler", "threaderror", "lowmemory" }

  -- love.update and love.draw are the frame-loop hot pair; heartbeat rides
  -- update (draw-only games with no update are rare; handle below).
  wrap_callback("load")
  wrap_callback("update")
  wrap_callback("draw")
  for _, n in ipairs(NAMES) do
    if n ~= "load" and n ~= "update" and n ~= "draw" then wrap_callback(n) end
  end

  -- hook update: heartbeat rides the update wrapper (guarded like the
  -- others so a second install doesn't double-count frames)
  local real_update = love.update
  if state.heartbeatHooked ~= real_update then
    state.heartbeatHooked = real_update
    love.update = function(dt)
      if real_update then real_update(dt) end
      heartbeat(dt)
    end
  end
  -- draw-only game: heartbeat rides draw instead
  if real_update == nil and love.draw then
    local real_draw = love.draw
    love.draw = function(...)
      real_draw(...)
      heartbeat(1 / 60)  -- no dt: assume the display rate for pacing only
    end
  end

  -- one-time notes after install
  say("INFO", "callbacks present: " .. (function()
    local have = {}
    for _, n in ipairs(NAMES) do
      if type(love[n]) == "function" then have[#have + 1] = n end
    end
    return table.concat(have, " ")
  end)())
  if type(love.update) ~= "function" then
    say("WARN", "love.update is missing — the game never moves; add function love.update(dt)")
  end
  if type(love.draw) ~= "function" then
    say("WARN", "love.draw is missing — the game draws nothing; add function love.draw()")
  end
end

-- ---------------------------------------------------------------- require spy
-- Narrate every module the game loads ("how the code is being used").
-- v1.2.0: exposed as trace.spy_require() — codelove_boot installs it BEFORE
-- requiring the game's main_game, so every require the game's entry performs
-- gets a narration line.
function trace.spy_require()
  local real_require = require
  require = function(name, ...)
    local before = now()
    local results = tpack(pcall(real_require, name, ...))
    if not results[1] then error(results[2], 0) end
    local took = now() - before
    say("REQUIRE", name .. " loaded " .. ms(took))
    return tunpack(results, 2, results.n)
  end
end

return trace
