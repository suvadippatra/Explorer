# OmniOS, Zero-Iframe Browser, FTP Portal & Custom Web Server — Master Architecture & Implementation Plan

> **Status:** Planning & Design Review Only (No code modified yet)  
> **Scope:** Complete bug audit + phased engineering blueprint covering:
> 1. **Strict Single-Mode Hosting Architecture** (FTP Portal vs. Custom Web Server vs. OmniOS Casting)
> 2. **Custom Web Server Fix** (Unzipped website folder auto-detection, zero FTP/internal-storage fallback leak)
> 3. **FTP Portal Upgrade** (Screen Share + SyncPlay inside FTP Portal, hard exclusivity lock, modernized FTP Hosted Custom Page)
> 4. **Zero-Iframe OmniOS Web Browser** (Background Chromium `VirtualDisplay` + `ImageReader` live stream in Desktop Window & Full-Screen Tab, fixed URL editing, `about:home` Landing Homepage, live keyword search, and Photopea)
> 5. **2-Stage `"booting DEX"` Boot Animation** (Blank black + small CSS loader + top-right `"Connected"` → touchpad click trigger → 2s expanding white dot → gradient `"booting DEX"` reveal)
> 6. **Smart Cast Gate & Zero-Mirroring Wireless TV Auto-Projection** (Strictly 1 active broadcast method, method-only controls, automatic `Presentation` attach on TV connect)
> 7. **macOS Cursor Animation**, **Modernized Control Center**, and **Real Desktop Keyboard Shortcuts**

---

## Part 1: Complete Root-Cause Bug Audit (User-Reported + Codebase-Discovered)

### A. Custom Web Server Preview & FTP Portal Collision Bugs

| # | Bug Description | Exact File & Lines | Root Cause |
|---|---|---|---|
| **A1** | Selecting an unzipped website folder in Web Server fails to show the website preview and instead opens the FTP portal exposing **all internal storage** | `KtorEmbeddedServer.kt:307–330` | `get("/")` only checks direct children of `selectedTarget` for `index.html`. Unzipped website archives almost always have a 1-level wrapper folder (e.g., `my-site/my-site/index.html`, `dist/index.html`, `build/index.html`, or `public/index.html`). When `htmlFile == null`, line 328 **silently falls through to `renderPortalHtml()`**, which reads `getRootSharedFiles()` (defaulting to `FtpHostedMode.FULL_STORAGE` = `/storage/emulated/0`). |
| **A2** | Relative CSS/JS/images or SPA sub-routes redirect to the FTP File Portal | `KtorEmbeddedServer.kt:802–843` | When a sub-asset or SPA route isn't matched (or `rootDir` wasn't adjusted to the nested `index.html` parent), line 842 executes `call.respondRedirect("/?portal=1")`, redirecting website assets straight into the FTP portal! |
| **A3** | Active Screen Share or SyncPlay hijacks Custom Web Server `/` | `KtorEmbeddedServer.kt:307` | Line 307 skips serving the custom website whenever `isLiveScreenShare || isLiveSyncPlay` is true, forcing the FTP portal instead of the website. |
| **A4** | Website folder picker gives zero feedback on `index.html` detection & allows picking `/storage/emulated/0` | `FullPageFilePicker.kt:54–60, 130–143` | Tapping `"Host This Folder"` accepts any folder—even raw internal storage root—without scanning for `index.html` or warning the user. |
| **A5** | Preview modal route `/portal` doesn't exist & mixes Web Server with Screen Share/SyncPlay | `HostingHttpTab.kt:255–273` | `HostingHttpTab` still exposes `/portal`, `/screenshare`, `/syncplay`, and `/miniapps` routes inside the Custom Web Server modal instead of keeping Screen Share & SyncPlay scoped under the **FTP Portal Hub**. |
| **A6** | FTP Active state does not lock out Web Server or OmniOS Casting in the UI | `ServerManager.kt:179–278`, `FtpServerSettingsPanel.kt:1004–1155`, `HostingFtpTab.kt` | Currently `ServerManager` silently stops FTP if another tab's button is tapped, AND starting FTP without `withSyncPlayCompanion = true` does not launch the FTP Hosted Custom Web Page (`http://IP:8080`). Furthermore, when FTP is active, OmniOS and Custom Web Server UIs remain unlocked instead of clearly locking out conflicting modes. |

---

### B. OmniOS Touchpad Auto-Start, Single-Method Broadcast & Wireless TV Mirroring Bugs

