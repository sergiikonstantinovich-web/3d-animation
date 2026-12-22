// ==================== РЕНДЕР КАРТОЧКИ ====================
class ThemeCardRenderer {
  static getPagesCount() {
    const pages = globalThis.DEFAULT_PAGES;
    return Array.isArray(pages) ? pages.length : 4;
  }

  static dotsHtml(count) {
    return Array.from({ length: count })
      .map((_, i) => `<span class="${i === 0 ? "active" : ""}"></span>`)
      .join("");
  }

  static miniGrid(accent, bg) {
    return Array.from({ length: 9 })
      .map(() => `<span style="background:${bg};border:1px solid ${accent}55"></span>`)
      .join("");
  }

  static cubePreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#38bdf8";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(56,189,248,0.15)";
    const pagesCount = this.getPagesCount();

    return `
      <div class="theme-preview theme-preview-cube" style="background:${gradient}">
        <div class="cube-preview-stage">
          <div class="cube-preview-face face-front" style="background:${cardBg};border-color:${accent}">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}33`)}</div>
          </div>
          <div class="cube-preview-face face-right" style="background:${cardBg};border-color:${accent}88">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}22`)}</div>
          </div>
        </div>
        <div class="ribbon-preview-dots">
          ${this.dotsHtml(pagesCount)}
        </div>
      </div>
    `;
  }

  static depthPreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#00f0ff";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(0,240,255,0.12)";
    const pagesCount = this.getPagesCount();

    return `
      <div class="theme-preview theme-preview-depth" style="background:${gradient}">
        <div class="depth-preview-stage">
          <div class="depth-preview-layer layer-back" style="background:${cardBg};border-color:${accent}33">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}22`)}</div>
          </div>
          <div class="depth-preview-layer layer-mid" style="background:${cardBg};border-color:${accent}66">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}44`)}</div>
          </div>
          <div class="depth-preview-layer layer-front" style="background:${cardBg};border-color:${accent}">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}88`)}</div>
          </div>
        </div>
        <div class="ribbon-preview-dots">
          ${this.dotsHtml(pagesCount)}
        </div>
      </div>
    `;
  }

  static platformsPreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#ff7a45";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(255,122,69,0.15)";
    const pagesCount = this.getPagesCount();

    return `
      <div class="theme-preview theme-preview-platforms" style="background:${gradient}">
        <div class="platforms-preview-stage">
          <div class="platforms-preview-layer layer-back" style="background:${cardBg};border-color:${accent}33">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}22`)}</div>
          </div>
          <div class="platforms-preview-layer layer-mid" style="background:${cardBg};border-color:${accent}66">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}44`)}</div>
          </div>
          <div class="platforms-preview-layer layer-front" style="background:${cardBg};border-color:${accent}">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}88`)}</div>
          </div>
        </div>
        <div class="ribbon-preview-dots">
          ${this.dotsHtml(pagesCount)}
        </div>
      </div>
    `;
  }

  static stackPreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#10b981";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(16,185,129,0.15)";
    const pagesCount = this.getPagesCount();

    return `
      <div class="theme-preview theme-preview-stack" style="background:${gradient}">
        <div class="stack-preview-stack">
          <div class="stack-preview-layer layer-3" style="background:${cardBg};border-color:${accent}33"></div>
          <div class="stack-preview-layer layer-2" style="background:${cardBg};border-color:${accent}66"></div>
          <div class="stack-preview-layer layer-1" style="background:${cardBg};border-color:${accent}">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}88`)}</div>
          </div>
        </div>
        <div class="ribbon-preview-dots">
          ${this.dotsHtml(pagesCount)}
        </div>
      </div>
    `;
  }

  static arcPreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#8b5cf6";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(139,92,246,0.15)";
    const pagesCount = this.getPagesCount();

    return `
      <div class="theme-preview theme-preview-arc" style="background:${gradient}">
        <div class="arc-preview-stage">
          <div class="arc-preview-layer layer-left" style="background:${cardBg};border-color:${accent}55">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}33`)}</div>
          </div>
          <div class="arc-preview-layer layer-center" style="background:${cardBg};border-color:${accent}">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}88`)}</div>
          </div>
          <div class="arc-preview-layer layer-right" style="background:${cardBg};border-color:${accent}55">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}33`)}</div>
          </div>
        </div>
        <div class="ribbon-preview-dots">
          ${this.dotsHtml(pagesCount)}
        </div>
      </div>
    `;
  }

  static flipPreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#0ea5e9";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(14,165,233,0.15)";
    const pagesCount = this.getPagesCount();

    return `
      <div class="theme-preview theme-preview-flip" style="background:${gradient}">
        <div class="flip-preview-stage">
          <div class="flip-preview-layer layer-back" style="background:${cardBg};border-color:${accent}55">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}33`)}</div>
          </div>
          <div class="flip-preview-layer layer-front" style="background:${cardBg};border-color:${accent}">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}88`)}</div>
          </div>
        </div>
        <div class="ribbon-preview-dots">
          ${this.dotsHtml(pagesCount)}
        </div>
      </div>
    `;
  }

  static zoomPreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#e11d48";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(225,29,72,0.15)";
    const pagesCount = this.getPagesCount();

    return `
      <div class="theme-preview theme-preview-zoom" style="background:${gradient}">
        <div class="zoom-preview-stage">
          <div class="zoom-preview-layer layer-small" style="background:${cardBg};border-color:${accent}55">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}33`)}</div>
          </div>
          <div class="zoom-preview-layer layer-big" style="background:${cardBg};border-color:${accent}">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}88`)}</div>
          </div>
        </div>
        <div class="ribbon-preview-dots">
          ${this.dotsHtml(pagesCount)}
        </div>
      </div>
    `;
  }

  static fanPreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#f59e0b";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(245,158,11,0.15)";
    const pagesCount = this.getPagesCount();

    return `
      <div class="theme-preview theme-preview-fan" style="background:${gradient}">
        <div class="fan-preview-stage">
          <div class="fan-preview-layer layer-left" style="background:${cardBg};border-color:${accent}55">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}33`)}</div>
          </div>
          <div class="fan-preview-layer layer-center" style="background:${cardBg};border-color:${accent}">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}88`)}</div>
          </div>
          <div class="fan-preview-layer layer-right" style="background:${cardBg};border-color:${accent}55">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}33`)}</div>
          </div>
        </div>
        <div class="ribbon-preview-dots">
          ${this.dotsHtml(pagesCount)}
        </div>
      </div>
    `;
  }

  static genericPreview(theme) {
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

  static render(theme) {
    const type = theme.previewType || "cube";
    if (type === "depth") return this.depthPreview(theme);
    if (type === "platforms") return this.platformsPreview(theme);
    if (type === "stack") return this.stackPreview(theme);
    if (type === "arc") return this.arcPreview(theme);
    if (type === "flip") return this.flipPreview(theme);
    if (type === "zoom") return this.zoomPreview(theme);
    if (type === "fan") return this.fanPreview(theme);
    if (type === "generic") return this.genericPreview(theme);
    return this.cubePreview(theme);
  }
}

// ==================== ЭКРАН ТЕМ ====================
class ThemesScreen {
  constructor() {
    this.themes = [];
    this.currentId = "cube3d";
    this.activePreview = null;

    this.grid = document.getElementById("themesGrid");
    this.fsPreview = document.getElementById("fullscreenPreview");
    this.backBtn = document.getElementById("backBtn");
    this.fsThemeName = document.getElementById("fsThemeName");
    this.applyBtn = document.getElementById("applyBtn");

    this.backBtn.addEventListener("click", () => this.closeFullscreen());

    if (this.applyBtn) {
      this.applyBtn.addEventListener("click", () => {
        const theme = this.themes.find((t) => t.id === this.currentId);
        if (!theme) {
          console.warn("Тема не выбрана");
          return;
        }

        this.showConfirmDialog(
          `Применить тему «${theme.name}» к рабочему столу?`,
          () => {
            this.applyTheme(theme);
            console.log("Тема применена:", theme.id);
          }
        );
      });
    }

    this.load();
  }

  showConfirmDialog(message, onConfirm) {
    const overlay = document.createElement("div");
    overlay.className = "confirm-overlay";
    overlay.innerHTML = `
      <div class="confirm-dialog">
        <div class="confirm-text">${message}</div>
        <div class="confirm-buttons">
          <button class="confirm-btn confirm-cancel">Отмена</button>
          <button class="confirm-btn confirm-ok">Применить</button>
        </div>
      </div>
    `;
    document.body.appendChild(overlay);

    const close = () => overlay.remove();

    overlay.querySelector(".confirm-cancel").addEventListener("click", close);
    overlay.querySelector(".confirm-ok").addEventListener("click", () => {
      close();
      onConfirm();
    });
    overlay.addEventListener("click", (e) => {
      if (e.target === overlay) close();
    });
  }

  loadThemesJson() {
    return new Promise((resolve, reject) => {
      const xhr = new XMLHttpRequest();
      xhr.open("GET", "themes.json", true);
      xhr.onreadystatechange = () => {
        if (xhr.readyState === 4) {
          if (xhr.status === 200 || xhr.status === 0) {
            try {
              resolve(JSON.parse(xhr.responseText));
            } catch (e) {
              reject(e);
            }
          } else {
            reject(new Error("HTTP " + xhr.status));
          }
        }
      };
      xhr.onerror = () => reject(new Error("XHR error"));
      xhr.send();
    });
  }

  async load() {
    try {
      this.themes = await this.loadThemesJson();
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

  render() {
    this.grid.innerHTML = "";

    this.themes.forEach((theme) => {
      const card = document.createElement("div");
      card.className = "theme-card";
      if (theme.id === this.currentId) card.classList.add("selected");

      const previewHtml = ThemeCardRenderer.render(theme);

      card.innerHTML = `
        ${previewHtml}
        <div class="theme-name">${theme.name}</div>
        <button class="expand-btn" data-expand="${theme.id}">Развернуть</button>
      `;

      card.querySelector(".expand-btn").addEventListener("click", (e) => {
        e.stopPropagation();
        this.openFullscreen(theme, card);
      });

      card.addEventListener("click", () => {
        this.currentId = theme.id;
        this.render();
      });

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

  openFullscreen(theme, card) {
    const rect = card.getBoundingClientRect();
    const vw = window.innerWidth;
    const vh = window.innerHeight;
    const cx = rect.left + rect.width / 2;
    const cy = rect.top + rect.height / 2;
    const scaleX = rect.width / vw;
    const scaleY = rect.height / vh;
    const startScale = Math.max(scaleX, scaleY);
    const dx = cx - vw / 2;
    const dy = cy - vh / 2;

    const type = theme.previewType || "cube";

    if (this.activePreview) {
      this.activePreview.stop();
      this.activePreview = null;
    }

    const fsViewport = document.getElementById("fsViewport");
    const fsPageDots = document.getElementById("fsPageDots");
    fsViewport.innerHTML = "";
    fsPageDots.innerHTML = "";
    fsViewport.style.background = "";

    let viewportClass, dotsClass;

    if (type === "depth") {
      viewportClass = "depth-viewport";
      dotsClass = "depth-page-dots";
    } else if (type === "platforms") {
      viewportClass = "platforms-viewport";
      dotsClass = "platforms-page-dots";
    } else if (type === "stack") {
      viewportClass = "stack-viewport";
      dotsClass = "stack-page-dots";
    } else if (type === "arc") {
      viewportClass = "arc-viewport";
      dotsClass = "arc-page-dots";
    } else if (type === "flip") {
      viewportClass = "flip-viewport";
      dotsClass = "flip-page-dots";
    } else if (type === "zoom") {
      viewportClass = "zoom-viewport";
      dotsClass = "zoom-page-dots";
    } else if (type === "fan") {
      viewportClass = "fan-viewport";
      dotsClass = "fan-page-dots";
    } else {
      viewportClass = "fs-viewport";
      dotsClass = "fs-page-dots";
    }

    fsViewport.className = viewportClass;
    fsPageDots.className = dotsClass;

    this.fsPreview.hidden = false;
    this.fsPreview.classList.remove("open");
    this.fsThemeName.textContent = theme.name;

    this.fsPreview.style.transition = "none";
    this.fsPreview.style.transformOrigin = "50% 50%";
    this.fsPreview.style.transform = `translate(${dx}px, ${dy}px) scale(${startScale})`;
    this.fsPreview.style.borderRadius = "18px";
    this.fsPreview.style.opacity = "0";
    this.fsPreview.style.filter = "blur(6px)";
    void this.fsPreview.offsetWidth;

    this.fsPreview.style.transition =
      "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), " +
      "border-radius 0.6s cubic-bezier(0.22, 1, 0.36, 1), " +
      "opacity 0.35s ease, filter 0.45s ease";

    requestAnimationFrame(() => {
      this.fsPreview.style.transform = "translate(0px, 0px) scale(1)";
      this.fsPreview.style.borderRadius = "0px";
      this.fsPreview.style.opacity = "1";
      this.fsPreview.style.filter = "blur(0px)";
      this.fsPreview.classList.add("open");
    });

    const scan = document.createElement("div");
    scan.className = "fs-scan play";
    document.body.appendChild(scan);
    const pulse = document.createElement("div");
    pulse.className = "fs-pulse play";
    document.body.appendChild(pulse);
    setTimeout(() => { scan.remove(); pulse.remove(); }, 600);

    const createCtrl = globalThis.createAnimationController || window.IndexPreviewEngine?.createPreview;
    if (typeof createCtrl === "function") {
      this.activePreview = createCtrl(type, {
        viewport: fsViewport,
        pageDots: fsPageDots,
        theme
      });
      this.activePreview.start();
    }

    document.body.classList.add("fs-open");
  }

  closeFullscreen() {
    if (this.activePreview) {
      this.activePreview.stop();
      this.activePreview = null;
    }

    const fsViewport = document.getElementById("fsViewport");
    const fsPageDots = document.getElementById("fsPageDots");
    if (fsViewport) {
      fsViewport.innerHTML = "";
      fsViewport.style.background = "";
    }
    if (fsPageDots) fsPageDots.innerHTML = "";

    this.fsPreview.style.transition =
      "transform 0.42s cubic-bezier(0.4, 0, 0.2, 1), " +
      "opacity 0.35s ease, filter 0.35s ease, border-radius 0.42s ease";

    this.fsPreview.style.transform = "scale(0.85)";
    this.fsPreview.style.opacity = "0";
    this.fsPreview.style.filter = "blur(10px)";

    this.fsPreview.classList.remove("open");
    document.body.classList.remove("fs-open");

    setTimeout(() => {
      this.fsPreview.hidden = true;
      this.fsPreview.style.transform = "";
      this.fsPreview.style.opacity = "";
      this.fsPreview.style.filter = "";
      this.fsPreview.style.borderRadius = "";
      this.fsPreview.style.transition = "";
    }, 440);
  }
}

document.addEventListener("DOMContentLoaded", () => new ThemesScreen());
