package com.ekotak.teamtalk.presentation.learning

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ekotak.teamtalk.data.remote.dto.LearningQuestion

private val GAP = 8.dp

/** Rozsypanka: dotknięcie dokłada albo cofa, przytrzymanie i przeciągnięcie zmienia kolejność. */
@Composable
fun OrderField(
    question: LearningQuestion,
    order: List<String>,
    enabled: Boolean,
    scroll: ScrollState,
    onPick: (String) -> Unit,
    onMove: (Int, Int) -> Unit,
) {
    val texts = remember(question) { question.options.associate { it.id to it.text } }
    val gap = with(LocalDensity.current) { GAP.toPx() }
    val edge = with(LocalDensity.current) { 140.dp.toPx() }
    val screen = LocalView.current
    val haptic = LocalHapticFeedback.current

    var from by remember { mutableIntStateOf(-1) }
    var finger by remember { mutableFloatStateOf(0f) }
    var moved by remember { mutableFloatStateOf(0f) }
    var startScroll by remember { mutableIntStateOf(0) }
    /** Po przytrzymaniu puszczenie palca nie może cofnąć czynności do puli. */
    var held by remember { mutableStateOf(false) }
    val heights = remember { mutableStateMapOf<String, Int>() }
    val tops = remember { HashMap<String, Float>() }

    val dy = moved + scroll.value - startScroll
    val to = if (from in order.indices) target(order.map { (heights[it] ?: 0).toFloat() }, gap, from, dy) else -1

    // Przy krawędzi ekranu lista sama się przewija.
    LaunchedEffect(from) {
        while (from >= 0) {
            withFrameNanos { }
            if (finger < edge) scroll.dispatchRawDelta(-EDGE_SPEED)
            if (finger > screen.height - edge) scroll.dispatchRawDelta(EDGE_SPEED)
        }
    }

    if (order.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
            order.forEachIndexed { i, id ->
                key(id) {
                    val dragged = i == from
                    val step = (order.getOrNull(from)?.let { heights[it] } ?: 0) + gap
                    val shift by animateFloatAsState(
                        when {
                            from < 0 || dragged -> 0f
                            i in (from + 1)..to -> -step
                            i in to until from -> step
                            else -> 0f
                        },
                        label = "miejsce",
                    )
                    val row = Modifier
                        .zIndex(if (dragged) 1f else 0f)
                        .onSizeChanged { heights[id] = it.height }
                        .onGloballyPositioned { tops[id] = it.positionInRoot().y }
                        // Gest przed przesunięciem, żeby liczył się od stałego miejsca.
                        .pointerInput(order, enabled) {
                            if (!enabled) return@pointerInput
                            val end = {
                                from = -1
                                moved = 0f
                                held = false
                            }
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    finger = (tops[id] ?: 0f) + it.y
                                    startScroll = scroll.value
                                    moved = 0f
                                    held = true
                                    from = i
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    moved += amount.y
                                    finger += amount.y
                                },
                                onDragEnd = {
                                    val offset = moved + scroll.value - startScroll
                                    val place = target(order.map { (heights[it] ?: 0).toFloat() }, gap, i, offset)
                                    end()
                                    if (place != i) onMove(i, place)
                                },
                                onDragCancel = { end() },
                            )
                        }
                        .graphicsLayer { translationY = if (dragged) dy else if (from >= 0) shift else 0f }
                        .semantics {
                            customActions = listOfNotNull(
                                CustomAccessibilityAction("Przesuń wyżej") { onMove(i, i - 1); true }.takeIf { i > 0 },
                                CustomAccessibilityAction("Przesuń niżej") { onMove(i, i + 1); true }.takeIf { i < order.lastIndex },
                            )
                        }
                    Placed(i + 1, texts[id].orEmpty(), dragged, row, enabled) { if (!held) onPick(id) }
                }
            }
        }
    }

    val pool = question.options.filter { it.id !in order }
    if (pool.isNotEmpty()) {
        Muted("Do ułożenia")
        Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
            pool.forEach { o ->
                val shape = RoundedCornerShape(10.dp)
                Surface(
                    shape = shape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().clip(shape).clickable(enabled) { onPick(o.id) },
                ) {
                    Box(Modifier.heightIn(min = 48.dp).padding(12.dp), contentAlignment = Alignment.CenterStart) {
                        Text(o.text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun Placed(no: Int, text: String, lifted: Boolean, modifier: Modifier, enabled: Boolean, onTap: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    Surface(
        shape = shape,
        color = scheme.primary.copy(alpha = if (lifted) 0.3f else 0.16f).compositeOver(scheme.surface),
        border = BorderStroke(1.dp, scheme.primary),
        shadowElevation = if (lifted) 8.dp else 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.clickable(enabled, onClickLabel = "Cofnij") { onTap() }.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(28.dp).background(scheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                Text("$no", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = scheme.onPrimary)
            }
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Icon(Icons.Filled.DragHandle, contentDescription = null, tint = scheme.onSurfaceVariant)
        }
    }
}

/** Miejsce, na które wpadnie wiersz [from] przesunięty o [dy]. */
private fun target(heights: List<Float>, gap: Float, from: Int, dy: Float): Int {
    var top = 0f
    val centers = heights.map { h -> (top + h / 2).also { top += h + gap } }
    val middle = centers[from] + dy
    return centers.withIndex().count { (i, c) -> i != from && c < middle }
}

private const val EDGE_SPEED = 12f