| # | Bug Description | Exact File & Lines | Root Cause |
|---|---|---|---|
| **B1** | Clicking Touchpad / Mini-Monitor auto-starts OmniOS in the background without checking cast/projection state | `HostingCastingTab.kt:311–317, 431–437, 562–566` | Tapping the 16:9 mini-monitor or *"OLED Touchpad"* unconditionally calls `ServerManager.startCastingServer(...)` and opens fullscreen touchpad even when no casting method is configured or connected. |
| **B2** | Boot sequence activates prematurely before TV/display actually connects | `OmniOSStateEngine.kt:282`, `OmniOSTouchpadController.kt:1236` | `activateRemoteBootSequence()` sets `_isRemoteBootActivated.value = true` on any touch even when `remoteDisplayConnected == false && projectedDisplayId == null`. When the TV connects afterward, the waiting-for-click stage is skipped. |
| **B3** | Wireless TV shows raw phone screen mirroring until user manually returns to app and taps `"Project DeX"` | `OmniOSDisplayProjectionManager.kt:70–76` | `displayListener.onDisplayAdded(displayId)` only calls `refreshExternalDisplays()` instead of automatically claiming the secondary display with `OmniOSExternalPresentation`. Android mirrors the phone UI until a `Presentation` claims the TV display. |
| **B4** | Irrelevant Web Browser buttons/URLs still leak when Wireless TV or other cast methods are selected | `HostingCastingTab.kt:809–1399` | Header Quick QR and `SyncPlayControlCard` still expose Web Cast URLs / Open-in-Browser affordances even when `activeCastMethod` is `"wireless"`, `"wired"`, `"receiver"`, or `"builtin"`. |

---

### C. OmniOS Boot Animation, Zero-Iframe Browser, Cursor, Control Center & Keyboard Bugs

| # | Bug Description | Exact File & Lines | Root Cause |
|---|---|---|---|
| **C1** | Boot screen does not match the 2-stage blank/dot/gradient `"booting DEX"` animation | `omnios-features.js:176–269`, `sdui-extra.css` | `BootController` renders a 3-dot bounce card immediately and lacks the blank-black waiting screen with top-right small `"Connected"` label, 2s expanding-fading center white dot, and GIF-styled gradient `"booting DEX"` fade-in/out reveal. |
| **C2** | Browser opens cropped on screen with no way to search | `OmniOSStateEngine.kt:473`, `sdui-client.js:972` | Browser opens at fixed `980×620` at `(70+offset, 48+offset)`, overflowing 720p/scaled TV viewports. `sdui-client.js` does not clamp initial window bounds to `viewportW × (viewportH - dockH)`. |
| **C3** | URL bar in OmniOS Browser cannot be edited cleanly or submitted via Enter | `sdui-client.js:802–805`, `omnios-features.js:776–785, 1022, 1986–1992` | `pointerdown` sends a server `focus` round-trip; `updateChromeState()` overwrites `urlInput.value` while typing; `performSyntheticClick` doesn't position/select text cleanly; `ENTER` checks `target.closest('form')` when `#br-url` is not inside a `<form>`. |
| **C4** | Browser relies on `<iframe>` + static HTML proxy, breaking modern sites & Photopea | `omnios-features.js:1940–2050`, `OmniOSHostServer.kt:731–803` | `X-Frame-Options` / CSP blocks most real sites in `<iframe>`; static HTML proxying breaks WebGL/WASM/Canvas apps like **Photopea**, dynamic JS sites, and live search results. |
| **C5** | Virtual cursor lacks macOS animations & Shake-to-Locate | `omnios-features.js:727–745`, `sdui-extra.css` | Cursor snaps raw coordinates with no spring click compression, contextual pointer/I-beam morphing, velocity tilt, or Shake-to-Locate magnification. |
| **C6** | Control Center (`#quick-panel`) looks outdated | `sdui-client.js:3357–3520`, `sdui-extra.css` | Flat emoji grid and unstyled `<input type="range">` sliders lacking modern glassmorphism bento pods, embedded slider icons, and live host telemetry. |
| **C7** | Real keyboard shortcuts do not work (`Alt` is a no-op; `Ctrl` ignored on special keys) | `OmniOSTouchpadController.kt:1775–1808`, `omnios-features.js:945–1046` | `"ALT" -> return` does nothing; `TAB/BACKSPACE/ARROWS/ENTER` omit modifier flags; `performKeyInput` only handles `Ctrl+A`. |

---

## Part 2: Detailed Architecture & Module-by-Module Implementation Plan

---

### Module 1: Strict 3-Mode Hosting Exclusivity & Navigation Restructure

**Core Principle:** Only **ONE** hosting system may be active at any time. When **FTP Portal** is running, **Custom Web Server** and **OmniOS Casting** are strictly locked (cannot start or run concurrently).

