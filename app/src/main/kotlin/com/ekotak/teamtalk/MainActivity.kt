package com.ekotak.teamtalk

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.ekotak.teamtalk.data.ble.LeakTestRecorder
import com.ekotak.teamtalk.data.meeting.MeetingRecorder
import com.ekotak.teamtalk.data.update.AppUpdateManager
import com.ekotak.teamtalk.presentation.navigation.TeamTalkNavGraph
import com.ekotak.teamtalk.presentation.permissions.PermissionScreen
import com.ekotak.teamtalk.presentation.permissions.allPermissionsGranted
import com.ekotak.teamtalk.presentation.settings.SettingsViewModel
import com.ekotak.teamtalk.presentation.settings.ThemeMode
import com.ekotak.teamtalk.presentation.theme.TeamTalkTheme
import com.ekotak.teamtalk.presentation.update.AppUpdateDialog
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_CALL_LOG_ID = "extra_call_log_id"
        const val EXTRA_POST_CALL_PHONE = "extra_post_call_phone"
        const val EXTRA_OPEN_POST_CALL_NOTE = "extra_open_post_call_note"

        /** Karta zadania otwierana z powiadomienia o wywołaniu (@) w komentarzu. */
        const val EXTRA_TASK_ID = "extra_task_id"

        /** Karta zlecenia otwierana z alarmu okna SLA. */
        const val EXTRA_SERVICE_JOB_ID = "extra_service_job_id"

        /** Kalendarz otwierany z przypomnienia o wydarzeniu. */
        const val EXTRA_CALENDAR_EVENT_ID = "extra_calendar_event_id"

        /** Wejście z powiadomienia o urlopie: „mine" = moje wnioski, „team" = skrzynka. */
        const val EXTRA_LEAVE_TAB = "extra_leave_tab"

        /** Poczta otwierana z powiadomienia o odrzuconej wysyłce z kolejki. */
        const val EXTRA_OPEN_EMAIL = "extra_open_email"

        /** Skrzynka odprawy otwierana z powiadomienia o nowym komunikacie. */
        const val EXTRA_OPEN_BRIEFING = "extra_open_briefing"

        /** Rozmowa w Komunikatorze otwierana z powiadomienia o wiadomości. */
        const val EXTRA_CHAT_THREAD_ID = "extra_chat_thread_id"

        /** Karta spotkania otwierana z powiadomienia nagrywania / wysyłki nagrania. */
        const val EXTRA_MEETING_ID = "extra_meeting_id"

        /** Okno aktualizacji otwierane z powiadomienia o nowej wersji. */
        const val EXTRA_APP_UPDATE = "extra_app_update"
    }

    @Inject lateinit var appUpdates: AppUpdateManager
    @Inject lateinit var meetingRecorder: MeetingRecorder
    @Inject lateinit var leakTest: LeakTestRecorder

    private val settingsVm: SettingsViewModel by viewModels()
    private var deepLinkCallLogId by mutableStateOf<String?>(null)
    private var deepLinkPostCallPhone by mutableStateOf<String?>(null)
    private var deepLinkTaskId by mutableStateOf<String?>(null)
    private var deepLinkServiceJobId by mutableStateOf<String?>(null)
    private var deepLinkCalendarEventId by mutableStateOf<String?>(null)
    private var deepLinkLeaveTab by mutableStateOf<String?>(null)
    private var deepLinkOpenEmail by mutableStateOf(false)
    private var deepLinkOpenBriefing by mutableStateOf(false)
    private var deepLinkChatThreadId by mutableStateOf<String?>(null)
    private var deepLinkMeetingId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        deepLinkCallLogId = intent.getStringExtra(EXTRA_CALL_LOG_ID)
        deepLinkTaskId = intent.getStringExtra(EXTRA_TASK_ID)
        deepLinkServiceJobId = intent.getStringExtra(EXTRA_SERVICE_JOB_ID)
        deepLinkCalendarEventId = intent.getStringExtra(EXTRA_CALENDAR_EVENT_ID)
        deepLinkLeaveTab = intent.getStringExtra(EXTRA_LEAVE_TAB)
        deepLinkOpenEmail = intent.getBooleanExtra(EXTRA_OPEN_EMAIL, false)
        deepLinkOpenBriefing = intent.getBooleanExtra(EXTRA_OPEN_BRIEFING, false)
        deepLinkChatThreadId = intent.getStringExtra(EXTRA_CHAT_THREAD_ID)
        deepLinkMeetingId = intent.getStringExtra(EXTRA_MEETING_ID)
        if (intent.getBooleanExtra(EXTRA_OPEN_POST_CALL_NOTE, false)) {
            deepLinkPostCallPhone = intent.getStringExtra(EXTRA_POST_CALL_PHONE) ?: ""
        }
        if (intent.getBooleanExtra(EXTRA_APP_UPDATE, false)) appUpdates.show()
        requestOverlayPermissionIfNeeded()
        enableEdgeToEdge()
        setContent {
            val themeMode by settingsVm.themeMode.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (themeMode) {
                ThemeMode.DARK   -> true
                ThemeMode.LIGHT  -> false
                ThemeMode.SYSTEM -> systemDark
            }
            // Ikony paska statusu i nawigacji zależne od faktycznego motywu apki
            // (nie systemu): ciemne na jasnym, jasne na ciemnym — pasek statusu
            // wtapia się w tło zamiast być przykryty ciemnym blokiem.
            val view = LocalView.current
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
            TeamTalkTheme(darkTheme = darkTheme) {
                var permissionsDone by remember {
                    mutableStateOf(allPermissionsGranted(this@MainActivity))
                }
                if (!permissionsDone) {
                    PermissionScreen(onContinue = { permissionsDone = true })
                } else {
                    TeamTalkNavGraph(
                        deepLinkCallLogId = deepLinkCallLogId,
                        deepLinkPostCallPhone = deepLinkPostCallPhone,
                        deepLinkTaskId = deepLinkTaskId,
                        deepLinkServiceJobId = deepLinkServiceJobId,
                        deepLinkCalendarEventId = deepLinkCalendarEventId,
                        deepLinkLeaveTab = deepLinkLeaveTab,
                        deepLinkOpenEmail = deepLinkOpenEmail,
                        deepLinkOpenBriefing = deepLinkOpenBriefing,
                        deepLinkChatThreadId = deepLinkChatThreadId,
                        deepLinkMeetingId = deepLinkMeetingId,
                    )
                    val meeting by meetingRecorder.state.collectAsState()
                    val leak by leakTest.state.collectAsState()
                    AppUpdateDialog(
                        updates = appUpdates,
                        busy = meeting.phase != MeetingRecorder.Phase.IDLE ||
                            leak.phase == LeakTestRecorder.Phase.RUNNING,
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        appUpdates.refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_APP_UPDATE, false)) appUpdates.show()
        deepLinkCallLogId = intent.getStringExtra(EXTRA_CALL_LOG_ID)
        deepLinkTaskId = intent.getStringExtra(EXTRA_TASK_ID)
        deepLinkServiceJobId = intent.getStringExtra(EXTRA_SERVICE_JOB_ID)
        deepLinkCalendarEventId = intent.getStringExtra(EXTRA_CALENDAR_EVENT_ID)
        deepLinkLeaveTab = intent.getStringExtra(EXTRA_LEAVE_TAB)
        deepLinkOpenEmail = intent.getBooleanExtra(EXTRA_OPEN_EMAIL, false)
        deepLinkOpenBriefing = intent.getBooleanExtra(EXTRA_OPEN_BRIEFING, false)
        deepLinkChatThreadId = intent.getStringExtra(EXTRA_CHAT_THREAD_ID)
        deepLinkMeetingId = intent.getStringExtra(EXTRA_MEETING_ID)
        if (intent.getBooleanExtra(EXTRA_OPEN_POST_CALL_NOTE, false)) {
            deepLinkPostCallPhone = intent.getStringExtra(EXTRA_POST_CALL_PHONE) ?: ""
        }
    }

    private fun requestOverlayPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        if (Settings.canDrawOverlays(this)) return
        val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("overlay_asked", false)) return
        prefs.edit().putBoolean("overlay_asked", true).apply()
        startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
        )
    }
}
