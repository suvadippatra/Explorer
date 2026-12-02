/**
 * OmniOS Advanced Desktop Features:
 * 1. Three-Stage Boot Controller (3-dot dance -> 4-dot Assistant bounce -> Samsung DeX Horizontal Light Sweep)
 * 2. 60fps Remote Touchpad & Keyboard Input Synthesizer (#omnios-virtual-cursor)
 * 3. Edge & Quadrant Window Snapping Helper (#snap-preview-overlay)
 * 4. 3D Page-Curl PDF Viewer, Office & Slides (DOCX/PPTX/XLSX) Presentation Viewer, and Cast Browser App
 */
window.OmniOS = window.OmniOS || {};

// ============================================================================
// 1. TWO-STAGE BOOT CONTROLLER (3-Dot Assistant Bounce -> Samsung DeX Sweep)
// ============================================================================
OmniOS.BootController = {
    isBuiltInPreview: false,
    bootCompleted: false,
    bootAnimating: false,

    init() {
        const params = new URLSearchParams(window.location.search);
        this.isBuiltInPreview = params.get('mode') === 'builtin_screen';
        const stage = document.getElementById('omnios-boot-stage');
        if (!stage) return;

        if (this.isBuiltInPreview) {
            this.bootCompleted = true;
            stage.classList.add('hidden');
            stage.style.display = 'none';
            return;
        }

        // Remove .hidden so CSS !important rules no longer block visibility
        stage.classList.remove('hidden', 'dissolving');
        stage.style.display = 'flex';

        const p3 = document.getElementById('boot-phase-3dots');
        const pDex = document.getElementById('boot-phase-dex');
        if (p3) { p3.classList.remove('hidden'); p3.style.display = 'flex'; }
        if (pDex) { pDex.classList.add('hidden'); pDex.style.display = 'none'; }

        stage.addEventListener('pointerdown', () => {
            if (!this.bootCompleted && !this.bootAnimating) {
                this.triggerBootActivation();
            }
        });
    },

    syncBootState(serverBootActivated) {
        if (this.isBuiltInPreview) return;
        if (serverBootActivated && !this.bootCompleted && !this.bootAnimating) {
            this.triggerBootActivation();
        }
    },

    triggerBootActivation() {
        if (this.bootCompleted || this.bootAnimating) return;
        const stage = document.getElementById('omnios-boot-stage');
        if (!stage || stage.classList.contains('hidden')) {
            this.bootCompleted = true;
            return;
        }

        this.bootAnimating = true;
        const p3 = document.getElementById('boot-phase-3dots');
        const pDex = document.getElementById('boot-phase-dex');
        const dexStage = pDex ? pDex.querySelector('.dex-logo-stage') : null;

        // Directly transition from Stage 1 (3-dot Assistant bounce) -> Stage 2 (DeX light sweep)
        if (p3) { p3.classList.add('hidden'); p3.style.display = 'none'; }
        if (pDex) { pDex.classList.remove('hidden'); pDex.style.display = 'flex'; }

        if (dexStage) {
            dexStage.classList.remove('animate');
            void dexStage.offsetWidth; // Force reflow for crisp animation replay
            dexStage.classList.add('animate');
        }

        setTimeout(() => {
            stage.classList.add('dissolving');
            setTimeout(() => {
                stage.classList.add('hidden');
                stage.style.display = 'none';
                this.bootCompleted = true;
                this.bootAnimating = false;
            }, 620);
        }, 1780);
    }
};

