class PageDotsController {
  constructor(container, pageCount, onSelectPage) {
    this.container = container;
    this.pageCount = pageCount;
    this.onSelectPage = onSelectPage;
    this.dots = this.renderDots();
  }

  renderDots() {
    this.container.innerHTML = "";
    return Array.from({ length: this.pageCount }, (_, idx) => {
      const dot = document.createElement("span");
      dot.className = idx === 0 ? "dot active" : "dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.onSelectPage(idx);
      });
      this.container.appendChild(dot);
      return dot;
    });
  }

  setActive(activeIndex) {
    this.dots.forEach((dot, idx) => {
      dot.classList.toggle("active", idx === activeIndex);
    });
  }
}

class ParallaxArtController {
  constructor(artElement, viewportElement, totalPages) {
    this.artElement = artElement;
    this.viewportElement = viewportElement;
    this.totalPages = Math.max(totalPages, 1);
  }

  update(progress) {
    const viewportWidth = this.viewportElement.clientWidth || 360;
    const maxShift = Math.max(this.artElement.offsetWidth - viewportWidth, 0);
    const normalized = this.totalPages > 1 ? progress / (this.totalPages - 1) : 0;
    const shiftX = -normalized * maxShift;
    this.artElement.style.transform = `translate3d(${shiftX.toFixed(1)}px, 0, 0)`;
  }
}

class FlipPrismController {
  constructor({ viewport, prism, pageDots, parallaxArt, pages, onLaunchApp }) {
    this.viewport = viewport;
    this.prism = prism;
    this.pages = pages;
    this.onLaunchApp = onLaunchApp;

    this.progress = 0;
    this.targetIndex = 0;
    this.isDragging = false;
    this.didDragMove = false;
    this.startX = 0;
    this.startProgress = 0;
    this.lastX = 0;
    this.lastTime = 0;
    this.velocityX = 0;

    this.parallax = new ParallaxArtController(parallaxArt, viewport, pages.length);
    this.dots = new PageDotsController(pageDots, pages.length, (idx) => {
      this.targetIndex = idx;
    });

    this.faces = this.renderFaces();
    this.bindEvents();
    this.startLoop();
  }

  static clamp(value, min, max) {
    return Math.max(min, Math.min(max, value));
  }

  renderIcon(app) {
    if (app.iconBase64) {
      return `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label}" />`;
    }
    if (app.icon) {
      return app.icon;
    }
    return (app.label || "?").charAt(0).toUpperCase();
  }

  renderFaces() {
    this.prism.innerHTML = "";
    return this.pages.map((page) => {
      const face = document.createElement("section");
      face.className = "screen-face";

      const appsHtml = (page.apps || [])
        .map(
          (app) => `
          <div class="app-item" data-package="${app.packageName || ""}" data-label="${app.label}">
            <div class="app-icon" style="background: ${app.color || "#1f2937"}">
              ${this.renderIcon(app)}
            </div>
            <span class="app-name">${app.label}</span>
          </div>
        `
        )
        .join("");

      face.innerHTML = `
        <div class="app-grid">${appsHtml}</div>
        <div class="shade-overlay"></div>
      `;

      face.querySelectorAll(".app-item").forEach((item) => {
        item.addEventListener("click", () => {
          if (this.didDragMove) return;
          this.onLaunchApp({
            packageName: item.dataset.package,
            label: item.dataset.label
          });
        });
      });

      this.prism.appendChild(face);
      return {
        el: face,
        shade: face.querySelector(".shade-overlay"),
        grid: face.querySelector(".app-grid")
      };
    });
  }

  layout() {
    const width = this.viewport.clientWidth || 360;
    const radius = width * 0.5;
    const prismAngleY = -this.progress * 90;

    this.prism.style.transform = `translateZ(${-radius}px) rotateY(${prismAngleY}deg)`;

    this.faces.forEach((faceObj, idx) => {
      const faceAngle = idx * 90;
      faceObj.el.style.transform = `rotateY(${faceAngle}deg) translateZ(${radius}px)`;

      const diff = this.progress - idx;
      const diffDeg = Math.abs(diff) * 90;
      const darkness = FlipPrismController.clamp(diffDeg / 90, 0, 1) * 0.55;
      faceObj.shade.style.background = `rgba(0, 0, 0, ${darkness.toFixed(3)})`;

      if (faceObj.grid) {
        const shift = -diff * 22;
        faceObj.grid.style.transform = `translate3d(${shift.toFixed(1)}px, 0, 0)`;
      }
    });

    this.parallax.update(this.progress);
    const activeIndex = FlipPrismController.clamp(
      Math.round(this.progress), 0, this.pages.length - 1
    );
    this.dots.setActive(activeIndex);
  }

