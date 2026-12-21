// ==================== ПРИМЕНЕНИЕ ТЕМЫ (ЦВЕТА) ====================
function getAppliedTheme() {
  try {
    if (!window.AndroidBridge || typeof window.AndroidBridge.getAppliedTheme !== "function") {
      return null;
    }
    const json = window.AndroidBridge.getAppliedTheme();
    if (!json) return null;
    const parsed = JSON.parse(json);
    return typeof parsed === "string" ? JSON.parse(parsed) : parsed;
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

// ==================== СЕТКА И DOCK ====================
const DOCK_MAX = 5;
const GRID_COLS = 4;
const GRID_ROWS = 6;
const GRID_SLOTS = GRID_COLS * GRID_ROWS; // 24

function getItemKey(item) {
  if (!item || item.__placeholder) return "";
  if (item.isFolder) return `folder:${item.id}`;
  return `app:${item.packageName || ""}::${item.label || ""}`;
}

function deduplicateList(list) {
  if (!Array.isArray(list)) return false;
  const seen = new Set();
  let changed = false;
  for (let i = 0; i < list.length; i++) {
    const item = list[i];
    if (!item || item.__placeholder) continue;
    const key = getItemKey(item);
    if (!key) continue;
    if (seen.has(key)) {
      list[i] = null;
      changed = true;
    } else {
      seen.add(key);
    }
  }
  return changed;
}

function pickDefaultDock(apps) {
  if (!Array.isArray(apps) || apps.length === 0) return [];

  const matchers = [
    (pkg, label) =>
      /dialer|phone|telecom|call|звон|телефон/i.test(pkg) || /звон|телефон/i.test(label),
    (pkg, label) =>
      /mms|messaging|sms|messages|сообщ|смс/i.test(pkg) || /смс|сообщ/i.test(label),
    (pkg, label) =>
      /camera|камер/i.test(pkg) || /камер/i.test(label)
  ];

  const picked = [];
  const used = new Set();

  for (const match of matchers) {
    const found = apps.find((a, idx) => {
      if (!a || used.has(idx)) return false;
      const key = getItemKey(a);
      if (picked.some((p) => getItemKey(p) === key)) return false;
      const pkg = String(a?.packageName || "");
      const lbl = String(a?.label || "");
      return match(pkg, lbl);
    });
    if (found) {
      const idx = apps.indexOf(found);
      used.add(idx);
      picked.push(found);
    }
  }

  if (picked.length > 0) return picked.slice(0, 3);
  return apps.filter(Boolean).slice(0, 3);
}

function renderDock(apps) {
  const dock = document.getElementById("dock");
  if (!dock) return;

  dock.innerHTML = "";

  const seen = new Set();
  const cleanList = [];
  for (const app of Array.isArray(apps) ? apps : []) {
    if (!app || app.__placeholder) continue;
    const key = getItemKey(app);
    if (key && seen.has(key)) continue;
    if (key) seen.add(key);
    cleanList.push(app);
    if (cleanList.length >= DOCK_MAX) break;
  }

  if (cleanList.length === 0) {
    dock.classList.remove("visible");
    return;
  }

  dock.style.display = "flex";
  dock.style.flexDirection = "row";
  dock.style.alignItems = "center";
  dock.style.justifyContent = "center";
  dock.style.transform = "none";

  cleanList.forEach((app, idx) => {
    const item = document.createElement("div");
    item.className = "dock-item";
    item.dataset.dndZone = "dock";
    item.dataset.dndIndex = String(idx);

    const iconInner = app.isFolder
      ? `<div class="folder-mini-grid">${(app.children || []).slice(0, 4).map((c) =>
          c && c.iconBase64
            ? `<img src="data:image/png;base64,${c.iconBase64}" alt="" />`
            : `<span>${(c && c.icon) || "•"}</span>`
        ).join("")}</div>`
      : (app.iconBase64
          ? `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label || ""}" />`
          : (app.icon || "📱"));

    item.innerHTML = `
      <div class="dock-icon" style="background:${app.color || "var(--card)"}">
        ${iconInner}
      </div>
      <span class="dock-name">${app.label || ""}</span>
    `;

    item.addEventListener("click", (e) => {
      e.stopPropagation();
      if (window.__launcherDragging || (window.__launcherDnD && window.__launcherDnD.suppressClick)) return;
      if (app.isFolder) {
        window.__launcherDnD?.openFolder(app.id);
        return;
      }
      if (window.AndroidBridge && typeof window.AndroidBridge.launchApp === "function") {
        window.AndroidBridge.launchApp(app.packageName || "", app.label || "");
      } else {
        console.log("Запуск (dock):", app);
      }
    });

    dock.appendChild(item);
  });

  dock.classList.add("visible");
  window.__launcherDnD?.decorateDock();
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

    const renderPages = this.pages.map((page) => ({
      ...(page && typeof page === "object" ? page : {}),
      apps: Array.isArray(page?.apps) ? page.apps.filter(Boolean) : []
    }));

    if (typeof createAnimationController !== "function") return;

    try {
      this.inner = createAnimationController(this.type, {
        viewport: this.viewport,
        pageDots: this.pageDots,
        pages: renderPages,
        theme: this.theme,
        onLaunchApp: this.onLaunchApp
      });
      this.inner.start();
    } catch (e) {
      console.error("Animation rebuild error:", e);
    }

    requestAnimationFrame(() => {
      window.__launcherDnD?.decorateGrid();
      window.__launcherDnD?.decorateDock();
    });
  }

  setPages(pages) {
    if (!Array.isArray(pages) || pages.length === 0) return;
    this.pages = pages.map((page) => ({
      ...(page && typeof page === "object" ? page : {}),
      apps: Array.isArray(page?.apps) ? page.apps.slice() : []
    }));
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

// ==================== DRAG-AND-DROP И ПАПКИ ====================
function initLauncherDnD(getState, onStateChange) {
  const LONG_PRESS_MS = 340;
  const FOLDER_HOVER_MS = 1100;
  const FOLDER_HOVER_MOVE_PX = 14;
  const MODAL_CLOSE_MS = 240;

  let drag = null;
  let folderHoverTimer = null;
  let folderCloseTimer = null;
  let activeFolderId = null;
  let suppressClick = false;
  let suppressTimer = null;
  let slotPreviewEl = null;
  let dotsObserver = null;

  window.__launcherDragging = false;

  const api = {
    get suppressClick() {
      return suppressClick;
    },
    openFolder,
    closeFolder,
    decorateGrid,
    decorateDock,
    observePages
  };
  window.__launcherDnD = api;

  function ensureSlotPreview() {
    if (slotPreviewEl) return slotPreviewEl;
    slotPreviewEl = document.createElement("div");
    slotPreviewEl.className = "dnd-slot-preview";
    slotPreviewEl.style.pointerEvents = "none";
    document.body.appendChild(slotPreviewEl);
    return slotPreviewEl;
  }

  function updateSlotPreview(rect, visible) {
    const el = ensureSlotPreview();
    if (!visible || !rect) {
      el.classList.remove("visible");
      return;
    }
    el.style.left = `${rect.left}px`;
    el.style.top = `${rect.top}px`;
    el.style.width = `${rect.width}px`;
    el.style.height = `${rect.height}px`;
    el.classList.add("visible");
  }

  function findFolderById(id) {
    const st = getState();
    for (const p of st.pages || []) {
      const f = (p?.apps || []).find((a) => a && a.isFolder && a.id === id);
      if (f) return f;
    }
    for (const a of st.dock || []) {
      if (a && a.isFolder && a.id === id) return a;
    }
    return null;
  }

  function countFolders(st) {
    let total = 0;
    for (const p of st.pages || []) {
      for (const a of p?.apps || []) {
        if (a && a.isFolder) total++;
      }
    }
    for (const a of st.dock || []) {
      if (a && a.isFolder) total++;
    }
    return total;
  }

  function normalizeFolderList(list) {
    let changed = false;
    for (let i = 0; i < list.length; i++) {
      const item = list[i];
      if (!item || !item.isFolder) continue;
      const children = Array.isArray(item.children) ? item.children.filter(Boolean) : [];
      if (children.length === 0) {
        list[i] = null;
        changed = true;
      } else if (children.length === 1) {
        list[i] = children[0];
        changed = true;
      } else {
        item.children = children;
      }
    }
    return changed;
  }

  function cleanupEmptyFolders() {
    const st = getState();
    let changed = false;

    (st.pages || []).forEach((p) => {
      if (!p || !Array.isArray(p.apps)) return;
      if (normalizeFolderList(p.apps)) changed = true;
      if (deduplicateList(p.apps)) changed = true;
    });

    st.dock = Array.isArray(st.dock) ? st.dock : [];
    if (normalizeFolderList(st.dock)) changed = true;
    if (deduplicateList(st.dock)) changed = true;
    st.dock = st.dock.filter(Boolean).slice(0, DOCK_MAX);

    if (countFolders(st) === 0 && st.folderCounter !== 1) {
      st.folderCounter = 1;
      changed = true;
    }

    const activeFolder = activeFolderId ? findFolderById(activeFolderId) : null;
    if (activeFolderId && (!activeFolder || !activeFolder.isFolder)) {
      closeFolder();
    }
    return changed;
  }

  function removeAt(loc) {
    const st = getState();
    if (!loc) return null;
    let removed = null;
    if (loc.zone === "dock") {
      removed = st.dock[loc.index] || null;
      st.dock.splice(loc.index, 1);
    } else if (loc.zone === "page") {
      const apps = st.pages[loc.pageIndex]?.apps;
      if (apps) {
        removed = apps[loc.index] || null;
        apps[loc.index] = null;
      }
    } else if (loc.zone === "folder") {
      const folder = findFolderById(loc.folderId);
      removed = folder?.children?.splice(loc.index, 1)[0] || null;
      cleanupEmptyFolders();
    }
    return removed;
  }

  function clearSourceOpacity() {
    document.querySelectorAll(".dnd-source-dragging").forEach((el) => {
      el.classList.remove("dnd-source-dragging");
      el.style.opacity = "";
    });
  }

  function ensureModal() {
    let modal = document.getElementById("folderModal");
    if (modal) return modal;

    modal = document.createElement("div");
    modal.id = "folderModal";
    modal.className = "folder-modal hidden";
    modal.innerHTML = `
      <div class="folder-backdrop"></div>
      <div class="folder-card">
        <input class="folder-title-input" type="text" maxlength="24" />
        <div class="folder-grid"></div>
        <button class="folder-add-btn" type="button">+ Добавить</button>
      </div>
    `;
    document.body.appendChild(modal);

    modal.querySelector(".folder-backdrop").addEventListener("click", closeFolder);
    modal.querySelector(".folder-title-input").addEventListener("change", (e) => {
      const folder = findFolderById(activeFolderId);
      if (folder && folder.isFolder) {
        folder.label = e.target.value.trim() || folder.label;
        onStateChange(false);
      }
    });
    modal.querySelector(".folder-add-btn").addEventListener("click", () => openPicker(activeFolderId));
    return modal;
  }

  function openFolder(folderId) {
    if (!folderId) return;
    const folder = findFolderById(folderId);
    if (!folder || !folder.isFolder) return;

    activeFolderId = folderId;
    clearTimeout(folderCloseTimer);
    folderCloseTimer = null;

    const modal = ensureModal();
    renderFolderModal();

    modal.classList.add("hidden");
    modal.classList.remove("closing");
    void modal.offsetWidth;
    requestAnimationFrame(() => {
      modal.classList.remove("hidden");
      modal.classList.add("open");
    });
  }

  function closeFolder() {
    activeFolderId = null;
    const modal = ensureModal();
    modal.classList.remove("open");
    modal.classList.add("closing");

    clearTimeout(folderCloseTimer);
    folderCloseTimer = setTimeout(() => {
      modal.classList.remove("closing");
      modal.classList.add("hidden");
    }, MODAL_CLOSE_MS);
  }

  function renderFolderModal() {
    const folder = findFolderById(activeFolderId);
    const modal = ensureModal();
    if (!folder || !folder.isFolder || !Array.isArray(folder.children) || folder.children.length === 0) {
      cleanupEmptyFolders();
      return closeFolder();
    }

    modal.querySelector(".folder-title-input").value = folder.label || "Папка";
    const grid = modal.querySelector(".folder-grid");
    grid.innerHTML = "";

    folder.children.forEach((app, idx) => {
      if (!app) return;
      const el = document.createElement("div");
      el.className = "folder-item";
      el.style.animationDelay = `${Math.min(idx * 35, 210)}ms`;
      el.innerHTML = `
        <div class="folder-icon">${app.iconBase64 ? `<img src="data:image/png;base64,${app.iconBase64}" alt="" />` : (app.icon || "📱")}</div>
        <span>${app.label || ""}</span>
      `;
      el.addEventListener("click", (e) => {
        e.stopPropagation();
        if (suppressClick || window.__launcherDragging) return;
        closeFolder();
        if (window.AndroidBridge && typeof window.AndroidBridge.launchApp === "function") {
          window.AndroidBridge.launchApp(app.packageName || "", app.label || "");
        }
      });
      attachPress(el, app, { zone: "folder", folderId: folder.id, index: idx });
      grid.appendChild(el);
    });
  }

  function openPicker(folderId) {
    const st = getState();
    const folder = findFolderById(folderId);
    if (!folder || !folder.isFolder) return;

    document.getElementById("folderPicker")?.remove();
    const picker = document.createElement("div");
    picker.id = "folderPicker";
    picker.className = "folder-picker";
    picker.innerHTML = `
      <div class="folder-picker-card">
        <div class="folder-picker-head">
          <span>Добавить в «${folder.label}»</span>
          <button type="button" class="picker-close">✕</button>
        </div>
        <div class="folder-picker-list"></div>
      </div>
    `;
    const list = picker.querySelector(".folder-picker-list");

    (st.pages || []).forEach((p, pi) => {
      (p?.apps || []).forEach((a, ai) => {
        if (!a || a.isFolder) return;
        const row = document.createElement("button");
        row.type = "button";
        row.className = "picker-row";
        row.textContent = a.label || a.packageName;
        row.onclick = () => {
          folder.children = folder.children || [];
          const exists = folder.children.some((c) => getItemKey(c) === getItemKey(a));
          if (!exists) folder.children.push(a);
          removeAt({ zone: "page", pageIndex: pi, index: ai });
          cleanupEmptyFolders();
          onStateChange(true);
          renderFolderModal();
          picker.remove();
        };
        list.appendChild(row);
      });
    });

    picker.querySelector(".picker-close").onclick = () => picker.remove();
    document.body.appendChild(picker);
  }

  function currentPageIndex() {
    const dots = Array.from(
      document.querySelectorAll("#pageDots > span, .fs-page-dots .fs-dot, .depth-page-dots .depth-dot")
    );
    const idx = dots.findIndex((d) => d.classList.contains("active"));
    return idx >= 0 ? idx : 0;
  }

  function buildFolderThumbHtml(item) {
    if (!item.isFolder) {
      return item.iconBase64
        ? `<img src="data:image/png;base64,${item.iconBase64}" alt="" />`
        : `<span>${item.icon || "📱"}</span>`;
    }
    const thumbs = (item.children || []).slice(0, 4).map((c) =>
      c && c.iconBase64 ? `<img src="data:image/png;base64,${c.iconBase64}" alt="" />` : `<span>${(c && c.icon) || "•"}</span>`
    );
    return `<div class="folder-mini-grid">${thumbs.join("")}</div>`;
  }

  function isOutsideFolderCard(x, y) {
    const modal = document.getElementById("folderModal");
    if (!modal || modal.classList.contains("hidden")) return false;
    const card = modal.querySelector(".folder-card");
    if (!card) return false;
    const r = card.getBoundingClientRect();
    return x < r.left - 12 || x > r.right + 12 || y < r.top - 12 || y > r.bottom + 12;
  }

  function getGridSlotCell(x, y) {
    const viewport = document.getElementById("viewport");
    if (!viewport) return { index: 0, rect: null };
    const grid = viewport.querySelector(
      ".fs-app-grid, .depth-grid, .platforms-grid, .stack-grid, .arc-grid, .flip-grid, .zoom-grid, .fan-grid"
    );
    const rect = (grid || viewport).getBoundingClientRect();
    const relX = Math.max(0, Math.min(rect.width - 1, x - rect.left));
    const relY = Math.max(0, Math.min(rect.height - 1, y - rect.top));
    const col = Math.min(GRID_COLS - 1, Math.floor((relX / Math.max(rect.width, 1)) * GRID_COLS));
    const row = Math.min(GRID_ROWS - 1, Math.floor((relY / Math.max(rect.height, 1)) * GRID_ROWS));
    const cellW = rect.width / GRID_COLS;
    const cellH = rect.height / GRID_ROWS;
    const index = row * GRID_COLS + col;
    return {
      index,
      rect: {
        left: rect.left + col * cellW + 4,
        top: rect.top + row * cellH + 4,
        width: Math.max(40, cellW - 8),
        height: Math.max(40, cellH - 8)
      }
    };
  }

  function resolveDropTarget(x, y) {
    const dockEl = document.getElementById("dock");
    if (dockEl && dockEl.classList.contains("visible")) {
      const rect = dockEl.getBoundingClientRect();
      if (x >= rect.left - 8 && x <= rect.right + 8 && y >= rect.top - 18 && y <= rect.bottom + 14) {
        const dockItems = Array.from(dockEl.querySelectorAll(".dock-item"));
        let idx = dockItems.length;
        let previewRect = rect;
        for (let i = 0; i < dockItems.length; i++) {
          const r = dockItems[i].getBoundingClientRect();
          if (x >= r.left - 6 && x <= r.right + 6) {
            idx = i;
            previewRect = r;
            break;
          }
        }
        return {
          zone: "dock",
          index: Math.min(idx, DOCK_MAX - 1),
          pageIndex: currentPageIndex(),
          previewRect
        };
      }
    }

    const pageIdx = currentPageIndex();
    const cell = getGridSlotCell(x, y);
    const hitEl = document.elementFromPoint(x, y);
    const tile = hitEl?.closest?.("[data-dnd-zone='page']");
    if (tile) {
      const idx = Number(tile.dataset.dndIndex);
      return {
        zone: "page",
        index: Number.isFinite(idx) ? idx : cell.index,
        pageIndex: Number(tile.dataset.pageIndex || pageIdx),
        hasTile: true,
        previewRect: tile.getBoundingClientRect()
      };
    }

    const viewport = document.getElementById("viewport");
    if (viewport && hitEl && viewport.contains(hitEl)) {
      return {
        zone: "page",
        index: cell.index,
        pageIndex: pageIdx,
        hasTile: false,
        previewRect: cell.rect
      };
    }
    return null;
  }

  function startDrag(item, loc, x, y, sourceEl) {
    if (!item) return;
    window.__launcherDragging = true;
    clearSourceOpacity();
    if (sourceEl) {
      sourceEl.classList.add("dnd-source-dragging");
      sourceEl.style.opacity = "0.42";
    }

    const ghost = document.createElement("div");
    ghost.className = "dnd-ghost";
    ghost.innerHTML = buildFolderThumbHtml(item);
    ghost.style.transform = `translate3d(${x}px, ${y}px, 0) translate(-50%, -50%) scale(0.92)`;
    ghost.style.opacity = "0";
    document.body.appendChild(ghost);
    requestAnimationFrame(() => {
      ghost.style.opacity = "0.85";
      ghost.style.transform = `translate3d(${x}px, ${y}px, 0) translate(-50%, -50%) scale(1.12)`;
    });
    drag = {
      item,
      loc,
      ghost,
      x,
      y,
      target: null,
      hoverKey: null,
      hoverAnchorX: x,
      hoverAnchorY: y,
      sourceEl,
      extractedFromFolder: false
    };
  }

  function mergeIntoFolder(pageIndex, targetIndex) {
    const st = getState();
    if (!drag || drag.item.isFolder || drag.extractedFromFolder) return;
    const page = st.pages[pageIndex];
    const target = page?.apps?.[targetIndex];
    if (!target) return;

    const existingChildren = target.isFolder ? (target.children || []) : [target];
    const mergedChildren = [...existingChildren];
    if (!mergedChildren.some((c) => getItemKey(c) === getItemKey(drag.item))) {
      mergedChildren.push(drag.item);
    }

    const folder = target.isFolder
      ? { ...target, children: mergedChildren }
      : {
          id: `folder_${Date.now()}`,
          isFolder: true,
          label: `Папка ${st.folderCounter++}`,
          color: "rgba(255,255,255,0.14)",
          children: mergedChildren
        };

    removeAt(drag.loc);
    page.apps[targetIndex] = folder;

    cleanupEmptyFolders();
    cleanupDrag();
    onStateChange(true);
    openFolder(folder.id);
  }

  function resetFolderHover() {
    clearTimeout(folderHoverTimer);
    folderHoverTimer = null;
    if (drag) drag.hoverKey = null;
  }

  function moveDrag(x, y) {
    if (!drag) return;
    window.__launcherDragging = true;
    drag.x = x;
    drag.y = y;
    drag.ghost.style.transform = `translate3d(${x}px, ${y}px, 0) translate(-50%, -50%) scale(1.12)`;

    if (drag.loc.zone === "folder" && isOutsideFolderCard(x, y)) {
      drag.extractedFromFolder = true;
      const modal = document.getElementById("folderModal");
      if (modal) {
        modal.classList.remove("open");
        modal.classList.add("hidden");
      }
      activeFolderId = null;
    }

    document.querySelectorAll(".dnd-drop-target").forEach((el) => el.classList.remove("dnd-drop-target"));
    const target = resolveDropTarget(x, y);
    drag.target = target;

    if (!target) {
      updateSlotPreview(null, false);
      resetFolderHover();
      return;
    }

    if (target.zone === "dock") {
      updateSlotPreview(target.previewRect, true);
      resetFolderHover();
      return;
    }

    updateSlotPreview(target.previewRect, true);
    const pageEl = document.querySelector(
      `[data-dnd-zone='page'][data-page-index='${target.pageIndex}'][data-dnd-index='${target.index}']`
    );
    pageEl?.classList.add("dnd-drop-target");

    if (drag.extractedFromFolder) {
      resetFolderHover();
      return;
    }

    const curTarget = getState().pages[target.pageIndex]?.apps?.[target.index];
    const isSelf =
      drag.loc.zone === "page" &&
      drag.loc.pageIndex === target.pageIndex &&
      drag.loc.index === target.index;

    const hoverKey = `${target.pageIndex}:${target.index}`;
    if (!drag.item.isFolder && !isSelf && curTarget && target.hasTile) {
      if (drag.hoverKey !== hoverKey) {
        resetFolderHover();
        drag.hoverKey = hoverKey;
        drag.hoverAnchorX = x;
        drag.hoverAnchorY = y;
        folderHoverTimer = setTimeout(() => {
          if (!drag || drag.hoverKey !== hoverKey || drag.extractedFromFolder) return;
          const dist = Math.hypot(drag.x - drag.hoverAnchorX, drag.y - drag.hoverAnchorY);
          if (dist > FOLDER_HOVER_MOVE_PX) return;
          const latest = getState().pages[target.pageIndex]?.apps?.[target.index];
          if (latest) mergeIntoFolder(target.pageIndex, target.index);
        }, FOLDER_HOVER_MS);
      }
    } else {
      resetFolderHover();
    }
  }

  function removeExistingKeyFromDock(dock, key, excludeIndex = -1) {
    if (!key) return;
    for (let i = dock.length - 1; i >= 0; i--) {
      if (i === excludeIndex) continue;
      if (getItemKey(dock[i]) === key) {
        dock.splice(i, 1);
      }
    }
  }

  function endDrag() {
    if (!drag) return;
    const st = getState();
    const target = drag.target || resolveDropTarget(drag.x, drag.y);
    let stateChanged = false;

    if (target) {
      if (target.zone === "dock") {
        const movedItem = removeAt(drag.loc) || drag.item;
        const movedKey = getItemKey(movedItem);
        removeExistingKeyFromDock(st.dock, movedKey);
        const insertIdx = Math.min(target.index, st.dock.length);
        if (st.dock.length >= DOCK_MAX) {
          const displaced = st.dock.splice(DOCK_MAX - 1, 1)[0];
          const curPage = st.pages[currentPageIndex()];
          if (curPage && displaced) {
            curPage.apps = curPage.apps || [];
            const freeIdx = curPage.apps.findIndex((a) => !a);
            if (freeIdx >= 0) curPage.apps[freeIdx] = displaced;
            else curPage.apps.push(displaced);
          }
        }
        st.dock.splice(insertIdx, 0, movedItem);
        stateChanged = true;
      } else if (target.zone === "page") {
        const page = st.pages[target.pageIndex];
        if (page) {
          page.apps = page.apps || [];
          const existing = page.apps[target.index];

          if (existing && existing.isFolder && drag.item.isFolder) {
            const movedItem = removeAt(drag.loc) || drag.item;
            const freeIdx = page.apps.findIndex((a) => !a);
            if (freeIdx >= 0) page.apps[freeIdx] = movedItem;
            else page.apps.push(movedItem);
          } else if (existing && existing.isFolder && !drag.item.isFolder && !drag.extractedFromFolder) {
            const movedItem = removeAt(drag.loc) || drag.item;
            existing.children = existing.children || [];
            if (!existing.children.some((c) => getItemKey(c) === getItemKey(movedItem))) {
              existing.children.push(movedItem);
            }
          } else {
            const movedItem = removeAt(drag.loc) || drag.item;
            const slot = Math.max(0, Math.min(GRID_SLOTS - 1, target.index));
            const prevAtSlot = page.apps[slot];
            page.apps[slot] = movedItem;
            if (prevAtSlot && !prevAtSlot.__placeholder) {
              if (drag.loc.zone === "page" && drag.loc.pageIndex === target.pageIndex && !page.apps[drag.loc.index]) {
                page.apps[drag.loc.index] = prevAtSlot;
              } else {
                const freeIdx = page.apps.findIndex((a) => !a);
                if (freeIdx >= 0) page.apps[freeIdx] = prevAtSlot;
                else page.apps.push(prevAtSlot);
              }
            }
          }
          stateChanged = true;
        }
      }
    } else if (drag.loc.zone === "folder") {
      const movedItem = removeAt(drag.loc) || drag.item;
      const curPage = st.pages[currentPageIndex()];
      if (curPage && movedItem) {
        curPage.apps = curPage.apps || [];
        const freeIdx = curPage.apps.findIndex((a) => !a);
        if (freeIdx >= 0) curPage.apps[freeIdx] = movedItem;
        else curPage.apps.push(movedItem);
        closeFolder();
        stateChanged = true;
      }
    }

    if (cleanupEmptyFolders()) stateChanged = true;
    if (stateChanged) onStateChange(true);

    cleanupDrag();
  }

  function cleanupDrag() {
    resetFolderHover();
    window.__launcherDragging = false;
    clearSourceOpacity();
    updateSlotPreview(null, false);
    document.querySelectorAll(".dnd-drop-target").forEach((el) => el.classList.remove("dnd-drop-target"));

    const ghost = drag?.ghost;
    if (ghost) {
      ghost.style.opacity = "0";
      ghost.style.transform = `${ghost.style.transform} scale(0.85)`;
      setTimeout(() => ghost.remove(), 180);
    }
    drag = null;

    clearTimeout(suppressTimer);
    suppressTimer = setTimeout(() => {
      suppressClick = false;
    }, 220);
  }

  function attachPress(el, item, loc) {
    if (el.__dndBound) {
      el.__dndItem = item;
      el.__dndLoc = loc;
      return;
    }
    el.__dndBound = true;
    el.__dndItem = item;
    el.__dndLoc = loc;

    let timer = null;
    let sx = 0;
    let sy = 0;
    let active = false;

    el.addEventListener("touchstart", (e) => {
      if (!el.__dndItem) return;
      if (!e.touches || e.touches.length === 0) return;
      const t = e.touches[0];
      sx = t.clientX;
      sy = t.clientY;
      active = false;
      clearTimeout(timer);
      timer = setTimeout(() => {
        active = true;
        suppressClick = true;
        window.__launcherDragging = true;
        startDrag(el.__dndItem, el.__dndLoc, sx, sy, el);
      }, LONG_PRESS_MS);
    }, { passive: true });

    el.addEventListener("touchmove", (e) => {
      if (!e.touches || e.touches.length === 0) return;
      const t = e.touches[0];
      if (!active) {
        if (Math.hypot(t.clientX - sx, t.clientY - sy) > 10) clearTimeout(timer);
        return;
      }
      e.stopPropagation();
      if (e.cancelable) e.preventDefault();
      moveDrag(t.clientX, t.clientY);
    }, { passive: false });

    const finish = (e) => {
      clearTimeout(timer);
      if (active) {
        e?.stopPropagation?.();
        active = false;
        endDrag();
      }
    };
    el.addEventListener("touchend", finish, { passive: true });
    el.addEventListener("touchcancel", finish, { passive: true });
  }

  function decorateGrid() {
    const viewport = document.getElementById("viewport");
    if (!viewport || !viewport.classList.contains("real-launcher")) return;
    const st = getState();
    const pageIdx = currentPageIndex();
    const page = st.pages[pageIdx];
    const items = viewport.querySelectorAll(
      ".fs-app-item, .depth-app-item, .platforms-app-item, .stack-app-item, .arc-app-item, .flip-app-item, .zoom-app-item, .fan-app-item"
    );
    const denseApps = (page?.apps || []).filter(Boolean);
    items.forEach((el, idx) => {
      el.dataset.dndZone = "page";
      el.dataset.pageIndex = String(pageIdx);
      el.dataset.dndIndex = String(idx);
      const app = denseApps[idx];
      if (!app) return;
      if (app.isFolder) {
        const iconBox = el.querySelector("[class$='-app-icon']");
        if (iconBox) {
          iconBox.innerHTML = buildFolderThumbHtml(app);
        }
        if (!el.__folderClickBound) {
          el.__folderClickBound = true;
          el.addEventListener("click", (e) => {
            if (suppressClick || window.__launcherDragging) return;
            const curApp = el.__dndItem;
            if (curApp && curApp.isFolder) {
              e.stopPropagation();
              e.stopImmediatePropagation?.();
              openFolder(curApp.id);
            }
          }, true);
        }
      }
      attachPress(el, app, { zone: "page", pageIndex: pageIdx, index: idx });
    });
  }

  function decorateDock() {
    const st = getState();
    document.querySelectorAll("#dock .dock-item").forEach((el, idx) => {
      const app = st.dock[idx];
      if (app) attachPress(el, app, { zone: "dock", index: idx });
    });
  }

  function observePages() {
    if (dotsObserver) dotsObserver.disconnect();
    const dotsContainer = document.getElementById("pageDots") || document.getElementById("viewport");
    if (!dotsContainer || typeof MutationObserver === "undefined") return;
    dotsObserver = new MutationObserver(() => {
      if (!window.__launcherDragging) {
        requestAnimationFrame(decorateGrid);
      }
    });
    dotsObserver.observe(dotsContainer, {
      subtree: true,
      attributes: true,
      attributeFilter: ["class"],
      childList: true
    });
  }

  return api;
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
    if (window.__launcherDragging) return;
    if (window.AndroidBridge && typeof window.AndroidBridge.openThemes === "function") {
      window.AndroidBridge.openThemes();
    } else {
      console.log("Долгий тап — открыть темы (браузер)");
    }
  };

  viewport.addEventListener("touchstart", (e) => {
    if (window.__launcherDragging || e.touches.length === 0 || isOnIcon(e.target)) return;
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
}

// ==================== ЗАПУСК ====================
document.addEventListener("DOMContentLoaded", () => {
  try {
    const STORAGE_KEY = "flip3d_launcher_state_v1";
    const state = { pages: [], dock: [], folderCounter: 1 };

    const hasExtraApps = (pages) =>
      Array.isArray(pages) &&
      pages.slice(1).some((p) => Array.isArray(p?.apps) && p.apps.some((a) => a && !a.__placeholder));

    const loadSaved = () => {
      try {
        const raw = localStorage.getItem(STORAGE_KEY);
        if (!raw) return false;
        const p = JSON.parse(raw);
        if (!p || typeof p !== "object") return false;
        if (Array.isArray(p.pages) && p.pages.length) {
          state.pages = p.pages.map((pg) => ({
            ...(pg && typeof pg === "object" ? pg : {}),
            apps: Array.isArray(pg?.apps) ? pg.apps.filter((a) => a && typeof a === "object") : []
          }));
          state.dock = Array.isArray(p.dock)
            ? p.dock.slice(0, DOCK_MAX).filter((a) => a && typeof a === "object")
            : [];
          deduplicateList(state.dock);
          state.dock = state.dock.filter(Boolean);
          state.folderCounter = Number(p.folderCounter) || 1;
          return true;
        }
      } catch (_) {}
      return false;
    };

    const saveState = () => {
      try { localStorage.setItem(STORAGE_KEY, JSON.stringify(state)); } catch (_) {}
    };

    const theme = getAppliedTheme();
    applyStoredTheme(theme);

    const viewport = document.getElementById("viewport");
    const pageDots = document.getElementById("pageDots");
    if (viewport) viewport.classList.add("real-launcher");

    const launcher = new LauncherController({
      viewport,
      pageDots,
      theme,
      onLaunchApp: ({ packageName, label }) => {
        if (window.__launcherDragging || (window.__launcherDnD && window.__launcherDnD.suppressClick)) return;
        if (window.AndroidBridge && typeof window.AndroidBridge.launchApp === "function") {
          window.AndroidBridge.launchApp(packageName || "", label || "");
        } else {
          console.log("Запуск в браузере/ПК:", { packageName, label });
        }
      }
    });

    const dnd = initLauncherDnD(
      () => state,
      (rebuild) => {
        saveState();
        if (rebuild) {
          launcher.setPages(state.pages);
          renderDock(state.dock);
        }
      }
    );
    dnd?.observePages();

    let hadSaved = loadSaved();
    let lastAppliedThemeId = theme && theme.id ? String(theme.id) : null;

    if (hadSaved && state.pages.length > 0) {
      launcher.setPages(state.pages);
    } else if (!window.AndroidBridge && typeof DEFAULT_PAGES !== "undefined") {
      state.pages = DEFAULT_PAGES;
      launcher.setPages(state.pages);
    }

    setupLongPressForThemes(viewport);

    if (window.AndroidBridge && typeof window.AndroidBridge.getDockApps === "function") {
      try {
        const nativeDock = JSON.parse(window.AndroidBridge.getDockApps() || "[]");
        if (!hadSaved && Array.isArray(nativeDock)) {
          state.dock = pickDefaultDock(nativeDock);
          saveState();
        }
        renderDock(state.dock);
      } catch (_) {
        renderDock([]);
      }
    } else {
      renderDock([]);
    }

    window.LauncherAPI = {
      setPages(customPages) {
        if (!Array.isArray(customPages) || customPages.length === 0) return;
        if (!hadSaved || state.pages.length === 0 || (!hasExtraApps(state.pages) && hasExtraApps(customPages))) {
          state.pages = customPages;
          saveState();
        } else if (customPages.length > state.pages.length) {
          for (let i = state.pages.length; i < customPages.length; i++) {
            state.pages.push(customPages[i]);
          }
          saveState();
        }
        launcher.setPages(state.pages);
        dnd?.decorateGrid();
        dnd?.observePages();
      },
      setTheme(customTheme) {
        if (!customTheme) return;
        const nextThemeId = customTheme.id != null ? String(customTheme.id) : null;
        const themeChanged =
          nextThemeId !== null &&
          lastAppliedThemeId !== null &&
          nextThemeId !== lastAppliedThemeId;
        if (nextThemeId !== null) {
          lastAppliedThemeId = nextThemeId;
        }
        launcher.setTheme(customTheme);
        if (themeChanged && window.AndroidBridge && typeof window.AndroidBridge.getDockApps === "function") {
          try {
            const nativeDock = JSON.parse(window.AndroidBridge.getDockApps() || "[]");
            if (Array.isArray(nativeDock) && nativeDock.length > 0) {
              state.dock = pickDefaultDock(nativeDock);
              hadSaved = true;
              saveState();
            }
          } catch (_) {}
        }
        if (state.dock.length > 0) {
          renderDock(state.dock);
        }
      },
      setDock(dockApps, forceReset = false) {
        let parsed = dockApps;
        if (typeof dockApps === "string") {
          try { parsed = JSON.parse(dockApps || "[]"); } catch (_) { return; }
        }
        if (!Array.isArray(parsed)) return;
        if (forceReset) {
          state.dock = pickDefaultDock(parsed);
          hadSaved = true;
          saveState();
          renderDock(state.dock);
          return;
        }
        if (hadSaved && state.dock.length > 0) {
          renderDock(state.dock);
          return;
        }
        state.dock = pickDefaultDock(parsed);
        saveState();
        renderDock(state.dock);
      }
    };

    if ((!state.pages || state.pages.length === 0) && typeof DEFAULT_PAGES !== "undefined") {
      state.pages = DEFAULT_PAGES;
      launcher.setPages(state.pages);
    }
  } catch (e) {
    console.error("Launcher init error:", e && e.message, e && e.stack);
  }
});
