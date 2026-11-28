package com.ekotak.teamtalk.presentation.training

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.ekotak.teamtalk.BuildConfig
import kotlinx.coroutines.delay
import java.io.File

/**
 * Film wgrany do nas (Szkolenia v2). Systemowy `VideoView` — strumień z API
 * z obsługą `Range` (nagłówek z ciasteczkiem sesji) albo plik pobrany na Wi-Fi.
 * Bez nowej biblioteki odtwarzacza: `MediaPlayer` umie HTTP z nagłówkami.
 *
 * Co sekundę liczymy REALNIE odtworzone sekundy: tylko gdy film gra i pozycja
 * przesunęła się o 0–2 s. Skok suwakiem do przodu nie dokłada nic — serwer
 * odblokowuje test od 95% długości.
 */
@Composable
fun FileVideo(
    lessonId: String,
    localFile: File?,
    headers: Map<String, String>,
    startSec: Int,
    seekTo: Int?,
    initialWatchedSec: Int,
    onSeekConsumed: () -> Unit,
    onPlayback: (positionSec: Int, watchedSec: Int, durationSec: Int?, force: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val report by rememberUpdatedState(onPlayback)
    var view by remember { mutableStateOf<VideoView?>(null) }
    val watched = remember { doubleArrayOf(initialWatchedSec.toDouble()) }
    val source = remember(localFile, headers) {
        localFile?.let { Uri.fromFile(it) }
            ?: Uri.parse("${BuildConfig.API_BASE_URL.trimEnd('/')}/api/training/lessons/$lessonId/video")
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            VideoView(context).apply {
                val controller = MediaController(context)
                controller.setAnchorView(this)
                setMediaController(controller)
                setOnPreparedListener { mp ->
                    val dur = mp.duration
                    if (startSec > 0 && startSec * 1000 < dur - 5000) seekTo(startSec * 1000)
                }
                view = this
            }
        },
        update = { v ->
            if (v.tag != source) {
                v.tag = source
                if (localFile != null) v.setVideoURI(source) else v.setVideoURI(source, headers)
            }
        },
        onRelease = { v ->
            v.stopPlayback()
            view = null
        },
    )

    // Skok do fragmentu z przeglądu błędów.
    LaunchedEffect(seekTo, view) {
        val v = view ?: return@LaunchedEffect
        val target = seekTo ?: return@LaunchedEffect
        v.seekTo(target * 1000)
        v.start()
        onSeekConsumed()
    }

    // Licznik obejrzanych sekund + zapis postępu (VM dławi zapisy do co 10 s).
    LaunchedEffect(view) {
        val v = view ?: return@LaunchedEffect
        var last = -1
        var wasPlaying = false
        while (true) {
            delay(1000)
            val pos = runCatching { v.currentPosition }.getOrDefault(0)
            val playing = runCatching { v.isPlaying }.getOrDefault(false)
            val dur = runCatching { v.duration }.getOrDefault(-1).takeIf { it > 0 }?.div(1000)
            if (playing && last >= 0) {
                val delta = (pos - last) / 1000.0
                if (delta > 0 && delta < 2.0) watched[0] += delta
            }
            last = pos
            if (playing) report(pos / 1000, watched[0].toInt(), dur, false)
            // Pauza = zapis od razu (ktoś wysiada z busa — wznowienie ma być dokładne).
            if (wasPlaying && !playing) report(pos / 1000, watched[0].toInt(), dur, true)
            wasPlaying = playing
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val v = view
            if (v != null) {
                val pos = runCatching { v.currentPosition }.getOrDefault(0)
                val dur = runCatching { v.duration }.getOrDefault(-1).takeIf { it > 0 }?.div(1000)
                report(pos / 1000, watched[0].toInt(), dur, true)
            }
        }
    }
}
