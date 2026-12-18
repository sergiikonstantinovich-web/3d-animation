const PREVIEW_ICONS = [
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

class BasePreview {
  constructor({ viewport, pageDots }) {
    this.viewport = viewport;
    this.pageDots = pageDots;
    this.pages = DEFAULT_PAGES;

    this.progress = 0;
    this.targetIndex = 0;
    this.isDragging = false;
    this.startX = 0;
    this.startProgress = 0;
    this.lastX = 0;
    this.lastTime = 0;
    this.velocityX = 0;

    this.running = false;
    this._bound = {};
    this.sensitivity = 1.6;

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

  bindEvents() {
    this._bound.start = (x) => {
      this.isDragging = true;
      this.startX = x;
      this.lastX = x;
      this.lastTime = performance.now();
      this.velocityX = 0;
      this.startProgress = this.progress;
    };

    this._bound.move = (x) => {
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

    this.viewport.addEventListener("touchstart", (e) => {
      if (e.touches.length > 0) this._bound.start(e.touches[0].clientX);
    }, { passive: true });

    this.viewport.addEventListener("touchmove", (e) => {
      e.preventDefault();
      if (e.touches.length > 0) this._bound.move(e.touches[0].clientX);
    }, { passive: false });

    this.viewport.addEventListener("touchend", () => this._bound.end());
    this.viewport.addEventListener("touchcancel", () => this._bound.end());

    this.viewport.addEventListener("mousedown", (e) => this._bound.start(e.clientX));
    window.addEventListener("mousemove", (e) => this._bound.move(e.clientX));
    window.addEventListener("mouseup", () => this._bound.end());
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

  render() {}
  layout() {}
}