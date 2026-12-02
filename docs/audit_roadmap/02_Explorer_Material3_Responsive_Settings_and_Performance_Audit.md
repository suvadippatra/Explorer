# Explorer App — Material 3 Theme, Adaptive Multi-Screen UX, Settings Overhaul & Performance Audit

**Repository:** `suvadippatra/Explorer`  
**Goals:**
1. Cohesive **Material 3 (Material You)** design language & smooth Pixel-native motion across **every** screen.
2. Minimalist, clean typography & **adaptive layouts** tailored to **Mobile Phone**, **Tablet Portrait**, **Foldables**, and **Chromebook / Large-Screen Desktop** (spreading controls across desktop while keeping mobile uncluttered and never squeezed).
3. Full **Settings Page** UI/UX redesign and control enrichment.
4. **Fastest possible cold start**, **low memory footprint**, and **lean, battery-safe background usage**.

---

## 1. Full-App Material 3 / Material You Theme Audit

An automated scan of all **96 Kotlin UI files** in `app/src/main/java/com/troikoss/continuum_explorer/ui/` reveals good news first: **zero files use legacy Material 2 (`androidx.compose.material.*`)**—the entire app is already on Compose Material 3. However, **visual consistency breaks down** across ~35% of screens due to hardcoded hex colors, a split `ThemeMode` design, missing surface-container hierarchy, and abrupt (non-animated) state transitions.

### A. Core Theme Architecture Bug (`ui/theme/Theme.kt`, lines 87–128)
- Currently, `ThemeMode` treats `MATERIAL_UI` as a 4th mutually exclusive option alongside `SYSTEM`, `DARK`, and `LIGHT`:
  - Selecting `ThemeMode.MATERIAL_UI` **disables Android 12+ Material You Dynamic Color** (`dynamicDarkColorScheme` / `dynamicLightColorScheme`) and locks `darkTheme = isSystemDark` (so users cannot choose Material UI Light or Dark manually!).
  - Meanwhile, `SYSTEM / DARK / LIGHT` fall back to default Compose template `Purple80 / Purple40` on Android < 12 instead of your custom Material UI palette!
- **Architectural Fix:** Separate **Dark/Light Mode** (`SYSTEM`, `LIGHT`, `DARK`, plus optional `AMOLED_DARK` toggle) from **Color Palette Source** (`Dynamic Color / Wallpaper` on Android 12+ vs. `Pixel Blue / Material UI` vs. `Custom Seed Color`). Always use your refined `MaterialUiLightColorScheme` / `MaterialUiDarkColorScheme` as the default fallback palette—never `Purple80/Purple40`.

### B. Page-by-Page Material 3 Compliance Scorecard

