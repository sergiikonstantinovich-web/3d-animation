// ==================== 1. КУБ ====================
class CubePreview extends BasePreview {
  constructor({ viewport, prism, pageDots, parallaxArt }) {
    super({ viewport, pageDots });
    this.prism = prism;
    this.parallaxArt = parallaxArt;
    this.sensitivity = 1.6;
    this.faces = [];
    this.dots = [];
  }

  render() {
    this.prism.innerHTML = "";
    this.pageDots.innerHTML = "";
    this.faces = [];
    this.dots = [];

    this.pages.forEach((page, idx) => {
      const face = document.createElement("section");
      face.className = "fs-screen-face";

      const appsHtml = page.apps.map((app) => `
        <div class="fs-app-item">
          <div class="fs-app-icon" style="background:${app.color}">${app.icon}</div>
          <span class="fs-app-name">${app.label}</span>
        </div>
      `).join("");

      face.innerHTML = `
        <div class="fs-app-grid">${appsHtml}</div>
        <div class="fs-shade-overlay"></div>
      `;

      this.prism.appendChild(face);
      this.faces.push({
        el: face,
        shade: face.querySelector(".fs-shade-overlay"),
        grid: face.querySelector(".fs-app-grid")
      });

      const dot = document.createElement("span");
      dot.className = idx === 0 ? "fs-dot active" : "fs-dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.targetIndex = idx;
      });
      this.pageDots.appendChild(dot);
      this.dots.push(dot);
    });

    this.layout();
  }

  layout() {
    const width = this.viewport.clientWidth || 360;
    const radius = width * 0.5;
    const angle = -this.progress * 90;

    this.prism.style.transform = `translateZ(${-radius}px) rotateY(${angle}deg)`;

    this.faces.forEach((f, idx) => {
      f.el.style.transform = `rotateY(${idx * 90}deg) translateZ(${radius}px)`;
      const diff = this.progress - idx;
      const diffDeg = Math.abs(diff) * 90;
      const darkness = BasePreview.clamp(diffDeg / 90, 0, 1) * 0.55;
      f.shade.style.background = `rgba(0,0,0,${darkness.toFixed(3)})`;

      if (f.grid) {
        const shift = -diff * 22;
        f.grid.style.transform = `translate3d(${shift.toFixed(1)}px,0,0)`;
        f.grid.style.opacity = Math.abs(diff) < 0.5 ? "1" : "0.25";
        f.grid.style.transition = "opacity 0.3s ease";
      }
    });

    if (this.parallaxArt) {
      const vw = this.viewport.clientWidth || 360;
      const maxShift = Math.max(this.parallaxArt.offsetWidth - vw, 0);
      const norm = this.pages.length > 1 ? this.progress / (this.pages.length - 1) : 0;
      this.parallaxArt.style.transform = `translate3d(${(-norm * maxShift).toFixed(1)}px,0,0)`;
    }

    const active = BasePreview.clamp(Math.round(this.progress), 0, this.pages.length - 1);
    this.dots.forEach((d, i) => d.classList.toggle("active", i === active));
  }
}

// ==================== 2. ПОГРУЖЕНИЕ (DEPTH) ====================
class DepthPreview extends BasePreview {
  constructor({ viewport, pageDots, theme }) {
    super({ viewport, pageDots });
    this.theme = theme || {};
    this.sensitivity = 1.4;
    this.screens = [];
    this.dots = [];
    this.track = null;
  }

  render() {
    this.viewport.innerHTML = "";
    this.pageDots.innerHTML = "";
    this.screens = [];
    this.dots = [];

    this.viewport.style.background =
      (this.theme && this.theme.previewGradient) ||
      "linear-gradient(135deg,#0a0e1a,#0f1f3a)";

    this.track = document.createElement("div");
    this.track.className = "depth-track";

    this.pages.forEach((page, idx) => {
      const screen = document.createElement("section");
      screen.className = "depth-screen";

      const appsHtml = page.apps.map((app) => `
        <div class="depth-app-item">
          <div class="depth-app-icon" style="background:${app.color}">${app.icon}</div>
          <span class="depth-app-name">${app.label}</span>
        </div>
      `).join("");

      screen.innerHTML = `<div class="depth-grid">${appsHtml}</div>`;
      this.track.appendChild(screen);
      this.screens.push(screen);

      const dot = document.createElement("span");
      dot.className = idx === 0 ? "depth-dot active" : "depth-dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.targetIndex = idx;
      });
      this.pageDots.appendChild(dot);
      this.dots.push(dot);
    });

    this.viewport.appendChild(this.track);
    this.layout();
  }

  layout() {
    const base = this.progress;

    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const isActive = abs < 0.5;

      let z = 0, y = 0, scale = 1, opacity = 1, blur = 0;

      if (offset > 0) {
        z = -Math.min(offset, 2) * 500;
        y = 0;
        scale = 1 - Math.min(offset, 2) * 0.12;
        opacity = Math.max(0, 0.35 - (offset - 1) * 0.1);
        blur = Math.min(14, offset * 14);
      } else if (offset < 0) {
        const gone = Math.min(-offset, 2);
        z = gone * 200;
        y = gone * 120;
        scale = 1 + gone * 0.15;
        opacity = Math.max(0, 1 - gone * 1.5);
        blur = gone * 8;
      }

      scr.style.transform =
        `translate3d(0, ${y.toFixed(1)}px, ${z.toFixed(1)}px) scale(${scale})`;
      scr.style.opacity = opacity.toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.filter = blur > 0.5 ? `blur(${blur.toFixed(1)}px)` : "none";
      scr.style.transition = this.isDragging
        ? "none"
        : "transform 0.65s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.5s ease, filter 0.55s ease";

      const grid = scr.querySelector(".depth-grid");
      if (grid) {
        grid.style.opacity = isActive ? "1" : "0.5";
        grid.style.transition = "opacity 0.3s ease";
      }
    });

    this.dots.forEach((d, i) =>
      d.classList.toggle("active", i === Math.round(this.progress))
    );
  }
}

