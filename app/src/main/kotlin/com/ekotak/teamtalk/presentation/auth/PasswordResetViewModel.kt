package com.ekotak.teamtalk.presentation.auth

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ekotak.teamtalk.domain.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Nowe hasło bez logowania: e-mail → kod z maila i nowe hasło → gotowe. */
@HiltViewModel
class PasswordResetViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    enum class Step { EMAIL, CODE, DONE }

    data class UiState(
        val step: Step = Step.EMAIL,
        val email: String = "",
        val code: String = "",
        val password: String = "",
        val passwordVisible: Boolean = false,
        val isLoading: Boolean = false,
        val errorMessage: String? = null,
        /** Sekundy do chwili, gdy można wysłać kolejny kod. */
        val resendIn: Int = 0,
    )

    private val _state = MutableStateFlow(
        UiState(email = savedStateHandle.get<String>("email").orEmpty()),
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var countdown: Job? = null

    fun onEmailChange(value: String) = _state.update { it.copy(email = value, errorMessage = null) }

    fun onCodeChange(value: String) = _state.update {
        it.copy(code = value.filter { c -> c in '0'..'9' }.take(CODE_LENGTH), errorMessage = null)
    }

    fun onPasswordChange(value: String) =
        _state.update { it.copy(password = value, errorMessage = null) }

    fun onPasswordVisibilityToggle() =
        _state.update { it.copy(passwordVisible = !it.passwordVisible) }

    fun sendCode() {
        val email = _state.value.email.trim()
        if (email.isEmpty()) {
            _state.update { it.copy(errorMessage = "Podaj e-mail, którym się logujesz") }
            return
        }
        submit {
            authRepository.requestPasswordReset(email)
            _state.update { it.copy(step = Step.CODE, code = "") }
            startCountdown()
        }
    }

    fun savePassword() {
        val s = _state.value
        val problem = when {
            s.code.length != CODE_LENGTH -> "Wpisz 6 cyfr z maila"
            s.password.length < MIN_PASSWORD -> "Nowe hasło musi mieć min. 8 znaków"
            else -> null
        }
        if (problem != null) {
            _state.update { it.copy(errorMessage = problem) }
            return
        }
        submit {
            authRepository.confirmPasswordReset(s.email, s.code, s.password)
            _state.update { it.copy(step = Step.DONE, password = "", code = "") }
        }
    }

    private fun submit(block: suspend () -> Unit) {
        if (_state.value.isLoading) return
        _state.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(errorMessage = friendlyError(e)) }
            } finally {
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    private fun startCountdown() {
        countdown?.cancel()
        countdown = viewModelScope.launch {
            for (left in RESEND_SECONDS downTo 0) {
                _state.update { it.copy(resendIn = left) }
                delay(1_000)
            }
        }
    }

    private fun friendlyError(e: Throwable): String = when (e) {
        is retrofit2.HttpException -> when (e.code()) {
            429 -> "Zbyt wiele prób. Odczekaj minutę i spróbuj ponownie"
            404 -> "Serwer nie obsługuje jeszcze odzyskiwania hasła"
            else -> serverMessage(e) ?: "Nie udało się (kod ${e.code()}). Spróbuj ponownie"
        }
        is java.io.IOException -> "Brak połączenia z serwerem"
        else -> "Nie udało się. Spróbuj ponownie"
    }

    /** `message` z ciała błędu board360 — komunikaty są po polsku. */
    private fun serverMessage(e: retrofit2.HttpException): String? =
        runCatching { e.response()?.errorBody()?.string() }
            .getOrNull()
            ?.let { MESSAGE_FIELD.find(it)?.groupValues?.get(1) }
            ?.takeIf { it.isNotBlank() }

    private companion object {
        const val CODE_LENGTH = 6
        const val MIN_PASSWORD = 8

        /** Odstęp między kodami pilnowany przez API (`RESET_RESEND_SEC`). */
        const val RESEND_SECONDS = 60
        val MESSAGE_FIELD = Regex("\"message\"\\s*:\\s*\"([^\"]*)\"")
    }
}
