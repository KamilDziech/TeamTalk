package com.ekotak.teamtalk.data.recording

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SubscriptionManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.ekotak.teamtalk.data.local.preferences.CallRecordingPreferences
import com.ekotak.teamtalk.data.local.preferences.PhonePreferences
import com.ekotak.teamtalk.data.local.preferences.SimPreferences
import com.ekotak.teamtalk.data.remote.api.TeamTalkApi
import com.ekotak.teamtalk.data.remote.dto.PhoneStatusRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Zgłasza administratorowi, czy rozmowy z telefonu SŁUŻBOWEGO mają szansę się
 * nagrać: zgody Androida, wybrana karta SIM i wynik ostatniej rozmowy. Ustawienia
 * nagrywarki Samsunga nie da się odczytać, więc mówi o niej dopiero plik po rozmowie.
 *
 * Z telefonu prywatnego nie wychodzi nic.
 */
@Singleton
class PhoneStatusReporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: TeamTalkApi,
    private val recordings: CallRecordingPreferences,
) {
    suspend fun report() {
        if (!PhonePreferences.isCompany(context)) return
        try {
            val response = api.reportPhoneStatus(collect())
            if (!response.isSuccessful) Log.w(TAG, "Stan telefonu odrzucony: ${response.code()}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Następne zgłoszenie za kwadrans; stan i tak liczy się tylko bieżący.
            Log.w(TAG, "Stan telefonu niewysłany: ${e.message}")
        }
    }

    private fun collect(): PhoneStatusRequest {
        val phoneState = granted(Manifest.permission.READ_PHONE_STATE)
        val sims = if (!phoneState) null else try {
            context.getSystemService(SubscriptionManager::class.java)?.activeSubscriptionInfoList.orEmpty()
        } catch (_: SecurityException) { null }
        val selected = SimPreferences.readMonitoredSubId(context)
        val check = recordings.lastCheck
        return PhoneStatusRequest(
            model = "${Build.MANUFACTURER} ${Build.MODEL}".take(200),
            callLogGranted = granted(Manifest.permission.READ_CALL_LOG),
            phoneStateGranted = phoneState,
            audioGranted = granted(CallRecordingFinder.audioPermission()),
            simCount = sims?.size,
            simLabel = sims?.firstOrNull { it.subscriptionId == selected }?.let {
                val slot = "SIM ${it.simSlotIndex + 1}"
                val name = it.displayName?.toString()?.trim().orEmpty()
                if (name.isEmpty() || name == slot) slot else "${name.take(80)} ($slot)"
            },
            recorderOk = check?.found,
            recorderCheckedAt = check?.let { Instant.ofEpochMilli(it.callStartMs).toString() },
        )
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private companion object { const val TAG = "PhoneStatusReporter" }
}
