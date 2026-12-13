package com.example.music

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.service.AbrilEngineCoordinator

class FamousNotificationListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        runCatching {
            AbrilEngineCoordinator.getInstance(applicationContext)
                .playbackController
                .refreshActiveSession()
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notif = sbn?.notification ?: return
        val hasMediaToken = notif.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true ||
            notif.category == Notification.CATEGORY_TRANSPORT
        if (hasMediaToken) {
            runCatching {
                AbrilEngineCoordinator.getInstance(applicationContext)
                    .playbackController
                    .refreshActiveSession()
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val notif = sbn?.notification ?: return
        val hasMediaToken = notif.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true ||
            notif.category == Notification.CATEGORY_TRANSPORT
        if (hasMediaToken) {
            runCatching {
                AbrilEngineCoordinator.getInstance(applicationContext)
                    .playbackController
                    .refreshActiveSession()
            }
        }
    }
}
