# Complete App-Wide Material 3 UI Redesign Plan (1:1 Sizing Parity & File-by-File Editing List)

A complete, app-wide **Pure Material 3 (`androidx.compose.material3.*`) Tonal Flat** UI redesign of **Explorer** — covering every **File Manager** screen (`TabBar`, `TopBar`, `CommandBar`, `NavigationPane`, `FileContent`, `FileView`, `DetailsHeader`, `DetailsPane`, `DetailsBar`, `ViewAreaWindow`, `ContextMenus`, `ExternalFtpViewerPanel`), **My Suite**, **Studio Homepages**, **File Converter**, all **4 Studio Editors**, all **File Viewers**, **Hosting Hub**, and **Settings & Dialogs**.

---

## User Review & Core Design Mandates

> [!IMPORTANT]
> Every replacement in this plan obeys four strict mandates:
> 1. **Material-Only Design Elements (`androidx.compose.material3.*`)**: Every button, bar, chip, card, input field, menu, and dialog is built exclusively from official Material 3 Compose components (`Surface`, `Card`, `FilledTonalButton`, `FilledTonalIconButton`, `IconButton`, `AssistChip`, `FilterChip`, `NavigationDrawerItem`, `SingleChoiceSegmentedButtonRow`, `SegmentedButton`, `TextField`, `LinearProgressIndicator`, `Slider`, `DropdownMenu`, `DropdownMenuItem`, `AlertDialog`, `ListItem`).
> 2. **Strict 1:1 Physical Sizing Parity**: Every new Material 3 element keeps the **exact physical dimensions (`height`, `width`, `iconSize`, `padding`, `slotWidth`)** of the existing element being replaced so ergonomics, screen density, multi-pane splits, and mouse/touch targets never shift or bloat.
> 3. **100% Feature Preservation**: Zero removed buttons, zero removed shortcuts, zero removed gestures, and zero removed view modes. Every File Manager feature receives a clean Material 3 tonal avatar.
> 4. **Minimalist UI Copy (Zero Sub-Headings)**: No descriptive sub-heading lines under headings or buttons; all descriptions stay in **Settings → Help Guide** (`HelpDocumentationSection.kt`).

---

## 1. Strict Material 3 Element & 1:1 Sizing Equivalence Table

Every UI element across the app is mapped below with its **current size**, **visual defect**, and **exact-sized Material 3 replacement**:

| UI Region / Element | Current Component & Defect | Preserved Exact Dimensions | Pure Material 3 Replacement (`androidx.compose.material3`) |
| :--- | :--- | :--- | :--- |
| **Tab Bar Container** (`TabBar.kt`) | `Surface` with `drawBehind` top `3.dp` indicator bar & squared top tabs | Bar height: `40.dp`<br>Slot width: `150.dp..220.dp`<br>Add button slot: `40.dp` | M3 `Surface(color = surfaceContainer)` (`40.dp` height) with borderless M3 tonal pill tabs (`height = 34.dp`, `RoundedCornerShape(10.dp)`) |
| **Tab Item & Add Tab Button** (`TabBar.kt`) | Custom `Box` with `drawBehind` top line; `IconButton` | Tab height: `34.dp`<br>Tab icon: `14.dp`, Text: `13.sp`<br>Close button: `16.dp`<br>Add `+` button: `36.dp` (icon `20.dp`) | M3 `Surface` tab pill (`secondaryContainer` active / `surfaceContainerLow` inactive, `14.dp` contextual icon, `13.sp` `labelLarge`, `16.dp` close icon) + `36.dp` M3 `FilledTonalIconButton` for `+` |
| **Top Navigation Bar** (`TopBar.kt`) | `Surface` with `drawBehind` `1.dp` bottom line | Bar height: `56.dp`<br>Horizontal padding: `8.dp` | Borderless M3 `Surface(color = surfaceContainer)` (`height = 56.dp`, zero `drawBehind` border) |
| **TopBar Nav Buttons** (`TopBar.kt`) | Raw `IconButton`s | Back/Forward: `32.dp` (icon `20.dp`)<br>History arrow: `24.dp` (icon `16.dp`)<br>Up / Refresh / Menu: `36.dp` (icon `20.dp`) | M3 `IconButton` & `FilledTonalIconButton` preserving exact `32.dp`, `24.dp`, and `36.dp` sizes (`20.dp` / `16.dp` icons) |
| **TopBar Address & Search Pill** (`TopBar.kt`) | `Surface` with `BorderStroke(1.dp, primary.copy(0.35f))` and plain path string | Height: `40.dp`<br>Shape: `RoundedCornerShape(20.dp)`<br>Weight: `1f` | Borderless M3 `Surface(color = surfaceContainerHigh, shape = RoundedCornerShape(20.dp))` (`height = 40.dp`, `border = null`) holding clickable M3 tonal breadcrumb segment pills (`height = 28.dp`, `RoundedCornerShape(14.dp)`) or inline `BasicTextField` when editing |
| **TopBar Right Action Buttons** (`TopBar.kt`) | `IconButton`s for Search, 3D Wall, View Mode | Button size: `36.dp`<br>Icon size: `20.dp`<br>Dropdown width: `250.dp` | M3 `FilledTonalIconButton` (when active) / `IconButton` (`size = 36.dp`, icon `20.dp`) + M3 `DropdownMenu` (`width = 250.dp`, `RoundedCornerShape(16.dp)`, `surfaceContainerHigh`) |
| **Command Bar & Action Chips** (`CommandBar.kt`) | `Surface` with `drawBehind` bottom border + `InputChip(selected = false)` drawing a `1.dp` outline box around every button | Row height: `48.dp`<br>Padding: `horizontal = 12.dp, vertical = 4.dp`<br>Spacing: `8.dp`<br>Chip height: `32.dp`, Icon: `18.dp` | Borderless M3 `Surface(color = surfaceContainer)` (`height = 48.dp`) + borderless M3 `AssistChip` / `FilterChip` (`height = 32.dp`, `RoundedCornerShape(10.dp)`, `border = null`, `18.dp` icon; `primaryContainer` for `New`, `surfaceContainerHigh` for normal commands, `secondaryContainer` for active toggles, `errorContainer` for `Delete`) |
| **Navigation Drawer & Items** (`NavigationPane.kt`) | `PermanentDrawerSheet` with heavy `HorizontalDivider`s and missing icons (`icon = null` on My Suite & Add FTP) | Pane width: `200.dp..300.dp`<br>Top utility buttons: `36.dp`<br>Drawer item height: `44.dp` (`40.dp` drag slot)<br>Shape: `RoundedCornerShape(16.dp)` | M3 `PermanentDrawerSheet` / `ModalDrawerSheet` (`surfaceContainerLow`, `RoundedCornerShape(16.dp)`), `44.dp` M3 `NavigationDrawerItem`s with `18.dp–20.dp` icons on **all** items (`Icons.Default.AutoAwesome` for My Suite, `Icons.Default.Dns` for Add FTP), M3 `LinearProgressIndicator` (`height = 6.dp`, `StrokeCap.Round`) inside a tonal M3 `Card` (`surfaceContainer`) for storage volumes, zero `HorizontalDivider`s |
| **Details Table Header** (`DetailsHeader.kt`) | Flat row with vertical `1.dp` `background(outlineVariant)` divider bars | Padding: `horizontal = 10.dp, vertical = 10.dp`<br>Leading icon spacer: `34.dp`<br>Resize handle height: `22.dp`<br>Sort arrow: `16.dp` | M3 `Surface(color = surfaceContainerLow, shape = RoundedCornerShape(10.dp))` keeping exact `10.dp` padding, `34.dp` spacer, `16.dp` sort arrow, and subtle `22.dp` M3 tonal column resize handles |
| **File Rows & Tiles** (`FileView.kt`, `FileContent.kt`) | `FileDetailsView` & `FileContentView` put a full-width `HorizontalDivider()` under every row; `FileGalleryView` uses harsh `Color.Black.copy(0.55f)` | Details row: `padding(10.dp, 8.dp)`, `24.dp` icon<br>Content row: M3 `ListItem`, `40.dp` icon<br>Grid cell: `padding(6.dp)`, `aspectRatio(1.18f)`, icon `(gridItemSize * 0.56f).dp`<br>Gallery cell: `aspectRatio(1f)`, icon `(gridItemSize * 0.65f).dp` | Pure M3 tonal row/card states (`RoundedCornerShape(8.dp..10.dp)`, `secondaryContainer` when selected, `surfaceContainerLow` when hovered, transparent default) with **zero `HorizontalDivider` lines**; Gallery bottom label uses M3 `Surface(color = surfaceContainerHighest.copy(alpha = 0.88f))` |
| **Details Side Pane & Bottom Bar** (`Details.kt`) | Raw `24.sp`/`18.sp`/`14.sp` text blocks and top `HorizontalDivider()` | Side pane width: `200.dp..300.dp`, preview `aspectRatio(1f)` (`100.dp` icon), `16.dp` padding<br>Bottom bar height: `80.dp`, thumb `max = 180.dp` (`50.dp` icon) | M3 `Surface(color = surfaceContainerLow, shape = RoundedCornerShape(16.dp))` with M3 `titleMedium` title, M3 `AssistChip` type badge (`height = 28.dp`), and M3 tonal `Card(color = surfaceContainer, shape = RoundedCornerShape(10.dp))` metadata rows; borderless `80.dp` M3 tonal `DetailsBar` |
| **View Area Split Toolbar & Status Bar** (`ViewAreaWindow.kt`) | Hardcoded dark hex colors (`#1E1E1E`, `#121212`, `#181818`, `#00E676`) that break Material Light/Material UI themes | Top bar height: `40.dp`<br>Action buttons: `36.dp` (icon `18.dp`)<br>Bottom status bar: `28.dp` | M3 `Surface(color = surfaceContainerLow)` (`40.dp` top bar & `28.dp` bottom status bar) + `36.dp` M3 `IconButton` / `FilledTonalIconButton` using `MaterialTheme.colorScheme` tokens |
| **Context Menus** (`ContextMenus.kt`) | Default boxy menu with full-width `HorizontalDivider()` lines | Menu item height: `40.dp–48.dp`<br>Leading icon: `20.dp`<br>Shortcut icon: `12.dp` | M3 `DropdownMenu(shape = RoundedCornerShape(16.dp), containerColor = surfaceContainerHigh)` with M3 tonal shortcut pill badges (`surfaceContainerHighest`, `labelSmall`) and `0.5.dp` `outlineVariant.copy(0.35f)` section dividers |
| **FTP Client & Server Panels** (`ExternalFtpViewerPanel.kt`, `FtpServerSettingsPanel.kt`) | `OutlinedCard` and `OutlinedTextField` wireframe boxes | Header height: `48.dp–50.dp` (`36.dp` pin button)<br>Max form width: `860.dp`<br>Card radius: `14.dp`, Input radius: `12.dp` | Borderless M3 `Card(color = surfaceContainerLow, shape = RoundedCornerShape(14.dp))` + borderless filled tonal M3 `TextField` (`surfaceContainerHigh`, `RoundedCornerShape(12.dp)`, transparent indicator lines) + M3 `FilledTonalButton` / `Button` |
| **Settings & Dialogs** (`SettingsActivity.kt`, `ui/dialogs/*`) | `PixelCategoryCard` with `BorderStroke(1.dp)`, internal `HorizontalDivider`s, `OutlinedButton`, `OutlinedTextField` | TopAppBar help button: `34.dp`<br>Help `?` icon button: `28.dp`<br>APK icon box: `54.dp`, Info icon box: `46.dp` | Borderless M3 `Card(color = surfaceContainerLow, shape = RoundedCornerShape(20.dp))` wrapping grouped M3 `Surface(color = surfaceContainer, shape = RoundedCornerShape(12.dp))` setting rows (`2.dp` vertical gap, zero dividers); M3 `FilledTonalButton` replacing `OutlinedButton`; borderless M3 `TextField` replacing `OutlinedTextField` |

