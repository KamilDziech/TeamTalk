package com.ekotak.teamtalk.presentation.protocol

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ekotak.teamtalk.data.protocol.ProtocolRepository
import com.ekotak.teamtalk.data.remote.dto.SpJobRowDto
import com.ekotak.teamtalk.data.remote.dto.StageProtocolDto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Kafelek „Protokół": montaże z dzisiaj (decyzje usera 2026-11-27) — montaż
 * wielodniowy każdego dnia, kilka niezakończonych przewija się w pionie jak
 * rolki. Dla każdego dociągamy protokół (postęp, pary instalacja × etap).
 */
@HiltViewModel
class ProtocolTodayViewModel @Inject constructor(
    private val repo: ProtocolRepository,
) : ViewModel() {

    data class Card(val job: SpJobRowDto, val protocol: StageProtocolDto?)

    private val _cards = MutableStateFlow<List<Card>?>(null)
    val cards: StateFlow<List<Card>?> = _cards.asStateFlow()
    val pending: StateFlow<Int> = repo.pending

    init {
        refresh()
    }

    fun refresh() = viewModelScope.launch {
        val jobs = repo.today()
        _cards.value = jobs.map { Card(it, repo.observe(it.id).value) }
        for (job in jobs) {
            repo.load(job.id)
            _cards.value = _cards.value?.map { c ->
                if (c.job.id == job.id) c.copy(protocol = repo.observe(job.id).value) else c
            }
        }
    }
}
