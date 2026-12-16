-- main.lua — Horizons-Lite entry point (pure LÖVE, Gen 1).
-- No engine framework of our own: love callbacks ARE the structure.
-- Helpers live in lib/horizons/ (camera, input, save, util, raytrace);
-- community libraries live in lib/ (see lib/README.md).

-- 1) make 'require "hump"' / 'require "sti"' / ... resolve into lib/
package.path = table.concat({
	"lib/?/init.lua", "lib/?.lua", "lib/bump/?.lua", "lib/horizons/?.lua",
	package.path,
}, ";")

local Camera   = require("lib.horizons.camera")
local input    = require("lib.horizons.input")
local util     = require("lib.horizons.util")
local Raytrace = require("lib.horizons.raytrace")

-- available but unused in this starter (require them when you need them):
-- local json     = require("lib.json")        -- save-file encode/decode
-- local lurker   = require("lib.lurker")      -- hot-reload .lua on change
-- local tiny     = require("lib.tiny-ecs.tiny") -- entity-component-system
-- local sti      = require("lib.sti")         -- Tiled map loader
-- local bump     = require("lib.bump.bump")   -- AABB collision
-- local anim8    = require("lib.anim8")       -- sprite-sheet animation
-- local lighter  = require("lib.lighter")    -- 2D dynamic lighting
-- 3D (g3d, menori): not bundled — install from the workshop (+) into lib/,
-- then require("lib.g3d") / require("lib.menori") as usual.

--------------------------------------------------------------------- state
local cam = Camera.new()
local player = { x = 0, y = 0, speed = 260 }
local show_raytrace = false
local ray_rot = 0

