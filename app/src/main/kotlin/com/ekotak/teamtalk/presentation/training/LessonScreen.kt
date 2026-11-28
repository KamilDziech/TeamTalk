package com.ekotak.teamtalk.presentation.training

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import com.ekotak.teamtalk.domain.model.AssignmentStatus
import com.ekotak.teamtalk.domain.model.QuestionKind
import com.ekotak.teamtalk.presentation.components.AppTopBar
import com.ekotak.teamtalk.presentation.crm.formatDate
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import com.ekotak.teamtalk.presentation.theme.Orange600
import com.ekotak.teamtalk.presentation.theme.Red600
import com.ekotak.teamtalk.presentation.theme.SyncBlue
import com.ekotak.teamtalk.worker.VideoDownload
import java.io.File

/** Kolor modułu (HR w Pomocy panelu) — ten sam co kafelek Szkolenia. */
private val Teal = Color(0xFF5EEAD4)

/**
 * Lekcja v2 (`design/mockups/modul-szkolenia-elearning.html`, plansze 02–07 i 09):
 * film (wznawianie, pobieranie na Wi-Fi) → zasady → pytanie po pytaniu (25 s,
 * bez cofania, krytyczne) → wynik z linkami do fragmentów filmu. Przerwany test
 * przepada — osobna plansza.
 */
@Composable
fun LessonScreen(
    onNavigateBack: () -> Unit,
    viewModel: LessonViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var confirmLeave by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    // Wyjście w trakcie pytania = przerwanie testu (podejście przepada) — pytamy.
    BackHandler(enabled = state.phase == LessonPhase.QUESTION) { confirmLeave = true }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Przerwać test?") },
            text = { Text("Przerwany test się nie liczy — przy następnym starcie wylosują się nowe pytania.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    onNavigateBack()
                }) { Text("Przerwij") }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Wracam do testu") } },
        )
    }

    Scaffold(
        topBar = {
            AppTopBar(
                title = state.lesson?.title ?: "Szkolenie",
                onNavigateBack = {
                    if (state.phase == LessonPhase.QUESTION) confirmLeave = true else onNavigateBack()
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }

                state.forbidden -> Notice(
                    title = "Szkolenie niedostępne",
                    body = "To szkolenie nie jest Ci przypisane albo nie istnieje. " +
                        "Jeśli powinieneś je odbyć, poproś opiekuna o przypisanie.",
                    actionLabel = "Wróć",
                    onAction = onNavigateBack,
                )

                state.player == null -> Notice(
                    title = "Nie udało się otworzyć lekcji",
                    body = state.error ?: "Spróbuj ponownie za chwilę.",
                    actionLabel = "Ponów",
                    onAction = viewModel::load,
                )

                else -> when (state.phase) {
                    LessonPhase.VIDEO -> VideoStep(state, viewModel)
                    LessonPhase.RULES -> RulesStep(state, viewModel)
                    LessonPhase.QUESTION -> QuestionStep(state, viewModel)
                    LessonPhase.VOIDED -> VoidedStep(state, viewModel)
                    LessonPhase.RESULT -> ResultStep(
                        state = state,
                        viewModel = viewModel,
                        onBack = onNavigateBack,
                        onCertificate = {
                            viewModel.openCertificate(context.cacheDir) { file -> context.openPdf(file) }
                        },
                    )
                }
            }
        }
    }
}

// ── 02 Film ──────────────────────────────────────────────────────────────────

