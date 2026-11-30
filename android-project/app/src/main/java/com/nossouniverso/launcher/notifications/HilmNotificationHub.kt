package com.nossouniverso.launcher.notifications

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

data class HilmNotificationItem(
    val key: String,
    val packageName: String,
    val title: String,
    val text: String,
    val postTime: Long,
    val contentIntent: PendingIntent?
)

object HilmNotificationHub {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    @Volatile
    private var activeByPackage: Map<String, List<HilmNotificationItem>> = emptyMap()

    @Volatile
    private var serviceRef: WeakReference<HilmNotificationListenerService>? = null

    fun attachService(service: HilmNotificationListenerService) {
        serviceRef = WeakReference(service)
    }

    fun detachService(service: HilmNotificationListenerService) {
        if (serviceRef?.get() === service) {
            serviceRef = null
        }
        updateSnapshot(emptyList())
    }

    fun updateSnapshot(items: List<HilmNotificationItem>) {
        val grouped = items
            .sortedByDescending { it.postTime }
            .groupBy { it.packageName }
        activeByPackage = grouped
        notifyListeners()
    }

    fun addListener(listener: () -> Unit) {
        if (!listeners.contains(listener)) {
            listeners.add(listener)
        }
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        mainHandler.post {
            for (listener in listeners) {
                try {
                    listener.invoke()
                } catch (_: Exception) {
                    // Ignore listener errors
                }
            }
        }
    }

    fun getCountForPackage(packageName: String?): Int {
        if (packageName.isNullOrBlank()) return 0
        return activeByPackage[packageName]?.size ?: 0
    }

    fun getCountForPackages(packages: Collection<String>): Int {
        var total = 0
        val seen = HashSet<String>()
        for (pkg in packages) {
            if (seen.add(pkg)) {
                total += getCountForPackage(pkg)
            }
        }
        return total
    }

    fun getTotalCount(): Int {
        var total = 0
        for (list in activeByPackage.values) {
            total += list.size
        }
        return total
    }

    fun getNotificationsForPackage(packageName: String?): List<HilmNotificationItem> {
        if (packageName.isNullOrBlank()) return emptyList()
        return activeByPackage[packageName].orEmpty()
    }

    fun dismissNotification(key: String) {
        try {
            serviceRef?.get()?.cancelNotification(key)
        } catch (_: Exception) {
            // Ignored
        }
    }

    fun dismissPackageNotifications(packageName: String) {
        val items = activeByPackage[packageName].orEmpty()
        val service = serviceRef?.get() ?: return
        for (item in items) {
            try {
                service.cancelNotification(item.key)
            } catch (_: Exception) {
                // Ignored
            }
        }
    }

    fun isNotificationAccessEnabled(context: Context): Boolean {
        val flat = try {
            Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            )
        } catch (_: Exception) {
            null
        } ?: return false
        val expected = ComponentName(context, HilmNotificationListenerService::class.java)
        return flat.split(':').any { token ->
            val cn = ComponentName.unflattenFromString(token.trim())
            cn == expected || token.contains(HilmNotificationListenerService::class.java.name)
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
}
