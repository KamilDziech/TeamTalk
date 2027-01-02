package com.ekotak.teamtalk.presentation.home

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.ekotak.teamtalk.data.local.preferences.SessionPreferences
import com.ekotak.teamtalk.data.update.AppUpdateManager
import com.ekotak.teamtalk.domain.model.BriefingItem
import com.ekotak.teamtalk.domain.model.CalendarEvent
import com.ekotak.teamtalk.domain.model.ChatKind
import com.ekotak.teamtalk.domain.model.ChatThread
import com.ekotak.teamtalk.domain.model.LeaveRequest
import com.ekotak.teamtalk.domain.model.LeaveStatus
import com.ekotak.teamtalk.domain.model.RsvpStatus
import com.ekotak.teamtalk.domain.model.Task
import com.ekotak.teamtalk.domain.model.TaskStatus
import com.ekotak.teamtalk.domain.repository.BriefingRepository
import com.ekotak.teamtalk.domain.repository.CalendarRepository
import com.ekotak.teamtalk.domain.repository.ChatRepository
import com.ekotak.teamtalk.domain.repository.LeaveRepository
import com.ekotak.teamtalk.domain.repository.LeaveSnapshot
import com.ekotak.teamtalk.domain.repository.TaskRepository
import com.ekotak.teamtalk.presentation.calendar.endMillis
import com.ekotak.teamtalk.presentation.calendar.formatHour
import com.ekotak.teamtalk.presentation.calendar.millisToDate
import com.ekotak.teamtalk.presentation.calendar.startMillis
import com.ekotak.teamtalk.presentation.components.AppTopBar
import com.ekotak.teamtalk.presentation.leave.daysLabel
import com.ekotak.teamtalk.presentation.leave.rangeLabel
import com.ekotak.teamtalk.presentation.task.isDueToday
import com.ekotak.teamtalk.presentation.task.isOverdue
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import com.ekotak.teamtalk.presentation.theme.Orange600
import com.ekotak.teamtalk.presentation.theme.Red600
import com.ekotak.teamtalk.presentation.theme.SyncBlue
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** Jeden wpis pod dzwonkiem. [route] = dokąd prowadzi dotknięcie. */
data class HomeNotice(
    val key: String,
    val section: String,
    val title: String,
    val text: String,
    val route: String?,
    val urgent: Boolean = false,
    /** Komunikat odprawy, który można odhaczyć od ręki. */
    val briefingId: String? = null,
    /** Sprawa bez własnego „załatwione" — schodzi po otwarciu wpisu. */
    val seenOnOpen: Boolean = false,
)

/**
 * Dzwonek na Pulpicie (ustalenia 2027-01-02): nowa wersja, Komunikator, Odprawa,
 * zadania, kalendarz i urlopy. Liczba przy dzwonku schodzi po ZAŁATWIENIU sprawy,
 * nie po samym zajrzeniu — dlatego wpisy liczymy ze stanu modułów, zamiast
 * trzymać osobną historię powiadomień.
 *
 * Zadania zbieramy w jeden wpis „po terminie" i jeden „na dziś": przy
 * kilkudziesięciu zaległych lista przykryłaby resztę.
 */
