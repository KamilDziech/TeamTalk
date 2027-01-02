package com.ekotak.teamtalk.data.remote.api

import com.ekotak.teamtalk.data.remote.dto.*
import kotlinx.serialization.json.JsonObject
import okhttp3.MultipartBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.*

interface TeamTalkApi {

    // ── Auth (board360) ────────────────────────────────────────────────────────
    // Logowanie mobilne board360 zwraca podpisany token sesji (cookie b360_session).
    // Brak refresh/register/logout po stronie API: wylogowanie = wyczyszczenie tokenu
    // lokalnie, konta zakłada panel web board360.

    @POST("api/auth/mobile-login")
    suspend fun mobileLogin(@Body request: MobileLoginRequest): MobileLoginResponseDto

    /** Wysyła kod do ustawienia nowego hasła; odpowiedź nie zdradza, czy konto istnieje. */
    @POST("api/auth/password-reset/request")
    suspend fun requestPasswordReset(@Body request: PasswordResetRequest)

    @POST("api/auth/password-reset/confirm")
    suspend fun confirmPasswordReset(@Body request: PasswordResetConfirmRequest)

    // ── Aktualizacja aplikacji ────────────────────────────────────────────────

    @GET("api/app-releases/check")
    suspend fun checkAppUpdate(@Query("versionCode") versionCode: Int): AppUpdateCheckDto

    @PUT("api/app-releases/device")
    suspend fun registerAppDevice(@Body request: AppDeviceRequest): Response<Unit>

    /** Plik APK (~30 MB) — `@Streaming`, żeby nie lądował w pamięci. */
    @Streaming
    @GET("api/app-releases/{id}/apk")
    suspend fun downloadAppRelease(@Path("id") id: String): ResponseBody

    @GET("api/me")
    suspend fun getMe(): MobileUserDto

    // ── Clients (kartoteka) ────────────────────────────────────────────────────
    // Odczyt wymaga `crm.view`, tworzenie i edycja `deal.manage`, anonimizacja
    // `settings.company`. Scalanie: admin albo właściciel szansy (waliduje API).

    @GET("api/clients")
    suspend fun getClients(@Query("q") q: String? = null): List<ClientResponseDto>

    @GET("api/clients/{id}")
    suspend fun getClientById(@Path("id") id: String): ClientResponseDto

    @POST("api/clients")
    suspend fun createClient(@Body request: CreateClientRequest): ClientResponseDto

    /**
     * Częściowa aktualizacja danych klienta. Ciało budujemy jako `JsonObject`
     * (`buildClientPatch`) — API rozróżnia brak pola od jawnego `null`.
     */
    @PATCH("api/clients/{id}")
    suspend fun updateClient(
        @Path("id") id: String,
        @Body patch: JsonObject,
    ): ClientResponseDto

    /** Scalenie duplikatów (`sourceIds`) w klienta `:id`. Nie da się cofnąć. */
    @POST("api/clients/{id}/merge")
    suspend fun mergeClients(
        @Path("id") id: String,
        @Body request: MergeClientsRequest,
    ): ClientResponseDto

    /** Anonimizacja danych osobowych (RODO) — rekord zostaje, dane znikają. */
    @POST("api/clients/{id}/erase")
    suspend fun eraseClient(@Path("id") id: String): ClientResponseDto

    /** Q&A na podstawie notatek i komunikacji ze wszystkich deali klienta. */
    @POST("api/clients/{id}/assistant")
    suspend fun askClientAssistant(
        @Path("id") id: String,
        @Body request: ClientAssistantRequest,
    ): ClientAssistantReplyDto

    // ── Asystent firmowy (kafelek „Asystent" pulpitu) ─────────────────────────
    // Czat dostępny dla każdej zalogowanej roli. Serwer sam sięga po Kontekst
    // organizacji i dane CRM (zawężone widocznością wołającego), a akcje zapisu
    // tylko PROPONUJE — wykonanie to osobne żądanie po zatwierdzeniu.

    @POST("api/assistant/chat")
    suspend fun askAssistant(@Body request: AssistantChatRequest): AssistantChatReplyDto

    /** Wykonanie zatwierdzonej propozycji; RBAC per typ akcji egzekwuje API. */
    @POST("api/assistant/actions")
    suspend fun runAssistantAction(
        @Body request: AssistantActionRequest,
    ): AssistantActionResultDto

    /** Skan wizytówki (zdjęcie w polu `file`): QR i/lub odczyt modelem, bez zapisu. */
    @Multipart
    @POST("api/assistant/card-scan")
    suspend fun scanBusinessCard(
        @Part file: MultipartBody.Part,
    ): com.ekotak.teamtalk.data.remote.dto.CardScanResponseDto

    // ── Deals (CRM / lejek sprzedaży) ──────────────────────────────────────────
    // Odczyt wymaga `crm.view`, zmiany `deal.manage` (RBAC egzekwuje API).
    // Uwaga: lista NIE zwraca klienta — dane klienta doklejamy z `api/clients`.

    @GET("api/deals")
    suspend fun getDeals(
        @Query("stage") stage: String? = null,
        @Query("overdue") overdue: String? = null,
    ): List<DealResponseDto>

    @GET("api/deals/{id}")
    suspend fun getDealById(@Path("id") id: String): DealResponseDto

    /** Przejście etapu. 422 z `{message, missing[]}` przy blokadzie walidacyjnej. */
    @POST("api/deals/{id}/stage")
    suspend fun changeDealStage(
        @Path("id") id: String,
        @Body request: ChangeStageRequest,
    ): DealResponseDto

    /**
     * Częściowa aktualizacja karty. Ciało budujemy jako `JsonObject`
     * (`buildDealPatch`), bo API rozróżnia brak pola od jawnego `null`,
     * a wspólny `Json` aplikacji ma `explicitNulls = false`.
     */
    @PATCH("api/deals/{id}")
    suspend fun updateDeal(
        @Path("id") id: String,
        @Body patch: JsonObject,
    ): DealResponseDto

    // ── Kontakty towarzyszące deala (mąż/żona itp.) ────────────────────────────
    // Główny kontakt to `Deal.clientId`; poniższe endpointy zarządzają wyłącznie
    // dodatkowymi. Każdy kontakt jest osobnym rekordem kartoteki — odpięcie go
    // od deala nie usuwa klienta.

    @GET("api/deals/{id}/contacts")
    suspend fun getDealCompanions(@Path("id") id: String): List<ClientResponseDto>

    /** Dopina istniejącego klienta; odpowiedź to pełna lista po zmianie. */
    @POST("api/deals/{id}/contacts")
    suspend fun addDealCompanion(
        @Path("id") id: String,
        @Body request: DealContactRequest,
    ): List<ClientResponseDto>

    /** Zamiana głównego kontaktu z towarzyszącym. Odpowiedź: `{ok: true}`. */
    @PATCH("api/deals/{id}/contacts/primary")
    suspend fun setPrimaryDealContact(
        @Path("id") id: String,
        @Body request: DealContactRequest,
    ): JsonObject

    /** Odpięcie kontaktu towarzyszącego (204 — bez ciała odpowiedzi). */
    @DELETE("api/deals/{id}/contacts/{clientId}")
    suspend fun removeDealCompanion(
        @Path("id") id: String,
        @Path("clientId") clientId: String,
    )

    /** Q&A ograniczone do komunikacji w TYM dealu (grounding na jednej karcie). */
    @POST("api/deals/{id}/assistant")
    suspend fun askDealAssistant(
        @Path("id") id: String,
        @Body request: ClientAssistantRequest,
    ): ClientAssistantReplyDto

    /** Migawki instalacji karty deala — wybór klienta per etap, z dziedziczeniem. */
    @GET("api/deals/{id}/installations")
    suspend fun getDealInstallations(@Path("id") id: String): DealInstallationsDto

    /**
     * Nadpisanie migawki jednego etapu. Ciało niesie PEŁNY wybór po zmianie —
     * API nie scala list, tylko podmienia. Wymaga `deal.manage`.
     */
    @PUT("api/deals/{id}/installations/{stage}")
    suspend fun setDealInstallations(
        @Path("id") id: String,
        @Path("stage") stage: String,
        @Body request: SetInstallationsRequest,
    ): DealInstallationsDto

    // ── Pliki deala (zakładka „Pliki") ────────────────────────────────────────
    // Odczyt i pobranie: `crm.view`; wgranie, usunięcie, zmiana sekcji i zapis
    // przygotowania rzutu: `deal.manage`. Treść trzyma MinIO po stronie API,
    // tutaj lecą metadane i strumienie.

    @GET("api/deals/{id}/documents")
    suspend fun getDealDocuments(@Path("id") dealId: String): List<DealDocumentDto>

    /**
     * Wgranie pliku (pole `file`, sekcja w polu `category`). Limit board360:
     * 25 MB. Bez `category` serwer wybiera sekcję sam po nazwie pliku — panel
     * nazywa to „automatycznie (wykryj sekcję)".
     *
     * `photoData` (JSON jako tekst) niesie przypisanie kadru audytu. Leci
     * RAZEM z treścią, bo osobny PATCH po uploadzie zostawiałby okno, w którym
     * zdjęcie z terenu leży w plikach i nikt nie wie, co przedstawia — a to
     * właśnie na granicy zasięgu telefon traci połączenie.
     */
    @Multipart
    @POST("api/deals/{id}/documents")
    suspend fun uploadDealDocument(
        @Path("id") dealId: String,
        @Part file: MultipartBody.Part,
        @Part("category") category: okhttp3.RequestBody? = null,
        @Part("photoData") photoData: okhttp3.RequestBody? = null,
    ): DealDocumentDto

    @PATCH("api/documents/{id}")
    suspend fun setDocumentCategory(
        @Path("id") id: String,
        @Body body: JsonObject,
    ): DealDocumentDto

    /**
     * Przygotowanie rzutu (skala + obrysy pomieszczeń). Ciało jako `JsonObject`,
     * bo `{"planData": null}` KASUJE przygotowanie i musi dojść jako jawny
     * `null`, a nie jako brak pola.
     */
    @PATCH("api/documents/{id}/plan-data")
    suspend fun setDocumentPlanData(
        @Path("id") id: String,
        @Body body: JsonObject,
    ): DealDocumentDto

    /**
     * Przypisanie kadru audytu — w praktyce opis dopisany do zdjęcia. Ciało
     * jako `JsonObject` z tego samego powodu co przy rzucie: `{"photoData": null}`
     * ODPINA kadr od audytu i musi dojść jako jawny `null`.
     */
    @PATCH("api/documents/{id}/photo-data")
    suspend fun setDocumentPhotoData(
        @Path("id") id: String,
        @Body body: JsonObject,
    ): DealDocumentDto

