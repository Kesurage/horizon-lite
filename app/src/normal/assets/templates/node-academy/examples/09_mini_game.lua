-- examples/09_mini_game.lua — generated from the node diagram.
-- Open this file in NODES mode to edit the diagram; the code follows from it.
local _cl_variables = {}

function love.load()
    local _cl_calc = { values = {}, ready = {} }
    _cl_calc[3] = function()
        if not _cl_calc.ready[3] then
            _cl_calc.values[3] = love.math.random(1, 3)
            _cl_calc.ready[3] = true
        end
        return _cl_calc.values[3]
    end
    _cl_variables["number:secret"] = _cl_calc[3]()
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_variables["number:guess"] = 0
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_variables["number:tries"] = 0
    _cl_calc.values, _cl_calc.ready = {}, {}
end

function love.draw()
    local _cl_calc = { values = {}, ready = {} }
    _cl_calc[28] = function()
        if not _cl_calc.ready[28] then
            _cl_calc.values[28] = ((_cl_variables["number:guess"] or 0)) == ((_cl_variables["number:secret"] or 0))
            _cl_calc.ready[28] = true
        end
        return _cl_calc.values[28]
    end
    if _cl_calc[28]() then
        local _cl_calc = { values = {}, ready = {} }
        _cl_calc[33] = function()
            if not _cl_calc.ready[33] then
                _cl_calc.values[33] = tostring((_cl_variables["number:tries"] or 0))
                _cl_calc.ready[33] = true
            end
            return _cl_calc.values[33]
        end
        _cl_calc[32] = function()
            if not _cl_calc.ready[32] then
                _cl_calc.values[32] = ("Right! Tries: ") .. (_cl_calc[33]())
                _cl_calc.ready[32] = true
            end
            return _cl_calc.values[32]
        end
        love.graphics.print(tostring(_cl_calc[32]()), 40, 100)
    else
        love.graphics.print(tostring("I picked 1, 2 or 3. Tap a box to guess."), 40, 100)
        love.graphics.rectangle("fill", 40, 200, 300, 50)
        love.graphics.rectangle("fill", 40, 300, 300, 50)
        love.graphics.rectangle("fill", 40, 400, 300, 50)
    end
    _cl_calc.values, _cl_calc.ready = {}, {}
end

function love.mousepressed(x, y, button, istouch, presses)
    local _cl_calc = { values = {}, ready = {} }
    _cl_calc[8] = function()
        if not _cl_calc.ready[8] then
            _cl_calc.values[8] = (y) < (250)
            _cl_calc.ready[8] = true
        end
        return _cl_calc.values[8]
    end
    if _cl_calc[8]() then
        _cl_variables["number:guess"] = 1
    end
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_calc[13] = function()
        if not _cl_calc.ready[13] then
            _cl_calc.values[13] = (y) >= (250)
            _cl_calc.ready[13] = true
        end
        return _cl_calc.values[13]
    end
    _cl_calc[15] = function()
        if not _cl_calc.ready[15] then
            _cl_calc.values[15] = (y) < (350)
            _cl_calc.ready[15] = true
        end
        return _cl_calc.values[15]
    end
    _cl_calc[12] = function()
        if not _cl_calc.ready[12] then
            _cl_calc.values[12] = (_cl_calc[13]()) and (_cl_calc[15]())
            _cl_calc.ready[12] = true
        end
        return _cl_calc.values[12]
    end
    if _cl_calc[12]() then
        _cl_variables["number:guess"] = 2
    end
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_calc[19] = function()
        if not _cl_calc.ready[19] then
            _cl_calc.values[19] = (y) >= (350)
            _cl_calc.ready[19] = true
        end
        return _cl_calc.values[19]
    end
    if _cl_calc[19]() then
        _cl_variables["number:guess"] = 3
    end
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_calc[23] = function()
        if not _cl_calc.ready[23] then
            _cl_calc.values[23] = ((_cl_variables["number:guess"] or 0)) > (0)
            _cl_calc.ready[23] = true
        end
        return _cl_calc.values[23]
    end
    if _cl_calc[23]() then
        _cl_variables["number:tries"] = (_cl_variables["number:tries"] or 0) + (1)
    end
    _cl_calc.values, _cl_calc.ready = {}, {}
end
