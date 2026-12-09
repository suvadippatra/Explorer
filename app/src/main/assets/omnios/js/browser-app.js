/**
 * OmniOS Projected Desktop Browser & Pinned Web-App Engine
 *
 * Upgrades OmniOS.AppRenderers.renderBrowserApp with a full desktop-class browser:
 * - True multi-tab isolated WebView pool (each tab keeps its own Host WebView session;
 *   switching tabs hibernates inactive tabs at 0 FPS and wakes the active tab instantly)
 * - Smart Omnibox (Ctrl+L), Search Engine Switcher, Autocomplete, Bookmarks & Pinned Web Apps bar
 * - Zoom Pill (50%–200%, Ctrl +/-/0) & Find-in-Page Bar (Ctrl+F) wired directly to Host WebView
 * - Clipboard Sync (Ctrl+C / Ctrl+V / Ctrl+A) & Right-Click Browser Context Menu
 * - Standalone Desktop Web-App Mode (Google Docs, Sheets, Notion, Figma, ChatGPT, WhatsApp Web)
 * - Resolution-preset-aware viewport negotiation & WebCodecs H.264 + JPEG fallback pipeline
 */
window.OmniOS = window.OmniOS || {};
window.OmniOS.AppRenderers = window.OmniOS.AppRenderers || {};

