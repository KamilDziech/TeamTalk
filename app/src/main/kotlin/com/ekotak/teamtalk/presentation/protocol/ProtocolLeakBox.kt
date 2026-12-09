package com.ekotak.teamtalk.presentation.protocol

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.ekotak.teamtalk.data.ble.LeakTestRecorder
import com.ekotak.teamtalk.data.remote.dto.SpItemDto
import com.ekotak.teamtalk.data.remote.dto.SpMeasureAttemptDto
import com.ekotak.teamtalk.domain.montaz.LeakTest
import com.ekotak.teamtalk.presentation.installations.LeakChart
import com.ekotak.teamtalk.presentation.installations.LeakTestCard
import com.ekotak.teamtalk.presentation.installations.tempLabel
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import com.ekotak.teamtalk.presentation.theme.Red600
import kotlinx.coroutines.delay
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/** Co ma być na zdjęciu manometru — start i koniec próby (user 2026-12-09). */
private const val PHOTO_RULE =
    "Zdjęcie z dalsza: ma być widoczny czerwony manometr UT336P razem z opisaną rurą, " +
        "żeby było wiadomo, do czego służy. Tylko aparat."

/**
 * PRÓBA SZCZELNOŚCI w punkcie protokołu etapowego (decyzje 2026-12-09):
 * połączenie z UT336P (czujnik temperatury wymagany) → zdjęcie manometru →
 * po 5 s sam start 40 min → zaliczona: zdjęcie manometru na koniec zapisuje
 * próbę; nieudana/przerwana: zapis sam, opis tekstem lub głosem opcjonalny.
 * Wpisu ręcznego nie ma. Pod kartą historia wszystkich prób punktu.
 */
@Composable
internal fun ProtocolLeakBox(
    item: SpItemDto,
    vm: ProtocolViewModel,
    target: String,
    pairTitle: String,
    point: String,
    closed: Boolean,
) {
    val context = LocalContext.current
    val busy by vm.busy.collectAsState()
    val message by vm.message.collectAsState()

    var shotFile by remember { mutableStateOf<File?>(null) }
    var onShot by remember { mutableStateOf<((String) -> Unit)?>(null) }
    var startPhotoId by remember { mutableStateOf<String?>(null) }
    var startPhotoAt by remember { mutableStateOf<Long?>(null) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = shotFile ?: return@rememberLauncherForActivityResult
        val then = onShot
        shotFile = null
        onShot = null
        if (!ok || then == null) {
            f.delete()
            return@rememberLauncherForActivityResult
        }
        vm.leakPhoto(f, pairTitle, point, then)
    }

    fun takeManometerPhoto(then: (String) -> Unit) {
        vm.clearMessage()
        val f = vm.newCaptureFile("jpg")
        shotFile = f
        onShot = then
        camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f))
    }

    val r = item.measureResult
    val passedAlready = r?.get("passed")?.jsonPrimitive?.booleanOrNull == true
    if (passedAlready) {
        Banner(
            "Próba zaliczona: start ${r?.get("startBar")?.jsonPrimitive?.content ?: "—"} bar" +
                " → ${r?.get("endBar")?.jsonPrimitive?.content ?: "—"} bar",
            EkotakGreen,
        )
    }

    if (!closed && (!passedAlready || item.status == "fix")) {
        LeakTestCard(
            target = target,
            startGate = { ready, start ->
                Text(PHOTO_RULE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                LeakPhotoGate(
                    ready = ready,
                    busy = busy,
                    photoAt = startPhotoAt,
                    takePhoto = {
                        takeManometerPhoto { id ->
                            startPhotoId = id
                            startPhotoAt = System.currentTimeMillis()
                        }
                    },
                    start = {
                        val id = startPhotoId
                        startPhotoAt = null
                        startPhotoId = null
                        start(id)
                    },
                )
            },
            donePanel = { test, reset ->
                LeakDone(
                    test = test,
                    vm = vm,
                    busy = busy,
                    onEndPhoto = { takeManometerPhoto { id -> vm.leakPassed(test, id) { reset() } } },
                    onNew = reset,
                )
            },
        )
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Red600) }
    }

    if (item.measureAttempts.isNotEmpty()) {
        AttemptHistory(item.measureAttempts, vm, target, pairTitle, point, closed)
    }
}

