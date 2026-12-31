# My game

A new game with the recommended structure. `main.lua` already contains a small
node diagram (a load event and a draw event) — open it in NODES mode and add
nodes, or delete them and start from an empty canvas.

```
MyGame/
├─ main.lua       ← your game. Has a diagram: edit in NODES mode.
├─ conf.lua       ← window settings (plain text).
├─ game.project   ← marks the folder as a game; export settings.
├─ game/          ← hand-written Lua modules (data, helpers).
├─ assets/        ← images, sounds, fonts.
└─ lib/           ← third-party libraries.
```

Tap the folder menu ▸ **Add node diagram** to add another visual script, and
call anything in `game/` from a diagram with a **Call** node.
