# Explorer Repository — Detailed Audit, Bug Fixes & Enhancement Guide

**Repository:** `suvadippatra/Explorer` (Custom implementations on top of Continuum Explorer)  
**Scope:** 2-Stage OmniOS Boot Animation Fix, My Suite (excluding Video Editor), Hosting Hub UI & Alignment, OmniOS Desktop Casting (Streaming, Presentation, Host-Phone Interactivity, Stability, OS Realism, and Real Quick Settings & Notifications).

> **Companion Report:** For the full-app Material 3 / Pixel-native UI audit, Mobile / Tablet Portrait / Foldable / Chromebook Desktop responsive redesign, Settings page overhaul, and Launch Speed / Memory / Background optimization, see `02_Explorer_Material3_Responsive_Settings_and_Performance_Audit.md`.

---

## 1. Root Cause & Redesign: Initial Loading Animation

There are **two places** in the repo that control startup/loading animations: **OmniOS's Boot Animation** (primary bug) and **Android's native app splash screen** (secondary check).

### A. OmniOS 2-Stage Boot Animation Fix & Redesign (Primary Root Cause)

**Target Sequence:** `Stage 1: 3-dot waiting (bouncing with the Google Assistant wave/bounce physics) → Stage 2: Samsung DeX horizontal light sweep`

**Why the current animation is completely invisible:**
1. **`app/src/main/assets/omnios/index.html` (lines 43, 55, 65):** `#omnios-boot-stage` and `#boot-phase-dex` both start with class `hidden`.
2. **`app/src/main/assets/omnios/css/core.css` (line 121):** `.hidden { display: none !important; }`
3. **`app/src/main/assets/omnios/css/sdui-extra.css` (lines 755–759 & 773–775):**
   - `.boot-stage.hidden { opacity: 0; visibility: hidden; pointer-events: none; }`
   - `.boot-phase.hidden { display: none !important; }`
4. **`app/src/main/assets/omnios/js/omnios-features.js` (lines 31–38 & 70–77):**
   - `BootController.init()` sets `stage.style.display = 'flex'` **without calling `stage.classList.remove('hidden')`**. Inline `style.display` cannot override `.hidden { display: none !important; }` or `opacity: 0; visibility: hidden;`.
   - `triggerBootActivation()` sets `pDex.style.display = 'flex'` **without removing `.hidden` from `pDex`**, so Stage 2 never appears either.
   - **Preview note (`omnios-features.js:20`):** `?mode=builtin_screen` intentionally skips the boot stage. Test in a remote browser tab (or remove that guard if you want the boot animation on Built-In Screen too).

#### Drop-In 2-Stage Implementation (3-Dot Assistant Bounce → DeX Horizontal Light Sweep)

**1. HTML (`app/src/main/assets/omnios/index.html` — replace lines 42–74):**
Remove `#boot-phase-4dots` completely and upgrade the 3 waiting dots to use the lively Assistant-style bounce physics:
```html
<!-- 3b. Interactive 2-Stage Remote Boot (3-Dot Assistant Bounce -> Samsung DeX Horizontal Light Sweep) -->
<div id="omnios-boot-stage" class="boot-stage hidden">
  <!-- Stage 1: 3-Dot Assistant-Style Waiting Bounce -->
  <div id="boot-phase-3dots" class="boot-phase">
    <div class="three-dots-assistant">
      <span class="asst-dot d1"></span>
      <span class="asst-dot d2"></span>
      <span class="asst-dot d3"></span>
    </div>
    <div class="boot-waiting-caption">Touch the host touchpad to start</div>
  </div>

  <!-- Stage 2: Samsung DeX Glowing Horizontal Light Sweep -->
  <div id="boot-phase-dex" class="boot-phase hidden">
    <div class="dex-logo-stage">
      <div class="dex-light-sweep"></div>
      <div class="dex-wordmark" aria-label="DeX">
        <span class="dex-letter dex-cap-d">D</span><span class="dex-letter dex-low-e">e</span><span class="dex-letter dex-cap-x">X</span>
      </div>
      <div class="dex-ambient-halo"></div>
    </div>
  </div>
</div>
```