    /** Treść pliku. `@Streaming` — rzut z aparatu potrafi mieć kilkanaście MB. */
    @Streaming
    @GET("api/documents/{id}")
    suspend fun downloadDocument(@Path("id") id: String): ResponseBody

    /** Czy plik jest PDF-em i ile ma stron — pasek miniatur pyta o to najpierw. */
    @GET("api/documents/{id}/preview")
    suspend fun getDocumentPreview(@Path("id") id: String): DocumentPreviewDto

    /**
     * Strona PDF-a jako JPEG. Telefon woli renderować strony u siebie
     * (`PdfRenderer`, działa bez zasięgu), ale gdy PDF-a nie ma jeszcze
     * w pamięci podręcznej, jedna strona z serwera jest tańsza niż całość.
     */
    @Streaming
    @GET("api/documents/{id}/preview/{page}")
    suspend fun getDocumentPage(
        @Path("id") id: String,
        @Path("page") page: Int,
    ): ResponseBody

    @DELETE("api/documents/{id}")
    suspend fun deleteDocument(@Path("id") id: String)

    // ── Audyty deala (zakładka „Audyt") ───────────────────────────────────────
    // Jeden endpoint obsługuje dwie rzeczy naraz: audyty Heizlast i formularz
    // audytu instalacji — rozróżnia je `formData.kind`. Odczyt wymaga
    // `crm.view`, zapis `deal.manage`. Zapis formularza dla deala z podpisaną
    // umową API odrzuca (409), dopóki ciało nie niesie `zmianaOferty: true`.

    @GET("api/deals/{id}/audits")
    suspend fun getDealAudits(@Path("id") id: String): List<AuditDto>

    /**
     * Ciało jako `JsonObject` z tego samego powodu co przy `PATCH` deala:
     * formularz audytu musi umieć wysłać jawnego `null`-a, żeby skasować
     * odpowiedź na pytanie warunkowe, które przestało być widoczne.
     */
    @POST("api/deals/{id}/audits")
    suspend fun createDealAudit(
        @Path("id") id: String,
        @Body body: JsonObject,
    ): AuditDto

    @PATCH("api/audits/{id}")
    suspend fun updateAudit(
        @Path("id") id: String,
        @Body body: JsonObject,
    ): AuditDto

    // ── Umowy deala (zakładka „Umowa") ────────────────────────────────────────
    // Odczyt listy i podglądu idzie na `crm.view`; generowanie, zmiana,
    // unieważnienie i odtworzenie zamówienia wymagają `deal.manage`, a decyzje
    // o zmianie — uprawnienia zarządu (`contract.change.approve`). Zakładka
    // dostaje z serwera gotowe flagi (`zarzad`, `mogeZdecydowac`, `mozeZmienic`)
    // i nie zgaduje uprawnień sama.

    /**
     * Umowy deala. Czyta je zakładka „Umowa" oraz — po samą blokadę oferty —
     * zakładki „Audyt" i „Oferta" (podpisana umowa zamyka audyt do odczytu).
     */
    @GET("api/deals/{id}/contracts")
    suspend fun getDealContracts(@Path("id") id: String): List<ContractDto>

    /** Nowa umowa z Załącznikiem nr 1 — odpowiedź niesie link do podpisu. */
    @POST("api/deals/{dealId}/contracts")
    suspend fun createDealContract(
        @Path("dealId") dealId: String,
        @Body body: ContractFillingDto,
    ): ContractGenerateResponse

    /**
     * Podgląd dokumentu jako HTML — dokładnie ten, z którego powstaje PDF.
     * Telefon pokazuje go w `WebView`, bo PDF trzeba najpierw pobrać w całości,
     * a handlowiec u klienta chce zobaczyć treść od razu.
     */
    @GET("api/deals/{dealId}/contracts/{id}/preview")
    suspend fun getContractPreview(
        @Path("dealId") dealId: String,
        @Path("id") id: String,
    ): ContractPreviewDto

    /** Gotowy PDF do udostępnienia klientowi. `@Streaming` — to kilkaset kB. */
    @Streaming
    @GET("api/deals/{dealId}/contracts/{id}/pdf")
    suspend fun downloadContractPdf(
        @Path("dealId") dealId: String,
        @Path("id") id: String,
    ): ResponseBody

    /** Treść umowy odtworzona jako formularz — prefill edycji przy zmianie. */
    @GET("api/deals/{dealId}/contracts/{id}/wypelnienie")
    suspend fun getContractFilling(
        @Path("dealId") dealId: String,
        @Path("id") id: String,
    ): ContractFillingResponse

    /** Nowy link do podpisu (zgubiony link, wygasły token, brakująca parafa). */
    @POST("api/deals/{dealId}/contracts/{id}/resend")
    suspend fun resendDealContract(
        @Path("dealId") dealId: String,
        @Path("id") id: String,
        @Body body: EmptyBody = EmptyBody(),
    ): ContractResendResponse

    /** Zgłoszenie zmiany podpisanej umowy — nowa wersja albo aneks. */
    @POST("api/deals/{dealId}/contracts/{id}/change")
    suspend fun requestContractChange(
        @Path("dealId") dealId: String,
        @Path("id") id: String,
        @Body body: ContractChangeRequest,
    ): ContractChangeResponse

    /** Akceptacja zmiany przez zarząd — to ona wysyła umowę do klienta. */
    @POST("api/deals/{dealId}/contracts/{id}/change/approve")
    suspend fun approveContractChange(
        @Path("dealId") dealId: String,
        @Path("id") id: String,
        @Body body: ContractApproveRequest = ContractApproveRequest(),
    ): ContractResendResponse

    /** Odrzucenie wniosku o zmianę — podpisana umowa zostaje bez zmian. */
    @POST("api/deals/{dealId}/contracts/{id}/change/reject")
    suspend fun rejectContractChange(
        @Path("dealId") dealId: String,
        @Path("id") id: String,
        @Body body: ContractRejectRequest,
    )

    /** Odtworzenie zamówienia z Załącznika nr 1 podpisanej umowy (idempotentne). */
    @POST("api/deals/{dealId}/contracts/{id}/zamowienie")
    suspend fun rebuildContractOrder(
        @Path("dealId") dealId: String,
        @Path("id") id: String,
        @Body body: EmptyBody = EmptyBody(),
    ): ContractOrderResponse

    @DELETE("api/deals/{dealId}/contracts/{id}")
    suspend fun cancelDealContract(
        @Path("dealId") dealId: String,
        @Path("id") id: String,
    )

    // ── Zamówienia deala (zakładka „Zamówienie") ──────────────────────────────
    // Oferty czyta każdy z `crm.view`; zamówienia — także do odczytu — wymagają
    // `order.manage`, bo panel trzyma je pod jednym uprawnieniem z zapisem.
    // Zakładka radzi sobie z odmową każdego z tych odczytów osobno.

    /** Oferty deala — z wygranych zakłada się zamówienie. */
    @GET("api/deals/{id}/offers")
    suspend fun getDealOffers(@Path("id") id: String): List<OfferDto>

    @GET("api/deals/{id}/orders")
    suspend fun getDealOrders(@Path("id") id: String): List<OrderDto>

    /** Zamówienie z wygranej oferty (FR-14). Treść pozycji przepisuje serwer. */
    @POST("api/deals/{id}/orders")
    suspend fun createDealOrder(
        @Path("id") id: String,
        @Body request: OrderCreateRequest,
    ): OrderDto

    /**
     * Ptaszek „zamówione" / „odebrane" przy pozycji. Odpowiedzią jest CAŁE
     * zamówienie z przeliczonym statusem nagłówka, nie sama pozycja.
     */
    @PATCH("api/orders/{id}/items/{itemId}")
    suspend fun updateOrderItem(
        @Path("id") orderId: String,
        @Path("itemId") itemId: String,
        @Body request: OrderItemPatchRequest,
    ): OrderDto

    // ── Artykuł wiedzy per instalacja (zakładka „LEAD") ────────────────────────
    // Odczyt: zalogowany. Generowanie: `deal.manage`, a dodatkowo bramka etapu
    // i danych budynku — niespełniona wraca jako 422 z wyjaśnieniem po polsku.

    @GET("api/deals/{dealId}/knowledge-articles")
    suspend fun getKnowledgeArticles(@Path("dealId") dealId: String): List<KnowledgeArticleDto>

    @GET("api/deals/{dealId}/knowledge-articles/gate")
    suspend fun getKnowledgeArticleGate(@Path("dealId") dealId: String): ArticleGateDto

    @POST("api/deals/{dealId}/knowledge-articles/generate")
    suspend fun generateKnowledgeArticle(
        @Path("dealId") dealId: String,
        @Body request: GenerateArticleRequest,
    ): KnowledgeArticleDto

    // ── Komunikacja deala (zakładka „Komunikacja") ────────────────────────────
    // Odczyt wszystkich kanałów chodzi pod `crm.view` — kto widzi kartę, ten
    // widzi jej korespondencję. Wysyłka WhatsAppa wymaga `deal.manage`, a wpis
    // wewnętrzny i streszczenie rozmowy — nie: rozmowa zespołu o dealu i notatka
    // z telefonu to narzędzie każdego, kto przy dealu pracuje.

    /** Skrzynka WhatsApp deala — cały wątek, od najstarszej wiadomości. */
    @GET("api/deals/{id}/whatsapp")
    suspend fun getDealWhatsapp(@Path("id") id: String): List<WhatsappMessageDto>

    /**
     * Wiadomość wychodząca na wątku WhatsApp deala. Poza oknem 24h od ostatniej
     * wiadomości klienta API odrzuca treść free-form (422) — to reguła WhatsApp
     * Business, nie nasza walidacja.
     */
    @POST("api/deals/{id}/whatsapp")
    suspend fun sendDealWhatsapp(
        @Path("id") id: String,
        @Body request: SendWhatsappRequest,
    ): ResponseBody

    /** Wewnętrzny wątek zespołu o dealu (Komunikator zawężony do karty). */
    @GET("api/discussions/deal/{dealId}")
    suspend fun getDealDiscussion(@Path("dealId") dealId: String): DealDiscussionDto

    @POST("api/discussions/deal/{dealId}/read")
    suspend fun markDealDiscussionRead(@Path("dealId") dealId: String)

    @POST("api/discussions/deal/{dealId}/comments")
    suspend fun addDealDiscussionComment(
        @Path("dealId") dealId: String,
        @Body request: AddCommentRequest,
    ): DiscussionCommentDto

    // ── Leadownia (zakładka „LEAD" karty deala) ───────────────────────────────
    // Zgłoszenie z publicznej leadowni cennikinstalacji.pl. Deal spoza leadowni
    // nie ma rekordu — API odpowiada wtedy 200 z PUSTYM ciałem, którego konwerter
    // JSON nie umie zamienić na obiekt. Dlatego oba endpointy zwracają surowe
    // `ResponseBody`, a parsowanie (i decyzję „puste = brak zgłoszenia") robi
    // `LeadIntakeRepositoryImpl`. Odczyt wymaga `crm.view`, zapis `deal.manage`.

