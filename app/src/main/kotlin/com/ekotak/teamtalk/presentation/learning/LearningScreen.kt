package com.ekotak.teamtalk.presentation.learning

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ekotak.teamtalk.data.remote.dto.LearningHistoryRowDto
import com.ekotak.teamtalk.data.remote.dto.LearningProgressDto
import com.ekotak.teamtalk.data.remote.dto.LearningTodayDto
import com.ekotak.teamtalk.presentation.components.AppTopBar
import com.ekotak.teamtalk.presentation.crm.formatDateTime
import com.ekotak.teamtalk.presentation.theme.Orange600
import com.ekotak.teamtalk.presentation.theme.Red600

/** NAUKA: Dziś, Historia, Działy zespołu (przełożony i zarząd) i „Moje poziomy". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearningScreen(onNavigateBack: () -> Unit, viewModel: LearningViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }
    // Mikrofon nie słucha, gdy ekranu nie widać.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.stopListening() }
    BackHandler(enabled = state.batch != null) { viewModel.closeBatch() }
    BackHandler(enabled = state.openHistory != null) { viewModel.openRow(null) }
    // Poza listą, żeby powrót z odpowiedzi trafił w to samo miejsce historii.
    val list = rememberLazyListState()

    Scaffold(
        topBar = { AppTopBar(title = "Nauka", onNavigateBack = onNavigateBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                state.test != null -> TestContent(state, viewModel)
                state.batch != null -> BatchContent(state, viewModel)
                state.openHistory != null -> state.openHistory?.let { HistoryAnswer(it, viewModel) }
                else -> PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = viewModel::refresh) {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        state = list,
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item {
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                state.tabs.forEach { t ->
                                    FilterChip(state.tab == t, onClick = { viewModel.setTab(t) }, label = { Text(t.label) })
                                }
                            }
                        }
                        state.error?.let { item { Note(it, Red600) } }
                        if (state.queue.isNotEmpty()) {
                            item {
                                val n = state.queue.size
                                Note(
                                    "$n ${plural(n, "odpowiedź czeka", "odpowiedzi czekają", "odpowiedzi czeka")} na wysłanie. " +
                                        "${if (n == 1) "Wyśle się sama" else "Wyślą się same"}, gdy wróci internet.",
                                    Orange600,
                                )
                            }
                        }
                        when (state.tab) {
                            LearningTab.TODAY -> state.today?.let { t -> todayItems(t, state.busy, viewModel::start, viewModel::startTest) }
                            LearningTab.HISTORY -> historyItems(state, viewModel)
                            LearningTab.TEAM -> state.team?.let { item { TeamTab(it, state.busy, viewModel) } }
                            LearningTab.LEVELS -> skillLevelItems(this, state.levels)
                        }
                    }
                }
            }
        }
    }
}

private fun questions(n: Int) = "$n ${plural(n, "pytanie", "pytania", "pytań")}"

@Composable
private fun TestCard(a: LearningProgressDto, busy: Boolean, onStart: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    val open = a.test.status == "open"
    val title = if (open) "Dokończ test" else if (a.test.status == "retest") "Możesz ponowić test" else "Zacznij od testu"
    LearningCard {
        Lead("$title: ${a.nodeName}")
        Muted(
            if (open) {
                "Zostało ${questions(a.test.total - a.test.answered)}."
            } else {
                "Test ma ${questions(a.total)}. Zdaje się od 90% poprawnych."
            },
        )
        if (sure) {
            Note(
                "Każde pytanie ma limit czasu. Test możesz przerwać i dokończyć później, ale pytanie otwarte w chwili " +
                    "wyjścia liczy się jako błędne. Wynik zobaczysz na końcu.",
                Orange600,
            )
        }
        Button(onClick = { if (sure) onStart() else sure = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "Otwieram…" else if (sure) "Pokaż pierwsze pytanie" else if (open) "Dokończ test" else "Zacznij test")
        }
    }
}

@Composable
private fun Counters(t: LearningTodayDto) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    listOf("Dni z rzędu" to t.streak, "Zaległe" to t.overdue, "Nowe" to t.fresh).forEach { (label, value) ->
        Column(Modifier.weight(1f)) {
            LearningCard {
                Column {
                    Text("$value", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun LazyListScope.todayItems(
    t: LearningTodayDto,
    busy: Boolean,
    onStart: () -> Unit,
    onTest: (nodeId: String) -> Unit,
) {
    if (t.assignments.isEmpty()) {
        item {
            LearningCard {
                Lead("Nie masz jeszcze przypisanego działu")
                Muted("Dział przypisuje przełożony albo zarząd. Potem pojawi się tu test, a po nim codzienne paczki pytań.")
            }
        }
        return
    }
    val open = t.openBatch
    val nothing = open == null && t.nextSize == 0
    val early = nothing && t.earlySize > 0
    val left = open?.let { it.total - it.answered } ?: t.nextSize
    items(t.assignments.filter { it.total > 0 && it.test.status in listOf("todo", "open", "retest") }, key = { "test-${it.id}" }) {
        TestCard(it, busy) { onTest(it.nodeId) }
    }
    // Bez ukończonego testu nie ma jeszcze czego się uczyć.
    if (!nothing || early || t.assignments.any { it.seen > 0 && it.test.status != "open" }) {
        item {
            LearningCard {
                Lead(
                    when {
                        open != null -> "Dokończ paczkę: zostało ${questions(left)}"
                        nothing -> "Na dziś wszystko"
                        t.workday && !t.onLeave && t.doneToday == 0 -> "Paczka na dziś: ${questions(left)}"
                        else -> "Dodatkowa paczka: ${questions(left)}"
                    },
                )
                Muted(
                    when {
                        early -> "Możesz powtórzyć pytania przed terminem. Dobra odpowiedź nie zmieni terminu, " +
                            "zła przywróci pytanie do nauki."
                        nothing -> "Kolejne powtórki pojawią się w swoim terminie."
                        t.onLeave -> "Masz urlop. Nauka jest dziś dobrowolna."
                        !t.workday -> "Dzień wolny. Nauka jest dziś dobrowolna."
                        t.doneToday > 0 && open == null -> "Dzisiejsza paczka zrobiona. Następna jest dobrowolna. " +
                            "W najbliższych 7 dniach ${plural(t.nextWeek, "wróci", "wrócą", "wróci")} ${questions(t.nextWeek)}."
                        else -> "Około $left ${plural(left, "minuta", "minuty", "minut")}. " +
                            "Najpierw wszystkie pytania, potem wszystkie odpowiedzi."
                    },
                )
                if (early) {
                    OutlinedButton(onClick = onStart, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(if (busy) "Otwieram…" else "Powtórz ${questions(t.earlySize)}")
                    }
                } else if (!nothing) {
                    Button(onClick = onStart, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(if (busy) "Otwieram…" else if (open != null) "Dokończ" else "Start")
                    }
                }
            }
        }
        item { Counters(t) }
    }
    item { Text("Moje działy", style = MaterialTheme.typography.titleMedium) }
    items(t.assignments, key = { it.id }) { ProgressRow(it, t.day) }
}

@Composable
private fun HistoryAnswer(r: LearningHistoryRowDto, viewModel: LearningViewModel) = Column(Modifier.fillMaxSize().imePadding()) {
    TextButton(onClick = { viewModel.openRow(null) }, modifier = Modifier.padding(horizontal = 16.dp)) { Text("Wróć do historii") }
    AnswerReel(
        question = r,
        nodeName = r.nodeName,
        answer = r.answer,
        review = r.review,
        viewModel = viewModel,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
        retired = r.retired,
    )
}

private fun LazyListScope.historyItems(state: LearningViewModel.UiState, viewModel: LearningViewModel) {
    val rows = state.history
    if (rows == null) {
        item { Muted(if (state.historyBusy) "Wczytuję historię…" else "Historia wymaga połączenia z internetem.") }
        return
    }
    if (rows.isEmpty()) item { Muted("Nie ma jeszcze żadnych odpowiedzi z ukończonych testów i paczek.") }
    items(rows, key = { it.id }) { r ->
        Box(Modifier.fillMaxWidth().clickable { viewModel.openRow(r.id) }) {
            LearningCard {
                Text(r.prompt, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Muted(listOfNotNull(r.nodeName, formatDateTime(r.at)).joinToString(", "), Modifier.weight(1f))
                    Verdict(r.answer)
                }
            }
        }
    }
    if (state.historyMore) {
        item {
            OutlinedButton(onClick = viewModel::moreHistory, enabled = !state.historyBusy) {
                Text(if (state.historyBusy) "Wczytuję…" else "Pokaż starsze")
            }
        }
    }
}
