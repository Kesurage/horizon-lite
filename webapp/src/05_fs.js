/* ================= horizons-lite: virtual filesystem + assets ================= */
"use strict";
/*  CodeLove's reworked filesystem: a project = tree of text files + binary
    assets stored in localStorage/IndexedDB. love.filesystem in the runtime
    reads THIS tree, not the real disk. Export produces a valid .love zip. */

HL.fs = (function(){
  const KEY = "horizons-lite.project.v1";
  const AKEY = "horizons-lite.assets.v1";
  let tree = null;   // {name, files:{path->text}, open:"main.lua"}
  let assets = {};   // path -> {mime, dataUrl, size}

  const DEFAULT_MAIN = `-- horizons-lite sample: press Run ▶
-- Full guide: the 📖 button. Print anything: it shows in Console.

function love.load()
  x, y = 400, 300
  vx = 220
  font = love.graphics.newFont(24)
  love.graphics.setFont(font)
end

function love.update(dt)
  x = x + vx * dt
  if x > 750 or x < 50 then vx = -vx end
end

function love.draw()
  love.graphics.setColor(240, 240, 240)
  love.graphics.print("Hello from horizons-lite!", 40, 40)
  love.graphics.setColor(255, 200, 60)
  love.graphics.circle("fill", x, y, 30)
  love.graphics.setColor(255, 255, 255)
end
`;

  function blankProject(){
    return {
      name: "my-game",
      files: { "main.lua": DEFAULT_MAIN,
               "conf.lua": `function love.conf(t)\n  t.window.title = "my game"\n  t.window.width = 800\n  t.window.height = 600\nend\n` },
      open: "main.lua"
    };
  }

  function load(){
    try{
      const s = localStorage.getItem(KEY);
      if (s){ tree = JSON.parse(s); } else { tree = blankProject(); }
    }catch(e){ tree = blankProject(); }
    try{
      const a = localStorage.getItem(AKEY);
      if (a) assets = JSON.parse(a) || {};
    }catch(e){ assets = {}; }
  }
  function save(){
    try{
      localStorage.setItem(KEY, JSON.stringify(tree));
    }catch(e){ HL.ui.toast("Project too large for localStorage — export it!"); }
    try{
      localStorage.setItem(AKEY, JSON.stringify(assets));
    }catch(e){ /* assets too big: keep in memory */ }
  }
  function getTree(){ return tree; }
  function listDir(dir){
    dir = (dir||"").replace(/\/$/,"");
    const out = new Set();
    for (const p of Object.keys(tree.files)){
      const rel = dir ? (p.startsWith(dir+"/") ? p.slice(dir.length+1) : null) : p;
      if (rel === null) continue;
      const slash = rel.indexOf("/");
      out.add(slash < 0 ? rel : rel.slice(0, slash) + "/");
    }
    return [...out];
  }
  function read(path){ return tree.files[path]; }
  function write(path, text){ tree.files[path] = text; save(); }
  function remove(path){ delete tree.files[path]; if(tree.open===path) tree.open="main.lua"; save(); }
  function rename(from, to){
    if (!(from in tree.files)) return false;
    tree.files[to] = tree.files[from];
    delete tree.files[from];
    if (tree.open === from) tree.open = to;
    save(); return true;
  }
  // zip a folder structure as .love (store-only, valid PK zip)
  function exportZip(){
    // minimal STORE-only zip writer (CRC32 + local headers + central dir)
    const enc = new TextEncoder();
    const files = Object.keys(tree.files).sort();
    function crc32(buf){
      let table = crc32.T;
      if (!table){ table = crc32.T = new Uint32Array(256);
        for(let i=0;i<256;i++){ let c=i; for(let k=0;k<8;k++) c = (c&1)?(0xEDB88320^(c>>>1)):(c>>>1); table[i]=c>>>0; } }
      let crc = 0xFFFFFFFF;
      for (let i=0;i<buf.length;i++) crc = table[(crc^buf[i])&0xFF] ^ (crc>>>8);
      return (crc ^ 0xFFFFFFFF)>>>0;
    }
    const chunks = [], central = [];
    let offset = 0;
    for (const f of files){
      const nameB = enc.encode(f);
      const dataB = enc.encode(tree.files[f]);
      const crc = crc32(dataB);
      const lh = new DataView(new ArrayBuffer(30));
      lh.setUint32(0, 0x04034b50, true);
      lh.setUint16(4, 20, true);      // version
      lh.setUint16(6, 0, true);       // flags
      lh.setUint16(8, 0, true);       // store
      lh.setUint16(10, 0, true); lh.setUint16(12, 0x2821, true); // time/date
      lh.setUint32(14, crc, true);
      lh.setUint32(18, dataB.length, true);
      lh.setUint32(22, dataB.length, true);
      lh.setUint16(26, nameB.length, true);
      lh.setUint16(28, 0, true);
      chunks.push(new Uint8Array(lh.buffer), nameB, dataB);
      const ch = new DataView(new ArrayBuffer(46));
      ch.setUint32(0, 0x02014b50, true);
      ch.setUint16(4, 20, true); ch.setUint16(6, 20, true);
      ch.setUint16(8, 0, true); ch.setUint16(10, 0, true);
      ch.setUint16(12, 0, true); ch.setUint16(14, 0x2821, true);
      ch.setUint32(16, crc, true);
      ch.setUint32(20, dataB.length, true);
      ch.setUint32(24, dataB.length, true);
      ch.setUint16(28, nameB.length, true);
      ch.setUint32(42, offset, true);
      central.push(new Uint8Array(ch.buffer), nameB);
      offset += 30 + nameB.length + dataB.length;
    }
    const cdSize = central.reduce((s,c)=>s+c.length,0);
    const end = new DataView(new ArrayBuffer(22));
    end.setUint32(0, 0x06054b50, true);
    end.setUint16(8, files.length, true);
    end.setUint16(10, files.length, true);
    end.setUint32(12, cdSize, true);
    end.setUint32(16, offset, true);
    const all = [ ...chunks, ...central, new Uint8Array(end.buffer) ];
    const total = all.reduce((s,c)=>s+c.length,0);
    const out = new Uint8Array(total);
    let p=0; for (const c of all){ out.set(c,p); p+=c.length; }
    return out;
  }
  function exportBlob(){ return new Blob([exportZip()], {type:"application/zip"}); }

  // ---- assets ----
  function addAsset(name, mime, dataUrl, size){
    assets[name] = {mime, dataUrl, size};
    save();
  }
  function getAsset(name){ return assets[name]; }
  function delAsset(name){ delete assets[name]; save(); }
  function assetNames(){ return Object.keys(assets); }
  function wipe(){ localStorage.removeItem(KEY); localStorage.removeItem(AKEY); tree = blankProject(); assets={}; save(); }

  return {load, save, getTree, listDir, read, write, remove, rename, exportZip, exportBlob,
          addAsset, getAsset, delAsset, assetNames, wipe, blankProject};
})();

