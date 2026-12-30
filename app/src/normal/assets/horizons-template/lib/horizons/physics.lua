-- lib/horizons/physics.lua — friendly love.physics builders for the
-- horizons framework. The physics roadmap item: fixture presets, a collision
-- matrix, joint helpers, queries and debug drawing, so a scene can adopt
-- real physics without writing Box2D boilerplate.
--
--   local physics = require("lib.horizons.physics")
--   local world = physics.attach({ gravity = 800 })
--   local crate = physics.box(world, { x = 400, y = 100, w = 48, h = 48 })
--   local floor = physics.box(world, { x = 400, y = 520, w = 720, h = 32, type = "static" })
--   function love.update(dt) physics.update(world, dt) end
--   function love.draw()
--     love.graphics.draw(crate.image, crate.body:getPosition())
--     physics.debug(world)
--   end
--
-- Every builder returns a rig: a small table with .body, .fixture and .shape
-- whose calls fall through to the body, so `crate:getX()` and
-- `crate.body:getPosition()` both work. Bodies track their own sprite and
-- drawing info: physics.setSprite(crate, { image = img }) then
-- physics.draw(world) renders them at their simulated spots.

local physicsLib = {}

--- Downward pull in love coordinates: y grows toward the screen bottom,
--- so the default gravity of 800 pulls falling bodies toward the floor.

local function clampNumber(value, fallback)
        value = tonumber(value)
        if value == nil or value ~= value then return fallback end
        return value
end

--- Creates a world with sensible phone defaults.
--- options: gravity (downward pixels/s^2, default 800), meter (pixels per
--- meter, Box2D scale, default 30), allowSleep, callbacks.beginContact.
function physicsLib.attach(options)
        options = options or {}
        local gravity = options.gravity or 800
        local world = love.physics.newWorld(0, gravity, options.allowSleep ~= false)
        world:setMeter(clampNumber(options.meter, 30))
        physicsLib.scripts[world] = { sprites = {}, version = 1 }
        if options.callbacks and options.callbacks.beginContact then
                world:setCallbacks(function(a, b, coll)
                        options.callbacks.beginContact(a, b, coll)
                end)
        end
        return world
end

-- Per-world metadata (sprites registry) — weak keys so a collected world
-- releases its bookkeeping.
physicsLib.scripts = setmetatable({}, { __mode = "k" })

local function meta(world)
        local store = physicsLib.scripts[world]
        if not store then
                store = { sprites = {} }
                physicsLib.scripts[world] = store
        end
        return store
end

local BODY_TYPES = { static = "static", kinematic = "kinematic", dynamic = "dynamic" }

--- Common body + fixture assembly used by every shape builder.
local function assemble(world, spec)
        spec = spec or {}
        local kind = BODY_TYPES[spec.type or "dynamic"] or "dynamic"
        local body = love.physics.newBody(world, clampNumber(spec.x, 0), clampNumber(spec.y, 0), kind)
        if spec.angle then body:setAngle(spec.angle) end
        if kind ~= "static" then
                if spec.velocity then body:setLinearVelocity(spec.velocity[1] or 0, spec.velocity[2] or 0) end
                if spec.fixedRotation then body:setFixedRotation(true) end
                if spec.gravityScale then body:setGravityScale(spec.gravityScale) end
        end
        if spec.label then meta(world).labels = meta(world).labels or {}
                meta(world).labels[spec.label] = body
        end
        return body
end

--- Wraps a body + fixture so the usual Body methods can be called on the
--- rig directly, while .body, .fixture and .shape stay reachable.
local function rig(body, fixture, shape, kind)
        return setmetatable({ body = body, fixture = fixture, shape = shape, type = kind }, {
                __index = function(_, key)
                        local value = body[key]
                        if type(value) == "function" then
                                return function(_, ...) return value(body, ...) end
                        end
                        return value
                end,
        })
end

--- Accepts a rig or a plain Body everywhere a body is expected.
local function asBody(value)
        if type(value) == "table" and value.body then return value.body end
        return value
end
physicsLib.asBody = asBody

local function fixtureDefaults(fixture, spec)
        fixture:setDensity(clampNumber(spec.density, 1))
        fixture:setRestitution(clampNumber(spec.restitution, 0.2))
        fixture:setFriction(clampNumber(spec.friction, 0.4))
        return fixture
