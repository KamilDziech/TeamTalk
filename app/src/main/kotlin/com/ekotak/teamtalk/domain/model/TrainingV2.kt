package com.ekotak.teamtalk.domain.model

/**
 * Szkolenia v2 (e-learning, decyzje 2026-11-28 — `design/mockups/modul-szkolenia-elearning.html`):
 * lekcje w folderach drzewa Bazy wiedzy, test pytanie po pytaniu z terminem na
 * serwerze (25 s, bez cofania), przerwanie = podejście unieważnione, ranking per
 * folder, wersje lekcji i filmy u nas do pobrania na Wi-Fi.
 */

/** Folder drzewa Bazy wiedzy z lekcjami pracownika (i podfolderami). */
data class TrainingFolder(
    val id: String,
    val parentId: String?,
    val name: String,
    val position: Int,
    val lessonCount: Int,
    val passedCount: Int,
    val todoCount: Int,
    /** Miejsce w rankingu folderu; `null` = jeszcze nie w rankingu. */
    val rankPosition: Int?,
    val rankOf: Int,
)

data class TrainingTree(
    val folders: List<TrainingFolder>,
    val lessons: List<TrainingAssignment>,
    val rankPosition: Int?,
    val rankOf: Int,
)

data class RankingRow(
    val position: Int,
    val userId: String,
    val name: String,
    val lessonsPassed: Int,
    val correct: Double,
    val total: Double,
    val percent: Int,
    val durationSec: Int,
    val me: Boolean,
)

data class TrainingRanking(
    val folderName: String?,
    val folderPath: List<String>,
    val rows: List<RankingRow>,
    val me: RankingRow?,
    val lessonCount: Int,
)

enum class AttemptStatus(val wire: String) {
    IN_PROGRESS("in_progress"),
    PASSED("passed"),
    FAILED("failed"),
    VOIDED("voided"),
    ;

    companion object {
        fun from(wire: String?): AttemptStatus = entries.firstOrNull { it.wire == wire } ?: VOIDED
    }
}

/** Bieżące pytanie podejścia — odpowiedzi już przetasowane przez serwer. */
data class AttemptQuestion(
    val id: String,
    val position: Int,
    val prompt: String,
    val kind: QuestionKind,
    val options: List<String>,
    val critical: Boolean,
    /** Termin odpowiedzi (ISO) — liczy go serwer, telefon tylko odlicza. */
    val deadlineAt: String,
)

data class AttemptResult(
    val score: Int,
    val passed: Boolean,
    val passThreshold: Int,
    val correctCount: Int,
    val total: Int,
    val criticalTotal: Int,
    val criticalCorrect: Int,
    val durationSec: Int,
    val failStreak: Int,
    val managerNotified: Boolean,
    /** Szkolenie zaliczone mimo tego podejścia (powtórka o ranking). */
    val assignmentPassed: Boolean,
    val rankScore: Int?,
    val rankDurationSec: Int?,
    val attemptsCounted: Int,
    val expiresAt: String?,
)

data class AttemptState(
    val attemptId: String,
    val status: AttemptStatus,
    val total: Int,
    val answered: Int,
    val secondsPerQuestion: Int,
    /** Zegar serwera w chwili odpowiedzi — do wyrównania różnicy z telefonem. */
    val serverNow: String,
    val question: AttemptQuestion?,
    val result: AttemptResult?,
)

data class LessonInterruption(val attemptId: String, val answered: Int, val total: Int, val at: String)

data class LessonChangeInfo(val version: Int, val major: Boolean, val note: String?, val at: String)

/** Stan lekcji dla playera v2 (`GET /api/training/lessons/:id/player`). */
data class PlayerState(
    val assignmentId: String,
    val lesson: TrainingLesson,
    val status: AssignmentStatus,
    val score: Int?,
    val failStreak: Int,
    val poolSize: Int,
    val criticalCount: Int,
    val questionsInTest: Int,
    val videoPositionSec: Int,
    val videoWatchedSec: Int,
    val videoCompleted: Boolean,
    /** Film u nas jeszcze nieobejrzany — serwer nie wpuści do testu. */
    val testLocked: Boolean,
    val openAttempt: AttemptState?,
    val lastInterrupted: LessonInterruption?,
    val lastChange: LessonChangeInfo?,
    val rankScore: Int?,
    val rankDurationSec: Int?,
)

/** Błędne pytanie po teście — bez poprawnej odpowiedzi, z fragmentem filmu. */
data class ReviewItem(
    val questionId: String,
    val prompt: String,
    val critical: Boolean,
    val fromSec: Int?,
    val toSec: Int?,
    val late: Boolean,
)
