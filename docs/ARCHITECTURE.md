# Architecture

One HTML file, nine source parts, two layers: **editor** and **runtime** — over a virtual filesystem. Assembled by `scripts/assemble.py` (repo root scripts live at the workspace level) from `app/src/`:

```
01_head.html    CSS: design tokens, responsive layout (desktop split panes,
                ≤640px phone stacking), dark/light themes
02_body.html    DOM: topbar / sidebar(files+assets) / tabs / editor+preview /
                dock(console/debug/inspect) / modals(guide, settings)
03_data.js      LÖVE API data: CALLBACKS, MODULES, COMPLETIONS, GUIDE text,
04_editor.js    textarea + highlighted <pre> layer: Lua lexer (comments,
                strings, long strings, numbers, keywords), autocomplete popup
                with signatures + docs, auto-pair brackets, smart Tab indent,
                Ctrl+/ comment toggle
05_fs.js        Virtual project FS (localStorage): read/write/list/rename/
                remove + assets (dataURLs) + STORE-only zip writer for .love
                export (CRC32, local headers, central directory)
06_runtime.js   THE ENGINE: Fengari (Lua 5.3) state per Run; installs `love`
                table backed by 2D canvas; frame loop = rAF → update(dt) →
                clear+draw; input events translated to Lua callbacks
                (keys normalized, mouse+touch unified like Android LÖVE);
                print() → console with repeat-collapsing; error → blue screen
07_uiextras.js  extra UI helpers (currently minimal)
08_ui.js        App shell: tabs, settings persistence, splitters, shortcuts
                (F1, Ctrl+Enter/S/I), templates (blank/pong/clicker/shooter/
                platformer), guide renderer + searchable API reference, debug/
                inspect panels, online/offline indicator
09_tail.html    closing tags
```

`app/vendor/fengari-web.js` (MIT, © fengari.io) is inlined at the `<!--FENGARI_INLINE-->` marker at assembly time → a fully offline single file (~364 KB).

## Runtime: how `love` maps to canvas

| Lua call | Implementation |
| --- | --- |
| `love.graphics.print/printf` | `ctx.fillText` + word-wrap; optional per-call color args |
| shapes (`rectangle/circle/arc/line/polygon/points`) | `ctx.beginPath/arc/rect/…` fill or stroke with current color |
| `setColor` 0–255 + 0–1 alpha | normalized to `rgba()` |
| transforms | `ctx.save/restore/translate/rotate/scale` on `push/pop` |
| `newImage`/`draw` | uploaded asset (dataURL) → `Image` → `ctx.drawImage` (rot/scale) |
| `love.filesystem.*` | virtual FS (localStorage) — same functions real LÖVE exposes |
| `love.timer.getFPS/getTime` | rAF timestamps |
| callbacks | DOM events on canvas: keydown/keyup (normalized: `" "`→`space`), mouse*, touch* (also re-fired as mouse*, Android-style), wheel |
| errors | `lua_pcallk` result → blue error screen + console log + run stops |

The frame loop calls `love.update(dt)` then clears with `setBackgroundColor` and calls `love.draw()` — the same contract as real LÖVE's `love.run`, minus the parts a page cannot do (no real window, no GL).

## Design decisions

- **Fengari over a hand-rolled interpreter**: real Lua 5.3 semantics (metatables, closures, coroutines) so the same code teaches/ports to desktop LÖVE.
- **VFS in localStorage** mirrors LÖVE's "project = zip" model; export is a byte-correct `.love`.
- **Vendored sources** (`vendor/love2d`, `vendor/codelove`): the upstream truth the preview API mirrors — kept in-repo (licenses respected) for study and attribution, as the project is explicitly a continuation of CodeLove's idea.
- **Defold as reference** (not code): its editor/runtime/tool separation and "asset pipeline as first-class citizen" informed the sidebar's Asset manager and the clean editor↔runtime boundary. Its C++ core and 3D pipeline are out of scope for a single-file studio.

## Extending

- Add a `love` module: add entries in `03_data.js` `_m(...)` (docs+completions) and a `makeModule(L, "name", {...})` block in `06_runtime.js`.
- Rebuild after edits: `python3 scripts/assemble.py`.
