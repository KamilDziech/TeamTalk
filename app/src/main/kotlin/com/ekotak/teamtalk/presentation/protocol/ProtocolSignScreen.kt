package com.ekotak.teamtalk.presentation.protocol

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ekotak.teamtalk.presentation.components.AppTopBar
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import com.ekotak.teamtalk.presentation.theme.Orange600
import java.io.ByteArrayOutputStream

/**
 * PODPIS LIDERA POD ETAPEM (decyzja usera 2026-11-27): podsumowanie etapu,
 * a pod nim podpis palcem. Po podpisie etap czeka na zatwierdzenie inżyniera
 * opiekuna i technologa — odrzucenie wraca do ekipy i trzeba podpisać ponownie.
 */
@Composable
fun ProtocolSignScreen(pairKey: String, onNavigateBack: () -> Unit, vm: ProtocolViewModel) {
    val state by vm.state.collectAsState()
    val pair = state?.pairs?.firstOrNull { it.key == pairKey }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var sending by remember { mutableStateOf(false) }

    Scaffold(topBar = { AppTopBar(title = "Podpis etapu", onNavigateBack = onNavigateBack) }) { padding ->
        if (pair == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { Text("Nie ma takiego etapu.") }
            return@Scaffold
        }
        val na = pair.items.count { it.status == "na" }
        val nc = pair.items.count { it.complianceResult?.ok == false }
        val photos = pair.items.sumOf { i -> i.evidence.count { !it.replaced && it.kind == "photo" } }
        val videos = pair.items.sumOf { i -> i.evidence.count { !it.replaced && it.kind == "video" } }
        val gallery = pair.items.count { "gallery" in it.flags }
        val ready = pair.status == "ready"
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(pair.title, style = MaterialTheme.typography.titleMedium)
                Text(state?.client?.name.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                Text("${pair.done}/${pair.total} punktów · $na „nie dotyczy” · $nc niezgodności", style = MaterialTheme.typography.bodySmall)
                Text("$photos zdjęć · $videos filmów" + if (gallery > 0) " · $gallery punktów z galerii" else "",
                    style = MaterialTheme.typography.bodySmall)
                foldersOf(pair).forEach { f ->
                    Text("✓ ${f.group} · ${f.done}/${f.total}", style = MaterialTheme.typography.labelMedium, color = EkotakGreen)
                }
                Text(
                    "Podpisując potwierdzasz, że etap wykonano zgodnie z protokołem. " +
                        "Następnie zatwierdzą go inżynier opiekun i technolog.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!ready) {
                Text("Etap nie jest gotowy do podpisu.", color = Orange600)
                return@Column
            }
            Text("PODPIS LIDERA", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(
                Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(14.dp)).background(Color.White)
                    .border(1.5.dp, ProtocolTeal, RoundedCornerShape(14.dp))
                    .onSizeChanged { size = it }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { current = listOf(it) },
                            onDrag = { change, _ -> current = current + change.position },
                            onDragEnd = { if (current.size > 1) strokes.add(current); current = emptyList() },
                            onDragCancel = { current = emptyList() },
                        )
                    },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    (strokes + listOf(current)).forEach { pts ->
                        if (pts.size < 2) return@forEach
                        val path = Path().apply {
                            moveTo(pts.first().x, pts.first().y)
                            pts.drop(1).forEach { lineTo(it.x, it.y) }
                        }
                        drawPath(path, Color.Black, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
                if (strokes.isEmpty() && current.isEmpty()) {
                    Text("Podpisz się palcem", color = Color.Gray, modifier = Modifier.align(Alignment.Center))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { strokes.clear() }) { Text("Wyczyść") }
                Spacer(Modifier.weight(1f))
            }
            Button(
                onClick = {
                    sending = true
                    vm.signStage(pair, renderSignature(strokes.toList(), size)) { onNavigateBack() }
                },
                enabled = strokes.isNotEmpty() && !sending,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = EkotakGreen, contentColor = Color.Black),
            ) { Text("Podpisuję — wyślij do zatwierdzenia", fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Podpis jako PNG: czarne linie na białym tle, w rozmiarze pola. */
private fun renderSignature(strokes: List<List<Offset>>, size: IntSize): ByteArray {
    val w = size.width.coerceAtLeast(1)
    val h = size.height.coerceAtLeast(1)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    canvas.drawColor(android.graphics.Color.WHITE)
    val paint = Paint().apply {
        color = android.graphics.Color.BLACK
        strokeWidth = 5f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        isAntiAlias = true
    }
    strokes.forEach { pts ->
        val path = android.graphics.Path()
        path.moveTo(pts.first().x, pts.first().y)
        pts.drop(1).forEach { path.lineTo(it.x, it.y) }
        canvas.drawPath(path, paint)
    }
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    bmp.recycle()
    return out.toByteArray()
}
