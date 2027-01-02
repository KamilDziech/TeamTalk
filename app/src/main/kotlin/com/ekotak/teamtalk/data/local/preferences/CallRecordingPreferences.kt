package com.ekotak.teamtalk.data.local.preferences

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Postęp wysyłek nagrań rozmów do transkrypcji. O tym, czy nagrania w ogóle
 * wychodzą, decyduje administrator w panelu ([PhonePreferences]) — pracownik
 * nie ma w aplikacji wyłącznika (decyzja usera 2027-01-02).
 */
@Singleton
class CallRecordingPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    companion object {
        private const val PREFS_NAME = "call_recording_prefs"
        private const val KEY_REPORT_PREFIX = "report_"
        private const val KEY_CHECK_CALL = "last_check_call_ms"
        private const val KEY_CHECK_FOUND = "last_check_found"
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Ostatnia rozmowa, po której szukaliśmy pliku, i czy plik był. */
    data class RecorderCheck(val callStartMs: Long, val found: Boolean)

    val lastCheck: RecorderCheck?
        get() = prefs.getLong(KEY_CHECK_CALL, 0L).takeIf { it > 0 }
            ?.let { RecorderCheck(it, prefs.getBoolean(KEY_CHECK_FOUND, false)) }

    /** Zaległa wysyłka starszej rozmowy nie nadpisuje wyniku nowszej. */
    fun saveCheck(callStartMs: Long, found: Boolean) {
        if (callStartMs < prefs.getLong(KEY_CHECK_CALL, 0L)) return
        prefs.edit().putLong(KEY_CHECK_CALL, callStartMs).putBoolean(KEY_CHECK_FOUND, found).apply()
    }

    /** Po wylogowaniu: wynik należał do poprzedniej osoby. */
    fun clearCheck() {
        prefs.edit().remove(KEY_CHECK_CALL).remove(KEY_CHECK_FOUND).apply()
    }

    /**
     * Notatka założona na serwerze dla danego połączenia, zanim poszedł plik.
     * Ponowiona próba workera wgrywa nagranie do TEJ SAMEJ notatki, zamiast
     * zakładać przy każdym zerwaniu sieci kolejną pustą.
     */
    fun reportIdFor(callKey: String): String? = prefs.getString(KEY_REPORT_PREFIX + callKey, null)

    fun saveReportId(callKey: String, reportId: String) {
        prefs.edit().putString(KEY_REPORT_PREFIX + callKey, reportId).apply()
    }

    fun clearReportId(callKey: String) {
        prefs.edit().remove(KEY_REPORT_PREFIX + callKey).apply()
    }
}