// ==================== 3. ПЛАТФОРМЫ ====================
class PlatformsPreview extends BasePreview {
  constructor({ viewport, pageDots, theme }) {
    super({ viewport, pageDots });
    this.theme = theme || {};
    this.sensitivity = 1.5;
    this.screens = [];
    this.dots = [];
    this.track = null;
  }

  render() {
    this.viewport.innerHTML = "";
    this.pageDots.innerHTML = "";
    this.screens = [];
    this.dots = [];

    this.viewport.style.background =
      (this.theme && this.theme.previewGradient) ||
      "linear-gradient(135deg,#1a0f0a,#3d1a0a)";

    this.track = document.createElement("div");
    this.track.className = "platforms-track";

    this.pages.forEach((page, idx) => {
      const screen = document.createElement("section");
      screen.className = "platforms-screen";

      const appsHtml = page.apps.map((app) => `
        <div class="platforms-app-item">
          <div class="platforms-app-icon" style="background:${app.color}">${app.icon}</div>
          <span class="platforms-app-name">${app.label}</span>
        </div>
      `).join("");

      screen.innerHTML = `<div class="platforms-grid">${appsHtml}</div>`;
      this.track.appendChild(screen);
      this.screens.push(screen);

      const dot = document.createElement("span");
      dot.className = idx === 0 ? "platforms-dot active" : "platforms-dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.targetIndex = idx;
      });
      this.pageDots.appendChild(dot);
      this.dots.push(dot);
    });

    this.viewport.appendChild(this.track);
    this.layout();
  }

  layout() {
    const base = this.progress;

    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);

      const isActive = abs < 0.5;
      const depthY = offset > 0 ? -offset * 140 : 0;
      const depthZ = offset > 0 ? -offset * 260 : 0;
      const scale = isActive ? 1 : Math.max(0.7, 1 - abs * 0.12);
      const opacity = isActive ? 1 : Math.max(0, 0.55 - abs * 0.15);
      const blur = isActive ? 0 : Math.min(6, abs * 2);

      const gone = Math.max(-offset, 0);
      const goneY = gone * 260;
      const goneZ = gone * 200;
      const goneOpacity = gone > 0.6 ? 0 : 1 - gone * 1.6;

      scr.style.transform =
        `translate3d(0, ${(depthY + goneY).toFixed(1)}px, ${(depthZ + goneZ).toFixed(1)}px) ` +
        `scale(${scale})`;
      scr.style.opacity = (offset < 0 ? Math.max(goneOpacity, 0) : opacity).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.filter = blur > 0 ? `blur(${blur.toFixed(1)}px)` : "none";
      scr.style.transition = this.isDragging
        ? "none"
        : "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease, filter 0.45s ease";

      const grid = scr.querySelector(".platforms-grid");
      if (grid) {
        grid.style.opacity = isActive ? "1" : "0.35";
        grid.style.transition = "opacity 0.3s ease";
      }
    });

    this.dots.forEach((d, i) =>
      d.classList.toggle("active", i === Math.round(this.progress))
    );
  }
}

// ==================== 4. СТЕК ====================
class StackPreview extends BasePreview {
  constructor({ viewport, pageDots, theme }) {
    super({ viewport, pageDots });
    this.theme = theme || {};
    this.sensitivity = 1.6;
    this.screens = [];
    this.dots = [];
    this.track = null;
  }

