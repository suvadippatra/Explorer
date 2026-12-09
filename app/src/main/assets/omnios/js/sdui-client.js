/**
 * OmniOS - Server-Driven UI (SDUI) Client Engine
 * Lightweight rendering client: all application governance, window authority,
 * file sandboxing, and SyncPlay clocks execute strictly on the Android Host.
 */

window.OmniOS = window.OmniOS || {};

(function (OmniOS) {
  'use strict';

  const OMNIOS_APP_CATALOG = [
    { id: 'host_connect', name: 'Host Connect', desktop: true },
    { id: 'files', name: 'File Manager', desktop: true },
    { id: 'office_viewer', name: 'Office & Slides', desktop: true },
    { id: 'browser', name: 'Web Browser', desktop: true },
    { id: 'markdown_studio', name: 'Markdown Studio', desktop: true },
    { id: 'code_studio', name: 'Code Studio', desktop: true },
    { id: 'table_studio', name: 'Table Studio', desktop: true },
    { id: 'photo_studio', name: 'Photo Studio', desktop: true },
    { id: 'file_converter', name: 'File Converter', desktop: true },
    { id: 'syncplay', name: 'SyncPlay', desktop: true },
    { id: 'video', name: 'Video Player', desktop: false },
    { id: 'music', name: 'Music', desktop: false },
    { id: 'pdf', name: 'PDF Reader', desktop: true },
    { id: 'terminal', name: 'Terminal', desktop: false },
    { id: 'sysmon', name: 'System Monitor', desktop: true },
    { id: 'settings', name: 'Settings', desktop: true }
  ];

  class SDUIClient {
    constructor() {
      this.ws = null;
      this.connected = false;
      this.reconnectAttempts = 0;
      this.maxReconnectDelay = 5000;
      this.heartbeatTimer = null;
      this.lastRtt = 0;
      this.syncPlaySockets = new Map();

      this.serverState = {
        windows: {},
        activeApp: null,
        notifications: [],
        quickPanel: { wifi: true, bluetooth: true, volume: 80, brightness: 100, darkMode: true },
        adminConfig: {
          touchInputEnabled: true,
          allowedApps: OMNIOS_APP_CATALOG.map(a => a.id),
          settingsVisibility: { appearance: true, animation: true, sound: true, storage: true, host: true },
          theme: 'dex',
          audioRoute: 'receiver',
          brightness: 100,
          darkMode: true,
          animationDuration: 300,
          textScalePercent: 100,
          uiDensityPercent: 100,
          cursorSpeedPercent: 100,
          fullStorageAccessEnabled: true,
          showDesktopIcons: false,
          nightLightEnabled: false
        },
        systemStats: { cpu: 12, ram: '2.4 / 8.0 GB', temp: 35, battery: 95 },
        syncPlay: null
      };

      this.touchController = null;
      this.dom = {
        desktop: null,
        windowContainer: null,
        dock: null,
        topbar: null,
        quickPanel: null,
        notificationCenter: null,
        disconnectBarrier: null,
        rttBadge: null
      };

      this.windowDragState = null;
      this.recentGeometryLocks = new Map();
      this.desktopLayoutMode = localStorage.getItem('omnios_layout_mode') || 'float';
      this._dockHideTimer = null;
      this._snapPopoverHideTimer = null;
      this._viewportResizeTimer = null;
    }

    init() {
      this.cacheDom();
      this.detectEnvironment();
      document.documentElement.setAttribute('data-layout-mode', this.desktopLayoutMode);
      this.initTouch();
      this.initEventListeners();
      this.updateTopbarLogo();
      this.applyBrightness(this.serverState.quickPanel.brightness || 100);
      this.applyDarkMode(this.serverState.quickPanel.darkMode !== false);
      OmniOS.ResolutionStage?.init?.();
      OmniOS.OSMultitasking?.init?.(this);
      this.connect();
    }

    detectEnvironment() {
      const params = new URLSearchParams(window.location.search);
      const modeParam = (params.get('mode') || '').toLowerCase();
      this.isMiniAppHostMode = modeParam === 'miniapp_host';
      this.miniAppHostTarget = params.get('app') || '';
      this.miniAppHostData = {};
      if (params.get('filePath')) this.miniAppHostData.filePath = params.get('filePath');
      if (params.get('fileName')) this.miniAppHostData.fileName = params.get('fileName');
      if (params.get('dir')) this.miniAppHostData.dir = params.get('dir');
      if (params.get('url')) this.miniAppHostData.url = params.get('url');

      const isReceiver = ['receiver', 'app_receiver', 'builtin_screen', 'wired_display'].includes(modeParam) ||
                         params.get('receiver') === 'true' ||
                         params.get('cast') === 'true' ||
                         window.AndroidReceiverBridge !== undefined ||
                         window.matchMedia('(display-mode: standalone)').matches;

      if (isReceiver) {
        document.body.classList.add('receiver-mode');
      }

      if (this.isMiniAppHostMode) {
        document.body.classList.add('miniapp-host-mode');
      }

      document.addEventListener('fullscreenchange', () => {
        document.body.classList.toggle('fullscreen-active', Boolean(document.fullscreenElement));
      });
    }

    updateTopbarLogo() {
      const trigger = document.getElementById('os-menu-trigger');
      if (trigger && OmniOS.icons && typeof OmniOS.icons.getSystemLogo === 'function') {
        const theme = this.serverState.adminConfig.theme || 'dex';
        trigger.innerHTML = OmniOS.icons.getSystemLogo(theme, 16);
      }
      this.applyWallpaper(this.serverState.adminConfig.theme || 'dex');
    }

    applyWallpaper(theme) {
      const img = this.dom.wallpaperImg || document.getElementById('wallpaper-img');
      if (!img) return;
      const valid = ['dex', 'macos', 'windows', 'linux'].includes(theme) ? theme : 'dex';
      const targetSrc = `assets/wallpapers/${valid}.jpg`;
      if (img.getAttribute('src') !== targetSrc) {
        img.classList.add('swapping');
        setTimeout(() => {
          img.setAttribute('src', targetSrc);
          img.onload = () => img.classList.remove('swapping');
          setTimeout(() => img.classList.remove('swapping'), 250);
        }, 120);
      }
    }

    applyBrightness(val) {
      const b = Math.max(15, Math.min(100, val || 100));
      this.serverState.quickPanel.brightness = b;
      document.documentElement.style.setProperty('--display-brightness', b);
    }

    applyDarkMode(enabled) {
      const isDark = Boolean(enabled);
      this.serverState.quickPanel.darkMode = isDark;
      document.documentElement.setAttribute('data-mode', isDark ? 'dark' : 'light');
      document.body.classList.toggle('dark-mode', isDark);
      document.body.classList.toggle('light-mode', !isDark);
    }

    cacheDom() {
      this.dom.desktop = document.getElementById('desktop');
      this.dom.windowContainer = document.getElementById('window-container');
      this.dom.dock = document.getElementById('dock');
      this.dom.dockApps = document.getElementById('dock-apps');
      this.dom.topbar = document.getElementById('topbar');
      this.dom.quickPanel = document.getElementById('quick-panel');
      this.dom.notificationCenter = document.getElementById('notification-center');
      this.dom.disconnectBarrier = document.getElementById('omnios-disconnect-barrier');
      this.dom.rttBadge = document.getElementById('rtt-status-badge');
      this.dom.tbRttBadge = document.getElementById('tb-rtt-badge');
      this.dom.wallpaperImg = document.getElementById('wallpaper-img');
      this.dom.launcherOverlay = document.getElementById('launcher-overlay');
      this.dom.launcherGrid = document.getElementById('launcher-grid');
    }

    initTouch() {
      if (OmniOS.TouchController) {
        this.touchController = new OmniOS.TouchController();
        this.touchController.init(document.getElementById('omnios-touch-plane'), (data) => {
          this.sendRaw(data);
        });
      }
    }

    initEventListeners() {
      window.addEventListener('pointermove', (e) => {
        this.handleWindowPointerMove(e);
        this.onCursorEdgeCheck(e.clientX, e.clientY);
      }, { passive: true });
      window.addEventListener('pointerup', (e) => this.handleWindowPointerUp(e));
      window.addEventListener('pointercancel', (e) => this.handleWindowPointerUp(e));
      window.addEventListener('blur', () => this.handleWindowPointerUp());
      window.addEventListener('resize', () => {
        clearTimeout(this._viewportResizeTimer);
        this._viewportResizeTimer = setTimeout(() => {
          if (this.desktopLayoutMode === 'tile') {
            this.applyAutoTileLayout();
          } else {
            for (const [winId, win] of Object.entries(this.serverState.windows)) {
              if (win.isMaximized) this.patchWindowDom(winId, win);
            }
          }
          this.updateDockAutoHide();
        }, 120);
      });
      this.startClock();

      const toggleFullscreen = () => {
        if (!document.fullscreenElement) {
          document.documentElement.requestFullscreen?.().catch(() => {});
        } else {
          document.exitFullscreen?.().catch(() => {});
        }
      };

      document.getElementById('quick-panel-trigger')?.addEventListener('click', (e) => {
        e.stopPropagation();
        this.toggleQuickPanel();
      });
      document.getElementById('tb-quick-panel-trigger')?.addEventListener('click', (e) => {
        e.stopPropagation();
        this.toggleQuickPanel();
      });

      document.getElementById('notif-center-trigger')?.addEventListener('click', (e) => {
        e.stopPropagation();
        this.toggleNotificationCenter();
      });
      document.getElementById('tb-notif-trigger')?.addEventListener('click', (e) => {
        e.stopPropagation();
        this.toggleNotificationCenter();
      });
      document.getElementById('tb-clock-btn')?.addEventListener('click', (e) => {
        e.stopPropagation();
        this.toggleNotificationCenter();
      });
      document.getElementById('topbar-clock-center')?.addEventListener('click', (e) => {
        e.stopPropagation();
        this.toggleNotificationCenter();
      });

      document.getElementById('topbar-fullscreen-btn')?.addEventListener('click', toggleFullscreen);
      document.getElementById('tb-fullscreen-btn')?.addEventListener('click', toggleFullscreen);

      document.getElementById('tb-search-btn')?.addEventListener('click', (e) => {
        e.stopPropagation();
        OmniOS.DesktopExtras?.hideContextMenu?.();
        if (OmniOS.OSMultitasking?.openSpotlight) {
          this.closePopups();
          OmniOS.OSMultitasking.openSpotlight();
        } else {
          this.toggleLauncher();
          setTimeout(() => document.getElementById('launcher-search-input')?.focus?.(), 60);
        }
      });
      document.getElementById('tb-launcher-btn')?.addEventListener('click', (e) => {
        e.stopPropagation();
        OmniOS.DesktopExtras?.hideContextMenu?.();
        this.toggleLauncher();
      });
      document.getElementById('os-menu-trigger')?.addEventListener('click', (e) => {
        e.stopPropagation();
        OmniOS.DesktopExtras?.hideContextMenu?.();
        this.toggleLauncher();
      });
      document.getElementById('launcher-close-btn')?.addEventListener('click', () => this.closePopups());
      this.dom.launcherOverlay?.addEventListener('click', (e) => {
        if (e.target === this.dom.launcherOverlay) this.closePopups();
      });

      const launcherSearch = document.getElementById('launcher-search-input');
      launcherSearch?.addEventListener('input', () => {
        this.filterLauncherTiles(launcherSearch.value);
      });
      launcherSearch?.addEventListener('keydown', (e) => {
        if (e.key === 'Enter') {
          const q = launcherSearch.value.trim();
          if (!q) return;
          const firstTile = this.dom.launcherGrid?.querySelector('.launcher-app-tile:not(.hidden)');
          if (firstTile) {
            firstTile.click();
          } else {
            this.closePopups();
            this.openApp('browser', { url: `#search ${q}` });
          }
        }
      });

      // DeX navigation bar buttons
      document.getElementById('dex-nav-home')?.addEventListener('click', (e) => {
        e.stopPropagation();
        this.closePopups();
        for (const [winId, win] of Object.entries(this.serverState.windows)) {
          if (!win.isMinimized) {
            this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'minimize', winId });
          }
        }
      });

      document.getElementById('dex-nav-back')?.addEventListener('click', (e) => {
        e.stopPropagation();
        const focused = Object.entries(this.serverState.windows).find(([, w]) => w.isFocused && !w.isMinimized)
          || Object.entries(this.serverState.windows).find(([, w]) => !w.isMinimized);
        if (focused) {
          this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'minimize', winId: focused[0] });
        }
      });

      document.getElementById('dex-nav-recents')?.addEventListener('click', (e) => {
        e.stopPropagation();
        const visible = Object.entries(this.serverState.windows);
        if (visible.length === 0) {
          this.toggleLauncher();
          return;
        }
        visible.forEach(([winId, win], idx) => {
          if (win.isMinimized) {
            this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'restore', winId });
          }
          const offset = idx * 34;
          this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, {
            action: 'move',
            winId,
            x: 48 + offset,
            y: 32 + offset
          });
        });
      });

      this.dom.desktop?.addEventListener('click', () => this.closePopups());

      // Global Physical / Remote Keyboard Shortcuts (Escape, F11, Alt+Tab, Alt+F4, Ctrl+L/T/W/R)
      window.addEventListener('keydown', (e) => {
        if (this.isMiniAppHostMode) return;
        const hfs = OmniOS.HostFullScreenStage;
        if (hfs && hfs.isOpen()) {
          if (e.key === 'Escape') {
            e.preventDefault();
            hfs.close();
            return;
          }
          const activeTag = document.activeElement?.tagName;
          if (activeTag !== 'INPUT' && activeTag !== 'TEXTAREA') {
            e.preventDefault();
            hfs.sendKey(e.key, e.ctrlKey, e.altKey, e.shiftKey, e.metaKey);
          }
          return;
        }
        if (e.key === 'Escape') {
          this.closePopups();
          OmniOS.DesktopExtras?.hideContextMenu?.();
          return;
        }
        if (e.key === 'F11') {
          e.preventDefault();
          const focusedId = this.activeWinId;
          if (focusedId) this.launchWindowHostFullScreen(focusedId);
          return;
        }
        if (e.altKey && e.key === 'Tab') {
          e.preventDefault();
          this.cycleFocusedWindow(e.shiftKey);
          return;
        }
        if (e.altKey && e.key === 'F4') {
          e.preventDefault();
          const focusedId = this.activeWinId;
          if (focusedId && this.serverState.windows[focusedId]?.closable !== false) {
            this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'close', winId: focusedId });
          }
        }
      });
    }

    cycleFocusedWindow(reverse = false) {
      const visible = Object.entries(this.serverState.windows || {})
        .filter(([, w]) => !w.isMinimized)
        .sort((a, b) => (a[1].zIndex || 0) - (b[1].zIndex || 0));
      if (visible.length < 2) return;
      const targetId = reverse ? visible[visible.length - 1][0] : visible[0][0];
      this.focusWindow(targetId);
    }

    launchWindowHostFullScreen(winId) {
      const win = this.serverState.windows[winId];
      if (!win || !OmniOS.HostFullScreenStage) {
        this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'maximize', winId });
        return;
      }
      const winEl = this.dom.windowContainer?.querySelector(`[data-win-id="${winId}"]`);
      if (win.appId === 'browser') {
        const activeUrl = winEl?.dataset?.activeBrowserUrl || win.appData?.url || 'https://www.google.com';
        const activeTitle = winEl?.dataset?.activeBrowserTitle || win.title || 'Web Browser';
        const liveUrl = (!activeUrl || activeUrl === 'about:home') ? 'https://www.google.com' : activeUrl;
        OmniOS.HostFullScreenStage.open(this, {
          mode: 'web',
          url: liveUrl,
          title: activeTitle,
          winId
        });
        return;
      }
      if (win.appId === 'pdf') {
        const filePath = win.appData?.filePath || winEl?.dataset?.pdfPath || '';
        if (filePath) {
          OmniOS.HostFullScreenStage.open(this, {
            mode: 'pdf',
            path: filePath,
            title: win.appData?.fileName || win.title || 'PDF Reader',
            winId
          });
          return;
        }
      }
      // Mini-App Full-Screen on Android Host (100vw x 100vh background WebView streaming)
      const port = window.location.port || '8080';
      const qs = new URLSearchParams();
      qs.set('mode', 'miniapp_host');
      qs.set('app', win.appId);
      const token = new URLSearchParams(window.location.search).get('token');
      if (token) qs.set('token', token);
      if (win.appData?.filePath) qs.set('filePath', win.appData.filePath);
      if (win.appData?.fileName) qs.set('fileName', win.appData.fileName);
      if (win.appData?.dir) qs.set('dir', win.appData.dir);
      const hostMiniAppUrl = `http://127.0.0.1:${port}/?${qs.toString()}`;
      OmniOS.HostFullScreenStage.open(this, {
        mode: 'miniapp',
        url: hostMiniAppUrl,
        title: win.title || win.appId,
        winId
      });
    }

    startClock() {
      const topClock = document.getElementById('topbar-clock');
      const topClockCenter = document.getElementById('topbar-clock-center');
      const tbTime = document.getElementById('tb-clock-time');
      const tbDate = document.getElementById('tb-clock-date');
      const ambMonth = document.getElementById('dex-amb-month');
      const ambDayNum = document.getElementById('dex-amb-daynum');
      const ambWeekday = document.getElementById('dex-amb-weekday');
      const update = () => {
        const now = new Date();
        const timeStr = now.toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
        const weekdayShort = now.toLocaleDateString([], { weekday: 'short' });
        const shortDate = `${weekdayShort}, ${now.getMonth() + 1}/${now.getDate()}`;
        const fullDateStr = now.toLocaleDateString([], { weekday: 'short', month: 'short', day: 'numeric' });
        if (topClock) topClock.textContent = timeStr;
        if (topClockCenter) topClockCenter.textContent = `${fullDateStr}  ${timeStr}`;
        if (tbTime) tbTime.textContent = timeStr;
        if (tbDate) tbDate.textContent = shortDate;
        if (ambMonth) ambMonth.textContent = now.toLocaleDateString([], { month: 'short' }).toUpperCase();
        if (ambDayNum) ambDayNum.textContent = String(now.getDate());
        if (ambWeekday) ambWeekday.textContent = weekdayShort;
      };
      update();
      setInterval(update, 1000);
    }

    /* ==========================================================================
       WebSocket Connection & Reconnection Management
       ========================================================================== */

    connect() {
      const params = new URLSearchParams(window.location.search);
      const token = params.get('token') || '';
      const deviceName = params.get('name') || '';
      const modeParam = params.get('mode') || '';
      const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
      const host = window.location.host || 'localhost:8080';
      const qs = new URLSearchParams();
      if (token) qs.set('token', token);
      if (deviceName) qs.set('name', deviceName);
      if (modeParam) qs.set('mode', modeParam);
      const querySuffix = qs.toString() ? `?${qs.toString()}` : '';
      const wsUrl = `${protocol}//${host}/ws/sdui${querySuffix}`;

      this.showDisconnectBarrier(true, 'Connecting to OmniOS Host...');

      try {
        if (this.reconnectTimer) {
          clearTimeout(this.reconnectTimer);
          this.reconnectTimer = null;
        }
        if (this.ws && (this.ws.readyState === WebSocket.OPEN || this.ws.readyState === WebSocket.CONNECTING)) {
          try { this.ws.onclose = null; this.ws.close(); } catch (_) {}
        }

        if (!this._lifecycleBound) {
          this._lifecycleBound = true;
          window.addEventListener('online', () => {
            if (!this.connected) {
              this.reconnectAttempts = 0;
              this.connect();
            }
          });
          document.addEventListener('visibilitychange', () => {
            if (document.visibilityState === 'visible' && !this.connected) {
              this.reconnectAttempts = 0;
              this.connect();
            }
          });
        }

        this.ws = new WebSocket(wsUrl);
        this.ws.binaryType = 'arraybuffer';

        this.ws.onopen = () => {
          this.connected = true;
          this.reconnectAttempts = 0;
          if (this.reconnectTimer) {
            clearTimeout(this.reconnectTimer);
            this.reconnectTimer = null;
          }
          this.startHeartbeat();
          this.send(OmniOSProtocol.OPCODES.SYNC_REQUEST, { clientTime: Date.now() });
        };

        this.ws.onmessage = (event) => {
          const msg = OmniOSProtocol.unpack(event.data);
          this.handleServerMessage(msg);
        };

        this.ws.onclose = () => this.handleDisconnect();
        this.ws.onerror = () => {
          try { this.ws.close(); } catch (_) {}
        };
      } catch (_) {
        this.handleDisconnect();
      }
    }

    handleDisconnect() {
      this.connected = false;
      this.stopHeartbeat();
      if (this.reconnectTimer) {
        clearTimeout(this.reconnectTimer);
        this.reconnectTimer = null;
      }
      const delay = Math.min(1000 * Math.pow(1.5, this.reconnectAttempts), this.maxReconnectDelay);
      this.showDisconnectBarrier(true, `Reconnecting to OmniOS Host in ${(delay / 1000).toFixed(1)}s...`);
      this.reconnectAttempts++;
      this.reconnectTimer = setTimeout(() => {
        this.reconnectTimer = null;
        if (!this.connected) this.connect();
      }, delay);
    }

    showDisconnectBarrier(show, message = 'Connection Lost') {
      if (!this.dom.disconnectBarrier) return;
      const statusText = document.getElementById('disconnect-status-text');
      if (statusText) statusText.textContent = message;

      if (show) {
        this.dom.disconnectBarrier.classList.remove('hidden');
        document.body.classList.add('server-disconnected');
      } else {
        this.dom.disconnectBarrier.classList.add('hidden');
        document.body.classList.remove('server-disconnected');
      }
    }

    startHeartbeat() {
      this.stopHeartbeat();
      this.heartbeatTimer = setInterval(() => {
        if (this.connected && this.ws && this.ws.readyState === WebSocket.OPEN) {
          this.send(OmniOSProtocol.OPCODES.HEARTBEAT, { ts: Date.now() });
        }
      }, 3000);
    }

    stopHeartbeat() {
      if (this.heartbeatTimer) {
        clearInterval(this.heartbeatTimer);
        this.heartbeatTimer = null;
      }
    }

    send(opcode, payload) {
      if (!this.connected || !this.ws || this.ws.readyState !== WebSocket.OPEN) return;
      this.ws.send(OmniOSProtocol.packJson(opcode, payload));
    }

    sendRaw(buffer) {
      if (!this.connected || !this.ws || this.ws.readyState !== WebSocket.OPEN) return;
      this.ws.send(buffer);
    }

    /* ==========================================================================
       Message Dispatcher & Differential Patch Reconciler
       ========================================================================== */

    handleServerMessage(msg) {
      if (!msg) return;

      switch (msg.op) {
        case OmniOSProtocol.OPCODES.FULL_SYNC:
          this.showDisconnectBarrier(false);
          this.applyFullSync(msg.state);
          break;

        case OmniOSProtocol.OPCODES.STATE_DELTA:
          this.applyStateDelta(msg.delta);
          break;

        case OmniOSProtocol.OPCODES.ADMIN_CONFIG:
          this.applyAdminConfig(msg.config);
          break;

        case OmniOSProtocol.OPCODES.DISCONNECT_BARRIER:
          this.showDisconnectBarrier(true, msg.message || 'Waiting for Host Approval...');
          break;

        case OmniOSProtocol.OPCODES.HEARTBEAT_ACK:
          this.lastRtt = Math.max(0, Date.now() - (msg.ts || Date.now()));
          this.updateRttBadge();
          break;

        case OmniOSProtocol.OPCODES.BOOT_ACTIVATE:
          OmniOS.BootController?.triggerBootActivation?.();
          break;

        case OmniOSProtocol.OPCODES.REMOTE_INPUT_EVENT:
          OmniOS.RemoteInputSynthesizer?.handleInput?.(this, msg.input);
          break;

        default:
          break;
      }
    }

    withAuth(url) {
      const params = new URLSearchParams(window.location.search);
      const token = params.get('token') || '';
      if (!token) return url;
      const sep = url.includes('?') ? '&' : '?';
      return `${url}${sep}token=${encodeURIComponent(token)}`;
    }

    openApp(appId, appData = {}) {
      this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'open', appId, appData });
    }

    launchApp(appId, appData = {}) {
      return this.openApp(appId, appData);
    }

    focusWindow(winId) {
      if (!winId) return;
      this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'focus', winId });
    }

    sendAdminCommand(payload) {
      this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, payload);
    }

    sendWindowAction(payload) {
      if (payload && payload.action === 'open_shared_file') {
        this.send(OmniOSProtocol.OPCODES.APP_ACTION, {
          winId: '',
          appId: 'files',
          action: 'open_shared_file',
          path: payload.path
        });
        return;
      }
      this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, payload);
    }

    get state() {
      return {
        windows: Object.values(this.serverState.windows || {})
      };
    }

    get adminConfig() {
      return this.serverState.adminConfig;
    }

    get activeWinId() {
      const focused = Object.entries(this.serverState.windows).find(([, w]) => w.isFocused && !w.isMinimized);
      return focused ? focused[0] : null;
    }

    set activeWinId(val) {
      if (val) this.focusWindow(val);
    }

    get dragContext() {
      return this.windowDragState;
    }

    get isDragging() {
      return Boolean(this.windowDragState && this.windowDragState.mode === 'move');
    }

    get isResizing() {
      return Boolean(this.windowDragState && this.windowDragState.mode === 'resize');
    }

    startWindowResize(e, winId, winEl, dir = 'se') {
      this.startWindowDrag(e, winId, winEl, 'resize', dir);
    }

    applyAdminConfigToDom() {
      this.applyAdminConfig(this.serverState.adminConfig);
    }

    renderDesktopIcons() {
      this.renderDesktopShortcuts();
    }

    updateRttBadge() {
      const quality = this.lastRtt < 25 ? 'optimal' : this.lastRtt < 70 ? 'good' : 'fair';
      if (this.dom.rttBadge) {
        this.dom.rttBadge.innerHTML = `<span class="rtt-dot ${quality}"></span><span>${this.lastRtt}ms</span>`;
      }
      if (this.dom.tbRttBadge) {
        this.dom.tbRttBadge.innerHTML = `<span class="rtt-dot ${quality}"></span><span>${this.lastRtt}ms</span>`;
      }
    }

    applyFullSync(state) {
      this.serverState = { ...this.serverState, ...state };
      if (state.adminConfig) {
        this.applyAdminConfig(state.adminConfig);
      }
      if (state.bootActivated !== undefined) {
        OmniOS.BootController?.syncBootState?.(Boolean(state.bootActivated));
      }
      if (this.isMiniAppHostMode && this.miniAppHostTarget) {
        let hostRoot = document.getElementById('miniapp-host-root');
        if (!hostRoot) {
          hostRoot = document.createElement('div');
          hostRoot.id = 'miniapp-host-root';
          document.body.appendChild(hostRoot);
          this.renderAppContent(this.miniAppHostTarget, 'host-mini-1', hostRoot, this.miniAppHostData || {});
        }
        return;
      }
      this.renderDock();
      this.renderLauncher();
      this.renderWindows();
      this.renderNotifications();
      if (Array.isArray(state.androidNotifications)) {
        OmniOS.OSMultitasking?.setAndroidNotifications?.(state.androidNotifications);
      }
      this.renderQuickPanel();
      this.renderDesktopShortcuts();
      this.updateSystemStatsTray();
    }

    applyStateDelta(delta) {
      if (!Array.isArray(delta)) return;
      let windowCountChanged = false;

      for (const patch of delta) {
        const { type, entity, id, data } = patch;
        if (entity === 'window') {
          if (type === 'add') {
            windowCountChanged = true;
          }
          if (type === 'add' || type === 'update') {
            this.serverState.windows[id] = { ...(this.serverState.windows[id] || {}), ...data };
            this.patchWindowDom(id, this.serverState.windows[id]);
          } else if (type === 'remove') {
            windowCountChanged = true;
            delete this.serverState.windows[id];
            this.removeWindowDom(id);
          }
        } else if (entity === 'notification') {
          if (type === 'add') {
            this.serverState.notifications.unshift(data);
            this.renderNotifications();
            this.showNotificationToast(data);
          } else if (type === 'remove') {
            this.serverState.notifications = this.serverState.notifications.filter(n => n.id !== id);
            this.renderNotifications();
          }
        } else if (entity === 'quickPanel') {
          this.serverState.quickPanel = { ...this.serverState.quickPanel, ...data };
          this.renderQuickPanel();
        } else if (entity === 'androidNotifications') {
          if ((type === 'replace' || type === 'sync') && Array.isArray(data)) {
            OmniOS.OSMultitasking?.setAndroidNotifications?.(data);
          }
        } else if (entity === 'androidNotification') {
          if (type === 'add' || type === 'update') {
            OmniOS.OSMultitasking?.pushAndroidNotification?.(data);
          } else if (type === 'remove') {
            OmniOS.OSMultitasking?.removeAndroidNotification?.(id || data?.key);
          } else if ((type === 'sync' || type === 'replace') && Array.isArray(data)) {
            OmniOS.OSMultitasking?.setAndroidNotifications?.(data);
          }
        } else if (entity === 'systemStats') {
          this.serverState.systemStats = { ...this.serverState.systemStats, ...data };
          this.updateSystemMonitorView();
          this.updateSystemStatsTray();
        }
      }

      if (windowCountChanged) {
        this.renderDock();
        if (this.desktopLayoutMode === 'tile') {
          setTimeout(() => this.applyAutoTileLayout(), 60);
        }
      } else {
        this.updateDockRunningIndicators();
      }
      this.updateDockAutoHide();
    }

    applyAdminConfig(config) {
      this.serverState.adminConfig = { ...this.serverState.adminConfig, ...config };

      if (this.touchController) {
        this.touchController.setTouchEnabled(this.serverState.adminConfig.touchInputEnabled);
      }

      if (config.customIcons && typeof config.customIcons === 'object') {
        for (const [id, svg] of Object.entries(config.customIcons)) {
          OmniOS.icons?.setCustomIcon?.(id, svg);
        }
      }

      if (this.serverState.adminConfig.theme) {
        const theme = this.serverState.adminConfig.theme;
        document.documentElement.setAttribute('data-os', theme);
        document.documentElement.setAttribute('data-theme', theme);
        document.body.setAttribute('data-theme', theme);
        this.updateTopbarLogo();
        this.applyWallpaper(theme);
      }

      if (this.serverState.adminConfig.animationDuration !== undefined) {
        document.documentElement.style.setProperty('--anim-duration', `${this.serverState.adminConfig.animationDuration}ms`);
        document.documentElement.style.setProperty('--os-anim-duration', `${this.serverState.adminConfig.animationDuration}ms`);
      }

      if (this.serverState.adminConfig.textScalePercent !== undefined) {
        const fontScale = Math.max(0.8, Math.min(1.6, (this.serverState.adminConfig.textScalePercent || 100) / 100));
        document.documentElement.style.setProperty('--omnios-font-scale', String(fontScale));
      }

      if (this.serverState.adminConfig.uiDensityPercent !== undefined) {
        const uiScale = Math.max(0.85, Math.min(1.5, (this.serverState.adminConfig.uiDensityPercent || 100) / 100));
        document.documentElement.style.setProperty('--omnios-ui-scale', String(uiScale));
      }

      if (this.serverState.adminConfig.projectionResolution !== undefined || config.resolutionPreset !== undefined) {
        const resVal = config.projectionResolution || config.resolutionPreset?.id || this.serverState.adminConfig.projectionResolution;
        OmniOS.ResolutionStage?.applyResolutionPreset?.(resVal);
        this.renderQuickPanel();
      }

      if (this.serverState.adminConfig.brightness !== undefined) {
        this.applyBrightness(this.serverState.adminConfig.brightness);
      }

      if (this.serverState.adminConfig.darkMode !== undefined) {
        this.applyDarkMode(this.serverState.adminConfig.darkMode);
      }

      const nightOverlay = document.getElementById('omnios-night-light-overlay');
      if (nightOverlay) {
        nightOverlay.style.display = this.serverState.adminConfig.nightLightEnabled ? 'block' : 'none';
      }

      document.body.classList.toggle('omnios-presentation-mode', Boolean(this.serverState.adminConfig.presentationModeEnabled));
      if (this.dom.desktopIcons) {
        this.dom.desktopIcons.style.opacity = this.serverState.adminConfig.presentationModeEnabled ? '0' : '1';
        this.dom.desktopIcons.style.pointerEvents = this.serverState.adminConfig.presentationModeEnabled ? 'none' : '';
      }

      this.renderDock();
      this.renderLauncher();
      this.renderDesktopShortcuts();
      this.patchOpenSettingsWindow();
      document.querySelectorAll('.fm-refresh').forEach(btn => {
        try { btn.click(); } catch (_) {}
      });
    }

    /* ==========================================================================
       Window Management & Differential DOM Patching
       ========================================================================== */

    renderWindows() {
      if (!this.dom.windowContainer) return;
      const currentWinIds = new Set(Object.keys(this.serverState.windows));

      this.dom.windowContainer.querySelectorAll('.os-window').forEach(el => {
        const winId = el.getAttribute('data-win-id');
        if (!currentWinIds.has(winId)) {
          this.cleanupWindowResources(winId);
          el.remove();
        }
      });

      for (const [winId, win] of Object.entries(this.serverState.windows)) {
        this.patchWindowDom(winId, win);
      }
    }

    getSafeWorkArea(options = {}) {
      const includeDockMargin = options.includeDockMargin !== false;
      const containerEl = this.dom.windowContainer || document.getElementById('desktop');
      const logical = OmniOS.ResolutionStage?.getLogicalSize?.() || { width: window.innerWidth || 1280, height: window.innerHeight || 720 };
      const width = Math.max(360, Math.round((containerEl && containerEl.offsetWidth) || logical.width));
      const fullHeight = Math.max(280, Math.round((containerEl && containerEl.offsetHeight) || logical.height));
      const theme = document.documentElement.getAttribute('data-os') || this.serverState?.adminConfig?.theme || 'macos';
      const layoutMode = this.desktopLayoutMode || 'float';

      let bottomReserved = 0;
      let dragBottomLimit = fullHeight;
      if (theme === 'dex') {
        // Anchored full-width OmniOS DeX bottom taskbar (48px)
        bottomReserved = 48;
        dragBottomLimit = Math.max(240, fullHeight - 48);
      } else if (layoutMode === 'classic' || theme === 'windows') {
        bottomReserved = 52;
        dragBottomLimit = Math.max(240, fullHeight - 52);
      } else if (theme === 'linux') {
        bottomReserved = 0;
        dragBottomLimit = fullHeight;
      } else {
        // Floating dock mode (macOS): default spawns / tiles stay clear of dock; maximized or dragged windows use full height while dock smart-hides
        bottomReserved = includeDockMargin ? 76 : 0;
        dragBottomLimit = fullHeight;
      }

      return {
        left: 0,
        top: 0,
        width,
        height: Math.max(240, fullHeight - bottomReserved),
        fullHeight,
        bottomReserved,
        dragBottomLimit
      };
    }

    patchWindowDom(winId, win) {
      if (!this.dom.windowContainer) return;
      let winEl = this.dom.windowContainer.querySelector(`[data-win-id="${winId}"]`);

      if (!winEl) {
        winEl = this.createWindowShell(winId, win);
        this.dom.windowContainer.appendChild(winEl);
      }

      const isActivelyDragging = Boolean(this.windowDragState && this.windowDragState.winId === winId);
      const lockExpiry = this.recentGeometryLocks?.get(winId) || 0;
      const isGeometryLocked = isActivelyDragging || Date.now() < lockExpiry;

      if (!isGeometryLocked) {
        const isSnapped = Boolean(win.snapZone);
        const area = this.getSafeWorkArea({ includeDockMargin: !win.isMaximized && !isSnapped });
        if (win.isMaximized) {
          winEl.style.left = `${area.left}px`;
          winEl.style.top = `${area.top}px`;
          winEl.style.width = `${area.width}px`;
          winEl.style.height = `${area.height}px`;
        } else {
          const padX = isSnapped ? 0 : (area.width > 520 ? 10 : 4);
          const padTop = isSnapped ? 0 : 8;
          const padBottom = isSnapped ? 0 : 8;
          const maxW = Math.max(300, area.width - padX * 2);
          const maxH = Math.max(220, area.height - padTop - padBottom);
          const clampedW = Math.min(Math.max(300, Number(win.width) || 820), maxW);
          const clampedH = Math.min(Math.max(220, Number(win.height) || 560), maxH);
          const rawX = Number.isFinite(Number(win.x)) ? Number(win.x) : 40;
          const rawY = Number.isFinite(Number(win.y)) ? Number(win.y) : 18;
          const clampedX = Math.max(padX, Math.min(rawX, Math.max(padX, area.width - clampedW - padX)));
          const clampedY = Math.max(padTop, Math.min(rawY, Math.max(padTop, area.height - clampedH - padBottom)));
          winEl.style.left = `${Math.round(clampedX)}px`;
          winEl.style.top = `${Math.round(clampedY)}px`;
          winEl.style.width = `${Math.round(clampedW)}px`;
          winEl.style.height = `${Math.round(clampedH)}px`;
        }
      }
      winEl.style.zIndex = win.zIndex || 10;

      const wasMinimized = winEl.classList.contains('minimized');
      const nowMinimized = Boolean(win.isMinimized);
      winEl.classList.toggle('minimized', nowMinimized);
      if (wasMinimized !== nowMinimized && typeof winEl.__omniOnVisibilityChange === 'function') {
        try { winEl.__omniOnVisibilityChange(!nowMinimized); } catch (_) {}
      }
      if (!isGeometryLocked) {
        winEl.classList.toggle('maximized', Boolean(win.isMaximized));
      }
      winEl.classList.toggle('focused', Boolean(win.isFocused));
      winEl.classList.toggle('active', Boolean(win.isFocused));

      if (win.isFocused) {
        const activeTitle = document.getElementById('active-app-title');
        if (activeTitle) activeTitle.textContent = win.title || 'OmniOS';
      }

      // Lock close button if host marked window non-closable (e.g., active SyncPlay)
      const closeBtn = winEl.querySelector('.ctrl-close');
      if (closeBtn) {
        const isClosable = win.closable !== false;
        closeBtn.style.display = isClosable ? '' : 'none';
        closeBtn.disabled = !isClosable;
      }

      const titleText = winEl.querySelector('.win-title');
      if (titleText && win.title) titleText.textContent = win.title;

      const bodyEl = winEl.querySelector('.win-body');
      if (bodyEl && (!bodyEl.hasChildNodes() || win.needsContentRefresh)) {
        this.renderAppContent(win.appId, winId, bodyEl, win.appData || {});
        win.needsContentRefresh = false;
      }
      if (OmniOS.Workspaces) {
        OmniOS.Workspaces.getWorkspaceForWindow(winId, win.appId);
        OmniOS.Workspaces.applyWorkspaceVisibility();
      }
      this.updateDockAutoHide?.();
    }

    createWindowShell(winId, win) {
      const el = document.createElement('div');
      el.className = 'os-window window';
      el.id = `win-${winId}`;
      el.setAttribute('data-win-id', winId);
      el.setAttribute('data-app-id', win.appId);
      const darkSurfaceApps = new Set(['browser', 'terminal', 'video', 'music', 'syncplay', 'camera', 'photo_studio', 'screen_mirror']);
      if (darkSurfaceApps.has(win.appId)) {
        el.setAttribute('data-win-theme', 'dark');
      }
      const isClosable = win.closable !== false;

      el.innerHTML = `
        <div class="win-header">
          <div class="win-title-group">
            <span class="win-app-icon">${this.getAppIconSvg(win.appId, 16)}</span>
            <span class="win-title">${this.escapeHtml(win.title || win.appId)}</span>
          </div>
          <div class="win-controls macos-traffic-lights">
            ${isClosable ? '' : '<span class="win-lock-pill">Host Locked</span>'}
            <button class="win-ctrl ctrl-pin" title="Pin Always on Top" style="font-size:11px;">📌</button>
            <button class="win-ctrl tl-dot ctrl-min" title="Minimize">&#x2212;</button>
            <button class="win-ctrl tl-dot ctrl-max" title="Maximize (Hover for Snap Layouts)">&#x2922;</button>
            <button class="win-ctrl tl-dot ctrl-close" title="Close" ${isClosable ? '' : 'style="display:none" disabled'}>&#x2715;</button>
          </div>
        </div>
        <div class="win-body"></div>
        <div class="resize-handle rh-n" data-dir="n"></div>
        <div class="resize-handle rh-s" data-dir="s"></div>
        <div class="resize-handle rh-e" data-dir="e"></div>
        <div class="resize-handle rh-w" data-dir="w"></div>
        <div class="resize-handle rh-ne" data-dir="ne"></div>
        <div class="resize-handle rh-nw" data-dir="nw"></div>
        <div class="resize-handle rh-se" data-dir="se"></div>
        <div class="resize-handle rh-sw" data-dir="sw"></div>
      `;

      el.addEventListener('pointerdown', (e) => {
        e.stopPropagation();
        this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'focus', winId });
      });

      el.querySelector('.ctrl-pin')?.addEventListener('click', (e) => {
        e.stopPropagation();
        const pinned = el.classList.toggle('pinned-top');
        const btn = el.querySelector('.ctrl-pin');
        if (btn) btn.style.opacity = pinned ? '1' : '0.65';
        if (pinned) el.style.zIndex = '9500';
      });

      el.querySelector('.ctrl-close')?.addEventListener('click', (e) => {
        e.stopPropagation();
        if (this.serverState.windows[winId]?.closable === false) return;
        this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'close', winId });
      });

      el.querySelector('.ctrl-min')?.addEventListener('click', (e) => {
        e.stopPropagation();
        this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'minimize', winId });
      });

      const maxBtn = el.querySelector('.ctrl-max');
      maxBtn?.addEventListener('click', (e) => {
        e.stopPropagation();
        this.hideSnapLayoutPopover?.();
        if (e.altKey) {
          this.launchWindowHostFullScreen(winId);
        } else {
          this.toggleWindowMaximizeLocal(winId);
        }
      });
      this.bindMaximizeHoverSnap?.(maxBtn, winId);

      const titlebar = el.querySelector('.win-header');
      titlebar?.addEventListener('dblclick', (e) => {
        if (e.target.closest('.win-ctrl')) return;
        this.toggleWindowMaximizeLocal(winId);
      });
      titlebar?.addEventListener('pointerdown', (e) => {
        if (e.button === 2) return;
        if (e.target.closest('.win-ctrl')) return;
        e.preventDefault();
        this.startWindowDrag(e, winId, el, 'move');
      });

      el.querySelectorAll('.resize-handle').forEach(handle => {
        handle.addEventListener('pointerdown', (e) => {
          if (e.button === 2) return;
          e.preventDefault();
          e.stopPropagation();
          const dir = handle.getAttribute('data-dir') || 'se';
          this.startWindowDrag(e, winId, el, 'resize', dir);
        });
      });

      return el;
    }

    toggleWindowMaximizeLocal(winId) {
      const winEl = this.dom.windowContainer?.querySelector(`[data-win-id="${winId}"]`);
      const winState = this.serverState.windows[winId];
      if (!winEl || !winState) {
        this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'maximize', winId });
        return;
      }
      const nextMax = !winEl.classList.contains('maximized');
      this.recentGeometryLocks.set(winId, Date.now() + 450);
      winEl.classList.add('snapping');
      setTimeout(() => winEl.classList.remove('snapping'), 240);

      if (nextMax) {
        const containerRect = (this.dom.windowContainer || document.body).getBoundingClientRect();
        const rect = winEl.getBoundingClientRect();
        winState.preSnapX = Math.round(rect.left - containerRect.left);
        winState.preSnapY = Math.round(rect.top - containerRect.top);
        winState.preSnapWidth = Math.round(rect.width);
        winState.preSnapHeight = Math.round(rect.height);

        const area = this.getSafeWorkArea({ includeDockMargin: false });
        winEl.classList.add('maximized');
        winEl.style.left = `${area.left}px`;
        winEl.style.top = `${area.top}px`;
        winEl.style.width = `${area.width}px`;
        winEl.style.height = `${area.height}px`;
        winState.isMaximized = true;
        winState.snapZone = 'maximize';
        winState.x = area.left;
        winState.y = area.top;
        winState.width = area.width;
        winState.height = area.height;
        this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, {
          action: 'snap',
          winId,
          zone: 'maximize',
          x: area.left,
          y: area.top,
          width: area.width,
          height: area.height
        });
      } else {
        const area = this.getSafeWorkArea({ includeDockMargin: true });
        const w = Math.min(Math.max(320, winState.preSnapWidth || 820), area.width - 20);
        const h = Math.min(Math.max(240, winState.preSnapHeight || 540), area.height - 20);
        const x = Math.max(10, Math.min(winState.preSnapX ?? Math.round((area.width - w) / 2), area.width - w - 10));
        const y = Math.max(10, Math.min(winState.preSnapY ?? Math.round((area.height - h) / 2), area.height - h - 10));
        winEl.classList.remove('maximized');
        winEl.style.left = `${x}px`;
        winEl.style.top = `${y}px`;
        winEl.style.width = `${w}px`;
        winEl.style.height = `${h}px`;
        winState.isMaximized = false;
        winState.snapZone = null;
        winState.x = x;
        winState.y = y;
        winState.width = w;
        winState.height = h;
        this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, {
          action: 'snap',
          winId,
          zone: 'unsnap',
          x,
          y,
          width: w,
          height: h
        });
      }
      this.updateDockAutoHide?.();
      window.dispatchEvent(new CustomEvent('omnios:window-resize-commit', { detail: { winId } }));
    }

    setDesktopLayoutMode(mode) {
      const normalized = ['float', 'tile', 'classic'].includes(mode) ? mode : 'float';
      this.desktopLayoutMode = normalized;
      try { localStorage.setItem('omnios_layout_mode', normalized); } catch (_) {}
      document.documentElement.setAttribute('data-layout-mode', normalized);

      if (normalized === 'tile') {
        this.applyAutoTileLayout();
      } else {
        for (const [winId, win] of Object.entries(this.serverState.windows || {})) {
          if (win && (win.isMaximized || win.snapZone)) {
            this.patchWindowDom(winId, win);
            window.dispatchEvent(new CustomEvent('omnios:window-resize-commit', { detail: { winId } }));
          }
        }
      }
      this.updateDockAutoHide();
      this.renderQuickPanel();
      OmniOS.ContinuumIsland?.showActivity?.(
        normalized === 'tile' ? 'Auto-Tile Layout' : normalized === 'classic' ? 'Classic Taskbar' : 'Studio Float',
        false,
        2000
      );
    }

    snapWindowToZone(winId, zone) {
      const winEl = this.dom.windowContainer?.querySelector(`[data-win-id="${winId}"]`);
      const winState = this.serverState.windows[winId];
      if (!winEl || !winState) return;

      if (zone === 'maximize') {
        if (!winEl.classList.contains('maximized')) {
          this.toggleWindowMaximizeLocal(winId);
        }
        return;
      }

      const area = this.getSafeWorkArea({ includeDockMargin: false });
      const halfW = Math.round(area.width / 2);
      const halfH = Math.round(area.height / 2);
      const zones = {
        left_half:    { x: 0,     y: 0,     width: halfW,              height: area.height },
        right_half:   { x: halfW, y: 0,     width: area.width - halfW, height: area.height },
        top_left:     { x: 0,     y: 0,     width: halfW,              height: halfH },
        top_right:    { x: halfW, y: 0,     width: area.width - halfW, height: halfH },
        bottom_left:  { x: 0,     y: halfH, width: halfW,              height: area.height - halfH },
        bottom_right: { x: halfW, y: halfH, width: area.width - halfW, height: area.height - halfH }
      };
      const target = zones[zone];
      if (!target) return;

      if (!winState.snapZone) {
        const containerRect = (this.dom.windowContainer || document.body).getBoundingClientRect();
        const rect = winEl.getBoundingClientRect();
        winState.preSnapX = Math.round(rect.left - containerRect.left);
        winState.preSnapY = Math.round(rect.top - containerRect.top);
        winState.preSnapWidth = Math.round(rect.width);
        winState.preSnapHeight = Math.round(rect.height);
      }

      this.recentGeometryLocks.set(winId, Date.now() + 450);
      winEl.classList.add('snapping');
      setTimeout(() => winEl.classList.remove('snapping'), 240);
      winEl.classList.remove('maximized');
      winEl.style.left = `${target.x}px`;
      winEl.style.top = `${target.y}px`;
      winEl.style.width = `${target.width}px`;
      winEl.style.height = `${target.height}px`;

      winState.x = target.x;
      winState.y = target.y;
      winState.width = target.width;
      winState.height = target.height;
      winState.isMaximized = false;
      winState.snapZone = zone;

      this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, {
        action: 'snap',
        winId,
        zone,
        x: target.x,
        y: target.y,
        width: target.width,
        height: target.height
      });
      this.updateDockAutoHide();
      window.dispatchEvent(new CustomEvent('omnios:window-resize-commit', { detail: { winId } }));
      if (zone === 'left_half' || zone === 'right_half') {
        OmniOS.OSMultitasking?.showSnapAssist?.(winId, zone);
      }
    }

    applyAutoTileLayout() {
      const activeWs = OmniOS.Workspaces?.activeWorkspace || 1;
      const openEntries = Object.entries(this.serverState.windows || {}).filter(([winId, w]) => {
        if (!w || w.isMinimized) return false;
        const winWs = OmniOS.Workspaces ? OmniOS.Workspaces.getWorkspaceForWindow(winId, w.appId) : 1;
        return winWs === activeWs;
      });
      if (openEntries.length === 0) return;

      const area = this.getSafeWorkArea({ includeDockMargin: true });
      const gap = 10;
      const innerW = Math.max(300, area.width - gap * 2);
      const innerH = Math.max(220, area.height - gap * 2);

      const rects = [];
      const count = openEntries.length;
      if (count === 1) {
        rects.push({ x: gap, y: gap, width: innerW, height: innerH });
      } else if (count === 2) {
        const halfW = Math.floor((innerW - gap) / 2);
        rects.push({ x: gap, y: gap, width: halfW, height: innerH });
        rects.push({ x: gap + halfW + gap, y: gap, width: innerW - halfW - gap, height: innerH });
      } else if (count === 3) {
        const masterW = Math.floor((innerW - gap) * 0.56);
        const stackW = innerW - masterW - gap;
        const halfH = Math.floor((innerH - gap) / 2);
        rects.push({ x: gap, y: gap, width: masterW, height: innerH });
        rects.push({ x: gap + masterW + gap, y: gap, width: stackW, height: halfH });
        rects.push({ x: gap + masterW + gap, y: gap + halfH + gap, width: stackW, height: innerH - halfH - gap });
      } else {
        const cols = 2;
        const rows = Math.ceil(count / cols);
        const cellW = Math.floor((innerW - gap * (cols - 1)) / cols);
        const cellH = Math.floor((innerH - gap * (rows - 1)) / rows);
        for (let i = 0; i < count; i++) {
          const col = i % cols;
          const row = Math.floor(i / cols);
          rects.push({
            x: gap + col * (cellW + gap),
            y: gap + row * (cellH + gap),
            width: cellW,
            height: cellH
          });
        }
      }

      openEntries.forEach(([winId, winState], idx) => {
        const r = rects[idx];
        const winEl = this.dom.windowContainer?.querySelector(`[data-win-id="${winId}"]`);
        if (!winEl || !r) return;
        this.recentGeometryLocks.set(winId, Date.now() + 500);
        winEl.classList.add('snapping');
        setTimeout(() => winEl.classList.remove('snapping'), 240);
        winEl.classList.remove('maximized');
        winEl.style.left = `${r.x}px`;
        winEl.style.top = `${r.y}px`;
        winEl.style.width = `${r.width}px`;
        winEl.style.height = `${r.height}px`;
        winState.x = r.x;
        winState.y = r.y;
        winState.width = r.width;
        winState.height = r.height;
        winState.isMaximized = false;
        winState.snapZone = null;
        this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, {
          action: 'resize',
          winId,
          x: r.x,
          y: r.y,
          width: r.width,
          height: r.height
        });
        window.dispatchEvent(new CustomEvent('omnios:window-resize-commit', { detail: { winId } }));
      });
      this.updateDockAutoHide();
    }

    updateDockAutoHide() {
      const dock = this.dom.dock || document.getElementById('dock');
      if (!dock) return;
      const theme = document.documentElement.getAttribute('data-os') || this.serverState?.adminConfig?.theme || 'dex';
      const layoutMode = this.desktopLayoutMode || 'float';
      const isFloatingDock = layoutMode !== 'classic' && theme === 'macos';
      if (!isFloatingDock) {
        dock.classList.remove('dock-autohidden', 'dock-revealed');
        return;
      }

      const dockZoneTop = window.innerHeight - 78;
      let shouldHide = false;
      const winEls = this.dom.windowContainer?.querySelectorAll('.os-window:not(.minimized):not(.workspace-hidden)') || [];
      for (const el of winEls) {
        if (el.classList.contains('maximized')) {
          shouldHide = true;
          break;
        }
        const rect = el.getBoundingClientRect();
        if (rect.height > 0 && rect.bottom > dockZoneTop) {
          shouldHide = true;
          break;
        }
      }

      dock.classList.toggle('dock-autohidden', shouldHide);
      if (!shouldHide) {
        dock.classList.remove('dock-revealed');
        clearTimeout(this._dockHideTimer);
      }
    }

    onCursorEdgeCheck(clientX, clientY) {
      const dock = this.dom.dock || document.getElementById('dock');
      if (!dock || !dock.classList.contains('dock-autohidden')) return;
      const vh = window.innerHeight || 720;
      const nearBottomEdge = clientY >= vh - 18;
      const dockRect = dock.getBoundingClientRect();
      const overDock = dock.classList.contains('dock-revealed') &&
        clientY >= dockRect.top - 10 &&
        clientX >= dockRect.left - 18 &&
        clientX <= dockRect.right + 18;

      if (nearBottomEdge || overDock) {
        clearTimeout(this._dockHideTimer);
        if (!dock.classList.contains('dock-revealed')) {
          dock.classList.add('dock-revealed');
        }
      } else if (dock.classList.contains('dock-revealed') && clientY < vh - 88) {
        if (!this._dockHideTimer) {
          this._dockHideTimer = setTimeout(() => {
            this._dockHideTimer = null;
            dock.classList.remove('dock-revealed');
          }, 260);
        }
      }
    }

    bindMaximizeHoverSnap(maxBtn, winId) {
      if (!maxBtn) return;
      maxBtn.setAttribute('data-snap-win-id', winId);
      maxBtn.addEventListener('pointerenter', () => {
        clearTimeout(this._snapPopoverHideTimer);
        this.showSnapLayoutPopover(maxBtn, winId);
      });
      maxBtn.addEventListener('pointerleave', () => {
        clearTimeout(this._snapPopoverHideTimer);
        this._snapPopoverHideTimer = setTimeout(() => this.hideSnapLayoutPopover(), 240);
      });
    }

    showSnapLayoutPopover(anchorEl, winId) {
      if (!anchorEl || !winId) return;
      let pop = document.getElementById('omnios-snap-layout-popover');
      if (!pop) {
        pop = document.createElement('div');
        pop.id = 'omnios-snap-layout-popover';
        pop.className = 'snap-layout-popover hidden';
        pop.addEventListener('pointerenter', () => clearTimeout(this._snapPopoverHideTimer));
        pop.addEventListener('pointerleave', () => {
          clearTimeout(this._snapPopoverHideTimer);
          this._snapPopoverHideTimer = setTimeout(() => this.hideSnapLayoutPopover(), 220);
        });
        document.body.appendChild(pop);
      }
      clearTimeout(this._snapPopoverHideTimer);

      pop.innerHTML = `
        <button class="snap-pop-btn" data-snap-act="left_half" title="Snap Left Half">
          <span class="snap-ico"><span class="snap-box half-l"></span></span>
          <span>Left</span>
        </button>
        <button class="snap-pop-btn" data-snap-act="right_half" title="Snap Right Half">
          <span class="snap-ico"><span class="snap-box half-r"></span></span>
          <span>Right</span>
        </button>
        <button class="snap-pop-btn" data-snap-act="maximize" title="Maximize Window">
          <span class="snap-ico"><span class="snap-box full"></span></span>
          <span>Max</span>
        </button>
        <button class="snap-pop-btn" data-snap-act="host_full" title="Host Full-Screen">
          <span class="snap-ico"><span class="snap-box host">⛶</span></span>
          <span>Host</span>
        </button>
      `;

      pop.querySelectorAll('.snap-pop-btn').forEach(btn => {
        btn.addEventListener('click', (e) => {
          e.stopPropagation();
          const act = btn.getAttribute('data-snap-act');
          this.hideSnapLayoutPopover();
          if (act === 'host_full') {
            this.launchWindowHostFullScreen(winId);
          } else if (act === 'maximize') {
            this.toggleWindowMaximizeLocal(winId);
          } else {
            this.snapWindowToZone(winId, act);
          }
        });
      });

      const rect = anchorEl.getBoundingClientRect();
      const headerRect = anchorEl.closest?.('.win-header')?.getBoundingClientRect();
      const isLeftAlignedCtrl = headerRect ? ((rect.left - headerRect.left) < headerRect.width * 0.4) : false;
      const popW = 224;
      const desiredLeft = isLeftAlignedCtrl ? (rect.left - 8) : (rect.right - popW + 12);
      const left = Math.max(8, Math.min(desiredLeft, window.innerWidth - popW - 8));
      const top = Math.min(rect.bottom + 8, window.innerHeight - 76);
      pop.style.left = `${Math.round(left)}px`;
      pop.style.top = `${Math.round(top)}px`;
      pop.classList.remove('hidden');
    }

    hideSnapLayoutPopover() {
      const pop = document.getElementById('omnios-snap-layout-popover');
      if (pop) pop.classList.add('hidden');
    }

    cleanupWindowResources(winId) {
      const spSocket = this.syncPlaySockets.get(winId);
      if (spSocket) {
        try { spSocket.close(); } catch (_) {}
        this.syncPlaySockets.delete(winId);
      }
      const el = this.dom.windowContainer?.querySelector(`[data-win-id="${winId}"]`);
      if (el && typeof el.__omniCleanup === 'function') {
        try { el.__omniCleanup(); } catch (_) {}
        el.__omniCleanup = null;
      }
    }

    removeWindowDom(winId) {
      this.cleanupWindowResources(winId);
      const el = this.dom.windowContainer?.querySelector(`[data-win-id="${winId}"]`);
      if (el) {
        el.classList.add('closing');
        setTimeout(() => {
          el.remove();
          this.updateDockAutoHide?.();
        }, 300);
      }
    }

    startWindowDrag(e, winId, winElOrMode, modeOrDir = 'move', dirArg = 'se') {
      let winEl = winElOrMode;
      let mode = modeOrDir;
      let dir = dirArg;

      if (typeof winElOrMode === 'string') {
        mode = winElOrMode;
        dir = modeOrDir || 'se';
        winEl = this.dom.windowContainer?.querySelector(`[data-win-id="${winId}"]`) || document.getElementById(`win-${winId}`);
      }
      if (!winEl) return;

      const winState = this.serverState.windows[winId];
      const workArea = this.getSafeWorkArea({ includeDockMargin: true });
      const isSnappedOrMaximized = winEl.classList.contains('maximized') || Boolean(winState && winState.snapZone);

      // For resize on maximized/snapped windows, unsnap smoothly while preserving visible frame
      if (mode === 'resize' && isSnappedOrMaximized) {
        const restoreW = Math.min(workArea.width - 20, Math.max(320, (winState && winState.preSnapWidth) || 780));
        const restoreH = Math.min(workArea.height - 20, Math.max(240, (winState && winState.preSnapHeight) || 520));
        const centeredX = Math.max(10, Math.min(workArea.width - restoreW - 10, winState?.preSnapX ?? 48));
        const centeredY = Math.max(10, Math.min(workArea.height - restoreH - 10, winState?.preSnapY ?? 24));
        winEl.classList.remove('maximized');
        winEl.style.width = `${restoreW}px`;
        winEl.style.height = `${restoreH}px`;
        winEl.style.left = `${centeredX}px`;
        winEl.style.top = `${centeredY}px`;
        if (winState) {
          winState.isMaximized = false;
          winState.snapZone = null;
        }
      }

      const containerEl = this.dom.windowContainer || winEl.offsetParent || document.body;
      const containerRect = containerEl.getBoundingClientRect();
      const rect = winEl.getBoundingClientRect();
      const stageScale = OmniOS.ResolutionStage?.getScale?.() || 1;
      const relX = Math.round((rect.left - containerRect.left) / stageScale);
      const relY = Math.round((rect.top - containerRect.top) / stageScale);
      const logicalW = Math.round(winEl.offsetWidth || (rect.width / stageScale));
      const logicalH = Math.round(winEl.offsetHeight || (rect.height / stageScale));
      const logicalContainerW = Math.max(320, Math.round(containerEl.offsetWidth || (containerRect.width / stageScale) || window.innerWidth));
      const logicalContainerH = Math.max(240, Math.round(containerEl.offsetHeight || (containerRect.height / stageScale) || window.innerHeight));

      if (e && e.target && typeof e.target.setPointerCapture === 'function' && typeof e.pointerId === 'number') {
        try { e.target.setPointerCapture(e.pointerId); } catch (_) {}
      }

      let resizeHud = null;
      if (mode === 'resize') {
        resizeHud = winEl.querySelector('.win-resize-hud');
        if (!resizeHud) {
          resizeHud = document.createElement('div');
          resizeHud.className = 'win-resize-hud';
          winEl.appendChild(resizeHud);
        }
        resizeHud.textContent = `${logicalW} × ${logicalH}`;
      }

      this.windowDragState = {
        winId,
        winEl,
        mode,
        dir: dir || 'se',
        stageScale,
        startX: e.clientX,
        startY: e.clientY,
        lastClientX: e.clientX,
        lastClientY: e.clientY,
        initialX: relX,
        initialY: relY,
        initialW: logicalW,
        initialH: logicalH,
        currentX: relX,
        currentY: relY,
        currentW: logicalW,
        currentH: logicalH,
        containerW: logicalContainerW,
        containerH: logicalContainerH,
        dragBottomLimit: workArea.dragBottomLimit,
        containerLeft: containerRect.left,
        containerTop: containerRect.top,
        pendingPullUnmaximize: mode === 'move' && isSnappedOrMaximized,
        resizeHud,
        snapTarget: null,
        rafId: 0
      };
      winEl.style.transform = '';
      winEl.style.willChange = mode === 'move' ? 'transform' : 'transform, width, height';
      winEl.classList.add('dragging');
      if (mode === 'resize') winEl.classList.add('resizing');
      document.body.classList.add('omnios-window-dragging');
      if (mode === 'resize') document.body.classList.add('omnios-window-resizing');
    }

    handleWindowPointerMove(e) {
      if (!this.windowDragState) return;
      const s = this.windowDragState;
      s.lastClientX = e.clientX;
      s.lastClientY = e.clientY;
      // When invoked from an already rAF-scheduled virtual cursor frame, apply immediately (eliminates double-rAF lag)
      if (e._inRaf) {
        if (s.rafId) {
          cancelAnimationFrame(s.rafId);
          s.rafId = 0;
        }
        this.applyWindowDragFrame(s);
        return;
      }
      if (!s.rafId) {
        s.rafId = requestAnimationFrame(() => {
          if (this.windowDragState !== s) return;
          s.rafId = 0;
          this.applyWindowDragFrame(s);
        });
      }
    }

    applyWindowDragFrame(s) {
      const scale = s.stageScale || OmniOS.ResolutionStage?.getScale?.() || 1;
      const dx = (s.lastClientX - s.startX) / scale;
      const dy = (s.lastClientY - s.startY) / scale;
      const minTop = 0;

      if (s.mode === 'move') {
        if (s.pendingPullUnmaximize) {
          if (Math.hypot(dx, dy) < 6) return;
          s.pendingPullUnmaximize = false;
          const winState = this.serverState.windows[s.winId];
          const area = this.getSafeWorkArea({ includeDockMargin: true });
          const restoreW = Math.min(area.width - 20, Math.max(320, (winState && winState.preSnapWidth) || 780));
          const restoreH = Math.min(area.height - 20, Math.max(240, (winState && winState.preSnapHeight) || 520));
          const relPointerX = (s.lastClientX - s.containerLeft) / scale;
          const relPointerY = (s.lastClientY - s.containerTop) / scale;
          const centeredX = Math.max(0, Math.min(s.containerW - restoreW, Math.round(relPointerX - restoreW / 2)));
          const centeredY = Math.max(0, Math.min(s.dragBottomLimit - 44, Math.round(relPointerY - 18)));
          s.winEl.classList.remove('maximized');
          s.winEl.style.transform = '';
          s.winEl.style.width = `${restoreW}px`;
          s.winEl.style.height = `${restoreH}px`;
          s.winEl.style.left = `${centeredX}px`;
          s.winEl.style.top = `${centeredY}px`;
          s.initialX = centeredX;
          s.initialY = centeredY;
          s.initialW = restoreW;
          s.initialH = restoreH;
          s.currentX = centeredX;
          s.currentY = centeredY;
          s.currentW = restoreW;
          s.currentH = restoreH;
          s.startX = s.lastClientX;
          s.startY = s.lastClientY;
          if (winState) {
            winState.isMaximized = false;
            winState.snapZone = null;
          }
          return;
        }
        const minX = -Math.round(s.initialW * 0.55);
        const maxX = Math.max(40, s.containerW - 96);
        const maxY = Math.max(minTop, s.dragBottomLimit - 42);
        const newX = Math.round(Math.max(minX, Math.min(maxX, s.initialX + dx)));
        const newY = Math.round(Math.max(minTop, Math.min(maxY, s.initialY + dy)));
        if (newX !== s.currentX || newY !== s.currentY) {
          s.currentX = newX;
          s.currentY = newY;
          // Pure GPU-composited translation (zero layout reflow during drag)
          s.winEl.style.transform = `translate3d(${newX - s.initialX}px, ${newY - s.initialY}px, 0)`;
        }

        if (OmniOS.SnapHelper) {
          const nextSnap = OmniOS.SnapHelper.computeSnapTarget(s.lastClientX, s.lastClientY, this.serverState.adminConfig.theme);
          if ((nextSnap?.zone || null) !== (s.snapTarget?.zone || null)) {
            s.snapTarget = nextSnap;
            OmniOS.SnapHelper.updateSnapOverlay(nextSnap);
          } else {
            s.snapTarget = nextSnap;
          }
        }
      } else if (s.mode === 'resize') {
        const dir = s.dir || 'se';
        const minW = 300;
        const minH = 220;
        let newX = s.initialX;
        let newY = s.initialY;
        let newW = s.initialW;
        let newH = s.initialH;

        if (dir.includes('e')) {
          const maxW = Math.max(minW, s.containerW - s.initialX);
          newW = Math.max(minW, Math.min(maxW, s.initialW + dx));
        }
        if (dir.includes('s')) {
          const maxH = Math.max(minH, s.dragBottomLimit - s.initialY);
          newH = Math.max(minH, Math.min(maxH, s.initialH + dy));
        }
        if (dir.includes('w')) {
          const maxLeft = s.initialX + s.initialW - minW;
          const clampedX = Math.max(0, Math.min(maxLeft, s.initialX + dx));
          newW = Math.max(minW, (s.initialX + s.initialW) - clampedX);
          newX = clampedX;
        }
        if (dir.includes('n')) {
          const maxTop = s.initialY + s.initialH - minH;
          const clampedY = Math.max(minTop, Math.min(maxTop, s.initialY + dy));
          newH = Math.max(minH, (s.initialY + s.initialH) - clampedY);
          newY = clampedY;
        }

        const rx = Math.round(newX);
        const ry = Math.round(newY);
        const rw = Math.round(newW);
        const rh = Math.round(newH);

        if (rx !== s.currentX || ry !== s.currentY) {
          s.currentX = rx;
          s.currentY = ry;
          const tx = rx - s.initialX;
          const ty = ry - s.initialY;
          s.winEl.style.transform = (tx !== 0 || ty !== 0) ? `translate3d(${tx}px, ${ty}px, 0)` : '';
        }
        if (rw !== s.currentW) {
          s.currentW = rw;
          s.winEl.style.width = `${rw}px`;
        }
        if (rh !== s.currentH) {
          s.currentH = rh;
          s.winEl.style.height = `${rh}px`;
        }
        if (s.resizeHud) {
          s.resizeHud.textContent = `${rw} × ${rh}`;
        }
      }
    }

    handleWindowPointerUp() {
      if (!this.windowDragState) return;
      const s = this.windowDragState;
      if (s.rafId) {
        cancelAnimationFrame(s.rafId);
        s.rafId = 0;
        this.applyWindowDragFrame(s);
      }

      s.winEl.style.transform = '';
      s.winEl.style.willChange = '';
      s.winEl.classList.remove('dragging', 'resizing');
      document.body.classList.remove('omnios-window-dragging', 'omnios-window-resizing');
      if (s.resizeHud && s.resizeHud.parentNode) {
        s.resizeHud.remove();
      }

      if (OmniOS.SnapHelper) {
        OmniOS.SnapHelper.updateSnapOverlay(null);
      }

      // Hold a 450ms client-authoritative lock so returning state deltas never snap geometry backward
      this.recentGeometryLocks.set(s.winId, Date.now() + 450);

      if (s.mode === 'move' && s.snapTarget) {
        const snap = s.snapTarget;
        const winState = this.serverState.windows[s.winId];
        if (winState && !winState.snapZone) {
          winState.preSnapX = s.initialX;
          winState.preSnapY = s.initialY;
          winState.preSnapWidth = s.initialW;
          winState.preSnapHeight = s.initialH;
        }
        s.winEl.classList.add('snapping');
        setTimeout(() => s.winEl.classList.remove('snapping'), 240);
        s.winEl.style.left = `${Math.round(snap.x)}px`;
        s.winEl.style.top = `${Math.round(snap.y)}px`;
        s.winEl.style.width = `${Math.round(snap.width)}px`;
        s.winEl.style.height = `${Math.round(snap.height)}px`;
        s.winEl.classList.toggle('maximized', snap.zone === 'maximize');
        if (winState) {
          winState.x = Math.round(snap.x);
          winState.y = Math.round(snap.y);
          winState.width = Math.round(snap.width);
          winState.height = Math.round(snap.height);
          winState.isMaximized = snap.zone === 'maximize';
          winState.snapZone = snap.zone;
        }
        this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, {
          action: 'snap',
          winId: s.winId,
          zone: snap.zone,
          x: Math.round(snap.x),
          y: Math.round(snap.y),
          width: Math.round(snap.width),
          height: Math.round(snap.height)
        });
        this.windowDragState = null;
        this.updateDockAutoHide?.();
        window.dispatchEvent(new CustomEvent('omnios:window-resize-commit', { detail: { winId: s.winId } }));
        if (snap.zone === 'left_half' || snap.zone === 'right_half') {
          OmniOS.OSMultitasking?.showSnapAssist?.(s.winId, snap.zone);
        }
        return;
      }

      const finalX = Math.round(s.currentX);
      const finalY = Math.max(0, Math.round(s.currentY));
      const finalW = Math.max(300, Math.round(s.currentW));
      const finalH = Math.max(220, Math.round(s.currentH));

      // Commit final coordinates once after clearing GPU drag transform
      s.winEl.style.left = `${finalX}px`;
      s.winEl.style.top = `${finalY}px`;
      s.winEl.style.width = `${finalW}px`;
      s.winEl.style.height = `${finalH}px`;

      const winState = this.serverState.windows[s.winId];
      if (winState) {
        winState.x = finalX;
        winState.y = finalY;
        winState.width = finalW;
        winState.height = finalH;
        winState.isMaximized = false;
        winState.snapZone = null;
      }

      this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, {
        action: s.mode === 'move' ? 'move' : 'resize',
        winId: s.winId,
        x: finalX,
        y: finalY,
        width: finalW,
        height: finalH,
        clearSnap: true
      });
      this.windowDragState = null;
      this.updateDockAutoHide?.();
      window.dispatchEvent(new CustomEvent('omnios:window-resize-commit', { detail: { winId: s.winId } }));
    }

    /* ==========================================================================
       Application Component Renderer (My Suite Mini-Apps + OmniOS Core Apps)
       ========================================================================== */

    renderAppContent(appId, winId, container, appData = {}) {
      container.innerHTML = '';

      switch (appId) {
        case 'host_connect': this.renderHostConnectApp(winId, container, appData); break;
        case 'files': this.renderFileManagerApp(winId, container, appData); break;
        case 'office_viewer':
          if (OmniOS.AppRenderers?.renderOfficeViewer) {
            OmniOS.AppRenderers.renderOfficeViewer(this, winId, container, appData);
          }
          break;
        case 'browser':
          if (OmniOS.AppRenderers?.renderBrowserApp) {
            OmniOS.AppRenderers.renderBrowserApp(this, winId, container, appData);
          }
          break;
        case 'markdown_studio': this.renderMarkdownStudioApp(winId, container, appData); break;
        case 'code_studio': this.renderCodeStudioApp(winId, container, appData); break;
        case 'table_studio': this.renderTableStudioApp(winId, container, appData); break;
        case 'photo_studio': this.renderPhotoStudioApp(winId, container, appData); break;
        case 'file_converter': this.renderFileConverterApp(winId, container, appData); break;
        case 'syncplay': this.renderSyncPlayApp(winId, container, appData); break;
        case 'video': this.renderVideoPlayerApp(winId, container, appData); break;
        case 'music': this.renderAudioPlayerApp(winId, container, appData); break;
        case 'pdf':
          if (OmniOS.AppRenderers?.renderPdfCurlViewer) {
            OmniOS.AppRenderers.renderPdfCurlViewer(this, winId, container, appData);
          } else {
            this.renderPdfViewerApp(winId, container, appData);
          }
          break;
        case 'terminal': this.renderTerminalApp(winId, container, appData); break;
        case 'sysmon': this.renderSystemMonitorApp(winId, container, appData); break;
        case 'settings': this.renderSettingsApp(winId, container, appData); break;
        default:
          container.innerHTML = `<div class="p-6 text-center text-muted">Application unavailable: ${this.escapeHtml(appId)}</div>`;
      }
    }

    renderHostConnectApp(winId, container, appData = {}) {
      const targetPresets = [
        { label: 'Downloads', dir: '/storage/emulated/0/Download' },
        { label: 'OmniOS Uploads', dir: '/storage/emulated/0/Download/OmniOS_Uploads' },
        { label: 'Documents', dir: '/storage/emulated/0/Documents' },
        { label: 'Pictures', dir: '/storage/emulated/0/Pictures' },
        { label: 'Movies', dir: '/storage/emulated/0/Movies' },
        { label: 'Music', dir: '/storage/emulated/0/Music' }
      ];
      const recentTransfers = window.__omniRecentTransfers || [];
      window.__omniRecentTransfers = recentTransfers;
      let selectedDir = appData.dir || targetPresets[0].dir;

      container.innerHTML = `
        <div style="display:flex;flex-direction:column;height:100%;background:linear-gradient(160deg,#070B14 0%,#0E1629 100%);color:#F8FAFC;overflow-y:auto;padding:18px;gap:16px;">
          <div style="display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:10px;">
            <div style="display:flex;align-items:center;gap:10px;">
              ${this.getAppIconSvg('host_connect', 34)}
              <div style="font-size:1.1rem;font-weight:800;letter-spacing:-0.02em;">Host Connect</div>
            </div>
            <div style="display:flex;align-items:center;gap:8px;">
              <button class="os-btn small" id="hc-open-files-${winId}">Open Host Files</button>
              <button class="os-btn small primary" id="hc-browse-btn-${winId}">Select Files</button>
            </div>
          </div>

          <div style="display:flex;flex-wrap:wrap;gap:6px;" id="hc-dir-pills-${winId}">
            ${targetPresets.map((p, idx) => `
              <button class="os-btn small hc-dir-pill ${idx === 0 ? 'primary' : ''}" data-dir="${this.escapeAttr(p.dir)}">${this.escapeHtml(p.label)}</button>
            `).join('')}
          </div>

          <div id="hc-dropzone-${winId}" style="border:2px dashed rgba(56,189,248,0.45);border-radius:18px;padding:30px 18px;text-align:center;background:rgba(15,23,42,0.58);cursor:pointer;transition:all 180ms ease;">
            <div style="font-size:2rem;margin-bottom:6px;">📡</div>
            <div style="font-size:0.95rem;font-weight:700;color:#F8FAFC;">Drop Files Here or Click to Upload to Android Host</div>
            <div id="hc-target-label-${winId}" style="margin-top:6px;font-size:0.76rem;color:#38BDF8;font-family:var(--font-mono);">${this.escapeHtml(selectedDir)}</div>
            <input type="file" id="hc-file-input-${winId}" multiple style="display:none;" />
          </div>

          <div id="hc-progress-card-${winId}" class="hidden" style="background:rgba(15,23,42,0.85);border:1px solid rgba(56,189,248,0.35);border-radius:14px;padding:12px 14px;">
            <div style="display:flex;justify-content:space-between;font-size:0.8rem;font-weight:700;margin-bottom:6px;">
              <span id="hc-prog-name-${winId}">Uploading...</span>
              <span id="hc-prog-pct-${winId}" style="color:#38BDF8;">0%</span>
            </div>
            <div style="height:8px;border-radius:99px;background:rgba(255,255,255,0.1);overflow:hidden;">
              <div id="hc-prog-bar-${winId}" style="height:100%;width:0%;background:linear-gradient(90deg,#38BDF8,#22C55E);transition:width 120ms ease;"></div>
            </div>
          </div>

          <div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(260px,1fr));gap:14px;">
            <div style="background:rgba(255,255,255,0.04);border:1px solid rgba(255,255,255,0.1);border-radius:16px;padding:14px;display:flex;flex-direction:column;gap:8px;">
              <div style="font-size:0.82rem;font-weight:700;color:#BAE6FD;">Clipboard Handoff</div>
              <textarea id="hc-clipboard-input" rows="3" placeholder="Beamed text from Android Host appears here, or paste text to copy..." style="width:100%;resize:none;border-radius:10px;border:1px solid rgba(255,255,255,0.14);background:rgba(6,10,20,0.75);color:#F8FAFC;padding:10px;font-size:0.8rem;">${this.escapeHtml(window.__omniHostClipboard || '')}</textarea>
              <div style="display:flex;gap:8px;">
                <button class="os-btn small" id="hc-clip-copy-${winId}">Copy</button>
                <button class="os-btn small" id="hc-clip-clear-${winId}">Clear</button>
              </div>
            </div>

            <div style="background:rgba(255,255,255,0.04);border:1px solid rgba(255,255,255,0.1);border-radius:16px;padding:14px;display:flex;flex-direction:column;gap:8px;">
              <div style="display:flex;justify-content:space-between;align-items:center;">
                <span style="font-size:0.82rem;font-weight:700;color:#BAE6FD;">Recent Transfers</span>
                <span id="hc-count-${winId}" style="font-size:0.72rem;color:#94A3B8;">${recentTransfers.length} files</span>
              </div>
              <div id="hc-recent-list-${winId}" style="display:flex;flex-direction:column;gap:6px;max-height:150px;overflow-y:auto;"></div>
            </div>
          </div>
        </div>
      `;

      const dropzone = container.querySelector(`#hc-dropzone-${winId}`);
      const fileInput = container.querySelector(`#hc-file-input-${winId}`);
      const browseBtn = container.querySelector(`#hc-browse-btn-${winId}`);
      const openFilesBtn = container.querySelector(`#hc-open-files-${winId}`);
      const targetLabel = container.querySelector(`#hc-target-label-${winId}`);
      const progCard = container.querySelector(`#hc-progress-card-${winId}`);
      const progName = container.querySelector(`#hc-prog-name-${winId}`);
      const progPct = container.querySelector(`#hc-prog-pct-${winId}`);
      const progBar = container.querySelector(`#hc-prog-bar-${winId}`);
      const recentList = container.querySelector(`#hc-recent-list-${winId}`);
      const countEl = container.querySelector(`#hc-count-${winId}`);
      const clipBox = container.querySelector('#hc-clipboard-input');

      const renderRecents = () => {
        if (!recentList) return;
        if (countEl) countEl.textContent = `${recentTransfers.length} files`;
        if (recentTransfers.length === 0) {
          recentList.innerHTML = `<div style="font-size:0.76rem;color:#64748B;padding:12px 0;text-align:center;">No files uploaded in this session</div>`;
          return;
        }
        recentList.innerHTML = recentTransfers.slice(0, 12).map(item => `
          <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;padding:7px 10px;border-radius:10px;background:rgba(255,255,255,0.05);">
            <div style="min-width:0;">
              <div style="font-size:0.78rem;font-weight:600;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${this.escapeHtml(item.name)}</div>
              <div style="font-size:0.68rem;color:#94A3B8;">${this.escapeHtml(item.sizeText)}</div>
            </div>
            <button class="os-btn small hc-open-uploaded" data-path="${this.escapeAttr(item.path)}">Open</button>
          </div>
        `).join('');
        recentList.querySelectorAll('.hc-open-uploaded').forEach(btn => {
          btn.addEventListener('click', () => {
            const p = btn.getAttribute('data-path');
            if (p) this.send(OmniOSProtocol.OPCODES.APP_ACTION, { appId: 'files', action: 'open_shared_file', path: p });
          });
        });
      };

      const uploadOneFile = (file) => new Promise((resolve, reject) => {
        const xhr = new XMLHttpRequest();
        const url = this.withAuth(`/api/files/upload?name=${encodeURIComponent(file.name)}&dir=${encodeURIComponent(selectedDir)}`);
        xhr.open('POST', url, true);
        xhr.upload.onprogress = (ev) => {
          if (ev.lengthComputable) {
            const pct = Math.round((ev.loaded / ev.total) * 100);
            progCard?.classList.remove('hidden');
            if (progName) progName.textContent = `Uploading ${file.name}`;
            if (progPct) progPct.textContent = `${pct}%`;
            if (progBar) progBar.style.width = `${pct}%`;
            OmniOS.ContinuumIsland?.showProgress(`Uploading ${file.name}`, pct);
          }
        };
        xhr.onload = () => {
          if (xhr.status >= 200 && xhr.status < 300) {
            let savedPath = `${selectedDir}/${file.name}`;
            try {
              const resp = JSON.parse(xhr.responseText || '{}');
              if (resp.path) savedPath = resp.path;
            } catch (_) {}
            const kb = file.size > 1048576 ? `${(file.size / 1048576).toFixed(2)} MB` : `${Math.max(1, Math.round(file.size / 1024))} KB`;
            recentTransfers.unshift({ name: file.name, path: savedPath, sizeText: kb });
            renderRecents();
            OmniOS.ContinuumIsland?.showProgress(`Uploaded ${file.name}`, 100);
            resolve(savedPath);
          } else {
            reject(new Error(`HTTP ${xhr.status}`));
          }
        };
        xhr.onerror = () => reject(new Error('Network error'));
        xhr.send(file);
      });

      const handleFiles = async (fileList) => {
        const files = Array.from(fileList || []);
        if (files.length === 0) return;
        for (const f of files) {
          try {
            await uploadOneFile(f);
            this.showNotificationToast({ title: 'Host Connect', body: `Uploaded ${f.name} to Host` });
          } catch (err) {
            this.showNotificationToast({ title: 'Upload Failed', body: `${f.name}: ${err.message}` });
          }
        }
        setTimeout(() => progCard?.classList.add('hidden'), 1400);
      };

      container.querySelectorAll('.hc-dir-pill').forEach(pill => {
        pill.addEventListener('click', () => {
          selectedDir = pill.getAttribute('data-dir') || targetPresets[0].dir;
          container.querySelectorAll('.hc-dir-pill').forEach(p => p.classList.remove('primary'));
          pill.classList.add('primary');
          if (targetLabel) targetLabel.textContent = selectedDir;
        });
      });

      browseBtn?.addEventListener('click', () => fileInput?.click());
      dropzone?.addEventListener('click', () => fileInput?.click());
      openFilesBtn?.addEventListener('click', () => this.openApp('files', { dir: selectedDir }));

      fileInput?.addEventListener('change', (e) => {
        handleFiles(e.target.files);
        fileInput.value = '';
      });

      dropzone?.addEventListener('dragover', (e) => {
        e.preventDefault();
        dropzone.style.borderColor = '#38BDF8';
        dropzone.style.background = 'rgba(56,189,248,0.14)';
      });
      dropzone?.addEventListener('dragleave', () => {
        dropzone.style.borderColor = 'rgba(56,189,248,0.45)';
        dropzone.style.background = 'rgba(15,23,42,0.58)';
      });
      dropzone?.addEventListener('drop', (e) => {
        e.preventDefault();
        dropzone.style.borderColor = 'rgba(56,189,248,0.45)';
        dropzone.style.background = 'rgba(15,23,42,0.58)';
        handleFiles(e.dataTransfer?.files);
      });

      container.querySelector(`#hc-clip-copy-${winId}`)?.addEventListener('click', () => {
        const val = clipBox?.value || '';
        if (val && navigator.clipboard) {
          navigator.clipboard.writeText(val).catch(() => {});
          this.showNotificationToast({ title: 'Host Connect', body: 'Copied clipboard text' });
        }
      });
      container.querySelector(`#hc-clip-clear-${winId}`)?.addEventListener('click', () => {
        if (clipBox) clipBox.value = '';
      });

      renderRecents();
    }

    // Helper: Built-In Host File Picker Modal for My Suite & Media Players
    openHostFilePickerModal(container, { title = 'Open Host File', allowedExts = [], initialDir = '' } = {}, onSelectFile) {
      const existing = container.querySelector('.host-picker-overlay');
      if (existing) existing.remove();

      const overlay = document.createElement('div');
      overlay.className = 'host-picker-overlay';
      overlay.style.cssText = 'position:absolute;inset:0;background:rgba(5,8,16,0.88);backdrop-filter:blur(12px);z-index:80;display:flex;flex-direction:column;padding:14px;';
      overlay.innerHTML = `
        <div style="display:flex;align-items:center;gap:8px;margin-bottom:10px;">
          <strong style="font-size:13px;">${this.escapeHtml(title)}</strong>
          <button class="os-btn small hp-root">🏠 Root</button>
          <button class="os-btn small hp-back">‹ Back</button>
          <span class="hp-path" style="font-size:11px;opacity:0.7;flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">Host Storage</span>
          <button class="os-btn small hp-close">✕ Close</button>
        </div>
        <div style="display:flex;gap:6px;margin-bottom:8px;overflow-x:auto;padding-bottom:2px;">
          <button class="os-btn small hp-jump" data-dir="">Shared</button>
          <button class="os-btn small hp-jump" data-dir="/storage/emulated/0/Download">Downloads</button>
          <button class="os-btn small hp-jump" data-dir="/storage/emulated/0/Documents">Documents</button>
          <button class="os-btn small hp-jump" data-dir="/storage/emulated/0/Pictures">Pictures</button>
          <button class="os-btn small hp-jump" data-dir="/storage/emulated/0/Movies">Movies</button>
          <button class="os-btn small hp-jump" data-dir="/storage/emulated/0/Music">Music</button>
        </div>
        <div class="hp-list" style="flex:1;overflow:auto;display:grid;grid-template-columns:repeat(auto-fill,minmax(160px,1fr));gap:8px;align-content:start;"></div>
      `;
      container.style.position = 'relative';
      container.appendChild(overlay);

      const listEl = overlay.querySelector('.hp-list');
      const pathEl = overlay.querySelector('.hp-path');
      let parentDir = '';

      const loadDir = async (dir) => {
        listEl.innerHTML = `<div style="grid-column:1/-1;padding:18px;text-align:center;opacity:0.7;font-size:12px;">Loading host files...</div>`;
        try {
          const url = dir ? `/api/files/list?path=${encodeURIComponent(dir)}` : '/api/files/list';
          const res = await fetch(this.withAuth(url));
          const data = await res.json();
          parentDir = data.parentPath || '';
          pathEl.textContent = data.displayPath || dir || 'Host Storage';
          const items = (data.files || []).filter(f => {
            if (f.type === 'folder') return true;
            if (!allowedExts || allowedExts.length === 0) return true;
            return allowedExts.includes((f.ext || '').toLowerCase());
          });
          if (items.length === 0) {
            listEl.innerHTML = `<div style="grid-column:1/-1;padding:24px;text-align:center;opacity:0.65;font-size:12px;">No matching files in this folder. Use the quick folder buttons above to browse Downloads, Documents, Pictures, Movies, or Music.</div>`;
            return;
          }
          listEl.innerHTML = items.map(f => `
            <div class="hp-item glass-card" data-path="${this.escapeAttr(f.path)}" data-name="${this.escapeAttr(f.name)}" data-type="${f.type}" data-ext="${this.escapeAttr(f.ext || '')}" data-dl="${this.escapeAttr(f.downloadUrl || '')}" style="padding:10px;border-radius:10px;cursor:pointer;display:flex;align-items:center;gap:8px;">
              <span style="font-size:18px;">${f.type === 'folder' ? '📁' : this.getFileTypeIcon(f.ext)}</span>
              <div style="min-width:0;flex:1;">
                <div style="font-size:12px;font-weight:600;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${this.escapeHtml(f.name)}</div>
                <div style="font-size:10px;opacity:0.65;">${this.escapeHtml(f.size || (f.type === 'folder' ? 'Folder' : ''))}</div>
              </div>
            </div>
          `).join('');
          listEl.querySelectorAll('.hp-item').forEach(el => {
            el.addEventListener('click', () => {
              const t = el.getAttribute('data-type');
              const p = el.getAttribute('data-path');
              if (t === 'folder') {
                loadDir(p);
              } else {
                overlay.remove();
                onSelectFile({
                  path: p,
                  name: el.getAttribute('data-name') || 'file',
                  ext: el.getAttribute('data-ext') || '',
                  downloadUrl: el.getAttribute('data-dl') || `/api/files/raw?path=${encodeURIComponent(p)}`
                });
              }
            });
          });
        } catch (_) {
          listEl.innerHTML = `<div style="grid-column:1/-1;padding:18px;text-align:center;color:#f87171;font-size:12px;">Failed to load folder.</div>`;
        }
      };

      overlay.querySelector('.hp-close').addEventListener('click', () => overlay.remove());
      overlay.querySelector('.hp-root').addEventListener('click', () => loadDir(''));
      overlay.querySelector('.hp-back').addEventListener('click', () => loadDir(parentDir));
      overlay.querySelectorAll('.hp-jump').forEach(b => b.addEventListener('click', () => loadDir(b.getAttribute('data-dir') || '')));
      loadDir(initialDir);
    }

    // 1. File Manager (Live Host-Shared Sandbox + Full Storage + Image Thumbnails + Grid/List Toggle + Upload to Host)
    renderFileManagerApp(winId, container, appData) {
      let currentPath = appData.currentPath || '';
      let parentPath = '';
      let uploadTargetDir = '';
      let viewMode = 'grid';

      container.innerHTML = `
        <div class="file-manager-root" style="display:flex;flex-direction:column;height:100%;">
          <div class="fm-toolbar" style="display:flex;align-items:center;gap:8px;padding:10px 12px;border-bottom:1px solid rgba(255,255,255,0.08);flex-wrap:wrap;">
            <button class="fm-btn fm-root os-btn small" title="Root Folders">🏠 Home</button>
            <button class="fm-btn fm-back os-btn small">‹ Back</button>
            <div class="fm-path-bar" style="flex:1;min-width:140px;font-size:12px;opacity:0.9;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;padding:4px 8px;background:rgba(0,0,0,0.22);border-radius:6px;">Host Storage</div>
            <button class="fm-btn fm-view-toggle os-btn small" title="Toggle Grid / List View">☰ List</button>
            <button class="fm-btn fm-mkdir os-btn small" title="Create New Folder on Host">📁 + Folder</button>
            <button class="fm-btn fm-upload os-btn small primary" title="Upload Any File to Host Device">⬆️ Upload to Host</button>
            <button class="fm-btn fm-refresh os-btn small">↻</button>
          </div>
          <div class="fm-quick-bar" style="display:flex;align-items:center;gap:6px;padding:6px 12px;border-bottom:1px solid rgba(255,255,255,0.05);font-size:11px;overflow-x:auto;">
            <span style="opacity:0.65;font-weight:600;">Quick Jump:</span>
            <button class="os-btn small fm-jump" data-jump="">All Shared</button>
            <button class="os-btn small fm-jump" data-jump="__full_storage__">Internal Storage</button>
            <button class="os-btn small fm-jump" data-jump="/storage/emulated/0/Download">Downloads</button>
            <button class="os-btn small fm-jump" data-jump="/storage/emulated/0/Download/OmniOS_Uploads">OmniOS Uploads</button>
            <button class="os-btn small fm-jump" data-jump="/storage/emulated/0/Documents">Documents</button>
            <button class="os-btn small fm-jump" data-jump="/storage/emulated/0/Pictures">Pictures</button>
            <button class="os-btn small fm-jump" data-jump="/storage/emulated/0/Movies">Movies</button>
            <button class="os-btn small fm-jump" data-jump="/storage/emulated/0/Music">Music</button>
          </div>
          <div class="fm-grid" style="flex:1;overflow:auto;padding:12px;"></div>
          <div class="fm-footer" style="display:flex;align-items:center;justify-content:space-between;padding:6px 12px;border-top:1px solid rgba(255,255,255,0.06);font-size:11px;opacity:0.75;">
            <span class="fm-count-label">0 items</span>
            <span>Click or double-click any file to open in My Suite / Media Player • Drag &amp; drop to upload</span>
          </div>
        </div>
      `;

      const pathBar = container.querySelector('.fm-path-bar');
      const grid = container.querySelector('.fm-grid');
      const rootBtn = container.querySelector('.fm-root');
      const backBtn = container.querySelector('.fm-back');
      const viewToggleBtn = container.querySelector('.fm-view-toggle');
      const mkdirBtn = container.querySelector('.fm-mkdir');
      const uploadBtn = container.querySelector('.fm-upload');
      const refreshBtn = container.querySelector('.fm-refresh');
      const countLabel = container.querySelector('.fm-count-label');
      let cachedFiles = [];

      const renderItems = (files) => {
        if (viewMode === 'list') {
          grid.style.display = 'flex';
          grid.style.flexDirection = 'column';
          grid.style.gap = '6px';
        } else {
          grid.style.display = '';
          grid.style.flexDirection = '';
          grid.style.gap = '';
        }

        if (files.length === 0) {
          grid.innerHTML = `
            <div style="grid-column:1/-1;padding:36px;text-align:center;opacity:0.78;font-size:13px;border:1px dashed rgba(255,255,255,0.16);border-radius:14px;">
              <div style="font-size:28px;margin-bottom:8px;">📂</div>
              <div style="font-weight:700;margin-bottom:4px;">Folder is empty</div>
              <div style="font-size:12px;opacity:0.75;margin-bottom:14px;">Click "⬆️ Upload to Host" or drag &amp; drop files here to upload directly to the Android host.</div>
            </div>
          `;
          return;
        }

        const isImgExt = (ext) => ['png', 'jpg', 'jpeg', 'webp', 'gif', 'bmp'].includes((ext || '').toLowerCase());

        grid.innerHTML = files.map(f => {
          const authDl = f.downloadUrl ? this.withAuth(f.downloadUrl) : '';
          const thumbHtml = (f.type === 'file' && isImgExt(f.ext) && authDl)
            ? `<img src="${this.escapeAttr(authDl)}" loading="lazy" style="width:${viewMode === 'list' ? '32px' : '48px'};height:${viewMode === 'list' ? '32px' : '48px'};object-fit:cover;border-radius:8px;margin:0 auto;" />`
            : `<div class="fm-icon" style="${viewMode === 'list' ? 'font-size:20px;margin:0;' : ''}">${f.type === 'folder' ? '📁' : this.getFileTypeIcon(f.ext)}</div>`;

          if (viewMode === 'list') {
            return `
              <div class="fm-item" data-path="${this.escapeAttr(f.path)}" data-type="${f.type}" data-ext="${this.escapeAttr(f.ext || '')}" style="display:flex;align-items:center;gap:12px;padding:8px 12px;text-align:left;">
                ${thumbHtml}
                <div class="fm-name" title="${this.escapeAttr(f.name)}" style="flex:1;font-weight:600;">${this.escapeHtml(f.name)}</div>
                <div class="fm-size" style="width:90px;text-align:right;">${this.escapeHtml(f.size || '')}</div>
                ${f.type === 'file' && authDl ? `<a class="os-btn small fm-dl-btn" href="${this.escapeAttr(authDl)}" download="${this.escapeAttr(f.name)}" style="text-decoration:none;font-size:11px;padding:3px 8px;">Download</a>` : ''}
              </div>
            `;
          }

          return `
            <div class="fm-item" data-path="${this.escapeAttr(f.path)}" data-type="${f.type}" data-ext="${this.escapeAttr(f.ext || '')}" style="position:relative;">
              ${thumbHtml}
              <div class="fm-name" title="${this.escapeAttr(f.name)}">${this.escapeHtml(f.name)}</div>
              <div class="fm-size">${this.escapeHtml(f.size || '')}</div>
              ${f.type === 'file' && authDl ? `<a class="os-btn small fm-dl-btn" href="${this.escapeAttr(authDl)}" download="${this.escapeAttr(f.name)}" style="margin-top:6px;display:inline-block;text-decoration:none;font-size:11px;padding:3px 8px;">Download</a>` : ''}
            </div>
          `;
        }).join('');

        grid.querySelectorAll('.fm-dl-btn').forEach(a => a.addEventListener('click', (e) => e.stopPropagation()));
        grid.querySelectorAll('.fm-item').forEach(item => {
          const openItem = () => {
            const p = item.getAttribute('data-path');
            const t = item.getAttribute('data-type');
            if (t === 'folder') {
              loadDirectory(p);
            } else {
              this.send(OmniOSProtocol.OPCODES.APP_ACTION, {
                winId,
                appId: 'files',
                action: 'open_shared_file',
                path: p
              });
            }
          };
          item.addEventListener('click', (e) => {
            if (e.target.closest('.fm-dl-btn')) return;
            openItem();
          });
        });
      };

      const loadDirectory = async (dirPath) => {
        grid.innerHTML = `<div style="padding:24px;text-align:center;opacity:0.7;font-size:13px;">Loading host files...</div>`;
        try {
          const url = dirPath ? `/api/files/list?path=${encodeURIComponent(dirPath)}` : '/api/files/list';
          const res = await fetch(this.withAuth(url));
          const data = await res.json();
          currentPath = data.currentPath || '';
          parentPath = data.parentPath || '';
          uploadTargetDir = data.uploadTargetDir || currentPath || '';
          pathBar.textContent = data.displayPath || 'Host Storage';
          pathBar.title = currentPath || 'Host Storage Root';
          backBtn.disabled = !currentPath;

          cachedFiles = data.files || [];
          if (countLabel) countLabel.textContent = `${cachedFiles.length} item(s) • Upload Target: ${uploadTargetDir.split('/').pop() || 'OmniOS_Uploads'}`;
          renderItems(cachedFiles);
        } catch (err) {
          grid.innerHTML = `<div style="padding:24px;text-align:center;color:#f87171;font-size:13px;">Could not load host files.</div>`;
        }
      };

      viewToggleBtn.addEventListener('click', () => {
        viewMode = viewMode === 'grid' ? 'list' : 'grid';
        viewToggleBtn.textContent = viewMode === 'grid' ? '☰ List' : '⊞ Grid';
        renderItems(cachedFiles);
      });
      rootBtn.addEventListener('click', () => loadDirectory(''));
      backBtn.addEventListener('click', () => loadDirectory(parentPath));
      refreshBtn.addEventListener('click', () => loadDirectory(currentPath));
      uploadBtn.addEventListener('click', () => {
        OmniOS.DesktopExtras?.triggerFileUploadDialog(uploadTargetDir, () => loadDirectory(currentPath));
      });
      mkdirBtn.addEventListener('click', async () => {
        const folderName = window.prompt('New folder name on Host device:', 'New_Folder');
        if (!folderName || !folderName.trim()) return;
        try {
          const res = await fetch(this.withAuth('/api/files/mkdir'), {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ parentPath: uploadTargetDir, name: folderName.trim() })
          });
          const data = await res.json();
          if (data.success) loadDirectory(currentPath);
        } catch (_) {}
      });

      container.querySelectorAll('.fm-jump').forEach(btn => {
        btn.addEventListener('click', () => loadDirectory(btn.getAttribute('data-jump') || ''));
      });

      container.addEventListener('dragover', (e) => {
        e.preventDefault();
        e.stopPropagation();
        grid.style.outline = '2px dashed #38bdf8';
      });
      container.addEventListener('dragleave', () => {
        grid.style.outline = '';
      });
      container.addEventListener('drop', async (e) => {
        e.preventDefault();
        e.stopPropagation();
        grid.style.outline = '';
        if (e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files.length > 0) {
          await OmniOS.DesktopExtras?.uploadFilesToHost(e.dataTransfer.files, uploadTargetDir);
          loadDirectory(currentPath);
        }
      });

      loadDirectory(currentPath);
    }

    getFileTypeIcon(ext) {
      if (['mp4', 'mkv', 'webm', 'mov'].includes(ext)) return '🎬';
      if (['mp3', 'wav', 'flac', 'm4a', 'ogg'].includes(ext)) return '🎵';
      if (['png', 'jpg', 'jpeg', 'webp', 'gif'].includes(ext)) return '🖼️';
      if (ext === 'pdf') return '📄';
      if (['csv', 'tsv'].includes(ext)) return '📊';
      if (['kt', 'java', 'js', 'ts', 'py', 'json', 'html', 'css', 'xml'].includes(ext)) return '💻';
      if (['md', 'txt'].includes(ext)) return '📝';
      return '📄';
    }

    // 2. My Suite — Markdown Studio (Auth + Open Host File + Formatting Bar + Tab Indentation + Word/Line Stats)
    renderMarkdownStudioApp(winId, container, appData) {
      let filePath = appData.filePath || '';
      let fileName = appData.fileName || 'note.md';
      const initialContent = appData.content || '# Markdown Studio\n\nWrite Markdown on any display and save directly to the Android host.\n\n- Live split preview\n- Host file sync\n';

      container.innerHTML = `
        <div style="display:flex;flex-direction:column;height:100%;">
          <div style="display:flex;align-items:center;gap:6px;padding:8px 12px;border-bottom:1px solid rgba(255,255,255,0.08);flex-wrap:wrap;">
            <button class="os-btn small md-open-btn" title="Open Markdown or Text File from Host">📂 Open</button>
            <input class="md-filename" value="${this.escapeAttr(fileName)}" style="background:rgba(255,255,255,0.07);border:1px solid rgba(255,255,255,0.12);color:inherit;border-radius:6px;padding:4px 8px;font-size:12px;width:165px;" />
            <button class="os-btn small md-fmt" data-wrap="**"><strong>B</strong></button>
            <button class="os-btn small md-fmt" data-wrap="*"><em>I</em></button>
            <button class="os-btn small md-fmt" data-prefix="# ">H1</button>
            <button class="os-btn small md-fmt" data-prefix="## ">H2</button>
            <button class="os-btn small md-fmt" data-wrap="\`">Code</button>
            <button class="os-btn small md-fmt" data-prefix="- ">• List</button>
            <button class="os-btn small md-fmt" data-prefix="- [ ] ">☑ Todo</button>
            <button class="os-btn small primary md-save-btn">💾 Save to Host</button>
            <span class="md-stats" style="font-size:11px;opacity:0.65;margin-left:auto;"></span>
            <span class="md-status" style="font-size:11px;color:#38bdf8;"></span>
          </div>
          <div style="flex:1;display:grid;grid-template-columns:1fr 1fr;min-height:0;">
            <textarea class="md-editor" style="width:100%;height:100%;resize:none;padding:14px;background:rgba(0,0,0,0.22);color:inherit;border:none;border-right:1px solid rgba(255,255,255,0.08);font-family:monospace;font-size:13px;line-height:1.55;outline:none;">${this.escapeHtml(initialContent)}</textarea>
            <div class="md-preview" style="padding:16px;overflow:auto;font-size:14px;line-height:1.6;"></div>
          </div>
        </div>
      `;

      const editor = container.querySelector('.md-editor');
      const preview = container.querySelector('.md-preview');
      const nameInput = container.querySelector('.md-filename');
      const statusEl = container.querySelector('.md-status');
      const statsEl = container.querySelector('.md-stats');

      const renderMd = (text) => {
        const safe = this.escapeHtml(text)
          .replace(/^### (.*)$/gm, '<h3>$1</h3>')
          .replace(/^## (.*)$/gm, '<h2>$1</h2>')
          .replace(/^# (.*)$/gm, '<h1>$1</h1>')
          .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
          .replace(/\*(.+?)\*/g, '<em>$1</em>')
          .replace(/`([^`]+)`/g, '<code style="background:rgba(255,255,255,0.12);padding:1px 5px;border-radius:4px;">$1</code>')
          .replace(/^- \[x\] (.*)$/gim, '<div>☑️ <s>$1</s></div>')
          .replace(/^- \[ \] (.*)$/gm, '<div>☐ $1</div>')
          .replace(/^- (.*)$/gm, '<li>$1</li>')
          .replace(/\n/g, '<br/>');
        preview.innerHTML = safe;
        const words = text.trim() ? text.trim().split(/\s+/).length : 0;
        const lines = text.split('\n').length;
        if (statsEl) statsEl.textContent = `${words}w • ${lines}L`;
      };

      renderMd(editor.value);
      editor.addEventListener('input', () => renderMd(editor.value));
      editor.addEventListener('keydown', (e) => {
        if (e.key === 'Tab') {
          e.preventDefault();
          const s = editor.selectionStart;
          const end = editor.selectionEnd;
          editor.value = editor.value.substring(0, s) + '    ' + editor.value.substring(end);
          editor.selectionStart = editor.selectionEnd = s + 4;
          renderMd(editor.value);
        }
      });

      container.querySelectorAll('.md-fmt').forEach(btn => {
        btn.addEventListener('click', () => {
          const wrap = btn.getAttribute('data-wrap');
          const prefix = btn.getAttribute('data-prefix');
          const s = editor.selectionStart;
          const end = editor.selectionEnd;
          const sel = editor.value.substring(s, end) || 'text';
          if (wrap) {
            const rep = `${wrap}${sel}${wrap}`;
            editor.value = editor.value.substring(0, s) + rep + editor.value.substring(end);
            editor.selectionStart = s + wrap.length;
            editor.selectionEnd = s + wrap.length + sel.length;
          } else if (prefix) {
            const rep = `${prefix}${sel}`;
            editor.value = editor.value.substring(0, s) + rep + editor.value.substring(end);
            editor.selectionStart = editor.selectionEnd = s + rep.length;
          }
          editor.focus();
          renderMd(editor.value);
        });
      });

      container.querySelector('.md-open-btn').addEventListener('click', () => {
        this.openHostFilePickerModal(container, {
          title: 'Open Markdown or Text File',
          allowedExts: ['md', 'txt', 'json', 'log', 'csv', 'xml', 'html']
        }, async (file) => {
          statusEl.textContent = 'Loading...';
          try {
            const res = await fetch(this.withAuth(file.downloadUrl));
            const txt = await res.text();
            filePath = file.path;
            fileName = file.name;
            nameInput.value = file.name;
            editor.value = txt;
            renderMd(txt);
            statusEl.textContent = `Loaded ${file.name}`;
          } catch (_) {
            statusEl.textContent = 'Load failed';
          }
        });
      });

      container.querySelector('.md-save-btn').addEventListener('click', async () => {
        statusEl.textContent = 'Saving...';
        try {
          const res = await fetch(this.withAuth('/api/suite/save'), {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ filePath, fileName: nameInput.value, content: editor.value, tool: 'markdown_studio' })
          });
          const data = await res.json();
          if (data.success) {
            filePath = data.filePath;
            fileName = data.fileName;
            statusEl.textContent = `Saved (${data.fileName})`;
          } else {
            statusEl.textContent = data.error || 'Save failed';
          }
        } catch (_) {
          statusEl.textContent = 'Host unreachable';
        }
      });
    }

    // 3. My Suite — Code Studio (Auth + Open Host File + Tab Key Support + Line/Char Counter)
    renderCodeStudioApp(winId, container, appData) {
      let filePath = appData.filePath || '';
      let fileName = appData.fileName || 'script.kt';
      let lang = (appData.language || fileName.split('.').pop() || 'txt').toUpperCase();
      const initialCode = appData.content || '// Code Studio — OmniOS Host Bridge\nfun main() {\n    println("Running from Android Host")\n}\n';

      container.innerHTML = `
        <div style="display:flex;flex-direction:column;height:100%;">
          <div style="display:flex;align-items:center;gap:8px;padding:8px 12px;border-bottom:1px solid rgba(255,255,255,0.08);flex-wrap:wrap;">
            <button class="os-btn small code-open-btn" title="Open Source Code File from Host">📂 Open</button>
            <input class="code-filename" value="${this.escapeAttr(fileName)}" style="background:rgba(255,255,255,0.07);border:1px solid rgba(255,255,255,0.12);color:inherit;border-radius:6px;padding:4px 8px;font-size:12px;width:190px;" />
            <span class="code-lang-badge" style="font-size:11px;padding:2px 8px;border-radius:6px;background:rgba(14,165,233,0.2);color:#7dd3fc;">${this.escapeHtml(lang)}</span>
            <button class="os-btn small primary code-save-btn">💾 Save to Host</button>
            <span class="code-stats" style="font-size:11px;opacity:0.65;margin-left:auto;"></span>
            <span class="code-status" style="font-size:11px;color:#38bdf8;"></span>
          </div>
          <div style="flex:1;display:flex;min-height:0;background:rgba(0,0,0,0.3);">
            <pre class="code-gutter" style="margin:0;padding:12px 10px;text-align:right;opacity:0.45;font-family:monospace;font-size:12px;line-height:1.5;user-select:none;overflow:hidden;"></pre>
            <textarea class="code-editor" spellcheck="false" style="flex:1;resize:none;padding:12px;background:transparent;color:#e2e8f0;border:none;font-family:monospace;font-size:12px;line-height:1.5;outline:none;white-space:pre;overflow:auto;">${this.escapeHtml(initialCode)}</textarea>
          </div>
        </div>
      `;

      const editor = container.querySelector('.code-editor');
      const gutter = container.querySelector('.code-gutter');
      const nameInput = container.querySelector('.code-filename');
      const langBadge = container.querySelector('.code-lang-badge');
      const statusEl = container.querySelector('.code-status');
      const statsEl = container.querySelector('.code-stats');

      const syncLines = () => {
        const count = Math.max(1, editor.value.split('\n').length);
        gutter.textContent = Array.from({ length: count }, (_, i) => i + 1).join('\n');
        if (statsEl) statsEl.textContent = `${count} lines • ${editor.value.length} chars`;
      };
      syncLines();
      editor.addEventListener('input', syncLines);
      editor.addEventListener('scroll', () => { gutter.scrollTop = editor.scrollTop; });
      editor.addEventListener('keydown', (e) => {
        if (e.key === 'Tab') {
          e.preventDefault();
          const s = editor.selectionStart;
          const end = editor.selectionEnd;
          editor.value = editor.value.substring(0, s) + '    ' + editor.value.substring(end);
          editor.selectionStart = editor.selectionEnd = s + 4;
          syncLines();
        }
      });

      container.querySelector('.code-open-btn').addEventListener('click', () => {
        this.openHostFilePickerModal(container, {
          title: 'Open Code / Config File',
          allowedExts: ['kt', 'java', 'js', 'ts', 'py', 'json', 'html', 'css', 'xml', 'sh', 'yaml', 'yml', 'md', 'txt', 'gradle', 'properties']
        }, async (file) => {
          statusEl.textContent = 'Loading...';
          try {
            const res = await fetch(this.withAuth(file.downloadUrl));
            const txt = await res.text();
            filePath = file.path;
            fileName = file.name;
            nameInput.value = file.name;
            lang = (file.ext || 'txt').toUpperCase();
            if (langBadge) langBadge.textContent = lang;
            editor.value = txt;
            syncLines();
            statusEl.textContent = `Loaded ${file.name}`;
          } catch (_) {
            statusEl.textContent = 'Load failed';
          }
        });
      });

      container.querySelector('.code-save-btn').addEventListener('click', async () => {
        statusEl.textContent = 'Saving...';
        try {
          const res = await fetch(this.withAuth('/api/suite/save'), {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ filePath, fileName: nameInput.value, content: editor.value, tool: 'code_studio' })
          });
          const data = await res.json();
          if (data.success) {
            filePath = data.filePath;
            statusEl.textContent = `Saved (${data.fileName})`;
          } else {
            statusEl.textContent = data.error || 'Save failed';
          }
        } catch (_) {
          statusEl.textContent = 'Host unreachable';
        }
      });
    }

    // 4. My Suite — Table Studio (CSV/TSV Interactive Grid + Auth + Open Host CSV)
    renderTableStudioApp(winId, container, appData) {
      let filePath = appData.filePath || '';
      let fileName = appData.fileName || 'sheet.csv';
      const raw = appData.content || 'Column A,Column B,Column C\nItem 1,100,Active\nItem 2,240,Ready';
      let rows = raw.trim().split(/\r?\n/).map(line => line.split(','));

      container.innerHTML = `
        <div style="display:flex;flex-direction:column;height:100%;">
          <div style="display:flex;align-items:center;gap:8px;padding:8px 12px;border-bottom:1px solid rgba(255,255,255,0.08);flex-wrap:wrap;">
            <button class="os-btn small tbl-open-btn" title="Open CSV/TSV from Host">📂 Open CSV</button>
            <input class="tbl-filename" value="${this.escapeAttr(fileName)}" style="background:rgba(255,255,255,0.07);border:1px solid rgba(255,255,255,0.12);color:inherit;border-radius:6px;padding:4px 8px;font-size:12px;width:160px;" />
            <button class="os-btn small tbl-add-row">+ Row</button>
            <button class="os-btn small tbl-add-col">+ Col</button>
            <button class="os-btn small primary tbl-save-btn">💾 Save CSV</button>
            <span class="tbl-status" style="font-size:11px;color:#38bdf8;margin-left:auto;"></span>
          </div>
          <div class="tbl-scroll" style="flex:1;overflow:auto;padding:12px;"></div>
        </div>
      `;

      const scrollEl = container.querySelector('.tbl-scroll');
      const nameInput = container.querySelector('.tbl-filename');
      const statusEl = container.querySelector('.tbl-status');

      const drawTable = () => {
        const colCount = Math.max(1, ...rows.map(r => r.length));
        const tableHtml = `
          <table style="width:100%;border-collapse:collapse;font-size:12px;">
            ${rows.map((r, rIdx) => `
              <tr>
                ${Array.from({ length: colCount }, (_, cIdx) => {
                  const val = r[cIdx] ?? '';
                  const tag = rIdx === 0 ? 'th' : 'td';
                  return `<${tag} contenteditable="true" data-r="${rIdx}" data-c="${cIdx}" style="border:1px solid rgba(255,255,255,0.12);padding:6px 8px;min-width:90px;background:${rIdx === 0 ? 'rgba(255,255,255,0.08)' : 'transparent'};outline:none;">${this.escapeHtml(val)}</${tag}>`;
                }).join('')}
              </tr>
            `).join('')}
          </table>
        `;
        scrollEl.innerHTML = tableHtml;
        scrollEl.querySelectorAll('[contenteditable]').forEach(cell => {
          cell.addEventListener('input', () => {
            const r = parseInt(cell.getAttribute('data-r'), 10);
            const c = parseInt(cell.getAttribute('data-c'), 10);
            while (rows[r].length <= c) rows[r].push('');
            rows[r][c] = cell.textContent;
          });
        });
      };

      drawTable();
      container.querySelector('.tbl-open-btn').addEventListener('click', () => {
        this.openHostFilePickerModal(container, {
          title: 'Open CSV / TSV Table',
          allowedExts: ['csv', 'tsv', 'txt']
        }, async (file) => {
          statusEl.textContent = 'Loading...';
          try {
            const res = await fetch(this.withAuth(file.downloadUrl));
            const txt = await res.text();
            filePath = file.path;
            fileName = file.name;
            nameInput.value = file.name;
            const sep = file.ext === 'tsv' ? '\t' : ',';
            rows = txt.trim().split(/\r?\n/).map(line => line.split(sep));
            drawTable();
            statusEl.textContent = `Loaded ${file.name}`;
          } catch (_) {
            statusEl.textContent = 'Load failed';
          }
        });
      });
      container.querySelector('.tbl-add-row').addEventListener('click', () => {
        const cols = Math.max(1, rows[0]?.length || 3);
        rows.push(Array(cols).fill(''));
        drawTable();
      });
      container.querySelector('.tbl-add-col').addEventListener('click', () => {
        rows.forEach((r, idx) => r.push(idx === 0 ? `Col ${r.length + 1}` : ''));
        drawTable();
      });
      container.querySelector('.tbl-save-btn').addEventListener('click', async () => {
        statusEl.textContent = 'Saving...';
        const csv = rows.map(r => r.join(',')).join('\n');
        try {
          const res = await fetch(this.withAuth('/api/suite/save'), {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ filePath, fileName: nameInput.value, content: csv, tool: 'table_studio' })
          });
          const data = await res.json();
          if (data.success) {
            filePath = data.filePath;
            statusEl.textContent = `Saved (${data.fileName})`;
          } else {
            statusEl.textContent = data.error || 'Save failed';
          }
        } catch (_) {
          statusEl.textContent = 'Host unreachable';
        }
      });
    }

    // 5. My Suite — Photo Studio (Open Host Image + Save to Host + Export PNG + Flip/Rotate/Filters)
    renderPhotoStudioApp(winId, container, appData) {
      let imgUrl = appData.imageUrl ? this.withAuth(appData.imageUrl) : '';
      let filePath = appData.filePath || '';
      let fileName = appData.fileName || 'photo.png';
      let brightness = 100, contrast = 100, saturate = 100, rotation = 0, flipH = 1, flipV = 1;

      container.innerHTML = `
        <div style="display:flex;flex-direction:column;height:100%;">
          <div style="display:flex;align-items:center;gap:8px;padding:8px 12px;border-bottom:1px solid rgba(255,255,255,0.08);flex-wrap:wrap;">
            <button class="os-btn small ph-open-btn" title="Open Image from Host Storage">📂 Open Image</button>
            <span class="ph-filename" style="font-size:12px;font-weight:600;max-width:150px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${this.escapeHtml(fileName)}</span>
            <label style="font-size:11px;">Bright <input type="range" class="ph-bright" min="30" max="180" value="100" style="width:64px;vertical-align:middle;"></label>
            <label style="font-size:11px;">Contrast <input type="range" class="ph-contrast" min="40" max="180" value="100" style="width:64px;vertical-align:middle;"></label>
            <label style="font-size:11px;">Sat <input type="range" class="ph-sat" min="0" max="200" value="100" style="width:64px;vertical-align:middle;"></label>
            <button class="os-btn small ph-rotate" title="Rotate 90°">↻ 90°</button>
            <button class="os-btn small ph-fliph" title="Flip Horizontal">↔</button>
            <button class="os-btn small ph-flipv" title="Flip Vertical">↕</button>
            <button class="os-btn small ph-reset" title="Reset Adjustments">Reset</button>
            <button class="os-btn small primary ph-save-host" style="margin-left:auto;">💾 Save to Host</button>
            <button class="os-btn small ph-export">⬇️ PNG</button>
            <span class="ph-status" style="font-size:11px;color:#38bdf8;"></span>
          </div>
          <div class="ph-stage" style="flex:1;display:flex;align-items:center;justify-content:center;overflow:auto;background:rgba(0,0,0,0.35);padding:16px;">
            ${imgUrl ? `<img class="ph-img" src="${this.escapeAttr(imgUrl)}" crossorigin="anonymous" style="max-width:100%;max-height:100%;border-radius:8px;transition:transform 0.2s ease;" />` :
              `<div style="text-align:center;">
                 <div style="font-size:36px;margin-bottom:8px;">🎨</div>
                 <div style="opacity:0.75;font-size:13px;margin-bottom:12px;">Open any shared image from Host Storage to edit in Photo Studio.</div>
                 <button class="os-btn primary ph-open-empty-btn">📂 Browse Host Images</button>
               </div>`}
          </div>
        </div>
      `;

      const stage = container.querySelector('.ph-stage');
      const nameEl = container.querySelector('.ph-filename');
      const statusEl = container.querySelector('.ph-status');

      const applyFilter = () => {
        const img = container.querySelector('.ph-img');
        if (!img) return;
        img.style.filter = `brightness(${brightness}%) contrast(${contrast}%) saturate(${saturate}%)`;
        img.style.transform = `rotate(${rotation}deg) scale(${flipH}, ${flipV})`;
      };

      const renderCanvasBlob = (cb) => {
        const img = container.querySelector('.ph-img');
        if (!img || !img.naturalWidth) return;
        const canvas = document.createElement('canvas');
        const swap = rotation % 180 !== 0;
        canvas.width = swap ? img.naturalHeight : img.naturalWidth;
        canvas.height = swap ? img.naturalWidth : img.naturalHeight;
        const ctx = canvas.getContext('2d');
        ctx.filter = `brightness(${brightness}%) contrast(${contrast}%) saturate(${saturate}%)`;
        ctx.translate(canvas.width / 2, canvas.height / 2);
        ctx.rotate((rotation * Math.PI) / 180);
        ctx.scale(flipH, flipV);
        ctx.drawImage(img, -img.naturalWidth / 2, -img.naturalHeight / 2);
        cb(canvas);
      };

      const triggerOpenImage = () => {
        this.openHostFilePickerModal(container, {
          title: 'Select Image from Host Storage',
          allowedExts: ['png', 'jpg', 'jpeg', 'webp', 'gif', 'bmp'],
          initialDir: '/storage/emulated/0/Pictures'
        }, (file) => {
          filePath = file.path;
          fileName = file.name;
          imgUrl = this.withAuth(file.downloadUrl);
          if (nameEl) nameEl.textContent = file.name;
          stage.innerHTML = `<img class="ph-img" src="${this.escapeAttr(imgUrl)}" crossorigin="anonymous" style="max-width:100%;max-height:100%;border-radius:8px;transition:transform 0.2s ease;" />`;
          applyFilter();
        });
      };

      container.querySelector('.ph-open-btn')?.addEventListener('click', triggerOpenImage);
      container.querySelector('.ph-open-empty-btn')?.addEventListener('click', triggerOpenImage);
      container.querySelector('.ph-bright')?.addEventListener('input', (e) => { brightness = e.target.value; applyFilter(); });
      container.querySelector('.ph-contrast')?.addEventListener('input', (e) => { contrast = e.target.value; applyFilter(); });
      container.querySelector('.ph-sat')?.addEventListener('input', (e) => { saturate = e.target.value; applyFilter(); });
      container.querySelector('.ph-rotate')?.addEventListener('click', () => { rotation = (rotation + 90) % 360; applyFilter(); });
      container.querySelector('.ph-fliph')?.addEventListener('click', () => { flipH *= -1; applyFilter(); });
      container.querySelector('.ph-flipv')?.addEventListener('click', () => { flipV *= -1; applyFilter(); });
      container.querySelector('.ph-reset')?.addEventListener('click', () => {
        brightness = 100; contrast = 100; saturate = 100; rotation = 0; flipH = 1; flipV = 1;
        const b = container.querySelector('.ph-bright'); if (b) b.value = 100;
        const c = container.querySelector('.ph-contrast'); if (c) c.value = 100;
        const s = container.querySelector('.ph-sat'); if (s) s.value = 100;
        applyFilter();
      });

      container.querySelector('.ph-save-host')?.addEventListener('click', () => {
        renderCanvasBlob((canvas) => {
          statusEl.textContent = 'Saving to Host...';
          canvas.toBlob(async (blob) => {
            if (!blob) return;
            const outName = `edited_${fileName.replace(/\.[^.]+$/, '')}.png`;
            const targetDir = filePath ? filePath.substring(0, filePath.lastIndexOf('/')) : '/storage/emulated/0/Pictures';
            try {
              const url = this.withAuth(`/api/files/upload?name=${encodeURIComponent(outName)}&dir=${encodeURIComponent(targetDir)}`);
              const res = await fetch(url, {
                method: 'POST',
                headers: { 'Content-Type': 'image/png' },
                body: blob
              });
              const data = await res.json();
              statusEl.textContent = data.success ? `Saved: ${data.fileName}` : (data.error || 'Save failed');
            } catch (_) {
              statusEl.textContent = 'Save failed';
            }
          }, 'image/png');
        });
      });

      container.querySelector('.ph-export')?.addEventListener('click', () => {
        renderCanvasBlob((canvas) => {
          const a = document.createElement('a');
          a.href = canvas.toDataURL('image/png');
          a.download = `edited_${fileName.replace(/\.[^.]+$/, '')}.png`;
          a.click();
        });
      });
    }

    // 6. My Suite — File Converter (Real Host Native Conversion Engine + Auth + Folder Selector)
    renderFileConverterApp(winId, container, appData) {
      let currentFolder = '';
      container.innerHTML = `
        <div style="display:flex;flex-direction:column;height:100%;padding:16px;gap:12px;">
          <div style="display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:8px;">
            <div style="font-weight:700;font-size:14px;">Host File Converter</div>
            <div style="display:flex;gap:6px;flex-wrap:wrap;">
              <button class="os-btn small conv-dir-btn" data-dir="">Shared</button>
              <button class="os-btn small conv-dir-btn" data-dir="/storage/emulated/0/Download">Downloads</button>
              <button class="os-btn small conv-dir-btn" data-dir="/storage/emulated/0/Documents">Documents</button>
              <button class="os-btn small conv-dir-btn" data-dir="/storage/emulated/0/Pictures">Pictures</button>
              <button class="os-btn small conv-browse-btn">📂 Browse...</button>
            </div>
          </div>
          <div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap;">
            <select class="conv-file-select" style="flex:1;min-width:200px;background:rgba(255,255,255,0.08);color:inherit;border:1px solid rgba(255,255,255,0.15);border-radius:8px;padding:8px;font-size:12px;"></select>
            <select class="conv-target-select" style="width:130px;background:rgba(255,255,255,0.08);color:inherit;border:1px solid rgba(255,255,255,0.15);border-radius:8px;padding:8px;font-size:12px;"></select>
            <button class="os-btn primary conv-run-btn">Convert on Host</button>
          </div>
          <div class="conv-result glass-card" style="padding:14px;font-size:12px;opacity:0.85;">Select a host file and target format (.PNG, .JPG, .WEBP, .PDF, .HTML, .TXT, .CSV, .JSON) to convert directly on the Android host.</div>
        </div>
      `;

      const fileSel = container.querySelector('.conv-file-select');
      const targetSel = container.querySelector('.conv-target-select');
      const runBtn = container.querySelector('.conv-run-btn');
      const resultEl = container.querySelector('.conv-result');

      const loadTargets = async (path) => {
        targetSel.innerHTML = '<option value="">...</option>';
        if (!path) return;
        try {
          const res = await fetch(this.withAuth(`/api/suite/converter/targets?path=${encodeURIComponent(path)}`));
          const data = await res.json();
          const targets = data.targets || [];
          targetSel.innerHTML = targets.length
            ? targets.map(t => `<option value="${this.escapeAttr(t)}" ${t === data.defaultTarget ? 'selected' : ''}>.${this.escapeHtml(t.toUpperCase())}</option>`).join('')
            : '<option value="">Unsupported</option>';
        } catch (_) {
          targetSel.innerHTML = '<option value="">Error</option>';
        }
      };

      const loadFiles = async (dir = '') => {
        currentFolder = dir;
        try {
          const url = dir ? `/api/files/list?path=${encodeURIComponent(dir)}` : '/api/files/list';
          const res = await fetch(this.withAuth(url));
          const data = await res.json();
          let items = data.files || [];
          let list = items.filter(f => f.type === 'file');

          // If root only returned folders (e.g. Internal Storage / Downloads), automatically inspect the first folder or Downloads
          if (list.length === 0 && !dir) {
            const firstFolder = items.find(f => f.type === 'folder');
            const fallbackPath = firstFolder ? firstFolder.path : '/storage/emulated/0/Download';
            const subRes = await fetch(this.withAuth(`/api/files/list?path=${encodeURIComponent(fallbackPath)}`));
            const subData = await subRes.json();
            list = (subData.files || []).filter(f => f.type === 'file');
          }

          if (appData.filePath && !list.some(f => f.path === appData.filePath)) {
            list.unshift({ name: appData.fileName || 'Selected File', path: appData.filePath, type: 'file' });
          }
          if (list.length === 0) {
            fileSel.innerHTML = '<option value="">No files in folder — click "📂 Browse..." above</option>';
            targetSel.innerHTML = '<option value="">-</option>';
            return;
          }
          fileSel.innerHTML = list.map(f => `<option value="${this.escapeAttr(f.path)}" ${f.path === appData.filePath ? 'selected' : ''}>${this.escapeHtml(f.name)}</option>`).join('');
          loadTargets(fileSel.value);
        } catch (_) {}
      };

      container.querySelectorAll('.conv-dir-btn').forEach(btn => {
        btn.addEventListener('click', () => loadFiles(btn.getAttribute('data-dir') || ''));
      });
      container.querySelector('.conv-browse-btn')?.addEventListener('click', () => {
        this.openHostFilePickerModal(container, { title: 'Select File to Convert' }, (file) => {
          appData.filePath = file.path;
          appData.fileName = file.name;
          const exists = Array.from(fileSel.options).some(o => o.value === file.path);
          if (!exists) {
            const opt = document.createElement('option');
            opt.value = file.path;
            opt.textContent = file.name;
            fileSel.prepend(opt);
          }
          fileSel.value = file.path;
          loadTargets(file.path);
        });
      });

      fileSel.addEventListener('change', () => loadTargets(fileSel.value));
      runBtn.addEventListener('click', async () => {
        const path = fileSel.value;
        const targetFormat = targetSel.value;
        if (!path || !targetFormat) return;
        resultEl.textContent = 'Converting on Android host...';
        try {
          const res = await fetch(this.withAuth('/api/suite/converter/run'), {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ path, targetFormat })
          });
          const data = await res.json();
          if (data.success) {
            const authDl = this.withAuth(data.downloadUrl);
            resultEl.innerHTML = `Converted: <strong>${this.escapeHtml(data.outputName)}</strong> — <a href="${this.escapeAttr(authDl)}" download="${this.escapeAttr(data.outputName)}" class="os-btn small primary" style="margin-left:8px;text-decoration:none;">⬇️ Download Result</a>`;
          } else {
            resultEl.textContent = `Conversion failed: ${data.error || 'Unknown error'}`;
          }
        } catch (_) {
          resultEl.textContent = 'Conversion request failed.';
        }
      });

      loadFiles(currentFolder);
    }

    // 7. SyncPlay Frame-Accurate Synchronized Media Stage (Locked Fullscreen, Minimizable, Non-Closable)
    renderSyncPlayApp(winId, container) {
      this.cleanupWindowResources(winId);
      container.innerHTML = `
        <div class="syncplay-stage" style="display:flex;flex-direction:column;height:100%;background:#090b10;color:#f8fafc;">
          <div style="display:flex;align-items:center;gap:10px;padding:8px 14px;background:rgba(255,255,255,0.04);border-bottom:1px solid rgba(255,255,255,0.08);">
            <span class="sp-title" style="font-weight:700;font-size:13px;">SyncPlay</span>
            <span class="sp-sync-badge" style="font-size:11px;padding:2px 8px;border-radius:999px;background:rgba(16,185,129,0.2);color:#6ee7b7;">Connecting...</span>
            <div class="sp-auth-box" style="margin-left:auto;display:none;gap:6px;align-items:center;">
              <input class="sp-pin-input" placeholder="6-digit PIN" style="width:110px;padding:4px 8px;border-radius:6px;background:rgba(255,255,255,0.1);border:1px solid rgba(255,255,255,0.18);color:#fff;font-size:12px;" />
              <button class="os-btn small primary sp-auth-btn">Unlock</button>
            </div>
          </div>
          <div class="sp-media-box" style="flex:1;display:flex;align-items:center;justify-content:center;position:relative;overflow:hidden;">
            <video class="sp-video" playsinline style="width:100%;height:100%;object-fit:contain;display:none;"></video>
            <audio class="sp-audio" style="display:none;"></audio>
            <div class="sp-idle" style="text-align:center;opacity:0.75;padding:24px;">Waiting for Host SyncPlay media...</div>
          </div>
        </div>
      `;

      const titleEl = container.querySelector('.sp-title');
      const badgeEl = container.querySelector('.sp-sync-badge');
      const authBox = container.querySelector('.sp-auth-box');
      const pinInput = container.querySelector('.sp-pin-input');
      const authBtn = container.querySelector('.sp-auth-btn');
      const videoEl = container.querySelector('.sp-video');
      const audioEl = container.querySelector('.sp-audio');
      const idleEl = container.querySelector('.sp-idle');

      const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
      const host = window.location.host || 'localhost:8080';
      const spWs = new WebSocket(`${proto}//${host}/ws/syncplay`);
      this.syncPlaySockets.set(winId, spWs);

      let clockOffsetMs = 0;
      let loadedStreamUrl = '';
      let pingTimer = null;

      const getActiveMedia = (isVideo) => (isVideo ? videoEl : audioEl);

      const applySyncFrame = (st) => {
        if (!st || !st.isActive) {
          idleEl.style.display = 'block';
          videoEl.style.display = 'none';
          videoEl.pause();
          audioEl.pause();
          badgeEl.textContent = 'Idle';
          return;
        }

        if (st.authenticated === false) {
          authBox.style.display = 'flex';
          badgeEl.textContent = 'PIN Required';
          idleEl.style.display = 'block';
          idleEl.textContent = 'Enter the Host SyncPlay PIN above to synchronize playback.';
          return;
        }

        authBox.style.display = 'none';
        titleEl.textContent = st.mediaFileName || 'SyncPlay';
        const mediaEl = getActiveMedia(st.isVideo);
        const otherEl = getActiveMedia(!st.isVideo);
        otherEl.pause();
        otherEl.style.display = 'none';

        if (st.streamUrl && loadedStreamUrl !== st.streamUrl) {
          loadedStreamUrl = st.streamUrl;
          mediaEl.src = st.streamUrl;
          mediaEl.load();
        }

        if (st.isVideo) {
          idleEl.style.display = 'none';
          videoEl.style.display = 'block';
        } else {
          videoEl.style.display = 'none';
          idleEl.style.display = 'block';
          idleEl.innerHTML = `<div style="font-size:40px;margin-bottom:8px;">🎵</div><div style="font-weight:700;font-size:16px;">${this.escapeHtml(st.mediaFileName)}</div>`;
        }

        // Apply audio routing policy (mute receiver if Host-only audio selected)
        const audioRoute = this.serverState.adminConfig.audioRoute || 'receiver';
        mediaEl.muted = audioRoute === 'host';
        mediaEl.playbackRate = st.playbackSpeed || 1.0;

        const estServerNow = Date.now() + clockOffsetMs;
        const waitMs = Math.max(0, (st.executeAtServerEpochMs || 0) - estServerNow);
        const targetSec = Math.max(0, (st.livePositionMs || 0) / 1000);

        const execute = () => {
          if (Math.abs((mediaEl.currentTime || 0) - targetSec) > 0.18) {
            try { mediaEl.currentTime = targetSec; } catch (_) {}
          }
          if (st.isPlaying) {
            mediaEl.play().catch(() => {});
            badgeEl.textContent = `Synced Playing • ${(st.playbackSpeed || 1).toFixed(2)}x`;
          } else {
            mediaEl.pause();
            badgeEl.textContent = 'Synced Paused';
          }
        };

        if (waitMs > 8 && waitMs < 1500) {
          try { mediaEl.currentTime = Math.max(0, (st.basePositionMs || 0) / 1000); } catch (_) {}
          setTimeout(execute, waitMs);
        } else {
          execute();
        }
      };

      spWs.onopen = () => {
        badgeEl.textContent = 'Connected';
        pingTimer = setInterval(() => {
          if (spWs.readyState === WebSocket.OPEN) {
            spWs.send(JSON.stringify({
              type: 'PING',
              clientSendMs: Date.now(),
              lastRttMs: this.lastRtt,
              lastOffsetMs: clockOffsetMs,
              bufferReady: true
            }));
          }
        }, 2500);
        spWs.send(JSON.stringify({ type: 'PING', clientSendMs: Date.now(), bufferReady: true }));
      };

      spWs.onmessage = (ev) => {
        try {
          const msg = JSON.parse(ev.data);
          if (msg.type === 'PONG') {
            const t4 = Date.now();
            const rtt = Math.max(0, (t4 - msg.clientSendMs) - ((msg.serverSendMs || 0) - (msg.serverRecvMs || 0)));
            clockOffsetMs = Math.round(((msg.serverRecvMs - msg.clientSendMs) + (msg.serverSendMs - t4)) / 2);
            this.lastRtt = rtt;
          } else if (msg.type === 'AUTH_RESULT') {
            badgeEl.textContent = msg.authenticated ? 'Unlocked' : 'Invalid PIN';
          } else if (msg.isActive !== undefined) {
            applySyncFrame(msg);
          }
        } catch (_) {}
      };

      spWs.onclose = () => {
        if (pingTimer) clearInterval(pingTimer);
      };

      authBtn.addEventListener('click', () => {
        if (spWs.readyState === WebSocket.OPEN) {
          spWs.send(JSON.stringify({ type: 'AUTH', passcode: pinInput.value.trim(), name: 'OmniOS Display' }));
        }
      });
    }

    // 8. Video Player (Subtitles, Playback Speed, Fit Mode, Resume Position & Codec Fallback)
    renderVideoPlayerApp(winId, container, appData) {
      let rawPath = appData.filePath || '';
      let src = appData.videoSrc ? this.withAuth(appData.videoSrc) : '';
      let currentTitle = appData.fileName || 'OmniOS Cinema';
      let fitMode = 'contain';
      let playbackRate = 1.0;
      const muted = (this.serverState.adminConfig.audioRoute || 'receiver') === 'host' ? 'muted' : '';

      const extractRawPath = (urlStr) => {
        if (rawPath) return rawPath;
        try {
          const u = new URL(urlStr, window.location.origin);
          return u.searchParams.get('path') || '';
        } catch (_) {
          return '';
        }
      };

      const renderPlayer = () => {
        const activePath = extractRawPath(src);
        const subtitleUrl = activePath ? this.withAuth(`/api/files/subtitle?path=${encodeURIComponent(activePath)}`) : '';

        container.innerHTML = `
          <div class="media-player-root video-theme" style="display:flex;flex-direction:column;height:100%;">
            <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;padding:8px 12px;background:rgba(0,0,0,0.55);border-bottom:1px solid rgba(255,255,255,0.08);flex-wrap:wrap;">
              <div style="display:flex;align-items:center;gap:8px;min-width:0;flex:1;">
                <button class="os-btn small vp-open-btn">📂 Open Video</button>
                <span style="font-size:12px;font-weight:600;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${this.escapeHtml(currentTitle)}</span>
              </div>
              <div style="display:flex;align-items:center;gap:6px;">
                <select class="os-select vp-speed-select" style="font-size:11px;padding:3px 8px;border-radius:6px;background:rgba(255,255,255,0.08);color:#fff;border:1px solid rgba(255,255,255,0.14);">
                  <option value="0.5">0.5x</option>
                  <option value="0.75">0.75x</option>
                  <option value="1" selected>1.0x</option>
                  <option value="1.25">1.25x</option>
                  <option value="1.5">1.5x</option>
                  <option value="2">2.0x</option>
                </select>
                <button class="os-btn small vp-fit-btn" title="Toggle Aspect Fit">Fit: Contain</button>
              </div>
            </div>
            <div class="media-screen" style="position:relative;flex:1;display:flex;align-items:center;justify-content:center;background:#000;min-height:0;">
              ${src ? `
                <video src="${this.escapeAttr(src)}" controls autoplay ${muted} crossorigin="anonymous" class="media-video-element" style="width:100%;height:100%;object-fit:${fitMode};">
                  ${subtitleUrl ? `<track kind="subtitles" label="Subtitles" srclang="en" src="${this.escapeAttr(subtitleUrl)}" default />` : ''}
                </video>
                <div class="vp-codec-fallback hidden" style="position:absolute;inset:0;display:none;flex-direction:column;align-items:center;justify-content:center;background:rgba(10,14,24,0.92);padding:24px;text-align:center;gap:10px;">
                  <div style="font-size:34px;">⚠️</div>
                  <div style="font-weight:700;font-size:14px;">Browser Codec Unsupported (HEVC / AC3 / DTS)</div>
                  <div style="font-size:12px;opacity:0.78;max-width:360px;">This browser cannot natively decode the container or audio stream. You can download the stream or play it on the Host device.</div>
                  <div style="display:flex;gap:8px;margin-top:6px;">
                    <a href="${this.escapeAttr(src)}" download="${this.escapeAttr(currentTitle)}" class="os-btn primary" style="text-decoration:none;">⬇ Download File</a>
                    <button class="os-btn vp-retry-btn">↻ Retry Stream</button>
                  </div>
                </div>
              ` : `
                <div class="empty-media-state" style="text-align:center;padding:24px;">
                  <div class="empty-icon" style="font-size:40px;margin-bottom:8px;">🎬</div>
                  <div class="empty-title" style="font-weight:700;margin-bottom:6px;">OmniOS Video Player</div>
                  <div class="empty-desc" style="font-size:12px;opacity:0.75;margin-bottom:14px;">Select any video file from Host Storage with automatic subtitle & resume support</div>
                  <button class="os-btn primary vp-open-empty-btn">📂 Browse Host Videos</button>
                </div>
              `}
            </div>
          </div>
        `;

        const videoEl = container.querySelector('.media-video-element');
        const fallbackEl = container.querySelector('.vp-codec-fallback');
        const speedSelect = container.querySelector('.vp-speed-select');
        const fitBtn = container.querySelector('.vp-fit-btn');

        if (videoEl) {
          const storageKey = `omnios_vp_pos_${activePath || currentTitle}`;
          videoEl.addEventListener('loadedmetadata', () => {
            videoEl.playbackRate = playbackRate;
            const savedPos = parseFloat(localStorage.getItem(storageKey) || '0');
            if (savedPos > 3 && savedPos < (videoEl.duration || 0) - 5) {
              videoEl.currentTime = savedPos;
            }
          });
          videoEl.addEventListener('timeupdate', () => {
            if (videoEl.currentTime > 2) {
              try { localStorage.setItem(storageKey, String(Math.floor(videoEl.currentTime))); } catch (_) {}
            }
          });
          videoEl.addEventListener('error', () => {
            if (fallbackEl) {
              fallbackEl.classList.remove('hidden');
              fallbackEl.style.display = 'flex';
            }
          });
        }

        speedSelect?.addEventListener('change', (e) => {
          playbackRate = parseFloat(e.target.value) || 1.0;
          if (videoEl) videoEl.playbackRate = playbackRate;
        });

        fitBtn?.addEventListener('click', () => {
          fitMode = fitMode === 'contain' ? 'cover' : fitMode === 'cover' ? 'fill' : 'contain';
          fitBtn.textContent = `Fit: ${fitMode.charAt(0).toUpperCase() + fitMode.slice(1)}`;
          if (videoEl) videoEl.style.objectFit = fitMode;
        });

        container.querySelector('.vp-retry-btn')?.addEventListener('click', () => {
          if (fallbackEl) fallbackEl.style.display = 'none';
          if (videoEl) {
            videoEl.load();
            videoEl.play().catch(() => {});
          }
        });

        const openVideoPicker = () => {
          this.openHostFilePickerModal(container, {
            title: 'Select Video from Host Storage',
            allowedExts: ['mp4', 'mkv', 'webm', 'mov', 'avi', 'm4v'],
            initialDir: '/storage/emulated/0/Movies'
          }, (file) => {
            rawPath = file.path || '';
            src = this.withAuth(file.downloadUrl);
            currentTitle = file.name;
            renderPlayer();
          });
        };
        container.querySelector('.vp-open-btn')?.addEventListener('click', openVideoPicker);
        container.querySelector('.vp-open-empty-btn')?.addEventListener('click', openVideoPicker);
      };
      renderPlayer();
    }

    // 9. Audio Player (Persistent Background AudioEngine + ID3 Metadata + Cover Art + LRC Lyrics)
    renderAudioPlayerApp(winId, container, appData) {
      if (!OmniOS.AudioEngine) {
        const globalAudio = document.createElement('audio');
        globalAudio.id = 'omnios-persistent-audio';
        globalAudio.crossOrigin = 'anonymous';
        globalAudio.style.display = 'none';
        document.body.appendChild(globalAudio);
        OmniOS.AudioEngine = {
          audio: globalAudio,
          track: { title: 'OmniOS Audio', artist: 'Select a track from Host Storage', album: '', coverUrl: '', lyrics: [], rawPath: '', src: '' },
          playlist: [],
          listeners: new Set(),
          notify() {
            this.listeners.forEach(fn => { try { fn(); } catch (_) {} });
          }
        };
        globalAudio.addEventListener('timeupdate', () => OmniOS.AudioEngine.notify());
        globalAudio.addEventListener('play', () => OmniOS.AudioEngine.notify());
        globalAudio.addEventListener('pause', () => OmniOS.AudioEngine.notify());
      }

      const engine = OmniOS.AudioEngine;
      const muted = (this.serverState.adminConfig.audioRoute || 'receiver') === 'host';
      engine.audio.muted = muted;

      const loadTrackFromSrc = async (rawSrc, fallbackTitle, explicitPath = '') => {
        const authSrc = this.withAuth(rawSrc);
        let filePath = explicitPath;
        if (!filePath) {
          try {
            const u = new URL(authSrc, window.location.origin);
            filePath = u.searchParams.get('path') || '';
          } catch (_) {}
        }

        engine.track = {
          title: fallbackTitle || 'Audio Track',
          artist: 'Host Audio Stream',
          album: '',
          coverUrl: '',
          lyrics: [],
          rawPath: filePath,
          src: authSrc
        };
        if (engine.audio.src !== new URL(authSrc, window.location.origin).href) {
          engine.audio.src = authSrc;
          engine.audio.play().catch(() => {});
        }
        renderAudio();

        if (filePath) {
          try {
            const res = await fetch(this.withAuth(`/api/files/audio-meta?path=${encodeURIComponent(filePath)}`));
            if (res.ok) {
              const meta = await res.json();
              engine.track.title = meta.title || engine.track.title;
              engine.track.artist = meta.artist || engine.track.artist;
              engine.track.album = meta.album || '';
              engine.track.coverUrl = meta.hasCover && meta.coverUrl ? this.withAuth(meta.coverUrl) : '';
              if (meta.lyrics) {
                engine.track.lyrics = meta.lyrics.split(/\r?\n/).map(line => {
                  const m = line.match(/\[(\d+):(\d+(?:\.\d+)?)\](.*)/);
                  if (m) return { sec: parseInt(m[1], 10) * 60 + parseFloat(m[2]), text: m[3].trim() };
                  return { sec: -1, text: line.trim() };
                }).filter(l => l.text);
              }
              renderAudio();
            }
          } catch (_) {}
        }
      };

      const renderAudio = () => {
        const t = engine.track;
        const isPlaying = !engine.audio.paused && Boolean(t.src);
        container.innerHTML = `
          <div class="media-player-root audio-theme p-5" style="display:flex;flex-direction:column;align-items:center;justify-content:space-between;height:100%;gap:12px;">
            <div style="display:flex;align-items:center;gap:14px;width:100%;max-width:460px;">
              <div style="width:78px;height:78px;border-radius:16px;overflow:hidden;flex-shrink:0;background:rgba(255,255,255,0.06);display:flex;align-items:center;justify-content:center;border:1px solid rgba(255,255,255,0.12);">
                ${t.coverUrl
                  ? `<img src="${this.escapeAttr(t.coverUrl)}" style="width:100%;height:100%;object-fit:cover;" alt="Cover" />`
                  : `<div class="vinyl-disc" style="width:54px;height:54px;"></div>`}
              </div>
              <div style="min-width:0;flex:1;">
                <h3 style="font-size:15px;font-weight:700;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${this.escapeHtml(t.title)}</h3>
                <p style="font-size:12px;opacity:0.78;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${this.escapeHtml(t.artist)}</p>
                ${t.album ? `<p style="font-size:11px;opacity:0.55;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${this.escapeHtml(t.album)}</p>` : ''}
                <span style="display:inline-block;margin-top:4px;font-size:10px;padding:2px 8px;border-radius:999px;background:rgba(56,189,248,0.16);color:#38bdf8;">
                  ${isPlaying ? '▶ Playing in Background Engine' : '⏸ Ready'}
                </span>
              </div>
            </div>

            <div class="ap-lyrics-box" style="width:100%;max-width:460px;flex:1;min-height:48px;max-height:110px;overflow-y:auto;padding:8px 12px;border-radius:10px;background:rgba(0,0,0,0.28);font-size:12px;text-align:center;display:flex;flex-direction:column;justify-content:center;">
              ${t.lyrics && t.lyrics.length > 0
                ? t.lyrics.map((l, idx) => `<div class="ap-lyric-line" data-idx="${idx}" style="padding:2px 0;opacity:0.75;">${this.escapeHtml(l.text)}</div>`).join('')
                : '<div style="opacity:0.5;font-size:11px;">Background music stays active even if you minimize or close this window.</div>'}
            </div>

            <div style="width:100%;max-width:460px;display:flex;flex-direction:column;gap:8px;">
              <div style="display:flex;align-items:center;gap:8px;">
                <span class="ap-cur-time" style="font-size:11px;font-family:monospace;width:38px;">0:00</span>
                <input type="range" min="0" max="100" value="0" class="ap-seek-slider" style="flex:1;" />
                <span class="ap-dur-time" style="font-size:11px;font-family:monospace;width:38px;text-align:right;">0:00</span>
              </div>
              <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
                <button class="os-btn ap-play-btn">${isPlaying ? '⏸ Pause' : '▶ Play'}</button>
                <button class="os-btn primary ap-open-btn">📂 Browse Host Music</button>
              </div>
            </div>
          </div>
        `;

        const playBtn = container.querySelector('.ap-play-btn');
        const seekSlider = container.querySelector('.ap-seek-slider');
        const curTimeEl = container.querySelector('.ap-cur-time');
        const durTimeEl = container.querySelector('.ap-dur-time');

        const formatSec = (s) => {
          if (!isFinite(s) || s < 0) return '0:00';
          const m = Math.floor(s / 60);
          const sec = Math.floor(s % 60);
          return `${m}:${sec < 10 ? '0' : ''}${sec}`;
        };

        const syncProgress = () => {
          const cur = engine.audio.currentTime || 0;
          const dur = engine.audio.duration || 0;
          if (curTimeEl) curTimeEl.textContent = formatSec(cur);
          if (durTimeEl) durTimeEl.textContent = formatSec(dur);
          if (seekSlider && dur > 0) {
            seekSlider.value = String(Math.round((cur / dur) * 100));
          }
          if (playBtn) {
            playBtn.textContent = engine.audio.paused ? '▶ Play' : '⏸ Pause';
          }
        };

        syncProgress();
        engine.listeners.clear();
        engine.listeners.add(syncProgress);

        playBtn?.addEventListener('click', () => {
          if (!engine.track.src) return;
          if (engine.audio.paused) {
            engine.audio.play().catch(() => {});
          } else {
            engine.audio.pause();
          }
          syncProgress();
        });

        seekSlider?.addEventListener('input', (e) => {
          const dur = engine.audio.duration || 0;
          if (dur > 0) {
            engine.audio.currentTime = (parseFloat(e.target.value) / 100) * dur;
          }
        });

        container.querySelector('.ap-open-btn')?.addEventListener('click', () => {
          this.openHostFilePickerModal(container, {
            title: 'Select Audio Track from Host Storage',
            allowedExts: ['mp3', 'wav', 'flac', 'm4a', 'ogg', 'aac'],
            initialDir: '/storage/emulated/0/Music'
          }, (file) => {
            loadTrackFromSrc(file.downloadUrl, file.name, file.path || '');
          });
        });
      };

      if (appData.audioSrc) {
        loadTrackFromSrc(appData.audioSrc, appData.currentTrack?.title || appData.fileName || 'Audio Track', appData.filePath || '');
      } else {
        renderAudio();
      }
    }

    // 10. PDF Viewer (Auth + In-App Host PDF Picker)
    renderPdfViewerApp(winId, container, appData) {
      let pdfUrl = appData.pdfUrl ? this.withAuth(appData.pdfUrl) : '';
      let fileName = appData.fileName || 'Document.pdf';

      const renderPdf = () => {
        container.innerHTML = `
          <div style="display:flex;flex-direction:column;height:100%;">
            <div style="display:flex;align-items:center;gap:8px;padding:8px 12px;border-bottom:1px solid rgba(255,255,255,0.08);">
              <button class="os-btn small pdf-open-btn">📂 Open Host PDF</button>
              <span style="font-size:12px;font-weight:600;">${this.escapeHtml(fileName)}</span>
            </div>
            <div style="flex:1;min-height:0;">
              ${pdfUrl
                ? `<iframe src="${this.escapeAttr(pdfUrl)}" style="width:100%;height:100%;border:none;background:#1e293b;"></iframe>`
                : `<div style="height:100%;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:12px;padding:24px;text-align:center;">
                     <div style="font-size:36px;">📄</div>
                     <div style="font-size:13px;opacity:0.75;">Open any PDF from Host Storage to view it here.</div>
                     <button class="os-btn primary pdf-open-empty-btn">📂 Browse Host PDFs</button>
                   </div>`}
            </div>
          </div>
        `;
        const openPdfPicker = () => {
          this.openHostFilePickerModal(container, {
            title: 'Select PDF Document from Host Storage',
            allowedExts: ['pdf'],
            initialDir: '/storage/emulated/0/Documents'
          }, (file) => {
            pdfUrl = this.withAuth(file.downloadUrl);
            fileName = file.name;
            renderPdf();
          });
        };
        container.querySelector('.pdf-open-btn')?.addEventListener('click', openPdfPicker);
        container.querySelector('.pdf-open-empty-btn')?.addEventListener('click', openPdfPicker);
      };
      renderPdf();
    }

    // 11. Terminal (Read-Only Host Shell Commands + Theme & File Launchers)
    renderTerminalApp(winId, container) {
      let cwd = '/storage/emulated/0';
      container.innerHTML = `
        <div class="terminal-root font-mono p-4 bg-black text-green-400 h-full flex flex-col">
          <div class="terminal-output flex-1 overflow-y-auto mb-2 text-xs leading-5">
            <div>OmniOS Continuum Shell (Read-Only Host File Bridge)</div>
            <div>Type 'help' for available commands (ls, cd, pwd, cat, find, df, open, theme, stats, clear).</div>
          </div>
          <div class="terminal-input-line flex items-center gap-2">
            <span class="text-blue-400 terminal-prompt">host@omnios:${cwd}$</span>
            <input type="text" class="terminal-input flex-1 bg-transparent border-none text-green-400 outline-none text-xs font-mono" />
          </div>
        </div>
      `;

      const input = container.querySelector('.terminal-input');
      const output = container.querySelector('.terminal-output');
      const promptEl = container.querySelector('.terminal-prompt');

      const appendLine = (text, cls = 'text-gray-300') => {
        const div = document.createElement('div');
        div.className = cls;
        div.style.whiteSpace = 'pre-wrap';
        div.textContent = text;
        output.appendChild(div);
        output.scrollTop = output.scrollHeight;
      };

      const resolvePath = (arg) => {
        if (!arg || arg === '.') return cwd;
        if (arg === '~') return '/storage/emulated/0';
        if (arg === '..') {
          const idx = cwd.lastIndexOf('/');
          return idx > 0 ? cwd.substring(0, idx) : '/';
        }
        if (arg.startsWith('/')) return arg;
        return `${cwd.replace(/\/$/, '')}/${arg}`;
      };

      input?.addEventListener('keydown', async (e) => {
        if (e.key !== 'Enter') return;
        const raw = input.value.trim();
        input.value = '';
        if (!raw) return;
        appendLine(`host@omnios:${cwd}$ ${raw}`, 'text-green-400');

        const parts = raw.split(/\s+/);
        const cmd = parts[0].toLowerCase();
        const arg = parts.slice(1).join(' ');

        if (cmd === 'help') {
          appendLine('Commands:\n  ls [dir]        List directory contents\n  cd <dir>        Change directory\n  pwd             Print working directory\n  cat <file>      View text file contents\n  find <query>    Search files on Host\n  open <file>     Open file in OmniOS desktop window\n  theme <name>    Switch OS theme (dex, windows, macos, linux)\n  df / stats      Show Host memory, storage & battery diagnostics\n  status / apps   Show active OmniOS state\n  clear           Clear terminal output');
        } else if (cmd === 'pwd') {
          appendLine(cwd);
        } else if (cmd === 'cd') {
          const target = resolvePath(arg || '~');
          try {
            const res = await fetch(this.withAuth(`/api/files/list?path=${encodeURIComponent(target)}`));
            const data = await res.json();
            if (res.ok && data.currentPath) {
              cwd = data.currentPath;
              if (promptEl) promptEl.textContent = `host@omnios:${cwd}$`;
            } else {
              appendLine(`cd: ${data.error || 'Directory not accessible'}`, 'text-red-400');
            }
          } catch (err) {
            appendLine(`cd error: ${err.message}`, 'text-red-400');
          }
        } else if (cmd === 'ls') {
          const target = resolvePath(arg);
          try {
            const res = await fetch(this.withAuth(`/api/files/list?path=${encodeURIComponent(target)}`));
            const data = await res.json();
            if (res.ok && Array.isArray(data.files)) {
              const formatted = data.files.map(f => f.isDir ? `[DIR]  ${f.name}/` : `${String(f.sizeFormatted || '').padEnd(9, ' ')} ${f.name}`).join('\n');
              appendLine(formatted || '(empty directory)');
            } else {
              appendLine(`ls: ${data.error || 'Failed'}`, 'text-red-400');
            }
          } catch (err) {
            appendLine(`ls error: ${err.message}`, 'text-red-400');
          }
        } else if (cmd === 'cat') {
          if (!arg) { appendLine('Usage: cat <filename>', 'text-red-400'); return; }
          const target = resolvePath(arg);
          try {
            const res = await fetch(this.withAuth(`/api/suite/read?path=${encodeURIComponent(target)}`));
            const data = await res.json();
            if (res.ok && data.content !== undefined) {
              appendLine(String(data.content).slice(0, 4000));
            } else {
              appendLine(`cat: ${data.error || 'Cannot read file'}`, 'text-red-400');
            }
          } catch (err) {
            appendLine(`cat error: ${err.message}`, 'text-red-400');
          }
        } else if (cmd === 'find') {
          if (!arg) { appendLine('Usage: find <query>', 'text-red-400'); return; }
          try {
            const res = await fetch(this.withAuth(`/api/files/search?q=${encodeURIComponent(arg)}`));
            const data = await res.json();
            if (res.ok && Array.isArray(data.results)) {
              appendLine(data.results.map(r => r.path).join('\n') || 'No matching files.');
            }
          } catch (err) {
            appendLine(`find error: ${err.message}`, 'text-red-400');
          }
        } else if (cmd === 'open') {
          if (!arg) { appendLine('Usage: open <filename>', 'text-red-400'); return; }
          const target = resolvePath(arg);
          this.sendWindowAction({ action: 'open_shared_file', path: target });
          appendLine(`Opening ${target} on OmniOS desktop...`);
        } else if (cmd === 'theme') {
          const t = arg.toLowerCase();
          if (['dex', 'windows', 'macos', 'linux'].includes(t)) {
            this.sendAdminCommand({ cmd: 'set_theme', theme: t });
            appendLine(`Theme switched to ${t}`);
          } else {
            appendLine('Usage: theme <dex|windows|macos|linux>', 'text-red-400');
          }
        } else if (cmd === 'status') {
          appendLine(`OmniOS Online | Theme: ${this.serverState.adminConfig.theme} | Touch: ${this.serverState.adminConfig.touchInputEnabled ? 'ON' : 'LOCKED'} | Audio: ${this.serverState.adminConfig.audioRoute}`);
        } else if (cmd === 'apps') {
          appendLine(`Allowed Apps: ${(this.serverState.adminConfig.allowedApps || []).join(', ')}`);
        } else if (cmd === 'stats' || cmd === 'df') {
          const s = this.serverState.systemStats;
          appendLine(`CPU/Mem Load: ${s.cpu}% | RAM: ${s.ram} | Temp: ${s.temp}°C | Battery: ${s.battery}% (${s.charging ? 'Charging' : 'Battery'})`);
        } else if (cmd === 'clear') {
          output.innerHTML = '';
        } else {
          appendLine(`Unknown command: ${cmd}. Type 'help' for available commands.`, 'text-red-400');
        }
      });
    }

    // 12. System Monitor
    renderSystemMonitorApp(winId, container) {
      const stats = this.serverState.systemStats;
      container.innerHTML = `
        <div class="sysmon-root p-6">
          <h3 class="text-md font-bold mb-4">Host Diagnostics</h3>
          <div class="sysmon-grid grid grid-cols-2 gap-4">
            <div class="glass-card p-4"><div class="text-xs text-muted">Memory Load</div><div class="text-2xl font-bold sysmon-cpu">${stats.cpu}%</div></div>
            <div class="glass-card p-4"><div class="text-xs text-muted">RAM Allocated</div><div class="text-2xl font-bold sysmon-ram">${stats.ram}</div></div>
            <div class="glass-card p-4"><div class="text-xs text-muted">Device Temp</div><div class="text-2xl font-bold sysmon-temp">${stats.temp}°C</div></div>
            <div class="glass-card p-4"><div class="text-xs text-muted">Battery</div><div class="text-2xl font-bold sysmon-battery">${stats.battery}%</div></div>
          </div>
          <div class="mt-6 glass-card p-4">
            <div class="flex items-center justify-between text-sm">
              <span>Touch Gate</span>
              <span class="font-bold ${this.serverState.adminConfig.touchInputEnabled ? 'text-green-400' : 'text-red-400'}">
                ${this.serverState.adminConfig.touchInputEnabled ? 'ACTIVE' : 'LOCKED BY HOST'}
              </span>
            </div>
          </div>
        </div>
      `;
    }

    updateSystemMonitorView() {
      const win = this.dom.windowContainer?.querySelector('[data-app-id="sysmon"]');
      if (!win) return;
      const s = this.serverState.systemStats;
      const set = (sel, val) => { const el = win.querySelector(sel); if (el) el.textContent = val; };
      set('.sysmon-cpu', `${s.cpu}%`);
      set('.sysmon-ram', s.ram);
      set('.sysmon-temp', `${s.temp}°C`);
      set('.sysmon-battery', `${s.battery}%`);
    }

    updateSystemStatsTray() {
      const s = this.serverState.systemStats || {};
      const bars = Math.max(0, Math.min(4, Number(s.mobileBars ?? 4)));
      const netType = String(s.mobileType || 'LTE');
      const bat = Number(s.battery ?? 95);
      const charging = Boolean(s.charging);
      const batText = `${charging ? '⚡' : ''}${bat}%`;
      const carrier = s.carrierName ? `${s.carrierName} · ` : '';
      const dbm = (typeof s.mobileDbm === 'number' && s.mobileDbm < 0) ? ` (${s.mobileDbm} dBm)` : '';
      const tooltip = `Host Mobile: ${carrier}${netType} (${bars}/4 bars)${dbm} • Battery ${bat}%${charging ? ' (Charging)' : ''}`;

      const topBars = document.getElementById('topbar-sig-bars');
      const topType = document.getElementById('topbar-sig-type');
      const topBat = document.getElementById('topbar-sig-bat');
      const topPill = document.getElementById('topbar-signal-pill');
      if (topBars) topBars.setAttribute('data-bars', String(bars));
      if (topType) topType.textContent = netType;
      if (topBat) topBat.textContent = batText;
      if (topPill) topPill.setAttribute('title', tooltip);

      const tbBars = document.getElementById('tb-sig-bars');
      const tbType = document.getElementById('tb-sig-type');
      const tbBat = document.getElementById('tb-sig-bat');
      const tbPill = document.getElementById('tb-signal-pill');
      if (tbBars) tbBars.setAttribute('data-bars', String(bars));
      if (tbType) tbType.textContent = netType;
      if (tbBat) {
        const isDex = (document.documentElement.getAttribute('data-os') || 'dex') === 'dex';
        tbBat.textContent = isDex ? `${charging ? '⚡' : ''}${bat}` : batText;
        tbBat.classList.toggle('low', bat <= 20 && !charging);
        tbBat.classList.toggle('charging', charging);
      }
      if (tbPill) tbPill.setAttribute('title', tooltip);

      const ambNet = document.getElementById('dex-amb-net');
      const ambBat = document.getElementById('dex-amb-bat');
      if (ambNet) ambNet.textContent = netType;
      if (ambBat) ambBat.textContent = batText;
    }

    // 13. Settings App (Comprehensive Multi-Section Desktop Control Panel)
    renderSettingsApp(winId, container, appData = {}) {
      const config = this.serverState.adminConfig;
      const stats = this.serverState.systemStats || {};
      const activeTab = appData.activeTab || 'appearance';
      const audioRoute = config.audioRoute || 'receiver';

      const themesMeta = [
        { id: 'dex', name: 'OmniOS Desktop', desc: 'Floating dark glass taskbar, 9-dot app drawer & desktop navigation cluster' },
        { id: 'windows', name: 'Desktop 11', desc: 'Centered Fluent Mica taskbar, centered Start menu & Snap Assist' },
        { id: 'macos', name: 'FluidOS', desc: 'Frosted top menu bar, traffic-light window controls, Cosine-Lens dock & spring physics' },
        { id: 'linux', name: 'Workstation', desc: 'Top activity bar with rounded dark workstation chrome' }
      ];

      container.innerHTML = `
        <div class="settings-root" style="display:flex;height:100%;overflow:hidden;">
          <div class="settings-sidebar" style="width:210px;border-right:1px solid rgba(255,255,255,0.08);padding:14px 10px;display:flex;flex-direction:column;gap:4px;background:rgba(0,0,0,0.18);">
            <div style="font-size:11px;font-weight:700;text-transform:uppercase;letter-spacing:0.06em;opacity:0.55;padding:4px 10px 8px;">OmniOS Control Center</div>
            <button class="settings-tab-btn ${activeTab === 'appearance' ? 'active' : ''}" data-tab="appearance" style="text-align:left;padding:9px 12px;border-radius:9px;">🎨 OS Theme &amp; Desktop</button>
            <button class="settings-tab-btn ${activeTab === 'display' ? 'active' : ''}" data-tab="display" style="text-align:left;padding:9px 12px;border-radius:9px;">🖥️ Display &amp; Scaling</button>
            <button class="settings-tab-btn ${activeTab === 'dex' ? 'active' : ''}" data-tab="dex" style="text-align:left;padding:9px 12px;border-radius:9px;">🪟 DeX Multi-Window</button>
            <button class="settings-tab-btn ${activeTab === 'sound' ? 'active' : ''}" data-tab="sound" style="text-align:left;padding:9px 12px;border-radius:9px;">🔊 Audio Routing</button>
            <button class="settings-tab-btn ${activeTab === 'storage' ? 'active' : ''}" data-tab="storage" style="text-align:left;padding:9px 12px;border-radius:9px;">💾 Storage &amp; Uploads</button>
            <button class="settings-tab-btn ${activeTab === 'host' ? 'active' : ''}" data-tab="host" style="text-align:left;padding:9px 12px;border-radius:9px;">⚡ Host Diagnostics</button>
          </div>

          <div class="settings-pane" style="flex:1;overflow:auto;padding:20px 24px;">
            <!-- TAB 1: OS THEME & DESKTOP -->
            <div class="settings-tab-content ${activeTab === 'appearance' ? 'block' : 'hidden'}" id="tab-appearance">
              <h3 style="margin:0 0 14px;font-size:16px;font-weight:700;">Desktop OS Experience</h3>
              <div style="display:grid;grid-template-columns:repeat(auto-fill,minmax(210px,1fr));gap:10px;margin-bottom:20px;">
                ${themesMeta.map(t => `
                  <div class="glass-card theme-select-btn" data-theme="${t.id}" style="padding:14px;cursor:pointer;border:1.5px solid ${config.theme === t.id ? '#38bdf8' : 'rgba(255,255,255,0.09)'};background:${config.theme === t.id ? 'rgba(56,189,248,0.14)' : 'rgba(255,255,255,0.04)'};border-radius:12px;">
                    <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:6px;">
                      <strong style="font-size:13px;">${this.escapeHtml(t.name)}</strong>
                      ${config.theme === t.id ? '<span style="font-size:10px;background:#38bdf8;color:#000;padding:2px 7px;border-radius:99px;font-weight:700;">ACTIVE</span>' : ''}
                    </div>
                    <div style="font-size:11px;opacity:0.75;line-height:1.4;">${this.escapeHtml(t.desc)}</div>
                  </div>
                `).join('')}
              </div>

              <div class="glass-card" style="padding:14px 16px;margin-bottom:12px;display:flex;align-items:center;justify-content:space-between;">
                <div>
                  <div style="font-weight:600;font-size:13px;">Clean Homepage (Hide Desktop App Shortcuts)</div>
                  <div style="font-size:11px;opacity:0.7;">Keep the desktop wallpaper clean; launch apps from Start Menu / App Drawer</div>
                </div>
                <button class="os-btn small toggle-desktop-icons-btn ${!config.showDesktopIcons ? 'primary' : ''}">
                  ${config.showDesktopIcons ? 'Icons Visible' : 'Clean Homepage ✓'}
                </button>
              </div>

              <div class="glass-card" style="padding:14px 16px;display:flex;align-items:center;justify-content:space-between;">
                <div>
                  <div style="font-weight:600;font-size:13px;">Color Mode</div>
                  <div style="font-size:11px;opacity:0.7;">Switch between Deep Dark glass and Crisp Daylight surfaces</div>
                </div>
                <button class="os-btn small toggle-darkmode-btn">${this.serverState.quickPanel.darkMode ? '🌙 Dark Mode' : '☀️ Light Mode'}</button>
              </div>
            </div>

            <!-- TAB 2: DISPLAY & SCALING -->
            <div class="settings-tab-content ${activeTab === 'display' ? 'block' : 'hidden'}" id="tab-display">
              <h3 style="margin:0 0 14px;font-size:16px;font-weight:700;">Display, Scaling &amp; Eye Comfort</h3>

              <div class="glass-card" style="padding:14px 16px;margin-bottom:12px;">
                <div style="display:flex;justify-content:space-between;margin-bottom:8px;">
                  <span style="font-weight:600;font-size:13px;">Display Brightness</span>
                  <span class="settings-brightness-val font-mono" style="font-size:12px;color:#38bdf8;">${this.serverState.quickPanel.brightness || 100}%</span>
                </div>
                <input type="range" min="15" max="100" value="${this.serverState.quickPanel.brightness || 100}" class="settings-brightness-slider" style="width:100%;" />
              </div>

              <div class="glass-card" style="padding:14px 16px;margin-bottom:12px;display:flex;align-items:center;justify-content:space-between;">
                <div>
                  <div style="font-weight:600;font-size:13px;">Eye Comfort Shield (Night Light)</div>
                  <div style="font-size:11px;opacity:0.7;">Warm amber filter that reduces blue light during extended DeX sessions</div>
                </div>
                <button class="os-btn small toggle-nightlight-btn ${config.nightLightEnabled ? 'primary' : ''}">
                  ${config.nightLightEnabled ? '🌙 Active' : 'Off'}
                </button>
              </div>

              <div class="glass-card" style="padding:14px 16px;margin-bottom:12px;">
                <div style="display:flex;justify-content:space-between;margin-bottom:8px;">
                  <span style="font-weight:600;font-size:13px;">Desktop Text Scale</span>
                  <span class="settings-textscale-val font-mono" style="font-size:12px;color:#38bdf8;">${config.textScalePercent || 100}%</span>
                </div>
                <input type="range" min="80" max="160" step="5" value="${config.textScalePercent || 100}" class="settings-textscale-slider" style="width:100%;" />
              </div>

              <div class="glass-card" style="padding:14px 16px;margin-bottom:12px;">
                <div style="display:flex;justify-content:space-between;margin-bottom:8px;">
                  <span style="font-weight:600;font-size:13px;">UI &amp; Icon Density</span>
                  <span class="settings-uidensity-val font-mono" style="font-size:12px;color:#38bdf8;">${config.uiDensityPercent || 100}%</span>
                </div>
                <input type="range" min="85" max="150" step="5" value="${config.uiDensityPercent || 100}" class="settings-uidensity-slider" style="width:100%;" />
              </div>

              <div class="glass-card" style="padding:14px 16px;">
                <div style="display:flex;justify-content:space-between;margin-bottom:8px;">
                  <span style="font-weight:600;font-size:13px;">Host OLED Touchpad Pointer Speed</span>
                  <span class="settings-cursorspeed-val font-mono" style="font-size:12px;color:#38bdf8;">${config.cursorSpeedPercent || 100}%</span>
                </div>
                <input type="range" min="50" max="250" step="10" value="${config.cursorSpeedPercent || 100}" class="settings-cursorspeed-slider" style="width:100%;" />
              </div>
            </div>

            <!-- TAB 3: DEX MULTI-WINDOW -->
            <div class="settings-tab-content ${activeTab === 'dex' ? 'block' : 'hidden'}" id="tab-dex">
              <h3 style="margin:0 0 14px;font-size:16px;font-weight:700;">DeX Multi-Window &amp; Snap Assist</h3>
              <div style="display:flex;gap:10px;flex-wrap:wrap;margin-bottom:16px;">
                <button class="os-btn primary dex-tile-windows-btn">🪟 Tile Open Windows Side-by-Side</button>
                <button class="os-btn dex-min-all-btn">⬇️ Minimize All Windows</button>
              </div>
              <div class="glass-card" style="padding:14px 16px;margin-bottom:12px;">
                <div style="display:flex;justify-content:space-between;margin-bottom:8px;">
                  <span style="font-weight:600;font-size:13px;">Window Transition Speed</span>
                  <span class="anim-duration-val font-mono" style="font-size:12px;color:#38bdf8;">${config.animationDuration || 300}ms</span>
                </div>
                <input type="range" min="100" max="800" step="50" value="${config.animationDuration || 300}" class="anim-duration-slider" style="width:100%;" />
              </div>
              <div class="glass-card" style="padding:14px 16px;font-size:12px;line-height:1.6;opacity:0.85;">
                <strong>8-Way Resize &amp; Edge Snapping:</strong><br/>
                • Drag any of the <strong>8 window edges or corners</strong> to freely resize any app window.<br/>
                • Drag a window titlebar to the <strong>Left / Right edge</strong> for 50% split screen, <strong>4 screen corners</strong> for 25% quadrants, or <strong>Top edge</strong> to maximize.<br/>
                • Click 📌 in any window header to pin it Always-on-Top.
              </div>
            </div>

            <!-- TAB 4: AUDIO ROUTING -->
            <div class="settings-tab-content ${activeTab === 'sound' ? 'block' : 'hidden'}" id="tab-sound">
              <h3 style="margin:0 0 14px;font-size:16px;font-weight:700;">Audio Output Routing</h3>
              <div class="audio-route-group" style="display:flex;gap:10px;margin-bottom:16px;">
                <button class="audio-route-btn ${audioRoute === 'receiver' ? 'active' : ''}" data-audio="receiver" style="flex:1;padding:14px;border-radius:12px;">📺 Cast Display (Receiver)</button>
                <button class="audio-route-btn ${audioRoute === 'host' ? 'active' : ''}" data-audio="host" style="flex:1;padding:14px;border-radius:12px;">📱 Android Host Speaker</button>
                <button class="audio-route-btn ${audioRoute === 'both' ? 'active' : ''}" data-audio="both" style="flex:1;padding:14px;border-radius:12px;">🔊 Both Simultaneously</button>
              </div>
            </div>

            <!-- TAB 5: STORAGE & UPLOADS -->
            <div class="settings-tab-content ${activeTab === 'storage' ? 'block' : 'hidden'}" id="tab-storage">
              <h3 style="margin:0 0 14px;font-size:16px;font-weight:700;">Host Storage Access &amp; File Upload</h3>
              <div class="glass-card" style="padding:14px 16px;margin-bottom:12px;display:flex;align-items:center;justify-content:space-between;">
                <div>
                  <div style="font-weight:600;font-size:13px;">Full Host Internal Storage Access</div>
                  <div style="font-size:11px;opacity:0.7;">Browse all folders in /storage/emulated/0 directly inside OmniOS File Manager</div>
                </div>
                <button class="os-btn small toggle-fullstorage-btn ${config.fullStorageAccessEnabled ? 'primary' : ''}">
                  ${config.fullStorageAccessEnabled ? 'Full Storage Enabled ✓' : 'Restricted to Shared List'}
                </button>
              </div>
              <div class="glass-card" style="padding:16px;display:flex;align-items:center;justify-content:space-between;gap:12px;">
                <div>
                  <div style="font-weight:600;font-size:13px;">Upload Files from Cast Device to Host</div>
                  <div style="font-size:11px;opacity:0.7;">Uploaded files are saved directly to /storage/emulated/0/Download/OmniOS_Uploads</div>
                </div>
                <button class="os-btn primary settings-upload-file-btn">⬆️ Upload File to Host</button>
              </div>
            </div>

            <!-- TAB 6: HOST DIAGNOSTICS -->
            <div class="settings-tab-content ${activeTab === 'host' ? 'block' : 'hidden'}" id="tab-host">
              <h3 style="margin:0 0 14px;font-size:16px;font-weight:700;">Host Telemetry &amp; Policy</h3>
              <div style="display:grid;grid-template-columns:repeat(2,1fr);gap:10px;margin-bottom:14px;">
                <div class="glass-card" style="padding:12px;"><div style="font-size:11px;opacity:0.65;">Host Memory Load</div><div style="font-size:18px;font-weight:700;">${stats.cpu || 12}%</div></div>
                <div class="glass-card" style="padding:12px;"><div style="font-size:11px;opacity:0.65;">RAM Allocated</div><div style="font-size:18px;font-weight:700;">${this.escapeHtml(stats.ram || '2.4 / 8.0 GB')}</div></div>
                <div class="glass-card" style="padding:12px;"><div style="font-size:11px;opacity:0.65;">Battery Level</div><div style="font-size:18px;font-weight:700;">${stats.battery || 95}%</div></div>
                <div class="glass-card" style="padding:12px;"><div style="font-size:11px;opacity:0.65;">WebSocket RTT</div><div style="font-size:18px;font-weight:700;">${this.lastRtt}ms</div></div>
              </div>
              <div class="glass-card" style="padding:12px 14px;display:flex;justify-content:space-between;align-items:center;">
                <span style="font-size:12px;">Remote Touch &amp; OLED Trackpad Gate</span>
                <span class="badge ${config.touchInputEnabled ? 'badge-success' : 'badge-danger'}">${config.touchInputEnabled ? 'ACTIVE' : 'LOCKED'}</span>
              </div>
            </div>
          </div>
        </div>
      `;

      container.querySelectorAll('.settings-tab-btn').forEach(btn => {
        btn.addEventListener('click', () => {
          const tab = btn.getAttribute('data-tab');
          container.querySelectorAll('.settings-tab-btn').forEach(b => b.classList.remove('active'));
          btn.classList.add('active');
          container.querySelectorAll('.settings-tab-content').forEach(c => { c.classList.add('hidden'); c.classList.remove('block'); });
          const target = container.querySelector(`#tab-${tab}`);
          if (target) { target.classList.remove('hidden'); target.classList.add('block'); }
        });
      });

      container.querySelectorAll('.theme-select-btn').forEach(btn => {
        btn.addEventListener('click', () => {
          const nextTheme = btn.getAttribute('data-theme');
          this.serverState.adminConfig.theme = nextTheme;
          this.applyAdminConfig(this.serverState.adminConfig);
          this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_theme', theme: nextTheme });
        });
      });

      container.querySelector('.toggle-desktop-icons-btn')?.addEventListener('click', () => {
        const next = !this.serverState.adminConfig.showDesktopIcons;
        this.serverState.adminConfig.showDesktopIcons = next;
        this.renderDesktopShortcuts();
        this.patchOpenSettingsWindow();
        this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_show_desktop_icons', showDesktopIcons: next });
      });

      container.querySelector('.toggle-darkmode-btn')?.addEventListener('click', () => {
        const next = !this.serverState.quickPanel.darkMode;
        this.applyDarkMode(next);
        this.patchOpenSettingsWindow();
        this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_dark_mode', darkMode: next });
      });

      container.querySelector('.toggle-nightlight-btn')?.addEventListener('click', () => {
        const next = !this.serverState.adminConfig.nightLightEnabled;
        this.serverState.adminConfig.nightLightEnabled = next;
        this.applyAdminConfig(this.serverState.adminConfig);
        this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_night_light', nightLightEnabled: next });
      });

      container.querySelector('.toggle-fullstorage-btn')?.addEventListener('click', () => {
        const next = !this.serverState.adminConfig.fullStorageAccessEnabled;
        this.serverState.adminConfig.fullStorageAccessEnabled = next;
        this.patchOpenSettingsWindow();
        this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_full_storage', fullStorageAccessEnabled: next });
      });

      container.querySelector('.settings-upload-file-btn')?.addEventListener('click', () => {
        OmniOS.DesktopExtras?.triggerFileUploadDialog('');
      });

      container.querySelector('.dex-tile-windows-btn')?.addEventListener('click', () => {
        OmniOS.DesktopExtras?.tileOpenWindowsSideBySide();
      });

      container.querySelector('.dex-min-all-btn')?.addEventListener('click', () => {
        for (const [wId, win] of Object.entries(this.serverState.windows)) {
          if (!win.isMinimized) {
            this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'minimize', winId: wId });
          }
        }
      });

      const bSlider = container.querySelector('.settings-brightness-slider');
      const bVal = container.querySelector('.settings-brightness-val');
      if (bSlider) {
        bSlider.addEventListener('input', (e) => {
          const v = parseInt(e.target.value, 10);
          if (bVal) bVal.textContent = `${v}%`;
          this.applyBrightness(v);
        });
        bSlider.addEventListener('change', (e) => {
          this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_brightness', brightness: parseInt(e.target.value, 10) });
        });
      }

      const tsSlider = container.querySelector('.settings-textscale-slider');
      const tsVal = container.querySelector('.settings-textscale-val');
      if (tsSlider) {
        tsSlider.addEventListener('input', (e) => {
          const v = parseInt(e.target.value, 10);
          if (tsVal) tsVal.textContent = `${v}%`;
          document.documentElement.style.setProperty('--omnios-font-scale', String(v / 100));
        });
        tsSlider.addEventListener('change', (e) => {
          this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_text_scale', textScalePercent: parseInt(e.target.value, 10) });
        });
      }

      const uiSlider = container.querySelector('.settings-uidensity-slider');
      const uiVal = container.querySelector('.settings-uidensity-val');
      if (uiSlider) {
        uiSlider.addEventListener('input', (e) => {
          const v = parseInt(e.target.value, 10);
          if (uiVal) uiVal.textContent = `${v}%`;
          document.documentElement.style.setProperty('--omnios-ui-scale', String(v / 100));
        });
        uiSlider.addEventListener('change', (e) => {
          this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_ui_density', uiDensityPercent: parseInt(e.target.value, 10) });
        });
      }

      const csSlider = container.querySelector('.settings-cursorspeed-slider');
      const csVal = container.querySelector('.settings-cursorspeed-val');
      if (csSlider) {
        csSlider.addEventListener('input', (e) => {
          if (csVal) csVal.textContent = `${e.target.value}%`;
        });
        csSlider.addEventListener('change', (e) => {
          this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_cursor_speed', cursorSpeedPercent: parseInt(e.target.value, 10) });
        });
      }

      const animSlider = container.querySelector('.anim-duration-slider');
      const animVal = container.querySelector('.anim-duration-val');
      if (animSlider) {
        animSlider.addEventListener('input', (e) => { if (animVal) animVal.textContent = `${e.target.value}ms`; });
        animSlider.addEventListener('change', (e) => {
          this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_animation_duration', duration: parseInt(e.target.value, 10) });
        });
      }

      container.querySelectorAll('.audio-route-btn').forEach(btn => {
        btn.addEventListener('click', () => {
          this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_audio_route', route: btn.getAttribute('data-audio') });
        });
      });
    }

    patchOpenSettingsWindow() {
      const settingsWin = this.dom.windowContainer?.querySelector('[data-app-id="settings"]');
      if (settingsWin) {
        const bodyEl = settingsWin.querySelector('.win-body');
        if (bodyEl) this.renderSettingsApp(settingsWin.getAttribute('data-win-id'), bodyEl, {});
      }
    }

    /* ==========================================================================
       Dock, Launcher & Desktop Icons Rendering (Admin Whitelist Filtered)
       ========================================================================== */

    renderDock() {
      const dockApps = this.dom.dockApps || document.getElementById('dock-apps');
      if (!dockApps) return;
      const theme = document.documentElement.getAttribute('data-os') || this.serverState?.adminConfig?.theme || 'dex';
      const allowedSet = new Set(this.serverState?.adminConfig?.allowedApps || OMNIOS_APP_CATALOG.map(a => a.id));
      const runningAppIds = new Set(Object.values(this.serverState.windows).map(w => w.appId));

      const renderDockBtn = (app, iconSize = 30) => `
        <button class="dock-item" data-app-id="${app.id}" title="${this.escapeAttr(app.name)}">
          <div class="dock-icon-wrap">${this.getAppIconSvg(app.id, iconSize)}</div>
          <span class="dock-tooltip">${this.escapeHtml(app.name)}</span>
          <div class="dock-dot"></div>
        </button>
      `;

      if (theme === 'dex') {
        const pinnedIds = ['files', 'browser', 'office_viewer', 'settings'];
        const pinnedApps = pinnedIds
          .map(id => OMNIOS_APP_CATALOG.find(a => a.id === id))
          .filter(app => app && allowedSet.has(app.id));
        const pinnedSet = new Set(pinnedApps.map(a => a.id));
        const extraRunning = OMNIOS_APP_CATALOG.filter(app => runningAppIds.has(app.id) && !pinnedSet.has(app.id));

        dockApps.innerHTML = [
          pinnedApps.map(app => renderDockBtn(app, 28)).join(''),
          extraRunning.length > 0 ? '<span class="dock-sep" aria-hidden="true"></span>' : '',
          extraRunning.map(app => renderDockBtn(app, 28)).join('')
        ].join('');
      } else {
        const filtered = OMNIOS_APP_CATALOG.filter(app => runningAppIds.has(app.id));
        dockApps.innerHTML = filtered.map(app => renderDockBtn(app, 34)).join('');
      }

      dockApps.querySelectorAll('.dock-item').forEach(item => {
        item.addEventListener('click', (e) => {
          e.stopPropagation();
          this.closePopups();
          this.hideDockHoverPreview();
          item.classList.remove('dock-bounce');
          void item.offsetWidth;
          item.classList.add('dock-bounce');
          setTimeout(() => item.classList.remove('dock-bounce'), 640);
          this.handleDockAppClick(item.getAttribute('data-app-id'));
        });
        item.addEventListener('pointerenter', () => {
          this.scheduleDockHoverPreview(item, item.getAttribute('data-app-id'));
        });
        item.addEventListener('pointerleave', () => {
          this.clearDockHoverPreviewTimer();
        });
      });

      if (!this._dockMouseBound) {
        this._dockMouseBound = true;
        dockApps.addEventListener('pointermove', (e) => {
          const hitItem = e.target.closest?.('.dock-item') || null;
          this.applyFluidDockLens(e.clientX, e.clientY, hitItem);
        });
        dockApps.addEventListener('pointerleave', () => {
          this.resetFluidDockLens();
          this.hideDockHoverPreview();
        });
      }

      this.updateDockRunningIndicators();
    }

    /**
     * FluidWin Cosine-Lens Dock Magnification (macOS Dock only; DeX uses steady desktop icons):
     */
    applyFluidDockLens(cursorX, cursorY, hoveredItem = null) {
      const dockApps = this.dom.dockApps || document.getElementById('dock-apps');
      if (!dockApps) return;
      const theme = this.serverState?.adminConfig?.theme || 'dex';
      if (theme !== 'macos') return;

      this._dockLensActive = true;
      const R = 118;
      const maxBoost = theme === 'macos' ? 0.52 : 0.24;
      const items = dockApps.querySelectorAll('.dock-item');
      items.forEach(item => {
        const rect = item.getBoundingClientRect();
        const cx = rect.left + rect.width * 0.5;
        const d = Math.abs(cursorX - cx);
        if (d < R) {
          const factor = 0.5 * (1 + Math.cos(Math.PI * (d / R)));
          const scale = 1 + maxBoost * factor;
          const lift = -Math.round(12 * factor);
          item.style.transform = `translateY(${lift}px) scale(${scale.toFixed(3)})`;
          item.style.zIndex = String(Math.round(10 + factor * 20));
        } else {
          item.style.transform = '';
          item.style.zIndex = '';
        }
      });

      if (hoveredItem) {
        const appId = hoveredItem.getAttribute('data-app-id');
        if (this._lastPreviewHoverAppId !== appId) {
          this.scheduleDockHoverPreview(hoveredItem, appId);
        }
      } else {
        this.hideDockHoverPreview();
      }
    }

    resetFluidDockLens() {
      this._dockLensActive = false;
      const dockApps = this.dom.dockApps || document.getElementById('dock-apps');
      if (!dockApps) return;
      dockApps.querySelectorAll('.dock-item').forEach(item => {
        item.style.transform = '';
        item.style.zIndex = '';
      });
    }

    scheduleDockHoverPreview(itemEl, appId) {
      this.clearDockHoverPreviewTimer();
      this._lastPreviewHoverAppId = appId;
      this._dockPreviewTimer = setTimeout(() => {
        this.showDockHoverPreview(itemEl, appId);
      }, 500);
    }

    clearDockHoverPreviewTimer() {
      clearTimeout(this._dockPreviewTimer);
      this._dockPreviewTimer = null;
      this._lastPreviewHoverAppId = null;
    }

    showDockHoverPreview(itemEl, appId) {
      if (!itemEl || !appId) return;
      const matchingWins = Object.entries(this.serverState?.windows || {}).filter(([, w]) => w.appId === appId);
      if (matchingWins.length === 0) return;

      let card = document.getElementById('omnios-dock-preview-card');
      if (!card) {
        card = document.createElement('div');
        card.id = 'omnios-dock-preview-card';
        card.className = 'omnios-dock-preview-card hidden';
        document.body.appendChild(card);
      }

      const [winId, win] = matchingWins[0];
      const rect = itemEl.getBoundingClientRect();
      card.innerHTML = `
        <div class="dpc-header">
          <span class="dpc-icon">${this.getAppIconSvg(appId, 16)}</span>
          <span class="dpc-title">${this.escapeHtml(win.title || appId)}</span>
          <span class="dpc-state">${win.isMinimized ? 'Minimized' : 'Active'}</span>
        </div>
        <div class="dpc-stage">
          <div class="dpc-mini-chrome">
            <span class="dpc-dot r"></span><span class="dpc-dot y"></span><span class="dpc-dot g"></span>
          </div>
          <div class="dpc-preview-body">
            ${this.getAppIconSvg(appId, 36)}
            <span>Click to ${win.isMinimized ? 'Restore' : 'Focus'}</span>
          </div>
        </div>
      `;
      card.classList.remove('hidden');
      const cardW = 210;
      const left = Math.max(10, Math.min(window.innerWidth - cardW - 10, Math.round(rect.left + rect.width / 2 - cardW / 2)));
      const top = Math.max(12, Math.round(rect.top - 134));
      card.style.left = `${left}px`;
      card.style.top = `${top}px`;
      card.onclick = () => {
        this.hideDockHoverPreview();
        this.handleDockAppClick(appId);
      };
    }

    hideDockHoverPreview() {
      this.clearDockHoverPreviewTimer();
      const card = document.getElementById('omnios-dock-preview-card');
      if (card) card.classList.add('hidden');
    }

    renderLauncher() {
      const grid = this.dom.launcherGrid || document.getElementById('launcher-grid');
      if (!grid) return;
      const allowedApps = this.serverState.adminConfig.allowedApps || [];
      const filtered = OMNIOS_APP_CATALOG.filter(app => allowedApps.includes(app.id));

      grid.innerHTML = filtered.map(app => `
        <button class="launcher-app-tile" data-app-id="${app.id}">
          <div class="dock-icon-wrap">${this.getAppIconSvg(app.id, 44)}</div>
          <span class="launcher-app-name">${this.escapeHtml(app.name)}</span>
        </button>
      `).join('');

      grid.querySelectorAll('.launcher-app-tile').forEach(tile => {
        tile.addEventListener('click', (e) => {
          e.stopPropagation();
          const appId = tile.getAttribute('data-app-id');
          this.closePopups();
          this.handleDockAppClick(appId);
        });
      });

      OmniOS.OSMultitasking?.enhanceLauncher?.(this);
    }

    filterLauncherTiles(query) {
      if (OmniOS.OSMultitasking && OmniOS.OSMultitasking._launcherTab !== 'omnios') {
        OmniOS.OSMultitasking.enhanceLauncher(this);
        return;
      }
      const grid = this.dom.launcherGrid || document.getElementById('launcher-grid');
      if (!grid) return;
      const q = (query || '').trim().toLowerCase();
      grid.querySelectorAll('.launcher-app-tile').forEach(tile => {
        const name = (tile.querySelector('.launcher-app-name')?.textContent || '').toLowerCase();
        tile.classList.toggle('hidden', q.length > 0 && !name.includes(q));
      });
    }

    toggleLauncher() {
      const overlay = this.dom.launcherOverlay || document.getElementById('launcher-overlay');
      if (!overlay) return;
      const isHidden = overlay.classList.contains('hidden');
      this.closePopups();
      if (isHidden) {
        this.renderLauncher();
        overlay.classList.remove('hidden');
        const searchInput = document.getElementById('launcher-search-input');
        if (searchInput) {
          searchInput.value = '';
          this.filterLauncherTiles('');
        }
      }
    }

    handleDockAppClick(appId) {
      const existing = Object.entries(this.serverState.windows).find(([, w]) => w.appId === appId);
      if (existing) {
        const [winId, w] = existing;
        if (w.isMinimized) {
          this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'restore', winId });
        } else if (w.isFocused) {
          this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'minimize', winId });
        } else {
          this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'focus', winId });
        }
      } else {
        this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'open', appId });
      }
    }

    updateDockRunningIndicators() {
      const dockApps = this.dom.dockApps || document.getElementById('dock-apps');
      if (!dockApps) return;
      const windows = Object.values(this.serverState.windows);
      const runningApps = new Set(windows.map(w => w.appId));
      const focusedApp = windows.find(w => w.isFocused && !w.isMinimized)?.appId || null;

      dockApps.querySelectorAll('.dock-item').forEach(item => {
        const id = item.getAttribute('data-app-id');
        item.classList.toggle('running', runningApps.has(id));
        item.classList.toggle('active-win', id === focusedApp);
      });
    }

    renderDesktopShortcuts() {
      const desktopIconsContainer = document.getElementById('desktop-icons');
      if (!desktopIconsContainer) return;

      // Clean homepage by default: do NOT clutter the desktop with all app shortcuts unless toggled on
      if (!this.serverState.adminConfig.showDesktopIcons) {
        desktopIconsContainer.innerHTML = '';
        desktopIconsContainer.classList.add('hidden');
        return;
      }

      desktopIconsContainer.classList.remove('hidden');
      const allowedApps = this.serverState.adminConfig.allowedApps || [];
      const filtered = OMNIOS_APP_CATALOG.filter(app => app.desktop && allowedApps.includes(app.id));

      desktopIconsContainer.innerHTML = filtered.map(app => `
        <button class="desktop-icon" data-app-id="${app.id}">
          <div class="desktop-icon-glyph">${this.getAppIconSvg(app.id, 44)}</div>
          <div class="desktop-icon-label">${this.escapeHtml(app.name)}</div>
        </button>
      `).join('');

      desktopIconsContainer.querySelectorAll('.desktop-icon').forEach(sc => {
        let lastPointerType = 'mouse';
        sc.addEventListener('pointerdown', (e) => {
          lastPointerType = e.pointerType || 'mouse';
        });
        sc.addEventListener('click', (e) => {
          e.stopPropagation();
          desktopIconsContainer.querySelectorAll('.desktop-icon').forEach(el => el.classList.remove('selected'));
          sc.classList.add('selected');
          if (lastPointerType === 'touch' || lastPointerType === 'pen') {
            this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'open', appId: sc.getAttribute('data-app-id') });
          }
        });
        sc.addEventListener('dblclick', (e) => {
          e.stopPropagation();
          this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'open', appId: sc.getAttribute('data-app-id') });
        });
      });
    }

    /* ==========================================================================
       Quick Panel & Notification Center
       ========================================================================== */

    renderQuickPanel() {
      if (!this.dom.quickPanel) return;
      const qp = this.serverState.quickPanel || {};
      const cfg = this.serverState.adminConfig || {};
      const stats = this.serverState.systemStats || {};
      const audioRoute = cfg.audioRoute || 'receiver';
      const netEnabled = qp.networkServicesEnabled !== false;
      const nightLight = Boolean(qp.nightLightEnabled || cfg.nightLightEnabled);
      const dnd = Boolean(qp.dndEnabled || cfg.dndEnabled);
      const presentation = Boolean(qp.presentationModeEnabled || cfg.presentationModeEnabled);
      const fullStorage = Boolean(
        qp.fullStorageAccessEnabled ?? cfg.fullStorageAccessEnabled ?? qp.fullStorageAccess ?? cfg.fullStorageAccess
      );
      const uiDensity = cfg.uiDensityPercent || 100;
      const layoutMode = this.desktopLayoutMode || 'float';

      this.dom.quickPanel.innerHTML = `
        <div class="cc-bento-card">
          <div class="cc-toggle-grid">
            <button class="cc-toggle-tile ${netEnabled ? 'active' : ''}" data-feature="networkServices" title="Network">
              <span class="cc-toggle-icon">🌐</span>
              <span class="cc-toggle-label">Network</span>
            </button>
            <button class="cc-toggle-tile ${qp.darkMode ? 'active' : ''}" data-feature="darkMode" title="Theme">
              <span class="cc-toggle-icon">${qp.darkMode ? '🌙' : '☀️'}</span>
              <span class="cc-toggle-label">${qp.darkMode ? 'Dark' : 'Light'}</span>
            </button>
            <button class="cc-toggle-tile ${nightLight ? 'active' : ''}" data-feature="nightLight" title="Night Shift">
              <span class="cc-toggle-icon">🔆</span>
              <span class="cc-toggle-label">Night</span>
            </button>
            <button class="cc-toggle-tile ${dnd ? 'active' : ''}" data-feature="dnd" title="Do Not Disturb">
              <span class="cc-toggle-icon">🔕</span>
              <span class="cc-toggle-label">Focus</span>
            </button>
            <button class="cc-toggle-tile ${presentation ? 'active' : ''}" data-feature="presentationMode" title="Cinema Mode">
              <span class="cc-toggle-icon">📽️</span>
              <span class="cc-toggle-label">Cinema</span>
            </button>
            <button class="cc-toggle-tile ${fullStorage ? 'active' : ''}" data-feature="fullStorage" title="Storage Access">
              <span class="cc-toggle-icon">💾</span>
              <span class="cc-toggle-label">Storage</span>
            </button>
          </div>

          <div class="cc-sliders-stack">
            <div class="cc-slider-pod">
              <div class="cc-slider-head">
                <span>☀️ Brightness</span>
                <span class="font-mono qp-brightness-val">${qp.brightness || 100}%</span>
              </div>
              <input type="range" min="15" max="100" value="${qp.brightness || 100}" class="cc-pill-range" data-param="brightness" />
            </div>

            <div class="cc-slider-pod">
              <div class="cc-slider-head">
                <span>🔊 Volume</span>
                <span class="font-mono qp-volume-val">${qp.volume ?? 80}%</span>
              </div>
              <input type="range" min="0" max="100" value="${qp.volume ?? 80}" class="cc-pill-range" data-param="volume" />
            </div>
          </div>

          <div class="cc-segment-row">
            <span class="cc-row-label">Layout</span>
            <div class="cc-segment-group">
              <button class="cc-seg-btn ${layoutMode === 'float' ? 'active' : ''}" data-layout-mode="float">Float</button>
              <button class="cc-seg-btn ${layoutMode === 'tile' ? 'active' : ''}" data-layout-mode="tile">Tile</button>
              <button class="cc-seg-btn ${layoutMode === 'classic' ? 'active' : ''}" data-layout-mode="classic">Classic</button>
            </div>
          </div>

          <div class="cc-segment-row">
            <span class="cc-row-label">Audio</span>
            <div class="cc-segment-group">
              <button class="cc-seg-btn audio-route-btn ${audioRoute === 'receiver' ? 'active' : ''}" data-audio="receiver">Receiver</button>
              <button class="cc-seg-btn audio-route-btn ${audioRoute === 'host' ? 'active' : ''}" data-audio="host">Host</button>
              <button class="cc-seg-btn audio-route-btn ${audioRoute === 'both' ? 'active' : ''}" data-audio="both">Both</button>
            </div>
          </div>

          <div class="cc-segment-row">
            <span class="cc-row-label">Scale</span>
            <div class="cc-stepper-group">
              <button class="cc-step-btn" data-scale-step="-5" title="Decrease UI Scale">−</button>
              <span class="font-mono qp-density-val">${uiDensity}%</span>
              <button class="cc-step-btn" data-scale-step="5" title="Increase UI Scale">+</button>
            </div>
          </div>

          <div class="cc-telemetry-footer">
            <span title="${this.escapeAttr(stats.carrierName || 'Mobile Network')}">📶 ${this.escapeHtml(stats.mobileType || 'LTE')} ${stats.mobileBars ?? 4}/4</span>
            <span>🔋 ${stats.charging ? '⚡' : ''}${stats.battery ?? 95}%</span>
            <span>🌡️ ${stats.temp ?? 35}°C</span>
            <span>⚡ ${this.lastRtt}ms</span>
            <span style="color:${cfg.touchInputEnabled ? '#34d399' : '#fbbf24'};">${cfg.touchInputEnabled ? 'Touch On' : 'Locked'}</span>
          </div>
        </div>
      `;

      this.dom.quickPanel.querySelectorAll('.cc-toggle-tile').forEach(tile => {
        tile.addEventListener('click', () => {
          const feat = tile.getAttribute('data-feature');
          if (feat === 'darkMode') {
            const nextMode = !this.serverState.quickPanel.darkMode;
            this.applyDarkMode(nextMode);
            this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_dark_mode', darkMode: nextMode });
          } else if (feat) {
            this.send(OmniOSProtocol.OPCODES.APP_ACTION, { appId: 'system', action: 'toggle_quick_panel', feature: feat });
          }
        });
      });

      this.dom.quickPanel.querySelectorAll('[data-layout-mode]').forEach(btn => {
        btn.addEventListener('click', () => {
          const mode = btn.getAttribute('data-layout-mode') || 'float';
          this.setDesktopLayoutMode?.(mode);
          this.renderQuickPanel();
        });
      });

      this.dom.quickPanel.querySelectorAll('.audio-route-btn').forEach(btn => {
        btn.addEventListener('click', () => {
          this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_audio_route', route: btn.getAttribute('data-audio') });
        });
      });

      this.dom.quickPanel.querySelectorAll('[data-scale-step]').forEach(btn => {
        btn.addEventListener('click', () => {
          const step = parseInt(btn.getAttribute('data-scale-step') || '0', 10);
          const cur = Number(this.serverState.adminConfig?.uiDensityPercent || 100);
          const next = Math.max(85, Math.min(135, cur + step));
          if (this.serverState.adminConfig) this.serverState.adminConfig.uiDensityPercent = next;
          document.documentElement.style.setProperty('--omnios-ui-scale', String(next / 100));
          const dVal = this.dom.quickPanel.querySelector('.qp-density-val');
          if (dVal) dVal.textContent = `${next}%`;
          this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_ui_density', uiDensityPercent: next });
        });
      });

      const vSlider = this.dom.quickPanel.querySelector('[data-param="volume"]');
      const vVal = this.dom.quickPanel.querySelector('.qp-volume-val');
      if (vSlider) {
        vSlider.addEventListener('input', (e) => {
          const val = parseInt(e.target.value, 10);
          if (vVal) vVal.textContent = `${val}%`;
          if (OmniOS.AudioEngine?.audio) {
            OmniOS.AudioEngine.audio.volume = Math.max(0, Math.min(1, val / 100));
          }
        });
        vSlider.addEventListener('change', (e) => {
          this.send(OmniOSProtocol.OPCODES.APP_ACTION, { appId: 'system', action: 'set_volume', volume: parseInt(e.target.value, 10) });
        });
      }

      const bSlider = this.dom.quickPanel.querySelector('[data-param="brightness"]');
      const bVal = this.dom.quickPanel.querySelector('.qp-brightness-val');
      if (bSlider) {
        bSlider.addEventListener('input', (e) => {
          const val = parseInt(e.target.value, 10);
          if (bVal) bVal.textContent = `${val}%`;
          this.applyBrightness(val);
        });
        bSlider.addEventListener('change', (e) => {
          this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_brightness', brightness: parseInt(e.target.value, 10) });
        });
      }

      OmniOS.OSMultitasking?.enhanceQuickPanel?.(this);
    }

    toggleQuickPanel() {
      this.dom.quickPanel?.classList.toggle('open');
      this.dom.notificationCenter?.classList.remove('open');
      this.dom.launcherOverlay?.classList.add('hidden');
    }

    renderNotifications() {
      if (!this.dom.notificationCenter) return;
      const notifs = this.serverState.notifications || [];
      const tbBadge = document.getElementById('tb-notif-badge');
      const topDot = document.getElementById('topbar-notif-dot');
      if (tbBadge) {
        tbBadge.textContent = String(notifs.length);
        tbBadge.classList.toggle('hidden', notifs.length === 0);
      }
      if (topDot) {
        topDot.classList.toggle('empty', notifs.length === 0);
      }
      this.dom.notificationCenter.innerHTML = `
        <div class="notif-center-root glass-panel p-4">
          <div class="flex items-center justify-between mb-4 pb-2 border-b">
            <span class="font-bold text-sm">Notifications (${notifs.length})</span>
            <button class="text-xs text-muted clear-notifs-btn">Clear</button>
          </div>
          <div class="notif-list flex flex-col gap-3">
            ${notifs.length === 0 ? '<div class="text-center text-xs text-muted py-6">No notifications</div>' : ''}
            ${notifs.map(n => `
              <div class="notif-card glass-card p-3" data-id="${this.escapeAttr(n.id)}" style="position:relative;">
                <div class="flex items-center justify-between mb-1 pr-5">
                  <span class="font-semibold text-xs">${this.escapeHtml(n.title)}</span>
                  <span class="text-2xs text-muted">${this.escapeHtml(n.time || 'now')}</span>
                </div>
                <div class="text-xs text-muted">${this.escapeHtml(n.body)}</div>
                ${n.actionLabel ? `
                  <div style="margin-top:8px;">
                    <button class="os-btn small primary notif-action-btn"
                            data-app="${this.escapeAttr(n.actionAppId || '')}"
                            data-path="${this.escapeAttr(n.actionFilePath || '')}">
                      ${this.escapeHtml(n.actionLabel)}
                    </button>
                  </div>
                ` : ''}
                <button class="notif-dismiss-btn" data-id="${this.escapeAttr(n.id)}">✕</button>
              </div>
            `).join('')}
          </div>
        </div>
      `;

      this.dom.notificationCenter.querySelector('.clear-notifs-btn')?.addEventListener('click', () => {
        this.send(OmniOSProtocol.OPCODES.APP_ACTION, { appId: 'system', action: 'clear_notifications' });
      });

      this.dom.notificationCenter.querySelectorAll('.notif-action-btn').forEach(btn => {
        btn.addEventListener('click', (e) => {
          e.stopPropagation();
          const appId = btn.getAttribute('data-app');
          const filePath = btn.getAttribute('data-path');
          if (filePath) {
            this.sendWindowAction({ action: 'open_shared_file', path: filePath });
          } else if (appId) {
            this.openApp(appId);
          }
          this.closePopups();
        });
      });

      this.dom.notificationCenter.querySelectorAll('.notif-dismiss-btn').forEach(btn => {
        btn.addEventListener('click', (e) => {
          e.stopPropagation();
          this.send(OmniOSProtocol.OPCODES.APP_ACTION, { appId: 'system', action: 'dismiss_notification', id: btn.getAttribute('data-id') });
        });
      });

      OmniOS.OSMultitasking?.enhanceNotificationCenter?.(this);
    }

    toggleNotificationCenter() {
      this.dom.notificationCenter?.classList.toggle('open');
      this.dom.quickPanel?.classList.remove('open');
      this.dom.launcherOverlay?.classList.add('hidden');
    }

    closePopups() {
      this.dom.quickPanel?.classList.remove('open');
      this.dom.notificationCenter?.classList.remove('open');
      this.dom.launcherOverlay?.classList.add('hidden');
    }

    showNotificationToast(notif) {
      if (!notif || notif.suppressToast || this.serverState.adminConfig?.dndEnabled || this.serverState.adminConfig?.presentationModeEnabled) {
        return;
      }
      const toast = document.createElement('div');
      toast.className = 'notif-toast glass-card';
      toast.innerHTML = `<div class="font-bold text-xs">${this.escapeHtml(notif.title)}</div><div class="text-xs text-muted">${this.escapeHtml(notif.body)}</div>`;
      document.body.appendChild(toast);
      setTimeout(() => toast.classList.add('visible'), 10);
      setTimeout(() => {
        toast.classList.remove('visible');
        setTimeout(() => toast.remove(), 300);
      }, 3600);
    }

    getAppIconSvg(appId, size = 32) {
      const theme = this.serverState.adminConfig.theme || 'dex';
      if (OmniOS.icons && typeof OmniOS.icons.get === 'function') {
        return OmniOS.icons.get(appId, theme, size);
      }
      return `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="currentColor"><rect width="24" height="24" rx="6" fill="#007AFF"/></svg>`;
    }

    escapeHtml(str) {
      return String(str ?? '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;');
    }

    escapeAttr(str) {
      return this.escapeHtml(str).replace(/'/g, '&#39;');
    }
  }

  OmniOS.SDUIClient = SDUIClient;

  document.addEventListener('DOMContentLoaded', () => {
    const client = new SDUIClient();
    window.OmniOSClientInstance = client;
    window.omniClient = client;
    client.init();
  });
})(window.OmniOS);
