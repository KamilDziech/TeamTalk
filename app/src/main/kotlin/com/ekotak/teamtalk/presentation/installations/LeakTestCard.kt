package com.ekotak.teamtalk.presentation.installations

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ekotak.teamtalk.data.ble.LeakTestRecorder
import com.ekotak.teamtalk.data.ble.Ut336pClient
import com.ekotak.teamtalk.domain.montaz.LeakTest
import com.ekotak.teamtalk.presentation.crm.SectionCard
import com.ekotak.teamtalk.presentation.crm.SectionGap
import com.ekotak.teamtalk.presentation.crm.SectionTitle
import com.ekotak.teamtalk.presentation.theme.OkGreen
import com.ekotak.teamtalk.presentation.theme.Red600
import com.ekotak.teamtalk.presentation.theme.SyncBlue
import kotlin.math.min

/**
 * PRÓBA SZCZELNOŚCI Z UT336P — karta nad pytaniami „Próby i pomiary”.
 *
 * Przebieg: połącz z miernikiem → nabij 4–6 bar → Start → 40 minut (także
 * przy zgaszonym ekranie) → wynik. Zaliczona próba jednym przyciskiem
 * wypełnia ciśnienie, czas i „szczelna” oraz przypina wykres jako zdjęcie.
 * Wpisanie ręczne zostaje — karta jest dodatkiem, nie bramką.
 */
