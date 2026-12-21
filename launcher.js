// ==================== ПРИМЕНЕНИЕ ТЕМЫ (ЦВЕТА) ====================
function getAppliedTheme() {
  try {
    if (!window.AndroidBridge || typeof window.AndroidBridge.getAppliedTheme !== "function") {
      return null;
    }
    const json = window.AndroidBridge.getAppliedTheme();
    if (!json) return null;
    return JSON.parse(json);
  } catch (e) {
    console.error("getAppliedTheme error:", e);
    return null;
  }
}

function applyStoredTheme(theme) {
  try {
    if (!theme || !theme.colors) return;
    const root = document.documentElement;
    root.style.setProperty("--bg", theme.colors.bg || "#090b10");
    root.style.setProperty("--accent", theme.colors.accent || "#38bdf8");
    root.style.setProperty("--text", theme.colors.text || "#f9fafb");
    root.style.setProperty("--card", theme.colors.card || "rgba(56, 189, 248, 0.15)");
  } catch (e) {
    console.error("applyStoredTheme error:", e);
  }
}

// ==================== DOCK ====================
function renderDock(apps) {
  const dock = document.getElementById("dock");
  if (!dock) return;

  dock.innerHTML = "";

  if (!Array.isArray(apps) || apps.length === 0) {
    dock.classList.remove("visible");
    return;
  }

  apps.slice(0, 5).forEach((app) => {
    const item = document.createElement("div");
    item.className = "dock-item";

    const iconInner = app.iconBase64
      ? `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label || ""}" />`
      : (app.icon || "📱");

    item.innerHTML = `
      <div class="dock-icon" style="background:${app.color || "var(--card)"}">
        ${iconInner}
      </div>
      <span class="dock-name">${app.label || ""}</span>
    `;

    item.addEventListener("click", () => {
      if (window.AndroidBridge && typeof window.AndroidBridge.launchApp === "function") {
        window.AndroidBridge.launchApp(app.packageName || "", app.label || "");
      } else {
        console.log("Запуск (dock):", app);
      }
    });

    dock.appendChild(item);
  });

  dock.classList.add("visible");
}

// ==================== ОБЁРТКА ДЛЯ РАБОЧЕГО СТОЛА ====================
class LauncherController {
  constructor({ viewport, pageDots, theme, onLaunchApp }) {
    this.viewport = viewport;
    this.pageDots = pageDots;
    this.theme = theme || {};
    this.onLaunchApp = onLaunchApp;

    this.pages = [];
    this.inner = null;
    this.type = (theme && theme.previewType) || "cube";
  }

  _rebuild() {
    if (!this.viewport || !Array.isArray(this.pages) || this.pages.length === 0) return;

    if (this.inner) {
      this.inner.stop();
      this.inner = null;
    }

    this.inner = createAnimationController(this.type, {
      viewport: this.viewport,
      pageDots: this.pageDots,
      pages: this.pages,
      theme: this.theme,
      onLaunchApp: this.onLaunchApp
    });

    this.inner.start();
  }

  setPages(pages) {
    if (!Array.isArray(pages) || pages.length === 0) return;
    // Без slice(0, 4) — сохраняем все страницы (6 экранов по 24 иконки)
    this.pages = pages;
    this._rebuild();
  }

  setTheme(theme) {
    this.theme = theme || {};
    this.type = (theme && theme.previewType) || "cube";
    applyStoredTheme(this.theme);
    this._rebuild();
  }

  start() {
    if (this.inner) this.inner.start();
  }

  stop() {
    if (this.inner) this.inner.stop();
  }
}