| Compliance Tier | Pages / Files | Audit Findings & Required Fixes |
| :--- | :--- | :--- |
| **Tier 1: Mostly M3-Compliant** *(polish & motion only)* | `FileExplorer.kt`, `FileContent.kt`, `TopBar.kt`, `CommandBar.kt`, `TabBar.kt`, `NavigationPane.kt`, `MiniAppLandingScreen.kt`, `TonalDesktopChrome.kt`, `HostingAdminInspector.kt`, `HostingFtpTab.kt`, `FileConverterScreen.kt`, `ConverterDesktopPanes.kt`, `SettingsActivity.kt` (shell), `BatchRenameDialog.kt` | Uses `MaterialTheme.colorScheme` tonal surfaces (`surfaceContainerLow/High`). Needs consistent `MaterialTheme.shapes`, standardized button heights (`40dp`/`48dp`), and smooth M3 motion transitions (`AnimatedContent`, predictive back, shared-axis transitions). |
| **Tier 2: Partial M3 — Hardcoded Colors & Mixed Surfaces** | `HostingHttpTab.kt` (4 hardcoded colors), `HostingCastingTab.kt` (5), `FilePreviewer.kt` (6), `CodeEditorView.kt` (5), `ImageStudioCanvasView.kt` (8), `PhotoStudioInspector.kt` (7), `PdfViewerEngine.kt` (3), `TodoTxtInteractiveView.kt` (3), `ImageAndTextPreviewers.kt` (4) | Hardcodes `Color(0xFF10B981)`, `Color(0xFF...)` status/badge colors and raw `#000000` / `#1E293B` backgrounds that clash in Light Mode or Dynamic Color themes. Replace with semantic `MaterialTheme.colorScheme` tokens + a tiny `LocalSemanticColors` (`success`, `warning`, `info`) that adapts to Light/Dark. |
| **Tier 3: Non-Compliant — Needs Full M3 Switch** | `SpotifyAudioPlayerOverlay.kt` (**44** hardcoded colors, 29 fixed dp sizes), `OmniOSTouchpadController.kt` (**28** hardcoded colors), `MediaPlayerPreviewers.kt` (**14** hardcoded colors, 22 fixed dp sizes), `VideoPlayerActivity.kt` (**12** hardcoded colors), `Media3dGalleryWall.kt` (**11** hardcoded colors), `PopUpActivity.kt` (**69** fixed dp sizes, 0 animations), `ViewAreaWindow.kt` (1,003L, 0 animations, 0 responsive checks), `ViewOnlyFileViewer.kt` (837L, 0 animations), `ArchivePreviewView.kt` (0 animations), `QrPairingDialogs.kt` (0 animations), `ExternalFtpViewerPanel.kt` (1,142L, 0 animations) | • **`SpotifyAudioPlayerOverlay.kt`** uses a custom Spotify-dark color palette instead of Material 3 dynamic artwork-tinted tonal surfaces (like Pixel/YouTube Music M3 player).<br>• **`PopUpActivity.kt`** has 69 hardcoded `.width/.height` modifiers and zero M3 animations—convert to M3 `ModalBottomSheet` (mobile) / `ElevatedCard` dialog (desktop).<br>• **`OmniOSTouchpadController.kt`** should keep Pure OLED Black (`#000000`) *only* for the trackpad canvas (power saving), while using M3 tonal pill controls, `IconButton`, and dynamic primary accent for the header/toolbar.<br>• **`VideoPlayerActivity.kt` & `MediaPlayerPreviewers.kt`** should use M3 scrims, `Slider` with M3 track/thumb, and `FilledTonalIconButton` overlays.<br>• **`SyntaxHighlighter.kt`** (40 hardcoded colors) is an acceptable exception for code syntax tokens, **but** must provide both a Light-mode and Dark-mode syntax palette (currently Dark-only colors become unreadable in Light Mode!). |

### C. Smooth Material 3 Motion & Pixel-Native Polish
Right now, **over 60% of UI files have `0` Compose animations** (abrupt `if/else` swaps). To make the app feel like a native Google Pixel app:
1. **Standardize Motion Tokens (`ui/theme/Motion.kt`):**
   - Create centralized M3 Expressive specs: `EmphasizedDecelerate` (`tween(350, easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f))`), `StandardSpring` (`spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)`), and `QuickFade` (`tween(180)`).
   - Respect Android's `Settings.Global.ANIMATOR_DURATION_SCALE` and a user **"Reduce Motion"** toggle in Settings.
2. **Replace Abrupt Swaps with M3 Transitions:**
   - Tab / category switches (`FileExplorer`, `SettingsActivity`, `Hosting`, `MiniAppLandingScreen`): `AnimatedContent` with M3 **Shared Axis X/Z** (`fadeIn + slideInHorizontally` / `scaleIn(0.96f)`).
   - File list / grid switching (`FileView.kt`): `Modifier.animateItem()` on `LazyColumn` / `LazyVerticalGrid` items for buttery sort/delete/rename animations.
   - Contextual selection bar (`CommandBar.kt`): `AnimatedVisibility` with `slideInVertically + fadeIn` and spring-animated selection checkmarks.
   - Enable **Predictive Back** (`android:enableOnBackInvokedCallback="true"` in `AndroidManifest.xml`) so Android 14–16 back-swipe previews work natively like Pixel Files / Pixel Settings.

---

## 2. Adaptive Layout Blueprint: Mobile, Tablet Portrait, Foldables & Chromebook Desktop

Currently, `FileExplorerState.kt` (lines 826–833) checks `screenWidth >= 840` (`LARGE`), `>= 600` (`MEDIUM`), else `SMALL`, **but 70+ of your 96 UI files ignore `ScreenSize` completely** (`Wide = 0` in the scan!). Even `SettingsActivity.kt:141` uses a single `>= 600` check without distinguishing Tablet Portrait from Chromebook Desktop or Foldable hinges.

### A. Canonical 4-Form-Factor Adaptive System
Add `androidx.compose.material3:material3-window-size-class` and `androidx.window:window` (Jetpack WindowManager) to detect **4 distinct layout classes**:

