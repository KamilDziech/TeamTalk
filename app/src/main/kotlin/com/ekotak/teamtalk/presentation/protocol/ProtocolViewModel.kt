package com.ekotak.teamtalk.presentation.protocol

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ekotak.teamtalk.data.ble.LeakTestRecorder
import com.ekotak.teamtalk.data.location.LocationProvider
import com.ekotak.teamtalk.data.protocol.ManometerPhotoCheck
import com.ekotak.teamtalk.data.protocol.ProtocolLeakSaver
import com.ekotak.teamtalk.data.protocol.ProtocolMedia
import com.ekotak.teamtalk.data.protocol.ProtocolRepository
import com.ekotak.teamtalk.data.remote.dto.SpItemDto
import com.ekotak.teamtalk.data.remote.dto.SpPairDto
import com.ekotak.teamtalk.data.remote.dto.StageProtocolDto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import javax.inject.Inject

/**
 * Protokół JEDNEGO montażu (moduł Protokoły) — wspólny ViewModel ekranów
 * „Do wykonania / Wykonano", planszy punktu i części wspólnej budowy.
 * Każde kliknięcie to zdarzenie w kolejce repozytorium: widać je od razu,
 * a na serwer idzie, gdy jest zasięg.
 */
@HiltViewModel
class ProtocolViewModel @Inject constructor(
    private val repo: ProtocolRepository,
    private val media: ProtocolMedia,
    private val location: LocationProvider,
    private val leakSaver: ProtocolLeakSaver,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    /** Nazwa „jobId" jak w module Montaże — tego klucza szuka karta manometru. */
    val installationId: String = checkNotNull(savedStateHandle["jobId"])

    val state: StateFlow<StageProtocolDto?> = repo.observe(installationId)
    val pending: StateFlow<Int> = repo.pending

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        refresh()
    }

    fun refresh() = viewModelScope.launch {
        _busy.value = true
        repo.load(installationId).onFailure {
            if (state.value == null) _message.value = "Brak zasięgu i brak zapisanej kopii protokołu."
        }
        _busy.value = false
    }

    fun clearMessage() {
        _message.value = null
    }

    fun nameOf(id: String?): String =
        state.value?.people?.firstOrNull { it.id == id }?.name ?: if (id == state.value?.me?.userId) "Ja" else "—"

    fun item(target: String): Pair<SpPairDto, SpItemDto>? {
        val s = state.value ?: return null
        for (p in s.pairs) p.items.firstOrNull { it.target == target }?.let { return p to it }
        return null
    }

    private fun send(kind: String, target: String, payload: JsonObject = JsonObject(emptyMap())) =
        viewModelScope.launch { repo.add(installationId, kind, target, payload) }

    // ── punkty ──────────────────────────────────────────────────────────────

    fun approve(target: String) = send("item.approve", target)

    fun notApplicable(target: String, reason: String) =
        send("item.na", target, buildJsonObject { put("reason", reason.trim()) })

    fun answer(target: String, value: String) =
        send("item.answer", target, buildJsonObject { put("value", value.trim()) })

    /** Notatka; z [replaceAt] zastępuje notatkę o tym znaczniku czasu (stara zostaje w historii). */
    fun note(target: String, text: String, replaceAt: String? = null) =
        send("item.evidence", target, buildJsonObject {
            put("files", JsonArray(emptyList()))
            put("text", text.trim())
            if (replaceAt != null) put("replaceText", replaceAt)
        })

    fun compliance(target: String, ok: Boolean, note: String) =
        send("item.compliance", target, buildJsonObject {
            put("ok", ok)
            put("note", note.trim())
        })

    /** Zastąpienie dowodu: stary zostaje w historii, nie liczy się do minimum. */
    fun replace(target: String, fileId: String) =
        send("item.replace", target, buildJsonObject { put("fileId", fileId) })

    // ── próba szczelności (decyzje 2026-12-09) ──────────────────────────────

    /**
     * Zdjęcie manometru (start albo koniec próby) — tylko aparat. Bez czerwieni
     * UT336P w kadrze zdjęcie jest odrzucane i nic się nie zapisuje.
     */
    fun leakPhoto(raw: File, pairTitle: String, point: String, onId: (String) -> Unit) = viewModelScope.launch {
        _busy.value = true
        val ok = runCatching { ManometerPhotoCheck.looksLikeUt336p(raw) }.getOrDefault(true)
        if (!ok) {
            raw.delete()
            _busy.value = false
            _message.value = "Na zdjęciu nie widać czerwonego manometru UT336P. Zrób zdjęcie jeszcze raz — " +
                "z dalsza, tak żeby był widoczny manometr i opisana rura."
            return@launch
        }
        _busy.value = false
        addPhoto(raw, "camera", pairTitle, point, onId)
    }

    /** Zaliczona próba: zdjęcie na koniec ją zapisuje (dowody + wynik). */
    fun leakPassed(test: LeakTestRecorder.State, endPhotoId: String, then: () -> Unit) = viewModelScope.launch {
        leakSaver.savePassed(test, endPhotoId)
        then()
    }

    /** Nieudana/przerwana — gdy usługa w tle jej nie zapisała (np. nie wystartowała). */
    fun leakFailed(test: LeakTestRecorder.State) = leakSaver.saveFailedAsync(test)

    /** Opis przyczyny nieudanej próby — tekst i/lub nagranie głosowe. */
    fun leakNote(target: String, attemptId: String, text: String, voiceFileId: String?) =
        send("item.measure_note", target, buildJsonObject {
            put("attemptId", attemptId)
            put("text", text.trim())
            if (voiceFileId != null) put("fileId", voiceFileId)
        })

    // ── dowody ──────────────────────────────────────────────────────────────

    /** Zdjęcie z aparatu albo galerii → nadruk → kolejka → dowód przy punkcie (albo polu budowy). */
    fun addPhoto(raw: File, source: String, pairTitle: String, point: String, attach: (String) -> Unit) = viewModelScope.launch {
        _busy.value = true
        val s = state.value
        val gps = location.currentLocation()
        val lines = media.stampLines(
            client = s?.client?.name ?: "",
            pair = pairTitle,
            point = point,
            author = nameOf(s?.me?.userId),
            lat = gps?.first,
            lng = gps?.second,
            gallery = source == "gallery",
        )
        val stamped = media.stamp(raw, lines)
        if (stamped == null) {
            _message.value = "Nie udało się odczytać zdjęcia."
        } else {
            val id = repo.addFile(
                installationId, "photo", source, stamped.first, stamped.second, "image/jpeg", gps?.first, gps?.second,
            )
            attach(id)
        }
        _busy.value = false
    }

    /** Film 15–20 s albo notatka głosowa — bez nadruku, z czasem i GPS w metadanych. */
    fun addMedia(file: File, kind: String, contentType: String, source: String, attach: (String) -> Unit) =
        viewModelScope.launch {
            if (!file.isFile || file.length() == 0L) {
                _message.value = if (kind == "video") "Nagranie filmu przerwane." else "Pusta notatka."
                return@launch
            }
            val gps = location.currentLocation()
            val id = repo.addFile(installationId, kind, source, file, null, contentType, gps?.first, gps?.second)
            attach(id)
        }

    fun evidence(target: String, fileId: String, kind: String, source: String) =
        viewModelScope.launch { repo.add(installationId, "item.evidence", target, filesPayload(fileId, kind, source)) }

    suspend fun copyFromUri(uri: Uri, ext: String): File? = media.copyFromUri(uri, ext)
    fun newCaptureFile(ext: String): File = media.newCaptureFile(ext)
    suspend fun fileContent(fileId: String): File? = repo.fileContent(fileId)

    private fun filesPayload(id: String, kind: String, source: String) = buildJsonObject {
        put("files", buildJsonArray {
            add(buildJsonObject {
                put("id", id)
                put("kind", kind)
                put("source", source)
            })
        })
    }

    // ── złączki i etap ──────────────────────────────────────────────────────

    /**
     * Następna złączka (numer kolejny — zgodny z markerem na budowie). Zawsze
     * JEDNA: łączenie dwóch złączek na jednym zdjęciu wycofane (user 2026-11-27).
     */
    fun addFitting(pair: SpPairDto) {
        val next = (pair.fittings.flatMap { it.numbers }.maxOrNull() ?: 0) + 1
        send("fitting.add", pair.nodeId, buildJsonObject {
            put("numbers", JsonArray(listOf(JsonPrimitive(next))))
        })
    }

    /** „−" zdejmuje ostatnią złączkę; jej wpisy zostają w dzienniku, ale nie wracają. */
    fun removeFitting(pair: SpPairDto, number: Int) =
        send("fitting.remove", pair.nodeId, buildJsonObject { put("number", number) })

    fun addManifold(pair: SpPairDto) = send("manifold.add", pair.key)

    /** Podpis lidera pod etapem: PNG z ekranu → plik protokołu → `stage.sign`. */
    fun signStage(pair: SpPairDto, png: ByteArray, done: () -> Unit) = viewModelScope.launch {
        val file = media.newCaptureFile("png")
        file.writeBytes(png)
        val id = repo.addFile(installationId, "photo", "signature", file, null, "image/png", null, null)
        repo.add(installationId, "stage.sign", pair.key, buildJsonObject { put("fileId", id) })
        done()
    }

    /** Role, w których ja zatwierdzam ten etap (przypisany inżynier/technolog albo zarząd). */
    fun myReviewRoles(pair: SpPairDto): List<String> {
        val me = state.value?.me ?: return emptyList()
        return listOf("engineer" to pair.reviewers.engineer, "technolog" to pair.reviewers.technolog)
            .filter { (role, id) ->
                val done = if (role == "engineer") pair.reviews.engineer else pair.reviews.technolog
                id == me.userId || (me.isAdmin && done == null)
            }
            .map { it.first }
    }

    fun reviewStage(pair: SpPairDto, role: String, accepted: Boolean, comment: String) =
        send("stage.review", pair.key, buildJsonObject {
            put("role", role)
            put("accepted", accepted)
            put("comment", comment.trim())
        })

    suspend fun exampleContent(id: String): File? = repo.exampleContent(id)

    fun approveStage(pair: SpPairDto) = send("stage.approve", pair.key)

    fun reject(target: String, comment: String) =
        send("item.reject", target, buildJsonObject { put("comment", comment.trim()) })

    // ── część wspólna budowy ────────────────────────────────────────────────

    fun siteConfirm(key: String) = send("site.confirm", "site:$key")

    fun siteSet(key: String, text: String, label: String?, mode: String?, callBeforeMin: Int?, fileIds: List<String>) =
        send("site.set", "site:$key", buildJsonObject {
            put("text", text.trim())
            label?.let { put("label", it) }
            mode?.let { put("mode", it) }
            callBeforeMin?.let { put("callBeforeMin", it) }
            put("fileIds", JsonArray(fileIds.map { JsonPrimitive(it) }))
        })

    fun siteRemove(key: String) = send("site.remove", "site:$key")

    fun keyMove(holder: String, note: String, fileIds: List<String>) =
        send("key.move", "key", buildJsonObject {
            put("holder", holder.trim())
            put("note", note.trim())
            put("fileIds", JsonArray(fileIds.map { JsonPrimitive(it) }))
        })
}
