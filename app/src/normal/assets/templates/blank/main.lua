-- main.lua — your game starts here.
-- conf.lua sets the window; this file loads, updates and draws the game.
function love.load()
    print("Game loaded - edit main.lua and press RUN")
end

function love.update(dt)
    -- Move things here, using dt (seconds since the last frame).
end

function love.draw()
    love.graphics.rectangle("fill", 160, 300, 80, 60)
    love.graphics.print("My first game", 175, 320)
end
