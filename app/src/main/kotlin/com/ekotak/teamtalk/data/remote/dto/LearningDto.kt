package com.ekotak.teamtalk.data.remote.dto

import kotlinx.serialization.Serializable

/**
 * NAUKA — e-learning v3 (`/api/learning`). Kształty 1:1 z panelem
 * (`web/src/app/app/learning/types.ts`); te same klasy leżą w pliku kolejki
 * na telefonie, stąd wszystko jest serializowalne w obie strony.
 */
/** Test na wejściu do działu: wszystkie pytania dla roli, zdany od 90%. */
@Serializable
data class LearningTestStateDto(
    /** todo | open | grading | passed | failed (trwa nauka) | retest (można podejść drugi raz) */
    val status: String = "todo",
    val id: String? = null,
    val answered: Int = 0,
    val total: Int = 0,
    val correct: Int? = null,
    /** Ilu pytaniom brakuje dobrej odpowiedzi w nauce do kolejnego testu. */
    val left: Int = 0,
)

@Serializable
data class LearningProgressDto(
    val id: String = "",
    val nodeId: String = "",
    val nodeName: String = "",
    /** Dzień `RRRR-MM-DD` albo brak terminu. */
    val dueDate: String? = null,
    val total: Int = 0,
    val seen: Int = 0,
    val known: Int = 0,
    /** Każde pytanie co najmniej dwa razy pod rząd dobrze. */
    val completed: Boolean = false,
    val test: LearningTestStateDto = LearningTestStateDto(),
)

@Serializable
data class LearningOpenBatchDto(val id: String = "", val total: Int = 0, val answered: Int = 0)

@Serializable
data class LearningTodayDto(
    val day: String = "",
    val workday: Boolean = true,
    val onLeave: Boolean = false,
    val openBatch: LearningOpenBatchDto? = null,
    val doneToday: Int = 0,
    val nextSize: Int = 0,
    /** Powtórki przed terminem, gdy na dziś nie ma już nic. */
    val earlySize: Int = 0,
    val overdue: Int = 0,
    val fresh: Int = 0,
    val changed: Int = 0,
    val nextWeek: Int = 0,
    val streak: Int = 0,
    val assignments: List<LearningProgressDto> = emptyList(),
)

@Serializable
data class LearningAnswerDto(
    val id: String = "",
    /** text | voice | choice | skip */
    val mode: String = "text",
    val text: String = "",
    val choice: List<String> = emptyList(),
    /** graded = oceniona, pending = czeka na AI, review = sprawdza technolog */
    val status: String = "pending",
    val score: Int? = null,
    val passed: Boolean? = null,
    /** pending | accepted | accepted_fix | rejected */
    val appeal: String? = null,
    val comment: String? = null,
    val canAppeal: Boolean = false,
)

@Serializable
data class LearningPointDto(val text: String = "", val mandatory: Boolean = false, val met: Boolean? = null)

@Serializable
data class LearningReelDto(val id: String = "", val kind: String = "own", val durationSec: Int? = null)

/** Karta odpowiedzi ułożona przez technologa: reel | photo | text. */
@Serializable
data class LearningCardDto(
    val id: String = "",
    val kind: String = "text",
    val text: String = "",
    val photo: String? = null,
    val reel: LearningReelDto? = null,
)

@Serializable
data class LearningReviewDto(
    val modelAnswer: String = "",
    val cards: List<LearningCardDto> = emptyList(),
    /** Id poprawnych odpowiedzi w pytaniu wyboru. */
    val correct: List<String> = emptyList(),
    val changeNote: String? = null,
    val disqualifier: String? = null,
    val points: List<LearningPointDto> = emptyList(),
)

@Serializable
data class LearningOptionDto(val id: String = "", val text: String = "", val photo: String? = null)

/** Treść pytania — ta sama w teście, w paczce i na pierwszej karcie odpowiedzi. */
interface LearningQuestion {
    val photo: String?
    val prompt: String

    /** open | choice */
    val kind: String

    /** Kilka poprawnych odpowiedzi. */
    val multi: Boolean
    val options: List<LearningOptionDto>
}

@Serializable
data class LearningEntryDto(
    val id: String = "",
    val nodeName: String = "",
    val changed: Boolean = false,
    val repeat: Boolean = false,
    override val photo: String? = null,
    override val prompt: String = "",
    override val kind: String = "open",
    override val multi: Boolean = false,
    override val options: List<LearningOptionDto> = emptyList(),
    val answer: LearningAnswerDto? = null,
    val review: LearningReviewDto? = null,
) : LearningQuestion

@Serializable
data class LearningBatchDto(
    val id: String = "",
    val kind: String = "daily",
    /** open | done | expired */
    val status: String = "open",
    val day: String = "",
    val entries: List<LearningEntryDto> = emptyList(),
)

@Serializable
data class LearningHistoryRowDto(
    val id: String = "",
    val at: String = "",
    val nodeName: String = "",
    val retired: Boolean = false,
    override val photo: String? = null,
    override val prompt: String = "",
    override val kind: String = "open",
    override val multi: Boolean = false,
    override val options: List<LearningOptionDto> = emptyList(),
    val answer: LearningAnswerDto = LearningAnswerDto(),
    val review: LearningReviewDto = LearningReviewDto(),
) : LearningQuestion

@Serializable
data class LearningTestQuestionDto(
    val entryId: String = "",
    override val photo: String? = null,
    override val prompt: String = "",
    override val kind: String = "open",
    override val multi: Boolean = false,
    override val options: List<LearningOptionDto> = emptyList(),
    val limitSec: Int = 60,
    val leftSec: Int = 60,
) : LearningQuestion

/** Stan testu: następne pytanie albo wynik (`passed = null` — trwa ocena). */
@Serializable
data class LearningTestStepDto(
    val id: String = "",
    val nodeName: String = "",
    val total: Int = 0,
    val answered: Int = 0,
    val finished: Boolean = false,
    val correct: Int? = null,
    val passed: Boolean? = null,
    val question: LearningTestQuestionDto? = null,
)

@Serializable
data class LearningIdDto(val id: String = "")

@Serializable
data class LearningTestStartRequest(val nodeId: String)

/** `openKey` = jedno wejście na ekran testu; inny klucz oblewa pytanie zostawione otwarte. */
@Serializable
data class LearningTestNextRequest(val openKey: String)

/** Bez wartości domyślnych: klient pomija pola równe domyślnym, a serwer wymaga ich wszystkich. */
@Serializable
data class LearningAnswerRequest(
    val entryId: String,
    val clientKey: String,
    val mode: String,
    val text: String,
    val choice: List<String>,
)

@Serializable
data class LearningAnswerResultDto(val answer: LearningAnswerDto = LearningAnswerDto(), val finished: Boolean = false)

@Serializable
data class LearningAppealRequest(val reason: String?)

@Serializable
data class LearningPersonDto(
    val id: String = "",
    val name: String = "",
    val role: String = "",
    val assignments: List<LearningProgressDto> = emptyList(),
)

@Serializable
data class LearningNodeDto(val id: String = "", val path: String = "", val questions: Int = 0)

@Serializable
data class LearningAssignmentsDto(
    val canAssign: Boolean = false,
    val people: List<LearningPersonDto> = emptyList(),
    val nodes: List<LearningNodeDto> = emptyList(),
)

@Serializable
data class LearningAssignRequest(val userIds: List<String>, val nodeId: String, val dueDate: String?)
