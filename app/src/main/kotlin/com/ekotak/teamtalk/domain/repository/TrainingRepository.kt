package com.ekotak.teamtalk.domain.repository

import com.ekotak.teamtalk.domain.model.AttemptState
import com.ekotak.teamtalk.domain.model.GradeResult
import com.ekotak.teamtalk.domain.model.PlayerState
import com.ekotak.teamtalk.domain.model.ReviewItem
import com.ekotak.teamtalk.domain.model.TrainingRanking
import com.ekotak.teamtalk.domain.model.TrainingTree
import com.ekotak.teamtalk.domain.model.MySkills
import com.ekotak.teamtalk.domain.model.PlayableLesson
import com.ekotak.teamtalk.domain.model.TrainingAnswer
import com.ekotak.teamtalk.domain.model.TrainingAssignment
import java.io.File

/**
 * Szkolenia pracownika. **Bez cache i bez kolejki offline** (ustalenie
 * 2026-09-06): film i tak wymaga sieci, a test ocenia serwer — odpowiedzi
 * leżące w kolejce znaczyłyby wynik nieznany do powrotu zasięgu, czyli
 * najgorszy możliwy stan dla kogoś, kto właśnie skończył test.
 *
 * Metody rzucają wyjątkami (`IOException` = brak sieci, `HttpException` =
 * odmowa serwera); rozróżnia je warstwa prezentacji, bo 403 przy nieprzypisanej
 * lekcji to inny ekran niż brak połączenia.
 */
interface TrainingRepository {
    /** Przypisania zalogowanego — `GET /api/training/my`. */
    suspend fun listMyTrainings(): List<TrainingAssignment>

    /** Lekcja z pytaniami bez klucza; 403, gdy nie jest przypisana. */
    suspend fun getPlayable(lessonId: String): PlayableLesson

    /** Wysyła odpowiedzi i zwraca ocenę policzoną przez serwer. */
    suspend fun submit(assignmentId: String, answers: List<TrainingAnswer>): GradeResult

    /** Pobiera certyfikat PDF do wskazanego pliku (tylko przy zaliczeniu). */
    suspend fun downloadCertificate(lessonId: String, target: File)

    /** Poziomy i wymogi zalogowanego — `GET /api/domain-skills/me`. */
    suspend fun getMySkills(): MySkills

    // ── v2 (2026-11-28) ─────────────────────────────────────────────────────

    /** Foldery z moimi lekcjami + miejsca w rankingach. */
    suspend fun getTree(): TrainingTree

    suspend fun getRanking(folderId: String?): TrainingRanking

    suspend fun getPlayer(lessonId: String): PlayerState

    suspend fun startAttempt(lessonId: String): AttemptState

    suspend fun getAttempt(attemptId: String): AttemptState

    suspend fun answer(attemptId: String, questionId: String, selected: List<Int>): AttemptState

    suspend fun getReview(attemptId: String): List<ReviewItem>

    /** Zwraca `true`, gdy serwer uznał film za obejrzany (test odblokowany). */
    suspend fun saveProgress(lessonId: String, positionSec: Int, watchedSec: Int, durationSec: Int?): Boolean

    /** Pobiera film do pliku; [onProgress] dostaje bajty pobrane i całkowite (-1 = nieznane). */
    suspend fun downloadVideo(lessonId: String, target: File, onProgress: (Long, Long) -> Unit)
}
