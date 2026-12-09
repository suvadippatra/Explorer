/**
 * OmniOS Advanced Desktop Features:
 * 1. Three-Stage Boot Controller (3-dot dance -> 4-dot Assistant bounce -> Samsung DeX Horizontal Light Sweep)
 * 2. 60fps Remote Touchpad & Keyboard Input Synthesizer (#omnios-virtual-cursor)
 * 3. Edge & Quadrant Window Snapping Helper (#snap-preview-overlay)
 * 4. 3D Page-Curl PDF Viewer, Office & Slides (DOCX/PPTX/XLSX) Presentation Viewer, and Cast Browser App
 */
window.OmniOS = window.OmniOS || {};

// ============================================================================
// 1. TWO-STAGE TEXT-FREE DEX GEOMETRIC BOOT CONTROLLER + CHOREOGRAPHED FADE-IN
// ============================================================================
OmniOS.BootController = {
    isBuiltInPreview: false,
    isMiniAppHost: false,
    bootCompleted: false,
    bootAnimating: false,

    init() {
        const params = new URLSearchParams(window.location.search);
        const mode = params.get('mode') || '';
        this.isBuiltInPreview = mode === 'builtin_screen';
        this.isMiniAppHost = mode === 'miniapp_host';
        const stage = document.getElementById('omnios-boot-stage');
        if (!stage) return;

        if (this.isBuiltInPreview || this.isMiniAppHost) {
            this.bootCompleted = true;
            document.body.classList.remove('omnios-preboot');
            stage.classList.add('hidden');
            stage.style.display = 'none';
            return;
        }

        document.body.classList.add('omnios-preboot');
        stage.classList.remove('hidden', 'dissolving');
        stage.style.display = 'flex';

        const pWait = document.getElementById('boot-phase-waiting');
        const pDex = document.getElementById('boot-phase-dex');
        if (pWait) { pWait.classList.remove('hidden'); pWait.style.display = 'flex'; }
        if (pDex) { pDex.classList.add('hidden'); pDex.style.display = 'none'; }

        stage.addEventListener('pointerdown', () => {
            if (!this.bootCompleted && !this.bootAnimating) {
                this.triggerBootActivation();
            }
        });
    },

    syncBootState(serverBootActivated) {
        if (this.isBuiltInPreview || this.isMiniAppHost) return;
        if (serverBootActivated && !this.bootCompleted && !this.bootAnimating) {
            this.triggerBootActivation();
        }
    },

    triggerBootActivation() {
        if (this.bootCompleted || this.bootAnimating) return;
        const stage = document.getElementById('omnios-boot-stage');
        if (!stage || stage.classList.contains('hidden')) {
            this.bootCompleted = true;
            document.body.classList.remove('omnios-preboot');
            return;
        }

        this.bootAnimating = true;
        const pWait = document.getElementById('boot-phase-waiting');
        const pDex = document.getElementById('boot-phase-dex');
        const auraEl = document.getElementById('boot-ambient-aura');
        const beamEl = document.getElementById('boot-horizon-beam');
        const geoEl = document.getElementById('boot-dex-geometry');

        if (pWait) { pWait.classList.add('hidden'); pWait.style.display = 'none'; }
        if (pDex) { pDex.classList.remove('hidden'); pDex.style.display = 'flex'; }

        // Text-free horizon light sweep + layered glass desktop geometry
        [auraEl, beamEl, geoEl].forEach((el) => {
            if (!el) return;
            el.classList.remove('animate');
            void el.offsetWidth;
            el.classList.add('animate');
        });

        // Smooth choreographed fade-in of wallpaper, top bar, dock, and desktop
        setTimeout(() => {
            document.body.classList.add('omnios-boot-ready');
            document.body.classList.remove('omnios-preboot');
            stage.classList.add('dissolving');
            setTimeout(() => {
                stage.classList.add('hidden');
                stage.style.display = 'none';
                this.bootCompleted = true;
                this.bootAnimating = false;
                setTimeout(() => {
                    document.body.classList.remove('omnios-boot-ready');
                }, 900);
            }, 720);
        }, 1520);
    }
};

// ============================================================================
// 2. WINDOW SNAPPING HELPER (HALVES, QUADRANTS & TOP MAXIMIZE)
// ============================================================================
OmniOS.SnapHelper = {
    EDGE_THRESHOLD: 26,
    CORNER_THRESHOLD: 64,

    _getContainerBounds() {
        const container = document.getElementById('window-container') || document.getElementById('desktop');
        const rect = container ? container.getBoundingClientRect() : { left: 0, top: 0, width: window.innerWidth, height: window.innerHeight };
        const area = window.omniClient?.getSafeWorkArea
            ? window.omniClient.getSafeWorkArea({ includeDockMargin: false })
            : { left: 0, top: 0, width: Math.round(rect.width), height: Math.round(rect.height) };
        return {
            originX: rect.left,
            originY: rect.top,
            availW: Math.max(320, area.width),
            availH: Math.max(240, area.height)
        };
    },

    computeSnapTarget(clientX, clientY) {
        const b = this._getContainerBounds();
        const relX = clientX - b.originX;
        const relY = clientY - b.originY;

        const nearLeft = relX <= this.EDGE_THRESHOLD;
        const nearRight = relX >= b.availW - this.EDGE_THRESHOLD;
        const nearTop = relY <= this.EDGE_THRESHOLD;
        const nearBottom = relY >= b.availH - this.EDGE_THRESHOLD;

        const inTopCornerBand = relY <= this.CORNER_THRESHOLD;
        const inBottomCornerBand = relY >= b.availH - this.CORNER_THRESHOLD;
        const inLeftCornerBand = relX <= this.CORNER_THRESHOLD;
        const inRightCornerBand = relX >= b.availW - this.CORNER_THRESHOLD;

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
    },

    computeSnapZone(clientX, clientY) {
        const t = this.computeSnapTarget(clientX, clientY);
        if (!t) return null;
        return { id: t.zone, x: t.x, y: t.y, width: t.width, height: t.height };
    },

    showPreview(zone) {
        const overlay = document.getElementById('snap-preview-overlay');
        if (!overlay) return;
        if (!zone) {
            overlay.classList.add('hidden');
            overlay.classList.remove('visible');
            return;
        }
        overlay.classList.remove('hidden');
        overlay.style.left = `${Math.round(zone.x) + 6}px`;
        overlay.style.top = `${Math.round(zone.y) + 6}px`;
        overlay.style.width = `${Math.max(80, Math.round(zone.width) - 12)}px`;
        overlay.style.height = `${Math.max(60, Math.round(zone.height) - 12)}px`;
        overlay.classList.add('visible');
    },

    hidePreview() {
        const overlay = document.getElementById('snap-preview-overlay');
        if (!overlay) return;
        overlay.classList.remove('visible');
        overlay.classList.add('hidden');
    },

    updateSnapOverlay(target) {
        this.showPreview(target);
    }
};