| Form Factor | Width / Posture | Navigation Pattern | Visual Density & Button Philosophy |
| :--- | :--- | :--- | :--- |
| **1. Mobile Phone** | `< 600 dp` (Compact) | `ModalNavigationDrawer` + compact bottom bar / floating pill FAB. | **Minimalist & Uncluttered:** Max 2–3 primary icons in top bar; secondary actions inside a clean `ModalBottomSheet` ("More") or horizontally scrollable pill strip. Zero 4-button or 5-button squeezed rows. Generous `16dp` outer padding, `48dp` touch targets. |
| **2. Tablet Portrait** | `600–839 dp`, Portrait (Medium) | Collapsible **Navigation Rail (`80dp`)** with icons + short labels; optional bottom/side preview sheet. | **Balanced 2-Column Grids:** Clean breathing room (`20dp` margins), 2-column card grids in Hosting/Suite/Settings, single main content pane + slide-over detail/inspector sheet (never cramp 3 panes into 600dp portrait!). |
| **3. Foldables (Unfolded / Tabletop)** | `600–839 dp` Square OR `FoldingFeature.State.HALF_OPENED` | **Hinge-Aware Dual-Pane:** Place list/controls on Left/Top half and preview/editor/touchpad on Right/Bottom half, avoiding the `FoldingFeature.bounds` crease! | **Tabletop Mode Bonus:** In `VideoPlayerActivity` and `Photo Studio`, put video/canvas on the top half and playback/editing controls on the bottom half when half-folded. |
| **4. Chromebook / Desktop / Tablet Landscape** | `>= 840 dp` (Expanded) | **Persistent Navigation Sidebar (`240–260dp`)** + Full **Desktop Command Ribbon** + optional **Right Inspector / Preview Pane (`320–360dp`)**. | **Spread Out Across the Screen:** Promote hidden mobile overflow actions out into visible, labeled **inline toolbar buttons** (`New Folder`, `Copy`, `Move`, `Rename`, `Delete`, `Sort`, `View`, `Share`, `Info`) with keyboard shortcut tooltips (`Ctrl+C`, `F2`, `Del`), right-click context menus, hover highlights, and multi-column grids (`maxWidth` capped only for long-form reading text at `720–840dp` so prose stays clean). |

### B. Screen-by-Screen UI Rearrangement Plan (Mobile vs. Desktop)

1. **Main File Explorer (`FileExplorer.kt`, `TopBar.kt`, `CommandBar.kt`, `NavigationPane.kt`):**
   - **Mobile:** Minimalist Pixel-Files header: `[Menu] [Breadcrumb / Folder Title] [Search Icon] [View Toggle] [⋮ Overflow]`. Move `New Folder / New File / Upload` into a clean Material 3 **Extended/Expandable FAB** at bottom-right. Selection actions appear in a sleek floating bottom action bar.
   - **Tablet Portrait / Foldable:** `NavigationRail` on the left + Breadcrumb bar + 2–3 column file grid; tapping a file opens a right-side preview sheet or dual-pane split across the fold hinge.
   - **Chromebook / Desktop (`>= 840dp`):** Persistent left `NavigationPane` + Chrome-style `TabBar` at top + **spread-out full `CommandBar` ribbon** (all primary file actions visible as crisp `TextButton` / `FilledTonalButton` with icons + labels—no hidden `⋮` hunting!) + toggleable right-side `Details` / `FilePreviewer` pane.

2. **My Suite & Editors (`MiniAppLandingScreen.kt`, `EditorContainer.kt`, `PhotoStudioInspector.kt`, `ConverterDesktopPanes.kt`):**
   - **Mobile:** Clean single-column studio launcher cards; inside editors, **minimalist top bar** (`Back`, `Filename`, `Undo`, `Save`, `⋮`) + **bottom scrollable formatting/tool dock** (thumb-reachable!).
   - **Tablet Portrait:** 2-column studio cards; inside Photo/Markdown Studio, canvas on top + compact bottom inspector tray.
   - **Chromebook / Desktop:** 3–4 column studio cards + **Spread-out Desktop Studio Layout**: left `FileTreeNavigation` (`240dp`, open by default on `>= 840dp`!) + center editor canvas + right live preview / `PhotoStudioInspector` (`300dp`), with all toolbar tools spread cleanly across the top ribbon (no cramped bottom scrolling).

