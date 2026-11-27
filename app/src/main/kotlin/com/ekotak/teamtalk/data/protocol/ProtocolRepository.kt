package com.ekotak.teamtalk.data.protocol

import android.content.Context
import com.ekotak.teamtalk.data.remote.api.TeamTalkApi
import com.ekotak.teamtalk.data.remote.dto.SpEventDto
import com.ekotak.teamtalk.data.remote.dto.SpEventsRequest
import com.ekotak.teamtalk.data.remote.dto.SpJobRowDto
import com.ekotak.teamtalk.data.remote.dto.StageProtocolDto
import com.ekotak.teamtalk.data.sync.ProtocolSyncScheduler
import com.ekotak.teamtalk.domain.protocol.ProtocolReducer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Plik dowodu czekający na wysłanie (kopia w `filesDir`, nie w cache). */
@Serializable
data class PendingFile(
    val id: String,
    val installationId: String,
    val kind: String,
    val source: String,
    val takenAt: String,
    val lat: Double? = null,
    val lng: Double? = null,
    val path: String,
    val originalPath: String? = null,
    val contentType: String,
)

/**
 * PROTOKÓŁ MONTAŻU NA TELEFONIE — pełny offline (decyzja usera: piwnice, stan
 * surowy). Wszystko w plikach aplikacji, bez Rooma (bez migracji bazy, które
 * przy równoległych sesjach już raz wyłożyły aplikację):
 *  • `protocol/cache/<montaż>.json` — ostatni stan z serwera,
 *  • `protocol/queue/<montaż>.events.json` — zdarzenia do wysłania,
 *  • `protocol/queue/files.json` + `protocol/outbox/` — pliki do wysłania.
 * Ekran widzi stan serwera z nałożonymi własnymi zdarzeniami
 * ([ProtocolReducer]). Kolejkę opróżnia [ProtocolSyncWorker] przy zasięgu
 * (Wi-Fi albo sieć komórkowa): najpierw pliki, potem zdarzenia.
 */
