package com.troikoss.continuum_explorer.server.omnios

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.telephony.CellSignalStrengthCdma
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthTdscdma
import android.telephony.CellSignalStrengthWcdma
import android.telephony.TelephonyManager
import com.troikoss.continuum_explorer.server.ContinuumHubService
import com.troikoss.continuum_explorer.server.ServerManager
import com.troikoss.continuum_explorer.server.SyncPlayManager
import com.troikoss.continuum_explorer.server.SyncPlayRoomState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class OmniOSWindowState(
    val id: String,
    val appId: String,
    val title: String,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val zIndex: Int,
    val isMinimized: Boolean = false,
    val isMaximized: Boolean = false,
    val isFocused: Boolean = true,
    val closable: Boolean = true,
    val minimizable: Boolean = true,
    val snapZone: String = "",
    val preSnapWidth: Int = 0,
    val preSnapHeight: Int = 0,
    val appData: JSONObject = JSONObject()
) {
    fun toJson(needsContentRefresh: Boolean = false): JSONObject = JSONObject().apply {
        put("id", id)
        put("appId", appId)
        put("title", title)
        put("x", x)
        put("y", y)
        put("width", width)
        put("height", height)
        put("zIndex", zIndex)
        put("isMinimized", isMinimized)
        put("isMaximized", isMaximized)
        put("isFocused", isFocused)
        put("closable", closable)
        put("minimizable", minimizable)
        put("snapZone", snapZone)
        put("preSnapWidth", preSnapWidth)
        put("preSnapHeight", preSnapHeight)
        put("needsContentRefresh", needsContentRefresh)
        put("appData", appData)
    }
}

data class OmniOSNotificationItem(
    val id: String,
    val title: String,
    val body: String,
    val time: String,
    val actionLabel: String = "",
    val actionAppId: String = "",
    val actionFilePath: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("body", body)
        put("time", time)
        if (actionLabel.isNotBlank()) put("actionLabel", actionLabel)
        if (actionAppId.isNotBlank()) put("actionAppId", actionAppId)
        if (actionFilePath.isNotBlank()) put("actionFilePath", actionFilePath)
    }
}

data class OmniOSSystemStats(
    val cpuPercent: Int = 12,
    val ramSummary: String = "2.0 / 8.0 GB",
    val tempCelsius: Int = 34,
    val batteryPercent: Int = 100,
    val charging: Boolean = false,
    val mobileBars: Int = 4,
    val mobileType: String = "LTE",
    val mobileDbm: Int = -82,
    val carrierName: String = "Cellular",
    val wifiBars: Int = 4,
    val wifiConnected: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("cpu", cpuPercent)
        put("ram", ramSummary)
        put("temp", tempCelsius)
        put("battery", batteryPercent)
        put("charging", charging)
        put("mobileBars", mobileBars)
        put("mobileType", mobileType)
        put("mobileDbm", mobileDbm)
        put("carrierName", carrierName)
        put("wifiBars", wifiBars)
        put("wifiConnected", wifiConnected)
    }
}

data class OmniOSTouchTelemetrySnapshot(
    val packetsProcessed: Long = 0L,
    val packetsBlocked: Long = 0L,
    val lastNormX: Float = 0f,
    val lastNormY: Float = 0f,
    val lastOpcode: Int = 0
)

/**
 * Server-authoritative state engine for OmniOS desktop sessions.
 *
 * Manages:
 * - Authoritative window tree (z-ordering, focus, drag/resize, half/quadrant snap, close locks)
 * - Host Admin app whitelist enforcement (immediately closing revoked apps)
 * - Locked full-screen SyncPlay window injection (`closable = false`, `minimizable = true`)
 * - Interactive 3-dot -> Touchpad Touch -> 4-dot -> Samsung DeX light-sweep boot handshake
 * - 60fps virtual touchpad cursor, scroll, D-pad, and device keyboard synthesis broadcast
 * - Real Android device diagnostics (RAM, battery, temperature)
 * - Binary touch input telemetry & server-side admin gating
 */
object OmniOSStateEngine {
    const val SYNCPLAY_WINDOW_ID = "win-syncplay-locked"

    private val windows = ConcurrentHashMap<String, OmniOSWindowState>()
    private val notifications = ArrayList<OmniOSNotificationItem>()
    private val zCounter = AtomicInteger(20)
    private val winCounter = AtomicInteger(1)
    private val touchProcessed = AtomicLong(0L)
    private val touchBlocked = AtomicLong(0L)

    @Volatile
    private var quickPanelWifi: Boolean = true
    @Volatile
    private var quickPanelBluetooth: Boolean = true
    @Volatile
    private var quickPanelVolume: Int = 80
    @Volatile
    private var hostConnectivityLabel: String = "Wi-Fi • Online"
    @Volatile
    private var lastLowBatteryWarnLevel: Int = 100
    @Volatile
    private var lastHighTempWarned: Boolean = false
    @Volatile
    private var lastChargingState: Boolean? = null

    private val _systemStats = MutableStateFlow(OmniOSSystemStats())
    val systemStats: StateFlow<OmniOSSystemStats> = _systemStats.asStateFlow()

    private val _touchTelemetry = MutableStateFlow(OmniOSTouchTelemetrySnapshot())
    val touchTelemetry: StateFlow<OmniOSTouchTelemetrySnapshot> = _touchTelemetry.asStateFlow()

    // Interactive remote boot sequence & host Touchpad controller state
    private val _isRemoteBootActivated = MutableStateFlow(false)
    val isRemoteBootActivated: StateFlow<Boolean> = _isRemoteBootActivated.asStateFlow()

    private val _remoteDisplayConnected = MutableStateFlow(false)
    val remoteDisplayConnected: StateFlow<Boolean> = _remoteDisplayConnected.asStateFlow()

    private val _touchpadFullScreenVisible = MutableStateFlow(false)
    val touchpadFullScreenVisible: StateFlow<Boolean> = _touchpadFullScreenVisible.asStateFlow()

    private val _showFloatingPipBubble = MutableStateFlow(false)
    val showFloatingPipBubble: StateFlow<Boolean> = _showFloatingPipBubble.asStateFlow()

