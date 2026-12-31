# My game

A new game with the recommended LÖVE structure. `main.lua` is a small
runnable starter: press RUN to see it, then edit the code.

```
MyGame/
├─ main.lua       ← your game: love.load / love.update / love.draw.
├─ conf.lua       ← window settings.
├─ game.project   ← marks the folder as a game; export settings.
├─ game/          ← your own Lua modules (data, helpers).
├─ assets/        ← images, sounds, fonts.
└─ lib/           ← third-party libraries.
```

Put your own modules in `game/` and load them with
`require("game.player")`, and install Workshop libraries into `lib/`.
