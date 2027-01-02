package com.ekotak.teamtalk.presentation.navigation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import android.net.Uri
import java.net.URLEncoder
import com.ekotak.teamtalk.presentation.meetings.MeetingDetailScreen
import com.ekotak.teamtalk.presentation.meetings.MeetingFormScreen
import com.ekotak.teamtalk.presentation.meetings.MeetingsListScreen
import com.ekotak.teamtalk.presentation.auth.LoginScreen
import com.ekotak.teamtalk.presentation.auth.PasswordResetScreen
import com.ekotak.teamtalk.presentation.auth.RegisterScreen
import com.ekotak.teamtalk.presentation.calllog.CallLogDetailScreen
import com.ekotak.teamtalk.presentation.calllog.CallLogListScreen
import com.ekotak.teamtalk.presentation.client.ClientDetailScreen
import com.ekotak.teamtalk.presentation.client.ClientFormScreen
import com.ekotak.teamtalk.presentation.client.ClientListScreen
import com.ekotak.teamtalk.presentation.client.ClientMergeScreen
import com.ekotak.teamtalk.presentation.client.ClientTimelineScreen
import com.ekotak.teamtalk.presentation.crm.DealDetailScreen
import com.ekotak.teamtalk.presentation.crm.DealEditScreen
import com.ekotak.teamtalk.presentation.crm.DealListScreen
import com.ekotak.teamtalk.presentation.crm.KnowledgeArticleScreen
import com.ekotak.teamtalk.presentation.history.HistoryScreen
import com.ekotak.teamtalk.presentation.email.EmailScreen
import com.ekotak.teamtalk.presentation.email.EmailThreadScreen
import com.ekotak.teamtalk.presentation.lead.LeadWizardScreen
import com.ekotak.teamtalk.presentation.briefing.BriefingScreen
import com.ekotak.teamtalk.presentation.leave.LeaveScreen
import com.ekotak.teamtalk.presentation.map.MapScreen
import com.ekotak.teamtalk.presentation.map.RouteHistoryScreen
import com.ekotak.teamtalk.presentation.goals.GoalsScreen
import com.ekotak.teamtalk.presentation.home.HomeScreen
import com.ekotak.teamtalk.presentation.assistant.AssistantScreen
import com.ekotak.teamtalk.presentation.home.ModulePlaceholderScreen
import com.ekotak.teamtalk.presentation.installations.JobPackingScreen
import com.ekotak.teamtalk.presentation.installations.JobProtocolScreen
import com.ekotak.teamtalk.presentation.protocol.ProtocolFittingScreen
import com.ekotak.teamtalk.presentation.protocol.ProtocolFolderScreen
import com.ekotak.teamtalk.presentation.protocol.ProtocolItemScreen
import com.ekotak.teamtalk.presentation.protocol.ProtocolScreen
import com.ekotak.teamtalk.presentation.protocol.ProtocolSignScreen
import com.ekotak.teamtalk.presentation.protocol.ProtocolSiteScreen
import com.ekotak.teamtalk.presentation.protocol.ProtocolTodayScreen
import com.ekotak.teamtalk.presentation.installations.JobScreen
import com.ekotak.teamtalk.presentation.installations.JobsScreen
import com.ekotak.teamtalk.presentation.schedule.CrewScheduleScreen
import com.ekotak.teamtalk.presentation.home.homeModule
import com.ekotak.teamtalk.presentation.inventory.InventoryScreen
import com.ekotak.teamtalk.presentation.inventory.ProductDetailScreen
import com.ekotak.teamtalk.presentation.postcallnote.PostCallNoteScreen
import com.ekotak.teamtalk.presentation.calendar.CalendarScreen
import com.ekotak.teamtalk.presentation.calendar.FindTimeScreen
import com.ekotak.teamtalk.domain.model.ServiceDomain
import com.ekotak.teamtalk.presentation.projects.ProjectDetailScreen
import com.ekotak.teamtalk.presentation.projects.ProjectsScreen
import com.ekotak.teamtalk.presentation.service.ServiceJobScreen
import com.ekotak.teamtalk.presentation.service.ServiceScreen
import com.ekotak.teamtalk.presentation.service.WarrantyCardScreen
import com.ekotak.teamtalk.presentation.settings.SettingsScreen
import com.ekotak.teamtalk.presentation.task.CreateTaskScreen
import com.ekotak.teamtalk.presentation.task.CreateTaskViewModel
import com.ekotak.teamtalk.presentation.chat.ChatListScreen
import com.ekotak.teamtalk.presentation.chat.ChatThreadScreen
import com.ekotak.teamtalk.presentation.task.TaskDetailScreen
import com.ekotak.teamtalk.presentation.task.TaskListScreen
import com.ekotak.teamtalk.presentation.learning.LearningScreen
import com.ekotak.teamtalk.presentation.voicereport.VoiceReportScreen

/** Klucz komunikatu wracającego do kartoteki z ekranów potomnych. */
private const val CLIENT_MESSAGE_KEY = "clientMessage"

/**
 * Id klienta założonego na formularzu, wracające do ekranu wywołującego. Kreator
 * po rozmowie potrzebuje go, żeby wrócić na planszę streszczenia z podpiętym
 * świeżym kontaktem — sam komunikat tekstowy by na to nie wystarczył.
 */
private const val NEW_CLIENT_ID_KEY = "newClientId"

/** Slot wybrany w „Znajdź termin", oddawany kalendarzowi przez `savedStateHandle`. */
private const val PICKED_SLOT_KEY = "calendarPickedSlot"
private const val PICKED_SLOT_PEOPLE_KEY = "calendarPickedSlotPeople"

