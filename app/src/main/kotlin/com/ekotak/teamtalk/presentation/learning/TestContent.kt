package com.ekotak.teamtalk.presentation.learning

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ekotak.teamtalk.data.remote.dto.LearningResultDto
import com.ekotak.teamtalk.data.remote.dto.LearningTestStepDto
import com.ekotak.teamtalk.presentation.theme.Green600
import com.ekotak.teamtalk.presentation.theme.Red600

/**
 * Test: pytania po jednym, bez wyniku po drodze. Wymaga połączenia,
 * bo serwer pilnuje, żeby pytanie zostawione bez odpowiedzi nie wróciło.
 */
@Composable
fun TestContent(state: LearningViewModel.UiState, viewModel: LearningViewModel) {
    val test = state.test ?: return
    val step = test.step
    val question = step?.question
    var leaving by remember { mutableStateOf(false) }
    val close = { if (question != null) leaving = true else viewModel.closeTest() }
    BackHandler(onBack = close)

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            TextButton(onClick = close) { Text(if (step?.finished == true) "Zamknij" else "Przerwij") }
            Spacer(Modifier.weight(1f))
            if (step != null && question != null) {
                Text("Pytanie ${step.answered + 1} z ${step.total}", style = MaterialTheme.typography.titleSmall)
            }
        }
        if (step?.finished == true) {
            Results(test, step, state.busy, viewModel)
            return@Column
        }
        // Klucz: każde pytanie zaczyna się od góry ekranu.
        key(question?.entryId) {
            val scroll = rememberScrollState()
            Column(
                Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (step != null) {
                    Bar(step.answered, step.total)
                }
                test.error?.let {
                    Note(it, Red600)
                    OutlinedButton(onClick = viewModel::retryTest, enabled = !state.busy) { Text("Spróbuj ponownie") }
                }
                if (step == null && test.error == null) Muted("Otwieram test…")
                if (step != null && question != null) {
                    QuestionForm(
                        question = question,
                        nodeName = step.nodeName,
                        state = state,
                        viewModel = viewModel,
                        enabled = !state.busy && test.error == null,
                        secondsLeft = test.left ?: question.leftSec,
                        limitSec = question.limitSec,
                        scroll = scroll,
                    )
                }
            }
        }
    }

    if (leaving) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text("Przerwać test?") },
            text = { Text("To pytanie będzie liczone jako błędne. Resztę dokończysz później.") },
            confirmButton = {
                TextButton(onClick = {
                    leaving = false
                    viewModel.closeTest()
                }) { Text("Przerwij") }
            },
            dismissButton = { TextButton(onClick = { leaving = false }) { Text("Wróć do testu") } },
        )
    }
}

private enum class ResultFilter(val label: String) { ALL("Wszystkie"), WRONG("Błędne"), RIGHT("Zaliczone") }

/** Wynik, a pod nim wszystkie odpowiedzi: własna i wzorcowa. */
@Composable
private fun Results(
    test: LearningViewModel.TestUi,
    step: LearningTestStepDto,
    busy: Boolean,
    viewModel: LearningViewModel,
) {
    var filter by remember { mutableStateOf(ResultFilter.ALL) }
    val rows = test.results
    val wrong = rows.orEmpty().filter { it.answer.passed == false }
    val right = rows.orEmpty().filter { it.answer.passed == true }
    val shown = when (filter) {
        ResultFilter.ALL -> rows.orEmpty()
        ResultFilter.WRONG -> wrong
        ResultFilter.RIGHT -> right
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TestOutcome(step, busy, { viewModel.startTest(test.nodeId) }, viewModel::closeTest)
            }
        }
        (test.error ?: test.resultsError)?.let {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Note(it, Red600)
                    OutlinedButton(onClick = if (test.error != null) viewModel::retryTest else viewModel::loadResults, enabled = !busy) {
                        Text("Spróbuj ponownie")
                    }
                }
            }
        }
        if (rows == null) {
            if (test.resultsError == null) item { Muted("Wczytuję odpowiedzi…") }
            return@LazyColumn
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ResultFilter.entries.forEach { f ->
                    val n = when (f) {
                        ResultFilter.ALL -> rows.size
                        ResultFilter.WRONG -> wrong.size
                        ResultFilter.RIGHT -> right.size
                    }
                    FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text("${f.label} $n") })
                }
            }
        }
        if (shown.isEmpty()) {
            item { Muted(if (filter == ResultFilter.WRONG) "Nie masz błędnych odpowiedzi." else "Nie masz tu odpowiedzi.") }
        }
        items(shown, key = { it.no }) { ResultRow(it, viewModel) }
    }
}