```text
┌────────────────────────────────────────────────────────────────────────────┐
│                   SERVER MANAGER (MUTUALLY EXCLUSIVE LOCK)                 │
├──────────────────────────┬─────────────────────────┬───────────────────────┤
│   1. FTP PORTAL HUB      │  2. CUSTOM WEB SERVER   │  3. OMNIOS CASTING    │
│   ActiveHostingMode.FTP  │  ActiveHostingMode.HTTP │  ActiveHostingMode    │
│                          │                         │  .CASTING             │
├──────────────────────────┼─────────────────────────┼───────────────────────┤
│ • Apache FTP (:2121)     │ • Ktor Static Site Only │ • OmniOS Host (:8080) │
│ • FTP Custom Web Portal  │   (:8080)               │ • Strictly 1 Active   │
│   (:8080) containing:    │ • Serves ONLY selected  │   Broadcast Method:   │
│   - Shared Files (scoped)│   unzipped site folder  │   - Wireless TV       │
│   - Screen Share (MJPEG) │   or .html file         │   - Web Browser       │
│   - SyncPlay Watch Party │ • ZERO fallback to FTP  │   - HDMI / USB        │
│   - Mini-Apps Studio     │   or internal storage   │   - App Receiver      │
│ • LOCKS Web Server &     │ • Live In-App Site      │   - Built-In Screen   │
│   OmniOS while active    │   Preview (Desktop/Mob) │                       │
└──────────────────────────┴─────────────────────────┴───────────────────────┘
```

#### Planned File Edits (Module 1):
1. **`app/src/main/java/com/troikoss/continuum_explorer/server/ServerManager.kt`**
   * Add `isFtpLockActive: Boolean` computed property on `UnifiedServerState` (`activeHostingMode == ActiveHostingMode.FTP && (ftp.isRunning || http.isRunning)`).
   * When `ActiveHostingMode.FTP` starts:
     * Start **both** `ApacheFtpServerDaemon` (port `2121`) **and** `KtorEmbeddedServer` in **`KtorServingMode.FTP_PORTAL`** mode (so the FTP Hosted Custom Page, Screen Share, and SyncPlay inside FTP Portal are always live together when FTP is active).
   * When `ActiveHostingMode.HTTP` starts:
     * Reject start if `isFtpLockActive` (unless user explicitly stops FTP first, enforced by UI lock + `allowOverride` guard).
     * Start `KtorEmbeddedServer` strictly in **`KtorServingMode.CUSTOM_WEBSITE`** mode (never mounts FTP file browser routes!).
   * When `ActiveHostingMode.CASTING` starts:
     * Reject start if `isFtpLockActive` (user must stop FTP first).
     * Ensure **only the 1 selected broadcast method** (`activeCastMethod`) is active and broadcasting.
2. **`app/src/main/java/com/troikoss/continuum_explorer/ui/components/FtpServerSettingsPanel.kt`**
   * Consolidate the Hosting navigation into **3 crystal-clear exclusive top-level sections**:
     1. **FTP Portal** (FTP Server + FTP Hosted Web Page + **Screen Share** + **SyncPlay** controls inside FTP)
     2. **Web Server** (Custom Static Website Hosting + Live Website Preview)
     3. **OmniOS Cast** (Single-Method Casting + OLED Touchpad + Workspace Inspector)
   * When **FTP Portal** is running:
     * Display a clean M3 lock banner on **Web Server** and **OmniOS Cast** tabs (`"FTP Portal Active — Stop FTP to use Web Server / OmniOS"`) with a 1-tap **"Stop FTP"** action, and disable Start/Touchpad triggers while FTP is active.
3. **`app/src/main/java/com/troikoss/continuum_explorer/ui/components/hosting/HostingFtpTab.kt`**
   * Integrate **FTP Companion Portal** URL pill (`http://IP:8080`), **Screen Share** start/stop toggle card, and **SyncPlay Watch Party** media selector & master transport controls directly inside the FTP Portal tab so FTP is a complete, unified LAN sharing hub.

---

### Module 2: Custom Web Server Fix (Unzipped Website Preview & Zero Internal Storage Leak)

