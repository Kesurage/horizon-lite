-- game/ui.lua — drawing and hit-testing helpers for Node Academy.
--
-- The node diagram in main.lua calls these functions. They do the few things
-- nodes cannot express yet: rounded boxes, word-wrapped text, hit testing and
-- beeps. Every position is derived from the screen size, so the layout works
-- on any phone and in a desktop window.
--
-- Called by the diagram (keep the signatures when you change the diagram):
--   ui.background()                  draw the background + top bar (first each frame)
--   ui.title(text)                   big title under the top bar
--   ui.label(text, x, y)             small text at a position
--   ui.wrapped(text, y, size)        word-wrapped text across the screen width
--   ui.hearts(n)                     n hearts in the top-right corner
--   ui.progress(fraction)            progress bar, fraction 0..1
--   ui.optionBox(k, selected, text)  answer box k, highlighted when selected == k
--   ui.button(state)                 the big bottom button (CHECK / CONTINUE / TRY AGAIN)
--   ui.banner(correct)               green or red feedback banner
--   ui.path(unit, lesson)            the home path (units + examples)
--   ui.confetti()                    sparkling specks
--   ui.beep(kind)                    kind 1 correct, 0 wrong, 2 tap
--   ui.tapped(x, y)                  lesson screen hit: 1..4 answer, 10 button, 0 nothing
--   ui.homeHit(x, y)                 home screen hit: 1..6 unit, 21..29 example, 0 nothing
local ui = {}

local COLORS = {
    background = { 0.99, 0.98, 0.96 }, top = { 0.97, 0.95, 0.92 },
    text = { 0.20, 0.22, 0.25 }, muted = { 0.55, 0.58, 0.63 },
    green = { 0.18, 0.69, 0.42 }, greenDark = { 0.12, 0.54, 0.32 },
    red = { 0.90, 0.30, 0.30 }, redDark = { 0.74, 0.20, 0.20 },
    blue = { 0.20, 0.45, 0.90 }, gold = { 1.0, 0.76, 0.20 },
    grey = { 0.82, 0.83, 0.85 }, white = { 1, 1, 1 },
    confetti = { { 0.18, 0.69, 0.42 }, { 0.20, 0.45, 0.90 }, { 1.0, 0.76, 0.20 },
        { 0.90, 0.30, 0.30 }, { 0.62, 0.36, 0.90 } },
}

local fonts = {}
local function font(size)
    local key = math.max(8, math.floor(size + 0.5))
    if not fonts[key] then fonts[key] = love.graphics.newFont(key) end
    love.graphics.setFont(fonts[key])
end

local function measure(text)
    return love.graphics.getFont():getWidth(tostring(text))
end

--- Geometry for the current screen; cached so hit testing matches what was drawn.
local L = nil
local function layout()
    local w, h = love.graphics.getDimensions()
    local s = w / 400
    if s < 0.7 then s = 0.7 end
    L = {
        w = w, h = h, s = s,
        left = 24 * s, right = w - 24 * s, top = 72 * s,
        optionH = 54 * s, optionTop = 330 * s, optionGap = 12 * s,
        buttonH = 50 * s, buttonBottom = h - 32 * s,
        unitTop = 190 * s, unitH = 64 * s, unitGap = 10 * s,
        exampleTop = 190 * s + #require("game.academy").units * (64 * s + 10 * s) + 8 * s,
    }
    return L
end
local function geo() return L or layout() end

local function rounded(x, y, w, h, r)
    r = math.max(0, math.min(r, h / 2, w / 2))
    love.graphics.rectangle("fill", x + r, y, w - 2 * r, h)
    love.graphics.rectangle("fill", x, y + r, w, h - 2 * r)
    love.graphics.circle("fill", x + r, y + r, r)
    love.graphics.circle("fill", x + w - r, y + r, r)
    love.graphics.circle("fill", x + r, y + h - r, r)
    love.graphics.circle("fill", x + w - r, y + h - r, r)
end
ui.rounded = rounded

function ui.color(name)
    love.graphics.setColor(COLORS[name] or COLORS.text)
end

function ui.background()
    local g = layout()
    love.graphics.setColor(COLORS.background)
    love.graphics.rectangle("fill", 0, 0, g.w, g.h)
    love.graphics.setColor(COLORS.top)
    love.graphics.rectangle("fill", 0, 0, g.w, g.top)
end

function ui.title(text)
    local g = geo()
    font(24)
    love.graphics.setColor(COLORS.text)
    love.graphics.print(tostring(text or ""), g.left, g.top + 14 * g.s)