3. **Hosting Hub (`FtpServerSettingsPanel.kt`, `HostingHttpTab.kt`, `HostingCastingTab.kt`):**
   - **Mobile:** Compact top bar (`Menu`, `"Hosting"`, `IP Pill`, `⋮`) + **horizontally scrollable** service chips (`Web`, `FTP`, `SyncPlay`, `Screen`, `Cast`) + single-column cards with `2×2` action buttons (never 4 squeezed in 1 row).
   - **Tablet Portrait:** Left `NavigationRail` (`88dp`) + centered single/2-column cards (`maxWidth = 720dp`).
   - **Chromebook / Desktop:** Left `TabletServiceRail` (`220dp`) + **2-column wide dashboard**: Left column = Server Controls, Endpoints & Method Selector; Right column = Live Preview / QR Code / `HostingAdminInspector` / Live Activity Log side-by-side!

4. **Media & Previewers (`SpotifyAudioPlayerOverlay.kt`, `VideoPlayerActivity.kt`, `FilePreviewer.kt`):**
   - **Mobile:** Full-bleed M3 `ModalBottomSheet` player with artwork-derived tonal background, large centered play/pause, minimal text.
   - **Chromebook / Desktop:** Persistent compact bottom media bar (like a desktop music app) with spread-out `[Artwork + Title]  [Prev / Play / Next + Scrubber]  [Queue / Volume / Lyrics]` across the full window width.

---

## 3. Settings Page (`SettingsActivity.kt`) Material 3 Redesign & Control Enrichment

### A. Current Audit of `SettingsActivity.kt` (2,092 lines)
1. **Monolithic Single File:** 2,092 lines inside one composable (`SettingsScreen`) with 25+ local `val` reads and 10+ boolean `AlertDialog` states—every single setting change triggers large recompositions.
2. **Dialog-Heavy UX Instead of Inline M3 Controls:** Picking Theme, Delete Behavior, Touch Drag, Details Mode, or Language pops up clunky `AlertDialog` boxes instead of sleek Material 3 **SingleChoiceSegmentedButtonRow**, **FilterChip** groups, or **ModalBottomSheet** pickers.
3. **No Search Bar:** With 7 categories and dozens of options, users cannot search for a setting (e.g., typing `"port"`, `"hidden"`, `"cache"`, `"font"`).
4. **TopBar & Breakpoint Flaws:**
   - Uses a `TopAppBar` instead of Pixel's signature **`LargeTopAppBar`** (with `exitUntilCollapsedScrollBehavior()`) on mobile.
   - Uses a single `screenWidthDp >= 600` breakpoint—on 600dp tablet portrait, splitting into two panes makes both panes cramped! Two-pane Master-Detail should start at **`>= 840dp` (or landscape `>= 720dp`)**.
   - TopBar has a hardcoded `34.dp` `"Help Guide"` pill button even though `"Help Guide"` is already Category #6 in the list (redundant!).
5. **Visual Noise:** Inline `explanationDialogText` info buttons and verbose subtitles clutter the clean Pixel minimalist look.

### B. Pixel-Style Material 3 Settings Architecture
- **Mobile (`< 840dp`):**
  - `LargeTopAppBar("Settings")` with a clean **Material 3 Search Pill** right below the title (filters every setting across all categories live!).
  - Clean grouped **tonal rounded cards** (`surfaceContainerLow`, `RoundedCornerShape(24.dp)` outer, `1.dp` hairline dividers between items—just like Android 15/16 Pixel Settings).
  - Tapping a category slides smoothly (`Shared Axis X`) into its subpage.
- **Tablet Portrait (`600–839dp`):** Centered single-column list (`maxWidth = 680dp`) with generous margins—clean, readable, never squashed.
- **Chromebook / Desktop (`>= 840dp`):** True **Master-Detail 2-Pane** (`280dp` left category rail with active tonal pill + right detail canvas with 2-column card grid for related settings and inline segmented controls).
- **Split `SettingsActivity.kt`** into clean per-category composables (`ui/settings/AppearanceSettingsPane.kt`, `FilesSettingsPane.kt`, `SuiteSettingsPane.kt`, `HostingSettingsPane.kt`, `PerformanceSettingsPane.kt`, `DiagnosticsSettingsPane.kt`) backed by a `SettingsViewModel`.

### C. Enriching All App Controls in Settings (Complete Category Map)

