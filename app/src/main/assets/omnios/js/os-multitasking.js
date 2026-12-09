/**
 * OmniOS Desktop Multitasking, Spotlight, Context Menus, Snap Assist,
 * Live Android Notification Toasts & Phone/Web App Launcher Module
 */
window.OmniOS = window.OmniOS || {};

(function (OmniOS) {
  'use strict';

  const RESOLUTION_OPTIONS = [
    { id: 'auto',  label: 'Auto'  },
    { id: '720p',  label: '720p'  },
    { id: '900p',  label: '900p'  },
    { id: '1080p', label: '1080p' },
    { id: '1440p', label: '1440p' },
    { id: '4k',    label: '4K'    }
  ];

  OmniOS.OSMultitasking = {
    _initialized: false,
    _client: null,
    _altTabOpen: false,
    _altTabItems: [],
    _altTabIndex: 0,
    _spotlightOpen: false,
    _spotlightIndex: 0,
    _spotlightResults: [],
    _spotlightSearchTimer: null,
    _launcherTab: 'omnios', // 'omnios' | 'webapps' | 'phone'
    _phoneAppsCache: null,
    _phoneAppsLoading: false,
    _androidNotifications: [],
    _toastTimers: new Map(),

    init(client) {
      this._client = client || window.omniClient || window.OmniOSClientInstance || null;
      if (this._initialized) return;
      this._initialized = true;

      this._bindDesktopAndDockContextMenus();
      this._bindDockHoverPreviews();
      this._bindGlobalDismissHandlers();
      this._bindSpotlightInput();
    },

    getClient() {
      return this._client || window.omniClient || window.OmniOSClientInstance || null;
    },

    // =========================================================================
    // 1. LIVE PROJECTION RESOLUTION SWITCHER (FROM DESKTOP UI)
    // =========================================================================
    async selectResolutionPreset(presetId) {
      const client = this.getClient();
      const normalized = String(presetId || 'auto').trim().toLowerCase();
      OmniOS.ResolutionStage?.applyResolutionPreset?.(normalized, { forceNotify: true });

      if (client) {
        if (client.serverState?.adminConfig) {
          client.serverState.adminConfig.projectionResolution = normalized;
        }
        try {
          await fetch(client.withAuth('/api/omnios/display/resolution'), {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ resolution: normalized })
          });
        } catch (_) {
          client.send?.(OmniOSProtocol?.OPCODES?.APP_ACTION, {
            appId: 'system',
            action: 'set_resolution',
            resolution: normalized
          });
        }
        this.enhanceQuickPanel(client);
        const label = RESOLUTION_OPTIONS.find(r => r.id === normalized)?.label || normalized.toUpperCase();
        OmniOS.ContinuumIsland?.showActivity?.(`Display ${label}`, false, 2000);
      }
    },

    // =========================================================================
    // 2. ALT+TAB WINDOW SWITCHER HUD
    // =========================================================================
    cycleAltTab(direction = 1) {
      const client = this.getClient();
      if (!client) return;
      const hud = document.getElementById('omnios-alttab-hud');
      if (!hud) return;

      const windows = Object.entries(client.serverState?.windows || {})
        .filter(([, w]) => Boolean(w))
        .map(([winId, w]) => ({ winId, ...w }))
        .sort((a, b) => (b.zIndex || 0) - (a.zIndex || 0));

      if (windows.length === 0) return;

      if (!this._altTabOpen) {
        this._altTabOpen = true;
        this._altTabItems = windows;
        this._altTabIndex = windows.length > 1 ? (direction > 0 ? 1 : windows.length - 1) : 0;
      } else {
        const len = this._altTabItems.length;
        this._altTabIndex = (this._altTabIndex + direction + len) % len;
      }

      this._renderAltTabHud(client, hud);
      hud.classList.remove('hidden');
    },

    _renderAltTabHud(client, hud) {
      hud.innerHTML = `
        <div class="omnios-alttab-panel">
          <div class="omnios-alttab-grid">
            ${this._altTabItems.map((w, idx) => `
              <button type="button" class="omnios-alttab-card ${idx === this._altTabIndex ? 'active' : ''}" data-alttab-idx="${idx}">
                <div class="omnios-alttab-icon">${client.getAppIconSvg?.(w.appId, 28) || '🪟'}</div>
                <div class="omnios-alttab-title">${client.escapeHtml(w.title || w.appId)}</div>
                ${w.isMinimized ? '<span class="omnios-alttab-badge">Minimized</span>' : ''}
              </button>
            `).join('')}
          </div>
        </div>
      `;
      hud.querySelectorAll('.omnios-alttab-card').forEach(btn => {
        btn.addEventListener('click', () => {
          const idx = parseInt(btn.getAttribute('data-alttab-idx') || '0', 10);
          this._altTabIndex = idx;
          this.commitAltTab();
        });
      });
    },

    commitAltTab() {
      if (!this._altTabOpen) return;
      this._altTabOpen = false;
      const hud = document.getElementById('omnios-alttab-hud');
      hud?.classList.add('hidden');

      const picked = this._altTabItems[this._altTabIndex];
      const client = this.getClient();
      if (!picked || !client) return;

      if (OmniOS.Workspaces?.getWorkspaceForWindow) {
        const ws = OmniOS.Workspaces.getWorkspaceForWindow(picked.winId, picked.appId);
        if (ws && ws !== OmniOS.Workspaces.activeWorkspace) {
          (OmniOS.Workspaces.switchTo || OmniOS.Workspaces.switchWorkspace)?.call(OmniOS.Workspaces, ws);
        }
      }
      if (picked.isMinimized) {
        client.send?.(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'restore', winId: picked.winId });
      }
      client.send?.(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'focus', winId: picked.winId });
    },

    // =========================================================================
    // 3. SNAP ASSIST PICKER (OPPOSITE HALF WINDOW TILING)
    // =========================================================================
    showSnapAssist(snappedWinId, snappedZone) {
      const client = this.getClient();
      const overlay = document.getElementById('omnios-snap-assist');
      if (!client || !overlay) return;
      if (snappedZone !== 'left_half' && snappedZone !== 'right_half') {
        this.hideSnapAssist();
        return;
      }

      const oppositeZone = snappedZone === 'left_half' ? 'right_half' : 'left_half';
      const activeWs = OmniOS.Workspaces?.activeWorkspace || 1;
      const candidates = Object.entries(client.serverState?.windows || {})
        .filter(([id, w]) => {
          if (!w || id === snappedWinId || w.isMinimized) return false;
          const ws = OmniOS.Workspaces ? OmniOS.Workspaces.getWorkspaceForWindow(id, w.appId) : 1;
          return ws === activeWs;
        })
        .map(([winId, w]) => ({ winId, ...w }));

      if (candidates.length === 0) {
        this.hideSnapAssist();
        return;
      }

      const area = client.getSafeWorkArea?.({ includeDockMargin: false }) || { width: 1280, height: 720 };
      const halfW = Math.round(area.width / 2);
      const x = oppositeZone === 'right_half' ? halfW + 14 : 14;
      const w = Math.max(240, halfW - 28);
      const h = Math.max(200, area.height - 28);

      overlay.style.left = `${x}px`;
      overlay.style.top = '14px';
      overlay.style.width = `${w}px`;
      overlay.style.height = `${h}px`;

      overlay.innerHTML = `
        <div class="omnios-snap-assist-header">
          <span>Snap Assist</span>
          <button type="button" class="omnios-snap-assist-close" id="omnios-snap-assist-close">✕</button>
        </div>
        <div class="omnios-snap-assist-grid">
          ${candidates.slice(0, 6).map(c => `
            <button type="button" class="omnios-snap-assist-card" data-snap-win="${client.escapeAttr(c.winId)}">
              <div class="omnios-snap-assist-icon">${client.getAppIconSvg?.(c.appId, 24) || '🪟'}</div>
              <div class="omnios-snap-assist-title">${client.escapeHtml(c.title || c.appId)}</div>
            </button>
          `).join('')}
        </div>
      `;

      overlay.classList.remove('hidden');
      overlay.querySelector('#omnios-snap-assist-close')?.addEventListener('click', () => this.hideSnapAssist());
      overlay.querySelectorAll('.omnios-snap-assist-card').forEach(btn => {
        btn.addEventListener('click', () => {
          const targetWinId = btn.getAttribute('data-snap-win');
          this.hideSnapAssist();
          if (targetWinId) {
            client.snapWindowToZone?.(targetWinId, oppositeZone);
            client.send?.(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'focus', winId: targetWinId });
          }
        });
      });
    },

    hideSnapAssist() {
      document.getElementById('omnios-snap-assist')?.classList.add('hidden');
    },

    // =========================================================================
    // 4. CTRL+SPACE SPOTLIGHT GLOBAL COMMAND PALETTE
    // =========================================================================
    toggleSpotlight() {
      if (this._spotlightOpen) this.closeSpotlight();
      else this.openSpotlight();
    },

    openSpotlight() {
      const overlay = document.getElementById('omnios-spotlight-overlay');
      const input = document.getElementById('omnios-spotlight-input');
      if (!overlay) return;

      this.hideContextMenu();
      this.hideSnapAssist();
      this._spotlightOpen = true;
      this._spotlightIndex = 0;
      overlay.classList.remove('hidden');

      if (input) {
        input.value = '';
        setTimeout(() => input.focus(), 20);
      }
      this._loadPhoneAppsIfNeeded();
      this._updateSpotlightResults('');
    },

    closeSpotlight() {
      this._spotlightOpen = false;
      clearTimeout(this._spotlightSearchTimer);
      document.getElementById('omnios-spotlight-overlay')?.classList.add('hidden');
    },

    _bindSpotlightInput() {
      const overlay = document.getElementById('omnios-spotlight-overlay');
      const input = document.getElementById('omnios-spotlight-input');
      if (!overlay || !input) return;

      overlay.addEventListener('pointerdown', (e) => {
        if (e.target === overlay) this.closeSpotlight();
      });

      input.addEventListener('input', () => {
        const q = input.value || '';
        this._spotlightIndex = 0;
        this._updateSpotlightResults(q);
      });

      input.addEventListener('keydown', (e) => {
        if (e.key === 'Escape') {
          e.preventDefault();
          this.closeSpotlight();
        } else if (e.key === 'ArrowDown') {
          e.preventDefault();
          if (this._spotlightResults.length > 0) {
            this._spotlightIndex = (this._spotlightIndex + 1) % this._spotlightResults.length;
            this._renderSpotlightList();
          }
        } else if (e.key === 'ArrowUp') {
          e.preventDefault();
          if (this._spotlightResults.length > 0) {
            this._spotlightIndex = (this._spotlightIndex - 1 + this._spotlightResults.length) % this._spotlightResults.length;
            this._renderSpotlightList();
          }
        } else if (e.key === 'Enter') {
          e.preventDefault();
          const chosen = this._spotlightResults[this._spotlightIndex];
          if (chosen && typeof chosen.run === 'function') {
            this.closeSpotlight();
            chosen.run();
          }
        }
      });
    },

    _updateSpotlightResults(rawQuery) {
      const client = this.getClient();
      if (!client) return;
      const q = String(rawQuery || '').trim().toLowerCase();
      const results = [];

      // 1) OmniOS Native Desktop Apps
      const allowed = new Set(client.serverState?.adminConfig?.allowedApps || []);
      const nativeApps = [
        { id: 'browser', name: 'Web Browser' },
        { id: 'files', name: 'File Manager' },
        { id: 'office_viewer', name: 'Office & Slides' },
        { id: 'pdf', name: 'PDF Reader' },
        { id: 'markdown_studio', name: 'Markdown Studio' },
        { id: 'code_studio', name: 'Code Studio' },
        { id: 'table_studio', name: 'Table Studio' },
        { id: 'photo_studio', name: 'Photo Studio' },
        { id: 'file_converter', name: 'File Converter' },
        { id: 'syncplay', name: 'SyncPlay' },
        { id: 'video', name: 'Video Player' },
        { id: 'music', name: 'Music' },
        { id: 'terminal', name: 'Terminal' },
        { id: 'sysmon', name: 'System Monitor' },
        { id: 'settings', name: 'Settings' }
      ];
      nativeApps.forEach(a => {
        if (allowed.size > 0 && !allowed.has(a.id)) return;
        if (!q || a.name.toLowerCase().includes(q) || a.id.includes(q)) {
          results.push({
            group: 'OmniOS Apps',
            title: a.name,
            badge: 'App',
            iconHtml: client.getAppIconSvg?.(a.id, 20) || '◈',
            run: () => client.launchApp?.(a.id)
          });
        }
      });

      // 2) Pinned Desktop Web Apps
      (OmniOS.WebApps?.CATALOG || []).forEach(w => {
        if (!q || w.title.toLowerCase().includes(q) || w.short.toLowerCase().includes(q) || w.category.toLowerCase().includes(q)) {
          results.push({
            group: 'Web Apps',
            title: w.title,
            badge: 'Web',
            iconHtml: `<span class="omnios-spot-badge" style="background:${w.color};">${w.badge}</span>`,
            run: () => OmniOS.WebApps.launch(client, w, true)
          });
        }
      });

      // 3) Installed Android Phone Apps
      if (Array.isArray(this._phoneAppsCache) && this._phoneAppsCache.length > 0) {
        const matchedPhone = this._phoneAppsCache.filter(p =>
          !q ? false : (p.label.toLowerCase().includes(q) || p.packageName.toLowerCase().includes(q))
        ).slice(0, 8);
        matchedPhone.forEach(p => {
          results.push({
            group: 'Phone Apps',
            title: p.label,
            badge: 'Phone',
            iconHtml: `<img class="omnios-spot-app-img" src="${client.withAuth(`/api/omnios/apps/icon?pkg=${encodeURIComponent(p.packageName)}`)}" alt="" />`,
            run: () => this.launchPhoneApp(p.packageName, p.label)
          });
        });
      }

      // 4) Quick Display & Resolution Commands
      RESOLUTION_OPTIONS.forEach(res => {
        const label = `Display Resolution: ${res.label}`;
        if (q && (`resolution ${res.label} ${res.id} display 4k 1080p 720p`.toLowerCase().includes(q) || label.toLowerCase().includes(q))) {
          results.push({
            group: 'Display',
            title: label,
            badge: 'Display',
            iconHtml: '🖥',
            run: () => this.selectResolutionPreset(res.id)
          });
        }
      });

      if (q && ('auto tile layout windows'.includes(q) || 'tile'.includes(q))) {
        results.push({
          group: 'Actions',
          title: 'Auto-Tile Open Windows',
          badge: 'Layout',
          iconHtml: '⊞',
          run: () => client.applyAutoTileLayout?.()
        });
      }

      if (q && (q.startsWith('http') || q.includes('.'))) {
        results.push({
          group: 'Web',
          title: `Open "${rawQuery.trim()}" in Browser`,
          badge: 'Go',
          iconHtml: '🌐',
          run: () => client.launchApp?.('browser', { url: rawQuery.trim() })
        });
      }

      this._spotlightResults = results.slice(0, 14);
      this._renderSpotlightList();

      // 5) Debounced Phone Files Search
      clearTimeout(this._spotlightSearchTimer);
      if (q.length >= 2) {
        this._spotlightSearchTimer = setTimeout(async () => {
          try {
            const res = await fetch(client.withAuth(`/api/files/search?q=${encodeURIComponent(q)}`));
            if (!res.ok || !this._spotlightOpen) return;
            const data = await res.json();
            const items = Array.isArray(data?.results) ? data.results : (Array.isArray(data) ? data : []);
            const fileHits = items.slice(0, 6).map(f => ({
              group: 'Phone Files',
              title: f.name || f.path || 'File',
              badge: f.isDir ? 'Folder' : 'File',
              iconHtml: f.isDir ? '📁' : '📄',
              run: () => {
                if (f.isDir) {
                  client.openApp?.('files', { dir: f.path });
                } else {
                  client.sendWindowAction?.({ action: 'open_shared_file', path: f.path });
                }
              }
            }));
            if (fileHits.length > 0 && this._spotlightOpen) {
              this._spotlightResults = [...this._spotlightResults.slice(0, 10), ...fileHits].slice(0, 16);
              this._renderSpotlightList();
            }
          } catch (_) {}
        }, 180);
      }
    },

    _renderSpotlightList() {
      const listEl = document.getElementById('omnios-spotlight-results');
      const client = this.getClient();
      if (!listEl || !client) return;

      if (this._spotlightResults.length === 0) {
        listEl.innerHTML = `<div class="omnios-spotlight-empty">No matching apps, files, or actions</div>`;
        return;
      }

      listEl.innerHTML = this._spotlightResults.map((item, idx) => `
        <button type="button" class="omnios-spotlight-row ${idx === this._spotlightIndex ? 'active' : ''}" data-spot-idx="${idx}">
          <span class="omnios-spotlight-icon">${item.iconHtml}</span>
          <span class="omnios-spotlight-title">${client.escapeHtml(item.title)}</span>
          <span class="omnios-spotlight-badge">${client.escapeHtml(item.badge || item.group)}</span>
        </button>
      `).join('');

      listEl.querySelectorAll('.omnios-spotlight-row').forEach(btn => {
        btn.addEventListener('click', () => {
          const idx = parseInt(btn.getAttribute('data-spot-idx') || '0', 10);
          const item = this._spotlightResults[idx];
          if (item && typeof item.run === 'function') {
            this.closeSpotlight();
            item.run();
          }
        });
      });
    },

    // =========================================================================
    // 5. DESKTOP & TASKBAR RIGHT-CLICK CONTEXT MENUS
    // =========================================================================
    showContextMenu(clientX, clientY, items) {
      const menu = document.getElementById('omnios-context-menu');
      const client = this.getClient();
      if (!menu || !client || !Array.isArray(items) || items.length === 0) return;

      menu.innerHTML = items.map((item, idx) => {
        if (item.divider) return `<div class="omnios-ctx-divider"></div>`;
        return `
          <button type="button" class="omnios-ctx-item ${item.disabled ? 'disabled' : ''} ${item.active ? 'active' : ''}" data-ctx-idx="${idx}" ${item.disabled ? 'disabled' : ''}>
            <span class="omnios-ctx-icon">${item.icon || ''}</span>
            <span class="omnios-ctx-label">${client.escapeHtml(item.label)}</span>
          </button>
        `;
      }).join('');

      menu.classList.remove('hidden');

      const pt = OmniOS.ResolutionStage?.clientToStage
        ? OmniOS.ResolutionStage.clientToStage(clientX, clientY)
        : { x: clientX, y: clientY };
      const bounds = OmniOS.ResolutionStage?.getLogicalSize?.() || { width: window.innerWidth, height: window.innerHeight };
      const menuW = Math.max(190, menu.offsetWidth || 210);
      const menuH = Math.max(100, menu.offsetHeight || 220);
      const clampedX = Math.max(8, Math.min(pt.x, bounds.width - menuW - 8));
      const clampedY = Math.max(8, Math.min(pt.y, bounds.height - menuH - 8));

      menu.style.left = `${Math.round(clampedX)}px`;
      menu.style.top = `${Math.round(clampedY)}px`;

      menu.querySelectorAll('.omnios-ctx-item').forEach(btn => {
        btn.addEventListener('click', (e) => {
          e.stopPropagation();
          const idx = parseInt(btn.getAttribute('data-ctx-idx') || '-1', 10);
          const item = items[idx];
          this.hideContextMenu();
          if (item && !item.disabled && typeof item.action === 'function') {
            item.action();
          }
        });
      });
    },

    hideContextMenu() {
      document.getElementById('omnios-context-menu')?.classList.add('hidden');
    },

    showDockContextMenu(dockItem, clientX, clientY) {
      const client = this.getClient();
      if (!client || !dockItem) return;
      const winId = dockItem.getAttribute('data-win-id');
      const appId = dockItem.getAttribute('data-app-id');
      const openWins = Object.entries(client.serverState?.windows || {})
        .filter(([id, w]) => w && (winId ? id === winId : w.appId === appId));
      const targetEntry = openWins[0] || null;
      const menuItems = [];

      if (targetEntry) {
        const [tid, win] = targetEntry;
        menuItems.push(
          {
            label: win.isMinimized ? 'Restore Window' : 'Minimize Window',
            icon: win.isMinimized ? '◈' : '−',
            action: () => client.send?.(OmniOSProtocol.OPCODES.WINDOW_ACTION, {
              action: win.isMinimized ? 'restore' : 'minimize',
              winId: tid
            })
          },
          { label: 'New Window', icon: '+', action: () => client.openApp?.(appId || win.appId) },
          { divider: true },
          { label: 'Snap Left Half', icon: '◧', action: () => client.snapWindowToZone?.(tid, 'left_half') },
          { label: 'Snap Right Half', icon: '◨', action: () => client.snapWindowToZone?.(tid, 'right_half') },
          { label: 'Toggle Maximize', icon: '⛶', action: () => client.toggleWindowMaximizeLocal?.(tid) },
          { divider: true },
          { label: 'Close Window', icon: '✕', action: () => client.send?.(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'close', winId: tid }) }
        );
      } else if (appId) {
        menuItems.push(
          { label: 'Launch App', icon: '▶', action: () => client.openApp?.(appId) }
        );
      }
      if (menuItems.length > 0) this.showContextMenu(clientX, clientY, menuItems);
    },

    showDesktopContextMenu(clientX, clientY) {
      const client = this.getClient();
      if (!client) return;
      const curRes = OmniOS.ResolutionStage?.activePresetId || 'auto';
      const curScale = client.serverState?.adminConfig?.uiDensityPercent || 100;
      const iconsShown = Boolean(client.serverState?.adminConfig?.showDesktopIcons);
      const ambientEl = document.getElementById('dex-ambient-widgets');
      const ambientHidden = ambientEl ? ambientEl.classList.contains('hidden') : false;

      this.showContextMenu(clientX, clientY, [
        { label: 'Spotlight Search', icon: '⌕', action: () => this.openSpotlight() },
        { label: 'New Browser Window', icon: '🌐', action: () => client.openApp?.('browser') },
        {
          label: 'New Folder',
          icon: '📁',
          action: async () => {
            try {
              const name = `New Folder ${new Date().getMinutes()}${new Date().getSeconds()}`;
              const res = await fetch(client.withAuth('/api/files/mkdir'), {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ parentPath: '', name })
              });
              const payload = await res.json().catch(() => null);
              if (res.ok && payload?.success !== false) {
                client.showNotificationToast?.({ title: 'Folder Created', body: payload?.name || name });
                client.openApp?.('files');
              } else {
                client.showNotificationToast?.({
                  title: 'Could Not Create Folder',
                  body: payload?.error || `Server returned ${res.status}`
                });
              }
            } catch (_) {
              client.showNotificationToast?.({ title: 'Could Not Create Folder', body: 'Host connection failed' });
            }
          }
        },
        { label: 'Refresh Desktop', icon: '↻', action: () => { client.renderDesktopShortcuts?.(); client.renderDock?.(); } },
        { divider: true },
        { label: 'Auto-Tile Windows', icon: '⊞', action: () => client.applyAutoTileLayout?.() },
        {
          label: iconsShown ? 'Hide Desktop Icons' : 'Show Desktop Icons',
          icon: '▦',
          action: () => client.sendAdminCommand?.({ cmd: 'set_show_desktop_icons', showDesktopIcons: !iconsShown })
        },
        {
          label: ambientHidden ? 'Show Ambient Widgets' : 'Hide Ambient Widgets',
          icon: '◷',
          action: () => ambientEl?.classList.toggle('hidden')
        },
        {
          label: `Display Scale: ${curScale === 100 ? '115%' : curScale >= 115 ? '90%' : '100%'}`,
          icon: 'Aa',
          action: () => {
            const nextScale = curScale === 100 ? 115 : (curScale >= 115 ? 90 : 100);
            client.sendAdminCommand?.({ cmd: 'set_ui_density', uiDensityPercent: nextScale });
          }
        },
        { divider: true },
        { label: 'Resolution: Auto', icon: '🖥', active: curRes === 'auto', action: () => this.selectResolutionPreset('auto') },
        { label: 'Resolution: 720p', icon: '🖥', active: curRes === '720p', action: () => this.selectResolutionPreset('720p') },
        { label: 'Resolution: 1080p', icon: '🖥', active: curRes === '1080p', action: () => this.selectResolutionPreset('1080p') },
        { label: 'Resolution: 4K', icon: '🖥', active: curRes === '4k', action: () => this.selectResolutionPreset('4k') },
        { divider: true },
        { label: 'Desktop Settings', icon: '⚙', action: () => client.openApp?.('settings') }
      ]);
    },

    _bindDesktopAndDockContextMenus() {
      // Bridge remote touchpad right-clicks routed through DesktopExtras onto our unified menu
      if (OmniOS.DesktopExtras) {
        OmniOS.DesktopExtras.showContextMenu = (x, y) => this.showDesktopContextMenu(x, y);
        OmniOS.DesktopExtras.showDockJumpList = (appId, x, y) => {
          const fakeItem = document.querySelector(`.dock-item[data-app-id="${appId}"]`) || { getAttribute: (k) => (k === 'data-app-id' ? appId : null) };
          this.showDockContextMenu(fakeItem, x, y);
        };
      }
    },

    _bindDockHoverPreviews() {
      const dock = document.getElementById('dock');
      if (!dock) return;
      let previewEl = document.getElementById('omnios-dock-preview');
      if (!previewEl) {
        previewEl = document.createElement('div');
        previewEl.id = 'omnios-dock-preview';
        previewEl.className = 'omnios-dock-preview hidden';
        document.body.appendChild(previewEl);
      }
      let hideTimer = null;

      const scheduleHide = () => {
        clearTimeout(hideTimer);
        hideTimer = setTimeout(() => previewEl.classList.add('hidden'), 180);
      };

      dock.addEventListener('pointerover', (e) => {
        const item = e.target?.closest?.('.dock-item[data-app-id]');
        if (!item) return;
        const client = this.getClient();
        if (!client) return;
        const appId = item.getAttribute('data-app-id');
        const matches = Object.entries(client.serverState?.windows || {})
          .filter(([, w]) => w && w.appId === appId);
        if (matches.length === 0) {
          previewEl.classList.add('hidden');
          return;
        }
        clearTimeout(hideTimer);
        previewEl.innerHTML = matches.slice(0, 3).map(([wid, w]) => {
          const ws = OmniOS.Workspaces?.getWorkspaceForWindow?.(wid, w.appId) || 1;
          return `
            <div class="omnios-dock-prev-row" data-prev-win="${client.escapeAttr(wid)}">
              <span class="omnios-dock-prev-title">${client.escapeHtml(w.title || w.appId)}</span>
              <span class="omnios-dock-prev-ws">D${ws}</span>
              ${w.closable !== false ? `<button type="button" class="omnios-dock-prev-close" data-prev-close="${client.escapeAttr(wid)}">✕</button>` : ''}
            </div>
          `;
        }).join('');

        previewEl.querySelectorAll('.omnios-dock-prev-row').forEach(row => {
          row.addEventListener('click', (ev) => {
            if (ev.target?.closest?.('.omnios-dock-prev-close')) return;
            const wid = row.getAttribute('data-prev-win');
            const w = client.serverState?.windows?.[wid];
            if (w?.isMinimized) client.send?.(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'restore', winId: wid });
            client.send?.(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'focus', winId: wid });
            previewEl.classList.add('hidden');
          });
        });
        previewEl.querySelectorAll('.omnios-dock-prev-close').forEach(btn => {
          btn.addEventListener('click', (ev) => {
            ev.stopPropagation();
            const wid = btn.getAttribute('data-prev-close');
            client.send?.(OmniOSProtocol.OPCODES.WINDOW_ACTION, { action: 'close', winId: wid });
            previewEl.classList.add('hidden');
          });
        });

        const rect = item.getBoundingClientRect();
        const pt = OmniOS.ResolutionStage?.clientToStage
          ? OmniOS.ResolutionStage.clientToStage(rect.left + rect.width / 2, rect.top)
          : { x: rect.left + rect.width / 2, y: rect.top };
        const bounds = OmniOS.ResolutionStage?.getLogicalSize?.() || { width: window.innerWidth, height: window.innerHeight };
        previewEl.classList.remove('hidden');
        const pw = previewEl.offsetWidth || 200;
        const left = Math.max(10, Math.min(bounds.width - pw - 10, pt.x - pw / 2));
        previewEl.style.left = `${Math.round(left)}px`;
        previewEl.style.top = `${Math.max(10, Math.round(pt.y - (previewEl.offsetHeight || 48) - 10))}px`;
      });

      dock.addEventListener('pointerout', (e) => {
        if (!e.relatedTarget || !dock.contains(e.relatedTarget)) {
          scheduleHide();
        }
      });
      previewEl.addEventListener('pointerenter', () => clearTimeout(hideTimer));
      previewEl.addEventListener('pointerleave', scheduleHide);
    },

    _bindGlobalDismissHandlers() {
      document.addEventListener('pointerdown', (e) => {
        const menu = document.getElementById('omnios-context-menu');
        if (menu && !menu.classList.contains('hidden') && !menu.contains(e.target)) {
          this.hideContextMenu();
        }
        const snap = document.getElementById('omnios-snap-assist');
        if (snap && !snap.classList.contains('hidden') && !snap.contains(e.target)) {
          this.hideSnapAssist();
        }
      });
    },

    dismissTopOverlay() {
      if (this._spotlightOpen) { this.closeSpotlight(); return; }
      if (this._altTabOpen) { this._altTabOpen = false; document.getElementById('omnios-alttab-hud')?.classList.add('hidden'); return; }
      const menu = document.getElementById('omnios-context-menu');
      if (menu && !menu.classList.contains('hidden')) { this.hideContextMenu(); return; }
      const snap = document.getElementById('omnios-snap-assist');
      if (snap && !snap.classList.contains('hidden')) { this.hideSnapAssist(); return; }
    },

    // =========================================================================
    // 6. ANDROID NOTIFICATIONS MIRRORING (LIVE TOASTS + CENTER INTEGRATION)
    // =========================================================================
    setAndroidNotifications(list) {
      if (!Array.isArray(list)) return;
      this._androidNotifications = list;
      this.enhanceNotificationCenter(this.getClient());
    },

    pushAndroidNotification(notif) {
      if (!notif || !notif.key) return;
      const idx = this._androidNotifications.findIndex(n => n.key === notif.key);
      if (idx >= 0) this._androidNotifications[idx] = notif;
      else this._androidNotifications.unshift(notif);
      if (this._androidNotifications.length > 35) this._androidNotifications.length = 35;

      this._showAndroidToast(notif);
      this.enhanceNotificationCenter(this.getClient());
    },

    removeAndroidNotification(key) {
      if (!key) return;
      this._androidNotifications = this._androidNotifications.filter(n => n.key !== key);
      const stack = document.getElementById('omnios-android-toast-stack');
      stack?.querySelector(`[data-anotif-key="${CSS.escape(key)}"]`)?.remove();
      this.enhanceNotificationCenter(this.getClient());
    },

    async dismissAndroidNotification(key) {
      if (!key) return;
      this.removeAndroidNotification(key);
      const client = this.getClient();
      if (!client) return;
      try {
        await fetch(client.withAuth('/api/omnios/notifications/dismiss'), {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ key })
        });
      } catch (_) {}
    },

    _showAndroidToast(notif) {
      const stack = document.getElementById('omnios-android-toast-stack');
      const client = this.getClient();
      if (!stack || !client) return;
      const adminCfg = client.serverState?.adminConfig;
      if (notif.suppressToast || adminCfg?.dndEnabled || adminCfg?.presentationModeEnabled) return;

      const existing = stack.querySelector(`[data-anotif-key="${CSS.escape(notif.key)}"]`);
      if (existing) existing.remove();

      const card = document.createElement('div');
      card.className = 'omnios-android-toast';
      card.setAttribute('data-anotif-key', notif.key);
      card.innerHTML = `
        <div class="omnios-android-toast-head">
          <span class="omnios-android-toast-app">${client.escapeHtml(notif.appName || 'Phone')}</span>
          <button type="button" class="omnios-android-toast-close" title="Dismiss on Phone">✕</button>
        </div>
        ${notif.title ? `<div class="omnios-android-toast-title">${client.escapeHtml(notif.title)}</div>` : ''}
        ${notif.text ? `<div class="omnios-android-toast-body">${client.escapeHtml(notif.text)}</div>` : ''}
      `;

      card.querySelector('.omnios-android-toast-close')?.addEventListener('click', (e) => {
        e.stopPropagation();
        this.dismissAndroidNotification(notif.key);
      });

      stack.prepend(card);
      while (stack.children.length > 3) {
        stack.lastElementChild?.remove();
      }

      clearTimeout(this._toastTimers.get(notif.key));
      this._toastTimers.set(notif.key, setTimeout(() => {
        card.classList.add('fading');
        setTimeout(() => card.remove(), 260);
      }, 6500));
    },

    enhanceNotificationCenter(client) {
      const nc = document.getElementById('notification-center');
      if (!nc || !client) return;
      let section = nc.querySelector('#omnios-phone-notif-section');
      if (!section) {
        section = document.createElement('div');
        section.id = 'omnios-phone-notif-section';
        section.className = 'omnios-phone-notif-section';
        nc.appendChild(section);
      }

      if (this._androidNotifications.length === 0) {
        section.innerHTML = '';
        return;
      }

      section.innerHTML = `
        <div class="omnios-phone-notif-heading">Phone Notifications (${this._androidNotifications.length})</div>
        <div class="omnios-phone-notif-list">
          ${this._androidNotifications.slice(0, 12).map(n => `
            <div class="omnios-phone-notif-card" data-key="${client.escapeAttr(n.key)}">
              <div class="omnios-phone-notif-meta">
                <span>${client.escapeHtml(n.appName || 'Android')}</span>
                ${n.isClearable !== false ? `<button type="button" class="omnios-phone-notif-dismiss" data-dismiss-key="${client.escapeAttr(n.key)}">✕</button>` : ''}
              </div>
              ${n.title ? `<div class="omnios-phone-notif-title">${client.escapeHtml(n.title)}</div>` : ''}
              ${n.text ? `<div class="omnios-phone-notif-text">${client.escapeHtml(n.text)}</div>` : ''}
            </div>
          `).join('')}
        </div>
      `;

      section.querySelectorAll('.omnios-phone-notif-dismiss').forEach(btn => {
        btn.addEventListener('click', (e) => {
          e.stopPropagation();
          this.dismissAndroidNotification(btn.getAttribute('data-dismiss-key'));
        });
      });
    },

    // =========================================================================
    // 7. ENHANCED 9-DOT APP LAUNCHER (OMNIOS / WEB APPS / PHONE APPS)
    // =========================================================================
    async _loadPhoneAppsIfNeeded() {
      if (this._phoneAppsCache || this._phoneAppsLoading) return;
      const client = this.getClient();
      if (!client) return;
      this._phoneAppsLoading = true;
      try {
        const res = await fetch(client.withAuth('/api/omnios/apps'));
        if (res.ok) {
          const data = await res.json();
          this._phoneAppsCache = Array.isArray(data?.apps) ? data.apps : [];
        }
      } catch (_) {
        this._phoneAppsCache = [];
      } finally {
        this._phoneAppsLoading = false;
      }
    },

    async launchPhoneApp(packageName, label) {
      const client = this.getClient();
      if (!client || !packageName) return;
      try {
        const res = await fetch(client.withAuth('/api/omnios/apps/launch'), {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ packageName })
        });
        const data = await res.json();
        if (data?.success) {
          client.showNotificationToast?.({
            title: label || packageName,
            body: data.displayId > 0 ? 'Launched on external display' : 'Launched on phone'
          });
        }
      } catch (_) {}
    },

    enhanceLauncher(client) {
      const overlay = document.getElementById('launcher-overlay');
      const grid = document.getElementById('launcher-grid');
      if (!overlay || !grid || !client) return;

      let tabsBar = overlay.querySelector('#omnios-launcher-tabs');
      if (!tabsBar) {
        tabsBar = document.createElement('div');
        tabsBar.id = 'omnios-launcher-tabs';
        tabsBar.className = 'omnios-launcher-tabs';
        grid.parentNode.insertBefore(tabsBar, grid);
      }

      tabsBar.innerHTML = `
        <button type="button" class="omnios-ltab ${this._launcherTab === 'omnios' ? 'active' : ''}" data-ltab="omnios">OmniOS</button>
        <button type="button" class="omnios-ltab ${this._launcherTab === 'webapps' ? 'active' : ''}" data-ltab="webapps">Web Apps</button>
        <button type="button" class="omnios-ltab ${this._launcherTab === 'phone' ? 'active' : ''}" data-ltab="phone">Phone Apps</button>
      `;

      tabsBar.querySelectorAll('.omnios-ltab').forEach(btn => {
        btn.addEventListener('click', async (e) => {
          e.stopPropagation();
          this._launcherTab = btn.getAttribute('data-ltab') || 'omnios';
          if (this._launcherTab === 'phone') {
            await this._loadPhoneAppsIfNeeded();
          }
          if (this._launcherTab === 'omnios') {
            client.renderLauncher?.();
          } else {
            this._renderCustomLauncherGrid(client, grid);
            this.enhanceLauncher(client);
          }
        });
      });

      if (this._launcherTab !== 'omnios') {
        this._renderCustomLauncherGrid(client, grid);
      }
    },

    _renderCustomLauncherGrid(client, grid) {
      const searchInput = document.getElementById('launcher-search-input');
      const q = (searchInput?.value || '').trim().toLowerCase();

      if (this._launcherTab === 'webapps') {
        const list = (OmniOS.WebApps?.CATALOG || []).filter(w =>
          !q || w.title.toLowerCase().includes(q) || w.short.toLowerCase().includes(q)
        );
        grid.innerHTML = list.map(w => `
          <button type="button" class="launcher-app-tile omnios-webapp-tile" data-webapp-id="${client.escapeAttr(w.id)}">
            <span class="omnios-webapp-tile-icon" style="background:${w.color}24; color:${w.color}; border:1px solid ${w.color}66;">${w.badge}</span>
            <span class="launcher-app-label">${client.escapeHtml(w.short)}</span>
          </button>
        `).join('');

        grid.querySelectorAll('.omnios-webapp-tile').forEach(btn => {
          btn.addEventListener('click', () => {
            const wid = btn.getAttribute('data-webapp-id');
            document.getElementById('launcher-overlay')?.classList.add('hidden');
            OmniOS.WebApps?.launch?.(client, wid, true);
          });
        });
        return;
      }

      if (this._launcherTab === 'phone') {
        if (!Array.isArray(this._phoneAppsCache)) {
          grid.innerHTML = `<div class="omnios-launcher-empty">Loading phone apps...</div>`;
          this._loadPhoneAppsIfNeeded().then(() => {
            if (this._launcherTab === 'phone') this._renderCustomLauncherGrid(client, grid);
          });
          return;
        }
        const list = this._phoneAppsCache.filter(p =>
          !q || p.label.toLowerCase().includes(q) || p.packageName.toLowerCase().includes(q)
        ).slice(0, 60);

        if (list.length === 0) {
          grid.innerHTML = `<div class="omnios-launcher-empty">No matching phone apps</div>`;
          return;
        }

        grid.innerHTML = list.map(p => `
          <button type="button" class="launcher-app-tile omnios-phone-tile" data-pkg="${client.escapeAttr(p.packageName)}" data-label="${client.escapeAttr(p.label)}">
            <img class="omnios-phone-tile-icon" src="${client.withAuth(`/api/omnios/apps/icon?pkg=${encodeURIComponent(p.packageName)}`)}" alt="" loading="lazy" />
            <span class="launcher-app-label">${client.escapeHtml(p.label)}</span>
          </button>
        `).join('');

        grid.querySelectorAll('.omnios-phone-tile').forEach(btn => {
          btn.addEventListener('click', () => {
            const pkg = btn.getAttribute('data-pkg');
            const label = btn.getAttribute('data-label');
            document.getElementById('launcher-overlay')?.classList.add('hidden');
            this.launchPhoneApp(pkg, label);
          });
        });
      }
    },

    // =========================================================================
    // 8. QUICK PANEL LIVE RESOLUTION SELECTOR STRIP
    // =========================================================================
    enhanceQuickPanel(client) {
      const panel = document.getElementById('quick-panel');
      if (!panel || !client) return;

      let resBox = panel.querySelector('#omnios-qp-resolution-strip');
      if (!resBox) {
        resBox = document.createElement('div');
        resBox.id = 'omnios-qp-resolution-strip';
        resBox.className = 'omnios-qp-res-box';
        panel.appendChild(resBox);
      }

      const activeId = OmniOS.ResolutionStage?.activePresetId ||
        client.serverState?.adminConfig?.projectionResolution || 'auto';

      resBox.innerHTML = `
        <div class="omnios-qp-res-title">Display Resolution</div>
        <div class="omnios-qp-res-pills">
          ${RESOLUTION_OPTIONS.map(r => `
            <button type="button" class="omnios-qp-res-pill ${activeId === r.id ? 'active' : ''}" data-qp-res="${r.id}">${r.label}</button>
          `).join('')}
        </div>
      `;

      resBox.querySelectorAll('.omnios-qp-res-pill').forEach(btn => {
        btn.addEventListener('click', (e) => {
          e.stopPropagation();
          this.selectResolutionPreset(btn.getAttribute('data-qp-res'));
        });
      });
    }
  };
})(window.OmniOS);
