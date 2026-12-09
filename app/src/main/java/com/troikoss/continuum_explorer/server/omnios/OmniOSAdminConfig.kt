package com.troikoss.continuum_explorer.server.omnios

import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class OmniOSAppCategory {
    MY_SUITE,
    OMNIOS_CORE
}

data class OmniOSAppDescriptor(
    val id: String,
    val name: String,
    val category: OmniOSAppCategory,
    val defaultEnabled: Boolean = true
)

enum class OmniOSResolutionPreset(
    val id: String,
    val label: String,
    val width: Int,
    val height: Int,
    val streamMaxWidth: Int,
    val streamMaxHeight: Int,
    val adbSpec: String
) {
    AUTO("auto", "Auto", 0, 0, 1920, 1080, "1920x1080/240"),
    HD_720("720p", "720p", 1280, 720, 1280, 720, "1280x720/160"),
    HD_900("900p", "900p", 1600, 900, 1600, 900, "1600x900/200"),
    FHD_1080("1080p", "1080p", 1920, 1080, 1920, 1080, "1920x1080/240"),
    QHD_1440("1440p", "1440p", 2560, 1440, 1920, 1080, "2560x1440/320"),
    UHD_4K("4k", "4K", 3840, 2160, 1920, 1080, "3840x2160/480");

    companion object {
        fun fromId(raw: String?): OmniOSResolutionPreset {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.id == normalized } ?: AUTO
        }
    }
}

/**
 * Persisted Host Admin Governance configuration for OmniOS Casting.
 * Strictly authoritative on the Android host device and pushed in real time
 * over WebSocket (`ADMIN_CONFIG`) to all connected OmniOS displays.
 */
data class OmniOSAdminSettings(
    val allowedApps: Set<String> = OmniOSAppCatalog.defaultAllowedIds,
    val touchInputEnabled: Boolean = true,
    val audioRoute: String = "receiver", // "receiver" | "host" | "both"
    val brightness: Int = 100,           // 15..100 software luminance
    val theme: String = "dex",           // "dex" | "macos" | "windows" | "linux"
    val darkMode: Boolean = true,
    val animationDurationMs: Int = 300,
    val textScalePercent: Int = 100,     // 80..160 live cast text scale
    val uiDensityPercent: Int = 100,     // 85..150 live cast UI & icon scale
    val cursorSpeedPercent: Int = 100,   // 50..250 host touchpad speed
    val requireHostApproval: Boolean = false,
    val fullStorageAccessEnabled: Boolean = false,
    val showDesktopIcons: Boolean = false,
    val nightLightEnabled: Boolean = false,
    val networkServicesEnabled: Boolean = true,
    val dndEnabled: Boolean = false,
    val presentationModeEnabled: Boolean = false,
    val activeCastMethod: String = "web", // "wireless" | "web" | "wired" | "receiver" | "builtin"
    val projectionResolution: String = "auto", // "auto" | "720p" | "900p" | "1080p" | "1440p" | "4k"
    val settingsVisibility: Map<String, Boolean> = defaultSettingsVisibility(),
    val sharedCastPaths: List<String> = emptyList(),
    val customIcons: Map<String, String> = emptyMap()
) {
    val resolutionPreset: OmniOSResolutionPreset
        get() = OmniOSResolutionPreset.fromId(projectionResolution)
    fun toJson(): JSONObject = JSONObject().apply {
        put("touchInputEnabled", touchInputEnabled)
        put("audioRoute", audioRoute)
        put("brightness", brightness)
        put("theme", theme)
        put("darkMode", darkMode)
        put("animationDuration", animationDurationMs)
        put("textScalePercent", textScalePercent)
        put("uiDensityPercent", uiDensityPercent)
        put("cursorSpeedPercent", cursorSpeedPercent)
        put("requireHostApproval", requireHostApproval)
        put("fullStorageAccessEnabled", fullStorageAccessEnabled)
        put("showDesktopIcons", showDesktopIcons)
        put("nightLightEnabled", nightLightEnabled)
        put("networkServicesEnabled", networkServicesEnabled)
        put("dndEnabled", dndEnabled)
        put("presentationModeEnabled", presentationModeEnabled)
        put("activeCastMethod", activeCastMethod)
        put("projectionResolution", projectionResolution)
        put("resolutionPreset", JSONObject().apply {
            val preset = resolutionPreset
            put("id", preset.id)
            put("label", preset.label)
            put("width", preset.width)
            put("height", preset.height)
            put("streamMaxWidth", preset.streamMaxWidth)
            put("streamMaxHeight", preset.streamMaxHeight)
            put("adbSpec", preset.adbSpec)
        })
        put("allowedApps", JSONArray(allowedApps.toList()))
        put("settingsVisibility", JSONObject().apply {
            settingsVisibility.forEach { (k, v) -> put(k, v) }
        })
        put("sharedPathsCount", sharedCastPaths.size)
        if (customIcons.isNotEmpty()) {
            put("customIcons", JSONObject().apply {
                customIcons.forEach { (k, v) -> put(k, v) }
            })
        }
    }

    companion object {
        fun defaultSettingsVisibility(): Map<String, Boolean> = mapOf(
            "appearance" to true,
            "animation" to true,
            "sound" to true,
            "storage" to true,
            "host" to true
        )
    }
}

