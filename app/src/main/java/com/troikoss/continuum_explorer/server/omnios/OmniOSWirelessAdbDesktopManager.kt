package com.troikoss.continuum_explorer.server.omnios

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.provider.Settings
import android.view.Display
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

/**
 * Manages Android's hidden Virtual Desktop / Secondary Overlay Display (`overlay_display_devices`)
 * and Hidden Desktop Mode flags (`force_desktop_mode_on_external_displays`, `enable_freeform_support`),
 * including on-device Wireless Debugging mDNS port auto-discovery and PC-free on-device execution.
 */
object OmniOSWirelessAdbDesktopManager {

    const val PRESET_FHD = "1920x1080/240"
    const val PRESET_HD = "1280x720/160"
    const val PRESET_QHD = "2560x1440/320"
    const val PRESET_4K = "3840x2160/480"

    fun getRecommendedResolutionSpec(): String {
        return OmniOSAdminConfigStore.settings.value.resolutionPreset.adbSpec
    }

    data class WirelessAdbDesktopStatus(
        val hasWriteSecureSettings: Boolean = false,
        val wirelessAdbEnabled: Boolean = false,
        val overlayDisplaySpec: String = "",
        val forceDesktopModeEnabled: Boolean = false,
        val freeformEnabled: Boolean = false,
        val virtualDisplayDetected: Boolean = false,
        val virtualDisplayId: Int? = null,
        val discoveredPairPort: Int = 0,
        val discoveredConnectPort: Int = 0,
        val isRunningCommand: Boolean = false,
        val lastExecutionLog: String = ""
    )

    private val _status = MutableStateFlow(WirelessAdbDesktopStatus())
    val status: StateFlow<WirelessAdbDesktopStatus> = _status.asStateFlow()

    private var nsdManager: NsdManager? = null
    private var connectDiscoveryListener: NsdManager.DiscoveryListener? = null
    private var pairingDiscoveryListener: NsdManager.DiscoveryListener? = null

    fun refreshStatus(context: Context): WirelessAdbDesktopStatus {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED

        val wirelessAdb = try {
            Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled", 0) == 1 ||
                Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        } catch (_: Exception) {
            false
        }

        val overlaySpec = try {
            Settings.Global.getString(context.contentResolver, "overlay_display_devices") ?: ""
        } catch (_: Exception) {
            ""
        }

        val forceDesktop = try {
            Settings.Global.getInt(context.contentResolver, "force_desktop_mode_on_external_displays", 0) == 1
        } catch (_: Exception) {
            false
        }

        val freeform = try {
            Settings.Global.getInt(context.contentResolver, "enable_freeform_support", 0) == 1
        } catch (_: Exception) {
            false
        }

        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val secondaryDisplay = dm?.displays?.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }

