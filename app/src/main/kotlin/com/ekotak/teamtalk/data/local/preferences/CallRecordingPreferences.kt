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
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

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
