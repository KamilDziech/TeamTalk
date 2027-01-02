package com.ekotak.teamtalk.presentation.learning

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ekotak.teamtalk.data.remote.dto.LearningAnswerDto
import com.ekotak.teamtalk.data.remote.dto.LearningPicture
import com.ekotak.teamtalk.data.remote.dto.LearningQuestion
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import com.ekotak.teamtalk.presentation.theme.Red600
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun plural(n: Int, one: String, few: String, many: String): String = when {
    n == 1 -> one
    n % 10 in 2..4 && n % 100 !in 12..14 -> few
    else -> many
}

/** `2027-03-31` → `31.03.2027`. */
fun dayText(iso: String): String = iso.take(10).split("-").reversed().joinToString(".")

@Composable
fun LearningCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun Lead(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
}

@Composable
fun Tag(text: String, color: Color = MaterialTheme.colorScheme.outline) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.6f)),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}

/** Ramka z uwagą: neutralna albo w kolorze ostrzeżenia/błędu. */
@Composable
fun Note(text: String, color: Color = MaterialTheme.colorScheme.outline) {
    Surface(shape = RoundedCornerShape(10.dp), color = color.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
    }
}

@Composable
fun Bar(value: Int, max: Int, color: Color = MaterialTheme.colorScheme.primary) {
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(99.dp)).background(track)) {
        val part = if (max == 0) 0f else value.toFloat() / max
        Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().background(color))
    }
}

@Composable
fun Verdict(a: LearningAnswerDto) {
    val pct = a.score?.let { ", $it%" }.orEmpty()
    when {
        a.appeal == "pending" -> Tag("Zgłoszone")
        a.mode == "skip" -> Tag("Bez odpowiedzi", Red600)
        a.status == "pending" -> Tag("Czeka na ocenę")
        a.status == "review" -> Tag("Sprawdza technolog")
        a.passed == true -> Tag("Zaliczone$pct", EkotakGreen)
        else -> Tag("Niezaliczone$pct", Red600)
    }
}

/** Zdjęcie z pamięci podręcznej albo z serwera; zanim się pojawi, napis o stanie. */
@Composable
private fun LoadedPhoto(key: String, load: suspend (String) -> File?, content: @Composable (ImageBitmap) -> Unit) {
    // null = wczytuję, pusty wynik = nie udało się
    val image by produceState<Result<ImageBitmap>?>(null, key) {
        value = runCatching { withContext(Dispatchers.IO) { decode(load(key)!!) } }
    }
    val bitmap = image?.getOrNull()
    if (bitmap != null) {
        content(bitmap)
    } else {
        Muted(if (image == null) "Wczytuję zdjęcie…" else "Nie udało się wczytać zdjęcia. Sprawdź internet.")
    }
}

/** Zdjęcie na całą planszę; dotknięcie otwiera je na pełnym ekranie. */
@Composable
fun CardPhoto(key: String, description: String, load: suspend (String) -> File?) = LoadedPhoto(key, load) {
    ZoomPhoto(it, "$description, dotknij, aby powiększyć", Modifier.fillMaxSize())
}

/** Zdjęcie przy odpowiedzi do wyboru: dotknięcie zaznacza odpowiedź, więc bez powiększania. */
@Composable
fun OptionPhoto(key: String, load: suspend (String) -> File?) = LoadedPhoto(key, load) {
    Image(
        it,
        contentDescription = "Odpowiedź na zdjęciu",
        contentScale = ContentScale.Fit,
        modifier = Modifier.heightIn(max = 180.dp).clip(RoundedCornerShape(8.dp)),
    )
}

/** Zdjęcie albo znak zapytania; bez zdjęcia odpowiedzi są zaraz pod pytaniem. */
@Composable
fun QuestionPicture(question: LearningPicture, load: suspend (String) -> File?) {
    val photo = question.photo
    if (photo != null) return QuestionPhoto(photo, load)
    if (!question.photoMark) return
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().height(176.dp).semantics { contentDescription = "Znak zapytania zamiast zdjęcia" },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                Icons.Filled.QuestionMark,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(92.dp),
            )
        }
    }
}

