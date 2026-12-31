-- examples/04_decisions.lua — generated from the node diagram.
-- Open this file in NODES mode to edit the diagram; the code follows from it.
local _cl_variables = {}

function love.load()
    _cl_variables["number:score"] = 0
end

function love.draw()
    local _cl_values = {}
    _cl_values[7] = ((_cl_variables["number:score"] or 0)) >= (10)
    if _cl_values[7] then
        love.graphics.print(tostring("You win! Tap to keep going."), 40, 100)
    else
        love.graphics.print(tostring("Keep tapping..."), 40, 100)
    end
end

function love.mousepressed(x, y, button, istouch, presses)
    _cl_variables["number:score"] = (_cl_variables["number:score"] or 0) + (1)
end
