# Plan A — OmniOS Boot, Virtual Mouse Clicks, Stability, Quick Settings, Hosting UI & Web Portals

**Covers:**
- **Report 1 (`01_...`):** §1A (2-Stage Boot), §3 (Hosting Page UI Alignment), §4A (Media Streaming & Presentation), §4B (Interactive Cast Control), §4C (Stability & Security), §4D (OS Realism), §4E (Real Quick Settings & Notifications)
- **Report 3 (`03_...`):** §4A–D (Hosted Web Portals & SyncPlay), §5A (Virtual Mouse Click Fix), §5B (Material 3 Full-Screen Remote Deck), §6 (Hosting/OmniOS Feature Ideas), §7.5 (Server Path Traversal & Token Hygiene)

---

## A1. OmniOS 2-Stage Boot Animation Fix (R1 §1A)

| File | Current Verified Lines | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| `app/src/main/assets/omnios/index.html` | **L42–74** | Remove `#boot-phase-4dots` (L54–62). Rename `.three-dots-dance` / `.dance-dot` to `.three-dots-assistant` / `.asst-dot` for Stage 1; keep `#boot-phase-dex` as Stage 2. | R1 §1A |
| `app/src/main/assets/omnios/css/sdui-extra.css` | **L1031–1115** *(shifted from report's L755–836)* | Preserve `.boot-stage.hidden` / `.boot-phase.hidden`; replace `.three-dots-dance` and `.four-dots-assistant` rules with `.three-dots-assistant` + `@keyframes assistant-three-bounce`. | R1 §1A |
| `app/src/main/assets/omnios/js/omnios-features.js` | **L13–92** (`OmniOS.BootController`) | In `init()`, explicitly call `stage.classList.remove('hidden', 'dissolving')` and `p3.classList.remove('hidden')` (fixing `.hidden { display: none !important }` override). In `triggerBootActivation()`, remove `.hidden` from `pDex`, hide `p3`, force reflow on `.dex-logo-stage`, and dissolve after `1780ms`. | R1 §1A |

---

## A2. OmniOS Virtual Mouse Click & Touch-Plane Bug Fix (R3 §5A)

| File | Current Verified Lines | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| `app/src/main/assets/omnios/js/omnios-features.js` | **L438–462** (`getTargetAtCursor`) | Replace `document.elementFromPoint(...)` with `document.elementsFromPoint(this.cursorX, this.cursorY)` and skip `#omnios-touch-plane`, `#omnios-virtual-cursor`, and descendants of `#omnios-virtual-cursor` before checking `IFRAME`. | R3 §5A (Bug #1) |
| `app/src/main/assets/omnios/js/omnios-features.js` | **L564–635** (`performSyntheticClick`) | Resolve `clickable = target.closest('button, a, label, input, select, textarea, [role="button"], .dock-item, .desktop-icon, .file-item, .win-btn, .qp-tile, .tb-tray-btn, .top-btn') || target` so SVG `<path>` hits trigger parent buttons; dispatch `pointerdown`/`mousedown`/`pointerup`/`mouseup` + `clickable.click()` or fallback `MouseEvent('click')`; synthesize `dblclick` within `320ms` & `14px`. | R3 §5A (Bugs #2, #3) |
| `app/src/main/assets/omnios/css/sdui-extra.css` | **L7–16** (`#omnios-touch-plane`) | Verify `#omnios-touch-plane` stays below `#omnios-virtual-cursor` and never blocks synthetic hover/focus feedback. | R3 §5A |

---

## A3. OmniOS WebSocket Stability, REST Auth & Range Streaming Hardening (R1 §4C, R3 §7.5)

| File | Current Verified Lines | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| `app/src/main/assets/omnios/js/sdui-client.js` | **L345–370** (`ws.onclose`, `ws.onerror`, `handleDisconnect`) | Remove `handleDisconnect()` from `ws.onerror` (call `ws.close()` only). Store `this.reconnectTimer`, clear it before scheduling, add bounded backoff, and attach `online` / `visibilitychange` immediate reconnect listeners. | R1 §4C.1 |
| `app/src/main/java/com/troikoss/continuum_explorer/server/omnios/OmniOSHostServer.kt` | **L1036–1050** (`broadcastToApproved`) | Replace concurrent unguarded `send()` launches with a per-client bounded `Channel<Frame>(64, BufferOverflow.DROP_OLDEST)` and a single dedicated writer coroutine per `ClientWsRecord`; prune dead sessions on `IOException`/`ClosedSendChannelException` instead of empty catch. | R1 §4C.2, R3 §7.3 |
| `app/src/main/java/com/troikoss/continuum_explorer/server/omnios/OmniOSHostServer.kt` | **L268–835** (all `/api/*` routes) + new `OmniOSSessionAuth.kt` | Issue cryptographic `sessionToken` on pairing approval (HttpOnly/SameSite cookie + `X-OmniOS-Token` header) and enforce verification on `/api/admin/*`, `/api/files/*`, `/api/suite/*`, `/api/browser/*`, `/api/syncplay/*`. Enforce `canonicalFile.path.startsWith(allowedRoot.canonicalFile.path)` on all file routes. | R1 §4C.3, R3 §7.5 |
| `app/src/main/java/com/troikoss/continuum_explorer/server/omnios/OmniOSHostServer.kt` | **L1144–1225** (`fileToListingJson` & Range streaming) | Remove `file.listFiles()?.size` directory scan inside `fileToListingJson()` (L1152) to eliminate O(N) listing stalls; support suffix ranges (`bytes=-500`) + `416 Range Not Satisfiable`; catch client seek-cancel `IOException` cleanly; add `Cache-Control: public, max-age=3600` for static OmniOS assets. | R1 §4C.4 |
| `app/src/main/java/com/troikoss/continuum_explorer/server/omnios/OmniOSStateEngine.kt` & `ContinuumHubService.kt` | Stats polling loop & service lifecycle | Pause `systemStats` polling when `connectedClients == 0`; add optional idle auto-stop watchdog (`15m/30m/1h/Never`) and verify `WakeLock`/`WifiLock` release in `finally`/`onDestroy`. | R1 §4C.5, R2 §4B |

---

## A4. Real Quick Settings Toggles & Real Home-Screen Notifications (R1 §4E)

| File | Current Verified Lines | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| `app/src/main/java/com/troikoss/continuum_explorer/server/omnios/OmniOSAdminConfig.kt` | **L30–70, L200–340** | Add persisted flags: `networkServicesEnabled`, `dndEnabled`, `presentationModeEnabled`, `displayBrightness` (`0.15f..1.0f`), `uiScale` (`0.85f..1.25f`), plus read-only runtime telemetry (`hostConnectivityLabel`, `hostAudioOutputDeviceName`). | R1 §4E.1 |
| `app/src/main/java/com/troikoss/continuum_explorer/server/omnios/OmniOSHostServer.kt` | **L580–615, L782–830, L1015–1035** | Enforce real **Offline Gate**: when `!networkServicesEnabled`, return `503 Service Unavailable (Offline Mode)` for `/api/browser/proxy`, `/api/browser/open-on-host`, and `/api/syncplay/*`. Handle WS commands: `set_network_services`, `set_audio_route`, `set_dnd`, `set_presentation_mode`, `set_brightness`, `set_ui_scale`. | R1 §4E.1 |
| `app/src/main/java/com/troikoss/continuum_explorer/server/omnios/OmniOSAudioRoutingManager.kt` | **L70–190** | Query `AudioManager.getDevices(GET_DEVICES_OUTPUTS)` for real connected output name (e.g., `"Host: Bluetooth Buds"` / `"Host: Speaker"`) and expose via state broadcast. Observe `ConnectivityManager.NetworkCallback` & `BatteryManager` (low battery `<20%/10%`, charger state, temp `>42°C`) to emit real notifications. | R1 §4E.1, §4E.2 |
| `app/src/main/assets/omnios/js/sdui-client.js` | **L2993–3080** (`renderQuickPanel` & Notification Center) *(shifted from report's L2299)* | Replace fake `Wi-Fi` (L3001) and `Bluetooth` (L3002) buttons with real **Network Access (Offline Gate)**, **Audio Output (`Receiver/Host/Both` + live device subtitle + Master Volume)**, **Dark/Light**, **Night Light**, **DND**, **Presentation/Cinema Mode**, **Storage Scope (`Full/Sandbox`)**, **Brightness & UI Scale**, **Fullscreen / Screenshot**, and honest **Touch Input Status** pill. Render interactive real notifications (Pairing Approve/Deny, Transfer Open/Show, Battery/Thermal, Network state, pinned Now Playing card). | R1 §4E.1, §4E.2 |

---

## A5. Hosting Hub UI Alignment & Touch-Target Fixes (R1 §3)

| File | Current Verified Lines | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/components/FtpServerSettingsPanel.kt` | **L615–667** (`MobileServicePillsRow`) | Make service tabs horizontally scrollable (`Modifier.horizontalScroll(rememberScrollState())` or `SecondaryScrollableTabRow`) with natural pill widths so 5 tabs + status dots never squash on 360dp phones. | R1 §3.3 |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/components/FtpServerSettingsPanel.kt` | **L845–946** (`TabletServiceRail` & `HostingTopBar`) | Remove duplicate `"Stop All"` / `"Activity"` from `HostingTopBar` on wide screens (already in `TabletServiceRail` L847); on phones, move secondary actions into an overflow menu so the IP pill never clips. Add 1-tap `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` helper card. | R1 §3.4, §4C.5 |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/components/hosting/HostingCastingTab.kt` | **L700–810, L1090–1160, L1470–1495** *(shifted from report's L489–789)* | Shorten `"Wired HDMI/USB"` (L708) to `"HDMI / USB"` with `TextOverflow.Ellipsis`; pass `contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)` + ellipsis on `Wireless Display` / `Refresh` (L798) and `Host QR` / `Scan QR` / `Scan LAN` (L1128); add horizontal scroll/ellipsis + `8.dp` gap before `Copy USB` (L1100); standardize heights to `40.dp` (pills) / `48.dp` (CTAs). | R1 §3.1, §3.2, §3.5, §3.6 |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/components/hosting/HostingHttpTab.kt` | **L425–515** | Add `horizontalScroll` / `TextOverflow.Ellipsis` on endpoint URLs; render `Copy`, `QR`, `Preview`, `Browser` (L462–507) as a `2×2` grid on `<600dp` phones and a full-width labeled 4-button row on tablets/Chromebooks; standardize button heights (`40dp`/`48dp`). | R1 §3.5, §3.6, §3.7 |

---

## A6. Hosted Secondary-Device Web Portals & SyncPlay Upgrade (R3 §4A–D)

| File | Current Verified Lines | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| `app/src/main/java/com/troikoss/continuum_explorer/server/KtorEmbeddedServer.kt` + new `server/portal/M3PortalStyles.kt` | **L258–360, L614–720, L1040–1650** | Extract shared Material 3 Web CSS tokens (`--md-surface`, `--md-surface-container`, pill radii, auto light/dark + toggle) for `/`, `/screen`, and `/syncplay` (leaving user custom static `websiteTargetPath` untouched). Enforce `canonicalFile` path-traversal checks on `/download`, `/download-zip`, `/upload`. | R3 §4A, §7.5 |
| `app/src/main/java/com/troikoss/continuum_explorer/server/KtorEmbeddedServer.kt` | **L258–333** (`/` Default File Portal) | Upgrade HTML/JS with responsive breadcrumb header, Search, List/Grid toggle, Sort (`Name/Size/Date`), drag-and-drop multi-file upload with `XMLHttpRequest` per-file M3 progress bars & cancel, batch selection bottom bar (`Download ZIP`, `Delete`, `Select All`), inline lightbox preview modal, and shared clipboard card (`/api/portal/clipboard`). | R3 §4B |
| `app/src/main/java/com/troikoss/continuum_explorer/server/KtorEmbeddedServer.kt` | **L344–365** (`/screen`) | Add auto-hiding M3 floating HUD pill: live FPS/latency/resolution badge, Fit mode (`Contain`/`Fill`/`1:1`), Rotate 90°, Freeze Frame, Snapshot PNG, Fullscreen, and smooth reconnecting overlay. | R3 §4C |
| `app/src/main/java/com/troikoss/continuum_explorer/server/KtorEmbeddedServer.kt` & `SyncPlayManager.kt` | `KtorEmbeddedServer.kt` **L111–215, L334–343**; `SyncPlayManager.kt` **L60–705** | Add media queue support & emoji reactions over `/ws/syncplay`; add `/syncplay` Web **Join Gate** card (Display Name + optional PIN → unlocks browser autoplay), synchronized cinema/audio stage with `±ms` sync pill + manual Resync, and 3-tier JS drift correction (`<0.08s` noop, `0.08–0.45s` `playbackRate` nudge, `>0.45s` hard seek). | R3 §4D.2 |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/components/hosting/HostingHttpTab.kt` + new `SyncPlayHostCard.kt` | **L207–235** (`DedicatedSyncPlayTabContent`) | Redesign into clear 3-step M3 Host flow: (1) Now Playing / Queue card, (2) Room URL + QR + PIN + Live Peer Readiness chips (`Buffered` / `Buffering` + ping + Kick), (3) Master Transport bar (scrubber, `-10s`, Play/Pause, `+10s`, Speed, `Sync All Now`, and `Play Audio on Host` toggle). | R3 §4D.1 |

---

## A7. Material 3 Full-Screen Host Remote Deck & OmniOS DeX-Grade Upgrades (R1 §4A–B, §4D; R3 §5B, §6)

| File | Current Verified Lines | Planned Edit | Report Ref |
| :--- | :--- | :--- | :--- |
| `app/src/main/java/com/troikoss/continuum_explorer/ui/components/hosting/OmniOSTouchpadController.kt` + new `RemoteDeckModes.kt` | **L1–1726** (28 hardcoded colors) | Replace hardcoded OLED chrome with Material 3 tonal controls (keep optional `#000000` canvas toggle for AMOLED trackpad) + top `SingleChoiceSegmentedButtonRow` switching 4 modes: **1. `Touchpad`** (full-screen multi-touch trackpad + Left/Right pill bar + persistent bottom M3 `OutlinedTextField` bar opening native Gboard + voice mic), **2. `Deck`** (M3 tonal physical keyboard + trackpad), **3. `Media`** (Now Playing, Play/Pause, +/-10s, Volume/Mute, Subtitles, Audio Route, Fullscreen), **4. `Presenter`** (Prev/Next Slide + volume-rocker nav, Hold-for-Laser-Pointer with optional gyroscope air-mouse, Annotate/Ink toggle, Blackout, Elapsed timer). Add context-aware strip reading active `appId` from `OmniOSStateEngine`. | R1 §4B, R2 §1B, R3 §5B |
| `app/src/main/java/com/troikoss/continuum_explorer/server/omnios/OmniOSHostServer.kt` + new `OmniOSMediaEndpoints.kt` | New routes + WS binary handler | Add `GET /api/files/thumb?path=...&w=360` (EXIF-rotated disk-cached WebP/JPEG thumbs), `GET /api/files/subtitle?path=...` (`.srt`→WebVTT), `GET /api/files/audio-meta` & `/api/files/audio-cover` (`MediaMetadataRetriever`), `GET /api/files/search?q=...` (Spotlight search), and 10-byte `Frame.Binary` 60–120Hz cursor packets. | R1 §4A, §4B.3, §4D |
| `app/src/main/assets/omnios/js/sdui-client.js` & `omnios-features.js` | `sdui-client.js` **L2322–2490** (`renderVideoPlayerApp`, `renderAudioPlayerApp`, `renderTerminalApp`) | Upgrade Video player (WebVTT subtitles, folder queue, speed, aspect ratio, `localStorage` resume, codec fallback banner, 3s idle cinema fullscreen); extract persistent `OmniOS.AudioEngine` with taskbar mini-player, cover art, Web Audio visualizer & `.lrc` lyrics; add Presentation Stage (laser/spotlight/ink); upgrade Terminal (`ls`, `cd`, `cat`, `df`, `open`, `theme`); add `Ctrl+Space` Spotlight, `Alt+Tab` switcher, OS-authentic chrome polish, and 2-way clipboard sync. | R1 §4A, §4D; R3 §6 |
