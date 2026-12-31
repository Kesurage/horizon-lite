-- Headless playthrough of the Node Academy game (Lua 5.1 + a recording love stub).
-- Run from the repository root.
local saved, drawn = {}, {}
local font = { getWidth = function(self, s) return #tostring(s) * 8 end }
love = {
    graphics = {
        getDimensions = function() return 400, 800 end,
        getWidth = function() return 400 end, getHeight = function() return 800 end,
        setColor = function() end, rectangle = function() end, circle = function() end,
        polygon = function() end, setFont = function() end, getFont = function() return font end,
        newFont = function() return font end, setNewFont = function() end,
        print = function(s) drawn[#drawn + 1] = tostring(s) end,
        printf = function(s) drawn[#drawn + 1] = tostring(s) end,
    },
    filesystem = {
        read = function(name) return saved[name] end,
        write = function(name, text) saved[name] = text; return true end,
    },
    math = { random = math.random },
    sound = { newSoundData = function(n) return { getSampleCount = function() return n end, setSample = function() end } end },
    audio = { newSource = function() return { play = function() end } end },
    timer = { getTime = os.clock },
    window = { setTitle = function() end },
    keyboard = { isDown = function() return false end },
}
local ROOT = "app/src/normal/assets/templates/node-academy/"
package.path = ROOT .. "?.lua;" .. ROOT .. "?/init.lua;" .. package.path

dofile(ROOT .. "main.lua")
local ui = require("game.ui")
local realButton = ui.button
local lastButton
ui.button = function(state, label) lastButton = tonumber(state); return realButton(state, label) end
local failures = 0
local verbose = os.getenv("ACADEMY_VERBOSE") == "1"
local function check(cond, msg)
    if not cond then failures = failures + 1; print("FAIL: " .. msg) end
end
local function draw()
    drawn = {}
    love.draw()
    return table.concat(drawn, " | ")
end
local function step(name)
    local text = draw()
    if verbose and lastButton then text = text .. "  <button state=" .. lastButton .. ">" end
    if verbose then print("[" .. name .. "] " .. text) end
    return text
end
local function tap(x, y) love.mousepressed(x, y, 1, true, 1) end
local function unit(u) tap(200, 190 + (u - 1) * 74 + 10) end
local function option(k) tap(200, 330 + (k - 1) * 66 + 10) end
local function button() tap(200, 740) end
local function has(screen, text) return screen:find(text, 1, true) ~= nil end

local academy = require("game.academy")

-- 1. home
love.load()
local screen = draw()
check(has(screen, "Node Academy"), "home screen shows the title: " .. screen)
check(has(screen, "Meet the nodes"), "home screen lists unit 1: " .. screen)
check(has(screen, "1 Hello"), "home screen lists the examples: " .. screen)

-- 2. open unit 1 and answer wrong on purpose
unit(1)
screen = draw()
check(has(screen, academy.units[1].lessons[1].exercises[1].q), "lesson shows question 1: " .. screen)
local function wrongOption()
    local right = academy.answer()
    for k = 1, academy.optionCount() do if k ~= right then return k end end
end
option(wrongOption())
step("after choosing a wrong option")
button()
screen = step("after CHECK (wrong)")
check(has(screen, "Not quite"), "wrong answer shows the red banner: " .. screen)
button()
screen = step("after CONTINUE (retry)")
check(has(screen, academy.units[1].lessons[1].exercises[1].q) and not has(screen, "Not quite"),
    "after a wrong answer the same exercise comes back: " .. screen)

-- 3. answer every exercise correctly
for i = 1, academy.exerciseCount() do
    option(academy.answer())
    step("chose right option " .. i)
    button()
    screen = step("after CHECK (right) " .. i)
    check(has(screen, "Correct!"), "correct answer shows the green banner: " .. screen)
    check(has(screen, academy.tip()), "feedback shows the tip: " .. screen)
    button()
end
screen = draw()
check(has(screen, "Lesson complete!"), "lesson end screen: " .. screen)
check(has(screen, "Time:"), "lesson end shows the timer: " .. screen)
check(saved["node-academy-progress.txt"] and saved["node-academy-progress.txt"]:find("1:1", 1, true),
    "progress saved with unit 1 lesson 1: " .. tostring(saved["node-academy-progress.txt"]))
button()
screen = draw()
check(has(screen, "Node Academy"), "back home after the lesson: " .. screen)

-- 4. lose every heart
unit(2)
for i = 1, 3 do
    option(wrongOption())
    button()
    button()
end
screen = draw()
check(has(screen, "Out of hearts"), "three wrong answers end the lesson: " .. screen)
button()
screen = draw()
check(has(screen, academy.units[2].lessons[1].exercises[1].q), "TRY AGAIN restarts the lesson: " .. screen)

-- 5. running an example replaces the game callbacks (Back in the app returns here)
love.load()
step("home before the example tap")
tap(30, 190 + 6 * 74 + 8 + 26 + 10) -- first example tile
screen = draw()
check(has(screen, "Hello, nodes!"), "example 1 took over the screen: " .. screen)

print(failures == 0 and "ACADEMY PLAYTHROUGH PASSED" or (failures .. " FAILURES"))
os.exit(failures == 0 and 0 or 1)
