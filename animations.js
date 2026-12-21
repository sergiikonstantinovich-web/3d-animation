// ==================== ДАННЫЕ ДЛЯ ПРЕВЬЮ ====================
const DEFAULT_PAGES = [
  {
    name: "Главная",
    apps: [
      { label: "Камера", icon: "📷", color: "#ef4444" },
      { label: "Галерея", icon: "🖼️", color: "#f59e0b" },
      { label: "Карты", icon: "🗺️", color: "#10b981" },
      { label: "Музыка", icon: "🎵", color: "#ec4899" },
      { label: "Заметки", icon: "📝", color: "#eab308" },
      { label: "Настройки", icon: "⚙️", color: "#64748b" },
      { label: "Браузер", icon: "🌐", color: "#3b82f6" },
      { label: "Почта", icon: "✉️", color: "#06b6d4" },
      { label: "Часы", icon: "⏰", color: "#8b5cf6" }
    ]
  },
  {
    name: "Игры и 3D",
    apps: [
      { label: "Neon Tap", icon: "🔮", color: "#a855f7" },
      { label: "Arena 3v3", icon: "⚔️", color: "#f43f5e" },
      { label: "Trellis", icon: "🧊", color: "#38bdf8" },
      { label: "Shaders", icon: "✨", color: "#f97316" },
      { label: "Rigs", icon: "🦴", color: "#22c55e" },
      { label: "Build CI", icon: "🛠️", color: "#6366f1" },
      { label: "Git", icon: "🌿", color: "#14b8a6" },
      { label: "FPS Test", icon: "📊", color: "#eab308" },
      { label: "Assets", icon: "📦", color: "#d946ef" }
    ]
  },
  {
    name: "Утилиты",
    apps: [
      { label: "Файлы", icon: "📁", color: "#0ea5e9" },
      { label: "Таймер", icon: "⏱️", color: "#f59e0b" },
      { label: "Траты", icon: "💳", color: "#10b981" },
      { label: "Bluetooth", icon: "🔵", color: "#2563eb" },
      { label: "Сканер", icon: "🔍", color: "#84cc16" },
      { label: "Кальк", icon: "🧮", color: "#6b7280" },
      { label: "VPN", icon: "🛡️", color: "#14b8a6" },
      { label: "Архив", icon: "🗜️", color: "#a855f7" },
      { label: "Фонарик", icon: "🔦", color: "#fbbf24" }
    ]
  },
  {
    name: "Медиа",
    apps: [
      { label: "Видео", icon: "🎬", color: "#e11d48" },
      { label: "Подкасты", icon: "🎙️", color: "#9333ea" },
      { label: "Книги", icon: "📚", color: "#d97706" },
      { label: "Радио", icon: "📻", color: "#0284c7" },
      { label: "Фото", icon: "🌅", color: "#f97316" },
      { label: "Диктофон", icon: "🎤", color: "#dc2626" },
      { label: "Плейлист", icon: "🎧", color: "#db2777" },
      { label: "Скрины", icon: "📱", color: "#4f46e5" },
      { label: "Избранное", icon: "⭐", color: "#eab308" }
    ]
  }
];

// ==================== БАЗОВЫЙ КЛАСС ====================
class BasePreview {
  constructor({ viewport, pageDots, pages, onLaunchApp }) {
    this.viewport = viewport;
    this.pageDots = pageDots;
    this.pages = (Array.isArray(pages) && pages.length > 0) ? pages : DEFAULT_PAGES;
    this.onLaunchApp = typeof onLaunchApp === "function" ? onLaunchApp : null;

    this.progress = 0;
    this.targetIndex = 0;
    this.isDragging = false;
    this.startX = 0;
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
    return !window.__launcherDragging && !(window.__launcherDnD && window.__launcherDnD.suppressClick);
  }

  start() {
    if (this.running) return;
    this.running = true;
    this.progress = 0;
    this.targetIndex = 0;
    this.render();
    this.loop();
  }

  stop() {
    this.running = false;
    if (this._rafId) {
      cancelAnimationFrame(this._rafId);
      this._rafId = null;
    }
    this.unbindEvents();
  }

