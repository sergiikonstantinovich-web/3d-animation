(function (global) {
  "use strict";

  if (global.LauncherDock) return;

  const { BasePreview, normalizeDock, compactDockForSave } = global.LauncherCore;

  let dockSlots = normalizeDock([]);
  let delegationBound = false;

  function persistDock(pages) {
    const bridge = global.AndroidBridge;
    if (!bridge) return;
    if (Array.isArray(pages) && typeof bridge.savePages === "function") {
      try { bridge.savePages(JSON.stringify(pages)); } catch (_) {}
    }
    if (typeof bridge.saveDockApps === "function") {
      try { bridge.saveDockApps(JSON.stringify(compactDockForSave(dockSlots))); } catch (_) {}
    }
  }

  function ensureDelegation(dockEl) {
    if (!dockEl || delegationBound) return;
    delegationBound = true;
    dockEl.addEventListener("click", (e) => {
      const item = e.target.closest(".dock-item");
      if (!item || !dockEl.contains(item) || !BasePreview.canLaunch()) return;
      if (global.AndroidBridge && global.AndroidBridge.launchApp) {
        global.AndroidBridge.launchApp(item.dataset.package || "", item.dataset.label || "");
      }
    });
  }

  function render() {
    const dockEl = document.getElementById("dock");
    if (!dockEl) return;
    ensureDelegation(dockEl);

    dockSlots = normalizeDock(dockSlots);
    dockEl.classList.add("visible");
    dockEl.innerHTML = dockSlots.map((app, idx) => {
      if (!app || app.__empty) {
        return `<div class="dock-slot is-empty" data-dock-idx="${idx}" data-empty="1"></div>`;
      }
      return `
        <div class="dock-slot dock-item" data-package="${app.packageName || ""}" data-label="${app.label || ""}" data-dock-idx="${idx}">
          <div class="dock-icon" style="background:${app.color || "var(--card)"}">
            ${app.iconBase64
              ? `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label || ""}" />`
              : (app.icon || (app.label || "?").charAt(0).toUpperCase())}
          </div>
          <span class="dock-label">${app.label || ""}</span>
        </div>
      `;
    }).join("");
  }

  function getSlots() {
    dockSlots = normalizeDock(dockSlots);
    return dockSlots;
  }

  function setSlots(nextDock, resetDelegation = false) {
    dockSlots = normalizeDock(nextDock);
    if (resetDelegation) delegationBound = false;
    render();
  }

  function hydrateFromBridge() {
    const bridge = global.AndroidBridge;
    if (!bridge || typeof bridge.getDockApps !== "function") return;
    try {
      const raw = bridge.getDockApps();
      if (!raw) return;
      const parsed = typeof raw === "string" ? JSON.parse(raw) : raw;
      if (Array.isArray(parsed)) dockSlots = normalizeDock(parsed);
    } catch (_) {}
  }

  global.LauncherDock = {
    getSlots,
    setSlots,
    render,
    persistDock,
    hydrateFromBridge
  };
})(window);