end

function ui.label(text, x, y)
    font(16)
    love.graphics.setColor(COLORS.text)
    love.graphics.print(tostring(text or ""), x, y)
end

function ui.wrapped(text, y, size)
    local g = geo()
    font(size or 20)
    love.graphics.setColor(COLORS.text)
    love.graphics.printf(tostring(text or ""), g.left, y, g.right - g.left, "left", 8)
end

function ui.hearts(n)
    local g = geo()
    local size = 15 * g.s
    n = tonumber(n) or 0
    for i = 1, 3 do
        love.graphics.setColor(i <= n and COLORS.red or COLORS.grey)
        local x, y = g.right - (3 - i) * (size * 2.8) - size, 24 * g.s
        love.graphics.circle("fill", x - size * 0.5, y, size * 0.55)
        love.graphics.circle("fill", x + size * 0.5, y, size * 0.55)
        love.graphics.polygon("fill", x - size * 1.02, y + size * 0.25,
            x + size * 1.02, y + size * 0.25, x, y + size * 1.45)
    end
end

function ui.progress(fraction)
    local g = geo()
    fraction = math.max(0, math.min(1, tonumber(fraction) or 0))
    local y = 58 * g.s
    love.graphics.setColor(COLORS.grey)
    rounded(g.left, y, g.right - g.left, 10 * g.s, 5 * g.s)
    love.graphics.setColor(COLORS.green)
    rounded(g.left, y, (g.right - g.left) * fraction, 10 * g.s, 5 * g.s)
end

function ui.optionBox(k, selected, text)
    local g = geo()
    local y = g.optionTop + (k - 1) * (g.optionH + g.optionGap)
    local w = g.right - g.left
    local chosen = tonumber(selected) == k
    love.graphics.setColor(chosen and COLORS.blue or COLORS.grey)
    rounded(g.left - 2, y - 2, w + 4, g.optionH + 4, 12 * g.s)
    love.graphics.setColor(COLORS.white)
    rounded(g.left, y, w, g.optionH, 10 * g.s)
    love.graphics.setColor(COLORS.blue)
    love.graphics.circle("fill", g.left + 28 * g.s, y + g.optionH / 2, 14 * g.s)
    font(16)
    love.graphics.setColor(COLORS.white)
    love.graphics.print(tostring(k), math.floor(g.left + 28 * g.s - measure(k) / 2), y + g.optionH / 2 - 11 * g.s)
    love.graphics.setColor(COLORS.text)
    font(17)
    love.graphics.printf(tostring(text or ""), g.left + 52 * g.s, y + 2 * g.s, w - 66 * g.s, "left", 2)
end

--- The big bottom button. state: 0 disabled (grey), 1 enabled (green).
--- label: "CHECK", "CONTINUE" or "TRY AGAIN".
function ui.button(state, label)
    local g = geo()
    local enabled = (tonumber(state) or 0) > 0
    local text = label or "CONTINUE"
    local y = g.buttonBottom - g.buttonH
    love.graphics.setColor(enabled and COLORS.green or COLORS.grey)
    rounded(g.left, y, g.right - g.left, g.buttonH, 14 * g.s)
    font(18)
    love.graphics.setColor(COLORS.white)
    love.graphics.print(text, math.floor((g.w - measure(text)) / 2), y + 14 * g.s)
end

function ui.banner(correct)
    local g = geo()
    -- accepts the boolean "good" variable from the node diagram (or 1 / 0)
    local good = correct == true or (tonumber(correct) or 0) > 0
    local y = g.buttonBottom - g.buttonH - 140 * g.s
    love.graphics.setColor(good and COLORS.greenDark or COLORS.redDark)
    love.graphics.rectangle("fill", 0, y, g.w, 140 * g.s)
    font(22)
    love.graphics.setColor(COLORS.white)
    love.graphics.print(good and "Correct!" or "Not quite", g.left, y + 24 * g.s)
    font(15)
    love.graphics.print(good and "+10 XP" or "-1 heart", g.left, y + 60 * g.s)
end