-- 2) friendly structure validator: warns (never crashes) about misplaced
--    files, so the editor can show a clear notice instead of a mystery
--    boot failure. Runs once on load.
local function validateProject()
	local notices = {}
	local function exists(path)
		local info = love.filesystem.getInfo(path)
		return info ~= nil
	end

	if not exists("main.lua") then
		-- unreachable here (we ARE main.lua) but kept for completeness
		notices[#notices + 1] =
			"main.lua is missing — every LÖVE game boots from it."
	end
	if not exists("conf.lua") then
		notices[#notices + 1] =
			"No conf.lua (optional, but recommended for window settings)."
	end
	-- common slips the editor sees from new projects:
	local slips = {
		{ from = "game.lua",     to = "main.lua",
			msg = "game.lua found — LÖVE only boots main.lua; rename it." },
		{ from = "init.lua",     to = "main.lua",
			msg = "loose init.lua at root — LÖVE looks for main.lua there." },
		{ from = "main.love",    to = "packaged elsewhere",
			msg = "a .love archive inside the project — remove it, run the folder." },
		{ from = "lib.lua",      to = "lib/ folder",
			msg = "lib.lua is a file; libraries belong in the lib/ folder." },
	}
	for _, slip in ipairs(slips) do
		if exists(slip.from) then
			notices[#notices + 1] = slip.msg
		end
	end
	-- folders that must not hold code:
	for _, wrong in ipairs({ "assets.lua", "src.lua" }) do
		if exists(wrong) then
			notices[#notices + 1] = wrong .. " at root looks misplaced."
		end
	end
	if exists("data") then
		local files = love.filesystem.getDirectoryItems("data")
		local strays = {}
		for _, f in ipairs(files) do
			if f:sub(-4) == ".lua" and f ~= "config" then
				-- data/ should hold item/config scripts; fine
			end
		end
	end
	if #notices > 0 then
		print("[horizons] project structure notices:")
		for _, n in ipairs(notices) do print("  • " .. n) end
	end
	return notices
end

--------------------------------------------------------------------- hooks
function love.load()
	input.load()
	validateProject()
	love.graphics.setBackgroundColor(0.06, 0.07, 0.09)
	cam.zoom = 1
	print("[horizons] Gen-1 starter loaded — pure LÖVE, no scene tree.")
	print("[horizons] press R to toggle the ray-tracing demo.")
end

function love.update(dt)
	-- movement through the action bindings (desktop)
	local dx, dy = 0, 0
	if input.is_down("move_left")  then dx = dx - 1 end
	if input.is_down("move_right") then dx = dx + 1 end
	if input.is_down("move_up")    then dy = dy - 1 end
	if input.is_down("move_down")  then dy = dy + 1 end
	if dx ~= 0 or dy ~= 0 then
		local len = math.sqrt(dx * dx + dy * dy)
		player.x = player.x + dx / len * player.speed * dt
		player.y = player.y + dy / len * player.speed * dt
	end

	cam:follow(player, dt)
	cam:update(dt)
	input._end_frame()

	if show_raytrace then
		ray_rot = ray_rot + dt * 0.4
		Raytrace.scene.camera.yaw = ray_rot
		Raytrace.update(dt)
	end
end

function love.draw()
	if show_raytrace then
		Raytrace.draw()
	else
		cam:apply()
		-- ground grid
		love.graphics.setColor(0.16, 0.18, 0.22)
		local gs = 64
		local gx, gy = math.floor(cam.x / gs) * gs, math.floor(cam.y / gs) * gs
		for i = -12, 12 do
			love.graphics.line(gx + i * gs, gy - 12 * gs, gx + i * gs, gy + 12 * gs)
			love.graphics.line(gx - 12 * gs, gy + i * gs, gx + 12 * gs, gy + i * gs)
		end
		-- player
		love.graphics.setColor(0.92, 0.66, 0.31)
		love.graphics.circle("fill", player.x, player.y, 18)
		love.graphics.setColor(0.35, 0.62, 0.92)
		love.graphics.circle("line", player.x, player.y, 26)
		cam:unset()
	end

	-- HUD (screen space)
	love.graphics.setColor(0.92, 0.93, 0.95)
	love.graphics.print("Horizons Gen-1 · pure LÖVE starter", 12, 12)
	love.graphics.setColor(0.5, 0.55, 0.6)
	local mode = show_raytrace and "ray-tracing demo (R)" or "2D starter (R = ray-trace)"
	love.graphics.print(mode, 12, 32)
	love.graphics.print("WASD / arrows / touch-drag to move", 12, 48)
end

------------------------------------------------------------------ events
function love.keypressed(key, scancode, isrepeat)
	input._key(key, true)
	if key == "r" and not isrepeat then show_raytrace = not show_raytrace end
end

function love.keyreleased(key, scancode)
	input._key(key, false)
end

function love.mousepressed(x, y, button, istouch, presses)
	input.pointer_down(x, y, istouch)
end

function love.mousereleased(x, y, button, istouch, presses)
	input.pointer_up(x, y, istouch)
end

function love.mousemoved(x, y, dx, dy, istouch)
	input.pointer_move(x, y, dx, dy, istouch)
end

-- touch: drag to move the player toward the finger
function love.touchpressed(id, x, y, dx, dy, pressure)
	input.pointer_down(x, y, true)
end

function love.touchreleased(id, x, y, dx, dy, pressure)
	input.pointer_up(x, y, true)
end

local drag = nil
function love.touchmoved(id, x, y, dx, dy, pressure)
	input.pointer_move(x, y, dx, dy, true)
	-- simple follow-finger movement
	local wx, wy = cam:to_world(x, y)
	player.x, player.y = wx, wy
end

-- On a Lua error: print the full trace (shows in the Horizons console)
-- and show a readable message instead of crashing silently.
function love.errorhandler(message)
	print("=== ERROR ===")
	print(message)
	print(debug.traceback("", 2))
	return function()
		love.graphics.setColor(35, 30, 50)
		love.graphics.rectangle("fill", 0, 0,
			love.graphics.getWidth(), love.graphics.getHeight())
		love.graphics.setColor(240, 240, 255)
		love.graphics.print("Something went wrong — see the console panel.", 24, 24)
		love.graphics.print(tostring(message):gsub("%s+", " "):sub(1, 60), 24, 44)
		love.graphics.print("Press any key to continue.", 24, 64)
	end
end
