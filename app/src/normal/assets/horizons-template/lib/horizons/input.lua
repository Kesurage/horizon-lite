-- lib/horizons/input.lua — action-based input over LÖVE events.
-- Keyboard polls the bindings; pointer/touch handlers are plain callbacks
-- you can hook from main.lua (both phone and desktop work).

local input = {
	bindings = {},
	pressed_this_frame = {},
	released_this_frame = {},
	-- optional hooks: input.on_pointer_down(x, y, istouch), on_pointer_up,
	-- on_pointer_move(x, y, dx, dy, istouch)
	on_pointer_down = nil,
	on_pointer_up = nil,
	on_pointer_move = nil,
}

function input.load(path)
	local chunk = love.filesystem.read(path or "input/input_bindings.lua")
	if not chunk then
		print("[horizons] no input bindings file — using empty bindings")
		input.bindings = {}
		return
	end
	local fn = (loadstring or load)(chunk)
	if not fn then
		print("[horizons] input bindings failed to compile — using empty bindings")
		input.bindings = {}
		return
	end
	input.bindings = fn() or {}
end

function input.is_down(action)
	local b = input.bindings[action]
	if not b or not b.keys then return false end
	for _, key in ipairs(b.keys) do
		if love.keyboard.isDown(key) then return true end
	end
	return false
end

function input.pressed(action)
	return input.pressed_this_frame[action] == true
end

function input.released(action)
	return input.released_this_frame[action] == true
end

-- Called from love.keypressed/released: record which actions this key belongs to.
function input._key(key, is_down)
	for action, b in pairs(input.bindings) do
		if b.keys then
			for _, k in ipairs(b.keys) do
				if k == key then
					input._flag(action, is_down)
				end
			end
		end
	end
end

function input._flag(action, is_down)
	if is_down then
		input.pressed_this_frame[action] = true
	else
		input.released_this_frame[action] = true
	end
end

-- end of frame bookkeeping
function input._end_frame()
	input.pressed_this_frame = {}
	input.released_this_frame = {}
end

-- Pointer/touch events (screen coordinates; camera conversion is the
-- receiver's job via camera:to_world).
function input.pointer_down(x, y, istouch)
	if input.on_pointer_down then input.on_pointer_down(x, y, istouch) end
end

function input.pointer_up(x, y, istouch)
	if input.on_pointer_up then input.on_pointer_up(x, y, istouch) end
end

function input.pointer_move(x, y, dx, dy, istouch)
	if input.on_pointer_move then input.on_pointer_move(x, y, dx, dy, istouch) end
end

return input
