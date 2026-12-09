package com.ekotak.teamtalk.data.ble

import android.content.Context
import com.ekotak.teamtalk.domain.montaz.LeakTest
import com.ekotak.teamtalk.service.LeakTestService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Próba szczelności w toku. Żyje w singletonie, a nie w ViewModelu, bo 40 minut
 * to dość, żeby montażysta wyszedł z ekranu, zgasił telefon albo odebrał
 * telefon — próba ma biec dalej ([LeakTestService] trzyma proces przy życiu).
 *
 * Jedna próba naraz na telefon: jeden miernik, jedna instalacja.
 */
@Singleton
class LeakTestRecorder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val meter: Ut336pClient,
) {
    enum class Phase { IDLE, RUNNING, DONE }

    data class State(
        val phase: Phase = Phase.IDLE,
        /** Montaż, dla którego trwa próba — protokół innego montażu jej nie przejmie. */
        val installationId: String? = null,
        val startedAt: Long = 0L,
        val elapsedMs: Long = 0L,
        val samples: List<LeakTest.Sample> = emptyList(),
        val verdict: LeakTest.Verdict? = null,
        val meterAddress: String? = null,
        /** Próba przerwana ręcznie — zapisuje się jako niezaliczona (protokół etapowy). */
        val cancelled: Boolean = false,
        /** Id próby w historii punktu (`attemptId` w `item.measure`). */
        val attemptId: String = "",
        /** Punkt protokołu etapowego; null — stary protokół montażu. */
        val target: String? = null,
        /** Zdjęcie manometru zrobione przed startem (id pliku w kolejce protokołu). */
        val startPhotoId: String? = null,
        /** Nieudana/przerwana próba już trafiła do historii punktu. */
        val saved: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var collectJob: Job? = null
    private var tickJob: Job? = null

    fun start(installationId: String, target: String? = null, startPhotoId: String? = null) {
        if (_state.value.phase == Phase.RUNNING) return
        val now = System.currentTimeMillis()
        _state.value = State(
            phase = Phase.RUNNING,
            installationId = installationId,
            startedAt = now,
            meterAddress = meter.state.value.address,
            attemptId = java.util.UUID.randomUUID().toString(),
            target = target,
            startPhotoId = startPhotoId,
        )
        // Pierwsza próbka od razu z bieżącego odczytu — start „na 5,02 bar” ma
        // się zgadzać z tym, co montażysta widział, klikając.
        meter.state.value.reading?.let { addSample(it.bar, it.tempC) }

        collectJob = scope.launch {
            meter.readings.collect { addSample(it.bar, it.tempC) }
        }
        tickJob = scope.launch {
            while (isActive) {
                delay(TICK_MS)
                if (!refresh()) break
            }
        }
        LeakTestService.start(context)
    }

    /** Przerywa próbę bez wyniku. */
    fun cancel() {
        if (_state.value.phase != Phase.RUNNING) return
        stopJobs()
        _state.update { it.copy(phase = Phase.DONE, cancelled = true) }
    }

    /** Nieudana próba zapisana w historii punktu — drugi zapis jej nie zdubluje. */
    fun markSaved(attemptId: String) {
        _state.update { if (it.attemptId == attemptId) it.copy(saved = true) else it }
    }

    /** Wynik trafił do protokołu (albo montażysta go odrzucił) — wracamy do zera. */
    fun reset() {
        if (_state.value.phase == Phase.RUNNING) return
        _state.value = State()
    }

    private fun addSample(bar: Double, tempC: Double?) {
        _state.update { s ->
            if (s.phase != Phase.RUNNING) return@update s
            val at = System.currentTimeMillis() - s.startedAt
            val last = s.samples.lastOrNull()
            // Miernik nadaje kilka razy na sekundę; do oceny i wykresu wystarczy
            // jedna próbka na [SAMPLE_MS] — 40 minut to wtedy ~2400 punktów.
            if (last != null && at - last.atMs < SAMPLE_MS) return@update s
            s.copy(samples = s.samples + LeakTest.Sample(at, bar, tempC))
        }
    }

    /** Przelicza wynik; `false`, gdy próba się rozstrzygnęła. */
    private fun refresh(): Boolean {
        val s = _state.value
        if (s.phase != Phase.RUNNING) return false
        val elapsed = (System.currentTimeMillis() - s.startedAt).coerceAtMost(LeakTest.DURATION_MS)
        val verdict = LeakTest.evaluate(s.samples, elapsed)
        if (verdict.finished) {
            stopJobs()
            _state.update { it.copy(phase = Phase.DONE, elapsedMs = elapsed, verdict = verdict) }
            return false
        }
        _state.update { it.copy(elapsedMs = elapsed, verdict = verdict) }
        return true
    }

    private fun stopJobs() {
        collectJob?.cancel()
        collectJob = null
        tickJob?.cancel()
        tickJob = null
    }

    companion object {
        private const val TICK_MS = 1_000L
        private const val SAMPLE_MS = 1_000L
    }
}
