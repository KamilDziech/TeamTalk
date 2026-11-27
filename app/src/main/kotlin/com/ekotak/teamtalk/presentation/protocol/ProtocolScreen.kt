package com.ekotak.teamtalk.presentation.protocol

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ekotak.teamtalk.data.remote.dto.SpItemDto
import com.ekotak.teamtalk.data.remote.dto.SpPairDto
import com.ekotak.teamtalk.data.remote.dto.StageProtocolDto
import com.ekotak.teamtalk.presentation.components.AppTopBar
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import com.ekotak.teamtalk.presentation.theme.Orange600
import com.ekotak.teamtalk.presentation.theme.Red600
import com.ekotak.teamtalk.presentation.theme.SyncBlue
import kotlinx.coroutines.launch

/** Akcent modułu Protokół (kafelek, zakładki, przyciski) — jak w makiecie. */
val ProtocolTeal = Color(0xFF2DD4BF)

private val CLOSED = setOf("done", "na")

/**
 * „Do wykonania ⇄ Wykonano" (moduł Protokoły, makieta ekr. 05 i 11).
 * Przesunięcie w poziomie zmienia TYLKO ekran — nigdy nic nie zatwierdza
 * (rękawice). Zatwierdza się przyciskiem na planszy punktu.
 */
@Composable
fun ProtocolScreen(
    onNavigateBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenSite: () -> Unit,
    vm: ProtocolViewModel,
) {
    val state by vm.state.collectAsState()
    val pending by vm.pending.collectAsState()
    val busy by vm.busy.collectAsState()
    val message by vm.message.collectAsState()

    Scaffold(topBar = { AppTopBar(title = "Protokół", onNavigateBack = onNavigateBack) }) { padding ->
        val s = state
        if (s == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (busy) CircularProgressIndicator() else Text(message ?: "Brak protokołu.", modifier = Modifier.padding(24.dp))
            }
            return@Scaffold
        }
        val pager = rememberPagerState { 2 }
        val scope = rememberCoroutineScope()
        val open = s.pairs.sumOf { p -> p.items.count { it.status !in CLOSED } }
        val closed = s.pairs.sumOf { p -> p.items.count { it.status in CLOSED } }
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp)) {
            Header(s, pending)
            Spacer(Modifier.height(8.dp))
            TabRow(selectedTabIndex = pager.currentPage, containerColor = MaterialTheme.colorScheme.surface) {
                Tab(selected = pager.currentPage == 0, onClick = { scope.launch { pager.animateScrollToPage(0) } },
                    text = { Text("Do wykonania · $open") })
                Tab(selected = pager.currentPage == 1, onClick = { scope.launch { pager.animateScrollToPage(1) } },
                    text = { Text("Wykonano · $closed") })
            }
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                if (page == 0) TodoPage(s, vm, onOpenItem, onOpenSite) else DonePage(s, vm, onOpenItem, onOpenSite)
            }
        }
    }
}

@Composable
private fun Header(s: StageProtocolDto, pending: Int) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.client.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(s.crewName ?: "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        s.client.address?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val pct = if (s.total == 0) 0f else s.done.toFloat() / s.total
        LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth(), color = ProtocolTeal)
        Row {
            Text(
                s.pairs.joinToString(" · ") { "${it.title}: ${if (it.total == 0) 0 else it.done * 100 / it.total}%" },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (pending > 0) "↑ $pending czeka" else "wszystko wysłane",
                style = MaterialTheme.typography.labelSmall,
                color = if (pending > 0) SyncBlue else EkotakGreen,
            )
        }
    }
}

