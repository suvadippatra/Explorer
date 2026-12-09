/**
 * OmniOS Hardware H.264 (WebCodecs VideoDecoder) + Binary JPEG Dual-Pipeline Stream Player.
 *
 * - Decodes Android MediaCodec H.264 Annex-B packets ([0x48, flags, ...nalBytes]) via the browser's
 *   hardware-accelerated WebCodecs VideoDecoder directly onto an HTML5 <canvas> with sub-30ms latency.
 * - Automatically falls back to off-thread createImageBitmap JPEG decoding ([0xFF, 0xD8, ...])
 *   if the receiver browser does not support WebCodecs or if the session is in PDF mode.
 * - Implements automatic background hibernation when the browser tab is hidden or the OmniOS
 *   window is minimized so the Android host drops to 0 FPS / near-0% CPU.
 */
window.OmniOS = window.OmniOS || {};

OmniOS.H264StreamPlayer = class H264StreamPlayer {
    constructor(options) {
        this.client = options.client;
        this.sessionId = options.sessionId;
        this.canvas = options.canvas;
        this.fallbackImg = options.fallbackImg || null;
        this.bgColor = options.bgColor || '#0b1120';
        this.onStatus = options.onStatus || null;
        this.onFirstFrame = options.onFirstFrame || null;
        this.onCanvasRectChange = options.onCanvasRectChange || null;

        this.ws = null;
        this.decoder = null;
        this.active = false;
        this.receivedFirstFrame = false;
        this.usingH264 = typeof window.VideoDecoder === 'function';
        this.awaitingKeyframe = true;
        this.timestampUs = 0;

        this.lastFrameSource = null; // VideoFrame or ImageBitmap
        this.renderRafId = null;
        this.h264WatchdogTimer = null;
        this.jpegDecoding = false;
        this.pendingJpegBuffer = null;
        this.lastCanvasRect = { x: 0, y: 0, w: 1, h: 1 };

        this._onVisibilityChange = () => {
            if (!this.active) return;
            const visible = !document.hidden && !this.windowMinimized;
            this.setVisible(visible);
        };
        this.windowMinimized = false;
    }

    start() {
        this.stop();
        this.active = true;
        this.receivedFirstFrame = false;
        this.awaitingKeyframe = true;
        document.addEventListener('visibilitychange', this._onVisibilityChange);

        const codecParam = this.usingH264 ? 'h264' : 'jpeg';
        const proto = location.protocol === 'https:' ? 'wss:' : 'ws:';
        const wsPath = this.client.withAuth(
            `/api/omnios/live/ws?sessionId=${encodeURIComponent(this.sessionId)}&codec=${codecParam}`
        );

        if (this.canvas) {
            this.canvas.classList.remove('hidden');
        }
        if (this.fallbackImg) {
            this.fallbackImg.classList.add('hidden');
        }

        if (this.usingH264) {
            this._initWebCodecsDecoder();
            this.h264WatchdogTimer = setTimeout(() => {
                if (this.active && this.usingH264 && !this.receivedFirstFrame) {
                    this._fallbackToJpegOverWs();
                }
            }, 1500);
        }

        try {
            const ws = new WebSocket(`${proto}//${location.host}${wsPath}`);
            ws.binaryType = 'arraybuffer';
            this.ws = ws;

            ws.onmessage = (ev) => {
                if (!this.active) return;
                if (typeof ev.data === 'string') {
                    try {
                        const msg = JSON.parse(ev.data);
                        if (msg && msg.kind === 'status' && msg.status && this.onStatus) {
                            this.onStatus(msg.status);
                        }
                    } catch (_) {}
                    return;
                }
                if (ev.data instanceof ArrayBuffer) {
                    this._handleBinaryPacket(ev.data);
                } else if (ev.data instanceof Blob) {
                    ev.data.arrayBuffer().then((buf) => {
                        if (this.active) this._handleBinaryPacket(buf);
                    }).catch(() => {});
                }
            };

            ws.onerror = () => {
                if (this.active && !this.receivedFirstFrame) {
                    this._activateMjpegStreamFallback();
                }
            };

            ws.onclose = () => {
                if (this.active && !this.receivedFirstFrame) {
                    this._activateMjpegStreamFallback();
                }
            };
        } catch (_) {
            this._activateMjpegStreamFallback();
        }
    }

    _initWebCodecsDecoder() {
        this._closeDecoder();
        if (typeof window.VideoDecoder !== 'function') {
            this.usingH264 = false;
            return;
        }
        try {
            this.decoder = new VideoDecoder({
                output: (videoFrame) => {
                    if (!this.active) {
                        try { videoFrame.close(); } catch (_) {}
                        return;
                    }
                    this._scheduleFrameDraw(videoFrame);
                },
                error: (err) => {
                    console.warn('WebCodecs VideoDecoder fallback to JPEG:', err);
                    this._fallbackToJpegOverWs();
                }
            });
            this.decoder.configure({
                codec: 'avc1.42E01F',
                optimizeForLatency: true
            });
            this.awaitingKeyframe = true;
        } catch (err) {
            console.warn('WebCodecs configure failed, switching to JPEG:', err);
            this._fallbackToJpegOverWs();
        }
    }

    _fallbackToJpegOverWs() {
        if (this.h264WatchdogTimer) {
            clearTimeout(this.h264WatchdogTimer);
            this.h264WatchdogTimer = null;
        }
        this.usingH264 = false;
        this._closeDecoder();
        this.sendAction('prefer_codec', { codec: 'jpeg' });
    }

    _handleBinaryPacket(arrayBuffer) {
        if (!arrayBuffer || arrayBuffer.byteLength < 3) return;
        const bytes = new Uint8Array(arrayBuffer);

        // 1. Check for Hardware H.264 Annex-B Packet: [0x48 ('H'), flags, ...NALs]
        if (bytes[0] === 0x48) {
            if (!this.usingH264 || !this.decoder || this.decoder.state !== 'configured') {
                this._fallbackToJpegOverWs();
                return;
            }
            const flags = bytes[1];
            const isKey = (flags & 0x01) !== 0;
            if (this.awaitingKeyframe && !isKey) {
                this.sendAction('request_keyframe');
                return;
            }
            if (isKey) {
                this.awaitingKeyframe = false;
            }
            const nalPayload = new Uint8Array(arrayBuffer, 2);
            try {
                const chunk = new EncodedVideoChunk({
                    type: isKey ? 'key' : 'delta',
                    timestamp: (this.timestampUs += 33333),
                    data: nalPayload
                });
                this.decoder.decode(chunk);
            } catch (e) {
                this.awaitingKeyframe = true;
                this.sendAction('request_keyframe');
            }
            return;
        }

        // 2. Binary JPEG Packet ([0xFF, 0xD8, ...])
        if (this.jpegDecoding) {
            this.pendingJpegBuffer = arrayBuffer;
        } else {
            this._decodeJpegBuffer(arrayBuffer);
        }
    }

    _decodeJpegBuffer(arrayBuffer) {
        if (!this.active || typeof createImageBitmap !== 'function') return;
        this.jpegDecoding = true;
        const blob = new Blob([arrayBuffer], { type: 'image/jpeg' });
        createImageBitmap(blob).then((bmp) => {
            this.jpegDecoding = false;
            if (!this.active) {
                try { bmp.close(); } catch (_) {}
                return;
            }
            this._scheduleFrameDraw(bmp);
            if (this.pendingJpegBuffer) {
                const next = this.pendingJpegBuffer;
                this.pendingJpegBuffer = null;
                this._decodeJpegBuffer(next);
            }
        }).catch(() => {
            this.jpegDecoding = false;
        });
    }

    _scheduleFrameDraw(frameSource) {
        if (this.lastFrameSource && this.lastFrameSource !== frameSource) {
            try { this.lastFrameSource.close(); } catch (_) {}
        }
        this.lastFrameSource = frameSource;

        if (!this.receivedFirstFrame) {
            this.receivedFirstFrame = true;
            if (this.h264WatchdogTimer) {
                clearTimeout(this.h264WatchdogTimer);
                this.h264WatchdogTimer = null;
            }
            if (this.onFirstFrame) this.onFirstFrame();
        }

        if (!this.renderRafId) {
            this.renderRafId = requestAnimationFrame(() => {
                this.renderRafId = null;
                if (this.lastFrameSource) {
                    this.drawCurrentFrame();
                }
            });
        }
    }

    drawCurrentFrame() {
        const src = this.lastFrameSource;
        const canvas = this.canvas;
        if (!canvas) return;

        const rect = canvas.getBoundingClientRect();
        const stageScale = (window.OmniOS?.ResolutionStage?.getScale?.()) || 1;
        const logicalW = Math.max(1, rect.width / stageScale);
        const logicalH = Math.max(1, rect.height / stageScale);
        const rawDpr = Math.min(window.devicePixelRatio || 1, 2);
        const budgetScale = Math.min(1, 3840 / Math.max(1, logicalW * rawDpr), 2160 / Math.max(1, logicalH * rawDpr));
        const renderScale = Math.max(0.5, rawDpr * budgetScale);
        const cw = Math.max(1, Math.round(logicalW * renderScale));
        const ch = Math.max(1, Math.round(logicalH * renderScale));

        if (!src) return;

        const isVideoFrame = typeof window.VideoFrame === 'function' && src instanceof window.VideoFrame;
        const srcW = src.displayWidth || src.codedWidth || src.width || 0;
        const srcH = src.displayHeight || src.codedHeight || src.height || 0;
        if (srcW <= 0 || srcH <= 0) {
            if (isVideoFrame) {
                try { src.close(); } catch (_) {}
                if (this.lastFrameSource === src) this.lastFrameSource = null;
            }
            return;
        }

        if (canvas.width !== cw || canvas.height !== ch) {
            canvas.width = cw;
            canvas.height = ch;
        }

        const ctx = canvas.getContext('2d', { alpha: false });
        if (!ctx) return;
        ctx.fillStyle = this.bgColor;
        ctx.fillRect(0, 0, cw, ch);

        const scale = Math.min(cw / srcW, ch / srcH);
        const dw = Math.round(srcW * scale);
        const dh = Math.round(srcH * scale);
        const dx = Math.round((cw - dw) / 2);
        const dy = Math.round((ch - dh) / 2);

        ctx.imageSmoothingEnabled = true;
        ctx.imageSmoothingQuality = 'high';
        try {
            ctx.drawImage(src, dx, dy, dw, dh);
        } catch (_) {}

        // Release hardware VideoFrame buffer back to WebCodecs pool immediately after drawing onto canvas
        if (isVideoFrame) {
            try { src.close(); } catch (_) {}
            if (this.lastFrameSource === src) {
                this.lastFrameSource = null;
            }
        }

        this.lastCanvasRect = {
            x: dx / renderScale,
            y: dy / renderScale,
            w: Math.max(1, dw / renderScale),
            h: Math.max(1, dh / renderScale)
        };
        if (this.onCanvasRectChange) {
            this.onCanvasRectChange(this.lastCanvasRect);
        }
    }

    _activateMjpegStreamFallback() {
        if (!this.active || !this.fallbackImg) return;
        this.canvas?.classList.add('hidden');
        this.fallbackImg.classList.remove('hidden');
        this.fallbackImg.onload = () => {
            if (!this.receivedFirstFrame) {
                this.receivedFirstFrame = true;
                if (this.onFirstFrame) this.onFirstFrame();
            }
        };
        this.fallbackImg.src = this.client.withAuth(
            `/api/omnios/live/stream?sessionId=${encodeURIComponent(this.sessionId)}&t=${Date.now()}`
        );
    }

    setWindowMinimized(minimized) {
        this.windowMinimized = Boolean(minimized);
        this._onVisibilityChange();
    }

    setVisible(visible) {
        this.sendAction('set_visible', { visible: Boolean(visible) });
        if (visible && this.usingH264) {
            this.awaitingKeyframe = true;
            this.sendAction('request_keyframe');
        }
    }

    sendInput(payload) {
        if (!this.active) return false;
        if (this.ws && this.ws.readyState === WebSocket.OPEN) {
            try {
                this.ws.send(JSON.stringify({ kind: 'input', ...payload }));
                return true;
            } catch (_) {}
        }
        fetch(this.client.withAuth('/api/omnios/live/input'), {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ sessionId: this.sessionId, ...payload })
        }).catch(() => {});
        return true;
    }

    sendAction(action, extra = {}) {
        if (!this.active) return false;
        if (this.ws && this.ws.readyState === WebSocket.OPEN) {
            try {
                this.ws.send(JSON.stringify({ kind: 'action', action, ...extra }));
                return true;
            } catch (_) {}
        }
        fetch(this.client.withAuth('/api/omnios/live/action'), {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ sessionId: this.sessionId, action, ...extra })
        }).catch(() => {});
        return true;
    }

    _closeDecoder() {
        if (this.decoder) {
            try {
                if (this.decoder.state !== 'closed') {
                    this.decoder.close();
                }
            } catch (_) {}
            this.decoder = null;
        }
    }

    stop() {
        this.active = false;
        document.removeEventListener('visibilitychange', this._onVisibilityChange);
        if (this.h264WatchdogTimer) {
            clearTimeout(this.h264WatchdogTimer);
            this.h264WatchdogTimer = null;
        }
        if (this.renderRafId) {
            cancelAnimationFrame(this.renderRafId);
            this.renderRafId = null;
        }
        this._closeDecoder();
        if (this.ws) {
            try { this.ws.close(); } catch (_) {}
            this.ws = null;
        }
        if (this.lastFrameSource) {
            try { this.lastFrameSource.close(); } catch (_) {}
            this.lastFrameSource = null;
        }
        this.pendingJpegBuffer = null;
        this.jpegDecoding = false;
    }
};
