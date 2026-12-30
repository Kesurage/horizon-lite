-- lib/horizons/forge.lua — draws and simulates LoveForge scenes.
--
-- A scene is a plain table saved by the FORGE editor:
--   local forge = require("lib.horizons.forge")
--   local scene = require("forge.scene1")
--   function love.draw() forge.draw(scene) end
--
-- Entities are rectangles, circles or spritesheet images with a transform
-- and optional gameplay flags (tag, solid, visible). The same file feeds
-- the editor and the game.

local forge = {}

local imageCache = {}
local quadCache = {}
local MAX_IMAGE_CACHE = 64

-- --------------------------------------------------------------- scene draw

--- Draws a scene at an optional offset: background, entities, darkness.
function forge.draw(scene, ox, oy)
	ox, oy = ox or 0, oy or 0
	if not scene then return end
	local r, g, b = forge.color(scene.background)
	if scene.background and scene.background ~= "" then
		love.graphics.setColor(r, g, b, 1)
		love.graphics.rectangle("fill", 0, 0,
			scene.width or love.graphics.getWidth(),
			scene.height or love.graphics.getHeight())
	end
	for _, entity in ipairs(scene.entities or {}) do
		if entity.visible ~= false then
			forge.drawEntity(entity, ox, oy)
		end
	end
	local darkness = scene.darkness or 0
	if darkness > 0 then
		love.graphics.setColor(0, 0, 0, math.min(0.95, darkness))
		love.graphics.rectangle("fill", 0, 0,
			scene.width or love.graphics.getWidth(),
			scene.height or love.graphics.getHeight())
	end
	love.graphics.setColor(1, 1, 1, 1)
end

--- Draws one entity (exposed so games can draw single objects).
function forge.drawEntity(entity, ox, oy)
	ox, oy = ox or 0, oy or 0
	local x, y = (entity.x or 0) + ox, (entity.y or 0) + oy
	local w, h = entity.w or 0, entity.h or 0
	local cr, cg, cb = forge.color(entity.color)

	love.graphics.push()
	love.graphics.translate(x + w / 2, y + h / 2)
	if (entity.rotation or 0) ~= 0 then
		love.graphics.rotate(math.rad(entity.rotation or 0))
	end
	love.graphics.scale(entity.sx or 1, entity.sy or 1)
	love.graphics.translate(-w / 2, -h / 2)

	if entity.type == "image" and entity.image and entity.image ~= "" then
		local image = forge.image(entity.image)
		if image then
			love.graphics.setColor(1, 1, 1, 1)
			local quad = forge.quad(image, entity)
			if quad then
				love.graphics.draw(image, quad, 0, 0)
			else
				love.graphics.draw(image, 0, 0)
			end
		else
			love.graphics.setColor(cr, cg, cb, 1)
			love.graphics.rectangle("fill", 0, 0, w, h)
		end
	elseif entity.type == "circle" then
		love.graphics.setColor(cr, cg, cb, 1)
		love.graphics.circle("fill", w / 2, h / 2, math.min(w, h) / 2)
	else
		love.graphics.setColor(cr, cg, cb, 1)
		love.graphics.rectangle("fill", 0, 0, w, h)
	end
	love.graphics.pop()
	love.graphics.setColor(1, 1, 1, 1)
end

--- Advances a spritesheet animation (entity.frames > 1).
function forge.animate(entity, dt)
	if not entity or (entity.frames or 1) <= 1 then return entity end
	local fps = math.max(1, entity.fps or 8)
	entity.time = (entity.time or 0) + dt
	local frame = math.floor(entity.time * fps) + 1
	if frame > entity.frames then
		if entity.loop == false then
			frame = entity.frames
		else
			frame = ((frame - 1) % entity.frames) + 1
			entity.time = entity.time - (entity.frames / fps)
		end
	end
	entity.frame = frame
	return entity
end

-- ------------------------------------------------------------- entity queries

