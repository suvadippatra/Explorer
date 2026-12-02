# Plan B — Performance, Low Memory, Material 3 Theme & Motion, Adaptive Layouts & Settings Overhaul

**Covers:**
- **Report 1 (`01_...`):** §1B (Android Splash Screen check)
- **Report 2 (`02_...`):** §1A–C (Theme Architecture, Tier 1–3 M3 Compliance, Smooth Motion), §2A–B (4-Form-Factor Adaptive Layouts), §3A–C (Settings Redesign & Enriched Controls), §4A–B (Cold Start, Coil, Lazy Init, R8, RAM & Background Strategy), §5 (Phased Roadmap)

---

## B1. Instant Cold Start, Memory Cap & Background Hygiene (R2 §4A–B, R1 §1B)

| File | Current Verified Lines | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/activities/MainActivity.kt` | **L58, L67, L127–162** | Remove duplicate `SettingsManager.init(this)` (L58). Delete `configureHighPerformanceCoilLoader()` (L67, L132–162) so it no longer overwrites `MainApplication`'s `ImageLoader` or drops `UniversalFileFetcher.Factory()`. Guard `onResume()` (L127–130) with directory `lastModified()` / `FileObserver` check instead of unconditional `GlobalEvents.triggerRefresh()`. Replace silent `catch (_: Exception)` (L161) with `Log.w`. | R2 §4A.2, §4A.3, §4A.4; R3 §7.3 |
| `app/src/main/java/com/troikoss/continuum_explorer/MainApplication.kt` | **L24–65** | Keep only lightweight `SettingsManager.init(this)` in `onCreate()` (L28–30). Make `OmniOSAdminConfigStore`, `OmniOSPairingManager`, `OmniOSDisplayProjectionManager`, and `OmniOSAudioRoutingManager` (L31–34) strictly **lazy** (`ensureInitialized(context)` on first Hosting/Service use). Unify single Coil `ImageLoader` in `newImageLoader()` (L45+) with `MemoryCache` capped at `12%` / `48–64 MB`, `DiskCache` `60–80 MB`, `Bitmap.Config.RGB_565`, and all decoders (`UniversalFileFetcher`, `VideoFrameDecoder`, `SvgDecoder`, `ImageDecoderDecoder`). Override `onTrimMemory(level)` to clear Coil RAM cache & `RemoteCache` on `TRIM_MEMORY_UI_HIDDEN` / `TRIM_MEMORY_RUNNING_LOW`. | R2 §4A.2, §4A.3, §4B |
| `app/build.gradle.kts` & `app/proguard-rules.pro` | `app/build.gradle.kts` **L61–62, L109, L118–133** | Enable `isMinifyEnabled = true` and `isShrinkResources = true` in `release` (L61–62) with verified ProGuard keep rules for Ktor, SLF4J, Apache POI, PDFBox, Zip4j, SMBJ, JSch, Compose. Audit & remove unused ViewArea libraries (`android-pdf-viewer` L130, `sora-editor` L119, `photoeditor` L121, `markwon` L118) once `ViewAreaWindow.kt` / `MarkdownViewer.kt` are migrated/pruned. Add `app/src/main/baseline-prof.txt` for `profileinstaller` (L109). | R2 §4A.1, §4A.5; R3 §7.1 |
| `app/src/main/res/values/themes.xml` | **L5–7** | Keep instant `0–250ms` launch splash; optionally replace `@android:color/transparent` with clean monochrome vector adaptive icon if desired, with zero artificial delay. | R1 §1B |
| `app/src/main/java/com/troikoss/continuum_explorer/server/omnios/OmniOSDiscoveryManager.kt` & `ContinuumHubService.kt` | Discovery & service lifecycle | Ensure mDNS/UDP LAN discovery runs **only** while Casting tab or Scan LAN is active; verify `WakeLock`/`WifiLock` release on stop/crash; move periodic temp cleanup to `WorkManager` (`requiresBatteryNotLow` + `requiresDeviceIdle`). | R2 §4B |

---

## B2. Unified Material 3 Theme, Semantic Colors & Motion System (R2 §1A–C)

| File | Current Verified Lines | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| `app/src/main/java/com/troikoss/continuum_explorer/managers/SettingsManager.kt` | **L36–45** (`ThemeMode`) | Decouple **Appearance Mode** (`SYSTEM`, `LIGHT`, `DARK`) + `amoledPureBlack: Boolean` from **Color Palette Source** (`DYNAMIC_WALLPAPER`, `PIXEL_BLUE`, `SAGE`, `TERRACOTTA`, `VIOLET`, `MONOCHROME`). Add `reduceMotion: Boolean`, `layoutDensity` (`COMPACT`/`STANDARD`/`COMFORTABLE`), and `desktopModeOverride` (`AUTO`/`FORCE_DESKTOP`/`FORCE_MOBILE`). | R2 §1A, §1C, §3C |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/theme/Theme.kt` | **L87–128** (`ContinuumExplorerTheme`) | Fix split `ThemeMode.MATERIAL_UI` logic so Dynamic Color works independently with Light/Dark/System/AMOLED, and Android <12 always falls back to `MaterialUiLightColorScheme`/`MaterialUiDarkColorScheme` (never template `Purple80/Purple40`). Provide `LocalSemanticColors` (`success`, `warning`, `info`, `onSuccess`, etc.). | R2 §1A, §1B |
| *New:* `app/src/main/java/com/troikoss/continuum_explorer/ui/theme/Motion.kt` | New file | Define centralized M3 Expressive specs (`EmphasizedDecelerate`, `StandardSpring`, `QuickFade`, `SharedAxisX`, `SharedAxisZ`) honoring Android's `ANIMATOR_DURATION_SCALE` and Settings `reduceMotion`. | R2 §1C |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/FileView.kt` & `CommandBar.kt` | Lazy lists/grids & selection bar | Add `Modifier.animateItem()` to `LazyColumn`/`LazyVerticalGrid` items in `FileView.kt`; wrap contextual selection bar in `CommandBar.kt` with `AnimatedVisibility(slideInVertically + fadeIn)`. Verify predictive back (`AndroidManifest.xml:40` already has `enableOnBackInvokedCallback="true"`). | R2 §1C |