    @GET("api/intake/deal/{dealId}/lead")
    suspend fun getLeadIntake(@Path("dealId") dealId: String): ResponseBody

    @PATCH("api/intake/deal/{dealId}/lead/note")
    suspend fun updateLeadNote(
        @Path("dealId") dealId: String,
        @Body body: JsonObject,
    ): ResponseBody

    /**
     * Ręczna korekta danych budynku ze zgłoszenia — odpowiednik ikonografiki
     * „Zmień dane budynku" w panelu. Zwraca zapisany komplet.
     */
    @PATCH("api/intake/deal/{dealId}/lead/building")
    suspend fun updateLeadBuilding(
        @Path("dealId") dealId: String,
        @Body body: JsonObject,
    ): ResponseBody

    // ── Kreator LEAD (kafelek pulpitu) ────────────────────────────────────────
    // Wejście z sesją i `deal.manage` — publiczny `POST /api/intake/lead` chroni
    // klucz leadowni. Zakłada klienta, deal na etapie LEAD i zgłoszenie.

    @POST("api/intake/app/lead")
    suspend fun submitAppLead(@Body body: AppLeadRequestDto): AppLeadResponseDto

    /** Wydarzenia do wyboru przy kanale „Targi". */
    @GET("api/intake/app/events")
    suspend fun getLeadEvents(): List<LeadEventDto>

    // ── Dane pochodne lejka (do kartoteki) ─────────────────────────────────────

    /** Instalacje bieżące per deal: dealId → lista id kategorii głównych. */
    @GET("api/deals/installations/current")
    suspend fun getCurrentInstallations(): Map<String, List<String>>

    /** Wszystkie kontakty towarzyszące w organizacji (deale wspólne). */
    @GET("api/deals/contacts")
    suspend fun getDealContacts(): List<DealContactLinkDto>

    /** Wartości (brutto) deali: dealId → kwota. */
    @GET("api/offers/deal-values")
    suspend fun getDealValues(): Map<String, Double>

    /** Katalog technologii — kategorie główne dają nazwy instalacji. */
    @GET("api/categories")
    suspend fun getCategories(): List<CategoryDto>

    // ── Cennik zakładki „Oferta" ──────────────────────────────────────────────
    // Kwoty oferty składamy na telefonie z tych samych trzech źródeł, co panel:
    // kartoteki Magazynu (`getProducts`), ustawień firmowych i zestawów Warunków
    // finansowych. Rachunek jest w `domain/ufh` — tu idą surowe dane.

    /**
     * Ustawienie firmowe: producent szafek (`ufh.cabinetBrand`), materiały
     * domyślne technologii (`tech.defaults.underfloor`) i narzut węzła
     * (`price.markup.<categoryId>`). Odczyt ma każda zalogowana osoba; nieznany
     * klucz API odrzuca (400), więc trzymamy się whitelisty panelu.
     */
    @GET("api/organization/settings/{key}")
    suspend fun getOrgSetting(@Path("key") key: String): OrgSettingDto

    /**
     * Zestawy Warunków finansowych — cennik montażowy („Montaż", „Biuro")
     * i kwotowy („Koszty z ręki"). Wymaga `financial.terms.view`; odmowa znaczy
     * ofertę bez kwot, a nie brak zakładki.
     */
    @GET("api/financial-terms/schemes")
    suspend fun getFinancialSchemes(): List<FinancialSchemeDto>

    // ── Rozliczenia deala (zakładka „Rozliczenie") ────────────────────────────
    // Odczyt migawek jest tak samo szeroki jak odczyt zestawów
    // (`financial.terms.view`); zatwierdzanie i cofanie wymaga
    // `financial.terms.manage` — odmowa (403) to nie brak sieci, więc leci dalej.

    @GET("api/financial-terms/settlements/{dealId}")
    suspend fun getDealSettlements(@Path("dealId") dealId: String): List<DealSettlementDto>

    /**
     * Zatwierdzenie zamraża wynik policzony przez telefon. Ciało jako
     * `JsonObject`, bo `breakdown` to migawka rozbicia o kształcie ustalanym
     * przez wzór punktowy, a nie stała struktura DTO.
     */
    @PUT("api/financial-terms/settlements/{dealId}/{categoryId}")
    suspend fun approveDealSettlement(
        @Path("dealId") dealId: String,
        @Path("categoryId") categoryId: String,
        @Body body: JsonObject,
    ): DealSettlementDto

    @DELETE("api/financial-terms/settlements/{dealId}/{categoryId}")
    suspend fun revokeDealSettlement(
        @Path("dealId") dealId: String,
        @Path("categoryId") categoryId: String,
    )

    // ── Faktury deala (zakładka „Faktura") ────────────────────────────────────
    // Dwa odczyty, dwa uprawnienia: montaże chodzą pod `installation.view`,
    // faktury pod `ksef.view` (księgowość). 403 na fakturach NIE jest błędem
    // zakładki — znaczy tylko tyle, że ta sesja widzi kwoty z umowy, ale nie
    // wystawione dokumenty.

    /** Faktury sprzedażowe wystawione klientowi tego deala (KSeF). */
    @GET("api/ksef/deals/{dealId}/invoices")
    suspend fun getDealInvoices(@Path("dealId") dealId: String): DealInvoicesDto

    /** Montaże deala — ta sama lista, którą panel rysuje na tej zakładce. */
    @GET("api/installations")
    suspend fun getInstallations(@Query("dealId") dealId: String): List<InstallationDto>

    // ── Montaż (zakładka „Montaż" karty deala) ────────────────────────────────
    // Odczyt chodzi na `installation.view`, planowanie i obsada na
    // `installation.assign`. WYDANIE MATERIAŁU jest wyjątkiem: prawo otwiera
    // `installation.view`, ale API dopuszcza tylko obsadę TEGO montażu albo
    // koordynatora — monter wyda materiał wyłącznie na swoją robotę. Telefon
    // tego nie odgaduje, pokazuje odmowę serwera.

    /** Ta sama lista co wyżej, ale w pełnym kształcie karty montażu. */
    @GET("api/installations")
    suspend fun getMontaze(@Query("dealId") dealId: String): List<MontazDto>

    @POST("api/installations")
    suspend fun createMontaz(@Body request: MontazCreateRequest): MontazDto

    /**
     * Ciało jako `JsonObject`, a nie DTO: API rozróżnia BRAK pola od jawnego
     * `null`, a karta musi umieć jedno i drugie — odpięcie ekipy to `crewId:
     * null`, a nie „nie zmieniaj". Ten sam wybór, co przy edycji klienta.
     */
    @PATCH("api/installations/{id}")
    suspend fun updateMontaz(
        @Path("id") id: String,
        @Body body: JsonObject,
    ): MontazDto

    /** Ekipy do obsady — lista z modułu Zespół, tylko odczyt. */
    @GET("api/installations/crews")
    suspend fun getMontazCrews(): List<MontazCrewDto>

    /** Co magazyn trzyma odłożone pod deal tego montażu (lista wyjazdowa). */
    @GET("api/installations/{id}/deal-materials")
    suspend fun getMontazMaterials(@Path("id") id: String): List<MontazMaterialDto>

    @POST("api/installations/{id}/deal-materials/issue")
    suspend fun issueMontazMaterials(
        @Path("id") id: String,
        @Body request: MontazIssueRequest,
    ): MontazIssueResponse

    @GET("api/installations/{id}/photos")
    suspend fun getMontazPhotos(@Path("id") id: String): List<MontazPhotoDto>

    /** Treść zdjęcia powykonawczego — pobieramy do pamięci podręcznej telefonu. */
    @GET("api/installations/{id}/photos/{photoId}")
    suspend fun downloadMontazPhoto(
        @Path("id") id: String,
        @Path("photoId") photoId: String,
    ): ResponseBody

    @Multipart
    @POST("api/installations/{id}/photos")
    suspend fun uploadMontazPhoto(
        @Path("id") id: String,
        @Part file: MultipartBody.Part,
    ): MontazPhotoDto

    // ── Moduł Montaż (kafelek „Montaże") ──────────────────────────────────────
    // Trzy trasy dla montażysty, wszystkie pod `installation.view` z zawężeniem
    // do OBSADY montażu po stronie API. Teczkę składa serwer, bo rola `montaz`
    // nie widzi ani kartoteki (`crm.view`), ani katalogu (`catalog.view`) —
    // patrz `MontazJobDto`.

    /** Moje montaże; `scope=crew` pokazuje wyjazdy całej firmy (zmiennik). */
    @GET("api/installations/my")
    suspend fun getMyJobs(
        @Query("scope") scope: String? = null,
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
    ): List<JobRowDto>

    /** Teczka wyjazdu — klient, zakres z umowy, sprzęt, pytania protokołu. */
    @GET("api/installations/{id}/job")
    suspend fun getJob(@Path("id") id: String): JobPacketDto

    /** Start i koniec roboty (maszyna statusów po stronie API). */
    @POST("api/installations/{id}/status")
    suspend fun setJobStatus(
        @Path("id") id: String,
        @Body request: JobStatusRequest,
    ): MontazDto

    /**
     * Protokół odbioru. Odpowiedź bywa PUSTA (montaż bez protokołu), więc
     * `Response`, a nie samo DTO: puste ciało wywróciłoby deserializację,
     * a „jeszcze nie sporządzony" to normalny stan, nie awaria.
     */
    @GET("api/installations/{id}/protocol")
    suspend fun getProtocol(@Path("id") id: String): Response<ProtocolDto>

    @PUT("api/installations/{id}/protocol")
    suspend fun saveProtocol(
        @Path("id") id: String,
        @Body request: ProtocolSaveRequest,
    ): ProtocolDto

    // ── Odprawa montażu (moduł Odprawy) ───────────────────────────────────────
    // Publikacja wymaga `briefing.publish` (koordynator), więc monter dostanie
    // 403 — to nie awaria zakładki, tylko podział ról, i karta mówi o tym wprost.

    @POST("api/briefing")
    suspend fun publishBriefing(@Body request: BriefingCreateRequest): BriefingCreatedDto

    // ── SKRZYNKA odprawy (moduł „Odprawa" na pulpicie) ──
    //
    // Te trzy trasy chodzą pod `briefing.view`, które ma każdy: komunikat
    // firmowy jest po to, żeby dotarł. Publikacja (wyżej) zostaje pod
    // `briefing.publish`, czyli u koordynatora.

    @GET("api/briefing/inbox")
    suspend fun getBriefingInbox(): List<BriefingInboxDto>

    @GET("api/briefing/unread-count")
    suspend fun getBriefingUnreadCount(): BriefingUnreadDto

