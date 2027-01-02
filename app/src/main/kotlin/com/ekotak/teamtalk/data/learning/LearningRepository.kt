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
import com.ekotak.teamtalk.data.remote.dto.LearningCommentsDto
import com.ekotak.teamtalk.data.remote.dto.LearningRankingDto
import com.ekotak.teamtalk.data.remote.dto.LearningSocialDto
import com.ekotak.teamtalk.data.remote.dto.LearningReadRequest
import com.ekotak.teamtalk.data.remote.dto.LearningFinishedTestDto
import com.ekotak.teamtalk.data.remote.dto.LearningHeardDto
import com.ekotak.teamtalk.data.remote.dto.LearningHistoryRowDto
import com.ekotak.teamtalk.data.remote.dto.LearningResultDto
import com.ekotak.teamtalk.data.remote.dto.LearningStudyDto
import com.ekotak.teamtalk.data.remote.dto.LearningStudyEntryDto
import com.ekotak.teamtalk.data.remote.dto.LearningTestEntryRequest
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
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

    /** Nauka z serwera, a bez zasięgu ta zapisana na telefonie. */
    suspend fun study(): LearningStudyDto {
        // Najpierw zaległe przeczytania, żeby serwer wskazał właściwe pierwsze pytanie.
        flush()
        val fresh = try {
            call { api.getLearningStudy() }
        } catch (e: LearningOfflineException) {
            return _saved.value.study ?: throw e
        }
        save { s ->
            // Niewysłane przeczytanie serwer pokazuje jeszcze jako nieprzeczytane.
            val waiting = s.reads.map { it.itemId }.toSet()
            s.copy(study = LearningStudyDto(fresh.entries.map { if (it.itemId in waiting) it.copy(read = true) else it }))
        }
        return _saved.value.study ?: fresh
    }

    /** Zapisuje przeczytanie na telefonie i od razu liczy je w postępie; wysyła je [flush] albo robotnik. */
    suspend fun read(itemId: String) {
        save { s ->
            val fresh = s.study?.entries?.firstOrNull { it.itemId == itemId && !it.read }
            s.copy(
                reads = s.reads.filterNot { it.itemId == itemId } + QueuedRead(itemId, System.currentTimeMillis()),
                study = s.study?.let { st ->
                    LearningStudyDto(st.entries.map { if (it.itemId == itemId) it.copy(read = true) else it })
                },
                overview = if (fresh != null) s.overview?.counted(fresh) else s.overview,
            )
        }
        // Robotnik zamówiony od razu: wyśle naukę także, gdy system zamknie aplikację.
        scheduler.scheduleSync()
    }

    private fun LearningOverviewDto.counted(entry: LearningStudyEntryDto): LearningOverviewDto =
        if (entry.due) {
            copy(reminders = reminders.copy(count = (reminders.count - 1).coerceAtLeast(0)))
        } else {
            copy(trainings = trainings.map { if (it.nodeId == entry.nodeId) it.copy(read = (it.read + 1).coerceAtMost(it.total)) else it })
        }

    // ── Ikony pod planszą: tylko z połączeniem ──

    suspend fun mark(itemId: String, mark: String, on: Boolean): LearningSocialDto {
        val fresh = call { api.markLearning(itemId, mapOf(mark to on)) }
        saveSocial(itemId) { fresh }
        return fresh
    }

    suspend fun comments(itemId: String): LearningCommentsDto = counted(call { api.getLearningComments(itemId) })

    /** [parentId] = odpowiedź na komentarz; wtedy [kind] się nie liczy. */
    suspend fun addComment(
        itemId: String,
        id: String,
        kind: String,
        parentId: String?,
        text: String,
        photos: List<ByteArray>,
    ): LearningCommentsDto = counted(
        call {
            api.addLearningComment(
                itemId,
                listOf(
                    MultipartBody.Part.createFormData("id", id),
                    MultipartBody.Part.createFormData("text", text),
                    if (parentId != null) MultipartBody.Part.createFormData("parentId", parentId)
                    else MultipartBody.Part.createFormData("kind", kind),
                ) + photos.map {
                    MultipartBody.Part.createFormData("photos", "zdjecie.jpg", it.toRequestBody("image/jpeg".toMediaType()))
                },
            )
        },
    )

    suspend fun removeComment(id: String): LearningCommentsDto = counted(call { api.removeLearningComment(id) })

    suspend fun closeComment(id: String, closed: Boolean): LearningCommentsDto =
        counted(call { api.closeLearningComment(id, mapOf("closed" to closed)) })

    private suspend fun counted(fresh: LearningCommentsDto): LearningCommentsDto {
        saveSocial(fresh.itemId) { it.copy(comments = fresh.count) }
        return fresh
    }

    private suspend fun saveSocial(itemId: String, change: (LearningSocialDto) -> LearningSocialDto) = save { s ->
        s.copy(
            study = s.study?.let { st ->
                LearningStudyDto(st.entries.map { if (it.itemId == itemId) it.copy(social = change(it.social)) else it })
            },
        )
    }

    suspend fun ranking(nodeId: String?): LearningRankingDto = call { api.getLearningRanking(nodeId) }

    // ── Test: tylko z połączeniem, bo czasu i otwartego pytania pilnuje serwer ──

    suspend fun startTest(nodeId: String, extra: Boolean): String =
        call { api.startLearningTest(LearningTestStartRequest(nodeId, extra)) }.id

    suspend fun nextTest(id: String, openKey: String, listening: Boolean): LearningTestStepDto {
        val step = call { api.nextLearningTest(id, LearningTestNextRequest(openKey, listening)) }
        // Po teście nauka liczy się od nowa, więc zapisana jest nieaktualna.
        if (step.finished) save { it.copy(study = null) }
        return step
    }

    suspend fun results(testId: String): List<LearningResultDto> = call { api.getLearningResults(testId) }

    suspend fun listen(id: String, entryId: String, wav: ByteArray): LearningHeardDto = call {
        api.listenLearning(
            id,
            MultipartBody.Part.createFormData("entryId", entryId),
            MultipartBody.Part.createFormData("file", "test.wav", wav.toRequestBody("audio/wav".toMediaType())),
        )
    }

    /** `true` = pytanie wróciło do puli; każde może wrócić tylko raz. */
    suspend fun pauseForCall(id: String, entryId: String): Boolean =
        call { api.pauseLearningForCall(id, LearningTestEntryRequest(entryId)) }.returned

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
    suspend fun photo(key: String): File? = cached(key) { api.downloadLearningPhoto(key) }

    suspend fun commentPhoto(name: String): File? = cached("k-$name") { api.downloadLearningCommentPhoto(name) }

    private suspend fun cached(key: String, download: suspend () -> ResponseBody): File? = withContext(Dispatchers.IO) {
        val target = store.photo(key)
        if (target.length() > 0) return@withContext target
        runCatching {
            val part = File.createTempFile("photo", ".part", target.parentFile)
            try {
                download().byteStream().use { input -> part.outputStream().use { input.copyTo(it) } }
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
}
