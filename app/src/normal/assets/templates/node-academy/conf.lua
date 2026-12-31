-- conf.lua — LÖVE reads this once, before main.lua, to set up the window.
-- On Android the game fills the screen; these settings apply on desktop.
-- This file is plain text (it has no node diagram): configuration is a list
-- of settings, not a flow, so there is nothing to connect.
function love.conf(t)
    t.window.title = "Node Academy"
    t.window.width = 420
    t.window.height = 780
    t.window.resizable = true
    t.window.highdpi = true
end