@Composable
private fun ResultRow(row: LearningResultDto, viewModel: LearningViewModel) = LearningCard {
    val answer = row.answer
    val (label, color) = when {
        answer.status == "pending" -> "Czeka na ocenę" to MaterialTheme.colorScheme.onSurfaceVariant
        answer.passed == null -> "Sprawdza technolog" to MaterialTheme.colorScheme.onSurfaceVariant
        answer.passed -> "✓ Zaliczona" to Green600
        else -> "✕ Błędna" to Red600
    }
    Text("${row.no}. ${row.prompt}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = color)
    Labeled("Twoja odpowiedź") {
        when {
            answer.mode == "skip" -> Text("Nie wiem", style = MaterialTheme.typography.bodyLarge)
            row.kind == "open" -> Text(answer.text, style = MaterialTheme.typography.bodyLarge)
            else -> OptionTexts(row, answer.choice, viewModel::photo)
        }
    }
    Labeled("Odpowiedź wzorcowa") {
        if (row.kind == "open") {
            Text(row.modelAnswer, style = MaterialTheme.typography.bodyLarge)
        } else {
            OptionTexts(row, row.correct, viewModel::photo)
        }
    }
    AppealBox(answer, viewModel)
}

@Composable
private fun TestOutcome(step: LearningTestStepDto, busy: Boolean, onRestart: () -> Unit, onClose: (LearningView) -> Unit) {
    val passed = step.passed
    if (passed == null) {
        LearningCard {
            step.outcome?.let { Tag(if (it) "Zaliczony" else "Niezaliczony", if (it) Green600 else Red600) }
            Lead(if (step.waiting > 0) "Test skończony, trwa ocena" else "Test skończony, sprawdza technolog")
            Muted(
                if (step.waiting > 0) {
                    "Wynik pojawi się tutaj, zwykle po kilku sekundach. Możesz zamknąć ekran i wrócić później."
                } else {
                    "Do decyzji technologa: ${step.reviewing} ${plural(step.reviewing, "odpowiedź", "odpowiedzi", "odpowiedzi")}. " +
                        "Potem zobaczysz dokładny wynik."
                },
            )
        }
        return
    }
    val color = if (passed) Green600 else Red600
    val speed = step.speed ?: 0
    val points = step.points ?: 0
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Muted(step.nodeName)
        Text("${step.percent ?: 0}%", fontSize = 64.sp, fontWeight = FontWeight.Bold, color = color)
        Lead(if (passed) "Test zdany" else "Test niezdany")
        Muted(
            "${step.correct ?: 0} z ${step.total} poprawnych." +
                if (passed) "" else " Do zaliczenia potrzeba ${(step.total * PASS_PERCENT + 99) / 100}.",
        )
    }
    if (passed) {
        Note("Masz uprawnienie: ${step.nodeName}", Green600)
    } else if (step.stillPassed) {
        Note("Zostaje poprzedni zdany wynik. Nadal masz uprawnienie.", Green600)
    } else if (!step.testOnly) {
        val parts = (step.total + MODULE_SIZE - 1) / MODULE_SIZE
        LearningCard {
            Text("Test jest zablokowany", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Muted("Przeczytaj w Nauce $parts ${plural(parts, "moduł", "moduły", "modułów")}. Możesz zrobić wszystko dziś i od razu wrócić do testu.")
        }
    }
    LearningCard {
        PointsRow("Wynik (do 80)", points - speed)
        PointsRow("Szybkość (do 20)", speed)
        PointsRow("Punkty za ten test", points)
    }
    val study = { onClose(LearningView.STUDY) }
    val ranking = { onClose(LearningView.RANKING) }
    if (step.testOnly) {
        if (!passed) {
            Button(onClick = onRestart, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (busy) "Otwieram…" else "Zacznij od nowa")
            }
        }
        OutlinedButton(onClick = ranking, modifier = Modifier.fillMaxWidth()) { Text("Zobacz ranking") }
        return
    }
    Button(onClick = if (passed) ranking else study, modifier = Modifier.fillMaxWidth()) {
        Text(if (passed) "Zobacz ranking" else "Przejdź do nauki")
    }
    OutlinedButton(onClick = if (passed) study else ranking, modifier = Modifier.fillMaxWidth()) {
        Text(if (passed) "Przejdź do nauki" else "Zobacz ranking")
    }
}

@Composable
private fun PointsRow(label: String, value: Int) = Row {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    Text("$value", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
}
