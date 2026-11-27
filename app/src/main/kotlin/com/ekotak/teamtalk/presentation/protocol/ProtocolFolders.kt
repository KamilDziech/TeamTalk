package com.ekotak.teamtalk.presentation.protocol

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ekotak.teamtalk.data.remote.dto.SpItemDto
import com.ekotak.teamtalk.data.remote.dto.SpPairDto
import com.ekotak.teamtalk.data.remote.dto.SpSiteDto
import com.ekotak.teamtalk.presentation.components.AppTopBar
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import com.ekotak.teamtalk.presentation.theme.Orange600
import com.ekotak.teamtalk.presentation.theme.Red600

/*
 * WIDOK V2 PROTOKOŁU (makieta „00 · Wersja 2”, decyzje usera 2026-11-27):
 * kafel „TERAZ” z częścią wspólną budowy, pod nim foldery = grupy punktów
 * z szablonu katalogu (dla podłogówki: Potwierdzenie z klientem, Złączki,
 * Trasa rur, Próba szczelności, Zgodność z umową, Zabezpieczenie instalacji).
 * Folder z kompletem przechodzi do „Wykonano”. W środku zadania to duże kafle
 * z kółkiem ✓, które odhacza TYLKO przy komplecie dowodów. Złączki: każda
 * osobno, dwa okienka (nakładka, zapras) — bez „Połącz 2 złączki”.
 */

val CLOSED_STATUSES = setOf("done", "na")
private val BAD = setOf("fix", "nc_rejected")

/** Folder = grupa punktów jednej pary instalacja × etap. */
data class ProtocolFolder(
    val pair: SpPairDto,
    val group: String,
    val items: List<SpItemDto>,
    val fitting: Boolean,
) {
    val done: Int get() = items.count { it.status in CLOSED_STATUSES }
    val total: Int get() = items.size

    /** Pusty folder złączek zamyka się razem z etapem (złączek może nie być). */
    val closed: Boolean
        get() = if (items.isEmpty()) pair.status in setOf("ready", "signed", "approved")
        else items.all { it.status in CLOSED_STATUSES }

    val locked: Boolean get() = items.isNotEmpty() && items.filter { it.status !in CLOSED_STATUSES }.all { it.locked }

    val color: Color
        get() = when {
            closed -> EkotakGreen
            items.any { it.status in BAD } -> Red600
            items.any { it.status == "nc_pending" || it.status == "in_progress" } || done > 0 -> Orange600
            else -> ProtocolTeal
        }
}

private fun groupOf(i: SpItemDto) = i.group.ifBlank { "Pozostałe" }

