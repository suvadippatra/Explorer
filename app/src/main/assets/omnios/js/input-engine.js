/**
 * OmniOS Precision Input Engine
 *
 * Enhances mouse, remote touchpad, and hardware keyboard handling across all
 * resolution presets (Auto, 720p, 900p, 1080p, 1440p, 4K):
 * - Resolution-stage-aware virtual cursor bounds & coordinate mapping
 * - 0.92-friction kinetic momentum scrolling for remote touchpad flick gestures
 * - Reliable 280ms double-click synthesis on remote clicks
 * - Normalized drag/resize pointer delta conversion under fixed-resolution scaling
 * - Global desktop keyboard shortcut dispatcher (Alt+Tab, Ctrl+Space, Ctrl+Alt+Arrows, Escape)
 */
window.OmniOS = window.OmniOS || {};

(function (OmniOS) {
  'use strict';

  OmniOS.InputEngine = {
    _initialized: false,
    _scrollVelX: 0,
    _scrollVelY: 0,
    _scrollTarget: null,
    _scrollRaf: null,
    _lastTapTime: 0,
    _lastTapX: 0,
    _lastTapY: 0,
    _lastTapTarget: null,
    DOUBLE_CLICK_MS: 280,
    DOUBLE_CLICK_DIST: 18,
    SCROLL_FRICTION: 0.92,

    init() {
      if (this._initialized) return;
      this._initialized = true;

      this._patchRemoteSynthesizer();
      this._patchSnapHelper();
      this._bindGlobalShortcuts();
    },

    getStageScale() {
      return OmniOS.ResolutionStage?.getScale?.() || 1;
    },

    getLogicalBounds() {
      if (OmniOS.ResolutionStage?.getLogicalSize) {
        return OmniOS.ResolutionStage.getLogicalSize();
      }
      return {
        width: window.innerWidth || 1280,
        height: window.innerHeight || 720
      };
    },

    clientToLogical(clientX, clientY) {
      if (OmniOS.ResolutionStage?.clientToStage) {
        return OmniOS.ResolutionStage.clientToStage(clientX, clientY);
      }
      return { x: clientX, y: clientY };
    },

    scaleDelta(rawDx, rawDy) {
      const s = this.getStageScale();
      if (Math.abs(s - 1) < 0.001) return { dx: rawDx, dy: rawDy };
      return { dx: rawDx / s, dy: rawDy / s };
    },

    /**
     * Smooth kinetic momentum scrolling (0.92 decay) for remote touchpad two-finger scroll.
     */
    injectKineticScroll(targetEl, deltaX, deltaY) {
      if (!targetEl) return;
      this._scrollTarget = targetEl;
      this._scrollVelX = Math.max(-120, Math.min(120, this._scrollVelX * 0.4 + deltaX * 0.65));
      this._scrollVelY = Math.max(-120, Math.min(120, this._scrollVelY * 0.4 + deltaY * 0.65));

      if (!this._scrollRaf) {
        const step = () => {
          this._scrollRaf = null;
          if (!this._scrollTarget || !document.body.contains(this._scrollTarget)) {
            this._scrollVelX = 0;
            this._scrollVelY = 0;
            return;
          }
          if (Math.abs(this._scrollVelX) < 0.45 && Math.abs(this._scrollVelY) < 0.45) {
            this._scrollVelX = 0;
            this._scrollVelY = 0;
            return;
          }

          if (this._scrollTarget.classList?.contains('omni-browser-live-surface') ||
              this._scrollTarget.closest?.('.omni-browser-live-surface')) {
            const surf = this._scrollTarget.closest?.('.omni-browser-live-surface') || this._scrollTarget;
            surf.dispatchEvent(new WheelEvent('wheel', {
              bubbles: true,
              cancelable: true,
              deltaX: this._scrollVelX,
              deltaY: this._scrollVelY,
              deltaMode: 0
            }));
          } else {
            this._scrollTarget.scrollLeft += this._scrollVelX;
            this._scrollTarget.scrollTop += this._scrollVelY;
          }

          this._scrollVelX *= this.SCROLL_FRICTION;
          this._scrollVelY *= this.SCROLL_FRICTION;
          this._scrollRaf = requestAnimationFrame(step);
        };
        this._scrollRaf = requestAnimationFrame(step);
      }
    },

    cancelKineticScroll() {
      this._scrollVelX = 0;
      this._scrollVelY = 0;
      if (this._scrollRaf) {
        cancelAnimationFrame(this._scrollRaf);
        this._scrollRaf = null;
      }
    },

    /**
     * Synthesizes a reliable dblclick if two taps land within 280ms and 18px.
     */
    trackTapForDoubleClick(targetEl, stageX, stageY) {
      if (!targetEl) return false;
      const now = performance.now();
      const dist = Math.hypot(stageX - this._lastTapX, stageY - this._lastTapY);
      const sameTarget = this._lastTapTarget === targetEl ||
        (this._lastTapTarget && targetEl.contains?.(this._lastTapTarget)) ||
        (this._lastTapTarget && this._lastTapTarget.contains?.(targetEl));

      if (sameTarget && (now - this._lastTapTime) <= this.DOUBLE_CLICK_MS && dist <= this.DOUBLE_CLICK_DIST) {
        this._lastTapTime = 0;
        const clientPt = OmniOS.ResolutionStage?.stageToClient
          ? OmniOS.ResolutionStage.stageToClient(stageX, stageY)
          : { x: stageX, y: stageY };
        try {
          targetEl.dispatchEvent(new MouseEvent('dblclick', {
            bubbles: true,
            cancelable: true,
            view: window,
            clientX: clientPt.x,
            clientY: clientPt.y,
            button: 0,
            detail: 2
          }));
        } catch (_) {}
        return true;
      }

      this._lastTapTime = now;
      this._lastTapX = stageX;
      this._lastTapY = stageY;
      this._lastTapTarget = targetEl;
      return false;
    },

    _patchRemoteSynthesizer() {
      const synth = OmniOS.RemoteInputSynthesizer;
      if (!synth || synth._inputEnginePatched) return;
      synth._inputEnginePatched = true;

      // Ensure virtual cursor stays clamped to logical resolution stage instead of raw window size
      const origUpdatePos = synth.updateCursorPosition?.bind(synth);
      if (origUpdatePos) {
        synth.updateCursorPosition = (dx, dy, speedMultiplier, isPreScaled = false) => {
          const bounds = this.getLogicalBounds();
          const mult = (typeof speedMultiplier === 'number' && !Number.isNaN(speedMultiplier)) ? speedMultiplier : 1.0;
          let accel = 1.0;
          if (!isPreScaled) {
            const mag = Math.hypot(dx, dy);
            if (mag < 1.8) {
              accel = 0.80;
            } else if (mag > 6.5) {
              accel = Math.min(1.90, 1.0 + (mag - 6.5) * 0.05);
            }
          }
          const scaledDx = dx * mult * accel;
          const scaledDy = dy * mult * accel;
          synth._lastDx = scaledDx;
          synth.cursorX = Math.max(0, Math.min(bounds.width - 2, synth.cursorX + scaledDx));
          synth.cursorY = Math.max(0, Math.min(bounds.height - 2, synth.cursorY + scaledDy));

          // Preserve shake-to-locate detection
          if (Math.abs(scaledDx) >= 14) {
            const now = performance.now();
            const sign = scaledDx > 0 ? 1 : -1;
            if (now - synth._shakeWindowStart > 440) {
              synth._shakeWindowStart = now;
              synth._shakeFlips = 0;
              synth._lastMoveSign = sign;
            } else if (sign !== synth._lastMoveSign) {
              synth._shakeFlips++;
              synth._lastMoveSign = sign;
              if (synth._shakeFlips >= 3) {
                synth._shakeFlips = 0;
                const el = synth.ensureCursorElement();
                if (el) {
                  if (synth._cursorInnerEl) synth._cursorInnerEl.style.transform = '';
                  el.classList.add('shake-locate');
                  clearTimeout(synth._shakeTimer);
                  synth._shakeTimer = setTimeout(() => el.classList.remove('shake-locate'), 760);
                }
              }
            }
          }
        };
      }

      // Wrap element hit-testing under fixed resolution scaling (elementFromPoint takes viewport coords)
      const origHit = synth.getElementAtCursor?.bind(synth);
      if (origHit) {
        synth.getElementAtCursor = () => {
          const scale = this.getStageScale();
          if (Math.abs(scale - 1) < 0.001) return origHit();
          const pt = OmniOS.ResolutionStage.stageToClient(synth.cursorX, synth.cursorY);
          const cursorEl = synth._cursorEl || document.getElementById('omnios-virtual-cursor');
          if (cursorEl) cursorEl.style.visibility = 'hidden';
          let hit = null;
          try {
            hit = document.elementFromPoint(pt.x, pt.y);
          } catch (_) {}
          if (cursorEl) cursorEl.style.visibility = '';
          return hit;
        };
      }

      // Re-clamp cursor when resolution changes
      window.addEventListener('omnios:resolution-changed', () => {
        const b = this.getLogicalBounds();
        synth.cursorX = Math.max(0, Math.min(b.width - 2, synth.cursorX));
        synth.cursorY = Math.max(0, Math.min(b.height - 2, synth.cursorY));
      });
    },

    _patchSnapHelper() {
      const snap = OmniOS.SnapHelper;
      if (!snap || snap._stagePatched) return;
      snap._stagePatched = true;

      snap._getContainerBounds = () => {
        const container = document.getElementById('window-container') || document.getElementById('desktop');
        const rect = container ? container.getBoundingClientRect() : { left: 0, top: 0 };
        const scale = this.getStageScale();
        const area = window.omniClient?.getSafeWorkArea
          ? window.omniClient.getSafeWorkArea({ includeDockMargin: false })
          : { left: 0, top: 0, width: this.getLogicalBounds().width, height: this.getLogicalBounds().height };
        return {
          originX: rect.left,
          originY: rect.top,
          scale,
          availW: Math.max(320, area.width),
          availH: Math.max(240, area.height)
        };
      };

      const origCompute = snap.computeSnapTarget.bind(snap);
      snap.computeSnapTarget = (clientX, clientY) => {
        const b = snap._getContainerBounds();
        const relX = (clientX - b.originX) / (b.scale || 1);
        const relY = (clientY - b.originY) / (b.scale || 1);

        const nearLeft = relX <= snap.EDGE_THRESHOLD;
        const nearRight = relX >= b.availW - snap.EDGE_THRESHOLD;
        const nearTop = relY <= snap.EDGE_THRESHOLD;
        const nearBottom = relY >= b.availH - snap.EDGE_THRESHOLD;

        const inTopCornerBand = relY <= snap.CORNER_THRESHOLD;
        const inBottomCornerBand = relY >= b.availH - snap.CORNER_THRESHOLD;
        const inLeftCornerBand = relX <= snap.CORNER_THRESHOLD;
        const inRightCornerBand = relX >= b.availW - snap.CORNER_THRESHOLD;

        const halfW = Math.round(b.availW / 2);
        const halfH = Math.round(b.availH / 2);

        if ((nearLeft && inTopCornerBand) || (nearTop && inLeftCornerBand)) {
          return { zone: 'top_left', label: 'Top-Left', x: 0, y: 0, width: halfW, height: halfH };
        }
        if ((nearRight && inTopCornerBand) || (nearTop && inRightCornerBand)) {
          return { zone: 'top_right', label: 'Top-Right', x: halfW, y: 0, width: b.availW - halfW, height: halfH };
        }
        if ((nearLeft && inBottomCornerBand) || (nearBottom && inLeftCornerBand)) {
          return { zone: 'bottom_left', label: 'Bottom-Left', x: 0, y: halfH, width: halfW, height: b.availH - halfH };
        }
        if ((nearRight && inBottomCornerBand) || (nearBottom && inRightCornerBand)) {
          return { zone: 'bottom_right', label: 'Bottom-Right', x: halfW, y: halfH, width: b.availW - halfW, height: b.availH - halfH };
        }
        if (nearLeft) {
          return { zone: 'left_half', label: 'Left Half', x: 0, y: 0, width: halfW, height: b.availH };
        }
        if (nearRight) {
          return { zone: 'right_half', label: 'Right Half', x: halfW, y: 0, width: b.availW - halfW, height: b.availH };
        }
        if (nearTop) {
          return { zone: 'maximize', label: 'Maximize', x: 0, y: 0, width: b.availW, height: b.availH };
        }
        return null;
      };
      void origCompute;
    },

    _bindGlobalShortcuts() {
      document.addEventListener('keydown', (e) => {
        const tag = (e.target?.tagName || '').toLowerCase();
        const isTyping = tag === 'input' || tag === 'textarea' || Boolean(e.target?.isContentEditable);

        // Ctrl+Space or Meta+Space -> Spotlight Global Search
        if ((e.ctrlKey || e.metaKey) && !e.altKey && e.code === 'Space') {
          e.preventDefault();
          OmniOS.OSMultitasking?.toggleSpotlight?.();
          return;
        }

        // Alt+Tab -> Window Switcher HUD
        if (e.altKey && e.key === 'Tab') {
          e.preventDefault();
          OmniOS.OSMultitasking?.cycleAltTab?.(e.shiftKey ? -1 : 1);
          return;
        }

        // Ctrl+Alt+Left / Right -> Switch Virtual Desktop Workspace
        if (e.ctrlKey && e.altKey && (e.key === 'ArrowLeft' || e.key === 'ArrowRight')) {
          e.preventDefault();
          const ws = OmniOS.Workspaces;
          if (ws) {
            const next = Math.max(1, Math.min(3, (ws.activeWorkspace || 1) + (e.key === 'ArrowRight' ? 1 : -1)));
            (ws.switchTo || ws.switchWorkspace)?.call(ws, next);
          }
          return;
        }

        // Escape -> Dismiss topmost OS overlay cleanly
        if (e.key === 'Escape' && !isTyping) {
          OmniOS.OSMultitasking?.dismissTopOverlay?.();
        }
      });

      document.addEventListener('keyup', (e) => {
        if (e.key === 'Alt') {
          OmniOS.OSMultitasking?.commitAltTab?.();
        }
      });
    }
  };

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', () => OmniOS.InputEngine.init());
  } else {
    OmniOS.InputEngine.init();
  }
})(window.OmniOS);
