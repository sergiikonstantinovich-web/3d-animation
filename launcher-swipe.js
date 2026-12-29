(function (global) {
  "use strict";
  if (global.LauncherSwipe) return;
  const { BasePreview, isDnDActive } = global.LauncherCore;
  // A MediaQueryList tracks OS preference changes without constructing a new
  // query for every pointer event.
  const motionPreference = global.matchMedia?.("(prefers-reduced-motion: reduce)");
  const reducedMotion = ctrl => Boolean(ctrl.theme?.reducedMotion || motionPreference?.matches);

  function startLoop(ctrl) {
    if (!ctrl.running || ctrl._rafId != null || ctrl.isDragging || document.hidden) return;
    const reduced = reducedMotion(ctrl);
    if (reduced || Math.abs(ctrl.targetIndex - ctrl.progress) < .001) {
      if (ctrl.progress !== ctrl.targetIndex) { ctrl.progress = ctrl.targetIndex; ctrl.layout(); }
      return;
    }
    let last = null;
    const tick = now => {
      ctrl._rafId = null;
      if (!ctrl.running || ctrl.isDragging || document.hidden) return;
      if (isDnDActive()) {
        ctrl.progress = ctrl.targetIndex;
        ctrl.layout();
        return;
      }
      // Use elapsed time instead of stretching the transition after a dropped frame.
      const dt = last == null ? 16.67 : Math.min(120, Math.max(0, now-last));
      last = now;
      const easing = 1 - Math.pow(0.89, dt / 16.67);
      ctrl.progress += (ctrl.targetIndex - ctrl.progress) * easing;
      if (Math.abs(ctrl.targetIndex - ctrl.progress) < .001) ctrl.progress = ctrl.targetIndex;
      ctrl.layout();
      if (ctrl.progress !== ctrl.targetIndex) ctrl._rafId = requestAnimationFrame(tick);
    };
    ctrl._rafId = requestAnimationFrame(tick);
  }

  function unbind(ctrl) {
    if (!ctrl?._bound?.down) return;
    ctrl.cancelDragFrame();
    ctrl.viewport.removeEventListener("pointerdown", ctrl._bound.down);
    global.removeEventListener("pointermove", ctrl._bound.move);
    global.removeEventListener("pointerup", ctrl._bound.up);
    global.removeEventListener("pointercancel", ctrl._bound.cancel);
    global.removeEventListener("resize", ctrl._bound.resize);
    document.removeEventListener("visibilitychange", ctrl._bound.visibility);
    ctrl._bound = {};
  }

  function bind(ctrl) {
    unbind(ctrl);
    let pointer = null, direction = null;
    const b = ctrl._bound;
    b.down = e => {
      if (!e.isPrimary || e.button !== 0 || isDnDActive()) return;
      if (ctrl._rafId != null) { cancelAnimationFrame(ctrl._rafId); ctrl._rafId = null; }
      ctrl.cancelDragFrame();
      ctrl.measureViewport();
      pointer = e.pointerId; direction = null;
      ctrl.startX = ctrl.lastX = e.clientX; ctrl.startY = e.clientY;
      ctrl.startProgress = ctrl.progress; ctrl.dragProgress=ctrl.progress; ctrl.lastTime = performance.now();
      ctrl.velocityX = 0; ctrl.isDragging = false; ctrl.swipeLocked = false;
    };
    b.move = e => {
      if (e.pointerId !== pointer) return;
      if (isDnDActive()) { ctrl.cancelDragFrame(); ctrl.isDragging = ctrl.swipeLocked = false; pointer = null; direction = null; return; }
      const dx = e.clientX - ctrl.startX, dy = e.clientY - ctrl.startY;
      if (!direction && Math.hypot(dx,dy) >= 12) direction = Math.abs(dx) > Math.abs(dy)*1.3 ? "x" : Math.abs(dy)>Math.abs(dx)*1.3 ? "y" : null;
      if (direction !== "x" || ctrl.pages.length<=1) return;
      ctrl.swipeLocked = ctrl.isDragging = true;
      const now=performance.now(), dt=Math.max(now-ctrl.lastTime,1);
      ctrl.velocityX = (e.clientX-ctrl.lastX)/dt; ctrl.lastX=e.clientX; ctrl.lastTime=now;
      const nextProgress=BasePreview.clamp(ctrl.startProgress - dx/ctrl.viewportWidth*ctrl.sensitivity,0,ctrl.pages.length-1);
      ctrl.dragProgress=nextProgress;
      if (!reducedMotion(ctrl) && ctrl._dragRafId == null) {
        // Touch events can arrive faster than display refresh. Sample the latest
        // position only once per frame, instead of repainting on every event.
        ctrl._dragRafId = requestAnimationFrame(() => {
          ctrl._dragRafId = null;
          if (!ctrl.running || !ctrl.isDragging || isDnDActive() || document.hidden) return;
          if (ctrl.progress !== ctrl.dragProgress) {
            ctrl.progress = ctrl.dragProgress;
            ctrl.layout();
          }
        });
      }
    };
    function end(e, cancelled) {
      if (e.pointerId !== pointer) return;
      const wasDragging=ctrl.isDragging;
      const dy=e.clientY-ctrl.startY, dx=e.clientX-ctrl.startX;
      pointer = null;
      ctrl.cancelDragFrame();
      ctrl.isDragging=ctrl.swipeLocked=false;
      if (wasDragging) {
        // Flush any final sample before starting the existing settling curve.
        if (!reducedMotion(ctrl) && !isDnDActive() && !document.hidden && ctrl.progress !== ctrl.dragProgress) {
          ctrl.progress = ctrl.dragProgress;
          ctrl.layout();
        }
        global.__launcherSwipeSuppressUntil = performance.now()+250;
        const max=Math.max(0, ctrl.pages.length-1), base=Math.round(ctrl.startProgress), moved=ctrl.dragProgress-ctrl.startProgress;
        const velocity=performance.now()-ctrl.lastTime<100 ? ctrl.velocityX : 0;
        let next=Math.round(ctrl.dragProgress);
        if (!cancelled && !isDnDActive()) {
          if (velocity<-.25 || moved>.18) next=base+1;
          else if (velocity>.25 || moved<-.18) next=base-1;
        }
        ctrl.targetIndex=BasePreview.clamp(next,0,max);
      } else {
        if (!cancelled && direction==="y" && Math.abs(dy)>65 && Math.abs(dy)>Math.abs(dx)*1.4 && !isDnDActive()) {
          global.__launcherSwipeSuppressUntil=performance.now()+250;
          ctrl.viewport.dispatchEvent(new CustomEvent("launcher:verticalswipe",{detail:{direction:dy>0?"down":"up"}}));
        }
        startLoop(ctrl);
      }
      direction=null;
    }
    b.up = e => end(e,false);
    b.cancel = e => end(e,true);
    b.resize = () => { if (ctrl.running) { ctrl.measureViewport(); ctrl.layout(); } };
    b.visibility = () => {
      if (document.hidden) {
        if (ctrl._rafId != null) cancelAnimationFrame(ctrl._rafId);
        ctrl.cancelDragFrame();
        ctrl._rafId = null; ctrl.isDragging = ctrl.swipeLocked = false; pointer = null;
      } else { ctrl.measureViewport(); ctrl.layout(); startLoop(ctrl); }
    };
    ctrl.viewport.addEventListener("pointerdown",b.down);
    global.addEventListener("pointermove",b.move,{passive:true});
    global.addEventListener("pointerup",b.up);
    global.addEventListener("pointercancel",b.cancel);
    global.addEventListener("resize",b.resize);
    document.addEventListener("visibilitychange",b.visibility);
  }

  global.LauncherSwipe = { bind, unbind, startLoop };
})(window);
