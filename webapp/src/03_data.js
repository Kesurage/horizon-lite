/* ================= horizons-lite: LÖVE API data ================= */
"use strict";
const HL = {}; // global namespace

// --- callbacks: name -> [variants], each: {args, desc}
HL.CALLBACKS = {
  "love.load":[{args:"(arg)",desc:"Called once at startup. Load assets, set up state. arg is the command-line table."}],
  "love.update":[{args:"(dt)",desc:"Called every frame before draw. dt = seconds since last frame. Put game logic here."}],
  "love.draw":[{args:"()",desc:"Called every frame after update. All drawing must happen here."}],
  "love.keypressed":[{args:"(key, scancode, isrepeat)",desc:"Fired once when a key is pressed. Check key == 'space' etc."}],
  "love.keyreleased":[{args:"(key, scancode)",desc:"Fired when a key is released."}],
  "love.textinput":[{args:"(text)",desc:"Fired for typed text (respects keyboard layout). Use for text fields."}],
  "love.mousepressed":[{args:"(x, y, button, istouch, presses)",desc:"Fired when a mouse button or touch press begins. istouch is true for touch input."}],
  "love.mousereleased":[{args:"(x, y, button, istouch, presses)",desc:"Fired when a mouse button or touch press ends."}],
  "love.mousemoved":[{args:"(x, y, dx, dy, istouch)",desc:"Fired when the mouse moves. dx, dy are deltas since the last event."}],
  "love.wheelmoved":[{args:"(x, y)",desc:"Mouse wheel scroll: y > 0 is up."}],
  "love.touchpressed":[{args:"(id, x, y, dx, dy, pressure)",desc:"Finger touch started (mobile). id identifies the finger."}],
  "love.touchreleased":[{args:"(id, x, y, dx, dy, pressure)",desc:"Finger lifted."}],
  "love.touchmoved":[{args:"(id, x, y, dx, dy, pressure)",desc:"Finger moved."}],
  "love.resize":[{args:"(w, h)",desc:"Window/canvas was resized (and on Android rotate)."}],
  "love.focus":[{args:"(focus)",desc:"Window (or app) gained or lost focus."}],
  "love.visible":[{args:"(visible)",desc:"Window minimized/restored."}],
  "love.quit":[{args:"()",desc:"About to quit. Return true to abort quitting."}],
  "love.filedropped":[{args:"(file)",desc:"A file was dragged onto the window (File object)."}],
  "love.directorydropped":[{args:"(path)",desc:"A folder was dragged onto the window."}],
  "love.lowmemory":[{args:"()",desc:"Memory is low on mobile — unload what you can."}],
  "love.errorhandler":[{args:"(msg)",desc:"Custom error screen. (Default handler shows the blue screen.)"}],
  "love.conf":[{args:"(t)",desc:"conf.lua: configure window title, size, etc. Not a normal callback — it is read before the game starts."}]
};

// --- modules: name -> {functions:{name:{sig,desc}}}
HL.MODULES = {};
function _m(name, fns){ const o={}; for(const fn of fns) o[fn[0]]={sig:fn[1],desc:fn[2]}; HL.MODULES[name]=o; }

