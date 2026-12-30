-- lib/horizons/lighting.lua — lighting presets, soft fallback lights and
-- per-sprite normal maps on top of the bundled lighter plugin.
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
-- lights that are off screen. Call lighting.draw() while your camera
-- transform is active: everything it draws follows the current transform.
--
-- Lighting 2.0 (roadmap "normal maps"):
--   lighting.setNormalMap(sprite, normalImage) — register a normal map
--   lighting.drawLit(sprite, x, y, sx, sy, ox, oy) — draw with per-pixel lights
--   lighting.setNormalStrength(0.8) — how strong the relief looks (0..1)
-- Without the lighter plugin the ambient pass now falls back to soft radial
-- gradient lights (a generated Image — no shader), so every project gets
-- readable lighting; with the plugin the shadow world draws as before.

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
lighting.normalStrength = 0.8

local Lighter = nil
local ok, module = pcall(require, "lib.lighter")
if ok then Lighter = module end

-- Normal-map registry: drawable -> normalImage. Weak keys, so a sprite that
-- gets garbage collected takes its normal map with it.
local normalMaps = setmetatable({}, { __mode = "k" })

-- The 8 nearest lights are sent as eight plain vec4 uniforms (position.xy,
-- radius, intensity) instead of a uniform array: plain vec4 sends work on
-- every LÖVE version this template runs on, array sends do not.
local NORMAL_CODE = [[
uniform Image normalTex;
uniform vec4 sprite;    // world x, y, width, height
uniform vec4 light0; uniform vec4 light1; uniform vec4 light2; uniform vec4 light3;
uniform vec4 light4; uniform vec4 light5; uniform vec4 light6; uniform vec4 light7;
uniform vec3 tint0; uniform vec3 tint1; uniform vec3 tint2; uniform vec3 tint3;
uniform vec3 tint4; uniform vec3 tint5; uniform vec3 tint6; uniform vec3 tint7;
uniform vec3 ambColor;
uniform float strength;

vec3 term(vec4 light, vec3 tint, vec2 world, vec3 n) {
	if (light.w <= 0.0) return vec3(0.0);
	vec2 delta = light.xy - world;
	float dist = length(delta) + 0.0001;
	// The light floats a little above the plane so flat surfaces keep some
	// diffuse instead of glowing only at the silhouette.
	vec3 L = normalize(vec3(delta, 52.0));
	float facing = max(dot(n, L), 0.0);
	float reach = clamp(1.0 - dist / light.z, 0.0, 1.0);
	return tint * facing * reach * reach * light.w;
}

vec4 effect(vec4 color, Image tex, vec2 uv, vec2 pix) {
	vec4 base = Texel(tex, uv) * color;
	vec3 nraw = Texel(normalTex, uv).xyz * 2.0 - 1.0;
	nraw.xy = nraw.xy * strength;
	// Rebuild z so the normal always points out of the surface.
	vec3 n = normalize(vec3(nraw.xy, sqrt(max(0.25, 1.0 - dot(nraw.xy, nraw.xy)))));
	vec2 world = sprite.xy + uv * sprite.zw;
	vec3 sum = term(light0, tint0, world, n)
		+ term(light1, tint1, world, n)
		+ term(light2, tint2, world, n)
		+ term(light3, tint3, world, n)
		+ term(light4, tint4, world, n)
		+ term(light5, tint5, world, n)
		+ term(light6, tint6, world, n)
		+ term(light7, tint7, world, n);
	return vec4(base.rgb * (ambColor + sum), base.a);
}
]]

local normalEffect, effectReady = nil, false

local function makeEffect()
	if normalEffect ~= nil then return end
	local make = love.graphics.newPixelEffect or love.graphics.newShader
	if not make then return end
	local worked, effect = pcall(make, NORMAL_CODE)
	if worked and effect then
		normalEffect = effect
		effectReady = true
	end
end

local function applyEffect(effect)
	local setter = love.graphics.setPixelEffect or love.graphics.setShader
	if setter then setter(effect) end
end

--- Registers a normal map for a sprite (an Image or Canvas).
function lighting.setNormalMap(drawable, normalImage)
	if drawable and normalImage then normalMaps[drawable] = normalImage end
end

function lighting.clearNormalMap(drawable)
	normalMaps[drawable] = nil
end

