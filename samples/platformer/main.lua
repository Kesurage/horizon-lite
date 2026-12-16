-- Platformer skeleton — horizons-lite sample project
-- Arrow keys / WASD to move, space/up to jump.
function love.load()
  W, H = love.graphics.getWidth(), love.graphics.getHeight()
  player = {x = 100, y = 0, w = 30, h = 40, vx = 0, vy = 0, onGround = false}
  gravity = 1800
  speed, jumpV = 380, -620
  platforms = {
    {x = 0, y = H - 40, w = W, h = 40},
    {x = 200, y = H - 150, w = 120, h = 20},
    {x = 420, y = H - 260, w = 120, h = 20},
    {x = 620, y = H - 360, w = 140, h = 20},
  }
end

function love.update(dt)
  player.vx = 0
  if love.keyboard.isDown("left") or love.keyboard.isDown("a") then player.vx = -speed end
  if love.keyboard.isDown("right") or love.keyboard.isDown("d") then player.vx = speed end
  player.vy = player.vy + gravity * dt
  player.x = player.x + player.vx * dt
  player.y = player.y + player.vy * dt
  player.onGround = false
  for _, p in ipairs(platforms) do
    if player.x + player.w > p.x and player.x < p.x + p.w
      and player.y + player.h > p.y and player.y < p.y + p.h then
      if player.vy > 0 then
        player.y = p.y - player.h
        player.vy = 0
        player.onGround = true
      end
    end
  end
  if player.y > H + 100 then love.load() end
end

function love.keypressed(key)
  if key == "space" or key == "up" or key == "w" then
    if player.onGround then player.vy = jumpV end
  end
end

function love.draw()
  love.graphics.setColor(120, 200, 90)
  for _, p in ipairs(platforms) do
    love.graphics.rectangle("fill", p.x, p.y, p.w, p.h)
  end
  love.graphics.setColor(80, 160, 255)
  love.graphics.rectangle("fill", player.x, player.y, player.w, player.h)
  love.graphics.setColor(255, 255, 255)
  love.graphics.print("arrows/WASD move, space jumps", 10, 10)
end