// ==================== ДОЛГИЙ ТАП ПО ФОНУ (возврат в темы) ====================
function setupLongPressForThemes(viewport) {
  if (!viewport) return;

  let timer = null;
  let startX = 0;
  let startY = 0;
  const LONG_PRESS_MS = 700;
  const MOVE_THRESHOLD = 12;

  const isOnIcon = (target) => {
    if (!target || !target.closest) return false;
    return !!(
      target.closest(".fs-app-item") ||
      target.closest(".depth-app-item") ||
      target.closest(".platforms-app-item") ||
      target.closest(".stack-app-item") ||
      target.closest(".arc-app-item") ||
      target.closest(".flip-app-item") ||
      target.closest(".zoom-app-item") ||
      target.closest(".fan-app-item") ||
      target.closest(".dock-item")
    );
  };

  const openThemesSafe = () => {
    if (window.AndroidBridge && typeof window.AndroidBridge.openThemes === "function") {
      window.AndroidBridge.openThemes();
    } else {
      console.log("Долгий тап — открыть темы (браузер)");
    }
  };

  viewport.addEventListener("touchstart", (e) => {
    if (e.touches.length === 0 || isOnIcon(e.target)) return;
    startX = e.touches[0].clientX;
    startY = e.touches[0].clientY;
    clearTimeout(timer);
    timer = setTimeout(openThemesSafe, LONG_PRESS_MS);
  }, { passive: true });

  viewport.addEventListener("touchmove", (e) => {
    if (e.touches.length === 0) return;
    if (Math.abs(e.touches[0].clientX - startX) > MOVE_THRESHOLD ||
        Math.abs(e.touches[0].clientY - startY) > MOVE_THRESHOLD) {
      clearTimeout(timer);
    }
  }, { passive: true });

  viewport.addEventListener("touchend", () => clearTimeout(timer), { passive: true });
  viewport.addEventListener("touchcancel", () => clearTimeout(timer), { passive: true });

  viewport.addEventListener("mousedown", (e) => {
    if (isOnIcon(e.target)) return;
    startX = e.clientX;
    startY = e.clientY;
    clearTimeout(timer);
    timer = setTimeout(openThemesSafe, LONG_PRESS_MS);
  });

  viewport.addEventListener("mousemove", (e) => {
    if (Math.abs(e.clientX - startX) > MOVE_THRESHOLD ||
        Math.abs(e.clientY - startY) > MOVE_THRESHOLD) {
      clearTimeout(timer);
    }
  });

  viewport.addEventListener("mouseup", () => clearTimeout(timer));
}

// ==================== ЗАПУСК ====================
document.addEventListener("DOMContentLoaded", () => {
  try {
    const theme = getAppliedTheme();
    applyStoredTheme(theme);

    const viewport = document.getElementById("viewport");
    const pageDots = document.getElementById("pageDots");

    if (viewport) {
      viewport.classList.add("real-launcher");
    }

    const launcher = new LauncherController({
      viewport,
      pageDots,
      theme,
      onLaunchApp: ({ packageName, label }) => {
        if (window.AndroidBridge && typeof window.AndroidBridge.launchApp === "function") {
          window.AndroidBridge.launchApp(packageName || "", label || "");
        } else {
          console.log("Запуск в браузере/ПК:", { packageName, label });
        }
      }
    });

    // Стартуем с DEFAULT_PAGES только если мост ещё не готов; иначе ждём setPages из MainActivity
    if (!window.AndroidBridge && typeof DEFAULT_PAGES !== "undefined") {
      launcher.setPages(DEFAULT_PAGES);
    }

    setupLongPressForThemes(viewport);

    // Если мост уже доступен, сразу подтягиваем dock
    if (window.AndroidBridge && typeof window.AndroidBridge.getDockApps === "function") {
      try {
        renderDock(JSON.parse(window.AndroidBridge.getDockApps() || "[]"));
      } catch (e) {
        renderDock([]);
      }
    } else {
      renderDock([]);
    }

    window.LauncherAPI = {
      setPages(customPages) {
        if (!Array.isArray(customPages) || customPages.length === 0) return;
        launcher.setPages(customPages);
      },
      setTheme(customTheme) {
        if (!customTheme) return;
        launcher.setTheme(customTheme);
      },
      setDock(dockApps) {
        if (typeof dockApps === "string") {
          try {
            dockApps = JSON.parse(dockApps);
          } catch (e) {
            console.error("setDock parse error:", e);
            return;
          }
        }
        if (!Array.isArray(dockApps)) return;
        renderDock(dockApps);
      }
    };
  } catch (e) {
    console.error("Launcher init error:", e);
  }
});