    /** Odhaczenie odbioru — serwer oddaje 204, więc bez ciała odpowiedzi. */
    @POST("api/briefing/{id}/ack")
    suspend fun ackBriefing(@Path("id") id: String)

    /** Potwierdzenia odbioru odprawy; widzi je wyłącznie publikujący. */
    @GET("api/briefing/sent/{id}/receipts")
    suspend fun getBriefingReceipts(@Path("id") id: String): List<BriefingReceiptDto>
    // ── Call logs ─────────────────────────────────────────────────────────────

    @POST("api/call-logs")
    suspend fun createCallLogs(@Body request: List<CreateCallLogRequest>): List<CallLogResponseDto>

    @GET("api/call-logs")
    suspend fun getCallLogs(
        @Query("since") since: String? = null,
        @Query("limit") limit: Int? = null,
    ): List<CallLogResponseDto>

    /** Stan nagrywania na telefonie służbowym; z prywatnego serwer odpowiada 403. */
    @PUT("api/phone-status")
    suspend fun reportPhoneStatus(@Body request: PhoneStatusRequest): Response<Unit>

    // ── Voice reports ───────────────────────────────────────────────────────────

    @GET("api/voice-reports")
    suspend fun getVoiceReports(
        @Query("since") since: String? = null,
        @Query("limit") limit: Int? = null,
    ): List<VoiceReportResponseDto>

    /**
     * Streszczenia rozmów przypięte do JEDNEGO deala (zakładka „Komunikacja").
     * Trasa jest ta sama, ale odpytujemy ją inaczej niż moduł notatek, więc
     * dostaje własną sygnaturę — inaczej wywołujący musiałby przekazywać `null`
     * za każdy niepotrzebny filtr.
     */
    @GET("api/voice-reports")
    suspend fun getDealVoiceReports(
        @Query("dealId") dealId: String,
        @Query("limit") limit: Int? = null,
    ): List<VoiceReportResponseDto>

    @POST("api/voice-reports")
    suspend fun createVoiceReport(@Body request: CreateVoiceReportRequest): VoiceReportResponseDto

    /**
     * Ręczne streszczenie rozmowy, której telefon nie zarejestrował. Otwarte dla
     * każdego zalogowanego (board360 nadpisuje tu `telephony.use`) — kanał
     * Telefon jest narzędziem handlowca, nie tylko serwisanta.
     */
    @POST("api/voice-reports/manual")
    suspend fun createManualVoiceReport(
        @Body request: CreateManualVoiceReportRequest,
    ): VoiceReportResponseDto

    @Multipart
    @POST("api/voice-reports/{id}/recording")
    suspend fun uploadRecording(
        @Path("id") id: String,
        @Part file: MultipartBody.Part,
    ): VoiceReportResponseDto

    // ── Devices ─────────────────────────────────────────────────────────────────

    @POST("api/devices")
    suspend fun upsertDevice(@Body request: UpsertDeviceRequest): DeviceResponseDto

    // ── Tasks ─────────────────────────────────────────────────────────────────────

    /**
     * Kto ma luki w danej domenie umiejętności (`domain=biz-audyt` dla audytu).
     * Bez uprawnienia do modułu Zespół — koordynator ma widzieć, kogo wysyła
     * mimo niedowiezionego wymogu, ale nie całą tabelę poziomów.
     */
    @GET("api/domain-skills/coverage")
    suspend fun getDomainSkillCoverage(
        @Query("domain") domain: String,
    ): SkillCoverageResponseDto

    @GET("api/tasks/members")
    suspend fun getTaskMembers(): List<TaskMemberDto>

    /**
     * Zdjęcie profilowe członka zespołu — to samo źródło, z którego korzysta
     * panel (`/api/users/:id/avatar`, kontroler `TeamAvatarController`).
     * Odczyt wymaga tylko zalogowania. Brak zdjęcia = 404, nie pusta odpowiedź.
     */
    @GET("api/users/{id}/avatar")
    @Streaming
    suspend fun getUserAvatar(@Path("id") id: String): ResponseBody

    /**
     * Zadania zespołu. Filtry wykonawcy i statusu robimy lokalnie na pobranej
     * liście (przełączanie chipów bez okrążenia po sieci), więc bez parametrów
     * — z serwera bierzemy całość raz i trzymamy w cache Room.
     */
    @GET("api/tasks")
    suspend fun getTasks(
        @Query("status") status: String? = null,
        @Query("assignee") assignee: String? = null,
    ): List<TaskResponseDto>

    @POST("api/tasks")
    suspend fun createTask(@Body request: CreateTaskRequest): TaskResponseDto

    /**
     * Jedno zadanie po id — karta otwiera się także z powiadomienia i z
     * odnośnika w dyskusji, więc nie da się jej złożyć z pozycji listy.
     */
    @GET("api/tasks/{id}")
    suspend fun getTask(@Path("id") id: String): TaskResponseDto

    /**
     * Zmiana pól zadania. Ciało jako `JsonObject` (`buildTaskPatch`), bo API
     * rozróżnia brak pola od jawnego `null`.
     */
    @PATCH("api/tasks/{id}")
    suspend fun updateTask(
        @Path("id") id: String,
        @Body patch: JsonObject,
    ): TaskResponseDto

    /** Usunięcie zadania (menu karty). Odpowiedź bez ciała — 204. */
    @DELETE("api/tasks/{id}")
    suspend fun deleteTask(@Path("id") id: String)

    /** Zadania jednego deala — zakładka „Zadania" karty klienta (wchodzi w E2). */
    @GET("api/deals/{id}/tasks")
    suspend fun getDealTasks(@Path("id") dealId: String): List<TaskResponseDto>

    /** Zadanie pod dealem — tak wiąże się zadanie z klientem (Task nie ma `clientId`). */
    @POST("api/deals/{id}/tasks")
    suspend fun createDealTask(
        @Path("id") dealId: String,
        @Body request: CreateTaskRequest,
    ): TaskResponseDto

    /**
     * Preferencja UI zalogowanego. Zakładka „Zadania" karty deala czyta stąd
     * ręczną kolejność zadań (`tasks.order`) — tę samą, którą układa się myszą
     * w panelu. Klucze są po stronie API na zamkniętej liście, więc nieznany
     * wraca kodem 400, a nie pustą wartością.
     */
    @GET("api/me/preferences/{key}")
    suspend fun getPreference(@Path("key") key: String): PreferenceDto

    @PUT("api/me/preferences/{key}")
    suspend fun putPreference(
        @Path("key") key: String,
        @Body request: PreferenceSetRequest,
    ): PreferenceDto

    /** Zadanie w projekcie. Wymaga uprawnienia `projects.manage`. */
    @POST("api/projects/{id}/tasks")
    suspend fun createProjectTask(
        @Path("id") projectId: String,
        @Body request: CreateTaskRequest,
    ): TaskResponseDto

    /**
     * Lista projektów. Domyślnie aktywne bez szablonów — tyle wystarczy krokowi
     * „kogo dotyczy" w kreatorze zadania. Moduł Projekty woła ją z `status = null`,
     * żeby dostać także pomysły z Poczekalni i projekty przed decyzją.
     */
    @GET("api/projects")
    suspend fun getProjects(
        @Query("status") status: String? = "active",
        @Query("templates") templates: String = "0",
    ): List<ProjectDto>

    // ── Komentarze zadania i Komunikator wewnętrzny ───────────────────────────
    // Wywołanie kogoś przez @ w komentarzu wciąga zadanie do jego skrzynki, a
    // odpowiedź ze skrzynki wraca jako komentarz pod zadaniem — to jeden wątek,
    // nie dwa (ustalenia 2026-09-01, `docs/tasks/wywolanie-w-komentarzu.md`).

    @GET("api/tasks/{id}/comments")
    suspend fun getTaskComments(@Path("id") taskId: String): List<TaskCommentDto>

    @POST("api/tasks/{id}/comments")
    suspend fun addTaskComment(
        @Path("id") taskId: String,
        @Body request: AddCommentRequest,
    ): TaskCommentDto

    // ── Załączniki karty zadania ──────────────────────────────────────────────

    @GET("api/tasks/{id}/attachments")
    suspend fun getTaskAttachments(@Path("id") taskId: String): List<TaskAttachmentDto>

    /** Wgranie pliku (pole `file`). Limit po stronie board360: 25 MB. */
    @Multipart
    @POST("api/tasks/{id}/attachments")
    suspend fun uploadTaskAttachment(
        @Path("id") taskId: String,
        @Part file: MultipartBody.Part,
    ): TaskAttachmentDto

    /**
     * Treść pliku. `@Streaming`, bo załącznikiem bywa zdjęcie z montażu —
     * nie ma powodu trzymać go w pamięci w całości.
     */
    @Streaming
    @GET("api/task-attachments/{id}")
    suspend fun downloadTaskAttachment(@Path("id") id: String): ResponseBody

    @DELETE("api/task-attachments/{id}")
    suspend fun deleteTaskAttachment(@Path("id") id: String)

    // ── Serwis i przeglądy (moduł Mapa: widoki „Serwisy" i „Przeglądy") ──────────

    /**
     * Zlecenia serwisowe. Bez filtrów — mapa i tak potrzebuje kompletu, żeby
     * policzyć chipy statusów, a filtrowanie robimy lokalnie na cache.
     */
    @GET("api/service-jobs")
    suspend fun getServiceJobs(): List<ServiceJobResponseDto>

    /** Pojedyncze zlecenie — wejście w kartę z powiadomienia o SLA. */
    @GET("api/service-jobs/{id}")
    suspend fun getServiceJob(@Path("id") id: String): ServiceJobResponseDto

    /** Nowe zgłoszenie / przegląd. Wymaga `service.manage`. */
    @POST("api/service-jobs")
    suspend fun createServiceJob(@Body body: ServiceJobCreateDto): ServiceJobResponseDto

    /**
     * Zmiana zlecenia. Ciało budujemy jako `JsonObject` (`buildServiceJobPatch`)
     * — API rozróżnia brak pola od jawnego `null` (np. zdjęcie serwisanta).
     */
    @PATCH("api/service-jobs/{id}")
    suspend fun updateServiceJob(
        @Path("id") id: String,
        @Body patch: JsonObject,
    ): ServiceJobResponseDto

    /** Serwisanci — przypisanie zlecenia i filtr osoby. */
    @GET("api/technicians")
    suspend fun getTechnicians(): List<TechnicianDto>

    /** Karty przeglądów gwarancyjnych (Panasonic). */
    @GET("api/warranty-cards")
    suspend fun getWarrantyCards(): List<WarrantyCardDto>

    /** Nowa karta gwarancyjna. */
    @POST("api/warranty-cards")
    suspend fun createWarrantyCard(@Body body: WarrantyCardCreateDto): WarrantyCardDto

