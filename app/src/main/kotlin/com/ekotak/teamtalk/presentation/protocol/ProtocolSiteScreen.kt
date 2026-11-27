package com.ekotak.teamtalk.presentation.protocol

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ekotak.teamtalk.data.remote.dto.SpSiteFieldDto
import com.ekotak.teamtalk.presentation.components.AppTopBar
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import com.ekotak.teamtalk.presentation.theme.Orange600
import java.util.UUID

private val ENTRY_MODES = listOf("host" to "Gospodarz", "hidden" to "Schowany klucz", "handed" to "Przekazany klucz")

/**
 * CZĘŚĆ WSPÓLNA BUDOWY (makieta ekr. 03–04): ustalenia wspólne dla wszystkich
 * ekip i montaży deala. Pierwsza ekipa wypełnia, kolejne potwierdzają „bez
 * zmian" albo „zmień" — późniejszy wpis jest ważniejszy, ale zmiana cudzego
 * wpisu zawsze idzie przez pytanie „było → będzie", a stara wartość zostaje.
 */
@Composable
fun ProtocolSiteScreen(onNavigateBack: () -> Unit, vm: ProtocolViewModel) {
    val state by vm.state.collectAsState()
    var editing by remember { mutableStateOf<SpSiteFieldDto?>(null) }
    var keyOpen by remember { mutableStateOf(false) }
    Scaffold(topBar = { AppTopBar(title = "Część wspólna", onNavigateBack = onNavigateBack) }) { padding ->
        val s = state ?: run {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { Text("Brak danych.") }
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (s.site.confirmed) "Wszystko potwierdzone przez tę ekipę." else "${s.site.missing} do potwierdzenia",
                style = MaterialTheme.typography.bodySmall,
                color = if (s.site.confirmed) EkotakGreen else Orange600,
            )
            (s.site.fields + s.site.others).forEach { f ->
                FieldCard(f, vm, onEdit = { editing = f })
            }
            OutlinedButton(onClick = { editing = SpSiteFieldDto(key = "other:${UUID.randomUUID().toString().take(8)}", label = "") }) {
                Text("+ Inne ustalenie")
            }
            Box3 {
                Text("REJESTR KLUCZY", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                val k = s.site.key
                Text(if (k == null) "Brak wpisu." else "${k.holder}${if (k.note.isNotBlank()) " — ${k.note}" else ""}",
                    style = MaterialTheme.typography.bodyMedium)
                k?.let {
                    Text("${vm.nameOf(it.by)}, ${it.at.take(16).replace('T', ' ')}", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Thumbs(vm, it.fileIds)
                }
                s.site.keyHistory.take(3).forEach { h ->
                    Text("Wcześniej: ${h.holder} (${vm.nameOf(h.by)})", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = { keyOpen = true }) { Text("Przekaż klucz…") }
            }
            Spacer(Modifier.height(24.dp))
        }
        editing?.let { f -> EditDialog(f, vm, onDone = { editing = null }) }
        if (keyOpen) KeyDialog(vm, onDone = { keyOpen = false })
    }
}

@Composable
private fun FieldCard(f: SpSiteFieldDto, vm: ProtocolViewModel, onEdit: () -> Unit) {
    Box3 {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(f.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (f.info == null) InfoButton(f.label, f.hint, f.examples, vm, size = 26)
            if (f.info == null) {
                if (f.current != null && !f.confirmedHere) {
                    TextButton(onClick = { vm.siteConfirm(f.key) }) { Text("bez zmian", color = EkotakGreen) }
                }
                TextButton(onClick = onEdit) { Text(if (f.current == null) "uzupełnij" else "zmień", color = Orange600) }
            }
        }
        when {
            f.info != null -> Text(f.info, color = EkotakGreen, style = MaterialTheme.typography.bodyMedium)
            f.current == null -> Text("Nie uzupełniono.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> f.current?.let { c ->
                val mode = ENTRY_MODES.firstOrNull { it.first == c.mode }?.second
                Text(listOfNotNull(mode, c.text.ifBlank { null },
                    c.callBeforeMin?.let { "zadzwonić $it min przed przyjazdem" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium)
                Thumbs(vm, c.fileIds)
                Text("${vm.nameOf(c.by)}, ${c.at.take(16).replace('T', ' ')}${if (f.confirmedHere) " · potwierdzone" else ""}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                f.history.firstOrNull()?.let { h ->
                    Text("Było: ${h.text.ifBlank { "—" }} (${vm.nameOf(h.by)}, ${h.at.take(10)})",
                        style = MaterialTheme.typography.labelSmall, color = Orange600)
                }
            }
        }
    }
}

@Composable
private fun Thumbs(vm: ProtocolViewModel, ids: List<String>) {
    if (ids.isEmpty()) return
    val kinds = vm.state.collectAsState().value?.files.orEmpty().associate { it.id to it.kind }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ids.forEach { EvidenceThumb(vm, it, kinds[it] ?: "photo", 64.dp) }
    }
}

/** Edycja pola: tekst (albo dyktowanie przez notatkę głosową) + zdjęcia; zmiana cudzego wpisu → pytanie. */
@Composable
private fun EditDialog(f: SpSiteFieldDto, vm: ProtocolViewModel, onDone: () -> Unit) {
    var text by remember { mutableStateOf(f.current?.text.orEmpty()) }
    var label by remember { mutableStateOf(f.label) }
    var mode by remember { mutableStateOf(f.current?.mode ?: "host") }
    var call by remember { mutableStateOf(f.current?.callBeforeMin?.toString() ?: "30") }
    val files = remember { mutableStateListOf<String>().apply { addAll(f.current?.fileIds.orEmpty()) } }
    var ask by remember { mutableStateOf(false) }
    var askRemove by remember { mutableStateOf(false) }
    val other = f.key.startsWith("other:")
    val capture = rememberProtocolCapture(vm, "Część wspólna", label.ifBlank { "Ustalenie" }) { id, _, _ -> files.add(id) }

    fun save() {
        vm.siteSet(
            key = f.key,
            text = text,
            label = if (other) label.trim() else null,
            mode = if (f.key == "entry") mode else null,
            callBeforeMin = if (f.key == "entry" && mode == "host") call.toIntOrNull() else null,
            fileIds = files.toList(),
        )
        onDone()
    }

    if (askRemove) {
        ConfirmDelete(
            title = "Usunąć ustalenie „${f.label}”?",
            message = "Zniknie z części wspólnej budowy dla kolejnych ekip.",
            onDismiss = { askRemove = false },
            onConfirm = { vm.siteRemove(f.key); onDone() },
        )
        return
    }

    if (ask) {
        AlertDialog(
            onDismissRequest = { ask = false },
            title = { Text("Zmienić: ${f.label.lowercase()}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("TERAZ · ${vm.nameOf(f.current?.by)}, ${f.current?.at?.take(10).orEmpty()}", style = MaterialTheme.typography.labelSmall)
                    Text(f.current?.text.orEmpty().ifBlank { "—" })
                    Text("NOWE", style = MaterialTheme.typography.labelSmall, color = Orange600)
                    Text(text.ifBlank { "—" })
                    Text("Kolejne ekipy zobaczą nową wartość. Stara zostaje w historii.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { Button(onClick = { save() }) { Text("Zmień") } },
            dismissButton = { TextButton(onClick = { ask = false }) { Text("Anuluj") } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (other) "Inne ustalenie" else f.label) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (other) OutlinedTextField(label, { label = it }, label = { Text("Czego dotyczy") }, modifier = Modifier.fillMaxWidth())
                if (f.key == "entry") {
                    ENTRY_MODES.forEach { (k, l) -> Choice(l, mode == k, ProtocolTeal, Modifier.fillMaxWidth()) { mode = k } }
                    if (mode == "host") {
                        OutlinedTextField(call, { call = it }, label = { Text("Ile minut wcześniej zadzwonić") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    }
                }
                // Szybki wybór (toaleta) — wpisuje się w opis, dopisać szczegóły można dalej.
                f.options.forEach { o ->
                    Choice(o, text.startsWith(o), ProtocolTeal, Modifier.fillMaxWidth()) {
                        val rest = f.options.fold(text) { acc, x -> acc.removePrefix(x) }.trimStart(' ', '—', '-', ',')
                        text = if (rest.isBlank()) o else "$o — $rest"
                    }
                }
                OutlinedTextField(text, { text = it }, label = { Text("Opis") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = capture.photo) { Text("📷") }
                    OutlinedButton(onClick = capture.video) { Text("🎬") }
                    OutlinedButton(onClick = capture.voiceToggle) { Text(if (capture.recording) "■ stop" else "🎤") }
                }
                if (files.isNotEmpty()) Thumbs(vm, files.toList())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val foreign = f.current != null && f.current.by != vm.state.value?.me?.userId
                    if (foreign && f.current?.text != text) ask = true else save()
                },
                enabled = text.isNotBlank() || files.isNotEmpty() || f.key == "entry",
            ) { Text("Zapisz") }
        },
        dismissButton = {
            Row {
                if (other && f.current != null) TextButton(onClick = { askRemove = true }) { Text("Usuń") }
                TextButton(onClick = onDone) { Text("Anuluj") }
            }
        },
    )
}

/** Przekazanie klucza (ze zdjęciem) — także zwrot na magazyn po zakończeniu. */
@Composable
private fun KeyDialog(vm: ProtocolViewModel, onDone: () -> Unit) {
    var holder by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val files = remember { mutableStateListOf<String>() }
    val capture = rememberProtocolCapture(vm, "Rejestr kluczy", "Przekazanie klucza") { id, _, _ -> files.add(id) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Przekaż klucz") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Magazyn", vm.nameOf(vm.state.value?.me?.userId)).forEach { quick ->
                        OutlinedButton(onClick = { holder = quick }) { Text(quick) }
                    }
                }
                OutlinedTextField(holder, { holder = it }, label = { Text("Kto ma / gdzie leży") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text("Opis dla kolejnej ekipy") }, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = capture.photo) { Text("📷 Zdjęcie przekazania") }
                if (files.isNotEmpty()) Thumbs(vm, files.toList())
            }
        },
        confirmButton = {
            Button(onClick = { vm.keyMove(holder, note, files.toList()); onDone() }, enabled = holder.isNotBlank()) { Text("Zapisz") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Anuluj") } },
    )
}
