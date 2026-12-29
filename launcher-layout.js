/* Versioned, icon-free workspace model. Installed application metadata is never persisted. */
(function (global) {
  "use strict";
  const SIZE = 24, DOCK = 5, MAX_PAGES = 200;
  const PHONE_SHORTCUT_ID = "@launcher:phone";
  const empty = () => ({ __empty: true });
  const key = item => item && !item.__empty && typeof item.packageName === "string" ? item.packageName.trim() : "";
  const folder = item => item && (item.type === "folder" || Array.isArray(item.apps));
  const allFolders = pages => (pages || []).flatMap(p => (p.apps || []).filter(folder));
  function folderNumber(title) {
    const match = /^папка\s+(\d+)$/iu.exec(String(title || "").trim());
    const n = match ? Number(match[1]) : 0;
    return Number.isSafeInteger(n) && n > 0 && n < 1e12 ? n : 0;
  }
  function nextFolderNumber(pages, savedNumber) {
    const n = Number(savedNumber);
    let next = Number.isSafeInteger(n) && n > 0 && n < 1e12 ? n : 1;
    for (const item of allFolders(pages)) next = Math.max(next, folderNumber(item.title || item.label) + 1);
    return next;
  }
  // Migrate duplicated auto-generated titles without changing folder IDs, contents or positions.
  function normalizeFolderTitles(pages, savedNumber) {
    let next = nextFolderNumber(pages, savedNumber);
    const used = new Set();
    for (const item of allFolders(pages)) {
      const title = item.title || item.label || "Папка";
      const n = folderNumber(title);
      if ((n && used.has(n)) || /^папка$/iu.test(title.trim())) {
        item.title = item.label = "Папка " + next++;
      } else if (n) {
        used.add(n);
        item.title = item.label = "Папка " + n;
      }
    }
    return next;
  }
  function serialize(pages, dock, counter) {
    const pack = item => {
      if (folder(item)) return { type: "folder", id: String(item.id || ""), title: String(item.title || item.label || "Папка").slice(0, 24), apps: (item.apps || []).map(a => ({ packageName: key(a) })).filter(a => a.packageName) };
      const pkg = key(item);
      return pkg ? { packageName: pkg } : null;
    };
    return {
      version: 1,
      nextFolderNumber: nextFolderNumber(pages, counter),
      pages: (pages || []).slice(0, MAX_PAGES).map(p => ({ name: String(p.name || "").slice(0, 80), apps: Array.from({length: SIZE}, (_, i) => pack(p.apps?.[i])) })),
      dock: Array.from({length: DOCK}, (_, i) => pack(dock?.[i]))
    };
  }
  // Compact only whole empty desktops. The 24-cell coordinates inside every
  // retained desktop and the order of retained desktops remain unchanged.
  function pruneEmptyPages(pages, activeIndex = 0) {
    const source = Array.isArray(pages) ? pages : [];
    const indices = [];
    source.forEach((page, i) => {
      if ((page.apps || []).some(a => folder(a) ? (a.apps || []).some(key) : Boolean(key(a)))) indices.push(i);
    });
    if (!indices.length && source.length) indices.push(0);
    const retained = indices.map(i => source[i]);
    if (!retained.length) retained.push({name:"Главная",apps:Array.from({length:SIZE},empty)});
    const safe = Math.max(0, Math.min(source.length - 1, Math.round(Number(activeIndex) || 0)));
    const next = indices.findIndex(i => i >= safe);
    return {pages:retained, activeIndex:next < 0 ? Math.max(0,retained.length - 1) : next,
      indices, removed:source.length !== retained.length};
  }
  function reconcile(pages, dock, prior, activeIndex = 0) {
    const catalog = new Map();
    const addCatalog = a => { const k = key(a); if (k && !catalog.has(k)) catalog.set(k, a); };
    (dock || []).forEach(addCatalog);
    (pages || []).forEach(p => (p.apps || []).forEach(addCatalog));
    const saved = prior && prior.version === 1 && Array.isArray(prior.pages) && Array.isArray(prior.dock) && prior.pages.length > 0;
    const source = saved ? prior : {pages, dock};
    const used = new Set();
    const take = a => {
      const k = key(a);
      if (!k || used.has(k) || !catalog.has(k)) return empty();
      used.add(k); return {...catalog.get(k)};
    };
    const resultDock = Array.from({length: DOCK}, (_, i) => take(source.dock?.[i]));
    const folderIds = new Set();
    const resultPages = (source.pages || []).slice(0, MAX_PAGES).map((page, pi) => ({
      name: String(page.name || `Экран ${pi+1}`),
      apps: Array.from({length: SIZE}, (_, si) => {
        const item = page.apps?.[si];
        if (!folder(item)) return take(item);
        const apps = (item.apps || []).map(take).filter(a => !a.__empty);
        if (apps.length < 2) return apps[0] || empty();
        let id = String(item.id || `folder_${pi}_${si}`);
        if (folderIds.has(id)) id = `folder_${pi}_${si}_restored`;
        folderIds.add(id);
        const title = String(item.title || item.label || "Папка").slice(0,24);
        return {type:"folder", id, title, label:title, apps};
      })
    }));
    if (!resultPages.length) resultPages.push({name:"Главная", apps:Array.from({length:SIZE}, empty)});
    // A restored workspace may predate the independent phone shortcut.
    // Prefer a vacant dock cell without overwriting or shifting any existing icon.
    // If the user already moved Phone to the desktop/folder, respect that position.
    if (catalog.has(PHONE_SHORTCUT_ID) && !used.has(PHONE_SHORTCUT_ID)) {
      const slot = resultDock.findIndex(a => a.__empty);
      if (slot !== -1) resultDock[slot] = take({packageName: PHONE_SHORTCUT_ID});
    }
    // Add newly installed apps only to vacant cells. Existing user positions stay untouched.
    for (const [pkg, app] of catalog) {
      if (used.has(pkg)) continue;
      let page = resultPages.find(p => p.apps.some(a => a.__empty));
      if (!page) {
        if (resultPages.length >= MAX_PAGES) break;
        page = {name:`Экран ${resultPages.length+1}`, apps:Array.from({length:SIZE}, empty)};
        resultPages.push(page);
      }
      page.apps[page.apps.findIndex(a => a.__empty)] = {...app};
      used.add(pkg);
    }
    const counter = normalizeFolderTitles(resultPages, saved ? nextFolderNumber(source.pages, source.nextFolderNumber) : 1);
    const compact = pruneEmptyPages(resultPages, activeIndex);
    return { pages: compact.pages, activeIndex:compact.activeIndex, dock: resultDock, catalog: [...catalog.values()], nextFolderNumber: counter };
  }
  global.LauncherLayout = { serialize, reconcile, pruneEmptyPages, nextFolderNumber, folderNumber };
  if (typeof module !== "undefined") module.exports = global.LauncherLayout;
})(typeof window !== "undefined" ? window : globalThis);
