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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ekotak.teamtalk.data.remote.dto.LearningCardDto
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Tyle ruchu palca to już przesunięcie, a nie dotknięcie. */
private val SWIPE = 56.dp

/** Tyle karta odpowiedzi musi być na ekranie, żeby można było pójść dalej. */
private const val READ_MS = 3000L

enum class Gate { TIME, VIDEO }

class ReelSlide(
    val key: String,
    /** TIME = 3 sekundy na ekranie, VIDEO = film do końca. */
    val gate: Gate? = null,
    /** Napis na przycisku prowadzącym do tej karty. */
    val open: String? = null,
    val content: @Composable (active: Boolean, release: () -> Unit) -> Unit,
)

/**
 * Karty przewijane w prawo jak rolka. Następnych kart nie ma, dopóki bieżąca nie jest
 * przeczytana, więc nie da się ich przewinąć na zapas. W górę ([onNext]) dopiero od ostatniej.
 */
@Composable
fun Reel(
    slides: List<ReelSlide>,
    modifier: Modifier = Modifier,
    /** Wszystkie karty przeczytane. */
    onComplete: () -> Unit = {},
    onNext: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    nextLabel: String = "Następne pytanie",
) {
    var passed by remember { mutableStateOf(setOf<String>()) }
    var left by remember { mutableLongStateOf(READ_MS) }
    val count = slides.size
    val stop = slides.indexOfFirst { it.gate != null && it.key !in passed }
    val shown by rememberUpdatedState(if (stop == -1) count else stop + 1)
    val pager = rememberPagerState { shown }
    val scope = rememberCoroutineScope()
    val at = pager.currentPage
    val last = at == count - 1
    val current = slides.getOrNull(at)
    val locked = current?.gate != null && current.key !in passed
    var hintAt by remember { mutableStateOf<Int?>(null) }
    val go = { page: Int -> scope.launch { pager.animateScrollToPage(page) } }

    // Liczy się tylko czas, gdy karta naprawdę jest widoczna.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val timed = slides.getOrNull(pager.settledPage)?.takeIf { it.gate == Gate.TIME && it.key !in passed }?.key
    LaunchedEffect(timed) {
        if (timed == null) return@LaunchedEffect
        left = READ_MS
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (left > 0) {
                delay(100)
                left -= 100
            }
            passed = passed + timed
        }
    }
    val complete by rememberUpdatedState(onComplete)
    LaunchedEffect(stop == -1 && last) { if (stop == -1 && last) complete() }

    // Przewinięcie, którego karta już nie zużyła (jest na samym dole albo górze).
    val up by rememberUpdatedState { if (last && !locked) onNext?.invoke() else hintAt = at }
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
                        if (i <= at) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f),
                    ),
                )
            }
        }
        HorizontalPager(pager, Modifier.weight(1f), pageSpacing = 12.dp) { page ->
            // Film gra tylko na karcie, na której pager już stoi.
            slides.getOrNull(page)?.let { s -> s.content(pager.settledPage == page) { passed = passed + s.key } }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { if (at == 0) onBack?.invoke() else go(at - 1) }, enabled = at > 0 || onBack != null) { Text("Wstecz") }
            Text(
                if (hintAt == at && !(last && !locked)) "Najpierw przejdź w prawo wszystkie karty" else "",
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            if (!last || onNext != null) {
                Button(onClick = { if (last) onNext?.invoke() else go(at + 1) }, enabled = !locked) {
                    Text(
                        when {
                            locked && current?.gate == Gate.VIDEO -> "Obejrzyj do końca"
                            locked -> "Dalej za ${((left + 999) / 1000).coerceAtLeast(1)} s"
                            last -> "↑ $nextLabel"
                            else -> slides[at + 1].open ?: "Dalej"
                        },
                    )
                }
            }
        }
    }
}

/** Karta technologa: film, zdjęcie z podpisem albo tekst. */
fun cardSlide(card: LearningCardDto, gated: Boolean, viewModel: LearningViewModel, open: String? = null) = ReelSlide(
    key = card.id,
    gate = if (!gated) null else if (card.reel != null) Gate.VIDEO else Gate.TIME,
    open = open,
) { active, release -> CardSlide(card, active, viewModel, release) }

@Composable
fun TextSlide(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
private fun CardSlide(card: LearningCardDto, active: Boolean, viewModel: LearningViewModel, onEnd: () -> Unit) {
    val reel = card.reel
    val photo = card.photo
    if (reel == null && photo == null) {
        TextSlide { Text(card.text, style = MaterialTheme.typography.headlineSmall) }
        return
    }
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(Color.Black)
            // Nic tu nie przewija, ale ruch w górę i w dół musi dojść do [Reel].
            .scrollable(rememberScrollableState { 0f }, Orientation.Vertical),
        contentAlignment = Alignment.Center,
    ) {
        if (reel != null) {
            if (active) ReelVideo(reel.id, viewModel::streamHeaders, onEnd)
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