**2. CSS (`app/src/main/assets/omnios/css/sdui-extra.css` — replace lines 777–836):**
```css
/* Stage 1: 3-Dot Google Assistant Bounce Animation */
.three-dots-assistant {
  display: flex;
  align-items: center;
  gap: 18px;
  height: 60px;
}

.three-dots-assistant .asst-dot {
  width: 15px;
  height: 15px;
  border-radius: 50%;
  animation: assistant-three-bounce 0.92s cubic-bezier(0.45, 0.05, 0.55, 0.95) infinite;
}

.three-dots-assistant .d1 { background: #4285F4; box-shadow: 0 0 18px rgba(66, 133, 244, 0.75); animation-delay: 0s; }
.three-dots-assistant .d2 { background: #38BDF8; box-shadow: 0 0 18px rgba(56, 189, 248, 0.75); animation-delay: 0.14s; }
.three-dots-assistant .d3 { background: #34A853; box-shadow: 0 0 18px rgba(52, 168, 83, 0.75);  animation-delay: 0.28s; }

@keyframes assistant-three-bounce {
  0%, 100% { transform: translateY(0) scale(1); opacity: 0.85; }
  40%      { transform: translateY(-18px) scale(1.18); opacity: 1; }
  75%      { transform: translateY(4px) scale(0.94); opacity: 0.9; }
}
```
*(Tip: If you want monochrome/theme-adaptive dots instead of multi-color Assistant accents, use `var(--accent-color, #38BDF8)` with staggered opacity `1.0 / 0.85 / 0.7`.)*

**3. JS (`app/src/main/assets/omnios/js/omnios-features.js` — replace `BootController`):**
```javascript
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
```

### B. Android App Launch Splash Screen (Secondary Check)
In **`app/src/main/res/values/themes.xml` (lines 5–7)**:
```xml
<item name="android:windowSplashScreenAnimatedIcon" tools:targetApi="s">@android:color/transparent</item>
<item name="android:windowSplashScreenAnimationDuration" tools:targetApi="s">0</item>
```
Android 12+ skips the native splash icon animation because the icon is `@android:color/transparent` with duration `0`. For instant launch speed (see companion performance report), keeping the splash duration minimal (`0`–`250ms`) with your clean monochrome vector launcher icon is actually best—avoid artificial splash delays.

---

## 2. My Suite Audit: Design, Bugs & Editing Completeness (Excluding Video Editor)

Your active Suite in `MiniAppRegistry.kt` has **5 apps**: **File Converter**, **Markdown Studio**, **Code Studio**, **Table Studio (CSV)**, and **Photo Studio**. Overall, the visual architecture (tonal desktop chrome, unified `MiniAppLandingScreen`, `FileOpenPolicyEngine`, and recent activity DB) is well-structured—**especially Markdown Studio and Photo Studio**, which are already genuinely rich. However, there are **critical bugs** in the shared container and **clear feature gaps** before it can serve as a complete all-round file editing suite.

### A. Critical Bugs to Fix Immediately

1. **Silent Data Loss on Files > 2 MB (`EditorContainer.kt`, lines 72–85 & 109–126):**
   - Files > 2 MB are truncated to 1 MB with `"\n\n--- [TRUNCATED: File exceeds 2MB limit...] ---"` appended into `fileContent`, yet `saveActiveFile()` blindly calls `file.writeText(fileContent)`.
   - **Fix:** Track `var isTruncatedReadOnly by remember { mutableStateOf(false) }` and lock Save when truncated.
2. **Disk Write on the Main UI Thread (`EditorContainer.kt`, line 113):**
   - `saveActiveFile()` writes synchronously on the UI thread.
   - **Fix:** Move to `withContext(Dispatchers.IO)` and perform an atomic write (`file.tmp` → `renameTo(file)`).
3. **Dead / Unreachable Side File Tree (`EditorContainer.kt`, lines 53 & 134):**
   - `showFileTree` defaults to `false` and no toggle callback is passed to `CodeEditorView`, `CsvEditorView`, or `MarkorTextEngine`.
   - **Fix:** Wire `onToggleFileTree = { showFileTree = !showFileTree }` into every editor's top bar.
4. **Wrong Editor Routing When Opening Another File Type (`EditorContainer.kt`, lines 173–200):**
   - `editorToolId == "csv_editor"` and `editorToolId == "code_studio"` match *before* `ext == "pdf"` and image extensions, opening PDFs/PNGs as garbled raw text.
   - **Fix:** Check binary/non-text extensions (`pdf`, images, media) first; use `editorToolId` only as a fallback.
