(function (global) {
  "use strict";

  if (global.LauncherFolders) return;

  const { BasePreview, isFolderItem } = global.LauncherCore;

  let openCtx = null;
  let folderCounter = 1;
  let hooks = { getPages: () => [], persist: () => {}, remount: () => {} };

  function configure(nextHooks) {
    hooks = Object.assign({}, hooks, nextHooks);
  }

  function nextCounter() {
    return folderCounter++;
  }

  function getContext() {
    return openCtx;
  }

  function getFolderByCtx(ctx) {
    if (!ctx) return null;
    const pages = hooks.getPages();
    const item = pages[ctx.pageIdx] && pages[ctx.pageIdx].apps && pages[ctx.pageIdx].apps[ctx.slotIdx];
    return isFolderItem(item) ? item : null;
  }

  function collapseSingleAppFolder(pageIdx, slotIdx) {
    const pages = hooks.getPages();
    const folder = pages[pageIdx] && pages[pageIdx].apps && pages[pageIdx].apps[slotIdx];
    if (isFolderItem(folder) && folder.apps.length <= 1) {
      pages[pageIdx].apps[slotIdx] = folder.apps[0] || { __empty: true };
      closeModal();
    }
  }

  function ensureModal() {
    let modal = document.getElementById("launcherFolderModal");
    if (modal) return modal;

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

    modal.querySelector(".folder-backdrop").addEventListener("click", closeModal);
    modal.querySelector(".folder-title-input").addEventListener("change", (e) => {
      const folder = getFolderByCtx(openCtx);
      if (!folder) return;
      folder.title = e.target.value.trim() || folder.label || "Папка";
      folder.label = folder.title;
      hooks.persist();
      hooks.remount(false, true);
    });
    modal.querySelector(".folder-add-btn").addEventListener("click", openAppPicker);
    return modal;
  }

  function openModal(folder, pageIdx, slotIdx) {
    openCtx = { pageIdx, slotIdx };
    const modal = ensureModal();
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
        if (!BasePreview.canLaunch()) return;
        if (global.AndroidBridge && global.AndroidBridge.launchApp) {
          global.AndroidBridge.launchApp(el.dataset.package || "", el.dataset.label || "");
        }
      });
    });

    modal.classList.remove("hidden", "closing");
    requestAnimationFrame(() => modal.classList.add("open"));
  }

  function closeModal() {
    const modal = document.getElementById("launcherFolderModal");
    if (!modal) return;
    modal.classList.remove("open");
    modal.classList.add("closing");
    setTimeout(() => {
      modal.classList.remove("closing");
      modal.classList.add("hidden");
    }, 220);
    openCtx = null;
  }

  function openAppPicker() {
    if (!openCtx) return;
    const folder = getFolderByCtx(openCtx);
    const pages = hooks.getPages();
    if (!folder) return;

    const candidates = [];
    const seen = new Set((folder.apps || []).map((a) => a.packageName));
    pages.forEach((p, pIdx) => {
      (p.apps || []).forEach((a, sIdx) => {
        if (!a || a.__empty || isFolderItem(a) || seen.has(a.packageName)) return;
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
          pages[pIdx].apps[sIdx] = { __empty: true };
          picker.remove();
          hooks.persist();
          hooks.remount(false, true);
          openModal(folder, openCtx.pageIdx, openCtx.slotIdx);
        };
        list.appendChild(btn);
      });
    }
    picker.querySelector(".picker-close").onclick = () => picker.remove();
    picker.onclick = (e) => { if (e.target === picker) picker.remove(); };
    document.body.appendChild(picker);
  }

  global.LauncherFolders = {
    configure,
    nextCounter,
    getContext,
    collapseSingleAppFolder,
    openModal,
    closeModal
  };
})(window);