/** Odpowiedź wzorcowa: wiersz zaczynający się od „•” to punkt z wcięciem, reszta to zwykły tekst. */
@Composable
fun ModelText(text: String, style: TextStyle) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Zwykłe wiersze zostają w jednym akapicie, żeby nie rozjechały się odstępami punktów.
        val plain = StringBuilder()
        val blocks = buildList {
            text.trim().lines().forEach { line ->
                if (!line.startsWith("•")) {
                    if (plain.isNotEmpty()) plain.append('\n')
                    plain.append(line)
                    return@forEach
                }
                if (plain.isNotEmpty()) add(false to plain.toString())
                plain.clear()
                line.drop(1).trim().takeIf { it.isNotEmpty() }?.let { add(true to it) }
            }
            if (plain.isNotEmpty()) add(false to plain.toString())
        }
        blocks.forEach { (bullet, line) ->
            if (bullet) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("•", style = style, color = EkotakGreen, fontWeight = FontWeight.Bold)
                    Text(line, style = style)
                }
            } else {
                Text(line, style = style)
            }
        }
    }
}

/** Kilka odpowiedzi jako lista; rozsypanka z numerami. */
@Composable
fun OptionTexts(question: LearningQuestion, ids: List<String>, load: suspend (String) -> File?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ids.forEachIndexed { i, id ->
            val option = question.options.firstOrNull { it.id == id } ?: return@forEachIndexed
            option.photo?.let { OptionPhoto(it, load) }
            val mark = if (question.kind == "order") "${i + 1}. " else if (ids.size > 1) "• " else ""
            if (option.text.isNotEmpty()) Text(mark + option.text, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Zdjęcie do pytania; dotknięcie otwiera je na pełnym ekranie. */
@Composable
fun QuestionPhoto(key: String, load: suspend (String) -> File?) = LoadedPhoto(key, load) {
    ZoomPhoto(
        it,
        "Zdjęcie do pytania, dotknij, aby powiększyć",
        Modifier.heightIn(max = 300.dp).clip(RoundedCornerShape(10.dp)),
    )
}

@Composable
fun CommentPhoto(key: String, load: suspend (String) -> File?) = LoadedPhoto(key, load) {
    ZoomPhoto(
        it,
        "Zdjęcie z komentarza, dotknij, aby powiększyć",
        Modifier.heightIn(max = 180.dp).clip(RoundedCornerShape(10.dp)),
    )
}

@Composable
private fun ZoomPhoto(bitmap: ImageBitmap, description: String, modifier: Modifier) {
    var zoom by remember { mutableStateOf(false) }
    Image(
        bitmap,
        contentDescription = description,
        contentScale = ContentScale.Fit,
        modifier = modifier.clickable { zoom = true },
    )
    if (zoom) {
        Dialog(onDismissRequest = { zoom = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Image(
                bitmap,
                contentDescription = "Powiększone zdjęcie, dotknij, aby zamknąć",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().background(Color.Black).clickable { zoom = false },
            )
        }
    }
}

/** Dłuższy bok do ok. 1600 px — pełny kadr z aparatu zjadłby pamięć. */
private fun decode(file: File): ImageBitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1600) sample *= 2
    return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }).asImageBitmap()
}

/** „Moja odpowiedź była prawidłowa” i stan zgłoszenia. */
@Composable
fun AppealBox(answer: LearningAnswerDto, viewModel: LearningViewModel) {
    if (answer.appeal == "pending") {
        Note("Zgłoszone. Czeka na decyzję technologa.")
        return
    }
    val decision = when {
        answer.appeal == "rejected" -> "Technolog nie uznał zgłoszenia."
        answer.appeal != null -> "Technolog uznał tę odpowiedź."
        answer.comment != null -> "Wyjaśnienie technologa:"
        else -> null
    }
    decision?.let { Note(listOfNotNull(it, answer.comment).joinToString(" ")) }
    if (!answer.canAppeal) return

    var open by remember(answer.id) { mutableStateOf(false) }
    var reason by remember(answer.id) { mutableStateOf("") }
    var busy by remember(answer.id) { mutableStateOf(false) }
    if (!open) {
        TextButton(onClick = { open = true }) { Text("Moja odpowiedź była prawidłowa") }
        return
    }
    OutlinedTextField(
        value = reason,
        onValueChange = { reason = it.take(1000) },
        label = { Text("Dlaczego? (nieobowiązkowe)") },
        enabled = !busy,
        minLines = 2,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { open = false }, enabled = !busy) { Text("Anuluj") }
        Button(
            onClick = {
                busy = true
                viewModel.appeal(answer.id, reason) { busy = false }
            },
            enabled = !busy,
        ) { Text(if (busy) "Wysyłam…" else "Wyślij do technologa") }
    }
}
