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
      ? `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label}" />`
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
    this.type = "cube";
  }

  setPages(pages) {
    if (!Array.isArray(pages) || pages.length === 0) return;

    // 🔥 Без slice(0, 4) — теперь 6 страниц
    this.pages = pages;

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

  setTheme(theme) {
    this.theme = theme || {};
    this.type = (theme && theme.previewType) || "cube";

    if (this.pages.length > 0) {
      this.setPages(this.pages);
    }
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
  let timer = null;
  let triggered = false;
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

  viewport.addEventListener("touchstart", (e) => {
    if (e.touches.length === 0) return;
    if (isOnIcon(e.target)) return;

    triggered = false;
    startX = e.touches[0].clientX;
    startY = e.touches[0].clientY;

    timer = setTimeout(() => {
      triggered = true;
      if (window.AndroidBridge && typeof window.AndroidBridge.openThemes === "function") {
        window.AndroidBridge.openThemes();
      } else {
        console.log("Долгий тап — открыть темы (браузер)");
      }
    }, LONG_PRESS_MS);
  }, { passive: true });

  viewport.addEventListener("touchmove", (e) => {
    if (e.touches.length === 0) return;
    const dx = Math.abs(e.touches[0].clientX - startX);
    const dy = Math.abs(e.touches[0].clientY - startY);
    if (dx > MOVE_THRESHOLD || dy > MOVE_THRESHOLD) {
      clearTimeout(timer);
    }
  }, { passive: true });

  viewport.addEventListener("touchend", () => {
    clearTimeout(timer);
  }, { passive: true });

  viewport.addEventListener("touchcancel", () => {
    clearTimeout(timer);
  }, { passive: true });

  // Для мыши (десктоп / отладка)
  viewport.addEventListener("mousedown", (e) => {
    if (isOnIcon(e.target)) return;
    triggered = false;
    startX = e.clientX;
    startY = e.clientY;

    timer = setTimeout(() => {
      triggered = true;
      if (window.AndroidBridge && typeof window.AndroidBridge.openThemes === "function") {
        window.AndroidBridge.openThemes();
      } else {
        console.log("Долгий тап (мышь) — открыть темы");
      }
    }, LONG_PRESS_MS);
  });

  viewport.addEventListener("mousemove", (e) => {
    const dx = Math.abs(e.clientX - startX);
    const dy = Math.abs(e.clientY - startY);
    if (dx > MOVE_THRESHOLD || dy > MOVE_THRESHOLD) {
      clearTimeout(timer);
    }
  });

  viewport.addEventListener("mouseup", () => {
    clearTimeout(timer);
  });
}

// ==================== ЗАПУСК ====================
document.addEventListener("DOMContentLoaded", () => {
  console.log("DOMContentLoaded, initializing launcher...");

  try {
    const theme = getAppliedTheme();
    applyStoredTheme(theme);

    const type = (theme && theme.previewType) || "cube";

    const viewport = document.getElementById("viewport");
    const pageDots = document.getElementById("pageDots");

    // 🔥 Класс real-launcher — сетка 6×4 только на рабочем столе
    if (viewport) {
      viewport.classList.add("real-launcher");
    }

    const launcher = new LauncherController({
      viewport: viewport,
      pageDots: pageDots,
      theme: theme,
      onLaunchApp: ({ packageName, label }) => {
        if (window.AndroidBridge && typeof window.AndroidBridge.launchApp === "function") {
          window.AndroidBridge.launchApp(packageName || "", label || "");
        } else {
          console.log("Запуск в браузере/ПК:", { packageName, label });
        }
      }
    });

    launcher.type = type;
    launcher.setPages(DEFAULT_PAGES);

    // Долгий тап по фону → темы
    setupLongPressForThemes(viewport);

    // Пустой dock при старте
    renderDock([]);

    window.LauncherAPI = {
      setPages(customPages) {
        if (!Array.isArray(customPages) || customPages.length === 0) return;
        launcher.setPages(customPages);
      },
      setTheme(customTheme) {
        if (!customTheme) return;
        launcher.setTheme(customTheme);
        applyStoredTheme(customTheme);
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

    console.log("Launcher initialized successfully, type:", type);
  } catch (e) {
    console.error("Launcher init error:", e);
  }
});