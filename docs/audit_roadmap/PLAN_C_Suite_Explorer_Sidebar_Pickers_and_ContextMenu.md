# Plan C — My Suite Fixes & Expansion, Unified File Picker, Homepage & Sidebar, Context Menu & Cleanup

**Covers:**
- **Report 1 (`01_...`):** §2A (My Suite Critical Bugs), §2B (Suite Completeness & New Studios)
- **Report 3 (`03_...`):** §1A–B (Unified File Picker), §2A–B (Homepage & Unified Sidebar Toggle), §3A–B (Context Menu Bug & Action Matrix), §6 (Suite Feature Ideas — PDF Studio, OCR), §7.1–7.4 (Dependencies, Dead Files, Error Logging, Localization)

---

## C1. My Suite Critical Bug Fixes (R1 §2A)

| File | Current Verified Lines | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/editor/EditorContainer.kt` | **L53, L72–85, L109–126, L134, L173–232** | 1. **>2MB Data-Loss Guard (L72–85, L109):** Add `var isTruncatedReadOnly by remember { mutableStateOf(false) }`; disable Save & show read-only banner when file > safety cap.<br>2. **Off-Main-Thread Atomic Save (L109–126):** Move `saveActiveFile()` into `withContext(Dispatchers.IO)` writing to `file.tmp` then `renameTo(file)` with user-visible error toast on failure.<br>3. **Wire Dead File Tree (L53, L134):** Pass `onToggleFileTree = { showFileTree = !showFileTree }` to `CodeEditorView`, `CsvEditorView`, and `MarkorTextEngine`; default `showFileTree = true` on desktop (`>=840dp`).<br>4. **Fix Routing Order (L173–200):** Match binary formats (`pdf`, images, media) *before* `editorToolId == "csv_editor"` / `"code_studio"` fallback so PDFs/PNGs never open as raw text.<br>5. **Unsaved-Changes Back Guard (L181, L197, L232):** Track `hasUnsavedChanges` and prompt Save / Discard / Cancel before `activeFile = null` (including `BackHandler`). | R1 §2A.1–4, §2A.7 |
| `app/src/main/java/com/troikoss/continuum_explorer/domain/logic/FileOpenPolicyEngine.kt` & `rules/MiniAppRegistry.kt` | `FileOpenPolicyEngine.kt` **L30–85**; `MiniAppRegistry.kt` **L19–105** | Derive `EDITABLE_TEXT_EXTENSIONS` directly from `MiniAppRegistry` so `rst`, `rtf`, `lua`, `dart`, `mdown`, `mkd` never drift out of sync. | R1 §2A.5 |
| `app/src/main/java/com/troikoss/continuum_explorer/viewarea/AdvancedFileEditingFactory.kt` | **L10, L59, L89, L259, L270–325** | Replace `JPEGFactory.createFromImage(doc, signatureBitmap)` (L282) with `LosslessFactory.createFromImage(doc, signatureBitmap)` to preserve transparent PNG signatures; call `pageBitmap.recycle()` in `finally` inside `compressPdfRasterized()` (L308) to prevent OOM; log caught exceptions (L59, L89, L290, L323) with `Log.w`. | R1 §2A.8, R3 §7.3 |

---

## C2. My Suite Completeness & High-Impact Studio Additions (R1 §2B, R3 §6)

| File | Current Verified Lines | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/editor/CodeEditorView.kt` | Full file | Add **Undo/Redo** history stack, **Go-to-Line** dialog, **Auto-indent & bracket pairing**, multi-file tabs wired to `FileTreeNavigation`, and debounced syntax highlighting for large files. | R1 §2B |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/editor/CsvEditorView.kt` & `ui/editor/text/CsvGridEditor.kt` | **688L** + **453L** (duplicate CSV editors) | Consolidate into one canonical **Table Studio**: merge column sorting from `CsvGridEditor.kt`, add **Undo/Redo**, **Delete Column**, basic formulas (`=SUM`, `=AVG`, `=COUNT`), frozen header row, and export to `.xlsx` (via bundled Apache POI) / JSON / Markdown Table; delete duplicate implementation. | R1 §2A.6, §2B |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/editor/photo/ImageStudioCanvasView.kt` & `PhotoStudioInspector.kt` + new `OcrTextExtractor.kt` | **1,326L** & **1,049L** | *(Warmth, Vignette, Straighten, Resize, Undo/Redo already implemented!)* Add **Before/After hold-to-compare**, **Blur / Sharpen**, explicit **EXIF orientation auto-fix** on decode, and 1-tap **Extract Text (OCR)** button using already-bundled `com.google.mlkit:text-recognition:16.0.1` (0 KB APK cost). | R1 §2B, R3 §6 |
| Markdown Studio (`TextStudioEngine` / `MarkorTextEngine`) & `FileConverterScreen.kt` | Existing modules | Markdown: add Auto-save toggle, **Export to PDF / HTML**, side-by-side **Split Live Preview** on `>=840dp`, and local image insertion. File Converter: add batch queue progress with per-file cancel and preset profiles (`WebP 80%`, `Share Compress`). | R1 §2B |
| *New:* `ui/editor/pdf/PdfStudioScreen.kt` & `rules/MiniAppRegistry.kt` | New studio + registry entry | Register **PDF Studio** in `MiniAppRegistry` leveraging bundled `pdfbox-android` + `PdfViewerEngine` + `AdvancedFileEditingFactory`: Merge, Split, Reorder/Rotate/Delete pages, Highlight/Annotate, Transparent PNG Signature, Compress, and PDF↔Images. Optionally add `.xlsx` direct open in Table Studio and light DOCX editing via bundled `apache-poi`. | R1 §2B, R3 §6 |

