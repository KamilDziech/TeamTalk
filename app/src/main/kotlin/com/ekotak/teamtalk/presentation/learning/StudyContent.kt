package com.ekotak.teamtalk.presentation.learning

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.ekotak.teamtalk.data.remote.dto.LearningOverviewDto
import com.ekotak.teamtalk.data.remote.dto.LearningStudyEntryDto
import com.ekotak.teamtalk.presentation.theme.Red600
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Tyle ruchu palca w górę na zablokowanym pytaniu pokazuje podpowiedź. */
private val PULL = 40.dp

/** Nauka: pytanie ze zdjęciem, w bok wyjaśnienie i odpowiedź wzorcowa, w górę następne pytanie. */
@Composable
fun StudyContent(
    study: LearningViewModel.StudyUi,
    overview: LearningOverviewDto?,
    waiting: Int,
    viewModel: LearningViewModel,
) {
    BackHandler { viewModel.closeStudy() }
    val entries = study.data?.entries
    if (!entries.isNullOrEmpty()) {
        Feed(entries, study, waiting, viewModel)
        return
    }
    Column(Modifier.fillMaxSize()) {
        StudyTop("Nauka", null) { viewModel.closeStudy() }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                entries != null -> overview?.let { NoStudy(it) }
                study.error == null -> Muted("Otwieram naukę…")
                else -> {
                    Note(study.error, Red600)
                    OutlinedButton(onClick = viewModel::openStudy) { Text("Spróbuj ponownie") }
                }
            }
        }
    }
}

