package com.ekotak.teamtalk.presentation.learning

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.ekotak.teamtalk.data.remote.dto.LearningOptionDto
import com.ekotak.teamtalk.data.remote.dto.LearningQuestion
import com.ekotak.teamtalk.presentation.theme.EkotakGreen
import com.ekotak.teamtalk.presentation.theme.Orange600
import com.ekotak.teamtalk.presentation.theme.Red600

/** Pytanie z polem odpowiedzi albo wyborem. To samo w teście i w paczce. */
@Composable
fun QuestionForm(
    question: LearningQuestion,
    nodeName: String,
    state: LearningViewModel.UiState,
    viewModel: LearningViewModel,
    enabled: Boolean,
    changed: Boolean = false,
    /** Test: po tylu sekundach odpowiedź wysyła się sama. */
    secondsLeft: Int? = null,
) = LearningCard {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Muted(nodeName, Modifier.weight(1f))
        if (changed) Tag("ZMIANA", Orange600)
        secondsLeft?.let {
            Text(
                "$it s",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (it <= 10) Red600 else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
    question.photo?.let { QuestionPhoto(it, viewModel::photo) }
    Text(question.prompt, style = MaterialTheme.typography.titleMedium)
    if (question.kind == "choice") {
        if (question.multi) Muted("Zaznacz wszystkie poprawne odpowiedzi.")
        question.options.forEach { o ->
            val on = o.id in state.choice
            val tap = if (question.multi) {
                Modifier.toggleable(on, enabled, Role.Checkbox) { viewModel.pick(o.id) }
            } else {
                Modifier.selectable(on, enabled, Role.RadioButton) { viewModel.pick(o.id) }
            }
            OptionRow(o, viewModel, tap, if (on) EkotakGreen else null)
        }
    } else {
        OutlinedTextField(
            value = state.text,
            onValueChange = viewModel::setText,
            label = { Text("Twoja odpowiedź") },
            placeholder = { Text("Napisz własnymi słowami albo podyktuj") },
            // W trakcie dyktowania pole pisze mikrofon; ręczna zmiana zginęłaby przy następnym słowie.
            readOnly = state.listening,
            enabled = enabled,
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.listening) {
            Muted("Słucham. Dotknij kwadratu, gdy skończysz.")
        } else if (state.spoken) {
            Muted("Sprawdź liczby przed wysłaniem. Tekst możesz poprawić.")
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (question.kind != "choice") MicButton(state.listening, enabled, viewModel::toggleVoice)
        Spacer(Modifier.weight(1f))
        OutlinedButton(onClick = { viewModel.send(skip = true) }, enabled = enabled) { Text("Nie wiem") }
        Button(onClick = { viewModel.send() }, enabled = enabled && state.filled) {
            Text(if (state.busy) "Zapisuję…" else "Dalej")
        }
    }
}

@Composable
private fun MicButton(listening: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onToggle()
    }
    FilledTonalIconButton(
        enabled = enabled,
        onClick = {
            val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (allowed) onToggle() else ask.launch(Manifest.permission.RECORD_AUDIO)
        },
    ) {
        Icon(
            if (listening) Icons.Filled.Stop else Icons.Filled.Mic,
            contentDescription = if (listening) "Zakończ dyktowanie" else "Podyktuj odpowiedź",
        )
    }
}

/** Jedna odpowiedź do wyboru; [mark] to kolor zaznaczenia, a [note] dopisek w omówieniu. */
@Composable
fun OptionRow(
    option: LearningOptionDto,
    viewModel: LearningViewModel,
    modifier: Modifier = Modifier,
    mark: Color? = null,
    note: String? = null,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        shape = shape,
        color = mark?.copy(alpha = 0.14f) ?: Color.Transparent,
        border = BorderStroke(if (mark == null) 1.dp else 2.dp, mark ?: MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().clip(shape).then(modifier),
    ) {
        Column(
            Modifier.heightIn(min = 48.dp).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            option.photo?.let { OptionPhoto(it, viewModel::photo) }
            if (option.text.isNotEmpty()) Text(option.text, style = MaterialTheme.typography.bodyLarge)
            note?.let { Muted(it) }
        }
    }
}
