-- data/config/balance.lua — one place to tune the game's numbers.

return {
	-- player
	player_speed = 170,
	spawn_x = 16,
	spawn_y = 16,

	-- world (lib/horizons/world.lua defaults match these)
	tile_size = 32,
	chunk_size = 16,
	load_radius = 2,
	day_length = 240,   -- seconds per full day

	-- systems
	autosave_every = 20, -- seconds
}
