-- examples/03_variables.lua — generated from the node diagram.
-- Open this file in NODES mode to edit the diagram; the code follows from it.
local _cl_variables = {}

function love.load()
    _cl_variables["number:clicks"] = 0
end

function love.draw()
    local _cl_values = {}
    _cl_values[8] = tostring((_cl_variables["number:clicks"] or 0))
    _cl_values[7] = ("Clicks: ") .. (_cl_values[8])
    love.graphics.print(tostring(_cl_values[7]), 40, 100)
end

function love.mousepressed(x, y, button, istouch, presses)
    _cl_variables["number:clicks"] = (_cl_variables["number:clicks"] or 0) + (1)
end