  startLoop() {
    const step = () => {
      if (!this.isDragging) {
        this.progress += (this.targetIndex - this.progress) * 0.11;
        if (Math.abs(this.targetIndex - this.progress) < 0.001) {
          this.progress = this.targetIndex;
        }
      }
      this.layout();
      requestAnimationFrame(step);
    };
    requestAnimationFrame(step);
  }

  onStart(clientX) {
    this.isDragging = true;
    this.didDragMove = false;
    this.startX = clientX;
    this.lastX = clientX;
    this.lastTime = performance.now();
    this.velocityX = 0;
    this.startProgress = this.progress;
  }

  onMove(clientX) {
    if (!this.isDragging) return;
    if (Math.abs(clientX - this.startX) > 10) {
      this.didDragMove = true;
    }

    const now = performance.now();
    const dt = Math.max(now - this.lastTime, 1);
    this.velocityX = (clientX - this.lastX) / dt;
    this.lastX = clientX;
    this.lastTime = now;

    const width = this.viewport.clientWidth || 360;
    const sensitivity = 1.6;
    const delta = -((clientX - this.startX) / width) * sensitivity;
    this.progress = FlipPrismController.clamp(
      this.startProgress + delta, 0, this.pages.length - 1
    );
    this.layout();
  }

  onEnd() {
    if (!this.isDragging) return;
    this.isDragging = false;

    const moved = this.progress - this.startProgress;
    const baseIndex = Math.round(this.startProgress);
    const maxPage = this.pages.length - 1;

    if (this.velocityX < -0.25 || moved > 0.18) {
      this.targetIndex = FlipPrismController.clamp(baseIndex + 1, 0, maxPage);
    } else if (this.velocityX > 0.25 || moved < -0.18) {
      this.targetIndex = FlipPrismController.clamp(baseIndex - 1, 0, maxPage);
    } else {
      this.targetIndex = FlipPrismController.clamp(Math.round(this.progress), 0, maxPage);
    }

    setTimeout(() => { this.didDragMove = false; }, 50);
  }

  bindEvents() {
    this.viewport.addEventListener(
      "touchstart",
      (e) => {
        if (e.touches.length > 0) this.onStart(e.touches[0].clientX);
      },
      { passive: true }
    );

    this.viewport.addEventListener(
      "touchmove",
      (e) => {
        e.preventDefault();
        if (e.touches.length > 0) this.onMove(e.touches[0].clientX);
      },
      { passive: false }
    );

    this.viewport.addEventListener("touchend", () => this.onEnd());
    this.viewport.addEventListener("touchcancel", () => this.onEnd());

    this.viewport.addEventListener("mousedown", (e) => this.onStart(e.clientX));
    window.addEventListener("mousemove", (e) => this.onMove(e.clientX));
    window.addEventListener("mouseup", () => this.onEnd());
    window.addEventListener("resize", () => this.layout());
  }
}