---

## 2. Page-by-Page Material 3 Tonal Design Blueprint

```
+-----------------------------------------------------------------------------------+
| [TabBar 40dp: surfaceContainer | M3 Tonal Pill Tabs (34dp) + 36dp Tonal '+' Btn ] |
+-----------------------------------------------------------------------------------+
| [TopBar 56dp: 32dp Nav | 40dp Tonal Breadcrumb Pill (surfaceContainerHigh) | 36dp]|
+-----------------------------------------------------------------------------------+
| [CommandBar 48dp: Borderless 32dp M3 Tonal AssistChip / FilterChip Actions      ] |
+--------------------+-----------------------------------------+--------------------+
| NavigationPane     | FileContent Canvas                      | DetailsPane        |
| (200..300dp)       | (surfaceContainerLowest, 16dp radius)   | (200..300dp)       |
| surfaceContainerLow| - DetailsHeader (surfaceContainerLow)   | surfaceContainerLow|
| - 44dp M3 Drawer   | - Borderless M3 File Rows & Grid Cards  | - 1:1 Preview Card |
|   Items w/ Icons   | - SecondaryContainer Selection Pill     | - M3 Tonal Metadata|
| - M3 Tonal Storage | - ViewAreaWindow (40dp M3 Tonal Bar)    |   Cards            |
|   Progress Cards   |                                         |                    |
+--------------------+-----------------------------------------+--------------------+
| [DetailsBar 80dp (when bottom bar mode enabled): Borderless surfaceContainerLow ] |
+-----------------------------------------------------------------------------------+
```

### A. File Manager Pages (Complete Material 3 Tonal Avatar, 100% Features Retained)
1. **Dynamic Multi-Tab Strip (`TabBar.kt` — `40.dp` height)**:
   - Replaces the top `3.dp` line indicator with pure Material 3 tonal pill tabs (`34.dp` height, `150.dp..220.dp` slot width, `RoundedCornerShape(10.dp)`).
   - Active tab uses `MaterialTheme.colorScheme.secondaryContainer` (or `surfaceContainerLowest` seamlessly merged with canvas); inactive tabs use `surfaceContainerLow`.
   - Every tab displays a contextual `14.dp` Material 3 icon (`Folder`, `FolderZip`, `Public` for Network/FTP, `AutoAwesome` for My Suite, `Storage` for Drives, `Collections` for Gallery, `Delete` for Recycle Bin, `History` for Recent).
   - Preserves drag-to-reorder, middle-click close, right-click tab context menu (`New tab`, `Duplicate tab`, `Close tab`, `Close other tabs`, `Close tabs to the right`), and the `36.dp` `+` button (`FilledTonalIconButton`).