#### Planned File Edits (Module 2):
1. **`app/src/main/java/com/troikoss/continuum_explorer/server/KtorEmbeddedServer.kt`**
   * Introduce explicit `enum class KtorServingMode { FTP_PORTAL, CUSTOM_WEBSITE }`.
   * Add **`resolveCustomWebsiteEntry(selectedTarget: File): ResolvedWebsite?`** returning `(siteRootDir: File, entryHtml: File)`:
     1. If `selectedTarget.isFile` (`.html`/`.htm`) → `(selectedTarget.parentFile, selectedTarget)`.
     2. If `selectedTarget.isDirectory`:
        * Check direct `index.html` / `index.htm`.
        * Check standard build output folders (`dist/`, `build/`, `public/`, `out/`, `www/`) for `index.html` / `index.htm`.
        * Check **single-wrapper unzipped folder** (e.g., `unzipped_folder/my-portfolio/index.html` — up to depth 2!) so unzipped GitHub/template folders work automatically out of the box!
        * Fallback to any `.html`/`.htm` file in the resolved directory.
   * **Hard Isolation in `KtorServingMode.CUSTOM_WEBSITE`:**
     * `get("/")` **ONLY** serves `resolved.entryHtml` (regardless of ScreenShare/SyncPlay flags).
     * `get("/{path...}")` resolves assets strictly relative to **`resolved.siteRootDir`** (with canonical path traversal guard) so `./assets/app.js`, `./style.css`, and images inside nested unzipped folders load with `200 OK` and proper MIME types (`.js`, `.mjs`, `.css`, `.svg`, `.wasm`, `.json`, `.woff2`, `.png`, `.webp`).
     * **SPA & Missing File Handling:** If a path has no file extension (e.g., React/Vue route `/about`), serve `resolved.entryHtml`; if it has an extension and doesn't exist (e.g., `/favicon.ico`), return `404 Not Found` — **NEVER `respondRedirect("/?portal=1")`!**
     * **Empty / Missing `index.html` Diagnostic Page:** If no website is selected yet or the chosen folder has no HTML file, serve a sleek dark diagnostic page showing the selected folder name and any `.html` files found inside it (or a prompt to select an unzipped website folder). **NEVER call `renderPortalHtml()` or expose `/storage/emulated/0`!**
     * Disable `/api/miniapp/*`, `/download-zip`, `/upload`, `/stream-file` routes when in `CUSTOM_WEBSITE` mode so visitors to your hosted website cannot probe host storage.
2. **`app/src/main/java/com/troikoss/continuum_explorer/ui/components/FullPageFilePicker.kt`**
   * In `isHtmlMode = true`:
     * Live-scan `currentDir` with `resolveCustomWebsiteEntry(currentDir)` and show a clean status badge in the sub-header:
       * Green badge: **`✓ Found index.html`** (or `✓ Found dist/index.html`)
       * Amber badge: **`No index.html in this folder`**
     * Prevent accidentally hosting raw `/storage/emulated/0` root as a custom website.
3. **`app/src/main/java/com/troikoss/continuum_explorer/ui/components/hosting/HostingHttpTab.kt`**
   * Remove FTP/Portal/ScreenShare/SyncPlay tabs from `HttpWorkspacePreviewCard`; replace with a dedicated **Custom Website Preview Toolbar**:
     * **Desktop / Mobile viewport toggle**
     * **Resolved entry badge** (e.g., `portfolio/dist/index.html`)
     * **Reload**, **Open External**, **Copy URL**, **QR**
   * Ensure WebView preview sets `WebSettings.LOAD_NO_CACHE` and clears cache on folder switch so editing or switching unzipped websites reflects immediately.

---

### Module 3: Upgraded FTP Hosted Custom Page (`KtorEmbeddedServer.kt` -> `renderPortalHtml`)

When `ActiveHostingMode.FTP` is active, visiting `http://<Host-IP>:<port>` serves the completely redesigned **FTP Hosted Custom Web Portal**:

* **Modern Aesthetic & Layout:**
  * Clean dark/light adaptive glassmorphism header with subtle gradient accent, live Host Telemetry badges (Device Model, Battery %, Free Storage, FTP Endpoint `ftp://IP:2121` with 1-click Copy).
  * Responsive desktop 2-column & mobile single-column layout.
* **4 Dedicated Tabs Strictly Inside the FTP Portal:**
  1. **📁 Files Explorer:** Respects exact FTP Scope (`Batch Files`, `Custom Folder`, `Full Storage`), live instant search, sort (Name/Size/Date), Grid/List views, Drag-and-Drop Upload bar (with progress percentage & optional upload password), multi-file ZIP download, inline Media/PDF/Image/Code preview modal, and 1-click **"Play in SyncPlay"** button on audio/video files.
  2. **🖥️ Screen Share:** Embedded live low-latency MJPEG viewport with live status pill, aspect-fit / fill toggle, fullscreen button, and reconnection indicator.
  3. **🎬 SyncPlay Party:** Synchronized HTML5 Video/Audio Watch Party stage with drift-corrected WebSocket clock sync, peer presence roster, passcode unlock, and host/guest transport bar.
  4. **✨ Mini-Apps Studio** *(shown only if Host enables Remote Mini-Apps)*: Markdown, Code, CSV Table, and File Converter sandboxed to `ContinuumSuite`.
