(function (global) {
  "use strict";

  if (global.__launcherAnimationsLoaded) return;
  global.__launcherAnimationsLoaded = true;

  const DEFAULT_PAGES = [];
  const GRID_COLS = 4;
  const GRID_ROWS = 6;
  const GRID_SIZE = GRID_COLS * GRID_ROWS;
  const DOCK_SIZE = 4;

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
    fan: "fan"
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
    return Boolean(isDnDActive() || (dnd && dnd.suppressClick));
  }

  function isFolderItem(app) {
    return Boolean(app && (app.type === "folder" || Array.isArray(app.apps)));
  }

  function cloneAppItem(app) {
    if (!app || app.__empty) return { __empty: true };
    const copy = Object.assign({}, app);
    if (Array.isArray(app.apps)) {
      copy.apps = app.apps
        .map((sub) => (sub && !sub.__empty ? Object.assign({}, sub) : { __empty: true }))
        .filter((sub) => !sub.__empty);
    }
    return copy;
  }

  function ensureLoaderStyles() {
    if (document.getElementById("launcher-loader-style")) return;
    const style = document.createElement("style");
    style.id = "launcher-loader-style";
    style.textContent = `
      .launcher-loader {
        position: absolute;
        inset: 0;
        display: flex;
        flex-direction: column;
        align-items: center;
        justify-content: center;
        gap: 12px;
        z-index: 40;
        pointer-events: none;
        color: var(--text, #f9fafb);
        font-size: 14px;
        opacity: 1;
        transition: opacity 0.18s ease;
      }
      .launcher-loader.is-hidden { opacity: 0; }
      .launcher-loader-spinner {
        width: 32px;
        height: 32px;
        border-radius: 50%;
        border: 3px solid rgba(255, 255, 255, 0.18);
        border-top-color: var(--accent, #38bdf8);
        animation: launcherSpin 0.8s linear infinite;
      }
      @keyframes launcherSpin { to { transform: rotate(360deg); } }
      body.launcher-dnd-active [class$="-app-item"].is-empty {
        opacity: 0.55;
        border: 1.5px dashed rgba(56, 189, 248, 0.55);
        border-radius: 18px;
      }
      body.launcher-dnd-active [class$="-app-item"].is-empty.dnd-drop-target {
        opacity: 1;
        background: rgba(56, 189, 248, 0.18);
        border-color: var(--accent, #38bdf8);
      }
      body.launcher-dnd-active .dock-slot.is-empty {
        border: 1.5px dashed rgba(56, 189, 248, 0.55);
        background: rgba(56, 189, 248, 0.10);
      }
      body.launcher-dnd-active .dock-slot.dnd-drop-target,
      body.launcher-dnd-active [class$="-app-item"].dnd-drop-target {
        outline: 2px solid var(--accent, #38bdf8);
        outline-offset: 2px;
        border-radius: 18px;
      }
      .dnd-virtual-slot {
        position: fixed;
        z-index: 950;
        pointer-events: none;
        border-radius: 18px;
        border: 2px dashed var(--accent, #38bdf8);
        background: rgba(56, 189, 248, 0.16);
        box-shadow: 0 0 0 2px rgba(9, 11, 16, 0.45);
        display: none;
      }
      .dnd-virtual-slot.visible {
        display: block;
      }
      .dnd-ghost.is-dragging {
        position: fixed;
        left: 0;
        top: 0;
        width: 64px;
        height: 64px;
        z-index: 990;
        pointer-events: none;
        display: grid;
        place-items: center;
        border-radius: 18px;
        background: rgba(255, 255, 255, 0.14);
        backdrop-filter: blur(8px);
        box-shadow: 0 12px 28px rgba(0, 0, 0, 0.45);
      }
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
    try {
      document.dispatchEvent(new CustomEvent("launcher:rendered", { detail }));
    } catch (_) {}
    if (typeof global.__launcherOnRendered === "function") {
      try { global.__launcherOnRendered(detail); } catch (_) {}
    }
  }

  function normalizePages(rawPages) {
    if (!Array.isArray(rawPages)) return [];
    return rawPages.map((page) => {
      const apps = Array.isArray(page && page.apps) ? page.apps.slice(0, GRID_SIZE) : [];
      while (apps.length < GRID_SIZE) apps.push({ __empty: true });
      return Object.assign({}, page, { apps });
    });
  }

  function normalizeDock(rawDock) {
    const list = Array.isArray(rawDock) ? rawDock.slice(0, DOCK_SIZE) : [];
    const slots = [];
    for (let i = 0; i < DOCK_SIZE; i++) {
      const item = list[i];
      if (!item || item.__empty) {
        slots.push({ __empty: true });
      } else {
        slots.push(item);
      }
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
    const newPage = { apps: Array.from({ length: GRID_SIZE }, () => ({ __empty: true })) };
    pages.push(newPage);
    return { pageIdx: pages.length - 1, slotIdx: 0 };
  }

  // ==================== БАЗОВЫЙ КЛАСС ====================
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
      this._bound = {};
      this.sensitivity = 1.6;
    }

    static clamp(v, min, max) {
      return Math.max(min, Math.min(max, v));
    }

    static canLaunch() {
      return !isClickSuppressed();
    }

    renderIcon(app) {
      if (!app || app.__empty) return "";
      if (isFolderItem(app)) {
        const thumbs = (app.apps || []).slice(0, 4).map((sub) => {
          if (sub && sub.iconBase64) {
            return `<img src="data:image/png;base64,${sub.iconBase64}" alt="${sub.label || ""}" />`;
          }
          return `<span>${(sub && (sub.icon || (sub.label || "?").charAt(0))) || ""}</span>`;
        }).join("");
        return `<div class="folder-mini-grid">${thumbs}</div>`;
      }
      if (app.iconBase64) {
        return `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label || ""}" />`;
      }
      if (app.icon) return app.icon;
      return (app.label || "?").charAt(0).toUpperCase();
    }

    renderAppItem(prefix, app, pageIdx, slotIdx) {
      if (!app || app.__empty) {
        return `<div class="${prefix}-app-item is-empty" data-empty="1" data-page="${pageIdx}" data-slot="${slotIdx}"></div>`;
      }
      const isFolder = isFolderItem(app);
      return `
        <div class="${prefix}-app-item${isFolder ? " is-folder" : ""}"
             data-package="${app.packageName || ""}"
             data-folder-id="${app.id || ""}"
             data-label="${app.label || app.title || ""}"
             data-page="${pageIdx}"
             data-slot="${slotIdx}">
          <div class="${prefix}-app-icon" style="background:${app.color || (isFolder ? "rgba(255,255,255,0.14)" : "var(--card)")}">
            ${this.renderIcon(app)}
          </div>
          <span class="${prefix}-app-name">${app.label || app.title || ""}</span>
        </div>
      `;
    }

    setPages(pages, keepIndex = true) {
      this.pages = normalizePages(pages);
      const maxIdx = Math.max(0, this.pages.length - 1);
      const nextIdx = keepIndex
        ? BasePreview.clamp(Math.round(this.targetIndex), 0, maxIdx)
        : 0;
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
      this.bindEvents();
      this.render();
      this.loop();
    }

    stop() {
      this.running = false;
      this.isDragging = false;
      this.swipeLocked = false;
      if (this._rafId) {
        cancelAnimationFrame(this._rafId);
        this._rafId = null;
      }
      this.unbindEvents();
    }

    resetGesture() {
      this.isDragging = false;
      this.swipeLocked = false;
      this.velocityX = 0;
      const max = Math.max(0, this.pages.length - 1);
      this.targetIndex = BasePreview.clamp(Math.round(this.progress), 0, max);
    }

    bindEvents() {
      this.unbindEvents();

      this._bound.start = (x, y) => {
        if (isDnDActive() || this.pages.length <= 1) return;
        this.startX = x;
        this.startY = y;
        this.swipeLocked = false;
        this.isDragging = false;
        this.lastX = x;
        this.lastTime = performance.now();
        this.velocityX = 0;
        this.startProgress = this.progress;
      };

      this._bound.move = (x, y) => {
        if (isDnDActive()) {
          this.resetGesture();
          return;
        }
        const dx = x - this.startX;
        const dy = y - this.startY;
        if (!this.swipeLocked) {
          if (Math.hypot(dx, dy) < 12) return;
          if (Math.abs(dx) > Math.abs(dy) * 1.35) {
            this.swipeLocked = true;
            this.isDragging = true;
          } else {
            return;
          }
        }
        if (!this.isDragging) return;

        const now = performance.now();
        const dt = Math.max(now - this.lastTime, 1);
        this.velocityX = (x - this.lastX) / dt;
        this.lastX = x;
        this.lastTime = now;

        const width = this.viewport.clientWidth || 360;
        const delta = -(dx / width) * this.sensitivity;
        const maxIdx = Math.max(0, this.pages.length - 1);
        this.progress = BasePreview.clamp(this.startProgress + delta, 0, maxIdx);
        this.layout();
      };

      this._bound.end = () => {
        const wasDragging = this.isDragging;
        this.isDragging = false;
        this.swipeLocked = false;
        if (!wasDragging) return;

        const max = Math.max(0, this.pages.length - 1);
        if (isDnDActive()) {
          this.targetIndex = BasePreview.clamp(Math.round(this.progress), 0, max);
          return;
        }

        const moved = this.progress - this.startProgress;
        const baseIndex = Math.round(this.startProgress);

        if (this.velocityX < -0.25 || moved > 0.18) {
          this.targetIndex = BasePreview.clamp(baseIndex + 1, 0, max);
        } else if (this.velocityX > 0.25 || moved < -0.18) {
          this.targetIndex = BasePreview.clamp(baseIndex - 1, 0, max);
        } else {
          this.targetIndex = BasePreview.clamp(Math.round(this.progress), 0, max);
        }
      };

      this._bound.onTouchStart = (e) => {
        if (isDnDActive()) return;
        if (e.touches && e.touches.length === 1) {
          this._bound.start(e.touches[0].clientX, e.touches[0].clientY);
        }
      };

      this._bound.onTouchMove = (e) => {
        if (isDnDActive()) {
          this.resetGesture();
          return;
        }
        if (e.touches && e.touches.length === 1) {
          this._bound.move(e.touches[0].clientX, e.touches[0].clientY);
          if (this.isDragging && e.cancelable) e.preventDefault();
        }
      };

      this._bound.onMouseDown = (e) => {
        if (e.button !== 0 || isDnDActive()) return;
        this._bound.start(e.clientX, e.clientY);
      };

      this._bound.onMouseMove = (e) => {
        if (isDnDActive()) {
          this.resetGesture();
          return;
        }
        if (!this.swipeLocked && !this.isDragging) return;
        this._bound.move(e.clientX, e.clientY);
      };

      this.viewport.addEventListener("touchstart", this._bound.onTouchStart, { passive: true });
      this.viewport.addEventListener("touchmove", this._bound.onTouchMove, { passive: false });
      this.viewport.addEventListener("touchend", this._bound.end, { passive: true });
      this.viewport.addEventListener("touchcancel", this._bound.end, { passive: true });
      this.viewport.addEventListener("mousedown", this._bound.onMouseDown);
      global.addEventListener("mousemove", this._bound.onMouseMove);
      global.addEventListener("mouseup", this._bound.end);
    }

    unbindEvents() {
      if (!this.viewport || !this._bound.onTouchStart) return;
      this.viewport.removeEventListener("touchstart", this._bound.onTouchStart);
      this.viewport.removeEventListener("touchmove", this._bound.onTouchMove);
      this.viewport.removeEventListener("touchend", this._bound.end);
      this.viewport.removeEventListener("touchcancel", this._bound.end);
      this.viewport.removeEventListener("mousedown", this._bound.onMouseDown);
      global.removeEventListener("mousemove", this._bound.onMouseMove);
      global.removeEventListener("mouseup", this._bound.end);
      this._bound = {};
    }

    loop() {
      if (!this.running) return;
      if (isDnDActive()) {
        this.isDragging = false;
        this.swipeLocked = false;
      } else if (!this.isDragging) {
        this.progress += (this.targetIndex - this.progress) * 0.11;
        if (Math.abs(this.targetIndex - this.progress) < 0.001) {
          this.progress = this.targetIndex;
        }
      }
      this.layout();
      this._rafId = requestAnimationFrame(() => this.loop());
    }

    render() {}
    layout() {}
  }

  // ==================== 1. КУБ ====================
  class CubePreview extends BasePreview {
    constructor(opts) {
      super(opts);
      this.theme = opts.theme || {};
      this.prism = null;
      this.parallaxArt = null;
      this.faces = [];
      this.dots = [];
      this.sensitivity = 1.6;
    }

    render() {
      if (!this.viewport) return;
      this.viewport.innerHTML = "";
      if (this.pageDots) this.pageDots.innerHTML = "";
      this.faces = [];
      this.dots = [];

      this.viewport.style.background =
        (this.theme && this.theme.previewGradient) || "var(--bg, #090b10)";

      if (!this.pages.length) {
        showLoader(this.viewport, (this.theme && this.theme.name) || "Загрузка…");
        emitRendered({ type: "cube", pagesCount: 0 });
        return;
      }

      this.parallaxArt = document.createElement("div");
      this.parallaxArt.className = "fs-parallax-art";
      this.viewport.appendChild(this.parallaxArt);

      const vignette = document.createElement("div");
      vignette.className = "fs-art-vignette";
      this.viewport.appendChild(vignette);

      this.prism = document.createElement("div");
      this.prism.className = "fs-prism";
      this.prism.style.willChange = "transform";
      this.viewport.appendChild(this.prism);

      this.pages.forEach((page, idx) => {
        const face = document.createElement("section");
        face.className = "fs-screen-face";
        face.dataset.pageIndex = String(idx);
        face.style.backfaceVisibility = "hidden";
        face.style.webkitBackfaceVisibility = "hidden";

        const appsHtml = (page.apps || [])
          .map((app, sIdx) => this.renderAppItem("fs", app, idx, sIdx))
          .join("");
        face.innerHTML = `<div class="fs-app-grid">${appsHtml}</div><div class="fs-shade-overlay"></div>`;

        this.prism.appendChild(face);
        this.faces.push({
          el: face,
          shade: face.querySelector(".fs-shade-overlay"),
          grid: face.querySelector(".fs-app-grid")
        });

        face.querySelectorAll(".fs-app-item:not(.is-empty)").forEach((item) => {
          item.addEventListener("click", () => {
            if (!BasePreview.canLaunch()) return;
            if (Math.abs(idx - this.progress) > 0.5) return;
            const slotIdx = Number(item.dataset.slot);
            const app = page.apps && page.apps[slotIdx];
            if (isFolderItem(app) && this.onOpenFolder) {
              this.onOpenFolder(app, idx, slotIdx);
            } else if (this.onLaunchApp) {
              this.onLaunchApp({ packageName: item.dataset.package, label: item.dataset.label });
            }
          });
        });

        if (this.pageDots) {
          const dot = document.createElement("span");
          dot.className = idx === Math.round(this.progress) ? "dot active" : "dot";
          dot.addEventListener("pointerdown", (e) => {
            e.stopPropagation();
            this.targetIndex = idx;
          });
          this.pageDots.appendChild(dot);
          this.dots.push(dot);
        }
      });

      this.layout();
      hideLoader(this.viewport);
      emitRendered({ type: "cube", pagesCount: this.pages.length });
    }

    layout() {
      if (!this.prism || !this.pages.length) return;
      const width = this.viewport.clientWidth || 360;
      const radius = width * 0.5;
      const angle = -this.progress * 90;

      this.prism.style.transform = `translateZ(${-radius}px) rotateY(${angle.toFixed(3)}deg)`;

      this.faces.forEach((f, idx) => {
        const diff = this.progress - idx;
        const absDiff = Math.abs(diff);
        const visible = absDiff <= 1.5;
        f.el.style.visibility = visible ? "visible" : "hidden";
        if (!visible) return;

        f.el.style.transform = `rotateY(${idx * 90}deg) translateZ(${radius}px)`;
        const isActive = absDiff < 0.5;
        const darkness = BasePreview.clamp((absDiff * 90) / 90, 0, 1) * 0.55;
        f.shade.style.background = `rgba(0,0,0,${darkness.toFixed(3)})`;
        f.el.style.pointerEvents = isActive ? "auto" : "none";

        if (f.grid) {
          const shift = -diff * 22;
          const gridOpacity = BasePreview.clamp(1 - absDiff * 0.75, 0.25, 1);
          f.grid.style.transform = `translate3d(${shift.toFixed(1)}px,0,0)`;
          f.grid.style.opacity = gridOpacity.toFixed(3);
        }
      });

      const active = BasePreview.clamp(Math.round(this.progress), 0, this.pages.length - 1);
      this.dots.forEach((d, i) => d.classList.toggle("active", i === active));
    }
  }

  // ==================== 2–8. ЭКРАНЫ ====================
  function makeScreenClass(prefix, sensitivity, defaultBg, layoutFn) {
    return class extends BasePreview {
      constructor(opts) {
        super(opts);
        this.theme = opts.theme || {};
        this.sensitivity = sensitivity;
        this.screens = [];
        this.dots = [];
      }

      render() {
        if (!this.viewport) return;
        this.viewport.innerHTML = "";
        if (this.pageDots) this.pageDots.innerHTML = "";
        this.screens = [];
        this.dots = [];

        this.viewport.style.background =
          (this.theme && this.theme.previewGradient) || defaultBg;

        if (!this.pages.length) {
          showLoader(this.viewport, (this.theme && this.theme.name) || "Загрузка…");
          emitRendered({ type: prefix, pagesCount: 0 });
          return;
        }

        const track = document.createElement("div");
        track.className = `${prefix}-track`;

        this.pages.forEach((page, idx) => {
          const screen = document.createElement("section");
          screen.className = `${prefix}-screen`;
          screen.dataset.pageIndex = String(idx);
          screen.style.backfaceVisibility = "hidden";
          screen.style.webkitBackfaceVisibility = "hidden";

          const appsHtml = (page.apps || [])
            .map((app, sIdx) => this.renderAppItem(prefix, app, idx, sIdx))
            .join("");
          screen.innerHTML = `<div class="${prefix}-grid">${appsHtml}</div>`;
          track.appendChild(screen);
          this.screens.push(screen);

          screen.querySelectorAll(`.${prefix}-app-item:not(.is-empty)`).forEach((item) => {
            item.addEventListener("click", () => {
              if (!BasePreview.canLaunch()) return;
              if (Math.abs(idx - this.progress) > 0.5) return;
              const slotIdx = Number(item.dataset.slot);
              const app = page.apps && page.apps[slotIdx];
              if (isFolderItem(app) && this.onOpenFolder) {
                this.onOpenFolder(app, idx, slotIdx);
              } else if (this.onLaunchApp) {
                this.onLaunchApp({ packageName: item.dataset.package, label: item.dataset.label });
              }
            });
          });

          if (this.pageDots) {
            const dot = document.createElement("span");
            dot.className = idx === Math.round(this.progress) ? "dot active" : "dot";
            dot.addEventListener("pointerdown", (e) => {
              e.stopPropagation();
              this.targetIndex = idx;
            });
            this.pageDots.appendChild(dot);
            this.dots.push(dot);
          }
        });

        this.viewport.appendChild(track);
        this.layout();
        hideLoader(this.viewport);
        emitRendered({ type: prefix, pagesCount: this.pages.length });
      }

      layout() {
        if (!this.screens.length || !this.pages.length) return;
        layoutFn.call(this, prefix);
        const active = BasePreview.clamp(Math.round(this.progress), 0, this.pages.length - 1);
        this.dots.forEach((d, i) => d.classList.toggle("active", i === active));
      }
    };
  }

  const DepthPreview = makeScreenClass("depth", 1.4, "linear-gradient(135deg,#0a0e1a,#0f1f3a)", function (prefix) {
    const base = this.progress;
    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const visible = abs <= 1.6;
      scr.style.visibility = visible ? "visible" : "hidden";
      if (!visible) return;
      const isActive = abs < 0.5;
      let z = 0, y = 0, scale = 1, opacity = 1;
      if (offset > 0) { z = -Math.min(offset, 2) * 320; scale = 1 - Math.min(offset, 2) * 0.1; opacity = Math.max(0, 0.45 - (offset - 1) * 0.15); }
      else if (offset < 0) { const gone = Math.min(-offset, 2); z = gone * 140; y = gone * 90; scale = 1 + gone * 0.1; opacity = Math.max(0, 1 - gone * 1.5); }
      scr.style.transform = `translate3d(0, ${y.toFixed(1)}px, ${z.toFixed(1)}px) scale(${scale.toFixed(3)})`;
      scr.style.opacity = opacity.toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.transition = "none";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) grid.style.opacity = BasePreview.clamp(1 - abs * 0.5, 0.5, 1).toFixed(3);
    });
  });

  const PlatformsPreview = makeScreenClass("platforms", 1.5, "linear-gradient(135deg,#1a0f0a,#3d1a0a)", function (prefix) {
    const base = this.progress;
    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const visible = abs <= 1.6;
      scr.style.visibility = visible ? "visible" : "hidden";
      if (!visible) return;
      const isActive = abs < 0.5;
      const depthY = offset > 0 ? -offset * 120 : 0;
      const depthZ = offset > 0 ? -offset * 200 : 0;
      const scale = isActive ? 1 : Math.max(0.75, 1 - abs * 0.1);
      const opacity = isActive ? 1 : Math.max(0, 0.55 - abs * 0.18);
      const gone = Math.max(-offset, 0);
      scr.style.transform = `translate3d(0, ${(depthY + gone * 200).toFixed(1)}px, ${(depthZ + gone * 140).toFixed(1)}px) scale(${scale.toFixed(3)})`;
      scr.style.opacity = (offset < 0 ? Math.max(gone > 0.6 ? 0 : 1 - gone * 1.6, 0) : opacity).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.transition = "none";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) grid.style.opacity = BasePreview.clamp(1 - abs * 0.65, 0.35, 1).toFixed(3);
    });
  });

  const StackPreview = makeScreenClass("stack", 1.6, "linear-gradient(135deg,#021a0f,#052e16)", function (prefix) {
    const base = this.progress;
    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const visible = abs <= 2.2;
      scr.style.visibility = visible ? "visible" : "hidden";
      if (!visible) return;
      const isActive = abs < 0.5;
      const z = -Math.max(offset, 0) * 120;
      const y = Math.max(offset, 0) * 24;
      const x = Math.max(offset, 0) * 8;
      const scale = 1 - Math.max(offset, 0) * 0.07;
      const rotateZ = -Math.max(offset, 0) * 1.5;
      const gone = Math.max(-offset, 0);
      scr.style.transform = `translate3d(${(x - gone * 320).toFixed(1)}px, ${(y + gone * 80).toFixed(1)}px, ${z.toFixed(1)}px) rotateZ(${(rotateZ - gone * 16).toFixed(1)}deg) scale(${scale.toFixed(3)})`;
      scr.style.opacity = (offset < 0 ? Math.max(gone > 0.6 ? 0 : 1 - gone * 1.6, 0) : 1).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(offset * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.transition = "none";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) grid.style.opacity = BasePreview.clamp(1 - abs * 0.55, 0.45, 1).toFixed(3);
    });
  });

  const ArcPreview = makeScreenClass("arc", 1.5, "linear-gradient(135deg,#0f0520,#2e1065)", function (prefix) {
    const base = this.progress;
    const radius = Math.min(this.viewport.clientWidth || 360, this.viewport.clientHeight || 640) * 0.55;
    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const visible = abs <= 1.8;
      scr.style.visibility = visible ? "visible" : "hidden";
      if (!visible) return;
      const isActive = abs < 0.5;
      const angleRad = (Math.max(-80, Math.min(80, offset * 35)) * Math.PI) / 180;
      scr.style.transform = `translate3d(${(Math.sin(angleRad) * radius).toFixed(1)}px, ${((1 - Math.cos(angleRad)) * radius).toFixed(1)}px, ${(-abs * 200).toFixed(1)}px) scale(${(1 - Math.min(abs, 2) * 0.08).toFixed(3)})`;
      scr.style.opacity = (isActive ? 1 : Math.max(0, 0.55 - abs * 0.2)).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.transition = "none";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) grid.style.opacity = BasePreview.clamp(1 - abs * 0.65, 0.35, 1).toFixed(3);
    });
  });

  const FlipPreview = makeScreenClass("flip", 1.5, "linear-gradient(135deg,#001428,#00305a)", function (prefix) {
    const base = this.progress;
    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const visible = abs <= 1.5;
      scr.style.visibility = visible ? "visible" : "hidden";
      if (!visible) return;
      const isActive = abs < 0.5;
      const rotateX = offset > 0 ? Math.min(offset, 1) * 90 : Math.max(offset, -1) * 90;
      scr.style.transform = `translate3d(0, 0, ${(-abs * 220).toFixed(1)}px) rotateX(${rotateX.toFixed(1)}deg) scale(${(1 - Math.min(abs, 2) * 0.06).toFixed(3)})`;
      scr.style.opacity = (isActive ? 1 : Math.max(0, 0.6 - abs * 0.3)).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.transformOrigin = offset > 0 ? "50% 0%" : "50% 100%";
      scr.style.transition = "none";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) grid.style.opacity = BasePreview.clamp(1 - abs * 0.65, 0.35, 1).toFixed(3);
    });
  });

  const ZoomPreview = makeScreenClass("zoom", 1.5, "linear-gradient(135deg,#1a0208,#4a0415)", function (prefix) {
    const base = this.progress;
    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const visible = abs <= 1.5;
      scr.style.visibility = visible ? "visible" : "hidden";
      if (!visible) return;
      const isActive = abs < 0.5;
      let scale = 1, opacity = 1;
      if (offset > 0) { scale = Math.max(0.72, 1 - offset * 0.22); opacity = Math.max(0, 0.6 - offset * 0.35); }
      else if (offset < 0) { const gone = Math.min(-offset, 2); scale = Math.min(1.28, 1 + gone * 0.18); opacity = Math.max(0, 1 - gone * 1.4); }
      scr.style.transform = `translate3d(0, 0, 0) scale(${scale.toFixed(3)})`;
      scr.style.opacity = opacity.toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.transition = "none";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) grid.style.opacity = BasePreview.clamp(1 - abs * 0.6, 0.4, 1).toFixed(3);
    });
  });

  const FanPreview = makeScreenClass("fan", 1.5, "linear-gradient(135deg,#1a0f00,#422006)", function (prefix) {
    const base = this.progress;
    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const visible = abs <= 2.0;
      scr.style.visibility = visible ? "visible" : "hidden";
      if (!visible) return;
      const isActive = abs < 0.5;
      scr.style.transform = `translate3d(${(offset * 55).toFixed(1)}px, ${(-abs * 14).toFixed(1)}px, 0) rotateZ(${(offset * 5).toFixed(1)}deg) scale(${(1 - Math.min(abs, 2) * 0.12).toFixed(3)})`;
      scr.style.transformOrigin = "50% 100%";
      scr.style.opacity = (isActive ? 1 : Math.max(0, 0.65 - abs * 0.22)).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.transition = "none";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) {
        grid.style.opacity = BasePreview.clamp(1 - abs * 0.65, 0.35, 1).toFixed(3);
        grid.style.transform = isActive ? "scale(1)" : "scale(0.9)";
      }
    });
  });

  const ANIMATION_TYPES = {
    cube: CubePreview,
    depth: DepthPreview,
    platforms: PlatformsPreview,
    stack: StackPreview,
    arc: ArcPreview,
    flip: FlipPreview,
    zoom: ZoomPreview,
    fan: FanPreview
  };

  function createAnimationController(type, opts) {
    const normalized = THEME_ALIASES[String(type || "").toLowerCase()] || "cube";
    const Ctor = ANIMATION_TYPES[normalized] || CubePreview;
    return new Ctor(opts);
  }

  let currentTheme = null;
  let currentType = "cube";
  let currentPages = DEFAULT_PAGES;
  let currentDock = normalizeDock([]);
  let currentController = null;
  let dockDelegationBound = false;
  let dndBound = false;
  let folderCounter = 1;
  let openFolderCtx = null;

  function persistState() {
    if (global.AndroidBridge) {
      if (typeof global.AndroidBridge.savePages === "function") {
        try { global.AndroidBridge.savePages(JSON.stringify(currentPages)); } catch (_) {}
      }
      if (typeof global.AndroidBridge.saveDockApps === "function") {
        try { global.AndroidBridge.saveDockApps(JSON.stringify(compactDockForSave(currentDock))); } catch (_) {}
      }
    }
  }

  function ensureDockDelegation(dockEl) {
    if (!dockEl || dockDelegationBound) return;
    dockDelegationBound = true;
    dockEl.addEventListener("click", (e) => {
      const item = e.target.closest(".dock-item");
      if (!item || !dockEl.contains(item)) return;
      if (!BasePreview.canLaunch()) return;
      const idx = Number(item.dataset.dockIdx);
      const app = currentDock && currentDock[idx];
      if (isFolderItem(app)) {
        openFolderModal(app, -1, idx);
        return;
      }
      if (global.AndroidBridge && global.AndroidBridge.launchApp) {
        global.AndroidBridge.launchApp(item.dataset.package || "", item.dataset.label || "");
      }
    });
  }

  function renderDock() {
    const dockEl = document.getElementById("dock");
    if (!dockEl) return;
    ensureDockDelegation(dockEl);

    const slots = normalizeDock(currentDock);
    currentDock = slots;
    dockEl.classList.add("visible");

    dockEl.innerHTML = slots.map((app, idx) => {
      if (!app || app.__empty) {
        return `<div class="dock-slot is-empty" data-dock-idx="${idx}" data-empty="1"></div>`;
      }
      const isFolder = isFolderItem(app);
      const thumbs = isFolder
        ? `<div class="folder-mini-grid">${(app.apps || []).slice(0, 4).map((sub) =>
            sub && sub.iconBase64
              ? `<img src="data:image/png;base64,${sub.iconBase64}" alt="${sub.label || ""}" />`
              : `<span>${(sub && (sub.icon || (sub.label || "?").charAt(0))) || ""}</span>`
          ).join("")}</div>`
        : "";
      return `
        <div class="dock-slot dock-item${isFolder ? " is-folder" : ""}"
             data-package="${app.packageName || ""}"
             data-folder-id="${app.id || ""}"
             data-label="${app.label || app.title || ""}"
             data-dock-idx="${idx}">
          <div class="dock-icon" style="background:${app.color || (isFolder ? "rgba(255,255,255,0.14)" : "var(--card)")}">
            ${isFolder
              ? thumbs
              : (app.iconBase64
                ? `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label || ""}" />`
                : (app.icon || (app.label || "?").charAt(0).toUpperCase()))}
          </div>
          <span class="dock-label">${app.label || app.title || ""}</span>
        </div>
      `;
    }).join("");
  }

  // ==================== МОДАЛКА ПАПКИ ====================
  function ensureFolderModal() {
    let modal = document.getElementById("launcherFolderModal");
    if (modal) return modal;

    modal = document.createElement("div");
    modal.id = "launcherFolderModal";
    modal.className = "folder-modal hidden";
    modal.innerHTML = `
      <div class="folder-backdrop"></div>
      <div class="folder-card">
        <input class="folder-title-input" type="text" maxlength="24" />
        <div class="folder-grid"></div>
        <button type="button" class="folder-add-btn">+ Добавить</button>
      </div>
    `;
    document.body.appendChild(modal);

    modal.querySelector(".folder-backdrop").addEventListener("click", closeFolderModal);
    modal.querySelector(".folder-title-input").addEventListener("change", (e) => {
      if (!openFolderCtx) return;
      const folder = getFolderByCtx(openFolderCtx);
      if (!folder) return;
      folder.title = e.target.value.trim() || folder.label || "Папка";
      folder.label = folder.title;
      persistState();
      mountController(false, true);
    });
    modal.querySelector(".folder-add-btn").addEventListener("click", openAppPickerForFolder);
    return modal;
  }

  function getFolderByCtx(ctx) {
    if (!ctx) return null;
    if (ctx.pageIdx === -1) {
      const item = currentDock && currentDock[ctx.slotIdx];
      return isFolderItem(item) ? item : null;
    }
    const page = currentPages[ctx.pageIdx];
    const item = page && page.apps && page.apps[ctx.slotIdx];
    return isFolderItem(item) ? item : null;
  }

  function collapseSingleAppFolder(pageIdx, slotIdx) {
    if (pageIdx === -1) {
      const folder = currentDock && currentDock[slotIdx];
      if (!isFolderItem(folder)) return;
      if (folder.apps.length <= 1) {
        currentDock[slotIdx] = folder.apps[0] || { __empty: true };
        closeFolderModal();
      }
      return;
    }
    const page = currentPages[pageIdx];
    const folder = page && page.apps && page.apps[slotIdx];
    if (!isFolderItem(folder)) return;
    if (folder.apps.length <= 1) {
      page.apps[slotIdx] = folder.apps[0] || { __empty: true };
      closeFolderModal();
    }
  }

  function openFolderModal(folder, pageIdx, slotIdx) {
    openFolderCtx = { pageIdx, slotIdx };
    const modal = ensureFolderModal();
    const titleInput = modal.querySelector(".folder-title-input");
    const grid = modal.querySelector(".folder-grid");
    titleInput.value = folder.title || folder.label || "Папка";

    grid.innerHTML = (folder.apps || []).map((app, i) => `
      <div class="folder-item" data-package="${app.packageName || ""}" data-label="${app.label || ""}" data-folder-app-idx="${i}">
        <div class="folder-icon" style="background:${app.color || "var(--card)"}">
          ${app.iconBase64
            ? `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label || ""}" />`
            : (app.icon || (app.label || "?").charAt(0).toUpperCase())}
        </div>
        <span>${app.label || ""}</span>
      </div>
    `).join("");

    grid.querySelectorAll(".folder-item").forEach((el) => {
      el.addEventListener("click", () => {
        if (!BasePreview.canLaunch()) return;
        if (global.AndroidBridge && global.AndroidBridge.launchApp) {
          global.AndroidBridge.launchApp(el.dataset.package || "", el.dataset.label || "");
        }
      });
    });

    modal.classList.remove("hidden", "closing");
    requestAnimationFrame(() => modal.classList.add("open"));
  }

  function closeFolderModal() {
    const modal = document.getElementById("launcherFolderModal");
    if (!modal) return;
    modal.classList.remove("open");
    modal.classList.add("closing");
    setTimeout(() => {
      modal.classList.remove("closing");
      modal.classList.add("hidden");
    }, 220);
    openFolderCtx = null;
  }

  function openAppPickerForFolder() {
    if (!openFolderCtx) return;
    const folder = getFolderByCtx(openFolderCtx);
    if (!folder) return;

    const candidates = [];
    const seen = new Set((folder.apps || []).map((a) => a.packageName));
    currentPages.forEach((p, pIdx) => {
      (p.apps || []).forEach((a, sIdx) => {
        if (!a || a.__empty || isFolderItem(a) || seen.has(a.packageName)) return;
        seen.add(a.packageName);
        candidates.push({ app: a, pIdx, sIdx });
      });
    });

    const old = document.getElementById("launcherFolderPicker");
    if (old) old.remove();

    const picker = document.createElement("div");
    picker.id = "launcherFolderPicker";
    picker.className = "folder-picker";
    picker.innerHTML = `
      <div class="folder-picker-card">
        <div class="folder-picker-head">
          <span>Добавить в папку</span>
          <button type="button" class="picker-close">✕</button>
        </div>
        <div class="folder-picker-list"></div>
      </div>
    `;
    const list = picker.querySelector(".folder-picker-list");
    if (!candidates.length) {
      list.innerHTML = `<div class="picker-row">Нет доступных приложений</div>`;
    } else {
      candidates.forEach(({ app, pIdx, sIdx }) => {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = "picker-row";
        btn.textContent = app.label || app.packageName || "Приложение";
        btn.onclick = () => {
          folder.apps = folder.apps || [];
          folder.apps.push(cloneAppItem(app));
          currentPages[pIdx].apps[sIdx] = { __empty: true };
          picker.remove();
          persistState();
          mountController(false, true);
          openFolderModal(folder, openFolderCtx.pageIdx, openFolderCtx.slotIdx);
        };
        list.appendChild(btn);
      });
    }
    picker.querySelector(".picker-close").onclick = () => picker.remove();
    picker.onclick = (e) => { if (e.target === picker) picker.remove(); };
    document.body.appendChild(picker);
  }

  // ==================== DND ====================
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

  function clearAllDropHighlights() {
    document.querySelectorAll(".dnd-drop-target, [data-drop-target], .drop-active").forEach((el) => {
      el.classList.remove("dnd-drop-target", "drop-active");
      el.removeAttribute("data-drop-target");
    });
    const vEl = document.getElementById("launcherVirtualSlot");
    if (vEl) vEl.classList.remove("visible");
  }

  function isInsideIconCore(x, y, rect) {
    const cx = rect.left + rect.width * 0.5;
    const cy = rect.top + rect.height * 0.45;
    const rx = rect.width * 0.34;
    const ry = rect.height * 0.34;
    return Math.abs(x - cx) <= rx && Math.abs(y - cy) <= ry;
  }

  function ensureBuiltInDnD() {
    if (dndBound || global.__launcherExternalDnD) return;
    dndBound = true;

    let timer = null;
    let sourceMeta = null;
    let sourceIsFolder = false;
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
      clearAllDropHighlights();
      dropTarget = null;
      virtualSlot = null;
    }

    function destroyGhost() {
      document.body.classList.remove("launcher-dnd-active");
      if (ghostEl) { ghostEl.remove(); ghostEl = null; }
      if (sourceMeta && sourceMeta.el) sourceMeta.el.classList.remove("dnd-source-dragging");
      clearTarget();
      sourceMeta = null;
      sourceIsFolder = false;
      folderCardRect = null;
    }

    function moveGhost(x, y) {
      if (!ghostEl) return;
      ghostEl.style.transform = `translate3d(${(x - 32).toFixed(1)}px, ${(y - 32).toFixed(1)}px, 0) scale(1.06)`;
    }

    function isSameSourceGridSlot(pageIdx, slotIdx) {
      return Boolean(
        sourceMeta &&
        sourceMeta.kind === "grid" &&
        sourceMeta.pageIdx === pageIdx &&
        sourceMeta.slotIdx === slotIdx
      );
    }

    function isSameSourceDockSlot(dockIdx) {
      return Boolean(
        sourceMeta &&
        sourceMeta.kind === "dock" &&
        sourceMeta.dockIdx === dockIdx
      );
    }

    function startDrag(x, y) {
      if (!sourceMeta || global.__launcherExternalDnD) return;
      active = true;
      state.dragging = true;
      state.active = true;
      state.isDragging = true;
      state.suppressClick = true;
      global.__launcherDragging = true;
      document.body.classList.add("launcher-dnd-active");
      if (currentController && typeof currentController.resetGesture === "function") {
        currentController.resetGesture();
      }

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

      // 1. Док (только один слот или сам док)
      const dockEl = document.getElementById("dock");
      if (dockEl) {
        const r = dockEl.getBoundingClientRect();
        if (x >= r.left - 8 && x <= r.right + 8 && y >= r.top - 8 && y <= r.bottom + 8) {
          const slots = Array.from(dockEl.querySelectorAll(".dock-slot"));
          const hit = slots.find((sl) => {
            const sr = sl.getBoundingClientRect();
            return x >= sr.left - 6 && x <= sr.right + 6 && y >= sr.top - 6 && y <= sr.bottom + 6;
          });
          if (hit) {
            const dockIdx = Number(hit.dataset.dockIdx);
            if (isSameSourceDockSlot(dockIdx)) return null;
            return hit;
          }
          return dockEl;
        }
      }

      // 2. Сетка активной страницы: строгий приоритет (папка/объединение ИЛИ виртуальный слот)
      const gridEl = findActiveGridEl();
      if (gridEl) {
        const gr = gridEl.getBoundingClientRect();
        if (x >= gr.left && x <= gr.right && y >= gr.top && y <= gr.bottom) {
          const col = Math.min(GRID_COLS - 1, Math.max(0, Math.floor(((x - gr.left) / gr.width) * GRID_COLS)));
          const row = Math.min(GRID_ROWS - 1, Math.max(0, Math.floor(((y - gr.top) / gr.height) * GRID_ROWS)));
          const slotIdx = row * GRID_COLS + col;
          const screen = gridEl.closest("[data-page-index]");
          const pageIdx = screen ? Number(screen.dataset.pageIndex) : (currentController ? Math.round(currentController.targetIndex) : 0);

          const cellW = gr.width / GRID_COLS;
          const cellH = gr.height / GRID_ROWS;
          const rect = {
            left: gr.left + col * cellW,
            top: gr.top + row * cellH,
            width: cellW,
            height: cellH
          };

          if (isSameSourceGridSlot(pageIdx, slotIdx)) {
            return null;
          }

          const existingEl = gridEl.querySelector(`[data-page="${pageIdx}"][data-slot="${slotIdx}"]`);
          const dstItem = currentPages[pageIdx]?.apps?.[slotIdx];
          const dstIsFolder = isFolderItem(dstItem);

          if (existingEl && existingEl.dataset.empty !== "1") {
            const iconEl = existingEl.querySelector("[class$='-app-icon']") || existingEl;
            const ir = iconEl.getBoundingClientRect();
            // Объединение в папку допустимо только если переносим НЕ папку и цель — не папка
            if (!sourceIsFolder && !dstIsFolder && isInsideIconCore(x, y, ir)) {
              return existingEl;
            }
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
      clearAllDropHighlights();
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
        currentDock = normalizeDock(currentDock);
        const app = currentDock[sourceMeta.dockIdx];
        if (!app || app.__empty) return null;
        const cloned = cloneAppItem(app);
        currentDock[sourceMeta.dockIdx] = { __empty: true };
        return cloned;
      }
      if (sourceMeta.kind === "folder") {
        const folder = sourceMeta.folderPageIdx === -1
          ? currentDock?.[sourceMeta.folderSlotIdx]
          : currentPages[sourceMeta.folderPageIdx]?.apps?.[sourceMeta.folderSlotIdx];
        if (!isFolderItem(folder) || !Array.isArray(folder.apps)) return null;
        const [app] = folder.apps.splice(sourceMeta.folderAppIdx, 1);
        if (!app) return null;
        const cloned = cloneAppItem(app);
        collapseSingleAppFolder(sourceMeta.folderPageIdx, sourceMeta.folderSlotIdx);
        return cloned;
      }
      const page = currentPages[sourceMeta.pageIdx];
      const app = page && page.apps && page.apps[sourceMeta.slotIdx];
      if (!app || app.__empty) return null;
      const cloned = cloneAppItem(app);
      page.apps[sourceMeta.slotIdx] = { __empty: true };
      return cloned;
    }

    function restoreSourceApp(srcApp) {
      if (!sourceMeta || !srcApp || srcApp.__empty) return;
      if (sourceMeta.kind === "dock") {
        currentDock[sourceMeta.dockIdx] = cloneAppItem(srcApp);
        return;
      }
      if (sourceMeta.kind === "folder") {
        const folder = sourceMeta.folderPageIdx === -1
          ? currentDock?.[sourceMeta.folderSlotIdx]
          : currentPages[sourceMeta.folderPageIdx]?.apps?.[sourceMeta.folderSlotIdx];
        if (isFolderItem(folder)) {
          folder.apps = folder.apps || [];
          const insertIdx = Math.min(Math.max(0, sourceMeta.folderAppIdx || 0), folder.apps.length);
          folder.apps.splice(insertIdx, 0, cloneAppItem(srcApp));
          return;
        }
      }
      if (sourceMeta.kind === "grid" && currentPages[sourceMeta.pageIdx]) {
        currentPages[sourceMeta.pageIdx].apps[sourceMeta.slotIdx] = cloneAppItem(srcApp);
      }
    }

    function commitDrop(target) {
      if (!sourceMeta) return;
      const pages = normalizePages(currentPages);
      currentPages = pages;
      currentDock = normalizeDock(currentDock);

      const srcApp = extractSourceApp();
      if (!srcApp) return;

      const finish = () => {
        renderDock();
        persistState();
        mountController(false, true);
      };

      if (!target) {
        if (sourceMeta.kind === "folder") {
          const slot = findFirstEmptySlot(pages, currentController ? Math.round(currentController.targetIndex) : 0);
          pages[slot.pageIdx].apps[slot.slotIdx] = cloneAppItem(srcApp);
          finish();
        } else {
          restoreSourceApp(srcApp);
          finish();
        }
        return;
      }

      if (target.__virtual) {
        const { pageIdx, slotIdx } = target;
        if (!pages[pageIdx]) pages[pageIdx] = { apps: Array.from({ length: GRID_SIZE }, () => ({ __empty: true })) };
        const existing = pages[pageIdx].apps[slotIdx];
        if (existing && !existing.__empty) {
          // Обмен местами (в т.ч. для папок — без вложенности)
          const existingClone = cloneAppItem(existing);
          pages[pageIdx].apps[slotIdx] = cloneAppItem(srcApp);
          if (sourceMeta.kind === "grid" && pages[sourceMeta.pageIdx]) {
            pages[sourceMeta.pageIdx].apps[sourceMeta.slotIdx] = existingClone;
          } else if (sourceMeta.kind === "dock") {
            currentDock[sourceMeta.dockIdx] = existingClone;
          } else {
            const free = findFirstEmptySlot(pages, pageIdx);
            pages[free.pageIdx].apps[free.slotIdx] = existingClone;
          }
        } else {
          pages[pageIdx].apps[slotIdx] = cloneAppItem(srcApp);
        }
        finish();
        return;
      }

      const isDockTarget = target.id === "dock" || target.classList.contains("dock-slot") || target.classList.contains("dock-item");
      const dstPageIdx = Number(target.dataset.page);
      const dstSlotIdx = Number(target.dataset.slot);
      const dstIsEmpty = target.dataset.empty === "1";

      if (isDockTarget) {
        const rawDockIdx = Number(target.dataset.dockIdx);
        const insertAt = isNaN(rawDockIdx)
          ? currentDock.findIndex((a) => !a || a.__empty)
          : Math.max(0, Math.min(DOCK_SIZE - 1, rawDockIdx));
        const targetIdx = insertAt === -1 ? DOCK_SIZE - 1 : insertAt;

        const existingIdx = srcApp.packageName
          ? currentDock.findIndex((a) => a && !a.__empty && !isFolderItem(a) && a.packageName === srcApp.packageName)
          : -1;
        const prevAtTarget = currentDock[targetIdx];
        if (existingIdx !== -1 && existingIdx !== targetIdx) {
          currentDock[existingIdx] = { __empty: true };
        }

        currentDock[targetIdx] = cloneAppItem(srcApp);

        if (prevAtTarget && !prevAtTarget.__empty && existingIdx !== targetIdx) {
          if (sourceMeta.kind === "grid" && pages[sourceMeta.pageIdx]) {
            pages[sourceMeta.pageIdx].apps[sourceMeta.slotIdx] = cloneAppItem(prevAtTarget);
          } else if (sourceMeta.kind === "dock" && currentDock[sourceMeta.dockIdx]?.__empty) {
            currentDock[sourceMeta.dockIdx] = cloneAppItem(prevAtTarget);
          } else {
            const free = findFirstEmptySlot(pages, currentController ? Math.round(currentController.targetIndex) : 0);
            pages[free.pageIdx].apps[free.slotIdx] = cloneAppItem(prevAtTarget);
          }
        }
        finish();
        return;
      }

      if (isNaN(dstPageIdx) || isNaN(dstSlotIdx) || !pages[dstPageIdx]) {
        restoreSourceApp(srcApp);
        finish();
        return;
      }
      if (isSameSourceGridSlot(dstPageIdx, dstSlotIdx)) {
        restoreSourceApp(srcApp);
        finish();
        return;
      }

      const dstApp = pages[dstPageIdx].apps[dstSlotIdx];

      if (!dstApp || dstApp.__empty || dstIsEmpty) {
        pages[dstPageIdx].apps[dstSlotIdx] = cloneAppItem(srcApp);
        finish();
        return;
      }

      const dstClone = cloneAppItem(dstApp);

      // Если переносим папку — никогда не вкладываем в другую папку, меняем местами
      if (isFolderItem(srcApp)) {
        pages[dstPageIdx].apps[dstSlotIdx] = cloneAppItem(srcApp);
        if (sourceMeta.kind === "grid" && pages[sourceMeta.pageIdx]) {
          pages[sourceMeta.pageIdx].apps[sourceMeta.slotIdx] = dstClone;
        } else if (sourceMeta.kind === "dock") {
          currentDock[sourceMeta.dockIdx] = dstClone;
        } else {
          const free = findFirstEmptySlot(pages, dstPageIdx);
          pages[free.pageIdx].apps[free.slotIdx] = dstClone;
        }
        finish();
        return;
      }

      // Если цель — папка, добавляем приложение внутрь
      if (isFolderItem(dstClone)) {
        dstClone.apps = dstClone.apps || [];
        if (!dstClone.apps.some((a) => a.packageName === srcApp.packageName)) {
          dstClone.apps.push(cloneAppItem(srcApp));
        }
        pages[dstPageIdx].apps[dstSlotIdx] = dstClone;
        finish();
        return;
      }

      // Два обычных приложения -> создаём папку
      const title = `Папка ${folderCounter++}`;
      pages[dstPageIdx].apps[dstSlotIdx] = {
        type: "folder",
        id: "folder_" + (folderCounter - 1),
        title,
        label: title,
        apps: [dstClone, cloneAppItem(srcApp)]
      };
      finish();
    }

    function onDown(e) {
      if (global.__launcherExternalDnD) return;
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

      sourceIsFolder = false;

      if (folderItem && openFolderCtx) {
        sourceMeta = {
          kind: "folder",
          folderPageIdx: openFolderCtx.pageIdx,
          folderSlotIdx: openFolderCtx.slotIdx,
          folderAppIdx: Number(folderItem.dataset.folderAppIdx),
          el: folderItem
        };
      } else if (dockItem) {
        const dockIdx = Number(dockItem.dataset.dockIdx);
        sourceIsFolder = isFolderItem(currentDock?.[dockIdx]);
        sourceMeta = {
          kind: "dock",
          dockIdx,
          el: dockItem
        };
      } else {
        const pageIdx = Number(target.dataset.page);
        const slotIdx = Number(target.dataset.slot);
        sourceIsFolder = isFolderItem(currentPages?.[pageIdx]?.apps?.[slotIdx]);
        sourceMeta = {
          kind: "grid",
          pageIdx,
          slotIdx,
          el: target
        };
      }

      clearTimer();
      timer = setTimeout(() => startDrag(startX, startY), 380);
    }

    function onMove(e) {
      if (global.__launcherExternalDnD) return;
      const pt = e.touches ? e.touches[0] : e;
      lastX = pt.clientX;
      lastY = pt.clientY;

      if (!active) {
        if (timer && Math.hypot(pt.clientX - startX, pt.clientY - startY) > 12) {
          clearTimer();
        }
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
          closeFolderModal();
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
          clearAllDropHighlights();
          dropTarget.classList.add("dnd-drop-target");
        }
      } else if (nextTarget && nextTarget.__virtual) {
        showVirtualSlotHighlight(nextTarget.rect);
      }
    }

    function onUp(e) {
      clearTimer();
      if (!active) {
        sourceMeta = null;
        sourceIsFolder = false;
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

  function mountController(forceRecreate = false, keepIndex = true) {
    const viewport = document.getElementById("viewport");
    if (!viewport) return;
    const pageDots = document.getElementById("pageDots");
    const nextType = resolveAnimationType(currentTheme);
    const prevIndex = currentController ? Math.round(currentController.targetIndex) : 0;

    if (!currentController || forceRecreate || nextType !== currentType) {
      if (currentController && typeof currentController.stop === "function") {
        currentController.stop();
      }
      currentType = nextType;
      currentController = createAnimationController(nextType, {
        viewport,
        pageDots,
        pages: currentPages,
        theme: currentTheme || {},
        onLaunchApp: (app) => {
          if (global.AndroidBridge && global.AndroidBridge.launchApp) {
            global.AndroidBridge.launchApp(app.packageName || "", app.label || "");
          }
        },
        onOpenFolder: (folder, pageIdx, slotIdx) => {
          openFolderModal(folder, pageIdx, slotIdx);
        }
      });
      global.__launcherController = currentController;
      currentController.start(keepIndex ? prevIndex : 0);
    } else {
      currentController.theme = currentTheme || {};
      currentController.setPages(currentPages, keepIndex);
    }
    renderDock();
    ensureBuiltInDnD();
  }

  function tryHydrateFromBridge() {
    const bridge = global.AndroidBridge;
    if (!bridge) return;

    try {
      if (typeof bridge.getAppliedTheme === "function") {
        const rawTheme = bridge.getAppliedTheme();
        if (rawTheme) {
          const parsedTheme = typeof rawTheme === "string" ? JSON.parse(rawTheme) : rawTheme;
          if (parsedTheme && typeof parsedTheme === "object") currentTheme = parsedTheme;
        }
      }
    } catch (_) {}

    try {
      if (typeof bridge.getDockApps === "function") {
        const rawDock = bridge.getDockApps();
        if (rawDock) {
          const parsedDock = typeof rawDock === "string" ? JSON.parse(rawDock) : rawDock;
          if (Array.isArray(parsedDock)) currentDock = normalizeDock(parsedDock);
        }
      }
    } catch (_) {}
  }

  global.DEFAULT_PAGES = DEFAULT_PAGES;
  global.createAnimationController = createAnimationController;
  global.LauncherAPI = Object.assign({}, global.LauncherAPI, {
    setTheme(theme) {
      currentTheme = theme || {};
      mountController(true, true);
    },
    setPages(pages) {
      if (Array.isArray(pages)) {
        currentPages = normalizePages(pages);
        mountController(false, true);
        if (pages.length) removeStaticBootLoader();
      }
    },
    setDock(dock, resetDock = false) {
      currentDock = normalizeDock(dock);
      if (resetDock) dockDelegationBound = false;
      renderDock();
      if (compactDockForSave(currentDock).length) removeStaticBootLoader();
    }
  });

  const bootInit = () => {
    tryHydrateFromBridge();
    mountController(true, false);
    ensureBuiltInDnD();
    if (compactDockForSave(currentDock).length) removeStaticBootLoader();
  };

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", bootInit, { once: true });
  } else {
    bootInit();
  }
})(window);
