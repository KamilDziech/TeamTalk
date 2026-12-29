package com.ekotak.teamtalk.presentation.learning

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AssignmentTurnedIn
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ekotak.teamtalk.data.learning.LearningRepository
import com.ekotak.teamtalk.data.remote.dto.LearningFinishedTestDto
import com.ekotak.teamtalk.data.remote.dto.LearningHistoryRowDto
import com.ekotak.teamtalk.data.remote.dto.LearningOverviewDto
import com.ekotak.teamtalk.data.remote.dto.LearningPermitDto
import com.ekotak.teamtalk.data.remote.dto.LearningRankRowDto
import com.ekotak.teamtalk.data.remote.dto.LearningRankingDto
import com.ekotak.teamtalk.data.remote.dto.LearningTrainingDto
import com.ekotak.teamtalk.presentation.components.AppTopBar
import com.ekotak.teamtalk.presentation.crm.formatDateTime
import com.ekotak.teamtalk.presentation.theme.Green600
import com.ekotak.teamtalk.presentation.theme.Orange600
import com.ekotak.teamtalk.presentation.theme.Red600

/** Tyle pytań ma moduł nauki (jak `MODULE_SIZE` w API). */
const val MODULE_SIZE = 20

/** Od ilu procent test jest zdany (jak `TEST_PASS_RATIO` w API). */
const val PASS_PERCENT = 80

fun questions(n: Int) = "$n ${plural(n, "pytanie", "pytania", "pytań")}"

private val ACTIVE = setOf("todo", "open", "retest", "repeat")
private fun canTest(t: LearningTrainingDto) = t.total > 0 && t.test.status in ACTIVE

