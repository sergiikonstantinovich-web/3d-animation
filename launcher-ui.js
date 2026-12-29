(function (global) {
  "use strict";
  const {store,iconHtml,isDnDActive} = global.LauncherCore;
  const bridge=global.AndroidBridge;
  const byId=id=>document.getElementById(id);
  const drawer=byId("appDrawer"),search=byId("appSearch"),results=byId("appResults");
  let demoCatalog=[];
  let lastFocus=null;
  function toast(message) {
    const t=byId("launcherToast"); t.textContent=message; t.hidden=false;
    clearTimeout(toast.timer); toast.timer=setTimeout(()=>{t.hidden=true;},2600);
  }
  function openThemes() {
    hideDrawer();
    if (bridge?.openThemes) bridge.openThemes(); else location.href="index.html";
  }
  function updateDefaultStatus() {
    const button=byId("defaultHomeBtn");
    let isDefault=false;
    try{isDefault=Boolean(bridge?.isDefaultLauncher?.());}catch(_){}
    button.textContent=isDefault?"Лаунчер по умолчанию ✓":"Выбрать лаунчер";
    button.setAttribute("aria-label",isDefault?"Настройки лаунчера по умолчанию":"Назначить лаунчер по умолчанию");
  }
  function render() {
    if(drawer.hidden)return;
    const q=search.value.trim().toLocaleLowerCase("ru");
    const catalog=store.catalog.length?store.catalog:demoCatalog;
    const list=catalog.filter(a=>(a.label||"").toLocaleLowerCase("ru").includes(q)||(a.packageName||"").toLowerCase().includes(q) ||
      (a.packageName==="@launcher:phone" && "телефон звонки звонилка набор номера dialer phone".includes(q)))
      .slice().sort((a,b)=>(a.label||"").localeCompare(b.label||"","ru"));
    byId("appCount").textContent=q?`Найдено: ${list.length}`:`Всего: ${list.length}`;
    results.replaceChildren();
    if(!list.length){
      const empty=document.createElement("div");empty.className="drawer-empty";empty.textContent=store.ready?"Ничего не найдено":"Приложения загружаются…";results.append(empty);return;
    }
    const fragment=document.createDocumentFragment();
    for(const app of list){
      const row=document.createElement("div");row.className="drawer-app";
      const launch=document.createElement("button");launch.className="drawer-app-launch";
      const icon=document.createElement("span");icon.className="drawer-app-icon";icon.innerHTML=iconHtml(app);
      const name=document.createElement("span");name.textContent=app.label||app.packageName;
      launch.append(icon,name);
      launch.onclick=()=>{hideDrawer();if(bridge?.launchApp)bridge.launchApp(app.packageName,app.label||"");else toast("Предпросмотр: "+name.textContent);};
      const info=document.createElement("button");info.className="drawer-info";info.textContent="ⓘ";info.setAttribute("aria-label","О приложении "+name.textContent);
      info.onclick=()=>{if(bridge?.openAppInfo)bridge.openAppInfo(app.packageName);else toast("Доступно на Android");};
      row.append(launch,info);fragment.append(row);
    }
    results.append(fragment);
  }
  function showDrawer(focus=false){
    if(isDnDActive())return;
    lastFocus=document.activeElement;
    drawer.hidden=false;search.value="";updateDefaultStatus();render();
    global.__launcherExternalDnD=true;
    if(focus)search.focus();else byId("closeDrawer").focus();
  }
  function hideDrawer(){
    if(drawer.hidden)return false;
    drawer.hidden=true;search.blur();global.__launcherExternalDnD=false;
    if(lastFocus?.isConnected)lastFocus.focus({preventScroll:true});
    return true;
  }
  function back(){
    if(hideDrawer())return true;
    const picker=byId("launcherFolderPicker");if(picker){picker.remove();return true;}
    if(store.openFolderCtx){global.LauncherFolders?.closeModal(true);return true;}
    return false;
  }
  function home(){
    hideDrawer();
    byId("launcherFolderPicker")?.remove();
    global.LauncherFolders?.closeModal(true);
    if(store.controller)store.controller.targetIndex=0;
  }
  function clock(){
    const now = new Date();
    byId("launcherTime").textContent=now.toLocaleTimeString([], {hour:"2-digit",minute:"2-digit"});
    const date=now.toLocaleDateString("ru", {weekday:"short",day:"numeric",month:"long"});
    byId("launcherDate").textContent=date.charAt(0).toUpperCase()+date.slice(1);
    clearTimeout(clock.timer);if(!document.hidden)clock.timer=setTimeout(clock,60000-Date.now()%60000+50);
  }
  byId("allAppsBtn").onclick=()=>showDrawer(false);
  byId("themesBtn").onclick=openThemes;
  byId("closeDrawer").onclick=hideDrawer;
  byId("openThemesDrawer").onclick=openThemes;
  byId("defaultHomeBtn").onclick=()=>bridge?.openHomeSettings?bridge.openHomeSettings():toast("Доступно на Android");
  search.addEventListener("input",render);
  document.addEventListener("keydown",e=>{if(e.key==="Escape")back();});
  byId("viewport").addEventListener("launcher:verticalswipe",e=>showDrawer(e.detail.direction==="down"));
  store.on("catalog:change",render);
  store.on("state:error",toast);
  document.addEventListener("visibilitychange",clock);clock();
  global.LauncherUI={back,home,updateDefaultStatus};
  // The ordinary web preview uses fictitious apps, never the device's installed app list.
  if(!bridge){
    const names=["Телефон","Сообщения","Камера","Контакты","Браузер","Почта","Календарь","Часы","Карты","Фото","Музыка","Заметки","Настройки","Файлы","Калькулятор","Магазин","Погода","Книги","Видео","Чат","Диктофон","Фонарик","Переводчик","Будильник"];
    const glyph=["☎","✉","◉","♙","◎","✉","▦","◷","◇","▧","♫","≡","⚙","▣","＋","▤","☀","▤","▶","●","♪","☷","文","◴"];
    const colors=["#2b8b79","#3b6ca8","#b35571","#7356a0","#a77a44","#48749a"];
    demoCatalog=names.map((label,i)=>({label,packageName:"demo.app"+i,icon:glyph[i],color:colors[i%colors.length]}));
    const demoPages=[{name:"Главная",apps:demoCatalog.slice(3,15)},{name:"Ещё",apps:demoCatalog.slice(15)}];
    function ready(){global.LauncherAPI.setSnapshot(demoPages,demoCatalog.slice(0,3));}
    if(document.readyState==="loading")document.addEventListener("DOMContentLoaded",ready,{once:true});else ready();
  }
})(window);
