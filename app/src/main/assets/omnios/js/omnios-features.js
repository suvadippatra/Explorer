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

    updateSnapOverlay(target) {
        const overlay = document.getElementById('snap-preview-overlay');
        if (!overlay) return;
        if (!target) {
            overlay.classList.remove('visible');
            return;
        }
        overlay.style.left = `${target.x + 6}px`;
        overlay.style.top = `${target.y + 6}px`;
        overlay.style.width = `${Math.max(80, target.width - 12)}px`;
        overlay.style.height = `${Math.max(60, target.height - 12)}px`;
        overlay.classList.add('visible');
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
        if (!this.cursorVisible) {
            this.cursorVisible = true;
            el.style.display = 'block';
        }
        clearTimeout(this.hideTimer);
        this.hideTimer = setTimeout(() => {
            if (!this.isPointerDown) {
                this.cursorVisible = false;
                el.style.display = 'none';
            }
        }, 8000);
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
        if (!input) return;
        // Ensure boot stage activates if any remote input arrives
        if (OmniOS.BootController && !OmniOS.BootController.bootCompleted) {
            OmniOS.BootController.triggerBootActivation();
        }

        const speedMult = ((client?.adminConfig?.cursorSpeedPercent) || 125) / 100;
        const type = input.type;

        if (type === 'move') {
            this.updateCursorPosition(Number(input.dx || 0), Number(input.dy || 0), speedMult);
            this.dispatchSyntheticPointerMove(client);
        } else if (type === 'down') {
            this.isPointerDown = true;
            const el = this.ensureCursorElement();
            if (el) el.classList.add('clicking');
            this.dispatchSyntheticPointerDown(client);
        } else if (type === 'up') {
            this.isPointerDown = false;
            const el = this.ensureCursorElement();
            if (el) el.classList.remove('clicking');
            this.dispatchSyntheticPointerUp(client);
        } else if (type === 'click') {
            const el = this.ensureCursorElement();
            if (el) {
                el.classList.add('clicking');
                setTimeout(() => el.classList.remove('clicking'), 140);
            }
            this.performSyntheticClick(client, false);
        } else if (type === 'right_click') {
            const el = this.ensureCursorElement();
            if (el) {
                el.classList.add('clicking');
                setTimeout(() => el.classList.remove('clicking'), 140);
            }
            this.performSyntheticClick(client, true);
        } else if (type === 'scroll') {
            this.performSyntheticScroll(Number(input.dx || 0), Number(input.dy || 0));
        } else if (type === 'dpad') {
            this.performDpadAction(client, input.key || '');
        } else if (type === 'key') {
            this.performKeyInput(input.text || '', input.key || '');
        }
    },

    getTargetAtCursor() {
        return document.elementFromPoint(this.cursorX, this.cursorY) || document.body;
    },

    dispatchSyntheticPointerDown(client) {
        const target = this.getTargetAtCursor();
        if (!target) return;

        // Check if virtual cursor pressed a window header or resize handle
        const winHeader = target.closest('.win-header');
        const resizeHandle = target.closest('.resize-handle');
        const winEl = target.closest('.window');

        if (winEl && client) {
            const winId = winEl.id.replace('win-', '');
            if (client.activeWinId !== winId) {
                client.activeWinId = winId;
                client.sendWindowAction({ action: 'focus', winId });
            }
            if (resizeHandle && !target.closest('.win-controls')) {
                client.startWindowResize({
                    clientX: this.cursorX,
                    clientY: this.cursorY,
                    preventDefault() {},
                    stopPropagation() {}
                }, winId, winEl, resizeHandle.dataset.dir);
                return;
            }
            if (winHeader && !target.closest('.win-controls')) {
                client.startWindowDrag({
                    clientX: this.cursorX,
                    clientY: this.cursorY,
                    target,
                    preventDefault() {}
                }, winId, winEl);
                return;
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
        if (client && (client.isDragging || client.isResizing)) {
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
        if (client && (client.isDragging || client.isResizing)) {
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
        const target = this.getTargetAtCursor();
        if (!target) return;

        const winEl = target.closest('.window');
        if (winEl && client) {
            const winId = winEl.id.replace('win-', '');
            if (client.activeWinId !== winId) {
                client.activeWinId = winId;
                client.sendWindowAction({ action: 'focus', winId });
            }
        }

        if (isRightClick) {
            target.dispatchEvent(new MouseEvent('contextmenu', {
                bubbles: true,
                cancelable: true,
                clientX: this.cursorX,
                clientY: this.cursorY,
                button: 2
            }));
            return;
        }

        const focusable = target.closest('input, textarea, select, [contenteditable="true"], button, a');
        if (focusable) {
            focusable.focus();
            if (focusable.matches('input, textarea, [contenteditable="true"]')) {
                this.activeFocusedInput = focusable;
            }
        } else if (target.matches('input, textarea, [contenteditable="true"]')) {
            target.focus();
            this.activeFocusedInput = target;
        }

        target.dispatchEvent(new MouseEvent('mousedown', {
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
        target.click();
    },

    performSyntheticScroll(dx, dy) {
        let el = this.getTargetAtCursor();
        while (el && el !== document.body && el !== document.documentElement) {
            const style = window.getComputedStyle(el);
            const canScrollY = (style.overflowY === 'auto' || style.overflowY === 'scroll') && el.scrollHeight > el.clientHeight;
            const canScrollX = (style.overflowX === 'auto' || style.overflowX === 'scroll') && el.scrollWidth > el.clientWidth;
            if (canScrollY || canScrollX) {
                el.scrollBy({ left: dx, top: dy, behavior: 'auto' });
                return;
            }
            // Also check if hovering a PDF or Presentation slide canvas for wheel page-turn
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
    },

    performDpadAction(client, key) {
        // Check if active window has a PDF/Slide viewer with page turn controls
        const activeWin = client?.activeWinId ? document.getElementById(`win-${client.activeWinId}`) : null;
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
        // Fallback: move cursor or scroll
        const step = 45;
        if (key === 'UP') this.performSyntheticScroll(0, -step);
        else if (key === 'DOWN') this.performSyntheticScroll(0, step);
        else if (key === 'LEFT') this.performSyntheticScroll(-step, 0);
        else if (key === 'RIGHT') this.performSyntheticScroll(step, 0);
        else if (key === 'ENTER') this.performSyntheticClick(client, false);
    },

    performKeyInput(text, key) {
        let target = document.activeElement;
        if (!target || target === document.body) {
            target = this.activeFocusedInput;
        }
        if (!target || target === document.body) {
            // Find any input inside the currently focused window
            const focusedWin = document.querySelector('.window.focused') || document.querySelector('.window');
            if (focusedWin) {
                target = focusedWin.querySelector('input:not([type="hidden"]), textarea, [contenteditable="true"]');
                if (target) target.focus();
            }
        }
        if (!target) return;

        if (key === 'BACKSPACE') {
            if (target.isContentEditable) {
                document.execCommand('delete', false, null);
            } else if (typeof target.value === 'string') {
                const start = target.selectionStart ?? target.value.length;
                const end = target.selectionEnd ?? target.value.length;
                if (start !== end) {
                    target.value = target.value.slice(0, start) + target.value.slice(end);
                    target.selectionStart = target.selectionEnd = start;
                } else if (start > 0) {
                    target.value = target.value.slice(0, start - 1) + target.value.slice(start);
                    target.selectionStart = target.selectionEnd = start - 1;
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
                document.execCommand('insertLineBreak');
            } else {
                target.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                const form = target.closest('form');
                if (form) form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
            }
            return;
        }

        if (text) {
            if (target.isContentEditable) {
                document.execCommand('insertText', false, text);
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
    // C. CAST WEB BROWSER APP (With One-Tap Sync to Android Device Browser)
    // ------------------------------------------------------------------------
    renderBrowserApp(client, winId, container, appData) {
        const initialUrl = appData?.url || 'https://en.wikipedia.org';
        const historyStack = [initialUrl];
        let historyIdx = 0;

        container.innerHTML = `
            <div style="display:flex; flex-direction:column; height:100%; background:#0f172a;">
                <div style="display:flex; align-items:center; gap:8px; padding:8px 12px; background:rgba(15,23,42,0.95); border-bottom:1px solid rgba(255,255,255,0.08);">
                    <button class="btn-secondary" id="br-back-${winId}" data-nav-action="back" style="padding:5px 10px; font-size:12px;" title="Back">◀</button>
                    <button class="btn-secondary" id="br-fwd-${winId}" style="padding:5px 10px; font-size:12px;" title="Forward">▶</button>
                    <button class="btn-secondary" id="br-reload-${winId}" style="padding:5px 10px; font-size:12px;" title="Reload">↻</button>
                    <form id="br-form-${winId}" style="flex:1; display:flex; gap:6px; margin:0;">
                        <input
                            type="text"
                            id="br-url-${winId}"
                            value="${client.escapeHtml(initialUrl)}"
                            placeholder="Enter URL or search query..."
                            style="flex:1; padding:6px 12px; border-radius:8px; border:1px solid rgba(255,255,255,0.14); background:rgba(30,41,59,0.9); color:#f8fafc; font-size:13px;"
                        />
                        <button type="submit" class="btn-primary" style="padding:6px 14px; font-size:12px;">Go</button>
                    </form>
                    <button class="btn-secondary" id="br-open-host-${winId}" style="padding:6px 12px; font-size:12px; background:rgba(56,189,248,0.16); color:#38bdf8; border-color:rgba(56,189,248,0.35);" title="Open current URL in the default browser on your Android device">
                        📱 Open on Device Browser
                    </button>
                </div>
                <div style="display:flex; align-items:center; gap:8px; padding:5px 12px; background:rgba(30,41,59,0.65); border-bottom:1px solid rgba(255,255,255,0.05); font-size:11px;">
                    <span style="color:#94a3b8;">Quick Cast Links:</span>
                    <button class="btn-secondary br-quick" data-url="https://en.wikipedia.org" style="padding:2px 8px; font-size:11px;">Wikipedia</button>
                    <button class="btn-secondary br-quick" data-url="https://news.ycombinator.com" style="padding:2px 8px; font-size:11px;">Hacker News</button>
                    <button class="btn-secondary br-quick" data-url="https://lite.cnn.com" style="padding:2px 8px; font-size:11px;">CNN Lite</button>
                    <button class="btn-secondary br-quick" data-url="https://duckduckgo.com/html" style="padding:2px 8px; font-size:11px;">DuckDuckGo</button>
                    <span id="br-status-${winId}" style="margin-left:auto; color:#38bdf8;"></span>
                </div>
                <iframe
                    id="br-frame-${winId}"
                    style="flex:1; width:100%; border:none; background:#ffffff;"
                    sandbox="allow-same-origin allow-scripts allow-forms"
                ></iframe>
            </div>
        `;

        const urlInput = container.querySelector(`#br-url-${winId}`);
        const iframe = container.querySelector(`#br-frame-${winId}`);
        const statusEl = container.querySelector(`#br-status-${winId}`);
        const backBtn = container.querySelector(`#br-back-${winId}`);
        const fwdBtn = container.querySelector(`#br-fwd-${winId}`);

        const normalizeTargetUrl = (raw) => {
            const trimmed = (raw || '').trim();
            if (!trimmed) return 'https://en.wikipedia.org';
            if (/^https?:\/\//i.test(trimmed)) return trimmed;
            if (trimmed.includes('.') && !trimmed.includes(' ')) return `https://${trimmed}`;
            return `https://duckduckgo.com/html/?q=${encodeURIComponent(trimmed)}`;
        };

        const navigateTo = (rawUrl, pushHistory = true) => {
            const target = normalizeTargetUrl(rawUrl);
            if (urlInput) urlInput.value = target;
            if (pushHistory && historyStack[historyIdx] !== target) {
                historyStack.splice(historyIdx + 1);
                historyStack.push(target);
                historyIdx = historyStack.length - 1;
            }
            if (backBtn) backBtn.disabled = historyIdx <= 0;
            if (fwdBtn) fwdBtn.disabled = historyIdx >= historyStack.length - 1;
            if (iframe) {
                iframe.src = client.withAuth(`/api/browser/proxy?url=${encodeURIComponent(target)}`);
            }
        };

        window.addEventListener('message', (e) => {
            if (e.data && e.data.type === 'omnios-browser-nav' && e.data.url) {
                navigateTo(e.data.url, true);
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
        container.querySelector(`#br-open-host-${winId}`)?.addEventListener('click', async () => {
            const targetUrl = normalizeTargetUrl(urlInput.value);
            if (statusEl) statusEl.textContent = 'Opening on Android host...';
            try {
                const res = await fetch(client.withAuth('/api/browser/open-on-host'), {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ url: targetUrl })
                });
                const json = await res.json();
                if (statusEl) {
                    statusEl.textContent = json.ok ? 'Opened on device browser!' : 'Failed to open on host';
                    setTimeout(() => { if (statusEl) statusEl.textContent = ''; }, 3000);
                }
            } catch (err) {
                if (statusEl) statusEl.textContent = 'Connection error';
            }
        });

        navigateTo(initialUrl, false);
    },

    // ------------------------------------------------------------------------
    // D. SHARED FILE SELECTOR FOR PRESENTATIONS
    // ------------------------------------------------------------------------
    async renderSharedFileSelector(client, winId, container, opts) {
        container.innerHTML = `
            <div style="padding:24px; display:flex; flex-direction:column; gap:16px; height:100%; overflow:auto;">
                <div>
                    <h3 style="margin:0 0 4px 0; font-size:17px;">${client.escapeHtml(opts.title)}</h3>
                    <div style="color:var(--text-secondary); font-size:13px;">${client.escapeHtml(opts.subtitle)}</div>
                </div>
                <div id="shared-picker-list-${winId}" style="display:grid; grid-template-columns:repeat(auto-fill, minmax(220px, 1fr)); gap:12px;">
                    <div style="color:var(--text-secondary); font-size:13px;">Scanning shared presentation files...</div>
                </div>
            </div>
        `;

        const listEl = container.querySelector(`#shared-picker-list-${winId}`);
        try {
            const res = await fetch(client.withAuth('/api/files/shared'));
            const data = await res.json();
            const items = (data.items || []).filter(item => {
                if (item.isDirectory) return true;
                const ext = (item.extension || '').toLowerCase();
                return opts.extensions.includes(ext);
            });

            if (items.length === 0) {
                listEl.innerHTML = `
                    <div style="grid-column: 1 / -1; padding:24px; border-radius:12px; background:rgba(255,255,255,0.04); border:1px dashed rgba(255,255,255,0.12);">
                        <div style="font-weight:600; margin-bottom:6px;">No matching shared files found yet</div>
                        <div style="font-size:12px; color:var(--text-secondary); margin-bottom:14px;">
                            Share folders or files (${opts.extensions.map(e => '.' + e).join(', ')}) from the Android host app's Hosting &amp; OmniOS tab, or browse all files in the File Explorer.
                        </div>
                        <button class="btn-primary" id="open-explorer-fallback-${winId}" style="padding:7px 14px; font-size:12px;">Open File Explorer</button>
                    </div>
                `;
                container.querySelector(`#open-explorer-fallback-${winId}`)?.addEventListener('click', () => {
                    client.openApp('files');
                });
                return;
            }

            listEl.innerHTML = items.map((item, idx) => `
                <div class="shared-pick-card" data-idx="${idx}" style="padding:14px; border-radius:12px; background:rgba(255,255,255,0.05); border:1px solid rgba(255,255,255,0.08); cursor:pointer; display:flex; flex-direction:column; gap:6px;">
                    <div style="font-weight:600; font-size:13px; overflow:hidden; text-overflow:ellipsis; white-space:nowrap;">${client.escapeHtml(item.name)}</div>
                    <div style="font-size:11px; color:var(--text-secondary);">${item.isDirectory ? 'Shared Folder' : (item.extension || '').toUpperCase() + ' Document'}</div>
                </div>
            `).join('');

            listEl.querySelectorAll('.shared-pick-card').forEach(card => {
                card.addEventListener('click', () => {
                    const item = items[Number(card.dataset.idx)];
                    if (!item) return;
                    if (item.isDirectory) {
                        client.openApp('files');
                    } else {
                        client.sendWindowAction({
                            action: 'open_shared_file',
                            path: item.path,
                            name: item.name
                        });
                    }
                });
            });
        } catch (err) {
            listEl.innerHTML = `<div style="color:#f87171;">Could not load shared files: ${client.escapeHtml(err.message)}</div>`;
        }
    }
};

document.addEventListener('DOMContentLoaded', () => {
    OmniOS.BootController.init();
});