5. **Extension Policy Mismatches (`MiniAppRegistry.kt` vs `FileOpenPolicyEngine.kt`):**
   - `rst`, `rtf`, `lua`, `dart`, `mdown`, `mkd` exist in `MiniAppRegistry` but are missing from `FileOpenPolicyEngine.EDITABLE_TEXT_EXTENSIONS`.
   - **Fix:** Derive `FileOpenPolicyEngine`'s editable sets directly from `MiniAppRegistry`.
6. **Duplicate & Dead Editor Code:**
   - **Two competing CSV editors:** `CsvEditorView.kt` (688L, wired in `EditorContainer`, no sorting) vs `CsvGridEditor.kt` (453L, wired in `TextStudioEngine`, *has* sorting). Consolidate into one canonical Table Studio.
   - **Unreferenced legacy files:** `HexViewer.kt` (496L), `MarkdownViewer.kt` (157L), `TextEditorView.kt` (135L), `NativeTextEditorView.kt` (27L) are dead code—either wire `HexViewer` or delete them.
7. **No Unsaved-Changes Guard on Back Press (`EditorContainer.kt`, lines 181, 197, 232):**
   - `onBackClick = { activeFile = null }` discards unsaved edits immediately without confirmation.
8. **`AdvancedFileEditingFactory.kt` PDF Bugs:**
   - `stampImageSignature()` (line 282) uses `JPEGFactory.createFromImage()` which strips alpha transparency (black box behind signatures). Switch to `LosslessFactory.createFromImage()`.
   - `compressPdfRasterized()` (line 308) doesn't call `pageBitmap.recycle()` per page—OOM risk on large PDFs.

### B. Is My Suite Enough for File Editing? What to Add Next

| Studio | Current State | Missing Essentials to Make It "Complete" |
| :--- | :--- | :--- |
| **Markdown Studio** (`TextStudioEngine`) | **Strongest module.** Undo/redo, find/replace, KaTeX, Mermaid, TOC drawer, Todo.txt, word count. | Auto-save toggle, **Export to PDF / HTML**, side-by-side **Split Live Preview** on tablets/Chromebooks, local image insertion. |
| **Code Studio** (`CodeEditorView`) | Syntax highlighting, find/replace, wrap, font size, tab key. | **Undo / Redo** (missing!), **Go-to-Line**, **Auto-indent & bracket pairing**, **Multi-file tabs** (wired to `FileTreeNavigation`), debounced highlighting for large files. |
| **Table Studio** (`CsvEditorView`) | Grid editing, search/filter, add row/col, delete row, delimiter/quote handling. | **Undo / Redo** (missing!), **Column Sorting** (merge from `CsvGridEditor.kt`), **Delete Column**, basic **Formulas** (`=SUM`, `=AVG`, `=COUNT`), **Frozen header row**, **Export to `.xlsx` / JSON / Markdown Table**. |
| **Photo Studio** (`ImageStudioCanvasView`) | Crop + aspect ratios, rotate/flip, filters, brightness/contrast/saturation, draw/eraser, text/stickers, undo/redo, EXIF, watermark, resize. | **Before/After hold-to-compare**, **Blur / Sharpen / Temperature / Vignette**, **Straighten slider**, explicit **EXIF orientation auto-fix** on load. |
| **File Converter** (`FileConverterScreen`) | Image (Squoosh), Document/Data, Archive, Media conversion engines. | Batch queue progress with per-file cancel, preset profiles (e.g., "WebP 80%", "Share Compress"). |
| **Missing Studios (High Impact)** | Not in `MiniAppRegistry` yet. | 1. **PDF Studio** (you already bundle `pdfbox-android` + `PdfViewerEngine` + `AdvancedFileEditingFactory`): Merge, Split, Reorder/Rotate/Delete pages, Highlight/Annotate, Sign (transparent PNG), Compress, PDF↔Images.<br>2. **Office Light Editor (DOCX / XLSX):** You already bundle `apache-poi`! Open `.xlsx` directly in Table Studio and add light rich-text DOCX editing.<br>3. **Audio Tag & Trim Utility:** Edit ID3 tags (Title/Artist/Album/Cover) + lossless trim. |

---

## 3. Hosting Page Audit: Design, Button Alignment & UI Improvements

Overall, the Hosting Hub (`FtpServerSettingsPanel.kt` + `ui/components/hosting/*`) has a solid tonal card structure and responsive rail, **but has concrete button-alignment and clipping bugs on phones (360–412 dp) and inconsistent button heights across tabs.**

