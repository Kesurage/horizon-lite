-- main.lua — generated from the node diagram.
-- Open this file in NODES mode to edit the diagram; the code follows from it.
local _cl_variables = {}

function love.load()
    require("game.progress")["load"]()
    _cl_variables["text:screen"] = "home"
    _cl_variables["number:hearts"] = 3
    local _cl_calc = { values = {}, ready = {} }
    _cl_calc[6] = function()
        if not _cl_calc.ready[6] then
            _cl_calc.values[6] = require("game.progress")["getXp"]()
            _cl_calc.ready[6] = true
        end
        return _cl_calc.values[6]
    end
    _cl_variables["number:xp"] = _cl_calc[6]()
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_calc[8] = function()
        if not _cl_calc.ready[8] then
            _cl_calc.values[8] = require("game.progress")["getStreak"]()
            _cl_calc.ready[8] = true
        end
        return _cl_calc.values[8]
    end
    _cl_variables["number:streak"] = _cl_calc[8]()
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_variables["number:selected"] = 0
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_variables["number:tapped"] = 0
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_variables["number:home"] = 0
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_variables["number:unit"] = 1
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_variables["number:lesson"] = 1
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_variables["number:exercise"] = 1
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_variables["number:count"] = 4
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_variables["number:seconds"] = 0
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_variables["boolean:good"] = false
    _cl_calc.values, _cl_calc.ready = {}, {}
    love.graphics.setNewFont(20)
    love.window.setTitle("Node Academy")
end

function love.update(dt)
    local _cl_calc = { values = {}, ready = {} }
    _cl_calc[22] = function()
        if not _cl_calc.ready[22] then
            _cl_calc.values[22] = ((_cl_variables["number:seconds"] or 0)) + (dt)
            _cl_calc.ready[22] = true
        end
        return _cl_calc.values[22]
    end
    _cl_variables["number:seconds"] = _cl_calc[22]()
    _cl_calc.values, _cl_calc.ready = {}, {}
end