--- How strong the relief appears: 0 (flat) .. 1 (full normal mapping).
function lighting.setNormalStrength(value)
	lighting.normalStrength = math.max(0.0, math.min(1.0, tonumber(value) or 0.8))
end

local function dimensions(drawable)
	if drawable.getDimensions then
		return drawable:getDimensions()
	end
	return drawable:getWidth(), drawable:getHeight()
end

local function plainDraw(drawable, x, y, sx, sy, ox, oy)
	love.graphics.draw(drawable, x, y, 0, sx or 1, sy or sx or 1, ox or 0, oy or 0)
end

--- Sends the eight lights nearest to a point as individual uniforms.
local function sendLights(effect, x, y)
	local candidates = lighting._litOrder or {}
	lighting._litOrder = candidates
	local count = 0
	for _, light in pairs(lighting.lights) do
		count = count + 1
		local dx, dy = light.x - x, light.y - y
		light._d = dx * dx + dy * dy
		candidates[count] = light
	end
	for i = #candidates, count + 1, -1 do candidates[i] = nil end
	table.sort(candidates, function(a, b) return a._d < b._d end)
	for i = 1, 8 do
		local light = candidates[i]
		local name = "light" .. (i - 1)
		local tint = "tint" .. (i - 1)
		if light then
			effect:send(name, light.x, light.y, light.radius or 180, light.a or 1)
			effect:send(tint, light.r or 1, light.g or 1, light.b or 1)
		else
			effect:send(name, 0, 0, 1, 0)
			effect:send(tint, 0, 0, 0)
		end
	end
end

--- Draws a sprite with per-pixel normal-map lighting. Only scale and origin
--- are honoured; rotate lit sprites by baking the rotation into the image.
function lighting.drawLit(drawable, x, y, sx, sy, ox, oy)
	if drawable == nil then return end
	local normalImage = normalMaps[drawable]
	makeEffect()
	if not normalImage or not effectReady then
		plainDraw(drawable, x, y, sx, sy, ox, oy)
		return
	end
	local w, h = dimensions(drawable)
	sx = sx or 1
	sy = sy or sx
	ox = ox or 0
	oy = oy or 0
	local ambient = lighting.preset.ambient
	normalEffect:send("normalTex", normalImage)
	normalEffect:send("sprite", x - ox * sx, y - oy * sy, w * sx, h * sy)
	normalEffect:send("ambColor",
		lighting.ambientColor[1] + ambient,
		lighting.ambientColor[2] + ambient,
		lighting.ambientColor[3] + ambient)
	normalEffect:send("strength", lighting.normalStrength)
	sendLights(normalEffect, x, y)
	applyEffect(normalEffect)
	love.graphics.draw(drawable, x, y, 0, sx, sy, ox, oy)
	applyEffect(nil)
end

-- ---------------------------------------------------------------------------
-- Soft lightmap: a screen-sized canvas holding the ambient darkness, with a
-- soft hole erased around every visible light. Works with or without the
-- lighter plugin (with it, the holes respect the shadow visibility polygons),
-- and needs no shader — including the web export.
-- ---------------------------------------------------------------------------

-- White radial light (opaque centre, transparent rim) for the tint pass.
local gradientImage
-- Black radial "darkness" (transparent centre, opaque rim) for the holes.
local holeImage

local function makeGradient(size, invert)
        local data = love.image.newImageData(size, size)
        local half = size / 2 - 0.5
        for py = 0, size - 1 do
                local dy = py - half
                for px = 0, size - 1 do
                        local dx = px - half
                        local d = math.sqrt(dx * dx + dy * dy) / half
                        local fall = d >= 1 and 0 or (1 - d) * (1 - d)
                        local a = invert and (1 - fall) or fall
                        if invert then
                                data:setPixel(px, py, 0, 0, 0, a)
                        else
                                data:setPixel(px, py, 1, 1, 1, a)
                        end
                end
        end
        return love.graphics.newImage(data)
end

local function ensureGradients()
        if not gradientImage then gradientImage = makeGradient(64, false) end
        if not holeImage then holeImage = makeGradient(64, true) end
end

local darknessCanvas, canvasWidth, canvasHeight

local function darknessAlpha()
        return math.max(0, math.min(1, 1 - (tonumber(lighting.preset.ambient) or 0.38)))
end