    // Reactive desktop state for Host "Pixel Hardware Deck" 16:9 Mini-Monitor & Dynamic Context Bar
    private val _openWindowsFlow = MutableStateFlow<List<OmniOSWindowState>>(emptyList())
    val openWindowsFlow: StateFlow<List<OmniOSWindowState>> = _openWindowsFlow.asStateFlow()

    private val _focusedAppIdFlow = MutableStateFlow("files")
    val focusedAppIdFlow: StateFlow<String> = _focusedAppIdFlow.asStateFlow()

    private val _activeWorkspaceFlow = MutableStateFlow(1)
    val activeWorkspaceFlow: StateFlow<Int> = _activeWorkspaceFlow.asStateFlow()

    private val _clipboardTextFlow = MutableStateFlow("")
    val clipboardTextFlow: StateFlow<String> = _clipboardTextFlow.asStateFlow()

    private var lastNotifiedWindowCount: Int = -1

    private fun refreshDesktopFlows() {
        val sorted = windows.values.sortedBy { it.zIndex }
        _openWindowsFlow.value = sorted
        val topActive = sorted.lastOrNull { !it.isMinimized }
        if (topActive != null) {
            _focusedAppIdFlow.value = topActive.appId
        }
        val activeWinCount = sorted.count { !it.isMinimized }
        if (activeWinCount != lastNotifiedWindowCount) {
            lastNotifiedWindowCount = activeWinCount
            ContinuumHubService.refreshNotificationIfActive()
        }
    }

    @Volatile
    var onDeltaBroadcast: ((JSONArray) -> Unit)? = null

    @Volatile
    var onAdminConfigBroadcast: ((JSONObject) -> Unit)? = null

    @Volatile
    var onBootActivatedBroadcast: (() -> Unit)? = null

    @Volatile
    var onRemoteInputBroadcast: ((JSONObject) -> Unit)? = null

    @Volatile
    var onOpenHostBrowserCallback: ((String) -> Unit)? = null

    init {
        notifications.add(
            OmniOSNotificationItem(
                id = "n-host-ready",
                title = "OmniOS Host Online",
                body = "Server-authoritative desktop session ready.",
                time = nowStamp()
            )
        )
    }

    fun resetSessionState() {
        windows.clear()
        zCounter.set(20)
        winCounter.set(1)
        _isRemoteBootActivated.value = false
        _remoteDisplayConnected.value = false
        _activeWorkspaceFlow.value = 1
        synchronized(notifications) {
            notifications.clear()
            notifications.add(
                OmniOSNotificationItem(
                    id = "n-host-ready",
                    title = "OmniOS Host Online",
                    body = "Connected to Android Hosting session.",
                    time = nowStamp()
                )
            )
        }
        // Re-inject locked SyncPlay window if a SyncPlay session is already active
        val room = SyncPlayManager.roomState.value
        if (room.isActive) {
            syncWithSyncPlayState(room, force = true)
        }
        refreshDesktopFlows()
    }

    /**
     * Called when a remote/wireless/wired OmniOS client connects.
     * Immediately opens the full-screen Touchpad window on the host device and enables the
     * floating PiP control bubble while the remote display shows the 3-dots waiting loader.
     */
    fun notifyRemoteDisplayConnected(isBuiltInPreview: Boolean) {
        if (isBuiltInPreview) return
        val wasConnected = _remoteDisplayConnected.value
        _remoteDisplayConnected.value = true
        _showFloatingPipBubble.value = true
        if (!wasConnected) {
            // Fresh cast connection always starts in Stage 1 waiting for Host touchpad click
            _isRemoteBootActivated.value = false
            _touchpadFullScreenVisible.value = true
        }
        ContinuumHubService.refreshNotificationIfActive()
    }

    fun notifyRemoteDisplayDisconnected() {
        _remoteDisplayConnected.value = false
        _isRemoteBootActivated.value = false
        ContinuumHubService.refreshNotificationIfActive()
    }

    /**
     * Triggered on the host's first touch of the Touchpad window AFTER a cast display is connected.
     * Fires the 2-stage Center White Dot Expansion -> "booting DEX" reveal animation on the cast display.
     */
    fun activateRemoteBootSequence() {
        val hasConnectedDisplay = _remoteDisplayConnected.value ||
            OmniOSDisplayProjectionManager.activeProjectedDisplayId.value != null ||
            OmniOSHostServer.getActiveConnectionsCount() > 0
        if (!hasConnectedDisplay) return
        if (!_isRemoteBootActivated.value) {
            _isRemoteBootActivated.value = true
            onBootActivatedBroadcast?.invoke()
            ContinuumHubService.refreshNotificationIfActive()
        }
    }

    fun setTouchpadFullScreenVisible(visible: Boolean) {
        _touchpadFullScreenVisible.value = visible
        if (!visible && (ServerManager.state.value.isCastingRunning || OmniOSHostServer.isRunning)) {
            _showFloatingPipBubble.value = true
        }
    }

    fun setFloatingPipBubbleVisible(visible: Boolean) {
        _showFloatingPipBubble.value = visible
    }

    fun cycleFocusedWindow(reverse: Boolean = false) {
        val visible = windows.values.filter { !it.isMinimized }.sortedBy { it.zIndex }
        if (visible.size < 2) return
        val target = if (reverse) visible.last() else visible.first()
        focusOrRestoreWindow(target.id)
        refreshDesktopFlows()
    }

    fun toggleMinimizeAllWindows() {
        val patches = JSONArray()
        val anyVisible = windows.values.any { !it.isMinimized && it.minimizable }
        windows.values.forEach { win ->
            if (!win.minimizable) return@forEach
            val updated = win.copy(isMinimized = anyVisible, isFocused = false)
            windows[win.id] = updated
            patches.put(windowPatch("update", updated, needsRefresh = false))
        }
        if (patches.length() > 0) {
            onDeltaBroadcast?.invoke(patches)
            refreshDesktopFlows()
        }
    }

