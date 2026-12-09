package com.ekotak.teamtalk.presentation.installations

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.ekotak.teamtalk.data.ble.LeakTestRecorder
import com.ekotak.teamtalk.data.ble.Ut336pClient
import com.ekotak.teamtalk.domain.model.ProtocolKind
import com.ekotak.teamtalk.domain.model.ProtocolQuestion
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/**
 * Karta „Próba z UT336P” w protokole montażu. Cienka nakładka: połączenie
 * trzyma [Ut336pClient], próbę — [LeakTestRecorder]; oba przeżywają wyjście
 * z ekranu, więc po powrocie karta pokazuje próbę tam, gdzie ją zostawiono.
 */
@HiltViewModel
class LeakTestViewModel @Inject constructor(
    private val meter: Ut336pClient,
    private val recorder: LeakTestRecorder,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    val installationId: String = checkNotNull(savedStateHandle["jobId"])

    val meterState: StateFlow<Ut336pClient.State> = meter.state
    val testState: StateFlow<LeakTestRecorder.State> = recorder.state

    fun hasPermissions() = meter.hasPermissions()
    fun connect() = meter.connect()
    fun disconnect() = meter.disconnect()
    fun start(target: String? = null, startPhotoId: String? = null) = recorder.start(installationId, target, startPhotoId)
    fun cancel() = recorder.cancel()
    fun reset() = recorder.reset()
}

/**
 * Trzy pytania próby szczelności w protokole podłogówki. Szukamy po id ze
 * schematu (`ufh-proba-*`), a gdy węzeł katalogu ma pytania przepisane
 * ręcznie — po treści, żeby karta nie znikła po zmianie id w panelu.
 */
data class LeakTestQuestions(
    val pressure: ProtocolQuestion,
    val duration: ProtocolQuestion?,
    val result: ProtocolQuestion?,
) {
    companion object {
        fun find(questions: List<ProtocolQuestion>): LeakTestQuestions? {
            fun leak(q: ProtocolQuestion) = q.label.contains("szczeln", ignoreCase = true)
            val pressure = questions.firstOrNull { it.id == "ufh-proba-cisnienie" }
                ?: questions.firstOrNull {
                    leak(it) && it.kind == ProtocolKind.NUMBER && it.unit.equals("bar", ignoreCase = true)
                }
                ?: return null
            val duration = questions.firstOrNull { it.id == "ufh-proba-czas" }
                ?: questions.firstOrNull {
                    leak(it) && it.kind == ProtocolKind.NUMBER && it.label.contains("czas", ignoreCase = true)
                }
            val result = questions.firstOrNull { it.id == "ufh-proba-wynik" }
                ?: questions.firstOrNull {
                    it.kind == ProtocolKind.CHECK && it.label.contains("szczeln", ignoreCase = true)
                }
            return LeakTestQuestions(pressure, duration, result)
        }
    }
}
