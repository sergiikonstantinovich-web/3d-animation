(function () {
  "use strict";
  const palettes = [
    {id:"effect",name:"Цвет эффекта"},
    {id:"night",name:"Графит",bg:"#10141c",mid:"#292f3e",accent:"#c6cad6"},
    {id:"ocean",name:"Океан",bg:"#071c32",mid:"#184a79",accent:"#83d4ff"},
    {id:"amethyst",name:"Аметист",bg:"#19142d",mid:"#513c78",accent:"#c4b5fd"},
    {id:"forest",name:"Лес",bg:"#0b2321",mid:"#275a49",accent:"#87e5b8"},
    {id:"sunset",name:"Закат",bg:"#2a1427",mid:"#854b47",accent:"#ffbb9d"}
  ];
  const byId = id => document.getElementById(id);
  const bridge = window.AndroidBridge;
  let themes = [], selected = null, applied = null, palette = palettes[0], ctrl = null, reduce = false;
  const grid = byId("themesGrid");
  const labels = byId("paletteGrid");
  const view = byId("fsViewport");
  const apply = byId("applyBtn");
  const reduceInput = byId("reduceMotion");

  function readApplied() {
    try { return JSON.parse(bridge?.getAppliedTheme?.() || localStorage.getItem("launcher-theme") || "null"); }
    catch (_) { return null; }
  }
  function same(a,b) {
    return a?.id === b?.id && (a?.paletteId || "effect") === (b?.paletteId || "effect") && Boolean(a?.reducedMotion) === Boolean(b?.reducedMotion);
  }
  function combination() {
    if (!selected) return null;
    const theme = {...selected, colors:{...selected.colors},paletteId:palette.id,reducedMotion:reduce};
    if (palette.id !== "effect") {
      theme.previewGradient=`linear-gradient(145deg,${palette.bg} 0%,${palette.mid} 65%,${palette.bg} 100%)`;
      theme.colors={bg:palette.bg,accent:palette.accent,text:"#f8fafc",card:"rgba(255,255,255,0.13)"};
    }
    return theme;
  }
  function notify(message) {
    const t=byId("appearanceToast");
    t.textContent=message;t.hidden=false;
    clearTimeout(notify.timer); notify.timer=setTimeout(()=>{t.hidden=true;},2600);
  }
  function close() {
    ctrl?.stop();
    if (bridge?.closeThemes) bridge.closeThemes(); else location.href="launcher.html";
  }
  byId("closeThemes").onclick=close;
  byId("homeSettings").onclick=()=> bridge?.openHomeSettings ? bridge.openHomeSettings() : notify("Доступно в Android");
  byId("prevPage").onclick=()=> {if(ctrl) ctrl.targetIndex=Math.max(0,ctrl.targetIndex-1);};
  byId("nextPage").onclick=()=> {if(ctrl) ctrl.targetIndex=Math.min(ctrl.pages.length-1,ctrl.targetIndex+1);};

  function updatePreview() {
    const theme=combination(); if(!theme) return;
    const index=ctrl ? Math.round(ctrl.targetIndex) : 0;
    ctrl?.stop();
    ctrl=window.IndexPreviewEngine.createPreview(theme.previewType,{viewport:view,pageDots:byId("fsPageDots"),theme});
    ctrl.start(index);
    byId("previewName").textContent=theme.name;
    byId("selectedName").textContent=theme.name;
    byId("activePill").hidden=!same(theme,applied);
    byId("paletteName").textContent=palette.name;
    byId("previewFrame").style.setProperty("--preview-accent",theme.colors.accent);
    apply.disabled=false;
    grid.querySelectorAll("button.theme-card").forEach(card=>card.setAttribute("aria-pressed",String(card.dataset.id===theme.id)));
    labels.querySelectorAll("button").forEach(btn=>btn.setAttribute("aria-pressed",String(btn.dataset.id===palette.id)));
  }
  function renderPalettes() {
    labels.replaceChildren();
    for (const p of palettes) {
      const btn=document.createElement("button");
      btn.type="button";btn.className="palette-button";btn.dataset.id=p.id;
      btn.setAttribute("aria-label",p.name);btn.title=p.name;
      btn.style.setProperty("--swatch",p.id==="effect"?"conic-gradient(#8dd9fc,#a78bfa,#f0a0ad,#f9c16a,#81d9bc,#8dd9fc)":`linear-gradient(140deg,${p.bg},${p.mid},${p.accent})`);
      btn.append(document.createElement("span"));
      btn.onclick=()=>{palette=p;updatePreview();};
      labels.append(btn);
    }
  }
  function renderEffects() {
    grid.replaceChildren();
    for(const theme of themes) {
      const button=document.createElement("button");
      button.className="theme-card";button.type="button";button.dataset.id=theme.id;
      const graphic=document.createElement("div");graphic.className="effect-graphic "+theme.previewType;
      graphic.style.background=theme.previewGradient;
      graphic.style.setProperty("--effect-color",theme.colors.accent);
      for(let layer=0;layer<3;layer++) {
        const face=document.createElement("div");face.className="mini-face face-"+layer;
        for(let i=0;i<9;i++) face.append(document.createElement("i"));
        graphic.append(face);
      }
      const row=document.createElement("div");row.className="effect-row";
      const content=document.createElement("div");const title=document.createElement("strong");title.textContent=theme.name;
      const desc=document.createElement("span");desc.textContent=theme.description || "";
      content.append(title,desc);
      const mark=document.createElement("span");mark.className="select-mark";mark.textContent="✓";
      row.append(content,mark);button.append(graphic,row);
      button.onclick=()=>{
        selected=theme;updatePreview();
        const frame=byId("previewFrame").getBoundingClientRect();
        if(frame.top<0 || frame.bottom>innerHeight) window.scrollTo({top:0,behavior:reduce?"auto":"smooth"});
      };
      grid.append(button);
    }
  }
  async function load() {
    try {
      const response=await fetch("themes.json");if(!response.ok) throw new Error("themes");
      themes=await response.json();
      if(!Array.isArray(themes)||!themes.length)throw new Error("empty themes");
      applied=readApplied();
      selected=themes.find(t=>t.id===applied?.id)||themes[0];
      palette=palettes.find(p=>p.id===applied?.paletteId)||palettes[0];
      reduce=Boolean(applied?.reducedMotion);reduceInput.checked=reduce;
      renderPalettes();renderEffects();updatePreview();
      byId("loadError").hidden=true;
    }catch(e){console.error(e);byId("loadError").hidden=false;}
  }
  byId("retryThemes").onclick=load;
  reduceInput.onchange=()=>{reduce=reduceInput.checked;updatePreview();};
  apply.onclick=()=>{
    const theme=combination();if(!theme)return;
    try {
      if (bridge?.applyTheme) { apply.disabled=true; bridge.applyTheme(JSON.stringify(theme)); setTimeout(()=>{apply.disabled=false;},1500); }
      else {localStorage.setItem("launcher-theme",JSON.stringify(theme));applied=theme;updatePreview();notify("Оформление сохранено для предпросмотра");}
    } catch (_) {apply.disabled=false;notify("Не удалось применить оформление");}
  };
  window.ThemesUI={back:()=>false};
  window.addEventListener("pagehide",()=>ctrl?.stop());
  load();
})();
