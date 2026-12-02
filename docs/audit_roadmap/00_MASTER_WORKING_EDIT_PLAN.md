# Master Working Edit Plan — Explorer Roadmap

**Location:** `docs/audit_roadmap/` (tracked in Git; never packaged into the APK)  
**Source Audit Reports (stored in this same folder):**
- **R1:** `01_Explorer_Codebase_Audit_and_Enhancement_Report.md`
- **R2:** `02_Explorer_Material3_Responsive_Settings_and_Performance_Audit.md`
- **R3:** `03_Explorer_Deep_Dive_Pickers_Homepage_HostedPortals_and_Touchpad_Audit.md`

**Detailed Modular Blueprints (split for fast future editing):**
- **Plan A (`PLAN_A_OmniOS_Boot_Touchpad_Stability_and_Portals.md`):** OmniOS 2-stage boot fix, virtual mouse click fix, WebSocket/REST stability & security, real Quick Settings & Notifications, OmniOS DeX-grade streaming/presentation, Hosting Hub UI alignment, Material 3 Hosted Web Portals (`/`, `/screen`, `/syncplay`), and Material 3 Full-Screen Host Touchpad Deck.
- **Plan B (`PLAN_B_Performance_Theme_Adaptive_and_Settings.md`):** Cold-start speed, Coil unification, lazy init, R8 minification & RAM trimming, Material 3 Theme & Motion architecture, Tier 2/3 M3 screen conversion, 4-form-factor adaptive layouts (Mobile / Tablet Portrait / Foldable / Chromebook Desktop), and modular Settings overhaul.
- **Plan C (`PLAN_C_Suite_Explorer_Sidebar_Pickers_and_ContextMenu.md`):** My Suite data-loss & routing fixes, Code/Table/Photo/PDF Studio upgrades, unified `MaterialFilePickerCore`, Homepage & unified Sidebar toggle, Context Menu deduplication & action matrix, and codebase/dependency cleanup.

---

## 1. Current Baseline Sync (Items Already Verified in Live Code)

Before starting edits, note what has **shifted lines** or is **already partially done** compared to the original audit snapshots:
1. **Shifted Line Numbers (Verified Live):**
   - `app/src/main/assets/omnios/css/sdui-extra.css`: Boot stage CSS moved from L755–836 → **L1031–1115** due to recent 8-edge resize handle CSS additions.
   - `app/src/main/assets/omnios/js/omnios-features.js`: `getTargetAtCursor()` moved from L370 → **L438**; `performSyntheticClick()` moved from L480 → **L564**.
   - `app/src/main/assets/omnios/js/sdui-client.js`: `renderVideoPlayerApp()` is at **L2322**, `renderAudioPlayerApp()` at **L2364**, `renderTerminalApp()` at **L2437**, and `renderQuickPanel()` at **L2993** (was L2299).
   - `app/src/main/java/com/troikoss/continuum_explorer/ui/components/hosting/HostingCastingTab.kt`: `"Wired HDMI/USB"` is at **L708**, `"Wireless Display"` at **L798**, `"Copy USB"` at **L1100**, `"Host QR"` at **L1128**, `"Scan Host QR"` at **L1480**.
2. **Already Completed / Present on Disk:**
   - `AndroidManifest.xml:40` already declares `android:enableOnBackInvokedCallback="true"` (R2 §1C).
   - `Photo Studio` (`ImageStudioCanvasView.kt`, `PhotoStudioInspector.kt`, `FilterEngine.kt`) already has **Warmth/Temperature**, **Vignette**, **Straighten slider**, **Custom Pixel Resize**, and **multi-step Undo/Redo** (R1 §2B remaining for Photo Studio: Before/After hold-to-compare, Blur/Sharpen, explicit EXIF orientation auto-fix on load, and optional ML Kit OCR trigger).
   - `PdfViewerEngine.kt` already has bookmarks, page jump, text extract, rotation, high-DPI zoom, and 1-tap Cast to OmniOS.
   - `metadata.json` is now listed in `.gitignore` so it is excluded from Git commits.

---

## 2. Recommended Phased Execution Order

