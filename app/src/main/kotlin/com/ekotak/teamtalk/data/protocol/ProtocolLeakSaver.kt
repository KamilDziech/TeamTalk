package com.ekotak.teamtalk.data.protocol

import com.ekotak.teamtalk.data.ble.LeakTestRecorder
import com.ekotak.teamtalk.domain.montaz.LeakTest
import com.ekotak.teamtalk.presentation.installations.LeakTestChart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ZAPIS PRÓB SZCZELNOŚCI do protokołu etapowego (decyzje usera 2026-12-09):
 *
 *  - każda próba ma zdjęcie manometru na start (zrobione przed startem),
 *  - zaliczona kończy się zdjęciem manometru — to zdjęcie zapisuje próbę
 *    (start + koniec + wykres idą też jako dowody punktu),
 *  - nieudana i przerwana zapisują się SAME, od razu po rozstrzygnięciu —
 *    także przy zgaszonym ekranie (woła [com.ekotak.teamtalk.service.LeakTestService]),
 *    bez zdjęcia na koniec; opis tekstem/głosem montażysta dopisuje później
 *    (`item.measure_note`).
 *
 * Wykres (ciśnienie + temperatura) zawsze jako PNG przy próbie.
 */
@Singleton
class ProtocolLeakSaver @Inject constructor(
    private val repo: ProtocolRepository,
    private val media: ProtocolMedia,
    private val recorder: LeakTestRecorder,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val done = mutableSetOf<String>()

    /** Nieudana albo przerwana próba z protokołu etapowego — zapis w tle, raz. */
    fun saveFailedAsync(s: LeakTestRecorder.State) {
        val installationId = s.installationId ?: return
        val target = s.target ?: return
        if (s.saved || s.attemptId.isBlank()) return
        val passed = !s.cancelled && s.verdict?.passed == true
        if (passed) return
        synchronized(done) { if (!done.add(s.attemptId)) return }
        recorder.markSaved(s.attemptId)
        scope.launch {
            val chart = chartFile(installationId, s)
            val files = listOfNotNull(s.startPhotoId?.let { it to "start" }, chart?.let { it to "chart" })
            repo.add(installationId, "item.measure", target, payload(s, files, passed = false))
        }
    }

    /** Zaliczona próba + zdjęcie manometru na koniec → dowody punktu i wynik. */
    suspend fun savePassed(s: LeakTestRecorder.State, endPhotoId: String) {
        val installationId = s.installationId ?: return
        val target = s.target ?: return
        val chart = chartFile(installationId, s)
        val files = listOfNotNull(s.startPhotoId?.let { it to "start" }, endPhotoId to "end", chart?.let { it to "chart" })
        repo.add(installationId, "item.evidence", target, buildJsonObject {
            put("files", buildJsonArray {
                files.forEach { (id, _) ->
                    add(buildJsonObject { put("id", id); put("kind", "photo"); put("source", "camera") })
                }
            })
        })
        repo.add(installationId, "item.measure", target, payload(s, files, passed = true))
        recorder.markSaved(s.attemptId)
    }

    private suspend fun chartFile(installationId: String, s: LeakTestRecorder.State): String? = runCatching {
        val verdict = s.verdict ?: LeakTest.evaluate(s.samples, s.elapsedMs)
        val png = LeakTestChart.renderPng(s.samples, verdict, s.startedAt, s.meterAddress, s.cancelled)
        val file = media.newCaptureFile("png")
        file.writeBytes(png)
        repo.addFile(installationId, "photo", "camera", file, null, "image/png", null, null)
    }.getOrNull()

    private fun payload(s: LeakTestRecorder.State, files: List<Pair<String, String>>, passed: Boolean): JsonObject {
        val v = s.verdict
        val temps = s.samples.mapNotNull { it.tempC }
        val reasons = buildList {
            if (s.cancelled) add("przerwana przez montażystę")
            v?.reasons?.let { addAll(it) }
        }
        return buildJsonObject {
            put("attemptId", s.attemptId)
            put("passed", passed)
            put("cancelled", s.cancelled)
            v?.startBar?.let { put("startBar", Math.round(it * 100) / 100.0) }
            v?.endBar?.let { put("endBar", Math.round(it * 100) / 100.0) }
            v?.dropBar?.let { put("dropBar", Math.round(it * 1000) / 1000.0) }
            temps.firstOrNull()?.let { put("tempStartC", Math.round(it * 10) / 10.0) }
            temps.lastOrNull()?.let { put("tempEndC", Math.round(it * 10) / 10.0) }
            put("durationMin", (s.elapsedMs / 60_000).toInt())
            put("startedAt", Instant.ofEpochMilli(s.startedAt).toString())
            put("source", "ut336p")
            put("reasons", reasons.joinToString("; "))
            put("files", buildJsonArray {
                files.forEach { (id, role) ->
                    add(buildJsonObject { put("id", id); put("kind", "photo"); put("role", role) })
                }
            })
        }
    }
}
