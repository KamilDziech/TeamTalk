package com.ekotak.teamtalk.presentation.learning

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ekotak.teamtalk.data.remote.dto.LearningOverviewDto
import com.ekotak.teamtalk.data.remote.dto.LearningReadingEntryDto
import com.ekotak.teamtalk.data.remote.dto.LearningReadingSetDto
import com.ekotak.teamtalk.presentation.theme.Green600
import com.ekotak.teamtalk.presentation.theme.Orange600
import com.ekotak.teamtalk.presentation.theme.Red600

/** Moduł nauki albo przypomnienia: pytania i odpowiedzi tylko do czytania. */
@Composable
fun StudyContent(study: LearningViewModel.StudyUi, waiting: Int, viewModel: LearningViewModel) {
    BackHandler { viewModel.closeStudy() }
    val set = study.set
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            TextButton(onClick = { viewModel.closeStudy() }) { Text("Zamknij") }
            Spacer(Modifier.weight(1f))
            if (set != null && study.at < set.entries.size) {
                Text("${set.title}: ${study.at + 1} z ${set.entries.size}", style = MaterialTheme.typography.titleSmall)
            }
        }
        if (set == null) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (study.error == null) {
                    Muted("Otwieram naukę…")
                } else {
                    Note(study.error, Red600)
                    OutlinedButton(onClick = { viewModel.openStudy(study.key) }) { Text("Spróbuj ponownie") }
                }
            }
            return@Column
        }
        // Następne pytanie wjeżdża od dołu, poprzednie od góry.
        AnimatedContent(
            targetState = study.at,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                slideInVertically { it * dir } togetherWith slideOutVertically { -it * dir }
            },
            label = "nauka",
        ) { at ->
            val entry = set.entries.getOrNull(at)
            if (entry == null) {
                Finish(set, study.result, waiting, viewModel)
            } else {
                // Karty przeczytane w tym wejściu odblokowują się same; zapis nie może ich przestawić.
                val slides = remember(entry.itemId) { slidesOf(entry, viewModel) }
                Reel(
                    slides = slides,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                    onComplete = { viewModel.markRead(entry.itemId) },
                    onNext = { viewModel.studyTo(at + 1) },
                    onBack = if (at > 0) ({ viewModel.studyTo(at - 1) }) else null,
                    nextLabel = if (at == set.entries.lastIndex) "Zakończ" else "Następne pytanie",
                )
            }
        }
    }
}

private fun slidesOf(e: LearningReadingEntryDto, viewModel: LearningViewModel): List<ReelSlide> {
    val gated = !e.read
    val question = ReelSlide("question") { _, _ ->
        TextSlide {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Muted(e.nodeName, Modifier.weight(1f))
                if (e.changeNote != null) Tag("ZMIANA", Orange600)
            }
            Text(e.prompt, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            QuestionPicture(e, viewModel::photo)
            e.known?.let { if (it) Note("W teście: odpowiedź dobra", Green600) else Note("W teście: odpowiedź błędna", Red600) }
            e.changeNote?.let { Note("Co się zmieniło: $it") }
        }
    }
    val open = "Zobacz odpowiedź"
    val choice = e.options.isNotEmpty()
    val options = ReelSlide("options", if (gated) Gate.TIME else null, open) { _, _ ->
        TextSlide {
            if (e.kind == "order") {
                Lead("Prawidłowa kolejność")
                OptionTexts(e, e.correct, viewModel::photo)
                return@TextSlide
            }
            Lead(if (e.multi) "Poprawne odpowiedzi" else "Poprawna odpowiedź")
            e.options.forEach { o ->
                val right = o.id in e.correct
                OptionRow(o, viewModel, mark = if (right) Green600 else null, note = "poprawna".takeIf { right })
            }
        }
    }
    val cards = e.cards.mapIndexed { i, c -> cardSlide(c, gated, viewModel, open.takeIf { i == 0 && !choice }) }
    return listOf(question) + listOf(options).filter { choice } + cards
}

@Composable
private fun Finish(set: LearningReadingSetDto, result: LearningOverviewDto?, waiting: Int, viewModel: LearningViewModel) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    if (result == null) {
        LearningCard {
            Lead(if (waiting > 0) "Zapisuję naukę" else "Sprawdzam postęp")
            Muted("Bez internetu nauka zostaje na telefonie i zapisze się sama po powrocie połączenia.")
            OutlinedButton(onClick = { viewModel.closeStudy() }, modifier = Modifier.fillMaxWidth()) { Text("Zamknij") }
        }
        return@Column
    }
    val t = result.trainings.firstOrNull { it.nodeId == set.nodeId }
    if (t == null) {
        val more = result.reminders.count
        Lead("Przypomnienia przeczytane")
        Muted(if (more > 0) "Na dziś ${plural(more, "zostało", "zostały", "zostało")} jeszcze ${questions(more)}." else "Na dziś to wszystko.")
        Button(onClick = { viewModel.closeStudy() }, modifier = Modifier.fillMaxWidth()) { Text("Wróć do nauki") }
        return@Column
    }
    val all = t.modulesRead == t.modules.size
    val unlocked = t.test.status == "retest"
    Muted(t.nodeName)
    Text(
        "${t.modulesRead} z ${t.modules.size}",
        fontSize = 56.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
    )
    Lead(if (all) "Cała nauka przeczytana" else "${set.title} przeczytany")
    if (unlocked) Text("Test jest odblokowany.", style = MaterialTheme.typography.bodyLarge)
    if (t.test.status == "failed") Muted("Test odblokuje się po przeczytaniu wszystkich modułów.")
    if (all) {
        LearningCard {
            Text("Kiedy wrócą pytania", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Muted("Dobrze w teście: za 6 miesięcy.")
            Muted("Źle w teście: po 1, 3, 7, 30 i 90 dniach, potem co 6 miesięcy.")
        }
    }
    if (unlocked) {
        Button(onClick = { viewModel.closeStudy(LearningView.TEST) }, modifier = Modifier.fillMaxWidth()) { Text("Zrób test") }
        OutlinedButton(onClick = { viewModel.closeStudy() }, modifier = Modifier.fillMaxWidth()) { Text("Później") }
    } else {
        Button(onClick = { viewModel.closeStudy() }, modifier = Modifier.fillMaxWidth()) { Text("Wróć do nauki") }
    }
}
