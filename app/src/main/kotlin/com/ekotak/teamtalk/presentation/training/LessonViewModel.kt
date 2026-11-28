package com.ekotak.teamtalk.presentation.training

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ekotak.teamtalk.data.local.preferences.SessionPreferences
import kotlinx.coroutines.flow.first
import com.ekotak.teamtalk.domain.model.AttemptState
import com.ekotak.teamtalk.domain.model.AttemptStatus
import com.ekotak.teamtalk.domain.model.PlayerState
import com.ekotak.teamtalk.domain.model.QuestionKind
import com.ekotak.teamtalk.domain.model.ReviewItem
import com.ekotak.teamtalk.domain.repository.TrainingRepository
import com.ekotak.teamtalk.presentation.crm.crmErrorMessage
import com.ekotak.teamtalk.presentation.crm.parseIsoMillis
import com.ekotak.teamtalk.worker.TrainingVideos
import com.ekotak.teamtalk.worker.VideoDownload
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.File
import javax.inject.Inject

/**
 * Etap lekcji v2: film → zasady → pytanie po pytaniu → wynik; osobno plansza
 * przerwanego testu (decyzja 2026-11-28: przerwane podejście przepada).
 */
enum class LessonPhase { VIDEO, RULES, QUESTION, VOIDED, RESULT }

/**
 * Ile obejrzeć filmu z linku (YouTube), żeby odblokować test. Dla filmu u nas
 * bramkę liczy serwer (`testLocked`), tu zostaje tylko dla linków.
 */
private const val WATCHED_THRESHOLD = 0.95f

/** Ręczne „Obejrzałem” dla linków bez raportu postępu (Loom) — po tylu sekundach. */
private const val MANUAL_CONFIRM_AFTER_SECONDS = 30

/** Postęp filmu u nas zapisujemy co tyle sekund odtwarzania (i przy pauzie). */
private const val PROGRESS_SAVE_EVERY_MS = 10_000L

/**
 * Lekcja v2 (`design/mockups/modul-szkolenia-elearning.html`). Reguły testu
 * trzyma serwer: losuje zestaw, tasuje odpowiedzi, liczy termin każdego pytania
 * i ocenia. Telefon odlicza czas do terminu z serwera, pokazuje jedno pytanie
 * naraz bez „Wstecz” i wysyła odpowiedź od razu po zatwierdzeniu.
 */