    /** Zmiana pól karty (producent, status, notatka, numery seryjne). */
    @PATCH("api/warranty-cards/{id}")
    suspend fun updateWarrantyCard(
        @Path("id") id: String,
        @Body patch: JsonObject,
    ): WarrantyCardDto

    /**
     * Zapis pozycji harmonogramu (rok 1..5) — trasa jest upsertem po `ordinal`,
     * więc odpowiada całą kartą z przeliczonymi licznikami.
     */
    @PUT("api/warranty-cards/{id}/inspections")
    suspend fun upsertWarrantyInspection(
        @Path("id") id: String,
        @Body body: JsonObject,
    ): WarrantyCardDto

    /**
     * Współrzędne kart ze snapshotu geokodera. Osobna trasa, bo karta trzyma
     * adres jako wolny tekst — snapshot jest wspólny z panelem.
     */
    @GET("api/warranty-cards/geo")
    suspend fun getWarrantyCardsGeo(): List<WarrantyGeoDto>

    /** Podpowiedzi miejscowości do filtra „lokalizacja" na mapie. */
    @GET("api/geo/suggest")
    suspend fun suggestPlaces(@Query("q") query: String): List<PlaceSuggestionDto>

    // ── Flota (lokalizatory GPS) ──────────────────────────────────────────────
    // Oba wywołania chroni `fleet.view`, uprawnienie osobne od mapy zleceń — kto
    // go nie ma, dostaje 403 i widzi po prostu pustą zakładkę „Flota".

    /** Ostatnie znane pozycje pojazdów — warstwa „Flota" na Mapie. */
    @GET("api/fleet/positions")
    suspend fun getFleetPositions(): List<FleetPositionDto>

    /** Rejestr aut z Zasobów — po to, by wypisać te, których na mapie nie ma. */
    @GET("api/assets")
    suspend fun getVehicles(@Query("type") type: String = "vehicle"): List<FleetVehicleDto>

    /**
     * Historia trasy jednego auta: ślad, kursy, postoje, przekroczenia i
     * gwałtowna jazda w JEDNYM wywołaniu. Okno podajemy zawsze jawnie —
     * domyślna doba serwera znaczyłaby co innego przy każdym otwarciu ekranu.
     */
    @GET("api/fleet/assets/{id}/route")
    suspend fun getRouteHistory(
        @Path("id") assetId: String,
        @Query("from") from: String,
        @Query("to") to: String,
    ): RouteHistoryDto

    /** Postoje > 10 min ze zgaszonym silnikiem, z adresem i punktem z systemu w 250 m. */
    @GET("api/fleet/assets/{id}/stops")
    suspend fun getLongStops(
        @Path("id") assetId: String,
        @Query("from") from: String,
        @Query("to") to: String,
    ): com.ekotak.teamtalk.data.remote.dto.LongStopsResponseDto

    /** Kondycja lokalizatorów całej floty — jeden wiersz na auto. */
    @GET("api/fleet/health")
    suspend fun getTrackerHealth(): List<TrackerHealthDto>

    /** Polisy auta (odczyt, `fleet.view`) — karta „Ubezpieczenie" przy historii trasy. */
    @GET("api/assets/{id}/insurance")
    suspend fun getInsurancePolicies(@Path("id") assetId: String): List<InsurancePolicyDto>

    // Karta auta (flota-karta-auta.md, E5) — wyłącznie online, jak historia trasy.
    @GET("api/assets/{id}/tasks")
    suspend fun getVehicleTasks(@Path("id") assetId: String): VehicleTasksDto

    @GET("api/assets/{id}/files")
    suspend fun getVehicleFiles(@Path("id") assetId: String): List<VehicleFileDto>

    /** Zdjęcie dokumentu z aparatu albo PDF — wystarcza `fleet.view` (kierowca, D14). */
    @Multipart
    @POST("api/assets/{id}/files")
    suspend fun uploadVehicleFile(
        @Path("id") assetId: String,
        @Part file: MultipartBody.Part,
        @Part("category") category: okhttp3.RequestBody,
    ): VehicleFileDto

    /** Treść pliku auta albo skanu polisy — `path` to `downloadPath` z listy, bez `/api`. */
    @Streaming
    @GET
    suspend fun downloadVehicleFile(@Url url: String): ResponseBody

    @GET("api/assets/{id}/history")
    suspend fun getVehicleHistory(@Path("id") assetId: String): List<VehicleHistoryItemDto>

    @GET("api/assets/{id}/rules")
    suspend fun getVehicleRules(@Path("id") assetId: String): List<VehicleRuleDto>

    // ── Kalendarz ─────────────────────────────────────────────────────────────
    // Odczyt i zapis pod jednym uprawnieniem `calendar.view` — o tym, czy wolno
    // pisać, decyduje poziom dostępu do KALENDARZA (`effectiveLevel`), a nie rola.
    // Serie rozwija serwer: lista zwraca gotowe wystąpienia z `recurrenceGroupId`.

    @GET("api/calendars")
    suspend fun getCalendars(): List<CalendarDto>

    @POST("api/calendars")
    suspend fun createCalendar(@Body body: CalendarCreateDto): CalendarDto

    /** Nazwa, kolor, opis. Ciało jako `JsonObject` — API rozróżnia brak pola od `null`. */
    @PATCH("api/calendars/{id}")
    suspend fun updateCalendar(
        @Path("id") id: String,
        @Body patch: JsonObject,
    ): CalendarDto

    /** 204 — bez ciała odpowiedzi. */
    @POST("api/calendars/{id}/archive")
    suspend fun archiveCalendar(@Path("id") id: String)

    @POST("api/calendars/{id}/restore")
    suspend fun restoreCalendar(@Path("id") id: String)

    /**
     * Wydarzenia zakresu. Filtry (warstwy, osoba) robimy lokalnie na cache —
     * z serwera bierzemy komplet zakresu raz, żeby przełączanie warstw
     * nie kosztowało okrążenia po sieci.
     */
    @GET("api/calendar/events")
    suspend fun getCalendarEvents(
        @Query("from") from: String,
        @Query("to") to: String,
        @Query("assignee") assignee: String? = null,
        @Query("calendarIds") calendarIds: String? = null,
    ): List<CalendarEventDto>

    /** `allowConflict=true` wymusza zapis mimo zajętego zasobu (odpowiedź 409). */
    @POST("api/calendar/events")
    suspend fun createCalendarEvent(
        @Body body: CalendarEventCreateDto,
        @Query("allowConflict") allowConflict: String? = null,
    ): CalendarEventDto

    @PATCH("api/calendar/events/{id}")
    suspend fun updateCalendarEvent(
        @Path("id") id: String,
        @Body patch: JsonObject,
        @Query("scope") scope: String = "this",
        @Query("allowConflict") allowConflict: String? = null,
    ): CalendarEventDto

    /** 204 — bez ciała odpowiedzi. */
    @DELETE("api/calendar/events/{id}")
    suspend fun deleteCalendarEvent(
        @Path("id") id: String,
        @Query("scope") scope: String = "this",
    )

    /** Odpowiedź uczestnika. 204 — stan wydarzenia dokładamy w cache sami. */
    @POST("api/calendar/events/{id}/rsvp")
    suspend fun setCalendarRsvp(
        @Path("id") id: String,
        @Body body: RsvpRequest,
    )

    /** Zajętość osób (bez treści wydarzeń) — ekran „Znajdź termin". */
    @GET("api/calendar/events/freebusy")
    suspend fun getFreeBusy(
        @Query("userIds") userIds: String,
        @Query("from") from: String,
        @Query("to") to: String,
    ): List<FreeBusyUserDto>

    /** Czy mogę zaplanować MIMO prywatnej zajętości (`calendar.override_busy`). */
    @GET("api/calendar/private-link")
    suspend fun getPrivateLinkState(): PrivateLinkStateDto

    /**
     * Szare pola „Zajęte" z PRYWATNYCH kalendarzy zespołu (podpięty adres iCal).
     * Z serwera przychodzi wyłącznie osoba i przedział czasu — żadnych tytułów
     * ani opisów, bo board360 w ogóle ich nie zapisuje. Podpina się w panelu;
     * telefon tylko pokazuje zajętość i respektuje jej blokadę (409).
     */
    @GET("api/calendar/events/private-busy")
    suspend fun getPrivateBusy(
        @Query("from") from: String,
        @Query("to") to: String,
    ): List<PrivateBusyDto>

    /** Nakładki operacyjne: montaże, serwis, flota, urlopy… Tylko do podglądu. */
    @GET("api/calendar/events/overlays")
    suspend fun getCalendarOverlays(
        @Query("from") from: String,
        @Query("to") to: String,
    ): List<CalendarOverlayDto>

    // ── Email (hub Komunikacja → poczta) ──────────────────────────────────────
    // Odczyt chodzi pod `crm.view`, wysyłka i zmiany pod `deal.manage` — tak
    // samo jak w panelu. To, co widać w skrzynce, NIE zależy jednak od tych
    // uprawnień, tylko od pary (skrzynka, widok):
    //
    //  • `accountId` wybiera skrzynkę z `GET /api/email/accounts`; brak =
    //    pierwsza z listy, czyli firmowa,
    //  • `scope` to widok skrzynki firmowej: `mine` (wycinek opiekuna —
    //    domyślny dla KAŻDEGO) albo `all` (cała skrzynka). `all` bez
    //    uprawnienia `email.view_all` kończy się kodem 403, więc telefon
    //    pokazuje przełącznik dopiero przy `canViewAll = true`.
    //
    // Wątek spoza wycinka oddaje 404, a nie 403 — sama odpowiedź nie ma
    // zdradzać, że w cudzej skrzynce leży wątek o tym identyfikatorze.

    @GET("api/email/accounts")
    suspend fun getEmailAccounts(): List<EmailAccountDto>

    @GET("api/email/folders")
    suspend fun getEmailFolders(
        @Query("accountId") accountId: String? = null,
        @Query("scope") scope: String? = null,
    ): List<EmailFolderCountDto>

    @GET("api/email/labels")
    suspend fun getEmailLabels(): List<EmailLabelDto>

    @GET("api/email/threads")
    suspend fun getEmailThreads(
        @Query("accountId") accountId: String? = null,
        @Query("scope") scope: String? = null,
        @Query("folder") folder: String? = null,
        @Query("q") q: String? = null,
    ): List<EmailThreadDto>

    /** Korespondencja jednego deala — ze wszystkich folderów i obu skrzynek. */
    @GET("api/email/threads")
    suspend fun getEmailThreadsForDeal(@Query("dealId") dealId: String): List<EmailThreadDto>

    /** Otwarcie wątku oznacza go na serwerze jako przeczytany. */
    @GET("api/email/threads/{id}")
    suspend fun getEmailThread(@Path("id") id: String): EmailThreadDetailDto