@HiltViewModel
class HomeNotificationsViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val session: SessionPreferences,
    private val chat: ChatRepository,
    private val briefing: BriefingRepository,
    private val tasks: TaskRepository,
    private val calendar: CalendarRepository,
    private val leave: LeaveRepository,
    private val updates: AppUpdateManager,
) : ViewModel() {

    data class UiState(
        val items: List<HomeNotice> = emptyList(),
        /** Serwer nie odpowiedział — lista z tego, co jest w telefonie. */
        val offline: Boolean = false,
        val acking: String? = null,
        val error: String? = null,
    )

    private data class Online(
        val threads: List<ChatThread> = emptyList(),
        val briefing: List<BriefingItem> = emptyList(),
        val offline: Boolean = false,
        val acking: String? = null,
        val error: String? = null,
        val seen: Set<String> = emptySet(),
        /** Zegar: wydarzenia i terminy zmieniają się bez zmiany danych. */
        val now: Long = System.currentTimeMillis(),
    )

    private data class Cached(
        val userId: String?,
        val tasks: List<Task>,
        val events: List<CalendarEvent>,
        val leave: LeaveSnapshot,
    )

    private val prefs = context.getSharedPreferences("home_notifications", Context.MODE_PRIVATE)
    private val online = MutableStateFlow(Online(seen = prefs.getStringSet(KEY_SEEN, emptySet()).orEmpty().toSet()))
    private var cacheRefreshedAt = 0L

    val state: StateFlow<UiState> = combine(
        online,
        updates.state,
        combine(session.session, tasks.observeTasks(), calendar.observe(), leave.observe()) { s, t, c, l ->
            Cached(s?.userId, t, c.events, l)
        },
    ) { net, update, cached ->
        UiState(
            items = if (cached.userId == null) emptyList() else build(net, update, cached, cached.userId),
            offline = net.offline,
            acking = net.acking,
            error = net.error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    /** Woła Pulpit, póki jest na ekranie: od razu po powrocie i potem co minutę. */
    suspend fun poll() {
        while (true) {
            refresh()
            delay(POLL_MS)
        }
    }

    private suspend fun refresh() {
        updates.check()
        val threads = attempt { chat.listThreads() }
        val inbox = attempt { briefing.inbox() }
        online.update {
            it.copy(
                threads = threads ?: it.threads,
                briefing = inbox ?: it.briefing,
                offline = threads == null || inbox == null,
                now = System.currentTimeMillis(),
            )
        }
        // Te trzy moduły mają cache w telefonie, który same pilnują — wystarczy rzadziej.
        if (System.currentTimeMillis() - cacheRefreshedAt < CACHE_REFRESH_MS) return
        cacheRefreshedAt = System.currentTimeMillis()
        attempt { tasks.refreshTasks() }
        attempt { leave.refresh() }
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        attempt {
            calendar.refresh(
                fromIso = today.atStartOfDay(zone).toInstant().toString(),
                toIso = today.plusDays(1).atStartOfDay(zone).toInstant().toString(),
            )
        }
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    fun ack(id: String) {
        if (online.value.acking != null) return
        online.update { it.copy(acking = id, error = null) }
        viewModelScope.launch {
            val ok = attempt { briefing.ack(id) } != null
            online.update { net ->
                net.copy(
                    acking = null,
                    error = if (ok) null else "Nie udało się potwierdzić. Sprawdź zasięg i spróbuj ponownie.",
                    briefing = if (!ok) net.briefing else net.briefing.map {
                        if (it.id == id) it.copy(ackAt = Instant.now().toString()) else it
                    },
                )
            }
        }
    }

    /** Dotknięcie wpisu; oddaje trasę albo `null`, gdy otwiera się okno aktualizacji. */
    fun open(notice: HomeNotice): String? {
        if (notice.seenOnOpen) {
            // Wczorajsze wydarzenia nie wrócą, więc ich znaczniki nie mają czego pilnować.
            val today = "@${LocalDate.now()}"
            val seen = online.value.seen.filter { !it.startsWith("event:") || it.endsWith(today) }.toSet() + notice.key
            prefs.edit().putStringSet(KEY_SEEN, seen).apply()
            online.update { it.copy(seen = seen) }
        }
        if (notice.key == KEY_UPDATE) updates.show()
        return notice.route
    }

    private fun build(net: Online, update: AppUpdateManager.State, data: Cached, userId: String): List<HomeNotice> =
        buildList {
            update.release?.let { release ->
                add(
                    HomeNotice(
                        key = KEY_UPDATE,
                        section = "Aplikacja",
                        title = "Nowa wersja TeamTalka",
                        text = "Wersja ${release.versionName} jest gotowa. Dotknij, aby zaktualizować.",
                        route = null,
                        urgent = update.required,
                    ),
                )
            }
            net.briefing.filter { it.pending }
                .sortedWith(compareByDescending<BriefingItem> { it.urgent }.thenByDescending { it.publishedAt })
                .forEach {
                    add(
                        HomeNotice(
                            key = "briefing:${it.id}",
                            section = "Odprawa",
                            title = it.title,
                            text = it.body,
                            route = "briefing",
                            urgent = it.urgent,
                            briefingId = it.id,
                        ),
                    )
                }
            addAll(leaveNotices(data.leave, net.now))
            val mine = data.tasks.filter { it.assigneeId == userId && it.status != TaskStatus.DONE }
            val overdue = mine.filter { isOverdue(it.dueAt, net.now) }
            taskNotice("po terminie", overdue, urgent = true)?.let(::add)
            taskNotice("na dziś", mine.filter { isDueToday(it.dueAt, net.now) } - overdue.toSet())?.let(::add)
            addAll(calendarNotices(data.events, userId, net.now))
            net.threads.filter { it.unreadCount > 0 && !it.muted }
                .sortedByDescending { it.mentionedMe }
                .forEach { thread ->
                    val last = thread.lastMessage
                    add(
                        HomeNotice(
                            key = "chat:${thread.id}",
                            section = if (thread.mentionedMe) "Komunikator · wywołanie @" else "Komunikator",
                            title = "${thread.title} (${thread.unreadCount})",
                            text = when {
                                last == null -> "Nowe wiadomości"
                                thread.kind == ChatKind.DIRECT -> last.preview
                                else -> "${last.authorName}: ${last.preview}"
                            },
                            route = "chat/${Uri.encode(thread.id)}",
                        ),
                    )
                }
        }.filter { it.key !in net.seen }

    private fun taskNotice(label: String, list: List<Task>, urgent: Boolean = false): HomeNotice? {
        if (list.isEmpty()) return null
        val ordered = list.sortedBy { it.dueAt }
        val rest = ordered.size - 2
        return HomeNotice(
            key = "tasks:$label",
            section = "Zadania",
            title = "Zadania $label: ${list.size}",
            text = ordered.take(2).joinToString(" · ") { it.title } + if (rest > 0) " i jeszcze $rest" else "",
            route = ordered.singleOrNull()?.let { "task/${it.id}" } ?: "tasks",
            urgent = urgent,
        )
    }

    /** Dzisiejsze wydarzenia, które się nie skończyły; schodzą po otwarciu albo po końcu. */
    private fun calendarNotices(events: List<CalendarEvent>, userId: String, now: Long): List<HomeNotice> {
        val today = millisToDate(now)
        return events.mapNotNull { event ->
            val start = event.startMillis() ?: return@mapNotNull null
            if (millisToDate(start) != today) return@mapNotNull null
            if (!event.allDay && (event.endMillis() ?: start) < now) return@mapNotNull null
            val response = event.responseOf(userId)
            val concernsMe = event.assigneeId == userId || (response != null && response != RsvpStatus.DECLINED)
            if (!concernsMe) return@mapNotNull null
            start to HomeNotice(
                key = "event:${event.id}:${event.startAt}@$today",
                section = "Kalendarz",
                title = event.title,
                text = listOfNotNull(
                    if (event.allDay) "dziś, cały dzień" else "dziś o ${formatHour(start)}",
                    event.location?.takeIf { it.isNotBlank() },
                ).joinToString(" · "),
                route = "calendar?event=${Uri.encode(event.id)}",
                seenOnOpen = true,
            )
        }.sortedBy { it.first }.map { it.second }
    }

    private fun leaveNotices(snapshot: LeaveSnapshot, now: Long): List<HomeNotice> {
        val toDecide = snapshot.inbox.filter { it.status == LeaveStatus.OCZEKUJE && it.canDecide }.map {
            HomeNotice(
                key = "leave-team:${it.id}",
                section = "Urlopy",
                title = "Wniosek do decyzji: ${it.employeeName ?: "pracownik"}",
                text = "${rangeLabel(it.start, it.end)} (${daysLabel(it.workingDays)})",
                route = "leave?tab=team",
            )
        }
        val decided = snapshot.myRequests.filter { it.freshDecision(now) }.map {
            val approved = it.status == LeaveStatus.ZATWIERDZONY
            HomeNotice(
                key = "leave-mine:${it.id}:${it.status.wire}",
                section = "Urlopy",
                title = if (approved) "Urlop zatwierdzony" else "Urlop odrzucony",
                text = listOfNotNull(
                    "${rangeLabel(it.start, it.end)} (${daysLabel(it.workingDays)})",
                    it.decisionNote?.takeIf { note -> note.isNotBlank() },
                ).joinToString(" — "),
                route = "leave?tab=mine",
                seenOnOpen = true,
            )
        }
        return toDecide + decided
    }

    /** Decyzja z ostatnich trzech dni — jak w robotniku powiadomień urlopowych. */
    private fun LeaveRequest.freshDecision(now: Long): Boolean {
        if (status != LeaveStatus.ZATWIERDZONY && status != LeaveStatus.ODRZUCONY) return false
        val at = decidedAt?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return false
        return Duration.between(at, Instant.ofEpochMilli(now)) < Duration.ofDays(3)
    }

    private companion object {
        const val POLL_MS = 60_000L
        const val CACHE_REFRESH_MS = 5 * 60_000L
        const val KEY_SEEN = "seen"
        const val KEY_UPDATE = "app-update"
    }
}

/** Pasek Pulpitu z samym dzwonkiem przy prawej krawędzi i listą spraw pod nim. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeNotificationsBar(
    onOpenRoute: (String) -> Unit,
    viewModel: HomeNotificationsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    var open by rememberSaveable { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.poll() } }

    val count = state.items.size
    AppTopBar(title = "Pulpit") {
        IconButton(onClick = { open = true }) {
            BadgedBox(
                badge = {
                    if (count > 0) {
                        Badge(containerColor = Red600, contentColor = Color.White) {
                            Text(if (count > 99) "99+" else "$count")
                        }
                    }
                },
            ) {
                Icon(
                    Icons.Filled.Notifications,
                    contentDescription = if (count > 0) "Powiadomienia: $count" else "Powiadomienia",
                )
            }
        }
    }

    if (!open) return
    ModalBottomSheet(onDismissRequest = { open = false }) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { Text("Powiadomienia", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            if (state.offline) {
                item { Hint("Brak połączenia z serwerem. Lista może być niepełna.") }
            }
            state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            if (state.items.isEmpty()) item { Hint("Nic nie czeka na Twoją uwagę.") }
            items(state.items, key = { it.key }) { notice ->
                NoticeCard(
                    notice = notice,
                    acking = notice.briefingId != null && state.acking == notice.briefingId,
                    onAck = viewModel::ack,
                    onClick = {
                        open = false
                        viewModel.open(notice)?.let(onOpenRoute)
                    },
                )
            }
        }
    }
}

@Composable
private fun Hint(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun NoticeCard(notice: HomeNotice, acking: Boolean, onAck: (String) -> Unit, onClick: () -> Unit) {
    val stripe = when {
        notice.urgent -> Red600
        notice.briefingId != null -> Orange600
        notice.route == null -> EkotakGreen
        else -> SyncBlue
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(stripe))
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    notice.section,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(notice.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    notice.text,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                notice.briefingId?.let { id ->
                    Button(onClick = { onAck(id) }, enabled = !acking) {
                        Text(if (acking) "Potwierdzam…" else "Przyjmuję")
                    }
                }
            }
        }
    }
}
