-- conf.lua — LÖVE reads this once, before main.lua, to set up the window.
-- On Android the game fills the screen; these settings apply on desktop.
function love.conf(t)
    t.window.title = "My game"
    t.window.width = 420
    t.window.height = 780
    t.window.resizable = true
    t.window.highdpi = true
end
