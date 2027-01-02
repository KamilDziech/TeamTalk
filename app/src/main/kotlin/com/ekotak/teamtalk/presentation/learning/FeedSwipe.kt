package com.ekotak.teamtalk.presentation.learning

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Tyle ruchu palca zmienia pytanie, a na zablokowanym pokazuje podpowiedź. Z progiem dotknięcia to ok. 1 cm. */
private val PULL = 48.dp

/** Od tej prędkości (na sekundę) liczy się samo machnięcie, nawet krótsze niż [PULL]. */
private val FLICK = 400.dp

/** Przewinięcie tekstu o mniej niż tyle to zaokrąglenie wysokości, a nie czytanie. */
private val READING = 8.dp

/** [page] idzie do `pageNestedScrollConnection`, [feed] na samą taśmę, [settle] do `flingBehavior`. */
class FeedSwipe(val page: NestedScrollConnection, val feed: NestedScrollConnection, val settle: TargetedFlingBehavior)

/**
 * Ruch w pionie między pytaniami, taki sam z każdego miejsca planszy. Sam pager nie dostaje prędkości
 * palca, który zaczął na przewijanej treści: długi ruch wtedy cofa, a przewinięty tekst liczy się jako ruch taśmy.
 */
@Composable
fun rememberFeedSwipe(pager: PagerState, onBlocked: () -> Unit): FeedSwipe {
    val density = LocalDensity.current
    val blocked by rememberUpdatedState(onBlocked)
    val default = PagerDefaults.pageNestedScrollConnection(pager, Orientation.Vertical)
    return remember(pager, density, default) {
        val pull = with(density) { PULL.toPx() }
        val flick = with(density) { FLICK.toPx() }
        val reading = with(density) { READING.toPx() }
        // Od przyłożenia do puszczenia palca.
        var moved = 0f
        var unused = 0f
        var text = 0f
        // Puszczony ruch: długość i prędkość, w górę ujemne.
        var drag = 0f
        var speed = 0f

        val page = object : NestedScrollConnection by default {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return default.onPostScroll(consumed, available, source)
                text += consumed.y
                // Ten ruch przewijał tekst, więc na jego końcu się zatrzymuje; pytanie zmieni dopiero następny.
                return if (abs(text) > reading) Offset(0f, available.y) else Offset.Zero
            }
        }
        val feed = object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) moved += available.y
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) unused = if (consumed.y != 0f) 0f else unused + available.y
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (unused < -pull) blocked()
                drag = moved
                speed = available.y
                moved = 0f
                unused = 0f
                text = 0f
                return Velocity.Zero
            }
        }
        val settle = object : TargetedFlingBehavior {
            override suspend fun ScrollScope.performFling(
                initialVelocity: Float,
                onRemainingDistanceUpdated: (Float) -> Unit,
            ): Float {
                val flicked = abs(speed) > flick
                val up = if (flicked) speed < 0 else drag < 0
                val at = pager.currentPage + pager.currentPageOffsetFraction
                val target = when {
                    abs(at - at.roundToInt()) < 0.001f || !flicked && abs(drag) < pull -> at.roundToInt()
                    up -> ceil(at).toInt()
                    else -> floor(at).toInt()
                }
                drag = 0f
                speed = 0f
                val distance = (target - at) * (pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing)
                var done = 0f
                animate(0f, distance, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { value, _ ->
                    done += scrollBy(value - done)
                    onRemainingDistanceUpdated(distance - done)
                }
                return 0f
            }
        }
        FeedSwipe(page, feed, settle)
    }
}
