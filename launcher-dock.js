(function (global) {
  "use strict";

  if (global.LauncherDock) return;
  const Core = global.LauncherCore;
  if (!Core) return;

  const { BasePreview, normalizeDock, store } = Core;
  const DOCK_MAX_SLOTS = Core.DOCK_SLOTS || 5;

  class DockController {
    constructor() {
      this.delegationBound = false;
      store.on("dock:change", () => this.render());
    }

    ensureDelegation(dockEl) {
      if (!dockEl || this.delegationBound) return;
      this.delegationBound = true;
      dockEl.addEventListener("click", (e) => {
        const item = e.target.closest(".dock-item");
        if (!item || !dockEl.contains(item) || !BasePreview.canLaunch()) return;
        if (global.AndroidBridge && global.AndroidBridge.launchApp) {
          global.AndroidBridge.launchApp(item.dataset.package || "", item.dataset.label || "");
        }
      });
    }

    render() {
      const dockEl = document.getElementById("dock");
      if (!dockEl) return;
      this.ensureDelegation(dockEl);
      store.dock = normalizeDock(store.dock).slice(0, DOCK_MAX_SLOTS);
      dockEl.classList.add("visible");
      dockEl.innerHTML = store.dock.map((app, idx) => {
        if (!app || app.__empty) {
          return `<div class="dock-slot is-empty" data-dock-idx="${idx}" data-empty="1"></div>`;
        }
        return `
          <div class="dock-slot dock-item" data-package="${app.packageName || ""}" data-label="${app.label || ""}" data-dock-idx="${idx}">
            <div class="dock-icon" style="background:${app.color || "var(--card)"}">
              ${app.iconBase64 ? `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label || ""}" />` : (app.icon || (app.label || "?").charAt(0).toUpperCase())}
            </div>
            <span class="dock-label">${app.label || ""}</span>
          </div>
        `;
      }).join("");
    }
  }

  const dockCtrl = new DockController();
  global.LauncherDock = {
    maxSlots: DOCK_MAX_SLOTS,
    render: () => dockCtrl.render(),
    resetDelegation: () => { dockCtrl.delegationBound = false; }
  };
})(window);