--- Finds an entity by name.
function forge.find(scene, name)
	if not scene or not scene.entities then return nil end
	for _, entity in ipairs(scene.entities) do
		if entity.name == name then return entity end
	end
	return nil
end

--- All entities carrying a tag (LoveForge-style tags).
function forge.findByTag(scene, tag)
	local found = {}
	if not scene or not scene.entities then return found end
	for _, entity in ipairs(scene.entities) do
		if entity.tag == tag then table.insert(found, entity) end
	end
	return found
end

--- True when the entity blocks movement.
function forge.isSolid(entity)
	return entity ~= nil and entity.solid == true
end

--- Entities that overlap a rectangle and are solid.
function forge.solidsAt(scene, x, y, w, h)
	local found = {}
	if not scene or not scene.entities then return found end
	for _, entity in ipairs(scene.entities) do
		if forge.isSolid(entity)
			and x < (entity.x or 0) + (entity.w or 0)
			and x + w > (entity.x or 0)
			and y < (entity.y or 0) + (entity.h or 0)
			and y + h > (entity.y or 0) then
			table.insert(found, entity)
		end
	end
	return found
end

--- Moves an entity with axis-separated collision against solid entities.
-- Returns hitX, hitY (true when that axis was blocked).
function forge.move(entity, dx, dy, scene)
	local hitX, hitY = false, false
	local x, y, w, h = entity.x or 0, entity.y or 0, entity.w or 0, entity.h or 0
	if dx ~= 0 then
		local nx = x + dx
		if #forge.solidsAt(scene, nx, y, w, h) > 0 then
			hitX = true
		else
			entity.x = nx
		end
	end
	if dy ~= 0 then
		local ny = y + dy
		if #forge.solidsAt(scene, entity.x or x, ny, w, h) > 0 then
			hitY = true
		else
			entity.y = ny
		end
	end
	return hitX, hitY
end

-- -------------------------------------------------------------- behaviors

--- LoveForge-style behaviors, applied after the movement preset.
-- entity.behavior = "bob" | "spin" | "patrol" | "draggable"
--   bob:      behaviorAmount = amplitude (px), one cycle per 2 s
--   spin:     behaviorAmount = degrees per second
--   patrol:   behaviorAmount = range (px), behaviorSpeed = px per second
--   draggable: follows the pointer while pressed inside the entity
function forge.applyBehavior(entity, dt)
	local kind = entity.behavior or ""
	if kind == "" then return entity end
	entity.time = (entity.time or 0) + dt

	if kind == "bob" then
		entity.baseY = entity.baseY or entity.y
		local amplitude = entity.behaviorAmount or 8
		entity.y = entity.baseY + math.sin(entity.time * 3.14159) * amplitude
	elseif kind == "spin" then
		entity.rotation = (entity.rotation or 0) + (entity.behaviorAmount or 30) * dt
	elseif kind == "patrol" then
		entity.baseX = entity.baseX or entity.x
		entity.patrolDir = entity.patrolDir or 1
		local range = entity.behaviorAmount or 64
		local speed = entity.behaviorSpeed or 40
		entity.x = entity.x + entity.patrolDir * speed * dt
		if entity.x > entity.baseX + range then
			entity.x = entity.baseX + range
			entity.patrolDir = -1
		elseif entity.x < entity.baseX - range then
			entity.x = entity.baseX - range
			entity.patrolDir = 1
		end
	elseif kind == "draggable" then
		if love.mouse.isDown(1) then
			local mx, my = love.mouse.getPosition()
			if not entity.dragging then
				if mx >= (entity.x or 0) and mx <= (entity.x or 0) + (entity.w or 0)
					and my >= (entity.y or 0) and my <= (entity.y or 0) + (entity.h or 0) then
					entity.dragging = true
					entity.dragOffX, entity.dragOffY = mx - entity.x, my - entity.y
				end
			end
			if entity.dragging then
				entity.x = mx - entity.dragOffX
				entity.y = my - entity.dragOffY
			end
		else
			entity.dragging = nil
		end
	end
	return entity
