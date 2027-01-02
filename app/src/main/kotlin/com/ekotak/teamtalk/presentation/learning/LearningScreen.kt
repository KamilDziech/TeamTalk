package com.ekotak.teamtalk.presentation.learning

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.ekotak.teamtalk.data.remote.dto.LearningFinishedTestDto
import com.ekotak.teamtalk.data.remote.dto.LearningHistoryRowDto
import com.ekotak.teamtalk.data.remote.dto.LearningOverviewDto
import com.ekotak.teamtalk.data.remote.dto.LearningPermitDto
import com.ekotak.teamtalk.data.remote.dto.LearningRankRowDto
import com.ekotak.teamtalk.data.remote.dto.LearningRankingDto
import com.ekotak.teamtalk.data.remote.dto.LearningStudyEntryDto
import com.ekotak.teamtalk.data.remote.dto.LearningTrainingDto
import com.ekotak.teamtalk.presentation.components.AppTopBar
import com.ekotak.teamtalk.presentation.crm.formatDateTime
import com.ekotak.teamtalk.presentation.theme.Green600
import com.ekotak.teamtalk.presentation.theme.Orange600
import com.ekotak.teamtalk.presentation.theme.Red600

/** Od ilu procent test jest zdany (jak `TEST_PASS_RATIO` w API). */
const val PASS_PERCENT = 80

fun questions(n: Int) = "$n ${plural(n, "pytanie", "pytania", "pytań")}"

private val ACTIVE = setOf("todo", "open", "retest", "repeat")
private fun canTest(t: LearningTrainingDto) = t.total > 0 && t.test.status in ACTIVE

/** Test do zrobienia albo nowe pytania do dokończenia. */
private fun hasTest(t: LearningTrainingDto) = canTest(t) || t.test.extra > 0

/** Czas testu, np. „1 h 12 min" albo „12 min 5 s". */
fun timeText(sec: Int): String {
    val h = sec / 3600
    val m = sec % 3600 / 60
    return when {
        h > 0 -> "$h h $m min"
        m > 0 -> "$m min ${sec % 60} s"
        else -> "$sec s"
    }
}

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
                    study != null -> StudyContent(study, state.overview, state.waiting, viewModel, covered = state.talk != null)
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
                                LearningView.STUDY -> Unit // cały ekran zajmuje StudyContent
                                LearningView.RANKING -> rankingItems(state.ranking, state.rankingError, viewModel::pickRanking)
                                LearningView.SAVED -> savedItems(state.savedEntries, state.savedError, viewModel::openStudy)
                                LearningView.PERMITS -> data?.let { permitItems(it.permits) }
                                LearningView.HISTORY -> historyItems(state, viewModel)
                                LearningView.LEVELS -> skillLevelItems(this, state.levels)
                                LearningView.TEAM -> state.team?.let { item { TeamTab(it, state.busy, viewModel) } }
                            }
                        }
                    }
                }
                // Nad nauką, a nie zamiast niej, żeby po zamknięciu zostało to samo pytanie i plansza.
                state.talk?.let { CommentsScreen(it, viewModel) }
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
    val tests = data.trainings.count(::hasTest)
    val due = data.reminders.count
    val left = data.trainings.filter { it.learning }.sumOf { it.total - it.read }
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
            "Pytania z odpowiedziami.",
            when {
                due > 0 -> "$due ${plural(due, "przypomnienie", "przypomnienia", "przypomnień")} na dziś"
                left > 0 -> "${questions(left)} do przeczytania" +
                    if (data.trainings.any { it.test.status == "failed" }) ", żeby odblokować test" else ""
                data.trainings.any { it.learning } -> "Wszystko przeczytane"
                else -> "Otworzy się po teście"
            },
            onOpen,
        )
    }
    item {
        ModuleCard(
            LearningView.RANKING,
            Icons.Outlined.EmojiEvents,
            "Punkty z testu, a przy remisie czas.",
            data.rank?.let { "Twoje miejsce: ${it.place} z ${it.of} (${it.nodeName})" } ?: "Pojawisz się po pierwszym teście",
            onOpen,
        )
    }
    val more = listOfNotNull(
        LearningView.SAVED,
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

/** Pytania z ikoną „Zapisz"; dotknięcie otwiera je w Nauce. */
private fun LazyListScope.savedItems(entries: List<LearningStudyEntryDto>?, error: String?, onOpen: (String) -> Unit) {
    error?.let { item { Note(it, Red600) } }
    if (entries == null) {
        if (error == null) item { Muted("Wczytuję…") }
        return
    }
    if (entries.isEmpty()) item { Muted("Nie masz zapisanych pytań. Dodasz je w Nauce ikoną „Zapisz” pod planszą.") }
    items(entries, key = { it.itemId }) { e ->
        Surface(
            onClick = { onOpen(e.itemId) },
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(e.prompt, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Muted(e.nodeName)
            }
        }
    }
}

@Composable
fun NoTraining() = LearningCard {
    Lead("Nie masz jeszcze przypisanego szkolenia")
    Muted("Szkolenie przypisuje zarząd. Potem pojawi się tu test, a po nim nauka.")
}

// ── Test ─────────────────────────────────────────────────────────────────────

private fun LazyListScope.testItems(data: LearningOverviewDto, busy: Boolean, viewModel: LearningViewModel) {
    if (data.trainings.isEmpty()) item { NoTraining() }
    items(data.trainings.sortedByDescending(::hasTest), key = { it.id }) { t ->
        val results = { t.test.id?.let { viewModel.openResults(it, t.nodeId) } ?: Unit }
        if (canTest(t)) {
            TestCard(t, data.day, busy, results) { extra -> viewModel.startTest(t.nodeId, extra) }
        } else {
            ClosedTest(t, busy, results, { extra -> viewModel.startTest(t.nodeId, extra) }) { viewModel.open(LearningView.STUDY) }
        }
    }
}

/** Pracownik musi wiedzieć o nasłuchu, zanim go włączy. */
private val TEST_RULES = listOf(
    "Każde pytanie ma limit czasu. Wynik zobaczysz na końcu.",
    "Po wyjściu z testu do innej aplikacji to pytanie nie wraca. Liczy się zaznaczona odpowiedź, a bez zaznaczenia pytanie jest błędne.",
    "Chcesz zrobić przerwę? Zaznacz odpowiedź i użyj przycisku „Wstrzymaj”. Potem zobaczysz następne pytanie.",
    "Odebrane połączenie wstrzymuje test, a pytanie pojawi się później. Każde może wrócić tylko raz.",
    "W trakcie pytań mikrofon nasłuchuje. Fragment z mową jest spisywany na naszym serwerze, a jego tekst sprawdza AI. Nagrania nie zapisujemy.",
    "Rozmowa o pytaniu to czerwony ekran, błędne pytanie i zapis widoczny dla zarządu. Trzeci alarm kończy test wynikiem niezdanym. Nie czytaj pytań na głos.",
).joinToString("\n\n")

/** Pierwsze dotknięcie pokazuje zasady, drugie prosi o mikrofon i otwiera pytanie. */
@Composable
private fun StartButton(label: String, busy: Boolean, note: String? = null, onStart: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) onStart()
    }
    if (sure) Note(listOfNotNull(TEST_RULES, note).joinToString("\n\n"), Orange600)
    if (denied) Note("Bez mikrofonu testu nie można zrobić. Zezwól na niego w ustawieniach telefonu dla TeamTalka.", Red600)
    Button(
        onClick = { if (sure) ask.launch(Manifest.permission.RECORD_AUDIO) else sure = true },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(if (busy) "Otwieram…" else if (sure) "Włącz mikrofon i pokaż pytanie" else label) }
}

