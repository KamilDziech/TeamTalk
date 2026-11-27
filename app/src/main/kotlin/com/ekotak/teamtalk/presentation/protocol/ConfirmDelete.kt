package com.ekotak.teamtalk.presentation.protocol

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.ekotak.teamtalk.presentation.theme.Red600

/**
 * Usuwanie ZAWSZE z dwoma potwierdzeniami (decyzja usera 2026-11-27):
 * pierwsze mówi, co zniknie, drugie pyta „Czy na pewno?". Nic nie jest
 * kasowane z bazy — znika z aplikacji i panelu, zostaje w archiwum.
 */
@Composable
fun ConfirmDelete(title: String, message: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var second by remember { mutableStateOf(false) }
    if (!second) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = { Text(message) },
            confirmButton = { Button(onClick = { second = true }) { Text("Usuń") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Zostaw") } },
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Czy na pewno chcesz usunąć?") },
            text = { Text("$title — to drugie potwierdzenie. Zniknie z aplikacji i panelu, w archiwum firmy zostaje.") },
            confirmButton = {
                Button(
                    onClick = { onConfirm(); onDismiss() },
                    colors = ButtonDefaults.buttonColors(containerColor = Red600),
                ) { Text("Tak, usuń") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Nie") } },
        )
    }
}
