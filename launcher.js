(function (global) {
  "use strict";

  if (global.__launcherCoreLoaded) return;
  global.__launcherCoreLoaded = true;

  const u = global.__launcherStateUtils;
  const createController = global.createAnimationController;
  if (!u || !createController) return;

  let currentTheme = null;
  let currentType = "cube";
  let currentPages = u.normalizePages([]);
  let currentDock = u.normalizeDock([]);
  let currentController = null;
  let folderCounter = 1;
  let openFolderCtx = null;

  // ==================== МОСТ И КОНТРОЛЛЕР ====================
  function persistState() {
    const bridge = global.AndroidBridge;
    if (!bridge) return;
    if (typeof bridge.savePages === "function") {
      try { bridge.savePages(JSON.stringify(currentPages)); } catch (_) {}
    }
    if (typeof bridge.saveDockApps === "function") {
      try { bridge.saveDockApps(JSON.stringify(u.compactDockForSave(currentDock))); } catch (_) {}
    }
  }

  function renderDockBridge() {
    if (global.LauncherDock && typeof global.LauncherDock.render === "function") {
      global.LauncherDock.render();
    }
  }

  function mountController(forceRecreate = false, keepIndex = true) {
    const viewport = document.getElementById("viewport");
    if (!viewport) return;
    const pageDots = document.getElementById("pageDots");
    const nextType = u.resolveAnimationType(currentTheme);
    const prevIndex = currentController ? Math.round(currentController.targetIndex) : 0;

    if (!currentController || forceRecreate || nextType !== currentType) {
      if (currentController && typeof currentController.stop === "function") currentController.stop();
      currentType = nextType;
      currentController = createController(nextType, {
        viewport, pageDots, pages: currentPages, theme: currentTheme || {},
        onLaunchApp: (app) => {
          if (global.AndroidBridge && global.AndroidBridge.launchApp) {
            global.AndroidBridge.launchApp(app.packageName || "", app.label || "");
          }
        },
        onOpenFolder: (folder, pageIdx, slotIdx) => {
          if (global.LauncherFolders && typeof global.LauncherFolders.open === "function") {
            global.LauncherFolders.open(folder, pageIdx, slotIdx);
          }
        }
      });
      global.__launcherController = currentController;
      currentController.start(keepIndex ? prevIndex : 0);
    } else {
      currentController.theme = currentTheme || {};
      currentController.setPages(currentPages, keepIndex);
    }
    renderDockBridge();
  }

  function tryHydrateFromBridge() {
    const bridge = global.AndroidBridge;
    if (!bridge) return;
    try {
      if (typeof bridge.getAppliedTheme === "function") {
        const raw = bridge.getAppliedTheme();
        const parsed = typeof raw === "string" ? JSON.parse(raw) : raw;
        if (parsed && typeof parsed === "object") currentTheme = parsed;
      }
    } catch (_) {}
    try {
      if (typeof bridge.getDockApps === "function") {
        const raw = bridge.getDockApps();
        const parsed = typeof raw === "string" ? JSON.parse(raw) : raw;
        if (Array.isArray(parsed)) currentDock = u.normalizeDock(parsed);
      }
    } catch (_) {}
  }

  // ==================== ПУБЛИЧНЫЙ ХОСТ И API ====================
  global.__launcherHost = {
    GRID_COLS: u.GRID_COLS, GRID_ROWS: u.GRID_ROWS, GRID_SIZE: u.GRID_SIZE, DOCK_SIZE: u.DOCK_SIZE,
    isFolderItem: u.isFolderItem, normalizePages: u.normalizePages, normalizeDock: u.normalizeDock,
    compactDockForSave: u.compactDockForSave, findFirstEmptySlot: u.findFirstEmptySlot,
    persistState, mountController, renderDock: renderDockBridge,
    get theme() { return currentTheme; }, set theme(v) { currentTheme = v; },
    get pages() { return currentPages; }, set pages(v) { currentPages = u.normalizePages(v); },
    get dock() { return currentDock; }, set dock(v) { currentDock = u.normalizeDock(v); },
    get controller() { return currentController; },
    get folderCounter() { return folderCounter; }, set folderCounter(v) { folderCounter = v; },
    get openFolderCtx() { return openFolderCtx; }, set openFolderCtx(v) { openFolderCtx = v; }
  };

  global.LauncherAPI = Object.assign({}, global.LauncherAPI, {
    setTheme(theme) { currentTheme = theme || {}; mountController(true, true); },
    setPages(pages) {
      if (Array.isArray(pages)) {
        currentPages = u.normalizePages(pages);
        mountController(false, true);
        if (pages.length) u.removeStaticBootLoader();
      }
    },
    setDock(dock, resetDock = false) {
      currentDock = u.normalizeDock(dock);
      if (resetDock && global.LauncherDock && typeof global.LauncherDock.resetDelegation === "function") {
        global.LauncherDock.resetDelegation();
      }
      renderDockBridge();
      if (u.compactDockForSave(currentDock).length) u.removeStaticBootLoader();
    }
  });

  const bootInit = () => {
    tryHydrateFromBridge();
    mountController(true, false);
    if (u.compactDockForSave(currentDock).length) u.removeStaticBootLoader();
  };

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", bootInit, { once: true });
  else bootInit();
})(window);
