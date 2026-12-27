package com.ekotak.teamtalk.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.ekotak.teamtalk.worker.LearningSyncWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Zleca wysłanie odpowiedzi z Nauki po powrocie sieci. */
@Singleton
class LearningSyncScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /**
     * `APPEND_OR_REPLACE`, nie `KEEP`: robotnik, który właśnie kończy, mógł już
     * przejrzeć kolejkę i nie zobaczyłby odpowiedzi dopisanej w tej chwili.
     */
    fun scheduleSync() {
        val request = OneTimeWorkRequestBuilder<LearningSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            LearningSyncWorker.UNIQUE_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request,
        )
    }
}
