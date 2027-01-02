package com.ekotak.teamtalk.presentation.learning

import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ekotak.teamtalk.data.audio.SpeechToText
import com.ekotak.teamtalk.data.files.AuditPhotoScaler
import com.ekotak.teamtalk.data.learning.LearningRejectedException
import com.ekotak.teamtalk.data.learning.LearningRepository
import com.ekotak.teamtalk.data.learning.TestListener
import com.ekotak.teamtalk.data.mapper.toDomain
import com.ekotak.teamtalk.data.remote.api.TeamTalkApi
import com.ekotak.teamtalk.data.remote.dto.LearningAnswerRequest
import com.ekotak.teamtalk.data.remote.dto.LearningAssignmentsDto
import com.ekotak.teamtalk.data.remote.dto.LearningCommentsDto
import com.ekotak.teamtalk.data.remote.dto.LearningFinishedTestDto
import com.ekotak.teamtalk.data.remote.dto.LearningHistoryRowDto
import com.ekotak.teamtalk.data.remote.dto.LearningOverviewDto
import com.ekotak.teamtalk.data.remote.dto.LearningQuestion
import com.ekotak.teamtalk.data.remote.dto.LearningRankingDto
import com.ekotak.teamtalk.data.remote.dto.LearningResultDto
import com.ekotak.teamtalk.data.remote.dto.LearningSocialDto
import com.ekotak.teamtalk.data.remote.dto.LearningStudyDto
import com.ekotak.teamtalk.data.remote.dto.LearningStudyEntryDto
import com.ekotak.teamtalk.data.remote.dto.LearningTestStepDto
import com.ekotak.teamtalk.domain.model.MySkillEntry
import com.ekotak.teamtalk.domain.model.mineEntries
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class LearningView(val title: String) {
    HOME("Szkolenie"),
    TEST("Test"),
    STUDY("Nauka"),
    RANKING("Ranking"),
    SAVED("Zapisane"),
    PERMITS("Moje uprawnienia"),
    HISTORY("Historia testów"),
    LEVELS("Moje poziomy"),
    TEAM("Zespół"),
}

const val MAX_ANSWER = 4000

/**
 * SZKOLENIE, 1:1 z panelem (`web/src/app/app/learning`): test, nauka do czytania
 * i ranking. Naukę otwartą raz da się czytać bez zasięgu; test wymaga połączenia.
 */
