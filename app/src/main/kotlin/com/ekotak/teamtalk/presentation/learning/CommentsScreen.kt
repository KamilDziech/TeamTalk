package com.ekotak.teamtalk.presentation.learning

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.ekotak.teamtalk.data.remote.dto.LearningCommentDto
import com.ekotak.teamtalk.presentation.crm.formatDateTime
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import com.ekotak.teamtalk.presentation.theme.Red600
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Tyle samo co `MAX_COMMENT_PHOTOS` w API. */
private const val MAX_PHOTOS = 4
private const val MAX_COMMENT = 2000

private val KINDS = listOf(
    Triple("comment", "Komentarz", "Komentarz zobaczą wszyscy, którzy uczą się tego materiału."),
    Triple("question", "Zapytaj", "Czego nie rozumiesz? Odpowiedź technologa zobaczą też inni."),
    Triple("idea", "Pomysł", "Robisz to lepiej albo coś jest nieaktualne? Pomysł trafi do technologa i zarządu."),
)

private class DraftPhoto(val bytes: ByteArray, val image: ImageBitmap)

private data class ReplyTo(val id: String, val author: String)

/** Rozmowa pod pytaniem z Nauki, na cały ekran: jedna dla wszystkich plansz i wszystkich uczących się. */
@Composable
fun CommentsScreen(talk: LearningViewModel.TalkUi, viewModel: LearningViewModel) {
    BackHandler { viewModel.closeTalk() }
    var replyTo by remember(talk.itemId) { mutableStateOf<ReplyTo?>(null) }
    val data = talk.data
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = viewModel::closeTalk) { Icon(Icons.Filled.Close, contentDescription = "Zamknij komentarze") }
                Text("Komentarze", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            data?.let {
                Text(
                    it.prompt,
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            HorizontalDivider()
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (data == null) {
                    item {
                        if (talk.error == null) Muted("Wczytuję…")
                        else OutlinedButton(onClick = viewModel::loadTalk) { Text("Spróbuj ponownie") }
                    }
                }
                if (data?.threads?.isEmpty() == true) item { Muted("Nikt jeszcze nic nie napisał. Zacznij rozmowę.") }
                items(data?.threads.orEmpty(), key = { it.id }) { t ->
                    Thread(t) { c ->
                        Comment(c, data?.canModerate == true, talk.busy, viewModel) { replyTo = ReplyTo(t.id, c.author.orEmpty()) }
                    }
                }
            }
            talk.error?.let { Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { Note(it, Red600) } }
            if (data != null) {
                HorizontalDivider()
                Composer(talk, replyTo, { replyTo = null }, viewModel)
            }
        }
    }
}

/** Pytanie z odpowiedzią technologa ma zieloną ramkę i stoi na górze. */
@Composable
private fun Thread(t: LearningCommentDto, comment: @Composable (LearningCommentDto) -> Unit) {
    val body: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            comment(t)
            t.replies.forEach { r ->
                Row(Modifier.padding(start = 20.dp)) { comment(r) }
            }
        }
    }
    if (!t.pinned) return body()
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, EkotakGreen)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) { body() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Comment(c: LearningCommentDto, canModerate: Boolean, busy: Boolean, viewModel: LearningViewModel, onReply: () -> Unit) {
    if (c.deleted) return Muted("Komentarz usunięty")
    var sure by remember(c.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (c.mine) "Ty" else c.author.orEmpty(), fontWeight = FontWeight.Bold)
            formatDateTime(c.at)?.let { Muted(it) }
            val tag = when {
                c.kind == "question" && c.closed -> "Pytanie z odpowiedzią"
                c.kind == "question" -> "Pytanie czeka na odpowiedź"
                c.kind == "idea" && c.closed -> "Pomysł załatwiony"
                c.kind == "idea" -> "Pomysł"
                else -> null
            }
            tag?.let { Tag(it, if (c.closed) EkotakGreen else MaterialTheme.colorScheme.outline) }
        }
        if (c.text.isNotEmpty()) Text(linked(c.text), style = MaterialTheme.typography.bodyLarge)
        c.photos.forEach { CommentPhoto(it, viewModel::commentPhoto) }
        if (sure) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Usunąć?", Modifier.weight(1f))
                TextButton(onClick = { viewModel.removeComment(c.id) }, enabled = !busy) { Text("Tak, usuń", color = Red600) }
                TextButton(onClick = { sure = false }) { Text("Nie") }
            }
        } else {
            FlowRow {
                TextButton(onClick = onReply, contentPadding = PaddingValues(end = 16.dp)) { Text("Odpowiedz") }
                if (canModerate && c.kind != "comment") {
                    TextButton(onClick = { viewModel.closeComment(c.id, !c.closed) }, enabled = !busy) {
                        Text(if (c.closed) "Otwórz ponownie" else "Załatwione")
                    }
                }
                if (canModerate) TextButton(onClick = { sure = true }) { Text("Usuń") }
            }
        }
    }
}

