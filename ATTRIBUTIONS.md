# Attribution & Licenses

horizon-lite is a continuation of CodeLove (same authors' permission, GPL-3.0), built on the love-android runtime.

| Component | Author | License | Where |
| --- | --- | --- | --- |
| horizon-lite studio + horizon framework | Kesurage & CodeLove authors | GPL-3.0 (this repo's `LICENSE`) | `app/` |
| CodeLove 1.3.0 base | joa-no (github.com/joa-no/CodeLove) | GPL-3.0 (editor/tooling) | the whole `app/` tree derives from it; upstream docs in `docs/codelove-upstream/` |
| LÖVE runtime | LÖVE Devs (love2d.org) | zlib | submodule `app/src/main/cpp/love` @ 792690b |
| megasource (SDL & co) | love2d Devs | zlib/IJG etc. | submodule `app/src/main/cpp/megasource` @ 5118c13 |
| Sora Editor | rosemoe | LGPL-2.1 | Maven `io.github.rosemoe:editor:0.24.7` |
| BouncyCastle | Bouncy Castle | MIT-style | Maven, export signing |
| apksig | Android/AOSP | Apache-2.0 | Maven, export signing |
| Fengari (Lua 5.3 in JS) | fengari.io | MIT | `webapp/vendor/fengari-web.js` (companion web IDE only) |
| love2d 11.5 snapshot | LÖVE Devs | zlib | `vendor/love2d/` (reference) |
| Defold | Defold Foundation | its own license | reference only — no code included |

Vendored Lua libraries (Gen 1, bundled into every new project template at
`app/src/normal/assets/horizons-template/lib/`; all MIT-style permissive):

| Library | Author | Repo | Path |
| --- | --- | --- | --- |
| g3d | groverburger | github.com/groverburger/g3d | `lib/g3d/` |
| Menori | rozenmad | github.com/rozenmad/Menori | `lib/menori/` |
| hump | vrld | github.com/vrld/hump | `lib/hump/` |
| bump.lua | kikito | github.com/kikito/bump.lua | `lib/bump/bump.lua` |
| STI | karai17 | github.com/karai17/Simple-Tiled-Implementation | `lib/sti/` |
| STALKER-X | a327ex | github.com/a327ex/STALKER-X | `lib/stalkerx/Camera.lua` |
| tiny-ecs | bakpakin | github.com/bakpakin/tiny-ecs | `lib/tiny-ecs/` |
| anim8 | kikito | github.com/kikito/anim8 | `lib/anim8/anim8.lua` |
| Lighter | Jesse Viikari (speakk) | github.com/speakk/lighter | `lib/lighter/init.lua` |
| Shädows | matiasah | github.com/matiasah/shadows | `lib/shadows/` |
| json.lua | rxi | github.com/rxi/json.lua | `lib/json.lua` |
| lurker | rxi | github.com/rxi/lurker | `lib/lurker/lurker.lua` |

The Horizons ray-tracing system (`lib/horizons/raytrace.lua`) is original
code for this project, licensed under this repo's GPL-3.0 like the rest of
`lib/horizons/`.

Notes:

- CodeLove's own license files ship at the repo root: `LICENSE.codelove`, `LICENSE-runtime.txt`, `license.txt`, `LICENSING.md`, `TERMS.md`.
- The runtime source notice (`META-INF/CODELOVE-SOURCE.txt`) written by `tools/write_source_revision.py` intentionally keeps pointing at the upstream CodeLove commit — provenance stays honest.
- horizon-lite is not affiliated with or endorsed by the LÖVE project, CodeLove, or the Defold Foundation. Defold is used as a design reference (project layout, editor/runtime separation); no Defold code is included.