// ============================================================================
// 2. WINDOW SNAPPING HELPER (HALVES, QUADRANTS & TOP MAXIMIZE)
// ============================================================================
OmniOS.SnapHelper = {
    EDGE_THRESHOLD: 28,
    CORNER_THRESHOLD: 68,

    computeSnapTarget(clientX, clientY, theme) {
        const vw = window.innerWidth;
        const vh = window.innerHeight;
        const topReserved = theme === 'ubuntu' ? 28 : 0;
        const bottomReserved = theme === 'ubuntu' ? 0 : 48;
        const availW = vw;
        const availH = Math.max(240, vh - topReserved - bottomReserved);

        const nearLeft = clientX <= this.EDGE_THRESHOLD;
        const nearRight = clientX >= vw - this.EDGE_THRESHOLD;
        const nearTop = clientY <= topReserved + this.EDGE_THRESHOLD;
        const nearBottom = clientY >= vh - bottomReserved - this.EDGE_THRESHOLD;

        const inTopCornerBand = clientY <= topReserved + this.CORNER_THRESHOLD;
        const inBottomCornerBand = clientY >= vh - bottomReserved - this.CORNER_THRESHOLD;
        const inLeftCornerBand = clientX <= this.CORNER_THRESHOLD;
        const inRightCornerBand = clientX >= vw - this.CORNER_THRESHOLD;

        const halfW = Math.round(availW / 2);
        const halfH = Math.round(availH / 2);

        // Top-Left Quadrant
        if ((nearLeft && inTopCornerBand) || (nearTop && inLeftCornerBand)) {
            return {
                zone: 'top_left',
                label: 'Snap Top-Left Quadrant',
                x: 0,
                y: topReserved,
                width: halfW,
                height: halfH
            };
        }
        // Top-Right Quadrant
        if ((nearRight && inTopCornerBand) || (nearTop && inRightCornerBand)) {
            return {
                zone: 'top_right',
                label: 'Snap Top-Right Quadrant',
                x: halfW,
                y: topReserved,
                width: availW - halfW,
                height: halfH
            };
        }
        // Bottom-Left Quadrant
        if ((nearLeft && inBottomCornerBand) || (nearBottom && inLeftCornerBand)) {
            return {
                zone: 'bottom_left',
                label: 'Snap Bottom-Left Quadrant',
                x: 0,
                y: topReserved + halfH,
                width: halfW,
                height: availH - halfH
            };
        }
        // Bottom-Right Quadrant
        if ((nearRight && inBottomCornerBand) || (nearBottom && inRightCornerBand)) {
            return {
                zone: 'bottom_right',
                label: 'Snap Bottom-Right Quadrant',
                x: halfW,
                y: topReserved + halfH,
                width: availW - halfW,
                height: availH - halfH
            };
        }
        // Left Half (50%)
        if (nearLeft) {
            return {
                zone: 'left_half',
                label: 'Snap Left Half',
                x: 0,
                y: topReserved,
                width: halfW,
                height: availH
            };
        }
        // Right Half (50%)
        if (nearRight) {
            return {
                zone: 'right_half',
                label: 'Snap Right Half',
                x: halfW,
                y: topReserved,
                width: availW - halfW,
                height: availH
            };
        }
        // Top Edge Full Maximize (100%)
        if (nearTop) {
            return {
                zone: 'maximize',
                label: 'Maximize Window',
                x: 0,
                y: topReserved,
                width: availW,
                height: availH
            };
        }
        return null;
    },

    computeSnapZone(clientX, clientY, vw, vh) {
        const theme = window.omniClient?.adminConfig?.theme || 'dex';
        const topReserved = (theme === 'macos' || theme === 'linux') ? 28 : 0;
        const bottomReserved = theme === 'macos' ? 70 : 52;
        const availW = vw || window.innerWidth;
        const availH = Math.max(240, (vh || window.innerHeight) - topReserved - bottomReserved);

        const nearLeft = clientX <= this.EDGE_THRESHOLD;
        const nearRight = clientX >= availW - this.EDGE_THRESHOLD;
        const nearTop = clientY <= topReserved + this.EDGE_THRESHOLD;
        const nearBottom = clientY >= (vh || window.innerHeight) - bottomReserved - this.EDGE_THRESHOLD;

        const inTopCorner = clientY <= topReserved + this.CORNER_THRESHOLD;
        const inBottomCorner = clientY >= (vh || window.innerHeight) - bottomReserved - this.CORNER_THRESHOLD;
        const inLeftCorner = clientX <= this.CORNER_THRESHOLD;
        const inRightCorner = clientX >= availW - this.CORNER_THRESHOLD;

        const halfW = Math.round(availW / 2);
        const halfH = Math.round(availH / 2);

        if ((nearLeft && inTopCorner) || (nearTop && inLeftCorner)) {
            return { id: 'top_left', x: 0, y: topReserved, width: halfW, height: halfH };
        }
        if ((nearRight && inTopCorner) || (nearTop && inRightCorner)) {
            return { id: 'top_right', x: halfW, y: topReserved, width: availW - halfW, height: halfH };
        }
        if ((nearLeft && inBottomCorner) || (nearBottom && inLeftCorner)) {
            return { id: 'bottom_left', x: 0, y: topReserved + halfH, width: halfW, height: availH - halfH };
        }
        if ((nearRight && inBottomCorner) || (nearBottom && inRightCorner)) {
            return { id: 'bottom_right', x: halfW, y: topReserved + halfH, width: availW - halfW, height: availH - halfH };
        }
        if (nearLeft) {
            return { id: 'left_half', x: 0, y: topReserved, width: halfW, height: availH };
        }
        if (nearRight) {
            return { id: 'right_half', x: halfW, y: topReserved, width: availW - halfW, height: availH };
        }
        if (nearTop) {
            return { id: 'maximize', x: 0, y: topReserved, width: availW, height: availH };
        }
        return null;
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
        overlay.style.left = `${zone.x + 6}px`;
        overlay.style.top = `${zone.y + 6}px`;
        overlay.style.width = `${Math.max(80, zone.width - 12)}px`;
        overlay.style.height = `${Math.max(60, zone.height - 12)}px`;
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

    ensureCursorElement() {
        const el = document.getElementById('omnios-virtual-cursor');
        if (!el) return null;
        el.classList.remove('hidden');
        el.style.display = 'block';
        this.cursorVisible = true;
        el.style.transform = `translate3d(${Math.round(this.cursorX)}px, ${Math.round(this.cursorY)}px, 0)`;

        clearTimeout(this.hideTimer);
        this.hideTimer = setTimeout(() => {
            if (!this.isPointerDown) {
                this.cursorVisible = false;
                el.classList.add('hidden');
                el.style.display = 'none';
            }
        }, 12000);
        return el;
    },

    updateCursorPosition(dx, dy, speedMultiplier) {
        const mult = speedMultiplier || 1.0;
        this.cursorX = Math.max(0, Math.min(window.innerWidth - 2, this.cursorX + dx * mult));
        this.cursorY = Math.max(0, Math.min(window.innerHeight - 2, this.cursorY + dy * mult));
        const el = this.ensureCursorElement();
        if (el) {
            el.style.transform = `translate3d(${Math.round(this.cursorX)}px, ${Math.round(this.cursorY)}px, 0)`;
        }
    },

    handleInput(client, input) {
        const activeClient = client || window.omniClient;
        if (!input) return;

        // Immediately wake up 3-dot boot screen on any remote host touchpad/keyboard packet
        if (OmniOS.BootController && !OmniOS.BootController.bootCompleted) {
            OmniOS.BootController.triggerBootActivation();
        }

        const speedMult = ((activeClient?.adminConfig?.cursorSpeedPercent) || 120) / 100;
        const type = input.type;

        if (type === 'move') {
            this.updateCursorPosition(Number(input.dx || 0), Number(input.dy || 0), speedMult);
            this.dispatchSyntheticPointerMove(activeClient);
        } else if (type === 'down') {
            this.isPointerDown = true;
            const el = this.ensureCursorElement();
            if (el) el.classList.add('clicking');
            this.dispatchSyntheticPointerDown(activeClient);
        } else if (type === 'up') {
            this.isPointerDown = false;
            const el = this.ensureCursorElement();
            if (el) el.classList.remove('clicking');
            this.dispatchSyntheticPointerUp(activeClient);
        } else if (type === 'click') {
            const el = this.ensureCursorElement();
            if (el) {
                el.classList.add('clicking');
                setTimeout(() => el.classList.remove('clicking'), 140);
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
                el.classList.add('clicking');
                setTimeout(() => el.classList.remove('clicking'), 140);
            }
            this.performSyntheticClick(activeClient, true);
        } else if (type === 'scroll') {
            this.ensureCursorElement();
            this.performSyntheticScroll(Number(input.dx || 0), Number(input.dy || 0));
        } else if (type === 'dpad') {
            this.performDpadAction(activeClient, input.key || '');
        } else if (type === 'key') {
            this.performKeyInput(activeClient, input.text || '', input.key || '', Boolean(input.ctrl));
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
                    this.performKeyInput(activeClient, clipText, '', false);
                }
                const hcBox = document.getElementById('hc-clipboard-input');
                if (hcBox) hcBox.value = clipText;
            }
        } else if (type === 'media_control') {
            this.performMediaControl(String(input.command || ''));
        }
    },

    updateLaserPointer(dx, dy, active) {
        const laserEl = document.getElementById('omnios-global-laser');
        if (!laserEl) return;
        if (!active) {
            laserEl.classList.add('hidden');
            return;
        }
        this.cursorX = Math.max(8, Math.min(window.innerWidth - 16, this.cursorX + dx));
        this.cursorY = Math.max(8, Math.min(window.innerHeight - 16, this.cursorY + dy));
        laserEl.classList.remove('hidden');
        laserEl.style.transform = `translate3d(${Math.round(this.cursorX - 9)}px, ${Math.round(this.cursorY - 9)}px, 0)`;
    },

    performMediaControl(command) {
        const media = document.querySelector('video, audio');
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
                media.volume = Math.min(1, (media.volume || 0.8) + 0.1);
            } else if (command === 'vol_down') {
                media.volume = Math.max(0, (media.volume || 0.8) - 0.1);
            }
            if (OmniOS.ContinuumIsland) {
                OmniOS.ContinuumIsland.setPlaying(!media.paused, media.paused ? 'Paused' : 'Playing Media');
            }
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

    getTargetAtCursor() {
        let el = this.getRawTopTargetAtCursor();
        if (el && el.tagName === 'IFRAME') {
            try {
                const rect = el.getBoundingClientRect();
                const innerDoc = el.contentDocument || el.contentWindow?.document;
                if (innerDoc) {
                    const innerTarget = innerDoc.elementFromPoint(this.cursorX - rect.left, this.cursorY - rect.top);
                    if (innerTarget) return innerTarget;
                }
            } catch (_) {}
        }
        return el;
    },

    resolveWindowFromElement(target) {
        if (!target || !target.closest) return null;
        return target.closest('.os-window, .window');
    },

    resolveWinId(winEl) {
        if (!winEl) return '';
        return winEl.getAttribute('data-win-id') || (winEl.id ? winEl.id.replace('win-', '') : '');
    },

    dispatchSyntheticPointerDown(client) {
        const rawTarget = this.getRawTopTargetAtCursor();
        const target = this.getTargetAtCursor();
        if (!target) return;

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
                    return;
                }
            }
        }

        const clickable = target.closest
            ? (target.closest('button, a, label, input, select, textarea, [role="button"], .dock-item, .desktop-icon, .file-item, .win-btn, .qp-tile, .tb-tray-btn, .top-btn') || target)
            : target;

        clickable.dispatchEvent(new PointerEvent('pointerdown', {
            bubbles: true,
            cancelable: true,
            clientX: this.cursorX,
            clientY: this.cursorY
        }));
    },

    dispatchSyntheticPointerMove(client) {
        if (client && client.dragContext) {
            client.handleWindowPointerMove({
                clientX: this.cursorX,
                clientY: this.cursorY
            });
            return;
        }
        const target = this.getTargetAtCursor();
        if (target) {
            target.dispatchEvent(new PointerEvent('pointermove', {
                bubbles: true,
                cancelable: true,
                clientX: this.cursorX,
                clientY: this.cursorY
            }));
        }
    },

    dispatchSyntheticPointerUp(client) {
        if (client && client.dragContext) {
            client.handleWindowPointerUp({
                clientX: this.cursorX,
                clientY: this.cursorY
            });
            return;
        }
        const target = this.getTargetAtCursor();
        if (target) {
            target.dispatchEvent(new PointerEvent('pointerup', {
                bubbles: true,
                cancelable: true,
                clientX: this.cursorX,
                clientY: this.cursorY
            }));
        }
    },

    performSyntheticClick(client, isRightClick) {
        const rawTarget = this.getRawTopTargetAtCursor();
        const target = this.getTargetAtCursor();
        if (!target) return;

        // Close desktop context menu if left clicking outside it
        if (!isRightClick && OmniOS.DesktopExtras && !(rawTarget.closest && rawTarget.closest('#omnios-context-menu'))) {
            OmniOS.DesktopExtras.hideContextMenu();
        }

        const winEl = this.resolveWindowFromElement(rawTarget);
        if (winEl && client) {
            const winId = this.resolveWinId(winEl);
            if (winId) {
                client.focusWindow(winId);
            }
        }

        if (isRightClick) {
            const ev = new MouseEvent('contextmenu', {
                bubbles: true,
                cancelable: true,
                clientX: this.cursorX,
                clientY: this.cursorY,
                button: 2
            });
            const notCancelled = rawTarget.dispatchEvent(ev);
            if (notCancelled && OmniOS.DesktopExtras) {
                OmniOS.DesktopExtras.showContextMenu(this.cursorX, this.cursorY);
            }
            return;
        }

        const clickable = target.closest
            ? (target.closest('button, a, label, input, select, textarea, [role="button"], .dock-item, .desktop-icon, .file-item, .win-btn, .qp-tile, .tb-tray-btn, .top-btn') || target)
            : target;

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
            view: clickable.ownerDocument?.defaultView || window,
            clientX: this.cursorX,
            clientY: this.cursorY,
            button: 0
        };
        clickable.dispatchEvent(new PointerEvent('pointerdown', evOpts));
        clickable.dispatchEvent(new MouseEvent('mousedown', evOpts));
        clickable.dispatchEvent(new PointerEvent('pointerup', evOpts));
        clickable.dispatchEvent(new MouseEvent('mouseup', evOpts));

        if (typeof clickable.click === 'function') {
            clickable.click();
        } else {
            clickable.dispatchEvent(new MouseEvent('click', evOpts));
        }

        // Synthesize dblclick if two taps happen within 320ms and 14px
        const now = performance.now();
        if (this._lastClickTime && (now - this._lastClickTime) < 320 &&
            Math.hypot(this.cursorX - (this._lastClickX || 0), this.cursorY - (this._lastClickY || 0)) < 14) {
            clickable.dispatchEvent(new MouseEvent('dblclick', { ...evOpts, detail: 2 }));
            this._lastClickTime = 0;
        } else {
            this._lastClickTime = now;
            this._lastClickX = this.cursorX;
            this._lastClickY = this.cursorY;
        }
    },

    performSyntheticScroll(dx, dy) {
        let el = this.getTargetAtCursor();
        while (el && el !== document.body && el !== document.documentElement) {
            const winView = el.ownerDocument?.defaultView || window;
            const style = winView.getComputedStyle(el);
            const canScrollY = (style.overflowY === 'auto' || style.overflowY === 'scroll') && el.scrollHeight > el.clientHeight;
            const canScrollX = (style.overflowX === 'auto' || style.overflowX === 'scroll') && el.scrollWidth > el.clientWidth;
            if (canScrollY || canScrollX) {
                el.scrollBy({ left: dx, top: dy, behavior: 'auto' });
                return;
            }
            if (el.dataset && el.dataset.curlNavigable === 'true') {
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
        // Fallback: scroll inside focused window body or iframe
        const focusedWin = document.querySelector('.os-window.focused .win-body') || document.querySelector('.os-window .win-body');
        if (focusedWin) {
            const scrollable = focusedWin.querySelector('.file-grid, .settings-content, .office-stage, .suite-editor-area, [style*="overflow"]') || focusedWin;
            scrollable.scrollBy({ left: dx, top: dy, behavior: 'auto' });
        }
    },

    performDpadAction(client, key) {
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

    performKeyInput(client, text, key, ctrlKey) {
        if (key === 'META' || key === 'DEX_LAUNCHER') {
            const startMenu = document.getElementById('os-start-menu');
            if (startMenu) startMenu.classList.toggle('hidden');
            return;
        }
        if (key === 'ESCAPE') {
            const startMenu = document.getElementById('os-start-menu');
            if (startMenu && !startMenu.classList.contains('hidden')) {
                startMenu.classList.add('hidden');
                return;
            }
            if (OmniOS.DesktopExtras) OmniOS.DesktopExtras.hideContextMenu();
            return;
        }

        let target = document.activeElement;
        if (target && target.tagName === 'IFRAME') {
            try {
                const innerActive = target.contentDocument?.activeElement;
                if (innerActive && innerActive !== target.contentDocument.body) {
                    target = innerActive;
                }
            } catch (_) {}
        }
        if (!target || target === document.body || target.tagName === 'IFRAME') {
            target = this.activeFocusedInput;
        }
        if (!target || target === document.body || !target.isConnected) {
            const focusedWin = document.querySelector('.os-window.focused') || document.querySelector('.os-window');
            if (focusedWin) {
                target = focusedWin.querySelector('input:not([type="hidden"]):not([type="file"]), textarea, [contenteditable="true"]');
                if (!target) {
                    const iframe = focusedWin.querySelector('iframe');
                    try {
                        target = iframe?.contentDocument?.querySelector('input:not([type="hidden"]), textarea');
                    } catch (_) {}
                }
                if (target) {
                    target.focus();
                    this.activeFocusedInput = target;
                }
            }
        }
        if (!target) return;

        if (key === 'TAB') {
            if (target.tagName === 'TEXTAREA') {
                const start = target.selectionStart ?? target.value.length;
                const end = target.selectionEnd ?? target.value.length;
                target.value = target.value.slice(0, start) + '    ' + target.value.slice(end);
                target.selectionStart = target.selectionEnd = start + 4;
                target.dispatchEvent(new Event('input', { bubbles: true }));
            }
            return;
        }

        if (key === 'HOME') {
            if (typeof target.selectionStart === 'number') {
                target.selectionStart = target.selectionEnd = 0;
            }
            return;
        }

        if (key === 'END') {
            if (typeof target.value === 'string') {
                target.selectionStart = target.selectionEnd = target.value.length;
            }
            return;
        }

        if (key === 'PAGE_UP') {
            this.performSyntheticScroll(0, -280);
            return;
        }

        if (key === 'PAGE_DOWN') {
            this.performSyntheticScroll(0, 280);
            return;
        }

        if (key === 'BACKSPACE' || key === 'DELETE') {
            if (target.isContentEditable) {
                target.ownerDocument.execCommand('delete', false, null);
            } else if (typeof target.value === 'string') {
                const start = target.selectionStart ?? target.value.length;
                const end = target.selectionEnd ?? target.value.length;
                if (start !== end) {
                    target.value = target.value.slice(0, start) + target.value.slice(end);
                    target.selectionStart = target.selectionEnd = start;
                } else if (key === 'BACKSPACE' && start > 0) {
                    target.value = target.value.slice(0, start - 1) + target.value.slice(start);
                    target.selectionStart = target.selectionEnd = start - 1;
                } else if (key === 'DELETE' && start < target.value.length) {
                    target.value = target.value.slice(0, start) + target.value.slice(start + 1);
                    target.selectionStart = target.selectionEnd = start;
                }
                target.dispatchEvent(new Event('input', { bubbles: true }));
            }
            return;
        }

        if (key === 'ENTER') {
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
            if (ctrlKey && (text.toLowerCase() === 'a') && typeof target.select === 'function') {
                target.select();
                return;
            }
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
                    <button class="btn-secondary" id="pdf-theme-${winId}" style="padding:5px 9px; font-size:12px;" title="Reading Theme">☀ Day</button>
                    <button class="btn-secondary" id="pdf-laser-${winId}" style="padding:5px 10px; font-size:12px;" title="Toggle Laser Pointer">🔴</button>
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
    },

    // ------------------------------------------------------------------------
    // B. OFFICE & SLIDES PRESENTATION VIEWER (DOCX, PPTX, XLSX)
    // ------------------------------------------------------------------------
    async renderOfficeViewer(client, winId, container, appData) {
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
    // C. CAST WEB BROWSER APP (Custom Website, #Search & Host Browser Sync)
    // ------------------------------------------------------------------------
    renderBrowserApp(client, winId, container, appData) {
        const initialUrl = appData?.url || '#search OmniOS Desktop Experience';
        const historyStack = [initialUrl];
        let historyIdx = 0;
        let autoSyncHostBrowser = false;

        container.innerHTML = `
            <div style="display:flex; flex-direction:column; height:100%; background:#090d16;">
                <div style="display:flex; align-items:center; gap:8px; padding:8px 12px; background:rgba(15,23,42,0.96); border-bottom:1px solid rgba(255,255,255,0.08); flex-wrap:wrap;">
                    <button class="btn-secondary" id="br-back-${winId}" data-nav-action="back" style="padding:5px 10px; font-size:12px;" title="Back">◀</button>
                    <button class="btn-secondary" id="br-fwd-${winId}" style="padding:5px 10px; font-size:12px;" title="Forward">▶</button>
                    <button class="btn-secondary" id="br-reload-${winId}" style="padding:5px 10px; font-size:12px;" title="Reload">↻</button>
                    <form id="br-form-${winId}" style="flex:1; min-width:220px; display:flex; gap:6px; margin:0;">
                        <input
                            type="text"
                            id="br-url-${winId}"
                            value="${client.escapeHtml(initialUrl)}"
                            placeholder="Enter custom website (e.g. wikipedia.org) or #search query..."
                            style="flex:1; padding:7px 12px; border-radius:9px; border:1px solid rgba(255,255,255,0.16); background:rgba(9,13,22,0.95); color:#f8fafc; font-size:13px;"
                        />
                        <button type="submit" class="btn-primary" style="padding:6px 14px; font-size:12px;">Go / Search</button>
                    </form>
                    <button class="btn-secondary" id="br-search-host-${winId}" style="padding:6px 12px; font-size:12px; background:rgba(16,185,129,0.18); color:#34d399; border:1px solid rgba(52,211,153,0.4);" title="Search or open current URL directly in the Host Device Default Browser">
                        📱 Open on Host Browser ↗
                    </button>
                </div>
                <div style="display:flex; align-items:center; gap:8px; padding:6px 12px; background:rgba(30,41,59,0.72); border-bottom:1px solid rgba(255,255,255,0.06); font-size:11px; flex-wrap:wrap;">
                    <span style="color:#94a3b8; font-weight:600;">Portals:</span>
                    <button class="btn-secondary br-quick" data-url="#search Latest Technology News" style="padding:3px 9px; font-size:11px;">🔍 Search Portal</button>
                    <button class="btn-secondary br-quick" data-url="https://en.m.wikipedia.org" style="padding:3px 9px; font-size:11px;">Wikipedia</button>
                    <button class="btn-secondary br-quick" data-url="https://news.ycombinator.com" style="padding:3px 9px; font-size:11px;">Hacker News</button>
                    <button class="btn-secondary br-quick" data-url="https://lite.cnn.com" style="padding:3px 9px; font-size:11px;">CNN Lite</button>
                    <button class="btn-secondary br-quick" data-url="https://html.duckduckgo.com/html/" style="padding:3px 9px; font-size:11px;">DuckDuckGo Lite</button>
                    <label style="margin-left:auto; display:flex; align-items:center; gap:6px; cursor:pointer; color:#cbd5e1;" title="When enabled, every search or URL also opens in the Host Android device default browser">
                        <input type="checkbox" id="br-autosync-host-${winId}" />
                        <span>Auto-Open on Host Default Browser</span>
                    </label>
                    <span id="br-status-${winId}" style="color:#38bdf8; font-weight:600;"></span>
                </div>
                <iframe
                    id="br-frame-${winId}"
                    style="flex:1; width:100%; border:none; background:#090d16;"
                    sandbox="allow-same-origin allow-scripts allow-forms allow-popups"
                ></iframe>
            </div>
        `;

        const urlInput = container.querySelector(`#br-url-${winId}`);
        const iframe = container.querySelector(`#br-frame-${winId}`);
        const statusEl = container.querySelector(`#br-status-${winId}`);
        const backBtn = container.querySelector(`#br-back-${winId}`);
        const fwdBtn = container.querySelector(`#br-fwd-${winId}`);
        const autoSyncCheckbox = container.querySelector(`#br-autosync-host-${winId}`);

        const dispatchToHostDefaultBrowser = async (rawQueryOrUrl) => {
            if (statusEl) statusEl.textContent = 'Launching on Host Browser...';
            try {
                const res = await fetch(client.withAuth('/api/browser/open-on-host'), {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ url: rawQueryOrUrl })
                });
                const json = await res.json();
                if (statusEl) {
                    statusEl.textContent = (json.success || json.ok) ? 'Opened on Host Browser ✓' : 'Host launch blocked';
                    setTimeout(() => { if (statusEl) statusEl.textContent = ''; }, 3000);
                }
            } catch (_) {
                if (statusEl) statusEl.textContent = 'Connection error';
            }
        };

        const navigateTo = (rawInput, pushHistory = true) => {
            const trimmed = (rawInput || '').trim() || '#search OmniOS Desktop';
            if (urlInput) urlInput.value = trimmed;
            if (pushHistory && historyStack[historyIdx] !== trimmed) {
                historyStack.splice(historyIdx + 1);
                historyStack.push(trimmed);
                historyIdx = historyStack.length - 1;
            }
            if (backBtn) backBtn.disabled = historyIdx <= 0;
            if (fwdBtn) fwdBtn.disabled = historyIdx >= historyStack.length - 1;
            if (iframe) {
                iframe.src = client.withAuth(`/api/browser/proxy?url=${encodeURIComponent(trimmed)}`);
            }
            if (autoSyncHostBrowser && pushHistory) {
                dispatchToHostDefaultBrowser(trimmed);
            }
        };

        window.addEventListener('message', (e) => {
            if (e.data && (e.data.type === 'omnios-browser-nav' || e.data.type === 'omnios_browser_navigate') && e.data.url) {
                navigateTo(e.data.url, true);
            }
        });

        autoSyncCheckbox?.addEventListener('change', () => {
            autoSyncHostBrowser = Boolean(autoSyncCheckbox.checked);
            if (autoSyncHostBrowser && urlInput?.value) {
                dispatchToHostDefaultBrowser(urlInput.value);
            }
        });

        container.querySelector(`#br-form-${winId}`)?.addEventListener('submit', (e) => {
            e.preventDefault();
            navigateTo(urlInput.value, true);
        });
        backBtn?.addEventListener('click', () => {
            if (historyIdx > 0) {
                historyIdx--;
                navigateTo(historyStack[historyIdx], false);
            }
        });
        fwdBtn?.addEventListener('click', () => {
            if (historyIdx < historyStack.length - 1) {
                historyIdx++;
                navigateTo(historyStack[historyIdx], false);
            }
        });
        container.querySelector(`#br-reload-${winId}`)?.addEventListener('click', () => {
            navigateTo(urlInput.value, false);
        });
        container.querySelectorAll('.br-quick').forEach(btn => {
            btn.addEventListener('click', () => navigateTo(btn.dataset.url, true));
        });
        container.querySelector(`#br-search-host-${winId}`)?.addEventListener('click', () => {
            dispatchToHostDefaultBrowser(urlInput.value);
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

        // Desktop right-click context menu container
        const menu = document.createElement('div');
        menu.id = 'omnios-context-menu';
        menu.className = 'omnios-context-menu hidden';
        document.body.appendChild(menu);

        // Night Light / Eye Comfort Shield overlay
        const nightOverlay = document.createElement('div');
        nightOverlay.id = 'omnios-night-light-overlay';
        nightOverlay.style.cssText = 'position:fixed; inset:0; pointer-events:none; z-index:99990; background:rgba(255,145,40,0.16); mix-blend-mode:multiply; display:none; transition:opacity 0.3s;';
        document.body.appendChild(nightOverlay);

        // Right-click on desktop wallpaper opens DeX / OS Context Menu
        const desktopArea = document.getElementById('desktop-area');
        desktopArea?.addEventListener('contextmenu', (e) => {
            if (e.target.closest('.os-window')) return;
            e.preventDefault();
            this.showContextMenu(e.clientX, e.clientY);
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
        const client = window.omniClient;
        if (!client) return;
        const openWins = (client.state.windows || []).filter(w => !w.minimized);
        if (openWins.length === 0) return;
        const theme = client.adminConfig.theme || 'dex';
        const topReserved = (theme === 'macos' || theme === 'linux') ? 28 : 0;
        const bottomReserved = theme === 'macos' ? 70 : 52;
        const availW = window.innerWidth;
        const availH = Math.max(240, window.innerHeight - topReserved - bottomReserved);

        if (openWins.length === 1) {
            client.sendWindowAction({
                action: 'move',
                winId: openWins[0].id,
                x: 0,
                y: topReserved,
                width: availW,
                height: availH
            });
            return;
        }

        const halfW = Math.round(availW / 2);
        openWins.slice(0, 2).forEach((w, idx) => {
            client.sendWindowAction({
                action: 'move',
                winId: w.id,
                x: idx === 0 ? 0 : halfW,
                y: topReserved,
                width: idx === 0 ? halfW : (availW - halfW),
                height: availH
            });
        });
    },

    showContextMenu(x, y) {
        const menu = document.getElementById('omnios-context-menu');
        const client = window.omniClient;
        if (!menu || !client) return;

        const showIcons = Boolean(client.adminConfig.showDesktopIcons);
        const nightLight = Boolean(client.adminConfig.nightLightEnabled);

        menu.innerHTML = `
            <div class="ctx-item" data-act="launcher">🚀 Open App Launcher</div>
            <div class="ctx-item" data-act="host-connect">📡 Host Connect (Upload &amp; Clipboard)</div>
            <div class="ctx-item" data-act="files">📁 Open Host File Manager</div>
            <div class="ctx-item" data-act="browser">🌐 Open Cast Web Browser</div>
            <div class="ctx-divider"></div>
            <div class="ctx-item" data-act="mission">🗂️ Mission Control &amp; Workspaces</div>
            <div class="ctx-item" data-act="tile">🪟 Tile Windows Side-by-Side (DeX Split)</div>
            <div class="ctx-item" data-act="toggle-icons">${showIcons ? '🙈 Hide Homepage Icons' : '🖥️ Show Homepage Icons'}</div>
            <div class="ctx-item" data-act="toggle-night">${nightLight ? '☀️ Disable Eye Comfort Shield' : '🌙 Enable Eye Comfort Shield'}</div>
            <div class="ctx-divider"></div>
            <div class="ctx-item" data-act="theme-dex">✨ Theme: Samsung DeX</div>
            <div class="ctx-item" data-act="theme-windows">🪟 Theme: Windows 11</div>
            <div class="ctx-item" data-act="theme-macos">🍎 Theme: macOS Sequoia</div>
            <div class="ctx-divider"></div>
            <div class="ctx-item" data-act="settings">⚙️ OmniOS Desktop Settings</div>
        `;

        menu.classList.remove('hidden');
        const menuW = 256;
        const menuH = 410;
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
                    this.tileOpenWindowsSideBySide();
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
                } else if (act === 'theme-dex') {
                    client.adminConfig.theme = 'dex';
                    client.applyAdminConfigToDom();
                    client.sendAdminCommand({ cmd: 'set_theme', theme: 'dex' });
                } else if (act === 'theme-windows') {
                    client.adminConfig.theme = 'windows';
                    client.applyAdminConfigToDom();
                    client.sendAdminCommand({ cmd: 'set_theme', theme: 'windows' });
                } else if (act === 'theme-macos') {
                    client.adminConfig.theme = 'macos';
                    client.applyAdminConfigToDom();
                    client.sendAdminCommand({ cmd: 'set_theme', theme: 'macos' });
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
   Continuum Dynamic Island (Top-Center Live Activity & Workspace Capsule)
   ========================================================================== */
OmniOS.ContinuumIsland = {
    resetTimer: null,
    isExpanded: false,

    init() {
        const island = document.getElementById('omnios-dynamic-island');
        if (!island) return;

        const compactRow = document.getElementById('di-compact-row');
        const expandedPanel = document.getElementById('di-expanded-panel');
        const hostConnectBtn = document.getElementById('di-host-connect-btn');
        const missionBtn = document.getElementById('di-mission-btn');

        hostConnectBtn?.addEventListener('click', (e) => {
            e.stopPropagation();
            window.omniClient?.openApp('host_connect');
        });

        compactRow?.addEventListener('click', () => {
            this.isExpanded = !this.isExpanded;
            island.classList.toggle('expanded', this.isExpanded);
            expandedPanel?.classList.toggle('hidden', !this.isExpanded);
        });

        island.querySelectorAll('.di-ws-btn[data-ws]').forEach(btn => {
            btn.addEventListener('click', (e) => {
                e.stopPropagation();
                const ws = Number(btn.getAttribute('data-ws') || 1);
                OmniOS.Workspaces?.switchTo(ws);
            });
        });

        missionBtn?.addEventListener('click', (e) => {
            e.stopPropagation();
            this.collapse();
            OmniOS.Workspaces?.toggleMissionControl();
        });

        document.addEventListener('click', (e) => {
            if (this.isExpanded && !island.contains(e.target)) {
                this.collapse();
            }
        });
    },

    collapse() {
        const island = document.getElementById('omnios-dynamic-island');
        const expandedPanel = document.getElementById('di-expanded-panel');
        this.isExpanded = false;
        island?.classList.remove('expanded');
        expandedPanel?.classList.add('hidden');
    },

    showActivity(text, isBusy = false, autoResetMs = 4000) {
        const label = document.getElementById('di-activity-text');
        const dot = document.getElementById('di-status-dot');
        if (label) label.textContent = text;
        if (dot) dot.classList.toggle('busy', Boolean(isBusy));
        clearTimeout(this.resetTimer);
        if (autoResetMs > 0) {
            this.resetTimer = setTimeout(() => {
                if (label) label.textContent = 'Continuum Ready';
                if (dot) dot.classList.remove('busy');
            }, autoResetMs);
        }
    },

    setPlaying(playing, labelText = 'Playing Media') {
        const wave = document.getElementById('di-waveform');
        if (wave) wave.classList.toggle('hidden', !playing);
        this.showActivity(playing ? labelText : 'Continuum Ready', playing, playing ? 0 : 2000);
    },

    showProgress(title, pct) {
        const island = document.getElementById('omnios-dynamic-island');
        const expandedPanel = document.getElementById('di-expanded-panel');
        const row = document.getElementById('di-progress-row');
        const titleEl = document.getElementById('di-progress-title');
        const pctEl = document.getElementById('di-progress-pct');
        const fillEl = document.getElementById('di-progress-fill');

        if (!island || !row) return;
        const clamped = Math.max(0, Math.min(100, Math.round(pct)));
        island.classList.add('expanded');
        expandedPanel?.classList.remove('hidden');
        row.classList.remove('hidden');
        this.isExpanded = true;
        if (titleEl) titleEl.textContent = title;
        if (pctEl) pctEl.textContent = `${clamped}%`;
        if (fillEl) fillEl.style.width = `${clamped}%`;
        this.showActivity(`${title} (${clamped}%)`, clamped < 100, clamped >= 100 ? 2500 : 0);

        if (clamped >= 100) {
            setTimeout(() => {
                row.classList.add('hidden');
                this.collapse();
            }, 1800);
        }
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
        let defaultWs = this.activeWorkspace;
        if (appId === 'browser') defaultWs = this.activeWorkspace === 1 ? 1 : 2;
        if (appId === 'syncplay' || appId === 'video' || appId === 'music') defaultWs = this.activeWorkspace;
        this.windowWorkspaceMap.set(winId, defaultWs);
        return defaultWs;
    },

    switchTo(wsIndex) {
        const target = Math.max(1, Math.min(3, Number(wsIndex) || 1));
        this.activeWorkspace = target;
        const names = { 1: 'Desktop 1', 2: 'Desktop 2', 3: 'Desktop 3' };

        const label = document.getElementById('di-workspace-label');
        if (label) label.textContent = names[target];

        document.querySelectorAll('.di-ws-btn[data-ws]').forEach(btn => {
            btn.classList.toggle('active', Number(btn.getAttribute('data-ws')) === target);
        });
        document.querySelectorAll('.mc-ws-tab[data-ws]').forEach(btn => {
            btn.classList.toggle('active', Number(btn.getAttribute('data-ws')) === target);
        });

        this.applyWorkspaceVisibility();
        OmniOS.ContinuumIsland?.showActivity(`Switched to ${names[target]}`, false, 2000);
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