end

--- Box (rectangle) body. spec: x, y, w, h, plus assemble/fixture fields.
function physicsLib.box(world, spec)
        spec = spec or {}
        local body = assemble(world, spec)
        local shape = love.physics.newRectangleShape(clampNumber(spec.w, 32), clampNumber(spec.h, 32))
        local fixture = love.physics.newFixture(body, shape)
        return rig(body, fixtureDefaults(fixture, spec), shape, "box"), body
end

--- Circle body. spec: x, y, r, ...
function physicsLib.circle(world, spec)
        spec = spec or {}
        local body = assemble(world, spec)
        local shape = love.physics.newCircleShape(clampNumber(spec.r, 16))
        local fixture = love.physics.newFixture(body, shape)
        return rig(body, fixtureDefaults(fixture, spec), shape, "circle"), body
end

--- Polygon body. spec: points = { x1, y1, x2, y2, ... } (convex, max 8).
function physicsLib.polygon(world, spec)
        spec = spec or {}
        local body = assemble(world, spec)
        if not spec.points or #spec.points < 6 then
                return nil, body
        end
        local ok, shape = pcall(love.physics.newPolygonShape, spec.points)
        if not ok then return nil, body end
        local fixture = love.physics.newFixture(body, shape)
        return rig(body, fixtureDefaults(fixture, spec), shape, "polygon"), body
end

--- Segment (one-way ground) body from two points.
function physicsLib.segment(world, spec)
        spec = spec or {}
        local body = assemble(world, spec)
        local shape = love.physics.newEdgeShape(
                clampNumber(spec.x1, 0), clampNumber(spec.y1, 0),
                clampNumber(spec.x2, spec.x1 or 0), clampNumber(spec.y2, spec.y1 or 0))
        local fixture = love.physics.newFixture(body, shape)
        return rig(body, fixtureDefaults(fixture, spec), shape, "segment"), body
end

-- ---------------------------------------------------------------------------
-- Collision matrix: named categories with masks, stored per fixture.
-- ---------------------------------------------------------------------------

local CATEGORY = {}
local categoryCount = 0

--- Declares a named collision category (id 1..16, assigned in order).
function physicsLib.category(name)
        if CATEGORY[name] then return CATEGORY[name] end
        categoryCount = categoryCount + 1
        assert(categoryCount <= 16, "love.physics supports at most 16 categories")
        CATEGORY[name] = categoryCount
        return categoryCount
end

--- Collision filter: which categories this fixture belongs to and which it
--- collides with. mask = true (all), false (none) or a list of names.
--- spec: category = "player", mask = { "world", "pickups" }, group = 0.
function physicsLib.setFilter(fixture, spec)
        spec = spec or {}
        fixture = type(fixture) == "table" and fixture.fixture or fixture
        -- Box2D wants bit masks: category n (1..16) is bit 2^(n-1).
        local ownIndex = spec.category and physicsLib.category(spec.category) or 1
        local own = math.floor(2 ^ (ownIndex - 1) + 0.5)
        -- Default: collide with every category (all 16 bits set).
        local maskBits = 0xFFFF
        if spec.mask == false then
                maskBits = 0
        elseif type(spec.mask) == "table" then
                maskBits = 0
                for _, name in ipairs(spec.mask) do
                        -- 2^(n-1) per category; precomputed floor keeps LuaJ (web export)
                        -- away from bit libraries that only exist on desktop builds.
                        maskBits = maskBits + math.floor(2 ^ (physicsLib.category(name) - 1) + 0.5)
                end
        end
        fixture:setFilterData(own, maskBits, clampNumber(spec.group, 0))
        return fixture
end

-- ---------------------------------------------------------------------------
-- Joints (the "joint tools" half of the physics roadmap item).
-- ---------------------------------------------------------------------------

--- Weld two bodies rigidly.
function physicsLib.weld(bodyA, bodyB)
        return love.physics.newWeldJoint(asBody(bodyA), asBody(bodyB), 0, 0)
end

--- Revolute (motor / hinge) joint at an anchor point.
function physicsLib.hinge(bodyA, bodyB, x, y)
        return love.physics.newRevoluteJoint(asBody(bodyA), asBody(bodyB), x, y)
