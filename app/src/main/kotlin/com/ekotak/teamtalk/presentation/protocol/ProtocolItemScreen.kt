package com.ekotak.teamtalk.presentation.protocol

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ekotak.teamtalk.data.ble.LeakTestRecorder
import com.ekotak.teamtalk.data.remote.dto.SpEvidenceDto
import com.ekotak.teamtalk.data.remote.dto.SpItemDto
import com.ekotak.teamtalk.data.remote.dto.SpOfferRowDto
import androidx.compose.material3.HorizontalDivider
import com.ekotak.teamtalk.data.remote.dto.SpTextDto
import com.ekotak.teamtalk.domain.montaz.LeakTest
import com.ekotak.teamtalk.presentation.components.AppTopBar
import com.ekotak.teamtalk.presentation.installations.LeakTestCard
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import com.ekotak.teamtalk.presentation.theme.Red600
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * PLANSZA PUNKTU (makieta ekr. 07, 09, 10): opis, stan z umowy, przyciski
 * dowodów (aparat domyślnie), dowody, „nie dotyczy", niezgodność, próba
 * szczelności i „Zatwierdź" — aktywne dopiero przy komplecie dowodów.
 */
@Composable
fun ProtocolItemScreen(
    target: String,
    onNavigateBack: () -> Unit,
    vm: ProtocolViewModel,
) {
    val state by vm.state.collectAsState()
    val busy by vm.busy.collectAsState()
    val found = remember(state, target) { vm.item(target) }
    Scaffold(topBar = { AppTopBar(title = "Punkt", onNavigateBack = onNavigateBack) }) { padding ->
        val (pair, item) = found ?: run {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { Text("Nie ma takiego punktu.") }
            return@Scaffold
        }
        val me = state?.me
        val point = "${item.code}${if (item.instanceLabel.isNotBlank()) ", ${item.instanceLabel}" else ""}"
        // „Zastąp”: stary dowód oznaczamy jako zastąpiony DOPIERO, gdy nowy jest
        // zrobiony/wybrany — anulowanie aparatu czy galerii zostawia obecny.
        var replacing by remember { mutableStateOf<SpEvidenceDto?>(null) }
        var pendingReplace by remember { mutableStateOf<String?>(null) }
        var replacingText by remember { mutableStateOf<SpTextDto?>(null) }
        // Próba szczelności: zdjęcie manometru (tylko aparat) → po 5 s sam start pomiaru.
        var leakArmed by remember { mutableStateOf(false) }
        var leakPhotoAt by remember { mutableStateOf<Long?>(null) }
        val capture = rememberProtocolCapture(
            vm, pair.title, point,
            onCancel = { pendingReplace = null; leakArmed = false },
        ) { id, kind, source ->
            vm.evidence(target, id, kind, source)
            pendingReplace?.let { old -> vm.replace(target, old) }
            pendingReplace = null
            if (leakArmed) {
                leakArmed = false
                leakPhotoAt = System.currentTimeMillis()
            }
        }
        // Dowód TYLKO wskazanego rodzaju (user 2026-11-27): film tam, gdzie wymagany film, inaczej zdjęcie.
        val allowVideo = item.videoMin > 0
        val allowPhoto = item.photoMin > 0 || !allowVideo
        val leak = item.measure == "leak_test"
        var naOpen by remember { mutableStateOf(false) }
        var rejectOpen by remember { mutableStateOf(false) }
        var textOpen by remember { mutableStateOf(false) }
        val closed = item.status == "done" || item.status == "na"

        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box3 {
                Row(verticalAlignment = Alignment.Top) {
                    Text("${item.code} · ${item.label}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    InfoButton(item.label, item.hint, item.examples, vm)
                }
                if (item.instanceLabel.isNotBlank()) Text(item.instanceLabel, style = MaterialTheme.typography.bodyMedium, color = ProtocolTeal)
                Text(pair.title + " · " + statusLabel(item.status), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (item.hint.isNotBlank()) Text(item.hint, style = MaterialTheme.typography.bodySmall)
            }
            item.fix?.let {
                Banner("Do poprawy: ${it.comment} — ${vm.nameOf(it.by)}", Red600)
            }
            if (item.locked) Banner("🔒 Ten punkt zamyka etap — dostępny po wykonaniu wszystkich pozostałych.", MaterialTheme.colorScheme.onSurfaceVariant)

            if (item.offerRows.isNotEmpty()) {
                OfferTable(item.offerRows, state?.contractSignedAt, state?.offerTakenAt)
            } else {
                item.offerLine?.let { line ->
                    Box3 {
                        Text("Z UMOWY", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(line, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            if (item.compliance != null) ComplianceBox(item, vm, target)
            if (leak) {
                LeakBox(
                    item, vm, target,
                    photoAt = leakPhotoAt,
                    takePhoto = { leakArmed = true; capture.photo() },
                )
            }
            if (item.kind in setOf("number", "text", "choice")) AnswerBox(item, vm, target)

            // ── dodaj dowód: tylko wskazany rodzaj, bez głosu i tekstu ──
            if (!leak && !closed) {
                Box3 {
                    Text(
                        if (allowVideo) "DODAJ FILM" else "DODAJ ZDJĘCIE",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (allowPhoto) Adder("📷", "Zdjęcie", true, Modifier.weight(1f), capture.photo)
                        if (allowVideo) Adder("🎬", "Film ${MAX_VIDEO_SEC}s", true, Modifier.weight(1f), capture.video)
                    }
                    if (allowPhoto) TextButton(onClick = capture.gallery) { Text("Dodaj z galerii (zostanie oznaczone „z galerii”)") }
                    if (busy) Text("Zapisuję zdjęcie…", style = MaterialTheme.typography.labelSmall, color = ProtocolTeal)
                }
            }

            // ── dowody ──
            val live = item.evidence.filterNot { it.replaced }
            Box3 {
                Text(
                    "DOWODY · ${item.need.have} z ${item.need.total} wymaganych",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (live.isEmpty()) Text("Brak.", style = MaterialTheme.typography.bodySmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    live.forEach { ev ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            EvidenceThumb(vm, ev.fileId, ev.kind, 84.dp)
                            Text(vm.nameOf(ev.by), style = MaterialTheme.typography.labelSmall)
                            if (!closed) TextButton(onClick = { replacing = ev }) { Text("Zastąp", style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                }
                state?.files?.filter { f -> f.kind == "audio" && live.any { it.fileId == f.id } }?.forEach { f ->
                    Text(
                        when (f.transcriptStatus) {
                            "done" -> "🎤 „${f.transcript.orEmpty()}”"
                            "failed" -> "🎤 transkrypcja nie wyszła — audio jest zapisane"
                            else -> "🎤 transkrypcja w toku…"
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                item.texts.filterNot { it.replaced }.forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("„${t.text}” — ${vm.nameOf(t.by)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        if (!closed) TextButton(onClick = { replacingText = t }) { Text("Zastąp", style = MaterialTheme.typography.labelSmall) }
                    }
                }
                if (pendingReplace != null) {
                    Text("Nowy dowód zastąpi poprzedni dopiero po zapisaniu.", style = MaterialTheme.typography.labelSmall, color = ProtocolTeal)
                }
            }

            if (!closed && item.naAllowed) {
                TextButton(onClick = { naOpen = true }) { Text("Nie dotyczy…") }
            }
            item.na?.let { Banner("Nie dotyczy: ${it.reason} — ${vm.nameOf(it.by)}", MaterialTheme.colorScheme.onSurfaceVariant) }
            if (closed && (me?.isLeader == true || me?.canReview == true)) {
                TextButton(onClick = { rejectOpen = true }) { Text("Do poprawy…", color = Red600) }
            }

            if (!closed) {
                Button(
                    onClick = { vm.approve(target); onNavigateBack() },
                    enabled = item.complete && !item.locked && item.status != "nc_pending",
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ProtocolTeal, contentColor = Color.Black),
                ) { Text("Zatwierdź punkt", fontWeight = FontWeight.Bold) }
            } else {
                Text("Zatwierdzony: ${vm.nameOf(item.doneBy ?: item.na?.by)}", style = MaterialTheme.typography.bodySmall, color = EkotakGreen)
            }
            Spacer(Modifier.height(24.dp))
        }

        if (naOpen) ReasonDialog("Nie dotyczy", "Dlaczego? (obowiązkowo)", onDismiss = { naOpen = false }) { r ->
            vm.notApplicable(target, r); naOpen = false; onNavigateBack()
        }
        if (rejectOpen) ReasonDialog("Do poprawy", "Co poprawić?", onDismiss = { rejectOpen = false }) { r ->
            vm.reject(target, r); rejectOpen = false
        }
        replacing?.let { old ->
            val pick: (() -> Unit) -> Unit = { start -> pendingReplace = old.fileId; replacing = null; start() }
            AlertDialog(
                onDismissRequest = { replacing = null },
                title = { Text("Zastąp dowód") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Obecny zostaje, dopóki nie zapiszesz nowego.", style = MaterialTheme.typography.bodySmall)
                        when (old.kind) {
                            "video" -> OutlinedButton(onClick = { pick(capture.video) }, modifier = Modifier.fillMaxWidth()) { Text("🎬 Nagraj nowy film") }
                            "audio" -> OutlinedButton(onClick = { pick(capture.voiceToggle) }, modifier = Modifier.fillMaxWidth()) {
                                Text("🎤 Nagraj ponownie (Stop w „Dodaj dowód”)")
                            }
                            else -> {
                                OutlinedButton(onClick = { pick(capture.photo) }, modifier = Modifier.fillMaxWidth()) { Text("📷 Zrób nowe zdjęcie") }
                                // Zdjęcie manometru tylko z aparatu (user 2026-11-27).
                                if (!leak) {
                                    OutlinedButton(onClick = { pick(capture.gallery) }, modifier = Modifier.fillMaxWidth()) { Text("🖼 Wybierz z galerii") }
                                }
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { replacing = null }) { Text("Zostaw obecne") } },
            )
        }
        replacingText?.let { old ->
            ReasonDialog("Zastąp notatkę", "Nowa treść (obecna: „${old.text.take(40)}”)", onDismiss = { replacingText = null }) { r ->
                vm.note(target, r, replaceAt = old.at); replacingText = null
            }
        }
        if (textOpen) ReasonDialog("Notatka", "Treść notatki", onDismiss = { textOpen = false }) { r ->
            vm.note(target, r); textOpen = false
        }
    }
}

@Composable
private fun ComplianceBox(item: SpItemDto, vm: ProtocolViewModel, target: String) {
    var nc by remember { mutableStateOf(item.complianceResult?.ok == false) }
    var note by remember { mutableStateOf(item.complianceResult?.note.orEmpty()) }
    Box3 {
        Text("ZGODNOŚĆ Z UMOWĄ", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("Zgodne", !nc && item.complianceResult?.ok == true, EkotakGreen, Modifier.weight(1f)) {
                nc = false; vm.compliance(target, true, "")
            }
            Choice("Niezgodność", nc, Red600, Modifier.weight(1f)) { nc = true }
        }
        if (nc) {
            OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Opis niezgodności") },
                modifier = Modifier.fillMaxWidth(), minLines = 2)
            Text("Dodaj zdjęcie poniżej. Biuro, koordynator i opiekun dostaną informację; do decyzji punkt nie da się zatwierdzić.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = { vm.compliance(target, false, note) }, enabled = note.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Text("Zgłoś niezgodność")
            }
        }
        item.decision?.let {
            Text("Decyzja biura: ${if (it.accepted) "zatwierdzona" else "odrzucona"} — ${vm.nameOf(it.by)} ${it.comment}",
                style = MaterialTheme.typography.bodySmall, color = if (it.accepted) EkotakGreen else Red600)
        }
    }
}

/** Próba szczelności: manometr UT336P (40 min, 4–6 bar, spadek ≤ 0,05 bar) albo wpis ręczny. */
@Composable
private fun LeakBox(
    item: SpItemDto,
    vm: ProtocolViewModel,
    target: String,
    photoAt: Long?,
    takePhoto: () -> Unit,
) {
    val r = item.measureResult
    if (r != null) {
        val passed = r["passed"]?.jsonPrimitive?.booleanOrNull == true
        Banner(
            "Próba ${if (passed) "zaliczona" else "NIEZALICZONA"}: start ${r["startBar"]?.jsonPrimitive?.doubleOrNull ?: "—"} bar" +
                " → ${r["endBar"]?.jsonPrimitive?.doubleOrNull ?: "—"} bar",
            if (passed) EkotakGreen else Red600,
        )
    }
    LeakTestCard(
        // Najpierw połączenie, potem zdjęcie manometru (tylko aparat), 5 s po nim sam start.
        startGate = { inRange, start -> LeakPhotoGate(inRange, photoAt, takePhoto, start) },
        applyLabel = "Wpiszę wynik próby do punktu „${item.code}${if (item.instanceLabel.isNotBlank()) ", ${item.instanceLabel}" else ""}” i dołączę wykres jako zdjęcie.",
        onApply = { test: LeakTestRecorder.State, png: ByteArray ->
            val v = test.verdict
            if (v != null) {
                vm.leakTest(target, buildJsonObject {
                    put("passed", v.passed)
                    v.startBar?.let { put("startBar", Math.round(it * 100) / 100.0) }
                    v.endBar?.let { put("endBar", Math.round(it * 100) / 100.0) }
                    v.dropBar?.let { put("dropBar", Math.round(it * 1000) / 1000.0) }
                    put("durationMin", (LeakTest.DURATION_MS / 60_000).toInt())
                    put("source", "ut336p")
                    put("reasons", v.reasons.joinToString("; "))
                }, png)
            }
        },
    )
    var manual by remember { mutableStateOf(false) }
    TextButton(onClick = { manual = !manual }) { Text(if (manual) "Ukryj wpis ręczny" else "Wpisz wynik ręcznie") }
    if (manual) {
        var start by remember { mutableStateOf("") }
        var end by remember { mutableStateOf("") }
        var ok by remember { mutableStateOf(false) }
        Box3 {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(start, { start = it }, label = { Text("Start [bar]") }, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(end, { end = it }, label = { Text("Po 40 min [bar]") }, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = ok, onCheckedChange = { ok = it })
                Text("Bez spadku i bez skoków — zaliczona")
            }
            if (item.evidence.none { !it.replaced && it.kind == "photo" }) {
                OutlinedButton(onClick = takePhoto, modifier = Modifier.fillMaxWidth()) { Text("📷 Zdjęcie manometru (aparat)") }
            }
            Button(
                onClick = {
                    vm.leakTest(target, buildJsonObject {
                        put("passed", ok)
                        start.replace(',', '.').toDoubleOrNull()?.let { put("startBar", it) }
                        end.replace(',', '.').toDoubleOrNull()?.let { put("endBar", it) }
                        put("durationMin", 40)
                        put("source", "manual")
                    }, null)
                    manual = false
                },
                enabled = start.isNotBlank() && end.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Zapisz wynik") }
        }
    }
}

/** Tabelka „Z umowy (podpisana dd.MM)" — jak w makiecie punktu zgodności. */
@Composable
private fun OfferTable(rows: List<SpOfferRowDto>, signedAt: String?, takenAt: String?) {
    fun dm(iso: String) = iso.take(10).split("-").let { if (it.size == 3) "${it[2]}.${it[1]}" else iso }
    val head = when {
        signedAt != null -> "Z UMOWY (PODPISANA ${dm(signedAt)})"
        takenAt != null -> "Z UMOWY (STAN Z ${dm(takenAt)})"
        else -> "Z UMOWY"
    }
    Box3 {
        Text(head, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        rows.forEachIndexed { i, r ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(r.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f))
                Text(r.value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Zdjęcie manometru zamiast przycisku Start: po zdjęciu odliczanie 5 s i start 40 min. */
@Composable
private fun LeakPhotoGate(inRange: Boolean, photoAt: Long?, takePhoto: () -> Unit, start: () -> Unit) {
    if (photoAt == null) {
        Button(
            onClick = takePhoto,
            enabled = inRange,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ProtocolTeal, contentColor = Color.Black),
        ) { Text("📷 Zdjęcie manometru — start po 5 s", fontWeight = FontWeight.Bold) }
        return
    }
    var left by remember(photoAt) { mutableStateOf(5) }
    LaunchedEffect(photoAt) {
        while (true) {
            val rest = 5_000 - (System.currentTimeMillis() - photoAt)
            if (rest <= 0) break
            left = ((rest + 999) / 1000).toInt()
            delay(200)
        }
        start()
    }
    Text("Zdjęcie zapisane — próba rusza za $left s…", style = MaterialTheme.typography.titleSmall, color = ProtocolTeal)
}

@Composable
private fun AnswerBox(item: SpItemDto, vm: ProtocolViewModel, target: String) {
    var value by remember(item.answer) { mutableStateOf(item.answer.orEmpty()) }
    Box3 {
        Text("ODPOWIEDŹ", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (item.kind == "choice" && item.options.isNotEmpty()) {
            item.options.forEach { o ->
                Choice(o, value == o, ProtocolTeal, Modifier.fillMaxWidth()) { value = o; vm.answer(target, o) }
            }
        } else {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(if (item.unit.isNotBlank()) item.unit else "odpowiedź") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = if (item.kind == "number") KeyboardType.Decimal else KeyboardType.Text),
            )
            OutlinedButton(onClick = { vm.answer(target, value) }, enabled = value.isNotBlank()) { Text("Zapisz odpowiedź") }
        }
    }
}

@Composable
internal fun Box3(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

@Composable
internal fun Banner(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(10.dp)).padding(10.dp),
    )
}

@Composable
private fun Adder(icon: String, label: String, required: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp))
            .border(1.dp, if (required) ProtocolTeal else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(icon, style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
internal fun Choice(label: String, selected: Boolean, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Text(
        label,
        modifier = modifier.clip(RoundedCornerShape(12.dp))
            .border(1.dp, if (selected) color else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .background(if (selected) color.copy(alpha = 0.15f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(14.dp),
        color = if (selected) color else MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
internal fun ReasonDialog(title: String, hint: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, label = { Text(hint) }, minLines = 2, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { Button(onClick = { onOk(text) }, enabled = text.isNotBlank()) { Text("Zapisz") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}