* **Quick Host Clipboard Drop** modal (clean in-page dialog instead of ugly browser `window.prompt()`).

---

### Module 4: Zero-Iframe OmniOS Web Browser (`OmniOSLiveBrowserEngine.kt` + Desktop Window & Full-Screen Tab)

> **User Requirement Locked:** *"Open in desktop window, with Full-Screen Tab support — do NOT use `<iframe>` at all. Open the website in background on the host, capture the screen data, and send it directly to the OmniOS Browser window / full-screen tab."*

#### Architecture (Zero `<iframe>` Anywhere):
1. **New Host Engine: `app/src/main/java/com/troikoss/continuum_explorer/server/omnios/OmniOSLiveBrowserEngine.kt`**
   * Manages real background Chromium `WebView` instances per OmniOS browser tab (`tabId -> LiveBrowserTabSession`).
   * **Background Off-Screen Surface Rendering (No `MediaProjection` prompt, zero phone-screen intrusion):**
     * Creates a private `VirtualDisplay` (`DisplayManager.createVirtualDisplay("OmniOS-Browser-$tabId", width, height, dpi, imageReader.surface, VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)`) + off-screen `Presentation` hosting a real hardware-accelerated **`WebView`** configured with:
       * Desktop Chrome User-Agent (`Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 ... Chrome/131.0.0.0 Safari/537.36`)
       * `javaScriptEnabled = true`, `domStorageEnabled = true`, `databaseEnabled = true`, WebGL/Canvas hardware acceleration enabled, third-party cookies enabled (so logins & **Photopea** run natively at full desktop functionality!).
     * Includes an automatic `View.draw(bitmapCanvas)` software fallback if a device ROM restricts private `Presentation` creation.
   * **Adaptive Smart Frame Capture (`ImageReader` → JPEG/WebP Stream):**
     * Captures frames strictly on `OnImageAvailableListener` (only when pixels actually change: **0 FPS** when reading a static page, up to **24–30 FPS** during scrolling, video, or painting in **Photopea**).
     * Dynamic viewport sizing: automatically resizes the virtual display (`1280×720` in Desktop Window, up to `1366×768` / `1600×900` in Full-Screen Tab) to match the OmniOS `<canvas>` aspect ratio cleanly.
     * Exposes binary/MJPEG/WebSocket frame delivery endpoint (`/api/omnios/browser/frame?tabId=...` + push notification frames over the existing OmniOS WebSocket so frames stream smoothly with low latency).
   * **Native Input Injection Endpoints (`/api/omnios/browser/input` + WS opcodes):**
     * Maps normalized `(nx, ny)` coordinates on the OmniOS `<canvas>` directly into real Android `MotionEvent` (`ACTION_DOWN`, `ACTION_MOVE`, `ACTION_UP`, `ACTION_SCROLL` mouse wheel) dispatched to the background `WebView`.
     * Supports **left click, right click, drag-and-drop (Photopea brush/layers!), scroll wheel, pinch/zoom, text typing, and real keyboard shortcuts** (`Ctrl+C/V/X/Z/Y/A`, `Enter`, `Backspace`, `Tab`, `Arrows`, `Escape`) injected into the live `WebView`!
     * Reports live `url`, `title`, `canGoBack`, `canGoForward`, `isLoading`, and `progress` back to the OmniOS Browser chrome bar.
2. **OmniOS Client Browser UI (`omnios-features.js`, `sdui-client.js`, `sdui-extra.css`, `OmniOSStateEngine.kt`):**
   * **Uncropped Responsive Desktop Window Geometry:**
     * Clamp initial browser size in `OmniOSStateEngine.kt` & `sdui-client.js` to `min(1040, viewportW - 36) × min(640, viewportH - 84)`, centered cleanly above the dock so the omnibox and controls are NEVER cropped on 720p/1080p screens.
     * **1-Click Full-Screen Tab Mode (`⤢` button / `F11`):** Expands the browser window edge-to-edge (`100vw × 100vh`) with a sleek auto-hiding top floating toolbar (Back, Forward, Reload, Home, Editable URL/Search Bar, Tabs, Exit Full-Screen) — **zero `<iframe>`**.
   * **Fixed Editable URL / Search Omnibox (`#br-url-${winId}`):**
     * Wrapped in a real `<form>` so `Enter` from the Host Physical Keyboard or mouse click on **Go** always navigates immediately.
     * Guard `updateChromeState()` with `if (document.activeElement !== urlInput)` so live page title/URL updates NEVER overwrite text while you are editing the URL.
     * Clicking `#br-url-${winId}` with the virtual cursor selects the URL cleanly and prevents server `WINDOW_ACTION: focus` echoes from stealing input focus.
   * **New Browser Landing Homepage (`about:home` — Native DOM, Zero `<iframe>`):**
     * Opens automatically when launching the Browser or opening a new tab (`+` / `Ctrl+T`).
     * Features:
       * Clean minimalist OmniOS Search Hero with large centered keyword search input + engine switcher pills (**Google**, **DuckDuckGo**, **Wikipedia**, **YouTube**).
       * Typing any keywords (e.g., `"latest tech news"`) navigates the background live Chromium engine to actual live search results (`https://www.google.com/search?q=...` or `https://duckduckgo.com/?q=...`).
       * **Quick-Launch Web App Grid:**
         * 🎨 **Photopea** (`https://www.photopea.com` — full PSD/photo editing app running live in the background Chromium engine, streamed full-screen or in desktop window!)
         * 🔍 **Google Search** (`https://www.google.com`)
         * 🦆 **DuckDuckGo** (`https://duckduckgo.com`)
         * 📚 **Wikipedia** (`https://en.wikipedia.org`)
         * ▶️ **YouTube** (`https://www.youtube.com`)
         * 💻 **GitHub** (`https://github.com`)

