-- lib/horizons/save.lua — world + player persistence via love.filesystem.

local util = require("lib.horizons.util")

local save = {
        SLOT = "save.hz",
}

-- snapshot: { world = ..., player = ..., inventory = ... } plain tables
function save.write(snapshot)
        local ok, encoded = pcall(util.serialize, snapshot)
        if not ok then
                print("[horizons] save failed: " .. tostring(encoded))
                return false
        end
        local success = love.filesystem.write(save.SLOT, "-- horizons save\nreturn " .. encoded)
        if success then
                print("[horizons] saved (" .. #encoded .. " bytes)")
        else
                print("[horizons] save write failed")
        end
        return success
end

function save.read()
        local text = love.filesystem.read(save.SLOT)
        if not text then return nil end
        -- Load in an empty environment (util.deserialize): a tampered save
        -- must not be able to call into the game's globals.
        local data, err = util.deserialize(text)
        if not data then
                print("[horizons] corrupt save: " .. tostring(err))
                return nil
        end
        if type(data) ~= "table" then
                print("[horizons] unreadable save: " .. tostring(data))
                return nil
        end
        return data
end

function save.clear()
        love.filesystem.remove(save.SLOT)
        print("[horizons] save cleared")
end

return save