  bindEvents() {
    this._bound.start = (x) => {
      if (window.__launcherDragging) return;
      this.isDragging = true;
      this.startX = x;
      this.lastX = x;
      this.lastTime = performance.now();
      this.velocityX = 0;
      this.startProgress = this.progress;
    };

    this._bound.move = (x) => {
      if (window.__launcherDragging) {
        this.isDragging = false;
        return;
      }
      if (!this.isDragging) return;
      const now = performance.now();
      const dt = Math.max(now - this.lastTime, 1);
      this.velocityX = (x - this.lastX) / dt;
      this.lastX = x;
      this.lastTime = now;

      const width = this.viewport.clientWidth || 360;
      const delta = -((x - this.startX) / width) * this.sensitivity;
      this.progress = BasePreview.clamp(
        this.startProgress + delta,
        0,
        this.pages.length - 1
      );
      this.layout();
    };

    this._bound.end = () => {
      if (!this.isDragging) return;
      this.isDragging = false;

      if (window.__launcherDragging) {
        this.targetIndex = BasePreview.clamp(Math.round(this.progress), 0, this.pages.length - 1);
        return;
      }

      const moved = this.progress - this.startProgress;
      const baseIndex = Math.round(this.startProgress);
      const max = this.pages.length - 1;

      if (this.velocityX < -0.25 || moved > 0.18) {
        this.targetIndex = BasePreview.clamp(baseIndex + 1, 0, max);
      } else if (this.velocityX > 0.25 || moved < -0.18) {
        this.targetIndex = BasePreview.clamp(baseIndex - 1, 0, max);
      } else {
        this.targetIndex = BasePreview.clamp(Math.round(this.progress), 0, max);
      }
    };

    this._bound.onTouchStart = (e) => {
      if (window.__launcherDragging) return;
      if (e.touches.length > 0) this._bound.start(e.touches[0].clientX);
    };

    this._bound.onTouchMove = (e) => {
      if (window.__launcherDragging) {
        this.isDragging = false;
        return;
      }
      if (e.cancelable) e.preventDefault();
      if (e.touches.length > 0) this._bound.move(e.touches[0].clientX);
    };

    this._bound.onMouseDown = (e) => {
      if (window.__launcherDragging) return;
      this._bound.start(e.clientX);
    };

    this._bound.onMouseMove = (e) => this._bound.move(e.clientX);

    this.viewport.addEventListener("touchstart", this._bound.onTouchStart, { passive: true });
    this.viewport.addEventListener("touchmove", this._bound.onTouchMove, { passive: false });
    this.viewport.addEventListener("touchend", this._bound.end, { passive: true });
    this.viewport.addEventListener("touchcancel", this._bound.end, { passive: true });

    this.viewport.addEventListener("mousedown", this._bound.onMouseDown);
    window.addEventListener("mousemove", this._bound.onMouseMove);
    window.addEventListener("mouseup", this._bound.end);
  }

  unbindEvents() {
    if (!this.viewport) return;
    this.viewport.removeEventListener("touchstart", this._bound.onTouchStart);
    this.viewport.removeEventListener("touchmove", this._bound.onTouchMove);
    this.viewport.removeEventListener("touchend", this._bound.end);
    this.viewport.removeEventListener("touchcancel", this._bound.end);
    this.viewport.removeEventListener("mousedown", this._bound.onMouseDown);
    window.removeEventListener("mousemove", this._bound.onMouseMove);
    window.removeEventListener("mouseup", this._bound.end);
  }

  loop() {
    if (!this.running) return;
    if (!this.isDragging && !window.__launcherDragging) {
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
    this.pageDots.innerHTML = "";
    this.faces = [];
    this.dots = [];

    this.viewport.style.background =
      (this.theme && this.theme.previewGradient) || "var(--bg, #090b10)";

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

      const appsHtml = (page.apps || []).map((app) => `
        <div class="fs-app-item" data-package="${app.packageName || ""}" data-label="${app.label}">
          <div class="fs-app-icon" style="background:${app.color || "var(--card)"}">
            ${this.renderIcon(app)}
          </div>
          <span class="fs-app-name">${app.label}</span>
        </div>
      `).join("");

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
        face.querySelectorAll(".fs-app-item").forEach((item) => {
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

      const dot = document.createElement("span");
      dot.className = idx === 0 ? "fs-dot active" : "fs-dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.targetIndex = idx;
      });
      this.pageDots.appendChild(dot);
      this.dots.push(dot);
    });