@Singleton
class ProtocolRepository @Inject constructor(
    private val api: TeamTalkApi,
    private val json: Json,
    private val scheduler: ProtocolSyncScheduler,
    @ApplicationContext private val context: Context,
) {
    private val mutex = Mutex()
    private val root by lazy { File(context.filesDir, "protocol").apply { mkdirs() } }
    private val cacheDir by lazy { File(root, "cache").apply { mkdirs() } }
    private val queueDir by lazy { File(root, "queue").apply { mkdirs() } }
    private val outbox by lazy { File(root, "outbox").apply { mkdirs() } }
    private val downloads by lazy { File(context.cacheDir, "protocol-files").apply { mkdirs() } }
    private val flows = mutableMapOf<String, MutableStateFlow<StageProtocolDto?>>()
    private val _pending = MutableStateFlow(0)

    /** Ile rzeczy (zdarzeń + plików) czeka na wysłanie — licznik w nagłówku. */
    val pending: StateFlow<Int> = _pending.asStateFlow()

    private val eventsSer = ListSerializer(SpEventDto.serializer())
    private val filesSer = ListSerializer(PendingFile.serializer())
    private val jobsSer = ListSerializer(SpJobRowDto.serializer())

    fun observe(installationId: String): StateFlow<StageProtocolDto?> =
        synchronized(flows) { flows.getOrPut(installationId) { MutableStateFlow(null) } }.asStateFlow()

    private fun flow(id: String) = synchronized(flows) { flows.getOrPut(id) { MutableStateFlow(null) } }

    // ── stan ────────────────────────────────────────────────────────────────

    /** Stan z pliku (natychmiast), potem — jeśli jest zasięg — z serwera. */
    suspend fun load(installationId: String): Result<Unit> {
        emitLocal(installationId)
        return refresh(installationId)
    }

    suspend fun refresh(installationId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            syncOne(installationId)
            val fresh = api.getStageProtocol(installationId)
            mutex.withLock { writeCache(fresh) }
            emitLocal(installationId)
        }
    }

    private suspend fun emitLocal(installationId: String) = withContext(Dispatchers.IO) {
        val (base, events) = mutex.withLock { readCache(installationId) to readEvents(installationId) }
        flow(installationId).value = base?.let { ProtocolReducer.apply(it, events) }
        _pending.value = mutex.withLock { countPending() }
    }

    // ── zapis (offline) ─────────────────────────────────────────────────────

    /** Zdarzenie z ekranu: do kolejki, od razu widoczne, wysyłka przy zasięgu. */
    suspend fun add(installationId: String, kind: String, target: String, payload: JsonObject = JsonObject(emptyMap())) {
        val event = SpEventDto(
            clientId = UUID.randomUUID().toString(),
            kind = kind,
            target = target,
            payload = payload,
            occurredAt = Instant.now().toString(),
        )
        withContext(Dispatchers.IO) {
            mutex.withLock { writeEvents(installationId, readEvents(installationId) + event) }
        }
        emitLocal(installationId)
        scheduler.scheduleSync()
    }

    /**
     * Plik dowodu do kolejki. `path`/`originalPath` przenosimy do `outbox` — to
     * jedyna kopia zdjęcia z kotłowni bez zasięgu. Zwraca id pliku (nadaje telefon).
     */
    suspend fun addFile(
        installationId: String,
        kind: String,
        source: String,
        file: File,
        original: File?,
        contentType: String,
        lat: Double?,
        lng: Double?,
        takenAt: Instant = Instant.now(),
    ): String = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val ext = file.extension.ifBlank { "bin" }
        val dst = File(outbox, "$id.$ext")
        file.copyTo(dst, overwrite = true)
        file.delete()
        val orig = original?.let {
            val o = File(outbox, "$id-oryginal.${it.extension.ifBlank { ext }}")
            it.copyTo(o, overwrite = true)
            it.delete()
            o
        }
        mutex.withLock {
            writeFiles(
                readFiles() + PendingFile(
                    id = id,
                    installationId = installationId,
                    kind = kind,
                    source = source,
                    takenAt = takenAt.toString(),
                    lat = lat,
                    lng = lng,
                    path = dst.absolutePath,
                    originalPath = orig?.absolutePath,
                    contentType = contentType,
                ),
            )
        }
        scheduler.scheduleSync()
        id
    }

    /** Treść pliku: kopia z kolejki albo pobrana (i zapamiętana) z serwera. */
    suspend fun fileContent(fileId: String): File? = withContext(Dispatchers.IO) {
        outbox.listFiles()?.firstOrNull { it.name.startsWith("$fileId.") }?.let { return@withContext it }
        val cached = File(downloads, fileId)
        if (cached.isFile && cached.length() > 0) return@withContext cached
        runCatching {
            api.downloadProtocolFile(fileId).use { body -> cached.outputStream().use { body.byteStream().copyTo(it) } }
            cached
        }.getOrNull()
    }

    /** Wzorzec do „i" — z pamięci podręcznej albo z serwera (`null` bez zasięgu). */
    suspend fun exampleContent(id: String): File? = withContext(Dispatchers.IO) {
        val cached = File(downloads, "wzorzec-$id")
        if (cached.isFile && cached.length() > 0) return@withContext cached
        runCatching {
            api.downloadProtocolExample(id).use { body -> cached.outputStream().use { body.byteStream().copyTo(it) } }
            cached
        }.getOrNull()
    }

    // ── kafelek: montaże z dzisiaj ──────────────────────────────────────────

    /**
     * Moje montaże trwające dziś (wielodniowy pokazuje się każdego dnia),
     * jeszcze niezakończone. Bez zasięgu — ostatnia znana lista.
     */
    suspend fun today(): List<SpJobRowDto> = withContext(Dispatchers.IO) {
        val today = LocalDate.now()
        val cache = File(cacheDir, "today.json")
        val rows = runCatching {
            api.getMyProtocolJobs(from = today.minusDays(60).toString(), to = today.toString())
        }.onSuccess { list -> cache.writeText(json.encodeToString(jobsSer, list)) }
            .getOrElse {
                if (cache.isFile) runCatching { json.decodeFromString(jobsSer, cache.readText()) }.getOrDefault(emptyList())
                else emptyList()
            }
        rows.filter { r ->
            val start = r.scheduledAt?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@filter false
            val end = r.endDate?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: start
            r.status != "done" && r.status != "reserved" && !today.isBefore(start) && !today.isAfter(end)
        }.sortedBy { it.scheduledAt }
    }

    // ── wysyłka ─────────────────────────────────────────────────────────────

    /** Opróżnia całą kolejkę; `false` = coś zostało (brak sieci, błąd serwera). */
    suspend fun syncAll(): Boolean = withContext(Dispatchers.IO) {
        val ids = mutex.withLock {
            (queueDir.listFiles()?.filter { it.name.endsWith(".events.json") }?.map { it.name.removeSuffix(".events.json") }
                .orEmpty() + readFiles().map { it.installationId }).toSet()
        }
        var ok = true
        for (id in ids) {
            val done = runCatching { syncOne(id) }.isSuccess
            ok = ok && done
            if (done) emitLocal(id)
        }
        _pending.value = mutex.withLock { countPending() }
        ok && _pending.value == 0
    }

    private suspend fun syncOne(installationId: String) {
        val files = mutex.withLock { readFiles().filter { it.installationId == installationId } }
        for (f in files) {
            val file = File(f.path)
            if (!file.isFile) {
                mutex.withLock { writeFiles(readFiles().filterNot { it.id == f.id }) }
                continue
            }
            val type = f.contentType.toMediaType()
            val part = MultipartBody.Part.createFormData("file", file.name, file.asRequestBody(type))
            val orig = f.originalPath?.let { File(it) }?.takeIf { it.isFile }?.let {
                MultipartBody.Part.createFormData("original", it.name, it.asRequestBody(type))
            }
            val text = "text/plain".toMediaType()
            api.uploadStageProtocolFile(
                id = installationId,
                file = part,
                original = orig,
                fileId = f.id.toRequestBody(text),
                kind = f.kind.toRequestBody(text),
                source = f.source.toRequestBody(text),
                takenAt = f.takenAt.toRequestBody(text),
                lat = f.lat?.toString()?.toRequestBody(text),
                lng = f.lng?.toString()?.toRequestBody(text),
            )
            mutex.withLock { writeFiles(readFiles().filterNot { it.id == f.id }) }
            // Kopię w outbox zostawiamy, dopóki nie przyjdzie świeży stan — miniatura
            // ma się z czego narysować; sprząta ją `prune` po udanym odświeżeniu.
        }
        val events = mutex.withLock { readEvents(installationId) }
        if (events.isEmpty()) return
        val fresh = api.postStageProtocolEvents(installationId, SpEventsRequest(events))
        mutex.withLock {
            val sent = events.map { it.clientId }.toSet()
            writeEvents(installationId, readEvents(installationId).filterNot { it.clientId in sent })
            writeCache(fresh)
        }
    }

    // ── pliki kolejki ───────────────────────────────────────────────────────

    private fun cacheFile(id: String) = File(cacheDir, "$id.json")
    private fun eventsFile(id: String) = File(queueDir, "$id.events.json")
    private val filesFile get() = File(queueDir, "files.json")

    private fun readCache(id: String): StageProtocolDto? = cacheFile(id).takeIf { it.isFile }?.let {
        runCatching { json.decodeFromString(StageProtocolDto.serializer(), it.readText()) }.getOrNull()
    }

    private fun writeCache(s: StageProtocolDto) =
        atomic(cacheFile(s.installationId), json.encodeToString(StageProtocolDto.serializer(), s))

    private fun readEvents(id: String): List<SpEventDto> = eventsFile(id).takeIf { it.isFile }?.let {
        runCatching { json.decodeFromString(eventsSer, it.readText()) }.getOrNull()
    }.orEmpty()

    private fun writeEvents(id: String, list: List<SpEventDto>) {
        if (list.isEmpty()) eventsFile(id).delete() else atomic(eventsFile(id), json.encodeToString(eventsSer, list))
    }

    private fun readFiles(): List<PendingFile> = filesFile.takeIf { it.isFile }?.let {
        runCatching { json.decodeFromString(filesSer, it.readText()) }.getOrNull()
    }.orEmpty()

    private fun writeFiles(list: List<PendingFile>) = atomic(filesFile, json.encodeToString(filesSer, list))

    private fun countPending(): Int =
        readFiles().size + (queueDir.listFiles()?.filter { it.name.endsWith(".events.json") }
            ?.sumOf { f -> runCatching { json.decodeFromString(eventsSer, f.readText()).size }.getOrDefault(0) } ?: 0)

    /** Zapis przez plik tymczasowy — ubity w połowie zapis nie zje kolejki. */
    private fun atomic(target: File, text: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }
}