    /**
     * Zmiana wątku: gwiazdka, przeczytane, folder, etykiety, dowiązanie do
     * deala. Ciało jako `JsonObject` (`buildEmailThreadPatch`) — `dealId: null`
     * ODPINA wątek od karty, a data class z `explicitNulls = false` nie umie
     * takiego nulla wysłać.
     */
    @PATCH("api/email/threads/{id}")
    suspend fun patchEmailThread(
        @Path("id") id: String,
        @Body body: JsonObject,
    )

    /** Do kosza, a gdy wątek już w koszu — trwale. */
    @DELETE("api/email/threads/{id}")
    suspend fun deleteEmailThread(@Path("id") id: String)

    @POST("api/email/messages")
    suspend fun sendEmail(@Body body: EmailSendDto): EmailMessageDto

    @POST("api/email/drafts")
    suspend fun saveEmailDraft(@Body body: EmailSendDto): EmailMessageDto

    @Multipart
    @POST("api/email/messages/{id}/attachments")
    suspend fun uploadEmailAttachment(
        @Path("id") messageId: String,
        @Part file: MultipartBody.Part,
    ): EmailAttachmentDto

    @GET("api/email/attachments/{id}")
    suspend fun downloadEmailAttachment(@Path("id") id: String): ResponseBody

    @GET("api/email/deal-options")
    suspend fun getEmailDealOptions(@Query("q") q: String? = null): List<EmailDealOptionDto>

    // ── Urlop (moduł HR → zakładka „Urlop") ───────────────────────────────────
    // Własny urlop chodzi pod `hr.view` — ma je każdy pracownik. Kartoteki
    // kadrowe siedzą za `hr.manage` i telefon ich NIE dotyka (ustalenie
    // 2026-09-06): stąd brak `PATCH /hr/employees/{id}` w tym interfejsie.
    //
    // Dwie odpowiedzi błędu, które ekran obsługuje po swojemu:
    //  • 409 — okres nachodzi na inny wniosek tej samej osoby,
    //  • 422 — rodzaj urlopu niedostępny przy tej umowie (poza umową o pracę
    //    zostaje sam „bezpłatny").

    @GET("api/hr/me")
    suspend fun getHrDashboard(): HrDashboardDto

    @POST("api/hr/leave")
    suspend fun createLeaveRequest(@Body body: LeaveCreateDto): LeaveRequestDto

    /** Edycja własnego wniosku — cofa go do akceptacji. Ciało jak przy tworzeniu. */
    @PATCH("api/hr/leave/{id}")
    suspend fun updateLeaveRequest(
        @Path("id") id: String,
        @Body body: LeaveCreateDto,
    ): LeaveRequestDto

    @POST("api/hr/leave/{id}/cancel")
    suspend fun cancelLeaveRequest(@Path("id") id: String): LeaveRequestDto

    /**
     * Skrzynka zwierzchnika. Trasa dopisana do board360 pod `hr.view`, bo
     * `GET /hr/overview` wymaga `hr.manage`, którego koordynator — zwierzchnik
     * montażu i serwisu — nie ma. Zwraca WYŁĄCZNIE wnioski podwładnych
     * pytającego oraz te, w których zastępuje nieobecnego zwierzchnika.
     */
    @GET("api/hr/leave/inbox")
    suspend fun getLeaveInbox(): LeaveInboxDto

    @POST("api/hr/leave/{id}/decision")
    suspend fun decideLeaveRequest(
        @Path("id") id: String,
        @Body body: LeaveDecisionDto,
    ): LeaveRequestDto

    /**
     * Nieobecności zespołu — tło kalendarza urlopowego i oś czasu. Druga trasa
     * dopisana do board360: sam fakt nieobecności (osoba, zakres, status), bez
     * rodzaju urlopu i powodu, więc może chodzić pod `hr.view`. Przez
     * `hr/overview` podać się tego nie da — tam idą pełne dane kadrowe.
     */
    @GET("api/hr/absences")
    suspend fun getLeaveAbsences(
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
    ): List<LeaveAbsenceDto>

    /** Liczniki i wnioski całego zespołu — tylko dla kadr (`hr.manage`). */
    @GET("api/hr/overview")
    suspend fun getHrOverview(): HrOverviewDto

    /** Skrzynka: dyskusje, w których bierzemy udział (wywołani albo pisaliśmy). */
    @GET("api/discussions")
    suspend fun getDiscussions(): List<DiscussionSummaryDto>

    /** Sam licznik — tyle wystarczy plakietce i robotnikowi powiadomień. */
    @GET("api/discussions/unread-count")
    suspend fun getDiscussionsUnreadCount(): UnreadCountDto

    @GET("api/discussions/{taskId}")
    suspend fun getDiscussionThread(@Path("taskId") taskId: String): DiscussionThreadDto

    @POST("api/discussions/{taskId}/read")
    suspend fun markDiscussionRead(@Path("taskId") taskId: String)

    @POST("api/discussions/{taskId}/comments")
    suspend fun addDiscussionComment(
        @Path("taskId") taskId: String,
        @Body request: AddCommentRequest,
    ): DiscussionCommentDto

    // ── Magazyn (kafelek „Magazyn", etap E1 — odczyt) ────────────────────────────

    /**
     * Cała kartoteka magazynu. Trasa nie ma dziś ani filtrów, ani stronicowania,
     * ani znacznika zmiany — bierzemy komplet i trzymamy go w Room. Dopisanie
     * `?updatedSince=` po stronie board360 zamieni to na dociąganie różnicy
     * (patrz `design/mockups/modul-magazyn.html`, sekcja API).
     */
    @GET("api/products")
    suspend fun getProducts(): List<ProductDto>

    /**
     * Rezerwacje materiału pod klientów — z pokryciem policzonym przez API.
     * Bez `status` API oddaje SAME AKTYWNE; `status=all` dokłada historię
     * (wydane, zwolnione), której potrzebuje karta deala. `dealId` zawęża do
     * jednego deala — tak czyta tę listę zakładka „Zamówienie".
     */
    @GET("api/inventory/reservations")
    suspend fun getInventoryReservations(
        @Query("status") status: String? = null,
        @Query("dealId") dealId: String? = null,
    ): List<ReservationDto>

    /**
     * Zapotrzebowanie zakupowe. `status=open` = pozycje w obiegu
     * (`to_order` + `ordered`) — tyle wystarczy licznikom „w drodze"
     * i „do zamówienia" przy stanie pozycji; `all` = także propozycje
     * i pozycje przyjęte, po których karta deala poznaje, że brak jest już
     * załatwiony. `dealId` zawęża do zakupów pod jednego deala.
     */
    @GET("api/inventory/orders")
    suspend fun getInventoryOrders(
        @Query("status") status: String = "open",
        @Query("dealId") dealId: String? = null,
    ): List<PurchaseOrderItemDto>

    /**
     * Braki rezerwacji na listę zakupową magazynu — ta sama droga, co „ZAMÓW"
     * w Produktach panelu. Wymaga `inventory.manage`.
     */
    @POST("api/inventory/orders")
    suspend fun createPurchaseOrderItem(
        @Body request: PurchaseOrderCreateRequest,
    ): PurchaseOrderItemDto

    /** Korekta linii rezerwacji: „Wydane" / „Zwolnij" / „Przywróć". */
    @PATCH("api/inventory/reservations/{id}")
    suspend fun updateReservation(
        @Path("id") id: String,
        @Body request: ReservationPatchRequest,
    ): ReservationDto

    // ── Projekty (moduł „Projekt" board360) ─────────────────────────────────────

    /** Karta projektu jednym strzałem: kamienie, zadania i zespół. */
    @GET("api/projects/{id}")
    suspend fun getProject(@Path("id") id: String): ProjectDetailDto

    /**
     * Domknięcie zadania z podaniem czasu („ile zajęło?"). Pominięcie godzin jest
     * dozwolone — wtedy rozliczenie liczy zadanie po estymacie.
     */
    @POST("api/projects/tasks/{taskId}/close")
    suspend fun closeProjectTask(
        @Path("taskId") taskId: String,
        @Body body: TaskCloseDto,
    ): ProjectTaskDto

    /** Pomysł do Poczekalni — najkrótsza droga z telefonu do modułu. */
    @POST("api/projects")
    suspend fun createIdea(@Body body: IdeaCreateDto): ProjectDto

    /**
     * Projekty przypięte do deala — zakładka „Harmonogram" karty. Osobna trasa,
     * a nie filtr po `GET /api/projects`: board360 nie przyjmuje `dealId` jako
     * parametru listy, a archiwalne projekty deala mają tu wrócić razem z
     * aktywnymi (`ProjectsController.byDeal`).
     */
    @GET("api/projects/by-deal/{dealId}")
    suspend fun getDealProjects(@Path("dealId") dealId: String): List<ProjectDto>

    /** Nowy projekt pod dealem — odpowiednik „+ Projekt" z panelu. */
    @POST("api/projects")
    suspend fun createDealProject(@Body body: DealProjectCreateDto): ProjectDto

    // ── Szkolenie: test, nauka, ranking, przypisania ──
    // Trasy `my/*` ma każda rola (`training.view`). Pytania i kolejkę zgłoszeń
    // prowadzi technolog w panelu.

    @GET("api/learning/my/overview")
    suspend fun getLearningOverview(): LearningOverviewDto

    @GET("api/learning/my/study")
    suspend fun getLearningStudy(): LearningStudyDto

    @POST("api/learning/my/readings")
    suspend fun readLearning(@Body body: LearningReadRequest): LearningOkDto

    /** Ikony pod planszą Nauki: `saved`, `helped` albo `often`. */
    @POST("api/learning/my/items/{id}/marks")
    suspend fun markLearning(
        @Path("id") itemId: String,
        @Body body: Map<String, Boolean>,
    ): com.ekotak.teamtalk.data.remote.dto.LearningSocialDto

    @GET("api/learning/my/items/{id}/comments")
    suspend fun getLearningComments(@Path("id") itemId: String): com.ekotak.teamtalk.data.remote.dto.LearningCommentsDto

    /** Ponowienie z tym samym `id` nie dodaje komentarza drugi raz. */
    @Multipart
    @POST("api/learning/my/items/{id}/comments")
    suspend fun addLearningComment(
        @Path("id") itemId: String,
        @Part parts: List<MultipartBody.Part>,
    ): com.ekotak.teamtalk.data.remote.dto.LearningCommentsDto

    @DELETE("api/learning/my/comments/{id}")
    suspend fun removeLearningComment(@Path("id") id: String): com.ekotak.teamtalk.data.remote.dto.LearningCommentsDto

    @POST("api/learning/my/comments/{id}/close")
    suspend fun closeLearningComment(
        @Path("id") id: String,
        @Body body: Map<String, Boolean>,
    ): com.ekotak.teamtalk.data.remote.dto.LearningCommentsDto

