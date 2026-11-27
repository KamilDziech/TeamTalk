package com.ekotak.teamtalk.presentation.protocol

import android.graphics.BitmapFactory
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ekotak.teamtalk.data.remote.dto.SpExampleDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Przycisk „i" (decyzja usera 2026-11-27): przy każdym punkcie i polu, gdzie
 * prosimy o uzupełnienie. Otwiera okno z opisem i wzorcem — przykładowym
 * zdjęciem albo filmem wgranym w panelu (albo przez Claude). Bez wzorca okno
 * pokazuje sam opis.
 */
@Composable
fun InfoButton(title: String, hint: String, examples: List<SpExampleDto>, vm: ProtocolViewModel, size: Int = 30) {
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier.size(size.dp).clip(CircleShape)
            .border(1.5.dp, ProtocolTeal, CircleShape)
            .background(if (examples.isNotEmpty()) ProtocolTeal.copy(alpha = 0.18f) else Color.Transparent)
            .clickable { open = true },
        contentAlignment = Alignment.Center,
    ) {
        Text("i", color = ProtocolTeal, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
    }
    if (open) InfoDialog(title, hint, examples, vm) { open = false }
}

@Composable
private fun InfoDialog(title: String, hint: String, examples: List<SpExampleDto>, vm: ProtocolViewModel, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (hint.isNotBlank()) Text(hint, style = MaterialTheme.typography.bodyMedium)
            if (examples.isEmpty()) {
                Text(
                    "Wzorca jeszcze nie ma — biuro może go dodać w panelu.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            examples.forEach { ex ->
                if (ex.kind == "video") ExampleVideo(ex, vm) else ExamplePhoto(ex, vm)
                if (ex.caption.isNotBlank()) {
                    Text(ex.caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(onClick = onClose, modifier = Modifier.align(Alignment.End)) { Text("Zamknij") }
        }
    }
}

@Composable
private fun ExamplePhoto(ex: SpExampleDto, vm: ProtocolViewModel) {
    val image by produceState<ImageBitmap?>(null, ex.id) {
        value = withContext(Dispatchers.IO) {
            val f = vm.exampleContent(ex.id) ?: return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1600) sample *= 2
            BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
        }
    }
    Box(
        Modifier.fillMaxWidth().heightIn(min = 160.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        val img = image
        if (img == null) CircularProgressIndicator(color = Color.White)
        else Image(img, contentDescription = "Wzorzec", contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun ExampleVideo(ex: SpExampleDto, vm: ProtocolViewModel) {
    val file by produceState<File?>(null, ex.id) { value = vm.exampleContent(ex.id) }
    Box(
        Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        val f = file
        if (f == null) {
            CircularProgressIndicator(color = Color.White)
        } else {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setMediaController(MediaController(ctx).also { it.setAnchorView(this) })
                        setVideoPath(f.absolutePath)
                        setOnPreparedListener { it.isLooping = true; start() }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
