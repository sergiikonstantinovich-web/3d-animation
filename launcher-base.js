(function (global) {
  "use strict";

  if (global.__launcherBaseLoaded) return;
  global.__launcherBaseLoaded = true;

  const u = global.__launcherStateUtils;
  if (!u) return;

  // ==================== БАЗОВЫЙ КЛАСС СВАЙПОВ И РЕНДЕРА ====================
  class BasePreview {
    constructor({ viewport, pageDots, pages, onLaunchApp, onOpenFolder }) {
      this.viewport = viewport;
      this.pageDots = pageDots;
      this.pages = u.normalizePages(pages);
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

    static clamp(v, min, max) { return Math.max(min, Math.min(max, v)); }
    static canLaunch() { return !u.isClickSuppressed(); }

    renderIcon(app) {
      if (!app || app.__empty) return "";
      if (u.isFolderItem(app)) {
        const thumbs = (app.apps || []).slice(0, 4).map((sub) => {
          if (sub && sub.iconBase64) {
            return `<img src="data:image/png;base64,${sub.iconBase64}" alt="${sub.label || ""}" />`;
          }
          return `<span>${(sub && (sub.icon || (sub.label || "?").charAt(0))) || ""}</span>`;
        }).join("");
        return `<div class="folder-mini-grid">${thumbs}</div>`;
      }
      if (app.iconBase64) return `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label || ""}" />`;
      if (app.icon) return app.icon;
      return (app.label || "?").charAt(0).toUpperCase();
    }

    renderAppItem(prefix, app, pageIdx, slotIdx) {
      if (!app || app.__empty) {
        return `<div class="${prefix}-app-item is-empty" data-empty="1" data-page="${pageIdx}" data-slot="${slotIdx}"></div>`;
      }
      const isFolder = u.isFolderItem(app);
      const bg = app.color || (isFolder ? "rgba(255,255,255,0.14)" : "var(--card)");
      return `
        <div class="${prefix}-app-item${isFolder ? " is-folder" : ""}"
             data-package="${app.packageName || ""}" data-folder-id="${app.id || ""}"
             data-label="${app.label || app.title || ""}" data-page="${pageIdx}" data-slot="${slotIdx}">
          <div class="${prefix}-app-icon" style="background:${bg}">${this.renderIcon(app)}</div>
          <span class="${prefix}-app-name">${app.label || app.title || ""}</span>
        </div>
      `;
    }

    setPages(pages, keepIndex = true) {
      this.pages = u.normalizePages(pages);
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
      const safeIdx = BasePreview.clamp(Number(initialIndex) || 0, 0, Math.max(0, (this.pages?.length || 1) - 1));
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
      if (this._rafId) { cancelAnimationFrame(this._rafId); this._rafId = null; }
      this.unbindEvents();
    }

    resetGesture() {
      this.isDragging = false;
      this.swipeLocked = false;
      this.velocityX = 0;
      this.targetIndex = BasePreview.clamp(Math.round(this.progress), 0, Math.max(0, this.pages.length - 1));
    }

    bindEvents() {
      this.unbindEvents();
      this._bound.start = (x, y) => {
        if (u.isDnDActive() || this.pages.length <= 1) return;
        this.startX = x; this.startY = y; this.swipeLocked = false; this.isDragging = false;
        this.lastX = x; this.lastTime = performance.now(); this.velocityX = 0; this.startProgress = this.progress;
      };
      this._bound.move = (x, y) => {
        if (u.isDnDActive()) { this.resetGesture(); return; }
        const dx = x - this.startX, dy = y - this.startY;
        if (!this.swipeLocked) {
          if (Math.hypot(dx, dy) < 12) return;
          if (Math.abs(dx) > Math.abs(dy) * 1.35) { this.swipeLocked = true; this.isDragging = true; } else return;
        }
        if (!this.isDragging) return;
        const now = performance.now();
        this.velocityX = (x - this.lastX) / Math.max(now - this.lastTime, 1);
        this.lastX = x; this.lastTime = now;
        const delta = -(dx / (this.viewport.clientWidth || 360)) * this.sensitivity;
        this.progress = BasePreview.clamp(this.startProgress + delta, 0, Math.max(0, this.pages.length - 1));
        this.layout();
      };
      this._bound.end = () => {
        const wasDragging = this.isDragging;
        this.isDragging = false; this.swipeLocked = false;
        if (!wasDragging) return;
        const max = Math.max(0, this.pages.length - 1);
        if (u.isDnDActive()) { this.targetIndex = BasePreview.clamp(Math.round(this.progress), 0, max); return; }
        const moved = this.progress - this.startProgress;
        const baseIndex = Math.round(this.startProgress);
        if (this.velocityX < -0.25 || moved > 0.18) this.targetIndex = BasePreview.clamp(baseIndex + 1, 0, max);
        else if (this.velocityX > 0.25 || moved < -0.18) this.targetIndex = BasePreview.clamp(baseIndex - 1, 0, max);
        else this.targetIndex = BasePreview.clamp(Math.round(this.progress), 0, max);
      };
      this._bound.onTouchStart = (e) => { if (!u.isDnDActive() && e.touches?.length === 1) this._bound.start(e.touches[0].clientX, e.touches[0].clientY); };
      this._bound.onTouchMove = (e) => {
        if (u.isDnDActive()) { this.resetGesture(); return; }
        if (e.touches?.length === 1) {
          this._bound.move(e.touches[0].clientX, e.touches[0].clientY);
          if (this.isDragging && e.cancelable) e.preventDefault();
        }
      };
      this._bound.onMouseDown = (e) => { if (e.button === 0 && !u.isDnDActive()) this._bound.start(e.clientX, e.clientY); };
      this._bound.onMouseMove = (e) => {
        if (u.isDnDActive()) { this.resetGesture(); return; }
        if (this.swipeLocked || this.isDragging) this._bound.move(e.clientX, e.clientY);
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
      if (u.isDnDActive()) { this.isDragging = false; this.swipeLocked = false; }
      else if (!this.isDragging) {
        this.progress += (this.targetIndex - this.progress) * 0.11;
        if (Math.abs(this.targetIndex - this.progress) < 0.001) this.progress = this.targetIndex;
      }
      this.layout();
      this._rafId = requestAnimationFrame(() => this.loop());
    }

    render() {}
    layout() {}
  }

  global.LauncherBasePreview = BasePreview;
})(window);
