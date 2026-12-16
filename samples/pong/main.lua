-- Pong — horizons-lite sample project
-- Keyboard: W/S. The right paddle is a simple AI. Copy both files into the
-- studio (or import this .zip/.love) and press Run.
function love.load()
  W, H = love.graphics.getWidth(), love.graphics.getHeight()
  p1y, p2y = H/2 - 40, H/2 - 40
  padw, padh = 12, 80
  bx, by, bvx, bvy = W/2, H/2, 260, 160
  s1, s2 = 0, 0
  font = love.graphics.newFont(28)
end

function love.update(dt)
  if love.keyboard.isDown("w") then p1y = p1y - 320*dt end
  if love.keyboard.isDown("s") then p1y = p1y + 320*dt end
  if by < p2y + 40 then p2y = p2y - 300*dt end
  if by > p2y + 40 then p2y = p2y + 300*dt end
  p1y = math.max(0, math.min(H - padh, p1y))
  p2y = math.max(0, math.min(H - padh, p2y))

  bx, by = bx + bvx*dt, by + bvy*dt
  if by < 0 or by > H then bvy = -bvy end
  if bx < 40 and by > p1y and by < p1y + padh and bvx < 0 then bvx = -bvx end
  if bx > W - 40 and by > p2y and by < p2y + padh and bvx > 0 then bvx = -bvx end
  if bx < -20 then s2 = s2 + 1; bx, by = W/2, H/2; bvx = -bvx end
  if bx > W + 20 then s1 = s1 + 1; bx, by = W/2, H/2; bvx = -bvx end
end

function love.draw()
  love.graphics.setColor(255, 255, 255)
  love.graphics.setFont(font)
  love.graphics.print(s1 .. "  :  " .. s2, W/2 - 40, 20)
  love.graphics.rectangle("fill", 30, p1y, padw, padh)
  love.graphics.rectangle("fill", W - 42, p2y, padw, padh)
  love.graphics.circle("fill", bx, by, 8)
end

function love.keypressed(key)
  if key == "escape" then love.event.quit() end
end
