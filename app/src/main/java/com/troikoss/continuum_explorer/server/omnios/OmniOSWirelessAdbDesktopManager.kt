package com.troikoss.continuum_explorer.server.omnios

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Display
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class WirelessAdbDesktopStatus(
    val hasWriteSecureSettings: Boolean = false,
    val forceDesktopModeEnabled: Boolean = false,
    val freeformEnabled: Boolean = false,
    val resizableEnabled: Boolean = false,
    val overlayDisplaySpec: String = "",
    val virtualDisplayDetected: Boolean = false,
    val virtualDisplayId: Int? = null,
    val virtualDisplayName: String = "",
    val lastMessage: String = ""
)

/**
 * Enables Android's hidden Freeform + External Display Desktop Mode and Virtual Secondary Display
 * using Wireless Debugging (ADB over Wi-Fi, zero PC required via on-device ADB/Shizuku/Termux
 * or one-time Wireless ADB grant of `WRITE_SECURE_SETTINGS`).
 */
object OmniOSWirelessAdbDesktopManager {
    private const val TAG = "WirelessAdbDesktop"

    const val PRESET_HD = "1280x720/160"
    const val PRESET_FHD = "1920x1080/240"
    const val PRESET_WIDE = "1600x900/200"

    private val _status = MutableStateFlow(WirelessAdbDesktopStatus())
    val status: StateFlow<WirelessAdbDesktopStatus> = _status.asStateFlow()

    fun refreshStatus(context: Context): WirelessAdbDesktopStatus {
        val granted = context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED
        val resolver = context.contentResolver

        val forceDesktop = runCatching {
            Settings.Global.getInt(resolver, "force_desktop_mode_on_external_displays", 0) == 1
        }.getOrDefault(false)
        val freeform = runCatching {
            Settings.Global.getInt(resolver, "enable_freeform_support", 0) == 1
        }.getOrDefault(false)
        val resizable = runCatching {
            Settings.Global.getInt(resolver, "force_resizable_activities", 0) == 1
        }.getOrDefault(false)
        val overlaySpec = runCatching {
            Settings.Global.getString(resolver, "overlay_display_devices").orEmpty()
        }.getOrDefault("")

        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val secondary = dm?.displays?.firstOrNull { d ->
            d.displayId != Display.DEFAULT_DISPLAY &&
                (d.name.contains("Overlay", ignoreCase = true) ||
                    d.name.contains("Simulated", ignoreCase = true) ||
                    d.name.contains("Virtual", ignoreCase = true) ||
                    overlaySpec.isNotBlank())
        }

        val snapshot = WirelessAdbDesktopStatus(
            hasWriteSecureSettings = granted,
            forceDesktopModeEnabled = forceDesktop,
            freeformEnabled = freeform,
            resizableEnabled = resizable,
            overlayDisplaySpec = overlaySpec,
            virtualDisplayDetected = secondary != null,
            virtualDisplayId = secondary?.displayId,
            virtualDisplayName = secondary?.name.orEmpty(),
            lastMessage = _status.value.lastMessage
        )
        _status.value = snapshot
        return snapshot
    }

    /**
     * Activates Android's hidden Desktop Mode + creates a simulated secondary display directly
     * when `WRITE_SECURE_SETTINGS` has been granted via Wireless Debugging.
     */
    fun enableHiddenDesktopAndVirtualDisplay(
        context: Context,
        resolutionSpec: String = PRESET_FHD
    ): Pair<Boolean, String> {
        val current = refreshStatus(context)
        if (!current.hasWriteSecureSettings) {
            val msg = "Run the one-time Wireless Debugging ADB grant below to unlock direct toggle."
            _status.value = current.copy(lastMessage = msg)
            return false to msg
        }

        return try {
            val resolver = context.contentResolver
            Settings.Global.putInt(resolver, "force_desktop_mode_on_external_displays", 1)
            Settings.Global.putInt(resolver, "enable_freeform_support", 1)
            Settings.Global.putInt(resolver, "force_resizable_activities", 1)
            Settings.Global.putString(resolver, "overlay_display_devices", resolutionSpec)
            val msg = "Hidden Android Desktop Mode enabled ($resolutionSpec). Ready to cast!"
            refreshStatus(context)
            _status.value = _status.value.copy(lastMessage = msg)
            true to msg
        } catch (e: SecurityException) {
            Log.w(TAG, "WRITE_SECURE_SETTINGS blocked: ${e.message}")
            val msg = "Permission required: run the Wireless ADB grant command first."
            _status.value = current.copy(lastMessage = msg)
            false to msg
        } catch (e: Exception) {
            val msg = "Failed to toggle Desktop Mode: ${e.message}"
            _status.value = current.copy(lastMessage = msg)
            false to msg
        }
    }

    fun disableVirtualDesktopDisplay(context: Context): Pair<Boolean, String> {
        val current = refreshStatus(context)
        if (!current.hasWriteSecureSettings) {
            return false to "Grant WRITE_SECURE_SETTINGS via Wireless Debugging first."
        }
        return try {
            Settings.Global.putString(context.contentResolver, "overlay_display_devices", "")
            val msg = "Virtual Desktop display removed."
            refreshStatus(context)
            _status.value = _status.value.copy(lastMessage = msg)
            true to msg
        } catch (e: Exception) {
            false to "Unable to disable overlay display: ${e.message}"
        }
    }

    /**
     * Generates the exact Wireless Debugging ADB command (usable on-device with Termux/LADB/Shizuku
     * or any Wi-Fi ADB client without a PC) to pair, unlock direct toggle, and spin up Android's
     * hidden Desktop Mode virtual display.
     */
    fun buildWirelessAdbSetupCommand(
        context: Context,
        ip: String,
        pairPort: String,
        pairingCode: String,
        connectPort: String,
        resolutionSpec: String = PRESET_FHD
    ): String {
        val pkg = context.packageName
        val safeIp = ip.ifBlank { "127.0.0.1" }
        val lines = mutableListOf<String>()
        if (pairPort.isNotBlank() && pairingCode.isNotBlank()) {
            lines += "adb pair $safeIp:$pairPort $pairingCode"
        }
        if (connectPort.isNotBlank()) {
            lines += "adb connect $safeIp:$connectPort"
        }
        lines += "adb shell pm grant $pkg android.permission.WRITE_SECURE_SETTINGS"
        lines += "adb shell settings put global force_desktop_mode_on_external_displays 1"
        lines += "adb shell settings put global enable_freeform_support 1"
        lines += "adb shell settings put global force_resizable_activities 1"
        lines += "adb shell settings put global overlay_display_devices $resolutionSpec"
        return lines.joinToString(" && \\\n")
    }

    /**
     * Launches Android Developer Options / Wireless Debugging settings directly.
     */
    fun openWirelessDebuggingSettings(context: Context): Boolean {
        val intents = listOf(
            Intent("android.settings.WIFI_DEBUGGING_SETTINGS"),
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
            }
        }
        return false
    }

    fun getAndroidVersionLabel(): String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
}