        val current = _status.value
        val updated = current.copy(
            hasWriteSecureSettings = hasPerm,
            wirelessAdbEnabled = wirelessAdb || current.discoveredConnectPort > 0 || current.discoveredPairPort > 0,
            overlayDisplaySpec = overlaySpec,
            forceDesktopModeEnabled = forceDesktop,
            freeformEnabled = freeform,
            virtualDisplayDetected = secondaryDisplay != null,
            virtualDisplayId = secondaryDisplay?.displayId
        )
        _status.value = updated
        return updated
    }

    /**
     * Auto-discovers the active on-device Wireless Debugging TLS connect & pairing ports
     * via Android's NsdManager (`_adb-tls-connect._tcp.` and `_adb-tls-pairing._tcp.`).
     */
    fun startPortDiscovery(context: Context) {
        stopPortDiscovery()
        val mgr = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        nsdManager = mgr

        connectDiscoveryListener = createDiscoveryListener(mgr) { port ->
            if (port > 0) {
                _status.value = _status.value.copy(
                    discoveredConnectPort = port,
                    wirelessAdbEnabled = true
                )
            }
        }
        pairingDiscoveryListener = createDiscoveryListener(mgr) { port ->
            if (port > 0) {
                _status.value = _status.value.copy(
                    discoveredPairPort = port,
                    wirelessAdbEnabled = true
                )
            }
        }

        try {
            mgr.discoverServices("_adb-tls-connect._tcp.", NsdManager.PROTOCOL_DNS_SD, connectDiscoveryListener)
        } catch (_: Exception) {}
        try {
            mgr.discoverServices("_adb-tls-pairing._tcp.", NsdManager.PROTOCOL_DNS_SD, pairingDiscoveryListener)
        } catch (_: Exception) {}
    }

    fun stopPortDiscovery() {
        val mgr = nsdManager ?: return
        connectDiscoveryListener?.let {
            try { mgr.stopServiceDiscovery(it) } catch (_: Exception) {}
        }
        pairingDiscoveryListener?.let {
            try { mgr.stopServiceDiscovery(it) } catch (_: Exception) {}
        }
        connectDiscoveryListener = null
        pairingDiscoveryListener = null
    }

    private fun createDiscoveryListener(
        mgr: NsdManager,
        onPortResolved: (Int) -> Unit
    ): NsdManager.DiscoveryListener {
        return object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String?) {}
            override fun onServiceFound(service: NsdServiceInfo?) {
                if (service == null) return
                try {
                    mgr.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
                        override fun onServiceResolved(serviceInfo: NsdServiceInfo?) {
                            val port = serviceInfo?.port ?: 0
                            if (port > 0) {
                                onPortResolved(port)
                            }
                        }
                    })
                } catch (_: Exception) {}
            }
            override fun onServiceLost(service: NsdServiceInfo?) {}
            override fun onDiscoveryStopped(serviceType: String?) {}
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}
        }
    }

    fun enableHiddenDesktopAndVirtualDisplay(context: Context, resolutionSpec: String): Pair<Boolean, String> {
        return applyVirtualSecondDisplay(context, resolutionSpec)
    }

    fun disableVirtualDesktopDisplay(context: Context): Pair<Boolean, String> {
        return applyVirtualSecondDisplay(context, "")
    }

    /**
     * Attempts to create or clear a virtual secondary display (`overlay_display_devices`)
     * and enable Android's hidden desktop mode flags directly in-process if `WRITE_SECURE_SETTINGS`
     * is granted.
     */
    fun applyVirtualSecondDisplay(context: Context, resolutionSpec: String): Pair<Boolean, String> {
        val current = refreshStatus(context)
        if (!current.hasWriteSecureSettings) {
            return false to "Wireless Debugging authorization required. Tap 'Run via Wireless Debugging (No PC)' below."
        }
        return try {
            val cr = context.contentResolver
            if (resolutionSpec.isBlank()) {
                Settings.Global.putString(cr, "overlay_display_devices", null)
            } else {
                Settings.Global.putString(cr, "overlay_display_devices", resolutionSpec)
                Settings.Global.putInt(cr, "force_desktop_mode_on_external_displays", 1)
                Settings.Global.putInt(cr, "enable_freeform_support", 1)
                Settings.Global.putInt(cr, "force_resizable_activities", 1)
            }
            refreshStatus(context)
            OmniOSDisplayProjectionManager.refreshExternalDisplays()
            val msg = if (resolutionSpec.isBlank()) {
                "Virtual 2nd display removed."
            } else {
                "Virtual 2nd display ($resolutionSpec) created and ready for OmniOS casting."
            }
            true to msg
        } catch (e: Exception) {
            false to "Failed to apply settings: ${e.message}"
        }
    }

    /**
     * Executes the 2nd display creation on-device without a computer using Wireless Debugging
     * (`127.0.0.1`).
     */
    suspend fun executeOnDeviceWirelessAdb2ndDisplay(
        context: Context,
        pairPortInput: String,
        pairingCodeInput: String,
        connectPortInput: String,
        resolutionSpec: String
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        _status.value = _status.value.copy(
            isRunningCommand = true,
            lastExecutionLog = "Running on-device Wireless Debugging 2nd display setup..."
        )

        try {
            // 1. Direct fast-path if WRITE_SECURE_SETTINGS is already granted
            val initial = refreshStatus(context)
            if (initial.hasWriteSecureSettings) {
                val (ok, msg) = applyVirtualSecondDisplay(context, resolutionSpec)
                _status.value = _status.value.copy(isRunningCommand = false, lastExecutionLog = msg)
                return@withContext ok to msg
            }

            val pkg = context.packageName
            val specArg = if (resolutionSpec.isBlank()) "none" else resolutionSpec
            val shellPayload = if (resolutionSpec.isBlank()) {
                "pm grant $pkg android.permission.WRITE_SECURE_SETTINGS; settings delete global overlay_display_devices"
            } else {
                "pm grant $pkg android.permission.WRITE_SECURE_SETTINGS; " +
                    "settings put global overlay_display_devices $specArg; " +
                    "settings put global force_desktop_mode_on_external_displays 1; " +
                    "settings put global enable_freeform_support 1; " +
                    "settings put global force_resizable_activities 1"
            }

            val pairPort = pairPortInput.trim().toIntOrNull()
                ?: _status.value.discoveredPairPort.takeIf { it > 0 }
                ?: 0
            val pairCode = pairingCodeInput.trim()
            val connectPort = connectPortInput.trim().toIntOrNull()
                ?: _status.value.discoveredConnectPort.takeIf { it > 0 }
                ?: 5555

            val logBuilder = StringBuilder()

            // 2. Locate on-device adb binary if present in system image / APEX
            val adbBinary = findOnDeviceAdbBinary()
            if (adbBinary != null) {
                logBuilder.appendLine("Using on-device ADB: $adbBinary")
                if (pairPort > 0 && pairCode.isNotEmpty()) {
                    logBuilder.appendLine("Pairing 127.0.0.1:$pairPort...")
                    val pairOut = runLocalProcess(
                        context,
                        listOf(adbBinary, "pair", "127.0.0.1:$pairPort", pairCode)
                    )
                    if (pairOut.isNotBlank()) logBuilder.appendLine(pairOut)
                }

                logBuilder.appendLine("Connecting 127.0.0.1:$connectPort...")
                val connOut = runLocalProcess(
                    context,
                    listOf(adbBinary, "connect", "127.0.0.1:$connectPort")
                )
                if (connOut.isNotBlank()) logBuilder.appendLine(connOut)

                val shellOut = runLocalProcess(
                    context,
                    listOf(adbBinary, "-s", "127.0.0.1:$connectPort", "shell", shellPayload)
                )
                if (shellOut.isNotBlank()) logBuilder.appendLine(shellOut)
            }

            // 3. Also attempt direct local shell execution & loopback ADB TCP packet on 127.0.0.1
            runLocalProcess(context, listOf("/system/bin/sh", "-c", shellPayload))
            tryDirectLocalAdbSocketShell("127.0.0.1", connectPort, shellPayload, logBuilder)
            if (connectPort != 5555) {
                tryDirectLocalAdbSocketShell("127.0.0.1", 5555, shellPayload, logBuilder)
            }

            // 4. Verify whether permission or overlay display is now active
            val after = refreshStatus(context)
            if (after.hasWriteSecureSettings) {
                val (ok, msg) = applyVirtualSecondDisplay(context, resolutionSpec)
                val fullMsg = "$msg (1-tap Wireless Debugging grant saved on device)"
                _status.value = _status.value.copy(isRunningCommand = false, lastExecutionLog = fullMsg)
                return@withContext ok to fullMsg
            }

            if ((resolutionSpec.isNotBlank() && after.overlayDisplaySpec == resolutionSpec) ||
                (resolutionSpec.isBlank() && after.overlayDisplaySpec.isBlank())
            ) {
                OmniOSDisplayProjectionManager.refreshExternalDisplays()
                val msg = if (resolutionSpec.isBlank()) {
                    "Virtual 2nd display cleared via Wireless Debugging."
                } else {
                    "Virtual 2nd display ($resolutionSpec) activated via Wireless Debugging!"
                }
                _status.value = _status.value.copy(isRunningCommand = false, lastExecutionLog = msg)
                return@withContext true to msg
            }

            val guidance = buildString {
                if (logBuilder.isNotBlank()) {
                    appendLine(logBuilder.toString().trim())
                }
                append("Enable Wireless Debugging in Developer Options")
                if (pairPort == 0 || pairCode.isEmpty()) {
                    append(", tap 'Pair device with pairing code', enter the Pairing Port & 6-digit Code above, then tap 'Run via Wireless Debugging (No PC)'.")
                } else {
                    append(" and verify the Connect Port & Pairing Code match the active Wireless Debugging screen.")
                }
            }
            _status.value = _status.value.copy(isRunningCommand = false, lastExecutionLog = guidance)
            false to guidance
        } catch (e: Exception) {
            val errMsg = "Wireless Debugging error: ${e.message}"
            _status.value = _status.value.copy(isRunningCommand = false, lastExecutionLog = errMsg)
            false to errMsg
        }
    }

    private fun findOnDeviceAdbBinary(): String? {
        val candidates = listOf(
            "/system/bin/adb",
            "/system/xbin/adb",
            "/apex/com.android.adbd/bin/adb",
            "/vendor/bin/adb",
            "/product/bin/adb"
        )
        for (path in candidates) {
            val f = File(path)
            if (f.exists() && f.canExecute()) return path
        }
        return null
    }

    private fun runLocalProcess(context: Context, command: List<String>): String {
        return try {
            val pb = ProcessBuilder(command).redirectErrorStream(true)
            val env = pb.environment()
            env["HOME"] = context.filesDir.absolutePath
            env["TMPDIR"] = context.cacheDir.absolutePath
            env["ADB_VENDOR_KEYS"] = context.filesDir.absolutePath
            val proc = pb.start()
            proc.waitFor(6, TimeUnit.SECONDS)
            val out = proc.inputStream.bufferedReader().use { it.readText() }.trim()
            if (proc.isAlive) proc.destroyForcibly()
            out
        } catch (e: Exception) {
            e.message ?: ""
        }
    }

    private fun tryDirectLocalAdbSocketShell(
        host: String,
        port: Int,
        shellCommand: String,
        logBuilder: StringBuilder
    ): Boolean {
        if (port <= 0) return false
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 1500)
                socket.soTimeout = 2000
                val out = socket.getOutputStream()
                val input = socket.getInputStream()

                val banner = "host::\u0000".toByteArray(Charsets.UTF_8)
                out.write(buildAdbPacket(0x4e584e43, 0x01000000, 4096, banner))
                out.flush()

                val header = ByteArray(24)
                val read = input.read(header)
                if (read == 24) {
                    val cmd = ByteBuffer.wrap(header, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
                    if (cmd == 0x4e584e43) {
                        val openPayload = "shell:$shellCommand\u0000".toByteArray(Charsets.UTF_8)
                        out.write(buildAdbPacket(0x4e45504f, 1, 0, openPayload))
                        out.flush()
                        Thread.sleep(350)
                        logBuilder.appendLine("Executed shell command on loopback ADB socket $host:$port.")
                        return true
                    }
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun buildAdbPacket(command: Int, arg0: Int, arg1: Int, payload: ByteArray): ByteArray {
        val checksum = payload.fold(0) { acc, b -> acc + (b.toInt() and 0xFF) }
        val buf = ByteBuffer.allocate(24 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(command)
        buf.putInt(arg0)
        buf.putInt(arg1)
        buf.putInt(payload.size)
        buf.putInt(checksum)
        buf.putInt(command xor -1)
        buf.put(payload)
        return buf.array()
    }

    fun openWirelessDebuggingSettings(context: Context): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            try {
                val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    fun buildWirelessAdbSetupCommand(
        context: Context,
        ip: String,
        pairPort: String,
        pairingCode: String,
        connectPort: String,
        resolutionSpec: String
    ): String {
        val pkg = context.packageName
        val host = ip.ifBlank { "127.0.0.1" }
        val cPort = connectPort.ifBlank {
            _status.value.discoveredConnectPort.takeIf { it > 0 }?.toString() ?: "<PORT>"
        }
        val pairPart = if (pairPort.isNotBlank() && pairingCode.isNotBlank()) {
            "adb pair 127.0.0.1:$pairPort $pairingCode && "
        } else ""
        val specCmd = if (resolutionSpec.isBlank()) {
            "settings delete global overlay_display_devices"
        } else {
            "settings put global overlay_display_devices $resolutionSpec && settings put global force_desktop_mode_on_external_displays 1 && settings put global enable_freeform_support 1"
        }
        return "${pairPart}adb connect $host:$cPort && adb -s $host:$cPort shell \"pm grant $pkg android.permission.WRITE_SECURE_SETTINGS && $specCmd\""
    }
}
