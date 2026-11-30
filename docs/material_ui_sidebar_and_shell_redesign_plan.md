# Material 3 Expressive Sidebar, Rounded Workspace Sheet & Dynamic UI Scale Redesign

A comprehensive app-wide upgrade to a **Material 3 Expressive Tonal Chrome & Rounded Workspace Sheet** architecture inspired by the reference design: a continuous soft tonal outer frame (`surfaceContainer`) uniting the full-height collapsible/compressible sidebar and capsule tab strip, framing a smooth circular-cornered (`24.dp`–`28.dp`) inner workspace canvas (`surface`), paired with a **Compact Icon-Only Rail compression mode** and a **Smooth UI Scale Slider (85%–130%)** in Settings.

## User Review & Critical Decisions

> [!IMPORTANT]
> All four architectural and design choices have been confirmed and are locked into this plan:

- **Confirmed Decision 1 — Shell Framing & Compressible Icon-Rail Sidebar**:
  - Support both **Full-Height Sidebar + Tabs Frame with Rounded Workspace Sheet** (where the sidebar runs full height on the left and the tab strip sits directly above the smooth rounded working canvas, exactly like the reference screenshot) AND **Compact Icon-Only Rail Compression Mode** via a dedicated **Compress / Expand button** at the top of the sidebar that shrinks the sidebar into a slim icon-only rail (`56.dp` base width) showing only icons and active pill indicators to maximize workspace area.
- **Confirmed Decision 2 — Active Accent Hierarchy**:
  - **Bold Primary Active Tab Pill (`primary` / `onPrimary` full-capsule `CircleShape`)** paired with **Soft Tonal Sidebar Active Pill (`secondaryContainer` / `onSecondaryContainer` full-capsule `CircleShape`)** and subtle vertical dividers between clean, unboxed inactive tabs.
- **Confirmed Decision 3 — Smooth UI Size Slider (`85%` to `130%`)**:
  - Add a continuous **UI Scale Slider (`85%` Compact to `130%` Large, default `95%`–`100%` Compact Desktop)** in **Settings → Appearance** that dynamically scales tab height, sidebar item height, icon sizes, command bar chips, and toolbar buttons across the app without bloating the default working canvas.
- **Confirmed Decision 4 — App-Wide Unified Theme Scope**:
  - Apply the continuous tonal chrome backdrop, smooth rounded workspace sheet container, capsule active pills, and dynamic UI scale tokens across the **entire application** (File Manager, My Suite, Studio Homepages, File Converter, Studio Editors, File Viewers, Hosting Hub, and Settings).

---

## 1. Overview & Core Concept

- **What It Does**:
  1. **Unified Tonal Outer Chrome + Smooth Circular-Cornered Workspace Sheet**: Replaces the disconnected flat bars and squared-off file area with a cohesive Material 3 outer tonal shell (`surfaceContainer` / soft lavender-slate tint in Material UI mode) that wraps the sidebar and tab bar, while the actual working canvas (file list/grid, My Suite, Editors, Viewers, Converter, Hosting, or Settings detail pane) sits inside a crisp elevated `Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp, bottomStart = 20.dp, bottomEnd = 20.dp))` with smooth circular corners.
  2. **2-Stage Sidebar Compression (Expanded Drawer ↔ Icon-Only Rail ↔ Hidden)**:
     - **Expanded Mode**: Full Material 3 navigation list with true `selected` state detection for every location (Internal Storage, Downloads, Pictures, Documents, Gallery, Recent, Recycle Bin, My Suite, Hosting, FTP, SAF, Network), full stadium `CircleShape` active pills, compact inline storage progress badges, and a pinned bottom bar with **Settings** and **Theme Toggle**.
     - **Compressed Icon-Only Rail Mode**: Clicking the **Compress Sidebar** button (`ViewSidebar` / `MenuOpen` icon at the top-left of the sidebar, matching the top-left toggle in the reference screenshot) smoothly animates the sidebar width down to a slim **Icon-Only Rail (`56.dp` scaled)** where every favorite, bookmark, library item, storage drive, My Suite, Hosting, and Settings entry is represented as a centered icon inside a circular/stadium active tonal pill—giving maximum horizontal space to the working canvas while keeping 1-click access to every destination.
  3. **Capsule Tab Strip with Bold Primary Active Pill**:
     - The active tab renders as a full-capsule (`CircleShape`) pill filled with `MaterialTheme.colorScheme.primary` and `onPrimary` label/icon/close button.
     - Inactive tabs sit cleanly on the `surfaceContainer` chrome backdrop with subtle `12.dp`-tall `outlineVariant` vertical separators between tabs, and the `+` New Tab button is a circular soft tonal pill (`secondaryContainer` / `tertiaryContainer`) right after the last tab.
  4. **User-Controlled UI Size Slider (`85%`–`130%`)**:
     - By default, chrome dimensions stay compact so the file manager and editors retain maximum working area.
     - Users who want larger touch targets (like the large pills in the screenshot) can drag the **UI Element Scale** slider in **Settings → Appearance** from `85%` (Ultra-Compact) to `130%` (Large Touch) with live preview and a 1-tap `100%` reset.
