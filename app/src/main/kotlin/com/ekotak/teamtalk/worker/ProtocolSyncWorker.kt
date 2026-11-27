package com.ekotak.teamtalk.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ekotak.teamtalk.data.local.preferences.SessionPreferences
import com.ekotak.teamtalk.data.protocol.ProtocolRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

/**
 * Wysyła kolejkę protokołu montażu (moduł Protokoły): najpierw pliki dowodów,
 * potem zdarzenia. Bez sesji kończy sukcesem — kolejka poczeka do logowania.
 */
@HiltWorker
class ProtocolSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val protocols: ProtocolRepository,
    private val sessionPreferences: SessionPreferences,
) : CoroutineWorker(context, params) {

    companion object {
        const val UNIQUE_NAME = "protocol_sync"
    }

    override suspend fun doWork(): Result {
        sessionPreferences.token.first() ?: return Result.success()
        return if (runCatching { protocols.syncAll() }.getOrDefault(false)) Result.success() else Result.retry()
    }
}
