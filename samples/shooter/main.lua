-- Space shooter — horizons-lite sample project
-- Arrow/A-D to move, click or hold mouse to fire, R restarts.
function love.load()
  W, H = love.graphics.getWidth(), love.graphics.getHeight()
  ship = {x = W/2, y = H - 60, s = 300}
  bullets, enemies = {}, {}
  cooldown, spawnT, score, over = 0, 0, 0, false
end

function love.update(dt)
  if over then return end
  if love.keyboard.isDown("left") or love.keyboard.isDown("a") then ship.x = ship.x - ship.s*dt end
  if love.keyboard.isDown("right") or love.keyboard.isDown("d") then ship.x = ship.x + ship.s*dt end
  if love.mouse.isDown(1) and cooldown <= 0 then
    table.insert(bullets, {x = ship.x, y = ship.y - 20})
    cooldown = 0.25
  end
  cooldown = cooldown - dt
  spawnT = spawnT - dt
  if spawnT <= 0 then
    table.insert(enemies, {x = love.math.random(30, W-30), y = -20})
    spawnT = 0.8
  end
  for i=#bullets, 1, -1 do
    local b = bullets[i]
    b.y = b.y - 400*dt
    if b.y < -10 then table.remove(bullets, i) end
  end
  for i=#enemies, 1, -1 do
    local e = enemies[i]
    e.y = e.y + 120*dt
    if e.y > H + 20 then table.remove(enemies, i) end
    if math.abs(e.x - ship.x) < 30 and math.abs(e.y - ship.y) < 30 then over = true end
    for j=#bullets, 1, -1 do
      local b = bullets[j]
      if math.abs(e.x - b.x) < 20 and math.abs(e.y - b.y) < 20 then
        table.remove(bullets, j)
        table.remove(enemies, i)
        score = score + 10
        break
      end
    end
  end
end

function love.draw()
  love.graphics.setColor(255, 255, 255)
  love.graphics.print("score: " .. score, 10, 10)
  love.graphics.setColor(80, 200, 255)
  love.graphics.polygon("fill", ship.x, ship.y-20, ship.x-22, ship.y+20, ship.x+22, ship.y+20)
  love.graphics.setColor(255, 255, 100)
  for _, b in ipairs(bullets) do
    love.graphics.rectangle("fill", b.x-2, b.y-8, 4, 12)
  end
  love.graphics.setColor(255, 90, 90)
  for _, e in ipairs(enemies) do
    love.graphics.circle("fill", e.x, e.y, 14)
  end
  if over then
    love.graphics.setColor(255, 255, 255)
    love.graphics.print("GAME OVER — press R to restart", 260, H/2)
  end
end

function love.keypressed(key)
  if key == "r" then love.load() end
  if key == "escape" then love.event.quit() end
end