/** Pytania dodane po teście: dokończenie dolicza się do poprzedniego wyniku. */
@Composable
private fun NewQuestions(t: LearningTrainingDto, busy: Boolean, onStart: () -> Unit) {
    if (t.test.extra == 0) return
    Note(
        "Doszły nowe pytania: ${t.test.extra}. Dokończ test. Wynik i czas doliczą się do poprzednich, także w rankingu. " +
            "Próg $PASS_PERCENT% liczymy od nowa ze wszystkich pytań, więc słaby wynik może odebrać uprawnienie.",
        Orange600,
    )
    StartButton("Dokończ test", busy, onStart = onStart)
}

@Composable
private fun TestCard(t: LearningTrainingDto, day: String, busy: Boolean, onResults: () -> Unit, onStart: (Boolean) -> Unit) {
    val test = t.test
    LearningCard {
        Lead(t.nodeName)
        Muted(
            when (test.status) {
                "open" -> "Test w toku. Zostało ${questions(test.total - test.answered)}."
                "retest" -> if (t.free) {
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
        NewQuestions(t, busy) { onStart(true) }
        StartButton(if (test.status == "open") "Wróć do testu" else if (test.extra > 0) "Zacznij od nowa" else "Zacznij test", busy) { onStart(false) }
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
    onStart: (Boolean) -> Unit,
    onStudy: () -> Unit,
) = LearningCard {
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
            Muted("Nauka: ${t.read} z ${t.total} pytań")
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
        NewQuestions(t, busy) { onStart(true) }
        StartButton(
            "Wykonaj jeszcze raz",
            busy,
            "Jeśli tym razem nie zdasz, zostaje poprzednie uprawnienie. Do rankingu liczy się średnia z dwóch ostatnich testów.",
        ) { onStart(false) }
    }
    if (test.id != null) OutlinedButton(onClick = onResults, modifier = Modifier.fillMaxWidth()) { Text("Odpowiedzi z testu") }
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
            "O miejscu decydują punkty, czyli procent dobrych odpowiedzi. Przy równych punktach wyżej jest krótszy czas. " +
                "Punkty i czas to średnia z dwóch ostatnich testów, a po jednym teście wynik tego testu.",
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
                Muted("Czas testu: ${timeText(r.timeSec)}")
                Muted("Ostatni wynik: ${r.percent}%")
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
