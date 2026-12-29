package com.ekotak.teamtalk.data.learning

import com.ekotak.teamtalk.data.local.preferences.SessionPreferences
import com.ekotak.teamtalk.data.remote.api.TeamTalkApi
import com.ekotak.teamtalk.data.remote.dto.LearningAnswerDto
import com.ekotak.teamtalk.data.remote.dto.LearningAnswerRequest
import com.ekotak.teamtalk.data.remote.dto.LearningAppealRequest
import com.ekotak.teamtalk.data.remote.dto.LearningAssignRequest
import com.ekotak.teamtalk.data.remote.dto.LearningAssignmentsDto
import com.ekotak.teamtalk.data.remote.dto.LearningOrderTestRequest
import com.ekotak.teamtalk.data.remote.dto.LearningOverviewDto
import com.ekotak.teamtalk.data.remote.dto.LearningRankingDto
import com.ekotak.teamtalk.data.remote.dto.LearningReadRequest
import com.ekotak.teamtalk.data.remote.dto.LearningReadingSetDto
import com.ekotak.teamtalk.data.remote.dto.LearningFinishedTestDto
import com.ekotak.teamtalk.data.remote.dto.LearningHistoryRowDto
import com.ekotak.teamtalk.data.remote.dto.LearningResultDto
import com.ekotak.teamtalk.data.remote.dto.LearningTestNextRequest
import com.ekotak.teamtalk.data.remote.dto.LearningTestStartRequest
import com.ekotak.teamtalk.data.remote.dto.LearningTestStepDto
import com.ekotak.teamtalk.data.sync.LearningSyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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
import javax.inject.Inject
import javax.inject.Singleton

/** Serwer odmówił na stałe (4xx) — ponawianie nic nie da, komunikat jest dla człowieka. */
class LearningRejectedException(message: String) : Exception(message)

/** Brak sieci, restart serwera albo wygasła sesja — można spróbować ponownie. */
class LearningOfflineException(message: String) : IOException(message)

/**
 * SZKOLENIE na telefonie. Przeczytane pytanie trafia do pliku ZANIM pójdzie do
 * serwera i znika z niego dopiero po jego odpowiedzi. Wysyła je ekran, a gdy sieci
 * nie ma, [com.ekotak.teamtalk.worker.LearningSyncWorker]; oba idą przez jeden zamek.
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

    /** Wczytuje plik bieżącej osoby (po zmianie konta — innej). */
    suspend fun open() = fileLock.withLock { userId() }

    suspend fun overview(): LearningOverviewDto {
        val fresh = call { api.getLearningOverview() }
        save { it.copy(overview = fresh) }
        return fresh
    }

    /** Moduł z serwera, a bez zasięgu ten zapisany na telefonie. */
    suspend fun set(key: String): LearningReadingSetDto {
        val fresh = try {
            call {
                if (key == REMINDERS) api.getLearningReminders() else api.getLearningModule(key.substringBefore('/'), key.substringAfter('/').toInt())
            }
        } catch (e: LearningOfflineException) {
            open()
            return _saved.value.sets[key] ?: throw e
        }
        save { it.copy(sets = it.sets + (key to fresh)) }
        return fresh
    }

    /** Zapisuje przeczytanie na telefonie i od razu liczy je w postępie; wysyła je [flush] albo robotnik. */
    suspend fun read(key: String, itemId: String) {
        save { s ->
            val fresh = s.sets[key]?.entries?.any { it.itemId == itemId && !it.read } == true
            s.copy(
                reads = s.reads.filterNot { it.itemId == itemId } + QueuedRead(itemId, System.currentTimeMillis()),
                sets = s.sets.mapValues { (k, set) ->
                    if (k != key) set else set.copy(entries = set.entries.map { if (it.itemId == itemId) it.copy(read = true) else it })
                },
                overview = if (fresh) s.overview?.counted(key) else s.overview,
            )
        }
        // Robotnik zamówiony od razu: wyśle naukę także, gdy system zamknie aplikację.
        scheduler.scheduleSync()
    }

    private fun LearningOverviewDto.counted(key: String): LearningOverviewDto {
        if (key == REMINDERS) return copy(reminders = reminders.copy(count = (reminders.count - 1).coerceAtLeast(0)))
        val nodeId = key.substringBefore('/')
        val index = key.substringAfter('/').toInt() - 1
        return copy(
            trainings = trainings.map { t ->
                if (t.nodeId != nodeId) t else t.copy(
                    read = (t.read + 1).coerceAtMost(t.total),
                    modules = t.modules.mapIndexed { i, m -> if (i == index) m.copy(read = (m.read + 1).coerceAtMost(m.total)) else m },
                )
            },
        )
    }

    suspend fun ranking(nodeId: String?): LearningRankingDto = call { api.getLearningRanking(nodeId) }

    // ── Test: tylko z połączeniem, bo czasu i otwartego pytania pilnuje serwer ──

    suspend fun startTest(nodeId: String): String = call { api.startLearningTest(LearningTestStartRequest(nodeId)) }.id

    suspend fun nextTest(id: String, openKey: String): LearningTestStepDto {
        val step = call { api.nextLearningTest(id, LearningTestNextRequest(openKey)) }
        // Po teście nauka liczy się od nowa, więc zapisane moduły są nieaktualne.
        if (step.finished) save { it.copy(sets = emptyMap()) }
        return step
    }

    suspend fun results(testId: String): List<LearningResultDto> = call { api.getLearningResults(testId) }

    suspend fun answerTest(id: String, answer: LearningAnswerRequest) {
        call { api.answerLearning(id, answer) }
    }

    /** Wysyła zaległe przeczytania po kolei; `true` = kolejka pusta. */
    suspend fun flush(): Boolean = sendLock.withLock {
        open()
        for (q in _saved.value.reads) {
            try {
                val ago = ((System.currentTimeMillis() - q.at) / 1000).coerceAtLeast(0)
                call { api.readLearning(LearningReadRequest(q.itemId, ago)) }
            } catch (_: LearningRejectedException) {
                // Pytanie wycofano albo szkolenie odpięto: nie ma czego zapisywać.
            } catch (_: LearningOfflineException) {
                return@withLock false
            }
            save { s -> s.copy(reads = s.reads - q) }
        }
        _saved.value.reads.isEmpty()
    }

    suspend fun finishedTests(): List<LearningFinishedTestDto> = call { api.getLearningTests() }

    suspend fun history(before: String?): List<LearningHistoryRowDto> = call { api.getLearningHistory(before) }

    suspend fun appeal(answerId: String, reason: String?): LearningAnswerDto =
        call { api.appealLearningAnswer(answerId, LearningAppealRequest(reason)) }

    suspend fun assignments(): LearningAssignmentsDto = call { api.getLearningAssignments() }

    suspend fun assign(userIds: List<String>, nodeId: String, dueDate: String?): LearningAssignmentsDto =
        call { api.assignLearning(LearningAssignRequest(userIds, nodeId, dueDate)) }

    suspend fun unassign(id: String): LearningAssignmentsDto = call { api.unassignLearning(id) }

    suspend fun orderTest(id: String, dueDate: String?): LearningAssignmentsDto =
        call { api.orderLearningTest(id, LearningOrderTestRequest(dueDate)) }

    suspend fun cancelTest(id: String): LearningAssignmentsDto = call { api.cancelLearningTest(id) }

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

    companion object {
        const val REMINDERS = "reminders"

        fun moduleKey(nodeId: String, no: Int) = "$nodeId/$no"
    }
}