  render() {
    this.viewport.innerHTML = "";
    this.pageDots.innerHTML = "";
    this.screens = [];
    this.dots = [];

    this.viewport.style.background =
      (this.theme && this.theme.previewGradient) ||
      "linear-gradient(135deg,#021a0f,#052e16)";

    this.track = document.createElement("div");
    this.track.className = "stack-track";

    this.pages.forEach((page, idx) => {
      const screen = document.createElement("section");
      screen.className = "stack-screen";

      const appsHtml = page.apps.map((app) => `
        <div class="stack-app-item">
          <div class="stack-app-icon" style="background:${app.color}">${app.icon}</div>
          <span class="stack-app-name">${app.label}</span>
        </div>
      `).join("");

      screen.innerHTML = `<div class="stack-grid">${appsHtml}</div>`;
      this.track.appendChild(screen);
      this.screens.push(screen);

      const dot = document.createElement("span");
      dot.className = idx === 0 ? "stack-dot active" : "stack-dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.targetIndex = idx;
      });
      this.pageDots.appendChild(dot);
      this.dots.push(dot);
    });

    this.viewport.appendChild(this.track);
    this.layout();
  }

  layout() {
    const base = this.progress;

    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const isActive = abs < 0.5;

      const z = -Math.max(offset, 0) * 140;
      const y = Math.max(offset, 0) * 28;
      const x = Math.max(offset, 0) * 10;
      const scale = 1 - Math.max(offset, 0) * 0.08;
      const rotateZ = -Math.max(offset, 0) * 1.5;

      const gone = Math.max(-offset, 0);
      const goneX = -gone * 360;
      const goneY = gone * 100;
      const goneRotate = -gone * 20;
      const goneOpacity = gone > 0.6 ? 0 : 1 - gone * 1.6;

      scr.style.transform =
        `translate3d(${(x + goneX).toFixed(1)}px, ${(y + goneY).toFixed(1)}px, ${z.toFixed(1)}px) ` +
        `rotateZ(${(rotateZ + goneRotate).toFixed(1)}deg) scale(${scale})`;
      scr.style.opacity = (offset < 0 ? Math.max(goneOpacity, 0) : 1).toFixed(2);
      scr.style.zIndex = String(20 - Math.round(offset * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";

      const blur = isActive ? 0 : Math.min(12, abs * 4);
      scr.style.filter = blur > 0 ? `blur(${blur.toFixed(1)}px)` : "none";
      scr.style.transition = this.isDragging
        ? "none"
        : "transform 0.55s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease, filter 0.45s ease";

      const grid = scr.querySelector(".stack-grid");
      if (grid) {
        grid.style.opacity = isActive ? "1" : "0.45";
        grid.style.transition = "opacity 0.3s ease";
      }
    });

    this.dots.forEach((d, i) =>
      d.classList.toggle("active", i === Math.round(this.progress))
    );
  }
}

// ==================== 5. ПОЛУКРУГ (ARC) ====================
class ArcPreview extends BasePreview {
  constructor({ viewport, pageDots, theme }) {
    super({ viewport, pageDots });
    this.theme = theme || {};
    this.sensitivity = 1.5;
    this.screens = [];
    this.dots = [];
    this.track = null;
  }

  render() {
    this.viewport.innerHTML = "";
    this.pageDots.innerHTML = "";
    this.screens = [];
    this.dots = [];

    this.viewport.style.background =
      (this.theme && this.theme.previewGradient) ||
      "linear-gradient(135deg,#0f0520,#2e1065)";

    this.track = document.createElement("div");
    this.track.className = "arc-track";

    this.pages.forEach((page, idx) => {
      const screen = document.createElement("section");
      screen.className = "arc-screen";

      const appsHtml = page.apps.map((app) => `
        <div class="arc-app-item">
          <div class="arc-app-icon" style="background:${app.color}">${app.icon}</div>
          <span class="arc-app-name">${app.label}</span>
        </div>
      `).join("");

      screen.innerHTML = `<div class="arc-grid">${appsHtml}</div>`;
      this.track.appendChild(screen);
      this.screens.push(screen);

      const dot = document.createElement("span");
      dot.className = idx === 0 ? "arc-dot active" : "arc-dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.targetIndex = idx;
      });
      this.pageDots.appendChild(dot);
      this.dots.push(dot);
    });

    this.viewport.appendChild(this.track);
    this.layout();
  }

  layout() {
    const base = this.progress;
    const w = this.viewport.clientWidth || 360;
    const h = this.viewport.clientHeight || 640;
    const radius = Math.min(w, h) * 0.6;

    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const isActive = abs < 0.5;

      const maxAngle = 80;
      const angleDeg = Math.max(-maxAngle, Math.min(maxAngle, offset * 35));
      const angleRad = (angleDeg * Math.PI) / 180;

      const x = Math.sin(angleRad) * radius;
      const y = (1 - Math.cos(angleRad)) * radius;

      const z = -abs * 260;
      const scale = 1 - Math.min(abs, 2) * 0.1;
      const opacity = isActive ? 1 : Math.max(0, 0.55 - abs * 0.2);
      const blur = isActive ? 0 : Math.min(8, abs * 3);

      scr.style.transform =
        `translate3d(${x.toFixed(1)}px, ${y.toFixed(1)}px, ${z.toFixed(1)}px) ` +
        `scale(${scale})`;
      scr.style.opacity = opacity.toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.filter = blur > 0 ? `blur(${blur.toFixed(1)}px)` : "none";
      scr.style.transition = this.isDragging
        ? "none"
        : "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease, filter 0.45s ease";

      const grid = scr.querySelector(".arc-grid");
      if (grid) {
        grid.style.opacity = isActive ? "1" : "0.35";
        grid.style.transition = "opacity 0.3s ease";
      }
    });

    this.dots.forEach((d, i) =>
      d.classList.toggle("active", i === Math.round(this.progress))
    );
  }
}