---

## B3. Tier 2 & Tier 3 Material 3 Screen Conversions (R2 §1B)

| File | Current Size / Findings | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/audio/SpotifyAudioPlayerOverlay.kt` | **1,571 lines** (44 hardcoded colors, 29 fixed dp) | Migrate from hardcoded dark palette to M3 dynamic artwork-tinted tonal surfaces (`surfaceContainerLow/High`, `primaryContainer`, `onSurface`); full-bleed M3 `ModalBottomSheet` on mobile and full-width bottom desktop media bar on `>=840dp`. | R2 §1B, §2B.4 |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/activities/PopUpActivity.kt` | **1,594 lines** (69 fixed dp, 0 animations) | Replace fixed dp layout boxes with responsive M3 `ModalBottomSheet` (mobile) / `ElevatedCard` dialog (tablet/desktop) using `Motion.kt` transitions. | R2 §1B |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/activities/VideoPlayerActivity.kt` & `ui/preview/MediaPlayerPreviewers.kt` | **1,387L** (12 colors) & **~950L** (14 colors) | Use M3 scrims, M3 `Slider`, `FilledTonalIconButton` overlays, and foldable tabletop layout (video on top hinge half, controls on bottom half). | R2 §1B, §2A |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/editor/text/SyntaxHighlighter.kt` | 40 hardcoded Dark-only token colors | Add explicit `isDarkTheme` parameter providing a WCAG-readable **Light-Mode syntax color palette** alongside the existing Dark-Mode palette. | R2 §1B |
| Tier 2 & remaining Tier 3 files (`HostingHttpTab.kt`, `HostingCastingTab.kt`, `FilePreviewer.kt`, `CodeEditorView.kt`, `ImageStudioCanvasView.kt`, `PhotoStudioInspector.kt`, `PdfViewerEngine.kt`, `TodoTxtInteractiveView.kt`, `ImageAndTextPreviewers.kt`, `Media3dGalleryWall.kt`, `ViewOnlyFileViewer.kt` [837L], `ExternalFtpViewerPanel.kt` [1,142L], `ArchivePreviewView.kt`, `QrPairingDialogs.kt`) | Hardcoded status hexes & 0 animations | Replace hardcoded `Color(0xFF...)` status/surface colors with `MaterialTheme.colorScheme` + `LocalSemanticColors`; add `AnimatedContent`/`AnimatedVisibility` state transitions and proper `WebView.destroy()` disposal in `DisposableEffect`. | R2 §1B, §1C, §4A.5 |

---

## B4. Canonical 4-Form-Factor Adaptive System (R2 §2A–B)