// ============================================================================
// 3. 60FPS REMOTE TOUCHPAD & KEYBOARD INPUT SYNTHESIZER
// ============================================================================
OmniOS.RemoteInputSynthesizer = {
    cursorX: Math.round(window.innerWidth * 0.5),
    cursorY: Math.round(window.innerHeight * 0.5),
    cursorVisible: false,
    hideTimer: null,
    isPointerDown: false,
    activeFocusedInput: null,
    lastHoveredEl: null,
    lastCursorStyle: 'cursor-default',
    _tiltTimer: null,
    _shakeTimer: null,
    _shakeFlips: 0,
    _lastMoveSign: 0,
    _shakeWindowStart: 0,
    _lastVirtualHeader: null,
    _lastVirtualControls: null,
    capturedTarget: null,
    capturedWin: null,
    dragSourceEl: null,
    dragStarted: false,
    downStartX: 0,
    downStartY: 0,
    vHoverChain: [],
    _notchDwellTimer: null,
    _cursorEl: null,
    _cursorInnerEl: null,
    _cursorRafId: null,
    _pendingMoveClient: null,
    _lastHitTestMs: 0,
    _lastHitX: -1,
    _lastHitY: -1,
    _lastHideResetMs: 0,
    _lastVHoverEl: null,
    _lastDx: 0,

    ensureCursorElement() {
        let el = this._cursorEl;
        if (!el || !document.body.contains(el)) {
            el = document.getElementById('omnios-virtual-cursor');
            this._cursorEl = el;
            this._cursorInnerEl = document.getElementById('omnios-vcursor-inner');
        }
        if (!el) return null;
        if (!this.cursorVisible) {
            el.classList.remove('hidden');
            el.style.display = 'block';
            this.cursorVisible = true;
        }
        const now = performance.now();
        if (now - this._lastHideResetMs > 500) {
            this._lastHideResetMs = now;
            clearTimeout(this.hideTimer);
            this.hideTimer = setTimeout(() => {
                if (!this.isPointerDown && this._cursorEl) {
                    this.cursorVisible = false;
                    this._cursorEl.classList.add('hidden');
                    this._cursorEl.style.display = 'none';
                }
            }, 12000);
        }
        return el;
    },

    updateCursorPosition(dx, dy, speedMultiplier, isPreScaled = false) {
        const mult = (typeof speedMultiplier === 'number' && !Number.isNaN(speedMultiplier)) ? speedMultiplier : 1.0;
        let accel = 1.0;
        if (!isPreScaled) {
            // Dual-zone pointer acceleration: sub-pixel precision for fine targets, smooth boost for wide sweeps
            const mag = Math.hypot(dx, dy);
            if (mag < 1.8) {
                accel = 0.82;
            } else if (mag > 6.5) {
                accel = Math.min(1.85, 1.0 + (mag - 6.5) * 0.048);
            }
        }
        const scaledDx = dx * mult * accel;
        const scaledDy = dy * mult * accel;
        this._lastDx = scaledDx;
        this.cursorX = Math.max(0, Math.min(window.innerWidth - 2, this.cursorX + scaledDx));
        this.cursorY = Math.max(0, Math.min(window.innerHeight - 2, this.cursorY + scaledDy));

        // Shake-to-Locate check (pure arithmetic, zero DOM reads)
        if (Math.abs(scaledDx) >= 14) {
            const now = performance.now();
            const sign = scaledDx > 0 ? 1 : -1;
            if (now - this._shakeWindowStart > 440) {
                this._shakeWindowStart = now;
                this._shakeFlips = 0;
                this._lastMoveSign = sign;
            } else if (sign !== this._lastMoveSign) {
                this._shakeFlips++;
                this._lastMoveSign = sign;
                if (this._shakeFlips >= 3) {
                    this._shakeFlips = 0;
                    const el = this.ensureCursorElement();
                    if (el) {
                        if (this._cursorInnerEl) this._cursorInnerEl.style.transform = '';
                        el.classList.add('shake-locate');
                        clearTimeout(this._shakeTimer);
                        this._shakeTimer = setTimeout(() => {
                            el.classList.remove('shake-locate');
                        }, 760);
                    }
                }
            }
        }
    },

    scheduleCursorFrame(activeClient) {
        this._pendingMoveClient = activeClient;
        if (this._cursorRafId) return;
        this._cursorRafId = requestAnimationFrame(() => {
            this._cursorRafId = null;
            const client = this._pendingMoveClient;
            const el = this.ensureCursorElement();
            if (el) {
                el.style.transform = `translate3d(${this.cursorX.toFixed(1)}px, ${this.cursorY.toFixed(1)}px, 0)`;
            }

            // Reveal full-screen HUD or Smart Auto-Hide Dock cleanly on screen edge proximity
            if (OmniOS.HostFullScreenStage?.isOpen() && this.cursorY <= 28) {
                OmniOS.HostFullScreenStage.revealHudTemporarily();
            }
            if (window.omniClient?.onCursorEdgeCheck) {
                window.omniClient.onCursorEdgeCheck(this.cursorX, this.cursorY);
            }

            // Active drag/resize/slider capture runs every rAF frame (60Hz); idle hover hit-tests at 30Hz
            const isDragging = Boolean(this.isPointerDown || this.capturedTarget || client?.dragContext);
            const now = performance.now();
            const movedEnough = Math.abs(this.cursorX - this._lastHitX) >= 2 || Math.abs(this.cursorY - this._lastHitY) >= 2;
            if (isDragging || (movedEnough && (now - this._lastHitTestMs >= 32))) {
                this._lastHitTestMs = now;
                this._lastHitX = this.cursorX;
                this._lastHitY = this.cursorY;
                this.dispatchSyntheticPointerMove(client);
            }
        });
    },

    updateVirtualHeaderHover(rawTarget) {
        const nextHeader = rawTarget?.closest ? rawTarget.closest('.win-header') : null;
        const nextControls = rawTarget?.closest ? rawTarget.closest('.win-controls.macos-traffic-lights') : null;
        if (this._lastVirtualHeader !== nextHeader) {
            if (this._lastVirtualHeader) this._lastVirtualHeader.classList.remove('virtual-hovered');
            if (nextHeader) nextHeader.classList.add('virtual-hovered');
            this._lastVirtualHeader = nextHeader;
        }
        if (this._lastVirtualControls !== nextControls) {
            if (this._lastVirtualControls) this._lastVirtualControls.classList.remove('virtual-hovered');
            if (nextControls) nextControls.classList.add('virtual-hovered');
            this._lastVirtualControls = nextControls;
        }
    },

    updateVirtualHoverChain(rawTarget, innerTarget) {
        // Lightweight single-element hover toggle (no expensive full DOM ancestor-tree mutation)
        const probe = innerTarget || rawTarget;
        const nextHoverEl = probe?.closest
            ? probe.closest('button, a, .dock-item, .desktop-icon, .file-item, .context-item, .qp-tile, .cc-pod-btn, .cc-toggle-tile, .cc-seg-btn, .cc-step-btn, .resize-handle, .win-ctrl, .omni-browser-tab, .br-home-card, .launcher-app-tile, .tb-tray-btn, .top-btn, .ws-bar-pill, .snap-pop-btn')
            : null;
        if (this._lastVHoverEl !== nextHoverEl) {
            if (this._lastVHoverEl) this._lastVHoverEl.classList.remove('v-hover');
            if (nextHoverEl) nextHoverEl.classList.add('v-hover');
            this._lastVHoverEl = nextHoverEl;
        }

        // Virtual-cursor Hover-Maximize Snap Popover trigger
        const snapMaxBtn = rawTarget?.closest ? rawTarget.closest('.ctrl-max[data-snap-win-id]') : null;
        const overSnapPopover = rawTarget?.closest ? rawTarget.closest('#omnios-snap-layout-popover') : null;
        if (snapMaxBtn) {
            const winId = snapMaxBtn.getAttribute('data-snap-win-id');
            window.omniClient?.showSnapLayoutPopover?.(snapMaxBtn, winId);
        } else if (!overSnapPopover) {
            const pop = document.getElementById('omnios-snap-layout-popover');
            if (pop && !pop.classList.contains('hidden') && !window.omniClient?._snapPopoverHideTimer) {
                window.omniClient._snapPopoverHideTimer = setTimeout(() => {
                    window.omniClient._snapPopoverHideTimer = null;
                    window.omniClient?.hideSnapLayoutPopover?.();
                }, 220);
            }
        }

        // Dock magnification from virtual cursor
        const dockHit = rawTarget?.closest ? rawTarget.closest('#dock, #dock-apps, .dock-item') : null;
        if (dockHit && window.omniClient?.applyFluidDockLens) {
            window.omniClient.applyFluidDockLens(this.cursorX, this.cursorY, rawTarget.closest('.dock-item'));
        } else if (window.omniClient?._dockLensActive && window.omniClient?.resetFluidDockLens) {
            window.omniClient.resetFluidDockLens();
        }
    },

    syncRangeSliderValue(rangeEl, clientX) {
        if (!rangeEl || rangeEl.tagName !== 'INPUT' || rangeEl.type !== 'range') return false;
        const rect = rangeEl.getBoundingClientRect();
        if (rect.width <= 0) return false;
        const ratio = Math.max(0, Math.min(1, (clientX - rect.left) / rect.width));
        const min = parseFloat(rangeEl.min || '0');
        const max = parseFloat(rangeEl.max || '100');
        const step = parseFloat(rangeEl.step || '1') || 1;
        const rawVal = min + ratio * (max - min);
        const stepped = Math.round((rawVal - min) / step) * step + min;
        const finalVal = Math.max(min, Math.min(max, stepped));
        if (String(rangeEl.value) !== String(finalVal)) {
            rangeEl.value = String(finalVal);
            rangeEl.dispatchEvent(new Event('input', { bubbles: true }));
            rangeEl.dispatchEvent(new Event('change', { bubbles: true }));
        }
        return true;
    },

    getLiveSurfaceAtCursor(rawTarget) {
        if (OmniOS.HostFullScreenStage?.isOpen()) {
            const hud = rawTarget?.closest ? rawTarget.closest('#hfs-hud-bar') : null;
            if (!hud) {
                const coords = OmniOS.HostFullScreenStage.normCoordsFromClient?.(this.cursorX, this.cursorY);
                if (coords) {
                    return {
                        type: 'hfs',
                        nx: coords.nx,
                        ny: coords.ny,
                        sendInput: (payload) => OmniOS.HostFullScreenStage.sendInput(payload)
                    };
                }
            }
            return null;
        }
        const surface = rawTarget?.closest ? rawTarget.closest('.omni-browser-live-surface') : null;
        if (surface && typeof surface.__omniLiveSendInput === 'function') {
            if (typeof surface.__omniNormCoords === 'function') {
                const coords = surface.__omniNormCoords(this.cursorX, this.cursorY);
                if (coords) {
                    return {
                        type: 'browser_surface',
                        el: surface,
                        nx: coords.nx,
                        ny: coords.ny,
                        sendInput: surface.__omniLiveSendInput
                    };
                }
            }
            const rect = surface.getBoundingClientRect();
            if (rect.width > 0 && rect.height > 0) {
                return {
                    type: 'browser_surface',
                    el: surface,
                    nx: Math.max(0, Math.min(1, (this.cursorX - rect.left) / rect.width)),
                    ny: Math.max(0, Math.min(1, (this.cursorY - rect.top) / rect.height)),
                    sendInput: surface.__omniLiveSendInput
                };
            }
        }
        return null;
    },

    updateCursorVisualState(rawTarget, innerTarget, isDragging) {
        const el = this._cursorEl || document.getElementById('omnios-virtual-cursor');
        if (!el) return;
        const activeDrag = Boolean(isDragging || this.isPointerDown);
        if (el.classList.contains('dragging-active') !== activeDrag) {
            el.classList.toggle('dragging-active', activeDrag);
        }
        this.updateVirtualHeaderHover(rawTarget);
        this.updateVirtualHoverChain(rawTarget, innerTarget);

        // Fast selector-only cursor shape detection (zero forced getComputedStyle reflow!)
        let nextClass = 'cursor-default';
        const resizeHandle = rawTarget?.closest ? rawTarget.closest('.resize-handle') : null;
        if (resizeHandle) {
            const dir = resizeHandle.getAttribute('data-dir') || 'se';
            if (dir === 'n' || dir === 's') nextClass = 'cursor-resize cursor-resize-ns';
            else if (dir === 'e' || dir === 'w') nextClass = 'cursor-resize';
            else if (dir === 'nw' || dir === 'se') nextClass = 'cursor-resize cursor-resize-nwse';
            else nextClass = 'cursor-resize cursor-resize-nesw';
        } else {
            const target = innerTarget || rawTarget;
            if (target && target.matches && target.matches('input:not([type="button"]):not([type="submit"]):not([type="checkbox"]):not([type="radio"]):not([type="range"]), textarea, [contenteditable="true"]')) {
                nextClass = 'cursor-text';
            } else if (target && target.closest && target.closest('a, button, select, summary, [role="button"], [role="tab"], input[type="range"], .dock-item, .desktop-icon, .file-item, .win-btn, .win-ctrl, .qp-tile, .cc-pod-btn, .cc-toggle-tile, .cc-seg-btn, .cc-step-btn, .tb-tray-btn, .top-btn, .omni-browser-tab, .br-home-card, .br-engine-pill, .hfs-btn, .hfs-exit-btn, .launcher-app-tile, .context-item, .ws-bar-pill, .snap-pop-btn')) {
                nextClass = 'cursor-pointer';
            }
        }

        if (nextClass !== this.lastCursorStyle) {
            el.classList.remove('cursor-default', 'cursor-pointer', 'cursor-text', 'cursor-resize', 'cursor-resize-ns', 'cursor-resize-nwse', 'cursor-resize-nesw');
            nextClass.split(' ').forEach(c => { if (c) el.classList.add(c); });
            this.lastCursorStyle = nextClass;
        }
    },

    handleInput(client, input) {
        const activeClient = client || window.omniClient;
        if (!input) return;

        // Wake up Stage 1 waiting screen on remote host touchpad/keyboard packet
        if (OmniOS.BootController && !OmniOS.BootController.bootCompleted) {
            OmniOS.BootController.triggerBootActivation();
        }

        const speedMult = input.scaled ? 1.0 : (((activeClient?.adminConfig?.cursorSpeedPercent) || 120) / 100);
        const type = input.type;

        if (type === 'move') {
            this.updateCursorPosition(Number(input.dx || 0), Number(input.dy || 0), speedMult, Boolean(input.scaled));
            this.scheduleCursorFrame(activeClient);
        } else if (type === 'down') {
            this.isPointerDown = true;
            const el = this.ensureCursorElement();
            if (el) el.classList.add('clicking', 'dragging-active');
            this.dispatchSyntheticPointerDown(activeClient);
        } else if (type === 'up') {
            this.isPointerDown = false;
            const el = this.ensureCursorElement();
            if (el) el.classList.remove('clicking', 'dragging-active');
            this.dispatchSyntheticPointerUp(activeClient);
        } else if (type === 'click') {
            const el = this.ensureCursorElement();
            if (el) {
                el.classList.remove('clicking', 'right-clicking');
                requestAnimationFrame(() => {
                    el.classList.add('clicking');
                    clearTimeout(this._clickAnimTimer);
                    this._clickAnimTimer = setTimeout(() => el.classList.remove('clicking'), 240);
                });
            }
            if (activeClient && activeClient.dragContext) {
                this.isPointerDown = false;
                this.dispatchSyntheticPointerUp(activeClient);
            } else {
                this.performSyntheticClick(activeClient, false);
            }
        } else if (type === 'right_click') {
            const el = this.ensureCursorElement();
            if (el) {
                el.classList.remove('clicking', 'right-clicking');
                requestAnimationFrame(() => {
                    el.classList.add('right-clicking');
                    clearTimeout(this._clickAnimTimer);
                    this._clickAnimTimer = setTimeout(() => el.classList.remove('right-clicking'), 260);
                });
            }
            this.performSyntheticClick(activeClient, true);
        } else if (type === 'scroll') {
            this.ensureCursorElement();
            this.performSyntheticScroll(Number(input.dx || 0), Number(input.dy || 0));
        } else if (type === 'dpad') {
            this.performDpadAction(activeClient, input.key || '');
        } else if (type === 'key') {
            this.performKeyInput(
                activeClient,
                input.text || '',
                input.key || '',
                Boolean(input.ctrl),
                Boolean(input.alt),
                Boolean(input.shift),
                Boolean(input.meta)
            );
        } else if (type === 'toggle_host_fullscreen') {
            if (OmniOS.HostFullScreenStage?.isOpen()) {
                OmniOS.HostFullScreenStage.close();
            } else {
                const winId = activeClient?.activeWinId || this.resolveWinId(document.querySelector('.os-window.focused') || document.querySelector('.os-window'));
                if (winId && activeClient?.launchWindowHostFullScreen) {
                    activeClient.launchWindowHostFullScreen(winId);
                }
            }
        } else if (type === 'workspace_switch') {
            if (OmniOS.Workspaces) {
                OmniOS.Workspaces.switchTo(Number(input.workspace || 1));
            }
        } else if (type === 'mission_control') {
            if (OmniOS.Workspaces) {
                OmniOS.Workspaces.toggleMissionControl();
            }
        } else if (type === 'laser_move') {
            this.updateLaserPointer(Number(input.dx || 0), Number(input.dy || 0), true);
        } else if (type === 'laser_off') {
            this.updateLaserPointer(0, 0, false);
        } else if (type === 'clipboard_beam') {
            const clipText = String(input.text || '');
            if (clipText) {
                window.__omniHostClipboard = clipText;
                if (OmniOS.ContinuumIsland) {
                    OmniOS.ContinuumIsland.showActivity('Clipboard Beamed from Host', false, 3500);
                }
                const target = this.activeFocusedInput || document.activeElement;
                if (target && (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' || target.isContentEditable)) {
                    this.performKeyInput(activeClient, clipText, '', false, false, false, false);
                }
                const hcBox = document.getElementById('hc-clipboard-input');
                if (hcBox) hcBox.value = clipText;
            }
        } else if (type === 'media_control') {
            this.performMediaControl(String(input.command || ''), input.value);
        }
    },

    updateLaserPointer(dx, dy, active) {
        const laserEl = document.getElementById('omnios-global-laser');
        if (!laserEl) return;
        if (!active) {
            laserEl.classList.add('hidden');
            return;
        }
        const stageBounds = OmniOS.ResolutionStage?.getLogicalSize?.() || { width: window.innerWidth, height: window.innerHeight };
        this.cursorX = Math.max(8, Math.min(stageBounds.width - 16, this.cursorX + dx));
        this.cursorY = Math.max(8, Math.min(stageBounds.height - 16, this.cursorY + dy));
        laserEl.classList.remove('hidden');
        laserEl.style.transform = `translate3d(${Math.round(this.cursorX - 9)}px, ${Math.round(this.cursorY - 9)}px, 0)`;
    },

    performMediaControl(command, value) {
        const allMedia = Array.from(document.querySelectorAll('video, audio'));
        const media = allMedia.find(m => !m.paused) || allMedia[0];
        if (media) {
            if (command === 'play_pause') {
                if (media.paused) media.play().catch(() => {}); else media.pause();
            } else if (command === 'seek_back') {
                media.currentTime = Math.max(0, (media.currentTime || 0) - 10);
            } else if (command === 'seek_fwd') {
                media.currentTime = Math.min(media.duration || 99999, (media.currentTime || 0) + 10);
            } else if (command === 'mute') {
                media.muted = !media.muted;
            } else if (command === 'vol_up') {
                media.muted = false;
                media.volume = Math.min(1, (media.volume ?? 0.8) + 0.1);
            } else if (command === 'vol_down') {
                media.volume = Math.max(0, (media.volume ?? 0.8) - 0.1);
            } else if (command === 'set_volume' && typeof value === 'number') {
                const clamped = Math.max(0, Math.min(1, value / 100));
                allMedia.forEach(m => {
                    m.muted = clamped <= 0.001;
                    m.volume = clamped;
                });
                if (OmniOS.ContinuumIsland) {
                    OmniOS.ContinuumIsland.showActivity(`Volume ${Math.round(clamped * 100)}%`, false, 1600);
                }
            }
            if (OmniOS.ContinuumIsland && command !== 'set_volume') {
                OmniOS.ContinuumIsland.setPlaying(!media.paused, media.paused ? 'Paused' : 'Playing Media');
            }
        } else if (command === 'set_volume' && typeof value === 'number' && OmniOS.ContinuumIsland) {
            OmniOS.ContinuumIsland.showActivity(`Volume ${Math.round(value)}%`, false, 1600);
        }
        const activeWin = document.querySelector('.os-window.focused') || document.querySelector('.os-window');
        if (activeWin) {
            if (command === 'prev_slide') activeWin.querySelector('[data-curl-action="prev"]')?.click();
            if (command === 'next_slide') activeWin.querySelector('[data-curl-action="next"]')?.click();
        }
    },

    getRawTopTargetAtCursor() {
        const stack = document.elementsFromPoint ? document.elementsFromPoint(this.cursorX, this.cursorY) : [document.elementFromPoint(this.cursorX, this.cursorY)];
        return stack.find(node =>
            node &&
            node.id !== 'omnios-touch-plane' &&
            node.id !== 'omnios-virtual-cursor' &&
            node.id !== 'omnios-global-laser' &&
            !(node.closest && node.closest('#omnios-virtual-cursor'))
        ) || document.body;
    },

    /**
     * Resolves exact hit-target including same-origin iframe traversal with
     * accurate local coordinates, document, and window references.
     */
    resolveCursorTargetInfo() {
        const rawTarget = this.getRawTopTargetAtCursor();
        let target = rawTarget;
        let iframe = null;
        let localX = this.cursorX;
        let localY = this.cursorY;
        let doc = document;
        let win = window;

        if (rawTarget && rawTarget.tagName === 'IFRAME') {
            iframe = rawTarget;
            try {
                const rect = rawTarget.getBoundingClientRect();
                const zoomScale = Number(rawTarget.dataset?.zoomScale || 1) || 1;
                const ix = (this.cursorX - rect.left) / zoomScale;
                const iy = (this.cursorY - rect.top) / zoomScale;
                const innerDoc = rawTarget.contentDocument || rawTarget.contentWindow?.document;
                const innerWin = rawTarget.contentWindow;
                if (innerDoc && innerWin) {
                    const innerTarget = innerDoc.elementFromPoint(ix, iy);
                    if (innerTarget) {
                        target = innerTarget;
                        localX = ix;
                        localY = iy;
                        doc = innerDoc;
                        win = innerWin;
                    }
                }
            } catch (_) {}
        }

        return { rawTarget, target, iframe, localX, localY, doc, win };
    },

    getTargetAtCursor() {
        return this.resolveCursorTargetInfo().target;
    },

    resolveWindowFromElement(target) {
        if (!target || !target.closest) return null;
        return target.closest('.os-window, .window');
    },

    resolveWinId(winEl) {
        if (!winEl) return '';
        return winEl.getAttribute('data-win-id') || (winEl.id ? winEl.id.replace('win-', '') : '');
    },

    createPointerEvent(win, type, opts) {
        const PointerCtor = win?.PointerEvent || window.PointerEvent;
        return new PointerCtor(type, opts);
    },

    createMouseEvent(win, type, opts) {
        const MouseCtor = win?.MouseEvent || window.MouseEvent;
        return new MouseCtor(type, opts);
    },

    dispatchSyntheticPointerDown(client) {
        const hit = this.resolveCursorTargetInfo();
        const { rawTarget, target, localX, localY, win } = hit;
        if (!target) return;

        const liveSurf = this.getLiveSurfaceAtCursor(rawTarget);
        if (liveSurf) {
            const winEl = this.resolveWindowFromElement(rawTarget);
            if (winEl && client) {
                const winId = this.resolveWinId(winEl);
                if (winId) client.focusWindow(winId);
            }
            liveSurf.sendInput({ type: 'mousedown', nx: liveSurf.nx, ny: liveSurf.ny });
            return;
        }

        const winEl = this.resolveWindowFromElement(rawTarget);
        const winHeader = rawTarget.closest ? rawTarget.closest('.win-header') : null;
        const resizeHandle = rawTarget.closest ? rawTarget.closest('.resize-handle') : null;

        if (winEl && client) {
            const winId = this.resolveWinId(winEl);
            if (winId) {
                client.focusWindow(winId);
                let detectedDir = resizeHandle ? (resizeHandle.getAttribute('data-dir') || 'se') : '';
                if (!detectedDir && !winEl.classList.contains('maximized') && !rawTarget.closest('.win-controls')) {
                    const wr = winEl.getBoundingClientRect();
                    const edge = 12;
                    const nearN = Math.abs(this.cursorY - wr.top) <= edge;
                    const nearS = Math.abs(wr.bottom - this.cursorY) <= edge;
                    const nearW = Math.abs(this.cursorX - wr.left) <= edge;
                    const nearE = Math.abs(wr.right - this.cursorX) <= edge;
                    if (nearN && nearW) detectedDir = 'nw';
                    else if (nearN && nearE) detectedDir = 'ne';
                    else if (nearS && nearW) detectedDir = 'sw';
                    else if (nearS && nearE) detectedDir = 'se';
                    else if (nearS) detectedDir = 's';
                    else if (nearE) detectedDir = 'e';
                    else if (nearW) detectedDir = 'w';
                    else if (nearN && this.cursorY <= wr.top + 6) detectedDir = 'n';
                }
                if (detectedDir && !rawTarget.closest('.win-controls')) {
                    client.startWindowDrag({
                        clientX: this.cursorX,
                        clientY: this.cursorY,
                        button: 0,
                        target: resizeHandle || winEl,
                        preventDefault() {},
                        stopPropagation() {}
                    }, winId, 'resize', detectedDir);
                    this.updateCursorVisualState(rawTarget, target, true);
                    return;
                }
                if (winHeader && !rawTarget.closest('.win-controls')) {
                    client.startWindowDrag({
                        clientX: this.cursorX,
                        clientY: this.cursorY,
                        button: 0,
                        target: winHeader,
                        preventDefault() {},
                        stopPropagation() {}
                    }, winId, 'move');
                    this.updateCursorVisualState(rawTarget, target, true);
                    return;
                }
            }
        }

        const clickable = target.closest
            ? (target.closest('button, a, label, input, select, textarea, [role="button"], .dock-item, .desktop-icon, .file-item, .fm-item, .hp-item, .win-btn, .win-ctrl, .qp-tile, .cc-pod, .cc-toggle-tile, .cc-seg-btn, .cc-step-btn, .ws-bar-pill, .snap-pop-btn, .ctx-item, .tb-tray-btn, .top-btn, .omni-browser-tab, .br-home-card, .br-engine-pill, .hfs-btn, .hfs-exit-btn') || target)
            : target;

        this.capturedTarget = clickable;
        this.capturedWin = win;
        this.downStartX = localX;
        this.downStartY = localY;
        this.dragStarted = false;
        this.dragSourceEl = clickable.closest
            ? clickable.closest('[draggable="true"], .file-item, .fm-item, .desktop-icon, .dock-item')
            : null;

        if (clickable.tagName === 'INPUT' && clickable.type === 'range') {
            this.syncRangeSliderValue(clickable, localX);
        }

        const evOpts = {
            bubbles: true,
            cancelable: true,
            view: win,
            clientX: localX,
            clientY: localY,
            button: 0,
            buttons: 1
        };
        clickable.dispatchEvent(this.createPointerEvent(win, 'pointerdown', evOpts));
        clickable.dispatchEvent(this.createMouseEvent(win, 'mousedown', evOpts));
    },

    dispatchSyntheticPointerMove(client) {
        if (client && client.dragContext) {
            client.handleWindowPointerMove({
                clientX: this.cursorX,
                clientY: this.cursorY,
                _inRaf: true
            });
            return;
        }

        const hit = this.resolveCursorTargetInfo();
        const { rawTarget, target, localX, localY, win } = hit;
        this.updateCursorVisualState(rawTarget, target, this.isPointerDown);

        const liveSurf = this.getLiveSurfaceAtCursor(rawTarget);
        if (liveSurf) {
            if (this.isPointerDown) {
                liveSurf.sendInput({ type: 'mousemove', nx: liveSurf.nx, ny: liveSurf.ny });
                return;
            }
            const nowHover = performance.now();
            if (!this._lastLiveHoverMs || (nowHover - this._lastLiveHoverMs) >= 85) {
                this._lastLiveHoverMs = nowHover;
                liveSurf.sendInput({ type: 'mousemove', nx: liveSurf.nx, ny: liveSurf.ny });
            }
        }

        // Handle active pointer-captured slider dragging or element dragging
        if (this.isPointerDown && this.capturedTarget) {
            if (this.capturedTarget.tagName === 'INPUT' && this.capturedTarget.type === 'range') {
                this.syncRangeSliderValue(this.capturedTarget, localX);
                return;
            }
            if (this.dragSourceEl && Math.hypot(localX - this.downStartX, localY - this.downStartY) > 6) {
                if (!this.dragStarted) {
                    this.dragStarted = true;
                    this.dragSourceEl.classList.add('v-dragging');
                    try {
                        const dt = new DataTransfer();
                        const path = this.dragSourceEl.getAttribute('data-path') || '';
                        const appId = this.dragSourceEl.getAttribute('data-app-id') || '';
                        if (path) dt.setData('text/plain', path);
                        else if (appId) dt.setData('text/plain', appId);
                        this._activeDataTransfer = dt;
                        this.dragSourceEl.dispatchEvent(new DragEvent('dragstart', {
                            bubbles: true,
                            cancelable: true,
                            clientX: localX,
                            clientY: localY,
                            dataTransfer: dt
                        }));
                    } catch (_) {}
                }
                if (target) {
                    try {
                        target.dispatchEvent(new DragEvent('dragover', {
                            bubbles: true,
                            cancelable: true,
                            clientX: localX,
                            clientY: localY,
                            dataTransfer: this._activeDataTransfer || null
                        }));
                    } catch (_) {}
                }
            }
            const capWin = this.capturedWin || win;
            const capMoveOpts = {
                bubbles: true,
                cancelable: true,
                view: capWin,
                clientX: localX,
                clientY: localY,
                buttons: 1
            };
            this.capturedTarget.dispatchEvent(this.createPointerEvent(capWin, 'pointermove', capMoveOpts));
            this.capturedTarget.dispatchEvent(this.createMouseEvent(capWin, 'mousemove', capMoveOpts));
            return;
        }

        if (!target) return;

        if (this.lastHoveredEl && this.lastHoveredEl !== target) {
            try {
                const prevWin = this.lastHoveredEl.ownerDocument?.defaultView || window;
                const outOpts = {
                    bubbles: true,
                    cancelable: true,
                    view: prevWin,
                    clientX: localX,
                    clientY: localY,
                    relatedTarget: target
                };
                this.lastHoveredEl.dispatchEvent(this.createPointerEvent(prevWin, 'pointerout', outOpts));
                this.lastHoveredEl.dispatchEvent(this.createMouseEvent(prevWin, 'mouseout', outOpts));
                this.lastHoveredEl.dispatchEvent(this.createMouseEvent(prevWin, 'mouseleave', { ...outOpts, bubbles: false }));
            } catch (_) {}

            const overOpts = {
                bubbles: true,
                cancelable: true,
                view: win,
                clientX: localX,
                clientY: localY,
                relatedTarget: this.lastHoveredEl
            };
            target.dispatchEvent(this.createPointerEvent(win, 'pointerover', overOpts));
            target.dispatchEvent(this.createMouseEvent(win, 'mouseover', overOpts));
            target.dispatchEvent(this.createMouseEvent(win, 'mouseenter', { ...overOpts, bubbles: false }));
            this.lastHoveredEl = target;
        } else if (!this.lastHoveredEl) {
            this.lastHoveredEl = target;
        }

        const moveOpts = {
            bubbles: true,
            cancelable: true,
            view: win,
            clientX: localX,
            clientY: localY,
            buttons: this.isPointerDown ? 1 : 0
        };
        target.dispatchEvent(this.createPointerEvent(win, 'pointermove', moveOpts));
        target.dispatchEvent(this.createMouseEvent(win, 'mousemove', moveOpts));
    },

    dispatchSyntheticPointerUp(client) {
        if (client && client.dragContext) {
            client.handleWindowPointerUp({
                clientX: this.cursorX,
                clientY: this.cursorY
            });
            this.capturedTarget = null;
            this.dragSourceEl = null;
            this.dragStarted = false;
            this.updateCursorVisualState(this.getRawTopTargetAtCursor(), null, false);
            return;
        }
        const hit = this.resolveCursorTargetInfo();
        const { rawTarget, target, localX, localY, win } = hit;
        this.updateCursorVisualState(rawTarget, target, false);

        if (this.dragStarted && this.dragSourceEl) {
            this.dragSourceEl.classList.remove('v-dragging');
            try {
                if (target) {
                    target.dispatchEvent(new DragEvent('drop', {
                        bubbles: true,
                        cancelable: true,
                        clientX: localX,
                        clientY: localY,
                        dataTransfer: this._activeDataTransfer || null
                    }));
                }
                this.dragSourceEl.dispatchEvent(new DragEvent('dragend', {
                    bubbles: true,
                    cancelable: true,
                    clientX: localX,
                    clientY: localY,
                    dataTransfer: this._activeDataTransfer || null
                }));
            } catch (_) {}
        }

        const liveSurf = this.getLiveSurfaceAtCursor(rawTarget);
        if (liveSurf) {
            liveSurf.sendInput({ type: 'mouseup', nx: liveSurf.nx, ny: liveSurf.ny });
            this.capturedTarget = null;
            this.dragSourceEl = null;
            this.dragStarted = false;
            return;
        }

        const upTarget = this.capturedTarget || target;
        if (upTarget) {
            const upWin = this.capturedWin || win;
            const upOpts = {
                bubbles: true,
                cancelable: true,
                view: upWin,
                clientX: localX,
                clientY: localY,
                button: 0,
                buttons: 0
            };
            upTarget.dispatchEvent(this.createPointerEvent(upWin, 'pointerup', upOpts));
            upTarget.dispatchEvent(this.createMouseEvent(upWin, 'mouseup', upOpts));
        }
        this.capturedTarget = null;
        this.capturedWin = null;
        this.dragSourceEl = null;
        this.dragStarted = false;
    },

    performSyntheticClick(client, isRightClick) {
        const hit = this.resolveCursorTargetInfo();
        const { rawTarget, target, iframe, localX, localY, win } = hit;
        if (!target) return;

        // Forward clicks directly to Android Host Live WebView / PDF / Mini-App stage
        const liveSurf = this.getLiveSurfaceAtCursor(rawTarget);
        if (liveSurf && !isRightClick) {
            const winEl = this.resolveWindowFromElement(rawTarget);
            if (winEl && client) {
                const winId = this.resolveWinId(winEl);
                if (winId) client.focusWindow(winId);
            }
            if (document.activeElement && typeof document.activeElement.blur === 'function') {
                document.activeElement.blur();
            }
            this.activeFocusedInput = null;
            const now = performance.now();
            const isDbl = this._lastClickTime && (now - this._lastClickTime) < 340 &&
                Math.hypot(this.cursorX - (this._lastClickX || 0), this.cursorY - (this._lastClickY || 0)) < 16;
            if (isDbl) {
                liveSurf.sendInput({ type: 'dblclick', nx: liveSurf.nx, ny: liveSurf.ny });
                this._lastClickTime = 0;
            } else {
                liveSurf.sendInput({ type: 'click', nx: liveSurf.nx, ny: liveSurf.ny });
                this._lastClickTime = now;
                this._lastClickX = this.cursorX;
                this._lastClickY = this.cursorY;
            }
            return;
        }

        // Dismiss open overlays when clicking outside them
        if (!isRightClick) {
            if (OmniOS.DesktopExtras && !(rawTarget.closest && rawTarget.closest('#omnios-context-menu'))) {
                OmniOS.DesktopExtras.hideContextMenu();
            }
            const quickPanel = document.getElementById('quick-panel');
            if (quickPanel && quickPanel.classList.contains('open') &&
                !(rawTarget.closest && rawTarget.closest('#quick-panel, #quick-panel-trigger, #tb-quick-panel-trigger'))) {
                quickPanel.classList.remove('open');
            }
            const notifCenter = document.getElementById('notification-center');
            if (notifCenter && notifCenter.classList.contains('open') &&
                !(rawTarget.closest && rawTarget.closest('#notification-center, #notif-center-trigger, #tb-notif-trigger, #tb-clock-btn, #topbar-clock-center'))) {
                notifCenter.classList.remove('open');
            }
        }

        const winEl = this.resolveWindowFromElement(rawTarget);
        if (winEl && client) {
            const winId = this.resolveWinId(winEl);
            if (winId) {
                client.focusWindow(winId);
            }
        }

        if (isRightClick) {
            const clientPt = OmniOS.ResolutionStage?.stageToClient
                ? OmniOS.ResolutionStage.stageToClient(this.cursorX, this.cursorY)
                : { x: this.cursorX, y: this.cursorY };
            const dockItem = rawTarget.closest ? rawTarget.closest('.dock-item') : null;
            if (dockItem && OmniOS.DesktopExtras?.showDockJumpList) {
                OmniOS.DesktopExtras.showDockJumpList(dockItem.getAttribute('data-app-id'), clientPt.x, clientPt.y);
                return;
            }
            const browserSurface = rawTarget.closest ? rawTarget.closest('.omni-browser-live-surface') : null;
            if (browserSurface && OmniOS.DesktopExtras?.showBrowserContextMenu) {
                OmniOS.DesktopExtras.showBrowserContextMenu(browserSurface, clientPt.x, clientPt.y);
                return;
            }
            const winHeader = rawTarget.closest ? rawTarget.closest('.win-header') : null;
            if (winHeader && OmniOS.DesktopExtras?.showWindowHeaderContextMenu) {
                const headerWinId = this.resolveWinId(winHeader.closest('.os-window'));
                if (headerWinId) {
                    OmniOS.DesktopExtras.showWindowHeaderContextMenu(headerWinId, clientPt.x, clientPt.y);
                    return;
                }
            }
            const fileItem = rawTarget.closest ? rawTarget.closest('.file-item, .fm-item, .hp-item, .desktop-icon') : null;
            if (fileItem && OmniOS.DesktopExtras?.showFileActionMenu) {
                OmniOS.DesktopExtras.showFileActionMenu(fileItem, clientPt.x, clientPt.y);
                return;
            }
            const ev = this.createMouseEvent(win, 'contextmenu', {
                bubbles: true,
                cancelable: true,
                view: win,
                clientX: iframe ? localX : clientPt.x,
                clientY: iframe ? localY : clientPt.y,
                button: 2
            });
            const dispatchEl = iframe ? target : rawTarget;
            const notCancelled = dispatchEl.dispatchEvent(ev);
            const insideWindow = Boolean(rawTarget.closest && rawTarget.closest('.os-window'));
            if (!iframe && !insideWindow && notCancelled && OmniOS.DesktopExtras) {
                OmniOS.DesktopExtras.showContextMenu(clientPt.x, clientPt.y);
            }
            return;
        }

        const clickable = target.closest
            ? (target.closest('button, a, label, input, select, textarea, summary, [role="button"], [role="tab"], .dock-item, .desktop-icon, .file-item, .fm-item, .hp-item, .win-btn, .win-ctrl, .qp-tile, .cc-pod, .cc-toggle-tile, .cc-seg-btn, .cc-step-btn, .ws-bar-pill, .snap-pop-btn, .ctx-item, .tb-tray-btn, .top-btn, .omni-browser-tab, .omni-browser-bm-chip, .br-home-card, .br-engine-pill, .br-suggest-item, .hfs-btn, .hfs-exit-btn, .launcher-app-tile') || target)
            : target;

        if (clickable.tagName === 'INPUT' && clickable.type === 'range') {
            this.syncRangeSliderValue(clickable, localX);
            return;
        }

        const focusable = clickable.closest ? clickable.closest('input, textarea, select, [contenteditable="true"], button, a') : null;
        if (focusable && typeof focusable.focus === 'function') {
            focusable.focus();
            if (focusable.matches && focusable.matches('input, textarea, [contenteditable="true"]')) {
                this.activeFocusedInput = focusable;
            }
        } else if (clickable.matches && clickable.matches('input, textarea, [contenteditable="true"]') && typeof clickable.focus === 'function') {
            clickable.focus();
            this.activeFocusedInput = clickable;
        }

        const evOpts = {
            bubbles: true,
            cancelable: true,
            view: win,
            clientX: localX,
            clientY: localY,
            button: 0
        };
        clickable.dispatchEvent(this.createPointerEvent(win, 'pointerdown', { ...evOpts, buttons: 1 }));
        clickable.dispatchEvent(this.createMouseEvent(win, 'mousedown', { ...evOpts, buttons: 1 }));
        clickable.dispatchEvent(this.createPointerEvent(win, 'pointerup', { ...evOpts, buttons: 0 }));
        clickable.dispatchEvent(this.createMouseEvent(win, 'mouseup', { ...evOpts, buttons: 0 }));

        if (typeof clickable.click === 'function') {
            clickable.click();
        } else {
            clickable.dispatchEvent(this.createMouseEvent(win, 'click', evOpts));
        }

        const now = performance.now();
        if (this._lastClickTime && (now - this._lastClickTime) < 340 &&
            Math.hypot(this.cursorX - (this._lastClickX || 0), this.cursorY - (this._lastClickY || 0)) < 16) {
            clickable.dispatchEvent(this.createMouseEvent(win, 'dblclick', { ...evOpts, detail: 2 }));
            this._lastClickTime = 0;
        } else {
            this._lastClickTime = now;
            this._lastClickX = this.cursorX;
            this._lastClickY = this.cursorY;
        }
    },

    performSyntheticScroll(dx, dy, fromInertia = false) {
        const hit = this.resolveCursorTargetInfo();
        const liveSurf = this.getLiveSurfaceAtCursor(hit.rawTarget);
        if (liveSurf) {
            liveSurf.sendInput({ type: 'wheel', nx: liveSurf.nx, ny: liveSurf.ny, dx, dy });
            return;
        }

        if (!fromInertia && (Math.abs(dx) > 4 || Math.abs(dy) > 4)) {
            this._scrollVx = (this._scrollVx || 0) * 0.35 + dx * 0.52;
            this._scrollVy = (this._scrollVy || 0) * 0.35 + dy * 0.52;
            if (!this._kineticScrollRaf) {
                const stepInertia = () => {
                    this._scrollVx *= 0.86;
                    this._scrollVy *= 0.86;
                    if (Math.abs(this._scrollVx) < 0.6 && Math.abs(this._scrollVy) < 0.6) {
                        this._kineticScrollRaf = null;
                        this._scrollVx = 0;
                        this._scrollVy = 0;
                        return;
                    }
                    this.performSyntheticScroll(this._scrollVx, this._scrollVy, true);
                    this._kineticScrollRaf = requestAnimationFrame(stepInertia);
                };
                this._kineticScrollRaf = requestAnimationFrame(stepInertia);
            }
        }

        let el = hit.target;
        const ownerDoc = hit.doc;
        const ownerWin = hit.win;

        // Dispatch standard WheelEvent first so custom wheel listeners respond identically to a physical mouse wheel
        if (el && !fromInertia) {
            try {
                const WheelCtor = ownerWin?.WheelEvent || window.WheelEvent;
                const wheelEv = new WheelCtor('wheel', {
                    deltaX: dx,
                    deltaY: dy,
                    deltaMode: 0,
                    clientX: hit.localX,
                    clientY: hit.localY,
                    bubbles: true,
                    cancelable: true
                });
                const notPrevented = el.dispatchEvent(wheelEv);
                if (!notPrevented) return;
            } catch (_) {}
        }

        while (el && el !== ownerDoc.body && el !== ownerDoc.documentElement) {
            const style = ownerWin.getComputedStyle(el);
            const ovY = style.overflowY;
            const ovX = style.overflowX;
            const canScrollY = (ovY === 'auto' || ovY === 'scroll' || ovY === 'overlay') && el.scrollHeight > el.clientHeight + 2;
            const canScrollX = (ovX === 'auto' || ovX === 'scroll' || ovX === 'overlay') && el.scrollWidth > el.clientWidth + 2;
            if (canScrollY || canScrollX) {
                el.scrollBy({ left: dx, top: dy, behavior: 'auto' });
                return;
            }
            if (!fromInertia && el.dataset && el.dataset.curlNavigable === 'true') {
                if (Math.abs(dy) > 18) {
                    const btn = dy > 0
                        ? el.querySelector('[data-curl-action="next"]')
                        : el.querySelector('[data-curl-action="prev"]');
                    if (btn && !btn.disabled) btn.click();
                    return;
                }
            }
            el = el.parentElement;
        }

        if (hit.iframe) {
            try {
                if (ownerWin && typeof ownerWin.scrollBy === 'function') {
                    ownerWin.scrollBy({ left: dx, top: dy, behavior: 'auto' });
                    return;
                }
            } catch (_) {}
        }

        const focusedWin = document.querySelector('.os-window.focused .win-body') || document.querySelector('.os-window .win-body');
        if (focusedWin) {
            const scrollable = focusedWin.querySelector('.fm-grid, .file-grid, .settings-pane, .settings-content, .office-stage, .office-doc-viewport, .office-sheet-grid-wrap, .office-hub-body, .suite-editor-area, .omni-browser-home, [style*="overflow"]') || focusedWin;
            scrollable.scrollBy({ left: dx, top: dy, behavior: 'auto' });
        }
    },

    performDpadAction(client, key) {
        if (OmniOS.HostFullScreenStage?.isOpen()) {
            if (key === 'RIGHT' || key === 'DOWN') OmniOS.HostFullScreenStage.sendKey(key === 'RIGHT' ? 'ArrowRight' : 'ArrowDown');
            else if (key === 'LEFT' || key === 'UP') OmniOS.HostFullScreenStage.sendKey(key === 'LEFT' ? 'ArrowLeft' : 'ArrowUp');
            else if (key === 'ENTER') OmniOS.HostFullScreenStage.sendKey('Enter');
            else if (key === 'BACK') OmniOS.HostFullScreenStage.close();
            return;
        }
        const activeWin = document.querySelector('.os-window.focused') || document.querySelector('.os-window');
        if (activeWin) {
            if (key === 'RIGHT' || key === 'DOWN') {
                const nextBtn = activeWin.querySelector('[data-curl-action="next"]');
                if (nextBtn && !nextBtn.disabled) {
                    nextBtn.click();
                    return;
                }
            }
            if (key === 'LEFT' || key === 'UP') {
                const prevBtn = activeWin.querySelector('[data-curl-action="prev"]');
                if (prevBtn && !prevBtn.disabled) {
                    prevBtn.click();
                    return;
                }
            }
            if (key === 'ENTER') {
                this.performSyntheticClick(client, false);
                return;
            }
            if (key === 'BACK') {
                const backBtn = activeWin.querySelector('[data-nav-action="back"]');
                if (backBtn) {
                    backBtn.click();
                    return;
                }
            }
        }
        const step = 55;
        if (key === 'UP') this.performSyntheticScroll(0, -step);
        else if (key === 'DOWN') this.performSyntheticScroll(0, step);
        else if (key === 'LEFT') this.performSyntheticScroll(-step, 0);
        else if (key === 'RIGHT') this.performSyntheticScroll(step, 0);
        else if (key === 'ENTER') this.performSyntheticClick(client, false);
    },

    performKeyInput(client, text, key, ctrlKey = false, altKey = false, shiftKey = false, metaKey = false) {
        const normKey = String(key || '').toUpperCase();
        const lowerText = String(text || '').toLowerCase();

        // 1. System-wide Desktop Shortcuts
        if (normKey === 'META' || normKey === 'DEX_LAUNCHER' || (metaKey && !text && !key)) {
            if (client?.toggleLauncher) client.toggleLauncher();
            else document.getElementById('launcher-overlay')?.classList.toggle('hidden');
            return;
        }
        if (normKey === 'F11') {
            if (OmniOS.HostFullScreenStage?.isOpen()) {
                OmniOS.HostFullScreenStage.close();
            } else {
                const focusedId = client?.activeWinId || this.resolveWinId(document.querySelector('.os-window.focused') || document.querySelector('.os-window'));
                if (focusedId && client?.launchWindowHostFullScreen) {
                    client.launchWindowHostFullScreen(focusedId);
                }
            }
            return;
        }
        if (normKey === 'ESCAPE' || normKey === 'ESC') {
            if (OmniOS.HostFullScreenStage?.isOpen()) {
                OmniOS.HostFullScreenStage.close();
                return;
            }
            if (client?.closePopups) client.closePopups();
            if (OmniOS.DesktopExtras) OmniOS.DesktopExtras.hideContextMenu();
            return;
        }
        if (altKey && normKey === 'TAB') {
            client?.cycleFocusedWindow?.(Boolean(shiftKey));
            return;
        }
        if (altKey && normKey === 'F4') {
            const focusedId = client?.activeWinId || this.resolveWinId(document.querySelector('.os-window.focused'));
            if (focusedId && client) {
                client.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'close', winId: focusedId });
            }
            return;
        }

        // 2. If Android Host Full-Screen Stage is open & HUD input is not focused, forward straight to Host WebView/PDF
        const activeEl = document.activeElement;
        const inHudInput = activeEl && activeEl.closest && activeEl.closest('#hfs-hud-bar') &&
            (activeEl.tagName === 'INPUT' || activeEl.tagName === 'TEXTAREA');
        if (OmniOS.HostFullScreenStage?.isOpen() && !inHudInput) {
            if (text && !ctrlKey && !altKey && !metaKey && !normKey) {
                OmniOS.HostFullScreenStage.sendText(text);
            } else {
                const mappedKey = this.mapRemoteKeyName(normKey, text);
                OmniOS.HostFullScreenStage.sendKey(mappedKey, ctrlKey, altKey, shiftKey, metaKey);
            }
            return;
        }

        // 3. Focused Window Shortcuts (Browser Ctrl+L/T/W/R, PDF Ctrl+F, Office Suite & Studios Ctrl+S)
        const focusedWin = document.querySelector('.os-window.focused') || document.querySelector('.os-window');
        if (ctrlKey && !altKey && focusedWin) {
            const focusedAppId = focusedWin.getAttribute('data-app-id') || '';
            const winId = this.resolveWinId(focusedWin);
            if (focusedAppId === 'browser') {
                if (lowerText === 'l' || normKey === 'L') {
                    const urlEl = focusedWin.querySelector(`#br-url-${winId}`);
                    if (urlEl) {
                        urlEl.focus();
                        urlEl.select();
                        this.activeFocusedInput = urlEl;
                    }
                    return;
                }
                if (lowerText === 't' || normKey === 'T') {
                    focusedWin.querySelector(`#br-newtab-${winId}`)?.click();
                    return;
                }
                if (lowerText === 'w' || normKey === 'W') {
                    const activeClose = focusedWin.querySelector('.omni-browser-tab.active .omni-browser-tab-close');
                    if (activeClose) activeClose.click();
                    return;
                }
                if (lowerText === 'r' || normKey === 'R') {
                    focusedWin.querySelector(`#br-reload-${winId}`)?.click();
                    return;
                }
            }
            if (focusedAppId === 'pdf' && (lowerText === 'f' || normKey === 'F')) {
                const findBar = focusedWin.querySelector(`#pdf-find-bar-${winId}`);
                const findInput = focusedWin.querySelector(`#pdf-find-input-${winId}`);
                if (findBar) {
                    findBar.classList.remove('hidden');
                    if (findInput) {
                        findInput.focus();
                        findInput.select();
                        this.activeFocusedInput = findInput;
                    }
                    return;
                }
            }
            if (lowerText === 's' || normKey === 'S') {
                const saveBtn = focusedWin.querySelector(
                    `#od-save-${winId}, #os-save-${winId}, #op-save-${winId}, #om-save-${winId}, #oc-save-${winId}, .md-save-btn, .code-save-btn, .tbl-save-btn, .ph-save-host`
                );
                if (saveBtn) {
                    saveBtn.click();
                    return;
                }
            }
        }

        // 4. If focused window has an active Live WebView Surface and no local input is focused, forward keys directly
        const localInputFocused = activeEl && activeEl !== document.body &&
            (activeEl.tagName === 'INPUT' || activeEl.tagName === 'TEXTAREA' || activeEl.isContentEditable);
        if (!localInputFocused && focusedWin) {
            const liveSurface = focusedWin.querySelector('.omni-browser-live-surface');
            if (liveSurface && !liveSurface.classList.contains('hidden') && typeof liveSurface.__omniLiveSendInput === 'function') {
                if (text && !ctrlKey && !altKey && !metaKey && !normKey) {
                    liveSurface.__omniLiveSendInput({ type: 'text', text });
                } else {
                    const mappedKey = this.mapRemoteKeyName(normKey, text);
                    liveSurface.__omniLiveSendInput({
                        type: 'key',
                        key: mappedKey,
                        ctrl: ctrlKey,
                        alt: altKey,
                        shift: shiftKey,
                        meta: metaKey
                    });
                }
                return;
            }
        }

        // 5. Standard DOM Input/Editor Resolution & Real Editing Shortcuts
        let target = activeEl;
        if (!target || target === document.body) {
            target = this.activeFocusedInput;
        }
        if (!target || target === document.body || !target.isConnected) {
            if (focusedWin) {
                target = focusedWin.querySelector('input:not([type="hidden"]):not([type="file"]), textarea, [contenteditable="true"]');
                if (target) {
                    target.focus();
                    this.activeFocusedInput = target;
                }
            }
        }
        if (!target) return;

        if (ctrlKey && !altKey) {
            const k = lowerText || normKey.toLowerCase();
            if (k === 'a') {
                if (typeof target.select === 'function') target.select();
                else if (target.isContentEditable) target.ownerDocument.execCommand('selectAll', false, null);
                return;
            }
            if (k === 'c') {
                const sel = typeof target.selectionStart === 'number'
                    ? target.value.slice(target.selectionStart, target.selectionEnd)
                    : (window.getSelection ? String(window.getSelection()) : '');
                if (sel) {
                    window.__omniHostClipboard = sel;
                    navigator.clipboard?.writeText?.(sel).catch(() => {});
                }
                return;
            }
            if (k === 'x') {
                if (typeof target.selectionStart === 'number' && target.selectionStart !== target.selectionEnd) {
                    const start = target.selectionStart;
                    const end = target.selectionEnd;
                    const sel = target.value.slice(start, end);
                    window.__omniHostClipboard = sel;
                    navigator.clipboard?.writeText?.(sel).catch(() => {});
                    target.value = target.value.slice(0, start) + target.value.slice(end);
                    target.selectionStart = target.selectionEnd = start;
                    target.dispatchEvent(new Event('input', { bubbles: true }));
                }
                return;
            }
            if (k === 'v') {
                const clip = window.__omniHostClipboard || '';
                if (clip && typeof target.value === 'string') {
                    const start = target.selectionStart ?? target.value.length;
                    const end = target.selectionEnd ?? target.value.length;
                    target.value = target.value.slice(0, start) + clip + target.value.slice(end);
                    target.selectionStart = target.selectionEnd = start + clip.length;
                    target.dispatchEvent(new Event('input', { bubbles: true }));
                } else if (clip && target.isContentEditable) {
                    target.ownerDocument.execCommand('insertText', false, clip);
                }
                return;
            }
            if (k === 'z') {
                target.ownerDocument.execCommand('undo', false, null);
                return;
            }
            if (k === 'y') {
                target.ownerDocument.execCommand('redo', false, null);
                return;
            }
        }

        if (normKey === 'TAB') {
            if (target.tagName === 'TEXTAREA') {
                const start = target.selectionStart ?? target.value.length;
                const end = target.selectionEnd ?? target.value.length;
                target.value = target.value.slice(0, start) + '    ' + target.value.slice(end);
                target.selectionStart = target.selectionEnd = start + 4;
                target.dispatchEvent(new Event('input', { bubbles: true }));
            }
            return;
        }
        if (normKey === 'HOME') {
            if (typeof target.selectionStart === 'number') target.selectionStart = target.selectionEnd = 0;
            return;
        }
        if (normKey === 'END') {
            if (typeof target.value === 'string') target.selectionStart = target.selectionEnd = target.value.length;
            return;
        }
        if (normKey === 'PAGE_UP') { this.performSyntheticScroll(0, -280); return; }
        if (normKey === 'PAGE_DOWN') { this.performSyntheticScroll(0, 280); return; }

        if (normKey === 'BACKSPACE' || normKey === 'DELETE') {
            if (target.isContentEditable) {
                target.ownerDocument.execCommand('delete', false, null);
            } else if (typeof target.value === 'string') {
                const start = target.selectionStart ?? target.value.length;
                const end = target.selectionEnd ?? target.value.length;
                if (start !== end) {
                    target.value = target.value.slice(0, start) + target.value.slice(end);
                    target.selectionStart = target.selectionEnd = start;
                } else if (normKey === 'BACKSPACE' && start > 0) {
                    target.value = target.value.slice(0, start - 1) + target.value.slice(start);
                    target.selectionStart = target.selectionEnd = start - 1;
                } else if (normKey === 'DELETE' && start < target.value.length) {
                    target.value = target.value.slice(0, start) + target.value.slice(start + 1);
                    target.selectionStart = target.selectionEnd = start;
                }
                target.dispatchEvent(new Event('input', { bubbles: true }));
            }
            return;
        }

        if (normKey === 'ENTER') {
            if (target.tagName === 'TEXTAREA') {
                const start = target.selectionStart ?? target.value.length;
                target.value = target.value.slice(0, start) + '\n' + target.value.slice(start);
                target.selectionStart = target.selectionEnd = start + 1;
                target.dispatchEvent(new Event('input', { bubbles: true }));
            } else if (target.isContentEditable) {
                target.ownerDocument.execCommand('insertLineBreak');
            } else {
                target.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                const form = target.closest ? target.closest('form') : null;
                if (form) {
                    form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
                }
            }
            return;
        }

        if (text) {
            if (target.isContentEditable) {
                target.ownerDocument.execCommand('insertText', false, text);
            } else if (typeof target.value === 'string') {
                const start = target.selectionStart ?? target.value.length;
                const end = target.selectionEnd ?? target.value.length;
                target.value = target.value.slice(0, start) + text + target.value.slice(end);
                target.selectionStart = target.selectionEnd = start + text.length;
                target.dispatchEvent(new Event('input', { bubbles: true }));
            }
        }
    },

    mapRemoteKeyName(normKey, text) {
        const map = {
            ENTER: 'Enter',
            BACKSPACE: 'Backspace',
            DELETE: 'Delete',
            TAB: 'Tab',
            ESCAPE: 'Escape',
            ESC: 'Escape',
            SPACE: ' ',
            UP: 'ArrowUp',
            DOWN: 'ArrowDown',
            LEFT: 'ArrowLeft',
            RIGHT: 'ArrowRight',
            HOME: 'Home',
            END: 'End',
            PAGE_UP: 'PageUp',
            PAGE_DOWN: 'PageDown'
        };
        if (map[normKey]) return map[normKey];
        if (text) return text;
        return normKey || '';
    }
};