1. **`HostingCastingTab.kt` (lines 562–593 & 742–789) — Default `24.dp` Padding Clips Button Labels:**
   - `Wireless Display` + `Refresh` and the 3-button `Host QR` / `Scan QR` / `Scan LAN` row omit `contentPadding`. Material 3's default `24.dp` horizontal padding (`48.dp` per button) leaves only ~44dp for text on 360dp phones.
   - **Fix:** Pass `contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)` + `overflow = TextOverflow.Ellipsis`.
2. **`HostingCastingTab.kt` (lines 489–551) — `"Wired HDMI/USB"` Overflows on Narrow Phones:**
   - Three equal `weight(1f)` pills with `maxLines = 1` and no ellipsis clip `"Wired HDMI/USB"` on compact widths. Shorten to `"HDMI / USB"` and add ellipsis.
3. **`FtpServerSettingsPanel.kt` (lines 615–667) — `MobileServicePillsRow` Crowding:**
   - Five tabs (`Web`, `FTP`, `SyncPlay`, `Screen`, `Cast`) + live green dots are squashed into a non-scrollable `Row`.
   - **Fix:** Use `Modifier.horizontalScroll(rememberScrollState())` (or Material 3 `SecondaryScrollableTabRow`) with natural pill widths.
4. **`FtpServerSettingsPanel.kt` (lines 857–946) — `HostingTopBar` Crowding & Duplicate Wide-Screen Controls:**
   - On phones, `[Menu] [Dot + "Hosting" + IP Pill]` + `[Stop All] [Logs] [QR] [Fullscreen]` exceeds 360dp and squashes the IP pill.
   - On tablets/desktops, `"Stop All"` and `"Activity"` appear **twice** (in `HostingTopBar` AND `TabletServiceRail`).
   - **Fix:** Hide `"Stop All"` / `"Activity"` in the top bar on wide screens; on phones, move secondary actions into an overflow menu or compact active-service strip.
5. **Six Inconsistent Hardcoded Button Heights (`30dp` / `32dp` / `34dp` / `36dp` / `38dp` / `42dp`):**
   - `30dp–34dp` buttons violate Material's 48dp touch target and look misaligned next to `48dp` `IconButton`s and `56dp` `TextField`s.
   - **Fix:** Standardize on `Modifier.defaultMinSize(minHeight = 40.dp)` for compact pills and `48.dp` for primary CTAs / TextField-paired buttons.
6. **Un-ellipsized / Un-scrollable Endpoint URLs & Commands (`HostingHttpTab.kt:435`, `HostingCastingTab.kt:717`):**
   - Add `Modifier.horizontalScroll(rememberScrollState())` or `overflow = TextOverflow.Ellipsis`, and add `8.dp` spacing before the `Copy USB` button.
7. **`HostingHttpTab.kt` (lines 446–509) — Cramped 4-Button Action Row (`Copy`, `QR`, `Preview`, `Browser`):**
   - On phones, switch to a clean `2×2` grid or icon + short label chips; on tablets/Chromebooks, spread all 4 horizontally with leading icons and generous padding.

---

## 4. Making OmniOS Hosting Truly Special (DeX Alternative)

### A. Supercharging Video, Photo, Music Streaming & File Presentation
Currently (`sdui-client.js:1692–1732`), Video and Audio players are bare `<video>` / `<audio>` tags, and Photo browsing fetches full-resolution raw images.

1. **Video Streaming Cinema Engine:**
   - **On-the-fly `.srt` → WebVTT Subtitles:** Add `GET /api/files/subtitle?path=...` to auto-detect sibling `.srt`/`.vtt` files, convert commas to periods, serve `text/vtt`, and attach `<track kind="subtitles" default>`.
   - **Folder Queue, Speed & Resume Memory:** Auto-queue sibling videos, add playback speed (`0.5x–2.0x`), aspect ratio (`Fit/Fill/16:9`), and save resume timestamps in `localStorage`.
   - **Codec Fallback Banner:** Detect unsupported MKV/AC3/HEVC playback errors and offer a 1-click **"Play Audio on Host / Open on Host"** fallback instead of a blank frame.
   - **Auto-Hiding Cinema Fullscreen:** Fade out taskbar/top-bar after 3s of cursor idle during video playback.