function love.draw()
    require("game.ui")["background"]()
    local _cl_calc = { values = {}, ready = {} }
    _cl_calc[27] = function()
        if not _cl_calc.ready[27] then
            _cl_calc.values[27] = ((_cl_variables["text:screen"] or "")) == ("home")
            _cl_calc.ready[27] = true
        end
        return _cl_calc.values[27]
    end
    if _cl_calc[27]() then
        require("game.ui")["path"]((_cl_variables["number:unit"] or 0), (_cl_variables["number:lesson"] or 0))
        require("game.ui")["title"]("Node Academy")
        local _cl_calc = { values = {}, ready = {} }
        _cl_calc[35] = function()
            if not _cl_calc.ready[35] then
                _cl_calc.values[35] = tostring((_cl_variables["number:xp"] or 0))
                _cl_calc.ready[35] = true
            end
            return _cl_calc.values[35]
        end
        _cl_calc[36] = function()
            if not _cl_calc.ready[36] then
                _cl_calc.values[36] = ("XP: ") .. (_cl_calc[35]())
                _cl_calc.ready[36] = true
            end
            return _cl_calc.values[36]
        end
        require("game.ui")["label"](_cl_calc[36](), "24", "112")
        _cl_calc.values, _cl_calc.ready = {}, {}
    end
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_calc[39] = function()
        if not _cl_calc.ready[39] then
            _cl_calc.values[39] = ((_cl_variables["text:screen"] or "")) == ("lesson")
            _cl_calc.ready[39] = true
        end
        return _cl_calc.values[39]
    end
    _cl_calc[41] = function()
        if not _cl_calc.ready[41] then
            _cl_calc.values[41] = ((_cl_variables["text:screen"] or "")) == ("feedback")
            _cl_calc.ready[41] = true
        end
        return _cl_calc.values[41]
    end
    _cl_calc[38] = function()
        if not _cl_calc.ready[38] then
            _cl_calc.values[38] = (_cl_calc[39]()) or (_cl_calc[41]())
            _cl_calc.ready[38] = true
        end
        return _cl_calc.values[38]
    end
    if _cl_calc[38]() then
        local _cl_calc = { values = {}, ready = {} }
        _cl_calc[45] = function()
            if not _cl_calc.ready[45] then
                _cl_calc.values[45] = ((_cl_variables["number:exercise"] or 0)) - (1)
                _cl_calc.ready[45] = true
            end
            return _cl_calc.values[45]
        end
        _cl_calc[44] = function()
            if not _cl_calc.ready[44] then
                _cl_calc.values[44] = (_cl_calc[45]()) / ((_cl_variables["number:count"] or 0))
                _cl_calc.ready[44] = true
            end
            return _cl_calc.values[44]
        end
        require("game.ui")["progress"](_cl_calc[44]())
        _cl_calc.values, _cl_calc.ready = {}, {}
        require("game.ui")["hearts"]((_cl_variables["number:hearts"] or 0))
        _cl_calc.values, _cl_calc.ready = {}, {}
        _cl_calc[51] = function()
            if not _cl_calc.ready[51] then
                _cl_calc.values[51] = require("game.academy")["question"]()
                _cl_calc.ready[51] = true
            end
            return _cl_calc.values[51]
        end
        require("game.ui")["wrapped"](_cl_calc[51](), "110", "20")
        _cl_calc.values, _cl_calc.ready = {}, {}
        _cl_calc[53] = function()
            if not _cl_calc.ready[53] then
                _cl_calc.values[53] = require("game.academy")["optionCount"]()
                _cl_calc.ready[53] = true
            end
            return _cl_calc.values[53]
        end
        for _cl_i = 1, (_cl_calc[53]()) do
            local _cl_calc = { values = {}, ready = {} }
            _cl_calc[57] = function()
                if not _cl_calc.ready[57] then
                    _cl_calc.values[57] = require("game.academy")["option"](_cl_i)
                    _cl_calc.ready[57] = true
                end
                return _cl_calc.values[57]
            end
            require("game.ui")["optionBox"](_cl_i, (_cl_variables["number:selected"] or 0), _cl_calc[57]())
            _cl_calc.values, _cl_calc.ready = {}, {}
        end
        _cl_calc.values, _cl_calc.ready = {}, {}
    end
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_calc[60] = function()
        if not _cl_calc.ready[60] then
            _cl_calc.values[60] = ((_cl_variables["text:screen"] or "")) == ("feedback")
            _cl_calc.ready[60] = true
        end
        return _cl_calc.values[60]
    end
    if _cl_calc[60]() then
        require("game.ui")["banner"]((_cl_variables["boolean:good"] or false))
        local _cl_calc = { values = {}, ready = {} }
        _cl_calc[65] = function()
            if not _cl_calc.ready[65] then
                _cl_calc.values[65] = require("game.academy")["tip"]()
                _cl_calc.ready[65] = true
            end
            return _cl_calc.values[65]
        end
        require("game.ui")["wrapped"](_cl_calc[65](), "430", "16")
        _cl_calc.values, _cl_calc.ready = {}, {}
        require("game.ui")["button"]("1", "CONTINUE")
        _cl_calc.values, _cl_calc.ready = {}, {}
    else
        local _cl_calc = { values = {}, ready = {} }
        _cl_calc[68] = function()
            if not _cl_calc.ready[68] then
                _cl_calc.values[68] = ((_cl_variables["number:selected"] or 0)) > (0)
                _cl_calc.ready[68] = true
            end
            return _cl_calc.values[68]
        end
        if _cl_calc[68]() then
            require("game.ui")["button"]("1", "CHECK")
        else
            require("game.ui")["button"]("0", "CHECK")
        end
        _cl_calc.values, _cl_calc.ready = {}, {}
    end
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_calc[73] = function()
        if not _cl_calc.ready[73] then
            _cl_calc.values[73] = ((_cl_variables["text:screen"] or "")) == ("done")
            _cl_calc.ready[73] = true
        end
        return _cl_calc.values[73]
    end
    if _cl_calc[73]() then
        require("game.ui")["confetti"]()
        require("game.ui")["title"]("Lesson complete!")
        local _cl_calc = { values = {}, ready = {} }
        _cl_calc[80] = function()
            if not _cl_calc.ready[80] then
                _cl_calc.values[80] = tostring((_cl_variables["number:seconds"] or 0))
                _cl_calc.ready[80] = true
            end
            return _cl_calc.values[80]
        end
        _cl_calc[78] = function()
            if not _cl_calc.ready[78] then
                _cl_calc.values[78] = (_cl_calc[80]()) .. (" s")
                _cl_calc.ready[78] = true
            end
            return _cl_calc.values[78]
        end
        _cl_calc[81] = function()
            if not _cl_calc.ready[81] then
                _cl_calc.values[81] = ("Time: ") .. (_cl_calc[78]())
                _cl_calc.ready[81] = true
            end
            return _cl_calc.values[81]
        end
        require("game.ui")["label"](_cl_calc[81](), "24", "112")
        _cl_calc.values, _cl_calc.ready = {}, {}
        _cl_calc[84] = function()
            if not _cl_calc.ready[84] then
                _cl_calc.values[84] = tostring((_cl_variables["number:xp"] or 0))
                _cl_calc.ready[84] = true
            end
            return _cl_calc.values[84]
        end
        _cl_calc[85] = function()
            if not _cl_calc.ready[85] then
                _cl_calc.values[85] = ("XP: ") .. (_cl_calc[84]())
                _cl_calc.ready[85] = true
            end
            return _cl_calc.values[85]
        end
        require("game.ui")["label"](_cl_calc[85](), "24", "146")
        _cl_calc.values, _cl_calc.ready = {}, {}
        require("game.ui")["button"]("1", "CONTINUE")
        _cl_calc.values, _cl_calc.ready = {}, {}
    end
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_calc[88] = function()
        if not _cl_calc.ready[88] then
            _cl_calc.values[88] = ((_cl_variables["text:screen"] or "")) == ("dead")
            _cl_calc.ready[88] = true
        end
        return _cl_calc.values[88]
    end
    if _cl_calc[88]() then
        require("game.ui")["title"]("Out of hearts")
        require("game.ui")["wrapped"]("Read the tips, take a breath, and try the lesson again.", "110", "18")
        require("game.ui")["button"]("1", "TRY AGAIN")
    end
    _cl_calc.values, _cl_calc.ready = {}, {}