// ==================== 6. ПЕРЕВОРОТ (FLIP) ====================
class FlipPreview extends BasePreview {
  constructor({ viewport, pageDots, theme }) {
    super({ viewport, pageDots });
    this.theme = theme || {};
    this.sensitivity = 1.5;
    this.screens = [];
    this.dots = [];
    this.track = null;
  }

  render() {
    this.viewport.innerHTML = "";
    this.pageDots.innerHTML = "";
    this.screens = [];
    this.dots = [];

    this.viewport.style.background =
      (this.theme && this.theme.previewGradient) ||
      "linear-gradient(135deg,#001428,#00305a)";

    this.track = document.createElement("div");
    this.track.className = "flip-track";

    this.pages.forEach((page, idx) => {
      const screen = document.createElement("section");
      screen.className = "flip-screen";

      const appsHtml = page.apps.map((app) => `
        <div class="flip-app-item">
          <div class="flip-app-icon" style="background:${app.color}">${app.icon}</div>
          <span class="flip-app-name">${app.label}</span>
        </div>
      `).join("");

      screen.innerHTML = `<div class="flip-grid">${appsHtml}</div>`;
      this.track.appendChild(screen);
      this.screens.push(screen);

      const dot = document.createElement("span");
      dot.className = idx === 0 ? "flip-dot active" : "flip-dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.targetIndex = idx;
      });
      this.pageDots.appendChild(dot);
      this.dots.push(dot);
    });

    this.viewport.appendChild(this.track);
    this.layout();
  }

  layout() {
    const base = this.progress;

    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const isActive = abs < 0.5;

      const rotateX = offset > 0
        ? Math.min(offset, 1) * 90
        : Math.max(offset, -1) * 90;
      const z = -abs * 300;
      const scale = 1 - Math.min(abs, 2) * 0.08;
      const opacity = isActive ? 1 : Math.max(0, 0.6 - abs * 0.3);

      scr.style.transform =
        `translate3d(0, 0, ${z.toFixed(1)}px) rotateX(${rotateX.toFixed(1)}deg) scale(${scale})`;
      scr.style.opacity = opacity.toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.transformOrigin = offset > 0 ? "50% 0%" : "50% 100%";
      scr.style.transition = this.isDragging
        ? "none"
        : "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease";

      const grid = scr.querySelector(".flip-grid");
      if (grid) {
        grid.style.opacity = isActive ? "1" : "0.35";
        grid.style.transition = "opacity 0.3s ease";
      }
    });

    this.dots.forEach((d, i) =>
      d.classList.toggle("active", i === Math.round(this.progress))
    );
  }
}

// ==================== 7. ПРИБЛИЖЕНИЕ (ZOOM) ====================
class ZoomPreview extends BasePreview {
  constructor({ viewport, pageDots, theme }) {
    super({ viewport, pageDots });
    this.theme = theme || {};
    this.sensitivity = 1.5;
    this.screens = [];
    this.dots = [];
    this.track = null;
  }

  render() {
    this.viewport.innerHTML = "";
    this.pageDots.innerHTML = "";
    this.screens = [];
    this.dots = [];

    this.viewport.style.background =
      (this.theme && this.theme.previewGradient) ||
      "linear-gradient(135deg,#1a0208,#4a0415)";

    this.track = document.createElement("div");
    this.track.className = "zoom-track";

    this.pages.forEach((page, idx) => {
      const screen = document.createElement("section");
      screen.className = "zoom-screen";

      const appsHtml = page.apps.map((app) => `
        <div class="zoom-app-item">
          <div class="zoom-app-icon" style="background:${app.color}">${app.icon}</div>
          <span class="zoom-app-name">${app.label}</span>
        </div>
      `).join("");

      screen.innerHTML = `<div class="zoom-grid">${appsHtml}</div>`;
      this.track.appendChild(screen);
      this.screens.push(screen);

      const dot = document.createElement("span");
      dot.className = idx === 0 ? "zoom-dot active" : "zoom-dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.targetIndex = idx;
      });
      this.pageDots.appendChild(dot);
      this.dots.push(dot);
    });

    this.viewport.appendChild(this.track);
    this.layout();
  }

  layout() {
    const base = this.progress;

    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const isActive = abs < 0.5;

      let scale, z, opacity;

      if (offset > 0) {
        scale = Math.max(0.55, 1 - offset * 0.35);
        z = -offset * 400;
        opacity = Math.max(0, 0.6 - offset * 0.3);
      } else if (offset < 0) {
        const gone = Math.min(-offset, 2);
        scale = 1 + gone * 0.4;
        z = gone * 300;
        opacity = Math.max(0, 1 - gone * 1.5);
      } else {
        scale = 1;
        z = 0;
        opacity = 1;
      }

      scr.style.transform = `translate3d(0, 0, ${z.toFixed(1)}px) scale(${scale})`;
      scr.style.opacity = opacity.toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.transition = this.isDragging
        ? "none"
        : "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease";

      const grid = scr.querySelector(".zoom-grid");
      if (grid) {
        grid.style.opacity = isActive ? "1" : "0.35";
        grid.style.transition = "opacity 0.3s ease";
      }
    });

    this.dots.forEach((d, i) =>
      d.classList.toggle("active", i === Math.round(this.progress))
    );
  }
}