_m("love.graphics", [
["print","( text, x, y, [r], [g], [b], [a] )","Draw text on screen. Extra color args override current color."],
["printf","( text, x, y, limit, align, [r,g,b,a] )","Draw word-wrapped text within limit pixels; align: 'left','center','right','justify'."],
["setColor","( r, g, b, [a] ) or ( table )","Set the drawing color for everything that follows. 0-255 per channel, a 0-1."],
["setBackgroundColor","( r, g, b, [a] )","Set the clear color of the canvas each frame."],
["rectangle","( mode, x, y, width, height, [rx], [ry], [segments] )","Draw a rectangle. mode: 'fill' or 'line'. rx = corner radius."],
["circle","( mode, x, y, radius, [segments] )","Draw a circle."],
["arc","( mode, x, y, radius, angle1, angle2, [segments] )","Draw an arc between two angles (radians, clockwise)."],
["line","( x1, y1, x2, y2, ... )","Draw one line from 4 numbers, or a polyline from a list."],
["polygon","( mode, vertices... ) or ( mode, table )","Draw a polygon; mode 'fill' must be convex (use 'line' otherwise)."],
["points","( x, y, ... ) or ( table )","Draw one or more 1px points."],
["newFont","( size ) or ( filename, size )","Create a font. Default is the built-in font."],
["setFont","( font )","Use this font for print/printf."],
["newImage","( filename )","Load an image file from the project into a drawable."],
["draw","( drawable, x, y, [r], [sx], [sy], [ox], [oy], [kx], [ky] )","Draw an image or canvas at position with rotation r (radians) and scale."],
["push","()","Save the current transform; pair with pop()."],
["pop","()","Restore the transform saved by push()."],
["translate","( dx, dy )","Move the origin for subsequent drawing."],
["rotate","( angle )","Rotate everything drawn afterwards around the origin."],
["scale","( sx, [sy] )","Scale everything drawn afterwards. 1 = normal."],
["origin","()","Reset the transform to the top-left origin."],
["shear","( kx, ky )","Shear the coordinate system."],
["setLineWidth","( width )","Thickness in pixels for 'line' mode shapes."],
["getWidth","()","Canvas width in pixels."],
["getHeight","()","Canvas height in pixels."],
["clear","( [r,g,b,a] )","Clear the screen (normally handled for you)."],
["setCanvas","( canvas ) or ()","Draw into an offscreen canvas, or back to screen with no argument."],
["newCanvas","( w, h )","Create an offscreen image you can draw into, then draw it like an Image."],
["setBlendMode","( mode )","'alpha' (default), 'add', 'multiply', 'screen'…"],
["setLineStyle","( style )","'smooth' or 'rough'."],
["getStats","()","Table of rendering stats (drawcalls, texturememory, etc.)"],
["circleMode",null,"—"]
]);
// remove placeholder
delete HL.MODULES["love.graphics"].circleMode;

_m("love.filesystem", [
["read","( filename ) -> string","Read a project file's contents as a string."],
["write","( filename, data )","Write a string to a project file (overwrites)."],
["append","( filename, data )","Add text to the end of a file without erasing it."],
["getSaveDirectory","() -> string","Where user data is stored."],
["lines","( filename )","Iterate file lines: for line in love.filesystem.lines(f) do end"],
["exists","( filename ) -> boolean","True if the file exists (11.x; use getInfo in 11.3+)."],
["getInfo","( path ) -> table or nil","Type, size, modtime of a file/folder."],
["createDirectory","( name )","Make a folder inside the project."],
["remove","( name )","Delete a file or empty folder."],
["getDirectoryItems","( dir ) -> table","List names inside a folder (files and subfolders)."],
["getIdentity","() -> string","The save identity name set in conf.lua."]
]);

_m("love.timer", [
["getTime","() -> seconds","High-precision time since boot. For benchmarks."],
["step","() -> dt","Time since the previous step call."],
["getDelta","() -> dt","Seconds since the last frame (same dt update got)."],
["getFPS","() -> number","Frames per second right now."],
["getAverageDelta","() -> seconds","Average frame time."]
]);

_m("love.keyboard", [
["isDown","( key, ... ) -> boolean","True while the key(s) are held: 'space', 'up', 'a'…"],
["isScancodeDown","( scancode, ... ) -> boolean","Physical key check, ignores layouts."],
["setKeyRepeat","( enable )","Whether held keys re-fire keypressed (default false)."],
["getTextInput","() -> string","Currently composed text (IME)."],
["setTextInput","( enable )","Open the mobile keyboard."]
]);

_m("love.mouse", [
["getPosition","() -> x, y","Current cursor position in canvas pixels."],
["isDown","( button, ... ) -> boolean","True while button held: 1=left, 2=right, 3=middle."],
["setVisible","( visible )","Show/hide the OS cursor."],
["isVisible","() -> boolean","Cursor visibility."],
["setX","( x )","Move the cursor (also setY, setPosition)."]
]);

_m("love.touch", [
["getTouches","() -> table","Active touches as id list."],
["getPosition","( id ) -> x, y","Where a finger is."],
["clear","()","Synthetic touch reset."]
]);

_m("love.window", [
["getTitle","() -> string","Window title."],
["setTitle","( title )","Change the title."],
["setMode","( w, h, settings )","Change window size and flags."],
["getMode","() -> w, h, table","Current size and flags."],
["getDesktopDimensions","( display ) -> w, h","Screen size in pixels."],
["toPixels","( x, y )","Convert density-independent units to canvas pixels (Android)."],
["fromPixels","( x, y )","Inverse of toPixels."]
]);

