-- main.lua — generated from the node diagram.
-- Open this file in NODES mode to edit the diagram; the code follows from it.
function love.load()
    print("Game loaded - open this diagram and add nodes")
end

function love.draw()
    love.graphics.rectangle("fill", 160, 300, 80, 60)
    love.graphics.print(tostring("My first game"), 175, 320)
end