(function (OmniOS) {
  'use strict';

  const PINNED_WEB_APPS = [
    { id: 'webapp_docs',     title: 'Google Docs',  short: 'Docs',     badge: 'D', color: '#4285F4', url: 'https://docs.google.com',     category: 'Productivity' },
    { id: 'webapp_sheets',   title: 'Google Sheets',short: 'Sheets',   badge: 'S', color: '#0F9D58', url: 'https://sheets.google.com',   category: 'Productivity' },
    { id: 'webapp_notion',   title: 'Notion',       short: 'Notion',   badge: 'N', color: '#1F2937', url: 'https://www.notion.so',       category: 'Workspace' },
    { id: 'webapp_figma',    title: 'Figma',        short: 'Figma',    badge: 'F', color: '#A259FF', url: 'https://www.figma.com',       category: 'Design' },
    { id: 'webapp_chatgpt',  title: 'ChatGPT',      short: 'ChatGPT',  badge: 'C', color: '#10A37F', url: 'https://chatgpt.com',         category: 'Assistant' },
    { id: 'webapp_whatsapp', title: 'WhatsApp Web', short: 'WhatsApp', badge: 'W', color: '#25D366', url: 'https://web.whatsapp.com',    category: 'Messaging' },
    { id: 'webapp_photopea', title: 'Photopea',     short: 'Photopea', badge: 'P', color: '#0EA5E9', url: 'https://www.photopea.com',    category: 'Design' },
    { id: 'webapp_github',   title: 'GitHub',       short: 'GitHub',   badge: 'G', color: '#334155', url: 'https://github.com',          category: 'Developer' },
    { id: 'webapp_youtube',  title: 'YouTube',      short: 'YouTube',  badge: '▶', color: '#EF4444', url: 'https://www.youtube.com',     category: 'Media' }
  ];

  OmniOS.WebApps = {
    CATALOG: PINNED_WEB_APPS,

    getById(id) {
      return PINNED_WEB_APPS.find(w => w.id === id) || null;
    },

    launch(client, appOrId, standalone = true) {
      const entry = typeof appOrId === 'string' ? this.getById(appOrId) : appOrId;
      if (!entry || !client) return;
      client.launchApp('browser', {
        url: entry.url,
        title: entry.title,
        standalone: Boolean(standalone),
        webAppId: entry.id,
        accent: entry.color
      });
    }
  };

  const resolveInputUrl = (rawInput, engine = 'google') => {
    const trimmed = String(rawInput || '').trim();
    if (!trimmed || trimmed === 'about:home' || trimmed === 'about:blank') return 'about:home';
    if (/^https?:\/\//i.test(trimmed)) return trimmed;
    if (/^localhost(:\d+)?(\/.*)?$/i.test(trimmed) || /^(\d{1,3}\.){3}\d{1,3}(:\d+)?(\/.*)?$/.test(trimmed)) {
      return `http://${trimmed}`;
    }
    if (!/\s/.test(trimmed) && /\.[a-z]{2,}(\/|$)/i.test(trimmed)) {
      return `https://${trimmed}`;
    }
    const enc = encodeURIComponent(trimmed);
    if (engine === 'duckduckgo') return `https://duckduckgo.com/?q=${enc}`;
    if (engine === 'wikipedia') return `https://en.wikipedia.org/w/index.php?search=${enc}`;
    if (engine === 'youtube') return `https://www.youtube.com/results?search_query=${enc}`;
    return `https://www.google.com/search?q=${enc}`;
  };

  const hostLabelFromUrl = (url) => {
    if (!url || url === 'about:home') return 'Start Page';
    try {
      const u = new URL(url);
      return u.hostname.replace(/^www\./i, '') || 'Web';
    } catch (_) {
      return url.replace(/^https?:\/\//i, '').split('/')[0] || 'Web';
    }
  };

  OmniOS.AppRenderers.renderBrowserApp = function renderProjectedBrowserApp(client, winId, container, appData) {
    const rawInitial = String(appData?.url || '').trim();
    const initialUrl = (!rawInitial || rawInitial.startsWith('#search'))
      ? 'about:home'
      : resolveInputUrl(rawInitial, 'google');
    let standaloneMode = Boolean(appData?.standalone && initialUrl !== 'about:home');
    let selectedEngine = 'google';
    let nextTabCounter = 1;
    let showBookmarks = !standaloneMode;
    let findBarOpen = false;
    let activePlayer = null;
    let resizeObserver = null;
    let resizeCommitHandler = null;
    let resChangedHandler = null;
    let keydownHandler = null;
    let isSurfacePointerDown = false;
    let lastCanvasRect = { x: 0, y: 0, w: 1, h: 1 };
    let windowVisible = true;
    let destroyed = false;

    const createTab = (url = 'about:home', customTitle = null) => {
      const idx = nextTabCounter++;
      return {
        id: `t${idx}`,
        sessionId: `br-${winId}-t${idx}`,
        title: customTitle || hostLabelFromUrl(url),
        url,
        history: [url],
        historyIdx: 0,
        loading: false,
        sessionStarted: false,
        desktopMode: true,
        zoomPercent: 100,
        canGoBack: false,
        canGoForward: false,
        findMatches: 0,
        findActiveIndex: 0
      };
    };

    const tabs = [createTab(initialUrl, appData?.title || null)];
    let activeTabId = tabs[0].id;
    const getActiveTab = () => tabs.find(t => t.id === activeTabId) || tabs[0];

    const parentWinEl = container.closest?.('.os-window');
    if (parentWinEl) {
      parentWinEl.classList.add('win-unified-browser');
      if (standaloneMode && appData?.title) {
        const titleEl = parentWinEl.querySelector('.win-title');
        if (titleEl) titleEl.textContent = appData.title;
      }
    }

    container.innerHTML = `
      <div class="omni-browser-root ${standaloneMode ? 'standalone-webapp' : ''}" id="br-root-${winId}">
        <div class="omni-browser-tabs ${standaloneMode ? 'hidden' : ''}" id="br-tabs-${winId}"></div>
        <div class="omni-browser-toolbar">
          <div class="omni-browser-nav-group">
            <button type="button" class="omni-browser-nav-btn" id="br-back-${winId}" data-nav-action="back" title="Back (Alt+Left)">◀</button>
            <button type="button" class="omni-browser-nav-btn" id="br-fwd-${winId}" title="Forward (Alt+Right)">▶</button>
            <button type="button" class="omni-browser-nav-btn" id="br-reload-${winId}" title="Reload (Ctrl+R)">↻</button>
            <button type="button" class="omni-browser-nav-btn ${standaloneMode ? 'hidden' : ''}" id="br-home-${winId}" title="Start Page">⌂</button>
          </div>
          <form id="br-form-${winId}" class="omni-browser-omnibox">
            <span class="omni-browser-sec-badge" id="br-sec-${winId}">HOME</span>
            <input
              type="text"
              id="br-url-${winId}"
              class="omni-browser-url-input"
              value="${initialUrl === 'about:home' ? '' : client.escapeHtml(initialUrl)}"
              placeholder="Search or enter URL (Ctrl+L)"
              autocomplete="off"
              spellcheck="false"
            />
            <button type="button" class="omni-browser-inline-btn" id="br-find-btn-${winId}" title="Find in Page (Ctrl+F)">⌕</button>
            <button type="submit" class="os-btn primary small omni-browser-go-btn">Go</button>
            <div class="br-suggest-dropdown hidden" id="br-suggest-${winId}"></div>
          </form>
          <div class="omni-browser-tools-group">
            <div class="omni-browser-zoom-pill" title="Page Zoom">
              <button type="button" class="omni-zoom-step" id="br-zoom-out-${winId}" title="Zoom Out (Ctrl+-)">−</button>
              <button type="button" class="omni-zoom-val" id="br-zoom-val-${winId}" title="Reset Zoom (Ctrl+0)">100%</button>
              <button type="button" class="omni-zoom-step" id="br-zoom-in-${winId}" title="Zoom In (Ctrl++)">+</button>
            </div>
            <button type="button" class="omni-browser-nav-btn" id="br-ua-toggle-${winId}" title="Toggle Desktop / Mobile Site">🖥</button>
            ${standaloneMode ? `<button type="button" class="omni-browser-nav-btn" id="br-expand-tabs-${winId}" title="Show Browser Tabs">⊞</button>` : ''}
            <button type="button" class="omni-browser-nav-btn br-accent-green" id="br-open-host-${winId}" title="Open in Phone Browser">↗</button>
            <button type="button" class="omni-browser-nav-btn br-accent-sky" id="br-host-full-${winId}" title="Full-Screen Stream">⛶</button>
          </div>
        </div>
        <div class="omni-browser-bookmarks ${showBookmarks ? '' : 'hidden'}" id="br-bookmarks-${winId}">
          ${PINNED_WEB_APPS.map(app => `
            <button type="button" class="omni-bm-pill" data-bm-url="${client.escapeAttr(app.url)}" data-bm-title="${client.escapeAttr(app.title)}" title="${client.escapeAttr(app.title)}">
              <span class="omni-bm-dot" style="background:${app.color};">${app.badge}</span>
              <span>${client.escapeHtml(app.short)}</span>
            </button>
          `).join('')}
        </div>
        <div class="omni-browser-findbar hidden" id="br-findbar-${winId}">
          <input type="text" class="omni-find-input" id="br-find-input-${winId}" placeholder="Find in page..." autocomplete="off" spellcheck="false" />
          <span class="omni-find-count" id="br-find-count-${winId}">0 / 0</span>
          <button type="button" class="omni-find-btn" id="br-find-prev-${winId}" title="Previous Match">▲</button>
          <button type="button" class="omni-find-btn" id="br-find-next-${winId}" title="Next Match">▼</button>
          <button type="button" class="omni-find-btn" id="br-find-close-${winId}" title="Close Find (Esc)">✕</button>
        </div>
        <div class="omni-browser-progress-track">
          <div class="omni-browser-progress-bar" id="br-progress-${winId}"></div>
        </div>
        <div class="omni-browser-stage" id="br-stage-${winId}">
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
            <form class="br-home-search-form" id="br-home-search-form-${winId}">
              <input
                type="text"
                id="br-home-search-input-${winId}"
                class="br-home-search-input"
                placeholder="Search the web or enter an address..."
                autocomplete="off"
                spellcheck="false"
              />
              <button type="submit" class="os-btn primary small" style="border-radius:999px; padding:7px 16px;">Search</button>
              <div class="br-suggest-dropdown hidden" id="br-home-suggest-${winId}"></div>
            </form>
            <div class="br-home-grid">
              ${PINNED_WEB_APPS.map(app => `
                <button type="button" class="br-home-card" data-launch-url="${client.escapeAttr(app.url)}" data-launch-title="${client.escapeAttr(app.title)}">
                  <span class="br-home-card-icon" style="background:${app.color}22; color:${app.color}; border:1px solid ${app.color}55;">${app.badge}</span>
                  <span class="br-home-card-title">${client.escapeHtml(app.short)}</span>
                </button>
              `).join('')}
            </div>
          </div>
          <div class="omni-browser-live-surface hidden" id="br-live-surface-${winId}" tabindex="0">
            <canvas class="omni-browser-live-canvas" id="br-live-canvas-${winId}"></canvas>
            <img class="omni-browser-live-img hidden" id="br-live-img-${winId}" alt="Projected Web Stream" draggable="false" />
          </div>
        </div>
        <div class="omni-browser-statusbar">
          <span id="br-status-${winId}" class="omni-browser-status-text">Start Page</span>
          <span id="br-meta-${winId}" class="omni-browser-status-meta">GPU Desktop</span>
        </div>
      </div>
    `;

    const rootEl = container.querySelector(`#br-root-${winId}`);
    const tabsBar = container.querySelector(`#br-tabs-${winId}`);
    const bookmarksBar = container.querySelector(`#br-bookmarks-${winId}`);
    const urlInput = container.querySelector(`#br-url-${winId}`);
    const homeView = container.querySelector(`#br-home-view-${winId}`);
    const liveSurface = container.querySelector(`#br-live-surface-${winId}`);
    const liveCanvas = container.querySelector(`#br-live-canvas-${winId}`);
    const liveImg = container.querySelector(`#br-live-img-${winId}`);
    const stageEl = container.querySelector(`#br-stage-${winId}`);
    const statusEl = container.querySelector(`#br-status-${winId}`);
    const metaEl = container.querySelector(`#br-meta-${winId}`);
    const secBadge = container.querySelector(`#br-sec-${winId}`);
    const progressBar = container.querySelector(`#br-progress-${winId}`);
    const backBtn = container.querySelector(`#br-back-${winId}`);
    const fwdBtn = container.querySelector(`#br-fwd-${winId}`);
    const uaToggleBtn = container.querySelector(`#br-ua-toggle-${winId}`);
    const zoomValBtn = container.querySelector(`#br-zoom-val-${winId}`);
    const findBar = container.querySelector(`#br-findbar-${winId}`);
    const findInput = container.querySelector(`#br-find-input-${winId}`);
    const findCountEl = container.querySelector(`#br-find-count-${winId}`);
    const homeSearchInput = container.querySelector(`#br-home-search-input-${winId}`);
    const topSuggestBox = container.querySelector(`#br-suggest-${winId}`);
    const homeSuggestBox = container.querySelector(`#br-home-suggest-${winId}`);

    const computeProportionalViewport = () => {
      const stageW = stageEl?.offsetWidth || 1024;
      const stageH = stageEl?.offsetHeight || 640;
      const preset = OmniOS.ResolutionStage?.getCurrentPreset?.() || { streamMaxW: 1600, streamMaxH: 960 };
      const maxW = preset.streamMaxW || 1600;
      const maxH = preset.streamMaxH || 960;
      const rawW = Math.max(400, Math.round(stageW));
      const rawH = Math.max(280, Math.round(stageH));
      const scale = Math.min(1, maxW / rawW, maxH / rawH);
      const width = Math.max(400, (Math.round(rawW * scale) & ~1));
      const height = Math.max(280, (Math.round(rawH * scale) & ~1));
      return { width, height };
    };

    const sendTabAction = async (tab, action, extra = {}) => {
      if (!tab || !tab.sessionStarted) return;
      if (activePlayer && tab.id === activeTabId && activePlayer.sendAction(action, extra)) {
        return;
      }
      try {
        await fetch(client.withAuth('/api/omnios/live/action'), {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ sessionId: tab.sessionId, action, ...extra })
        });
      } catch (_) {}
    };

    const sendLiveInput = (payload) => {
      const tab = getActiveTab();
      if (!tab || !tab.sessionStarted) return;
      if (activePlayer && activePlayer.sendInput(payload)) {
        return;
      }
      fetch(client.withAuth('/api/omnios/live/input'), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ sessionId: tab.sessionId, ...payload })
      }).catch(() => {});
    };

    const stopStreamPlayer = () => {
      if (activePlayer) {
        try { activePlayer.stop(); } catch (_) {}
        activePlayer = null;
      }
      if (liveImg) liveImg.src = '';
    };

    const applyStatusToTab = (tab, st) => {
      if (!tab || !st) return;
      if (st.url && st.url !== 'about:blank' && st.url !== tab.url) {
        tab.url = st.url;
        if (tab.history[tab.historyIdx] !== st.url) {
          tab.history.splice(tab.historyIdx + 1);
          tab.history.push(st.url);
          tab.historyIdx = tab.history.length - 1;
        }
      }
      if (st.title) tab.title = st.title;
      if (typeof st.canGoBack === 'boolean') tab.canGoBack = st.canGoBack;
      if (typeof st.canGoForward === 'boolean') tab.canGoForward = st.canGoForward;
      if (typeof st.desktopMode === 'boolean') tab.desktopMode = st.desktopMode;
      if (typeof st.pageZoomPercent === 'number') tab.zoomPercent = st.pageZoomPercent;
      if (typeof st.findMatches === 'number') tab.findMatches = st.findMatches;
      if (typeof st.findActiveIndex === 'number') tab.findActiveIndex = st.findActiveIndex;
      tab.loading = Boolean(st.isLoading);

      if (tab.id === activeTabId) {
        if (progressBar) {
          if (tab.loading) {
            progressBar.classList.add('loading');
            progressBar.style.width = `${Math.max(16, Math.min(96, st.progress || 40))}%`;
          } else {
            progressBar.classList.remove('loading');
            progressBar.style.width = '0%';
          }
        }
        if (statusEl) {
          statusEl.textContent = tab.loading ? `Loading ${tab.url}...` : (tab.title || tab.url);
        }
        updateChrome(Boolean(st.hwAccel !== false));
      } else {
        renderTabsBar();
      }
    };

    const attachPlayerToTab = (tab) => {
      stopStreamPlayer();
      if (!tab || !tab.sessionStarted || tab.url === 'about:home' || destroyed) return;

      if (OmniOS.H264StreamPlayer && liveCanvas) {
        liveCanvas.classList.remove('hidden');
        liveImg?.classList.add('hidden');
        activePlayer = new OmniOS.H264StreamPlayer({
          client,
          sessionId: tab.sessionId,
          canvas: liveCanvas,
          fallbackImg: liveImg,
          bgColor: '#0b1120',
          onCanvasRectChange: (r) => { lastCanvasRect = r; },
          onStatus: (st) => applyStatusToTab(tab, st)
        });
        activePlayer.start();
        if (!windowVisible) {
          activePlayer.setWindowMinimized(true);
        }
      } else if (liveImg) {
        liveCanvas?.classList.add('hidden');
        liveImg.classList.remove('hidden');
        liveImg.src = client.withAuth(`/api/omnios/live/stream?sessionId=${encodeURIComponent(tab.sessionId)}&t=${Date.now()}`);
      }
    };

    const syncParentDataset = (tab) => {
      const winEl = container.closest?.('.os-window');
      if (!winEl || !tab) return;
      winEl.dataset.activeBrowserUrl = tab.url;
      winEl.dataset.activeBrowserSession = tab.sessionId;
      if (standaloneMode && tab.title && tab.title !== 'Start Page') {
        const titleEl = winEl.querySelector('.win-title');
        if (titleEl) titleEl.textContent = tab.title;
      }
    };

    const updateChrome = (hwAccel = true) => {
      const tab = getActiveTab();
      if (!tab) return;
      const isHome = tab.url === 'about:home';
      if (urlInput && document.activeElement !== urlInput) {
        urlInput.value = isHome ? '' : tab.url;
      }
      if (backBtn) backBtn.disabled = isHome || (!tab.canGoBack && tab.historyIdx <= 0);
      if (fwdBtn) fwdBtn.disabled = isHome || (!tab.canGoForward && tab.historyIdx >= tab.history.length - 1);
      if (uaToggleBtn) uaToggleBtn.textContent = tab.desktopMode ? '🖥' : '📱';
      if (zoomValBtn) zoomValBtn.textContent = `${tab.zoomPercent || 100}%`;
      if (findCountEl) {
        findCountEl.textContent = tab.findMatches > 0
          ? `${tab.findActiveIndex + 1} / ${tab.findMatches}`
          : '0 / 0';
      }
      if (secBadge) {
        if (isHome) {
          secBadge.textContent = 'HOME';
          secBadge.className = 'omni-browser-sec-badge';
        } else if (/^https:\/\//i.test(tab.url)) {
          secBadge.textContent = hwAccel ? '🔒 LIVE' : '🔒';
          secBadge.className = 'omni-browser-sec-badge secure';
        } else {
          secBadge.textContent = 'HTTP';
          secBadge.className = 'omni-browser-sec-badge warn';
        }
      }
      if (metaEl) {
        const idx = tabs.findIndex(t => t.id === tab.id) + 1;
        const presetLabel = OmniOS.ResolutionStage?.getCurrentPreset?.()?.label || 'Auto';
        metaEl.textContent = `${standaloneMode ? 'Web App' : `Tab ${idx}/${tabs.length}`} · ${isHome ? 'Ready' : `${tab.desktopMode ? 'Desktop' : 'Mobile'} · ${presetLabel}`}`;
      }
      syncParentDataset(tab);
      renderTabsBar();
    };

    const renderTabsBar = () => {
      if (!tabsBar || standaloneMode) return;
      tabsBar.innerHTML = tabs.map(t => `
        <div class="omni-browser-tab ${t.id === activeTabId ? 'active' : ''}" data-tab-id="${t.id}" title="${client.escapeAttr(t.title)}">
          <span class="omni-browser-tab-dot ${t.loading ? 'loading' : ''}"></span>
          <span class="omni-browser-tab-title">${client.escapeHtml(t.title || 'Start Page')}</span>
          ${tabs.length > 1 ? `<button type="button" class="omni-browser-tab-close" data-close-tab="${t.id}" title="Close Tab (Ctrl+W)">×</button>` : ''}
        </div>
      `).join('') + `<button type="button" class="omni-browser-newtab" id="br-newtab-${winId}" title="New Tab (Ctrl+T)">+</button>`;

      tabsBar.querySelectorAll('.omni-browser-tab').forEach(el => {
        el.addEventListener('click', (e) => {
          if (e.target?.closest?.('.omni-browser-tab-close')) return;
          const tid = el.getAttribute('data-tab-id');
          if (tid && tid !== activeTabId) switchToTab(tid);
        });
      });

      tabsBar.querySelectorAll('.omni-browser-tab-close').forEach(btn => {
        btn.addEventListener('click', (e) => {
          e.stopPropagation();
          closeTab(btn.getAttribute('data-close-tab'));
        });
      });

      tabsBar.querySelector(`#br-newtab-${winId}`)?.addEventListener('click', () => openNewTab('about:home'));
    };

    const closeHostSession = (sessionId) => {
      fetch(client.withAuth('/api/omnios/live/close'), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ sessionId })
      }).catch(() => {});
    };

    const switchToTab = async (tabId) => {
      const prevTab = getActiveTab();
      const nextTab = tabs.find(t => t.id === tabId);
      if (!nextTab || prevTab?.id === nextTab.id) return;

      // Hibernate previous tab's Host WebView so it drops to 0 FPS immediately
      if (prevTab && prevTab.sessionStarted) {
        sendTabAction(prevTab, 'set_visible', { visible: false });
      }
      stopStreamPlayer();

      activeTabId = nextTab.id;
      if (nextTab.url === 'about:home') {
        homeView?.classList.remove('hidden');
        liveSurface?.classList.add('hidden');
        if (statusEl) statusEl.textContent = 'Start Page';
        if (progressBar) { progressBar.classList.remove('loading'); progressBar.style.width = '0%'; }
        updateChrome();
        return;
      }

      homeView?.classList.add('hidden');
      liveSurface?.classList.remove('hidden');
      updateChrome();

      if (!nextTab.sessionStarted) {
        await openTabSession(nextTab, nextTab.url);
      } else {
        attachPlayerToTab(nextTab);
        const { width, height } = computeProportionalViewport();
        sendTabAction(nextTab, 'set_visible', { visible: true });
        sendTabAction(nextTab, 'resize', { width, height });
        sendTabAction(nextTab, 'request_keyframe');
      }
    };

    const openNewTab = (url = 'about:home', customTitle = null) => {
      const prevTab = getActiveTab();
      if (prevTab && prevTab.sessionStarted) {
        sendTabAction(prevTab, 'set_visible', { visible: false });
      }
      stopStreamPlayer();
      const nt = createTab(url, customTitle);
      tabs.push(nt);
      activeTabId = nt.id;
      if (url === 'about:home') {
        homeView?.classList.remove('hidden');
        liveSurface?.classList.add('hidden');
        updateChrome();
        setTimeout(() => homeSearchInput?.focus?.(), 30);
      } else {
        navigateTo(url, false);
      }
    };

    const closeTab = (tabId) => {
      const idx = tabs.findIndex(t => t.id === tabId);
      if (idx < 0 || tabs.length <= 1) return;
      const [removed] = tabs.splice(idx, 1);
      if (removed.sessionStarted) {
        closeHostSession(removed.sessionId);
      }
      if (activeTabId === tabId) {
        stopStreamPlayer();
        const fallback = tabs[Math.max(0, idx - 1)];
        activeTabId = fallback.id;
        if (fallback.url === 'about:home') {
          homeView?.classList.remove('hidden');
          liveSurface?.classList.add('hidden');
          updateChrome();
        } else {
          homeView?.classList.add('hidden');
          liveSurface?.classList.remove('hidden');
          updateChrome();
          if (fallback.sessionStarted) {
            attachPlayerToTab(fallback);
            sendTabAction(fallback, 'set_visible', { visible: true });
            sendTabAction(fallback, 'request_keyframe');
          } else {
            openTabSession(fallback, fallback.url);
          }
        }
      } else {
        updateChrome();
      }
    };

    const openTabSession = async (tab, targetUrl) => {
      const { width, height } = computeProportionalViewport();
      try {
        const res = await fetch(client.withAuth('/api/omnios/live/open'), {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            sessionId: tab.sessionId,
            mode: 'web',
            url: targetUrl,
            width,
            height,
            preferCodec: (typeof window.VideoDecoder === 'function') ? 'h264' : 'jpeg'
          })
        });
        if (res.ok && !destroyed) {
          tab.sessionStarted = true;
          if (tab.id === activeTabId) {
            attachPlayerToTab(tab);
          }
        } else if (statusEl) {
          statusEl.textContent = 'Host browser engine busy';
        }
      } catch (_) {
        if (statusEl) statusEl.textContent = 'Host WebView connection error';
      }
    };

    const navigateTo = async (rawInput, pushHistory = true) => {
      const tab = getActiveTab();
      if (!tab) return;
      const resolved = resolveInputUrl(rawInput, selectedEngine);
      tab.url = resolved;
      if (pushHistory && tab.history[tab.historyIdx] !== resolved) {
        tab.history.splice(tab.historyIdx + 1);
        tab.history.push(resolved);
        tab.historyIdx = tab.history.length - 1;
      }

      if (resolved === 'about:home') {
        tab.title = 'Start Page';
        tab.loading = false;
        if (tab.sessionStarted) {
          sendTabAction(tab, 'set_visible', { visible: false });
        }
        stopStreamPlayer();
        homeView?.classList.remove('hidden');
        liveSurface?.classList.add('hidden');
        if (statusEl) statusEl.textContent = 'Start Page';
        if (progressBar) { progressBar.classList.remove('loading'); progressBar.style.width = '0%'; }
        updateChrome();
        return;
      }

      tab.title = hostLabelFromUrl(resolved);
      tab.loading = true;
      homeView?.classList.add('hidden');
      liveSurface?.classList.remove('hidden');
      if (statusEl) statusEl.textContent = `Loading ${resolved}...`;
      if (progressBar) { progressBar.classList.add('loading'); progressBar.style.width = '28%'; }
      updateChrome();

      if (!tab.sessionStarted) {
        await openTabSession(tab, resolved);
      } else {
        if (!activePlayer) attachPlayerToTab(tab);
        sendTabAction(tab, 'set_visible', { visible: true });
        try {
          await fetch(client.withAuth('/api/omnios/live/navigate'), {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ sessionId: tab.sessionId, url: resolved })
          });
        } catch (_) {
          if (statusEl) statusEl.textContent = 'Navigation request failed';
        }
      }
    };

    const toggleFindBar = (open) => {
      findBarOpen = typeof open === 'boolean' ? open : !findBarOpen;
      findBar?.classList.toggle('hidden', !findBarOpen);
      const tab = getActiveTab();
      if (findBarOpen) {
        setTimeout(() => {
          findInput?.focus();
          findInput?.select();
        }, 20);
      } else if (tab?.sessionStarted) {
        tab.findMatches = 0;
        tab.findActiveIndex = 0;
        if (findCountEl) findCountEl.textContent = '0 / 0';
        sendTabAction(tab, 'find_clear');
      }
    };

    // Coordinate mapping aware of canvas aspect-fit letterbox AND resolution stage scaling
    if (liveSurface) {
      const normCoordsFromClient = (clientX, clientY) => {
        const rect = liveSurface.getBoundingClientRect();
        if (rect.width <= 0 || rect.height <= 0) return { nx: 0.5, ny: 0.5 };
        const scale = OmniOS.ResolutionStage?.getScale?.() || 1;
        const lx = (clientX - rect.left) / scale;
        const ly = (clientY - rect.top) / scale;
        const usingCanvas = liveCanvas && !liveCanvas.classList.contains('hidden') && lastCanvasRect.w > 10;
        if (usingCanvas) {
          return {
            nx: Math.max(0, Math.min(1, (lx - lastCanvasRect.x) / Math.max(1, lastCanvasRect.w))),
            ny: Math.max(0, Math.min(1, (ly - lastCanvasRect.y) / Math.max(1, lastCanvasRect.h)))
          };
        }
        const cssW = Math.max(1, rect.width / scale);
        const cssH = Math.max(1, rect.height / scale);
        return {
          nx: Math.max(0, Math.min(1, lx / cssW)),
          ny: Math.max(0, Math.min(1, ly / cssH))
        };
      };
      liveSurface.__omniNormCoords = normCoordsFromClient;
      const normCoords = (e) => normCoordsFromClient(e.clientX, e.clientY);

      liveSurface.addEventListener('pointerdown', (e) => {
        if (e.button !== 0) return;
        liveSurface.focus({ preventScroll: true });
        isSurfacePointerDown = true;
        const { nx, ny } = normCoords(e);
        sendLiveInput({ type: 'mousedown', nx, ny });
      });
      let lastHoverSendMs = 0;
      liveSurface.addEventListener('pointermove', (e) => {
        if (isSurfacePointerDown) {
          const { nx, ny } = normCoords(e);
          sendLiveInput({ type: 'mousemove', nx, ny });
          return;
        }
        const now = performance.now();
        if (now - lastHoverSendMs >= 33) {
          lastHoverSendMs = now;
          const { nx, ny } = normCoords(e);
          sendLiveInput({ type: 'mousemove', nx, ny });
        }
      });
      liveSurface.addEventListener('pointerup', (e) => {
        if (!isSurfacePointerDown) return;
        isSurfacePointerDown = false;
        const { nx, ny } = normCoords(e);
        sendLiveInput({ type: 'mouseup', nx, ny });
      });
      liveSurface.addEventListener('pointercancel', (e) => {
        if (!isSurfacePointerDown) return;
        isSurfacePointerDown = false;
        const { nx, ny } = normCoords(e);
        sendLiveInput({ type: 'mouseup', nx, ny });
      });
      liveSurface.addEventListener('wheel', (e) => {
        e.preventDefault();
        const { nx, ny } = normCoords(e);
        sendLiveInput({ type: 'wheel', nx, ny, dx: e.deltaX, dy: e.deltaY });
      }, { passive: false });

      // Right-click browser context menu
      liveSurface.addEventListener('contextmenu', (e) => {
        e.preventDefault();
        e.stopPropagation();
        const tab = getActiveTab();
        if (!OmniOS.OSMultitasking?.showContextMenu) return;
        OmniOS.OSMultitasking.showContextMenu(e.clientX, e.clientY, [
          { label: 'Back', icon: '◀', disabled: !tab?.canGoBack, action: () => sendTabAction(tab, 'back') },
          { label: 'Forward', icon: '▶', disabled: !tab?.canGoForward, action: () => sendTabAction(tab, 'forward') },
          { label: 'Reload Page', icon: '↻', action: () => sendTabAction(tab, 'reload') },
          { divider: true },
          { label: 'Find in Page', icon: '⌕', action: () => toggleFindBar(true) },
          { label: 'Reset Zoom (100%)', icon: '◎', action: () => sendTabAction(tab, 'reset_zoom') },
          { label: 'Copy Page URL', icon: '⧉', action: () => {
            if (tab?.url && tab.url !== 'about:home') {
              navigator.clipboard?.writeText?.(tab.url).catch(() => {});
              client.showNotificationToast?.({ title: 'Copied', body: tab.url });
            }
          }},
          { label: 'Open New Tab', icon: '+', action: () => openNewTab('about:home') }
        ]);
      });
    }

    // Keyboard shortcuts & text forwarding when this browser window is focused
    keydownHandler = async (e) => {
      const winEl = container.closest?.('.os-window');
      if (!winEl || !winEl.classList.contains('focused')) return;
      const inInput = (e.target === urlInput || e.target === homeSearchInput || e.target === findInput);

      // Browser Chrome Shortcuts
      if ((e.ctrlKey || e.metaKey) && !e.altKey) {
        const k = e.key.toLowerCase();
        if (k === 'l') {
          e.preventDefault();
          urlInput?.focus();
          urlInput?.select();
          return;
        }
        if (k === 't' && !standaloneMode) {
          e.preventDefault();
          openNewTab('about:home');
          return;
        }
        if (k === 'w' && !standaloneMode && tabs.length > 1) {
          e.preventDefault();
          closeTab(activeTabId);
          return;
        }
        if (k === 'r') {
          e.preventDefault();
          sendTabAction(getActiveTab(), 'reload');
          return;
        }
        if (k === 'f') {
          e.preventDefault();
          toggleFindBar(true);
          return;
        }
        if (k === '=' || k === '+') {
          e.preventDefault();
          sendTabAction(getActiveTab(), 'zoom_in');
          return;
        }
        if (k === '-') {
          e.preventDefault();
          sendTabAction(getActiveTab(), 'zoom_out');
          return;
        }
        if (k === '0') {
          e.preventDefault();
          sendTabAction(getActiveTab(), 'reset_zoom');
          return;
        }
        if (k === 'tab' && !standaloneMode && tabs.length > 1) {
          e.preventDefault();
          const curIdx = tabs.findIndex(t => t.id === activeTabId);
          const nextIdx = (curIdx + (e.shiftKey ? -1 : 1) + tabs.length) % tabs.length;
          switchToTab(tabs[nextIdx].id);
          return;
        }
        if (!inInput && (k === 'c' || k === 'x')) {
          const tab = getActiveTab();
          if (tab?.sessionStarted) {
            e.preventDefault();
            try {
              const res = await fetch(client.withAuth('/api/omnios/live/clipboard/copy'), {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ sessionId: tab.sessionId, cut: k === 'x' })
              });
              const data = await res.json();
              if (data?.text) {
                navigator.clipboard?.writeText?.(data.text).catch(() => {});
              }
            } catch (_) {}
          }
          return;
        }
        if (!inInput && k === 'v') {
          const tab = getActiveTab();
          if (tab?.sessionStarted && navigator.clipboard?.readText) {
            e.preventDefault();
            try {
              const clipText = await navigator.clipboard.readText();
              if (clipText) sendTabAction(tab, 'clipboard_paste', { text: clipText });
            } catch (_) {}
          }
          return;
        }
        if (!inInput && k === 'a') {
          const tab = getActiveTab();
          if (tab?.sessionStarted) {
            e.preventDefault();
            sendTabAction(tab, 'select_all');
          }
          return;
        }
      }

      // History & Reload Desktop Shortcuts (Alt+Left, Alt+Right, F5)
      if (e.altKey && !e.ctrlKey && !e.metaKey && e.key === 'ArrowLeft') {
        e.preventDefault();
        sendTabAction(getActiveTab(), 'back');
        return;
      }
      if (e.altKey && !e.ctrlKey && !e.metaKey && e.key === 'ArrowRight') {
        e.preventDefault();
        sendTabAction(getActiveTab(), 'forward');
        return;
      }
      if (e.key === 'F5') {
        e.preventDefault();
        sendTabAction(getActiveTab(), 'reload');
        return;
      }

      if (e.key === 'Escape' && findBarOpen) {
        e.preventDefault();
        toggleFindBar(false);
        return;
      }

      // Forward regular typing/navigation keys to the active Host WebView
      const tab = getActiveTab();
      if (!inInput && tab?.sessionStarted && tab.url !== 'about:home' && !e.ctrlKey && !e.metaKey && !e.altKey) {
        if (e.key.length === 1) {
          e.preventDefault();
          sendLiveInput({ type: 'text', text: e.key });
        } else if (['Backspace', 'Enter', 'Tab', 'Escape', 'ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight', 'Delete'].includes(e.key)) {
          e.preventDefault();
          sendLiveInput({ type: 'key', key: e.key });
        }
      }
    };
    window.addEventListener('keydown', keydownHandler);

    // Autocomplete Suggestions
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
        }, 160);
      });
      inputEl.addEventListener('keydown', (ev) => {
        if (ev.key === 'Escape') dropdownEl.classList.add('hidden');
      });
    };
    bindAutocomplete(urlInput, topSuggestBox);
    bindAutocomplete(homeSearchInput, homeSuggestBox);

    // Debounced Host VirtualDisplay resize (smooth during drag, crisp re-allocate on settle)
    let resizeTimer = null;
    let lastSentW = 0;
    let lastSentH = 0;
    const commitHostResize = () => {
      const tab = getActiveTab();
      if (!tab || !tab.sessionStarted || tab.url === 'about:home') return;
      const { width, height } = computeProportionalViewport();
      if (Math.abs(width - lastSentW) < 8 && Math.abs(height - lastSentH) < 8) return;
      lastSentW = width;
      lastSentH = height;
      sendTabAction(tab, 'resize', { width, height });
    };

    if (stageEl && typeof ResizeObserver === 'function') {
      resizeObserver = new ResizeObserver(() => {
        if (activePlayer) activePlayer.drawCurrentFrame();
        clearTimeout(resizeTimer);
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
          if (activePlayer) activePlayer.drawCurrentFrame();
          commitHostResize();
        }, 40);
      };
      window.addEventListener('omnios:window-resize-commit', resizeCommitHandler);
    }

    resChangedHandler = () => {
      lastSentW = 0;
      lastSentH = 0;
      commitHostResize();
      updateChrome();
    };
    window.addEventListener('omnios:resolution-changed', resChangedHandler);

    // Toolbar & Controls Event Bindings
    urlInput?.addEventListener('focus', () => setTimeout(() => urlInput.select(), 0));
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
    backBtn?.addEventListener('click', () => {
      const tab = getActiveTab();
      if (tab?.sessionStarted) sendTabAction(tab, 'back');
    });
    fwdBtn?.addEventListener('click', () => {
      const tab = getActiveTab();
      if (tab?.sessionStarted) sendTabAction(tab, 'forward');
    });
    container.querySelector(`#br-reload-${winId}`)?.addEventListener('click', () => {
      const tab = getActiveTab();
      if (tab?.sessionStarted) sendTabAction(tab, 'reload');
    });
    container.querySelector(`#br-home-${winId}`)?.addEventListener('click', () => {
      navigateTo('about:home', true);
    });
    uaToggleBtn?.addEventListener('click', () => {
      const tab = getActiveTab();
      if (!tab) return;
      tab.desktopMode = !tab.desktopMode;
      sendTabAction(tab, 'toggle_ua');
      updateChrome();
    });
    container.querySelector(`#br-zoom-out-${winId}`)?.addEventListener('click', () => sendTabAction(getActiveTab(), 'zoom_out'));
    container.querySelector(`#br-zoom-in-${winId}`)?.addEventListener('click', () => sendTabAction(getActiveTab(), 'zoom_in'));
    zoomValBtn?.addEventListener('click', () => sendTabAction(getActiveTab(), 'reset_zoom'));

    container.querySelector(`#br-find-btn-${winId}`)?.addEventListener('click', () => toggleFindBar());
    container.querySelector(`#br-find-close-${winId}`)?.addEventListener('click', () => toggleFindBar(false));
    container.querySelector(`#br-find-next-${winId}`)?.addEventListener('click', () => sendTabAction(getActiveTab(), 'find_next', { forward: true }));
    container.querySelector(`#br-find-prev-${winId}`)?.addEventListener('click', () => sendTabAction(getActiveTab(), 'find_next', { forward: false }));
    findInput?.addEventListener('input', () => {
      const q = findInput.value || '';
      sendTabAction(getActiveTab(), q ? 'find_in_page' : 'find_clear', { query: q });
    });
    findInput?.addEventListener('keydown', (e) => {
      if (e.key === 'Enter') {
        e.preventDefault();
        sendTabAction(getActiveTab(), 'find_next', { forward: !e.shiftKey });
      } else if (e.key === 'Escape') {
        e.preventDefault();
        toggleFindBar(false);
      }
    });

    container.querySelector(`#br-expand-tabs-${winId}`)?.addEventListener('click', () => {
      standaloneMode = false;
      showBookmarks = true;
      rootEl?.classList.remove('standalone-webapp');
      tabsBar?.classList.remove('hidden');
      bookmarksBar?.classList.remove('hidden');
      container.querySelector(`#br-home-${winId}`)?.classList.remove('hidden');
      container.querySelector(`#br-expand-tabs-${winId}`)?.classList.add('hidden');
      updateChrome();
    });

    container.querySelector(`#br-open-host-${winId}`)?.addEventListener('click', async () => {
      const tab = getActiveTab();
      const targetUrl = resolveInputUrl(urlInput?.value?.trim() || tab?.url || 'https://www.google.com', selectedEngine);
      try {
        const res = await fetch(client.withAuth('/api/browser/open-on-host'), {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ url: targetUrl === 'about:home' ? 'https://www.google.com' : targetUrl })
        });
        const data = await res.json();
        if (data.success) {
          client.showNotificationToast?.({ title: 'Phone Browser', body: `Opened ${hostLabelFromUrl(targetUrl)}` });
        }
      } catch (_) {}
    });

    container.querySelector(`#br-host-full-${winId}`)?.addEventListener('click', () => {
      const tab = getActiveTab();
      if (!tab || tab.url === 'about:home') return;
      if (OmniOS.HostFullScreenStage?.open) {
        OmniOS.HostFullScreenStage.open(client, tab.sessionId, tab.title || 'Web');
      }
    });

    // Bookmarks & Start Page Quick Launch
    bookmarksBar?.querySelectorAll('.omni-bm-pill').forEach(btn => {
      btn.addEventListener('click', () => {
        const u = btn.getAttribute('data-bm-url');
        if (u) navigateTo(u, true);
      });
    });
    container.querySelectorAll('.br-home-card').forEach(btn => {
      btn.addEventListener('click', () => {
        const u = btn.getAttribute('data-launch-url');
        if (u) navigateTo(u, true);
      });
    });
    container.querySelectorAll(`#br-engines-${winId} .br-engine-pill`).forEach(btn => {
      btn.addEventListener('click', () => {
        selectedEngine = btn.getAttribute('data-engine') || 'google';
        container.querySelectorAll(`#br-engines-${winId} .br-engine-pill`).forEach(b => b.classList.toggle('active', b === btn));
      });
    });

    // Window minimize hibernation & clean teardown
    if (parentWinEl) {
      parentWinEl.__omniOnVisibilityChange = (visible) => {
        windowVisible = Boolean(visible);
        const tab = getActiveTab();
        if (activePlayer) activePlayer.setWindowMinimized(!windowVisible);
        if (tab?.sessionStarted) {
          sendTabAction(tab, 'set_visible', { visible: windowVisible });
        }
      };

      parentWinEl.__omniCleanup = () => {
        destroyed = true;
        clearTimeout(resizeTimer);
        clearTimeout(suggestTimer);
        if (resizeObserver) { try { resizeObserver.disconnect(); } catch (_) {} }
        if (resizeCommitHandler) window.removeEventListener('omnios:window-resize-commit', resizeCommitHandler);
        if (resChangedHandler) window.removeEventListener('omnios:resolution-changed', resChangedHandler);
        if (keydownHandler) window.removeEventListener('keydown', keydownHandler);
        stopStreamPlayer();
        tabs.forEach(t => {
          if (t.sessionStarted) closeHostSession(t.sessionId);
        });
      };
    }

    updateChrome();
    if (initialUrl !== 'about:home') {
      navigateTo(initialUrl, false);
    }
  };
})(window.OmniOS);
