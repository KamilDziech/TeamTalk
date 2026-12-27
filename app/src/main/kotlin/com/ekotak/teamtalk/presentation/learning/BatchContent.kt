package com.ekotak.teamtalk.presentation.learning

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ekotak.teamtalk.data.remote.dto.LearningBatchDto
import com.ekotak.teamtalk.presentation.theme.Red600

/** Paczka: najpierw wszystkie pytania, potem wszystkie odpowiedzi jak rolki i podsumowanie. */
@Composable
fun BatchContent(state: LearningViewModel.UiState, viewModel: LearningViewModel) {
    val batch = state.batch ?: return
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            TextButton(onClick = viewModel::closeBatch) { Text(if (batch.status == "open") "Przerwij" else "Zakończ") }
            Spacer(Modifier.weight(1f))
            Text(
                when {
                    batch.status == "expired" -> ""
                    batch.status == "open" -> "Pytanie ${(state.answered + 1).coerceAtMost(state.total)} z ${state.total}"
                    state.reviewAt < state.total -> "Odpowiedź ${state.reviewAt + 1} z ${state.total}"
                    else -> "Podsumowanie"
                },
                style = MaterialTheme.typography.titleSmall,
            )
        }
        when (batch.status) {
            "expired" -> Page { Expired(state.busy, viewModel::start) }
            "done" -> Answers(state, batch, viewModel)
            else -> Questions(state, viewModel)
        }
    }
}

@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    content = content,
)

@Composable
private fun Questions(state: LearningViewModel.UiState, viewModel: LearningViewModel) {
    val current = state.current
    // Klucz: każde pytanie zaczyna się od góry ekranu.
    key(current?.id) {
        Page {
            Bar(known = if (state.total == 0) 0f else state.answered.toFloat() / state.total)
            state.error?.let { Note(it, Red600) }
            when {
                current != null -> QuestionForm(
                    question = current,
                    nodeName = current.nodeName,
                    state = state,
                    viewModel = viewModel,
                    enabled = !state.busy,
                    changed = current.changed,
                )
                state.waiting > 0 -> LearningCard {
                    Lead("Wysyłam odpowiedzi")
                    Muted(
                        "${state.waiting} " + plural(
                            state.waiting,
                            "odpowiedź jest zapisana",
                            "odpowiedzi są zapisane",
                            "odpowiedzi jest zapisanych",
                        ) + " na telefonie. Bez internetu wyślą się po jego powrocie. Potem zobaczysz odpowiedzi.",
                    )
                }
                else -> LearningCard {
                    Muted(if (state.error == null) "Przygotowuję odpowiedzi…" else "Nie udało się wczytać odpowiedzi.")
                    if (!state.busy) {
                        Button(onClick = { viewModel.reloadReview() }) { Text("Spróbuj ponownie") }
                    }
                }
            }
        }
    }
}

/** Odpowiedzi jedna pod drugą: następna wjeżdża od dołu, poprzednia od góry. */
@Composable
private fun Answers(state: LearningViewModel.UiState, batch: LearningBatchDto, viewModel: LearningViewModel) {
    AnimatedContent(
        targetState = state.reviewAt,
        transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            slideInVertically { it * dir } togetherWith slideOutVertically { -it * dir }
        },
        label = "odpowiedzi",
    ) { at ->
        val entry = batch.entries.getOrNull(at)
        val answer = entry?.answer
        val review = entry?.review
        if (entry != null && answer != null && review != null) {
            AnswerReel(
                question = entry,
                nodeName = entry.nodeName,
                answer = answer,
                review = review,
                viewModel = viewModel,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                changed = entry.changed,
                onNext = { viewModel.reviewTo(at + 1) },
                onBack = if (at > 0) ({ viewModel.reviewTo(at - 1) }) else null,
                nextLabel = if (at == batch.entries.lastIndex) "Podsumowanie" else "Następne pytanie",
            )
        } else {
            Page {
                state.error?.let { Note(it, Red600) }
                Summary(state, batch, viewModel)
            }
        }
    }
}

@Composable
private fun Expired(busy: Boolean, onStart: () -> Unit) = LearningCard {
    Lead("Ta paczka jest z poprzedniego dnia")
    Muted("Pytania bez odpowiedzi wrócą w nowej paczce.")
    Button(onClick = onStart, enabled = !busy) { Text("Nowa paczka") }
}

@Composable
private fun Summary(state: LearningViewModel.UiState, batch: LearningBatchDto, viewModel: LearningViewModel) {
    val passed = batch.entries.count { it.answer?.passed == true }
    val back = batch.entries.count { it.answer?.passed == false && it.answer.appeal != "pending" }
    val waiting = batch.entries.size - passed - back
    val today = state.today
    LearningCard {
        Lead("Paczka ukończona")
        SummaryRow("Zaliczone", passed)
        SummaryRow("Wrócą w następny dzień roboczy", back)
        if (waiting > 0) SummaryRow("Czekają na ocenę", waiting)
        val early = today != null && today.nextSize == 0 && today.earlySize > 0
        val more = early || (today?.nextSize ?: 0) > 0
        if (today != null) {
            Muted(
                if (early) {
                    "Na dziś wszystko. Możesz powtórzyć pytania przed terminem. Dobra odpowiedź nie zmieni terminu, " +
                        "zła przywróci pytanie do nauki."
                } else if (more) {
                    "Możesz zrobić następną paczkę, jest dobrowolna. W najbliższych 7 dniach " +
                        plural(today.nextWeek, "wróci", "wrócą", "wróci") + " ${today.nextWeek} " +
                        plural(today.nextWeek, "powtórka", "powtórki", "powtórek") + "."
                } else {
                    "Na dziś wszystko. Kolejne powtórki pojawią się w swoim terminie."
                },
            )
        }
        if (more) {
            Button(onClick = viewModel::start, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                Text("Zrób następną paczkę")
            }
            OutlinedButton(onClick = viewModel::closeBatch, modifier = Modifier.fillMaxWidth()) { Text("Zakończ") }
        } else {
            Button(onClick = viewModel::closeBatch, modifier = Modifier.fillMaxWidth()) { Text("Zakończ") }
        }
    }
    today?.assignments?.takeIf { it.isNotEmpty() }?.let { list ->
        Text("Moje działy", style = MaterialTheme.typography.titleMedium)
        list.forEach { ProgressRow(it, today.day) }
    }
}

@Composable
private fun SummaryRow(label: String, value: Int) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    Text("$value", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
}