2. **Photo Streaming & Gallery:**
   - **Server-Side Thumbnail Endpoint (`GET /api/files/thumb?path=...&w=360`):** Generate EXIF-rotated, disk-cached (`cacheDir/omnios_thumbs/`) WebP/JPEG thumbnails using `inSampleSize` so browsing `DCIM` doesn't OOM-crash TV/tablet browsers.
   - **Slideshow / Ambient Photo Frame:** 1-click slideshow with Ken Burns pan/zoom, interval selector, optional background music, and next/prev image preloading.
3. **Music Streaming & Background Audio:**
   - **Persistent Root Audio Engine (`OmniOS.AudioEngine`):** Move `<audio>` out of the window DOM so closing/minimizing Music keeps songs playing, with a live mini-player in the taskbar/Quick Panel.
   - **Real ID3 Cover Art & Metadata (`GET /api/files/audio-meta` & `/api/files/audio-cover`):** Use Android `MediaMetadataRetriever` to serve real title, artist, album, and embedded cover art.
   - **Web Audio Visualizer + `.lrc` Synced Lyrics:** Attach `AudioContext.createAnalyser()` for a real 60fps spectrum ring and auto-load matching `.lrc` lyrics.
4. **File Presentation Mode (PDF, PPTX, Markdown, Images):**
   - **Clean Audience Fullscreen Stage:** Hide OS chrome, scale slides `100vw × 100vh`, add smooth transitions, **virtual laser pointer**, **spotlight dim-ring**, and **temporary ink highlighter** drawn from the host phone.
   - **Host Phone = Speaker View:** When Presentation Mode starts, switch `OmniOSTouchpadController` to show current + next slide preview, elapsed timer, giant `Prev / Next` buttons, and a `Laser / Draw` toggle.

### B. Making Cast Control from the Host Phone More Interactive
1. **Context-Aware Smart Strip in `OmniOSTouchpadController.kt`:**
   - Read the currently focused OmniOS window `appId` from `OmniOSStateEngine`:
     - **Video/Music focused** → Play/Pause, -10s/+10s, Volume, Mute, Subtitles, Fullscreen.
     - **PDF/Slides/Photos focused** → Prev/Next Slide, Zoom +/-, Hold-for-Laser-Pointer, Present Fullscreen.
     - **Text/Browser focused** → Voice-to-Text mic + 1-Tap Host Clipboard Paste.
2. **Multi-Touch Trackpad Gestures:** 2-finger scroll (V+H), 2-finger tap = right-click, 3-finger swipe up = Overview/Tile Windows, 3-finger swipe L/R = switch active window, pinch-to-zoom, and tap-and-hold window drag.
3. **Binary 60–120Hz Cursor Packets:** Replace JSON `Frame.Text` pointer moves with a 10-byte `Frame.Binary` packet (`[opcode:1B, type:1B, dx:4B, dy:4B]`) + `requestAnimationFrame` coalescing on the client for silky-smooth cursor motion.
4. **Host-to-Cast "Quick Drop" Launcher:** Pick any video, PDF, or folder on the phone and cast it straight into a new OmniOS window without touching the cursor.
5. **Optional Gyroscope Air-Mouse:** Hold a thumb trigger to use `TYPE_GYROSCOPE` as a TV laser pointer / air-mouse.

### C. Stability Fixes (Critical Bugs Found in Code)
1. **Exponential WebSocket Reconnect Storm (`sdui-client.js`, lines 345–359):**
   - Both `ws.onerror` and `ws.onclose` call `handleDisconnect()` without clearing an existing `reconnectTimer`, multiplying concurrent sockets (`2 → 4 → 8 → 16`).
   - **Fix:** Remove `handleDisconnect()` from `onerror` (just call `ws.close()`), track and clear `this.reconnectTimer`, and reconnect immediately on `online` / `visibilitychange`.
2. **Concurrent WebSocket Writes & Dead Session Leaks (`OmniOSHostServer.kt`, lines 1036–1045):**
   - `broadcastToApproved()` spawns concurrent `send()` coroutines per session without synchronization and swallows errors without pruning dead clients.
   - **Fix:** Give each `ClientWsRecord` a bounded `Channel<Frame>(64, DROP_OLDEST)` with one writer coroutine; remove dead sessions on `IOException`/`ClosedSendChannelException`.
3. **Authenticate REST Endpoints (`OmniOSHostServer.kt`, lines 309–796):**
   - `/ws/sdui` checks Host Approval, but `/api/files/*`, `/api/admin/config`, and `/api/suite/save` are open to anyone on the LAN.
   - **Fix:** Issue a random `sessionToken` on approval (cookie or `X-OmniOS-Token` header) and verify it across all `/api/*` routes.
