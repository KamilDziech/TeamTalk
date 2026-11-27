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

/** Film z limitem czasu — systemowa kamera, 20 s, zapis pod wskazany `content://`. */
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

const val MAX_VIDEO_SEC = 20
private const val MAX_VIDEO_BYTES = 40L * 1024 * 1024

/**
 * Zbieranie dowodów do punktu albo pola budowy: aparat (domyślny), galeria
 * (z oznaczeniem), film do 20 s i notatka głosowa (audio zostaje, tekst robi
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
        if (ok) vm.addPhoto(f, "camera", pairTitle, point) { id -> onAdded(id, "photo", "camera") } else f.delete()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val f = vm.copyFromUri(uri, "jpg") ?: return@launch
            vm.addPhoto(f, "gallery", pairTitle, point) { id -> onAdded(id, "photo", "gallery") }
        }
    }
    val videoLauncher = rememberLauncherForActivityResult(CaptureShortVideo()) { ok ->
        val f = videoFile ?: return@rememberLauncherForActivityResult
        if (ok) vm.addMedia(f, "video", "video/mp4", "camera") { id -> onAdded(id, "video", "camera") } else f.delete()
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

/** Miniatura dowodu: zdjęcie z kolejki albo z serwera; film i głos jako znak. */
@Composable
fun EvidenceThumb(vm: ProtocolViewModel, fileId: String, kind: String, size: Dp = 72.dp, modifier: Modifier? = null) {
    val box = modifier ?: Modifier.size(size)
    val shape = RoundedCornerShape(8.dp)
    val image by produceState<ImageBitmap?>(null, fileId) {
        if (kind != "photo") return@produceState
        value = withContext(Dispatchers.IO) {
            val f = vm.fileContent(fileId) ?: return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 240) sample *= 2
            BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
                ?.asImageBitmap()
        }
    }
    Box(
        modifier = box.clip(shape).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val img = image
        when {
            img != null -> Image(img, contentDescription = null, contentScale = ContentScale.Crop, modifier = box)
            kind == "video" -> Text("▶", style = MaterialTheme.typography.titleLarge)
            kind == "audio" -> Text("🎤", style = MaterialTheme.typography.titleLarge)
            else -> Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