@Composable
private fun Composer(talk: LearningViewModel.TalkUi, replyTo: ReplyTo?, onReplyDone: () -> Unit, viewModel: LearningViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var kind by rememberSaveable(talk.itemId) { mutableStateOf(talk.kind) }
    var text by rememberSaveable(talk.itemId) { mutableStateOf("") }
    var photos by remember(talk.itemId) { mutableStateOf<List<DraftPhoto>>(emptyList()) }
    // Ten sam klucz przy ponownej wysyłce, żeby komentarz nie dodał się dwa razy.
    var id by rememberSaveable(talk.itemId) { mutableStateOf(UUID.randomUUID().toString()) }
    var note by remember { mutableStateOf<String?>(null) }

    suspend fun add(read: () -> ByteArray?) {
        val draft = withContext(Dispatchers.IO) { runCatching { read() }.getOrNull() }?.let { viewModel.shrink(it) }?.let(::draftOf)
        when {
            draft == null -> note = "Nie udało się wczytać zdjęcia."
            photos.size >= MAX_PHOTOS -> note = "Do komentarza można dodać najwyżej $MAX_PHOTOS zdjęcia."
            else -> {
                note = null
                photos = photos + draft
            }
        }
    }

    // Aparat bywa powodem ubicia aplikacji w tle, więc ścieżka przeżywa odtworzenie ekranu.
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = shot?.let(::File) ?: return@rememberLauncherForActivityResult
        scope.launch {
            if (ok) add { file.readBytes() }
            file.delete()
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PHOTOS)) { uris ->
        scope.launch { uris.forEach { uri -> add { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } } }
    }

    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (replyTo != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Odpowiedź dla: ${replyTo.author}", Modifier.weight(1f))
                TextButton(onClick = onReplyDone) { Text("Anuluj") }
            }
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KINDS.forEach { (key, label) -> FilterChip(kind == key, onClick = { kind = key }, label = { Text(label) }) }
            }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(MAX_COMMENT) },
            placeholder = { Text(if (replyTo != null) "Napisz odpowiedź" else KINDS.first { it.first == kind }.third) },
            minLines = 2,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth(),
        )
        if (photos.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                photos.forEach { p ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(
                            p.image,
                            contentDescription = "Zdjęcie do wysłania",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(80.dp).clip(RoundedCornerShape(8.dp)),
                        )
                        TextButton(onClick = { photos = photos - p }) { Text("Usuń") }
                    }
                }
            }
        }
        note?.let { Muted(it) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                val file = cameraFile(context)
                shot = file.path
                camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file))
            }) { Icon(Icons.Outlined.PhotoCamera, contentDescription = "Zrób zdjęcie") }
            IconButton(onClick = {
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) { Icon(Icons.Outlined.Image, contentDescription = "Dodaj zdjęcie z galerii") }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                Button(
                    onClick = {
                        viewModel.sendComment(id, kind, replyTo?.id, text, photos.map { it.bytes }) {
                            id = UUID.randomUUID().toString()
                            text = ""
                            photos = emptyList()
                            kind = "comment"
                            onReplyDone()
                        }
                    },
                    enabled = !talk.busy && (text.isNotBlank() || photos.isNotEmpty()),
                ) { Text(if (talk.busy) "Zapisuję…" else "Wyślij") }
            }
        }
    }
}

private fun cameraFile(context: Context): File =
    File(File(context.cacheDir, "learning-camera").apply { mkdirs() }, "${UUID.randomUUID()}.jpg")

/** Podgląd w małej rozdzielczości; null = to nie jest zdjęcie. */
private fun draftOf(bytes: ByteArray): DraftPhoto? {
    val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }
    return android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.let { DraftPhoto(bytes, it.asImageBitmap()) }
}

private val LINK = Regex("""https?://[^\s<>"']*[^\s<>"'.,;:!?)\]]""")

/** Adresy http(s) jako odnośniki otwierane w przeglądarce. */
@Composable
private fun linked(text: String): AnnotatedString {
    val style = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
    return buildAnnotatedString {
        var from = 0
        LINK.findAll(text).forEach { m ->
            append(text.substring(from, m.range.first))
            withLink(LinkAnnotation.Url(m.value, style)) { append(m.value) }
            from = m.range.last + 1
        }
        append(text.substring(from))
    }
}