| Phase | Goal | Blueprint File | Report References | Risk / Impact |
| :--- | :--- | :--- | :--- | :--- |
| **Phase 1 — Critical Fixes & Instant Wins** | Fix OmniOS 2-stage boot, virtual cursor click bugs, WebSocket reconnect storm, `EditorContainer` >2MB save data loss & UI-thread writes, `AdvancedFileEditingFactory` PDF alpha/recycle bugs, `ContextMenus` duplicate entry, Coil duplicate loader, lazy `MainApplication` init, and `onResume` refresh guard. | Plans A, B, C | R1 §1A, §2A, §4C; R2 §4A; R3 §3A, §5A | Low risk, highest immediate reliability & speed payoff |
| **Phase 2 — Hosting Alignment, Quick Settings & Security** | Fix Hosting Hub mobile button clipping/heights/duplicate tablet controls; replace fake Wi-Fi/BT tiles with real OmniOS Network Access / Audio Output / DND / Presentation / Storage Scope toggles; add per-session WS writer channels, REST token auth, canonical path guards, and range streaming hardening. | Plan A | R1 §3, §4C, §4E; R3 §7.5 | Medium scope, eliminates fake UI & LAN security holes |
| **Phase 3 — Material 3 Theme, Motion & Adaptive Shell** | Refactor `Theme.kt` (separate Dark/Light/AMOLED from Dynamic Color/Seed), add `Motion.kt` tokens + `animateItem()`, unify single anchored Sidebar toggle (`TopBar` + `NavigationPane`), add 4-tier `WindowSizeClass` + foldable posture helper, and convert Tier 2/3 screens (`SpotifyAudioPlayerOverlay`, `PopUpActivity`, `VideoPlayerActivity`, `MediaPlayerPreviewers`, `SyntaxHighlighter` light/dark). | Plans B & C | R2 §1A–C, §2A–B; R3 §2A–B | Medium-high UI sweep; keep each file modular |
| **Phase 4 — Unified File Picker, Context Menu & Settings Overhaul** | Consolidate `FullPageFilePicker` + `InAppFilePickerDialog` into `MaterialFilePickerCore`; implement grouped Context Menu action matrix; split `SettingsActivity.kt` (2,092L) into modular panes under `ui/settings/` with `LargeTopAppBar`, live Search, inline segmented controls, 2-pane `>=840dp` layout, and all 7 enriched categories. | Plans B & C | R2 §3A–C; R3 §1A–B, §3B | Major UX upgrade; reduces ~800L duplicate picker code |
| **Phase 5 — Hosted Web Portals, SyncPlay & M3 Touchpad Deck** | Apply shared Material 3 Web CSS to `/`, `/screen`, `/syncplay`; add drag-drop progress uploads, lightbox previews, Screen Share floating HUD; upgrade SyncPlay 3-step Host flow + Web Join Gate + smooth drift correction; redesign `OmniOSTouchpadController.kt` into 4-mode M3 Remote Deck (`Touchpad` + Gboard bar, `Deck`, `Media`, `Presenter`). | Plan A | R1 §4B; R3 §4A–D, §5B | High polish for secondary-device experience |
| **Phase 6 — Suite Expansion, OmniOS Cinema/DeX & Build Lean-Out** | Add Undo/Redo & features to Code Studio + unified Table Studio; add PDF Studio & ML Kit OCR; add `/api/files/thumb`, `/api/files/subtitle`, `/api/files/audio-meta`, persistent `OmniOS.AudioEngine`, Presenter stage, binary 60fps cursor frames, Spotlight search & real terminal; enable R8 (`isMinifyEnabled`/`isShrinkResources`) + prune dead files (`HexViewer`, `MarkdownViewer`, `TextEditorView`, `NativeTextEditorView`, `omnios_v2.zip`) and unused ViewArea libraries. | Plans A, B, C | R1 §2B, §4A, §4D; R2 §4A.1, §4A.5, §4B; R3 §6, §7.1–7.4 | High-value polish + 40–60% APK reduction |

---

## 3. Master File Ownership Map (Quick Lookup)

