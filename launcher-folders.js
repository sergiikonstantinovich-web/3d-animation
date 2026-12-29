(function (global) {
  "use strict";

  if (global.LauncherFolders) return;
  const Core = global.LauncherCore;
  if (!Core) return;

  const { BasePreview, isFolderItem, escapeHtml, safeColor, iconHtml, store } = Core;

  class FolderController {
    constructor() {
      this._closeTimer = null;
      this._lastCtx = null;
    }

    getFolderByCtx(ctx) {
      const targetCtx = ctx || this._lastCtx || store.openFolderCtx;
      if (!targetCtx) return null;
      const item = store.pages[targetCtx.pageIdx]?.apps?.[targetCtx.slotIdx];
      return isFolderItem(item) ? item : null;
    }

    collapseSingleAppFolder(pageIdx, slotIdx) {
      const folder = store.pages[pageIdx]?.apps?.[slotIdx];
      if (isFolderItem(folder) && folder.apps.length <= 1) {
        store.pages[pageIdx].apps[slotIdx] = folder.apps[0] || { __empty: true };
        this.closeModal(true);
      }
    }

    ensureModal() {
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
      modal.querySelector(".folder-backdrop").addEventListener("click", () => this.closeModal());
      modal.querySelector(".folder-title-input").addEventListener("change", (e) => {
        const folder = this.getFolderByCtx(store.openFolderCtx);
        if (!folder) return;
        let title = e.target.value.trim() || folder.title || folder.label || "Папка";
        if (/^папка$/iu.test(title)) title = "Папка " + global.LauncherLayout.nextFolderNumber(store.pages, store.folderCounter);
        const n = global.LauncherLayout.folderNumber(title);
        if (n && store.pages.some(page => page.apps.some(item =>
          item !== folder && isFolderItem(item) &&
          global.LauncherLayout.folderNumber(item.title || item.label) === n))) {
          e.target.value = folder.title || folder.label;
          store.emit("state:error", "Этот номер папки уже занят");
          return;
        }
        folder.title = folder.label = n ? "Папка " + n : title;
        e.target.value = folder.title;
        store.persist(true);
        store.emit("mount", { forceRecreate: false, keepIndex: true });
      });
      modal.querySelector(".folder-add-btn").addEventListener("click", () => this.openAppPicker());
      return modal;
    }

    openModal(folder, pageIdx, slotIdx) {
      if (this._closeTimer) {
        clearTimeout(this._closeTimer);
        this._closeTimer = null;
      }
      const ctx = { pageIdx, slotIdx };
      this._lastCtx = ctx;
      store.setOpenFolderCtx(ctx);

      const modal = this.ensureModal();
      const titleInput = modal.querySelector(".folder-title-input");
      const grid = modal.querySelector(".folder-grid");
      titleInput.value = folder.title || folder.label || "Папка";
      grid.innerHTML = (folder.apps || []).map((app, i) => `
        <div class="folder-item" data-package="${escapeHtml(app.packageName || "")}" data-label="${escapeHtml(app.label || "")}" data-folder-app-idx="${i}">
          <div class="folder-icon" style="background:${safeColor(app.color)}">
            ${iconHtml(app)}
          </div>
          <span>${escapeHtml(app.label || "")}</span>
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

    closeModal(immediate = false) {
      const modal = document.getElementById("launcherFolderModal");
      if (!modal) return;
      if (this._closeTimer) {
        clearTimeout(this._closeTimer);
        this._closeTimer = null;
      }
      modal.classList.remove("open");
      if (immediate) {
        modal.classList.remove("closing");
        modal.classList.add("hidden");
        if (!global.__launcherDragging) store.setOpenFolderCtx(null);
        return;
      }
      modal.classList.add("closing");
      this._closeTimer = setTimeout(() => {
        modal.classList.remove("closing");
        modal.classList.add("hidden");
        if (!global.__launcherDragging) store.setOpenFolderCtx(null);
        this._closeTimer = null;
      }, 220);
    }

    openAppPicker() {
      const ctx = store.openFolderCtx || this._lastCtx;
      const folder = this.getFolderByCtx(ctx);
      if (!ctx || !folder) return;

      const candidates = [];
      const seen = new Set((folder.apps || []).map((a) => a.packageName));
      store.pages.forEach((p, pIdx) => {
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
      picker.innerHTML = `<div class="folder-picker-card"><div class="folder-picker-head"><span>Добавить в папку</span><button type="button" class="picker-close">✕</button></div><div class="folder-picker-list"></div></div>`;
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
            store.pages[pIdx].apps[sIdx] = { __empty: true };
            picker.remove();
            store.persist(true);
            store.emit("mount", { forceRecreate: false, keepIndex: true });
            this.openModal(folder, ctx.pageIdx, ctx.slotIdx);
          };
          list.appendChild(btn);
        });
      }
      picker.querySelector(".picker-close").onclick = () => picker.remove();
      picker.onclick = (e) => { if (e.target === picker) picker.remove(); };
      document.body.appendChild(picker);
    }
  }

  const folderCtrl = new FolderController();
  global.LauncherFolders = {
    collapseSingleAppFolder: (p, s) => folderCtrl.collapseSingleAppFolder(p, s),
    openModal: (f, p, s) => folderCtrl.openModal(f, p, s),
    closeModal: (imm) => folderCtrl.closeModal(imm)
  };
})(window);
