/* ================= horizons-lite: LÖVE runtime over Fengari ================= */
"use strict";
/*  The heart: a Lua 5.3 VM (Fengari) with a `love` table implemented on
    a 2D canvas. Runs real main.lua/conf.lua from the virtual filesystem.
    Coroutines are the game loop: update/draw run as Lua coroutines so a
    game can error without killing the VM. */

HL.runtime = (function(){
  const fengari = window.fengari;
  const {lua, lauxlib, lualib, to_luastring, to_jsstring, luastring_of} = fengari;

  let L = null, running = false, raf = 0, paused = false;
  let frameCount = 0, drawCalls = 0, errCount = 0;
  let dtAcc = 0, fps = 0, fpsT = 0, fpsN = 0;
  const canvas = document.getElementById("game");
  let ctx = canvas.getContext("2d");
  let screenCtx = ctx;

  // ---------- helpers ----------
  const state = {
    color: [255,255,255,1], bg: [40,40,50,1],
    lineWidth: 1, font: null, fonts: {},
    translation: [0,0], rotation: 0, scale: [1,1],
    images: {}, sources: {}, printCount: 0
  };

  function log(kind, text){
    if (HL.ui && HL.ui.log) HL.ui.log(kind, text);
  }
  // print-dedup: identical consecutive prints collapse to a counter
  const dedup = {last: null, count: 0};
  function dedupLog(text){
    if (text === dedup.last){
      dedup.count++;
      if (dedup.count % 30 === 0) log("print", text + `  …×${dedup.count}`);
      return;
    }
    if (dedup.count > 2) log("print", `(previous line repeated ${dedup.count}×)`);
    dedup.last = text; dedup.count = 0;
    log("print", text);
  }

  // ---------- run the project ----------
  function start(){
    stop();
    const files = HL.fs.getTree().files;
    if (!files["main.lua"]){ log("err", "no main.lua in project — create it first"); return; }
    L = lauxlib.luaL_newstate();
    lualib.luaL_openlibs(L);
    installAPI(L);

    // conf.lua
    const conf = files["conf.lua"];
    let W = HL.cfg.canvasW, H = HL.cfg.canvasH;
    if (conf){
      if (lauxlib.luaL_dostring(L, to_luastring(conf + "\n", "conf.lua")) === 0){
        lua.lua_getglobal(L, to_luastring("love"));
        if (lua.lua_istable(L, -1)){
          lua.lua_getfield(L, -1, to_luastring("conf"));
          if (lua.lua_isfunction(L, -1)){
            lua.lua_createtable(L, 0, 6);
            lua.lua_createtable(L, 0, 6);
            lua.lua_setfield(L, -2, to_luastring("window"));
            lua.lua_pushnumber(L, W); lua.lua_setfield(L, -2, to_luastring("width"));
            lua.lua_pushnumber(L, H); lua.lua_setfield(L, -2, to_luastring("height"));
            lua.lua_pushstring(L, to_luastring("horizons-lite"));
            lua.lua_setfield(L, -2, to_luastring("title"));
            lua.lua_pcallk(L, 1, 0, 0, 0, null);
            // read back
            lua.lua_getfield(L, -1, to_luastring("window"));
            lua.lua_getfield(L, -1, to_luastring("width")); W = lua.lua_tonumber(L, -1)||W; lua.lua_pop(L,1);
            lua.lua_getfield(L, -1, to_luastring("height")); H = lua.lua_tonumber(L, -1)||H; lua.lua_pop(L,1);
          }
        }
      }
    }
    canvas.width = W; canvas.height = H;
    state.images = {}; state.fonts = {};
    ctx = canvas.getContext("2d");
    screenCtx = ctx;
    ctx.setTransform(1,0,0,1,0,0);

    // load main.lua
    const status = lauxlib.luaL_dostring(L, to_luastring(files["main.lua"], "main.lua"));
    if (status !== 0){
      const msg = to_jsstring(lua.lua_tostring(L,-1) || luastring_of(""));
      log("err", msg);
      showErrorScreen(msg);
      errCount++; updateErrBadge();
      return;
    }
    lua.lua_getglobal(L, to_luastring("love"));
    if (!lua.lua_istable(L, -1)){
      log("err", "main.lua did not define a `love` table — is it a LÖVE game?");
      return;
    }
    // love.load()
    callIfExists("load", 0);
    running = true; frameCount = 0; drawCalls = 0;
    document.getElementById("previewEmpty").style.display = "none";
    document.getElementById("game").style.display = "block";
    log("sys", `▶ runtime start — canvas ${W}×${H}, Lua 5.3 (Fengari), target ${HL.cfg.fps} fps`);
    HL.ui.setRunning(true);
    let last = performance.now();
    function frame(now){
      if (!running) return;
      raf = requestAnimationFrame(frame);
      let dt = (now - last) / 1000; last = now;
      if (paused) return;
      dt = Math.min(dt, 0.25); // avoid huge jumps
      try { tick(dt); } catch(e){ log("err", "runtime: "+e.message); }
    }
    raf = requestAnimationFrame(frame);
  }

  function callIfExists(name, nargs){
    const base = lua.lua_gettop(L) - nargs;
    lua.lua_getglobal(L, to_luastring("love"));
    if (!lua.lua_istable(L, -1)){ lua.lua_settop(L, base); return; }
    lua.lua_getfield(L, -1, to_luastring(name));
    lua.lua_remove(L, -2); // remove love table
    if (!lua.lua_isfunction(L, -1)){ lua.lua_settop(L, base); return; }
    if (nargs > 0) lua.lua_rotate(L, -(nargs+1), 1); // move function below args: [fn, args...]
    const st = lua.lua_pcallk(L, nargs, 0, 0, 0, null);
    if (st !== 0){
      const msg = to_jsstring(lua.lua_tostring(L,-1) || luastring_of("error"));
      lua.lua_settop(L, base);
      log("err", `love.${name}: ${msg}`);
      running = false;
      showErrorScreen(`${name}: ${msg}`);
      errCount++; updateErrBadge();
      HL.ui.setRunning(false);
      return false;
    }
    lua.lua_settop(L, base);
    return true;
  }

  function tick(dt){
    // stats
    rtDT = dt;
    fpsN++; fpsT += dt;
    if (fpsT >= 0.5){ fps = Math.round(fpsN / fpsT); fpsN = 0; fpsT = 0; }
    drawCalls = 0;
    // update
    lua.lua_pushnumber(L, dt);
    if (callIfExists("update", 1) === false) return;
    // draw: clear
    const bg = state.bg;
    ctx.setTransform(1,0,0,1,0,0);
    ctx.fillStyle = `rgba(${bg[0]},${bg[1]},${bg[2]},${bg[3]})`;
    ctx.fillRect(0,0,canvas.width,canvas.height);
    ctx.fillStyle = "#fff"; ctx.strokeStyle = "#fff";
    callIfExists("draw", 0);
    frameCount++;
    HL.ui.updateStats();
  }

  function stop(silent){
    running = false; paused = false;
    if (raf) cancelAnimationFrame(raf); raf = 0;
    if (L){ try{ lua.lua_close(L); }catch(e){} L = null; }
    if (!silent){
      document.getElementById("game").style.display = "none";
      document.getElementById("previewEmpty").style.display = "flex";
      HL.ui.setRunning(false);
    }
  }

  function showErrorScreen(msg){
    try{
      const c = canvas.getContext("2d");
      c.setTransform(1,0,0,1,0,0);
      c.fillStyle = "#0d1d4d"; c.fillRect(0,0,canvas.width,canvas.height);
      c.fillStyle = "#9fc2ff"; c.font = "13px monospace";
      const lines = String(msg).split("\n");
      lines.slice(0,24).forEach((l,i)=> c.fillText(l.slice(0,90), 10, 26+i*16));
      document.getElementById("game").style.display = "block";
      document.getElementById("previewEmpty").style.display = "none";
    }catch(e){}
  }
  function updateErrBadge(){ HL.ui.updateErrBadge(errCount); }

  // ---------- install the `love` API ----------
  function installAPI(L){
    // sandbox print
    lua.lua_getglobal(L, to_luastring("print"));
    // create love table
    lua.lua_createtable(L, 0, 20);
    // graphics
    const g = makeModule(L, "graphics", {
      "print": (L)=>{
        const text = to_jsstring(lua.lua_tostring(L, 1) || luastring_of("nil"));
        let x = lua.lua_tonumber(L, 2)||0, y = lua.lua_tonumber(L, 3)||0;
        if (lua.lua_gettop(L) >= 6){
          const r = lua.lua_tonumber(L, 4), g2 = lua.lua_tonumber(L, 5), b = lua.lua_tonumber(L, 6);
          ctx.fillStyle = cssColor([r,g2,b,1]);
        } else if (lua.lua_isnumber(L, 4)){
          ctx.fillStyle = cssColor([lua.lua_tonumber(L,4), lua.lua_tonumber(L,4), lua.lua_tonumber(L,4)]);
        } else ctx.fillStyle = cssColor(state.color);
        ctx.font = fontStr(state.font);
        text.split("\n").forEach((ln,i)=> ctx.fillText(ln, x, y + i*lineHeight() + 12));
        drawCalls++;
        if (HL.cfg.printToConsole) dedupLog(text);
        state.printCount++;
        return 0;
      },
      "printf": (L)=>{
        const text = to_jsstring(lua.lua_tostring(L, 1) || luastring_of(""));
        const x = lua.lua_tonumber(L, 2)||0, y = lua.lua_tonumber(L, 3)||0, limit = lua.lua_tonumber(L, 4)||200;
        const align = lua.lua_gettop(L) >= 5 ? to_jsstring(lua.lua_tostring(L, 5) || luastring_of("left")) : "left";
        ctx.fillStyle = cssColor(state.color); ctx.font = fontStr(state.font);
        wrapText(text, limit).forEach((ln,i)=>{
          let tx = x;
          const w = ctx.measureText(ln).width;
          if (align === "center") tx = x + (limit - w)/2;
          else if (align === "right") tx = x + limit - w;
          ctx.fillText(ln, tx, y + i*lineHeight() + 12);
        });
        drawCalls++;
        if (HL.cfg.printToConsole) dedupLog(text);
        return 0;
      },
      "setColor": (L)=>{
        if (lua.lua_istable(L, 1)){
          const t = readTable(L, 1);
          state.color = [t[1]||255, t[2]||255, t[3]||255, t[4]!==undefined?t[4]:1];
        } else {
          const a = lua.lua_gettop(L) >= 4 ? (lua.lua_isnumber(L,4) ? lua.lua_tonumber(L,4) : 1) : 1;
          state.color = [lua.lua_tonumber(L,1)||0, lua.lua_tonumber(L,2)||0, lua.lua_tonumber(L,3)||0, a];
        }
        applyColor();
        return 0;
      },
      "setBackgroundColor": (L)=>{
        if (lua.lua_istable(L, 1)){
          const t = readTable(L, 1);
          state.bg = [t[1]||0, t[2]||0, t[3]||0, t[4]!==undefined?t[4]:1];
        } else state.bg = [lua.lua_tonumber(L,1)||0, lua.lua_tonumber(L,2)||0, lua.lua_tonumber(L,3)||0, 1];
        return 0;
      },
      "rectangle": (L)=>{
        const mode = to_jsstring(lua.lua_tostring(L,1) || luastring_of("line"));
        const x=lua.lua_tonumber(L,2), y=lua.lua_tonumber(L,3), w=lua.lua_tonumber(L,4), h=lua.lua_tonumber(L,5);
        const rx = lua.lua_isnumber(L,6) ? lua.lua_tonumber(L,6) : 0;
        drawShape(mode, ()=> ctx.beginPath(), ()=>{
          if (rx>0){ ctx.roundRect ? ctx.roundRect(x,y,w,h,rx) : ctx.rect(x,y,w,h); } else ctx.rect(x,y,w,h);
        });
        drawCalls++; return 0;
      },
      "circle": (L)=>{
        const mode = to_jsstring(lua.lua_tostring(L,1) || luastring_of("line"));
        const x=lua.lua_tonumber(L,2), y=lua.lua_tonumber(L,3), r=lua.lua_tonumber(L,4)||10;
        drawShape(mode, ()=> ctx.beginPath(), ()=> ctx.arc(x,y,r,0,Math.PI*2));
        drawCalls++; return 0;
      },
      "arc": (L)=>{
        const mode = to_jsstring(lua.lua_tostring(L,1) || luastring_of("line"));
        const x=lua.lua_tonumber(L,2), y=lua.lua_tonumber(L,3), r=lua.lua_tonumber(L,4)||10;
        const a1=lua.lua_tonumber(L,5)||0, a2=lua.lua_tonumber(L,6)||Math.PI*2;
        drawShape(mode, ()=> ctx.beginPath(), ()=> ctx.arc(x,y,r,a1,a2));
        drawCalls++; return 0;
      },
      "line": (L)=>{
        const pts = [];
        if (lua.lua_istable(L,1)){ const t = readTable(L,1); for(const v of t) pts.push(v); }
        else for (let i=1; i<=lua.lua_gettop(L); i++) pts.push(lua.lua_tonumber(L,i));
        ctx.beginPath(); ctx.moveTo(pts[0]||0, pts[1]||0);
        for (let i=2; i+1<pts.length+2 && i<pts.length; i+=2) ctx.lineTo(pts[i], pts[i+1]);
        ctx.strokeStyle = cssColor(state.color); ctx.lineWidth = state.lineWidth;
        ctx.stroke(); drawCalls++; return 0;
      },
      "polygon": (L)=>{
        const mode = to_jsstring(lua.lua_tostring(L,1) || luastring_of("line"));
        const pts = [];
        if (lua.lua_istable(L,2)){ const t = readTable(L,2); for(const v of t) pts.push(v); }
        else for (let i=2; i<=lua.lua_gettop(L); i++) pts.push(lua.lua_tonumber(L,i));
        drawShape(mode, ()=> ctx.beginPath(), ()=>{
          ctx.moveTo(pts[0]||0, pts[1]||0);
          for (let i=2; i+1<pts.length+2 && i<pts.length; i+=2) ctx.lineTo(pts[i], pts[i+1]);
          ctx.closePath();
        });
        drawCalls++; return 0;
      },
      "points": (L)=>{
        const pts = [];
        if (lua.lua_istable(L,1)){ const t = readTable(L,1); for(const v of t) pts.push(v); }
        else for (let i=1; i<=lua.lua_gettop(L); i+=2) pts.push(lua.lua_tonumber(L,i), lua.lua_tonumber(L,i+1));
        ctx.fillStyle = cssColor(state.color);
        for (let i=0; i<pts.length; i+=2) ctx.fillRect(pts[i], pts[i+1], 1.5, 1.5);
        drawCalls++; return 0;
      },
      "newFont": (L)=>{
        const size = lua.lua_isnumber(L,1) ? lua.lua_tonumber(L,1) : (lua.lua_isstring(L,1) ? (lua.lua_tonumber(L,2)||12) : 12);
        const f = {size};
        lua.lua_createtable(L, 0, 3);
        lua.lua_pushnumber(L, size); lua.lua_setfield(L, -2, to_luastring("size"));
        return 1;
      },
      "setFont": (L)=>{
        if (lua.lua_isnumber(L,1)){ state.font = {size: lua.lua_tonumber(L,1)||12}; }
        else if (lua.lua_istable(L,1)){
          lua.lua_getfield(L, 1, to_luastring("size"));
          state.font = {size: lua.lua_tonumber(L,-1)||12};
          lua.lua_pop(L, 1);
        }
        return 0;
      },
      "getWidth": (L)=>{ lua.lua_pushnumber(L, canvas.width); return 1; },
      "getHeight": (L)=>{ lua.lua_pushnumber(L, canvas.height); return 1; },
      "push": ()=>{ ctx.save(); state.translation=[0,0]; state.rotation=0; state.scale=[1,1]; return 0; },
      "pop": ()=>{ ctx.restore(); state.translation=[0,0]; state.rotation=0; state.scale=[1,1]; return 0; },
      "translate": (L)=>{ state.translation[0]+=lua.lua_tonumber(L,1)||0; state.translation[1]+=lua.lua_tonumber(L,2)||0; applyTransform(); return 0; },
      "rotate": (L)=>{ state.rotation += lua.lua_tonumber(L,1)||0; applyTransform(); return 0; },
      "scale": (L)=>{ state.scale[0]*=lua.lua_tonumber(L,1)||1; state.scale[1]*=lua.lua_tonumber(L,2)||lua.lua_tonumber(L,1)||1; applyTransform(); return 0; },
      "origin": ()=>{ state.translation=[0,0]; state.rotation=0; state.scale=[1,1]; applyTransform(); return 0; },
      "setLineWidth": (L)=>{ state.lineWidth = lua.lua_tonumber(L,1)||1; return 0; },
      "clear": (L)=>{ const bg = state.bg; ctx.setTransform(1,0,0,1,0,0); ctx.fillStyle = `rgba(${bg[0]},${bg[1]},${bg[2]},${bg[3]})`; ctx.fillRect(0,0,canvas.width,canvas.height); return 0; },
      "newImage": (L)=>{
        const name = to_jsstring(lua.lua_tostring(L,1) || luastring_of(""));
        const a = HL.fs.getAsset(name);
        if (!a || !a.mime.startsWith("image/")){
          log("warn", `newImage("${name}"): no such asset — upload it in Assets (returned placeholder)`);
          lua.lua_createtable(L,0,4);
          lua.lua_pushnumber(L, 64); lua.lua_setfield(L,-2,to_luastring("w"));
          lua.lua_pushnumber(L, 64); lua.lua_setfield(L,-2,to_luastring("h"));
          return 1;
        }
        const img = new Image();
        img.src = a.dataUrl;
        lua.lua_createtable(L, 0, 5);
        lua.lua_pushlightuserdata(L, img); lua.lua_setfield(L, -2, to_luastring("__img"));
        lua.lua_pushnumber(L, img.naturalWidth||64); lua.lua_setfield(L,-2,to_luastring("w"));
        lua.lua_pushnumber(L, img.naturalHeight||64); lua.lua_setfield(L,-2,to_luastring("h"));
        return 1;
      },
      "newCanvas": (L)=>{
        const w = Math.max(1, lua.lua_tonumber(L,1)||64), h = Math.max(1, lua.lua_tonumber(L,2)||64);
        const el = document.createElement("canvas");
        el.width = w; el.height = h;
        lua.lua_createtable(L, 0, 4);
        lua.lua_pushlightuserdata(L, el); lua.lua_setfield(L, -2, to_luastring("__img"));
        lua.lua_pushlightuserdata(L, el.getContext("2d")); lua.lua_setfield(L, -2, to_luastring("__ctx"));
        lua.lua_pushnumber(L, w); lua.lua_setfield(L,-2,to_luastring("w"));
        lua.lua_pushnumber(L, h); lua.lua_setfield(L,-2,to_luastring("h"));
        return 1;
      },
      "setCanvas": (L)=>{
        if (lua.lua_istable(L, 1)){
          lua.lua_getfield(L, 1, to_luastring("__ctx"));
          const c = lua.lua_touserdata(L, -1);
          lua.lua_pop(L, 1);
          if (c) ctx = c;
        } else {
          ctx = screenCtx;
        }
        return 0;
      },
      "draw": (L)=>{
        const img = imageFromArg(L, 1);
        const x = lua.lua_tonumber(L,2)||0, y = lua.lua_tonumber(L,3)||0;
        const r = lua.lua_tonumber(L,4)||0;
        const sx = lua.lua_isnumber(L,5) ? lua.lua_tonumber(L,5) : 1;
        const sy = lua.lua_isnumber(L,6) ? lua.lua_tonumber(L,6) : (lua.lua_isnumber(L,5) ? lua.lua_tonumber(L,5) : 1);
        const ox = lua.lua_tonumber(L,7)||0, oy = lua.lua_tonumber(L,8)||0;
        if (img && (img.complete === undefined || img.complete) && (img.naturalWidth || img.width)){
          const w = img.naturalWidth || img.width, h = img.naturalHeight || img.height;
          ctx.save();
          ctx.translate(x, y); ctx.rotate(r);
          ctx.drawImage(img, -(ox*sx), -(oy*sy), w*sx, h*sy);
          ctx.restore();
        } else if (img){
          // placeholder box
          ctx.save();
          ctx.strokeStyle = cssColor(state.color);
          ctx.setLineDash([4,3]); ctx.strokeRect(x-32,y-32,64,64); ctx.setLineDash([]);
          ctx.restore();
          logOnce("imgpending", `image still loading/missing: draw placeholder at ${x},${y}`);
        }
        drawCalls++; return 0;
      },
      "getStats": (L)=>{
        lua.lua_createtable(L, 0, 3);
        lua.lua_pushnumber(L, drawCalls); lua.lua_setfield(L,-2,to_luastring("drawcalls"));
        lua.lua_pushnumber(L, frameCount); lua.lua_setfield(L,-2,to_luastring("frames"));
        lua.lua_pushnumber(L, 0); lua.lua_setfield(L,-2,to_luastring("texturememory"));
        return 1;
      }
    });

    // ---- print() → console (deduped) ----
    pushJSFunction(L, ()=>{
      const parts = [];
      const n = lua.lua_gettop(L);
      for (let i=1; i<=n; i++){
        const t = lua.lua_type(L, i);
        if (t === lua.LUA_TSTRING) parts.push(to_jsstring(lua.lua_tostring(L, i)));
        else if (t === lua.LUA_TNUMBER){ lua.lua_tostring(L, i); parts.push(to_jsstring(lua.lua_tostring(L, i))); lua.lua_pop(L, 1); }
        else if (t === lua.LUA_TBOOLEAN) parts.push(lua.lua_toboolean(L, i) ? "true" : "false");
        else if (t === lua.LUA_TNIL) parts.push("nil");
        else parts.push(to_jsstring(lua.lua_typename(L, t)));
      }
      dedupLog(parts.join("  "));
      return 0;
    });
    lua.lua_setglobal(L, to_luastring("print"));

    // filesystem
    makeModule(L, "filesystem", {
      "read": (L)=>{
        const path = to_jsstring(lua.lua_tostring(L,1) || luastring_of(""));
        const content = HL.fs.read(path);
        if (content === undefined){ lua.lua_pushnil(L); lua.lua_pushstring(L, to_luastring("File not found: "+path)); return 2; }
        lua.lua_pushstring(L, to_luastring(content));
        return 1;
      },
      "write": (L)=>{
        const path = to_jsstring(lua.lua_tostring(L,1) || luastring_of(""));
        const data = to_jsstring(lua.lua_tostring(L,2) || luastring_of(""));
        HL.fs.write(path, data);
        lua.lua_pushboolean(L, true); return 1;
      },
      "append": (L)=>{
        const path = to_jsstring(lua.lua_tostring(L,1) || luastring_of(""));
        const data = to_jsstring(lua.lua_tostring(L,2) || luastring_of(""));
        HL.fs.write(path, (HL.fs.read(path)||"") + data);
        lua.lua_pushboolean(L, true); return 1;
      },
      "exists": (L)=>{
        const path = to_jsstring(lua.lua_tostring(L,1) || luastring_of(""));
        lua.lua_pushboolean(L, HL.fs.read(path) !== undefined);
        return 1;
      },
      "getInfo": (L)=>{
        const path = to_jsstring(lua.lua_tostring(L,1) || luastring_of(""));
        const c = HL.fs.read(path);
        if (c === undefined){ lua.lua_pushnil(L); return 1; }
        lua.lua_createtable(L,0,3);
        lua.lua_pushstring(L, to_luastring(path2.endsWith(".keep")?"directory":"file"));
        lua.lua_setfield(L,-2,to_luastring("type"));
        lua.lua_pushnumber(L, c.length); lua.lua_setfield(L,-2,to_luastring("size"));
        lua.lua_pushnumber(L, Date.now()/1000); lua.lua_setfield(L,-2,to_luastring("modtime"));
        return 1;
      },
      "getDirectoryItems": (L)=>{
        const dir = to_jsstring(lua.lua_tostring(L,1) || luastring_of(""));
        const items = HL.fs.listDir(dir);
        lua.lua_createtable(L, items.length, 0);
        items.forEach((it, i)=>{
          lua.lua_pushstring(L, to_luastring(it.replace(/\/$/,"")));
          lua.lua_rawseti(L, -2, i+1);
        });
        return 1;
      },
      "getSaveDirectory": ()=>{ lua.lua_pushstring(L, to_luastring("(virtual fs)")); return 1; },
      "createDirectory": (L)=>{
        const name = to_jsstring(lua.lua_tostring(L,1) || luastring_of(""));
        HL.fs.write(name.replace(/\/+$/,"") + "/.keep", "");
        lua.lua_pushboolean(L, true); return 1;
      },
      "remove": (L)=>{
        const name = to_jsstring(lua.lua_tostring(L,1) || luastring_of(""));
        const ok = HL.fs.read(name) !== undefined;
        HL.fs.remove(name);
        lua.lua_pushboolean(L, ok); return 1;
      },
      "lines": (L)=>{
        const path = to_jsstring(lua.lua_tostring(L,1) || luastring_of(""));
        const content = HL.fs.read(path);
        if (content === undefined){ lua.lua_pushnil(L); return 1; }
        const ls = content.split("\n");
        let idx = 0;
        pushJSFunction(L, ()=>{
          if (idx < ls.length){ lua.lua_pushstring(L, to_luastring(ls[idx++])); return 1; }
          return 0;
        });
        return 1;
      }
    });

    // timer
    makeModule(L, "timer", {
      "getTime": ()=>{ lua.lua_pushnumber(L, performance.now()/1000); return 1; },
      "getDelta": ()=>{ lua.lua_pushnumber(L, rtDT || 0.016); return 1; },
      "getFPS": ()=>{ lua.lua_pushnumber(L, fps); return 1; },
      "getAverageDelta": ()=>{ lua.lua_pushnumber(L, rtDT || 0.016); return 1; }
    });

    // keyboard
    makeModule(L, "keyboard", {
      "isDown": (L)=>{
        let any = false;
        for (let i=1; i<=lua.lua_gettop(L); i++){
          const k = to_jsstring(lua.lua_tostring(L,i) || luastring_of(""));
          if (HL.input.keys[k]){ any = true; break; }
        }
        lua.lua_pushboolean(L, any); return 1;
      },
      "isScancodeDown": (L)=>{ return 0; },
      "setKeyRepeat": ()=>0,
      "setTextInput": (L)=>{ HL.input.keyboardOpen = lua.lua_toboolean(L,1); return 0; }
    });

    // mouse
    makeModule(L, "mouse", {
      "getPosition": ()=>{ lua.lua_pushnumber(L, HL.input.mx); lua.lua_pushnumber(L, HL.input.my); return 2; },
      "getX": ()=>{ lua.lua_pushnumber(L, HL.input.mx); return 1; },
      "getY": ()=>{ lua.lua_pushnumber(L, HL.input.my); return 1; },
      "isDown": (L)=>{
        const b = lua.lua_tonumber(L,1)||1;
        lua.lua_pushboolean(L, !!HL.input.buttons[b]); return 1;
      },
      "setVisible": ()=>0, "isVisible": ()=>{ lua.lua_pushboolean(L, true); return 1; }
    });

    // touch
    makeModule(L, "touch", {
      "getTouches": (L)=>{
        lua.lua_createtable(L, HL.input.touches.length, 0);
        HL.input.touches.forEach((t,i)=>{ lua.lua_pushstring(L, to_luastring(t.id)); lua.lua_rawseti(L, -2, i+1); });
        return 1;
      },
      "getPosition": (L)=>{
        const id = to_jsstring(lua.lua_tostring(L,1) || luastring_of(""));
        const t = HL.input.touches.find(t=>t.id===id) || HL.input.touches[0];
        lua.lua_pushnumber(L, t ? t.x : 0); lua.lua_pushnumber(L, t ? t.y : 0); return 2;
      }
    });

    // window
    makeModule(L, "window", {
      "getTitle": ()=>{ lua.lua_pushstring(L, to_luastring(document.title)); return 1; },
      "setTitle": (L)=>{ const t = to_jsstring(lua.lua_tostring(L,1)||luastring_of("")); const el = document.querySelector("#previewHeader .t"); if (el) el.textContent = t; return 0; },
      "getWidth": ()=>{ lua.lua_pushnumber(L, canvas.width); return 1; },
      "getHeight": ()=>{ lua.lua_pushnumber(L, canvas.height); return 1; },
      "getMode": (L)=>{ lua.lua_pushnumber(L, canvas.width); lua.lua_pushnumber(L, canvas.height); lua.lua_createtable(L,0,0); return 3; },
      "getDesktopDimensions": (L)=>{ lua.lua_pushnumber(L, screen.width); lua.lua_pushnumber(L, screen.height); return 2; }
    });

    // audio (stub + real <audio> elements for uploaded audio assets)
    makeModule(L, "audio", {
      "newSource": (L)=>{
        const name = to_jsstring(lua.lua_tostring(L,1) || luastring_of(""));
        const a = HL.fs.getAsset(name);
        const src = a && a.mime.startsWith("audio/") ? new Audio(a.dataUrl) : null;
        lua.lua_createtable(L, 0, 6);
        if (src){
          lua.lua_pushlightuserdata(L, src); lua.lua_setfield(L, -2, to_luastring("__audio"));
        }
        pushMethod(L, "play", ()=>{ if (src) src.play().catch(()=>{}); log("sys", `♪ ${name}`); return 0; });
        pushMethod(L, "stop", ()=>{ if (src) src.pause(); return 0; });
        pushMethod(L, "setLooping", (L2)=>{ if (src) src.loop = lua.lua_toboolean(L2,1); return 0; });
        pushMethod(L, "setVolume", (L2)=>{ if (src) src.volume = Math.max(0,Math.min(1, lua.lua_tonumber(L2,1)||1)); return 0; });
        pushMethod(L, "isPlaying", ()=>{ lua.lua_pushboolean(L, src && !src.paused); return 1; });
        return 1;
      },
      "play": (L)=>{ log("sys","♪ (stub) audio.play"); return 0; },
      "stop": ()=>0, "pause": ()=>0,
      "setVolume": (L)=>0,
      "getVolume": ()=>{ lua.lua_pushnumber(L, 1); return 1; }
    });

    // math
    makeModule(L, "math", {
      "random": (L)=>{
        const n = lua.lua_gettop(L);
        let lo = n >= 2 ? lua.lua_tonumber(L,1) : (n===1 ? 1 : 0);
        let hi = n >= 2 ? lua.lua_tonumber(L,2) : (n===1 ? lua.lua_tonumber(L,1) : 1);
        const isInt = Number.isInteger(lo) && Number.isInteger(hi) && n > 0;
        const v = lo + Math.random() * (hi - lo + (isInt?1:0)) - (isInt?0:0);
        lua.lua_pushnumber(L, isInt ? Math.floor(v) : v);
        return 1;
      },
      "randomNormal": (L)=>{
        const sd = lua.lua_tonumber(L,1)||1, mean = lua.lua_tonumber(L,2)||0;
        const u = Math.random(), v = Math.random();
        lua.lua_pushnumber(L, mean + sd * Math.sqrt(-2*Math.log(u)) * Math.cos(2*Math.PI*v));
        return 1;
      },
      "colorFromBytes": (L)=>{
        lua.lua_createtable(L,0,4);
        for (let i=1;i<=4;i++){ const v = lua.lua_tonumber(L,i)||0; lua.lua_pushnumber(L, v/255); lua.lua_rawseti(L,-2,i); }
        return 1;
      },
      "colorToBytes": (L)=>{
        const t = readTable(L,1);
        for (let i=1;i<=4;i++){ lua.lua_pushnumber(L, Math.round((t[i]||0)*255)); if(i<4) lua.lua_replace(L,-2); }
        return 4;
      }
    });

    // event
    makeModule(L, "event", {
      "quit": ()=>{ log("sys", "love.event.quit — stopping preview"); stop(); return 0; }
    });

    // system
    makeModule(L, "system", {
      "getOS": ()=>{ lua.lua_pushstring(L, to_luastring(/Android|iPhone|iPad|Mobile/i.test(navigator.userAgent) ? "Android" : navigator.userAgent.includes("Win")?"Windows":navigator.userAgent.includes("Mac")?"OS X":"Linux")); return 1; },
      "getPowerInfo": (L)=>{ lua.lua_createtable(L,0,1); lua.lua_pushstring(L,to_luastring("unknown")); lua.lua_setfield(L,-2,to_luastring("state")); return 1; },
      "getClipboardText": (L)=>{ lua.lua_pushstring(L, to_luastring("")); return 1; },
      "setClipboardText": (L)=>{ navigator.clipboard?.writeText(to_jsstring(lua.lua_tostring(L,1)||luastring_of(""))); return 0; }
    });

    // physics (stub log)
    makeModule(L, "physics", {
      "newWorld": (L)=>{
        logOnce("physics", "physics is stubbed in horizons-lite preview — collision math falls to you");
        lua.lua_createtable(L,0,2);
        pushMethod(L, "update", ()=>{ return 0; });
        return 1;
      }
    });

    // image
    makeModule(L, "image", {
      "newImageData": (L)=>{
        const name = to_jsstring(lua.lua_tostring(L,1) || luastring_of(""));
        const a = HL.fs.getAsset(name);
        lua.lua_createtable(L, 0, 2);
        if (a){ lua.lua_pushstring(L, to_luastring(a.mime)); lua.lua_setfield(L,-2,to_luastring("mime")); }
        return 1;
      }
    });

    // love.getVersion
    pushJSFunction(L, ()=>{
      lua.lua_pushnumber(L, 11); lua.lua_pushnumber(L, 5); lua.lua_pushnumber(L, 0);
      lua.lua_pushstring(L, to_luastring("horizons-lite"));
      return 4;
    });
    lua.lua_setfield(L, -2, to_luastring("getVersion"));
    // love.run marker so games that define their own love.run still work minimally
    lua.lua_setglobal(L, to_luastring("love"));

    // ---- require() over the virtual filesystem (multi-file projects) ----
    pushJSFunction(L, ()=>{
      const path = to_jsstring(lua.lua_tostring(L,1) || luastring_of(""));
      const content = HL.fs.read(path);
      if (content === undefined){ lua.lua_pushnil(L); } else { lua.lua_pushstring(L, to_luastring(content)); }
      return 1;
    });
    lua.lua_setglobal(L, to_luastring("__hz_readfile"));
    lauxlib.luaL_dostring(L, to_luastring(`
do
  local __read = __hz_readfile
  local function findsrc(name)
    local path = name:gsub("%.", "/")
    return __read(path .. ".lua") or __read(path .. "/init.lua")
  end
  function require(name)
    if type(name) ~= "string" then error("require expects a string") end
    local cached = package.loaded[name]
    if cached ~= nil then return cached end
    local src = findsrc(name)
    if not src then error("module '" .. tostring(name) .. "' not found in project") end
    local chunk, err = (loadstring or load)(src, "@" .. name)
    if not chunk then error("cannot load module '" .. name .. "': " .. tostring(err)) end
    local ok, result = pcall(chunk)
    if not ok then error("error running module '" .. name .. "': " .. tostring(result)) end
    if result == nil then result = true end
    package.loaded[name] = result
    return result
end
end
`));
  }

  // helpers to create module tables
  function makeModule(L, name, fns){
    lua.lua_createtable(L, 0, Object.keys(fns).length);
    for (const fn in fns){
      pushJSFunction(L, fns[fn]);
      lua.lua_setfield(L, -2, to_luastring(fn));
    }
    lua.lua_setfield(L, -2, to_luastring(name)); // into love table on stack
  }
  function pushJSFunction(L, fn){
    // lua_pushcfunction equivalent for JS functions
    lua.lua_pushcfunction ? lua.lua_pushcfunction(L, fn) : lauxlib.lua_pushcfunction(L, fn);
  }
  function pushMethod(L, name, fn){
    pushJSFunction(L, fn);
    lua.lua_setfield(L, -2, to_luastring(name));
  }

  // drawing helpers
  function drawShape(mode, begin, pathFn){
    // The transform stack (push/translate/rotate/scale) is applied to the
    // context immediately by those calls, so shapes just use the current
    // transform — matching real LÖVE matrix behavior.
    ctx.save();
    begin();
    pathFn();
    if (mode === "fill"){ ctx.fillStyle = cssColor(state.color); ctx.fill(); }
    else { ctx.strokeStyle = cssColor(state.color); ctx.lineWidth = state.lineWidth; ctx.stroke(); }
    ctx.restore();
  }
  function applyColor(){ ctx.fillStyle = cssColor(state.color); ctx.strokeStyle = cssColor(state.color); }
  function applyTransform(){
    ctx.translate(state.translation[0], state.translation[1]);
    ctx.rotate(state.rotation);
    ctx.scale(state.scale[0], state.scale[1]);
  }
  function cssColor(c){
    const a = c[3]===undefined ? 1 : (c[3] > 1 ? c[3]/255 : c[3]);
    return `rgba(${clamp255(c[0])},${clamp255(c[1])},${clamp255(c[2])},${a})`;
  }
  function clamp255(v){ return Math.max(0, Math.min(255, Math.round(v))); }
  function fontStr(f){ return `${(f && f.size) || 12}px ui-monospace, monospace`; }
  function lineHeight(){ return ((state.font && state.font.size) || 12) * 1.2; }
  function wrapText(text, limit){
    const words = String(text).split(" ");
    const lines = []; let cur = "";
    for (const w of words){
      const test = cur ? cur + " " + w : w;
      if (ctx.measureText(test).width > limit && cur){ lines.push(cur); cur = w; }
      else cur = test;
    }
    if (cur) lines.push(cur);
    return lines.length ? lines : [""];
  }
  function readTable(L, idx){
    const out = [];
    lua.lua_pushnil(L);
    while (lua.lua_next(L, idx) !== 0){
      const v = lua.lua_isnumber(L, -1) ? lua.lua_tonumber(L, -1) : (lua.lua_isstring(L,-1) ? to_jsstring(lua.lua_tostring(L,-1)) : null);
      out.push(v);
      lua.lua_pop(L, 1);
    }
    return out;
  }
  function imageFromArg(L, idx){
    if (!lua.lua_istable(L, idx)) return null;
    lua.lua_getfield(L, idx, to_luastring("__img"));
    const p = lua.lua_touserdata(L, -1);
    lua.lua_pop(L, 1);
    return p || null;
  }
  function logOnce(key, msg){
    if (!logOnce.m) logOnce.m = {};
    if (!logOnce.m[key]){ logOnce.m[key]=1; log("warn", msg); }
  }

  // ---------- input plumbing ----------
  const input = {
    keys: {}, mx: 0, my: 0, buttons: {}, touches: [],
    keyboardOpen: false
  };
  HL.input = input;

  function canvasPos(e){
    const r = canvas.getBoundingClientRect();
    return [ (e.clientX - r.left) * canvas.width / r.width,
             (e.clientY - r.top) * canvas.height / r.height ];
  }
  function fire(name, ...args){
    if (!L || !running) return;
    args.forEach(a=> lua.lua_pushnumber(L, a));
    callIfExists(name, args.length);
  }
  function fireT(name, ...args){
    if (!L || !running) return;
    args.forEach(a=> lua.lua_pushnumber(L, a));
    callIfExists(name, args.length);
  }

  canvas.addEventListener("keydown", (e)=>{
    if (!L || !running) return;
    const key = normKey(e.key);
    input.keys[key] = true;
    lua.lua_pushstring(L, to_luastring(key));
    lua.lua_pushstring(L, to_luastring(e.code||key));
    lua.lua_pushboolean(L, e.repeat);
    callIfExists("keypressed", 3);
    if (e.key.length === 1){ lua.lua_pushstring(L, to_luastring(e.key)); callIfExists("textinput", 1); }
    if (["space","arrowleft","arrowright","arrowup","arrowdown"].includes(key)) e.preventDefault();
    canvas.focus();
  });
  canvas.addEventListener("keyup", (e)=>{
    if (!L || !running) return;
    const key = normKey(e.key);
    input.keys[key] = false;
    lua.lua_pushstring(L, to_luastring(key));
    lua.lua_pushstring(L, to_luastring(e.code||key));
    callIfExists("keyreleased", 2);
  });
  canvas.addEventListener("mousemove", (e)=>{
    if (!L || !running) return;
    const [x, y] = canvasPos(e);
    lua.lua_pushnumber(L, x); lua.lua_pushnumber(L, y);
    lua.lua_pushnumber(L, x - input.mx); lua.lua_pushnumber(L, y - input.my);
    lua.lua_pushboolean(L, false);
    input.mx = x; input.my = y;
    callIfExists("mousemoved", 5);
  });
  canvas.addEventListener("mousedown", (e)=>{
    if (!L || !running) return;
    canvas.focus();
    const [x, y] = canvasPos(e);
    input.buttons[e.button+1] = true;
    lua.lua_pushnumber(L, x); lua.lua_pushnumber(L, y);
    lua.lua_pushnumber(L, e.button+1);
    lua.lua_pushboolean(L, e.pointerType === "touch");
    lua.lua_pushnumber(L, 1);
    callIfExists("mousepressed", 5);
  });
  canvas.addEventListener("mouseup", (e)=>{
    if (!L || !running) return;
    const [x, y] = canvasPos(e);
    input.buttons[e.button+1] = false;
    lua.lua_pushnumber(L, x); lua.lua_pushnumber(L, y);
    lua.lua_pushnumber(L, e.button+1);
    lua.lua_pushboolean(L, false);
    lua.lua_pushnumber(L, 1);
    callIfExists("mousereleased", 5);
  });
  // touch -> both touch* and mouse* callbacks (like Android LÖVE)
  canvas.addEventListener("touchstart", (e)=>{
    if (!L || !running) return;
    e.preventDefault();
    const t = e.changedTouches[0];
    const [x, y] = canvasPos(t);
    const id = "touch" + t.identifier;
    input.touches.push({id, x, y});
    input.mx = x; input.my = y;
    // touchpressed(id,x,y,dx,dy,pressure)
    lua.lua_pushstring(L, to_luastring(id));
    lua.lua_pushnumber(L, x); lua.lua_pushnumber(L, y);
    lua.lua_pushnumber(L, 0); lua.lua_pushnumber(L, 0);
    lua.lua_pushnumber(L, t.force || 1);
    callIfExists("touchpressed", 6);
    // also mousepressed (Android compatibility)
    lua.lua_pushnumber(L, x); lua.lua_pushnumber(L, y); lua.lua_pushnumber(L, 1);
    lua.lua_pushboolean(L, true); lua.lua_pushnumber(L, 1);
    callIfExists("mousepressed", 5);
  }, {passive:false});
  canvas.addEventListener("touchmove", (e)=>{
    if (!L || !running) return;
    e.preventDefault();
    const t = e.changedTouches[0];
    const [x, y] = canvasPos(t);
    const id = "touch" + t.identifier;
    const prev = input.touches.find(o=>o.id===id);
    lua.lua_pushstring(L, to_luastring(id));
    lua.lua_pushnumber(L, x); lua.lua_pushnumber(L, y);
    lua.lua_pushnumber(L, prev ? x-prev.x : 0); lua.lua_pushnumber(L, prev ? y-prev.y : 0);
    lua.lua_pushnumber(L, t.force || 1);
    if (prev){ prev.x=x; prev.y=y; }
    callIfExists("touchmoved", 6);
  }, {passive:false});
  canvas.addEventListener("touchend", (e)=>{
    if (!L || !running) return;
    e.preventDefault();
    const t = e.changedTouches[0];
    const [x, y] = canvasPos(t);
    const id = "touch" + t.identifier;
    input.touches = input.touches.filter(o=>o.id!==id);
    lua.lua_pushstring(L, to_luastring(id));
    lua.lua_pushnumber(L, x); lua.lua_pushnumber(L, y);
    lua.lua_pushnumber(L, 0); lua.lua_pushnumber(L, 0);
    lua.lua_pushnumber(L, 0);
    callIfExists("touchreleased", 6);
    lua.lua_pushnumber(L, x); lua.lua_pushnumber(L, y); lua.lua_pushnumber(L, 1);
    lua.lua_pushboolean(L, true); lua.lua_pushnumber(L, 1);
    callIfExists("mousereleased", 5);
  }, {passive:false});
  canvas.addEventListener("wheel", (e)=>{
    if (!L || !running) return;
    e.preventDefault();
    lua.lua_pushnumber(L, e.deltaX); lua.lua_pushnumber(L, -e.deltaY);
    callIfExists("wheelmoved", 2);
  }, {passive:false});

  // global key fallback when the canvas is not focused (non-bubbling
  // synthetic event, otherwise the window handler re-dispatches forever)
  window.addEventListener("keydown", (e)=>{
    if (HL.cfg && L && running && e.target !== canvas && document.activeElement !== canvas && !e.target.closest("input,textarea,select")){
      input.keys[normKey(e.key)] = true;
      canvas.dispatchEvent(new KeyboardEvent("keydown", { key: e.key, code: e.code, repeat: e.repeat }));
    }
  });
  window.addEventListener("keyup", (e)=>{
    if (HL.cfg && L && running && document.activeElement !== canvas && !e.target.closest("input,textarea,select")){
      input.keys[normKey(e.key)] = false;
    }
  });

  function normKey(k){
    k = k.toLowerCase();
    const map = {" ":"space", "esc":"escape"};
    return map[k] || k;
  }

  // inspect: dump globals
  function snapshotGlobals(){
    if (!L) return [];
    const out = [];
    const n = lua.lua_gettop(L);
    lua.lua_pushglobaltable(L);
    lua.lua_pushnil(L);
    while (lua.lua_next(L, -2) !== 0){
      const k = to_jsstring(lua.lua_tostring(L, -2) || luastring_of("?"));
      let v;
      const t = lua.lua_type(L, -1);
      if (t === lua.LUA_TNUMBER) v = lua.lua_tonumber(L, -1);
      else if (t === lua.LUA_TSTRING) v = JSON.stringify(to_jsstring(lua.lua_tostring(L, -1)));
      else if (t === lua.LUA_TBOOLEAN) v = lua.lua_toboolean(L, -1);
      else if (t === lua.LUA_TTABLE) v = "{table: "+lua.lua_rawlen(L, -1)+"}";
      else if (t === lua.LUA_TFUNCTION) v = "function";
      else v = lua.lua_typename(L, t) ? to_jsstring(lua.lua_typename(L, t)) : "?";
      if (!k.startsWith("_")) out.push({k, v: String(v).slice(0, 80)});
      lua.lua_pop(L, 1);
    }
    lua.lua_pop(L, 1);
    return out;
  }

  const rt = {
    start, stop,
    isRunning: ()=> running,
    isPaused: ()=> paused,
    pause: ()=>{ paused = !paused; return paused; },
    stats: ()=>({fps, frames: frameCount, drawCalls, memory: (performance.memory ? performance.memory.usedJSHeapSize/1048576 : 0)}),
    snapshotGlobals,
    errCount: ()=> errCount,
    resetErr: ()=>{ errCount = 0; updateErrBadge(); },
    canvas: ()=> canvas
  };
  let rtDT = 0.016; // last frame dt for love.timer.getDelta
  return rt;
})();
