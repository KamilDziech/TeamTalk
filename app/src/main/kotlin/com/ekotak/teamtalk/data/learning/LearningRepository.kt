package com.ekotak.teamtalk.data.learning

import com.ekotak.teamtalk.data.local.preferences.SessionPreferences
import com.ekotak.teamtalk.data.remote.api.TeamTalkApi
import com.ekotak.teamtalk.data.remote.dto.LearningAnswerDto
import com.ekotak.teamtalk.data.remote.dto.LearningAnswerRequest
import com.ekotak.teamtalk.data.remote.dto.LearningAppealRequest
import com.ekotak.teamtalk.data.remote.dto.LearningAssignRequest
import com.ekotak.teamtalk.data.remote.dto.LearningAssignmentsDto
import com.ekotak.teamtalk.data.remote.dto.LearningBatchDto
import com.ekotak.teamtalk.data.remote.dto.LearningHistoryRowDto
import com.ekotak.teamtalk.data.remote.dto.LearningTestNextRequest
import com.ekotak.teamtalk.data.remote.dto.LearningTestStartRequest
import com.ekotak.teamtalk.data.remote.dto.LearningTestStepDto
import com.ekotak.teamtalk.data.remote.dto.LearningTodayDto
import com.ekotak.teamtalk.data.sync.LearningSyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Serwer odmówił na stałe (4xx) — ponawianie nic nie da, komunikat jest dla człowieka. */
class LearningRejectedException(message: String) : Exception(message)

/** Brak sieci, restart serwera albo wygasła sesja — można spróbować ponownie. */
class LearningOfflineException(message: String) : IOException(message)

/**
 * NAUKA na telefonie. Odpowiedź trafia do pliku ZANIM pójdzie do serwera
 * i znika z niego dopiero po jego odpowiedzi. Wysyła ją ekran, a gdy sieci nie
 * ma — [com.ekotak.teamtalk.worker.LearningSyncWorker]; oba idą przez jeden
 * zamek i ten sam `clientKey`, więc nic nie zapisze się dwa razy.
 */
