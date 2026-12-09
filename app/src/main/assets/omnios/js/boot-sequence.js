/**
 * OmniOS Boot Choreography & Live Projection Resolution Stage Controller
 *
 * - Preserves the text-free OLED standby ring and geometric horizon sweep boot sequence.
 * - Refines the desktop reveal fade-in using GPU-composited opacity + transform only.
 * - Manages live projection resolution presets (Auto, 720p, 900p, 1080p, 1440p, 4K) so
 *   720p/1080p TVs and 4K monitors alike receive crisp, unclipped, aspect-preserved scaling.
 */
window.OmniOS = window.OmniOS || {};

(function (OmniOS) {
  'use strict';

  const RESOLUTION_PRESETS = {
    auto:    { id: 'auto',  label: 'Auto',  width: 0,    height: 0,    streamMaxW: 1600, streamMaxH: 960  },
    '720p':  { id: '720p',  label: '720p',  width: 1280, height: 720,  streamMaxW: 1280, streamMaxH: 720  },
    '900p':  { id: '900p',  label: '900p',  width: 1600, height: 900,  streamMaxW: 1440, streamMaxH: 810  },
    '1080p': { id: '1080p', label: '1080p', width: 1920, height: 1080, streamMaxW: 1600, streamMaxH: 900  },
    '1440p': { id: '1440p', label: '1440p', width: 2560, height: 1440, streamMaxW: 1920, streamMaxH: 1080 },
    '4k':    { id: '4k',    label: '4K',    width: 3840, height: 2160, streamMaxW: 1920, streamMaxH: 1080 }
  };

  OmniOS.ResolutionStage = {
    PRESETS: RESOLUTION_PRESETS,
    activePresetId: 'auto',
    scale: 1,
    offsetX: 0,
    offsetY: 0,
    logicalWidth: window.innerWidth || 1280,
    logicalHeight: window.innerHeight || 720,
    _initialized: false,
    _resizeRaf: null,

    init() {
      if (this._initialized) return;
      this._initialized = true;

      const params = new URLSearchParams(window.location.search);
      const urlRes = (params.get('res') || '').trim().toLowerCase();
      if (urlRes && RESOLUTION_PRESETS[urlRes]) {
        this.activePresetId = urlRes;
      }

      window.addEventListener('resize', () => {
        if (this._resizeRaf) cancelAnimationFrame(this._resizeRaf);
        this._resizeRaf = requestAnimationFrame(() => {
          this._resizeRaf = null;
          this._applyLayout();
        });
      });

      this._applyLayout();
    },

    getPreset(id) {
      const key = String(id || this.activePresetId || 'auto').trim().toLowerCase();
      return RESOLUTION_PRESETS[key] || RESOLUTION_PRESETS.auto;
    },

    getCurrentPreset() {
      return this.getPreset(this.activePresetId);
    },

    getLogicalSize() {
      return {
        width: this.logicalWidth,
        height: this.logicalHeight
      };
    },

    getScale() {
      return this.scale || 1;
    },

    /**
     * Converts raw physical browser client coordinates (clientX, clientY)
     * into logical OmniOS desktop stage pixels.
     */
    clientToStage(clientX, clientY) {
      if (this.activePresetId === 'auto' || Math.abs(this.scale - 1) < 0.001) {
        return { x: clientX, y: clientY };
      }
      const x = (clientX - this.offsetX) / this.scale;
      const y = (clientY - this.offsetY) / this.scale;
      return {
        x: Math.max(0, Math.min(this.logicalWidth, x)),
        y: Math.max(0, Math.min(this.logicalHeight, y))
      };
    },

    stageToClient(stageX, stageY) {
      if (this.activePresetId === 'auto' || Math.abs(this.scale - 1) < 0.001) {
        return { x: stageX, y: stageY };
      }
      return {
        x: this.offsetX + stageX * this.scale,
        y: this.offsetY + stageY * this.scale
      };
    },

    applyResolutionPreset(presetOrId, options = {}) {
      const id = typeof presetOrId === 'string'
        ? presetOrId.trim().toLowerCase()
        : String(presetOrId?.id || 'auto').trim().toLowerCase();
      const preset = RESOLUTION_PRESETS[id] || RESOLUTION_PRESETS.auto;
      const changed = this.activePresetId !== preset.id;
      this.activePresetId = preset.id;
      this._applyLayout();

      if (changed || options.forceNotify) {
        window.dispatchEvent(new CustomEvent('omnios:resolution-changed', {
          detail: {
            preset,
            logicalWidth: this.logicalWidth,
            logicalHeight: this.logicalHeight,
            scale: this.scale
          }
        }));
      }
      return preset;
    },

    _applyLayout() {
      const preset = this.getCurrentPreset();
      const vw = Math.max(320, window.innerWidth || 1280);
      const vh = Math.max(240, window.innerHeight || 720);
      const root = document.documentElement;
      const body = document.body;
      if (!body) return;

      if (preset.id === 'auto' || preset.width <= 0 || preset.height <= 0) {
        this.logicalWidth = vw;
        this.logicalHeight = vh;
        this.scale = 1;
        this.offsetX = 0;
        this.offsetY = 0;

        body.classList.remove('omnios-fixed-resolution');
        body.style.width = '';
        body.style.height = '';
        body.style.transform = '';
        body.style.left = '';
        body.style.top = '';
        root.setAttribute('data-projection-res', 'auto');
        root.style.setProperty('--omnios-stage-scale', '1');
        root.style.setProperty('--omnios-stage-w', `${vw}px`);
        root.style.setProperty('--omnios-stage-h', `${vh}px`);
        return;
      }

      const targetW = preset.width;
      const targetH = preset.height;
      const fitScale = Math.min(vw / targetW, vh / targetH);
      const renderedW = targetW * fitScale;
      const renderedH = targetH * fitScale;

      this.logicalWidth = targetW;
      this.logicalHeight = targetH;
      this.scale = fitScale;
      this.offsetX = (vw - renderedW) / 2;
      this.offsetY = (vh - renderedH) / 2;

      body.classList.add('omnios-fixed-resolution');
      body.style.width = `${targetW}px`;
      body.style.height = `${targetH}px`;
      body.style.left = `${this.offsetX.toFixed(2)}px`;
      body.style.top = `${this.offsetY.toFixed(2)}px`;
      body.style.transform = `scale(${fitScale.toFixed(5)})`;

      root.setAttribute('data-projection-res', preset.id);
      root.style.setProperty('--omnios-stage-scale', fitScale.toFixed(5));
      root.style.setProperty('--omnios-stage-w', `${targetW}px`);
      root.style.setProperty('--omnios-stage-h', `${targetH}px`);
    }
  };

  // ==========================================================================
  // REFINED TEXT-FREE BOOT SEQUENCE CONTROLLER (Smooth GPU Fade-In Choreography)
  // ==========================================================================
  OmniOS.BootController = {
    isBuiltInPreview: false,
    isMiniAppHost: false,
    bootCompleted: false,
    bootAnimating: false,

    init() {
      OmniOS.ResolutionStage.init();

      const params = new URLSearchParams(window.location.search);
      const mode = (params.get('mode') || '').toLowerCase();
      this.isBuiltInPreview = mode === 'builtin_screen';
      this.isMiniAppHost = mode === 'miniapp_host';
      const stage = document.getElementById('omnios-boot-stage');
      if (!stage) return;

      if (this.isBuiltInPreview || this.isMiniAppHost) {
        this.bootCompleted = true;
        document.body.classList.remove('omnios-preboot', 'omnios-boot-revealing');
        stage.classList.add('hidden');
        stage.style.display = 'none';
        return;
      }

      document.body.classList.add('omnios-preboot');
      document.body.classList.remove('omnios-boot-revealing', 'omnios-boot-ready');
      stage.classList.remove('hidden', 'dissolving');
      stage.style.display = 'flex';

      const pWait = document.getElementById('boot-phase-waiting');
      const pDex = document.getElementById('boot-phase-dex');
      if (pWait) { pWait.classList.remove('hidden'); pWait.style.display = 'flex'; }
      if (pDex) { pDex.classList.add('hidden'); pDex.style.display = 'none'; }

      if (!stage.dataset.omniBootBound) {
        stage.dataset.omniBootBound = '1';
        stage.addEventListener('pointerdown', () => {
          if (!this.bootCompleted && !this.bootAnimating) {
            this.triggerBootActivation();
          }
        });
      }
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
        document.body.classList.remove('omnios-preboot', 'omnios-boot-revealing');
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

      // Keep the existing text-free geometric horizon light sweep
      [auraEl, beamEl, geoEl].forEach((el) => {
        if (!el) return;
        el.classList.remove('animate');
        void el.offsetWidth;
        el.classList.add('animate');
      });

      // Refined GPU-composited desktop fade-in choreography:
      // 1) Start revealing desktop layers smoothly behind the dissolving stage
      // 2) Cross-fade OLED curtain out while wallpaper settles (1.03 -> 1.0) and chrome glides in
      setTimeout(() => {
        requestAnimationFrame(() => {
          document.body.classList.add('omnios-boot-revealing', 'omnios-boot-ready');
          document.body.classList.remove('omnios-preboot');
          stage.classList.add('dissolving');

          setTimeout(() => {
            stage.classList.add('hidden');
            stage.style.display = 'none';
            this.bootCompleted = true;
            this.bootAnimating = false;
            setTimeout(() => {
              document.body.classList.remove('omnios-boot-revealing', 'omnios-boot-ready');
            }, 720);
          }, 640);
        });
      }, 1360);
    }
  };
})(window.OmniOS);