// ============================================================================
// 3b. ANDROID HOST BACKGROUND FULL-SCREEN FRAME STREAM STAGE (100vw x 100vh)
// ============================================================================
OmniOS.HostFullScreenStage = {
    active: false,
    client: null,
    sessionId: null,
    mode: 'web',
    winId: null,
    pollTimer: null,
    statusTimer: null,
    hudTimer: null,
    resizeTimer: null,
    bound: false,
    isPointerDown: false,
    lastStatus: null,

    isOpen() {
        return this.active;
    },

    ensureBound() {
        if (this.bound) return;
        this.bound = true;

        const stage = document.getElementById('omnios-host-fullscreen-stage');
        const hoverTrigger = document.getElementById('hfs-hover-trigger');
        const exitBtn = document.getElementById('hfs-exit-btn');
        const viewport = document.getElementById('hfs-viewport');

        hoverTrigger?.addEventListener('pointerenter', () => this.revealHudTemporarily());
        hoverTrigger?.addEventListener('pointermove', () => this.revealHudTemporarily());
        exitBtn?.addEventListener('click', () => this.close());

        if (viewport) {
            viewport.addEventListener('pointerdown', (e) => {
                if (!this.active) return;
                if (e.button !== 0) return;
                this.isPointerDown = true;
                const coords = this.normCoordsFromClient(e.clientX, e.clientY);
                if (coords) this.sendInput({ type: 'mousedown', nx: coords.nx, ny: coords.ny });
            });
            viewport.addEventListener('pointermove', (e) => {
                if (!this.active) return;
                if (e.clientY <= 24) this.revealHudTemporarily();
                if (!this.isPointerDown) return;
                const coords = this.normCoordsFromClient(e.clientX, e.clientY);
                if (coords) this.sendInput({ type: 'mousemove', nx: coords.nx, ny: coords.ny });
            });
            viewport.addEventListener('pointerup', (e) => {
                if (!this.active) return;
                const wasDown = this.isPointerDown;
                this.isPointerDown = false;
                if (wasDown) {
                    const coords = this.normCoordsFromClient(e.clientX, e.clientY);
                    if (coords) this.sendInput({ type: 'mouseup', nx: coords.nx, ny: coords.ny });
                }
            });
            viewport.addEventListener('click', (e) => {
                if (!this.active) return;
                const coords = this.normCoordsFromClient(e.clientX, e.clientY);
                if (coords) this.sendInput({ type: 'click', nx: coords.nx, ny: coords.ny });
            });
            viewport.addEventListener('dblclick', (e) => {
                if (!this.active) return;
                const coords = this.normCoordsFromClient(e.clientX, e.clientY);
                if (coords) this.sendInput({ type: 'dblclick', nx: coords.nx, ny: coords.ny });
            });
            viewport.addEventListener('wheel', (e) => {
                if (!this.active) return;
                e.preventDefault();
                const coords = this.normCoordsFromClient(e.clientX, e.clientY);
                if (coords) this.sendInput({ type: 'wheel', nx: coords.nx, ny: coords.ny, dx: e.deltaX, dy: e.deltaY });
            }, { passive: false });
        }

        window.addEventListener('resize', () => {
            if (!this.active) return;
            clearTimeout(this.resizeTimer);
            this.resizeTimer = setTimeout(() => {
                const w = Math.min(1920, Math.max(960, Math.round(window.innerWidth)));
                const h = Math.min(1080, Math.max(540, Math.round(window.innerHeight)));
                this.sendAction('resize', { width: w, height: h });
            }, 260);
        });

        stage?.addEventListener('contextmenu', (e) => {
            if (this.active) e.preventDefault();
        });
    },

    revealHudTemporarily() {
        const stage = document.getElementById('omnios-host-fullscreen-stage');
        if (!stage || !this.active) return;
        stage.classList.add('hud-visible');
        clearTimeout(this.hudTimer);
        this.hudTimer = setTimeout(() => {
            const hud = document.getElementById('hfs-hud-bar');
            const focusedInHud = hud && document.activeElement && hud.contains(document.activeElement);
            if (!focusedInHud) {
                stage.classList.remove('hud-visible');
            }
        }, 2800);
    },

    async open(client, { mode = 'web', url = '', path = '', title = 'Android Host Live', winId = null } = {}) {
        this.ensureBound();
        if (this.active) {
            await this.close();
        }
        this.client = client || window.omniClient;
        this.mode = mode;
        this.winId = winId;
        this.sessionId = `hfs-${mode}-${Date.now()}`;
        this.active = true;

        const stage = document.getElementById('omnios-host-fullscreen-stage');
        const modeBadge = document.getElementById('hfs-mode-badge');
        const titleEl = document.getElementById('hfs-title');
        const veil = document.getElementById('hfs-loading-veil');
        const loadingText = document.getElementById('hfs-loading-text');
        const streamImg = document.getElementById('hfs-stream-img');

        if (stage) {
            stage.classList.remove('hidden');
            stage.focus();
        }
        if (modeBadge) {
            modeBadge.textContent = mode === 'pdf' ? 'HOST PDF' : (mode === 'miniapp' ? 'HOST APP' : 'HOST WEB');
        }
        if (titleEl) titleEl.textContent = title || 'Android Host Live';
        if (loadingText) loadingText.textContent = `Starting ${title || 'Android Host'} Full-Screen...`;
        if (veil) veil.classList.remove('hidden');

        this.buildHudControls(mode, url);
        this.revealHudTemporarily();

        const rawW = Math.max(480, Math.round(window.innerWidth));
        const rawH = Math.max(320, Math.round(window.innerHeight));
        const scaleDown = Math.min(1, 1920 / rawW, 1080 / rawH);
        const width = Math.max(480, Math.round(rawW * scaleDown) & ~1);
        const height = Math.max(320, Math.round(rawH * scaleDown) & ~1);

        try {
            const res = await fetch(this.client.withAuth('/api/omnios/live/open'), {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({
                    sessionId: this.sessionId,
                    mode,
                    url,
                    path,
                    width,
                    height,
                    preferCodec: (mode !== 'pdf' && typeof window.VideoDecoder === 'function') ? 'h264' : 'jpeg'
                })
            });
            const status = await res.json();
            if (!this.active) return;
            this.lastStatus = status;
            this.syncHudStatus(status);
            this.startFrameStream(streamImg, veil);
            this.startStatusPolling();
        } catch (err) {
            console.warn('HostFullScreenStage open failed:', err);
            if (loadingText) loadingText.textContent = 'Host stream connection failed';
        }
    },

    buildLiveWsUrl(sessionId) {
        const proto = location.protocol === 'https:' ? 'wss:' : 'ws:';
        const path = this.client.withAuth(`/api/omnios/live/ws?sessionId=${encodeURIComponent(sessionId)}`);
        return `${proto}//${location.host}${path}`;
    },

    normCoordsFromClient(clientX, clientY) {
        const viewport = document.getElementById('hfs-viewport');
        if (!viewport) return null;
        const rect = viewport.getBoundingClientRect();
        if (rect.width <= 0 || rect.height <= 0) return null;
        const lx = clientX - rect.left;
        const ly = clientY - rect.top;
        const canvas = document.getElementById('hfs-stream-canvas');
        if (canvas && !canvas.classList.contains('hidden') && this.lastCanvasRect && this.lastCanvasRect.w > 10) {
            return {
                nx: Math.max(0, Math.min(1, (lx - this.lastCanvasRect.x) / Math.max(1, this.lastCanvasRect.w))),
                ny: Math.max(0, Math.min(1, (ly - this.lastCanvasRect.y) / Math.max(1, this.lastCanvasRect.h)))
            };
        }
        return {
            nx: Math.max(0, Math.min(1, lx / rect.width)),
            ny: Math.max(0, Math.min(1, ly / rect.height))
        };
    },

    drawHfsBitmap(bitmap) {
        const canvas = document.getElementById('hfs-stream-canvas');
        if (!canvas || !bitmap) return;
        const rect = canvas.getBoundingClientRect();
        const dpr = Math.min(window.devicePixelRatio || 1, 2);
        const cw = Math.max(1, Math.round(rect.width * dpr));
        const ch = Math.max(1, Math.round(rect.height * dpr));
        if (canvas.width !== cw || canvas.height !== ch) {
            canvas.width = cw;
            canvas.height = ch;
        }
        const ctx = canvas.getContext('2d', { alpha: false });
        if (!ctx) return;
        ctx.fillStyle = '#000000';
        ctx.fillRect(0, 0, cw, ch);
        const scale = Math.min(cw / bitmap.width, ch / bitmap.height);
        const dw = Math.round(bitmap.width * scale);
        const dh = Math.round(bitmap.height * scale);
        const dx = Math.round((cw - dw) / 2);
        const dy = Math.round((ch - dh) / 2);
        ctx.imageSmoothingEnabled = true;
        ctx.imageSmoothingQuality = 'high';
        ctx.drawImage(bitmap, dx, dy, dw, dh);
        this.lastCanvasRect = { x: dx / dpr, y: dy / dpr, w: Math.max(1, dw / dpr), h: Math.max(1, dh / dpr) };
    },

    startFrameStream(streamImg, veil) {
        const streamCanvas = document.getElementById('hfs-stream-canvas');
        if ((!streamImg && !streamCanvas) || !this.sessionId) return;
        clearInterval(this.pollTimer);
        this.pollTimer = null;
        if (this.h264Player) {
            this.h264Player.stop();
            this.h264Player = null;
        }

        if (OmniOS.H264StreamPlayer && streamCanvas) {
            streamCanvas.classList.remove('hidden');
            streamImg?.classList.add('hidden');
            this.h264Player = new OmniOS.H264StreamPlayer({
                client: this.client,
                sessionId: this.sessionId,
                canvas: streamCanvas,
                fallbackImg: streamImg,
                bgColor: '#000000',
                onFirstFrame: () => veil?.classList.add('hidden'),
                onCanvasRectChange: (r) => { this.lastCanvasRect = r; },
                onStatus: (st) => {
                    if (!this.active) return;
                    this.lastStatus = st;
                    this.syncHudStatus(st);
                }
            });
            this.h264Player.start();
            return;
        }

        if (streamImg) {
            streamCanvas?.classList.add('hidden');
            streamImg.classList.remove('hidden');
            streamImg.onload = () => veil?.classList.add('hidden');
            streamImg.src = this.client.withAuth(`/api/omnios/live/stream?sessionId=${encodeURIComponent(this.sessionId)}&t=${Date.now()}`);
        }
    },

    startStatusPolling() {
        clearInterval(this.statusTimer);
        if (this.h264Player) return; // Status pushed live over WebSocket
        this.statusTimer = setInterval(async () => {
            if (!this.active || !this.sessionId || !this.client) return;
            try {
                const res = await fetch(this.client.withAuth(`/api/omnios/live/status?sessionId=${encodeURIComponent(this.sessionId)}`));
                if (!res.ok) return;
                const status = await res.json();
                if (!this.active) return;
                this.lastStatus = status;
                this.syncHudStatus(status);
            } catch (_) {}
        }, 1800);
    },

    buildHudControls(mode, initialUrl) {
        const wrap = document.getElementById('hfs-hud-controls');
        if (!wrap) return;

        if (mode === 'web') {
            wrap.innerHTML = `
                <button class="hfs-btn" id="hfs-web-back" title="Back">◀</button>
                <button class="hfs-btn" id="hfs-web-fwd" title="Forward">▶</button>
                <button class="hfs-btn" id="hfs-web-reload" title="Reload">↻</button>
                <form id="hfs-web-form" style="display:flex;align-items:center;gap:6px;">
                    <input class="hfs-url-input" id="hfs-web-url" type="text" value="${this.client.escapeHtml(initialUrl || '')}" placeholder="Search or enter URL..." autocomplete="off" spellcheck="false" />
                    <button class="hfs-btn" type="submit">Go</button>
                </form>
            `;
            wrap.querySelector('#hfs-web-back')?.addEventListener('click', () => this.sendAction('back'));
            wrap.querySelector('#hfs-web-fwd')?.addEventListener('click', () => this.sendAction('forward'));
            wrap.querySelector('#hfs-web-reload')?.addEventListener('click', () => this.sendAction('reload'));
            wrap.querySelector('#hfs-web-form')?.addEventListener('submit', (e) => {
                e.preventDefault();
                const inp = wrap.querySelector('#hfs-web-url');
                if (inp) {
                    this.navigate(inp.value);
                    inp.blur();
                }
            });
        } else if (mode === 'pdf') {
            wrap.innerHTML = `
                <button class="hfs-btn" id="hfs-pdf-prev">◀</button>
                <span class="hfs-btn" id="hfs-pdf-page" style="pointer-events:none;">1 / 1</span>
                <button class="hfs-btn" id="hfs-pdf-next">▶</button>
                <button class="hfs-btn" id="hfs-pdf-zout">−</button>
                <button class="hfs-btn" id="hfs-pdf-zin">+</button>
                <button class="hfs-btn" id="hfs-pdf-fit">Fit Page</button>
                <button class="hfs-btn" id="hfs-pdf-rot">⟳</button>
                <button class="hfs-btn" id="hfs-pdf-theme">☀ Day</button>
            `;
            const pdfThemes = ['day', 'night', 'sepia'];
            const pdfThemeLabels = { day: '☀ Day', night: '🌙 Night', sepia: '📖 Sepia' };
            let curThemeIdx = 0;
            let curFit = 'width';

            wrap.querySelector('#hfs-pdf-prev')?.addEventListener('click', () => this.sendAction('prev_page'));
            wrap.querySelector('#hfs-pdf-next')?.addEventListener('click', () => this.sendAction('next_page'));
            wrap.querySelector('#hfs-pdf-zout')?.addEventListener('click', () => this.sendAction('zoom_out'));
            wrap.querySelector('#hfs-pdf-zin')?.addEventListener('click', () => this.sendAction('zoom_in'));
            wrap.querySelector('#hfs-pdf-rot')?.addEventListener('click', () => this.sendAction('rotate'));
            wrap.querySelector('#hfs-pdf-fit')?.addEventListener('click', (e) => {
                curFit = curFit === 'width' ? 'page' : 'width';
                e.currentTarget.textContent = curFit === 'width' ? 'Fit Page' : 'Fit Width';
                this.sendAction('set_fit', { fitMode: curFit });
            });
            wrap.querySelector('#hfs-pdf-theme')?.addEventListener('click', (e) => {
                curThemeIdx = (curThemeIdx + 1) % pdfThemes.length;
                const t = pdfThemes[curThemeIdx];
                e.currentTarget.textContent = pdfThemeLabels[t];
                this.sendAction('set_theme', { theme: t });
            });
        } else {
            wrap.innerHTML = `
                <button class="hfs-btn" id="hfs-mini-reload">↻ Reload</button>
            `;
            wrap.querySelector('#hfs-mini-reload')?.addEventListener('click', () => this.sendAction('reload'));
        }
    },

    syncHudStatus(status) {
        if (!status) return;
        const titleEl = document.getElementById('hfs-title');
        if (titleEl && status.title) titleEl.textContent = status.title;

        if (this.mode === 'web') {
            const urlInp = document.getElementById('hfs-web-url');
            if (urlInp && document.activeElement !== urlInp && status.url) {
                urlInp.value = status.url;
            }
        } else if (this.mode === 'pdf') {
            const pageEl = document.getElementById('hfs-pdf-page');
            if (pageEl && status.pageCount) {
                pageEl.textContent = `${(status.page || 0) + 1} / ${status.pageCount}`;
            }
        }
    },

    async navigate(rawUrl) {
        if (!this.active || !this.sessionId || !this.client) return;
        const resolved = OmniOS.AppRenderers.resolveBrowserInput(rawUrl, 'google');
        if (!resolved || resolved === 'about:home') return;
        try {
            const res = await fetch(this.client.withAuth('/api/omnios/live/navigate'), {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ sessionId: this.sessionId, url: resolved })
            });
            const status = await res.json();
            this.syncHudStatus(status);
        } catch (_) {}
    },

    async sendAction(action, extra = {}) {
        if (!this.active || !this.sessionId || !this.client) return;
        try {
            const res = await fetch(this.client.withAuth('/api/omnios/live/action'), {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ sessionId: this.sessionId, action, ...extra })
            });
            if (res.ok) {
                const status = await res.json();
                this.syncHudStatus(status);
            }
        } catch (_) {}
    },

    sendInput(payload) {
        if (!this.active || !this.sessionId || !this.client) return;
        if (this.h264Player && this.h264Player.sendInput(payload)) {
            return;
        }
        fetch(this.client.withAuth('/api/omnios/live/input'), {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ sessionId: this.sessionId, ...payload })
        }).catch(() => {});
    },

    sendKey(key, ctrl = false, alt = false, shift = false, meta = false) {
        this.sendInput({ type: 'key', key, ctrl, alt, shift, meta });
    },

    sendText(text) {
        this.sendInput({ type: 'text', text });
    },

    async close() {
        if (!this.active) return;
        const sid = this.sessionId;
        const c = this.client;
        this.active = false;
        this.sessionId = null;
        this.isPointerDown = false;
        clearInterval(this.pollTimer);
        clearInterval(this.statusTimer);
        clearTimeout(this.hudTimer);
        this.pollTimer = null;
        this.statusTimer = null;
        if (this.h264Player) {
            this.h264Player.stop();
            this.h264Player = null;
        }

        const stage = document.getElementById('omnios-host-fullscreen-stage');
        const streamImg = document.getElementById('hfs-stream-img');
        if (streamImg) streamImg.removeAttribute('src');
        if (stage) stage.classList.add('hidden');

        if (sid && c) {
            fetch(c.withAuth('/api/omnios/live/close'), {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ sessionId: sid })
            }).catch(() => {});
        }
    }
};

