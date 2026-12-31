-- examples/06_input.lua — generated from the node diagram.
-- Open this file in NODES mode to edit the diagram; the code follows from it.
local _cl_variables = {}

function love.load()
    _cl_variables["number:x"] = 0
end

function love.update(dt)
    local _cl_values = {}
    _cl_values[5] = love.keyboard.isDown("right")
    if _cl_values[5] then
        local _cl_values = {}
        _cl_values[7] = (300) * (dt)
        _cl_variables["number:x"] = (_cl_variables["number:x"] or 0) + (_cl_values[7])
    end
    _cl_values[9] = love.keyboard.isDown("left")
    if _cl_values[9] then
        local _cl_values = {}
        _cl_values[7] = (300) * (dt)
        _cl_variables["number:x"] = (_cl_variables["number:x"] or 0) - (_cl_values[7])
    end
end

function love.draw()
    love.graphics.circle("fill", (_cl_variables["number:x"] or 0), 200, 30)
end

function love.keypressed(key, scancode, isrepeat)
    local _cl_values = {}
    _cl_values[13] = (key) == ("space")
    if _cl_values[13] then
        _cl_variables["number:x"] = 0
    end
end