/**
 * Authoritative registry of My Suite mini-apps and OmniOS core desktop apps
 * available for Host Admin whitelisting inside OmniOS.
 */
object OmniOSAppCatalog {
    val allApps: List<OmniOSAppDescriptor> = listOf(
        // My Suite Mini-Apps
        OmniOSAppDescriptor("files", "File Manager", OmniOSAppCategory.MY_SUITE),
        OmniOSAppDescriptor("office_viewer", "Office & Slides", OmniOSAppCategory.MY_SUITE),
        OmniOSAppDescriptor("markdown_studio", "Markdown Studio", OmniOSAppCategory.MY_SUITE),
        OmniOSAppDescriptor("code_studio", "Code Studio", OmniOSAppCategory.MY_SUITE),
        OmniOSAppDescriptor("table_studio", "Table Studio", OmniOSAppCategory.MY_SUITE),
        OmniOSAppDescriptor("photo_studio", "Photo Studio", OmniOSAppCategory.MY_SUITE),
        OmniOSAppDescriptor("file_converter", "File Converter", OmniOSAppCategory.MY_SUITE),
        // OmniOS Core Desktop Apps
        OmniOSAppDescriptor("host_connect", "Host Connect", OmniOSAppCategory.OMNIOS_CORE),
        OmniOSAppDescriptor("browser", "Web Browser", OmniOSAppCategory.OMNIOS_CORE),
        OmniOSAppDescriptor("syncplay", "SyncPlay", OmniOSAppCategory.OMNIOS_CORE),
        OmniOSAppDescriptor("video", "Video Player", OmniOSAppCategory.OMNIOS_CORE),
        OmniOSAppDescriptor("music", "Music", OmniOSAppCategory.OMNIOS_CORE),
        OmniOSAppDescriptor("pdf", "PDF Reader", OmniOSAppCategory.OMNIOS_CORE),
        OmniOSAppDescriptor("terminal", "Terminal", OmniOSAppCategory.OMNIOS_CORE),
        OmniOSAppDescriptor("sysmon", "System Monitor", OmniOSAppCategory.OMNIOS_CORE),
        OmniOSAppDescriptor("settings", "Settings", OmniOSAppCategory.OMNIOS_CORE)
    )

    val mySuiteApps: List<OmniOSAppDescriptor> = allApps.filter { it.category == OmniOSAppCategory.MY_SUITE }
    val coreApps: List<OmniOSAppDescriptor> = allApps.filter { it.category == OmniOSAppCategory.OMNIOS_CORE }
    val defaultAllowedIds: Set<String> = allApps.filter { it.defaultEnabled }.map { it.id }.toSet()

