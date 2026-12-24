(function (global) {
  "use strict";

  if (global.LauncherDnD) return;

  const {
    DEFAULT_PAGES,
    GRID_COLS,
    GRID_ROWS,
    GRID_SIZE,
    DOCK_SIZE,
    resolveAnimationType,
    isFolderItem,
    hideLoader,
    removeStaticBootLoader,
    normalizePages,
    normalizeDock,
    compactDockForSave,
    findFirstEmptySlot,
    createAnimationController
  } = global.LauncherCore;

  let currentTheme = null;
  let currentType = "cube";
  let currentPages = DEFAULT_PAGES;
  let currentController = null;
  let dndBound = false;

  function persistState() {
    if (global.LauncherDock) {
      global.LauncherDock.persistDock(currentPages);
    }
  }

  function ensureVirtualSlotEl() {
    let el = document.getElementById("launcherVirtualSlot");
    if (!el) {
      el = document.createElement("div");
      el.id = "launcherVirtualSlot";
      el.className = "dnd-virtual-slot";
      document.body.appendChild(el);
    }
    return el;
  }

  function isInsideIconCore(x, y, rect) {
    const cx = rect.left + rect.width * 0.5;
    const cy = rect.top + rect.height * 0.45;
    return Math.abs(x - cx) <= rect.width * 0.34 && Math.abs(y - cy) <= rect.height * 0.34;
  }

  function ensureBuiltInDnD() {
    if (dndBound || global.__launcherExternalDnD) return;
    dndBound = true;

    let timer = null, sourceMeta = null, ghostEl = null, dropTarget = null, virtualSlot = null;
    let dropLockUntil = 0, startX = 0, startY = 0, lastX = 0, lastY = 0, active = false, folderCardRect = null;

    const state = { dragging: false, active: false, isDragging: false, suppressClick: false };
    global.__launcherDnD = state;

    const clearTimer = () => { if (timer) { clearTimeout(timer); timer = null; } };
    const clearTarget = () => {
      if (dropTarget && dropTarget.classList) dropTarget.classList.remove("dnd-drop-target");
      dropTarget = null;
      virtualSlot = null;
      const vEl = document.getElementById("launcherVirtualSlot");
      if (vEl) vEl.classList.remove("visible");
    };

    const destroyGhost = () => {
      document.body.classList.remove("launcher-dnd-active");
      if (ghostEl) { ghostEl.remove(); ghostEl = null; }
      if (sourceMeta && sourceMeta.el) sourceMeta.el.classList.remove("dnd-source-dragging");
      clearTarget();
      sourceMeta = null;
      folderCardRect = null;
    };

    const moveGhost = (x, y) => {
      if (!ghostEl) return;
      ghostEl.style.transform = `translate3d(${(x - 32).toFixed(1)}px, ${(y - 32).toFixed(1)}px, 0) scale(1.06)`;
    };

    const startDrag = (x, y) => {
      if (!sourceMeta || global.__launcherExternalDnD) return;
      active = state.dragging = state.active = state.isDragging = state.suppressClick = true;
      global.__launcherDragging = true;
      document.body.classList.add("launcher-dnd-active");
      if (currentController && typeof currentController.resetGesture === "function") currentController.resetGesture();
      if (sourceMeta.kind === "folder") {
        const card = document.querySelector("#launcherFolderModal .folder-card");
        folderCardRect = card ? card.getBoundingClientRect() : null;
      }
      sourceMeta.el.classList.add("dnd-source-dragging");
      ghostEl = document.createElement("div");
      ghostEl.className = "dnd-ghost is-dragging";
      const iconHtml = sourceMeta.el.querySelector("[class$='-app-icon'], .dock-icon, .folder-icon");
      ghostEl.innerHTML = iconHtml ? iconHtml.innerHTML : (sourceMeta.el.dataset.label || "?").slice(0, 1);
      document.body.appendChild(ghostEl);
      moveGhost(x, y);
      if (navigator.vibrate) { try { navigator.vibrate(18); } catch (_) {} }
    };

    const findActiveGridEl = () => {
      const vp = document.getElementById("viewport");
      if (!vp) return null;
      const grids = Array.from(vp.querySelectorAll(".fs-app-grid, [class$='-grid']"));
      const cx = (vp.clientWidth || window.innerWidth || 360) * 0.5;
      let best = null, bestDist = Infinity;
      for (const g of grids) {
        const screen = g.closest(".fs-screen-face, [class$='-screen']");
        if (screen && getComputedStyle(screen).visibility === "hidden") continue;
        const r = g.getBoundingClientRect();
        if (r.width <= 0 || r.height <= 0) continue;
        const dist = Math.abs(r.left + r.width * 0.5 - cx);
        if (dist < bestDist) { bestDist = dist; best = g; }
      }
      return best;
    };

    const findDropTarget = (x, y) => {
      virtualSlot = null;
      const dockEl = document.getElementById("dock");
      if (dockEl) {
        const r = dockEl.getBoundingClientRect();
        if (x >= r.left - 8 && x <= r.right + 8 && y >= r.top - 8 && y <= r.bottom + 8) {
          const hit = Array.from(dockEl.querySelectorAll(".dock-slot")).find((sl) => {
            const sr = sl.getBoundingClientRect();
            return x >= sr.left - 6 && x <= sr.right + 6 && y >= sr.top - 6 && y <= sr.bottom + 6;
          });
          return hit || dockEl;
        }
      }

      const gridEl = findActiveGridEl();
      if (gridEl) {
        const gr = gridEl.getBoundingClientRect();
        if (x >= gr.left && x <= gr.right && y >= gr.top && y <= gr.bottom) {
          const col = Math.min(GRID_COLS - 1, Math.max(0, Math.floor(((x - gr.left) / gr.width) * GRID_COLS)));
          const row = Math.min(GRID_ROWS - 1, Math.max(0, Math.floor(((y - gr.top) / gr.height) * GRID_ROWS)));
          const slotIdx = row * GRID_COLS + col;
          const screen = gridEl.closest("[data-page-index]");
          const pageIdx = screen ? Number(screen.dataset.pageIndex) : (currentController ? Math.round(currentController.targetIndex) : 0);
          const cellW = gr.width / GRID_COLS, cellH = gr.height / GRID_ROWS;
          const rect = { left: gr.left + col * cellW, top: gr.top + row * cellH, width: cellW, height: cellH };

          const existingEl = gridEl.querySelector(`[data-page="${pageIdx}"][data-slot="${slotIdx}"]`);
          if (existingEl && existingEl.dataset.empty !== "1") {
            if (sourceMeta && sourceMeta.kind === "grid" && sourceMeta.pageIdx === pageIdx && sourceMeta.slotIdx === slotIdx) return null;
            const iconEl = existingEl.querySelector("[class$='-app-icon']") || existingEl;
            if (isInsideIconCore(x, y, iconEl.getBoundingClientRect())) return existingEl;
          }
          virtualSlot = { pageIdx, slotIdx, rect };
          return { __virtual: true, pageIdx, slotIdx, rect };
        }
      }
      return null;
    };

    const showVirtualSlotHighlight = (rect) => {
      const vEl = ensureVirtualSlotEl();
      if (!rect) { vEl.classList.remove("visible"); return; }
      vEl.style.left = `${(rect.left + 4).toFixed(1)}px`;
      vEl.style.top = `${(rect.top + 4).toFixed(1)}px`;
      vEl.style.width = `${Math.max(24, rect.width - 8).toFixed(1)}px`;
      vEl.style.height = `${Math.max(24, rect.height - 8).toFixed(1)}px`;
      vEl.classList.add("visible");
    };

    const extractSourceApp = () => {
      const dockSlots = global.LauncherDock.getSlots();
      if (sourceMeta.kind === "dock") {
        const app = dockSlots[sourceMeta.dockIdx];
        if (!app || app.__empty) return null;
        dockSlots[sourceMeta.dockIdx] = { __empty: true };
        return app;
      }
      if (sourceMeta.kind === "folder") {
        const folder = currentPages[sourceMeta.folderPageIdx]?.apps?.[sourceMeta.folderSlotIdx];
        if (!isFolderItem(folder)) return null;
        const [app] = folder.apps.splice(sourceMeta.folderAppIdx, 1);
        global.LauncherFolders.collapseSingleAppFolder(sourceMeta.folderPageIdx, sourceMeta.folderSlotIdx);
        return app;
      }
      const page = currentPages[sourceMeta.pageIdx];
      const app = page && page.apps && page.apps[sourceMeta.slotIdx];
      if (!app || app.__empty) return null;
      page.apps[sourceMeta.slotIdx] = { __empty: true };
      return app;
    };

    const commitDrop = (target) => {
      if (!sourceMeta) return;
      currentPages = normalizePages(currentPages);
      const dockSlots = global.LauncherDock.getSlots();
      const srcApp = extractSourceApp();
      if (!srcApp) return;

      const fallbackPage = currentController ? Math.round(currentController.targetIndex) : 0;

      if (!target) {
        if (sourceMeta.kind === "folder") {
          const slot = findFirstEmptySlot(currentPages, fallbackPage);
          currentPages[slot.pageIdx].apps[slot.slotIdx] = srcApp;
          persistState();
          mountController(false, true);
        } else if (sourceMeta.kind === "dock") {
          global.LauncherDock.render();
          persistState();
        }
        return;
      }

      if (target.__virtual) {
        const { pageIdx, slotIdx } = target;
        if (!currentPages[pageIdx]) currentPages[pageIdx] = { apps: Array.from({ length: GRID_SIZE }, () => ({ __empty: true })) };
        const existing = currentPages[pageIdx].apps[slotIdx];
        const dst = existing && !existing.__empty ? findFirstEmptySlot(currentPages, pageIdx) : { pageIdx, slotIdx };
        currentPages[dst.pageIdx].apps[dst.slotIdx] = srcApp;
        global.LauncherDock.render();
        persistState();
        mountController(false, true);
        return;
      }

      const isDockTarget = target.id === "dock" || target.classList.contains("dock-slot") || target.classList.contains("dock-item");
      if (isDockTarget) {
        if (isFolderItem(srcApp)) {
          const slot = findFirstEmptySlot(currentPages, fallbackPage);
          currentPages[slot.pageIdx].apps[slot.slotIdx] = srcApp;
        } else {
          const rawDockIdx = Number(target.dataset.dockIdx);
          const insertAt = isNaN(rawDockIdx) ? dockSlots.findIndex((a) => !a || a.__empty) : Math.max(0, Math.min(DOCK_SIZE - 1, rawDockIdx));
          const targetIdx = insertAt === -1 ? DOCK_SIZE - 1 : insertAt;
          const existingIdx = dockSlots.findIndex((a) => a && !a.__empty && a.packageName === srcApp.packageName);
          const prevAtTarget = dockSlots[targetIdx];
          if (existingIdx !== -1) dockSlots[existingIdx] = { __empty: true };
          dockSlots[targetIdx] = srcApp;
          if (prevAtTarget && !prevAtTarget.__empty && existingIdx !== targetIdx) {
            if (sourceMeta.kind === "grid" && currentPages[sourceMeta.pageIdx]) {
              currentPages[sourceMeta.pageIdx].apps[sourceMeta.slotIdx] = prevAtTarget;
            } else {
              const free = findFirstEmptySlot(currentPages, fallbackPage);
              currentPages[free.pageIdx].apps[free.slotIdx] = prevAtTarget;
            }
          }
        }
        global.LauncherDock.render();
        persistState();
        mountController(false, true);
        return;
      }

      const dstPageIdx = Number(target.dataset.page);
      const dstSlotIdx = Number(target.dataset.slot);
      if (isNaN(dstPageIdx) || isNaN(dstSlotIdx) || !currentPages[dstPageIdx]) return;
      const dstApp = currentPages[dstPageIdx].apps[dstSlotIdx];

      if (!dstApp || dstApp.__empty || target.dataset.empty === "1") {
        currentPages[dstPageIdx].apps[dstSlotIdx] = srcApp;
      } else if (isFolderItem(dstApp) && !isFolderItem(srcApp)) {
        dstApp.apps = dstApp.apps || [];
        if (!dstApp.apps.some((a) => a.packageName === srcApp.packageName)) dstApp.apps.push(srcApp);
      } else if (!isFolderItem(dstApp) && !isFolderItem(srcApp)) {
        const title = `Папка ${global.LauncherFolders.nextCounter()}`;
        currentPages[dstPageIdx].apps[dstSlotIdx] = { type: "folder", id: "folder_" + (global.LauncherFolders.nextCounter() - 1), title, label: title, apps: [dstApp, srcApp] };
      } else {
        currentPages[dstPageIdx].apps[dstSlotIdx] = srcApp;
        if (sourceMeta.kind === "grid" && currentPages[sourceMeta.pageIdx]) currentPages[sourceMeta.pageIdx].apps[sourceMeta.slotIdx] = dstApp;
      }
      global.LauncherDock.render();
      persistState();
      mountController(false, true);
    };

    const onDown = (e) => {
      if (global.__launcherExternalDnD || (e.target && e.target.closest("#eruda, .eruda-container"))) return;
      const folderItem = e.target.closest(".folder-item");
      const dockItem = e.target.closest(".dock-item");
      const gridItem = e.target.closest("[class$='-app-item']:not(.is-empty)");
      const target = folderItem || dockItem || gridItem;
      if (!target) return;

      const pt = e.touches ? e.touches[0] : e;
      startX = lastX = pt.clientX;
      startY = lastY = pt.clientY;
      const folderCtx = global.LauncherFolders.getContext();

      if (folderItem && folderCtx) {
        sourceMeta = { kind: "folder", folderPageIdx: folderCtx.pageIdx, folderSlotIdx: folderCtx.slotIdx, folderAppIdx: Number(folderItem.dataset.folderAppIdx), el: folderItem };
      } else if (dockItem) {
        sourceMeta = { kind: "dock", dockIdx: Number(dockItem.dataset.dockIdx), el: dockItem };
      } else {
        sourceMeta = { kind: "grid", pageIdx: Number(target.dataset.page), slotIdx: Number(target.dataset.slot), el: target };
      }
      clearTimer();
      timer = setTimeout(() => startDrag(startX, startY), 380);
    };

    const onMove = (e) => {
      if (global.__launcherExternalDnD) return;
      const pt = e.touches ? e.touches[0] : e;
      lastX = pt.clientX; lastY = pt.clientY;
      if (!active) { if (timer && Math.hypot(pt.clientX - startX, pt.clientY - startY) > 12) clearTimer(); return; }
      if (e.cancelable) e.preventDefault();
      moveGhost(pt.clientX, pt.clientY);

      if (sourceMeta && sourceMeta.kind === "folder" && folderCardRect) {
        const outside = pt.clientX < folderCardRect.left - 12 || pt.clientX > folderCardRect.right + 12 || pt.clientY < folderCardRect.top - 12 || pt.clientY > folderCardRect.bottom + 12;
        if (outside) { folderCardRect = null; global.LauncherFolders.closeModal(); }
      }

      const now = performance.now();
      const nextTarget = findDropTarget(pt.clientX, pt.clientY);
      const sameVirtual = nextTarget && nextTarget.__virtual && virtualSlot && nextTarget.pageIdx === virtualSlot.pageIdx && nextTarget.slotIdx === virtualSlot.slotIdx;
      if (nextTarget !== dropTarget && !sameVirtual && (now >= dropLockUntil || !dropTarget)) {
        clearTarget();
        dropTarget = nextTarget;
        dropLockUntil = now + 70;
        if (dropTarget && dropTarget.__virtual) showVirtualSlotHighlight(dropTarget.rect);
        else if (dropTarget && dropTarget.classList) dropTarget.classList.add("dnd-drop-target");
      }
    };

    const onUp = (e) => {
      clearTimer();
      if (!active) { sourceMeta = null; return; }
      const pt = (e && e.changedTouches && e.changedTouches[0]) || e;
      const target = findDropTarget(pt && typeof pt.clientX === "number" ? pt.clientX : lastX, pt && typeof pt.clientY === "number" ? pt.clientY : lastY) || dropTarget;
      active = state.dragging = state.active = state.isDragging = false;
      global.__launcherDragging = false;
      commitDrop(target);
      destroyGhost();
      setTimeout(() => { state.suppressClick = false; }, 120);
    };

    document.addEventListener("touchstart", onDown, { passive: true });
    document.addEventListener("touchmove", onMove, { passive: false });
    document.addEventListener("touchend", onUp, { passive: true });
    document.addEventListener("touchcancel", onUp, { passive: true });
    document.addEventListener("mousedown", onDown);
    document.addEventListener("mousemove", onMove);
    document.addEventListener("mouseup", onUp);
  }

  function mountController(forceRecreate = false, keepIndex = true) {
    const viewport = document.getElementById("viewport");
    if (!viewport) return;
    const pageDots = document.getElementById("pageDots");
    const nextType = resolveAnimationType(currentTheme);
    const prevIndex = currentController ? Math.round(currentController.targetIndex) : 0;

    if (!currentController || forceRecreate || nextType !== currentType) {
      if (currentController && typeof currentController.stop === "function") currentController.stop();
      currentType = nextType;
      currentController = createAnimationController(nextType, {
        viewport,
        pageDots,
        pages: currentPages,
        theme: currentTheme || {},
        onLaunchApp: (app) => {
          if (global.AndroidBridge && global.AndroidBridge.launchApp) global.AndroidBridge.launchApp(app.packageName || "", app.label || "");
        },
        onOpenFolder: (folder, pageIdx, slotIdx) => global.LauncherFolders.openModal(folder, pageIdx, slotIdx)
      });
      global.__launcherController = currentController;
      currentController.start(keepIndex ? prevIndex : 0);
    } else {
      currentController.theme = currentTheme || {};
      currentController.setPages(currentPages, keepIndex);
    }
    global.LauncherDock.render();
    ensureBuiltInDnD();
  }

  function tryHydrateThemeFromBridge() {
    const bridge = global.AndroidBridge;
    if (!bridge || typeof bridge.getAppliedTheme !== "function") return;
    try {
      const raw = bridge.getAppliedTheme();
      const parsed = typeof raw === "string" ? JSON.parse(raw) : raw;
      if (parsed && typeof parsed === "object") currentTheme = parsed;
    } catch (_) {}
  }

  global.LauncherFolders.configure({
    getPages: () => currentPages,
    persist: persistState,
    remount: mountController
  });

  global.LauncherAPI = Object.assign({}, global.LauncherAPI, {
    setTheme(theme) { currentTheme = theme || {}; mountController(true, true); },
    setPages(pages) {
      if (Array.isArray(pages)) {
        currentPages = normalizePages(pages);
        mountController(false, true);
        if (pages.length) removeStaticBootLoader();
      }
    },
    setDock(dock, resetDock = false) {
      global.LauncherDock.setSlots(dock, resetDock);
      if (compactDockForSave(global.LauncherDock.getSlots()).length) removeStaticBootLoader();
    }
  });

  const bootInit = () => {
    tryHydrateThemeFromBridge();
    global.LauncherDock.hydrateFromBridge();
    mountController(true, false);
    ensureBuiltInDnD();
    if (compactDockForSave(global.LauncherDock.getSlots()).length) removeStaticBootLoader();
  };

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", bootInit, { once: true });
  } else {
    bootInit();
  }

  global.LauncherDnD = { mountController, persistState };
})(window);
