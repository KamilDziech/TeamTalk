package com.ekotak.teamtalk.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.ekotak.teamtalk.MainActivity
import com.ekotak.teamtalk.R
import com.ekotak.teamtalk.data.ble.LeakTestRecorder
import com.ekotak.teamtalk.data.ble.Ut336pClient
import com.ekotak.teamtalk.domain.montaz.LeakTest
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Próba szczelności z UT336P w tle. Usługa pierwszoplanowa typu
 * `connectedDevice`: przy zgaszonym ekranie system nie ubije ani procesu,
 * ani połączenia z miernikiem, a w pasku wisi licznik 40 minut z bieżącym
 * ciśnieniem. Sama nic nie mierzy — stan trzyma [LeakTestRecorder];
 * usługa gaśnie, gdy próba się rozstrzygnie.
 */
@AndroidEntryPoint
class LeakTestService : Service() {

    @Inject lateinit var recorder: LeakTestRecorder
    @Inject lateinit var meter: Ut336pClient
    @Inject lateinit var leakSaver: com.ekotak.teamtalk.data.protocol.ProtocolLeakSaver

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var wakeLock: PowerManager.WakeLock? = null
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            recorder.cancel()
            if (!started) stopSelf()
            return START_NOT_STICKY
        }
        if (started) return START_NOT_STICKY
        started = true
        // startForeground zawsze, nawet gdy próba zdążyła się skończyć — usługa
        // uruchomiona przez startForegroundService bez niego kończy się ANR-em.
        ensureChannel()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        } else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
        if (recorder.state.value.phase != LeakTestRecorder.Phase.RUNNING) {
            finish()
            return START_NOT_STICKY
        }
        // Ticker próby i odbiór z BLE muszą chodzić przy zgaszonym ekranie;
        // limit z zapasem na wypadek, gdyby usługa nie dostała końca próby.
        wakeLock = getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "teamtalk:leaktest")
            ?.apply { acquire(LeakTest.DURATION_MS + 5 * 60_000L) }

        scope.launch {
            // Co sekundę zmienia się licznik — powiadomienie odświeżamy co 5 s,
            // żeby nie mielić pasków na telefonie.
            combine(recorder.state, meter.state) { r, m -> r to m }
                .distinctUntilChanged { a, b ->
                    a.first.phase == b.first.phase && a.first.elapsedMs / 5_000 == b.first.elapsedMs / 5_000
                }
                .collect { (r, _) ->
                    if (r.phase != LeakTestRecorder.Phase.RUNNING) {
                        finish()
                    } else {
                        notifySafe(buildNotification())
                    }
                }
        }
        return START_NOT_STICKY
    }

    private fun finish() {
        val s = recorder.state.value
        // Nieudana/przerwana próba protokołu etapowego zapisuje się sama — także przy zgaszonym ekranie.
        if (s.phase == LeakTestRecorder.Phase.DONE) leakSaver.saveFailedAsync(s)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (!s.cancelled && s.verdict != null) notifySafe(buildResult(s), RESULT_NOTIFICATION_ID)
        stopSelf()
    }

    private fun buildNotification(): Notification {
        val r = recorder.state.value
        val m = meter.state.value
        val left = (LeakTest.DURATION_MS - r.elapsedMs).coerceAtLeast(0)
        val bar = m.reading?.bar?.let { "${LeakTest.fmt(it)} bar" } ?: "brak odczytu"
        val text = if (m.status == Ut336pClient.Status.LIVE) bar else "Miernik: łączę ponownie…"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ekotak)
            .setColor(ContextCompat.getColor(this, R.color.ekotak_green))
            .setContentTitle("Próba szczelności · zostało ${LeakTest.clock(left)}")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(LeakTest.DURATION_MS.toInt() / 1000, r.elapsedMs.toInt() / 1000, false)
            .setContentIntent(openApp())
            .addAction(0, "Przerwij", cancelIntent())
            .build()
    }

    private fun buildResult(s: LeakTestRecorder.State): Notification {
        val v = s.verdict!!
        val title = if (v.passed) "Próba szczelności zaliczona" else "Próba szczelności NIEZALICZONA"
        val text = if (v.passed) {
            "Spadek ${LeakTest.fmt(v.dropBar ?: 0.0)} bar w 40 min. Wpisz wynik do protokołu."
        } else {
            v.reasons.joinToString("; ")
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ekotak)
            .setColor(ContextCompat.getColor(this, R.color.ekotak_green))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this,
        11,
        Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun cancelIntent(): PendingIntent = PendingIntent.getService(
        this,
        12,
        Intent(this, LeakTestService::class.java).setAction(ACTION_CANCEL),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun notifySafe(n: Notification, id: Int = NOTIFICATION_ID) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        NotificationManagerCompat.from(this).notify(id, n)
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Próba szczelności", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Licznik próby szczelności z manometru UT336P i jej wynik"
                setSound(null, null)
            },
        )
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "leak_test"
        private const val NOTIFICATION_ID = 7310
        private const val RESULT_NOTIFICATION_ID = 7311
        private const val ACTION_CANCEL = "com.ekotak.teamtalk.leaktest.CANCEL"

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, LeakTestService::class.java))
        }
    }
}