---

### Module 5: New 2-Stage `"booting DEX"` Boot Animation (`omnios-features.js`, `sdui-extra.css`, `index.html`)

Exact visual timeline implementing your specification and matching `boot_animation_58d6b9f4.gif`:

1. **Stage 1 — Connected Standby (Pure Black Screen, Waiting for Cast + Touchpad Click):**
   * Background: solid `#000000` (pure blank screen).
   * Top-right corner (`top: 18px; right: 24px`): small subtle status text **`Connected`** (`11px`, soft muted white/emerald dot).
   * Exact center: a small minimal CSS loading spinner animation (`22px` thin ring).
   * Remains cleanly in Stage 1 until:
     1. Cast/display connection is confirmed active, **AND**
     2. Host clicks/taps a point on the OLED Touchpad.
2. **Stage 2 — 2-Second Expanding White Dot → `"booting DEX"` Gradient Reveal:**
   * **Phase A (`0.0s → 2.0s`):** Upon touchpad click, the small CSS loader fades out and a **small crisp white dot (`10px × 10px`)** spawns at the exact center (`50%, 50%`) of the screen and enlarges exponentially past the screen bounds (`scale(1)` → `scale(280)` covering beyond `vmax`), while its `opacity` smoothly decreases (`0.95` → `0.0`) as it expands.
   * **Phase B (`2.0s → 4.0s`):** On pure black, display **`booting DEX`** styled directly after your attached GIF (`boot_animation_58d6b9f4.gif`): bold geometric sans-serif typography with horizontal blue-to-purple gradient fill (`linear-gradient(90deg, #1D63FF 0%, #3E4AE8 55%, #8D2584 100%)`), smooth CSS fade-in (`0.6s`), brief hold (`0.8s`), and smooth fade-out (`0.6s`), revealing the live OmniOS desktop cleanly underneath.

---

### Module 6: Smart Cast Setup Gate & Zero-Mirroring Wireless TV Auto-Projection

#### Planned File Edits (Module 6):
1. **`app/src/main/java/com/troikoss/continuum_explorer/server/omnios/OmniOSStateEngine.kt`**
   * Gate `activateRemoteBootSequence()` so it ONLY sets `_isRemoteBootActivated.value = true` when `_remoteDisplayConnected.value || OmniOSDisplayProjectionManager.activeProjectedDisplayId.value != null`.
   * Reset `_isRemoteBootActivated.value = false` whenever a new external display connects or all clients disconnect, so every fresh TV/cast session starts cleanly on the Stage 1 blank waiting screen!
2. **`app/src/main/java/com/troikoss/continuum_explorer/server/omnios/OmniOSDisplayProjectionManager.kt`**
   * Add **`armAutoWirelessProjection(context, port)`** and `autoProjectOnDisplayConnect: Boolean` state flag.
   * Keep a weak/safe reference to the active `Activity` / Display-scoped Window Context (`createDisplayContext(targetDisplay)`).
   * Inside `displayListener.onDisplayAdded(displayId)`:
     * The exact millisecond the Wireless TV (Miracast / Smart View) or HDMI display connects (`displayId != Display.DEFAULT_DISPLAY`), if `autoProjectOnDisplayConnect` is armed (or `activeCastMethod` is `"wireless"` / `"wired"`):
       1. Immediately attach **`OmniOSExternalPresentation`** on `displayId` showing the **pure-black Stage 1 OmniOS boot screen** (taking over the TV immediately without exposing your phone screen UI!).
       2. Automatically open the **OLED Touchpad** on your phone (`OmniOSStateEngine.setTouchpadFullScreenVisible(true)`), ready for your single tap to trigger the `"booting DEX"` animation on the TV!
   * Enforce strict **Single Broadcast Method**: switching `activeCastMethod` tears down any previous method's projection/invites and guarantees only the selected method broadcasts.