@Singleton
class LearningRepository @Inject constructor(
    private val api: TeamTalkApi,
    private val store: LearningStore,
    private val session: SessionPreferences,
    private val scheduler: LearningSyncScheduler,
    private val json: Json,
) {
    private val fileLock = Mutex()
    private val sendLock = Mutex()
    private var loadedFor: String? = null

    private val _saved = MutableStateFlow(LearningSaved())
    val saved: StateFlow<LearningSaved> = _saved.asStateFlow()

    /** Oceny, które wróciły z serwera od uruchomienia aplikacji (klucz: pytanie w paczce). */
    private val _sent = MutableStateFlow<Map<String, LearningAnswerDto>>(emptyMap())
    val sent: StateFlow<Map<String, LearningAnswerDto>> = _sent.asStateFlow()

    /** Wczytuje plik bieżącej osoby (po zmianie konta — innej). */
    suspend fun open() = fileLock.withLock { userId() }

    suspend fun today(): LearningTodayDto {
        val fresh = call { api.getLearningToday() }
        save { it.copy(today = fresh) }
        return fresh
    }

    /** Zaczyna paczkę albo wraca do otwartej. */
    suspend fun startBatch(): LearningBatchDto = remember(call { api.startLearningBatch() })

    suspend fun batch(id: String): LearningBatchDto = remember(call { api.getLearningBatch(id) })

    private suspend fun remember(batch: LearningBatchDto): LearningBatchDto {
        save { it.copy(batch = batch) }
        return batch
    }

    // ── Test: tylko z połączeniem, bo czasu i otwartego pytania pilnuje serwer ──

    suspend fun startTest(nodeId: String): String = call { api.startLearningTest(LearningTestStartRequest(nodeId)) }.id

    suspend fun nextTest(id: String, openKey: String): LearningTestStepDto =
        call { api.nextLearningTest(id, LearningTestNextRequest(openKey)) }

    suspend fun answerTest(id: String, answer: LearningAnswerRequest) {
        call { api.answerLearning(id, answer) }
    }

    /** Zapisuje odpowiedź na telefonie; wysyła ją [flush] albo robotnik. */
    suspend fun submit(batchId: String, entryId: String, mode: String, text: String, choice: List<String>) {
        val answer = QueuedAnswer(batchId, entryId, UUID.randomUUID().toString(), mode, text, choice)
        save { s -> s.copy(queue = s.queue.filterNot { it.entryId == entryId } + answer) }
        // Robotnik zamówiony od razu: wyśle odpowiedź także, gdy system zamknie aplikację.
        scheduler.scheduleSync()
    }

    /** Wysyła zaległe odpowiedzi po kolei; `true` = kolejka pusta. */
    suspend fun flush(): Boolean = sendLock.withLock {
        open()
        for (q in _saved.value.queue) {
            try {
                val res = call {
                    api.answerLearning(q.batchId, LearningAnswerRequest(q.entryId, q.clientKey, q.mode, q.text, q.choice))
                }
                _sent.update { it + (q.entryId to res.answer) }
                save { s ->
                    s.copy(
                        queue = s.queue.filterNot { it.clientKey == q.clientKey },
                        // Zapisana paczka zna już tę odpowiedź: po restarcie bez zasięgu nie zapytamy drugi raz.
                        batch = s.batch?.copy(
                            entries = s.batch.entries.map { if (it.id == q.entryId) it.copy(answer = res.answer) else it },
                        ),
                    )
                }
            } catch (e: LearningRejectedException) {
                save { s -> s.copy(queue = s.queue.filterNot { it.clientKey == q.clientKey }, notice = e.message) }
            } catch (_: LearningOfflineException) {
                return@withLock false
            }
        }
        _saved.value.queue.isEmpty()
    }

    suspend fun clearNotice() = save { it.copy(notice = null) }

    suspend fun history(before: String?): List<LearningHistoryRowDto> = call { api.getLearningHistory(before) }

    suspend fun appeal(answerId: String, reason: String?): LearningAnswerDto =
        call { api.appealLearningAnswer(answerId, LearningAppealRequest(reason)) }

    suspend fun assignments(): LearningAssignmentsDto = call { api.getLearningAssignments() }

    suspend fun assign(userIds: List<String>, nodeId: String, dueDate: String?): LearningAssignmentsDto =
        call { api.assignLearning(LearningAssignRequest(userIds, nodeId, dueDate)) }

    suspend fun unassign(id: String): LearningAssignmentsDto = call { api.unassignLearning(id) }

    /** Zdjęcie do pytania; raz pobrane zostaje w pamięci podręcznej na czas bez zasięgu. */
    suspend fun photo(key: String): File? = withContext(Dispatchers.IO) {
        val target = store.photo(key)
        if (target.length() > 0) return@withContext target
        runCatching {
            val part = File.createTempFile("photo", ".part", target.parentFile)
            try {
                api.downloadLearningPhoto(key).byteStream().use { input -> part.outputStream().use { input.copyTo(it) } }
                part.renameTo(target)
            } finally {
                part.delete()
            }
            target.takeIf { it.length() > 0 }
        }.getOrNull()
    }

    /** Ciasteczko sesji dla rolki — `VideoView` nie przechodzi przez OkHttp. */
    suspend fun streamHeaders(): Map<String, String> =
        session.token.first()?.let { mapOf("Cookie" to "b360_session=$it") }.orEmpty()

    private suspend fun save(change: (LearningSaved) -> LearningSaved) = fileLock.withLock {
        val user = userId()
        val next = change(_saved.value)
        if (user != null) store.write(user, next)
        _saved.value = next
    }

    /** Wołane pod [fileLock]. */
    private suspend fun userId(): String? {
        val user = session.session.first()?.userId
        if (user != loadedFor) {
            _saved.value = user?.let { store.read(it) } ?: LearningSaved()
            _sent.value = emptyMap()
            loadedFor = user
        }
        return user
    }

    private suspend fun <T> call(request: suspend () -> T): T = try {
        request()
    } catch (e: HttpException) {
        val code = e.code()
        throw when {
            code == 401 -> LearningOfflineException("Sesja wygasła. Zaloguj się ponownie.")
            code >= 500 || code == 408 || code == 429 ->
                LearningOfflineException("Serwer chwilowo nie odpowiada. Spróbuj ponownie za moment.")
            else -> LearningRejectedException(serverMessage(e) ?: "Nie udało się (błąd $code).")
        }
    } catch (_: IOException) {
        throw LearningOfflineException("Brak połączenia z serwerem. Sprawdź internet i spróbuj ponownie.")
    }

    private fun serverMessage(e: HttpException): String? = runCatching {
        when (val m = json.parseToJsonElement(e.response()!!.errorBody()!!.string()).jsonObject["message"]) {
            null -> null
            is JsonArray -> m.joinToString(" ") { it.jsonPrimitive.content }
            else -> m.jsonPrimitive.contentOrNull
        }
    }.getOrNull()
}
