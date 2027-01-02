package com.ekotak.teamtalk.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import com.ekotak.teamtalk.data.update.AppUpdateManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Odpowiedzi instalatora Androida: prośba o zgodę użytkownika albo błąd. */
@AndroidEntryPoint
class AppUpdateReceiver : BroadcastReceiver() {

    @Inject lateinit var updates: AppUpdateManager

    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    ?: return updates.onInstallFailed("Nie udało się otworzyć instalatora.")
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> updates.onInstallFailed(null)
            PackageInstaller.STATUS_FAILURE_STORAGE ->
                updates.onInstallFailed("Za mało miejsca w telefonie. Zwolnij trochę pamięci i spróbuj ponownie.")
            PackageInstaller.STATUS_FAILURE_BLOCKED ->
                updates.onInstallFailed("Telefon zablokował instalację. Daj znać do biura.")
            else -> updates.onInstallFailed("Nie udało się zainstalować aktualizacji (kod $status). Daj znać do biura.")
        }
    }
}
