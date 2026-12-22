(function (global) {
  "use strict";

  if (global.__launcherAnimationsLoaded) return;
  global.__launcherAnimationsLoaded = true;

  const DEFAULT_PAGES = [];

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
        gap: 14px;
        z-index: 40;
        pointer-events: none;
        color: var(--text, #f9fafb);
        font-size: 14px;
        letter-spacing: 0.02em;
        opacity: 1;
        transition: opacity 0.2s ease;
      }
      .launcher-loader.is-hidden {
        opacity: 0;
      }
      .launcher-loader-spinner {
        width: 34px;
        height: 34px;
        border-radius: 50%;
        border: 3px solid rgba(255, 255, 255, 0.18);
        border-top-color: var(--accent, #38bdf8);
        animation: launcherSpin 0.8s linear infinite;
      }
      @keyframes launcherSpin {
        to { transform: rotate(360deg); }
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
    setTimeout(() => loader.remove(), 220);
  }

  function removeStaticBootLoader() {
    const boot = document.getElementById("bootLoader");
    if (!boot) return;
    boot.classList.add("is-hidden");
    setTimeout(() => boot.remove(), 220);
  }

  function isDnDActive() {
    const dnd = global.__launcherDnD;
    return Boolean(
      global.__launcherDragging ||
      (dnd && (dnd.dragging || dnd.active || dnd.isDragging))
    );
  }

  function emitRendered(detail) {
    try {
      document.dispatchEvent(new CustomEvent("launcher:rendered", { detail }));
    } catch (_) {}
    if (typeof global.__launcherOnRendered === "function") {
      try {
        global.__launcherOnRendered(detail);
      } catch (_) {}
    }
  }

  // ==================== БАЗОВЫЙ КЛАСС ====================
  class BasePreview {
    constructor({ viewport, pageDots, pages, onLaunchApp }) {
      this.viewport = viewport;
      this.pageDots = pageDots;
      this.pages = Array.isArray(pages) ? pages : [];
      this.onLaunchApp = typeof onLaunchApp === "function" ? onLaunchApp : null;

      this.progress = 0;
      this.targetIndex = 0;
      this.isDragging = false;
      this.startX = 0;
      this.startY = 0;
      this.swipeLocked = false;
      this.startProgress = 0;
      this.lastX = 0;
      this.lastTime = 0;
      this.velocityX = 0;

      this.running = false;
      this._rafId = null;
      this._bound = {};
      this.sensitivity = 1.6;

      this.bindEvents();
    }

    static clamp(v, min, max) {
      return Math.max(min, Math.min(max, v));
    }

    static canLaunch() {
      const dnd = global.__launcherDnD;
      return !isDnDActive() && !(dnd && dnd.suppressClick);
    }

    renderIcon(app) {
      if (!app || app.__empty) return "";
      if (app.iconBase64) {
        return `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label || ""}" />`;
      }
      if (app.icon) return app.icon;
      return (app.label || "?").charAt(0).toUpperCase();
    }

    renderAppItem(prefix, app) {
      if (!app || app.__empty) {
        return `<div class="${prefix}-app-item is-empty" data-empty="1"></div>`;
      }
      return `
        <div class="${prefix}-app-item" data-package="${app.packageName || ""}" data-label="${app.label || ""}">
          <div class="${prefix}-app-icon" style="background:${app.color || "var(--card)"}">
            ${this.renderIcon(app)}
          </div>
          <span class="${prefix}-app-name">${app.label || ""}</span>
        </div>
      `;
    }

    setPages(pages, keepIndex = true) {
      this.pages = Array.isArray(pages) ? pages : [];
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
          if (Math.hypot(dx, dy) < 10) return;
          if (Math.abs(dx) > Math.abs(dy) * 1.25) {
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
      this.viewport.innerHTML = "";
      if (this.pageDots) this.pageDots.innerHTML = "";
      this.faces = [];
      this.dots = [];

      this.viewport.style.background =
        (this.theme && this.theme.previewGradient) || "var(--bg, #090b10)";

      if (!this.pages.length) {
        showLoader(this.viewport, "Загрузка приложений…");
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
      this.viewport.appendChild(this.prism);

      this.pages.forEach((page, idx) => {
        const face = document.createElement("section");
        face.className = "fs-screen-face";
        const appsHtml = (page.apps || []).map((app) => this.renderAppItem("fs", app)).join("");
        face.innerHTML = `<div class="fs-app-grid">${appsHtml}</div><div class="fs-shade-overlay"></div>`;
        const gridEl = face.querySelector(".fs-app-grid");
        if (gridEl) gridEl.style.transition = "opacity 0.25s ease";

        this.prism.appendChild(face);
        this.faces.push({ el: face, shade: face.querySelector(".fs-shade-overlay"), grid: gridEl });

        if (this.onLaunchApp) {
          face.querySelectorAll(".fs-app-item:not(.is-empty)").forEach((item) => {
            item.addEventListener("click", () => {
              if (!BasePreview.canLaunch()) return;
              if (Math.abs(idx - this.progress) > 0.5) return;
              this.onLaunchApp({ packageName: item.dataset.package, label: item.dataset.label });
            });
          });
        }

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

      this.prism.style.transform = `translateZ(${-radius}px) rotateY(${angle}deg)`;

      this.faces.forEach((f, idx) => {
        f.el.style.transform = `rotateY(${idx * 90}deg) translateZ(${radius}px)`;
        const diff = this.progress - idx;
        const isActive = Math.abs(diff) < 0.5;
        const darkness = BasePreview.clamp((Math.abs(diff) * 90) / 90, 0, 1) * 0.55;
        f.shade.style.background = `rgba(0,0,0,${darkness.toFixed(3)})`;
        f.el.style.pointerEvents = isActive ? "auto" : "none";

        if (f.grid) {
          f.grid.style.transform = `translate3d(${(-diff * 22).toFixed(1)}px,0,0)`;
          f.grid.style.opacity = isActive ? "1" : "0.25";
        }
      });

      if (this.parallaxArt) {
        const vw = this.viewport.clientWidth || 360;
        const maxShift = Math.max(this.parallaxArt.offsetWidth - vw, 0);
        const norm = this.pages.length > 1 ? this.progress / (this.pages.length - 1) : 0;
        this.parallaxArt.style.transform = `translate3d(${(-norm * maxShift).toFixed(1)}px,0,0)`;
      }

      const active = BasePreview.clamp(Math.round(this.progress), 0, this.pages.length - 1);
      this.dots.forEach((d, i) => d.classList.toggle("active", i === active));
    }
  }

  // ==================== 2–8. ЭКРАННЫЕ СЕТКИ ====================
  class ScreenTrackPreview extends BasePreview {
    constructor(opts, cfg) {
      super(opts);
      this.theme = opts.theme || {};
      this.cfg = cfg;
      this.sensitivity = cfg.sensitivity || 1.5;
      this.screens = [];
      this.dots = [];
    }

    render() {
      this.viewport.innerHTML = "";
      if (this.pageDots) this.pageDots.innerHTML = "";
      this.screens = [];
      this.dots = [];

      this.viewport.style.background =
        (this.theme && this.theme.previewGradient) || this.cfg.defaultBg;

      if (!this.pages.length) {
        showLoader(this.viewport, "Загрузка приложений…");
        emitRendered({ type: this.cfg.prefix, pagesCount: 0 });
        return;
      }

      const track = document.createElement("div");
      track.className = `${this.cfg.prefix}-track`;

      this.pages.forEach((page, idx) => {
        const screen = document.createElement("section");
        screen.className = `${this.cfg.prefix}-screen`;
        const appsHtml = (page.apps || []).map((app) => this.renderAppItem(this.cfg.prefix, app)).join("");
        screen.innerHTML = `<div class="${this.cfg.prefix}-grid">${appsHtml}</div>`;
        track.appendChild(screen);
        this.screens.push(screen);

        if (this.onLaunchApp) {
          screen.querySelectorAll(`.${this.cfg.prefix}-app-item:not(.is-empty)`).forEach((item) => {
            item.addEventListener("click", () => {
              if (!BasePreview.canLaunch()) return;
              if (Math.abs(idx - this.progress) > 0.5) return;
              this.onLaunchApp({ packageName: item.dataset.package, label: item.dataset.label });
            });
          });
        }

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
      emitRendered({ type: this.cfg.prefix, pagesCount: this.pages.length });
    }

    layout() {
      if (!this.screens.length || !this.pages.length) return;
      const base = this.progress;
      this.screens.forEach((scr, idx) => {
        const offset = idx - base;
        const abs = Math.abs(offset);
        const isActive = abs < 0.5;
        scr.style.transform = this.cfg.transform(offset, abs, this.viewport);
        scr.style.opacity = String(this.cfg.opacity(offset, abs, isActive));
        scr.style.zIndex = String(20 - Math.round(abs * 10));
        scr.style.pointerEvents = isActive ? "auto" : "none";
        if (this.cfg.origin) scr.style.transformOrigin = this.cfg.origin(offset);

        const blurVal = this.cfg.blur ? this.cfg.blur(offset, abs, isActive) : 0;
        scr.style.filter = blurVal > 0.5 ? `blur(${blurVal.toFixed(1)}px)` : "none";

        scr.style.transition = this.isDragging
          ? "none"
          : "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease, filter 0.45s ease";

        const grid = scr.querySelector(`.${this.cfg.prefix}-grid`);
        if (grid) {
          grid.style.opacity = isActive ? "1" : "0.35";
          grid.style.transition = "opacity 0.3s ease";
        }
      });
      const active = BasePreview.clamp(Math.round(base), 0, this.pages.length - 1);
      this.dots.forEach((d, i) => d.classList.toggle("active", i === active));
    }
  }

  const PRESETS = {
    depth: {
      prefix: "depth",
      sensitivity: 1.4,
      defaultBg: "linear-gradient(135deg,#0a0e1a,#0f1f3a)",
      transform: (offset) => {
        const z = offset > 0 ? -Math.min(offset, 2) * 500 : Math.min(-offset, 2) * 200;
        const y = offset < 0 ? Math.min(-offset, 2) * 120 : 0;
        const scale = offset > 0 ? 1 - Math.min(offset, 2) * 0.12 : 1 + Math.min(-offset, 2) * 0.15;
        return `translate3d(0,${y.toFixed(1)}px,${z.toFixed(1)}px) scale(${scale})`;
      },
      opacity: (offset, abs, isActive) => (isActive ? 1 : offset > 0 ? 0.35 : Math.max(0, 1 + offset * 1.5)),
      blur: (offset, abs, isActive) => (isActive ? 0 : offset > 0 ? Math.min(14, offset * 14) : Math.min(-offset, 2) * 8)
    },
    platforms: {
      prefix: "platforms",
      sensitivity: 1.5,
      defaultBg: "linear-gradient(135deg,#1a0f0a,#3d1a0a)",
      transform: (offset) => {
        const gone = Math.max(-offset, 0);
        return `translate3d(0,${(Math.max(offset, 0) * -140 + gone * 260).toFixed(1)}px,${(Math.max(offset, 0) * -260 + gone * 200).toFixed(1)}px)`;
      },
      opacity: (offset, abs, isActive) => (isActive ? 1 : Math.max(0, 0.55 - abs * 0.15)),
      blur: (offset, abs, isActive) => (isActive ? 0 : Math.min(6, abs * 2.5))
    },
    stack: {
      prefix: "stack",
      sensitivity: 1.6,
      defaultBg: "linear-gradient(135deg,#021a0f,#052e16)",
      transform: (offset) => {
        const gone = Math.max(-offset, 0);
        return `translate3d(${(Math.max(offset, 0) * 10 - gone * 360).toFixed(1)}px,${(Math.max(offset, 0) * 28 + gone * 100).toFixed(1)}px,${(-Math.max(offset, 0) * 140).toFixed(1)}px) rotateZ(${(-Math.max(offset, 0) * 1.5 - gone * 20).toFixed(1)}deg)`;
      },
      opacity: (offset, abs, isActive) => (offset < 0 ? Math.max(0, 1 + offset * 1.6) : isActive ? 1 : Math.max(0.25, 0.7 - abs * 0.15)),
      blur: (offset, abs, isActive) => (isActive ? 0 : Math.min(6, abs * 2.5))
    },
    arc: {
      prefix: "arc",
      sensitivity: 1.5,
      defaultBg: "linear-gradient(135deg,#0f0520,#2e1065)",
      transform: (offset, abs, vp) => {
        const radius = Math.min(vp.clientWidth || 360, vp.clientHeight || 640) * 0.6;
        const angle = (Math.max(-80, Math.min(80, offset * 35)) * Math.PI) / 180;
        return `translate3d(${(Math.sin(angle) * radius).toFixed(1)}px,${((1 - Math.cos(angle)) * radius).toFixed(1)}px,${(-abs * 260).toFixed(1)}px)`;
      },
      opacity: (offset, abs, isActive) => (isActive ? 1 : Math.max(0, 0.55 - abs * 0.2))
    },
    flip: {
      prefix: "flip",
      sensitivity: 1.5,
      defaultBg: "linear-gradient(135deg,#001428,#00305a)",
      origin: (offset) => (offset > 0 ? "50% 0%" : "50% 100%"),
      transform: (offset, abs) => `translate3d(0,0,${(-abs * 300).toFixed(1)}px) rotateX(${(offset * 90).toFixed(1)}deg)`,
      opacity: (offset, abs, isActive) => (isActive ? 1 : Math.max(0, 0.6 - abs * 0.3))
    },
    zoom: {
      prefix: "zoom",
      sensitivity: 1.5,
      defaultBg: "linear-gradient(135deg,#1a0208,#4a0415)",
      transform: (offset) => {
        const scale = offset > 0 ? Math.max(0.55, 1 - offset * 0.35) : 1 + Math.min(-offset, 2) * 0.4;
        return `translate3d(0,0,${(-offset * 400).toFixed(1)}px) scale(${scale})`;
      },
      opacity: (offset, abs, isActive) => (isActive ? 1 : Math.max(0, 0.6 - abs * 0.3))
    },
    fan: {
      prefix: "fan",
      sensitivity: 1.5,
      defaultBg: "linear-gradient(135deg,#1a0f00,#422006)",
      origin: () => "50% 100%",
      transform: (offset, abs) =>
        `translate3d(${(offset * 55).toFixed(1)}px,${(-abs * 14).toFixed(1)}px,0) rotateZ(${(offset * 5).toFixed(1)}deg) scale(${1 - Math.min(abs, 2) * 0.14})`,
      opacity: (offset, abs, isActive) => (isActive ? 1 : Math.max(0, 0.65 - abs * 0.22))
    }
  };

  function createAnimationController(type, opts) {
    if (!type || type === "cube") return new CubePreview(opts);
    const preset = PRESETS[type];
    if (!preset) return new CubePreview(opts);
    return new ScreenTrackPreview(opts, preset);
  }

  let currentTheme = null;
  let currentType = "cube";
  let currentPages = DEFAULT_PAGES;
  let currentDock = [];
  let currentController = null;
  let dockDelegationBound = false;

  function ensureDockDelegation(dockEl) {
    if (!dockEl || dockDelegationBound) return;
    dockDelegationBound = true;
    dockEl.addEventListener("click", (e) => {
      const item = e.target.closest(".dock-item");
      if (!item || !dockEl.contains(item)) return;
      if (!BasePreview.canLaunch()) return;
      if (global.AndroidBridge && global.AndroidBridge.launchApp) {
        global.AndroidBridge.launchApp(item.dataset.package || "", item.dataset.label || "");
      }
    });
  }

  function renderDock() {
    const dockEl = document.getElementById("dock");
    if (!dockEl) return;
    ensureDockDelegation(dockEl);

    const items = Array.isArray(currentDock) ? currentDock.slice(0, 4) : [];
    dockEl.classList.toggle("visible", items.length > 0);
    if (!items.length) {
      dockEl.innerHTML = "";
      return;
    }

    dockEl.innerHTML = items.map((app) => `
      <div class="dock-item" data-package="${app.packageName || ""}" data-label="${app.label || ""}">
        <div class="dock-icon" style="background:${app.color || "var(--card)"}">
          ${app.iconBase64
            ? `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label || ""}" />`
            : (app.icon || (app.label || "?").charAt(0).toUpperCase())}
        </div>
        <span class="dock-label">${app.label || ""}</span>
      </div>
    `).join("");
  }

  function mountController(forceRecreate = false, keepIndex = true) {
    const viewport = document.getElementById("viewport");
    if (!viewport) return;
    const pageDots = document.getElementById("pageDots");
    const nextType = (currentTheme && (currentTheme.animation || currentTheme.id)) || "cube";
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
        }
      });
      global.__launcherController = currentController;
      currentController.start(keepIndex ? prevIndex : 0);
    } else {
      currentController.theme = currentTheme || {};
      currentController.setPages(currentPages, keepIndex);
    }
    renderDock();
  }

  function tryHydrateFromBridge() {
    const bridge = global.AndroidBridge;
    if (!bridge) return;

    try {
      if (typeof bridge.getAppliedTheme === "function") {
        const rawTheme = bridge.getAppliedTheme();
        if (rawTheme) {
          const parsedTheme = typeof rawTheme === "string" ? JSON.parse(rawTheme) : rawTheme;
          if (parsedTheme && typeof parsedTheme === "object") {
            currentTheme = parsedTheme;
          }
        }
      }
    } catch (_) {}

    try {
      if (typeof bridge.getDockApps === "function") {
        const rawDock = bridge.getDockApps();
        if (rawDock) {
          const parsedDock = typeof rawDock === "string" ? JSON.parse(rawDock) : rawDock;
          if (Array.isArray(parsedDock)) {
            currentDock = parsedDock;
          }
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
        currentPages = pages;
        mountController(false, true);
        if (pages.length) removeStaticBootLoader();
      }
    },
    setDock(dock, resetDock = false) {
      currentDock = Array.isArray(dock) ? dock : [];
      if (resetDock) {
        dockDelegationBound = false;
      }
      renderDock();
      if (currentDock.length) removeStaticBootLoader();
    }
  });

  const bootInit = () => {
    tryHydrateFromBridge();
    mountController(true, false);
    if (currentDock.length) {
      removeStaticBootLoader();
    }
  };

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", bootInit, { once: true });
  } else {
    bootInit();
  }
})(window);
