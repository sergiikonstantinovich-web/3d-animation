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
  const ITEM_SELECTOR = ".folder-item, .dock-item, [class*='-app-item']:not(.is-empty)";

  class DnDController {
    constructor() {
      this.currentType = "cube";
      this.bound = false;
      this.timer = null;
      this.edgeTimer = null;
      this.edgeDirection = 0;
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

    clearTimer(reason = "") {
      if (this.timer) {
        if (reason && this.session?.isFolder && !this.active) {
          console.log("[DnD folder timer cancel]", reason, {
            pageIdx: this.session.pageIdx,
            slotIdx: this.session.slotIdx
          });
        }
        clearTimeout(this.timer);
        this.timer = null;
      }
    }

    setEmptySlotsHighlight(enabled) {
      document.querySelectorAll(".dnd-empty-hint").forEach((el) => el.classList.remove("dnd-empty-hint"));
      if (!enabled) return;
      const gridEl = this.findActiveGridEl();
      if (!gridEl) return;
      gridEl.querySelectorAll("[class*='-app-item'].is-empty").forEach((el) => {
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

    clearEdge() {
      if (this.edgeTimer != null) clearTimeout(this.edgeTimer);
      this.edgeTimer = null;
      this.edgeDirection = 0;
    }

    maybePageTurn(x, y) {
      const viewport = document.getElementById("viewport");
      const ctrl=store.controller;
      if (!viewport || !ctrl || this.session?.kind === "folder" && !this.folderExited) { this.clearEdge(); return; }
      const rect=viewport.getBoundingClientRect();
      const dir=y>rect.top+55 && y<rect.bottom-145 ? (x<rect.left+24?-1:x>rect.right-24?1:0):0;
      if (dir === this.edgeDirection && this.edgeTimer != null) return;
      this.clearEdge();
      if (!dir) return;
      this.edgeDirection=dir;
      this.edgeTimer=setTimeout(()=>{
        this.edgeTimer=null;
        if(!this.active)return;
        const current=Math.round(ctrl.progress);
        if (dir > 0 && current === store.pages.length - 1 && store.pages.length < 200 &&
            store.pages[current]?.apps?.some(a => a && !a.__empty)) {
          // A single temporary page is available when dragging beyond the final
          // occupied desktop. Cancellation and committed drops prune it if empty.
          store.pages.push({name:"Экран " + (store.pages.length + 1),apps:Array.from({length:GRID_SIZE},()=>({__empty:true}))});
          ctrl.targetIndex=store.pages.length-1;
          ctrl.setPages(store.pages,true);
        }
        const next=Math.max(0,Math.min(store.pages.length-1,current+dir));
        if(next!==current){
          ctrl.progress=next;ctrl.targetIndex=next;ctrl.layout();
          this.setEmptySlotsHighlight(true);this.applyTargetHighlight(this.findDropTarget(this.lastX,this.lastY));
        }
      },650);
    }

    destroyGhost() {
      this.clearEdge();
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

    // Единый ключ ярлыка для поиска дублей между доком, сеткой и папками
    getAppKey(app) {
      if (!app || app.__empty || isFolderItem(app)) return "";
      const pkg = String(app.packageName || app.pkg || "").trim().toLowerCase();
      const cls = String(app.componentName || app.className || app.activityName || "").trim().toLowerCase();
      if (pkg && cls) return `${pkg}/${cls}`;
      if (pkg) return pkg;
      return String(app.id || app.label || "").trim().toLowerCase();
    }

    // Удаляет дубликаты ярлыка по всему стору (кроме явного исключения)
    purgeAppDuplicates(app, pages, skip = null) {
      const key = this.getAppKey(app);
      if (!key) return;

      if (Array.isArray(store.dock)) {
        for (let i = 0; i < store.dock.length; i++) {
          if (skip?.kind === "dock" && skip.dockIdx === i) continue;
          if (this.getAppKey(store.dock[i]) === key) {
            store.dock[i] = { __empty: true };
          }
        }
      }

      if (!Array.isArray(pages)) return;
      for (let p = 0; p < pages.length; p++) {
        const apps = pages[p]?.apps;
        if (!Array.isArray(apps)) continue;
        for (let s = 0; s < apps.length; s++) {
          const item = apps[s];
          if (!item || item.__empty) continue;

          if (isFolderItem(item) && Array.isArray(item.apps)) {
            const beforeLen = item.apps.length;
            item.apps = item.apps.filter((sub, idx) => {
              if (skip?.kind === "folder" && skip.pageIdx === p && skip.slotIdx === s && skip.appIdx === idx) {
                return true;
              }
              return this.getAppKey(sub) !== key;
            });
            if (item.apps.length !== beforeLen) {
              global.LauncherFolders?.collapseSingleAppFolder(p, s);
            }
            continue;
          }

          if (skip?.kind === "grid" && skip.pageIdx === p && skip.slotIdx === s) continue;
          if (this.getAppKey(item) === key) {
            apps[s] = { __empty: true };
          }
        }
      }
    }

    resolveSession(targetEl, ctx) {
      if (!targetEl) return null;

      const folderItemEl = targetEl.closest?.(".folder-item");
      if (folderItemEl && ctx) {
        return {
          kind: "folder",
          folderPageIdx: ctx.pageIdx,
          folderSlotIdx: ctx.slotIdx,
          folderAppIdx: Number(folderItemEl.dataset.folderAppIdx),
          isFolder: false,
          el: folderItemEl
        };
      }

      const dockItemEl = targetEl.closest?.(".dock-item");
      if (dockItemEl) {
        return {
          kind: "dock",
          dockIdx: Number(dockItemEl.dataset.dockIdx),
          isFolder: false,
          el: dockItemEl
        };
      }

      const slotHolder = targetEl.closest?.("[data-page][data-slot]") || targetEl;
      const pageIdx = Number(slotHolder.dataset.page);
      const slotIdx = Number(slotHolder.dataset.slot);
      if (!Number.isFinite(pageIdx) || !Number.isFinite(slotIdx)) return null;

      const gridEl = this.findActiveGridEl();
      const canonicalEl =
        gridEl?.querySelector(`[data-page="${pageIdx}"][data-slot="${slotIdx}"]`) || slotHolder;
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
      this.timer = null;
      if (!this.session || global.__launcherExternalDnD) return;

      this.active = true;
      this.state.dragging = true;
      this.state.active = true;
      this.state.isDragging = true;
      this.state.suppressClick = true;
      global.__launcherDragging = true;

      if (this.session.isFolder) {
        console.log("[DnD folder start]", { pageIdx: this.session.pageIdx, slotIdx: this.session.slotIdx });
      }

      if (typeof store.setDraggingFolder === "function") store.setDraggingFolder(this.session.isFolder);
      if (store.controller?.resetGesture) store.controller.resetGesture();

      if (this.session.kind === "folder") {
        const card = document.querySelector("#launcherFolderModal .folder-card");
        this.folderCardRect = card ? card.getBoundingClientRect() : null;
        this.folderExited = false;
      }

      document.body.classList.add("launcher-dnd-active");
      if (this.session.isFolder) document.body.classList.add("launcher-dnd-folder");
      this.setEmptySlotsHighlight(true);

      this.session.el.classList.add("dnd-source-dragging");
      this.ghostEl = document.createElement("div");
      this.ghostEl.className = "dnd-ghost is-dragging";
      const iconHtml = this.session.el.querySelector("[class*='-app-icon'], .dock-icon, .folder-icon");
      if (iconHtml) this.ghostEl.append(...Array.from(iconHtml.childNodes, node => node.cloneNode(true)));
      else this.ghostEl.textContent = (this.session.el.dataset.label || "?").slice(0, 1);
      document.body.appendChild(this.ghostEl);
      this.moveGhost(x, y);

      if (navigator.vibrate) {
        try { navigator.vibrate(18); } catch (_) {}
      }
    }

    findActiveGridEl() {
      const vp = document.getElementById("viewport");
      if (!vp) return null;
      const activeIndex = Math.round(store.controller?.progress || 0);
      const active = vp.querySelector(`[data-page-index="${activeIndex}"]`);
      const activeGrid = active?.querySelector(".workspace-grid");
      if (activeGrid) return activeGrid;
      const grids = Array.from(vp.querySelectorAll(".workspace-grid"));
      const cx = (vp.clientWidth || window.innerWidth || 360) * 0.5;
      let best = null;
      let bestDist = Infinity;
      for (const g of grids) {
        const screen = g.closest(".fs-screen-face, [class*='-screen']");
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
      if (!Number.isFinite(x) || !Number.isFinite(y)) return null;
      const isFolderDrag = Boolean(this.session?.isFolder);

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

      const gridEl = this.findActiveGridEl();
      if (gridEl) {
        const gr = gridEl.getBoundingClientRect();
        if (x >= gr.left && x <= gr.right && y >= gr.top && y <= gr.bottom) {
          const cells=Array.from(gridEl.querySelectorAll("[data-slot]"));
          const hit=cells.find(el=>{const r=el.getBoundingClientRect();return x>=r.left&&x<=r.right&&y>=r.top&&y<=r.bottom;});
          if(!hit)return null;
          const slotIdx=Number(hit.dataset.slot);
          const screen = gridEl.closest("[data-page-index]");
          const pageIdx = screen
            ? Number(screen.dataset.pageIndex)
            : (store.controller ? Math.round(store.controller.targetIndex) : 0);

          const sameCell =
            this.session?.kind === "grid" &&
            this.session.pageIdx === pageIdx &&
            this.session.slotIdx === slotIdx;
          if (sameCell || (this.session?.kind==="folder" && this.session.folderPageIdx===pageIdx && this.session.folderSlotIdx===slotIdx)) return null;

          const existingEl = gridEl.querySelector(`[data-page="${pageIdx}"][data-slot="${slotIdx}"]`);
          const dstApp = store.pages[pageIdx]?.apps?.[slotIdx];
          const isEmpty = !dstApp || dstApp.__empty || existingEl?.dataset.empty === "1";

          if (isFolderDrag) {
            if (!isEmpty) return { __invalid: true, el: existingEl || null };
            return { kind: "grid-empty", pageIdx, slotIdx, el: existingEl || null };
          }

          if (!isEmpty) {
            const iconEl = existingEl?.querySelector("[class*='-app-icon']") || existingEl;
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

    extractSource(pages) {
      const s = this.session;
      if (!s) return null;
      if (s.kind === "dock") {
        const app = store.dock[s.dockIdx];
        if (!app || app.__empty) return null;
        store.dock[s.dockIdx] = { __empty: true };
        return app;
      }
      if (s.kind === "folder") {
        const folder = pages[s.folderPageIdx]?.apps?.[s.folderSlotIdx];
        if (!isFolderItem(folder)) return null;
        const [app] = folder.apps.splice(s.folderAppIdx, 1);
        global.LauncherFolders?.collapseSingleAppFolder(s.folderPageIdx, s.folderSlotIdx);
        return app;
      }
      const item = pages[s.pageIdx]?.apps?.[s.slotIdx];
      if (!item || item.__empty) return null;
      pages[s.pageIdx].apps[s.slotIdx] = { __empty: true };
      return item;
    }

    commitDrop(target) {
      const s = this.session;
      if (!s || !target || target.__invalid) return;

      const pages = normalizePages(store.pages);
      store.pages = pages;
      const fallbackPage = store.controller ? Math.round(store.controller.targetIndex) : 0;

      if (s.isFolder) {
        if (target.kind !== "grid-empty") return;
        const { pageIdx, slotIdx } = target;
        if (!pages[pageIdx]) {
          pages[pageIdx] = { apps: Array.from({ length: GRID_SIZE }, () => ({ __empty: true })) };
        }
        const dstApp = pages[pageIdx].apps[slotIdx];
        if (dstApp && !dstApp.__empty) return;

        const folderObj = this.extractSource(pages);
        if (!isFolderItem(folderObj)) return;
        pages[pageIdx].apps[slotIdx] = folderObj;
        store.persist(true);
        this.mount(false, true);
        return;
      }

      const srcApp = this.extractSource(pages);
      if (!srcApp) return;

      if (target.kind === "dock") {
        const idx = Math.max(0, Math.min(DOCK_MAX - 1, Number(target.dockIdx) || 0));
        const prev = store.dock[idx];
        const hasPrev = Boolean(prev && !prev.__empty);

        this.purgeAppDuplicates(srcApp, pages, { kind: "dock", dockIdx: idx });
        store.dock[idx] = srcApp;

        if (hasPrev && s.kind === "dock") {
          if (idx !== s.dockIdx) store.dock[s.dockIdx] = prev;
        } else if (hasPrev) {
          let dstPage = fallbackPage;
          let dstSlot = -1;
          if (s.kind === "grid" && pages[s.pageIdx] && (!pages[s.pageIdx].apps[s.slotIdx] || pages[s.pageIdx].apps[s.slotIdx].__empty)) {
            dstPage = s.pageIdx;
            dstSlot = s.slotIdx;
          } else {
            const free = findFirstEmptySlot(pages, fallbackPage);
            dstPage = free.pageIdx;
            dstSlot = free.slotIdx;
          }
          this.purgeAppDuplicates(prev, pages, { kind: "grid", pageIdx: dstPage, slotIdx: dstSlot });
          pages[dstPage].apps[dstSlot] = prev;
        }

        global.LauncherDock?.render();
        store.persist(true);
        this.mount(false, true);
        return;
      }

      if (target.kind === "grid-empty") {
        const { pageIdx, slotIdx } = target;
        if (!pages[pageIdx]) {
          pages[pageIdx] = { apps: Array.from({ length: GRID_SIZE }, () => ({ __empty: true })) };
        }
        this.purgeAppDuplicates(srcApp, pages, { kind: "grid", pageIdx, slotIdx });
        pages[pageIdx].apps[slotIdx] = srcApp;
        store.persist(true);
        this.mount(false, true);
        return;
      }

      if (target.kind === "grid-occupied") {
        const { pageIdx, slotIdx } = target;
        if (!pages[pageIdx]) {
          pages[pageIdx] = { apps: Array.from({ length: GRID_SIZE }, () => ({ __empty: true })) };
        }
        const dstApp = pages[pageIdx]?.apps?.[slotIdx];
        const srcKey = this.getAppKey(srcApp);

        if (!dstApp || dstApp.__empty) {
          this.purgeAppDuplicates(srcApp, pages, { kind: "grid", pageIdx, slotIdx });
          pages[pageIdx].apps[slotIdx] = srcApp;
        } else if (isFolderItem(dstApp)) {
          this.purgeAppDuplicates(srcApp, pages);
          dstApp.apps = dstApp.apps || [];
          if (!dstApp.apps.some((a) => this.getAppKey(a) === srcKey)) {
            dstApp.apps.push(srcApp);
          }
        } else {
          if (this.getAppKey(dstApp) === srcKey) {
            this.purgeAppDuplicates(srcApp, pages, { kind: "grid", pageIdx, slotIdx });
            pages[pageIdx].apps[slotIdx] = srcApp;
          } else {
            this.purgeAppDuplicates(srcApp, pages);
            const meta = store.nextFolderId();
            pages[pageIdx].apps[slotIdx] = {
              type: "folder",
              id: `folder_${meta.id}`,
              title: meta.title,
              label: meta.title,
              apps: [dstApp, srcApp]
            };
          }
        }
        store.persist(true);
        this.mount(false, true);
      }
    }

    bindEvents() {
      if (this.bound || global.__launcherExternalDnD) return;
      this.bound = true;

      const onDown = (e) => {
        if (!store.ready || global.__launcherExternalDnD || (e.type === "mousedown" && e.button !== 0) || e.target?.closest(".launcher-panel, .launcher-tools")) return;
        if (e.touches && e.touches.length !== 1) {
          this.clearTimer("multitouch");
          return;
        }
        const pt = e.touches ? e.touches[0] : e;
        if (!Number.isFinite(pt?.clientX) || !Number.isFinite(pt?.clientY)) return;

        const hitEl = document.elementFromPoint(pt.clientX, pt.clientY);
        const targetEl =
          e.target?.closest?.(ITEM_SELECTOR) ||
          hitEl?.closest?.(ITEM_SELECTOR);
        if (!targetEl) return;

        this.startX = this.lastX = pt.clientX;
        this.startY = this.lastY = pt.clientY;
        this.session = this.resolveSession(targetEl, store.openFolderCtx);
        if (!this.session) return;

        if (this.session.isFolder) {
          console.log("[DnD folder down]", { pageIdx: this.session.pageIdx, slotIdx: this.session.slotIdx });
        }

        this.clearTimer();
        this.timer = setTimeout(() => this.startDrag(this.startX, this.startY), 300);
      };

      const onMove = (e) => {
        if (global.__launcherExternalDnD) return;
        if (e.touches && e.touches.length > 1) {
          this.clearTimer("move-multitouch");
          return;
        }
        const pt = e.touches ? e.touches[0] : e;
        if (!Number.isFinite(pt?.clientX) || !Number.isFinite(pt?.clientY)) return;
        this.lastX = pt.clientX;
        this.lastY = pt.clientY;

        if (!this.active) {
          const threshold = this.session?.isFolder ? 28 : 18;
          if (this.timer && Math.hypot(pt.clientX - this.startX, pt.clientY - this.startY) > threshold) {
            this.clearTimer("move-threshold");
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
        this.maybePageTurn(pt.clientX, pt.clientY);
      };

      const onUp = (e) => {
        this.clearTimer(e?.type || "up");
        if (!this.active) {
          this.session = null;
          this.folderExited = false;
          if (pendingSnapshot) { const pending = pendingSnapshot; pendingSnapshot = null; applySnapshot(...pending); }
          return;
        }
        const pt = e?.changedTouches?.[0] || e;
        const x = Number.isFinite(pt?.clientX) ? pt.clientX : this.lastX;
        const y = Number.isFinite(pt?.clientY) ? pt.clientY : this.lastY;
        const target = e.type === "touchcancel" ? null : this.findDropTarget(x, y);

        this.active = this.state.dragging = this.state.active = this.state.isDragging = false;
        global.__launcherDragging = false;
        this.commitDrop(target);
        this.destroyGhost();
        // A cancelled drag may have created a transient new screen.
        if (store.pruneEmptyPages()) {
          store.persist();
          this.mount(false,true);
        }
        if (pendingSnapshot) { const pending = pendingSnapshot; pendingSnapshot = null; applySnapshot(...pending); }
        setTimeout(() => { this.state.suppressClick = false; }, 120);
      };

      const onContextMenu = (e) => {
        if (
          this.timer ||
          this.active ||
          e.target?.closest?.(ITEM_SELECTOR)
        ) {
          e.preventDefault();
        }
      };

      document.addEventListener("touchstart", onDown, { passive: true, capture: true });
      document.addEventListener("touchmove", onMove, { passive: false, capture: true });
      document.addEventListener("touchend", onUp, { passive: true, capture: true });
      document.addEventListener("touchcancel", onUp, { passive: true, capture: true });
      document.addEventListener("contextmenu", onContextMenu, true);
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
  let pendingSnapshot = null;
  function applySnapshot(pages, dock) {
    if (dnd.active || dnd.timer) { pendingSnapshot = [pages, dock]; return; }
    global.LauncherFolders?.closeModal(true);
    store.applySnapshot(pages, dock);
    dnd.mount(false, true);
    removeStaticBootLoader();
  }
  global.LauncherAPI = Object.assign({}, global.LauncherAPI, {
    setTheme(theme) { store.setTheme(theme); dnd.mount(true, true); },
    setSnapshot(pages, dock) {
      if (Array.isArray(pages) && Array.isArray(dock)) applySnapshot(pages, dock);
    },
    showLoadError(message) {
      if (store.ready) { store.emit("state:error", message); return; }
      const viewport = document.getElementById("viewport");
      showError(viewport, message);
    },
    setPages(pages) {
      if (Array.isArray(pages)) {
        store.setPages(pages);
        dnd.mount(false, true);
        if (pages.length) removeStaticBootLoader();
      }
    },
    setDock(dock, resetDock = false) {
      // Delegate click handling remains bound to the existing dock.
      store.setDock(dock);
      if (compactDockForSave(store.dock).length) removeStaticBootLoader();
    }
  });

  function showError(viewport, message) {
    viewport.innerHTML = "";
    const container = document.createElement("div");
    container.className = "launcher-load-error";
    const text = document.createElement("p"); text.textContent = message || "Не удалось загрузить приложения";
    const button = document.createElement("button"); button.textContent = "Повторить";
    button.onclick = () => global.AndroidBridge?.refreshApps?.();
    container.append(text, button); viewport.appendChild(container);
  }
  const bootInit = () => {
    store.hydrateFromBridge();
    dnd.mount(true, false);
    if (store.ready) removeStaticBootLoader();
  };

  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", bootInit, { once: true });
  else bootInit();

  global.LauncherDnD = { mount: (f, k) => dnd.mount(f, k) };
})(window);
