package com.ekotak.teamtalk.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.ekotak.teamtalk.domain.repository.TrainingRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

/**
 * Pobieranie filmu szkolenia NA WI-FI (decyzja 2026-11-28): 20-minutowy film to
 * kilkaset MB, więc nie zjadamy danych komórkowych — WorkManager czeka na sieć
 * bez limitu i sam wznawia po zerwaniu. Gotowy plik leży w `filesDir`, więc
 * lekcję da się obejrzeć w busie bez zasięgu.
 */
@HiltWorker
class TrainingVideoWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: TrainingRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val lessonId = inputData.getString(KEY_LESSON) ?: return Result.failure()
        val version = inputData.getInt(KEY_VERSION, 1)
        val target = TrainingVideos.file(applicationContext, lessonId, version)
        target.parentFile?.mkdirs()
        return try {
            repository.downloadVideo(lessonId, target) { done, total ->
                setProgressAsync(workDataOf(KEY_DONE to done, KEY_TOTAL to total))
            }
            TrainingVideos.dropOtherVersions(applicationContext, lessonId, version)
            Result.success()
        } catch (e: retrofit2.HttpException) {
            // 403/404 nie naprawi się samo — bez ponawiania w kółko.
            if (e.code() in 400..499) Result.failure() else Result.retry()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val KEY_LESSON = "lessonId"
        const val KEY_VERSION = "version"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
    }
}

/** Stan pobierania filmu lekcji — do przełącznika na ekranie lekcji. */
sealed interface VideoDownload {
    data object None : VideoDownload
    /** Czeka na Wi-Fi albo pobiera; [fraction] = null, gdy rozmiar nieznany. */
    data class Running(val waitingForWifi: Boolean, val fraction: Float?) : VideoDownload
    data class Ready(val file: File) : VideoDownload
    data object Failed : VideoDownload
}

object TrainingVideos {
    private fun dir(context: Context) = File(context.filesDir, "training-videos")

    fun file(context: Context, lessonId: String, version: Int): File =
        File(dir(context), "$lessonId-v$version.video")

    private fun uniqueName(lessonId: String) = "training_video_$lessonId"

    fun enqueue(context: Context, lessonId: String, version: Int) {
        val request = OneTimeWorkRequestBuilder<TrainingVideoWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
            .setInputData(
                workDataOf(TrainingVideoWorker.KEY_LESSON to lessonId, TrainingVideoWorker.KEY_VERSION to version),
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(uniqueName(lessonId), ExistingWorkPolicy.KEEP, request)
    }

    /** Wyłączenie przełącznika: anuluje pobieranie i kasuje plik. */
    fun remove(context: Context, lessonId: String, version: Int) {
        WorkManager.getInstance(context).cancelUniqueWork(uniqueName(lessonId))
        file(context, lessonId, version).delete()
        File(dir(context), "$lessonId-v$version.video.part").delete()
    }

    /** Po pobraniu nowej wersji stare pliki tej lekcji są zbędne. */
    fun dropOtherVersions(context: Context, lessonId: String, keepVersion: Int) {
        dir(context).listFiles()?.forEach { f ->
            if (f.name.startsWith("$lessonId-v") && !f.name.startsWith("$lessonId-v$keepVersion.")) f.delete()
        }
    }

    fun observe(context: Context, lessonId: String, version: Int): Flow<VideoDownload> =
        WorkManager.getInstance(context)
            .getWorkInfosForUniqueWorkFlow(uniqueName(lessonId))
            .map { infos ->
                val ready = file(context, lessonId, version)
                val info = infos.lastOrNull()
                when {
                    ready.exists() && ready.length() > 0 -> VideoDownload.Ready(ready)
                    info == null || info.state == WorkInfo.State.CANCELLED -> VideoDownload.None
                    info.state == WorkInfo.State.FAILED -> VideoDownload.Failed
                    info.state == WorkInfo.State.SUCCEEDED -> VideoDownload.None
                    else -> {
                        val done = info.progress.getLong(TrainingVideoWorker.KEY_DONE, 0L)
                        val total = info.progress.getLong(TrainingVideoWorker.KEY_TOTAL, -1L)
                        VideoDownload.Running(
                            waitingForWifi = info.state == WorkInfo.State.ENQUEUED,
                            fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null,
                        )
                    }
                }
            }
}