// ============================================================================
// 4. PRESENTATION-READY APP RENDERERS (PDF 3D PAGE-CURL, OFFICE & CAST BROWSER)
// ============================================================================
OmniOS.AppRenderers = {

    // ------------------------------------------------------------------------
    // A. 3D PAGE-CURL PDF VIEWER (Native Android PdfRenderer Backed)
    // ------------------------------------------------------------------------
    async renderPdfCurlViewer(client, winId, container, appData) {
        const filePath = appData?.filePath || '';
        const fileName = appData?.fileName || 'Document.pdf';

        if (!filePath) {
            // Show shared PDF picker or sample presentation deck
            await this.renderSharedFileSelector(client, winId, container, {
                title: 'PDF Reader (3D Page-Curl)',
                subtitle: 'Select a shared PDF document to present with 3D Page-Curl transitions',
                extensions: ['pdf'],
                appId: 'pdf'
            });
            return;
        }

        const parentWinEl = container.closest?.('.os-window');
        if (parentWinEl) {
            parentWinEl.dataset.pdfPath = filePath;
            parentWinEl.dataset.pdfName = fileName;
        }

        container.innerHTML = `
            <div class="pdf-curl-viewer" data-curl-navigable="true">
                <div class="pdf-curl-toolbar" style="flex-wrap:wrap;gap:6px;">
                    <button class="btn-secondary" id="pdf-open-other-${winId}" style="padding:5px 10px; font-size:12px;" title="Open another PDF">📂</button>
                    <button class="btn-secondary" id="pdf-thumb-toggle-${winId}" style="padding:5px 10px; font-size:12px;">Pages</button>
                    <strong style="font-size:13px; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; max-width:200px;">${client.escapeHtml(fileName)}</strong>
                    <div style="flex:1;"></div>
                    <button class="btn-secondary" id="pdf-prev-${winId}" data-curl-action="prev" style="padding:5px 10px; font-size:12px;">◀</button>
                    <input id="pdf-page-jump-${winId}" type="number" min="1" value="1" style="width:46px;padding:3px 6px;border-radius:6px;border:1px solid rgba(255,255,255,0.16);background:rgba(0,0,0,0.35);color:#fff;font-size:12px;text-align:center;" title="Jump to page" />
                    <span id="pdf-page-indicator-${winId}" style="font-size:12px; min-width:34px; font-variant-numeric:tabular-nums; opacity:0.8;">/ 1</span>
                    <button class="btn-secondary" id="pdf-next-${winId}" data-curl-action="next" style="padding:5px 10px; font-size:12px;">▶</button>
                    <div style="width:1px; height:20px; background:rgba(255,255,255,0.12); margin:0 2px;"></div>
                    <button class="btn-secondary" id="pdf-zoom-out-${winId}" style="padding:5px 9px; font-size:12px;">−</button>
                    <button class="btn-secondary" id="pdf-zoom-label-${winId}" style="padding:5px 8px; font-size:11px; min-width:46px;" title="Reset Zoom">100%</button>
                    <button class="btn-secondary" id="pdf-zoom-in-${winId}" style="padding:5px 9px; font-size:12px;">+</button>
                    <button class="btn-secondary" id="pdf-rotate-${winId}" style="padding:5px 9px; font-size:12px;" title="Rotate 90°">⟳</button>
                    <button class="btn-secondary" id="pdf-search-toggle-${winId}" style="padding:5px 9px; font-size:12px;" title="Search Text in PDF (Ctrl+F)">🔍 Find</button>
                    <button class="btn-secondary" id="pdf-theme-${winId}" style="padding:5px 9px; font-size:12px;" title="Reading Theme">☀ Day</button>
                    <button class="btn-secondary" id="pdf-laser-${winId}" style="padding:5px 10px; font-size:12px;" title="Toggle Laser Pointer">🔴</button>
                    <button class="btn-secondary" id="pdf-host-fullscreen-${winId}" style="padding:5px 10px; font-size:12px; background:rgba(56,189,248,0.2); border-color:rgba(56,189,248,0.45); color:#e0f2fe;" title="Host Full-Screen PDF">⛶ Full</button>
                </div>
                <div class="office-find-bar hidden" id="pdf-find-bar-${winId}">
                    <input type="text" id="pdf-find-input-${winId}" placeholder="Search text across PDF pages..." style="width:220px;" />
                    <button class="office-tb-btn" id="pdf-find-next-${winId}">Find Next</button>
                    <span id="pdf-find-status-${winId}" style="font-size:11px; color:#38bdf8;"></span>
                    <div style="flex:1;"></div>
                    <button class="office-tb-btn" id="pdf-find-close-${winId}">✕</button>
                </div>
                <div class="pdf-curl-workspace">
                    <div class="pdf-curl-thumbs" id="pdf-thumbs-${winId}"></div>
                    <div class="pdf-curl-stage" id="pdf-stage-${winId}" tabindex="0">
                        <div class="pdf-book-frame" id="pdf-book-frame-${winId}">
                            <div class="pdf-page-sheet" id="pdf-sheet-current-${winId}">
                                <img id="pdf-img-current-${winId}" alt="PDF Page" />
                                <div class="page-curl-fold-overlay"></div>
                                <div class="page-curl-corner-peel" id="pdf-peel-${winId}" title="Click or drag corner to curl page"></div>
                            </div>
                            <div class="laser-pointer-dot" id="pdf-laser-dot-${winId}"></div>
                        </div>
                    </div>
                </div>
            </div>
        `;

        const infoUrl = client.withAuth(`/api/files/pdf/info?path=${encodeURIComponent(filePath)}`);
        let pageCount = 1;
        let currentPage = 0;
        let zoomPercent = 100;
        let rotationDeg = 0;
        let themeIdx = 0;
        const pdfThemes = [
            { cls: '', label: '☀ Day' },
            { cls: 'pdf-theme-night', label: '🌙 Night' },
            { cls: 'pdf-theme-sepia', label: '📖 Sepia' }
        ];
        let isCurling = false;
        let laserActive = false;

        try {
            const res = await fetch(infoUrl);
            const info = await res.json();
            if (info && info.pageCount) {
                pageCount = Math.max(1, info.pageCount);
            }
        } catch (err) {
            console.warn('PDF info fetch failed:', err);
        }

        const imgCurrent = container.querySelector(`#pdf-img-current-${winId}`);
        const sheetCurrent = container.querySelector(`#pdf-sheet-current-${winId}`);
        const bookFrame = container.querySelector(`#pdf-book-frame-${winId}`);
        const stageEl = container.querySelector(`#pdf-stage-${winId}`);
        const indicator = container.querySelector(`#pdf-page-indicator-${winId}`);
        const pageJumpInput = container.querySelector(`#pdf-page-jump-${winId}`);
        const prevBtn = container.querySelector(`#pdf-prev-${winId}`);
        const nextBtn = container.querySelector(`#pdf-next-${winId}`);
        const thumbsContainer = container.querySelector(`#pdf-thumbs-${winId}`);
        const zoomLabel = container.querySelector(`#pdf-zoom-label-${winId}`);
        const themeBtn = container.querySelector(`#pdf-theme-${winId}`);
        const laserBtn = container.querySelector(`#pdf-laser-${winId}`);
        const laserDot = container.querySelector(`#pdf-laser-dot-${winId}`);

        const getPageUrl = (pageIdx, scale = 1.8) =>
            client.withAuth(`/api/files/pdf/page?path=${encodeURIComponent(filePath)}&page=${pageIdx}&scale=${scale}`);

        const updateControls = () => {
            if (indicator) indicator.textContent = `/ ${pageCount}`;
            if (pageJumpInput) {
                pageJumpInput.max = String(pageCount);
                pageJumpInput.value = String(currentPage + 1);
            }
            if (prevBtn) prevBtn.disabled = currentPage <= 0;
            if (nextBtn) nextBtn.disabled = currentPage >= pageCount - 1;
            if (zoomLabel) zoomLabel.textContent = `${zoomPercent}%`;
            if (bookFrame) {
                bookFrame.style.transform = `scale(${zoomPercent / 100}) rotate(${rotationDeg}deg)`;
                bookFrame.style.transformOrigin = 'center center';
            }
            thumbsContainer?.querySelectorAll('.pdf-thumb-item').forEach((el, idx) => {
                const isAct = idx === currentPage;
                el.classList.toggle('active', isAct);
                if (isAct) el.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
            });
        };

        const buildThumbnails = () => {
            if (!thumbsContainer) return;
            thumbsContainer.innerHTML = '';
            const maxThumbs = Math.min(pageCount, 60);
            for (let i = 0; i < maxThumbs; i++) {
                const item = document.createElement('div');
                item.className = `pdf-thumb-item ${i === 0 ? 'active' : ''}`;
                item.innerHTML = `
                    <img src="${getPageUrl(i, 0.45)}" loading="lazy" alt="Page ${i + 1}" />
                    <div class="pdf-thumb-num">Page ${i + 1}</div>
                `;
                item.addEventListener('click', () => {
                    if (i !== currentPage && !isCurling) {
                        turnToPage(i, i > currentPage ? 'next' : 'prev');
                    }
                });
                thumbsContainer.appendChild(item);
            }
        };

        const turnToPage = (targetPage, direction) => {
            if (isCurling || targetPage < 0 || targetPage >= pageCount || targetPage === currentPage) return;
            isCurling = true;

            const animClass = direction === 'next' ? 'curl-next-anim' : 'curl-prev-anim';
            sheetCurrent.classList.remove('curl-next-anim', 'curl-prev-anim');
            void sheetCurrent.offsetWidth;
            sheetCurrent.classList.add(animClass);

            const preload = new Image();
            preload.src = getPageUrl(targetPage, zoomPercent > 130 ? 2.2 : 1.8);

            setTimeout(() => {
                currentPage = targetPage;
                imgCurrent.src = preload.src;
                updateControls();
            }, 340);

            setTimeout(() => {
                sheetCurrent.classList.remove('curl-next-anim', 'curl-prev-anim');
                isCurling = false;
            }, 690);
        };

        imgCurrent.src = getPageUrl(0, 1.8);
        buildThumbnails();
        updateControls();

        container.querySelector(`#pdf-open-other-${winId}`)?.addEventListener('click', () => {
            this.renderSharedFileSelector(client, winId, container, {
                title: 'PDF Reader (3D Page-Curl)',
                subtitle: 'Select a shared PDF document to present with 3D Page-Curl transitions',
                extensions: ['pdf'],
                appId: 'pdf'
            });
        });
        prevBtn?.addEventListener('click', () => turnToPage(currentPage - 1, 'prev'));
        nextBtn?.addEventListener('click', () => turnToPage(currentPage + 1, 'next'));
        pageJumpInput?.addEventListener('keydown', (e) => {
            if (e.key === 'Enter') {
                const target = Math.max(1, Math.min(pageCount, parseInt(pageJumpInput.value, 10) || 1)) - 1;
                turnToPage(target, target >= currentPage ? 'next' : 'prev');
            }
        });
        container.querySelector(`#pdf-peel-${winId}`)?.addEventListener('click', () => {
            if (currentPage < pageCount - 1) turnToPage(currentPage + 1, 'next');
        });
        container.querySelector(`#pdf-thumb-toggle-${winId}`)?.addEventListener('click', () => {
            if (thumbsContainer) {
                thumbsContainer.style.display = thumbsContainer.style.display === 'none' ? 'flex' : 'none';
            }
        });
        container.querySelector(`#pdf-zoom-in-${winId}`)?.addEventListener('click', () => {
            zoomPercent = Math.min(250, zoomPercent + 20);
            updateControls();
        });
        container.querySelector(`#pdf-zoom-out-${winId}`)?.addEventListener('click', () => {
            zoomPercent = Math.max(60, zoomPercent - 20);
            updateControls();
        });
        zoomLabel?.addEventListener('click', () => {
            zoomPercent = 100;
            updateControls();
        });
        container.querySelector(`#pdf-rotate-${winId}`)?.addEventListener('click', () => {
            rotationDeg = (rotationDeg + 90) % 360;
            updateControls();
        });
        themeBtn?.addEventListener('click', () => {
            sheetCurrent.classList.remove('pdf-theme-night', 'pdf-theme-sepia');
            themeIdx = (themeIdx + 1) % pdfThemes.length;
            if (pdfThemes[themeIdx].cls) sheetCurrent.classList.add(pdfThemes[themeIdx].cls);
            themeBtn.textContent = pdfThemes[themeIdx].label;
        });
        stageEl?.addEventListener('wheel', (e) => {
            if (e.ctrlKey) {
                e.preventDefault();
                zoomPercent = Math.max(60, Math.min(250, zoomPercent + (e.deltaY < 0 ? 15 : -15)));
                updateControls();
            }
        }, { passive: false });
        stageEl?.addEventListener('keydown', (e) => {
            if (e.key === 'ArrowRight' || e.key === 'PageDown') {
                e.preventDefault();
                turnToPage(currentPage + 1, 'next');
            } else if (e.key === 'ArrowLeft' || e.key === 'PageUp') {
                e.preventDefault();
                turnToPage(currentPage - 1, 'prev');
            }
        });
        laserBtn?.addEventListener('click', () => {
            laserActive = !laserActive;
            laserBtn.style.background = laserActive ? 'rgba(239,68,68,0.28)' : '';
            if (laserDot) laserDot.style.display = laserActive ? 'block' : 'none';
        });
        bookFrame?.addEventListener('pointermove', (e) => {
            if (!laserActive || !laserDot) return;
            const rect = bookFrame.getBoundingClientRect();
            laserDot.style.left = `${e.clientX - rect.left}px`;
            laserDot.style.top = `${e.clientY - rect.top}px`;
        });
        // PDF Text Search (PdfBox-backed per-page text index)
        const findBar = container.querySelector(`#pdf-find-bar-${winId}`);
        const findInput = container.querySelector(`#pdf-find-input-${winId}`);
        const findStatus = container.querySelector(`#pdf-find-status-${winId}`);
        let pdfPagesText = null;
        let lastSearchHitIdx = -1;

        const runPdfTextSearch = async () => {
            const q = (findInput?.value || '').trim().toLowerCase();
            if (!q) return;
            if (!pdfPagesText) {
                if (findStatus) findStatus.textContent = 'Indexing PDF text...';
                try {
                    const res = await fetch(client.withAuth(`/api/files/pdf/text?path=${encodeURIComponent(filePath)}`));
                    const data = await res.json();
                    pdfPagesText = Array.isArray(data.pages) ? data.pages : [];
                } catch (_) {
                    pdfPagesText = [];
                }
            }
            const matches = [];
            (pdfPagesText || []).forEach((p, idx) => {
                if (String(p.text || '').toLowerCase().includes(q)) {
                    matches.push(idx);
                }
            });
            if (matches.length === 0) {
                if (findStatus) findStatus.textContent = 'No matches found';
                return;
            }
            lastSearchHitIdx = (lastSearchHitIdx + 1) % matches.length;
            const targetPage = matches[lastSearchHitIdx];
            if (findStatus) findStatus.textContent = `Match ${lastSearchHitIdx + 1}/${matches.length} (Page ${targetPage + 1})`;
            if (targetPage !== currentPage) {
                turnToPage(targetPage, targetPage > currentPage ? 'next' : 'prev');
            }
        };

        container.querySelector(`#pdf-search-toggle-${winId}`)?.addEventListener('click', () => {
            findBar?.classList.toggle('hidden');
            if (!findBar?.classList.contains('hidden')) findInput?.focus();
        });
        container.querySelector(`#pdf-find-close-${winId}`)?.addEventListener('click', () => findBar?.classList.add('hidden'));
        container.querySelector(`#pdf-find-next-${winId}`)?.addEventListener('click', runPdfTextSearch);
        findInput?.addEventListener('keydown', (e) => {
            if (e.key === 'Enter') {
                e.preventDefault();
                runPdfTextSearch();
            }
        });

        container.querySelector(`#pdf-host-fullscreen-${winId}`)?.addEventListener('click', () => {
            OmniOS.HostFullScreenStage?.open(client, {
                mode: 'pdf',
                path: filePath,
                title: fileName,
                winId
            });
        });
    },

    // ------------------------------------------------------------------------
    // B. OFFICE & SLIDES PRESENTATION & EDITING SUITE (DOCX, PPTX, XLSX, CSV, MD, TXT)
    // ------------------------------------------------------------------------
    async renderOfficeViewer(client, winId, container, appData) {
        if (OmniOS.OfficeSuite && typeof OmniOS.OfficeSuite.renderOfficeWindow === 'function') {
            await OmniOS.OfficeSuite.renderOfficeWindow(client, winId, container, appData);
            return;
        }
        const filePath = appData?.filePath || '';
        const fileName = appData?.fileName || '';

        if (!filePath) {
            await this.renderSharedFileSelector(client, winId, container, {
                title: 'Office & Slides Presentation Studio',
                subtitle: 'Open Word (.docx/.doc), PowerPoint (.pptx/.ppt), or Excel (.xlsx/.xls) files for live presentation',
                extensions: ['doc', 'docx', 'ppt', 'pptx', 'xls', 'xlsx', 'csv'],
                appId: 'office_viewer'
            });
            return;
        }

        container.innerHTML = `
            <div class="office-viewer-shell">
                <div class="office-toolbar">
                    <span class="badge" style="background:rgba(56,189,248,0.18); color:#38bdf8; padding:3px 8px; border-radius:6px; font-size:11px;">Loading...</span>
                    <strong style="font-size:13px;">${client.escapeHtml(fileName)}</strong>
                </div>
                <div class="office-stage" style="align-items:center; justify-content:center;">
                    <div style="color:#94a3b8; font-size:14px;">Preparing high-definition document preview...</div>
                </div>
            </div>
        `;

        try {
            const res = await fetch(client.withAuth(`/api/files/office/preview?path=${encodeURIComponent(filePath)}`));
            const data = await res.json();
            if (data.error) {
                container.innerHTML = `<div style="padding:24px; color:#f87171;">Error loading document: ${client.escapeHtml(data.error)}</div>`;
                return;
            }

            if (data.docType === 'slides') {
                this.renderPowerPointDeck(client, winId, container, data);
            } else if (data.docType === 'sheets') {
                this.renderExcelWorkbook(client, winId, container, data);
            } else {
                this.renderWordDocument(client, winId, container, data);
            }
        } catch (err) {
            container.innerHTML = `<div style="padding:24px; color:#f87171;">Failed to load Office document: ${client.escapeHtml(err.message)}</div>`;
        }
    },

    renderWordDocument(client, winId, container, data) {
        const pages = (data.pages && data.pages.length > 0) ? data.pages : ['<p>Empty Document</p>'];
        let currentPage = 0;
        let isCurling = false;

        container.innerHTML = `
            <div class="office-viewer-shell" data-curl-navigable="true">
                <div class="office-toolbar">
                    <span style="background:rgba(59,130,246,0.22); color:#60a5fa; padding:3px 9px; border-radius:6px; font-size:11px; font-weight:600;">WORD</span>
                    <strong style="font-size:13px; overflow:hidden; text-overflow:ellipsis; white-space:nowrap;">${client.escapeHtml(data.fileName || 'Document.docx')}</strong>
                    <div style="flex:1;"></div>
                    <button class="btn-secondary" id="word-prev-${winId}" data-curl-action="prev" style="padding:5px 12px; font-size:12px;">◀ Prev Page</button>
                    <span id="word-page-ind-${winId}" style="font-size:12px; min-width:85px; text-align:center;">Page 1 / ${pages.length}</span>
                    <button class="btn-secondary" id="word-next-${winId}" data-curl-action="next" style="padding:5px 12px; font-size:12px;">Next Page ▶</button>
                </div>
                <div class="office-stage" style="perspective:1800px;">
                    <div class="office-word-page pdf-page-sheet" id="word-page-sheet-${winId}" style="position:relative; height:auto; min-height:760px;">
                        <div id="word-page-content-${winId}">${pages[0]}</div>
                        <div class="page-curl-fold-overlay"></div>
                    </div>
                </div>
            </div>
        `;

        const sheet = container.querySelector(`#word-page-sheet-${winId}`);
        const contentEl = container.querySelector(`#word-page-content-${winId}`);
        const ind = container.querySelector(`#word-page-ind-${winId}`);
        const prevBtn = container.querySelector(`#word-prev-${winId}`);
        const nextBtn = container.querySelector(`#word-next-${winId}`);

        const updateWordPage = (targetIdx, dir) => {
            if (isCurling || targetIdx < 0 || targetIdx >= pages.length) return;
            isCurling = true;
            const cls = dir === 'next' ? 'curl-next-anim' : 'curl-prev-anim';
            sheet.classList.remove('curl-next-anim', 'curl-prev-anim');
            void sheet.offsetWidth;
            sheet.classList.add(cls);

            setTimeout(() => {
                currentPage = targetIdx;
                contentEl.innerHTML = pages[currentPage];
                if (ind) ind.textContent = `Page ${currentPage + 1} / ${pages.length}`;
                if (prevBtn) prevBtn.disabled = currentPage <= 0;
                if (nextBtn) nextBtn.disabled = currentPage >= pages.length - 1;
            }, 320);

            setTimeout(() => {
                sheet.classList.remove('curl-next-anim', 'curl-prev-anim');
                isCurling = false;
            }, 680);
        };

        if (prevBtn) prevBtn.disabled = true;
        if (nextBtn) nextBtn.disabled = pages.length <= 1;
        prevBtn?.addEventListener('click', () => updateWordPage(currentPage - 1, 'prev'));
        nextBtn?.addEventListener('click', () => updateWordPage(currentPage + 1, 'next'));
    },

    renderPowerPointDeck(client, winId, container, data) {
        const slides = (data.slides && data.slides.length > 0) ? data.slides : [{ index: 1, title: 'Empty Deck', bodyHtml: '' }];
        let currentIdx = 0;
        let isCurling = false;

        container.innerHTML = `
            <div class="office-viewer-shell" data-curl-navigable="true">
                <div class="office-toolbar">
                    <span style="background:rgba(249,115,22,0.22); color:#fb923c; padding:3px 9px; border-radius:6px; font-size:11px; font-weight:600;">SLIDES</span>
                    <strong style="font-size:13px; overflow:hidden; text-overflow:ellipsis; white-space:nowrap;">${client.escapeHtml(data.fileName || 'Presentation.pptx')}</strong>
                    <div style="flex:1;"></div>
                    <button class="btn-secondary" id="ppt-prev-${winId}" data-curl-action="prev" style="padding:5px 12px; font-size:12px;">◀ Prev Slide</button>
                    <span id="ppt-ind-${winId}" style="font-size:12px; min-width:90px; text-align:center;">Slide 1 / ${slides.length}</span>
                    <button class="btn-secondary" id="ppt-next-${winId}" data-curl-action="next" style="padding:5px 12px; font-size:12px;">Next Slide ▶</button>
                </div>
                <div class="office-stage" style="align-items:center; justify-content:center; perspective:1800px;">
                    <div class="office-slide-card pdf-page-sheet" id="ppt-card-${winId}">
                        <div class="office-slide-title" id="ppt-title-${winId}"></div>
                        <div class="office-slide-body" id="ppt-body-${winId}"></div>
                        <div class="page-curl-fold-overlay"></div>
                    </div>
                </div>
            </div>
        `;

        const card = container.querySelector(`#ppt-card-${winId}`);
        const titleEl = container.querySelector(`#ppt-title-${winId}`);
        const bodyEl = container.querySelector(`#ppt-body-${winId}`);
        const indEl = container.querySelector(`#ppt-ind-${winId}`);
        const prevBtn = container.querySelector(`#ppt-prev-${winId}`);
        const nextBtn = container.querySelector(`#ppt-next-${winId}`);

        const populateSlide = (idx) => {
            const s = slides[idx];
            if (titleEl) titleEl.textContent = s.title || `Slide ${idx + 1}`;
            let html = s.bodyHtml || '';
            if (s.imageDataUrl) {
                html = `<div style="margin-bottom:14px; text-align:center;"><img src="${s.imageDataUrl}" style="max-height:240px; max-width:100%; border-radius:8px;" /></div>` + html;
            }
            if (bodyEl) bodyEl.innerHTML = html;
            if (indEl) indEl.textContent = `Slide ${idx + 1} / ${slides.length}`;
            if (prevBtn) prevBtn.disabled = idx <= 0;
            if (nextBtn) nextBtn.disabled = idx >= slides.length - 1;
        };

        const transitionSlide = (targetIdx, dir) => {
            if (isCurling || targetIdx < 0 || targetIdx >= slides.length) return;
            isCurling = true;
            const cls = dir === 'next' ? 'curl-next-anim' : 'curl-prev-anim';
            card.classList.remove('curl-next-anim', 'curl-prev-anim');
            void card.offsetWidth;
            card.classList.add(cls);

            setTimeout(() => {
                currentIdx = targetIdx;
                populateSlide(currentIdx);
            }, 320);

            setTimeout(() => {
                card.classList.remove('curl-next-anim', 'curl-prev-anim');
                isCurling = false;
            }, 680);
        };

        populateSlide(0);
        prevBtn?.addEventListener('click', () => transitionSlide(currentIdx - 1, 'prev'));
        nextBtn?.addEventListener('click', () => transitionSlide(currentIdx + 1, 'next'));
    },

    renderExcelWorkbook(client, winId, container, data) {
        const sheets = (data.sheets && data.sheets.length > 0) ? data.sheets : [{ name: 'Sheet 1', rows: [['Empty']] }];
        let activeSheetIdx = 0;

        container.innerHTML = `
            <div class="office-viewer-shell">
                <div class="office-toolbar">
                    <span style="background:rgba(16,185,129,0.22); color:#34d399; padding:3px 9px; border-radius:6px; font-size:11px; font-weight:600;">SHEETS</span>
                    <strong style="font-size:13px;">${client.escapeHtml(data.fileName || 'Workbook.xlsx')}</strong>
                    <div class="office-sheet-tabs" id="xls-tabs-${winId}" style="margin-left:16px;"></div>
                </div>
                <div class="office-stage" style="padding:0; overflow:auto; background:#ffffff;">
                    <div id="xls-table-wrap-${winId}" style="width:100%;"></div>
                </div>
            </div>
        `;

        const tabsWrap = container.querySelector(`#xls-tabs-${winId}`);
        const tableWrap = container.querySelector(`#xls-table-wrap-${winId}`);

        const renderSheetTable = (idx) => {
            activeSheetIdx = idx;
            const sheet = sheets[idx];
            const rows = sheet.rows || [];
            tabsWrap.innerHTML = sheets.map((s, i) => `
                <button class="office-sheet-tab ${i === activeSheetIdx ? 'active' : ''}" data-sheet-idx="${i}">
                    ${client.escapeHtml(s.name || `Sheet ${i + 1}`)}
                </button>
            `).join('');

            tabsWrap.querySelectorAll('.office-sheet-tab').forEach(btn => {
                btn.addEventListener('click', () => renderSheetTable(Number(btn.dataset.sheetIdx)));
            });

            if (rows.length === 0) {
                tableWrap.innerHTML = `<div style="padding:24px; color:#64748b;">Empty worksheet</div>`;
                return;
            }

            const maxCols = rows.reduce((m, r) => Math.max(m, r.length), 1);
            const colHeaders = Array.from({ length: maxCols }, (_, i) => {
                let label = '';
                let n = i;
                while (n >= 0) {
                    label = String.fromCharCode(65 + (n % 26)) + label;
                    n = Math.floor(n / 26) - 1;
                }
                return `<th>${label}</th>`;
            }).join('');

            const bodyHtml = rows.map((r, rIdx) => {
                const cells = Array.from({ length: maxCols }, (_, cIdx) => {
                    const val = r[cIdx] !== undefined ? r[cIdx] : '';
                    return `<td>${client.escapeHtml(String(val))}</td>`;
                }).join('');
                return `<tr><th style="width:42px; text-align:center; background:#f8fafc;">${rIdx + 1}</th>${cells}</tr>`;
            }).join('');

            tableWrap.innerHTML = `
                <table class="office-sheet-table">
                    <thead><tr><th style="width:42px;">#</th>${colHeaders}</tr></thead>
                    <tbody>${bodyHtml}</tbody>
                </table>
            `;
        };

        renderSheetTable(0);
    },

    // ------------------------------------------------------------------------
    // C. ZERO-IFRAME WEB BROWSER (Native about:home + Photopea + Android Host Live Stream)
    // ------------------------------------------------------------------------
    resolveBrowserInput(rawInput, engine = 'google') {
        const trimmed = String(rawInput || '').trim();
        if (!trimmed || trimmed === 'about:home' || trimmed === 'about:blank') {
            return 'about:home';
        }
        if (/^https?:\/\//i.test(trimmed)) return trimmed;
        if (/^#search\s+/i.test(trimmed)) {
            const q = trimmed.replace(/^#search\s+/i, '').trim();
            return this.buildSearchUrl(q, engine);
        }
        // Check if input looks like a domain, localhost, or IPv4 address
        if (/^(localhost|(\d{1,3}\.){3}\d{1,3})(:\d+)?(\/.*)?$/i.test(trimmed)) {
            return `http://${trimmed}`;
        }
        if (!/\s/.test(trimmed) && /^[a-z0-9-]+(\.[a-z0-9-]+)+(\/.*)?$/i.test(trimmed)) {
            return `https://${trimmed}`;
        }
        return this.buildSearchUrl(trimmed, engine);
    },

    buildSearchUrl(query, engine = 'google') {
        const enc = encodeURIComponent(query || '');
        if (engine === 'duckduckgo') return `https://duckduckgo.com/?q=${enc}`;
        if (engine === 'wikipedia') return `https://en.wikipedia.org/w/index.php?search=${enc}`;
        if (engine === 'youtube') return `https://www.youtube.com/results?search_query=${enc}`;
        return `https://www.google.com/search?q=${enc}`;
    },

    renderBrowserApp(client, winId, container, appData) {
        const rawInitial = (appData?.url || '').trim();
        const initialUrl = (!rawInitial || rawInitial.startsWith('#search')) ? 'about:home' : this.resolveBrowserInput(rawInitial, 'google');
        let selectedEngine = 'google';
        let nextTabId = 1;
        const liveSessionId = `br-${winId}`;
        let liveSessionActive = false;
        let desktopMode = true;
        let liveWs = null;
        let framePollTimer = null;
        let statusPollTimer = null;
        let isSurfacePointerDown = false;
        let resizeObserver = null;
        let lastFrameBitmap = null;
        let renderRafId = null;
        let lastCanvasRect = { x: 0, y: 0, w: 1, h: 1 };

        const createTabState = (url = 'about:home') => ({
            id: `tab-${winId}-${nextTabId++}`,
            title: url === 'about:home' ? 'Start Page' : (url.replace(/^https?:\/\//i, '').split('/')[0] || 'Web'),
            url,
            history: [url],
            historyIdx: 0,
            loading: false
        });

        const tabs = [createTabState(initialUrl)];
        let activeTabId = tabs[0].id;
        const getActiveTab = () => tabs.find(t => t.id === activeTabId) || tabs[0];

        const quickSites = [
            { title: 'Photopea', icon: '🎨', url: 'https://www.photopea.com', featured: true },
            { title: 'Google', icon: 'G', url: 'https://www.google.com', featured: false },
            { title: 'YouTube', icon: '▶', url: 'https://www.youtube.com', featured: false },
            { title: 'Wikipedia', icon: 'W', url: 'https://en.wikipedia.org', featured: false },
            { title: 'DuckDuckGo', icon: '🦆', url: 'https://duckduckgo.com', featured: false },
            { title: 'GitHub', icon: '⌘', url: 'https://github.com', featured: false }
        ];

        // Merge window header chrome seamlessly with dark browser tab strip
        const parentWinEl = container.closest?.('.os-window');
        if (parentWinEl) {
            parentWinEl.classList.add('win-unified-browser');
        }

        container.innerHTML = `
            <div class="omni-browser-root">
                <div class="omni-browser-tabs" id="br-tabs-${winId}"></div>
                <div class="omni-browser-toolbar">
                    <button class="omni-browser-nav-btn" id="br-back-${winId}" data-nav-action="back" title="Back">◀</button>
                    <button class="omni-browser-nav-btn" id="br-fwd-${winId}" title="Forward">▶</button>
                    <button class="omni-browser-nav-btn" id="br-reload-${winId}" title="Reload">↻</button>
                    <button class="omni-browser-nav-btn" id="br-home-${winId}" title="Home">⌂</button>
                    <form id="br-form-${winId}" class="omni-browser-omnibox" style="position:relative;">
                        <span class="omni-browser-sec-badge" id="br-sec-${winId}">HOME</span>
                        <input
                            type="text"
                            id="br-url-${winId}"
                            class="omni-browser-url-input"
                            value="${initialUrl === 'about:home' ? '' : client.escapeHtml(initialUrl)}"
                            placeholder="Search or enter URL..."
                            autocomplete="off"
                            spellcheck="false"
                        />
                        <button type="submit" class="os-btn primary small" style="border-radius:999px; padding:3px 10px;">Go</button>
                        <div class="br-suggest-dropdown hidden" id="br-suggest-${winId}"></div>
                    </form>
                    <button class="omni-browser-nav-btn" id="br-ua-toggle-${winId}" title="Switch Desktop / Mobile Site" style="width:auto; padding:0 9px; font-size:11.5px; font-weight:700;">
                        🖥
                    </button>
                    <button class="omni-browser-nav-btn" id="br-open-host-${winId}" title="Open in Android Default Browser" style="width:auto; padding:0 9px; font-size:11.5px; font-weight:700; background:rgba(16,185,129,0.18); border-color:rgba(16,185,129,0.45); color:#a7f3d0;">
                        ↗
                    </button>
                    <button class="omni-browser-nav-btn" id="br-host-full-${winId}" title="Full-Screen on Android Host (F11)" style="width:auto; padding:0 9px; font-size:11.5px; font-weight:700; background:rgba(56,189,248,0.2); border-color:rgba(56,189,248,0.48); color:#e0f2fe;">
                        ⛶
                    </button>
                </div>
                <div class="omni-browser-progress-track">
                    <div class="omni-browser-progress-bar" id="br-progress-${winId}"></div>
                </div>
                <div class="omni-browser-stage" id="br-stage-${winId}" style="position:relative; flex:1; min-height:0; overflow:hidden;">
                    <div class="omni-browser-home" id="br-home-view-${winId}">
                        <div class="br-home-hero">
                            <div class="br-home-brand">OmniOS Web</div>
                            <div class="br-home-engines" id="br-engines-${winId}">
                                <button type="button" class="br-engine-pill active" data-engine="google">Google</button>
                                <button type="button" class="br-engine-pill" data-engine="duckduckgo">DuckDuckGo</button>
                                <button type="button" class="br-engine-pill" data-engine="wikipedia">Wikipedia</button>
                                <button type="button" class="br-engine-pill" data-engine="youtube">YouTube</button>
                            </div>
                        </div>
                        <form class="br-home-search-form" id="br-home-search-form-${winId}" style="position:relative;">
                            <input
                                type="text"
                                id="br-home-search-input-${winId}"
                                class="br-home-search-input"
                                placeholder="Search or paste a website address..."
                                autocomplete="off"
                                spellcheck="false"
                            />
                            <button type="submit" class="os-btn primary small" style="border-radius:999px; padding:7px 16px;">Search</button>
                            <div class="br-suggest-dropdown hidden" id="br-home-suggest-${winId}"></div>
                        </form>
                        <div class="br-home-grid">
                            ${quickSites.map(s => `
                                <button type="button" class="br-home-card ${s.featured ? 'featured' : ''}" data-launch-url="${client.escapeHtml(s.url)}">
                                    <span class="br-home-card-icon">${s.icon}</span>
                                    <span class="br-home-card-title">${client.escapeHtml(s.title)}</span>
                                </button>
                            `).join('')}
                        </div>
                    </div>
                    <div class="omni-browser-live-surface hidden" id="br-live-surface-${winId}">
                        <canvas class="omni-browser-live-canvas" id="br-live-canvas-${winId}"></canvas>
                        <img class="omni-browser-live-img hidden" id="br-live-img-${winId}" alt="Live Web Stream" draggable="false" />
                    </div>
                </div>
                <div class="omni-browser-statusbar">
                    <span id="br-status-${winId}" style="overflow:hidden; text-overflow:ellipsis; white-space:nowrap;">Start Page</span>
                    <span id="br-meta-${winId}" style="flex-shrink:0;">GPU Desktop Engine</span>
                </div>
            </div>
        `;

        const tabsBar = container.querySelector(`#br-tabs-${winId}`);
        const urlInput = container.querySelector(`#br-url-${winId}`);
        const homeView = container.querySelector(`#br-home-view-${winId}`);
        const liveSurface = container.querySelector(`#br-live-surface-${winId}`);
        const liveCanvas = container.querySelector(`#br-live-canvas-${winId}`);
        const liveImg = container.querySelector(`#br-live-img-${winId}`);
        const statusEl = container.querySelector(`#br-status-${winId}`);
        const metaEl = container.querySelector(`#br-meta-${winId}`);
        const secBadge = container.querySelector(`#br-sec-${winId}`);
        const progressBar = container.querySelector(`#br-progress-${winId}`);
        const backBtn = container.querySelector(`#br-back-${winId}`);
        const fwdBtn = container.querySelector(`#br-fwd-${winId}`);
        const uaToggleBtn = container.querySelector(`#br-ua-toggle-${winId}`);
        const homeSearchInput = container.querySelector(`#br-home-search-input-${winId}`);

        // Compute exact 1:1 proportional dimensions matching stage aspect ratio (zero stretch)
        const computeProportionalViewport = (rect) => {
            const rawW = Math.max(360, Math.round(rect?.width || 1024));
            const rawH = Math.max(260, Math.round(rect?.height || 640));
            const maxW = 1600;
            const maxH = 960;
            const scale = Math.min(1, maxW / rawW, maxH / rawH);
            const w = Math.max(360, Math.round(rawW * scale) & ~1);
            const h = Math.max(260, Math.round(rawH * scale) & ~1);
            return { width: w, height: h };
        };

        const drawFrameToCanvas = (bitmap) => {
            if (!liveCanvas || !bitmap) return;
            const rect = liveCanvas.getBoundingClientRect();
            const dpr = Math.min(window.devicePixelRatio || 1, 2);
            const cw = Math.max(1, Math.round(rect.width * dpr));
            const ch = Math.max(1, Math.round(rect.height * dpr));
            if (liveCanvas.width !== cw || liveCanvas.height !== ch) {
                liveCanvas.width = cw;
                liveCanvas.height = ch;
            }
            const ctx = liveCanvas.getContext('2d', { alpha: false });
            if (!ctx) return;
            ctx.fillStyle = '#0b1120';
            ctx.fillRect(0, 0, cw, ch);

            // Preserve exact frame aspect ratio (object-fit: contain) so text/UI never squashes
            const scale = Math.min(cw / bitmap.width, ch / bitmap.height);
            const dw = Math.round(bitmap.width * scale);
            const dh = Math.round(bitmap.height * scale);
            const dx = Math.round((cw - dw) / 2);
            const dy = Math.round((ch - dh) / 2);
            ctx.imageSmoothingEnabled = true;
            ctx.imageSmoothingQuality = 'high';
            ctx.drawImage(bitmap, dx, dy, dw, dh);

            lastCanvasRect = {
                x: dx / dpr,
                y: dy / dpr,
                w: Math.max(1, dw / dpr),
                h: Math.max(1, dh / dpr)
            };
        };

        const syncParentDataset = (tab) => {
            const winEl = container.closest?.('.os-window');
            if (winEl && tab) {
                winEl.dataset.activeBrowserUrl = tab.url;
                winEl.dataset.activeBrowserTitle = tab.title;
            }
        };

        let h264Player = null;

        const sendLiveInput = (payload) => {
            if (!liveSessionActive) return;
            if (h264Player && h264Player.sendInput(payload)) {
                return;
            }
            if (liveWs && liveWs.readyState === WebSocket.OPEN) {
                try {
                    liveWs.send(JSON.stringify({ kind: 'input', ...payload }));
                    return;
                } catch (_) {}
            }
            fetch(client.withAuth('/api/omnios/live/input'), {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ sessionId: liveSessionId, ...payload })
            }).catch(() => {});
        };

        const sendLiveAction = (action, extra = {}) => {
            if (!liveSessionActive) return;
            if (h264Player && h264Player.sendAction(action, extra)) {
                return;
            }
            if (liveWs && liveWs.readyState === WebSocket.OPEN) {
                try {
                    liveWs.send(JSON.stringify({ kind: 'action', action, ...extra }));
                    return;
                } catch (_) {}
            }
            fetch(client.withAuth('/api/omnios/live/action'), {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ sessionId: liveSessionId, action, ...extra })
            }).catch(() => {});
        };

        if (liveSurface) {
            liveSurface.__omniLiveSendInput = sendLiveInput;
            liveSurface.__omniBrowserApi = {
                back: () => backBtn?.click(),
                forward: () => fwdBtn?.click(),
                reload: () => container.querySelector(`#br-reload-${winId}`)?.click(),
                home: () => navigateTo('about:home', true),
                toggleUa: () => uaToggleBtn?.click(),
                openFullScreen: () => container.querySelector(`#br-host-full-${winId}`)?.click(),
                getUrl: () => getActiveTab()?.url || 'about:home'
            };
        }

        const applyLiveStatusUpdate = (st) => {
            if (!st || !liveSessionActive) return;
            const tab = getActiveTab();
            if (!tab || tab.url === 'about:home') return;
            if (st.url) {
                tab.url = st.url;
                if (tab.history[tab.historyIdx] !== st.url) tab.history[tab.historyIdx] = st.url;
            }
            if (st.title) tab.title = String(st.title).slice(0, 42);
            tab.loading = Boolean(st.isLoading);
            desktopMode = st.desktopMode !== false;
            if (uaToggleBtn) uaToggleBtn.textContent = desktopMode ? '🖥' : '📱';
            if (progressBar) {
                const pct = st.isLoading ? Math.max(18, Number(st.progress || 35)) : 0;
                progressBar.classList.toggle('loading', Boolean(st.isLoading));
                progressBar.style.width = `${pct}%`;
            }
            if (statusEl) {
                const codecTag = st.codec ? ` [${String(st.codec).toUpperCase()}]` : '';
                statusEl.textContent = st.isLoading ? `Loading ${st.url || tab.url}...` : `${st.url || tab.url}${codecTag}`;
            }
            syncParentDataset(tab);
            updateChromeState(st.hardwareAccelerated);
        };

        const stopLiveConnections = () => {
            clearInterval(framePollTimer);
            clearInterval(statusPollTimer);
            framePollTimer = null;
            statusPollTimer = null;
            if (h264Player) {
                h264Player.stop();
                h264Player = null;
            }
            if (renderRafId) {
                cancelAnimationFrame(renderRafId);
                renderRafId = null;
            }
            if (liveWs) {
                try { liveWs.close(); } catch (_) {}
                liveWs = null;
            }
            if (lastFrameBitmap) {
                try { lastFrameBitmap.close(); } catch (_) {}
                lastFrameBitmap = null;
            }
        };

        let resizeCommitHandler = null;
        const closeLiveSession = () => {
            stopLiveConnections();
            if (resizeCommitHandler) {
                window.removeEventListener('omnios:window-resize-commit', resizeCommitHandler);
                resizeCommitHandler = null;
            }
            if (resizeObserver) {
                try { resizeObserver.disconnect(); } catch (_) {}
                resizeObserver = null;
            }
            if (!liveSessionActive) return;
            liveSessionActive = false;
            if (liveImg) liveImg.removeAttribute('src');
            fetch(client.withAuth('/api/omnios/live/close'), {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ sessionId: liveSessionId })
            }).catch(() => {});
        };

        if (parentWinEl) {
            parentWinEl.__omniCleanup = closeLiveSession;
            parentWinEl.__omniOnVisibilityChange = (visible) => {
                if (h264Player) h264Player.setVisible(visible);
            };
        }

        const startLiveStream = () => {
            if (!liveSessionActive) return;
            stopLiveConnections();

            if (OmniOS.H264StreamPlayer && liveCanvas) {
                liveCanvas.classList.remove('hidden');
                liveImg?.classList.add('hidden');
                h264Player = new OmniOS.H264StreamPlayer({
                    client,
                    sessionId: liveSessionId,
                    canvas: liveCanvas,
                    fallbackImg: liveImg,
                    bgColor: '#0b1120',
                    onCanvasRectChange: (r) => { lastCanvasRect = r; },
                    onStatus: (st) => applyLiveStatusUpdate(st)
                });
                h264Player.start();
                return;
            }

            if (liveImg) {
                liveCanvas?.classList.add('hidden');
                liveImg.classList.remove('hidden');
                liveImg.src = client.withAuth(`/api/omnios/live/stream?sessionId=${encodeURIComponent(liveSessionId)}&t=${Date.now()}`);
            }
        };

        const updateChromeState = (hwAccel = true) => {
            const tab = getActiveTab();
            if (!tab) return;
            const isHome = tab.url === 'about:home';
            if (urlInput && document.activeElement !== urlInput) {
                urlInput.value = isHome ? '' : tab.url;
            }
            if (backBtn) backBtn.disabled = tab.historyIdx <= 0 && !liveSessionActive;
            if (fwdBtn) fwdBtn.disabled = tab.historyIdx >= tab.history.length - 1;
            if (secBadge) {
                secBadge.textContent = isHome ? 'HOME' : (hwAccel ? 'GPU LIVE' : 'LIVE');
            }
            if (metaEl) {
                const idx = tabs.findIndex(t => t.id === tab.id) + 1;
                metaEl.textContent = `Tab ${idx}/${tabs.length} · ${isHome ? 'Ready' : (desktopMode ? 'Desktop 1:1' : 'Mobile')}`;
            }
            syncParentDataset(tab);
            renderTabsBar();
        };

        const renderTabsBar = () => {
            if (!tabsBar) return;
            tabsBar.innerHTML = tabs.map(t => `
                <div class="omni-browser-tab ${t.id === activeTabId ? 'active' : ''}" data-tab-id="${t.id}" title="${client.escapeHtml(t.title)}">
                    <span class="omni-browser-tab-title">${client.escapeHtml(t.title || 'Start Page')}</span>
                    ${tabs.length > 1 ? `<button class="omni-browser-tab-close" data-close-tab="${t.id}" title="Close Tab">×</button>` : ''}
                </div>
            `).join('') + `<button class="omni-browser-newtab" id="br-newtab-${winId}" title="New Tab (Ctrl+T)">+</button>`;

            tabsBar.querySelectorAll('.omni-browser-tab').forEach(el => {
                el.addEventListener('click', (e) => {
                    if (e.target?.closest?.('.omni-browser-tab-close')) return;
                    const tid = el.getAttribute('data-tab-id');
                    if (tid && tid !== activeTabId) {
                        activeTabId = tid;
                        const t = getActiveTab();
                        navigateTo(t.url, false);
                    }
                });
            });

            tabsBar.querySelectorAll('.omni-browser-tab-close').forEach(btn => {
                btn.addEventListener('click', (e) => {
                    e.stopPropagation();
                    const tid = btn.getAttribute('data-close-tab');
                    const idx = tabs.findIndex(t => t.id === tid);
                    if (idx >= 0 && tabs.length > 1) {
                        tabs.splice(idx, 1);
                        if (activeTabId === tid) {
                            activeTabId = tabs[Math.max(0, idx - 1)].id;
                            const nextTab = getActiveTab();
                            navigateTo(nextTab.url, false);
                        } else {
                            updateChromeState();
                        }
                    }
                });
            });

            tabsBar.querySelector(`#br-newtab-${winId}`)?.addEventListener('click', () => {
                const nt = createTabState('about:home');
                tabs.push(nt);
                activeTabId = nt.id;
                navigateTo('about:home', false);
            });
        };

        const navigateTo = async (rawInput, pushHistory = true) => {
            const tab = getActiveTab();
            if (!tab) return;
            const resolved = this.resolveBrowserInput(rawInput, selectedEngine);
            tab.url = resolved;
            if (pushHistory && tab.history[tab.historyIdx] !== resolved) {
                tab.history.splice(tab.historyIdx + 1);
                tab.history.push(resolved);
                tab.historyIdx = tab.history.length - 1;
            }

            if (resolved === 'about:home') {
                tab.title = 'Start Page';
                tab.loading = false;
                homeView?.classList.remove('hidden');
                liveSurface?.classList.add('hidden');
                if (statusEl) statusEl.textContent = 'Start Page';
                if (progressBar) { progressBar.classList.remove('loading'); progressBar.style.width = '0%'; }
                updateChromeState();
                return;
            }

            tab.title = resolved.replace(/^https?:\/\//i, '').split('/')[0] || 'Web';
            tab.loading = true;
            homeView?.classList.add('hidden');
            liveSurface?.classList.remove('hidden');
            if (statusEl) statusEl.textContent = `Loading ${resolved}...`;
            if (progressBar) { progressBar.classList.add('loading'); progressBar.style.width = '30%'; }
            updateChromeState();

            const stageRect = liveSurface?.getBoundingClientRect();
            const { width, height } = computeProportionalViewport(stageRect);

            try {
                if (!liveSessionActive) {
                    const res = await fetch(client.withAuth('/api/omnios/live/open'), {
                        method: 'POST',
                        headers: { 'Content-Type': 'application/json' },
                        body: JSON.stringify({
                            sessionId: liveSessionId,
                            mode: 'web',
                            url: resolved,
                            width,
                            height,
                            preferCodec: (typeof window.VideoDecoder === 'function') ? 'h264' : 'jpeg'
                        })
                    });
                    if (res.ok) {
                        liveSessionActive = true;
                        startLiveStream();
                    }
                } else {
                    await fetch(client.withAuth('/api/omnios/live/navigate'), {
                        method: 'POST',
                        headers: { 'Content-Type': 'application/json' },
                        body: JSON.stringify({ sessionId: liveSessionId, url: resolved })
                    });
                }
            } catch (_) {
                if (statusEl) statusEl.textContent = 'Host WebView connection error';
            }
        };

        // Exact coordinate mapping accounting for object-fit: contain letterbox rect (shared by physical pointer & Host Touchpad)
        if (liveSurface) {
            const normCoordsFromClient = (clientX, clientY) => {
                const rect = liveSurface.getBoundingClientRect();
                if (rect.width <= 0 || rect.height <= 0) return { nx: 0.5, ny: 0.5 };
                const lx = clientX - rect.left;
                const ly = clientY - rect.top;
                const usingCanvas = liveCanvas && !liveCanvas.classList.contains('hidden') && lastCanvasRect.w > 10;
                if (usingCanvas) {
                    return {
                        nx: Math.max(0, Math.min(1, (lx - lastCanvasRect.x) / Math.max(1, lastCanvasRect.w))),
                        ny: Math.max(0, Math.min(1, (ly - lastCanvasRect.y) / Math.max(1, lastCanvasRect.h)))
                    };
                }
                return {
                    nx: Math.max(0, Math.min(1, lx / Math.max(1, rect.width))),
                    ny: Math.max(0, Math.min(1, ly / Math.max(1, rect.height)))
                };
            };
            liveSurface.__omniNormCoords = normCoordsFromClient;
            const normCoords = (e) => normCoordsFromClient(e.clientX, e.clientY);
            liveSurface.addEventListener('pointerdown', (e) => {
                if (e.button !== 0) return;
                if (document.activeElement && document.activeElement !== document.body) document.activeElement.blur();
                isSurfacePointerDown = true;
                const { nx, ny } = normCoords(e);
                sendLiveInput({ type: 'mousedown', nx, ny });
            });
            liveSurface.addEventListener('pointermove', (e) => {
                if (!isSurfacePointerDown) return;
                const { nx, ny } = normCoords(e);
                sendLiveInput({ type: 'mousemove', nx, ny });
            });
            liveSurface.addEventListener('pointerup', (e) => {
                if (!isSurfacePointerDown) return;
                isSurfacePointerDown = false;
                const { nx, ny } = normCoords(e);
                sendLiveInput({ type: 'mouseup', nx, ny });
            });
            liveSurface.addEventListener('click', (e) => {
                const { nx, ny } = normCoords(e);
                sendLiveInput({ type: 'click', nx, ny });
            });
            liveSurface.addEventListener('dblclick', (e) => {
                const { nx, ny } = normCoords(e);
                sendLiveInput({ type: 'dblclick', nx, ny });
            });
            liveSurface.addEventListener('wheel', (e) => {
                e.preventDefault();
                const { nx, ny } = normCoords(e);
                sendLiveInput({ type: 'wheel', nx, ny, dx: e.deltaX, dy: e.deltaY });
            }, { passive: false });
        }

        // Live Search Autocomplete Suggestions & Debounced Host VirtualDisplay Resizing
        const topSuggestBox = container.querySelector(`#br-suggest-${winId}`);
        const homeSuggestBox = container.querySelector(`#br-home-suggest-${winId}`);
        let suggestTimer = null;

        const hideSuggestions = () => {
            topSuggestBox?.classList.add('hidden');
            homeSuggestBox?.classList.add('hidden');
        };

        const bindAutocomplete = (inputEl, dropdownEl) => {
            if (!inputEl || !dropdownEl) return;
            inputEl.addEventListener('input', () => {
                clearTimeout(suggestTimer);
                const q = (inputEl.value || '').trim();
                if (q.length < 2 || /^https?:\/\//i.test(q)) {
                    dropdownEl.classList.add('hidden');
                    return;
                }
                suggestTimer = setTimeout(async () => {
                    try {
                        const eng = selectedEngine === 'wikipedia' ? 'wiki' : selectedEngine;
                        const res = await fetch(client.withAuth(`/api/browser/suggest?q=${encodeURIComponent(q)}&engine=${encodeURIComponent(eng)}`));
                        if (!res.ok) return;
                        const data = await res.json();
                        const list = Array.isArray(data.suggestions) ? data.suggestions : [];
                        if (list.length === 0) {
                            dropdownEl.classList.add('hidden');
                            return;
                        }
                        dropdownEl.innerHTML = list.map(item => `
                            <button type="button" class="br-suggest-item" data-suggest="${client.escapeAttr(item)}">
                                <span style="opacity:0.65;">🔍</span>
                                <span style="flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${client.escapeHtml(item)}</span>
                                <span style="font-size:10px;opacity:0.55;text-transform:uppercase;">${client.escapeHtml(selectedEngine)}</span>
                            </button>
                        `).join('');
                        dropdownEl.classList.remove('hidden');
                        dropdownEl.querySelectorAll('.br-suggest-item').forEach(btn => {
                            btn.addEventListener('click', (ev) => {
                                ev.preventDefault();
                                ev.stopPropagation();
                                const picked = btn.getAttribute('data-suggest') || '';
                                if (picked) {
                                    inputEl.value = picked;
                                    hideSuggestions();
                                    navigateTo(picked, true);
                                }
                            });
                        });
                    } catch (_) {}
                }, 170);
            });
            inputEl.addEventListener('keydown', (ev) => {
                if (ev.key === 'Escape') dropdownEl.classList.add('hidden');
            });
        };

        bindAutocomplete(urlInput, topSuggestBox);
        bindAutocomplete(homeSearchInput, homeSuggestBox);

        // Smooth scale locally while dragging; send ONE crisp proportional resize to Host VirtualDisplay on settle
        const stageEl = container.querySelector(`#br-stage-${winId}`);
        if (stageEl && typeof ResizeObserver === 'function') {
            let resizeTimer = null;
            let lastSentW = 0;
            let lastSentH = 0;

            const commitHostResize = () => {
                if (!liveSessionActive) return;
                const rect = stageEl.getBoundingClientRect();
                const { width, height } = computeProportionalViewport(rect);
                if (Math.abs(width - lastSentW) < 8 && Math.abs(height - lastSentH) < 8) return;
                lastSentW = width;
                lastSentH = height;
                sendLiveAction('resize', { width, height });
            };

            resizeObserver = new ResizeObserver(() => {
                if (h264Player) {
                    h264Player.drawCurrentFrame();
                } else if (lastFrameBitmap) {
                    drawFrameToCanvas(lastFrameBitmap);
                }
                if (!liveSessionActive) return;
                clearTimeout(resizeTimer);
                // Defer VirtualDisplay reallocation while actively dragging window border
                const delay = document.body.classList.contains('omnios-window-dragging') ? 260 : 140;
                resizeTimer = setTimeout(() => {
                    if (document.body.classList.contains('omnios-window-dragging')) {
                        resizeTimer = setTimeout(commitHostResize, 180);
                    } else {
                        commitHostResize();
                    }
                }, delay);
            });
            resizeObserver.observe(stageEl);

            resizeCommitHandler = (ev) => {
                if (ev?.detail?.winId && ev.detail.winId !== winId) return;
                clearTimeout(resizeTimer);
                resizeTimer = setTimeout(() => {
                    if (h264Player) h264Player.drawCurrentFrame();
                    else if (lastFrameBitmap) drawFrameToCanvas(lastFrameBitmap);
                    commitHostResize();
                }, 40);
            };
            window.addEventListener('omnios:window-resize-commit', resizeCommitHandler);
        }

        // Toolbar & Homepage Event Bindings
        urlInput?.addEventListener('focus', () => {
            setTimeout(() => urlInput.select(), 0);
        });
        container.querySelector(`#br-form-${winId}`)?.addEventListener('submit', (e) => {
            e.preventDefault();
            hideSuggestions();
            navigateTo(urlInput.value, true);
            urlInput?.blur();
        });
        container.querySelector(`#br-home-search-form-${winId}`)?.addEventListener('submit', (e) => {
            e.preventDefault();
            hideSuggestions();
            if (homeSearchInput?.value?.trim()) {
                navigateTo(homeSearchInput.value, true);
                homeSearchInput.value = '';
            }
        });
        uaToggleBtn?.addEventListener('click', () => {
            desktopMode = !desktopMode;
            uaToggleBtn.textContent = desktopMode ? '🖥' : '📱';
            sendLiveAction('toggle_ua');
            updateChromeState();
        });
        container.querySelector(`#br-open-host-${winId}`)?.addEventListener('click', async () => {
            const tab = getActiveTab();
            const rawTarget = (urlInput?.value?.trim()) || (tab && tab.url !== 'about:home' ? tab.url : 'https://www.google.com');
            const targetUrl = this.resolveBrowserInput(rawTarget, selectedEngine);
            try {
                const res = await fetch(client.withAuth('/api/browser/open-on-host'), {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ url: targetUrl === 'about:home' ? 'https://www.google.com' : targetUrl })
                });
                const data = await res.json();
                if (data.success) {
                    client.showNotificationToast?.({ title: 'Host Browser', body: `Opened ${targetUrl}` });
                }
            } catch (_) {}
        });
        container.querySelectorAll(`#br-engines-${winId} .br-engine-pill`).forEach(pill => {
            pill.addEventListener('click', () => {
                selectedEngine = pill.dataset.engine || 'google';
                container.querySelectorAll(`#br-engines-${winId} .br-engine-pill`).forEach(p => {
                    p.classList.toggle('active', p === pill);
                });
            });
        });
        container.querySelectorAll('.br-home-card').forEach(card => {
            card.addEventListener('click', () => {
                const u = card.getAttribute('data-launch-url');
                if (u) navigateTo(u, true);
            });
        });

        backBtn?.addEventListener('click', () => {
            const tab = getActiveTab();
            if (tab && tab.historyIdx > 0) {
                tab.historyIdx--;
                navigateTo(tab.history[tab.historyIdx], false);
            } else if (liveSessionActive) {
                sendLiveAction('back');
            }
        });
        fwdBtn?.addEventListener('click', () => {
            const tab = getActiveTab();
            if (tab && tab.historyIdx < tab.history.length - 1) {
                tab.historyIdx++;
                navigateTo(tab.history[tab.historyIdx], false);
            } else if (liveSessionActive) {
                sendLiveAction('forward');
            }
        });
        container.querySelector(`#br-reload-${winId}`)?.addEventListener('click', () => {
            const tab = getActiveTab();
            if (!tab || tab.url === 'about:home') return;
            if (liveSessionActive) {
                sendLiveAction('reload');
            } else {
                navigateTo(tab.url, false);
            }
        });
        container.querySelector(`#br-home-${winId}`)?.addEventListener('click', () => {
            navigateTo('about:home', true);
        });
        container.querySelector(`#br-host-full-${winId}`)?.addEventListener('click', () => {
            const tab = getActiveTab();
            const targetUrl = (!tab || tab.url === 'about:home') ? 'https://www.google.com' : tab.url;
            OmniOS.HostFullScreenStage?.open(client, {
                mode: 'web',
                url: targetUrl,
                title: tab?.title || 'Web Browser',
                winId
            });
        });

        navigateTo(initialUrl, false);
    },

    // ------------------------------------------------------------------------
    // D. SHARED FILE SELECTOR FOR PRESENTATIONS (Browses /api/files/list)
    // ------------------------------------------------------------------------
    async renderSharedFileSelector(client, winId, container, opts) {
        const loadDirectory = async (dirPath = '') => {
            container.innerHTML = `
                <div style="padding:20px 24px; display:flex; flex-direction:column; gap:14px; height:100%; overflow:auto;">
                    <div style="display:flex; align-items:center; justify-content:space-between; gap:12px; flex-wrap:wrap;">
                        <div>
                            <h3 style="margin:0 0 3px 0; font-size:16px;">${client.escapeHtml(opts.title)}</h3>
                            <div style="color:var(--text-secondary); font-size:12px;">${client.escapeHtml(opts.subtitle)}</div>
                        </div>
                        <div style="display:flex; gap:8px;">
                            ${dirPath ? `<button class="btn-secondary" id="picker-root-${winId}" style="padding:6px 12px; font-size:12px;">⬅ Top Folders</button>` : ''}
                            <button class="btn-primary" id="picker-open-files-${winId}" style="padding:6px 12px; font-size:12px;">Open File Manager</button>
                        </div>
                    </div>
                    <div id="shared-picker-list-${winId}" style="display:grid; grid-template-columns:repeat(auto-fill, minmax(210px, 1fr)); gap:10px;">
                        <div style="color:var(--text-secondary); font-size:13px;">Loading host files...</div>
                    </div>
                </div>
            `;

            container.querySelector(`#picker-root-${winId}`)?.addEventListener('click', () => loadDirectory(''));
            container.querySelector(`#picker-open-files-${winId}`)?.addEventListener('click', () => client.openApp('files'));

            const listEl = container.querySelector(`#shared-picker-list-${winId}`);
            try {
                const res = await fetch(client.withAuth(`/api/files/list?path=${encodeURIComponent(dirPath)}`));
                const data = await res.json();
                const allFiles = data.files || [];
                const items = allFiles.filter(item => {
                    if (item.type === 'folder') return true;
                    const ext = (item.ext || '').toLowerCase();
                    return opts.extensions.includes(ext);
                });

                if (data.parentPath !== undefined && dirPath) {
                    const upBtn = document.createElement('div');
                    upBtn.className = 'shared-pick-card';
                    upBtn.style.cssText = 'padding:13px; border-radius:12px; background:rgba(56,189,248,0.08); border:1px solid rgba(56,189,248,0.25); cursor:pointer; display:flex; flex-direction:column; gap:4px;';
                    upBtn.innerHTML = `<div style="font-weight:700; font-size:13px; color:#38bdf8;">⬅ .. (Parent Folder)</div><div style="font-size:11px; color:var(--text-secondary);">Go back up</div>`;
                    upBtn.addEventListener('click', () => loadDirectory(data.parentPath || ''));
                    listEl.innerHTML = '';
                    listEl.appendChild(upBtn);
                } else {
                    listEl.innerHTML = '';
                }

                if (items.length === 0) {
                    const emptyCard = document.createElement('div');
                    emptyCard.style.cssText = 'grid-column: 1 / -1; padding:22px; border-radius:12px; background:rgba(255,255,255,0.04); border:1px dashed rgba(255,255,255,0.14);';
                    emptyCard.innerHTML = `
                        <div style="font-weight:600; margin-bottom:6px;">No matching (${opts.extensions.map(e => '.' + e).join(', ')}) files in this folder</div>
                        <div style="font-size:12px; color:var(--text-secondary);">Navigate to another folder or upload a file directly to the Host device.</div>
                    `;
                    listEl.appendChild(emptyCard);
                    return;
                }

                items.forEach(item => {
                    const isDir = item.type === 'folder';
                    const card = document.createElement('div');
                    card.className = 'shared-pick-card';
                    card.style.cssText = 'padding:13px; border-radius:12px; background:rgba(255,255,255,0.05); border:1px solid rgba(255,255,255,0.09); cursor:pointer; display:flex; flex-direction:column; gap:5px;';
                    card.innerHTML = `
                        <div style="font-weight:600; font-size:13px; overflow:hidden; text-overflow:ellipsis; white-space:nowrap;">
                            ${isDir ? '📁 ' : '📄 '}${client.escapeHtml(item.name)}
                        </div>
                        <div style="font-size:11px; color:var(--text-secondary);">
                            ${isDir ? client.escapeHtml(item.size || 'Folder') : ((item.ext || '').toUpperCase() + ' • ' + client.escapeHtml(item.size || ''))}
                        </div>
                    `;
                    card.addEventListener('click', () => {
                        if (isDir) {
                            loadDirectory(item.path);
                        } else {
                            client.openApp(opts.appId, { filePath: item.path, fileName: item.name });
                        }
                    });
                    listEl.appendChild(card);
                });
            } catch (err) {
                listEl.innerHTML = `<div style="color:#f87171;">Could not load files: ${client.escapeHtml(err.message)}</div>`;
            }
        };

        await loadDirectory('');
    }
};