@HiltViewModel
class LessonViewModel @Inject constructor(
    private val repository: TrainingRepository,
    private val sessionPreferences: SessionPreferences,
    @ApplicationContext private val appContext: Context,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    /** Ciasteczko sesji dla strumienia filmu (VideoView nie przechodzi przez OkHttp). */
    suspend fun streamHeaders(): Map<String, String> =
        sessionPreferences.token.first()?.let { mapOf("Cookie" to "b360_session=$it") }.orEmpty()

    val lessonIdForVideo: String get() = lessonId

    data class UiState(
        val isLoading: Boolean = true,
        val forbidden: Boolean = false,
        val error: String? = null,
        val player: PlayerState? = null,
        val phase: LessonPhase = LessonPhase.VIDEO,
        // ── film z linku (YouTube/Loom) — bramka po stronie telefonu ──
        val watched: Float = 0f,
        val trackable: Boolean = false,
        val manualWatched: Boolean = false,
        val videoError: Int? = null,
        val dwellSeconds: Int = 0,
        // ── film u nas ──
        val download: VideoDownload = VideoDownload.None,
        /** Skok do fragmentu (z przeglądu błędów) — sekundy, zużywany przez odtwarzacz. */
        val seekTo: Int? = null,
        // ── test ──
        val attempt: AttemptState? = null,
        val selected: List<Int> = emptyList(),
        val remainingSeconds: Int = 0,
        val sending: Boolean = false,
        val review: List<ReviewItem> = emptyList(),
        val message: String? = null,
    ) {
        val lesson get() = player?.lesson

        /** Czy wolno zacząć test: film u nas — decyzja serwera; link — bramka lokalna. */
        val videoDone: Boolean
            get() {
                val p = player ?: return false
                if (p.lesson.hasVideoFile) return !p.testLocked
                if (p.lesson.videoUrl.isBlank()) return true
                return when {
                    videoError != null -> manualWatched
                    trackable -> watched >= WATCHED_THRESHOLD || manualWatched
                    else -> manualWatched
                }
            }

        val canConfirmManually: Boolean get() =
            videoError != null || dwellSeconds >= MANUAL_CONFIRM_AFTER_SECONDS
    }

    private val lessonId: String = savedStateHandle.get<String>("lessonId").orEmpty()

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var tickJob: Job? = null
    private var dwellJob: Job? = null
    private var downloadJob: Job? = null
    /** Różnica zegara serwera i telefonu (ms) — termin pytania jest z serwera. */
    private var skewMs = 0L
    /** Pytanie, na które poszła już odpowiedź (żeby auto-wysyłka nie poszła drugi raz). */
    private var sentFor: String? = null
    private var lastProgressSave = 0L

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null, forbidden = false) }
            try {
                val player = repository.getPlayer(lessonId)
                val open = player.openAttempt?.takeIf { it.status == AttemptStatus.IN_PROGRESS }
                _state.update {
                    it.copy(
                        isLoading = false,
                        player = player,
                        trackable = player.lesson.videoProvider.equals("youtube", true) &&
                            youtubeId(player.lesson.videoUrl) != null,
                        phase = when {
                            open != null -> LessonPhase.QUESTION
                            player.lastInterrupted != null -> LessonPhase.VOIDED
                            else -> LessonPhase.VIDEO
                        },
                    )
                }
                open?.let { applyAttempt(it) }
                startDwellCounter()
                observeDownload(player)
            } catch (e: HttpException) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        forbidden = e.code() == 403,
                        error = if (e.code() == 403) null else crmErrorMessage(e, "Nie udało się otworzyć lekcji"),
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, error = crmErrorMessage(e, "Nie udało się otworzyć lekcji")) }
            }
        }
    }

    private suspend fun reloadPlayer() {
        runCatching { repository.getPlayer(lessonId) }.getOrNull()?.let { p -> _state.update { it.copy(player = p) } }
    }

    // ── Film z linku ────────────────────────────────────────────────────────

    fun onWatchProgress(fraction: Float) {
        _state.update { it.copy(watched = maxOf(it.watched, fraction.coerceIn(0f, 1f))) }
    }

    fun onVideoEnded() = _state.update { it.copy(watched = 1f) }

    fun onVideoFailed(code: Int) = _state.update { it.copy(videoError = code) }

    fun confirmWatchedManually() = _state.update { it.copy(manualWatched = true) }

    // ── Film u nas ──────────────────────────────────────────────────────────

    /**
     * Raport z odtwarzacza: pozycja i REALNIE odtworzone sekundy (przewijanie się
     * nie liczy — liczy to odtwarzacz). Serwer uznaje film od 95% i odblokowuje test.
     */
    fun onFilePlayback(positionSec: Int, watchedSec: Int, durationSec: Int?, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastProgressSave < PROGRESS_SAVE_EVERY_MS) return
        lastProgressSave = now
        viewModelScope.launch {
            val completed = runCatching {
                repository.saveProgress(lessonId, positionSec, watchedSec, durationSec)
            }.getOrNull() ?: return@launch
            _state.update { s ->
                val p = s.player ?: return@update s
                s.copy(
                    player = p.copy(
                        videoPositionSec = positionSec,
                        videoWatchedSec = maxOf(p.videoWatchedSec, watchedSec),
                        videoCompleted = p.videoCompleted || completed,
                        testLocked = p.testLocked && !completed,
                    ),
                )
            }
        }
    }

    fun consumeSeek() = _state.update { it.copy(seekTo = null) }

    /** Przełącznik „Pobierz na Wi-Fi”. */
    fun setDownload(enabled: Boolean) {
        val p = _state.value.player ?: return
        if (enabled) TrainingVideos.enqueue(appContext, lessonId, p.lesson.version)
        else TrainingVideos.remove(appContext, lessonId, p.lesson.version)
    }

    private fun observeDownload(player: PlayerState) {
        if (!player.lesson.hasVideoFile) return
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            TrainingVideos.observe(appContext, lessonId, player.lesson.version).collect { d ->
                _state.update { it.copy(download = d) }
            }
        }
    }

    /** Plik pobrany na telefon — odtwarzacz bierze go zamiast strumienia. */
    fun localVideo(): File? = (_state.value.download as? VideoDownload.Ready)?.file

    // ── Test ────────────────────────────────────────────────────────────────

    fun showRules() = _state.update { it.copy(phase = LessonPhase.RULES) }

    fun backToVideo() = _state.update { it.copy(phase = LessonPhase.VIDEO) }

    fun startTest() {
        if (_state.value.sending) return
        viewModelScope.launch {
            _state.update { it.copy(sending = true, message = null) }
            try {
                val st = repository.startAttempt(lessonId)
                _state.update { it.copy(sending = false, review = emptyList()) }
                applyAttempt(st)
            } catch (e: Exception) {
                _state.update { it.copy(sending = false, message = crmErrorMessage(e, "Nie udało się rozpocząć testu")) }
            }
        }
    }

    fun select(option: Int) {
        val q = _state.value.attempt?.question ?: return
        if (_state.value.sending) return
        _state.update { s ->
            val next = when {
                q.kind == QuestionKind.SINGLE -> listOf(option)
                option in s.selected -> s.selected - option
                else -> s.selected + option
            }
            s.copy(selected = next)
        }
    }

    /** Zatwierdzenie (albo auto-wysyłka po czasie) — bez powrotu do pytania. */
    fun confirm() {
        val s = _state.value
        val attempt = s.attempt ?: return
        val q = attempt.question ?: return
        if (sentFor == q.id) return
        sentFor = q.id
        viewModelScope.launch {
            _state.update { it.copy(sending = true) }
            try {
                val next = repository.answer(attempt.attemptId, q.id, s.selected)
                _state.update { it.copy(sending = false) }
                applyAttempt(next)
            } catch (e: Exception) {
                // Pytanie mogło już się zamknąć — stan bierzemy z serwera.
                sentFor = null
                val fresh = runCatching { repository.getAttempt(attempt.attemptId) }.getOrNull()
                _state.update {
                    it.copy(
                        sending = false,
                        message = if (fresh == null) crmErrorMessage(e, "Nie udało się wysłać odpowiedzi") else null,
                    )
                }
                fresh?.let { applyAttempt(it) }
            }
        }
    }

    private suspend fun applyAttempt(st: AttemptState) {
        parseIsoMillis(st.serverNow)?.let { skewMs = it - System.currentTimeMillis() }
        when (st.status) {
            AttemptStatus.IN_PROGRESS -> {
                if (st.question?.id != _state.value.attempt?.question?.id) sentFor = null
                _state.update { it.copy(attempt = st, phase = LessonPhase.QUESTION, selected = emptyList()) }
                startTicker()
            }
            AttemptStatus.VOIDED -> {
                tickJob?.cancel()
                _state.update { it.copy(attempt = st, phase = LessonPhase.VOIDED) }
                reloadPlayer()
            }
            else -> {
                tickJob?.cancel()
                val review = runCatching { repository.getReview(st.attemptId) }.getOrDefault(emptyList())
                _state.update { it.copy(attempt = st, phase = LessonPhase.RESULT, review = review) }
                reloadPlayer()
            }
        }
    }

    private fun startTicker() {
        tickJob?.cancel()
        tickJob = viewModelScope.launch {
            while (true) {
                val q = _state.value.attempt?.question ?: return@launch
                val deadline = parseIsoMillis(q.deadlineAt) ?: return@launch
                val left = ((deadline - (System.currentTimeMillis() + skewMs) + 999) / 1000).toInt().coerceAtLeast(0)
                _state.update { it.copy(remainingSeconds = left) }
                if (left == 0 && sentFor != q.id) confirm()
                delay(250)
            }
        }
    }

    /** Z przeglądu błędów: wróć do filmu i przewiń do fragmentu. */
    fun jumpTo(sec: Int) = _state.update { it.copy(phase = LessonPhase.VIDEO, seekTo = sec) }

    fun clearMessage() = _state.update { it.copy(message = null) }

    fun openCertificate(cacheDir: File, onReady: (File) -> Unit) {
        viewModelScope.launch {
            try {
                val dir = File(cacheDir, "certificates").apply { mkdirs() }
                val target = File(dir, "$lessonId.pdf")
                // Certyfikat zmienia się z nową wersją i wynikiem — pobieramy zawsze świeży.
                repository.downloadCertificate(lessonId, target)
                onReady(target)
            } catch (e: Exception) {
                _state.update { it.copy(message = crmErrorMessage(e, "Nie udało się pobrać certyfikatu")) }
            }
        }
    }

    override fun onCleared() {
        tickJob?.cancel()
        dwellJob?.cancel()
        downloadJob?.cancel()
        super.onCleared()
    }

    private fun startDwellCounter() {
        dwellJob?.cancel()
        dwellJob = viewModelScope.launch {
            while (true) {
                delay(1000)
                _state.update { it.copy(dwellSeconds = it.dwellSeconds + 1) }
            }
        }
    }
}
