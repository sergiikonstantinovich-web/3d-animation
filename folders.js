(function (global) {
  "use strict";

  if (global.__launcherFoldersLoaded) return;
  global.__launcherFoldersLoaded = true;

  function getFolderByCtx(host, ctx) {
    if (!ctx) return null;
    const page = host.pages[ctx.pageIdx];
    const item = page && page.apps && page.apps[ctx.slotIdx];
    return host.isFolderItem(item) ? item : null;
  }

  function ensureFolderModal() {
    const host = global.__launcherHost;
    let modal = document.getElementById("launcherFolderModal");
    if (modal || !host) return modal;

    modal = document.createElement("div");
    modal.id = "launcherFolderModal";
    modal.className = "folder-modal hidden";
    modal.innerHTML = `
      <div class="folder-backdrop"></div>
      <div class="folder-card">
        <input class="folder-title-input" type="text" maxlength="24" />
        <div class="folder-grid"></div>
        <button type="button" class="folder-add-btn">+ Добавить</button>
      </div>
    `;
    document.body.appendChild(modal);

    modal.querySelector(".folder-backdrop").addEventListener("click", closeFolderModal);
    modal.querySelector(".folder-title-input").addEventListener("change", (e) => {
      const folder = getFolderByCtx(host, host.openFolderCtx);
      if (!folder) return;
      folder.title = e.target.value.trim() || folder.label || "Папка";
      folder.label = folder.title;
      host.persistState();
      host.mountController(false, true);
    });
    modal.querySelector(".folder-add-btn").addEventListener("click", openAppPickerForFolder);
    return modal;
  }

  function collapseSingleAppFolder(pageIdx, slotIdx) {
    const host = global.__launcherHost;
    if (!host) return;
    const page = host.pages[pageIdx];
    const folder = page && page.apps && page.apps[slotIdx];
    if (!host.isFolderItem(folder)) return;
    if (folder.apps.length <= 1) {
      page.apps[slotIdx] = folder.apps[0] || { __empty: true };
      closeFolderModal();
    }
  }

  function openFolderModal(folder, pageIdx, slotIdx) {
    const host = global.__launcherHost;
    if (!host) return;
    host.openFolderCtx = { pageIdx, slotIdx };
    const modal = ensureFolderModal();
    const titleInput = modal.querySelector(".folder-title-input");
    const grid = modal.querySelector(".folder-grid");
    titleInput.value = folder.title || folder.label || "Папка";

    grid.innerHTML = (folder.apps || []).map((app, i) => `
      <div class="folder-item" data-package="${app.packageName || ""}" data-label="${app.label || ""}" data-folder-app-idx="${i}">
        <div class="folder-icon" style="background:${app.color || "var(--card)"}">
          ${app.iconBase64
            ? `<img src="data:image/png;base64,${app.iconBase64}" alt="${app.label || ""}" />`
            : (app.icon || (app.label || "?").charAt(0).toUpperCase())}
        </div>
        <span>${app.label || ""}</span>
      </div>
    `).join("");

    grid.querySelectorAll(".folder-item").forEach((el) => {
      el.addEventListener("click", () => {
        const dnd = global.__launcherDnD;
        const suppressed = Boolean(
          global.__launcherDragging || (dnd && (dnd.dragging || dnd.active || dnd.isDragging || dnd.suppressClick))
        );
        if (suppressed) return;
        if (global.AndroidBridge && typeof global.AndroidBridge.launchApp === "function") {
          global.AndroidBridge.launchApp(el.dataset.package || "", el.dataset.label || "");
        }
      });
    });

    modal.classList.remove("hidden", "closing");
    requestAnimationFrame(() => modal.classList.add("open"));
  }

  function closeFolderModal() {
    const host = global.__launcherHost;
    const modal = document.getElementById("launcherFolderModal");
    if (modal) {
      modal.classList.remove("open");
      modal.classList.add("closing");
      setTimeout(() => {
        modal.classList.remove("closing");
        modal.classList.add("hidden");
      }, 220);
    }
    if (host) host.openFolderCtx = null;
  }

  function openAppPickerForFolder() {
    const host = global.__launcherHost;
    if (!host || !host.openFolderCtx) return;
    const folder = getFolderByCtx(host, host.openFolderCtx);
    if (!folder) return;

    const candidates = [];
    const seen = new Set((folder.apps || []).map((a) => a.packageName));
    host.pages.forEach((p, pIdx) => {
      (p.apps || []).forEach((a, sIdx) => {
        if (!a || a.__empty || host.isFolderItem(a) || seen.has(a.packageName)) return;
        seen.add(a.packageName);
        candidates.push({ app: a, pIdx, sIdx });
      });
    });

    const old = document.getElementById("launcherFolderPicker");
    if (old) old.remove();

    const picker = document.createElement("div");
    picker.id = "launcherFolderPicker";
    picker.className = "folder-picker";
    picker.innerHTML = `
      <div class="folder-picker-card">
        <div class="folder-picker-head">
          <span>Добавить в папку</span>
          <button type="button" class="picker-close">✕</button>
        </div>
        <div class="folder-picker-list"></div>
      </div>
    `;
    const list = picker.querySelector(".folder-picker-list");
    if (!candidates.length) {
      list.innerHTML = `<div class="picker-row">Нет доступных приложений</div>`;
    } else {
      candidates.forEach(({ app, pIdx, sIdx }) => {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = "picker-row";
        btn.textContent = app.label || app.packageName || "Приложение";
        btn.onclick = () => {
          folder.apps.push(Object.assign({}, app));
          host.pages[pIdx].apps[sIdx] = { __empty: true };
          picker.remove();
          host.persistState();
          host.mountController(false, true);
          openFolderModal(folder, host.openFolderCtx.pageIdx, host.openFolderCtx.slotIdx);
        };
        list.appendChild(btn);
      });
    }
    picker.querySelector(".picker-close").onclick = () => picker.remove();
    picker.onclick = (e) => { if (e.target === picker) picker.remove(); };
    document.body.appendChild(picker);
  }

  global.LauncherFolders = {
    open: openFolderModal,
    close: closeFolderModal,
    collapseSingleApp: collapseSingleAppFolder
  };
})(window);