// ==================== 8. ВЕЕР (FAN) ====================
class FanPreview extends BasePreview {
  constructor({ viewport, pageDots, theme }) {
    super({ viewport, pageDots });
    this.theme = theme || {};
    this.sensitivity = 1.5;
    this.screens = [];
    this.dots = [];
    this.track = null;
  }

  render() {
    this.viewport.innerHTML = "";
    this.pageDots.innerHTML = "";
    this.screens = [];
    this.dots = [];

    this.viewport.style.background =
      (this.theme && this.theme.previewGradient) ||
      "linear-gradient(135deg,#1a0f00,#422006)";

    this.track = document.createElement("div");
    this.track.className = "fan-track";

    this.pages.forEach((page, idx) => {
      const screen = document.createElement("section");
      screen.className = "fan-screen";

      const appsHtml = page.apps.map((app) => `
        <div class="fan-app-item">
          <div class="fan-app-icon" style="background:${app.color}">${app.icon}</div>
          <span class="fan-app-name">${app.label}</span>
        </div>
      `).join("");

      screen.innerHTML = `<div class="fan-grid">${appsHtml}</div>`;
      this.track.appendChild(screen);
      this.screens.push(screen);

      const dot = document.createElement("span");
      dot.className = idx === 0 ? "fan-dot active" : "fan-dot";
      dot.addEventListener("pointerdown", (e) => {
        e.stopPropagation();
        this.targetIndex = idx;
      });
      this.pageDots.appendChild(dot);
      this.dots.push(dot);
    });

    this.viewport.appendChild(this.track);
    this.layout();
  }

  layout() {
    const base = this.progress;

    this.screens.forEach((scr, idx) => {
      const offset = idx - base;
      const abs = Math.abs(offset);
      const isActive = abs < 0.5;

      const rotateZ = offset * 6;
      const x = offset * 40;
      const y = -Math.abs(offset) * 20;
      const scale = 1 - Math.min(abs, 2) * 0.08;
      const opacity = isActive ? 1 : Math.max(0, 0.7 - abs * 0.25);

      scr.style.transform =
        `translate3d(${x.toFixed(1)}px, ${y.toFixed(1)}px, 0) rotateZ(${rotateZ.toFixed(1)}deg) scale(${scale})`;
      scr.style.transformOrigin = "50% 100%";
      scr.style.opacity = opacity.toFixed(2);
      scr.style.zIndex = String(20 - Math.round(abs * 10));
      scr.style.pointerEvents = isActive ? "auto" : "none";
      scr.style.transition = this.isDragging
        ? "none"
        : "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.45s ease";

      const grid = scr.querySelector(".fan-grid");
      if (grid) {
        grid.style.opacity = isActive ? "1" : "0.35";
        grid.style.transition = "opacity 0.3s ease";
      }
    });

    this.dots.forEach((d, i) =>
      d.classList.toggle("active", i === Math.round(this.progress))
    );
  }
}

// ==================== РЕНДЕР КАРТОЧКИ ====================
class ThemeCardRenderer {
  static dotsHtml(count) {
    return Array.from({ length: count })
      .map((_, i) => `<span class="${i === 0 ? "active" : ""}"></span>`)
      .join("");
  }

  static miniGrid(accent, bg) {
    return Array.from({length:9})
      .map(() => `<span style="background:${bg};border:1px solid ${accent}55"></span>`)
      .join("");
  }

  static cubePreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#38bdf8";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(56,189,248,0.15)";

