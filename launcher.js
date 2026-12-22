(function (global) {
  "use strict";

  if (global.__launcherAnimationsLoaded) return;
  global.__launcherAnimationsLoaded = true;

  const DEFAULT_PAGES = [];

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
      .launcher-loader.is-hidden {
        opacity: 0;
      }
      .launcher-loader-spinner {
        width: 32px;
        height: 32px;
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
      this.viewport.appendChild(this.prism);

      this.pages.forEach((page, idx) => {
        const face = document.createElement("section");
        face.className = "fs-screen-face";

        const appsHtml = (page.apps || []).map((app) => this.renderAppItem("fs", app)).join("");
        face.innerHTML = `
          <div class="fs-app-grid">${appsHtml}</div>
          <div class="fs-shade-overlay"></div>
        `;

        const gridEl = face.querySelector(".fs-app-grid");
        if (gridEl) gridEl.style.transition = "opacity 0.25s ease";

        this.prism.appendChild(face);
        this.faces.push({
          el: face,
          shade: face.querySelector(".fs-shade-overlay"),
          grid: gridEl
        });

        if (this.onLaunchApp) {
          face.querySelectorAll(".fs-app-item:not(.is-empty)").forEach((item) => {
            item.addEventListener("click", () => {
              if (!BasePreview.canLaunch()) return;
              if (Math.abs(idx - this.progress) > 0.5) return;
              this.onLaunchApp({
                packageName: item.dataset.package,
                label: item.dataset.label
              });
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
        const diffDeg = Math.abs(diff) * 90;
        const darkness = BasePreview.clamp(diffDeg / 90, 0, 1) * 0.55;
        f.shade.style.background = `rgba(0,0,0,${darkness.toFixed(3)})`;
        f.el.style.pointerEvents = isActive ? "auto" : "none";

        if (f.grid) {
          const shift = -diff * 22;
          f.grid.style.transform = `translate3d(${shift.toFixed(1)}px,0,0)`;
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
          const appsHtml = (page.apps || []).map((app) => this.renderAppItem(prefix, app)).join("");
          screen.innerHTML = `<div class="${prefix}-grid">${appsHtml}</div>`;
          track.appendChild(screen);
          this.screens.push(screen);

          if (this.onLaunchApp) {
            screen.querySelectorAll(`.${prefix}-app-item:not(.is-empty)`).forEach((item) => {
              item.addEventListener("click", () => {
                if (!BasePreview.canLaunch()) return;
                if (Math.abs(idx - this.progress) > 0.5) return;
                this.onLaunchApp({
                  packageName: item.dataset.package,
                  label: item.dataset.label
                });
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
      const isActive = abs < 0.5;
      let z = 0, y = 0, scale = 1, opacity = 1, blur = 0;
      if (offset > 0) {
        z = -Math.min(offset, 2) * 500;
        scale = 1 - Math.min(offset, 2) * 0.12;
        opacity = Math.max(0, 0.35 - (offset - 1) * 0.1);
        blur = Math.min(14, offset * 14);
      } else if (offset < 0) {
        const gone = Math.min(-offset, 2);
        z = gone * 200;
        y = gone * 120;
        scale = 1 + gone * 0.15;
        opacity = Math.max(0, 1 - gone * 1.5);
        blur = gone * 8;
      }
      scr.style.transform = `translate3d(0, ${y.toFixed(1)}px, ${z.toFixed(1)}px) scale(${scale})`;
      scr.style.opacity = opacity.toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.filter = blur > 0.5 ? `blur(${blur.toFixed(1)}px)` : "none";
      scr.style.transition = this.isDragging ? "none" : "transform 0.65s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.5s ease, filter 0.55s ease";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) { grid.style.opacity = isActive ? "1" : "0.5"; grid.style.transition = "opacity 0.3s ease"; }
    });
  });

  const PlatformsPreview = makeScreenClass("platforms", 1.5, "linear-gradient(135deg,#1a0f0a,#3d1a0a)", function (prefix) {
    const base = this.progress;
    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const isActive = abs < 0.5;
      const depthY = offset > 0 ? -offset * 140 : 0;
      const depthZ = offset > 0 ? -offset * 260 : 0;
      const scale = isActive ? 1 : Math.max(0.7, 1 - abs * 0.12);
      const opacity = isActive ? 1 : Math.max(0, 0.55 - abs * 0.15);
      const blur = isActive ? 0 : Math.min(6, abs * 2);
      const gone = Math.max(-offset, 0);
      scr.style.transform = `translate3d(0, ${(depthY + gone * 260).toFixed(1)}px, ${(depthZ + gone * 200).toFixed(1)}px) scale(${scale})`;
      scr.style.opacity = (offset < 0 ? Math.max(gone > 0.6 ? 0 : 1 - gone * 1.6, 0) : opacity).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.filter = blur > 0 ? `blur(${blur.toFixed(1)}px)` : "none";
      scr.style.transition = this.isDragging ? "none" : "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease, filter 0.45s ease";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) { grid.style.opacity = isActive ? "1" : "0.35"; grid.style.transition = "opacity 0.3s ease"; }
    });
  });

  const StackPreview = makeScreenClass("stack", 1.6, "linear-gradient(135deg,#021a0f,#052e16)", function (prefix) {
    const base = this.progress;
    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const isActive = abs < 0.5;
      const z = -Math.max(offset, 0) * 140;
      const y = Math.max(offset, 0) * 28;
      const x = Math.max(offset, 0) * 10;
      const scale = 1 - Math.max(offset, 0) * 0.08;
      const rotateZ = -Math.max(offset, 0) * 1.5;
      const gone = Math.max(-offset, 0);
      scr.style.transform = `translate3d(${(x - gone * 360).toFixed(1)}px, ${(y + gone * 100).toFixed(1)}px, ${z.toFixed(1)}px) rotateZ(${(rotateZ - gone * 20).toFixed(1)}deg) scale(${scale})`;
      scr.style.opacity = (offset < 0 ? Math.max(gone > 0.6 ? 0 : 1 - gone * 1.6, 0) : 1).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(offset * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      const blur = isActive ? 0 : Math.min(12, abs * 4);
      scr.style.filter = blur > 0 ? `blur(${blur.toFixed(1)}px)` : "none";
      scr.style.transition = this.isDragging ? "none" : "transform 0.55s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease, filter 0.45s ease";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) { grid.style.opacity = isActive ? "1" : "0.45"; grid.style.transition = "opacity 0.3s ease"; }
    });
  });

  const ArcPreview = makeScreenClass("arc", 1.5, "linear-gradient(135deg,#0f0520,#2e1065)", function (prefix) {
    const base = this.progress;
    const radius = Math.min(this.viewport.clientWidth || 360, this.viewport.clientHeight || 640) * 0.6;
    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const isActive = abs < 0.5;
      const angleRad = (Math.max(-80, Math.min(80, offset * 35)) * Math.PI) / 180;
      scr.style.transform = `translate3d(${(Math.sin(angleRad) * radius).toFixed(1)}px, ${((1 - Math.cos(angleRad)) * radius).toFixed(1)}px, ${(-abs * 260).toFixed(1)}px) scale(${1 - Math.min(abs, 2) * 0.1})`;
      scr.style.opacity = (isActive ? 1 : Math.max(0, 0.55 - abs * 0.2)).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      const blur = isActive ? 0 : Math.min(8, abs * 3);
      scr.style.filter = blur > 0 ? `blur(${blur.toFixed(1)}px)` : "none";
      scr.style.transition = this.isDragging ? "none" : "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease, filter 0.45s ease";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) { grid.style.opacity = isActive ? "1" : "0.35"; grid.style.transition = "opacity 0.3s ease"; }
    });
  });

  const FlipPreview = makeScreenClass("flip", 1.5, "linear-gradient(135deg,#001428,#00305a)", function (prefix) {
    const base = this.progress;
    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const isActive = abs < 0.5;
      const rotateX = offset > 0 ? Math.min(offset, 1) * 90 : Math.max(offset, -1) * 90;
      scr.style.transform = `translate3d(0, 0, ${(-abs * 300).toFixed(1)}px) rotateX(${rotateX.toFixed(1)}deg) scale(${1 - Math.min(abs, 2) * 0.08})`;
      scr.style.opacity = (isActive ? 1 : Math.max(0, 0.6 - abs * 0.3)).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.transformOrigin = offset > 0 ? "50% 0%" : "50% 100%";
      scr.style.transition = this.isDragging ? "none" : "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) { grid.style.opacity = isActive ? "1" : "0.35"; grid.style.transition = "opacity 0.3s ease"; }
    });
  });

  const ZoomPreview = makeScreenClass("zoom", 1.5, "linear-gradient(135deg,#1a0208,#4a0415)", function (prefix) {
    const base = this.progress;
    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const isActive = abs < 0.5;
      let scale = 1, z = 0, opacity = 1;
      if (offset > 0) { scale = Math.max(0.55, 1 - offset * 0.35); z = -offset * 400; opacity = Math.max(0, 0.6 - offset * 0.3); }
      else if (offset < 0) { const gone = Math.min(-offset, 2); scale = 1 + gone * 0.4; z = gone * 300; opacity = Math.max(0, 1 - gone * 1.5); }
      scr.style.transform = `translate3d(0, 0, ${z.toFixed(1)}px) scale(${scale})`;
      scr.style.opacity = opacity.toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.transition = this.isDragging ? "none" : "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) { grid.style.opacity = isActive ? "1" : "0.35"; grid.style.transition = "opacity 0.3s ease"; }
    });
  });

  const FanPreview = makeScreenClass("fan", 1.5, "linear-gradient(135deg,#1a0f00,#422006)", function (prefix) {
    const base = this.progress;
    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const isActive = abs < 0.5;
      scr.style.transform = `translate3d(${(offset * 55).toFixed(1)}px, ${(-abs * 14).toFixed(1)}px, 0) rotateZ(${(offset * 5).toFixed(1)}deg) scale(${1 - Math.min(abs, 2) * 0.14})`;
      scr.style.transformOrigin = "50% 100%";
      scr.style.opacity = (isActive ? 1 : Math.max(0, 0.65 - abs * 0.22)).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.transition = this.isDragging ? "none" : "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) { grid.style.opacity = isActive ? "1" : "0.35"; grid.style.transform = isActive ? "scale(1)" : "scale(0.85)"; grid.style.transition = "opacity 0.3s ease, transform 0.3s ease"; }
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
    const Ctor = ANIMATION_TYPES[type] || CubePreview;
    return new Ctor(opts);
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
