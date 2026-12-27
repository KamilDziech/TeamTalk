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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ekotak.teamtalk.data.remote.dto.LearningAssignmentsDto
import com.ekotak.teamtalk.data.remote.dto.LearningProgressDto
import com.ekotak.teamtalk.presentation.theme.Orange600
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private fun people(n: Int) = "$n ${plural(n, "osobie", "osobom", "osobom")}"

/** Przypisywanie działów: przełożony widzi swoich ludzi, zarząd wszystkich. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeamTab(team: LearningAssignmentsDto, busy: Boolean, viewModel: LearningViewModel) {
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    var nodeId by rememberSaveable { mutableStateOf<String?>(null) }
    var dueDate by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Pair<String, LearningProgressDto>?>(null) }
    val node = team.nodes.firstOrNull { it.id == nodeId }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LearningCard {
            Lead("Przypisz dział")
            Muted("Zaznacz osoby na liście, wybierz dział i termin. Dział obejmuje też działy pod nim. Ponowne przypisanie zmienia tylko termin.")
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
                if (p.assignments.isEmpty()) Muted("Bez działu")
                p.assignments.forEach { a ->
                    ProgressRow(a, LocalDate.now().toString()) {
                        TextButton(enabled = !busy, onClick = { removing = p.name to a }) { Text("Odepnij") }
                    }
                }
            }
        }
    }

    if (pickDate) {
        val picker = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    // DatePicker oddaje północ UTC wybranego dnia.
                    dueDate = picker.selectedDateMillis
                        ?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }
                    pickDate = false
                }) { Text("Ustaw") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Anuluj") } },
        ) { DatePicker(state = picker) }
    }
    removing?.let { (name, a) ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Odpiąć dział?") },
            text = { Text("$name, ${a.nodeName}. Historia i postęp zostaną zachowane.") },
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
