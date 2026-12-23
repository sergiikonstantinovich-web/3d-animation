(function (global) {
  "use strict";

  if (global.__launcherStateCoreLoaded) return;
  global.__launcherStateCoreLoaded = true;

  const DEFAULT_PAGES = [];
  const GRID_COLS = 4;
  const GRID_ROWS = 6;
  const GRID_SIZE = GRID_COLS * GRID_ROWS;
  const DOCK_SIZE = 4;

  const THEME_ALIASES = {
    mint: "stack",
    emerald: "stack",
    "изумруд": "stack",
    zoom: "zoom",
    "приближение": "zoom",
    cube: "cube",
    "куб": "cube",
    depth: "depth",
    platforms: "platforms",
    stack: "stack",
    arc: "arc",
    flip: "flip",
    fan: "fan"
  };

  // ==================== ХЕЛПЕРЫ И НОРМАЛИЗАЦИЯ ====================
  function resolveAnimationType(theme) {
    const raw = String(
      (theme && (theme.animation || theme.type || theme.id)) || "cube"
    )
      .trim()
      .toLowerCase();
    return THEME_ALIASES[raw] || "cube";
  }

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

  function isFolderItem(app) {
    return Boolean(app && (app.type === "folder" || Array.isArray(app.apps)));
  }

  function normalizePages(rawPages) {
    if (!Array.isArray(rawPages)) return [];
    return rawPages.map((page) => {
      const apps = Array.isArray(page && page.apps) ? page.apps.slice(0, GRID_SIZE) : [];
      while (apps.length < GRID_SIZE) apps.push({ __empty: true });
      return Object.assign({}, page, { apps });
    });
  }

  function normalizeDock(rawDock) {
    const list = Array.isArray(rawDock) ? rawDock.slice(0, DOCK_SIZE) : [];
    const slots = [];
    for (let i = 0; i < DOCK_SIZE; i++) {
      const item = list[i];
      slots.push(!item || item.__empty ? { __empty: true } : item);
    }
    return slots;
  }

  function compactDockForSave(dockSlots) {
    return (Array.isArray(dockSlots) ? dockSlots : []).filter((a) => a && !a.__empty);
  }

  function findFirstEmptySlot(pages, preferredPageIdx = 0) {
    if (preferredPageIdx >= 0 && preferredPageIdx < pages.length) {
      const idx = (pages[preferredPageIdx].apps || []).findIndex((a) => !a || a.__empty);
      if (idx !== -1) return { pageIdx: preferredPageIdx, slotIdx: idx };
    }
    for (let p = 0; p < pages.length; p++) {
      const idx = (pages[p].apps || []).findIndex((a) => !a || a.__empty);
      if (idx !== -1) return { pageIdx: p, slotIdx: idx };
    }
    const newPage = { apps: Array.from({ length: GRID_SIZE }, () => ({ __empty: true })) };
    pages.push(newPage);
    return { pageIdx: pages.length - 1, slotIdx: 0 };
  }

  // ==================== ЛОАДЕРЫ И СОБЫТИЯ ====================
  function ensureLoaderStyles() {
    if (document.getElementById("launcher-loader-style")) return;
    const style = document.createElement("style");
    style.id = "launcher-loader-style";
    style.textContent = `
      .launcher-loader {
        position: absolute; inset: 0; display: flex; flex-direction: column;
        align-items: center; justify-content: center; gap: 12px; z-index: 40;
        pointer-events: none; color: var(--text, #f9fafb); font-size: 14px;
        opacity: 1; transition: opacity 0.18s ease;
      }
      .launcher-loader.is-hidden { opacity: 0; }
      .launcher-loader-spinner {
        width: 32px; height: 32px; border-radius: 50%;
        border: 3px solid rgba(255, 255, 255, 0.18);
        border-top-color: var(--accent, #38bdf8);
        animation: launcherSpin 0.8s linear infinite;
      }
      @keyframes launcherSpin { to { transform: rotate(360deg); } }
      body.launcher-dnd-active [class$="-app-item"].is-empty {
        opacity: 0.35; border: 1.5px dashed rgba(56, 189, 248, 0.45); border-radius: 18px;
      }
      body.launcher-dnd-active [class$="-app-item"].is-empty.dnd-drop-target {
        opacity: 1; background: rgba(56, 189, 248, 0.14);
      }
      body.launcher-dnd-active .dock-slot.is-empty {
        border: 1.5px dashed rgba(56, 189, 248, 0.45); background: rgba(56, 189, 248, 0.08);
      }
      .dnd-virtual-slot {
        position: fixed; z-index: 840; pointer-events: none; border-radius: 18px;
        border: 2px dashed var(--accent, #38bdf8); background: rgba(56, 189, 248, 0.14); display: none;
      }
      .dnd-virtual-slot.visible { display: block; }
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
    try { document.dispatchEvent(new CustomEvent("launcher:rendered", { detail })); } catch (_) {}
    if (typeof global.__launcherOnRendered === "function") {
      try { global.__launcherOnRendered(detail); } catch (_) {}
    }
  }

  global.DEFAULT_PAGES = DEFAULT_PAGES;
  global.__launcherStateUtils = {
    GRID_COLS, GRID_ROWS, GRID_SIZE, DOCK_SIZE, THEME_ALIASES,
    resolveAnimationType, isDnDActive, isClickSuppressed, isFolderItem,
    normalizePages, normalizeDock, compactDockForSave, findFirstEmptySlot,
    showLoader, hideLoader, removeStaticBootLoader, emitRendered
  };
})(window);
