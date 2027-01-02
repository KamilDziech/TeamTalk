package com.ekotak.teamtalk.presentation.update

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.ekotak.teamtalk.data.update.AppUpdateManager
import com.ekotak.teamtalk.data.update.AppUpdateManager.Phase
import com.ekotak.teamtalk.presentation.theme.ButtonShape

/**
 * Prośba o zgodę na aktualizację. Zwykłą wersję można odłożyć do jutra; przy
 * wymaganej okna nie da się zamknąć. [busy] (trwa nagranie albo próba
 * szczelności) chowa je całkiem, żeby nie zasłonić przycisku „Zakończ”.
 */
@Composable
fun AppUpdateDialog(updates: AppUpdateManager, busy: Boolean) {
    val state by updates.state.collectAsState()
    val release = state.release ?: return
    val idle = state.phase == Phase.IDLE
    if (busy || (state.snoozed && idle)) return

    val context = LocalContext.current
    // Androidowa zgoda „Instaluj nieznane aplikacje" — jednorazowa dla TeamTalka.
    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { if (updates.canInstall()) updates.install() }

    AlertDialog(
        onDismissRequest = { if (!state.required && idle) updates.snooze() },
        properties = DialogProperties(
            dismissOnBackPress = !state.required && idle,
            dismissOnClickOutside = false,
        ),
        title = { Text(if (state.required) "Wymagana aktualizacja" else "Nowa wersja TeamTalka") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    modifier = Modifier
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Wersja ${release.versionName}", style = MaterialTheme.typography.labelLarge)
                    if (release.notes.isNotBlank()) Text(release.notes)
                }
                when (state.phase) {
                    Phase.DOWNLOADING -> {
                        Text("Pobieram: ${(state.progress * 100).toInt()}%")
                        LinearProgressIndicator(
                            progress = { state.progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Phase.INSTALLING -> Text("Potwierdź instalację w oknie telefonu.")
                    Phase.IDLE -> {
                        if (!updates.canInstall()) {
                            Text(
                                "Telefon poprosi o zgodę na instalowanie aplikacji z TeamTalka. Włącz ją i wróć.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = idle,
                shape = ButtonShape,
                onClick = {
                    if (updates.canInstall()) updates.install()
                    else permission.launch(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${context.packageName}"),
                        ),
                    )
                },
            ) { Text("Aktualizuj") }
        },
        dismissButton = if (state.required || !idle) null else {
            { TextButton(onClick = updates::snooze) { Text("Później") } }
        },
    )
}
