package com.ekotak.teamtalk.service

import com.ekotak.teamtalk.BuildConfig
import com.ekotak.teamtalk.data.notification.NotificationHelper
import com.ekotak.teamtalk.data.update.AppUpdateManager
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Push z board360. Na razie jeden rodzaj: nowa wersja aplikacji. */
@AndroidEntryPoint
class PushService : FirebaseMessagingService() {

    @Inject lateinit var updates: AppUpdateManager
    @Inject lateinit var notifications: NotificationHelper

    override fun onNewToken(token: String) = updates.onNewPushToken(token)

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        if (data["type"] != "app_update" || BuildConfig.DEBUG) return
        // Push mógł czekać na zasięg, a wersja jest już wgrana.
        val versionCode = data["versionCode"]?.toIntOrNull() ?: return
        if (versionCode <= BuildConfig.APP_VERSION_CODE) return
        notifications.showAppUpdateNotification(
            versionName = data["versionName"].orEmpty(),
            required = data["required"] == "true",
        )
    }
}
