package com.ekotak.teamtalk.data.update

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.provider.Settings
import com.ekotak.teamtalk.BuildConfig
import com.ekotak.teamtalk.data.ble.LeakTestRecorder
import com.ekotak.teamtalk.data.local.preferences.SessionPreferences
import com.ekotak.teamtalk.data.meeting.MeetingRecorder
import com.ekotak.teamtalk.data.remote.api.TeamTalkApi
import com.ekotak.teamtalk.data.remote.dto.AppDeviceRequest
import com.ekotak.teamtalk.data.remote.dto.AppReleaseDto
import com.ekotak.teamtalk.receiver.AppUpdateReceiver
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.security.MessageDigest
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Aktualizacja TeamTalka z serwera firmy: sprawdzenie wersji, pobranie APK po
 * zgodzie użytkownika i oddanie go instalatorowi Androida (ten pyta jeszcze raz
 * sam — tego kroku aplikacja nie może i nie powinna pominąć).
 *
 * Singleton z własnym zakresem, bo pobieranie ma przeżyć zmianę ekranu.
 * Wersja debug się nie aktualizuje: ma inny podpis niż wydania.
 */
@Singleton
class AppUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: TeamTalkApi,
    private val session: SessionPreferences,
    private val meetingRecorder: MeetingRecorder,
    private val leakTest: LeakTestRecorder,
) {
    enum class Phase { IDLE, DOWNLOADING, INSTALLING }

    data class State(
        val release: AppReleaseDto? = null,
        val required: Boolean = false,
        /** Użytkownik wybrał „Później” — do jutra nie pokazujemy okna. */
        val snoozed: Boolean = false,
        val phase: Phase = Phase.IDLE,
        /** Postęp pobierania 0..1. */
        val progress: Float = 0f,
        val message: String? = null,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences("app_update", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Przy starcie i po każdym zalogowaniu: zgłoś telefon, sprawdź wersję. */
    fun start() {
        scope.launch {
            session.session.map { it?.userId }.distinctUntilChanged().collect { userId ->
                if (userId == null) _state.value = State()
                else {
                    registerDevice()
                    check()
                }
            }
        }
    }

    /** Powrót aplikacji na ekran. */
    fun refresh() {
        // Okno instalatora zamknięte „na boku" nie zawsze oddaje wynik.
        _state.update { if (it.phase == Phase.INSTALLING) it.copy(phase = Phase.IDLE) else it }
        scope.launch { check() }
    }

    /** Pyta serwer o nowszą wersję; błąd sieci zostawia dotychczasowy stan. */
    suspend fun check(): State {
        if (BuildConfig.DEBUG || session.token.first() == null) return _state.value
        try {
            val result = api.checkAppUpdate(BuildConfig.APP_VERSION_CODE)
            _state.update {
                if (it.phase != Phase.IDLE) it
                else it.copy(
                    release = result.release,
                    required = result.required,
                    snoozed = !result.required && isSnoozed(result.release),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Bez zasięgu pracujemy dalej na obecnej wersji.
        }
        return _state.value
    }

    /** [token] podaje usługa Firebase, gdy właśnie się zmienił. */
    suspend fun registerDevice(token: String? = null) {
        if (session.token.first() == null) return
        try {
            api.registerAppDevice(
                AppDeviceRequest(
                    installId = installId(),
                    versionCode = BuildConfig.APP_VERSION_CODE,
                    versionName = BuildConfig.APP_VERSION_NAME,
                    model = "${Build.MANUFACTURER} ${Build.MODEL}".take(80),
                    androidSdk = Build.VERSION.SDK_INT,
                    fcmToken = token ?: PushTokens.current(context),
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Powtórzy to dzienny robotnik.
        }
    }

    fun onNewPushToken(token: String) {
        scope.launch { registerDevice(token) }
    }

    /** „Później”: okno wraca następnego dnia. */
    fun snooze() {
        val release = _state.value.release ?: return
        prefs.edit()
            .putInt(KEY_SNOOZED_VERSION, release.versionCode)
            .putLong(KEY_SNOOZED_DAY, LocalDate.now().toEpochDay())
            .apply()
        _state.update { it.copy(snoozed = true, message = null) }
    }

    /** Wejście z powiadomienia albo z Ustawień — pokaż okno mimo „Później”. */
    fun show() {
        prefs.edit().clear().apply()
        _state.update { it.copy(snoozed = false) }
    }

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Zgoda użytkownika: pobierz i przekaż do instalatora. */
    fun install() {
        val release = _state.value.release ?: return
        // Instalacja zamyka aplikację — nie wolno uciąć nagrania ani próby.
        val busy = when {
            meetingRecorder.state.value.phase != MeetingRecorder.Phase.IDLE ->
                "Trwa nagrywanie spotkania. Zakończ je, a potem zaktualizuj."
            leakTest.state.value.phase == LeakTestRecorder.Phase.RUNNING ->
                "Trwa próba szczelności. Poczekaj na wynik, a potem zaktualizuj."
            else -> null
        }
        if (busy != null) {
            _state.update { it.copy(message = busy) }
            return
        }
        val previous = _state.value
        if (previous.phase != Phase.IDLE) return
        // compareAndSet: dwa szybkie dotknięcia nie zaczną dwóch pobrań.
        val started = previous.copy(phase = Phase.DOWNLOADING, progress = 0f, message = null)
        if (!_state.compareAndSet(previous, started)) return
        scope.launch {
            try {
                downloadAndCommit(release)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val text = if (e is ChecksumException) {
                    "Pobrany plik jest uszkodzony. Spróbuj ponownie."
                } else {
                    "Nie udało się pobrać aktualizacji. Sprawdź internet i spróbuj ponownie."
                }
                _state.update { it.copy(phase = Phase.IDLE, message = text) }
            }
        }
    }

    /** Wynik z instalatora; `null` = użytkownik sam zrezygnował. */
    fun onInstallFailed(message: String?) {
        _state.update { it.copy(phase = Phase.IDLE, message = message) }
    }

    private suspend fun downloadAndCommit(release: AppReleaseDto) {
        val installer = context.packageManager.packageInstaller
        // Porzucone wcześniej sesje trzymają na dysku po 30 MB.
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        if (release.size > 0) params.setSize(release.size)
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { target ->
                val digest = MessageDigest.getInstance("SHA-256")
                api.downloadAppRelease(release.id).use { body ->
                    target.openWrite("teamtalk.apk", 0, -1).use { out ->
                        val input = body.byteStream()
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            done += n
                            if (release.size > 0) {
                                val progress = (done.toFloat() / release.size).coerceAtMost(1f)
                                _state.update { it.copy(progress = progress) }
                            }
                        }
                        target.fsync(out)
                    }
                }
                val sha = digest.digest().joinToString("") { "%02x".format(it) }
                if (!sha.equals(release.sha256, ignoreCase = true)) throw ChecksumException()
                _state.update { it.copy(phase = Phase.INSTALLING) }
                target.commit(resultIntent(sessionId).intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw e
        }
    }

    private fun resultIntent(sessionId: Int): PendingIntent {
        // MUTABLE: instalator dopisuje do intencji status i własne okno zgody.
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(
            context,
            sessionId,
            Intent(context, AppUpdateReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or mutable,
        )
    }

    private fun isSnoozed(release: AppReleaseDto?): Boolean =
        release != null &&
            prefs.getInt(KEY_SNOOZED_VERSION, 0) == release.versionCode &&
            prefs.getLong(KEY_SNOOZED_DAY, 0) == LocalDate.now().toEpochDay()

    /** Stały dla telefonu i klucza podpisu, więc reinstalacja nie mnoży wpisów. */
    @SuppressLint("HardwareIds")
    private fun installId(): String =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            .orEmpty().padStart(16, '0')

    private class ChecksumException : IOException()

    private companion object {
        const val KEY_SNOOZED_VERSION = "snoozed_version"
        const val KEY_SNOOZED_DAY = "snoozed_day"
    }
}