| Subsystem | Key Existing Files | New Modular Files to Create |
| :--- | :--- | :--- |
| **OmniOS Web Client** | `app/src/main/assets/omnios/index.html`, `css/core.css`, `css/sdui-extra.css`, `js/omnios-features.js`, `js/sdui-client.js` | `assets/omnios/js/audio-engine.js`, `assets/omnios/js/presenter-stage.js` (optional split to keep `sdui-client.js` lean) |
| **OmniOS & Hosting Backend** | `server/omnios/OmniOSHostServer.kt`, `OmniOSAdminConfig.kt`, `OmniOSStateEngine.kt`, `OmniOSAudioRoutingManager.kt`, `OmniOSDiscoveryManager.kt`, `server/KtorEmbeddedServer.kt`, `server/SyncPlayManager.kt`, `server/ContinuumHubService.kt` | `server/portal/M3PortalStyles.kt`, `server/omnios/OmniOSMediaEndpoints.kt`, `server/omnios/OmniOSSessionAuth.kt` |
| **Hosting & Remote UI** | `ui/components/FtpServerSettingsPanel.kt`, `ui/components/hosting/HostingHttpTab.kt`, `HostingCastingTab.kt`, `OmniOSTouchpadController.kt` | `ui/components/hosting/RemoteDeckModes.kt`, `ui/components/hosting/SyncPlayHostCard.kt` |
| **App Core, Build & Theme** | `app/build.gradle.kts`, `app/proguard-rules.pro`, `MainApplication.kt`, `ui/activities/MainActivity.kt`, `ui/theme/Theme.kt`, `managers/SettingsManager.kt`, `res/values/themes.xml` | `ui/theme/Motion.kt`, `ui/theme/SemanticColors.kt`, `ui/adaptive/AdaptiveLayout.kt`, `app/src/main/baseline-prof.txt` |
| **Explorer Shell & Pickers** | `ui/FileExplorer.kt`, `ui/FileView.kt`, `ui/components/TopBar.kt`, `NavigationPane.kt`, `CommandBar.kt`, `ContextMenus.kt`, `FullPageFilePicker.kt`, `InAppFilePickerDialog.kt` | `ui/components/picker/MaterialFilePickerCore.kt` |
| **Settings Overhaul** | `ui/activities/SettingsActivity.kt` (2,092L → split shell) | `ui/settings/SettingsViewModel.kt`, `AppearanceSettingsPane.kt`, `NavigationSettingsPane.kt`, `FilesSettingsPane.kt`, `SuiteSettingsPane.kt`, `HostingSettingsPane.kt`, `PerformanceSettingsPane.kt`, `AboutDiagnosticsPane.kt` |
| **My Suite & Editors** | `ui/editor/EditorContainer.kt`, `CodeEditorView.kt`, `CsvEditorView.kt`, `text/CsvGridEditor.kt`, `text/SyntaxHighlighter.kt`, `photo/ImageStudioCanvasView.kt`, `photo/PhotoStudioInspector.kt`, `rules/MiniAppRegistry.kt`, `domain/logic/FileOpenPolicyEngine.kt`, `viewarea/AdvancedFileEditingFactory.kt` | `ui/editor/pdf/PdfStudioScreen.kt`, `ui/editor/photo/OcrTextExtractor.kt` |
| **Tier 3 M3 Conversions** | `ui/audio/SpotifyAudioPlayerOverlay.kt`, `ui/activities/PopUpActivity.kt`, `VideoPlayerActivity.kt`, `ui/preview/MediaPlayerPreviewers.kt`, `ui/components/ViewAreaWindow.kt`, `ViewOnlyFileViewer.kt`, `ExternalFtpViewerPanel.kt` | Extract sub-composables where files exceed 500–800 lines |

---

## 4. Per-Phase Verification Gates

After every implementation batch:
1. Run `compile_applet` and confirm clean compilation (Android 8 `minSdk = 26` safe).
2. Verify zero placeholder stubs (`// TODO`), zero leaked `WakeLock`/`WifiLock` or unrecycled `Bitmap`, and responsive verification across `<600dp` (Mobile), `600–839dp` (Tablet Portrait / Foldable), and `>=840dp` (Desktop / Chromebook).
3. Keep `metadata.json` untouched on disk and ignored in `.gitignore`.
4. Maintain the updated **Open-Source Packages & Libraries Used** log on every code modification turn.
