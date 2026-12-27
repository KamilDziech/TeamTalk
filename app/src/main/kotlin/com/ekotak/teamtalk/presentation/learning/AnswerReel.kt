package com.ekotak.teamtalk.presentation.learning

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.ekotak.teamtalk.data.remote.dto.LearningAnswerDto
import com.ekotak.teamtalk.data.remote.dto.LearningCardDto
import com.ekotak.teamtalk.data.remote.dto.LearningQuestion
import com.ekotak.teamtalk.data.remote.dto.LearningReviewDto
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import com.ekotak.teamtalk.presentation.theme.Orange600
import com.ekotak.teamtalk.presentation.theme.Red600
import kotlinx.coroutines.launch

/** Tyle ruchu palca to już przesunięcie, a nie dotknięcie. */
private val SWIPE = 56.dp

/**
 * Odpowiedź jak rolka: karta pytania, w prawo karty technologa, na końcu wynik.
 * W górę do następnego pytania można przejść dopiero z karty wyniku.
 * Bez [onNext] to pojedyncza odpowiedź z historii.
 */
@Composable
fun AnswerReel(
    question: LearningQuestion,
    nodeName: String,
    answer: LearningAnswerDto,
    review: LearningReviewDto,
    viewModel: LearningViewModel,
    modifier: Modifier = Modifier,
    changed: Boolean = false,
    retired: Boolean = false,
    onNext: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    nextLabel: String = "Następne pytanie",
) {
    val count = review.cards.size + 2
    val pager = rememberPagerState { count }
    val scope = rememberCoroutineScope()
    val at = pager.currentPage
    val last = at == count - 1
    var hintAt by remember { mutableStateOf<Int?>(null) }
    val go = { page: Int -> scope.launch { pager.animateScrollToPage(page) } }

    // Przewinięcie, którego karta już nie zużyła (jest na samym dole albo górze).
    val up by rememberUpdatedState { if (last) onNext?.invoke() else hintAt = at }
    val down by rememberUpdatedState { onBack?.invoke() }
    val limit = with(LocalDensity.current) { SWIPE.toPx() }
    val vertical = remember(limit) {
        object : NestedScrollConnection {
            private var sum = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (consumed.y != 0f) sum = 0f
                sum += available.y
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val moved = sum
                sum = 0f
                if (moved < -limit) up() else if (moved > limit) down()
                return Velocity.Zero
            }
        }
    }

    Column(
        (if (onNext != null) modifier.nestedScroll(vertical) else modifier).fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(count) { i ->
                Box(
                    Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(99.dp)).background(
                        if (i <= at) EkotakGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f),
                    ),
                )
            }
        }
        HorizontalPager(pager, Modifier.weight(1f), pageSpacing = 12.dp) { page ->
            val card = review.cards.getOrNull(page - 1)
            when {
                page == 0 -> TextSlide {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Muted(nodeName, Modifier.weight(1f))
                        if (changed) Tag("ZMIANA", Orange600)
                        if (retired) Tag("Wycofane")
                    }
                    question.photo?.let { QuestionPhoto(it, viewModel::photo) }
                    Text(question.prompt, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    question.options.forEach { OptionRow(it, viewModel) }
                    review.changeNote?.let { Note("Co się zmieniło: $it") }
                }
                card == null -> TextSlide { Outcome(question, answer, review, viewModel) }
                // Film gra tylko na karcie, na której pager już stoi.
                else -> CardSlide(card, active = pager.settledPage == page, viewModel)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { go(at - 1) }, enabled = at > 0) { Text("Wstecz") }
            Text(
                if (hintAt == at && !last) "Najpierw przejdź w prawo do wyniku" else "",
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            if (!last) {
                Button(onClick = { go(at + 1) }) {
                    Text(if (at == 0) "Zobacz odpowiedź" else if (at == count - 2) "Twój wynik" else "Dalej")
                }
            } else if (onNext != null) {
                Button(onClick = onNext) { Text("↑ $nextLabel") }
            }
        }
    }
}

@Composable
private fun TextSlide(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
private fun CardSlide(card: LearningCardDto, active: Boolean, viewModel: LearningViewModel) {
    val reel = card.reel
    val photo = card.photo
    if (reel == null && photo == null) {
        TextSlide { Text(card.text, style = MaterialTheme.typography.headlineSmall) }
        return
    }
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(Color.Black)
            // Nic tu nie przewija, ale ruch w górę i w dół musi dojść do [AnswerReel].
            .scrollable(rememberScrollableState { 0f }, Orientation.Vertical),
        contentAlignment = Alignment.Center,
    ) {
        if (reel != null) {
            if (active) ReelVideo(reel.id, viewModel::streamHeaders)
        } else if (photo != null) {
            CardPhoto(photo, card.text.ifEmpty { "Zdjęcie z odpowiedzią" }, viewModel::photo)
        }
        val caption = if (reel?.kind == "ai") "Film przygotowany przez AI" else card.text
        if (caption.isNotEmpty()) {
            Text(
                caption,
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.6f)).padding(16.dp),
            )
        }
    }
}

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
    if (question.options.isNotEmpty()) {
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
private fun Labeled(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        content()
    }
}
