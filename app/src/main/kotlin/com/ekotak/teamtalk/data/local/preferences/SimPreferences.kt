package com.ekotak.teamtalk.data.local.preferences

import android.content.Context
import android.telephony.SubscriptionManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SimPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    companion object {
        const val ALL_SIMS = -1
        private const val PREFS_NAME = "sim_prefs"
        private const val KEY_MONITORED_SUB_ID = "monitored_sub_id"

        /**
         * Karta, z której zbieramy rozmowy. Statycznie, bo odbiornik nie ma DI.
         *
         * Wybór obowiązuje tylko przy co najmniej dwóch kartach i dopóki wybrana
         * jest w telefonie. Inaczej wyjęcie albo wymiana karty po cichu
         * wyłączałyby zapis rozmów na telefonie służbowym.
         */
        fun readMonitoredSubId(context: Context): Int {
            val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_MONITORED_SUB_ID, ALL_SIMS)
            if (saved == ALL_SIMS) return ALL_SIMS
            val active = try {
                context.getSystemService(SubscriptionManager::class.java)
                    ?.activeSubscriptionInfoList?.map { it.subscriptionId }
            } catch (_: SecurityException) { null }
            // Brak odpowiedzi systemu: zostaje wybór człowieka.
            return if (active == null || (active.size > 1 && saved in active)) saved else ALL_SIMS
        }
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var monitoredSubId: Int
        get() = readMonitoredSubId(context)
        set(value) { prefs.edit().putInt(KEY_MONITORED_SUB_ID, value).apply() }

    /** Returns phone account ID string to pass to call log queries, or null if all SIMs. */
    val monitoredPhoneAccountId: String?
        get() = monitoredSubId.takeIf { it != ALL_SIMS }?.toString()
}
