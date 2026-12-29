package com.ekotak.teamtalk.data.remote.dto

import kotlinx.serialization.Serializable

/**
 * SZKOLENIE: test, nauka, ranking i zespół (`/api/learning`). Kształty 1:1 z panelem
 * (`web/src/app/app/learning/types.ts`); część z nich leży w pliku na telefonie,
 * stąd wszystko jest serializowalne w obie strony.
 */
@Serializable
data class LearningTestStateDto(
    /**
     * todo | open | grading | passed | repeat (zdany, pora na powtórkę) |
     * failed (zablokowany do końca nauki) | retest (można podejść znowu)
     */
    val status: String = "todo",
    val id: String? = null,
    val answered: Int = 0,
    val total: Int = 0,
    val correct: Int? = null,
    val percent: Int? = null,
    /** Zdany czy nie; znane także przed końcem ocen, gdy reszta już tego nie zmieni. */
    val outcome: Boolean? = null,
    /** Odpowiedzi czekające na ocenę. */
    val ungraded: Int = 0,
    val finishedOn: String? = null,
    val nextOn: String? = null,
    /** Ponowny test zlecił zarząd. */
    val ordered: Boolean = false,
)

@Serializable
data class LearningModuleDto(val total: Int = 0, val read: Int = 0)

@Serializable
data class LearningTrainingDto(
    val id: String = "",
    val nodeId: String = "",
    val nodeName: String = "",
    /** Dzień `RRRR-MM-DD` albo brak terminu. */
    val dueDate: String? = null,
    val total: Int = 0,
    /** Przeczytane w nauce od ostatniego testu. */
    val read: Int = 0,
    val modules: List<LearningModuleDto> = emptyList(),
    /** Nauka otwarta. */
    val learning: Boolean = false,
    /** Szkolenie bez nauki: po niezdanym teście można podejść od razu. */
    val testOnly: Boolean = false,
    val test: LearningTestStateDto = LearningTestStateDto(),
) {
    val modulesRead: Int get() = modules.count { it.read == it.total }
}

@Serializable
data class LearningPermitDto(
    val nodeId: String = "",
    val nodeName: String = "",
    val grantedOn: String = "",
    val passedOn: String = "",
    val percent: Int = 0,
)

@Serializable
data class LearningRemindersDto(val count: Int = 0, val trainings: Int = 0)

@Serializable
data class LearningRankDto(val nodeName: String = "", val place: Int = 0, val of: Int = 0)

@Serializable
data class LearningOverviewDto(
    val day: String = "",
    val reminders: LearningRemindersDto = LearningRemindersDto(),
    val trainings: List<LearningTrainingDto> = emptyList(),
    val permits: List<LearningPermitDto> = emptyList(),
    val rank: LearningRankDto? = null,
)

@Serializable
data class LearningRankTrainingDto(val id: String = "", val name: String = "")

@Serializable
data class LearningRankRowDto(
    val userId: String = "",
    val me: Boolean = false,
    val name: String = "",
    val percent: Int = 0,
    val speed: Int = 0,
    val attempts: List<Int> = emptyList(),
    val points: Int = 0,
    val place: Int = 0,
)

@Serializable
data class LearningRankingDto(
    val trainings: List<LearningRankTrainingDto> = emptyList(),
    val nodeId: String? = null,
    val rows: List<LearningRankRowDto> = emptyList(),
)

@Serializable
data class LearningAnswerDto(
    val id: String = "",
    /** text | voice | choice | order | skip */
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
    /** Id poprawnych odpowiedzi; w rozsypance prawidłowa kolejność. */
    val correct: List<String> = emptyList(),
    val changeNote: String? = null,
    val disqualifier: String? = null,
    val points: List<LearningPointDto> = emptyList(),
)

@Serializable
data class LearningOptionDto(val id: String = "", val text: String = "", val photo: String? = null)

/** Treść pytania — ta sama w teście, w nauce i w historii. */
interface LearningQuestion {
    val photo: String?