3. **`app/src/main/java/com/troikoss/continuum_explorer/ui/components/hosting/HostingCastingTab.kt`**
   * **Gate Touchpad & Mini-Monitor Clicks:** Tapping the 16:9 Mini-Monitor or *"OLED Touchpad"* checks whether casting/projection is actually active (`isCastingRunning && (remoteDisplayConnected || projectedDisplayId != null)`).
     * If **OFF / Not Connected**: instead of auto-starting in the background, open a clean **"Choose Casting Method"** prompt/dialog showing the 5 exclusive methods with relevant setup buttons.
     * If **ON / Connected**: open the fullscreen OLED Touchpad directly.
   * **Method-Specific UI Filtering:**
     * When **`Wireless TV`** is selected: hide ALL *"Open in Browser"* / Web URL / Browser QR buttons (including hiding web URL leaks in the top Quick QR and SyncPlay card). Show a streamlined 1-tap **"Connect Wireless TV (Direct Boot)"** button that starts OmniOS, arms zero-mirroring auto-projection, and launches the system Wireless Display picker.
     * Only **`Web Browser`** mode shows the Web URL, Copy URL, Web QR, and Open in Browser buttons.

---

### Module 7: macOS Cursor Physics, Modernized Control Center & Real Keyboard Shortcuts

#### A. macOS Cursor Animation (`omnios-features.js`, `sdui-extra.css`)
* Crisp vector macOS arrow cursor (jet-black core, crisp white outline, soft drop shadow) + automatic contextual morphing based on `document.elementFromPoint(x, y)`:
  * `default` arrow, `pointer` hand (links/buttons), `text` I-beam (inputs/textareas), `ew-resize`/`ns-resize` (window edges), `crosshair` (inside Photopea canvas).
* Smooth `requestAnimationFrame` interpolation with click compression (`scale(0.84)` on press + spring rebound on release) and subtle velocity tilt.
* **macOS Shake-to-Locate:** Rapid left-right touchpad oscillation detects direction reversals within `350ms` and smoothly magnifies the cursor up to `2.6×` before gliding back to `1.0×` when motion slows.

#### B. Modernized OmniOS Control Center (`sdui-client.js`, `sdui-extra.css`)
* Replace flat emoji grid in `#quick-panel` with a **macOS Sequoia / One UI 7 DeX Frosted-Glass Bento Control Center**:
  * **Top Row:** 2×2 Connectivity & Display Pod (Network Gate, Dark/Light Mode, Night Light, Do Not Disturb) + 2 compact mode tiles (Cinema Stage Mode, Full Storage Scope) with crisp inline SVG icons and animated active tint states.
  * **Tactile Embedded-Icon Pill Sliders:** Thick pill track sliders with embedded brightness sun / volume speaker / UI scale icons and live right-aligned percentage labels.
  * **Audio Output Segmented Control:** Sleek 3-way glass pill (`TV / Receiver`, `Host Phone`, `Both`).
  * **Host Telemetry Strip:** Live Host Battery %, Connection Latency, and Direct Touch Lock badge.

#### C. Real Desktop Keyboard Shortcuts (`OmniOSTouchpadController.kt`, `omnios-features.js`, `OmniOSLiveBrowserEngine.kt`)
* **Host Keyboard Deck (`OmniOSTouchpadController.kt`):**
  * Add sticky/toggle **`ALT`** and **`META/SUPER`** modifier keys alongside **`CTRL`** and **`SHIFT`** (remove the `"ALT" -> return` no-op at line 1775).
  * Send `ctrl`, `alt`, `shift`, `meta` flags on **ALL** key actions (including `TAB`, `BACKSPACE`, `ENTER`, `ESC`, `ARROWS`, `F11`, and letters).
