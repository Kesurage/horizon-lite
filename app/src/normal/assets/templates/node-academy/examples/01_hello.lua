-- examples/01_hello.lua — generated from the node diagram.
-- Open this file in NODES mode to edit the diagram; the code follows from it.
function love.load()
    print("Hello from the nodes!")
end

function love.draw()
    love.graphics.print(tostring("Hello, nodes!"), 40, 120)
    love.graphics.rectangle("fill", 40, 180, 120, 60)
end
