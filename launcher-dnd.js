(function (global) {
  "use strict";

  if (global.LauncherDnD) return;
  const Core = global.LauncherCore;
  if (!Core) return;

  const {
    GRID_COLS, GRID_ROWS, GRID_SIZE, DOCK_SLOTS,
    resolveAnimationType, isFolderItem, normalizePages, compactDockForSave,
    findFirstEmptySlot, removeStaticBootLoader, createAnimationController, store
  } = Core;

  const DOCK_MAX = (global.LauncherDock && global.LauncherDock.maxSlots) || DOCK_SLOTS || 5;

  class DnDController {
    constructor() {
      this.currentType = "cube";
      this.bound = false;
      this.timer = null;
      this.session = null;
      this.ghostEl = null;
      this.dropTarget = null;
      this.startX = 0;
      this.startY = 0;
      this.lastX = 0;
      this.lastY = 0;
      this.active = false;
      this.folderCardRect = null;
      this.folderExited = false;
      this.state = { dragging: false, active: false, isDragging: false, suppressClick: false };
      global.__launcherDnD = this.state;

      store.on("mount", ({ forceRecreate, keepIndex }) => this.mount(forceRecreate, keepIndex));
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
      const vEl = document.getElementById("launcherVirtualSlot");
      if (vEl) vEl.remove();
    }

    destroyGhost() {
      document.body.classList.remove("launcher-dnd-active", "launcher-dnd-folder");
      this.setEmptySlotsHighlight(false);
      if (this.ghostEl) {
        this.ghostEl.remove();
        this.ghostEl = null;
      }
      if (this.session?.el) {
        this.session.el.classList.remove("dnd-source-dragging");
      }
      this.clearTarget();
      this.session = null;
      this.folderCardRect = null;
      this.folderExited = false;
      if (typeof store.setDraggingFolder === "function") store.setDraggingFolder(false);
    }

    moveGhost(x, y) {
      if (!this.ghostEl) return;
      this.ghostEl.style.transform = `translate3d(${(x - 32).toFixed(1)}px,${(y - 32).toFixed(1)}px,0) scale(1.06)`;
    }

    isInsideIconCore(x, y, rect) {
      const cx = rect.left + rect.width * 0.5;
      const cy = rect.top + rect.height * 0.45;
      return Math.abs(x - cx) <= rect.width * 0.38 && Math.abs(y - cy) <= rect.height * 0.38;
    }

    isFolderSourceSession(session) {
      if (!session || session.kind !== "grid") return false;
      const page = store.pages[session.pageIdx];
      const item = page && Array.isArray(page.apps) ? page.apps[session.slotIdx] : null;
      return Boolean(session.isFolder || isFolderItem(item));
    }

    resolveSession(targetEl, ctx) {
      if (!targetEl) return null;

      if (targetEl.classList.contains("folder-item") && ctx) {
        return {
          kind: "folder",
          folderPageIdx: ctx.pageIdx,
          folderSlotIdx: ctx.slotIdx,
          folderAppIdx: Number(targetEl.dataset.folderAppIdx),
          isFolder: false,
          el: targetEl
        };
      }

      if (targetEl.classList.contains("dock-item")) {
        return {
          kind: "dock",
          dockIdx: Number(targetEl.dataset.dockIdx),
          isFolder: false,
          el: targetEl
        };
      }

      const pageIdx = Number(targetEl.dataset.page);
      const slotIdx = Number(targetEl.dataset.slot);
      if (!Number.isFinite(pageIdx) || !Number.isFinite(slotIdx)) return null;

      const gridEl = this.findActiveGridEl();
      const canonicalEl =
        gridEl?.querySelector(`[data-page="${pageIdx}"][data-slot="${slotIdx}"]`) || targetEl;
      const item = store.pages[pageIdx]?.apps?.[slotIdx];

      return {
        kind: "grid",
        pageIdx,
        slotIdx,
        isFolder: isFolderItem(item) || Boolean(canonicalEl.classList?.contains("is-folder")),
        el: canonicalEl
      };
    }

    startDrag(x, y) {
      if (!this.session || global.__launcherExternalDnD) return;

      this.active = true;
      this.state.dragging = true;
      this.state.active = true;
      this.state.isDragging = true;
      this.state.suppressClick = true;
      global.__launcherDragging = true;

      const isFolderDrag = this.isFolderSourceSession(this.session);
      this.session.isFolder = isFolderDrag;

      if (typeof store.setDraggingFolder === "function") store.setDraggingFolder(isFolderDrag);
      if (store.controller?.resetGesture) store.controller.resetGesture();

      if (this.session.kind === "folder") {
        const card = document.querySelector("#launcherFolderModal .folder-card");
        this.folderCardRect = card ? card.getBoundingClientRect() : null;
        this.folderExited = false;
      }

      document.body.classList.add("launcher-dnd-active");
      if (isFolderDrag) document.body.classList.add("launcher-dnd-folder");
      this.setEmptySlotsHighlight(true);

      this.session.el.classList.add("dnd-source-dragging");
      this.ghostEl = document.createElement("div");
      this.ghostEl.className = "dnd-ghost is-dragging";
      const iconHtml = this.session.el.querySelector("[class$='-app-icon'], .dock-icon, .folder-icon");
      this.ghostEl.innerHTML = iconHtml ? iconHtml.innerHTML : (this.session.el.dataset.label || "?").slice(0, 1);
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

    resolveFolderDropTarget(gridEl, x, y) {
      const gr = gridEl.getBoundingClientRect();
      if (x < gr.left || x > gr.right || y < gr.top || y > gr.bottom) return null;

      const col = Math.min(GRID_COLS - 1, Math.max(0, Math.floor(((x - gr.left) / gr.width) * GRID_COLS)));
      const row = Math.min(GRID_ROWS - 1, Math.max(0, Math.floor(((y - gr.top) / gr.height) * GRID_ROWS)));
      const slotIdx = row * GRID_COLS + col;
      const screen = gridEl.closest("[data-page-index]");
      const pageIdx = screen
        ? Number(screen.dataset.pageIndex)
        : (store.controller ? Math.round(store.controller.targetIndex) : 0);

      if (
        this.session?.kind === "grid" &&
        this.session.pageIdx === pageIdx &&
        this.session.slotIdx === slotIdx
      ) {
        return null;
      }

      const existingEl = gridEl.querySelector(`[data-page="${pageIdx}"][data-slot="${slotIdx}"]`);
      const dstApp = store.pages[pageIdx]?.apps?.[slotIdx];
      const isEmpty = !dstApp || dstApp.__empty;

      if (!isEmpty) {
        return { __invalid: true, kind: "grid-occupied", pageIdx, slotIdx, el: existingEl || null };
      }
      return { kind: "grid-empty", pageIdx, slotIdx, el: existingEl || null };
    }

    findDropTarget(x, y) {
      const isFolderDrag = this.isFolderSourceSession(this.session);

      // 1. Dock: точный слот по координатам
      const dockEl = document.getElementById("dock");
      if (dockEl) {
        const r = dockEl.getBoundingClientRect();
        if (x >= r.left - 6 && x <= r.right + 6 && y >= r.top - 6 && y <= r.bottom + 6) {
          const slots = Array.from(dockEl.querySelectorAll(".dock-slot"));
          const hit = slots.find((sl) => {
            const sr = sl.getBoundingClientRect();
            return x >= sr.left - 4 && x <= sr.right + 4 && y >= sr.top - 4 && y <= sr.bottom + 4;
          }) || null;
          if (isFolderDrag) return { __invalid: true, el: hit };
          return hit ? { kind: "dock", dockIdx: Number(hit.dataset.dockIdx), el: hit } : null;
        }
      }

      // 2. Grid 4x6: ячейка -> occupied / empty
      const gridEl = this.findActiveGridEl();
      if (gridEl) {
        if (isFolderDrag) {
          return this.resolveFolderDropTarget(gridEl, x, y);
        }

        const gr = gridEl.getBoundingClientRect();
        if (x >= gr.left && x <= gr.right && y >= gr.top && y <= gr.bottom) {
          const col = Math.min(GRID_COLS - 1, Math.max(0, Math.floor(((x - gr.left) / gr.width) * GRID_COLS)));
          const row = Math.min(GRID_ROWS - 1, Math.max(0, Math.floor(((y - gr.top) / gr.height) * GRID_ROWS)));
          const slotIdx = row * GRID_COLS + col;
          const screen = gridEl.closest("[data-page-index]");
          const pageIdx = screen
            ? Number(screen.dataset.pageIndex)
            : (store.controller ? Math.round(store.controller.targetIndex) : 0);

          const sameCell =
            this.session?.kind === "grid" &&
            this.session.pageIdx === pageIdx &&
            this.session.slotIdx === slotIdx;
          if (sameCell) return null;

          const existingEl = gridEl.querySelector(`[data-page="${pageIdx}"][data-slot="${slotIdx}"]`);
          const dstApp = store.pages[pageIdx]?.apps?.[slotIdx];
          const isEmpty = !dstApp || dstApp.__empty || existingEl?.dataset.empty === "1";

          if (!isEmpty) {
            const iconEl = existingEl?.querySelector("[class$='-app-icon']") || existingEl;
            if (!iconEl || this.isInsideIconCore(x, y, iconEl.getBoundingClientRect())) {
              return { kind: "grid-occupied", pageIdx, slotIdx, el: existingEl || null };
            }
            return null;
          }

          return { kind: "grid-empty", pageIdx, slotIdx, el: existingEl || null };
        }
      }

      return null;
    }

    applyTargetHighlight(target) {
      this.clearTarget();
      this.dropTarget = target;
      if (!target?.el?.classList) return;
      target.el.classList.add(target.__invalid ? "dnd-drop-invalid" : "dnd-drop-target");
    }

    extractSource() {
      const s = this.session;
      if (!s) return null;
      if (s.kind === "dock") {
        const app = store.dock[s.dockIdx];
        if (!app || app.__empty) return null;
        store.dock[s.dockIdx] = { __empty: true };
        return app;
      }
      if (s.kind === "folder") {
        const folder = store.pages[s.folderPageIdx]?.apps?.[s.folderSlotIdx];
        if (!isFolderItem(folder)) return null;
        const [app] = folder.apps.splice(s.folderAppIdx, 1);
        global.LauncherFolders?.collapseSingleAppFolder(s.folderPageIdx, s.folderSlotIdx);
        return app;
      }
      const item = store.pages[s.pageIdx]?.apps?.[s.slotIdx];
      if (!item || item.__empty) return null;
      store.pages[s.pageIdx].apps[s.slotIdx] = { __empty: true };
      return item;
    }

    commitFolderDrop(target) {
      const s = this.session;
      if (!s || s.kind !== "grid") return false;
      if (!target || target.__invalid || target.kind !== "grid-empty") return false;

      const srcPage = store.pages[s.pageIdx];
      const folderObj = srcPage?.apps?.[s.slotIdx];
      if (!isFolderItem(folderObj)) return false;

      const { pageIdx, slotIdx } = target;
      if (!store.pages[pageIdx]) {
        store.pages[pageIdx] = { apps: Array.from({ length: GRID_SIZE }, () => ({ __empty: true })) };
      }
      const dstApp = store.pages[pageIdx].apps[slotIdx];
      if (dstApp && !dstApp.__empty) return false;

      srcPage.apps[s.slotIdx] = { __empty: true };
      store.pages[pageIdx].apps[slotIdx] = folderObj;

      store.persist(true);
      this.mount(false, true);
      return true;
    }

    commitDrop(target) {
      const s = this.session;
      if (!s || !target || target.__invalid) return;

      if (this.isFolderSourceSession(s)) {
        this.commitFolderDrop(target);
        return;
      }

      store.pages = normalizePages(store.pages);
      const fallbackPage = store.controller ? Math.round(store.controller.targetIndex) : 0;

      const srcApp = this.extractSource();
      if (!srcApp) return;

      // Dock slot: move / swap
      if (target.kind === "dock") {
        const idx = Math.max(0, Math.min(DOCK_MAX - 1, Number(target.dockIdx) || 0));
        const prev = store.dock[idx];
        store.dock[idx] = srcApp;
        if (prev && !prev.__empty) {
          if (s.kind === "grid" && store.pages[s.pageIdx]) {
            store.pages[s.pageIdx].apps[s.slotIdx] = prev;
          } else {
            const free = findFirstEmptySlot(store.pages, fallbackPage);
            store.pages[free.pageIdx].apps[free.slotIdx] = prev;
          }
        }
        global.LauncherDock?.render();
        store.persist(true);
        this.mount(false, true);
        return;
      }

      // Grid empty slot: move
      if (target.kind === "grid-empty") {
        const { pageIdx, slotIdx } = target;
        if (!store.pages[pageIdx]) {
          store.pages[pageIdx] = { apps: Array.from({ length: GRID_SIZE }, () => ({ __empty: true })) };
        }
        store.pages[pageIdx].apps[slotIdx] = srcApp;
        store.persist(true);
        this.mount(false, true);
        return;
      }

      // Grid occupied slot: merge into folder or create folder
      if (target.kind === "grid-occupied") {
        const { pageIdx, slotIdx } = target;
        const dstApp = store.pages[pageIdx]?.apps?.[slotIdx];
        if (!dstApp || dstApp.__empty) {
          store.pages[pageIdx].apps[slotIdx] = srcApp;
        } else if (isFolderItem(dstApp)) {
          dstApp.apps = dstApp.apps || [];
          if (!dstApp.apps.some((a) => a.packageName === srcApp.packageName)) {
            dstApp.apps.push(srcApp);
          }
        } else {
          const meta = store.nextFolderId();
          store.pages[pageIdx].apps[slotIdx] = {
            type: "folder",
            id: `folder_${meta.id}`,
            title: meta.title,
            label: meta.title,
            apps: [dstApp, srcApp]
          };
        }
        store.persist(true);
        this.mount(false, true);
      }
    }

    bindEvents() {
      if (this.bound || global.__launcherExternalDnD) return;
      this.bound = true;

      const onDown = (e) => {
        if (global.__launcherExternalDnD || e.target?.closest("#eruda, .eruda-container")) return;
        const pt = e.touches ? e.touches[0] : e;
        const hitEl = document.elementFromPoint(pt.clientX, pt.clientY);
        const targetEl =
          e.target?.closest?.(".folder-item, .dock-item, [class$='-app-item']:not(.is-empty)") ||
          hitEl?.closest?.(".folder-item, .dock-item, [class$='-app-item']:not(.is-empty)");
        if (!targetEl) return;

        this.startX = this.lastX = pt.clientX;
        this.startY = this.lastY = pt.clientY;
        this.session = this.resolveSession(targetEl, store.openFolderCtx);
        if (!this.session) return;

        this.clearTimer();
        this.timer = setTimeout(() => this.startDrag(this.startX, this.startY), 300);
      };

      const onMove = (e) => {
        if (global.__launcherExternalDnD) return;
        const pt = e.touches ? e.touches[0] : e;
        this.lastX = pt.clientX;
        this.lastY = pt.clientY;

        if (!this.active) {
          if (this.timer && Math.hypot(pt.clientX - this.startX, pt.clientY - this.startY) > 18) {
            this.clearTimer();
          }
          return;
        }
        if (e.cancelable) e.preventDefault();
        this.moveGhost(pt.clientX, pt.clientY);

        if (this.session?.kind === "folder" && this.folderCardRect && !this.folderExited) {
          const r = this.folderCardRect;
          if (pt.clientX < r.left - 12 || pt.clientX > r.right + 12 || pt.clientY < r.top - 12 || pt.clientY > r.bottom + 12) {
            this.folderExited = true;
            this.folderCardRect = null;
            global.LauncherFolders?.closeModal();
          }
        }

        this.applyTargetHighlight(this.findDropTarget(pt.clientX, pt.clientY));
      };

      const onUp = (e) => {
        this.clearTimer();
        if (!this.active) {
          this.session = null;
          this.folderExited = false;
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