--- Renders the darkness layer into the lightmap canvas. The camera
--- transform active when lighting.draw() was called stays in effect, so the
--- holes land where the lights are on screen; the transform is restored.
local function renderDarkness()
        local dpi = love.graphics.getDPIScale and love.graphics.getDPIScale() or 1
        local w, h = love.graphics.getWidth(), love.graphics.getHeight()
        local pw = math.max(1, math.floor(w * dpi + 0.5))
        local ph = math.max(1, math.floor(h * dpi + 0.5))
        if not darknessCanvas or canvasWidth ~= pw or canvasHeight ~= ph then
                darknessCanvas = love.graphics.newCanvas(pw, ph)
                canvasWidth, canvasHeight = pw, ph
        end
        love.graphics.setCanvas(darknessCanvas)
        love.graphics.push()
        -- The canvas is addressed in pixels; keep the camera in logical units.
        love.graphics.scale(dpi, dpi)
        love.graphics.clear(0, 0, 0, darknessAlpha())
        love.graphics.setBlendMode("replace", "alphamultiply")
        love.graphics.setColor(1, 1, 1, 1)
        if lighting.world then
                -- Lighter draws each light's gradient inside its shadow
                -- visibility polygon; swap in the darkness gradient so the
                -- polygon becomes a hole in the ambient layer.
                local swapped = {}
                for _, handle in ipairs(lighting.world.lights) do
                        swapped[#swapped + 1] = { handle = handle, image = handle.gradientImage,
                                r = handle.r, g = handle.g, b = handle.b, a = handle.a }
                        handle.gradientImage, handle.r, handle.g, handle.b, handle.a = holeImage, 1, 1, 1, 1
                end
                lighting.world:drawLights()
                for _, saved in ipairs(swapped) do
                        local handle = saved.handle
                        handle.gradientImage, handle.r, handle.g, handle.b, handle.a =
                                saved.image, saved.r, saved.g, saved.b, saved.a
                end
        else
                for _, light in pairs(lighting.lights) do
                        local radius = (light.radius or 180) * 2
                        love.graphics.draw(holeImage, light.x - radius / 2, light.y - radius / 2,
                                0, radius / 64, radius / 64)
                end
        end
        love.graphics.pop()
        love.graphics.setCanvas()
        return darknessCanvas, dpi
end

--- Adds a soft colour tint over the lit areas (the glow of coloured lights).
local function drawTint()
        love.graphics.setBlendMode("add", "alphamultiply")
        for _, light in pairs(lighting.lights) do
                local radius = (light.radius or 180) * 2
                love.graphics.setColor(light.r or 1, light.g or 1, light.b or 1, (light.a or 1) * 0.25)
                love.graphics.draw(gradientImage, light.x - radius / 2, light.y - radius / 2,
                        0, radius / 64, radius / 64)
        end
end

-- ---------------------------------------------------------------------------
-- Public API (1.x surface unchanged, plus the normal-map additions)
-- ---------------------------------------------------------------------------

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

--- Draws the ambient darkness with a soft, shadowed hole around every near
--- light, then a faint tint of the light colours. Call after the world, with
--- the same camera transform active that drew the world.
function lighting.draw()
        if lighting.lightCount == 0 then return end
        local r, g, b, a = love.graphics.getColor()
        local blend, blendAlpha = love.graphics.getBlendMode()
        local lineW = love.graphics.getLineWidth()
        ensureGradients()
        if love.graphics.getCanvas() == nil and love.graphics.newCanvas and darknessAlpha() > 0 then
                local canvas, dpi = renderDarkness()
                -- Screen space: the darkness must cover the whole screen
                -- whatever the camera does, and the camera must survive.
                love.graphics.push()
                love.graphics.origin()
                love.graphics.setColor(1, 1, 1, 1)
                love.graphics.setBlendMode("alpha", "alphamultiply")
                love.graphics.draw(canvas, 0, 0, 0, 1 / dpi, 1 / dpi)
                love.graphics.pop()
        else
                -- Rendering inside another canvas (post-processing): keep the
                -- simple composite that works in any target.
                love.graphics.setColor(0, 0, 0, darknessAlpha())
                love.graphics.rectangle("fill", 0, 0, love.graphics.getWidth(), love.graphics.getHeight())
        end
        drawTint()
        love.graphics.setColor(r, g, b, a)
        love.graphics.setBlendMode(blend, blendAlpha)
        love.graphics.setLineWidth(lineW)
end

return lighting