    this.layout();
  }

  renderIcon(app) {
    if (app.iconBase64) {
      return `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label}" />`;
    }
    if (app.icon) return app.icon;
    return (app.label || "?").charAt(0).toUpperCase();
  }

  layout() {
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

// ==================== 2. ПОГРУЖЕНИЕ (DEPTH) ====================
class DepthPreview extends BasePreview {
  constructor(opts) {
    super(opts);
    this.theme = opts.theme || {};
    this.sensitivity = 1.4;
    this.screens = [];
    this.dots = [];
  }

  render() {
    this.viewport.innerHTML = "";
    this.pageDots.innerHTML = "";
    this.screens = [];
    this.dots = [];

    this.viewport.style.background =
      (this.theme && this.theme.previewGradient) ||
      "linear-gradient(135deg,#0a0e1a,#0f1f3a)";

    const track = document.createElement("div");
    track.className = "depth-track";

    this.pages.forEach((page, idx) => {
      const screen = document.createElement("section");
      screen.className = "depth-screen";

      const appsHtml = (page.apps || []).map((app) => `
        <div class="depth-app-item" data-package="${app.packageName || ""}" data-label="${app.label}">
          <div class="depth-app-icon" style="background:${app.color || "var(--card)"}">
            ${this.renderIcon(app)}
          </div>
          <span class="depth-app-name">${app.label}</span>
        </div>
      `).join("");

      screen.innerHTML = `<div class="depth-grid">${appsHtml}</div>`;
      track.appendChild(screen);
      this.screens.push(screen);

      if (this.onLaunchApp) {
        screen.querySelectorAll(".depth-app-item").forEach((item) => {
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

      const dot = document.createElement("span");
      dot.className = idx === 0 ? "depth-dot active" : "depth-dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.targetIndex = idx;
      });
      this.pageDots.appendChild(dot);
      this.dots.push(dot);
    });

    this.viewport.appendChild(track);
    this.layout();
  }

  renderIcon(app) {
    if (app.iconBase64) {
      return `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label}" />`;
    }
    if (app.icon) return app.icon;
    return (app.label || "?").charAt(0).toUpperCase();
  }

  layout() {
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

      scr.style.transform =
        `translate3d(0, ${y.toFixed(1)}px, ${z.toFixed(1)}px) scale(${scale})`;
      scr.style.opacity = opacity.toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.filter = blur > 0.5 ? `blur(${blur.toFixed(1)}px)` : "none";
      scr.style.transition = this.isDragging
        ? "none"
        : "transform 0.65s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.5s ease, filter 0.55s ease";

      const grid = scr.querySelector(".depth-grid");
      if (grid) {
        grid.style.opacity = isActive ? "1" : "0.5";
        grid.style.transition = "opacity 0.3s ease";
      }
    });

    this.dots.forEach((d, i) =>
      d.classList.toggle("active", i === Math.round(this.progress))
    );
  }
}

// ==================== 3. ПЛАТФОРМЫ ====================
class PlatformsPreview extends BasePreview {
  constructor(opts) {
    super(opts);
    this.theme = opts.theme || {};
    this.sensitivity = 1.5;
    this.screens = [];
    this.dots = [];
  }