---

## C3. Unified Material 3 File Picker (R3 §1A–B)

| File | Current Verified Lines | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| *New:* `app/src/main/java/com/troikoss/continuum_explorer/ui/components/picker/MaterialFilePickerCore.kt` | New unified component | Build one responsive Material 3 picker core: Row 1 minimalist header (`Close`, Title, Search toggle, List/Grid toggle, Sort menu); Row 2 scrollable breadcrumbs + quick root chips (`Internal`, `Downloads`, `DCIM`, `Documents`, `Movies`, `Music`, `SD Card`); optional filter chips (`All`/`Folders`/`Videos`/`Audio`/`Images`/`Docs`); List view (`40dp` `RGB_565` thumb + single-line name + clean muted metadata `items • date` or `size • ext • date`) & Grid view (2 cols mobile, 3–4 cols wide); sticky `surfaceContainerHigh` bottom bar (`selected summary + Select All/Clear + 48dp Confirm/Use This Folder CTA`). | R3 §1B |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/components/FullPageFilePicker.kt` & `InAppFilePickerDialog.kt` | **947L** & **824L** (1,771L total, ~80% duplicated) | Refactor both into thin wrappers around `MaterialFilePickerCore` (`Scaffold` full-screen on `<600dp`, M3 `Dialog(maxWidth = 860.dp, maxHeight = 680.dp, RoundedCornerShape(28.dp))` on `>=600dp`), eliminating ~800 lines of duplicated UI code. | R3 §1A, §1B |

---

## C4. Homepage & Unified Sidebar Toggle (R3 §2A–B)

| File | Current Verified Lines | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/components/NavigationPane.kt` | **L333–378** (`ViewSidebar` L333/L357, `ChevronLeft` L371) | Remove BOTH internal `ViewSidebar` and `ChevronLeft` toggle buttons from inside `NavigationPane.kt`. Polish items with M3 `NavigationDrawerItem` active `secondaryContainer` pills (`CircleShape`), subtle uppercase `labelSmall` section headers (`STORAGE`, `LIBRARIES`, `NETWORK`, `MY SUITE`, `HOSTING`), and compact rounded `LinearProgressIndicator` storage bars under Internal Storage / SD Card. | R3 §2A, §2B.3 |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/components/TopBar.kt` | **L202–245** (`Menu` L205, `ChevronLeft` L227, `ChevronRight`) | Anchor **ONE permanent top-left sidebar toggle button** (`Crossfade` between `MenuOpen` when expanded and `Menu` when collapsed/closed) at the exact same coordinate: opens `ModalNavigationDrawer` on `<600dp`; toggles `240dp ↔ 72dp` `animateDpAsState(spring())` rail on `>=600dp`. Standardize all top-bar icon buttons to `40.dp` (desktop) / `44–48.dp` (mobile) with `20.dp` icons on one horizontal baseline. | R3 §2A, §2B.2 |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/components/CommandBar.kt` & `ui/FileExplorer.kt` | Ribbon & mobile action bar | Enforce clean separation of concerns: `TopBar` = Sidebar + Back/Forward + Breadcrumbs + Search + Tabs; `CommandBar` = File & Folder actions (`New`, `Cut`, `Copy`, `Paste`, `Rename`, `Delete`, `Share`, `Sort`, `View`, `Details Pane`). Eliminate duplicated Sort/Search/View buttons across bars. | R3 §2B.1 |