4. **Harden Range Streaming & Directory Listing (`OmniOSHostServer.kt`, lines 1144–1215):**
   - Support suffix ranges (`bytes=-500`) + `416 Range Not Satisfiable`; catch `IOException` on client seek-cancel; stop calling `file.listFiles()?.size` on every subfolder inside `fileToListingJson()` (line 1152); add `Cache-Control: public, max-age=3600` for static assets.
5. **Prevent MIUI/HyperOS Background Kills:** Add a one-tap `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` prompt in the Hosting tab and pause `systemStats` polling when 0 clients are connected.

### D. Making OmniOS Feel Realistic Like a Real OS (DeX / Windows 11 / macOS / Linux)
- **OS-Authentic Chrome:** macOS top-left traffic lights + dynamic top menu bar + dock magnification; Windows 11 Snap Layouts hover popup on Maximize + Mica blur; Samsung DeX titlebar **window opacity slider** + bottom-left App Drawer; Linux GNOME top-left **Activities Overview** (scaled live window thumbnails).
- **Multi-Window Ergonomics:** `Alt+Tab` / `Cmd+Tab` visual switcher, 8-edge window resizing with viewport clamping, desktop rubber-band selection, drag-and-drop files onto app windows.
- **Spotlight / Start Search (`Ctrl+Space`):** Search both OmniOS apps AND real host files (`/api/files/search?q=...`) with keyboard navigation.
- **Virtual Workspaces (Desktop 1 / Desktop 2):** Switch between "Work / Presentation" and "Media / TV" via 3-finger swipe or hotkey.
- **Real Terminal (`sdui-client.js:1735`):** Upgrade from 4 hardcoded commands to real read-only host commands (`ls`, `cd`, `cat`, `df`, `ping`, `open <file>`, `theme <name>`).

---

### E. Real Quick Settings Toggles & Home-Screen Notifications (Zero Fake UI)

**Current Bug (`sdui-client.js`, lines 2299–2302):** Your Quick Panel currently shows `Wi-Fi` and `Bluetooth` toggles that are **fake boolean flags** (toggling `Wi-Fi` does not affect OmniOS networking, and Android 10+ forbids apps from silently toggling system Wi-Fi/BT), and `Touch` is non-interactive on the client.

**Rule: Every single tile in Quick Settings and every card in Notifications MUST perform a real, verifiable action on OmniOS or the Android host.**

#### 1. Real Quick Settings Panel (Consistent Behavior Across DeX, Windows 11, macOS & Linux)

| Tile / Control | Real Behavior & Backend Enforcement |
| :--- | :--- |
| **Network Access** *(replaces fake Wi-Fi)* | **Real OmniOS Offline Gate:** Toggling **OFF** sets `networkServicesEnabled = false` in `OmniOSAdminConfigStore` and broadcasts to all clients. While OFF:<br>• `OmniOSHostServer` immediately returns `503 Service Unavailable (Offline Mode)` for `/api/browser/proxy`, `/api/browser/open-on-host`, and `/api/syncplay/*`.<br>• The Cast Browser displays an authentic **"Offline — Network Access Disabled"** state; SyncPlay pauses LAN sync; status bar shows an Offline badge.<br>• **Also reflects real host connectivity:** Host observes Android `ConnectivityManager.NetworkCallback` and auto-updates the tile subtitle (e.g., `"Wi-Fi • Online"`, `"Hotspot • Local Only"`, or `"No Internet"`). Local host files over direct USB/LAN still work cleanly when only internet is unavailable. |
| **Audio Output** *(replaces fake Bluetooth)* | **Real Audio Route Switcher (`Receiver` / `Host` / `Both`) + Live Output Badge:** Reads real connected audio device name from Android `AudioManager.getDevices(GET_DEVICES_OUTPUTS)` (e.g., `"Host: Bluetooth Buds"` or `"Host: Speaker"` — read-only hardware truth, never a fake toggle!) and routes `<video>`/`<audio>` playback accordingly, paired with a **real Master Volume slider**. |
| **Dark / Light Mode** | Real theme mode toggle (`set_dark_mode`) synced across all themes and host state. |
| **Night Light** | Real warm-amber eye-comfort filter (`set_night_light`, already in `OmniOSAdminConfigStore`!). |
| **Do Not Disturb (DND)** | Real toggle that suppresses live toast popups on the cast screen (critical during movies/presentations) while silently queuing alerts inside Notification Center. |
| **Presentation / Cinema Mode** | Real 1-tap toggle that enables DND, hides desktop icons, sets taskbar to auto-hide, and notifies the host phone controller to show Presentation/Media controls. |
| **Storage Scope (`Full` / `Sandbox`)** | Real toggle wired to `set_full_storage` (already in `OmniOSAdminConfigStore`!)—instantly restricts Files app to only explicitly shared folders when casting to a public TV/projector. |
| **Display Brightness & UI Scale** | Real software brightness dimmer (`15%–100%`) + real UI density/zoom slider (`85%–125%`). |
| **Fullscreen / Screenshot** | Real `requestFullscreen()` toggle + real screen capture (saves PNG to `Pictures/OmniOS_Screenshots` on host via `/api/files/upload`). |
| **Touch Input Status** | If Host Admin permits, toggles remote touch; if locked by Host Admin, displays as a clear **"Touch Locked by Host"** status pill (never a dead clickable button). |

