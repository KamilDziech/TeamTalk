package com.ekotak.teamtalk.presentation.home

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Rejestr modułów pulpitu — odwzorowanie ekranu startowego board360
 * (web/src/app/app/Dashboard.tsx + lib/modules.ts). Etykiety, opisy, kolory
 * akcentu i ikony są przeniesione 1:1, żeby aplikacja mobilna i panel czytały
 * się jak jeden produkt.
 *
 * Świadomie pominięte na mobile (ustalone z zamawiającym): Raporty, Zasoby,
 * Marketing i Faktury KSeF — to moduły „biurkowe", bez sensownego zastosowania
 * w terenie. Kolejność pozostałych = DEFAULT_ORDER z pulpitu board360.
 */
data class HomeModule(
    /** Klucz zgodny z rejestrem modułów board360 (MODULES.key). */
    val key: String,
    val label: String,
    val desc: String,
    /** Kolor akcentu kafelka (META[key].color w board360). */
    val color: Color,
    val icon: ImageVector,
    /**
     * Uprawnienie, bez którego kafelka nie widać (jak `roles` w rejestrze
     * panelu). `null` = widzi każdy, a o odmowie mówi dopiero ekran modułu.
     */
    val requiredPermission: String? = null,
)

// ── Pomocniki: SVG board360 → ImageVector ────────────────────────────────────
// Ikony w panelu to kreska 1.7 na siatce 24 (fill: none). Odtwarzamy je jako
// ścieżki wektorowe — kolor nadaje `tint` przy rysowaniu (Icon), stąd czarny
// SolidColor jako wartość zastępcza.

/** `<rect x y width height rx>` z SVG jako dane ścieżki. */
private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float): String =
    "M${x + r},$y H${x + w - r} A$r,$r 0 0 1 ${x + w},${y + r} " +
        "V${y + h - r} A$r,$r 0 0 1 ${x + w - r},${y + h} " +
        "H${x + r} A$r,$r 0 0 1 $x,${y + h - r} " +
        "V${y + r} A$r,$r 0 0 1 ${x + r},$y Z"

/** `<circle cx cy r>` z SVG jako dane ścieżki. */
private fun circle(cx: Float, cy: Float, r: Float): String =
    "M${cx - r},$cy a$r,$r 0 1 0 ${2 * r},0 a$r,$r 0 1 0 ${-2 * r},0"

