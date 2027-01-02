package com.ekotak.teamtalk.presentation.learning

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ekotak.teamtalk.data.remote.dto.LearningCardDto
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import kotlinx.coroutines.launch

class ReelSlide(
    val key: String,
    /** Podpis pod kropkami na planszy przed tą. */
    val open: String? = null,
    val content: @Composable (active: Boolean) -> Unit,
)

/** Plansze przewijane w bok jak karuzela na Instagramie: kropki na dole, pod nimi co dalej. */
@Composable
fun Reel(
    slides: List<ReelSlide>,
    modifier: Modifier = Modifier,
    /** Film gra tylko w karuzeli, która jest na ekranie. */
    active: Boolean = true,
    /** Dotarto do ostatniej planszy. */
    onComplete: () -> Unit = {},
    onNext: (() -> Unit)? = null,
    nextLabel: String = "Następne pytanie",
    /** Pasek ikon pod planszą, ten sam na każdej. */
    bar: @Composable () -> Unit = {},
) {
    val pager = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()
    val at = pager.currentPage
    val last = at == slides.lastIndex
    val complete by rememberUpdatedState(onComplete)
    LaunchedEffect(last, active) { if (last && active) complete() }

    Column(modifier.fillMaxSize()) {
        HorizontalPager(pager, Modifier.weight(1f), key = { slides[it].key }) { page ->
            slides[page].content(active && pager.settledPage == page)
        }
        bar()
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp)
                .semantics { contentDescription = "Plansza ${at + 1} z ${slides.size}" },
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(slides.size) { i ->
                val color by animateColorAsState(
                    if (i == at) EkotakGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f),
                    label = "kropka",
                )
                Box(Modifier.size(if (i == at) 9.dp else 7.dp).background(color, CircleShape))
            }
        }
        // Stała wysokość, żeby plansza nie podskakiwała, gdy podpis znika.
        Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
            val color = MaterialTheme.colorScheme.onSurface
            if (!last) {
                TextButton(onClick = { scope.launch { pager.animateScrollToPage(at + 1) } }) {
                    Text("${slides[at + 1].open ?: "Dalej"} →", color = color)
                }
            } else if (onNext != null) {
                TextButton(onClick = onNext) { Text("↑ $nextLabel", color = color, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

/** Plansza odpowiedzi: film albo grafika, także z tekstem pod spodem, sam tekst albo odpowiedź wzorcowa. */
fun cardSlide(card: LearningCardDto, viewModel: LearningViewModel, open: String? = null) =
    ReelSlide(card.id, open) { active -> CardSlide(card, active, viewModel) }

@Composable
fun TextSlide(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

/** Plansza nauki bez ramki, treść na środku ekranu; dłuższą można przewinąć. */
@Composable
fun CenterSlide(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
    content = content,
)

private val PICTURE_MIN = 112.dp
private val PICTURE_GAP = 24.dp

/**
 * Plansza pytania: zdjęcie dostaje wysokość, która zostaje po tekście i odpowiedziach, od [PICTURE_MIN] do [maxPicture].
 * Przewijanie zostaje na pytania, które nie mieszczą się nawet z najmniejszym zdjęciem.
 */
@Composable
fun PictureSlide(
    maxPicture: Dp,
    picture: @Composable () -> Unit,
    above: @Composable ColumnScope.() -> Unit,
    below: @Composable ColumnScope.() -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val screen = maxHeight - 16.dp
    Layout(
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(PICTURE_GAP), content = above)
            Box { picture() }
            Column(verticalArrangement = Arrangement.spacedBy(PICTURE_GAP), content = below)
        },
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
    ) { (top, middle, bottom), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = PICTURE_GAP.roundToPx()
        val first = top.measure(loose)
        val last = bottom.measure(loose)
        val gaps = if (last.height > 0) gap * 2 else gap
        val room = (screen.roundToPx() - first.height - last.height - gaps)
            .coerceIn(PICTURE_MIN.roundToPx(), maxPicture.roundToPx())
        val image = middle.measure(loose.copy(maxHeight = room))
        // Pytanie bez zdjęcia nie zostawia po nim podwójnego odstępu.
        val parts = listOf(first, image, last).filter { it.height > 0 }
        val total = parts.sumOf { it.height } + gap * (parts.size - 1).coerceAtLeast(0)
        val height = maxOf(total, screen.roundToPx())
        layout(constraints.maxWidth, height) {
            var y = (height - total) / 2
            parts.forEach {
                it.placeRelative(0, y)
                y += it.height + gap
            }
        }
    }
}

@Composable
private fun CardSlide(card: LearningCardDto, active: Boolean, viewModel: LearningViewModel) {
    val reel = card.reel
    val photo = card.photo
    if (card.model) {
        CenterSlide { ModelAnswer(card.text) }
        return
    }
    if (reel == null && photo == null) {
        CenterSlide { Text(card.text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium) }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        // Tekst nie zabiera filmowi ani grafice więcej niż 40% planszy; dłuższy przewija się w miejscu.
        val textLimit = maxHeight * 0.4f
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (reel != null) {
                    if (active) ReelVideo(reel.id, viewModel::streamHeaders)
                } else if (photo != null) {
                    CardPhoto(photo, card.text.ifEmpty { "Zdjęcie do pytania" }, viewModel::photo)
                }
            }
            if (card.text.isNotEmpty()) {
                Text(
                    card.text,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.fillMaxWidth().heightIn(max = textLimit).verticalScroll(rememberScrollState()).padding(16.dp),
                )
            }
            if (reel?.kind == "ai") {
                Text(
                    "Film przygotowany przez AI",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun ModelAnswer(text: String) = Surface(
    shape = RoundedCornerShape(14.dp),
    color = EkotakGreen.copy(alpha = 0.14f),
    border = BorderStroke(2.dp, EkotakGreen),
    modifier = Modifier.fillMaxWidth(),
) {
    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Odpowiedź wzorcowa", style = MaterialTheme.typography.bodyMedium)
        if (text.length > 80 || '•' in text) {
            ModelText(text, MaterialTheme.typography.titleMedium)
        } else {
            Text(text, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
    }
}
