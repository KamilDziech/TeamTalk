package com.ekotak.teamtalk.presentation.learning

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ekotak.teamtalk.data.audio.SpeechToText
import com.ekotak.teamtalk.data.learning.LearningRejectedException
import com.ekotak.teamtalk.data.learning.LearningRepository
import com.ekotak.teamtalk.data.learning.QueuedAnswer
import com.ekotak.teamtalk.data.mapper.toDomain
import com.ekotak.teamtalk.data.remote.api.TeamTalkApi
import com.ekotak.teamtalk.data.remote.dto.LearningAnswerDto
import com.ekotak.teamtalk.data.remote.dto.LearningAnswerRequest
import com.ekotak.teamtalk.data.remote.dto.LearningAssignmentsDto
import com.ekotak.teamtalk.data.remote.dto.LearningBatchDto
import com.ekotak.teamtalk.data.remote.dto.LearningEntryDto
import com.ekotak.teamtalk.data.remote.dto.LearningHistoryRowDto
import com.ekotak.teamtalk.data.remote.dto.LearningQuestion
import com.ekotak.teamtalk.data.remote.dto.LearningTestStepDto
import com.ekotak.teamtalk.data.remote.dto.LearningTodayDto
import com.ekotak.teamtalk.domain.model.MySkillEntry
import com.ekotak.teamtalk.domain.model.mineEntries
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject

enum class LearningTab(val label: String) {
    TODAY("Dziś"),
    HISTORY("Historia"),
    TEAM("Działy zespołu"),
    LEVELS("Poziomy"),
}

const val MAX_ANSWER = 4000

/**
 * NAUKA — 1:1 z panelem (`web/src/app/app/learning`): test na wejściu do działu,
 * a potem paczki, w których najpierw idą wszystkie pytania, a po ostatnim
 * wszystkie odpowiedzi jak rolki. W paczce bez zasięgu odpowiada się dalej,
 * a odpowiedzi czekają w [LearningRepository]; test wymaga połączenia.
 */
