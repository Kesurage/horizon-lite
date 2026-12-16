/* ================= horizons-lite: code editor ================= */
"use strict";
/*  A lightweight Lua editor: layered textarea + highlighted <pre>,
    bracket auto-pair, smart Tab, autocomplete with LÖVE signatures,
    symbol key row for touch screens. */

HL.editor = (function(){
  const KW = new Set(["and","break","do","else","elseif","end","false","for","function","goto","if","in","local","nil","not","or","repeat","return","then","true","until","while"]);
  const STD = new Set(["print","pairs","ipairs","tostring","tonumber","type","pcall","xpcall","error","assert","select","require","setmetatable","getmetatable","rawget","rawset","rawequal","rawlen","next","collectgarbage","unpack","dofile","loadfile","load","string","table","math","io","os","coroutine","utf8","self","_G","arg"]);
  const LOVE_ROOT = new Set(["graphics","filesystem","timer","keyboard","mouse","touch","window","audio","image","math","physics","event","system","thread","data","font","video","joystick"]);

  function esc(s){ return s.replace(/&/g,"&amp;").replace(/</g,"&lt;").replace(/>/g,"&gt;"); }

  // token colors: .tk-kw .tk-str .tk-num .tk-cmt .tk-std .tk-fn .tk-bool .tk-var .tk-unk
  function highlight(src){
    let out = "", i = 0, n = src.length;
    let plain = ""; // accumulate un-highlighted text to find word tokens
    function flushPlain(){
      if(!plain) return;
      // identifiers/keywords
      const re = /[A-Za-z_][A-Za-z0-9_]*/g; let last=0, m;
      while((m = re.exec(plain))){
        out += esc(plain.slice(last, m.index));
        const w = m[0];
        if (KW.has(w)) out += `<span class="tk-kw">${w}</span>`;
        else if (STD.has(w)) out += `<span class="tk-std">${w}</span>`;
        else if (w === "true" || w === "false" || w === "nil") out += `<span class="tk-bool">${w}</span>`;
        else {
          // lookahead for call or field after love.
          out += `<span class="tk-var">${w}</span>`;
        }
        last = m.index + w.length;
      }
      out += esc(plain.slice(last));
      plain = "";
    }
    while(i < n){
      const c = src[i];
      // comments
      if (c === "-" && src[i+1] === "-"){
        flushPlain();
        let j = i+2, long = false;
        if (src[j] === "[" ){ // maybe long comment --[==[
          let eq=0; while(src[j]==="="){eq++;j++;}
          if(src[j]==="["){ long=true; j++; }
        }
        if (long){
          const close = "]"+"=".repeat(eq)+"]";
          const end = src.indexOf(close, j);
          const stop = end<0 ? n : end+close.length;
          out += `<span class="tk-cmt">${esc(src.slice(i, stop))}</span>`;
          i = stop;
        } else {
          let stop = src.indexOf("\n", i); if(stop<0) stop=n;
          out += `<span class="tk-cmt">${esc(src.slice(i, stop))}</span>`;
          i = stop;
        }
        continue;
      }
      // strings
      if (c === '"' || c === "'"){
        flushPlain();
        let j = i+1;
        while(j < n){ if(src[j] === "\\") j+=2; else if(src[j] === c || src[j] === "\n") { break; } else j++; }
        const stop = (src[j] === c) ? j+1 : j;
        out += `<span class="tk-str">${esc(src.slice(i, stop))}</span>`;
        i = stop;
        continue;
      }
      // long strings [[ ]] [=[ ]=]
      if (c === "[" && (src[i+1] === "[" || src[i+1] === "=")){
        let eq=0, j=i+1; while(src[j]==="="){eq++;j++;}
        if (src[j] === "["){
          flushPlain();
          const close = "]"+"=".repeat(eq)+"]";
          const end = src.indexOf(close, j+1);
          const stop = end<0 ? n : end+close.length;
          out += `<span class="tk-str">${esc(src.slice(i, stop))}</span>`;
          i = stop; continue;
        }
      }
      // numbers
      if (/[0-9]/.test(c) && (i===0 || !/[A-Za-z0-9_.]/.test(src[i-1]))){
        flushPlain();
        let j=i; if(src[j]==="0" && (src[j+1]==="x"||src[j+1]==="X")){ j+=2; while(j<n && /[0-9a-fA-F]/.test(src[j])) j++; }
        else { while(j<n && /[0-9._eE+-]/.test(src[j])){ if((src[j]==="+"||src[j]==="-") && !"eE".includes(src[j-1])) break; j++; } }
        out += `<span class="tk-num">${esc(src.slice(i, j))}</span>`;
        i = j; continue;
      }
      plain += c; i++;
    }
    flushPlain();
    return out;
  }

  // post-pass: love.graphics.print -> color the module + function parts
  function lovePass(html){
    return html.replace(/<span class="tk-var">(graphics|filesystem|timer|keyboard|mouse|touch|window|audio|image|physics|event|system|thread|data|font|video|joystick)<\/span>/g,
      '<span class="tk-std">$1</span>');
  }

  const ed = {};
  const srcArea = document.getElementById("srcArea");
  const hlCode  = document.getElementById("hlCode");
  const hlPre  = document.getElementById("hlPre");
  const acBox  = document.getElementById("acBox");
  const acDoc  = document.getElementById("acDoc");
  const cursorPos = document.getElementById("cursorPos");
  let acItems = [], acSel = 0, acStart = 0, acActive = false;

  function render(){
    const src = srcArea.value;
    hlCode.innerHTML = lovePass(highlight(src));
    // sync scroll of the highlight layer
    hlPre.scrollTop = srcArea.scrollTop; hlPre.scrollLeft = srcArea.scrollLeft;
  }

  function updateCursor(){
    const pos = srcArea.selectionStart;
    const before = srcArea.value.slice(0, pos);
    const ln = before.split("\n").length;
    const col = pos - (before.lastIndexOf("\n")+1) + 1;
    cursorPos.textContent = `Ln ${ln}, Col ${col}`;
  }

  // ---------- autocomplete ----------
  function currentWord(){
    const pos = srcArea.selectionStart;
    const left = srcArea.value.slice(0, pos);
    const m = left.match(/[A-Za-z_][A-Za-z0-9_.:]*$/);
    return m ? m[0] : "";
  }
  function openAC(){
    if (!HL.cfg.autocomplete) return;
    const word = currentWord();
    if (word.length < 2){ closeAC(); return; }
    const lower = word.toLowerCase();
    const seen = new Set();
    acItems = HL.COMPLETIONS.filter(c=>{
      if(!c.label.toLowerCase().includes(lower)) return false;
      if(seen.has(c.label)) return false;
      seen.add(c.label); return true;
    }).slice(0, 40);
    if (!acItems.length){ closeAC(); return; }
    acStart = srcArea.selectionStart - word.length;
    acSel = 0; acActive = true;
    acBox.style.display = "block";
    // position: caret coords approximation
    const ed = document.getElementById("editor").getBoundingClientRect();
    const pos = srcArea.selectionStart;
    const before = srcArea.value.slice(0, pos);
    const lines = before.split("\n");
    const lineH = parseFloat(getComputedStyle(srcArea).lineHeight) || 21;
    const charW = 8.4 * (HL.cfg.fontSize/14);
    const top = (lines.length-1)*lineH + lines.length*lineH*0; // approx below caret
    acBox.innerHTML = acItems.map((c,i)=>
      `<div class="item ${i===0?"sel":""}" data-i="${i}"><span class="nm">${c.label}</span><span class="sig">${esc(c.sig||"")}</span></div>`).join("");
    // place near caret (approximate by textarea metrics)
    const ta = srcArea;
    const taRect = ta.getBoundingClientRect();
    const approxX = Math.min(taRect.width - 300, (lines[lines.length-1].length * charW) + 14);
    const approxY = Math.min(taRect.height - 230, (lines.length * lineH) - ta.scrollTop + 6);
    acBox.style.left = Math.max(4, approxX) + "px";
    acBox.style.top  = Math.max(4, approxY) + "px";
    showDoc(0);
  }
  function showDoc(i){
    const c = acItems[i]; if(!c){ acDoc.style.display="none"; return; }
    acDoc.innerHTML = `<b>${esc(c.label)}</b> ${esc(c.sig||"")}<br>${esc(c.desc||"")} <span style="color:var(--warn)">[${c.group}]</span>`;
    acDoc.style.display = "block";
    acDoc.style.left = (parseFloat(acBox.style.left)+ acBox.offsetWidth + 8) + "px";
    acDoc.style.top = acBox.style.top;
    if (parseFloat(acDoc.style.left) > window.innerWidth - 360){
      acDoc.style.left = acBox.style.left;
      acDoc.style.top = (parseFloat(acBox.style.top) - 70) + "px";
    }
  }
  function closeAC(){ acActive = false; acBox.style.display="none"; acDoc.style.display="none"; }
  function applyAC(i){
    const c = acItems[i]; if(!c) return;
    const pos = srcArea.selectionStart;
    const left = srcArea.value.slice(0, pos);
    const m = left.match(/[A-Za-z_][A-Za-z0-9_.:]*$/);
    if(!m) return;
    srcArea.setRangeText(c.label, pos - m[0].length, pos, "end");
    // auto-insert parens for functions
    if (c.sig && c.sig.startsWith("(") && !/^(and|break|do|else|elseif|end|for|function|goto|if|in|local|not|or|repeat|return|then|until|while|print|pairs|ipairs|tostring|tonumber|type|pcall|xpcall|error|assert|select|require|setmetatable|getmetatable|next)$/.test(c.label)){
      srcArea.setRangeText("()", srcArea.selectionStart, srcArea.selectionStart, "end");
      srcArea.selectionStart = srcArea.selectionStart - 1; srcArea.selectionEnd = srcArea.selectionStart;
    }
    closeAC(); render(); HL.ui.tabDirty(true);
  }
  function moveAC(d){
    acSel = (acSel + d + acItems.length) % acItems.length;
    acBox.querySelectorAll(".item").forEach((el,i)=>el.classList.toggle("sel", i===acSel));
    acBox.querySelector(".item.sel")?.scrollIntoView({block:"nearest"});
    showDoc(acSel);
  }

  // ---------- typing helpers ----------
  function pairFor(ch){ return {"(" : ")", "[":" ]", "{":"}" , "\"":"\"", "'":"'", "`":"`"}[ch]; }
  function smartTab(){
    const ta = srcArea, pos = ta.selectionStart;
    if (ta.selectionStart !== ta.selectionEnd){ indentBlock(); return; }
    const lineStart = ta.value.lastIndexOf("\n", pos-1) + 1;
    const line = ta.value.slice(lineStart, pos);
    if (line.trim() === ""){ // re-indent empty-ish line based on previous
      const prevLines = ta.value.slice(0, lineStart).split("\n").filter(Boolean);
      let indent = 0;
      for (let k = prevLines.length-1; k >= 0; k--){
        const l = prevLines[k];
        const opens = (l.match(/\b(function|if[^e]|for|while|do|else\b|elseif\b|repeat)\b/g)||[]).length;
        // crude: count block openers vs 'end'
        break;
      }
      const prev = prevLines[prevLines.length-1] || "";
      const ind = (prev.match(/^\s*/)||[""])[0];
      let extra = 0;
      if (/\b(function|if|for|while|do|else|repeat)\b[^;]*$/.test(prev.trim()) && !/^end\b|^until\b|^else\b|^elseif\b/.test(line.trim())) extra = 1;
      if (/^end\b|^until\b|^else\b|^elseif\b/.test(line.trim())) extra = -1;
      const width = Math.max(0, ind.length + extra*HL.cfg.tabWidth);
      ta.setRangeText(" ".repeat(width), lineStart, pos, "end");
    } else {
      ta.setRangeText(" ".repeat(HL.cfg.tabWidth), pos, pos, "end");
    }
    render();
  }
  function indentBlock(){
    const ta = srcArea;
    let a = ta.value.lastIndexOf("\n", ta.selectionStart-1)+1;
    let b = ta.selectionEnd;
    while(b < ta.value.length && ta.value[b] !== "\n") b++;
    const lines = ta.value.slice(a,b).split("\n");
    const shifted = lines.map(l=> l==="" ? l : " " + l).join("\n");
    ta.setRangeText(shifted, a, b, "end");
    render(); HL.ui.tabDirty(true);
  }
  function autoNewline(){
    const ta = srcArea, pos = ta.selectionStart;
    const lineStart = ta.value.lastIndexOf("\n", pos-1)+1;
    const line = ta.value.slice(lineStart, pos);
    const ind = (line.match(/^\s*/)||[""])[0];
    let extra = 0;
    if (/\b(function|if|for|while|do|else|repeat)\b/.test(line.trim()) && !/\bend\b|\buntil\b/.test(line.trim())) extra = 1;
    ta.setRangeText("\n"+ind+" ".repeat(extra*HL.cfg.tabWidth), pos, pos, "end");
    setTimeout(()=>{ render(); HL.ui.tabDirty(true); }, 0);
  }

  // ---------- events ----------
  srcArea.addEventListener("input", ()=>{
    render(); updateCursor(); HL.ui.tabDirty(true);
    // delayed autocomplete
    clearTimeout(ed._acT);
    ed._acT = setTimeout(openAC, 120);
  });
  srcArea.addEventListener("scroll", ()=>{ hlPre.scrollTop = srcArea.scrollTop; hlPre.scrollLeft = srcArea.scrollLeft; });
  srcArea.addEventListener("click", ()=>{ updateCursor(); openAC(); });
  srcArea.addEventListener("keydown", (e)=>{
    if (acActive){
      if (e.key === "ArrowDown"){ e.preventDefault(); moveAC(1); return; }
      if (e.key === "ArrowUp"){ e.preventDefault(); moveAC(-1); return; }
      if (e.key === "Enter" || e.key === "Tab"){ e.preventDefault(); applyAC(acSel); return; }
      if (e.key === "Escape"){ e.preventDefault(); closeAC(); return; }
    }
    if (e.key === "Tab"){
      e.preventDefault(); smartTab(); return;
    }
    if (e.key === "Enter"){
      const ta = srcArea, pos = ta.selectionStart;
      const prevCh = ta.value[pos-1] || "";
      if (prevCh === "{" || prevCh === "(" || prevCh === "["){
        e.preventDefault();
        const lineStart = ta.value.lastIndexOf("\n", pos-1)+1;
        const ind = (ta.value.slice(lineStart,pos).match(/^\s*/)||[""])[0];
        const closeCh = prevCh==="{"?"}":prevCh==="("?")":"]";
        ta.setRangeText("\n"+ind+"  \n"+ind+closeCh, pos, pos, "end");
        ta.selectionStart = ta.selectionEnd = pos + ind.length + 3;
        render(); HL.ui.tabDirty(true); return;
      }
      autoNewline(); return;
    }
    if (HL.cfg.autopair){
      const pairs = {"(" : ")", "[":"]", "{":"}", "\"":"\"", "'":"'"} ;
      if (pairs[e.key] && srcArea.selectionStart === srcArea.selectionEnd){
        e.preventDefault();
        const pos = srcArea.selectionStart;
        srcArea.setRangeText(e.key + pairs[e.key], pos, pos, "end");
        srcArea.selectionStart = srcArea.selectionEnd = pos+1;
        render(); HL.ui.tabDirty(true); return;
      }
    }
    if ((e.ctrlKey||e.metaKey) && e.key === "/"){ // toggle comment
      e.preventDefault();
      const ta = srcArea;
      let a = ta.value.lastIndexOf("\n", ta.selectionStart-1)+1;
      let b = ta.selectionEnd; while(b < ta.value.length && ta.value[b] !== "\n") b++;
      const block = ta.value.slice(a,b);
      const commented = block.split("\n").every(l=> l.trim()==="" || l.trimStart().startsWith("--"));
      const nb = block.split("\n").map(l=> commented ? l.replace(/^(\s*)-- ?/,"$1") : (l.trim()===""?l:"--"+l)).join("\n");
      ta.setRangeText(nb, a, b, "end");
      render(); HL.ui.tabDirty(true); return;
    }
  });
  srcArea.addEventListener("keyup", (e)=>{
    if (acActive && /^[A-Za-z0-9_.,:]$/.test(e.key)) openAC(); // refresh list
    updateCursor();
  });
  acBox.addEventListener("mousedown", (e)=>{
    const item = e.target.closest(".item"); if(!item) return;
    e.preventDefault();
    applyAC(+item.dataset.i);
  });
  document.addEventListener("mousedown", (e)=>{ if(!acBox.contains(e.target) && e.target!==srcArea) closeAC(); });

  ed.render = render;
  ed.updateCursor = updateCursor;
  ed.highlight = ()=>{ render(); };
  ed.closeAC = closeAC;
  ed.setValue = (v)=>{ srcArea.value = v; render(); updateCursor(); };
  ed.getValue = ()=> srcArea.value;
  ed.insert = (txt)=>{ srcArea.setRangeText(txt, srcArea.selectionStart, srcArea.selectionEnd, "end"); render(); HL.ui.tabDirty(true); };
  return ed;
})();