  render() {
    this.viewport.innerHTML = "";
    this.pageDots.innerHTML = "";
    this.screens = [];
    this.dots = [];

    this.viewport.style.background =
      (this.theme && this.theme.previewGradient) ||
      "linear-gradient(135deg,#1a0f0a,#3d1a0a)";

    const track = document.createElement("div");
    track.className = "platforms-track";

    this.pages.forEach((page, idx) => {
      const screen = document.createElement("section");
      screen.className = "platforms-screen";

      const appsHtml = (page.apps || []).map((app) => `
        <div class="platforms-app-item" data-package="${app.packageName || ""}" data-label="${app.label}">
          <div class="platforms-app-icon" style="background:${app.color || "var(--card)"}">
            ${this.renderIcon(app)}
          </div>
          <span class="platforms-app-name">${app.label}</span>
        </div>
      `).join("");

      screen.innerHTML = `<div class="platforms-grid">${appsHtml}</div>`;
      track.appendChild(screen);
      this.screens.push(screen);

      if (this.onLaunchApp) {
        screen.querySelectorAll(".platforms-app-item").forEach((item) => {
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

      const dot = document.createElement("span");
      dot.className = idx === 0 ? "platforms-dot active" : "platforms-dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.targetIndex = idx;
      });
      this.pageDots.appendChild(dot);
      this.dots.push(dot);
    });

    this.viewport.appendChild(track);
    this.layout();
  }

  renderIcon(app) {
    if (app.iconBase64) {
      return `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label}" />`;
    }
    if (app.icon) return app.icon;
    return (app.label || "?").charAt(0).toUpperCase();
  }

  layout() {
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
      const goneY = gone * 260;
      const goneZ = gone * 200;
      const goneOpacity = gone > 0.6 ? 0 : 1 - gone * 1.6;

      scr.style.transform =
        `translate3d(0, ${(depthY + goneY).toFixed(1)}px, ${(depthZ + goneZ).toFixed(1)}px) ` +
        `scale(${scale})`;
      scr.style.opacity = (offset < 0 ? Math.max(goneOpacity, 0) : opacity).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.filter = blur > 0 ? `blur(${blur.toFixed(1)}px)` : "none";
      scr.style.transition = this.isDragging
        ? "none"
        : "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease, filter 0.45s ease";

      const grid = scr.querySelector(".platforms-grid");
      if (grid) {
        grid.style.opacity = isActive ? "1" : "0.35";
        grid.style.transition = "opacity 0.3s ease";
      }
    });

    this.dots.forEach((d, i) =>
      d.classList.toggle("active", i === Math.round(this.progress))
    );
  }
}

// ==================== 4. СТЕК ====================
class StackPreview extends BasePreview {
  constructor(opts) {
    super(opts);
    this.theme = opts.theme || {};
    this.sensitivity = 1.6;
    this.screens = [];
    this.dots = [];
  }

  render() {
    this.viewport.innerHTML = "";
    this.pageDots.innerHTML = "";
    this.screens = [];
    this.dots = [];

    this.viewport.style.background =
      (this.theme && this.theme.previewGradient) ||
      "linear-gradient(135deg,#021a0f,#052e16)";

    const track = document.createElement("div");
    track.className = "stack-track";

    this.pages.forEach((page, idx) => {
      const screen = document.createElement("section");
      screen.className = "stack-screen";

      const appsHtml = (page.apps || []).map((app) => `
        <div class="stack-app-item" data-package="${app.packageName || ""}" data-label="${app.label}">
          <div class="stack-app-icon" style="background:${app.color || "var(--card)"}">
            ${this.renderIcon(app)}
          </div>
          <span class="stack-app-name">${app.label}</span>
        </div>
      `).join("");

      screen.innerHTML = `<div class="stack-grid">${appsHtml}</div>`;
      track.appendChild(screen);
      this.screens.push(screen);

      if (this.onLaunchApp) {
        screen.querySelectorAll(".stack-app-item").forEach((item) => {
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

      const dot = document.createElement("span");
      dot.className = idx === 0 ? "stack-dot active" : "stack-dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.targetIndex = idx;
      });
      this.pageDots.appendChild(dot);
      this.dots.push(dot);
    });

    this.viewport.appendChild(track);
    this.layout();
  }

  renderIcon(app) {
    if (app.iconBase64) {
      return `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label}" />`;
    }
    if (app.icon) return app.icon;
    return (app.label || "?").charAt(0).toUpperCase();
  }

  layout() {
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
      const goneX = -gone * 360;
      const goneY = gone * 100;
      const goneRotate = -gone * 20;
      const goneOpacity = gone > 0.6 ? 0 : 1 - gone * 1.6;

      scr.style.transform =
        `translate3d(${(x + goneX).toFixed(1)}px, ${(y + goneY).toFixed(1)}px, ${z.toFixed(1)}px) ` +
        `rotateZ(${(rotateZ + goneRotate).toFixed(1)}deg) scale(${scale})`;
      scr.style.opacity = (offset < 0 ? Math.max(goneOpacity, 0) : 1).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(offset * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";

      const blur = isActive ? 0 : Math.min(12, abs * 4);
      scr.style.filter = blur > 0 ? `blur(${blur.toFixed(1)}px)` : "none";
      scr.style.transition = this.isDragging
        ? "none"
        : "transform 0.55s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease, filter 0.45s ease";

      const grid = scr.querySelector(".stack-grid");
      if (grid) {
        grid.style.opacity = isActive ? "1" : "0.45";
        grid.style.transition = "opacity 0.3s ease";
      }
    });

    this.dots.forEach((d, i) =>
      d.classList.toggle("active", i === Math.round(this.progress))
    );
  }
}

