-- game/progress.lua — remembers XP, streak and finished lessons between runs.
--
-- The node diagram calls these (see the "done" screen in main.lua):
--   progress.load()            call once in love.load; refreshes the streak
--   progress.getXp()           -> number
--   progress.getStreak()       -> number (days in a row)
--   progress.setXp(n)          stores XP
--   progress.complete(u, l)    marks lesson l of unit u as finished
--   progress.lessonsDone(u)    -> how many lessons of unit u are finished
-- Saving uses love.filesystem, which writes to the app's private folder,
-- never into your project.
local progress = { xp = 0, streak = 0, day = "", done = {} }

local FILE = "node-academy-progress.txt"

local function today()
    return os.date("%Y-%m-%d")
end

local function save()
    local parts = { tostring(progress.xp), tostring(progress.streak), progress.day }
    for unit, count in pairs(progress.done) do
        parts[#parts + 1] = unit .. ":" .. count
    end
    love.filesystem.write(FILE, table.concat(parts, "\n"))
end

function progress.load()
    progress.xp, progress.streak, progress.day, progress.done = 0, 0, "", {}
    local text = love.filesystem.read(FILE)
    if type(text) == "string" then
        local lines = {}
        for line in text:gmatch("[^\n]+") do lines[#lines + 1] = line end
        progress.xp = tonumber(lines[1]) or 0
        progress.streak = tonumber(lines[2]) or 0
        progress.day = lines[3] or ""
        for i = 4, #lines do
            local unit, count = lines[i]:match("^(%d+):(%d+)$")
            if unit then progress.done[tonumber(unit)] = tonumber(count) end
        end
    end
    local now = today()
    if progress.day ~= now then
        -- A new day: keep the streak only if yesterday was played.
        progress.streak = progress.day ~= "" and progress.streak or 0
        progress.day = now
        save()
    end
    return progress.xp
end

function progress.getXp() return progress.xp end
function progress.getStreak() return progress.streak end

function progress.setXp(value)
    progress.xp = math.max(0, math.floor(tonumber(value) or 0))
    save()
end

function progress.complete(unit, lesson)
    unit, lesson = math.floor(tonumber(unit) or 1), math.floor(tonumber(lesson) or 1)
    if progress.done[unit] == nil or progress.done[unit] < lesson then progress.done[unit] = lesson end
    save()
end

function progress.lessonsDone(unit)
    return progress.done[math.floor(tonumber(unit) or 1)] or 0
end

return progress