- **Target Audience / Persona**: Power users on Android tablets, Samsung DeX, desktops, foldables, and phones who want a modern, authentic Material 3 Expressive look without sacrificing workspace density.
- **Key Value**: Delivers the exact visual polish of the reference screenshot—smooth circular workspace sheet corners, unified sidebar + tab backdrop, bold capsule tabs, and stadium sidebar pills—while adding an icon-only rail compression toggle and full freedom to scale button/chrome sizes.

---

## 2. User Experience & Visual Design

### Key User Flows
1. **Browsing & Switching Locations in the Sidebar**:
   - As the user navigates to *Internal Storage*, *Downloads*, *Gallery*, *Recent*, *Recycle Bin*, *My Suite*, or *Hosting*, the corresponding sidebar item highlights with a smooth full-capsule (`CircleShape`) soft tonal pill (`secondaryContainer`), matching `"Open..."` in the reference screenshot.
2. **Compressing the Sidebar to Icon-Only Rail**:
   - Clicking the top-left sidebar toggle icon compresses the sidebar from full width (`220.dp` default) into a compact `56.dp` **Icon-Only Rail** with animated width transition. Every item remains clickable (with tooltip/content description and active tonal pill indicator), and clicking the toggle again expands it back to full labels.
3. **Switching & Adding Tabs**:
   - Tabs sit in the top chrome strip directly above the rounded workspace sheet. The active tab stands out immediately as a bold `primary` capsule pill with an inline `×` button; inactive tabs are lightweight and separated by subtle vertical tick dividers; the circular `+` button opens a new tab.
4. **Adjusting UI Button & Chrome Scale in Settings**:
   - Opening **Settings → Appearance** reveals the **UI Element Scale (`85%` – `130%`)** slider. Moving the slider immediately scales tab height, sidebar row height, command bar chips, address bar pill height, and icon sizes across the app.

### Visual Identity & Theme
- **Aesthetic Direction**: Material 3 Expressive Tonal Workspace (inspired by Google Workspace / Material You tablet shells).
- **Color Palette & Surface Hierarchy**:
  - **Outer Chrome Backdrop (`Sidebar + Tab Strip`)**: `MaterialTheme.colorScheme.surfaceContainer` (in Material UI Light mode: soft cool lavender-tint `#F0EDF6`; in Dark mode: deep slate `#161B26`; in Dynamic Color mode: system M3 `surfaceContainer`).
  - **Inner Rounded Workspace Sheet (`Main Working Area`)**: `MaterialTheme.colorScheme.surface` (`#FCF8FF` / `#FFFFFF` in Light mode, `#0F141C` in Dark mode) clipped to a smooth `26.dp` circular corner radius (`RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp, bottomStart = 20.dp, bottomEnd = 20.dp)`).
  - **Active Tab Pill**: `MaterialTheme.colorScheme.primary` container with `onPrimary` text & icon (`CircleShape`).
  - **New Tab `+` Button**: `MaterialTheme.colorScheme.tertiaryContainer` or `secondaryContainer` circular button (`CircleShape`).
  - **Active Sidebar Item Pill**: `MaterialTheme.colorScheme.secondaryContainer` container with `onSecondaryContainer` text & icon (`CircleShape`).