// ==================== 5. ПОЛУКРУГ (ARC) ====================
class ArcPreview extends BasePreview {
  constructor(opts) {
    super(opts);
    this.theme = opts.theme || {};
    this.sensitivity = 1.5;
    this.screens = [];
    this.dots = [];
  }

  render() {
    this.viewport.innerHTML = "";
    this.pageDots.innerHTML = "";
    this.screens = [];
    this.dots = [];

    this.viewport.style.background =
      (this.theme && this.theme.previewGradient) ||
      "linear-gradient(135deg,#0f0520,#2e1065)";

    const track = document.createElement("div");
    track.className = "arc-track";

    this.pages.forEach((page, idx) => {
      const screen = document.createElement("section");
      screen.className = "arc-screen";

      const appsHtml = (page.apps || []).map((app) => `
        <div class="arc-app-item" data-package="${app.packageName || ""}" data-label="${app.label}">
          <div class="arc-app-icon" style="background:${app.color || "var(--card)"}">
            ${this.renderIcon(app)}
          </div>
          <span class="arc-app-name">${app.label}</span>
        </div>
      `).join("");

      screen.innerHTML = `<div class="arc-grid">${appsHtml}</div>`;
      track.appendChild(screen);
      this.screens.push(screen);

      if (this.onLaunchApp) {
        screen.querySelectorAll(".arc-app-item").forEach((item) => {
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

      const dot = document.createElement("span");
      dot.className = idx === 0 ? "arc-dot active" : "arc-dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.targetIndex = idx;
      });
      this.pageDots.appendChild(dot);
      this.dots.push(dot);
    });

    this.viewport.appendChild(track);
    this.layout();
  }

  renderIcon(app) {
    if (app.iconBase64) {
      return `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label}" />`;
    }
    if (app.icon) return app.icon;
    return (app.label || "?").charAt(0).toUpperCase();
  }

  layout() {
    const base = this.progress;
    const w = this.viewport.clientWidth || 360;
    const h = this.viewport.clientHeight || 640;
    const radius = Math.min(w, h) * 0.6;

    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const isActive = abs < 0.5;

      const maxAngle = 80;
      const angleDeg = Math.max(-maxAngle, Math.min(maxAngle, offset * 35));
      const angleRad = (angleDeg * Math.PI) / 180;

      const x = Math.sin(angleRad) * radius;
      const y = (1 - Math.cos(angleRad)) * radius;

      const z = -abs * 260;
      const scale = 1 - Math.min(abs, 2) * 0.1;
      const opacity = isActive ? 1 : Math.max(0, 0.55 - abs * 0.2);
      const blur = isActive ? 0 : Math.min(8, abs * 3);

      scr.style.transform =
        `translate3d(${x.toFixed(1)}px, ${y.toFixed(1)}px, ${z.toFixed(1)}px) ` +
        `scale(${scale})`;
      scr.style.opacity = opacity.toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.filter = blur > 0 ? `blur(${blur.toFixed(1)}px)` : "none";
      scr.style.transition = this.isDragging
        ? "none"
        : "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease, filter 0.45s ease";

      const grid = scr.querySelector(".arc-grid");
      if (grid) {
        grid.style.opacity = isActive ? "1" : "0.35";
        grid.style.transition = "opacity 0.3s ease";
      }
    });

    this.dots.forEach((d, i) =>
      d.classList.toggle("active", i === Math.round(this.progress))
    );
  }
}

// ==================== 6. ПЕРЕВОРОТ (FLIP) ====================
class FlipPreview extends BasePreview {
  constructor(opts) {
    super(opts);
    this.theme = opts.theme || {};
    this.sensitivity = 1.5;
    this.screens = [];
    this.dots = [];
  }

