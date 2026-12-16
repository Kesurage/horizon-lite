-- lib/horizons/camera.lua — plain follow camera with shake and zoom.
-- No scene tree: construct with Camera.new() and call :update/:apply yourself.

local util = require("lib.horizons.util")

local Camera = {}
Camera.__index = Camera

function Camera.new()
	local self = setmetatable({}, Camera)
	self.x, self.y = 0, 0          -- world position the camera centers on
	self.zoom = 1
	self.dead_zone = 12            -- px before the follow kicks in
	self.shake_time, self.shake_power = 0, 0
	return self
end

function Camera:follow(target, dt, speed)
	if not target then return end
	local speed = speed or 6
	local dx = target.x - self.x
	local dy = target.y - self.y
	if math.abs(dx) > self.dead_zone or math.abs(dy) > self.dead_zone then
		local t = util.clamp(speed * dt, 0, 1)
		self.x = self.x + dx * t
		self.y = self.y + dy * t
	end
end

function Camera:shake(power, time)
	self.shake_power = power or 4
	self.shake_time = time or 0.2
end

function Camera:update(dt)
	if self.shake_time > 0 then
		self.shake_time = self.shake_time - dt
	end
end

-- Apply the transform; pair with :unset() after drawing world content.
function Camera:apply()
	local w, h = love.graphics.getWidth(), love.graphics.getHeight()
	local sx, sy = 0, 0
	if self.shake_time > 0 then
		local p = self.shake_power * (self.shake_time / 0.2)
		sx = (math.random() * 2 - 1) * p
		sy = (math.random() * 2 - 1) * p
	end
	love.graphics.push()
	love.graphics.translate(w / 2 + sx, h / 2 + sy)
	love.graphics.scale(self.zoom)
	love.graphics.translate(-self.x, -self.y)
end

function Camera:unset()
	love.graphics.pop()
end

-- screen px -> world px
function Camera:to_world(sx, sy)
	local w, h = love.graphics.getWidth(), love.graphics.getHeight()
	return (sx - w / 2) / self.zoom + self.x, (sy - h / 2) / self.zoom + self.y
end

return Camera
