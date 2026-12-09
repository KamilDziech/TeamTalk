package com.ekotak.teamtalk.data.remote.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * PROTOKÓŁ MONTAŻU Z ETAPAMI (moduł Protokoły, decyzje usera 2026-11-27).
 *
 * Kontrakt `GET /api/installations/{id}/stage-protocol`. Stan liczy serwer
 * z dziennika zdarzeń; telefon trzyma ostatnią odpowiedź w pliku i nakłada na
 * nią swoje niewysłane zdarzenia (`ProtocolReducer`) — stąd `var`-y tam, gdzie
 * reduktor je zmienia, i domyślne wartości wszędzie (stary serwer, brak pola).
 */
@Serializable
data class StageProtocolDto(
    val installationId: String = "",
    val dealId: String = "",
    val dealCode: String? = null,
    val client: SpClientDto = SpClientDto(),
    val status: String = "planned",
    val scheduledAt: String? = null,
    val durationDays: Int = 1,
    val crewName: String? = null,
    val leaderId: String? = null,
    val me: SpMeDto = SpMeDto(),
    val site: SpSiteDto = SpSiteDto(),
    val pairs: List<SpPairDto> = emptyList(),
    val done: Int = 0,
    val total: Int = 0,
    val files: List<SpFileDto> = emptyList(),
    val people: List<SpPersonDto> = emptyList(),
    /** Data podpisania umowy — nagłówek „Z umowy (podpisana …)". */
    val contractSignedAt: String? = null,
    /** Kiedy zrobiono kopię danych z umowy (gdy umowy jeszcze nie podpisano). */
    val offerTakenAt: String? = null,
)

@Serializable
data class SpOfferRowDto(val label: String = "", val value: String = "")

@Serializable
data class SpClientDto(val name: String = "Klient", val address: String? = null, val phone: String? = null)

@Serializable
data class SpMeDto(
    val userId: String = "",
    val isCrew: Boolean = false,
    val isLeader: Boolean = false,
    val canReview: Boolean = false,
    val canApprove: Boolean = false,
    /** Podpis etapu — lider (albo zarząd w zastępstwie). */
    val canSign: Boolean = false,
    val isAdmin: Boolean = false,
)

/** Wzorzec do przycisku „i": przykładowe zdjęcie albo film (`GET protocol-examples/{id}/file`). */
@Serializable
data class SpExampleDto(val id: String = "", val kind: String = "photo", val caption: String = "")

/** Zatwierdzenie etapu po podpisie lidera (inżynier opiekun / technolog). */
@Serializable
data class SpReviewDto(
    val accepted: Boolean = false,
    val comment: String = "",
    val by: String = "",
    val at: String = "",
    val role: String = "",
)

@Serializable
data class SpReviewsDto(val engineer: SpReviewDto? = null, val technolog: SpReviewDto? = null)

@Serializable
data class SpReviewersDto(val engineer: String? = null, val technolog: String? = null)

@Serializable
data class SpPersonDto(val id: String = "", val name: String = "")

@Serializable
data class SpFileDto(
    val id: String = "",
    val kind: String = "photo",
    val source: String = "camera",
    val takenAt: String = "",
    val authorId: String = "",
    val transcript: String? = null,
    val transcriptStatus: String? = null,
    val contentType: String? = null,
)

@Serializable
data class SpSiteValueDto(
    val text: String = "",
    val mode: String? = null,
    val callBeforeMin: Int? = null,
    val fileIds: List<String> = emptyList(),
    val by: String = "",
    val at: String = "",
)

@Serializable
data class SpSiteFieldDto(
    val key: String = "",
    val label: String = "",
    val current: SpSiteValueDto? = null,
    val history: List<SpSiteValueDto> = emptyList(),
    val confirmedHere: Boolean = false,
    val info: String? = null,
    /** Treść okna „i". */
    val hint: String = "",
    /** Szybki wybór (toaleta). */
    val options: List<String> = emptyList(),
    val examples: List<SpExampleDto> = emptyList(),
)

@Serializable
data class SpKeyDto(
    val holder: String = "",
    val note: String = "",
    val fileIds: List<String> = emptyList(),
    val by: String = "",
    val at: String = "",
)

@Serializable
data class SpSiteDto(
    val fields: List<SpSiteFieldDto> = emptyList(),
    val others: List<SpSiteFieldDto> = emptyList(),
    val key: SpKeyDto? = null,
    val keyHistory: List<SpKeyDto> = emptyList(),
    val confirmed: Boolean = false,
    val missing: Int = 0,
)

@Serializable
data class SpEvidenceDto(
    val fileId: String = "",
    val kind: String = "photo",
    val by: String = "",
    val at: String = "",
    val replaced: Boolean = false,
)

@Serializable
data class SpTextDto(val text: String = "", val by: String = "", val at: String = "", val replaced: Boolean = false)

@Serializable
data class SpComplianceDto(val ok: Boolean = true, val note: String = "", val by: String = "", val at: String = "")

@Serializable
data class SpDecisionDto(val accepted: Boolean = false, val comment: String = "", val by: String = "", val at: String = "")

@Serializable
data class SpNoteDto(val reason: String = "", val comment: String = "", val by: String = "", val at: String = "")