    fun closeFocusedWindow() {
        val focused = windows.values.filter { !it.isMinimized }.maxByOrNull { it.zIndex } ?: return
        if (!focused.closable) {
            pushNotification("SyncPlay Active", "SyncPlay window can be minimized, but only the Host can end the session.")
            return
        }
        windows.remove(focused.id)
        val patches = JSONArray().put(JSONObject().apply {
            put("type", "remove")
            put("entity", "window")
            put("id", focused.id)
        })
        onDeltaBroadcast?.invoke(patches)
        refreshDesktopFlows()
    }

    /**
     * Broadcasts 60fps virtual touchpad pointer deltas, mouse clicks, scrollbar deltas,
     * D-pad navigation, or device soft-keyboard events to all connected OmniOS displays.
     */
    fun dispatchHostRemoteInput(eventJson: JSONObject) {
        activateRemoteBootSequence()
        onRemoteInputBroadcast?.invoke(eventJson)
    }

    fun dispatchWorkspaceSwitch(workspaceIndex: Int = 0, delta: Int = 0) {
        val nextWs = if (workspaceIndex in 1..3) {
            workspaceIndex
        } else {
            val cur = _activeWorkspaceFlow.value
            ((cur - 1 + delta + 3) % 3) + 1
        }
        _activeWorkspaceFlow.value = nextWs
        dispatchHostRemoteInput(JSONObject().apply {
            put("type", "workspace_switch")
            put("workspace", nextWs)
        })
    }

    fun dispatchMissionControlToggle() {
        dispatchHostRemoteInput(JSONObject().apply {
            put("type", "mission_control")
        })
    }

    fun dispatchLaserPointer(dx: Float, dy: Float, active: Boolean) {
        dispatchHostRemoteInput(JSONObject().apply {
            put("type", if (active) "laser_move" else "laser_off")
            put("dx", dx.toDouble())
            put("dy", dy.toDouble())
        })
    }

    fun dispatchClipboardBeam(text: String) {
        if (text.isBlank()) return
        _clipboardTextFlow.value = text
        dispatchHostRemoteInput(JSONObject().apply {
            put("type", "clipboard_beam")
            put("text", text)
        })
        pushNotification("Clipboard Handoff", "Received text from Android Host (${text.take(40)})")
    }

    fun dispatchMediaContextCommand(command: String) {
        dispatchHostRemoteInput(JSONObject().apply {
            put("type", "media_control")
            put("command", command)
        })
    }

    /**
     * "Flick-to-Cast": Sends any file from the Android Host's built-in File Explorer
     * or My Suite editors directly onto the connected OmniOS display as an active window.
     */
    fun castFileFromHostExplorer(file: File) {
        if (!file.exists() || !file.isFile) return
        activateRemoteBootSequence()
        openSharedFileInAppropriateApp(file)
        pushNotification("Cast from Host", "Opened ${file.name} on OmniOS")
    }

    fun handleAdminConfigUpdated(settings: OmniOSAdminSettings) {
        val patches = JSONArray()
        val toRemove = windows.values.filter { win ->
            // Keep locked SyncPlay window if SyncPlay itself is active
            if (win.id == SYNCPLAY_WINDOW_ID && SyncPlayManager.roomState.value.isActive) return@filter false
            win.appId !in settings.allowedApps
        }
        for (win in toRemove) {
            windows.remove(win.id)
            patches.put(JSONObject().apply {
                put("type", "remove")
                put("entity", "window")
                put("id", win.id)
            })
        }
        OmniOSHostFrameStreamEngine.applyProjectionResolutionPreset(settings.resolutionPreset)
        onAdminConfigBroadcast?.invoke(settings.toJson())
        emitQuickPanelDelta()
        if (patches.length() > 0) {
            onDeltaBroadcast?.invoke(patches)
        }
        ContinuumHubService.refreshNotificationIfActive()
        refreshDesktopFlows()
    }

    /**
     * Synchronizes OmniOS desktop windows with [SyncPlayManager.roomState].
     * When SyncPlay is active during Casting, opens/updates a maximized SyncPlay window
     * that can be minimized to the dock but CANNOT be closed by receivers.
     */
    fun syncWithSyncPlayState(roomState: SyncPlayRoomState, force: Boolean = false) {
        if (!force && !ServerManager.state.value.isCastingRunning && !OmniOSHostServer.isRunning) return

        val patches = JSONArray()
        if (roomState.isActive) {
            val existing = windows[SYNCPLAY_WINDOW_ID]
            val syncData = SyncPlayManager.buildStateJson("SYNC")
            if (existing == null) {
                unfocusAllWindows(patches)
                val win = OmniOSWindowState(
                    id = SYNCPLAY_WINDOW_ID,
                    appId = "syncplay",
                    title = "SyncPlay — ${roomState.mediaFileName}",
                    x = 0,
                    y = 32,
                    width = 1120,
                    height = 680,
                    zIndex = zCounter.incrementAndGet(),
                    isMinimized = false,
                    isMaximized = true,
                    isFocused = true,
                    closable = false,
                    minimizable = true,
                    appData = syncData
                )
                windows[win.id] = win
                patches.put(windowPatch("add", win, needsRefresh = true))
            } else {
                val updated = existing.copy(
                    title = "SyncPlay — ${roomState.mediaFileName}",
                    closable = false,
                    minimizable = true,
                    appData = syncData
                )
                windows[updated.id] = updated
                patches.put(windowPatch("update", updated, needsRefresh = false))
            }
        } else {
            val removed = windows.remove(SYNCPLAY_WINDOW_ID)
            if (removed != null) {
                patches.put(JSONObject().apply {
                    put("type", "remove")
                    put("entity", "window")
                    put("id", SYNCPLAY_WINDOW_ID)
                })
            }
        }

        if (patches.length() > 0) {
            onDeltaBroadcast?.invoke(patches)
        }
        refreshDesktopFlows()
    }