// ============================================================================
// 5. DEX MODE DESKTOP EXTRAS: RIGHT-CLICK CONTEXT MENU, NIGHT LIGHT & FILE UPLOAD
// ============================================================================
OmniOS.DesktopExtras = {
    uploadInputEl: null,
    currentUploadDir: '',

    init() {
        // Hidden global file input for uploading any file to the Android Host from anywhere in OmniOS
        const fileInput = document.createElement('input');
        fileInput.type = 'file';
        fileInput.multiple = true;
        fileInput.style.display = 'none';
        document.body.appendChild(fileInput);
        this.uploadInputEl = fileInput;

        fileInput.addEventListener('change', async () => {
            if (fileInput.files && fileInput.files.length > 0) {
                await this.uploadFilesToHost(fileInput.files, this.currentUploadDir);
                fileInput.value = '';
            }
        });

        // Reuse existing desktop right-click context menu container (avoid duplicate IDs)
        let menu = document.getElementById('omnios-context-menu');
        if (!menu) {
            menu = document.createElement('div');
            menu.id = 'omnios-context-menu';
            menu.className = 'omnios-context-menu hidden';
            document.body.appendChild(menu);
        }

        // Night Light / Eye Comfort Shield overlay
        if (!document.getElementById('omnios-night-light-overlay')) {
            const nightOverlay = document.createElement('div');
            nightOverlay.id = 'omnios-night-light-overlay';
            nightOverlay.style.cssText = 'position:fixed; inset:0; pointer-events:none; z-index:99990; background:rgba(255,145,40,0.16); mix-blend-mode:multiply; display:none; transition:opacity 0.3s;';
            document.body.appendChild(nightOverlay);
        }

        // Unified Right-click routing: Dock -> Browser -> Window Titlebar -> File Item -> Empty Desktop
        document.addEventListener('contextmenu', (e) => {
            const dockItem = e.target.closest?.('.dock-item');
            if (dockItem) {
                e.preventDefault();
                if (OmniOS.OSMultitasking?.showDockContextMenu) {
                    OmniOS.OSMultitasking.showDockContextMenu(dockItem, e.clientX, e.clientY);
                } else {
                    this.showDockJumpList(dockItem.getAttribute('data-app-id'), e.clientX, e.clientY);
                }
                return;
            }
            const browserSurface = e.target.closest?.('.omni-browser-live-surface');
            if (browserSurface) {
                if (e.defaultPrevented) return;
                e.preventDefault();
                this.showBrowserContextMenu(browserSurface, e.clientX, e.clientY);
                return;
            }
            const winHeader = e.target.closest?.('.win-header');
            if (winHeader) {
                const winId = winHeader.closest('.os-window')?.getAttribute('data-win-id');
                if (winId) {
                    e.preventDefault();
                    this.showWindowHeaderContextMenu(winId, e.clientX, e.clientY);
                    return;
                }
            }
            const fileItem = e.target.closest?.('.file-item, .fm-item, .hp-item, .desktop-icon');
            if (fileItem) {
                e.preventDefault();
                this.showFileActionMenu(fileItem, e.clientX, e.clientY);
                return;
            }
            if (!e.target.closest?.('.os-window, #topbar, #dock, #quick-panel, #notification-center, #launcher-overlay')) {
                e.preventDefault();
                if (OmniOS.OSMultitasking?.showDesktopContextMenu) {
                    OmniOS.OSMultitasking.showDesktopContextMenu(e.clientX, e.clientY);
                } else {
                    this.showContextMenu(e.clientX, e.clientY);
                }
            }
        });

        document.addEventListener('pointerdown', (e) => {
            if (!e.target.closest('#omnios-context-menu')) {
                this.hideContextMenu();
            }
        });

        // Global Drag-and-Drop File Upload onto OmniOS Desktop
        window.addEventListener('dragover', (e) => {
            e.preventDefault();
        });
        window.addEventListener('drop', async (e) => {
            e.preventDefault();
            if (e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files.length > 0) {
                await this.uploadFilesToHost(e.dataTransfer.files, this.currentUploadDir);
            }
        });
    },

    triggerFileUploadDialog(targetDir = '', onComplete = null) {
        this.currentUploadDir = targetDir || '';
        this.onUploadCompleteCallback = onComplete;
        this.uploadInputEl?.click();
    },

    async uploadFilesToHost(fileList, targetDir = '') {
        const client = window.omniClient;
        if (!client || !fileList || fileList.length === 0) return;

        let toast = document.getElementById('omnios-upload-toast');
        if (!toast) {
            toast = document.createElement('div');
            toast.id = 'omnios-upload-toast';
            toast.style.cssText = 'position:fixed; bottom:68px; right:20px; z-index:99995; background:rgba(15,23,42,0.95); border:1px solid rgba(56,189,248,0.45); color:#f8fafc; padding:12px 16px; border-radius:12px; font-size:12px; box-shadow:0 12px 32px rgba(0,0,0,0.5);';
            document.body.appendChild(toast);
        }

        let uploadedCount = 0;
        for (let i = 0; i < fileList.length; i++) {
            const file = fileList[i];
            toast.style.display = 'block';
            toast.textContent = `⬆️ Uploading ${file.name} (${i + 1}/${fileList.length}) to Host...`;
            try {
                const url = client.withAuth(`/api/files/upload?name=${encodeURIComponent(file.name)}&dir=${encodeURIComponent(targetDir || '')}`);
                const res = await fetch(url, {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/octet-stream' },
                    body: file
                });
                const json = await res.json();
                if (json.success) {
                    uploadedCount++;
                }
            } catch (err) {
                console.warn('Upload error:', err);
            }
        }

        toast.textContent = `✓ Uploaded ${uploadedCount} file(s) to Host storage!`;
        setTimeout(() => {
            if (toast) toast.style.display = 'none';
        }, 3200);

        if (typeof this.onUploadCompleteCallback === 'function') {
            this.onUploadCompleteCallback();
        }
    },

    tileOpenWindowsSideBySide() {
        window.omniClient?.applyAutoTileLayout?.();
    },

    showBrowserContextMenu(surfaceEl, x, y) {
        const menu = document.getElementById('omnios-context-menu');
        const client = window.omniClient;
        const api = surfaceEl?.__omniBrowserApi;
        if (!menu || !client || !api) return;

        const isDesktopUa = api.isDesktopMode ? api.isDesktopMode() : true;
        menu.innerHTML = `
            <div style="padding:6px 11px 4px;font-size:11px;font-weight:700;opacity:0.6;text-transform:uppercase;">Browser</div>
            <div class="ctx-item" data-br-act="back">← Back</div>
            <div class="ctx-item" data-br-act="forward">→ Forward</div>
            <div class="ctx-item" data-br-act="reload">↻ Reload Page</div>
            <div class="ctx-divider"></div>
            <div class="ctx-item" data-br-act="copy-url">📋 Copy Page URL</div>
            <div class="ctx-item" data-br-act="toggle-ua">${isDesktopUa ? '📱 Switch to Mobile Site' : '🖥️ Switch to Desktop Site'}</div>
            <div class="ctx-item" data-br-act="fullscreen">⛶ Host Full-Screen</div>
            <div class="ctx-item" data-br-act="home">🏠 Home</div>
        `;

        menu.classList.remove('hidden');
        const pt = OmniOS.ResolutionStage?.clientToStage ? OmniOS.ResolutionStage.clientToStage(x, y) : { x, y };
        const bounds = OmniOS.ResolutionStage?.getLogicalSize?.() || { width: window.innerWidth, height: window.innerHeight };
        const menuW = 224;
        const menuH = 268;
        menu.style.left = `${Math.max(8, Math.min(pt.x, bounds.width - menuW - 12))}px`;
        menu.style.top = `${Math.max(8, Math.min(pt.y, bounds.height - menuH - 12))}px`;

        menu.querySelectorAll('.ctx-item').forEach(item => {
            item.addEventListener('click', () => {
                const act = item.getAttribute('data-br-act');
                this.hideContextMenu();
                if (act === 'back') api.back?.();
                else if (act === 'forward') api.forward?.();
                else if (act === 'reload') api.reload?.();
                else if (act === 'home') api.home?.();
                else if (act === 'toggle-ua') api.toggleUa?.();
                else if (act === 'fullscreen') api.openFullScreen?.();
                else if (act === 'copy-url') {
                    const url = api.getUrl?.() || '';
                    if (url) {
                        navigator.clipboard?.writeText(url).catch(() => {});
                        client.showNotificationToast?.({ title: 'URL Copied', body: url });
                    }
                }
            });
        });
    },

    showWindowHeaderContextMenu(winId, x, y) {
        const menu = document.getElementById('omnios-context-menu');
        const client = window.omniClient;
        const win = client?.serverState?.windows?.[winId];
        if (!menu || !client || !win) return;

        menu.innerHTML = `
            <div style="padding:6px 11px 4px;font-size:11px;font-weight:700;opacity:0.6;text-transform:uppercase;">${client.escapeHtml(win.title || 'Window')}</div>
            <div class="ctx-item" data-wh-act="snap-left">◧ Snap Left Half</div>
            <div class="ctx-item" data-wh-act="snap-right">◨ Snap Right Half</div>
            <div class="ctx-item" data-wh-act="maximize">${win.isMaximized ? '❐ Restore Size' : '⛶ Maximize'}</div>
            <div class="ctx-item" data-wh-act="minimize">➖ Minimize</div>
            <div class="ctx-divider"></div>
            <div class="ctx-item" data-wh-act="ws-1">Move to Desktop 1</div>
            <div class="ctx-item" data-wh-act="ws-2">Move to Desktop 2</div>
            <div class="ctx-item" data-wh-act="ws-3">Move to Desktop 3</div>
            ${win.closable !== false ? '<div class="ctx-divider"></div><div class="ctx-item" data-wh-act="close" style="color:#f87171;">✕ Close Window</div>' : ''}
        `;

        menu.classList.remove('hidden');
        const pt = OmniOS.ResolutionStage?.clientToStage ? OmniOS.ResolutionStage.clientToStage(x, y) : { x, y };
        const bounds = OmniOS.ResolutionStage?.getLogicalSize?.() || { width: window.innerWidth, height: window.innerHeight };
        const menuW = 216;
        const menuH = 296;
        menu.style.left = `${Math.max(8, Math.min(pt.x, bounds.width - menuW - 12))}px`;
        menu.style.top = `${Math.max(8, Math.min(pt.y, bounds.height - menuH - 12))}px`;

        menu.querySelectorAll('.ctx-item').forEach(item => {
            item.addEventListener('click', () => {
                const act = item.getAttribute('data-wh-act');
                this.hideContextMenu();
                if (act === 'snap-left') client.snapWindowToZone?.(winId, 'left_half');
                else if (act === 'snap-right') client.snapWindowToZone?.(winId, 'right_half');
                else if (act === 'maximize') client.toggleWindowMaximizeLocal?.(winId);
                else if (act === 'minimize') client.sendWindowAction({ action: 'minimize', winId });
                else if (act === 'ws-1' || act === 'ws-2' || act === 'ws-3') {
                    const wsNum = Number(act.split('-')[1]);
                    OmniOS.Workspaces?.moveWindowToWorkspace?.(winId, wsNum);
                } else if (act === 'close') {
                    client.sendWindowAction({ action: 'close', winId });
                }
            });
        });
    },

    showDockJumpList(appId, x, y) {
        const menu = document.getElementById('omnios-context-menu');
        const client = window.omniClient;
        if (!menu || !client || !appId) return;

        const matchingWins = Object.entries(client.serverState?.windows || {}).filter(([, w]) => w.appId === appId);
        const primaryWinId = matchingWins[0]?.[0] || '';
        const primaryWin = matchingWins[0]?.[1] || null;

        menu.innerHTML = `
            <div style="padding:6px 11px 4px;font-size:11px;font-weight:700;opacity:0.6;text-transform:uppercase;">${client.escapeHtml(appId.replace(/_/g, ' '))}</div>
            <div class="ctx-item" data-jump="open">🚀 ${primaryWin ? 'Focus / Restore Window' : 'Launch Application'}</div>
            ${primaryWin ? `<div class="ctx-item" data-jump="fullscreen">⛶ Full-Screen on Android Host</div>` : ''}
            ${primaryWin ? `<div class="ctx-item" data-jump="minimize">${primaryWin.isMinimized ? '⬆️ Restore Window' : '⬇️ Minimize Window'}</div>` : ''}
            ${primaryWin && primaryWin.closable !== false ? `<div class="ctx-divider"></div><div class="ctx-item" data-jump="close" style="color:#f87171;">✕ Close Window</div>` : ''}
        `;

        menu.classList.remove('hidden');
        const menuW = 230;
        const menuH = 190;
        menu.style.left = `${Math.max(8, Math.min(x - menuW / 2, window.innerWidth - menuW - 12))}px`;
        menu.style.top = `${Math.max(8, Math.min(y - menuH - 12, window.innerHeight - menuH - 12))}px`;

        menu.querySelectorAll('.ctx-item').forEach(item => {
            item.addEventListener('click', () => {
                const act = item.getAttribute('data-jump');
                this.hideContextMenu();
                if (act === 'open') {
                    client.handleDockAppClick(appId);
                } else if (act === 'fullscreen' && primaryWinId) {
                    client.launchWindowHostFullScreen?.(primaryWinId);
                } else if (act === 'minimize' && primaryWinId) {
                    client.sendWindowAction({ action: primaryWin.isMinimized ? 'restore' : 'minimize', winId: primaryWinId });
                } else if (act === 'close' && primaryWinId) {
                    client.sendWindowAction({ action: 'close', winId: primaryWinId });
                }
            });
        });
    },

    showFileActionMenu(fileEl, x, y) {
        const menu = document.getElementById('omnios-context-menu');
        const client = window.omniClient;
        if (!menu || !client || !fileEl) return;

        const appId = fileEl.getAttribute('data-app-id') || '';
        const path = fileEl.getAttribute('data-path') || '';
        const name = fileEl.getAttribute('data-name') || fileEl.textContent?.trim() || 'Item';
        const isFolder = fileEl.getAttribute('data-type') === 'folder';

        if (appId && !path) {
            this.showDockJumpList(appId, x, y);
            return;
        }

        menu.innerHTML = `
            <div style="padding:6px 11px 4px;font-size:11px;font-weight:700;opacity:0.65;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${client.escapeHtml(name)}</div>
            <div class="ctx-item" data-file-act="open">${isFolder ? '📂 Open Folder' : '🚀 Open in Default Studio'}</div>
            ${!isFolder ? `<div class="ctx-item" data-file-act="download">⬇️ Download File</div>` : ''}
            <div class="ctx-item" data-file-act="copy-path">📋 Copy Host Path</div>
        `;

        menu.classList.remove('hidden');
        const pt = OmniOS.ResolutionStage?.clientToStage ? OmniOS.ResolutionStage.clientToStage(x, y) : { x, y };
        const bounds = OmniOS.ResolutionStage?.getLogicalSize?.() || { width: window.innerWidth, height: window.innerHeight };
        const menuW = 224;
        const menuH = 160;
        menu.style.left = `${Math.max(8, Math.min(pt.x, bounds.width - menuW - 12))}px`;
        menu.style.top = `${Math.max(8, Math.min(pt.y, bounds.height - menuH - 12))}px`;

        menu.querySelectorAll('.ctx-item').forEach(item => {
            item.addEventListener('click', () => {
                const act = item.getAttribute('data-file-act');
                this.hideContextMenu();
                if (act === 'open') {
                    fileEl.click();
                } else if (act === 'download' && path) {
                    window.open(client.withAuth(`/api/files/raw?path=${encodeURIComponent(path)}&download=1`), '_blank');
                } else if (act === 'copy-path' && path) {
                    navigator.clipboard?.writeText(path).catch(() => {});
                    client.showNotificationToast?.({ title: 'Path Copied', body: path });
                }
            });
        });
    },

    showContextMenu(x, y) {
        const menu = document.getElementById('omnios-context-menu');
        const client = window.omniClient;
        if (!menu || !client) return;

        const showIcons = Boolean(client.adminConfig.showDesktopIcons);
        const nightLight = Boolean(client.adminConfig.nightLightEnabled);
        const layoutMode = client.desktopLayoutMode || 'float';

        menu.innerHTML = `
            <div class="ctx-item" data-act="launcher">🚀 App Launcher</div>
            <div class="ctx-item" data-act="host-connect">📡 Host Connect</div>
            <div class="ctx-item" data-act="files">📁 File Manager</div>
            <div class="ctx-item" data-act="browser">🌐 Web Browser</div>
            <div class="ctx-divider"></div>
            <div class="ctx-item" data-act="tile">🪟 Tile Open Windows</div>
            <div class="ctx-item" data-act="layout-next">🧩 Layout: ${layoutMode === 'tile' ? 'Auto-Tile' : layoutMode === 'classic' ? 'Classic Bar' : 'Studio Float'}</div>
            <div class="ctx-item" data-act="mission">🗂️ Workspaces</div>
            <div class="ctx-divider"></div>
            <div class="ctx-item" data-act="toggle-icons">${showIcons ? '🙈 Hide Icons' : '🖥️ Show Icons'}</div>
            <div class="ctx-item" data-act="toggle-night">${nightLight ? '☀️ Night Shield Off' : '🌙 Night Shield On'}</div>
            <div class="ctx-item" data-act="settings">⚙️ Settings</div>
        `;

        menu.classList.remove('hidden');
        const menuW = 228;
        const menuH = 340;
        const left = Math.min(x, window.innerWidth - menuW - 12);
        const top = Math.min(y, window.innerHeight - menuH - 12);
        menu.style.left = `${Math.max(8, left)}px`;
        menu.style.top = `${Math.max(8, top)}px`;

        menu.querySelectorAll('.ctx-item').forEach(item => {
            item.addEventListener('click', () => {
                const act = item.getAttribute('data-act');
                this.hideContextMenu();
                if (act === 'launcher') {
                    document.getElementById('launcher-overlay')?.classList.toggle('hidden');
                } else if (act === 'host-connect') {
                    client.openApp('host_connect');
                } else if (act === 'files') {
                    client.openApp('files');
                } else if (act === 'browser') {
                    client.openApp('browser');
                } else if (act === 'mission') {
                    OmniOS.Workspaces?.toggleMissionControl();
                } else if (act === 'tile') {
                    client.applyAutoTileLayout?.();
                } else if (act === 'layout-next') {
                    const order = ['float', 'tile', 'classic'];
                    const nextMode = order[(order.indexOf(layoutMode) + 1) % order.length];
                    client.setDesktopLayoutMode?.(nextMode);
                } else if (act === 'toggle-icons') {
                    const next = !client.adminConfig.showDesktopIcons;
                    client.adminConfig.showDesktopIcons = next;
                    client.applyAdminConfigToDom();
                    client.renderDesktopIcons();
                    client.sendAdminCommand({ cmd: 'set_show_desktop_icons', showDesktopIcons: next });
                } else if (act === 'toggle-night') {
                    const next = !client.adminConfig.nightLightEnabled;
                    client.adminConfig.nightLightEnabled = next;
                    client.applyAdminConfigToDom();
                    client.sendAdminCommand({ cmd: 'set_night_light', nightLightEnabled: next });
                } else if (act === 'settings') {
                    client.openApp('settings');
                }
            });
        });
    },

    hideContextMenu() {
        const menu = document.getElementById('omnios-context-menu');
        if (menu) menu.classList.add('hidden');
    }
};

