package com.ekotak.teamtalk.presentation.training

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ekotak.teamtalk.domain.model.AssignmentStatus
import com.ekotak.teamtalk.domain.model.RankingRow
import com.ekotak.teamtalk.domain.model.TrainingFolder
import com.ekotak.teamtalk.presentation.components.AppTopBar
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import com.ekotak.teamtalk.presentation.theme.Orange600
import com.ekotak.teamtalk.presentation.theme.Red600
import com.ekotak.teamtalk.presentation.theme.SyncBlue

private val Teal = Color(0xFF5EEAD4)
private val Violet = Color(0xFFC084FC)

/**
 * „Moje szkolenia” v2 (`design/mockups/modul-szkolenia-elearning.html`, plansze
 * 01 i 08): foldery drzewa Bazy wiedzy, ranking per folder, poziomy.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrainingScreen(
    onNavigateBack: () -> Unit,
    onOpenLesson: (String) -> Unit,
    viewModel: TrainingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    // Wstecz w folderze = do folderu wyżej, a nie wyjście z modułu.
    BackHandler(enabled = state.tab == TrainingTab.LESSONS && state.folderId != null) { viewModel.folderUp() }

    Scaffold(
        topBar = {
            AppTopBar(
                title = "Szkolenia",
                onNavigateBack = { if (!viewModel.folderUp()) onNavigateBack() },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            if (state.isLoading) {
                Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            } else {
                PullToRefreshBox(isRefreshing = state.isRefreshing, onRefresh = viewModel::refresh) {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = state.tab == TrainingTab.LESSONS,
                                    onClick = { viewModel.setTab(TrainingTab.LESSONS) },
                                    label = { Text("Moje szkolenia") },
                                )
                                FilterChip(
                                    selected = state.tab == TrainingTab.RANKING,
                                    onClick = { viewModel.setTab(TrainingTab.RANKING) },
                                    label = { Text("Ranking") },
                                )
                                FilterChip(
                                    selected = state.tab == TrainingTab.LEVELS,
                                    onClick = { viewModel.setTab(TrainingTab.LEVELS) },
                                    label = { Text("Poziomy") },
                                )
                            }
                        }

                        state.error?.let { error -> item { ErrorStrip(error) } }

                        when (state.tab) {
                            TrainingTab.LESSONS -> {
                                item { Counters(state) }
                                item { Crumbs(state.path, onOpen = viewModel::openFolder) }
                                items(state.childFolders, key = { "f-" + it.id }) { f ->
                                    FolderRow(f, onClick = { viewModel.openFolder(f.id) })
                                }
                                if (state.folderRows.isNotEmpty() && state.childFolders.isNotEmpty()) {
                                    item {
                                        Text(
                                            if (state.folderId == null) "Bez kategorii" else "Lekcje w tym folderze",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                items(state.folderRows, key = { it.assignment.id }) { row ->
                                    TrainingRow(
                                        row = row,
                                        onClick = { onOpenLesson(row.assignment.lessonId) },
                                        onCertificate = {
                                            viewModel.openCertificate(row.assignment.lessonId, context.cacheDir) { file ->
                                                context.openPdf(file)
                                            }
                                        },
                                    )
                                }
                                if (state.rows.isEmpty()) {
                                    item {
                                        Empty("Nie masz jeszcze przypisanych szkoleń. Pojawią się tutaj, gdy opiekun je zada.")
                                    }
                                }
                            }

                            TrainingTab.RANKING -> rankingItems(this, state, viewModel)

                            TrainingTab.LEVELS -> skillLevelItems(this, state)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Counters(state: TrainingViewModel.UiState) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Counter("do zrobienia", state.todoCount.toString(), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
        Counter("nowa wersja", state.newVersionCount.toString(), Orange600, Modifier.weight(1f))
        Counter(
            "w rankingu",
            state.rankPosition?.let { "#$it" } ?: "—",
            Teal,
            Modifier.weight(1f),
        )
    }
}

@Composable
private fun Counter(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Ścieżka folderów: Wszystkie › Ogrzewanie podłogowe › … (klik = skok). */
@Composable
private fun Crumbs(path: List<TrainingFolder>, onOpen: (String?) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        Text(
            "Wszystkie",
            style = MaterialTheme.typography.labelMedium,
            color = if (path.isEmpty()) Teal else muted,
            modifier = Modifier.clickable { onOpen(null) }.padding(vertical = 4.dp),
        )
        path.forEachIndexed { i, f ->
            Text("  ›  ", style = MaterialTheme.typography.labelMedium, color = muted)
            Text(
                f.name,
                style = MaterialTheme.typography.labelMedium,
                color = if (i == path.lastIndex) Teal else muted,
                fontWeight = if (i == path.lastIndex) FontWeight.Medium else FontWeight.Normal,
                modifier = Modifier.clickable { onOpen(f.id) }.padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun FolderRow(folder: TrainingFolder, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
        ) {
            Box(
                Modifier.size(32.dp).background(Teal.copy(alpha = 0.16f), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Folder, contentDescription = null, tint = Teal, modifier = Modifier.size(18.dp)) }
            Column(Modifier.weight(1f)) {
                Text(folder.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    buildList {
                        add("${folder.lessonCount} ${lessonWord(folder.lessonCount)}")
                        add(if (folder.todoCount == 0) "wszystkie zaliczone" else "${folder.passedCount} zaliczone")
                        folder.rankPosition?.let { add("miejsce $it z ${folder.rankOf}") }
                    }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (folder.todoCount > 0) {
                Pill("${folder.todoCount} do zrobienia", SyncBlue)
            } else {
                Pill("${folder.passedCount}/${folder.lessonCount}", EkotakGreen)
            }
        }
    }
}

private fun lessonWord(n: Int) = when {
    n == 1 -> "lekcja"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "lekcje"
    else -> "lekcji"
}

/**
 * Wiersz lekcji. Belka: czerwony = niezaliczone, pomarańczowy = nowa wersja,
 * po terminie albo do odnowienia, fiolet = film do wznowienia, niebieski = do
 * zrobienia, zielony = zaliczone.
 */
@Composable
private fun TrainingRow(row: TrainingViewModel.Row, onClick: () -> Unit, onCertificate: () -> Unit) {
    val a = row.assignment
    val accent = when {
        a.newVersion || row.expired || row.overdue -> Orange600
        a.status == AssignmentStatus.FAILED -> Red600
        a.status == AssignmentStatus.PASSED -> EkotakGreen
        a.videoPositionSec > 0 && !a.videoCompleted -> Violet
        else -> SyncBlue
    }
    val meta = buildList {
        when {
            a.newVersion -> add("nowa wersja ${a.version}" + (a.lastChangeNote?.let { " · $it" } ?: ""))
            a.status == AssignmentStatus.PASSED -> {
                a.rankScore?.let { add("średnia $it%") }
                a.rankDurationSec?.let { add(formatClock(it)) }
                a.expiresAt?.let { add("ważne do ${formatDayOrDash(it)}") }
            }
            else -> {
                a.videoDurationSec?.let { add("film ${formatClock(it)}") }
                if (a.videoPositionSec > 0 && !a.videoCompleted) add("obejrzane do ${formatClock(a.videoPositionSec)}")
                if (a.status == AssignmentStatus.FAILED) {
                    a.score?.let { add("$it%") }
                    if (a.failStreak > 0) add("oblane ${a.failStreak} z rzędu")
                }
                a.dueDate?.let { add("termin ${formatDayOrDash(it)}") }
            }
        }
    }.joinToString(" · ")

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(accent))
            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(a.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (meta.isNotEmpty()) {
                    Text(
                        meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (a.status == AssignmentStatus.PASSED && !a.newVersion) {
                TextButton(onClick = onCertificate) { Text("PDF") }
            } else {
                Pill(text = row.statusLabel, color = accent)
            }
            Box(Modifier.width(8.dp))
        }
    }
}

// ── 08 Ranking ───────────────────────────────────────────────────────────────

private fun rankingItems(
    scope: androidx.compose.foundation.lazy.LazyListScope,
    state: TrainingViewModel.UiState,
    viewModel: TrainingViewModel,
) {
    scope.item {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            FilterChip(
                selected = state.rankingFolderId == null,
                onClick = { viewModel.selectRankingFolder(null) },
                label = { Text("Wszystkie szkolenia") },
            )
            val byId = state.folders.associateBy { it.id }
            state.folders
                .map { f ->
                    val names = ArrayList<String>()
                    var cur: TrainingFolder? = f
                    while (cur != null) {
                        names.add(0, cur.name)
                        cur = cur.parentId?.let { byId[it] }
                    }
                    f.id to names.joinToString(" › ")
                }
                .sortedBy { it.second }
                .forEach { (id, label) ->
                    FilterChip(
                        selected = state.rankingFolderId == id,
                        onClick = { viewModel.selectRankingFolder(id) },
                        label = { Text(label, maxLines = 1) },
                    )
                }
        }
    }
    scope.item {
        Text(
            "Średnia z 2 ostatnich podejść (przy jednym — ono samo) · remis rozstrzyga czas",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    val ranking = state.ranking
    when {
        state.rankingLoading && ranking == null -> scope.item {
            Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() }
        }
        ranking == null || ranking.rows.isEmpty() -> scope.item {
            Empty("Nikt jeszcze nie zaliczył lekcji w tym folderze.")
        }
        else -> {
            scope.items(ranking.rows, key = { "r-" + it.userId }) { RankRow(it) }
            if (ranking.me == null) {
                scope.item { Empty("Nie ma Cię jeszcze w tym rankingu — zalicz lekcję z tego folderu.") }
            }
            scope.item {
                Text(
                    "Ranking ciągły · lekcja w nowej wersji liczy się od zera",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun RankRow(row: RankingRow) {
    val posColor = when (row.position) {
        1 -> Color(0xFFF5C542)
        2 -> Color(0xFFC9D1DB)
        3 -> Color(0xFFD9925B)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (row.me) Teal.copy(alpha = 0.12f) else Color.Transparent,
        border = if (row.me) BorderStroke(1.dp, Teal.copy(alpha = 0.5f)) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Text("${row.position}", fontWeight = FontWeight.Bold, color = posColor, modifier = Modifier.width(24.dp))
            Box(
                Modifier.size(28.dp).background(if (row.me) Teal else MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    initialsOf(row.name),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (row.me) Color(0xFF080808) else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(if (row.me) "${row.name} (Ty)" else row.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                Text(
                    "${row.lessonsPassed} ${lessonWord(row.lessonsPassed)} · ${"%.1f".format(row.correct)} z ${"%.0f".format(row.total)} poprawnych",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${row.percent}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(formatClock(row.durationSec), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun initialsOf(name: String): String =
    name.trim().split(Regex("\\s+")).take(2).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").ifEmpty { "?" }

@Composable
internal fun Pill(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.55f)),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun ErrorStrip(message: String) {
    Surface(shape = RoundedCornerShape(10.dp), color = Red600.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
        Text(message, style = MaterialTheme.typography.bodySmall, color = Red600, modifier = Modifier.padding(10.dp))
    }
}

@Composable
private fun Empty(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 16.dp),
    )
}