    fun findById(id: String): OmniOSAppDescriptor? = allApps.firstOrNull { it.id == id }
}

/**
 * SharedPreferences-backed reactive store for [OmniOSAdminSettings].
 */
object OmniOSAdminConfigStore {
    private const val PREFS_NAME = "omnios_admin_governance_prefs"
    private const val KEY_ALLOWED_APPS = "allowed_apps"
    private const val KEY_CATALOG_V2_MIGRATED = "catalog_v2_migrated"
    private const val KEY_CATALOG_V3_MIGRATED = "catalog_v3_migrated"
    private const val KEY_TOUCH_ENABLED = "touch_enabled"
    private const val KEY_AUDIO_ROUTE = "audio_route"
    private const val KEY_BRIGHTNESS = "brightness"
    private const val KEY_THEME = "theme"
    private const val KEY_DARK_MODE = "dark_mode"
    private const val KEY_ANIM_DURATION = "anim_duration"
    private const val KEY_TEXT_SCALE = "text_scale_percent"
    private const val KEY_UI_DENSITY = "ui_density_percent"
    private const val KEY_CURSOR_SPEED = "cursor_speed_percent"
    private const val KEY_REQUIRE_APPROVAL = "require_host_approval"
    private const val KEY_FULL_STORAGE = "full_storage_access_enabled"
    private const val KEY_SHOW_DESKTOP_ICONS = "show_desktop_icons"
    private const val KEY_NIGHT_LIGHT = "night_light_enabled"
    private const val KEY_NETWORK_SERVICES = "network_services_enabled"
    private const val KEY_DND_ENABLED = "dnd_enabled"
    private const val KEY_PRESENTATION_MODE = "presentation_mode_enabled"
    private const val KEY_ACTIVE_CAST_METHOD = "active_cast_method"
    private const val KEY_PROJECTION_RESOLUTION = "projection_resolution"
    private const val KEY_SETTINGS_VIS = "settings_visibility"
    private const val KEY_SHARED_PATHS = "shared_cast_paths"

    private var prefs: SharedPreferences? = null

    private val _settings = MutableStateFlow(OmniOSAdminSettings())
    val settings: StateFlow<OmniOSAdminSettings> = _settings.asStateFlow()

    @Volatile
    var onConfigChangedListener: ((OmniOSAdminSettings) -> Unit)? = null

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp

        val rawStoredApps = sp.getStringSet(KEY_ALLOWED_APPS, null)
            ?.filter { OmniOSAppCatalog.findById(it) != null }
            ?.toMutableSet()
        val storedApps = if (rawStoredApps == null) {
            OmniOSAppCatalog.defaultAllowedIds
        } else {
            if (!sp.getBoolean(KEY_CATALOG_V2_MIGRATED, false) || !sp.getBoolean(KEY_CATALOG_V3_MIGRATED, false)) {
                rawStoredApps.add("office_viewer")
                rawStoredApps.add("browser")
                rawStoredApps.add("host_connect")
                sp.edit()
                    .putStringSet(KEY_ALLOWED_APPS, rawStoredApps)
                    .putBoolean(KEY_CATALOG_V2_MIGRATED, true)
                    .putBoolean(KEY_CATALOG_V3_MIGRATED, true)
                    .apply()
            }
            rawStoredApps.toSet()
        }

        val visMap = OmniOSAdminSettings.defaultSettingsVisibility().toMutableMap()
        sp.getString(KEY_SETTINGS_VIS, null)?.let { raw ->
            try {
                val obj = JSONObject(raw)
                visMap.keys.forEach { key ->
                    if (obj.has(key)) visMap[key] = obj.optBoolean(key, true)
                }
            } catch (_: Exception) {}
        }

        // Start every session with a blank file list so the host explicitly adds files/folders anytime while OmniOS is running.
        sp.edit()
            .putBoolean(KEY_FULL_STORAGE, false)
            .remove(KEY_SHARED_PATHS)
            .apply()