/* ==========================================================================
   Integrated Top Bar Activity Indicator & Host Connect Tray Actions
   ========================================================================== */
OmniOS.ContinuumIsland = {
    resetTimer: null,
    isExpanded: false,
    expandedByDwell: false,

    init() {
        const bindHostConnect = (btn) => {
            btn?.addEventListener('click', (e) => {
                e.stopPropagation();
                window.omniClient?.openApp('host_connect');
            });
        };
        bindHostConnect(document.getElementById('topbar-host-connect-btn'));
        bindHostConnect(document.getElementById('tb-host-connect-btn'));

        document.getElementById('topbar-mission-btn')?.addEventListener('click', (e) => {
            e.stopPropagation();
            OmniOS.Workspaces?.toggleMissionControl();
        });

        document.querySelectorAll('.ws-bar-pill[data-ws]').forEach(btn => {
            btn.addEventListener('click', (e) => {
                e.stopPropagation();
                const ws = Number(btn.getAttribute('data-ws') || 1);
                OmniOS.Workspaces?.switchTo(ws);
            });
        });
    },

    expandByDwell() {},
    collapse() {},

    showActivity(text, isBusy = false, autoResetMs = 3200) {
        const pill = document.getElementById('topbar-activity-pill');
        const label = document.getElementById('di-activity-text');
        const dot = document.getElementById('di-status-dot');
        if (label) label.textContent = text;
        if (dot) dot.classList.toggle('busy', Boolean(isBusy));
        if (pill) pill.classList.remove('hidden');
        clearTimeout(this.resetTimer);
        if (autoResetMs > 0) {
            this.resetTimer = setTimeout(() => {
                if (pill) pill.classList.add('hidden');
                if (dot) dot.classList.remove('busy');
            }, autoResetMs);
        }
    },

    setPlaying(playing, labelText = 'Playing Media') {
        if (playing) {
            this.showActivity(labelText, true, 0);
        } else {
            this.showActivity('Paused', false, 1600);
        }
    },

    showProgress(title, pct) {
        const clamped = Math.max(0, Math.min(100, Math.round(pct)));
        this.showActivity(`${title} · ${clamped}%`, clamped < 100, clamped >= 100 ? 2200 : 0);
    }
};