---

## C5. Right-Click / Long-Press Context Menu Deduplication & Action Matrix (R3 §3A–B)

| File | Current Verified Lines | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/components/ContextMenus.kt` | **L117–480** (`ItemContextMenu`), **L249 & L467** (duplicate `"View Information"`) | 1. **Fix Bug:** Remove duplicate `"View Information"` (L249 vs L467), merging into one `"Properties & Checksum"` entry (with on-demand MD5/SHA-256).<br>2. **Organize into 4 Divider-Separated Groups** (hiding irrelevant actions via `FileOpenPolicyEngine`):<br>• *Group 1 (Open & Edit):* Open / APK Info, Edit in My Suite, Quick Preview, Open With…, Open in New Tab/Window.<br>• *Group 2 (Suite & Cast):* Convert/Compress, SyncPlay Party, **Cast to OmniOS** (`OmniOSStateEngine.castFileFromHostExplorer`), **Instant Share Link / QR**.<br>• *Group 3 (File Ops):* Copy (`Ctrl+C`), Cut (`Ctrl+X`), Paste (`Ctrl+V`), **Duplicate**, Rename (`F2`) / Batch Rename, Compress/Extract ZIP.<br>• *Group 4 (Organize & Info):* **Pin to Sidebar**, **Copy Path**, Share (Android), Delete / Restore, Properties & Checksum. | R3 §3A, §3B |

---

## C6. Codebase Cleanup, Dead Files, Error Hygiene & Localization (R1 §2A.6, R3 §7.1–7.4)

| Target | Current Verified State | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| Dead / Unreferenced Editor Files & Root Zip | `ui/editor/HexViewer.kt` (496L), `MarkdownViewer.kt` (157L), `TextEditorView.kt` (135L), `NativeTextEditorView.kt` (27L), root `omnios_v2.zip` (~759 KB) | Either wire `HexViewer.kt` cleanly into `EditorContainer` (for `.bin`/`.so`/unknown binaries) or delete all 4 unreferenced legacy files; delete `omnios_v2.zip` from repo root. | R1 §2A.6, R3 §7.2 |
| Heavy Legacy Library Audit (`ViewAreaWindow.kt` & `app/build.gradle.kts`) | `PDFView`, `sora-editor`, `Markwon`, `burhanrashid52:photoeditor` are ONLY imported in `ViewAreaWindow.kt` (L19, L27–32, L436) and `MarkdownViewer.kt` (L21, L34, L50) | Migrate `ViewAreaWindow.kt` (1,003L) to our native Compose `PdfViewerEngine` (zero-size `PdfRenderer`), `CodeEditorView`, `MarkorTextEngine`, and `ImageStudioCanvasView`, then remove all 4 redundant dependencies from `app/build.gradle.kts` (L118–121, L130) — saves ~15–25 MB APK size and faster Gradle builds! | R2 §4A.5, R3 §7.1 |
| Empty `catch` Blocks & Localization | `MainActivity.kt:161`, `OmniOSHostServer.kt:1042`, `AdvancedFileEditingFactory.kt:59,89,290,323`; hardcoded English UI literals | Replace empty `catch (_: Exception) {}` blocks with `Log.w(TAG, ...)` + user-facing error toasts on save/port-bind/conversion failures; progressively move Suite, Hosting, Settings, and Context Menu user-facing strings into `app/src/main/res/values/strings.xml`. | R3 §7.3, §7.4 |
