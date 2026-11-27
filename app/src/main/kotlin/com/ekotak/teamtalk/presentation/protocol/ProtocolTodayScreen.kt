package com.ekotak.teamtalk.presentation.protocol

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ekotak.teamtalk.presentation.components.AppTopBar
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import com.ekotak.teamtalk.presentation.theme.Orange600
import com.ekotak.teamtalk.presentation.theme.SyncBlue
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * KAFELEK „PROTOKÓŁ" (makieta ekr. 02): niezakończone montaże z dzisiaj.
 * Jeden montaż — od razu jego protokół; kilka — karty przewijane w pionie
 * jak rolki (decyzja usera 2026-11-27). Przewijanie tylko zmienia kartę.
 */
@Composable
fun ProtocolTodayScreen(
    onNavigateBack: () -> Unit,
    onOpen: (String) -> Unit,
    vm: ProtocolTodayViewModel = hiltViewModel(),
) {
    val cards by vm.cards.collectAsState()
    val pending by vm.pending.collectAsState()
    var autoOpened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(cards) {
        val list = cards
        if (!autoOpened && list != null && list.size == 1) {
            autoOpened = true
            onOpen(list.first().job.id)
        }
    }
    Scaffold(topBar = { AppTopBar(title = "Protokół", onNavigateBack = onNavigateBack) }) { padding ->
        val list = cards
        when {
            list == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            list.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Dziś nie masz montażu z protokołem. Montaże planuje koordynator w Harmonogramie.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> {
                val pager = rememberPagerState { list.size }
                Box(Modifier.fillMaxSize().padding(padding)) {
                    VerticalPager(
                        state = pager,
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 64.dp),
                        pageSpacing = 10.dp,
                        modifier = Modifier.fillMaxSize(),
                    ) { page ->
                        ReelCard(list[page], pending, onOpen = { onOpen(list[page].job.id) })
                    }
                    Column(
                        Modifier.align(Alignment.CenterEnd).padding(end = 3.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        repeat(list.size) { i ->
                            Box(
                                Modifier.width(5.dp).height(if (i == pager.currentPage) 16.dp else 5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(if (i == pager.currentPage) ProtocolTeal else MaterialTheme.colorScheme.outlineVariant),
                            )
                        }
                    }
                    if (list.size > 1 && pager.currentPage < list.size - 1) {
                        Text(
                            "↑ przesuń w górę — następny montaż",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReelCard(card: ProtocolTodayViewModel.Card, pending: Int, onOpen: () -> Unit) {
    val job = card.job
    val p = card.protocol
    val today = LocalDate.now()
    val start = job.scheduledAt?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val end = job.endDate?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: start
    val dayNo = if (start != null) ChronoUnit.DAYS.between(start, today).toInt() + 1 else 1
    val days = if (start != null && end != null) ChronoUnit.DAYS.between(start, end).toInt() + 1 else 1
    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(listOf(ProtocolTeal.copy(alpha = 0.16f), MaterialTheme.colorScheme.surface)))
            .border(1.dp, ProtocolTeal.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "Dziś · dzień $dayNo z $days" + if (job.status == "in_progress") " · w trakcie" else "",
            style = MaterialTheme.typography.labelMedium,
            color = Orange600,
        )
        Text(job.client.name, style = MaterialTheme.typography.headlineSmall)
        listOfNotNull(job.client.address, job.client.city).joinToString(", ").takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (p != null) {
            Pill("Część wspólna budowy", if (p.site.confirmed) "✓" else "${p.site.missing} do potw.",
                if (p.site.confirmed) EkotakGreen else Orange600)
            p.pairs.forEach { pair ->
                Pill(pair.title, "${pair.done}/${pair.total}", if (pair.status == "approved") EkotakGreen else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LinearProgressIndicator(
                progress = { if (p.total == 0) 0f else p.done.toFloat() / p.total },
                modifier = Modifier.fillMaxWidth(),
                color = ProtocolTeal,
            )
            Text(
                "${p.crewName ?: ""}${p.leaderId?.let { id -> " · lider " + (p.people.firstOrNull { it.id == id }?.name ?: "") } ?: ""}" +
                    if (pending > 0) " · $pending czeka na wysłanie" else "",
                style = MaterialTheme.typography.labelSmall,
                color = if (pending > 0) SyncBlue else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text("Protokół jeszcze się wczytuje…", style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onOpen,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ProtocolTeal, contentColor = Color.Black),
        ) { Text("Otwórz protokół", fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun Pill(title: String, right: String, color: Color) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(start = 8.dp))
        Text(right, style = MaterialTheme.typography.labelMedium, color = color)
    }
}