/* ==========================================================================
   Multi-Workspace Virtual Desktops & Mission Control Grid
   ========================================================================== */
OmniOS.Workspaces = {
    activeWorkspace: 1,
    windowWorkspaceMap: new Map(),

    init() {
        const mcOverlay = document.getElementById('omnios-mission-control');
        const closeBtn = document.getElementById('mc-close-btn');
        const recentsBtn = document.getElementById('dex-nav-recents');

        closeBtn?.addEventListener('click', () => this.closeMissionControl());
        mcOverlay?.querySelectorAll('.mc-ws-tab').forEach(btn => {
            btn.addEventListener('click', () => {
                this.switchTo(Number(btn.getAttribute('data-ws') || 1));
                this.renderMissionControlGrid();
            });
        });

        recentsBtn?.addEventListener('click', (e) => {
            e.stopPropagation();
            this.toggleMissionControl();
        });

        document.addEventListener('keydown', (e) => {
            if (e.key === 'Escape' && mcOverlay && !mcOverlay.classList.contains('hidden')) {
                this.closeMissionControl();
            }
        });
    },

    getWorkspaceForWindow(winId, appId) {
        if (this.windowWorkspaceMap.has(winId)) return this.windowWorkspaceMap.get(winId);
        const defaultWs = this.activeWorkspace;
        this.windowWorkspaceMap.set(winId, defaultWs);
        return defaultWs;
    },

    moveWindowToWorkspace(winId, wsIndex) {
        if (!winId) return;
        const target = Math.max(1, Math.min(3, Number(wsIndex) || 1));
        this.windowWorkspaceMap.set(winId, target);
        this.applyWorkspaceVisibility();
        window.omniClient?.updateDockAutoHide?.();
        if (window.omniClient?.desktopLayoutMode === 'tile') {
            window.omniClient.applyAutoTileLayout();
        }
        OmniOS.ContinuumIsland?.showActivity?.(`Moved to Desktop ${target}`, false, 1800);
    },

    switchWorkspace(wsIndex) {
        return this.switchTo(wsIndex);
    },

    switchTo(wsIndex) {
        const prev = this.activeWorkspace || 1;
        const target = Math.max(1, Math.min(3, Number(wsIndex) || 1));
        this.activeWorkspace = target;

        document.querySelectorAll('.ws-bar-pill[data-ws]').forEach(btn => {
            btn.classList.toggle('active', Number(btn.getAttribute('data-ws')) === target);
        });
        document.querySelectorAll('.mc-ws-tab[data-ws]').forEach(btn => {
            btn.classList.toggle('active', Number(btn.getAttribute('data-ws')) === target);
        });

        // Smooth horizontal GPU slide animation on workspace change
        const wc = document.getElementById('window-container');
        if (wc && prev !== target) {
            const cls = target > prev ? 'ws-slide-from-right' : 'ws-slide-from-left';
            wc.classList.remove('ws-slide-from-right', 'ws-slide-from-left');
            void wc.offsetWidth;
            wc.classList.add(cls);
            clearTimeout(this._slideTimer);
            this._slideTimer = setTimeout(() => wc.classList.remove('ws-slide-from-right', 'ws-slide-from-left'), 280);
        }

        this.applyWorkspaceVisibility();
        window.omniClient?.updateDockAutoHide?.();
        if (window.omniClient?.desktopLayoutMode === 'tile') {
            window.omniClient.applyAutoTileLayout();
        }
    },

    applyWorkspaceVisibility() {
        const client = window.omniClient;
        if (!client || !client.serverState) return;
        const wins = client.serverState.windows || {};
        Object.values(wins).forEach(w => {
            const ws = this.getWorkspaceForWindow(w.id, w.appId);
            const el = document.getElementById(`win-${w.id}`);
            if (el) {
                el.classList.toggle('workspace-hidden', ws !== this.activeWorkspace);
            }
        });
    },

    toggleMissionControl() {
        const overlay = document.getElementById('omnios-mission-control');
        if (!overlay) return;
        const willOpen = overlay.classList.contains('hidden');
        if (willOpen) {
            overlay.classList.remove('hidden');
            this.renderMissionControlGrid();
        } else {
            this.closeMissionControl();
        }
    },

    closeMissionControl() {
        document.getElementById('omnios-mission-control')?.classList.add('hidden');
    },

    renderMissionControlGrid() {
        const grid = document.getElementById('mc-windows-grid');
        const client = window.omniClient;
        if (!grid || !client) return;

        const allWins = Object.values(client.serverState.windows || {});
        if (allWins.length === 0) {
            grid.innerHTML = `<div style="grid-column:1/-1;text-align:center;padding:48px;color:#94A3B8;font-size:0.95rem;">No open windows yet. Launch an app from the dock or Host Connect.</div>`;
            return;
        }

        grid.innerHTML = allWins.map(w => {
            const ws = this.getWorkspaceForWindow(w.id, w.appId);
            const iconSvg = client.getAppIconSvg(w.appId, 28);
            return `
                <div class="mc-win-card" data-win-id="${client.escapeAttr(w.id)}" data-ws="${ws}">
                    <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
                        <div style="display:flex;align-items:center;gap:8px;min-width:0;">
                            ${iconSvg}
                            <div style="font-weight:700;font-size:0.86rem;color:#F8FAFC;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${client.escapeHtml(w.title || w.appId)}</div>
                        </div>
                        <span style="font-size:0.7rem;padding:2px 8px;border-radius:999px;background:rgba(56,189,248,0.2);color:#38BDF8;font-weight:700;">Desktop ${ws}</span>
                    </div>
                    <div style="display:flex;align-items:center;gap:6px;margin-top:6px;">
                        <button class="os-btn small mc-move-ws" data-win="${client.escapeAttr(w.id)}" data-target="1">D1</button>
                        <button class="os-btn small mc-move-ws" data-win="${client.escapeAttr(w.id)}" data-target="2">D2</button>
                        <button class="os-btn small mc-move-ws" data-win="${client.escapeAttr(w.id)}" data-target="3">D3</button>
                        <span style="flex:1;"></span>
                        ${w.closable !== false ? `<button class="os-btn small danger mc-close-win" data-win="${client.escapeAttr(w.id)}">Close</button>` : ''}
                    </div>
                </div>
            `;
        }).join('');

        grid.querySelectorAll('.mc-win-card').forEach(card => {
            card.addEventListener('click', (e) => {
                if (e.target.closest('button')) return;
                const wid = card.getAttribute('data-win-id');
                const ws = Number(card.getAttribute('data-ws') || 1);
                this.switchTo(ws);
                client.focusWindow(wid);
                this.closeMissionControl();
            });
        });

        grid.querySelectorAll('.mc-move-ws').forEach(btn => {
            btn.addEventListener('click', (e) => {
                e.stopPropagation();
                const wid = btn.getAttribute('data-win');
                const targetWs = Number(btn.getAttribute('data-target') || 1);
                this.windowWorkspaceMap.set(wid, targetWs);
                this.applyWorkspaceVisibility();
                this.renderMissionControlGrid();
            });
        });

        grid.querySelectorAll('.mc-close-win').forEach(btn => {
            btn.addEventListener('click', (e) => {
                e.stopPropagation();
                const wid = btn.getAttribute('data-win');
                client.closeWindow(wid);
                setTimeout(() => this.renderMissionControlGrid(), 120);
            });
        });
    }
};

document.addEventListener('DOMContentLoaded', () => {
    OmniOS.BootController.init();
    OmniOS.DesktopExtras.init();
    OmniOS.ContinuumIsland.init();
    OmniOS.Workspaces.init();
});