        _settings.value = OmniOSAdminSettings(
            allowedApps = storedApps,
            touchInputEnabled = sp.getBoolean(KEY_TOUCH_ENABLED, true),
            audioRoute = sp.getString(KEY_AUDIO_ROUTE, "receiver") ?: "receiver",
            brightness = sp.getInt(KEY_BRIGHTNESS, 100).coerceIn(15, 100),
            theme = sp.getString(KEY_THEME, "dex") ?: "dex",
            darkMode = sp.getBoolean(KEY_DARK_MODE, true),
            animationDurationMs = sp.getInt(KEY_ANIM_DURATION, 300).coerceIn(100, 800),
            textScalePercent = sp.getInt(KEY_TEXT_SCALE, 100).coerceIn(80, 160),
            uiDensityPercent = sp.getInt(KEY_UI_DENSITY, 100).coerceIn(85, 150),
            cursorSpeedPercent = sp.getInt(KEY_CURSOR_SPEED, 100).coerceIn(50, 250),
            requireHostApproval = sp.getBoolean(KEY_REQUIRE_APPROVAL, false),
            fullStorageAccessEnabled = false,
            showDesktopIcons = sp.getBoolean(KEY_SHOW_DESKTOP_ICONS, false),
            nightLightEnabled = sp.getBoolean(KEY_NIGHT_LIGHT, false),
            networkServicesEnabled = sp.getBoolean(KEY_NETWORK_SERVICES, true),
            dndEnabled = sp.getBoolean(KEY_DND_ENABLED, false),
            presentationModeEnabled = sp.getBoolean(KEY_PRESENTATION_MODE, false),
            activeCastMethod = sp.getString(KEY_ACTIVE_CAST_METHOD, "web") ?: "web",
            projectionResolution = OmniOSResolutionPreset.fromId(sp.getString(KEY_PROJECTION_RESOLUTION, "auto")).id,
            settingsVisibility = visMap,
            sharedCastPaths = emptyList()
        )
    }

    private fun persistAndNotify(transform: (OmniOSAdminSettings) -> OmniOSAdminSettings) {
        val updated = _settings.updateAndGet(transform)
        prefs?.edit()?.apply {
            putStringSet(KEY_ALLOWED_APPS, updated.allowedApps)
            putBoolean(KEY_CATALOG_V2_MIGRATED, true)
            putBoolean(KEY_TOUCH_ENABLED, updated.touchInputEnabled)
            putString(KEY_AUDIO_ROUTE, updated.audioRoute)
            putInt(KEY_BRIGHTNESS, updated.brightness)
            putString(KEY_THEME, updated.theme)
            putBoolean(KEY_DARK_MODE, updated.darkMode)
            putInt(KEY_ANIM_DURATION, updated.animationDurationMs)
            putInt(KEY_TEXT_SCALE, updated.textScalePercent)
            putInt(KEY_UI_DENSITY, updated.uiDensityPercent)
            putInt(KEY_CURSOR_SPEED, updated.cursorSpeedPercent)
            putBoolean(KEY_REQUIRE_APPROVAL, updated.requireHostApproval)
            putBoolean(KEY_FULL_STORAGE, updated.fullStorageAccessEnabled)
            putBoolean(KEY_SHOW_DESKTOP_ICONS, updated.showDesktopIcons)
            putBoolean(KEY_NIGHT_LIGHT, updated.nightLightEnabled)
            putBoolean(KEY_NETWORK_SERVICES, updated.networkServicesEnabled)
            putBoolean(KEY_DND_ENABLED, updated.dndEnabled)
            putBoolean(KEY_PRESENTATION_MODE, updated.presentationModeEnabled)
            putString(KEY_ACTIVE_CAST_METHOD, updated.activeCastMethod)
            putString(KEY_PROJECTION_RESOLUTION, updated.projectionResolution)
            putString(KEY_SETTINGS_VIS, JSONObject().apply {
                updated.settingsVisibility.forEach { (k, v) -> put(k, v) }
            }.toString())
            putString(KEY_SHARED_PATHS, JSONArray(updated.sharedCastPaths).toString())
            apply()
        }
        onConfigChangedListener?.invoke(updated)
    }

    private inline fun MutableStateFlow<OmniOSAdminSettings>.updateAndGet(
        transform: (OmniOSAdminSettings) -> OmniOSAdminSettings
    ): OmniOSAdminSettings {
        var result = value
        update { current ->
            result = transform(current)
            result
        }
        return result
    }

    fun setAppAllowed(appId: String, allowed: Boolean) {
        if (OmniOSAppCatalog.findById(appId) == null) return
        persistAndNotify { cur ->
            val next = cur.allowedApps.toMutableSet()
            if (allowed) next.add(appId) else next.remove(appId)
            cur.copy(allowedApps = next)
        }
    }

    fun setAllowedApps(appIds: Set<String>) {
        val valid = appIds.filter { OmniOSAppCatalog.findById(it) != null }.toSet()
        persistAndNotify { it.copy(allowedApps = valid) }
    }

    fun setTouchInputEnabled(enabled: Boolean) {
        persistAndNotify { it.copy(touchInputEnabled = enabled) }
    }

    fun setAudioRoute(route: String) {
        val normalized = when (route.lowercase()) {
            "host", "both", "receiver" -> route.lowercase()
            else -> "receiver"
        }
        persistAndNotify { it.copy(audioRoute = normalized) }
    }

    fun setBrightness(percent: Int) {
        persistAndNotify { it.copy(brightness = percent.coerceIn(15, 100)) }
    }

    fun setTheme(themeId: String) {
        val normalized = when (themeId.lowercase()) {
            "android", "dex" -> "dex"
            "macos", "windows", "linux" -> themeId.lowercase()
            else -> "dex"
        }
        persistAndNotify { it.copy(theme = normalized) }
    }

    fun setDarkMode(dark: Boolean) {
        persistAndNotify { it.copy(darkMode = dark) }
    }

    fun setAnimationDuration(durationMs: Int) {
        persistAndNotify { it.copy(animationDurationMs = durationMs.coerceIn(100, 800)) }
    }

    fun setTextScalePercent(percent: Int) {
        persistAndNotify { it.copy(textScalePercent = percent.coerceIn(80, 160)) }
    }

    fun setUiDensityPercent(percent: Int) {
        persistAndNotify { it.copy(uiDensityPercent = percent.coerceIn(85, 150)) }
    }

    fun setCursorSpeedPercent(percent: Int) {
        persistAndNotify { it.copy(cursorSpeedPercent = percent.coerceIn(50, 250)) }
    }

    fun setRequireHostApproval(required: Boolean) {
        persistAndNotify { it.copy(requireHostApproval = required) }
    }

    fun setFullStorageAccessEnabled(enabled: Boolean) {
        persistAndNotify { it.copy(fullStorageAccessEnabled = enabled) }
    }

    fun setShowDesktopIcons(enabled: Boolean) {
        persistAndNotify { it.copy(showDesktopIcons = enabled) }
    }

    fun setNightLightEnabled(enabled: Boolean) {
        persistAndNotify { it.copy(nightLightEnabled = enabled) }
    }

    fun setNetworkServicesEnabled(enabled: Boolean) {
        persistAndNotify { it.copy(networkServicesEnabled = enabled) }
    }

    fun setDndEnabled(enabled: Boolean) {
        persistAndNotify { it.copy(dndEnabled = enabled) }
    }

    fun setPresentationModeEnabled(enabled: Boolean) {
        persistAndNotify {
            it.copy(
                presentationModeEnabled = enabled,
                dndEnabled = if (enabled) true else it.dndEnabled,
                showDesktopIcons = if (enabled) false else it.showDesktopIcons
            )
        }
    }

    fun setActiveCastMethod(method: String) {
        val normalized = when (method.lowercase()) {
            "wireless", "web", "wired", "receiver", "builtin" -> method.lowercase()
            else -> "web"
        }
        persistAndNotify { it.copy(activeCastMethod = normalized) }
    }

    fun setProjectionResolution(resolutionId: String) {
        val preset = OmniOSResolutionPreset.fromId(resolutionId)
        persistAndNotify { it.copy(projectionResolution = preset.id) }
    }

    fun setSettingSectionVisible(section: String, visible: Boolean) {
        persistAndNotify { cur ->
            val next = cur.settingsVisibility.toMutableMap()
            next[section] = visible
            cur.copy(settingsVisibility = next)
        }
    }

    fun addSharedPath(path: String) {
        val file = File(path)
        if (!file.exists()) return
        val canonical = try { file.canonicalPath } catch (_: Exception) { file.absolutePath }
        persistAndNotify { cur ->
            if (cur.sharedCastPaths.contains(canonical)) cur
            else cur.copy(sharedCastPaths = cur.sharedCastPaths + canonical)
        }
    }

    fun addQuickPresetFolder(type: String) {
        val dir = when (type.lowercase()) {
            "downloads", "download" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            "documents" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            "pictures" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            "dcim" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)
            "movies" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            "music" -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            else -> Environment.getExternalStorageDirectory()
        }
        if (dir != null) {
            if (!dir.exists()) try { dir.mkdirs() } catch (_: Exception) {}
            if (dir.exists()) addSharedPath(dir.absolutePath)
        }
    }

    fun removeSharedPath(path: String) {
        persistAndNotify { cur ->
            cur.copy(sharedCastPaths = cur.sharedCastPaths.filterNot { it == path })
        }
    }

    fun clearSharedPaths() {
        persistAndNotify { it.copy(sharedCastPaths = emptyList()) }
    }

    fun setCustomIcon(iconId: String, svgOrDataUri: String) {
        if (iconId.isBlank() || svgOrDataUri.isBlank()) return
        persistAndNotify { cur ->
            val next = cur.customIcons.toMutableMap()
            next[iconId] = svgOrDataUri
            cur.copy(customIcons = next)
        }
    }

    /**
     * Returns the root internal storage directory (`/storage/emulated/0`).
     */
    fun getInternalStorageRoot(): File {
        val envRoot = try { Environment.getExternalStorageDirectory() } catch (_: Exception) { null }
        return if (envRoot != null && envRoot.exists()) envRoot else File("/storage/emulated/0")
    }

    /**
     * Strict host-enforced sandbox validator for Casting file browsing, uploads & downloads.
     * When `fullStorageAccessEnabled` is active, any path inside internal storage is permitted.
     */
    fun isFilePermittedForCasting(target: File): Boolean {
        val targetCanonical = try { target.canonicalPath } catch (_: Exception) { return false }
        val currentSettings = _settings.value
        if (currentSettings.fullStorageAccessEnabled) {
            val storageRoot = getInternalStorageRoot()
            val storageCanonical = try { storageRoot.canonicalPath } catch (_: Exception) { "/storage/emulated/0" }
            if (targetCanonical == storageCanonical ||
                targetCanonical.startsWith("$storageCanonical${File.separator}") ||
                targetCanonical.startsWith("/storage/emulated/0")
            ) {
                return true
            }
        }
        if (!target.exists()) return false
        for (shared in currentSettings.sharedCastPaths) {
            val sharedFile = File(shared)
            if (!sharedFile.exists()) continue
            val rootCanonical = try { sharedFile.canonicalPath } catch (_: Exception) { continue }
            if (sharedFile.isDirectory) {
                if (targetCanonical == rootCanonical || targetCanonical.startsWith("$rootCanonical${File.separator}")) {
                    return true
                }
            } else if (targetCanonical == rootCanonical) {
                return true
            }
        }
        return false
    }
}