    return `
      <div class="theme-preview theme-preview-cube" style="background:${gradient}">
        <div class="cube-preview-stage">
          <div class="cube-preview-face face-front" style="background:${cardBg};border-color:${accent}">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}33`)}</div>
          </div>
          <div class="cube-preview-face face-right" style="background:${cardBg};border-color:${accent}88">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}22`)}</div>
          </div>
        </div>
        <div class="ribbon-preview-dots">
          ${this.dotsHtml(DEFAULT_PAGES.length)}
        </div>
      </div>
    `;
  }

  static depthPreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#00f0ff";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(0,240,255,0.12)";

    return `
      <div class="theme-preview theme-preview-depth" style="background:${gradient}">
        <div class="depth-preview-stage">
          <div class="depth-preview-layer layer-back" style="background:${cardBg};border-color:${accent}33">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}22`)}</div>
          </div>
          <div class="depth-preview-layer layer-mid" style="background:${cardBg};border-color:${accent}66">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}44`)}</div>
          </div>
          <div class="depth-preview-layer layer-front" style="background:${cardBg};border-color:${accent}">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}88`)}</div>
          </div>
        </div>
        <div class="ribbon-preview-dots">
          ${this.dotsHtml(DEFAULT_PAGES.length)}
        </div>
      </div>
    `;
  }

  static platformsPreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#ff7a45";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(255,122,69,0.15)";

    return `
      <div class="theme-preview theme-preview-platforms" style="background:${gradient}">
        <div class="platforms-preview-stage">
          <div class="platforms-preview-layer layer-back" style="background:${cardBg};border-color:${accent}33">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}22`)}</div>
          </div>
          <div class="platforms-preview-layer layer-mid" style="background:${cardBg};border-color:${accent}66">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}44`)}</div>
          </div>
          <div class="platforms-preview-layer layer-front" style="background:${cardBg};border-color:${accent}">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}88`)}</div>
          </div>
        </div>
        <div class="ribbon-preview-dots">
          ${this.dotsHtml(DEFAULT_PAGES.length)}
        </div>
      </div>
    `;
  }

  static stackPreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#10b981";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(16,185,129,0.15)";

    return `
      <div class="theme-preview theme-preview-stack" style="background:${gradient}">
        <div class="stack-preview-stack">
          <div class="stack-preview-layer layer-3" style="background:${cardBg};border-color:${accent}33"></div>
          <div class="stack-preview-layer layer-2" style="background:${cardBg};border-color:${accent}66"></div>
          <div class="stack-preview-layer layer-1" style="background:${cardBg};border-color:${accent}">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}88`)}</div>
          </div>
        </div>
        <div class="ribbon-preview-dots">
          ${this.dotsHtml(DEFAULT_PAGES.length)}
        </div>
      </div>
    `;
  }

  static arcPreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#8b5cf6";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(139,92,246,0.15)";

    return `
      <div class="theme-preview theme-preview-arc" style="background:${gradient}">
        <div class="arc-preview-stage">
          <div class="arc-preview-layer layer-left" style="background:${cardBg};border-color:${accent}55">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}33`)}</div>
          </div>
          <div class="arc-preview-layer layer-center" style="background:${cardBg};border-color:${accent}">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}88`)}</div>
          </div>
          <div class="arc-preview-layer layer-right" style="background:${cardBg};border-color:${accent}55">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}33`)}</div>
          </div>
        </div>
        <div class="ribbon-preview-dots">
          ${this.dotsHtml(DEFAULT_PAGES.length)}
        </div>
      </div>
    `;
  }

  static flipPreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#0ea5e9";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(14,165,233,0.15)";

    return `
      <div class="theme-preview theme-preview-flip" style="background:${gradient}">
        <div class="flip-preview-stage">
          <div class="flip-preview-layer layer-back" style="background:${cardBg};border-color:${accent}55">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}33`)}</div>
          </div>
          <div class="flip-preview-layer layer-front" style="background:${cardBg};border-color:${accent}">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}88`)}</div>
          </div>
        </div>
        <div class="ribbon-preview-dots">
          ${this.dotsHtml(DEFAULT_PAGES.length)}
        </div>
      </div>
    `;
  }

  static zoomPreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#e11d48";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(225,29,72,0.15)";

    return `
      <div class="theme-preview theme-preview-zoom" style="background:${gradient}">
        <div class="zoom-preview-stage">
          <div class="zoom-preview-layer layer-small" style="background:${cardBg};border-color:${accent}55">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}33`)}</div>
          </div>
          <div class="zoom-preview-layer layer-big" style="background:${cardBg};border-color:${accent}">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}88`)}</div>
          </div>
        </div>
        <div class="ribbon-preview-dots">
          ${this.dotsHtml(DEFAULT_PAGES.length)}
        </div>
      </div>
    `;
  }

  static fanPreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#f59e0b";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(245,158,11,0.15)";

    return `
      <div class="theme-preview theme-preview-fan" style="background:${gradient}">
        <div class="fan-preview-stage">
          <div class="fan-preview-layer layer-left" style="background:${cardBg};border-color:${accent}55">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}33`)}</div>
          </div>
          <div class="fan-preview-layer layer-center" style="background:${cardBg};border-color:${accent}">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}88`)}</div>
          </div>
          <div class="fan-preview-layer layer-right" style="background:${cardBg};border-color:${accent}55">
            <div class="rp-grid">${this.miniGrid(accent, `${accent}33`)}</div>
          </div>
        </div>
        <div class="ribbon-preview-dots">
          ${this.dotsHtml(DEFAULT_PAGES.length)}
        </div>
      </div>
    `;
  }

  static genericPreview(theme) {
    const gradient = theme.previewGradient || "#1f2937";
    const accent = (theme.colors && theme.colors.accent) || "#38bdf8";
    const cardBg = (theme.colors && theme.colors.card) || "rgba(255,255,255,0.15)";
    const iconsHtml = Array.from({ length: 9 })
      .map(() => `<div class="preview-icon" style="background:${cardBg};border:1px solid ${accent}55"></div>`)
      .join("");

    return `
      <div class="theme-preview" style="background:${gradient}">
        <div class="theme-preview-inner">
          <div class="preview-icon-grid">${iconsHtml}</div>
        </div>
      </div>
    `;
  }

  static render(theme) {
    const type = theme.previewType || "cube";
    if (type === "depth") return this.depthPreview(theme);
    if (type === "platforms") return this.platformsPreview(theme);
    if (type === "stack") return this.stackPreview(theme);
    if (type === "arc") return this.arcPreview(theme);
    if (type === "flip") return this.flipPreview(theme);
    if (type === "zoom") return this.zoomPreview(theme);
    if (type === "fan") return this.fanPreview(theme);
    if (type === "generic") return this.genericPreview(theme);
    return this.cubePreview(theme);
  }
}