- **Component Sizing Across UI Scale (`85%` → `100% Default Compact` → `130% Large`)**:
  - **Tab Strip Height**: `34.dp` (`85%`) → `38.dp` (`100%`) → `48.dp` (`130%`)
  - **Tab Capsule Pill Height**: `28.dp` (`85%`) → `32.dp` (`100%`) → `40.dp` (`130%`)
  - **Sidebar Item Pill Height**: `34.dp` (`85%`) → `38.dp` (`100%`) → `48.dp` (`130%`)
  - **TopBar / Address Bar Height**: `44.dp` (`85%`) → `48.dp` (`100%`) → `58.dp` (`130%`)
  - **Command Bar Chip Height**: `28.dp` (`85%`) → `32.dp` (`100%`) → `40.dp` (`130%`)

---

## 3. Key Product Decisions & Trade-Offs

- **Decision 1: Invert Chrome vs. Workspace Surface Hierarchy**
  - *Chosen Approach*: Place the sidebar and tab bar on a unified `surfaceContainer` backdrop and wrap the main working area (toolbar + content canvas) inside a smooth rounded `surface` sheet (`26.dp` top corners).
  - *Why*: In the reference screenshot, the smooth circular curve where the sidebar and tab bar meet the main canvas is the single most distinctive visual cue of a modern Material 3 tablet/desktop app.
  - *Alternatives Considered*: Keeping the sidebar inside a separate boxed card—rejected because it creates double borders and prevents the seamless outer-chrome-to-inner-canvas curve.
- **Decision 2: Compressible Icon-Only Rail Mode vs. Complete Sidebar Hiding**
  - *Chosen Approach*: Add a **Compress to Icon Rail** toggle button in the sidebar header that collapses the sidebar to a `56.dp` icon-only vertical rail on tablet/desktop, while still allowing full hide via the main toolbar menu button if desired.
  - *Why*: Gives users instant 1-tap navigation to Drives, Bookmarks, My Suite, Hosting, and Settings using only `56.dp` of width—preserving over 95% of the screen for the working area.
- **Decision 3: Continuous `uiScaleFactor` (`0.85f..1.30f`) via CompositionLocal**
  - *Chosen Approach*: Persist `uiScalePercent` (`85..130`, default `100`) in `SettingsManager` and expose a reactive `LocalUiScale` in `FileExplorerTheme`.
  - *Why*: Allows every chrome component (tabs, sidebar pills, command buttons, studio headers, settings nav) to scale smoothly and proportionally without layout glitches or hardcoded overrides.

---

## 4. Technical Architecture & Data Strategy *(Technical Reference)*

### Architecture & Component Diagram

```
┌──────────────────────────────────────────────────────────────────────────────────┐
│ Outer Tonal Chrome Backdrop (MaterialTheme.colorScheme.surfaceContainer)         │
│                                                                                  │
│  ┌─────────────────────┬──────────────────────────────────────────────────────┐  │
│  │ Full-Height Sidebar │ Capsule Tab Strip (TabBar)                           │  │
│  │ (Expanded 220dp OR  │  [ (● Active Tab Pill ×) ] | [ Inactive ] | [ + ]    │  │
│  │  Compressed 56dp    ├──────────────────────────────────────────────────────┤  │
│  │  Icon-Only Rail)    │ Smooth Circular-Cornered Workspace Sheet (26.dp)     │  │
│  │                     │ (MaterialTheme.colorScheme.surface)                  │  │
│  │  [◧ Compress/Expand]│  ┌────────────────────────────────────────────────┐  │  │
│  │                     │  │ Compact TopBar / CommandBar OR Studio Header   │  │  │
│  │  (● Active Pill   ) │  ├────────────────────────────────────────────────┤  │  │
│  │    Inactive Item    │  │                                                │  │  │
│  │    Inactive Item    │  │   Main Working Canvas                          │  │  │
│  │  ─────────────────  │  │   • File Manager Views (Details/Grid/Gallery)  │  │  │
│  │  Storage & Suite    │  │   • My Suite / Studio Homepages / Converter    │  │  │
│  │    Internal Storage │  │   • Active Studio Editors & File Viewers       │  │  │
│  │    My Suite         │  │   • Hosting Hub & External FTP                 │  │  │
│  │    Hosting          │  │                                                │  │  │
│  │                     │  │                                                │  │  │
│  │  ⚙ Settings   ☀/☾   │  └────────────────────────────────────────────────┘  │  │
│  └─────────────────────┴──────────────────────────────────────────────────────┘  │
└──────────────────────────────────────────────────────────────────────────────────┘
                                        ▲
                                        │
        ┌───────────────────────────────┴───────────────────────────────┐
        │ SettingsManager.uiScalePercent (85%..130%) -> LocalUiScale    │
        │ Dynamically scales heights, paddings, pill radii & icon sizes │
        └───────────────────────────────────────────────────────────────┘
```

