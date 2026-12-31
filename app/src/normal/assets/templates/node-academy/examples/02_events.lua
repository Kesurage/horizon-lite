-- examples/02_events.lua — generated from the node diagram.
-- Open this file in NODES mode to edit the diagram; the code follows from it.
local _cl_variables = {}

function love.load()
    _cl_variables["number:seconds"] = 0
end

function love.update(dt)
    local _cl_values = {}
    _cl_values[5] = ((_cl_variables["number:seconds"] or 0)) + (dt)
    _cl_variables["number:seconds"] = _cl_values[5]
end

function love.draw()
    local _cl_values = {}
    _cl_values[10] = tostring((_cl_variables["number:seconds"] or 0))
    _cl_values[9] = ("Seconds since start: ") .. (_cl_values[10])
    love.graphics.print(tostring(_cl_values[9]), 40, 100)
end