const DEFAULT_PAGES = [
  {
    name: "Главная",
    apps: [
      { label: "Камера", icon: "📷", color: "#ef4444", packageName: "com.android.camera2" },
      { label: "Галерея", icon: "🖼️", color: "#f59e0b", packageName: "com.google.android.apps.photos" },
      { label: "Карты", icon: "🗺️", color: "#10b981", packageName: "com.google.android.apps.maps" },
      { label: "Музыка", icon: "🎵", color: "#ec4899", packageName: "" },
      { label: "Заметки", icon: "📝", color: "#eab308", packageName: "" },
      { label: "Настройки", icon: "⚙️", color: "#64748b", packageName: "com.android.settings" },
      { label: "Браузер", icon: "🌐", color: "#3b82f6", packageName: "com.android.chrome" },
      { label: "Почта", icon: "✉️", color: "#06b6d4", packageName: "com.google.android.gm" },
      { label: "Часы", icon: "⏰", color: "#8b5cf6", packageName: "com.android.deskclock" }
    ]
  },
  {
    name: "Игры и 3D",
    apps: [
      { label: "Neon Tap", icon: "🔮", color: "#a855f7", packageName: "" },
      { label: "Arena 3v3", icon: "⚔️", color: "#f43f5e", packageName: "" },
      { label: "Trellis", icon: "🧊", color: "#38bdf8", packageName: "" },
      { label: "Shaders", icon: "✨", color: "#f97316", packageName: "" },
      { label: "Rigs", icon: "🦴", color: "#22c55e", packageName: "" },
      { label: "Build CI", icon: "🛠️", color: "#6366f1", packageName: "" },
      { label: "Git", icon: "🌿", color: "#14b8a6", packageName: "" },
      { label: "FPS Test", icon: "📊", color: "#eab308", packageName: "" },
      { label: "Assets", icon: "📦", color: "#d946ef", packageName: "" }
    ]
  },
  {
    name: "Утилиты",
    apps: [
      { label: "Файлы", icon: "📁", color: "#0ea5e9", packageName: "com.android.documentsui" },
      { label: "Таймер", icon: "⏱️", color: "#f59e0b", packageName: "" },
      { label: "Траты", icon: "💳", color: "#10b981", packageName: "" },
      { label: "Bluetooth", icon: "🔵", color: "#2563eb", packageName: "" },
      { label: "Сканер", icon: "🔍", color: "#84cc16", packageName: "" },
      { label: "Кальк", icon: "🧮", color: "#6b7280", packageName: "com.android.calculator2" },
      { label: "VPN", icon: "🛡️", color: "#14b8a6", packageName: "" },
      { label: "Архив", icon: "🗜️", color: "#a855f7", packageName: "" },
      { label: "Фонарик", icon: "🔦", color: "#fbbf24", packageName: "" }
    ]
  },
  {
    name: "Медиа",
    apps: [
      { label: "Видео", icon: "🎬", color: "#e11d48", packageName: "" },
      { label: "Подкасты", icon: "🎙️", color: "#9333ea", packageName: "" },
      { label: "Книги", icon: "📚", color: "#d97706", packageName: "" },
      { label: "Радио", icon: "📻", color: "#0284c7", packageName: "" },
      { label: "Фото", icon: "🌅", color: "#f97316", packageName: "" },
      { label: "Диктофон", icon: "🎤", color: "#dc2626", packageName: "" },
      { label: "Плейлист", icon: "🎧", color: "#db2777", packageName: "" },
      { label: "Скрины", icon: "📱", color: "#4f46e5", packageName: "" },
      { label: "Избранное", icon: "⭐", color: "#eab308", packageName: "" }
    ]
  }
];

function applyStoredTheme() {
  try {
    if (!window.AndroidBridge || typeof window.AndroidBridge.getAppliedTheme !== "function") {
      return;
    }
    const themeJson = window.AndroidBridge.getAppliedTheme();
    if (!themeJson) return;

    const theme = JSON.parse(themeJson);
    const root = document.documentElement;
    if (theme && theme.colors) {
      root.style.setProperty("--bg", theme.colors.bg || "#090b10");
      root.style.setProperty("--accent", theme.colors.accent || "#38bdf8");
      root.style.setProperty("--text", theme.colors.text || "#f9fafb");
      root.style.setProperty("--card", theme.colors.card || "rgba(56, 189, 248, 0.15)");
    }
  } catch (e) {
    console.error("applyStoredTheme error:", e);
  }
}

document.addEventListener("DOMContentLoaded", () => {
  console.log("DOMContentLoaded, initializing launcher...");
  try {
    applyStoredTheme();

    const controller = new FlipPrismController({
      viewport: document.getElementById("viewport"),
      prism: document.getElementById("prism"),
      pageDots: document.getElementById("pageDots"),
      parallaxArt: document.getElementById("parallaxArt"),
      pages: DEFAULT_PAGES,
      onLaunchApp: ({ packageName, label }) => {
        if (window.AndroidBridge && typeof window.AndroidBridge.launchApp === "function") {
          window.AndroidBridge.launchApp(packageName || "", label || "");
        } else {
          console.log("Запуск в браузере/ПК:", { packageName, label });
        }
      }
    });

    const themesBtn = document.getElementById("themesBtn");
    if (themesBtn) {
      themesBtn.addEventListener("click", () => {
        if (window.AndroidBridge && window.AndroidBridge.openThemes) {
          window.AndroidBridge.openThemes();
        }
      });
    }

    window.LauncherAPI = {
      setPages(customPages) {
        if (!Array.isArray(customPages) || customPages.length === 0) return;

        const pages = customPages.slice(0, 4);
        while (pages.length < 4) {
          pages.push({ name: "", apps: [] });
        }

        controller.pages = pages;
        controller.parallax.totalPages = pages.length;

        controller.dots = new PageDotsController(
          document.getElementById("pageDots"),
          pages.length,
          (idx) => { controller.targetIndex = idx; }
        );

        controller.faces = controller.renderFaces();
        controller.progress = 0;
        controller.targetIndex = 0;
        controller.layout();
      }
    };

    console.log("Launcher initialized successfully");
  } catch (e) {
    console.error("Launcher init error:", e);
  }
});