end

--- Distance (rope / spring) joint.
function physicsLib.rope(bodyA, bodyB, length)
        local a, b = asBody(bodyA), asBody(bodyB)
        return love.physics.newRopeJoint(a, b,
                a:getX(), a:getY(), b:getX(), b:getY(),
                length or 100)
end

-- ---------------------------------------------------------------------------
-- Simulation and drawing.
-- ---------------------------------------------------------------------------

--- Steps the world. Pass love.update's dt; fixed stepping with a cap keeps
--- huge frame spikes from tunnelling bodies through walls.
function physicsLib.update(world, dt, iterations)
        if not world then return end
        dt = math.min(dt or 0, 1 / 20)
        world:update(dt, iterations or 8)
end

--- Registers a sprite (image or draw callback) with a body, so
--- physics.draw renders it at the simulated position each frame.
--- entry: { image = img, ox = 24, oy = 24, color = { r, g, b, a },
--           shape = "box"|"circle"|"polygon" (debug), tag = "crate" }
function physicsLib.setSprite(body, entry)
        entry = entry or {}
        local plain = asBody(body)
        meta(plain:getWorld()).sprites[plain] = entry
        return body
end

--- Draws every registered sprite at its body's position, then (optionally)
--- wireframes for fixtures without sprites.
function physicsLib.draw(world, options)
        local store = meta(world)
        local previous = { love.graphics.getColor() }
        for body, entry in pairs(store.sprites) do
                local x, y = body:getPosition()
                local angle = body:getAngle()
                if entry.image then
                        local sx = entry.scale or 1
                        love.graphics.draw(entry.image, x, y, angle,
                                sx, entry.scaleY or sx, entry.ox or 0, entry.oy or 0)
                elseif entry.color then
                        love.graphics.setColor(entry.color)
                        love.graphics.push()
                        love.graphics.translate(x, y)
                        love.graphics.rotate(angle)
                        love.graphics.rectangle("fill", -(entry.w or 32) / 2, -(entry.h or 32) / 2,
                                entry.w or 32, entry.h or 32)
                        love.graphics.pop()
                end
        end
        love.graphics.setColor(previous)
        if options and options.wireframes then
                physicsLib.debug(world)
        end
end

--- Wireframe view of every fixture (the "fixture shape editing" aid).
function physicsLib.debug(world, color)
        if not world then return end
        local previous = { love.graphics.getColor() }
        if color then
                love.graphics.setColor(color, color, color, 0.9)
        end
        love.graphics.setLineWidth(1)
        for _, body in ipairs(world:getBodies()) do
                for _, fixture in ipairs(body:getFixtures()) do
                        local shape = fixture:getShape()
                        local shapeType = shape:getType()
                        if shapeType == "polygon" or shapeType == "chain" then
                                love.graphics.polygon("line", body:getWorldPoints(shape:getPoints()))
                        elseif shapeType == "circle" then
                                local x, y = body:getWorldPoints(shape:getPoint())
                                love.graphics.circle("line", x, y, shape:getRadius())
                        elseif shapeType == "edge" then
                                love.graphics.line(body:getWorldPoints(shape:getPoints()))
                        end
                end
        end
        love.graphics.setColor(previous)
end

--- Bodies whose centre lies inside a rectangle (world-space query).
function physicsLib.overlap(world, x, y, w, h)
	local found = {}
	for _, body in ipairs(world:getBodies()) do
		local bx, by = body:getPosition()
		if bx >= x and bx <= x + w and by >= y and by <= y + h then
			found[#found + 1] = body
		end
	end
	return found
end

--- Bodies with the given tag inside a radius of a point.
function physicsLib.nearby(world, x, y, radius)
        local found = {}
        local radiusSq = radius * radius
        for _, body in ipairs(world:getBodies()) do
                local dx, dy = body:getX() - x, body:getY() - y
                if dx * dx + dy * dy <= radiusSq then found[#found + 1] = body end
        end
        return found
end

--- Frees the world and clears its bookkeeping.
function physicsLib.release(world)
        if world and world.destroy then world:destroy() end
        physicsLib.scripts[world] = nil
end

return physicsLib
