package com.ekotak.teamtalk.data.learning

import android.content.Context
import com.ekotak.teamtalk.data.remote.dto.LearningOverviewDto
import com.ekotak.teamtalk.data.remote.dto.LearningReadingSetDto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Przeczytane pytanie czekające na wysłanie; [at] = chwila przeczytania (ms). */
@Serializable
data class QueuedRead(val itemId: String, val at: Long)

/** Wszystko, co Szkolenie trzyma na telefonie dla jednej osoby. */
@Serializable
data class LearningSaved(
    val reads: List<QueuedRead> = emptyList(),
    /** Ostatni stan z serwera: pozwala czytać naukę bez zasięgu. */
    val overview: LearningOverviewDto? = null,
    /** Otwierane już moduły, klucz z [LearningRepository.moduleKey]. */
    val sets: Map<String, LearningReadingSetDto> = emptyMap(),
)

/**
 * Jeden plik JSON na osobę, a nie tabela Room: stan jest mały, czyta się go
 * i zapisuje w całości, a numer migracji bazy nie koliduje z innymi modułami.
 * Id osoby w nazwie pilnuje, by po zmianie konta nikt nie wysłał cudzej nauki.
 */
@Singleton
class LearningStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json,
) {
    private val dir: File by lazy { File(context.filesDir, "learning").apply { mkdirs() } }
    private val photos: File by lazy { File(context.cacheDir, "learning-photos").apply { mkdirs() } }

    suspend fun read(userId: String): LearningSaved = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString<LearningSaved>(file(userId).readText()) }.getOrDefault(LearningSaved())
    }

    /** Zapis przez plik tymczasowy: przerwany nie zostawia połowy kolejki. */
    suspend fun write(userId: String, saved: LearningSaved) = withContext(Dispatchers.IO) {
        val target = file(userId)
        val tmp = File(dir, "${target.name}.tmp")
        tmp.writeText(json.encodeToString(LearningSaved.serializer(), saved))
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) throw java.io.IOException("Nie udało się zapisać nauki na telefonie.")
        }
    }

    fun photo(key: String): File = File(photos, key.replace(Regex("[^A-Za-z0-9._-]"), "_"))

    private fun file(userId: String) = File(dir, "$userId.json")
}