@Composable
private fun TodoPage(s: StageProtocolDto, vm: ProtocolViewModel, onOpenItem: (String) -> Unit, onOpenSite: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!s.site.confirmed) {
            item(key = "site") {
                SiteCard(
                    title = "Część wspólna budowy",
                    sub = "${s.site.missing} do potwierdzenia — gruz, brama, klucze, prąd",
                    color = Orange600,
                    onClick = onOpenSite,
                )
            }
        }
        for (pair in s.pairs) {
            val open = pair.items.filter { it.status !in CLOSED }
            item(key = "h-${pair.key}") { PairHeader(pair) }
            if (pair.templates.any { it.repeat == "fitting" }) {
                item(key = "fit-${pair.key}") { FittingBar(pair, vm) }
            }
            if (open.isEmpty()) {
                item(key = "empty-${pair.key}") {
                    Text(
                        if (pair.status == "approved") "Etap zatwierdzony." else "Wszystko wykonane — zatwierdzenie na ekranie „Wykonano”.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
            items(open, key = { "i-${it.target}" }) { ItemRow(it, onClick = { onOpenItem(it.target) }) }
        }
        item { Spacer(Modifier.height(32.dp)) }
    }
}

@Composable
private fun DonePage(s: StageProtocolDto, vm: ProtocolViewModel, onOpenItem: (String) -> Unit, onOpenSite: () -> Unit) {
    var confirm by remember { mutableStateOf<SpPairDto?>(null) }
    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (s.site.confirmed) {
            item(key = "site") {
                SiteCard("Część wspólna budowy", "potwierdzona przez tę ekipę", EkotakGreen, onOpenSite)
            }
        }
        for (pair in s.pairs) {
            val done = pair.items.filter { it.status in CLOSED }
            item(key = "h-${pair.key}") { PairHeader(pair) }
            items(done, key = { "d-${it.target}" }) { ItemRow(it, onClick = { onOpenItem(it.target) }, by = vm.nameOf(it.doneBy ?: it.na?.by)) }
            if (pair.status == "ready" && s.me.canApprove) {
                item(key = "ap-${pair.key}") {
                    Button(
                        onClick = { confirm = pair },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EkotakGreen, contentColor = Color.Black),
                    ) { Text("Zatwierdź ${pair.title} (lider)", fontWeight = FontWeight.Bold) }
                }
            } else if (pair.status == "ready") {
                item(key = "ap-${pair.key}") {
                    Text("Gotowe — czeka na zatwierdzenie lidera.", style = MaterialTheme.typography.bodySmall, color = Orange600,
                        modifier = Modifier.padding(8.dp))
                }
            }
        }
        item { Spacer(Modifier.height(32.dp)) }
    }
    confirm?.let { pair ->
        val na = pair.items.count { it.status == "na" }
        val nc = pair.items.count { it.complianceResult?.ok == false }
        val photos = pair.items.sumOf { i -> i.evidence.count { !it.replaced && it.kind == "photo" } }
        val videos = pair.items.sumOf { i -> i.evidence.count { !it.replaced && it.kind == "video" } }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Zatwierdzić ${pair.title}?") },
            text = {
                Text(
                    "${pair.total} punktów · $na „nie dotyczy” · $nc niezgodności (rozstrzygnięte) · $photos zdjęć, $videos filmów.\n\n" +
                        "Kolejny etap zostanie odblokowany, a koordynator i biuro dostaną informację.",
                )
            },
            confirmButton = {
                Button(onClick = { vm.approveStage(pair); confirm = null }) { Text("Zatwierdzam") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Wróć") } },
        )
    }
}

@Composable
private fun SiteCard(title: String, sub: String, color: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = color)
        }
        Text("›", style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun PairHeader(pair: SpPairDto) {
    Column(Modifier.padding(top = 8.dp, start = 2.dp)) {
        Row {
            Text(pair.title.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("${pair.done}/${pair.total}", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        pair.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = SyncBlue) }
    }
}

/** Złączki: numer kolejny jak marker na budowie; „Połącz" = jedno zdjęcie na dwa numery. */
@Composable
private fun FittingBar(pair: SpPairDto, vm: ProtocolViewModel) {
    val next = (pair.fittings.flatMap { it.numbers }.maxOrNull() ?: 0) + 1
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { vm.addFitting(pair, joined = true) }, modifier = Modifier.weight(1f).height(48.dp)) {
            Text("Połącz $next i ${next + 1}")
        }
        Button(
            onClick = { vm.addFitting(pair, joined = false) },
            modifier = Modifier.weight(1f).height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ProtocolTeal, contentColor = Color.Black),
        ) { Text("+ Złączka $next", fontWeight = FontWeight.Bold) }
    }
}

fun statusColor(status: String): Color = when (status) {
    "done", "na" -> EkotakGreen
    "in_progress" -> Orange600
    "fix", "nc_pending", "nc_rejected" -> Red600
    else -> Color.Transparent
}

fun statusLabel(status: String): String = when (status) {
    "todo" -> "Do zrobienia"
    "in_progress" -> "W trakcie"
    "done" -> "Wykonano"
    "na" -> "Nie dotyczy"
    "fix" -> "Do poprawy"
    "nc_pending" -> "Niezgodność — czeka na biuro"
    "nc_rejected" -> "Niezgodność odrzucona"
    else -> status
}

/** Wymagane dowody jako ikony: 📷×2 🎬 manometr umowa. */
fun needIcons(i: SpItemDto): String = listOfNotNull(
    if (i.photoMin > 0) "📷" + if (i.photoMin > 1) "×${i.photoMin}" else "" else null,
    if (i.videoMin > 0) "🎬" else null,
    if (i.measure != null) "manometr" else null,
    if (i.compliance != null) "zgodność z umową" else null,
    if (i.kind in setOf("number", "text", "choice")) "odpowiedź" else null,
).joinToString(" · ")

@Composable
private fun ItemRow(item: SpItemDto, onClick: () -> Unit, by: String? = null) {
    val color = statusColor(item.status)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).height(56.dp).background(color))
        Text(item.code, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(34.dp).padding(start = 8.dp))
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                item.label + if (item.instanceLabel.isNotBlank()) " — ${item.instanceLabel}" else "",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = when {
                item.locked -> "🔒 po wszystkich pozostałych punktach"
                item.status == "fix" -> "do poprawy: ${item.fix?.comment.orEmpty()}"
                item.status == "nc_pending" -> "⚠ niezgodność czeka na biuro"
                by != null && item.status == "na" -> "nie dotyczy: ${item.na?.reason.orEmpty()}"
                by != null -> "$by · ${item.doneAt?.take(16)?.replace('T', ' ').orEmpty()}"
                else -> needIcons(item)
            }
            Text(sub, style = MaterialTheme.typography.labelSmall,
                color = if (item.status in setOf("fix", "nc_pending")) Red600 else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (item.need.total > 0) {
            Text("${item.need.have}/${item.need.total}", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
