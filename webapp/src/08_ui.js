/* ================= horizons-lite: app shell, tabs, settings, guide ================= */
"use strict";

HL.cfg = {
  fontSize: 14, tabWidth: 4, autocomplete: true, autopair: true, symkeys: true,
  theme: "dark", fps: 60, canvasW: 800, canvasH: 600, printToConsole: false,
  autosave: true, aiProvider: "gemini", aiMode: "talk", aiLethal: false,
  aiBuildModel: "", keys: {}
};
(function loadCfg(){
  try{
    const s = localStorage.getItem("horizons-lite.cfg.v1");
    if (s) Object.assign(HL.cfg, JSON.parse(s));
  }catch(e){}
})();

HL.ui = (function(){
  const $ = (id)=> document.getElementById(id);
  let openTabs = [];  // {path}
  let activeTab = null;

  function saveCfg(){ try{ localStorage.setItem("horizons-lite.cfg.v1", JSON.stringify(HL.cfg)); }catch(e){} }
  function toast(t){
    const el = $("toast");
    el.textContent = t; el.style.display = "block";
    clearTimeout(toast._t); toast._t = setTimeout(()=> el.style.display = "none", 2600);
  }
  function log(kind, text){
    const p = $("panel-console");
    const d = new Date();
    const ts = `${String(d.getHours()).padStart(2,"0")}:${String(d.getMinutes()).padStart(2,"0")}:${String(d.getSeconds()).padStart(2,"0")}`;
    const line = document.createElement("div");
    line.className = `logline ${kind}`;
    line.innerHTML = `<span class="ts">${ts}</span><span>${String(text).replace(/&/g,"&amp;").replace(/</g,"&lt;").replace(/</g,"&lt;")}</span>`;
    p.appendChild(line);
    p.scrollTop = p.scrollHeight;
    // cap lines
    while (p.children.length > 400) p.removeChild(p.firstChild);
    if (kind === "err" || kind === "warn") updateErrBadge(HL.runtime.errCount());
  }
  function updateErrBadge(n){
    const b = $("errBadge");
    if (n > 0){ b.style.display = "inline-block"; b.textContent = n; }
    else b.style.display = "none";
  }
  function updateStats(){
    const s = HL.runtime.stats();
    const g = $("debugGrid");
    g.innerHTML = `
      <div class="stat"><div class="k">FPS</div><div class="v">${s.fps||"–"}</div></div>
      <div class="stat"><div class="k">frame time</div><div class="v">${s.fps ? (1000/s.fps).toFixed(1) : "–"} <small>ms</small></div></div>
      <div class="stat"><div class="k">draw calls</div><div class="v">${s.drawCalls}</div></div>
      <div class="stat"><div class="k">frames</div><div class="v">${s.frames}</div></div>
      <div class="stat"><div class="k">canvas</div><div class="v">${$("game").width}×${$("game").height}</div></div>
      <div class="stat"><div class="k">JS heap</div><div class="v">${s.memory ? s.memory.toFixed(1)+" MB" : "n/a"}</div></div>
      <div class="stat"><div class="k">runtime</div><div class="v">${HL.runtime.isRunning() ? "running" : "stopped"}</div></div>`;
    // inspect panel
    const insp = $("inspectGrid");
    const gl = HL.runtime.snapshotGlobals();
    insp.innerHTML = gl.length ? gl.map(x=>`<div class="cell"><div class="k">${x.k}</div><div class="v">${x.v}</div></div>`).join("") : `<div style="color:var(--muted);padding:10px">run the game to see its globals</div>`;
  }

  // ---------- tabs ----------
  function openFile(path){
    if (HL.fs.read(path) === undefined){ toast(`no file: ${path}`); return; }
    const tree = HL.fs.getTree();
    tree.open = path; HL.fs.save();
    if (!openTabs.find(t=>t.path===path)) openTabs.push({path});
    activeTab = path;
    renderTabs();
    HL.editor.setValue(HL.fs.read(path));
    $("edPath").textContent = path;
    HL.fsui.render();
  }
  function closeTab(path){
    const i = openTabs.findIndex(t=>t.path===path);
    if (i < 0) return;
    openTabs.splice(i,1);
    if (activeTab === path){
      const next = openTabs[Math.max(0,i-1)];
      if (next) openFile(next.path);
      else { activeTab = null; HL.editor.setValue(""); $("edPath").textContent = "(no file)"; }
    }
    renderTabs();
  }
  function renderTabs(){
    const el = $("tabs");
    el.innerHTML = openTabs.map(t=>{
      const dirty = t.dirty ? `<span class="dirty"></span>` : "";
      return `<div class="tab ${t.path===activeTab?"active":""}" data-path="${t.path}">${dirty}<span>${t.path.split("/").pop()}</span><span class="x" data-x="${t.path}">✕</span></div>`;
    }).join("");
    el.querySelectorAll(".tab").forEach(n=>{
      n.addEventListener("click", (e)=>{
        if (e.target.dataset.x){ closeTab(e.target.dataset.x); return; }
        openFile(n.dataset.path);
      });
    });
  }
  function tabDirty(d){
    const t = openTabs.find(t=>t.path===activeTab);
    if (t){ t.dirty = d; renderTabs(); }
    if (HL.cfg.autosave) saveActive();
  }
  function saveActive(){
    if (!activeTab) return;
    HL.fs.write(activeTab, HL.editor.getValue());
    const t = openTabs.find(t=>t.path===activeTab);
    if (t){ t.dirty = false; renderTabs(); }
    HL.fsui.render();
  }

  // ---------- network status ----------
  function netCheck(){
    const dot = $("netDot"), label = $("netLabel");
    const on = navigator.onLine;
    dot.className = on ? "on" : "off";
    label.textContent = on ? "online" : "offline";
    if (!on) log("warn", "network offline — AI calls disabled (local Ollama still fine)");
  }

  // ---------- settings ----------
  function applySettingsUI(){
    $("setFontSize").value = HL.cfg.fontSize; $("fontSizeVal").textContent = HL.cfg.fontSize+"px";
    $("setTabWidth").value = HL.cfg.tabWidth; $("tabWidthVal").textContent = HL.cfg.tabWidth;
    $("setAutocomplete").checked = HL.cfg.autocomplete;
    $("setAutopair").checked = HL.cfg.autopair;
    $("setSymkeys").checked = HL.cfg.symkeys;
    $("setTheme").value = HL.cfg.theme;
    $("setFPS").value = HL.cfg.fps;
    $("setCanvas").value = `${HL.cfg.canvasW}x${HL.cfg.canvasH}`;
    $("setPrint").checked = HL.cfg.printToConsole;
    $("setAutosave").checked = HL.cfg.autosave;
    $("setAIProvider").innerHTML = HL.PROVIDERS.map(p=>`<option value="${p.id}">${p.name}</option>`).join("");
    $("setAIProvider").value = HL.cfg.aiProvider;
    $("setAIMode").value = HL.cfg.aiMode;
    $("setAILethal").checked = HL.cfg.aiLethal;
    $("setAIBuildModel").value = HL.cfg.aiBuildModel;
    document.documentElement.dataset.theme = HL.cfg.theme;
    applyFont();
  }
  function applyFont(){
    const size = HL.cfg.fontSize;
    const css = `#srcArea,#hlPre,#hlPre code{font-size:${size}px}`;
    let st = document.getElementById("dynamicStyle");
    if (!st){ st = document.createElement("style"); st.id = "dynamicStyle"; document.head.appendChild(st); }
    st.textContent = css;
  }
  function bindSettings(){
    $("setFontSize").oninput = e=>{ HL.cfg.fontSize = +e.target.value; $("fontSizeVal").textContent = e.target.value+"px"; applyFont(); saveCfg(); };
    $("setTabWidth").oninput = e=>{ HL.cfg.tabWidth = +e.target.value; $("tabWidthVal").textContent = e.target.value; saveCfg(); };
    $("setAutocomplete").onchange = e=>{ HL.cfg.autocomplete = e.target.checked; saveCfg(); };
    $("setAutopair").onchange = e=>{ HL.cfg.autopair = e.target.checked; saveCfg(); };
    $("setSymkeys").onchange = e=>{ HL.cfg.symkeys = e.target.checked; renderSymkeys(); saveCfg(); };
    $("setTheme").onchange = e=>{ HL.cfg.theme = e.target.value; document.documentElement.dataset.theme = HL.cfg.theme; saveCfg(); };
    $("setFPS").oninput = e=>{ HL.cfg.fps = +e.target.value; saveCfg(); };
    $("setCanvas").onchange = e=>{
      const [w,h] = e.target.value.split("x");
      HL.cfg.canvasW = +w; HL.cfg.canvasH = +h; saveCfg();
      const g = $("game"); g.width = w; g.height = h;
      toast(`canvas set to ${w}×${h} (applies on next Run)`);
    };
    $("setPrint").onchange = e=>{ HL.cfg.printToConsole = e.target.checked; saveCfg(); };
    $("setAutosave").onchange = e=>{ HL.cfg.autosave = e.target.checked; saveCfg(); };
    $("setAIProvider").onchange = e=>{ HL.cfg.aiProvider = e.target.value; saveCfg(); };
    $("setAIMode").onchange = e=>{ HL.cfg.aiMode = e.target.value; saveCfg(); };
    $("setAILethal").onchange = e=>{ HL.cfg.aiLethal = e.target.checked; saveCfg(); };
    $("setAIBuildModel").oninput = e=>{ HL.cfg.aiBuildModel = e.target.value; saveCfg(); };
    $("openAIKeysBtn").onclick = ()=>{ openModal("aiModal"); HL.ai.updateKeyCount(); };
    $("exportProjectBtn").onclick = ()=>{
      const blob = HL.fs.exportBlob();
      const a = document.createElement("a");
      a.href = URL.createObjectURL(blob);
      a.download = (HL.fs.getTree().name||"project") + ".love";
      a.click();
      log("sys", `exported ${(blob.size/1024).toFixed(1)} KB .love (rename .zip to inspect — runs on desktop LÖVE 11.5)`);
      toast("project exported as .love");
    };
    $("importProjectBtn").onclick = ()=>{
      const inp = $("hiddenFileInput");
      inp.accept = ".zip,.love,text/plain,.lua";
      inp.multiple = false;
      inp.onchange = async ()=>{
        const f = inp.files[0];
        if (!f) return;
        if (f.name.endsWith(".lua")){
          const txt = await f.text();
          HL.fs.write(f.name, txt);
          HL.fsui.render(); openFile(f.name);
          toast(`imported ${f.name}`);
          return;
        }
        // zip
        const buf = new Uint8Array(await f.arrayBuffer());
        const files = unzip(buf);
        let n = 0;
        for (const [name, data] of files){
          if (name.endsWith("/")) continue;
          const txt = new TextDecoder().decode(data);
          HL.fs.write(name.replace(/^\/+/,""), txt); n++;
        }
        HL.fsui.render();
        openFile(HL.fs.read("main.lua") !== undefined ? "main.lua" : Object.keys(HL.fs.getTree().files)[0]);
        toast(`imported ${n} files from ${f.name}`);
      };
      inp.click();
    };
    $("wipeBtn").onclick = ()=>{
      if (confirm("Wipe project, assets, keys and settings from this device?")){
        HL.fs.wipe();
        localStorage.removeItem("horizons-lite.cfg.v1");
        location.reload();
      }
    };
  }
  // tiny unzip (STORE + inflate via DecompressionStream)
  async function unzip(buf){
    const files = [];
    let i = 0;
    while (i < buf.length - 4){
      const sig = (buf[i] | buf[i+1]<<8 | buf[i+2]<<16 | buf[i+3]<<24) >>> 0;
      if (sig === 0x04034b50){
        const method = buf[i+8] | buf[i+9]<<8;
        const csize = buf[i+18] | buf[i+19]<<8 | buf[i+20]<<16 | buf[i+21]<<24;
        const nameLen = buf[i+26] | buf[i+27]<<8;
        const extraLen = buf[i+28] | buf[i+29]<<8;
        const name = new TextDecoder().decode(buf.slice(i+30, i+30+nameLen));
        const dataStart = i + 30 + nameLen + extraLen;
        let data = buf.slice(dataStart, dataStart + csize);
        if (method === 8 && "DecompressionStream" in window){
          try{
            const ds = new DecompressionStream("deflate-raw");
            const stream = new Blob([data]).stream().pipeThrough(ds);
            data = new Uint8Array(await new Response(stream).arrayBuffer());
          }catch(e){ /* skip */ }
        }
        if (!name.includes("__MACOSX")) files.push([name, data]);
        i = dataStart + csize;
      } else if (sig === 0x02014b50){
        i += 46 + (buf[i+28] | buf[i+29]<<8) + (buf[i+30] | buf[i+31]<<8);
      } else break;
    }
    return files;
  }

  // ---------- modals ----------
  function openModal(id){ $(id).classList.add("open"); }
  function closeModal(id){ $(id).classList.remove("open"); }
  document.querySelectorAll("[data-close]").forEach(b=>{
    b.addEventListener("click", ()=> closeModal(b.dataset.close));
  });
  document.querySelectorAll(".modal").forEach(m=>{
    m.addEventListener("click", (e)=>{ if (e.target === m) m.classList.remove("open"); });
  });

  // ---------- guide ----------
  function renderGuide(){
    const body = $("guideBody");
    const tabs = ["Guide", "API reference"];
    let tab = "guide";
    function draw(){
      if (tab === "guide"){
        body.innerHTML = `<div class="helpTabs">${tabs.map(t=>`<button class="${t===tab?"on":""}" data-t="${t}">${t}</button>`).join("")}</div>` +
          HL.GUIDE.map((s,i)=>`<h4>${i+1}. ${s.t}</h4>${s.b}`).join("");
      } else {
        let html = `<div class="helpTabs">${tabs.map(t=>`<button class="${t===tab?"on":""}" data-t="${t}">${t}</button>`).join("")}</div>`;
        html += `<div class="row"><input type="text" id="apiSearch" placeholder="search API…" style="flex:1"></div><div id="apiList"></div>`;
        body.innerHTML = html;
        const render = (q)=>{
          q = (q||"").toLowerCase();
          let out = "";
          // callbacks
          const cbs = Object.entries(HL.CALLBACKS).filter(([n,v])=>!q || n.includes(q) || v[0].desc.toLowerCase().includes(q));
          if (cbs.length){ out += `<h4>Callbacks</h4>`; out += cbs.map(([n,v])=>`<div class="apiitem"><span class="nm">${n}</span><span class="sig">${v[0].args}</span><span class="ds">${v[0].desc}</span></div>`).join(""); }
          for (const mod in HL.MODULES){
            const fns = Object.entries(HL.MODULES[mod]).filter(([n,v])=>!q || (mod+"."+n).includes(q) || v.desc.toLowerCase().includes(q));
            if (fns.length){
              out += `<h4>${mod}</h4>`;
              out += fns.map(([n,v])=>`<div class="apiitem"><span class="nm">${mod}.${n}</span><span class="sig">${v.sig}</span><span class="ds">${v.desc}</span></div>`).join("");
            }
          }
          $("apiList").innerHTML = out || `<p class="desc">nothing matches “${q}”</p>`;
        };
        render("");
        $("apiSearch").oninput = e=> render(e.target.value);
      }
      body.querySelectorAll(".helpTabs button").forEach(b=>{
        b.onclick = ()=>{ tab = b.dataset.t.toLowerCase().includes("api") ? "api" : "guide"; draw(); };
      });
    }
    draw();
  }

  // ---------- symbol keys ----------
  function renderSymkeys(){
    const el = $("symkeys");
    if (!HL.cfg.symkeys){ el.style.display = "none"; return; }
    el.style.display = "flex";
    const keys = ["(", ")", "{", "}", "[", "]", "=", "==", "~=", "<", ">", "<=", ">=", "+", "-", "*", "/", "%", "#", "..", ":", ";", ",", '"', "'", "_", "end", "then", "function", "local", "elseif"];
    el.innerHTML = keys.map(k=>`<button data-k="${k.includes('"')?"&quot;":k}">${k.replace(/</g,"&lt;")}</button>`).join("") + `<span class="hint">tap to insert at cursor</span>`;
    el.querySelectorAll("button").forEach(b=>{
      b.onclick = ()=>{ HL.editor.insert(b.dataset.k); };
    });
  }

  // ---------- splitters ----------
  function initSplitters(){
    const split = $("split"), sidebar = $("sidebar");
    let dragging = false;
    split.addEventListener("pointerdown", ()=>{ dragging = true; split.setPointerCapture(1); });
    window.addEventListener("pointerup", ()=> dragging = false);
    window.addEventListener("pointermove", (e)=>{
      if (!dragging) return;
      const rect = $("workspace").getBoundingClientRect();
      const w = Math.max(120, Math.min(rect.width - 200, e.clientX - rect.left));
      sidebar.style.width = w + "px";
    });
    // dock resize
    const dock = $("dock");
    let ddrag = false;
    dock.style.cursor = "ns-resize";
    dock.addEventListener("pointerdown", (e)=>{
      if (e.target.closest("#dockbar")) return;
      if (e.offsetY < 8){ ddrag = true; dock.setPointerCapture(1); }
    });
    window.addEventListener("pointermove", (e)=>{
      if (!ddrag) return;
      const h = Math.max(80, Math.min(window.innerHeight - 220, window.innerHeight - e.clientY));
      dock.style.height = h + "px";
    });
    window.addEventListener("pointerup", ()=> ddrag = false);
  }

  // ---------- keyboard shortcuts ----------
  function shortcuts(){
    window.addEventListener("keydown", (e)=>{
      if (e.target.closest("input,textarea,select") && e.key !== "F1") return;
      if ((e.ctrlKey||e.metaKey) && e.key === "Enter"){ e.preventDefault(); HL.runtime.start(); }
      if ((e.ctrlKey||e.metaKey) && e.key === "s"){ e.preventDefault(); saveActive(); toast("saved"); }
      if ((e.ctrlKey||e.metaKey) && e.key === "i"){ e.preventDefault(); openModal("aiModal"); }
      if (e.key === "F1"){ e.preventDefault(); openModal("guideModal"); }
    });
  }

  // ---------- boot ----------
  function boot(){
    HL.fs.load();
    applySettingsUI();
    bindSettings();
    renderSymkeys();
    initSplitters();
    shortcuts();
    netCheck();
    window.addEventListener("online", netCheck);
    window.addEventListener("offline", netCheck);
    HL.fsui.init();
    HL.fsui.render();

    // wire toolbar
    $("runBtn").onclick = ()=>{ saveActive(); HL.runtime.start(); };
    $("stopBtn").onclick = ()=>{ HL.runtime.stop(); log("sys","■ stopped"); };
    $("pauseBtn").onclick = ()=>{ const p = HL.runtime.pause(); $("pauseBtn").textContent = p ? "▶" : "⏸"; };
    $("restartBtn").onclick = ()=>{ saveActive(); HL.runtime.start(); };
    $("fullscreenBtn").onclick = ()=>{
      const pv = $("previewPane");
      if (document.fullscreenElement){ document.exitFullscreen(); }
      else pv.requestFullscreen ? pv.requestFullscreen() : toast("fullscreen not available");
    };
    $("saveBtn").onclick = ()=>{ saveActive(); toast("saved"); };
    $("addTabBtn").onclick = ()=>{ HL.fsui.init(); document.getElementById("mkfileBtn").click(); };
    $("settingsBtn").onclick = ()=>{ applySettingsUI(); openModal("settingsModal"); };
    $("guideBtn").onclick = ()=>{ renderGuide(); openModal("guideModal"); };
    $("aiBtn").onclick = ()=>{ openModal("aiModal"); };
    $("newProjectBtn").onclick = newProjectMenu;
    $("sidebarToggle").onclick = ()=> $("sidebar").classList.toggle("open");
    $("clearLogBtn").onclick = ()=>{ $("panel-console").innerHTML = ""; HL.runtime.resetErr(); };
    $("fmtBtn").onclick = reindentAll;
    $("searchBtn").onclick = ()=>{
      const q = prompt("find in file:");
      if (!q) return;
      const v = HL.editor.getValue();
      const i = v.indexOf(q);
      if (i < 0){ toast("not found"); return; }
      const ta = $("srcArea");
      ta.focus(); ta.selectionStart = i; ta.selectionEnd = i + q.length;
    };
    // dock tabs
    document.querySelectorAll(".dbtn").forEach(b=>{
      b.onclick = ()=>{
        document.querySelectorAll(".dbtn").forEach(x=>x.classList.remove("active"));
        b.classList.add("active");
        document.querySelectorAll(".dock-panel").forEach(p=>p.style.display="none");
        $(`panel-${b.dataset.panel}`).style.display = "block";
        updateStats();
      };
    });
    // editor autosave on blur
    $("srcArea").addEventListener("blur", ()=>{ if (HL.cfg.autosave) saveActive(); });

    // open default file
    const tree = HL.fs.getTree();
    openFile(tree.open && HL.fs.read(tree.open) !== undefined ? tree.open : "main.lua");

    // greeting
    log("sys", "horizons-lite — Lua 5.3 (Fengari) runtime ready. Project is saved in this browser (localStorage).");
    log("sys", "F1 = guide • Ctrl+Enter = run • Ctrl+S = save • Ctrl+I = AI");

    // hide splash
    $("splash").style.display = "none";
  }

  function newProjectMenu(){
    const templates = [
      ["blank", "blank — empty main.lua + conf.lua"],
      ["bounce", "sample — bouncing ball (default)"],
      ["pong", "game — Pong (keyboard/mouse, score)"],
      ["clicker", "game — clicker/tapper (touch-friendly)"],
      ["shooter", "game — space shooter (arcade)"],
      ["platformer", "starter — platformer skeleton (gravity, jump)"]
    ];
    let msg = "New project template:\n" + templates.map((t,i)=>`${i+1}. ${t[1]}`).join("\n") + "\n\nType 1-6:";
    const sel = prompt(msg, "1");
    if (!sel) return;
    const t = templates[parseInt(sel)-1];
    if (!t){ toast("unknown template"); return; }
    if (!confirm(`Replace current project with "${t[1]}"? (current files will be lost — export first if needed)`)) return;
    HL.fs.wipeProject(t[0]);
    HL.fsui.render();
    openFile("main.lua");
    log("sys", `new project from template: ${t[0]}`);
    toast(`project → ${t[0]}`);
  }

  function reindentAll(){
    const v = HL.editor.getValue();
    const lines = v.split("\n");
    let depth = 0;
    const out = lines.map(l=>{
      const trimmed = l.trim();
      const isEnd = /^(end\b|until\b|else\b|elseif\b|\}|\)|\])/.test(trimmed);
      const opens = (trimmed.match(/\b(function|if|then|for|do|while|repeat|else|elseif|begin)\b/g)||[]).length;
      const closes = (trimmed.match(/\bend\b|\buntil\b|\belse\b|\belseif\b/g)||[]).length;
      const braces = (trimmed.match(/[({\[]/g)||[]).length - (trimmed.match(/[)}\]]/g)||[]).length;
      const old = depth;
      if (isEnd) depth = Math.max(0, depth-1);
      const indented = " ".repeat(depth*HL.cfg.tabWidth) + trimmed;
      depth = Math.max(0, depth + (opens - closes) + braces - (isEnd?1:0) - (opens>0?0:0));
      // recompute properly: depth after line = depth before + net
      depth = Math.max(0, old + (opens - closes) + braces - (isEnd?1:0) - (/^(end|until|else|elseif)/.test(trimmed)&&opens===0?0:0));
      return indented;
    });
    HL.editor.setValue(out.join("\n"));
    toast("re-indented");
  }

  function setRunning(r){
    $("runBtn").disabled = false;
    $("runBtn").textContent = r ? "▶ running" : "▶ Run";
  }

  return {boot, log, toast, openFile, tabDirty, saveActive, updateStats, updateErrBadge,
          saveCfg, setRunning, openModal};
})();