| File | Current Verified Lines | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| `app/build.gradle.kts` & *New:* `ui/adaptive/AdaptiveLayout.kt` | Dependencies + new helper | Add `androidx.compose.material3:material3-window-size-class` and `androidx.window:window` (Jetpack WindowManager). Expose `LocalAdaptiveWindowInfo` classifying: **1. Mobile Compact (`<600dp`)**, **2. Tablet Portrait (`600–839dp`)**, **3. Foldable (`FoldingFeature.State.HALF_OPENED` / hinge bounds)**, **4. Desktop/Chromebook (`>=840dp`)**, respecting `SettingsManager.desktopModeOverride`. | R2 §2A |
| `app/src/main/java/com/troikoss/continuum_explorer/utils/FileExplorerState.kt` | **L826–833** (`getScreenSize`) | Bridge `ScreenSize` with `AdaptiveWindowInfo` so all 96 UI files can adapt consistently. | R2 §2A |
| `ui/FileExplorer.kt`, `MiniAppLandingScreen.kt`, `EditorContainer.kt`, `FtpServerSettingsPanel.kt` | Adaptive panes & toolbars | • **Mobile (`<600dp`):** Minimalist Pixel header, expandable FAB, single-column cards, thumb-reachable bottom editor dock.<br>• **Tablet Portrait (`600–839dp`):** `80dp` `NavigationRail` + 2-column grids + slide-over preview sheet (never 3 cramped panes).<br>• **Foldable:** Hinge-aware dual-pane / tabletop split.<br>• **Desktop (`>=840dp`):** Persistent `240dp` sidebar + full spread-out top ribbon with keyboard shortcut tooltips + default-open left `FileTreeNavigation` & right inspector/preview pane. | R2 §2B.1–4 |

---

## B5. Modular Settings Overhaul (R2 §3A–C)

| File | Current Verified Lines | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/activities/SettingsActivity.kt` | **L1–2092** (L77 `SettingsScreen`, L141 `screenWidthDp >= 600`, L207 duplicate `Help Guide` pill, L1134–1623 `AlertDialog`s) | Slim `SettingsActivity.kt` into a clean adaptive shell: `LargeTopAppBar("Settings")` with `exitUntilCollapsedScrollBehavior()` + live **Material 3 Search Pill** (searches all categories), remove duplicate `34.dp` TopBar `Help Guide` pill (L207), raise 2-pane Master-Detail breakpoint from `>=600dp` (L141) to **`>=840dp`** (centered `maxWidth = 680.dp` on Tablet Portrait), replace dialog-heavy pickers with inline `SingleChoiceSegmentedButtonRow` / `FilterChip` / `ModalBottomSheet`, and group settings in `surfaceContainerLow` `RoundedCornerShape(24.dp)` cards. | R2 §3A, §3B |
| *New:* `app/src/main/java/com/troikoss/continuum_explorer/ui/settings/` (`SettingsViewModel.kt`, `AppearanceSettingsPane.kt`, `NavigationSettingsPane.kt`, `FilesSettingsPane.kt`, `SuiteSettingsPane.kt`, `HostingSettingsPane.kt`, `PerformanceSettingsPane.kt`, `AboutDiagnosticsPane.kt`) | 8 modular files (<350 lines each) | Implement all 7 enriched categories from R2 §3C:<br>1. **Appearance & Motion** (Light/Dark/System + AMOLED, Dynamic Color + Seed Picker, Density, Reduce Motion, Corner Style)<br>2. **Navigation & Desktop Mode** (Startup Folder, Tab Restore, Desktop Mode Override, Dual-Pane Default, Shortcuts)<br>3. **Storage, Files & Privacy** (Recycle Bin Auto-Purge + Empty Now, Confirm Overwrite/Delete, Thumbnail Policy, Conflict Action, Biometric Vault)<br>4. **My Suite & Editors** (Auto-Save, Unsaved Exit Guard, Editor Font/Tab/Wrap/Lines, Export Quality & EXIF Strip, Large File Cap)<br>5. **Hosting & OmniOS** (Default OS Theme & Boot Anim, Approval Policy, Idle Auto-Stop, Default Audio/Offline, Battery Optimization Exemption, Paired Devices Manager)<br>6. **Performance, Memory & Background** (RAM Thumb Cap `32/64/128MB`, Disk Cache Readout + 1-Tap Clear, Temp Auto-Cleanup, Background Mode, HW Accel)<br>7. **About & Help** (JSON Export/Import Settings Backup, Live RAM/Cache/Port Diagnostics, Reset per Category, Minimalist Button Help Guide). | R2 §3B, §3C |