// ==================== ЭКРАН ТЕМ ====================
class ThemesScreen {
  constructor() {
    this.themes = [];
    this.currentId = "cube3d";
    this.activePreview = null;

    this.grid = document.getElementById("themesGrid");
    this.closeBtn = document.getElementById("closeBtn");
    this.fsPreview = document.getElementById("fullscreenPreview");
    this.backBtn = document.getElementById("backBtn");
    this.fsThemeName = document.getElementById("fsThemeName");
    this.applyBtn = document.getElementById("applyBtn");

    this.closeBtn.addEventListener("click", () => {
      if (window.AndroidBridge && window.AndroidBridge.closeThemes) {
        window.AndroidBridge.closeThemes();
      } else {
        history.back();
      }
    });

    this.backBtn.addEventListener("click", () => this.closeFullscreen());

    if (this.applyBtn) {
      this.applyBtn.addEventListener("click", () => {
        const theme = this.themes.find((t) => t.id === this.currentId);
        if (!theme) {
          console.warn("Тема не выбрана");
          return;
        }
        this.applyTheme(theme);
        console.log("Тема применена:", theme.id);
      });
    }

    this.load();
  }

  async load() {
    try {
      const res = await fetch("themes.json");
      this.themes = await res.json();
    } catch (e) {
      console.error("Не удалось загрузить темы:", e);
      this.themes = [];
    }

    try {
      if (window.AndroidBridge && window.AndroidBridge.getAppliedThemeId) {
        const id = window.AndroidBridge.getAppliedThemeId();
        if (id) this.currentId = id;
      }
    } catch (e) {
      console.error(e);
    }

    this.render();
  }

  render() {
    this.grid.innerHTML = "";

    this.themes.forEach((theme) => {
      const card = document.createElement("div");
      card.className = "theme-card";
      if (theme.id === this.currentId) card.classList.add("selected");

      const previewHtml = ThemeCardRenderer.render(theme);

      card.innerHTML = `
        ${previewHtml}
        <div class="theme-name">${theme.name}</div>
        <button class="expand-btn" data-expand="${theme.id}">Развернуть</button>
      `;

      card.querySelector(".expand-btn").addEventListener("click", (e) => {
        e.stopPropagation();
        this.openFullscreen(theme, card);
      });

      // Клик по карточке — только выбор
      card.addEventListener("click", () => {
        this.currentId = theme.id;
        this.render();
      });

      this.grid.appendChild(card);
    });
  }

  applyTheme(theme) {
    this.currentId = theme.id;
    if (window.AndroidBridge && window.AndroidBridge.applyTheme) {
      try {
        window.AndroidBridge.applyTheme(JSON.stringify(theme));
      } catch (e) {
        console.error(e);
      }
    }
    this.render();
  }

