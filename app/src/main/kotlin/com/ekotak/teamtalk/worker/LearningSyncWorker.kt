package com.ekotak.teamtalk.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ekotak.teamtalk.data.learning.LearningRepository
import com.ekotak.teamtalk.data.local.preferences.SessionPreferences
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

/**
 * Wysyła odpowiedzi z Nauki zapisane bez zasięgu. Odrzucone przez serwer
 * (paczka z wczoraj, wycofane pytanie) zostawiają powód, który Nauka pokaże
 * przy następnym wejściu.
 */
@HiltWorker
class LearningSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val learning: LearningRepository,
    private val session: SessionPreferences,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Bez sesji nie ma dokąd wysyłać; kolejka czeka w pliku do zalogowania.
        session.token.first() ?: return Result.success()
        return if (runCatching { learning.flush() }.getOrDefault(false)) Result.success() else Result.retry()
    }

    companion object {
        const val UNIQUE_NAME = "learning_sync"
    }
}
