package com.ekotak.teamtalk.presentation.learning

import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ekotak.teamtalk.BuildConfig

/**
 * Film z odpowiedzią na całą kartę: rusza sam, dotknięcie zatrzymuje i wznawia.
 * Systemowy `VideoView`: strumień z API (`Range`) z ciasteczkiem sesji
 * w nagłówku, bez dodatkowej biblioteki odtwarzacza.
 */
@Composable
fun ReelVideo(reelId: String, headers: suspend () -> Map<String, String>, onEnd: () -> Unit) {
    val ended by rememberUpdatedState(onEnd)
    val auth by produceState<Map<String, String>?>(null) { value = headers() }
    var view by remember(reelId) { mutableStateOf<VideoView?>(null) }
    var ready by remember(reelId) { mutableStateOf(false) }
    var playing by remember(reelId) { mutableStateOf(true) }
    var failed by remember(reelId) { mutableStateOf(false) }
    Box(
        Modifier.fillMaxSize().clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            enabled = ready && !failed,
            onClickLabel = if (playing) "Zatrzymaj film" else "Odtwórz film",
        ) {
            view?.let { if (playing) it.pause() else it.start() }
            playing = !playing
        },
        contentAlignment = Alignment.Center,
    ) {
        val h = auth
        if (failed) {
            Text("Nie udało się odtworzyć filmu. Sprawdź internet.", color = Color.White)
        } else if (h != null) {
            AndroidView(
                factory = { context ->
                    VideoView(context).apply {
                        setOnPreparedListener {
                            ready = true
                            if (playing) start()
                        }
                        setOnCompletionListener {
                            playing = false
                            ended()
                        }
                        setOnErrorListener { _, _, _ ->
                            failed = true
                            // Uszkodzony film nie może zablokować nauki.
                            ended()
                            true
                        }
                        val url = "${BuildConfig.API_BASE_URL.trimEnd('/')}/api/learning/my/reels/$reelId/video"
                        setVideoURI(Uri.parse(url), h)
                        view = this
                    }
                },
                onRelease = { it.stopPlayback() },
            )
            if (!ready) {
                Text("Wczytuję film…", color = Color.White)
            } else if (!playing) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(84.dp))
            }
        }
    }
}
