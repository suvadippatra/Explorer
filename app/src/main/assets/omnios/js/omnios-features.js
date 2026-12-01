/**
 * OmniOS Advanced Desktop Features:
 * 1. Three-Stage Boot Controller (3-dot dance -> 4-dot Assistant bounce -> Samsung DeX Horizontal Light Sweep)
 * 2. 60fps Remote Touchpad & Keyboard Input Synthesizer (#omnios-virtual-cursor)
 * 3. Edge & Quadrant Window Snapping Helper (#snap-preview-overlay)
 * 4. 3D Page-Curl PDF Viewer, Office & Slides (DOCX/PPTX/XLSX) Presentation Viewer, and Cast Browser App
 */
window.OmniOS = window.OmniOS || {};

// ============================================================================
// 1. THREE-STAGE BOOT CONTROLLER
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
            stage.style.display = 'none';
            return;
        }

        // Remote, wireless, or wired display starts on the 3-dot waiting stage
        stage.style.display = 'flex';
        stage.classList.remove('dissolving');
        const p3 = document.getElementById('boot-phase-3dots');
        const p4 = document.getElementById('boot-phase-4dots');
        const pDex = document.getElementById('boot-phase-dex');
        if (p3) p3.style.display = 'flex';
        if (p4) p4.style.display = 'none';
        if (pDex) pDex.style.display = 'none';

        // Also allow direct click/tap on the remote screen itself to trigger boot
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
        if (!stage || stage.style.display === 'none') {
            this.bootCompleted = true;
            return;
        }

        this.bootAnimating = true;
        const p3 = document.getElementById('boot-phase-3dots');
        const p4 = document.getElementById('boot-phase-4dots');
        const pDex = document.getElementById('boot-phase-dex');
        const dexStage = pDex ? pDex.querySelector('.dex-logo-stage') : null;

        // Stage 2: 4-Dot Google Assistant dancing animation
        if (p3) p3.style.display = 'none';
        if (p4) p4.style.display = 'flex';
        if (pDex) pDex.style.display = 'none';

        setTimeout(() => {
            // Stage 3: Samsung DeX Horizontal Light-Sweep Typography Animation
            if (p4) p4.style.display = 'none';
            if (pDex) pDex.style.display = 'flex';
            if (dexStage) {
                dexStage.classList.remove('animate');
                void dexStage.offsetWidth; // Force reflow
                dexStage.classList.add('animate');
            }

            setTimeout(() => {
                stage.classList.add('dissolving');
                setTimeout(() => {
                    stage.style.display = 'none';
                    this.bootCompleted = true;
                    this.bootAnimating = false;
                }, 620);
            }, 1780);
        }, 1150);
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
        }
    },

    getTargetAtCursor() {
        let el = document.elementFromPoint(this.cursorX, this.cursorY) || document.body;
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
        const rawTarget = document.elementFromPoint(this.cursorX, this.cursorY) || document.body;
        const target = this.getTargetAtCursor();
        if (!target) return;

        const winEl = this.resolveWindowFromElement(rawTarget);
        const winHeader = rawTarget.closest ? rawTarget.closest('.win-header') : null;
        const resizeHandle = rawTarget.closest ? rawTarget.closest('.resize-handle') : null;

        if (winEl && client) {
            const winId = this.resolveWinId(winEl);
            if (winId) {
                client.focusWindow(winId);
                if (resizeHandle && !rawTarget.closest('.win-controls')) {
                    const dir = resizeHandle.getAttribute('data-dir') || 'se';
                    client.startWindowDrag({
                        clientX: this.cursorX,
                        clientY: this.cursorY,
                        button: 0,
                        target: resizeHandle,
                        preventDefault() {},
                        stopPropagation() {}
                    }, winId, 'resize', dir);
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

        target.dispatchEvent(new PointerEvent('pointerdown', {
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
        const rawTarget = document.elementFromPoint(this.cursorX, this.cursorY) || document.body;
        const target = this.getTargetAtCursor();
        if (!target) return;

        // Close desktop context menu if left clicking outside it
        if (!isRightClick && OmniOS.DesktopExtras && !rawTarget.closest('#omnios-context-menu')) {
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

        const focusable = target.closest ? target.closest('input, textarea, select, [contenteditable="true"], button, a') : null;
        if (focusable) {
            focusable.focus();
            if (focusable.matches && focusable.matches('input, textarea, [contenteditable="true"]')) {
                this.activeFocusedInput = focusable;
            }
        } else if (target.matches && target.matches('input, textarea, [contenteditable="true"]')) {
            target.focus();
            this.activeFocusedInput = target;
        }

        target.dispatchEvent(new PointerEvent('pointerdown', {
            bubbles: true,
            cancelable: true,
            clientX: this.cursorX,
            clientY: this.cursorY
        }));
        target.dispatchEvent(new MouseEvent('mousedown', {
            bubbles: true,
            cancelable: true,
            clientX: this.cursorX,
            clientY: this.cursorY
        }));
        target.dispatchEvent(new PointerEvent('pointerup', {
            bubbles: true,
            cancelable: true,
            clientX: this.cursorX,
            clientY: this.cursorY
        }));
        target.dispatchEvent(new MouseEvent('mouseup', {
            bubbles: true,
            cancelable: true,
            clientX: this.cursorX,
            clientY: this.cursorY
        }));
        if (typeof target.click === 'function') {
            target.click();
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
                <div class="pdf-curl-toolbar">
                    <button class="btn-secondary" id="pdf-thumb-toggle-${winId}" style="padding:5px 10px; font-size:12px;">Pages</button>
                    <strong style="font-size:13px; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; max-width:220px;">${client.escapeHtml(fileName)}</strong>
                    <div style="flex:1;"></div>
                    <button class="btn-secondary" id="pdf-prev-${winId}" data-curl-action="prev" style="padding:5px 12px; font-size:12px;">◀ Prev</button>
                    <span id="pdf-page-indicator-${winId}" style="font-size:12px; min-width:85px; text-align:center; font-variant-numeric:tabular-nums;">Page 1 / 1</span>
                    <button class="btn-secondary" id="pdf-next-${winId}" data-curl-action="next" style="padding:5px 12px; font-size:12px;">Next ▶</button>
                    <div style="width:1px; height:20px; background:rgba(255,255,255,0.12); margin:0 4px;"></div>
                    <button class="btn-secondary" id="pdf-zoom-out-${winId}" style="padding:5px 9px; font-size:12px;">−</button>
                    <span id="pdf-zoom-label-${winId}" style="font-size:11px; min-width:42px; text-align:center;">100%</span>
                    <button class="btn-secondary" id="pdf-zoom-in-${winId}" style="padding:5px 9px; font-size:12px;">+</button>
                    <button class="btn-secondary" id="pdf-laser-${winId}" style="padding:5px 10px; font-size:12px;" title="Toggle Laser Pointer">🔴 Laser</button>
                </div>
                <div class="pdf-curl-workspace">
                    <div class="pdf-curl-thumbs" id="pdf-thumbs-${winId}"></div>
                    <div class="pdf-curl-stage" id="pdf-stage-${winId}">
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
        const indicator = container.querySelector(`#pdf-page-indicator-${winId}`);
        const prevBtn = container.querySelector(`#pdf-prev-${winId}`);
        const nextBtn = container.querySelector(`#pdf-next-${winId}`);
        const thumbsContainer = container.querySelector(`#pdf-thumbs-${winId}`);
        const zoomLabel = container.querySelector(`#pdf-zoom-label-${winId}`);
        const laserBtn = container.querySelector(`#pdf-laser-${winId}`);
        const laserDot = container.querySelector(`#pdf-laser-dot-${winId}`);

        const getPageUrl = (pageIdx, scale = 1.6) =>
            client.withAuth(`/api/files/pdf/page?path=${encodeURIComponent(filePath)}&page=${pageIdx}&scale=${scale}`);

        const updateControls = () => {
            if (indicator) indicator.textContent = `Page ${currentPage + 1} / ${pageCount}`;
            if (prevBtn) prevBtn.disabled = currentPage <= 0;
            if (nextBtn) nextBtn.disabled = currentPage >= pageCount - 1;
            if (zoomLabel) zoomLabel.textContent = `${zoomPercent}%`;
            if (bookFrame) {
                bookFrame.style.transform = `scale(${zoomPercent / 100})`;
                bookFrame.style.transformOrigin = 'center center';
            }
            thumbsContainer?.querySelectorAll('.pdf-thumb-item').forEach((el, idx) => {
                el.classList.toggle('active', idx === currentPage);
            });
        };

        const buildThumbnails = () => {
            if (!thumbsContainer) return;
            thumbsContainer.innerHTML = '';
            const maxThumbs = Math.min(pageCount, 40);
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

            // Preload target image and swap halfway through the 3D curl fold
            const preload = new Image();
            preload.src = getPageUrl(targetPage, 1.6);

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

        // Load initial page
        imgCurrent.src = getPageUrl(0, 1.6);
        buildThumbnails();
        updateControls();

        prevBtn?.addEventListener('click', () => turnToPage(currentPage - 1, 'prev'));
        nextBtn?.addEventListener('click', () => turnToPage(currentPage + 1, 'next'));
        container.querySelector(`#pdf-peel-${winId}`)?.addEventListener('click', () => {
            if (currentPage < pageCount - 1) turnToPage(currentPage + 1, 'next');
        });
        container.querySelector(`#pdf-thumb-toggle-${winId}`)?.addEventListener('click', () => {
            if (thumbsContainer) {
                thumbsContainer.style.display = thumbsContainer.style.display === 'none' ? 'flex' : 'none';
            }
        });
        container.querySelector(`#pdf-zoom-in-${winId}`)?.addEventListener('click', () => {
            zoomPercent = Math.min(200, zoomPercent + 15);
            updateControls();
        });
        container.querySelector(`#pdf-zoom-out-${winId}`)?.addEventListener('click', () => {
            zoomPercent = Math.max(70, zoomPercent - 15);
            updateControls();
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
            <div class="ctx-item" data-act="upload">⬆️ Upload File to Host Device...</div>
            <div class="ctx-item" data-act="files">📁 Open Host File Manager</div>
            <div class="ctx-item" data-act="browser">🌐 Open Cast Web Browser</div>
            <div class="ctx-divider"></div>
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
        const menuW = 248;
        const menuH = 380;
        const left = Math.min(x, window.innerWidth - menuW - 12);
        const top = Math.min(y, window.innerHeight - menuH - 12);
        menu.style.left = `${Math.max(8, left)}px`;
        menu.style.top = `${Math.max(8, top)}px`;

        menu.querySelectorAll('.ctx-item').forEach(item => {
            item.addEventListener('click', () => {
                const act = item.getAttribute('data-act');
                this.hideContextMenu();
                if (act === 'launcher') {
                    document.getElementById('os-start-menu')?.classList.toggle('hidden');
                } else if (act === 'upload') {
                    this.triggerFileUploadDialog('');
                } else if (act === 'files') {
                    client.openApp('files');
                } else if (act === 'browser') {
                    client.openApp('browser');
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

document.addEventListener('DOMContentLoaded', () => {
    OmniOS.BootController.init();
    OmniOS.DesktopExtras.init();
});