_m("love.audio", [
["newSource","( filename, [type] ) -> Source","Load a sound. type: 'static' (fx) or 'stream' (music)."],
["play","( source )","Play it. source:play() also works."],
["pause","( [source] )","Pause all or one."],
["stop","( [source] )","Stop all or one."],
["setVolume","( volume )","Master volume 0-1. Also per-source."],
["getVolume","() -> number","Master volume."]
]);

_m("love.image", [
["newImageData","( filename ) -> ImageData","Raw pixel data (get/set pixels) for an image."],
["newCompressedData","( filename )","Compressed texture data."]
]);

_m("love.math", [
["random","( [min], [max] )","Random number; float if floats given, integer if ints."],
["randomNormal","( [stddev], [mean] )","Gaussian random."],
["newRandomGenerator","()","Seeded independent generator."],
["colorFromBytes","( r,g,b,a ) -> table","Convert 0-255 ints to 0-1 floats."],
["colorToBytes","( color ) -> r,g,b,a","Inverse of colorFromBytes."],
["triangulate","( polygon ) -> triangles","Split a polygon into triangles (for concave shapes)."],
["isConvex","( polygon ) -> boolean","Whether points form a convex polygon."]
]);

_m("love.physics", [
["newWorld","( gravityx, gravityy, [sleep] )","Create a Box2D world. (0, 9.81*40) is a common gravity."],
["newBody","( world, x, y, type )","Bodies: 'static', 'dynamic', 'kinematic'."],
["newRectangleShape","( w, h )","Shape used with a fixture."],
["newCircleShape","( radius )","Circle shape."],
["newPolygonShape","( vertices )","Up to 8 points, convex."],
["newFixture","( body, shape, density )","Attaches a shape to a body with mass."],
["update","( world, dt )","Step the simulation: world:update(dt)."]
]);

_m("love.event", [
["quit","()","Ask the app to exit the game loop."],
["pump","()","Process pending events (done for you each frame)."]
]);

_m("love.system", [
["getOS","() -> string","'Android', 'Windows', 'Linux', 'OS X', 'iOS', 'Web'…"],
["getPowerInfo","() -> table","Battery state, percent, seconds."],
["getClipboardText","() -> string","Read clipboard (Web: needs permission)."],
["setClipboardText","( text )","Write clipboard."]
]);

_m("love.thread", [
["newThread","( filename )","Run another Lua file in parallel."],
["start","( thread, ... )","Start a thread with arguments."]
]);

_m("love.data", [
["compress","( data, format, level )","Compress Data (LZ4/zlib)."],
["decode","( container, str )","base64/hex decode."],
["encode","( container, data )","base64/hex encode."],
["hash","( hashType, data )","md5, sha1, sha256…"]
]);

_m("love.font", [
["newRasterizer","( filename )","Internal font parsing."],
["newGlyphData","()","Glyph metrics."]
]);

_m("love.video", [
["newVideo","( filename )","Play an Ogg Theora video."],
["getFilename","( video )","Get the file name."]
]);

_m("love.joystick", [
["getJoysticks","() -> table","Connected gamepads."],
["isGamepad","( joystick ) -> boolean","Is it a known gamepad."],
["getGamepadAxis","( joystick, axis )","Left analog etc."]
]);

// --- completions list (built from the above) ---
HL.COMPLETIONS = [];
(function(){
  for(const cb in HL.CALLBACKS)
    HL.COMPLETIONS.push({label:cb, sig:HL.CALLBACKS[cb][0].args, desc:HL.CALLBACKS[cb][0].desc, group:"callback"});
  for(const mod in HL.MODULES)
    for(const fn in HL.MODULES[mod])
      HL.COMPLETIONS.push({label:mod+"."+fn, sig:HL.MODULES[mod][fn].sig, desc:HL.MODULES[mod][fn].desc, group:mod.split(".")[1]});
  const std = ["and","break","do","else","elseif","end","false","for","function","goto","if","in",
    "local","nil","not","or","repeat","return","then","true","until","while"];
  for(const k of std) HL.COMPLETIONS.push({label:k, sig:"", desc:"Lua keyword", group:"keyword"});
  const globals = ["print","pairs","ipairs","tostring","tonumber","type","pcall","xpcall","error","assert",
    "select","unpack","require","dofile","loadfile","setmetatable","getmetatable","rawget","rawset","rawequal",
    "rawlen","next","collectgarbage","_G","math","string","table","io","os","coroutine","bit32","utf8"];
  for(const g of globals) HL.COMPLETIONS.push({label:g, sig:"", desc:"Lua standard library", group:"stdlib"});
})();

