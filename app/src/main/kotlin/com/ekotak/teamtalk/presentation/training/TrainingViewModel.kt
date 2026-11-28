package com.ekotak.teamtalk.presentation.training

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ekotak.teamtalk.domain.model.AssignmentStatus
import com.ekotak.teamtalk.domain.model.MySkillEntry
import com.ekotak.teamtalk.domain.model.TrainingAssignment
import com.ekotak.teamtalk.domain.model.TrainingFolder
import com.ekotak.teamtalk.domain.model.TrainingRanking
import com.ekotak.teamtalk.domain.model.mineEntries
import com.ekotak.teamtalk.domain.repository.TrainingRepository
import com.ekotak.teamtalk.presentation.crm.crmErrorMessage
import com.ekotak.teamtalk.presentation.crm.parseIsoMillis
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** Zakładki ekranu: Moje szkolenia (foldery) | Ranking | Poziomy. */
enum class TrainingTab { LESSONS, RANKING, LEVELS }

/**
 * Szkolenia v2 (decyzje 2026-11-28): lekcje w folderach drzewa Bazy wiedzy
 * (instalacja → kategoria → lekcja), ranking per folder, wersje lekcji.
 * Moduł dalej wyłącznie online — wyjątkiem jest film pobrany na Wi-Fi.
 */
