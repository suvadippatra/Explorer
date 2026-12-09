package com.troikoss.continuum_explorer.server.omnios

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AndroidMirroredNotification(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val postTime: Long,
    val isClearable: Boolean
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("key", key)
        put("packageName", packageName)
        put("appName", appName)
        put("title", title)
        put("text", text)
        put("postTime", postTime)
        put("time", SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(postTime)))
        put("isClearable", isClearable)
    }
}

/**
 * Real-time Android Notification Bridge for OmniOS.
 * Streams active Android system notifications over the OmniOS delta channel
 * and allows remote dismissal directly from projected desktop toasts or Notification Center.
 */
class OmniOSNotificationBridgeService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        OmniOSNotificationBridge.attachService(this)
        OmniOSNotificationBridge.syncActiveNotifications(this)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        OmniOSNotificationBridge.detachService(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return
        OmniOSNotificationBridge.handleNotificationPosted(this, sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        if (sbn == null) return
        OmniOSNotificationBridge.handleNotificationRemoved(sbn)
    }
}

object OmniOSNotificationBridge {
    @Volatile
    private var activeService: OmniOSNotificationBridgeService? = null

    private val _notifications = MutableStateFlow<List<AndroidMirroredNotification>>(emptyList())
    val notifications: StateFlow<List<AndroidMirroredNotification>> = _notifications.asStateFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    fun attachService(service: OmniOSNotificationBridgeService) {
        activeService = service
        _isConnected.value = true
    }

    fun detachService(service: OmniOSNotificationBridgeService) {
        if (activeService === service) {
            activeService = null
            _isConnected.value = false
        }
    }

    fun isNotificationAccessEnabled(context: Context): Boolean {
        return try {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
            val expected = ComponentName(context.packageName, OmniOSNotificationBridgeService::class.java.name)
            flat.split(":").any { raw ->
                val cn = ComponentName.unflattenFromString(raw)
                cn != null && cn.packageName == expected.packageName && cn.className == expected.className
            }
        } catch (_: Exception) {
            false
        }
    }

    fun openNotificationAccessSettings(context: Context): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun syncActiveNotifications(service: OmniOSNotificationBridgeService) {
        try {
            val list = service.activeNotifications
                ?.mapNotNull { convertSbn(service, it) }
                ?.sortedByDescending { it.postTime }
                ?.take(25)
                .orEmpty()
            _notifications.value = list
            OmniOSStateEngine.broadcastAndroidNotificationFeed(buildNotificationsJsonArray())
        } catch (_: Exception) {
        }
    }

    fun handleNotificationPosted(service: OmniOSNotificationBridgeService, sbn: StatusBarNotification) {
        val converted = convertSbn(service, sbn) ?: return
        val current = _notifications.value.filterNot { it.key == converted.key }.toMutableList()
        current.add(0, converted)
        _notifications.value = current.take(25)

        val admin = OmniOSAdminConfigStore.settings.value
        val suppressToast = admin.dndEnabled || admin.presentationModeEnabled
        OmniOSStateEngine.broadcastAndroidNotificationEvent(
            action = "posted",
            item = converted,
            suppressToast = suppressToast
        )
    }

    fun handleNotificationRemoved(sbn: StatusBarNotification) {
        val key = sbn.key ?: return
        val next = _notifications.value.filterNot { it.key == key }
        if (next.size != _notifications.value.size) {
            _notifications.value = next
            OmniOSStateEngine.broadcastAndroidNotificationRemoved(key)
        }
    }

    fun dismissNotification(key: String): Boolean {
        if (key.isBlank()) return false
        val svc = activeService
        return try {
            svc?.cancelNotification(key)
            _notifications.value = _notifications.value.filterNot { it.key == key }
            OmniOSStateEngine.broadcastAndroidNotificationRemoved(key)
            svc != null
        } catch (_: Exception) {
            false
        }
    }

    fun clearAllClearable(): Boolean {
        val svc = activeService ?: return false
        return try {
            svc.cancelAllNotifications()
            _notifications.value = _notifications.value.filterNot { it.isClearable }
            OmniOSStateEngine.broadcastAndroidNotificationFeed(buildNotificationsJsonArray())
            true
        } catch (_: Exception) {
            false
        }
    }

    fun buildNotificationsJsonArray(): JSONArray {
        val arr = JSONArray()
        _notifications.value.forEach { arr.put(it.toJson()) }
        return arr
    }

    private fun convertSbn(context: Context, sbn: StatusBarNotification): AndroidMirroredNotification? {
        if (sbn.packageName == context.packageName) return null
        val notif = sbn.notification ?: return null
        if ((notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return null

        val extras = notif.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val bodyText = bigText.ifBlank {
            extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        }
        if (title.isBlank() && bodyText.isBlank()) return null

        val appName = try {
            val pm = context.packageManager
            val ai = pm.getApplicationInfo(sbn.packageName, 0)
            pm.getApplicationLabel(ai)?.toString()?.takeIf { it.isNotBlank() } ?: sbn.packageName
        } catch (_: Exception) {
            sbn.packageName
        }

        return AndroidMirroredNotification(
            key = sbn.key,
            packageName = sbn.packageName,
            appName = appName,
            title = title.ifBlank { appName },
            text = bodyText,
            postTime = sbn.postTime,
            isClearable = sbn.isClearable
        )
    }
}