// --- guide content (rendered into guideModal) ---
HL.GUIDE = [
{t:"What is horizons-lite?", b:`<p>horizons-lite is a browser-native studio inspired by <b>CodeLove</b> — a real Android app that lets you build LÖVE games on a phone. horizons-lite keeps that philosophy: a <b>code-first</b> editor, a working preview, a console, and an AI assistant, but it runs anywhere (Android, desktop, tablet) because it is one self-contained HTML file with a real Lua interpreter (<a href="https://fengari.io" target="_blank" rel="noopener">Fengari</a>) built in. No install, no build server, works offline.</p>
<p>The game code you write here is <b>real LÖVE code</b> — the same <code>love.load / love.update / love.draw</code> structure that runs on desktop LÖVE 11.5 and in CodeLove's Android runtime. The preview implements the core 2D API on a canvas so most beginner-to-intermediate games run identically.</p>`},
{t:"The three callbacks that run everything", b:`<p>A LÖVE game is just a Lua file that defines functions that the engine calls. You don't write a main loop — the engine does, and calls your hooks:</p>
<pre>function love.load()      -- runs ONCE at startup
  score = 0
  font = love.graphics.newFont(20)
end

function love.update(dt)  -- runs every frame BEFORE draw
  score = score + dt      -- dt = seconds since last frame
end

function love.draw()      -- runs every frame — ALL drawing here
  love.graphics.print("Score: "..score, 10, 10)
end</pre>
<p>The file must be called <code>main.lua</code> (in a real distribution you zip it as <code>game.love</code> — here the project files in the sidebar are the "filesystem").</p>`},
{t:"Where do files live? (file system)", b:`<p>LÖVE games see a <b>virtual filesystem</b>: the zip/folder that is your project. Your code reads it with <code>love.filesystem</code>:</p>
<pre>local t = love.filesystem.read("levels/1.txt") -- reads project file
love.filesystem.write("save.txt", score)       -- writes to save dir
for line in love.filesystem.lines("save.txt") do print(line) end</pre>
<p>In horizons-lite the sidebar <b>Project files</b> tree is that filesystem: <code>main.lua</code>, <code>conf.lua</code>, asset folders. Uploaded assets (images/sounds) appear in <b>Assets</b> and are readable by <code>newImage("myimage.png")</code> from any of your Lua files. The same tree zips up into a valid <code>.love</code> project you can run on desktop LÖVE.</p>`},
{t:"Frame timing: dt is the key", b:`<p><code>dt</code> (delta time) is how many seconds the last frame took. Multiply all movement by it so speed is per-second, not per-frame:</p>
<pre>function love.update(dt)
  if love.keyboard.isDown("right") then
    player.x = player.x + 200*dt  -- 200 pixels per second
  end
end</pre>
<p>Without <code>*dt</code> your game runs twice as fast on a 120Hz phone as on a 60Hz laptop.</p>`},
{t:"Input: keyboard, mouse, touch", b:`<pre>-- option A: polling (held keys)
if love.keyboard.isDown("space") then ... end

-- option B: events (single presses)
function love.keypressed(key)
  if key == "escape" then love.event.quit() end
end

-- mouse/touch — one handler covers both on Android
function love.mousepressed(x, y, button, istouch)
  if istouch then ... else ... end
end</pre>
<p>On Android, touches also arrive as <code>love.mousepressed</code> with <code>istouch = true</code>, so writing mouse handlers gets you mobile support nearly for free. The preview here reports canvas-pixel coordinates (scaled to your chosen resolution).</p>`},
{t:"Drawing: the graphics API", b:`<pre>-- shapes
love.graphics.setColor(255, 100, 100)            -- everything red now
love.graphics.rectangle("fill", x, y, 100, 50)    -- or "line" mode
love.graphics.circle("line", 200, 200, 40)
love.graphics.line(0, 0, 100, 100)

-- text
love.graphics.print("Hello", 10, 10)
love.graphics.printf("wrapped", 10, 10, 200, "center")

-- images (uploaded via the Assets panel)
img = love.graphics.newImage("hero.png")
love.graphics.draw(img, x, y, 0, 2, 2)  -- rotated 0, doubled size

-- transform stack — draw a scene then undo it
love.graphics.push()
love.graphics.translate(400, 300)
love.graphics.rotate(t)
love.graphics.circle("fill", 0, 0, 30)
love.graphics.pop()</pre>
<p>Colors are 0-255 per channel. <code>love.graphics.setColor(255,255,255,128)</code> = half-transparent white. Draw order is back-to-front (whatever you draw last is on top).</p>`},
{t:"conf.lua — your project settings", b:`<p>If a file named <code>conf.lua</code> defines <code>love.conf(t)</code>, the engine reads it before <code>love.load</code>:</p>
<pre>function love.conf(t)
  t.window.title = "My Game"
  t.window.width = 800
  t.window.height = 600
  t.window.resizable = true
end</pre>
<p>In horizons-lite, <code>t.window.width/height</code> resize the preview canvas at startup, and title shows in the preview header.</p>`},
{t:"Audio & bigger games", b:`<pre>music = love.audio.newSource("music.ogg", "stream")
music:setLooping(true) music:play()

ping = love.audio.newSource("ping.wav", "static")
ping:play()</pre>
<p>Structure bigger games as multiple files (<code>player.lua</code>, <code>level.lua</code>…) and <code>require</code> them; use <code>state</code> tables to switch screens (menu → game → gameover). Physics, threads, shaders are in the API reference tab of this guide.</p>`},
{t:"Debugging here", b:`<p><code>print()</code> anything — it lands in the <b>Console</b> tab below the editor. <b>Debug</b> shows FPS, frame time, draw call count, memory. <b>Inspect</b> lists the live global variables of your running game with values, so you can watch state change. Errors stop the preview and print in red — with the Lua line number.</p>`}
];