@HiltViewModel
class TrainingViewModel @Inject constructor(
    private val repository: TrainingRepository,
) : ViewModel() {

    data class Row(
        val assignment: TrainingAssignment,
        val expired: Boolean,
        val overdue: Boolean,
    ) {
        val statusLabel: String = when {
            assignment.newVersion -> "v${assignment.version}"
            expired -> "Do odnowienia"
            overdue -> "Po terminie"
            assignment.status != AssignmentStatus.PASSED && assignment.videoPositionSec > 0 &&
                !assignment.videoCompleted -> "wznów"
            assignment.status == AssignmentStatus.FAILED -> "niezaliczone"
            else -> assignment.status.label
        }
    }

    data class UiState(
        val isLoading: Boolean = true,
        val isRefreshing: Boolean = false,
        val tab: TrainingTab = TrainingTab.LESSONS,
        val rows: List<Row> = emptyList(),
        val folders: List<TrainingFolder> = emptyList(),
        /** Otwarty folder na liście (`null` = korzeń). */
        val folderId: String? = null,
        val rankPosition: Int? = null,
        val rankOf: Int = 0,
        val rankingFolderId: String? = null,
        val ranking: TrainingRanking? = null,
        val rankingLoading: Boolean = false,
        val levels: List<MySkillEntry> = emptyList(),
        val error: String? = null,
        val message: String? = null,
    ) {
        private val folderIds get() = folders.map { it.id }.toSet()

        /** Podfoldery otwartego folderu. */
        val childFolders: List<TrainingFolder>
            get() = folders.filter { it.parentId == folderId }

        /** Lekcje otwartego folderu (w korzeniu — te bez folderu). */
        val folderRows: List<Row>
            get() = rows.filter { r ->
                val f = r.assignment.folderId
                if (folderId == null) f == null || f !in folderIds else f == folderId
            }

        val path: List<TrainingFolder>
            get() {
                val byId = folders.associateBy { it.id }
                val out = ArrayList<TrainingFolder>()
                var cur = folderId?.let { byId[it] }
                while (cur != null) {
                    out.add(0, cur)
                    cur = cur.parentId?.let { byId[it] }
                }
                return out
            }

        val todoCount: Int get() = rows.count { it.assignment.status != AssignmentStatus.PASSED || it.expired }
        val newVersionCount: Int get() = rows.count { it.assignment.newVersion }
        val gapCount: Int get() = levels.count { it.missing.isNotEmpty() }
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var rankingJob: Job? = null

    init {
        load(initial = true)
    }

    fun refresh() = load(initial = false)

    fun setTab(tab: TrainingTab) {
        _state.update { it.copy(tab = tab) }
        if (tab == TrainingTab.RANKING && _state.value.ranking == null) loadRanking(_state.value.rankingFolderId)
    }

    fun openFolder(id: String?) = _state.update { it.copy(folderId = id) }

    /** Wstecz w folderach: do rodzica; `false` = już w korzeniu. */
    fun folderUp(): Boolean {
        val cur = _state.value.folderId ?: return false
        val parent = _state.value.folders.firstOrNull { it.id == cur }?.parentId
        _state.update { it.copy(folderId = parent) }
        return true
    }

    fun selectRankingFolder(id: String?) {
        _state.update { it.copy(rankingFolderId = id) }
        loadRanking(id)
    }

    fun clearMessage() = _state.update { it.copy(message = null) }

    fun openCertificate(lessonId: String, cacheDir: File, onReady: (File) -> Unit) {
        viewModelScope.launch {
            try {
                val dir = File(cacheDir, "certificates").apply { mkdirs() }
                val target = File(dir, "$lessonId.pdf")
                repository.downloadCertificate(lessonId, target)
                onReady(target)
            } catch (e: Exception) {
                _state.update { it.copy(message = crmErrorMessage(e, "Nie udało się pobrać certyfikatu")) }
            }
        }
    }

    private fun loadRanking(folderId: String?) {
        rankingJob?.cancel()
        rankingJob = viewModelScope.launch {
            _state.update { it.copy(rankingLoading = true) }
            val r = runCatching { repository.getRanking(folderId) }
            _state.update {
                it.copy(
                    rankingLoading = false,
                    ranking = r.getOrNull() ?: it.ranking,
                    message = r.exceptionOrNull()?.let { e -> crmErrorMessage(e, "Nie udało się pobrać rankingu") },
                )
            }
        }
    }

    private fun load(initial: Boolean) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = initial && it.rows.isEmpty(), isRefreshing = !initial, error = null) }
            val tree = runCatching { repository.getTree() }
            val skills = runCatching { repository.getMySkills() }
            val now = System.currentTimeMillis()
            _state.update { prev ->
                val t = tree.getOrNull()
                prev.copy(
                    isLoading = false,
                    isRefreshing = false,
                    rows = t?.lessons?.let { sortRows(it, now) } ?: prev.rows,
                    folders = t?.folders ?: prev.folders,
                    rankPosition = t?.rankPosition ?: prev.rankPosition,
                    rankOf = t?.rankOf ?: prev.rankOf,
                    folderId = prev.folderId?.takeIf { id -> t == null || t.folders.any { it.id == id } },
                    levels = skills.getOrNull()?.let(::mineEntries) ?: prev.levels,
                    error = tree.exceptionOrNull()?.let { crmErrorMessage(it, "Nie udało się pobrać szkoleń") }
                        ?: skills.exceptionOrNull()?.let { crmErrorMessage(it, "Nie udało się pobrać poziomów") },
                )
            }
            if (_state.value.tab == TrainingTab.RANKING) loadRanking(_state.value.rankingFolderId)
        }
    }

    /** Kolejność: nowa wersja / do poprawy → do zrobienia → w toku → zaliczone. */
    private fun sortRows(items: List<TrainingAssignment>, now: Long): List<Row> {
        val order = mapOf(
            AssignmentStatus.FAILED to 0,
            AssignmentStatus.ASSIGNED to 1,
            AssignmentStatus.IN_PROGRESS to 2,
            AssignmentStatus.PASSED to 3,
        )
        return items
            .map { a ->
                val expired = a.status == AssignmentStatus.PASSED &&
                    (parseIsoMillis(a.expiresAt)?.let { it < now } ?: false)
                val overdue = a.status != AssignmentStatus.PASSED &&
                    (parseIsoMillis(a.dueDate)?.let { it < now } ?: false)
                Row(assignment = a, expired = expired, overdue = overdue)
            }
            .sortedWith(
                compareBy<Row> { if (it.assignment.newVersion || it.expired) 0 else 1 }
                    .thenByDescending { it.overdue }
                    .thenBy { order[it.assignment.status] ?: 9 }
                    .thenBy { parseIsoMillis(it.assignment.dueDate) ?: Long.MAX_VALUE },
            )
    }
}
