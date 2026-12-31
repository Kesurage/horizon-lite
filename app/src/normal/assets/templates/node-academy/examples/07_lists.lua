-- examples/07_lists.lua — generated from the node diagram.
-- Open this file in NODES mode to edit the diagram; the code follows from it.
local _cl_lists = {}
local function _cl_list(name)
    return assert(_cl_lists[name], "List not created: " .. name)
end
local function _cl_index(list, index)
    assert(type(index) == "number" and index >= 1 and index <= #list and index % 1 == 0, "Invalid list index")
    return index
end
local function _cl_item(list, index, expected)
    local value = list[_cl_index(list, index)]
    assert(type(value) == expected, "Unexpected list item type: " .. type(value))
    return value
end

function love.load()
    _cl_lists["friends"] = {}
    table.insert(_cl_list("friends"), "Ana")
    table.insert(_cl_list("friends"), "Ben")
    table.insert(_cl_list("friends"), "Cleo")
end

function love.draw()
    for _cl_i = 1, ((#_cl_list("friends"))) do
        local _cl_values = {}
        _cl_values[10] = _cl_item(_cl_list("friends"), _cl_i, "string")
        _cl_values[12] = (_cl_i) * (1)
        love.graphics.print(tostring(_cl_values[10]), _cl_values[12], 40)
    end
end