    fun openAppWindow(
        appId: String,
        initialData: JSONObject = JSONObject(),
        customTitle: String? = null,
        forceMaximized: Boolean = false
    ): OmniOSWindowState? {
        val allowed = OmniOSAdminConfigStore.settings.value.allowedApps
        val isLockedSync = appId == "syncplay" && SyncPlayManager.roomState.value.isActive
        if (appId !in allowed && !isLockedSync) {
            pushNotification("App Restricted", "Host Admin has disabled this app.")
            return null
        }

        if (isLockedSync) {
            val existingSync = windows[SYNCPLAY_WINDOW_ID]
            if (existingSync != null) {
                val patches = JSONArray()
                unfocusAllWindows(patches)
                val restored = existingSync.copy(
                    isMinimized = false,
                    isMaximized = true,
                    isFocused = true,
                    zIndex = zCounter.incrementAndGet()
                )
                windows[restored.id] = restored
                patches.put(windowPatch("update", restored, needsRefresh = false))
                onDeltaBroadcast?.invoke(patches)
                refreshDesktopFlows()
                return restored
            }
            syncWithSyncPlayState(SyncPlayManager.roomState.value)
            return windows[SYNCPLAY_WINDOW_ID]
        }

        val descriptor = OmniOSAppCatalog.findById(appId)
        val title = customTitle ?: descriptor?.name ?: appId.replaceFirstChar { it.uppercase() }
        val offset = ((winCounter.getAndIncrement() - 1) % 5) * 24
        val (defaultW, defaultH) = when (appId) {
            "browser" -> 960 to 600
            "office_viewer" -> 900 to 580
            "host_connect", "files", "markdown_studio", "code_studio", "table_studio", "photo_studio" -> 840 to 540
            "file_converter", "video", "pdf" -> 840 to 550
            "syncplay" -> 920 to 580
            "settings", "sysmon" -> 740 to 510
            else -> 700 to 460
        }

        val patches = JSONArray()
        unfocusAllWindows(patches)

        val winId = "win-$appId-${System.currentTimeMillis()}-${winCounter.get()}"
        val win = OmniOSWindowState(
            id = winId,
            appId = appId,
            title = title,
            x = 56 + offset,
            y = 32 + offset,
            width = defaultW,
            height = defaultH,
            zIndex = zCounter.incrementAndGet(),
            isMinimized = false,
            isMaximized = forceMaximized,
            isFocused = true,
            closable = true,
            minimizable = true,
            appData = initialData
        )
        windows[winId] = win
        patches.put(windowPatch("add", win, needsRefresh = true))
        onDeltaBroadcast?.invoke(patches)
        refreshDesktopFlows()
        return win
    }

    fun handleWindowAction(json: JSONObject) {
        val action = json.optString("action", "")
        val winId = json.optString("winId", "")
        val appId = json.optString("appId", "")

        if (action == "open" && appId.isNotBlank()) {
            val existing = windows.values.firstOrNull { it.appId == appId }
            if (existing != null && appId in setOf("settings", "sysmon", "syncplay", "host_connect")) {
                focusOrRestoreWindow(existing.id)
                return
            }
            val initData = json.optJSONObject("appData") ?: JSONObject()
            val customTitle = initData.optString("title", "").takeIf { it.isNotBlank() }
            openAppWindow(appId, initData, customTitle = customTitle)
            return
        }

        val current = windows[winId] ?: return
        val patches = JSONArray()

        when (action) {
            "focus", "restore" -> {
                unfocusAllWindows(patches, excludeId = winId)
                val updated = current.copy(
                    isMinimized = false,
                    isFocused = true,
                    zIndex = zCounter.incrementAndGet()
                )
                windows[winId] = updated
                patches.put(windowPatch("update", updated, needsRefresh = false))
            }

            "minimize" -> {
                if (!current.minimizable) return
                val updated = current.copy(isMinimized = true, isFocused = false)
                windows[winId] = updated
                patches.put(windowPatch("update", updated, needsRefresh = false))
            }

            "maximize" -> {
                // Locked SyncPlay remains maximized while visible
                val nextMax = if (!current.closable) true else !current.isMaximized
                unfocusAllWindows(patches, excludeId = winId)
                val updated = current.copy(
                    isMaximized = nextMax,
                    isMinimized = false,
                    isFocused = true,
                    snapZone = if (nextMax) "maximize" else "",
                    zIndex = zCounter.incrementAndGet()
                )
                windows[winId] = updated
                patches.put(windowPatch("update", updated, needsRefresh = false))
            }

            "snap" -> {
                val zone = json.optString("zone", "")
                unfocusAllWindows(patches, excludeId = winId)
                if (zone == "maximize") {
                    val nx = if (json.has("x")) json.optInt("x", 0).coerceAtLeast(0) else 0
                    val ny = if (json.has("y")) json.optInt("y", 0).coerceAtLeast(0) else 0
                    val nw = if (json.has("width")) json.optInt("width", current.width).coerceAtLeast(320) else current.width
                    val nh = if (json.has("height")) json.optInt("height", current.height).coerceAtLeast(220) else current.height
                    val updated = current.copy(
                        x = nx,
                        y = ny,
                        width = nw,
                        height = nh,
                        isMaximized = true,
                        isMinimized = false,
                        isFocused = true,
                        snapZone = "maximize",
                        preSnapWidth = if (current.preSnapWidth > 0) current.preSnapWidth else current.width,
                        preSnapHeight = if (current.preSnapHeight > 0) current.preSnapHeight else current.height,
                        zIndex = zCounter.incrementAndGet()
                    )
                    windows[winId] = updated
                    patches.put(windowPatch("update", updated, needsRefresh = false))
                } else if (zone == "unsnap" || zone.isBlank()) {
                    val restoredW = when {
                        json.has("width") -> json.optInt("width", current.width)
                        current.preSnapWidth > 0 -> current.preSnapWidth
                        else -> current.width
                    }
                    val restoredH = when {
                        json.has("height") -> json.optInt("height", current.height)
                        current.preSnapHeight > 0 -> current.preSnapHeight
                        else -> current.height
                    }
                    val nx = json.optInt("x", current.x).coerceAtLeast(0)
                    val ny = json.optInt("y", current.y).coerceAtLeast(0)
                    val updated = current.copy(
                        x = nx,
                        y = ny,
                        width = restoredW.coerceAtLeast(320),
                        height = restoredH.coerceAtLeast(220),
                        isMaximized = false,
                        isMinimized = false,
                        isFocused = true,
                        snapZone = "",
                        preSnapWidth = 0,
                        preSnapHeight = 0,
                        zIndex = zCounter.incrementAndGet()
                    )
                    windows[winId] = updated
                    patches.put(windowPatch("update", updated, needsRefresh = false))
                } else {
                    val nx = json.optInt("x", current.x).coerceAtLeast(0)
                    val ny = json.optInt("y", current.y).coerceAtLeast(0)
                    val nw = json.optInt("width", current.width).coerceAtLeast(280)
                    val nh = json.optInt("height", current.height).coerceAtLeast(200)
                    val updated = current.copy(
                        x = nx,
                        y = ny,
                        width = nw,
                        height = nh,
                        isMaximized = false,
                        isMinimized = false,
                        isFocused = true,
                        snapZone = zone,
                        preSnapWidth = if (current.snapZone.isEmpty() && current.preSnapWidth == 0) current.width else current.preSnapWidth,
                        preSnapHeight = if (current.snapZone.isEmpty() && current.preSnapHeight == 0) current.height else current.preSnapHeight,
                        zIndex = zCounter.incrementAndGet()
                    )
                    windows[winId] = updated
                    patches.put(windowPatch("update", updated, needsRefresh = false))
                }
            }

            "close" -> {
                // Server-authoritative guard: locked SyncPlay windows cannot be closed by clients
                if (!current.closable) {
                    pushNotification("SyncPlay Active", "SyncPlay window can be minimized, but only the Host can end the session.")
                    return
                }
                windows.remove(winId)
                patches.put(JSONObject().apply {
                    put("type", "remove")
                    put("entity", "window")
                    put("id", winId)
                })
            }

            "move" -> {
                val nx = json.optInt("x", current.x).coerceAtLeast(0)
                val ny = json.optInt("y", current.y).coerceAtLeast(0)
                val nw = if (json.has("width")) json.optInt("width", current.width).coerceAtLeast(320) else current.width
                val nh = if (json.has("height")) json.optInt("height", current.height).coerceAtLeast(220) else current.height
                val clearSnap = json.optBoolean("clearSnap", false)
                val updated = current.copy(
                    x = nx,
                    y = ny,
                    width = nw,
                    height = nh,
                    isMaximized = if (clearSnap) false else current.isMaximized,
                    snapZone = if (clearSnap) "" else current.snapZone,
                    preSnapWidth = if (clearSnap) 0 else current.preSnapWidth,
                    preSnapHeight = if (clearSnap) 0 else current.preSnapHeight
                )
                windows[winId] = updated
                patches.put(windowPatch("update", updated, needsRefresh = false))
            }

            "resize" -> {
                val nx = if (json.has("x")) json.optInt("x", current.x).coerceAtLeast(0) else current.x
                val ny = if (json.has("y")) json.optInt("y", current.y).coerceAtLeast(0) else current.y
                val nw = json.optInt("width", current.width).coerceAtLeast(300)
                val nh = json.optInt("height", current.height).coerceAtLeast(200)
                val updated = current.copy(
                    x = nx,
                    y = ny,
                    width = nw,
                    height = nh,
                    snapZone = "",
                    isMaximized = false
                )
                windows[winId] = updated
                patches.put(windowPatch("update", updated, needsRefresh = false))
            }
        }

        if (patches.length() > 0) {
            onDeltaBroadcast?.invoke(patches)
        }
        refreshDesktopFlows()
    }

