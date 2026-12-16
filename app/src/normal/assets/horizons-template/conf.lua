-- conf.lua — window & engine configuration (read before main.lua loads)
-- Defold has game.project; in LÖVE this file plays that role.

function love.conf(t)
	t.window.title = "Horizons"
	t.window.width = 1280
	t.window.height = 720
	t.window.resizable = true
	t.window.vsync = 1

	-- save data (world changes, inventory) lives under this identity
	t.identity = "horizons-save"
	t.console = false -- Horizons routes print() to the app console already
	t.accelerometerjoystick = false
	t.gammacorrect = false

	-- Vendored library roots. The package.path wiring itself lives in
	-- main.lua (love.conf runs before the package library is guaranteed
	-- present on every port). Each entry lets you write simply:
	--   require 'hump'          -> lib/hump/init.lua or .lua files
	--   require 'bump'          -> lib/bump/bump.lua
	--   require 'sti'            -> lib/sti/init.lua
	--   require 'anim8', 'json', 'lurker', 'lighter', 'shadows',
	--   require 'tiny', 'Camera' (STALKER-X), 'raytrace' (lib.horizons)
	-- 3D plugins (g3d, menori) install on demand: workshop → + → INSTALL,
	-- then require 'lib.g3d' / 'lib.menori' as usual.
end
