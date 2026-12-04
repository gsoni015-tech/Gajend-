package com.example.notifications

import android.util.Log
import com.example.R
import com.example.analytics.AppAnalytics
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class NarayaniFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "Refreshed FCM token received")
        PushNotificationManager.onNewFcmToken(applicationContext, token)
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val data = remoteMessage.data
        val target = PushNotificationManager.parseNotificationTarget(
            rawTarget = data["target_tab"] ?: data["notification_target"],
            rawAction = data["action"]
        )
        AppAnalytics.logNotificationReceived(applicationContext, target.wireValue)

        val title = remoteMessage.notification?.title
            ?: data["title"]
            ?: getString(R.string.app_name)
        val body = remoteMessage.notification?.body
            ?: data["body"]
            ?: data["message"]
            ?: return

        PushNotificationManager.showLocalNotification(
            context = applicationContext,
            title = title,
            body = body,
            target = target
        )
    }

    companion object {
        private const val TAG = "NarayaniFCMService"
    }
}
