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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ekotak.teamtalk.data.remote.dto.LearningAnswerDto
import com.ekotak.teamtalk.data.remote.dto.LearningProgressDto
import com.ekotak.teamtalk.data.remote.dto.LearningTestStateDto
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import com.ekotak.teamtalk.presentation.theme.Red600
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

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

/** Postęp działu: pełny kolor = opanowane, blady = w nauce. */
@Composable
fun ProgressRow(p: LearningProgressDto, today: String, trailing: @Composable () -> Unit = {}) {
    val late = p.dueDate != null && today.isNotEmpty() && p.dueDate < today && p.known < p.total
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                p.nodeName,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            if (p.completed) Tag("Zaliczone", EkotakGreen)
            p.dueDate?.let {
                Text(
                    (if (late) "po terminie " else "do ") + dayText(it),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (late) Red600 else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            trailing()
        }
        Bar(
            known = if (p.total == 0) 0f else p.known.toFloat() / p.total,
            seen = if (p.total == 0) 0f else p.seen.toFloat() / p.total,
        )
        Muted(
            if (p.total == 0) {
                "Ten dział nie ma jeszcze pytań dla tej roli."
            } else {
                "Opanowane ${p.known} z ${p.total}, w nauce ${p.seen - p.known}"
            },
        )
        if (p.total > 0) Muted(testText(p.test))
    }
}

private fun testText(t: LearningTestStateDto): String {
    val score = "${t.correct ?: 0} z ${t.total}"
    return when (t.status) {
        "todo" -> "Test niezrobiony."
        "open" -> "Test w trakcie, ${t.answered} z ${t.total}."
        "grading" -> "Test czeka na ocenę."
        "passed" -> "Test zdany, $score."
        "retest" -> "Test niezdany, $score. Można ponowić."
        else -> "Test niezdany, $score. Do ponowienia brakuje dobrej odpowiedzi na ${t.left} " +
            plural(t.left, "pytanie", "pytania", "pytań") + "."
    }
}

@Composable
fun Bar(known: Float, seen: Float = 0f) {
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(99.dp)).background(track)) {
        Box(Modifier.fillMaxWidth(seen.coerceIn(0f, 1f)).fillMaxHeight().background(EkotakGreen.copy(alpha = 0.35f)))
        Box(Modifier.fillMaxWidth(known.coerceIn(0f, 1f)).fillMaxHeight().background(EkotakGreen))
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

/** Zdjęcie na całą kartę odpowiedzi. */
@Composable
fun CardPhoto(key: String, description: String, load: suspend (String) -> File?) = LoadedPhoto(key, load) {
    Image(it, contentDescription = description, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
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

/** Zdjęcie do pytania; dotknięcie otwiera je na pełnym ekranie. */
@Composable
fun QuestionPhoto(key: String, load: suspend (String) -> File?) = LoadedPhoto(key, load) { bitmap ->
    var zoom by remember { mutableStateOf(false) }
    Image(
        bitmap,
        contentDescription = "Zdjęcie do pytania, dotknij, aby powiększyć",
        contentScale = ContentScale.Fit,
        modifier = Modifier.heightIn(max = 300.dp).clip(RoundedCornerShape(10.dp)).clickable { zoom = true },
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