    @Streaming
    @GET("api/learning/my/comment-photos/{name}")
    suspend fun downloadLearningCommentPhoto(@Path("name") name: String): ResponseBody

    @GET("api/learning/ranking")
    suspend fun getLearningRanking(@Query("nodeId") nodeId: String?): LearningRankingDto

    /** Ponowienie z tym samym `clientKey` oddaje pierwszą odpowiedź. */
    @POST("api/learning/my/tests/{id}/answers")
    suspend fun answerLearning(@Path("id") testId: String, @Body body: LearningAnswerRequest): LearningAnswerResultDto

    /** Zaczyna test działu albo wraca do przerwanego. */
    @POST("api/learning/my/tests")
    suspend fun startLearningTest(@Body body: LearningTestStartRequest): LearningIdDto

    /** Ukończone testy ze zbiorczym wynikiem. */
    @GET("api/learning/my/tests")
    suspend fun getLearningTests(): List<LearningFinishedTestDto>

    /** Bieżące pytanie albo wynik; odpowiedź idzie przez `answerLearning`. */
    @POST("api/learning/my/tests/{id}/next")
    suspend fun nextLearningTest(@Path("id") id: String, @Body body: LearningTestNextRequest): LearningTestStepDto

    /** Fragment dźwięku z testu; serwer sprawdza go i nie zapisuje. */
    @Multipart
    @POST("api/learning/my/tests/{id}/listen")
    suspend fun listenLearning(
        @Path("id") id: String,
        @Part entryId: MultipartBody.Part,
        @Part file: MultipartBody.Part,
    ): LearningHeardDto

    /** Odebrane połączenie: pytanie pojawi się później. */
    @POST("api/learning/my/tests/{id}/call")
    suspend fun pauseLearningForCall(@Path("id") id: String, @Body body: LearningTestEntryRequest): LearningCallPauseDto

    /** Wszystkie odpowiedzi z ukończonego testu razem z wzorcowymi. */
    @GET("api/learning/my/tests/{id}/results")
    suspend fun getLearningResults(@Path("id") id: String): List<LearningResultDto>

    @GET("api/learning/my/history")
    suspend fun getLearningHistory(@Query("before") before: String?): List<LearningHistoryRowDto>

    /** „Moja odpowiedź była prawidłowa". */
    @POST("api/learning/my/answers/{id}/appeal")
    suspend fun appealLearningAnswer(@Path("id") id: String, @Body body: LearningAppealRequest): LearningAnswerDto

    @Streaming
    @GET("api/learning/my/photos/{key}")
    suspend fun downloadLearningPhoto(@Path("key") key: String): ResponseBody

    /** Tylko zarząd; inni dostają `canAssign = false`. */
    @GET("api/learning/assignments")
    suspend fun getLearningAssignments(): LearningAssignmentsDto

    @POST("api/learning/assignments")
    suspend fun assignLearning(@Body body: LearningAssignRequest): LearningAssignmentsDto

    @DELETE("api/learning/assignments/{id}")
    suspend fun unassignLearning(@Path("id") id: String): LearningAssignmentsDto

    /** Zleca ponowny test po zdanym. */
    @POST("api/learning/assignments/{id}/test")
    suspend fun orderLearningTest(@Path("id") id: String, @Body body: LearningOrderTestRequest): LearningAssignmentsDto

    @DELETE("api/learning/assignments/{id}/test")
    suspend fun cancelLearningTest(@Path("id") id: String): LearningAssignmentsDto

    /**
     * „Moje poziomy" — wymogi i stan zalogowanego w domenach umiejętności.
     * Trasa spoza modułu szkoleń (`skill-catalog`), dostępna każdemu
     * zalogowanemu, i jako jedyna tutaj pakuje odpowiedź w `{data:...}`.
     */
    @GET("api/domain-skills/me")
    suspend fun getMySkills(): MySkillsEnvelopeDto

    // ── Pytania reguł (moduł „Reguły") ────────────────────────────────────

    /**
     * Pytanie doczepione do zadania. Reguła zakłada zwykłe zadanie, ale karta
     * ma pokazać formularz zamiast samego „odhacz" — stąd osobne pytanie przy
     * otwarciu. Zadanie spoza reguł oddaje puste ciało (null).
     *
     * Trasa stoi POZA uprawnieniem `rules.manage`: odpowiada osoba, do której
     * zadanie trafiło, a nie zarząd.
     */
    @GET("api/rules/questions/by-task/{taskId}")
    suspend fun getRuleQuestion(@Path("taskId") taskId: String): RuleQuestionDto?

    /**
     * Pytania reguł czekające na zalogowanego — źródło powiadomień w telefonie.
     * Serwer oddaje tylko te, których zadanie jest przypisane tej osobie i wciąż
     * otwarte: na zamknięte zadanie nikt nie czeka z odpowiedzią.
     */
    @GET("api/rules/questions/pending")
    suspend fun getPendingRuleQuestions(): List<PendingRuleQuestionDto>

    /** Odpowiedź na pytanie reguły — zamyka zadanie i zapisuje wpis w historii. */
    @POST("api/rules/questions/{runId}/answer")
    suspend fun answerRuleQuestion(
        @Path("runId") runId: String,
        @Body request: RuleAnswerRequest,
    ): RuleAnswerResultDto

    // ── Cele (moduł „Cele") ───────────────────────────────────────────────
    //
    // Te same trasy, co panel (decyzja 2026-09-23): realizację i status liczy
    // serwer, telefon tylko rysuje. Odczyt stoi za `goals.view`, które ma
    // KAŻDA rola; zapis bramkuje serwer — `goals.manage` albo bycie
    // zwierzchnikiem adresata (`users.managerId`).

    /** Katalog mierników i działów — z tego buduje się kreator celu. */
    @GET("api/goals/metrics")
    suspend fun getGoalCatalog(): GoalCatalogDto

    /** Cele osobiste: bez `userId` własne, z nim — podwładnego. */
    @GET("api/goals/personal")
    suspend fun getPersonalGoals(
        @Query("period") period: String,
        @Query("userId") userId: String? = null,
    ): PersonalGoalsDto

    @GET("api/goals/team")
    suspend fun getTeamGoals(
        @Query("period") period: String,
        @Query("team") team: String,
    ): TeamGoalsDto

    @GET("api/goals/company")
    suspend fun getCompanyGoals(@Query("period") period: String): CompanyGoalsDto

    /** Przebieg celu narastająco — osiem cięć okresu do wykresu. */
    @GET("api/goals/{id}/trend")
    suspend fun getGoalTrend(@Path("id") id: String): GoalTrendDto

    @POST("api/goals")
    suspend fun createGoal(@Body body: GoalWriteDto): GoalDto

    @PATCH("api/goals/{id}")
    suspend fun updateGoal(@Path("id") id: String, @Body body: GoalWriteDto): GoalDto

    @DELETE("api/goals/{id}")
    suspend fun deleteGoal(@Path("id") id: String): Response<Unit>

    /** Wpis ręczny do celu `manual` — stan na dany dzień. */
    @POST("api/goals/{id}/checkin")
    suspend fun checkinGoal(@Path("id") id: String, @Body body: GoalCheckinDto): Response<Unit>

    /** Zamknięcie okresu: migawka wyniku i propozycja punktów motywacyjnych. */
    @POST("api/goals/{id}/close")
    suspend fun closeGoal(@Path("id") id: String): GoalDto

    // ── Harmonogram ekip (kafelek „Harmonogram") ──────────────────────────────
    // Wszystkie trasy na `installation.assign` (koordynator, zarząd, admin).
    // Zmiana terminu, ekipy i składu idzie ZWYKŁYM `PATCH /installations/{id}`
    // (`updateMontaz`) — tak samo jak w panelu; serwer zapisuje szkic, a ekipy
    // widzą go po „Opublikuj tydzień".

    /** Oś czasu: ekipy, ludzie, urlopy, dni z obłożeniem, etapy i „Do zaplanowania". */
    @GET("api/schedule")
    suspend fun getCrewSchedule(
        @Query("from") from: String,
        @Query("to") to: String,
    ): ScheduleDto

    /** „Opublikuj tydzień": szkice tygodnia stają się wersją ekip + Odprawa do obsady. */
    @POST("api/schedule/publish")
    suspend fun publishScheduleWeek(@Body request: SchedulePublishRequest): SchedulePublishResponse

    /** Firmowy przełącznik: czy ekipy widzą dopiero wersję opublikowaną. */
    @PUT("api/schedule/settings")
    suspend fun setScheduleSettings(@Body request: ScheduleSettingsRequest): JsonObject

    /** Kolejność wierszy osi po przeciągnięciu ekipy — jedna dla całej firmy. */
    @PUT("api/schedule/crew-order")
    suspend fun saveScheduleCrewOrder(@Body request: ScheduleCrewOrderRequest): JsonObject

    /**
     * Przeniesienie osoby do innej ekipy na etap albo wybrane dni. Obsada celu
     * i etapów z `removeFrom` zmienia się po stronie serwera w jednej transakcji.
     */
    @POST("api/schedule/move-person")
    suspend fun moveSchedulePerson(@Body request: ScheduleMoveRequest): ScheduleMoveResponse
    /** Blokada dni: firma / ekipa / osoba (szkic do publikacji tygodnia). */
    @POST("api/schedule/blocks")
    suspend fun createScheduleBlock(@Body request: ScheduleBlockRequest): JsonObject

    @PUT("api/schedule/blocks/{id}")
    suspend fun updateScheduleBlock(@Path("id") id: String, @Body request: ScheduleBlockRequest): JsonObject

    @DELETE("api/schedule/blocks/{id}")
    suspend fun deleteScheduleBlock(@Path("id") id: String): JsonObject

    @POST("api/schedule/blocks/{id}/restore")
    suspend fun restoreScheduleBlock(@Path("id") id: String, @Body body: JsonObject): JsonObject

    /** „W ten dzień pracujemy" przy ekipie (sobota, niedziela, święto, blokada firmy). */
    @PUT("api/schedule/crews/{crewId}/workdays/{day}")
    suspend fun setCrewWorkday(
        @Path("crewId") crewId: String,
        @Path("day") day: String,
        @Body request: ScheduleWorkdayRequest,
    ): JsonObject

    /** Dni wolne i pracujące montera (`installation.view`), wersja opublikowana. */
    @GET("api/schedule/my-days")
    suspend fun getMyDays(@Query("from") from: String, @Query("to") to: String): MyDaysDto

    /** „Zaplanuj" deala z etapu „Montaż" — po jednym etapie na instalację z zakresu. */
    @POST("api/schedule/deal/{dealId}/plan")
    suspend fun planScheduleDeal(
        @Path("dealId") dealId: String,
        @Body body: JsonObject,
    ): SchedulePlanDealResponse

