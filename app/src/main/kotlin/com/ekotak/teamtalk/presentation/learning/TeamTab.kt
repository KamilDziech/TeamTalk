package com.ekotak.teamtalk.presentation.learning

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ekotak.teamtalk.data.remote.dto.LearningAssignmentsDto
import com.ekotak.teamtalk.data.remote.dto.LearningEventDto
import com.ekotak.teamtalk.data.remote.dto.LearningPermitDto
import com.ekotak.teamtalk.data.remote.dto.LearningTrainingDto
import com.ekotak.teamtalk.presentation.crm.formatDateTime
import com.ekotak.teamtalk.presentation.theme.Orange600
import com.ekotak.teamtalk.presentation.theme.Red600
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private fun people(n: Int) = "$n ${plural(n, "osobie", "osobom", "osobom")}"

/** Szkolenia zespołu: tylko dla zarządu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeamTab(team: LearningAssignmentsDto, busy: Boolean, viewModel: LearningViewModel) {
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    var nodeId by rememberSaveable { mutableStateOf<String?>(null) }
    var dueDate by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Pair<String, LearningTrainingDto>?>(null) }
    /** Osoba i szkolenie, dla których zlecany jest ponowny test. */
    var ordering by remember { mutableStateOf<Pair<String, LearningTrainingDto>?>(null) }
    var orderDue by remember { mutableStateOf<String?>(null) }
    val node = team.nodes.firstOrNull { it.id == nodeId }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LearningCard {
            Lead("Przypisz szkolenie")
            Muted("Zaznacz osoby na liście, wybierz dział i termin. Szkolenie obejmuje też działy pod nim. Ponowne przypisanie zmienia tylko termin.")
            if (team.nodes.isEmpty()) {
                Note("Żaden dział nie ma jeszcze opublikowanych pytań. Dodaje je technolog w panelu, w Bazie wiedzy.", Orange600)
            } else {
                Box {
                    OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(node?.path ?: "Wybierz dział")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        team.nodes.forEach { n ->
                            DropdownMenuItem(
                                text = { Text("${n.path} (${n.questions})") },
                                onClick = {
                                    nodeId = n.id
                                    menu = false
                                },
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.weight(1f)) {
                        Text(dueDate?.let { "Termin: ${dayText(it)}" } ?: "Termin (nieobowiązkowy)")
                    }
                    if (dueDate != null) TextButton(onClick = { dueDate = null }) { Text("Usuń") }
                }
                Button(
                    enabled = !busy && node != null && picked.isNotEmpty(),
                    onClick = { viewModel.assign(picked, node!!.id, dueDate) { picked = emptyList() } },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (picked.isEmpty()) "Zaznacz osoby" else "Przypisz ${people(picked.size)}") }
            }
        }
        val all = team.people.map { it.id }
        val allPicked = all.isNotEmpty() && picked.containsAll(all)
        CheckRow("Zaznacz wszystkich", allPicked) { picked = if (allPicked) emptyList() else all }
        team.people.forEach { p ->
            LearningCard {
                CheckRow(p.name, p.id in picked, bold = true) {
                    picked = if (p.id in picked) picked - p.id else picked + p.id
                }
                if (p.assignments.isEmpty()) Muted("Bez szkolenia")
                p.assignments.forEach { a ->
                    TrainingRow(a, p.permits.firstOrNull { it.nodeId == a.nodeId })
                    Row {
                        if (a.test.ordered) {
                            TextButton(enabled = !busy, onClick = { viewModel.cancelTest(a.id) }) { Text("Cofnij zlecenie") }
                        } else if (a.test.status == "passed" || a.test.status == "repeat") {
                            TextButton(enabled = !busy, onClick = {
                                orderDue = null
                                ordering = p.name to a
                            }) { Text("Zleć test") }
                        }
                        TextButton(enabled = !busy, onClick = { removing = p.name to a }) { Text("Odepnij") }
                    }
                }
                if (p.events.isNotEmpty()) Events(p.events)
                p.permits.filter { x -> p.assignments.none { it.nodeId == x.nodeId } }.forEach {
                    Muted("${it.nodeName}: uprawnienie od ${dayText(it.grantedOn)}, szkolenie odpięte")
                }
            }
        }
    }

    ordering?.let { (name, a) ->
        AlertDialog(
            onDismissRequest = { ordering = null },
            title = { Text("Zlecić ponowny test?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("$name, ${a.nodeName}. Uprawnienie zostaje bez względu na wynik.")
                    OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(orderDue?.let { "Termin: ${dayText(it)}" } ?: "Termin (nieobowiązkowy)")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.orderTest(a.id, orderDue)
                    ordering = null
                }) { Text("Zleć test") }
            },
            dismissButton = { TextButton(onClick = { ordering = null }) { Text("Anuluj") } },
        )
    }
    if (pickDate) {
        val picker = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    // DatePicker oddaje północ UTC wybranego dnia.
                    val day = picker.selectedDateMillis
                        ?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }
                    if (ordering != null) orderDue = day else dueDate = day
                    pickDate = false
                }) { Text("Ustaw") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Anuluj") } },
        ) { DatePicker(state = picker) }
    }
    removing?.let { (name, a) ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Odpiąć szkolenie?") },
            text = { Text("$name, ${a.nodeName}. Historia, postęp i uprawnienie zostaną.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.unassign(a.id)
                    removing = null
                }) { Text("Odepnij") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Anuluj") } },
        )
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, bold: Boolean = false, onToggle: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle)) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun TrainingRow(a: LearningTrainingDto, permit: LearningPermitDto?) {
    val due = a.dueDate?.takeIf { a.test.status == "todo" }
    val late = due != null && due < LocalDate.now().toString()
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(a.nodeName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Muted("Test: ${testText(a)}")
        due?.let {
            Text(
                (if (late) "Po terminie: " else "Termin: ") + dayText(it),
                style = MaterialTheme.typography.bodyMedium,
                color = if (late) Red600 else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Muted("Uprawnienie: ${permit?.let { "od ${dayText(it.grantedOn)}" } ?: "brak"}")
        nextText(a)?.let { Muted("Następny test: $it") }
    }
}

/** Co nasłuch zapisał w testach tej osoby. */
@Composable
private fun Events(rows: List<LearningEventDto>) {
    var open by remember { mutableStateOf(false) }
    val alarms = rows.count { it.kind == "alarm" }
    TextButton(onClick = { open = !open }) {
        Text("Alarmy nasłuchu: $alarms, połączenia: ${rows.size - alarms}", color = if (alarms > 0) Red600 else MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) {
        rows.forEach { e ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (e.kind == "alarm") "Rozmowa o pytaniu" else "Odebrane połączenie", fontWeight = FontWeight.SemiBold)
                Muted(listOfNotNull(formatDateTime(e.at), e.nodeName).joinToString(", "))
                Text("Pytanie: ${e.prompt}", style = MaterialTheme.typography.bodyMedium)
                e.text?.let { Text("Usłyszano: „$it”", style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

private fun testText(a: LearningTrainingDto): String = when {
    a.total == 0 -> "brak pytań dla tej roli"
    a.test.status == "todo" -> "niezrobiony"
    a.test.status == "open" -> "w trakcie, ${a.test.answered} z ${a.test.total}"
    a.test.status == "grading" -> when (a.test.outcome) {
        null -> "czeka na ocenę"
        true -> "zdany, trwa ocena"
        false -> "niezdany, trwa ocena"
    }
    a.test.status == "failed" -> "niezdany, ${a.test.percent}%, zablokowany"
    a.test.status == "retest" -> "niezdany, ${a.test.percent}%" + extraText(a)
    else -> "zdany, ${a.test.percent}%" + extraText(a)
}

private fun extraText(a: LearningTrainingDto) = if (a.test.extra > 0) ", nowe pytania: ${a.test.extra}" else ""

private fun nextText(a: LearningTrainingDto): String? = when (a.test.status) {
    "failed" -> "po nauce (${a.read} z ${a.total})"
    "retest" -> "odblokowany"
    else -> a.test.nextOn?.let { (if (a.test.ordered) "zlecony, do " else "do ") + dayText(it) }
}
