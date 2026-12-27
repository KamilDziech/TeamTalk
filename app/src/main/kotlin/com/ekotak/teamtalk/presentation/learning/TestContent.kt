package com.ekotak.teamtalk.presentation.learning

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import com.ekotak.teamtalk.data.remote.dto.LearningTestStepDto
import com.ekotak.teamtalk.presentation.theme.Red600

/**
 * Test na wejściu: pytania po jednym, bez wyniku po drodze. Wymaga połączenia,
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
            TextButton(onClick = close) { Text(if (step?.finished == true) "Zakończ" else "Przerwij") }
            Spacer(Modifier.weight(1f))
            if (step != null && question != null) {
                Text("Test, ${step.answered + 1} z ${step.total}", style = MaterialTheme.typography.titleSmall)
            }
        }
        // Klucz: każde pytanie zaczyna się od góry ekranu.
        key(question?.entryId) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (step != null && !step.finished) {
                    Bar(known = if (step.total == 0) 0f else step.answered.toFloat() / step.total)
                }
                test.error?.let {
                    Note(it, Red600)
                    OutlinedButton(onClick = viewModel::retryTest, enabled = !state.busy) { Text("Spróbuj ponownie") }
                }
                when {
                    step == null -> if (test.error == null) Muted("Otwieram test…")
                    question != null -> QuestionForm(
                        question = question,
                        nodeName = step.nodeName,
                        state = state,
                        viewModel = viewModel,
                        enabled = !state.busy && test.error == null,
                        secondsLeft = test.left,
                    )
                    step.finished -> TestOutcome(step, viewModel::closeTest)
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

@Composable
private fun TestOutcome(step: LearningTestStepDto, onClose: () -> Unit) = LearningCard {
    val correct = step.correct
    if (step.passed == null || correct == null) {
        Lead("Test skończony, trwa ocena")
        Muted("Wynik pojawi się tutaj, zwykle po kilku sekundach. Możesz zamknąć ekran. Naukę możesz zacząć od razu.")
    } else {
        Lead(if (step.passed) "Test zdany" else "Test niezdany")
        Text("${if (step.total == 0) 0 else correct * 100 / step.total}%", fontSize = 60.sp, fontWeight = FontWeight.Bold)
        Text("Poprawne odpowiedzi: $correct z ${step.total}. Test zdaje się od 90%.", style = MaterialTheme.typography.bodyLarge)
        Muted(
            if (step.passed) {
                "Teraz nauka. Każde pytanie zobaczysz jeszcze co najmniej raz. Szkolenie zaliczysz, gdy na każde " +
                    "odpowiesz dobrze dwa razy pod rząd."
            } else {
                "Teraz nauka. Kolejny test odblokuje się, gdy na każde pytanie odpowiesz w nauce dobrze choć raz."
            },
        )
    }
    Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Przejdź do nauki") }
}
