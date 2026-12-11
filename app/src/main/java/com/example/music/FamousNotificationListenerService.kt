package com.example.music

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class FamousNotificationListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        // We only use this service binding as required by Android MediaSessionManager.getActiveSessions
    }
}
