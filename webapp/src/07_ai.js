/* ================= horizons-lite: AI BYOK assistant ================= */
"use strict";
/*  BYOK = bring your own key. Keys live ONLY in localStorage on this device;
    requests go straight from the browser to the provider you picked.
    Two modes: TALK (Q&A about LÖVE) and BUILD (agentic — can read/write
    project files and run the game; "full access" skips confirmations). */

HL.ai = (function(){
  let msgs = [];        // {role, content}
  let mode = "talk";    // talk | build
  let provider = "gemini";
  let lastPatch = null; // {path, content} from Build mode
  const MAXCTX = 12;

  const SYS_TALK = `You are the horizons-lite assistant, an expert on the LÖVE (love2d) 11.x framework and Lua 5.1/5.3. The user is a beginner-friendly developer working in a browser IDE. Answer with short, practical, complete code examples using the real LÖVE API (love.load/update/draw, love.graphics.*, love.filesystem.*). Format code in fenced \`\`\`lua blocks. Be concise.`;

  const SYS_BUILD = `You are horizons-lite Build mode: an autonomous game-building agent inside a browser LÖVE IDE. You have TOOLS. Always reply with EXACTLY ONE fenced code block of the form:
\`\`\`lua
-- FILE: main.lua
...complete file content...
\`\`\`
Rules: produce a COMPLETE runnable main.lua (and additional -- FILE: <path> blocks if the project needs more files such as conf.lua). Use only the preview-supported API: love.load/update/draw/keypressed/keyreleased/mousepressed/mousereleased/touchpressed/touchreleased, love.graphics (print, printf, setColor, setBackgroundColor, rectangle, circle, arc, line, polygon, points, newFont, setFont, draw for images uploaded as assets, push/pop/translate/rotate/scale/origin, setLineWidth, getWidth, getHeight), love.keyboard.isDown, love.mouse.getPosition/isDown, love.filesystem.read/write, love.timer.getFPS, love.math.random, love.event.quit, love.system.getOS. Images exist only if uploaded as assets — otherwise draw shapes. Physics/audio are stubs (log only). Canvas default 800x600. Games must be self-contained, fun, and 60fps-smooth using dt. No external files, no require of missing modules. Output ONLY the code block, no prose.`;

  function activeProvider(){ return HL.PROVIDERS.find(p=>p.id===provider) || HL.PROVIDERS[0]; }
  function modelId(){
    const sel = document.getElementById("aiModel");
    const custom = document.getElementById("aiModelCustom");
    if (custom && custom.style.display !== "none" && custom.value.trim()) return custom.value.trim();
    return sel ? sel.value : "";
  }
  function key(){
    const k = document.getElementById("aiKey").value.trim();
    const stored = HL.cfg.keys[provider] || "";
    return k || stored;
  }

  // ---------- UI ----------
  function init(){
    const sel = document.getElementById("aiProvider");
    sel.innerHTML = HL.PROVIDERS.map(p=>`<option value="${p.id}">${p.name}</option>`).join("");
    const modelSel = document.getElementById("aiModel");
    function fillModels(){
      const p = activeProvider();
      modelSel.innerHTML = p.models.map(m=>`<option value="${m.id}">${m.name}</option>`).join("");
      const custom = document.getElementById("aiModelCustom");
      custom.style.display = p.custom ? "block" : "none";
      custom.placeholder = "custom model id (optional)";
      document.getElementById("aiStatus").innerHTML = esc(p.doc);
      // restore key
      const k = HL.cfg.keys[provider];
      document.getElementById("aiKey").value = k ? k : "";
      updateProviderLabel();
    }
    sel.value = provider;
    sel.onchange = ()=>{ provider = sel.value; fillModels(); syncSettings(); };
    modelSel.onchange = syncSettings;
    document.getElementById("aiModelCustom").oninput = syncSettings;
    document.getElementById("aiKeySave").onclick = ()=>{
      const v = document.getElementById("aiKey").value.trim();
      HL.cfg.keys[provider] = v; HL.ui.saveCfg();
      HL.ui.toast(v ? "key saved locally (this device only)" : "key cleared");
      updateKeyCount();
    };
    fillModels();
    if (HL.cfg.aiProvider){ provider = HL.cfg.aiProvider; sel.value = provider; fillModels(); }
    if (HL.cfg.aiBuildModel) document.getElementById("aiModelCustom").value = HL.cfg.aiBuildModel;

    document.getElementById("aiSendBtn").onclick = send;
    document.getElementById("aiInput").addEventListener("keydown", e=>{
      if (e.key === "Enter" && !e.shiftKey){ e.preventDefault(); send(); }
    });
    document.getElementById("aiModeSwitch").onclick = toggleMode;
    document.getElementById("aiClearBtn").onclick = ()=>{ msgs = []; lastPatch = null; renderMsgs(); addMsg("system", "chat cleared"); };
    document.getElementById("aiApplyBtn").onclick = ()=>{
      if (!lastPatch) return;
      applyPatch(lastPatch, true);
      document.getElementById("aiApplyBtn").style.display = "none";
    };
    document.getElementById("aiLethal").checked = !!HL.cfg.aiLethal;
    document.getElementById("aiLethal").onchange = (e)=>{ HL.cfg.aiLethal = e.target.checked; HL.ui.saveCfg(); };
    setMode(HL.cfg.aiMode || "talk", true);
  }

  function setMode(m, silent){
    mode = m;
    const badge = document.getElementById("aiModeBadge");
    badge.textContent = m.toUpperCase();
    badge.style.background = m === "build" ? "var(--warn)" : "var(--accent)";
    document.getElementById("aiInput").placeholder = m === "build"
      ? "Describe the game to build — the agent writes the files and runs it…"
      : "Ask anything about LÖVE / Lua / your game…";
    if (!silent && msgs.length) addMsg("system", `mode → ${m}`);
    HL.cfg.aiMode = m; HL.ui.saveCfg();
  }
  function toggleMode(){ setMode(mode === "talk" ? "build" : "talk"); }

  function updateProviderLabel(){
    const p = activeProvider();
    document.getElementById("aiProviderLabel").textContent = p.name + (HL.cfg.keys[p.id] ? " • key ✓" : "");
  }
  function updateKeyCount(){
    const n = Object.keys(HL.cfg.keys).filter(k=>HL.cfg.keys[k]).length;
    const el = document.getElementById("keyCountLabel");
    if (el) el.textContent = `${n} key${n===1?"":"s"} stored`;
    updateProviderLabel();
  }
  function syncSettings(){
    HL.cfg.aiProvider = provider;
    HL.cfg.aiBuildModel = document.getElementById("aiModelCustom").value.trim();
    HL.ui.saveCfg();
  }

  function addMsg(role, content){ msgs.push({role, content}); renderMsgs(); }
  function renderMsgs(){
    const el = document.getElementById("aiMsgs");
    el.innerHTML = msgs.map(m=>{
      if (m.role === "system") return `<div class="msg system">${esc(m.content)}</div>`;
      // render code blocks
      const html = m.content.split(/```(?:lua|lua5.1|javascript|js|html)?\n?/)
        .map((part, i)=> i % 2 ? `<pre style="background:var(--bg);padding:10px;border-radius:8px;overflow:auto;font-family:var(--font-mono);font-size:12px;white-space:pre">${esc(part.replace(/```$/,""))}</pre>` : esc(part))
        .join("");
      return `<div class="msg ${m.role}">${html}</div>`;
    }).join("");
    el.scrollTop = el.scrollHeight;
  }

  // ---------- request ----------
  async function send(){
    const input = document.getElementById("aiInput");
    const text = input.value.trim();
    if (!text) return;
    if (!navigator.onLine && provider !== "ollama" && provider !== "lmstudio"){
      addMsg("system", "you appear to be OFFLINE — AI providers need a connection (local Ollama/LM Studio still work)");
    }
    input.value = "";
    addMsg("user", text);
    const model = modelId();
    const k = key();
    if (!model){ addMsg("system", "pick a model first (or type a custom id)"); return; }
    if (!k && provider !== "ollama" && provider !== "lmstudio"){
      addMsg("system", "no API key for this provider — paste one in the Key field (BYOK: stored only on this device)"); return;
    }
    // context: include project code in build mode (and on request in talk)
    let sys = mode === "build" ? SYS_BUILD : SYS_TALK;
    let ctxMsgs = msgs.slice(-MAXCTX).map(m=>({role: m.role, content: m.content}));
    if (mode === "build"){
      const files = HL.fs.getTree().files;
      const brief = Object.entries(files).slice(0,8).map(([p,c])=>`-- FILE: ${p} (current)\n${c.slice(0,2500)}`).join("\n\n");
      ctxMsgs = [{role:"user", content:`Current project state:\n${brief}\n\n---\nTask: ${text}`}];
    } else if (/project|my game|my code/i.test(text)){
      const files = HL.fs.getTree().files;
      ctxMsgs = [{role:"user", content:`(my current main.lua)\n${(files["main.lua"]||"").slice(0,3000)}\n\nQuestion: ${text}`}];
    }
    // thinking indicator
    const think = document.createElement("div");
    think.className = "msg assistant dotAnim";
    think.textContent = mode === "build" ? "building" : "thinking";
    document.getElementById("aiMsgs").appendChild(think);
    document.getElementById("aiStatus").textContent = `calling ${activeProvider().name} ${model} …`;

    try{
      const p = activeProvider();
      const req = p.buildReq(model, k, ctxMsgs, sys);
      const res = await fetch(req.url, {
        method: "POST",
        headers: Object.assign({"Content-Type":"application/json"}, req.headers||{}),
        body: JSON.stringify(req.body)
      });
      const j = await res.json().catch(()=>({}));
      think.remove();
      const out = req.parse ? req.parse(j) : {err:"no parser"};
      if (out.err){ addMsg("assistant", `⚠ ${out.err}`); document.getElementById("aiStatus").textContent = "error — check key/model"; return; }
      addMsg("assistant", out.text || "(empty response)");
      document.getElementById("aiStatus").innerHTML = esc(`✓ ${activeProvider().name} • ${model}`);
      if (mode === "build") await handleBuild(out.text);
    }catch(e){
      think.remove();
      addMsg("assistant", `⚠ network error: ${e.message}. If you are offline, use the local Ollama/LM Studio providers.`);
      document.getElementById("aiStatus").textContent = "network error";
    }
  }

  // ---------- build mode: parse -- FILE: blocks, apply, run ----------
  async function handleBuild(text){
    if (!text) return;
    const re = /--\s*FILE:\s*([^\n]+)\n([\s\S]*?)(?=\n--\s*FILE:|$)/g;
    const blocks = [];
    let m;
    while ((m = re.exec(text)) !== null){
      blocks.push({path: m[1].trim(), content: m[2].replace(/```/g,"").trim()+"\n"});
    }
    if (!blocks.length){
      // maybe the model returned a plain ```lua block
      const fence = text.match(/```(?:lua)?\n([\s\S]*?)```/);
      if (fence && fence[1].trim()){
        const inner = fence[1];
        const fm = inner.match(/--\s*FILE:\s*([^\n]+)/);
        const path = fm ? fm[1].trim() : "main.lua";
        blocks.push({path, content: fm ? inner.replace(/--\s*FILE:[^\n]+/,"").trim()+"\n" : inner.trim()+"\n"});
      }
    }
    if (!blocks.length){ addMsg("system", "no code blocks found — ask again, or copy manually"); return; }
    lastPatch = blocks;
    const lethal = HL.cfg.aiLethal;
    const listTxt = blocks.map(b=>`  ${b.path} (${b.content.length}b)`).join("\n");
    if (lethal){
      applyPatch(blocks, false);
      addMsg("system", `full access ON — wrote ${blocks.length} file(s) automatically:\n${listTxt}\nrunning…`);
      HL.runtime.start();
    } else {
      addMsg("system", `Build proposes ${blocks.length} file(s):\n${listTxt}\n→ press "Apply patch" to write them + Run`);
      document.getElementById("aiApplyBtn").style.display = "inline-block";
    }
  }

  function applyPatch(blocks, andRun){
    for (const b of blocks){
      if (b.path.includes("..")) continue; // safety
      HL.fs.write(b.path, b.content);
    }
    HL.fsui.render();
    HL.ui.openFile("main.lua");
    HL.ui.toast(`wrote ${blocks.length} file(s)`);
    if (andRun) HL.runtime.start();
  }

  function esc(s){ return String(s).replace(/&/g,"&amp;").replace(/</g,"&lt;").replace(/>/g,"&gt;"); }

  return {init, setMode, updateKeyCount, msgs};
})();