@Composable
fun LeakTestCard(
    /** Co dokładnie trafi do protokołu — jedno zdanie nad przyciskiem „Wpisz”. */
    applyLabel: String = "",
    onApply: (LeakTestRecorder.State, ByteArray) -> Unit = { _, _ -> },
    /**
     * Zamiast przycisku Start (protokół etapowy): zdjęcie manometru, po którym
     * próba rusza sama. Dostaje „gotowe do startu" (ciśnienie w zakresie i czujnik
     * temperatury podłączony) i funkcję startu z id zdjęcia startowego.
     */
    startGate: (@Composable (ready: Boolean, start: (startPhotoId: String?) -> Unit) -> Unit)? = null,
    /** Punkt protokołu etapowego, do którego należy próba (zapis nieudanych w tle). */
    target: String? = null,
    /** Zamiast panelu wyniku (protokół etapowy): zdjęcie na koniec / opis nieudanej. */
    donePanel: (@Composable (test: LeakTestRecorder.State, reset: () -> Unit) -> Unit)? = null,
    viewModel: LeakTestViewModel = hiltViewModel(),
) {
    val meter by viewModel.meterState.collectAsState()
    val test by viewModel.testState.collectAsState()
    val permissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted -> if (granted.values.all { it }) viewModel.connect() }

    // Ta sama instalacja i — w protokole etapowym — ten sam punkt (R1 ≠ R2).
    val mine = (test.installationId == null || test.installationId == viewModel.installationId) &&
        (target == null || test.target == null || test.target == target)
    // Nieudana próba innego punktu jest już w jego historii — nie blokuje tego punktu.
    val staleOther = !mine && test.phase == LeakTestRecorder.Phase.DONE && test.saved &&
        (test.cancelled || test.verdict?.passed != true)
    androidx.compose.runtime.LaunchedEffect(staleOther) { if (staleOther) viewModel.reset() }

    SectionCard {
        SectionTitle(
            text = "Próba szczelności z UT336P",
            accent = when {
                !mine && test.phase == LeakTestRecorder.Phase.RUNNING -> "inny montaż"
                test.phase == LeakTestRecorder.Phase.RUNNING ->
                    "zostało ${LeakTest.clock(LeakTest.DURATION_MS - test.elapsedMs)}"
                else -> null
            },
        )
        SectionGap()

        if (!mine) {
            Text(
                text = "Telefon prowadzi właśnie próbę dla innego montażu albo innego punktu. " +
                    "Poczekaj na jej koniec albo przerwij ją tam.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }

        when (test.phase) {
            LeakTestRecorder.Phase.IDLE -> IdlePanel(
                meter = meter,
                onConnect = {
                    if (viewModel.hasPermissions()) viewModel.connect()
                    else permissions.launch(Ut336pClient.requiredPermissions())
                },
                onDisconnect = viewModel::disconnect,
                onStart = { photoId -> viewModel.start(target, photoId) },
                startGate = startGate,
            )

            LeakTestRecorder.Phase.RUNNING -> {
                MeterLine(meter)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { test.elapsedMs.toFloat() / LeakTest.DURATION_MS },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                val v = test.verdict
                Text(
                    text = "Start ${v?.startBar?.let { LeakTest.fmt(it) } ?: "…"} bar" +
                        (meter.reading?.let { r ->
                            v?.startBar?.let { " · zmiana ${signed(r.bar - it)} bar" }
                        } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "Telefon możesz zgasić — próba biegnie w tle, licznik jest w powiadomieniu. " +
                        "Nie dobijaj ciśnienia: każdy skok kończy próbę jako niezaliczoną.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                LeakChart(test)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = viewModel::cancel, modifier = Modifier.fillMaxWidth()) {
                    Text(if (target != null) "Przerwij próbę (zapisze się jako nieudana)" else "Przerwij próbę")
                }
            }

            LeakTestRecorder.Phase.DONE -> if (donePanel != null) donePanel(test, viewModel::reset) else DonePanel(
                test = test,
                applyLabel = applyLabel,
                onApply = {
                    val verdict = test.verdict ?: return@DonePanel
                    val png = LeakTestChart.renderPng(test.samples, verdict, test.startedAt, test.meterAddress)
                    onApply(test, png)
                    viewModel.reset()
                },
                onReset = viewModel::reset,
            )
        }
    }
}

@Composable
private fun IdlePanel(
    meter: Ut336pClient.State,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onStart: (startPhotoId: String?) -> Unit,
    startGate: (@Composable (ready: Boolean, start: (startPhotoId: String?) -> Unit) -> Unit)? = null,
) {
    when (meter.status) {
        Ut336pClient.Status.IDLE, Ut336pClient.Status.ERROR -> {
            Text(
                text = meter.error ?: "Włącz manometr i rozłącz go w aplikacji iENV2.0 — " +
                    "miernik rozmawia naraz tylko z jednym telefonem.",
                style = MaterialTheme.typography.bodySmall,
                color = if (meter.error != null) Red600 else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) { Text("Połącz z UT336P") }
        }

        Ut336pClient.Status.SCANNING, Ut336pClient.Status.CONNECTING, Ut336pClient.Status.CONNECTED -> {
            Text(
                text = when (meter.status) {
                    Ut336pClient.Status.SCANNING -> "Szukam miernika…"
                    Ut336pClient.Status.CONNECTING -> meter.error ?: "Łączę z ${meter.deviceName ?: "UT336P"}…"
                    else -> "Połączono — czekam na pierwszy odczyt…"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = SyncBlue,
            )
            TextButton(onClick = onDisconnect) { Text("Anuluj") }
        }

        Ut336pClient.Status.LIVE -> {
            MeterLine(meter)
            val bar = meter.reading?.bar
            val inRange = bar != null && bar >= LeakTest.START_MIN_BAR && bar <= LeakTest.START_MAX_BAR
            // Czujnik temperatury jest wymagany (user 2026-12-09) — wykres ma pokazać,
            // czy spadek ciśnienia nie wynika ze stygnięcia powietrza.
            val tempOk = meter.reading?.tempC != null
            val ready = inRange && tempOk
            Text(
                text = when {
                    !tempOk -> "Podłącz czujnik temperatury do UT336P — bez odczytu temperatury próby nie da się zacząć."
                    inRange -> "Ciśnienie w zakresie. Odczekaj, aż się ustabilizuje po nabijaniu, i zacznij próbę."
                    else -> "Nabij instalację do ${LeakTest.fmt(LeakTest.START_MIN_BAR)}–" +
                        "${LeakTest.fmt(LeakTest.START_MAX_BAR)} bar — wtedy odblokuje się start."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (!tempOk) Red600 else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            if (startGate != null) {
                startGate(ready, onStart)
                TextButton(onClick = onDisconnect) { Text("Rozłącz") }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { onStart(null) }, enabled = ready, modifier = Modifier.weight(1f)) {
                        Text("Start próby (40 min)")
                    }
                    TextButton(onClick = onDisconnect) { Text("Rozłącz") }
                }
            }
        }
    }
}

@Composable
private fun DonePanel(
    test: LeakTestRecorder.State,
    applyLabel: String,
    onApply: () -> Unit,
    onReset: () -> Unit,
) {
    val v = test.verdict
    when {
        test.cancelled || v == null -> {
            Text(
                text = "Próba przerwana — bez wyniku.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onReset, modifier = Modifier.fillMaxWidth()) { Text("Nowa próba") }
        }

        v.passed -> {
            Text(
                text = "ZALICZONA",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = OkGreen,
            )
            Summary(v)
            Spacer(Modifier.height(8.dp))
            LeakChart(test)
            Spacer(Modifier.height(8.dp))
            Text(
                text = applyLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onApply, modifier = Modifier.fillMaxWidth()) { Text("Wpisz do protokołu") }
            TextButton(onClick = onReset) { Text("Odrzuć wynik") }
        }

        else -> {
            Text(
                text = "NIEZALICZONA",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Red600,
            )
            v.reasons.forEach {
                Text("• $it", style = MaterialTheme.typography.bodySmall, color = Red600)
            }
            Summary(v)
            Spacer(Modifier.height(8.dp))
            LeakChart(test)
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Usuń przyczynę, nabij ponownie i powtórz próbę — niezaliczona nie trafia do protokołu.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onReset, modifier = Modifier.fillMaxWidth()) { Text("Nowa próba") }
        }
    }
}

@Composable
private fun Summary(v: LeakTest.Verdict) {
    Text(
        text = listOfNotNull(
            v.startBar?.let { "start ${LeakTest.fmt(it)} bar" },
            v.endBar?.let { "koniec ${LeakTest.fmt(it)} bar" },
            v.dropBar?.let { "spadek ${LeakTest.fmt(it)} bar (dop. ${LeakTest.fmt(LeakTest.MAX_DROP_BAR)})" },
        ).joinToString(" · "),
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun MeterLine(meter: Ut336pClient.State) {
    val live = meter.status == Ut336pClient.Status.LIVE
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = meter.reading?.let { "${LeakTest.fmt(it.bar)} bar" } ?: "— bar",
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            color = if (live) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        meter.reading?.tempC?.let {
            Text(
                text = "%.1f °C".format(it).replace('.', ','),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Text(
        text = if (live) "${meter.deviceName ?: "UT336P"} · na żywo" else meter.error ?: "Miernik: brak odczytu",
        style = MaterialTheme.typography.labelSmall,
        color = if (live) OkGreen else Red600,
    )
}

/** Przebieg na ekranie — ta sama skala co w PNG do protokołu; pomarańczowa linia = temperatura. */
@Composable
fun LeakChart(test: LeakTestRecorder.State) {
    val samples = test.samples
    val start = test.verdict?.startBar
    val scale = LeakChartScale.of(samples, start)
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(140.dp)) {
        fun x(ms: Long) = size.width * (min(ms, LeakTest.DURATION_MS).toFloat() / LeakTest.DURATION_MS)
        fun y(bar: Double) =
            size.height - size.height * ((bar - scale.minBar) / (scale.maxBar - scale.minBar)).toFloat()
        for (m in 0..40 step 10) {
            val gx = x(m * 60_000L)
            drawLine(grid, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
        }
        start?.let {
            val ly = y(it - LeakTest.MAX_DROP_BAR)
            drawLine(
                Red600, Offset(0f, ly), Offset(size.width, ly), strokeWidth = 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
            )
        }
        if (samples.size > 1) {
            val path = Path()
            samples.forEachIndexed { i, s ->
                if (i == 0) path.moveTo(x(s.atMs), y(s.bar)) else path.lineTo(x(s.atMs), y(s.bar))
            }
            drawPath(path, line, style = Stroke(width = 3f))
        }
        val temps = samples.filter { it.tempC != null }
        if (temps.size > 1) {
            val lo = temps.minOf { it.tempC!! }
            val hi = temps.maxOf { it.tempC!! }
            val mid = (lo + hi) / 2
            val half = maxOf(1.0, (hi - lo) / 2 * 1.3)
            fun ty(t: Double) = size.height - size.height * ((t - (mid - half)) / (2 * half)).toFloat()
            val tp = Path()
            temps.forEachIndexed { i, s ->
                if (i == 0) tp.moveTo(x(s.atMs), ty(s.tempC!!)) else tp.lineTo(x(s.atMs), ty(s.tempC!!))
            }
            drawPath(tp, TempOrange, style = Stroke(width = 2f))
        }
    }
}

internal val TempOrange = androidx.compose.ui.graphics.Color(0xFFE67814)

/** „18,5 °C" — temperatura z próbki; „—" bez czujnika. */
fun tempLabel(t: Double?): String = t?.let { "%.1f °C".format(it).replace('.', ',') } ?: "— °C"

private fun signed(v: Double): String = (if (v >= 0) "+" else "−") + LeakTest.fmt(kotlin.math.abs(v))