    /** Zdjęcie zdradzałoby odpowiedź, w jego miejscu jest znak zapytania. */
    val photoMark: Boolean
    val prompt: String

    /** open | choice | order (rozsypanka) */
    val kind: String

    /** Kilka poprawnych odpowiedzi. */
    val multi: Boolean
    val options: List<LearningOptionDto>
}

/** Pytanie z odpowiedzią do przeczytania. */
@Serializable
data class LearningReadingEntryDto(
    val itemId: String = "",
    val nodeName: String = "",
    override val photo: String? = null,
    override val photoMark: Boolean = false,
    override val prompt: String = "",
    override val kind: String = "open",
    override val multi: Boolean = false,
    override val options: List<LearningOptionDto> = emptyList(),
    val changeNote: String? = null,
    val read: Boolean = false,
    /** Wynik z testu; null = nie było w teście albo czeka na ocenę. */
    val known: Boolean? = null,
    val correct: List<String> = emptyList(),
    val cards: List<LearningCardDto> = emptyList(),
) : LearningQuestion

/** Moduł nauki albo przypomnienia (`nodeId = null`). */
@Serializable
data class LearningReadingSetDto(
    val title: String = "",
    val nodeId: String? = null,
    val nodeName: String? = null,
    val entries: List<LearningReadingEntryDto> = emptyList(),
)

@Serializable
data class LearningHistoryRowDto(
    val id: String = "",
    val at: String = "",
    val nodeName: String = "",
    val retired: Boolean = false,
    override val photo: String? = null,
    override val photoMark: Boolean = false,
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
    override val photoMark: Boolean = false,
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
    /** Odpowiedzi, które ocenia jeszcze AI. */
    val waiting: Int = 0,
    /** Odpowiedzi, które sprawdza technolog. */
    val reviewing: Int = 0,
    val testOnly: Boolean = false,
    /** Ten test niezdany, ale liczy się wcześniejszy zdany. */
    val stillPassed: Boolean = false,
    val correct: Int? = null,
    val passed: Boolean? = null,
    /** Rozstrzygnięcie znane przed końcem ocen. */
    val outcome: Boolean? = null,
    val percent: Int? = null,
    /** Punkty za szybkość, 0–20. */
    val speed: Int? = null,
    val points: Int? = null,
    val question: LearningTestQuestionDto? = null,
)

/** Ukończony test w historii: jeden zbiorczy wynik. */
@Serializable
data class LearningFinishedTestDto(
    val id: String = "",
    val nodeId: String? = null,
    val nodeName: String = "",
    val finishedAt: String? = null,
    val total: Int = 0,
    val correct: Int? = null,
    val percent: Int? = null,
    val outcome: Boolean? = null,
    val ungraded: Int = 0,
)

/** Odpowiedź z ukończonego testu razem z wzorcową. */
@Serializable
data class LearningResultDto(
    val no: Int = 0,
    override val photo: String? = null,
    override val photoMark: Boolean = false,
    override val prompt: String = "",
    override val kind: String = "open",
    override val multi: Boolean = false,
    override val options: List<LearningOptionDto> = emptyList(),
    val answer: LearningAnswerDto = LearningAnswerDto(),
    val correct: List<String> = emptyList(),
    val modelAnswer: String = "",
) : LearningQuestion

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

/** `agoSec` zamiast godziny: zegar telefonu może się mylić. */
@Serializable
data class LearningReadRequest(val itemId: String, val agoSec: Long)

@Serializable
data class LearningOkDto(val ok: Boolean = true)

@Serializable
data class LearningOrderTestRequest(val dueDate: String?)

@Serializable
data class LearningAppealRequest(val reason: String?)

@Serializable
data class LearningPersonDto(
    val id: String = "",
    val name: String = "",
    val role: String = "",
    val assignments: List<LearningTrainingDto> = emptyList(),
    val permits: List<LearningPermitDto> = emptyList(),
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