    fun handleAppAction(json: JSONObject) {
        val appId = json.optString("appId", "")
        val action = json.optString("action", "")

        when {
            appId == "system" && action == "toggle_quick_panel" -> {
                val cur = OmniOSAdminConfigStore.settings.value
                when (json.optString("feature")) {
                    "networkServices", "wifi" -> {
                        val next = !cur.networkServicesEnabled
                        OmniOSAdminConfigStore.setNetworkServicesEnabled(next)
                        quickPanelWifi = next
                        pushNotification(
                            title = if (next) "Network Services Online" else "Offline Mode Enabled",
                            body = if (next) "Cast Browser & SyncPlay network routes enabled." else "External proxy & SyncPlay routes paused (503 Offline Gate)."
                        )
                    }
                    "nightLight" -> {
                        OmniOSAdminConfigStore.setNightLightEnabled(!cur.nightLightEnabled)
                    }
                    "dnd" -> {
                        val next = !cur.dndEnabled
                        OmniOSAdminConfigStore.setDndEnabled(next)
                    }
                    "presentationMode" -> {
                        val next = !cur.presentationModeEnabled
                        OmniOSAdminConfigStore.setPresentationModeEnabled(next)
                    }
                    "fullStorage" -> {
                        if (cur.settingsVisibility["storage"] == true) {
                            OmniOSAdminConfigStore.setFullStorageAccessEnabled(!cur.fullStorageAccessEnabled)
                        }
                    }
                    "bluetooth" -> {
                        OmniOSAudioRoutingManager.refreshDeviceAudioInfo()
                    }
                }
                emitQuickPanelDelta()
            }

            appId == "system" && action == "set_volume" -> {
                quickPanelVolume = json.optInt("volume", quickPanelVolume).coerceIn(0, 100)
                OmniOSAudioRoutingManager.setHostVolumePercent(quickPanelVolume)
                emitQuickPanelDelta()
            }

            appId == "system" && action == "set_resolution" -> {
                val resId = json.optString("resolution", "auto")
                OmniOSAdminConfigStore.setProjectionResolution(resId)
            }

            appId == "system" && action == "dismiss_android_notification" -> {
                val key = json.optString("key", "")
                if (key.isNotBlank()) {
                    OmniOSNotificationBridge.dismissNotification(key)
                }
            }

            appId == "system" && action == "dismiss_notification" -> {
                val id = json.optString("id", "")
                synchronized(notifications) {
                    notifications.removeAll { it.id == id }
                }
                val patches = JSONArray().put(JSONObject().apply {
                    put("type", "remove")
                    put("entity", "notification")
                    put("id", id)
                })
                onDeltaBroadcast?.invoke(patches)
            }

            appId == "system" && action == "clear_notifications" -> {
                val removedIds: List<String>
                synchronized(notifications) {
                    removedIds = notifications.map { it.id }
                    notifications.clear()
                }
                val patches = JSONArray()
                removedIds.forEach { id ->
                    patches.put(JSONObject().apply {
                        put("type", "remove")
                        put("entity", "notification")
                        put("id", id)
                    })
                }
                if (patches.length() > 0) onDeltaBroadcast?.invoke(patches)
            }

            appId == "browser" && action == "open_on_host" -> {
                val url = json.optString("url", "")
                if (url.isNotBlank()) {
                    onOpenHostBrowserCallback?.invoke(url)
                }
            }

            appId == "files" && action == "open_shared_file" -> {
                val filePath = json.optString("path", "")
                val file = File(filePath)
                if (!OmniOSAdminConfigStore.isFilePermittedForCasting(file) || !file.isFile) {
                    pushNotification("Access Blocked", "File is outside host-shared paths.")
                    return
                }
                openSharedFileInAppropriateApp(file)
            }
        }
    }

