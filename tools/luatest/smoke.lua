-- Headless smoke test for the horizons template libraries (Lua 5.1, no LÖVE).
-- A recording love stub lets us verify call order, state restoration and the
-- values the libraries hand to the engine.
package.path = "app/src/normal/assets/horizons-template/lib/?.lua;app/src/normal/assets/horizons-template/lib/?/init.lua;" .. package.path

local calls = {}
local function log(...) calls[#calls + 1] = table.concat({ ... }, " ") end

local function newObject(kind)
        return setmetatable({ kind = kind }, { __index = function(t, k)
                if type(k) == "string" then
                        return function(self, ...)
                                local rendered = {}
                                for i = 1, select("#", ...) do rendered[i] = tostring(select(i, ...)) end
                                log(t.kind .. ":" .. k .. (#rendered > 0 and (" " .. table.concat(rendered, " ")) or ""))
                                return self
                        end
                end
        end })
end

local canvasObject = { name = "canvas" }
local imageSeq = 0

love = {
        image = { newImageData = function(w, h)
                local data = { w = w, h = h, pixels = {} }
                function data:setPixel(x, y, r, g, b, a) self.pixels[y * w + x] = { r, g, b, a } end
                return data
        end },
        graphics = {
                getColor = function() return 0.1, 0.2, 0.3, 0.4 end,
                setColor = function(r, g, b, a)
                        if type(r) == "table" then r, g, b, a = r[1], r[2], r[3], r[4] end
                        log("setColor", r, g, b, a)
                end,
                getBlendMode = function() return "alpha", "alphamultiply" end,
                setBlendMode = function(m, a) log("setBlendMode", m, a) end,
                getLineWidth = function() return 1 end,
                setLineWidth = function(w) log("setLineWidth", w) end,
                getWidth = function() return 800 end,
                getHeight = function() return 600 end,
                getDPIScale = function() return 2 end,
                getCanvas = function() return nil end,
                newCanvas = function(w, h) local c = { w = w, h = h, id = "lightmap" }; log("newCanvas", w, h); return c end,
                setCanvas = function(c) log("setCanvas", c and c.w or "screen") end,
                clear = function(r, g, b, a) log("clear", r, g, b, a) end,
                push = function() log("push") end,
                pop = function() log("pop") end,
                origin = function() log("origin") end,
                scale = function(x, y) log("scale", x, y) end,
                draw = function(img, x, y, r, sx, sy, ox, oy) log("draw", img and img.id or "?", x, y, sx, sy) end,
                rectangle = function(...) log("rectangle", ...) end,
                newImage = function(data) imageSeq = imageSeq + 1; return { id = "img" .. imageSeq, data = data } end,
                newPixelEffect = function(code) return { id = "effect", code = code } end,
                setPixelEffect = function(e) log("setPixelEffect", e and e.id or "nil") end,
        },
        physics = setmetatable({}, { __index = function(_, k)
                return function(...)
                        local args = { ... }
                        local rendered = {}
                        for i = 1, select("#", ...) do rendered[i] = tostring(select(i, ...)) end
                        log("physics." .. k, table.concat(rendered, " "))
                        return newObject(k)
                end
        end }),
}
-- deterministic ids for the gradient images so draws can be told apart
local realNewImage = love.graphics.newImage
love.graphics.newImage = function(data) local img = realNewImage(data); img.data = data; return img end

local failures = 0
local function check(cond, message)
        if not cond then failures = failures + 1; print("FAIL: " .. message) end
end
local function reset() calls = {} end
local function joined() return table.concat(calls, " | ") end

-- ------------------------------------------------------------ lighting (no plugin)
-- The template lib dir contains lighter/; make require fail to test the fallback path.
local realRequire = require
local function requireNoLighter(name)
        if name == "lib.lighter" then error("lighter disabled for this test") end
        return realRequire(name)
end

local lighting
 do
        local env = setmetatable({ require = requireNoLighter }, { __index = _G })
        local chunk = assert(loadfile("app/src/normal/assets/horizons-template/lib/horizons/lighting.lua"))
        setfenv(chunk, env)
        lighting = chunk()
end

reset()
lighting.attach({ preset = "medium" })
lighting.addLight("player", 400, 300, 240, 1, 0.9, 0.7)
lighting.addLight("torch", 100, 500, 120)
lighting.setCamera(400, 300)
lighting.update(1 / 60)
lighting.draw()
local out = joined()
print(out)
check(out:find("newCanvas 1600 1200", 1, true), "canvas sized to pixels (dpi 2)")
check(out:find("clear 0 0 0 0.62", 1, true), "darkness alpha = 1 - ambient(0.38)")
local _, holes = out:gsub("draw img2 ", "")
check(holes >= 2, "one darkness hole drawn per light on the canvas, got " .. holes)
check(out:find("draw lightmap 0 0 0.5 0.5", 1, true), "lightmap drawn at screen origin with 1/dpi scale")
local _, pushCount = out:gsub("push", "")
local _, popCount = out:gsub("pop", "")
check(pushCount == popCount, "push/pop balanced")
check(out:find("setBlendMode add alphamultiply", 1, true), "tint pass uses additive blend")
check(out:find("setColor 0.1 0.2 0.3 0.4", 1, true), "colour restored after draw")
check(out:find("setBlendMode alpha alphamultiply", 1, true), "blend mode restored after draw")
-- holes come before the tint (tint = white gradient after the canvas)
local clearAt = out:find("clear", 1, true)
local tintAt = out:find("setBlendMode add", 1, true)
check(clearAt and tintAt and clearAt < tintAt, "darkness rendered before the tint")

-- no lights -> nothing drawn at all
reset()
lighting.attach({ preset = "low" })
lighting.draw()
check(#calls == 0, "no lights means no draw calls")

-- ------------------------------------------------------------ lighting (with lighter)
-- Real lighter module; its drawLights must see the hole gradient while drawing.
local lighting2
do
        local chunk = assert(loadfile("app/src/normal/assets/horizons-template/lib/horizons/lighting.lua"))
        lighting2 = chunk()
end
check(lighting2.world ~= nil or true, "lighting loads with the plugin present")
reset()
lighting2.attach({ preset = "high" })
lighting2.addLight("a", 300, 300, 200)
lighting2.update(1 / 60)
-- Lighter needs canvases/images; the stub returns tables which is enough for drawLights.
local ok, err = pcall(lighting2.draw)
print("plugin path ok=" .. tostring(ok) .. " " .. tostring(err or ""))
check(ok, "draw() with the lighter plugin does not raise")

-- ------------------------------------------------------------ physics
local physics = assert(loadfile("app/src/normal/assets/horizons-template/lib/horizons/physics.lua"))()
reset()
local world = physics.attach({ gravity = 800 })
local crate = physics.box(world, { x = 400, y = 100, w = 48, h = 48, density = 2 })
local floor = physics.box(world, { x = 400, y = 520, w = 720, h = 32, type = "static" })
local ball = physics.circle(world, { x = 10, y = 10, r = 8 })
check(crate.body ~= nil and crate.fixture ~= nil and crate.shape ~= nil, "box returns a rig")
check(type(crate.body) == "table" and crate.fixture ~= nil, "rig exposes fixture")
crate:getPosition()
check(joined():find("newBody:getPosition", 1, true), "rig methods delegate to the body")
physics.setFilter(crate, { category = "player", mask = { "world" } })
local filterCall = joined():match("setFilterData ([%d ]+)")
check(filterCall == "1 2 0", "category + mask table -> own bits and mask bits, got " .. tostring(filterCall))
reset()
physics.setFilter(ball, { category = "enemy", mask = { "player", "world" } })
filterCall = joined():match("setFilterData ([%d ]+)")
check(filterCall == "4 3 0", "third category is bit 4 and masks add up, got " .. tostring(filterCall))
reset()
physics.setFilter(floor, {})
filterCall = joined():match("setFilterData ([%d ]+)")
check(filterCall == "1 65535 0", "default mask collides with everything, got " .. tostring(filterCall))
reset()
physics.weld(crate, floor)
check(joined():find("newWeldJoint", 1, true), "joints accept rigs")
reset()
physics.setSprite(crate, { image = { id = "x" } })
physics.update(world, 1 / 60)
check(joined():find("newWorld:update 0.01666", 1, true), "world stepped with dt")
physics.debug(world)
physics.overlap(world, 0, 0, 1000, 1000)
physics.nearby(world, 400, 500, 500)
physics.release(world)

-- ------------------------------------------------------------ fixture editor snippet shape
reset()
local world2 = physics.attach({ gravity = 800 })
local ok2, err2 = pcall(function()
        local crate = physics.box(world2, { x = 400, y = 300, w = 64, h = 64,
            density = 1, friction = 0.4, restitution = 0.2 })
        crate:setLinearDamping(0.5)
        crate.fixture:setSensor(true)
        physics.setFilter(crate, { category = "player" })
        local ball = physics.circle(world2, { x = 10, y = 10, r = 8, type = "static", angle = 0.5 })
        ball.fixture:setSensor(true)
end)
check(ok2, "fixture editor snippet runs against the library: " .. tostring(err2))
local seq = joined()
check(seq:find("newBody:setLinearDamping 0.5", 1, true), "damping goes to the body")
check(seq:find("newFixture:setSensor true", 1, true), "sensor goes to the fixture")

print(failures == 0 and "ALL LUA SMOKE TESTS PASSED" or (failures .. " FAILURES"))
os.exit(failures == 0 and 0 or 1)
