-- lib/horizons/lighting.lua — lighting presets on top of the bundled
-- lighter plugin (with a no-plugin fallback).
--
--   local lighting = require("lib.horizons.lighting")
--   lighting.attach({ preset = "medium" })
--   lighting.addLight("player", 400, 300, 240, 1, 0.9, 0.7)
--   function love.draw()
--     -- draw the world, then:
--     lighting.draw()
--   end
--   function love.update(dt) lighting.update(dt) end
--
-- Presets trade quality for speed on phones:
--   low    — no shadows, 4 lights, strong ambient
--   medium — shadows for nearby lights, 8 lights
--   high   — shadows for every light, 16 lights, weak ambient
--
-- Lights outside lighting.setCamera()'s radius are removed from the light
-- world and re-added when they come back, so a big level does not pay for
-- lights that are off screen.

local lighting = {}

lighting.PRESETS = {
	low = { ambient = 0.55, maxLights = 4, shadows = false },
	medium = { ambient = 0.38, maxLights = 8, shadows = true },
	high = { ambient = 0.18, maxLights = 16, shadows = true },
}

lighting.presetName = "medium"
lighting.preset = lighting.PRESETS.medium
lighting.cameraX, lighting.cameraY = 0, 0
lighting.radius = 520
lighting.lights = {}
lighting.lightCount = 0
lighting.world = nil
lighting.ambientColor = { 0.02, 0.03, 0.08 }

local Lighter = nil
local ok, module = pcall(require, "lib.lighter")
if ok then Lighter = module end

--- Creates the light world. Options: preset, ambient, radius.
function lighting.attach(options)
	options = options or {}
	lighting.setPreset(options.preset or lighting.presetName)
	lighting.radius = options.radius or lighting.radius
	if options.ambientColor then lighting.ambientColor = options.ambientColor end
	lighting.lights = {}
	lighting.lightCount = 0
	if Lighter then
		lighting.world = Lighter()
	else
		lighting.world = nil
	end
	return lighting
end

function lighting.setPreset(name)
	lighting.presetName = name
	lighting.preset = lighting.PRESETS[name] or lighting.PRESETS.medium
end

--- Centre used for light culling (call it from love.update).
function lighting.setCamera(x, y)
	lighting.cameraX, lighting.cameraY = x, y
end

--- Adds (or updates) a light. id is any stable key (a name, a table, ...).
function lighting.addLight(id, x, y, radius, r, g, b, a)
	local existing = lighting.lights[id]
	if existing then
		existing.x, existing.y = x, y
		existing.radius = radius or existing.radius
		return existing
	end
	local light = {
		x = x, y = y,
		radius = radius or 180,
		r = r or 1, g = g or 1, b = b or 1, a = a or 1,
		handle = nil,
	}
	lighting.lights[id] = light
	lighting.lightCount = lighting.lightCount + 1
	return light
end

function lighting.removeLight(id)
	local light = lighting.lights[id]
	if not light then return end
	if lighting.world and light.handle then
		lighting.world:removeLight(light.handle)
	end
	lighting.lights[id] = nil
	lighting.lightCount = lighting.lightCount - 1
end

--- Adds an occluder polygon (a table of x, y numbers).
function lighting.addPolygon(polygon)
	if lighting.world then lighting.world:addPolygon(polygon) end
end

--- Culls far lights and moves the near ones. Call every frame.
function lighting.update(dt)
	if not lighting.world then return end
	local preset = lighting.preset
	local cx, cy = lighting.cameraX, lighting.cameraY
	local shown = 0
	-- nearest lights first, so the budget goes to what the player sees.
	-- The scratch table is reused: no allocation every frame.
	local ordered = lighting._ordered or {}
	lighting._ordered = ordered
	local count = 0
	for _, light in pairs(lighting.lights) do
		local dx, dy = light.x - cx, light.y - cy
		light.distance = dx * dx + dy * dy
		count = count + 1
		ordered[count] = light
	end
	for i = #ordered, count + 1, -1 do ordered[i] = nil end
	table.sort(ordered, function(a, b) return a.distance < b.distance end)
	for _, light in ipairs(ordered) do
		shown = shown + 1
		local near = light.distance <= (lighting.radius + light.radius) ^ 2
			and shown <= preset.maxLights
		if near and not light.handle then
			light.handle = lighting.world:addLight(light.x, light.y, light.radius,
				light.r, light.g, light.b, light.a)
		elseif not near and light.handle then
			lighting.world:removeLight(light.handle)
			light.handle = nil
		elseif near and light.handle then
			lighting.world:updateLight(light.handle, light.x, light.y, light.radius)
		end
	end
end

--- Draws the ambient darkness and the near lights. Call after the world.
function lighting.draw()
	-- ambient darkness: cheaper than any shader and works without plugins
	local r, g, b = lighting.ambientColor[1], lighting.ambientColor[2], lighting.ambientColor[3]
	love.graphics.setColor(r, g, b, lighting.preset.ambient)
	love.graphics.rectangle("fill", 0, 0, love.graphics.getWidth(), love.graphics.getHeight())
	love.graphics.setColor(1, 1, 1, 1)
	if lighting.world then
		lighting.world:drawLights()
	end
end

return lighting
