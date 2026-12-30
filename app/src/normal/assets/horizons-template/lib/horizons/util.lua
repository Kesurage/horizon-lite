-- lib/horizons/util.lua — small helpers used across the framework.
-- Written for Lua 5.1 (LuaJIT) compatibility: no //, no goto, no bitops.

local util = {}

-- ---------------------------------------------------------------- tables
function util.shallow_copy(t)
        local out = {}
        for k, v in pairs(t) do out[k] = v end
        return out
end

function util.deep_copy(t)
        if type(t) ~= "table" then return t end
        local out = {}
        for k, v in pairs(t) do out[k] = util.deep_copy(v) end
        return out
end

function util.contains(t, value)
        for _, v in ipairs(t) do
                if v == value then return true end
        end
        return false
end

function util.length(t)
        local n = 0
        for _ in pairs(t) do n = n + 1 end
        return n
end

-- ---------------------------------------------------------------- math
function util.clamp(v, lo, hi)
        if v < lo then return lo end
        if v > hi then return hi end
        return v
end

function util.lerp(a, b, t)
        return a + (b - a) * t
end

function util.distance(x1, y1, x2, y2)
        local dx, dy = x2 - x1, y2 - y1
        return math.sqrt(dx * dx + dy * dy)
end

function util.move_toward(current, target, max_delta)
        if math.abs(target - current) <= max_delta then return target end
        return current + (target > current and max_delta or -max_delta)
end

-- ---------------------------------------------------------------- deterministic noise
-- Hash a 2D integer coordinate + seed into [0,1). Multiplicative mixing
-- with multipliers kept below 2^21 so Lua double math stays exact and the
-- result is identical on every device (LuaJIT 5.1 and Lua 5.3 alike).
local H_MOD = 2097169  -- ~2^21, keeps every product under 2^42

function util.hash01(x, y, seed)
        local h = ((x % 1000003) * 1999333 + (y % 1000003) * 1013999
                + ((seed or 0) % 997) * 524287) % H_MOD
        h = (h * 1999993 + 104729) % H_MOD
        h = (h * 104729 + 1299709) % H_MOD
        return h / H_MOD
end

-- Smooth value noise for biome/terrain variety (value noise, bilinear).
function util.noise01(x, y, seed)
        local x0, y0 = math.floor(x), math.floor(y)
        local fx, fy = x - x0, y - y0
        fx = fx * fx * (3 - 2 * fx) -- smoothstep
        fy = fy * fy * (3 - 2 * fy)
        local a = util.hash01(x0, y0, seed)
        local b = util.hash01(x0 + 1, y0, seed)
        local c = util.hash01(x0, y0 + 1, seed)
        local d = util.hash01(x0 + 1, y0 + 1, seed)
        return util.lerp(util.lerp(a, b, fx), util.lerp(c, d, fx), fy)
end

-- Deterministic pseudo-random for a chunk: returns a function rand() like
-- math.random but stable for a given chunk coordinate.
function util.chunk_rand(cx, cy, seed)
        local counter = 0
        return function()
                counter = counter + 1
                return util.hash01(cx * 7919 + counter, cy * 104729, seed)
        end
end

-- ---------------------------------------------------------------- serialize
-- Minimal, safe table serializer for save files (handles numbers, strings,
-- booleans, nested tables; no functions/userdata).
local function quote(s)
        return "\"" .. s:gsub("\\", "\\\\"):gsub("\"", "\\\""):gsub("\n", "\\n") .. "\""
end

-- NaN and infinity are not valid Lua literals: writing them produced save
-- files that could never be loaded again. Clamp them to 0 instead.
local function safe_number(value)
        if value ~= value then return "0" end
        if value == math.huge or value == -math.huge then return "0" end
        return string.format("%.17g", value)
end

function util.serialize(value, indent, seen)
        indent = indent or ""
        seen = seen or {}
        local t = type(value)
        if t == "number" then return safe_number(value)
        elseif t == "boolean" then return tostring(value)
        elseif t == "string" then return quote(value)
        elseif t == "table" then
                -- Circular references used to recurse until the game froze.
                if seen[value] then return "{}" end
                seen[value] = true
                local parts = {}
                -- Array part first, then every other key. A table holding
                -- both used to lose its named fields silently.
                for i = 1, #value do
                        parts[#parts + 1] = indent .. "\t"
                                .. util.serialize(value[i], indent .. "\t", seen)
                end
                local array_size = #parts
                for k, v in pairs(value) do
                        local in_array = type(k) == "number" and k >= 1
                                and k <= array_size and k % 1 == 0
                        if not in_array then
                                local key = (type(k) == "string" and k:match("^[%a_][%w_]*$"))
                                        and (k .. " = ")
                                        or ("[" .. util.serialize(k, indent .. "\t", seen) .. "] = ")
                                parts[#parts + 1] = indent .. "\t" .. key
                                        .. util.serialize(v, indent .. "\t", seen)
                        end
                end
                seen[value] = nil
                if #parts == 0 then return "{}" end
                return "{\n" .. table.concat(parts, ",\n") .. "\n" .. indent .. "}"
        end
        return "\"unsupported:" .. t .. "\""
end

-- Inverse of util.serialize: loads a serialized table in an empty
-- environment, so a tampered save file cannot reach the game's globals.
function util.deserialize(text)
        local chunk = loadstring and loadstring(text) or load(text, "save")
        if not chunk then return nil, "syntax error in save data" end
        if setfenv then setfenv(chunk, {}) end
        local ok, result = pcall(chunk)
        if ok then return result end
        return nil, tostring(result)
end

-- ---------------------------------------------------------------- time formatting
function util.format_clock(t)  -- t in [0,1) -> "09:30"
        local hours = math.floor(t * 24)
        local minutes = math.floor((t * 24 - hours) * 60)
        return string.format("%02d:%02d", hours, minutes)
end

return util