    // ── Komunikator (`/api/chat/…`) ─────────────────────────────────────────
    //
    // Czat zespołu na wzór WhatsAppa. Jedna skrzynka na rozmowy dwóch osób,
    // grupy, kanały ogłoszeń ORAZ wątki komentarzy zadań — te ostatnie mają id
    // z przedrostkiem `task:`, więc ścieżki biorą zwykły string. Strumienia SSE
    // telefon nie słucha: powiadomienia chodzą robotnikiem, a wątek odświeża
    // się przy wejściu i przy odsłonięciu ekranu.

    @GET("api/chat/threads")
    suspend fun getChatThreads(@Query("archived") archived: String? = null): List<ChatThreadDto>

    @GET("api/chat/unread-count")
    suspend fun getChatUnreadCount(): UnreadCountDto

    @GET("api/chat/people")
    suspend fun getChatPeople(): List<ChatPersonDto>

    @GET("api/chat/search")
    suspend fun searchChat(@Query("q") query: String): List<ChatSearchHitDto>

    @GET("api/chat/starred")
    suspend fun getStarredChatMessages(): List<ChatSearchHitDto>

    @GET("api/chat/threads/{id}")
    suspend fun getChatThread(
        @Path("id") id: String,
        @Query("before") before: String? = null,
    ): ChatThreadDetailDto

    @POST("api/chat/direct")
    suspend fun openChatDirect(@Body request: OpenDirectRequest): ChatIdResponse

    @POST("api/chat/groups")
    suspend fun createChatGroup(@Body request: CreateChatGroupRequest): ChatIdResponse

    @POST("api/chat/threads/{id}/messages")
    suspend fun sendChatMessage(
        @Path("id") id: String,
        @Body request: SendChatMessageRequest,
    ): ChatMessageDto

    @POST("api/chat/threads/{id}/polls")
    suspend fun sendChatPoll(
        @Path("id") id: String,
        @Body request: ChatPollRequest,
    ): ChatMessageDto

    /**
     * Załącznik: zdjęcie, plik albo głosówka. Metadane nagrania idą polami
     * formularza (`durationSec`, `waveform` po przecinku), bo upload to
     * multipart — tak samo, jak przypisanie kadru przy zdjęciach audytu.
     */
    @Multipart
    @POST("api/chat/threads/{id}/attachments")
    suspend fun sendChatAttachment(
        @Path("id") id: String,
        @Part file: MultipartBody.Part,
        @Part("body") body: okhttp3.RequestBody? = null,
        @Part("replyToId") replyToId: okhttp3.RequestBody? = null,
        @Part("durationSec") durationSec: okhttp3.RequestBody? = null,
        @Part("waveform") waveform: okhttp3.RequestBody? = null,
    ): ChatMessageDto

    /** Bajty załącznika — telefon zapisuje je do pliku i oddaje systemowi. */
    @Streaming
    @GET("api/chat/attachments/{messageId}")
    suspend fun downloadChatAttachment(@Path("messageId") messageId: String): ResponseBody

    @POST("api/chat/threads/{id}/read")
    suspend fun markChatRead(@Path("id") id: String)

    @POST("api/chat/threads/{id}/unread")
    suspend fun markChatUnread(@Path("id") id: String)

    /** Meldunek „doszło" — z niego bierze się drugi ptaszek u nadawcy. */
    @POST("api/chat/delivered")
    suspend fun markChatDelivered()

    @POST("api/chat/threads/{id}/typing")
    suspend fun pingChatTyping(@Path("id") id: String)

    @PATCH("api/chat/threads/{id}/settings")
    suspend fun patchChatSettings(
        @Path("id") id: String,
        @Body request: ChatSettingsRequest,
    )

    @POST("api/chat/threads/{id}/leave")
    suspend fun leaveChatThread(@Path("id") id: String)

    @POST("api/chat/threads/{id}/pin-message")
    suspend fun pinChatMessage(
        @Path("id") id: String,
        @Body request: ChatPinMessageRequest,
    )

    @POST("api/chat/messages/{id}/reactions")
    suspend fun toggleChatReaction(
        @Path("id") id: String,
        @Body request: ChatReactionRequest,
    )

    @POST("api/chat/messages/{id}/star")
    suspend fun toggleChatStar(@Path("id") id: String)

    @POST("api/chat/messages/{id}/vote")
    suspend fun voteChatPoll(
        @Path("id") id: String,
        @Body request: ChatVoteRequest,
    )

    @POST("api/chat/messages/{id}/forward")
    suspend fun forwardChatMessage(
        @Path("id") id: String,
        @Body request: ChatForwardRequest,
    )

    @GET("api/chat/messages/{id}/receipts")
    suspend fun getChatReceipts(@Path("id") id: String): ChatReceiptsDto

    // ── Spotkanie (2026-09-28) ─────────────────────────────────────────────────
    // Wszystko pod `meetings.view` (każda rola). Kto widzi i steruje którym
    // spotkaniem, rozstrzyga serwer (uczestnicy + zarząd, „z pracownikiem" poufne).

    @GET("api/meetings/meta")
    suspend fun getMeetingMeta(): MeetingMetaDto

    @GET("api/meetings/contractors")
    suspend fun searchMeetingContractors(
        @Query("q") q: String,
        @Query("kind") kind: String = "contractor",
    ): List<MeetingContractorDto>

    @POST("api/meetings/contractors")
    suspend fun createMeetingContractor(@Body request: MeetingContractorCreateRequest): MeetingContractorDto

    /** Spotkania z kontrahentem (karta kartoteki) — tylko te, które widzę. */
    @GET("api/meetings/by-client/{clientId}")
    suspend fun getClientMeetings(@Path("clientId") clientId: String): List<MeetingListItemDto>

    @GET("api/meetings")
    suspend fun getMeetings(): List<MeetingListItemDto>

    @GET("api/meetings/{id}")
    suspend fun getMeeting(@Path("id") id: String): MeetingDto

    @GET("api/meetings/conflicts")
    suspend fun getMeetingConflicts(
        @Query("userIds") userIds: String,
        @Query("startAt") startAt: String,
        @Query("durationMin") durationMin: Int,
        @Query("excludeMeetingId") excludeMeetingId: String? = null,
        /** v2: serwer sprawdza każdy z dni. */
        @Query("dayCount") dayCount: Int = 1,
    ): List<MeetingConflictDto>

    /** v2 (D15): krótka wypowiedź → tekst (Whisper u nas). 503 = transkrypcja niedostępna. */
    @Multipart
    @POST("api/meetings/dictation")
    suspend fun meetingDictation(@Part file: MultipartBody.Part): MeetingDictationDto

    /** v2 (D15): punkty agendy z czasami, suma == totalMin. 503 = AI wyłączone. */
    @POST("api/meetings/agenda-proposal")
    suspend fun meetingAgendaProposal(@Body request: MeetingAgendaProposalRequest): MeetingAgendaProposalDto

    @POST("api/meetings")
    suspend fun createMeeting(@Body request: MeetingUpsertRequest): MeetingDto

    @PUT("api/meetings/{id}")
    suspend fun updateMeeting(@Path("id") id: String, @Body request: MeetingUpsertRequest): MeetingDto

    @DELETE("api/meetings/{id}")
    suspend fun deleteMeeting(@Path("id") id: String): Response<Unit>

    @POST("api/meetings/{id}/rsvp")
    suspend fun setMeetingRsvp(@Path("id") id: String, @Body request: MeetingRsvpRequest): MeetingDto

    @POST("api/meetings/{id}/start")
    suspend fun startMeeting(@Path("id") id: String, @Body request: MeetingStartRequest): MeetingDto

    /** pause | resume | finish | retry — bez ciała. */
    @POST("api/meetings/{id}/{command}")
    suspend fun meetingCommand(@Path("id") id: String, @Path("command") command: String): MeetingDto

    @PUT("api/meetings/{id}/agenda/{itemId}")
    suspend fun toggleMeetingAgenda(
        @Path("id") id: String,
        @Path("itemId") itemId: String,
        @Body request: MeetingAgendaToggleRequest,
    ): MeetingDto

    @Multipart
    @POST("api/meetings/{id}/recording")
    suspend fun uploadMeetingRecording(
        @Path("id") id: String,
        @Part file: MultipartBody.Part,
        @Part("durationSec") durationSec: okhttp3.RequestBody? = null,
        /** "summary" = podsumowanie nagrane głosem (D9); brak = nagranie spotkania. */
        @Part("kind") kind: okhttp3.RequestBody? = null,
    ): MeetingDto

    @POST("api/meetings/{id}/approve")
    suspend fun approveMeeting(@Path("id") id: String, @Body request: MeetingApproveRequest): MeetingDto

    // ── Moduł Protokoły (kafelek „Protokół”, decyzje usera 2026-11-27) ─────────
    // Dziennik budowy montażu: stan liczy serwer z dziennika zdarzeń, telefon
    // dosyła zdarzenia i pliki z kolejki (`clientId` / `id` z telefonu, więc
    // powtórka po zerwanym połączeniu nie robi duplikatów).

    @GET("api/installations/{id}/stage-protocol")
    suspend fun getStageProtocol(@Path("id") id: String): StageProtocolDto

    @POST("api/installations/{id}/stage-protocol/events")
    suspend fun postStageProtocolEvents(
        @Path("id") id: String,
        @Body request: SpEventsRequest,
    ): StageProtocolDto

    @Multipart
    @POST("api/installations/{id}/stage-protocol/files")
    suspend fun uploadStageProtocolFile(
        @Path("id") id: String,
        @Part file: MultipartBody.Part,
        @Part original: MultipartBody.Part?,
        @Part("id") fileId: okhttp3.RequestBody,
        @Part("kind") kind: okhttp3.RequestBody,
        @Part("source") source: okhttp3.RequestBody,
        @Part("takenAt") takenAt: okhttp3.RequestBody,
        @Part("lat") lat: okhttp3.RequestBody?,
        @Part("lng") lng: okhttp3.RequestBody?,
    ): SpFileDto

    @GET("api/protocol-files/{fileId}")
    suspend fun downloadProtocolFile(@Path("fileId") fileId: String): ResponseBody

    /** Wzorzec do „i" (zdjęcie/film) — moduł Protokoły, runda 3. */
    @GET("api/protocol-examples/{id}/file")
    suspend fun downloadProtocolExample(@Path("id") id: String): ResponseBody

    /** Moje montaże z datą końca (kafelek „Protokół” — montaże z dzisiaj). */
    @GET("api/installations/my")
    suspend fun getMyProtocolJobs(
        @Query("scope") scope: String = "mine",
        @Query("from") from: String,
        @Query("to") to: String,
    ): List<SpJobRowDto>
}