2. **Top Navigation & Breadcrumb Address Bar (`TopBar.kt` — `56.dp` height)**:
   - Removes the `1.dp` `drawBehind` bottom border and removes the `1.dp` `BorderStroke` around the `40.dp` address pill.
   - Inside the `40.dp` `surfaceContainerHigh` pill (`RoundedCornerShape(20.dp)`), renders interactive Material 3 breadcrumb segment pills (`height = 28.dp`, `RoundedCornerShape(14.dp)`, separated by `14.dp` `ChevronRight` icons) when not editing. Clicking a segment navigates directly to that parent folder; clicking empty space or the path icon switches to the existing raw path `BasicTextField` editor with full keyboard focus.
   - Keeps exact `32.dp` Back/Forward buttons, `24.dp` History dropdown button, and `36.dp` Up, Refresh, Search, 3D Media Wall, and View Mode buttons.
3. **Contextual Command Bar (`CommandBar.kt` — `48.dp` height)**:
   - Removes the `1.dp` bottom divider and replaces bordered `InputChip`s with borderless Material 3 tonal chips (`height = 32.dp`, `RoundedCornerShape(10.dp)`, `border = null`, `18.dp` icons).
   - `+ New` uses `primaryContainer` (`onPrimaryContainer`); contextual selection actions (`Cut`, `Copy`, `Paste`, `Rename`, `Share`, `Compress`, `Extract`, `Properties`, `Restore`, `Empty`) use `surfaceContainerHigh`; active view toggles (`Details Pane`, `Details Bar`, `View Area`, `Select Mode`) use `secondaryContainer`; `Delete` uses `errorContainer` (`onErrorContainer`).
   - Preserves all dropdown menus (`New Folder/File`, `Sort By`, `Group By`, `View Modes`, `Trash Options`) styled as `surfaceContainerHigh` `RoundedCornerShape(16.dp)` Material 3 menus.
4. **Navigation Drawer (`NavigationPane.kt` — `200.dp..300.dp` width)**:
   - Keeps `44.dp` `NavigationDrawerItem` height and `36.dp` top utility buttons (Theme Mode switcher, Material UI toggle, Collapse button).
   - Restores icons to **My Suite** (`Icons.Default.AutoAwesome`) and **Add FTP Server** (`Icons.Default.Dns`).
   - Removes all `HorizontalDivider` lines between sections; uses clean `12.dp` section spacing and `labelMedium` (`primary`) section headers.
   - Wraps each storage drive item in a tonal Material 3 `Card` (`surfaceContainer`, `RoundedCornerShape(14.dp)`) with a `6.dp` rounded `LinearProgressIndicator`.
5. **File Canvas, Table Header & All 5 View Modes (`FileContent.kt`, `FileView.kt`, `DetailsHeader.kt`)**:
   - **Details Header (`DetailsHeader.kt`)**: Wrapped in a `surfaceContainerLow` Material 3 `Surface` (`RoundedCornerShape(10.dp)`) keeping exact `10.dp` padding, `34.dp` icon column spacer, `16.dp` sort arrow, and `22.dp` resize handles.
   - **Details Rows (`FileDetailsView`) & Content List Rows (`FileContentView`)**: Removes the per-row `HorizontalDivider()`. Uses borderless M3 tonal row surfaces (`RoundedCornerShape(8.dp)`, `secondaryContainer` when selected, `surfaceContainerLow` on hover/even rows) keeping the exact `24.dp` (Details) and `40.dp` (Content) leading icons.
   - **Grid & Gallery Cards (`FileGridView`, `FileGalleryView`)**: Keeps exact `1.18f` and `1.0f` aspect ratios and `(gridItemSize * 0.56f/0.65f).dp` icon scaling. Replaces the harsh black Gallery label strip with a Material 3 tonal surface pill (`surfaceContainerHighest.copy(alpha = 0.88f)`).
   - **Group Headers (`GroupHeaderRow`)**: Replaces the full-width `HorizontalDivider()` with a borderless M3 tonal header chip (`surfaceContainerLow`, `RoundedCornerShape(8.dp)`).
   - Preserves rubber-band marquee selection, pinch-to-zoom, fast scrollbar (`16.dp` touch target, `6.dp` M3 tonal thumb), drag-and-drop, and inline rename.
6. **Details Side Pane, Details Bottom Bar & View Area Split Window (`Details.kt`, `ViewAreaWindow.kt`)**:
   - **DetailsPane (`200.dp..300.dp`)**: Keeps `1:1` top preview card (`100.dp` icon) and wraps file attributes (Type, Location, Size, Modified, Dimensions/Duration, Checksums) in borderless Material 3 tonal cards (`surfaceContainer`, `RoundedCornerShape(10.dp)`).
   - **DetailsBar (`80.dp` height)**: Removes the top `HorizontalDivider()` in `FileExplorer.kt` and renders a clean `80.dp` `surfaceContainerLow` bar with M3 tonal metadata pills.
   - **ViewAreaWindow (`40.dp` top bar, `28.dp` bottom bar)**: Replaces hardcoded `#1E1E1E` / `#121212` / `#181818` colors with Material 3 `surfaceContainerLow` and `surfaceContainerLowest` so split-screen live previews match Light, Dark, and Dynamic Material 3 themes seamlessly.