  render() {
    this.viewport.innerHTML = "";
    this.pageDots.innerHTML = "";
    this.screens = [];
    this.dots = [];

    this.viewport.style.background =
      (this.theme && this.theme.previewGradient) ||
      "linear-gradient(135deg,#001428,#00305a)";

    const track = document.createElement("div");
    track.className = "flip-track";

    this.pages.forEach((page, idx) => {
      const screen = document.createElement("section");
      screen.className = "flip-screen";

      const appsHtml = (page.apps || []).map((app) => `
        <div class="flip-app-item" data-package="${app.packageName || ""}" data-label="${app.label}">
          <div class="flip-app-icon" style="background:${app.color || "var(--card)"}">
            ${this.renderIcon(app)}
          </div>
          <span class="flip-app-name">${app.label}</span>
        </div>
      `).join("");

      screen.innerHTML = `<div class="flip-grid">${appsHtml}</div>`;
      track.appendChild(screen);
      this.screens.push(screen);

      if (this.onLaunchApp) {
        screen.querySelectorAll(".flip-app-item").forEach((item) => {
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

      const dot = document.createElement("span");
      dot.className = idx === 0 ? "flip-dot active" : "flip-dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.targetIndex = idx;
      });
      this.pageDots.appendChild(dot);
      this.dots.push(dot);
    });

    this.viewport.appendChild(track);
    this.layout();
  }

  renderIcon(app) {
    if (app.iconBase64) {
      return `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label}" />`;
    }
    if (app.icon) return app.icon;
    return (app.label || "?").charAt(0).toUpperCase();
  }

  layout() {
    const base = this.progress;

    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const isActive = abs < 0.5;

      const rotateX = offset > 0
        ? Math.min(offset, 1) * 90
        : Math.max(offset, -1) * 90;
      const z = -abs * 300;
      const scale = 1 - Math.min(abs, 2) * 0.08;
      const opacity = isActive ? 1 : Math.max(0, 0.6 - abs * 0.3);

      scr.style.transform =
        `translate3d(0, 0, ${z.toFixed(1)}px) rotateX(${rotateX.toFixed(1)}deg) scale(${scale})`;
      scr.style.opacity = opacity.toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.transformOrigin = offset > 0 ? "50% 0%" : "50% 100%";
      scr.style.transition = this.isDragging
        ? "none"
        : "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease";

      const grid = scr.querySelector(".flip-grid");
      if (grid) {
        grid.style.opacity = isActive ? "1" : "0.35";
        grid.style.transition = "opacity 0.3s ease";
      }
    });

    this.dots.forEach((d, i) =>
      d.classList.toggle("active", i === Math.round(this.progress))
    );
  }
}

// ==================== 7. ПРИБЛИЖЕНИЕ (ZOOM) ====================
class ZoomPreview extends BasePreview {
  constructor(opts) {
    super(opts);
    this.theme = opts.theme || {};
    this.sensitivity = 1.5;
    this.screens = [];
    this.dots = [];
  }

  render() {
    this.viewport.innerHTML = "";
    this.pageDots.innerHTML = "";
    this.screens = [];
    this.dots = [];

    this.viewport.style.background =
      (this.theme && this.theme.previewGradient) ||
      "linear-gradient(135deg,#1a0208,#4a0415)";

    const track = document.createElement("div");
    track.className = "zoom-track";

    this.pages.forEach((page, idx) => {
      const screen = document.createElement("section");
      screen.className = "zoom-screen";

      const appsHtml = (page.apps || []).map((app) => `
        <div class="zoom-app-item" data-package="${app.packageName || ""}" data-label="${app.label}">
          <div class="zoom-app-icon" style="background:${app.color || "var(--card)"}">
            ${this.renderIcon(app)}
          </div>
          <span class="zoom-app-name">${app.label}</span>
        </div>
      `).join("");

      screen.innerHTML = `<div class="zoom-grid">${appsHtml}</div>`;
      track.appendChild(screen);
      this.screens.push(screen);

      if (this.onLaunchApp) {
        screen.querySelectorAll(".zoom-app-item").forEach((item) => {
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

      const dot = document.createElement("span");
      dot.className = idx === 0 ? "zoom-dot active" : "zoom-dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.targetIndex = idx;
      });
      this.pageDots.appendChild(dot);
      this.dots.push(dot);
    });

    this.viewport.appendChild(track);
    this.layout();
  }

  renderIcon(app) {
    if (app.iconBase64) {
      return `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label}" />`;
    }
    if (app.icon) return app.icon;
    return (app.label || "?").charAt(0).toUpperCase();
  }

  layout() {
    const base = this.progress;

    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const isActive = abs < 0.5;

      let scale, z, opacity;

      if (offset > 0) {
        scale = Math.max(0.55, 1 - offset * 0.35);
        z = -offset * 400;
        opacity = Math.max(0, 0.6 - offset * 0.3);
      } else if (offset < 0) {
        const gone = Math.min(-offset, 2);
        scale = 1 + gone * 0.4;
        z = gone * 300;
        opacity = Math.max(0, 1 - gone * 1.5);
      } else {
        scale = 1;
        z = 0;
        opacity = 1;
      }

      scr.style.transform = `translate3d(0, 0, ${z.toFixed(1)}px) scale(${scale})`;
      scr.style.opacity = opacity.toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.transition = this.isDragging
        ? "none"
        : "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease";

      const grid = scr.querySelector(".zoom-grid");
      if (grid) {
        grid.style.opacity = isActive ? "1" : "0.35";
        grid.style.transition = "opacity 0.3s ease";
      }
    });

