(function (global) {
  "use strict";

  if (global.__launcherDockLoaded) return;
  global.__launcherDockLoaded = true;

  let delegationBound = false;

  function ensureDockDelegation(dockEl) {
    if (!dockEl || delegationBound) return;
    delegationBound = true;
    dockEl.addEventListener("click", (e) => {
      const item = e.target.closest(".dock-item");
      if (!item || !dockEl.contains(item)) return;
      const dnd = global.__launcherDnD;
      const suppressed = Boolean(
        global.__launcherDragging || (dnd && (dnd.dragging || dnd.active || dnd.isDragging || dnd.suppressClick))
      );
      if (suppressed) return;
      if (global.AndroidBridge && typeof global.AndroidBridge.launchApp === "function") {
        global.AndroidBridge.launchApp(item.dataset.package || "", item.dataset.label || "");
      }
    });
  }

  function renderDock() {
    const host = global.__launcherHost;
    const dockEl = document.getElementById("dock");
    if (!host || !dockEl) return;
    ensureDockDelegation(dockEl);

    const slots = host.normalizeDock(host.dock);
    host.dock = slots;
    dockEl.classList.add("visible");

    dockEl.innerHTML = slots.map((app, idx) => {
      if (!app || app.__empty) {
        return `<div class="dock-slot is-empty" data-dock-idx="${idx}" data-empty="1"></div>`;
      }
      return `
        <div class="dock-slot dock-item"
             data-package="${app.packageName || ""}"
             data-label="${app.label || ""}"
             data-dock-idx="${idx}">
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

  global.LauncherDock = {
    render: renderDock,
    resetDelegation() {
      delegationBound = false;
    }
  };
})(window);
