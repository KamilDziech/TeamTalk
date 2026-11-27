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

/**
 * „Do wykonania ⇄ Wykonano" (moduł Protokoły, makieta V2·1 i V2·2): kafel „TERAZ”
 * z częścią wspólną i foldery grup; folder z kompletem przechodzi do „Wykonano”.
 * Przesunięcie w poziomie zmienia TYLKO ekran — nigdy nic nie zatwierdza
 * (rękawice). Zatwierdza się przyciskiem na planszy punktu.
 */
@Composable
fun ProtocolScreen(
    onNavigateBack: () -> Unit,
    onOpenSite: () -> Unit,
    onOpenFolder: (pairKey: String, group: String) -> Unit,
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
        // Liczniki zakładek = kafle (część wspólna + foldery), jak w makiecie V2.
        val folders = s.pairs.flatMap { foldersOf(it) }
        val open = folders.count { !it.closed } + if (s.site.confirmed) 0 else 1
        val closed = folders.count { it.closed } + if (s.site.confirmed) 1 else 0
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
                if (page == 0) TodoPage(s, vm, onOpenSite, onOpenFolder) else DonePage(s, vm, onOpenSite, onOpenFolder)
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
private fun TodoPage(
    s: StageProtocolDto,
    vm: ProtocolViewModel,
    onOpenSite: () -> Unit,
    onOpenFolder: (String, String) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!s.site.confirmed) item(key = "site") { SiteHero(s.site, onOpenSite) }
        for (pair in s.pairs) {
            val open = foldersOf(pair).filterNot { it.closed }
            if (s.pairs.size > 1) item(key = "h-${pair.key}") { PairHeader(pair) }
            if (open.isEmpty()) {
                item(key = "empty-${pair.key}") {
                    Text(
                        if (pair.status == "approved") "${pair.title}: etap zatwierdzony." else "${pair.title}: wszystko wykonane — zatwierdzenie na ekranie „Wykonano”.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
            items(open.chunked(2), key = { row -> "t-${pair.key}-" + row.joinToString("|") { it.group } }) { row ->
                FolderRow(row, vm) { f -> onOpenFolder(pair.key, f.group) }
            }
        }
        item { Spacer(Modifier.height(32.dp)) }
    }
}

@Composable
private fun DonePage(
    s: StageProtocolDto,
    vm: ProtocolViewModel,
    onOpenSite: () -> Unit,
    onOpenFolder: (String, String) -> Unit,
) {
    var confirm by remember { mutableStateOf<SpPairDto?>(null) }
    LazyColumn(contentPadding = PaddingValues(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (s.site.confirmed) item(key = "site") { SiteHero(s.site, onOpenSite) }
        for (pair in s.pairs) {
            val done = foldersOf(pair).filter { it.closed }
            if (s.pairs.size > 1 || done.isNotEmpty()) item(key = "h-${pair.key}") { PairHeader(pair) }
            items(done.chunked(2), key = { row -> "d-${pair.key}-" + row.joinToString("|") { it.group } }) { row ->
                FolderRow(row, vm) { f -> onOpenFolder(pair.key, f.group) }
            }
            if (pair.status == "ready" && s.me.canApprove) {
                item(key = "ap-${pair.key}") {
                    Button(
                        onClick = { confirm = pair },
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EkotakGreen, contentColor = Color.Black),
                    ) { Text("Zatwierdź ${pair.title} (lider)", fontWeight = FontWeight.Bold) }
                }
            } else if (pair.status == "ready") {
                item(key = "ap-${pair.key}") {
                    Text("Gotowe — czeka na zatwierdzenie lidera.", style = MaterialTheme.typography.bodySmall, color = Orange600,
                        modifier = Modifier.padding(8.dp))
                }
            } else if (pair.status == "approved") {
                item(key = "ap-${pair.key}") {
                    Text("Etap zatwierdzony: ${vm.nameOf(pair.approvedBy)}", style = MaterialTheme.typography.bodySmall, color = EkotakGreen,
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
private fun PairHeader(pair: SpPairDto) {
    Column(Modifier.padding(top = 4.dp, start = 2.dp)) {
        Row {
            Text(pair.title.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("${pair.done}/${pair.total}", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        pair.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = SyncBlue) }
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