function ui.path(unit, lesson)
    local g = layout()
    local academy = require("game.academy")
    local done = require("game.progress")
    for u = 1, #academy.units do
        local y = g.unitTop + (u - 1) * (g.unitH + g.unitGap)
        local finished = done.lessonsDone(u)
        local current = u == tonumber(unit)
        love.graphics.setColor(current and COLORS.blue or finished > 0 and COLORS.green or COLORS.grey)
        rounded(g.left, y, g.unitH, g.unitH, 12 * g.s)
        font(18)
        love.graphics.setColor(COLORS.white)
        love.graphics.print(tostring(u), math.floor(g.left + g.unitH / 2 - measure(u) / 2), y + 21 * g.s)
        love.graphics.setColor(COLORS.text)
        font(18)
        love.graphics.print(academy.units[u].title, g.left + g.unitH + 16 * g.s, y + 9 * g.s)
        love.graphics.setColor(COLORS.muted)
        font(14)
        love.graphics.print(finished .. " / " .. #academy.units[u].lessons .. " lessons", g.left + g.unitH + 16 * g.s, y + 35 * g.s)
    end
    local ey = g.exampleTop
    font(13)
    love.graphics.setColor(COLORS.muted)
    love.graphics.print("SEE IT IN NODES - tap an example to run it, then press Back", g.left, ey)
    local cell = (g.right - g.left) / 3
    for i, name in ipairs(academy.examples) do
        local col = (i - 1) % 3
        local row = math.floor((i - 1) / 3)
        local x = g.left + col * cell
        local y = ey + 26 * g.s + row * 42 * g.s
        love.graphics.setColor(COLORS.gold)
        rounded(x + 4 * g.s, y, cell - 8 * g.s, 34 * g.s, 10 * g.s)
        font(12)
        love.graphics.setColor(COLORS.text)
        love.graphics.print(i .. " " .. name, x + 12 * g.s, y + 10 * g.s)
    end
end

function ui.confetti()
    local g = geo()
    for i = 1, 40 do
        love.graphics.setColor(COLORS.confetti[(i % #COLORS.confetti) + 1])
        love.graphics.rectangle("fill", love.math.random(0, g.w), love.math.random(0, math.floor(g.h * 0.6)),
            6 * g.s, 6 * g.s)
    end
end

--- Lesson screen hit: 1..4 answer box, 10 the bottom button, 0 nothing.
function ui.tapped(x, y)
    local g = geo()
    x, y = tonumber(x) or -1, tonumber(y) or -1
    if y >= g.buttonBottom - g.buttonH and y <= g.buttonBottom + 8 * g.s
        and x >= g.left and x <= g.right then
        return 10
    end
    if y >= g.optionTop and x >= g.left and x <= g.right then
        local k = math.floor((y - g.optionTop) / (g.optionH + g.optionGap)) + 1
        local within = y - (g.optionTop + (k - 1) * (g.optionH + g.optionGap))
        if k >= 1 and k <= 4 and within <= g.optionH then return k end
    end
    return 0
end

--- Home screen hit: 1..6 unit row, 21..29 example tile, 0 nothing.
function ui.homeHit(x, y)
    local g = geo()
    local academy = require("game.academy")
    x, y = tonumber(x) or -1, tonumber(y) or -1
    for u = 1, #academy.units do
        local top = g.unitTop + (u - 1) * (g.unitH + g.unitGap)
        if y >= top and y <= top + g.unitH and x >= g.left and x <= g.right then return u end
    end
    local ey = g.exampleTop
    if ey and y >= ey + 26 * g.s then
        local cell = (g.right - g.left) / 3
        local col = math.floor((x - g.left) / cell)
        local row = math.floor((y - ey - 26 * g.s) / (42 * g.s))
        local i = row * 3 + col + 1
        local within = (y - ey - 26 * g.s) - row * 42 * g.s
        if col >= 0 and col <= 2 and i >= 1 and i <= #academy.examples and within <= 34 * g.s then
            return 20 + i
        end
    end
    return 0
end

--- Tiny procedural beeps: kind 1 correct, 0 wrong, 2 tap. Never fails the game.
function ui.beep(kind)
    local ok, err = pcall(function()
        local rate = 22050
        local seconds = tonumber(kind) == 2 and 0.06 or 0.2
        local data = love.sound.newSoundData(math.floor(rate * seconds), rate, 16, 1)
        local freq = tonumber(kind) == 1 and 880 or tonumber(kind) == 0 and 196 or 440
        for i = 0, data:getSampleCount() - 1 do
            local t = i / rate
            data:setSample(i, math.sin(t * freq * 6.28318) * 0.5 * (1 - t / seconds))
        end
        love.audio.newSource(data, "static"):play()
    end)
    if not ok and love.timer then love.timer.sleep(0) end
    return ok, err
end

return ui