### Data Model & State
- **`SettingsManager` Additions**:
  - `uiScalePercent: State<Int>` (`85..130`, default `100`), persisted under `KEY_UI_SCALE_PERCENT` with `setUiScalePercent(context, percent)`.
  - `isSidebarCompressedToRail: State<Boolean>` (default `false`), persisted under `KEY_SIDEBAR_COMPRESSED_RAIL` with `toggleSidebarCompressedToRail(context)`.
- **`LocalUiScale` Dimension Helpers (`Theme.kt`)**:
  - `LocalUiScale` (`compositionLocalOf { 1.0f }`) provided by `FileExplorerTheme`.
  - Helper extension `Dp.scaled(scale: Float): Dp` so components cleanly compute scaled heights (`34.dp.scaled(uiScale)`), icon sizes, and paddings.
- **Active Sidebar Selection Matcher (`NavigationPane.kt`)**:
  - Helper `isSectionSelected(appState, section, path, uri)` that accurately checks `appState.libraryItem`, `appState.currentPath`, `appState.currentSafUri`, and `appState.currentNetworkConnectionId` so the active location always displays its `CircleShape` tonal pill indicator in both Expanded and Compressed Icon-Rail modes.

### Interactive Component & State Mapping
1. **Sidebar Compress / Expand Toggle**:
   - Clicking the top-left collapse/compress icon in `NavigationPane` toggles `SettingsManager.isSidebarCompressedToRail`.
   - When `isSidebarCompressedToRail == true`, `FileExplorer.kt` animates the sidebar width to `56.dp.scaled(uiScale)` and `NavigationPane` renders centered icon-only pills (`40.dp.scaled(uiScale)`) with `CircleShape` active indicators and a pinned bottom Settings icon button.
2. **Smooth Rounded Workspace Container Across All Pages**:
   - In `FileExplorer.kt`, the outer root container uses `MaterialTheme.colorScheme.surfaceContainer`.
   - On Tablet/Desktop (`screenSize != ScreenSize.SMALL`), the sidebar sits on the left from top to bottom on the `surfaceContainer` backdrop, while the right column holds the `TabBar` on top and wraps the entire active page (`TopBar` + `CommandBar` + `FileContent`, or `VibeAreaScreen`, `MiniAppLandingScreen`, `FileConverterScreen`, `EditorContainer`, `ViewOnlyFileViewer`, `FtpServerSettingsPanel`, `ExternalFtpViewerPanel`) inside a clipped `Surface(shape = RoundedCornerShape(topStart = 26.dp, topEnd = 16.dp, bottomStart = 20.dp, bottomEnd = 16.dp), color = MaterialTheme.colorScheme.surface)` with `padding(end = 8.dp, bottom = 8.dp)` so the smooth circular border is always visible.
   - In `SettingsActivity.kt`, the master-detail split view adopts the exact same outer `surfaceContainer` left category rail and smooth `26.dp` rounded `surface` right detail sheet, plus the new **UI Element Scale (`85%`–`130%`)** slider in the **Appearance** section.
