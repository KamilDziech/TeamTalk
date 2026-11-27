package com.ekotak.teamtalk.presentation.protocol

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Film z limitem czasu — systemowa kamera, do 60 s, zapis pod wskazany `content://`. */
private class CaptureShortVideo : ActivityResultContract<Uri, Boolean>() {
    override fun createIntent(context: Context, input: Uri): Intent =
        Intent(MediaStore.ACTION_VIDEO_CAPTURE)
            .putExtra(MediaStore.EXTRA_OUTPUT, input)
            .putExtra(MediaStore.EXTRA_DURATION_LIMIT, MAX_VIDEO_SEC)
            // 1 = wysoka jakość, ale z limitem rozmiaru — aparat sam dobiera bitrate.
            .putExtra(MediaStore.EXTRA_VIDEO_QUALITY, 1)
            .putExtra(MediaStore.EXTRA_SIZE_LIMIT, MAX_VIDEO_BYTES)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)

    override fun parseResult(resultCode: Int, intent: Intent?): Boolean = resultCode == Activity.RESULT_OK
}

/** Film do 60 s (trasa rur, decyzja usera 2026-11-27). */
const val MAX_VIDEO_SEC = 60
private const val MAX_VIDEO_BYTES = 180L * 1024 * 1024

/**
 * Zbieranie dowodów do punktu albo pola budowy: aparat (domyślny), galeria
 * (z oznaczeniem), film do 60 s i notatka głosowa (audio zostaje, tekst robi
 * serwer). [onAdded] dostaje id pliku w kolejce, rodzaj i źródło.
 */
class ProtocolCapture internal constructor(
    val photo: () -> Unit,
    val gallery: () -> Unit,
    val video: () -> Unit,
    val voiceToggle: () -> Unit,
    private val recordingState: () -> Boolean,
) {
    val recording: Boolean get() = recordingState()
}

@Composable
fun rememberProtocolCapture(
    vm: ProtocolViewModel,
    pairTitle: String,
    point: String,
    /** Aparat/galeria zamknięte bez wyboru — np. „Zastąp” zostawia wtedy obecny dowód. */
    onCancel: () -> Unit = {},
    onAdded: (fileId: String, kind: String, source: String) -> Unit,
): ProtocolCapture {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var photoFile by remember { mutableStateOf<File?>(null) }
    var videoFile by remember { mutableStateOf<File?>(null) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var audioFile by remember { mutableStateOf<File?>(null) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = photoFile ?: return@rememberLauncherForActivityResult
        if (ok) vm.addPhoto(f, "camera", pairTitle, point) { id -> onAdded(id, "photo", "camera") } else { f.delete(); onCancel() }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) { onCancel(); return@rememberLauncherForActivityResult }
        scope.launch {
            val f = vm.copyFromUri(uri, "jpg") ?: return@launch
            vm.addPhoto(f, "gallery", pairTitle, point) { id -> onAdded(id, "photo", "gallery") }
        }
    }
    val videoLauncher = rememberLauncherForActivityResult(CaptureShortVideo()) { ok ->
        val f = videoFile ?: return@rememberLauncherForActivityResult
        if (ok) vm.addMedia(f, "video", "video/mp4", "camera") { id -> onAdded(id, "video", "camera") } else { f.delete(); onCancel() }
    }

    fun uriFor(f: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)

    fun startVoice() {
        val f = vm.newCaptureFile("m4a")
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        runCatching {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64_000)
            r.setAudioSamplingRate(44_100)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            audioFile = f
        }.onFailure { r.release() }
    }

    fun stopVoice() {
        val r = recorder ?: return
        runCatching { r.stop() }
        r.release()
        recorder = null
        audioFile?.let { f -> vm.addMedia(f, "audio", "audio/mp4", "camera") { id -> onAdded(id, "audio", "camera") } }
        audioFile = null
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startVoice()
    }

    return ProtocolCapture(
        photo = {
            val f = vm.newCaptureFile("jpg")
            photoFile = f
            camera.launch(uriFor(f))
        },
        gallery = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        video = {
            val f = vm.newCaptureFile("mp4")
            videoFile = f
            videoLauncher.launch(uriFor(f))
        },
        voiceToggle = {
            when {
                recorder != null -> stopVoice()
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED -> startVoice()
                else -> micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
        recordingState = { recorder != null },
    )
}

/** Wczytanie zdjęcia z kolejki albo serwera, przeskalowane tak, by dłuższy bok miał ok. [maxSide] px. */
private suspend fun loadBitmap(vm: ProtocolViewModel, fileId: String, maxSide: Int): ImageBitmap? = withContext(Dispatchers.IO) {
    val f = vm.fileContent(fileId) ?: return@withContext null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(f.absolutePath, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}

/**
 * Miniatura dowodu: zdjęcie z kolejki albo z serwera; film i głos jako znak.
 * Dotknięcie zdjęcia ([zoom]) otwiera je na pełnym ekranie z przyciskiem zamknięcia.
 */
@Composable
fun EvidenceThumb(
    vm: ProtocolViewModel,
    fileId: String,
    kind: String,
    size: Dp = 72.dp,
    modifier: Modifier? = null,
    zoom: Boolean = true,
) {
    val box = modifier ?: Modifier.size(size)
    val shape = RoundedCornerShape(8.dp)
    var open by remember { mutableStateOf(false) }
    val image by produceState<ImageBitmap?>(null, fileId) {
        if (kind != "photo") return@produceState
        value = loadBitmap(vm, fileId, if (modifier != null) 640 else 240)
    }
    Box(
        modifier = box.clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (zoom && kind == "photo") Modifier.clickable { open = true } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val img = image
        when {
            img != null -> Image(img, contentDescription = "Zdjęcie dowodu", contentScale = ContentScale.Crop, modifier = box)
            kind == "video" -> Text("▶", style = MaterialTheme.typography.titleLarge)
            kind == "audio" -> Text("🎤", style = MaterialTheme.typography.titleLarge)
            else -> Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (open) PhotoViewer(vm, fileId) { open = false }
}

/** Zdjęcie na pełnym ekranie: dopasowane do ekranu, szczypanie przybliża, ✕ i „wstecz” zamykają. */
@Composable
fun PhotoViewer(vm: ProtocolViewModel, fileId: String, onClose: () -> Unit) {
    val image by produceState<ImageBitmap?>(null, fileId) { value = loadBitmap(vm, fileId, 2048) }
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        offset = if (scale == 1f) Offset.Zero else offset + pan
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { scale = if (scale > 1f) 1f else 2.5f; offset = Offset.Zero })
                },
            contentAlignment = Alignment.Center,
        ) {
            val img = image
            if (img == null) CircularProgressIndicator(color = Color.White)
            else Image(
                img,
                contentDescription = "Zdjęcie dowodu",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer(
                    scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y,
                ),
            )
            Box(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp).size(48.dp)
                    .clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Text("✕", color = Color.White, style = MaterialTheme.typography.titleLarge) }
        }
    }
}