/** SZKOLENIE: Test, Nauka i Ranking, a pod nimi uprawnienia, historia, poziomy i zespół. */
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
    BackHandler(enabled = state.view != LearningView.HOME) { viewModel.open(LearningView.HOME) }
    BackHandler(enabled = state.openHistory != null) { viewModel.openRow(null) }
    // Poza listą, żeby powrót z odpowiedzi trafił w to samo miejsce historii.
    val list = rememberLazyListState()
    LaunchedEffect(state.view) { list.scrollToItem(0) }

    Accent(state.view) {
        Scaffold(
            topBar = { AppTopBar(title = "Szkolenie", onNavigateBack = onNavigateBack) },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                val study = state.study
                when {
                    state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                    state.test != null -> TestContent(state, viewModel)
                    study != null -> StudyContent(study, state.waiting, viewModel)
                    state.openHistory != null -> state.openHistory?.let { HistoryAnswer(it, viewModel) }
                    else -> PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = viewModel::refresh) {
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            state = list,
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item {
                                Text(
                                    state.view.title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            state.error?.let { item { Note(it, Red600) } }
                            if (state.waiting > 0) {
                                item {
                                    Note(
                                        "Nauka czeka na zapisanie: ${questions(state.waiting)}. Wyśle się sama, gdy wróci internet.",
                                        Orange600,
                                    )
                                }
                            }
                            val data = state.overview
                            when (state.view) {
                                LearningView.HOME -> data?.let { homeItems(it, state.team?.canAssign == true, viewModel::open) }
                                LearningView.TEST -> data?.let { testItems(it, state.busy, viewModel) }
                                LearningView.STUDY -> data?.let { studyItems(it, viewModel::openStudy) }
                                LearningView.RANKING -> rankingItems(state.ranking, state.rankingError, viewModel::pickRanking)
                                LearningView.PERMITS -> data?.let { permitItems(it.permits) }
                                LearningView.HISTORY -> historyItems(state, viewModel)
                                LearningView.LEVELS -> skillLevelItems(this, state.levels)
                                LearningView.TEAM -> state.team?.let { item { TeamTab(it, state.busy, viewModel) } }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Kolor modułu: jasny na ciemnym motywie, ciemniejszy na jasnym, żeby tekst był czytelny. */
@Composable
private fun accentOf(view: LearningView): Color? {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return when (view) {
        LearningView.TEST -> if (dark) Color(0xFF4AA3FF) else Color(0xFF1D64B4)
        LearningView.STUDY -> if (dark) Color(0xFF5EEAD4) else Color(0xFF0F766E)
        LearningView.RANKING -> if (dark) Color(0xFFF0A742) else Color(0xFF9A5B00)
        else -> null
    }
}

@Composable
private fun Accent(view: LearningView, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val accent = accentOf(view)
    val on = if (scheme.background.luminance() < 0.5f) Color(0xFF08121C) else Color.White
    MaterialTheme(
        colorScheme = if (accent == null) scheme else scheme.copy(primary = accent, onPrimary = on),
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
        content = content,
    )
}

private fun LazyListScope.homeItems(data: LearningOverviewDto, boss: Boolean, onOpen: (LearningView) -> Unit) {
    if (data.trainings.isEmpty()) item { NoTraining() }
    val tests = data.trainings.count(::canTest)
    val due = data.reminders.count
    item {
        ModuleCard(
            LearningView.TEST,
            Icons.Outlined.AssignmentTurnedIn,
            "Od $PASS_PERCENT% dostajesz uprawnienie.",
            if (tests > 0) "$tests ${plural(tests, "test", "testy", "testów")} do zrobienia" else "Nie masz testu do zrobienia",
            onOpen,
        )
    }
    item {
        ModuleCard(
            LearningView.STUDY,
            Icons.AutoMirrored.Outlined.MenuBook,
            "Pytania i odpowiedzi do czytania.",
            when {
                due > 0 -> "$due ${plural(due, "przypomnienie", "przypomnienia", "przypomnień")} na dziś"
                data.trainings.any { it.test.status == "failed" } -> "Przeczytaj, żeby odblokować test"
                else -> "Brak przypomnień na dziś"
            },
            onOpen,
        )
    }
    item {
        ModuleCard(
            LearningView.RANKING,
            Icons.Outlined.EmojiEvents,
            "Wynik testu i szybkość.",
            data.rank?.let { "Twoje miejsce: ${it.place} z ${it.of} (${it.nodeName})" } ?: "Pojawisz się po pierwszym teście",
            onOpen,
        )
    }
    val more = listOfNotNull(
        LearningView.PERMITS,
        LearningView.HISTORY,
        LearningView.LEVELS,
        LearningView.TEAM.takeIf { boss },
    )
    items(more) { view ->
        Surface(
            onClick = { onOpen(view) },
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(view.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ModuleCard(view: LearningView, icon: ImageVector, text: String, status: String, onOpen: (LearningView) -> Unit) {
    val accent = accentOf(view) ?: MaterialTheme.colorScheme.primary
    Surface(
        onClick = { onOpen(view) },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                Modifier.size(52.dp).background(accent.copy(alpha = 0.16f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(28.dp)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(view.title.uppercase(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Muted(text)
                Text(status, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = accent)
            }
        }
    }
}

@Composable
private fun NoTraining() = LearningCard {
    Lead("Nie masz jeszcze przypisanego szkolenia")
    Muted("Szkolenie przypisuje zarząd. Potem pojawi się tu test, a po nim nauka.")
}

// ── Test ─────────────────────────────────────────────────────────────────────

private fun LazyListScope.testItems(data: LearningOverviewDto, busy: Boolean, viewModel: LearningViewModel) {
    if (data.trainings.isEmpty()) item { NoTraining() }
    items(data.trainings.sortedByDescending(::canTest), key = { it.id }) { t ->
        val results = { t.test.id?.let { viewModel.openResults(it, t.nodeId) } ?: Unit }
        if (canTest(t)) {
            TestCard(t, data.day, busy, results) { viewModel.startTest(t.nodeId) }
        } else {
            ClosedTest(t, busy, results, { viewModel.startTest(t.nodeId) }) { viewModel.open(LearningView.STUDY) }
        }
    }
}

private const val TEST_RULES =
    "Każde pytanie ma limit czasu, a szybkość liczy się do rankingu. Test możesz przerwać i dokończyć później, " +
        "ale pytanie otwarte w chwili wyjścia liczy się jako błędne. Wynik zobaczysz na końcu."

@Composable
private fun TestCard(t: LearningTrainingDto, day: String, busy: Boolean, onResults: () -> Unit, onStart: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    val test = t.test
    LearningCard {
        Lead(t.nodeName)
        Muted(
            when (test.status) {
                "open" -> "Test w toku. Zostało ${questions(test.total - test.answered)}."
                "retest" -> if (t.testOnly) {
                    "Ostatni test niezdany${test.percent?.let { ": $it%" }.orEmpty()}. Możesz zacząć od nowa: ${questions(t.total)}, zdajesz od $PASS_PERCENT%."
                } else {
                    "Cała nauka przeczytana, test jest odblokowany. ${questions(t.total)}, zdajesz od $PASS_PERCENT%."
                }
                "repeat" -> (if (test.ordered) "Zarząd zlecił ponowny test" else "Pora powtórzyć test") +
                    ", termin ${test.nextOn?.let(::dayText) ?: "dowolny"}. " +
                    "Poprzedni wynik: ${test.percent}% (${test.finishedOn?.let(::dayText).orEmpty()})."
                else -> "${questions(t.total)}. Zdajesz od $PASS_PERCENT%."
            },
        )
        t.dueDate?.takeIf { test.status == "todo" }?.let { due ->
            val late = due < day
            Text(
                (if (late) "Po terminie: " else "Termin: ") + dayText(due),
                style = MaterialTheme.typography.bodyMedium,
                color = if (late) Red600 else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (sure) {
            Note(TEST_RULES, Orange600)
        }
        Button(onClick = { if (sure) onStart() else sure = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(
                when {
                    busy -> "Otwieram…"
                    sure -> "Pokaż pytanie"
                    test.status == "open" -> "Dokończ test"
                    else -> "Zacznij test"
                },
            )
        }
        if (test.status == "retest" || test.status == "repeat") {
            OutlinedButton(onClick = onResults, modifier = Modifier.fillMaxWidth()) { Text("Odpowiedzi z ostatniego testu") }
        }
    }
}

@Composable
private fun ClosedTest(
    t: LearningTrainingDto,
    busy: Boolean,
    onResults: () -> Unit,
    onStart: () -> Unit,
    onStudy: () -> Unit,
) = LearningCard {
    var sure by remember { mutableStateOf(false) }
    val test = t.test
    Lead(t.nodeName)
    when {
        t.total == 0 && test.status != "passed" -> Muted("To szkolenie nie ma jeszcze pytań dla Twojej roli.")
        test.status == "grading" -> Muted(gradingText(test.outcome, test.ungraded))
        test.status == "failed" -> {
            Text(
                "Zablokowany. Niezdany: ${test.correct} z ${test.total} (${test.percent}%). Test odblokuje się po przeczytaniu całej nauki.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Bar(t.read, t.total)
            Muted("Nauka: ${t.modulesRead} z ${t.modules.size} ${if (t.modules.size == 1) "modułu" else "modułów"}")
            OutlinedButton(onClick = onStudy, modifier = Modifier.fillMaxWidth()) { Text("Przejdź do nauki") }
        }
        else -> {
            Tag("Zdany", Green600)
            Text(
                "${test.finishedOn?.let(::dayText).orEmpty()}, wynik ${test.percent}%. Masz uprawnienie.",
                style = MaterialTheme.typography.bodyLarge,
            )
            test.nextOn?.let { Muted("Następny test: do ${dayText(it)}") }
        }
    }
    if (test.status == "passed" && t.total > 0) {
        if (sure) Note("$TEST_RULES Jeśli tym razem nie zdasz, zostaje poprzedni zdany wynik.", Orange600)
        Button(onClick = { if (sure) onStart() else sure = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "Otwieram…" else if (sure) "Pokaż pytanie" else "Wykonaj jeszcze raz")
        }
    }
    if (test.id != null) OutlinedButton(onClick = onResults, modifier = Modifier.fillMaxWidth()) { Text("Odpowiedzi z testu") }
}

// ── Nauka ────────────────────────────────────────────────────────────────────

private fun LazyListScope.studyItems(data: LearningOverviewDto, onOpen: (String) -> Unit) {
    if (data.trainings.isEmpty()) item { NoTraining() }
    val due = data.reminders
    if (due.count > 0) {
        item {
            LearningCard {
                Lead("Przypomnienia na dziś")
                Muted("${questions(due.count)} z ${due.trainings} ${if (due.trainings == 1) "szkolenia" else "szkoleń"}")
                Button(onClick = { onOpen(LearningRepository.REMINDERS) }, modifier = Modifier.fillMaxWidth()) { Text("Czytaj") }
            }
        }
    }
    data.trainings.forEach { t ->
        item(key = t.id) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t.nodeName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                when {
                    t.total == 0 -> Muted("To szkolenie nie ma jeszcze pytań dla Twojej roli.")
                    t.testOnly -> Muted("To szkolenie ma na razie tylko test.")
                    t.test.status == "open" -> Muted("Nauka otworzy się, gdy dokończysz test.")
                    !t.learning -> Muted("Nauka otworzy się po teście.")
                    t.test.status == "failed" -> Muted("Po przeczytaniu wszystkich modułów odblokuje się test.")
                }
            }
        }
        if (t.learning && t.total > 0) {
            itemsIndexed(t.modules, key = { i, _ -> "${t.id}-$i" }) { i, m ->
                val done = m.read == m.total
                val open = { onOpen(LearningRepository.moduleKey(t.nodeId, i + 1)) }
                LearningCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Moduł ${i + 1}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Muted((if (done) "✓ " else "") + "${m.read} z ${m.total} przeczytanych")
                            if (m.read > 0 && !done) Bar(m.read, m.total)
                        }
                        if (m.read > 0 && !done) {
                            Button(onClick = open) { Text("Dalej") }
                        } else {
                            OutlinedButton(onClick = open) { Text(if (done) "Otwórz" else "Zacznij") }
                        }
                    }
                }
            }
        }
    }
}

// ── Ranking ──────────────────────────────────────────────────────────────────

private fun LazyListScope.rankingItems(data: LearningRankingDto?, error: String?, onPick: (String) -> Unit) {
    error?.let { item { Note(it, Red600) } }
    if (data == null) {
        if (error == null) item { Muted("Wczytuję ranking…") }
        return
    }
    if (data.trainings.isEmpty()) {
        item { Muted("Nikt nie skończył jeszcze żadnego testu.") }
        return
    }
    item {
        var menu by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                Text((data.trainings.firstOrNull { it.id == data.nodeId }?.name ?: "Wybierz szkolenie") + "  ▾")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                data.trainings.forEach { t ->
                    DropdownMenuItem(
                        text = { Text(t.name) },
                        onClick = {
                            onPick(t.id)
                            menu = false
                        },
                    )
                }
            }
        }
    }
    items(data.rows, key = { it.userId }) { RankRow(it) }
    item {
        Muted(
            "Wynik testu daje do 80 punktów, a szybkość dobrych odpowiedzi do 20. Liczy się średnia punktów " +
                "z dwóch ostatnich testów, a po jednym teście punkty z tego testu.",
        )
    }
}

@Composable
private fun RankRow(r: LearningRankRowDto) {
    val accent = MaterialTheme.colorScheme.primary
    val medal = when (r.place) {
        1 -> Color(0xFFF2C14E)
        2 -> Color(0xFFC0C8D2)
        3 -> Color(0xFFCD8B57)
        else -> null
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (r.me) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (r.me) accent else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(34.dp).background(medal ?: Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                Text("${r.place}", fontWeight = FontWeight.Bold, color = if (medal != null) Color(0xFF1A1405) else Color.Unspecified)
            }
            Column(Modifier.weight(1f)) {
                Text(r.name + if (r.me) " (Ty)" else "", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Muted("Wynik ${r.percent}%, szybkość ${r.speed} z 20")
            }
            Text("${r.points}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}

// ── Uprawnienia i historia ───────────────────────────────────────────────────

private fun LazyListScope.permitItems(permits: List<LearningPermitDto>) {
    if (permits.isEmpty()) item { Muted("Nie masz jeszcze uprawnień. Dostaniesz je za test zdany na co najmniej $PASS_PERCENT%.") }
    items(permits, key = { it.nodeId }) { p ->
        LearningCard {
            Text(p.nodeName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Tag("Masz uprawnienie", Green600)
            Muted("Od ${dayText(p.grantedOn)}, bezterminowo. Ostatni zdany test: ${dayText(p.passedOn)}, ${p.percent}%")
        }
    }
}

@Composable
private fun HistoryAnswer(r: LearningHistoryRowDto, viewModel: LearningViewModel) = Column(Modifier.fillMaxSize().imePadding()) {
    TextButton(onClick = { viewModel.openRow(null) }, modifier = Modifier.padding(horizontal = 16.dp)) { Text("Wróć do historii") }
    AnswerReel(r, viewModel, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp))
}

/** Dlaczego ukończony test nie ma jeszcze ostatecznego wyniku. */
private fun gradingText(outcome: Boolean?, ungraded: Int): String {
    val verdict = when (outcome) {
        null -> "Test skończony."
        true -> "Test zaliczony."
        false -> "Test niezaliczony."
    }
    return "$verdict Do sprawdzenia przez AI lub technologa: $ungraded ${plural(ungraded, "odpowiedź", "odpowiedzi", "odpowiedzi")}. " +
        "Potem zobaczysz dokładny wynik."
}

@Composable
private fun FinishedTest(t: LearningFinishedTestDto, onOpen: () -> Unit) = Box(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
    LearningCard {
        Lead(t.nodeName)
        when (t.outcome) {
            null -> Tag("Trwa ocena")
            true -> Tag("Zaliczone", Green600)
            false -> Tag("Niezaliczone", Red600)
        }
        t.finishedAt?.let { Muted(formatDateTime(it).orEmpty()) }
        Muted(
            if (t.correct != null) "${t.correct} z ${t.total} poprawnych (${t.percent}%)"
            else "Do sprawdzenia: ${t.ungraded} z ${t.total} odpowiedzi",
        )
    }
}

private fun LazyListScope.historyItems(state: LearningViewModel.UiState, viewModel: LearningViewModel) {
    val rows = state.history
    if (rows == null) {
        item { Muted(if (state.historyBusy) "Wczytuję historię…" else "Historia wymaga połączenia z internetem.") }
        return
    }
    if (rows.isEmpty()) item { Muted("Nie masz jeszcze ukończonego testu.") }
    items(state.finished, key = { "test-${it.id}" }) { t ->
        FinishedTest(t) { viewModel.openResults(t.id, t.nodeId.orEmpty()) }
    }
    if (rows.isNotEmpty()) item { Text("Pojedyncze odpowiedzi", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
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