*(Theme-specific presentation: Render the exact same real controls inside a **bottom-right Quick Panel card** on DeX/Windows 11, a **top-right macOS Control Center bento grid** on macOS, and a **top-right GNOME Quick Settings pill drawer** on Linux.)*

#### 2. Real Home-Screen Notifications (OS-Native Toast Corner + Notification Center)

Every notification is generated by a **real host/server event** and supports **real click actions**:
1. **Incoming Device Pairing Request** *(interactive)*: Shows device name + IP with real `Approve` / `Deny` buttons (when host allows desktop approval) or notifies when a new viewer connects/disconnects.
2. **File Transfer Progress & Completion**: Real upload/download status from `/api/files/upload` with a clickable **"Open File"** / **"Show in Folder"** action.
3. **Host Battery & Thermal Alerts**: Real `BatteryManager` alerts when host battery drops below `20%` / `10%`, charger connects/disconnects, or battery temperature exceeds `42°C`.
4. **Network / Connection State Alerts**: Real alert when Network Access is turned off, host switches Wi-Fi/Hotspot IP, or WebSocket reconnects after a drop.
5. **Pinned "Now Playing" Media Card**: Automatically appears at the top of Notification Center whenever `OmniOS.AudioEngine` or Video Player is active, with real Play/Pause/Prev/Next controls.
6. **Optional Host Android Notification Mirroring (Opt-In):** Behind an explicit toggle in Hosting settings using Android `NotificationListenerService`, forward real phone notifications (messages/calls) as subtle desktop toasts—automatically masked/hidden whenever **DND** or **Presentation Mode** is ON.

---

## 5. Recommended Execution Priority

1. **Immediate Bug Fixes (Day 1):**
   - Apply the **2-stage boot animation fix** (`.hidden` class removal + 3-dot Assistant bounce → DeX light sweep) in `index.html`, `sdui-extra.css`, and `omnios-features.js`.
   - Fix `EditorContainer.kt` (>2 MB truncation data-loss guard, `Dispatchers.IO` atomic save, wire `showFileTree`, fix routing order, add unsaved-changes dialog).
   - Fix `sdui-client.js` duplicate WebSocket reconnect storm + `OmniOSHostServer.kt` per-session send channel & REST token auth.
2. **Hosting UI Alignment & Real Quick Settings (Day 2):**
   - Fix `HostingCastingTab` button `contentPadding`, `"Wired HDMI/USB"` overflow, scrollable `MobileServicePillsRow`, consistent `40dp/48dp` heights, and duplicate tablet controls.
   - Replace fake Wi-Fi/Bluetooth tiles in OmniOS Quick Panel with the real **Network Access (Offline Gate)**, **Audio Output**, **Night Light**, **DND**, **Presentation Mode**, and **Storage Scope** toggles.
3. **Suite Completeness (Week 1):**
   - Add Undo/Redo to Code Studio & Table Studio; merge `CsvEditorView` + `CsvGridEditor`; add **PDF Studio** to `MiniAppRegistry`.
4. **OmniOS DeX-Killer Upgrade (Week 2+):**
   - Add `/api/files/thumb`, `/api/files/subtitle`, `/api/files/audio-meta`; persistent taskbar mini-player; Presenter Mode + host Speaker Deck; binary 60fps cursor frames; Spotlight search & OS-authentic chrome.
