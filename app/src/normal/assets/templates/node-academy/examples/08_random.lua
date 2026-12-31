-- examples/08_random.lua — generated from the node diagram.
-- Open this file in NODES mode to edit the diagram; the code follows from it.
local _cl_variables = {}

function love.draw()
    local _cl_values = {}
    _cl_values[7] = tostring((_cl_variables["number:dice"] or 0))
    _cl_values[6] = ("You rolled ") .. (_cl_values[7])
    love.graphics.print(tostring(_cl_values[6]), 40, 120)
    _cl_values[10] = ((_cl_variables["number:dice"] or 0)) == (6)
    if _cl_values[10] then
        love.graphics.print(tostring("Six! Tap to roll again"), 40, 200)
    end
end

function love.mousepressed(x, y, button, istouch, presses)
    local _cl_values = {}
    _cl_values[3] = love.math.random(1, 6)
    _cl_variables["number:dice"] = _cl_values[3]
end