| Category | Existing Controls to Keep & Polish | New High-Value Controls to Add |
| :--- | :--- | :--- |
| **1. Appearance & Motion** | Theme mode, app font, UI scale (`85%–130%`), colorful bars. | • **Separate Light/Dark/System + AMOLED Pure Black** toggle.<br>• **Material You Dynamic Color** toggle + **Accent Seed Picker** (Pixel Blue, Sage, Terracotta, Violet, Monochrome).<br>• **Layout Density** (`Compact` / `Standard` / `Comfortable`—auto-adapts Desktop vs Mobile).<br>• **Smooth Animations / Reduce Motion** toggle.<br>• **Icon Style & Corner Radius** (`Pixel Rounded` / `Balanced`). |
| **2. Navigation & Desktop Mode** | Default folder options, view mode, sort/group, command bar visibility, hover preview. | • **Startup Folder** (Home / Last Opened / Custom Path).<br>• **Tab Restore on Launch** (Restore previous tabs vs. Fresh start).<br>• **Desktop Mode Override** (`Auto` / `Force Desktop Ribbon` / `Force Mobile Compact`)—super useful on tablets/POCO Pad!<br>• **Dual-Pane / Preview Pane Default** on wide screens.<br>• **Mouse & Keyboard Shortcuts** (editable or searchable reference). |
| **3. Storage, Files & Privacy** | Hidden files, delete behavior (Recycle Bin vs Permanent), touch drag, archive viewer, icon touch selection. | • **Recycle Bin Auto-Purge** (7 / 14 / 30 days + current size + Empty Now).<br>• **Confirm Before Overwrite / Delete** toggles.<br>• **Thumbnail Generation Policy** (Local Only / Include Network SMB-FTP / Disable Video Thumbs for speed).<br>• **Default File Conflict Action** (Ask / Rename / Overwrite).<br>• **App Lock / Biometric Vault** toggle for Private Vault & Hidden Files. |
| **4. My Suite & Editors** | Default file handlers (PDF, Image, Text, Media, Office). | • **Auto-Save Interval** (Off / 30s / 1m) & **Confirm Unsaved Exit** toggle.<br>• **Editor Font Family & Size**, **Tab Width** (2 / 4 spaces), **Word Wrap Default**, **Line Numbers Default**.<br>• **Default Export Quality & Format** for Photo Studio & File Converter (JPEG/WebP quality slider, Strip EXIF on export toggle).<br>• **Large File Safety Cap** (2 MB / 5 MB / 10 MB read-only threshold). |
| **5. Hosting & OmniOS** | FTP/HTTP/Casting ports & basic toggles. | • **Default OmniOS OS Theme** (DeX / Win11 / macOS / Linux) & **Boot Animation** toggle.<br>• **Security Policy:** Require Host Approval (Always / Trusted Devices / PIN), **Auto-Stop Server on Idle** (15m / 30m / 1h / Never).<br>• **Default Audio Route** & **Network/Offline Default**.<br>• **Battery Optimization Exemption** status + 1-tap fix button.<br>• **Trusted Paired Devices Manager** (view/revoke saved devices). |
| **6. Performance, Memory & Background** *(NEW!)* | Diagnostics memory panel (currently buried). | • **RAM Thumbnail Cache Cap** (Low 32 MB / Balanced 64 MB / High 128 MB).<br>• **Disk Thumbnail & Remote Cache Size** with live usage readout + **1-Tap Clear Cache**.<br>• **Temp Files Auto-Cleanup** schedule.<br>• **Background Service Mode** (`Only While Hosting` vs `Keep Alive on Screen Off`).<br>• **Hardware Acceleration** toggle for WebView/Video. |
| **7. About & Help** | Shortcuts, Help Guide, About, Reset Settings. | • **Export / Import Settings Backup (JSON)** so users never lose their configuration across updates.<br>• **Live Diagnostics** (App RAM, Coil Cache, Storage Permissions, Active Ports) + **Reset per Category**. |

---

## 4. Launch Speed, Low Memory & Smart Background Usage Audit

Your app packs a huge feature set (File Explorer + SMB/SFTP/WebDAV/FTP + 5 Suite Studios + Ktor/FTP/OmniOS servers + Apache POI + PDFBox + ML Kit + CameraX + Sora Editor + Media3). Right now, **5 specific code/build issues** are slowing cold launch and inflating RAM usage far more than necessary:

### A. Critical Performance & Memory Bottlenecks Found in Code

