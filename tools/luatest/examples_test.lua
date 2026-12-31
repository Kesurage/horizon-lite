-- Loads every Node Academy example diagram with a recording love stub and
-- runs a few frames / input events to catch runtime errors in generated code.
-- Run from the repository root.
local failures = 0
local function stub()
    local font = { getWidth = function() return 10 end, getHeight = function() return 12 end }
    local drawn = {}
    local frame = {}
    love = {
        graphics = {
            getDimensions = function() return 400, 800 end, getWidth = function() return 400 end,
            getHeight = function() return 800 end, getFont = function() return font end,
            setColor = function() end, rectangle = function() drawn[#drawn + 1] = "rect" end,
            circle = function() drawn[#drawn + 1] = "circle" end,
            polygon = function() drawn[#drawn + 1] = "polygon" end, line = function() drawn[#drawn + 1] = "line" end,
            setFont = function() end,
            setNewFont = function() end, newFont = function() return font end,
            setLineWidth = function() end, setBackgroundColor = function() end, clear = function() end,
            print = function(s) drawn[#drawn + 1] = tostring(s) end,
            printf = function(s) drawn[#drawn + 1] = tostring(s) end,
        },
        filesystem = { read = function() return nil end, write = function() return true end },
        math = { random = function(a, b) if not b then return math.random(a) end return math.random(a, b) end },
        sound = { newSoundData = function(n) return { getSampleCount = function() return n end, setSample = function() end } end },
        audio = { newSource = function() return { play = function() end } end },
        timer = { getTime = os.clock },
        window = { setTitle = function(s) frame.title = s end },
        keyboard = { isDown = function() return true end, setKeyRepeat = function() end },
        mouse = { getPosition = function() return 120, 200 end, isDown = function() return false end },
        system = { vibrate = function() end },
    }
    return drawn, frame
end
local ROOT = "app/src/normal/assets/templates/node-academy/"
package.path = ROOT .. "?.lua;" .. package.path
local names = { "01_hello", "02_events", "03_variables", "04_decisions", "05_loops", "06_input", "07_lists", "08_random", "09_mini_game" }
for _, name in ipairs(names) do
    local drawn, frame = stub()
    local ok, err = true, nil
    local function run(f, ...)
        if not ok then return end
        if f == nil then return end -- optional callback: the diagram has no such event
        local r = { pcall(f, ...) }
        ok, err = r[1], r[2]
    end
    run(dofile, ROOT .. "examples/" .. name .. ".lua")
    if love.draw == nil and love.load == nil then ok, err = false, "no callbacks generated" end
    run(love.load)
    for i = 1, 3 do
        run(love.update, 0.016)
        run(love.draw)
    end
    run(love.keypressed, "space")
    run(love.keypressed, "return")
    run(love.mousepressed, 120, 200, 1, true, 1)
    run(love.mousereleased, 120, 200, 1, false, 1)
    run(love.textinput, "a")
    run(love.update, 0.016)
    run(love.draw)
    if not ok then
        failures = failures + 1
        print("FAIL " .. name .. ": " .. tostring(err))
    elseif #drawn == 0 then
        failures = failures + 1
        print("FAIL " .. name .. ": draws nothing")
    else
        print("ok   " .. name .. " (" .. #drawn .. " draw calls" .. (frame.title and ", title set" or "") .. ")")
    end
end
print(failures == 0 and "ALL EXAMPLES PASSED" or (failures .. " EXAMPLE FAILURES"))
os.exit(failures == 0 and 0 or 1)
