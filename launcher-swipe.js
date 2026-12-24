(function (global) {
  "use strict";

  if (global.LauncherSwipe) return;

  const { BasePreview, isDnDActive } = global.LauncherCore;

  function bind(ctrl) {
    unbind(ctrl);
    if (!ctrl || !ctrl.viewport) return;

    ctrl._bound.start = (x, y) => {
      if (isDnDActive() || ctrl.pages.length <= 1) return;
      ctrl.startX = x;
      ctrl.startY = y;
      ctrl.swipeLocked = false;
      ctrl.isDragging = false;
      ctrl.lastX = x;
      ctrl.lastTime = performance.now();
      ctrl.velocityX = 0;
      ctrl.startProgress = ctrl.progress;
    };

    ctrl._bound.move = (x, y) => {
      if (isDnDActive()) {
        ctrl.resetGesture();
        return;
      }
      const dx = x - ctrl.startX;
      const dy = y - ctrl.startY;
      if (!ctrl.swipeLocked) {
        if (Math.hypot(dx, dy) < 12) return;
        if (Math.abs(dx) > Math.abs(dy) * 1.35) {
          ctrl.swipeLocked = true;
          ctrl.isDragging = true;
        } else {
          return;
        }
      }
      if (!ctrl.isDragging) return;

      const now = performance.now();
      const dt = Math.max(now - ctrl.lastTime, 1);
      ctrl.velocityX = (x - ctrl.lastX) / dt;
      ctrl.lastX = x;
      ctrl.lastTime = now;

      const width = ctrl.viewport.clientWidth || 360;
      const delta = -(dx / width) * ctrl.sensitivity;
      const maxIdx = Math.max(0, ctrl.pages.length - 1);
      ctrl.progress = BasePreview.clamp(ctrl.startProgress + delta, 0, maxIdx);
      ctrl.layout();
    };

    ctrl._bound.end = () => {
      const wasDragging = ctrl.isDragging;
      ctrl.isDragging = false;
      ctrl.swipeLocked = false;
      if (!wasDragging) return;

      const max = Math.max(0, ctrl.pages.length - 1);
      if (isDnDActive()) {
        ctrl.targetIndex = BasePreview.clamp(Math.round(ctrl.progress), 0, max);
        return;
      }

      const moved = ctrl.progress - ctrl.startProgress;
      const baseIndex = Math.round(ctrl.startProgress);

      if (ctrl.velocityX < -0.25 || moved > 0.18) {
        ctrl.targetIndex = BasePreview.clamp(baseIndex + 1, 0, max);
      } else if (ctrl.velocityX > 0.25 || moved < -0.18) {
        ctrl.targetIndex = BasePreview.clamp(baseIndex - 1, 0, max);
      } else {
        ctrl.targetIndex = BasePreview.clamp(Math.round(ctrl.progress), 0, max);
      }
    };

    ctrl._bound.onTouchStart = (e) => {
      if (!isDnDActive() && e.touches && e.touches.length === 1) {
        ctrl._bound.start(e.touches[0].clientX, e.touches[0].clientY);
      }
    };

    ctrl._bound.onTouchMove = (e) => {
      if (isDnDActive()) {
        ctrl.resetGesture();
        return;
      }
      if (e.touches && e.touches.length === 1) {
        ctrl._bound.move(e.touches[0].clientX, e.touches[0].clientY);
        if (ctrl.isDragging && e.cancelable) e.preventDefault();
      }
    };

    ctrl._bound.onMouseDown = (e) => {
      if (e.button === 0 && !isDnDActive()) ctrl._bound.start(e.clientX, e.clientY);
    };

    ctrl._bound.onMouseMove = (e) => {
      if (isDnDActive()) {
        ctrl.resetGesture();
        return;
      }
      if (ctrl.swipeLocked || ctrl.isDragging) ctrl._bound.move(e.clientX, e.clientY);
    };

    ctrl.viewport.addEventListener("touchstart", ctrl._bound.onTouchStart, { passive: true });
    ctrl.viewport.addEventListener("touchmove", ctrl._bound.onTouchMove, { passive: false });
    ctrl.viewport.addEventListener("touchend", ctrl._bound.end, { passive: true });
    ctrl.viewport.addEventListener("touchcancel", ctrl._bound.end, { passive: true });
    ctrl.viewport.addEventListener("mousedown", ctrl._bound.onMouseDown);
    global.addEventListener("mousemove", ctrl._bound.onMouseMove);
    global.addEventListener("mouseup", ctrl._bound.end);
  }

  function unbind(ctrl) {
    if (!ctrl || !ctrl.viewport || !ctrl._bound || !ctrl._bound.onTouchStart) return;
    ctrl.viewport.removeEventListener("touchstart", ctrl._bound.onTouchStart);
    ctrl.viewport.removeEventListener("touchmove", ctrl._bound.onTouchMove);
    ctrl.viewport.removeEventListener("touchend", ctrl._bound.end);
    ctrl.viewport.removeEventListener("touchcancel", ctrl._bound.end);
    ctrl.viewport.removeEventListener("mousedown", ctrl._bound.onMouseDown);
    global.removeEventListener("mousemove", ctrl._bound.onMouseMove);
    global.removeEventListener("mouseup", ctrl._bound.end);
    ctrl._bound = {};
  }

  function startLoop(ctrl) {
    const tick = () => {
      if (!ctrl.running) return;
      if (isDnDActive()) {
        ctrl.isDragging = false;
        ctrl.swipeLocked = false;
      } else if (!ctrl.isDragging) {
        ctrl.progress += (ctrl.targetIndex - ctrl.progress) * 0.11;
        if (Math.abs(ctrl.targetIndex - ctrl.progress) < 0.001) {
          ctrl.progress = ctrl.targetIndex;
        }
      }
      ctrl.layout();
      ctrl._rafId = requestAnimationFrame(tick);
    };
    ctrl._rafId = requestAnimationFrame(tick);
  }

  global.LauncherSwipe = { bind, unbind, startLoop };
})(window);