// ---------------- file tree UI ----------------
HL.fsui = (function(){
  function render(){
    const tree = HL.fs.getTree();
    const el = document.getElementById("filetree");
    const files = Object.keys(tree.files).sort((a,b)=>{
      const da = a.includes("/"), db = b.includes("/");
      if (da !== db) return da ? 1 : -1;
      return a.localeCompare(b);
    });
    let html = `<div class="dir" data-path="">▸ ${esc(tree.name)}/</div>`;
    for (const f of files){
      const name = f.split("/").pop();
      const open = tree.open === f;
      html += `<div class="file ${open?"active":""}" data-path="${esc(f)}" title="${esc(f)}">${esc(name)}<span class="meta">${tree.files[f].length}b</span></div>`;
    }
    el.innerHTML = html;
    el.querySelectorAll(".file").forEach(n=>{
      n.addEventListener("click", ()=> HL.ui.openFile(n.dataset.path));
    });
    renderAssets();
  }
  function renderAssets(){
    const el = document.getElementById("assetList");
    const names = HL.fs.assetNames();
    if (!names.length){ el.innerHTML = `<div style="color:var(--muted);font-size:11.5px;padding:2px 4px">No assets yet. Upload images (png/jpg) and they become drawable with newImage("name.png").</div>`; return; }
    el.innerHTML = names.map(n=>{
      const a = HL.fs.getAsset(n);
      const thumb = a.mime.startsWith("image/") ? `<img src="${a.dataUrl}" style="width:26px;height:26px;object-fit:cover;border-radius:4px;flex:none">` : `<span style="flex:none">📦</span>`;
      return `<div class="file" style="padding:3px 2px" data-asset="${esc(n)}">${thumb}<span style="overflow:hidden;text-overflow:ellipsis">${esc(n)}</span><span class="meta">${(a.size/1024).toFixed(1)}k</span><button class="small" style="margin-left:4px" data-del="${esc(n)}" title="delete">✕</button></div>`;
    }).join("");
    el.querySelectorAll("[data-del]").forEach(b=>{
      b.addEventListener("click", (e)=>{ e.stopPropagation(); HL.fs.delAsset(b.dataset.del); render(); HL.ui.toast("asset deleted"); });
    });
  }
  function esc(s){ return s.replace(/&/g,"&amp;").replace(/</g,"&lt;").replace(/"/g,"&quot;"); }

  function init(){
    document.getElementById("mkfileBtn").addEventListener("click", ()=> promptNewFile());
    document.getElementById("mkfolderBtn").addEventListener("click", ()=> promptNewFolder());
    document.getElementById("newFileBtn").addEventListener("click", ()=> promptNewFile());
    document.getElementById("assetAddBtn").addEventListener("click", ()=>{
      const inp = document.getElementById("hiddenFileInput");
      inp.accept = "image/*,audio/*,text/plain";
      inp.multiple = true;
      inp.onchange = ()=>{
        for (const f of inp.files){
          const r = new FileReader();
          r.onload = ()=>{
            HL.fs.addAsset(f.name, f.type||"application/octet-stream", r.result, f.size);
            HL.ui.toast(`asset ${f.name} added (${(f.size/1024).toFixed(1)} KB)`);
            renderAssets();
          };
          r.readAsDataURL(f);
        }
      };
      inp.click();
    });
  }
  function promptNewFile(){
    const name = prompt("New file name (e.g. player.lua, level/2.lua):", "");
    if (!name) return;
    const path = name.replace(/^\/+/,"");
    if (HL.fs.read(path) !== undefined){ HL.ui.toast("already exists"); return; }
    const starter = path.endsWith(".lua") ? `-- ${path}\n\n` : "";
    HL.fs.write(path, starter);
    render();
    HL.ui.openFile(path);
  }
  function promptNewFolder(){
    const name = prompt("New folder name (e.g. levels):", "");
    if (!name) return;
    const path = name.replace(/[\/]+$/,"") + "/.keep";
    if (HL.fs.read(path) !== undefined){ HL.ui.toast("folder exists"); return; }
    HL.fs.write(path, "");
    render();
    HL.ui.toast(`folder ${name}/ created`);
  }
  return {render, init};
})();
