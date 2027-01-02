package com.ekotak.teamtalk.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ekotak.teamtalk.data.notification.NotificationHelper
import com.ekotak.teamtalk.data.update.AppUpdateManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Raz dziennie: odświeża wpis telefonu na serwerze i przypomina o niewgranej
 * wersji. To przypomnienie po „Później” i zapas na wypadek, gdyby push nie dotarł.
 */
@HiltWorker
class AppUpdateWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val updates: AppUpdateManager,
    private val notifications: NotificationHelper,
) : CoroutineWorker(context, params) {

    companion object {
        const val UNIQUE_NAME = "app_update_check"
    }

    override suspend fun doWork(): Result {
        updates.registerDevice()
        val state = updates.check()
        val release = state.release
        if (release != null && !state.snoozed && state.phase == AppUpdateManager.Phase.IDLE) {
            notifications.showAppUpdateNotification(release.versionName, state.required)
        }
        return Result.success()
    }
}
