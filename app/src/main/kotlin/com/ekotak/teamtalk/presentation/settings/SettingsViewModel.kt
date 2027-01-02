package com.ekotak.teamtalk.presentation.settings

import android.content.Context
import android.telephony.SubscriptionManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ekotak.teamtalk.data.local.preferences.PhonePreferences
import com.ekotak.teamtalk.data.local.preferences.SessionPreferences
import com.ekotak.teamtalk.data.local.preferences.SimPreferences
import com.ekotak.teamtalk.data.recording.PhoneStatusReporter
import com.ekotak.teamtalk.data.update.AppUpdateManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class SimInfo(val subId: Int, val label: String)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionPreferences: SessionPreferences,
    private val simPreferences: SimPreferences,
    private val appUpdates: AppUpdateManager,
    phonePreferences: PhonePreferences,
    private val phoneStatus: PhoneStatusReporter,
) : ViewModel() {

    /** Nowsza wersja czekająca na zgodę (także po „Później”); null = aktualna. */
    val availableVersion: StateFlow<String?> = appUpdates.state.map { it.release?.versionName }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun showUpdate() = appUpdates.show()

    val appVersion: String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "—"
    } catch (_: Exception) { "—" }

    val themeMode: StateFlow<ThemeMode> = sessionPreferences.themeMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.SYSTEM)

    private val _simCards = MutableStateFlow<List<SimInfo>>(emptyList())
    val simCards: StateFlow<List<SimInfo>> = _simCards.asStateFlow()

    private val _monitoredSubId = MutableStateFlow(SimPreferences.readMonitoredSubId(context))
    val monitoredSubId: StateFlow<Int> = _monitoredSubId.asStateFlow()

    /** Telefon służbowy (ustawiany w panelu); na prywatnym rozmów nie ruszamy. */
    val companyPhone: StateFlow<Boolean> = phonePreferences.company

    init {
        loadSimCards()
    }

    private fun loadSimCards() {
        val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
        val sims = try {
            sm?.activeSubscriptionInfoList?.map { info ->
                SimInfo(
                    subId = info.subscriptionId,
                    label = info.displayName?.toString()?.takeIf { it.isNotBlank() }
                        ?: "SIM ${info.simSlotIndex + 1}",
                )
            } ?: emptyList()
        } catch (_: Exception) { emptyList() }
        _simCards.value = sims
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { sessionPreferences.saveThemeMode(mode) }
    }

    fun setMonitoredSubId(subId: Int) {
        simPreferences.monitoredSubId = subId
        _monitoredSubId.value = subId
        viewModelScope.launch { phoneStatus.report() }
    }
}
