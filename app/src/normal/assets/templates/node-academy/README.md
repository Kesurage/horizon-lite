# Node Academy

A complete Duolingo-style learning game — units, lessons, hearts, XP, streak,
feedback and saved progress — whose `main.lua` is **not written by hand**: it is
generated from a node diagram. Play the game, then open the diagram it runs on
and read it. That is the whole course: 0 → 100 % of the node system.

## The file structure

```
NodeAcademy/
├─ main.lua          ← the game. Generated from the diagram; edit it in NODES mode.
├─ conf.lua          ← window settings (plain text, no diagram).
├─ game.project      ← marks the folder as a game; export settings.
├─ game/             ← hand-written Lua helpers and data:
│   ├─ academy.lua      the curriculum (6 units × 3 lessons × 4 exercises)
│   ├─ progress.lua     saves XP, streak and finished lessons
│   └─ ui.lua           drawing + hit-testing for every screen
├─ examples/         ← nine small diagrams, one idea each (open in NODES mode):
│   ├─ 01_hello.lua     an event and a print        06_input.lua    keys and touch
│   ├─ 02_events.lua    load / update / draw        07_lists.lua    tables
│   ├─ 03_variables.lua set and read variables      08_random.lua   random numbers
│   ├─ 04_decisions.lua if / else                   09_mini_game.lua a guessing game
│   └─ 05_loops.lua     repeat and loop index
├─ assets/           ← your images, sounds and fonts
└─ lib/              ← third-party libraries
```

Rules of the structure:

* A `.lua` file **with a diagram** is edited on the node canvas (tap **NODES**
  in the editor). The Lua text you see is generated from it — never edit both.
* A `.lua` file **without a diagram** (conf.lua, everything in `game/`) is
  edited as text. Diagrams call into it with **Call** nodes
  (`game.academy:answer`, `game.progress:complete`, …).
* The diagrams themselves are stored by the app in a hidden `.codelove/`
  folder next to the files; they are excluded when you export.

## How the game is wired (what to look at in `main.lua` ▸ NODES)

1. **love.load** — `Call game.progress:load`, then a chain of *Set variable*
   nodes: screen, hearts, xp, streak, selected, tapped, home, unit, lesson,
   exercise, count. Every value the game remembers is a named variable.
2. **love.update** — adds `dt` to the `seconds` variable with an *Add* node:
   the lesson timer on the "Lesson complete" screen.
3. **love.draw** — one *If / else* chain on the `screen` variable. Each branch
   is a short list of *Call* nodes into `game.ui` (`background`, `title`,
   `hearts`, `optionBox`, `button`, `banner`, `path`).
4. **love.mousepressed** — `Set number tapped = ui.tapped(x, y)`, then the
   if/else chain that runs the whole game: home taps open a unit (and compute
   `lesson = min(lessonsDone + 1, 3)` with Math nodes), lesson taps choose an
   answer or press CHECK (an *And* of two comparisons), `good = selected ==
   academy.answer()` is stored with *Set boolean*, and feedback taps continue,
   finish the lesson or retry after running out of hearts.

## Learning path 0 → 100 %

| Step | Do this | You learn |
|---|---|---|
| 0 | Play one lesson. Get one wrong on purpose. | What the game does; hearts, feedback, retry |
| 1 | Open `examples/01_hello.lua` in NODES mode, tap ▶ | An **event** node starts a flow; **print** writes to the console |
| 2 | `02_events` | load runs once, update every frame with `dt`, draw every frame |
| 3 | `03_variables` | **Set / get variable** — how the game remembers things |
| 4 | `04_decisions` | **If / else** with **comparison** nodes (`screen == "home"`) |
| 5 | `05_loops` | **Repeat** and the loop index value |
| 6 | `06_input` | `key down`, **key pressed** with the key value, mouse position |
| 7 | `07_lists`, `08_random` | **Table** nodes and `random` |
| 8 | `09_mini_game` | Everything combined into a guessing game |
| 9 | Open `main.lua` ▸ NODES. Long-press the canvas to add a node; drag from a port to connect. | The catalog, data links vs flow links |
| 10 | Find the `hearts` Set number node and change `3` to `5`. Run. | You just modded a full game |
| 11 | Add a **Vibrate** node after the red beep (`game.ui:beep "0"`). | Adding an action to an existing flow |
| 12 | Add a lesson: edit `game/academy.lua` (text) and add a unit in the list. | Mixing hand-written data with diagrams |

Copy the folder (`folder menu ▸ New game project ▸ Blank game`) and build your
own game with the same structure.
