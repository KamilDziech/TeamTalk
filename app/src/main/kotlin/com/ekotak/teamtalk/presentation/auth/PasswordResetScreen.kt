package com.ekotak.teamtalk.presentation.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ekotak.teamtalk.presentation.auth.PasswordResetViewModel.Step
import com.ekotak.teamtalk.presentation.theme.ButtonShape

/** „Nie pamiętasz hasła?” — kod z maila i nowe hasło na jednym ekranie. */
@Composable
fun PasswordResetScreen(
    onNavigateToLogin: () -> Unit,
    viewModel: PasswordResetViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val focusManager = LocalFocusManager.current

    val submit = {
        focusManager.clearFocus()
        when (state.step) {
            Step.EMAIL -> viewModel.sendCode()
            Step.CODE -> viewModel.savePassword()
            Step.DONE -> onNavigateToLogin()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(64.dp))

        Text(
            text = if (state.step == Step.DONE) "Hasło zmienione" else "Nowe hasło",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = when (state.step) {
                Step.EMAIL ->
                    "Podaj e-mail, którym się logujesz. Wyślemy kod do ustawienia nowego hasła."
                Step.CODE ->
                    "Jeśli konto ${state.email.trim()} istnieje, kod jest już w drodze na prywatny " +
                        "e-mail zapisany w koncie. Gdy go nie ma, przyjdzie na adres logowania. " +
                        "Kod jest ważny 15 minut."
                Step.DONE -> "Zaloguj się nowym hasłem. Działa też w panelu w przeglądarce."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(32.dp))

        when (state.step) {
            Step.EMAIL -> OutlinedTextField(
                value = state.email,
                onValueChange = viewModel::onEmailChange,
                label = { Text("Email") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                singleLine = true,
            )

            Step.CODE -> {
                OutlinedTextField(
                    value = state.code,
                    onValueChange = viewModel::onCodeChange,
                    label = { Text("Kod z maila (6 cyfr)") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                    singleLine = true,
                )
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedTextField(
                    value = state.password,
                    onValueChange = viewModel::onPasswordChange,
                    label = { Text("Nowe hasło (min. 8 znaków)") },
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (state.passwordVisible) VisualTransformation.None
                                           else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    trailingIcon = {
                        IconButton(onClick = viewModel::onPasswordVisibilityToggle) {
                            Icon(
                                imageVector = if (state.passwordVisible) Icons.Default.VisibilityOff
                                              else Icons.Default.Visibility,
                                contentDescription = if (state.passwordVisible) "Ukryj hasło"
                                                     else "Pokaż hasło",
                            )
                        }
                    },
                    singleLine = true,
                )
            }

            Step.DONE -> Unit
        }

        state.errorMessage?.let { message ->
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = submit,
            shape = ButtonShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            enabled = !state.isLoading,
        ) {
            if (state.isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp,
                )
            } else {
                Text(
                    when (state.step) {
                        Step.EMAIL -> "Wyślij kod"
                        Step.CODE -> "Ustaw nowe hasło"
                        Step.DONE -> "Przejdź do logowania"
                    }
                )
            }
        }

        if (state.step == Step.CODE) {
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                onClick = viewModel::sendCode,
                enabled = state.resendIn == 0 && !state.isLoading,
            ) {
                Text(
                    if (state.resendIn > 0) "Nowy kod możesz wysłać za ${state.resendIn} s"
                    else "Wyślij kod ponownie"
                )
            }
        }

        if (state.step != Step.DONE) {
            TextButton(onClick = onNavigateToLogin) {
                Text("Wróć do logowania")
            }
        }

        Spacer(modifier = Modifier.height(64.dp))
    }
}