    private fun openSharedFileInAppropriateApp(file: File) {
        val ext = file.extension.lowercase(Locale.ROOT)
        val encodedPath = java.net.URLEncoder.encode(file.absolutePath, "UTF-8")
        val rawUrl = "/api/files/raw?path=$encodedPath"

        when (ext) {
            "doc", "docx", "ppt", "pptx", "xls", "xlsx" -> {
                openAppWindow(
                    appId = "office_viewer",
                    customTitle = "Office & Slides — ${file.name}",
                    initialData = JSONObject().apply {
                        put("filePath", file.absolutePath)
                        put("fileName", file.name)
                        put("ext", ext)
                        put("previewUrl", "/api/files/office/preview?path=$encodedPath")
                    }
                )
            }

            "md", "markdown", "txt" -> {
                val content = try { file.readText().take(512_000) } catch (_: Exception) { "" }
                openAppWindow(
                    appId = "markdown_studio",
                    customTitle = "Markdown Studio — ${file.name}",
                    initialData = JSONObject().apply {
                        put("filePath", file.absolutePath)
                        put("fileName", file.name)
                        put("content", content)
                    }
                )
            }

            "kt", "java", "js", "ts", "jsx", "tsx", "py", "json", "xml", "html", "css", "sh", "yaml", "yml", "c", "cpp", "rs", "go", "sql" -> {
                val content = try { file.readText().take(512_000) } catch (_: Exception) { "" }
                openAppWindow(
                    appId = "code_studio",
                    customTitle = "Code Studio — ${file.name}",
                    initialData = JSONObject().apply {
                        put("filePath", file.absolutePath)
                        put("fileName", file.name)
                        put("language", ext)
                        put("content", content)
                    }
                )
            }

            "csv", "tsv" -> {
                val content = try { file.readText().take(512_000) } catch (_: Exception) { "" }
                openAppWindow(
                    appId = "table_studio",
                    customTitle = "Table Studio — ${file.name}",
                    initialData = JSONObject().apply {
                        put("filePath", file.absolutePath)
                        put("fileName", file.name)
                        put("content", content)
                    }
                )
            }

            "png", "jpg", "jpeg", "webp", "gif", "bmp", "svg" -> {
                openAppWindow(
                    appId = "photo_studio",
                    customTitle = "Photo Studio — ${file.name}",
                    initialData = JSONObject().apply {
                        put("filePath", file.absolutePath)
                        put("fileName", file.name)
                        put("imageUrl", rawUrl)
                    }
                )
            }

            "mp4", "mkv", "webm", "mov", "m4v" -> {
                openAppWindow(
                    appId = "video",
                    customTitle = "Video — ${file.name}",
                    initialData = JSONObject().apply {
                        put("videoSrc", rawUrl)
                        put("fileName", file.name)
                    }
                )
            }

            "mp3", "wav", "flac", "m4a", "ogg", "aac", "opus" -> {
                openAppWindow(
                    appId = "music",
                    customTitle = "Music — ${file.name}",
                    initialData = JSONObject().apply {
                        put("audioSrc", rawUrl)
                        put("currentTrack", JSONObject().apply {
                            put("title", file.nameWithoutExtension)
                            put("artist", "Host Shared Audio")
                        })
                    }
                )
            }

            "pdf" -> {
                openAppWindow(
                    appId = "pdf",
                    customTitle = "PDF — ${file.name}",
                    initialData = JSONObject().apply {
                        put("filePath", file.absolutePath)
                        put("docName", file.name)
                        put("pdfUrl", rawUrl)
                        put("pdfInfoUrl", "/api/files/pdf/info?path=$encodedPath")
                    }
                )
            }

            else -> {
                openAppWindow(
                    appId = "file_converter",
                    customTitle = "File Converter — ${file.name}",
                    initialData = JSONObject().apply {
                        put("filePath", file.absolutePath)
                        put("fileName", file.name)
                    }
                )
            }
        }
    }

    fun recordTouchPacket(opcode: Int, pointerId: Int, normX: Float, normY: Float): Boolean {
        val allowed = OmniOSAdminConfigStore.settings.value.touchInputEnabled
        if (!allowed) {
            val blocked = touchBlocked.incrementAndGet()
            _touchTelemetry.update {
                it.copy(packetsBlocked = blocked, lastOpcode = opcode)
            }
            return false
        }
        val processed = touchProcessed.incrementAndGet()
        _touchTelemetry.update {
            it.copy(
                packetsProcessed = processed,
                lastNormX = normX,
                lastNormY = normY,
                lastOpcode = opcode
            )
        }
        return true
    }