@Composable
private fun VideoStep(state: LessonViewModel.UiState, viewModel: LessonViewModel) {
    val player = state.player ?: return
    val lesson = player.lesson
    val context = LocalContext.current
    var showTranscript by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Wersja ${lesson.version}" + (lesson.videoDurationSec?.let { " · ${formatClock(it)}" } ?: ""),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        val change = player.lastChange
        if (change != null && change.major && player.status != AssignmentStatus.PASSED) {
            NoteCard(Orange600, "Zmieniła się technologia — wersja ${change.version}") {
                Text(
                    change.note ?: "Obejrzyj film i zdaj test od nowa. Ranking tej lekcji liczy się od zera.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        if (lesson.hasVideoFile) {
            val headers by produceState(initialValue = emptyMap<String, String>()) { value = viewModel.streamHeaders() }
            val local = (state.download as? VideoDownload.Ready)?.file
            if (local != null || headers.isNotEmpty()) {
                FileVideo(
                    lessonId = viewModel.lessonIdForVideo,
                    localFile = local,
                    headers = headers,
                    startSec = player.videoPositionSec,
                    seekTo = state.seekTo,
                    initialWatchedSec = player.videoWatchedSec,
                    onSeekConsumed = viewModel::consumeSeek,
                    onPlayback = viewModel::onFilePlayback,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)),
                )
            }
            if (player.videoPositionSec > 0 && !player.videoCompleted) {
                NoteCard(SyncBlue, "Wznowiono od ${formatClock(player.videoPositionSec)}") {
                    Text("Telefon pamięta miejsce, w którym skończyłeś.", style = MaterialTheme.typography.bodySmall)
                }
            }
            Card {
                Label("Obejrzany film")
                val dur = lesson.videoDurationSec ?: 0
                LinearProgressIndicator(
                    progress = { if (dur > 0) (player.videoWatchedSec.toFloat() / dur).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                )
                Text(
                    if (player.videoCompleted) {
                        "Film obejrzany — test odblokowany."
                    } else {
                        "Test odblokuje się po obejrzeniu całego filmu. Przewijanie do przodu się nie liczy."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DownloadCard(state.download, lesson.videoSize, viewModel::setDownload)
        } else if (lesson.videoUrl.isNotBlank()) {
            if (canEmbed(lesson)) {
                key(state.seekTo) {
                    LessonVideo(
                        lesson = lesson,
                        onProgress = viewModel::onWatchProgress,
                        onEnded = viewModel::onVideoEnded,
                        onFailed = viewModel::onVideoFailed,
                        startSec = state.seekTo ?: 0,
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)),
                    )
                }
                state.videoError?.let { code ->
                    Card {
                        Text(
                            "Tego filmu nie da się odtworzyć w aplikacji (YouTube, kod $code). " +
                                "Obejrzyj go na YouTube i potwierdź poniżej.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = { context.openLink(lesson.videoUrl) }) { Text("Otwórz film na YouTube") }
                    }
                }
            } else {
                Card {
                    Text("Filmu nie da się osadzić w aplikacji.", style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { context.openLink(lesson.videoUrl) }) { Text("Otwórz film w przeglądarce") }
                }
            }
            LinkGate(state, viewModel)
        }

        ChipRow(
            listOfNotNull(
                "${player.questionsInTest} pytań".takeIf { player.poolSize > 0 },
                "próg ${lesson.passThreshold}%",
                "${player.criticalCount} krytyczne".takeIf { player.criticalCount > 0 },
                lesson.validityMonths?.let { "ważne $it mies." },
            ),
        )

        if (player.poolSize == 0) {
            Card { Text("Ta lekcja nie ma pytań — wystarczy obejrzeć film.", style = MaterialTheme.typography.bodyMedium) }
        } else {
            Button(onClick = viewModel::showRules, enabled = state.videoDone, modifier = Modifier.fillMaxWidth()) {
                Text(
                    when {
                        !state.videoDone -> "Test po obejrzeniu filmu"
                        player.status == AssignmentStatus.PASSED -> "Popraw wynik w rankingu"
                        else -> "Przejdź do testu"
                    },
                )
            }
        }

        val transcript = lesson.description?.takeIf { it.isNotBlank() }
        if (transcript != null) {
            TextButton(onClick = { showTranscript = !showTranscript }) {
                Text(if (showTranscript) "Ukryj transkrypcję" else "Pokaż transkrypcję filmu")
            }
            if (showTranscript) Card { Text(transcript, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/** Bramka dla filmu z linku (YouTube liczy sekundy, Loom — ręczne potwierdzenie). */
@Composable
private fun LinkGate(state: LessonViewModel.UiState, viewModel: LessonViewModel) {
    if ((state.player?.poolSize ?: 0) == 0) return
    Card {
        Label("Film")
        if (state.trackable) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LinearProgressIndicator(
                    progress = { state.watched },
                    modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)),
                )
                Text("${(state.watched * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
            }
            Text(
                "Test odblokuje się po obejrzeniu filmu. Przewijanie do przodu nie liczy się jako obejrzane.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!state.trackable || (state.watched < 0.95f && state.canConfirmManually)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(enabled = state.canConfirmManually && !state.manualWatched) {
                    viewModel.confirmWatchedManually()
                },
            ) {
                Checkbox(
                    checked = state.manualWatched,
                    enabled = state.canConfirmManually && !state.manualWatched,
                    onCheckedChange = { viewModel.confirmWatchedManually() },
                )
                Text(
                    if (state.canConfirmManually) "Obejrzałem cały film" else "Potwierdzenie odblokuje się za chwilę",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun DownloadCard(download: VideoDownload, size: Long?, onToggle: (Boolean) -> Unit) {
    val on = download !is VideoDownload.None && download !is VideoDownload.Failed
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Pobierz na Wi-Fi", style = MaterialTheme.typography.bodyMedium)
                Text(
                    when (download) {
                        is VideoDownload.Ready -> "Pobrany — oglądasz bez zasięgu i bez danych komórkowych"
                        is VideoDownload.Running -> if (download.waitingForWifi) {
                            "Czeka na Wi-Fi…"
                        } else {
                            "Pobieram" + (download.fraction?.let { " ${(it * 100).toInt()}%" } ?: "…")
                        }
                        VideoDownload.Failed -> "Nie udało się pobrać — włącz ponownie"
                        VideoDownload.None -> (size?.let { "${it / 1_048_576} MB · " } ?: "") +
                            "tylko na Wi-Fi, bez danych komórkowych"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = on, onCheckedChange = onToggle)
        }
        (download as? VideoDownload.Running)?.fraction?.let { f ->
            LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth().height(4.dp))
        }
    }
}

// ── 03 Zasady ────────────────────────────────────────────────────────────────

@Composable
private fun RulesStep(state: LessonViewModel.UiState, viewModel: LessonViewModel) {
    val player = state.player ?: return
    val lesson = player.lesson
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Test: ${lesson.title}", style = MaterialTheme.typography.titleMedium)
        Text(
            "Pula ${player.poolSize} pytań",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Card {
            RuleRow("${player.questionsInTest}", "pytań wylosowanych z każdego fragmentu filmu")
            RuleRow("${lesson.secondsPerQuestion}s", "na każde pytanie, potem przejście dalej")
            RuleRow("↛", "bez cofania do poprzednich pytań")
            RuleRow("⇄", "pytania i odpowiedzi w losowej kolejności")
            RuleRow(
                "${lesson.passThreshold}%",
                if (player.criticalCount > 0) "żeby zaliczyć, i wszystkie krytyczne dobrze" else "żeby zaliczyć",
            )
        }
        NoteCard(Orange600, "Znajdź spokojne miejsce") {
            Text(
                "Odebranie telefonu, wyjście z aplikacji albo utrata zasięgu unieważnia całe podejście.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        NoteCard(SyncBlue, "Ranking") {
            Text(
                "Liczy się średnia z 2 ostatnich podejść: najpierw liczba poprawnych, potem czas.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Spacer(Modifier.height(4.dp))
        Button(onClick = viewModel::startTest, enabled = !state.sending, modifier = Modifier.fillMaxWidth()) {
            Text(if (state.sending) "Losuję pytania…" else "Rozpocznij test")
        }
        OutlinedButton(onClick = viewModel::backToVideo, modifier = Modifier.fillMaxWidth()) { Text("Wróć do filmu") }
    }
}

@Composable
private fun RuleRow(big: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            big,
            color = Teal,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(40.dp),
        )
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

// ── 04 Pytanie ───────────────────────────────────────────────────────────────

@Composable
private fun QuestionStep(state: LessonViewModel.UiState, viewModel: LessonViewModel) {
    val attempt = state.attempt ?: return
    val question = attempt.question ?: return
    val warn = state.remainingSeconds <= 10
    val secPerQ = attempt.secondsPerQuestion.coerceAtLeast(1)

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Pytanie ${attempt.answered + 1} z ${attempt.total}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (question.critical) Pill("krytyczne", Red600)
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                CircularProgressIndicator(
                    progress = { state.remainingSeconds.toFloat() / secPerQ },
                    color = if (warn) Orange600 else Teal,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(48.dp),
                )
                Text(
                    "${state.remainingSeconds}",
                    fontWeight = FontWeight.Bold,
                    color = if (warn) Orange600 else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        LinearProgressIndicator(
            progress = { attempt.answered.toFloat() / attempt.total.coerceAtLeast(1) },
            color = Teal,
            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
        )

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(question.prompt, style = MaterialTheme.typography.titleMedium)
            Text(
                if (question.kind == QuestionKind.MULTI) "Kilka poprawnych odpowiedzi" else "Jedna poprawna odpowiedź",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            question.options.forEachIndexed { index, option ->
                val on = index in state.selected
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, if (on) Teal else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        .background(if (on) Teal.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable(enabled = !state.sending) { viewModel.select(index) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    if (question.kind == QuestionKind.MULTI) {
                        Checkbox(checked = on, onCheckedChange = { viewModel.select(index) })
                    } else {
                        RadioButton(selected = on, onClick = { viewModel.select(index) })
                    }
                    Text(option, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp))
                }
            }
        }

        // Bez „Wstecz” (decyzja 2026-11-28): odpowiedź idzie na serwer od razu.
        Button(
            onClick = viewModel::confirm,
            enabled = !state.sending && state.selected.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                when {
                    state.sending -> "Zapisuję…"
                    attempt.answered + 1 == attempt.total -> "Zatwierdź i zakończ"
                    else -> "Zatwierdź i dalej"
                },
            )
        }
    }
}

// ── 05 Przerwany test ────────────────────────────────────────────────────────

@Composable
private fun VoidedStep(state: LessonViewModel.UiState, viewModel: LessonViewModel) {
    val player = state.player ?: return
    val info = player.lastInterrupted
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Test został przerwany", style = MaterialTheme.typography.titleMedium)
        info?.let {
            Text(
                "Pytanie ${it.answered + 1} z ${it.total}" + (formatDate(it.at)?.let { d -> " · $d" } ?: ""),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        NoteCard(Red600, "To podejście nie liczy się do wyniku") {
            Text(
                "Odpowiedzi z tego podejścia przepadają. Nie wlicza się ani do oblanych, ani do rankingu.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Card {
            RuleRow("✕", "Podejście unieważnione")
            RuleRow("⇄", "Następny start losuje nowy zestaw pytań")
            RuleRow("${player.lesson.secondsPerQuestion}s", "Zasady bez zmian: bez cofania")
        }
        if (!player.testLocked) {
            NoteCard(SyncBlue, "Film nie przepada") {
                Text("Obejrzany film zostaje zaliczony. Możesz od razu wrócić do testu.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(4.dp))
        Button(onClick = viewModel::showRules, enabled = !player.testLocked, modifier = Modifier.fillMaxWidth()) {
            Text("Nowy test")
        }
        OutlinedButton(onClick = viewModel::backToVideo, modifier = Modifier.fillMaxWidth()) { Text("Obejrzyj film") }
    }
}

// ── 06/07 Wynik ──────────────────────────────────────────────────────────────

@Composable
private fun ResultStep(
    state: LessonViewModel.UiState,
    viewModel: LessonViewModel,
    onBack: () -> Unit,
    onCertificate: () -> Unit,
) {
    val result = state.attempt?.result ?: return
    val accent = if (result.passed) EkotakGreen else Red600

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = accent.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(20.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("${result.score}%", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = accent)
                Text(
                    buildString {
                        append("${result.correctCount} z ${result.total} poprawnych")
                        if (result.criticalTotal > 0) append(" · krytyczne ${result.criticalCorrect} z ${result.criticalTotal}")
                        append(" · czas ${formatClock(result.durationSec)}")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    when {
                        result.passed -> "Zaliczone"
                        result.score >= result.passThreshold -> "Niezaliczone — błąd w pytaniu krytycznym"
                        else -> "Niezaliczone — wymagane ${result.passThreshold}%"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        if (state.review.isNotEmpty()) {
            Label("Do powtórki — obejrzyj fragmenty")
            state.review.forEach { item ->
                Card {
                    Text(item.prompt, style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (item.critical) Pill("krytyczne", Red600)
                        if (item.late) Pill("po czasie", Orange600)
                        Spacer(Modifier.weight(1f))
                        item.fromSec?.let { sec ->
                            TextButton(onClick = { viewModel.jumpTo(sec) }) { Text("▶ ${formatClock(sec)}") }
                        }
                    }
                }
            }
        }

        if (!result.passed && result.assignmentPassed) {
            NoteCard(SyncBlue, "Szkolenie zostaje zaliczone") {
                Text(
                    "To podejście liczy się tylko do średniej w rankingu.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        } else if (!result.passed) {
            NoteCard(Orange600, "Oblane ${((result.failStreak - 1).coerceAtLeast(0) % 3) + 1} z 3") {
                Text(
                    if (result.managerNotified) {
                        "Kierownik dostał informację o 3 oblanych podejściach. Możesz próbować od razu."
                    } else {
                        "Po 3 oblanych podejściach kierownik dostaje informację. Możesz próbować od razu."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        } else {
            InfoRow("Średnia do rankingu", result.rankScore?.let { "$it% · ${formatClock(result.rankDurationSec ?: 0)}" } ?: "—")
            InfoRow("Liczone podejścia", "${result.attemptsCounted}")
            result.expiresAt?.let { InfoRow("Ważne do", formatDayOrDash(it)) }
            NoteCard(SyncBlue, "Chcesz wyżej w rankingu?") {
                Text(
                    "Możesz powtarzać test bez przerwy. Słabsze podejście też obniży średnią.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Spacer(Modifier.height(4.dp))
        if (result.passed) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = viewModel::showRules, modifier = Modifier.weight(1f)) { Text("Popraw wynik") }
                Button(onClick = onCertificate, modifier = Modifier.weight(1f)) { Text("Certyfikat PDF") }
            }
        } else {
            Button(onClick = viewModel::showRules, modifier = Modifier.fillMaxWidth()) { Text("Spróbuj ponownie") }
        }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Wróć do moich szkoleń") }
    }
}

// ── Drobiazgi wspólne ────────────────────────────────────────────────────────

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun NoteCard(color: Color, title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(11.dp),
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            content()
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ChipRow(items: List<String>) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { text ->
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Text(
                    text,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun InfoRow(key: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(key, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Notice(title: String, body: String, actionLabel: String, onAction: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onAction) { Text(actionLabel) }
    }
}

/** „5:00" — czas filmu i testu czyta się na telefonie jako zegar. */
fun formatClock(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** Data ważności w wierszu listy; puste pole daje „—". */
fun formatDayOrDash(iso: String?): String = formatDate(iso) ?: "—"

/**
 * Certyfikat oddany systemowi. `FLAG_GRANT_READ_URI_PERMISSION` jest tu
 * obowiązkowe — bez niego czytnik PDF dostanie `content://`, do którego nie ma prawa.
 */
fun android.content.Context.openPdf(file: File) {
    val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/pdf")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // Bez czytnika PDF nie ma co robić — plik został w pamięci podręcznej.
    }
}

private fun android.content.Context.openLink(url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // Telefon bez przeglądarki — nic sensownego nie da się tu zrobić.
    }
}
