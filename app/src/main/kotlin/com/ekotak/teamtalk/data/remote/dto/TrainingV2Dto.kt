package com.ekotak.teamtalk.data.remote.dto

import kotlinx.serialization.Serializable

/** Szkolenia v2 — drzewo, ranking, test pytanie po pytaniu, postęp filmu. */

@Serializable
data class TrainingFolderDto(
    val id: String = "",
    val parentId: String? = null,
    val name: String = "",
    val position: Int = 0,
    val lessonCount: Int = 0,
    val passedCount: Int = 0,
    val todoCount: Int = 0,
    val rankPosition: Int? = null,
    val rankOf: Int = 0,
)

/** `GET /api/training/tree`. */
@Serializable
data class TrainingTreeDto(
    val folders: List<TrainingFolderDto> = emptyList(),
    val lessons: List<MyAssignmentDto> = emptyList(),
    val rankPosition: Int? = null,
    val rankOf: Int = 0,
)

@Serializable
data class RankingRowDto(
    val position: Int = 0,
    val userId: String = "",
    val name: String = "",
    val lessonsPassed: Int = 0,
    val correct: Double = 0.0,
    val total: Double = 0.0,
    val percent: Int = 0,
    val durationSec: Int = 0,
    val me: Boolean = false,
)

@Serializable
data class RankingFolderDto(val id: String = "", val name: String = "", val path: List<String> = emptyList())

/** `GET /api/training/ranking?folderId=`. */
@Serializable
data class RankingDto(
    val folder: RankingFolderDto? = null,
    val rows: List<RankingRowDto> = emptyList(),
    val me: RankingRowDto? = null,
    val lessonCount: Int = 0,
)

@Serializable
data class AttemptQuestionDto(
    val id: String = "",
    val position: Int = 0,
    val prompt: String = "",
    val kind: String = "single",
    val options: List<String> = emptyList(),
    val critical: Boolean = false,
    val deadlineAt: String = "",
)

@Serializable
data class AttemptResultDto(
    val score: Int = 0,
    val passed: Boolean = false,
    val passThreshold: Int = 80,
    val correctCount: Int = 0,
    val total: Int = 0,
    val criticalTotal: Int = 0,
    val criticalCorrect: Int = 0,
    val durationSec: Int = 0,
    val failStreak: Int = 0,
    val managerNotified: Boolean = false,
    val assignmentPassed: Boolean = false,
    val rankScore: Int? = null,
    val rankDurationSec: Int? = null,
    val attemptsCounted: Int = 0,
    val expiresAt: String? = null,
)

@Serializable
data class AttemptStateDto(
    val attemptId: String = "",
    val lessonId: String = "",
    val status: String = "voided",
    val total: Int = 0,
    val answered: Int = 0,
    val secondsPerQuestion: Int = 25,
    val serverNow: String = "",
    val question: AttemptQuestionDto? = null,
    val result: AttemptResultDto? = null,
)

@Serializable
data class PlayerVideoDto(val positionSec: Int = 0, val watchedSec: Int = 0, val completed: Boolean = false)

@Serializable
data class InterruptionDto(val attemptId: String = "", val answered: Int = 0, val total: Int = 0, val at: String = "")

@Serializable
data class LessonChangeDto(val version: Int = 1, val kind: String = "minor", val note: String? = null, val at: String = "")

/** `GET /api/training/lessons/:id/player` — 403, gdy lekcja nie jest przypisana. */
@Serializable
data class PlayerStateDto(
    val assignmentId: String = "",
    val lesson: TrainingLessonDto = TrainingLessonDto(),
    val status: String = "assigned",
    val score: Int? = null,
    val failStreak: Int = 0,
    val poolSize: Int = 0,
    val criticalCount: Int = 0,
    val questionsInTest: Int = 0,
    val video: PlayerVideoDto = PlayerVideoDto(),
    val testLocked: Boolean = false,
    val openAttempt: AttemptStateDto? = null,
    val lastInterrupted: InterruptionDto? = null,
    val lastChange: LessonChangeDto? = null,
    val rankScore: Int? = null,
    val rankDurationSec: Int? = null,
)

@Serializable
data class ReviewItemDto(
    val questionId: String = "",
    val position: Int = 0,
    val prompt: String = "",
    val critical: Boolean = false,
    val fromSec: Int? = null,
    val toSec: Int? = null,
    val late: Boolean = false,
)

@Serializable
data class AnswerRequest(val questionId: String, val selected: List<Int>)

@Serializable
data class VideoProgressRequest(val positionSec: Int, val watchedSec: Int, val durationSec: Int? = null)

@Serializable
data class VideoProgressDto(val completed: Boolean = false, val positionSec: Int = 0, val watchedSec: Int = 0)