@HiltViewModel
class LearningViewModel @Inject constructor(
    private val repository: LearningRepository,
    private val api: TeamTalkApi,
    private val speech: SpeechToText,
    private val listener: TestListener,
    private val scaler: AuditPhotoScaler,
    args: SavedStateHandle,
) : ViewModel() {

    enum class Pause { USER, CALL }

    data class Alarm(val count: Int, val stopped: Boolean)

    data class TestUi(
        val id: String,
        val nodeId: String,
        val step: LearningTestStepDto? = null,
        /** Sekundy do końca pytania. */
        val left: Int? = null,
        /** Połączenie padło: to samo żądanie czeka na „Spróbuj ponownie". */
        val error: String? = null,
        /** Odpowiedzi po ukończeniu testu. */
        val results: List<LearningResultDto>? = null,
        val resultsError: String? = null,
        /** Tylko wynik ukończonego testu: bez mikrofonu. */
        val viewing: Boolean = false,
        val paused: Pause? = null,
        /** Czerwony ekran po rozmowie o pytaniu. */
        val alarm: Alarm? = null,
        /** Alarmy, o których pracownik już wie; null = jeszcze nie wiadomo, ile ich było. */
        val seenAlarms: Int? = null,
    )

    data class StudyUi(
        val data: LearningStudyDto? = null,
        /** Pytanie, na którym nauka się otwiera. */
        val start: Int = 0,
        val error: String? = null,
        /** Stan z serwera po wysłaniu całej nauki; null = jeszcze nie dotarła. */
        val result: LearningOverviewDto? = null,
        /** Same zapisane pytania: można przewijać bez czytania po kolei. */
        val savedOnly: Boolean = false,
    )

    /** Komentarze otwarte pod pytaniem. */
    data class TalkUi(
        val itemId: String,
        val kind: String = "comment",
        val data: LearningCommentsDto? = null,
        val error: String? = null,
        val busy: Boolean = false,
    )

    data class UiState(
        val loading: Boolean = true,
        val refreshing: Boolean = false,
        val view: LearningView = LearningView.HOME,
        val overview: LearningOverviewDto? = null,
        val error: String? = null,
        val busy: Boolean = false,
        // ── nauka ──
        val waiting: Int = 0,
        val study: StudyUi? = null,
        /** Zapisane pytania; null = jeszcze niewczytane. */
        val savedEntries: List<LearningStudyEntryDto>? = null,
        val savedError: String? = null,
        val talk: TalkUi? = null,
        // ── test ──
        val test: TestUi? = null,
        // ── odpowiedź w teście ──
        val text: String = "",
        val choice: List<String> = emptyList(),
        val spoken: Boolean = false,
        val listening: Boolean = false,
        // ── ranking ──
        val ranking: LearningRankingDto? = null,
        val rankingError: String? = null,
        // ── historia ──
        val finished: List<LearningFinishedTestDto> = emptyList(),
        val history: List<LearningHistoryRowDto>? = null,
        val historyMore: Boolean = false,
        val historyBusy: Boolean = false,
        val openRow: String? = null,
        // ── zespół i poziomy ──
        val team: LearningAssignmentsDto? = null,
        val levels: List<MySkillEntry> = emptyList(),
        val message: String? = null,
    ) {
        val question: LearningQuestion? get() = test?.step?.question
        val filled: Boolean get() = if (question?.kind == "open") text.isNotBlank() else choice.isNotEmpty()

        /** Niedokończoną rozsypankę wysyła tylko koniec czasu. */
        val ready: Boolean get() = filled && (question?.kind != "order" || choice.size == question?.options?.size)

        /** Odpowiedź z historii otwarta na cały ekran. */
        val openHistory: LearningHistoryRowDto? get() = history?.firstOrNull { it.id == openRow }
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Tekst sprzed włączenia mikrofonu — dyktowanie dopisuje się na końcu. */
    private var typedBefore = ""

    /** Jedno wejście na ekran testu = jeden klucz; po ubiciu aplikacji powstaje nowy. */
    private var testKey = ""
    private var testRetry: (suspend () -> Unit)? = null
    private var testClock: Job? = null

    /** Pracownik ma test na ekranie. Bez tego następne pytanie się nie otworzy. */
    private val present = MutableStateFlow(true)

    /** Serwer sprawdza jeden fragment naraz; w kolejce czeka tylko najnowszy. */
    private val hearing = Mutex()
    private var newestClip = 0

    init {
        // Wejście z powiadomienia o komentarzu.
        args.get<String>("itemId")?.let { openTalk(it) }
        listener.onClip = { entryId, wav -> viewModelScope.launch { check(entryId, wav) } }
        viewModelScope.launch {
            repository.open()
            _state.update { it.copy(loading = repository.saved.value.overview == null) }
            launch {
                // Zapamiętany stan od razu na ekran, świeży za chwilę z serwera.
                repository.saved.collect { s -> _state.update { it.copy(overview = s.overview, waiting = s.reads.size) } }
            }
            launch { retryLoop() }
            load()
        }
    }

    /** Robotnik wysyła w tle z rosnącym odstępem; przy otwartym ekranie próbujemy co 10 s. */
    private suspend fun retryLoop() {
        while (true) {
            if (_state.value.waiting > 0) guarded { repository.flush() }
            delay(10_000)
        }
    }

    fun refresh() {
        _state.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            when (_state.value.view) {
                LearningView.HISTORY -> loadHistory(reset = true)
                LearningView.RANKING -> loadRanking(_state.value.ranking?.nodeId)
                LearningView.SAVED -> loadSaved()
                else -> Unit
            }
            load()
        }
    }

    private suspend fun load() {
        // Najpierw zaległa nauka, żeby stan z serwera już ją liczył.
        guarded { repository.flush() }
        val error = guarded { repository.overview() }.exceptionOrNull()
        _state.update { it.copy(loading = false, refreshing = false, error = error?.message) }
        guarded { repository.assignments() }.getOrNull()?.let { t -> _state.update { it.copy(team = t) } }
        guarded { mineEntries(api.getMySkills().data.toDomain()) }.getOrNull()
            ?.let { l -> _state.update { it.copy(levels = l) } }
    }

    fun open(view: LearningView) {
        _state.update { it.copy(view = view, study = null, openRow = null) }
        if (view == LearningView.HISTORY) viewModelScope.launch { loadHistory(reset = true) }
        if (view == LearningView.RANKING) pickRanking(_state.value.ranking?.nodeId)
        if (view == LearningView.STUDY) openStudy()
        if (view == LearningView.SAVED) viewModelScope.launch { loadSaved() }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }

    // ── Nauka ────────────────────────────────────────────────────────────────

    /** Od razu pierwsze nieprzeczytane pytanie; gdy wszystko przeczytane, od początku. [savedFrom] = same zapisane, od tego. */
    fun openStudy(savedFrom: String? = null) {
        _state.update { it.copy(study = StudyUi(savedOnly = savedFrom != null)) }
        viewModelScope.launch {
            val r = guarded { repository.study() }
            val data = r.getOrNull()?.let { all ->
                if (savedFrom == null) all else LearningStudyDto(all.entries.filter { it.social.saved })
            }
            val start = data?.entries
                ?.indexOfFirst { if (savedFrom == null) !it.read else it.itemId == savedFrom }?.coerceAtLeast(0) ?: 0
            updateStudy { it.copy(data = data, start = start, error = r.exceptionOrNull()?.message) }
            // Zdjęcia z góry, zaczynając od otwartego pytania: piwnica bez zasięgu nie zatrzyma nauki w połowie.
            val entries = data?.entries.orEmpty()
            for (e in entries.drop(start) + entries.take(start)) {
                if (_state.value.study == null) break
                (listOf(e.photo) + e.cards.map { it.photo }).filterNotNull().forEach { repository.photo(it) }
            }
        }
    }

    fun markRead(itemId: String) {
        val entries = _state.value.study?.data?.entries ?: return
        if (entries.none { it.itemId == itemId && !it.read }) return
        updateStudy { s ->
            s.copy(
                data = LearningStudyDto(entries.map { if (it.itemId == itemId) it.copy(read = true) else it }),
                result = null,
            )
        }
        viewModelScope.launch {
            guarded { repository.read(itemId) }.exceptionOrNull()?.let(::say)
            guarded { repository.flush() }
        }
    }

    /** Wynik nauki dopiero, gdy doszły wszystkie przeczytania. */
    suspend fun finishStudy() {
        while (_state.value.study != null) {
            val fresh = guarded { if (repository.flush()) repository.overview() else null }.getOrNull()
            if (fresh != null) return updateStudy { it.copy(result = fresh) }
            delay(5_000)
        }
    }

    private suspend fun loadSaved() {
        val r = guarded { repository.study() }
        _state.update { s ->
            s.copy(
                savedEntries = r.getOrNull()?.entries?.filter { it.social.saved } ?: s.savedEntries,
                savedError = r.exceptionOrNull()?.message,
            )
        }
    }

    // ── Ikony pod planszą ────────────────────────────────────────────────────

    private var marking = false

    /** [mark] = saved | helped | often. Ikona reaguje od razu, a po błędzie wraca. */
    fun toggleMark(entry: LearningStudyEntryDto, mark: String) {
        if (marking) return
        marking = true
        val before = entry.social
        val on = when (mark) {
            "saved" -> !before.saved
            "helped" -> !before.helped
            else -> !before.often
        }
        setSocial(entry.itemId) {
            when (mark) {
                "saved" -> it.copy(saved = on)
                "helped" -> it.copy(helped = on, helpedCount = it.helpedCount + if (on) 1 else -1)
                else -> it.copy(often = on)
            }
        }
        viewModelScope.launch {
            val r = guarded { repository.mark(entry.itemId, mark, on) }
            val fresh = r.getOrNull()
            setSocial(entry.itemId) { fresh ?: before }
            marking = false
            val note = when {
                fresh == null -> r.exceptionOrNull()?.message ?: "Nie udało się."
                mark == "often" -> fresh.oftenOn?.let { "Wróci ${dayText(it)}, potem coraz rzadziej" } ?: "Wraca w zwykłym terminie"
                mark == "saved" -> if (on) "Jest w Szkoleniu, w „Zapisane”" else "Usunięto z zapisanych"
                else -> null
            }
            if (note != null) _state.update { it.copy(message = note) }
        }
    }

    private fun setSocial(itemId: String, change: (LearningSocialDto) -> LearningSocialDto) = updateStudy { s ->
        s.copy(
            data = s.data?.let { d ->
                LearningStudyDto(d.entries.map { if (it.itemId == itemId) it.copy(social = change(it.social)) else it })
            },
        )
    }

    fun openTalk(itemId: String, kind: String = "comment") {
        _state.update { it.copy(talk = TalkUi(itemId, kind)) }
        loadTalk()
    }

    fun loadTalk() = talk { repository.comments(it) }

    fun closeTalk() = _state.update { it.copy(talk = null) }

    /** [onSent] dopiero po zapisaniu na serwerze, żeby po błędzie tekst i zdjęcia zostały w polu. */
    fun sendComment(id: String, kind: String, parentId: String?, text: String, photos: List<ByteArray>, onSent: () -> Unit) =
        talk(onSent) { repository.addComment(it, id, kind, parentId, text.trim(), photos) }

    fun removeComment(id: String) = talk { repository.removeComment(id) }

    fun closeComment(id: String, closed: Boolean) = talk { repository.closeComment(id, closed) }

    private fun talk(onDone: () -> Unit = {}, action: suspend (String) -> LearningCommentsDto) {
        val t = _state.value.talk ?: return
        if (t.busy) return
        _state.update { it.copy(talk = t.copy(busy = true, error = null)) }
        viewModelScope.launch {
            val r = guarded { action(t.itemId) }
            talkResult(t.itemId, r)
            if (r.isSuccess) onDone()
        }
    }

    private fun talkResult(itemId: String, r: Result<LearningCommentsDto>) {
        r.getOrNull()?.let { fresh -> setSocial(itemId) { it.copy(comments = fresh.count) } }
        _state.update { s ->
            // Okno mogło się w tym czasie zamknąć albo pokazać inne pytanie.
            if (s.talk?.itemId != itemId) s
            else s.copy(talk = s.talk.copy(busy = false, data = r.getOrNull() ?: s.talk.data, error = r.exceptionOrNull()?.message))
        }
    }

    /** Zdjęcie do komentarza, zmniejszone do 1600 px. */
    suspend fun shrink(bytes: ByteArray): ByteArray = withContext(Dispatchers.Default) { scaler.downscale(bytes, 1600) }

    suspend fun commentPhoto(name: String): File? = repository.commentPhoto(name)

    fun closeStudy(view: LearningView = if (_state.value.study?.savedOnly == true) LearningView.SAVED else LearningView.HOME) {
        open(view)
        viewModelScope.launch { load() }
    }

    private fun updateStudy(change: (StudyUi) -> StudyUi) = _state.update { s ->
        if (s.study != null) s.copy(study = change(s.study)) else s
    }

    // ── Ranking ──────────────────────────────────────────────────────────────

    fun pickRanking(nodeId: String?) {
        viewModelScope.launch { loadRanking(nodeId) }
    }

    private suspend fun loadRanking(nodeId: String?) {
        val r = guarded { repository.ranking(nodeId) }
        _state.update { it.copy(ranking = r.getOrNull() ?: it.ranking, rankingError = r.exceptionOrNull()?.message) }
    }

    // ── Test ─────────────────────────────────────────────────────────────────

    fun setText(value: String) = _state.update { it.copy(text = value.take(MAX_ANSWER)) }

    fun pick(optionId: String) = _state.update {
        val multi = it.question?.multi == true || it.question?.kind == "order"
        it.copy(
            choice = when {
                !multi -> listOf(optionId)
                optionId in it.choice -> it.choice - optionId
                else -> it.choice + optionId
            },
        )
    }

    /** Rozsypanka: przestawia ułożoną czynność na inne miejsce. */
    fun moveChoice(from: Int, to: Int) = _state.update {
        if (from !in it.choice.indices || to !in it.choice.indices) it
        else it.copy(choice = it.choice.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** Wysyła odpowiedź z ekranu; pusta albo [skip] = „Nie wiem". Potem [then], domyślnie następne pytanie. */
    fun send(skip: Boolean = false, then: (suspend (String) -> Unit) = ::nextTest) {
        stopListening()
        val s = _state.value
        // Po błędzie sieci odpowiedź jest już zatwierdzona i czeka na ponowienie.
        if (s.busy || s.test?.error != null) return
        val answer = answerOf(s, skip) ?: return
        sendTest(s.test?.id ?: return, answer, then)
    }

    private fun answerOf(s: UiState, skip: Boolean): LearningAnswerRequest? {
        val question = s.test?.step?.question ?: return null
        val mode = when {
            skip || !s.filled -> "skip"
            question.kind != "open" -> question.kind
            s.spoken -> "voice"
            else -> "text"
        }
        val text = if (mode == "text" || mode == "voice") s.text.trim() else ""
        val choice = if (mode == "choice" || mode == "order") s.choice else emptyList()
        return LearningAnswerRequest(question.entryId, UUID.randomUUID().toString(), mode, text, choice)
    }

    /** Zapisuje zaznaczoną odpowiedź i zatrzymuje test przed następnym pytaniem. */
    fun pauseTest() {
        if (_state.value.ready) send { showPause(Pause.USER) }
    }

    fun resumeTest() {
        if (_state.value.busy) return
        if (listener.inCall()) return _state.update { it.copy(message = "Najpierw zakończ połączenie.") }
        val id = _state.value.test?.id ?: return
        runTest { nextTest(id) }
    }

    /** Wyjście z ekranu bez wstrzymania: liczy się zaznaczona odpowiedź, a pytanie nie wraca. */
    fun setPresent(on: Boolean) {
        if (present.value == on) return
        present.value = on
        if (!on) {
            if (listener.callActive()) pauseForCall() else send()
            listener.entryId = null
            listener.stop()
        }
    }

    /** „Przerwij" w trakcie pytania: zaznaczona odpowiedź się zapisuje, resztę można dokończyć później. */
    fun quitTest() {
        val s = _state.value
        if (s.question == null || s.busy || s.test?.error != null) closeTest() else send { closeTest() }
    }

    /** Odebrane połączenie: pytanie wraca do puli, ale tylko raz. Za drugim razem liczy się zaznaczona odpowiedź. */
    private fun pauseForCall() {
        stopListening()
        val s = _state.value
        val test = s.test ?: return
        if (s.busy || test.error != null) return
        val answer = answerOf(s, skip = false) ?: return
        testClock?.cancel()
        listener.entryId = null
        runTest {
            if (!repository.pauseForCall(test.id, answer.entryId)) submit(test.id, answer)
            showPause(Pause.CALL)
        }
    }

    private fun showPause(why: Pause) {
        testClock?.cancel()
        listener.entryId = null
        listener.stop()
        _state.update {
            it.copy(
                test = it.test?.copy(step = it.test.step?.copy(question = null), left = null, paused = why),
                text = "",
                choice = emptyList(),
                spoken = false,
            )
        }
    }

    // ── Nasłuch ──────────────────────────────────────────────────────────────

    private suspend fun check(entryId: String, wav: ByteArray) {
        val testId = _state.value.test?.id ?: return
        val mine = ++newestClip
        val heard = hearing.withLock {
            if (mine != newestClip) return
            // Bez sieci nasłuch nikogo nie karze.
            guarded { repository.listen(testId, entryId, wav) }.getOrNull()
        } ?: return
        val test = _state.value.test
        if (test?.id != testId || heard.alarms <= (test.seenAlarms ?: 0)) return
        // To pytanie serwer już oblał; następne otworzy się po potwierdzeniu.
        val over = heard.stopped || test.step?.question?.entryId == entryId
        if (over) {
            stopListening()
            testClock?.cancel()
            listener.entryId = null
        }
        _state.update {
            it.copy(
                test = it.test?.copy(
                    alarm = Alarm(heard.alarms, heard.stopped),
                    seenAlarms = heard.alarms,
                    step = if (over) it.test.step?.copy(question = null) else it.test.step,
                ),
            )
        }
    }

    fun closeAlarm() {
        _state.update { it.copy(test = it.test?.copy(alarm = null)) }
        val s = _state.value
        val test = s.test ?: return
        if (!s.busy && test.step?.question == null && test.paused == null) runTest { nextTest(test.id) }
    }

    /** [extra] = tylko pytania dodane po ostatnim teście. */
    fun startTest(nodeId: String, extra: Boolean = false) {
        if (_state.value.busy) return
        testKey = UUID.randomUUID().toString()
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = guarded { repository.startTest(nodeId, extra) }
            val id = r.getOrNull()
            _state.update {
                it.copy(busy = false, test = id?.let { i -> TestUi(i, nodeId) } ?: it.test, error = r.exceptionOrNull()?.message)
            }
            if (id != null) runTest { nextTest(id) }
        }
    }

    /** Wynik i odpowiedzi z ukończonego testu. */
    fun openResults(testId: String, nodeId: String) {
        if (_state.value.busy) return
        testKey = UUID.randomUUID().toString()
        _state.update { it.copy(error = null, test = TestUi(testId, nodeId, viewing = true)) }
        runTest { nextTest(testId) }
    }

    fun loadResults() {
        val id = _state.value.test?.id ?: return
        viewModelScope.launch {
            val r = guarded { repository.results(id) }
            _state.update { s ->
                if (s.test?.id != id) s
                else s.copy(test = s.test.copy(results = r.getOrNull() ?: s.test.results, resultsError = r.exceptionOrNull()?.message))
            }
        }
    }

    fun retryTest() {
        testRetry?.let(::runTest)
    }

    fun closeTest(view: LearningView = if (_state.value.view == LearningView.HISTORY) LearningView.HISTORY else LearningView.TEST) {
        stopListening()
        testClock?.cancel()
        listener.entryId = null
        listener.stop()
        testRetry = null
        _state.update { it.copy(test = null, busy = false, text = "", choice = emptyList(), spoken = false) }
        open(view)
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

    private fun sendTest(id: String, answer: LearningAnswerRequest, then: suspend (String) -> Unit) = runTest {
        testClock?.cancel()
        listener.entryId = null
        submit(id, answer)
        then(id)
    }

    private suspend fun submit(id: String, answer: LearningAnswerRequest) {
        try {
            repository.answerTest(id, answer)
        } catch (_: LearningRejectedException) {
            // Pytanie wycofane w trakcie testu: idziemy dalej.
        }
    }

    private suspend fun nextTest(id: String) {
        val viewing = _state.value.test?.viewing == true
        val done = _state.value.test?.step?.finished == true
        if (!viewing && !done) {
            // Pytanie otwiera się dopiero, gdy pracownik patrzy na test.
            present.first { it }
            if (listener.inCall()) return showPause(Pause.CALL)
            if (!listener.start()) {
                throw LearningRejectedException("Test wymaga mikrofonu. Zezwól na niego w ustawieniach telefonu albo zamknij aplikację, która go używa.")
            }
        }
        val step = repository.nextTest(id, testKey, listening = !viewing)
        val before = _state.value.test
        if (before?.id != id) return listener.stop()
        // Wynik nasłuchu mógł przyjść po zmianie pytania albo po zerwaniu sieci.
        val late = before.seenAlarms != null && step.alarms > before.seenAlarms && !step.finished
        listener.entryId = step.question?.entryId
        if (step.finished) listener.stop()
        testClock?.cancel()
        _state.update {
            it.copy(
                test = (it.test ?: before).copy(
                    step = step,
                    left = step.question?.leftSec,
                    paused = null,
                    alarm = if (late) Alarm(step.alarms, step.stopped) else it.test?.alarm,
                    seenAlarms = maxOf(before.seenAlarms ?: 0, step.alarms),
                ),
                text = "",
                choice = emptyList(),
                spoken = false,
            )
        }
        val old = before.step
        val changed = old?.waiting != step.waiting || old.reviewing != step.reviewing || old.correct != step.correct
        if (step.finished && (changed || before.results == null)) loadResults()
        val question = step.question
        testClock = when {
            question != null -> viewModelScope.launch { countDown(question.leftSec) }
            step.finished && step.passed == null && step.waiting > 0 -> viewModelScope.launch {
                delay(4_000)
                // Ostatnie odpowiedzi ocenia jeszcze AI. Osobna korutyna, bo [nextTest] kasuje ten zegar.
                viewModelScope.launch { awaitTestGrade(id) }
            }
            else -> null
        }
        // Wyjście w chwili, gdy pytanie było jeszcze w drodze.
        if (question != null && !present.value) viewModelScope.launch { send() }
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
            // Połączenie odebrane z dymka, bez wychodzenia z testu.
            if (listener.inCall() && !_state.value.busy) return pauseForCall()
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
        speech.onError = { m ->
            _state.update { it.copy(listening = false, message = m) }
            listenAgain()
        }
        speech.onDone = {
            _state.update { it.copy(listening = false) }
            listenAgain()
        }
        // Mikrofon obsłuży naraz tylko dyktowanie albo nasłuch.
        listener.entryId = null
        listener.stop()
        _state.update { it.copy(listening = true) }
        speech.start(continuous = true)
    }

    fun stopListening() {
        if (!_state.value.listening) return
        speech.stop()
        _state.update { it.copy(listening = false) }
        listenAgain()
    }

    /** Po dyktowaniu nasłuch wraca do pytania na ekranie. */
    private fun listenAgain() {
        val entryId = _state.value.test?.step?.question?.entryId ?: return
        if (present.value && listener.start()) listener.entryId = entryId
    }

    override fun onCleared() {
        listener.onClip = null
        listener.stop()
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
                        history = s.history?.map { h -> if (h.answer.id == fresh.id) h.copy(answer = fresh) else h },
                        test = s.test?.copy(
                            results = s.test.results?.map { x -> if (x.answer.id == fresh.id) x.copy(answer = fresh) else x },
                        ),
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
        val finished = if (reset) guarded { repository.finishedTests() } else null
        _state.update { s ->
            val page = r.getOrNull()
            s.copy(
                historyBusy = false,
                refreshing = false,
                finished = finished?.getOrNull() ?: s.finished,
                history = when {
                    page == null -> s.history
                    reset -> page
                    else -> (s.history.orEmpty() + page).distinctBy { it.id }
                },
                historyMore = page?.let { it.size >= HISTORY_PAGE } ?: s.historyMore,
                message = (r.exceptionOrNull() ?: finished?.exceptionOrNull())?.message ?: s.message,
            )
        }
    }

    // ── Zespół ───────────────────────────────────────────────────────

    fun assign(userIds: List<String>, nodeId: String, dueDate: String?, onDone: () -> Unit) =
        team("Przypisano szkolenie.", onDone) { repository.assign(userIds, nodeId, dueDate) }

    fun unassign(id: String) = team("Odpięto szkolenie.", {}) { repository.unassign(id) }

    fun orderTest(id: String, dueDate: String?) = team("Zlecono ponowny test.", {}) { repository.orderTest(id, dueDate) }

    fun cancelTest(id: String) = team("Cofnięto zlecenie testu.", {}) { repository.cancelTest(id) }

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

    private companion object {
        const val HISTORY_PAGE = 30
    }
}
