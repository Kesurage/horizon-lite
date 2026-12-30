-- lib/horizons/render.lua — tile + ambient rendering helpers.

local render = {}

-- tile id -> { base color, speckle color }
render.TILES = {
        grass      = { { 96, 158, 82 },  { 82, 140, 70 } },
        grass_dark = { { 74, 130, 66 },  { 64, 114, 58 } },
        flowers    = { { 104, 168, 88 }, { 240, 210, 90 } },
        dirt       = { { 130, 100, 66 }, { 112, 86, 56 } },
        sand       = { { 218, 200, 150 },{ 200, 182, 132 } },
        water      = { { 58, 108, 168 }, { 74, 128, 188 } },
}

function render.draw_tile(tile_id, x, y, size, hash01, tx, ty, seed)
        local t = render.TILES[tile_id] or render.TILES.grass
        love.graphics.setColor(t[1][1], t[1][2], t[1][3])
        love.graphics.rectangle("fill", x, y, size, size)
        -- two deterministic speckles give the ground texture without images
        love.graphics.setColor(t[2][1], t[2][2], t[2][3])
        local s1 = hash01(tx * 5 + 1, ty * 3 + 2, seed)
        local s2 = hash01(tx * 11 + 7, ty * 13 + 9, seed)
        local p = math.max(2, size / 16)
        love.graphics.rectangle("fill", x + s1 * (size - p), y + s2 * (size - p), p, p)
        local s3 = hash01(tx * 17 + 3, ty * 7 + 1, seed)
        love.graphics.rectangle("fill", x + s3 * (size - p), y + s1 * (size - p), p, p)
end

-- ---------------------------------------------------------------- chunk canvas cache
-- Each chunk's tiles are painted once into an offscreen canvas and blitted
-- afterwards — one draw call per chunk instead of hundreds of rectangles.
render.chunk_cache = {}
render.CHUNK_CACHE_MAX = 48
-- largest chunk canvas we cache; above this the chunk is drawn directly
render.MAX_CHUNK_CANVAS = 2048

function render.draw_chunk(chunk, world, builder)
        local key = chunk.cx .. "," .. chunk.cy
        local entry = render.chunk_cache[key]
        if not entry then
                -- cap the cache so endless walks don't grow memory forever
                local n = 0
                for _ in pairs(render.chunk_cache) do n = n + 1 end
                if n >= render.CHUNK_CACHE_MAX then
                        -- release the evicted canvases now instead of waiting for the
                        -- GC: every chunk holds a full GPU texture
                        for _, old in pairs(render.chunk_cache) do
                                if old.canvas and old.canvas.release then
                                        pcall(old.canvas.release, old.canvas)
                                end
                        end
                        render.chunk_cache = {}
                end
                local cs_px = world.chunk_size * world.tile_size
                local ox = chunk.cx * world.chunk_size * world.tile_size
                local oy = chunk.cy * world.chunk_size * world.tile_size
                if cs_px > render.MAX_CHUNK_CANVAS then
                        -- bigger than a safe mobile texture: draw straight, no cache
                        for iy = 0, world.chunk_size - 1 do
                                for ix = 0, world.chunk_size - 1 do
                                        local tile = chunk.tiles[iy][ix]
                                        builder(tile, ox + ix * world.tile_size, oy + iy * world.tile_size)
                                end
                        end
                        return
                end
                local cv = love.graphics.newCanvas(cs_px, cs_px)
                love.graphics.setCanvas(cv)
                for iy = 0, world.chunk_size - 1 do
                        for ix = 0, world.chunk_size - 1 do
                                local tile = chunk.tiles[iy][ix]
                                builder(tile, ix * world.tile_size, iy * world.tile_size)
                        end
                end
                love.graphics.setCanvas()
                entry = { canvas = cv }
                render.chunk_cache[key] = entry
        end
        love.graphics.draw(entry.canvas, chunk.cx * world.chunk_size * world.tile_size,
                chunk.cy * world.chunk_size * world.tile_size)
end

-- Night/day ambient overlay: time 0..1 (0 = midnight).
function render.draw_ambient(day_time, w, h)
        -- darkness curve: darkest at 0, brightest around 0.5 (noon)
        local local_noon = math.abs(day_time - 0.5) * 2      -- 1 at noon, 0 at midnight
        local darkness = (1 - local_noon) * 0.62
        local dawn_glow = math.max(0, 1 - math.abs(day_time - 0.25) * 8) * 0.18
        if darkness > 0.01 then
                love.graphics.setColor(14 / 255, 18 / 255, 42 / 255, darkness)
                love.graphics.rectangle("fill", 0, 0, w, h)
        end
        if dawn_glow > 0.01 then
                love.graphics.setColor(1, 150 / 255, 80 / 255, dawn_glow)
                love.graphics.rectangle("fill", 0, 0, w, h)
        end
        love.graphics.setColor(1, 1, 1, 1)
end

-- Simple round shadow under an entity.
function render.draw_shadow(x, y, radius)
        love.graphics.setColor(20 / 255, 30 / 255, 20 / 255, 0.22)
        love.graphics.circle("fill", x, y, radius * 0.8)
        love.graphics.setColor(1, 1, 1, 1)
end

return render