### B. My Suite, Studio Homepages, File Converter, Editors & Viewers
- Keeps the borderless Material 3 tonal architecture (`TonalDesktopChrome.kt`) with `48.dp` `SingleRowCommandBar` and `26.dp` `SlimStatusStrip`.
- Replaces all remaining `OutlinedTextField`s in `VibeAreaScreen.kt` (New File dialog), `MiniAppLandingScreen.kt` (Left Template Rail inputs), `FileConverterScreen.kt`, and `ViewOnlyFileViewer.kt` (Metadata Editor dialog) with borderless filled tonal Material 3 `TextField`s (`surfaceContainerHigh`, `RoundedCornerShape(12.dp)`, transparent indicator lines).

### C. Settings Activity & All Dialogs / Bottom Sheets
- **`SettingsActivity.kt`**: Replaces `PixelCategoryCard`'s `1.dp` `BorderStroke` and internal `HorizontalDivider` lines with borderless Material 3 tonal section containers (`surfaceContainerLow` outer card, `surfaceContainer` inner setting rows separated by `2.dp` gaps). Keeps the `34.dp` Help Guide button and `28.dp` `?` deep-link buttons to `HelpDocumentationSection.kt`.
- **Dialogs (`BatchRenameDialog.kt`, `InAppFilePickerDialog.kt`, `FullPageFilePicker.kt`, `ApkInstallerSheet.kt`, `NonEditableFileInfoSheet.kt`, `PopUpActivity.kt`)**: Replaces all `OutlinedButton`s with `FilledTonalButton`s, replaces all `OutlinedTextField`s with borderless tonal `TextField`s (`surfaceContainerHigh`), and removes the multi-line instructional subtitle paragraph in `NonEditableFileInfoSheet.kt`.

---

## 3. Complete File-by-File Editing List

Below is the exhaustive file-by-file editing checklist for the entire project, detailing the exact Material 3 components and preserved dimensions for every file to be edited:

### Phase 1: Core File Manager Chrome (`ui/components/` & `ui/`)

1. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/components/TabBar.kt`**
   - **Components Replaced**: Custom top-bordered `Box` tab (`drawBehind` `3.dp` top line) and plain `IconButton`.
   - **Material 3 Replacement**: M3 `Surface` tonal pill tab (`RoundedCornerShape(10.dp)`, `secondaryContainer` active / `surfaceContainerLow` inactive, zero `drawBehind` stroke) + M3 `FilledTonalIconButton` for the `+` new tab button + M3 contextual tab icon resolver (`Folder`, `FolderZip`, `Public`, `AutoAwesome`, `Storage`, `Collections`, `Delete`, `History`).
   - **Preserved Sizing**: Outer bar `height(40.dp)`, slot width `150.dp..220.dp`, add button width `40.dp` (`size(36.dp)` button, `20.dp` icon), tab item `height(34.dp)`, tab icon `14.dp`, title `13.sp`, close button `16.dp`.

2. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/components/TopBar.kt`**
   - **Components Replaced**: `drawBehind` bottom `1.dp` border line, `BorderStroke(1.dp)` address bar outline, plain path `Text`, and raw `IconButton`s.
   - **Material 3 Replacement**: Borderless M3 `Surface(color = surfaceContainer)` outer bar; borderless M3 `Surface(color = surfaceContainerHigh, shape = RoundedCornerShape(20.dp))` address/search pill containing scrollable M3 tonal breadcrumb segment pills (`height = 28.dp`, `RoundedCornerShape(14.dp)`, `surfaceContainerHighest` active segment) with click-to-edit path fallback; M3 `FilledTonalIconButton` / `IconButton` for navigation and view triggers; M3 `DropdownMenu` (`RoundedCornerShape(16.dp)`, `surfaceContainerHigh`).
   - **Preserved Sizing**: Outer bar `height(56.dp)`, `padding(horizontal = 8.dp)`, Back/Forward buttons `size(32.dp)` (`20.dp` icon), History dropdown trigger `size(24.dp)` (`16.dp` icon), Address/Search pill `height(40.dp)`, right action buttons `size(36.dp)` (`20.dp` icon), View Mode dropdown `width(250.dp)`.

3. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/components/CommandBar.kt`**
   - **Components Replaced**: `drawBehind` bottom `1.dp` border line and `InputChip(selected = false)` (which draws a `1.dp` wireframe border on every command button).
   - **Material 3 Replacement**: Borderless M3 `Surface(color = surfaceContainer)` bar; `CommandButton` upgraded to borderless M3 tonal `AssistChip` / `FilterChip` (`RoundedCornerShape(10.dp)`, `border = null`, tonal container colors: `primaryContainer` for `New`, `surfaceContainerHigh` for standard actions, `secondaryContainer` for active pane toggles, `errorContainer` for `Delete`); M3 `DropdownMenu` (`RoundedCornerShape(16.dp)`, `surfaceContainerHigh`).
   - **Preserved Sizing**: Row `height(48.dp)`, `padding(horizontal = 12.dp, vertical = 4.dp)`, `Arrangement.spacedBy(8.dp)`, chip `height(32.dp)`, leading/trailing icon `size(18.dp)`.

4. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/components/NavigationPane.kt`**
   - **Components Replaced**: Section `HorizontalDivider`s, missing icons (`icon = null` on My Suite and Add FTP Server), and plain storage progress items.
   - **Material 3 Replacement**: M3 `NavigationDrawerItem`s with full M3 icon coverage (`Icons.Default.AutoAwesome` for My Suite, `Icons.Default.Dns` for Add FTP Server), borderless `labelMedium` section headers (`12.dp` spacing, zero `HorizontalDivider`s), and tonal M3 `Card(color = surfaceContainer, shape = RoundedCornerShape(14.dp))` storage drive items with `6.dp` rounded M3 `LinearProgressIndicator`.
   - **Preserved Sizing**: Top utility button row `padding(horizontal = 10.dp, vertical = 4.dp)` with `size(36.dp)` buttons (`18.dp` icons), drawer item `height(44.dp)` (`40.dp` reorder slot), `RoundedCornerShape(16.dp)`.

5. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/FileExplorer.kt`**
   - **Components Replaced**: Full-width `HorizontalDivider()` above `DetailsBar` and any remaining hard hairline separators between panes.
   - **Material 3 Replacement**: Pure tonal surface separation (`surfaceContainer` background with `surfaceContainerLow` side panes and `surfaceContainerLowest` main canvas) and M3 tonal pill drag-resize handles (`4.dp x 28.dp` pill indicator inside the `12.dp` resize hit area).
   - **Preserved Sizing**: `navPaneWidth` (`200.dp..300.dp`), `detailsPaneWidth` (`200.dp..300.dp`), `8.dp` outer workspace padding, `12.dp` split handle touch target.

### Phase 2: File Manager Views, Details, Split Window, Menus & FTP (`ui/` & `ui/components/`)

6. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/components/DetailsHeader.kt`**
   - **Components Replaced**: Raw row with `1.dp` `outlineVariant` vertical bar dividers.
   - **Material 3 Replacement**: M3 `Surface(color = surfaceContainerLow, shape = RoundedCornerShape(10.dp))` header bar with `labelMedium` column titles, `primary` sort indicator arrow, and subtle tonal column resize handles.
   - **Preserved Sizing**: `padding(horizontal = 10.dp, vertical = 10.dp)`, `34.dp` leading icon spacer, `16.dp` sort arrow icon, `22.dp` resize handle height.

7. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/FileView.kt`**
   - **Components Replaced**: Per-row `HorizontalDivider()` in `FileDetailsView` and `FileContentView`; harsh `Color.Black.copy(0.55f)` bottom strip in `FileGalleryView`.
   - **Material 3 Replacement**: Borderless M3 tonal row and card surfaces (`RoundedCornerShape(8.dp..10.dp)`, `secondaryContainer` when selected, `surfaceContainerLow` on hover/alternate rows, zero `HorizontalDivider`s); M3 `Surface(color = surfaceContainerHighest.copy(alpha = 0.88f))` bottom label pill in `FileGalleryView`.
   - **Preserved Sizing**: `FileDetailsView` `padding(horizontal = 10.dp, vertical = 8.dp)` and `24.dp` leading icon; `FileContentView` M3 `ListItem` with `40.dp` leading icon; `FileGridView` `padding(6.dp)` and `aspectRatio(1.18f)` (`(gridItemSize * 0.56f).dp` icon); `FileGalleryView` `aspectRatio(1f)` (`(gridItemSize * 0.65f).dp` icon).

8. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/FileContent.kt`**
   - **Components Replaced**: Full-width `HorizontalDivider()` inside `GroupHeaderRow` and plain empty folder text.
   - **Material 3 Replacement**: Borderless M3 tonal `Surface(color = surfaceContainerLow, shape = RoundedCornerShape(8.dp))` for `GroupHeaderRow` with M3 count badge pill (`surfaceContainerHighest`); M3 tonal empty-state card (`surfaceContainerLow`, `RoundedCornerShape(16.dp)` with `36.dp` folder icon and `titleSmall` label, no sub-heading).
   - **Preserved Sizing**: Canvas `RoundedCornerShape(16.dp)`, `6.dp` grid spacing, `16.dp` fast-scrollbar hit width (`6.dp` thumb width).

9. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/components/Details.kt`**
   - **Components Replaced**: Unstyled `24.sp`/`18.sp`/`14.sp` text stack in `DetailsPane` and unstyled columns in `DetailsBar`.
   - **Material 3 Replacement**: In `DetailsPane`, M3 `Surface(color = surfaceContainer, shape = RoundedCornerShape(12.dp))` `1:1` preview box, `titleMedium` file title, M3 `AssistChip` type badge (`height = 28.dp`), and grouped M3 tonal `Card(color = surfaceContainer, shape = RoundedCornerShape(10.dp))` key-value rows (`labelSmall` key, `bodyMedium` value). In `DetailsBar`, borderless `surfaceContainerLow` `80.dp` bar with tonal metadata cards.
   - **Preserved Sizing**: `DetailsPane` `1:1` preview (`100.dp` icon) and `16.dp` padding; `DetailsBar` `height(80.dp)`, `max = 180.dp` leading thumbnail (`50.dp` icon), `max = 250.dp` metadata columns.

10. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/components/ViewAreaWindow.kt`**
    - **Components Replaced**: Hardcoded dark colors (`Color(0xFF1E1E1E)`, `Color(0xFF121212)`, `Color(0xFF181818)`, `Color(0xFF00E676)`).
    - **Material 3 Replacement**: Theme-adaptive M3 `Surface(color = surfaceContainerLow)` for the `40.dp` header and `28.dp` bottom status bar, `surfaceContainerLowest` for the viewer canvas, and `36.dp` M3 `IconButton` / `FilledTonalIconButton` controls using `MaterialTheme.colorScheme`.
    - **Preserved Sizing**: Top header `height(40.dp)`, control buttons `size(36.dp)` (`18.dp` icons), bottom status bar `height(28.dp)`.

11. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/components/ContextMenus.kt`**
    - **Components Replaced**: Boxy default `DropdownMenu` and full-width `HorizontalDivider()` lines.
    - **Material 3 Replacement**: M3 `DropdownMenu(shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)` with M3 tonal shortcut badge pills (`surfaceContainerHighest`, `labelSmall`) and `0.5.dp` `outlineVariant.copy(alpha = 0.35f)` dividers.
    - **Preserved Sizing**: Standard M3 menu item height, `20.dp` leading icons, `12.dp` shortcut icons.

12. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/components/ExternalFtpViewerPanel.kt`**
    - **Components Replaced**: `OutlinedCard` server cards/form container and `OutlinedTextField` host/port/username/password inputs.
    - **Material 3 Replacement**: Borderless M3 `Card(color = surfaceContainerLow, shape = RoundedCornerShape(14.dp))` containers, borderless filled tonal M3 `TextField` (`surfaceContainerHigh`, `RoundedCornerShape(12.dp)`, transparent indicator lines), M3 `FilledTonalButton` / `Button`, and borderless tonal remote file rows.
    - **Preserved Sizing**: Header `height(50.dp)` (`36.dp` pin button), form `widthIn(max = 860.dp)`, `16.dp` padding, `14.dp` card radius, `12.dp` input radius, `32.dp` delete icon button.

13. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/components/FtpServerSettingsPanel.kt`**
    - **Components Replaced**: Any remaining `OutlinedTextField` or bordered status cards.
    - **Material 3 Replacement**: Borderless M3 tonal `Card(color = surfaceContainerLow, shape = RoundedCornerShape(16.dp))` and borderless filled tonal M3 `TextField` (`surfaceContainerHigh`, `RoundedCornerShape(12.dp)`).
    - **Preserved Sizing**: `48.dp` `SingleRowCommandBar`, `max = 680.dp` card width, `16.dp` padding.

### Phase 3: My Suite, Studio Homepages, File Converter, Editors & Viewers (`ui/components/`, `ui/converter/`, `ui/editor/`, `ui/preview/`)

14. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/components/VibeAreaScreen.kt`**
    - **Components Replaced**: `OutlinedTextField` inside the New File creation dialog.
    - **Material 3 Replacement**: Borderless filled tonal M3 `TextField` (`surfaceContainerHigh`, `RoundedCornerShape(12.dp)`, transparent indicator) inside an M3 `AlertDialog(containerColor = surfaceContainerHigh, shape = RoundedCornerShape(20.dp))`.
    - **Preserved Sizing**: `48.dp` command bar, `92.dp` Studio Bento cards, `44.dp` recent file rows, `84.dp` recent grid preview boxes.

15. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/components/MiniAppLandingScreen.kt`**
    - **Components Replaced**: `OutlinedTextField`s in the Left Template Rail (New File Name, Folder/File converters).
    - **Material 3 Replacement**: Borderless filled tonal M3 `TextField` (`surfaceContainerHigh`, `RoundedCornerShape(10.dp)`, transparent indicator).
    - **Preserved Sizing**: `48.dp` top command bar, `268.dp` Left Template Rail width, `44.dp` file table rows, `82.dp` grid preview boxes.

16. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/converter/FileConverterScreen.kt` & `/app/src/main/java/com/troikoss/continuum_explorer/ui/converter/ConverterDesktopPanes.kt`**
    - **Components Replaced**: Any remaining `OutlinedTextField` or bordered cards in converter parameter forms.
    - **Material 3 Replacement**: Borderless filled tonal M3 `TextField` (`surfaceContainerHigh`, `RoundedCornerShape(12.dp)`) and M3 tonal `Card`s (`surfaceContainerLow`).
    - **Preserved Sizing**: `48.dp` top command bar, `26.dp` bottom status strip, 2-pane desktop split proportions (`0.42f` / `0.58f`).

17. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/components/ViewOnlyFileViewer.kt`**
    - **Components Replaced**: `OutlinedTextField`s inside `MetadataEditorDialog` (Title, Artist, Album, Year).
    - **Material 3 Replacement**: Borderless filled tonal M3 `TextField` (`surfaceContainerHigh`, `RoundedCornerShape(12.dp)`, transparent indicator) inside M3 `AlertDialog(containerColor = surfaceContainerHigh, shape = RoundedCornerShape(20.dp))`.
    - **Preserved Sizing**: `48.dp` `SingleRowCommandBar`, `26.dp` `SlimStatusStrip`, `34.dp` pill buttons.

### Phase 4: Settings Activity & All Dialogs / Pickers (`ui/activities/` & `ui/dialogs/`)

18. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/activities/SettingsActivity.kt`**
    - **Components Replaced**: `PixelCategoryCard` `BorderStroke(1.dp, outlineVariant)` and internal `HorizontalDivider` lines; `BorderStroke` on Window Mode cards; `OutlinedTextField` / `OutlinedButton` in password/shortcut dialogs.
    - **Material 3 Replacement**: Borderless M3 `Card(color = surfaceContainerLow, shape = RoundedCornerShape(20.dp))` category containers holding tonal M3 `Surface(color = surfaceContainer, shape = RoundedCornerShape(12.dp))` setting item rows (`2.dp` vertical spacing, zero dividers); tonal `secondaryContainer` selection state on Window Mode cards; borderless tonal M3 `TextField` and `FilledTonalButton` in dialogs.
    - **Preserved Sizing**: `TopAppBar` height, `34.dp` Help Guide button, `28.dp` `?` help icon buttons, Master-Detail desktop rail (`280.dp` rail on `screenWidthDp >= 600`), `16.dp` card padding.

19. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/dialogs/BatchRenameDialog.kt`**
    - **Components Replaced**: `OutlinedTextField`s (Prefix, Counter digits, Start index, Custom pattern) and `OutlinedButton`.
    - **Material 3 Replacement**: Borderless filled tonal M3 `TextField` (`surfaceContainerHigh`, `RoundedCornerShape(12.dp)`, transparent indicator) and M3 `FilledTonalButton` inside M3 `AlertDialog(containerColor = surfaceContainerHigh, shape = RoundedCornerShape(20.dp))`.
    - **Preserved Sizing**: `8.dp..10.dp` vertical spacing, `weight(1f)` side-by-side number fields.

20. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/dialogs/InAppFilePickerDialog.kt` & `/app/src/main/java/com/troikoss/continuum_explorer/ui/dialogs/FullPageFilePicker.kt`**
    - **Components Replaced**: `OutlinedCard`, `OutlinedTextField`, `OutlinedButton`, and per-row `HorizontalDivider`s.
    - **Material 3 Replacement**: Borderless M3 `Card(color = surfaceContainerLow, shape = RoundedCornerShape(14.dp))`, borderless tonal M3 `TextField` (`surfaceContainerHigh`, `RoundedCornerShape(12.dp)`), M3 `FilledTonalButton`, and borderless tonal file rows (`RoundedCornerShape(10.dp)`).
    - **Preserved Sizing**: Dialog max height/width constraints, row heights (`44.dp`), icon sizes (`22.dp–24.dp`).

21. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/dialogs/ApkInstallerSheet.kt`**
    - **Components Replaced**: `OutlinedButton` ("Cancel" / "Done") and `HorizontalDivider()`.
    - **Material 3 Replacement**: M3 `FilledTonalButton` (`RoundedCornerShape(12.dp)`) and tonal M3 `Surface(color = surfaceContainer, shape = RoundedCornerShape(14.dp))` info card with zero divider lines.
    - **Preserved Sizing**: `54.dp` APK icon container (`RoundedCornerShape(14.dp)`), `22.dp` outer padding, `10.dp` button spacing.

22. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/dialogs/NonEditableFileInfoSheet.kt`**
    - **Components Replaced**: Multi-line descriptive sub-heading paragraph ("This file format cannot be directly edited...") and `OutlinedButton`s ("Share", "Open With", "Close").
    - **Material 3 Replacement**: Minimalist M3 header + metadata card (`surfaceContainer`, `RoundedCornerShape(12.dp)`) with the multi-line instructional subtitle removed (per minimalist UI rule), and M3 `FilledTonalButton`s (`RoundedCornerShape(10.dp)`).
    - **Preserved Sizing**: `46.dp` file icon badge (`RoundedCornerShape(12.dp)`), `20.dp` dialog padding, `8.dp` action button row spacing.

23. **`/app/src/main/java/com/troikoss/continuum_explorer/ui/activities/PopUpActivity.kt`**
    - **Components Replaced**: Any remaining `OutlinedTextField`, `OutlinedButton`, or `HorizontalDivider` in popup archive/copy/move dialogs.
    - **Material 3 Replacement**: Borderless tonal M3 `TextField` (`surfaceContainerHigh`, `RoundedCornerShape(12.dp)`), M3 `FilledTonalButton`, M3 `LinearProgressIndicator` (`StrokeCap.Round`), and `surfaceContainerHigh` dialog surfaces.
    - **Preserved Sizing**: Popup dialog width/padding, button heights, and progress bar dimensions.

---

## 4. Verification & Build Safety Plan
- After user approval of this plan, execute the edits phase-by-phase across the 23 files above.
- Run `compile_applet` to verify zero Kotlin/Compose compilation errors and confirm Light, Dark, Dynamic Color, and custom Typography themes render cleanly across mobile, tablet, and desktop layouts.