private fun moduleIcon(vararg paths: String): ImageVector =
    ImageVector.Builder(
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        paths.forEach { data ->
            addPath(
                pathData = addPathNodes(data),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

/** Moduły ekranu startowego, w kolejności z pulpitu board360. */
val HOME_MODULES: List<HomeModule> = listOf(
    HomeModule(
        key = "assistant",
        label = "Asystent",
        desc = "Czat AI oparty na wiedzy firmy — pytania i akcje",
        color = Color(0xFFA371F7),
        icon = moduleIcon(
            rect(3f, 4f, 18f, 13f, 2.5f),
            "M8.5 17v3.2L12.8 17",
            "M12 7.2l1 2.6 2.6 1-2.6 1-1 2.6-1-2.6-2.6-1 2.6-1z",
        ),
    ),
    HomeModule(
        key = "briefing",
        label = "Odprawa",
        desc = "Komunikaty z biura i zmiany w harmonogramie ekip",
        color = Color(0xFFF59E0B),
        icon = moduleIcon(
            "M11 4h9a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1h-5l-4 3.5V15H5a1 1 0 0 1-1-1V8",
            "M7 4.5v5M4.5 7h5",
        ),
    ),
    HomeModule(
        key = "crm",
        label = "CRM",
        desc = "Leady, deale, oferty — główny moduł sprzedaży",
        color = Color(0xFF44D62C),
        icon = moduleIcon("M3.5 5h17l-6.6 7.6V19l-3.8 1.8v-8.2z"),
    ),
    // Kreator nowego leada (ustalenie 2026-09-13). W panelu nie ma osobnego
    // modułu — lead dodaje się z kolumny lejka; na telefonie kontakt przyjmuje
    // się w biegu, więc kafelek otwiera kreator od razu, bez listy.
    HomeModule(
        key = "lead",
        label = "LEAD",
        desc = "Nowy lead w kilku krokach — telefon, spotkanie, polecenie, targi",
        color = Color(0xFF44D62C),
        icon = moduleIcon(
            circle(9f, 8f, 3.2f),
            "M3 19.5a6 6 0 0 1 12 0",
            "M18.5 8v6M15.5 11h6",
        ),
    ),
    HomeModule(
        key = "clients",
        label = "Klienci",
        desc = "Kartoteka klientów — dane i historia instalacji",
        color = Color(0xFF38BDF8),
        icon = moduleIcon(
            circle(9f, 8f, 3.2f),
            "M3 19.5a6 6 0 0 1 12 0",
            "M16.5 5.6a3.2 3.2 0 0 1 0 4.8",
            "M18 14.4a6 6 0 0 1 3 5.1",
        ),
    ),
    // Cele (decyzja 2026-09-23). Raporty świadomie pominięto na mobile jako
    // „biurkowe", ale cel jest OSOBISTY: człowiek w terenie ma widzieć, ile
    // dowiózł i czy jest w tempie, bez wracania do biurka.
    HomeModule(
        key = "goals",
        label = "Cele",
        desc = "Cele osobiste, działu i firmy — realizacja i tempo okresu",
        color = Color(0xFFFBBF24),
        icon = moduleIcon(
            circle(12f, 12f, 8f),
            circle(12f, 12f, 4.4f),
            circle(12f, 12f, 1.2f),
        ),
    ),
    HomeModule(
        key = "map",
        label = "Mapa",
        desc = "Deale i klienci na mapie regionu",
        color = Color(0xFFF778BA),
        icon = moduleIcon(
            "M9 4.5 3.5 6.7v12.8L9 17.3l6 2.2 5.5-2.2V4.5L15 6.7z",
            "M9 4.5v12.8M15 6.7v12.8",
        ),
    ),
    HomeModule(
        key = "communication",
        label = "Komunikacja",
        desc = "WhatsApp, e-mail i notatki w jednym miejscu",
        color = Color(0xFF22D3EE),
        icon = moduleIcon(
            "M15.5 13.5a1.8 1.8 0 0 1-1.8 1.8H8l-3.4 3v-3a1.8 1.8 0 0 1-1.3-1.8v-7a1.8 1.8 0 0 1 1.8-1.8h8.6a1.8 1.8 0 0 1 1.8 1.8z",
            "M18.9 8.5h.4A1.8 1.8 0 0 1 21 10.3v7a1.8 1.8 0 0 1-1.3 1.8v3l-2.6-2.3",
        ),
    ),
    // Drugi kafelek z huba Komunikacja: w panelu poczta jest ZAKŁADKĄ modułu
    // Komunikacja (/app/communication), obok Komunikatora, WhatsAppa i telefonu.
    // Na telefonie dostaje własne wejście, bo skrzynkę otwiera się dziesięć razy
    // dziennie i nikt nie chce po drodze wybierać kanału (ustalenie 2026-09-06,
    // ten sam zabieg co przy parach Serwis / Przeglądy i Urlop / Szkolenia).
    // Kolor cyjanowy jak kafelek Komunikacji — to ten sam moduł panelu.
    HomeModule(
        key = "email",
        label = "Email",
        desc = "Skrzynka firmowa i Twoja własna",
        color = Color(0xFF22D3EE),
        icon = moduleIcon(
            // Koperta: prostokąt i „daszek" zaklejenia.
            rect(3f, 5.5f, 18f, 13f, 2f),
            "M3.6 7 12 13.2 20.4 7",
        ),
    ),
    HomeModule(
        key = "installations",
        label = "Montaże",
        // Na telefonie to moduł MONTAŻYSTY, a nie planowanie z panelu: pakowanie
        // w magazynie, nawigacja pod budowę i protokół odbioru (2026-09-23).
        // Terminy i obsadę układa koordynator w panelu.
        desc = "Pakowanie, dojazd i protokół odbioru",
        color = Color(0xFF4F8CFF),
        icon = moduleIcon(
            rect(3f, 5f, 18f, 11f, 1.5f),
            "M9 5v11M15 5v11M3 10.5h18",
            "M12 16v4M8.5 20h7",
        ),
    ),
    // Kafelek „Protokół" (moduł Protokoły, decyzje usera 2026-11-27): skrót do
    // protokołu montażu z DZISIAJ — część wspólna budowy, etapy instalacji,
    // dowody ze zdjęciami i filmami. Makieta: design/mockups/modul-protokol.html.
    HomeModule(
        key = "protocol",
        label = "Protokół",
        desc = "Dziennik budowy: dzisiejszy montaż krok po kroku",
        color = Color(0xFF2DD4BF),
        icon = moduleIcon(
            "M9 11l3 3L22 4",
            "M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11",
        ),
        requiredPermission = "installation.view",
    ),
    // Harmonogram ekip — oś montaży koordynatora, 1:1 z modułem panelu
    // (`crew-schedule`, w menu między Montażami a Serwisem). Kafelek widzą
    // tylko ci, którzy planują: `installation.assign` = koordynator, zarząd
    // i admin (decyzja 2026-09-23). Monter ma swoje „Montaże".
    HomeModule(
        key = "crew-schedule",
        label = "Harmonogram",
        desc = "Ekipy na osi czasu — planowanie i publikacja tygodnia",
        color = Color(0xFF3FB6A8),
        icon = moduleIcon(
            rect(3f, 4f, 18f, 17f, 2f),
            "M3 9h18",
            "M7 13h7",
            "M10 17h8",
        ),
        requiredPermission = "installation.assign",
    ),
    HomeModule(
        key = "projects",
        label = "Projekty",
        desc = "Kamienie milowe i moje zadania w projektach",
        color = Color(0xFF7C5CFF),
        icon = moduleIcon(
            "M4 6.5h16M4 12h16M4 17.5h10",
            "M18.5 16l1.6 1.6 3-3.2",
        ),
    ),
    HomeModule(
        key = "service",
        label = "Serwis",
        desc = "Zgłoszenia i przeglądy serwisowe",
        color = Color(0xFFFF7B54),
        icon = moduleIcon(
            "M15.4 4.4a4.5 4.5 0 0 0-5.9 5.5L4 15.4a2 2 0 0 0 2.8 2.8l5.5-5.5a4.5 4.5 0 0 0 5.5-5.9l-2.7 2.7-2.4-.6-.6-2.4z",
        ),
    ),
    // Kafelek spoza rejestru board360: w panelu przeglądy są DZIEDZINĄ wewnątrz
    // Serwisu, nie osobnym modułem. Na telefonie serwisant wchodzi w nie kciukiem
    // w drodze do klienta, więc dokładamy drugie wejście do tego samego ekranu —
    // ustalenie z 2026-09-02, patrz design/mockups/modul-serwis.html.
    // Od 2026-09-03 te dwa kafelki SĄ przełącznikiem dziedziny: ekran otwiera się
    // na stałe w swojej dziedzinie i nie ma już segmentów Przegląd / Serwis.
    HomeModule(
        key = "inspections",
        label = "Przeglądy",
        desc = "Karty gwarancyjne i harmonogram 5 lat",
        color = Color(0xFF17B3A3),
        icon = moduleIcon(
            "M12 3.2l7 2.6v5.6c0 4.2-2.9 7.6-7 9.4-4.1-1.8-7-5.2-7-9.4V5.8z",
            "M8.8 12.1l2.2 2.2 4.2-4.4",
        ),
    ),
    HomeModule(
        key = "inventory",
        label = "Magazyn",
        desc = "Stany magazynowe i ruchy materiałów",
        color = Color(0xFFEAB308),
        icon = moduleIcon(
            "M20.5 15.6V8.4a1.5 1.5 0 0 0-.8-1.3l-6.9-3.8a1.5 1.5 0 0 0-1.6 0L4.3 7.1a1.5 1.5 0 0 0-.8 1.3v7.2a1.5 1.5 0 0 0 .8 1.3l6.9 3.8a1.5 1.5 0 0 0 1.6 0l6.9-3.8a1.5 1.5 0 0 0 .8-1.3z",
            "M3.7 7.6 12 12.2l8.3-4.6M12 12.2V21",
        ),
    ),
    HomeModule(
        key = "tasks",
        label = "Zadania",
        desc = "Twoje zadania i przypomnienia",
        color = Color(0xFFC084FC),
        icon = moduleIcon(
            "M9 4.5H6.5a1.5 1.5 0 0 0-1.5 1.5v13a1.5 1.5 0 0 0 1.5 1.5h11a1.5 1.5 0 0 0 1.5-1.5V6a1.5 1.5 0 0 0-1.5-1.5H15",
            rect(9f, 2.8f, 6f, 3.4f, 1f),
            "M8.6 12l1.7 1.7 3.4-3.4",
            "M15.5 16.5h-7",
        ),
    ),
    // Zakładka „Urlop" modułu HR panelu (/app/hr). Nazwa mówi, co jest w środku:
    // kartotek kadrowych na telefonie nie ma, jest sam urlop
    // (ustalenie 2026-09-06, design/mockups/modul-urlop.html). Kolor bursztynowy
    // zamiast HR-owego #5EEAD4 ze Szkoleń — te dwa kafelki prowadzą w zupełnie
    // inne miejsca, a bursztyn wiąże kafelek z kolorem wniosku w toku (#FFCF8F)
    // w samym module. Ten sam zabieg co przy parze Serwis / Przeglądy.
    HomeModule(
        key = "hr",
        label = "Urlop",
        desc = "Wymiar, wnioski urlopowe i nieobecności zespołu",
        color = Color(0xFFF0A742),
        icon = moduleIcon(
            // Parasol plażowy: kopuła, maszt, podstawka.
            "M3.4 12.4c1.4-5 4.8-7.6 8.6-7.6s7.2 2.6 8.6 7.6z",
            "M12 4.8V20",
            "M9.4 20.4a2.6 2.6 0 0 1 5.2 0",
        ),
    ),
    // Kafelek spoza rejestru board360: w panelu szkolenia są ZAKŁADKĄ modułu HR
    // Drugi kafelek z modułu HR: w panelu szkolenia są ZAKŁADKĄ HR
    // (/app/hr → „Szkolenia"), a HR jako całość był z pulpitu mobilnego
    // wypchnięty jako biurkowy. Same szkolenia biurkowe nie są — montażysta
    // ogląda film w busie, nie przy biurku (ustalenie 2026-09-06). Kolor bierzemy
    // z kafelka HR w Pomocy panelu (#5EEAD4), żeby to był ten sam moduł.
    HomeModule(
        key = "training",
        label = "Szkolenia",
        desc = "Twoje szkolenia, testy i poziomy",
        color = Color(0xFF5EEAD4),
        icon = moduleIcon(
            "M12 4.2 2.8 8.4 12 12.6l9.2-4.2z",
            "M6.4 10.3v4.9c0 1.7 2.5 3 5.6 3s5.6-1.3 5.6-3v-4.9",
            "M21.2 8.4v5.4",
        ),
    ),
    HomeModule(
        key = "calendar",
        label = "Kalendarz",
        desc = "Terminy, wizyty i wydarzenia zespołu",
        color = Color(0xFFFB7185),
        icon = moduleIcon(
            rect(3.5f, 5f, 17f, 15.5f, 1.8f),
            "M3.5 9.5h17M8 3.5v3M16 3.5v3",
            rect(7f, 12.5f, 3f, 3f, 0.6f),
        ),
    ),
    // Spotkanie (decyzja 2026-09-28): zarząd / z pracownikiem / szkolenie,
    // agenda z checklistą, nagrywanie w tle i podsumowanie z zadaniami.
    // Bez flagi — kto widzi które spotkanie, rozstrzyga serwer.
    HomeModule(
        key = "meetings",
        label = "Spotkanie",
        desc = "Agenda, nagranie w tle i podsumowanie z zadaniami",
        color = Color(0xFFF59E0B),
        icon = moduleIcon(
            rect(4f, 9f, 16f, 7f, 1.5f),
            circle(7f, 5.5f, 1.8f),
            circle(12f, 5.5f, 1.8f),
            circle(17f, 5.5f, 1.8f),
            "M6 16v4M18 16v4",
        ),
    ),
)

/** Moduł po kluczu — dla ekranu-zaślepki otwieranego z kafelka. */
fun homeModule(key: String?): HomeModule? = HOME_MODULES.firstOrNull { it.key == key }