/** Foldery pary w kolejności szablonu; folder złączek jest, nawet gdy złączek jeszcze nie ma. */
fun foldersOf(pair: SpPairDto): List<ProtocolFolder> {
    // `templates` ma tylko punkty powtarzane, więc kolejność folderów bierzemy
    // z najniższego kodu punktu w grupie (1, 2, 3a…), a bez kodu — z pozycji.
    val all = pair.items + pair.templates
    fun codeKey(code: String): Int = code.takeWhile { it.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE
    val order = all.map(::groupOf).distinct().sortedWith(
        compareBy<String> { g -> all.filter { groupOf(it) == g }.minOf { codeKey(it.code) } }
            .thenBy { g -> all.indexOfFirst { groupOf(it) == g } },
    )
    return order.map { g ->
        ProtocolFolder(
            pair = pair,
            group = g,
            items = pair.items.filter { groupOf(it) == g },
            fitting = pair.templates.any { groupOf(it) == g && it.repeat == "fitting" } ||
                pair.items.any { groupOf(it) == g && it.repeat == "fitting" },
        )
    }
}

fun folderIcon(name: String): ImageVector {
    val n = name.lowercase()
    return when {
        "klient" in n || "przygot" in n -> Icons.Outlined.HowToReg
        "złącz" in n -> Icons.Outlined.Link
        "tras" in n || "dobieg" in n || "rur" in n -> Icons.Outlined.Route
        "prób" in n || "szczeln" in n -> Icons.Outlined.Speed
        "zgodn" in n || "umow" in n -> Icons.Outlined.TaskAlt
        "zabezp" in n || "zamkn" in n -> Icons.Outlined.Shield
        else -> Icons.Outlined.Folder
    }
}

private fun firstPhoto(i: SpItemDto) = i.evidence.firstOrNull { !it.replaced && it.kind == "photo" }
    ?: i.evidence.firstOrNull { !it.replaced }

// ── kafel „TERAZ” — część wspólna budowy ─────────────────────────────────────

@Composable
fun SiteHero(site: SpSiteDto, onClick: () -> Unit) {
    val done = site.confirmed
    val c = if (done) EkotakGreen else ProtocolTeal
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(c.copy(alpha = 0.22f), MaterialTheme.colorScheme.surface)))
            .border(if (done) 1.dp else 2.dp, c, shape)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Outlined.Home, c, 44)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Część wspólna budowy" + if (done) " ✓" else "", style = MaterialTheme.typography.titleMedium)
                val all = site.fields.size
                Text(
                    if (done) "potwierdzona" else "potwierdź, zanim zaczniesz · ${all - site.missing} z $all",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!done) {
                Text(
                    "TERAZ",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(ProtocolTeal).padding(horizontal = 9.dp, vertical = 3.dp),
                )
            }
        }
        site.fields.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { f ->
                    val ok = f.confirmedHere || done
                    Text(
                        (if (ok) "✓ " else "") + siteChip(f.key, f.label),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (ok) EkotakGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private fun siteChip(key: String, label: String): String = when (key) {
    "entry" -> "Wjazd"
    "parking" -> "Parking"
    "gruz" -> "Gruz"
    "smieci" -> "Śmieci"
    "brama" -> "Brama"
    "prad" -> "Prąd"
    else -> label
}

@Composable
private fun IconBadge(icon: ImageVector, c: Color, sizeDp: Int) {
    Box(
        Modifier.size(sizeDp.dp).clip(RoundedCornerShape((sizeDp / 3).dp)).background(c.copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = c, modifier = Modifier.size((sizeDp * 0.55f).dp)) }
}

@Composable
private fun Ring(done: Int, total: Int, c: Color, locked: Boolean) {
    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { if (total == 0) 0f else done.toFloat() / total },
            modifier = Modifier.size(40.dp),
            color = c,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            strokeWidth = 4.dp,
        )
        if (locked) Icon(Icons.Outlined.Lock, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        else Text("$done/$total", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}

// ── kafel folderu ─────────────────────────────────────────────────────────────

@Composable
fun FolderTile(f: ProtocolFolder, vm: ProtocolViewModel, modifier: Modifier, onClick: () -> Unit) {
    val c = f.color
    val shape = RoundedCornerShape(18.dp)
    val sub = when {
        f.locked -> "po wszystkich pozostałych"
        f.items.any { it.status == "nc_pending" } -> "⚠ niezgodność czeka na biuro"
        f.items.any { it.status in BAD } -> "do poprawy"
        f.fitting -> f.items.map { it.instance }.distinct().size.let { n -> if (n == 0) "dodaj pierwszą złączkę" else "$n · każda osobno" }
        else -> f.items.map { it.instanceLabel }.filter { it.isNotBlank() }.distinct().joinToString(", ").ifBlank {
            f.items.firstOrNull()?.label.orEmpty()
        }
    }
    Column(
        modifier.heightIn(min = 132.dp).alpha(if (f.locked) 0.5f else 1f).clip(shape)
            .background(Brush.linearGradient(listOf(c.copy(alpha = 0.14f), MaterialTheme.colorScheme.surface)))
            .border(1.dp, c.copy(alpha = 0.45f), shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            IconBadge(folderIcon(f.group), c, 38)
            Spacer(Modifier.weight(1f))
            Ring(f.done, f.total, c, f.locked)
        }
        Text(f.group, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            sub,
            style = MaterialTheme.typography.labelSmall,
            color = if (f.items.any { it.status == "nc_pending" || it.status in BAD }) c else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val thumbs = f.items.mapNotNull(::firstPhoto).take(3)
        if (thumbs.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                thumbs.forEach { ev -> EvidenceThumb(vm, ev.fileId, ev.kind, 30.dp, zoom = false) }
            }
        }
    }
}

/** Siatka 2 kolumny w wierszach LazyColumn. */
@Composable
fun FolderRow(row: List<ProtocolFolder>, vm: ProtocolViewModel, onOpen: (ProtocolFolder) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        row.forEach { f -> FolderTile(f, vm, Modifier.weight(1f)) { onOpen(f) } }
        if (row.size == 1) Spacer(Modifier.weight(1f))
    }
}

// ── wnętrze folderu ───────────────────────────────────────────────────────────

@Composable
fun ProtocolFolderScreen(
    pairKey: String,
    group: String,
    onNavigateBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenFitting: (String) -> Unit,
    vm: ProtocolViewModel,
) {
    val state by vm.state.collectAsState()
    val pair = state?.pairs?.firstOrNull { it.key == pairKey }
    val folder = pair?.let { p -> foldersOf(p).firstOrNull { it.group == group } }
    Scaffold(topBar = { AppTopBar(title = group, onNavigateBack = onNavigateBack) }) { padding ->
        if (pair == null || folder == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { Text("Nie ma takiego folderu.") }
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "crumb") { Crumb(pair.title, group, onNavigateBack) }
            item(key = "head") { FolderHead(folder) }
            if (folder.fitting) {
                val byInstance = folder.items.groupBy { it.instance }.toList()
                val tiles: List<Pair<String, List<SpItemDto>>?> = byInstance + listOf(null)
                items(tiles.chunked(2), key = { row -> row.joinToString { it?.first ?: "add" } }) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { t ->
                            if (t == null) AddFittingTile(pair, Modifier.weight(1f)) { vm.addFitting(pair) }
                            else FittingTile(t.second, vm, Modifier.weight(1f)) { onOpenFitting(t.first) }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                val last = pair.fittings.flatMap { it.numbers }.maxOrNull()
                if (last != null) {
                    item(key = "fit-minus") {
                        var ask by remember { mutableStateOf(false) }
                        val lastItems = folder.items.filter { it.instance == "Z$last" }
                        val hasMedia = lastItems.any { i -> i.evidence.any { !it.replaced } }
                        OutlinedButton(
                            onClick = { if (hasMedia) ask = true else vm.removeFitting(pair, last) },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) { Text("− Usuń złączkę $last") }
                        if (ask) {
                            AlertDialog(
                                onDismissRequest = { ask = false },
                                title = { Text("Usunąć złączkę $last?") },
                                text = {
                                    Text(
                                        "Złączka ma już zdjęcia. Zniknie z protokołu i panelu, " +
                                            "ale zdjęcia zostaną w archiwum firmy.",
                                    )
                                },
                                confirmButton = {
                                    Button(onClick = { vm.removeFitting(pair, last); ask = false }) { Text("Usuń") }
                                },
                                dismissButton = { TextButton(onClick = { ask = false }) { Text("Zostaw") } },
                            )
                        }
                    }
                }
                item(key = "fit-hint") {
                    Text(
                        "Numer = marker na budowie. Jedno zdjęcie = jedna złączka.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(4.dp),
                    )
                }
            } else {
                items(folder.items, key = { it.target }) { item ->
                    TaskTile(item, vm, onOpen = { onOpenItem(item.target) })
                }
                item(key = "hint") {
                    Text(
                        "Dotknij kafla — plansza punktu. Kółko ✓ odhacza, gdy dowody są kompletne.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(4.dp),
                    )
                }
            }
            item { Spacer(Modifier.height(32.dp)) }
        }
    }
}

@Composable
private fun Crumb(pairTitle: String, current: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onBack).padding(top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("← $pairTitle  /  ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Text(current, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun FolderHead(f: ProtocolFolder) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(folderIcon(f.group), null, tint = f.color, modifier = Modifier.size(20.dp))
            Text(f.group, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 8.dp))
            Text("${f.done} z ${f.total}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LinearProgressIndicator(
            progress = { if (f.total == 0) 0f else f.done.toFloat() / f.total },
            modifier = Modifier.fillMaxWidth(),
            color = f.color,
        )
    }
}

/** Zadanie jako duży kafel: dowód po lewej, kółko ✓ po prawej. */
@Composable
private fun TaskTile(item: SpItemDto, vm: ProtocolViewModel, onOpen: () -> Unit) {
    val closed = item.status in CLOSED_STATUSES
    val canTick = !closed && item.complete && !item.locked && item.status != "nc_pending"
    val border = when {
        closed -> EkotakGreen
        item.status in BAD -> Red600
        item.status == "nc_pending" -> Orange600
        canTick -> ProtocolTeal
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().alpha(if (item.locked) 0.5f else 1f).clip(shape)
            .background(if (closed) EkotakGreen.copy(alpha = 0.07f) else MaterialTheme.colorScheme.surface)
            .border(1.dp, border.copy(alpha = 0.7f), shape)
            .clickable(onClick = onOpen)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ev = firstPhoto(item)
        if (ev != null) EvidenceThumb(vm, ev.fileId, ev.kind, 76.dp)
        else Box(
            Modifier.size(76.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (item.locked) Icons.Outlined.Lock else Icons.Outlined.PhotoCamera, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(26.dp),
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    item.label + if (item.instanceLabel.isNotBlank()) " · ${item.instanceLabel}" else "",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                InfoButton(item.label, item.hint, item.examples, vm, size = 26)
            }
            val sub = when {
                item.locked -> "🔒 po wszystkich pozostałych"
                item.status == "fix" -> "do poprawy: ${item.fix?.comment.orEmpty()}"
                item.status == "nc_pending" -> "⚠ niezgodność czeka na biuro"
                item.status == "na" -> "nie dotyczy · ${vm.nameOf(item.na?.by)}"
                closed -> "✓ ${vm.nameOf(item.doneBy)}"
                canTick -> "dowody są — odhacz"
                else -> item.offerLine ?: needIcons(item).ifBlank { "dotknij, żeby uzupełnić" }
            }
            Text(
                sub,
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    item.status in BAD -> Red600
                    item.status == "nc_pending" -> Orange600
                    canTick -> ProtocolTeal
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CheckCircle(closed, canTick, onClick = { if (canTick) vm.approve(item.target) else onOpen() })
    }
}

@Composable
private fun CheckCircle(closed: Boolean, ready: Boolean, onClick: () -> Unit) {
    val c = when {
        closed -> EkotakGreen
        ready -> ProtocolTeal
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    Box(
        Modifier.size(48.dp).clip(CircleShape)
            .background(if (closed) c else Color.Transparent)
            .border(2.dp, c, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (closed || ready) Text("✓", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            color = if (closed) Color.Black else c)
    }
}

// ── złączki ───────────────────────────────────────────────────────────────────

/** Krótka nazwa okienka złączki: „nakładka”, „zapras” albo kod punktu. */
fun fittingSlotName(i: SpItemDto): String {
    val l = i.label.lowercase()
    return when {
        "nakład" in l -> "nakładka"
        "zapras" in l -> "zapras"
        else -> i.code
    }
}

fun fittingTitle(items: List<SpItemDto>): String =
    items.firstOrNull()?.instanceLabel?.replaceFirstChar { it.uppercase() }.orEmpty()

@Composable
private fun FittingTile(items: List<SpItemDto>, vm: ProtocolViewModel, modifier: Modifier, onClick: () -> Unit) {
    val done = items.count { it.status in CLOSED_STATUSES }
    val have = items.count { firstPhoto(it) != null }
    val c = when {
        done == items.size -> EkotakGreen
        items.any { it.status in BAD } -> Red600
        have > 0 -> Orange600
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.clip(shape).background(MaterialTheme.colorScheme.surface).border(1.dp, c.copy(alpha = 0.7f), shape)
            .clickable(onClick = onClick).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(fittingTitle(items), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                if (done == items.size) "✓" else "$have/${items.size}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (c == MaterialTheme.colorScheme.outlineVariant) MaterialTheme.colorScheme.onSurfaceVariant else Color.Black,
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(if (c == MaterialTheme.colorScheme.outlineVariant) MaterialTheme.colorScheme.surfaceVariant else c)
                    .padding(horizontal = 7.dp, vertical = 1.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            items.forEach { i ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    val ev = firstPhoto(i)
                    if (ev != null) EvidenceThumb(vm, ev.fileId, ev.kind, 56.dp, zoom = false)
                    else Box(
                        Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) { Text("+", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text(fittingSlotName(i), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun AddFittingTile(pair: SpPairDto, modifier: Modifier, onClick: () -> Unit) {
    val next = (pair.fittings.flatMap { it.numbers }.maxOrNull() ?: 0) + 1
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.heightIn(min = 112.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.5.dp, ProtocolTeal.copy(alpha = 0.6f), shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("+", style = MaterialTheme.typography.headlineMedium, color = ProtocolTeal)
            Text("Złączka $next", style = MaterialTheme.typography.titleSmall, color = ProtocolTeal, fontWeight = FontWeight.Bold)
        }
    }
}

/** Jedna złączka: okienko na każdy punkt (nakładka, zapras), każde z własnym aparatem. */
@Composable
fun ProtocolFittingScreen(
    pairKey: String,
    instance: String,
    onNavigateBack: () -> Unit,
    onOpenItem: (String) -> Unit,
    vm: ProtocolViewModel,
) {
    val state by vm.state.collectAsState()
    val busy by vm.busy.collectAsState()
    val pair = state?.pairs?.firstOrNull { it.key == pairKey }
    val items = pair?.items?.filter { it.instance == instance }.orEmpty()
    val title = fittingTitle(items).ifBlank { "Złączka" }
    Scaffold(topBar = { AppTopBar(title = title, onNavigateBack = onNavigateBack) }) { padding ->
        if (pair == null || items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { Text("Nie ma takiej złączki.") }
            return@Scaffold
        }
        val open = items.filter { it.status !in CLOSED_STATUSES }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "crumb") { Crumb(items.first().group.ifBlank { "Złączki" }, title, onNavigateBack) }
            items(items, key = { it.target }) { i ->
                key(i.target) { FittingSlot(pair, i, vm, onOpenItem) }
            }
            item(key = "busy") {
                if (busy) Text("Zapisuję zdjęcie…", style = MaterialTheme.typography.labelSmall, color = ProtocolTeal)
            }
            item(key = "approve") {
                if (open.isEmpty()) {
                    Text("$title zatwierdzona.", style = MaterialTheme.typography.bodyMedium, color = EkotakGreen,
                        modifier = Modifier.padding(8.dp))
                } else {
                    val ready = open.all { it.complete && !it.locked && it.status != "nc_pending" }
                    val missing = open.filterNot { it.complete }.joinToString(", ") { fittingSlotName(it) }
                    Button(
                        onClick = { open.forEach { vm.approve(it.target) }; onNavigateBack() },
                        enabled = ready,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ProtocolTeal, contentColor = Color.Black),
                    ) {
                        Text(
                            if (ready) "Zatwierdź ${title.lowercase()}" else "Brakuje: $missing",
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(32.dp)) }
        }
    }
}

@Composable
private fun FittingSlot(pair: SpPairDto, item: SpItemDto, vm: ProtocolViewModel, onOpenItem: (String) -> Unit) {
    val point = "${item.code}, ${item.instanceLabel}"
    val ev = firstPhoto(item)
    var redo by remember { mutableStateOf<String?>(null) }
    val capture = rememberProtocolCapture(vm, pair.title, point, onCancel = { redo = null }) { id, kind, source ->
        vm.evidence(item.target, id, kind, source)
        // „Zrób ponownie": stare zdjęcie zastępujemy dopiero, gdy nowe jest zrobione.
        redo?.let { old -> vm.replace(item.target, old) }
        redo = null
    }
    val closed = item.status in CLOSED_STATUSES
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surface)
            .border(1.dp, (if (closed || item.complete) EkotakGreen else MaterialTheme.colorScheme.outlineVariant).copy(alpha = 0.7f), shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${item.code} · ${item.label.substringAfter(": ")}".uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            InfoButton(item.label, item.hint, item.examples, vm, size = 26)
            Spacer(Modifier.size(8.dp))
            Text(
                when {
                    closed -> "✓ " + statusLabel(item.status).lowercase()
                    item.complete -> "✓"
                    else -> "brak"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (closed || item.complete) EkotakGreen else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (item.status in BAD) Text("Do poprawy: ${item.fix?.comment.orEmpty()}", style = MaterialTheme.typography.bodySmall, color = Red600)
        if (ev != null) {
            EvidenceThumb(vm, ev.fileId, ev.kind, 120.dp, Modifier.fillMaxWidth().height(150.dp))
            if (!closed) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { redo = ev.fileId; capture.photo() }) { Text("Zrób ponownie") }
                    TextButton(onClick = { onOpenItem(item.target) }) { Text("Szczegóły…") }
                }
            }
        } else {
            Box(
                Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.5.dp, ProtocolTeal, RoundedCornerShape(12.dp))
                    .clickable(onClick = capture.photo),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.PhotoCamera, null, tint = ProtocolTeal, modifier = Modifier.size(32.dp))
                    Text("Zrób zdjęcie: ${fittingSlotName(item)}", color = ProtocolTeal, fontWeight = FontWeight.Bold)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = capture.gallery) { Text("Z galerii") }
                TextButton(onClick = { onOpenItem(item.target) }) { Text("Nie dotyczy / szczegóły…") }
            }
        }
    }
}