// wipeProject template support
HL.fs.wipeProject = function(template){
  localStorage.removeItem("horizons-lite.project.v1");
  const t = HL.fs.blankProject();
  if (template && TPL[template]){
    const [files, open] = TPL[template]();
    t.files = files; t.open = open || "main.lua";
  }
  localStorage.setItem("horizons-lite.project.v1", JSON.stringify(t));
  HL.fs.load();
};
const TPL = {
  blank: ()=>[{ "main.lua": `-- my game\n\nfunction love.load()\nend\n\nfunction love.update(dt)\nend\n\nfunction love.draw()\n  love.graphics.print("hello", 10, 10)\nend\n`,
                 "conf.lua": `function love.conf(t)\n  t.window.title = "blank"\n  t.window.width = 800\n  t.window.height = 600\nend\n` }],
  bounce: null, // default blankProject already = bounce sample
  pong: ()=>{
    return [{ "main.lua": `-- Pong — horizons-lite template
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
  -- simple AI follows the ball
  if by < p2y + 40 then p2y = p2y - 300*dt end
  if by > p2y + 40 then p2y = p2y + 300*dt end
  p1y = math.max(0, math.min(H - padh, p1y))
  p2y = math.max(0, math.min(H - padh, p2y))

  bx, by = bx + bvx*dt, by + bvy*dt
  if by < 0 or by > H then bvy = -bvy end
  -- paddle collisions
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
`,
  "conf.lua": `function love.conf(t)\n  t.window.title = "Pong"\n  t.window.width = 800\n  t.window.height = 600\nend\n` }];
  },
  clicker: ()=>{
    return [{ "main.lua": `-- Clicker — touch & mouse friendly
coins, rate = 0, 0
clicks = 0
upgCost = 10

function love.load()
  font = love.graphics.newFont(26)
  bigfont = love.graphics.newFont(40)
end

function love.update(dt)
  coins = coins + rate * dt
end

function love.mousepressed(x, y, button, istouch)
  -- the big coin button
  if x > 300 and x < 500 and y > 200 and y < 400 then
    coins = coins + 1
    clicks = clicks + 1
  end
  -- upgrade button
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
`,
  "conf.lua": `function love.conf(t)\n  t.window.title = "Clicker"\n  t.window.width = 800\n  t.window.height = 600\nend\n` }];
  },
  shooter: ()=>{
    return [{ "main.lua": `-- Space shooter
function love.load()
  W, H = love.graphics.getWidth(), love.graphics.getHeight()
  ship = {x = W/2, y = H - 60, s = 300}
  bullets, enemies = {}, {}
  cooldown, spawnT, score, over = 0, 0, 0, false
end

function love.update(dt)
  if over then return end
  if love.keyboard.isDown("left") or love.keyboard.isDown("a") then ship.x = ship.x - ship.s*dt end
  if love.keyboard.isDown("right") or love.keyboard.isDown("d") then ship.x = ship.x + ship.s*dt end
  if love.mouse.isDown(1) and cooldown <= 0 then
    table.insert(bullets, {x = ship.x, y = ship.y - 20})
    cooldown = 0.25
  end
  cooldown = cooldown - dt
  spawnT = spawnT - dt
  if spawnT <= 0 then
    table.insert(enemies, {x = math.random(30, W-30), y = -20})
    spawnT = 0.8
  end
  for i=#bullets, 1, -1 do
    local b = bullets[i]
    b.y = b.y - 400*dt
    if b.y < -10 then table.remove(bullets, i) end
  end
  for i=#enemies, 1, -1 do
    local e = enemies[i]
    e.y = e.y + 120*dt
    if e.y > H + 20 then table.remove(enemies, i) end
    if math.abs(e.x - ship.x) < 30 and math.abs(e.y - ship.y) < 30 then over = true end
    for j=#bullets, 1, -1 do
      local b = bullets[j]
      if math.abs(e.x - b.x) < 20 and math.abs(e.y - b.y) < 20 then
        table.remove(bullets, j)
        table.remove(enemies, i)
        score = score + 10
        break
      end
    end
  end
end

function love.draw()
  love.graphics.setColor(255, 255, 255)
  love.graphics.print("score: " .. score, 10, 10)
  -- ship
  love.graphics.setColor(80, 200, 255)
  love.graphics.polygon("fill", ship.x, ship.y-20, ship.x-22, ship.y+20, ship.x+22, ship.y+20)
  -- bullets
  love.graphics.setColor(255, 255, 100)
  for _, b in ipairs(bullets) do
    love.graphics.rectangle("fill", b.x-2, b.y-8, 4, 12)
  end
  -- enemies
  love.graphics.setColor(255, 90, 90)
  for _, e in ipairs(enemies) do
    love.graphics.circle("fill", e.x, e.y, 14)
  end
  if over then
    love.graphics.setColor(255, 255, 255)
    love.graphics.print("GAME OVER — press R to restart", 260, H/2)
    if love.keyboard.isDown("r") then
      love.load()
    end
  end
end

function love.keypressed(key)
  if key == "r" then love.load() end
  if key == "escape" then love.event.quit() end
end
`,
  "conf.lua": `function love.conf(t)\n  t.window.title = "Shooter"\n  t.window.width = 800\n  t.window.height = 600\nend\n` }];
  },
  platformer: ()=>{
    return [{ "main.lua": `-- Platformer skeleton (arrow keys / WASD)
function love.load()
  W, H = love.graphics.getWidth(), love.graphics.getHeight()
  player = {x = 100, y = 0, w = 30, h = 40, vx = 0, vy = 0, onGround = false}
  gravity = 1800
  speed, jumpV = 380, -620
  -- ground + platforms: {x, y, w, h}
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
`,
  "conf.lua": `function love.conf(t)\n  t.window.title = "Platformer"\n  t.window.width = 800\n  t.window.height = 600\nend\n` }];
  }
};
TPL.bounce = TPL.blank; // default project IS the bounce sample? no: blankProject is the sample

// boot
window.addEventListener("DOMContentLoaded", ()=>{ HL.ui.boot(); HL.ai.init(); });
