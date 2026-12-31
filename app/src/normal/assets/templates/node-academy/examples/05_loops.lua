-- examples/05_loops.lua — generated from the node diagram.
-- Open this file in NODES mode to edit the diagram; the code follows from it.
function love.draw()
    love.graphics.setColor(0.2, 0.45, 0.9, 1)
    for _cl_i = 1, (8) do
        local _cl_values = {}
        _cl_values[5] = (_cl_i) * (1)
        love.graphics.rectangle("fill", _cl_values[5], 150, 36, 36)
    end
    love.graphics.print(tostring("index * 45 puts every box 45 pixels further right"), 40, 220)
end
