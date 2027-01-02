package com.ekotak.teamtalk.data.update

import android.content.Context
import com.ekotak.teamtalk.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Firebase uruchamiany z kluczy w `local.properties`, bez `google-services.json`:
 * drzewo bez tych kluczy ma się budować i działać, tylko bez pusha.
 */
object PushTokens {

    fun init(context: Context) {
        if (BuildConfig.FIREBASE_APP_ID.isBlank() || FirebaseApp.getApps(context).isNotEmpty()) return
        FirebaseApp.initializeApp(
            context,
            FirebaseOptions.Builder()
                .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                .setApiKey(BuildConfig.FIREBASE_API_KEY)
                .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                .build(),
        )
    }

    /** Token pusha; `null` bez konfiguracji, bez usług Google albo bez sieci. */
    suspend fun current(context: Context): String? {
        if (FirebaseApp.getApps(context).isEmpty()) return null
        return withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine { cont ->
                FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                    if (cont.isActive) cont.resume(if (task.isSuccessful) task.result else null)
                }
            }
        }
    }
}