1. **R8 Minification & Resource Shrinking Are OFF (`app/build.gradle.kts`, lines 61–62):**
   - `isMinifyEnabled = false` and `isShrinkResources = false` in `release` builds!
   - You import `material-icons-extended` (thousands of unused vector icon classes), `org.apache.poi:poi-ooxml:5.2.3`, `pdfbox-android`, `android-pdf-viewer`, `sora-editor`, `mlkit`, `smbj`, `jsch`, `dav4jvm`, `ktor`, `ftpserver-core`. Without R8, **every single unused class stays in the APK**, causing massive multi-DEX loading overhead on cold start and bloated code-cache RAM.
   - **Fix:** Enable `isMinifyEnabled = true` and `isShrinkResources = true` in `release` with targeted keep rules in `proguard-rules.pro` (keep Ktor/SLF4J/POI/PDFBox/Compose entry points). **Expected impact: 40–60% smaller APK and 30–50% faster cold launch.**
   - **Bonus:** Replace `androidx.compose.material:material-icons-extended` with only the ~30–50 vector XML drawables you actually use (or let R8 strip the rest).

2. **Duplicate, Conflicting Coil `ImageLoader` + Huge 25% Heap Cache (`MainApplication.kt:45` vs `MainActivity.kt:67, 132–162`):**
   - `MainApplication` implements `ImageLoaderFactory` (registering `UniversalFileFetcher.Factory()`).
   - Then `MainActivity.onCreate()` spawns a coroutine that builds a **second** `ImageLoader` and calls `Coil.setImageLoader(imageLoader)`—**overwriting `MainApplication`'s loader**, **losing `UniversalFileFetcher.Factory()`**, racing with Compose's first image frame, and allocating **`maxSizePercent(0.25)`** (up to 128 MB of RAM just for thumbnails!).
   - **Fix:** Delete `configureHighPerformanceCoilLoader()` from `MainActivity.kt` completely. Configure **one** unified `ImageLoader` inside `MainApplication.newImageLoader()` with:
     - `MemoryCache.Builder(this).maxSizePercent(0.12).build()` (or a hard cap like `48–64 MB` via `maxSizeBytes`, plenty for crisp thumbnails without bloating RAM!).
     - `DiskCache` capped at `60–80 MB` in `cacheDir/coil_media_thumbs`.
     - `bitmapConfig(Bitmap.Config.RGB_565)` for opaque JPEG/video thumbnails (cuts thumbnail RAM usage in **half**!).
     - All decoders (`UniversalFileFetcher`, `VideoFrameDecoder`, `SvgDecoder`, `ImageDecoderDecoder`) registered in one place.

3. **Eager Main-Thread Initialization in `MainApplication.onCreate()` (lines 28–43):**
   - Every single app launch—even when just opening a folder—synchronously initializes `OmniOSAdminConfigStore`, `OmniOSPairingManager`, `OmniOSDisplayProjectionManager` (attaches `DisplayManager` listeners!), and `OmniOSAudioRoutingManager` (queries `AudioManager`) on the main thread!
   - Also `SettingsManager.init(this)` is called **twice** (`MainApplication.kt:30` AND `MainActivity.kt:58`).
   - **Fix:** Make all OmniOS & Server managers **strictly lazy** (`ensureInitialized(context)` called only when the user opens the Hosting tab or starts `ContinuumHubService`). In `MainApplication.onCreate()`, initialize *only* `SettingsManager.init(this)` (reading SharedPreferences off-thread or cached) and kick off font/storage warmup asynchronously.

4. **Unconditional Directory Reload on Every `onResume()` (`MainActivity.kt`, lines 127–130):**
   - `MainActivity.onResume()` calls `GlobalEvents.triggerRefresh()` every time the activity regains focus (even after dismissing a permission prompt, share sheet, or switching back from another app when nothing changed), causing unnecessary disk I/O and UI flicker.
   - **Fix:** Track directory `lastModified()` timestamps or use a lightweight `FileObserver` on the active local folder so `onResume()` only reloads when files actually changed.