  openFullscreen(theme, card) {
    const rect = card.getBoundingClientRect();
    const vw = window.innerWidth;
    const vh = window.innerHeight;
    const cx = rect.left + rect.width / 2;
    const cy = rect.top + rect.height / 2;
    const scaleX = rect.width / vw;
    const scaleY = rect.height / vh;
    const startScale = Math.max(scaleX, scaleY);
    const dx = cx - vw / 2;
    const dy = cy - vh / 2;

    const type = theme.previewType || "cube";

    if (this.activePreview) {
      this.activePreview.stop();
      this.activePreview = null;
    }

    const fsViewport = document.getElementById("fsViewport");
    const fsPageDots = document.getElementById("fsPageDots");
    fsViewport.innerHTML = "";
    fsPageDots.innerHTML = "";
    fsViewport.style.background = "";

    let viewportClass, dotsClass, previewClass;

    if (type === "depth") {
      viewportClass = "depth-viewport";
      dotsClass = "depth-page-dots";
      previewClass = DepthPreview;
    } else if (type === "platforms") {
      viewportClass = "platforms-viewport";
      dotsClass = "platforms-page-dots";
      previewClass = PlatformsPreview;
    } else if (type === "stack") {
      viewportClass = "stack-viewport";
      dotsClass = "stack-page-dots";
      previewClass = StackPreview;
    } else if (type === "arc") {
      viewportClass = "arc-viewport";
      dotsClass = "arc-page-dots";
      previewClass = ArcPreview;
    } else if (type === "flip") {
      viewportClass = "flip-viewport";
      dotsClass = "flip-page-dots";
      previewClass = FlipPreview;
    } else if (type === "zoom") {
      viewportClass = "zoom-viewport";
      dotsClass = "zoom-page-dots";
      previewClass = ZoomPreview;
    } else if (type === "fan") {
      viewportClass = "fan-viewport";
      dotsClass = "fan-page-dots";
      previewClass = FanPreview;
    } else {
      viewportClass = "fs-viewport";
      dotsClass = "fs-page-dots";
      previewClass = null;
    }

    fsViewport.className = viewportClass;
    fsPageDots.className = dotsClass;

    this.fsPreview.hidden = false;
    this.fsPreview.classList.remove("open");
    this.fsThemeName.textContent = theme.name;

    // macOS-style разворот
    this.fsPreview.style.transition = "none";
    this.fsPreview.style.transformOrigin = "50% 50%";
    this.fsPreview.style.transform = `translate(${dx}px, ${dy}px) scale(${startScale})`;
    this.fsPreview.style.borderRadius = "18px";
    this.fsPreview.style.opacity = "0";
    this.fsPreview.style.filter = "blur(6px)";
    void this.fsPreview.offsetWidth;

    this.fsPreview.style.transition =
      "transform 0.6s cubic-bezier(0.22, 1, 0.36, 1), " +
      "border-radius 0.6s cubic-bezier(0.22, 1, 0.36, 1), " +
      "opacity 0.35s ease, filter 0.45s ease";

    requestAnimationFrame(() => {
      this.fsPreview.style.transform = "translate(0px, 0px) scale(1)";
      this.fsPreview.style.borderRadius = "0px";
      this.fsPreview.style.opacity = "1";
      this.fsPreview.style.filter = "blur(0px)";
      this.fsPreview.classList.add("open");
    });

    const scan = document.createElement("div");
    scan.className = "fs-scan play";
    document.body.appendChild(scan);
    const pulse = document.createElement("div");
    pulse.className = "fs-pulse play";
    document.body.appendChild(pulse);
    setTimeout(() => { scan.remove(); pulse.remove(); }, 600);

    if (previewClass) {
      this.activePreview = new previewClass({
        viewport: fsViewport,
        pageDots: fsPageDots,
        theme
      });
      this.activePreview.start();
    } else {
      fsViewport.innerHTML = `
        <div class="fs-parallax-art" id="fsParallaxArt"></div>
        <div class="fs-art-vignette"></div>
        <div class="fs-prism" id="fsPrism"></div>
      `;
      this.activePreview = new CubePreview({
        viewport: fsViewport,
        prism: document.getElementById("fsPrism"),
        pageDots: fsPageDots,
        parallaxArt: document.getElementById("fsParallaxArt")
      });
      this.activePreview.start();
    }

    document.body.classList.add("fs-open");
  }

  closeFullscreen() {
    if (this.activePreview) {
      this.activePreview.stop();
      this.activePreview = null;
    }

    const fsViewport = document.getElementById("fsViewport");
    const fsPageDots = document.getElementById("fsPageDots");
    if (fsViewport) {
      fsViewport.innerHTML = "";
      fsViewport.style.background = "";
    }
    if (fsPageDots) fsPageDots.innerHTML = "";

    this.fsPreview.style.transition =
      "transform 0.42s cubic-bezier(0.4, 0, 0.2, 1), " +
      "opacity 0.35s ease, filter 0.35s ease, border-radius 0.42s ease";

    this.fsPreview.style.transform = "scale(0.85)";
    this.fsPreview.style.opacity = "0";
    this.fsPreview.style.filter = "blur(10px)";

    this.fsPreview.classList.remove("open");
    document.body.classList.remove("fs-open");

    setTimeout(() => {
      this.fsPreview.hidden = true;
      this.fsPreview.style.transform = "";
      this.fsPreview.style.opacity = "";
      this.fsPreview.style.filter = "";
      this.fsPreview.style.borderRadius = "";
      this.fsPreview.style.transition = "";
    }, 440);
  }
}

document.addEventListener("DOMContentLoaded", () => new ThemesScreen());