@Composable
private fun Feed(
    entries: List<LearningStudyEntryDto>,
    study: LearningViewModel.StudyUi,
    waiting: Int,
    viewModel: LearningViewModel,
) {
    // Taśma kończy się na pierwszym nieprzeczytanym: dalej nie ma czego przewinąć, dopóki się go nie obejrzy.
    val open = entries.indexOfFirst { !it.read }
    val pages by rememberUpdatedState(if (open == -1) entries.size + 1 else open + 1)
    val pager = rememberPagerState(study.start) { pages }
    val scope = rememberCoroutineScope()
    val go = { page: Int -> scope.launch { pager.animateScrollToPage(page) } }
    // Zmiana numeru otwiera pytania od pierwszej planszy; bez tego wracałyby na tej, na której je zostawiono.
    var round by rememberSaveable { mutableIntStateOf(0) }
    val restart = { page: Int ->
        round++
        scope.launch { pager.scrollToPage(page) }
    }

    var pulled by remember { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf(false) }
    LaunchedEffect(pulled) {
        if (pulled == 0) return@LaunchedEffect
        hint = true
        delay(1_600)
        hint = false
    }
    val limit = with(LocalDensity.current) { PULL.toPx() }
    // Ruch w górę, którego nie zużyła ani plansza, ani taśma.
    val pull = remember(limit) {
        object : NestedScrollConnection {
            private var sum = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) sum = if (consumed.y != 0f) 0f else sum + available.y
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (sum < -limit && pager.currentPage < entries.size) pulled++
                sum = 0f
                return Velocity.Zero
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            val current = entries.getOrNull(pager.currentPage)
            // Taśma łączy szkolenia, więc „Od początku” wraca do pierwszego pytania tego, które jest na ekranie.
            val first = entries.indexOfFirst { it.nodeId == current?.nodeId }
            StudyTop(
                current?.nodeName ?: "Nauka",
                current?.let { "${pager.currentPage + 1} z ${entries.size}" },
                onRestart = if (current != null && pager.currentPage > first) ({ restart(first) }) else null,
            ) { viewModel.closeStudy() }
            VerticalPager(
                pager,
                Modifier.weight(1f).nestedScroll(pull),
                // Następne pytanie ma zdjęcie wczytane, zanim wjedzie na ekran.
                beyondViewportPageCount = 1,
                key = { entries.getOrNull(it)?.itemId ?: "koniec" },
            ) { page ->
                val entry = entries.getOrNull(page)
                val shown = pager.settledPage == page
                if (entry == null) {
                    Finish(shown, study.result, waiting, viewModel) { restart(0) }
                } else {
                    val slides = remember(entry.itemId) { slidesOf(entry, viewModel) }
                    key(round) {
                        Reel(
                            slides = slides,
                            active = shown,
                            onComplete = { viewModel.markRead(entry.itemId) },
                            onNext = { go(page + 1) },
                            nextLabel = if (page == entries.lastIndex) "Zakończ" else "Następne pytanie",
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            hint,
            Modifier.align(Alignment.BottomCenter).padding(bottom = 84.dp),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Surface(shape = RoundedCornerShape(99.dp), color = MaterialTheme.colorScheme.inverseSurface) {
                Text(
                    "Najpierw zobacz odpowiedź wzorcową",
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        }
    }
}

@Composable
private fun StudyTop(title: String, counter: String?, onRestart: (() -> Unit)? = null, onClose: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
) {
    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Zamknij naukę") }
    Text(
        title,
        Modifier.weight(1f),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    onRestart?.let {
        TextButton(onClick = it, contentPadding = PaddingValues(horizontal = 8.dp)) {
            Text(
                "Od początku",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium,
                textDecoration = TextDecoration.Underline,
                maxLines = 1,
            )
        }
    }
    counter?.let { Muted(it) }
}

private fun slidesOf(e: LearningStudyEntryDto, viewModel: LearningViewModel): List<ReelSlide> {
    val question = ReelSlide("question") {
        // Przy odpowiedziach zdjęcie jest niższe, a przy długim pytaniu kurczy się, żeby plansza mieściła się na ekranie.
        PictureSlide(
            maxPicture = if (e.options.isEmpty()) 300.dp else 190.dp,
            picture = { QuestionPicture(e, viewModel::photo) },
            above = {
                val style = if (e.options.isEmpty()) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge
                Text(e.prompt, style = style, fontWeight = FontWeight.Bold)
            },
            below = {
                if (e.options.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Muted(if (e.multi) "Kilka odpowiedzi jest prawidłowych" else "Jedna odpowiedź jest prawidłowa")
                        e.options.forEach { OptionRow(it, viewModel) }
                    }
                }
                e.changeNote?.let { Note("Co się zmieniło: $it") }
            },
        )
    }
    return listOf(question) + e.cards.map { cardSlide(it, viewModel) }
}

/** Żadne pytanie nie jest jeszcze otwarte: dlaczego i kiedy będzie. */
@Composable
private fun NoStudy(data: LearningOverviewDto) {
    if (data.trainings.isEmpty()) return NoTraining()
    LearningCard {
        Lead("Nauka jest jeszcze zamknięta")
        data.trainings.forEach { t ->
            val why = when {
                t.total == 0 -> "nie ma jeszcze pytań dla Twojej roli."
                t.test.status == "open" -> "otworzy się, gdy dokończysz test."
                else -> "otworzy się po teście."
            }
            Muted("${t.nodeName}: $why")
        }
    }
}

@Composable
private fun Finish(
    shown: Boolean,
    result: LearningOverviewDto?,
    waiting: Int,
    viewModel: LearningViewModel,
    onAgain: () -> Unit,
) {
    LaunchedEffect(shown) { if (shown) viewModel.finishStudy() }
    val unlocked = result?.trainings?.any { !it.free && it.test.status == "retest" } == true
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text("To wszystkie pytania", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        if (waiting > 0) Muted("Bez internetu nauka zostaje na telefonie i zapisze się sama po powrocie połączenia.")
        if (unlocked) {
            Text("Test jest odblokowany.", style = MaterialTheme.typography.bodyLarge)
            Button(onClick = { viewModel.closeStudy(LearningView.TEST) }, modifier = Modifier.fillMaxWidth()) { Text("Zrób test") }
        }
        if (unlocked) {
            OutlinedButton(onClick = { viewModel.closeStudy() }, modifier = Modifier.fillMaxWidth()) { Text("Zamknij") }
        } else {
            Button(onClick = { viewModel.closeStudy() }, modifier = Modifier.fillMaxWidth()) { Text("Zamknij") }
        }
        OutlinedButton(onClick = onAgain, modifier = Modifier.fillMaxWidth()) { Text("Od początku") }
    }
}
