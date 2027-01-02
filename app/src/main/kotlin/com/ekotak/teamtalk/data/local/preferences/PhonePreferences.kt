package com.ekotak.teamtalk.data.local.preferences

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Telefon służbowy czy prywatny — ustawia to panel (Zespół), tu leży ostatnia
 * odpowiedź serwera. Na prywatnym aplikacja nie rusza rozmów: nie czyta rejestru
 * połączeń, nie szuka nagrań i nie pyta o notatkę. Dopóki serwer nie powie
 * inaczej, telefon jest prywatny.
 */
@Singleton
class PhonePreferences @Inject constructor(
    @ApplicationContext context: Context,
) {
    companion object {
        private const val PREFS_NAME = "phone_prefs"
        private const val KEY_COMPANY = "company_phone"

        /** Dla odbiornika połączeń, który nie ma DI. */
        fun isCompany(context: Context): Boolean =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_COMPANY, false)
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _company = MutableStateFlow(prefs.getBoolean(KEY_COMPANY, false))
    val company: StateFlow<Boolean> = _company.asStateFlow()

    fun save(company: Boolean) {
        prefs.edit().putBoolean(KEY_COMPANY, company).apply()
        _company.value = company
    }
}
