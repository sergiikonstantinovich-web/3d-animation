(function (global) {
  "use strict";

  if (global.LauncherDnD) return;
  const Core = global.LauncherCore;
  if (!Core) return;

  const {
    GRID_COLS, GRID_ROWS, GRID_SIZE, DOCK_SIZE,
    resolveAnimationType, isFolderItem, normalizePages, compactDockForSave,
    findFirstEmptySlot, removeStaticBootLoader, createAnimationController, store
  } = Core;

  class DnDController {
    constructor() {
      this.currentType = "cube";
      this.bound = false;
      this.timer = null;
      this.sourceMeta = null;
      this.sourceIsFolder = false;
      this.ghostEl = null;
      this.dropTarget = null;
      this.virtualSlot = null;
      this.startX = 0;
      this.startY = 0;
      this.lastX = 0;
      this.lastY = 0;
      this.active = false;
      this.folderCardRect = null;
      this.state = { dragging: false, active: false, isDragging: false, suppressClick: false };
      global.__launcherDnD = this.state;

      store.on("mount", ({ forceRecreate, keepIndex }) => this.mount(forceRecreate, keepIndex));
    }

    ensureVirtualSlotEl() {
      let el = document.getElementById("launcherVirtualSlot");
      if (!el) {
        el = document.createElement("div");
        el.id = "launcherVirtualSlot";
        el.className = "dnd-virtual-slot";
        document.body.appendChild(el);
      }
      return el;
    }

    isInsideIconCore(x, y, rect) {
      const cx = rect.left + rect.width * 0.5;
      const cy = rect.top + rect.height * 0.45;
      return Math.abs(x - cx) <= rect.width * 0.36 && Math.abs(y - cy) <= rect.height * 0.36;
    }

    clearTimer() {
      if (this.timer) {
        clearTimeout(this.timer);
        this.timer = null;
      }
    }

    setEmptySlotsHighlight(enabled) {
      document.querySelectorAll(".dnd-empty-hint").forEach((el) => el.classList.remove("dnd-empty-hint"));
      if (!enabled) return;
      const gridEl = this.findActiveGridEl();
      if (!gridEl) return;
      gridEl.querySelectorAll("[class$='-app-item'].is-empty").forEach((el) => {
        el.classList.add("dnd-empty-hint");
      });
    }

    clearTarget() {
      document.querySelectorAll(".dnd-drop-target, .dnd-drop-invalid").forEach((el) => {
        el.classList.remove("dnd-drop-target", "dnd-drop-invalid");
      });
      this.dropTarget = null;
      this.virtualSlot = null;
      const vEl = document.getElementById("launcherVirtualSlot");
      if (vEl) vEl.classList.remove("visible", "is-invalid");
    }

    destroyGhost() {
      document.body.classList.remove("launcher-dnd-active", "launcher-dnd-folder");
      this.setEmptySlotsHighlight(false);
      if (this.ghostEl) {
        this.ghostEl.remove();
        this.ghostEl = null;
      }
      if (this.sourceMeta?.el) {
        this.sourceMeta.el.classList.remove("dnd-source-dragging");
      }
      this.clearTarget();
      this.sourceMeta = null;
      this.sourceIsFolder = false;
      this.folderCardRect = null;
      if (typeof store.setDraggingFolder === "function") store.setDraggingFolder(false);
    }

    moveGhost(x, y) {
      if (!this.ghostEl) return;
      this.ghostEl.style.transform = `translate3d(${(x - 32).toFixed(1)}px,${(y - 32).toFixed(1)}px,0) scale(1.06)`;
    }

    isSourceFolderMeta(meta) {
      if (!meta || meta.kind !== "grid") return false;
      if (!Number.isFinite(meta.pageIdx) || !Number.isFinite(meta.slotIdx)) return false;
      const item = store.pages[meta.pageIdx]?.apps?.[meta.slotIdx];
      return isFolderItem(item) || Boolean(meta.el?.classList.contains("is-folder"));
    }

    startDrag(x, y) {
      if (!this.sourceMeta || global.__launcherExternalDnD) return;
      this.sourceIsFolder = this.isSourceFolderMeta(this.sourceMeta);
      if (typeof store.setDraggingFolder === "function") store.setDraggingFolder(this.sourceIsFolder);

      this.active = true;
      this.state.dragging = true;
      this.state.active = true;
      this.state.isDragging = true;
      this.state.suppressClick = true;
      global.__launcherDragging = true;

      if (store.controller?.resetGesture) store.controller.resetGesture();
      if (this.sourceMeta.kind === "folder") {
        const card = document.querySelector("#launcherFolderModal .folder-card");
        this.folderCardRect = card ? card.getBoundingClientRect() : null;
      }

      document.body.classList.add("launcher-dnd-active");
      if (this.sourceIsFolder) document.body.classList.add("launcher-dnd-folder");
      this.setEmptySlotsHighlight(true);

      this.sourceMeta.el.classList.add("dnd-source-dragging");
      this.ghostEl = document.createElement("div");
      this.ghostEl.className = "dnd-ghost is-dragging";
      const iconHtml = this.sourceMeta.el.querySelector("[class$='-app-icon'], .dock-icon, .folder-icon");
      this.ghostEl.innerHTML = iconHtml ? iconHtml.innerHTML : (this.sourceMeta.el.dataset.label || "?").slice(0, 1);
      document.body.appendChild(this.ghostEl);
      this.moveGhost(x, y);
      if (navigator.vibrate) {
        try { navigator.vibrate(18); } catch (_) {}
      }
    }

    findActiveGridEl() {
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

    findDropTarget(x, y) {
      this.virtualSlot = null;
      const isFolderDrag = this.sourceIsFolder;

      const dockEl = document.getElementById("dock");
      if (dockEl) {
        const r = dockEl.getBoundingClientRect();
        if (x >= r.left - 8 && x <= r.right + 8 && y >= r.top - 8 && y <= r.bottom + 8) {
          if (isFolderDrag) return { __invalid: true, el: dockEl };
          const hit = Array.from(dockEl.querySelectorAll(".dock-slot")).find((sl) => {
            const sr = sl.getBoundingClientRect();
            return x >= sr.left - 6 && x <= sr.right + 6 && y >= sr.top - 6 && y <= sr.bottom + 6;
          });
          return hit || dockEl;
        }
      }

      const gridEl = this.findActiveGridEl();
      if (gridEl) {
        const gr = gridEl.getBoundingClientRect();
        if (x >= gr.left && x <= gr.right && y >= gr.top && y <= gr.bottom) {
          const col = Math.min(GRID_COLS - 1, Math.max(0, Math.floor(((x - gr.left) / gr.width) * GRID_COLS)));
          const row = Math.min(GRID_ROWS - 1, Math.max(0, Math.floor(((y - gr.top) / gr.height) * GRID_ROWS)));
          const slotIdx = row * GRID_COLS + col;
          const screen = gridEl.closest("[data-page-index]");
          const pageIdx = screen
            ? Number(screen.dataset.pageIndex)
            : (store.controller ? Math.round(store.controller.targetIndex) : 0);

          const cellW = gr.width / GRID_COLS;
          const cellH = gr.height / GRID_ROWS;
          const rect = { left: gr.left + col * cellW, top: gr.top + row * cellH, width: cellW, height: cellH };

          const sameCell =
            this.sourceMeta?.kind === "grid" &&
            this.sourceMeta.pageIdx === pageIdx &&
            this.sourceMeta.slotIdx === slotIdx;

          const existingEl = gridEl.querySelector(`[data-page="${pageIdx}"][data-slot="${slotIdx}"]`);
          const dstApp = store.pages[pageIdx]?.apps?.[slotIdx];
          const isEmptySlot = !dstApp || dstApp.__empty || existingEl?.dataset.empty === "1";

          if (isFolderDrag) {
            if (sameCell) return null;
            if (!isEmptySlot) {
              return { __invalid: true, el: existingEl || null, rect };
            }
            this.virtualSlot = { pageIdx, slotIdx, rect };
            return { __virtual: true, pageIdx, slotIdx, rect, el: existingEl || null };
          }

          if (existingEl && existingEl.dataset.empty !== "1") {
            if (sameCell) return null;
            const iconEl = existingEl.querySelector("[class$='-app-icon']") || existingEl;
            if (this.isInsideIconCore(x, y, iconEl.getBoundingClientRect())) return existingEl;
            return null;
          }

          this.virtualSlot = { pageIdx, slotIdx, rect };
          return { __virtual: true, pageIdx, slotIdx, rect, el: existingEl || null };
        }
      }
      return null;
    }

    showVirtualSlotHighlight(rect, invalid = false) {
      const vEl = this.ensureVirtualSlotEl();
      if (!rect) {
        vEl.classList.remove("visible", "is-invalid");
        return;
      }
      vEl.style.left = `${(rect.left + 4).toFixed(1)}px`;
      vEl.style.top = `${(rect.top + 4).toFixed(1)}px`;
      vEl.style.width = `${Math.max(24, rect.width - 8).toFixed(1)}px`;
      vEl.style.height = `${Math.max(24, rect.height - 8).toFixed(1)}px`;
      vEl.classList.toggle("is-invalid", Boolean(invalid));
      vEl.classList.add("visible");
    }

    applyTargetHighlight(target) {
      this.clearTarget();
      this.dropTarget = target;
      if (!target) return;

      if (target.__invalid) {
        if (target.el?.classList) target.el.classList.add("dnd-drop-invalid");
        return;
      }
      if (target.__virtual) {
        this.showVirtualSlotHighlight(target.rect, false);
        if (target.el?.classList) target.el.classList.add("dnd-drop-target");
        return;
      }
      if (target.classList) target.classList.add("dnd-drop-target");
    }

    removeDuplicatePackageFromPages(pkg, keepPageIdx, keepSlotIdx) {
      if (!pkg) return;
      for (let p = 0; p < store.pages.length; p++) {
        const apps = store.pages[p]?.apps;
        if (!Array.isArray(apps)) continue;
        for (let s = 0; s < apps.length; s++) {
          if (p === keepPageIdx && s === keepSlotIdx) continue;
          const item = apps[s];
          if (item && !item.__empty && !isFolderItem(item) && item.packageName === pkg) {
            apps[s] = { __empty: true };
          }
        }
      }
    }

    extractSourceApp() {
      if (!this.sourceMeta) return null;
      if (this.sourceMeta.kind === "dock") {
        const app = store.dock[this.sourceMeta.dockIdx];
        if (!app || app.__empty) return null;
        store.dock[this.sourceMeta.dockIdx] = { __empty: true };
        return app;
      }
      if (this.sourceMeta.kind === "folder") {
        const folder = store.pages[this.sourceMeta.folderPageIdx]?.apps?.[this.sourceMeta.folderSlotIdx];
        if (!isFolderItem(folder)) return null;
        const [app] = folder.apps.splice(this.sourceMeta.folderAppIdx, 1);
        global.LauncherFolders?.collapseSingleAppFolder(this.sourceMeta.folderPageIdx, this.sourceMeta.folderSlotIdx);
        return app;
      }
      const app = store.pages[this.sourceMeta.pageIdx]?.apps?.[this.sourceMeta.slotIdx];
      if (!app || app.__empty) return null;
      store.pages[this.sourceMeta.pageIdx].apps[this.sourceMeta.slotIdx] = { __empty: true };
      return app;
    }

    commitDrop(target) {
      if (!this.sourceMeta || target?.__invalid) return;

      store.pages = normalizePages(store.pages);
      const fallbackPage = store.controller ? Math.round(store.controller.targetIndex) : 0;

      if (this.sourceIsFolder) {
        if (!target || !target.__virtual) return;
        const { pageIdx, slotIdx } = target;
        if (this.sourceMeta.kind === "grid" && this.sourceMeta.pageIdx === pageIdx && this.sourceMeta.slotIdx === slotIdx) return;
        if (!store.pages[pageIdx]) {
          store.pages[pageIdx] = { apps: Array.from({ length: GRID_SIZE }, () => ({ __empty: true })) };
        }
        const dstApp = store.pages[pageIdx].apps[slotIdx];
        if (dstApp && !dstApp.__empty) return;

        const folderObj = this.extractSourceApp();
        if (!folderObj) return;
        store.pages[pageIdx].apps[slotIdx] = folderObj;
        global.LauncherDock?.render();
        store.persist(true);
        this.mount(false, true);
        return;
      }

      const srcApp = this.extractSourceApp();
      if (!srcApp) return;

      if (!target) {
        if (this.sourceMeta.kind === "folder") {
          const slot = findFirstEmptySlot(store.pages, fallbackPage);
          store.pages[slot.pageIdx].apps[slot.slotIdx] = srcApp;
          store.persist(true);
          this.mount(false, true);
        } else if (this.sourceMeta.kind === "dock") {
          global.LauncherDock?.render();
          store.persist(false);
        }
        return;
      }

      if (target.__virtual) {
        const { pageIdx, slotIdx } = target;
        if (!store.pages[pageIdx]) {
          store.pages[pageIdx] = { apps: Array.from({ length: GRID_SIZE }, () => ({ __empty: true })) };
        }
        const dst = store.pages[pageIdx].apps[slotIdx] && !store.pages[pageIdx].apps[slotIdx].__empty
          ? findFirstEmptySlot(store.pages, pageIdx)
          : { pageIdx, slotIdx };
        store.pages[dst.pageIdx].apps[dst.slotIdx] = srcApp;
        this.removeDuplicatePackageFromPages(srcApp.packageName, dst.pageIdx, dst.slotIdx);
        global.LauncherDock?.render();
        store.persist(true);
        this.mount(false, true);
        return;
      }

      const isDockTarget = target.id === "dock" || target.classList.contains("dock-slot") || target.classList.contains("dock-item");
      if (isDockTarget) {
        if (isFolderItem(srcApp)) {
          const slot = findFirstEmptySlot(store.pages, fallbackPage);
          store.pages[slot.pageIdx].apps[slot.slotIdx] = srcApp;
        } else {
          const rawDockIdx = Number(target.dataset.dockIdx);
          const insertAt = isNaN(rawDockIdx)
            ? store.dock.findIndex((a) => !a || a.__empty)
            : Math.max(0, Math.min(DOCK_SIZE - 1, rawDockIdx));
          const targetIdx = insertAt === -1 ? DOCK_SIZE - 1 : insertAt;
          const existingIdx = store.dock.findIndex((a) => a && !a.__empty && a.packageName === srcApp.packageName);
          const prevAtTarget = store.dock[targetIdx];
          if (existingIdx !== -1) store.dock[existingIdx] = { __empty: true };
          store.dock[targetIdx] = srcApp;
          if (prevAtTarget && !prevAtTarget.__empty && existingIdx !== targetIdx) {
            if (this.sourceMeta.kind === "grid" && store.pages[this.sourceMeta.pageIdx]) {
              store.pages[this.sourceMeta.pageIdx].apps[this.sourceMeta.slotIdx] = prevAtTarget;
            } else {
              const free = findFirstEmptySlot(store.pages, fallbackPage);
              store.pages[free.pageIdx].apps[free.slotIdx] = prevAtTarget;
            }
          }
        }
        global.LauncherDock?.render();
        store.persist(true);
        this.mount(false, true);
        return;
      }

      const dstPageIdx = Number(target.dataset.page);
      const dstSlotIdx = Number(target.dataset.slot);
      if (isNaN(dstPageIdx) || isNaN(dstSlotIdx) || !store.pages[dstPageIdx]) return;
      const dstApp = store.pages[dstPageIdx].apps[dstSlotIdx];

      if (!dstApp || dstApp.__empty || target.dataset.empty === "1") {
        store.pages[dstPageIdx].apps[dstSlotIdx] = srcApp;
        this.removeDuplicatePackageFromPages(srcApp.packageName, dstPageIdx, dstSlotIdx);
      } else if (isFolderItem(dstApp) && !isFolderItem(srcApp)) {
        dstApp.apps = dstApp.apps || [];
        if (!dstApp.apps.some((a) => a.packageName === srcApp.packageName)) dstApp.apps.push(srcApp);
      } else if (!isFolderItem(dstApp) && !isFolderItem(srcApp)) {
        const meta = store.nextFolderId();
        store.pages[dstPageIdx].apps[dstSlotIdx] = {
          type: "folder",
          id: `folder_${meta.id}`,
          title: meta.title,
          label: meta.title,
          apps: [dstApp, srcApp]
        };
      } else {
        store.pages[dstPageIdx].apps[dstSlotIdx] = srcApp;
        if (this.sourceMeta.kind === "grid" && store.pages[this.sourceMeta.pageIdx]) {
          store.pages[this.sourceMeta.pageIdx].apps[this.sourceMeta.slotIdx] = dstApp;
        }
      }

      global.LauncherDock?.render();
      store.persist(true);
      this.mount(false, true);
    }

    bindEvents() {
      if (this.bound || global.__launcherExternalDnD) return;
      this.bound = true;

      const onDown = (e) => {
        if (global.__launcherExternalDnD || e.target?.closest("#eruda, .eruda-container")) return;
        const target = e.target.closest(".folder-item, .dock-item, [class$='-app-item']:not(.is-empty)");
        if (!target) return;
        const pt = e.touches ? e.touches[0] : e;
        this.startX = this.lastX = pt.clientX;
        this.startY = this.lastY = pt.clientY;
        const ctx = store.openFolderCtx;

        if (target.classList.contains("folder-item") && ctx) {
          this.sourceMeta = {
            kind: "folder",
            folderPageIdx: ctx.pageIdx,
            folderSlotIdx: ctx.slotIdx,
            folderAppIdx: Number(target.dataset.folderAppIdx),
            el: target
          };
        } else if (target.classList.contains("dock-item")) {
          this.sourceMeta = { kind: "dock", dockIdx: Number(target.dataset.dockIdx), el: target };
        } else {
          this.sourceMeta = {
            kind: "grid",
            pageIdx: Number(target.dataset.page),
            slotIdx: Number(target.dataset.slot),
            el: target
          };
        }
        this.sourceIsFolder = this.isSourceFolderMeta(this.sourceMeta);
        this.clearTimer();
        this.timer = setTimeout(() => this.startDrag(this.startX, this.startY), 320);
      };

      const onMove = (e) => {
        if (global.__launcherExternalDnD) return;
        const pt = e.touches ? e.touches[0] : e;
        this.lastX = pt.clientX;
        this.lastY = pt.clientY;

        if (!this.active) {
          if (this.timer && Math.hypot(pt.clientX - this.startX, pt.clientY - this.startY) > 10) {
            this.clearTimer();
          }
          return;
        }
        if (e.cancelable) e.preventDefault();
        this.moveGhost(pt.clientX, pt.clientY);

        if (this.sourceMeta?.kind === "folder" && this.folderCardRect) {
          const r = this.folderCardRect;
          if (pt.clientX < r.left - 12 || pt.clientX > r.right + 12 || pt.clientY < r.top - 12 || pt.clientY > r.bottom + 12) {
            this.folderCardRect = null;
            global.LauncherFolders?.closeModal();
          }
        }

        const nextTarget = this.findDropTarget(pt.clientX, pt.clientY);
        this.applyTargetHighlight(nextTarget);
      };

      const onUp = (e) => {
        this.clearTimer();
        if (!this.active) {
          this.sourceMeta = null;
          this.sourceIsFolder = false;
          return;
        }
        const pt = e?.changedTouches?.[0] || e;
        const target =
          this.findDropTarget(
            typeof pt?.clientX === "number" ? pt.clientX : this.lastX,
            typeof pt?.clientY === "number" ? pt.clientY : this.lastY
          ) || this.dropTarget;
        this.active = this.state.dragging = this.state.active = this.state.isDragging = false;
        global.__launcherDragging = false;
        this.commitDrop(target);
        this.destroyGhost();
        setTimeout(() => { this.state.suppressClick = false; }, 120);
      };

      document.addEventListener("touchstart", onDown, { passive: true, capture: true });
      document.addEventListener("touchmove", onMove, { passive: false, capture: true });
      document.addEventListener("touchend", onUp, { passive: true, capture: true });
      document.addEventListener("touchcancel", onUp, { passive: true, capture: true });
      document.addEventListener("mousedown", onDown, true);
      document.addEventListener("mousemove", onMove, true);
      document.addEventListener("mouseup", onUp, true);
    }

    mount(forceRecreate = false, keepIndex = true) {
      const viewport = document.getElementById("viewport");
      if (!viewport) return;
      const pageDots = document.getElementById("pageDots");
      const nextType = resolveAnimationType(store.theme);
      const prevIndex = store.controller ? Math.round(store.controller.targetIndex) : 0;

      if (!store.controller || forceRecreate || nextType !== this.currentType) {
        if (store.controller?.stop) store.controller.stop();
        this.currentType = nextType;
        const ctrl = createAnimationController(nextType, {
          viewport,
          pageDots,
          pages: store.pages,
          theme: store.theme || {},
          onLaunchApp: (app) => {
            if (global.AndroidBridge?.launchApp) {
              global.AndroidBridge.launchApp(app.packageName || "", app.label || "");
            }
          },
          onOpenFolder: (folder, pageIdx, slotIdx) => global.LauncherFolders?.openModal(folder, pageIdx, slotIdx)
        });
        store.setController(ctrl);
        ctrl.start(keepIndex ? prevIndex : 0);
      } else {
        store.controller.theme = store.theme || {};
        store.controller.setPages(store.pages, keepIndex);
      }
      global.LauncherDock?.render();
      this.bindEvents();
    }
  }

  const dnd = new DnDController();
  global.LauncherAPI = Object.assign({}, global.LauncherAPI, {
    setTheme(theme) { store.setTheme(theme); dnd.mount(true, true); },
    setPages(pages) {
      if (Array.isArray(pages)) {
        store.setPages(pages);
        dnd.mount(false, true);
        if (pages.length) removeStaticBootLoader();
      }
    },
    setDock(dock, resetDock = false) {
      if (resetDock) global.LauncherDock?.resetDelegation();
      store.setDock(dock);
      if (compactDockForSave(store.dock).length) removeStaticBootLoader();
    }
  });

  const bootInit = () => {
    store.hydrateFromBridge();
    dnd.mount(true, false);
    if (compactDockForSave(store.dock).length) removeStaticBootLoader();
  };

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", bootInit, { once: true });
  else bootInit();

  global.LauncherDnD = { mount: (f, k) => dnd.mount(f, k) };
})(window);
