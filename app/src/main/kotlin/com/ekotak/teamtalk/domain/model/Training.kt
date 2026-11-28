package com.ekotak.teamtalk.domain.model

/**
 * Model modułu SZKOLENIA — odwzorowanie `api/src/modules/training/domain`
 * z board360. Na telefon wchodzi wyłącznie widok PRACOWNIKA (zakładka
 * HR → Szkolenia): lista przypisań, lekcja z filmem, test i certyfikat.
 * Katalog lekcji, pytania i przypisywanie osób wymagają `training.manage`
 * i zostają w panelu (ustalenie 2026-09-06, `design/mockups/modul-szkolenia.html`).
 */

/** Stan przypisania — te same cztery wartości co `AssignmentStatus` w API. */
enum class AssignmentStatus(val wire: String, val label: String) {
    ASSIGNED("assigned", "Do zrobienia"),
    IN_PROGRESS("in_progress", "W toku"),
    PASSED("passed", "Zaliczone"),
    FAILED("failed", "Do poprawy"),
    ;

    companion object {
        fun from(wire: String?): AssignmentStatus =
            entries.firstOrNull { it.wire == wire } ?: ASSIGNED
    }
}

enum class QuestionKind(val wire: String) {
    SINGLE("single"),
    MULTI("multi"),
    ;

    companion object {
        fun from(wire: String?): QuestionKind = if (wire == "multi") MULTI else SINGLE
    }
}

/**
 * Pozycja listy „Moje szkolenia" (`GET /api/training/my`).
 *
 * `expiresAt` liczy serwer z `validityMonths` — aplikacja tylko porównuje je
 * z dzisiejszą datą, żeby zaliczone szkolenie po terminie ważności pokazać jako
 * „Do odnowienia". Własnej arytmetyki miesięcy tu nie ma i być nie powinno.
 */
data class TrainingAssignment(
    val id: String,
    val lessonId: String,
    val title: String,
    val description: String?,
    val status: AssignmentStatus,
    val score: Int?,
    val passThreshold: Int,
    val questionCount: Int,
    /** ISO-8601 albo `null` — termin wykonania nadany przy przypisaniu. */
    val dueDate: String?,
    val completedAt: String?,
    /** Do kiedy zaliczenie jest ważne (`null` = bezterminowo). */
    val expiresAt: String?,
    val assignedBy: String?,
    // ── v2 (2026-11-28) ──
    /** Węzeł drzewa Bazy wiedzy, w którym leży lekcja (`null` = bez kategorii). */
    val folderId: String? = null,
    val version: Int = 1,
    /** Lekcja w nowej (istotnej) wersji, jeszcze niezaliczona — plansza „v2”. */
    val newVersion: Boolean = false,
    val lastChangeNote: String? = null,
    val failStreak: Int = 0,
    val hasVideoFile: Boolean = false,
    val videoSize: Long? = null,
    val videoDurationSec: Int? = null,
    val videoPositionSec: Int = 0,
    val videoCompleted: Boolean = false,
    /** Wynik do rankingu tej lekcji (średnia z 2 ostatnich podejść). */
    val rankScore: Int? = null,
    val rankDurationSec: Int? = null,
)

/** Materiał lekcji — bez pytań, te idą osobno i bez klucza odpowiedzi. */
data class TrainingLesson(
    val id: String,
    val title: String,
    /** Pole „Transkrypcja" z panelu; bywa bardzo długie (do 100 tys. znaków). */
    val description: String?,
    val videoUrl: String,
    /** `youtube`, `loom` albo cokolwiek, co rozpoznał serwer przy zapisie. */
    val videoProvider: String,
    val passThreshold: Int,
    val validityMonths: Int?,
    // ── v2 ──
    val version: Int = 1,
    val secondsPerQuestion: Int = 25,
    val questionsPerAttempt: Int = 10,
    /** Film wgrany do nas — strumień z API i pobieranie na Wi-Fi. */
    val hasVideoFile: Boolean = false,
    val videoSize: Long? = null,
    val videoDurationSec: Int? = null,
)

/** Pytanie w wersji dla playera — API nie wysyła poprawnych odpowiedzi. */
data class PlayableQuestion(
    val id: String,
    val prompt: String,
    val kind: QuestionKind,
    val options: List<String>,
)

/** Komplet do odtworzenia lekcji (`GET /api/training/lessons/:id/play`). */
data class PlayableLesson(
    val assignmentId: String,
    val lesson: TrainingLesson,
    val questions: List<PlayableQuestion>,
    val status: AssignmentStatus,
    val lastScore: Int?,
)

/** Odpowiedź na jedno pytanie — indeksy zaznaczonych opcji. */
data class TrainingAnswer(val questionId: String, val selected: List<Int>)

/** Wynik oceniony przez serwer (`POST /api/training/assignments/:id/submit`). */
data class GradeResult(
    val score: Int,
    val passed: Boolean,
    val passThreshold: Int,
    val correctCount: Int,
    val total: Int,
)
