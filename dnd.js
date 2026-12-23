(function (global) {
  "use strict";

  if (global.__launcherDnDLoaded) return;
  global.__launcherDnDLoaded = true;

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
    const rx = rect.width * 0.34;
    const ry = rect.height * 0.34;
    return Math.abs(x - cx) <= rx && Math.abs(y - cy) <= ry;
  }

  function initDnD() {
    const host = global.__launcherHost;
    if (!host) return;

    let timer = null;
    let sourceMeta = null;
    let ghostEl = null;
    let dropTarget = null;
    let virtualSlot = null;
    let dropLockUntil = 0;
    let startX = 0;
    let startY = 0;
    let lastX = 0;
    let lastY = 0;
    let active = false;
    let folderCardRect = null;

    const state = { dragging: false, active: false, isDragging: false, suppressClick: false };
    global.__launcherDnD = state;

    function clearTimer() {
      if (timer) { clearTimeout(timer); timer = null; }
    }

    function clearTarget() {
      if (dropTarget && dropTarget.classList) {
        dropTarget.classList.remove("dnd-drop-target");
      }
      dropTarget = null;
      virtualSlot = null;
      const vEl = document.getElementById("launcherVirtualSlot");
      if (vEl) vEl.classList.remove("visible");
    }

    function destroyGhost() {
      document.body.classList.remove("launcher-dnd-active");
      if (ghostEl) { ghostEl.remove(); ghostEl = null; }
      if (sourceMeta && sourceMeta.el) sourceMeta.el.classList.remove("dnd-source-dragging");
      clearTarget();
      sourceMeta = null;
      folderCardRect = null;
    }

    function moveGhost(x, y) {
      if (!ghostEl) return;
      ghostEl.style.transform = `translate3d(${(x - 32).toFixed(1)}px, ${(y - 32).toFixed(1)}px, 0) scale(1.06)`;
    }

    function startDrag(x, y) {
      if (!sourceMeta) return;
      active = true;
      state.dragging = true;
      state.active = true;
      state.isDragging = true;
      state.suppressClick = true;
      global.__launcherDragging = true;
      document.body.classList.add("launcher-dnd-active");

      const ctrl = host.controller;
      if (ctrl && typeof ctrl.resetGesture === "function") ctrl.resetGesture();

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
    }

    function findActiveGridEl() {
      const vp = document.getElementById("viewport");
      if (!vp) return null;
      const grids = Array.from(vp.querySelectorAll(".fs-app-grid, [class$='-grid']"));
      const cx = (vp.clientWidth || window.innerWidth || 360) * 0.5;
      let best = null;
      let bestDist = Infinity;
      for (const g of grids) {
        const screen = g.closest(".fs-screen-face, [class$='-screen']");
        if (screen && getComputedStyle(screen).visibility === "hidden") continue;
        const r = g.getBoundingClientRect();
        if (r.width <= 0 || r.height <= 0) continue;
        const dist = Math.abs(r.left + r.width * 0.5 - cx);
        if (dist < bestDist) {
          bestDist = dist;
          best = g;
        }
      }
      return best;
    }

    function findDropTarget(x, y) {
      virtualSlot = null;
      const ctrl = host.controller;

      const dockEl = document.getElementById("dock");
      if (dockEl) {
        const r = dockEl.getBoundingClientRect();
        if (x >= r.left - 8 && x <= r.right + 8 && y >= r.top - 8 && y <= r.bottom + 8) {
          const slots = Array.from(dockEl.querySelectorAll(".dock-slot"));
          const hit = slots.find((sl) => {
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
          const col = Math.min(host.GRID_COLS - 1, Math.max(0, Math.floor(((x - gr.left) / gr.width) * host.GRID_COLS)));
          const row = Math.min(host.GRID_ROWS - 1, Math.max(0, Math.floor(((y - gr.top) / gr.height) * host.GRID_ROWS)));
          const slotIdx = row * host.GRID_COLS + col;
          const screen = gridEl.closest("[data-page-index]");
          const pageIdx = screen ? Number(screen.dataset.pageIndex) : (ctrl ? Math.round(ctrl.targetIndex) : 0);

          const cellW = gr.width / host.GRID_COLS;
          const cellH = gr.height / host.GRID_ROWS;
          const rect = {
            left: gr.left + col * cellW,
            top: gr.top + row * cellH,
            width: cellW,
            height: cellH
          };

          const existingEl = gridEl.querySelector(`[data-page="${pageIdx}"][data-slot="${slotIdx}"]`);
          if (existingEl && existingEl.dataset.empty !== "1") {
            if (sourceMeta && sourceMeta.kind === "grid" && sourceMeta.pageIdx === pageIdx && sourceMeta.slotIdx === slotIdx) {
              return null;
            }
            const iconEl = existingEl.querySelector("[class$='-app-icon']") || existingEl;
            const ir = iconEl.getBoundingClientRect();
            if (isInsideIconCore(x, y, ir)) return existingEl;
            virtualSlot = { pageIdx, slotIdx, rect };
            return { __virtual: true, pageIdx, slotIdx, rect };
          }

          virtualSlot = { pageIdx, slotIdx, rect };
          return { __virtual: true, pageIdx, slotIdx, rect };
        }
      }
      return null;
    }

    function showVirtualSlotHighlight(rect) {
      const vEl = ensureVirtualSlotEl();
      if (!rect) {
        vEl.classList.remove("visible");
        return;
      }
      vEl.style.left = `${(rect.left + 4).toFixed(1)}px`;
      vEl.style.top = `${(rect.top + 4).toFixed(1)}px`;
      vEl.style.width = `${Math.max(24, rect.width - 8).toFixed(1)}px`;
      vEl.style.height = `${Math.max(24, rect.height - 8).toFixed(1)}px`;
      vEl.classList.add("visible");
    }

    function extractSourceApp() {
      if (!sourceMeta) return null;
      if (sourceMeta.kind === "dock") {
        host.dock = host.normalizeDock(host.dock);
        const app = host.dock[sourceMeta.dockIdx];
        if (!app || app.__empty) return null;
        host.dock[sourceMeta.dockIdx] = { __empty: true };
        return app;
      }
      if (sourceMeta.kind === "folder") {
        const folder = host.pages[sourceMeta.folderPageIdx]?.apps?.[sourceMeta.folderSlotIdx];
        if (!host.isFolderItem(folder)) return null;
        const [app] = folder.apps.splice(sourceMeta.folderAppIdx, 1);
        if (global.LauncherFolders) {
          global.LauncherFolders.collapseSingleApp(sourceMeta.folderPageIdx, sourceMeta.folderSlotIdx);
        }
        return app;
      }
      const page = host.pages[sourceMeta.pageIdx];
      const app = page && page.apps && page.apps[sourceMeta.slotIdx];
      if (!app || app.__empty) return null;
      page.apps[sourceMeta.slotIdx] = { __empty: true };
      return app;
    }

    function commitDrop(target) {
      if (!sourceMeta) return;
      const ctrl = host.controller;
      const pages = host.normalizePages(host.pages);
      host.pages = pages;
      host.dock = host.normalizeDock(host.dock);

      const srcApp = extractSourceApp();
      if (!srcApp) return;

      if (!target) {
        if (sourceMeta.kind === "folder") {
          const slot = host.findFirstEmptySlot(pages, ctrl ? Math.round(ctrl.targetIndex) : 0);
          pages[slot.pageIdx].apps[slot.slotIdx] = srcApp;
          host.persistState();
          host.mountController(false, true);
        } else if (sourceMeta.kind === "dock") {
          host.renderDock();
          host.persistState();
        }
        return;
      }

      if (target.__virtual) {
        const { pageIdx, slotIdx } = target;
        if (!pages[pageIdx]) {
          pages[pageIdx] = { apps: Array.from({ length: host.GRID_SIZE }, () => ({ __empty: true })) };
        }
        const existing = pages[pageIdx].apps[slotIdx];
        if (existing && !existing.__empty) {
          const free = host.findFirstEmptySlot(pages, pageIdx);
          pages[free.pageIdx].apps[free.slotIdx] = srcApp;
        } else {
          pages[pageIdx].apps[slotIdx] = srcApp;
        }
        host.renderDock();
        host.persistState();
        host.mountController(false, true);
        return;
      }

      const isDockTarget = target.id === "dock" || target.classList.contains("dock-slot") || target.classList.contains("dock-item");
      const dstPageIdx = Number(target.dataset.page);
      const dstSlotIdx = Number(target.dataset.slot);
      const dstIsEmpty = target.dataset.empty === "1";

      if (isDockTarget) {
        if (host.isFolderItem(srcApp)) {
          const slot = host.findFirstEmptySlot(pages, ctrl ? Math.round(ctrl.targetIndex) : 0);
          pages[slot.pageIdx].apps[slot.slotIdx] = srcApp;
        } else {
          const rawDockIdx = Number(target.dataset.dockIdx);
          const insertAt = isNaN(rawDockIdx)
            ? host.dock.findIndex((a) => !a || a.__empty)
            : Math.max(0, Math.min(host.DOCK_SIZE - 1, rawDockIdx));
          const targetIdx = insertAt === -1 ? host.DOCK_SIZE - 1 : insertAt;

          const existingIdx = host.dock.findIndex((a) => a && !a.__empty && a.packageName === srcApp.packageName);
          const prevAtTarget = host.dock[targetIdx];
          if (existingIdx !== -1) host.dock[existingIdx] = { __empty: true };
          host.dock[targetIdx] = srcApp;

          if (prevAtTarget && !prevAtTarget.__empty && existingIdx !== targetIdx) {
            if (sourceMeta.kind === "grid" && pages[sourceMeta.pageIdx]) {
              pages[sourceMeta.pageIdx].apps[sourceMeta.slotIdx] = prevAtTarget;
            } else {
              const free = host.findFirstEmptySlot(pages, ctrl ? Math.round(ctrl.targetIndex) : 0);
              pages[free.pageIdx].apps[free.slotIdx] = prevAtTarget;
            }
          }
        }
        host.renderDock();
        host.persistState();
        host.mountController(false, true);
        return;
      }

      if (isNaN(dstPageIdx) || isNaN(dstSlotIdx) || !pages[dstPageIdx]) return;
      const dstApp = pages[dstPageIdx].apps[dstSlotIdx];

      if (!dstApp || dstApp.__empty || dstIsEmpty) {
        pages[dstPageIdx].apps[dstSlotIdx] = srcApp;
      } else if (host.isFolderItem(dstApp) && !host.isFolderItem(srcApp)) {
        dstApp.apps = dstApp.apps || [];
        if (!dstApp.apps.some((a) => a.packageName === srcApp.packageName)) {
          dstApp.apps.push(srcApp);
        }
      } else if (!host.isFolderItem(dstApp) && !host.isFolderItem(srcApp)) {
        const idx = host.folderCounter++;
        const title = `Папка ${idx}`;
        pages[dstPageIdx].apps[dstSlotIdx] = {
          type: "folder",
          id: `folder_${idx}`,
          title,
          label: title,
          apps: [dstApp, srcApp]
        };
      } else {
        pages[dstPageIdx].apps[dstSlotIdx] = srcApp;
        if (sourceMeta.kind === "grid" && pages[sourceMeta.pageIdx]) {
          pages[sourceMeta.pageIdx].apps[sourceMeta.slotIdx] = dstApp;
        }
      }

      host.renderDock();
      host.persistState();
      host.mountController(false, true);
    }

    function onDown(e) {
      if (e.target && e.target.closest("#eruda, .eruda-container")) return;
      const folderItem = e.target.closest(".folder-item");
      const dockItem = e.target.closest(".dock-item");
      const gridItem = e.target.closest("[class$='-app-item']:not(.is-empty)");
      const target = folderItem || dockItem || gridItem;
      if (!target) return;

      const pt = e.touches ? e.touches[0] : e;
      startX = pt.clientX;
      startY = pt.clientY;
      lastX = startX;
      lastY = startY;

      if (folderItem && host.openFolderCtx) {
        sourceMeta = {
          kind: "folder",
          folderPageIdx: host.openFolderCtx.pageIdx,
          folderSlotIdx: host.openFolderCtx.slotIdx,
          folderAppIdx: Number(folderItem.dataset.folderAppIdx),
          el: folderItem
        };
      } else if (dockItem) {
        sourceMeta = { kind: "dock", dockIdx: Number(dockItem.dataset.dockIdx), el: dockItem };
      } else {
        sourceMeta = {
          kind: "grid",
          pageIdx: Number(target.dataset.page),
          slotIdx: Number(target.dataset.slot),
          el: target
        };
      }

      clearTimer();
      timer = setTimeout(() => startDrag(startX, startY), 380);
    }

    function onMove(e) {
      const pt = e.touches ? e.touches[0] : e;
      lastX = pt.clientX;
      lastY = pt.clientY;

      if (!active) {
        if (timer && Math.hypot(pt.clientX - startX, pt.clientY - startY) > 12) clearTimer();
        return;
      }
      if (e.cancelable) e.preventDefault();
      moveGhost(pt.clientX, pt.clientY);

      if (sourceMeta && sourceMeta.kind === "folder" && folderCardRect) {
        const outside =
          pt.clientX < folderCardRect.left - 12 ||
          pt.clientX > folderCardRect.right + 12 ||
          pt.clientY < folderCardRect.top - 12 ||
          pt.clientY > folderCardRect.bottom + 12;
        if (outside) {
          folderCardRect = null;
          if (global.LauncherFolders) global.LauncherFolders.close();
        }
      }

      const now = performance.now();
      const nextTarget = findDropTarget(pt.clientX, pt.clientY);
      const sameVirtual =
        nextTarget &&
        nextTarget.__virtual &&
        virtualSlot &&
        nextTarget.pageIdx === virtualSlot.pageIdx &&
        nextTarget.slotIdx === virtualSlot.slotIdx;

      if (nextTarget !== dropTarget && !sameVirtual && (now >= dropLockUntil || !dropTarget)) {
        clearTarget();
        dropTarget = nextTarget;
        dropLockUntil = now + 70;
        if (dropTarget && dropTarget.__virtual) {
          showVirtualSlotHighlight(dropTarget.rect);
        } else if (dropTarget && dropTarget.classList) {
          dropTarget.classList.add("dnd-drop-target");
        }
      }
    }

    function onUp(e) {
      clearTimer();
      if (!active) {
        sourceMeta = null;
        return;
      }
      const pt = (e && e.changedTouches && e.changedTouches[0]) || e;
      const finalX = pt && typeof pt.clientX === "number" ? pt.clientX : lastX;
      const finalY = pt && typeof pt.clientY === "number" ? pt.clientY : lastY;
      const target = findDropTarget(finalX, finalY) || dropTarget;

      active = false;
      state.dragging = false;
      state.active = false;
      state.isDragging = false;
      global.__launcherDragging = false;
      commitDrop(target);
      destroyGhost();
      setTimeout(() => { state.suppressClick = false; }, 120);
    }

    document.addEventListener("touchstart", onDown, { passive: true });
    document.addEventListener("touchmove", onMove, { passive: false });
    document.addEventListener("touchend", onUp, { passive: true });
    document.addEventListener("touchcancel", onUp, { passive: true });
    document.addEventListener("mousedown", onDown);
    document.addEventListener("mousemove", onMove);
    document.addEventListener("mouseup", onUp);
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", initDnD, { once: true });
  } else {
    initDnD();
  }
})(window);