// --- API reference quick list (module pick) ---
HL.API_TABS = true;

// --- AI providers ---
HL.PROVIDERS = [
 {id:"gemini", name:"Google Gemini", url:"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent?key={key}",
  models:[{id:"gemini-2.0-flash",name:"Gemini 2.0 Flash (free tier)"},{id:"gemini-2.0-flash-lite",name:"Gemini 2.0 Flash-Lite (free tier)"},{id:"gemini-1.5-flash",name:"Gemini 1.5 Flash (free tier)"},{id:"gemini-1.5-flash-8b",name:"Gemini 1.5 Flash-8B (free tier)"},{id:"gemini-1.5-pro",name:"Gemini 1.5 Pro"}], custom:true,
  doc:"Get a key at aistudio.google.com → Get API key. Free tier with rate limits.",
  buildReq:(model,key,messages,sys)=>({
    url:`https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent?key=${key}`,
    body:{system_instruction:{parts:[{text:sys}]},contents:messages.map(m=>({role:m.role==="assistant"?"model":"user",parts:[{text:m.content}]}))},
    parse:(j)=>{
      try{ const c=j.candidates[0].content.parts.map(p=>p.text||"").join(""); return {text:c}; }catch(e){ return {err:(j.error&&j.error.message)||JSON.stringify(j).slice(0,200)}; }
    }})},
 {id:"glm", name:"Z.ai GLM", url:"https://api.z.ai/api/paas/v4/chat/completions",
  models:[{id:"glm-4.5-air",name:"GLM-4.5-Air (free-ish)"},{id:"glm-4-flash",name:"GLM-4-Flash (free)"},{id:"glm-4-flashx",name:"GLM-4-FlashX (free)"},{id:"glm-4.5-flash",name:"GLM-4.5-Flash (free)"}], custom:true,
  doc:"BigModel open platform key (Z.ai). glm-4-flash family has free tiers.",
  buildReq:(model,key,messages,sys)=>({
    url:"https://api.z.ai/api/paas/v4/chat/completions",
    headers:{"Content-Type":"application/json","Authorization":"Bearer "+key},
    body:{model,messages:[{role:"system",content:sys},...messages],temperature:0.6},
    parse:(j)=>{ try{ return {text:j.choices[0].message.content}; }catch(e){ return {err:(j.error&&j.error.message)||"bad response"}; } }})},
 {id:"openrouter", name:"OpenRouter (free models)", url:"https://openrouter.ai/api/v1/chat/completions",
  models:[{id:"meta-llama/llama-3.3-70b-instruct:free",name:"Llama 3.3 70B (free)"},{id:"google/gemini-2.0-flash-exp:free",name:"Gemini 2.0 Flash Exp (free)"},{id:"deepseek/deepseek-chat-v3.1:free",name:"DeepSeek V3.1 (free)"},{id:"qwen/qwen-2.5-72b-instruct:free",name:"Qwen 2.5 72B (free)"},{id:"mistralai/mistral-7b-instruct:free",name:"Mistral 7B (free)"},{id:"nvidia/nemoh:",name:"—"}], custom:true,
  doc:"openrouter.ai key. Only :free models cost nothing.",
  buildReq:(model,key,messages,sys)=>({
    url:"https://openrouter.ai/api/v1/chat/completions",
    headers:{"Content-Type":"application/json","Authorization":"Bearer "+key},
    body:{model,messages:[{role:"system",content:sys},...messages]},
    parse:(j)=>{ try{ return {text:j.choices[0].message.content}; }catch(e){ return {err:(j.error&&j.error.message)||"bad response"}; } }})},
 {id:"groq", name:"Groq (free tier)", url:"https://api.groq.com/openai/v1/chat/completions",
  models:[{id:"llama-3.3-70b-versatile",name:"Llama 3.3 70B Versatile"},{id:"llama-3.1-8b-instant",name:"Llama 3.1 8B Instant"},{id:"gemma2-9b-it",name:"Gemma2 9B"}], custom:true,
  doc:"console.groq.com — generous free tier.",
  buildReq:(model,key,messages,sys)=>({
    url:"https://api.groq.com/openai/v1/chat/completions",
    headers:{"Content-Type":"application/json","Authorization":"Bearer "+key},
    body:{model,messages:[{role:"system",content:sys},...messages],temperature:0.6},
    parse:(j)=>{ try{ return {text:j.choices[0].message.content}; }catch(e){ return {err:(j.error&&j.error.message)||"bad response"}; } }})},
 {id:"ollama", name:"Ollama (local, free)", url:"http://localhost:11434/api/chat",
  models:[{id:"qwen2.5:7b",name:"Qwen 2.5 7B"},{id:"llama3.2:3b",name:"Llama 3.2 3B"},{id:"gemma3:4b",name:"Gemma3 4B"},{id:"phi4-mini",name:"Phi-4 Mini"}], custom:true,
  doc:"Run Ollama on your machine/Android (Termux). Free forever, offline.",
  buildReq:(model,key,messages,sys)=>({
    url:"http://localhost:11434/api/chat",
    body:{model,messages:[{role:"system",content:sys},...messages],stream:false},
    parse:(j)=>{ try{ return {text:j.message.content}; }catch(e){ return {err:"is Ollama running?"}; } }})},
 {id:"lmstudio", name:"LM Studio (local, free)", url:"http://localhost:1234/v1/chat/completions",
  models:[{id:"qwen2.5-7b-instruct",name:"server model"}], custom:true,
  doc:"LM Studio local server, OpenAI-compatible on port 1234.",
  buildReq:(model,key,messages,sys)=>({
    url:"http://localhost:1234/v1/chat/completions",
    headers:{"Content-Type":"application/json"},
    body:{model,messages:[{role:"system",content:sys},...messages]},
    parse:(j)=>{ try{ return {text:j.choices[0].message.content}; }catch(e){ return {err:"is LM Studio server on?"}; } }})},
 {id:"openai-compatible", name:"Custom OpenAI-compatible endpoint", url:"",
  models:[{id:"",name:"type model id below"}], custom:true,
  doc:"Any OpenAI-style /chat/completions API (Together, Mistral, local…). Set base URL + key.",
  buildReq:(model,key,messages,sys)=>({
    url:(HL.cfg.baseURL||"https://api.openai.com/v1")+"/chat/completions",
    headers:{"Content-Type":"application/json","Authorization":"Bearer "+(key||"none")},
    body:{model,messages:[{role:"system",content:sys},...messages]},
    parse:(j)=>{ try{ return {text:j.choices[0].message.content}; }catch(e){ return {err:(j.error&&j.error.message)||"bad response"}; } }})}
];
HL.PROVIDERS[2].models.pop(); // drop placeholder nvidia