@Composable
private fun LeakPhotoGate(ready: Boolean, busy: Boolean, photoAt: Long?, takePhoto: () -> Unit, start: () -> Unit) {
    if (photoAt == null) {
        Button(
            onClick = takePhoto,
            enabled = ready && !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ProtocolTeal, contentColor = Color.Black),
        ) { Text(if (busy) "Sprawdzam zdjęcie…" else "📷 Zdjęcie manometru — start po 5 s", fontWeight = FontWeight.Bold) }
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
private fun LeakDone(
    test: LeakTestRecorder.State,
    vm: ProtocolViewModel,
    busy: Boolean,
    onEndPhoto: () -> Unit,
    onNew: () -> Unit,
) {
    val v = test.verdict
    val passed = !test.cancelled && v?.passed == true
    // Nieudana/przerwana zapisuje się sama (zwykle robi to już usługa w tle).
    LaunchedEffect(test.attemptId, passed) { if (!passed) vm.leakFailed(test) }
    val temps = test.samples.mapNotNull { it.tempC }
    val summary = listOfNotNull(
        v?.startBar?.let { "start ${LeakTest.fmt(it)} bar" },
        v?.endBar?.let { "koniec ${LeakTest.fmt(it)} bar" },
        v?.dropBar?.let { "spadek ${LeakTest.fmt(it)} bar" },
        temps.firstOrNull()?.let { "${tempLabel(it)} → ${tempLabel(temps.last())}" },
    ).joinToString(" · ")

    Text(
        if (passed) "ZALICZONA" else if (test.cancelled) "PRZERWANA" else "NIEZALICZONA",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = if (passed) EkotakGreen else Red600,
    )
    if (!passed) v?.reasons?.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = Red600) }
    if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(8.dp))
    LeakChart(test)
    Spacer(Modifier.height(8.dp))
    if (passed) {
        Text(
            "Zrób zdjęcie manometru po próbie — tak samo jak na początku. $PHOTO_RULE Zdjęcie zapisze próbę.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Button(
            onClick = onEndPhoto,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ProtocolTeal, contentColor = Color.Black),
        ) { Text(if (busy) "Sprawdzam zdjęcie…" else "📷 Zdjęcie manometru po próbie", fontWeight = FontWeight.Bold) }
    } else {
        Text(
            "Próba zapisana w historii poniżej — możesz dopisać przyczynę tekstem albo głosem. " +
                "Usuń przyczynę, nabij ponownie i zrób nową próbę.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Button(onClick = onNew, modifier = Modifier.fillMaxWidth()) { Text("Nowa próba") }
    }
}

private fun localTime(iso: String): String = runCatching {
    java.time.Instant.parse(iso).atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("dd.MM HH:mm"))
}.getOrDefault("")

/** Wszystkie próby punktu; przy nieudanych — opis tekstem albo głosem (nieobowiązkowy). */
@Composable
private fun AttemptHistory(
    attempts: List<SpMeasureAttemptDto>,
    vm: ProtocolViewModel,
    target: String,
    pairTitle: String,
    point: String,
    closed: Boolean,
) {
    val st by vm.state.collectAsState()
    var editing by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf("") }
    var voiceId by remember { mutableStateOf<String?>(null) }
    // Osobne nagrywanie: głosówka idzie do próby, nie do dowodów punktu.
    val voice = rememberProtocolCapture(vm, pairTitle, point) { id, kind, _ -> if (kind == "audio") voiceId = id }

    Box3 {
        Text(
            "PRÓBY SZCZELNOŚCI · ${attempts.size}",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        attempts.forEachIndexed { i, a ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val head = when {
                    a.passed -> "zaliczona"
                    a.cancelled -> "przerwana"
                    else -> "niezaliczona"
                }
                Text(
                    "Próba ${i + 1} · ${localTime(a.at)} · $head",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (a.passed) EkotakGreen else Red600,
                )
                Text(
                    listOfNotNull(
                        a.startBar?.let { "start ${LeakTest.fmt(it)} bar" },
                        a.endBar?.let { "koniec ${LeakTest.fmt(it)} bar" },
                        a.tempStartC?.let { "${tempLabel(it)} → ${tempLabel(a.tempEndC)}" },
                        a.durationMin?.let { "${it.toInt()} min" },
                    ).joinToString(" · ") + " — ${vm.nameOf(a.by)}",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (a.reasons.isNotBlank()) Text(a.reasons, style = MaterialTheme.typography.bodySmall, color = Red600)
                if (a.files.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        a.files.forEach { f -> EvidenceThumb(vm, f.fileId, "photo", 64.dp) }
                    }
                }
                a.notes.forEach { n ->
                    val audio = n.fileId?.let { id -> st?.files?.firstOrNull { it.id == id } }
                    val said = when {
                        n.fileId == null -> null
                        audio?.transcriptStatus == "done" -> "🎤 „${audio.transcript.orEmpty()}”"
                        audio?.transcriptStatus == "failed" -> "🎤 nagranie (bez transkrypcji)"
                        else -> "🎤 nagranie — transkrypcja w toku…"
                    }
                    listOfNotNull(n.text.takeIf { it.isNotBlank() }?.let { "„$it”" }, said).forEach {
                        Text("$it — ${vm.nameOf(n.by)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (!a.passed && !closed) {
                    if (editing == a.id) {
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it },
                            label = { Text("Przyczyna (nieobowiązkowo)") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = voice.voiceToggle, modifier = Modifier.weight(1f)) {
                                Text(
                                    when {
                                        voice.recording -> "⏹ Zakończ nagranie"
                                        voiceId != null -> "🎤 Nagraj ponownie"
                                        else -> "🎤 Nagraj głosem"
                                    },
                                )
                            }
                            Button(
                                onClick = {
                                    vm.leakNote(target, a.id, text, voiceId)
                                    editing = null; text = ""; voiceId = null
                                },
                                enabled = !voice.recording && (text.isNotBlank() || voiceId != null),
                                modifier = Modifier.weight(1f),
                            ) { Text("Zapisz opis") }
                        }
                        if (voiceId != null && !voice.recording) {
                            Text("Nagranie gotowe.", style = MaterialTheme.typography.labelSmall, color = ProtocolTeal)
                        }
                        TextButton(onClick = { editing = null; text = ""; voiceId = null }) { Text("Anuluj") }
                    } else {
                        TextButton(onClick = { editing = a.id; text = ""; voiceId = null }) {
                            Text(if (a.notes.isEmpty()) "Dodaj opis przyczyny (tekst lub głos)" else "Dopisz opis")
                        }
                    }
                }
            }
            if (i < attempts.lastIndex) Spacer(Modifier.height(8.dp))
        }
    }
}