    this.dots.forEach((d, i) =>
      d.classList.toggle("active", i === Math.round(this.progress))
    );
  }
}

// ==================== 8. ВЕЕР (FAN) ====================
class FanPreview extends BasePreview {
  constructor(opts) {
    super(opts);
    this.theme = opts.theme || {};
    this.sensitivity = 1.5;
    this.screens = [];
    this.dots = [];
  }

  render() {
    this.viewport.innerHTML = "";
    this.pageDots.innerHTML = "";
    this.screens = [];
    this.dots = [];

    this.viewport.style.background =
      (this.theme && this.theme.previewGradient) ||
      "linear-gradient(135deg,#1a0f00,#422006)";

    const track = document.createElement("div");
    track.className = "fan-track";

    this.pages.forEach((page, idx) => {
      const screen = document.createElement("section");
      screen.className = "fan-screen";

      const appsHtml = (page.apps || []).map((app) => `
        <div class="fan-app-item" data-package="${app.packageName || ""}" data-label="${app.label}">
          <div class="fan-app-icon" style="background:${app.color || "var(--card)"}">
            ${this.renderIcon(app)}
          </div>
          <span class="fan-app-name">${app.label}</span>
        </div>
      `).join("");

      screen.innerHTML = `<div class="fan-grid">${appsHtml}</div>`;
      track.appendChild(screen);
      this.screens.push(screen);

      if (this.onLaunchApp) {
        screen.querySelectorAll(".fan-app-item").forEach((item) => {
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

      const dot = document.createElement("span");
      dot.className = idx === 0 ? "fan-dot active" : "fan-dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.targetIndex = idx;
      });
      this.pageDots.appendChild(dot);
      this.dots.push(dot);
    });

    this.viewport.appendChild(track);
    this.layout();
  }

  renderIcon(app) {
    if (app.iconBase64) {
      return `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label}" />`;
    }
    if (app.icon) return app.icon;
    return (app.label || "?").charAt(0).toUpperCase();
  }

  layout() {
    const base = this.progress;

    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const isActive = abs < 0.5;

      const rotateZ = offset * 5;
      const x = offset * 55;
      const y = -Math.abs(offset) * 14;
      const scale = 1 - Math.min(abs, 2) * 0.14;
      const opacity = isActive ? 1 : Math.max(0, 0.65 - abs * 0.22);

      scr.style.transform =
        `translate3d(${x.toFixed(1)}px, ${y.toFixed(1)}px, 0) rotateZ(${rotateZ.toFixed(1)}deg) scale(${scale})`;
      scr.style.transformOrigin = "50% 100%";
      scr.style.opacity = opacity.toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.transition = this.isDragging
        ? "none"
        : "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease";

      const grid = scr.querySelector(".fan-grid");
      if (grid) {
        grid.style.opacity = isActive ? "1" : "0.35";
        grid.style.transform = isActive ? "scale(1)" : "scale(0.85)";
        grid.style.transition = "opacity 0.3s ease, transform 0.3s ease";
      }
    });

    this.dots.forEach((d, i) =>
      d.classList.toggle("active", i === Math.round(this.progress))
    );
  }
}

// ==================== РЕЕСТР ====================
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
