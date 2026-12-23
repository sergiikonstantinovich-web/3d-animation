(function (global) {
  "use strict";

  if (global.__launcherThemesLoaded) return;
  global.__launcherThemesLoaded = true;

  const u = global.__launcherStateUtils;
  const BasePreview = global.LauncherBasePreview;
  if (!u || !BasePreview) return;

  // ==================== КУБ ====================
  class CubePreview extends BasePreview {
    constructor(opts) {
      super(opts);
      this.theme = opts.theme || {};
      this.prism = null; this.faces = []; this.dots = []; this.sensitivity = 1.6;
    }

    render() {
      if (!this.viewport) return;
      this.viewport.innerHTML = "";
      if (this.pageDots) this.pageDots.innerHTML = "";
      this.faces = []; this.dots = [];
      this.viewport.style.background = (this.theme && this.theme.previewGradient) || "var(--bg, #090b10)";

      if (!this.pages.length) {
        u.showLoader(this.viewport, (this.theme && this.theme.name) || "Загрузка…");
        u.emitRendered({ type: "cube", pagesCount: 0 });
        return;
      }

      const parallaxArt = document.createElement("div");
      parallaxArt.className = "fs-parallax-art";
      this.viewport.appendChild(parallaxArt);

      const vignette = document.createElement("div");
      vignette.className = "fs-art-vignette";
      this.viewport.appendChild(vignette);

      this.prism = document.createElement("div");
      this.prism.className = "fs-prism";
      this.prism.style.willChange = "transform";
      this.viewport.appendChild(this.prism);

      this.pages.forEach((page, idx) => {
        const face = document.createElement("section");
        face.className = "fs-screen-face";
        face.dataset.pageIndex = String(idx);
        face.style.backfaceVisibility = "hidden";
        face.style.webkitBackfaceVisibility = "hidden";
        const appsHtml = (page.apps || []).map((app, sIdx) => this.renderAppItem("fs", app, idx, sIdx)).join("");
        face.innerHTML = `<div class="fs-app-grid">${appsHtml}</div><div class="fs-shade-overlay"></div>`;
        this.prism.appendChild(face);
        this.faces.push({ el: face, shade: face.querySelector(".fs-shade-overlay"), grid: face.querySelector(".fs-app-grid") });

        face.querySelectorAll(".fs-app-item:not(.is-empty)").forEach((item) => {
          item.addEventListener("click", () => {
            if (!BasePreview.canLaunch() || Math.abs(idx - this.progress) > 0.5) return;
            const slotIdx = Number(item.dataset.slot);
            const app = page.apps && page.apps[slotIdx];
            if (u.isFolderItem(app) && this.onOpenFolder) this.onOpenFolder(app, idx, slotIdx);
            else if (this.onLaunchApp) this.onLaunchApp({ packageName: item.dataset.package, label: item.dataset.label });
          });
        });

        if (this.pageDots) {
          const dot = document.createElement("span");
          dot.className = idx === Math.round(this.progress) ? "dot active" : "dot";
          dot.addEventListener("pointerdown", (e) => { e.stopPropagation(); this.targetIndex = idx; });
          this.pageDots.appendChild(dot);
          this.dots.push(dot);
        }
      });

      this.layout();
      u.hideLoader(this.viewport);
      u.emitRendered({ type: "cube", pagesCount: this.pages.length });
    }

    layout() {
      if (!this.prism || !this.pages.length) return;
      const radius = (this.viewport.clientWidth || 360) * 0.5;
      this.prism.style.transform = `translateZ(${-radius}px) rotateY(${(-this.progress * 90).toFixed(3)}deg)`;

      this.faces.forEach((f, idx) => {
        const diff = this.progress - idx, absDiff = Math.abs(diff), visible = absDiff <= 1.5;
        f.el.style.visibility = visible ? "visible" : "hidden";
        if (!visible) return;
        f.el.style.transform = `rotateY(${idx * 90}deg) translateZ(${radius}px)`;
        f.shade.style.background = `rgba(0,0,0,${(BasePreview.clamp((absDiff * 90) / 90, 0, 1) * 0.55).toFixed(3)})`;
        f.el.style.pointerEvents = absDiff < 0.5 ? "auto" : "none";
        if (f.grid) {
          f.grid.style.transform = `translate3d(${(-diff * 22).toFixed(1)}px,0,0)`;
          f.grid.style.opacity = BasePreview.clamp(1 - absDiff * 0.75, 0.25, 1).toFixed(3);
        }
      });

      const active = BasePreview.clamp(Math.round(this.progress), 0, this.pages.length - 1);
      this.dots.forEach((d, i) => d.classList.toggle("active", i === active));
    }
  }

  // ==================== ЭКРАННЫЕ АНИМАЦИИ ====================
  function makeScreenClass(prefix, sensitivity, defaultBg, layoutFn) {
    return class extends BasePreview {
      constructor(opts) { super(opts); this.theme = opts.theme || {}; this.sensitivity = sensitivity; this.screens = []; this.dots = []; }

      render() {
        if (!this.viewport) return;
        this.viewport.innerHTML = "";
        if (this.pageDots) this.pageDots.innerHTML = "";
        this.screens = []; this.dots = [];
        this.viewport.style.background = (this.theme && this.theme.previewGradient) || defaultBg;

        if (!this.pages.length) {
          u.showLoader(this.viewport, (this.theme && this.theme.name) || "Загрузка…");
          u.emitRendered({ type: prefix, pagesCount: 0 });
          return;
        }

        const track = document.createElement("div");
        track.className = `${prefix}-track`;

        this.pages.forEach((page, idx) => {
          const screen = document.createElement("section");
          screen.className = `${prefix}-screen`;
          screen.dataset.pageIndex = String(idx);
          screen.style.backfaceVisibility = "hidden";
          screen.style.webkitBackfaceVisibility = "hidden";
          const appsHtml = (page.apps || []).map((app, sIdx) => this.renderAppItem(prefix, app, idx, sIdx)).join("");
          screen.innerHTML = `<div class="${prefix}-grid">${appsHtml}</div>`;
          track.appendChild(screen);
          this.screens.push(screen);

          screen.querySelectorAll(`.${prefix}-app-item:not(.is-empty)`).forEach((item) => {
            item.addEventListener("click", () => {
              if (!BasePreview.canLaunch() || Math.abs(idx - this.progress) > 0.5) return;
              const slotIdx = Number(item.dataset.slot);
              const app = page.apps && page.apps[slotIdx];
              if (u.isFolderItem(app) && this.onOpenFolder) this.onOpenFolder(app, idx, slotIdx);
              else if (this.onLaunchApp) this.onLaunchApp({ packageName: item.dataset.package, label: item.dataset.label });
            });
          });

          if (this.pageDots) {
            const dot = document.createElement("span");
            dot.className = idx === Math.round(this.progress) ? "dot active" : "dot";
            dot.addEventListener("pointerdown", (e) => { e.stopPropagation(); this.targetIndex = idx; });
            this.pageDots.appendChild(dot);
            this.dots.push(dot);
          }
        });

        this.viewport.appendChild(track);
        this.layout();
        u.hideLoader(this.viewport);
        u.emitRendered({ type: prefix, pagesCount: this.pages.length });
      }

      layout() {
        if (!this.screens.length || !this.pages.length) return;
        layoutFn.call(this, prefix);
        const active = BasePreview.clamp(Math.round(this.progress), 0, this.pages.length - 1);
        this.dots.forEach((d, i) => d.classList.toggle("active", i === active));
      }
    };
  }

  const DepthPreview = makeScreenClass("depth", 1.4, "linear-gradient(135deg,#0a0e1a,#0f1f3a)", function (prefix) {
    this.screens.forEach((scr, idx) => {
      const offset = idx - this.progress, abs = Math.abs(offset);
      scr.style.visibility = abs <= 1.6 ? "visible" : "hidden";
      if (abs > 1.6) return;
      let z = 0, y = 0, scale = 1, opacity = 1;
      if (offset > 0) { z = -Math.min(offset, 2) * 320; scale = 1 - Math.min(offset, 2) * 0.1; opacity = Math.max(0, 0.45 - (offset - 1) * 0.15); }
      else if (offset < 0) { const g = Math.min(-offset, 2); z = g * 140; y = g * 90; scale = 1 + g * 0.1; opacity = Math.max(0, 1 - g * 1.5); }
      scr.style.transform = `translate3d(0,${y.toFixed(1)}px,${z.toFixed(1)}px) scale(${scale.toFixed(3)})`;
      scr.style.opacity = opacity.toFixed(2); scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = abs < 0.5 ? "auto" : "none"; scr.style.transition = "none";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) grid.style.opacity = BasePreview.clamp(1 - abs * 0.5, 0.5, 1).toFixed(3);
    });
  });

  const PlatformsPreview = makeScreenClass("platforms", 1.5, "linear-gradient(135deg,#1a0f0a,#3d1a0a)", function (prefix) {
    this.screens.forEach((scr, idx) => {
      const offset = idx - this.progress, abs = Math.abs(offset);
      scr.style.visibility = abs <= 1.6 ? "visible" : "hidden";
      if (abs > 1.6) return;
      const isActive = abs < 0.5, gone = Math.max(-offset, 0);
      const dy = offset > 0 ? -offset * 120 : 0, dz = offset > 0 ? -offset * 200 : 0;
      scr.style.transform = `translate3d(0,${(dy + gone * 200).toFixed(1)}px,${(dz + gone * 140).toFixed(1)}px) scale(${(isActive ? 1 : Math.max(0.75, 1 - abs * 0.1)).toFixed(3)})`;
      scr.style.opacity = (offset < 0 ? Math.max(gone > 0.6 ? 0 : 1 - gone * 1.6, 0) : (isActive ? 1 : Math.max(0, 0.55 - abs * 0.18))).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10)); scr.style.pointerEvents = isActive ? "auto" : "none"; scr.style.transition = "none";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) grid.style.opacity = BasePreview.clamp(1 - abs * 0.65, 0.35, 1).toFixed(3);
    });
  });

  const StackPreview = makeScreenClass("stack", 1.6, "linear-gradient(135deg,#021a0f,#052e16)", function (prefix) {
    this.screens.forEach((scr, idx) => {
      const offset = idx - this.progress, abs = Math.abs(offset);
      scr.style.visibility = abs <= 2.2 ? "visible" : "hidden";
      if (abs > 2.2) return;
      const gone = Math.max(-offset, 0), p = Math.max(offset, 0);
      scr.style.transform = `translate3d(${(p * 8 - gone * 320).toFixed(1)}px,${(p * 24 + gone * 80).toFixed(1)}px,${(-p * 120).toFixed(1)}px) rotateZ(${(-p * 1.5 - gone * 16).toFixed(1)}deg) scale(${(1 - p * 0.07).toFixed(3)})`;
      scr.style.opacity = (offset < 0 ? Math.max(gone > 0.6 ? 0 : 1 - gone * 1.6, 0) : 1).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(p * 10)); scr.style.pointerEvents = abs < 0.5 ? "auto" : "none"; scr.style.transition = "none";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) grid.style.opacity = BasePreview.clamp(1 - abs * 0.55, 0.45, 1).toFixed(3);
    });
  });

  const ArcPreview = makeScreenClass("arc", 1.5, "linear-gradient(135deg,#0f0520,#2e1065)", function (prefix) {
    const r = Math.min(this.viewport.clientWidth || 360, this.viewport.clientHeight || 640) * 0.55;
    this.screens.forEach((scr, idx) => {
      const offset = idx - this.progress, abs = Math.abs(offset);
      scr.style.visibility = abs <= 1.8 ? "visible" : "hidden";
      if (abs > 1.8) return;
      const rad = (Math.max(-80, Math.min(80, offset * 35)) * Math.PI) / 180;
      scr.style.transform = `translate3d(${(Math.sin(rad) * r).toFixed(1)}px,${((1 - Math.cos(rad)) * r).toFixed(1)}px,${(-abs * 200).toFixed(1)}px) scale(${(1 - Math.min(abs, 2) * 0.08).toFixed(3)})`;
      scr.style.opacity = (abs < 0.5 ? 1 : Math.max(0, 0.55 - abs * 0.2)).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10)); scr.style.pointerEvents = abs < 0.5 ? "auto" : "none"; scr.style.transition = "none";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) grid.style.opacity = BasePreview.clamp(1 - abs * 0.65, 0.35, 1).toFixed(3);
    });
  });

  const FlipPreview = makeScreenClass("flip", 1.5, "linear-gradient(135deg,#001428,#00305a)", function (prefix) {
    this.screens.forEach((scr, idx) => {
      const offset = idx - this.progress, abs = Math.abs(offset);
      scr.style.visibility = abs <= 1.5 ? "visible" : "hidden";
      if (abs > 1.5) return;
      const rx = offset > 0 ? Math.min(offset, 1) * 90 : Math.max(offset, -1) * 90;
      scr.style.transform = `translate3d(0,0,${(-abs * 220).toFixed(1)}px) rotateX(${rx.toFixed(1)}deg) scale(${(1 - Math.min(abs, 2) * 0.06).toFixed(3)})`;
      scr.style.opacity = (abs < 0.5 ? 1 : Math.max(0, 0.6 - abs * 0.3)).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10)); scr.style.pointerEvents = abs < 0.5 ? "auto" : "none";
      scr.style.transformOrigin = offset > 0 ? "50% 0%" : "50% 100%"; scr.style.transition = "none";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) grid.style.opacity = BasePreview.clamp(1 - abs * 0.65, 0.35, 1).toFixed(3);
    });
  });

  const ZoomPreview = makeScreenClass("zoom", 1.5, "linear-gradient(135deg,#1a0208,#4a0415)", function (prefix) {
    this.screens.forEach((scr, idx) => {
      const offset = idx - this.progress, abs = Math.abs(offset);
      scr.style.visibility = abs <= 1.5 ? "visible" : "hidden";
      if (abs > 1.5) return;
      let scale = 1, opacity = 1;
      if (offset > 0) { scale = Math.max(0.72, 1 - offset * 0.22); opacity = Math.max(0, 0.6 - offset * 0.35); }
      else if (offset < 0) { const g = Math.min(-offset, 2); scale = Math.min(1.28, 1 + g * 0.18); opacity = Math.max(0, 1 - g * 1.4); }
      scr.style.transform = `scale(${scale.toFixed(3)})`; scr.style.opacity = opacity.toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10)); scr.style.pointerEvents = abs < 0.5 ? "auto" : "none"; scr.style.transition = "none";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) grid.style.opacity = BasePreview.clamp(1 - abs * 0.6, 0.4, 1).toFixed(3);
    });
  });

  const FanPreview = makeScreenClass("fan", 1.5, "linear-gradient(135deg,#1a0f00,#422006)", function (prefix) {
    this.screens.forEach((scr, idx) => {
      const offset = idx - this.progress, abs = Math.abs(offset);
      scr.style.visibility = abs <= 2.0 ? "visible" : "hidden";
      if (abs > 2.0) return;
      scr.style.transform = `translate3d(${(offset * 55).toFixed(1)}px,${(-abs * 14).toFixed(1)}px,0) rotateZ(${(offset * 5).toFixed(1)}deg) scale(${(1 - Math.min(abs, 2) * 0.12).toFixed(3)})`;
      scr.style.transformOrigin = "50% 100%"; scr.style.opacity = (abs < 0.5 ? 1 : Math.max(0, 0.65 - abs * 0.22)).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10)); scr.style.pointerEvents = abs < 0.5 ? "auto" : "none"; scr.style.transition = "none";
      const grid = scr.querySelector(`.${prefix}-grid`);
      if (grid) { grid.style.opacity = BasePreview.clamp(1 - abs * 0.65, 0.35, 1).toFixed(3); grid.style.transform = abs < 0.5 ? "scale(1)" : "scale(0.9)"; }
    });
  });

  const ANIMATION_TYPES = {
    cube: CubePreview, depth: DepthPreview, platforms: PlatformsPreview, stack: StackPreview,
    arc: ArcPreview, flip: FlipPreview, zoom: ZoomPreview, fan: FanPreview
  };

  function createAnimationController(type, opts) {
    const Ctor = ANIMATION_TYPES[u.THEME_ALIASES[String(type || "").toLowerCase()] || "cube"] || CubePreview;
    return new Ctor(opts);
  }

  global.createAnimationController = createAnimationController;
})(window);