* **OmniOS Client & Live Browser Shortcut Dispatcher (`omnios-features.js` + `OmniOSLiveBrowserEngine.kt`):**
  * **Text & Editor (`Ctrl+C`, `Ctrl+V`, `Ctrl+X`, `Ctrl+A`, `Ctrl+Z`, `Ctrl+Y`, `Ctrl+Backspace`, `Ctrl+S`, `Ctrl+F`):** Real clipboard copy/cut/paste (synced with Host Android clipboard!), select-all, undo/redo, delete-word, save document in My Suite, and find.
  * **Browser (`Ctrl+L` focus URL bar, `Ctrl+T` new tab, `Ctrl+W` close tab, `Ctrl+R` reload, `F11` toggle Full-Screen Tab, `Alt+Left`/`Alt+Right` Back/Forward).**
  * **Window Manager (`Alt+Tab` cycle windows, `Alt+F4` close active window, `Meta` toggle App Launcher, `Esc` dismiss popups / exit fullscreen).**
  * **Photopea Pass-Through:** When the Live Browser `<canvas>` is focused (e.g., inside Photopea), shortcuts like `Ctrl+Z`, `Ctrl+C`, `Ctrl+V`, `Ctrl+T`, `Ctrl+S`, `Space`, `[`, `]` forward directly as native `KeyEvent`s to the background Chromium `WebView`!

---

## Part 3: File-by-File Edit Matrix (Execution Roadmap)

| Phase | Target File(s) | Key Responsibilities |
|---|---|---|
| **Phase 1: Hosting Exclusivity, Custom Web Server Fix & FTP Portal Upgrade** | `ServerManager.kt`<br>`KtorEmbeddedServer.kt`<br>`FullPageFilePicker.kt`<br>`FtpServerSettingsPanel.kt`<br>`HostingFtpTab.kt`<br>`HostingHttpTab.kt` | Strict 3-mode lock (FTP locks out Web Server & OmniOS); `KtorServingMode.CUSTOM_WEBSITE` vs `FTP_PORTAL`; unzipped folder auto-detection (`dist/`, wrapper dir); zero internal storage leak; Screen Share + SyncPlay inside FTP Portal; upgraded FTP Hosted Custom Web Page. |
| **Phase 2: Zero-Iframe Live Background Browser** | `OmniOSLiveBrowserEngine.kt` *(new)*<br>`OmniOSHostServer.kt`<br>`OmniOSStateEngine.kt`<br>`omnios-features.js`<br>`sdui-client.js`<br>`sdui-extra.css` | Background Chromium `VirtualDisplay` + `ImageReader` live frame stream + native `MotionEvent`/`KeyEvent` bridge; zero `<iframe>`; Desktop Window + 1-click Full-Screen Tab; viewport clamping; fixed editable URL `<form>`; `about:home` Homepage + live search + **Photopea**. |
| **Phase 3: 2-Stage Boot Animation, Cast Gate & Wireless TV Auto-Projection** | `OmniOSDisplayProjectionManager.kt`<br>`OmniOSStateEngine.kt`<br>`HostingCastingTab.kt`<br>`omnios-features.js`<br>`sdui-extra.css`<br>`index.html` | Blank black Stage 1 + small CSS loader + top-right `"Connected"`; gated touchpad boot trigger; 2s expanding white dot + gradient `"booting DEX"` fade-in/out; auto-attach `Presentation` on `onDisplayAdded`; strict single-method UI controls. |
| **Phase 4: macOS Cursor, Control Center & Real Keyboard Shortcuts** | `OmniOSTouchpadController.kt`<br>`omnios-features.js`<br>`sdui-client.js`<br>`sdui-extra.css` | macOS SVG cursor + contextual morphing + click spring + Shake-to-Locate; frosted-glass Bento Control Center (`#quick-panel`); `CTRL`/`ALT`/`SHIFT`/`META` host keyboard modifiers + full desktop/browser/Photopea shortcut dispatch. |

---

## Part 4: Verification Checklist (Once Approved for Implementation)
1. **Custom Web Server:** Selecting an unzipped website folder (even with nested subfolder or `dist/index.html`) previews the actual website immediately; never leaks FTP portal or internal storage.
2. **FTP Portal Lock:** Starting FTP activates Apache FTP + Upgraded FTP Custom Page (with Files, Screen Share, SyncPlay) and locks out Custom Web Server & OmniOS until FTP is stopped.
3. **Wireless TV Flow:** Choosing Wireless TV hides Web Browser buttons; connecting TV triggers automatic `OmniOSExternalPresentation` (pure black Stage 1 boot screen, zero phone UI mirroring) and opens the OLED Touchpad; first tap plays the 2s white dot expansion → gradient `"booting DEX"` → OmniOS desktop.
4. **Zero-Iframe Browser:** Opens uncropped in Desktop Window on `about:home`, URL bar edits cleanly, keyword search & **Photopea** stream live from the background Chromium engine with full mouse/drag/keyboard control and 1-click Full-Screen Tab mode.
5. **macOS Cursor, Control Center & Shortcuts:** Smooth macOS cursor + Shake-to-Locate, redesigned Bento Control Center, and verified `Ctrl`/`Alt`/`Meta` shortcuts across desktop, editors, and browser.
6. **Build Integrity:** Verify clean compilation via `compile_applet` with zero placeholders or errors.
