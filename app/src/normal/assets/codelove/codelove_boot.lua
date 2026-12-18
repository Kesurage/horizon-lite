-- codelove_boot.lua — CodeLove runtime entry shim (injected at preview staging).
-- LÖVE's boot runs `require "main"` from the game source root. The staged
-- snapshot renames nothing in the user's project; instead this file becomes
-- the snapshot's main.lua and the user's real main.lua becomes main_game.lua.
-- Order of operations (all pcall-guarded — the game runs even if the tracer
-- dies):
--   1. require "codelove_trace" (registers the require() spy so the game's
--      own module loads get narrated);
--   2. require "main_game" — the user's original entry, which defines
--      love.load/update/draw etc.;
--   3. trace.install() AFTER the game file ran: now every love.* callback
--      the game actually defined exists and gets wrapped. (v1.2.0 testing
--      caught the first design — wrapping BEFORE the game loads wrapped
--      nothing, because slots are empty at that point.)
-- What the user sees: the console narrates the whole boot — modules
-- loading, love.load timing, then per-frame heartbeat/SLOW/ERROR lines
-- while playing.

local ok, trace = pcall(require, "codelove_trace")
if ok and type(trace) == "table" then
  -- spy first so the game's requires narrate as they happen
  if type(trace.spy_require) == "function" then pcall(trace.spy_require) end
end

-- Now run the user's real entry. A syntax error here still goes through
-- LÖVE's normal boot error path (error_printer → the live console).
local fine, err = pcall(require, "main_game")
if not fine then
  print("[trace] ERROR user main.lua failed to load: " .. tostring(err))
  error(err, 0)
end

-- The game file has run: its love.load/update/draw exist. Wrap them now.
if ok and type(trace) == "table" and type(trace.install) == "function" then
  pcall(trace.install)
end