@Serializable
data class SpNeedDto(val have: Int = 0, val total: Int = 0)

/** Plik próby szczelności: `role` start / end / chart. */
@Serializable
data class SpAttemptFileDto(val fileId: String = "", val role: String = "photo")

@Serializable
data class SpAttemptNoteDto(val text: String = "", val fileId: String? = null, val by: String = "", val at: String = "")

/** Jedna próba szczelności — każda, też nieudana i przerwana (2026-12-09). */
@Serializable
data class SpMeasureAttemptDto(
    val id: String = "",
    val passed: Boolean = false,
    val cancelled: Boolean = false,
    val startBar: Double? = null,
    val endBar: Double? = null,
    val dropBar: Double? = null,
    val tempStartC: Double? = null,
    val tempEndC: Double? = null,
    val durationMin: Double? = null,
    val reasons: String = "",
    val source: String = "",
    val files: List<SpAttemptFileDto> = emptyList(),
    val notes: List<SpAttemptNoteDto> = emptyList(),
    val by: String = "",
    val at: String = "",
)

@Serializable
data class SpHistoryDto(val kind: String = "", val by: String = "", val at: String = "", val note: String? = null)

@Serializable
data class SpItemDto(
    val target: String = "",
    val itemId: String = "",
    val code: String = "",
    val label: String = "",
    val group: String = "",
    val hint: String = "",
    val instance: String = "",
    val instanceLabel: String = "",
    val repeat: String = "once",
    val kind: String = "check",
    val unit: String = "",
    val options: List<String> = emptyList(),
    val photoMin: Int = 0,
    val videoMin: Int = 0,
    val measure: String? = null,
    val compliance: String? = null,
    val final: Boolean = false,
    val naAllowed: Boolean = true,
    val examples: List<SpExampleDto> = emptyList(),
    val offerLine: String? = null,
    /** Tabelka „Z umowy" (Rozdzielacz, Obwody, System, Skrzynka). */
    val offerRows: List<SpOfferRowDto> = emptyList(),
    val status: String = "todo",
    val locked: Boolean = false,
    val evidence: List<SpEvidenceDto> = emptyList(),
    val texts: List<SpTextDto> = emptyList(),
    val answer: String? = null,
    val measureResult: JsonObject? = null,
    val measureAttempts: List<SpMeasureAttemptDto> = emptyList(),
    val complianceResult: SpComplianceDto? = null,
    val decision: SpDecisionDto? = null,
    val na: SpNoteDto? = null,
    val fix: SpNoteDto? = null,
    val doneBy: String? = null,
    val doneAt: String? = null,
    val complete: Boolean = false,
    val need: SpNeedDto = SpNeedDto(),
    val flags: List<String> = emptyList(),
    val history: List<SpHistoryDto> = emptyList(),
)

@Serializable
data class SpPairDto(
    val key: String = "",
    val nodeId: String = "",
    val nodeName: String = "",
    val stageKey: String? = null,
    val stageName: String? = null,
    val custom: Boolean = false,
    val title: String = "",
    val status: String = "not_started",
    val approvedBy: String? = null,
    val approvedAt: String? = null,
    /** Podpis lidera (PNG w plikach protokołu). */
    val signedBy: String? = null,
    val signedAt: String? = null,
    val signatureFileId: String? = null,
    val reviews: SpReviewsDto = SpReviewsDto(),
    /** Ostatnie odrzucenie — „do poprawy", lider podpisuje ponownie. */
    val rejection: SpReviewDto? = null,
    /** Kto zatwierdza: inżynier opiekun i technolog tej instalacji. */
    val reviewers: SpReviewersDto = SpReviewersDto(),
    val manifolds: List<SpLabelDto> = emptyList(),
    val fittings: List<SpFittingDto> = emptyList(),
    val items: List<SpItemDto> = emptyList(),
    val templates: List<SpItemDto> = emptyList(),
    val done: Int = 0,
    val total: Int = 0,
    val note: String? = null,
)

@Serializable
data class SpLabelDto(val id: String = "", val label: String = "")

@Serializable
data class SpFittingDto(val id: String = "", val numbers: List<Int> = emptyList())

/** Zdarzenie protokołu w kolejce i w żądaniu (`POST …/stage-protocol/events`). */
@Serializable
data class SpEventDto(
    val clientId: String,
    val kind: String,
    val target: String,
    val payload: JsonObject = JsonObject(emptyMap()),
    val occurredAt: String,
)

@Serializable
data class SpEventsRequest(val events: List<SpEventDto>)

/** Wiersz `GET /api/installations/my` z polami potrzebnymi kafelkowi „Protokół”. */
@Serializable
data class SpJobRowDto(
    val id: String = "",
    val dealId: String = "",
    val dealCode: String? = null,
    val scheduledAt: String? = null,
    val endDate: String? = null,
    val status: String = "planned",
    val durationDays: Int = 1,
    val leaderId: String? = null,
    val stagePicks: List<SpStagePickDto> = emptyList(),
    val client: JobClientDto = JobClientDto(),
)

@Serializable
data class SpStagePickDto(
    val nodeId: String = "",
    val key: String = "",
    val name: String = "",
    val custom: Boolean = false,
)
