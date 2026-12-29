(function (global) {
  "use strict";

  if (global.LauncherCore) return;

  const DEFAULT_PAGES = [];
  const GRID_COLS = 4;
  const GRID_ROWS = 6;
  const GRID_SIZE = GRID_COLS * GRID_ROWS;
  const DOCK_SLOTS = 5;

  const THEME_ALIASES = {
    mint: "stack",
    emerald: "stack",
    "изумруд": "stack",
    zoom: "zoom",
    "приближение": "zoom",
    cube: "cube",
    "куб": "cube",
    depth: "depth",
    platforms: "platforms",
    stack: "stack",
    arc: "arc",
    flip: "flip",
    fan: "fan",
    carousel: "carousel",
    origami: "origami",
    spiral: "spiral",
    elevator: "elevator"
  };

  function resolveAnimationType(theme) {
    const raw = String(
      (theme && (theme.animation || theme.type || theme.id)) || "cube"
    )
      .trim()
      .toLowerCase();
    return THEME_ALIASES[raw] || "cube";
  }

  function isDnDActive() {
    const dnd = global.__launcherDnD;
    return Boolean(
      global.__launcherDragging ||
      (dnd && (dnd.dragging || dnd.active || dnd.isDragging))
    );
  }

  function isClickSuppressed() {
    const dnd = global.__launcherDnD;
    return Boolean(isDnDActive() || (dnd && dnd.suppressClick) || (global.__launcherSwipeSuppressUntil || 0) > performance.now());
  }

  const escapeHtml = value => String(value ?? "").replace(/[&<>"']/g, ch => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[ch]));
  const safeColor = value => typeof value === "string" && /^(#[0-9a-f]{3,8}|rgba?\([0-9., %]+\))$/i.test(value) ? value : "var(--card)";
  function iconHtml(app) {
    if (!app || app.__empty) return "";
    if (app.iconBase64 && /^[A-Za-z0-9+/=]+$/.test(app.iconBase64)) return `<img src="data:image/png;base64,${app.iconBase64}" alt="" draggable="false" />`;
    return escapeHtml(app.icon || (app.label || "?").charAt(0).toUpperCase());
  }
  function isFolderItem(app) {
    return Boolean(app && (app.type === "folder" || Array.isArray(app.apps)));
  }

  function normalizePages(rawPages) {
    if (!Array.isArray(rawPages)) return [];
    const seenPackages = new Set();
    return rawPages.map((page) => {
      const rawApps = Array.isArray(page && page.apps) ? page.apps.slice(0, GRID_SIZE) : [];
      const apps = rawApps.map((item) => {
        if (!item || item.__empty) return { __empty: true };
        if (isFolderItem(item)) {
          const cleanFolderApps = [];
          for (const sub of item.apps || []) {
            if (!sub || sub.__empty || !sub.packageName) continue;
            if (seenPackages.has(sub.packageName)) continue;
            seenPackages.add(sub.packageName);
            cleanFolderApps.push(sub);
          }
          return Object.assign({}, item, { apps: cleanFolderApps });
        }
        if (item.packageName) {
          if (seenPackages.has(item.packageName)) return { __empty: true };
          seenPackages.add(item.packageName);
        }
        return item;
      });
      while (apps.length < GRID_SIZE) apps.push({ __empty: true });
      return Object.assign({}, page, { apps });
    });
  }

  function normalizeDock(rawDock) {
    const list = Array.isArray(rawDock) ? rawDock.slice(0, DOCK_SLOTS) : [];
    const slots = [];
    for (let i = 0; i < DOCK_SLOTS; i++) {
      const item = list[i];
      slots.push(!item || item.__empty ? { __empty: true } : item);
    }
    return slots;
  }

  function compactDockForSave(dockSlots) {
    return (Array.isArray(dockSlots) ? dockSlots : []).filter((a) => a && !a.__empty);
  }

  function findFirstEmptySlot(pages, preferredPageIdx = 0) {
    if (preferredPageIdx >= 0 && preferredPageIdx < pages.length) {
      const idx = (pages[preferredPageIdx].apps || []).findIndex((a) => !a || a.__empty);
      if (idx !== -1) return { pageIdx: preferredPageIdx, slotIdx: idx };
    }
    for (let p = 0; p < pages.length; p++) {
      const idx = (pages[p].apps || []).findIndex((a) => !a || a.__empty);
      if (idx !== -1) return { pageIdx: p, slotIdx: idx };
    }
    pages.push({ apps: Array.from({ length: GRID_SIZE }, () => ({ __empty: true })) });
    return { pageIdx: pages.length - 1, slotIdx: 0 };
  }

  function ensureLoaderStyles() {
    if (document.getElementById("launcher-loader-style")) return;
    const style = document.createElement("style");
    style.id = "launcher-loader-style";
    style.textContent = `
      .launcher-loader {
        position: absolute; inset: 0; display: flex; flex-direction: column;
        align-items: center; justify-content: center; gap: 12px; z-index: 40;
        pointer-events: none; color: var(--text, #f9fafb); font-size: 14px;
        opacity: 1; transition: opacity 0.18s ease;
      }
      .launcher-loader.is-hidden { opacity: 0; }
      .launcher-loader-spinner {
        width: 32px; height: 32px; border-radius: 50%;
        border: 3px solid rgba(255, 255, 255, 0.18);
        border-top-color: var(--accent, #38bdf8);
        animation: launcherSpin 0.8s linear infinite;
      }
      @keyframes launcherSpin { to { transform: rotate(360deg); } }
    `;
    document.head.appendChild(style);
  }

  function showLoader(viewport, text) {
    if (!viewport) return;
    ensureLoaderStyles();
    let loader = viewport.querySelector(".launcher-loader");
    if (!loader) {
      loader = document.createElement("div");
      loader.className = "launcher-loader";
      loader.innerHTML = `<div class="launcher-loader-spinner"></div><div class="launcher-loader-text"></div>`;
      viewport.appendChild(loader);
    }
    const label = loader.querySelector(".launcher-loader-text");
    if (label) label.textContent = text || "Загрузка…";
    loader.classList.remove("is-hidden");
  }

  function hideLoader(viewport) {
    const loader = viewport && viewport.querySelector(".launcher-loader");
    if (!loader) return;
    loader.classList.add("is-hidden");
    setTimeout(() => loader.remove(), 200);
  }

  function removeStaticBootLoader() {
    const boot = document.getElementById("bootLoader");
    if (!boot) return;
    boot.classList.add("is-hidden");
    setTimeout(() => boot.remove(), 220);
  }

  function emitRendered(detail) {
    try { document.dispatchEvent(new CustomEvent("launcher:rendered", { detail })); } catch (_) {}
    if (typeof global.__launcherOnRendered === "function") {
      try { global.__launcherOnRendered(detail); } catch (_) {}
    }
  }

  class EventBus {
    constructor() { this._map = new Map(); }
    on(event, fn) {
      if (!this._map.has(event)) this._map.set(event, new Set());
      this._map.get(event).add(fn);
      return () => this.off(event, fn);
    }
    off(event, fn) {
      const set = this._map.get(event);
      if (set) set.delete(fn);
    }
    emit(event, payload) {
      const set = this._map.get(event);
      if (!set) return;
      for (const fn of set) {
        try { fn(payload); } catch (_) {}
      }
    }
  }

  class LauncherStore extends EventBus {
    constructor() {
      super();
      this.theme = null;
      this.pages = DEFAULT_PAGES;
      this.dock = normalizeDock([]);
      this.controller = null;
      this.folderCounter = 1;
      this.openFolderCtx = null;
      this.draggingFolder = false;
      this.catalog = [];
      this.ready = false;
    }

    setTheme(theme) {
      this.theme = theme || {};
      if (document.body?.classList.contains("real-launcher")) {
        const colors = this.theme.colors || {};
        for (const name of ["bg", "accent", "text", "card"]) {
          if (colors[name] && /^(#[0-9a-f]{3,8}|rgba?\([0-9., %]+\))$/i.test(colors[name])) document.documentElement.style.setProperty("--"+name, colors[name]);
        }
      }
      this.emit("theme:change", this.theme);
    }

    setPages(pages) {
      this.pages = normalizePages(pages);
      this.emit("pages:change", this.pages);
    }

    setDock(dock) {
      this.dock = normalizeDock(dock);
      this.emit("dock:change", this.dock);
    }

    setController(controller) {
      this.controller = controller;
      global.__launcherController = controller;
      this.emit("controller:change", controller);
    }

    setOpenFolderCtx(ctx) {
      this.openFolderCtx = ctx;
      this.emit("folder:ctx", ctx);
    }

    setDraggingFolder(flag) {
      this.draggingFolder = Boolean(flag);
      this.emit("dnd:folder", this.draggingFolder);
    }

    nextFolderId() {
      const n = global.LauncherLayout.nextFolderNumber(this.pages, this.folderCounter);
      this.folderCounter = n + 1;
      const id = Date.now().toString(36) + "_" + n;
      return { id, title: `Папка ${n}` };
    }

    pruneEmptyPages() {
      if (!this.ready || !global.LauncherLayout) return false;
      const compact = global.LauncherLayout.pruneEmptyPages(this.pages, this.controller?.targetIndex || 0);
      if (!compact.removed) return false;
      this.pages = compact.pages;
      if (this.openFolderCtx) {
        const idx = compact.indices.indexOf(this.openFolderCtx.pageIdx);
        // The open picker holds this same object; update it in place.
        if (idx >= 0) this.openFolderCtx.pageIdx = idx;
        else global.LauncherFolders?.closeModal(true);
      }
      if (this.controller) {
        this.controller.progress = compact.activeIndex;
        this.controller.targetIndex = compact.activeIndex;
      }
      return true;
    }

    persist() {
      if (!this.ready || !global.LauncherLayout) return false;
      this.folderCounter = global.LauncherLayout.nextFolderNumber(this.pages, this.folderCounter);
      this.pruneEmptyPages();
      const layout = global.LauncherLayout.serialize(this.pages, this.dock, this.folderCounter);
      try {
        if (global.AndroidBridge?.saveLayout) {
          if (!global.AndroidBridge.saveLayout(JSON.stringify(layout))) throw new Error("Не удалось сохранить");
        } else {
          localStorage.setItem("launcher-layout-v1", JSON.stringify(layout));
        }
      } catch (error) {
        console.warn("Layout save failed", error);
        this.emit("state:error", "Не удалось сохранить рабочий стол");
        return false;
      }
      this.emit("state:persist", layout);
      return true;
    }

    readLayout() {
      try {
        const raw = global.AndroidBridge?.getSavedLayout?.() || localStorage.getItem("launcher-layout-v1");
        return raw ? JSON.parse(raw) : null;
      } catch (_) { return null; }
    }

    hydrateFromBridge() {
      try {
        const raw = global.AndroidBridge?.getAppliedTheme?.() || localStorage.getItem("launcher-theme");
        const theme = raw ? JSON.parse(raw) : null;
        if (theme && typeof theme === "object") this.setTheme(theme);
      } catch (_) {}
    }

    applySnapshot(pages, dock) {
      const previous = this.ready ? global.LauncherLayout.serialize(this.pages, this.dock, this.folderCounter) : this.readLayout();
      const result = global.LauncherLayout.reconcile(pages, dock, previous, this.controller?.targetIndex || 0);
      if (this.controller) {
        this.controller.progress = result.activeIndex;
        this.controller.targetIndex = result.activeIndex;
      }
      this.catalog = result.catalog;
      this.folderCounter = result.nextFolderNumber;
      this.pages = normalizePages(result.pages);
      this.dock = normalizeDock(result.dock);
      this.ready = true;
      this.persist();
      this.emit("catalog:change", this.catalog);
    }

  }

  // Only write style properties whose actual animation value changed. Keep cache
  // outside DOM to avoid repeated style serialization / selector work on every frame.
  const styleCache = new WeakMap();
  function setFrameStyle(node, property, value) {
    if (!node) return;
    let cached = styleCache.get(node);
    if (!cached) { cached = Object.create(null); styleCache.set(node, cached); }
    if (cached[property] === value) return;
    cached[property] = value;
    node.style[property] = value;
  }

  class BasePreview {
    constructor({ viewport, pageDots, pages, onLaunchApp, onOpenFolder }) {
      this.viewport = viewport;
      this.pageDots = pageDots;
      this.pages = normalizePages(pages);
      this.onLaunchApp = typeof onLaunchApp === "function" ? onLaunchApp : null;
      this.onOpenFolder = typeof onOpenFolder === "function" ? onOpenFolder : null;
      this.progress = 0;
      this.targetIndex = 0;
      this.isDragging = false;
      this.swipeLocked = false;
      this.startX = 0;
      this.startY = 0;
      this.startProgress = 0;
      this.lastX = 0;
      this.lastTime = 0;
      this.velocityX = 0;
      this.running = false;
      this._rafId = null;
      this._dragRafId = null;
      this._bound = {};
      this.viewportWidth = 360;
      this.viewportHeight = 640;
      this._visibleRange = null;
      this._activeDot = -1;
      this.sensitivity = 1.6;
    }

    get targetIndex() { return this._targetIndex || 0; }
    set targetIndex(value) {
      this._targetIndex = Number.isFinite(value) ? value : 0;
      if (this.running) global.LauncherSwipe?.startLoop(this);
    }

    measureViewport() {
      if (!this.viewport) return;
      this.viewportWidth = this.viewport.clientWidth || 360;
      this.viewportHeight = this.viewport.clientHeight || 640;
    }

    resetFrameCache() {
      this._visibleRange = null;
      this._activeDot = -1;
    }

    initScreen(node) {
      setFrameStyle(node, "visibility", "hidden");
      setFrameStyle(node, "pointerEvents", "none");
      setFrameStyle(node, "willChange", "auto");
    }

    // The range differs by effect. The existing formulas decide exactly which
    // rear screens are visible; only distant screens are skipped.
    forVisibleScreens(items, radius, visit, cube = false) {
      // Use the same absolute-distance predicate at the two boundaries, even
      // when floating-point rounding makes progress + radius an exact integer.
      let first = Math.max(0, Math.floor(this.progress - radius));
      let last = Math.min(items.length - 1, Math.ceil(this.progress + radius));
      while (first <= last && Math.abs(first - this.progress) > radius) first++;
      while (last >= first && Math.abs(last - this.progress) > radius) last--;
      const old = this._visibleRange;
      const element = item => cube ? item.el : item;
      if (old) {
        for (let i = old.first; i <= old.last; i++) {
          if (i >= first && i <= last) continue;
          const node = element(items[i]);
          this.initScreen(node);
        }
      }
      for (let i = first; i <= last; i++) {
        const item = items[i];
        const node = element(item);
        if (!old || i < old.first || i > old.last) {
          setFrameStyle(node, "visibility", "visible");
          if (!cube) setFrameStyle(node, "willChange", "transform, opacity");
        }
        visit(item, i);
      }
      this._visibleRange = { first, last };
    }

    updateDots() {
      const active = BasePreview.clamp(Math.round(this.progress), 0, this.pages.length - 1);
      if (this._activeDot === active) return;
      this.dots[this._activeDot]?.classList.toggle("active", false);
      this.dots[active]?.classList.toggle("active", true);
      this._activeDot = active;
    }

    cancelDragFrame() {
      if (this._dragRafId != null) { cancelAnimationFrame(this._dragRafId); this._dragRafId = null; }
    }

    static clamp(v, min, max) { return Math.max(min, Math.min(max, v)); }
    static canLaunch() { return !isClickSuppressed(); }

    renderIcon(app) {
      if (isFolderItem(app)) {
        const children = (app.apps || []).filter(sub => sub && !sub.__empty && !isFolderItem(sub)).slice(0, 4);
        return `<div class="folder-mini-grid" aria-hidden="true">${children.map(sub => `<span class="folder-mini-cell" style="background:${safeColor(sub.color)}">${iconHtml(sub)}</span>`).join("")}</div>`;
      }
      return iconHtml(app);
    }

    renderAppItem(prefix, app, pageIdx, slotIdx) {
      if (!app || app.__empty) {
        return `<div class="${prefix}-app-item is-empty" data-empty="1" data-page="${pageIdx}" data-slot="${slotIdx}"></div>`;
      }
      const isFolder = isFolderItem(app);
      return `
        <div class="${prefix}-app-item${isFolder ? " is-folder" : ""}"
             data-package="${escapeHtml(app.packageName || "")}" data-folder-id="${escapeHtml(app.id || "")}"
             data-label="${escapeHtml(app.label || app.title || "")}" data-page="${pageIdx}" data-slot="${slotIdx}">
          <div class="${prefix}-app-icon" style="background:${isFolder ? "rgba(255,255,255,0.14)" : safeColor(app.color)}">
            ${this.renderIcon(app)}
          </div>
          <span class="${prefix}-app-name">${escapeHtml(app.label || app.title || "")}</span>
        </div>
      `;
    }

    setPages(pages, keepIndex = true) {
      this.cancelDragFrame();
      this.pages = normalizePages(pages);
      const maxIdx = Math.max(0, this.pages.length - 1);
      const nextIdx = keepIndex ? BasePreview.clamp(Math.round(this.targetIndex), 0, maxIdx) : 0;
      this.progress = nextIdx;
      this.targetIndex = nextIdx;
      this.render();
    }

    start(initialIndex = 0) {
      this.stop();
      if (!this.viewport) return;
      this.running = true;
      const maxIdx = Math.max(0, (this.pages?.length || 1) - 1);
      const safeIdx = BasePreview.clamp(Number(initialIndex) || 0, 0, maxIdx);
      this.progress = safeIdx;
      this.targetIndex = safeIdx;
      if (global.LauncherSwipe) global.LauncherSwipe.bind(this);
      this.render();
      if (global.LauncherSwipe) global.LauncherSwipe.startLoop(this);
    }

    stop() {
      this.running = false;
      this.isDragging = false;
      this.swipeLocked = false;
      if (this._rafId != null) { cancelAnimationFrame(this._rafId); this._rafId = null; }
      this.cancelDragFrame();
      if (global.LauncherSwipe) global.LauncherSwipe.unbind(this);
    }

    resetGesture() {
      this.cancelDragFrame();
      this.isDragging = false;
      this.swipeLocked = false;
      this.velocityX = 0;
      const max = Math.max(0, this.pages.length - 1);
      this.targetIndex = BasePreview.clamp(Math.round(this.progress), 0, max);
    }

    render() {}
    layout() {}
  }

  class CubePreview extends BasePreview {
    constructor(opts) {
      super(opts);
      this.theme = opts.theme || {};
      this.prism = null; this.parallaxArt = null; this.faces = []; this.dots = []; this.sensitivity = 1.6;
    }
    render() {
      if (!this.viewport) return;
      this.viewport.innerHTML = "";
      if (this.pageDots) this.pageDots.innerHTML = "";
      this.faces = []; this.dots = [];
      this.resetFrameCache();
      this.measureViewport();
      this.viewport.style.background = (this.theme && this.theme.previewGradient) || "var(--bg, #090b10)";
      if (!this.pages.length) {
        showLoader(this.viewport, (this.theme && this.theme.name) || "Загрузка…");
        emitRendered({ type: "cube", pagesCount: 0 });
        return;
      }
      this.parallaxArt = document.createElement("div"); this.parallaxArt.className = "fs-parallax-art";
      const vignette = document.createElement("div"); vignette.className = "fs-art-vignette";
      this.prism = document.createElement("div"); this.prism.className = "fs-prism"; this.prism.style.willChange = "transform";
      this.viewport.append(this.parallaxArt, vignette, this.prism);

      this.pages.forEach((page, idx) => {
        const face = document.createElement("section");
        face.className = "fs-screen-face"; face.dataset.pageIndex = String(idx);
        face.style.backfaceVisibility = face.style.webkitBackfaceVisibility = "hidden";
        this.initScreen(face);
        const appsHtml = (page.apps || []).map((app, sIdx) => this.renderAppItem("fs", app, idx, sIdx)).join("");
        face.innerHTML = `<div class="fs-app-grid workspace-grid">${appsHtml}</div><div class="fs-shade-overlay"></div>`;
        this.prism.appendChild(face);
        const shade = face.querySelector(".fs-shade-overlay");
        // Black with animated opacity = the original rgba(0,0,0,a), but compositable.
        shade.style.background = "#000";
        this.faces.push({ el: face, shade, grid: face.querySelector(".fs-app-grid") });
        face.querySelectorAll(".fs-app-item:not(.is-empty)").forEach((item) => {
          item.addEventListener("click", () => {
            if (!BasePreview.canLaunch() || Math.abs(idx - this.progress) > 0.5) return;
            const slotIdx = Number(item.dataset.slot);
            const app = page.apps && page.apps[slotIdx];
            if (isFolderItem(app) && this.onOpenFolder) this.onOpenFolder(app, idx, slotIdx);
            else if (this.onLaunchApp) this.onLaunchApp({ packageName: item.dataset.package, label: item.dataset.label });
          });
        });
        if (this.pageDots) {
          const dot = document.createElement("span");
          dot.className = idx === Math.round(this.progress) ? "dot active" : "dot";
          dot.addEventListener("pointerdown", (e) => { e.stopPropagation(); this.targetIndex = idx; });
          this.pageDots.appendChild(dot); this.dots.push(dot);
        }
      });
      this.layout(); hideLoader(this.viewport); emitRendered({ type: "cube", pagesCount: this.pages.length });
    }
    layout() {
      if (!this.prism || !this.pages.length) return;
      const width = this.viewportWidth, radius = width * 0.5, angle = -this.progress * 90;
      setFrameStyle(this.prism, "transform", `translateZ(${-radius}px) rotateY(${angle.toFixed(3)}deg)`);
      this.forVisibleScreens(this.faces, 1.5, (f, idx) => {
        const diff = this.progress - idx, absDiff = Math.abs(diff);
        setFrameStyle(f.el, "transform", `rotateY(${idx * 90}deg) translateZ(${radius}px)`);
        setFrameStyle(f.shade, "opacity", (BasePreview.clamp((absDiff * 90) / 90, 0, 1) * 0.55).toFixed(3));
        setFrameStyle(f.el, "pointerEvents", absDiff < 0.5 ? "auto" : "none");
        if (f.grid) {
          setFrameStyle(f.grid, "transform", `translate3d(${(-diff * 22).toFixed(1)}px,0,0)`);
          setFrameStyle(f.grid, "opacity", BasePreview.clamp(1 - absDiff * 0.75, 0.25, 1).toFixed(3));
        }
      }, true);
      this.updateDots();
    }
  }

  function makeScreenClass(prefix, sensitivity, defaultBg, layoutFn) {
    return class extends BasePreview {
      constructor(opts) { super(opts); this.theme = opts.theme || {}; this.sensitivity = sensitivity; this.screens = []; this.grids = []; this.dots = []; }
      render() {
        if (!this.viewport) return;
        this.viewport.innerHTML = "";
        if (this.pageDots) this.pageDots.innerHTML = "";
        this.screens = []; this.grids = []; this.dots = [];
        this.resetFrameCache();
        this.measureViewport();
        this.viewport.style.background = (this.theme && this.theme.previewGradient) || defaultBg;
        if (!this.pages.length) {
          showLoader(this.viewport, (this.theme && this.theme.name) || "Загрузка…");
          emitRendered({ type: prefix, pagesCount: 0 });
          return;
        }
        const track = document.createElement("div"); track.className = `${prefix}-track`;
        this.pages.forEach((page, idx) => {
          const screen = document.createElement("section");
          screen.className = `${prefix}-screen`; screen.dataset.pageIndex = String(idx);
          screen.style.backfaceVisibility = screen.style.webkitBackfaceVisibility = "hidden";
          this.initScreen(screen);
          const appsHtml = (page.apps || []).map((app, sIdx) => this.renderAppItem(prefix, app, idx, sIdx)).join("");
          screen.innerHTML = `<div class="${prefix}-grid workspace-grid">${appsHtml}</div>`;
          track.appendChild(screen); this.screens.push(screen);
          this.grids.push(screen.querySelector(`.${prefix}-grid`));
          screen.querySelectorAll(`.${prefix}-app-item:not(.is-empty)`).forEach((item) => {
            item.addEventListener("click", () => {
              if (!BasePreview.canLaunch() || Math.abs(idx - this.progress) > 0.5) return;
              const slotIdx = Number(item.dataset.slot);
              const app = page.apps && page.apps[slotIdx];
              if (isFolderItem(app) && this.onOpenFolder) this.onOpenFolder(app, idx, slotIdx);
              else if (this.onLaunchApp) this.onLaunchApp({ packageName: item.dataset.package, label: item.dataset.label });
            });
          });
          if (this.pageDots) {
            const dot = document.createElement("span");
            dot.className = idx === Math.round(this.progress) ? "dot active" : "dot";
            dot.addEventListener("pointerdown", (e) => { e.stopPropagation(); this.targetIndex = idx; });
            this.pageDots.appendChild(dot); this.dots.push(dot);
          }
        });
        this.viewport.appendChild(track);
        this.layout(); hideLoader(this.viewport); emitRendered({ type: prefix, pagesCount: this.pages.length });
      }
      layout() {
        if (!this.screens.length || !this.pages.length) return;
        layoutFn.call(this, prefix);
        this.updateDots();
      }
    };
  }

  function styleNewScreen(scr, distance, transform) {
    setFrameStyle(scr, "pointerEvents", distance < 0.5 ? "auto" : "none");
    setFrameStyle(scr, "transform", transform);
    setFrameStyle(scr, "opacity", String(Math.max(0, 1 - distance * 0.68)));
    setFrameStyle(scr, "zIndex", String(20 - Math.round(distance * 10)));
    setFrameStyle(scr, "transition", "none");
  }
  const ANIMATION_TYPES = {
    cube: CubePreview,
    depth: makeScreenClass("depth", 1.4, "linear-gradient(135deg,#0a0e1a,#0f1f3a)", function (p) {
      const base = this.progress;
      this.forVisibleScreens(this.screens, 1.6, (scr, idx) => {
        const offset = idx - base, abs = Math.abs(offset);
        let z = 0, y = 0, scale = 1, opacity = 1;
        if (offset > 0) { z = -Math.min(offset, 2) * 320; scale = 1 - Math.min(offset, 2) * 0.1; opacity = Math.max(0, 0.45 - (offset - 1) * 0.15); }
        else if (offset < 0) { const g = Math.min(-offset, 2); z = g * 140; y = g * 90; scale = 1 + g * 0.1; opacity = Math.max(0, 1 - g * 1.5); }
        setFrameStyle(scr, "transform", `translate3d(0,${y.toFixed(1)}px,${z.toFixed(1)}px) scale(${scale.toFixed(3)})`);
        setFrameStyle(scr, "opacity", opacity.toFixed(2)); setFrameStyle(scr, "zIndex", String(20 - Math.round(abs * 10)));
        setFrameStyle(scr, "pointerEvents", abs < 0.5 ? "auto" : "none"); setFrameStyle(scr, "transition", "none");
        const grid = this.grids[idx];
        if (grid) setFrameStyle(grid, "opacity", BasePreview.clamp(1 - abs * 0.5, 0.5, 1).toFixed(3));
      });
    }),
    platforms: makeScreenClass("platforms", 1.5, "linear-gradient(135deg,#1a0f0a,#3d1a0a)", function (p) {
      const base = this.progress;
      this.forVisibleScreens(this.screens, 1.6, (scr, idx) => {
        const offset = idx - base, abs = Math.abs(offset);
        const isActive = abs < 0.5, g = Math.max(-offset, 0);
        setFrameStyle(scr, "transform", `translate3d(0,${((offset > 0 ? -offset * 120 : 0) + g * 200).toFixed(1)}px,${((offset > 0 ? -offset * 200 : 0) + g * 140).toFixed(1)}px) scale(${(isActive ? 1 : Math.max(0.75, 1 - abs * 0.1)).toFixed(3)})`);
        setFrameStyle(scr, "opacity", (offset < 0 ? Math.max(g > 0.6 ? 0 : 1 - g * 1.6, 0) : (isActive ? 1 : Math.max(0, 0.55 - abs * 0.18))).toFixed(2));
        setFrameStyle(scr, "zIndex", String(20 - Math.round(abs * 10))); setFrameStyle(scr, "pointerEvents", isActive ? "auto" : "none"); setFrameStyle(scr, "transition", "none");
        const grid = this.grids[idx];
        if (grid) setFrameStyle(grid, "opacity", BasePreview.clamp(1 - abs * 0.65, 0.35, 1).toFixed(3));
      });
    }),
    stack: makeScreenClass("stack", 1.6, "linear-gradient(135deg,#021a0f,#052e16)", function (p) {
      const base = this.progress;
      this.forVisibleScreens(this.screens, 2.2, (scr, idx) => {
        const offset = idx - base, abs = Math.abs(offset);
        const pos = Math.max(offset, 0), g = Math.max(-offset, 0);
        setFrameStyle(scr, "transform", `translate3d(${(pos * 8 - g * 320).toFixed(1)}px,${(pos * 24 + g * 80).toFixed(1)}px,${(-pos * 120).toFixed(1)}px) rotateZ(${(-pos * 1.5 - g * 16).toFixed(1)}deg) scale(${(1 - pos * 0.07).toFixed(3)})`);
        setFrameStyle(scr, "opacity", (offset < 0 ? Math.max(g > 0.6 ? 0 : 1 - g * 1.6, 0) : 1).toFixed(2));
        setFrameStyle(scr, "zIndex", String(20 - Math.round(offset * 10))); setFrameStyle(scr, "pointerEvents", abs < 0.5 ? "auto" : "none"); setFrameStyle(scr, "transition", "none");
        const grid = this.grids[idx];
        if (grid) setFrameStyle(grid, "opacity", BasePreview.clamp(1 - abs * 0.55, 0.45, 1).toFixed(3));
      });
    }),
    arc: makeScreenClass("arc", 1.5, "linear-gradient(135deg,#0f0520,#2e1065)", function (p) {
      const base = this.progress, radius = Math.min(this.viewportWidth, this.viewportHeight) * 0.55;
      this.forVisibleScreens(this.screens, 1.8, (scr, idx) => {
        const offset = idx - base, abs = Math.abs(offset);
        const isActive = abs < 0.5, rad = (Math.max(-80, Math.min(80, offset * 35)) * Math.PI) / 180;
        setFrameStyle(scr, "transform", `translate3d(${(Math.sin(rad) * radius).toFixed(1)}px,${((1 - Math.cos(rad)) * radius).toFixed(1)}px,${(-abs * 200).toFixed(1)}px) scale(${(1 - Math.min(abs, 2) * 0.08).toFixed(3)})`);
        setFrameStyle(scr, "opacity", (isActive ? 1 : Math.max(0, 0.55 - abs * 0.2)).toFixed(2));
        setFrameStyle(scr, "zIndex", String(20 - Math.round(abs * 10))); setFrameStyle(scr, "pointerEvents", isActive ? "auto" : "none"); setFrameStyle(scr, "transition", "none");
        const grid = this.grids[idx];
        if (grid) setFrameStyle(grid, "opacity", BasePreview.clamp(1 - abs * 0.65, 0.35, 1).toFixed(3));
      });
    }),
    flip: makeScreenClass("flip", 1.5, "linear-gradient(135deg,#001428,#00305a)", function (p) {
      const base = this.progress;
      this.forVisibleScreens(this.screens, 1.5, (scr, idx) => {
        const offset = idx - base, abs = Math.abs(offset);
        const isActive = abs < 0.5, rx = offset > 0 ? Math.min(offset, 1) * 90 : Math.max(offset, -1) * 90;
        setFrameStyle(scr, "transform", `translate3d(0,0,${(-abs * 220).toFixed(1)}px) rotateX(${rx.toFixed(1)}deg) scale(${(1 - Math.min(abs, 2) * 0.06).toFixed(3)})`);
        setFrameStyle(scr, "opacity", (isActive ? 1 : Math.max(0, 0.6 - abs * 0.3)).toFixed(2));
        setFrameStyle(scr, "zIndex", String(20 - Math.round(abs * 10))); setFrameStyle(scr, "pointerEvents", isActive ? "auto" : "none");
        setFrameStyle(scr, "transformOrigin", offset > 0 ? "50% 0%" : "50% 100%"); setFrameStyle(scr, "transition", "none");
        const grid = this.grids[idx];
        if (grid) setFrameStyle(grid, "opacity", BasePreview.clamp(1 - abs * 0.65, 0.35, 1).toFixed(3));
      });
    }),
    zoom: makeScreenClass("zoom", 1.5, "linear-gradient(135deg,#1a0208,#4a0415)", function (p) {
      const base = this.progress;
      this.forVisibleScreens(this.screens, 1.5, (scr, idx) => {
        const offset = idx - base, abs = Math.abs(offset);
        let scale = 1, opacity = 1;
        if (offset > 0) { scale = Math.max(0.72, 1 - offset * 0.22); opacity = Math.max(0, 0.6 - offset * 0.35); }
        else if (offset < 0) { const g = Math.min(-offset, 2); scale = Math.min(1.28, 1 + g * 0.18); opacity = Math.max(0, 1 - g * 1.4); }
        setFrameStyle(scr, "transform", `translate3d(0,0,0) scale(${scale.toFixed(3)})`);
        setFrameStyle(scr, "opacity", opacity.toFixed(2)); setFrameStyle(scr, "zIndex", String(20 - Math.round(abs * 10)));
        setFrameStyle(scr, "pointerEvents", abs < 0.5 ? "auto" : "none"); setFrameStyle(scr, "transition", "none");
        const grid = this.grids[idx];
        if (grid) setFrameStyle(grid, "opacity", BasePreview.clamp(1 - abs * 0.6, 0.4, 1).toFixed(3));
      });
    }),
    fan: makeScreenClass("fan", 1.5, "linear-gradient(135deg,#1a0f00,#422006)", function (p) {
      const base = this.progress;
      this.forVisibleScreens(this.screens, 2.0, (scr, idx) => {
        const offset = idx - base, abs = Math.abs(offset);
        const isActive = abs < 0.5;
        setFrameStyle(scr, "transform", `translate3d(${(offset * 55).toFixed(1)}px,${(-abs * 14).toFixed(1)}px,0) rotateZ(${(offset * 5).toFixed(1)}deg) scale(${(1 - Math.min(abs, 2) * 0.12).toFixed(3)})`);
        setFrameStyle(scr, "transformOrigin", "50% 100%"); setFrameStyle(scr, "opacity", (isActive ? 1 : Math.max(0, 0.65 - abs * 0.22)).toFixed(2));
        setFrameStyle(scr, "zIndex", String(20 - Math.round(abs * 10))); setFrameStyle(scr, "pointerEvents", isActive ? "auto" : "none"); setFrameStyle(scr, "transition", "none");
        const grid = this.grids[idx];
        if (grid) {
          setFrameStyle(grid, "opacity", BasePreview.clamp(1 - abs * 0.65, 0.35, 1).toFixed(3));
          setFrameStyle(grid, "transform", isActive ? "scale(1)" : "scale(0.9)");
        }
      });
    })
    ,carousel: makeScreenClass("carousel", 1.35, "linear-gradient(135deg,#08252b,#155e75)", function () {
      const w = this.viewportWidth;
      this.forVisibleScreens(this.screens, 1.35, (scr, i) => {
        const d = i - this.progress, a = Math.abs(d);
        const x = d * w * 0.78;
        styleNewScreen(scr, a, `translate3d(${x}px,0,${-a * 170}px) rotateY(${-d * 48}deg) scale(${1- Math.min(a,1.4)*.08})`);
      });
    }),
    origami: makeScreenClass("origami", 1.25, "linear-gradient(135deg,#291a29,#733d59)", function () {
      const w = this.viewportWidth;
      this.forVisibleScreens(this.screens, 1.35, (scr, i) => {
        const d = i - this.progress, a = Math.abs(d);
        setFrameStyle(scr, "transformOrigin", d < 0 ? "100% 50%" : "0% 50%");
        styleNewScreen(scr,a,`translate3d(${d*w*.86}px,0,${-a*80}px) rotateY(${d*65}deg)`);
      });
    }),
    spiral: makeScreenClass("spiral", 1.35, "linear-gradient(135deg,#1e1639,#513b82)", function () {
      const w = this.viewportWidth;
      this.forVisibleScreens(this.screens, 1.35, (scr, i) => {
        const d=i-this.progress,a=Math.abs(d);
        styleNewScreen(scr,a,`translate3d(${d*w*.47}px,${a*80}px,${-a*240}px) rotateZ(${d*34}deg) scale(${1-Math.min(a,1.5)*.27})`);
      });
    }),
    elevator: makeScreenClass("elevator", 1.45, "linear-gradient(135deg,#182d28,#3d6756)", function () {
      const h = this.viewportHeight;
      this.forVisibleScreens(this.screens, 1.35, (scr, i) => {
        const d=i-this.progress,a=Math.abs(d);
        styleNewScreen(scr,a,`translate3d(0,${d*h*.82}px,${-a*130}px) scale(${1-Math.min(a,1.4)*.06})`);
      });
    })
  };

  function createAnimationController(type, opts) {
    const normalized = THEME_ALIASES[String(type || "").toLowerCase()] || "cube";
    const Ctor = ANIMATION_TYPES[normalized] || CubePreview;
    return new Ctor(opts);
  }

  const store = new LauncherStore();
  global.DEFAULT_PAGES = DEFAULT_PAGES;
  global.createAnimationController = createAnimationController;
  global.LauncherCore = {
    GRID_COLS, GRID_ROWS, GRID_SIZE, DOCK_SLOTS, THEME_ALIASES,
    resolveAnimationType, isDnDActive, isClickSuppressed, isFolderItem,
    normalizePages, normalizeDock, compactDockForSave, findFirstEmptySlot,
    showLoader, hideLoader, removeStaticBootLoader, emitRendered,
    escapeHtml, safeColor, iconHtml, BasePreview, createAnimationController, store
  };
})(window);
