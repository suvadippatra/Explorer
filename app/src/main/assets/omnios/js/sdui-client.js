/**
 * OmniOS - Server-Driven UI (SDUI) Client Engine
 * Lightweight rendering client: all application governance, window authority,
 * file sandboxing, and SyncPlay clocks execute strictly on the Android Host.
 */

window.OmniOS = window.OmniOS || {};

(function (OmniOS) {
  'use strict';

  const OMNIOS_APP_CATALOG = [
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
    }

    init() {
      this.cacheDom();
      this.detectEnvironment();
      this.initTouch();
      this.initEventListeners();
      this.updateTopbarLogo();
      this.applyBrightness(this.serverState.quickPanel.brightness || 100);
      this.applyDarkMode(this.serverState.quickPanel.darkMode !== false);
      this.connect();
    }

    detectEnvironment() {
      const params = new URLSearchParams(window.location.search);
      const modeParam = (params.get('mode') || '').toLowerCase();
      const isReceiver = ['receiver', 'app_receiver', 'builtin_screen', 'wired_display'].includes(modeParam) ||
                         params.get('receiver') === 'true' ||
                         params.get('cast') === 'true' ||
                         window.AndroidReceiverBridge !== undefined ||
                         window.matchMedia('(display-mode: standalone)').matches;

      if (isReceiver) {
        document.body.classList.add('receiver-mode');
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
      window.addEventListener('pointermove', (e) => this.handleWindowPointerMove(e));
      window.addEventListener('pointerup', (e) => this.handleWindowPointerUp(e));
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
    }

    startClock() {
      const topClock = document.getElementById('topbar-clock');
      const topClockCenter = document.getElementById('topbar-clock-center');
      const tbTime = document.getElementById('tb-clock-time');
      const tbDate = document.getElementById('tb-clock-date');
      const update = () => {
        const now = new Date();
        const timeStr = now.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
        const dateStr = now.toLocaleDateString([], { weekday: 'short', month: 'short', day: 'numeric' });
        if (topClock) topClock.textContent = timeStr;
        if (topClockCenter) topClockCenter.textContent = `${dateStr}  ${timeStr}`;
        if (tbTime) tbTime.textContent = timeStr;
        if (tbDate) tbDate.textContent = dateStr;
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
        this.ws = new WebSocket(wsUrl);
        this.ws.binaryType = 'arraybuffer';

        this.ws.onopen = () => {
          this.connected = true;
          this.reconnectAttempts = 0;
          this.startHeartbeat();
          this.send(OmniOSProtocol.OPCODES.SYNC_REQUEST, { clientTime: Date.now() });
        };

        this.ws.onmessage = (event) => {
          const msg = OmniOSProtocol.unpack(event.data);
          this.handleServerMessage(msg);
        };

        this.ws.onclose = () => this.handleDisconnect();
        this.ws.onerror = () => this.handleDisconnect();
      } catch (_) {
        this.handleDisconnect();
      }
    }

    handleDisconnect() {
      this.connected = false;
      this.stopHeartbeat();
      const delay = Math.min(1000 * Math.pow(1.5, this.reconnectAttempts), this.maxReconnectDelay);
      this.showDisconnectBarrier(true, `Reconnecting to OmniOS Host in ${(delay / 1000).toFixed(1)}s...`);
      this.reconnectAttempts++;
      setTimeout(() => {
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
      this.renderDock();
      this.renderLauncher();
      this.renderWindows();
      this.renderNotifications();
      this.renderQuickPanel();
      this.renderDesktopShortcuts();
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
        } else if (entity === 'systemStats') {
          this.serverState.systemStats = { ...this.serverState.systemStats, ...data };
          this.updateSystemMonitorView();
        }
      }

      if (windowCountChanged) {
        this.renderDock();
      } else {
        this.updateDockRunningIndicators();
      }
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

      this.renderDock();
      this.renderLauncher();
      this.renderDesktopShortcuts();
      this.patchOpenSettingsWindow();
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

    patchWindowDom(winId, win) {
      if (!this.dom.windowContainer) return;
      let winEl = this.dom.windowContainer.querySelector(`[data-win-id="${winId}"]`);

      if (!winEl) {
        winEl = this.createWindowShell(winId, win);
        this.dom.windowContainer.appendChild(winEl);
      }

      winEl.style.left = `${win.x}px`;
      winEl.style.top = `${win.y}px`;
      winEl.style.width = `${win.width}px`;
      winEl.style.height = `${win.height}px`;
      winEl.style.zIndex = win.zIndex || 10;

      winEl.classList.toggle('minimized', Boolean(win.isMinimized));
      winEl.classList.toggle('maximized', Boolean(win.isMaximized));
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
    }

    createWindowShell(winId, win) {
      const el = document.createElement('div');
      el.className = 'os-window window';
      el.id = `win-${winId}`;
      el.setAttribute('data-win-id', winId);
      el.setAttribute('data-app-id', win.appId);
      const isClosable = win.closable !== false;

      el.innerHTML = `
        <div class="win-header">
          <div class="win-title-group">
            <span class="win-app-icon">${this.getAppIconSvg(win.appId, 16)}</span>
            <span class="win-title">${this.escapeHtml(win.title || win.appId)}</span>
          </div>
          <div class="win-controls">
            ${isClosable ? '' : '<span class="win-lock-pill">Host Locked</span>'}
            <button class="win-ctrl ctrl-pin" title="Pin Always on Top" style="font-size:11px;opacity:0.75;">📌</button>
            <button class="win-ctrl ctrl-min" title="Minimize">&#x2212;</button>
            <button class="win-ctrl ctrl-max" title="Maximize / Restore">&#x25A1;</button>
            <button class="win-ctrl ctrl-close" title="Close" ${isClosable ? '' : 'style="display:none" disabled'}>&#x2715;</button>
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

      el.querySelector('.ctrl-max')?.addEventListener('click', (e) => {
        e.stopPropagation();
        this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'maximize', winId });
      });

      const titlebar = el.querySelector('.win-header');
      titlebar?.addEventListener('dblclick', (e) => {
        if (e.target.closest('.win-ctrl')) return;
        this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'maximize', winId });
      });
      titlebar?.addEventListener('pointerdown', (e) => {
        if (e.target.closest('.win-ctrl')) return;
        e.preventDefault();
        this.startWindowDrag(e, winId, el, 'move');
      });

      el.querySelectorAll('.resize-handle').forEach(handle => {
        handle.addEventListener('pointerdown', (e) => {
          e.preventDefault();
          e.stopPropagation();
          const dir = handle.getAttribute('data-dir') || 'se';
          this.startWindowDrag(e, winId, el, 'resize', dir);
        });
      });

      return el;
    }

    cleanupWindowResources(winId) {
      const spSocket = this.syncPlaySockets.get(winId);
      if (spSocket) {
        try { spSocket.close(); } catch (_) {}
        this.syncPlaySockets.delete(winId);
      }
    }

    removeWindowDom(winId) {
      this.cleanupWindowResources(winId);
      const el = this.dom.windowContainer?.querySelector(`[data-win-id="${winId}"]`);
      if (el) {
        el.classList.add('closing');
        setTimeout(() => el.remove(), 220);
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
      if ((mode === 'move' || mode === 'resize') && (winEl.classList.contains('maximized') || (winState && winState.snapZone))) {
        const restoreW = (winState && winState.preSnapWidth) || 760;
        const restoreH = (winState && winState.preSnapHeight) || 520;
        const centeredX = mode === 'move' ? Math.max(0, Math.round(e.clientX - restoreW / 2)) : Math.max(0, winState?.x || 60);
        const centeredY = mode === 'move' ? Math.max(0, Math.round(e.clientY - 18)) : Math.max(0, winState?.y || 40);
        winEl.classList.remove('maximized');
        winEl.style.width = `${restoreW}px`;
        winEl.style.height = `${restoreH}px`;
        winEl.style.left = `${centeredX}px`;
        winEl.style.top = `${centeredY}px`;
        if (winState) {
          winState.isMaximized = false;
          winState.snapZone = null;
        }
        this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, {
          action: 'snap',
          winId,
          zone: 'unsnap'
        });
      }
      const rect = winEl.getBoundingClientRect();
      this.windowDragState = {
        winId,
        winEl,
        mode,
        dir: dir || 'se',
        startX: e.clientX,
        startY: e.clientY,
        initialX: rect.left,
        initialY: rect.top,
        initialW: rect.width,
        initialH: rect.height,
        snapTarget: null,
        lastSent: 0
      };
      winEl.classList.add('dragging');
    }

    handleWindowPointerMove(e) {
      if (!this.windowDragState) return;
      const s = this.windowDragState;
      const dx = e.clientX - s.startX;
      const dy = e.clientY - s.startY;
      const now = Date.now();
      const minTop = ['dex', 'windows'].includes(this.serverState.adminConfig.theme) ? 0 : 28;

      if (s.mode === 'move') {
        const newX = Math.max(0, Math.min(window.innerWidth - 80, s.initialX + dx));
        const newY = Math.max(minTop, Math.min(window.innerHeight - 60, s.initialY + dy));
        s.winEl.style.left = `${newX}px`;
        s.winEl.style.top = `${newY}px`;

        if (OmniOS.SnapHelper) {
          s.snapTarget = OmniOS.SnapHelper.computeSnapTarget(e.clientX, e.clientY, this.serverState.adminConfig.theme);
          OmniOS.SnapHelper.updateSnapOverlay(s.snapTarget);
        }

        if (now - s.lastSent > 33) {
          s.lastSent = now;
          this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, {
            action: 'move',
            winId: s.winId,
            x: Math.round(newX),
            y: Math.round(newY)
          });
        }
      } else if (s.mode === 'resize') {
        const dir = s.dir || 'se';
        const minW = 280;
        const minH = 200;
        let newX = s.initialX;
        let newY = s.initialY;
        let newW = s.initialW;
        let newH = s.initialH;

        if (dir.includes('e')) {
          newW = Math.max(minW, s.initialW + dx);
        }
        if (dir.includes('s')) {
          newH = Math.max(minH, s.initialH + dy);
        }
        if (dir.includes('w')) {
          const proposedW = s.initialW - dx;
          if (proposedW >= minW) {
            newW = proposedW;
            newX = Math.max(0, s.initialX + dx);
          } else {
            newW = minW;
            newX = Math.max(0, s.initialX + (s.initialW - minW));
          }
        }
        if (dir.includes('n')) {
          const proposedH = s.initialH - dy;
          if (proposedH >= minH) {
            newH = proposedH;
            newY = Math.max(minTop, s.initialY + dy);
          } else {
            newH = minH;
            newY = Math.max(minTop, s.initialY + (s.initialH - minH));
          }
        }

        s.winEl.style.left = `${newX}px`;
        s.winEl.style.top = `${newY}px`;
        s.winEl.style.width = `${newW}px`;
        s.winEl.style.height = `${newH}px`;

        if (now - s.lastSent > 33) {
          s.lastSent = now;
          this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, {
            action: 'resize',
            winId: s.winId,
            x: Math.round(newX),
            y: Math.round(newY),
            width: Math.round(newW),
            height: Math.round(newH)
          });
        }
      }
    }

    handleWindowPointerUp() {
      if (!this.windowDragState) return;
      const s = this.windowDragState;
      s.winEl.classList.remove('dragging');

      if (OmniOS.SnapHelper) {
        OmniOS.SnapHelper.updateSnapOverlay(null);
      }

      if (s.mode === 'move' && s.snapTarget) {
        const snap = s.snapTarget;
        s.winEl.style.left = `${snap.x}px`;
        s.winEl.style.top = `${snap.y}px`;
        s.winEl.style.width = `${snap.width}px`;
        s.winEl.style.height = `${snap.height}px`;
        s.winEl.classList.toggle('maximized', snap.zone === 'maximize');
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
        return;
      }

      const rect = s.winEl.getBoundingClientRect();
      if (s.mode === 'resize') {
        this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, {
          action: 'move',
          winId: s.winId,
          x: Math.round(rect.left),
          y: Math.round(rect.top)
        });
      }
      this.send(OmniOSProtocol.OPCODES.WINDOW_ACTION, {
        action: s.mode === 'move' ? 'move' : 'resize',
        winId: s.winId,
        x: Math.round(rect.left),
        y: Math.round(rect.top),
        width: Math.round(rect.width),
        height: Math.round(rect.height)
      });
      this.windowDragState = null;
    }

    /* ==========================================================================
       Application Component Renderer (My Suite Mini-Apps + OmniOS Core Apps)
       ========================================================================== */

    renderAppContent(appId, winId, container, appData = {}) {
      container.innerHTML = '';

      switch (appId) {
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

    // 1. File Manager (Live Host-Shared Sandbox + Full Storage + Upload to Host + Open in My Suite)
    renderFileManagerApp(winId, container, appData) {
      let currentPath = appData.currentPath || '';
      let parentPath = '';
      let uploadTargetDir = '';

      container.innerHTML = `
        <div class="file-manager-root" style="display:flex;flex-direction:column;height:100%;">
          <div class="fm-toolbar" style="display:flex;align-items:center;gap:8px;padding:10px 12px;border-bottom:1px solid rgba(255,255,255,0.08);flex-wrap:wrap;">
            <button class="fm-btn fm-root os-btn small" title="Root Folders">🏠 Home</button>
            <button class="fm-btn fm-back os-btn small">‹ Back</button>
            <div class="fm-path-bar" style="flex:1;min-width:140px;font-size:12px;opacity:0.9;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;padding:4px 8px;background:rgba(0,0,0,0.22);border-radius:6px;">Host Storage</div>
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
            <span>Drag &amp; drop any file here to upload directly to Host storage</span>
          </div>
        </div>
      `;

      const pathBar = container.querySelector('.fm-path-bar');
      const grid = container.querySelector('.fm-grid');
      const rootBtn = container.querySelector('.fm-root');
      const backBtn = container.querySelector('.fm-back');
      const mkdirBtn = container.querySelector('.fm-mkdir');
      const uploadBtn = container.querySelector('.fm-upload');
      const refreshBtn = container.querySelector('.fm-refresh');
      const countLabel = container.querySelector('.fm-count-label');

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

          const files = data.files || [];
          if (countLabel) countLabel.textContent = `${files.length} item(s) • Upload Target: ${uploadTargetDir.split('/').pop() || 'OmniOS_Uploads'}`;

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

          grid.innerHTML = files.map(f => `
            <div class="fm-item" data-path="${this.escapeAttr(f.path)}" data-type="${f.type}" data-ext="${this.escapeAttr(f.ext || '')}" style="position:relative;">
              <div class="fm-icon">${f.type === 'folder' ? '📁' : this.getFileTypeIcon(f.ext)}</div>
              <div class="fm-name" title="${this.escapeAttr(f.name)}">${this.escapeHtml(f.name)}</div>
              <div class="fm-size">${this.escapeHtml(f.size || '')}</div>
              ${f.type === 'file' && f.downloadUrl ? `<a class="os-btn small fm-dl-btn" href="${this.escapeAttr(this.withAuth(f.downloadUrl))}" download="${this.escapeAttr(f.name)}" style="margin-top:6px;display:inline-block;text-decoration:none;font-size:11px;padding:3px 8px;">Download</a>` : ''}
            </div>
          `).join('');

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
            let lastPointerType = 'mouse';
            item.addEventListener('pointerdown', (e) => { lastPointerType = e.pointerType || 'mouse'; });
            item.addEventListener('click', (e) => {
              if (e.target.closest('.fm-dl-btn')) return;
              if (lastPointerType === 'touch' || lastPointerType === 'pen') openItem();
            });
            item.addEventListener('dblclick', (e) => {
              if (e.target.closest('.fm-dl-btn')) return;
              openItem();
            });
          });
        } catch (err) {
          grid.innerHTML = `<div style="padding:24px;text-align:center;color:#f87171;font-size:13px;">Could not load host files.</div>`;
        }
      };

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

    // 2. My Suite — Markdown Studio
    renderMarkdownStudioApp(winId, container, appData) {
      let filePath = appData.filePath || '';
      let fileName = appData.fileName || 'note.md';
      const initialContent = appData.content || '# Markdown Studio\n\nWrite Markdown on any display and save directly to the Android host.\n\n- Live split preview\n- Host file sync\n';

      container.innerHTML = `
        <div style="display:flex;flex-direction:column;height:100%;">
          <div style="display:flex;align-items:center;gap:8px;padding:8px 12px;border-bottom:1px solid rgba(255,255,255,0.08);">
            <input class="md-filename" value="${this.escapeAttr(fileName)}" style="background:rgba(255,255,255,0.07);border:1px solid rgba(255,255,255,0.12);color:inherit;border-radius:6px;padding:4px 8px;font-size:12px;width:180px;" />
            <button class="os-btn small primary md-save-btn">Save to Host</button>
            <span class="md-status" style="font-size:11px;opacity:0.75;margin-left:auto;"></span>
          </div>
          <div style="flex:1;display:grid;grid-template-columns:1fr 1fr;min-height:0;">
            <textarea class="md-editor" style="width:100%;height:100%;resize:none;padding:14px;background:rgba(0,0,0,0.22);color:inherit;border:none;border-right:1px solid rgba(255,255,255,0.08);font-family:monospace;font-size:13px;outline:none;">${this.escapeHtml(initialContent)}</textarea>
            <div class="md-preview" style="padding:16px;overflow:auto;font-size:14px;line-height:1.6;"></div>
          </div>
        </div>
      `;

      const editor = container.querySelector('.md-editor');
      const preview = container.querySelector('.md-preview');
      const nameInput = container.querySelector('.md-filename');
      const statusEl = container.querySelector('.md-status');

      const renderMd = (text) => {
        const safe = this.escapeHtml(text)
          .replace(/^### (.*)$/gm, '<h3>$1</h3>')
          .replace(/^## (.*)$/gm, '<h2>$1</h2>')
          .replace(/^# (.*)$/gm, '<h1>$1</h1>')
          .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
          .replace(/\*(.+?)\*/g, '<em>$1</em>')
          .replace(/`([^`]+)`/g, '<code style="background:rgba(255,255,255,0.12);padding:1px 5px;border-radius:4px;">$1</code>')
          .replace(/^- (.*)$/gm, '<li>$1</li>')
          .replace(/\n/g, '<br/>');
        preview.innerHTML = safe;
      };

      renderMd(editor.value);
      editor.addEventListener('input', () => renderMd(editor.value));

      container.querySelector('.md-save-btn').addEventListener('click', async () => {
        statusEl.textContent = 'Saving...';
        try {
          const res = await fetch('/api/suite/save', {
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

    // 3. My Suite — Code Studio
    renderCodeStudioApp(winId, container, appData) {
      let filePath = appData.filePath || '';
      let fileName = appData.fileName || 'script.kt';
      const lang = (appData.language || fileName.split('.').pop() || 'txt').toUpperCase();
      const initialCode = appData.content || '// Code Studio — OmniOS Host Bridge\nfun main() {\n    println("Running from Android Host")\n}\n';

      container.innerHTML = `
        <div style="display:flex;flex-direction:column;height:100%;">
          <div style="display:flex;align-items:center;gap:8px;padding:8px 12px;border-bottom:1px solid rgba(255,255,255,0.08);">
            <input class="code-filename" value="${this.escapeAttr(fileName)}" style="background:rgba(255,255,255,0.07);border:1px solid rgba(255,255,255,0.12);color:inherit;border-radius:6px;padding:4px 8px;font-size:12px;width:190px;" />
            <span style="font-size:11px;padding:2px 8px;border-radius:6px;background:rgba(14,165,233,0.2);color:#7dd3fc;">${this.escapeHtml(lang)}</span>
            <button class="os-btn small primary code-save-btn">Save</button>
            <span class="code-status" style="font-size:11px;opacity:0.75;margin-left:auto;"></span>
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
      const statusEl = container.querySelector('.code-status');

      const syncLines = () => {
        const count = Math.max(1, editor.value.split('\n').length);
        gutter.textContent = Array.from({ length: count }, (_, i) => i + 1).join('\n');
      };
      syncLines();
      editor.addEventListener('input', syncLines);
      editor.addEventListener('scroll', () => { gutter.scrollTop = editor.scrollTop; });

      container.querySelector('.code-save-btn').addEventListener('click', async () => {
        statusEl.textContent = 'Saving...';
        try {
          const res = await fetch('/api/suite/save', {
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

    // 4. My Suite — Table Studio (CSV/TSV Interactive Grid)
    renderTableStudioApp(winId, container, appData) {
      let filePath = appData.filePath || '';
      let fileName = appData.fileName || 'sheet.csv';
      const raw = appData.content || 'Column A,Column B,Column C\nItem 1,100,Active\nItem 2,240,Ready';
      const rows = raw.trim().split(/\r?\n/).map(line => line.split(','));

      container.innerHTML = `
        <div style="display:flex;flex-direction:column;height:100%;">
          <div style="display:flex;align-items:center;gap:8px;padding:8px 12px;border-bottom:1px solid rgba(255,255,255,0.08);">
            <input class="tbl-filename" value="${this.escapeAttr(fileName)}" style="background:rgba(255,255,255,0.07);border:1px solid rgba(255,255,255,0.12);color:inherit;border-radius:6px;padding:4px 8px;font-size:12px;width:160px;" />
            <button class="os-btn small tbl-add-row">+ Row</button>
            <button class="os-btn small tbl-add-col">+ Col</button>
            <button class="os-btn small primary tbl-save-btn">Save CSV</button>
            <span class="tbl-status" style="font-size:11px;opacity:0.75;margin-left:auto;"></span>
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
          const res = await fetch('/api/suite/save', {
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

    // 5. My Suite — Photo Studio
    renderPhotoStudioApp(winId, container, appData) {
      const imgUrl = appData.imageUrl || '';
      const fileName = appData.fileName || 'photo.png';
      let brightness = 100, contrast = 100, saturate = 100, rotation = 0;

      container.innerHTML = `
        <div style="display:flex;flex-direction:column;height:100%;">
          <div style="display:flex;align-items:center;gap:10px;padding:8px 12px;border-bottom:1px solid rgba(255,255,255,0.08);flex-wrap:wrap;">
            <span style="font-size:12px;font-weight:600;">${this.escapeHtml(fileName)}</span>
            <label style="font-size:11px;">Bright <input type="range" class="ph-bright" min="30" max="180" value="100" style="width:70px;vertical-align:middle;"></label>
            <label style="font-size:11px;">Contrast <input type="range" class="ph-contrast" min="40" max="180" value="100" style="width:70px;vertical-align:middle;"></label>
            <label style="font-size:11px;">Sat <input type="range" class="ph-sat" min="0" max="200" value="100" style="width:70px;vertical-align:middle;"></label>
            <button class="os-btn small ph-rotate">Rotate 90°</button>
            <button class="os-btn small primary ph-export" style="margin-left:auto;">Export PNG</button>
          </div>
          <div style="flex:1;display:flex;align-items:center;justify-content:center;overflow:auto;background:rgba(0,0,0,0.35);padding:16px;">
            ${imgUrl ? `<img class="ph-img" src="${this.escapeAttr(imgUrl)}" crossorigin="anonymous" style="max-width:100%;max-height:100%;border-radius:8px;transition:transform 0.2s ease;" />` :
              `<div style="opacity:0.65;font-size:13px;text-align:center;">Open any shared image from File Manager to edit in Photo Studio.</div>`}
          </div>
        </div>
      `;

      const img = container.querySelector('.ph-img');
      const applyFilter = () => {
        if (!img) return;
        img.style.filter = `brightness(${brightness}%) contrast(${contrast}%) saturate(${saturate}%)`;
        img.style.transform = `rotate(${rotation}deg)`;
      };

      container.querySelector('.ph-bright')?.addEventListener('input', (e) => { brightness = e.target.value; applyFilter(); });
      container.querySelector('.ph-contrast')?.addEventListener('input', (e) => { contrast = e.target.value; applyFilter(); });
      container.querySelector('.ph-sat')?.addEventListener('input', (e) => { saturate = e.target.value; applyFilter(); });
      container.querySelector('.ph-rotate')?.addEventListener('click', () => { rotation = (rotation + 90) % 360; applyFilter(); });
      container.querySelector('.ph-export')?.addEventListener('click', () => {
        if (!img || !img.naturalWidth) return;
        const canvas = document.createElement('canvas');
        const swap = rotation % 180 !== 0;
        canvas.width = swap ? img.naturalHeight : img.naturalWidth;
        canvas.height = swap ? img.naturalWidth : img.naturalHeight;
        const ctx = canvas.getContext('2d');
        ctx.filter = `brightness(${brightness}%) contrast(${contrast}%) saturate(${saturate}%)`;
        ctx.translate(canvas.width / 2, canvas.height / 2);
        ctx.rotate((rotation * Math.PI) / 180);
        ctx.drawImage(img, -img.naturalWidth / 2, -img.naturalHeight / 2);
        const a = document.createElement('a');
        a.href = canvas.toDataURL('image/png');
        a.download = `edited_${fileName.replace(/\.[^.]+$/, '')}.png`;
        a.click();
      });
    }

    // 6. My Suite — File Converter (Real Host Native Conversion Engine)
    renderFileConverterApp(winId, container, appData) {
      container.innerHTML = `
        <div style="display:flex;flex-direction:column;height:100%;padding:16px;gap:12px;">
          <div style="font-weight:700;font-size:14px;">Host File Converter</div>
          <div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap;">
            <select class="conv-file-select" style="flex:1;min-width:200px;background:rgba(255,255,255,0.08);color:inherit;border:1px solid rgba(255,255,255,0.15);border-radius:8px;padding:8px;font-size:12px;"></select>
            <select class="conv-target-select" style="width:130px;background:rgba(255,255,255,0.08);color:inherit;border:1px solid rgba(255,255,255,0.15);border-radius:8px;padding:8px;font-size:12px;"></select>
            <button class="os-btn primary conv-run-btn">Convert</button>
          </div>
          <div class="conv-result glass-card" style="padding:14px;font-size:12px;opacity:0.85;">Select a host-shared file and target format to convert directly on the Android host.</div>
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
          const res = await fetch(`/api/suite/converter/targets?path=${encodeURIComponent(path)}`);
          const data = await res.json();
          const targets = data.targets || [];
          targetSel.innerHTML = targets.length
            ? targets.map(t => `<option value="${this.escapeAttr(t)}" ${t === data.defaultTarget ? 'selected' : ''}>.${this.escapeHtml(t.toUpperCase())}</option>`).join('')
            : '<option value="">Unsupported</option>';
        } catch (_) {
          targetSel.innerHTML = '<option value="">Error</option>';
        }
      };

      const loadFiles = async () => {
        try {
          const res = await fetch('/api/files/list');
          const data = await res.json();
          const list = (data.files || []).filter(f => f.type === 'file');
          if (appData.filePath && !list.some(f => f.path === appData.filePath)) {
            list.unshift({ name: appData.fileName || 'Selected File', path: appData.filePath, type: 'file' });
          }
          if (list.length === 0) {
            fileSel.innerHTML = '<option value="">No shared files available</option>';
            return;
          }
          fileSel.innerHTML = list.map(f => `<option value="${this.escapeAttr(f.path)}" ${f.path === appData.filePath ? 'selected' : ''}>${this.escapeHtml(f.name)}</option>`).join('');
          loadTargets(fileSel.value);
        } catch (_) {}
      };

      fileSel.addEventListener('change', () => loadTargets(fileSel.value));
      runBtn.addEventListener('click', async () => {
        const path = fileSel.value;
        const targetFormat = targetSel.value;
        if (!path || !targetFormat) return;
        resultEl.textContent = 'Converting on Android host...';
        try {
          const res = await fetch('/api/suite/converter/run', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ path, targetFormat })
          });
          const data = await res.json();
          if (data.success) {
            resultEl.innerHTML = `Converted: <strong>${this.escapeHtml(data.outputName)}</strong> — <a href="${this.escapeAttr(data.downloadUrl)}" download="${this.escapeAttr(data.outputName)}" class="os-btn small primary" style="margin-left:8px;text-decoration:none;">Download Result</a>`;
          } else {
            resultEl.textContent = `Conversion failed: ${data.error || 'Unknown error'}`;
          }
        } catch (_) {
          resultEl.textContent = 'Conversion request failed.';
        }
      });

      loadFiles();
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

    // 8. Video Player
    renderVideoPlayerApp(winId, container, appData) {
      const src = appData.videoSrc || '';
      const muted = (this.serverState.adminConfig.audioRoute || 'receiver') === 'host' ? 'muted' : '';
      container.innerHTML = `
        <div class="media-player-root video-theme">
          <div class="media-screen">
            ${src ? `<video src="${this.escapeAttr(src)}" controls autoplay ${muted} class="media-video-element"></video>` : `
              <div class="empty-media-state">
                <div class="empty-icon">🎬</div>
                <div class="empty-title">OmniOS Video Player</div>
                <div class="empty-desc">Open any shared video from File Manager</div>
              </div>
            `}
          </div>
        </div>
      `;
    }

    // 9. Audio Player
    renderAudioPlayerApp(winId, container, appData) {
      const track = appData.currentTrack || { title: 'OmniOS Audio', artist: 'Host Shared Media' };
      const src = appData.audioSrc || '';
      container.innerHTML = `
        <div class="media-player-root audio-theme p-6" style="display:flex;flex-direction:column;align-items:center;justify-content:center;height:100%;gap:16px;">
          <div class="audio-disc-animation"><div class="vinyl-disc"></div></div>
          <div class="audio-info text-center">
            <h3 class="text-lg font-bold">${this.escapeHtml(track.title)}</h3>
            <p class="text-sm text-muted">${this.escapeHtml(track.artist)}</p>
          </div>
          ${src ? `<audio src="${this.escapeAttr(src)}" controls autoplay style="width:90%;max-width:420px;"></audio>` : '<div class="text-xs text-muted">Open a shared audio file from File Manager.</div>'}
        </div>
      `;
    }

    // 10. PDF Viewer
    renderPdfViewerApp(winId, container, appData) {
      const pdfUrl = appData.pdfUrl || '';
      container.innerHTML = pdfUrl
        ? `<iframe src="${this.escapeAttr(pdfUrl)}" style="width:100%;height:100%;border:none;background:#1e293b;"></iframe>`
        : `<div class="p-6 text-center text-muted">Open any shared PDF from File Manager to view it here.</div>`;
    }

    // 11. Terminal
    renderTerminalApp(winId, container) {
      container.innerHTML = `
        <div class="terminal-root font-mono p-4 bg-black text-green-400 h-full flex flex-col">
          <div class="terminal-output flex-1 overflow-y-auto mb-2 text-xs leading-5">
            <div>OmniOS Host Terminal</div>
            <div>Type 'help' for status commands.</div>
          </div>
          <div class="terminal-input-line flex items-center gap-2">
            <span class="text-blue-400">host@omnios:~$</span>
            <input type="text" class="terminal-input flex-1 bg-transparent border-none text-green-400 outline-none text-xs font-mono" />
          </div>
        </div>
      `;

      const input = container.querySelector('.terminal-input');
      const output = container.querySelector('.terminal-output');
      input?.addEventListener('keydown', (e) => {
        if (e.key !== 'Enter') return;
        const cmd = input.value.trim();
        input.value = '';
        if (!cmd) return;
        const line = document.createElement('div');
        line.textContent = `host@omnios:~$ ${cmd}`;
        output.appendChild(line);

        const res = document.createElement('div');
        res.className = 'text-gray-300';
        if (cmd === 'help') {
          res.textContent = 'Commands: status, apps, stats, clear';
        } else if (cmd === 'status') {
          res.textContent = `OmniOS Online | Theme: ${this.serverState.adminConfig.theme} | Touch: ${this.serverState.adminConfig.touchInputEnabled ? 'ON' : 'LOCKED'} | Audio: ${this.serverState.adminConfig.audioRoute}`;
        } else if (cmd === 'apps') {
          res.textContent = `Allowed Apps: ${(this.serverState.adminConfig.allowedApps || []).join(', ')}`;
        } else if (cmd === 'stats') {
          const s = this.serverState.systemStats;
          res.textContent = `RAM: ${s.ram} | Temp: ${s.temp}°C | Battery: ${s.battery}%`;
        } else if (cmd === 'clear') {
          output.innerHTML = '';
          return;
        } else {
          res.textContent = `Unknown command: ${cmd}`;
        }
        output.appendChild(res);
        output.scrollTop = output.scrollHeight;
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

    // 13. Settings App (Comprehensive Multi-Section Desktop Control Panel)
    renderSettingsApp(winId, container, appData = {}) {
      const config = this.serverState.adminConfig;
      const stats = this.serverState.systemStats || {};
      const activeTab = appData.activeTab || 'appearance';
      const audioRoute = config.audioRoute || 'receiver';

      const themesMeta = [
        { id: 'dex', name: 'Samsung DeX', desc: 'Floating dark glass taskbar, 9-dot app drawer & DeX navigation cluster' },
        { id: 'windows', name: 'Windows 11', desc: 'Centered Fluent Mica taskbar, centered Start menu & Snap Assist' },
        { id: 'macos', name: 'macOS Sequoia', desc: 'Frosted top menu bar, traffic-light window controls & floating glass dock' },
        { id: 'linux', name: 'Ubuntu GNOME', desc: 'Top activity bar with rounded dark workstation chrome' }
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
      const runningAppIds = new Set(Object.values(this.serverState.windows).map(w => w.appId));

      // Show only currently opened or minimized apps in the taskbar (launcher grid shows all allowed apps)
      const filtered = OMNIOS_APP_CATALOG.filter(app => runningAppIds.has(app.id));

      dockApps.innerHTML = filtered.map(app => `
        <button class="dock-item" data-app-id="${app.id}" title="${this.escapeAttr(app.name)}">
          <div class="dock-icon-wrap">${this.getAppIconSvg(app.id, 34)}</div>
          <span class="dock-tooltip">${this.escapeHtml(app.name)}</span>
          <div class="dock-dot"></div>
        </button>
      `).join('');

      dockApps.querySelectorAll('.dock-item').forEach(item => {
        item.addEventListener('click', (e) => {
          e.stopPropagation();
          this.closePopups();
          this.handleDockAppClick(item.getAttribute('data-app-id'));
        });
      });

      this.updateDockRunningIndicators();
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
    }

    filterLauncherTiles(query) {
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
      const qp = this.serverState.quickPanel;
      const audioRoute = this.serverState.adminConfig.audioRoute || 'receiver';

      this.dom.quickPanel.innerHTML = `
        <div class="quick-panel-card glass-panel p-5">
          <div class="grid grid-cols-2 gap-3 mb-4">
            <button class="qp-tile ${qp.wifi ? 'active' : ''}" data-feature="wifi"><span>📶</span><span class="text-xs font-semibold">Wi-Fi</span></button>
            <button class="qp-tile ${qp.bluetooth ? 'active' : ''}" data-feature="bluetooth"><span>ᛒ</span><span class="text-xs font-semibold">Bluetooth</span></button>
            <button class="qp-tile ${qp.darkMode ? 'active' : ''}" data-feature="darkMode"><span>🌙</span><span class="text-xs font-semibold">Dark Mode</span></button>
            <button class="qp-tile ${this.serverState.adminConfig.touchInputEnabled ? 'active' : 'disabled'}" data-feature="touch"><span>👆</span><span class="text-xs font-semibold">Touch</span></button>
          </div>
          <div class="mb-4">
            <label class="text-xs font-semibold text-muted block mb-1.5">Audio Route</label>
            <div class="audio-route-group">
              <button class="audio-route-btn ${audioRoute === 'receiver' ? 'active' : ''}" data-audio="receiver">Receiver</button>
              <button class="audio-route-btn ${audioRoute === 'host' ? 'active' : ''}" data-audio="host">Host</button>
              <button class="audio-route-btn ${audioRoute === 'both' ? 'active' : ''}" data-audio="both">Both</button>
            </div>
          </div>
          <div class="slider-group mb-3">
            <div class="flex justify-between items-center mb-1">
              <label class="text-xs font-semibold text-muted">Display Brightness</label>
              <span class="text-2xs font-mono text-muted qp-brightness-val">${qp.brightness || 100}%</span>
            </div>
            <input type="range" min="15" max="100" value="${qp.brightness || 100}" class="qp-slider" data-param="brightness" />
          </div>
        </div>
      `;

      this.dom.quickPanel.querySelectorAll('.qp-tile').forEach(tile => {
        tile.addEventListener('click', () => {
          const feat = tile.getAttribute('data-feature');
          if (feat === 'darkMode') {
            const nextMode = !this.serverState.quickPanel.darkMode;
            this.applyDarkMode(nextMode);
            this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_dark_mode', darkMode: nextMode });
          } else if (feat !== 'touch') {
            this.send(OmniOSProtocol.OPCODES.APP_ACTION, { appId: 'system', action: 'toggle_quick_panel', feature: feat });
          }
        });
      });

      this.dom.quickPanel.querySelectorAll('.audio-route-btn').forEach(btn => {
        btn.addEventListener('click', () => {
          this.send(OmniOSProtocol.OPCODES.ADMIN_COMMAND, { cmd: 'set_audio_route', route: btn.getAttribute('data-audio') });
        });
      });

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
              <div class="notif-card glass-card p-3" data-id="${this.escapeAttr(n.id)}">
                <div class="flex items-center justify-between mb-1">
                  <span class="font-semibold text-xs">${this.escapeHtml(n.title)}</span>
                  <span class="text-2xs text-muted">${this.escapeHtml(n.time || 'now')}</span>
                </div>
                <div class="text-xs text-muted">${this.escapeHtml(n.body)}</div>
                <button class="notif-dismiss-btn" data-id="${this.escapeAttr(n.id)}">✕</button>
              </div>
            `).join('')}
          </div>
        </div>
      `;

      this.dom.notificationCenter.querySelector('.clear-notifs-btn')?.addEventListener('click', () => {
        this.send(OmniOSProtocol.OPCODES.APP_ACTION, { appId: 'system', action: 'clear_notifications' });
      });

      this.dom.notificationCenter.querySelectorAll('.notif-dismiss-btn').forEach(btn => {
        btn.addEventListener('click', (e) => {
          e.stopPropagation();
          this.send(OmniOSProtocol.OPCODES.APP_ACTION, { appId: 'system', action: 'dismiss_notification', id: btn.getAttribute('data-id') });
        });
      });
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
