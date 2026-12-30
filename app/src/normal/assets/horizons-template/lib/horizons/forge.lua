-- lib/horizons/forge.lua — draws LoveForge scenes.
--
-- A scene is a plain table saved by the FORGE editor:
--   local forge = require("lib.horizons.forge")
--   local scene = require("forge.scene1")
--   function love.draw() forge.draw(scene) end
--
-- Entities are rectangles, circles or images with a transform, so the same
-- file feeds both the editor and the game.

local forge = {}

local imageCache = {}
local MAX_IMAGE_CACHE = 64

--- Draws a scene at an optional offset.
function forge.draw(scene, ox, oy)
	ox, oy = ox or 0, oy or 0
	if not scene or not scene.entities then return end
	for _, entity in ipairs(scene.entities) do
		forge.drawEntity(entity, ox, oy)
	end
end

--- Draws one entity (exposed so games can draw single objects).
function forge.drawEntity(entity, ox, oy)
	ox, oy = ox or 0, oy or 0
	local x, y = (entity.x or 0) + ox, (entity.y or 0) + oy
	local w, h = entity.w or 0, entity.h or 0
	local r, g, b = forge.color(entity.color)
	local rotation = (entity.rotation or 0) ~= 0

	love.graphics.push()
	love.graphics.translate(x + w / 2, y + h / 2)
	if rotation then love.graphics.rotate(math.rad(entity.rotation or 0)) end
	love.graphics.scale(entity.sx or 1, entity.sy or 1)
	love.graphics.translate(-w / 2, -h / 2)

	if entity.type == "image" and entity.image and entity.image ~= "" then
		local image = forge.image(entity.image)
		if image then
			love.graphics.setColor(1, 1, 1, 1)
			love.graphics.draw(image, 0, 0)
		else
			love.graphics.setColor(r, g, b, 1)
			love.graphics.rectangle("fill", 0, 0, w, h)
		end
	elseif entity.type == "circle" then
		love.graphics.setColor(r, g, b, 1)
		love.graphics.circle("fill", w / 2, h / 2, math.min(w, h) / 2)
	else
		love.graphics.setColor(r, g, b, 1)
		love.graphics.rectangle("fill", 0, 0, w, h)
	end
	love.graphics.pop()
	love.graphics.setColor(1, 1, 1, 1)
end

--- Finds an entity by name (handy for gameplay).
function forge.find(scene, name)
	if not scene or not scene.entities then return nil end
	for _, entity in ipairs(scene.entities) do
		if entity.name == name then return entity end
	end
	return nil
end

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
	-- keep the cache bounded so long sessions do not grow forever
	local count = 0
	for _ in pairs(imageCache) do count = count + 1 end
	if count >= MAX_IMAGE_CACHE then imageCache = {} end
	imageCache[path] = image
	return image
end

return forge