@Composable
fun TeamTalkNavGraph(
    viewModel: MainViewModel = hiltViewModel(),
    deepLinkCallLogId: String? = null,
    deepLinkPostCallPhone: String? = null,
    deepLinkTaskId: String? = null,
    deepLinkServiceJobId: String? = null,
    deepLinkCalendarEventId: String? = null,
    /** Wejście z powiadomienia o urlopie: „mine" (moje wnioski) albo „team" (skrzynka). */
    deepLinkLeaveTab: String? = null,
    /** Wejście z powiadomienia o poczcie, której serwer nie przyjął z kolejki. */
    deepLinkOpenEmail: Boolean = false,
    /** Wejście z powiadomienia o komunikacie odprawy (także z Harmonogramu). */
    deepLinkOpenBriefing: Boolean = false,
    /** Wejście z powiadomienia o wiadomości w Komunikatorze. */
    deepLinkChatThreadId: String? = null,
    /** Wejście z powiadomienia spotkania (nagrywanie, wysłane nagranie). */
    deepLinkMeetingId: String? = null,
) {
    val navController = rememberNavController()
    val sessionState by viewModel.sessionState.collectAsState()

    LaunchedEffect(sessionState) {
        when (sessionState) {
            MainViewModel.SessionState.Loading -> {}
            MainViewModel.SessionState.Unauthenticated -> navController.navigate("auth") {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
            MainViewModel.SessionState.Authenticated -> navController.navigate("main") {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = "splash",
        modifier = Modifier.fillMaxSize(),
    ) {
        composable("splash") { SplashScreen() }

        navigation(startDestination = "auth/login", route = "auth") {
            composable("auth/login") {
                LoginScreen(
                    onNavigateToRegister = { navController.navigate("auth/register") },
                    onNavigateToPasswordReset = { email ->
                        navController.navigate("auth/password-reset?email=${Uri.encode(email)}")
                    },
                )
            }
            composable(
                route = "auth/password-reset?email={email}",
                arguments = listOf(navArgument("email") { defaultValue = "" }),
            ) {
                PasswordResetScreen(onNavigateToLogin = { navController.popBackStack() })
            }
            composable("auth/register") {
                RegisterScreen(onNavigateToLogin = { navController.popBackStack() })
            }
        }

        composable("main") {
            MainScreen(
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
        }
    }
}

@Composable
private fun MainScreen(
    deepLinkCallLogId: String? = null,
    deepLinkPostCallPhone: String? = null,
    deepLinkTaskId: String? = null,
    deepLinkServiceJobId: String? = null,
    deepLinkCalendarEventId: String? = null,
    /** Wejście z powiadomienia o urlopie: „mine" (moje wnioski) albo „team" (skrzynka). */
    deepLinkLeaveTab: String? = null,
    /** Wejście z powiadomienia o poczcie, której serwer nie przyjął z kolejki. */
    deepLinkOpenEmail: Boolean = false,
    /** Wejście z powiadomienia o komunikacie odprawy. */
    deepLinkOpenBriefing: Boolean = false,
    /** Wejście z powiadomienia o wiadomości w Komunikatorze. */
    deepLinkChatThreadId: String? = null,
    /** Wejście z powiadomienia spotkania (nagrywanie, wysłane nagranie). */
    deepLinkMeetingId: String? = null,
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val bottomBarRoutes = setOf("home", "calllogs", "history", "settings")

    LaunchedEffect(deepLinkCallLogId) {
        if (deepLinkCallLogId != null) {
            navController.navigate("calllog/$deepLinkCallLogId") { launchSingleTop = true }
        }
    }

    LaunchedEffect(deepLinkPostCallPhone) {
        if (deepLinkPostCallPhone != null) {
            val encoded = URLEncoder.encode(deepLinkPostCallPhone, "UTF-8")
            navController.navigate("post_call_note?phone=$encoded") { launchSingleTop = true }
        }
    }

    // Powiadomienie o wywołaniu (@) prowadzi wprost w kartę zadania — tam jest
    // dyskusja, a nie do skrzynki, przez którą trzeba by się przeklikiwać.
    LaunchedEffect(deepLinkTaskId) {
        if (deepLinkTaskId != null) {
            navController.navigate("task/$deepLinkTaskId") { launchSingleTop = true }
        }
    }

    // Alarm okna SLA prowadzi wprost w kartę zlecenia — z listy trzeba by je
    // jeszcze odszukać, a alarm z definicji dotyczy jednego konkretnego.
    LaunchedEffect(deepLinkServiceJobId) {
        if (deepLinkServiceJobId != null) {
            navController.navigate("service/job/$deepLinkServiceJobId") { launchSingleTop = true }
        }
    }

    // Przypomnienie o wydarzeniu prowadzi w kalendarz z otwartą kartą tego
    // terminu — samo otwarcie modułu kazałoby go jeszcze odszukać.
    LaunchedEffect(deepLinkCalendarEventId) {
        if (deepLinkCalendarEventId != null) {
            navController.navigate("calendar?event=$deepLinkCalendarEventId") {
                launchSingleTop = true
            }
        }
    }

    // Powiadomienie urlopowe prowadzi wprost do właściwej zakładki modułu:
    // decyzja o moim wniosku — do „Moje", wniosek podwładnego — do skrzynki.
    LaunchedEffect(deepLinkLeaveTab) {
        if (deepLinkLeaveTab != null) {
            navController.navigate("leave?tab=$deepLinkLeaveTab") { launchSingleTop = true }
        }
    }

    // Powiadomienie o wiadomości prowadzi WPROST do rozmowy — po to się je
    // klika. Id wątku bywa `task:<taskId>`, więc w ścieżce jedzie zakodowane.
    LaunchedEffect(deepLinkChatThreadId) {
        deepLinkChatThreadId?.let { threadId ->
            navController.navigate("chat/${Uri.encode(threadId)}") { launchSingleTop = true }
        }
    }

    // Komunikat odprawy prowadzi do skrzynki: treść jest w środku, a przy
    // okazji widać, co jeszcze czeka na odhaczenie.
    LaunchedEffect(deepLinkMeetingId) {
        deepLinkMeetingId?.let { id ->
            navController.navigate("meetings/$id") { launchSingleTop = true }
        }
    }

    LaunchedEffect(deepLinkOpenBriefing) {
        if (deepLinkOpenBriefing) {
            navController.navigate("briefing") { launchSingleTop = true }
        }
    }

    // Powiadomienie o odrzuconej wysyłce prowadzi do skrzynki — samej wiadomości
    // już w niej nie ma (serwer jej nie przyjął), więc otwieramy listę.
    LaunchedEffect(deepLinkOpenEmail) {
        if (deepLinkOpenEmail) {
            navController.navigate("email") { launchSingleTop = true }
        }
    }

    Scaffold(
        bottomBar = {
            if (currentRoute in bottomBarRoutes) {
                BottomNavBar(navController = navController, currentRoute = currentRoute)
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                // `padding()` odsuwa treść, ale NIE odhacza inseta — a każdy ekran
                // w środku ma własny Scaffold i `imePadding()`. Bez tego pasek
                // nawigacji liczył się dwa razy i klawiatura wypychała pole
                // komentarza o 2×135 px za wysoko (S24, Android 16). Odhaczamy sam
                // dół: górę zostawiamy ekranom, bo AppTopBar wpuszcza gradient pod
                // pasek statusu.
                .consumeWindowInsets(PaddingValues(bottom = padding.calculateBottomPadding())),
        ) {
            // ── Pulpit (ekran startowy) ────────────────────────────────────────
            composable("home") {
                HomeScreen(
                    onOpenModule = { module ->
                        // Moduły mające już ekran mobilny prowadzą wprost do niego;
                        // reszta na zaślepkę z opisem modułu.
                        val route = when (module.key) {
                            "briefing" -> "briefing"
                            "clients" -> "clients"
                            "crm" -> "crm"
                            "lead" -> "lead"
                            "tasks" -> "tasks"
                            "communication" -> "chat"
                            "map" -> "map"
                            "service" -> "service"
                            // Drugie wejście do TEGO SAMEGO ekranu, otwarte od razu
                            // w dziedzinie „Przegląd" (ustalenie 2026-09-02).
                            "inspections" -> "service?inspections=1"
                            "calendar" -> "calendar"
                            // Kafelek „Urlop" — na telefonie to sama zakładka
                            // Urlop modułu HR, bez kartotek kadrowych.
                            "hr" -> "leave"
                            // Poczta = zakładka e-mail huba Komunikacja panelu.
                            "email" -> "email"
                            "assistant" -> "assistant"
                            "inventory" -> "inventory"
                            "projects" -> "projects"
                            "training" -> "training"
                            // Kafelek „Cele" — trzy zakładki 1:1 z panelem.
                            "goals" -> "goals"
                            "meetings" -> "meetings"
                            // Kafelek „Montaże" — moduł montażysty (pakowanie,
                            // dojazd, protokół), nie planowanie z panelu.
                            "installations" -> "installations"
                            // Kafelek „Protokół" — protokół montażu z dzisiaj (moduł Protokoły).
                            "protocol" -> "protocol"
                            // Harmonogram ekip — planowanie koordynatora 1:1 z panelem.
                            "crew-schedule" -> "crew-schedule"
                            else -> "module/${module.key}"
                        }
                        navController.navigate(route)
                    },
                    // Wpis pod dzwonkiem — te same trasy co z powiadomień.
                    onOpenRoute = { route -> navController.navigate(route) { launchSingleTop = true } },
                )
            }

            composable(
                route = "module/{moduleKey}",
                arguments = listOf(navArgument("moduleKey") { type = NavType.StringType }),
            ) { backStackEntry ->
                val module = homeModule(backStackEntry.arguments?.getString("moduleKey"))
                if (module == null) {
                    LaunchedEffect(Unit) { navController.popBackStack() }
                } else {
                    ModulePlaceholderScreen(
                        module = module,
                        onNavigateBack = { navController.popBackStack() },
                    )
                }
            }

            // ── LEAD (kafelek pulpitu) ─────────────────────────────────────────
            // Kreator nowego leada otwiera się od razu — listą leadów jest lejek CRM.
            composable("lead") {
                LeadWizardScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenDeal = { dealId ->
                        navController.navigate("deal/$dealId") {
                            popUpTo("lead") { inclusive = true }
                        }
                    },
                )
            }

            // ── Cele (kafelek pulpitu) ─────────────────────────────────────────
            // Pełne 1:1 z /app/goals panelu: cele osobiste, działu i firmy,
            // kreator, wpis ręczny i zamykanie okresu — wszystko z pełnym offline.
            composable("goals") {
                GoalsScreen(onNavigateBack = { navController.popBackStack() })
            }

            // Spotkanie (2026-09-28): lista → kreator / karta spotkania.
            composable("meetings") {
                MeetingsListScreen(
                    onOpen = { id -> navController.navigate("meetings/$id") },
                    onCreate = { navController.navigate("meetings/new") },
                )
            }
            composable("meetings/new") {
                MeetingFormScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onSaved = { id ->
                        navController.navigate("meetings/$id") { popUpTo("meetings") }
                    },
                )
            }
            composable(
                "meetings/{id}/edit",
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) {
                MeetingFormScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() },
                )
            }
            composable(
                "meetings/{id}",
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) {
                MeetingDetailScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onEdit = { id -> navController.navigate("meetings/$id/edit") },
                )
            }

            // ── Asystent (kafelek pulpitu) ─────────────────────────────────────
            // Czat z asystentem firmowym: wiedza z Kontekstu + dane CRM z serwera,
            // akcje zapisu dopiero po zatwierdzeniu przez człowieka.
            composable("assistant") {
                AssistantScreen(
                    onNavigateBack = { navController.popBackStack() },
                    // Wizytówka → „Założyć lead": kreator zabiera dane z LeadPrefillStore.
                    onOpenLeadWizard = { navController.navigate("lead") },
                    onOpenClient = { clientId -> navController.navigate("client/$clientId") },
                )
            }

            // ── Magazyn (kafelek pulpitu) ──────────────────────────────────────
            // Etap E1: zakładka „Stan" i karta pozycji, wyłącznie do odczytu.
            composable("inventory") {
                InventoryScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenProduct = { id -> navController.navigate("product/$id") },
                )
            }

            // ── Projekty (kafelek pulpitu) ─────────────────────────────────────
            composable("projects") {
                ProjectsScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenProject = { id -> navController.navigate("projects/$id") },
                )
            }

            composable(
                route = "projects/{projectId}",
                arguments = listOf(navArgument("projectId") { type = NavType.StringType }),
            ) {
                ProjectDetailScreen(onNavigateBack = { navController.popBackStack() })
            }

            // ── Szkolenie (test, nauka, ranking) ───────────────────────────────
            composable(
                route = "training?itemId={itemId}",
                arguments = listOf(
                    navArgument("itemId") { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
            ) {
                LearningScreen(onNavigateBack = { navController.popBackStack() })
            }

            composable(
                route = "product/{productId}",
                arguments = listOf(navArgument("productId") { type = NavType.StringType }),
            ) {
                ProductDetailScreen(onNavigateBack = { navController.popBackStack() })
            }

            // ── Zadania zespołu (kafelek pulpitu) ──────────────────────────────
            composable("tasks") {
                TaskListScreen(
                    onCreateTask = { navController.navigate("create_task") },
                    onOpenTask = { taskId -> navController.navigate("task/$taskId") },
                    onNavigateBack = { navController.popBackStack() },
                )
            }

            // Karta zadania — także cel powiadomienia o wywołaniu (@) i wejścia
            // z Komunikatora: dyskusja to komentarze tego zadania.
            composable(
                route = "task/{taskId}",
                arguments = listOf(navArgument("taskId") { type = NavType.StringType }),
            ) {
                TaskDetailScreen(onNavigateBack = { navController.popBackStack() })
            }

            // ── Mapa zleceń (kafelek pulpitu) ─────────────────────────────────
            composable("map") {
                MapScreen(
                    onOpenDeal = { dealId -> navController.navigate("deal/$dealId") },
                    onOpenClient = { clientId -> navController.navigate("client/$clientId") },
                    onNavigateBack = { navController.popBackStack() },
                    onOpenRoute = { assetId, name, registration ->
                        navController.navigate(
                            "fleet/$assetId?name=${Uri.encode(name)}&reg=${Uri.encode(registration)}",
                        )
                    },
                )
            }

            // Historia trasy auta — wejście z pinu Floty na Mapie. Nazwa i
            // rejestracja jadą w adresie, bo ekran pyta API tylko o ślad; bez
            // nich belka musiałaby czekać na odpowiedź, żeby pokazać, czyj to dzień.
            composable(
                route = "fleet/{assetId}?name={name}&reg={reg}",
                arguments = listOf(
                    navArgument("assetId") { type = NavType.StringType },
                    navArgument("name") { type = NavType.StringType; defaultValue = "" },
                    navArgument("reg") { type = NavType.StringType; defaultValue = "" },
                ),
            ) {
                RouteHistoryScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenTask = { taskId -> navController.navigate("task/$taskId") },
                )
            }

            // ── Serwis i przeglądy (kafelki „Serwis" i „Przeglądy") ───────────
            // Jeden ekran, dwa wejścia: parametr `inspections` ustala dziedzinę
            // na stałe. Ekran nie ma już przełącznika Przegląd/Serwis, więc
            // „Przeglądy" pokazują wyłącznie przeglądy, a „Serwis" wyłącznie
            // awarie (ustalenie 2026-09-03).
            composable(
                route = "service?inspections={inspections}",
                arguments = listOf(
                    navArgument("inspections") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { backStackEntry ->
                ServiceScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenJob = { jobId -> navController.navigate("service/job/$jobId") },
                    onOpenCard = { cardId -> navController.navigate("service/card/$cardId") },
                    onOpenDeal = { dealId -> navController.navigate("deal/$dealId") },
                    onOpenClient = { clientId -> navController.navigate("client/$clientId") },
                    domain = if (backStackEntry.arguments?.getString("inspections") == "1") {
                        ServiceDomain.PRZEGLAD
                    } else {
                        ServiceDomain.SERWIS
                    },
                )
            }

            composable(
                route = "service/job/{jobId}",
                arguments = listOf(navArgument("jobId") { type = NavType.StringType }),
            ) {
                ServiceJobScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenDeal = { dealId -> navController.navigate("deal/$dealId") },
                )
            }

            composable(
                route = "service/card/{cardId}",
                arguments = listOf(navArgument("cardId") { type = NavType.StringType }),
            ) {
                WarrantyCardScreen(onNavigateBack = { navController.popBackStack() })
            }

            // ── Montaże (kafelek pulpitu) ─────────────────────────────────────
            // Moduł montażysty: moje wyjazdy → teczka wyjazdu → pakowanie
            // i protokół. Makieta: design/mockups/modul-montaz.html.
            composable("installations") {
                JobsScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenJob = { jobId -> navController.navigate("montaz/$jobId") },
                )
            }

            // Trzy ekrany jednego wyjazdu siedzą we WSPÓLNYM podgrafie, żeby
            // dzieliły jeden ViewModel: licznik spakowanych pozycji ma być ten
            // sam na karcie i na liście pakowania, a niezapisane odpowiedzi
            // protokołu nie mogą przepadać przy cofnięciu do karty.
            navigation(
                route = "montaz/{jobId}",
                startDestination = "montaz/{jobId}/karta",
                arguments = listOf(navArgument("jobId") { type = NavType.StringType }),
            ) {
                composable("montaz/{jobId}/karta") { entry ->
                    val parent = remember(entry) { navController.getBackStackEntry("montaz/{jobId}") }
                    val jobId = entry.arguments?.getString("jobId").orEmpty()
                    JobScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onOpenPacking = { navController.navigate("montaz/$jobId/pakowanie") },
                        onOpenProtocol = { navController.navigate("montaz/$jobId/protokol") },
                        viewModel = hiltViewModel(parent),
                    )
                }
                composable("montaz/{jobId}/pakowanie") { entry ->
                    val parent = remember(entry) { navController.getBackStackEntry("montaz/{jobId}") }
                    JobPackingScreen(
                        onNavigateBack = { navController.popBackStack() },
                        viewModel = hiltViewModel(parent),
                    )
                }
                composable("montaz/{jobId}/protokol") { entry ->
                    val parent = remember(entry) { navController.getBackStackEntry("montaz/{jobId}") }
                    JobProtocolScreen(
                        onNavigateBack = { navController.popBackStack() },
                        viewModel = hiltViewModel(parent),
                    )
                }
            }

            // ── Protokół (kafelek pulpitu, moduł Protokoły) ───────────────────
            // Montaże z dzisiaj (rolki) → protokół montażu: „Do wykonania ⇄
            // Wykonano", plansza punktu i część wspólna budowy. Trzy ekrany
            // jednego montażu dzielą ViewModel (podgraf), a argument nazywa się
            // `jobId`, bo po nim karta manometru UT336P wie, czyja jest próba.
            composable("protocol") {
                ProtocolTodayScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onOpen = { jobId -> navController.navigate("protocol/$jobId") },
                )
            }
            navigation(
                route = "protocol/{jobId}",
                startDestination = "protocol/{jobId}/lista",
                arguments = listOf(navArgument("jobId") { type = NavType.StringType }),
            ) {
                composable("protocol/{jobId}/lista") { entry ->
                    val parent = remember(entry) { navController.getBackStackEntry("protocol/{jobId}") }
                    val jobId = entry.arguments?.getString("jobId").orEmpty()
                    ProtocolScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onOpenSite = { navController.navigate("protocol/$jobId/budowa") },
                        onOpenFolder = { pairKey, group ->
                            navController.navigate("protocol/$jobId/folder?p=${Uri.encode(pairKey)}&g=${Uri.encode(group)}")
                        },
                        onSign = { pairKey -> navController.navigate("protocol/$jobId/podpis?p=${Uri.encode(pairKey)}") },
                        vm = hiltViewModel(parent),
                    )
                }
                composable(
                    route = "protocol/{jobId}/podpis?p={pairKey}",
                    arguments = listOf(navArgument("pairKey") { type = NavType.StringType; defaultValue = "" }),
                ) { entry ->
                    val parent = remember(entry) { navController.getBackStackEntry("protocol/{jobId}") }
                    ProtocolSignScreen(
                        pairKey = entry.arguments?.getString("pairKey").orEmpty(),
                        onNavigateBack = { navController.popBackStack() },
                        vm = hiltViewModel(parent),
                    )
                }
                composable(
                    route = "protocol/{jobId}/folder?p={pairKey}&g={group}",
                    arguments = listOf(
                        navArgument("pairKey") { type = NavType.StringType; defaultValue = "" },
                        navArgument("group") { type = NavType.StringType; defaultValue = "" },
                    ),
                ) { entry ->
                    val parent = remember(entry) { navController.getBackStackEntry("protocol/{jobId}") }
                    val jobId = entry.arguments?.getString("jobId").orEmpty()
                    val pairKey = entry.arguments?.getString("pairKey").orEmpty()
                    ProtocolFolderScreen(
                        pairKey = pairKey,
                        group = entry.arguments?.getString("group").orEmpty(),
                        onNavigateBack = { navController.popBackStack() },
                        onOpenItem = { target -> navController.navigate("protocol/$jobId/punkt?t=${Uri.encode(target)}") },
                        onOpenFitting = { instance ->
                            navController.navigate("protocol/$jobId/zlaczka?p=${Uri.encode(pairKey)}&i=${Uri.encode(instance)}")
                        },
                        vm = hiltViewModel(parent),
                    )
                }
                composable(
                    route = "protocol/{jobId}/zlaczka?p={pairKey}&i={instance}",
                    arguments = listOf(
                        navArgument("pairKey") { type = NavType.StringType; defaultValue = "" },
                        navArgument("instance") { type = NavType.StringType; defaultValue = "" },
                    ),
                ) { entry ->
                    val parent = remember(entry) { navController.getBackStackEntry("protocol/{jobId}") }
                    val jobId = entry.arguments?.getString("jobId").orEmpty()
                    ProtocolFittingScreen(
                        pairKey = entry.arguments?.getString("pairKey").orEmpty(),
                        instance = entry.arguments?.getString("instance").orEmpty(),
                        onNavigateBack = { navController.popBackStack() },
                        onOpenItem = { target -> navController.navigate("protocol/$jobId/punkt?t=${Uri.encode(target)}") },
                        vm = hiltViewModel(parent),
                    )
                }
                composable(
                    route = "protocol/{jobId}/punkt?t={target}",
                    arguments = listOf(navArgument("target") { type = NavType.StringType; defaultValue = "" }),
                ) { entry ->
                    val parent = remember(entry) { navController.getBackStackEntry("protocol/{jobId}") }
                    ProtocolItemScreen(
                        target = entry.arguments?.getString("target").orEmpty(),
                        onNavigateBack = { navController.popBackStack() },
                        vm = hiltViewModel(parent),
                    )
                }
                composable("protocol/{jobId}/budowa") { entry ->
                    val parent = remember(entry) { navController.getBackStackEntry("protocol/{jobId}") }
                    ProtocolSiteScreen(
                        onNavigateBack = { navController.popBackStack() },
                        vm = hiltViewModel(parent),
                    )
                }
            }

            // ── Harmonogram ekip (kafelek pulpitu) ────────────────────────────
            // Oś ekip × dni z panelu (`/app/schedule`): przeciąganie etapów,
            // szuflada etapu, „Do zaplanowania" i publikacja tygodnia.
            composable("crew-schedule") {
                CrewScheduleScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenDeal = { dealId -> navController.navigate("deal/$dealId") },
                )
            }

            // ── Email (kafelek pulpitu = poczta huba Komunikacja) ─────────────
            composable("email") {
                EmailScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenThread = { threadId -> navController.navigate("email/$threadId") },
                )
            }

            composable(
                route = "email/{threadId}",
                arguments = listOf(navArgument("threadId") { type = NavType.StringType }),
            ) {
                EmailThreadScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenDeal = { dealId -> navController.navigate("deal/$dealId") },
                )
            }

            // ── Odprawa (skrzynka komunikatów firmowych) ──────────────────────
            composable("briefing") {
                BriefingScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenLearning = { itemId -> navController.navigate(if (itemId == null) "training" else "training?itemId=$itemId") },
                )
            }

            // ── Urlop (kafelek pulpitu = zakładka HR → Urlop) ─────────────────
            composable(
                route = "leave?tab={tab}",
                arguments = listOf(
                    navArgument("tab") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { backStackEntry ->
                LeaveScreen(
                    onNavigateBack = { navController.popBackStack() },
                    initialTab = backStackEntry.arguments?.getString("tab")?.takeIf { it.isNotBlank() },
                )
            }

            // ── Kalendarz (kafelek pulpitu) ───────────────────────────────────
            // `event` = wejście z przypomnienia: ten sam ekran z otwartą kartą
            // terminu. Slot wybrany w „Znajdź termin" wraca tą samą trasą przez
            // `savedStateHandle`, bo cofnięcie się po stosie nie niesie argumentów.
            composable(
                route = "calendar?event={event}",
                arguments = listOf(
                    navArgument("event") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { backStackEntry ->
                val handle = backStackEntry.savedStateHandle
                val slot = handle.get<LongArray>(PICKED_SLOT_KEY)
                val slotAttendees = handle.get<Array<String>>(PICKED_SLOT_PEOPLE_KEY)
                CalendarScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenFindTime = { navController.navigate("calendar/find-time") },
                    deepLinkEventId = backStackEntry.arguments?.getString("event")
                        ?.takeIf { it.isNotBlank() },
                    pickedSlot = slot?.takeIf { it.size == 2 }?.let { times ->
                        Triple(times[0], times[1], slotAttendees?.toList().orEmpty())
                    },
                    onSlotConsumed = {
                        handle.remove<LongArray>(PICKED_SLOT_KEY)
                        handle.remove<Array<String>>(PICKED_SLOT_PEOPLE_KEY)
                    },
                )
            }

            composable("calendar/find-time") {
                FindTimeScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onPickSlot = { start, end, people ->
                        navController.previousBackStackEntry?.savedStateHandle?.apply {
                            set(PICKED_SLOT_KEY, longArrayOf(start, end))
                            set(PICKED_SLOT_PEOPLE_KEY, people.toTypedArray())
                        }
                        navController.popBackStack()
                    },
                )
            }

            // ── Komunikator (kafelek „Komunikacja") ───────────────────────────
            //
            // Od 2026-09-23 skrzynka otwiera WŁASNY ekran rozmowy, a nie kartę
            // zadania: telefon ma czat z dymkami, załącznikami i kolejką offline.
            // Id wątku bywa `task:<taskId>`, więc w ścieżce jedzie zakodowane.
            composable("chat") {
                ChatListScreen(
                    onOpenThread = { threadId -> navController.navigate("chat/${Uri.encode(threadId)}") },
                    onNavigateBack = { navController.popBackStack() },
                )
            }

            composable(
                route = "chat/{threadId}",
                arguments = listOf(navArgument("threadId") { type = NavType.StringType }),
            ) {
                ChatThreadScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenTask = { taskId -> navController.navigate("task/$taskId") },
                    onOpenDeal = { dealId -> navController.navigate("deal/$dealId") },
                )
            }

            // ── CRM / lejek sprzedaży (kafelek pulpitu) ────────────────────────
            composable("crm") {
                DealListScreen(
                    onNavigateToDeal = { dealId -> navController.navigate("deal/$dealId") },
                    onNavigateBack = { navController.popBackStack() },
                )
            }

            composable(
                route = "deal/{dealId}",
                arguments = listOf(navArgument("dealId") { type = NavType.StringType }),
            ) { backStackEntry ->
                val dealId = backStackEntry.arguments!!.getString("dealId")!!
                DealDetailScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onCreateTask = { phone, name ->
                        val ph = Uri.encode(phone)
                        val nm = Uri.encode(name ?: "")
                        navController.navigate("create_task?phone=$ph&name=$nm")
                    },
                    onEdit = { navController.navigate("deal/$dealId/edit") },
                    onOpenArticle = { categoryId, pathLabel ->
                        val cat = Uri.encode(categoryId)
                        val label = Uri.encode(pathLabel)
                        navController.navigate("deal/$dealId/article/$cat?path=$label")
                    },
                    // Zakładka „Harmonogram" wchodzi w tę samą kartę projektu
                    // co kafelek „Projekty" — jeden ekran, jedno źródło prawdy.
                    onOpenProject = { projectId -> navController.navigate("projects/$projectId") },
                    // Zakładka „Zadania" korzysta z ekranów modułu Zadania:
                    // ta sama karta zadania i ten sam kreator, tylko z dealem
                    // wpisanym na sztywno (ustalenie 2026-09-08).
                    onOpenTask = { taskId -> navController.navigate("task/$taskId") },
                    // Tak samo zakładka „Komunikacja": wątek poczty otwiera
                    // ekran modułu Email, a nie druga czytelnia w karcie.
                    onOpenEmailThread = { threadId -> navController.navigate("email/$threadId") },
                    onCreateDealTask = { clientLabel, section ->
                        val label = Uri.encode(clientLabel ?: "")
                        val sec = Uri.encode(section ?: "")
                        navController.navigate(
                            "create_task?dealId=$dealId&dealLabel=$label&section=$sec",
                        )
                    },
                )
            }

            composable(
                route = "deal/{dealId}/edit",
                arguments = listOf(navArgument("dealId") { type = NavType.StringType }),
            ) {
                DealEditScreen(onNavigateBack = { navController.popBackStack() })
            }

            // Ścieżka instalacji („Ogrzewanie › Pompa ciepła") idzie parametrem,
            // a nie drugim odczytem katalogu: karta ma ją już policzoną, a ekran
            // artykułu potrzebuje jej wyłącznie jako nagłówka.
            composable(
                route = "deal/{dealId}/article/{categoryId}?path={path}",
                arguments = listOf(
                    navArgument("dealId") { type = NavType.StringType },
                    navArgument("categoryId") { type = NavType.StringType },
                    navArgument("path") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { backStackEntry ->
                KnowledgeArticleScreen(
                    pathLabel = backStackEntry.arguments?.getString("path").orEmpty()
                        .ifBlank { "Instalacja" },
                    onNavigateBack = { navController.popBackStack() },
                )
            }

            // ── Klienci (kartoteka z pulpitu) ──────────────────────────────────
            composable("clients") { entry ->
                // Komunikat z ekranu potomnego (dodano / scalono) wraca przez
                // savedStateHandle — inaczej po powrocie nie byłoby widać, że
                // zapis się udał.
                val message by entry.savedStateHandle
                    .getStateFlow<String?>(CLIENT_MESSAGE_KEY, null)
                    .collectAsState()
                ClientListScreen(
                    onNavigateToDetail = { clientId -> navController.navigate("client/$clientId") },
                    onNavigateToNew = { category ->
                        navController.navigate("client_form?category=${category.wire}")
                    },
                    onNavigateToMerge = { navController.navigate("client_merge") },
                    onNavigateBack = { navController.popBackStack() },
                    message = message,
                    onMessageShown = { entry.savedStateHandle.set<String?>(CLIENT_MESSAGE_KEY, null) },
                )
            }

            composable(
                route = "client/{clientId}",
                arguments = listOf(navArgument("clientId") { type = NavType.StringType }),
            ) {
                ClientDetailScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onNavigateToDeal = { dealId -> navController.navigate("deal/$dealId") },
                    onNavigateToEdit = { clientId ->
                        navController.navigate("client_form?clientId=$clientId")
                    },
                    onNavigateToCallDetail = { callLogId ->
                        navController.navigate("calllog/$callLogId")
                    },
                    onCreateTask = { phone, name ->
                        val ph = Uri.encode(phone)
                        val nm = Uri.encode(name ?: "")
                        navController.navigate("create_task?phone=$ph&name=$nm")
                    },
                    onOpenMeeting = { id -> navController.navigate("meetings/$id") },
                    onCreateMeeting = { navController.navigate("meetings/new") },
                )
            }

            composable(
                route = "client_form?clientId={clientId}&category={category}&phone={phone}&name={name}",
                arguments = listOf(
                    navArgument("clientId") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                    navArgument("category") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                    navArgument("phone") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                    navArgument("name") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                ),
            ) {
                ClientFormScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onSaved = { message, clientId ->
                        navController.previousBackStackEntry?.savedStateHandle?.apply {
                            set(CLIENT_MESSAGE_KEY, message)
                            if (clientId != null) set(NEW_CLIENT_ID_KEY, clientId)
                        }
                        navController.popBackStack()
                    },
                )
            }

            composable("client_merge") {
                ClientMergeScreen(onNavigateBack = { navController.popBackStack() })
            }

            // ── Call Logs ──────────────────────────────────────────────────────
            composable("calllogs") {
                CallLogListScreen(
                    onNavigateToDetail = { id -> navController.navigate("calllog/$id") },
                )
            }

            composable(
                route = "calllog/{callLogId}",
                arguments = listOf(navArgument("callLogId") { type = NavType.StringType }),
            ) { backStackEntry ->
                val callLogId = backStackEntry.arguments!!.getString("callLogId")!!
                CallLogDetailScreen(
                    callLogId = callLogId,
                    onNavigateBack = { navController.popBackStack() },
                    onNavigateToVoiceReport = { navController.navigate("voicereport/$callLogId") },
                    onNavigateToPostCallNote = { phone ->
                        // Z karty połączenia rozmówca jest już znany — kreator
                        // startuje od razu od streszczenia.
                        val encoded = URLEncoder.encode(phone, "UTF-8")
                        navController.navigate("post_call_note?phone=$encoded&skipContact=1")
                    },
                )
            }

            composable(
                route = "voicereport/{callLogId}",
                arguments = listOf(navArgument("callLogId") { type = NavType.StringType }),
            ) { backStackEntry ->
                val callLogId = backStackEntry.arguments!!.getString("callLogId")!!
                VoiceReportScreen(
                    callLogId = callLogId,
                    onNavigateBack = { navController.popBackStack() },
                )
            }

            // ── History ────────────────────────────────────────────────────────
            composable("history") {
                HistoryScreen(
                    onNavigateToTimeline = { clientId, phone ->
                        val route = when {
                            clientId != null -> "client_timeline?clientId=$clientId"
                            phone != null -> "client_timeline?phone=${URLEncoder.encode(phone, "UTF-8")}"
                            else -> return@HistoryScreen
                        }
                        navController.navigate(route)
                    },
                )
            }

            composable(
                route = "client_timeline?clientId={clientId}&phone={phone}",
                arguments = listOf(
                    navArgument("clientId") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                    navArgument("phone") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                ),
            ) {
                ClientTimelineScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onNavigateToCallDetail = { callLogId -> navController.navigate("calllog/$callLogId") },
                    onCreateTask = { phone, name ->
                        val ph = Uri.encode(phone)
                        val nm = Uri.encode(name ?: "")
                        navController.navigate("create_task?phone=$ph&name=$nm")
                    },
                )
            }

            // ── Settings (includes profile) ────────────────────────────────────
            composable("settings") {
                SettingsScreen()
            }

            // ── Kreator po rozmowie (rozmówca → streszczenie → zadanie) ────────
            composable(
                route = "post_call_note?phone={phone}&skipContact={skipContact}",
                arguments = listOf(
                    navArgument("phone") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                    navArgument("skipContact") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                ),
            ) { entry ->
                // Klient założony na formularzu wraca tu przez savedStateHandle —
                // kreator ma wtedy wznowić od planszy ze streszczeniem.
                val newClientId by entry.savedStateHandle
                    .getStateFlow<String?>(NEW_CLIENT_ID_KEY, null)
                    .collectAsState()
                PostCallNoteScreen(
                    onNavigateBack = { navController.popBackStack() },
                    newClientId = newClientId,
                    onNewClientConsumed = {
                        entry.savedStateHandle.set<String?>(NEW_CLIENT_ID_KEY, null)
                    },
                    onAddContact = { phone, suggestedName ->
                        val ph = Uri.encode(phone)
                        val nm = Uri.encode(suggestedName ?: "")
                        navController.navigate("client_form?phone=$ph&name=$nm")
                    },
                    onCreateTask = { handoff ->
                        val ph = Uri.encode(handoff.phone)
                        val nm = Uri.encode(handoff.name ?: "")
                        val cid = Uri.encode(handoff.clientId ?: "")
                        val note = Uri.encode(handoff.note)
                        // Kreator notatki znika ze stosu: po zapisaniu zadania
                        // nie ma sensu wracać na planszę „czy utworzyć zadanie?".
                        navController.navigate(
                            "create_task?phone=$ph&name=$nm&clientId=$cid&note=$note" +
                                "&mode=${CreateTaskViewModel.MODE_SHORT}",
                        ) {
                            popUpTo(entry.destination.id) { inclusive = true }
                        }
                    },
                )
            }

            // ── Nowe zadanie (pełny kreator albo skrót po rozmowie) ─────────────
            composable(
                route = "create_task?phone={phone}&name={name}&clientId={clientId}" +
                    "&note={note}&mode={mode}&dealId={dealId}&dealLabel={dealLabel}" +
                    "&section={section}",
                arguments = listOf(
                    navArgument("phone") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                    // Wejście z karty deala: deal jest ustalony i nie da się go
                    // w kreatorze zmienić, więc plansza „kogo dotyczy" odpada.
                    navArgument("dealId") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                    navArgument("dealLabel") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                    navArgument("section") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                    navArgument("name") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                    navArgument("clientId") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                    navArgument("note") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                    navArgument("mode") {
                        type = NavType.StringType; nullable = true; defaultValue = null
                    },
                ),
            ) {
                CreateTaskScreen(onNavigateBack = { navController.popBackStack() })
            }
        }
    }
}
