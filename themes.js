const CUBE_PREVIEW_ICONS = [
  { icon: "📷", color: "#ef4444" },
  { icon: "🖼️", color: "#f59e0b" },
  { icon: "🗺️", color: "#10b981" },
  { icon: "🎵", color: "#ec4899" },
  { icon: "📝", color: "#eab308" },
  { icon: "⚙️", color: "#64748b" },
  { icon: "🌐", color: "#3b82f6" },
  { icon: "✉️", color: "#06b6d4" },
  { icon: "⏰", color: "#8b5cf6" }
];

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

class FullscreenPreviewCube {
  constructor({ viewport, prism, pageDots, parallaxArt }) {
    this.viewport = viewport;
    this.prism = prism;
    this.pageDots = pageDots;
    this.parallaxArt = parallaxArt;
    this.pages = DEFAULT_PAGES;

    this.progress = 0;
    this.targetIndex = 0;
    this.isDragging = false;
    this.startX = 0;
    this.startProgress = 0;
    this.lastX = 0;
    this.lastTime = 0;
    this.velocityX = 0;

    this.faces = [];
    this.dots = [];
    this.running = false;

    this.bindEvents();
  }

  static clamp(v, min, max) {
    return Math.max(min, Math.min(max, v));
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
  }

  render() {
    this.prism.innerHTML = "";
    this.pageDots.innerHTML = "";
    this.faces = [];
    this.dots = [];

    this.pages.forEach((page, idx) => {
      const face = document.createElement("section");
      face.className = "fs-screen-face";

      const appsHtml = page.apps
        .map(
          (app) => `
          <div class="fs-app-item">
            <div class="fs-app-icon" style="background:${app.color}">${app.icon}</div>
            <span class="fs-app-name">${app.label}</span>
          </div>`
        )
        .join("");

      face.innerHTML = `
        <div class="fs-app-grid">${appsHtml}</div>
        <div class="fs-shade-overlay"></div>
      `;

      this.prism.appendChild(face);
      this.faces.push({
        el: face,
        shade: face.querySelector(".fs-shade-overlay"),
        grid: face.querySelector(".fs-app-grid")
      });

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

  layout() {
    const width = this.viewport.clientWidth || 360;
    const radius = width * 0.5;
    const angle = -this.progress * 90;

    this.prism.style.transform = `translateZ(${-radius}px) rotateY(${angle}deg)`;

    this.faces.forEach((f, idx) => {
      f.el.style.transform = `rotateY(${idx * 90}deg) translateZ(${radius}px)`;
      const diff = this.progress - idx;
      const diffDeg = Math.abs(diff) * 90;
      const darkness = FullscreenPreviewCube.clamp(diffDeg / 90, 0, 1) * 0.55;
      f.shade.style.background = `rgba(0,0,0,${darkness.toFixed(3)})`;

      if (f.grid) {
        const shift = -diff * 22;
        f.grid.style.transform = `translate3d(${shift.toFixed(1)}px,0,0)`;
      }
    });

    const vw = this.viewport.clientWidth || 360;
    const maxShift = Math.max(this.parallaxArt.offsetWidth - vw, 0);
    const norm = this.pages.length > 1 ? this.progress / (this.pages.length - 1) : 0;
    this.parallaxArt.style.transform = `translate3d(${(-norm * maxShift).toFixed(1)}px,0,0)`;

    const active = FullscreenPreviewCube.clamp(
      Math.round(this.progress),
      0,
      this.pages.length - 1
    );
    this.dots.forEach((d, i) => d.classList.toggle("active", i === active));
  }

  loop() {
    if (!this.running) return;
    if (!this.isDragging) {
      this.progress += (this.targetIndex - this.progress) * 0.11;
      if (Math.abs(this.targetIndex - this.progress) < 0.001) {
        this.progress = this.targetIndex;
      }
    }
    this.layout();
    requestAnimationFrame(() => this.loop());
  }

  bindEvents() {
    this.onStart = (x) => {
      this.isDragging = true;
      this.startX = x;
      this.lastX = x;
      this.lastTime = performance.now();
      this.velocityX = 0;
      this.startProgress = this.progress;
    };

    this.onMove = (x) => {
      if (!this.isDragging) return;
      const now = performance.now();
      const dt = Math.max(now - this.lastTime, 1);
      this.velocityX = (x - this.lastX) / dt;
      this.lastX = x;
      this.lastTime = now;

      const width = this.viewport.clientWidth || 360;
      const delta = -((x - this.startX) / width) * 1.6;
      this.progress = FullscreenPreviewCube.clamp(
        this.startProgress + delta,
        0,
        this.pages.length - 1
      );
      this.layout();
    };

    this.onEnd = () => {
      if (!this.isDragging) return;
      this.isDragging = false;

      const moved = this.progress - this.startProgress;
      const baseIndex = Math.round(this.startProgress);
      const max = this.pages.length - 1;

      if (this.velocityX < -0.25 || moved > 0.18) {
        this.targetIndex = FullscreenPreviewCube.clamp(baseIndex + 1, 0, max);
      } else if (this.velocityX > 0.25 || moved < -0.18) {
        this.targetIndex = FullscreenPreviewCube.clamp(baseIndex - 1, 0, max);
      } else {
        this.targetIndex = FullscreenPreviewCube.clamp(Math.round(this.progress), 0, max);
      }
    };

    this.viewport.addEventListener("touchstart", (e) => {
      if (e.touches.length > 0) this.onStart(e.touches[0].clientX);
    }, { passive: true });

    this.viewport.addEventListener("touchmove", (e) => {
      e.preventDefault();
      if (e.touches.length > 0) this.onMove(e.touches[0].clientX);
    }, { passive: false });

    this.viewport.addEventListener("touchend", () => this.onEnd());
    this.viewport.addEventListener("touchcancel", () => this.onEnd());

    this.viewport.addEventListener("mousedown", (e) => this.onStart(e.clientX));
    window.addEventListener("mousemove", (e) => this.onMove(e.clientX));
    window.addEventListener("mouseup", () => this.onEnd());
  }
}

class ThemesScreen {
  constructor() {
    this.themes = [];
    this.currentId = "cube3d";
    this.fsCube = null;

    this.grid = document.getElementById("themesGrid");
    this.closeBtn = document.getElementById("closeBtn");
    this.fsPreview = document.getElementById("fullscreenPreview");
    this.backBtn = document.getElementById("backBtn");
    this.fsThemeName = document.getElementById("fsThemeName");

    this.closeBtn.addEventListener("click", () => {
      if (window.AndroidBridge && window.AndroidBridge.closeThemes) {
        window.AndroidBridge.closeThemes();
      } else {
        history.back();
      }
    });

    this.backBtn.addEventListener("click", () => this.closeFullscreen());

    this.load();
  }

  async load() {
    try {
      const res = await fetch("themes.json");
      this.themes = await res.json();
    } catch (e) {
      console.error("Не удалось загрузить темы:", e);
      this.themes = [];
    }

    try {
      if (window.AndroidBridge && window.AndroidBridge.getAppliedThemeId) {
        const id = window.AndroidBridge.getAppliedThemeId();
        if (id) this.currentId = id;
      }
    } catch (e) {
      console.error(e);
    }

    this.render();
  }

  renderCubePreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const iconsHtml = CUBE_PREVIEW_ICONS.map(
      (it) => `<div class="preview-icon" style="background:${it.color}"><span class="preview-emoji">${it.icon}</span></div>`
    ).join("");

    return `
      <div class="theme-preview" style="background:${gradient}">
        <div class="theme-preview-inner">
          <div class="preview-icon-grid">${iconsHtml}</div>
          <div class="preview-dots">
            <span class="preview-dot active"></span>
            <span class="preview-dot"></span>
            <span class="preview-dot"></span>
            <span class="preview-dot"></span>
          </div>
        </div>
      </div>
    `;
  }

  renderGenericPreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#38bdf8";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(255,255,255,0.15)";
    const iconsHtml = Array.from({ length: 9 })
      .map(() => `<div class="preview-icon" style="background:${cardBg};border:1px solid ${accent}55"></div>`)
      .join("");

    return `
      <div class="theme-preview" style="background:${gradient}">
        <div class="theme-preview-inner">
          <div class="preview-icon-grid">${iconsHtml}</div>
        </div>
      </div>
    `;
  }

  render() {
    this.grid.innerHTML = "";

    this.themes.forEach((theme) => {
      const card = document.createElement("div");
      card.className = "theme-card";
      if (theme.id === this.currentId) card.classList.add("selected");

      const previewHtml =
        theme.id === "cube3d"
          ? this.renderCubePreview(theme)
          : this.renderGenericPreview(theme);

      card.innerHTML = `
        ${previewHtml}
        <div class="theme-name">${theme.name}</div>
        <button class="expand-btn" data-expand="${theme.id}">Развернуть</button>
      `;

      card.querySelector(".expand-btn").addEventListener("click", (e) => {
        e.stopPropagation();
        this.openFullscreen(theme);
      });

      card.addEventListener("click", () => this.applyTheme(theme));

      this.grid.appendChild(card);
    });
  }

  applyTheme(theme) {
    this.currentId = theme.id;
    if (window.AndroidBridge && window.AndroidBridge.applyTheme) {
      try {
        window.AndroidBridge.applyTheme(JSON.stringify(theme));
      } catch (e) {
        console.error(e);
      }
    }
    this.render();
  }

  openFullscreen(theme) {
    this.fsPreview.hidden = false;
    this.fsPreview.classList.remove("open");
    this.fsThemeName.textContent = theme.name;

    const scan = document.createElement("div");
    scan.className = "fs-scan play";
    document.body.appendChild(scan);

    const pulse = document.createElement("div");
    pulse.className = "fs-pulse play";
    document.body.appendChild(pulse);

    setTimeout(() => {
      scan.remove();
      pulse.remove();
    }, 600);

    if (!this.fsCube) {
      this.fsCube = new FullscreenPreviewCube({
        viewport: document.getElementById("fsViewport"),
        prism: document.getElementById("fsPrism"),
        pageDots: document.getElementById("fsPageDots"),
        parallaxArt: document.getElementById("fsParallaxArt")
      });
    }
    this.fsCube.start();

    requestAnimationFrame(() => {
      this.fsPreview.classList.add("open");
      document.body.classList.add("fs-open");
    });
  }

  closeFullscreen() {
    if (this.fsCube) this.fsCube.stop();

    this.fsPreview.classList.remove("open");
    document.body.classList.remove("fs-open");

    setTimeout(() => {
      this.fsPreview.hidden = true;
    }, 420);
  }
}

document.addEventListener("DOMContentLoaded", () => new ThemesScreen());