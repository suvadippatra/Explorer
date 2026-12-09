package com.troikoss.continuum_explorer.server.omnios

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class InstalledAndroidAppInfo(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("packageName", packageName)
        put("label", label)
        put("isSystemApp", isSystemApp)
        put("iconUrl", "/api/omnios/apps/icon?pkg=${URLEncoder.encode(packageName, "UTF-8")}")
    }
}

/**
 * Indexes launchable installed Android apps via PackageManager, caches lightweight 64x64 PNG icons,
 * and launches phone apps onto an attached secondary/Virtual Display (when available) or the host device.
 */
object OmniOSInstalledAppsBridge {
    private const val CACHE_TTL_MS = 45_000L
    private const val ICON_SIZE_PX = 64

    @Volatile
    private var cachedApps: List<InstalledAndroidAppInfo> = emptyList()

    @Volatile
    private var lastLoadedMs: Long = 0L

    private val iconPngCache = ConcurrentHashMap<String, ByteArray>()

    fun getInstalledApps(context: Context, forceRefresh: Boolean = false): List<InstalledAndroidAppInfo> {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedApps.isNotEmpty() && (now - lastLoadedMs) < CACHE_TTL_MS) {
            return cachedApps
        }
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }
        } catch (_: Exception) {
            emptyList()
        }

        val seen = HashSet<String>()
        val list = ArrayList<InstalledAndroidAppInfo>(resolved.size)
        for (ri in resolved) {
            val ai = ri.activityInfo?.applicationInfo ?: continue
            val pkg = ai.packageName ?: continue
            if (pkg == context.packageName || !seen.add(pkg)) continue
            val label = try {
                ri.loadLabel(pm)?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: pkg
            } catch (_: Exception) {
                pkg
            }
            val isSys = (ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
            list.add(InstalledAndroidAppInfo(packageName = pkg, label = label, isSystemApp = isSys))
        }
        list.sortBy { it.label.lowercase() }
        cachedApps = list
        lastLoadedMs = now
        return list
    }

    fun getInstalledAppsJson(context: Context, query: String = "", forceRefresh: Boolean = false): JSONObject {
        val apps = getInstalledApps(context, forceRefresh)
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) apps else apps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
        val arr = JSONArray()
        filtered.forEach { arr.put(it.toJson()) }
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val secondaryDisplay = dm?.displays?.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
        return JSONObject().apply {
            put("success", true)
            put("count", filtered.size)
            put("hasSecondaryDisplay", secondaryDisplay != null)
            put("secondaryDisplayId", secondaryDisplay?.displayId ?: -1)
            put("apps", arr)
        }
    }

    fun getAppIconPng(context: Context, packageName: String): ByteArray? {
        if (packageName.isBlank()) return null
        iconPngCache[packageName]?.let { return it }
        return try {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            val bytes = drawableToPngBytes(drawable)
            if (bytes != null) {
                if (iconPngCache.size > 160) {
                    iconPngCache.clear()
                }
                iconPngCache[packageName] = bytes
            }
            bytes
        } catch (_: Exception) {
            null
        }
    }

    fun launchInstalledApp(
        context: Context,
        packageName: String,
        preferSecondaryDisplay: Boolean = true
    ): JSONObject {
        if (packageName.isBlank()) {
            return JSONObject().put("success", false).put("error", "Package name required")
        }
        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName)
            ?: return JSONObject().put("success", false).put("error", "App cannot be launched")

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val secondaryDisplay = if (preferSecondaryDisplay) {
            dm?.displays?.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
        } else {
            null
        }

        return try {
            val launchedOnSecondary = if (secondaryDisplay != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val options = ActivityOptions.makeBasic().apply {
                    setLaunchDisplayId(secondaryDisplay.displayId)
                }
                context.startActivity(launchIntent, options.toBundle())
                true
            } else {
                context.startActivity(launchIntent)
                false
            }
            val label = try {
                val ai = pm.getApplicationInfo(packageName, 0)
                pm.getApplicationLabel(ai)?.toString() ?: packageName
            } catch (_: Exception) {
                packageName
            }
            JSONObject().apply {
                put("success", true)
                put("packageName", packageName)
                put("label", label)
                put("launchedOnSecondaryDisplay", launchedOnSecondary)
                put("displayId", if (launchedOnSecondary) secondaryDisplay?.displayId ?: -1 else Display.DEFAULT_DISPLAY)
                put(
                    "message",
                    if (launchedOnSecondary) "Launched $label on Virtual/External Display"
                    else "Launched $label on Android Host"
                )
            }
        } catch (e: Exception) {
            JSONObject()
                .put("success", false)
                .put("error", e.message ?: "Failed to launch app")
        }
    }

    private fun drawableToPngBytes(drawable: Drawable): ByteArray? {
        val bmp = if (drawable is BitmapDrawable && drawable.bitmap != null) {
            Bitmap.createScaledBitmap(drawable.bitmap, ICON_SIZE_PX, ICON_SIZE_PX, true)
        } else {
            Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888).also { bitmap ->
                val canvas = Canvas(bitmap)
                drawable.setBounds(0, 0, canvas.width, canvas.height)
                drawable.draw(canvas)
            }
        }
        return try {
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
            out.toByteArray()
        } catch (_: Exception) {
            null
        } finally {
            if (drawable !is BitmapDrawable || bmp !== drawable.bitmap) {
                runCatching { bmp.recycle() }
            }
        }
    }
}