    fun pushNotification(
        title: String,
        body: String,
        actionLabel: String = "",
        actionAppId: String = "",
        actionFilePath: String = ""
    ) {
        val item = OmniOSNotificationItem(
            id = "n-${System.currentTimeMillis()}-${(100..999).random()}",
            title = title,
            body = body,
            time = nowStamp(),
            actionLabel = actionLabel,
            actionAppId = actionAppId,
            actionFilePath = actionFilePath
        )
        synchronized(notifications) {
            notifications.add(0, item)
            if (notifications.size > 24) {
                notifications.removeAt(notifications.lastIndex)
            }
        }
        val admin = OmniOSAdminConfigStore.settings.value
        val patches = JSONArray().put(JSONObject().apply {
            put("type", "add")
            put("entity", "notification")
            put("id", item.id)
            put("data", item.toJson().apply {
                put("suppressToast", admin.dndEnabled || admin.presentationModeEnabled)
            })
        })
        onDeltaBroadcast?.invoke(patches)
    }

    fun broadcastAndroidNotificationEvent(
        action: String,
        item: AndroidMirroredNotification,
        suppressToast: Boolean
    ) {
        val patches = JSONArray().put(JSONObject().apply {
            put("type", "add")
            put("entity", "androidNotification")
            put("id", item.key)
            put("data", item.toJson().apply {
                put("eventAction", action)
                put("suppressToast", suppressToast)
            })
        })
        onDeltaBroadcast?.invoke(patches)
    }

    fun broadcastAndroidNotificationRemoved(key: String) {
        val patches = JSONArray().put(JSONObject().apply {
            put("type", "remove")
            put("entity", "androidNotification")
            put("id", key)
        })
        onDeltaBroadcast?.invoke(patches)
    }

    fun broadcastAndroidNotificationFeed(feed: JSONArray) {
        val patches = JSONArray().put(JSONObject().apply {
            put("type", "replace")
            put("entity", "androidNotifications")
            put("id", "feed")
            put("data", feed)
        })
        onDeltaBroadcast?.invoke(patches)
    }

    fun refreshSystemMetrics(context: Context) {
        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val totalGb = (memInfo.totalMem.toDouble() / (1024.0 * 1024.0 * 1024.0)).coerceAtLeast(0.5)
            val usedGb = ((memInfo.totalMem - memInfo.availMem).toDouble() / (1024.0 * 1024.0 * 1024.0)).coerceAtLeast(0.1)
            val ramStr = String.format(Locale.US, "%.1f / %.1f GB", usedGb, totalGb)
            val memPct = ((usedGb / totalGb) * 100.0).toInt().coerceIn(5, 99)

            val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 95
            val rawTemp = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 340) ?: 340
            val tempC = (rawTemp / 10).coerceIn(15, 85)
            val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

            if (lastChargingState != null && lastChargingState != isCharging) {
                pushNotification(
                    title = if (isCharging) "Host Charger Connected" else "Host Running on Battery",
                    body = "Host battery is at $pct% (${tempC}°C)."
                )
            }
            lastChargingState = isCharging

            if (!isCharging && pct <= 10 && lastLowBatteryWarnLevel > 10) {
                lastLowBatteryWarnLevel = 10
                pushNotification("Critical Host Battery ($pct%)", "Connect your Android host to a charger to avoid casting interruption.")
            } else if (!isCharging && pct <= 20 && lastLowBatteryWarnLevel > 20) {
                lastLowBatteryWarnLevel = 20
                pushNotification("Low Host Battery ($pct%)", "Host battery dropped below 20%.")
            } else if (pct > 25) {
                lastLowBatteryWarnLevel = 100
            }

            if (tempC >= 42 && !lastHighTempWarned) {
                lastHighTempWarned = true
                pushNotification("Host Thermal Alert (${tempC}°C)", "Android host temperature is elevated.")
            } else if (tempC <= 39) {
                lastHighTempWarned = false
            }

            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val activeNet = cm?.activeNetwork
            val caps = if (activeNet != null) cm.getNetworkCapabilities(activeNet) else null
            val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val wifiConnected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

