package com.ekotak.teamtalk.data.repository

import com.ekotak.teamtalk.data.mapper.toDomain
import com.ekotak.teamtalk.data.remote.api.TeamTalkApi
import com.ekotak.teamtalk.data.remote.dto.AnswerRequest
import com.ekotak.teamtalk.data.remote.dto.SubmitTrainingRequest
import com.ekotak.teamtalk.data.remote.dto.VideoProgressRequest
import com.ekotak.teamtalk.domain.model.AttemptState
import com.ekotak.teamtalk.domain.model.PlayerState
import com.ekotak.teamtalk.domain.model.ReviewItem
import com.ekotak.teamtalk.domain.model.TrainingRanking
import com.ekotak.teamtalk.domain.model.TrainingTree
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.ekotak.teamtalk.data.remote.dto.TrainingAnswerDto
import com.ekotak.teamtalk.domain.model.GradeResult
import com.ekotak.teamtalk.domain.model.MySkills
import com.ekotak.teamtalk.domain.model.PlayableLesson
import com.ekotak.teamtalk.domain.model.TrainingAnswer
import com.ekotak.teamtalk.domain.model.TrainingAssignment
import com.ekotak.teamtalk.domain.repository.TrainingRepository
import java.io.File
import javax.inject.Inject

/**
 * Czysta warstwa sieciowa — moduł działa wyłącznie online, więc nie ma tu ani
 * DAO, ani schedulera synchronizacji. Wyjątki lecą wyżej nietknięte: ekran musi
 * odróżnić 403 („to szkolenie nie jest Ci przypisane") od braku zasięgu.
 */
class TrainingRepositoryImpl @Inject constructor(
    private val api: TeamTalkApi,
) : TrainingRepository {

    override suspend fun listMyTrainings(): List<TrainingAssignment> =
        api.getMyTrainings().map { it.toDomain() }

    override suspend fun getPlayable(lessonId: String): PlayableLesson =
        api.getPlayableLesson(lessonId).toDomain()

    override suspend fun submit(
        assignmentId: String,
        answers: List<TrainingAnswer>,
    ): GradeResult = api.submitTraining(
        assignmentId,
        SubmitTrainingRequest(answers.map { TrainingAnswerDto(it.questionId, it.selected) }),
    ).toDomain()

    /** Strumień prosto do pliku — certyfikat idzie potem do systemowego czytnika. */
    override suspend fun downloadCertificate(lessonId: String, target: File) {
        api.downloadTrainingCertificate(lessonId).byteStream().use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
    }

    override suspend fun getMySkills(): MySkills = api.getMySkills().data.toDomain()

    // ── v2 ──────────────────────────────────────────────────────────────────

    override suspend fun getTree(): TrainingTree = api.getTrainingTree().toDomain()

    override suspend fun getRanking(folderId: String?): TrainingRanking =
        api.getTrainingRanking(folderId).toDomain()

    override suspend fun getPlayer(lessonId: String): PlayerState = api.getTrainingPlayer(lessonId).toDomain()

    override suspend fun startAttempt(lessonId: String): AttemptState =
        api.startTrainingAttempt(lessonId).toDomain()

    override suspend fun getAttempt(attemptId: String): AttemptState = api.getTrainingAttempt(attemptId).toDomain()

    override suspend fun answer(attemptId: String, questionId: String, selected: List<Int>): AttemptState =
        api.answerTrainingAttempt(attemptId, AnswerRequest(questionId, selected)).toDomain()

    override suspend fun getReview(attemptId: String): List<ReviewItem> =
        api.getTrainingReview(attemptId).map { it.toDomain() }

    override suspend fun saveProgress(
        lessonId: String,
        positionSec: Int,
        watchedSec: Int,
        durationSec: Int?,
    ): Boolean = api.saveTrainingProgress(
        lessonId,
        VideoProgressRequest(positionSec, watchedSec, durationSec),
    ).completed

    /**
     * Film strumieniem do pliku `.part`, potem rename — przerwane pobieranie nie
     * zostawia „gotowego” pliku z połową filmu.
     */
    override suspend fun downloadVideo(lessonId: String, target: File, onProgress: (Long, Long) -> Unit) {
        withContext(Dispatchers.IO) {
            val part = File(target.parentFile, "${target.name}.part")
            val body = api.downloadTrainingVideo(lessonId)
            val total = body.contentLength()
            body.byteStream().use { input ->
                part.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastReport = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (done - lastReport > 1_000_000) {
                            lastReport = done
                            onProgress(done, total)
                        }
                    }
                    onProgress(done, total)
                }
            }
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) throw java.io.IOException("Nie udało się zapisać filmu.")
        }
    }
}
