-- input/input_bindings.lua — keyboard actions (mobile uses touch events).
-- Add your own actions; each entry lists the keys that trigger them.

return {
	move_up    = { keys = { "w", "up" } },
	move_down  = { keys = { "s", "down" } },
	move_left  = { keys = { "a", "left" } },
	move_right = { keys = { "d", "right" } },
	action     = { keys = { "space", "e", "return" } },
	cancel     = { keys = { "escape", "backspace" } },
}