@HiltViewModel
class LearningViewModel @Inject constructor(
    private val repository: LearningRepository,
    private val api: TeamTalkApi,
    private val speech: SpeechToText,
) : ViewModel() {

    data class TestUi(
        val id: String,
        val step: LearningTestStepDto? = null,
        /** Sekundy do końca pytania. */
        val left: Int? = null,
        /** Połączenie padło: to samo żądanie czeka na „Spróbuj ponownie". */
        val error: String? = null,
    )

    data class UiState(
        val loading: Boolean = true,
        val refreshing: Boolean = false,
        val tab: LearningTab = LearningTab.TODAY,
        val today: LearningTodayDto? = null,
        val error: String? = null,
        // ── paczka ──
        val batch: LearningBatchDto? = null,
        val queue: List<QueuedAnswer> = emptyList(),
        val sent: Map<String, LearningAnswerDto> = emptyMap(),
        val reviewAt: Int = 0,
        val busy: Boolean = false,
        // ── test ──
        val test: TestUi? = null,
        // ── odpowiedź na pytanie z ekranu (paczka i test) ──
        val text: String = "",
        val choice: List<String> = emptyList(),
        val spoken: Boolean = false,
        val listening: Boolean = false,
        // ── historia ──
        val history: List<LearningHistoryRowDto>? = null,
        val historyMore: Boolean = false,
        val historyBusy: Boolean = false,
        val openRow: String? = null,
        // ── zespół i poziomy ──
        val team: LearningAssignmentsDto? = null,
        val levels: List<MySkillEntry> = emptyList(),
        val message: String? = null,
    ) {
        private fun queued(e: LearningEntryDto) = queue.any { it.entryId == e.id }
        private fun done(e: LearningEntryDto) = e.answer != null || sent.containsKey(e.id) || queued(e)

        val total: Int get() = batch?.entries?.size ?: 0
        val answered: Int get() = batch?.entries?.count(::done) ?: 0
        val waiting: Int get() = batch?.entries?.count(::queued) ?: 0
        val current: LearningEntryDto? get() = batch?.entries?.firstOrNull { !done(it) }

        /** Pytanie, na które właśnie trwa odpowiedź. */
        val question: LearningQuestion? get() = if (test != null) test.step?.question else current
        val filled: Boolean get() = if (question?.kind == "choice") choice.isNotEmpty() else text.isNotBlank()

        /** Odpowiedź z historii otwarta na cały ekran. */
        val openHistory: LearningHistoryRowDto? get() = history?.firstOrNull { it.id == openRow }
        val tabs: List<LearningTab>
            get() = LearningTab.entries.filter { it != LearningTab.TEAM || team?.canAssign == true }
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Tekst sprzed włączenia mikrofonu — dyktowanie dopisuje się na końcu. */
    private var typedBefore = ""
    private var autoReloaded: String? = null

    /** Jedno wejście na ekran testu = jeden klucz; po ubiciu aplikacji powstaje nowy. */
    private var testKey = ""
    private var testRetry: (suspend () -> Unit)? = null
    private var testClock: Job? = null
    private var gradePoll: Job? = null

    init {
        viewModelScope.launch {
            repository.open()
            // Zapamiętany stan od razu na ekran, świeży za chwilę z serwera.
            _state.update { it.copy(today = repository.saved.value.today, loading = repository.saved.value.today == null) }
            launch {
                combine(repository.saved, repository.sent) { saved, sent -> saved to sent }.collect { (saved, sent) ->
                    _state.update { it.copy(queue = saved.queue, sent = sent) }
                    saved.notice?.let { notice ->
                        repository.clearNotice()
                        _state.update { it.copy(message = "Odpowiedź nie została przyjęta: $notice") }
                        if (_state.value.batch != null) launch { reloadBatch() }
                    }
                    finishIfComplete()
                }
            }
            launch { retryLoop() }
            load()
        }
    }

    /** Robotnik wysyła w tle z rosnącym odstępem; przy otwartym ekranie próbujemy co 10 s. */
    private suspend fun retryLoop() {
        while (true) {
            if (_state.value.queue.isNotEmpty() && !_state.value.busy) guarded { repository.flush() }
            delay(10_000)
        }
    }

    fun refresh() {
        _state.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            load()
            if (_state.value.tab == LearningTab.HISTORY) loadHistory(reset = true)
        }
    }

    private suspend fun load() {
        val error = guarded { repository.today() }.let { r ->
            r.getOrNull()?.let { t -> _state.update { it.copy(today = t) } }
            r.exceptionOrNull()?.message
        }
        _state.update { it.copy(loading = false, refreshing = false, error = error) }
        guarded { repository.assignments() }.getOrNull()?.let { t -> _state.update { it.copy(team = t) } }
        guarded { mineEntries(api.getMySkills().data.toDomain()) }.getOrNull()
            ?.let { l -> _state.update { it.copy(levels = l) } }
    }

    fun setTab(tab: LearningTab) {
        _state.update { it.copy(tab = tab) }
        if (tab == LearningTab.HISTORY) viewModelScope.launch { loadHistory(reset = true) }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }

    // ── Paczka ───────────────────────────────────────────────────────────────

    fun start() {
        if (_state.value.busy) return
        autoReloaded = null
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val result = guarded { repository.startBatch() }
            val error = result.exceptionOrNull()
            // Bez zasięgu wracamy do dzisiejszej paczki zapisanej na telefonie.
            val batch = result.getOrNull() ?: repository.saved.value.batch?.takeIf {
                error !is LearningRejectedException && it.status == "open" && it.day.take(10) == warsawDay()
            }
            _state.update {
                it.copy(
                    busy = false,
                    batch = batch,
                    reviewAt = 0,
                    text = "",
                    choice = emptyList(),
                    spoken = false,
                    error = if (batch == null) error?.message else null,
                )
            }
            if (batch == null) {
                if (error is LearningRejectedException) guarded { repository.today() }.getOrNull()
                    ?.let { t -> _state.update { it.copy(today = t) } }
                return@launch
            }
            // Zdjęcia z góry: piwnica bez zasięgu nie zatrzyma paczki w połowie.
            launch {
                batch.entries.flatMap { e -> listOf(e.photo) + e.options.map { it.photo } }
                    .filterNotNull().forEach { repository.photo(it) }
            }
            finishIfComplete()
        }
    }

    fun closeBatch() {
        stopListening()
        gradePoll?.cancel()
        _state.update { it.copy(batch = null, reviewAt = 0, text = "", choice = emptyList(), spoken = false) }
        viewModelScope.launch { load() }
    }

    fun setText(value: String) = _state.update { it.copy(text = value.take(MAX_ANSWER)) }

    fun pick(optionId: String) = _state.update {
        val multi = it.question?.multi == true
        it.copy(
            choice = when {
                !multi -> listOf(optionId)
                optionId in it.choice -> it.choice - optionId
                else -> it.choice + optionId
            },
        )
    }

    /** Wysyła odpowiedź z ekranu; pusta albo [skip] = „Nie wiem". */
    fun send(skip: Boolean = false) {
        stopListening()
        val s = _state.value
        if (s.busy) return
        val question = s.question ?: return
        val blank = skip || !s.filled
        val mode = when {
            blank -> "skip"
            question.kind == "choice" -> "choice"
            s.spoken -> "voice"
            else -> "text"
        }
        val text = if (mode == "text" || mode == "voice") s.text.trim() else ""
        val choice = if (mode == "choice") s.choice else emptyList()
        if (s.test != null) {
            val entryId = s.test.step?.question?.entryId ?: return
            // Po błędzie sieci odpowiedź jest już zatwierdzona i czeka na ponowienie.
            if (s.test.error != null) return
            return sendTest(s.test.id, LearningAnswerRequest(entryId, UUID.randomUUID().toString(), mode, text, choice))
        }
        val batch = s.batch ?: return
        val entry = s.current ?: return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val saved = guarded { repository.submit(batch.id, entry.id, mode, text, choice) }
            saved.exceptionOrNull()?.let(::say)
            _state.update {
                if (saved.isFailure) {
                    it.copy(busy = false)
                } else {
                    it.copy(
                        busy = false,
                        queue = repository.saved.value.queue,
                        text = "",
                        choice = emptyList(),
                        spoken = false,
                    )
                }
            }
            // Następne pytanie nie czeka na serwer.
            launch { guarded { repository.flush() } }
        }
    }

    fun reviewTo(index: Int) = _state.update { it.copy(reviewAt = index.coerceIn(0, it.total)) }

    /** Ostatnia odpowiedź doszła do serwera: pobieramy karty odpowiedzi. */
    private fun finishIfComplete() {
        val s = _state.value
        if (s.batch?.status == "open" && s.current == null && s.waiting == 0 && !s.busy) {
            // Raz na każdą nową odpowiedź: świeża paczka też tu wraca i kręciłaby się w kółko.
            val key = "${s.batch.id}:${s.sent.size}"
            if (key == autoReloaded) return
            autoReloaded = key
            viewModelScope.launch { reloadBatch() }
        }
    }

    fun reloadReview() = viewModelScope.launch { reloadBatch() }

    private suspend fun reloadBatch() {
        val id = _state.value.batch?.id ?: return
        _state.update { it.copy(busy = true, error = null) }
        val r = guarded { repository.batch(id) }
        _state.update {
            it.copy(
                busy = false,
                batch = if (it.batch?.id == id) r.getOrNull() ?: it.batch else it.batch,
                error = r.exceptionOrNull()?.message,
            )
        }
        val fresh = r.getOrNull()
        if (fresh?.status == "done") {
            viewModelScope.launch {
                fresh.entries.flatMap { e -> e.review?.cards.orEmpty().mapNotNull { it.photo } }
                    .forEach { repository.photo(it) }
            }
            pollGrades(fresh)
            guarded { repository.today() }.getOrNull()?.let { t -> _state.update { it.copy(today = t) } }
        }
    }

    /** AI ocenia jeszcze ostatnie odpowiedzi: pytamy co 4 s, najwyżej 2 minuty. */
    private fun pollGrades(done: LearningBatchDto) {
        gradePoll?.cancel()
        if (done.entries.none { it.answer?.status == "pending" }) return
        gradePoll = viewModelScope.launch {
            repeat(30) {
                delay(4_000)
                val fresh = guarded { repository.batch(done.id) }.getOrNull() ?: return@repeat
                _state.update { if (it.batch?.id == fresh.id) it.copy(batch = fresh) else it }
                if (fresh.entries.none { it.answer?.status == "pending" }) return@launch
            }
        }
    }

    // ── Test ─────────────────────────────────────────────────────────────────

    fun startTest(nodeId: String) {
        if (_state.value.busy) return
        testKey = UUID.randomUUID().toString()
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = guarded { repository.startTest(nodeId) }
            val id = r.getOrNull()
            _state.update {
                it.copy(busy = false, test = id?.let { i -> TestUi(i) }, error = r.exceptionOrNull()?.message)
            }
            if (id != null) runTest { nextTest(id) }
        }
    }

    fun retryTest() {
        testRetry?.let(::runTest)
    }

    /** Pytanie otwarte w chwili wyjścia serwer policzy jako błędne. */
    fun closeTest() {
        stopListening()
        testClock?.cancel()
        testRetry = null
        _state.update { it.copy(test = null, busy = false, text = "", choice = emptyList(), spoken = false) }
        viewModelScope.launch { load() }
    }

    private fun runTest(job: suspend () -> Unit) {
        testRetry = null
        _state.update { it.copy(busy = true, test = it.test?.copy(error = null)) }
        viewModelScope.launch {
            val e = guarded { job() }.exceptionOrNull()
            if (e != null) testRetry = job
            _state.update { it.copy(busy = false, test = it.test?.copy(error = e?.message ?: e?.let { "Nie udało się." })) }
        }
    }

    private fun sendTest(id: String, answer: LearningAnswerRequest) = runTest {
        testClock?.cancel()
        try {
            repository.answerTest(id, answer)
        } catch (_: LearningRejectedException) {
            // Pytanie wycofane w trakcie testu: idziemy dalej.
        }
        nextTest(id)
    }

    private suspend fun nextTest(id: String) {
        val step = repository.nextTest(id, testKey)
        if (_state.value.test?.id != id) return
        testClock?.cancel()
        _state.update {
            it.copy(
                test = TestUi(id, step, left = step.question?.leftSec),
                text = "",
                choice = emptyList(),
                spoken = false,
            )
        }
        val question = step.question
        testClock = when {
            question != null -> viewModelScope.launch { countDown(question.leftSec) }
            step.finished && step.passed == null -> viewModelScope.launch {
                delay(4_000)
                // Ostatnie odpowiedzi ocenia jeszcze AI. Osobna korutyna, bo [nextTest] kasuje ten zegar.
                viewModelScope.launch { awaitTestGrade(id) }
            }
            else -> null
        }
    }

    private suspend fun awaitTestGrade(id: String) {
        while (_state.value.test?.id == id && guarded { nextTest(id) }.isFailure) delay(4_000)
    }

    /** Liczone od zegara telefonu, więc wyjście z aplikacji nie zatrzymuje czasu. */
    private suspend fun countDown(seconds: Int) {
        val end = SystemClock.elapsedRealtime() + seconds * 1000L
        while (true) {
            val left = ((end - SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)
            _state.update { it.copy(test = it.test?.copy(left = left)) }
            if (left == 0 && !_state.value.busy) return send()
            delay(250)
        }
    }

    // ── Dyktowanie ───────────────────────────────────────────────────────────

    fun toggleVoice() {
        if (_state.value.listening) return stopListening()
        if (!speech.isAvailable()) {
            return _state.update { it.copy(message = "Rozpoznawanie mowy niedostępne. Wpisz odpowiedź ręcznie.") }
        }
        typedBefore = _state.value.text.trim()
        speech.onText = { said ->
            // Spóźniony wynik po wysłaniu nie może wpaść do następnego pytania.
            if (_state.value.listening) {
                val text = listOf(typedBefore, said).filter { it.isNotBlank() }.joinToString(" ")
                _state.update { it.copy(text = text.take(MAX_ANSWER), spoken = true) }
            }
        }
        speech.onError = { m -> _state.update { it.copy(listening = false, message = m) } }
        speech.onDone = { _state.update { it.copy(listening = false) } }
        _state.update { it.copy(listening = true) }
        speech.start(continuous = true)
    }

    fun stopListening() {
        if (!_state.value.listening) return
        speech.stop()
        _state.update { it.copy(listening = false) }
    }

    override fun onCleared() {
        if (_state.value.listening) speech.cancel()
    }

    // ── Zgłoszenia i historia ────────────────────────────────────────────────

    fun appeal(answerId: String, reason: String, onDone: () -> Unit) {
        viewModelScope.launch {
            val r = guarded { repository.appeal(answerId, reason.trim().ifEmpty { null }) }
            r.exceptionOrNull()?.let(::say)
            r.getOrNull()?.let { fresh ->
                _state.update { s ->
                    s.copy(
                        batch = s.batch?.copy(
                            entries = s.batch.entries.map { e -> if (e.answer?.id == fresh.id) e.copy(answer = fresh) else e },
                        ),
                        history = s.history?.map { h -> if (h.answer.id == fresh.id) h.copy(answer = fresh) else h },
                    )
                }
            }
            onDone()
        }
    }

    fun openRow(id: String?) = _state.update { it.copy(openRow = id) }

    fun moreHistory() {
        viewModelScope.launch { loadHistory(reset = false) }
    }

    private suspend fun loadHistory(reset: Boolean) {
        if (_state.value.historyBusy) return
        _state.update { it.copy(historyBusy = true) }
        val before = if (reset) null else _state.value.history?.lastOrNull()?.at
        val r = guarded { repository.history(before) }
        _state.update { s ->
            val page = r.getOrNull()
            s.copy(
                historyBusy = false,
                refreshing = false,
                history = when {
                    page == null -> s.history
                    reset -> page
                    else -> (s.history.orEmpty() + page).distinctBy { it.id }
                },
                historyMore = page?.let { it.size >= HISTORY_PAGE } ?: s.historyMore,
                message = r.exceptionOrNull()?.message ?: s.message,
            )
        }
    }

    // ── Działy zespołu ───────────────────────────────────────────────────────

    fun assign(userIds: List<String>, nodeId: String, dueDate: String?, onDone: () -> Unit) =
        team("Przypisano dział.", onDone) { repository.assign(userIds, nodeId, dueDate) }

    fun unassign(id: String) = team("Odpięto dział.", {}) { repository.unassign(id) }

    private fun team(ok: String, onDone: () -> Unit, action: suspend () -> LearningAssignmentsDto) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val r = guarded { action() }
            _state.update {
                it.copy(busy = false, team = r.getOrNull() ?: it.team, message = r.exceptionOrNull()?.message ?: ok)
            }
            if (r.isSuccess) onDone()
        }
    }

    // ── Media ────────────────────────────────────────────────────────────────

    suspend fun photo(key: String): File? = repository.photo(key)

    suspend fun streamHeaders(): Map<String, String> = repository.streamHeaders()

    private fun say(e: Throwable) = _state.update { it.copy(message = e.message ?: "Nie udało się.") }

    /** `runCatching`, który nie połyka anulowania korutyny. */
    private suspend fun <T> guarded(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun warsawDay() = LocalDate.now(ZoneId.of("Europe/Warsaw")).toString()

    private companion object {
        const val HISTORY_PAGE = 30
    }
}