end

-- ---------------------------------------------------------- movement presets

--- LoveForge-style movement presets, driven by the keyboard.
-- entity.preset = { type = "top_down_rpg" | "platformer", speed = ... }
function forge.applyPreset(entity, dt, scene)
	local preset = entity.preset or {}
	local kind = preset.type or "none"
	local vx, vy = entity.vx or 0, entity.vy or 0

	if kind == "top_down_rpg" then
		local speed = preset.speed or 140
		local ax, ay = 0, 0
		if love.keyboard.isDown("left", "a") then ax = ax - 1 end
		if love.keyboard.isDown("right", "d") then ax = ax + 1 end
		if love.keyboard.isDown("up", "w") then ay = ay - 1 end
		if love.keyboard.isDown("down", "s") then ay = ay + 1 end
		if ax ~= 0 and ay ~= 0 then
			local inv = 1 / math.sqrt(2)
			ax, ay = ax * inv, ay * inv
		end
		vx, vy = ax * speed, ay * speed
	elseif kind == "platformer" then
		local gravity = preset.gravity or 1400
		local jumpSpeed = preset.jumpSpeed or 460
		local maxFall = preset.maxFall or 900
		local speed = preset.speed or 180
		local ax = 0
		if love.keyboard.isDown("left", "a") then ax = ax - 1 end
		if love.keyboard.isDown("right", "d") then ax = ax + 1 end
		vx = ax * speed
		vy = math.min(vy + gravity * dt, maxFall)
		if entity.onGround and (love.keyboard.isDown("space", "up", "w")) then
			vy = -jumpSpeed
			entity.onGround = false
		end
	else
		return
	end

	entity.vx, entity.vy = vx, vy
	local hitX, hitY = forge.move(entity, vx * dt, vy * dt, scene)
	if hitX then entity.vx = 0 end
	if hitY then
		if kind == "platformer" and vy > 0 then entity.onGround = true end
		entity.vy = 0
	else
		entity.onGround = false
	end
end

-- --------------------------------------------------------------- resources

--- Returns r, g, b in 0..1 from an RRGGBB hex string.
function forge.color(hex)
	if type(hex) ~= "string" or #hex < 6 then return 1, 1, 1 end
	local r = tonumber(hex:sub(1, 2), 16)
	local g = tonumber(hex:sub(3, 4), 16)
	local b = tonumber(hex:sub(5, 6), 16)
	if not r or not g or not b then return 1, 1, 1 end
	return r / 255, g / 255, b / 255
end

--- Loads (and caches) an image from the project.
function forge.image(path)
	local cached = imageCache[path]
	if cached then return cached end
	local ok, image = pcall(love.graphics.newImage, path)
	if not ok then return nil end
	local count = 0
	for _ in pairs(imageCache) do count = count + 1 end
	if count >= MAX_IMAGE_CACHE then imageCache = {} end
	imageCache[path] = image
	return image
end

--- Quad for the current animation frame of a spritesheet entity.
function forge.quad(image, entity)
	local frames = entity.frames or 1
	if frames <= 1 then return nil end
	local fw = entity.frameWidth
	local fh = entity.frameHeight
	if not fw or fw <= 0 or not fh or fh <= 0 then return nil end
	local frame = math.max(1, math.min(frames, entity.frame or 1))
	local key = string.format("%s|%d|%d|%d", entity.image, fw, fh, frame)
	local quad = quadCache[key]
	if quad then return quad end
	local columns = math.max(1, math.floor(image:getWidth() / fw))
	local qx = ((frame - 1) % columns) * fw
	local qy = math.floor((frame - 1) / columns) * fh
	quad = love.graphics.newQuad(qx, qy, fw, fh, image:getDimensions())
	quadCache[key] = quad
	return quad
end

return forge
