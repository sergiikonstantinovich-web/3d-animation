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

// ==================== ОБЁРТКА ДЛЯ РАБОЧЕГО СТОЛА ====================
class LauncherController {
  constructor({ viewport, pageDots, theme, onLaunchApp }) {
    this.viewport = viewport;
    this.pageDots = pageDots;
    this.theme = theme || {};
    this.onLaunchApp = onLaunchApp;

    this.pages = [];
    this.inner = null; // контроллер из animations.js
    this.type = "cube";
  }

  setPages(pages) {
    if (!Array.isArray(pages) || pages.length === 0) return;

    const normalized = pages.slice(0, 4);
    while (normalized.length < 4) {
      normalized.push({ name: "", apps: [] });
    }

    this.pages = normalized;

    // Создаём/пересоздаём внутренний контроллер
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

// ==================== ЗАПУСК ====================
document.addEventListener("DOMContentLoaded", () => {
  console.log("DOMContentLoaded, initializing launcher...");

  try {
    const theme = getAppliedTheme();
    applyStoredTheme(theme);

    const type = (theme && theme.previewType) || "cube";

    const viewport = document.getElementById("viewport");
    const pageDots = document.getElementById("pageDots");

    // Убираем лишние элементы из HTML (parallax-art, art-vignette, prism) —
    // контроллеры из animations.js сами создают нужную структуру
    // Но если они есть — не мешает, контроллер перезапишет viewport.innerHTML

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

    window.LauncherAPI = {
      setPages(customPages) {
        if (!Array.isArray(customPages) || customPages.length === 0) return;
        launcher.setPages(customPages);
      },
      setTheme(customTheme) {
        if (!customTheme) return;
        launcher.setTheme(customTheme);
        applyStoredTheme(customTheme);
      }
    };

    console.log("Launcher initialized successfully, type:", type);
  } catch (e) {
    console.error("Launcher init error:", e);
  }
});