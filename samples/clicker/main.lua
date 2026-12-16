-- Clicker — horizons-lite sample project (touch/mouse friendly)
coins, rate, clicks, upgCost = 0, 0, 0, 10

function love.load()
  font = love.graphics.newFont(26)
  bigfont = love.graphics.newFont(40)
end

function love.update(dt)
  coins = coins + rate * dt
end

function love.mousepressed(x, y, button, istouch)
  if x > 300 and x < 500 and y > 200 and y < 400 then
    coins = coins + 1
    clicks = clicks + 1
  end
  if x > 300 and x < 500 and y > 480 and y < 540 and coins >= upgCost then
    coins = coins - upgCost
    rate = rate + 1
    upgCost = math.floor(upgCost * 1.5)
  end
end

function love.draw()
  love.graphics.setFont(bigfont)
  love.graphics.print(string.format("%d coins", coins), 300, 90)
  love.graphics.setFont(font)
  love.graphics.setColor(255, 200, 40)
  love.graphics.circle("fill", 400, 300, 95)
  love.graphics.setColor(255, 255, 255)
  love.graphics.print("CLICK ME", 330, 285)
  love.graphics.setColor(60, 120, 255)
  love.graphics.rectangle("fill", 300, 480, 200, 60)
  love.graphics.setColor(255, 255, 255)
  love.graphics.print(string.format("buy +1/s  (%d)", upgCost), 315, 500)
  love.graphics.print(string.format("%.1f coins/sec", rate), 330, 560)
  love.graphics.print("clicks: " .. clicks, 330, 590)
end
