package com.ekotak.teamtalk.presentation.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ekotak.teamtalk.data.remote.dto.LearningAnswerDto
import com.ekotak.teamtalk.data.remote.dto.LearningHistoryRowDto
import com.ekotak.teamtalk.data.remote.dto.LearningQuestion
import com.ekotak.teamtalk.data.remote.dto.LearningReviewDto
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import com.ekotak.teamtalk.presentation.theme.Red600

/** Odpowiedź z testu w historii: pytanie, karty technologa i wynik ze zgłoszeniem. */
@Composable
fun AnswerReel(row: LearningHistoryRowDto, viewModel: LearningViewModel, modifier: Modifier = Modifier) = Reel(
    slides = listOf(
        ReelSlide("question") { _, _ ->
            TextSlide {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Muted(row.nodeName, Modifier.weight(1f))
                    if (row.retired) Tag("Wycofane")
                }
                Text(row.prompt, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                QuestionPicture(row, viewModel::photo)
                row.options.forEach { OptionRow(it, viewModel) }
                row.review.changeNote?.let { Note("Co się zmieniło: $it") }
            }
        },
    ) + row.review.cards.mapIndexed { i, c -> cardSlide(c, gated = false, viewModel, "Zobacz odpowiedź".takeIf { i == 0 }) } +
        ReelSlide("outcome", open = "Twój wynik") { _, _ ->
            TextSlide { Outcome(row, row.answer, row.review, viewModel) }
        },
    modifier = modifier,
)

@Composable
private fun Outcome(
    question: LearningQuestion,
    answer: LearningAnswerDto,
    review: LearningReviewDto,
    viewModel: LearningViewModel,
) {
    val (title, color) = when {
        answer.status == "pending" -> "Czeka na ocenę" to MaterialTheme.colorScheme.outline
        answer.status == "review" -> "Sprawdza technolog" to MaterialTheme.colorScheme.outline
        answer.passed == true -> "Dobrze" to EkotakGreen
        else -> "Źle" to Red600
    }
    Surface(shape = RoundedCornerShape(10.dp), color = color.copy(alpha = 0.18f), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            if (answer.score != null && question.kind == "open") Text("${answer.score}% zgodności z wzorcem")
        }
    }
    if (question.kind == "order") {
        Labeled("Twoja kolejność") {
            if (answer.choice.isEmpty()) Muted("Bez odpowiedzi") else OptionTexts(question, answer.choice, viewModel::photo)
        }
        Labeled("Prawidłowa kolejność") { OptionTexts(question, review.correct, viewModel::photo) }
    } else if (question.options.isNotEmpty()) {
        question.options.forEach { o ->
            val right = o.id in review.correct
            val mine = o.id in answer.choice
            OptionRow(
                o,
                viewModel,
                mark = if (right) EkotakGreen else if (mine) Red600 else null,
                note = listOfNotNull("poprawna".takeIf { right }, "Twój wybór".takeIf { mine })
                    .joinToString(", ").ifEmpty { null },
            )
        }
    } else {
        Labeled("Twoja odpowiedź") {
            if (answer.mode == "skip") Muted("Bez odpowiedzi") else Text(answer.text, style = MaterialTheme.typography.bodyLarge)
        }
    }
    if (review.points.isNotEmpty()) {
        Labeled("Co powinno paść") {
            review.points.forEach { p ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (p.met) {
                        true -> Text("✓", color = EkotakGreen, fontWeight = FontWeight.Bold)
                        false -> Text("✗", color = Red600, fontWeight = FontWeight.Bold)
                        null -> Text("•")
                    }
                    Text(p.text, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
    review.disqualifier?.let { Note("Ten błąd oblewa odpowiedź: $it", Red600) }
    AppealBox(answer, viewModel)
}

@Composable
fun Labeled(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        content()
    }
}
