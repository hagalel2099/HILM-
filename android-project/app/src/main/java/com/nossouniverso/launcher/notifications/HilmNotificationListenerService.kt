package com.nossouniverso.launcher.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class HilmNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        HilmNotificationHub.attachService(this)
        syncCurrentNotifications()
    }

    override fun onListenerDisconnected() {
        HilmNotificationHub.detachService(this)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        syncCurrentNotifications()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        syncCurrentNotifications()
    }

    private fun syncCurrentNotifications() {
        val active: Array<StatusBarNotification> = try {
            activeNotifications ?: emptyArray()
        } catch (_: Exception) {
            emptyArray()
        }
        val ownPkg = packageName
        val mapped = ArrayList<HilmNotificationItem>(active.size)
        for (sbn in active) {
            val pkg = sbn.packageName ?: continue
            if (pkg == ownPkg) continue
            val notif = sbn.notification ?: continue
            if ((notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue
            if ((notif.flags and Notification.FLAG_ONGOING_EVENT) != 0 &&
                (notif.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
            ) {
                continue
            }

            val extras = notif.extras
            val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
                ?: extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
            mapped.add(
                HilmNotificationItem(
                    key = sbn.key,
                    packageName = pkg,
                    title = title.ifEmpty { "Notificação ativa" },
                    text = text,
                    postTime = sbn.postTime,
                    contentIntent = notif.contentIntent
                )
            )
        }
        HilmNotificationHub.updateSnapshot(mapped)
    }
}