            // Real Wi-Fi signal strength bars (0..4)
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val wifiRssi = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && caps != null && caps.signalStrength != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED) {
                    caps.signalStrength
                } else {
                    @Suppress("DEPRECATION")
                    wifiManager?.connectionInfo?.rssi ?: -60
                }
            } catch (_: Exception) {
                -60
            }
            val wifiBars = if (!wifiConnected) {
                0
            } else {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifiManager != null) {
                        val maxLevel = wifiManager.maxSignalLevel.coerceAtLeast(1)
                        ((wifiManager.calculateSignalLevel(wifiRssi) * 4f) / maxLevel).toInt().coerceIn(1, 4)
                    } else {
                        @Suppress("DEPRECATION")
                        WifiManager.calculateSignalLevel(wifiRssi, 5).coerceIn(1, 4)
                    }
                } catch (_: Exception) {
                    3
                }
            }

            // Real Mobile Cellular Signal Strength (0..4 bars, dBm, 5G/LTE/4G/3G, carrier) via zero-permission API 28+ SignalStrength
            val isAirplane = try {
                Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
            } catch (_: Exception) {
                false
            }
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            val simState = try { tm?.simState ?: TelephonyManager.SIM_STATE_UNKNOWN } catch (_: Exception) { TelephonyManager.SIM_STATE_UNKNOWN }
            val rawCarrier = try {
                tm?.networkOperatorName?.takeIf { it.isNotBlank() }
                    ?: tm?.simOperatorName?.takeIf { it.isNotBlank() }
                    ?: ""
            } catch (_: Exception) {
                ""
            }

            var mobileBars = 0
            var mobileDbm = -110
            var mobileType = "LTE"
            var carrierName = rawCarrier.ifBlank { "Mobile" }

            if (isAirplane) {
                mobileBars = 0
                mobileType = "Air"
                carrierName = "Airplane Mode"
            } else if (simState == TelephonyManager.SIM_STATE_ABSENT) {
                mobileBars = 0
                mobileType = "No SIM"
                carrierName = "No SIM"
            } else {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && tm != null) {
                        val sig = tm.signalStrength
                        if (sig != null) {
                            mobileBars = sig.level.coerceIn(0, 4)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                val cells = sig.cellSignalStrengths
                                val primaryCell = cells.firstOrNull()
                                if (primaryCell != null) {
                                    mobileDbm = primaryCell.dbm
                                }
                                mobileType = when {
                                    cells.any { it is CellSignalStrengthNr } -> "5G"
                                    cells.any { it is CellSignalStrengthLte } -> "LTE"
                                    cells.any { it is CellSignalStrengthWcdma || it is CellSignalStrengthTdscdma } -> "3G"
                                    cells.any { it is CellSignalStrengthGsm || it is CellSignalStrengthCdma } -> "2G"
                                    else -> "4G"
                                }
                            }
                        } else {
                            mobileBars = if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) 3 else 2
                        }
                    } else {
                        mobileBars = 3
                    }
                } catch (_: Exception) {
                    mobileBars = 3
                }
            }

            val nextConnLabel = when {
                isAirplane && !wifiConnected -> "Airplane Mode"
                caps == null -> "Hotspot / Local LAN"
                wifiConnected -> if (hasInternet) "Wi-Fi • Online" else "Wi-Fi • Local Only"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet / USB • Online"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "${carrierName.ifBlank { "Cellular" }} ($mobileType) • Hotspot"
                else -> "Local LAN Active"
            }
            val connChanged = nextConnLabel != hostConnectivityLabel
            hostConnectivityLabel = nextConnLabel

            OmniOSAudioRoutingManager.refreshDeviceAudioInfo()
            quickPanelVolume = OmniOSAudioRoutingManager.audioState.value.hostVolumePercent

            val prevStats = _systemStats.value
            val stats = OmniOSSystemStats(
                cpuPercent = memPct,
                ramSummary = ramStr,
                tempCelsius = tempC,
                batteryPercent = pct,
                charging = isCharging,
                mobileBars = mobileBars,
                mobileType = mobileType,
                mobileDbm = mobileDbm,
                carrierName = carrierName,
                wifiBars = wifiBars,
                wifiConnected = wifiConnected
            )
            _systemStats.value = stats

            // Background efficiency: skip delta broadcast if nothing changed
            if (stats == prevStats && !connChanged) {
                return
            }

            val patches = JSONArray()
            if (stats != prevStats) {
                patches.put(JSONObject().apply {
                    put("type", "update")
                    put("entity", "systemStats")
                    put("id", "host")
                    put("data", stats.toJson())
                })
            }
            if (connChanged) {
                patches.put(JSONObject().apply {
                    put("type", "update")
                    put("entity", "quickPanel")
                    put("id", "main")
                    put("data", buildQuickPanelJson(OmniOSAdminConfigStore.settings.value))
                })
            }
            if (patches.length() > 0) {
                onDeltaBroadcast?.invoke(patches)
            }
        } catch (_: Exception) {}
    }

    fun buildFullSyncJson(): JSONObject {
        val admin = OmniOSAdminConfigStore.settings.value
        val winObj = JSONObject()
        windows.values.forEach { w ->
            winObj.put(w.id, w.toJson(needsContentRefresh = true))
        }
        val notifArr = JSONArray()
        synchronized(notifications) {
            notifications.forEach { notifArr.put(it.toJson()) }
        }
        return JSONObject().apply {
            put("adminConfig", admin.toJson())
            put("windows", winObj)
            put("notifications", notifArr)
            put("androidNotifications", OmniOSNotificationBridge.buildNotificationsJsonArray())
            put("quickPanel", buildQuickPanelJson(admin))
            put("systemStats", _systemStats.value.toJson())
            put("syncPlay", SyncPlayManager.buildStateJson("STATE"))
            put("bootActivated", _isRemoteBootActivated.value)
        }
    }

    private fun focusOrRestoreWindow(winId: String) {
        val current = windows[winId] ?: return
        val patches = JSONArray()
        unfocusAllWindows(patches, excludeId = winId)
        val updated = current.copy(
            isMinimized = false,
            isFocused = true,
            zIndex = zCounter.incrementAndGet()
        )
        windows[winId] = updated
        patches.put(windowPatch("update", updated, needsRefresh = false))
        onDeltaBroadcast?.invoke(patches)
    }

    private fun unfocusAllWindows(patches: JSONArray, excludeId: String? = null) {
        for (win in windows.values) {
            if (win.id != excludeId && win.isFocused) {
                val unfocused = win.copy(isFocused = false)
                windows[win.id] = unfocused
                patches.put(windowPatch("update", unfocused, needsRefresh = false))
            }
        }
    }

    private fun emitQuickPanelDelta() {
        val admin = OmniOSAdminConfigStore.settings.value
        val patches = JSONArray().put(JSONObject().apply {
            put("type", "update")
            put("entity", "quickPanel")
            put("id", "main")
            put("data", buildQuickPanelJson(admin))
        })
        onDeltaBroadcast?.invoke(patches)
    }

    private fun buildQuickPanelJson(admin: OmniOSAdminSettings): JSONObject {
        val audioSt = OmniOSAudioRoutingManager.audioState.value
        return JSONObject().apply {
            put("wifi", admin.networkServicesEnabled)
            put("networkServicesEnabled", admin.networkServicesEnabled)
            put("hostConnectivityLabel", hostConnectivityLabel)
            put("bluetooth", true)
            put("audioRoute", admin.audioRoute)
            put("audioOutputLabel", "Host: ${audioSt.activeOutputLabel}")
            put("volume", audioSt.hostVolumePercent.coerceIn(0, 100))
            put("brightness", admin.brightness)
            put("uiDensityPercent", admin.uiDensityPercent)
            put("darkMode", admin.darkMode)
            put("nightLightEnabled", admin.nightLightEnabled)
            put("dndEnabled", admin.dndEnabled)
            put("presentationModeEnabled", admin.presentationModeEnabled)
            put("fullStorageAccessEnabled", admin.fullStorageAccessEnabled)
            put("touchInputEnabled", admin.touchInputEnabled)
            put("projectionResolution", admin.projectionResolution)
            put("projectionResolutionLabel", admin.resolutionPreset.label)
        }
    }

    private fun windowPatch(type: String, win: OmniOSWindowState, needsRefresh: Boolean): JSONObject =
        JSONObject().apply {
            put("type", type)
            put("entity", "window")
            put("id", win.id)
            put("data", win.toJson(needsContentRefresh = needsRefresh))
        }

    private fun nowStamp(): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
}