end

function love.mousepressed(x, y, button, istouch, presses)
    local _cl_calc = { values = {}, ready = {} }
    _cl_calc[95] = function()
        if not _cl_calc.ready[95] then
            _cl_calc.values[95] = require("game.ui")["tapped"](x, y)
            _cl_calc.ready[95] = true
        end
        return _cl_calc.values[95]
    end
    _cl_variables["number:tapped"] = _cl_calc[95]()
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_calc[99] = function()
        if not _cl_calc.ready[99] then
            _cl_calc.values[99] = require("game.ui")["homeHit"](x, y)
            _cl_calc.ready[99] = true
        end
        return _cl_calc.values[99]
    end
    _cl_variables["number:home"] = _cl_calc[99]()
    _cl_calc.values, _cl_calc.ready = {}, {}
    _cl_calc[103] = function()
        if not _cl_calc.ready[103] then
            _cl_calc.values[103] = ((_cl_variables["text:screen"] or "")) == ("home")
            _cl_calc.ready[103] = true
        end
        return _cl_calc.values[103]
    end
    if _cl_calc[103]() then
        local _cl_calc = { values = {}, ready = {} }
        _cl_calc[108] = function()
            if not _cl_calc.ready[108] then
                _cl_calc.values[108] = ((_cl_variables["number:home"] or 0)) >= (1)
                _cl_calc.ready[108] = true
            end
            return _cl_calc.values[108]
        end
        _cl_calc[109] = function()
            if not _cl_calc.ready[109] then
                _cl_calc.values[109] = ((_cl_variables["number:home"] or 0)) <= (6)
                _cl_calc.ready[109] = true
            end
            return _cl_calc.values[109]
        end
        _cl_calc[107] = function()
            if not _cl_calc.ready[107] then
                _cl_calc.values[107] = (_cl_calc[108]()) and (_cl_calc[109]())
                _cl_calc.ready[107] = true
            end
            return _cl_calc.values[107]
        end
        if _cl_calc[107]() then
            require("game.academy")["openUnit"]((_cl_variables["number:home"] or 0))
            _cl_variables["number:unit"] = (_cl_variables["number:home"] or 0)
            local _cl_calc = { values = {}, ready = {} }
            _cl_calc[117] = function()
                if not _cl_calc.ready[117] then
                    _cl_calc.values[117] = require("game.progress")["lessonsDone"]((_cl_variables["number:home"] or 0))
                    _cl_calc.ready[117] = true
                end
                return _cl_calc.values[117]
            end
            _cl_calc[116] = function()
                if not _cl_calc.ready[116] then
                    _cl_calc.values[116] = (_cl_calc[117]()) + (1)
                    _cl_calc.ready[116] = true
                end
                return _cl_calc.values[116]
            end
            _cl_calc[115] = function()
                if not _cl_calc.ready[115] then
                    _cl_calc.values[115] = math.min(_cl_calc[116](), 3)
                    _cl_calc.ready[115] = true
                end
                return _cl_calc.values[115]
            end
            _cl_variables["number:lesson"] = _cl_calc[115]()
            _cl_calc.values, _cl_calc.ready = {}, {}
            require("game.academy")["openLesson"]((_cl_variables["number:lesson"] or 0))
            _cl_calc.values, _cl_calc.ready = {}, {}
            _cl_variables["number:exercise"] = 1
            _cl_calc.values, _cl_calc.ready = {}, {}
            _cl_variables["number:hearts"] = 3
            _cl_calc.values, _cl_calc.ready = {}, {}
            _cl_variables["number:selected"] = 0
            _cl_calc.values, _cl_calc.ready = {}, {}
            _cl_calc[125] = function()
                if not _cl_calc.ready[125] then
                    _cl_calc.values[125] = require("game.academy")["exerciseCount"]()
                    _cl_calc.ready[125] = true
                end
                return _cl_calc.values[125]
            end
            _cl_variables["number:count"] = _cl_calc[125]()
            _cl_calc.values, _cl_calc.ready = {}, {}
            _cl_variables["text:screen"] = "lesson"
            _cl_calc.values, _cl_calc.ready = {}, {}
            require("game.ui")["beep"]("2")
            _cl_calc.values, _cl_calc.ready = {}, {}
        end
        _cl_calc.values, _cl_calc.ready = {}, {}
        _cl_calc[131] = function()
            if not _cl_calc.ready[131] then
                _cl_calc.values[131] = ((_cl_variables["number:home"] or 0)) >= (21)
                _cl_calc.ready[131] = true
            end
            return _cl_calc.values[131]
        end
        _cl_calc[132] = function()
            if not _cl_calc.ready[132] then
                _cl_calc.values[132] = ((_cl_variables["number:home"] or 0)) <= (29)
                _cl_calc.ready[132] = true
            end
            return _cl_calc.values[132]
        end
        _cl_calc[130] = function()
            if not _cl_calc.ready[130] then
                _cl_calc.values[130] = (_cl_calc[131]()) and (_cl_calc[132]())
                _cl_calc.ready[130] = true
            end
            return _cl_calc.values[130]
        end
        if _cl_calc[130]() then
            require("game.academy")["runExample"]((_cl_variables["number:home"] or 0))
        end
        _cl_calc.values, _cl_calc.ready = {}, {}
    else
        local _cl_calc = { values = {}, ready = {} }
        _cl_calc[136] = function()
            if not _cl_calc.ready[136] then
                _cl_calc.values[136] = ((_cl_variables["text:screen"] or "")) == ("lesson")
                _cl_calc.ready[136] = true
            end
            return _cl_calc.values[136]
        end
        if _cl_calc[136]() then
            local _cl_calc = { values = {}, ready = {} }
            _cl_calc[142] = function()
                if not _cl_calc.ready[142] then
                    _cl_calc.values[142] = ((_cl_variables["number:tapped"] or 0)) >= (1)
                    _cl_calc.ready[142] = true
                end
                return _cl_calc.values[142]
            end
            _cl_calc[143] = function()
                if not _cl_calc.ready[143] then
                    _cl_calc.values[143] = ((_cl_variables["number:tapped"] or 0)) <= ((_cl_variables["number:count"] or 0))
                    _cl_calc.ready[143] = true
                end
                return _cl_calc.values[143]
            end
            _cl_calc[141] = function()
                if not _cl_calc.ready[141] then
                    _cl_calc.values[141] = (_cl_calc[142]()) and (_cl_calc[143]())
                    _cl_calc.ready[141] = true
                end
                return _cl_calc.values[141]
            end
            if _cl_calc[141]() then
                _cl_variables["number:selected"] = (_cl_variables["number:tapped"] or 0)
                require("game.ui")["beep"]("2")
            end
            _cl_calc.values, _cl_calc.ready = {}, {}
            _cl_calc[150] = function()
                if not _cl_calc.ready[150] then
                    _cl_calc.values[150] = ((_cl_variables["number:tapped"] or 0)) == (10)
                    _cl_calc.ready[150] = true
                end
                return _cl_calc.values[150]
            end
            _cl_calc[151] = function()
                if not _cl_calc.ready[151] then
                    _cl_calc.values[151] = ((_cl_variables["number:selected"] or 0)) > (0)
                    _cl_calc.ready[151] = true
                end
                return _cl_calc.values[151]
            end
            _cl_calc[148] = function()
                if not _cl_calc.ready[148] then
                    _cl_calc.values[148] = (_cl_calc[150]()) and (_cl_calc[151]())
                    _cl_calc.ready[148] = true
                end
                return _cl_calc.values[148]
            end
            if _cl_calc[148]() then
                local _cl_calc = { values = {}, ready = {} }
                _cl_calc[156] = function()
                    if not _cl_calc.ready[156] then
                        _cl_calc.values[156] = require("game.academy")["answer"]()
                        _cl_calc.ready[156] = true
                    end
                    return _cl_calc.values[156]
                end
                _cl_calc[154] = function()
                    if not _cl_calc.ready[154] then
                        _cl_calc.values[154] = ((_cl_variables["number:selected"] or 0)) == (_cl_calc[156]())
                        _cl_calc.ready[154] = true
                    end
                    return _cl_calc.values[154]
                end
                _cl_variables["boolean:good"] = _cl_calc[154]()
                _cl_calc.values, _cl_calc.ready = {}, {}
                if (_cl_variables["boolean:good"] or false) then
                    _cl_variables["number:xp"] = (_cl_variables["number:xp"] or 0) + (10)
                    require("game.ui")["beep"]("1")
                else
                    _cl_variables["number:hearts"] = (_cl_variables["number:hearts"] or 0) - (1)
                    require("game.ui")["beep"]("0")
                end
                _cl_calc.values, _cl_calc.ready = {}, {}
                _cl_variables["text:screen"] = "feedback"
                _cl_calc.values, _cl_calc.ready = {}, {}
            end
            _cl_calc.values, _cl_calc.ready = {}, {}
        else
            local _cl_calc = { values = {}, ready = {} }
            _cl_calc[165] = function()
                if not _cl_calc.ready[165] then
                    _cl_calc.values[165] = ((_cl_variables["text:screen"] or "")) == ("feedback")
                    _cl_calc.ready[165] = true
                end
                return _cl_calc.values[165]
            end
            if _cl_calc[165]() then
                local _cl_calc = { values = {}, ready = {} }
                _cl_calc[169] = function()
                    if not _cl_calc.ready[169] then
                        _cl_calc.values[169] = ((_cl_variables["number:tapped"] or 0)) == (10)
                        _cl_calc.ready[169] = true
                    end
                    return _cl_calc.values[169]
                end
                if _cl_calc[169]() then
                    local _cl_calc = { values = {}, ready = {} }
                    _cl_calc[171] = function()
                        if not _cl_calc.ready[171] then
                            _cl_calc.values[171] = ((_cl_variables["number:hearts"] or 0)) <= (0)
                            _cl_calc.ready[171] = true
                        end
                        return _cl_calc.values[171]
                    end
                    if _cl_calc[171]() then
                        _cl_variables["text:screen"] = "dead"
                    else
                        if (_cl_variables["boolean:good"] or false) then
                            _cl_variables["number:exercise"] = (_cl_variables["number:exercise"] or 0) + (1)
                            local _cl_calc = { values = {}, ready = {} }
                            _cl_calc[178] = function()
                                if not _cl_calc.ready[178] then
                                    _cl_calc.values[178] = ((_cl_variables["number:exercise"] or 0)) > ((_cl_variables["number:count"] or 0))
                                    _cl_calc.ready[178] = true
                                end
                                return _cl_calc.values[178]
                            end
                            if _cl_calc[178]() then
                                _cl_variables["text:screen"] = "done"
                                require("game.progress")["complete"]((_cl_variables["number:unit"] or 0), (_cl_variables["number:lesson"] or 0))
                                require("game.progress")["setXp"]((_cl_variables["number:xp"] or 0))
                            else
                                require("game.academy")["openExercise"]((_cl_variables["number:exercise"] or 0))
                                _cl_variables["text:screen"] = "lesson"
                            end
                            _cl_calc.values, _cl_calc.ready = {}, {}
                        else
                            _cl_variables["text:screen"] = "lesson"
                        end
                        _cl_variables["number:selected"] = 0
                    end
                    _cl_calc.values, _cl_calc.ready = {}, {}
                end
                _cl_calc.values, _cl_calc.ready = {}, {}
            else
                local _cl_calc = { values = {}, ready = {} }
                _cl_calc[193] = function()
                    if not _cl_calc.ready[193] then
                        _cl_calc.values[193] = ((_cl_variables["text:screen"] or "")) == ("done")
                        _cl_calc.ready[193] = true
                    end
                    return _cl_calc.values[193]
                end
                if _cl_calc[193]() then
                    local _cl_calc = { values = {}, ready = {} }
                    _cl_calc[197] = function()
                        if not _cl_calc.ready[197] then
                            _cl_calc.values[197] = ((_cl_variables["number:tapped"] or 0)) == (10)
                            _cl_calc.ready[197] = true
                        end
                        return _cl_calc.values[197]
                    end
                    if _cl_calc[197]() then
                        _cl_variables["text:screen"] = "home"
                    end
                    _cl_calc.values, _cl_calc.ready = {}, {}
                else
                    local _cl_calc = { values = {}, ready = {} }
                    _cl_calc[200] = function()
                        if not _cl_calc.ready[200] then
                            _cl_calc.values[200] = ((_cl_variables["text:screen"] or "")) == ("dead")
                            _cl_calc.ready[200] = true
                        end
                        return _cl_calc.values[200]
                    end
                    if _cl_calc[200]() then
                        local _cl_calc = { values = {}, ready = {} }
                        _cl_calc[204] = function()
                            if not _cl_calc.ready[204] then
                                _cl_calc.values[204] = ((_cl_variables["number:tapped"] or 0)) == (10)
                                _cl_calc.ready[204] = true
                            end
                            return _cl_calc.values[204]
                        end
                        if _cl_calc[204]() then
                            _cl_variables["number:hearts"] = 3
                            _cl_variables["number:exercise"] = 1
                            require("game.academy")["openExercise"]("1")
                            _cl_variables["text:screen"] = "lesson"
                            _cl_variables["number:selected"] = 0
                        end
                        _cl_calc.values, _cl_calc.ready = {}, {}
                    end
                    _cl_calc.values, _cl_calc.ready = {}, {}
                end
                _cl_calc.values, _cl_calc.ready = {}, {}
            end
            _cl_calc.values, _cl_calc.ready = {}, {}
        end
        _cl_calc.values, _cl_calc.ready = {}, {}
    end
    _cl_calc.values, _cl_calc.ready = {}, {}
end