5. **Heavy Library & Component Memory Traps:**
   - **Baseline Profiles:** You already include `androidx.profileinstaller:profileinstaller:1.3.1` (`build.gradle.kts:109`)—great! Add a generated `baseline-prof.txt` covering cold launch, scrolling `FileView`, and opening Settings so ART pre-compiles hot Compose paths at install time (cuts cold start jank by 20–35%).
   - **WebView Memory (`OmniOSFullscreenSurface`, `DocumentPreviewEngine`):** Never keep hidden `WebView` instances alive when switching tabs; always call `webView.loadUrl("about:blank"); webView.destroy()` in `DisposableEffect.onDispose`.
   - **PDF & Photo Bitmaps:** Always recycle intermediate `Bitmap`s in `AdvancedFileEditingFactory.kt` and `ImageStudioCanvasView.kt`, and decode images with `inSampleSize` scaled to screen resolution (never load a 50 MP raw bitmap into RAM for preview).
   - **Remove Duplicate PDF Libraries:** `build.gradle.kts` bundles **both** `pdfbox-android` (line 120) AND `android-pdf-viewer` (line 130, which bundles native `libpdfium.so` per ABI, ~15–20 MB!). Android's built-in `android.graphics.pdf.PdfRenderer` handles fast native rendering at 0 KB APK cost, letting you keep only `pdfbox-android` for PDF editing/merging/signing!

### B. Sufficient & Battery-Safe Background Usage Strategy

| Background Task | Recommended Strategy |
| :--- | :--- |
| **Hosting Servers (HTTP / FTP / OmniOS / SyncPlay)** | Keep `ContinuumHubService` as an **on-demand Foreground Service**—strictly started ONLY when at least one server is active, and **immediately `stopSelf()` + release `WakeLock` & `WifiLock`** the moment all servers stop (already mostly done—verify no leaked locks on crash!). |
| **Auto-Idle Timeout** | Add an optional idle watchdog (e.g., 30 min with `0` connected clients and `0` HTTP/FTP transfers) that cleanly stops servers and releases WakeLock/WifiLock to prevent accidental overnight battery drain. |
| **Temp & Thumbnail Cache Cleanup** | Run `TempCleanupManager` once on app exit or via **Android `WorkManager`** (`PeriodicWorkRequest` every 24h with `setRequiresBatteryNotLow(true)` and `setRequiresDeviceIdle(true)`), never via background polling threads. |
| **Long File Operations (Copy / Move / Zip / Convert)** | Run inside a short-lived Foreground Service (`FOREGROUND_SERVICE_TYPE_DATA_SYNC`) with a progress notification so Android doesn't kill a 4 GB copy if the user switches apps, stopping automatically on completion. |
| **Network Discovery (`OmniOSDiscoveryManager`)** | Run mDNS/UDP LAN discovery **only** while the user is actively viewing the Casting tab or clicking "Scan LAN"—never continuously in the background! |
| **Memory Pressure (`onTrimMemory`)** | Override `onTrimMemory(level)` in `MainApplication.kt`: on `TRIM_MEMORY_UI_HIDDEN` / `TRIM_MEMORY_RUNNING_LOW`, clear Coil's in-memory thumbnail cache and evict `RemoteCache` buffers so Android keeps your process alive in the background without killing it! |

---

## 5. Phased Implementation Roadmap

1. **Phase 1 — Instant Speed & Memory Wins (1–2 Days):**
   - Delete duplicate Coil loader in `MainActivity.kt`; unify in `MainApplication.kt` with `RGB_565` + 48–64 MB memory cap.
   - Make OmniOS/Server singletons lazy; remove duplicate `SettingsManager.init()`; add `onTrimMemory()` cache trimming.
   - Enable R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) with clean `proguard-rules.pro`.
2. **Phase 2 — Unified Material 3 Theme & Motion (2–3 Days):**
   - Refactor `Theme.kt` (separate Light/Dark/AMOLED from Dynamic Color / Material UI palette).
   - Add `Motion.kt` tokens + predictive back + `animateItem()` in `FileView.kt`.
   - Convert Tier 3 offenders (`SpotifyAudioPlayerOverlay`, `PopUpActivity`, `VideoPlayerActivity`, `MediaPlayerPreviewers`, `OmniOSTouchpadController` chrome) to pure M3 tokens.
3. **Phase 3 — Adaptive Multi-Screen & Settings Overhaul (3–5 Days):**
   - Adopt 4-tier `WindowSizeClass` + Jetpack `WindowManager` foldable hinge awareness across Explorer, Suite, Hosting, and Media.
   - Split and redesign `SettingsActivity.kt` with `LargeTopAppBar`, live Search bar, inline segmented controls, 2-pane `>= 840dp` layout, and all enriched controls (especially Performance & Hosting/OmniOS sections).
